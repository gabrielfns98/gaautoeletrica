#!/usr/bin/env bash
# Compila o APK sem Android Studio/Gradle, usando as ferramentas do Ubuntu/Debian:
#   sudo apt-get install -y aapt dalvik-exchange zipalign apksigner android-sdk-platform-23 openjdk-17-jdk
# Saída: dist/c4-lounge-launcher.apk
#   ./build.sh venda  → dist/venda/c4-lounge-launcher.apk (sem a tela de câmera de ré)
#   ./build.sh onix   → dist/onix/onix-launcher.apk (o mesmo app para o Chevrolet Onix)
#   ./build.sh vertical → dist/vertical/c4-lounge-launcher-vertical.apk (venda, para central em pé estilo Tesla)
#   ./build.sh onix-vertical → dist/onix-vertical/onix-launcher-vertical.apk (Onix, central em pé)
set -euo pipefail
cd "$(dirname "$0")"
EDICAO=${1:-teste}

SDK=${ANDROID_SDK:-/usr/lib/android-sdk}
ANDROID_JAR="$SDK/platforms/android-23/android.jar"
APP=app
OUT=build
DIST=dist
APK=c4-lounge-launcher.apk
case "$EDICAO" in
    teste) ;;
    venda) DIST=dist/venda ;;
    onix) DIST=dist/onix; APK=onix-launcher.apk ;;
    vertical) DIST=dist/vertical; APK=c4-lounge-launcher-vertical.apk ;;
    onix-vertical) DIST=dist/onix-vertical; APK=onix-launcher-vertical.apk ;;
    *) echo "edição desconhecida: $EDICAO (teste, venda, vertical, onix ou onix-vertical)"; exit 1 ;;
esac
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

MANIFEST="$APP/AndroidManifest.xml"
RES="$APP/res"
AAPT_EXTRA=()
if [ "$EDICAO" != teste ]; then
    echo "» Edição $EDICAO: sem câmera de ré"
    # Manifesto sem a tela de manobra e sem as permissões que só ela usa.
    python3 - "$MANIFEST" "$OUT/AndroidManifest.xml" $(case "$EDICAO" in onix*) echo Onix ;; esac) <<'PY'
import re, sys
s = open(sys.argv[1], encoding='utf-8').read()
s = re.sub(r'\s*<!--[^>]*-->\s*<uses-permission android:name="android.permission.(CAMERA|SYSTEM_ALERT_WINDOW)" />', '', s)
s = re.sub(r'\s*<uses-feature android:name="android.hardware.camera"[^>]*/>', '', s)
s = re.sub(r'\s*<!-- Manobra[^>]*-->\s*<activity\s+android:name=".ManobraActivity"[^>]*/>', '', s)
assert 'ManobraActivity' not in s and 'CAMERA' not in s and 'SYSTEM_ALERT_WINDOW' not in s
if len(sys.argv) > 3:
    s = re.sub(r'<!--.*?-->', '', s, flags=re.S).replace('Rota no C4 Lounge', 'Rota no ' + sys.argv[3])
    assert 'C4 Lounge' not in s
open(sys.argv[2], 'w', encoding='utf-8').write(s)
PY
    MANIFEST="$OUT/AndroidManifest.xml"
fi
if [ "$EDICAO" = vertical ] || [ "$EDICAO" = onix-vertical ]; then
    # Central em pé (estilo Tesla): todas as telas em retrato. Os layouts se ajustam sozinhos.
    sed -i 's/android:screenOrientation="sensorLandscape"/android:screenOrientation="portrait"/' "$MANIFEST"
    ! grep -q 'sensorLandscape' "$MANIFEST"
fi
if [ "$EDICAO" = venda ] || [ "$EDICAO" = vertical ]; then
    sed -e 's/MANOBRA = true;/MANOBRA = false;/' -e 's/FOTO_DO_DONO = true;/FOTO_DO_DONO = false;/' \
        "$APP/src/br/com/gaautoeletrica/c4launcher/Edition.java" > "$OUT/gen/Edition.java"
    grep -q 'MANOBRA = false' "$OUT/gen/Edition.java" && grep -q 'FOTO_DO_DONO = false' "$OUT/gen/Edition.java"
    grep -q 'C4 = true' "$OUT/gen/Edition.java"
    # Sem a foto do carro do dono (tem a placa real): troca por uma imagem vazia de 1 pixel.
    cp -r "$APP/res" "$OUT/res"
    python3 - "$OUT/res/drawable-nodpi" <<'PY'
