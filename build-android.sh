#!/usr/bin/env bash
set -eu
cd "$(dirname "$0")"
rustup target add aarch64-linux-android x86_64-linux-android
cargo install cargo-ndk --locked --version 4.1.2
(cd client && cargo ndk -p 29 -t arm64-v8a -t x86_64 -o ../android/app/src/main/jniLibs build --release)
gradle --no-daemon -p android :app:assembleDebug
