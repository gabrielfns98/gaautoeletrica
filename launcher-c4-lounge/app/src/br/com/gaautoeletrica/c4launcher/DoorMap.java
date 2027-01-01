package br.com.gaautoeletrica.c4launcher;

import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/**
 * Qual porta está aberta, pelo valor do sinal que o teste da porta achou na central. Cada porta
 * ensinada guarda o seu valor ("128=1;64=2"). Valor que não foi ensinado: se for número, tenta
 * separar em portas conhecidas (centrais que mandam um bit por porta); se for a lista de partes
 * que aparecem no aviso da central ("iv_car+iv_lf+iv_rf"), junta as portas ensinadas que estão
 * nela; senão, "alguma porta".
 * Java puro.
 */
final class DoorMap {
    private DoorMap() {}

    static final int FL = 1, FR = 2, RL = 4, RR = 8, TRUNK = 16, ANY = 32;
    /** Ordem de ensinar e nomes (o Brasil dirige à esquerda: motorista = dianteira esquerda). */
    static final int[] DOORS = {FL, FR, RL, RR, TRUNK};
    static final String[] NAMES = {"do motorista", "do passageiro", "traseira esquerda", "traseira direita", "do porta-malas"};

    /** "128=1;64=2" → {128: 1, 64: 2}. */
    static Map<String, Integer> parse(String map) {
        Map<String, Integer> m = new LinkedHashMap<>();
        if (map == null || map.isEmpty()) return m;
        for (String part : map.split(";")) {
            int eq = part.lastIndexOf('=');
            if (eq <= 0) continue;
            try {
                m.put(part.substring(0, eq), Integer.parseInt(part.substring(eq + 1)));
            } catch (NumberFormatException ignored) {
            }
        }
        return m;
    }

    static String format(Map<String, Integer> m) {
        StringBuilder b = new StringBuilder();
        for (Map.Entry<String, Integer> e : m.entrySet()) {
            if (b.length() > 0) b.append(';');
            b.append(e.getKey()).append('=').append(e.getValue());
        }
        return b.toString();
    }

    /**
     * Ensina que {@code value} é a porta {@code door}. Se outra porta já tinha esse mesmo valor,
     * o sinal não diferencia as portas: vira "alguma porta".
     */
    static String put(String map, String value, int door) {
        Map<String, Integer> m = parse(map);
        Integer had = m.get(value);
        m.put(value, had != null && had != door ? ANY : door);
        return format(m);
    }

    /** Portas abertas agora (0 = todas fechadas). */
    static int mask(String value, String closed, String map) {
        if (!Toggles.isOpen(value, closed)) return 0;
        Map<String, Integer> m = parse(map);
        Integer exact = m.get(value);
        if (exact != null) return exact;
        Long v = num(value), c = num(closed);
        if (v != null && c != null) {
            long diff = v ^ c;
            int mask = 0;
            for (Map.Entry<String, Integer> e : m.entrySet()) {
                Long dv = num(e.getKey());
                if (dv == null || e.getValue() == ANY) continue;
                long bit = dv ^ c;
                if (bit != 0 && (diff & bit) == bit) {
                    mask |= e.getValue();
                    diff &= ~bit;
                }
            }
            if (mask != 0) return diff == 0 ? mask : mask | ANY;
        } else if (v == null) {
            int mask = parts(value, closed, m);
            if (mask != 0) return mask;
        }
        return ANY;
    }

    /**
     * Partes do aviso na tela: cada porta ensinada é o que aparece (ou some) a mais que com tudo
     * fechado; o valor de agora tem as partes de quais portas? 0 = não deu para dizer.
     */
    private static int parts(String value, String closed, Map<String, Integer> m) {
        Set<String> base = set(closed), diff = xor(set(value), base), covered = new HashSet<>();
        int mask = 0;
        for (Map.Entry<String, Integer> e : m.entrySet()) {
            if (e.getValue() == ANY || num(e.getKey()) != null) continue;
            Set<String> door = xor(set(e.getKey()), base);
            if (!door.isEmpty() && diff.containsAll(door)) {
                mask |= e.getValue();
                covered.addAll(door);
            }
        }
        if (mask == 0) return 0;
        return covered.equals(diff) ? mask : mask | ANY;
    }

    /** "a+b" → {a, b}; "0" ou "(nada)" (o aviso não aparece) → vazio. */
    private static Set<String> set(String v) {
        Set<String> out = new HashSet<>();
        if (v == null || v.isEmpty() || "0".equals(v) || Toggles.NADA.equals(v)) return out;
        for (String p : v.split("\\+")) if (!p.isEmpty()) out.add(p);
        return out;
    }

    private static Set<String> xor(Set<String> a, Set<String> b) {
        Set<String> out = new HashSet<>(a);
        for (String x : b) if (!out.remove(x)) out.add(x);
        return out;
    }

    /** Número decimal ou hexadecimal (0x80); null se não for número. */
    static Long num(String s) {
        if (s == null) return null;
        String t = s.trim();
        try {
            if (t.startsWith("0x") || t.startsWith("0X")) return Long.parseLong(t.substring(2), 16);
            return Long.parseLong(t);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /** O desenho: portas conhecidas; "alguma porta" sozinha abre as quatro (símbolo de porta aberta). */
    static int drawn(int mask) {
        int known = mask & ~ANY;
        if (known != 0) return known;
        return mask == 0 ? 0 : FL | FR | RL | RR;
    }
}
