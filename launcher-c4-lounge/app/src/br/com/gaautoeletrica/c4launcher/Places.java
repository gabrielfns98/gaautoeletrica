package br.com.gaautoeletrica.c4launcher;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

/** Lugares da busca (Nominatim / OpenStreetMap). */
final class Places {
    private Places() {}

    static final class Place {
        final String name, detail;
        final double lat, lon;
        double distance = Double.NaN; // metros até o carro, quando se sabe

        Place(String name, String detail, double lat, double lon) {
            this.name = name; this.detail = detail; this.lat = lat; this.lon = lon;
        }

        /** Para salvar (Casa / Trabalho): nome|detalhe|lat|lon. */
        String serialize() {
            return clean(name) + "|" + clean(detail) + "|" + lat + "|" + lon;
        }

        static Place parse(String s) {
            if (s == null) return null;
            String[] p = s.split("\\|", -1);
            if (p.length != 4) return null;
            try {
                return new Place(p[0], p[1], Double.parseDouble(p[2]), Double.parseDouble(p[3]));
            } catch (NumberFormatException e) {
                return null;
            }
        }

        private static String clean(String s) { return s == null ? "" : s.replace('|', ' '); }
    }

    /** Lê a resposta do /search do Nominatim (format=jsonv2, addressdetails=1). */
    static List<Place> parseNominatim(String json) {
        List<Place> out = new ArrayList<>();
        Object root = Json.parse(json);
        if (!(root instanceof List)) return out;
        for (Object o : (List<?>) root) {
            double lat = Json.num(o, "lat"), lon = Json.num(o, "lon");
            if (Double.isNaN(lat) || Double.isNaN(lon)) continue;
            String display = Json.str(o, "display_name");
            String name = Json.str(o, "name");
            Map<String, Object> addr = Json.obj(o, "address");
            String road = addr == null ? null : first(addr, "road", "pedestrian", "residential");
            String number = addr == null ? null : Json.str(addr, "house_number");
            String area = addr == null ? null : first(addr, "suburb", "neighbourhood", "quarter", "city_district");
            String city = addr == null ? null : first(addr, "city", "town", "village", "municipality");
            String street = road == null ? null : number == null ? road : road + ", " + number;

            String title, detail;
            if (!empty(name)) {
                title = name;
                detail = join(street, area, city);
            } else if (street != null) {
                title = street;
                detail = join(area, city, null);
            } else {
                String[] parts = display == null ? new String[]{"Lugar"} : display.split(",\\s*");
                title = parts[0];
                detail = parts.length > 1 ? join(parts[1], parts.length > 2 ? parts[2] : null, null) : "";
            }
            if ("fuel".equals(Json.str(o, "type")) && (empty(name))) title = "Posto";
            out.add(new Place(title, detail == null ? "" : detail, lat, lon));
        }
        return out;
    }

    /** Ordena pela distância até (lat, lon) e preenche Place.distance. */
    static void sortByDistance(List<Place> list, double lat, double lon) {
        for (Place p : list) p.distance = Geo.distance(lat, lon, p.lat, p.lon);
        Collections.sort(list, new Comparator<Place>() {
            @Override public int compare(Place a, Place b) { return Double.compare(a.distance, b.distance); }
        });
    }

    private static String first(Map<String, Object> m, String... keys) {
        for (String k : keys) {
            String v = Json.str(m, k);
            if (!empty(v)) return v;
        }
        return null;
    }

    private static boolean empty(String s) { return s == null || s.trim().isEmpty(); }

    private static String join(String a, String b, String c) {
        StringBuilder sb = new StringBuilder();
        for (String s : new String[]{a, b, c}) {
            if (empty(s)) continue;
            if (sb.indexOf(s) >= 0) continue; // "Brasília · Brasília"
            if (sb.length() > 0) sb.append(" · ");
            sb.append(s);
        }
        return sb.toString();
    }
}
