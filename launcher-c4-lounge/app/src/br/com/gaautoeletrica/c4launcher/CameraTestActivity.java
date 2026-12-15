package br.com.gaautoeletrica.c4launcher;

import android.Manifest;
import android.app.Activity;
import android.content.pm.PackageManager;
import android.graphics.SurfaceTexture;
import android.hardware.Camera;
import android.os.Build;
import android.os.Bundle;
import android.view.Gravity;
import android.view.TextureView;
import android.view.View;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * Teste da câmera de ré dentro do app: lista as câmeras que a central mostra para os apps e
 * abre a imagem de cada uma num quadro. Em algumas centrais a câmera de ré aparece como uma
 * câmera comum; em outras só o app da própria central consegue abrir.
 */
public class CameraTestActivity extends Activity implements TextureView.SurfaceTextureListener {
    private static final int REQ = 7;
    private TextureView view;
    private TextView status;
    private LinearLayout buttons;
    private Camera cam;
    private int want = -1;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        int pad = Ui.dp(this, 20);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(0xFF06090C);
        root.setPadding(pad, pad, pad, pad);

        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.addView(Ui.text(this, "Teste da câmera de ré", 24, Ui.medium(), Ui.TEXT),
                new LinearLayout.LayoutParams(0, -2, 1f));
        Button close = new Button(this);
        close.setText("FECHAR");
        close.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { finish(); }
        });
        top.addView(close);
        root.addView(top);

        status = Ui.text(this, "", 16, Ui.medium(), Ui.TEXT_FAINT);
        status.setSingleLine(false);
        status.setPadding(0, Ui.dp(this, 6), 0, Ui.dp(this, 6));
        root.addView(status);

        buttons = new LinearLayout(this);
        root.addView(buttons);

        // O quadro da imagem (16:9 dentro do espaço que sobra).
        FrameLayout box = new FrameLayout(this);
        box.setBackgroundColor(0xFF111820);
        view = new TextureView(this);
        view.setSurfaceTextureListener(this);
        box.addView(view, new FrameLayout.LayoutParams(-1, -1));
        LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(-1, 0, 1f);
        bl.topMargin = Ui.dp(this, 10);
        root.addView(box, bl);
        setContentView(root);

        if (Build.VERSION.SDK_INT >= 23
                && checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            status.setText("Permita o acesso à câmera para o teste.");
            requestPermissions(new String[]{Manifest.permission.CAMERA}, REQ);
        } else {
            listCameras();
        }
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] p, int[] r) {
        if (code != REQ) return;
        if (r.length > 0 && r[0] == PackageManager.PERMISSION_GRANTED) listCameras();
        else status.setText("Sem a permissão da câmera não dá para testar.");
    }

    private void listCameras() {
        buttons.removeAllViews();
        int n;
        try {
            n = Camera.getNumberOfCameras();
        } catch (RuntimeException e) {
            n = 0;
        }
        if (n == 0) {
            status.setText("A central não mostra nenhuma câmera para os apps. A câmera de ré só aparece "
                    + "no app da própria central.");
            return;
        }
        status.setText("A central mostra " + n + (n == 1 ? " câmera" : " câmeras")
                + ". Toque em cada uma. Funciona melhor com a ré engatada ou logo depois.");
        for (int i = 0; i < n; i++) {
            final int id = i;
            String facing = "";
            try {
                Camera.CameraInfo ci = new Camera.CameraInfo();
                Camera.getCameraInfo(i, ci);
                facing = ci.facing == Camera.CameraInfo.CAMERA_FACING_FRONT ? " (frente)" : " (trás)";
            } catch (RuntimeException ignored) {}
            Button bt = new Button(this);
            bt.setText("CÂMERA " + (i + 1) + facing);
            bt.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { open(id); }
            });
            buttons.addView(bt);
        }
        open(0);
    }

    private void open(int id) {
        want = id;
        close();
        SurfaceTexture st = view.getSurfaceTexture();
        if (st == null) return; // abre quando o quadro estiver pronto
        try {
            cam = Camera.open(id);
            Camera.Parameters p = cam.getParameters();
            Camera.Size s = p.getPreviewSize();
            cam.setPreviewTexture(st);
            cam.startPreview();
            status.setText("Câmera " + (id + 1) + " aberta" + (s == null ? "" : " · " + s.width + "×" + s.height)
                    + ". Se ficar preto, engate a ré e veja de novo.");
        } catch (Exception e) {
            close();
            status.setText("Câmera " + (id + 1) + ": a central não deixou abrir (" + e.getClass().getSimpleName()
                    + (e.getMessage() == null ? "" : ": " + e.getMessage()) + ").");
        }
    }

    private void close() {
        if (cam == null) return;
        try {
            cam.stopPreview();
        } catch (RuntimeException ignored) {}
        cam.release();
        cam = null;
    }

    @Override
    protected void onPause() {
        super.onPause();
        close();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (want >= 0 && cam == null) open(want);
    }

    @Override public void onSurfaceTextureAvailable(SurfaceTexture s, int w, int h) { if (want >= 0) open(want); }

    @Override public void onSurfaceTextureSizeChanged(SurfaceTexture s, int w, int h) {}

    @Override public boolean onSurfaceTextureDestroyed(SurfaceTexture s) { close(); return true; }

    @Override public void onSurfaceTextureUpdated(SurfaceTexture s) {}
}
