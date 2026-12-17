package br.com.gaautoeletrica.c4launcher;

import android.content.Context;
import android.location.Address;
import android.location.Geocoder;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Busca de lugares e rotas (OSRM), gratuitos e sem chave. Empresas pelo nome ou pelo tipo vêm
 * da base de lugares do launcher (PlaceBase, baixada por região); endereços, do geocodificador
 * do Android (nas centrais com serviços do Google é a busca do Google), do Photon e do Nominatim
 * do OpenStreetMap; CEP vira endereço pelo ViaCEP.
 * O Nominatim pede no máximo 1 busca por segundo: as buscas esperam a vez.
 */
final class NavClient {
    private NavClient() {}

    interface Callback<T> {
        void done(T result, String error);
    }

    private static final String NOMINATIM = "https://nominatim.openstreetmap.org/search";
    private static final String PHOTON = "https://photon.komoot.io/api/";
    private static final String OSRM = "https://router.project-osrm.org/route/v1/driving/";
    private static final ExecutorService pool = Executors.newSingleThreadExecutor();
    private static final ExecutorService routePool = Executors.newSingleThreadExecutor();
    private static final Handler main = new Handler(Looper.getMainLooper());
    private static long lastSearchAt;
    private static Context app;

    /** Guarda o contexto para o geocodificador do Android e abre a base de lugares (chamar no onCreate). */
    static void init(Context c) {
        app = c.getApplicationContext();
        PlaceBase.init(new java.io.File(app.getFilesDir(), "lugares"));
    }

    /** Posição nova do carro: baixa sozinho as regiões da base de lugares em volta (de vez em quando). */
    static void prefetchPlaces(double lat, double lon) {
        PlaceBase b = PlaceBase.get();
        if (b != null) b.prefetch(lat, lon);
    }

