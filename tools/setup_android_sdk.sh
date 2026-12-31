set -e

SDK="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-/usr/local/lib/android/sdk}}"
SDKM="$(command -v sdkmanager || true)"
if [ -z "$SDKM" ]; then
  SDKM="$(find "$SDK" -name sdkmanager -type f 2>/dev/null | sort | tail -1)"
fi

if [ -z "$SDKM" ]; then
  echo "sdkmanager not found under $SDK"
  exit 1
fi

yes | "$SDKM" --sdk_root="$SDK" --licenses >/dev/null 2>&1 || true

for pkg in "platform-tools" "platforms;android-35" "platforms;android-36" "build-tools;35.0.0" "build-tools;36.0.0"; do
  "$SDKM" --sdk_root="$SDK" "$pkg" >/dev/null 2>&1 || echo "skip $pkg"
done

echo "sdk ready: $SDK"
