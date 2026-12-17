package br.com.gaautoeletrica.c4launcher;

import android.app.Notification;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.SystemClock;

import java.text.SimpleDateFormat;
import java.util.Date;

/**
 * Navegação do cartão rodando em primeiro plano: segue o GPS mesmo com outro app na frente,
 * fala as manobras e recalcula a rota quando o carro sai dela.
 */
public class NavService extends Service {
    static final String ACTION_STOP = "br.com.gaautoeletrica.c4launcher.NAV_STOP";
    private static final String CHANNEL = "navegacao";
    private static final int NOTIFICATION_ID = 5;
    private static final long REROUTE_GAP = 8000;

    private LocationManager lm;
    private final Handler handler = new Handler();
    private boolean listening, rerouting;
    /** Último recálculo falhou (sem internet...): o aviso some quando o carro volta para a rota. */
    private boolean rerouteFailed;
    private long rerouteAt;
    /** Última vez que a notificação de navegação do Waze/Maps foi vista (seguindo o app deles). */
    private long extSeenAt;
    private String lastNote;
    private Prefs prefs;

    static void start(Context c) {
        Intent i = new Intent(c, NavService.class);
        if (Build.VERSION.SDK_INT >= 26) {
            try {
                Context.class.getMethod("startForegroundService", Intent.class).invoke(c, i);
                return;
            } catch (ReflectiveOperationException ignored) {
            }
        }
        c.startService(i);
    }

    /** Encerra a navegação (botão do cartão, da notificação ou ao chegar). */
    static void stop(Context c) {
        NavState.clearRoute();
        c.stopService(new Intent(c, NavService.class));
    }

