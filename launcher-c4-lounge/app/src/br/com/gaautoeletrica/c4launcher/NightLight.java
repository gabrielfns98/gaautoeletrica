package br.com.gaautoeletrica.c4launcher;

import android.content.ContentResolver;
import android.content.Context;
import android.os.Build;
import android.provider.Settings;

/**
 * Brilho à noite: baixa o brilho da central quando o sol se põe e devolve o brilho do dia
 * quando ele nasce. Só mexe nas viradas (dia → noite, noite → dia): se você ajustar o
 * brilho na mão no meio da noite, ele respeita até amanhecer.
 */
final class NightLight {
    private NightLight() {}

    static final int[] LEVELS = {0, 10, 20, 35, 50};

    static boolean canWrite(Context c) {
        return Build.VERSION.SDK_INT < 23 || Settings.System.canWrite(c);
    }

    /** Confere se virou dia/noite e ajusta. Chamado pela tela inicial (a cada minuto) e pelo serviço do OBD2. */
    static void apply(Context c) {
        Prefs p = new Prefs(c);
        int level = p.nightLevel();
        boolean active = p.nightActive();
        if (!canWrite(c)) return;
        if (level <= 0) {
            if (active) restoreDay(c, p);
            return;
        }
        double[] ll = p.lastLocation();
        boolean night = Sun.isNight(System.currentTimeMillis(), ll[0], ll[1]);
        if (night == active) return;
        if (night) {
            ContentResolver cr = c.getContentResolver();
            try {
                p.setDayBrightness(Settings.System.getInt(cr, Settings.System.SCREEN_BRIGHTNESS, 200),
                        Settings.System.getInt(cr, Settings.System.SCREEN_BRIGHTNESS_MODE, 0));
                Settings.System.putInt(cr, Settings.System.SCREEN_BRIGHTNESS_MODE, Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL);
                Settings.System.putInt(cr, Settings.System.SCREEN_BRIGHTNESS, toRaw(level));
                p.setNightActive(true);
            } catch (RuntimeException ignored) {
            }
        } else {
            restoreDay(c, p);
        }
    }

    /** O usuário trocou o nível: se já é noite, aplica na hora. */
    static void levelChanged(Context c) {
        Prefs p = new Prefs(c);
        if (p.nightActive() && p.nightLevel() > 0 && canWrite(c)) {
            try {
                Settings.System.putInt(c.getContentResolver(), Settings.System.SCREEN_BRIGHTNESS, toRaw(p.nightLevel()));
            } catch (RuntimeException ignored) {}
        }
        apply(c);
    }

    private static void restoreDay(Context c, Prefs p) {
        int[] day = p.dayBrightness();
        try {
            ContentResolver cr = c.getContentResolver();
            if (day[0] >= 0) Settings.System.putInt(cr, Settings.System.SCREEN_BRIGHTNESS, day[0]);
            if (day[1] >= 0) Settings.System.putInt(cr, Settings.System.SCREEN_BRIGHTNESS_MODE, day[1]);
        } catch (RuntimeException ignored) {
        }
        p.setNightActive(false);
    }

    static int toRaw(int pct) { return Math.max(5, Math.min(255, Math.round(pct * 255 / 100f))); }

    static boolean isNightNow(Context c) {
        double[] ll = new Prefs(c).lastLocation();
        return Sun.isNight(System.currentTimeMillis(), ll[0], ll[1]);
    }
}
