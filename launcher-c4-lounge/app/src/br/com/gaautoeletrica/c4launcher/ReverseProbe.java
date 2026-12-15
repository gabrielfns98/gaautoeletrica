package br.com.gaautoeletrica.c4launcher;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ApplicationInfo;
import android.content.pm.ComponentInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.ProviderInfo;
import android.os.Bundle;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.io.InputStreamReader;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Teste da ré: grava por até 2 minutos o que muda na central (propriedades do sistema,
 * arquivos do kernel e avisos de outros apps) enquanto a pessoa engata a ré. Só lê; não
 * manda nada para o carro nem para a central. O resultado diz se o launcher consegue saber
 * que a ré foi engatada e ler os sensores de estacionamento que o módulo CAN da central lê.
 */
final class ReverseProbe {
    private ReverseProbe() {}

    static final long DURATION_MS = 120_000;
    private static final long STEP_MS = 400;

    /** Nomes de apps, propriedades e arquivos que podem ter a ver com ré, câmera ou CAN. */
    private static final Pattern KEY = Pattern.compile(
            "(?i).*(revers|backcar|back_car|back\\.car|backing|rear|radar|park|pdc|ccd|avm|cvbs|camera|"
            + "\\bcan\\b|canbus|can_|\\.can|mcu|gear|\\bacc\\b|\\.acc|illum|brake|carinfo|vehicle|syu|fyt|topway|\\.ts\\.|\\.tw\\.).*");
    /** Nunca mostrar (a pessoa pode tirar foto e postar). */
    private static final Pattern PRIVATE = Pattern.compile(
            "(?i).*(imei|serial|meid|iccid|imsi|mac|bt\\.addr|bdaddr|wifi\\.addr|ssid|password|token|account|phone).*");

    /** Avisos que algumas centrais chinesas mandam na ré (palpites; não custa ouvir). */
    private static final String[] ACTIONS = {
            "android.intent.action.REVERSE", "android.intent.action.BACKCAR", "android.intent.action.BACK_CAR",
            "com.android.action.REVERSE", "com.ts.reverse", "com.ts.backcar", "com.tw.reverse",
            "com.syu.ms.reverse", "com.fyt.reverse", "com.android.reverse", "action.reverse.state",
            "com.car.reverse", "com.android.backcar", "android.intent.action.CAMERA_REVERSE",
            "com.nwd.action.ACTION_REVERSE", "com.microntek.reverse", "com.hzbhd.reverse",
    };

    private static volatile boolean running;
    private static long startedAt, endedAt;
    private static final List<String> events = new ArrayList<>();
    private static final Map<String, String> firstSeen = new LinkedHashMap<>();
    private static final Map<String, Integer> changes = new LinkedHashMap<>();
    private static String apps = "";
    private static BroadcastReceiver receiver;

    static boolean running() { return running; }

    static boolean hasResult() { return startedAt > 0 && !running; }

    static synchronized void start(final Context ctx) {
        if (running) return;
        final Context app = ctx.getApplicationContext();
        running = true;
        startedAt = System.currentTimeMillis();
        endedAt = 0;
        events.clear();
        firstSeen.clear();
        changes.clear();
        apps = listApps(app);
        receiver = new BroadcastReceiver() {
            @Override public void onReceive(Context c, Intent i) {
                log("aviso " + i.getAction() + extras(i.getExtras()));
            }
        };
        IntentFilter f = new IntentFilter();
        for (String a : ACTIONS) f.addAction(a);
        try { app.registerReceiver(receiver, f); } catch (RuntimeException ignored) {}
        new Thread(new Runnable() {
            @Override public void run() {
                Map<String, String> last = snapshot();
                synchronized (ReverseProbe.class) { firstSeen.putAll(last); }
                while (running && System.currentTimeMillis() - startedAt < DURATION_MS) {
                    try { Thread.sleep(STEP_MS); } catch (InterruptedException e) { break; }
                    Map<String, String> now = snapshot();
                    for (Map.Entry<String, String> e : now.entrySet()) {
                        String old = last.get(e.getKey());
                        if (old == null || !old.equals(e.getValue())) changed(e.getKey(), old, e.getValue());
                    }
                    for (String k : last.keySet()) if (!now.containsKey(k)) changed(k, last.get(k), null);
                    last = now;
                }
                stop(app);
            }
        }, "reverse-probe").start();
    }

