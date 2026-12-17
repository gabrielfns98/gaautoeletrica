package br.com.gaautoeletrica.c4launcher;

import java.io.IOException;
import java.nio.charset.Charset;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Endereços de uma região (arquivo e/&lt;região&gt;.end da base de lugares): as ruas com as
 * casas-âncora do Cadastro Nacional de Endereços do IBGE, para achar "Rua X, 500" no ponto
 * certo (o mapa aberto quase não tem número de casa no Brasil e marcava o meio da rua).
 * Entre duas âncoras, a posição do número sai por conta (tools/enderecos_build.py garante
 * erro de até ~20 m para as casas que existem).
 *
 * Sem nada do Android aqui: os testes rodam no PC com os arquivos de verdade.
 */
final class Streets {
    private static final Charset UTF8 = Charset.forName("UTF-8");

    PlaceBase.Region region;
    String[] cityName, cityUf;   // [0] = sem cidade
    String[] cityKey;            // nome dobrado ("uberaba"), como PlaceBase.City.key
    String[][] names;            // [rua] → nomes ("Rua Artur Machado", "Rua Presidente Vargas")
    byte[][][][] words;          // [rua][nome] → palavras que importam, dobradas (" artur", " machado")
    byte[][][] types;            // [rua][nome] → tipo dobrado (" rua", " avenida") ou null
    int[] gStreet, gCity, gStart; // trechos: rua, cidade e começo das âncoras (gStart[ng] = fim)
    int[] num, x, y;             // âncoras: número e posição (1e-5 grau), em ordem de número por trecho
    int anchors;

    int groups() { return gStreet.length; }

    // ============================================================================ arquivo

    static Streets parse(byte[] b, PlaceBase.Region r) throws IOException {
        try {
            Streets S = new Streets();
            S.region = r;
            int[] pos = {0};
            if (!"END1".equals(line(b, pos))) throw new IOException("endereços com formato desconhecido");
            String[] h = line(b, pos).split("\t");
            int nr = Integer.parseInt(h[0]), ng = Integer.parseInt(h[1]), nc = Integer.parseInt(h[2]);
            int px = Integer.parseInt(h[3]), py = Integer.parseInt(h[4]);
            S.cityName = new String[nc + 1];
            S.cityUf = new String[nc + 1];
            S.cityKey = new String[nc + 1];
            S.cityKey[0] = "";
            for (int k = 1; k <= nc; k++) {
                String[] c = line(b, pos).split("\t", -1);
                S.cityName[k] = c[0];
                S.cityUf[k] = c.length > 1 ? c[1] : "";
                S.cityKey[k] = new String(PlaceBase.fold(c[0]), UTF8).trim();
            }
            S.names = new String[nr][];
            S.words = new byte[nr][][][];
            S.types = new byte[nr][][];
            for (int k = 0; k < nr; k++) {
                String[] alt = line(b, pos).split("\\|");
                S.names[k] = alt;
                S.words[k] = new byte[alt.length][][];
                S.types[k] = new byte[alt.length][];
                for (int a = 0; a < alt.length; a++) {
                    byte[][] w = PlaceBase.words(PlaceBase.fold(alt[a]));
                    byte[] type = w.length > 1 ? type(w[0]) : null;
                    S.types[k][a] = type;
                    S.words[k][a] = nameWords(w, type != null ? 1 : 0);
                }
            }
            // Duas passadas: conta as âncoras, depois lê.
            int p0 = pos[0], p = p0, total = 0;
            int[] v = new int[1];
            for (int g = 0; g < ng; g++) {
                p = varint(b, p, v); // rua
                p = varint(b, p, v); // cidade
                p = varint(b, p, v);
                int k = v[0];
                total += k;
                for (int a = 0; a < 3 * k; a++) p = varint(b, p, v);
            }
            if (p != b.length) throw new IOException("endereços com tamanho errado");
            S.gStreet = new int[ng];
            S.gCity = new int[ng];
            S.gStart = new int[ng + 1];
            S.num = new int[total];
            S.x = new int[total];
            S.y = new int[total];
            p = p0;
            int o = 0;
            for (int g = 0; g < ng; g++) {
                p = varint(b, p, v);
                if (v[0] >= nr) throw new IOException("rua fora da lista");
                S.gStreet[g] = v[0];
                p = varint(b, p, v);
                if (v[0] > nc) throw new IOException("cidade fora da lista");
                S.gCity[g] = v[0];
                p = varint(b, p, v);
                int k = v[0];
                S.gStart[g] = o;
                int n = 0;
                for (int a = 0; a < k; a++) {
                    p = varint(b, p, v);
                    n = a == 0 ? v[0] : n + v[0];
                    S.num[o] = n;
                    p = varint(b, p, v);
                    px += (v[0] >>> 1) ^ -(v[0] & 1);
                    p = varint(b, p, v);
                    py += (v[0] >>> 1) ^ -(v[0] & 1);
                    S.x[o] = px;
                    S.y[o] = py;
                    o++;
                }
            }
            S.gStart[ng] = o;
            S.anchors = total;
            return S;
        } catch (RuntimeException e) {
            throw new IOException("endereços corrompidos");
        }
    }

