import pathlib
import sys

gradle = pathlib.Path(sys.argv[1])
text = gradle.read_text(encoding="utf-8")
marker = "    signingConfigs {\n"
insert = (
    "    signingConfigs {\n"
    "        getByName(\"debug\") {\n"
    "            enableV1Signing = true\n"
    "            enableV2Signing = true\n"
    "            enableV3Signing = true\n"
    "        }\n"
)
if "enableV1Signing = true" in text and "getByName(\"debug\")" in text:
    print("v1 signing already patched")
    raise SystemExit(0)
if marker not in text:
    print("signingConfigs block not found")
    raise SystemExit(1)
gradle.write_text(text.replace(marker, insert, 1), encoding="utf-8")
print("v1 signing patched")
