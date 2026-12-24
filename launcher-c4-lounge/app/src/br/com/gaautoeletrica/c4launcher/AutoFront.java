package br.com.gaautoeletrica.c4launcher;

import android.app.Activity;
import android.app.Application;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;

/**
 * Abrir o launcher sozinho quando a central liga. Algumas centrais abrem o menu original delas
 * nessa hora, mesmo com este app como tela inicial padrão. Logo depois que a central liga (o
 * Android terminou de ligar, ou a tela acendeu depois de um tempo apagada), o launcher vem para
 * a frente: aos 1,5 s e de novo aos 5 s, se o menu da central tiver aberto por cima. Não vem se
 * uma tela do app já está na frente, nem se a pessoa já mexeu no launcher desde que a central
 * ligou. No Android 10 um app só abre uma tela sozinho com "Sobrepor a outros apps" liberado;
 * sem isso, guarda que não deu para avisar na próxima vez que o app abrir.
 *
 * Nunca vem por cima de uma câmera: se a central estiver mostrando a ré ou a câmera da frente
 * (ex.: ligou o carro e já engatou a ré), espera a câmera fechar e só então vem, até 1 minuto
 * depois de a central ligar.
 */
final class AutoFront {
    private AutoFront() {}

    static final long[] DELAYS_MS = {1500, 5000};
    /** Tela apagada por menos tempo que isto não conta como a central ligando. */
    static final long MIN_OFF_MS = 20000;
    /** Quanto esperar para ver se o launcher veio mesmo para a frente. */
    static final long CHECK_MS = 1500;
    /** Até quanto tempo depois de a central ligar ainda vem, se estava esperando uma câmera fechar. */
    static final long CAMERA_WAIT_MS = 60000;
    /** Depois que a câmera fecha, espera a central trocar de tela antes de vir. */
    static final long AFTER_CAMERA_MS = 1500;

    private static final Handler main = new Handler(Looper.getMainLooper());
    private static long poweredAt = -1;   // elapsedRealtime de quando a central ligou
    private static long touchedAt = -1;   // última vez que a pessoa mexeu no launcher
    private static long screenOffAt = -1;
    private static int resumed;           // telas do app na frente agora
    private static boolean tracking, watching;

    /** Android 10 ou mais novo sem "Sobrepor a outros apps": o app não consegue vir para a frente sozinho. */
    static boolean needsPermission(Context c) {
        return Build.VERSION.SDK_INT >= 29 && !Settings.canDrawOverlays(c);
    }

    /** Alguma tela do app está na frente agora. */
    static boolean inFront() { return resumed > 0; }

    /** Conta as telas do app que estão na frente (a inicial, a abertura, o computador de bordo...). */
    static void track(Activity a) {
        if (tracking) return;
        tracking = true;
        a.getApplication().registerActivityLifecycleCallbacks(new Application.ActivityLifecycleCallbacks() {
            @Override public void onActivityResumed(Activity x) { resumed++; }
            @Override public void onActivityPaused(Activity x) { if (resumed > 0) resumed--; }
            @Override public void onActivityCreated(Activity x, Bundle b) {}
            @Override public void onActivityStarted(Activity x) {}
            @Override public void onActivityStopped(Activity x) {}
            @Override public void onActivitySaveInstanceState(Activity x, Bundle b) {}
            @Override public void onActivityDestroyed(Activity x) {}
        });
    }

    /** A pessoa tocou no launcher ou apertou uma tecla nele. */
    static void touched() { touchedAt = SystemClock.elapsedRealtime(); }

    /**
     * Centrais que "dormem" em vez de desligar: a tela acender depois de um tempo apagada conta
     * como a central ligando. Fica registrado enquanto o app estiver aberto na memória.
     */
    static void watchScreen(Context c) {
        if (watching) return;
        watching = true;
        IntentFilter f = new IntentFilter(Intent.ACTION_SCREEN_OFF);
        f.addAction(Intent.ACTION_SCREEN_ON);
        c.getApplicationContext().registerReceiver(new BroadcastReceiver() {
            @Override
            public void onReceive(Context x, Intent i) {
                long now = SystemClock.elapsedRealtime();
                if (Intent.ACTION_SCREEN_OFF.equals(i.getAction())) {
                    screenOffAt = now;
                    return;
                }
                if (screenOffAt >= 0 && now - screenOffAt >= MIN_OFF_MS) poweredOn(x, null);
                screenOffAt = -1;
            }
        }, f);
    }

    /** A central ligou. done (pode ser null) roda depois da última tentativa. */
    static void poweredOn(Context c, final Runnable done) {
        final Context app = c.getApplicationContext();
        if (!new Prefs(app).openOnPowerOn()) {
            if (done != null) done.run();
            return;
        }
        CameraInUse.watch(app); // para não vir por cima da câmera de ré
        final long at = SystemClock.elapsedRealtime();
        poweredAt = at;
        for (int k = 0; k < DELAYS_MS.length; k++) {
            final boolean last = k == DELAYS_MS.length - 1;
            main.postDelayed(new Runnable() {
                @Override
                public void run() {
                    if (poweredAt == at) bringToFront(app);
                    if (last && done != null) done.run();
                }
            }, DELAYS_MS[k]);
        }
    }

    /** Traz a tela inicial do app para a frente, se fizer sentido agora. */
    static void bringToFront(final Context c) {
        if (inFront() || touchedAt > poweredAt) return;
        if (!new Prefs(c).openOnPowerOn()) return;
        if (CameraInUse.any()) {
            afterCamera(c, poweredAt);
            return;
        }
        Intent i = new Intent(c, MainActivity.class);
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            c.startActivity(i);
        } catch (RuntimeException ignored) {
            // central que não deixa: fica para o aviso abaixo
        }
        main.postDelayed(new Runnable() {
            @Override
            public void run() {
                // Não veio para a frente: no Android 10 é a permissão. Avisa quando o app abrir.
                if (!inFront() && needsPermission(c)) new Prefs(c).setFrontBlocked(true);
            }
        }, CHECK_MS);
    }

    /** A central está mostrando uma câmera: não cobre. Tenta de novo logo depois que ela fechar. */
    private static void afterCamera(final Context c, final long at) {
        CameraInUse.whenAllClosed(new Runnable() {
            @Override
            public void run() {
                if (poweredAt != at || SystemClock.elapsedRealtime() - at > CAMERA_WAIT_MS) return;
                main.postDelayed(new Runnable() {
                    @Override
                    public void run() {
                        if (poweredAt == at) bringToFront(c);
                    }
                }, AFTER_CAMERA_MS);
            }
        });
    }
}