    private static int varint(byte[] b, int p, int[] out) {
        int v = 0, s = 0, c;
        do { c = b[p++] & 0xFF; v |= (c & 0x7F) << s; s += 7; } while (c >= 0x80);
        out[0] = v;
        return p;
    }

    private static String line(byte[] b, int[] pos) throws IOException {
        for (int i = pos[0]; i < b.length; i++) {
            if (b[i] == '\n') {
                String s = new String(b, pos[0], i - pos[0], UTF8);
                pos[0] = i + 1;
                return s;
            }
        }
        throw new IOException("endereços cortados");
    }

    // ============================================================================ palavras

    // Tipo de rua: como se escreve → como está na base.
    private static final String[][] TYPES = {
            {"rua", "rua"}, {"r", "rua"}, {"avenida", "avenida"}, {"av", "avenida"}, {"avda", "avenida"},
            {"travessa", "travessa"}, {"tv", "travessa"}, {"trav", "travessa"}, {"alameda", "alameda"},
            {"al", "alameda"}, {"praca", "praca"}, {"pc", "praca"}, {"pca", "praca"}, {"rodovia", "rodovia"},
            {"rod", "rodovia"}, {"estrada", "estrada"}, {"estr", "estrada"}, {"est", "estrada"}, {"largo", "largo"},
            {"lgo", "largo"}, {"viela", "viela"}, {"beco", "beco"}, {"via", "via"}, {"acesso", "acesso"},
            {"ladeira", "ladeira"}, {"ld", "ladeira"}, {"passagem", "passagem"}, {"servidao", "servidao"},
            {"vila", "vila"}, {"quadra", "quadra"}, {"qd", "quadra"}, {"parque", "parque"}, {"marginal", "marginal"},
            {"anel", "anel"}, {"contorno", "contorno"}, {"corredor", "corredor"}, {"caminho", "caminho"},
            {"calcadao", "calcadao"}, {"boulevard", "boulevard"}, {"jardim", "jardim"}, {"conjunto", "conjunto"},
    };

    // Título abreviado → por extenso (a base escreve tudo por extenso).
    private static final String[][] ABBREV = {
            {"dr", "doutor"}, {"dra", "doutora"}, {"cel", "coronel"}, {"prof", "professor"}, {"profa", "professora"},
            {"gov", "governador"}, {"pres", "presidente"}, {"sen", "senador"}, {"dep", "deputado"},
            {"mal", "marechal"}, {"gen", "general"}, {"cap", "capitao"}, {"ten", "tenente"}, {"sgt", "sargento"},
            {"cmte", "comandante"}, {"com", "comendador"}, {"sto", "santo"}, {"sta", "santa"}, {"sr", "senhor"},
            {"sra", "senhora"}, {"eng", "engenheiro"}, {"des", "desembargador"}, {"pe", "padre"}, {"vig", "vigario"},
            {"min", "ministro"}, {"brig", "brigadeiro"}, {"alm", "almirante"}, {"maj", "major"}, {"ver", "vereador"},
            {"pref", "prefeito"}, {"cons", "conselheiro"}, {"visc", "visconde"}, {"bar", "barao"}, {"mons", "monsenhor"},
            {"n", "nossa"}, {"nsa", "nossa"}, {"sao", "sao"}, {"s", "sao"},
    };

