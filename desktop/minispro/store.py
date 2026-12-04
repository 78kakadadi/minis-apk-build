"""本地存储：对话、供应商、远程主机。

为什么用 JSON 而不是 SQLite：
- 手机端与本机要做「整表同步」，JSON 直接当交换格式，省一层映射；
- 单个用户的对话量在几万条以内，全量读写完全够用；
- 出问题可以用编辑器直接看，不用装 sqlite 工具。

并发：一个进程内多线程 + 后台机器人，统一用 RLock 串行化。原子写走 tmp + rename。
"""

from __future__ import annotations

import json
import os
import threading
import time
import uuid
from typing import Any, Dict, List, Optional

from . import config


_lock = threading.RLock()


def _path(name: str) -> str:
    return os.path.join(config.home_dir(), name)


def _read(name: str) -> Dict[str, Any]:
    path = _path(name)
    if not os.path.exists(path):
        return {}
    try:
        with open(path, "r", encoding="utf-8") as f:
            data = json.load(f)
        return data if isinstance(data, dict) else {}
    except Exception:
        try:
            os.replace(path, path + ".broken")
        except Exception:
            pass
        return {}


def _write(name: str, data: Dict[str, Any]) -> None:
    path = _path(name)
    tmp = path + ".tmp"
    with open(tmp, "w", encoding="utf-8") as f:
        json.dump(data, f, ensure_ascii=False)
        f.flush()
        os.fsync(f.fileno())
    os.replace(tmp, path)


def now_ms() -> int:
    return int(time.time() * 1000)


def new_id(prefix: str = "") -> str:
    raw = uuid.uuid4().hex[:12]
    return (prefix + "_" + raw) if prefix else raw


# ---------------------------------------------------------------- 对话


def list_conversations() -> List[Dict[str, Any]]:
    with _lock:
        data = _read("conversations.json")
        items = data.get("conversations") or []
        items = [c for c in items if isinstance(c, dict)]
        items.sort(key=lambda c: c.get("updatedAt") or 0, reverse=True)
        return items


def get_conversation(cid: str) -> Optional[Dict[str, Any]]:
    for c in list_conversations():
        if c.get("id") == cid:
            return c
    return None


def upsert_conversation(conv: Dict[str, Any]) -> Dict[str, Any]:
    with _lock:
        data = _read("conversations.json")
        items = [c for c in (data.get("conversations") or []) if isinstance(c, dict)]
        conv = dict(conv)
        conv.setdefault("id", new_id("c"))
        conv.setdefault("createdAt", now_ms())
        conv["updatedAt"] = now_ms()
        for i, c in enumerate(items):
            if c.get("id") == conv["id"]:
                items[i] = conv
                break
        else:
            items.append(conv)
        data["conversations"] = items
        _write("conversations.json", data)
        return conv


def delete_conversation(cid: str) -> bool:
    with _lock:
        data = _read("conversations.json")
        items = [c for c in (data.get("conversations") or []) if isinstance(c, dict)]
        kept = [c for c in items if c.get("id") != cid]
        if len(kept) == len(items):
            return False
        data["conversations"] = kept
        _write("conversations.json", data)
        return True


def append_message(cid: str, message: Dict[str, Any]) -> Dict[str, Any]:
    with _lock:
        conv = get_conversation(cid)
        if conv is None:
            conv = {"id": cid, "title": "新对话", "messages": []}
        msgs = list(conv.get("messages") or [])
        message = dict(message)
        message.setdefault("id", new_id("m"))
        message.setdefault("at", now_ms())
        msgs.append(message)
        conv["messages"] = msgs
        if not conv.get("title") or conv.get("title") == "新对话":
            if message.get("role") == "user" and message.get("text"):
                conv["title"] = str(message["text"])[:24]
        upsert_conversation(conv)
        # 返回的是这条消息，不是会话：调用方要拿 messageId 去更新流式结果
        return message


