"""OpenCode 进程与接口封装。

事实（在 opencode 2.3.2 上实测过，升级后需重新验证）：
- 启动：`opencode serve --port 0 --hostname 127.0.0.1`
- stdout 会打印 `server listening on http://127.0.0.1:PORT` 与 `server password XXX`
- 认证：HTTP Basic，用户名固定 `opencode`，密码用上面打印的那个
- 模型：GET /api/model  →  {data:[{id, modelID, providerID, name, cost:[{input,output}]}]}
- 建会话：POST /api/session {model:{id,providerID}, title} → {data:{id}}
- 发消息：POST /api/session/{id}/prompt {text}   （投递进收件箱，返回 200 不代表答完）
- 读会话：GET /api/session/{id}

正文不订阅 SSE，而是轮询会话快照做增量。原因：SSE 事件名随版本变动，
而会话快照是落库后的稳定形态；0.7 秒一次的轮询在局域网里几乎无感。
"""

from __future__ import annotations

import base64
import json
import os
import queue
import re
import shutil
import subprocess
import threading
import time
import urllib.error
import urllib.request
from typing import Any, Callable, Dict, List, Optional, Tuple

ANSI = re.compile(r"\x1b\[[0-9;?]*[ \-/]*[@-~]")
RE_URL_PORT = re.compile(r"https?://[^\s/:]+:(\d{2,5})")
RE_PASSWORD = re.compile(r"server\s+password\s+(\S+)", re.IGNORECASE)

# 名字或价格都能判断免费；价格是计费口径，比营销文案可靠
KNOWN_FREE = (
    "big-pickle",
    "deepseek-v4.1-flash-free",
    "glm-5.3-flash-free",
    "deepseek-v4-flash-free",
    "mimo-v2.5-free",
    "nemotron-3-ultra-free",
    "laguna-s-2.1-free",
    "longcat-2.0-free",
    "north-mini-code-free",
)

FREE_HINTS = (
    "-free",
    "_free",
    "free-",
    " free",
)


def _strip_ansi(text: str) -> str:
    return ANSI.sub("", text)


class OpencodeError(RuntimeError):
    pass


