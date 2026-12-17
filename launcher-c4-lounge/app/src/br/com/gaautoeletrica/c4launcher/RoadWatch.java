package br.com.gaautoeletrica.c4launcher;

import android.content.Context;
import android.os.SystemClock;

import java.net.URLEncoder;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Limite da rua em que o carro está, com o GPS: baixa do mapa aberto (Overpass) as ruas com
 * limite de um quadrado em volta do carro (um pouco para a frente) e pede de novo quando o carro
 * chega perto da borda.
 */
final class RoadWatch {
    private RoadWatch() {}

    private static final String OVERPASS = "https://overpass-api.de/api/interpreter?data=";
    private static final double HALF = 0.02; // ~2,2 km para cada lado
    private static final ExecutorService pool = Executors.newSingleThreadExecutor();

    /** Limite da rua em que o carro está (0 = não sabe). */
    static volatile int limit;
    /** Passou do limite (pelo GPS, com folga): a placa fica vermelha. */
    static volatile boolean over;

    private static volatile Roads data;
    private static volatile boolean loading;
    private static long failAt = -600000, lastAt;
    private static final SpeedWarn gpsWarn = new SpeedWarn();

    /** Nova posição do GPS (da tela inicial ou da navegação). bearing NaN = parado. */
    static void update(final Context c, double lat, double lon, float bearing, float kmh) {
        long now = SystemClock.elapsedRealtime();
        if (now - lastAt < 700) return; // as duas fontes de GPS ao mesmo tempo
        lastAt = now;
        Prefs prefs = new Prefs(c);
        if (!prefs.roadAlerts()) {
            if (limit != 0) {
                limit = 0;
                over = false;
                NavState.changed();
            }
            return;
        }
        Roads d = data;
        if ((d == null || !d.covers(lat, lon)) && !loading && now - failAt > 60000) {
            fetch(c, lat, lon, bearing, kmh);
        }
        if (d == null) return;
        double brg = Float.isNaN(bearing) ? Double.NaN : bearing;
        int lim = d.limitAt(lat, lon, kmh < 5 ? Double.NaN : brg);
        if (lim == 0 && limit > 0 && kmh >= 5) lim = limit; // trecho sem dado no meio da mesma rua: segura o último
        boolean changed = lim != limit;
        limit = lim;

        // Aviso de velocidade pelo limite da rua (ajuste "Limite da rua"), quando o OBD2 não está ligado.
        boolean wasOver = over;
        if (prefs.speedLimit() == Prefs.LIMIT_ROAD && !Obd.connected) {
            gpsWarn.limit = lim;
            if (gpsWarn.update(kmh, now)) Voice.say(c, "Velocidade acima de " + lim);
            over = gpsWarn.over();
        } else {
            over = lim > 0 && kmh > lim + SpeedWarn.MARGIN;
        }
        if (changed || wasOver != over) NavState.changed();
    }

    private static void fetch(final Context c, double lat, double lon, float bearing, float kmh) {
        loading = true;
        // Andando, o quadrado vai um pouco para a frente (mais tempo até a borda).
        double cLat = lat, cLon = lon;
        if (!Float.isNaN(bearing) && kmh >= 20) {
            double k = HALF * 0.5, r = Math.toRadians(bearing);
            cLat += k * Math.cos(r);
            cLon += k * Math.sin(r) / Math.max(0.2, Math.cos(Math.toRadians(lat)));
        }
        final double fLat = cLat, fLon = cLon;
        pool.execute(new Runnable() {
            @Override public void run() {
                try {
                    String json = NavClient.get(OVERPASS + URLEncoder.encode(Roads.query(fLat, fLon, HALF), "UTF-8"));
                    Roads r = Roads.parse(json);
                    r.lat = fLat;
                    r.lon = fLon;
                    r.half = HALF;
                    data = r;
                } catch (Exception e) {
                    failAt = SystemClock.elapsedRealtime();
                } finally {
                    loading = false;
                }
            }
        });
    }
}
