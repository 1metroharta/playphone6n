#!/usr/bin/env bash
# Build the admin APK without Gradle: aapt2 + javac + d8 + apksigner.
set -euo pipefail

ROOT="$(cd "$(dirname "$0")" && pwd)"
SDK="${ANDROID_SDK_ROOT:-/tmp/android/sdk}"
BT="$SDK/build-tools/34.0.0"
JAR="$SDK/platforms/android-34/android.jar"
export JAVA_HOME="${JAVA_HOME:-/tmp/android/jdk-17.0.2}"
export PATH="$JAVA_HOME/bin:$PATH"
OUT="$ROOT/build"
MAIN="$ROOT/app/src/main"

rm -rf "$OUT"
mkdir -p "$OUT/gen" "$OUT/classes" "$OUT/dex" "$OUT/res"

echo "== aapt2 compile"
"$BT/aapt2" compile --dir "$MAIN/res" -o "$OUT/res/resources.zip"

echo "== aapt2 link"
"$BT/aapt2" link \
  -o "$OUT/app-unsigned.apk" \
  -I "$JAR" \
  --manifest "$MAIN/AndroidManifest.xml" \
  --java "$OUT/gen" \
  --min-sdk-version 23 \
  --target-sdk-version 34 \
  --version-code 1 \
  --version-name "1.0" \
  "$OUT/res/resources.zip"

echo "== javac"
find "$MAIN/java" "$OUT/gen" -name '*.java' > "$OUT/sources.txt"
javac -source 8 -target 8 -Xlint:-options -classpath "$JAR" -d "$OUT/classes" @"$OUT/sources.txt"

echo "== d8"
find "$OUT/classes" -name '*.class' > "$OUT/classes.txt"
"$BT/d8" --lib "$JAR" --min-api 23 --output "$OUT/dex" @"$OUT/classes.txt"

echo "== package dex"
(cd "$OUT/dex" && zip -q "$OUT/app-unsigned.apk" classes.dex)

echo "== align + sign"
"$BT/zipalign" -f 4 "$OUT/app-unsigned.apk" "$OUT/aligned.apk"
if [ ! -f "$ROOT/debug.keystore" ]; then
  keytool -genkeypair -keystore "$ROOT/debug.keystore" -alias mb \
    -keyalg RSA -keysize 2048 -validity 10000 \
    -storepass android -keypass android \
    -dname "CN=MetroBoophone Admin, O=MetroBoophone, C=RU"
fi
mkdir -p "$ROOT/../apk"
"$BT/apksigner" sign --ks "$ROOT/debug.keystore" --ks-pass pass:android --key-pass pass:android \
  --out "$ROOT/../apk/MetroBoophoneAdmin.apk" "$OUT/aligned.apk"
"$BT/apksigner" verify --print-certs "$ROOT/../apk/MetroBoophoneAdmin.apk"

ls -lh "$ROOT/../apk/MetroBoophoneAdmin.apk"
echo "DONE"
