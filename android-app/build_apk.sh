#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
SDK="${ANDROID_HOME:-/opt/android-sdk}"
BUILD_TOOLS="$SDK/build-tools/35.0.0"
PLATFORM="$SDK/platforms/android-35/android.jar"

OUT_DIR="$SCRIPT_DIR/build"
GEN_DIR="$OUT_DIR/gen"
CLS_DIR="$OUT_DIR/classes"
DEX_DIR="$OUT_DIR/dex"
RES_ZIP="$OUT_DIR/compiled_res.zip"
UNALIGNED="$OUT_DIR/HourFlow-unaligned.apk"
ALIGNED="$OUT_DIR/HourFlow-aligned.apk"
FINAL_APK="$SCRIPT_DIR/../HourFlow.apk"
KEYSTORE="$SCRIPT_DIR/hourflow-release.jks"

rm -rf "$OUT_DIR"
mkdir -p "$GEN_DIR" "$CLS_DIR" "$DEX_DIR"

echo "==> 1/6 Compiling Android resources with aapt2..."
"$BUILD_TOOLS/aapt2" compile --dir "$SCRIPT_DIR/res" -o "$RES_ZIP"

echo "==> 2/6 Linking resources & generating R.java..."
"$BUILD_TOOLS/aapt2" link \
  -o "$UNALIGNED" \
  -I "$PLATFORM" \
  --manifest "$SCRIPT_DIR/AndroidManifest.xml" \
  --java "$GEN_DIR" \
  --auto-add-overlay \
  "$RES_ZIP"

echo "==> 3/6 Compiling Java sources with javac..."
find "$GEN_DIR" "$SCRIPT_DIR/src" -name "*.java" > "$OUT_DIR/sources.list"
javac --release 11 -encoding UTF-8 -cp "$PLATFORM" -d "$CLS_DIR" @"$OUT_DIR/sources.list"

echo "==> 4/6 Converting bytecode to DEX with d8..."
find "$CLS_DIR" -name "*.class" > "$OUT_DIR/classes.list"
"$BUILD_TOOLS/d8" --lib "$PLATFORM" --min-api 24 --release --output "$DEX_DIR" $(cat "$OUT_DIR/classes.list")

# Normalize timestamp to avoid future-dated ZIP entries on phones with real-world clocks
touch -t 202401010000 "$DEX_DIR/classes.dex"

echo "==> 5/6 Packaging uncompressed classes.dex & aligning APK..."
(cd "$DEX_DIR" && zip -q -0 -u "$UNALIGNED" classes.dex)
"$BUILD_TOOLS/zipalign" -f -p 4 "$UNALIGNED" "$ALIGNED"

# Regenerate keystore with safe past startdate (2024-01-01) so phones in 2024-2027+ never see a future-dated certificate!
if [ "${REGEN_KEYSTORE:-0}" = "1" ] || [ ! -f "$KEYSTORE" ]; then
  echo "==> Generating signing keystore (valid from 2024-01-01 for 27 years)..."
  rm -f "$KEYSTORE"
  keytool -genkeypair -v \
    -keystore "$KEYSTORE" \
    -alias hourflow \
    -keyalg RSA -keysize 2048 \
    -startdate "2024/01/01 00:00:00" \
    -validity 10000 \
    -storepass hourflow123 -keypass hourflow123 \
    -dname "CN=HourFlow, OU=Mobile, O=HourFlow, L=Bengaluru, S=KA, C=IN" >/dev/null 2>&1
fi

echo "==> 6/6 Signing (v1 + v2 + v3) & verifying HourFlow.apk..."
"$BUILD_TOOLS/apksigner" sign \
  --ks "$KEYSTORE" \
  --ks-key-alias hourflow \
  --ks-pass pass:hourflow123 \
  --key-pass pass:hourflow123 \
  --min-sdk-version 21 \
  --v1-signing-enabled true \
  --v2-signing-enabled true \
  --v3-signing-enabled true \
  --out "$FINAL_APK" \
  "$ALIGNED"

"$BUILD_TOOLS/apksigner" verify --min-sdk-version 21 --print-certs --verbose "$FINAL_APK"
"$BUILD_TOOLS/zipalign" -c 4 "$FINAL_APK" && echo "ZIPALIGN OK"
ls -lh "$FINAL_APK"
echo "SUCCESS: Built $FINAL_APK"
