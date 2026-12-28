#!/bin/sh
set -eu
version=1.0.0
variant=debug
if [ "${1:-}" = --release ]; then
    shift
    variant=release
    key=${SHREK_ANDROID_KEYSTORE:?Provide the release keystore path}
    password=${SHREK_ANDROID_PASSWORD_FILE:?Provide the keystore password file path}
    [ -s "$key" ] && [ -s "$password" ] || { echo "Missing signing files." >&2; exit 1; }
else
    version="$version-debug"
fi
if [ "$#" -lt 1 ] || [ "$#" -gt 2 ] || { [ "$1" = --package-only ] && [ "$#" != 1 ]; }; then
    echo "Usage: $0 [--release] (<game.iso|game.ciso> [second-region.iso|second-region.ciso] | --package-only)" >&2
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

usa=
pal=
if [ "$1" = --package-only ]; then
    [ ! -s "$build/libshrek.so" ] || usa="$build/libshrek.so"
    [ ! -s "$build/GS9P6S/libshrek_pal.so" ] || pal="$build/GS9P6S/libshrek_pal.so"
else
    for input do
        [ -f "$input" ] || { echo "Image not found: $input" >&2; exit 1; }
        case "$input" in /*) image=$input ;; *) image=$PWD/$input ;; esac
        disc=$(python3 -B "$root/scripts/disc-id.py" "$image")
        case "$disc" in
            GS9E6S) [ -z "$usa" ] || { echo "Duplicate USA image" >&2; exit 1; }
                    dir=$build; usa="$dir/libshrek.so" ;;
            GS9P6S) [ -z "$pal" ] || { echo "Duplicate European image" >&2; exit 1; }
                    dir="$build/GS9P6S"; pal="$dir/libshrek_pal.so" ;;
            *) exit 1 ;;
        esac
        cmake -S "$root" -B "$dir" -G Ninja -DCMAKE_BUILD_TYPE=Release \
            -DCMAKE_TOOLCHAIN_FILE="$ndk/build/cmake/android.toolchain.cmake" \
            -DANDROID_ABI=arm64-v8a -DANDROID_PLATFORM=android-28 -DANDROID_STL=c++_static \
            -DGAME_ISO:FILEPATH="$image"
        cmake --build "$dir" --target shrek -j 5
    done
fi
[ -n "$usa$pal" ] || { echo "Build at least one disc before packaging" >&2; exit 1; }
stage=$(mktemp -d "$build/package.XXXXXX")
trap 'rm -rf "$stage"' EXIT
mkdir -p "$stage/classes" "$stage/lib/arm64-v8a" "$stage/assets"
cp "$root/launcher/art/logo.png" "$root/launcher/art/swamp.png" "$stage/assets/"
javac --release 8 -encoding UTF-8 -classpath "$platform" -d "$stage/classes" \
    "$root"/android/src/dev/ch1ppy/extra/*.java
"$tools/d8" --min-api 28 --lib "$platform" --output "$stage" \
    "$stage"/classes/dev/ch1ppy/extra/*.class
"$tools/aapt2" link -I "$platform" --manifest "$root/android/AndroidManifest.xml" \
    -A "$stage/assets" --version-code 6 --version-name "$version" -o "$stage/unsigned.apk"
host=$(uname -s | tr '[:upper:]' '[:lower:]')
for lib in "$usa" "$pal"; do
    [ -n "$lib" ] || continue
    "$ndk/toolchains/llvm/prebuilt/$host-x86_64/bin/llvm-strip" --strip-debug \
        -o "$stage/lib/arm64-v8a/${lib##*/}" "$lib"
done
(cd "$stage" && zip -q -0 unsigned.apk classes.dex lib/arm64-v8a/*.so)
"$tools/zipalign" -P 16 4 "$stage/unsigned.apk" "$stage/aligned.apk"

if [ "$variant" = release ]; then
    alias=shrek
    pass="file:$password"
else
    key="$build/debug.keystore"
    alias=androiddebugkey
    pass=pass:android
    if [ ! -f "$key" ]; then
        (umask 077; keytool -genkeypair -keystore "$key" -alias "$alias" \
            -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=Android Debug" \
            -storepass android -keypass android)
    fi
fi
"$tools/apksigner" sign --ks "$key" --ks-key-alias "$alias" \
    --ks-pass "$pass" --v1-signing-enabled false --v4-signing-enabled false \
    --out "$stage/signed.apk" "$stage/aligned.apk"
"$tools/apksigner" verify "$stage/signed.apk"
"$tools/zipalign" -c -P 16 4 "$stage/signed.apk"
output="$build/shrek-$variant.apk"
mv "$stage/signed.apk" "$output"
echo "$output"
