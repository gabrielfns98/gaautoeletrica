package br.com.gaautoeletrica.c4launcher;

/** Contas de mapa: distâncias, polilinhas do OSRM e coordenadas dos blocos do mapa. */
final class Geo {
    private Geo() {}

    static final double EARTH = 6371008.8;

    /** Distância em metros entre dois pontos (haversine). */
    static double distance(double lat1, double lon1, double lat2, double lon2) {
        double p1 = Math.toRadians(lat1), p2 = Math.toRadians(lat2);
        double dp = p2 - p1, dl = Math.toRadians(lon2 - lon1);
        double a = Math.sin(dp / 2) * Math.sin(dp / 2) + Math.cos(p1) * Math.cos(p2) * Math.sin(dl / 2) * Math.sin(dl / 2);
        return 2 * EARTH * Math.asin(Math.min(1, Math.sqrt(a)));
    }

    /** Rumo de 1 para 2, em graus (0 = norte, 90 = leste). */
    static double bearing(double lat1, double lon1, double lat2, double lon2) {
        double p1 = Math.toRadians(lat1), p2 = Math.toRadians(lat2), dl = Math.toRadians(lon2 - lon1);
        double y = Math.sin(dl) * Math.cos(p2);
        double x = Math.cos(p1) * Math.sin(p2) - Math.sin(p1) * Math.cos(p2) * Math.cos(dl);
        return (Math.toDegrees(Math.atan2(y, x)) + 360) % 360;
    }

    /** Polilinha do Google/OSRM (precisão 5) em [lat0, lon0, lat1, lon1, ...]. */
    static double[] decodePolyline(String enc) {
        double[] out = new double[enc.length() * 2];
        int n = 0, i = 0, lat = 0, lon = 0;
        while (i < enc.length()) {
            int[] r = next(enc, i);
            lat += r[0];
            i = r[1];
            r = next(enc, i);
            lon += r[0];
            i = r[1];
            out[n++] = lat / 1e5;
            out[n++] = lon / 1e5;
        }
        double[] trimmed = new double[n];
        System.arraycopy(out, 0, trimmed, 0, n);
        return trimmed;
    }

    private static int[] next(String s, int i) {
        int result = 0, shift = 0, b;
        do {
            b = s.charAt(i++) - 63;
            result |= (b & 0x1f) << shift;
            shift += 5;
        } while (b >= 0x20);
        return new int[]{(result & 1) != 0 ? ~(result >> 1) : (result >> 1), i};
    }

    /** Distâncias acumuladas ao longo da linha (metros), uma por ponto. */
    static double[] cumulative(double[] pts) {
        int n = pts.length / 2;
        double[] c = new double[n];
        for (int k = 1; k < n; k++) {
            c[k] = c[k - 1] + distance(pts[2 * k - 2], pts[2 * k - 1], pts[2 * k], pts[2 * k + 1]);
        }
        return c;
    }

    /** Resultado de encaixar um ponto na linha. */
    static final class Snap {
        int segment;        // índice do primeiro ponto do trecho
        double along;       // metros desde o começo da linha
        double offset;      // metros entre o ponto e a linha
        double lat, lon;    // ponto encaixado
    }

    /**
     * Ponto da linha mais perto de (lat, lon), procurando nos trechos [from, to).
     * Usa projeção plana local: erro desprezível em trechos de poucos quilômetros.
     */
    static Snap snap(double[] pts, double[] cum, double lat, double lon, int from, int to) {
        Snap best = new Snap();
        best.offset = Double.MAX_VALUE;
        int n = pts.length / 2;
        from = Math.max(0, from);
        to = Math.min(n - 1, to);
        double kx = Math.cos(Math.toRadians(lat)) * EARTH * Math.PI / 180, ky = EARTH * Math.PI / 180;
        for (int k = from; k < to; k++) {
            double ax = (pts[2 * k + 1] - lon) * kx, ay = (pts[2 * k] - lat) * ky;
            double bx = (pts[2 * k + 3] - lon) * kx, by = (pts[2 * k + 2] - lat) * ky;
            double dx = bx - ax, dy = by - ay, len2 = dx * dx + dy * dy;
            double t = len2 == 0 ? 0 : Math.max(0, Math.min(1, -(ax * dx + ay * dy) / len2));
            double px = ax + t * dx, py = ay + t * dy;
            double d = Math.sqrt(px * px + py * py);
            if (d < best.offset) {
                best.offset = d;
                best.segment = k;
                best.along = cum[k] + t * (cum[k + 1] - cum[k]);
                best.lat = pts[2 * k] + t * (pts[2 * k + 2] - pts[2 * k]);
                best.lon = pts[2 * k + 1] + t * (pts[2 * k + 3] - pts[2 * k + 1]);
            }
        }
        if (n == 1) {
            best.offset = distance(lat, lon, pts[0], pts[1]);
            best.lat = pts[0];
            best.lon = pts[1];
        }
        return best;
    }

    // ------------------------------------------------------------ blocos do mapa (Web Mercator)

    /** Coluna do bloco (com fração) no zoom z. */
    static double tileX(double lon, int z) {
        return (lon + 180) / 360 * (1 << z);
    }

    /** Linha do bloco (com fração) no zoom z. */
    static double tileY(double lat, int z) {
        double l = Math.max(-85.0511, Math.min(85.0511, lat));
        double r = Math.toRadians(l);
        return (1 - Math.log(Math.tan(r) + 1 / Math.cos(r)) / Math.PI) / 2 * (1 << z);
    }

    static double lonOf(double x, int z) {
        return x / (1 << z) * 360 - 180;
    }

    static double latOf(double y, int z) {
        double n = Math.PI - 2 * Math.PI * y / (1 << z);
        return Math.toDegrees(Math.atan(Math.sinh(n)));
    }

    /** Distância para mostrar: "350 m", "1,2 km", "12 km". */
    static String fmtDistance(double m) {
        if (m < 950) {
            long r = m < 100 ? Math.round(m / 10) * 10 : Math.round(m / 50) * 50;
            return Math.max(10, r) + " m";
        }
        double km = m / 1000;
        if (km < 9.95) return String.format(java.util.Locale.US, "%.1f", km).replace('.', ',') + " km";
        return Math.round(km) + " km";
    }

    /** Duração para mostrar: "8 min", "1 h 05". */
    static String fmtDuration(double sec) {
        long min = Math.max(1, Math.round(sec / 60));
        if (min < 60) return min + " min";
        return (min / 60) + " h " + String.format(java.util.Locale.US, "%02d", min % 60);
    }
}
