package br.com.gaautoeletrica.c4launcher;

import android.app.Notification;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.os.Build;
import android.os.Bundle;
import android.os.Parcelable;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.Locale;

/**
 * Música que toca no celular e chega pelo Bluetooth (Deezer, Spotify... do celular). Quem recebe é
 * o app Bluetooth da central, que nem sempre aparece como player do Android. Lê o que der:
 * o aviso do Android de faixa nova pelo Bluetooth (AVRCP), os avisos "metachanged" que muitos
 * apps de música e de Bluetooth mandam, e a notificação do app Bluetooth da central.
 * Também guarda o que foi visto, para a tela de diagnóstico do cartão de música.
 */
final class BtMusic {
    private BtMusic() {}

    static String pkg, title, artist;
    static Bitmap art;
    static boolean playing;
    static long at;

    private static final String AVRCP = "android.bluetooth.avrcp-controller.profile.action.TRACK_EVENT";
    private static final String AVRCP_META = "android.bluetooth.avrcp-controller.profile.extra.METADATA";
    private static final String AVRCP_PLAY = "android.bluetooth.avrcp-controller.profile.extra.PLAYBACK";
    private static final String[] ACTIONS = {
            AVRCP,
            "com.android.music.metachanged", "com.android.music.playstatechanged",
            "com.android.music.musicservicecommand.metachanged",
            "com.htc.music.metachanged", "com.sec.android.app.music.metachanged",
            "com.miui.player.metachanged", "fm.last.android.metachanged",
    };

    private static boolean registered;
    private static Context app;
    private static final ArrayList<String> seen = new ArrayList<>();

    static void register(Context c) {
        if (registered) return;
        app = c.getApplicationContext();
        IntentFilter f = new IntentFilter();
        for (String a : ACTIONS) f.addAction(a);
        try {
            app.registerReceiver(receiver, f);
            registered = true;
        } catch (RuntimeException ignored) {
        }
    }

