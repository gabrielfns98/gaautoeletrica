package br.com.gaautoeletrica.c4launcher;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.Charset;
import java.util.Locale;

/** Comunicação com adaptador ELM327 (Bluetooth ou Wi-Fi). Java puro. */
final class Elm {
    static final class Timeout extends IOException {
        Timeout(String cmd) { super("Sem resposta para " + cmd); }
    }

    private static final Charset ASCII = Charset.forName("US-ASCII");
    private final InputStream in;
    private final OutputStream out;

    Elm(InputStream in, OutputStream out) {
        this.in = in;
        this.out = out;
    }

    /** Envia um comando e devolve a resposta até o prompt '>'. */
    String cmd(String c, long timeoutMs) throws IOException {
        while (in.available() > 0) if (in.read() < 0) throw new IOException("Conexão fechada");
        out.write((c + "\r").getBytes(ASCII));
        out.flush();
        StringBuilder sb = new StringBuilder();
        long end = System.currentTimeMillis() + timeoutMs;
        while (true) {
            if (in.available() > 0) {
                int b = in.read();
                if (b < 0) throw new IOException("Conexão fechada");
                if (b == '>') break;
                if (b != 0) sb.append((char) b);
            } else {
                if (System.currentTimeMillis() > end) throw new Timeout(c);
                try {
                    Thread.sleep(3);
                } catch (InterruptedException e) {
                    throw new IOException("Interrompido");
                }
            }
        }
        return sb.toString();
    }

    /** Linhas úteis da resposta, sem espaços nem mensagens de status. */
    static String[] lines(String resp) {
        String r = resp.toUpperCase(Locale.ROOT)
                .replace("SEARCHING...", "\r")
                .replace("BUS INIT: ...OK", "\r")
                .replace("BUSINIT:...OK", "\r");
        String[] raw = r.split("[\r\n]+");
        java.util.ArrayList<String> out = new java.util.ArrayList<>();
        for (String l : raw) {
            String t = l.replaceAll("\\s", "");
            if (!t.isEmpty()) out.add(t);
        }
        return out.toArray(new String[0]);
    }

    /** Bytes de dados de uma resposta modo 01 para o PID (sem o "41 PID"); null se não veio. */
    static int[] parse(String resp, int pid) {
        String target = String.format(Locale.ROOT, "41%02X", pid);
        for (String l : lines(resp)) {
            int i = l.startsWith(target) ? 0 : l.indexOf(target);
            if (i < 0) continue;
            String hex = l.substring(i + 4);
            int n = hex.length() / 2;
            if (n == 0) continue;
            int[] b = new int[n];
            try {
                for (int k = 0; k < n; k++) b[k] = Integer.parseInt(hex.substring(2 * k, 2 * k + 2), 16);
            } catch (NumberFormatException e) {
                continue;
            }
            return b;
        }
        return null;
    }

    /** Mensagem de erro do ELM (NO DATA, UNABLE TO CONNECT...) ou null. */
    static String error(String resp) {
        String r = resp.toUpperCase(Locale.ROOT).replaceAll("\\s", "");
        String[] errs = {"UNABLETOCONNECT", "NODATA", "CANERROR", "BUSERROR", "BUSBUSY", "STOPPED", "ERROR", "?"};
        for (String e : errs) if (r.contains(e)) return e;
        return null;
    }

    /** Tensão de "ATRV" ("12.6V") ou NaN. */
    static double volts(String resp) {
        for (String l : lines(resp)) {
            String t = l.replace("V", "");
            try {
                return Double.parseDouble(t);
            } catch (NumberFormatException ignored) {}
        }
        return Double.NaN;
    }
}
