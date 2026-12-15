package br.com.gaautoeletrica.c4launcher;

import android.annotation.TargetApi;
import android.content.Context;
import android.graphics.SurfaceTexture;
import android.hardware.Camera;
import android.hardware.camera2.CameraCaptureSession;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraDevice;
import android.hardware.camera2.CameraManager;
import android.hardware.camera2.CaptureRequest;
import android.hardware.camera2.params.StreamConfigurationMap;
import android.os.Build;
import android.os.Handler;
import android.util.Size;
import android.view.Surface;

import java.util.Arrays;

/**
 * Abre uma câmera da central numa SurfaceTexture. No Android 5+ usa a Camera2 (enxerga
 * também câmeras "externas", como a entrada de vídeo de algumas centrais); antes disso, a
 * câmera antiga.
 */
final class RearCam {
    interface Cb {
        void log(String s);
        void opened(int idx);
        void failed(int idx, String why);
        /** Outro app (a central) tomou a câmera. */
        void lost(int idx);
    }

    private final Context ctx;
    private final Cb cb;
    private final Handler h = new Handler();
    private int gen;
    private String[] ids = new String[0];
    private String[] names = new String[0];
    private Camera cam1;
    private Object dev, sess; // CameraDevice / CameraCaptureSession (Android 5+)
    private Surface surf;

    RearCam(Context c, Cb cb) {
        this.ctx = c;
        this.cb = cb;
        list();
    }

    int count() { return ids.length; }

    String name(int i) { return i >= 0 && i < names.length ? names[i] : "?"; }

    /** Índice da primeira câmera de trás (ou externa); 0 se não souber. */
    int preferred() {
        for (int i = 0; i < names.length; i++) if (names[i].contains("externa")) return i;
        for (int i = 0; i < names.length; i++) if (names[i].contains("trás")) return i;
        return 0;
    }

    void list() {
        if (Build.VERSION.SDK_INT >= 21) list2();
        else list1();
    }

    private void list1() {
        int n;
        try { n = Camera.getNumberOfCameras(); } catch (RuntimeException e) { n = 0; }
        ids = new String[n];
        names = new String[n];
        for (int i = 0; i < n; i++) {
            ids[i] = String.valueOf(i);
            String f = "";
            try {
                Camera.CameraInfo ci = new Camera.CameraInfo();
                Camera.getCameraInfo(i, ci);
                f = ci.facing == Camera.CameraInfo.CAMERA_FACING_FRONT ? " (frente)" : " (trás)";
            } catch (RuntimeException ignored) {}
            names[i] = "Câmera " + (i + 1) + f;
        }
    }

    @TargetApi(21)
    private void list2() {
        try {
            CameraManager cm = (CameraManager) ctx.getSystemService(Context.CAMERA_SERVICE);
            ids = cm.getCameraIdList();
            names = new String[ids.length];
            for (int i = 0; i < ids.length; i++) {
                String f = "";
                try {
                    Integer lf = cm.getCameraCharacteristics(ids[i]).get(CameraCharacteristics.LENS_FACING);
                    if (lf != null) f = lf == CameraCharacteristics.LENS_FACING_FRONT ? " (frente)"
                            : lf == CameraCharacteristics.LENS_FACING_BACK ? " (trás)" : " (externa)";
                } catch (Exception ignored) {}
                names[i] = "Câmera " + (i + 1) + f + " · id " + ids[i];
            }
        } catch (Exception e) {
            cb.log("lista de câmeras falhou: " + e.getClass().getSimpleName());
            list1();
        }
    }

    void open(final int idx, SurfaceTexture st) {
        close();
        if (idx < 0 || idx >= ids.length || st == null) return;
        final int my = ++gen;
        if (Build.VERSION.SDK_INT >= 21) open2(idx, st, my);
        else open1(idx, st);
    }

    private void open1(int idx, SurfaceTexture st) {
        try {
            cam1 = Camera.open(idx);
            cam1.setPreviewTexture(st);
            cam1.startPreview();
            cb.opened(idx);
        } catch (Exception e) {
            close();
            cb.failed(idx, e.getClass().getSimpleName() + (e.getMessage() == null ? "" : ": " + e.getMessage()));
        }
    }

