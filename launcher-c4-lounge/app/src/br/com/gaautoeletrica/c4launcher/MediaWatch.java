package br.com.gaautoeletrica.c4launcher;

import android.annotation.TargetApi;
import android.content.Context;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.media.MediaMetadata;
import android.app.Notification;
import android.media.session.MediaController;
import android.media.session.MediaSession;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

import java.util.ArrayList;
import java.util.List;

/**
 * Música tocando em qualquer app (Deezer, Spotify, rádio, YouTube Music...): nome, artista, capa
 * e os botões. Android 5+; precisa do acesso a notificações (NavNotifications).
 * Acompanha todos os players ao mesmo tempo: a lista do sistema e também a notificação de música
 * de cada app (algumas centrais não põem todo player na lista, e só ouvir o player escolhido
 * perdia o Deezer quando ele começava a tocar depois de outro).
 * Classe separada para os Android antigos nem carregarem estas APIs.
 */
@TargetApi(21)
final class MediaWatch {
    private MediaWatch() {}

    private static final class Entry extends MediaPick.Player {
        final MediaController c;
        MediaController.Callback cb;
        /** Está na lista do sistema / tem notificação de música na barra. */
        boolean listed, notified;
        /** Texto e capa da notificação, para quando o app não manda o nome da música na sessão. */
        String nTitle, nText;
        Bitmap nArt;
        Entry(MediaController c) { this.c = c; }
    }

    private static MediaSessionManager msm;
    private static Context app;
    private static boolean running;
    private static final ArrayList<Entry> entries = new ArrayList<>();
    private static Entry current;
    private static final Handler main = new Handler(Looper.getMainLooper());

    private static final MediaSessionManager.OnActiveSessionsChangedListener sessions =
            new MediaSessionManager.OnActiveSessionsChangedListener() {
                @Override public void onActiveSessionsChanged(List<MediaController> list) { sync(list); }
            };

    static boolean watching() { return running && msm != null; }

    static void start(Context c) {
        if (watching()) return; // já acompanhando (a tela inicial também chama, caso o serviço demore)
        app = c.getApplicationContext();
        running = true;
        try {
            msm = (MediaSessionManager) app.getSystemService(Context.MEDIA_SESSION_SERVICE);
            msm.addOnActiveSessionsChangedListener(sessions, NavNotifications.component(app), main);
            sync(msm.getActiveSessions(NavNotifications.component(app)));
        } catch (SecurityException | NullPointerException e) {
            // Sem a lista do sistema ainda dá para seguir pela notificação de música.
            msm = null;
            choose();
        }
    }

    static void stop() {
        if (msm != null) {
            try { msm.removeOnActiveSessionsChangedListener(sessions); } catch (RuntimeException ignored) {}
        }
        msm = null;
        running = false;
        for (Entry e : new ArrayList<>(entries)) drop(e);
        choose();
    }

    /** Notificação de qualquer app que traz a sessão de música (o aviso do Deezer, por exemplo). */
    static void notification(Bundle x, Bitmap art, boolean posted) {
        if (!running || x == null) return;
        Object t;
        try {
            t = x.getParcelable(Notification.EXTRA_MEDIA_SESSION);
        } catch (RuntimeException e) {
            return;
        }
        if (!(t instanceof MediaSession.Token)) return;
        MediaSession.Token token = (MediaSession.Token) t;
        Entry e = find(token);
        if (!posted) {
            if (e == null) return;
            e.notified = false;
            e.nTitle = e.nText = null;
            e.nArt = null;
            if (!e.listed) drop(e); else update(e);
            choose();
            return;
        }
        if (e == null) {
            try {
                e = add(new MediaController(app, token));
            } catch (RuntimeException ex) {
                return;
            }
        }
        e.notified = true;
        e.nTitle = clean(x.getCharSequence(Notification.EXTRA_TITLE));
        e.nText = clean(x.getCharSequence(Notification.EXTRA_TEXT));
        e.nArt = art;
        update(e);
        choose();
    }

    private static void sync(List<MediaController> list) {
        for (Entry e : entries) e.listed = false;
        if (list != null) {
            for (MediaController m : list) {
                Entry e = find(m.getSessionToken());
                if (e == null) e = add(m);
                e.listed = true;
                update(e);
            }
        }
        for (Entry e : new ArrayList<>(entries)) if (!e.listed && !e.notified) drop(e);
        choose();
    }

