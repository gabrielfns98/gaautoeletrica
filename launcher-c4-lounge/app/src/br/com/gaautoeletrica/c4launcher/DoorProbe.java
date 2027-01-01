package br.com.gaautoeletrica.c4launcher;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.io.InputStreamReader;
import java.lang.reflect.Method;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Teste da porta: grava por até 2 minutos o que muda na central (propriedades do sistema,
 * ajustes do Android, arquivos do kernel, tabelas dos apps do CAN e avisos de outros apps)
 * enquanto a pessoa abre e fecha a porta. Só lê: não manda nada para o carro nem para a central.
 *
 * O OBD2 do C4 não informa a porta. Quem sabe é o módulo CAN ligado na central, e cada central
 * passa isso de um jeito. O que for e voltar junto com a porta vira o aviso de "Porta aberta"
 * da tela inicial ({@link DoorWatch}); se nada mudar, o relatório mostra os textos de porta que
 * os apps da central usam, para descobrir o caminho de longe.
 */
final class DoorProbe {
    private DoorProbe() {}

    static final long DURATION_MS = 120_000;
    private static final long STEP_MS = 400;
    private static final int MAX_APPS = 24, MAX_EVENTS = 300, MAX_ACTIONS = 300, LOG_PER_KEY = 8, MAX_URIS = 20;
    /** Tempo máximo procurando nos apps antes de começar a gravar. */
    private static final long SCAN_MS = 30_000;

    /** Apps da central que podem cuidar do CAN (a tela inicial original também entra: é ela que desenha as portas). */
    private static final Pattern APP = Pattern.compile(
            "(?i).*(canbus|\\.can\\b|\\.can\\.|can_|carinfo|\\.car\\b|\\.car\\.|vehicle|mcu|\\.tw\\.|\\.ts\\.|topway|syu|fyt|door).*");
    /** Textos com "door" (sem "outdoor"/"indoor"). */
    static final Pattern DOOR = Pattern.compile("(?i)(?!.*(outdoor|indoor)).*door.*");
    /** Cara de nome de aviso (ação de broadcast): com pontos e sem barras. */
    static final Pattern ACTION = Pattern.compile("[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z0-9_]+){2,}");
    /** Avisos de CAN/carro sem "door" no nome que vale ouvir (a porta pode vir dentro deles). */
    static final Pattern CAN_ACTION = Pattern.compile(
            "(?i)(?=.*(can|car|mcu|vehicle|\\.tw\\.|\\.ts\\.))(?=.*(action|intent|broadcast|notify|update|change|status|state|info|data)).*");
    /** Nunca mostrar (a pessoa pode tirar foto e postar). */
    private static final Pattern PRIVATE = Pattern.compile(
            "(?i).*(imei|serial|meid|iccid|imsi|mac_|_mac|\\.mac|macaddr|bt\\.addr|bdaddr|bluetooth_address|bluetooth_name|"
            + "device_name|android_id|wifi|ssid|password|passwd|token|account|phone|location|gps|name|addr|email|owner|"
            + "plate|placa).*");
    /** Avisos com nome de porta que algumas centrais usam (palpites; não custa ouvir). */
    private static final String[] GUESSES = {
            "com.tw.canbus.door", "com.tw.door", "com.tw.canbus.action.DOOR", "com.ts.canbus.door",
            "com.syu.canbus.door", "android.intent.action.DOOR", "com.android.car.door", "com.car.door",
            "com.canbus.door", "android.canbus.door", "com.hzbhd.canbus.door", "com.nwd.canbus.door",
    };

