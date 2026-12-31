package br.com.gaautoeletrica.c4launcher;

import android.content.BroadcastReceiver;
import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.HandlerThread;
import android.provider.Settings;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.lang.reflect.Method;

/**
 * Porta aberta na tela inicial ({@link DoorIcon}). Lê na central o sinal que o teste da porta
 * achou ({@link DoorProbe}): uma propriedade do sistema, um ajuste do Android, um arquivo, uma
 * tabela de um app do CAN ou um aviso de outro app; {@link DoorMap} diz qual porta. Só lê, e só
 * com a tela inicial na frente.
 */
final class DoorWatch {
    private DoorWatch() {}

    /** Portas abertas agora ({@link DoorMap}); 0 = tudo fechado. */
    static volatile int doors;
    /** Último valor lido do sinal (para ensinar as outras portas). */
    static volatile String lastValue;
    private static final long STEP_MS = 700;
    private static HandlerThread thread;
    private static volatile Handler handler;
    private static BroadcastReceiver receiver;
    private static Context appCtx;
    private static volatile Runnable listener;
    private static Method getProp;
    private static volatile Prefs prefsRef;

    static boolean configured(Prefs p) { return !p.doorSource().isEmpty(); }

    /** "prop persist.x (porta fechada = 0)". */
    static String describe(Prefs p) { return p.doorSource() + " (porta fechada = " + p.doorClosed() + ")"; }

    static boolean open() { return doors != 0; }

    static void forget(Prefs p) {
        p.setDoor("", "", "");
        set(0);
    }

    /** Começa a ler; {@code changed} roda (em qualquer thread) quando a porta abre ou fecha. */
    static synchronized void start(Context ctx, final Prefs prefs, Runnable changed) {
        stop();
        listener = changed;
        final String src = prefs.doorSource(), closed = prefs.doorClosed();
        prefsRef = prefs;
        lastValue = null;
        if (src.isEmpty()) {
            set(0);
            return;
        }
        final Context app = ctx.getApplicationContext();
        appCtx = app;
        if (src.startsWith("aviso ")) {
            // "aviso AÇÃO · dado": a porta vem num aviso (broadcast) de outro app.
            String body = src.substring(6);
            int sep = body.indexOf(" · ");
            if (sep < 0) return;
            final String action = body.substring(0, sep), extra = body.substring(sep + 3);
            set(0); // o que estava antes de sair da tela inicial já não vale; o próximo aviso diz
            receiver = new BroadcastReceiver() {
                @Override public void onReceive(Context c, Intent i) {
                    try {
                        Bundle e = i.getExtras();
                        if (e == null || !e.containsKey(extra)) return;
                        String v = String.valueOf(e.get(extra));
                        lastValue = v;
                        set(DoorMap.mask(v, closed, prefs.doorMap()));
                    } catch (RuntimeException ignored) {
                        // dado de outro app que não abre aqui
                    }
                }
            };
            try { app.registerReceiver(receiver, new IntentFilter(action)); } catch (RuntimeException ignored) {}
            return;
        }
        thread = new HandlerThread("porta");
        thread.start();
        final Handler h = new Handler(thread.getLooper());
        handler = h;
        h.post(new Runnable() {
            @Override public void run() {
                if (h != handler) return; // parou
                String v = read(app, src);
                lastValue = v;
                set(DoorMap.mask(v, closed, prefs.doorMap()));
                h.postDelayed(this, STEP_MS);
            }
        });
    }

    /** Portas ensinadas mudaram: desenha de novo com o último valor lido, sem esperar o próximo. */
    static void refresh() {
        Prefs p = prefsRef;
        if (p == null || p.doorSource().isEmpty()) return;
        set(DoorMap.mask(lastValue, p.doorClosed(), p.doorMap()));
    }

    static synchronized void stop() {
        Handler h = handler;
        handler = null;
        if (h != null) h.removeCallbacksAndMessages(null);
        if (thread != null) {
            thread.quit();
            thread = null;
        }
        if (receiver != null && appCtx != null) {
            try { appCtx.unregisterReceiver(receiver); } catch (RuntimeException ignored) {}
            receiver = null;
        }
    }

    private static void set(int v) {
        if (doors == v) return;
        doors = v;
        Runnable l = listener;
        if (l != null) l.run();
    }

    /** Valor do sinal agora: lê de novo (propriedade, ajuste, arquivo) ou o último aviso que chegou. */
    static String current(Context ctx, Prefs p) {
        String src = p.doorSource();
        if (src.isEmpty()) return null;
        if (src.startsWith("aviso ")) return lastValue;
        return read(ctx.getApplicationContext(), src);
    }

    /**
     * Valor atual de "prop X", "ajuste system|global|secure X", "arquivo /caminho" ou
     * "conteudo content://... · linha:coluna"; null se não deu para ler.
     */
    static String read(Context app, String key) {
        try {
            if (key.startsWith("prop ")) {
                String v = prop(key.substring(5));
                return v == null ? null : Toggles.norm(v);
            }
            if (key.startsWith("ajuste ")) {
                String rest = key.substring(7);
                int sp = rest.indexOf(' ');
                if (sp < 0) return null;
                String table = rest.substring(0, sp), name = rest.substring(sp + 1);
                ContentResolver cr = app.getContentResolver();
                String v;
                if ("system".equals(table)) v = Settings.System.getString(cr, name);
                else if ("global".equals(table) && Build.VERSION.SDK_INT >= 17) v = Settings.Global.getString(cr, name);
                else v = Settings.Secure.getString(cr, name);
                return Toggles.norm(v);
            }
            if (key.startsWith("arquivo ")) {
                String v = DoorProbe.readSmall(key.substring(8));
                return v == null ? null : Toggles.norm(v);
            }
            if (key.startsWith(DoorContent.PREFIX)) {
                String uri = DoorContent.uriOf(key);
                if (uri == null) return null;
                java.util.Map<String, String> m = new java.util.HashMap<>();
                if (DoorProbe.readTable(app, uri, m) < 0) return null;
                return Toggles.norm(m.get(key)); // linha que sumiu = (nada), como no teste
            }
        } catch (RuntimeException ignored) {
        }
        return null;
    }

    /** Propriedade do sistema (sem abrir um processo a cada leitura, quando a central deixa). */
    private static String prop(String name) {
        try {
            if (getProp == null) getProp = Class.forName("android.os.SystemProperties").getMethod("get", String.class);
            return (String) getProp.invoke(null, name);
        } catch (Throwable t) {
            try {
                Process p = Runtime.getRuntime().exec(new String[]{"getprop", name});
                BufferedReader r = new BufferedReader(new InputStreamReader(p.getInputStream()));
                String line = r.readLine();
                r.close();
                p.destroy();
                return line == null ? "" : line.trim();
            } catch (Exception e) {
                return null;
            }
        }
    }
}
