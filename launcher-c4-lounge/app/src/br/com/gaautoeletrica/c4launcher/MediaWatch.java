package br.com.gaautoeletrica.c4launcher;

import android.annotation.TargetApi;
import android.content.Context;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

import java.util.List;

/**
 * Música tocando em qualquer app (Spotify, rádio, YouTube Music...): nome, artista, capa e
 * os botões. Android 5+; precisa do acesso a notificações (NavNotifications).
 * Classe separada para os Android antigos nem carregarem estas APIs.
 */
@TargetApi(21)
final class MediaWatch {
    private MediaWatch() {}

    private static MediaSessionManager msm;
    private static Context app;
    private static MediaController current;
    private static final Handler main = new Handler(Looper.getMainLooper());

    private static final MediaSessionManager.OnActiveSessionsChangedListener sessions =
            new MediaSessionManager.OnActiveSessionsChangedListener() {
                @Override public void onActiveSessionsChanged(List<MediaController> list) { pick(list); }
            };

    private static final MediaController.Callback callback = new MediaController.Callback() {
        @Override public void onPlaybackStateChanged(PlaybackState state) { read(); refreshPick(); }
        @Override public void onMetadataChanged(MediaMetadata metadata) { read(); }
        @Override public void onSessionDestroyed() { refreshPick(); }
    };

    static void start(Context c) {
        try {
            app = c.getApplicationContext();
            msm = (MediaSessionManager) app.getSystemService(Context.MEDIA_SESSION_SERVICE);
            msm.addOnActiveSessionsChangedListener(sessions, NavNotifications.component(app), main);
            pick(msm.getActiveSessions(NavNotifications.component(app)));
        } catch (SecurityException | NullPointerException e) {
            msm = null;
        }
    }

    static void stop() {
        if (msm != null) {
            try { msm.removeOnActiveSessionsChangedListener(sessions); } catch (RuntimeException ignored) {}
        }
        setCurrent(null);
        msm = null;
    }

    private static void refreshPick() {
        if (msm == null) return;
        try {
            pick(msm.getActiveSessions(NavNotifications.component(app)));
        } catch (SecurityException e) {
            setCurrent(null);
        }
    }

    /** Fica com a que está tocando; se nenhuma toca, com a primeira (a mais recente). */
    private static void pick(List<MediaController> list) {
        MediaController best = null;
        if (list != null) {
            for (MediaController m : list) {
                PlaybackState st = m.getPlaybackState();
                if (st != null && st.getState() == PlaybackState.STATE_PLAYING) { best = m; break; }
            }
            if (best == null && !list.isEmpty()) best = list.get(0);
        }
        if (best != null && current != null && best.getSessionToken().equals(current.getSessionToken())) {
            read();
            return;
        }
        setCurrent(best);
    }

    private static void setCurrent(MediaController m) {
        if (current != null) {
            try { current.unregisterCallback(callback); } catch (RuntimeException ignored) {}
        }
        current = m;
        if (m != null) m.registerCallback(callback, main);
        read();
    }

    private static void read() {
        MediaController m = current;
        if (m == null) {
            NavState.mediaPkg = null;
            NavState.mediaTitle = NavState.mediaArtist = NavState.mediaApp = null;
            NavState.mediaArt = null;
            NavState.mediaPlaying = false;
            NavState.mediaDuration = NavState.mediaPosition = -1;
            NavState.changed();
            return;
        }
        String pkg = m.getPackageName();
        NavState.mediaPkg = pkg;
        try {
            PackageManager pm = app.getPackageManager();
            NavState.mediaApp = String.valueOf(pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)));
        } catch (PackageManager.NameNotFoundException e) {
            NavState.mediaApp = pkg;
        }
        MediaMetadata md = m.getMetadata();
        if (md != null) {
            NavState.mediaTitle = first(md, MediaMetadata.METADATA_KEY_TITLE, MediaMetadata.METADATA_KEY_DISPLAY_TITLE);
            NavState.mediaArtist = first(md, MediaMetadata.METADATA_KEY_ARTIST, MediaMetadata.METADATA_KEY_ALBUM_ARTIST,
                    MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE, MediaMetadata.METADATA_KEY_ALBUM);
            Bitmap art = md.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART);
            if (art == null) art = md.getBitmap(MediaMetadata.METADATA_KEY_ART);
            if (art == null) art = md.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON);
            NavState.mediaArt = art;
            NavState.mediaDuration = md.getLong(MediaMetadata.METADATA_KEY_DURATION);
        } else {
            NavState.mediaTitle = NavState.mediaArtist = null;
            NavState.mediaArt = null;
            NavState.mediaDuration = -1;
        }
        PlaybackState st = m.getPlaybackState();
        NavState.mediaPlaying = st != null && st.getState() == PlaybackState.STATE_PLAYING;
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

    private static String first(MediaMetadata md, String... keys) {
        for (String k : keys) {
            CharSequence s = md.getText(k);
            if (s != null && s.toString().trim().length() > 0) return s.toString().trim();
        }
        return null;
    }

    /** Botões do cartão de música. false se não há sessão (aí usa a tecla de mídia). */
    static boolean control(int keyCode) {
        MediaController m = current;
        if (m == null) return false;
        MediaController.TransportControls t = m.getTransportControls();
        switch (keyCode) {
            case android.view.KeyEvent.KEYCODE_MEDIA_PREVIOUS: t.skipToPrevious(); return true;
            case android.view.KeyEvent.KEYCODE_MEDIA_NEXT: t.skipToNext(); return true;
            default:
                if (NavState.mediaPlaying) t.pause(); else t.play();
                return true;
        }
    }

    static void open(Context c) {
        MediaController m = current;
        if (m == null) return;
        try {
            if (m.getSessionActivity() != null) {
                m.getSessionActivity().send();
                return;
            }
        } catch (android.app.PendingIntent.CanceledException ignored) {
        }
        android.content.Intent i = c.getPackageManager().getLaunchIntentForPackage(m.getPackageName());
        if (i != null) c.startActivity(i);
    }
}
