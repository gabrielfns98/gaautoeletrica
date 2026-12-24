#!/usr/bin/env bash
# Compila o APK sem Android Studio/Gradle, usando as ferramentas do Ubuntu/Debian:
#   sudo apt-get install -y aapt dalvik-exchange zipalign apksigner android-sdk-platform-23 openjdk-17-jdk
# Saída: dist/c4-lounge-launcher.apk
#   ./build.sh venda  → dist/venda/c4-lounge-launcher.apk (sem a tela de câmera de ré)
#   ./build.sh vertical → dist/vertical/c4-lounge-launcher-vertical.apk (venda, para central em pé estilo Tesla)
#   ./build.sh c4 / c4-vertical → dist/c4/ e dist/c4-vertical/ (venda, só o C4 Lounge: sem escolher o carro)
#   ./build.sh c4-exclusivo → dist/c4-exclusivo/ (para um casal de clientes: só o C4 Lounge deles, com o
#                             render do carro em app/res-exclusivo, e o Peugeot 2008; nome "Car Launcher")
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
    vertical) DIST=dist/vertical; APK=c4-lounge-launcher-vertical.apk ;;
    c4) DIST=dist/c4 ;;
    c4-vertical) DIST=dist/c4-vertical; APK=c4-lounge-launcher-vertical.apk ;;
    c4-exclusivo) DIST=dist/c4-exclusivo ;;
    *) echo "edição desconhecida: $EDICAO (teste, venda, vertical, c4, c4-vertical ou c4-exclusivo)"; exit 1 ;;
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
    python3 - "$MANIFEST" "$OUT/AndroidManifest.xml" <<'PY'
import re, sys
s = open(sys.argv[1], encoding='utf-8').read()
s = re.sub(r'\s*<!--[^>]*-->\s*<uses-permission android:name="android.permission.CAMERA" />', '', s)
s = re.sub(r'\s*<uses-feature android:name="android.hardware.camera"[^>]*/>', '', s)
s = re.sub(r'\s*<!-- Manobra[^>]*-->\s*<activity\s+android:name=".ManobraActivity"[^>]*/>', '', s)
# "Sobrepor a outros apps" fica: é o que deixa o launcher abrir sozinho quando a central liga.
assert 'ManobraActivity' not in s and 'CAMERA' not in s and 'SYSTEM_ALERT_WINDOW' in s
open(sys.argv[2], 'w', encoding='utf-8').write(s)
PY
    MANIFEST="$OUT/AndroidManifest.xml"
fi
if [ "$EDICAO" = vertical ] || [ "$EDICAO" = c4-vertical ]; then
    # Central em pé (estilo Tesla): todas as telas em retrato. Os layouts se ajustam sozinhos.
    sed -i 's/android:screenOrientation="sensorLandscape"/android:screenOrientation="portrait"/' "$MANIFEST"
    ! grep -q 'sensorLandscape' "$MANIFEST"
fi
if [ "$EDICAO" != teste ]; then
    SO_C4=false
    case "$EDICAO" in c4|c4-vertical) SO_C4=true ;; esac
    EXCLUSIVO=false
    [ "$EDICAO" = c4-exclusivo ] && EXCLUSIVO=true
    sed -e 's/MANOBRA = true;/MANOBRA = false;/' -e 's/FOTO_DO_DONO = true;/FOTO_DO_DONO = false;/' \
        -e "s/SO_C4 = false;/SO_C4 = $SO_C4;/" -e "s/EXCLUSIVO = false;/EXCLUSIVO = $EXCLUSIVO;/" \
        "$APP/src/br/com/gaautoeletrica/c4launcher/Edition.java" > "$OUT/gen/Edition.java"
    grep -q 'MANOBRA = false' "$OUT/gen/Edition.java" && grep -q 'FOTO_DO_DONO = false' "$OUT/gen/Edition.java"
    grep -q "SO_C4 = $SO_C4;" "$OUT/gen/Edition.java" && grep -q "EXCLUSIVO = $EXCLUSIVO;" "$OUT/gen/Edition.java"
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
    if [ "$EXCLUSIVO" = true ]; then
        # O render do carro do cliente (Car.C4_EXCLUSIVO) só entra nesta edição.
        cp -r "$APP/res-exclusivo/." "$RES/"
        [ -f "$RES/drawable-nodpi/garage_render_on_c4l1_sedan_exclusivo.jpg" ]
    fi
    if [ "$SO_C4" = true ]; then
        # Só o C4: o nome de antes ("C4 Lounge Launcher") e a rota com o nome do carro.
        sed -i 's#<string name="app_name">Car Launcher</string>#<string name="app_name">C4 Lounge Launcher</string>#' "$RES/values/strings.xml"
        grep -q 'C4 Lounge Launcher' "$RES/values/strings.xml"
        sed -i 's/android:label="Rota no Launcher"/android:label="Rota no C4 Lounge"/' "$MANIFEST"
        grep -q 'Rota no C4 Lounge' "$MANIFEST"
    fi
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
