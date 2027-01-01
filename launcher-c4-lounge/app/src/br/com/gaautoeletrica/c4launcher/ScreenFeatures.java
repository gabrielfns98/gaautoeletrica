package br.com.gaautoeletrica.c4launcher;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Pattern;

/**
 * O que a tela da central mostra, em chaves para o teste da porta ({@link DoorProbe}). Algumas
 * centrais desenham a porta aberta sozinhas e não passam o sinal para outros apps; com a
 * acessibilidade liberada ({@link DoorScreen}), o launcher vê esse aviso na tela. Só olha as
 * janelas dos apps da própria central, e nunca texto (pode ter nome de contato ou de música).
 * Java puro, para testar fora da central.
 *
 * Chaves (o que não aparece vale 0):
 * "tela PACOTE · janela NOME" = 1 enquanto a janela aparece;
 * "tela PACOTE · janela NOME · vistas" = as partes visíveis dela juntas ("iv_car+iv_lf"), que
 * podem dizer qual porta;
 * "tela PACOTE · vista ID" = 1 enquanto aparece uma parte com nome de porta ("iv_door_lf");
 * "tela PACOTE · apareceu TIPO" = 1 por uns segundos quando surge uma janela que o Android não
 * deixa olhar por dentro (aviso que não aceita toque).
 */
final class ScreenFeatures {
    private ScreenFeatures() {}

    static final String PREFIX = "tela ";
    static final String WINDOW = " · janela ", VIEWS = " · vistas", VIEW = " · vista ", POPUP = " · apareceu ";
    static final int MAX_WINDOWS = 12;
    private static final int MAX_PARTS = 24, MAX_DOOR_VIEWS = 12, MAX_LABEL = 40;

    /** Apps da central (rádio, CAN, tela original do fabricante) e a barra do sistema. */
    private static final Pattern HEAD_UNIT = Pattern.compile(
            "(?i)(com\\.tw\\.|cn\\.cardoor\\.|com\\.ts\\.|com\\.syu\\.|com\\.fyt\\.|com\\.microntek\\.|com\\.hzbhd\\.|"
            + "com\\.nwd\\.|com\\.topway|com\\.android\\.systemui$|com\\.android\\.launcher3?$).*"
            + "|.*(canbus|\\.can\\.|carinfo|\\.car\\.|\\.car$|vehicle|mcu|door).*");
    /** Nunca: telefone, agenda, mensagens, música, vídeo, fotos, arquivos, navegador. */
    private static final Pattern DENY = Pattern.compile(
            "(?i).*(\\.bt$|\\.bt\\.|bluetooth|phone|contact|dialer|call|sms|mms|message|music|audio|media|video|"
            + "photo|image|gallery|file|browser).*");
    /** Parte com nome de porta ("iv_door_lf", "chemen" = porta do carro em pinyin). */
    private static final Pattern DOOR_ID = Pattern.compile(
            "(?i)(?!.*(outdoor|indoor)).*(door|chemen|kaimen|zuomen|youmen|qianmen|houmen).*");

    /** Uma parte da janela com nome (id) e se aparece. */
    static final class Node {
        final String id;
        final boolean visible;

        Node(String id, boolean visible) {
            this.id = id;
            this.visible = visible;
        }
    }

    static boolean headUnit(String pkg, String own) {
        return pkg != null && !pkg.isEmpty() && !pkg.equals(own) && HEAD_UNIT.matcher(pkg).matches()
                && !DENY.matcher(pkg).matches();
    }

    /** "com.tw.service:id/iv_lf" → "iv_lf" (sem os separadores das chaves). */
    static String shortId(String id) {
        if (id == null) return null;
        int slash = id.lastIndexOf('/');
        String s = slash >= 0 ? id.substring(slash + 1) : id;
        return s.replace('+', '_').replace(';', '_').replace('=', '_').replace('·', '_').trim();
    }

    /** "android.widget.FrameLayout" → "FrameLayout". */
    static String shortClass(CharSequence cls) {
        if (cls == null) return "janela";
        String s = cls.toString();
        s = s.substring(s.lastIndexOf('.') + 1).trim();
        return s.isEmpty() ? "janela" : shortId(s);
    }

    /**
     * Nome da janela: o id da raiz, senão o título, senão o tipo da raiz (FrameLayout). Repetido
     * no mesmo app ganha "#2". {@code used} junta os nomes já dados nesta leitura.
     */
    static String label(String pkg, String title, String rootId, String rootClass, Set<String> used) {
        String base;
        if (rootId != null && !rootId.isEmpty()) base = shortId(rootId);
        else if (title != null && !title.trim().isEmpty()) base = shortId(title.trim());
        else base = shortClass(rootClass);
        if (base.length() > MAX_LABEL) base = base.substring(0, MAX_LABEL);
        String name = base;
        for (int n = 2; !used.add(pkg + " " + name) && n < 20; n++) name = base + "#" + n;
        return name;
    }

    /** As chaves de uma janela que aparece (o resto vale 0). */
    static void window(String pkg, String label, List<Node> nodes, Map<String, String> out) {
        String w = PREFIX + pkg + WINDOW + label;
        out.put(w, "1");
        Set<String> parts = new TreeSet<>();
        int doors = 0;
        for (Node n : nodes) {
            if (!n.visible) continue;
            String id = shortId(n.id);
            if (id == null || id.isEmpty()) continue;
            if (parts.size() < MAX_PARTS) parts.add(id);
            if (doors < MAX_DOOR_VIEWS && DOOR_ID.matcher(id).matches()
                    && out.put(PREFIX + pkg + VIEW + id, "1") == null) doors++;
        }
        if (!parts.isEmpty()) out.put(w + VIEWS, join(parts));
    }

    /** Janela que surgiu e o Android não deixa olhar por dentro. */
    static String popupKey(String pkg, CharSequence cls) { return PREFIX + pkg + POPUP + shortClass(cls); }

    /** "tela PACOTE · janela NOME" (sem as partes). */
    static boolean isWindow(String key) {
        return key.startsWith(PREFIX) && key.contains(WINDOW) && !key.endsWith(VIEWS);
    }

    /**
     * Ordem na lista do teste (menor primeiro): 0 = nome de porta fora da tela; 1 = janela inteira
     * da tela (aparece e some com a porta: pega qualquer porta); 2 = parte da tela com nome de
     * porta (numa janela que fica sempre, como a barra do sistema); 3 = o resto; 4 = as partes de
     * uma janela juntas; 5 = janela que só avisa que surgiu (não diz quando some).
     */
    static int rank(String key, boolean doorish) {
        if (!key.startsWith(PREFIX)) return doorish ? 0 : 3;
        if (key.endsWith(VIEWS)) return 4;
        if (key.contains(POPUP)) return 5;
        if (key.contains(VIEW)) return 2;
        return 1;
    }

    /** Para "tem nome de porta": tira o pacote ("cn.cardoor..." não é porta). */
    static String nameOnly(String key) {
        if (!key.startsWith(PREFIX)) return key;
        int i = key.indexOf(" · ");
        return i < 0 ? key : key.substring(i);
    }

    static String join(Set<String> parts) {
        StringBuilder b = new StringBuilder();
        for (String p : parts) {
            if (b.length() > 0) b.append('+');
            b.append(p);
        }
        return b.toString();
    }
}