    static synchronized void stop(Context ctx) {
        if (!running) return;
        running = false;
        endedAt = System.currentTimeMillis();
        if (receiver != null) {
            try { ctx.getApplicationContext().unregisterReceiver(receiver); } catch (RuntimeException ignored) {}
            receiver = null;
        }
    }

    private static synchronized void changed(String key, String old, String now) {
        if (PRIVATE.matcher(key).matches()) return;
        Integer n = changes.get(key);
        changes.put(key, n == null ? 1 : n + 1);
        if (events.size() < 300) log(key + ": " + cut(old) + " → " + cut(now));
    }

    private static synchronized void log(String s) {
        String t = new SimpleDateFormat("mm:ss", Locale.ROOT).format(new Date(System.currentTimeMillis() - startedAt));
        if (events.size() < 300) events.add(t + "  " + s);
    }

    /** Propriedades do sistema + arquivos do kernel que parecem ser de ré/câmera. */
    private static Map<String, String> snapshot() {
        Map<String, String> m = new LinkedHashMap<>();
        try {
            Process p = Runtime.getRuntime().exec("getprop");
            BufferedReader r = new BufferedReader(new InputStreamReader(p.getInputStream()));
            String line;
            while ((line = r.readLine()) != null) {
                int a = line.indexOf("]: [");
                if (!line.startsWith("[") || a < 0 || !line.endsWith("]")) continue;
                String k = line.substring(1, a), v = line.substring(a + 4, line.length() - 1);
                // Relógios e contadores mudam sozinhos o tempo todo.
                if (k.contains("time") || k.contains("uptime") || k.startsWith("init.svc_debug")) continue;
                m.put("prop " + k, v);
            }
            r.close();
            p.destroy();
        } catch (Exception ignored) {}
        for (String f : FILES) {
            String v = readSmall(f);
            if (v != null) m.put("arquivo " + f, v);
        }
        return m;
    }

    private static final List<String> FILES = new ArrayList<>();

    /** Procura uma vez, até 3 níveis, arquivos com nome de ré/câmera em /sys. */
    private static void findFiles() {
        FILES.clear();
        String[] roots = {"/sys/class", "/sys/devices/platform", "/sys/kernel", "/proc/driver"};
        for (String r : roots) walk(new File(r), 0);
    }

    private static void walk(File d, int depth) {
        if (FILES.size() > 40 || depth > 3) return;
        File[] list = d.listFiles();
        if (list == null) return;
        for (File f : list) {
            String n = f.getName().toLowerCase(Locale.ROOT);
            boolean hit = n.contains("revers") || n.contains("backcar") || n.contains("back_car") || n.contains("radar")
                    || n.contains("ccd") || n.contains("avm") || n.contains("park");
            if (hit && f.isFile() && f.canRead()) FILES.add(f.getPath());
            else if (hit && f.isDirectory()) {
                File[] in = f.listFiles();
                if (in != null) for (File g : in) if (g.isFile() && g.canRead() && FILES.size() <= 40) FILES.add(g.getPath());
            } else if (f.isDirectory() && depth < 3 && !n.startsWith(".") && !"subsystem".equals(n) && !"driver".equals(n)) {
                walk(f, depth + 1);
            }
        }
    }

    private static String readSmall(String path) {
        try {
            BufferedReader r = new BufferedReader(new FileReader(path));
            char[] b = new char[64];
            int n = r.read(b);
            r.close();
            return n <= 0 ? "" : new String(b, 0, n).trim();
        } catch (Exception e) {
            return null;
        }
    }

