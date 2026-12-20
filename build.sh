#!/bin/bash
# Manual build (no Gradle): javac + d8 + aapt2 + apksigner.
# Expects: JAVA_HOME (JDK 17), ANDROID_HOME with platforms/android-34 and
# build-tools/34.0.0, and dependency AARs in ../deps/.
set -euo pipefail
cd "$(dirname "$0")"
BT="$ANDROID_HOME/build-tools/34.0.0"
AJAR="$ANDROID_HOME/platforms/android-34/android.jar"
OUT=build/manual
rm -rf "$OUT"; mkdir -p "$OUT/deps" "$OUT/stub-classes" "$OUT/classes" "$OUT/dex"

DEPS_DIR=../deps; [ -d "$DEPS_DIR" ] || DEPS_DIR=./deps
for aar in "$DEPS_DIR"/*.aar; do
  name=$(basename "$aar" .aar)
  unzip -oq "$aar" classes.jar -d "$OUT/deps/$name"
done
DEPS=$(ls "$OUT"/deps/*/classes.jar | paste -sd:)

"$JAVA_HOME/bin/javac" -encoding UTF-8 -source 17 -target 17 -cp "$AJAR" -d "$OUT/stub-classes" \
  $(find stubs/src/main/java -name '*.java')
"$JAVA_HOME/bin/jar" cf "$OUT/stubs.jar" -C "$OUT/stub-classes" .

"$JAVA_HOME/bin/javac" -encoding UTF-8 -source 17 -target 17 -cp "$OUT/stubs.jar:$AJAR:$DEPS" \
  -d "$OUT/classes" $(find app/src/main/java -name '*.java')

"$BT/d8" --min-api 30 --lib "$AJAR" --output "$OUT/dex" \
  $(find "$OUT/classes" -name '*.class') $(ls "$OUT"/deps/*/classes.jar)

"$BT/aapt2" compile --dir app/src/main/res -o "$OUT/res.zip"
"$BT/aapt2" link --auto-add-overlay -I "$AJAR" --manifest app/src/main/AndroidManifest.xml -R "$OUT/res.zip" \
  --min-sdk-version 30 --target-sdk-version 34 --version-code 35 --version-name 1.1 \
  -o "$OUT/unsigned.apk"
(cd "$OUT/dex" && zip -q ../unsigned.apk classes.dex)

"$BT/zipalign" -f 4 "$OUT/unsigned.apk" "$OUT/aligned.apk"
# Keystore lives outside $OUT so rebuilds keep the same signature.
if [ ! -f debug.keystore ]; then
  "$JAVA_HOME/bin/keytool" -genkeypair -keystore debug.keystore \
    -storepass android -keypass android -alias androiddebugkey \
    -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=Android Debug,O=Android,C=US"
fi
"$BT/apksigner" sign --ks debug.keystore --ks-pass pass:android \
  --key-pass pass:android --out "$OUT/Hotspot5GFix.apk" "$OUT/aligned.apk"
"$BT/apksigner" verify --verbose "$OUT/Hotspot5GFix.apk"
"$BT/aapt2" dump badging "$OUT/Hotspot5GFix.apk"
echo "APK: $OUT/Hotspot5GFix.apk"