def update_message(cid: str, mid: str, patch: Dict[str, Any]) -> Optional[Dict[str, Any]]:
    with _lock:
        conv = get_conversation(cid)
        if conv is None:
            return None
        msgs = list(conv.get("messages") or [])
        out = None
        for m in msgs:
            if m.get("id") == mid:
                m.update(patch)
                out = m
                break
        if out is not None:
            conv["messages"] = msgs
            upsert_conversation(conv)
        return out


def merge_conversations(remote: List[Dict[str, Any]]) -> Dict[str, int]:
    """按 updatedAt 取新，缺的补上。

    不做「删除同步」：手机端删掉的对话不该在电脑上复活，但反过来电脑删掉的
    也不该被手机端推回来。折中做法是手机端删除时把对话标记 tombstone=true，
    这里见到 tombstone 就删掉本地同 id。
    """
    added = 0
    updated = 0
    removed = 0
    with _lock:
        data = _read("conversations.json")
        items = [c for c in (data.get("conversations") or []) if isinstance(c, dict)]
        index = {c.get("id"): i for i, c in enumerate(items)}
        for r in remote:
            if not isinstance(r, dict) or not r.get("id"):
                continue
            rid = r["id"]
            if r.get("tombstone"):
                if rid in index:
                    items[index[rid]] = None  # type: ignore[assignment]
                    removed += 1
                continue
            if rid not in index:
                items.append(r)
                index[rid] = len(items) - 1
                added += 1
            else:
                i = index[rid]
                cur = items[i]
                if int(r.get("updatedAt") or 0) > int(cur.get("updatedAt") or 0):
                    items[i] = r
                    updated += 1
        data["conversations"] = [c for c in items if c]
        _write("conversations.json", data)
    return {"added": added, "updated": updated, "removed": removed}


# ---------------------------------------------------------------- 供应商


def list_providers() -> List[Dict[str, Any]]:
    with _lock:
        data = _read("providers.json")
        return [p for p in (data.get("providers") or []) if isinstance(p, dict)]


def replace_providers(items: List[Dict[str, Any]]) -> List[Dict[str, Any]]:
    with _lock:
        clean = []
        for p in items:
            if not isinstance(p, dict) or not p.get("id"):
                continue
            clean.append(
                {
                    "id": p["id"],
                    "name": p.get("name") or p["id"],
                    "baseUrl": (p.get("baseUrl") or "").rstrip("/"),
                    "apiKey": p.get("apiKey") or "",
                    "hostHeader": p.get("hostHeader") or "",
                    "models": p.get("models") or [],
                    "enabled": bool(p.get("enabled", True)),
                    "updatedAt": int(p.get("updatedAt") or now_ms()),
                }
            )
        _write("providers.json", {"providers": clean})
        return clean


def upsert_provider(item: Dict[str, Any]) -> List[Dict[str, Any]]:
    with _lock:
        items = list_providers()
        pid = item.get("id") or new_id("p")
        item["id"] = pid
        item["updatedAt"] = now_ms()
        for i, p in enumerate(items):
            if p.get("id") == pid:
                merged = dict(p)
                merged.update(item)
                items[i] = merged
                break
        else:
            items.append(item)
        return replace_providers(items)


def delete_provider(pid: str) -> List[Dict[str, Any]]:
    with _lock:
        return replace_providers([p for p in list_providers() if p.get("id") != pid])


# ---------------------------------------------------------------- 远程主机


def list_hosts() -> List[Dict[str, Any]]:
    with _lock:
        data = _read("hosts.json")
        return [h for h in (data.get("hosts") or []) if isinstance(h, dict)]


def upsert_host(item: Dict[str, Any]) -> List[Dict[str, Any]]:
    with _lock:
        items = list_hosts()
        hid = item.get("id") or new_id("h")
        item["id"] = hid
        for i, h in enumerate(items):
            if h.get("id") == hid:
                merged = dict(h)
                merged.update(item)
                items[i] = merged
                break
        else:
            items.append(item)
        _write("hosts.json", {"hosts": items})
        return items


def delete_host(hid: str) -> List[Dict[str, Any]]:
    with _lock:
        items = [h for h in list_hosts() if h.get("id") != hid]
        _write("hosts.json", {"hosts": items})
        return items
