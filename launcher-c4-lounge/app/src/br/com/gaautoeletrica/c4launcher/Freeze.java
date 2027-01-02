package br.com.gaautoeletrica.c4launcher;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Quadro congelado do OBD2 (modo 02): como o carro estava no instante em que a falha gravou
 * (rotação, velocidade, temperatura...). Cada pedido é "02" + PID + quadro 00 e a resposta vem
 * como "42 PID 00 dados". Java puro.
 */
final class Freeze {

    /** PIDs pedidos, na ordem em que aparecem no texto. */
    static final int[] PIDS = {0x0C, 0x0D, 0x05, 0x04, 0x11, 0x03, 0x06, 0x07, 0x0B, 0x0F, 0x42, 0x46};
    /** Sem a lista dos PIDs que a central guarda: pede só estes. */
    static final int[] BASIC = {0x0C, 0x0D, 0x05, 0x04};

    /** Código que gravou o quadro (ex.: P0301) e a central ("Motor", "Câmbio" ou "" sem cabeçalho). */
    final String dtc, ecu;
    final Map<Integer, int[]> values = new LinkedHashMap<>();

    Freeze(String dtc, String ecu) {
        this.dtc = dtc;
        this.ecu = ecu;
    }

    /**
     * Dados da resposta para o PID no quadro 0 (sem o "42 PID 00"); null se não veio.
     * header: null = cabeçalhos desligados; "" = qualquer central; "7E8" = só essa central.
     */
    static int[] parse(String resp, int pid, String header) {
        for (String l : Elm.lines(resp)) {
            if (!l.matches("[0-9A-F]+")) continue;
            String body = l;
            if (header != null) {
                int h = Dtc.headerLength(l);
                if (l.length() < h + 2) continue;
                if (!header.isEmpty() && !header.equals(l.substring(0, h))) continue;
                body = l.substring(h);
            }
            if (body.length() % 2 != 0) continue;
            int[] b = hex(body);
            int from = 0, to = b.length;
            if (header != null && b.length > 0 && (b[0] >> 4) == 0) { // quadro único: 1º byte = tamanho
                from = 1;
                to = Math.min(b.length, 1 + (b[0] & 0xF));
            }
            for (int i = from; i + 3 < to; i++) {
                if (b[i] == 0x42 && b[i + 1] == pid && b[i + 2] == 0) {
                    int[] out = new int[to - i - 3];
                    System.arraycopy(b, i + 3, out, 0, out.length);
                    return out;
                }
            }
        }
        return null;
    }

    /**
     * Resposta ao 020200 (o código que gravou o quadro): central → código, só as que têm quadro.
     * Sem cabeçalhos a central fica "".
     */
    static Map<String, String> dtcs(String resp, boolean headers) {
        Map<String, String> out = new LinkedHashMap<>();
        for (String l : Elm.lines(resp)) {
            if (!l.matches("[0-9A-F]+")) continue;
            String hdr = headers && l.length() > Dtc.headerLength(l) ? l.substring(0, Dtc.headerLength(l)) : "";
            int[] d = parse(l, 0x02, headers ? hdr : null);
            if (d == null || d.length < 2 || (d[0] == 0 && d[1] == 0)) continue;
            if (!out.containsKey(hdr)) out.put(hdr, Dtc.decode(d[0], d[1]));
        }
        return out;
    }

    /** A central que vale ler: o motor, se ele tiver quadro; senão a primeira que tiver. */
    static String pick(Map<String, String> who) {
        for (String h : who.keySet()) if ("Motor".equals(Dtc.ecuName(h))) return h;
        return who.keySet().iterator().next();
    }

    /** PIDs que o quadro guarda, pelas respostas a 020000 / 022000 / 024000 (índice = PID). */
    static void bitmap(boolean[] has, int base, int[] b) {
        if (b == null) return;
        for (int i = 0; i < 32 && i / 8 < b.length; i++) {
            if ((b[i / 8] & (0x80 >> (i % 8))) != 0 && base + i + 1 < has.length) has[base + i + 1] = true;
        }
    }

    private static final Locale PT_BR = new Locale("pt", "BR");

    /** "Rotação 2.350 rpm · Velocidade 62 km/h · Motor 88 °C · ..."; "" se não veio nada. */
    String text() {
        List<String> p = new ArrayList<>();
        int[] v;
        if ((v = values.get(0x0C)) != null && v.length >= 2) p.add(String.format(PT_BR, "Rotação %,d rpm", (v[0] * 256 + v[1]) / 4));
        if ((v = values.get(0x0D)) != null) p.add("Velocidade " + v[0] + " km/h");
        if ((v = values.get(0x05)) != null) p.add("Motor " + (v[0] - 40) + " °C");
        if ((v = values.get(0x04)) != null) p.add("Carga " + Math.round(v[0] * 100 / 255.0) + "%");
        if ((v = values.get(0x11)) != null) p.add("Acelerador " + Math.round(v[0] * 100 / 255.0) + "%");
        if ((v = values.get(0x03)) != null) {
            String s = fuelStatus(v[0]);
            if (s != null) p.add("Injeção: " + s);
        }
        if ((v = values.get(0x06)) != null) p.add("Correção curta " + trim(v[0]));
        if ((v = values.get(0x07)) != null) p.add("Correção longa " + trim(v[0]));
        if ((v = values.get(0x0B)) != null) p.add("Coletor " + v[0] + " kPa");
        if ((v = values.get(0x0F)) != null) p.add("Ar da admissão " + (v[0] - 40) + " °C");
        if ((v = values.get(0x42)) != null && v.length >= 2) {
            double volts = Elm.saneVolts((v[0] * 256 + v[1]) / 1000.0);
            if (!Double.isNaN(volts)) p.add(String.format(PT_BR, "Bateria %.1f V", volts));
        }
        if ((v = values.get(0x46)) != null && v[0] > 0) p.add("Lá fora " + (v[0] - 40) + " °C");
        StringBuilder b = new StringBuilder();
        for (String s : p) b.append(b.length() == 0 ? "" : " · ").append(s);
        return b.toString();
    }

    private static String trim(int a) {
        long pct = Math.round((a - 128) * 100 / 128.0);
        return (pct > 0 ? "+" : "") + pct + "%";
    }

    /** PID 03, primeiro byte: em que modo a injeção estava. */
    static String fuelStatus(int a) {
        switch (a) {
            case 1: return "motor frio (malha aberta)";
            case 2: return "normal (malha fechada)";
            case 4: return "pé embaixo ou freio-motor";
            case 8: return "malha aberta por defeito";
            case 16: return "malha fechada com defeito na sonda";
            default: return null;
        }
    }

    private static int[] hex(String s) {
        int n = s.length() / 2;
        int[] b = new int[n];
        for (int i = 0; i < n; i++) b[i] = Integer.parseInt(s.substring(2 * i, 2 * i + 2), 16);
        return b;
    }
}
