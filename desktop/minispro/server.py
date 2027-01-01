"""HTTP 服务：Web UI + REST + SSE。

一个进程同时承担三件事：
1. 给本机浏览器/WebView 提供桌面界面（左侧会话、右侧对话）；
2. 给手机端 Minis Pro 提供配对、同步、远程调用接口；
3. 给无头模式提供同一套 API（`--no-gui` 时就是纯服务）。

鉴权很简单：首次用 6 位配对码换一个长期 token，之后 Bearer 或 `?k=`。
局域网内不加密（HTTP），所以 token 只防误连，不防抓包；真要安全请套反代。
"""

from __future__ import annotations

import json
import os
import queue
import threading
import time
import traceback
import urllib.parse
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from typing import Any, Dict, List, Optional, Tuple

from . import config, providers, remote, store, wechat_claw
from .opencode import Opencode

WEB_DIR = os.path.join(os.path.dirname(__file__), "web")
VERSION = "1.2.2"


class Hub:
    """SSE 广播。每个连接一个队列，满了就丢旧事件，宁可掉帧也不阻塞聊天线程。"""

    def __init__(self) -> None:
        self._clients = set()  # type: set
        self._lock = threading.Lock()

    def subscribe(self) -> "queue.Queue":
        q = queue.Queue(maxsize=500)  # type: queue.Queue
        with self._lock:
            self._clients.add(q)
        return q

    def unsubscribe(self, q: "queue.Queue") -> None:
        with self._lock:
            self._clients.discard(q)

    def publish(self, event: str, data: Dict[str, Any]) -> None:
        payload = (event, data)
        with self._lock:
            clients = list(self._clients)
        for q in clients:
            try:
                q.put_nowait(payload)
            except queue.Full:
                pass


