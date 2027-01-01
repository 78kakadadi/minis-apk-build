"""微信 ClawBot 官方通道（iLink Bot 协议）。

对齐腾讯官方插件 @tencent-weixin/openclaw-weixin 2.4.10 的协议：
  登录：POST /ilink/bot/get_bot_qrcode?bot_type=3 -> 二维码链接 -> 轮询
        GET /ilink/bot/get_qrcode_status?qrcode=...（长轮询 35s）
        状态机：wait / scaned / need_verifycode / expired / confirmed /
                scaned_but_redirect / binded_redirect / verify_code_blocked
        确认后拿 bot_token / ilink_bot_id / baseurl / ilink_user_id
  收消息：POST /ilink/bot/getupdates（长轮询，get_updates_buf 增量游标）
  发消息：POST /ilink/bot/sendmessage（带 context_token 回复）
  其它：/ilink/bot/msg/notifystart|notifystop、getconfig、sendtyping

账号与同步游标落在 <home>/wechat.json；默认关闭，设置里显式开启。
"""
from __future__ import annotations

import base64
import json
import os
import secrets
import threading
import time
import urllib.parse
import urllib.request
from typing import Any, Dict, List, Optional

from . import config, store

FIXED_BASE = "https://ilinkai.weixin.qq.com"
BOT_TYPE = "3"
CHANNEL_VERSION = "2.4.10"
CLIENT_VERSION = (2 << 16) | (4 << 8) | 10  # 0x0002040A
APP_ID = "bot"
BOT_AGENT = "MinisPro/1.1"

MAX_REPLY_LEN = 1800
STALE_MSG_MS = 300_000  # 5 分钟前的历史消息不回复（避免重启补发一串）
LONG_POLL_TIMEOUT = 35  # 秒


def _wechat_path() -> str:
    return os.path.join(config.home_dir(), "wechat.json")


def _read() -> Dict[str, Any]:
    p = _wechat_path()
    if not os.path.exists(p):
        return {}
    try:
        with open(p, "r", encoding="utf-8") as f:
            return json.load(f) or {}
    except Exception:
        return {}


def _write(data: Dict[str, Any]) -> None:
    p = _wechat_path()
    tmp = p + ".tmp"
    with open(tmp, "w", encoding="utf-8") as f:
        json.dump(data, f, ensure_ascii=False, indent=2)
    os.replace(tmp, p)


def _uin() -> str:
    """X-WECHAT-UIN：随机 uint32 的十进制字符串再 base64。"""
    n = secrets.randbelow(2 ** 32)
    return base64.b64encode(str(n).encode()).decode()


def _req(
    method: str,
    base: str,
    endpoint: str,
    body: Optional[Dict[str, Any]] = None,
    token: str = "",
    timeout: float = 15,
) -> Dict[str, Any]:
    url = base.rstrip("/") + "/" + endpoint.lstrip("/")
    headers = {
        "iLink-App-Id": APP_ID,
        "iLink-App-ClientVersion": str(CLIENT_VERSION),
        "Content-Type": "application/json",
        "AuthorizationType": "ilink_bot_token",
        "X-WECHAT-UIN": _uin(),
    }
    if token:
        headers["Authorization"] = "Bearer " + token
    data = None
    if method == "POST":
        data = json.dumps(body if body is not None else {}, ensure_ascii=False).encode("utf-8")
    req = urllib.request.Request(url, data=data, headers=headers, method=method)
    with urllib.request.urlopen(req, timeout=timeout) as r:
        raw = r.read().decode("utf-8", "replace")
    return json.loads(raw) if raw.strip() else {}


