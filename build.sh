#!/bin/bash
set -euo pipefail

ROOT="$(cd "$(dirname "$0")" && pwd)"
SDK="${ANDROID_HOME:-$HOME/Library/Android/sdk}"
BT="$SDK/build-tools/36.0.0"
ANDROID_JAR="$SDK/platforms/android-36/android.jar"
LIBS="$ROOT/libs"
LIBXPOSED_JAR="$LIBS/libxposed-api-102.0.0.jar"
LIBSERVICE_JAR="$LIBS/libxposed-service-102.0.0.jar"
OUT="$ROOT/build"
NAME="WifiProxyTile"

if [ ! -f "$ANDROID_JAR" ]; then
  echo "android.jar not found: $ANDROID_JAR" >&2
  exit 1
fi
if [ ! -s "$LIBXPOSED_JAR" ] || [ ! -s "$LIBSERVICE_JAR" ]; then
  echo "libxposed API / Service libraries are missing from $LIBS" >&2
  exit 1
fi

rm -rf "$OUT"
mkdir -p "$OUT/classes" "$OUT/gen" "$OUT/dex"

"$BT/aapt2" compile --dir "$ROOT/res" -o "$OUT/resources.zip"
"$BT/aapt2" link \
  -o "$OUT/unsigned.apk" \
  -I "$ANDROID_JAR" \
  --manifest "$ROOT/AndroidManifest.xml" \
  --java "$OUT/gen" \
  --min-sdk-version 27 \
  --target-sdk-version 33 \
  --version-code 7 \
  --version-name 1.6 \
  "$OUT/resources.zip"

find "$ROOT/src" "$OUT/gen" -name '*.java' > "$OUT/sources.txt"
javac --release 8 \
  -encoding UTF-8 \
  -cp "$ANDROID_JAR:$LIBXPOSED_JAR" \
  -d "$OUT/classes" \
  @"$OUT/sources.txt"

# The libxposed service provider is part of the module APK.
unzip -o -q "$LIBSERVICE_JAR" -d "$OUT/classes"
jar cf "$OUT/classes.jar" -C "$OUT/classes" .
"$BT/d8" --release --lib "$ANDROID_JAR" --min-api 27 --output "$OUT/dex" "$OUT/classes.jar"

(cd "$OUT/dex" && zip -q "$OUT/unsigned.apk" classes.dex)
(cd "$ROOT/rootfiles" && zip -q -r "$OUT/unsigned.apk" META-INF)
"$BT/zipalign" -f 4 "$OUT/unsigned.apk" "$OUT/aligned.apk"

KS="$ROOT/debug.keystore"
if [ ! -f "$KS" ]; then
  keytool -genkeypair -keystore "$KS" -alias wifiproxytile -keyalg RSA -keysize 2048 \
    -validity 10000 -storepass android -keypass android \
    -dname "CN=Wifi Proxy Tile,O=REA,C=CN" >/dev/null 2>&1
fi

"$BT/apksigner" sign --ks "$KS" --ks-key-alias wifiproxytile \
  --ks-pass pass:android --key-pass pass:android \
  --out "$OUT/$NAME.apk" "$OUT/aligned.apk"

"$BT/apksigner" verify --verbose "$OUT/$NAME.apk"
echo "Built: $OUT/$NAME.apk"
