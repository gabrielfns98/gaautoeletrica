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
    /** Bytes recebidos e ainda não consumidos. Protegido por {@code buf}. */
    private final StringBuilder buf = new StringBuilder();
    private volatile boolean closed;
    private volatile String closeReason;

    /**
     * Lê o adaptador numa thread própria com read() bloqueante. Não usa
     * available(): em algumas centrais ele sempre devolve 0 no Bluetooth e a
     * resposta nunca "chegava".
     */
    Elm(InputStream in, OutputStream out) {
        this.in = in;
        this.out = out;
        Thread t = new Thread(new Runnable() {
            @Override public void run() { pump(); }
        }, "elm-read");
        t.setDaemon(true);
        t.start();
    }

    private void pump() {
        byte[] b = new byte[256];
        try {
            while (true) {
                int n = in.read(b);
                if (n < 0) break;
                synchronized (buf) {
                    for (int i = 0; i < n; i++) if (b[i] != 0) buf.append((char) (b[i] & 0xFF));
                    buf.notifyAll();
                }
            }
            closeReason = "Conexão fechada";
        } catch (IOException e) {
            closeReason = "Conexão caiu";
        } finally {
            closed = true;
            synchronized (buf) { buf.notifyAll(); }
        }
    }

    /** Envia um comando e devolve a resposta até o prompt '>'. */
    String cmd(String c, long timeoutMs) throws IOException {
        synchronized (buf) {
            buf.setLength(0); // sobras de respostas antigas
        }
        if (closed) throw new IOException(closeReason == null ? "Conexão fechada" : closeReason);
        out.write((c + "\r").getBytes(ASCII));
        out.flush();
        return await(c, timeoutMs);
    }

    /** Espera a próxima resposta sem mandar nada (a anterior era de outro pedido). */
    String await(String c, long timeoutMs) throws IOException {
        long end = System.currentTimeMillis() + timeoutMs;
        synchronized (buf) {
            while (true) {
                int p = buf.indexOf(">");
                if (p >= 0) {
                    String r = buf.substring(0, p);
                    buf.delete(0, p + 1);
                    return r;
                }
                if (closed) throw new IOException(closeReason == null ? "Conexão fechada" : closeReason);
                long left = end - System.currentTimeMillis();
                if (left <= 0) throw new Timeout(c);
                try {
                    buf.wait(Math.min(left, 200));
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    throw new IOException("Interrompido");
                }
            }
        }
    }

    /** Manda só um Enter e espera o prompt (acorda adaptadores sonolentos). */
    void wake() {
        try {
            cmd("", 1500);
        } catch (IOException ignored) {}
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

    /**
     * Todas as respostas modo 01 para o PID, uma por central que respondeu
     * (motor, câmbio automático...). Lista vazia se nenhuma.
     */
    static java.util.List<int[]> parseAll(String resp, int pid) {
        java.util.List<int[]> all = new java.util.ArrayList<>();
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
            all.add(b);
        }
        return all;
    }

    /** Mensagem de erro do ELM (NO DATA, UNABLE TO CONNECT...) ou null. */
    static String error(String resp) {
        String r = resp.toUpperCase(Locale.ROOT).replaceAll("\\s", "");
        String[] errs = {"UNABLETOCONNECT", "NODATA", "CANERROR", "BUSERROR", "BUSBUSY", "STOPPED", "ERROR", "?"};
        for (String e : errs) if (r.contains(e)) return e;
        return null;
    }

    /** Fora disso não é tensão de carro 12 V: é lixo na resposta. */
    static final double MIN_VOLTS = 6, MAX_VOLTS = 20;
    private static final java.util.regex.Pattern VOLTS =
            java.util.regex.Pattern.compile("(?:ATRV)?(\\d{1,2}\\.\\d{1,2}V?|\\d{1,2}V)");

    /**
     * Tensão de "ATRV" ("12.6V") ou NaN. Só aceita o formato de tensão: em alguns adaptadores a
     * resposta do PID anterior chega atrasada ("410774") e já foi lida como 410.774 volts.
     */
    static double volts(String resp) {
        for (String l : lines(resp)) {
            java.util.regex.Matcher m = VOLTS.matcher(l);
            if (m.matches()) return saneVolts(Double.parseDouble(m.group(1).replace("V", "")));
        }
        return Double.NaN;
    }

    /** A própria tensão se for possível num carro, senão NaN. */
    static double saneVolts(double v) { return v >= MIN_VOLTS && v <= MAX_VOLTS ? v : Double.NaN; }

    /** A resposta é de modo 01 (41 xx), mas não deste PID (-1 = nenhum): sobrou de um pedido anterior. */
    static boolean stale(String resp, int pid) {
        if (pid >= 0 && parse(resp, pid) != null) return false;
        for (String l : lines(resp)) if (l.matches("41[0-9A-F]{4,}")) return true;
        return false;
    }
}