    // Não ajudam a achar a rua (e muita gente não digita).
    private static final String SMALL = " de da do das dos e d ";
    // Títulos que muita gente não digita ("Rua Manoel Borges" é a "Rua Coronel Manoel Borges").
    private static final String TITLES = spellAll(" doutor doutora coronel professor professora governador presidente senador "
            + "deputado marechal general capitao tenente sargento comandante comendador engenheiro desembargador "
            + "padre vigario ministro brigadeiro almirante major vereador prefeito conselheiro visconde barao "
            + "monsenhor dom dona frei irma irmao madre santo santa sao senhor senhora ");

    /**
     * Grafias que dão no mesmo nome: Tereza/Teresa, Luiz/Luis, Souza/Sousa, Thereza, Mello/Melo,
     * Ypiranga/Ipiranga, Philomena/Filomena. Vale para o digitado e para a base (só para comparar).
     */
    static String spell(String s) {
        if (s.isEmpty() || (s.charAt(0) >= '0' && s.charAt(0) <= '9')) return s;
        StringBuilder b = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            char n = i + 1 < s.length() ? s.charAt(i + 1) : 0;
            if ((c == 't' || c == 'p') && n == 'h') { // th → t, ph → f
                c = c == 't' ? 't' : 'f';
                i++;
            } else if (c == 'y') {
                c = 'i';
            } else if (c == 'z' && i > 0) {
                c = 's';
            }
            if (b.length() > 0 && b.charAt(b.length() - 1) == c && c >= 'a' && c <= 'z') continue; // ll → l
            b.append(c);
        }
        return b.toString();
    }

    private static String spellAll(String words) {
        StringBuilder b = new StringBuilder(" ");
        for (String w : words.trim().split("\\s+")) b.append(spell(w)).append(' ');
        return b.toString();
    }

    /** O tipo de rua (" rua", " avenida"...) que a palavra dobrada é, ou null. */
    static byte[] type(byte[] w) {
        String s = new String(w, UTF8).trim();
        for (String[] t : TYPES) if (t[0].equals(s)) return (" " + t[1]).getBytes(UTF8);
        return null;
    }

    // Número por extenso → algarismo ("Sete de Setembro" = "7 de Setembro").
    private static final String[] NUMS = {"zero", "um", "dois", "tres", "quatro", "cinco", "seis", "sete", "oito",
            "nove", "dez", "onze", "doze", "treze", "quatorze", "quinze", "dezesseis", "dezessete", "dezoito",
            "dezenove", "vinte"};
    private static final java.util.regex.Pattern ROMAN = java.util.regex.Pattern.compile("^(x{0,3})(ix|iv|v?i{0,3})$");

    /** Palavras que importam de um nome dobrado (sem o tipo, sem "de/da/do", títulos por extenso, números em algarismo). */
    static byte[][] nameWords(byte[][] w, int from) {
        List<byte[]> out = new ArrayList<byte[]>();
        for (int i = from; i < w.length; i++) {
            String s = new String(w[i], UTF8).trim();
            if (SMALL.contains(" " + s + " ")) continue;
            for (String[] a : ABBREV) {
                if (a[0].equals(s)) {
                    s = a[1];
                    break;
                }
            }
            s = spell(number(s));
            out.add((" " + s).getBytes(UTF8));
        }
        return out.toArray(new byte[0][]);
    }

    /** "sete" → "7", "xv" → "15", "primeiro" → "1"; o resto fica igual. */
    static String number(String s) {
        for (int k = 0; k < NUMS.length; k++) if (NUMS[k].equals(s)) return String.valueOf(k);
        if (s.equals("primeiro") || s.equals("uma")) return "1";
        if (s.equals("catorze")) return "14";
        if (s.equals("trinta")) return "30";
        if (s.length() >= 2) {
            java.util.regex.Matcher m = ROMAN.matcher(s);
            if (m.matches()) {
                int v = 10 * m.group(1).length();
                String u = m.group(2);
                v += u.equals("ix") ? 9 : u.equals("iv") ? 4 : (u.startsWith("v") ? 5 + u.length() - 1 : u.length());
                if (v > 0) return String.valueOf(v);
            }
        }
        return s;
    }

    private static boolean title(byte[] w) {
        return TITLES.contains(new String(w, UTF8) + " ");
    }

    // ============================================================================ o que se digitou

    /** "Rua Artur Machado, 500, Centro, Uberaba": tipo, palavras da rua, número e o resto. */
    static final class Query {
        byte[] type;      // " rua" ou null (não digitou)
        byte[][] raw;     // a rua dobrada, palavra por palavra (com o tipo)
        byte[][] words;   // palavras da rua que importam
        int number = -1;  // -1 = sem número
        String rest = ""; // depois do número (bairro, cidade): para achar a cidade
        String street;    // a rua como se digitou (para mostrar quando não acha)
    }

    private static final java.util.regex.Pattern NUM = java.util.regex.Pattern.compile("^(\\d{1,6})[A-Za-z]?$");

    /** null se não dá para ler uma rua no que se digitou. */
    static Query query(String text) {
        if (text == null) return null;
        String t = Places.cleanQuery(text);
        String[] parts = t.split("\\s*,\\s*");
        Query q = new Query();
        String street = parts[0];
        StringBuilder rest = new StringBuilder();
        int from = 1;
        if (parts.length >= 2) {
            java.util.regex.Matcher m = NUM.matcher(parts[1].trim());
            if (m.matches()) {
                q.number = Integer.parseInt(m.group(1));
                from = 2;
            } else {
                // "Rua X, 500 Centro" / "Rua X, 500 - Centro"
                java.util.regex.Matcher m2 = java.util.regex.Pattern.compile("^(\\d{1,6})[A-Za-z]?\\s+(.*)$").matcher(parts[1].trim());
                if (m2.matches()) {
                    q.number = Integer.parseInt(m2.group(1));
                    rest.append(m2.group(2));
                    from = 2;
                }
            }
        }
        if (q.number < 0) {
            // Número no meio: "Rua X 500 Centro Uberaba"; "Rua 7" é o nome da rua.
            String[] tk = street.trim().split("\\s+");
            for (int i = tk.length - 1; i >= 1; i--) {
                java.util.regex.Matcher m = NUM.matcher(tk[i]);
                if (!m.matches()) continue;
                byte[][] before = PlaceBase.words(PlaceBase.fold(join(tk, 0, i)));
                boolean onlyType = before.length == 1 && type(before[0]) != null;
                boolean afterDe = i >= 1 && tk[i - 1].matches("(?i)de|da|do|br|[a-z]{2}-?");
                if (onlyType || afterDe) break; // "Rua 7", "Avenida 7 de Setembro", "Rodovia BR 050"
                q.number = Integer.parseInt(m.group(1));
                String after = join(tk, i + 1, tk.length);
                street = join(tk, 0, i);
                if (!after.isEmpty()) rest.append(after);
                break;
            }
        }
        for (int i = from; i < parts.length; i++) {
            if (rest.length() > 0) rest.append(", ");
            rest.append(parts[i]);
        }
        byte[][] w = PlaceBase.words(PlaceBase.fold(street));
        if (w.length == 0) return null;
        q.type = w.length > 1 ? type(w[0]) : null;
        q.raw = w;
        q.words = nameWords(w, q.type != null ? 1 : 0);
        if (q.words.length == 0) return null;
        q.rest = rest.toString();
        q.street = street.trim();
        return q;
    }

    /**
     * Endereço que não começa pela rua ("Ipiranga, Rua São Luís, 40"): põe a parte que começa
     * com Rua/Avenida/... na frente ("Rua São Luís, 40, Ipiranga"). Se nenhuma começa, fica igual.
     */
    static String streetFirst(String addr) {
        if (addr == null) return null;
        String[] parts = addr.split("\\s*,\\s*|\\s+-\\s+");
        if (parts.length < 2 || startsWithType(parts[0])) return addr;
        for (int j = 1; j < parts.length; j++) {
            if (!startsWithType(parts[j])) continue;
            StringBuilder b = new StringBuilder(parts[j]);
            for (int k = j + 1; k < parts.length; k++) b.append(", ").append(parts[k]);
            for (int k = 0; k < j; k++) b.append(", ").append(parts[k]);
            return b.toString();
        }
        return addr;
    }

    private static boolean startsWithType(String part) {
        byte[][] w = PlaceBase.words(PlaceBase.fold(Places.cleanQuery(part)));
        return w.length > 1 && type(w[0]) != null;
    }

    private static String join(String[] tk, int from, int to) {
        StringBuilder sb = new StringBuilder();
        for (int i = from; i < to; i++) {
            if (sb.length() > 0) sb.append(' ');
            sb.append(tk[i]);
        }
        return sb.toString();
    }

    // ============================================================================ nota

    /**
     * Quanto o nome bate com o que se digitou (0 = não bate): todas as palavras digitadas têm
     * que estar no nome (a mesma, o começo dela ou com uma letra errada); quanto mais do nome
     * foi digitado, maior. +2 se o tipo é o digitado, -1 se é outro.
     */
    static double match(Query q, byte[][] name, byte[] type) {
        return match(q, name, type, null);
    }

    // Palavras que fazem ser outra rua: "José da Silva Filho" não é a "José da Silva".
    private static final String KEEP = spellAll(" filho filha neto neta junior jr sobrinho sobrinha segundo terceiro ");

    /**
     * Como match(); similar[0] = true quando o nome da base não tem uma das palavras digitadas
     * ("Rua Sebastiana Tereza da Silva Montandon" e a base tem "Rua Sebastiana Tereza da Silva").
     * Isso só vale com 4 palavras ou mais, todas as outras batendo certinho e o nome da base
     * inteiro coberto; a nota fica abaixo da rua com o nome todo (a palavra a mais conta contra).
     */
    static double match(Query q, byte[][] name, byte[] type, boolean[] similar) {
        if (name.length == 0) return 0;
        boolean[] used = new boolean[name.length];
        double got = 0;
        int missing = 0;
        for (byte[] w : q.words) {
            int best = -1;
            double bw = 0;
            for (int i = 0; i < name.length; i++) {
                if (used[i]) continue;
                double s = Arrays.equals(w, name[i]) ? 1
                        : w.length >= 4 && startsWith(name[i], w) && !digit(w) ? 0.8
                        : w.length >= 6 && !digit(w) && oneEdit(w, name[i]) ? 0.7 : 0;
                if (s > bw) {
                    bw = s;
                    best = i;
                }
            }
            if (best < 0) {
                if (++missing > 1 || q.words.length < 4 || digit(w) || w.length < 5
                        || KEEP.contains(new String(w, UTF8) + " ")) return 0;
                continue;
            }
            used[best] = true;
            got += bw;
        }
        // O que faltou do nome: título (Doutor, Coronel) pesa metade.
        double total = 0, have = 0;
        for (int i = 0; i < name.length; i++) {
            boolean t = title(name[i]);
            double wgt = t ? 0.5 : 1;
            total += wgt;
            if (used[i]) have += wgt;
            else if (missing > 0 && !t) return 0; // faltou palavra dos dois lados: é outra rua
        }
        // Com uma palavra a mais, as outras têm que bater certinho (sem começo de palavra nem letra errada).
        if (missing > 0 && got < q.words.length - 1) return 0;
        double s = 10 * (have / total) * (got / q.words.length);
        if (q.type != null && type != null) s += Arrays.equals(q.type, type) ? 2 : -1;
        if (similar != null) similar[0] = missing > 0;
        return s;
    }

    private static boolean digit(byte[] w) {
        return w.length > 1 && w[1] >= '0' && w[1] <= '9';
    }

    private static boolean startsWith(byte[] a, byte[] prefix) {
        if (prefix.length > a.length) return false;
        for (int i = 0; i < prefix.length; i++) if (a[i] != prefix[i]) return false;
        return true;
    }

    private static boolean oneEdit(byte[] a, byte[] b) {
        int la = a.length, lb = b.length;
        if (Math.abs(la - lb) > 1) return false;
        int i = 0, j = 0, diff = 0;
        while (i < la && j < lb) {
            if (a[i] == b[j]) {
                i++;
                j++;
                continue;
            }
            if (++diff > 1) return false;
            if (la > lb) i++;
            else if (lb > la) j++;
            else {
                i++;
                j++;
            }
        }
        return diff + (la - i) + (lb - j) <= 1;
    }

    // ============================================================================ posição

    /**
     * Posição do número no trecho g (1e-5 grau): {x, y, como}. como: 0 = está na base,
     * 1 = entre duas casas da base (conta), 2 = fora da numeração do trecho (ponta mais perto).
     * Sem número: a casa do trecho mais perto de (lat, lon).
     */
    int[] position(int g, int n, double lat, double lon) {
        int a = gStart[g], b = gStart[g + 1] - 1;
        if (n < 0) {
            int best = a;
            double bd = Double.MAX_VALUE, cl = Math.cos(Math.toRadians(lat));
            for (int i = a; i <= b; i++) {
                double dx = (x[i] / 1e5 - lon) * cl, dy = y[i] / 1e5 - lat;
                double d = dx * dx + dy * dy;
                if (d < bd) {
                    bd = d;
                    best = i;
                }
            }
            return new int[]{x[best], y[best], 1};
        }
        // Um pouco antes do primeiro ou depois do último número da base: segue a rua a partir da
        // casa da ponta. Bem fora da numeração: fica na ponta ("número aproximado").
        int slack = Math.max(60, (num[b] - num[a]) / 20);
        if (n <= num[a]) {
            if (n == num[a]) return new int[]{x[a], y[a], 0};
            return num[a] - n <= slack ? past(g, a, a + 1, n) : new int[]{x[a], y[a], 2};
        }
        if (n >= num[b]) {
            if (n == num[b]) return new int[]{x[b], y[b], 0};
            return n - num[b] <= slack ? past(g, b, b - 1, n) : new int[]{x[b], y[b], 2};
        }
        int lo = a, hi = b; // num[lo] < n < num[hi]
        while (hi - lo > 1) {
            int mid = (lo + hi) >>> 1;
            if (num[mid] == n) return new int[]{x[mid], y[mid], 0};
            if (num[mid] < n) lo = mid;
            else hi = mid;
        }
        double t = (n - num[lo]) / (double) (num[hi] - num[lo]);
        return new int[]{(int) Math.round(x[lo] + t * (x[hi] - x[lo])), (int) Math.round(y[lo] + t * (y[hi] - y[lo])), 1};
    }

    /**
     * O número n antes da primeira (ou depois da última) casa do trecho: anda da ponta `end` na
     * direção de `next` → `end`, com os metros por número do trecho (no máximo 100 m). Trecho
     * curto demais para saber a direção: a casa da ponta.
     */
    private int[] past(int g, int end, int next, int n) {
        int a = gStart[g], b = gStart[g + 1] - 1;
        if (next < a || next > b) return new int[]{x[end], y[end], 1};
        double cl = Math.cos(Math.toRadians(y[end] / 1e5));
        double path = 0;
        for (int i = a; i < b; i++) path += meters(i, i + 1, cl);
        int span = num[b] - num[a];
        double seg = meters(next, end, cl);
        if (span < 10 || path < 5 || seg < 3) return new int[]{x[end], y[end], 1};
        double go = Math.min(Math.abs(n - num[end]) * path / span, 100);
        double f = go / seg;
        return new int[]{(int) Math.round(x[end] + (x[end] - x[next]) * f),
                (int) Math.round(y[end] + (y[end] - y[next]) * f), 1};
    }

    private double meters(int i, int j, double cosLat) {
        double dx = (x[j] - x[i]) * cosLat * 1.1132, dy = (y[j] - y[i]) * 1.1057;
        return Math.sqrt(dx * dx + dy * dy);
    }

    /** Distância (m) do ponto até o trecho g: a linha pelas casas, em ordem de número. */
    double distanceTo(int g, double lat, double lon) {
        int a = gStart[g], b = gStart[g + 1] - 1;
        double cl = Math.cos(Math.toRadians(lat));
        double best = Double.MAX_VALUE;
        double px = (x[a] / 1e5 - lon) * cl * 111320, py = (y[a] / 1e5 - lat) * 110570;
        if (a == b) return Math.sqrt(px * px + py * py);
        for (int i = a + 1; i <= b; i++) {
            double qx = (x[i] / 1e5 - lon) * cl * 111320, qy = (y[i] / 1e5 - lat) * 110570;
            double dx = qx - px, dy = qy - py, len = dx * dx + dy * dy;
            double t = len == 0 ? 0 : Math.max(0, Math.min(1, -(px * dx + py * dy) / len));
            double cx = px + t * dx, cy = py + t * dy;
            best = Math.min(best, Math.sqrt(cx * cx + cy * cy));
            px = qx;
            py = qy;
        }
        return best;
    }

    private Map<String, int[]> index; // palavra (como em words) → ruas que a têm em algum nome

    /** Ruas que têm alguma das palavras, igualzinho (índice feito na primeira vez). */
    synchronized int[] streetsWith(byte[][] ws) {
        if (index == null) {
            Map<String, List<Integer>> tmp = new HashMap<String, List<Integer>>();
            for (int k = 0; k < words.length; k++) {
                for (byte[][] alias : words[k]) {
                    for (byte[] w : alias) {
                        String key = new String(w, UTF8);
                        List<Integer> l = tmp.get(key);
                        if (l == null) tmp.put(key, l = new ArrayList<Integer>(2));
                        if (l.isEmpty() || l.get(l.size() - 1) != k) l.add(k);
                    }
                }
            }
            index = new HashMap<String, int[]>(tmp.size() * 2);
            for (Map.Entry<String, List<Integer>> e : tmp.entrySet()) {
                List<Integer> l = e.getValue();
                int[] arr = new int[l.size()];
                for (int i = 0; i < arr.length; i++) arr[i] = l.get(i);
                index.put(e.getKey(), arr);
            }
        }
        boolean[] seen = new boolean[words.length];
        int n = 0;
        for (byte[] w : ws) {
            int[] arr = index.get(new String(w, UTF8));
            if (arr == null) continue;
            for (int k : arr) if (!seen[k]) { seen[k] = true; n++; }
        }
        int[] out = new int[n];
        for (int k = 0, o = 0; k < seen.length; k++) if (seen[k]) out[o++] = k;
        return out;
    }

    private int[][] groupsOf; // rua → seus trechos

    /** Os trechos (grupos) da rua k. */
    synchronized int[] groupsOf(int k) {
        if (groupsOf == null) {
            int[] cnt = new int[names.length];
            for (int g = 0; g < gStreet.length; g++) cnt[gStreet[g]]++;
            int[][] go = new int[names.length][];
            for (int r = 0; r < names.length; r++) go[r] = new int[cnt[r]];
            int[] fill = new int[names.length];
            for (int g = 0; g < gStreet.length; g++) go[gStreet[g]][fill[gStreet[g]]++] = g;
            groupsOf = go;
        }
        return groupsOf[k];
    }

    /** Menor e maior número do trecho. */
    int first(int g) { return num[gStart[g]]; }

    int last(int g) { return num[gStart[g + 1] - 1]; }

    /** "Rua Artur Machado" → "Rua Artur Machado, 500". */
    static String title(String name, int n) {
        return n < 0 ? name : name + ", " + n;
    }

    static String upper(String s) {
        return s.toUpperCase(Locale.ROOT);
    }
}
