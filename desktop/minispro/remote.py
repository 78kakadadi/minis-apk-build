"""远程主机：探测、安装 Minis Pro、执行命令。

两条路径（对应用户的要求）：
1. 远程没装 Minis Pro → 只看 OS/架构，装不了就降级成 SSH：命令仍在远程跑，
   对话存在本地；AI 的工具调用走 `ssh host bash -lc '<cmd>'`。
2. 远程装了 Minis Pro → 直接代理它的 /api/chat，远程自己跑 opencode，
   手机端看到的是同一个对话（通过 /api/sync 对齐）。

安装包从本仓库的 Release `desktop-latest` 取，按 dpkg 架构挑。电脑端先下载再
scp 过去，避免远程没有外网或代理配置不一致。
"""

from __future__ import annotations

import os
import platform
import shlex
import shutil
import subprocess
import tempfile
import urllib.request
from typing import Any, Callable, Dict, List, Optional, Tuple

RELEASE_BASE = (
    "https://github.com/78kakadadi/minis-apk-build/releases/download/desktop-latest"
)

Progress = Callable[[int, str], None]


def _which(name: str) -> str:
    return shutil.which(name) or ""


def ssh_available() -> bool:
    return bool(_which("ssh"))


def _ssh_opts(host: Dict[str, Any]) -> List[str]:
    opts = [
        "-o",
        "BatchMode=yes",
        "-o",
        "StrictHostKeyChecking=accept-new",
        "-o",
        "ConnectTimeout=%d" % int(host.get("connectTimeout") or 6),
        "-o",
        "ServerAliveInterval=15",
    ]
    key = host.get("keyPath") or ""
    if key:
        opts += ["-i", os.path.expanduser(key)]
    return opts


def target(host: Dict[str, Any]) -> str:
    user = host.get("user") or ""
    addr = host.get("address") or ""
    return ("%s@%s" % (user, addr)) if user else addr


def run(host: Dict[str, Any], command: str, timeout: int = 25) -> Tuple[int, str]:
    """在远程执行一条命令，返回 (code, output)。"""
    if not ssh_available():
        return 127, "本机没有 ssh 客户端，请先安装 openssh-client"
    args = ["ssh"] + _ssh_opts(host)
    port = int(host.get("port") or 22)
    if port != 22:
        args += ["-p", str(port)]
    args += [target(host), command]
    try:
        p = subprocess.run(
            args,
            stdout=subprocess.PIPE,
            stderr=subprocess.STDOUT,
            timeout=timeout,
        )
        return p.returncode, p.stdout.decode("utf-8", "replace")
    except subprocess.TimeoutExpired:
        return 124, "连接超时"
    except Exception as exc:
        return 1, str(exc)


def scp_to(host: Dict[str, Any], local: str, remote: str, timeout: int = 600) -> Tuple[int, str]:
    args = ["scp"] + _ssh_opts(host)
    port = int(host.get("port") or 22)
    if port != 22:
        args += ["-P", str(port)]
    args += [local, "%s:%s" % (target(host), remote)]
    try:
        p = subprocess.run(args, stdout=subprocess.PIPE, stderr=subprocess.STDOUT, timeout=timeout)
        return p.returncode, p.stdout.decode("utf-8", "replace")
    except Exception as exc:
        return 1, str(exc)


PROBE_SCRIPT = r"""
set -e
echo "OS=$(uname -s)"
echo "ARCH=$(uname -m)"
if [ -r /etc/os-release ]; then
  . /etc/os-release
  echo "DISTRO_ID=${ID:-}"
  echo "DISTRO_LIKE=${ID_LIKE:-}"
  echo "DISTRO_NAME=${PRETTY_NAME:-$NAME}"
fi
for p in /opt/minispro/bin/minispro /usr/bin/minispro /usr/local/bin/minispro; do
  if [ -x "$p" ]; then echo "MINISPRO=$p"; break; fi
done
if command -v minispro >/dev/null 2>&1; then echo "MINISPRO_PATH=$(command -v minispro)"; fi
if [ -d /opt/minispro ]; then echo "MINISPRO_DIR=1"; fi
"""