    private static volatile boolean running, ready;
    /** Cada teste tem um número; a thread de um teste cancelado vê que não é mais a dela e para. */
    private static volatile int gen;
    private static long startedAt, readyAt, endedAt;
    private static final List<String> events = new ArrayList<>();
    private static Toggles toggles = new Toggles();
    private static final Map<String, List<String>> doorTexts = new LinkedHashMap<>();
    /** Avisos sem dados: quantas vezes chegaram (só no thread principal). */
    private static final Map<String, Integer> bare = new java.util.HashMap<>();
    private static volatile List<String> files = new ArrayList<>();
    /** Tabelas (content://) dos apps do CAN e como foi a leitura de cada uma. */
    private static final Map<String, String> uris = new LinkedHashMap<>();
    private static final Map<String, Integer> uriFails = new java.util.HashMap<>();
    /** Resposta da pessoa: a própria central mostra aviso de porta? ("sim", "não", "não reparou"). */
    static volatile String centralShows = "";
    /** Acessibilidade no começo do teste (o launcher via a tela da central?). */
    private static volatile String screen = "";
    private static volatile String info = "", scanned = "", error = "";
    private static int listening;
    private static BroadcastReceiver receiver;

    static boolean running() { return running; }

    static boolean hasResult() { return startedAt > 0 && !running; }

    static synchronized void start(Context ctx) {
        if (running) return;
        final Context app = ctx.getApplicationContext();
        running = true;
        ready = false;
        startedAt = System.currentTimeMillis();
        readyAt = endedAt = 0;
        events.clear();
        toggles = new Toggles();
        doorTexts.clear();
        bare.clear();
        uris.clear();
        uriFails.clear();
        centralShows = "";
        info = scanned = error = "";
        listening = 0;
        screen = DoorScreen.on() ? "ligada" : DoorScreen.enabled(app) ? "liberada, mas a central não ligou" : "desligada";
        DoorScreen.begin(); // com a acessibilidade liberada, olha também o aviso que a central mostra
        final int my = ++gen;
        new Thread(new Runnable() {
            @Override public void run() {
                try {
                    record(app, my);
                } catch (Throwable t) {
                    error = t.getClass().getSimpleName() + ": " + t.getMessage();
                } finally {
                    synchronized (DoorProbe.class) {
                        if (gen == my) stop(app);
                    }
                }
            }
        }, "door-probe").start();
    }

    private static boolean alive(int my) { return running && gen == my; }

    private static void record(Context app, int my) {
        // 1. Procura nos apps da central os nomes de porta e de avisos do CAN (uns segundos).
        Set<String> doorActions = new LinkedHashSet<>(), canActions = new LinkedHashSet<>();
        scanApps(app, doorActions, canActions, my);
        Set<String> actions = new LinkedHashSet<>();
        for (String g : GUESSES) actions.add(g);
        actions.addAll(doorActions); // os de porta primeiro: se passar do limite, sobram os outros
        actions.addAll(canActions);
        info = headUnitInfo();
        files = findFiles();
        synchronized (DoorProbe.class) {
            if (!alive(my)) return;
            listen(app, actions);
        }
        // 2. Como tudo está com as portas fechadas, para comparar.
        Map<String, String> last = snapshot(app);
        synchronized (DoorProbe.class) {
            if (!alive(my)) return;
            for (Map.Entry<String, String> e : last.entrySet()) toggles.base(e.getKey(), e.getValue());
            readyAt = System.currentTimeMillis();
            ready = true;
        }
        // 3. Grava o que muda enquanto a pessoa abre e fecha a porta.
        while (alive(my) && System.currentTimeMillis() - readyAt < DURATION_MS) {
            try { Thread.sleep(STEP_MS); } catch (InterruptedException e) { break; }
            Map<String, String> now = snapshot(app);
            if (!alive(my)) break;
            for (Map.Entry<String, String> e : now.entrySet()) seen(e.getKey(), e.getValue());
            for (String k : last.keySet()) if (!now.containsKey(k)) seen(k, null);
            last = now;
        }
    }

    static synchronized void stop(Context ctx) {
        if (!running) return;
        running = false;
        endedAt = System.currentTimeMillis();
        DoorScreen.end();
        if (receiver != null) {
            try { ctx.getApplicationContext().unregisterReceiver(receiver); } catch (RuntimeException ignored) {}
            receiver = null;
        }
    }

