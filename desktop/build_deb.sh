#!/usr/bin/env bash
# 打 deb 与 tar.gz。纯 Python，不需要交叉编译：同一份源码，只换 opencode 二进制。
#
# 用法：build_deb.sh <amd64|arm64> <version> <opencode二进制或空> <输出目录>
set -euo pipefail

ARCH="${1:?arch}"
VERSION="${2:?version}"
OPENCODE="${3:-}"
OUT="${4:-dist}"
ROOT="$(cd "$(dirname "$0")" && pwd)"

PKG="minispro_${VERSION}_${ARCH}"
STAGE="$(mktemp -d)"
trap 'rm -rf "$STAGE"' EXIT

chmod 0755 "$STAGE"
install -d "$STAGE/DEBIAN" \
  "$STAGE/opt/minispro/bin" \
  "$STAGE/opt/minispro/minispro/web" \
  "$STAGE/usr/bin" \
  "$STAGE/usr/share/applications" \
  "$STAGE/usr/share/doc/minispro"

# --- 代码 ---
cp "$ROOT/minispro/"*.py "$STAGE/opt/minispro/minispro/"
cp -r "$ROOT/minispro/web/." "$STAGE/opt/minispro/minispro/web/"

# --- 启动器 ---
cat > "$STAGE/opt/minispro/bin/minispro" <<'LAUNCH'
#!/bin/sh
# 用 -m 而不是脚本路径：包内相对导入需要 PYTHONPATH 指向包父目录
export PYTHONPATH="/opt/minispro${PYTHONPATH:+:$PYTHONPATH}"
exec python3 -m minispro "$@"
LAUNCH
chmod 0755 "$STAGE/opt/minispro/bin/minispro"
ln -sf /opt/minispro/bin/minispro "$STAGE/usr/bin/minispro"

# --- opencode（可选） ---
if [ -n "$OPENCODE" ] && [ -f "$OPENCODE" ]; then
  cp "$OPENCODE" "$STAGE/opt/minispro/bin/opencode"
  chmod 0755 "$STAGE/opt/minispro/bin/opencode"
  echo "已内置 opencode：$(du -h "$OPENCODE" | cut -f1)"
else
  echo "警告：没有内置 opencode，免费通道需要用户自己装"
fi

# --- 桌面入口 ---
cat > "$STAGE/usr/share/applications/minispro.desktop" <<'DESK'
[Desktop Entry]
Type=Application
Name=Minis Pro
Comment=AI 对话客户端，可与手机端同步
Exec=minispro
Terminal=false
Categories=Development;Utility;
StartupNotify=true
DESK

cat > "$STAGE/usr/share/doc/minispro/README.md" <<'DOC'
# Minis Pro for Linux

启动：`minispro`（有桌面会自动开窗口；纯命令行加 `--no-gui`，即 `minispro serve --no-gui`）

无头服务器：`minispro serve --no-gui --bind 0.0.0.0 --port 8720`
然后用浏览器访问输出的局域网地址。手机端填同一地址 + 配对码。

诊断：`minispro doctor`

数据目录：`~/.local/share/minispro`
DOC

# --- control ---
SIZE="$(du -sk "$STAGE" | cut -f1)"
cat > "$STAGE/DEBIAN/control" <<CTRL
Package: minispro
Version: ${VERSION}
Section: utils
Priority: optional
Architecture: ${ARCH}
Installed-Size: ${SIZE}
Maintainer: Minis Pro <noreply@localhost>
Depends: python3 (>=3.8), openssh-client
Recommends: python3-gi, gir1.2-webkit2-4.1 | gir1.2-webkit2-4.0
Description: Minis Pro desktop client for Linux
 与手机端 Minis Pro 同步对话与 AI 供应商，可在本机或无头服务器上运行，
 支持局域网访问、SSH 远程主机与 HTML 界面美化。
CTRL

install -d "$OUT"
dpkg-deb --root-owner-group -Zxz --build "$STAGE" "$OUT/${PKG}.deb" >/dev/null
echo "deb: $OUT/${PKG}.deb  $(du -h "$OUT/${PKG}.deb" | cut -f1)"

# --- tar.gz（免 root） ---
TARSTAGE="$STAGE/opt/minispro"
TARNAME="minispro-${VERSION}-${ARCH}"
TMPTAR="$(mktemp -d)"
install -d "$TMPTAR/$TARNAME"
cp -r "$TARSTAGE/." "$TMPTAR/$TARNAME/"
cat > "$TMPTAR/$TARNAME/install.sh" <<'SH'
#!/bin/sh
# 免 root 安装到 ~/.local
set -e
HERE="$(cd "$(dirname "$0")" && pwd)"
DEST="$HOME/.local/share/minispro-app"
mkdir -p "$DEST" "$HOME/.local/bin"
cp -r "$HERE/." "$DEST/"
ln -sf "$DEST/bin/minispro" "$HOME/.local/bin/minispro"
echo "已安装到 $DEST"
echo "确保 ~/.local/bin 在 PATH 中，然后运行：minispro"
SH
chmod +x "$TMPTAR/$TARNAME/install.sh"
tar -C "$TMPTAR" -czf "$OUT/${TARNAME}.tar.gz" "$TARNAME"
rm -rf "$TMPTAR"
echo "tar: $OUT/${TARNAME}.tar.gz  $(du -h "$OUT/${TARNAME}.tar.gz" | cut -f1)"