import sys, zlib, struct
def png(path):
    raw = b'\x00\x00\x00\x00\x00'
    c = lambda t, d: struct.pack('>I', len(d)) + t + d + struct.pack('>I', zlib.crc32(t + d) & 0xffffffff)
    open(path, 'wb').write(b'\x89PNG\r\n\x1a\n' + c(b'IHDR', struct.pack('>IIBBBBB', 1, 1, 8, 6, 0, 0, 0))
                          + c(b'IDAT', zlib.compress(raw)) + c(b'IEND', b''))
import os
d = sys.argv[1]
os.remove(os.path.join(d, 'garage_photo.jpg'))
png(os.path.join(d, 'garage_photo.png'))
png(os.path.join(d, 'garage_car.png'))
PY
    RES="$OUT/res"
fi
if [ "$EDICAO" = onix ] || [ "$EDICAO" = onix-vertical ]; then
    echo "» Edição Onix: sem nada da Citroën"
    sed 's/ = true;/ = false;/' "$APP/src/br/com/gaautoeletrica/c4launcher/Edition.java" > "$OUT/gen/Edition.java"
    ! grep -q ' = true;' "$OUT/gen/Edition.java"
    cp "$APP/edicoes/onix/Car.java" "$OUT/gen/Car.java"
    cp -r "$APP/res" "$OUT/res"
    # Fora: o render do C4 em todas as cores, as camadas de personalização, a abertura da Citroën,
    # a foto do dono e o carro da manobra. Os que o código ainda cita viram 1 pixel.
    rm -f "$OUT"/res/drawable-nodpi/garage_render_* "$OUT/res/drawable-nodpi/garage_photo.jpg"
    python3 - "$OUT/res" <<'PY'
import os, struct, sys, zlib
def png(path):
    c = lambda t, d: struct.pack('>I', len(d)) + t + d + struct.pack('>I', zlib.crc32(t + d) & 0xffffffff)
    open(path, 'wb').write(b'\x89PNG\r\n\x1a\n' + c(b'IHDR', struct.pack('>IIBBBBB', 1, 1, 8, 6, 0, 0, 0))
                          + c(b'IDAT', zlib.compress(b'\x00' * 5)) + c(b'IEND', b''))
d = os.path.join(sys.argv[1], 'drawable-nodpi')
for n in ('garage_photo', 'garage_car', 'manobra_carro', 'car_mod_cromo_off', 'car_mod_cromo_on',
          'car_mod_led', 'car_mod_rodas_prata', 'car_mod_vidro'):
    png(os.path.join(d, n + '.png'))
open(os.path.join(sys.argv[1], 'raw', 'boot_citroen.mp4'), 'wb').write(b'')
s = os.path.join(sys.argv[1], 'values', 'strings.xml')
t = open(s, encoding='utf-8').read().replace('C4 Lounge Launcher', 'Onix Launcher')
assert 'Onix Launcher' in t
open(s, 'w', encoding='utf-8').write(t)
PY
    cp -r "$APP"/edicoes/onix/res/. "$OUT/res/"
    RES="$OUT/res"
    AAPT_EXTRA=(--rename-manifest-package br.com.gaautoeletrica.onixlauncher)
fi

echo "» Recursos (aapt)"
aapt package -f -m -J "$OUT/gen" -M "$MANIFEST" -S "$RES" -A "$APP/assets" \
    -I "$RES_JAR" -F "$OUT/unsigned.apk" --min-sdk-version 19 --target-sdk-version 29 \
    -0 ttf -0 mp4 "${AAPT_EXTRA[@]}"

echo "» Java (javac)"
find "$APP/src" "$OUT/gen" -name '*.java' > "$OUT/sources.txt"
if [ "$EDICAO" != teste ]; then
    sed -i '\#/c4launcher/Edition.java$#d' "$OUT/sources.txt" && grep -q "$OUT/gen/Edition.java" "$OUT/sources.txt"
fi
if [ "$EDICAO" = onix ] || [ "$EDICAO" = onix-vertical ]; then
    sed -i '\#/c4launcher/Car.java$#d' "$OUT/sources.txt" && grep -q "$OUT/gen/Car.java" "$OUT/sources.txt"
fi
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
    --min-sdk-version 19 --out "$DIST/$APK" "$OUT/aligned.apk"
apksigner verify "$DIST/$APK"
rm -f "$DIST"/*.idsig

echo "✓ $DIST/$APK ($(du -h "$DIST/$APK" | cut -f1))"