    static List<Toggles.Item> candidates() { return toggles.candidates(); }

    /** "prop persist.x.door: 0 ⇄ 1  (6 vezes)". */
    static String describe(Toggles.Item it) {
        StringBuilder b = new StringBuilder(it.key).append(": ");
        // Antes do primeiro aviso (ou da janela aparecer) não há valor: não é "(nada)" de verdade.
        boolean aviso = it.key.startsWith("aviso ") || it.key.startsWith(ScreenFeatures.PREFIX);
        String sep = "";
        for (String v : it.values) {
            if (aviso && Toggles.NADA.equals(v)) continue;
            b.append(sep).append(cut(v, 16));
            sep = " ⇄ ";
        }
        return b.append("  (").append(it.changes).append(it.changes == 1 ? " vez)" : " vezes)").toString();
    }

    private static void seen(String key, String value) {
        if (PRIVATE.matcher(key).matches()) return;
        String old = toggles.see(key, value);
        if (old == null) return;
        // O que muda o tempo todo (rotação, relógio) encheria a lista e esconderia a porta.
        int n = toggles.changes(key);
        if (n <= LOG_PER_KEY) log(key + ": " + cut(old, 24) + " → " + cut(Toggles.norm(value), 24));
        else if (n == LOG_PER_KEY + 1) log(key + ": muda o tempo todo (parei de anotar)");
    }

    private static synchronized void log(String s) {
        if (events.size() >= MAX_EVENTS) return;
        long base = readyAt > 0 ? readyAt : startedAt;
        String t = new SimpleDateFormat("mm:ss", Locale.ROOT).format(new Date(Math.max(0, System.currentTimeMillis() - base)));
        events.add(t + "  " + s);
    }

    /** Ouve os avisos (broadcasts) com nome de porta ou de CAN que os apps da central usam. */
    private static void listen(Context app, Set<String> actions) {
        receiver = new BroadcastReceiver() {
            @Override public void onReceive(Context c, Intent i) {
                try {
                    String a = i.getAction();
                    Bundle e = i.getExtras();
                    if (e == null || e.isEmpty()) {
                        // Sem dados não dá para saber aberta/fechada: só anota que chegou (para o relatório).
                        if (isInitialStickyBroadcast()) return;
                        int n = bare.containsKey(a) ? bare.get(a) + 1 : 1;
                        bare.put(a, n);
                        if (n <= LOG_PER_KEY) log("aviso " + a + " (sem dados)");
                        return;
                    }
                    for (String k : e.keySet()) {
                        String key = "aviso " + a + " · " + k;
                        String v = String.valueOf(e.get(k));
                        if (isInitialStickyBroadcast()) toggles.base(key, v); // como estava antes
                        else seen(key, v);
                    }
                } catch (RuntimeException ignored) {
                    // dado de um app que não dá para abrir aqui
                }
            }
        };
        IntentFilter f = new IntentFilter();
        int n = 0;
        for (String a : actions) {
            if (n++ >= MAX_ACTIONS) break;
            f.addAction(a);
        }
        listening = n;
        try { app.registerReceiver(receiver, f); } catch (RuntimeException ignored) {}
    }

