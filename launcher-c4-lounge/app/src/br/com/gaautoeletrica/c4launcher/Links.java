package br.com.gaautoeletrica.c4launcher;

import java.io.UnsupportedEncodingException;
import java.net.URLDecoder;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Destino a partir de um link ou texto compartilhado pelo Google Maps ou pelo Waze, de um
 * endereço "geo:" ou de coordenadas digitadas ("-15.79, -47.88"). Serve para os lugares que o
 * OpenStreetMap não tem (a oficina do bairro): acha no Maps/Waze, compartilha ou cola aqui.
 * Java puro, testado no PC (NavTest).
 */
final class Links {
    private Links() {}

    static final class Shared {
        /** Coordenadas do lugar (NaN = o link não traz). */
        double lat = Double.NaN, lon = Double.NaN;
        /** Nome do lugar, se o texto ou o link traz. */
        String name;
        /** Primeiro link do texto (para abrir um link curto do Google, que não traz as coordenadas). */
        String url;
        /** O resto do texto (nome e endereço), para buscar quando não há coordenadas. */
        String text;
        /** O texto inteiro como chegou (para mostrar quando não deu para achar o lugar). */
        String raw;
        /** "Vou chegar às 16:42 em X. Acompanhe meu percurso": o app já está navegando até X. */
        boolean driving;
        /** Viagem: o nome do lugar e o endereço separados (addr null se o texto não traz). */
        String addr;
        /** Viagem: hora de chegada que o app disse ("16:03" → 16*60+3), -1 se não disse. */
        int arriveMin = -1;

        boolean hasPoint() { return !Double.isNaN(lat); }
    }

    private static final String NUM = "(-?\\d{1,3}(?:\\.\\d+)?)";
    private static final Pattern URL = Pattern.compile("(?i)\\b(?:https?://|geo:)\\S+");
    private static final Pattern PLACE_3D4D = Pattern.compile("!3d" + NUM + "!4d" + NUM);
    private static final Pattern PARAM = Pattern.compile(
            "(?i)[?&;](?:q|ll|query|destination|daddr|center|sll|to)=(?:loc:|ll\\.)?" + NUM + "\\s*,\\s*" + NUM);
    private static final Pattern AT = Pattern.compile("@" + NUM + "," + NUM);
    private static final Pattern GEO = Pattern.compile("(?i)^geo:" + NUM + "\\s*,\\s*" + NUM);
    private static final Pattern GEO_Q = Pattern.compile("(?i)^geo:[^?]*\\?(?:.*&)?q=([^&]+)");
    private static final Pattern WAZE_HASH = Pattern.compile("(?i)waze\\.com/ul/h([0-9b-hjkmnp-z]{5,12})");
    private static final Pattern PLACE_NAME = Pattern.compile("(?i)/maps/place/([^/@?]+)");
    private static final String NUMD = "(-?\\d{1,3}\\.\\d+)";
    private static final Pattern PLAIN = Pattern.compile("^\\s*" + NUMD + "\\s*[,;\\s]\\s*" + NUMD + "\\s*$");
    private static final Pattern NAME_PREFIX = Pattern.compile(
            "(?i)^(?:use o waze para (?:chegar|ir) (?:a|ao|à|até|em|no|na)|vamos para|vamos pra|bora para|bora pra|"
            + "me encontre (?:em|no|na)|encontre-me (?:em|no|na)|estou indo para|estou (?:em|no|na)|let's go to|meet me at|"
            + "drive to|use waze to drive to)\\s+");

    /** null se o texto não é link nem coordenada (busca normal). */
    static Shared parse(String text) {
        if (text == null) return null;
        String t = text.trim();
        if (t.isEmpty()) return null;
        Shared s = new Shared();
        s.raw = t;
        Matcher plain = PLAIN.matcher(t);
        if (plain.matches() && set(s, plain.group(1), plain.group(2))) return s;

        Matcher u = URL.matcher(t);
        if (!u.find()) return null;
        s.url = u.group().replaceAll("[)\\].,;!]+$", "");
        point(s, s.url);
        // Texto sem o link: nome e endereço (o Maps manda "Nome\nEndereço\nlink").
        String rest = (t.substring(0, u.start()) + "\n" + t.substring(u.end())).trim();
        rest = rest.replaceAll("[ \\t]+", " ").replaceAll(":\\s*$", "").trim();
        if (eta(s, rest)) return s;
        String[] lines = rest.isEmpty() ? new String[0] : rest.split("\\s*\\n\\s*");
        if (lines.length > 0) {
            String first = NAME_PREFIX.matcher(lines[0]).replaceFirst("").replaceAll(":\\s*$", "").trim();
            if (!first.isEmpty() && s.name == null) s.name = first;
            StringBuilder b = new StringBuilder();
            // Endereço: as linhas depois do nome; se só tem uma linha, ela mesma.
            for (int i = lines.length > 1 ? 1 : 0; i < lines.length; i++) {
                if (lines[i].isEmpty()) continue;
                if (b.length() > 0) b.append(", ");
                b.append(i == 0 ? first : lines[i]);
            }
            if (b.length() > 0) s.text = b.toString();
        }
        if (s.text == null && s.url.toLowerCase(Locale.ROOT).startsWith("geo:")) {
            Matcher q = GEO_Q.matcher(s.url);
            if (q.find()) {
                String addr = decode(q.group(1).replace('+', ' ')).trim();
                if (!addr.isEmpty() && !PLAIN.matcher(addr.replaceAll("\\(.*\\)", "")).matches()) s.text = addr;
            }
        }
        return s;
    }