    private static Entry find(MediaSession.Token t) {
        for (Entry e : entries) if (e.c.getSessionToken().equals(t)) return e;
        return null;
    }

    private static Entry add(MediaController m) {
        final Entry e = new Entry(m);
        e.cb = new MediaController.Callback() {
            @Override public void onPlaybackStateChanged(PlaybackState state) { changed(e); }
            @Override public void onMetadataChanged(MediaMetadata metadata) { changed(e); }
            @Override public void onSessionDestroyed() {
                if (!entries.contains(e)) return;
                drop(e);
                choose();
            }
        };
        m.registerCallback(e.cb, main);
        entries.add(e);
        update(e);
        return e;
    }

    private static void changed(Entry e) {
        if (!entries.contains(e)) return;
        update(e);
        choose();
    }

    private static void drop(Entry e) {
        try { e.c.unregisterCallback(e.cb); } catch (RuntimeException ignored) {}
        entries.remove(e);
        if (current == e) current = null;
    }

    /** Tocando ou carregando para tocar (o Deezer passa um tempo em "carregando"). */
    private static boolean playing(PlaybackState st) {
        if (st == null) return false;
        switch (st.getState()) {
            case PlaybackState.STATE_PLAYING:
            case PlaybackState.STATE_BUFFERING:
            case PlaybackState.STATE_CONNECTING:
            case PlaybackState.STATE_FAST_FORWARDING:
            case PlaybackState.STATE_REWINDING:
            case PlaybackState.STATE_SKIPPING_TO_NEXT:
            case PlaybackState.STATE_SKIPPING_TO_PREVIOUS:
            case PlaybackState.STATE_SKIPPING_TO_QUEUE_ITEM:
                return true;
            default:
                return false;
        }
    }

    private static void update(Entry e) {
        boolean now;
        MediaMetadata md;
        try {
            now = playing(e.c.getPlaybackState());
            md = e.c.getMetadata();
        } catch (RuntimeException ex) {
            now = false;
            md = null;
        }
        // Marca quando começou ou parou de tocar: entre os que tocam, vence o mais novo; se
        // nenhum toca, fica o que tocou por último.
        if (now != e.playing) e.lastPlay = SystemClock.elapsedRealtime();
        e.playing = now;
        e.hasTitle = (md != null && first(md, MediaMetadata.METADATA_KEY_TITLE,
                MediaMetadata.METADATA_KEY_DISPLAY_TITLE) != null) || e.nTitle != null;
    }

    private static void choose() {
        int i = MediaPick.choose(entries);
        current = i < 0 ? null : entries.get(i);
        // Música do celular pelo Bluetooth: vale quando nenhum player daqui está tocando.
        if (BtMusic.active() && (current == null || (!current.playing && (BtMusic.playing || !current.hasTitle)))) {
            current = null;
            BtMusic.fill();
            NavState.changed();
            return;
        }
        read();
    }

    static boolean isRunning() { return running; }

    /** Chegou música pelo Bluetooth: decide de novo o que o cartão mostra. */
    static void refresh() { choose(); }

    /** Para a tela de diagnóstico: os players que o Android mostra agora. */
    static String report() {
        if (!running) return "leitura de players desligada (acesso a notificações)\n";
        if (msm == null) return "sem a lista de players do Android (só avisos)\n";
        StringBuilder b = new StringBuilder();
        for (Entry e : entries) {
            String t = null;
            try {
                MediaMetadata md = e.c.getMetadata();
                if (md != null) t = first(md, MediaMetadata.METADATA_KEY_TITLE, MediaMetadata.METADATA_KEY_DISPLAY_TITLE);
            } catch (RuntimeException ignored) {
            }
            if (t == null) t = e.nTitle;
            b.append(e.c.getPackageName()).append(e.playing ? " · tocando" : " · parado")
                    .append(t == null ? "" : ": " + t).append('\n');
        }
        return b.length() == 0 ? "nenhum player aberto\n" : b.toString();
    }

