package br.com.gaautoeletrica.c4launcher;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

/**
 * Lugares da busca (base de lugares do launcher, Google pelo Android, Photon e Nominatim do
 * OpenStreetMap, CEP pelo ViaCEP).
 */
final class Places {
    private Places() {}

    static final class Place {
        final String name, detail;
        final double lat, lon;
        double distance = Double.NaN; // metros até o carro, quando se sabe
        boolean base;   // veio da base de lugares do launcher (PlaceBase)
        boolean strong; // da base e bate todas as palavras pelo nome (ou pelo tipo)
        boolean target; // está na cidade que a pessoa digitou ("pizzaria em Franca"): conta como perto
        boolean addr;   // da base de endereços do IBGE (rua e número), não de empresas
        boolean similar; // endereço da base sem uma das palavras digitadas: confere o nome na lista
        boolean moved;   // empresa com o pino longe do próprio endereço: posição pela rua do endereço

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

    /** Lê a resposta do Photon (GeoJSON). Só lugares no Brasil, na ordem do servidor (relevância). */
    static List<Place> parsePhoton(String json) {
        List<Place> out = new ArrayList<>();
        Object root = Json.parse(json);
        for (Object f : Json.list(root, "features")) {
            Map<String, Object> p = Json.obj(f, "properties");
            if (p == null) continue;
            String cc = Json.str(p, "countrycode");
            if (cc != null && !cc.equalsIgnoreCase("BR")) continue;
            List<Object> c = Json.list(Json.obj(f, "geometry"), "coordinates");
            if (c.size() < 2 || !(c.get(0) instanceof Double) || !(c.get(1) instanceof Double)) continue;
            double lon = (Double) c.get(0), lat = (Double) c.get(1);
            String name = Json.str(p, "name");
            String road = Json.str(p, "street");
            String number = Json.str(p, "housenumber");
            String area = first(p, "district", "locality");
            String city = first(p, "city", "county");
            String state = Json.str(p, "state");
            String street = road == null ? null : number == null ? road : road + ", " + number;
            String title, detail;
            if (!empty(name)) {
                // Rua sem número: o "name" já é a rua.
                title = name.equals(road) && number != null ? street : name;
                detail = join(name.equals(road) ? null : street, area, city);
            } else if (street != null) {
                title = street;
                detail = join(area, city, null);
            } else {
                title = !empty(city) ? city : "Lugar";
                detail = join(area, state, null);
            }
            if (empty(name) && "fuel".equals(Json.str(p, "osm_value"))) title = "Posto";
            if (empty(detail) && !empty(state) && !title.equals(state)) detail = state;
            out.add(new Place(title, detail == null ? "" : detail, lat, lon));
        }
        return out;
    }

    /** Preenche a distância até (lat, lon) sem mudar a ordem (a do servidor é a mais relevante). */
    static void fillDistance(List<Place> list, double lat, double lon) {
        for (Place p : list) p.distance = Geo.distance(lat, lon, p.lat, p.lon);
    }

    private static final String[][] ABBREV = {
            {"(?i)\\bav\\.?\\s", "Avenida "}, {"(?i)\\br\\.\\s?", "Rua "}, {"(?i)\\bal\\.\\s?", "Alameda "},
            {"(?i)\\btv\\.\\s?", "Travessa "}, {"(?i)\\bp[çc]\\.\\s?", "Praça "}, {"(?i)\\brod\\.\\s?", "Rodovia "},
            {"(?i)\\bestr\\.\\s?", "Estrada "}, {"(?i)\\bdr\\.\\s?", "Doutor "}, {"(?i)\\bsta?\\.\\s?", "Santa "},
    };