    /** Apps da central que podem cuidar de ré, câmera ou CAN, com seus provedores de dados. */
    private static String listApps(Context c) {
        findFiles();
        StringBuilder b = new StringBuilder();
        PackageManager pm = c.getPackageManager();
        List<ApplicationInfo> all;
        try { all = pm.getInstalledApplications(0); } catch (RuntimeException e) { return "(não consegui listar)\n"; }
        for (ApplicationInfo ai : all) {
            String pkg = ai.packageName;
            if (pkg.startsWith("com.google") || pkg.startsWith("com.android.providers")) continue;
            if (!KEY.matcher(pkg).matches()) continue;
            b.append("• ").append(pkg);
            try {
                PackageInfo pi = pm.getPackageInfo(pkg, PackageManager.GET_PROVIDERS | PackageManager.GET_SERVICES
                        | PackageManager.GET_RECEIVERS | PackageManager.GET_ACTIVITIES);
                if (pi.providers != null) for (ProviderInfo p : pi.providers) {
                    if (p.exported) b.append("\n    dados: ").append(p.authority);
                }
                appendComponents(b, "serviço", pi.services, pkg);
                appendComponents(b, "receptor", pi.receivers, pkg);
                appendComponents(b, "tela", pi.activities, pkg);
            } catch (Exception ignored) {}
            b.append('\n');
        }
        if (b.length() == 0) b.append("(nenhum com nome de ré, câmera ou CAN)\n");
        return b.toString();
    }

    private static void appendComponents(StringBuilder b, String what, ComponentInfo[] list, String pkg) {
        if (list == null) return;
        int shown = 0;
        for (ComponentInfo ci : list) {
            if (!ci.exported) continue;
            String n = ci.name.startsWith(pkg) ? ci.name.substring(pkg.length()) : ci.name;
            if (!KEY.matcher(n).matches()) continue;
            if (shown++ >= 6) break;
            b.append("\n    ").append(what).append(": ").append(n);
        }
    }

    private static String extras(Bundle e) {
        if (e == null) return "";
        StringBuilder b = new StringBuilder(" {");
        try {
            for (String k : e.keySet()) {
                if (PRIVATE.matcher(k).matches()) continue;
                b.append(k).append('=').append(cut(String.valueOf(e.get(k)))).append(' ');
            }
        } catch (RuntimeException ignored) {}
        return b.append('}').toString();
    }

    private static String cut(String s) {
        if (s == null) return "(sumiu)";
        return s.length() > 40 ? s.substring(0, 40) + "…" : s;
    }

    /** Texto para mostrar (e a pessoa fotografar). */
    static synchronized String report() {
        StringBuilder b = new StringBuilder();
        long end = endedAt > 0 ? endedAt : System.currentTimeMillis();
        b.append("Gravou ").append((end - startedAt) / 1000).append(" s.\n\n");
        b.append("O QUE MUDOU (tempo desde o início):\n");
        if (events.isEmpty()) b.append("(nada mudou)\n");
        else for (String e : events) b.append(e).append('\n');
        b.append("\nCOISAS DE RÉ/CÂMERA/CAN QUE O APP CONSEGUE LER:\n");
        int n = 0;
        for (Map.Entry<String, String> e : firstSeen.entrySet()) {
            String k = e.getKey();
            if (PRIVATE.matcher(k).matches()) continue;
            if (!k.startsWith("arquivo") && !KEY.matcher(k).matches()) continue;
            if (n++ >= 40) { b.append("…\n"); break; }
            b.append(k).append(" = ").append(cut(e.getValue())).append('\n');
        }
        if (n == 0) b.append("(nenhuma)\n");
        b.append("\nAPPS DA CENTRAL:\n").append(apps);
        return b.toString();
    }
}
