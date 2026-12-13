#!/usr/bin/env bash
# Compila o APK sem Android Studio/Gradle, usando as ferramentas do Ubuntu/Debian:
#   sudo apt-get install -y aapt dalvik-exchange zipalign apksigner android-sdk-platform-23 openjdk-17-jdk
# Saída: dist/c4-lounge-launcher.apk
set -euo pipefail
cd "$(dirname "$0")"

SDK=${ANDROID_SDK:-/usr/lib/android-sdk}
ANDROID_JAR="$SDK/platforms/android-23/android.jar"
APP=app
OUT=build
DIST=dist
KEYSTORE=${KEYSTORE:-keystore/c4launcher.jks}
KS_PASS=${KS_PASS:-c4lounge}

[ -f "$ANDROID_JAR" ] || { echo "android.jar não encontrado em $ANDROID_JAR"; exit 1; }

rm -rf "$OUT" && mkdir -p "$OUT/gen" "$OUT/classes" "$DIST"

echo "» Recursos (aapt)"
aapt package -f -m -J "$OUT/gen" -M "$APP/AndroidManifest.xml" -S "$APP/res" -A "$APP/assets" \
    -I "$ANDROID_JAR" -F "$OUT/unsigned.apk" --min-sdk-version 19 --target-sdk-version 29 \
    -0 ttf -0 mp4

echo "» Java (javac)"
find "$APP/src" "$OUT/gen" -name '*.java' > "$OUT/sources.txt"
javac -nowarn -Xlint:-options -source 8 -target 8 -encoding UTF-8 -bootclasspath "$ANDROID_JAR" \
    -classpath "$ANDROID_JAR" -d "$OUT/classes" @"$OUT/sources.txt"

echo "» DEX (dx)"
dalvik-exchange --dex --min-sdk-version=19 --output="$OUT/classes.dex" "$OUT/classes"
(cd "$OUT" && zip -q unsigned.apk classes.dex)

echo "» Alinhamento (zipalign)"
zipalign -f -p 4 "$OUT/unsigned.apk" "$OUT/aligned.apk"

if [ ! -f "$KEYSTORE" ]; then
    echo "» Criando chave de assinatura em $KEYSTORE (guarde este arquivo para poder atualizar o app)"
    mkdir -p "$(dirname "$KEYSTORE")"
    keytool -genkeypair -keystore "$KEYSTORE" -storepass "$KS_PASS" -keypass "$KS_PASS" \
        -alias c4launcher -keyalg RSA -keysize 2048 -validity 10000 \
        -dname "CN=C4 Lounge Launcher, O=GA Auto Eletrica, C=BR" >/dev/null 2>&1
fi

echo "» Assinatura (apksigner)"
apksigner sign --ks "$KEYSTORE" --ks-pass "pass:$KS_PASS" --ks-key-alias c4launcher \
    --min-sdk-version 19 --out "$DIST/c4-lounge-launcher.apk" "$OUT/aligned.apk"
apksigner verify "$DIST/c4-lounge-launcher.apk"
rm -f "$DIST"/*.idsig

echo "✓ $DIST/c4-lounge-launcher.apk ($(du -h "$DIST/c4-lounge-launcher.apk" | cut -f1))"
