package br.com.gaautoeletrica.c4launcher;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Textos de dentro dos apps da central, sem rodar nada deles: é onde aparecem os nomes dos
 * avisos e das propriedades que o app de CAN usa para a porta. Lê como o comando "strings":
 * pedaços de letras sem espaço, de 4 a 120, em qualquer arquivo (.dex dentro do APK, ou o
 * .vdex/.odex ao lado, quando a central tirou o código de dentro do APK). Java puro.
 */
final class DexStrings {
    private DexStrings() {}

    static final int MIN = 4, MAX = 120;
    /** Arquivo maior que isso fica de fora (a central é lenta). */
    static final long MAX_FILE = 96L << 20;

    /** Recebe cada texto; devolve false quando já tem o bastante. */
    interface Sink { boolean take(String s); }

    /** Junta em {@code out} os textos que casam com {@code want}, até {@code max}. */
    static Sink collect(final Pattern want, final Set<String> out, final int max) {
        return new Sink() {
            @Override public boolean take(String s) {
                if (out.size() < max && want.matcher(s).matches()) out.add(s);
                return out.size() < max;
            }
        };
    }

    /** Passa para {@code sink} os textos de {@code in}. Devolve false se o sink parou. */
    static boolean scan(InputStream in, Sink sink) throws IOException {
        byte[] buf = new byte[64 * 1024];
        char[] run = new char[MAX + 2];
        int len = 0;
        boolean tooLong = false;
        int n;
        while ((n = in.read(buf)) > 0) {
            for (int i = 0; i < n; i++) {
                int b = buf[i] & 0xFF;
                if (b >= 0x21 && b <= 0x7E) {
                    if (len < run.length) run[len++] = (char) b;
                    else tooLong = true;
                    continue;
                }
                if (!tooLong && !emit(run, len, sink)) return false;
                len = 0;
                tooLong = false;
            }
        }
        return tooLong || emit(run, len, sink);
    }

    static boolean scan(byte[] data, Sink sink) {
        try {
            return scan(new java.io.ByteArrayInputStream(data), sink);
        } catch (IOException e) {
            return true;
        }
    }

    /**
     * No .dex cada texto vem depois do seu tamanho (1 byte, até 127). Se esse byte cai entre
     * as letras (33 a 126), ele gruda na frente: "+com.tw..." com 43 letras depois do "+".
     */
    private static boolean emit(char[] run, int len, Sink sink) {
        int start = 0;
        if (len > 1 && run[0] == len - 1) start = 1;
        int n = len - start;
        if (n < MIN || n > MAX) return true;
        return sink.take(new String(run, start, n));
    }

    /**
     * Textos de um APK (classes.dex, classes2.dex...) e, se o código foi tirado dele, do .vdex
     * ou .odex ao lado (oat/arm64/nome.vdex). Devolve false se o sink parou.
     */
    static boolean scanApp(String apkPath, Sink sink) {
        int dexes = 0;
        ZipFile z = null;
        try {
            z = new ZipFile(apkPath);
            Enumeration<? extends ZipEntry> en = z.entries();
            while (en.hasMoreElements()) {
                ZipEntry e = en.nextElement();
                String name = e.getName();
                if (!name.startsWith("classes") || !name.endsWith(".dex")) continue;
                dexes++;
                if (e.getSize() > MAX_FILE) continue;
                InputStream in = z.getInputStream(e);
                try {
                    if (!scan(in, sink)) return false;
                } finally {
                    in.close();
                }
            }
        } catch (IOException | RuntimeException ignored) {
        } finally {
            if (z != null) try { z.close(); } catch (IOException ignored) {}
        }
        if (dexes > 0) return true;
        for (String f : oatFiles(apkPath)) {
            File file = new File(f);
            if (file.length() > MAX_FILE) continue;
            try {
                InputStream in = new FileInputStream(file);
                try {
                    if (!scan(in, sink)) return false;
                } finally {
                    in.close();
                }
            } catch (IOException | RuntimeException ignored) {
            }
        }
        return true;
    }

    /** "/system/app/Can/Can.apk" → "/system/app/Can/oat/arm64/Can.vdex" (e .odex), os que existirem. */
    static List<String> oatFiles(String apkPath) {
        List<String> out = new ArrayList<>();
        File apk = new File(apkPath);
        File dir = apk.getParentFile();
        String base = apk.getName();
        int dot = base.lastIndexOf('.');
        if (dot > 0) base = base.substring(0, dot);
        File[] archs = dir == null ? null : new File(dir, "oat").listFiles();
        if (archs == null) return out;
        java.util.Arrays.sort(archs);
        for (File a : archs) {
            for (String ext : new String[]{".vdex", ".odex"}) {
                File f = new File(a, base + ext);
                if (f.isFile() && f.canRead()) out.add(f.getPath());
            }
        }
        return out;
    }
}