    /**
     * Lugares com esse nome ou endereço, o mais relevante primeiro (com a distância até o carro).
     * Tenta o Photon (aceita endereço copiado com CEP, erros de digitação e nomes de lugares) e,
     * se não achar, o Nominatim com versões mais curtas do endereço.
     */
    static void search(final String query, final double lat, final double lon, final Callback<List<Places.Place>> cb) {
        pool.execute(new Runnable() {
            @Override public void run() {
                String typed = query.trim();
                String cep = Places.cep(typed);
                if (cep != null) {
                    // CEP: o ViaCEP diz a rua, o bairro e a cidade; busca isso (com o número digitado).
                    try {
                        String a = Places.fromViaCep(get("https://viacep.com.br/ws/" + cep + "/json/"), typed);
                        if (a != null) typed = a;
                    } catch (Exception ignored) {
                    }
                }
                String q = Places.cleanQuery(typed);
                boolean pos = !Double.isNaN(lat);
                boolean business = cep == null && !Places.looksLikeAddress(typed);
                // Base de lugares do launcher: empresa pelo nome ou pelo tipo, perto do carro.
                PlaceBase base = PlaceBase.get();
                PlaceBase.Result mine = base != null && pos && cep == null ? base.search(typed, lat, lon) : null;
                List<Places.Place> own = mine == null ? null : mine.places;
                // Endereço (rua e número): a base do IBGE acha a casa; o mapa aberto marca o meio da rua.
                PlaceBase.Result street = base != null && pos && !business ? base.searchAddress(typed, lat, lon) : null;
                List<Places.Place> exact = new ArrayList<>(), loose = new ArrayList<>();
                if (street != null) for (Places.Place p : street.places) (p.strong ? exact : loose).add(p);
                List<Places.Place> list = null;
                Exception last = null;
                boolean answered = (own != null && !own.isEmpty()) || (street != null && !street.places.isEmpty());
                // Achou a empresa ou a casa certinho na base (perto ou na cidade digitada): não precisa
                // esperar a internet. Rua igual só em outra cidade longe, ou com uma palavra a menos
                // que o digitado: vem primeiro, mas pergunta à internet também.
                Places.Place top = exact.isEmpty() ? null : exact.get(0);
                boolean enough = (business && mine != null && mine.strong >= 3)
                        || (top != null && Places.hasNumber(top.name) && !top.similar && Places.isNear(top, Places.NEAR_M));
                List<Places.Place> g = null;
                if (!enough) {
                    // Google (pelo Android): perto do carro primeiro, depois no Brasil todo.
                    g = pos ? google(typed, lat, lon, 1.0) : null;
                    if (g == null || g.isEmpty()) g = google(typed, lat, lon, 0);
                    if (g != null && !g.isEmpty()) answered = true;
                    try {
                        String u = PHOTON + "?limit=12&q=" + URLEncoder.encode(q, "UTF-8")
                                + (pos ? String.format(Locale.US, "&lat=%.5f&lon=%.5f", lat, lon) : "");
                        list = Places.parsePhoton(get(u));
                        answered = true;
                    } catch (Exception e) {
                        last = e;
                    }
                }
                // Junta sem cortar ainda: o Google do Android, quando não acha nada perto, devolve
                // lugares com o mesmo nome no Brasil todo, e eles não podem empurrar os de perto.
                list = Places.merge(g, list, 40);
                if (list.isEmpty() && !enough && (own == null || own.isEmpty()) && exact.isEmpty() && loose.isEmpty()) {
                    List<String> tries = new ArrayList<>();
                    tries.add(q);
                    tries.addAll(Places.simpler(q));
                    for (String t : tries) {
                        try {
                            String u = NOMINATIM + "?format=jsonv2&addressdetails=1&limit=12&countrycodes=br&q="
                                    + URLEncoder.encode(t, "UTF-8") + (pos ? viewbox(lat, lon, 0.6) : "");
                            list = Places.parseNominatim(nominatim(u));
                            answered = true;
                            if (!list.isEmpty()) break;
                        } catch (Exception e) {
                            last = e;
                        }
                    }
                }
                // A casa certinha primeiro; depois a internet; depois o que é parecido.
                list = Places.merge(Places.merge(exact, list, 40), loose, 40);
                list = Places.mergeLocal(own, list, typed, business);
                if (list != null && !list.isEmpty()) {
                    if (pos) {
                        // Perto do carro primeiro; o mesmo nome em outra cidade fica para o fim.
                        Places.fillDistance(list, lat, lon);
                        list = Places.nearFirst(list, Places.NEAR_M);
                    }
                    while (list.size() > 12) list.remove(list.size() - 1);
                    post(cb, list, null);
                } else if (answered) {
                    post(cb, null, "Nada encontrado. Tente só a rua e a cidade, ou o nome do lugar");
                } else {
                    post(cb, null, errorText(last));
                }
            }
        });
    }

