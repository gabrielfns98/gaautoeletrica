package br.com.gaautoeletrica.c4launcher;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Limite de velocidade das ruas em volta do carro, do mapa aberto (Overpass).
 * Java puro (testável no PC): lê a resposta e acha a rua em que o carro está.
 */
final class Roads {
    static final class Way {
        final double[] pts; // lat, lon, lat, lon...
        final int fwd, bwd; // limite no sentido do desenho da rua e no contrário (0 = não sabe)
        final boolean oneway;

        Way(double[] pts, int fwd, int bwd, boolean oneway) {
            this.pts = pts; this.fwd = fwd; this.bwd = bwd; this.oneway = oneway;
        }
    }

    final List<Way> ways = new ArrayList<>();
    /** Centro e meia largura (graus) da área pedida. */
    double lat, lon, half;

    /** Pergunta para o Overpass: ruas com limite num quadrado em volta do ponto. */
    static String query(double lat, double lon, double half) {
        String box = String.format(Locale.US, "(%.5f,%.5f,%.5f,%.5f)", lat - half, lon - half, lat + half, lon + half);
        return "[out:json][timeout:25];("
                + "way[\"highway\"][\"maxspeed\"]" + box + ";"
                + "way[\"highway\"][\"maxspeed:forward\"]" + box + ";"
                + "way[\"highway\"][\"maxspeed:backward\"]" + box + ";"
                + ");out tags geom qt;";
    }

    static Roads parse(String json) {
        Roads r = new Roads();
        Object root = Json.parse(json);
        for (Object e : Json.list(root, "elements")) {
            String type = Json.str(e, "type");
            Map<String, Object> tags = Json.obj(e, "tags");
            if ("way".equals(type)) {
                List<Object> g = Json.list(e, "geometry");
                if (g.size() < 2) continue;
                double[] pts = new double[g.size() * 2];
                int n = 0;
                for (Object p : g) {
                    double la = Json.num(p, "lat"), lo = Json.num(p, "lon");
                    if (Double.isNaN(la) || Double.isNaN(lo)) continue;
                    pts[n++] = la;
                    pts[n++] = lo;
                }
                if (n < 4) continue;
                if (n < pts.length) {
                    double[] t = new double[n];
                    System.arraycopy(pts, 0, t, 0, n);
                    pts = t;
                }
                int all = speed(Json.str(tags, "maxspeed"));
                int f = speed(Json.str(tags, "maxspeed:forward")), b = speed(Json.str(tags, "maxspeed:backward"));
                String ow = Json.str(tags, "oneway");
                boolean oneway = "yes".equals(ow) || "1".equals(ow) || "true".equals(ow)
                        || "roundabout".equals(Json.str(tags, "junction")) || "motorway".equals(Json.str(tags, "highway"));
                if ("-1".equals(ow)) {
                    // Mão única ao contrário do desenho: inverte a linha.
                    double[] rev = new double[pts.length];
                    for (int i = 0; i < pts.length; i += 2) {
                        rev[pts.length - 2 - i] = pts[i];
                        rev[pts.length - 1 - i] = pts[i + 1];
                    }
                    pts = rev;
                    int t = f; f = b; b = t;
                    oneway = true;
                }
                f = f > 0 ? f : all;
                b = b > 0 ? b : all;
                if (f > 0 || b > 0) r.ways.add(new Way(pts, f, b, oneway));
            }
        }
        return r;
    }

    /** "60" → 60, "60 mph" → 97, "BR:urban", "none", "signals" → 0 (não dá para dizer). */
    static int speed(String s) {
        if (s == null) return 0;
        s = s.trim().toLowerCase(Locale.ROOT);
        int semi = s.indexOf(';');
        if (semi > 0) s = s.substring(0, semi).trim();
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("^(\\d{1,3})(?:\\s*(km/h|kmh|mph|knots))?$").matcher(s);
        if (!m.find()) return 0;
        int v = Integer.parseInt(m.group(1));
        if ("mph".equals(m.group(2))) v = (int) Math.round(v * 1.609);
        return v >= 5 && v <= 150 ? v : 0;
    }

    /** O carro ainda está longe da borda da área? (senão é hora de pedir a área nova) */
    boolean covers(double la, double lo) {
        double m = half * 0.45;
        return Math.abs(la - lat) < m && Math.abs(lo - lon) < m;
    }

    /**
     * Limite da rua em que o carro está: a rua mais perto (até 25 m) que vai na mesma direção.
     * bearing NaN (parado) aceita qualquer direção. 0 = não sabe.
     */
    int limitAt(double la, double lo, double bearing) {
        double best = 25;
        int limit = 0;
        for (Way w : ways) {
            for (int i = 0; i + 3 < w.pts.length; i += 2) {
                double d = segDistance(la, lo, w.pts[i], w.pts[i + 1], w.pts[i + 2], w.pts[i + 3]);
                if (d >= best) continue;
                int lim;
                if (Double.isNaN(bearing)) {
                    lim = w.fwd > 0 ? w.fwd : w.bwd;
                } else {
                    double seg = Geo.bearing(w.pts[i], w.pts[i + 1], w.pts[i + 2], w.pts[i + 3]);
                    double diff = angle(bearing, seg);
                    if (diff <= 40) lim = w.fwd;
                    else if (diff >= 140 && !w.oneway) lim = w.bwd;
                    else continue; // rua que cruza: não é a do carro
                }
                if (lim <= 0) continue;
                best = d;
                limit = lim;
            }
        }
        return limit;
    }

    /** Diferença entre dois rumos (0 a 180). */
    static double angle(double a, double b) {
        double d = Math.abs(((a - b) % 360 + 360) % 360);
        return d > 180 ? 360 - d : d;
    }

    /** Distância (m) de um ponto até um trecho de reta (aproximação plana, serve para dezenas de metros). */
    static double segDistance(double la, double lo, double la1, double lo1, double la2, double lo2) {
        double k = Math.cos(Math.toRadians(la)) * 111320, m = 110540;
        double px = (lo - lo1) * k, py = (la - la1) * m;
        double sx = (lo2 - lo1) * k, sy = (la2 - la1) * m;
        double len = sx * sx + sy * sy;
        double t = len == 0 ? 0 : Math.max(0, Math.min(1, (px * sx + py * sy) / len));
        double dx = px - t * sx, dy = py - t * sy;
        return Math.sqrt(dx * dx + dy * dy);
    }

}
