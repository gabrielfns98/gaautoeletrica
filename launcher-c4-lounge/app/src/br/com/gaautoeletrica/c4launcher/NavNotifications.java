package br.com.gaautoeletrica.c4launcher;

import android.app.Notification;
import android.content.ComponentName;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;

/**
 * Lê (sem guardar nada) a notificação de navegação do Waze e do Google Maps, para a próxima
 * manobra aparecer no cartão do mapa, e a notificação de música de qualquer app (MediaWatch).
 * Só funciona depois que o usuário libera "Acesso a notificações" para o C4 Lounge.
 */
public class NavNotifications extends NotificationListenerService {
    static final String WAZE = "com.waze", MAPS = "com.google.android.apps.maps";

    static boolean enabled(Context c) {
        String s = Settings.Secure.getString(c.getContentResolver(), "enabled_notification_listeners");
        return s != null && s.contains(c.getPackageName() + "/");
    }

    static ComponentName component(Context c) { return new ComponentName(c, NavNotifications.class); }

    /**
     * Android 7+: depois de atualizar o app, o sistema às vezes não religa o serviço sozinho.
     * Pede para religar (requestRebind, chamado por reflexão: compilamos com a API 23).
     */
    static void rebindIfNeeded(Context c) {
        if (Build.VERSION.SDK_INT < 24 || NavState.listenerConnected || !enabled(c)) return;
        try {
            NotificationListenerService.class.getMethod("requestRebind", ComponentName.class).invoke(null, component(c));
        } catch (ReflectiveOperationException | RuntimeException ignored) {
        }
    }

    /** Nos Android 5 e 6 os avisos chegam fora da thread principal: tudo passa por aqui. */
    private final Handler main = new Handler(Looper.getMainLooper());

    @Override
    public void onListenerConnected() {
        main.post(new Runnable() {
            @Override public void run() { connected(); }
        });
    }

    private void connected() {
        NavState.listenerConnected = true;
        if (Build.VERSION.SDK_INT >= 21) MediaWatch.start(this);
        try {
            StatusBarNotification[] all = getActiveNotifications();
            if (all != null) for (StatusBarNotification n : all) posted(n);
        } catch (RuntimeException ignored) {
        }
        NavState.changed();
    }

    /** Android 7+ (sem @Override: compilamos com a API 23). */
    public void onListenerDisconnected() {
        main.post(new Runnable() {
            @Override public void run() { disconnected(); }
        });
    }

    private void disconnected() {
        NavState.listenerConnected = false;
        if (Build.VERSION.SDK_INT >= 21) MediaWatch.stop();
        NavState.changed();
    }

    @Override
    public void onNotificationPosted(final StatusBarNotification sbn) {
        main.post(new Runnable() {
            @Override public void run() { posted(sbn); }
        });
    }

    @Override
    public void onNotificationRemoved(final StatusBarNotification sbn) {
        main.post(new Runnable() {
            @Override public void run() { removed(sbn); }
        });
    }

    private static final java.util.regex.Pattern DISTANCE =
            java.util.regex.Pattern.compile("\\d+([.,]\\d+)?\\s?(m|km|metros?|quil[ôo]metros?)\\b",
                    java.util.regex.Pattern.CASE_INSENSITIVE);

    /** Notificação de música (Deezer, Spotify...): passa a sessão para o cartão de música. */
    private void media(StatusBarNotification sbn, boolean posted) {
        if (Build.VERSION.SDK_INT < 21) return;
        Notification n = sbn.getNotification();
        if (n == null || n.extras == null) return;
        if (!n.extras.containsKey(Notification.EXTRA_MEDIA_SESSION)) {
            // Sem sessão de player: pode ser o app Bluetooth da central com a música do celular.
            if (!getPackageName().equals(sbn.getPackageName()) && !WAZE.equals(sbn.getPackageName())
                    && !MAPS.equals(sbn.getPackageName())) {
                BtMusic.notification(sbn.getPackageName(), n, posted ? largeIcon(n) : null, posted);
            }
            return;
        }
        MediaWatch.notification(n.extras, posted ? largeIcon(n) : null, posted);
    }

    private void posted(StatusBarNotification sbn) {
        media(sbn, true);
        String pkg = sbn.getPackageName();
        if (!WAZE.equals(pkg) && !MAPS.equals(pkg)) return;
        Notification n = sbn.getNotification();
        if (n == null || (n.flags & Notification.FLAG_ONGOING_EVENT) == 0) return;
        Bundle x = n.extras;
        if (x == null) return;
        String title = text(x, Notification.EXTRA_TITLE);
        String body = text(x, Notification.EXTRA_TEXT);
        if (body == null) body = text(x, Notification.EXTRA_SUB_TEXT);
        if (title == null && body == null) return;
        // Só a navegação: o aviso fixo de "Waze em execução" ou o compartilhar localização do Maps
        // não contam. Navegação = categoria "navigation" ou uma distância no texto ("300 m").
        String all = (title == null ? "" : title) + " " + (body == null ? "" : body);
        boolean nav = (Build.VERSION.SDK_INT >= 21 && "navigation".equals(n.category)) || DISTANCE.matcher(all).find();
        if (!nav) return;
        NavState.extPkg = pkg;
        NavState.extTitle = title;
        NavState.extText = body;
        NavState.extIcon = largeIcon(n);
        NavState.extAt = System.currentTimeMillis();
        NavState.changed();
    }

    private void removed(StatusBarNotification sbn) {
        media(sbn, false);
        String pkg = sbn.getPackageName();
        if (pkg.equals(NavState.extPkg)) {
            Notification n = sbn.getNotification();
            if (n != null && (n.flags & Notification.FLAG_ONGOING_EVENT) == 0) return;
            NavState.extPkg = null;
            NavState.extTitle = NavState.extText = null;
            NavState.extIcon = null;
            NavState.changed();
        }
    }

    private static String text(Bundle x, String key) {
        CharSequence cs = x.getCharSequence(key);
        if (cs == null) return null;
        String s = cs.toString().trim();
        return s.isEmpty() ? null : s;
    }

    @SuppressWarnings("deprecation")
    private Bitmap largeIcon(Notification n) {
        if (n.largeIcon != null) return n.largeIcon;
        if (Build.VERSION.SDK_INT >= 23) {
            try {
                Object icon = Notification.class.getMethod("getLargeIcon").invoke(n);
                if (icon != null) {
                    Drawable d = (Drawable) icon.getClass().getMethod("loadDrawable", Context.class).invoke(icon, this);
                    if (d instanceof BitmapDrawable) return ((BitmapDrawable) d).getBitmap();
                }
            } catch (ReflectiveOperationException | RuntimeException ignored) {
            }
        }
        return null;
    }
}
