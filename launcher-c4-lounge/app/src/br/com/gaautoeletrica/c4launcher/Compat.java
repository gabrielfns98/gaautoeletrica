package br.com.gaautoeletrica.c4launcher;

import android.app.Notification;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.os.Build;

/**
 * APIs mais novas que o android.jar usado na compilação (API 23), chamadas por reflexão
 * só nos aparelhos que têm. Necessário para o serviço em primeiro plano no Android 8+.
 */
final class Compat {
    private Compat() {}

    static final String CHANNEL = "obd";
    static final int NOTIFICATION_ID = 1;

    static Notification obdNotification(Context c, String title, String text) {
        Notification.Builder b = null;
        if (Build.VERSION.SDK_INT >= 26) {
            try {
                NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
                Class<?> ch = Class.forName("android.app.NotificationChannel");
                Object channel = ch.getConstructor(String.class, CharSequence.class, int.class)
                        .newInstance(CHANNEL, "Computador de bordo (OBD2)", 2 /* IMPORTANCE_LOW */);
                NotificationManager.class.getMethod("createNotificationChannel", ch).invoke(nm, channel);
                b = Notification.Builder.class.getConstructor(Context.class, String.class).newInstance(c, CHANNEL);
            } catch (ReflectiveOperationException e) {
                b = null;
            }
        }
        if (b == null) b = new Notification.Builder(c);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 23 ? PendingIntent.FLAG_IMMUTABLE : 0);
        PendingIntent pi = PendingIntent.getActivity(c, 0, new Intent(c, ObdActivity.class), flags);
        b.setSmallIcon(R.drawable.ic_stat_obd)
                .setContentTitle(title)
                .setContentText(text)
                .setOngoing(true)
                .setContentIntent(pi)
                .setPriority(Notification.PRIORITY_LOW);
        if (Build.VERSION.SDK_INT >= 20) b.setLocalOnly(true);
        if (Build.VERSION.SDK_INT >= 20) b.setOnlyAlertOnce(true);
        return b.build();
    }
}
