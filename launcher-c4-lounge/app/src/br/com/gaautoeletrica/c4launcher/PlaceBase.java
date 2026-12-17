package br.com.gaautoeletrica.c4launcher;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLConnection;
import java.nio.charset.Charset;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.zip.GZIPInputStream;

/**
 * Base de lugares do launcher: empresas, comércios e serviços do Brasil, para a busca achar
 * pelo nome ("Santana Pneus") ou pelo tipo ("borracharia", "posto") sem mandar para o Google
 * Maps ou o Waze. Os dados são a base aberta da Overture Maps Foundation (Meta, Microsoft,
 * Foursquare e outros), divididos em regiões por tools/lugares_build.py. O launcher baixa só
 * as regiões perto do carro (e da cidade que se digita), guarda no aparelho e busca aqui
 * mesmo, sem internet. Sem nenhuma região baixada, a busca segue como antes (Google do
 * Android e OpenStreetMap).
 *
 * Sem nada do Android aqui: os testes rodam no PC com os arquivos de verdade (file://).
 */
final class PlaceBase {
    /** A rota /lugares do site leva ao manifesto da versão atual no GitHub. */
    static final String MANIFEST_URL = "https://carlauncher-br.vercel.app/lugares";
    static final String CREDIT = "Empresas: Overture Maps Foundation (Meta, Microsoft, Foursquare e outros)";
    static final String ADDR_CREDIT = "Endereços: IBGE (Cadastro Nacional de Endereços)";

    static final double SEARCH_KM = 45;        // a busca olha as regiões até aqui do carro
    static final int SEARCH_REGIONS = 40;      // e no máximo tantas regiões
    static final double CITY_KM = 25;          // "pizzaria em Franca": até aqui do centro de Franca
    static final double PREFETCH_KM = 50;      // baixa sozinho as regiões até aqui do carro
    static final long PREFETCH_BYTES = 8000000L;   // por vez (no máximo ~8 MB)
    static final long DISK_MAX = 90000000L;    // guardado no aparelho (tira as mais longe)
    static final int MEM_RECORDS = 100000;     // lugares na memória (~10 MB)
    static final int MEM_ANCHORS = 400000;     // casas-âncora dos endereços na memória (~5 MB)
    static final long MANIFEST_AGE = 7L * 24 * 3600 * 1000;
    private static final int TOP = 80;         // melhores guardados por busca
    private static final Charset UTF8 = Charset.forName("UTF-8");

    private static volatile PlaceBase instance;

    /** Pasta do aparelho onde ficam o manifesto e as regiões (chamar uma vez, no início). */
    static synchronized void init(File dir) {
        if (instance == null) instance = new PlaceBase(dir, MANIFEST_URL);
    }

    static PlaceBase get() { return instance; }