    /**
     * Destino de uma viagem do Waze/Maps: tenta cada busca (da mais exata para a mais solta) só
     * dentro de maxM metros do carro e só aceita o que bate com o que se buscou. Lista vazia =
     * esse endereço não está no mapa aberto (rua nova, comércio pequeno).
     */
    static void searchNear(final List<String> queries, final double lat, final double lon, final double maxM,
                           final Callback<List<Places.Place>> cb) {
        pool.execute(new Runnable() {
            @Override public void run() {
                double d = maxM / 111000.0;
                double dl = d / Math.max(0.2, Math.cos(Math.toRadians(lat)));
                String bbox = String.format(Locale.US, "&bbox=%.5f,%.5f,%.5f,%.5f", lon - dl, lat - d, lon + dl, lat + d);
                String box = String.format(Locale.US, "&bounded=1&viewbox=%.5f,%.5f,%.5f,%.5f", lon - dl, lat + d, lon + dl, lat - d);
                Exception last = null;
                boolean answered = false;
                for (String q : queries) {
                    List<Places.Place> g = google(q, lat, lon, d * 1.2);
                    if (g != null) {
                        answered |= !g.isEmpty();
                        Places.fillDistance(g, lat, lon);
                        List<Places.Place> ok = new ArrayList<>();
                        for (Places.Place p : g) if (p.distance <= maxM && Places.matches(q, p)) ok.add(p);
                        if (!ok.isEmpty()) {
                            post(cb, ok, null);
                            return;
                        }
                    }
                    for (int server = 0; server < 2; server++) {
                        List<Places.Place> list;
                        try {
                            String enc = URLEncoder.encode(q, "UTF-8");
                            list = server == 0
                                    ? Places.parsePhoton(get(PHOTON + "?limit=10&q=" + enc
                                            + String.format(Locale.US, "&lat=%.5f&lon=%.5f", lat, lon) + bbox))
                                    : Places.parseNominatim(nominatim(NOMINATIM
                                            + "?format=jsonv2&addressdetails=1&limit=10&countrycodes=br&q=" + enc + box));
                            answered = true;
                        } catch (Exception e) {
                            last = e;
                            continue;
                        }
                        Places.fillDistance(list, lat, lon);
                        List<Places.Place> ok = new ArrayList<>();
                        for (Places.Place p : list) if (p.distance <= maxM && Places.matches(q, p)) ok.add(p);
                        if (!ok.isEmpty()) {
                            post(cb, ok, null);
                            return;
                        }
                    }
                }
                post(cb, null, answered ? null : errorText(last));
            }
        });
    }

    /** Postos de combustível em volta (até ~8 km), os mais perto primeiro. */
    static void fuel(final double lat, final double lon, final Callback<List<Places.Place>> cb) {
        pool.execute(new Runnable() {
            @Override public void run() {
                // A base de lugares do launcher tem os postos com nome (e funciona sem internet).
                PlaceBase base = PlaceBase.get();
                List<Places.Place> own = base == null ? null : base.nearestOf("Posto de combustível", lat, lon, 15, 9);
                if (own != null && own.size() >= 3) {
                    post(cb, own, null);
                    return;
                }
                List<Places.Place> list = new ArrayList<>();
                if (own != null) list.addAll(own);
                Exception last = null;
                boolean answered = own != null && !own.isEmpty();
                try {
                    // Começa perto; se não achar nada, abre a área.
                    for (double d : new double[]{0.03, 0.08}) {
                        String u = NOMINATIM + "?format=jsonv2&addressdetails=1&limit=30&bounded=1&q=" +
                                URLEncoder.encode("[fuel]", "UTF-8") + viewbox(lat, lon, d);
                        List<Places.Place> got = Places.parseNominatim(nominatim(u));
                        answered = true;
                        if (got.size() >= 3 || d > 0.05) {
                            list.addAll(got);
                            break;
                        }
                    }
                } catch (Exception e) {
                    last = e;
                }
                if (list.size() < 3) {
                    // Plano B: Photon só com postos (amenity=fuel), perto do carro.
                    try {
                        String u = PHOTON + String.format(Locale.US,
                                "?q=posto&osm_tag=amenity:fuel&limit=20&lat=%.5f&lon=%.5f", lat, lon);
                        List<Places.Place> more = Places.parsePhoton(get(u));
                        answered = true;
                        for (Places.Place p : more) {
                            if (Geo.distance(lat, lon, p.lat, p.lon) < 15000) list.add(p);
                        }
                    } catch (Exception e) {
                        last = e;
                    }
                }
                Places.sortByDistance(list, lat, lon);
                // O mesmo posto pode vir dos dois servidores: tira os repetidos (a menos de 40 m).
                for (int i = list.size() - 1; i > 0; i--) {
                    for (int k = 0; k < i; k++) {
                        if (Geo.distance(list.get(i).lat, list.get(i).lon, list.get(k).lat, list.get(k).lon) < 40) {
                            list.remove(i);
                            break;
                        }
                    }
                }
                while (list.size() > 9) list.remove(list.size() - 1);
                if (!list.isEmpty()) post(cb, list, null);
                else post(cb, null, answered ? "Nenhum posto encontrado por perto" : errorText(last));
            }
        });
    }