class App:
    def __init__(self) -> None:
        self.cfg = config.load()
        self.hub = Hub()
        self.oc = Opencode(binary=Opencode.find_binary(self.cfg.get("opencodePath") or ""))
        self._running = {}  # type: Dict[str, threading.Event]
        self._lock = threading.RLock()
        self._host_status = {}  # type: Dict[str, Dict[str, Any]]
        # 实际监听端口（--port 0 时由内核分配），state 要报真实值而不是配置里的默认值
        self.port = 0
        threading.Thread(target=self._monitor_hosts, daemon=True).start()
        # 微信 ClawBot 通道（默认关闭；启用后随服务启动自动长轮询）
        self.wechat = wechat_claw.WechatClaw(self)

    # ---------------------------------------------------------------- 工具

    def models(self) -> List[Dict[str, Any]]:
        out = []
        for m in self.oc.models():
            item = dict(m)
            item["source"] = "opencode"
            out.append(item)
        for p in store.list_providers():
            if not p.get("enabled"):
                continue
            for mid in p.get("models") or []:
                out.append(
                    {
                        "id": str(mid),
                        "providerId": p["id"],
                        "name": "%s / %s" % (p.get("name") or p["id"], mid),
                        "free": False,
                        "source": "provider",
                    }
                )
        return out

    def _monitor_hosts(self) -> None:
        """每 20 秒探一次远程在线状态，变化推给界面。"""
        while True:
            try:
                for h in store.list_hosts():
                    info = remote.probe(h)
                    prev = self._host_status.get(h["id"], {})
                    self._host_status[h["id"]] = {
                        "online": info.get("online"),
                        "installed": info.get("installed"),
                        "distroName": info.get("distroName"),
                        "arch": info.get("debArch"),
                        "error": info.get("error"),
                        "checkedAt": store.now_ms(),
                    }
                    if prev.get("online") != info.get("online"):
                        self.hub.publish(
                            "host",
                            {
                                "id": h["id"],
                                "online": info.get("online"),
                                "installed": info.get("installed"),
                                "distroName": info.get("distroName"),
                                "arch": info.get("debArch"),
                                "error": info.get("error"),
                            },
                        )
            except Exception:
                pass
            time.sleep(20)

    def host_status(self, hid: str) -> Dict[str, Any]:
        return self._host_status.get(hid, {})

    # ---------------------------------------------------------------- 聊天

    def start_chat(
        self,
        cid: str,
        text: str,
        model: Dict[str, Any],
        target: str = "local",
    ) -> Dict[str, Any]:
        conv = store.get_conversation(cid)
        if conv is None:
            conv = store.upsert_conversation({"id": cid, "title": "新对话", "messages": []})

        user = store.append_message(cid, {"role": "user", "text": text, "model": model})
        assistant = store.append_message(
            cid, {"role": "assistant", "text": "", "reasoning": "", "pending": True, "model": model}
        )
        stop = threading.Event()
        with self._lock:
            self._running[assistant["id"]] = stop

        def worker() -> None:
            started = time.time()
            try:
                if target.startswith("host:"):
                    result = self._chat_remote(target[5:], text, model, cid, assistant["id"], stop)
                else:
                    result = self._chat_local(text, model, cid, assistant["id"], stop)
                patch = {
                    "text": result.get("text") or "",
                    "reasoning": result.get("reasoning") or "",
                    "tools": result.get("tools") or [],
                    "usage": result.get("usage") or {},
                    "pending": False,
                    "elapsedMs": int((time.time() - started) * 1000),
                }
                if result.get("error"):
                    patch["error"] = result["error"]
                store.update_message(cid, assistant["id"], patch)
                self.hub.publish(
                    "done",
                    {
                        "conversationId": cid,
                        "messageId": assistant["id"],
                        "error": result.get("error") or "",
                        "usage": patch["usage"],
                    },
                )
            except Exception as exc:
                store.update_message(
                    cid,
                    assistant["id"],
                    {"pending": False, "error": str(exc), "text": ""},
                )
                self.hub.publish(
                    "done", {"conversationId": cid, "messageId": assistant["id"], "error": str(exc)}
                )
            finally:
                with self._lock:
                    self._running.pop(assistant["id"], None)

        threading.Thread(target=worker, daemon=True).start()
        return {"conversationId": cid, "userMessage": user, "assistantMessage": assistant}

    def _chat_local(
        self,
        text: str,
        model: Dict[str, Any],
        cid: str,
        mid: str,
        stop: threading.Event,
        on_delta_in=None,
    ) -> Dict[str, Any]:
        mid_model = model.get("id") or self.cfg.get("lastModel") or ""
        provider_id = model.get("providerId") or "opencode"
        if not mid_model:
            return {"error": "没选模型：先在右上角选一个（免费通道在「OpenCode 免费模型」里）"}

        def on_delta(kind: str, chunk: str) -> None:
            self.hub.publish(
                "delta",
                {"conversationId": cid, "messageId": mid, "kind": kind, "text": chunk},
            )
            if on_delta_in is not None:
                on_delta_in(kind, chunk)

        # 自定义供应商：直接转发 OpenAI 兼容接口，不必拉起 opencode
        if model.get("source") == "provider":
            p = next((x for x in store.list_providers() if x.get("id") == provider_id), None)
            if p is None:
                return {"error": "找不到供应商 %s，可能已被删除或还没同步过来" % provider_id}
            history = _history(cid)
            return providers.chat(p, mid_model, history, on_delta, lambda: stop.is_set())

        if not self.oc.ensure():
            return {"error": self.oc.last_error or "OpenCode 没起来"}

        return self.oc.chat(mid_model, provider_id, text, on_delta, lambda: stop.is_set())

    def _chat_remote(
        self, hid: str, text: str, model: Dict[str, Any], cid: str, mid: str, stop: threading.Event
    ) -> Dict[str, Any]:
        host = next((h for h in store.list_hosts() if h["id"] == hid), None)
        if host is None:
            return {"error": "远程主机不存在"}
        info = remote.probe(host)
        if not info.get("online"):
            return {"error": info.get("error") or "远程离线"}
        if not info.get("installed"):
            return {
                "error": "远程没装 Minis Pro。可以在「远程主机」里点安装，或先用 SSH 模式。",
                "needInstall": True,
            }

        payload = json.dumps(
            {"text": text, "model": model, "conversationId": cid}, ensure_ascii=False
        )
        cmd = "printf %s %s | /opt/minispro/bin/minispro chat --json --remote-run" % (
            _shell_quote(payload),
            "",
        )
        code, out = remote.run(host, cmd, timeout=900)
        if code != 0:
            return {"error": "远程执行失败：%s" % (out or "")[-500:]}
        try:
            data = json.loads(out.strip().splitlines()[-1])
        except Exception:
            return {"error": "远程返回格式不对：%s" % out[-300:]}
        if data.get("text"):
            self.hub.publish(
                "delta",
                {"conversationId": cid, "messageId": mid, "kind": "text", "text": data["text"]},
            )
        return data


    def chat_blocking(
        self, cid: str, text: str, model: Dict[str, Any], stop=None
    ) -> Dict[str, Any]:
        """同步聊天：给微信 ClawBot 通道用。复用本机聊天后端，返回完整结果。

        stop 可传入外部事件，微信 /stop 指令就是通过它中断生成。
        """
        conv = store.get_conversation(cid)
        if conv is None:
            conv = store.upsert_conversation({"id": cid, "title": "新对话", "messages": []})
        store.append_message(cid, {"role": "user", "text": text, "model": model})
        stop = stop if stop is not None else threading.Event()
        mid = store.new_id("m")
        chunks: List[str] = []
        reason: List[str] = []

        def on_delta(kind: str, chunk: str) -> None:
            (reason if kind == "reasoning" else chunks).append(chunk)

        result = self._chat_local(text, model, cid, mid, stop, on_delta)
        if result.get("text") is None:
            result["text"] = "".join(chunks)
        store.append_message(
            cid,
            {
                "role": "assistant",
                "text": result.get("text") or "",
                "reasoning": result.get("reasoning") or "".join(reason),
                "model": model,
            },
        )
        return result


