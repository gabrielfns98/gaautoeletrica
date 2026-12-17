package br.com.gaautoeletrica.c4launcher;

import android.app.Activity;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Painel esportivo: rotação, velocidade, temperatura, bateria, carga, coletor e 0–100 km/h. */
public class GaugeActivity extends Activity {
    private int accent;
    private float k = 1f;
    /** Central em pé (estilo Tesla): relógios em duas linhas e os números em duas fileiras de 3. */
    private boolean portrait;
    private final Handler handler = new Handler();
    private Prefs prefs;

    private GaugeView rpm, speed, coolant, volts;
    private TextView status;
    private TextView[] tiles;
    private TextView[] tileNotes;

    private int px(float dp) { return Ui.dp(this, dp * k); }

    /** Tela cheia: só metade do ajuste "Tamanho das letras" (inteiro não cabe nos quadros de baixo). */
    private float sp(float v) { return Ui.t(v, 0.5f) * k; }

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        requestWindowFeature(Window.FEATURE_NO_TITLE);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN | WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        Ui.loadFonts(this);
        prefs = new Prefs(this);
        accent = prefs.accent();
        float hDp = getResources().getDisplayMetrics().heightPixels / getResources().getDisplayMetrics().density;
        float wDp = getResources().getDisplayMetrics().widthPixels / getResources().getDisplayMetrics().density;
        k = Ui.scale(this);
        portrait = hDp > wDp;
        buildUi();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (Build.VERSION.SDK_INT >= 19) {
            getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                    | View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
        }
        Obd.sport = true;
        Obd.addListener(refresher);
        handler.post(ticker);
        if (!Obd.running && !Obd.userStopped && prefs.autoConnect()) ObdService.start(this);
        refresh();
    }

    @Override
    protected void onPause() {
        super.onPause();
        Obd.sport = false;
        Obd.removeListener(refresher);
        handler.removeCallbacks(ticker);
    }

    private final Runnable refresher = new Runnable() {
        @Override public void run() { refresh(); }
    };

    /** O cronômetro do 0–100 precisa andar mais rápido que as leituras. */
    private final Runnable ticker = new Runnable() {
        @Override public void run() {
            refreshSprint();
            handler.postDelayed(this, 100);
        }
    };

    private void buildUi() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundDrawable(new Backdrop(accent));
        root.setPadding(px(30), px(18), px(30), px(18));

        // Cabeçalho
        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout titles = new LinearLayout(this);
        titles.setOrientation(LinearLayout.VERTICAL);
        TextView kicker = Ui.text(this, "PAINEL ESPORTIVO · OBD2", sp(14), Ui.bold(), accent);
        Ui.tracking(kicker, 0.2f);
        titles.addView(kicker);
        status = Ui.text(this, "", sp(15), Ui.medium(), Ui.TEXT_DIM);
        status.setEllipsize(android.text.TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams stl = new LinearLayout.LayoutParams(-1, -2);
        stl.setMargins(0, px(4), 0, 0);
        titles.addView(status, stl);
        head.addView(titles, new LinearLayout.LayoutParams(0, -2, 1f));
        head.addView(button("ZERAR PICOS", new View.OnClickListener() {
            @Override public void onClick(View v) {
                rpm.resetPeak();
                speed.resetPeak();
                refresh();
            }
        }), buttonLp());
        head.addView(button("FECHAR", new View.OnClickListener() {
            @Override public void onClick(View v) { finish(); }
        }), buttonLp());
        root.addView(head, new LinearLayout.LayoutParams(-1, -2));

        // Relógios
        LinearLayout gauges = new LinearLayout(this);
        gauges.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams gl = new LinearLayout.LayoutParams(-1, 0, 1f);
        gl.setMargins(0, px(8), 0, px(8));
        root.addView(gauges, gl);
        rpm = new GaugeView(this, "ROTAÇÃO", "rpm", 0, 7000, 6200, 1000, 1000, 0, accent).withPeak();
        speed = new GaugeView(this, "VELOCIDADE", "km/h", 0, 220, Double.NaN, 20, 1, 0, accent).withPeak();
        coolant = new GaugeView(this, "MOTOR", "°C", 40, 130, 108, 30, 1, 0, accent);
        volts = new GaugeView(this, "BATERIA", "V", 10, 16, 15.2, 2, 1, 1, accent).redBelow(12);
        if (portrait) {
            // Em pé: rotação e velocidade grandes lado a lado; motor e bateria embaixo.
            gauges.setOrientation(LinearLayout.VERTICAL);
            LinearLayout big = new LinearLayout(this);
            big.setOrientation(LinearLayout.HORIZONTAL);
            big.addView(rpm, new LinearLayout.LayoutParams(0, -1, 1f));
            big.addView(speed, new LinearLayout.LayoutParams(0, -1, 1f));
            gauges.addView(big, new LinearLayout.LayoutParams(-1, 0, 1.3f));
            LinearLayout small = new LinearLayout(this);
            small.setOrientation(LinearLayout.HORIZONTAL);
            small.addView(coolant, new LinearLayout.LayoutParams(0, -1, 1f));
            small.addView(volts, new LinearLayout.LayoutParams(0, -1, 1f));
            gauges.addView(small, new LinearLayout.LayoutParams(-1, 0, 0.8f));
        } else {
            gauges.addView(rpm, new LinearLayout.LayoutParams(0, -1, 1.3f));
            LinearLayout mid = new LinearLayout(this);
            mid.setOrientation(LinearLayout.VERTICAL);
            mid.addView(coolant, new LinearLayout.LayoutParams(-1, 0, 1f));
            mid.addView(volts, new LinearLayout.LayoutParams(-1, 0, 1f));
            gauges.addView(mid, new LinearLayout.LayoutParams(0, -1, 0.7f));
            gauges.addView(speed, new LinearLayout.LayoutParams(0, -1, 1.3f));
        }

        // Números
        String[] names = {"CARGA DO MOTOR", "COLETOR", "ADMISSÃO", "CONSUMO", "0 A 100 KM/H", "PICOS"};
        // Em pé não cabem 6 lado a lado (os nomes eram cortados): duas fileiras de 3.
        int perRow = portrait ? 3 : names.length;
        LinearLayout row = null;
        tiles = new TextView[names.length];
        tileNotes = new TextView[names.length];
        for (int i = 0; i < names.length; i++) {
            if (i % perRow == 0) {
                row = new LinearLayout(this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                LinearLayout.LayoutParams rl = new LinearLayout.LayoutParams(-1, px(104));
                if (i > 0) rl.setMargins(0, px(10), 0, 0);
                root.addView(row, rl);
            }
            int col = i % perRow;
            LinearLayout c = new LinearLayout(this);
            c.setOrientation(LinearLayout.VERTICAL);
            c.setBackgroundDrawable(Ui.rect(Ui.PANEL, i == 4 ? Ui.alpha(accent, 0.55f) : Ui.LINE, Math.max(1, px(1)), px(14)));
            c.setPadding(px(16), px(12), px(14), px(10));
            TextView l = Ui.text(this, names[i], sp(12), Ui.bold(), Ui.TEXT_DIM);
            Ui.tracking(l, 0.14f);
            c.addView(l);
            tiles[i] = Ui.text(this, "--", sp(28), Ui.bold(), Ui.TEXT);
            LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(-2, 0, 1f);
            c.addView(tiles[i], tl);
            tiles[i].setGravity(Gravity.CENTER_VERTICAL);
            tileNotes[i] = Ui.text(this, "", sp(12), Ui.medium(), Ui.TEXT_FAINT);
            tileNotes[i].setEllipsize(android.text.TextUtils.TruncateAt.END);
            c.addView(tileNotes[i]);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -1, i == 4 && !portrait ? 1.25f : 1f);
            lp.setMargins(col == 0 ? 0 : px(6), 0, col == perRow - 1 ? 0 : px(6), 0);
            row.addView(c, lp);
        }
        tileNotes[4].setText("Pare o carro: começa sozinho");

        setContentView(root);
    }

    private LinearLayout.LayoutParams buttonLp() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, px(58));
        lp.setMargins(px(12), 0, 0, 0);
        return lp;
    }

    private View button(String label, View.OnClickListener click) {
        TextView t = Ui.text(this, label, sp(15), Ui.bold(), Ui.TEXT);
        Ui.tracking(t, 0.12f);
        t.setGravity(Gravity.CENTER);
        t.setPadding(px(22), 0, px(22), 0);
        t.setBackgroundDrawable(Ui.panel(this, accent, false));
        t.setClickable(true);
        t.setOnClickListener(click);
        return t;
    }

    private void refresh() {
        boolean connected = Obd.connected;
        ObdEngine.Reading r = connected ? Obd.last : null;
        String alert = connected ? Obd.alert : null;
        status.setText(alert != null ? "⚠ " + alert
                : connected ? "Conectado · leituras mais rápidas enquanto este painel está aberto"
                : Obd.running ? Obd.status : "OBD2 desconectado · abra o computador de bordo para conectar");
        status.setTextColor(alert != null ? ObdActivity.ALERT_COLOR : Ui.TEXT_DIM);

        rpm.setValue(r == null ? Double.NaN : r.rpm);
        speed.setValue(r == null ? Double.NaN : r.speed);
        coolant.setValue(r == null ? Double.NaN : r.coolant);
        volts.setValue(r == null ? Double.NaN : r.volts);

        tiles[0].setText(r == null ? "--" : Ui.num(r.load, 0) + " %");
        if (r != null && r.usingMaf) {
            tiles[1].setText(Ui.num(r.maf, 1) + " g/s");
            tileNotes[1].setText("Fluxo de ar (MAF)");
        } else {
            tiles[1].setText(r == null ? "--" : Ui.num(r.map, 0) + " kPa");
            tileNotes[1].setText(r == null || Double.isNaN(r.map) ? "Pressão do coletor"
                    : r.map < 40 ? "Vácuo (pé leve)" : r.map > 90 ? "Pé no fundo" : "Pressão do coletor");
        }
        tiles[2].setText(r == null ? "--" : Ui.num(r.iat, 0) + " °C");
        tileNotes[2].setText("Ar que entra no motor");
        double kmL = connected ? Obd.instantKmL() : Double.NaN;
        if (r != null && r.fuelCut) {
            tiles[3].setText("∞ km/L");
            tileNotes[3].setText("Corte de combustível");
        } else if (connected && Double.isNaN(kmL)) {
            tiles[3].setText(Ui.num(Obd.lph, 1) + " L/h");
            tileNotes[3].setText("Parado");
        } else {
            tiles[3].setText(connected ? Ui.num(Math.min(kmL, 99), 1) + " km/L" : "--");
            tileNotes[3].setText("Instantâneo");
        }
        tiles[5].setText(Double.isNaN(rpm.peak()) ? "--" : Ui.num(rpm.peak(), 0) + " rpm");
        tileNotes[5].setText(Double.isNaN(speed.peak()) ? "Rotação e velocidade máximas"
                : "Velocidade máxima " + Ui.num(speed.peak(), 0) + " km/h");
        refreshSprint();
    }

    private void refreshSprint() {
        Sprint s = Obd.sprint;
        long run = Obd.connected ? s.running(System.currentTimeMillis()) : -1;
        if (run >= 0) {
            tiles[4].setText(secs(run));
            tiles[4].setTextColor(accent);
            tileNotes[4].setText("Cronometrando…");
        } else {
            tiles[4].setText(s.lastMs < 0 ? "--" : secs(s.lastMs));
            tiles[4].setTextColor(Ui.TEXT);
            tileNotes[4].setText(s.bestMs < 0 ? "Pare o carro: começa sozinho ao sair"
                    : "Melhor: " + secs(s.bestMs) + " · aproximado");
        }
    }

    private static String secs(long ms) { return Ui.num(ms / 1000.0, 1) + " s"; }
}
