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

    static final String ALERT_CHANNEL = "alertas";
    static final int ALERT_ID = 2;

    static final String INFO_CHANNEL = "avisos";
    static final int MAINT_ID = 3, SUMMARY_ID = 4;

    /** Aviso discreto, sem som (resumo da viagem, manutenção). open = parte do computador de bordo a abrir. */
    static Notification infoNotification(Context c, String title, String text, String open) {
        Notification.Builder b = null;
        if (Build.VERSION.SDK_INT >= 26) {
            try {
                NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
                Class<?> ch = Class.forName("android.app.NotificationChannel");
                Object channel = ch.getConstructor(String.class, CharSequence.class, int.class)
                        .newInstance(INFO_CHANNEL, "Resumo da viagem e manutenção", 2 /* IMPORTANCE_LOW */);
                NotificationManager.class.getMethod("createNotificationChannel", ch).invoke(nm, channel);
                b = Notification.Builder.class.getConstructor(Context.class, String.class).newInstance(c, INFO_CHANNEL);
            } catch (ReflectiveOperationException e) {
                b = null;
            }
        }
        if (b == null) b = new Notification.Builder(c);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 23 ? PendingIntent.FLAG_IMMUTABLE : 0);
        Intent i = new Intent(c, ObdActivity.class).putExtra(ObdActivity.EXTRA_OPEN, open);
        PendingIntent pi = PendingIntent.getActivity(c, 10 + open.length(), i, flags);
        b.setSmallIcon(R.drawable.ic_stat_obd)
                .setContentTitle(title)
                .setContentText(text.replace('\n', ' '))
                .setStyle(new Notification.BigTextStyle().bigText(text))
                .setAutoCancel(true)
                .setContentIntent(pi)
                .setPriority(Notification.PRIORITY_DEFAULT);
        return b.build();
    }

    /** Aviso que aparece por cima de outros apps, com som (motor esquentando, bateria...). */
    static Notification alertNotification(Context c, String text) {
        Notification.Builder b = null;
        if (Build.VERSION.SDK_INT >= 26) {
            try {
                NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
                Class<?> ch = Class.forName("android.app.NotificationChannel");
                Object channel = ch.getConstructor(String.class, CharSequence.class, int.class)
                        .newInstance(ALERT_CHANNEL, "Alertas do carro", 4 /* IMPORTANCE_HIGH */);
                NotificationManager.class.getMethod("createNotificationChannel", ch).invoke(nm, channel);
                b = Notification.Builder.class.getConstructor(Context.class, String.class).newInstance(c, ALERT_CHANNEL);
            } catch (ReflectiveOperationException e) {
                b = null;
            }
        }
        if (b == null) b = new Notification.Builder(c);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 23 ? PendingIntent.FLAG_IMMUTABLE : 0);
        PendingIntent pi = PendingIntent.getActivity(c, 1, new Intent(c, ObdActivity.class), flags);
        b.setSmallIcon(R.drawable.ic_stat_obd)
                .setContentTitle("Atenção")
                .setContentText(text)
                .setStyle(new Notification.BigTextStyle().bigText(text))
                .setAutoCancel(true)
                .setContentIntent(pi)
                .setDefaults(Notification.DEFAULT_ALL)
                .setPriority(Notification.PRIORITY_HIGH);
        if (Build.VERSION.SDK_INT >= 21) b.setCategory(Notification.CATEGORY_ALARM);
        return b.build();
    }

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