    @TargetApi(21)
    private void open2(final int idx, SurfaceTexture st, final int my) {
        try {
            CameraManager cm = (CameraManager) ctx.getSystemService(Context.CAMERA_SERVICE);
            String id = ids[idx];
            Size best = null;
            try {
                StreamConfigurationMap map = cm.getCameraCharacteristics(id)
                        .get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP);
                Size[] sizes = map == null ? null : map.getOutputSizes(SurfaceTexture.class);
                if (sizes != null) for (Size s : sizes) {
                    long a = (long) s.getWidth() * s.getHeight();
                    if (a > 1280L * 720) continue;
                    if (best == null || a > (long) best.getWidth() * best.getHeight()) best = s;
                }
                if (best == null && sizes != null && sizes.length > 0) best = sizes[sizes.length - 1];
            } catch (Exception ignored) {}
            if (best != null) {
                st.setDefaultBufferSize(best.getWidth(), best.getHeight());
                cb.log(name(idx) + ": tamanho " + best.getWidth() + "×" + best.getHeight());
            }
            surf = new Surface(st);
            final Surface target = surf;
            cm.openCamera(id, new CameraDevice.StateCallback() {
                @Override public void onOpened(final CameraDevice d) {
                    if (my != gen) { d.close(); return; }
                    dev = d;
                    try {
                        d.createCaptureSession(Arrays.asList(target), new CameraCaptureSession.StateCallback() {
                            @Override public void onConfigured(CameraCaptureSession s) {
                                if (my != gen) { s.close(); return; }
                                sess = s;
                                try {
                                    CaptureRequest.Builder b = d.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW);
                                    b.addTarget(target);
                                    s.setRepeatingRequest(b.build(), null, h);
                                    cb.opened(idx);
                                } catch (Exception e) {
                                    cb.failed(idx, "pedido de imagem: " + e.getClass().getSimpleName());
                                }
                            }

                            @Override public void onConfigureFailed(CameraCaptureSession s) {
                                if (my == gen) cb.failed(idx, "a central recusou o formato da imagem");
                            }
                        }, h);
                    } catch (Exception e) {
                        cb.failed(idx, "sessão: " + e.getClass().getSimpleName());
                    }
                }

                @Override public void onDisconnected(CameraDevice d) {
                    d.close();
                    if (my != gen) return;
                    dev = null;
                    cb.lost(idx);
                }

                @Override public void onError(CameraDevice d, int error) {
                    d.close();
                    if (my != gen) return;
                    dev = null;
                    String why = error == ERROR_CAMERA_IN_USE ? "em uso por outro app"
                            : error == ERROR_MAX_CAMERAS_IN_USE ? "câmeras demais abertas"
                            : error == ERROR_CAMERA_DISABLED ? "desativada pela central"
                            : error == ERROR_CAMERA_DEVICE ? "erro da câmera"
                            : error == ERROR_CAMERA_SERVICE ? "erro do serviço de câmera" : "erro " + error;
                    cb.failed(idx, why);
                }
            }, h);
        } catch (SecurityException e) {
            cb.failed(idx, "sem permissão");
        } catch (Exception e) {
            cb.failed(idx, e.getClass().getSimpleName() + (e.getMessage() == null ? "" : ": " + e.getMessage()));
        }
    }

    void close() {
        gen++;
        if (cam1 != null) {
            try { cam1.stopPreview(); } catch (RuntimeException ignored) {}
            try { cam1.release(); } catch (RuntimeException ignored) {}
            cam1 = null;
        }
        if (Build.VERSION.SDK_INT >= 21) close2();
        if (surf != null) { surf.release(); surf = null; }
    }

    @TargetApi(21)
    private void close2() {
        if (sess != null) { try { ((CameraCaptureSession) sess).close(); } catch (Exception ignored) {} sess = null; }
        if (dev != null) { try { ((CameraDevice) dev).close(); } catch (Exception ignored) {} dev = null; }
    }

    boolean isOpen() { return cam1 != null || dev != null; }
}
