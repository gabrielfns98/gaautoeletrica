package br.com.gaautoeletrica.c4launcher;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.SurfaceTexture;
import android.hardware.Camera;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.provider.Settings;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.TextureView;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

/**
 * Manobra & Câmera: a câmera de ré num quadro, linhas-guia por cima (opcionais) e o C4 visto
 * de cima com as faixas dos sensores. Abre pelo atalho "Câmera de ré" e, se a central avisar
 * a ré e a pessoa ligar nos ajustes, sozinha ao engatar a ré.
 */
public class ManobraActivity extends Activity implements TextureView.SurfaceTextureListener, ReverseWatch.Listener {
    static final String EXTRA_AUTO = "auto";
    private static final int REQ_CAM = 11;
    private static final int RED = 0xFFFF6950, TEXT = 0xFFE8EEF4, DIM = 0xFF788694;

    private Prefs prefs;
    private float k;
    private FrameLayout root, box;
    private TextureView view;
    private GuideView guide;
    private TextView msg, status, linesChip, fullChip, camChip;
    private View statusDot;
    private final View[] chrome = new View[6];
    private Camera cam;
    private int camId = -1, nCams;
    private boolean full, auto, permOk;
    private final Handler h = new Handler();
    private final Runnable autoClose = new Runnable() {
        @Override public void run() { if (auto && !ReverseWatch.reverse()) finish(); }
    };

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN | WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        Ui.loadFonts(this);
        prefs = new Prefs(this);
        auto = getIntent().getBooleanExtra(EXTRA_AUTO, false);
        k = getResources().getDisplayMetrics().widthPixels / 1280f;
        build();
        permOk = Build.VERSION.SDK_INT < 23
                || checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED;
        if (!permOk) {
            msg.setText("Permita o acesso à câmera para ver a imagem aqui.");
            requestPermissions(new String[]{Manifest.permission.CAMERA}, REQ_CAM);
        }
    }

    @Override
    protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        if (i.getBooleanExtra(EXTRA_AUTO, false)) auto = true;
    }

    private int px(float v) { return Math.round(v * k); }

    // ------------------------------------------------------------------ tela

    private void build() {
        root = new FrameLayout(this);
        root.setBackgroundDrawable(null);
        root.addView(new Backdrop2(), new FrameLayout.LayoutParams(-1, -1));

        View bar = new View(this);
        bar.setBackgroundDrawable(Ui.rect(prefs.accent(), 0, 0, px(4)));
        place(bar, 44, 44, 8, 28);
        TextView title = text("MANOBRA & CÂMERA", 26, Ui.medium(), TEXT);
        place(title, 66, 40, -2, 36);

        statusDot = new View(this);
        place(statusDot, 66, 92, 10, 10);
        status = text("", 16, Ui.medium(), TEXT);
        place(status, 86, 86, -2, 22);

        TextView settings = chip("≡  AJUSTES", false);
        settings.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { settings(); }
        });
        place(settings, 930, 36, 150, 40);
        TextView close = chip("✕  FECHAR", false);
        close.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { finish(); }
        });
        place(close, 1092, 36, 144, 40);

        // Quadro da câmera.
        box = new FrameLayout(this);
        box.setBackgroundDrawable(Ui.rect(0xFF0B1016, 0xFF32465E, Math.max(1, px(2)), px(20)));
        if (Build.VERSION.SDK_INT >= 21) {
            box.setOutlineProvider(new ViewOutlineProvider() {
                @Override public void getOutline(View v, Outline o) {
                    o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), full ? 0 : px(20));
                }
            });
            box.setClipToOutline(true);
        }
        view = new TextureView(this);
        view.setSurfaceTextureListener(this);
        box.addView(view, new FrameLayout.LayoutParams(-1, -1));
        guide = new GuideView();
        guide.setVisibility(prefs.manobraLines() ? View.VISIBLE : View.GONE);
        box.addView(guide, new FrameLayout.LayoutParams(-1, -1));
        msg = text("Abrindo a câmera…", 18, Ui.medium(), DIM);
        msg.setSingleLine(false);
        msg.setGravity(Gravity.CENTER);
        FrameLayout.LayoutParams ml = new FrameLayout.LayoutParams(-1, -2, Gravity.CENTER);
        ml.leftMargin = ml.rightMargin = px(60);
        box.addView(msg, ml);
        TextView tag = text("TRASEIRA", 14, Ui.medium(), TEXT);
        tag.setGravity(Gravity.CENTER);
        tag.setBackgroundDrawable(Ui.rect(0xA0000000, 0, 0, px(12)));
        FrameLayout.LayoutParams tl = new FrameLayout.LayoutParams(px(124), px(30), Gravity.TOP | Gravity.LEFT);
        tl.leftMargin = tl.topMargin = px(16);
        box.addView(tag, tl);
        box.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { if (full) setFull(false); }
        });
        root.addView(box, boxParams());

        View sensors = new SensorView();
        place(sensors, 870, 110, 380, 470);

        LinearLayout chips = new LinearLayout(this);
        chips.setGravity(Gravity.CENTER_VERTICAL);
        linesChip = chip("LINHAS-GUIA", prefs.manobraLines());
        linesChip.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                boolean on = !prefs.manobraLines();
                prefs.setManobraLines(on);
                guide.setVisibility(on ? View.VISIBLE : View.GONE);
                styleChip(linesChip, on);
            }
        });
        fullChip = chip("TELA CHEIA", false);
        fullChip.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { setFull(true); }
        });
        TextView central = chip("APP DA CENTRAL", false);
        central.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { openCentral(); }
        });
        camChip = chip("TROCAR CÂMERA", false);
        camChip.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { nextCamera(); }
        });
        camChip.setVisibility(View.GONE);
        for (TextView c : new TextView[]{linesChip, fullChip, central, camChip}) {
            LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(-2, px(40));
            cl.rightMargin = px(14);
            chips.addView(c, cl);
        }
        place(chips, 44, 610, -2, 44);

        chrome[0] = title; chrome[1] = settings; chrome[2] = close; chrome[3] = sensors; chrome[4] = chips;
        chrome[5] = bar;
        setContentView(root);
        showReverse(ReverseWatch.reverse());
    }

    private FrameLayout.LayoutParams boxParams() {
        if (full) return new FrameLayout.LayoutParams(-1, -1);
        FrameLayout.LayoutParams l = new FrameLayout.LayoutParams(px(800), px(450), Gravity.TOP | Gravity.LEFT);
        l.leftMargin = px(44);
        l.topMargin = px(130);
        return l;
    }

    private void setFull(boolean on) {
        full = on;
        for (View v : chrome) v.setVisibility(on ? View.GONE : View.VISIBLE);
        statusDot.setVisibility(on ? View.GONE : View.VISIBLE);
        status.setVisibility(on ? View.GONE : View.VISIBLE);
        box.setLayoutParams(boxParams());
        if (Build.VERSION.SDK_INT >= 21) box.invalidateOutline();
        if (on) Toast.makeText(this, "Toque na imagem para voltar", Toast.LENGTH_SHORT).show();
    }

    private void place(View v, float x, float y, float w, float hh) {
        FrameLayout.LayoutParams l = new FrameLayout.LayoutParams(w < 0 ? -2 : px(w), hh < 0 ? -2 : px(hh),
                Gravity.TOP | Gravity.LEFT);
        l.leftMargin = px(x);
        l.topMargin = px(y);
        root.addView(v, l);
    }

    private TextView text(String s, float size, android.graphics.Typeface tf, int color) {
        TextView t = Ui.text(this, s, size, tf, color);
        t.setTextSize(TypedValue.COMPLEX_UNIT_PX, size * k);
        return t;
    }

    private TextView chip(String s, boolean on) {
        TextView t = text(s, 15, Ui.medium(), TEXT);
        t.setGravity(Gravity.CENTER);
        t.setPadding(px(20), 0, px(20), 0);
        t.setClickable(true);
        styleChip(t, on);
        return t;
    }

    private void styleChip(TextView t, boolean on) {
        t.setBackgroundDrawable(Ui.rect(on ? 0xFF0E2C46 : 0x00000000, on ? 0xFF4682B4 : 0xFF2C3A4C,
                Math.max(1, px(1)), px(20)));
        t.setTextColor(on ? TEXT : DIM);
    }

    private void showReverse(boolean on) {
        statusDot.setBackgroundDrawable(Ui.rect(on ? RED : 0xFF4A5866, 0, 0, px(5)));
        status.setText(on ? "RÉ ENGATADA" : "CÂMERA TRASEIRA");
        status.setTextColor(on ? 0xFFFFBEAF : DIM);
    }

    @Override
    public void onReverse(boolean on) {
        showReverse(on);
        h.removeCallbacks(autoClose);
        if (on) {
            if (cam == null) open();
        } else if (auto) {
            h.postDelayed(autoClose, 10_000);
        }
    }

    // ------------------------------------------------------------------ câmera

    @Override
    public void onRequestPermissionsResult(int code, String[] p, int[] r) {
        if (code != REQ_CAM) return;
        permOk = r.length > 0 && r[0] == PackageManager.PERMISSION_GRANTED;
        if (permOk) open();
        else msg.setText("Sem a permissão da câmera a imagem não aparece aqui.\nUse APP DA CENTRAL.");
    }

    private int pickCamera() {
        try { nCams = Camera.getNumberOfCameras(); } catch (RuntimeException e) { nCams = 0; }
        camChip.setVisibility(nCams > 1 ? View.VISIBLE : View.GONE);
        if (nCams == 0) return -1;
        int want = camId >= 0 ? camId : prefs.manobraCamera();
        if (want >= 0 && want < nCams) return want;
        for (int i = 0; i < nCams; i++) {
            try {
                Camera.CameraInfo ci = new Camera.CameraInfo();
                Camera.getCameraInfo(i, ci);
                if (ci.facing == Camera.CameraInfo.CAMERA_FACING_BACK) return i;
            } catch (RuntimeException ignored) {}
        }
        return 0;
    }

    private void open() {
        if (!permOk) return;
        close();
        SurfaceTexture st = view.getSurfaceTexture();
        if (st == null) return; // abre quando o quadro estiver pronto
        camId = pickCamera();
        if (camId < 0) {
            msg.setText("A central não mostra a câmera de ré para outros apps.\nUse APP DA CENTRAL.");
            msg.setVisibility(View.VISIBLE);
            return;
        }
        try {
            cam = Camera.open(camId);
            cam.setPreviewTexture(st);
            cam.startPreview();
            msg.setText("Câmera " + (camId + 1) + " aberta. Se ficar preto, engate a ré.");
            msg.setVisibility(View.VISIBLE);
            mirror();
        } catch (Exception e) {
            close();
            msg.setText("A central não deixou abrir a câmera " + (camId + 1) + ".\n"
                    + (nCams > 1 ? "Toque em TROCAR CÂMERA ou use APP DA CENTRAL." : "Use APP DA CENTRAL.")
                    + "\n(" + e.getClass().getSimpleName() + ")");
            msg.setVisibility(View.VISIBLE);
        }
    }

    private void mirror() {
        Matrix m = new Matrix();
        if (prefs.manobraMirror()) m.setScale(-1, 1, view.getWidth() / 2f, 0);
        view.setTransform(m);
        view.invalidate();
    }

    private void nextCamera() {
        if (nCams < 2) return;
        camId = (camId + 1) % nCams;
        prefs.setManobraCamera(camId);
        open();
    }

    private void close() {
        if (cam == null) return;
        try { cam.stopPreview(); } catch (RuntimeException ignored) {}
        try { cam.release(); } catch (RuntimeException ignored) {}
        cam = null;
    }

    private void openCentral() {
        close();
        Slots.Slot slot = Slots.byKey("camera");
        Slots.Target t = slot == null ? null : Slots.central(this, slot);
        if (t == null) {
            Toast.makeText(this, "Não achei o app da câmera da central", Toast.LENGTH_SHORT).show();
            open();
            return;
        }
        try {
            startActivity(t.intent);
        } catch (RuntimeException e) {
            Toast.makeText(this, "Não foi possível abrir " + t.label, Toast.LENGTH_SHORT).show();
            open();
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                | View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
        ReverseWatch.add(this, this);
        showReverse(ReverseWatch.reverse());
        if (cam == null) open();
    }

    @Override
    protected void onPause() {
        super.onPause();
        ReverseWatch.remove(this);
        h.removeCallbacks(autoClose);
        close(); // devolve a câmera para a central
    }

    @Override public void onSurfaceTextureAvailable(SurfaceTexture s, int w, int hh) { open(); }

    @Override public void onSurfaceTextureSizeChanged(SurfaceTexture s, int w, int hh) { mirror(); }

    @Override public boolean onSurfaceTextureDestroyed(SurfaceTexture s) { close(); return true; }

    @Override
    public void onSurfaceTextureUpdated(SurfaceTexture s) {
        if (msg.getVisibility() == View.VISIBLE && cam != null) msg.setVisibility(View.GONE);
    }

    // ------------------------------------------------------------------ ajustes

    private void settings() {
        int c = prefs.manobraCamera();
        int n = ReverseWatch.candidates();
        String src = ReverseWatch.source();
        String signal = n < 0 ? "procurando…"
                : n == 0 ? "a central não mostra (abre só pelo atalho)"
                : src.isEmpty() ? "olhando " + n + (n == 1 ? " lugar" : " lugares") + ", ainda não vi a ré"
                : "visto em " + src;
        String[] items = {
                "Câmera: " + (c < 0 ? "escolher sozinho" : "câmera " + (c + 1)) + "  ·  trocar",
                "Espelhar a imagem: " + (prefs.manobraMirror() ? "sim" : "não") + "  ·  trocar",
                "Abrir sozinho ao engatar a ré (teste): " + (prefs.manobraAuto() ? "ligado" : "desligado"),
                "Sinal de ré: " + signal,
        };
        new AlertDialog.Builder(this, AlertDialog.THEME_DEVICE_DEFAULT_DARK)
                .setTitle("Ajustes da manobra")
                .setItems(items, new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int which) {
                        switch (which) {
                            case 0: chooseCamera(); break;
                            case 1:
                                prefs.setManobraMirror(!prefs.manobraMirror());
                                mirror();
                                settings();
                                break;
                            case 2: toggleAuto(); break;
                            default: settings(); break;
                        }
                    }
                })
                .setNegativeButton("Fechar", null)
                .show();
    }

    private void chooseCamera() {
        int n;
        try { n = Camera.getNumberOfCameras(); } catch (RuntimeException e) { n = 0; }
        final String[] names = new String[n + 1];
        names[0] = "Escolher sozinho";
        for (int i = 0; i < n; i++) {
            String facing = "";
            try {
                Camera.CameraInfo ci = new Camera.CameraInfo();
                Camera.getCameraInfo(i, ci);
                facing = ci.facing == Camera.CameraInfo.CAMERA_FACING_FRONT ? " (frente)" : " (trás)";
            } catch (RuntimeException ignored) {}
            names[i + 1] = "Câmera " + (i + 1) + facing;
        }
        new AlertDialog.Builder(this, AlertDialog.THEME_DEVICE_DEFAULT_DARK)
                .setTitle(n == 0 ? "A central não mostra câmeras" : "Câmera")
                .setSingleChoiceItems(names, prefs.manobraCamera() + 1, new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int which) {
                        prefs.setManobraCamera(which - 1);
                        camId = which - 1;
                        d.dismiss();
                        open();
                    }
                })
                .setNegativeButton("Fechar", null)
                .show();
    }

    private void toggleAuto() {
        boolean on = !prefs.manobraAuto();
        prefs.setManobraAuto(on);
        if (on) {
            ReverseWatch.ensure(this);
            if (!ReverseWatch.canPopUp(this) && Build.VERSION.SDK_INT >= 23) {
                Toast.makeText(this, "Libere \"Sobrepor a outros apps\" para o C4 Lounge abrir sozinho",
                        Toast.LENGTH_LONG).show();
                try {
                    startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                            Uri.parse("package:" + getPackageName())));
                } catch (RuntimeException ignored) {}
                return;
            }
        }
        settings();
    }

    // ------------------------------------------------------------------ desenhos

    /** Fundo escuro com um brilho azul atrás do carro. */
    private final class Backdrop2 extends View {
        private final Paint p = new Paint();

        Backdrop2() { super(ManobraActivity.this); }

        @Override protected void onSizeChanged(int w, int hh, int ow, int oh) {
            p.setShader(new RadialGradient(px(1060), px(340), px(560), new int[]{0xFF10202F, 0xFF05070A},
                    null, Shader.TileMode.CLAMP));
        }

        @Override protected void onDraw(Canvas c) { c.drawRect(0, 0, getWidth(), getHeight(), p); }
    }

    /** Linhas-guia no padrão das câmeras de ré: laterais vermelha/amarela/verde e a vermelha de 0,5 m. */
    final class GuideView extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final float[] pt = new float[2];

        GuideView() {
            super(ManobraActivity.this);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeCap(Paint.Cap.BUTT);
        }

        @Override protected void onDraw(Canvas c) {
            float w = getWidth(), hh = getHeight();
            float s = w / 720f, off = (480 * s - hh) / 2;
            p.setStrokeWidth(Math.max(2, 3 * s));
            int r = 0xFFF01E1E, y = 0xFFFFD600, g = 0xFF28DC3C;
            for (int sx = -1; sx <= 1; sx += 2) {
                line(c, sx, 0.30, sx, 0.55, r, s, off);
                line(c, sx, 0.55, sx, 1.05, y, s, off);
                line(c, sx, 1.05, sx, 2.10, g, s, off);
                line(c, sx, 1.05, sx * 0.72, 1.05, y, s, off);
                line(c, sx, 2.10, sx * 0.72, 2.10, g, s, off);
            }
            line(c, -1, 0.55, 1, 0.55, r, s, off);
        }

        private void line(Canvas c, double x0, double d0, double x1, double d1, int col, float s, float off) {
            Guide.project(x0, d0, pt);
            float ax = pt[0] * s, ay = pt[1] * s - off;
            Guide.project(x1, d1, pt);
            p.setColor(col);
            c.drawLine(ax, ay, pt[0] * s, pt[1] * s - off, p);
        }
    }

    /** O C4 visto de cima com as 4 faixas de cada sensor traseiro (acendem quando houver leitura). */
    final class SensorView extends View {
        private final Bitmap car = BitmapFactory.decodeResource(getResources(), R.drawable.manobra_carro);
        private final Paint bmp = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);
        private final Paint arc = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint txt = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF();
        /** Faixa acesa de cada sensor (da direita para a esquerda); -1 = nada perto. */
        final int[] level = {-1, -1, -1, -1};

        SensorView() {
            super(ManobraActivity.this);
            arc.setStyle(Paint.Style.STROKE);
            txt.setTypeface(Ui.medium());
            txt.setTextAlign(Paint.Align.CENTER);
        }

        @Override protected void onDraw(Canvas c) {
            float w = getWidth(), hh = getHeight();
            if (car == null) return;
            float ch = hh * 0.74f, cw = ch * car.getWidth() / car.getHeight();
            float cx = w / 2, top = hh * 0.02f;
            r.set(cx - cw / 2, top, cx + cw / 2, top + ch);
            c.drawBitmap(car, null, r, bmp);
            // O PNG tem 50 px de brilho em volta do carro (615 px de altura).
            float carH = ch * 515f / 615f;
            float rx = cx, ry = top + ch * (565f / 615f) - carH * 0.06f;
            float u = carH / 266f; // a prévia foi desenhada com o carro de 266 px
            int[][] secs = {{22, 35}, {61, 27}, {92, 27}, {123, 35}};
            float[] bands = {64, 84, 104, 124};
            int[] cols = {0xFFEB3C32, 0xFFFAC828, 0xFF3CC86E, 0xFF3CC86E};
            arc.setStrokeWidth(12 * u);
            for (int si = 0; si < 4; si++) {
                for (int bi = 0; bi < 4; bi++) {
                    float R = bands[bi] * u;
                    r.set(rx - R, ry - R * 0.62f, rx + R, ry + R * 0.62f);
                    boolean lit = level[si] == bi;
                    arc.setColor(lit ? cols[bi] : 0x5A3C5064);
                    c.drawArc(r, secs[si][0], secs[si][1], false, arc);
                }
            }
            txt.setTextSize(14 * k);
            txt.setColor(0xFF56616C);
            c.drawText("Sensores: ainda sem leitura da central", cx, ry + 124 * u * 0.62f + 40 * k, txt);
        }
    }
}