    final File dir;
    final String manifestUrl;
    private volatile Manifest manifest;
    private final LinkedHashMap<String, Leaf> mem = new LinkedHashMap<String, Leaf>(16, 0.75f, true);
    private int memRecords;
    private final LinkedHashMap<String, Streets> memStreets = new LinkedHashMap<String, Streets>(16, 0.75f, true);
    // Pino de empresa conferido com o endereço: {x, y} novo, ou PIN_OK (o pino serve).
    private final LinkedHashMap<String, int[]> pins = new LinkedHashMap<String, int[]>(64, 0.75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<String, int[]> e) { return size() > 3000; }
    };
    private static final int[] PIN_OK = new int[0];
    private int memAnchors;
    private long manifestTry; // última vez que tentou baixar o manifesto (sem internet: não insiste)
    private final ExecutorService worker = Executors.newSingleThreadExecutor(new java.util.concurrent.ThreadFactory() {
        @Override public Thread newThread(Runnable r) {
            Thread t = new Thread(r, "lugares");
            t.setDaemon(true); // não segura o app (nem os testes) aberto
            t.setPriority(Thread.NORM_PRIORITY - 1);
            return t;
        }
    });
    private volatile boolean busy;
    private double lastLat = Double.NaN, lastLon = Double.NaN;
    private long lastAt;
    private volatile boolean lastOk = true;

    PlaceBase(File dir, String manifestUrl) {
        this.dir = dir;
        this.manifestUrl = manifestUrl;
    }

    // ============================================================================ manifesto

    static final class Region {
        String name;
        int x0, y0, x1, y1, count, bytes; // posição em 1e-5 grau
        int acount, abytes;               // endereços (âncoras) e tamanho do e/<região>.end; 0 = sem
    }

    static final class City {
        String name, uf, key; // key: nome dobrado sem espaço no começo ("sao jose do rio preto")
        int x, y, count;
    }

    static final class Manifest {
        String version, base, credit; // base: endereço da pasta da versão (termina em /)
        String addrCredit;            // crédito da base de endereços (null = manifesto sem endereços)
        boolean hasAddresses;         // alguma região tem e/<região>.end
        long fetchedAt;
        String[] catLabel;            // [0] = sem categoria
        byte[][][] catWords;          // palavras dobradas de cada categoria (rótulo + extras)
        byte[][] catMain;             // palavra principal (a 1ª extra): "posto" é posto de combustível
        Region[] regions;
        City[] cities;
        Map<String, List<City>> byName;

        int category(String label) {
            for (int k = 1; k < catLabel.length; k++) if (catLabel[k].equals(label)) return k;
            return 0;
        }
    }

    static Manifest parseManifest(String text, String base) throws IOException {
        String[] ln = text.split("\n");
        if (ln.length < 3 || !ln[0].startsWith("LUGARES ")) throw new IOException("manifesto inválido");
        Manifest m = new Manifest();
        m.base = base;
        int i = 1;
        boolean end = false;
        try {
            while (i < ln.length && !end) {
                String[] p = ln[i++].split("\t", -1);
                if (p[0].equals("versao")) {
                    m.version = p[1];
                } else if (p[0].equals("credito")) {
                    m.credit = p[1];
                } else if (p[0].equals("credito_enderecos")) {
                    m.addrCredit = p[1];
                } else if (p[0].equals("categorias")) {
                    int n = Integer.parseInt(p[1]);
                    m.catLabel = new String[n + 1];
                    m.catWords = new byte[n + 1][][];
                    m.catMain = new byte[n + 1][];
                    m.catWords[0] = new byte[0][];
                    for (int k = 1; k <= n; k++) {
                        String[] c = ln[i++].split("\t", -1);
                        m.catLabel[k] = c[0];
                        m.catWords[k] = words(fold(c[0] + " " + (c.length > 1 ? c[1] : "")));
                        byte[][] extra = words(fold(c.length > 1 ? c[1] : ""));
                        m.catMain[k] = extra.length > 0 ? extra[0] : null;
                    }
                } else if (p[0].equals("regioes")) {
                    int n = Integer.parseInt(p[1]);
                    m.regions = new Region[n];
                    for (int k = 0; k < n; k++) {
                        String[] c = ln[i++].split("\t", -1);
                        Region r = new Region();
                        r.name = c[0];
                        r.x0 = Integer.parseInt(c[1]);
                        r.y0 = Integer.parseInt(c[2]);
                        r.x1 = Integer.parseInt(c[3]);
                        r.y1 = Integer.parseInt(c[4]);
                        r.count = Integer.parseInt(c[5]);
                        r.bytes = Integer.parseInt(c[6]);
                        if (c.length >= 9) { // colunas novas: endereços (launcher antigo não lê)
                            r.acount = Integer.parseInt(c[7]);
                            r.abytes = Integer.parseInt(c[8]);
                            m.hasAddresses |= r.abytes > 0;
                        }
                        if (!r.name.matches("[0-9]{1,24}")) throw new IOException("região inválida");
                        m.regions[k] = r;
                    }
                } else if (p[0].equals("cidades")) {
                    int n = Integer.parseInt(p[1]);
                    m.cities = new City[n];
                    m.byName = new HashMap<String, List<City>>();
                    for (int k = 0; k < n; k++) {
                        String[] c = ln[i++].split("\t", -1);
                        City ct = new City();
                        ct.name = c[0];
                        ct.uf = c[1];
                        ct.x = Integer.parseInt(c[2]);
                        ct.y = Integer.parseInt(c[3]);
                        ct.count = Integer.parseInt(c[4]);
                        ct.key = new String(fold(ct.name), UTF8).trim();
                        m.cities[k] = ct;
                        List<City> same = m.byName.get(ct.key);
                        if (same == null) m.byName.put(ct.key, same = new ArrayList<City>(1));
                        same.add(ct);
                    }
                } else if (p[0].equals("fim")) {
                    end = true;
                }
            }
        } catch (RuntimeException e) {
            throw new IOException("manifesto inválido (linha " + i + ")");
        }
        if (!end || m.version == null || m.catLabel == null || m.regions == null || m.cities == null) {
            throw new IOException("manifesto incompleto");
        }
        return m;
    }

    // ============================================================================ região

    /** Uma região aberta: os lugares em colunas, direto nos bytes do arquivo. */
    static final class Leaf {
        Region region;
        int n;
        byte[] raw;          // o arquivo descompactado
        int[] name, street;  // início de cada nome/endereço em raw (n+1; termina antes do \n)
        byte[] folded;       // nomes dobrados, " palavra palavra" por lugar
        int[] fold;          // início em folded (n+1)
        String[] cityName, cityUf; // [0] = sem cidade
        byte[][] cityKey;    // " uberaba"
        int[] city, cat;
        byte[] conf;
        int[] x, y;          // 1e-5 grau

        String name(int i) { return new String(raw, name[i], name[i + 1] - 1 - name[i], UTF8); }

        String street(int i) { return new String(raw, street[i], street[i + 1] - 1 - street[i], UTF8); }

        private Map<Long, Integer> spots; // ponto → quantos lugares estão nele

        /** Quantos lugares da região estão exatamente no mesmo ponto que i (pino "padrão" da cidade). */
        synchronized int sameSpot(int i) {
            if (spots == null) {
                Map<Long, Integer> sp = new HashMap<Long, Integer>(n * 2);
                for (int k = 0; k < n; k++) {
                    Long key = ((long) x[k] << 32) ^ (y[k] & 0xffffffffL);
                    Integer c = sp.get(key);
                    sp.put(key, c == null ? 1 : c + 1);
                }
                spots = sp;
            }
            Integer c = spots.get(((long) x[i] << 32) ^ (y[i] & 0xffffffffL));
            return c == null ? 0 : c;
        }

        private Map<String, int[]> byName; // nome dobrado → lugares com esse nome

        /** Os lugares da região com exatamente o mesmo nome (dobrado) que i, ele incluído. */
        synchronized int[] sameName(int i) {
            if (byName == null) {
                Map<String, int[]> m = new HashMap<String, int[]>(n * 2);
                for (int k = 0; k < n; k++) {
                    String key = new String(folded, fold[k], fold[k + 1] - fold[k], UTF8);
                    int[] old = m.get(key);
                    if (old == null) {
                        m.put(key, new int[]{k});
                    } else {
                        int[] more = Arrays.copyOf(old, old.length + 1);
                        more[old.length] = k;
                        m.put(key, more);
                    }
                }
                byName = m;
            }
            int[] r = byName.get(new String(folded, fold[i], fold[i + 1] - fold[i], UTF8));
            return r == null ? new int[]{i} : r;
        }
    }

    static Leaf parseLeaf(byte[] b, Region r) throws IOException {
        try {
            Leaf L = new Leaf();
            L.region = r;
            L.raw = b;
            int[] pos = {0};
            if (!"LUG1".equals(line(b, pos))) throw new IOException("região com formato desconhecido");
            String[] h = line(b, pos).split("\t");
            int n = Integer.parseInt(h[0]), nc = Integer.parseInt(h[1]);
            int x = Integer.parseInt(h[2]), y = Integer.parseInt(h[3]);
            L.n = n;
            L.cityName = new String[nc + 1];
            L.cityUf = new String[nc + 1];
            L.cityKey = new byte[nc + 1][];
            L.cityKey[0] = new byte[0];
            for (int k = 1; k <= nc; k++) {
                String[] c = line(b, pos).split("\t", -1);
                L.cityName[k] = c[0];
                L.cityUf[k] = c.length > 1 ? c[1] : "";
                L.cityKey[k] = fold(c[0]);
            }
            L.name = new int[n + 1];
            for (int k = 0; k <= n; k++) {
                L.name[k] = pos[0];
                if (k < n) pos[0] = next(b, pos[0]) + 1;
            }
            L.street = new int[n + 1];
            for (int k = 0; k <= n; k++) {
                L.street[k] = pos[0];
                if (k < n) pos[0] = next(b, pos[0]) + 1;
            }
            // Nomes dobrados para a busca (mesma ordem; cada um começa com espaço).
            L.folded = new byte[L.street[0] - L.name[0] + n];
            L.fold = new int[n + 1];
            int o = 0;
            for (int k = 0; k < n; k++) {
                L.fold[k] = o;
                o = fold(b, L.name[k], L.name[k + 1] - 1, L.folded, o);
            }
            L.fold[n] = o;
            int p = pos[0];
            L.city = new int[n];
            L.cat = new int[n];
            L.x = new int[n];
            L.y = new int[n];
            for (int k = 0; k < n; k++) {
                int v = 0, s = 0, c;
                do { c = b[p++] & 0xFF; v |= (c & 0x7F) << s; s += 7; } while (c >= 0x80);
                if (v > nc) throw new IOException("cidade fora da lista");
                L.city[k] = v;
            }
            for (int k = 0; k < n; k++) {
                int v = 0, s = 0, c;
                do { c = b[p++] & 0xFF; v |= (c & 0x7F) << s; s += 7; } while (c >= 0x80);
                L.cat[k] = v;
            }
            L.conf = Arrays.copyOfRange(b, p, p + n);
            p += n;
            for (int pass = 0; pass < 2; pass++) {
                int[] dst = pass == 0 ? L.x : L.y;
                int acc = pass == 0 ? x : y;
                for (int k = 0; k < n; k++) {
                    int v = 0, s = 0, c;
                    do { c = b[p++] & 0xFF; v |= (c & 0x7F) << s; s += 7; } while (c >= 0x80);
                    acc += (v >>> 1) ^ -(v & 1);
                    dst[k] = acc;
                }
            }
            if (p != b.length) throw new IOException("região com tamanho errado");
            return L;
        } catch (RuntimeException e) {
            throw new IOException("região corrompida");
        }
    }

    private static String line(byte[] b, int[] pos) throws IOException {
        int e = next(b, pos[0]);
        String s = new String(b, pos[0], e - pos[0], UTF8);
        pos[0] = e + 1;
        return s;
    }

    private static int next(byte[] b, int from) throws IOException {
        for (int i = from; i < b.length; i++) if (b[i] == '\n') return i;
        throw new IOException("região cortada");
    }

    // ============================================================================ texto

    // Letras de U+00C0 a U+017F sem acento (À → a, ç → c, ñ → n...); espaço = não é letra.
    private static final String LATIN =
            "aaaaaaaceeeeiiiidnooooo ouuuuytsaaaaaaaceeeeiiiidnooooo ouuuuyty"
                    + "aaaaaaccccccccddddeeeeeeeeeegggggggghhhhiiiiiiiiiiiijjkkklllllll"
                    + "lllnnnnnnnnnoooooooorrrrrrssssssssttttttuuuuuuuuuuuuwwyyyzzzzzzs";

    /**
     * Dobra texto UTF-8 para comparar: minúsculas sem acento, só letras e números, cada palavra
     * com um espaço antes (" auto eletrica 2000"). Escreve em out a partir de o; devolve o fim.
     * out precisa de (to - from + 1) bytes livres.
     */
    static int fold(byte[] s, int from, int to, byte[] out, int o) {
        boolean gap = true;
        int i = from;
        while (i < to) {
            int c = s[i] & 0xFF, ch;
            if (c < 0x80) {
                ch = c;
                i++;
            } else if ((c & 0xE0) == 0xC0 && i + 1 < to) {
                int cp = ((c & 0x1F) << 6) | (s[i + 1] & 0x3F);
                ch = cp >= 0xC0 && cp < 0x180 ? LATIN.charAt(cp - 0xC0) : ' ';
                i += 2;
            } else if ((c & 0xF0) == 0xE0) {
                ch = ' ';
                i += 3;
            } else if ((c & 0xF8) == 0xF0) {
                ch = ' ';
                i += 4;
            } else {
                ch = ' ';
                i++;
            }
            if (ch >= 'A' && ch <= 'Z') ch += 32;
            if ((ch >= 'a' && ch <= 'z') || (ch >= '0' && ch <= '9')) {
                if (gap) {
                    out[o++] = ' ';
                    gap = false;
                }
                out[o++] = (byte) ch;
            } else {
                gap = true;
            }
        }
        return o;
    }

    static byte[] fold(String s) {
        byte[] b = s.getBytes(UTF8);
        byte[] out = new byte[b.length + 1];
        return Arrays.copyOf(out, fold(b, 0, b.length, out, 0));
    }

    /** Palavras de um texto dobrado, cada uma com o espaço na frente. */
    static byte[][] words(byte[] f) {
        List<byte[]> out = new ArrayList<byte[]>();
        int i = 0;
        while (i < f.length) {
            int j = i + 1;
            while (j < f.length && f[j] != ' ') j++;
            out.add(Arrays.copyOfRange(f, i, j));
            i = j;
        }
        return out.toArray(new byte[0][]);
    }

    /** Onde needle[from..] aparece em hay[start, end); -1 se não aparece. */
    static int indexOf(byte[] hay, int start, int end, byte[] needle, int from) {
        int len = needle.length - from;
        if (len <= 0) return start;
        byte first = needle[from];
        int last = end - len;
        outer:
        for (int i = start; i <= last; i++) {
            if (hay[i] != first) continue;
            for (int k = 1; k < len; k++) if (hay[i + k] != needle[from + k]) continue outer;
            return i;
        }
        return -1;
    }

    // ============================================================================ busca

    private static final String STOP = " de da do das dos e em no na nos nas a o as os um uma uns umas para pra pro "
            + "com perto proximo proxima proximos proximas mais aqui ai la ate "; // "posto mais perto"

    /** O que se digitou, já dobrado e separado. */
    static final class Query {
        byte[][] tokens;     // palavras que importam (" santana", " pneus")
        byte[] phrase;       // todas juntas (" santana pneus")
        byte[][][] catHit;   // [palavra] → categorias que essa palavra acha (null = nenhuma)
        int[][] catWeight;   // [palavra][categoria]: 2 = a palavra principal do tipo, 1 = outra
        boolean category;    // todas as palavras são de tipo ("posto", "lava jato"): o mais perto primeiro
        City city;           // cidade no fim ("pizzaria franca", "... em Franca - SP")
        boolean explicit;    // com "em", vírgula, traço ou estado: é mesmo a cidade (não parte do nome)
        Query what;          // a busca sem a cidade (para buscar lá)
    }

    /** A sigla do estado, se a última palavra (dobrada) é uma. */
    private static String ufOf(byte[] w) {
        if (w.length != 3) return null;
        String s = new String(w, UTF8).trim().toUpperCase(java.util.Locale.ROOT);
        return " AC AL AP AM BA CE DF ES GO MA MT MS MG PA PB PR PE PI RJ RN RS RO RR SC SP SE TO ".contains(" " + s + " ") ? s : null;
    }

    /**
     * Cidade escrita no fim de all[0..end) (até 5 palavras; com a sigla, só desse estado): a de
     * mesmo nome mais perto do carro (até 150 km) ou, longe, a maior. Sobram pelo menos minLeft
     * palavras antes dela. start[0] = onde a cidade começa. null se não tem cidade no fim.
     */
    static City cityAtEnd(byte[][] all, int end, String uf, Manifest m, double lat, double lon, int minLeft, int[] start) {
        if (m == null || m.byName == null) return null;
        for (int len = Math.min(5, end - minLeft); len >= 1; len--) {
            StringBuilder sb = new StringBuilder();
            for (int k = end - len; k < end; k++) sb.append(new String(all[k], UTF8));
            List<City> same = m.byName.get(sb.toString().trim());
            if (same == null) continue;
            City best = null;
            double bestScore = Double.NEGATIVE_INFINITY;
            for (City c : same) {
                if (uf != null && !uf.equals(c.uf)) continue;
                double km = Geo.distance(lat, lon, c.y / 1e5, c.x / 1e5) / 1000;
                // A de mesmo nome mais perto do carro; longe, a maior.
                double s = (Double.isNaN(km) ? 0 : km < 150 ? 1e9 - km : 0) + c.count;
                if (s > bestScore) {
                    bestScore = s;
                    best = c;
                }
            }
            if (best != null) {
                if (start != null) start[0] = end - len;
                return best;
            }
        }
        return null;
    }

    /** A cidade no fim de um texto ("Centro, Uberaba", "Franca SP"), ou null. */
    static City cityIn(String text, Manifest m, double lat, double lon) {
        byte[][] all = words(fold(text));
        int end = all.length;
        String uf = end >= 2 ? ufOf(all[end - 1]) : null;
        if (uf != null) end--;
        return cityAtEnd(all, end, uf, m, lat, lon, 0, null);
    }

    static Query query(String text, Manifest m, double lat, double lon) {
        byte[][] all = words(fold(text));
        String uf = null;
        int end = all.length;
        if (end >= 2 && (uf = ufOf(all[end - 1])) != null) end--;
        int[] st = {end};
        City city = cityAtEnd(all, end, uf, m, lat, lon, 1, st);
        int cityStart = city != null ? st[0] : end;
        if (city == null && uf != null) end++; // a sigla não era de cidade: volta a ser palavra
        Query q = build(Arrays.copyOfRange(all, 0, end), m);
        if (city != null) {
            q.city = city;
            q.explicit = uf != null || text.indexOf(',') >= 0 || text.matches("(?s).*\\s[-–]\\s.*")
                    || (cityStart > 0 && new String(all[cityStart - 1], UTF8).matches(" (em|no|na|de)"));
            q.what = build(Arrays.copyOfRange(all, 0, cityStart), m);
            if (q.what.tokens.length == 0) {
                q.city = null;
                q.what = null;
            }
        }
        return q;
    }

    private static Query build(byte[][] words, Manifest m) {
        List<byte[]> keep = new ArrayList<byte[]>();
        for (byte[] w : words) {
            String s = new String(w, UTF8);
            if (STOP.contains(s + " ")) continue;
            if (w.length == 2 && !(w[1] >= '0' && w[1] <= '9')) continue; // letra solta
            keep.add(w);
        }
        if (keep.isEmpty()) {
            for (byte[] w : words) if (w.length > 2) keep.add(w);
        }
        Query q = new Query();
        q.tokens = keep.toArray(new byte[0][]);
        ByteArrayOutputStream ph = new ByteArrayOutputStream();
        for (byte[] t : q.tokens) ph.write(t, 0, t.length);
        q.phrase = ph.toByteArray();
        int nc = m == null || m.catLabel == null ? 1 : m.catLabel.length;
        q.catWeight = new int[q.tokens.length][nc];
        q.category = q.tokens.length > 0;
        for (int t = 0; t < q.tokens.length; t++) {
            boolean any = false;
            byte[] tok = q.tokens[t];
            for (int k = 1; k < nc; k++) {
                int w = 0;
                for (byte[] cw : m.catWords[k]) {
                    if (catMatch(tok, cw)) {
                        w = 1;
                        break;
                    }
                }
                if (w > 0 && m.catMain[k] != null && same(tok, m.catMain[k])) w = 2;
                q.catWeight[t][k] = w;
                any |= w > 0;
            }
            q.category &= any;
        }
        return q;
    }

    /** A mesma palavra, ou uma no plural da outra ("posto"/"postos"). */
    private static boolean same(byte[] a, byte[] b) {
        if (a.length == b.length) return Arrays.equals(a, b);
        byte[] s = a.length < b.length ? a : b, l = a.length < b.length ? b : a;
        return l.length == s.length + 1 && l[l.length - 1] == 's' && indexOf(l, 0, s.length, s, 0) == 0;
    }

    /** A palavra digitada acha a palavra do tipo: começo dela ("pizza" → "pizzaria") ou plural. */
    private static boolean catMatch(byte[] tok, byte[] cw) {
        if (tok.length < 4) return tok.length == cw.length && indexOf(cw, 0, cw.length, tok, 0) == 0;
        if (tok.length <= cw.length && indexOf(cw, 0, tok.length, tok, 0) == 0) return true;
        // "farmacias" → "farmacia"
        return tok[tok.length - 1] == 's' && tok.length - 1 == cw.length
                && indexOf(tok, 0, cw.length, cw, 0) == 0;
    }

    /** Um lugar que bate com a busca. */
    static final class Hit {
        Leaf leaf;
        int i;
        double score, meters;
        boolean strong, target;
    }

    private static final Comparator<Hit> WORST_FIRST = new Comparator<Hit>() {
        @Override public int compare(Hit a, Hit b) { return Double.compare(a.score, b.score); }
    };

    /**
     * Procura numa região. lat/lon: de onde se mede a distância (o carro, ou o centro da cidade
     * digitada, com maxKm); fuzzy: aceita uma letra errada nas palavras compridas.
     */
    static void scan(Leaf L, Query q, double lat, double lon, double maxKm, boolean fuzzy, boolean target,
                     PriorityQueue<Hit> top) {
        int T = q.tokens.length;
        if (T == 0) return;
        boolean[][] cityHit = new boolean[T][L.cityKey.length];
        for (int t = 0; t < T; t++) {
            for (int c = 1; c < L.cityKey.length; c++) {
                cityHit[t][c] = indexOf(L.cityKey[c], 0, L.cityKey[c].length, q.tokens[t], 0) >= 0;
            }
        }
        byte[] F = L.folded;
        double cosLat = Math.cos(Math.toRadians(lat));
        for (int i = 0; i < L.n; i++) {
            int fs = L.fold[i], fe = L.fold[i + 1];
            double text = 0;
            int byName = 0, byCat = 0, catW = 0;
            boolean strong = true, ok = true;
            int cat = L.cat[i] < q.catWeight[0].length ? L.cat[i] : 0;
            for (int t = 0; t < T && ok; t++) {
                byte[] tok = q.tokens[t];
                int p = indexOf(F, fs, fe, tok, 0);
                if (p >= 0) {
                    boolean whole = p + tok.length == fe || F[p + tok.length] == ' ';
                    text += whole ? 4 : 3;
                    if (t == 0 && p == fs) text += 1;
                    byName++;
                    // Por tipo, o nome também conta ("caixa" acha a agência da Caixa), mas quem é
                    // de outro tipo ligado à palavra fica com o peso do tipo ("Posto de Saúde").
                    int wc = q.catWeight[t][cat];
                    catW = Math.max(catW, wc > 0 ? wc : 2);
                    continue;
                }
                if (tok.length >= 5 && indexOf(F, fs, fe, tok, 1) >= 0) {
                    text += 1.5;
                    byName++;
                    strong = false;
                    continue;
                }
                int w = q.catWeight[t][cat];
                if (w > 0) {
                    text += 1 + w;
                    byCat++;
                    catW = Math.max(catW, w);
                    continue;
                }
                if (cityHit[t][L.city[i]]) {
                    text += 1;
                    continue;
                }
                if (fuzzy && tok.length >= 6 && fuzzyWord(F, fs, fe, tok)) {
                    text += 2;
                    byName++;
                    strong = false;
                    continue;
                }
                ok = false;
            }
            if (!ok || byName + byCat == 0) continue;
            // Distância rápida (plana) só para os que bateram.
            double dx = (L.x[i] / 1e5 - lon) * cosLat * 111.32, dy = (L.y[i] / 1e5 - lat) * 110.57;
            double km = Math.sqrt(dx * dx + dy * dy);
            if (maxKm > 0 && km > maxKm) continue;
            double conf = (L.conf[i] & 0xFF) / 100.0;
            double score;
            if (q.category) {
                // "posto", "borracharia": o mais perto, preferindo o tipo principal da palavra.
                score = 40 + catW * 8 + conf - 6 * log2(1 + km / 2);
            } else {
                if (T >= 2 && indexOf(F, fs, fe, q.phrase, 0) >= 0) text += 2;
                if (fe - fs == q.phrase.length && indexOf(F, fs, fe, q.phrase, 0) == fs) text += 3;
                score = text * 10 + conf * 1.5 - 6 * log2(1 + km / 2);
            }
            if (top.size() >= TOP && score <= top.peek().score) continue;
            Hit h = new Hit();
            h.leaf = L;
            h.i = i;
            h.score = score;
            h.strong = strong && (byName > 0 || q.category);
            h.target = target;
            top.add(h);
            if (top.size() > TOP) top.poll();
        }
    }

    private static double log2(double v) { return Math.log(v) / Math.log(2); }

    /** Alguma palavra do nome é a digitada com uma letra trocada, a mais ou a menos. */
    static boolean fuzzyWord(byte[] F, int fs, int fe, byte[] tok) {
        int i = fs;
        while (i < fe) {
            int j = i + 1;
            while (j < fe && F[j] != ' ') j++;
            if (oneEdit(F, i + 1, j, tok, 1, tok.length)) return true;
            i = j;
        }
        return false;
    }

    private static boolean oneEdit(byte[] a, int as, int ae, byte[] b, int bs, int be) {
        int la = ae - as, lb = be - bs;
        if (Math.abs(la - lb) > 1) return false;
        int i = as, j = bs, diff = 0;
        while (i < ae && j < be) {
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
        return diff + (ae - i) + (be - j) <= 1;
    }

    /** O que a busca achou na base. */
    static final class Result {
        final List<Places.Place> places = new ArrayList<Places.Place>();
        int strong;        // quantos batem todas as palavras pelo nome (ou pelo tipo)
        boolean ready;     // tinha região baixada para buscar
        String city;       // "Franca - SP" quando buscou na cidade digitada
    }

    /**
     * Busca na base (baixa antes as regiões de perto que faltam, com limite de tempo).
     * Chamar fora da tela (faz rede e disco).
     */
    Result search(String text, double lat, double lon) {
        Result res = new Result();
        if (text == null || Double.isNaN(lat)) return res;
        long deadline = System.currentTimeMillis() + 9000;
        Manifest m = manifest(false);
        if (m == null) return res;
        Query q = query(text, m, lat, lon);
        if (q.tokens.length == 0) return res;
        List<Region> near = near(m, lat, lon, SEARCH_KM, SEARCH_REGIONS);
        ensure(m, near, 8, 2500000L, deadline - 3000);
        prefetch(lat, lon);
        PriorityQueue<Hit> top = new PriorityQueue<Hit>(TOP + 1, WORST_FIRST);
        res.ready |= scanAll(m, near, q, lat, lon, 0, false, false, top, deadline);
        // "Posto Ipiranga": já achou perto com todas as palavras; Ipiranga (PR) não era a cidade.
        boolean cityFar = q.city != null && (q.explicit || countStrong(top) < 3)
                && Geo.distance(lat, lon, q.city.y / 1e5, q.city.x / 1e5) > CITY_KM * 1000;
        List<Region> there = null;
        if (cityFar) {
            there = near(m, q.city.y / 1e5, q.city.x / 1e5, 12, 10);
            ensure(m, there, there.size(), 4000000L, deadline);
            res.ready |= scanAll(m, there, q.what, q.city.y / 1e5, q.city.x / 1e5, CITY_KM, false, true, top, deadline);
            res.city = q.city.name + " - " + q.city.uf;
        }
        if (countStrong(top) < 3 && System.currentTimeMillis() < deadline) {
            // Nada certinho: tenta com uma letra errada ("Santanna Pneus").
            scanAll(m, near, q, lat, lon, 0, true, false, top, deadline + 2000);
            if (there != null) {
                scanAll(m, there, q.what, q.city.y / 1e5, q.city.x / 1e5, CITY_KM, true, true, top, deadline + 2000);
            }
        }
        res.strong = toPlaces(m, top, lat, lon, res.places, 15);
        return res;
    }

    /** Um trecho de rua que bate com o endereço digitado. */
    private static final class Cand {
        Streets S;
        int g, alt;
        int[] pos;      // x, y (1e-5 grau), como (0 casa da base, 1 conta, 2 fora da numeração)
        double score;
        boolean strong, target;
        boolean similar; // a base não tem uma das palavras digitadas (sobrenome a mais)
    }

    /**
     * Endereço com rua (e número) na base do IBGE: "Rua Artur Machado, 500" vai na casa, não
     * no meio da rua. Perto do carro ou na cidade digitada ("..., 500, Franca"). Os fortes
     * batem a rua e o número existe naquele trecho. Chamar fora da tela (faz rede e disco).
     */
    Result searchAddress(String text, double lat, double lon) {
        Result res = new Result();
        if (text == null || Double.isNaN(lat)) return res;
        long deadline = System.currentTimeMillis() + 8000;
        Manifest m = manifest(false);
        if (m == null || !m.hasAddresses) return res;
        Streets.Query q = Streets.query(text);
        if (q == null) return res;
        City city = q.rest.isEmpty() ? null : cityIn(q.rest, m, lat, lon);
        res = searchStreets(m, q, city, lat, lon, deadline);
        if (res.strong == 0 && city == null && q.raw.length >= 3) {
            // "Rua Artur Machado Uberaba": a cidade grudada no nome da rua. Só se não achou a rua
            // inteira (muita rua termina com nome de cidade: Machado, Oliveira, Santos Dumont).
            int[] st = new int[1];
            City c = cityAtEnd(q.raw, q.raw.length, null, m, lat, lon, 2, st);
            byte[][] w = c == null ? new byte[0][] : Streets.nameWords(Arrays.copyOfRange(q.raw, 0, st[0]), q.type != null ? 1 : 0);
            if (w.length > 0) {
                q.words = w;
                Result again = searchStreets(m, q, c, lat, lon, deadline + 2000);
                if (again.strong > 0) return again;
            }
        }
        return res;
    }

    private Result searchStreets(Manifest m, Streets.Query q, City city, double lat, double lon, long deadline) {
        Result res = new Result();
        boolean far = city != null && Geo.distance(lat, lon, city.y / 1e5, city.x / 1e5) > CITY_KM * 1000;
        List<Region> here = near(m, lat, lon, SEARCH_KM, SEARCH_REGIONS);
        List<Region> there = null;
        if (far) {
            there = near(m, city.y / 1e5, city.x / 1e5, 15, 12);
            here.removeAll(there);
            ensureStreets(m, there, there.size(), 4000000L, deadline - 3000);
            res.city = city.name + " - " + city.uf;
        }
        ensureStreets(m, here, 8, 3000000L, deadline - 2000);
        prefetch(lat, lon);
        List<Cand> cands = new ArrayList<Cand>();
        if (there != null) res.ready |= scanStreets(m, there, q, city, true, lat, lon, cands, deadline);
        res.ready |= scanStreets(m, here, q, city, false, lat, lon, cands, deadline);
        Collections.sort(cands, new Comparator<Cand>() {
            @Override public int compare(Cand a, Cand b) {
                if (a.strong != b.strong) return a.strong ? -1 : 1;
                return Double.compare(b.score, a.score);
            }
        });
        for (Cand c : cands) {
            if (res.places.size() >= 6) break;
            Streets S = c.S;
            String name = S.names[S.gStreet[c.g]][c.alt];
            double plat = c.pos[1] / 1e5, plon = c.pos[0] / 1e5;
            boolean dup = false;
            for (Places.Place o : res.places) {
                double d = Geo.distance(o.lat, o.lon, plat, plon);
                if (o.name.startsWith(name) && (d < 150 || (c.pos[2] == 2 && d < 5000))) {
                    dup = true;
                    break;
                }
            }
            if (dup) continue;
            double meters = Geo.distance(lat, lon, plat, plon);
            String cityName = S.cityName[S.gCity[c.g]], uf = S.cityUf[S.gCity[c.g]];
            String where = cityName == null ? null
                    : (c.target || meters > 60000) && uf != null && !uf.isEmpty() ? cityName + " - " + uf : cityName;
            StringBuilder d = new StringBuilder(where == null ? "" : where);
            if (q.number >= 0 && c.pos[2] == 2) d.append(d.length() > 0 ? " · " : "").append("número aproximado");
            Places.Place p = new Places.Place(Streets.title(name, q.number), d.toString(), plat, plon);
            p.distance = meters;
            p.base = true;
            p.addr = true;
            p.strong = c.strong;
            p.target = c.target;
            p.similar = c.similar;
            res.places.add(p);
            if (c.strong) res.strong++;
        }
        return res;
    }

    private boolean scanStreets(Manifest m, List<Region> regions, Streets.Query q, City city, boolean target,
                                double lat, double lon, List<Cand> out, long deadline) {
        boolean any = false;
        double olat = target ? city.y / 1e5 : lat, olon = target ? city.x / 1e5 : lon;
        for (Region r : regions) {
            if (System.currentTimeMillis() > deadline) break;
            if (r.abytes <= 0) continue;
            Streets S = streets(m, r);
            if (S == null) continue;
            any = true;
            // Cada rua uma vez (vários trechos usam o mesmo nome).
            double[] ms = null;
            int[] alt = null;
            boolean[] sim = null, one = new boolean[1];
            for (int k = 0; k < S.names.length; k++) {
                double best = 0;
                int ba = 0;
                boolean bs = false;
                for (int a = 0; a < S.words[k].length; a++) {
                    one[0] = false;
                    double sc = Streets.match(q, S.words[k][a], S.types[k][a], one) - (a > 0 ? 0.5 : 0);
                    if (sc > best) {
                        best = sc;
                        ba = a;
                        bs = one[0];
                    }
                }
                if (best <= 0) continue;
                if (ms == null) {
                    ms = new double[S.names.length];
                    alt = new int[S.names.length];
                    sim = new boolean[S.names.length];
                }
                ms[k] = best;
                alt[k] = ba;
                sim[k] = bs;
            }
            if (ms == null) continue;
            for (int g = 0; g < S.groups(); g++) {
                double sc = ms[S.gStreet[g]];
                if (sc <= 0) continue;
                boolean inCity = city != null && city.key.equals(S.cityKey[S.gCity[g]]);
                if (target && !inCity) continue;
                int[] pos = S.position(g, q.number, olat, olon);
                double from = Geo.distance(olat, olon, pos[1] / 1e5, pos[0] / 1e5) / 1000;
                Cand c = new Cand();
                c.S = S;
                c.g = g;
                c.alt = alt[S.gStreet[g]];
                c.similar = sim[S.gStreet[g]];
                c.pos = pos;
                c.target = target;
                c.score = sc + (q.number < 0 ? 0 : pos[2] == 2 ? -3 : 3) + (inCity ? 4 : 0) - 1.5 * log2(1 + from);
                c.strong = sc >= 7.5 && (q.number < 0 || pos[2] != 2) && (city == null || inCity);
                out.add(c);
            }
        }
        return any;
    }

    /** Os lugares de um tipo mais perto do carro (ex.: postos). Lista vazia se não tem a base. */
    List<Places.Place> nearestOf(String label, double lat, double lon, double maxKm, int max) {
        List<Places.Place> out = new ArrayList<Places.Place>();
        Manifest m = manifest(false);
        if (m == null || Double.isNaN(lat)) return out;
        int k = m.category(label);
        if (k == 0) return out;
        long deadline = System.currentTimeMillis() + 8000;
        List<Region> near = near(m, lat, lon, maxKm, SEARCH_REGIONS);
        ensure(m, near, 3, 3000000L, deadline - 2000);
        prefetch(lat, lon);
        PriorityQueue<Hit> top = new PriorityQueue<Hit>(TOP + 1, WORST_FIRST);
        double cosLat = Math.cos(Math.toRadians(lat));
        for (Region r : near) {
            if (System.currentTimeMillis() > deadline) break;
            Leaf L = leaf(m, r);
            if (L == null) continue;
            for (int i = 0; i < L.n; i++) {
                if (L.cat[i] != k) continue;
                double dx = (L.x[i] / 1e5 - lon) * cosLat * 111.32, dy = (L.y[i] / 1e5 - lat) * 110.57;
                double km = Math.sqrt(dx * dx + dy * dy);
                if (km > maxKm) continue;
                Hit h = new Hit();
                h.leaf = L;
                h.i = i;
                h.score = -km;
                h.strong = true;
                top.add(h);
                if (top.size() > TOP) top.poll();
            }
        }
        toPlaces(m, top, lat, lon, out, max);
        Places.sortByDistance(out, lat, lon);
        return out;
    }

    private boolean scanAll(Manifest m, List<Region> regions, Query q, double lat, double lon, double maxKm,
                            boolean fuzzy, boolean target, PriorityQueue<Hit> top, long deadline) {
        boolean any = false;
        for (Region r : regions) {
            if (System.currentTimeMillis() > deadline) break;
            // Por tipo, a nota cai com a distância: uma região longe não tem como entrar mais.
            if (q.category && top.size() >= TOP && 57 - 6 * log2(1 + regionKm(r, lat, lon) / 2) <= top.peek().score) break;
            Leaf L = leaf(m, r);
            if (L == null) continue;
            any = true;
            scan(L, q, lat, lon, maxKm, fuzzy, target, top);
        }
        return any;
    }

    private static int countStrong(PriorityQueue<Hit> top) {
        int n = 0;
        for (Hit h : top) if (h.strong) n++;
        return n;
    }

    /**
     * Os melhores viram Place (sem repetir o mesmo nome a menos de 150 m), com o pino conferido
     * com o endereço (pinFor). Devolve quantos são fortes.
     */
    int toPlaces(Manifest m, PriorityQueue<Hit> top, double lat, double lon, List<Places.Place> out, int max) {
        long deadline = System.currentTimeMillis() + 4000;
        List<Hit> list = new ArrayList<Hit>(top);
        Collections.sort(list, new Comparator<Hit>() {
            @Override public int compare(Hit a, Hit b) {
                if (a.strong != b.strong) return a.strong ? -1 : 1;
                return Double.compare(b.score, a.score);
            }
        });
        int strong = 0;
        for (Hit h : list) {
            if (out.size() >= max) break;
            Leaf L = h.leaf;
            int i = h.i;
            double plat = L.y[i] / 1e5, plon = L.x[i] / 1e5;
            String name = L.name(i);
            int[] fix = System.currentTimeMillis() < deadline ? pinFor(m, L, i, deadline) : null;
            if (fix != null) {
                plat = fix[1] / 1e5;
                plon = fix[0] / 1e5;
            }
            boolean dup = false;
            for (Places.Place o : out) {
                if (o.name.equalsIgnoreCase(name) && Geo.distance(o.lat, o.lon, plat, plon) < 150) {
                    dup = true;
                    break;
                }
            }
            if (dup) continue;
            double meters = Geo.distance(lat, lon, plat, plon);
            String label = L.cat[i] > 0 && L.cat[i] < m.catLabel.length ? m.catLabel[L.cat[i]] : null;
            String cityName = L.cityName[L.city[i]];
            String uf = L.cityUf[L.city[i]];
            String where = cityName == null ? null
                    : (h.target || meters > 60000) && uf != null && !uf.isEmpty() ? cityName + " - " + uf : cityName;
            StringBuilder d = new StringBuilder();
            for (String s : new String[]{label, L.street(i), where}) {
                if (s == null || s.isEmpty()) continue;
                if (d.length() > 0) d.append(" · ");
                d.append(s);
            }
            Places.Place p = new Places.Place(name, d.toString(), plat, plon);
            p.distance = meters;
            p.base = true;
            p.strong = h.strong;
            p.target = h.target;
            p.moved = fix != null;
            out.add(p);
            if (h.strong) strong++;
        }
        return strong;
    }

    static final double PIN_M = 800;  // pino a mais que isso da rua do próprio endereço: vale a rua (a base do
                                      // IBGE não tem casa em todo trecho: mais perto que isso, o pino pode estar certo)
    static final double PIN_KM = 10;  // a rua do endereço é procurada até aqui do pino (cidade errada no cadastro: não muda)
    static final double SHORT_M = 1500; // sem número: só rua curta (dá para saber o ponto) ou pino "padrão" da cidade
    private static final String ROADS = " rodovia estrada anel contorno marginal ";
    private static final java.util.regex.Pattern ROAD =
            java.util.regex.Pattern.compile("(?i)\\bkm\\.?\\s*\\d|\\b(br|mg|sp|go|rj|pr|ba|rs|sc|es|ms|mt|df|to|ro|pa)\\s*-?\\s*\\d{3}\\b");

    /** Uma rua (nome e cidade) da base do IBGE que bate com o endereço da empresa. */
    private static final class Way {
        double score, meters = Double.MAX_VALUE; // nota; metros do pino até a rua
        int[] pos;                                // onde fica o endereço: x, y, como
        double posMeters = Double.MAX_VALUE;
        final List<int[]> spans = new ArrayList<int[]>(); // trechos: menor número, maior, x, y
        int x0 = Integer.MAX_VALUE, y0 = Integer.MAX_VALUE, x1 = Integer.MIN_VALUE, y1 = Integer.MIN_VALUE;

        /** Tamanho da rua (m): diagonal da caixa das casas. */
        double extent() {
            return Geo.distance(y0 / 1e5, x0 / 1e5, y1 / 1e5, x1 / 1e5);
        }
    }

    /**
     * Empresa com o pino longe da rua do próprio endereço (página do Facebook com o pino no
     * lugar errado, por exemplo): a rua (e o número) na base do IBGE, na mesma cidade, vale
     * mais. Devolve {x, y} (1e-5 grau) para usar no lugar do pino, ou null quando o pino serve
     * ou não dá para ter certeza (rua fora da base, mais de uma rua com esse nome na cidade).
     */
    int[] pinFor(Manifest m, Leaf L, int i, long deadline) {
        if (!m.hasAddresses || L.city[i] == 0) return null;
        String addr = L.street(i);
        if (addr == null || addr.trim().length() < 5) return null;
        // Cadastro muito confiável (Rodoviária, igreja, faculdade: muita gente marca presença
        // lá) tem o pino certo, mesmo com o endereço antigo; só não vale o pino "padrão".
        if ((L.conf[i] & 0xFF) >= 95 && L.sameSpot(i) < 5) return null;
        String key = m.version + "/" + L.region.name + "/" + i;
        synchronized (pins) {
            int[] c = pins.get(key);
            if (c != null) return c == PIN_OK ? null : c;
        }
        Streets.Query q = Streets.query(Streets.streetFirst(addr));
        // "Rua 1", "Rua A": tem em todo bairro. Uma palavra sem Rua/Avenida ("Ipiranga",
        // "Peirópolis"): pode ser bairro ou marca, não a rua. Rodovia, estrada, "km 22":
        // o número não é de casa e a estrada é comprida demais para saber o ponto.
        if (q == null || (q.type == null && q.words.length < 2)
                || (q.words.length == 1 && (q.words[0].length <= 3 || Character.isDigit(q.words[0][1])))
                || (q.type != null && ROADS.contains(new String(q.type, UTF8) + " ")) || ROAD.matcher(addr).find()) {
            remember(key, PIN_OK);
            return null;
        }
        String city = new String(L.cityKey[L.city[i]], UTF8).trim();
        double plat = L.y[i] / 1e5, plon = L.x[i] / 1e5;
        List<Region> rs = near(m, plat, plon, PIN_KM, 6);
        ensureStreets(m, rs, rs.size(), 3000000L, deadline);
        Map<String, Way> ways = new HashMap<String, Way>();
        boolean near = false; // o pino já está numa rua com esse nome (de qualquer tipo, ou com nome a mais)
        for (Region r : rs) {
            if (r.abytes <= 0) continue;
            Streets S = streets(m, r);
            if (S == null) return null; // falta baixar: confere da próxima vez
            for (int k : S.streetsWith(q.words)) {
                double sc = 0;
                boolean named = false;
                for (int a = 0; a < S.words[k].length; a++) {
                    byte[] t = S.types[k][a];
                    double s = Streets.match(q, S.words[k][a], t);
                    // "Rua Lamartine Mendes" com o pino na "Avenida Edílson Lamartine Mendes", "Rua
                    // Olga" na "Rua Olga Cristina ...": pode ser ela, o pino fica
                    named |= s >= 7.5 || hasAll(S.words[k][a], q.words);
                    // "Praça Santa Vitória" não é a "Rua Santa Vitória": tipo escrito tem que bater
                    if (q.type != null && t != null && !Arrays.equals(q.type, t)) continue;
                    sc = Math.max(sc, s);
                }
                if (!named) continue;
                for (int g : S.groupsOf(k)) {
                    if (!city.equals(S.cityKey[S.gCity[g]])) continue;
                    double dm = S.distanceTo(g, plat, plon);
                    near |= dm <= PIN_M;
                    if (sc < 7.5) continue;
                    String name = S.names[k][0];
                    Way w = ways.get(name);
                    if (w == null) ways.put(name, w = new Way());
                    w.score = Math.max(w.score, sc);
                    w.meters = Math.min(w.meters, dm);
                    int[] pos = S.position(g, q.number, plat, plon);
                    double pm = Geo.distance(plat, plon, pos[1] / 1e5, pos[0] / 1e5);
                    if (w.pos == null || pos[2] < w.pos[2] || (pos[2] == w.pos[2] && pm < w.posMeters)) {
                        w.pos = pos;
                        w.posMeters = pm;
                    }
                    int a0 = S.gStart[g], b0 = S.gStart[g + 1] - 1;
                    w.spans.add(new int[]{S.num[a0], S.num[b0], (S.x[a0] + S.x[b0]) / 2, (S.y[a0] + S.y[b0]) / 2});
                    for (int c = a0; c <= b0; c++) {
                        w.x0 = Math.min(w.x0, S.x[c]);
                        w.x1 = Math.max(w.x1, S.x[c]);
                        w.y0 = Math.min(w.y0, S.y[c]);
                        w.y1 = Math.max(w.y1, S.y[c]);
                    }
                }
            }
        }
        int[] fix = null;
        Way best = null;
        boolean tie = false;
        for (Way w : ways.values()) if (best == null || w.score > best.score) best = w;
        for (Way w : ways.values()) if (w != best && best != null && w.score >= best.score - 0.5) tie = true;
        // Com número: o número tem que existir na rua. Sem número: rua curta, ou o pino é o
        // "padrão" (vários lugares no mesmo ponto); rua comprida sem número não diz onde fica.
        boolean sure = best != null && (q.number >= 0 ? best.pos[2] != 2
                : best.extent() <= SHORT_M || L.sameSpot(i) >= 5);
        if (sure && !near && !tie && best.meters <= PIN_KM * 1000 && !twins(best) && !elsewhere(L, i, best.pos)) {
            fix = new int[]{best.pos[0], best.pos[1]};
        }
        remember(key, fix == null ? PIN_OK : fix);
        return fix;
    }

    /**
     * Outro cadastro com o mesmo nome já está no endereço: este, com o pino longe, pode ser
     * outra loja ou o lugar certo (a Rodoviária no terminal, o endereço antigo no cadastro).
     * Fica onde está, a não ser que o pino seja o "padrão" da cidade.
     */
    private static boolean elsewhere(Leaf L, int i, int[] pos) {
        if (L.sameSpot(i) >= 5) return false;
        for (int j : L.sameName(i)) {
            if (j != i && Geo.distance(L.y[j] / 1e5, L.x[j] / 1e5, pos[1] / 1e5, pos[0] / 1e5) <= PIN_M) return true;
        }
        return false;
    }

    /** Todas as palavras digitadas estão no nome (que pode ter mais). */
    private static boolean hasAll(byte[][] name, byte[][] typed) {
        for (byte[] w : typed) {
            boolean in = false;
            for (byte[] n : name) in |= Arrays.equals(n, w);
            if (!in) return false;
        }
        return true;
    }

    /** A mesma rua duas vezes na cidade: trechos com a mesma numeração longe um do outro. */
    private static boolean twins(Way w) {
        for (int a = 0; a < w.spans.size(); a++) {
            for (int b = a + 1; b < w.spans.size(); b++) {
                int[] p = w.spans.get(a), o = w.spans.get(b);
                int lo = Math.max(p[0], o[0]), hi = Math.min(p[1], o[1]);
                int small = Math.min(p[1] - p[0], o[1] - o[0]);
                boolean same = small <= 0 ? lo <= hi : hi - lo > small / 2;
                if (same && Geo.distance(p[3] / 1e5, p[2] / 1e5, o[3] / 1e5, o[2] / 1e5) > 600) return true;
            }
        }
        return false;
    }

    private void remember(String key, int[] v) {
        synchronized (pins) {
            pins.put(key, v);
        }
    }

    // ============================================================================ regiões perto

    /** Distância (km) do ponto até a borda da região (0 = dentro). */
    static double regionKm(Region r, double lat, double lon) {
        double x = lon * 1e5, y = lat * 1e5;
        double dx = x < r.x0 ? r.x0 - x : x > r.x1 ? x - r.x1 : 0;
        double dy = y < r.y0 ? r.y0 - y : y > r.y1 ? y - r.y1 : 0;
        return Math.sqrt(Math.pow(dx * 0.0011132 * Math.cos(Math.toRadians(lat)), 2) + Math.pow(dy * 0.0011057, 2));
    }

    /** Regiões até km do ponto, da mais perto para a mais longe. */
    static List<Region> near(Manifest m, final double lat, final double lon, double km, int max) {
        final Map<Region, Double> dist = new HashMap<Region, Double>();
        List<Region> out = new ArrayList<Region>();
        for (Region r : m.regions) {
            double d = regionKm(r, lat, lon);
            if (d <= km) {
                dist.put(r, d);
                out.add(r);
            }
        }
        Collections.sort(out, new Comparator<Region>() {
            @Override public int compare(Region a, Region b) {
                int c = Double.compare(dist.get(a), dist.get(b));
                return c != 0 ? c : Integer.compare(a.count, b.count);
            }
        });
        while (out.size() > max) out.remove(out.size() - 1);
        return out;
    }

    // ============================================================================ aparelho e rede

    private final Object fetchLock = new Object();

    /**
     * Manifesto guardado; baixa se não tem e, com refresh, também se passou de uma semana
     * (falhando, fica o guardado).
     */
    Manifest manifest(boolean refresh) {
        synchronized (fetchLock) {
            return manifestLocked(refresh);
        }
    }

    private Manifest manifestLocked(boolean refresh) {
        Manifest m = manifest;
        if (m == null) {
            m = loadManifest();
            if (m != null) manifest = m;
        }
        long now = System.currentTimeMillis();
        boolean noAddr = m != null && !m.hasAddresses && now - manifestTry > 600000L;
        if (m == null || noAddr || (refresh && now - m.fetchedAt > MANIFEST_AGE)) {
            manifestTry = now;
            try {
                Manifest got = fetchManifest();
                if (m != null && !m.version.equals(got.version)) {
                    synchronized (mem) {
                        mem.clear();
                        memRecords = 0;
                    }
                    synchronized (memStreets) {
                        memStreets.clear();
                        memAnchors = 0;
                    }
                }
                manifest = m = got;
            } catch (IOException e) {
                // sem internet: segue com o que tem
            }
        }
        return m;
    }

    private Manifest loadManifest() {
        try {
            File f = new File(dir, "manifesto.txt"), info = new File(dir, "manifesto.info");
            if (!f.isFile() || !info.isFile()) return null;
            String[] p = new String(readFile(info), UTF8).trim().split("\t");
            Manifest m = parseManifest(new String(readFile(f), UTF8), p[0]);
            m.fetchedAt = Long.parseLong(p[1]);
            return m;
        } catch (Exception e) {
            return null;
        }
    }

    private Manifest fetchManifest() throws IOException {
        String[] finalUrl = new String[1];
        byte[] b = fetch(manifestUrl, 6000000, finalUrl);
        String base = finalUrl[0].substring(0, finalUrl[0].lastIndexOf('/') + 1);
        Manifest m = parseManifest(new String(b, UTF8), base);
        m.fetchedAt = System.currentTimeMillis();
        if (!dir.isDirectory() && !dir.mkdirs()) throw new IOException("sem espaço");
        writeFile(new File(dir, "manifesto.txt"), b);
        writeFile(new File(dir, "manifesto.info"), (base + "\t" + m.fetchedAt + "\n").getBytes(UTF8));
        // Versão nova: as regiões da antiga não servem mais.
        File[] old = dir.listFiles();
        if (old != null) {
            for (File f : old) if (f.isDirectory() && !f.getName().equals(m.version)) deleteDir(f);
        }
        return m;
    }

    private File regionFile(Manifest m, Region r) {
        return new File(new File(dir, m.version), r.name + ".lug");
    }

    private boolean onDisk(Manifest m, Region r) {
        File f = regionFile(m, r);
        return f.isFile() && (r.bytes <= 0 || f.length() == r.bytes);
    }

    /** A região aberta (memória ou aparelho); null se ainda não foi baixada. */
    Leaf leaf(Manifest m, Region r) {
        String key = m.version + "/" + r.name;
        synchronized (mem) {
            Leaf L = mem.get(key);
            if (L != null) return L;
        }
        if (!onDisk(m, r)) return null;
        try {
            Leaf L = parseLeaf(gunzip(readFile(regionFile(m, r)), r.bytes), r);
            remember(key, L);
            return L;
        } catch (IOException e) {
            regionFile(m, r).delete(); // estragado: baixa de novo depois
            return null;
        }
    }

    private void remember(String key, Leaf L) {
        synchronized (mem) {
            Leaf old = mem.put(key, L);
            if (old != null) memRecords -= old.n;
            memRecords += L.n;
            Iterator<Map.Entry<String, Leaf>> it = mem.entrySet().iterator();
            while (memRecords > MEM_RECORDS && mem.size() > 1 && it.hasNext()) {
                Map.Entry<String, Leaf> e = it.next();
                if (e.getValue() == L) continue;
                memRecords -= e.getValue().n;
                it.remove();
            }
        }
    }

    private File streetsFile(Manifest m, Region r) {
        return new File(new File(dir, m.version), r.name + ".end");
    }

    private boolean onDiskStreets(Manifest m, Region r) {
        File f = streetsFile(m, r);
        return f.isFile() && f.length() == r.abytes;
    }

    /** Os endereços da região (memória ou aparelho); null se não tem ou ainda não foram baixados. */
    Streets streets(Manifest m, Region r) {
        if (r.abytes <= 0) return null;
        String key = m.version + "/" + r.name;
        synchronized (memStreets) {
            Streets S = memStreets.get(key);
            if (S != null) return S;
        }
        if (!onDiskStreets(m, r)) return null;
        try {
            Streets S = Streets.parse(gunzip(readFile(streetsFile(m, r)), r.abytes), r);
            rememberStreets(key, S);
            return S;
        } catch (IOException e) {
            streetsFile(m, r).delete(); // estragado: baixa de novo depois
            return null;
        }
    }

    private void rememberStreets(String key, Streets S) {
        synchronized (memStreets) {
            Streets old = memStreets.put(key, S);
            if (old != null) memAnchors -= old.anchors;
            memAnchors += S.anchors;
            Iterator<Map.Entry<String, Streets>> it = memStreets.entrySet().iterator();
            while (memAnchors > MEM_ANCHORS && memStreets.size() > 1 && it.hasNext()) {
                Map.Entry<String, Streets> e = it.next();
                if (e.getValue() == S) continue;
                memAnchors -= e.getValue().anchors;
                it.remove();
            }
        }
    }

    private void ensureStreets(Manifest m, List<Region> regions, int count, long maxBytes, long deadline) {
        long got = 0;
        for (int k = 0; k < regions.size() && k < count; k++) {
            Region r = regions.get(k);
            if (r.abytes <= 0 || onDiskStreets(m, r)) continue;
            if (got + r.abytes > maxBytes || System.currentTimeMillis() > deadline) break;
            try {
                downloadStreets(m, r, true);
                got += r.abytes;
            } catch (IOException e) {
                break; // sem internet: busca no que já tem
            }
        }
    }

    private void downloadStreets(Manifest m, Region r, boolean keep) throws IOException {
        byte[] gz = fetch(m.base + "e/" + r.name + ".end", r.abytes + 1, null);
        if (gz.length != r.abytes) throw new IOException("endereços incompletos");
        Streets S = Streets.parse(gunzip(gz, r.abytes), r); // confere antes de guardar
        File f = streetsFile(m, r);
        File parent = f.getParentFile();
        if (!parent.isDirectory() && !parent.mkdirs()) throw new IOException("sem espaço");
        writeFile(f, gz);
        if (keep) rememberStreets(m.version + "/" + r.name, S);
    }

    /**
     * Garante as primeiras `count` regiões da lista no aparelho (baixa as que faltam), sem
     * passar de maxBytes nem do horário limite.
     */
    private void ensure(Manifest m, List<Region> regions, int count, long maxBytes, long deadline) {
        long got = 0;
        for (int k = 0; k < regions.size() && k < count; k++) {
            Region r = regions.get(k);
            if (onDisk(m, r)) continue;
            if (got + r.bytes > maxBytes || System.currentTimeMillis() > deadline) break;
            try {
                download(m, r, true);
                got += r.bytes;
            } catch (IOException e) {
                break; // sem internet: busca no que já tem
            }
        }
    }

    private void download(Manifest m, Region r, boolean keep) throws IOException {
        byte[] gz = fetch(m.base + "r/" + r.name + ".lug", r.bytes > 0 ? r.bytes + 1 : 8000000, null);
        if (r.bytes > 0 && gz.length != r.bytes) throw new IOException("região incompleta");
        Leaf L = parseLeaf(gunzip(gz, r.bytes), r); // confere antes de guardar
        File f = regionFile(m, r);
        File parent = f.getParentFile();
        if (!parent.isDirectory() && !parent.mkdirs()) throw new IOException("sem espaço");
        writeFile(f, gz);
        if (keep) remember(m.version + "/" + r.name, L);
    }

    /**
     * Baixa sozinho as regiões em volta do carro (chamar a cada posição; só trabalha quando o
     * carro andou ~15 km, de 6 em 6 horas, ou 10 minutos depois de uma falha).
     */
    void prefetch(final double lat, final double lon) {
        if (busy || Double.isNaN(lat)) return;
        long now = System.currentTimeMillis();
        synchronized (this) {
            if (!Double.isNaN(lastLat) && Geo.distance(lat, lon, lastLat, lastLon) < 15000
                    && now - lastAt < (lastOk ? 6 * 3600000L : 600000L)) return;
            lastLat = lat;
            lastLon = lon;
            lastAt = now;
            busy = true;
        }
        worker.execute(new Runnable() {
            @Override public void run() {
                try {
                    lastOk = prefetchNow(lat, lon);
                } catch (RuntimeException e) {
                    lastOk = false;
                } finally {
                    busy = false;
                }
            }
        });
    }

    boolean prefetchNow(double lat, double lon) {
        Manifest m = manifest(true);
        if (m == null) return false;
        long got = 0;
        for (Region r : near(m, lat, lon, PREFETCH_KM, 400)) {
            try {
                if (!onDisk(m, r)) {
                    if (got + r.bytes > PREFETCH_BYTES) break;
                    download(m, r, false);
                    got += r.bytes;
                }
                if (r.abytes > 0 && !onDiskStreets(m, r)) {
                    if (got + r.abytes > PREFETCH_BYTES) break;
                    downloadStreets(m, r, false);
                    got += r.abytes;
                }
            } catch (IOException e) {
                return false;
            }
        }
        trim(m, lat, lon);
        return true;
    }

    /** Passou do limite no aparelho: apaga as regiões mais longe do carro. */
    private void trim(Manifest m, double lat, double lon) {
        File[] files = new File(dir, m.version).listFiles();
        if (files == null) return;
        long total = 0;
        for (File f : files) total += f.length();
        if (total <= DISK_MAX) return;
        Map<String, Region> byName = new HashMap<String, Region>();
        for (Region r : m.regions) {
            byName.put(r.name + ".lug", r);
            byName.put(r.name + ".end", r);
        }
        final Map<File, Double> far = new HashMap<File, Double>();
        for (File f : files) {
            Region r = byName.get(f.getName());
            far.put(f, r == null ? Double.MAX_VALUE : regionKm(r, lat, lon));
        }
        List<File> order = new ArrayList<File>(Arrays.asList(files));
        Collections.sort(order, new Comparator<File>() {
            @Override public int compare(File a, File b) { return Double.compare(far.get(b), far.get(a)); }
        });
        for (File f : order) {
            if (total <= DISK_MAX * 8 / 10) break;
            total -= f.length();
            f.delete();
        }
    }

    /** Baixa (segue até 5 redirecionamentos; file:// nos testes). finalUrl[0] = endereço final. */
    static byte[] fetch(String url, int maxBytes, String[] finalUrl) throws IOException {
        String u = url;
        for (int hop = 0; hop < 6; hop++) {
            URLConnection c = new URL(u).openConnection();
            c.setConnectTimeout(10000);
            c.setReadTimeout(20000);
            if (c instanceof HttpURLConnection) {
                HttpURLConnection h = (HttpURLConnection) c;
                h.setInstanceFollowRedirects(false);
                h.setRequestProperty("User-Agent", "CarLauncher/2.9 (central multimidia)");
                int code = h.getResponseCode();
                String loc = h.getHeaderField("Location");
                if (code >= 300 && code < 400 && loc != null) {
                    h.disconnect();
                    u = new URL(new URL(u), loc).toString();
                    continue;
                }
                if (code != 200) {
                    h.disconnect();
                    throw new IOException("HTTP " + code);
                }
            }
            InputStream in = c.getInputStream();
            try {
                byte[] b = readAll(in, maxBytes);
                if (finalUrl != null) finalUrl[0] = u;
                return b;
            } finally {
                in.close();
            }
        }
        throw new IOException("redirecionamentos demais");
    }

    private static byte[] readAll(InputStream in, int max) throws IOException {
        ByteArrayOutputStream bo = new ByteArrayOutputStream(65536);
        byte[] buf = new byte[16384];
        int r;
        while ((r = in.read(buf)) > 0) {
            bo.write(buf, 0, r);
            if (bo.size() > max) throw new IOException("arquivo grande demais");
        }
        return bo.toByteArray();
    }

    static byte[] gunzip(byte[] gz, int hint) throws IOException {
        GZIPInputStream in = new GZIPInputStream(new ByteArrayInputStream(gz), 16384);
        try {
            ByteArrayOutputStream bo = new ByteArrayOutputStream(Math.max(65536, hint * 3));
            byte[] buf = new byte[16384];
            int r;
            while ((r = in.read(buf)) > 0) {
                bo.write(buf, 0, r);
                if (bo.size() > 40000000) throw new IOException("região grande demais");
            }
            return bo.toByteArray();
        } finally {
            in.close();
        }
    }

    private static byte[] readFile(File f) throws IOException {
        FileInputStream in = new FileInputStream(f);
        try {
            return readAll(in, 50000000);
        } finally {
            in.close();
        }
    }

    /** Grava num temporário e troca (não fica arquivo pela metade se faltar luz). */
    private static void writeFile(File f, byte[] b) throws IOException {
        File tmp = new File(f.getPath() + "." + Thread.currentThread().getId() + ".tmp");
        FileOutputStream out = new FileOutputStream(tmp);
        try {
            out.write(b);
            out.getFD().sync();
        } finally {
            out.close();
        }
        if (!tmp.renameTo(f)) {
            f.delete();
            if (!tmp.renameTo(f)) throw new IOException("não gravou " + f.getName());
        }
    }

    private static void deleteDir(File d) {
        File[] fs = d.listFiles();
        if (fs != null) for (File f : fs) f.delete();
        d.delete();
    }
}
