package br.com.gaautoeletrica.c4launcher;

import android.app.Activity;
import android.app.AlertDialog;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.content.ActivityNotFoundException;
import android.content.DialogInterface;
import android.content.Intent;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.SystemClock;
import android.provider.Settings;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.TextView;
import android.widget.Toast;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** Computador de bordo: consumo instantâneo, viagem, tanque, sensores e histórico. */
public class ObdActivity extends Activity {
    private static final int DIALOG_THEME = AlertDialog.THEME_DEVICE_DEFAULT_DARK;
    static final int ALERT_COLOR = 0xFFFFB020;
    /** Verde de "tudo certo" (conectado, teste pronto). */
    static final int OK_COLOR = 0xFF3EE0B0;

    private Prefs prefs;
    private TripStore store;
    private int accent;
    private float k = 1f;
    private final Handler handler = new Handler();

    private TextView statusText, connectLabel, moreLabel, faultLabel;
    private View statusDot;
    private TextView instValue, instUnit, instNote;
    private Sparkline spark;
    private TextView tripAvg, tankAvg;
    private TextView[] tripRows, tankRows;
    private TextView[] gaugeValues;
    /** Cartão da temperatura de fora: só aparece nos carros que informam. */
    private View ambientCard;
    private View dashboard, historyView;
    private TextView historySummary, historyEmpty;
    private HistoryAdapter historyAdapter;
    private long maintAt;
    private int maintDue;

    private int px(float dp) { return Ui.dp(this, dp * k); }

    /** Tela cheia: só metade do ajuste "Tamanho das letras" (inteiro não cabe nos quadros). */
    private float sp(float v) { return Ui.t(v, 0.5f) * k; }