    private static void read() {
        Entry e = current;
        if (e == null) {
            NavState.mediaPkg = null;
            NavState.mediaTitle = NavState.mediaArtist = NavState.mediaApp = null;
            NavState.mediaArt = null;
            NavState.mediaPlaying = false;
            NavState.mediaDuration = NavState.mediaPosition = -1;
            NavState.changed();
            return;
        }
        MediaController m = e.c;
        String pkg = m.getPackageName();
        NavState.mediaPkg = pkg;
        try {
            PackageManager pm = app.getPackageManager();
            NavState.mediaApp = String.valueOf(pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)));
        } catch (PackageManager.NameNotFoundException | RuntimeException ex) {
            NavState.mediaApp = pkg;
        }
        MediaMetadata md;
        PlaybackState st;
        try {
            md = m.getMetadata();
            st = m.getPlaybackState();
        } catch (RuntimeException ex) {
            md = null;
            st = null;
        }
        String title = null, artist = null;
        Bitmap art = null;
        long duration = -1;
        if (md != null) {
            title = first(md, MediaMetadata.METADATA_KEY_TITLE, MediaMetadata.METADATA_KEY_DISPLAY_TITLE);
            artist = first(md, MediaMetadata.METADATA_KEY_ARTIST, MediaMetadata.METADATA_KEY_ALBUM_ARTIST,
                    MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE, MediaMetadata.METADATA_KEY_ALBUM);
            art = md.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART);
            if (art == null) art = md.getBitmap(MediaMetadata.METADATA_KEY_ART);
            if (art == null) art = md.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON);
            duration = md.getLong(MediaMetadata.METADATA_KEY_DURATION);
        }
        // O que faltar na sessão vem da notificação do app.
        if (title == null) {
            title = e.nTitle;
            if (artist == null) artist = e.nText;
        } else if (artist == null && e.nText != null && !e.nText.equals(title)) {
            artist = e.nText;
        }
        if (art == null) art = e.nArt;
        NavState.mediaTitle = title;
        NavState.mediaArtist = artist;
        NavState.mediaArt = art;
        NavState.mediaDuration = title == null ? -1 : duration;
        NavState.mediaPlaying = playing(st);
        if (NavState.mediaPlaying && title != null && !pkg.equals(app.getPackageName())
                && !NavNotifications.WAZE.equals(pkg) && !NavNotifications.MAPS.equals(pkg)) {
            new Prefs(app).setLastMusicPkg(pkg);
        }
        if (st != null && st.getPosition() >= 0) {
            NavState.mediaPosition = st.getPosition();
            // Posição informada no instante getLastPositionUpdateTime (relógio elapsedRealtime).
            long at = st.getLastPositionUpdateTime();
            NavState.mediaPositionAt = at > 0 ? at : SystemClock.elapsedRealtime();
        } else {
            NavState.mediaPosition = -1;
        }
        NavState.changed();
    }

    private static String clean(CharSequence cs) {
        if (cs == null) return null;
        String s = cs.toString().trim();
        return s.isEmpty() ? null : s;
    }

    private static String first(MediaMetadata md, String... keys) {
        for (String k : keys) {
            CharSequence s = md.getText(k);
            if (s != null && s.toString().trim().length() > 0) return s.toString().trim();
        }
        return null;
    }

    /** Botões do cartão de música. false se não há sessão (aí usa a tecla de mídia). */
    static boolean control(int keyCode) {
        if (current == null) return false;
        MediaController m = current.c;
        MediaController.TransportControls t = m.getTransportControls();
        switch (keyCode) {
            case android.view.KeyEvent.KEYCODE_MEDIA_PREVIOUS: t.skipToPrevious(); return true;
            case android.view.KeyEvent.KEYCODE_MEDIA_NEXT: t.skipToNext(); return true;
            default:
                if (NavState.mediaPlaying) t.pause(); else t.play();
                return true;
        }
    }

    static boolean open(Context c) {
        if (current == null) return false;
        MediaController m = current.c;
        try {
            if (m.getSessionActivity() != null) {
                m.getSessionActivity().send();
                return true;
            }
        } catch (android.app.PendingIntent.CanceledException ignored) {
        }
        android.content.Intent i = c.getPackageManager().getLaunchIntentForPackage(m.getPackageName());
        if (i != null) c.startActivity(i);
        return i != null;
    }
}
