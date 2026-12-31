#!/bin/bash
set -eu
cd "$(dirname "$0")/.."
export PATH="$HOME/.cargo/bin:$PATH"
source_dir=$(python3 native/prepare.py "$PWD/build/asr")
case "$1" in
    android)
        target=aarch64-linux-android
        resources="$2/assets"
        library="$2/jni/arm64-v8a"
        ;;
    iphoneos|iphonesimulator)
        target=aarch64-apple-ios
        if [ "$1" = iphonesimulator ]; then target="$target-sim"; fi
        resources="$TARGET_BUILD_DIR/$UNLOCALIZED_RESOURCES_FOLDER_PATH"
        library="$BUILT_PRODUCTS_DIR"
        ;;
    *) exit 1 ;;
esac
cargo build --manifest-path "$source_dir/Cargo.toml" --release --features c-api --target "$target"
mkdir -p "$resources" "$library"
cp "$source_dir/models/tinylid.bin" "$source_dir/models/en-es-it-pt.tzf" "$source_dir/models/silero_vad.onnx" "$resources/"
cp "$source_dir/LICENSE" "$resources/TinyASR-LICENSE.txt"
archive="$source_dir/target/$target/release/libtinyasr.a"
if [ "$1" = android ]; then
    "$3/toolchains/llvm/prebuilt/darwin-x86_64/bin/aarch64-linux-android30-clang" \
        -shared -fPIC -I"$source_dir/include" native/android.c native/recognize.c "$archive" -ldl -lm -llog \
        -Wl,--exclude-libs,ALL -o "$library/libthoughtasr.so"
else
    xcrun clang -arch arm64 -isysroot "$SDKROOT" -I"$source_dir/include" -c native/recognize.c -o "$library/recognize.o"
    xcrun libtool -static -o "$library/libtinyasr.a" "$archive" "$library/recognize.o"
    cp native/recognize.h "$library/"
fi