    /**
     * Arruma o endereço do jeito que se digita ou copia ("R. Augusta, 500 - Consolação, São Paulo - SP,
     * 01305-000"): tira CEP, "nº", Brasil e a sigla do estado, e escreve as abreviações por extenso.
     */
    static String cleanQuery(String q) {
        String t = " " + q.trim() + " ";
        t = t.replaceAll("\\b\\d{5}-?\\d{3}\\b", " ");                 // CEP
        t = t.replaceAll("(?i)\\b(cep|n[º°o]\\.?|número|numero)(?=\\s|\\d)", " ");
        t = t.replaceAll("[º°]", " ");
        t = t.replaceAll("(?i)[,\\s-]+brasil\\s*$", " ");
        // " - SP", "/SP", ", SP" no fim ou antes de vírgula: o nome da cidade já basta.
        t = t.replaceAll("(?i)\\s*[-/,]\\s*(AC|AL|AP|AM|BA|CE|DF|ES|GO|MA|MT|MS|MG|PA|PB|PR|PE|PI|RJ|RN|RS|RO|RR|SC|SP|SE|TO)\\b(?=\\s*(,|$))", " ");
        t = t.replaceAll("\\s+-\\s+", ", ");                             // "500 - Consolação" → "500, Consolação"
        for (String[] a : ABBREV) t = t.replaceAll(a[0], a[1]);
        // "1740 Avenida X" (como o Waze escreve) → "Avenida X 1740".
        t = t.replaceAll("(?i)(^|,)\\s*(\\d+[A-Za-z]?)\\s+((?:rua|avenida|alameda|travessa|rodovia|estrada|praça|largo|via)\\b[^,]*)", "$1 $3 $2");
        t = t.replaceAll("\\s*,[\\s,]*", ", ").replaceAll("\\s+", " ").trim();
        t = t.replaceAll("^,\\s*|,\\s*$", "").trim();
        return t.isEmpty() ? q.trim() : t;
    }

    /**
     * Versões mais curtas do endereço para tentar quando a busca não acha nada:
     * sem o bairro ("Rua X, 123, Bairro, Cidade" → "Rua X, 123, Cidade"), só rua e cidade, só a rua.
     */
    static List<String> simpler(String cleaned) {
        List<String> out = new ArrayList<>();
        String[] p = cleaned.split("\\s*,\\s*");
        if (p.length >= 4) out.add(p[0] + ", " + p[1] + ", " + p[p.length - 1]);
        if (p.length >= 3) out.add(p[0] + ", " + p[p.length - 1]);
        if (p.length >= 3 && !p[0].matches(".*\\d.*") && !p[1].matches("\\d+[A-Za-z]?")) {
            // "Nome do lugar, Rua X 123, Cidade" (texto compartilhado): só o endereço.
            StringBuilder rest = new StringBuilder();
            for (int i = 1; i < p.length; i++) rest.append(i > 1 ? ", " : "").append(p[i]);
            out.add(rest.toString());
        }
        if (p.length >= 2) {
            // "Rua X, 123" → "Rua X 123" (o Nominatim acha melhor o número junto)
            if (p[1].matches("\\d+[A-Za-z]?")) out.add(p[0] + " " + p[1] + (p.length > 2 ? ", " + p[p.length - 1] : ""));
            out.add(p[0]);
        }
        List<String> uniq = new ArrayList<>();
        for (String s : out) if (!s.equals(cleaned) && !uniq.contains(s)) uniq.add(s);
        return uniq;
    }

    /**
     * Buscas para o destino de uma viagem do Waze/Maps, da mais exata para a mais solta: o
     * endereço, nome + endereço, só rua e número, só a rua e, por fim, o nome do lugar.
     * Só valem resultados perto do carro (ver NavClient.searchNear).
     */
    static List<String> tripQueries(String name, String addr) {
        List<String> out = new ArrayList<>();
        if (addr != null) {
            String a = cleanQuery(addr);
            out.add(a);
            if (name != null && !name.matches(".*\\d.*")) out.add(cleanQuery(name + ", " + addr));
            String[] p = a.split("\\s*,\\s*");
            if (p.length > 1) out.add(p[0]);
            String street = p[0].replaceAll("\\s+\\d+[A-Za-z]?$", "").trim();
            if (street.length() > 3) out.add(street);
        }
        if (name != null && (addr == null || name.matches(".*\\d.*"))) {
            String n = cleanQuery(name);
            out.add(n);
            String[] p = n.split("\\s*,\\s*");
            if (p.length > 1 && p[0].matches(".*\\d.*")) out.add(p[0]);
        }
        List<String> uniq = new ArrayList<>();
        for (String s : out) if (!s.isEmpty() && !uniq.contains(s)) uniq.add(s);
        return uniq;
    }

    private static final java.util.regex.Pattern MARKS = java.util.regex.Pattern.compile("\\p{M}+");
    private static final String SMALL = " rua avenida alameda travessa rodovia estrada praca largo via de da do das dos e "
            + "bairro jardim vila residencial parque conjunto ";