    // ------------------------------------------------------------ ciclo de vida

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        requestWindowFeature(Window.FEATURE_NO_TITLE);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
        Ui.loadFonts(this);
        prefs = new Prefs(this);
        store = TripStore.get(this);
        accent = prefs.accent();
        float hDp = getResources().getDisplayMetrics().heightPixels / getResources().getDisplayMetrics().density;
        float wDp = getResources().getDisplayMetrics().widthPixels / getResources().getDisplayMetrics().density;
        portrait = hDp > wDp;
        k = portrait ? Math.max(0.55f, Math.min(1.6f, Math.min(hDp / 1024f, wDp / 768f)))
                : Math.max(0.55f, Math.min(1.25f, Math.min(hDp / 720f, wDp / 1280f)));
        buildUi();
        handleOpen(getIntent());
    }

    @Override
    protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        handleOpen(i);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (Build.VERSION.SDK_INT >= 19) {
            getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                    | View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
        }
        Obd.addListener(refresher);
        handler.post(ticker);
        // Abriu a tela do OBD2: se o Bluetooth da central estiver desligado, o serviço liga (como o Torque).
        if (!openedFor && !prefs.obdConfigured() || Prefs.BT.equals(prefs.obdKind()) || Prefs.BLE.equals(prefs.obdKind())) {
            Obd.btWanted = true;
            if (Obd.running && !Obd.connected) ObdService.kick();
        }
        if (!prefs.obdConfigured() && !prefs.autoConnect() && !openedFor) {
            handler.postDelayed(new Runnable() {
                @Override public void run() { if (!isFinishing() && !prefs.obdConfigured()) chooseAdapter(); }
            }, 400);
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        Obd.removeListener(refresher);
        handler.removeCallbacks(ticker);
    }

    private final Runnable refresher = new Runnable() {
        @Override public void run() { refresh(); }
    };

    private final Runnable ticker = new Runnable() {
        @Override public void run() {
            refresh();
            handler.postDelayed(this, 1000);
        }
    };

    // ------------------------------------------------------------ interface

    /** Tela em pé (centrais estilo Tesla): os cartões ficam um embaixo do outro. */
    private boolean portrait;

    private void buildUi() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundDrawable(new Backdrop(accent));
        root.setPadding(px(36), px(24), px(30), px(22));

        root.addView(buildHeader(), new LinearLayout.LayoutParams(-1, -2));

        FrameLayout body = new FrameLayout(this);
        LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(-1, 0, 1f);
        bl.setMargins(0, px(18), 0, 0);
        root.addView(body, bl);

        dashboard = buildDashboard();
        body.addView(dashboard, new FrameLayout.LayoutParams(-1, -1));
        historyView = buildHistory();
        historyView.setVisibility(View.GONE);
        body.addView(historyView, new FrameLayout.LayoutParams(-1, -1));

        setContentView(root);
        refresh();
    }

    private View buildHeader() {
        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);

        LinearLayout titles = new LinearLayout(this);
        titles.setOrientation(LinearLayout.VERTICAL);
        TextView kicker = Ui.text(this, "COMPUTADOR DE BORDO · OBD2", sp(14), Ui.bold(), accent);
        Ui.tracking(kicker, 0.2f);
        titles.addView(kicker);
        TextView title = Ui.text(this, "Consumo", sp(34), Ui.medium(), Ui.TEXT);
        LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(-2, -2);
        tl.setMargins(0, px(4), 0, 0);
        titles.addView(title, tl);

        LinearLayout status = new LinearLayout(this);
        status.setOrientation(LinearLayout.HORIZONTAL);
        status.setGravity(Gravity.CENTER_VERTICAL);
        statusDot = new View(this);
        status.addView(statusDot, new LinearLayout.LayoutParams(px(9), px(9)));
        statusText = Ui.text(this, "", sp(14), Ui.medium(), Ui.TEXT_DIM);
        statusText.setEllipsize(android.text.TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(-2, -2);
        sl.setMargins(px(8), 0, 0, 0);
        status.addView(statusText, sl);
        LinearLayout.LayoutParams stl = new LinearLayout.LayoutParams(-1, -2);
        stl.setMargins(0, px(6), 0, 0);
        titles.addView(status, stl);
        head.addView(titles, new LinearLayout.LayoutParams(0, -2, 1f));

        View connect = headButton(Glyph.PLUG, "CONECTAR");
        connectLabel = (TextView) ((ViewGroup) connect).getChildAt(1);
        connect.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (Obd.running) {
                    Obd.userStopped = true;
                    ObdService.stop(ObdActivity.this);
                } else if (!prefs.obdConfigured() && !prefs.autoConnect()) {
                    chooseAdapter();
                } else {
                    Obd.userStopped = false;
                    ObdService.start(ObdActivity.this);
                }
                handler.postDelayed(refresher, 300);
            }
        });
        head.addView(connect, buttonLp());

        View sport = headButton(Glyph.GAUGE, "ESPORTIVO");
        sport.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { startActivity(new Intent(ObdActivity.this, GaugeActivity.class)); }
        });
        head.addView(sport, buttonLp());

        View more = headButton(Glyph.MORE, "MAIS");
        moreLabel = (TextView) ((ViewGroup) more).getChildAt(1);
        more.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { showMore(); }
        });
        head.addView(more, buttonLp());

        View faults = headButton(Glyph.ENGINE, "FALHAS");
        faultLabel = (TextView) ((ViewGroup) faults).getChildAt(1);
        faults.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { showFaults(); }
        });
        head.addView(faults, buttonLp());

        View settings = headButton(Glyph.SETTINGS, "AJUSTES");
        settings.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { showSettings(); }
        });
        head.addView(settings, buttonLp());

        View close = headButton(Glyph.CLOSE, null);
        close.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { finish(); }
        });
        LinearLayout.LayoutParams cl = buttonLp();
        cl.setMargins(px(12), 0, 0, 0);
        head.addView(close, cl);
        if (!portrait) return head;

        // Em pé: título e fechar numa linha, os botões dividindo a linha de baixo.
        View[] kids = new View[head.getChildCount()];
        for (int i = 0; i < kids.length; i++) kids[i] = head.getChildAt(i);
        head.removeAllViews();
        LinearLayout outer = new LinearLayout(this);
        outer.setOrientation(LinearLayout.VERTICAL);
        head.addView(kids[0], new LinearLayout.LayoutParams(0, -2, 1f));
        head.addView(kids[kids.length - 1], buttonLp());
        outer.addView(head, new LinearLayout.LayoutParams(-1, -2));
        LinearLayout btns = new LinearLayout(this);
        btns.setOrientation(LinearLayout.HORIZONTAL);
        for (int i = 1; i < kids.length - 1; i++) {
            LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(0, buttonLp().height, 1f);
            bl.setMargins(i == 1 ? 0 : px(5), 0, i == kids.length - 2 ? 0 : px(5), 0);
            kids[i].setPadding(px(6), 0, px(6), 0);
            ViewGroup g = (ViewGroup) kids[i];
            if (g.getChildCount() > 1) ((TextView) g.getChildAt(1)).setTextSize(android.util.TypedValue.COMPLEX_UNIT_DIP, sp(13));
            btns.addView(kids[i], bl);
        }
        LinearLayout.LayoutParams bsl = new LinearLayout.LayoutParams(-1, -2);
        bsl.setMargins(0, px(14), 0, 0);
        outer.addView(btns, bsl);
        return outer;
    }

    private LinearLayout.LayoutParams buttonLp() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, px(64));
        lp.setMargins(px(12), 0, 0, 0);
        return lp;
    }

    private View headButton(int glyph, String label) {
        LinearLayout b = new LinearLayout(this);
        b.setOrientation(LinearLayout.HORIZONTAL);
        b.setGravity(Gravity.CENTER);
        b.setPadding(px(20), 0, px(22), 0);
        b.setBackgroundDrawable(Ui.panel(this, accent, false));
        b.setClickable(true);
        b.addView(new Glyph(this, glyph, accent), new LinearLayout.LayoutParams(px(24), px(24)));
        if (label == null) { // só o ícone
            b.setPadding(px(20), 0, px(20), 0);
            return b;
        }
        TextView t = Ui.text(this, label, sp(15), Ui.bold(), Ui.TEXT);
        Ui.tracking(t, 0.12f);
        LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(-2, -2);
        l.setMargins(px(10), 0, 0, 0);
        b.addView(t, l);
        return b;
    }

    private LinearLayout card(boolean accentEdge) {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setBackgroundDrawable(Ui.rect(Ui.PANEL, accentEdge ? Ui.alpha(accent, 0.55f) : Ui.LINE,
                Math.max(1, px(1)), px(14)));
        c.setPadding(px(24), px(20), px(24), px(18));
        return c;
    }

    private TextView label(String s) {
        TextView t = Ui.text(this, s, sp(13), Ui.bold(), Ui.TEXT_DIM);
        Ui.tracking(t, 0.16f);
        return t;
    }

    private View buildDashboard() {
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        // Em pé: o consumo instantâneo ocupa a largura toda em cima; viagem e tanque embaixo.
        LinearLayout row2 = portrait ? new LinearLayout(this) : row;
        col.addView(row, new LinearLayout.LayoutParams(-1, 0, portrait ? 0.5f : 1f));
        if (portrait) {
            row2.setOrientation(LinearLayout.HORIZONTAL);
            LinearLayout.LayoutParams r2 = new LinearLayout.LayoutParams(-1, 0, 1.4f);
            r2.setMargins(0, px(14), 0, 0);
            col.addView(row2, r2);
        }

        // Consumo instantâneo
        LinearLayout inst = card(true);
        inst.addView(label("CONSUMO INSTANTÂNEO"));
        LinearLayout val = new LinearLayout(this);
        val.setOrientation(LinearLayout.HORIZONTAL);
        val.setGravity(Gravity.BOTTOM);
        instValue = Ui.text(this, "--", sp(92), Ui.light(), Ui.TEXT);
        val.addView(instValue);
        instUnit = Ui.text(this, "km/L", sp(24), Ui.medium(), accent);
        LinearLayout.LayoutParams ul = new LinearLayout.LayoutParams(-2, -2);
        ul.setMargins(px(12), 0, 0, px(14));
        val.addView(instUnit, ul);
        LinearLayout.LayoutParams vl = new LinearLayout.LayoutParams(-2, -2);
        vl.setMargins(0, px(6), 0, 0);
        inst.addView(val, vl);
        instNote = Ui.text(this, "", sp(14), Ui.medium(), Ui.TEXT_FAINT);
        inst.addView(instNote);
        spark = new Sparkline(this, accent);
        LinearLayout.LayoutParams spl = new LinearLayout.LayoutParams(-1, 0, 1f);
        spl.setMargins(0, px(16), 0, 0);
        inst.addView(spark, spl);
        row.addView(inst, cardLp(1.3f, 0, portrait ? 0 : 7));

        // Viagem
        LinearLayout trip = card(false);
        trip.addView(cardHeader("VIAGEM ATUAL", "ZERAR", new View.OnClickListener() {
            @Override public void onClick(View v) { confirmResetTrip(); }
        }));
        tripAvg = bigAverage(trip);
        tripRows = rows(trip, new String[]{"Distância", "Combustível", "Tempo", "Velocidade média", "Custo", "Custo por km",
                "Nota de direção"});
        View scoreRow = (View) tripRows[6].getParent();
        scoreRow.setClickable(true);
        scoreRow.setBackgroundDrawable(Ui.panel(this, accent, false));
        scoreRow.setPadding(px(8), 0, px(8), 0);
        scoreRow.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { showScore(); }
        });
        tripRows[6].setTextColor(accent);
        row2.addView(trip, cardLp(1f, portrait ? 0 : 7, 7));

        // Tanque
        LinearLayout tank = card(false);
        tank.addView(cardHeader("DESDE O ABASTECIMENTO", "ABASTECI", new View.OnClickListener() {
            @Override public void onClick(View v) { showRefuel(); }
        }));
        tankAvg = bigAverage(tank);
        tankRows = rows(tank, new String[]{"Distância", "Combustível", "Custo", "Custo por km", "No tanque", "Autonomia"});
        // Tocar em "No tanque" ou "Autonomia": informar quanto tem agora (sem precisar encher);
        // se a conta do tanque já zerou (abastecimento não marcado), zera o abastecimento.
        for (int i = 4; i <= 5; i++) {
            View tankRow = (View) tankRows[i].getParent();
            tankRow.setClickable(true);
            tankRow.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { showLevel(); }
            });
        }
        row2.addView(tank, cardLp(1f, 7, 0));

        // Sensores
        LinearLayout gauges = new LinearLayout(this);
        gauges.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams gl = new LinearLayout.LayoutParams(-1, px(104));
        gl.setMargins(0, px(14), 0, 0);
        col.addView(gauges, gl);
        // Em pé: 3 sensores por linha.
        LinearLayout gauges2 = gauges;
        if (portrait) {
            gauges2 = new LinearLayout(this);
            gauges2.setOrientation(LinearLayout.HORIZONTAL);
            LinearLayout.LayoutParams gl2 = new LinearLayout.LayoutParams(-1, px(86));
            gl2.setMargins(0, px(12), 0, 0);
            col.addView(gauges2, gl2);
            gl.height = px(86);
        }
        String[][] g = {{"ROTAÇÃO", "rpm"}, {"MOTOR", "°C"}, {"LÁ FORA", "°C"}, {"BATERIA", "V"}, {"CARGA", "%"},
                {"ADMISSÃO", "°C"}, {"ETANOL", "%"}};
        gaugeValues = new TextView[g.length];
        for (int i = 0; i < g.length; i++) {
            LinearLayout c = card(false);
            c.setPadding(px(18), px(14), px(16), px(12));
            c.addView(label(g[i][0]));
            c.addView(new View(this), new LinearLayout.LayoutParams(1, 0, 1f));
            LinearLayout v = new LinearLayout(this);
            v.setOrientation(LinearLayout.HORIZONTAL);
            v.setGravity(Gravity.BOTTOM);
            gaugeValues[i] = Ui.text(this, "--", sp(32), Ui.bold(), Ui.TEXT);
            v.addView(gaugeValues[i]);
            TextView u = Ui.text(this, g[i][1], sp(15), Ui.medium(), Ui.TEXT_FAINT);
            LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(-2, -2);
            l.setMargins(px(6), 0, 0, px(4));
            v.addView(u, l);
            c.addView(v);
            if (i == 2) {
                ambientCard = c;
                c.setVisibility(Obd.ambientSeen ? View.VISIBLE : View.GONE);
            }
            if (portrait) {
                // 4 em cima (3 quando o carro não informa a temperatura de fora) e 3 embaixo.
                boolean top = i < 4;
                int pos = top ? i : i - 4, last = top ? 3 : g.length - 5;
                (top ? gauges : gauges2).addView(c, cardLp(1f, pos == 0 ? 0 : 6, pos == last ? 0 : 6));
            } else {
                gauges.addView(c, cardLp(1f, i == 0 ? 0 : 6, i == g.length - 1 ? 0 : 6));
            }
        }
        return col;
    }

    private LinearLayout.LayoutParams cardLp(float weight, int left, int right) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -1, weight);
        lp.setMargins(px(left), 0, px(right), 0);
        return lp;
    }

    private View cardHeader(String title, String button, View.OnClickListener click) {
        LinearLayout h = new LinearLayout(this);
        h.setOrientation(LinearLayout.HORIZONTAL);
        h.setGravity(Gravity.CENTER_VERTICAL);
        h.addView(label(title), new LinearLayout.LayoutParams(0, -2, 1f));
        TextView b = Ui.text(this, button, sp(13), Ui.bold(), accent);
        Ui.tracking(b, 0.14f);
        b.setGravity(Gravity.CENTER);
        b.setPadding(px(14), 0, px(14), 0);
        b.setBackgroundDrawable(Ui.panel(this, accent, true));
        b.setClickable(true);
        b.setOnClickListener(click);
        h.addView(b, new LinearLayout.LayoutParams(-2, px(40)));
        return h;
    }

    private TextView bigAverage(LinearLayout card) {
        LinearLayout v = new LinearLayout(this);
        v.setOrientation(LinearLayout.HORIZONTAL);
        v.setGravity(Gravity.BOTTOM);
        TextView avg = Ui.text(this, "--", sp(50), Ui.bold(), Ui.TEXT);
        v.addView(avg);
        TextView u = Ui.text(this, "km/L média", sp(16), Ui.medium(), accent);
        LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(-2, -2);
        l.setMargins(px(10), 0, 0, px(8));
        v.addView(u, l);
        LinearLayout.LayoutParams vl = new LinearLayout.LayoutParams(-2, -2);
        vl.setMargins(0, px(10), 0, 0);
        card.addView(v, vl);
        card.addView(new View(this), new LinearLayout.LayoutParams(1, 0, 1f));
        return avg;
    }

    private TextView[] rows(LinearLayout card, String[] labels) {
        TextView[] out = new TextView[labels.length];
        for (int i = 0; i < labels.length; i++) {
            LinearLayout r = new LinearLayout(this);
            r.setOrientation(LinearLayout.HORIZONTAL);
            r.setGravity(Gravity.CENTER_VERTICAL);
            r.addView(Ui.text(this, labels[i], sp(16), Ui.medium(), Ui.TEXT_DIM), new LinearLayout.LayoutParams(0, -2, 1f));
            out[i] = Ui.text(this, "--", sp(18), Ui.bold(), Ui.TEXT);
            r.addView(out[i]);
            LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(-1, px(34));
            card.addView(r, l);
            if (i < labels.length - 1) {
                View line = new View(this);
                line.setBackgroundColor(Ui.LINE);
                card.addView(line, new LinearLayout.LayoutParams(-1, Math.max(1, px(1) / 2)));
            }
        }
        return out;
    }

    private View buildHistory() {
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);

        LinearLayout summary = card(true);
        summary.setPadding(px(24), px(16), px(24), px(16));
        summary.addView(cardHeader("ÚLTIMOS 30 DIAS", "VOLTAR", new View.OnClickListener() {
            @Override public void onClick(View v) { toggleHistory(); }
        }));
        historySummary = Ui.text(this, "", sp(22), Ui.medium(), Ui.TEXT);
        LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(-2, -2);
        sl.setMargins(0, px(8), 0, 0);
        summary.addView(historySummary, sl);
        col.addView(summary, new LinearLayout.LayoutParams(-1, -2));

        FrameLayout listBox = new FrameLayout(this);
        LinearLayout.LayoutParams ll = new LinearLayout.LayoutParams(-1, 0, 1f);
        ll.setMargins(0, px(14), 0, 0);
        col.addView(listBox, ll);

        ListView list = new ListView(this);
        list.setDivider(new android.graphics.drawable.ColorDrawable(0));
        list.setDividerHeight(px(10));
        list.setSelector(new android.graphics.drawable.ColorDrawable(0));
        historyAdapter = new HistoryAdapter();
        list.setAdapter(historyAdapter);
        listBox.addView(list, new FrameLayout.LayoutParams(-1, -1));

        historyEmpty = Ui.text(this, "Nenhuma viagem registrada ainda.\nA viagem é salva aqui quando o carro fica "
                + "desligado por mais de 20 minutos ou quando você toca em ZERAR.", sp(17), Ui.medium(), Ui.TEXT_FAINT);
        historyEmpty.setSingleLine(false);
        historyEmpty.setGravity(Gravity.CENTER);
        listBox.addView(historyEmpty, new FrameLayout.LayoutParams(-1, -1));
        return col;
    }

    // ------------------------------------------------------------ dados na tela

    private void refresh() {
        boolean connected = Obd.connected;
        boolean running = Obd.running;
        statusDot.setBackgroundDrawable(Ui.rect(connected ? 0xFF3EE0B0 : running ? 0xFFFFB13B : Ui.TEXT_FAINT,
                0, 0, px(5)));
        String status = !prefs.obdConfigured()
                ? (running ? Obd.status : "Nenhum adaptador escolhido · toque em CONECTAR")
                : connected ? "Conectado · " + Obd.info
                : running ? Obd.status
                : "Desconectado";
        String alert = connected ? Obd.alert : null;
        statusText.setText(alert != null ? "⚠ " + alert : status);
        statusText.setTextColor(alert != null ? ALERT_COLOR : Ui.TEXT_DIM);
        connectLabel.setText(running ? "DESCONECTAR" : "CONECTAR");
        ObdEngine.Reading lr = connected ? Obd.last : null;
        boolean mil = lr != null && lr.mil;
        faultLabel.setText(mil && lr.dtcCount > 0 ? "FALHAS (" + lr.dtcCount + ")" : "FALHAS");
        faultLabel.setTextColor(mil ? ALERT_COLOR : Ui.TEXT);
        long now = System.currentTimeMillis();
        if (now - maintAt > 30000) {
            maintAt = now;
            maintDue = Maint.countDue(prefs.maintItems(), prefs.odometer(store), now);
        }
        moreLabel.setText(maintDue > 0 ? "MAIS (" + maintDue + ")" : "MAIS");
        moreLabel.setTextColor(maintDue > 0 ? ALERT_COLOR : Ui.TEXT);
        maybeShowSummary(this, false);

        if (dashboard.getVisibility() == View.VISIBLE) refreshDashboard(connected);
        else refreshHistory();
    }

    private void refreshDashboard(boolean connected) {
        ObdEngine.Reading r = connected ? Obd.last : null;
        double kmL = connected ? Obd.instantKmL() : Double.NaN;
        if (r != null && r.fuelCut) {
            instValue.setText("∞");
            instUnit.setText("km/L");
        } else if (connected && Double.isNaN(kmL)) {
            instValue.setText(Ui.num(Obd.lph, 1));
            instUnit.setText("L/h");
        } else {
            instValue.setText(Ui.num(kmL > 99 ? 99 : kmL, 1));
            instUnit.setText("km/L");
        }
        String fuel = Fuel.NAMES[prefs.fuelType()].split(" ")[0];
        if (r == null) {
            instNote.setText(prefs.obdConfigured() ? "Aguardando conexão com o carro" : "Escolha o adaptador OBD2 para começar");
        } else if (r.fuelCut) {
            instNote.setText("Corte de combustível (freio-motor) · " + fuel);
        } else if (Double.isNaN(kmL)) {
            instNote.setText("Parado · consumo em litros por hora · " + fuel);
        } else {
            instNote.setText((r.usingMaf ? "Sensor de fluxo de ar (MAF)" : "Estimado pela pressão do coletor (MAP)") + " · " + fuel);
        }
        spark.setValues(Obd.sparkline());

        Accum t = store.trip, tk = store.tank;
        tripAvg.setText(Ui.num(t.kmPerLiter(), 1));
        tripRows[0].setText(Ui.num(t.km, 1) + " km");
        boolean idled = t.idleSec >= 60 && t.idleLiters >= 0.01;
        tripRows[1].setText(Ui.num(t.liters, 2) + " L"
                + (idled ? "  (" + Ui.num(t.idleLiters, 2) + " L parado)" : ""));
        tripRows[2].setText(Ui.duration(t.seconds) + (idled ? "  (" + Ui.duration(t.idleSec) + " parado)" : ""));
        double tripCost = t.liters * prefs.price(t.fuelType);
        tripRows[3].setText(t.seconds > 60 ? Ui.num(t.km / (t.seconds / 3600.0), 0) + " km/h" : "--");
        tripRows[4].setText(Ui.money(tripCost));
        tripRows[5].setText(t.km >= 1 ? Ui.money(tripCost / t.km) : "--");
        Eco.Score sc = Eco.score(t);
        tripRows[6].setText(sc == null ? "depois de 1 km" : sc.value + " · " + sc.label);

        tankAvg.setText(Ui.num(tk.kmPerLiter(), 1));
        tankRows[0].setText(Ui.num(tk.km, 1) + " km");
        tankRows[1].setText(Ui.num(tk.liters, 2) + " L");
        double tankCost = tk.liters * prefs.price(tk.fuelType);
        tankRows[2].setText(Ui.money(tankCost));
        tankRows[3].setText(tk.km >= 1 ? Ui.money(tankCost / tk.km) : "--");
        FuelInfo fi = FuelInfo.get(prefs, store, r);
        String fuelName = Fuel.NAMES[tk.fuelType].split(" ")[0];
        tankRows[4].setText(Double.isNaN(fi.litersLeft) ? fuelName : fuelName + " · " + Ui.num(fi.litersLeft, 0) + " L");
        // Conta do tanque zerada com o carro andando = abastecimento que não foi marcado.
        tankRows[5].setText(fi.refuelMissed ? "abasteceu? toque aqui"
                : Double.isNaN(fi.rangeKm) ? "toque para informar" : "≈ " + Ui.num(fi.rangeKm, 0) + " km");
        tankRows[5].setTextColor(Double.isNaN(fi.rangeKm) ? accent : Ui.TEXT);

        gaugeValues[0].setText(r == null ? "--" : Ui.num(r.rpm, 0));
        gaugeValues[1].setText(r == null ? "--" : Ui.num(r.coolant, 0));
        gaugeValues[2].setText(r == null ? "--" : Ui.num(r.ambient, 0));
        gaugeValues[3].setText(r == null ? "--" : Ui.num(r.volts, 1));
        gaugeValues[4].setText(r == null ? "--" : Ui.num(r.load, 0));
        gaugeValues[5].setText(r == null ? "--" : Ui.num(r.iat, 0));
        gaugeValues[6].setText(r == null ? "--" : Ui.num(r.ethanol, 0));
        int amb = Obd.ambientSeen ? View.VISIBLE : View.GONE;
        if (ambientCard != null && ambientCard.getVisibility() != amb) ambientCard.setVisibility(amb);
    }

    private void refreshHistory() {
        long now = System.currentTimeMillis();
        double[] m = store.lastDays(30, now);
        double avg = m[1] >= 0.02 ? m[0] / m[1] : Double.NaN;
        historySummary.setText(Ui.num(m[0], 0) + " km   ·   " + Ui.num(m[1], 1) + " L   ·   média "
                + Ui.num(avg, 1) + " km/L   ·   " + Ui.money(m[1] * prefs.price(prefs.fuelType())));
        historyAdapter.items = store.historySnapshot();
        historyAdapter.notifyDataSetChanged();
        historyEmpty.setVisibility(historyAdapter.items.isEmpty() ? View.VISIBLE : View.GONE);
    }

    private final class HistoryAdapter extends BaseAdapter {
        List<Accum> items = new ArrayList<>();
        private final SimpleDateFormat day = new SimpleDateFormat("EEE dd/MM · HH:mm", Ui.PT_BR);

        @Override public int getCount() { return items.size(); }
        @Override public Object getItem(int i) { return items.get(i); }
        @Override public long getItemId(int i) { return i; }

        @Override
        public View getView(int i, View convert, ViewGroup parent) {
            LinearLayout row;
            if (convert instanceof LinearLayout) {
                row = (LinearLayout) convert;
            } else {
                row = new LinearLayout(ObdActivity.this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setPadding(px(24), 0, px(24), 0);
                row.setBackgroundDrawable(Ui.rect(Ui.PANEL, Ui.LINE, Math.max(1, px(1)), px(12)));
                row.setMinimumHeight(px(74));
                row.addView(Ui.text(ObdActivity.this, "", sp(18), Ui.medium(), Ui.TEXT), new LinearLayout.LayoutParams(0, -2, 1.6f));
                float[] w = {1f, 1f, 1.1f, 1f};
                for (int c = 0; c < 4; c++) {
                    TextView t = Ui.text(ObdActivity.this, "", sp(c == 2 ? 22 : 18), c == 2 ? Ui.bold() : Ui.medium(),
                            c == 2 ? accent : Ui.TEXT_DIM);
                    t.setGravity(Gravity.RIGHT | Gravity.CENTER_VERTICAL);
                    row.addView(t, new LinearLayout.LayoutParams(0, -2, w[c]));
                }
                row.setLayoutParams(new ListView.LayoutParams(-1, px(74)));
            }
            Accum a = items.get(i);
            String d = day.format(new Date(a.startedAt));
            Eco.Score sc = Eco.score(a);
            ((TextView) row.getChildAt(0)).setText(d.substring(0, 1).toUpperCase(Ui.PT_BR) + d.substring(1)
                    + "   ·   " + Ui.duration(a.seconds) + (sc == null ? "" : "   ·   nota " + sc.value));
            ((TextView) row.getChildAt(1)).setText(Ui.num(a.km, 1) + " km");
            ((TextView) row.getChildAt(2)).setText(Ui.num(a.liters, 2) + " L");
            ((TextView) row.getChildAt(3)).setText(Ui.num(a.kmPerLiter(), 1) + " km/L");
            ((TextView) row.getChildAt(4)).setText(Ui.money(a.liters * prefs.price(a.fuelType)));
            return row;
        }
    }

    // ------------------------------------------------------------ ações

    private void confirmResetTrip() {
        new AlertDialog.Builder(this, DIALOG_THEME)
                .setTitle("Zerar a viagem atual?")
                .setMessage("Ela vai para o histórico (se tiver mais de 300 m) e uma nova viagem começa.")
                .setPositiveButton("ZERAR", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        store.resetTrip(System.currentTimeMillis(), prefs.fuelType());
                        refresh();
                    }
                })
                .setNegativeButton("CANCELAR", null)
                .show();
    }

    /**
     * Quanto tem no tanque agora, olhando o painel do carro: o C4 não manda o nível do tanque
     * pelo OBD2, e sem isso a autonomia só aparecia depois de encher o tanque. Não zera as contas
     * "desde o abastecimento": guarda o início como o que tem agora mais o que já foi gasto.
     * Se a conta do tanque já passou do que havia (abasteceu e não marcou), zera.
     */
    private void showLevel() {
        showLevel(FuelInfo.get(prefs, store, Obd.connected ? Obd.last : null).refuelMissed);
    }

    /** @param reset zera a conta "desde o abastecimento" (abasteceu e não marcou em ABASTECI). */
    private void showLevel(final boolean reset) {
        final String[] items = reset
                ? new String[]{"Cheio (acabei de encher)", "3/4", "Meio tanque", "1/4", "Na reserva (luz acesa)",
                        "Digitar a autonomia que o painel do carro mostra (km)", "Não sei"}
                : new String[]{"Cheio", "3/4", "Meio tanque", "1/4", "Na reserva (luz acesa)",
                        "Digitar a autonomia que o painel do carro mostra (km)"};
        final double[] liters = {FuelPlan.TANK_L, FuelPlan.TANK_L * 0.75, FuelPlan.TANK_L * 0.5, FuelPlan.TANK_L * 0.25, 7};
        new AlertDialog.Builder(this, DIALOG_THEME)
                .setTitle(reset ? "Zerar: quanto tem no tanque agora?" : "Quanto tem no tanque agora?")
                .setItems(items, new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        if (w < liters.length) setLevel(liters[w], reset);
                        else if (w == liters.length) askDashRange(reset);
                        else setLevel(Double.NaN, true); // "Não sei": zera e a autonomia fica para depois
                    }
                })
                .setNegativeButton("CANCELAR", null)
                .show();
    }

    /** A autonomia que o computador de bordo do carro mostra vira litros pelo consumo medido aqui. */
    private void askDashRange(final boolean reset) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(px(28), px(12), px(28), 0);
        box.addView(fieldLabel("Autonomia no painel do carro (km)"));
        final EditText km = numberField("Ex.: 320", "");
        box.addView(km);
        new AlertDialog.Builder(this, DIALOG_THEME)
                .setTitle("Autonomia do painel")
                .setView(box)
                .setPositiveButton("SALVAR", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        double k = parse(km.getText().toString());
                        if (!(k > 0)) return;
                        // Zerando, o tanque novo ainda não tem km: vale a média medida, como na autonomia.
                        Accum basis = reset ? new Accum(System.currentTimeMillis(), prefs.fuelType()) : store.tankSnapshot();
                        double kmL = FuelPlan.rangeKmL(basis, FuelPlan.measured(store.allTrips()));
                        setLevel(Math.min(FuelPlan.TANK_L, k / kmL), reset);
                    }
                })
                .setNegativeButton("CANCELAR", null)
                .show();
    }

    /**
     * @param litersNow litros no tanque agora (NaN = não sabe)
     * @param reset zera antes a conta "desde o abastecimento", sem calibrar (abasteceu e não marcou)
     */
    private void setLevel(double litersNow, boolean reset) {
        if (reset) {
            long now = System.currentTimeMillis();
            store.newTank(prefs, now);
            PumpLog pump = prefs.pumpLog();
            pump.unlogged(now, prefs.fuelType());
            prefs.setPumpLog(pump);
        }
        double used = store.tankSnapshot().liters;
        prefs.setTankStartLiters(Double.isNaN(litersNow) ? -1 : Math.max(0, litersNow) + Math.max(0, used));
        FuelInfo fi = FuelInfo.get(prefs, store, Obd.connected ? Obd.last : null);
        String done = reset ? "Abastecimento zerado." : "Salvo.";
        Toast.makeText(this, Double.isNaN(fi.rangeKm) ? done
                : done + " Autonomia ≈ " + Ui.num(fi.rangeKm, 0) + " km. Ela desce conforme o carro gasta.", Toast.LENGTH_LONG).show();
        refresh();
    }

    private void showRefuel() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(px(28), px(12), px(28), 0);

        final FuelInfo before = FuelInfo.get(prefs, store, Obd.connected ? Obd.last : null);
        FuelPlan.Advice adv = before.advice;
        TextView best = new TextView(this);
        best.setText(adv.headline());
        best.setTextColor(accent);
        best.setTextSize(Ui.t(19));
        best.setTypeface(Ui.bold());
        box.addView(best);
        TextView costs = new TextView(this);
        costs.setText("Gasolina: " + FuelInfo.costLine(adv, Fuel.GASOLINE) + "\nEtanol: " + FuelInfo.costLine(adv, Fuel.ETHANOL)
                + "\nCom os preços salvos. \"Medido\" = média real deste carro; \"estimado\" = calculado até rodar "
                + Ui.num(FuelPlan.MIN_KM, 0) + " km com esse combustível.");
        costs.setTextColor(Ui.TEXT_DIM);
        costs.setTextSize(Ui.t(14));
        costs.setPadding(0, px(4), 0, px(10));
        box.addView(costs);

        TextView help = new TextView(this);
        final boolean noObd = !prefs.obdConfigured();
        help.setText(noObd
                ? "Sem OBD2, o app mede o consumo na bomba: toda vez que abastecer, encha o tanque até o "
                + "automático e informe os km do painel e os litros. A partir do segundo tanque cheio aparece "
                + "a média real (km rodados ÷ litros que entraram)."
                : "Escolha o que você colocou no tanque. Para deixar o consumo certo, encha o tanque até o "
                + "automático da bomba e informe os km do painel e os litros: no tanque cheio seguinte o app "
                + "compara com a média real da bomba e se corrige sozinho.");
        help.setTextColor(Ui.TEXT_DIM);
        help.setTextSize(Ui.t(15));
        box.addView(help);

        final RadioGroup fuel = new RadioGroup(this);
        fuel.setOrientation(RadioGroup.HORIZONTAL);
        String[] names = {"Gasolina", "Etanol", "Automático"};
        for (int i = 0; i < names.length; i++) {
            RadioButton rb = new RadioButton(this);
            rb.setText(names[i]);
            rb.setId(100 + i);
            rb.setTextSize(Ui.t(17));
            rb.setPadding(0, 0, px(24), 0);
            fuel.addView(rb);
        }
        fuel.check(100 + prefs.fuelType());
        LinearLayout.LayoutParams fl = new LinearLayout.LayoutParams(-1, -2);
        fl.setMargins(0, px(14), 0, px(4));
        box.addView(fuel, fl);

        final android.widget.CheckBox full = new android.widget.CheckBox(this);
        full.setText("Enchi o tanque (até o automático da bomba)");
        full.setTextSize(Ui.t(16));
        full.setChecked(true);
        box.addView(full);

        final PumpLog pump = prefs.pumpLog();
        double lastOdo = pump.lastOdo();
        box.addView(fieldLabel("Km no painel do carro (hodômetro)"));
        final EditText odo = kmField(Double.isNaN(lastOdo) ? "Ex.: 85432" : "Último: " + Ui.num(lastOdo, 0) + " km", "");
        box.addView(odo);
        box.addView(fieldLabel(noObd ? "Litros abastecidos" : "Litros abastecidos (para calibrar e medir na bomba)"));
        final EditText liters = numberField("Ex.: 42,30", "");
        box.addView(liters);
        box.addView(fieldLabel("Preço por litro (R$)"));
        final EditText price = numberField("Ex.: 6,29", Ui.num(prefs.price(prefs.fuelType()), 2));
        box.addView(price);
        fuel.setOnCheckedChangeListener(new RadioGroup.OnCheckedChangeListener() {
            @Override public void onCheckedChanged(RadioGroup g, int id) {
                price.setText(Ui.num(prefs.price(id - 100), 2));
            }
        });

        new AlertDialog.Builder(this, DIALOG_THEME)
                .setTitle("Abasteci")
                .setView(scroll(box))
                .setPositiveButton("SALVAR", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        int type = fuel.getCheckedRadioButtonId() - 100;
                        if (type < 0 || type > 2) type = Fuel.GASOLINE;
                        double p = parse(price.getText().toString());
                        if (p > 0) prefs.setPrice(type, p);
                        double l = parse(liters.getText().toString());
                        prefs.setFuelType(type);
                        long now = System.currentTimeMillis();
                        boolean wasFull = prefs.tankStartedFull();
                        // Consumo na bomba: km do painel + litros.
                        double km = parseKm(odo.getText().toString());
                        boolean kmOk = pump.odoOk(km);
                        // km do painel desde o tanque cheio anterior: calibra pela média real da bomba.
                        double odoKm = kmOk ? pump.kmSinceFull(km, store.tankSnapshot().startedAt) : Double.NaN;
                        double[] cal = store.refuel(prefs, l, full.isChecked(), type, now, odoKm);
                        double ratio = cal[0];
                        boolean byKm = cal[2] > 0;
                        if (l > 0) store.addRefuel(now, l, l * prefs.price(type));
                        String pumpMsg = null;
                        if (!Double.isNaN(km) && !kmOk) {
                            pumpMsg = "O km do painel tem que ser maior que o do último abastecimento ("
                                    + Ui.num(pump.lastOdo(), 0) + " km). Não usei esse km.";
                        }
                        if (l > 0 || kmOk) {
                            PumpLog.Tank before2 = pump.lastTank();
                            pump.add(new PumpLog.Fill(now, kmOk ? km : Double.NaN, Math.max(0, l), full.isChecked(), type));
                            prefs.setPumpLog(pump);
                            if (kmOk) prefs.setOdometer(km, store);
                            PumpLog.Tank t = pump.lastTank();
                            if (pumpMsg == null && t != null && t != before2 && (before2 == null || t.at != before2.at)) {
                                pumpMsg = "Média deste tanque: " + Ui.num(t.kmPerLiter(), 1) + " km/L ("
                                        + Ui.num(t.km, 0) + " km com " + Ui.num(t.liters, 1) + " L).";
                            } else if (pumpMsg == null && noObd) {
                                pumpMsg = !kmOk || l <= 0 ? "Abastecimento salvo. Para medir o consumo, informe os km do painel e os litros."
                                        : !full.isChecked() ? "Abastecimento salvo. A média sai quando você encher o tanque e informar os km."
                                        : "Abastecimento salvo. A média aparece no próximo tanque cheio.";
                            }
                        }
                        // Autonomia: tanque cheio = 60 L; senão o que havia mais o que entrou.
                        double prev = before.litersLeft;
                        prefs.setTankStartLiters(full.isChecked() ? FuelPlan.TANK_L
                                : l > 0 && !Double.isNaN(prev) ? Math.min(FuelPlan.TANK_L, prev + l) : -1);
                        String msg;
                        if (!Double.isNaN(ratio)) {
                            int diff = (int) Math.round((ratio - 1) * 100);
                            // ratio > 1: entrou mais combustível que o estimado, o km/L do app estava alto.
                            msg = diff == 0 ? "Estimativa certinha! Calibração mantida."
                                    : "Calibrado" + (byKm ? " pela média da bomba" : "") + ": o app marcava "
                                    + Math.abs(diff) + "% " + (diff > 0 ? "a mais" : "a menos")
                                    + " de km/L que o real. Daqui pra frente já sai corrigido.";
                        } else if (cal[3] > 0) {
                            msg = "Abastecimento salvo. A calibração continua a que veio da média da bomba. "
                                    + "Para conferir de novo, informe também os km do painel no próximo tanque cheio.";
                        } else if (l > 0 && !full.isChecked()) {
                            msg = "Abastecimento salvo. A calibração só é feita com o tanque cheio.";
                        } else if (l > 0 && !wasFull) {
                            msg = "Abastecimento salvo. A calibração começa no próximo tanque cheio "
                                    + "(precisa de dois tanques cheios seguidos).";
                        } else if (l > 0 && !Double.isNaN(cal[1])) {
                            msg = "Abastecimento salvo. Não calibrei: entraram " + Ui.num(l, 1) + " L e o app estimou "
                                    + Ui.num(l / cal[1], 1) + " L desde o último tanque cheio. "
                                    + (Double.isNaN(odoKm)
                                    ? "Para corrigir uma diferença grande assim, informe também os km do painel "
                                    + "nos dois tanques cheios: aí eu comparo com a média real da bomba."
                                    : "Diferença grande demais: confira os km e os litros (o app ficou desligado "
                                    + "boa parte do caminho?).");
                        } else if (l > 0) {
                            msg = "Tanque zerado. Para calibrar é preciso ter rodado com pelo menos 5 L estimados.";
                        } else {
                            msg = "Tanque zerado.";
                        }
                        if (pumpMsg != null) msg = noObd ? pumpMsg : pumpMsg + "\n" + msg;
                        Toast.makeText(ObdActivity.this, msg, Toast.LENGTH_LONG).show();
                        refresh();
                    }
                })
                // Esqueceu de marcar na hora: zera sem preencher nada.
                .setNeutralButton("SÓ ZERAR", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) { showLevel(true); }
                })
                .setNegativeButton("CANCELAR", null)
                .show();
    }

    private View scroll(View v) {
        android.widget.ScrollView sv = new android.widget.ScrollView(this);
        sv.addView(v);
        return sv;
    }

    /** Rótulo fixo acima do campo (a dica do campo some quando há texto). */
    private TextView fieldLabel(String text) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextColor(Ui.TEXT_DIM);
        t.setTextSize(Ui.t(13));
        t.setPadding(0, px(12), 0, 0);
        return t;
    }

    private EditText numberField(String hint, String value) {
        EditText e = new EditText(this);
        e.setHint(hint);
        e.setText(value);
        e.setTextSize(Ui.t(18));
        e.setSingleLine(true);
        e.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        e.setKeyListener(android.text.method.DigitsKeyListener.getInstance("0123456789.,"));
        return e;
    }

    /** Aceita "6,29", "6.29" e "1.234,50". */
    static double parse(String s) {
        String t = s.trim().replace(" ", "");
        if (t.contains(",")) t = t.replace(".", "").replace(',', '.');
        try {
            return Double.parseDouble(t);
        } catch (NumberFormatException e) {
            return Double.NaN;
        }
    }

    // ------------------------------------------------------------ ajustes

    private void showSettings() {
        final String[] items = {
                "Adaptador OBD2:  " + (prefs.obdConfigured() ? prefs.obdName()
                        : prefs.autoConnect() ? "procurando sozinho" : "não escolhido"),
                "Combustível no tanque:  " + Fuel.NAMES[prefs.fuelType()],
                "Motor:  " + Car.ENGINES[prefs.engine()],
                "Preço da gasolina:  " + Ui.money(prefs.price(Fuel.GASOLINE)),
                "Preço do etanol:  " + Ui.money(prefs.price(Fuel.ETHANOL)),
                "Calibração:  gasolina " + Math.round(prefs.calibration(Fuel.GASOLINE) * 100) + "%  ·  etanol "
                        + Math.round(prefs.calibration(Fuel.ETHANOL) * 100) + "%",
                "Conectar e procurar o adaptador sozinho:  " + (prefs.autoConnect() ? "Sim" : "Não"),
                "Avisos falados:  " + (prefs.voice() ? "Sim" + Voice.get(this).statusText() : "Não"),
                "Aviso de velocidade:  " + (prefs.speedLimit() == Prefs.LIMIT_ROAD ? "limite da rua (mapa)"
                        : prefs.speedLimit() > 0 ? "acima de " + prefs.speedLimit() + " km/h" : "desligado"),
                "Tensão da bateria:  " + voltsLabel(),
                "Avisos de tensão:  " + (prefs.voltageAlerts() ? "Sim" : "Não"),
        };
        new AlertDialog.Builder(this, DIALOG_THEME)
                .setTitle("Ajustes do computador de bordo")
                .setItems(items, new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int which) {
                        switch (which) {
                            case 0: chooseAdapter(); break;
                            case 1: chooseFuel(); break;
                            case 2: chooseEngine(); break;
                            case 3: editPrice(Fuel.GASOLINE); break;
                            case 4: editPrice(Fuel.ETHANOL); break;
                            case 5: confirmResetCalibration(); break;
                            case 6:
                                prefs.setAutoConnect(!prefs.autoConnect());
                                if (prefs.autoConnect() && !Obd.running) {
                                    Obd.userStopped = false;
                                    ObdService.start(ObdActivity.this);
                                }
                                showSettings();
                                break;
                            case 7:
                                prefs.setVoice(!prefs.voice());
                                if (prefs.voice()) Voice.say(ObdActivity.this, "Avisos falados ligados.");
                                showSettings();
                                break;
                            case 8: chooseSpeedLimit(); break;
                            case 9: editVoltsFix(); break;
                            case 10:
                                prefs.setVoltageAlerts(!prefs.voltageAlerts());
                                showSettings();
                                break;
                        }
                    }
                })
                .setNegativeButton("FECHAR", null)
                .show();
    }

    /** "14,3 V  ·  corrigida -2,1 V" ou "16,4 V  ·  corrigir". */
    private String voltsLabel() {
        double fix = prefs.voltsFix();
        ObdEngine.Reading lr = Obd.connected ? Obd.last : null;
        String now = lr == null || Double.isNaN(lr.volts) ? "sem leitura" : Ui.num(lr.volts, 1) + " V";
        return now + (Math.abs(fix) >= 0.005 ? "  ·  corrigida " + signedVolts(fix) : "  ·  corrigir");
    }

    private static String signedVolts(double v) {
        return (v > 0 ? "+" : "-") + Ui.num(Math.abs(v), 1) + " V";
    }

    /**
     * Corrigir a tensão: alguns adaptadores medem a tensão errado (ex.: 16,4 V com a central
     * mostrando 14,3 V). A pessoa digita a tensão certa agora e o app guarda a diferença.
     */
    private void editVoltsFix() {
        final double fix = prefs.voltsFix();
        final boolean hasFix = Math.abs(fix) >= 0.005;
        ObdEngine.Reading lr = Obd.connected ? Obd.last : null;
        final double raw = lr == null || Double.isNaN(lr.volts) ? Double.NaN : lr.volts - fix;
        boolean running = lr != null && lr.engineRunning();
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(px(28), px(8), px(28), 0);
        final EditText e = numberField("Ex.: 14,3", "");
        if (Double.isNaN(raw) || !running) {
            box.addView(dialogText("Para corrigir, o adaptador precisa estar conectado e o motor ligado. Ligue o "
                    + "motor, espere 1 minuto e volte aqui.", 15, Ui.TEXT, false));
        } else {
            box.addView(dialogText("O adaptador está lendo " + Ui.num(raw, 1) + " V"
                    + (hasFix ? " (com a correção, " + Ui.num(raw + fix, 1) + " V)" : "") + ".\n\n"
                    + "Veja a tensão certa no indicador da central (muitas mostram em cima da tela) ou num "
                    + "voltímetro e digite aqui. Daqui pra frente o launcher desconta a diferença na tela e "
                    + "nos avisos.", 15, Ui.TEXT, false));
            box.addView(fieldLabel("Tensão certa agora (V)"));
            box.addView(e);
        }
        AlertDialog.Builder b = new AlertDialog.Builder(this, DIALOG_THEME)
                .setTitle("Tensão da bateria")
                .setView(box)
                .setNegativeButton(Double.isNaN(raw) || !running ? "FECHAR" : "CANCELAR", null);
        if (!Double.isNaN(raw) && running) {
            b.setPositiveButton("SALVAR", new DialogInterface.OnClickListener() {
                @Override public void onClick(DialogInterface d, int w) {
                    double real = parse(e.getText().toString());
                    double f = Alerts.voltsFix(raw, real);
                    if (!Double.isNaN(f)) {
                        prefs.setVoltsFix(f);
                        Toast.makeText(ObdActivity.this, Math.abs(f) < 0.005 ? "A leitura já estava certa"
                                : "Tensão corrigida em " + signedVolts(f), Toast.LENGTH_LONG).show();
                    } else if (Double.isNaN(real) || real < Alerts.FIX_MIN_V || real > Alerts.FIX_MAX_V) {
                        Toast.makeText(ObdActivity.this, "Digite a tensão em volts, entre 9 e 16 (ex.: 14,3)",
                                Toast.LENGTH_LONG).show();
                    } else {
                        Toast.makeText(ObdActivity.this, "Diferença de mais de 3 V: esse adaptador mede a tensão "
                                + "muito errado. Melhor desligar os avisos de tensão.", Toast.LENGTH_LONG).show();
                    }
                    showSettings();
                }
            });
        }
        if (hasFix) {
            b.setNeutralButton("TIRAR A CORREÇÃO", new DialogInterface.OnClickListener() {
                @Override public void onClick(DialogInterface d, int w) {
                    prefs.setVoltsFix(0);
                    showSettings();
                }
            });
        }
        b.show();
    }

    private void chooseSpeedLimit() {
        final int[] limits = {0, Prefs.LIMIT_ROAD, 60, 80, 90, 100, 110, 120, 130};
        String[] names = new String[limits.length];
        int cur = 0;
        for (int i = 0; i < limits.length; i++) {
            names[i] = limits[i] == 0 ? "Desligado" : limits[i] == Prefs.LIMIT_ROAD ? "Limite da rua (pelo mapa)"
                    : "Acima de " + limits[i] + " km/h";
            if (limits[i] == prefs.speedLimit()) cur = i;
        }
        new AlertDialog.Builder(this, DIALOG_THEME)
                .setTitle("Aviso de velocidade")
                .setSingleChoiceItems(names, cur, new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int which) {
                        prefs.setSpeedLimit(limits[which]);
                        Obd.speedWarn.limit = limits[which] == Prefs.LIMIT_ROAD ? RoadWatch.limit : limits[which];
                        d.dismiss();
                        if (limits[which] == Prefs.LIMIT_ROAD) {
                            prefs.setRoadAlerts(true);
                            Toast.makeText(ObdActivity.this, "Avisa quando passar do limite da rua em que você está "
                                    + "(pelo mapa; nem toda rua tem o limite cadastrado). A placa aparece no mapa.", Toast.LENGTH_LONG).show();
                        } else if (limits[which] > 0) {
                            Toast.makeText(ObdActivity.this, "Bipe (e voz, se ligada) quando passar de " + limits[which]
                                    + " km/h pelo OBD2. A velocidade fica vermelha na tela inicial.", Toast.LENGTH_LONG).show();
                        }
                        showSettings();
                    }
                })
                .setNegativeButton("CANCELAR", null)
                .show();
    }

    private void chooseFuel() {
        new AlertDialog.Builder(this, DIALOG_THEME)
                .setTitle("Combustível no tanque")
                .setSingleChoiceItems(Fuel.NAMES, prefs.fuelType(), new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int which) {
                        prefs.setFuelType(which);
                        store.tank.fuelType = which;
                        store.trip.fuelType = which;
                        d.dismiss();
                        showSettings();
                    }
                })
                .show();
    }

    private void chooseEngine() {
        new AlertDialog.Builder(this, DIALOG_THEME)
                .setTitle("Motor do carro")
                .setSingleChoiceItems(Car.ENGINES, prefs.engine(), new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int which) {
                        prefs.setEngine(which);
                        d.dismiss();
                        showSettings();
                    }
                })
                .show();
    }

    private void editPrice(final int fuel) {
        final EditText e = numberField("R$ por litro", Ui.num(prefs.price(fuel), 2));
        FrameLayout box = new FrameLayout(this);
        box.setPadding(px(28), px(12), px(28), 0);
        box.addView(e);
        new AlertDialog.Builder(this, DIALOG_THEME)
                .setTitle(fuel == Fuel.ETHANOL ? "Preço do etanol" : "Preço da gasolina")
                .setView(box)
                .setPositiveButton("SALVAR", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        double v = parse(e.getText().toString());
                        if (v > 0) prefs.setPrice(fuel, v);
                        showSettings();
                    }
                })
                .setNegativeButton("CANCELAR", null)
                .show();
    }

    private void confirmResetCalibration() {
        new AlertDialog.Builder(this, DIALOG_THEME)
                .setTitle("Calibração")
                .setMessage("A calibração é ajustada sozinha quando você informa os km do painel e os litros "
                        + "em ABASTECI, com o tanque cheio. "
                        + "Quer voltar os dois combustíveis para 100%?")
                .setPositiveButton("VOLTAR PARA 100%", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        prefs.setCalibration(Fuel.GASOLINE, 1);
                        prefs.setCalibration(Fuel.ETHANOL, 1);
                        prefs.setCalFromPump(Fuel.GASOLINE, false);
                        prefs.setCalFromPump(Fuel.ETHANOL, false);
                        showSettings();
                    }
                })
                .setNegativeButton("CANCELAR", null)
                .show();
    }

    /** Lista os adaptadores Bluetooth pareados (os com cara de OBD primeiro) e a opção Wi-Fi. */
    private void chooseAdapter() {
        final List<String> labels = new ArrayList<>();
        final List<String[]> options = new ArrayList<>(); // {kind, address, name}
        BluetoothAdapter bt = BluetoothAdapter.getDefaultAdapter();
        String btNote = null;
        boolean btOn = false;
        if (bt == null) {
            btNote = "Esta central não tem Bluetooth Android padrão: use um adaptador Wi-Fi.";
        } else {
            try { btOn = bt.isEnabled(); } catch (RuntimeException ignored) {}
            // Desligado: liga sozinho (como o Torque) e volta para esta lista quando ligar.
            if (!btOn && !btTried && turnOnBluetooth(bt)) return;
            try {
                Set<BluetoothDevice> bonded = bt.getBondedDevices();
                if (bonded == null) bonded = new java.util.HashSet<>();
                List<BluetoothDevice> obdFirst = new ArrayList<>(), others = new ArrayList<>();
                int phones = 0;
                for (BluetoothDevice d : bonded) {
                    if (ObdService.notObd(d)) phones++; // celular/som nunca é o OBD2
                    else if (Prefs.looksLikeObd(d.getName())) obdFirst.add(d);
                    else others.add(d);
                }
                if (phones > 0 && obdFirst.isEmpty() && others.isEmpty()) {
                    btNote = "Só há celular/som pareado, nenhum OBD2.";
                }
                obdFirst.addAll(others);
                for (BluetoothDevice d : obdFirst) {
                    String name = d.getName() == null ? d.getAddress() : d.getName();
                    labels.add("Bluetooth:  " + name);
                    options.add(new String[]{Prefs.BT, d.getAddress(), name});
                }
                if (obdFirst.isEmpty() && !btOn) {
                    btNote = "O Bluetooth da central está desligado e o app não conseguiu ligar. "
                            + "Ligue nos ajustes de Bluetooth da central e volte aqui.";
                } else if (obdFirst.isEmpty() && btNote == null) {
                    btNote = "Nenhum aparelho Bluetooth pareado.";
                }
            } catch (RuntimeException e) {
                btNote = "Sem permissão para ver os aparelhos Bluetooth.";
            }
        }
        btTried = false;
        labels.add(0, "Procurar sozinho (inclui Bluetooth 4.0 / BLE)");
        options.add(0, new String[]{"auto", null, null});
        labels.add("Wi-Fi:  adaptador ELM327 Wi-Fi…");
        options.add(new String[]{Prefs.WIFI, null, null});
        if (bt != null) {
            labels.add("Abrir ajustes de Bluetooth para parear…");
            options.add(new String[]{"pair", null, null});
        }

        AlertDialog.Builder b = new AlertDialog.Builder(this, DIALOG_THEME)
                .setTitle("Escolha o adaptador OBD2")
                .setItems(labels.toArray(new String[0]), new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int which) {
                        String[] o = options.get(which);
                        if ("auto".equals(o[0])) {
                            prefs.clearObd();
                            prefs.setAutoConnect(true);
                            Obd.userStopped = false;
                            ObdService.restart(ObdActivity.this);
                            Toast.makeText(ObdActivity.this, "Procurando o adaptador OBD2…", Toast.LENGTH_SHORT).show();
                            handler.postDelayed(refresher, 300);
                        } else if ("pair".equals(o[0])) {
                            try {
                                startActivity(new Intent(Settings.ACTION_BLUETOOTH_SETTINGS));
                            } catch (ActivityNotFoundException ignored) {}
                            Toast.makeText(ObdActivity.this, "Pareie o adaptador (senha 1234 ou 0000) e volte aqui",
                                    Toast.LENGTH_LONG).show();
                        } else if (Prefs.WIFI.equals(o[0])) {
                            editWifi();
                        } else {
                            useAdapter(o[0], o[1], o[2]);
                        }
                    }
                })
                .setNegativeButton("CANCELAR", null);
        if (btNote != null) b.setMessage(btNote + (btOn ? "\nPareie o adaptador nos ajustes de Bluetooth (senha 1234 ou 0000)." : ""));
        b.show();
    }

    /** Já tentou ligar o Bluetooth nesta abertura da lista (não fica tentando em volta). */
    private boolean btTried;

    /** Liga o Bluetooth da central e reabre a lista de adaptadores quando ligar (até ~10 s). */
    private boolean turnOnBluetooth(final BluetoothAdapter bt) {
        btTried = true;
        try {
            if (!bt.enable()) return false;
        } catch (RuntimeException e) {
            return false;
        }
        Toast.makeText(this, "Ligando o Bluetooth da central…", Toast.LENGTH_SHORT).show();
        final long t0 = SystemClock.elapsedRealtime();
        handler.postDelayed(new Runnable() {
            @Override public void run() {
                if (isFinishing()) return;
                boolean on;
                try { on = bt.isEnabled(); } catch (RuntimeException e) { on = false; }
                long t = SystemClock.elapsedRealtime() - t0;
                if (!on && t < 10000) {
                    handler.postDelayed(this, 400);
                } else if (on && t < 1500) {
                    handler.postDelayed(this, 1500 - t); // a lista de pareados ainda está carregando
                } else {
                    chooseAdapter();
                }
            }
        }, 400);
        return true;
    }

    private void editWifi() {
        final EditText e = new EditText(this);
        e.setSingleLine(true);
        e.setTextSize(Ui.t(18));
        String cur = Prefs.WIFI.equals(prefs.obdKind()) ? prefs.obdAddress() : "192.168.0.10:35000";
        e.setText(cur);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(px(28), px(12), px(28), 0);
        TextView help = new TextView(this);
        help.setText("Conecte a central na rede Wi-Fi do adaptador (geralmente \"WiFi_OBDII\") e informe o "
                + "endereço. O padrão da maioria é 192.168.0.10:35000.");
        help.setTextColor(Ui.TEXT_DIM);
        help.setTextSize(Ui.t(15));
        box.addView(help);
        box.addView(e);
        new AlertDialog.Builder(this, DIALOG_THEME)
                .setTitle("Adaptador Wi-Fi")
                .setView(box)
                .setPositiveButton("USAR", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        String addr = e.getText().toString().trim();
                        if (!addr.isEmpty()) useAdapter(Prefs.WIFI, addr, "Wi-Fi " + addr);
                    }
                })
                .setNegativeButton("CANCELAR", null)
                .show();
    }

    // ------------------------------------------------------------ códigos de falha

    private AlertDialog faultDialog;
    private TextView faultText;
    private long faultAsked;

    /** Lê os códigos de falha (motor e câmbio) e mostra com a explicação. */
    private void showFaults() {
        if (!Obd.connected) {
            new AlertDialog.Builder(this, DIALOG_THEME)
                    .setTitle("Códigos de falha")
                    .setMessage("Conecte o OBD2 com a ignição ligada para ler as falhas do motor e do câmbio.")
                    .setPositiveButton("OK", null)
                    .show();
            return;
        }
        faultText = new TextView(this);
        faultText.setTextSize(Ui.t(17));
        faultText.setTextColor(Ui.TEXT);
        faultText.setLineSpacing(0, 1.15f);
        faultText.setPadding(px(28), px(12), px(28), px(8));
        android.widget.ScrollView sv = new android.widget.ScrollView(this);
        sv.addView(faultText);
        faultDialog = new AlertDialog.Builder(this, DIALOG_THEME)
                .setTitle("Falhas e prontidão")
                .setView(sv)
                .setPositiveButton("LER DE NOVO", null)
                .setNeutralButton("APAGAR", null)
                .setNegativeButton("FECHAR", null)
                .create();
        faultDialog.setOnShowListener(new DialogInterface.OnShowListener() {
            @Override public void onShow(DialogInterface d) {
                faultDialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) { askFaults(false); }
                });
                faultDialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) { confirmClear(); }
                });
            }
        });
        faultDialog.setOnDismissListener(new DialogInterface.OnDismissListener() {
            @Override public void onDismiss(DialogInterface d) {
                handler.removeCallbacks(faultPoll);
                faultDialog = null;
            }
        });
        faultDialog.show();
        askFaults(false);
    }

    private void askFaults(boolean clear) {
        faultAsked = System.currentTimeMillis();
        if (!ObdService.requestDtc(clear)) {
            faultText.setText("O OBD2 não está conectado agora. Ligue a ignição e tente de novo.");
            return;
        }
        faultText.setText(clear ? "Apagando os códigos…" : "Lendo os códigos do motor e do câmbio…");
        handler.removeCallbacks(faultPoll);
        handler.postDelayed(faultPoll, 300);
    }

    private final Runnable faultPoll = new Runnable() {
        @Override public void run() {
            if (faultDialog == null) return;
            Dtc.Result r = Obd.dtc;
            if (r == null || r.time < faultAsked) {
                if (System.currentTimeMillis() - faultAsked > 25000) {
                    faultText.setText("O carro não respondeu. Confira se a ignição está ligada e toque em LER DE NOVO.");
                } else {
                    handler.postDelayed(this, 300);
                }
                return;
            }
            faultText.setText(formatFaults(r));
        }
    };

    private CharSequence formatFaults(Dtc.Result r) {
        android.text.SpannableStringBuilder b = new android.text.SpannableStringBuilder();
        if (r.cleared != null) {
            b.append(r.cleared ? "Códigos apagados.\n\n"
                    : "O carro não aceitou apagar (tente com o motor desligado e a ignição ligada).\n\n");
        }
        if (r.error != null) return b.append(r.error);
        if (r.items.isEmpty()) {
            b.append("Nenhum código de falha gravado.\n\nSe a luz de injeção estiver acesa mesmo assim, "
                    + "pode ser um código próprio da " + Car.MAKER + " que o OBD2 padrão não mostra.");
        } else {
            for (Dtc.Item it : r.items) {
                b.append(it.code);
                if (!it.ecu.isEmpty()) b.append("  ·  ").append(it.ecu);
                if (it.pending) b.append("  ·  pendente");
                b.append("\n").append(it.description()).append("\n\n");
            }
            String ft = r.freeze == null ? "" : r.freeze.text();
            if (!ft.isEmpty()) {
                heading(b, "Como o carro estava na hora da " + r.freeze.dtc
                        + (r.freeze.ecu.isEmpty() ? "" : " (" + r.freeze.ecu + ")"));
                b.append(ft).append("\n\n");
            }
            colored(b, "\"Pendente\" = o defeito apareceu, mas ainda não acendeu a luz. Apague só depois do conserto: "
                    + "se o defeito continuar, o código volta.", Ui.TEXT_DIM);
        }
        appendReady(b, r);
        return b;
    }

    /** Prontidão: os testes que a injeção faz sozinha e desde quando as falhas foram apagadas. */
    private void appendReady(android.text.SpannableStringBuilder b, Dtc.Result r) {
        b.append("\n\n");
        heading(b, "Prontidão (testes da injeção)");
        if (r.ready == null || r.ready.monitors.isEmpty()) {
            b.append("O carro não informou os testes.");
            return;
        }
        colored(b, r.ready.summary(), r.ready.notReady() == 0 ? OK_COLOR : ALERT_COLOR);
        b.append("\n");
        for (Ready.Monitor m : r.ready.monitors) {
            if (m.ready) {
                colored(b, "✓  ", OK_COLOR);
                b.append(m.name);
            } else {
                colored(b, "○  " + m.name + "  ·  não terminou", ALERT_COLOR);
            }
            b.append("\n");
        }
        String since = Ready.since(r.sinceKm, r.sinceWarmups, r.sinceMinutes);
        if (since != null) b.append("\nDesde que as falhas foram apagadas: ").append(since);
        String mil = Ready.withMil(r.milKm, r.milMinutes);
        if (mil != null) b.append("\nRodou com a luz de injeção acesa: ").append(mil);
        b.append(since != null || mil != null ? "\n\n" : "\n");
        colored(b, "A injeção faz esses testes sozinha com o carro rodando. Depois de apagar as falhas ou desligar a "
                + "bateria, eles voltam a \"não terminou\" e ficam prontos com alguns dias de uso, na cidade e na estrada. "
                + "Antes de uma inspeção, espere ficarem prontos. Carro usado com testes sem terminar e poucos km desde "
                + "que apagaram: as falhas foram apagadas há pouco.", Ui.TEXT_DIM);
    }

    /** Título pequeno em maiúsculas, na cor de destaque. */
    private void heading(android.text.SpannableStringBuilder b, String s) {
        int st = b.length();
        b.append(s.toUpperCase(Locale.ROOT)).append("\n");
        b.setSpan(new android.text.style.StyleSpan(android.graphics.Typeface.BOLD), st, b.length(), 0);
        b.setSpan(new android.text.style.ForegroundColorSpan(accent), st, b.length(), 0);
        b.setSpan(new android.text.style.RelativeSizeSpan(0.82f), st, b.length(), 0);
    }

    private static void colored(android.text.SpannableStringBuilder b, String s, int color) {
        int st = b.length();
        b.append(s);
        b.setSpan(new android.text.style.ForegroundColorSpan(color), st, b.length(), 0);
    }

    private void confirmClear() {
        new AlertDialog.Builder(this, DIALOG_THEME)
                .setTitle("Apagar os códigos de falha?")
                .setMessage("Apaga a luz de injeção e os códigos do motor e do câmbio.\n\n"
                        + "• Só apague depois de consertar: se o defeito continuar, a luz volta.\n"
                        + "• O carro também zera os testes de emissões e reaprende em alguns dias de uso.\n"
                        + "• Faça com o motor DESLIGADO e a ignição ligada.")
                .setPositiveButton("APAGAR", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) { askFaults(true); }
                })
                .setNegativeButton("CANCELAR", null)
                .show();
    }

    private void useAdapter(String kind, String address, String name) {
        prefs.setObd(kind, address, name);
        Obd.userStopped = false;
        ObdService.restart(this);
        Toast.makeText(this, "Conectando a " + name + "…", Toast.LENGTH_SHORT).show();
        handler.postDelayed(refresher, 300);
    }

    // ------------------------------------------------------------ mais

    static final String EXTRA_OPEN = "open";
    /** Aberto direto num diálogo (ex.: Abasteci sem OBD2): não pergunta pelo adaptador. */
    private boolean openedFor;

    /** Aberto por uma notificação (manutenção, resumo da viagem). */
    private void handleOpen(Intent i) {
        final String open = i == null ? null : i.getStringExtra(EXTRA_OPEN);
        if (open == null) return;
        openedFor = true;
        i.removeExtra(EXTRA_OPEN);
        handler.postDelayed(new Runnable() {
            @Override public void run() {
                if (isFinishing()) return;
                if ("maint".equals(open)) showMaintenance();
                else if ("trip".equals(open)) showLastSummary();
                else if ("refuel".equals(open)) showRefuel();
                else if ("level".equals(open)) showLevel();
            }
        }, 300);
    }

    private void toggleHistory() {
        boolean showHistory = historyView.getVisibility() != View.VISIBLE;
        historyView.setVisibility(showHistory ? View.VISIBLE : View.GONE);
        dashboard.setVisibility(showHistory ? View.GONE : View.VISIBLE);
        refresh();
    }

    private void showMore() {
        boolean hist = historyView.getVisibility() == View.VISIBLE;
        int due = Maint.countDue(prefs.maintItems(), prefs.odometer(store), System.currentTimeMillis());
        int drops = Drops.count(prefs.obdDrops());
        String[] items = {
                hist ? "Voltar ao consumo" : "Histórico de viagens",
                "Relatório do mês",
                "Manutenção" + (due > 0 ? "  ·  " + due + (due == 1 ? " item vencendo" : " itens vencendo") : ""),
                "Painel esportivo",
                "Resumo da última viagem",
                "Quedas da conexão" + (drops > 0 ? "  ·  " + drops : ""),
        };
        new AlertDialog.Builder(this, DIALOG_THEME)
                .setItems(items, new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int which) {
                        switch (which) {
                            case 0: toggleHistory(); break;
                            case 1: showReport(); break;
                            case 2: showMaintenance(); break;
                            case 3: startActivity(new Intent(ObdActivity.this, GaugeActivity.class)); break;
                            case 4: showLastSummary(); break;
                            case 5: showDrops(); break;
                        }
                    }
                })
                .setNegativeButton("FECHAR", null)
                .show();
    }

    /** Quedas da conexão com o adaptador com o motor ligado: hora, motivo e em quanto tempo voltou. */
    private void showDrops() {
        java.util.List<String> lines = Drops.lines(prefs.obdDrops(), java.util.TimeZone.getDefault());
        StringBuilder sb = new StringBuilder();
        for (String l : lines) sb.append(sb.length() == 0 ? "" : "\n\n").append(l);
        if (lines.isEmpty()) sb.append("Nenhuma queda com o motor ligado até agora.");
        sb.append("\n\nFica anotado aqui quando a conexão com o adaptador OBD2 cai com o motor ligado. "
                + "O launcher tenta conectar de novo em 2 segundos.");
        AlertDialog.Builder b = new AlertDialog.Builder(this, DIALOG_THEME)
                .setTitle("Quedas da conexão")
                .setMessage(sb.toString())
                .setNegativeButton("FECHAR", null);
        if (!lines.isEmpty()) {
            b.setNeutralButton("LIMPAR", new DialogInterface.OnClickListener() {
                @Override public void onClick(DialogInterface d, int w) { prefs.setObdDrops(""); }
            });
        }
        b.show();
    }

    // ------------------------------------------------------------ resumo e nota

    /**
     * Mostra o resumo da viagem que ainda não foi visto (o serviço cria um quando o motor
     * desliga). Chamado pelas telas sempre que o OBD2 muda; some sozinho depois de 1 minuto.
     */
    static void maybeShowSummary(Activity a, boolean force) {
        String text = Obd.summary;
        if (text == null || a.isFinishing()) return;
        if (!force && Obd.summarySeen == Obd.summarySeq) return;
        Obd.summarySeen = Obd.summarySeq;
        final AlertDialog d = new AlertDialog.Builder(a, DIALOG_THEME)
                .setTitle(Obd.summaryTitle)
                .setMessage(text)
                .setPositiveButton("OK", null)
                .create();
        try {
            d.show();
        } catch (RuntimeException e) {
            return;
        }
        new Handler().postDelayed(new Runnable() {
            @Override public void run() {
                try { if (d.isShowing()) d.dismiss(); } catch (RuntimeException ignored) {}
            }
        }, 60000);
    }

    private void showLastSummary() {
        if (Obd.summary != null) {
            maybeShowSummary(this, true);
            return;
        }
        List<Accum> h = store.historySnapshot();
        Accum t = store.trip.km >= 0.5 ? store.trip : h.isEmpty() ? null : h.get(0);
        if (t == null) {
            Toast.makeText(this, "Ainda não há viagem. O resumo aparece quando você desliga o motor depois de andar.",
                    Toast.LENGTH_LONG).show();
            return;
        }
        new AlertDialog.Builder(this, DIALOG_THEME)
                .setTitle(t == store.trip ? "Viagem atual" : "Última viagem")
                .setMessage(TripText.summary(t, prefs))
                .setPositiveButton("OK", null)
                .show();
    }

    private void showScore() {
        Accum t = store.trip;
        Eco.Score sc = Eco.score(t);
        String how = "\n\nComo é calculada: começa em 100 e perde pontos por arrancadas e freadas fortes, "
                + "rotação acima de " + (int) Eco.HIGH_RPM + " rpm, muito tempo parado com o motor ligado e "
                + "velocidade acima de " + (int) Eco.SPEEDING + " km/h. A nota de cada viagem fica no histórico "
                + "e a média do mês no relatório.";
        String msg = sc == null ? "A nota aparece depois de 1 km e 2 minutos rodando.\n\n" + Eco.details(t) + how
                : sc.value + " de 100 · " + sc.label + "\n" + sc.tip + "\n\n" + Eco.details(t) + how;
        new AlertDialog.Builder(this, DIALOG_THEME)
                .setTitle("Nota de direção desta viagem")
                .setMessage(msg)
                .setPositiveButton("OK", null)
                .show();
    }

    // ------------------------------------------------------------ relatório do mês

    private void showReport() {
        List<Months.Month> ms = store.months.snapshot();
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(px(24), px(8), px(24), px(8));
        if (ms.isEmpty()) {
            box.addView(dialogText("Ainda não há dados. O relatório conta a partir desta versão, sempre que o OBD2 "
                    + "estiver conectado.", 16, Ui.TEXT_DIM, false));
        }
        double maxKm = 1;
        for (Months.Month m : ms) maxKm = Math.max(maxKm, m.km);
        java.util.Calendar cal = java.util.Calendar.getInstance();
        int nowKey = cal.get(java.util.Calendar.YEAR) * 12 + cal.get(java.util.Calendar.MONTH);
        for (int i = 0; i < ms.size() && i < 12; i++) {
            Months.Month m = ms.get(i);
            Months.Month prev = i + 1 < ms.size() && ms.get(i + 1).key() == m.key() - 1 ? ms.get(i + 1) : null;
            boolean current = m.key() == nowKey;
            int trips = m.trips + (current && store.trip.km >= 0.3 ? 1 : 0);

            LinearLayout c = new LinearLayout(this);
            c.setOrientation(LinearLayout.VERTICAL);
            c.setBackgroundDrawable(Ui.rect(Ui.PANEL, current ? Ui.alpha(accent, 0.55f) : Ui.LINE, Math.max(1, px(1)), px(12)));
            c.setPadding(px(18), px(12), px(18), px(12));
            c.addView(dialogText(Months.name(m) + (current ? " (até agora)" : ""), 18, Ui.TEXT, true));
            c.addView(dialogText(Ui.num(m.km, 0) + " km  ·  " + Ui.num(m.liters, 1) + " L  ·  média "
                    + Ui.num(m.kmPerLiter(), 1) + " km/L", 16, accent, true));
            // Barra: km do mês comparado ao mês que mais rodou.
            LinearLayout bar = new LinearLayout(this);
            View fill = new View(this);
            fill.setBackgroundDrawable(Ui.rect(accent, 0, 0, px(3)));
            float f = (float) Math.max(0.01, m.km / maxKm);
            bar.addView(fill, new LinearLayout.LayoutParams(0, -1, f));
            bar.addView(new View(this), new LinearLayout.LayoutParams(0, -1, 1 - f + 0.0001f));
            LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(-1, px(6));
            bl.setMargins(0, px(6), 0, px(6));
            c.addView(bar, bl);
            String spent = "Gasto estimado " + Ui.money(m.cost);
            if (m.refuelCost > 0) spent += "  ·  abastecido " + Ui.money(m.refuelCost) + " (" + Ui.num(m.refuelL, 0) + " L)";
            c.addView(dialogText(spent, 15, Ui.TEXT_DIM, false));
            int score = m.score();
            c.addView(dialogText(trips + (trips == 1 ? " viagem" : " viagens") + "  ·  " + Ui.duration(m.seconds)
                    + " rodando" + (score >= 0 ? "  ·  nota média " + score + " (" + Eco.label(score) + ")" : ""),
                    15, Ui.TEXT_DIM, false));
            if (prev != null && prev.km >= 10) {
                double dk = (m.km - prev.km) / prev.km * 100;
                double dc = m.cost - prev.cost;
                String pn = Months.NAMES[prev.month];
                c.addView(dialogText("Comparado a " + pn + ": " + (current ? "até agora " : "")
                        + Ui.num(Math.abs(dk), 0) + "% " + (dk >= 0 ? "mais" : "menos") + " km, "
                        + Ui.money(Math.abs(dc)) + (dc >= 0 ? " a mais" : " a menos") + " de combustível", 14, Ui.TEXT_FAINT, false));
            }
            LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(-1, -2);
            cl.setMargins(0, i == 0 ? 0 : px(10), 0, 0);
            box.addView(c, cl);
        }
        box.addView(dialogText("Gasto estimado = litros calculados pelo OBD2 × preço salvo. \"Abastecido\" soma o que "
                + "você informa em ABASTECI.", 13, Ui.TEXT_FAINT, false));
        new AlertDialog.Builder(this, DIALOG_THEME)
                .setTitle("Relatório do mês")
                .setView(scroll(box))
                .setPositiveButton("FECHAR", null)
                .show();
    }

    private TextView dialogText(String s, float size, int color, boolean bold) {
        TextView t = Ui.text(this, s, sp(size), bold ? Ui.bold() : Ui.medium(), color);
        t.setSingleLine(false);
        t.setPadding(0, px(3), 0, px(3));
        return t;
    }

    // ------------------------------------------------------------ manutenção

    private void showMaintenance() {
        final Maint.Item[] items = prefs.maintItems();
        final long now = System.currentTimeMillis();
        final double odo = prefs.odometer(store);
        final AlertDialog[] dlg = new AlertDialog[1];
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(px(24), px(8), px(24), px(8));

        View odoRow = maintRow("Km do painel agora",
                Double.isNaN(odo) ? "Toque para informar · o OBD2 não lê o hodômetro, ele conta a partir daí"
                        : Maint.km(odo) + " · contado pelo OBD2, toque para corrigir",
                Double.isNaN(odo) ? ALERT_COLOR : accent, null);
        odoRow.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                dlg[0].dismiss();
                editOdometer();
            }
        });
        box.addView(odoRow, maintLp(false));

        for (int i = 0; i < items.length; i++) {
            final int idx = i;
            Maint.Item it = items[i];
            Maint.Status st = Maint.status(it, odo, now);
            int color = st.level == Maint.OVERDUE ? 0xFFFF6B5A : st.level == Maint.SOON ? ALERT_COLOR
                    : st.level == Maint.OK ? 0xFF3EE0B0 : Ui.TEXT_FAINT;
            View row = maintRow(it.name, st.text, color, every(it) + " · " + last(it));
            row.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    dlg[0].dismiss();
                    editMaintItem(items, idx);
                }
            });
            box.addView(row, maintLp(true));
        }
        box.addView(dialogText(Maint.note() + " Ao ligar o carro, o launcher avisa o que estiver vencendo.",
                13, Ui.TEXT_FAINT, false));
        dlg[0] = new AlertDialog.Builder(this, DIALOG_THEME)
                .setTitle("Manutenção")
                .setView(scroll(box))
                .setPositiveButton("FECHAR", null)
                .create();
        dlg[0].setOnDismissListener(new DialogInterface.OnDismissListener() {
            @Override public void onDismiss(DialogInterface d) {
                maintAt = 0;
                refresh();
            }
        });
        dlg[0].show();
    }

    private LinearLayout.LayoutParams maintLp(boolean gap) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.setMargins(0, gap ? px(8) : 0, 0, 0);
        return lp;
    }

    private View maintRow(String title, String status, int statusColor, String detail) {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.VERTICAL);
        r.setBackgroundDrawable(Ui.panel(this, accent, false));
        r.setPadding(px(18), px(10), px(18), px(10));
        r.setClickable(true);
        r.addView(dialogText(title, 17, Ui.TEXT, true));
        r.addView(dialogText(status, 16, statusColor, true));
        if (detail != null) r.addView(dialogText(detail, 13, Ui.TEXT_FAINT, false));
        return r;
    }

    private static String every(Maint.Item it) {
        String a = it.everyKm > 0 ? "A cada " + Maint.km(it.everyKm) : "";
        if (it.everyMonths > 0) {
            String m = it.everyMonths % 12 == 0
                    ? (it.everyMonths / 12) + (it.everyMonths == 12 ? " ano" : " anos")
                    : it.everyMonths + (it.everyMonths == 1 ? " mês" : " meses");
            a += (a.isEmpty() ? "A cada " : " ou ") + m;
        }
        return a.isEmpty() ? "Sem intervalo" : a;
    }

    private static String last(Maint.Item it) {
        if (it.lastKm < 0 && it.lastAt == 0) return "última troca não informada";
        StringBuilder b = new StringBuilder("última: ");
        if (it.lastKm >= 0) b.append(Maint.km(it.lastKm));
        if (it.lastAt > 0) b.append(it.lastKm >= 0 ? " em " : "").append(dateFmt().format(new Date(it.lastAt)));
        return b.toString();
    }

    private static SimpleDateFormat dateFmt() {
        SimpleDateFormat f = new SimpleDateFormat("dd/MM/yyyy", Ui.PT_BR);
        f.setLenient(false);
        return f;
    }

    /** km digitado: ignora pontos de milhar ("85.432") e a parte depois da vírgula. */
    static double parseKm(String s) {
        String t = s.trim();
        int comma = t.indexOf(',');
        if (comma >= 0) t = t.substring(0, comma);
        t = t.replaceAll("[^0-9]", "");
        if (t.isEmpty()) return Double.NaN;
        try {
            return Double.parseDouble(t);
        } catch (NumberFormatException e) {
            return Double.NaN;
        }
    }

    private EditText kmField(String hint, String value) {
        EditText e = numberField(hint, value);
        e.setInputType(InputType.TYPE_CLASS_NUMBER);
        return e;
    }

    private void editOdometer() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(px(28), px(8), px(28), 0);
        box.addView(dialogText("Olhe o hodômetro no painel do carro e digite os km. Daqui em diante o launcher soma "
                + "o que o carro rodar com o OBD2 conectado. Se notar diferença, é só corrigir aqui.", 15, Ui.TEXT_DIM, false));
        double odo = prefs.odometer(store);
        final EditText f = kmField("Ex.: 85432", Double.isNaN(odo) ? "" : String.valueOf(Math.round(odo)));
        box.addView(fieldLabel("Km do painel agora"));
        box.addView(f);
        new AlertDialog.Builder(this, DIALOG_THEME)
                .setTitle("Km do painel")
                .setView(scroll(box))
                .setPositiveButton("SALVAR", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        double v = parseKm(f.getText().toString());
                        if (v >= 0 && v < 2000000) prefs.setOdometer(v, store);
                        showMaintenance();
                    }
                })
                .setNegativeButton("CANCELAR", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) { showMaintenance(); }
                })
                .show();
    }

    private void editMaintItem(final Maint.Item[] items, int idx) {
        final Maint.Item it = items[idx];
        final double odo = prefs.odometer(store);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(px(28), px(8), px(28), 0);
        box.addView(dialogText("Fez agora? Toque em FEITO HOJE. Se foi antes, informe o km e a data da última troca.",
                15, Ui.TEXT_DIM, false));
        box.addView(fieldLabel("Km do painel na última troca"));
        final EditText lastKm = kmField(Double.isNaN(odo) ? "Ex.: 80000" : "Ex.: " + Math.round(odo),
                it.lastKm >= 0 ? String.valueOf(Math.round(it.lastKm)) : "");
        box.addView(lastKm);
        box.addView(fieldLabel("Data da última troca (dia/mês/ano)"));
        final EditText date = new EditText(this);
        date.setHint("Ex.: 15/03/2026");
        date.setText(it.lastAt > 0 ? dateFmt().format(new Date(it.lastAt)) : "");
        date.setTextSize(Ui.t(18));
        date.setSingleLine(true);
        date.setInputType(InputType.TYPE_CLASS_DATETIME | InputType.TYPE_DATETIME_VARIATION_DATE);
        date.setKeyListener(android.text.method.DigitsKeyListener.getInstance("0123456789/"));
        box.addView(date);
        box.addView(fieldLabel("Trocar a cada (km; 0 = só por tempo)"));
        final EditText everyKm = kmField("Ex.: 10000", String.valueOf(it.everyKm));
        box.addView(everyKm);
        box.addView(fieldLabel("Ou a cada (meses; 0 = só por km)"));
        final EditText everyMonths = kmField("Ex.: 12", String.valueOf(it.everyMonths));
        box.addView(everyMonths);

        new AlertDialog.Builder(this, DIALOG_THEME)
                .setTitle(it.name)
                .setView(scroll(box))
                .setPositiveButton("SALVAR", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        double km = parseKm(lastKm.getText().toString());
                        it.lastKm = Double.isNaN(km) ? -1 : km;
                        String ds = date.getText().toString().trim();
                        if (ds.isEmpty()) {
                            it.lastAt = 0;
                        } else {
                            try {
                                it.lastAt = dateFmt().parse(ds).getTime();
                            } catch (java.text.ParseException | RuntimeException e) {
                                Toast.makeText(ObdActivity.this, "Data inválida: use dia/mês/ano, ex.: 15/03/2026",
                                        Toast.LENGTH_LONG).show();
                            }
                        }
                        saveIntervals(it, everyKm, everyMonths);
                        prefs.setMaintItems(items);
                        showMaintenance();
                    }
                })
                .setNeutralButton("FEITO HOJE", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        it.lastAt = System.currentTimeMillis();
                        it.lastKm = Double.isNaN(odo) ? -1 : Math.round(odo);
                        saveIntervals(it, everyKm, everyMonths);
                        prefs.setMaintItems(items);
                        if (Double.isNaN(odo) && it.everyKm > 0) {
                            Toast.makeText(ObdActivity.this, "Salvo pela data. Informe o km do painel para contar também por km.",
                                    Toast.LENGTH_LONG).show();
                        }
                        showMaintenance();
                    }
                })
                .setNegativeButton("CANCELAR", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) { showMaintenance(); }
                })
                .show();
    }

    private static void saveIntervals(Maint.Item it, EditText everyKm, EditText everyMonths) {
        double k = parseKm(everyKm.getText().toString());
        double m = parseKm(everyMonths.getText().toString());
        if (!Double.isNaN(k) && k < 1000000) it.everyKm = (int) k;
        if (!Double.isNaN(m) && m < 600) it.everyMonths = (int) m;
    }
}
