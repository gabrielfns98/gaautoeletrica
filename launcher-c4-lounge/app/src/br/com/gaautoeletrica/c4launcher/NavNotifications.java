package br.com.gaautoeletrica.c4launcher;

import android.app.Notification;
import android.content.ComponentName;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;

/**
 * Lê (sem guardar nada) a notificação de navegação do Waze e do Google Maps, para a próxima
 * manobra aparecer no cartão do mapa, e abre caminho para ver a música tocando (MediaWatch).
 * Só funciona depois que o usuário libera "Acesso a notificações" para o C4 Lounge.
 */
public class NavNotifications extends NotificationListenerService {
    static final String WAZE = "com.waze", MAPS = "com.google.android.apps.maps";

    static boolean enabled(Context c) {
        String s = Settings.Secure.getString(c.getContentResolver(), "enabled_notification_listeners");
        return s != null && s.contains(c.getPackageName() + "/");
    }

    static ComponentName component(Context c) { return new ComponentName(c, NavNotifications.class); }

    @Override
    public void onListenerConnected() {
        NavState.listenerConnected = true;
        if (Build.VERSION.SDK_INT >= 21) MediaWatch.start(this);
        try {
            StatusBarNotification[] all = getActiveNotifications();
            if (all != null) for (StatusBarNotification n : all) onNotificationPosted(n);
        } catch (RuntimeException ignored) {
        }
        NavState.changed();
    }

    /** Android 7+ (sem @Override: compilamos com a API 23). */
    public void onListenerDisconnected() {
        NavState.listenerConnected = false;
        if (Build.VERSION.SDK_INT >= 21) MediaWatch.stop();
        NavState.changed();
    }

    @Override
    public void onNotificationPosted(StatusBarNotification sbn) {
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
        NavState.extPkg = pkg;
        NavState.extTitle = title;
        NavState.extText = body;
        NavState.extIcon = largeIcon(n);
        NavState.extAt = System.currentTimeMillis();
        NavState.changed();
    }

    @Override
    public void onNotificationRemoved(StatusBarNotification sbn) {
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
