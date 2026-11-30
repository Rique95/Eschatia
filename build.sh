#!/usr/bin/env bash
set -euo pipefail
if (( $# > 1 )) || [[ -n ${1:-} && $1 != --unsigned ]]; then
    echo "Usage: $0 [--unsigned]" >&2
    exit 2
fi
cd "$(dirname "$0")"
sdk=${ANDROID_SDK_ROOT:-${ANDROID_HOME:-}}
: "${sdk:?Defina ANDROID_SDK_ROOT com o caminho do Android SDK}"
platform="$sdk/platforms/android-36/android.jar"
tools=${ANDROID_BUILD_TOOLS:-$(find "$sdk/build-tools" -mindepth 1 -maxdepth 1 -type d | sort -V | tail -n 1)}
out="$PWD/build"
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
mkdir -p "$work/classes" "$work/dex" "$work/generated" "$out"
"$tools/aapt2" compile --dir res -o "$work/res.zip"
"$tools/aapt2" link -I "$platform" --manifest AndroidManifest.xml -A assets --java "$work/generated" -o "$work/app.apk" "$work/res.zip"
javac -encoding UTF-8 --release 11 -classpath "$platform" -d "$work/classes" $(find src "$work/generated" -name '*.java')
jar cf "$work/classes.jar" -C "$work/classes" .
"$tools/d8" --min-api 30 --lib "$platform" --output "$work/dex" "$work/classes.jar"
jar uf "$work/app.apk" -C "$work/dex" classes.dex
"$tools/zipalign" -f 4 "$work/app.apk" "$work/aligned.apk"
if [[ ${1:-} == --unsigned ]]; then
    cp "$work/aligned.apk" "$out/Eschatia-unsigned.apk"
    exit 0
fi

if [[ ! -f "$out/eschatia.p12" ]]; then
    keytool -genkeypair -keystore "$out/eschatia.p12" -storepass android -alias eschatia \
        -keyalg RSA -keysize 2048 -validity 10000 -dname 'CN=Eschatia'
fi
"$tools/apksigner" sign --ks "$out/eschatia.p12" --ks-pass pass:android \
    --out "$work/Eschatia.apk" "$work/aligned.apk"
"$tools/apksigner" verify "$work/Eschatia.apk"
cp "$work/Eschatia.apk" "$out/Eschatia.apk"
