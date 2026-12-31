package br.com.gaautoeletrica.c4launcher;

import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Tabelas (content://...) que os apps do CAN da central deixam outros apps lerem. O teste da porta
 * ({@link DoorProbe}) olha cada célula enquanto a porta abre e fecha; a que acompanhar a porta vira
 * o sinal ({@link DoorWatch}). Aqui ficam só as regras, sem Android (para testar fora da central);
 * quem lê é {@link DoorProbe#readTable}.
 *
 * Cada célula vira "conteudo content://x/y · linha:coluna": a linha é o valor da coluna de nome
 * (name/key/item/type) quando a tabela tem uma, ou o número da linha.
 */
final class DoorContent {
    private DoorContent() {}

    static final String PREFIX = "conteudo ";
    private static final String SEP = " · ";
    /** O que lê de cada tabela; tabela maior que MAX_TABLE linhas não é de estado do carro. */
    static final int MAX_ROWS = 12, MAX_COLS = 24, MAX_VALUE = 40, MAX_TABLE = 60;

    /** Nome de app ou tabela de CAN/carro (sem "carrier", "card"...). */
    private static final Pattern WANT = Pattern.compile(
            "(?i).*(canbus|\\.can\\b|\\.can\\.|can_|carinfo|\\.car\\b|\\.car\\.|vehicle|mcu|\\.tw\\.|\\.ts\\.|topway|syu|fyt|door).*");
    /** Nunca: agenda, ligações, mensagens, música, fotos, arquivos, contas, histórico, a tela inicial. */
    private static final Pattern DENY = Pattern.compile(
            "(?i).*(\\.bt\\b|\\.bt\\.|bluetooth|phone|contact|call|sms|mms|message|music|audio|media|video|photo|image|"
            + "gallery|file|download|account|people|book|history|browser|search|launcher|favorite|recent|user|"
            + "password|token).*");

    /** Endereço achado dentro de um app da central: só tabelas de CAN/carro. */
    static boolean wantedUri(String s) {
        if (s == null || !s.startsWith("content://") || s.length() > 120 || s.indexOf(' ') >= 0) return false;
        String a = authority(s);
        return a.length() > 2 && WANT.matcher(a).matches() && !DENY.matcher(s).matches();
    }

    /** Tabela de um app que já é de CAN/carro: basta não ser coisa pessoal. */
    static boolean allowedAuthority(String authority) {
        return authority != null && authority.length() > 2 && authority.indexOf(' ') < 0
                && !DENY.matcher(authority).matches();
    }

    static String authority(String uri) {
        String rest = uri.startsWith("content://") ? uri.substring(10) : uri;
        int slash = rest.indexOf('/');
        return (slash < 0 ? rest : rest.substring(0, slash)).toLowerCase(Locale.ROOT);
    }

    static String key(String uri, String row, String col) {
        return PREFIX + uri + SEP + row + ":" + col;
    }

    /** O endereço de uma chave "conteudo ..."; null se não for uma. */
    static String uriOf(String key) {
        if (key == null || !key.startsWith(PREFIX)) return null;
        int sep = key.indexOf(SEP, PREFIX.length());
        return sep < 0 ? null : key.substring(PREFIX.length(), sep);
    }

    /** A coluna que dá nome à linha (tabelas do tipo nome = valor); -1 se não tem. */
    static int labelColumn(String[] cols) {
        if (cols == null) return -1;
        for (String want : new String[]{"name", "key", "item", "type"}) {
            for (int i = 0; i < cols.length; i++) if (want.equalsIgnoreCase(cols[i])) return i;
        }
        return -1;
    }

    /** Nome da linha: o da coluna de nome ou, sem ela, o número. */
    static String rowName(String label, int row) {
        String s = clean(label, 32);
        return s == null || s.isEmpty() ? String.valueOf(row) : s;
    }

    /** Uma linha só e curta (o relatório é lido numa tela pequena). */
    static String clean(String s, int max) {
        if (s == null) return null;
        s = s.replace('\n', ' ').replace('\r', ' ').trim();
        return s.length() > max ? s.substring(0, max) : s;
    }
}
