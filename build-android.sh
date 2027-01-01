#!/usr/bin/env bash
set -eu
cd "$(dirname "$0")"
rustup target add aarch64-linux-android x86_64-linux-android
bin="$ANDROID_NDK_HOME/toolchains/llvm/prebuilt/linux-x86_64/bin"
export CARGO_TARGET_AARCH64_LINUX_ANDROID_LINKER="$bin/aarch64-linux-android29-clang"
export CARGO_TARGET_X86_64_LINUX_ANDROID_LINKER="$bin/x86_64-linux-android29-clang"
build_abi() {
    cargo build -p eg-core --release --target "$1"
    mkdir -p "android/app/src/main/jniLibs/$2"
    cp "target/$1/release/libegcore.so" "android/app/src/main/jniLibs/$2/"
}
build_abi aarch64-linux-android arm64-v8a
build_abi x86_64-linux-android x86_64
gradle --no-daemon -p android :app:assembleDebug
