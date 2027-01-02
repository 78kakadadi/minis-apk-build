#!/usr/bin/env bash
set -euo pipefail
here="$(cd "$(dirname "$0")/.." && pwd)"
ndk="${ANDROID_NDK_HOME:-$ANDROID_HOME/ndk/28.2.13676358}"
linker="$ndk/toolchains/llvm/prebuilt/linux-x86_64/bin/aarch64-linux-android26-clang"
for crate in dsh-port-kernel dsh-port-kernel-android; do
  (cd "$here/rust/$crate" && cargo fmt --check && cargo clippy --all-targets -- -D warnings && cargo test --quiet)
done
cd "$here/rust/dsh-port-kernel-android"
CARGO_TARGET_AARCH64_LINUX_ANDROID_LINKER="$linker" cargo build --release --target aarch64-linux-android
out="$here/rust/dsh-port-kernel-android/target/aarch64-linux-android/release/libdsh_port_kernel_android.so"
ls -la "$out"