    /**
     * Rota de carro. bearing = para onde o carro está indo (graus, NaN se parado): evita uma
     * rota que comece com meia-volta quando recalcula andando.
     */
    static void route(final double fromLat, final double fromLon, final double toLat, final double toLon,
                      final float bearing, final Callback<Route> cb) {
        routes(fromLat, fromLon, toLat, toLon, bearing, false, new Callback<List<Route>>() {
            @Override public void done(List<Route> list, String error) {
                cb.done(list == null ? null : list.get(0), error);
            }
        });
    }

    /** Rota e, com alternatives, até 2 caminhos diferentes (a mais rápida primeiro). */
    static void routes(final double fromLat, final double fromLon, final double toLat, final double toLon,
                       final float bearing, final boolean alternatives, final Callback<List<Route>> cb) {
        routePool.execute(new Runnable() {
            @Override public void run() {
                try {
                    String u = OSRM + String.format(Locale.US, "%.6f,%.6f;%.6f,%.6f", fromLon, fromLat, toLon, toLat)
                            + "?overview=full&geometries=polyline&steps=true";
                    if (!Float.isNaN(bearing)) u += "&bearings=" + Math.round((bearing + 360) % 360) + ",60;";
                    if (alternatives) u += "&alternatives=true";
                    List<Route> r = Route.parseOsrmAll(get(u));
                    while (r.size() > 3) r.remove(r.size() - 1);
                    post(cb, r, null);
                } catch (IllegalStateException e) {
                    post(cb, null, e.getMessage());
                } catch (Exception e) {
                    post(cb, null, errorText(e));
                }
            }
        });
    }

    /** Nome da rua (ou do lugar) num ponto do mapa. null se não souber: fica "Ponto no mapa". */
    static void reverse(final double lat, final double lon, final Callback<Places.Place> cb) {
        pool.execute(new Runnable() {
            @Override public void run() {
                try {
                    String u = PHOTON.replace("/api/", "/reverse") + String.format(Locale.US, "?lat=%.6f&lon=%.6f&limit=1", lat, lon);
                    List<Places.Place> list = Places.parsePhoton(get(u));
                    post(cb, list.isEmpty() ? null : list.get(0), null);
                } catch (Exception e) {
                    post(cb, null, errorText(e));
                }
            }
        });
    }