    /** Palavras que importam (sem acento, sem "rua", "da", números e letras soltas). */
    static List<String> words(String s) {
        List<String> out = new ArrayList<>();
        if (s == null) return out;
        String t = MARKS.matcher(java.text.Normalizer.normalize(s.toLowerCase(java.util.Locale.ROOT),
                java.text.Normalizer.Form.NFD)).replaceAll("");
        for (String w : t.split("[^a-z0-9]+")) {
            if (w.length() < 3 || w.matches("\\d+") || SMALL.contains(" " + w + " ")) continue;
            out.add(w);
        }
        return out;
    }

    /**
     * O resultado é mesmo o que se buscou? A busca é solta (acha "Auto Elétrica Damião" para
     * "G.A. Auto Elétrica"): quase todas as palavras buscadas têm que estar no nome/endereço.
     */
    static boolean matches(String query, Place p) {
        List<String> q = words(query);
        if (q.isEmpty()) return true;
        List<String> got = words(p.name + " " + p.detail);
        int hit = 0;
        for (String w : q) {
            for (String g : got) {
                if (g.equals(w) || (w.length() >= 5 && oneEdit(w, g))) {
                    hit++;
                    break;
                }
            }
        }
        return hit * 10 >= q.size() * 8;
    }

    /** Uma letra trocada, a mais ou a menos ("Tereza" / "Teresa"). */
    static boolean oneEdit(String a, String b) {
        int la = a.length(), lb = b.length();
        if (Math.abs(la - lb) > 1) return false;
        int i = 0, j = 0, diff = 0;
        while (i < la && j < lb) {
            if (a.charAt(i) == b.charAt(j)) { i++; j++; continue; }
            if (++diff > 1) return false;
            if (la > lb) i++;
            else if (lb > la) j++;
            else { i++; j++; }
        }
        return diff + (la - i) + (lb - j) <= 1;
    }

    /** Até onde um resultado da busca conta como "perto do carro". */
    static final double NEAR_M = 50000;

    /**
     * Os de perto primeiro, na ordem que chegaram (a mais relevante); os de longe depois, do mais
     * perto ao mais longe. Sem a distância (sem GPS), conta como perto.
     */
    static List<Place> nearFirst(List<Place> list, double maxM) {
        List<Place> near = new ArrayList<>(), far = new ArrayList<>();
        for (Place p : list) (isNear(p, maxM) ? near : far).add(p);
        Collections.sort(far, new Comparator<Place>() {
            @Override public int compare(Place a, Place b) { return Double.compare(a.distance, b.distance); }
        });
        near.addAll(far);
        return near;
    }

    static boolean isNear(Place p, double maxM) {
        return p.target || Double.isNaN(p.distance) || p.distance <= maxM;
    }

    /**
     * Junta o que a base do launcher achou com o que veio da internet. Nome de empresa: primeiro
     * os da base que batem certinho, depois os da internet que batem com o que se buscou, depois
     * o resto. Endereço: a internet (Google/OpenStreetMap) primeiro.
     */
    static List<Place> mergeLocal(List<Place> local, List<Place> online, String q, boolean business) {
        if (local == null || local.isEmpty()) return online == null ? new ArrayList<Place>() : online;
        if (!business) return merge(online, local, 40);
        List<Place> strong = new ArrayList<>(), weak = new ArrayList<>(), good = new ArrayList<>(), rest = new ArrayList<>();
        for (Place p : local) (p.strong ? strong : weak).add(p);
        if (online != null) for (Place p : online) (matches(q, p) ? good : rest).add(p);
        List<Place> out = merge(strong, good, 40);
        out = merge(out, weak, 40);
        return merge(out, rest, 40);
    }

    /** Quantos do começo da lista (já em nearFirst) estão perto. */
    static int countNear(List<Place> list, double maxM) {
        int n = 0;
        while (n < list.size() && isNear(list.get(n), maxM)) n++;
        return n;
    }

    private static final java.util.regex.Pattern STREET = java.util.regex.Pattern.compile(
            "(?iu)^\\s*(rua|r\\.|avenida|av\\.?|alameda|al\\.|travessa|tv\\.|rodovia|rod\\.|estrada|estr\\.|"
                    + "pra[çc]a|p[çc]\\.|largo|viela|beco|via|rodoanel|br|[a-z]{2}-\\d)(\\s|-|\\d|$)");