    private static final Pattern FOLLOW = Pattern.compile(
            "(?is)[.!]?\\s*(?:acompanhe|siga|veja|follow|track)\\s+(?:o\\s+)?(?:meu|minha|my)\\s+(?:percurso|viagem|trajeto|rota|drive|trip|route)\\b.*$");
    private static final Pattern ETA = Pattern.compile(
            "(?i)^(?:vou chegar|chegarei|chego|devo chegar|estou chegando|i'll arrive|i will arrive|i'll be|arriving)\\b[^\\n]*?"
            + "(\\d{1,2})[:h](\\d{2})\\s*(?:h|am|pm)?\\s*(?:às|as|à|a|ao|em|no|na|at|to|in)\\s+");
    /** "Nome do lugar - 40 Rua X, Bairro" (o Waze às vezes separa com hífen em vez de "•"). */
    private static final Pattern DASH = Pattern.compile("\\s+[-–—]\\s+");

    /**
     * Texto do Waze ao compartilhar a viagem em andamento ("Vou chegar em 16:42 às Av. X, 1740 •
     * 1740 Avenida X, Bairro. Acompanhe meu percurso no Waze: link"): o link é da viagem, não do
     * lugar, então o destino sai do texto.
     */
    private static boolean eta(Shared s, String rest) {
        String t = rest.replaceAll("\\s*\\n\\s*", " ");
        Matcher f = FOLLOW.matcher(t);
        boolean follow = f.find();
        if (follow) t = t.substring(0, f.start());
        Matcher e = ETA.matcher(t);
        boolean eta = e.find();
        if (!follow && !eta) return false;
        if (eta) {
            int h = Integer.parseInt(e.group(1)), m = Integer.parseInt(e.group(2));
            if (h < 24 && m < 60) s.arriveMin = h * 60 + m;
            t = t.substring(e.end());
        }
        t = t.replaceAll("[\\s.]+$", "").trim();
        if (t.isEmpty()) return false;
        s.driving = true;
        String[] parts = t.split("\\s*[•·|]\\s*");
        if (parts.length == 1) {
            // "G.A. Auto Elétrica - 40 Rua X, Bairro": o nome não tem número, o endereço tem.
            String[] d = DASH.split(t, 2);
            if (d.length == 2 && !d[0].matches(".*\\d.*") && d[1].matches(".*\\d.*")) parts = d;
        }
        String name = parts[0].trim();
        String addr = parts.length > 1 ? parts[1].trim() : null;
        if (addr != null && !addr.isEmpty()) s.addr = addr;
        if (s.name == null) s.name = name;
        // Nome com número já é o endereço; nome de lugar ("Oficina X") vai junto com o endereço.
        if (addr == null || addr.isEmpty() || name.matches(".*\\d.*")) s.text = name;
        else s.text = name + ", " + addr;
        return true;
    }

    /**
     * Até onde (metros) o destino de uma viagem pode estar: o que dá para rodar até a hora de
     * chegada, com folga. Sem hora (ou relógio estranho), 150 km.
     */
    static double tripRadius(int arriveMin, int nowMin) {
        if (arriveMin < 0) return 150000;
        int left = ((arriveMin - nowMin) % 1440 + 1440) % 1440;
        if (left > 12 * 60) return 150000;
        return Math.max(30000, Math.min(600000, left * 2000.0 + 20000));
    }

