package br.com.gaautoeletrica.c4launcher;

import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Busca de lugares (Nominatim) e rotas (OSRM), os dois do OpenStreetMap, gratuitos e sem chave.
 * O Nominatim pede no máximo 1 busca por segundo: as buscas esperam a vez.
 */
final class NavClient {
    private NavClient() {}

    interface Callback<T> {
        void done(T result, String error);
    }

    private static final String NOMINATIM = "https://nominatim.openstreetmap.org/search";
    private static final String OSRM = "https://router.project-osrm.org/route/v1/driving/";
    private static final ExecutorService pool = Executors.newSingleThreadExecutor();
    private static final ExecutorService routePool = Executors.newSingleThreadExecutor();
    private static final Handler main = new Handler(Looper.getMainLooper());
    private static long lastSearchAt;

    /** Lugares com esse nome, os mais perto primeiro. */
    static void search(final String query, final double lat, final double lon, final Callback<List<Places.Place>> cb) {
        pool.execute(new Runnable() {
            @Override public void run() {
                try {
                    StringBuilder u = new StringBuilder(NOMINATIM)
                            .append("?format=jsonv2&addressdetails=1&limit=12&countrycodes=br&q=")
                            .append(URLEncoder.encode(query, "UTF-8"));
                    if (!Double.isNaN(lat)) u.append(viewbox(lat, lon, 0.6));
                    List<Places.Place> list = Places.parseNominatim(nominatim(u.toString()));
                    if (!Double.isNaN(lat)) Places.sortByDistance(list, lat, lon);
                    post(cb, list, list.isEmpty() ? "Nada encontrado para \"" + query + "\"" : null);
                } catch (Exception e) {
                    post(cb, null, errorText(e));
                }
            }
        });
    }

    /** Postos de combustível em volta (até ~8 km), os mais perto primeiro. */
    static void fuel(final double lat, final double lon, final Callback<List<Places.Place>> cb) {
        pool.execute(new Runnable() {
            @Override public void run() {
                try {
                    List<Places.Place> list = null;
                    // Começa perto; se não achar nada, abre a área.
                    for (double d : new double[]{0.03, 0.08}) {
                        String u = NOMINATIM + "?format=jsonv2&addressdetails=1&limit=30&bounded=1&q=" +
                                URLEncoder.encode("[fuel]", "UTF-8") + viewbox(lat, lon, d);
                        list = Places.parseNominatim(nominatim(u));
                        if (list.size() >= 3) break;
                    }
                    Places.sortByDistance(list, lat, lon);
                    while (list.size() > 9) list.remove(list.size() - 1);
                    post(cb, list, list.isEmpty() ? "Nenhum posto encontrado por perto" : null);
                } catch (Exception e) {
                    post(cb, null, errorText(e));
                }
            }
        });
    }

    /**
     * Rota de carro. bearing = para onde o carro está indo (graus, NaN se parado): evita uma
     * rota que comece com meia-volta quando recalcula andando.
     */
    static void route(final double fromLat, final double fromLon, final double toLat, final double toLon,
                      final float bearing, final Callback<Route> cb) {
        routePool.execute(new Runnable() {
            @Override public void run() {
                try {
                    String u = OSRM + String.format(Locale.US, "%.6f,%.6f;%.6f,%.6f", fromLon, fromLat, toLon, toLat)
                            + "?overview=full&geometries=polyline&steps=true";
                    if (!Float.isNaN(bearing)) u += "&bearings=" + Math.round((bearing + 360) % 360) + ",60;";
                    Route r = Route.parseOsrm(get(u));
                    post(cb, r, null);
                } catch (IllegalStateException e) {
                    post(cb, null, e.getMessage());
                } catch (Exception e) {
                    post(cb, null, errorText(e));
                }
            }
        });
    }

    private static String viewbox(double lat, double lon, double d) {
        return String.format(Locale.US, "&viewbox=%.5f,%.5f,%.5f,%.5f", lon - d, lat + d, lon + d, lat - d);
    }

    private static String nominatim(String url) throws IOException {
        synchronized (NavClient.class) {
            long wait = 1100 - (SystemClock.elapsedRealtime() - lastSearchAt);
            if (wait > 0) SystemClock.sleep(wait);
            lastSearchAt = SystemClock.elapsedRealtime();
        }
        return get(url);
    }

    static String get(String url) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        try {
            c.setConnectTimeout(10000);
            c.setReadTimeout(15000);
            c.setRequestProperty("User-Agent", Tiles.USER_AGENT);
            c.setRequestProperty("Accept-Language", "pt-BR,pt");
            int code = c.getResponseCode();
            InputStream in = code >= 400 ? c.getErrorStream() : c.getInputStream();
            if (in == null) throw new IOException("HTTP " + code);
            ByteArrayOutputStream bo = new ByteArrayOutputStream(32768);
            byte[] buf = new byte[8192];
            int r;
            while ((r = in.read(buf)) > 0) bo.write(buf, 0, r);
            in.close();
            String body = bo.toString("UTF-8");
            // O OSRM responde 400 com {"code":"NoRoute"}: deixa o parser explicar.
            if (code >= 400 && !body.startsWith("{")) throw new IOException("HTTP " + code);
            return body;
        } finally {
            c.disconnect();
        }
    }

    private static String errorText(Exception e) {
        if (e instanceof java.net.UnknownHostException || e instanceof java.net.ConnectException
                || e instanceof java.net.SocketTimeoutException) {
            return "Sem internet: a busca e a rota precisam de conexão";
        }
        if (e instanceof IOException) return "Falha na conexão (" + e.getMessage() + ")";
        return "Resposta inesperada do servidor";
    }

    private static <T> void post(final Callback<T> cb, final T result, final String error) {
        main.post(new Runnable() {
            @Override public void run() { cb.done(result, error); }
        });
    }
}
