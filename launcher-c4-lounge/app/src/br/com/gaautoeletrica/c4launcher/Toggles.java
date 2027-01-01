package br.com.gaautoeletrica.c4launcher;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * O que mudou na central durante o teste da porta: quantas vezes e entre quais valores.
 * O que vai e volta poucas vezes, entre poucos valores, é candidato a ser a porta. Java puro.
 */
final class Toggles {
    /** Valor de quem não existe (propriedade apagada, aviso sem aquele dado). */
    static final String NADA = "(nada)";
    static final int MAX_VALUES = 4, MAX_CHANGES = 40;

    static final class Item {
        final String key, first;
        String last;
        int changes;
        final List<String> values = new ArrayList<>();

        Item(String key, String first) {
            this.key = key;
            this.first = first;
            this.last = first;
            values.add(first);
        }

        /** Valor com a porta fechada: o do começo do teste (ou o do fim, se no começo não existia). */
        String closed() { return NADA.equals(first) ? last : first; }

        /** Tem "door" no nome ("cn.cardoor", a marca do app da câmera 360, não conta). */
        boolean doorish() {
            return ScreenFeatures.nameOnly(key).toLowerCase(Locale.ROOT).replace("cn.cardoor.", "").contains("door");
        }
    }

    private final Map<String, Item> items = new LinkedHashMap<>();

    /** Como estava antes de abrir a porta. */
    synchronized void base(String key, String value) {
        if (!items.containsKey(key)) items.put(key, new Item(key, norm(value)));
    }

    /** Valor visto agora (null = sumiu). Devolve o valor anterior se mudou, senão null. */
    synchronized String see(String key, String value) {
        String v = norm(value);
        Item it = items.get(key);
        if (it == null) {
            it = new Item(key, NADA); // apareceu durante o teste
            items.put(key, it);
        }
        if (v.equals(it.last)) return null;
        String old = it.last;
        it.last = v;
        it.changes++;
        if (!it.values.contains(v) && it.values.size() <= MAX_VALUES) it.values.add(v);
        return old;
    }

    /** Quantas vezes {@code key} mudou até agora. */
    synchronized int changes(String key) {
        Item it = items.get(key);
        return it == null ? 0 : it.changes;
    }

    /** Quantas coisas mudaram pelo menos uma vez. */
    synchronized int changed() {
        int n = 0;
        for (Item it : items.values()) if (it.changes > 0) n++;
        return n;
    }

    /**
     * Candidatos a porta: foi e voltou (2 mudanças ou mais), entre poucos valores, sem ficar
     * mudando o tempo todo (relógio, contador). Os que têm "door" no nome vêm primeiro; da tela,
     * a janela inteira antes das partes dela ({@link ScreenFeatures#rank}).
     */
    synchronized List<Item> candidates() {
        List<Item> out = new ArrayList<>();
        for (Item it : items.values()) {
            if (it.changes >= 2 && it.changes <= MAX_CHANGES && it.values.size() <= MAX_VALUES) out.add(it);
        }
        Collections.sort(out, new Comparator<Item>() {
            @Override public int compare(Item a, Item b) {
                int ra = ScreenFeatures.rank(a.key, a.doorish()), rb = ScreenFeatures.rank(b.key, b.doorish());
                if (ra != rb) return ra - rb;
                if (a.doorish() != b.doorish()) return a.doorish() ? -1 : 1;
                return b.changes - a.changes;
            }
        });
        return out;
    }

    static String norm(String v) { return v == null || v.isEmpty() ? NADA : v; }

    /** Porta aberta? Valor diferente do de porta fechada; sem leitura ou sumido não conta. */
    static boolean isOpen(String value, String closed) {
        return value != null && closed != null && !NADA.equals(value) && !value.equals(closed);
    }
}
