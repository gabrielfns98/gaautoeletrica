package br.com.gaautoeletrica.c4launcher;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.LruCache;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.ByteArrayOutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedList;
import java.util.Map;
import java.util.Set;

/**
 * Blocos do mapa do OpenStreetMap: memória, disco (ficam guardados para quando a central
 * estiver sem internet) e download em segundo plano, poucos de cada vez.
 */
final class Tiles {
    static final String USER_AGENT = "C4LoungeLauncher/2.9 (central multimidia; uso pessoal)";
    private static final String URL_FMT = "https://tile.openstreetmap.org/%d/%d/%d.png";
    private static final long DISK_MAX = 80L * 1024 * 1024;
    private static final long REFRESH_AFTER = 30L * 24 * 3600 * 1000; // 30 dias
    private static final int THREADS = 2, QUEUE_MAX = 48;

    private static Tiles instance;

    static synchronized Tiles get(Context c) {
        if (instance == null) instance = new Tiles(c.getApplicationContext());
        return instance;
    }

    private final File dir;
    private final LruCache<String, Bitmap> mem;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final LinkedList<String> queue = new LinkedList<>();
    private final Set<String> busy = new HashSet<>();
    private final Map<String, Long> failedAt = new HashMap<>();
    private final Set<Runnable> listeners = new HashSet<>();
    volatile boolean offline; // último download falhou por falta de rede
    private long lastNotify;

    private Tiles(Context c) {
        dir = new File(c.getCacheDir(), "tiles");
        //noinspection ResultOfMethodCallIgnored
        dir.mkdirs();
        int max = (int) Math.min(32L * 1024 * 1024, Runtime.getRuntime().maxMemory() / 6);
        mem = new LruCache<String, Bitmap>(max) {
            @Override protected int sizeOf(String k, Bitmap b) { return b.getByteCount(); }
        };
        for (int i = 0; i < THREADS; i++) {
            Thread t = new Thread(new Runnable() {
                @Override public void run() { work(); }
            }, "tiles-" + i);
            t.setDaemon(true);
            t.setPriority(Thread.MIN_PRIORITY);
            t.start();
        }
        Thread trim = new Thread(new Runnable() {
            @Override public void run() { trimDisk(); }
        }, "tiles-trim");
        trim.setDaemon(true);
        trim.start();
    }

    void addListener(Runnable r) { synchronized (listeners) { listeners.add(r); } }

    void removeListener(Runnable r) { synchronized (listeners) { listeners.remove(r); } }

    static String key(int z, int x, int y) { return z + "_" + x + "_" + y; }

    /** Só o que já está na memória (não pede nada). */
    Bitmap cached(int z, int x, int y) { return mem.get(key(z, x, y)); }

    /** Bloco pronto, ou null e pede para carregar (do disco ou da internet). */
    Bitmap get(int z, int x, int y) {
        int n = 1 << z;
        if (y < 0 || y >= n) return null;
        x = ((x % n) + n) % n;
        String k = key(z, x, y);
        Bitmap b = mem.get(k);
        if (b != null) return b;
        synchronized (queue) {
            if (busy.contains(k)) return null;
            Long f = failedAt.get(k);
            if (f != null && SystemClock.elapsedRealtime() - f < 20000) return null;
            queue.remove(k);
            queue.addFirst(k); // o mais recente primeiro: é o que está na tela agora
            while (queue.size() > QUEUE_MAX) queue.removeLast();
            queue.notifyAll();
        }
        return null;
    }

    private void work() {
        while (true) {
            String k;
            synchronized (queue) {
                while (queue.isEmpty()) {
                    try { queue.wait(); } catch (InterruptedException e) { return; }
                }
                k = queue.removeFirst();
                busy.add(k);
            }
            boolean ok = false;
            try {
                ok = load(k);
            } catch (Throwable ignored) {
            }
            synchronized (queue) {
                busy.remove(k);
                if (!ok) failedAt.put(k, SystemClock.elapsedRealtime());
                else failedAt.remove(k);
            }
            if (ok) notifyListeners();
        }
    }

    private boolean load(String k) throws Exception {
        File f = new File(dir, k + ".png");
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inPreferredConfig = Bitmap.Config.RGB_565;
        boolean stale = false;
        if (f.exists()) {
            Bitmap b = BitmapFactory.decodeFile(f.getPath(), o);
            if (b != null) {
                mem.put(k, b);
                stale = System.currentTimeMillis() - f.lastModified() > REFRESH_AFTER;
                if (!stale || offline) return true;
            }
        }
        String[] p = k.split("_");
        byte[] data = download(String.format(java.util.Locale.US, URL_FMT,
                Integer.parseInt(p[0]), Integer.parseInt(p[1]), Integer.parseInt(p[2])));
        if (data == null) return stale; // sem rede: fica com o antigo
        Bitmap b = BitmapFactory.decodeByteArray(data, 0, data.length, o);
        if (b == null) return stale;
        mem.put(k, b);
        File tmp = new File(dir, k + ".tmp");
        FileOutputStream out = new FileOutputStream(tmp);
        try { out.write(data); } finally { out.close(); }
        //noinspection ResultOfMethodCallIgnored
        tmp.renameTo(f);
        return true;
    }

    private byte[] download(String url) {
        HttpURLConnection c = null;
        try {
            c = (HttpURLConnection) new URL(url).openConnection();
            c.setConnectTimeout(8000);
            c.setReadTimeout(12000);
            c.setRequestProperty("User-Agent", USER_AGENT);
            if (c.getResponseCode() != 200) {
                offline = false;
                return null;
            }
            InputStream in = c.getInputStream();
            ByteArrayOutputStream bo = new ByteArrayOutputStream(16384);
            byte[] buf = new byte[8192];
            int r;
            while ((r = in.read(buf)) > 0) bo.write(buf, 0, r);
            in.close();
            offline = false;
            return bo.toByteArray();
        } catch (java.io.IOException e) {
            offline = true;
            return null;
        } finally {
            if (c != null) c.disconnect();
        }
    }

    private void notifyListeners() {
        // Junta vários blocos num redesenho só (no máximo ~12 por segundo).
        long now = SystemClock.elapsedRealtime();
        long wait = Math.max(0, 80 - (now - lastNotify));
        lastNotify = now + wait;
        main.postDelayed(new Runnable() {
            @Override public void run() {
                Runnable[] ls;
                synchronized (listeners) { ls = listeners.toArray(new Runnable[0]); }
                for (Runnable l : ls) l.run();
            }
        }, wait);
    }

    /** Apaga os blocos mais antigos quando o cache passa de 80 MB. */
    private void trimDisk() {
        File[] files = dir.listFiles();
        if (files == null) return;
        long total = 0;
        for (File f : files) total += f.length();
        if (total <= DISK_MAX) return;
        Arrays.sort(files, new Comparator<File>() {
            @Override public int compare(File a, File b) { return Long.compare(a.lastModified(), b.lastModified()); }
        });
        for (File f : files) {
            if (total <= DISK_MAX * 0.8) break;
            total -= f.length();
            //noinspection ResultOfMethodCallIgnored
            f.delete();
        }
    }
}