class WechatClaw:
    """微信 ClawBot 通道：扫码登录 + 长轮询收消息 + 回复。"""

    def __init__(self, app: Any) -> None:
        self.app = app
        self._lock = threading.RLock()
        self._monitor: Optional[threading.Thread] = None
        self._running = False
        self._login: Dict[str, Any] = {}  # 当前进行中的扫码会话
        self._seen: List[str] = []  # 最近处理过的 message_id（去重）
        self._last_at = 0.0
        self._error = ""
        self._connected = False
        self._typing_config: Dict[str, Dict[str, str]] = {}
        self._workers: Dict[str, Dict[str, Any]] = {}  # sender -> {stop, thread}

    # ------------------------------------------------------------ 状态

    def account(self) -> Dict[str, Any]:
        return _read()

    def status(self) -> Dict[str, Any]:
        acct = self.account()
        return {
            "ok": True,
            "enabled": bool(acct.get("enabled")),
            "loggedIn": bool(acct.get("token")),
            "connected": self._connected,
            "botId": acct.get("ilinkBotId", ""),
            "userId": acct.get("userId", ""),
            "lastAt": self._last_at,
            "error": self._error,
            "login": {
                "active": bool(self._login),
                "qrcode": self._login.get("qrcode", ""),
                "url": self._login.get("url", ""),
            },
            "defaultModel": acct.get("defaultModel", ""),
        }

    def set_enabled(self, on: bool) -> Dict[str, Any]:
        with self._lock:
            acct = _read()
            acct["enabled"] = bool(on)
            _write(acct)
        if on:
            self.ensure_started()
        else:
            self.stop()
        return self.status()

    def logout(self) -> Dict[str, Any]:
        with self._lock:
            acct = _read()
            acct.pop("token", None)
            acct.pop("baseUrl", None)
            acct.pop("ilinkBotId", None)
            acct.pop("userId", None)
            acct.pop("syncBuf", None)
            acct["enabled"] = False
            _write(acct)
        self.stop()
        return self.status()

    # ------------------------------------------------------------ 扫码登录

    def login_start(self) -> Dict[str, Any]:
        acct = self.account()
        tokens: List[str] = []
        if acct.get("token"):
            tokens.append(acct["token"])
        body = {"local_token_list": tokens[:10]}
        resp = _req("POST", FIXED_BASE, "ilink/bot/get_bot_qrcode?bot_type=" + BOT_TYPE,
                    body=body)
        qrcode = resp.get("qrcode") or ""
        url = resp.get("qrcode_img_content") or ""
        if not qrcode:
            raise RuntimeError("微信服务器没有返回二维码：%s" % json.dumps(resp)[:200])
        self._login = {
            "qrcode": qrcode,
            "url": url,
            "base": FIXED_BASE,
            "startedAt": time.time(),
        }
        return {"ok": True, "qrcode": qrcode, "url": url}

    def login_poll(self, qrcode: str, verify_code: str = "") -> Dict[str, Any]:
        with self._lock:
            login = self._login
        if not login or (qrcode and login.get("qrcode") != qrcode):
            return {"ok": False, "status": "expired", "message": "二维码已失效，请重新生成"}
        base = login.get("base") or FIXED_BASE
        endpoint = "ilink/bot/get_qrcode_status?qrcode=" + urllib.parse.quote(qrcode or login["qrcode"])
        if verify_code:
            endpoint += "&verify_code=" + urllib.parse.quote(verify_code)
        try:
            st = _req("GET", base, endpoint, timeout=LONG_POLL_TIMEOUT + 5)
        except Exception as exc:  # 长轮询超时按 wait 处理继续轮
            return {"ok": True, "status": "wait", "message": str(exc)}
        status = st.get("status") or "wait"

        if status == "scaned_but_redirect" and st.get("redirect_host"):
            login["base"] = "https://" + st["redirect_host"]
        if status == "confirmed":
            if not st.get("ilink_bot_id"):
                return {"ok": False, "status": "error", "message": "登录失败：缺少 ilink_bot_id"}
            with self._lock:
                acct = _read()
                acct.update({
                    "token": st.get("bot_token") or "",
                    "baseUrl": st.get("baseurl") or FIXED_BASE,
                    "ilinkBotId": st.get("ilink_bot_id") or "",
                    "userId": st.get("ilink_user_id") or "",
                    "enabled": True,
                    "loggedInAt": int(time.time() * 1000),
                })
                _write(acct)
            self._login = {}
            self._error = ""
            self.ensure_started()
            return {"ok": True, "status": "confirmed", "message": "已连接微信 ClawBot"}
        if status == "binded_redirect":
            self._login = {}
            with self._lock:
                acct = _read()
                acct["enabled"] = True
                _write(acct)
            self.ensure_started()
            return {"ok": True, "status": "confirmed", "message": "已连接过，无需重复扫码"}
        if status == "expired":
            self._login = {}
        return {"ok": True, "status": status, "message": st.get("errmsg") or ""}

    # ------------------------------------------------------------ 收消息

    def ensure_started(self) -> None:
        acct = self.account()
        if not acct.get("enabled") or not acct.get("token"):
            return
        with self._lock:
            if self._running:
                return
            self._running = True
            self._monitor = threading.Thread(target=self._loop, name="wechat-claw", daemon=True)
            self._monitor.start()

    def stop(self) -> None:
        with self._lock:
            self._running = False
            self._connected = False
        try:
            acct = self.account()
            if acct.get("token"):
                _req("POST", acct.get("baseUrl") or FIXED_BASE, "ilink/bot/msg/notifystop",
                     {"base_info": self._base_info()}, token=acct["token"], timeout=5)
        except Exception:
            pass

    def _base_info(self) -> Dict[str, Any]:
        return {"channel_version": CHANNEL_VERSION, "bot_agent": BOT_AGENT}

    def _loop(self) -> None:
        notified = False
        fail = 0
        while self._running:
            acct = self.account()
            if not acct.get("token"):
                break
            base = acct.get("baseUrl") or FIXED_BASE
            token = acct["token"]
            try:
                if not notified:
                    try:
                        _req("POST", base, "ilink/bot/msg/notifystart",
                             {"base_info": self._base_info()}, token=token, timeout=8)
                    except Exception:
                        pass
                    notified = True
                resp = _req(
                    "POST", base, "ilink/bot/getupdates",
                    {"get_updates_buf": acct.get("syncBuf") or "",
                     "base_info": self._base_info()},
                    token=token, timeout=LONG_POLL_TIMEOUT + 10,
                )
                self._connected = True
                self._error = ""
                fail = 0
                self._last_at = time.time()
                buf = resp.get("get_updates_buf")
                if buf:
                    with self._lock:
                        a = _read()
                        a["syncBuf"] = buf
                        _write(a)
                errcode = resp.get("errcode") or 0
                ret = resp.get("ret") or 0
                if errcode == -14 or ret == -14:
                    self._error = "微信会话已过期，请在设置里重新扫码登录"
                    self._connected = False
                    self._running = False
                    break
                for msg in resp.get("msgs") or []:
                    try:
                        self._on_message(msg, base, token)
                    except Exception as exc:
                        self._error = "处理消息出错：%s" % exc
            except Exception as exc:
                self._connected = False
                fail += 1
                self._error = "轮询出错：%s" % exc
                # 会话失效类错误通常表现为 401/404，交给下次循环重试
                time.sleep(min(30, 2 * fail))

    def _on_message(self, msg: Dict[str, Any], base: str, token: str) -> None:
        # 只处理用户发来的消息（0=NONE 1=USER 2=BOT）
        if msg.get("message_type") != 1:
            return
        mid = str(msg.get("message_id") or "")
        if mid and mid in self._seen:
            return
        if mid:
            self._seen.append(mid)
            if len(self._seen) > 200:
                self._seen = self._seen[-100:]
        sender = msg.get("from_user_id") or ""
        if not sender:
            return
        created = msg.get("create_time_ms") or 0
        if created and time.time() * 1000 - created > STALE_MSG_MS:
            return

        text = text_of(msg)
        context_token = msg.get("context_token") or ""
        if not text:
            if has_media(msg):
                self._reply(base, token, sender, context_token,
                            "暂只支持文字消息（图片/语音/文件等稍后支持）")
            return

        with self._lock:
            acct = _read()
        t = text.strip()
        if t.startswith("/"):
            self._command(base, token, sender, context_token, t, acct)
            return

        cid = self._cid_for(sender, acct)
        conv = store.get_conversation(cid)
        if conv is None:
            store.upsert_conversation({
                "id": cid,
                "title": "微信 · " + sender[-8:],
                "messages": [],
                "source": "wechat",
            })
        model = self._pick_model(sender, acct)
        if not model:
            self._reply(base, token, sender, context_token,
                        "电脑端还没配置可用模型，请先在 Minis Pro 电脑端选一个模型。")
            return

        # 同一微信账号同时只跑一条生成；生成放后台线程，保证长轮询不被卡住
        # （不然一条 30 秒的长回复会让整个账号的其它消息都排队）
        with self._lock:
            cur = self._workers.get(sender)
            if cur and cur.get("thread") and cur["thread"].is_alive():
                self._reply(base, token, sender, context_token,
                            "上一条还在回复中，稍等一下；发 /stop 可以停止。")
                return
            ev = threading.Event()
            th = threading.Thread(
                target=self._run_chat, args=(base, token, sender, context_token, text, cid, model, ev),
                name="wechat-chat", daemon=True,
            )
            self._workers[sender] = {"stop": ev, "thread": th}
            th.start()

    def _run_chat(self, base: str, token: str, sender: str, ctx: str,
                  text: str, cid: str, model: Dict[str, Any], stop: threading.Event) -> None:
        self._typing(base, token, sender, ctx, 1)
        try:
            try:
                res = self.app.chat_blocking(cid, text, model, stop=stop)
            finally:
                self._typing(base, token, sender, ctx, 2)
            if stop.is_set():
                self._reply(base, token, sender, ctx, "已停止生成。")
            elif res.get("error"):
                self._reply(base, token, sender, ctx, "出错了：%s" % res["error"])
            else:
                out = (res.get("text") or "").strip() or "（空回复）"
                self._reply(base, token, sender, ctx, out)
        except Exception as exc:
            self._reply(base, token, sender, ctx, "出错了：%s" % exc)
        finally:
            with self._lock:
                w = self._workers.get(sender)
                if w and w.get("stop") is stop:
                    self._workers.pop(sender, None)

    # ------------------------------------------------------------ 指令

    def _cid_for(self, sender: str, acct: Dict[str, Any]) -> str:
        return (acct.get("userSessions") or {}).get(sender) or ("wx_" + sender)

    def _set_cid(self, sender: str, cid: str) -> None:
        with self._lock:
            a = _read()
            us = a.get("userSessions") or {}
            us[sender] = cid
            a["userSessions"] = us
            _write(a)

    def _command(self, base: str, token: str, sender: str, ctx: str,
                 text: str, acct: Dict[str, Any]) -> None:
        parts = text.split(None, 1)
        cmd = parts[0].lower()
        arg = parts[1].strip() if len(parts) > 1 else ""
        say = lambda t: self._reply(base, token, sender, ctx, t)
        cid = self._cid_for(sender, acct)
        conv = store.get_conversation(cid)

        if cmd in ("/help", "/?", "/h"):
            say(
                "可用指令：\n"
                "【会话】\n"
                "/new [标题] 新建会话并切换过去\n"
                "/sessions 列出最近会话（带编号）\n"
                "/use <编号|标题关键字|id前缀> 切换到指定会话\n"
                "/rename <新标题> 重命名当前会话（别称 /title）\n"
                "/fork [标题] 复制当前会话并切换过去\n"
                "/history [条数] 查看当前会话最近消息（默认 6 条）\n"
                "/export [条数] 导出当前会话全文（默认 30 条）\n"
                "/undo [轮数] 撤回最近几轮对话（默认 1 轮）\n"
                "/search <关键字> 搜索全部会话\n"
                "/delete 删除当前会话（回到默认会话）\n"
                "/reset 清空当前会话上下文（保留会话，别称 /clear）\n"
                "【模型】\n"
                "/model 列出可用模型\n"
                "/model <模型名> 切换模型（按微信账号记忆）\n"
                "/provider [名字] 查看供应商及其模型\n"
                "/status 当前模型 + 当前会话\n"
                "/stop 停止正在生成的回复\n"
                "【其它】\n"
                "/whoami 查看我的微信用户 ID\n"
                "/help 本帮助"
            )
        elif cmd == "/new":
            nid = "wx_" + sender + "_" + secrets.token_hex(3)
            title = arg or ("微信会话 " + time.strftime("%m-%d %H:%M"))
            store.upsert_conversation({
                "id": nid, "title": title, "messages": [], "source": "wechat",
            })
            self._set_cid(sender, nid)
            say("已新建并切换到会话「%s」。之后的对话都进这个会话，发 /sessions 可切回。" % title)
        elif cmd in ("/sessions", "/ls"):
            items = [c for c in store.list_conversations()][:10]
            if not items:
                say("还没有任何会话，发 /new 或直接发消息即可开始。")
                return
            lines = []
            for i, c in enumerate(items, 1):
                mark = " ← 当前" if c.get("id") == cid else ""
                src = {"wechat": "微信"}.get(c.get("source") or "", "本机")
                n = len(c.get("messages") or [])
                lines.append("%d. %s（%s · %d 条）%s" % (i, c.get("title") or "未命名", src, n, mark))
            with self._lock:
                a = _read()
                ul = a.get("userLists") or {}
                ul[sender] = [c.get("id") for c in items]
                a["userLists"] = ul
                _write(a)
            say("最近会话（发 /use 编号 切换）：\n" + "\n".join(lines))
        elif cmd in ("/use", "/switch", "/cd"):
            if not arg:
                say("用法：/use 编号（先发 /sessions 看编号）或 /use 标题关键字")
                return
            with self._lock:
                a = _read()
                listed = (a.get("userLists") or {}).get(sender) or []
            target = None
            if arg.isdigit():
                idx = int(arg) - 1
                if 0 <= idx < len(listed):
                    target = store.get_conversation(listed[idx])
            if target is None:
                allc = store.list_conversations()
                low = arg.lower()
                for c in allc:
                    if (c.get("id") or "").lower().startswith(low):
                        target = c
                        break
                if target is None:
                    for c in allc:
                        if low in (c.get("title") or "").lower():
                            target = c
                            break
            if target is None:
                say("没找到会话「%s」，发 /sessions 看可选列表" % arg)
                return
            self._set_cid(sender, target["id"])
            say("已切换到会话「%s」，之后的对话都进这里。" % (target.get("title") or target["id"]))
        elif cmd in ("/rename", "/title"):
            if not arg:
                say("用法：/rename 新标题")
                return
            if conv is None:
                say("当前还没有会话，先发一条消息或 /new。")
                return
            conv["title"] = arg[:60]
            store.upsert_conversation(conv)
            say("已重命名为「%s」" % conv["title"])
        elif cmd == "/history":
            if conv is None:
                say("当前会话是空的。")
                return
            try:
                n = max(1, min(20, int(arg))) if arg else 6
            except ValueError:
                n = 6
            msgs = (conv.get("messages") or [])[-n:]
            if not msgs:
                say("当前会话还没有消息。")
                return
            lines = []
            for m in msgs:
                who = "你" if m.get("role") == "user" else "AI"
                body = (m.get("text") or "").strip().replace("\n", " ")
                if len(body) > 200:
                    body = body[:200] + "…"
                lines.append("%s：%s" % (who, body))
            say("「%s」最近 %d 条：\n%s" % (conv.get("title") or "会话", len(msgs), "\n".join(lines)))
        elif cmd in ("/undo", "/u"):
            if conv is None or not (conv.get("messages") or []):
                say("当前会话是空的，没有可撤回的内容。")
                return
            try:
                rounds = max(1, min(10, int(arg))) if arg else 1
            except ValueError:
                rounds = 1
            msgs = list(conv.get("messages") or [])
            cut = min(len(msgs), rounds * 2)
            removed = msgs[-cut:]
            conv["messages"] = msgs[:-cut]
            store.upsert_conversation(conv)
            say("已撤回最近 %d 条消息（%d 轮）。" % (cut, rounds))
        elif cmd == "/fork":
            if conv is None:
                say("当前没有会话可复制。")
                return
            nid = "wx_" + sender + "_" + secrets.token_hex(3)
            title = arg or ((conv.get("title") or "会话") + "（副本）")
            store.upsert_conversation({
                "id": nid,
                "title": title[:60],
                "messages": [dict(m) for m in (conv.get("messages") or [])],
                "source": conv.get("source") or "wechat",
            })
            self._set_cid(sender, nid)
            say("已复制为「%s」并切换过去（%d 条消息）。" % (title[:60], len(conv.get("messages") or [])))
        elif cmd == "/export":
            if conv is None or not (conv.get("messages") or []):
                say("当前会话还没有消息可导出。")
                return
            try:
                n = max(1, min(60, int(arg))) if arg else 30
            except ValueError:
                n = 30
            msgs = (conv.get("messages") or [])[-n:]
            lines = ["# %s（%d 条）" % (conv.get("title") or "会话", len(msgs))]
            for m in msgs:
                who = "你" if m.get("role") == "user" else "AI"
                body = (m.get("text") or "").strip()
                if len(body) > 600:
                    body = body[:600] + "…"
                lines.append("%s：%s" % (who, body))
            say("\n".join(lines))
        elif cmd == "/search":
            if not arg:
                say("用法：/search 关键字（搜会话标题和消息内容）")
                return
            low = arg.lower()
            hits = []
            for c in store.list_conversations():
                title_hit = low in (c.get("title") or "").lower()
                snippet = ""
                for m in reversed(c.get("messages") or []):
                    t = (m.get("text") or "")
                    if low in t.lower():
                        i = t.lower().find(low)
                        snippet = t[max(0, i - 30): i + 60].replace("\n", " ")
                        break
                if title_hit or snippet:
                    hits.append((c, snippet))
                if len(hits) >= 8:
                    break
            if not hits:
                say("没搜到包含「%s」的会话。" % arg)
                return
            with self._lock:
                a = _read()
                ul = a.get("userLists") or {}
                ul[sender] = [c.get("id") for c, _ in hits]
                a["userLists"] = ul
                _write(a)
            lines = []
            for i, (c, snip) in enumerate(hits, 1):
                cur = " ← 当前" if c.get("id") == cid else ""
                s2 = ("\n   「%s…」" % snip[:60]) if snip else ""
                lines.append("%d. %s%s%s" % (i, c.get("title") or "未命名", cur, s2))
            say("搜索到 %d 个会话（/use 编号 切换）：\n%s" % (len(hits), "\n".join(lines)))
        elif cmd == "/stop":
            with self._lock:
                w = self._workers.get(sender)
            if w and w.get("thread") and w["thread"].is_alive():
                w["stop"].set()
                say("已请求停止生成，稍等片刻。")
            else:
                say("当前没有正在生成的回复。")
        elif cmd == "/provider":
            models = self.app.models()
            groups: Dict[str, List[str]] = {}
            for m in models:
                if m.get("source") == "provider":
                    pid = m.get("providerId") or "?"
                    pname = next((p.get("name") for p in store.list_providers() if p.get("id") == pid), None) or pid
                    groups.setdefault(pname, []).append(m.get("id") or "")
                else:
                    groups.setdefault("OpenCode", []).append(m.get("id") or "")
            if not groups:
                say("还没有可用的供应商/模型。")
                return
            if not arg:
                lines = []
                for name, ids in groups.items():
                    lines.append("· %s（%d 个模型）" % (name, len(ids)))
                say("供应商列表（/provider 名字 看模型）：\n" + "\n".join(lines))
                return
            low = arg.lower()
            hit = None
            for name in groups:
                if name.lower() == low or low in name.lower():
                    hit = name
                    break
            if hit is None:
                say("没找到供应商「%s」，发 /provider 查看列表" % arg)
                return
            ids = groups[hit][:30]
            say("供应商「%s」的模型（/model 模型名 切换）：\n%s"
                % (hit, "\n".join("· " + i for i in ids)))
        elif cmd in ("/delete", "/del"):
            if conv is None:
                say("当前没有可删除的会话。")
                return
            store.delete_conversation(cid)
            self._set_cid(sender, "wx_" + sender)
            say("已删除会话「%s」，已切回默认会话。" % (conv.get("title") or cid))
        elif cmd in ("/reset", "/clear"):
            target_cid = cid
            title = (conv.get("title") if conv else None) or ("微信 · " + sender[-8:])
            store.upsert_conversation({
                "id": target_cid, "title": title, "messages": [],
                "source": (conv or {}).get("source") or "wechat",
            })
            say("已清空「%s」的上下文，可以重新开始聊了。" % title)
        elif cmd in ("/model", "/models"):
            models = self.app.models()
            if not arg:
                ids = [m.get("id") or "" for m in models][:30]
                cur = (self._pick_model(sender, acct) or {}).get("id") or ""
                lines = [("· " + i + (" ← 当前" if i == cur else "")) for i in ids]
                say("可选模型（发 /model 模型名 切换）：\n" + "\n".join(lines))
                return
            hit = None
            low = arg.lower()
            for m in models:
                if (m.get("id") or "").lower() == low:
                    hit = m
                    break
            if hit is None:
                for m in models:
                    if low in (m.get("id") or "").lower():
                        hit = m
                        break
            if hit is None:
                say("没找到模型「%s」，发 /model 查看可选列表" % arg)
                return
            with self._lock:
                a = _read()
                um = a.get("userModels") or {}
                um[sender] = hit.get("id")
                a["userModels"] = um
                _write(a)
            say("已切换到模型 %s" % hit.get("id"))
        elif cmd == "/status":
            model = self._pick_model(sender, acct)
            n = len((conv or {}).get("messages") or [])
            say(
                "模型：%s\n会话：%s（%d 条消息）\n微信账号：%s"
                % ((model or {}).get("id") or "（未配置）",
                   (conv or {}).get("title") or "（尚未开始）", n, sender)
            )
        elif cmd == "/whoami":
            acct2 = _read()
            say("你的微信用户 ID：%s\n绑定机器人：%s" % (sender, acct2.get("ilinkBotId") or "—"))
        else:
            say("未知指令 %s，发 /help 查看全部可用指令" % cmd)

    # ------------------------------------------------------------ 发送

    def _pick_model(self, sender: str, acct: Dict[str, Any]) -> Optional[Dict[str, Any]]:
        models = self.app.models()
        if not models:
            return None
        want = (acct.get("userModels") or {}).get(sender) or acct.get("defaultModel") \
            or config.load().get("lastModel") or ""
        if want:
            for m in models:
                if m.get("id") == want:
                    return m
        return models[0]

    def _typing(self, base: str, token: str, user: str, ctx: str, status: int) -> None:
        try:
            key = user + "|" + ctx
            ticket = (self._typing_config.get(key) or {}).get("ticket")
            if not ticket:
                cfg = _req("POST", base, "ilink/bot/getconfig",
                           {"ilink_user_id": user, "context_token": ctx,
                            "base_info": self._base_info()},
                           token=token, timeout=8)
                ticket = cfg.get("typing_ticket") or ""
                if ticket:
                    self._typing_config[key] = {"ticket": ticket}
            if ticket:
                _req("POST", base, "ilink/bot/sendtyping",
                     {"ilink_user_id": user, "typing_ticket": ticket, "status": status,
                      "base_info": self._base_info()},
                     token=token, timeout=8)
        except Exception:
            pass

    def _reply(self, base: str, token: str, to: str, context_token: str, text: str) -> None:
        for chunk in split_text(text, MAX_REPLY_LEN):
            self._send_one(base, token, to, context_token, chunk)

    def _send_one(self, base: str, token: str, to: str, context_token: str, text: str) -> None:
        msg = {
            "to_user_id": to,
            "client_id": "minis-" + secrets.token_hex(8),
            "message_type": 2,  # BOT
            "message_state": 2,  # FINISH
            "item_list": [{"type": 1, "text_item": {"text": text}}],
        }
        if context_token:
            msg["context_token"] = context_token
        body = {"msg": msg, "base_info": self._base_info()}
        try:
            resp = _req("POST", base, "ilink/bot/sendmessage", body, token=token, timeout=15)
            if resp.get("ret") not in (None, 0):
                self._error = "发送失败 ret=%s %s" % (resp.get("ret"), resp.get("errmsg") or "")
        except Exception as exc:
            self._error = "发送失败：%s" % exc


def text_of(msg: Dict[str, Any]) -> str:
    items = msg.get("item_list") or []
    for it in items:
        if it.get("type") == 1:
            return (it.get("text_item") or {}).get("text") or ""
    return ""


def has_media(msg: Dict[str, Any]) -> bool:
    for it in msg.get("item_list") or []:
        if it.get("type") in (2, 3, 4, 5):
            return True
    return False


def split_text(text: str, limit: int) -> List[str]:
    text = text.strip()
    if not text:
        return []
    out: List[str] = []
    while len(text) > limit:
        cut = text.rfind("\n", 0, limit)
        if cut < limit // 2:
            cut = limit
        out.append(text[:cut])
        text = text[cut:].lstrip("\n")
    if text:
        out.append(text)
    return out
