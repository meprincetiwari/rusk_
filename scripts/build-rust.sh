#!/usr/bin/env bash
set -euo pipefail

# Builds the 4-crate RUSK Rust workspace into Android jniLibs with 16 KB ELF page-size alignment.
# Requires: rustup, cargo-ndk, and Android NDK r28+ (set ANDROID_NDK_HOME).

if ! command -v cargo-ndk >/dev/null 2>&1; then
  echo "ERROR: cargo-ndk is not installed. Run: cargo install cargo-ndk" >&2
  exit 1
fi

if [[ -z "${ANDROID_NDK_HOME:-}" ]]; then
  echo "ERROR: ANDROID_NDK_HOME is not set." >&2
  exit 1
fi

export RUSTFLAGS="${RUSTFLAGS:-} -C link-arg=-Wl,-z,max-page-size=16384 -C link-arg=-Wl,-z,common-page-size=16384"

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
ROOT_DIR="$(cd "${SCRIPT_DIR}/.." && pwd)"
RUST_DIR="${ROOT_DIR}/rust"
OUT_DIR="${ROOT_DIR}/app/src/main/jniLibs"

rustup target add aarch64-linux-android armv7-linux-androideabi x86_64-linux-android

cargo ndk \
  --manifest-path "${RUST_DIR}/Cargo.toml" \
  -t arm64-v8a \
  -t armeabi-v7a \
  -t x86_64 \
  -o "${OUT_DIR}" \
  build --release -p rusk-jni

echo "Built librusk_jni.so into ${OUT_DIR} with 16 KB page-size alignment."