    /** Parece endereço (tem número, CEP ou começa com Rua, Avenida...), não nome de empresa. */
    static boolean looksLikeAddress(String q) {
        if (q == null) return false;
        return q.matches("(?s).*\\d.*") || STREET.matcher(q).find();
    }

    /** "Rua Artur Machado, 500": o título termina no número da casa. */
    static boolean hasNumber(String title) {
        return title != null && title.matches("(?s).*,\\s*\\d+$");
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

    /**
     * Endereço que veio do geocodificador do Android (nas centrais com serviços do Google, é a
     * busca do Google: acha número da casa, rua nova e muitos comércios que o mapa aberto não tem).
     * feature = nome do lugar ou o número; street/number = rua e número; area = bairro.
     */
    static Place fromAddress(String feature, String street, String number, String area, String city,
                             String state, double lat, double lon) {
        String streetNum = empty(street) ? null : empty(number) ? street : street + ", " + number;
        boolean poi = !empty(feature) && !feature.matches("[\\d\\s-]+[A-Za-z]?") && !feature.equals(street)
                && !feature.equals(number) && !feature.equals(streetNum) && !feature.equals(area)
                && !feature.equals(city) && !feature.equals(state);
        String title, detail;
        if (poi) {
            title = feature;
            detail = join(streetNum, area, city);
        } else if (streetNum != null) {
            title = streetNum;
            detail = join(area, city, null);
        } else if (!empty(area)) {
            title = area;
            detail = join(city, state, null);
        } else {
            title = !empty(city) ? city : !empty(feature) ? feature : "Lugar";
            detail = empty(state) || title.equals(state) ? "" : state;
        }
        return new Place(title, detail, lat, lon);
    }

    /** Junta duas listas (a primeira na frente), sem repetir o mesmo lugar (a menos de 60 m e mesmo nome ou endereço). */
    static List<Place> merge(List<Place> first, List<Place> more, int max) {
        List<Place> out = new ArrayList<>();
        if (first != null) out.addAll(first);
        if (more != null) {
            for (Place p : more) {
                boolean dup = false;
                for (Place q : out) {
                    if (Geo.distance(p.lat, p.lon, q.lat, q.lon) < 60
                            || (p.name.equalsIgnoreCase(q.name) && Geo.distance(p.lat, p.lon, q.lat, q.lon) < 400)) {
                        dup = true;
                        break;
                    }
                }
                if (!dup) out.add(p);
            }
        }
        while (out.size() > max) out.remove(out.size() - 1);
        return out;
    }

    private static final java.util.regex.Pattern CEP = java.util.regex.Pattern.compile("(?<![\\d.])(\\d{5})[-.\\s]?(\\d{3})(?![\\d.])");

    /** CEP digitado ("38082-000", "38082000"), só os 8 números, ou null. */
    static String cep(String q) {
        if (q == null) return null;
        java.util.regex.Matcher m = CEP.matcher(q);
        return m.find() ? m.group(1) + m.group(2) : null;
    }

    /**
     * Resposta do ViaCEP mais o que a pessoa digitou junto (o número) virando uma busca:
     * "Rua X 40, Bairro, Cidade - UF". null se o CEP não existe.
     */
    static String fromViaCep(String json, String typed) {
        Object o = Json.parse(json);
        if (o == null || Json.str(o, "erro") != null) return null;
        String street = Json.str(o, "logradouro"), area = Json.str(o, "bairro");
        String city = Json.str(o, "localidade"), uf = Json.str(o, "uf");
        if (empty(city)) return null;
        String rest = typed == null ? "" : CEP.matcher(typed).replaceAll(" ");
        java.util.regex.Matcher n = java.util.regex.Pattern.compile("(?<![\\d-])(\\d{1,5}[A-Za-z]?)(?![\\d-])").matcher(rest);
        String number = n.find() ? n.group(1) : null;
        StringBuilder sb = new StringBuilder();
        if (!empty(street)) sb.append(street).append(number != null ? " " + number : "").append(", ");
        if (!empty(area)) sb.append(area).append(", ");
        sb.append(city);
        if (!empty(uf)) sb.append(" - ").append(uf);
        return sb.toString();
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