    /** Coordenadas e nome que o próprio link traz (também usado depois de abrir um link curto). */
    static boolean point(Shared s, String url) {
        String u = decode(url);
        Matcher m = PLACE_3D4D.matcher(u);
        boolean ok = false;
        // Do lugar (!3d!4d) vale mais que o centro da tela (@): pega o último par (é o do lugar).
        while (m.find()) ok = set(s, m.group(1), m.group(2)) || ok;
        if (!ok) {
            m = PARAM.matcher(u);
            if (m.find()) ok = set(s, m.group(1), m.group(2));
        }
        if (!ok) {
            m = GEO.matcher(u);
            if (m.find()) ok = set(s, m.group(1), m.group(2));
        }
        if (!ok) {
            m = WAZE_HASH.matcher(u);
            if (m.find()) {
                double[] p = geohash(m.group(1).toLowerCase(Locale.ROOT));
                ok = p != null && set(s, String.valueOf(p[0]), String.valueOf(p[1]));
            }
        }
        if (!ok) {
            m = AT.matcher(u);
            if (m.find()) ok = set(s, m.group(1), m.group(2));
        }
        Matcher n = PLACE_NAME.matcher(u);
        if (n.find()) {
            String name = n.group(1).replace('+', ' ').trim();
            if (!name.isEmpty() && !PLAIN.matcher(name).matches()) s.name = name;
        }
        return ok;
    }

    private static final Pattern JSON_LATLON = Pattern.compile(
            "(?i)\"lat(?:itude)?\"\\s*:\\s*\"?" + NUM + "\"?\\s*,\\s*\"(?:lon|lng|longitude)\"\\s*:\\s*\"?" + NUM);
    private static final Pattern JSON_XY = Pattern.compile(
            "(?i)\"x\"\\s*:\\s*" + NUMD + "\\s*,\\s*\"y\"\\s*:\\s*" + NUMD);
    private static final Pattern META_LAT = Pattern.compile(
            "(?i)(?:place:location:latitude|og:latitude|geo\\.position|ICBM)\"\\s+content=\"" + NUM + "[;,\\s]*(" + NUM.substring(1, NUM.length() - 1) + ")?");
    private static final Pattern META_LON = Pattern.compile(
            "(?i)(?:place:location:longitude|og:longitude)\"\\s+content=\"" + NUM);

    /**
     * Coordenadas numa página aberta a partir do link (Waze, Google): endereço com o ponto,
     * etiquetas "latitude/longitude" ou o JSON do lugar ("lat":..,"lon":.. / "x":lon,"y":lat).
     */
    static boolean pagePoint(Shared s, String page) {
        if (page == null) return false;
        Matcher m = META_LAT.matcher(page);
        if (m.find()) {
            Matcher lo = META_LON.matcher(page);
            if (lo.find() && set(s, m.group(1), lo.group(1))) return true;
            if (m.group(2) != null && set(s, m.group(1), m.group(2))) return true;
        }
        m = JSON_LATLON.matcher(page);
        if (m.find() && set(s, m.group(1), m.group(2))) return true;
        m = JSON_XY.matcher(page);
        if (m.find() && set(s, m.group(2), m.group(1))) return true;
        return point(s, page);
    }

    /** Link curto que só mostra o lugar depois de aberto (maps.app.goo.gl, goo.gl/maps). */
    static boolean isShortLink(String url) {
        if (url == null) return false;
        String u = url.toLowerCase(Locale.ROOT);
        return u.matches("^https?://(maps\\.app\\.goo\\.gl|goo\\.gl/maps|g\\.co/kgs|maps\\.google\\.com/\\?cid|share\\.google)/?.*");
    }

    /** Link de site que pode levar ao lugar quando aberto (Waze sem coordenadas, Google, etc.). */
    static boolean canOpen(String url) {
        return url != null && url.toLowerCase(Locale.ROOT).matches("^https?://.+");
    }

    private static boolean set(Shared s, String la, String lo) {
        try {
            double lat = Double.parseDouble(la), lon = Double.parseDouble(lo);
            if (Math.abs(lat) > 90 || Math.abs(lon) > 180 || (lat == 0 && lon == 0)) return false;
            s.lat = lat;
            s.lon = lon;
            return true;
        } catch (NumberFormatException e) {
            return false;
        }
    }

    private static String decode(String s) {
        try {
            return URLDecoder.decode(s.replace("+", "%2B"), "UTF-8");
        } catch (UnsupportedEncodingException | IllegalArgumentException e) {
            return s;
        }
    }

    private static final String BASE32 = "0123456789bcdefghjkmnpqrstuvwxyz";

    /** Geohash (usado nos links do Waze "waze.com/ul/h...") para o centro da célula. */
    static double[] geohash(String h) {
        double[] lat = {-90, 90}, lon = {-180, 180};
        boolean even = true;
        for (int i = 0; i < h.length(); i++) {
            int cd = BASE32.indexOf(h.charAt(i));
            if (cd < 0) return null;
            for (int mask = 16; mask > 0; mask >>= 1) {
                double[] r = even ? lon : lat;
                double mid = (r[0] + r[1]) / 2;
                if ((cd & mask) != 0) r[0] = mid; else r[1] = mid;
                even = !even;
            }
        }
        return new double[]{(lat[0] + lat[1]) / 2, (lon[0] + lon[1]) / 2};
    }
}