class Opencode:
    def __init__(self, binary: str = "", extra_args: Optional[List[str]] = None):
        self.binary = binary
        self.extra_args = extra_args or []
        self.proc = None  # type: Optional[subprocess.Popen]
        self.port = 0
        self.password = ""
        self._lock = threading.RLock()
        self._last_error = ""

    # ---------------------------------------------------------------- 进程

    @staticmethod
    def find_binary(hint: str = "") -> str:
        for cand in (
            hint,
            os.path.join(os.path.dirname(os.path.dirname(__file__)), "bin", "opencode"),
            "/opt/minispro/bin/opencode",
            shutil.which("opencode") or "",
            os.path.expanduser("~/.opencode/bin/opencode"),
        ):
            if cand and os.path.isfile(cand) and os.access(cand, os.X_OK):
                return cand
        return ""

    @property
    def ready(self) -> bool:
        return self.proc is not None and self.proc.poll() is None and self.port > 0

    def ensure(self, timeout: float = 30.0) -> bool:
        with self._lock:
            if self.ready:
                return True
            if not self.binary:
                self._last_error = "没找到 opencode 可执行文件"
                return False
            return self._start(timeout)

    def _start(self, timeout: float) -> bool:
        cmd = [self.binary, "serve", "--port", "0", "--hostname", "127.0.0.1"] + self.extra_args
        try:
            self.proc = subprocess.Popen(
                cmd,
                stdout=subprocess.PIPE,
                stderr=subprocess.STDOUT,
                bufsize=1,
                universal_newlines=True,
                env=self._env(),
            )
        except Exception as exc:
            self._last_error = "启动 opencode 失败：%s" % exc
            return False

        deadline = time.time() + timeout
        port = 0
        password = ""
        lines = []  # type: List[str]
        assert self.proc.stdout is not None
        while time.time() < deadline:
            line = self.proc.stdout.readline()
            if not line:
                if self.proc.poll() is not None:
                    break
                time.sleep(0.05)
                continue
            clean = _strip_ansi(line).strip()
            lines.append(clean)
            m = RE_URL_PORT.search(clean)
            if m:
                port = int(m.group(1))
            m2 = RE_PASSWORD.search(clean)
            if m2:
                password = m2.group(1)
            if port and password:
                break

        if not port:
            tail = " | ".join(lines[-6:]) or "没有输出"
            self._last_error = "opencode 没起来：%s" % tail
            self.stop()
            return False

        self.port = port
        self.password = password
        # 端口和密码有了不代表能立刻服务，健康检查最多再等 10 秒
        end = time.time() + 10
        while time.time() < end:
            if self.health():
                self._last_error = ""
                return True
            time.sleep(0.3)
        self._last_error = "opencode 已监听但健康检查不通过"
        return False

    def _env(self) -> Dict[str, str]:
        env = dict(os.environ)
        env.setdefault("OPENCODE_DISABLE_TELEMETRY", "1")
        return env

    def stop(self) -> None:
        with self._lock:
            if self.proc is not None:
                try:
                    self.proc.terminate()
                    self.proc.wait(timeout=5)
                except Exception:
                    try:
                        self.proc.kill()
                    except Exception:
                        pass
            self.proc = None
            self.port = 0
            self.password = ""

    @property
    def last_error(self) -> str:
        return self._last_error

    def base_url(self) -> str:
        return "http://127.0.0.1:%d" % self.port

    def _auth(self) -> str:
        if not self.password:
            return ""
        raw = ("opencode:" + self.password).encode("utf-8")
        return "Basic " + base64.b64encode(raw).decode("ascii")

    def request(
        self,
        method: str,
        path: str,
        body: Optional[Dict[str, Any]] = None,
        timeout: float = 60.0,
    ) -> Tuple[int, str]:
        url = self.base_url() + path
        data = None
        headers = {"Accept": "application/json"}
        if body is not None:
            data = json.dumps(body, ensure_ascii=False).encode("utf-8")
            headers["Content-Type"] = "application/json"
        auth = self._auth()
        if auth:
            headers["Authorization"] = auth
        req = urllib.request.Request(url, data=data, headers=headers, method=method)
        try:
            with urllib.request.urlopen(req, timeout=timeout) as resp:
                return resp.status, resp.read().decode("utf-8", "replace")
        except urllib.error.HTTPError as exc:
            return exc.code, exc.read().decode("utf-8", "replace")
        except Exception as exc:
            return 0, str(exc)

    def health(self) -> bool:
        # 2.4.x 没有 /global/health，请求它会拿到 SPA 的 200 HTML，等于永远健康。
        # 用 /api/model 判断：能返回 JSON 才算真的起来了。
        code, text = self.request("GET", "/api/model", timeout=5)
        return code == 200 and text.strip().startswith("{")

    # ---------------------------------------------------------------- 模型

    def models(self) -> List[Dict[str, Any]]:
        if not self.ensure():
            return []
        text = ""
        for _ in range(4):
            code, text = self.request("GET", "/api/model", timeout=20)
            if code == 200 and '"data":[]' not in text.replace(" ", ""):
                break
            time.sleep(1.2)
        if not text:
            return []
        try:
            root = json.loads(text)
        except Exception:
            return []
        items = root.get("data") if isinstance(root, dict) else None
        if not isinstance(items, list):
            items = []
            for key in ("models", "providers"):
                val = root.get(key) if isinstance(root, dict) else None
                if isinstance(val, list):
                    items = val
                    break
        out = []
        for it in items:
            if not isinstance(it, dict):
                continue
            mid = it.get("modelID") or it.get("id") or it.get("modelId")
            pid = it.get("providerID") or it.get("providerId") or it.get("provider") or "opencode"
            if not mid:
                continue
            out.append(
                {
                    "id": str(mid),
                    "providerId": str(pid),
                    "name": it.get("name") or str(mid),
                    "free": self._is_free(it, str(mid)),
                }
            )
        if not out:
            # 清单还没拉到（首次启动要联网）也要可用：用已知免费模型兜底
            out = [
                {"id": mid, "providerId": "opencode", "name": mid, "free": True}
                for mid in KNOWN_FREE
            ]
        out.sort(key=lambda m: (not m["free"], m["name"].lower()))
        return out

    @staticmethod
    def _is_free(item: Dict[str, Any], name: str) -> bool:
        cost = item.get("cost")
        if isinstance(cost, list):
            total = 0.0
            seen = False
            for c in cost:
                if isinstance(c, dict):
                    for k in ("input", "output"):
                        v = c.get(k)
                        if isinstance(v, (int, float)):
                            total += float(v)
                            seen = True
            if seen:
                return total <= 0
        low = name.lower()
        if low in ("free", "big-pickle"):
            return True
        return any(h in low for h in FREE_HINTS)

    # ---------------------------------------------------------------- 对话

    def create_session(self, model_id: str, provider_id: str, title: str) -> str:
        payload = {"model": {"id": model_id, "providerID": provider_id}, "title": title}
        code, text = self.request("POST", "/api/session", payload, timeout=30)
        if code != 200:
            raise OpencodeError("建会话失败（%s）：%s" % (code, text[:300]))
        try:
            root = json.loads(text)
        except Exception:
            raise OpencodeError("建会话返回不是 JSON：%s" % text[:200])
        data = root.get("data") if isinstance(root, dict) else None
        sid = (data or {}).get("id") if isinstance(data, dict) else None
        if not sid:
            raise OpencodeError("建会话响应缺少 data.id：%s" % text[:200])
        return str(sid)

    def prompt(self, session_id: str, text: str) -> None:
        code, body = self.request(
            "POST", "/api/session/%s/prompt" % session_id, {"text": text}, timeout=30
        )
        if code != 200:
            raise OpencodeError("发送失败（%s）：%s" % (code, body[:300]))

    def session(self, session_id: str) -> Dict[str, Any]:
        code, text = self.request("GET", "/api/session/%s" % session_id, timeout=20)
        if code != 200:
            return {}
        try:
            root = json.loads(text)
        except Exception:
            return {}
        data = root.get("data") if isinstance(root, dict) else None
        return data if isinstance(data, dict) else (root if isinstance(root, dict) else {})

    def chat(
        self,
        model_id: str,
        provider_id: str,
        text: str,
        on_delta: Callable[[str, str], None],
        should_stop: Callable[[], bool] = lambda: False,
        timeout: float = 600.0,
    ) -> Dict[str, Any]:
        """跑完一轮，边跑边回调。

        正文只能从 SSE 拿：会话快照（GET /api/session/{id}）只有 tokens/outcome，
        不含消息内容。事件名在 2.4.4 上实测为 session.text.delta / reasoning.delta。
        """
        if not self.ensure():
            return {"error": self._last_error or "opencode 没起来"}

        result = {"text": "", "reasoning": "", "tools": [], "usage": {}, "error": ""}
        sid = self.create_session(model_id, provider_id, text[:24] or "新对话")

        q = queue.Queue()  # type: queue.Queue
        stop_sse = threading.Event()
        threading.Thread(
            target=self._subscribe, args=(sid, q, stop_sse), daemon=True
        ).start()
        # 等订阅建立，否则可能漏掉首个 delta
        time.sleep(0.35)

        self.prompt(sid, text)
        deadline = time.time() + timeout
        aborted = False

        try:
            while time.time() < deadline:
                if should_stop() and not aborted:
                    aborted = True
                    for path in ("/api/session/%s/abort" % sid, "/api/session/%s/cancel" % sid):
                        code, _ = self.request("POST", path, timeout=8)
                        if 200 <= code < 300:
                            break
                    result["error"] = "已停止"
                    break
                try:
                    ev = q.get(timeout=1.0)
                except queue.Empty:
                    continue
                etype = str(ev.get("type") or ev.get("event") or "")
                data = ev.get("data") if isinstance(ev.get("data"), dict) else {}

                if etype.endswith("text.delta"):
                    chunk = data.get("delta") or data.get("text") or ""
                    if chunk:
                        result["text"] += chunk
                        on_delta("text", chunk)
                elif "reasoning.delta" in etype or "thinking.delta" in etype:
                    chunk = data.get("delta") or data.get("text") or ""
                    if chunk:
                        result["reasoning"] += chunk
                        on_delta("reasoning", chunk)
                elif "tool" in etype and ("started" in etype or "updated" in etype or "ended" in etype):
                    name = data.get("tool") or data.get("name") or ""
                    if name:
                        status = etype.rsplit(".", 1)[-1]
                        existing = next((t for t in result["tools"] if t.get("name") == name and t.get("status") != "ended"), None)
                        if existing and status != "started":
                            existing["status"] = status
                            out = data.get("output")
                            if isinstance(out, str):
                                existing["output"] = out[:2000]
                        else:
                            result["tools"].append(
                                {"name": str(name), "status": status, "output": str(data.get("output") or "")[:2000]}
                            )
                elif "usage" in etype:
                    tokens = data.get("tokens") if isinstance(data.get("tokens"), dict) else data
                    try:
                        inp = int(tokens.get("input") or 0)
                        out = int(tokens.get("output") or 0)
                        reason = int(tokens.get("reasoning") or 0)
                        if inp or out or reason:
                            result["usage"] = {
                                "input": inp,
                                "output": out,
                                "reasoning": reason,
                                "total": inp + out + reason,
                            }
                    except Exception:
                        pass
                elif etype.endswith("execution.failed") or etype.endswith("session.error"):
                    err = data.get("error") or data.get("message") or "执行失败"
                    if isinstance(err, dict):
                        err = err.get("message") or err.get("name") or "执行失败"
                    result["error"] = str(err)[:400]
                    break
                elif etype.endswith("execution.aborted"):
                    result["error"] = "已停止"
                    break
                elif etype.endswith("execution.succeeded") or etype.endswith("session.idle"):
                    break
            else:
                result["error"] = "等回复超时（%.0f 秒）" % timeout
        finally:
            stop_sse.set()

        return result

    def _subscribe(self, sid: str, q: "queue.Queue", stop: threading.Event) -> None:
        req = urllib.request.Request(self.base_url() + "/api/event")
        auth = self._auth()
        if auth:
            req.add_header("Authorization", auth)
        req.add_header("Accept", "text/event-stream")
        try:
            with urllib.request.urlopen(req, timeout=900) as resp:
                for raw in resp:
                    if stop.is_set():
                        break
                    line = raw.decode("utf-8", "replace").strip()
                    if not line.startswith("data:"):
                        continue
                    try:
                        obj = json.loads(line[5:].strip())
                    except Exception:
                        continue
                    data = obj.get("data") if isinstance(obj.get("data"), dict) else {}
                    sid_in = data.get("sessionID")
                    if sid_in and sid_in != sid:
                        continue
                    q.put(obj)
        except Exception:
            return


