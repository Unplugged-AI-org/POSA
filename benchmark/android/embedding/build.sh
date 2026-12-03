#!/usr/bin/env bash
set -eu
if [ "$#" -ne 1 ]; then
  echo "Usage: bash build.sh OUTPUT_DIRECTORY" >&2
  exit 1
fi
src_dir="$(cd "$(dirname "$0")" && pwd)"
mkdir -p "$1"
out_dir="$(cd "$1" && pwd)"
ndk="${ANDROID_NDK_HOME:?set ANDROID_NDK_HOME to NDK 28.2.13676358}"
case "$(uname -s)" in
  Darwin) toolchain="$ndk/toolchains/llvm/prebuilt/darwin-x86_64" ;;
  Linux) toolchain="$ndk/toolchains/llvm/prebuilt/linux-x86_64" ;;
  *) echo "Use a Linux or macOS build host." >&2; exit 1 ;;
esac
aar="$out_dir/ort.aar"
if [ ! -f "$aar" ]; then
  curl -fLsS https://repo.maven.apache.org/maven2/com/microsoft/onnxruntime/onnxruntime-android/1.22.0/onnxruntime-android-1.22.0.aar -o "$aar"
fi
python3 - "$aar" <<'PY'
import hashlib, sys, zipfile
from pathlib import Path
aar=Path(sys.argv[1])
if hashlib.sha256(aar.read_bytes()).hexdigest() != "04a4617a9c797cf49225595e45b5546081cb34c86ac817581141577d3b7dbfe2":
    raise SystemExit("Unexpected ONNX Runtime AAR digest")
with zipfile.ZipFile(aar) as z:
    for n in z.namelist():
        if n.startswith("headers/") or n=="jni/arm64-v8a/libonnxruntime.so":
            z.extract(n,aar.parent)
PY
export POSA_ORT_DIR="$out_dir"
export CC_aarch64_linux_android="$toolchain/bin/aarch64-linux-android31-clang"
export CXX_aarch64_linux_android="$toolchain/bin/aarch64-linux-android31-clang++"
export AR_aarch64_linux_android="$toolchain/bin/llvm-ar"
export CARGO_TARGET_AARCH64_LINUX_ANDROID_LINKER="$CC_aarch64_linux_android"
export CARGO_TARGET_DIR="${CARGO_TARGET_DIR:-$out_dir/target}"
cargo build --locked --release --target aarch64-linux-android --manifest-path "$src_dir/Cargo.toml"
cp "$CARGO_TARGET_DIR/aarch64-linux-android/release/posa-android-retrieval" "$out_dir/probe"
cp "$out_dir/jni/arm64-v8a/libonnxruntime.so" "$out_dir/libonnxruntime.so"
