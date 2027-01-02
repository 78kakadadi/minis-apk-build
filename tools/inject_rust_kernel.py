import pathlib
import shutil
import sys


def main() -> int:
    if len(sys.argv) < 2:
        print("usage: inject_rust_kernel.py <upstream-android-root> [so-file]")
        return 2
    upstream = pathlib.Path(sys.argv[1]).resolve()
    so_file = pathlib.Path(sys.argv[2]).resolve() if len(sys.argv) > 2 else None
    here = pathlib.Path(__file__).resolve().parent
    repo = here.parent
    runtime_dir = upstream / "app" / "src" / "main" / "kotlin" / "io" / "github" / "ccch1mneyyy" / "dsh_app" / "runtime"
    if not runtime_dir.exists():
        print("runtime dir missing:", runtime_dir)
        return 1

    wrapper = repo / "rust" / "dsh-port-kernel-android" / "kotlin" / "RustPortKernel.kt"
    shutil.copyfile(wrapper, runtime_dir / "RustPortKernel.kt")

    if so_file is not None and so_file.exists():
        jni_dir = upstream / "app" / "src" / "main" / "jniLibs" / "arm64-v8a"
        jni_dir.mkdir(parents=True, exist_ok=True)
        shutil.copyfile(so_file, jni_dir / "libdsh_port_kernel_android.so")

    plugin = runtime_dir / "RuntimePlugin.kt"
    text = plugin.read_text(encoding="utf-8")
    marker = "        diagnosticsAttached = true\n"
    if "[dsh-rust]" not in text and marker in text:
        probe = (
            "        diagnosticsAttached = true\n"
            "        runCatching {\n"
            "            android.util.Log.i(\"dsh-rust\", \"kernel version=\" + RustPortKernel.nativeVersion())\n"
            "            android.util.Log.i(\"dsh-rust\", \"selftest=\" + RustPortKernel.nativeInvoke(\"port.selftest\", \"{}\"))\n"
            "            val probePort = RustPortKernel.nativeStart(0, \"dsh-rust-probe\")\n"
            "            android.util.Log.i(\"dsh-rust\", \"host port=\" + probePort + \" health=\" + RustPortKernel.nativeHealth())\n"
            "            RustPortKernel.nativeStop()\n"
            "        }.onFailure { android.util.Log.w(\"dsh-rust\", \"rust kernel unavailable\", it) }\n"
        )
        text = text.replace(marker, probe, 1)
        plugin.write_text(text, encoding="utf-8")
    print("rust kernel injected:", runtime_dir)
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