def _history(cid: str, limit: int = 20) -> List[Dict[str, str]]:
    """把本地对话整理成 OpenAI messages。

    跳过错误消息与空回复；助手消息只取正文，不塞思考过程——大多数兼容接口
    不接受 reasoning_content 回传。
    """
    conv = store.get_conversation(cid) or {}
    msgs = []
    for m in (conv.get("messages") or [])[-limit:]:
        role = m.get("role")
        text = (m.get("text") or "").strip()
        if role not in ("user", "assistant") or not text:
            continue
        msgs.append({"role": role, "content": text})
    return msgs


def _shell_quote(s: str) -> str:
    return "'" + s.replace("'", "'\"'\"'") + "'"


# ---------------------------------------------------------------- HTTP


class Handler(BaseHTTPRequestHandler):
    app = None  # type: App
    server_version = "minispro/" + VERSION
    protocol_version = "HTTP/1.1"

    def log_message(self, fmt: str, *args: Any) -> None:
        # 默认实现往 stderr 刷每一条请求，日志文件会被撑爆；只保留错误
        if args and str(args[1] if len(args) > 1 else "").startswith(("4", "5")):
            print("[http] " + fmt % args)

    # ---------------------------------------------------------- 基础

    def _json(self, code: int, data: Any) -> None:
        body = json.dumps(data, ensure_ascii=False).encode("utf-8")
        self.send_response(code)
        self.send_header("Content-Type", "application/json; charset=utf-8")
        self.send_header("Content-Length", str(len(body)))
        self.send_header("Access-Control-Allow-Origin", "*")
        self.send_header("Access-Control-Allow-Headers", "Authorization, Content-Type")
        self.send_header("Access-Control-Allow-Methods", "GET, POST, PUT, DELETE, OPTIONS")
        self.end_headers()
        self.wfile.write(body)

    def _body(self) -> Dict[str, Any]:
        length = int(self.headers.get("Content-Length") or 0)
        if length <= 0:
            return {}
        raw = self.rfile.read(length)
        try:
            data = json.loads(raw.decode("utf-8"))
            return data if isinstance(data, dict) else {}
        except Exception:
            return {}

    def _query(self) -> Dict[str, str]:
        parsed = urllib.parse.urlparse(self.path)
        return {k: v[0] for k, v in urllib.parse.parse_qs(parsed.query).items()}

    def _path(self) -> str:
        return urllib.parse.urlparse(self.path).path

    def _authed(self) -> bool:
        cfg = config.load()
        token = cfg.get("token") or ""
        auth = self.headers.get("Authorization") or ""
        if auth.startswith("Bearer ") and auth[7:].strip() == token:
            return True
        return self._query().get("k") == token

    def do_OPTIONS(self) -> None:
        self.send_response(204)
        self.send_header("Access-Control-Allow-Origin", "*")
        self.send_header("Access-Control-Allow-Headers", "Authorization, Content-Type")
        self.send_header("Access-Control-Allow-Methods", "GET, POST, PUT, DELETE, OPTIONS")
        self.end_headers()

    def do_GET(self) -> None:
        try:
            self._route("GET")
        except BrokenPipeError:
            pass
        except Exception:
            traceback.print_exc()
            self._json(500, {"ok": False, "error": "服务端异常"})

    def do_POST(self) -> None:
        try:
            self._route("POST")
        except BrokenPipeError:
            pass
        except Exception:
            traceback.print_exc()
            self._json(500, {"ok": False, "error": "服务端异常"})

    def do_PUT(self) -> None:
        try:
            self._route("PUT")
        except Exception:
            traceback.print_exc()
            self._json(500, {"ok": False, "error": "服务端异常"})

    def do_DELETE(self) -> None:
        try:
            self._route("DELETE")
        except Exception:
            traceback.print_exc()
            self._json(500, {"ok": False, "error": "服务端异常"})

    # ---------------------------------------------------------- 路由

    def _route(self, method: str) -> None:
        path = self._path()
        q = self._query()

        if path == "/api/ping":
            self._json(200, {"ok": True, "name": "minispro", "version": VERSION})
            return
        if path == "/api/pair" and method == "POST":
            body = self._body()
            cfg = config.load()
            if body.get("code", "").strip().upper() != (cfg.get("pairCode") or "").upper():
                self._json(403, {"ok": False, "error": "配对码不对"})
                return
            self._json(
                200,
                {
                    "ok": True,
                    "token": cfg["token"],
                    "deviceName": cfg.get("deviceName"),
                    "version": VERSION,
                },
            )
            return
        if path == "/events":
            self._sse()
            return
        if not path.startswith("/api/"):
            self._static(path)
            return
        if not self._authed():
            self._json(401, {"ok": False, "error": "未授权：需要配对"})
            return

        parts = [p for p in path.split("/") if p]
        # /api/<head>/...
        head = parts[1] if len(parts) > 1 else ""

        if head == "state" and method == "GET":
            self._json(
                200,
                {
                    "ok": True,
                    "deviceName": config.load().get("deviceName"),
                    "version": VERSION,
                    "workMode": config.load().get("workMode"),
                    "opencode": {
                        "ready": self.app.oc.ready,
                        "error": self.app.oc.last_error,
                        "binary": self.app.oc.binary,
                    },
                    "models": self.app.models(),
                    "providers": store.list_providers(),
                    "hosts": [
                        dict(h, status=self.app.host_status(h["id"])) for h in store.list_hosts()
                    ],
                    "lan": config.lan_addresses(),
                    "port": self.app.port or config.load().get("port"),
                    "pairCode": config.load().get("pairCode"),
                },
            )
            return

        if head == "settings":
            if method == "GET":
                cfg = dict(config.load())
                cfg.pop("token", None)
                cfg["lan"] = config.lan_addresses()
                self._json(200, {"ok": True, "settings": cfg})
            elif method == "PUT":
                body = self._body()
                allowed = {
                    "deviceName",
                    "workMode",
                    "autoSync",
                    "theme",
                    "port",
                    "bind",
                    "opencodePath",
                    "lastModel",
                    "containerRuntime",
                }
                patch = {k: v for k, v in body.items() if k in allowed}
                cfg = config.update(**patch)
                self.app.cfg = cfg
                if patch.get("opencodePath"):
                    self.app.oc.binary = Opencode.find_binary(patch["opencodePath"])
                self._json(200, {"ok": True})
            return

        if head == "models" and method == "GET":
            self._json(200, {"ok": True, "models": self.app.models()})
            return

        if head == "conversations":
            self._conversations(method, parts)
            return

        if head == "chat" and method == "POST":
            body = self._body()
            cid = body.get("conversationId") or store.new_id("c")
            text = (body.get("text") or "").strip()
            if not text:
                self._json(400, {"ok": False, "error": "消息为空"})
                return
            result = self.app.start_chat(
                cid, text, body.get("model") or {}, body.get("target") or "local"
            )
            self._json(200, dict(result, ok=True))
            return

        if head == "stop" and method == "POST":
            mid = self._body().get("messageId") or ""
            with self.app._lock:
                ev = self.app._running.get(mid)
            if ev:
                ev.set()
            self._json(200, {"ok": True})
            return

        if head == "providers":
            if method == "GET":
                self._json(200, {"ok": True, "providers": store.list_providers()})
            elif method == "PUT":
                items = self._body().get("providers") or []
                self._json(200, {"ok": True, "providers": store.replace_providers(items)})
            elif method == "POST":
                self._json(200, {"ok": True, "providers": store.upsert_provider(self._body())})
            elif method == "DELETE":
                pid = q.get("id") or ""
                self._json(200, {"ok": True, "providers": store.delete_provider(pid)})
            return

        if head == "hosts":
            self._hosts(method, parts, q)
            return

        if head == "sync":
            self._sync(method, parts)
            return

        if head == "wechat":
            self._wechat(method, parts)
            return

        self._json(404, {"ok": False, "error": "没有这个接口：%s" % path})

    # ---------------------------------------------------------- 微信 ClawBot

    def _wechat(self, method: str, parts: List[str]) -> None:
        sub = parts[2] if len(parts) > 2 else ""
        w = self.app.wechat
        try:
            if sub == "status" and method == "GET":
                self._json(200, w.status())
                return
            if sub == "login" and len(parts) > 3 and parts[3] == "start" and method == "POST":
                self._json(200, w.login_start())
                return
            if sub == "login" and len(parts) > 3 and parts[3] == "poll" and method == "POST":
                body = self._body()
                self._json(200, w.login_poll(body.get("qrcode") or "", body.get("verifyCode") or ""))
                return
            if sub == "enable" and method == "POST":
                body = self._body()
                self._json(200, w.set_enabled(bool(body.get("enabled"))))
                return
            if sub == "logout" and method == "POST":
                self._json(200, w.logout())
                return
            self._json(404, {"ok": False, "error": "没有这个接口：/api/wechat/%s" % sub})
        except Exception as exc:
            self._json(500, {"ok": False, "error": str(exc)})

    # ---------------------------------------------------------- 对话

    def _conversations(self, method: str, parts: List[str]) -> None:
        if method == "GET" and len(parts) == 2:
            items = store.list_conversations()
            brief = [
                {
                    "id": c.get("id"),
                    "title": c.get("title"),
                    "updatedAt": c.get("updatedAt"),
                    "messageCount": len(c.get("messages") or []),
                    "model": c.get("model"),
                }
                for c in items
            ]
            self._json(200, {"ok": True, "conversations": brief})
            return
        if method == "POST" and len(parts) == 2:
            body = self._body()
            conv = store.upsert_conversation(
                {"title": body.get("title") or "新对话", "messages": [], "model": body.get("model")}
            )
            self._json(200, {"ok": True, "conversation": conv})
            return
        if len(parts) >= 3:
            cid = parts[2]
            if method == "GET":
                conv = store.get_conversation(cid)
                if conv is None:
                    self._json(404, {"ok": False, "error": "对话不存在"})
                else:
                    self._json(200, {"ok": True, "conversation": conv})
                return
            if method == "DELETE":
                self._json(200, {"ok": store.delete_conversation(cid)})
                return
        self._json(405, {"ok": False, "error": "不支持的方法"})

    # ---------------------------------------------------------- 主机

    def _hosts(self, method: str, parts: List[str], q: Dict[str, str]) -> None:
        if method == "GET" and len(parts) == 2:
            self._json(200, {"ok": True, "hosts": store.list_hosts()})
            return
        if method == "POST" and len(parts) == 2:
            body = self._body()
            if not body.get("address"):
                self._json(400, {"ok": False, "error": "缺少地址"})
                return
            hosts = store.upsert_host(body)
            self._json(200, {"ok": True, "hosts": hosts})
            return
        if method == "DELETE" and len(parts) >= 3:
            self._json(200, {"ok": True, "hosts": store.delete_host(parts[2])})
            return
        if method == "POST" and len(parts) == 4 and parts[3] == "probe":
            host = next((h for h in store.list_hosts() if h["id"] == parts[2]), None)
            if host is None:
                self._json(404, {"ok": False, "error": "主机不存在"})
                return
            info = remote.probe(host)
            self._json(200, {"ok": True, "info": info})
            return
        if method == "POST" and len(parts) == 4 and parts[3] == "install":
            host = next((h for h in store.list_hosts() if h["id"] == parts[2]), None)
            if host is None:
                self._json(404, {"ok": False, "error": "主机不存在"})
                return
            hid = host["id"]

            def job() -> None:
                def progress(pct: int, text: str) -> None:
                    self.app.hub.publish(
                        "install", {"hostId": hid, "percent": pct, "text": text}
                    )

                try:
                    result = remote.install(host, VERSION, progress)
                except Exception as exc:
                    result = {"ok": False, "error": str(exc)}
                self.app.hub.publish(
                    "install",
                    {
                        "hostId": hid,
                        "percent": 100,
                        "text": result.get("error") or "完成",
                        "ok": result.get("ok"),
                    },
                )

            threading.Thread(target=job, daemon=True).start()
            self._json(200, {"ok": True, "started": True})
            return
        if method == "POST" and len(parts) == 4 and parts[3] == "start":
            host = next((h for h in store.list_hosts() if h["id"] == parts[2]), None)
            if host is None:
                self._json(404, {"ok": False, "error": "主机不存在"})
                return
            self._json(200, dict(remote.start_remote(host), ok=True))
            return
        self._json(405, {"ok": False, "error": "不支持的方法"})

    # ---------------------------------------------------------- 同步

    def _sync(self, method: str, parts: List[str]) -> None:
        action = parts[2] if len(parts) > 2 else ""
        if method == "POST" and action == "pull":
            self._json(
                200,
                {
                    "ok": True,
                    "serverTime": store.now_ms(),
                    "conversations": store.list_conversations(),
                    "providers": store.list_providers(),
                },
            )
            return
        if method == "POST" and action == "push":
            body = self._body()
            conv = store.merge_conversations(body.get("conversations") or [])
            if body.get("providers"):
                local = {p["id"]: p for p in store.list_providers()}
                for p in body["providers"]:
                    if not isinstance(p, dict) or not p.get("id"):
                        continue
                    cur = local.get(p["id"])
                    if cur is None or int(p.get("updatedAt") or 0) > int(cur.get("updatedAt") or 0):
                        local[p["id"]] = p
                store.replace_providers(list(local.values()))
            self._json(
                200,
                {
                    "ok": True,
                    "conversations": conv,
                    "conversationCount": len(store.list_conversations()),
                    "providers": store.list_providers(),
                },
            )
            return
        self._json(404, {"ok": False, "error": "没有这个同步动作"})

    # ---------------------------------------------------------- 静态与 SSE

    def _static(self, path: str) -> None:
        rel = "index.html" if path in ("/", "") else path.lstrip("/")
        # 只允许 web 目录内，杜绝 ../ 读文件
        full = os.path.normpath(os.path.join(WEB_DIR, rel))
        if not full.startswith(os.path.normpath(WEB_DIR) + os.sep) and full != os.path.normpath(WEB_DIR):
            self._json(403, {"ok": False, "error": "禁止访问"})
            return
        if not os.path.isfile(full):
            self._json(404, {"ok": False, "error": "文件不存在"})
            return
        ctype = {
            ".html": "text/html; charset=utf-8",
            ".js": "application/javascript; charset=utf-8",
            ".css": "text/css; charset=utf-8",
            ".svg": "image/svg+xml",
            ".png": "image/png",
            ".json": "application/json; charset=utf-8",
            ".ico": "image/x-icon",
        }.get(os.path.splitext(full)[1].lower(), "application/octet-stream")
        with open(full, "rb") as f:
            data = f.read()
        self.send_response(200)
        self.send_header("Content-Type", ctype)
        self.send_header("Content-Length", str(len(data)))
        self.send_header("Cache-Control", "no-store")
        self.end_headers()
        self.wfile.write(data)

    def _sse(self) -> None:
        # 浏览器 EventSource 不能带 header，token 走 query
        if not self._authed():
            self._json(401, {"ok": False, "error": "未授权"})
            return
        q = self.app.hub.subscribe()
        try:
            self.send_response(200)
            self.send_header("Content-Type", "text/event-stream; charset=utf-8")
            self.send_header("Cache-Control", "no-cache")
            self.send_header("Connection", "keep-alive")
            self.send_header("X-Accel-Buffering", "no")
            self.end_headers()
            self.wfile.write(b"retry: 3000\n\n")
            self.wfile.flush()
            while True:
                try:
                    event, data = q.get(timeout=15)
                except queue.Empty:
                    self.wfile.write(b": ping\n\n")
                    self.wfile.flush()
                    continue
                payload = "event: %s\ndata: %s\n\n" % (
                    event,
                    json.dumps(data, ensure_ascii=False),
                )
                self.wfile.write(payload.encode("utf-8"))
                self.wfile.flush()
        except (BrokenPipeError, ConnectionResetError):
            pass
        finally:
            self.app.hub.unsubscribe(q)


def serve(port: int = 0, bind: str = "") -> ThreadingHTTPServer:
    cfg = config.load()
    app = App()
    Handler.app = app
    host = bind or cfg.get("bind") or "0.0.0.0"
    p = int(port or cfg.get("port") or 8720)
    httpd = ThreadingHTTPServer((host, p), Handler)
    httpd.daemon_threads = True
    app.port = httpd.server_address[1]
    # 启用了微信 ClawBot 通道则随服务恢复长轮询
    try:
        app.wechat.ensure_started()
    except Exception:
        pass
    return httpd
