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

# Os recursos e o manifesto usam a tabela da API 29 (para android:foregroundServiceType, que o
# Android 10 exige para a navegação usar o GPS com outro app na frente). O código continua
# compilado contra a API 23. Se a API 29 não estiver instalada, baixa uma vez para .cache/.
RES_JAR="$SDK/platforms/android-29/android.jar"
RES_SHA=d4ce0daae1695abc7497009c61237f774f52c6ffdc222784e03f60effb917532
if [ ! -f "$RES_JAR" ]; then
    RES_JAR=.cache/android-29.jar
    if [ ! -f "$RES_JAR" ]; then
        echo "» Baixando android.jar da API 29 (só na primeira vez)"
        mkdir -p .cache
        curl -fsSL -o "$RES_JAR.tmp" https://raw.githubusercontent.com/Sable/android-platforms/master/android-29/android.jar
        echo "$RES_SHA  $RES_JAR.tmp" | sha256sum -c --quiet || { rm -f "$RES_JAR.tmp"; echo "android.jar da API 29 com hash errado"; exit 1; }
        mv "$RES_JAR.tmp" "$RES_JAR"
    fi
fi

rm -rf "$OUT" && mkdir -p "$OUT/gen" "$OUT/classes" "$DIST"

echo "» Recursos (aapt)"
aapt package -f -m -J "$OUT/gen" -M "$APP/AndroidManifest.xml" -S "$APP/res" -A "$APP/assets" \
    -I "$RES_JAR" -F "$OUT/unsigned.apk" --min-sdk-version 19 --target-sdk-version 29 \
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