    /**
     * Procura textos de porta (e nomes de avisos do CAN) dentro dos apps da central. Os avisos
     * com "door" no nome vão para {@code doorActions}; os outros do CAN, para {@code canActions}.
     */
    private static void scanApps(Context app, final Set<String> doorActions, final Set<String> canActions, final int my) {
        PackageManager pm = app.getPackageManager();
        Set<String> pkgs = new LinkedHashSet<>(), canFirst = new LinkedHashSet<>(), rest = new LinkedHashSet<>();
        try {
            List<ResolveInfo> homes = pm.queryIntentActivities(
                    new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), 0);
            for (ResolveInfo ri : homes) pkgs.add(ri.activityInfo.packageName); // a tela inicial original desenha as portas
        } catch (RuntimeException ignored) {}
        try {
            for (ApplicationInfo ai : pm.getInstalledApplications(0)) {
                String p = ai.packageName;
                if (p.startsWith("com.google") || p.startsWith("com.android.providers")) continue;
                if (!APP.matcher(p).matches()) continue;
                (p.toLowerCase(Locale.ROOT).contains("can") ? canFirst : rest).add(p);
            }
        } catch (RuntimeException ignored) {}
        pkgs.addAll(canFirst);
        pkgs.addAll(rest);
        pkgs.remove(app.getPackageName());
        // Tabelas que esses apps deixam outros apps lerem.
        int seenPkgs = 0;
        for (String p : pkgs) {
            if (seenPkgs++ >= MAX_APPS * 2) break;
            try {
                android.content.pm.PackageInfo pi = pm.getPackageInfo(p, PackageManager.GET_PROVIDERS);
                if (pi.providers != null) for (android.content.pm.ProviderInfo pr : pi.providers) {
                    if (!pr.exported || pr.authority == null) continue;
                    for (String a : pr.authority.split(";")) {
                        if (DoorContent.allowedAuthority(a)) addUri("content://" + a);
                    }
                }
            } catch (Exception ignored) {}
        }
        final long deadline = System.currentTimeMillis() + SCAN_MS;
        StringBuilder names = new StringBuilder();
        int count = 0;
        for (String p : pkgs) {
            if (!alive(my) || count >= MAX_APPS || System.currentTimeMillis() > deadline) break;
            ApplicationInfo ai;
            try { ai = pm.getApplicationInfo(p, 0); } catch (Exception e) { continue; }
            if (ai.sourceDir == null || !new File(ai.sourceDir).canRead()) continue;
            count++;
            names.append(names.length() == 0 ? "" : ", ").append(p);
            final List<String> door = new ArrayList<>();
            DexStrings.Sink sink = new DexStrings.Sink() {
                int n;
                @Override public boolean take(String s) {
                    if ((++n & 1023) == 0 && (!alive(my) || System.currentTimeMillis() > deadline)) return false;
                    if (s.startsWith("content://") && DoorContent.wantedUri(s)) addUri(s);
                    boolean isDoor = hasDoor(s) && DOOR.matcher(s).matches();
                    if (isDoor && door.size() < 25 && !PRIVATE.matcher(s).matches()) door.add(s);
                    if (s.indexOf('.') > 0 && s.indexOf('/') < 0 && ACTION.matcher(s).matches()) {
                        if (isDoor) { if (doorActions.size() < MAX_ACTIONS / 2) doorActions.add(s); }
                        else if (canActions.size() < MAX_ACTIONS && CAN_ACTION.matcher(s).matches()) canActions.add(s);
                    }
                    return true;
                }
            };
            DexStrings.scanApp(ai.sourceDir, sink);
            if (android.os.Build.VERSION.SDK_INT >= 21 && ai.splitSourceDirs != null) {
                for (String split : ai.splitSourceDirs) DexStrings.scanApp(split, sink);
            }
            if (!door.isEmpty()) synchronized (DoorProbe.class) { doorTexts.put(p, door); }
        }
        scanned = names.toString();
    }

    private static synchronized void addUri(String u) {
        if (uris.size() < MAX_URIS && !uris.containsKey(u)) uris.put(u, "achada");
    }

    /** "door" em qualquer caixa, sem criar texto novo (são centenas de milhares de textos por app). */
    static boolean hasDoor(String s) {
        for (int i = 0, n = s.length() - 3; i < n; i++) {
            char c = s.charAt(i);
            if ((c == 'd' || c == 'D') && (s.charAt(i + 1) | 0x20) == 'o' && (s.charAt(i + 2) | 0x20) == 'o'
                    && (s.charAt(i + 3) | 0x20) == 'r') return true;
        }
        return false;
    }

    /** Classes e serviços da central que costumam falar com o módulo CAN (só olha se existem). */
    private static String headUnitInfo() {
        StringBuilder b = new StringBuilder();
        String[] classes = {"android.tw.john.TWUtil", "android.microntek.CarManager", "com.syu.ipc.IRemoteToolkit"};
        for (String cls : classes) {
            try {
                Class<?> c = Class.forName(cls, false, DoorProbe.class.getClassLoader());
                b.append("classe ").append(cls).append(" existe:");
                int n = 0;
                for (Method m : c.getDeclaredMethods()) {
                    if (n++ >= 14) break;
                    b.append(' ').append(m.getName());
                }
                b.append('\n');
            } catch (Throwable ignored) {
                // não tem
            }
        }
        try {
            Class<?> sm = Class.forName("android.os.ServiceManager");
            String[] list = (String[]) sm.getMethod("listServices").invoke(null);
            Pattern want = Pattern.compile("(?i).*(can|car|mcu|vehicle|door|\\btw|tw_|topway|syu|fyt|ts_).*");
            int n = 0;
            if (list != null) for (String s : list) {
                if (s == null || !want.matcher(s).matches() || PRIVATE.matcher(s).matches()) continue;
                if (n++ >= 30) break;
                b.append("serviço ").append(s).append('\n');
            }
        } catch (Throwable ignored) {
            // a central não deixa listar
        }
        return b.toString();
    }

    /** Propriedades do sistema, ajustes do Android e arquivos com nome de porta. */
    private static Map<String, String> snapshot(Context app) {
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
        for (String table : new String[]{"system", "global", "secure"}) settings(app, table, m);
        for (String f : files) {
            String v = readSmall(f);
            if (v != null) m.put("arquivo " + f, v);
        }
        List<String> list;
        synchronized (DoorProbe.class) { list = new ArrayList<>(uris.keySet()); }
        for (String u : list) {
            synchronized (DoorProbe.class) {
                Integer f = uriFails.get(u);
                if (f != null && f >= 2) continue; // não abre: para de tentar
            }
            String status;
            int fail = 0;
            try {
                int rows = readTable(app, u, m);
                if (rows == -2) {
                    status = "grande demais, pulei";
                    fail = 99;
                } else if (rows < 0) {
                    status = "o app não devolveu nada";
                    fail = 1;
                } else {
                    status = "lida, " + rows + (rows == 1 ? " linha" : " linhas");
                }
            } catch (RuntimeException e) {
                status = "não abre (" + e.getClass().getSimpleName() + ")";
                fail = 1;
            }
            synchronized (DoorProbe.class) {
                uris.put(u, status);
                if (fail > 0) {
                    Integer f = uriFails.get(u);
                    uriFails.put(u, (f == null ? 0 : f) + fail);
                }
            }
        }
        DoorScreen.snapshot(m); // janelas dos apps da central na tela (com a acessibilidade liberada)
        return m;
    }

    private static void settings(Context app, String table, Map<String, String> m) {
        Cursor c = null;
        try {
            c = app.getContentResolver().query(Uri.parse("content://settings/" + table),
                    new String[]{"name", "value"}, null, null, null);
            if (c != null) while (c.moveToNext()) {
                String k = c.getString(0);
                if (k != null) m.put("ajuste " + table + " " + k, c.getString(1));
            }
        } catch (RuntimeException ignored) {
        } finally {
            if (c != null) c.close();
        }
    }

    /**
     * Lê uma tabela de um app do CAN (até {@link DoorContent#MAX_ROWS} linhas) para {@code into}.
     * Devolve quantas linhas leu; -1 se o app não devolveu nada; -2 se a tabela é grande demais
     * (lista de carros, rádios...: não é o estado do carro). Lança a exceção do app quando ele não
     * deixa ler. Só lê.
     */
    static int readTable(Context ctx, String uri, Map<String, String> into) {
        Cursor c = ctx.getContentResolver().query(Uri.parse(uri), null, null, null, null);
        if (c == null) return -1;
        try {
            if (c.getCount() > DoorContent.MAX_TABLE) return -2;
            String[] cols = c.getColumnNames();
            int label = DoorContent.labelColumn(cols);
            int row = 0;
            while (row < DoorContent.MAX_ROWS && c.moveToNext()) {
                String name = DoorContent.rowName(label >= 0 ? cell(c, label) : null, row);
                for (int i = 0; i < cols.length && i < DoorContent.MAX_COLS; i++) {
                    if (i != label) into.put(DoorContent.key(uri, name, cols[i]), cell(c, i));
                }
                row++;
            }
            return row;
        } finally {
            c.close();
        }
    }

    private static String cell(Cursor c, int i) {
        try {
            if (c.getType(i) == Cursor.FIELD_TYPE_BLOB) {
                byte[] b = c.getBlob(i);
                if (b == null) return null;
                StringBuilder s = new StringBuilder("0x");
                for (int k = 0; k < b.length && k < 16; k++) s.append(String.format(Locale.ROOT, "%02x", b[k]));
                return s.toString();
            }
            return DoorContent.clean(c.getString(i), DoorContent.MAX_VALUE);
        } catch (RuntimeException e) {
            return null;
        }
    }

    /** Procura uma vez, até 3 níveis, arquivos com nome de porta em /sys e /proc. */
    private static List<String> findFiles() {
        List<String> found = new ArrayList<>();
        for (String r : new String[]{"/sys/class", "/sys/devices/platform", "/sys/kernel", "/proc/driver"}) walk(new File(r), 0, found);
        return found;
    }

    private static void walk(File d, int depth, List<String> found) {
        if (found.size() > 30 || depth > 3) return;
        File[] list = d.listFiles();
        if (list == null) return;
        for (File f : list) {
            String n = f.getName().toLowerCase(Locale.ROOT);
            boolean hit = n.contains("door");
            if (hit && f.isFile() && f.canRead()) found.add(f.getPath());
            else if (hit && f.isDirectory()) {
                File[] in = f.listFiles();
                if (in != null) for (File g : in) if (g.isFile() && g.canRead() && found.size() <= 30) found.add(g.getPath());
            } else if (f.isDirectory() && depth < 3 && !n.startsWith(".") && !"subsystem".equals(n) && !"driver".equals(n)) {
                walk(f, depth + 1, found);
            }
        }
    }

    static String readSmall(String path) {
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

    private static String cut(String s, int max) {
        if (s == null) return Toggles.NADA;
        return s.length() > max ? s.substring(0, max) + "…" : s;
    }

    private static final String SAVED = "teste_porta.txt";

    /** Guarda o relatório do último teste: a central desliga com o carro e a memória se perde. */
    static void save(Context ctx) {
        String text = "Teste de " + new SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.ROOT).format(new Date(startedAt))
                + "\n" + report();
        try {
            java.io.Writer w = new java.io.OutputStreamWriter(
                    new java.io.FileOutputStream(new File(ctx.getFilesDir(), SAVED)), "UTF-8");
            w.write(text);
            w.close();
        } catch (Exception ignored) {
            // sem espaço: fica só na memória
        }
    }

    /** O relatório guardado do último teste; null se nunca fez. */
    static String saved(Context ctx) {
        File f = new File(ctx.getFilesDir(), SAVED);
        if (!f.isFile()) return null;
        try {
            java.io.Reader r = new java.io.InputStreamReader(new java.io.FileInputStream(f), "UTF-8");
            StringBuilder b = new StringBuilder();
            char[] buf = new char[4096];
            int n;
            while ((n = r.read(buf)) > 0 && b.length() < 300_000) b.append(buf, 0, n);
            r.close();
            return b.toString();
        } catch (Exception e) {
            return null;
        }
    }

    /** Enquanto grava: o que fazer agora e as últimas mudanças. */
    static synchronized String live() {
        StringBuilder b = new StringBuilder();
        if (running && !ready) {
            return "Preparando: procurando nos apps da central (uns segundos).\n\nAinda não abra a porta.";
        }
        long s = readyAt > 0 ? ((endedAt > 0 ? endedAt : System.currentTimeMillis()) - readyAt) / 1000 : 0;
        if (running) {
            b.append("PODE ABRIR. Abra a porta do motorista, espere 3 segundos e feche. Faça 3 vezes.\n");
            b.append("Gravando: ").append(s).append(" s de ").append(DURATION_MS / 1000).append(".\n");
            b.append(DoorScreen.on() ? "Olhando também a tela da central.\n\n" : "\n");
        } else {
            b.append("Terminou (").append(s).append(" s). Toque em PRONTO.\n\n");
        }
        List<Toggles.Item> c = toggles.candidates();
        b.append("Mudaram: ").append(toggles.changed()).append("  ·  foram e voltaram: ").append(c.size()).append('\n');
        for (int i = 0; i < c.size() && i < 4; i++) b.append("  ").append(describe(c.get(i))).append('\n');
        b.append('\n');
        for (int i = Math.max(0, events.size() - 5); i < events.size(); i++) b.append(events.get(i)).append('\n');
        return b.toString();
    }

    /** Texto para mostrar (e a pessoa fotografar). */
    static synchronized String report() {
        StringBuilder b = new StringBuilder();
        long end = endedAt > 0 ? endedAt : System.currentTimeMillis();
        b.append("Central: ").append(android.os.Build.MANUFACTURER).append(' ').append(android.os.Build.MODEL)
                .append(" · Android ").append(android.os.Build.VERSION.RELEASE).append('\n');
        b.append("A própria central mostra aviso de porta: ")
                .append(centralShows.isEmpty() ? "(não respondido)" : centralShows).append('\n');
        b.append("Gravou ").append(readyAt > 0 ? (end - readyAt) / 1000 : 0).append(" s, ouvindo ")
                .append(listening).append(" avisos e ").append(uris.size()).append(" tabelas.\n\n");
        b.append("FORAM E VOLTARAM (candidatos a porta):\n");
        List<Toggles.Item> c = toggles.candidates();
        if (c.isEmpty()) b.append("(nenhum)\n");
        for (int i = 0; i < c.size() && i < 15; i++) b.append(describe(c.get(i))).append('\n');
        b.append("\nO QUE MUDOU (tempo desde o início):\n");
        if (events.isEmpty()) b.append("(nada mudou)\n");
        for (String e : events) b.append(e).append('\n');
        b.append("\nTEXTOS DE PORTA NOS APPS DA CENTRAL:\n");
        if (doorTexts.isEmpty()) b.append("(nenhum)\n");
        for (Map.Entry<String, List<String>> e : doorTexts.entrySet()) {
            b.append("• ").append(e.getKey()).append('\n');
            for (String s : e.getValue()) b.append("    ").append(s).append('\n');
        }
        b.append("\nTELA DA CENTRAL (acessibilidade ").append(screen).append("):\n");
        List<String> wins = DoorScreen.windowsSeen();
        if (wins.isEmpty()) b.append("(nenhuma janela dos apps da central)\n");
        for (String w : wins) b.append("• ").append(w).append('\n');
        for (String l : DoorScreen.log(readyAt > 0 ? readyAt : startedAt)) b.append(l).append('\n');
        b.append("\nTABELAS DOS APPS DO CAN:\n");
        if (uris.isEmpty()) b.append("(nenhuma)\n");
        for (Map.Entry<String, String> e : uris.entrySet()) b.append(e.getKey()).append(" → ").append(e.getValue()).append('\n');
        b.append("\nCENTRAL:\n").append(info.isEmpty() ? "(nada encontrado)\n" : info);
        b.append("\nAPPS OLHADOS: ").append(scanned.isEmpty() ? "(nenhum)" : scanned).append('\n');
        if (!error.isEmpty()) b.append("\nERRO: ").append(error).append('\n');
        return b.toString();
    }
}
