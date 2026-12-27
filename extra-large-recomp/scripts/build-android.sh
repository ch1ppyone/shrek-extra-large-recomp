#!/bin/sh
set -eu
if [ "$#" -ne 1 ]; then
    echo "Usage: $0 <game.iso|game.ciso> | --package-only" >&2
    exit 2
fi

root=$(CDPATH='' cd -- "$(dirname -- "$0")/.." && pwd)
build="$root/../workspace/builds/build/android-arm64"
sdk=${ANDROID_HOME:-${ANDROID_SDK_ROOT:-"$HOME/Library/Android/sdk"}}
ndk="$sdk/ndk/28.2.13676358"
tools="$sdk/build-tools/36.0.0"
platform="$sdk/platforms/android-36/android.jar"
export JAVA_HOME="${JAVA_HOME:-/opt/homebrew/opt/openjdk@17/libexec/openjdk.jdk/Contents/Home}"
export PATH="$JAVA_HOME/bin:$PATH"

disc=GS9E6S
if [ "$1" != --package-only ]; then
    [ -f "$1" ] || { echo "Image not found: $1" >&2; exit 1; }
    case "$1" in /*) image=$1 ;; *) image=$PWD/$1 ;; esac
    disc=$(python3 -B "$root/scripts/disc-id.py" "$image")
    [ "$disc" != GS9P6S ] || build="$build/GS9P6S"
    cmake -S "$root" -B "$build" -G Ninja -DCMAKE_BUILD_TYPE=Release \
        -DCMAKE_TOOLCHAIN_FILE="$ndk/build/cmake/android.toolchain.cmake" \
        -DANDROID_ABI=arm64-v8a -DANDROID_PLATFORM=android-28 -DANDROID_STL=c++_static \
        -DGAME_ISO:FILEPATH="$image"
    cmake --build "$build" --target shrek -j 5
fi

[ -s "$build/libshrek.so" ] || { echo "Missing $build/libshrek.so" >&2; exit 1; }
stage=$(mktemp -d "$build/package.XXXXXX")
trap 'rm -rf "$stage"' EXIT
mkdir -p "$stage/classes" "$stage/lib/arm64-v8a"
javac --release 8 -encoding UTF-8 -classpath "$platform" -d "$stage/classes" \
    "$root"/android/src/dev/ch1ppy/extra/*.java
"$tools/d8" --min-api 28 --lib "$platform" --output "$stage" \
    "$stage"/classes/dev/ch1ppy/extra/*.class
manifest="$root/android/AndroidManifest.xml"
if [ "$disc" = GS9P6S ]; then
    # Keep both regional apps and their private save directories side by side.
    sed -e 's/android:name="\./android:name="dev.ch1ppy.extra./g' \
        -e 's/package="dev.ch1ppy.extra"/package="dev.ch1ppy.extra.pal"/' \
        -e 's/label="Shrek Extra Large"/label="Shrek Extra Large (EU)"/' \
        "$manifest" > "$stage/manifest.xml"
    manifest="$stage/manifest.xml"
fi
"$tools/aapt2" link -I "$platform" --manifest "$manifest" \
    --version-code 1 --version-name 0.1-debug -o "$stage/manifest.apk"
unzip -p "$stage/manifest.apk" AndroidManifest.xml > "$stage/AndroidManifest.xml"
host=$(uname -s | tr '[:upper:]' '[:lower:]')
"$ndk/toolchains/llvm/prebuilt/$host-x86_64/bin/llvm-strip" --strip-debug \
    -o "$stage/lib/arm64-v8a/libshrek.so" "$build/libshrek.so"
(cd "$stage" && zip -q -0 unsigned.apk AndroidManifest.xml classes.dex lib/arm64-v8a/libshrek.so)
"$tools/zipalign" -P 16 4 "$stage/unsigned.apk" "$stage/aligned.apk"

key="$build/debug.keystore"
if [ ! -f "$key" ]; then
    (umask 077; keytool -genkeypair -keystore "$key" -alias androiddebugkey \
        -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=Android Debug" \
        -storepass android -keypass android)
fi
"$tools/apksigner" sign --ks "$key" --ks-key-alias androiddebugkey \
    --ks-pass pass:android --key-pass pass:android --v1-signing-enabled false --v4-signing-enabled false \
    --out "$stage/signed.apk" "$stage/aligned.apk"
"$tools/apksigner" verify "$stage/signed.apk"
"$tools/zipalign" -c -P 16 4 "$stage/signed.apk"
mv "$stage/signed.apk" "$build/shrek-debug.apk"
echo "$build/shrek-debug.apk"
