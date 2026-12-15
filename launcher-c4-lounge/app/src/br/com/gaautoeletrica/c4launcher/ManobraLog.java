package br.com.gaautoeletrica.c4launcher;

import android.os.SystemClock;

import java.util.Locale;

/**
 * Anota o que acontece em cada ré (o launcher viu a ré, perdeu a tela, abriu a câmera...)
 * para a pessoa fotografar e mandar. Fica só na memória.
 */
final class ManobraLog {
    private ManobraLog() {}

    private static final StringBuilder b = new StringBuilder();
    private static long t0;
    private static boolean unseen;

    static synchronized void start(String source) {
        b.setLength(0);
        t0 = SystemClock.elapsedRealtime();
        unseen = true;
        add("ré engatada" + (source.isEmpty() ? "" : " (" + source + ")"));
    }

    static synchronized void add(String s) {
        if (t0 == 0 || b.length() > 6000) return;
        double t = (SystemClock.elapsedRealtime() - t0) / 1000.0;
        b.append(String.format(Locale.ROOT, "%5.1f s  ", t)).append(s).append('\n');
    }

    static synchronized boolean unseen() { return unseen && b.length() > 0; }

    static synchronized boolean has() { return b.length() > 0; }

    static synchronized String take() {
        unseen = false;
        return b.toString();
    }
}