def probe(host: Dict[str, Any]) -> Dict[str, Any]:
    """探测远程：系统、架构、是否已装 Minis Pro。

    返回结构直接给界面用，字段名保持稳定。
    """
    code, out = run(host, PROBE_SCRIPT, timeout=int(host.get("connectTimeout") or 6) + 12)
    info = {
        "online": code == 0,
        "code": code,
        "raw": out.strip()[:2000],
        "os": "",
        "arch": "",
        "distro": "",
        "distroName": "",
        "installed": False,
        "minisPath": "",
        "family": "",
        "debArch": "",
        "error": "",
    }
    if code != 0:
        info["error"] = _friendly_ssh_error(out)
        return info
    for line in out.splitlines():
        if not line.strip() or "=" not in line:
            continue
        k, v = line.split("=", 1)
        k = k.strip()
        v = v.strip()
        if k == "OS":
            info["os"] = v
        elif k == "ARCH":
            info["arch"] = v
        elif k == "DISTRO_ID":
            info["distro"] = v
        elif k == "DISTRO_NAME":
            info["distroName"] = v
        elif k == "DISTRO_LIKE":
            info.setdefault("_like", v)
        elif k in ("MINISPRO", "MINISPRO_PATH"):
            info["installed"] = True
            info["minisPath"] = v
    like = (info.get("_like") or "").lower()
    distro = (info.get("distro") or "").lower()
    if "deepin" in distro or "deepin" in like or "uos" in like:
        info["family"] = "deepin"
    elif distro in ("ubuntu", "debian", "linuxmint", "kali", "pop") or "ubuntu" in like or "debian" in like:
        info["family"] = "ubuntu"
    else:
        info["family"] = "unknown"
    arch = (info.get("arch") or "").lower()
    if arch in ("x86_64", "amd64"):
        info["debArch"] = "amd64"
    elif arch in ("aarch64", "arm64"):
        info["debArch"] = "arm64"
    else:
        info["debArch"] = ""
    info.pop("_like", None)
    if not info["debArch"]:
        info["error"] = "不支持的 CPU 架构：%s（只支持 x86_64 与 aarch64）" % (arch or "未知")
    elif info["family"] == "unknown":
        info["error"] = "不是 Deepin 系或 Ubuntu 系发行版，只能走 SSH 模式"
    return info


def _friendly_ssh_error(out: str) -> str:
    low = (out or "").lower()
    if "permission denied" in low:
        return "SSH 认证失败：请先把公钥加到远程的 ~/.ssh/authorized_keys，或在主机设置里指定私钥"
    if "connection refused" in low:
        return "远程拒绝了连接：确认 sshd 在跑、端口对不对"
    if "no route to host" in low or "timed out" in low or "timeout" in low:
        return "连不上：检查 IP、是否同网段、防火墙"
    if "host key verification failed" in low:
        return "主机指纹变了：用 ssh-keygen -R 清掉旧记录再试"
    if "command not found" in low or "not found" in low:
        return "远程缺少 sudo/dpkg 等基础命令"
    return (out or "未知错误").strip()[:300]


# ---------------------------------------------------------------- 安装


def asset_name(deb_arch: str, version: str) -> str:
    return "minispro_%s_%s.deb" % (version, deb_arch)


