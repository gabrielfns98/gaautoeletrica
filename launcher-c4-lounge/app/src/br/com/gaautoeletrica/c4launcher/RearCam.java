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
import java.util.List;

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

    /** true = a câmera é aberta do jeito antigo (android.hardware.Camera). */
    private boolean[] old = new boolean[0];
    private final java.util.HashMap<Integer, String[]> oldSizes = new java.util.HashMap<>();

    /**
     * Lista cada câmera duas vezes no Android 5+: pelo jeito novo (Camera2) e pelo antigo.
     * Algumas centrais só liberam a câmera de ré por um dos dois.
     */
    void list() {
        java.util.ArrayList<String> li = new java.util.ArrayList<>(), ln = new java.util.ArrayList<>();
        java.util.ArrayList<Boolean> lo = new java.util.ArrayList<>();
        if (Build.VERSION.SDK_INT >= 21) list2(li, ln, lo);
        int n;
        try { n = Camera.getNumberOfCameras(); } catch (RuntimeException e) { n = 0; }
        for (int i = 0; i < n; i++) {
            String f = "";
            try {
                Camera.CameraInfo ci = new Camera.CameraInfo();
                Camera.getCameraInfo(i, ci);
                f = ci.facing == Camera.CameraInfo.CAMERA_FACING_FRONT ? " (frente)" : " (trás)";
            } catch (RuntimeException ignored) {}
            li.add(String.valueOf(i));
            ln.add("Câmera " + (i + 1) + f + (Build.VERSION.SDK_INT >= 21 ? " · modo antigo" : ""));
            lo.add(true);
        }
        ids = li.toArray(new String[0]);
        names = ln.toArray(new String[0]);
        old = new boolean[lo.size()];
        for (int i = 0; i < old.length; i++) old[i] = lo.get(i);
    }

    @TargetApi(21)
    private void list2(java.util.List<String> li, java.util.List<String> ln, java.util.List<Boolean> lo) {
        try {
            CameraManager cm = (CameraManager) ctx.getSystemService(Context.CAMERA_SERVICE);
            String[] all = cm.getCameraIdList();
            for (int i = 0; i < all.length; i++) {
                String f = "";
                try {
                    Integer lf = cm.getCameraCharacteristics(all[i]).get(CameraCharacteristics.LENS_FACING);
                    if (lf != null) f = lf == CameraCharacteristics.LENS_FACING_FRONT ? " (frente)"
                            : lf == CameraCharacteristics.LENS_FACING_BACK ? " (trás)" : " (externa)";
                } catch (Exception ignored) {}
                li.add(all[i]);
                ln.add("Câmera " + (i + 1) + f + " · id " + all[i]);
                lo.add(false);
            }
        } catch (Exception e) {
            cb.log("lista de câmeras falhou: " + e.getClass().getSimpleName());
        }
    }

    void open(final int idx, SurfaceTexture st) {
        close();
        if (idx < 0 || idx >= ids.length || st == null) return;
        final int my = ++gen;
        if (old[idx] || Build.VERSION.SDK_INT < 21) open1(idx, st);
        else open2(idx, st, my);
    }

    private void open1(int idx, SurfaceTexture st) {
        try {
            int n = Integer.parseInt(ids[idx]);
            cam1 = Camera.open(n);
            try {
                Camera.Parameters p = cam1.getParameters();
                List<Camera.Size> sz = p.getSupportedPreviewSizes();
                if (sz != null && !sz.isEmpty()) {
                    String[] names1 = new String[sz.size()];
                    for (int i = 0; i < names1.length; i++) names1[i] = sz.get(i).width + "x" + sz.get(i).height;
                    oldSizes.put(idx, names1);
                    cb.log(name(idx) + ": tamanhos " + android.text.TextUtils.join(" ", names1).replace('x', '×'));
                    String pickS = pickName(names1, wantSize);
                    if (pickS != null) {
                        int x = pickS.indexOf('x');
                        p.setPreviewSize(Integer.parseInt(pickS.substring(0, x)), Integer.parseInt(pickS.substring(x + 1)));
                        cam1.setParameters(p);
                    }
                }
                Camera.Size u = cam1.getParameters().getPreviewSize();
                if (u != null) { usedW = u.width; usedH = u.height; cb.log(name(idx) + ": usando " + usedW + "×" + usedH); }
            } catch (RuntimeException e) {
                cb.log(name(idx) + ": não aceitou o tamanho (" + e.getClass().getSimpleName() + ")");
            }
            cam1.setPreviewTexture(st);
            cam1.startPreview();
            cb.opened(idx);
        } catch (Exception e) {
            close();
            cb.failed(idx, e.getClass().getSimpleName() + (e.getMessage() == null ? "" : ": " + e.getMessage()));
        }
    }

    /** Mesmo critério de {@link #pick}, com nomes "LxA". */
    static String pickName(String[] sizes, String want) {
        if (sizes == null || sizes.length == 0) return null;
        if (want != null && !want.isEmpty()) for (String z : sizes) if (z.equals(want)) return z;
        String[] pref = {"720x480", "720x576", "720x240", "640x480"};
        for (String p : pref) for (String z : sizes) if (z.equals(p)) return z;
        String best = null;
        long ba = 0;
        for (String z : sizes) {
            int x = z.indexOf('x');
            long a = Long.parseLong(z.substring(0, x)) * Long.parseLong(z.substring(x + 1));
            if (a > 1280L * 720) continue;
            if (best == null || a > ba) { best = z; ba = a; }
        }
        return best != null ? best : sizes[sizes.length - 1];
    }

    @TargetApi(21)
    private void open2(final int idx, SurfaceTexture st, final int my) {
        try {
            CameraManager cm = (CameraManager) ctx.getSystemService(Context.CAMERA_SERVICE);
            String id = ids[idx];
            Size[] sizes = sizes2(id);
            Size best = pick(sizes, wantSize);
            if (sizes != null) {
                StringBuilder all = new StringBuilder();
                for (Size z : sizes) all.append(z.getWidth()).append('×').append(z.getHeight()).append(' ');
                cb.log(name(idx) + ": tamanhos " + all.toString().trim() + " · giro do sensor " + sensorRotation(idx) + "°");
            }
            if (best != null) {
                st.setDefaultBufferSize(best.getWidth(), best.getHeight());
                usedW = best.getWidth();
                usedH = best.getHeight();
                cb.log(name(idx) + ": usando " + usedW + "×" + usedH);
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

    /** "" = escolher sozinho; senão "720x480" etc. */
    String wantSize = "";
    int usedW, usedH;

    /** Câmeras de ré analógicas mandam 720×480 (NTSC) ou 720×576 (PAL): tenta esses primeiro. */
    @TargetApi(21)
    private static Size pick(Size[] sizes, String want) {
        if (sizes == null || sizes.length == 0) return null;
        if (want != null && !want.isEmpty()) {
            for (Size z : sizes) if ((z.getWidth() + "x" + z.getHeight()).equals(want)) return z;
        }
        String[] pref = {"720x480", "720x576", "720x240", "640x480"};
        for (String p : pref) for (Size z : sizes) if ((z.getWidth() + "x" + z.getHeight()).equals(p)) return z;
        Size best = null;
        for (Size z : sizes) {
            long a = (long) z.getWidth() * z.getHeight();
            if (a > 1280L * 720) continue;
            if (best == null || a > (long) best.getWidth() * best.getHeight()) best = z;
        }
        return best != null ? best : sizes[sizes.length - 1];
    }

    @TargetApi(21)
    private Size[] sizes2(String id) {
        try {
            CameraManager cm = (CameraManager) ctx.getSystemService(Context.CAMERA_SERVICE);
            StreamConfigurationMap map = cm.getCameraCharacteristics(id)
                    .get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP);
            return map == null ? null : map.getOutputSizes(SurfaceTexture.class);
        } catch (Exception e) {
            return null;
        }
    }

    /** Tamanhos que a câmera aceita, como "720x480". */
    String[] sizes(int idx) {
        if (idx < 0 || idx >= ids.length) return new String[0];
        if (old[idx] || Build.VERSION.SDK_INT < 21) {
            String[] z = oldSizes.get(idx);
            return z == null ? new String[0] : z;
        }
        Size[] z = sizes2(ids[idx]);
        if (z == null) return new String[0];
        String[] out = new String[z.length];
        for (int i = 0; i < z.length; i++) out[i] = z[i].getWidth() + "x" + z[i].getHeight();
        return out;
    }

    /** Quanto o sensor está girado segundo a central (0, 90, 180, 270). */
    int sensorRotation(int idx) {
        if (idx < 0 || idx >= ids.length) return 0;
        if (old[idx] || Build.VERSION.SDK_INT < 21) {
            try {
                Camera.CameraInfo ci = new Camera.CameraInfo();
                Camera.getCameraInfo(Integer.parseInt(ids[idx]), ci);
                return ci.orientation;
            } catch (RuntimeException e) {
                return 0;
            }
        }
        try {
            CameraManager cm = (CameraManager) ctx.getSystemService(Context.CAMERA_SERVICE);
            Integer o = cm.getCameraCharacteristics(ids[idx]).get(CameraCharacteristics.SENSOR_ORIENTATION);
            return o == null ? 0 : o;
        } catch (Exception e) {
            return 0;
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
