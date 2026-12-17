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
public class ManobraActivity extends Activity implements TextureView.SurfaceTextureListener, ReverseWatch.Listener,
        RearCam.Cb {
    static final String EXTRA_AUTO = "auto";
    private static final int REQ_CAM = 11;
    private static final int RED = 0xFFFF6950, TEXT = 0xFFE8EEF4, DIM = 0xFF788694;

    private Prefs prefs;
    private float k;
    private FrameLayout root, box;
    private TextureView view;
    private GuideView guide;
    private TextView msg, status, linesChip, fullChip, camChip, tag, rotChip;
    private View statusDot;
    private final View[] chrome = new View[6];
    private RearCam cams;
    private int camIdx = -1, frames, scanLeft, retries, backTries, episode = -1;
    private boolean full, auto, permOk, resumed, userLeft, hasImage;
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
        cams = new RearCam(this, this);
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
        tag = text("TRASEIRA", 14, Ui.medium(), TEXT);
        tag.setGravity(Gravity.CENTER);
        tag.setBackgroundDrawable(Ui.rect(0xA0000000, 0, 0, px(12)));
        tag.setPadding(px(14), 0, px(14), 0);
        FrameLayout.LayoutParams tl = new FrameLayout.LayoutParams(-2, px(30), Gravity.TOP | Gravity.LEFT);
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
        rotChip = chip("GIRAR", false);
        rotChip.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                prefs.setManobraRotation((rotation() + 90) % 360);
                mirror();
            }
        });
        for (TextView c : new TextView[]{linesChip, fullChip, central, camChip, rotChip}) {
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
        t.setTextSize(TypedValue.COMPLEX_UNIT_PX, Ui.t(size) * k);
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
            newEpisode();
            // Ré nova: procura de novo a câmera com imagem, começando pela escolhida.
            scanLeft = cams == null ? 0 : cams.count();
            if (!cams.isOpen()) open();
            else { h.removeCallbacks(checkImage); h.postDelayed(checkImage, 2500); }
        } else if (auto) {
            h.postDelayed(autoClose, 10_000);
        }
    }

    private void newEpisode() {
        if (episode == ReverseWatch.episode) return;
        episode = ReverseWatch.episode;
        backTries = 0;
        hasImage = false;
        userLeft = false;
    }

    // ------------------------------------------------------------------ câmera

    @Override
    public void onRequestPermissionsResult(int code, String[] p, int[] r) {
        if (code != REQ_CAM) return;
        permOk = r.length > 0 && r[0] == PackageManager.PERMISSION_GRANTED;
        if (permOk) open();
        else msg.setText("Sem a permissão da câmera a imagem não aparece aqui.\nUse APP DA CENTRAL.");
    }

    private void open() {
        if (!permOk || cams == null) return;
        SurfaceTexture st = view.getSurfaceTexture();
        if (st == null) return; // abre quando o quadro estiver pronto
        int n = cams.count();
        camChip.setVisibility(n > 1 ? View.VISIBLE : View.GONE);
        if (n == 0) {
            cams.close();
            say("A central não mostra a câmera de ré para outros apps.\nUse APP DA CENTRAL.");
            log("a central não mostra nenhuma câmera para os apps");
            return;
        }
        if (camIdx < 0 || camIdx >= n) {
            int want = prefs.manobraCamera();
            camIdx = want >= 0 && want < n ? want : cams.preferred();
        }
        if (auto && ReverseWatch.reverse() && isFront(camIdx)) {
            int k = 0;
            while (k++ < n && isFront(camIdx)) camIdx = (camIdx + 1) % n;
            if (isFront(camIdx)) { giveUp(); return; }
        }
        frames = 0;
        h.removeCallbacks(checkImage);
        say("Abrindo a " + cams.name(camIdx) + "…");
        view.setAlpha(0f); // não deixar a imagem da câmera anterior parada na tela
        cams.wantSize = prefs.manobraSize();
        cams.usedW = cams.usedH = 0;
        cams.open(camIdx, st);
    }

    @Override public void log(String s) { if (ReverseWatch.reverse()) ManobraLog.add(s); }

    @Override
    public void opened(int idx) {
        log(cams.name(idx) + ": aberta");
        say(cams.name(idx) + " aberta. Se ficar preto, engate a ré.");
        mirror();
        h.removeCallbacks(checkImage);
        h.postDelayed(checkImage, 2500);
    }

    @Override
    public void failed(int idx, String why) {
        log(cams.name(idx) + ": não abriu (" + why + ")");
        say("A central não deixou abrir a " + cams.name(idx) + ".\n(" + why + ")\n"
                + (cams.count() > 1 ? "Toque em TROCAR CÂMERA ou use APP DA CENTRAL." : "Use APP DA CENTRAL."));
        tryNextIfScanning();
    }

    @Override
    public void lost(int idx) {
        log(cams.name(idx) + ": a central tomou a câmera");
        say("A central pegou a câmera para a tela de ré dela.");
        if (ReverseWatch.reverse() && resumed && retries++ < 3) {
            h.postDelayed(new Runnable() { @Override public void run() { if (resumed) open(); } }, 1500);
        }
    }

    /** 2,5 s depois de abrir: a imagem tem alguma coisa ou está preta? */
    private final Runnable checkImage = new Runnable() {
        @Override public void run() {
            if (cams == null || !cams.isOpen()) return;
            int lum = brightness();
            boolean dark = lum < 12;
            log(cams.name(camIdx) + ": " + frames + " quadros, " + (dark ? "imagem preta" : "com imagem")
                    + " (brilho " + lum + ")");
            if (dark) {
                hasImage = false;
                say(cams.name(camIdx) + " aberta, mas a imagem está preta."
                        + (ReverseWatch.reverse() ? "" : "\nA câmera de ré costuma ligar só com a ré engatada."));
                tryNextIfScanning();
            } else {
                scanLeft = 0;
                hasImage = true;
                h.removeCallbacks(giveUpTimer);
            }
        }
    };

    private int brightness() {
        try {
            Bitmap b = view.getBitmap(32, 18);
            if (b == null) return 0;
            long sum = 0;
            for (int y = 0; y < 18; y++) for (int x = 0; x < 32; x++) {
                int c = b.getPixel(x, y);
                sum += ((c >> 16) & 255) * 3 + ((c >> 8) & 255) * 6 + (c & 255);
            }
            b.recycle();
            return (int) (sum / (32 * 18 * 10));
        } catch (RuntimeException e) {
            return 0;
        }
    }

    /** Com a ré engatada, passa sozinho pelas câmeras até achar uma com imagem. */
    private void tryNextIfScanning() {
        if (!ReverseWatch.reverse()) return;
        int n = cams.count();
        while (scanLeft > 1 && n > 1) {
            scanLeft--;
            camIdx = (camIdx + 1) % n;
            if (auto && isFront(camIdx)) continue; // na ré nunca mostrar a câmera da frente
            h.postDelayed(new Runnable() { @Override public void run() { if (resumed) open(); } }, 400);
            return;
        }
        if (auto) giveUp();
    }

    private boolean isFront(int i) { return cams.name(i).contains("(frente)"); }

    /**
     * Abriu sozinha na ré mas não achou a imagem de trás: sai da frente para a pessoa ver a
     * tela de ré da central. Nunca deixar a pessoa sem a câmera de ré.
     */
    private void giveUp() {
        if (isFinishing()) return;
        log("sem imagem de trás: devolvendo a tela de ré da central");
        userLeft = true;
        h.removeCallbacksAndMessages(null);
        cams.close();
        finish();
    }

    private final Runnable giveUpTimer = new Runnable() {
        @Override public void run() { if (auto && ReverseWatch.reverse() && !hasImage) giveUp(); }
    };

    private void say(String s) {
        msg.setText(s);
        msg.setVisibility(View.VISIBLE);
    }

    private int rotation() {
        int r = prefs.manobraRotation();
        if (r < 0) r = cams == null || camIdx < 0 ? 0 : cams.sensorRotation(camIdx);
        return ((r % 360) + 360) % 360;
    }

    /** Gira (se a câmera vier deitada), espelha e estica a imagem para encher o quadro. */
    private void mirror() {
        float w = view.getWidth(), hh = view.getHeight();
        if (w <= 0 || hh <= 0) return;
        float cx = w / 2, cy = hh / 2;
        int r = rotation();
        Matrix m = new Matrix();
        if (r != 0) {
            m.postRotate(r, cx, cy);
            if (r == 90 || r == 270) m.postScale(w / hh, hh / w, cx, cy);
        }
        if (prefs.manobraMirror()) m.postScale(-1, 1, cx, cy);
        view.setTransform(m);
        view.invalidate();
        String size = cams == null || cams.usedW == 0 ? "" : " · " + cams.usedW + "×" + cams.usedH;
        if (tag != null) tag.setText(cams == null || camIdx < 0 ? "TRASEIRA"
                : "CÂM " + (camIdx + 1) + size + (r == 0 ? "" : " · " + r + "°"));
    }

    private void nextCamera() {
        if (cams.count() < 2) return;
        camIdx = (camIdx + 1) % cams.count();
        prefs.setManobraCamera(camIdx);
        open();
    }

    private void openCentral() {
        userLeft = true;
        cams.close();
        Slots.Slot slot = Slots.byKey("camera");
        Slots.Target t = slot == null ? null : Slots.central(this, slot);
        if (t == null) {
            Toast.makeText(this, "Não achei o app da câmera da central", Toast.LENGTH_SHORT).show();
            userLeft = false;
            open();
            return;
        }
        try {
            startActivity(t.intent);
        } catch (RuntimeException e) {
            Toast.makeText(this, "Não foi possível abrir " + t.label, Toast.LENGTH_SHORT).show();
            userLeft = false;
            open();
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        resumed = true;
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                | View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
        ReverseWatch.add(this, this);
        boolean rev = ReverseWatch.reverse();
        showReverse(rev);
        if (rev) {
            newEpisode();
            log("tela de manobra na frente");
            retries = 0;
            if (auto && !hasImage) {
                h.removeCallbacks(giveUpTimer);
                h.postDelayed(giveUpTimer, 9000);
            }
        }
        if (cams != null) cams.list();
        if (cams != null && !cams.isOpen()) open();
        if (!rev && ManobraLog.unseen()) showLog();
    }

    @Override
    protected void onUserLeaveHint() {
        super.onUserLeaveHint();
        userLeft = true; // apertou Home: não brigar para voltar
    }

    @Override
    protected void onPause() {
        super.onPause();
        resumed = false;
        ReverseWatch.remove(this);
        h.removeCallbacks(autoClose);
        h.removeCallbacks(checkImage);
        boolean rev = ReverseWatch.reverse();
        if (rev) log("tela de manobra saiu da frente" + (userLeft ? " (você saiu)" : " (outra tela por cima)"));
        if (cams != null) cams.close(); // devolve a câmera para a central
        if (rev && !userLeft && !isFinishing() && prefs.manobraAuto() && backTries < 3) {
            backTries++;
            h.postDelayed(bringBack, 1200);
        }
    }

    /** A central pôs a tela de ré dela por cima: tenta voltar para a frente. */
    private final Runnable bringBack = new Runnable() {
        @Override public void run() {
            if (resumed || !ReverseWatch.reverse()) return;
            log("tentando voltar para a frente (" + backTries + "ª vez)");
            ReverseWatch.bringUp(ManobraActivity.this);
        }
    };

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (ReverseWatch.reverse()) log(hasFocus ? "tela de manobra ganhou o foco" : "tela de manobra perdeu o foco");
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        h.removeCallbacksAndMessages(null);
    }

    @Override public void onSurfaceTextureAvailable(SurfaceTexture s, int w, int hh) { open(); }

    @Override public void onSurfaceTextureSizeChanged(SurfaceTexture s, int w, int hh) { mirror(); }

    @Override public boolean onSurfaceTextureDestroyed(SurfaceTexture s) { if (cams != null) cams.close(); return true; }

    @Override
    public void onSurfaceTextureUpdated(SurfaceTexture s) {
        frames++;
        if (frames == 3 && cams.isOpen()) {
            view.setAlpha(1f);
            msg.setVisibility(View.GONE);
        }
    }

    // ------------------------------------------------------------------ ajustes

    private void showLog() {
        TextView t = new TextView(this);
        t.setText(ManobraLog.has() ? ManobraLog.take() : "(nenhuma ré anotada ainda)");
        t.setTypeface(android.graphics.Typeface.MONOSPACE);
        t.setTextSize(TypedValue.COMPLEX_UNIT_PX, Ui.t(15) * k);
        t.setTextColor(TEXT);
        t.setTextIsSelectable(true);
        int p = px(18);
        t.setPadding(p, p, p, p);
        android.widget.ScrollView sv = new android.widget.ScrollView(this);
        sv.addView(t);
        new AlertDialog.Builder(this, AlertDialog.THEME_DEVICE_DEFAULT_DARK)
                .setTitle("O que aconteceu na última ré (" + versionName() + ")")
                .setView(sv)
                .setPositiveButton("Fechar", null)
                .show();
    }

    private String versionName() {
        try { return getPackageManager().getPackageInfo(getPackageName(), 0).versionName; }
        catch (Exception e) { return "?"; }
    }

    private void settings() {
        int c = prefs.manobraCamera();
        int n = ReverseWatch.candidates();
        String src = ReverseWatch.source();
        String signal = n < 0 ? "procurando…"
                : n == 0 ? "a central não mostra (abre só pelo atalho)"
                : src.isEmpty() ? "olhando " + n + (n == 1 ? " lugar" : " lugares") + ", ainda não vi a ré"
                : "visto em " + src;
        String[] items = {
                "Câmera: " + (c < 0 ? "escolher sozinho" : cams.name(c)) + "  ·  trocar",
                "Espelhar a imagem: " + (prefs.manobraMirror() ? "sim" : "não") + "  ·  trocar",
                "Abrir sozinho ao engatar a ré (teste): " + (prefs.manobraAuto() ? "ligado" : "desligado"),
                "Girar a imagem: " + (prefs.manobraRotation() < 0 ? "automático (" + rotation() + "°)"
                        : prefs.manobraRotation() + "°") + "  ·  trocar",
                "Tamanho da imagem: " + (prefs.manobraSize().isEmpty() ? "automático" : prefs.manobraSize().replace('x', '×'))
                        + "  ·  trocar",
                "Ver o que aconteceu na última ré",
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
                            case 3: chooseRotation(); break;
                            case 4: chooseSize(); break;
                            case 5: showLog(); break;
                            default: settings(); break;
                        }
                    }
                })
                .setNegativeButton("Fechar", null)
                .show();
    }

    private void chooseRotation() {
        final int[] vals = {-1, 0, 90, 180, 270};
        String[] names = {"Automático (o que a central diz)", "Sem girar", "90°", "180°", "270°"};
        int cur = 0;
        for (int i = 0; i < vals.length; i++) if (vals[i] == prefs.manobraRotation()) cur = i;
        new AlertDialog.Builder(this, AlertDialog.THEME_DEVICE_DEFAULT_DARK)
                .setTitle("Girar a imagem")
                .setSingleChoiceItems(names, cur, new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int which) {
                        prefs.setManobraRotation(vals[which]);
                        d.dismiss();
                        mirror();
                    }
                })
                .setNegativeButton("Fechar", null)
                .show();
    }

    private void chooseSize() {
        final String[] sizes = cams.sizes(camIdx);
        final String[] names = new String[sizes.length + 1];
        names[0] = "Automático";
        int cur = 0;
        for (int i = 0; i < sizes.length; i++) {
            names[i + 1] = sizes[i].replace('x', '×');
            if (sizes[i].equals(prefs.manobraSize())) cur = i + 1;
        }
        new AlertDialog.Builder(this, AlertDialog.THEME_DEVICE_DEFAULT_DARK)
                .setTitle(sizes.length == 0 ? "A câmera não informou os tamanhos" : "Tamanho da imagem")
                .setSingleChoiceItems(names, cur, new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int which) {
                        prefs.setManobraSize(which == 0 ? "" : sizes[which - 1]);
                        d.dismiss();
                        open();
                    }
                })
                .setNegativeButton("Fechar", null)
                .show();
    }

    private void chooseCamera() {
        cams.list();
        int n = cams.count();
        final String[] names = new String[n + 1];
        names[0] = "Escolher sozinho";
        for (int i = 0; i < n; i++) names[i + 1] = cams.name(i);
        new AlertDialog.Builder(this, AlertDialog.THEME_DEVICE_DEFAULT_DARK)
                .setTitle(n == 0 ? "A central não mostra câmeras" : "Câmera")
                .setSingleChoiceItems(names, prefs.manobraCamera() + 1, new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int which) {
                        prefs.setManobraCamera(which - 1);
                        camIdx = which - 1;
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
                Toast.makeText(this, "Libere \"Sobrepor a outros apps\" para o " + Car.NAME + " abrir sozinho",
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
            txt.setTextSize(Ui.t(14) * k);
            txt.setColor(0xFF56616C);
            c.drawText("Sensores: ainda sem leitura da central", cx, ry + 124 * u * 0.62f + 40 * k, txt);
        }
    }
}
