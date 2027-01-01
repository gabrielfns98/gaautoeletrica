package br.com.gaautoeletrica.c4launcher;

import android.accessibilityservice.AccessibilityService;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.graphics.Rect;
import android.os.Build;
import android.os.Handler;
import android.os.HandlerThread;
import android.provider.Settings;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Porta aberta pelo aviso que a própria central mostra. Algumas centrais desenham a porta sozinhas
 * e não passam o sinal para outros apps; com a acessibilidade liberada pelo usuário, o launcher vê
 * quando esse aviso aparece na tela ({@link ScreenFeatures}) e o teste da porta acha qual janela é.
 * Só olha as janelas dos apps da própria central, nunca texto, e só enquanto o teste da porta ou
 * o marcador (com a tela inicial à vista) precisam. Não clica nem muda nada.
 */
public final class DoorScreen extends AccessibilityService {
    private static volatile DoorScreen instance;
    /** O que aparece agora (só dos apps da central). */
    private static volatile Map<String, String> now = Collections.emptyMap();
    /** Chaves vistas desde o começo do teste: as que sumiram valem 0. */
    private static final Set<String> seen = Collections.synchronizedSet(new LinkedHashSet<String>());
    /** Quem precisa da tela agora ("teste", "marcador"). */
    private static final Set<String> wanted = Collections.synchronizedSet(new HashSet<String>());
    /** Janelas e avisos dos apps da central durante o teste, para o relatório. */
    private static final List<Long> logTimes = new ArrayList<>();
    private static final List<String> logLines = new ArrayList<>();
    private static final Map<String, Integer> logCount = new HashMap<>();
    private static volatile boolean logging;
    private static volatile Runnable changed;

    private static final long STEP_TEST_MS = 500, STEP_MS = 1000, SETTLE_MS = 150;
    /** Janela que avisou que surgiu: se em 0,7 s não estiver na lista do Android, vale 1 por 4 s. */
    private static final long CONFIRM_MS = 700, POPUP_MS = 4000;
    private static final int MAX_NODES = 300, MAX_LOG = 80, LOG_PER_KEY = 4;

    /** Janela que surgiu (aviso do Android), esperando para ver se aparece na lista de janelas. */
    private static final class Popup {
        int windowId = -1;
        long at;
        boolean listed, noted;
        String what = "";
    }