def download_deb(deb_arch: str, version: str, dest_dir: str, on_progress: Progress) -> str:
    name = asset_name(deb_arch, version)
    url = "%s/%s" % (RELEASE_BASE, name)
    dest = os.path.join(dest_dir, name)
    on_progress(5, "下载安装包 %s" % name)

    def hook(blocks: int, block_size: int, total: int) -> None:
        if total <= 0:
            return
        pct = min(45, 5 + int(blocks * block_size * 40 / total))
        on_progress(pct, "下载中 %d%%" % pct)

    urllib.request.urlretrieve(url, dest, hook)
    size = os.path.getsize(dest)
    if size < 1024 * 100:
        raise RuntimeError("安装包太小（%d 字节），下载可能失败了" % size)
    on_progress(48, "安装包已下载（%.1f MB）" % (size / 1048576.0))
    return dest


SUDO_PREFIX = (
    "if [ \"$(id -u)\" = 0 ]; then SUDO=; "
    "elif sudo -n true 2>/dev/null; then SUDO='sudo -n'; "
    "else echo 'NO_SUDO'; exit 3; fi; "
)


def install(host: Dict[str, Any], version: str, on_progress: Progress) -> Dict[str, Any]:
    """完整安装流程。同步阻塞，调用方负责放到线程里跑。"""
    on_progress(2, "正在探测远程系统…")
    info = probe(host)
    if not info.get("online"):
        return {"ok": False, "error": info.get("error") or "连不上", "info": info}
    if not info.get("debArch"):
        return {"ok": False, "error": info.get("error"), "info": info}
    if info.get("installed"):
        on_progress(100, "远程已经装了 Minis Pro：%s" % info.get("minisPath"))
        return {"ok": True, "already": True, "info": info}

    on_progress(4, "%s · %s" % (info.get("distroName") or info.get("distro"), info.get("debArch")))
    tmp = tempfile.mkdtemp(prefix="minispro-deb-")
    local = ""
    try:
        local = download_deb(info["debArch"], version, tmp, on_progress)
        remote = "/tmp/%s" % os.path.basename(local)
        on_progress(52, "正在传到远程…")
        code, out = scp_to(host, local, remote)
        if code != 0:
            return {"ok": False, "error": "传输失败：" + _friendly_ssh_error(out), "info": info}
        on_progress(72, "开始安装…")
        cmd = SUDO_PREFIX + "dpkg -i %s || ($SUDO apt-get install -f -y) ; " % remote
        cmd += "command -v minispro || ls /opt/minispro/bin/minispro"
        code, out = run(host, cmd, timeout=600)
        if code == 3 or "NO_SUDO" in out:
            return {
                "ok": False,
                "error": "远程用户没有免密 sudo。请先执行：echo \"$USER ALL=(ALL) NOPASSWD:ALL\" | sudo tee /etc/sudoers.d/minispro",
                "info": info,
            }
        if code != 0:
            return {"ok": False, "error": "安装失败：" + (out or "")[-600:], "info": info}
        on_progress(92, "校验安装结果…")
        info2 = probe(host)
        if not info2.get("installed"):
            return {"ok": False, "error": "dpkg 返回成功但没找到 minispro", "info": info2}
        on_progress(100, "安装完成")
        return {"ok": True, "info": info2}
    except Exception as exc:
        return {"ok": False, "error": str(exc), "info": info}
    finally:
        try:
            if local and os.path.exists(local):
                os.remove(local)
            os.rmdir(tmp)
        except Exception:
            pass


def start_remote(host: Dict[str, Any], port: int = 8720) -> Dict[str, Any]:
    """在远程后台拉起 minispro（已安装的情况）。"""
    cmd = (
        "nohup /opt/minispro/bin/minispro serve --port %d --bind 0.0.0.0 "
        ">/tmp/minispro.log 2>&1 & sleep 1; curl -s -m 3 http://127.0.0.1:%d/api/ping || true"
        % (port, port)
    )
    code, out = run(host, cmd, timeout=30)
    return {"ok": code == 0 and "ok" in out, "raw": out.strip()[:600]}


def local_arch() -> str:
    m = platform.machine().lower()
    if m in ("x86_64", "amd64"):
        return "amd64"
    if m in ("aarch64", "arm64"):
        return "arm64"
    return m