# ---------------------------------------------------------------- 快照解析


def _walk(node: Any):
    if isinstance(node, dict):
        yield node
        for v in node.values():
            for x in _walk(v):
                yield x
    elif isinstance(node, list):
        for v in node:
            for x in _walk(v):
                yield x


def _extract(snap: Dict[str, Any]) -> Tuple[str, str, List[Dict[str, Any]], bool]:
    """从会话快照里拼出正文、思考、工具与是否完成。

    不依赖固定层级：opencode 把 parts 放在 message.parts 或 data.messages[].parts，
    版本间会变，所以递归找「有 type 的 part」。
    """
    texts = []  # type: List[str]
    reasons = []  # type: List[str]
    tools = []  # type: List[Dict[str, Any]]
    done = False

    for obj in _walk(snap):
        if obj.get("time") and isinstance(obj["time"], dict):
            if obj["time"].get("completed"):
                done = True
        t = obj.get("type")
        if t == "text":
            val = obj.get("text")
            if isinstance(val, str) and val:
                texts.append(val)
        elif t in ("reasoning", "thinking"):
            val = obj.get("text") or obj.get("reasoning") or obj.get("delta")
            if isinstance(val, str) and val:
                reasons.append(val)
        elif t == "tool":
            name = obj.get("tool") or obj.get("name") or "tool"
            state = obj.get("state") if isinstance(obj.get("state"), dict) else {}
            tools.append(
                {
                    "name": str(name),
                    "status": str(state.get("status") or obj.get("status") or ""),
                    "input": state.get("input") or obj.get("input") or {},
                    "output": str(state.get("output") or "")[:2000],
                }
            )
        # 有些版本用 session.status
        if obj.get("status") in ("idle", "completed") and obj.get("id"):
            done = True

    return "".join(texts), "".join(reasons), tools, done


def _find_usage(snap: Dict[str, Any]) -> Dict[str, Any]:
    for obj in _walk(snap):
        tokens = obj.get("tokens")
        if isinstance(tokens, dict):
            inp = tokens.get("input") or tokens.get("prompt") or 0
            out = tokens.get("output") or tokens.get("completion") or 0
            reasoning = tokens.get("reasoning") or 0
            try:
                return {
                    "input": int(inp),
                    "output": int(out),
                    "reasoning": int(reasoning),
                    "total": int(inp) + int(out) + int(reasoning),
                }
            except Exception:
                continue
    return {}


def _find_error(snap: Dict[str, Any]) -> str:
    for obj in _walk(snap):
        err = obj.get("error")
        if isinstance(err, str) and err.strip():
            return err.strip()[:400]
        if isinstance(err, dict):
            msg = err.get("message") or err.get("name")
            if msg:
                return str(msg)[:400]
    return ""