    private final Map<String, Popup> popups = new HashMap<>();
    private HandlerThread thread;
    private volatile Handler bg;

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            Handler h = bg;
            if (instance != DoorScreen.this || h == null || wanted.isEmpty()) return;
            safeScan();
            h.postDelayed(this, wanted.contains("teste") ? STEP_TEST_MS : STEP_MS);
        }
    };
    private final Runnable settle = new Runnable() {
        @Override public void run() {
            if (instance == DoorScreen.this && !wanted.isEmpty()) safeScan();
        }
    };

    /** Acessibilidade liberada e ligada. */
    static boolean on() { return instance != null; }

    /** Liberada nos ajustes (mesmo que a central ainda não tenha ligado o serviço). */
    static boolean enabled(Context ctx) {
        try {
            String list = Settings.Secure.getString(ctx.getContentResolver(), Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
            if (list == null) return false;
            ComponentName me = new ComponentName(ctx, DoorScreen.class);
            for (String s : list.split(":")) {
                ComponentName c = ComponentName.unflattenFromString(s);
                if (me.equals(c)) return true;
            }
        } catch (RuntimeException ignored) {
        }
        return false;
    }

    /** Liga ou desliga a leitura da tela para {@code who}. */
    static void want(String who, boolean on) {
        boolean was = !wanted.isEmpty();
        if (on) wanted.add(who);
        else wanted.remove(who);
        DoorScreen s = instance;
        if (s != null && !was && !wanted.isEmpty()) s.startTicking();
        if (wanted.isEmpty()) now = Collections.emptyMap();
    }

    /** {@code r} roda (em outra thread) quando o que aparece muda. */
    static void onChange(Runnable r) { changed = r; }

    /** Começo do teste da porta: esquece o que viu antes e anota as janelas da central. */
    static void begin() {
        seen.clear();
        synchronized (logLines) {
            logTimes.clear();
            logLines.clear();
            logCount.clear();
        }
        logging = true;
        want("teste", true);
    }

    static void end() {
        logging = false;
        want("teste", false);
    }

    /** Para o teste: tudo que apareceu desde o começo, com o valor de agora (0 = não aparece). */
    static void snapshot(Map<String, String> out) {
        if (instance == null) return;
        Map<String, String> n = now;
        List<String> keys;
        synchronized (seen) { keys = new ArrayList<>(seen); }
        for (String k : keys) {
            String v = n.get(k);
            out.put(k, v == null ? "0" : v);
        }
    }

    /** Janelas dos apps da central vistas no teste. */
    static List<String> windowsSeen() {
        List<String> out = new ArrayList<>();
        synchronized (seen) {
            for (String k : seen) if (ScreenFeatures.isWindow(k)) out.add(k.substring(ScreenFeatures.PREFIX.length()));
        }
        return out;
    }

    /** Valor de uma chave "tela ..." agora; null sem acessibilidade (não dá para ver). */
    static String read(String key) {
        if (instance == null) return null;
        String v = now.get(key);
        return v == null ? "0" : v;
    }

    /** Linhas do relatório: quando cada janela ou aviso da central apareceu. {@code base} = início. */
    static List<String> log(long base) {
        List<String> out = new ArrayList<>();
        synchronized (logLines) {
            for (int i = 0; i < logLines.size(); i++) {
                long t = Math.max(0, logTimes.get(i) - base) / 1000;
                out.add(String.format(Locale.ROOT, "%02d:%02d  %s", t / 60, t % 60, logLines.get(i)));
            }
        }
        return out;
    }

    @Override protected void onServiceConnected() {
        thread = new HandlerThread("tela");
        thread.start();
        bg = new Handler(thread.getLooper());
        instance = this;
        if (!wanted.isEmpty()) startTicking();
    }

    @Override public boolean onUnbind(Intent intent) {
        shutdown();
        return super.onUnbind(intent);
    }

    @Override public void onDestroy() {
        shutdown();
        super.onDestroy();
    }

    private void shutdown() {
        if (instance == this) instance = null;
        Handler h = bg;
        bg = null;
        if (h != null) h.removeCallbacksAndMessages(null);
        if (thread != null) {
            thread.quit();
            thread = null;
        }
        now = Collections.emptyMap();
    }

    @Override public void onInterrupt() {}

    @Override public void onAccessibilityEvent(AccessibilityEvent e) {
        try {
            event(e);
        } catch (RuntimeException ignored) {
            // nada que venha de outro app pode derrubar a tela inicial
        }
    }

    private void event(AccessibilityEvent e) {
        Handler h = bg;
        if (wanted.isEmpty() || e == null || h == null) return;
        if (e.getEventType() == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            CharSequence p = e.getPackageName();
            String pkg = p == null ? null : p.toString();
            if (ScreenFeatures.headUnit(pkg, getPackageName())) {
                String cls = ScreenFeatures.shortClass(e.getClassName());
                String key = ScreenFeatures.popupKey(pkg, e.getClassName());
                synchronized (popups) {
                    Popup w = popups.get(key);
                    if (w == null) {
                        w = new Popup();
                        popups.put(key, w);
                    }
                    w.windowId = Build.VERSION.SDK_INT >= 21 ? e.getWindowId() : -1;
                    w.at = System.currentTimeMillis();
                    w.listed = false;
                    w.noted = false;
                    w.what = pkg + " (" + cls + ")";
                }
                if (logging) note("surgiu " + pkg + " (" + cls + ")");
            }
        }
        h.removeCallbacks(settle);
        h.postDelayed(settle, SETTLE_MS);
    }

    private static void note(String line) {
        synchronized (logLines) {
            Integer n = logCount.get(line);
            int c = n == null ? 1 : n + 1;
            logCount.put(line, c);
            if (c > LOG_PER_KEY || logLines.size() >= MAX_LOG) return;
            logTimes.add(System.currentTimeMillis());
            logLines.add(line);
        }
    }

    private void startTicking() {
        Handler h = bg;
        if (h == null) return;
        h.removeCallbacks(tick);
        h.post(tick);
    }

    /** Uma janela que some no meio da leitura (ou uma central estranha) não derruba o launcher. */
    private void safeScan() {
        try {
            scan();
        } catch (RuntimeException ignored) {
        }
    }

    /**
     * Olha as janelas dos apps da central (na thread "tela"). Não devolve as janelas nem as partes
     * ao Android (recycle): em algumas versões elas vêm da memória dele, e devolver duas vezes
     * derruba o app; o coletor de lixo cuida delas.
     */
    private void scan() {
        if (Build.VERSION.SDK_INT < 21) return;
        Map<String, String> m = new LinkedHashMap<>();
        Map<String, String> about = new HashMap<>();
        Set<String> used = new HashSet<>();
        Set<Integer> ids = new HashSet<>();
        List<AccessibilityWindowInfo> windows;
        try {
            windows = getWindows();
        } catch (RuntimeException ex) {
            windows = null;
        }
        int count = 0;
        if (windows != null) for (AccessibilityWindowInfo w : windows) {
            ids.add(w.getId());
            if (count >= ScreenFeatures.MAX_WINDOWS) continue;
            try {
                AccessibilityNodeInfo root = w.getRoot();
                if (root == null) continue;
                CharSequence p = root.getPackageName();
                String pkg = p == null ? null : p.toString();
                if (!ScreenFeatures.headUnit(pkg, getPackageName())) continue;
                count++;
                CharSequence rc = root.getClassName();
                String label = ScreenFeatures.label(pkg, title(w), root.getViewIdResourceName(),
                        rc == null ? null : rc.toString(), used);
                List<ScreenFeatures.Node> nodes = new ArrayList<>();
                collect(root, nodes);
                ScreenFeatures.window(pkg, label, nodes, m);
                Rect r = new Rect();
                w.getBoundsInScreen(r);
                about.put(ScreenFeatures.PREFIX + pkg + ScreenFeatures.WINDOW + label,
                        type(w.getType()) + ", " + r.width() + "x" + r.height());
            } catch (RuntimeException ignored) {
                // a janela sumiu no meio
            }
        }
        popups(m, ids, windows != null);
        Map<String, String> before = now;
        if (logging) {
            seen.addAll(m.keySet());
            for (String k : m.keySet()) if (!before.containsKey(k) && ScreenFeatures.isWindow(k)) {
                String a = about.get(k);
                note("apareceu " + k.substring(ScreenFeatures.PREFIX.length()) + (a == null ? "" : " (" + a + ")"));
            }
            for (String k : before.keySet()) if (!m.containsKey(k) && ScreenFeatures.isWindow(k)) {
                note("sumiu " + k.substring(ScreenFeatures.PREFIX.length()));
            }
        }
        if (wanted.isEmpty()) return; // parou no meio
        now = m;
        Runnable r = changed;
        if (r != null && !m.equals(before)) r.run();
    }

    /**
     * Janelas que avisaram que surgiram e não estão na lista do Android (aviso que não aceita
     * toque: o Android não deixa olhar nem avisa quando some): valem 1 por uns segundos.
     */
    private void popups(Map<String, String> m, Set<Integer> ids, boolean haveList) {
        long t = System.currentTimeMillis();
        synchronized (popups) {
            for (Iterator<Map.Entry<String, Popup>> it = popups.entrySet().iterator(); it.hasNext(); ) {
                Map.Entry<String, Popup> e = it.next();
                Popup p = e.getValue();
                if (haveList && ids.contains(p.windowId)) p.listed = true; // quem diz é a "janela"
                long age = t - p.at;
                if (age >= CONFIRM_MS + POPUP_MS) {
                    it.remove();
                    continue;
                }
                if (p.listed || age < CONFIRM_MS) continue;
                m.put(e.getKey(), "1");
                if (!p.noted && logging) note("fora da lista de janelas: " + p.what);
                p.noted = true;
            }
        }
    }

    /** As partes com nome (id) da janela, até 300. */
    private static void collect(AccessibilityNodeInfo root, List<ScreenFeatures.Node> out) {
        String rootId = root.getViewIdResourceName();
        if (rootId != null) out.add(new ScreenFeatures.Node(rootId, root.isVisibleToUser()));
        ArrayDeque<AccessibilityNodeInfo> queue = new ArrayDeque<>();
        addChildren(root, queue);
        int n = 0;
        while (!queue.isEmpty() && n++ < MAX_NODES) {
            AccessibilityNodeInfo x = queue.poll();
            String id = x.getViewIdResourceName();
            if (id != null) out.add(new ScreenFeatures.Node(id, x.isVisibleToUser()));
            addChildren(x, queue);
        }
    }

    private static void addChildren(AccessibilityNodeInfo x, ArrayDeque<AccessibilityNodeInfo> queue) {
        for (int i = 0, c = x.getChildCount(); i < c && queue.size() < MAX_NODES; i++) {
            AccessibilityNodeInfo child = x.getChild(i);
            if (child != null) queue.add(child);
        }
    }

    private static String type(int t) {
        switch (t) {
            case AccessibilityWindowInfo.TYPE_APPLICATION: return "app";
            case AccessibilityWindowInfo.TYPE_SYSTEM: return "sistema";
            case AccessibilityWindowInfo.TYPE_INPUT_METHOD: return "teclado";
            default: return "tipo " + t;
        }
    }

    /** Título da janela (Android 7 ou mais novo). */
    private static String title(AccessibilityWindowInfo w) {
        if (Build.VERSION.SDK_INT < 24) return null;
        try {
            Object t = AccessibilityWindowInfo.class.getMethod("getTitle").invoke(w);
            return t == null ? null : t.toString();
        } catch (Exception e) {
            return null;
        }
    }
}
