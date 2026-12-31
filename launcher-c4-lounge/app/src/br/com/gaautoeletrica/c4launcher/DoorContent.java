package br.com.gaautoeletrica.c4launcher;

import android.content.Context;
import android.database.Cursor;
import android.net.Uri;

import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Tabelas que os apps do CAN da central deixam outros apps ler (content://...). O teste da porta
 * ({@link DoorProbe}) olha cada célula enquanto a porta abre e fecha; a célula que acompanhar a
 * porta vira o sinal ({@link DoorWatch}). Só lê.
 *
 * Cada célula vira "conteudo content://x/y · linha:coluna", onde a linha é o valor da coluna de
 * nome (name/key) quando existe, ou o número da linha.
 */
final class DoorContent {
    private DoorContent() {}

    static final String PREFIX = "conteudo ";
    private static final int MAX_ROWS = 12, MAX_COLS = 24, MAX_VALUE = 40;

    /** Nome de app ou tabela de CAN/carro (sem "carrier", "card"...). */
    private static final Pattern WANT = Pattern.compile(
            "(?i).*(canbus|\\.can\\b|\\.can\\.|can_|carinfo|\\.car\\b|\\.car\\.|vehicle|mcu|\\.tw\\.|\\.ts\\.|topway|syu|fyt|door).*");
    /** Nunca: agenda, ligações, mensagens, música, fotos, contas, histórico, a tela inicial. */
    private static final Pattern DENY = Pattern.compile(
            "(?i).*(\\.bt\\b|\\.bt\\.|bluetooth|phone|contact|call|sms|mms|message|music|audio|media|video|photo|image|"
            + "gallery|file|download|account|people|book|history|browser|search|launcher|favorite|recent|user|"
            + "password|token).*");

    /** Endereço achado dentro de um app da central: só tabelas de CAN/carro. */
    static boolean wantedUri(String s) {
        if (s == null || !s.startsWith("content://") || s.length() > 120 || s.indexOf(' ') >= 0) return false;
        String authority = authority(s);
        return authority.length() > 2 && WANT.matcher(authority).matches() && !DENY.matcher(s).matches();
    }

    /** Tabela de um app que já é de CAN/carro: basta não ser coisa pessoal. */
    static boolean allowedAuthority(String authority) {
        return authority != null && authority.length() > 2 && !DENY.matcher(authority).matches();
    }

    static String authority(String uri) {
        String rest = uri.startsWith("content://") ? uri.substring(10) : uri;
        int slash = rest.indexOf('/');
        return (slash < 0 ? rest : rest.substring(0, slash)).toLowerCase(Locale.ROOT);
    }

    /**
     * Lê a tabela inteira (até 12 linhas × 24 colunas) para {@code into}. Devolve quantas
     * linhas leu, ou lança a exceção do app (sem permissão, endereço que não existe...).
     */
    static int read(Context ctx, String uri, Map<String, String> into) {
        Cursor c = ctx.getContentResolver().query(Uri.parse(uri), null, null, null, null);
        if (c == null) return -1;
        try {
            String[] cols = c.getColumnNames();
            int label = labelColumn(cols);
            int row = 0;
            while (row < MAX_ROWS && c.moveToNext()) {
                String name = label >= 0 ? cell(c, label) : null;
                String rowName = name == null || name.isEmpty() ? String.valueOf(row) : cut(name, 32);
                for (int i = 0; i < cols.length && i < MAX_COLS; i++) {
                    if (i == label) continue;
                    into.put(key(uri, rowName, cols[i]), cell(c, i));
                }
                row++;
            }
            return row;
        } finally {
            c.close();
        }
    }

    /** Valor de uma célula ("conteudo ..." do teste); null se não deu para ler. */
    static String readOne(Context ctx, String key) {
        if (!key.startsWith(PREFIX)) return null;
        int sep = key.indexOf(" · ", PREFIX.length());
        if (sep < 0) return null;
        String uri = key.substring(PREFIX.length(), sep);
        Map<String, String> m = new java.util.HashMap<>();
        try {
            read(ctx, uri, m);
        } catch (RuntimeException e) {
            return null;
        }
        return m.containsKey(key) ? Toggles.norm(m.get(key)) : Toggles.NADA;
    }

    static String key(String uri, String row, String col) {
        return PREFIX + uri + " · " + row + ":" + col;
    }

    /** A coluna que dá nome à linha (tabelas do tipo nome = valor). */
    static int labelColumn(String[] cols) {
        if (cols == null) return -1;
        for (String want : new String[]{"name", "key", "item", "type"}) {
            for (int i = 0; i < cols.length; i++) if (want.equalsIgnoreCase(cols[i])) return i;
        }
        return -1;
    }

    private static String cell(Cursor c, int i) {
        try {
            if (c.getType(i) == Cursor.FIELD_TYPE_BLOB) {
                byte[] b = c.getBlob(i);
                if (b == null) return null;
                StringBuilder s = new StringBuilder("0x");
                for (int k = 0; k < b.length && k < 16; k++) s.append(String.format(Locale.ROOT, "%02x", b[k]));
                return s.toString();
            }
            return cut(c.getString(i), MAX_VALUE);
        } catch (RuntimeException e) {
            return null;
        }
    }

    private static String cut(String s, int max) {
        if (s == null) return null;
        s = s.replace('\n', ' ').trim();
        return s.length() > max ? s.substring(0, max) : s;
    }
}
