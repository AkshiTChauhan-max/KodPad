#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"

APP_NAME="KodPad"
ANDROID_JAR_FALLBACK_URL="https://raw.githubusercontent.com/Sable/android-platforms/master/android-30/android.jar"

for arg in "$@"; do
  case "$arg" in
    clean) rm -rf build "${APP_NAME}.apk"; echo "Cleaned."; exit 0 ;;
  esac
done

log() { printf '\n==> %s\n' "$*"; }
die() { printf '\nERROR: %s\n' "$*" >&2; exit 1; }

SDK="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}"
if [ -n "$SDK" ] && [ -d "$SDK/build-tools" ]; then
  BT="$(ls -d "$SDK"/build-tools/* | sort -V | tail -1)"
  export PATH="$BT:$PATH"
fi
for t in aapt2 d8 apksigner javac keytool zip unzip; do
  command -v "$t" >/dev/null 2>&1 || die "'$t' not found. In Termux: pkg install aapt aapt2 apksigner d8 openjdk-17 zip unzip"
done

mkdir -p libs build
valid_android_jar() {
  [ -f "$1" ] || return 1
  local list; list="$(unzip -l "$1" 2>/dev/null)" || return 1
  [[ "$list" == *"resources.arsc"* ]] || return 1
  [[ "$list" == *"android/app/Activity.class"* ]] || return 1
  return 0
}
if ! valid_android_jar libs/android.jar; then
  if [ -n "$SDK" ]; then
    for P in $(ls -d "$SDK"/platforms/android-* 2>/dev/null | sort -Vr); do
      valid_android_jar "$P/android.jar" && cp "$P/android.jar" libs/android.jar && break
    done
  fi
fi
if ! valid_android_jar libs/android.jar; then
  log "Downloading android.jar (API 30, compile-only, ~21 MB, once)"
  if command -v wget >/dev/null 2>&1; then wget -q -O libs/android.jar "$ANDROID_JAR_FALLBACK_URL";
  else curl -L -o libs/android.jar "$ANDROID_JAR_FALLBACK_URL"; fi
  valid_android_jar libs/android.jar || die "android.jar download unusable — put a full android.jar in libs/"
fi
ANDROID_JAR="libs/android.jar"
log "Using android.jar: $ANDROID_JAR"

log "Compiling resources (aapt2)"
rm -rf build/gen build/classes build/dex build/res.zip build/*.apk
mkdir -p build/gen build/classes build/dex
aapt2 compile --dir res -o build/res.zip
aapt2 link \
  -o build/unsigned-unaligned.apk \
  -I "$ANDROID_JAR" \
  --manifest AndroidManifest.xml \
  --java build/gen \
  --min-sdk-version 26 --target-sdk-version 34 \
  --version-code 1 --version-name 1.0 \
  --auto-add-overlay \
  build/res.zip

log "Compiling Java sources"
find src build/gen -name '*.java' > build/sources.txt
javac -source 1.8 -target 1.8 -encoding UTF-8 -nowarn -Xlint:-options \
  -classpath "$ANDROID_JAR" -d build/classes @build/sources.txt
( cd build/classes && zip -q -r ../app-classes.jar . )

log "Converting to DEX (d8)"
d8 --release --min-api 26 --lib "$ANDROID_JAR" --output build/dex build/app-classes.jar
ls build/dex/classes*.dex >/dev/null 2>&1 || die "d8 produced no DEX"

log "Packaging APK"
( cd build/dex && zip -q -j -u ../unsigned-unaligned.apk classes*.dex )
if command -v zipalign >/dev/null 2>&1; then
  zipalign -p -f 4 build/unsigned-unaligned.apk build/unsigned.apk
else
  cp build/unsigned-unaligned.apk build/unsigned.apk
fi

mkdir -p keys
if [ ! -f keys/release.keystore ]; then
  log "Creating signing key (keys/release.keystore) — KEEP this file to update the app later"
  keytool -genkeypair -v -keystore keys/release.keystore -alias kodpad -keyalg RSA -keysize 2048 \
    -validity 10000 -storepass android -keypass android \
    -dname "CN=KodPad, OU=Local, O=Local, L=Local, S=Local, C=IN" >/dev/null 2>&1
fi
log "Signing"
apksigner sign --ks keys/release.keystore --ks-key-alias kodpad \
  --ks-pass pass:android --key-pass pass:android \
  --out "${APP_NAME}.apk" build/unsigned.apk
apksigner verify "${APP_NAME}.apk" && echo "Signature OK"
echo
echo "Build finished: $(pwd)/${APP_NAME}.apk ($(du -h "${APP_NAME}.apk" | cut -f1))"
