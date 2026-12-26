#!/bin/bash
set -e
cd "$(dirname "$0")"
export JAVA_HOME="$PWD/tools/jdk"
export PATH="$JAVA_HOME/bin:$PATH"
SDK="$PWD/tools/sdk"
BT="$SDK/build-tools/34.0.0"
AJAR="$SDK/platforms/android-34/android.jar"
rm -rf build && mkdir -p build/classes build/dex build/gen
javac -encoding UTF-8 -source 11 -target 11 -classpath "$AJAR" -d build/classes \
  src/com/ahmad/novashare/*.java
"$BT/d8" --lib "$AJAR" --output build/dex $(find build/classes -name '*.class')
"$BT/aapt2" compile --dir res -o build/res.zip
"$BT/aapt2" link -o build/app-unsigned.apk -I "$AJAR" \
  --manifest AndroidManifest.xml build/res.zip \
  --min-sdk-version 29 --target-sdk-version 34
cd build/dex && zip -q ../app-unsigned.apk classes.dex && cd ../..
"$BT/zipalign" -f 4 build/app-unsigned.apk build/app-aligned.apk
if [ ! -f debug.keystore ]; then
  keytool -genkeypair -keystore debug.keystore -storepass android -keypass android \
    -alias androiddebugkey -keyalg RSA -keysize 2048 -validity 10000 \
    -dname "CN=NovaShare,O=Ahmad,C=PK" >/dev/null 2>&1
fi
"$BT/apksigner" sign --ks debug.keystore --ks-pass pass:android --key-pass pass:android \
  --out NovaShare.apk build/app-aligned.apk
"$BT/apksigner" verify NovaShare.apk
"$BT/aapt2" dump badging NovaShare.apk | head -5
ls -la NovaShare.apk
echo BUILD_OK
