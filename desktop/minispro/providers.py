"""自定义供应商转发（OpenAI 兼容）。

与手机端号池的差别：这里一个供应商就是一个地址 + 一把 Key，不做多 Key 轮换
（轮换在手机端的号池里，电脑端只负责把手机端同步过来的配置用起来）。

支持：
- 自定义 Host 请求头（有些中转站按域名分流）
- SSE 流式增量（content / reasoning_content）
- 非流式响应兜底
"""

from __future__ import annotations

import json
import urllib.error
import urllib.request
from typing import Any, Callable, Dict, List


class ProviderError(RuntimeError):
    pass


def _headers(p: Dict[str, Any]) -> Dict[str, str]:
    h = {
        "Content-Type": "application/json",
        "Accept": "text/event-stream",
        "User-Agent": "minispro/1.0",
    }
    key = (p.get("apiKey") or "").strip()
    if key:
        h["Authorization"] = "Bearer " + key
    host = (p.get("hostHeader") or "").strip()
    if host:
        h["Host"] = host
    return h


def chat(
    provider: Dict[str, Any],
    model_id: str,
    messages: List[Dict[str, str]],
    on_delta: Callable[[str, str], None],
    should_stop: Callable[[], bool] = lambda: False,
) -> Dict[str, Any]:
    base = (provider.get("baseUrl") or "").rstrip("/")
    if not base:
        return {"error": "这个供应商没有填接口地址"}
    url = base + "/chat/completions"
    payload = {"model": model_id, "messages": messages, "stream": True}
    req = urllib.request.Request(
        url,
        data=json.dumps(payload, ensure_ascii=False).encode("utf-8"),
        headers=_headers(provider),
        method="POST",
    )
    out = {"text": "", "reasoning": "", "usage": {}, "error": ""}
    try:
        resp = urllib.request.urlopen(req, timeout=300)
    except urllib.error.HTTPError as exc:
        body = exc.read().decode("utf-8", "replace")
        return {"error": _friendly(exc.code, body)}
    except Exception as exc:
        return {"error": "连不上供应商：%s" % exc}

    ctype = (resp.headers.get("Content-Type") or "").lower()
    try:
        if "text/event-stream" not in ctype:
            raw = resp.read().decode("utf-8", "replace")
            return _parse_plain(raw, out, on_delta)

        for raw in resp:
            if should_stop():
                break
            line = raw.decode("utf-8", "replace").strip()
            if not line or line.startswith(":"):
                continue
            if not line.startswith("data:"):
                continue
            data = line[5:].strip()
            if data == "[DONE]":
                break
            try:
                obj = json.loads(data)
            except Exception:
                continue
            _consume(obj, out, on_delta)
    except Exception as exc:
        if not out["text"]:
            out["error"] = "读取流失败：%s" % exc
    finally:
        try:
            resp.close()
        except Exception:
            pass
    return out


def _consume(obj: Dict[str, Any], out: Dict[str, Any], on_delta: Callable[[str, str], None]) -> None:
    if not isinstance(obj, dict):
        return
    usage = obj.get("usage")
    if isinstance(usage, dict):
        inp = int(usage.get("prompt_tokens") or 0)
        outp = int(usage.get("completion_tokens") or 0)
        out["usage"] = {"input": inp, "output": outp, "total": inp + outp}
    choices = obj.get("choices")
    if not isinstance(choices, list) or not choices:
        return
    ch = choices[0] if isinstance(choices[0], dict) else {}
    delta = ch.get("delta") if isinstance(ch.get("delta"), dict) else {}
    if not delta:
        msg = ch.get("message") if isinstance(ch.get("message"), dict) else {}
        delta = msg
    text = delta.get("content")
    if isinstance(text, str) and text:
        out["text"] += text
        on_delta("text", text)
    reason = delta.get("reasoning_content") or delta.get("reasoning")
    if isinstance(reason, str) and reason:
        out["reasoning"] += reason
        on_delta("reasoning", reason)


def _parse_plain(raw: str, out: Dict[str, Any], on_delta: Callable[[str, str], None]) -> Dict[str, Any]:
    try:
        obj = json.loads(raw)
    except Exception:
        return {"error": "供应商返回的不是 JSON：%s" % raw[:200]}
    if isinstance(obj, dict) and obj.get("error"):
        err = obj["error"]
        msg = err.get("message") if isinstance(err, dict) else str(err)
        return {"error": str(msg)[:400]}
    _consume(obj, out, on_delta)
    return out


def _friendly(code: int, body: str) -> str:
    text = body[:400]
    try:
        obj = json.loads(body)
        if isinstance(obj, dict):
            err = obj.get("error")
            if isinstance(err, dict) and err.get("message"):
                text = str(err["message"])[:400]
            elif isinstance(err, str):
                text = err[:400]
    except Exception:
        pass
    if code == 401:
        return "Key 无效或已撤销（401）：%s" % text
    if code == 402 or "insufficient" in text.lower() or "余额" in text:
        return "额度不足（%s）：%s" % (code, text)
    if code == 403:
        return "被拒绝（403）：%s。如果地址是 IP 直连，试试在供应商里填自定义 Host 头。" % text
    if code == 404:
        return "接口地址不对（404）：确认填到了 /v1 这一层"
    return "HTTP %s：%s" % (code, text)