    @Override
    public void onCreate() {
        super.onCreate();
        prefs = new Prefs(this);
        lm = (LocationManager) getSystemService(LOCATION_SERVICE);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && ACTION_STOP.equals(intent.getAction())) {
            NavState.clearRoute();
            stopForeground(true);
            stopSelf();
            return START_NOT_STICKY;
        }
        startForeground(NOTIFICATION_ID, notification("Navegação", "Calculando…"));
        lastNote = null;
        if (NavState.nav == null) {
            stopSelf();
            return START_NOT_STICKY;
        }
        if (!listening && lm != null) {
            try {
                lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000, 0, gps);
                listening = true;
            } catch (SecurityException | IllegalArgumentException e) {
                NavState.status = "Sem acesso ao GPS";
                NavState.changed();
            }
        }
        // Se já tem uma posição recente, começa na hora (fala "Rota calculada").
        if (NavState.hasFix()) step(NavState.lat, NavState.lon, NavState.speedKmh, NavState.accuracy, NavState.bearing);
        return START_NOT_STICKY;
    }

    @Override
    public void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        if (listening) {
            try { lm.removeUpdates(gps); } catch (SecurityException ignored) {}
            listening = false;
        }
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) { return null; }

    private final LocationListener gps = new LocationListener() {
        @Override public void onLocationChanged(Location l) {
            if ("GPS desligado".equals(NavState.status) || "Sem acesso ao GPS".equals(NavState.status)) {
                NavState.status = null;
            }
            float kmh = l.hasSpeed() ? l.getSpeed() * 3.6f : 0f;
            float brg = l.hasBearing() && kmh >= 5 ? l.getBearing() : Float.NaN;
            NavState.lat = l.getLatitude();
            NavState.lon = l.getLongitude();
            NavState.speedKmh = kmh;
            NavState.accuracy = l.hasAccuracy() ? l.getAccuracy() : 0f;
            if (!Float.isNaN(brg)) NavState.bearing = brg;
            NavState.fixAt = System.currentTimeMillis();
            step(l.getLatitude(), l.getLongitude(), kmh, NavState.accuracy, brg);
            RoadWatch.update(NavService.this, l.getLatitude(), l.getLongitude(), brg, kmh);
        }
        @Override public void onStatusChanged(String p, int s, Bundle b) {}
        @Override public void onProviderEnabled(String p) {
            if ("GPS desligado".equals(NavState.status)) NavState.status = null;
            NavState.changed();
        }
        @Override public void onProviderDisabled(String p) {
            NavState.status = "GPS desligado";
            NavState.changed();
        }
    };

    private void step(double lat, double lon, double kmh, double acc, float brg) {
        Nav nav = NavState.nav;
        if (nav == null || NavState.arrived) return;
        if (externalEnded()) return;
        String say = nav.update(lat, lon, kmh, acc);
        if (say != null) speak(say);
        if (nav.arrived) {
            NavState.arrived = true;
            NavState.changed();
            updateNotification(nav);
            handler.postDelayed(new Runnable() {
                @Override public void run() {
                    if (NavState.arrived) {
                        NavState.clearRoute();
                        stopForeground(true);
                        stopSelf();
                    }
                }
            }, 20000);
            return;
        }
        if (nav.offRoute) reroute(lat, lon, brg);
        else if (rerouteFailed && !rerouting) {
            rerouteFailed = false; // voltou para a rota antiga
            NavState.status = null;
        }
        NavState.changed();
        updateNotification(nav);
    }

    /**
     * Seguindo o Waze/Maps: quando a navegação deles some (encerrou lá), o trajeto daqui também
     * acaba. Sem acesso a notificações não dá para saber: segue até chegar ou tocar em Encerrar.
     */
    private boolean externalEnded() {
        if (NavState.guidedBy == null) {
            extSeenAt = 0;
            return false;
        }
        long now = SystemClock.elapsedRealtime();
        if (NavState.extActive()) {
            extSeenAt = now;
            return false;
        }
        if (extSeenAt > 0 && now - extSeenAt > 90000) {
            NavState.clearRoute();
            stopForeground(true);
            stopSelf();
            return true;
        }
        return false;
    }

    private void reroute(double lat, double lon, float brg) {
        long now = SystemClock.elapsedRealtime();
        if (rerouting || now - rerouteAt < REROUTE_GAP || NavState.dest == null) return;
        rerouting = true;
        rerouteAt = now;
        NavState.status = "Recalculando…";
        NavState.changed();
        final Places.Place dest = NavState.dest;
        NavClient.route(lat, lon, dest.lat, dest.lon, brg, new NavClient.Callback<Route>() {
            @Override public void done(Route r, String error) {
                rerouting = false;
                if (NavState.dest != dest || NavState.nav == null) return; // cancelou no meio
                if (r == null) {
                    NavState.status = error;
                    rerouteFailed = true;
                } else {
                    rerouteFailed = false;
                    NavState.route = r;
                    NavState.nav = new Nav(r, dest.name, true);
                    NavState.status = null;
                    if (NavState.hasFix()) {
                        step(NavState.lat, NavState.lon, NavState.speedKmh, NavState.accuracy, NavState.bearing);
                    }
                }
                NavState.changed();
            }
        });
    }

    private void speak(String text) {
        if (!prefs.navVoice() || NavState.guidedBy != null) return; // o Waze/Maps já está falando
        Voice.get(this).speak(text);
    }

    // ------------------------------------------------------------ notificação

    private void updateNotification(Nav nav) {
        String title, text;
        if (nav.arrived) {
            title = "Você chegou";
            text = nav.destName;
        } else if (NavState.guidedBy != null) {
            // O Waze/Maps tem a própria notificação com a manobra: aqui só o trajeto.
            title = "Trajeto no painel · pelo " + (NavNotifications.WAZE.equals(NavState.guidedBy) ? "Waze" : "Google Maps");
            String eta = new SimpleDateFormat("HH:mm", Ui.PT_BR).format(new Date(nav.etaMillis(System.currentTimeMillis())));
            text = nav.destName + " · chegada " + eta + " · " + Geo.fmtDistance(nav.remainingM);
        } else {
            Route.Step st = nav.route.steps.get(Math.max(0, nav.next));
            title = Geo.fmtDistance(nav.toNext) + " · " + st.action();
            String eta = new SimpleDateFormat("HH:mm", Ui.PT_BR).format(new Date(nav.etaMillis(System.currentTimeMillis())));
            text = nav.destName + " · chegada " + eta + " · " + Geo.fmtDistance(nav.remainingM);
        }
        String note = title + "\n" + text;
        if (note.equals(lastNote)) return;
        lastNote = note;
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        nm.notify(NOTIFICATION_ID, notification(title, text));
    }

    private Notification notification(String title, String text) {
        Notification.Builder b = null;
        if (Build.VERSION.SDK_INT >= 26) {
            try {
                NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
                Class<?> ch = Class.forName("android.app.NotificationChannel");
                Object channel = ch.getConstructor(String.class, CharSequence.class, int.class)
                        .newInstance(CHANNEL, "Navegação", 2 /* IMPORTANCE_LOW */);
                NotificationManager.class.getMethod("createNotificationChannel", ch).invoke(nm, channel);
                b = Notification.Builder.class.getConstructor(Context.class, String.class).newInstance(this, CHANNEL);
            } catch (ReflectiveOperationException e) {
                b = null;
            }
        }
        if (b == null) b = new Notification.Builder(this);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 23 ? PendingIntent.FLAG_IMMUTABLE : 0);
        PendingIntent open = PendingIntent.getActivity(this, 20, new Intent(this, MainActivity.class), flags);
        PendingIntent stop = PendingIntent.getService(this, 21,
                new Intent(this, NavService.class).setAction(ACTION_STOP), flags);
        b.setSmallIcon(R.drawable.ic_stat_obd)
                .setContentTitle(title)
                .setContentText(text)
                .setOngoing(true)
                .setContentIntent(open)
                .setPriority(Notification.PRIORITY_LOW)
                .addAction(0, "Encerrar", stop);
        if (Build.VERSION.SDK_INT >= 20) b.setLocalOnly(true);
        if (Build.VERSION.SDK_INT >= 20) b.setOnlyAlertOnce(true);
        return b.build();
    }
}
