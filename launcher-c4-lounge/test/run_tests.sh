#!/usr/bin/env bash
# Testa protocolo OBD2 e cálculo de consumo no PC, sem central nem carro.
set -euo pipefail
cd "$(dirname "$0")"
SRC=../app/src/br/com/gaautoeletrica/c4launcher
OUT=$(mktemp -d)
PORT=${PORT:-35123}
python3 mock_elm327.py "$PORT" & MOCK=$!
python3 mock_elm327.py $((PORT + 1)) --sem-auto & MOCK2=$!
python3 mock_elm327.py $((PORT + 2)) --duas-centrais & MOCK3=$!
python3 mock_elm327.py $((PORT + 3)) --falhas & MOCK4=$!
trap 'kill $MOCK $MOCK2 $MOCK3 $MOCK4 2>/dev/null; rm -rf "$OUT"' EXIT
sleep 0.5
javac -nowarn -encoding UTF-8 -d "$OUT" $SRC/Car.java $SRC/Edition.java $SRC/Fuel.java $SRC/Accum.java $SRC/Elm.java $SRC/Dtc.java $SRC/Ready.java $SRC/Freeze.java $SRC/Alerts.java $SRC/FuelPlan.java $SRC/Eco.java $SRC/Sprint.java $SRC/Months.java $SRC/Maint.java $SRC/SpeedWarn.java $SRC/Sun.java $SRC/Speech.java $SRC/ObdEngine.java $SRC/Guide.java $SRC/Drops.java ObdEngineTest.java
java -Dstdout.encoding=UTF-8 -cp "$OUT" br.com.gaautoeletrica.c4launcher.ObdEngineTest "$PORT" $((PORT + 1)) $((PORT + 2)) $((PORT + 3))
# Navegação: respostas reais do OSRM/Nominatim (fixtures/) e uma viagem simulada.
javac -nowarn -encoding UTF-8 -d "$OUT" $SRC/Json.java $SRC/Geo.java $SRC/Places.java $SRC/PlaceBase.java $SRC/Streets.java $SRC/Route.java $SRC/Nav.java $SRC/MediaPick.java $SRC/Links.java $SRC/Roads.java NavTest.java
java -Dstdout.encoding=UTF-8 -cp "$OUT" br.com.gaautoeletrica.c4launcher.NavTest
# Consumo pela bomba (sem OBD2).
javac -nowarn -encoding UTF-8 -d "$OUT" $SRC/Fuel.java $SRC/PumpLog.java PumpLogTest.java
java -Dstdout.encoding=UTF-8 -cp "$OUT" br.com.gaautoeletrica.c4launcher.PumpLogTest
# Teste da porta: textos dos apps da central e o que foi e voltou junto com a porta.
javac -nowarn -encoding UTF-8 -d "$OUT" $SRC/DexStrings.java $SRC/Toggles.java $SRC/DoorMap.java $SRC/DoorContent.java $SRC/ScreenFeatures.java DoorTest.java
java -Dstdout.encoding=UTF-8 -cp "$OUT" br.com.gaautoeletrica.c4launcher.DoorTest
