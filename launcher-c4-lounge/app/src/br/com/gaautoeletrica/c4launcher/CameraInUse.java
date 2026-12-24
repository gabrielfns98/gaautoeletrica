package br.com.gaautoeletrica.c4launcher;

import android.content.Context;
import android.hardware.camera2.CameraManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;

import java.util.HashSet;
import java.util.Set;

/**
 * Sabe se alguma câmera está aberta agora, por qualquer app: a tela de ré da central, a câmera
 * da frente, um DVR. O Android avisa isso a todos os apps, sem permissão de câmera. Serve para o
 * launcher nunca vir para a frente por cima da imagem de uma câmera.
 */
final class CameraInUse {
    private CameraInUse() {}

    private static final Set<String> open = new HashSet<>();
    private static final Handler main = new Handler(Looper.getMainLooper());
    private static boolean watching;
    private static Runnable whenClosed;

    /** Começa a acompanhar (uma vez só). O Android responde na hora com o estado de cada câmera. */
    static synchronized void watch(Context c) {
        if (watching || Build.VERSION.SDK_INT < 21) return;
        watching = true;
        try {
            CameraManager cm = (CameraManager) c.getApplicationContext().getSystemService(Context.CAMERA_SERVICE);
            if (cm == null) return;
            cm.registerAvailabilityCallback(new CameraManager.AvailabilityCallback() {
                @Override public void onCameraAvailable(String id) { set(id, false); }
                @Override public void onCameraUnavailable(String id) { set(id, true); }
            }, main);
        } catch (RuntimeException ignored) {
            // central sem o serviço de câmera: segue como se nenhuma estivesse aberta
        }
    }

    /** Alguma câmera está aberta agora. */
    static synchronized boolean any() { return !open.isEmpty(); }

    /** Roda r na linha principal quando nenhuma câmera estiver aberta. Troca um pedido anterior. */
    static void whenAllClosed(Runnable r) {
        boolean now;
        synchronized (CameraInUse.class) {
            now = open.isEmpty();
            whenClosed = now ? null : r;
        }
        if (now) main.post(r);
    }

    static void set(String id, boolean isOpen) {
        Runnable r = null;
        synchronized (CameraInUse.class) {
            if (isOpen) open.add(id); else open.remove(id);
            if (open.isEmpty() && whenClosed != null) {
                r = whenClosed;
                whenClosed = null;
            }
        }
        if (r != null) main.post(r);
    }
}