    /**
     * Abre um link curto do Google Maps (maps.app.goo.gl) seguindo os redirecionamentos até achar
     * as coordenadas do lugar no endereço final (ou na própria página).
     */
    static void expand(final String url, final Callback<Links.Shared> cb) {
        pool.execute(new Runnable() {
            @Override public void run() {
                Links.Shared s = new Links.Shared();
                Exception last = null;
                String u = url;
                try {
                    for (int i = 0; i < 8 && u != null; i++) {
                        if (Links.point(s, u)) break;
                        HttpURLConnection c = (HttpURLConnection) new URL(u).openConnection();
                        try {
                            c.setInstanceFollowRedirects(false);
                            c.setConnectTimeout(10000);
                            c.setReadTimeout(15000);
                            c.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 10) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120 Mobile Safari/537.36");
                            c.setRequestProperty("Accept-Language", "pt-BR,pt");
                            int code = c.getResponseCode();
                            String loc = c.getHeaderField("Location");
                            if (code >= 300 && code < 400 && loc != null) {
                                u = new URL(new URL(u), loc).toString();
                                continue;
                            }
                            if (code == 200) {
                                InputStream in = c.getInputStream();
                                ByteArrayOutputStream bo = new ByteArrayOutputStream(65536);
                                byte[] buf = new byte[8192];
                                int r;
                                while (bo.size() < 600000 && (r = in.read(buf)) > 0) bo.write(buf, 0, r);
                                in.close();
                                Links.pagePoint(s, bo.toString("UTF-8"));
                            }
                            u = null;
                        } finally {
                            c.disconnect();
                        }
                    }
                } catch (Exception e) {
                    last = e;
                }
                if (s.hasPoint()) post(cb, s, null);
                else post(cb, null, last != null ? errorText(last) : "O link não trouxe o lugar");
            }
        });
    }

    /**
     * Busca pelo geocodificador do Android. box = meia largura em graus da área em volta do carro
     * (0 = sem área). null se a central não tem esse serviço (sem serviços do Google) ou sem rede.
     */
    private static List<Places.Place> google(String q, double lat, double lon, double box) {
        if (app == null || !Geocoder.isPresent()) return null;
        try {
            Geocoder geo = new Geocoder(app, new Locale("pt", "BR"));
            List<Address> got = box > 0 && !Double.isNaN(lat)
                    ? geo.getFromLocationName(q, 8, lat - box, lon - box, lat + box, lon + box)
                    : geo.getFromLocationName(q, 8);
            List<Places.Place> out = new ArrayList<>();
            if (got == null) return out;
            for (Address a : got) {
                if (!a.hasLatitude() || !a.hasLongitude()) continue;
                String cc = a.getCountryCode();
                if (cc != null && !cc.equalsIgnoreCase("BR")) continue;
                String city = a.getLocality() != null ? a.getLocality() : a.getSubAdminArea();
                out.add(Places.fromAddress(a.getFeatureName(), a.getThoroughfare(), a.getSubThoroughfare(),
                        a.getSubLocality(), city, a.getAdminArea(), a.getLatitude(), a.getLongitude()));
            }
            return out;
        } catch (Exception e) {
            return null; // "Service not Available": segue só com o mapa aberto
        }
    }

    private static String viewbox(double lat, double lon, double d) {
        return String.format(Locale.US, "&viewbox=%.5f,%.5f,%.5f,%.5f", lon - d, lat + d, lon + d, lat - d);
    }

    /** Nominatim: no máximo 1 busca por segundo; se estiver ocupado (HTTP 429/629/503), espera e tenta de novo. */
    private static String nominatim(String url) throws IOException {
        IOException err = null;
        for (int attempt = 0; attempt < 3; attempt++) {
            synchronized (NavClient.class) {
                long wait = 1100 - (SystemClock.elapsedRealtime() - lastSearchAt);
                if (wait > 0) SystemClock.sleep(wait);
                lastSearchAt = SystemClock.elapsedRealtime();
            }
            try {
                return get(url);
            } catch (Busy e) {
                err = e;
                SystemClock.sleep(1500L * (attempt + 1));
            }
        }
        throw err;
    }

    /** Servidor ocupado ou limitando (HTTP 429, 503 ou o 629 do OpenStreetMap). */
    static final class Busy extends IOException {
        Busy(int code) { super("HTTP " + code); }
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
            if (code == 429 || code == 503 || code == 629) throw new Busy(code);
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
        if (e instanceof Busy) return "O servidor de busca está ocupado. Tente de novo em alguns segundos";
        if (e instanceof javax.net.ssl.SSLException || (e != null && e.getCause() instanceof java.security.cert.CertificateException)) {
            // Certificado "ainda não válido" ou "vencido": quase sempre é a data da central errada.
            java.util.Calendar cal = java.util.Calendar.getInstance();
            if (cal.get(java.util.Calendar.YEAR) < 2025) {
                return "A data da central está errada (" + cal.get(java.util.Calendar.YEAR) + "). Acerte a data e a hora para a busca funcionar";
            }
            return "Conexão segura recusada. Confira a data e a hora da central";
        }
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
