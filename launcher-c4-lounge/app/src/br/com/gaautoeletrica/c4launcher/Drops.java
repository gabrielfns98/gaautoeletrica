package br.com.gaautoeletrica.c4launcher;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;

/**
 * Quedas da conexão com o adaptador OBD2 com o motor ligado, para entender de longe o que
 * derruba: hora, motivo e em quanto tempo voltou. Ficam nas preferências como texto, uma por
 * linha: "hora\tmotivo\tvoltouMs" (-1 = ainda não voltou).
 */
final class Drops {
    static final int MAX = 20;
    /** Reconectou depois disso já não conta como volta da mesma queda (outra viagem). */
    static final long BACK_MAX_MS = 10 * 60000;

    private Drops() {}

    /** Anota uma queda; passando de MAX, as mais antigas saem. */
    static String add(String log, long at, String why) {
        List<String> l = split(log);
        l.add(at + "\t" + why.replace('\t', ' ').replace('\n', ' ') + "\t-1");
        while (l.size() > MAX) l.remove(0);
        return join(l);
    }

    /** Reconectou: guarda em quanto tempo voltou, se a última queda ainda estava aberta. */
    static String back(String log, long at) {
        List<String> l = split(log);
        if (l.isEmpty()) return join(l);
        String[] f = l.get(l.size() - 1).split("\t", -1);
        if (f.length < 3 || !"-1".equals(f[2])) return join(l);
        try {
            long t = Long.parseLong(f[0]);
            if (at < t || at - t > BACK_MAX_MS) return join(l);
            l.set(l.size() - 1, f[0] + "\t" + f[1] + "\t" + (at - t));
        } catch (NumberFormatException ignored) {}
        return join(l);
    }

    static int count(String log) { return split(log).size(); }

    /** Para mostrar, a mais nova primeiro: "27/12 14:32 · motivo · voltou em 6 s". */
    static List<String> lines(String log, TimeZone tz) {
        SimpleDateFormat df = new SimpleDateFormat("dd/MM HH:mm", Locale.ROOT);
        df.setTimeZone(tz);
        List<String> l = split(log), out = new ArrayList<>();
        for (int i = l.size() - 1; i >= 0; i--) {
            String[] f = l.get(i).split("\t", -1);
            if (f.length < 3) continue;
            try {
                long t = Long.parseLong(f[0]), ms = Long.parseLong(f[2]);
                out.add(df.format(new Date(t)) + " · " + f[1]
                        + (ms < 0 ? "" : " · voltou em " + Math.max(1, Math.round(ms / 1000.0)) + " s"));
            } catch (NumberFormatException ignored) {}
        }
        return out;
    }

    private static List<String> split(String log) {
        List<String> l = new ArrayList<>();
        if (log == null) return l;
        for (String s : log.split("\n")) if (!s.isEmpty()) l.add(s);
        return l;
    }

    private static String join(List<String> l) {
        StringBuilder b = new StringBuilder();
        for (String s : l) b.append(b.length() == 0 ? "" : "\n").append(s);
        return b.toString();
    }
}
