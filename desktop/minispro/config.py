"""全局配置：路径、首次启动的配对码、监听参数。

设计原则：
- 只有一个 JSON 文件，用户可以手动改，出问题删掉就回到默认；
- 不把密钥写进日志，日志里一律脱敏；
- 适配 3.8+（Deepin 20 自带 3.7/3.8，Ubuntu 20.04 是 3.8）。
"""

from __future__ import annotations

import json
import os
import secrets
import socket
import string
import threading
from typing import Any, Dict


APP_NAME = "minispro"


def home_dir() -> str:
    """数据目录。MINISPRO_HOME 优先，方便测试与便携安装。"""
    env = os.environ.get("MINISPRO_HOME")
    if env:
        base = env
    else:
        base = os.path.join(
            os.environ.get("XDG_DATA_HOME") or os.path.expanduser("~/.local/share"),
            APP_NAME,
        )
    os.makedirs(base, exist_ok=True)
    os.makedirs(os.path.join(base, "logs"), exist_ok=True)
    return base


def config_path() -> str:
    return os.path.join(home_dir(), "config.json")


DEFAULT_CONFIG: Dict[str, Any] = {
    "deviceName": "",
    "port": 8720,
    "bind": "0.0.0.0",
    "token": "",
    "pairCode": "",
    # container：在隔离环境里干活；host：直接用本机环境
    "workMode": "host",
    "containerRuntime": "auto",
    # 手机端连上来时自动把对话/供应商合并过来
    "autoSync": True,
    "theme": "dark",
    "opencodePath": "",
    "lastModel": "",
}

_lock = threading.RLock()


def _random_code(n: int = 6) -> str:
    alphabet = string.ascii_uppercase + string.digits
    return "".join(secrets.choice(alphabet) for _ in range(n))


def _default_device_name() -> str:
    try:
        return socket.gethostname() or "Linux"
    except Exception:
        return "Linux"


def load() -> Dict[str, Any]:
    with _lock:
        data = dict(DEFAULT_CONFIG)
        path = config_path()
        if os.path.exists(path):
            try:
                with open(path, "r", encoding="utf-8") as f:
                    raw = json.load(f)
                if isinstance(raw, dict):
                    data.update(raw)
            except Exception:
                # 配置损坏不该让服务起不来：备份一份，用默认值继续
                try:
                    os.replace(path, path + ".broken")
                except Exception:
                    pass
        if not data.get("deviceName"):
            data["deviceName"] = _default_device_name()
        if not data.get("token"):
            data["token"] = secrets.token_urlsafe(32)
        if not data.get("pairCode"):
            data["pairCode"] = _random_code()
        save(data)
        return data


def save(data: Dict[str, Any]) -> None:
    with _lock:
        path = config_path()
        tmp = path + ".tmp"
        with open(tmp, "w", encoding="utf-8") as f:
            json.dump(data, f, ensure_ascii=False, indent=2)
            f.flush()
            os.fsync(f.fileno())
        os.replace(tmp, path)
        try:
            os.chmod(path, 0o600)
        except Exception:
            pass


def update(**kwargs: Any) -> Dict[str, Any]:
    with _lock:
        data = load()
        data.update(kwargs)
        save(data)
        return data


def rotate_pair_code() -> str:
    code = _random_code()
    update(pairCode=code)
    return code


def lan_addresses() -> list:
    """本机局域网地址，给手机端填。连不上的网卡会抛异常，这里全部吞掉。"""
    out = []
    try:
        s = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
        try:
            s.connect(("8.8.8.8", 80))
            ip = s.getsockname()[0]
            if ip and not ip.startswith("127."):
                out.append(ip)
        finally:
            s.close()
    except Exception:
        pass
    try:
        for info in socket.getaddrinfo(socket.gethostname(), None, socket.AF_INET):
            ip = info[4][0]
            if ip and not ip.startswith("127.") and ip not in out:
                out.append(ip)
    except Exception:
        pass
    return out


def url_for(ip: str = "127.0.0.1") -> str:
    cfg = load()
    return "http://%s:%d" % (ip, int(cfg.get("port") or 8720))
