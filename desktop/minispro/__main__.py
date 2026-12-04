"""命令行入口。

用法：
  minispro                 启动服务并打开桌面窗口（无桌面环境自动退回浏览器）
  minispro serve           只启动服务（无头模式，服务器/SSH 场景）
  minispro serve --port 9000 --bind 0.0.0.0
  minispro chat --json     读 stdin 的 {"text","model"}，跑一轮并输出 JSON（远程调用用）
  minispro doctor          打印环境诊断
"""

from __future__ import annotations

import argparse
import json
import os
import shutil
import subprocess
import sys
import threading
import time
import urllib.request

from . import config, server

VERSION = server.VERSION


def _open_window(url: str, title: str) -> bool:
    """优先 WebKitGTK 原生窗口；没有就交给系统浏览器。

    不引 PyQt/Electron：deb 体积和依赖都会翻几倍，而 WebKitGTK 在 Deepin/UOS
    与 Ubuntu 桌面版上是预装的。
    """
    try:
        import gi  # type: ignore

        gi.require_version("Gtk", "3.0")
        for ver in ("4.1", "4.0"):
            try:
                gi.require_version("WebKit2", ver)
                break
            except Exception:
                continue
        from gi.repository import Gtk, WebKit2  # type: ignore

        win = Gtk.Window(title=title)
        win.set_default_size(1280, 820)
        view = WebKit2.WebView()
        view.load_uri(url)
        win.add(view)
        win.connect("destroy", Gtk.main_quit)
        win.show_all()
        Gtk.main()
        return True
    except Exception:
        pass

    for opener in ("xdg-open", "gio", "sensible-browser"):
        path = shutil.which(opener)
        if not path:
            continue
        try:
            if opener == "gio":
                subprocess.Popen([path, "open", url])
            else:
                subprocess.Popen([path, url])
            return True
        except Exception:
            continue
    return False


def _wait_ready(port: int, timeout: float = 15.0) -> bool:
    end = time.time() + timeout
    while time.time() < end:
        try:
            with urllib.request.urlopen("http://127.0.0.1:%d/api/ping" % port, timeout=2) as r:
                if r.status == 200:
                    return True
        except Exception:
            time.sleep(0.2)
    return False


def cmd_serve(args: argparse.Namespace) -> int:
    cfg = config.load()
    httpd = server.serve(port=args.port, bind=args.bind)
    port = httpd.server_address[1]
    token = cfg["token"]
    local = "http://127.0.0.1:%d/?k=%s" % (port, token)
    lan = config.lan_addresses()

    print("Minis Pro %s" % VERSION)
    print("本机：%s" % local)
    for ip in lan:
        print("局域网：http://%s:%d/?k=%s" % (ip, port, token))
    print("配对码：%s" % cfg.get("pairCode"))
    print("数据目录：%s" % config.home_dir())
    sys.stdout.flush()

    if not args.no_gui:
        threading.Thread(target=httpd.serve_forever, daemon=True).start()
        _wait_ready(port)
        if not _open_window(local, "Minis Pro"):
            print("没有可用的图形环境，请在浏览器打开上面的地址。")
            try:
                while True:
                    time.sleep(3600)
            except KeyboardInterrupt:
                pass
        return 0

    try:
        httpd.serve_forever()
    except KeyboardInterrupt:
        print("\n已停止")
    return 0


def cmd_chat(args: argparse.Namespace) -> int:
    """给远程调用用：一次性跑完，输出一行 JSON。"""
    from .opencode import Opencode

    raw = sys.stdin.read()
    try:
        payload = json.loads(raw) if raw.strip() else {}
    except Exception:
        payload = {}
    text = payload.get("text") or ""
    model = payload.get("model") or {}
    if not text:
        print(json.dumps({"error": "没有 text"}))
        return 1
    cfg = config.load()
    oc = Opencode(binary=Opencode.find_binary(cfg.get("opencodePath") or ""))
    result = oc.chat(
        model.get("id") or cfg.get("lastModel") or "",
        model.get("providerId") or "opencode",
        text,
        lambda kind, chunk: None,
    )
    print(json.dumps(result, ensure_ascii=False))
    return 0


def cmd_doctor(args: argparse.Namespace) -> int:
    from .opencode import Opencode

    cfg = config.load()
    binary = Opencode.find_binary(cfg.get("opencodePath") or "")
    print("版本        %s" % VERSION)
    print("Python      %s" % sys.version.split()[0])
    print("数据目录    %s" % config.home_dir())
    print("监听        %s:%s" % (cfg.get("bind"), cfg.get("port")))
    print("局域网      %s" % (", ".join(config.lan_addresses()) or "没有可用网卡"))
    print("opencode    %s" % (binary or "未找到（免费通道不可用）"))
    print("ssh         %s" % (shutil.which("ssh") or "未安装 openssh-client"))
    print("图形环境    %s" % ("有" if os.environ.get("DISPLAY") or os.environ.get("WAYLAND_DISPLAY") else "无"))
    try:
        import gi  # type: ignore

        print("WebKitGTK   已安装")
    except Exception:
        print("WebKitGTK   未安装（会退回系统浏览器）")
    return 0


def main(argv: list = None) -> int:
    argv = list(sys.argv[1:] if argv is None else argv)
    parser = argparse.ArgumentParser(prog="minispro", description="Minis Pro for Linux")
    parser.add_argument("--version", action="version", version=VERSION)
    sub = parser.add_subparsers(dest="cmd")

    p_serve = sub.add_parser("serve", help="启动服务")
    p_serve.add_argument("--port", type=int, default=0)
    p_serve.add_argument("--bind", default="")
    p_serve.add_argument("--no-gui", action="store_true", help="不打开窗口（无头）")
    p_serve.set_defaults(func=cmd_serve)

    p_chat = sub.add_parser("chat", help="单轮对话（JSON 进出）")
    p_chat.add_argument("--json", action="store_true")
    p_chat.add_argument("--remote-run", action="store_true")
    p_chat.set_defaults(func=cmd_chat)

    p_doc = sub.add_parser("doctor", help="环境诊断")
    p_doc.set_defaults(func=cmd_doctor)

    args = parser.parse_args(argv)
    if not getattr(args, "func", None):
        args = parser.parse_args(["serve"] + argv)
    return args.func(args)


if __name__ == "__main__":
    sys.exit(main())
