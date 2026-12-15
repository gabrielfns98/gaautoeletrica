package br.com.gaautoeletrica.c4launcher;

import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.io.InputStreamReader;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Tenta saber se a ré está engatada lendo o que a central deixa os apps lerem: propriedades
 * do sistema e arquivos do kernel com nome de ré ("reverse", "backcar"...). Só lê. Cada
 * central faz de um jeito; se nada for achado, a tela de manobra funciona só quando aberta
 * pelo atalho.
 */
final class ReverseWatch {
    private ReverseWatch() {}

    interface Listener { void onReverse(boolean on); }

    private static final long STEP_MS = 400;
    private static final Set<Listener> listeners = new HashSet<>();
    private static final Handler main = new Handler(Looper.getMainLooper());
    private static final List<String> props = new ArrayList<>();
    private static final List<String> files = new ArrayList<>();
    private static volatile boolean discovered, threadOn, reverse;
    private static volatile String source = "";
    private static Context app;

    static boolean reverse() { return reverse; }

    /** Onde o sinal de ré foi visto (para mostrar nos ajustes); "" = ainda não visto. */
    static String source() { return source; }

    /** Quantos lugares com nome de ré a central mostra; -1 = ainda procurando. */
    static int candidates() { return discovered ? props.size() + files.size() : -1; }

    static synchronized void add(Context c, Listener l) {
        listeners.add(l);
        ensure(c);
    }

    static synchronized void remove(Listener l) { listeners.remove(l); }

    /** Liga a leitura se alguém está olhando ou se "abrir sozinho" está ligado. */
    static synchronized void ensure(Context c) {
        app = c.getApplicationContext();
        if (threadOn) return;
        if (listeners.isEmpty() && !new Prefs(app).manobraAuto()) return;
        threadOn = true;
        Thread t = new Thread(new Runnable() {
            @Override public void run() { loop(); }
        }, "reverse-watch");
        t.setDaemon(true);
        t.setPriority(Thread.MIN_PRIORITY);
        t.start();
    }

    private static void loop() {
        if (!discovered) discover();
        Map<String, String> last = new LinkedHashMap<>();
        while (true) {
            synchronized (ReverseWatch.class) {
                if (listeners.isEmpty() && !new Prefs(app).manobraAuto()) { threadOn = false; return; }
            }
            boolean on = false;
            String where = "";
            for (String k : props) {
                String v = prop(k);
                if (isOn(v)) { on = true; where = "propriedade " + k; }
                last.put(k, v);
            }
            for (String f : files) {
                String v = read(f);
                if (isOn(v)) { on = true; where = "arquivo " + f; }
                last.put(f, v);
            }
            if (on) source = where;
            if (on != reverse) {
                reverse = on;
                final boolean now = on;
                main.post(new Runnable() {
                    @Override public void run() { changed(now); }
                });
            }
            try { Thread.sleep(STEP_MS); } catch (InterruptedException e) { threadOn = false; return; }
        }
    }

    /** Conta as vezes que a ré entrou (para a tela saber que é uma ré nova). */
    static volatile int episode;

    private static void changed(boolean on) {
        if (on) {
            episode++;
            ManobraLog.start(source);
        } else {
            ManobraLog.add("ré desengatada");
        }
        Listener[] ls;
        synchronized (ReverseWatch.class) { ls = listeners.toArray(new Listener[0]); }
        if (on) ManobraLog.add(ls.length > 0 ? "tela de manobra estava aberta" : "tela de manobra estava fechada");
        for (Listener l : ls) l.onReverse(on);
        if (on && ls.length == 0 && new Prefs(app).manobraAuto()) {
            if (!canPopUp(app)) {
                ManobraLog.add("não abri: falta liberar \"Sobrepor a outros apps\"");
                return;
            }
            ManobraLog.add("abrindo a tela de manobra");
            bringUp(app);
        }
    }

    static void bringUp(android.content.Context c) {
        Intent i = new Intent(c, ManobraActivity.class);
        i.putExtra(ManobraActivity.EXTRA_AUTO, true);
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT);
        try { c.startActivity(i); } catch (RuntimeException e) { ManobraLog.add("o Android não deixou abrir: " + e.getClass().getSimpleName()); }
    }

    /** No Android 10 um app só abre uma tela sozinho com "Sobrepor a outros apps" liberado. */
    static boolean canPopUp(Context c) {
        return Build.VERSION.SDK_INT < 23 || Settings.canDrawOverlays(c);
    }

    static boolean isOn(String v) {
        if (v == null) return false;
        String s = v.trim().toLowerCase(Locale.ROOT);
        return s.equals("1") || s.equals("true") || s.equals("on") || s.equals("yes") || s.equals("reverse");
    }

    static boolean looksLikeReverse(String name) {
        String n = name.toLowerCase(Locale.ROOT);
        return n.contains("revers") || n.contains("backcar") || n.contains("back_car") || n.contains("back.car")
                || n.contains("backing");
    }

    private static void discover() {
        try {
            Process p = Runtime.getRuntime().exec("getprop");
            BufferedReader r = new BufferedReader(new InputStreamReader(p.getInputStream()));
            String line;
            while ((line = r.readLine()) != null) {
                int a = line.indexOf("]: [");
                if (!line.startsWith("[") || a < 0) continue;
                String k = line.substring(1, a);
                if (looksLikeReverse(k) && !k.startsWith("ro.") && props.size() < 20) props.add(k);
            }
            r.close();
            p.destroy();
        } catch (Exception ignored) {}
        String[] roots = {"/sys/class", "/sys/devices/platform", "/sys/kernel", "/proc/driver"};
        for (String root : roots) walk(new File(root), 0);
        discovered = true;
    }

    private static void walk(File d, int depth) {
        if (files.size() >= 20 || depth > 3) return;
        File[] list = d.listFiles();
        if (list == null) return;
        for (File f : list) {
            String n = f.getName();
            if (looksLikeReverse(n)) {
                if (f.isFile() && f.canRead()) files.add(f.getPath());
                else if (f.isDirectory()) {
                    File[] in = f.listFiles();
                    if (in != null) for (File g : in) {
                        String gn = g.getName().toLowerCase(Locale.ROOT);
                        if (g.isFile() && g.canRead() && files.size() < 20
                                && (gn.contains("state") || gn.contains("status") || gn.contains("value")
                                || looksLikeReverse(gn))) files.add(g.getPath());
                    }
                }
            } else if (f.isDirectory() && depth < 3 && !n.startsWith(".") && !"subsystem".equals(n)
                    && !"driver".equals(n)) {
                walk(f, depth + 1);
            }
        }
    }

    private static Method get;

    private static String prop(String key) {
        try {
            if (get == null) get = Class.forName("android.os.SystemProperties").getMethod("get", String.class);
            return (String) get.invoke(null, key);
        } catch (Exception e) {
            return null;
        }
    }

    private static String read(String path) {
        try {
            BufferedReader r = new BufferedReader(new FileReader(path));
            char[] b = new char[16];
            int n = r.read(b);
            r.close();
            return n <= 0 ? "" : new String(b, 0, n).trim();
        } catch (Exception e) {
            return null;
        }
    }
}
