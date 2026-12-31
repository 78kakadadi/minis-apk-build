OUT_DIR="${1:-screenshots}"
CHROME="${CHROME:-/opt/google/chrome/chrome}"
if [ ! -x "$CHROME" ]; then
  CHROME="$(command -v google-chrome || command -v chromium || command -v chromium-browser)"
fi
mkdir -p "$OUT_DIR"
capture() {
  name="$1"; query="$2"; size="${3:-360,800}"
  "$CHROME" --headless=new --no-sandbox --disable-gpu --hide-scrollbars --window-size="$size" \
    --screenshot="$OUT_DIR/$name.png" "file://$PWD/index.html?$query&capture=1" >/dev/null 2>&1
}
pages="splash firstrun sessions chat panel hosts models agent web features terminal workspace plugins mcp phonecontrol schedules bots share hive tavern pets companion settings interface theme engine linuxsandbox sandbox remote diagnostics about states"
for p in $pages; do
  capture "P_${p}_light_dshgo" "page=${p}"
done
for p in chat sessions settings agent theme panel web sandbox engine linuxsandbox; do
  capture "P_${p}_dark_dshgo" "page=${p}&theme=dark"
done
for skin in m3 glass; do
  for p in chat sessions theme settings agent web linuxsandbox; do
    capture "SKIN_${skin}_${p}_light" "page=${p}&skin=${skin}"
  done
  for p in chat theme; do
    capture "SKIN_${skin}_${p}_dark" "page=${p}&skin=${skin}&theme=dark"
  done
done
for ph in generating queue approval question timeline; do
  capture "CHAT_${ph}_light_dshgo" "page=chat&phase=${ph}"
done
for v in empty loading error offline unconfigured permissionDenied connecting experimental dangerConfirm permissionExplain logPreview; do
  capture "STATE_${v}_light_dshgo" "page=chat&view=${v}"
done
for a in wulan daiqing muzi songshi hupo shimo; do
  capture "ACCENT_${a}_light" "page=theme&accent=${a}"
done
capture "VIEW_tablet_chat_light_dshgo" "page=chat&viewport=tablet" "1040,820"
capture "VIEW_tablet_panel_light_dshgo" "page=panel&viewport=tablet" "1040,820"
capture "VIEW_landscape_chat_light_dshgo" "page=chat&viewport=landscape" "800,360"
capture "VIEW_design_system" "page=ds" "1200,1600"