    private static final BroadcastReceiver receiver = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            String action = i.getAction();
            String t = null, ar = null;
            Boolean play = null;
            if (AVRCP.equals(action)) {
                if (Build.VERSION.SDK_INT >= 21) {
                    try {
                        Parcelable md = i.getParcelableExtra(AVRCP_META);
                        if (md instanceof android.media.MediaMetadata) {
                            android.media.MediaMetadata m = (android.media.MediaMetadata) md;
                            t = m.getString(android.media.MediaMetadata.METADATA_KEY_TITLE);
                            ar = m.getString(android.media.MediaMetadata.METADATA_KEY_ARTIST);
                        }
                        Parcelable st = i.getParcelableExtra(AVRCP_PLAY);
                        if (st instanceof android.media.session.PlaybackState) {
                            play = ((android.media.session.PlaybackState) st).getState()
                                    == android.media.session.PlaybackState.STATE_PLAYING;
                        }
                    } catch (RuntimeException ignored) {
                    }
                }
                note("Bluetooth (AVRCP)", t);
                set(null, t, ar, null, play);
                return;
            }
            Bundle x = i.getExtras();
            if (x == null) return;
            t = str(x, "track");
            ar = str(x, "artist");
            if (x.containsKey("playing")) play = x.getBoolean("playing");
            String from = str(x, "package");
            note(action + (from == null ? "" : " · " + from), t);
            if (t == null && play == null) return;
            set(from, t, ar, null, play);
        }
    };

    /**
     * Notificação de música sem sessão de player (o app Bluetooth da central costuma ser assim).
     * Só conta o estilo de música do Android ou um app com cara de Bluetooth.
     */
    static void notification(String from, Notification n, Bitmap icon, boolean posted) {
        Bundle x = n.extras;
        if (x == null) return;
        String tpl = x.getString("android.template");
        boolean mediaStyle = tpl != null && tpl.contains("MediaStyle");
        boolean btApp = from.toLowerCase(Locale.ROOT).matches(".*(\\.bt\\b|\\.bt\\.|bluetooth|btmusic|a2dp|bt_music|btphone).*")
                && (n.flags & Notification.FLAG_ONGOING_EVENT) != 0;
        if (!mediaStyle && !btApp) return;
        CharSequence ct = x.getCharSequence(Notification.EXTRA_TITLE);
        CharSequence cx = x.getCharSequence(Notification.EXTRA_TEXT);
        String t = ct == null ? null : ct.toString().trim();
        String ar = cx == null ? null : cx.toString().trim();
        if (posted) note("aviso de " + from, t);
        if (!posted) {
            if (from.equals(pkg)) {
                title = artist = null;
                art = null;
                playing = false;
                publish();
            }
            return;
        }
        if (t == null || t.isEmpty()) return;
        // Aviso de estado do Bluetooth ("Conectado a iPhone"), não de música.
        if (!mediaStyle && t.toLowerCase(Locale.ROOT).matches(".*(conect|connect|bluetooth|pare(ad|ando)|pair|chamada|call|liga[çc]|discando|dial).*")) return;
        set(from, t, ar, icon, mediaStyle ? Boolean.TRUE : null);
    }

    private static void set(String from, String t, String ar, Bitmap icon, Boolean play) {
        if (from != null) pkg = from;
        if (t != null && !t.isEmpty()) {
            if (!t.equals(title)) art = null;
            title = t;
            artist = ar == null || ar.isEmpty() ? null : ar;
        }
        if (icon != null) art = icon;
        if (play != null) playing = play;
        else if (t != null) playing = true; // faixa nova: está tocando
        at = System.currentTimeMillis();
        publish();
    }

    /** Tocando pelo Bluetooth agora (ou parou há pouco, com o nome da faixa ainda na tela). */
    static boolean active() {
        return title != null && (playing || System.currentTimeMillis() - at < 15 * 60000L);
    }

    /** Passa para o cartão de música, se nenhum player do Android estiver tocando. */
    static void publish() {
        if (Build.VERSION.SDK_INT >= 21 && MediaWatch.isRunning()) {
            MediaWatch.refresh(); // ele decide entre os players e esta música
            return;
        }
        if (active()) fill();
        else if (NavState.mediaPkg == null || NavState.mediaPkg.equals(pkg)) clear();
        NavState.changed();
    }

    static void fill() {
        NavState.mediaPkg = pkg;
        NavState.mediaApp = label();
        NavState.mediaTitle = title;
        NavState.mediaArtist = artist;
        NavState.mediaArt = art;
        NavState.mediaPlaying = playing;
        NavState.mediaDuration = NavState.mediaPosition = -1;
        if (pkg != null && playing && app != null) new Prefs(app).setLastMusicPkg(pkg);
    }

    private static void clear() {
        NavState.mediaPkg = null;
        NavState.mediaTitle = NavState.mediaArtist = NavState.mediaApp = null;
        NavState.mediaArt = null;
        NavState.mediaPlaying = false;
        NavState.mediaDuration = NavState.mediaPosition = -1;
    }

    private static String label() {
        if (pkg == null || app == null) return "Bluetooth";
        try {
            PackageManager pm = app.getPackageManager();
            return String.valueOf(pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)));
        } catch (PackageManager.NameNotFoundException | RuntimeException e) {
            return "Bluetooth";
        }
    }

    private static String str(Bundle x, String k) {
        Object o = x.get(k);
        if (o == null) return null;
        String s = o.toString().trim();
        return s.isEmpty() ? null : s;
    }

    /** Registro do que chegou (para a tela de diagnóstico). */
    private static void note(String what, String t) {
        String line = new SimpleDateFormat("HH:mm", Locale.US).format(new Date()) + "  " + what
                + (t == null ? "" : ": " + t);
        synchronized (seen) {
            seen.remove(line);
            seen.add(0, line);
            while (seen.size() > 8) seen.remove(seen.size() - 1);
        }
    }

    static String report() {
        StringBuilder b = new StringBuilder();
        synchronized (seen) {
            for (String s : seen) b.append(s).append('\n');
        }
        return b.length() == 0 ? "nada ainda\n" : b.toString();
    }
}
