package br.com.gaautoeletrica.c4launcher;

import android.Manifest;
import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.media.AudioManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.SystemClock;
import android.provider.AlarmClock;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public class MainActivity extends Activity {
    static final int REQ_PICK = 1;
    private static final int REQ_LOCATION = 2;
    private static final int REQ_DEFAULT_HOME = 3;
    /** Já pediu nesta abertura do app; a janela do sistema está na frente. */
    private boolean askedDefaultNow, askingDefault, manualDefaultAsk;
    private static final Locale PT_BR = new Locale("pt", "BR");

    private Prefs prefs;
    private final Handler handler = new Handler();
    /** Desenho da porta aberta do visual atual (o carro visto de cima). */
    private DoorIcon doorIcon;

    private float k = 1f; // escala conforme a altura da tela (base: 720dp)
    private int accent;

    private TextView clock, date, speed, speedUnit, gpsStatus, obdValue, obdUnit, obdSub;
    /** Título em cima de cada um dos dois dados (null no visual que não tem título). */
    private TextView speedLabel, obdLabel;
    private final android.widget.ImageView[] tileIcons = new android.widget.ImageView[Slots.ALL.length];
    private final Glyph[] tileGlyphs = new Glyph[Slots.ALL.length];
    private final TextView[] tileSubtitles = new TextView[Slots.ALL.length];
    private final TextView[] tileTitles = new TextView[Slots.ALL.length];
    private final Slots.Target[] targets = new Slots.Target[Slots.ALL.length];
    private boolean tilesDirty = true;

    // Visual "Garagem"
    private boolean garage;
    private Sparkline garageSpark;
    private android.widget.ImageView musicIcon;
    private View musicGlyphBox;
    private TextView musicName;

    // Visual "Painel"
    private PanelHome panel;

    private LocationManager locationManager;
    private long lastFixAt;
    private boolean listening;

    // ---------------------------------------------------------------- ciclo de vida

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        AutoFront.track(this);       // sabe quando uma tela do app está na frente
        AutoFront.watchScreen(this); // central que "dorme": a tela acendendo conta como ligar
        BtMusic.register(this); // música do celular pelo Bluetooth
        requestWindowFeature(Window.FEATURE_NO_TITLE);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
        prefs = new Prefs(this);
        NavClient.init(this);
        Ui.loadFonts(this);
        locationManager = (LocationManager) getSystemService(LOCATION_SERVICE);

        IntentFilter pkg = new IntentFilter();
        pkg.addAction(Intent.ACTION_PACKAGE_ADDED);
        pkg.addAction(Intent.ACTION_PACKAGE_REMOVED);
        pkg.addAction(Intent.ACTION_PACKAGE_CHANGED);
        pkg.addDataScheme("package");
        registerReceiver(packageReceiver, pkg);

        buildUi();
        startObdIfNeeded();
        if (Edition.MANOBRA) ReverseWatch.ensure(this); // só lê a ré se "abrir sozinho" estiver ligado
        SplashActivity.maybeShowAfterBoot(this, prefs);
        askCarIfNew();
    }

    @Override
    protected void onResume() {
        super.onResume();
        hideSystemBars();
        if (Edition.MANOBRA) askOverlayOnce();
        IntentFilter time = new IntentFilter(Intent.ACTION_TIME_TICK);
        time.addAction(Intent.ACTION_TIME_CHANGED);
        time.addAction(Intent.ACTION_TIMEZONE_CHANGED);
        registerReceiver(timeReceiver, time);
        updateClock();
        NightLight.apply(this);
        if (tilesDirty) refreshTiles();
        if (panel != null) {
            NavNotifications.rebindIfNeeded(this);
            // A lista de players só precisa do acesso liberado, não do serviço ligado: algumas
            // centrais demoram (ou esquecem) de ligar o serviço depois de reiniciar.
            if (Build.VERSION.SDK_INT >= 21 && NavNotifications.enabled(this)) MediaWatch.start(this);
            panel.refresh(); // ex.: acabou de liberar o acesso a notificações
        }
        // Logo depois de instalar: oferece virar a tela inicial padrão (no máximo 3 vezes).
        if (!askedDefaultNow && prefs.askedDefaultHome() < 3 && !DefaultHome.isDefault(this)) {
            askedDefaultNow = true;
            prefs.countAskedDefaultHome();
            askingDefault = DefaultHome.ask(this, REQ_DEFAULT_HOME);
        }
        if (askingOverlay) {
            // voltou da tela "Sobrepor a outros apps"
            askingOverlay = false;
            if (!AutoFront.needsPermission(this)) {
                prefs.setFrontBlocked(false);
                Toast.makeText(this, "Pronto: o " + getString(R.string.app_name)
                        + " abre sozinho quando a central ligar", Toast.LENGTH_LONG).show();
            }
        } else if (!askingDefault && prefs.frontBlocked() && !prefs.frontAsked() && prefs.openOnPowerOn()
                && AutoFront.needsPermission(this)) {
            // A central abriu o menu dela quando ligou e o Android não deixou o launcher vir
            // para a frente: explica uma vez (depois fica no menu Visual).
            prefs.setFrontAsked();
            askFrontPermission();
        }
        if (askingScreen) {
            // voltou da tela de Acessibilidade: a central leva um instante para ligar o serviço
            askingScreen = false;
            handler.postDelayed(new Runnable() {
                @Override public void run() { if (resumed) screenBack(); }
            }, 700);
        }
        if (NavState.sharedText != null) openShared();
        rangeAt = -100000; // recalcula a autonomia já (ex.: acabou de informar o tanque)
        startSpeed();
        Obd.addListener(obdRefresher);
        DoorWatch.start(this, prefs, doorChanged);
        if (!toldScreenOff && DoorWatch.fromScreen(prefs) && !DoorScreen.enabled(this)) {
            // O Android desliga a acessibilidade de um app que foi "forçado a parar".
            toldScreenOff = true;
            Toast.makeText(this, "Marcador de porta: a acessibilidade do launcher desligou. Ligue de novo no menu, "
                    + "em Marcador de porta aberta.", Toast.LENGTH_LONG).show();
        }
        resumed = true;
        startObdIfNeeded(); // ex.: o adaptador acabou de ser pareado nos ajustes
        updateObdCard();
    }

    /** Lugar compartilhado pelo Maps/Waze: abre no mapa do Painel (troca para ele se preciso). */
    private void openShared() {
        final String text = NavState.sharedText;
        NavState.sharedText = null;
        if (panel == null) {
            prefs.setTheme(Prefs.THEME_PANEL);
            rebuild();
        }
        if (panel == null) return;
        handler.post(new Runnable() {
            @Override public void run() { if (panel != null) panel.openShared(text); }
        });
    }

    /** Conecta sozinho ao adaptador salvo ou, se ainda não há um, procura um. */
    private void startObdIfNeeded() {
        if (!prefs.autoConnect() || Obd.userStopped) return;
        if (!Obd.running) ObdService.start(this);
        else if (!Obd.connected) ObdService.kick(); // já está tentando: tenta agora, sem esperar
    }

    @Override
    protected void onPause() {
        super.onPause();
        try { unregisterReceiver(timeReceiver); } catch (IllegalArgumentException ignored) {}
        stopSpeed();
        Obd.removeListener(obdRefresher);
        // O aviso de porta da central pode ser uma janela por cima da tela inicial (que fica
        // pausada, mas à vista): aí o marcador segue lendo até a tela inicial sair de vista.
        if (!DoorWatch.fromScreen(prefs)) DoorWatch.stop();
        resumed = false;
    }

    @Override
    protected void onStart() {
        super.onStart();
        visible = true;
    }

    @Override
    protected void onStop() {
        super.onStop();
        visible = false;
        DoorWatch.stop();
    }

    /** Porta abriu ou fechou (vem de outra thread): redesenha onde ficam os avisos. */
    private final Runnable doorChanged = new Runnable() {
        @Override public void run() {
            handler.post(new Runnable() {
                @Override public void run() { if (resumed || visible) updateObdCard(); }
            });
        }
    };

    private boolean resumed, visible;
    /** Já avisou (desde que a central ligou) que a acessibilidade do marcador de porta desligou. */
    private static boolean toldScreenOff;
    /** Foi liberar a acessibilidade (ver o aviso de porta da central); ao voltar, confere. */
    private boolean askingScreen;
    /** Pulou a acessibilidade nesta vez: o teste segue sem olhar a tela. */
    private boolean screenSkipped;
    private long locSavedAt;
    /** Abriu a tela "Sobrepor a outros apps"; ao voltar, confere se foi liberado. */
    private boolean askingOverlay;

    /** A pessoa mexeu no launcher: depois disso ele não volta sozinho para a frente. */
    @Override
    public void onUserInteraction() {
        super.onUserInteraction();
        AutoFront.touched();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        try { unregisterReceiver(packageReceiver); } catch (IllegalArgumentException ignored) {}
        handler.removeCallbacksAndMessages(null);
        if (panel != null) panel.detach();
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) hideSystemBars();
    }

    /** É a tela inicial: o botão voltar não deve fechar nada. */
    @Override
    public void onBackPressed() {}

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req == REQ_DEFAULT_HOME) {
            askingDefault = false;
            boolean manual = manualDefaultAsk;
            manualDefaultAsk = false;
            if (DefaultHome.isDefault(this)) {
                Toast.makeText(this, "Pronto: agora é a tela inicial", Toast.LENGTH_SHORT).show();
            } else if (manual) {
                // Pediu pelo menu e o Android não mostrou a janela (ex.: recusou antes): vai pelos ajustes.
                Toast.makeText(this, "Escolha " + getString(R.string.app_name) + " em App de início", Toast.LENGTH_LONG).show();
                DefaultHome.openSettings(this);
            }
            return;
        }
        if (req == REQ_PICK && res == RESULT_OK && data != null) {
            String key = data.getStringExtra(AppsActivity.EXTRA_SLOT);
            if (key == null) return;
            if (data.getBooleanExtra(AppsActivity.EXTRA_RESET, false)) {
                prefs.setSlot(key, null);
            } else {
                String cn = data.getStringExtra(AppsActivity.EXTRA_COMPONENT);
                if (cn != null) prefs.setSlot(key, ComponentName.unflattenFromString(cn));
            }
            tilesDirty = true; // atualiza no onResume, que vem logo em seguida
        }
    }

    private void hideSystemBars() {
        if (Build.VERSION.SDK_INT >= 19) {
            getWindow().getDecorView().setSystemUiVisibility(
                    View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                            | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                            | View.SYSTEM_UI_FLAG_FULLSCREEN
                            | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
        }
    }

    // ---------------------------------------------------------------- interface

    private int px(float dp) { return Ui.dp(this, dp * k); }

    /** Tela em pé (centrais estilo Tesla). */
    private boolean portrait;

    private float sp(float v) { return Ui.t(v) * k; }

    private void buildUi() {
        accent = prefs.accent();
        float hDp = getResources().getDisplayMetrics().heightPixels
                / getResources().getDisplayMetrics().density;
        float wDp = getResources().getDisplayMetrics().widthPixels
                / getResources().getDisplayMetrics().density;
        portrait = hDp > wDp;
        // Tela em pé (estilo Tesla): a grade de referência é 768×1024 em vez de 1280×720.
        k = portrait ? Math.max(0.55f, Math.min(1.6f, Math.min(hDp / 1024f, wDp / 768f)))
                : Math.max(0.55f, Math.min(1.25f, Math.min(hDp / 720f, wDp / 1280f)));

        if (panel != null) {
            panel.detach();
            panel = null;
        }
        garage = prefs.theme() == Prefs.THEME_GARAGE;
        doorIcon = null;
        garageSpark = null;
        speedLabel = null;
        obdLabel = null;
        musicIcon = null;
        musicGlyphBox = null;
        musicName = null;
        java.util.Arrays.fill(tileIcons, null);
        java.util.Arrays.fill(tileGlyphs, null);
        java.util.Arrays.fill(tileTitles, null);
        java.util.Arrays.fill(tileSubtitles, null);
        if (prefs.theme() == Prefs.THEME_PANEL) {
            panel = new PanelHome(this, prefs, panelHost, accent, k);
            setRoot(panel.build());
            clock = panel.clock;
            date = panel.date;
            speed = panel.speed;
            speedUnit = panel.speedUnit;
            gpsStatus = panel.gpsStatus;
            obdValue = panel.obdValue;
            obdUnit = panel.obdUnit;
            obdSub = panel.obdSub;
            doorIcon = panel.doorIcon;
            panel.attach();
            tilesDirty = true;
            return;
        }
        if (garage) {
            setRoot(portrait ? buildGaragePortrait() : buildGarage());
            tilesDirty = true;
            return;
        }

        FrameLayout root = new FrameLayout(this);
        root.setBackgroundDrawable(new Backdrop(accent));

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(portrait ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);
        row.setPadding(px(36), px(30), px(30), px(28));
        root.addView(row, new FrameLayout.LayoutParams(-1, -1));

        // Em pé: relógio e cartões em cima (na altura que precisarem, para os botões de música
        // não serem cortados), os atalhos embaixo com o resto.
        row.addView(buildLeft(), portrait ? new LinearLayout.LayoutParams(-1, -2)
                : new LinearLayout.LayoutParams(0, -1, 0.37f));
        View divider = new View(this);
        divider.setBackgroundColor(Ui.LINE);
        LinearLayout.LayoutParams dl = portrait ? new LinearLayout.LayoutParams(-1, Math.max(1, px(1)))
                : new LinearLayout.LayoutParams(Math.max(1, px(1)), -1);
        if (portrait) dl.setMargins(px(8), px(22), px(8), px(22));
        else dl.setMargins(px(28), px(8), px(28), px(8));
        row.addView(divider, dl);
        row.addView(buildRight(), portrait ? new LinearLayout.LayoutParams(-1, 0, 0.5f)
                : new LinearLayout.LayoutParams(0, -1, 0.63f));

        setRoot(root);
        tilesDirty = true;
    }

    /** Põe a tela dentro da moldura que troca o visual ao deslizar o dedo para o lado. */
    private void setRoot(View content) {
        SwipeFrame f = new SwipeFrame(this, new SwipeFrame.Listener() {
            @Override public void onSwipe(final int dir) {
                // Troca depois do gesto terminar (não no meio do toque da tela antiga).
                handler.post(new Runnable() {
                    @Override public void run() { swipeTheme(dir); }
                });
            }
        });
        f.addView(content, new FrameLayout.LayoutParams(-1, -1));
        setContentView(f);
    }

    /** Deslizou para o lado: próximo (dir = 1) ou anterior (-1) visual, entrando pelo lado do gesto. */
    private void swipeTheme(int dir) {
        int t = prefs.theme();
        int next = dir > 0 ? Prefs.nextTheme(t) : Prefs.prevTheme(t);
        prefs.setTheme(next);
        rebuild();
        View root = getWindow().getDecorView().findViewById(android.R.id.content);
        if (root instanceof android.view.ViewGroup && ((android.view.ViewGroup) root).getChildCount() > 0) {
            View v = ((android.view.ViewGroup) root).getChildAt(0);
            float w = getResources().getDisplayMetrics().widthPixels;
            v.setTranslationX(dir * w * 0.25f);
            v.setAlpha(0f);
            v.animate().translationX(0).alpha(1f).setDuration(260)
                    .setInterpolator(new android.view.animation.DecelerateInterpolator()).start();
        }
        Toast.makeText(this, "Visual " + Prefs.THEME_NAMES[next], Toast.LENGTH_SHORT).show();
    }

    private View buildLeft() {
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);

        LinearLayout brand = new LinearLayout(this);
        brand.setOrientation(LinearLayout.HORIZONTAL);
        brand.setGravity(Gravity.CENTER_VERTICAL);
        TextView model = Ui.text(this, Car.UPPER, sp(17), Ui.bold(), Ui.TEXT);
        Ui.tracking(model, 0.22f);
        model.setPadding(0, 0, px(8), 0); // folga para a última letra com o espaçamento
        brand.addView(model);
        col.addView(brand);

        col.addView(new View(this), gap(10));

        clock = Ui.text(this, "00:00", sp(portrait ? 80 : 124), Ui.light(), Ui.TEXT);
        Ui.tracking(clock, -0.02f);
        clock.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { openClockApp(); }
        });
        // Porta aberta: o carro visto de cima, ao lado do relógio.
        LinearLayout clockRow = new LinearLayout(this);
        clockRow.setOrientation(LinearLayout.HORIZONTAL);
        clockRow.setGravity(Gravity.CENTER_VERTICAL);
        clockRow.addView(clock, new LinearLayout.LayoutParams(0, -2, 1f));
        doorIcon = new DoorIcon(this);
        clockRow.addView(doorIcon, new LinearLayout.LayoutParams(px(portrait ? 84 : 104), px(portrait ? 110 : 134)));
        col.addView(clockRow, new LinearLayout.LayoutParams(-1, -2));

        date = Ui.text(this, "", sp(21), Ui.medium(), Ui.TEXT_DIM);
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(-2, -2);
        dlp.setMargins(px(4), px(6), 0, 0);
        col.addView(date, dlp);

        col.addView(new View(this), gap(14));

        col.addView(buildSpeedCard(), new LinearLayout.LayoutParams(-1, px(portrait ? 156 : 148)));

        LinearLayout media = new LinearLayout(this);
        media.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams ml = new LinearLayout.LayoutParams(-1, px(portrait ? 68 : 84));
        ml.setMargins(0, px(14), 0, 0);
        media.addView(mediaButton(Glyph.PREV, KeyEvent.KEYCODE_MEDIA_PREVIOUS, "Faixa anterior"), weight(0, 7));
        media.addView(mediaButton(Glyph.PLAY, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, "Tocar ou pausar"), weight(7, 7));
        media.addView(mediaButton(Glyph.NEXT, KeyEvent.KEYCODE_MEDIA_NEXT, "Próxima faixa"), weight(7, 0));
        col.addView(media, ml);
        return col;
    }

    /** Espaço que estica (deitada) ou fixo (em pé, onde esta coluna tem a altura do que contém). */
    private LinearLayout.LayoutParams gap(int portraitDp) {
        return portrait ? new LinearLayout.LayoutParams(1, px(portraitDp)) : new LinearLayout.LayoutParams(1, 0, 1f);
    }

    private LinearLayout.LayoutParams weight(int left, int right) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -1, 1f);
        lp.setMargins(px(left), 0, px(right), 0);
        return lp;
    }

    /** Cartão duplo: velocidade (OBD2 ou GPS) à esquerda, consumo à direita. Abre o computador de bordo. */
    private View buildSpeedCard() {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setBackgroundDrawable(Ui.panel(this, accent, true));
        card.setPadding(px(20), px(12), px(20), px(12));
        card.setClickable(true);
        card.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { openConsumption(); }
        });
        card.setOnLongClickListener(sportLongPress);

        LinearLayout left = new LinearLayout(this);
        left.setOrientation(LinearLayout.VERTICAL);
        left.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (Obd.connected || hasLocationPermission()) openObd();
                else onSpeedPermissionTap();
            }
        });
        LinearLayout num = new LinearLayout(this);
        num.setOrientation(LinearLayout.HORIZONTAL);
        num.setGravity(Gravity.BOTTOM);
        speed = Ui.text(this, "--", sp(62), Ui.bold(), Ui.TEXT);
        speed.setMinWidth(px(100));
        speed.setGravity(Gravity.RIGHT | Gravity.BOTTOM);
        num.addView(speed);
        speedUnit = Ui.text(this, "km/h", sp(17), Ui.medium(), accent);
        LinearLayout.LayoutParams ul = new LinearLayout.LayoutParams(-2, -2);
        ul.setMargins(px(8), 0, 0, px(8));
        num.addView(speedUnit, ul);
        left.addView(num);
        gpsStatus = Ui.text(this, "", sp(13), Ui.medium(), Ui.TEXT_FAINT);
        gpsStatus.setEllipsize(android.text.TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams gl = new LinearLayout.LayoutParams(-2, -2);
        gl.setMargins(px(4), px(4), 0, 0);
        left.addView(gpsStatus, gl);
        // Largura fixa: o número muda (0 a 199) sem empurrar o consumo, e "km/h" nunca corta.
        card.addView(left, new LinearLayout.LayoutParams(px(176), -2));

        View div = new View(this);
        div.setBackgroundColor(Ui.LINE);
        LinearLayout.LayoutParams dl = new LinearLayout.LayoutParams(Math.max(1, px(1)), px(80));
        dl.setMargins(px(18), 0, px(18), 0);
        card.addView(div, dl);

        LinearLayout right = new LinearLayout(this);
        right.setOrientation(LinearLayout.VERTICAL);
        TextView label = Ui.text(this, "CONSUMO MÉDIO", sp(12), Ui.bold(), Ui.TEXT_DIM);
        Ui.tracking(label, 0.16f);
        label.setSingleLine(true);
        label.setEllipsize(android.text.TextUtils.TruncateAt.END);
        right.addView(label);
        obdLabel = label;
        LinearLayout val = new LinearLayout(this);
        val.setOrientation(LinearLayout.HORIZONTAL);
        val.setGravity(Gravity.BOTTOM);
        obdValue = Ui.text(this, "--", sp(36), Ui.bold(), Ui.TEXT);
        val.addView(obdValue);
        obdUnit = Ui.text(this, "km/L", sp(15), Ui.medium(), accent);
        LinearLayout.LayoutParams ol = new LinearLayout.LayoutParams(-2, -2);
        ol.setMargins(px(7), 0, 0, px(5));
        val.addView(obdUnit, ol);
        LinearLayout.LayoutParams vl = new LinearLayout.LayoutParams(-2, -2);
        vl.setMargins(0, px(4), 0, 0);
        right.addView(val, vl);
        obdSub = Ui.text(this, "", sp(13), Ui.medium(), Ui.TEXT_FAINT);
        obdSub.setEllipsize(android.text.TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(-1, -2);
        sl.setMargins(0, px(4), 0, 0);
        right.addView(obdSub, sl);
        card.addView(right, new LinearLayout.LayoutParams(0, -2, 1f));
        return card;
    }

    private void onSpeedPermissionTap() {
        if (Build.VERSION.SDK_INT >= 23 && prefs.askedLocation()
                && !shouldShowRequestPermissionRationale(Manifest.permission.ACCESS_FINE_LOCATION)) {
            // Usuário marcou "não perguntar de novo": abre os ajustes do app.
            try {
                startActivity(new Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        android.net.Uri.fromParts("package", getPackageName(), null)));
            } catch (ActivityNotFoundException ignored) {}
            Toast.makeText(this, "Permita a localização para ver a velocidade pelo GPS", Toast.LENGTH_LONG).show();
        } else {
            askLocationPermission();
        }
    }

    private void openObd() {
        startActivity(new Intent(this, ObdActivity.class));
    }

    /** Cartão do consumo: sem OBD2 abre direto o Abasteci (consumo medido na bomba). */
    private void openConsumption() {
        if (prefs.obdConfigured() || prefs.autoConnect()) openObd();
        else startActivity(new Intent(this, ObdActivity.class).putExtra(ObdActivity.EXTRA_OPEN, "refuel"));
    }

    /** Segurar o cartão da velocidade abre o painel esportivo. */
    private final View.OnLongClickListener sportLongPress = new View.OnLongClickListener() {
        @Override public boolean onLongClick(View v) {
            startActivity(new Intent(MainActivity.this, GaugeActivity.class));
            return true;
        }
    };

    private String maintLine;
    private long maintLineAt;

    /** Lembrete de manutenção mais urgente (recalculado a cada minuto). */
    private String maintReminder() {
        long now = System.currentTimeMillis();
        if (now - maintLineAt > 60000) {
            maintLineAt = now;
            maintLine = Maint.reminder(prefs.maintItems(), prefs.odometer(TripStore.get(this)), now);
        }
        return maintLine;
    }

    /** Atualiza os dois lugares de dados (velocidade, consumo ou o que o dono escolheu) quando o OBD2 muda. */
    private void updateObdCard() {
        if (doorIcon != null) doorIcon.setDoors(DoorWatch.doors);
        String out = outsideTemp();
        if (out == null ? shownOutside != null : !out.equals(shownOutside)) updateClock();
        if (obdValue == null) return;
        refreshRange();
        if (Obd.connected) sampleAverage(TripStore.get(this).trip.kmPerLiter());
        renderSlot(1);
        applyAlert();
        if (resumed) ObdActivity.maybeShowSummary(this, false);
        if (garageSpark != null) {
            // O gráfico é da média em km/L: só aparece quando o cartão mostra o consumo.
            garageSpark.setVisibility(prefs.homeData(1) == HomeData.AVG ? View.VISIBLE : View.INVISIBLE);
            garageSpark.setValues(avgTrend());
        }
        renderSlot(0);
        if (panel != null) panel.updateCar(Obd.connected ? rangeKm : Double.NaN);
    }

    /** Um dos dois lugares de dados da tela inicial (0: onde fica a velocidade, 1: onde fica o consumo). */
    private void renderSlot(int slot) {
        boolean first = slot == 0;
        TextView v = first ? speed : obdValue, u = first ? speedUnit : obdUnit, sub = first ? gpsStatus : obdSub;
        TextView l = first ? speedLabel : obdLabel;
        if (v == null || u == null || sub == null) return;
        int kind = prefs.homeData(slot);
        if (l != null) l.setText(HomeData.LABELS[kind]);
        u.setText(HomeData.UNITS[kind]);
        if (kind == HomeData.SPEED) showSpeed(v, u, sub);
        else if (kind == HomeData.AVG) showAverage(v, u, sub);
        else showObdValue(kind, v, u, sub);
    }

    /** Cor original de um texto (guardada na primeira vez): o número fica vermelho só às vezes. */
    private static int baseColor(TextView t) {
        if (!(t.getTag() instanceof Integer)) t.setTag(t.getCurrentTextColor());
        return (Integer) t.getTag();
    }

    /** Consumo médio: da viagem com o OBD2, da bomba sem ele. */
    private void showAverage(TextView v, TextView u, TextView sub) {
        TripStore store = TripStore.get(this);
        double avg = store.trip.kmPerLiter();
        v.setTextColor(baseColor(v));
        u.setTextColor(baseColor(u));
        if (Obd.connected) {
            // Sempre a média da viagem: o instantâneo pula a cada acelerada e confunde.
            // O instantâneo continua no computador de bordo.
            v.setText(avg > 0 && avg < 99 ? Ui.num(avg, 1) : "--");
            Accum t = store.trip;
            // Muito tempo parado ligado puxa a média para baixo: mostra quanto foi.
            boolean idled = t.idleSec >= 300 && t.idleSec > 0.25 * t.seconds;
            sub.setText("Média desta viagem · " + Ui.num(t.km, 1) + " km"
                    + (idled ? " · " + Ui.duration(t.idleSec) + " parado" : ""));
        } else if (!prefs.obdConfigured()) {
            // Sem OBD2: a média medida na bomba (km do painel e litros em cada Abasteci).
            double[] pump = prefs.pumpLog().average(3);
            v.setText(pump != null ? Ui.num(pump[0], 1) : "--");
            sub.setText(pump != null ? "Média na bomba · " + (int) pump[1] + (pump[1] == 1 ? " tanque" : " tanques")
                    : "Toque e informe o abastecimento");
        } else {
            v.setText(Ui.num(avg, 1));
            sub.setText(!Obd.running ? "Média da última viagem" : "OBD2: " + shortStatus(Obd.status));
        }
    }

    /** Temperatura do motor, bateria ou autonomia: vêm do OBD2. */
    private void showObdValue(int kind, TextView v, TextView u, TextView sub) {
        ObdEngine.Reading r = Obd.last;
        boolean on = Obd.connected && r != null;
        double x = !on ? Double.NaN : kind == HomeData.COOLANT ? r.coolant : kind == HomeData.VOLTS ? r.volts : rangeKm;
        v.setText(Double.isNaN(x) ? "--" : kind == HomeData.VOLTS ? Ui.num(x, 1) : String.valueOf(Math.round(x)));
        boolean warn = !Double.isNaN(x) && (kind == HomeData.COOLANT ? x >= Alerts.HOT_ON
                : kind == HomeData.VOLTS && x < 11.8);
        v.setTextColor(warn ? 0xFFFF5A4F : baseColor(v));
        u.setTextColor(baseColor(u));
        String what;
        if (!on) {
            what = !prefs.obdConfigured() && !prefs.autoConnect() ? "Precisa do adaptador OBD2"
                    : !Obd.running ? "Toque para ligar o OBD2" : "OBD2: " + shortStatus(Obd.status);
        } else if (kind == HomeData.COOLANT) {
            what = Double.isNaN(x) ? "O carro não informou" : x < 70 ? "Motor ainda frio" : warn ? "Motor quente" : "Motor na temperatura normal";
        } else if (kind == HomeData.VOLTS) {
            what = Double.isNaN(x) ? "O carro não informou" : x >= 13.2 ? "Carregando (alternador)" : warn ? "Bateria baixa" : "Tensão da bateria";
        } else {
            what = Double.isNaN(x) ? "Informe um tanque cheio no Abasteci" : "Com o combustível que resta";
        }
        sub.setText(what);
    }

    /** Alerta (motor esquentando, bateria, luz de injeção) ou manutenção na linha de baixo do 2º dado. */
    private void applyAlert() {
        if (obdSub == null) return;
        if (obdSub.getTag() == null) obdSub.setTag(obdSub.getCurrentTextColor());
        String alert = Obd.connected ? Obd.alert : null;
        // Manutenção vencendo: no primeiro minuto depois de conectar e com o OBD2 parado.
        boolean early = Obd.connected && System.currentTimeMillis() - Obd.connectedAt < 60000;
        if (alert == null && (early || !Obd.running)) {
            String m = maintReminder();
            if (m != null) alert = "Manutenção · " + m;
        }
        if (alert != null) obdSub.setText("⚠ " + alert);
        obdSub.setTextColor(alert != null ? ObdActivity.ALERT_COLOR : (Integer) obdSub.getTag());
    }

    /** Autonomia com o OBD2 ligado (a conta é pesada: no máximo a cada 15 s). */
    private void refreshRange() {
        ObdEngine.Reading r = Obd.last;
        if (Obd.connected && r != null && SystemClock.elapsedRealtime() - rangeAt > 15000) {
            rangeAt = SystemClock.elapsedRealtime();
            rangeKm = FuelInfo.get(prefs, TripStore.get(this), r).rangeKm;
        }
    }

    /** Média da viagem a cada 10 s (últimos 20 min) para o gráfico do cartão: curva suave. */
    private static final int TREND = 120;
    private final float[] trend = new float[TREND];
    private int trendCount;
    private long trendAt;

    private void sampleAverage(double avg) {
        long now = SystemClock.elapsedRealtime();
        if (now - trendAt < 10000 || !(avg > 0 && avg < 99)) return;
        trendAt = now;
        System.arraycopy(trend, 1, trend, 0, TREND - 1);
        trend[TREND - 1] = (float) avg;
        if (trendCount < TREND) trendCount++;
    }

    private float[] avgTrend() {
        float[] out = new float[trendCount];
        System.arraycopy(trend, TREND - trendCount, out, 0, trendCount);
        return out;
    }

    /** Motivo de não estar conectado, sem o "tentando de novo em X s". */
    private static String shortStatus(String st) {
        if (st == null) return "aguardando";
        int cut = st.indexOf(" · tentando");
        String t = cut > 0 ? st.substring(0, cut) : st;
        return t.isEmpty() ? "aguardando" : Character.toLowerCase(t.charAt(0)) + t.substring(1);
    }

    private View mediaButton(int glyph, final int keyCode, String description) {
        FrameLayout b = new FrameLayout(this);
        b.setBackgroundDrawable(Ui.panel(this, accent, false));
        b.setContentDescription(description);
        b.setClickable(true);
        b.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { sendMediaKey(keyCode); }
        });
        Glyph g = new Glyph(this, glyph, Ui.TEXT);
        b.addView(g, new FrameLayout.LayoutParams(px(34), px(34), Gravity.CENTER));
        return b;
    }

    private View buildRight() {
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);

        TextView hint = Ui.text(this, "Toque longo num atalho para trocar o app", sp(14), Ui.medium(), Ui.TEXT_FAINT);
        hint.setGravity(Gravity.RIGHT | Gravity.CENTER_VERTICAL);
        hint.setMinHeight(px(22));
        col.addView(hint, new LinearLayout.LayoutParams(-1, -2));

        LinearLayout grid = new LinearLayout(this);
        grid.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams gl = new LinearLayout.LayoutParams(-1, 0, 1f);
        gl.setMargins(0, px(14), 0, px(14));
        col.addView(grid, gl);

        int cols = 4;
        for (int r = 0; r < 2; r++) {
            LinearLayout line = new LinearLayout(this);
            line.setOrientation(LinearLayout.HORIZONTAL);
            LinearLayout.LayoutParams ll = new LinearLayout.LayoutParams(-1, 0, 1f);
            ll.setMargins(0, r == 0 ? 0 : px(7), 0, r == 0 ? px(7) : 0);
            grid.addView(line, ll);
            for (int c = 0; c < cols; c++) {
                int i = r * cols + c;
                LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(0, -1, 1f);
                tl.setMargins(c == 0 ? 0 : px(7), 0, c == cols - 1 ? 0 : px(7), 0);
                line.addView(buildTile(i), tl);
            }
        }

        LinearLayout dock = new LinearLayout(this);
        dock.setOrientation(LinearLayout.HORIZONTAL);
        col.addView(dock, new LinearLayout.LayoutParams(-1, px(84)));

        View apps = dockButton(Glyph.APPS, "TODOS OS APPS", true);
        apps.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                startActivity(new Intent(MainActivity.this, AppsActivity.class));
            }
        });
        LinearLayout.LayoutParams al = new LinearLayout.LayoutParams(0, -1, 2.6f);
        al.setMargins(0, 0, px(7), 0);
        dock.addView(apps, al);

        View color = dockButton(Glyph.PALETTE, "COR: " + Ui.ACCENT_NAMES[prefs.accentIndex()].toUpperCase(PT_BR), false);
        color.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                prefs.setAccentIndex((prefs.accentIndex() + 1) % Ui.ACCENTS.length);
                rebuild();
            }
        });
        LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(0, -1, 1.4f);
        cl.setMargins(px(7), 0, px(7), 0);
        dock.addView(color, cl);

        View opening = dockButton(Glyph.VIDEO, "VISUAL", false);
        opening.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { showVisualDialog(); }
        });
        LinearLayout.LayoutParams ol = new LinearLayout.LayoutParams(0, -1, 1.4f);
        ol.setMargins(px(7), 0, 0, 0);
        dock.addView(opening, ol);
        return col;
    }

    /** Refaz a tela inteira (troca de visual ou de cor). */
    private void rebuild() {
        buildUi();
        refreshTiles();
        updateClock();
        setGpsStatus(gpsStatusText);
        updateObdCard();
        hideSystemBars();
    }

    /**
     * Algumas centrais abrem o menu original delas quando ligam. No Android 10, para o launcher
     * vir para a frente nessa hora, o app precisa de "Sobrepor a outros apps".
     */
    private void askFrontPermission() {
        final String name = getString(R.string.app_name);
        new android.app.AlertDialog.Builder(this, android.app.AlertDialog.THEME_DEVICE_DEFAULT_DARK)
                .setTitle("Abrir sozinho ao ligar a central")
                .setMessage("Algumas centrais abrem o menu original delas quando ligam, mesmo com o " + name
                        + " como tela inicial padrão.\n\nPara o " + name + " abrir sozinho nessa hora, permita "
                        + "\"Sobrepor a outros apps\" para ele na próxima tela.")
                .setPositiveButton("Permitir", new android.content.DialogInterface.OnClickListener() {
                    @Override public void onClick(android.content.DialogInterface d, int w) {
                        openOverlaySettings();
                    }
                })
                .setNegativeButton("Agora não", null)
                .show();
    }

    /** Ajustes de "Sobrepor a outros apps" deste app (ou a tela do app, se a central não tiver a outra). */
    private void openOverlaySettings() {
        android.net.Uri pkg = android.net.Uri.parse("package:" + getPackageName());
        try {
            startActivity(new Intent(android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION, pkg));
            askingOverlay = true;
            return;
        } catch (RuntimeException ignored) { /* algumas centrais não têm essa tela */ }
        try {
            startActivity(new Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, pkg));
            askingOverlay = true;
            Toast.makeText(this, "Procure \"Sobrepor a outros apps\" ou \"Exibir sobre outros apps\"",
                    Toast.LENGTH_LONG).show();
        } catch (RuntimeException e) {
            Toast.makeText(this, "Esta central não mostra essa opção", Toast.LENGTH_LONG).show();
        }
    }

    /** A tela de manobra só abre sozinha na ré com "Sobrepor a outros apps" liberado. */
    private void askOverlayOnce() {
        if (prefs.overlayAsked() || !prefs.manobraAuto() || ReverseWatch.canPopUp(this)) return;
        prefs.setOverlayAsked();
        new android.app.AlertDialog.Builder(this, android.app.AlertDialog.THEME_DEVICE_DEFAULT_DARK)
                .setTitle("Tela de manobra na ré")
                .setMessage("Para a tela de manobra abrir sozinha quando você engatar a ré, permita "
                        + "\"Sobrepor a outros apps\" para o " + Car.NAME + " na próxima tela.\n\n"
                        + "Se ela não conseguir a imagem da câmera de trás, fecha sozinha e fica a tela de ré da central.")
                .setPositiveButton("Permitir", new android.content.DialogInterface.OnClickListener() {
                    @Override public void onClick(android.content.DialogInterface d, int w) {
                        try {
                            startActivity(new Intent(android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                    android.net.Uri.parse("package:" + getPackageName())));
                        } catch (RuntimeException ignored) {}
                    }
                })
                .setNegativeButton("Agora não", null)
                .show();
    }

    /** Visual da tela inicial, cor de destaque, carro e abertura (a da Citroën, só no C4). */
    private void showVisualDialog() {
        final boolean on = prefs.bootSplash();
        final int theme = prefs.theme();
        String other = Prefs.THEME_NAMES[Prefs.nextTheme(theme)];
        final java.util.List<String> items = new java.util.ArrayList<>();
        final java.util.List<Integer> acts = new java.util.ArrayList<>();
        items.add("Visual: " + Prefs.THEME_NAMES[theme] + "  ·  trocar para " + other); acts.add(0);
        items.add("Cor de destaque: " + Ui.ACCENT_NAMES[prefs.accentIndex()] + "  ·  trocar"); acts.add(1);
        items.add("Tamanho das letras: " + sizeName(prefs.textSize()) + "  ·  trocar"); acts.add(14);
        items.add("Tamanho dos ícones: " + sizeName(prefs.iconSize()) + "  ·  trocar"); acts.add(15);
        final boolean front = prefs.openOnPowerOn();
        items.add("Abrir sozinho ao ligar a central: " + (front ? "ligado  ·  desligar" : "desligado  ·  ligar")); acts.add(16);
        if (front && AutoFront.needsPermission(this)) {
            items.add("Permitir abrir sozinho (\"Sobrepor a outros apps\")"); acts.add(17);
        }
        if (Car.C4) {
            items.add("Ver a abertura agora"); acts.add(2);
            items.add("Abertura ao ligar a central: " + (on ? "ligada  ·  desligar" : "desligada  ·  ligar")); acts.add(3);
        }
        items.add("Foto do carro (Garagem): " + Prefs.CAR_NAMES[prefs.carPhoto()] + "  ·  trocar"); acts.add(4);
        items.add("Dados na tela: " + HomeData.NAMES[prefs.homeData(0)] + " e "
                + HomeData.NAMES[prefs.homeData(1)].toLowerCase(java.util.Locale.ROOT) + "  ·  trocar"); acts.add(13);
        if (!Edition.SO_C4) { items.add("Carro: " + Car.MODELS[Car.model] + "  ·  trocar"); acts.add(12); }
        items.add(Car.CHOICE_ITEM + ": " + Car.NAMES[prefs.carColor()] + "  ·  trocar"); acts.add(5);
        if (Car.lights(prefs.carColor())) { items.add("Personalizar o carro: cromados, rodas, vidros, LED e placa"); acts.add(6); }
        items.add("Brilho à noite: " + (prefs.nightLevel() == 0 ? "desligado" : prefs.nightLevel() + "%") + "  ·  trocar"); acts.add(7);
        items.add("Marcador de porta aberta: " + (DoorProbe.running() ? "testando  ·  ver"
                : DoorWatch.configured(prefs) ? "ligado  ·  ajustar" : "descobrir na central")); acts.add(18);
        // Edição de venda: sem os itens da câmera de ré.
        if (Edition.MANOBRA) {
            items.add("Tela de ré: teste da central" + (ReverseProbe.running() ? "  ·  gravando, toque para ver"
                    : ReverseProbe.hasResult() ? "  ·  ver resultado" : "")); acts.add(8);
            items.add("Manobra & câmera de ré (abre a tela)"); acts.add(9);
        }
        if (Car.CREDITS != null) { items.add("Créditos das fotos do carro"); acts.add(10); }
        if (!DefaultHome.isDefault(this)) { items.add("Tornar este app a tela inicial padrão"); acts.add(11); }
        new android.app.AlertDialog.Builder(this, android.app.AlertDialog.THEME_DEVICE_DEFAULT_DARK)
                .setTitle("Visual")
                .setItems(items.toArray(new String[0]), new android.content.DialogInterface.OnClickListener() {
                    @Override public void onClick(android.content.DialogInterface d, int which) {
                        switch (acts.get(which)) {
                            case 0:
                                prefs.setTheme(Prefs.nextTheme(theme));
                                rebuild();
                                showVisualDialog();
                                break;
                            case 1:
                                prefs.setAccentIndex((prefs.accentIndex() + 1) % Ui.ACCENTS.length);
                                rebuild();
                                showVisualDialog();
                                break;
                            case 2:
                                SplashActivity.show(MainActivity.this);
                                break;
                            case 12:
                                chooseCarModel(false);
                                break;
                            case 13:
                                chooseHomeData();
                                break;
                            case 14:
                                chooseTextSize();
                                break;
                            case 15:
                                chooseIconSize();
                                break;
                            case 3:
                                prefs.setBootSplash(!on);
                                Toast.makeText(MainActivity.this,
                                        on ? "Abertura desligada" : "Abertura ligada: toca quando a central ligar",
                                        Toast.LENGTH_SHORT).show();
                                break;
                            case 4:
                                prefs.setCarPhoto(Prefs.nextCarPhoto(prefs.carPhoto()));
                                if (prefs.theme() != Prefs.THEME_GARAGE) prefs.setTheme(Prefs.THEME_GARAGE);
                                rebuild();
                                showVisualDialog();
                                break;
                            case 5:
                                chooseCarColor();
                                break;
                            case 6:
                                customizeCar();
                                break;
                            case 7:
                                nextNightLevel();
                                break;
                            case 8:
                                reverseProbe();
                                break;
                            case 10:
                                new android.app.AlertDialog.Builder(MainActivity.this, android.app.AlertDialog.THEME_DEVICE_DEFAULT_DARK)
                                        .setTitle("Créditos das fotos").setMessage(Car.CREDITS)
                                        .setPositiveButton("OK", null).show();
                                break;
                            case 11:
                                manualDefaultAsk = true;
                                askingDefault = DefaultHome.ask(MainActivity.this, REQ_DEFAULT_HOME);
                                break;
                            case 9:
                                startActivity(new Intent(MainActivity.this, ManobraActivity.class));
                                break;
                            case 16:
                                prefs.setOpenOnPowerOn(!front);
                                if (!front && AutoFront.needsPermission(MainActivity.this)) {
                                    askFrontPermission();
                                } else {
                                    Toast.makeText(MainActivity.this, front ? "Não abre mais sozinho ao ligar"
                                            : "Ligado: abre sozinho quando a central ligar", Toast.LENGTH_SHORT).show();
                                }
                                break;
                            case 17:
                                askFrontPermission();
                                break;
                            case 18:
                                doorMenu();
                                break;
                        }
                    }
                })
                .setNegativeButton("Fechar", null)
                .show();
    }

    /**
     * Qual é o carro (C4 Lounge, Onix, HB20...). Na primeira vez que o app abre não dá para
     * fechar sem escolher; depois de escolher o carro, abre a escolha do modelo e da cor.
     */
    private void chooseCarModel(final boolean first) {
        final int[] cars = Car.choices();
        String[] names = new String[cars.length];
        int cur = -1;
        for (int i = 0; i < cars.length; i++) {
            names[i] = Car.MODELS[cars[i]];
            if (cars[i] == Car.model) cur = i;
        }
        android.app.AlertDialog.Builder b = new android.app.AlertDialog.Builder(this, android.app.AlertDialog.THEME_DEVICE_DEFAULT_DARK)
                .setTitle(first ? "Qual é o seu carro?" : "Carro")
                .setSingleChoiceItems(names, first ? -1 : cur, new android.content.DialogInterface.OnClickListener() {
                    @Override public void onClick(android.content.DialogInterface d, int which) {
                        int m = cars[which];
                        boolean changed = first || m != Car.model;
                        prefs.setCarModel(m);
                        if (prefs.theme() == Prefs.THEME_GARAGE && prefs.carPhoto() != Prefs.CAR_RENDER) {
                            prefs.setCarPhoto(Prefs.CAR_RENDER);
                        }
                        d.dismiss();
                        rebuild();
                        // edição exclusiva: o C4 Lounge já vem com o render do carro do cliente, sem perguntar a cor
                        if (changed && !(Edition.EXCLUSIVO && m == Car.C4_LOUNGE)) chooseCarColor();
                        else if (!first) showVisualDialog();
                    }
                });
        if (first) b.setCancelable(false);
        else b.setNegativeButton("Fechar", null);
        b.show();
    }

    /**
     * Na primeira vez: pergunta o carro. Quem já usava o app (atualização) fica com o C4.
     * No C4 Lounge, pergunta uma vez qual é (2013 a 2016 ou 2017 em diante), também a quem atualizou.
     */
    private void askCarIfNew() {
        if (prefs.carChosen()) {
            if (Car.C4 && !prefs.c4ModelAsked()) chooseC4Model();
            return;
        }
        boolean fresh = true;
        try {
            android.content.pm.PackageInfo pi = getPackageManager().getPackageInfo(getPackageName(), 0);
            fresh = pi.firstInstallTime == pi.lastUpdateTime;
        } catch (Exception ignored) {}
        if (fresh) chooseCarModel(true);
        else prefs.setCarModel(Car.C4_LOUNGE);
    }

    /**
     * O que aparece nos dois lugares de dados da tela inicial (nos três visuais): no lugar da
     * velocidade e no lugar do consumo. Ex.: temperatura do motor no lugar da velocidade.
     */
    private void chooseHomeData() {
        String[] where = {
                "1º dado (onde fica a velocidade): " + HomeData.NAMES[prefs.homeData(0)],
                "2º dado (onde fica o consumo): " + HomeData.NAMES[prefs.homeData(1)]};
        new android.app.AlertDialog.Builder(this, android.app.AlertDialog.THEME_DEVICE_DEFAULT_DARK)
                .setTitle("Dados na tela")
                .setItems(where, new android.content.DialogInterface.OnClickListener() {
                    @Override public void onClick(android.content.DialogInterface d, final int slot) {
                        new android.app.AlertDialog.Builder(MainActivity.this, android.app.AlertDialog.THEME_DEVICE_DEFAULT_DARK)
                                .setTitle(slot == 0 ? "1º dado (onde fica a velocidade)" : "2º dado (onde fica o consumo)")
                                .setSingleChoiceItems(HomeData.NAMES, prefs.homeData(slot), new android.content.DialogInterface.OnClickListener() {
                                    @Override public void onClick(android.content.DialogInterface d2, int which) {
                                        prefs.setHomeData(slot, which);
                                        d2.dismiss();
                                        rebuild();
                                        chooseHomeData();
                                    }
                                })
                                .setNegativeButton("Voltar", new android.content.DialogInterface.OnClickListener() {
                                    @Override public void onClick(android.content.DialogInterface d2, int w) { chooseHomeData(); }
                                })
                                .show();
                    }
                })
                .setNegativeButton("Fechar", null)
                .show();
    }

    /**
     * Cor do carro no render 3D (visuais Painel e Garagem). No C4 Lounge e nos carros com mais
     * de um modelo (Onix e Onix Plus, os três C3...), primeiro o modelo.
     */
    private void chooseCarColor() {
        if (Car.C4) chooseC4Model();
        else if (Car.MODEL_NAMES != null) chooseVariant();
        else chooseCarColor(0, Car.KEYS.length, Car.CHOICE_TITLE, Car.NAMES);
    }

    /** Qual dos modelos do carro (ex.: C3 2013 a 2022); depois, a cor dele. */
    private void chooseVariant() {
        final int n = Car.KEYS.length / Car.MODEL_NAMES.length;
        new android.app.AlertDialog.Builder(this, android.app.AlertDialog.THEME_DEVICE_DEFAULT_DARK)
                .setTitle("Qual é o seu " + Car.NAME + "?")
                .setSingleChoiceItems(Car.MODEL_NAMES, prefs.carColor() / n,
                        new android.content.DialogInterface.OnClickListener() {
                    @Override public void onClick(android.content.DialogInterface d, int which) {
                        d.dismiss();
                        chooseCarColor(which * n, (which + 1) * n, "Cor: " + Car.MODEL_NAMES[which], Car.COLORS);
                    }
                })
                .setNegativeButton("Fechar", null)
                .show();
    }

    /** C4 Lounge: 2013 a 2016 (antes do facelift) ou 2017 em diante; depois, a cor dele. */
    private void chooseC4Model() {
        prefs.setC4ModelAsked();
        new android.app.AlertDialog.Builder(this, android.app.AlertDialog.THEME_DEVICE_DEFAULT_DARK)
                .setTitle("Qual é o seu C4 Lounge?")
                .setSingleChoiceItems(Car.C4_MODELS, Car.lights(prefs.carColor()) ? 1 : 0,
                        new android.content.DialogInterface.OnClickListener() {
                    @Override public void onClick(android.content.DialogInterface d, int which) {
                        d.dismiss();
                        if (which == 0) chooseCarColor(Car.C4_2013, Car.KEYS.length, "Cor do C4 Lounge 2013 a 2016", Car.COLORS);
                        else chooseCarColor(0, Car.C4_2013, "Cor do C4 Lounge 2017 em diante", Car.COLORS);
                    }
                })
                .setNegativeButton("Fechar", null)
                .show();
    }

    /** Escolhe entre as opções from..to-1 do render (Car.KEYS), com os nomes dados. */
    private void chooseCarColor(final int from, int to, String title, String[] names) {
        int cur = prefs.carColor();
        new android.app.AlertDialog.Builder(this, android.app.AlertDialog.THEME_DEVICE_DEFAULT_DARK)
                .setTitle(title)
                .setSingleChoiceItems(java.util.Arrays.copyOfRange(names, from, to), cur >= from && cur < to ? cur - from : -1,
                        new android.content.DialogInterface.OnClickListener() {
                    @Override public void onClick(android.content.DialogInterface d, int which) {
                        prefs.setCarColor(from + which);
                        if (prefs.theme() == Prefs.THEME_GARAGE && prefs.carPhoto() != Prefs.CAR_RENDER) {
                            prefs.setCarPhoto(Prefs.CAR_RENDER);
                        }
                        d.dismiss();
                        rebuild();
                        showVisualDialog();
                    }
                })
                .setNegativeButton("Fechar", null)
                .show();
    }

    /** Teste da ré: grava o que muda na central quando a ré é engatada (só lê). */
    private void reverseProbe() {
        if (ReverseProbe.running() || ReverseProbe.hasResult()) {
            ReverseProbe.stop(this);
            android.widget.TextView tv = new android.widget.TextView(this);
            tv.setText(ReverseProbe.report());
            tv.setTextIsSelectable(true);
            tv.setTextSize(Ui.t(13));
            tv.setTypeface(android.graphics.Typeface.MONOSPACE);
            int pad = Ui.dp(this, 16);
            tv.setPadding(pad, pad, pad, pad);
            android.widget.ScrollView sv = new android.widget.ScrollView(this);
            sv.addView(tv);
            new android.app.AlertDialog.Builder(this, android.app.AlertDialog.THEME_DEVICE_DEFAULT_DARK)
                    .setTitle("Resultado do teste da ré (" + versionName() + ")")
                    .setView(sv)
                    .setPositiveButton("Fechar", null)
                    .setNeutralButton("Gravar de novo", new android.content.DialogInterface.OnClickListener() {
                        @Override public void onClick(android.content.DialogInterface d, int w) { startReverseProbe(); }
                    })
                    .show();
            return;
        }
        new android.app.AlertDialog.Builder(this, android.app.AlertDialog.THEME_DEVICE_DEFAULT_DARK)
                .setTitle("Teste da tela de ré")
                .setMessage("Serve para descobrir se o app consegue saber quando a ré é engatada e ler os sensores "
                        + "de estacionamento. Só lê; não mexe em nada.\n\n"
                        + "1. Com o carro ligado e parado, toque em COMEÇAR.\n"
                        + "2. Engate a ré por uns 10 segundos, com algo perto do para-choque de trás "
                        + "(as barrinhas mudando).\n"
                        + "3. Volte para P, aperte Home e abra de novo Visual → Tela de ré.\n"
                        + "4. Tire foto do resultado (role até o fim) e me mande.\n\n"
                        + "Ele grava por até 2 minutos.")
                .setPositiveButton("COMEÇAR", new android.content.DialogInterface.OnClickListener() {
                    @Override public void onClick(android.content.DialogInterface d, int w) { startReverseProbe(); }
                })
                .setNegativeButton("Cancelar", null)
                .show();
    }

    private String versionName() {
        try {
            return getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
        } catch (Exception e) {
            return "?";
        }
    }

    private void startReverseProbe() {
        ReverseProbe.start(this);
        Toast.makeText(this, "Gravando por 2 minutos: engate a ré agora", Toast.LENGTH_LONG).show();
    }

    /**
     * Aviso de porta aberta. O OBD2 não informa a porta: quem sabe é o módulo CAN da central, e
     * cada central guarda isso de um jeito. O teste descobre onde (só lê) e a pessoa escolhe.
     */
    private void doorMenu() {
        if (DoorProbe.running()) {
            showDoorLive();
            return;
        }
        if (!DoorWatch.configured(prefs)) {
            showDoorIntro();
            return;
        }
        // A porta vem do aviso da central na tela e a acessibilidade desligou (ex.: central restaurada).
        final boolean lost = DoorWatch.fromScreen(prefs) && !DoorScreen.on();
        String[] items = lost
                ? new String[]{"Liberar de novo o aviso da central (a acessibilidade desligou)",
                        "Ensinar as outras portas (passageiro, traseiras e porta-malas)", "Fazer o teste de novo",
                        "Desligar o marcador"}
                : new String[]{"Ensinar as outras portas (passageiro, traseiras e porta-malas)", "Fazer o teste de novo",
                        "Desligar o marcador"};
        new android.app.AlertDialog.Builder(this, android.app.AlertDialog.THEME_DEVICE_DEFAULT_DARK)
                .setTitle("Marcador de porta aberta: ligado")
                .setItems(items, new android.content.DialogInterface.OnClickListener() {
                    @Override public void onClick(android.content.DialogInterface d, int w) {
                        if (lost && w == 0) {
                            askScreenAccess();
                            return;
                        }
                        if (lost) w--;
                        if (w == 0) teachDoor(1);
                        else if (w == 1) showDoorIntro();
                        else {
                            DoorWatch.forget(prefs);
                            DoorWatch.start(MainActivity.this, prefs, doorChanged);
                            Toast.makeText(MainActivity.this, "Marcador de porta aberta desligado", Toast.LENGTH_SHORT).show();
                            updateObdCard();
                        }
                    }
                })
                .setNegativeButton("Fechar", null)
                .show();
    }

    /**
     * Marcador de porta aberta. O OBD2 não informa a porta: quem sabe é o módulo CAN da central, e
     * cada central guarda isso de um jeito. O teste descobre onde (só lê) e a pessoa escolhe.
     */
    private void showDoorIntro() {
        if (!DoorScreen.on() && !screenSkipped) {
            askScreenAccess();
            return;
        }
        android.app.AlertDialog.Builder b = new android.app.AlertDialog.Builder(this, android.app.AlertDialog.THEME_DEVICE_DEFAULT_DARK)
                .setTitle("Marcador de porta aberta")
                .setMessage("A tela inicial mostra o carro visto de cima com a porta aberta, como no painel. "
                        + "O OBD2 não informa a porta: quem sabe é o módulo CAN da central, e cada central guarda "
                        + "isso de um jeito. Este teste procura onde fica na sua. Só lê; não mexe em nada."
                        + (DoorScreen.on() ? " Ele olha também o aviso de porta que a própria central mostra na tela." : "")
                        + "\n\n"
                        + "1. Ligue a chave (o motor pode ficar desligado), feche todas as portas e toque em COMEÇAR.\n"
                        + "2. Espere aparecer \"PODE ABRIR\" (uns segundos).\n"
                        + "3. Abra a porta do motorista, espere 3 segundos e feche. Faça isso 3 vezes.\n"
                        + "4. Toque em PRONTO e escolha o que mudou junto com a porta.")
                .setPositiveButton("COMEÇAR", new android.content.DialogInterface.OnClickListener() {
                    @Override public void onClick(android.content.DialogInterface d, int w) { startDoorProbe(); }
                })
                .setNegativeButton("Fechar", null);
        if (DoorProbe.hasResult() || DoorProbe.saved(this) != null) {
            b.setNeutralButton("ÚLTIMO TESTE", new android.content.DialogInterface.OnClickListener() {
                @Override public void onClick(android.content.DialogInterface d, int w) {
                    // Com a central desligada e ligada de novo, o teste só existe no relatório guardado.
                    if (DoorProbe.hasResult()) showDoorResult();
                    else showDoorReportText(DoorProbe.saved(MainActivity.this));
                }
            });
        }
        b.show();
    }

    /**
     * Tem central que desenha a porta aberta sozinha e não passa isso para outros apps. Com a
     * acessibilidade liberada, o launcher vê esse aviso na tela ({@link DoorScreen}).
     */
    private void askScreenAccess() {
        boolean half = DoorScreen.enabled(this); // liberada, mas a central não ligou o serviço
        String name = getString(R.string.app_name);
        new android.app.AlertDialog.Builder(this, android.app.AlertDialog.THEME_DEVICE_DEFAULT_DARK)
                .setTitle("Ver o aviso da própria central")
                .setMessage((half
                        ? "A acessibilidade do " + name + " está liberada, mas a central não ligou. Toque em LIBERAR, "
                                + "desligue e ligue de novo o " + name + " na lista e volte aqui.\n\n"
                        : "Tem central que desenha a porta aberta sozinha e não passa isso para outros apps. Para o "
                                + "launcher enxergar esse aviso, libere ele em Acessibilidade:\n\n"
                                + "1. Toque em LIBERAR.\n"
                                + "2. Na lista, toque em \"" + name + "\" e ligue.\n"
                                + "3. Volte aqui e faça o teste da porta.\n\n")
                        + "O launcher só olha o aviso de porta dos apps da central. Não lê textos e não mexe em nada.")
                .setPositiveButton("LIBERAR", new android.content.DialogInterface.OnClickListener() {
                    @Override public void onClick(android.content.DialogInterface d, int w) { openScreenSettings(); }
                })
                .setNeutralButton("PULAR", new android.content.DialogInterface.OnClickListener() {
                    @Override public void onClick(android.content.DialogInterface d, int w) {
                        screenSkipped = true;
                        showDoorIntro();
                    }
                })
                .setNegativeButton("Fechar", null)
                .show();
    }

    private void openScreenSettings() {
        askingScreen = true;
        try {
            startActivity(new Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS));
        } catch (RuntimeException e) {
            try {
                startActivity(new Intent(android.provider.Settings.ACTION_SETTINGS));
                Toast.makeText(this, "Procure \"Acessibilidade\" nos ajustes e ligue o " + getString(R.string.app_name),
                        Toast.LENGTH_LONG).show();
            } catch (RuntimeException e2) {
                askingScreen = false;
                Toast.makeText(this, "Esta central não abre os ajustes de Acessibilidade", Toast.LENGTH_LONG).show();
            }
        }
    }

    /** Voltou dos ajustes de Acessibilidade. */
    private void screenBack() {
        if (DoorScreen.on()) {
            Toast.makeText(this, "Liberado: o launcher já vê o aviso da central", Toast.LENGTH_LONG).show();
            if (DoorWatch.fromScreen(prefs)) DoorWatch.start(this, prefs, doorChanged);
            else if (!DoorProbe.running()) showDoorIntro();
        } else if (DoorScreen.enabled(this)) {
            Toast.makeText(this, "Liberado, mas a central ainda não ligou. Espere uns segundos e abra o marcador de novo.",
                    Toast.LENGTH_LONG).show();
        } else {
            Toast.makeText(this, "Ainda não foi liberado", Toast.LENGTH_SHORT).show();
        }
    }

    /** Como pedir cada porta (na ordem de {@link DoorMap#DOORS}). */
    private static final String[] DOOR_ASK = {"a porta do motorista", "a porta do passageiro",
            "a porta traseira esquerda (atrás do motorista)", "a porta traseira direita", "o porta-malas"};

    /**
     * Ensina as outras portas, uma de cada vez: com só ela aberta, guarda o valor do sinal. Assim o
     * desenho mostra a porta certa (centrais que mandam um valor por porta).
     */
    private void teachDoor(final int i) {
        if (i >= DoorMap.DOORS.length) {
            Toast.makeText(this, "Pronto: o desenho mostra cada porta que você ensinou.", Toast.LENGTH_LONG).show();
            return;
        }
        new android.app.AlertDialog.Builder(this, android.app.AlertDialog.THEME_DEVICE_DEFAULT_DARK)
                .setTitle("Ensinar as portas (" + i + " de " + (DoorMap.DOORS.length - 1) + ")")
                .setMessage("Com as outras fechadas, abra só " + DOOR_ASK[i] + " e toque em PRONTO.")
                .setPositiveButton("PRONTO", new android.content.DialogInterface.OnClickListener() {
                    @Override public void onClick(android.content.DialogInterface d, int w) {
                        String v = DoorWatch.current(MainActivity.this, prefs);
                        if (!Toggles.isOpen(v, prefs.doorClosed())) {
                            Toast.makeText(MainActivity.this, "O sinal não mudou com essa porta. Pulei.", Toast.LENGTH_LONG).show();
                        } else {
                            String before = prefs.doorMap();
                            String after = DoorMap.put(before, v, DoorMap.DOORS[i]);
                            prefs.setDoorMap(after);
                            if (DoorMap.parse(after).containsValue(DoorMap.ANY) && !DoorMap.parse(before).containsValue(DoorMap.ANY)) {
                                Toast.makeText(MainActivity.this, "Essa central manda o mesmo sinal para as portas: o desenho "
                                        + "vai mostrar que tem porta aberta, sem dizer qual.", Toast.LENGTH_LONG).show();
                            }
                            DoorWatch.refresh();
                        }
                        teachDoor(i + 1);
                    }
                })
                .setNeutralButton("PULAR", new android.content.DialogInterface.OnClickListener() {
                    @Override public void onClick(android.content.DialogInterface d, int w) { teachDoor(i + 1); }
                })
                .setNegativeButton("CANCELAR", null)
                .show();
    }

    private void startDoorProbe() {
        DoorProbe.start(this);
        showDoorLive();
    }

    /** Enquanto grava, o que muda aparece na hora. */
    private void showDoorLive() {
        final android.widget.TextView tv = new android.widget.TextView(this);
        tv.setTextSize(Ui.t(14));
        tv.setTypeface(android.graphics.Typeface.MONOSPACE);
        int pad = Ui.dp(this, 16);
        tv.setPadding(pad, pad, pad, pad);
        tv.setText(DoorProbe.live());
        android.widget.ScrollView sv = new android.widget.ScrollView(this);
        sv.addView(tv);
        final android.app.AlertDialog dlg = new android.app.AlertDialog.Builder(this, android.app.AlertDialog.THEME_DEVICE_DEFAULT_DARK)
                .setTitle("Teste da porta")
                .setView(sv)
                .setPositiveButton("PRONTO", new android.content.DialogInterface.OnClickListener() {
                    @Override public void onClick(android.content.DialogInterface d, int w) {
                        DoorProbe.stop(MainActivity.this);
                        askCentralShows();
                    }
                })
                .setNegativeButton("CANCELAR", new android.content.DialogInterface.OnClickListener() {
                    @Override public void onClick(android.content.DialogInterface d, int w) { DoorProbe.stop(MainActivity.this); }
                })
                .create();
        dlg.setCanceledOnTouchOutside(false);
        dlg.show();
        handler.postDelayed(new Runnable() {
            @Override public void run() {
                if (!dlg.isShowing()) return;
                tv.setText(DoorProbe.live());
                handler.postDelayed(this, 500);
            }
        }, 500);
    }

    /**
     * A tela da central mostra a porta sozinha? Vai no relatório: se mostra, o módulo CAN entende a
     * porta deste carro e falta achar onde a central guarda; se não, a porta nem chega na central.
     */
    private void askCentralShows() {
        android.content.DialogInterface.OnClickListener answer = new android.content.DialogInterface.OnClickListener() {
            @Override public void onClick(android.content.DialogInterface d, int w) {
                DoorProbe.centralShows = w == android.content.DialogInterface.BUTTON_POSITIVE ? "sim"
                        : w == android.content.DialogInterface.BUTTON_NEGATIVE ? "não" : "não reparou";
                DoorProbe.save(MainActivity.this);
                showDoorResult();
            }
        };
        android.app.AlertDialog dlg = new android.app.AlertDialog.Builder(this, android.app.AlertDialog.THEME_DEVICE_DEFAULT_DARK)
                .setTitle("Uma pergunta")
                .setMessage("Quando você abriu a porta, a tela da central mostrou sozinha algum aviso ou desenho de "
                        + "porta aberta?\n\n(O painel do carro não conta: só a tela da central.)")
                .setPositiveButton("SIM", answer)
                .setNegativeButton("NÃO", answer)
                .setNeutralButton("NÃO REPAREI", answer)
                .create();
        dlg.setCancelable(false);
        dlg.show();
    }

    /** Depois do teste: escolher o que mudou junto com a porta (ou ver o relatório para mandar). */
    private void showDoorResult() {
        final java.util.List<Toggles.Item> c = DoorProbe.candidates();
        if (c.isEmpty()) {
            showDoorReport("Nada foi e voltou junto com a porta. Toque em ENVIAR: o relatório chega direto pra mim "
                    + "e com ele eu vejo onde esta central guarda a porta.\n\n");
            return;
        }
        final int n = Math.min(c.size(), 8);
        String[] items = new String[n + 1];
        for (int i = 0; i < n; i++) items[i] = DoorProbe.describe(c.get(i));
        items[n] = "Nenhum destes  ·  ver o relatório";
        new android.app.AlertDialog.Builder(this, android.app.AlertDialog.THEME_DEVICE_DEFAULT_DARK)
                .setTitle("O que mudou junto com a porta?")
                .setItems(items, new android.content.DialogInterface.OnClickListener() {
                    @Override public void onClick(android.content.DialogInterface d, int w) {
                        if (w >= n) {
                            showDoorReport("");
                            return;
                        }
                        Toggles.Item it = c.get(w);
                        if (ScreenFeatures.isWindow(it.key)) {
                            // Janela do aviso da central: as partes que aparecem nela dizem qual porta
                            // (se também foram e voltaram); com ela fechada, valem 0 do mesmo jeito.
                            for (Toggles.Item o : c) if (o.key.equals(it.key + ScreenFeatures.VIEWS)) it = o;
                        }
                        String closed = it.closed(), open = null;
                        for (String v : it.values) {
                            if (Toggles.isOpen(v, closed)) { open = v; break; }
                        }
                        prefs.setDoor(it.key, closed, open == null ? "" : DoorMap.put("", open, DoorMap.FL));
                        DoorWatch.start(MainActivity.this, prefs, doorChanged);
                        updateObdCard();
                        askTeachDoors();
                    }
                })
                .setNegativeButton("Fechar", null)
                .show();
    }

    private void askTeachDoors() {
        new android.app.AlertDialog.Builder(this, android.app.AlertDialog.THEME_DEVICE_DEFAULT_DARK)
                .setTitle("Pronto: marcador ligado")
                .setMessage("Abra a porta do motorista e veja o desenho do carro na tela inicial.\n\n"
                        + "Quer ensinar as outras portas agora (passageiro, traseiras e porta-malas)? Leva 1 minuto "
                        + "e o desenho passa a mostrar a porta certa.")
                .setPositiveButton("ENSINAR", new android.content.DialogInterface.OnClickListener() {
                    @Override public void onClick(android.content.DialogInterface d, int w) { teachDoor(1); }
                })
                .setNegativeButton("DEPOIS", null)
                .show();
    }

    private void showDoorReport(String head) {
        showDoorReportText(head + DoorProbe.report());
    }

    /** O relatório na tela, com ENVIAR (chega com um toque, sem tirar foto). */
    private void showDoorReportText(final String text) {
        android.widget.TextView tv = new android.widget.TextView(this);
        tv.setText(text);
        tv.setTextIsSelectable(true);
        tv.setTextSize(Ui.t(13));
        tv.setTypeface(android.graphics.Typeface.MONOSPACE);
        int pad = Ui.dp(this, 16);
        tv.setPadding(pad, pad, pad, pad);
        android.widget.ScrollView sv = new android.widget.ScrollView(this);
        sv.addView(tv);
        new android.app.AlertDialog.Builder(this, android.app.AlertDialog.THEME_DEVICE_DEFAULT_DARK)
                .setTitle("Resultado do teste da porta (" + versionName() + ")")
                .setView(sv)
                .setPositiveButton("ENVIAR", new android.content.DialogInterface.OnClickListener() {
                    @Override public void onClick(android.content.DialogInterface d, int w) { sendDoorReport(text); }
                })
                .setNegativeButton("Fechar", null)
                .setNeutralButton("GRAVAR DE NOVO", new android.content.DialogInterface.OnClickListener() {
                    @Override public void onClick(android.content.DialogInterface d, int w) { startDoorProbe(); }
                })
                .show();
    }

    private void sendDoorReport(final String text) {
        Toast.makeText(this, "Enviando o relatório…", Toast.LENGTH_SHORT).show();
        ReportSender.send(this, text, versionName(), new ReportSender.Done() {
            @Override public void done(String code, String error) {
                if (isFinishing()) return;
                android.app.AlertDialog.Builder b = new android.app.AlertDialog.Builder(MainActivity.this,
                        android.app.AlertDialog.THEME_DEVICE_DEFAULT_DARK);
                if (error == null) {
                    b.setTitle("Relatório enviado")
                            .setMessage("Chegou. Código: " + code)
                            .setPositiveButton("OK", null);
                } else {
                    b.setTitle("Não deu para enviar")
                            .setMessage("Veja se a central está com internet e toque em TENTAR DE NOVO. "
                                    + "O relatório fica guardado na central.\n\n(" + error + ")")
                            .setPositiveButton("TENTAR DE NOVO", new android.content.DialogInterface.OnClickListener() {
                                @Override public void onClick(android.content.DialogInterface d, int w) { sendDoorReport(text); }
                            })
                            .setNegativeButton("Fechar", null);
                }
                b.show();
            }
        });
    }

    /** Acessórios do carro no render 3D: cada item liga ou desliga uma camada. */
    private void customizeCar() {
        final boolean[] on = new boolean[Prefs.CAR_MODS.length];
        for (int i = 0; i < on.length; i++) on[i] = prefs.carMod(i);
        String plate = prefs.plateText();
        new android.app.AlertDialog.Builder(this, android.app.AlertDialog.THEME_DEVICE_DEFAULT_DARK)
                .setTitle("Personalizar o carro")
                .setMultiChoiceItems(Prefs.CAR_MOD_NAMES, on, new android.content.DialogInterface.OnMultiChoiceClickListener() {
                    @Override public void onClick(android.content.DialogInterface d, int which, boolean checked) {
                        on[which] = checked;
                    }
                })
                .setPositiveButton("Aplicar", new android.content.DialogInterface.OnClickListener() {
                    @Override public void onClick(android.content.DialogInterface d, int w) {
                        for (int i = 0; i < on.length; i++) prefs.setCarMod(i, on[i]);
                        showCarRender();
                    }
                })
                .setNeutralButton("Placa: " + (plate.length() == 0 ? Car.UPPER : plate),
                        new android.content.DialogInterface.OnClickListener() {
                    @Override public void onClick(android.content.DialogInterface d, int w) {
                        for (int i = 0; i < on.length; i++) prefs.setCarMod(i, on[i]);
                        editPlate();
                    }
                })
                .setNegativeButton("Fechar", null)
                .show();
    }

    /** Texto da placa do carro no render (vazio volta para C4 LOUNGE). */
    private void editPlate() {
        final android.widget.EditText in = new android.widget.EditText(this);
        in.setSingleLine(true);
        in.setText(prefs.plateText());
        in.setHint(Car.UPPER);
        in.setInputType(android.text.InputType.TYPE_CLASS_TEXT
                | android.text.InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS);
        in.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.AllCaps(),
                new android.text.InputFilter.LengthFilter(9)});
        int pad = Ui.dp(this, 20);
        android.widget.FrameLayout box = new android.widget.FrameLayout(this);
        box.setPadding(pad, Ui.dp(this, 8), pad, 0);
        box.addView(in);
        new android.app.AlertDialog.Builder(this, android.app.AlertDialog.THEME_DEVICE_DEFAULT_DARK)
                .setTitle("Texto da placa (até 9 letras e números)")
                .setView(box)
                .setPositiveButton("Salvar", new android.content.DialogInterface.OnClickListener() {
                    @Override public void onClick(android.content.DialogInterface d, int w) {
                        prefs.setPlateText(in.getText().toString());
                        showCarRender();
                    }
                })
                .setNeutralButton("Voltar a " + Car.UPPER, new android.content.DialogInterface.OnClickListener() {
                    @Override public void onClick(android.content.DialogInterface d, int w) {
                        prefs.setPlateText("");
                        showCarRender();
                    }
                })
                .setNegativeButton("Cancelar", null)
                .show();
    }

    /** Depois de mudar o carro: garante o render 3D na Garagem e refaz a tela. */
    private void showCarRender() {
        if (prefs.theme() == Prefs.THEME_GARAGE && prefs.carPhoto() != Prefs.CAR_RENDER) {
            prefs.setCarPhoto(Prefs.CAR_RENDER);
        }
        rebuild();
        customizeCar();
    }

    private static String sizeName(int v) {
        for (int i = 0; i < Prefs.TEXT_SIZES.length; i++) if (Prefs.TEXT_SIZES[i] == v) return Prefs.TEXT_SIZE_NAMES[i];
        return v + "%";
    }

    /** Letras maiores nas telas do app (as pequenas crescem mais; números grandes quase não mudam). */
    private void chooseTextSize() {
        int cur = 0;
        String[] names = new String[Prefs.TEXT_SIZES.length];
        for (int i = 0; i < names.length; i++) {
            names[i] = Prefs.TEXT_SIZE_NAMES[i] + (i == 0 ? "" : "  (+" + (Prefs.TEXT_SIZES[i] - 100) + "%)");
            if (Prefs.TEXT_SIZES[i] == prefs.textSize()) cur = i;
        }
        new android.app.AlertDialog.Builder(this, android.app.AlertDialog.THEME_DEVICE_DEFAULT_DARK)
                .setTitle("Tamanho das letras")
                .setSingleChoiceItems(names, cur, new android.content.DialogInterface.OnClickListener() {
                    @Override public void onClick(android.content.DialogInterface d, int which) {
                        prefs.setTextSize(Prefs.TEXT_SIZES[which]);
                        Ui.textBoost = Prefs.TEXT_SIZES[which] / 100f;
                        d.dismiss();
                        rebuild();
                        chooseTextSize();
                    }
                })
                .setPositiveButton("Pronto", null)
                .show();
    }

    /** Ícones maiores nos atalhos das telas iniciais e na tela de apps. */
    private void chooseIconSize() {
        int cur = 0;
        String[] names = new String[Prefs.ICON_SIZES.length];
        for (int i = 0; i < names.length; i++) {
            names[i] = sizeName(Prefs.ICON_SIZES[i]) + (i == 0 ? "" : "  (+" + (Prefs.ICON_SIZES[i] - 100) + "%)");
            if (Prefs.ICON_SIZES[i] == prefs.iconSize()) cur = i;
        }
        new android.app.AlertDialog.Builder(this, android.app.AlertDialog.THEME_DEVICE_DEFAULT_DARK)
                .setTitle("Tamanho dos ícones")
                .setSingleChoiceItems(names, cur, new android.content.DialogInterface.OnClickListener() {
                    @Override public void onClick(android.content.DialogInterface d, int which) {
                        prefs.setIconSize(Prefs.ICON_SIZES[which]);
                        Ui.iconBoost = Prefs.ICON_SIZES[which] / 100f;
                        d.dismiss();
                        rebuild();
                        chooseIconSize();
                    }
                })
                .setPositiveButton("Pronto", null)
                .show();
    }

    /** Troca o nível do brilho à noite e mostra por 4 s como fica. */
    private void nextNightLevel() {
        int[] lv = NightLight.LEVELS;
        int cur = prefs.nightLevel(), next = 0;
        for (int i = 0; i < lv.length; i++) if (lv[i] == cur) next = lv[(i + 1) % lv.length];
        prefs.setNightLevel(next);
        if (next > 0 && !NightLight.canWrite(this)) {
            Toast.makeText(this, "Permita \"Modificar configurações do sistema\" para o " + Car.NAME + " e volte aqui",
                    Toast.LENGTH_LONG).show();
            try {
                startActivity(new Intent("android.settings.action.MANAGE_WRITE_SETTINGS",
                        android.net.Uri.parse("package:" + getPackageName())));
            } catch (ActivityNotFoundException ignored) {}
            return;
        }
        NightLight.levelChanged(this);
        if (next > 0) {
            // Prévia só nesta tela (a central volta ao brilho normal em 4 s).
            final android.view.WindowManager.LayoutParams lp = getWindow().getAttributes();
            lp.screenBrightness = next / 100f;
            getWindow().setAttributes(lp);
            handler.postDelayed(new Runnable() {
                @Override public void run() {
                    lp.screenBrightness = -1f;
                    getWindow().setAttributes(lp);
                }
            }, 4000);
            Toast.makeText(this, "Brilho à noite " + next + "%" + (NightLight.isNightNow(this) ? " (já está valendo)"
                    : ": muda sozinho quando o sol se puser"), Toast.LENGTH_LONG).show();
        } else {
            Toast.makeText(this, "Brilho à noite desligado", Toast.LENGTH_SHORT).show();
        }
        showVisualDialog();
    }

    // ---------------------------------------------------------------- visual Garagem

    private static final int GLASS_TEXT_DIM = 0xB8F4F7FA, GLASS_TEXT_FAINT = 0x80F4F7FA;

    /** Painel de vidro escuro (sem desfoque, que o Android antigo não tem). */
    private android.graphics.drawable.Drawable glass(boolean clickable) {
        int r = px(16);
        android.graphics.drawable.StateListDrawable s = new android.graphics.drawable.StateListDrawable();
        if (clickable) s.addState(new int[]{android.R.attr.state_pressed}, Ui.rect(0xC21C2630, accent, px(2), r));
        s.addState(new int[]{}, Ui.rect(0xA60A0E13, 0x22FFFFFF, Math.max(1, px(1)), r));
        return s;
    }

    private FrameLayout.LayoutParams at(int w, int h, int gravity, float l, float t, float r, float b) {
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(w, h, gravity);
        lp.setMargins(px(l), px(t), px(r), px(b));
        return lp;
    }

    private View buildGarage() {
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(0xFF06090C);
        GarageBackdrop backdrop = new GarageBackdrop(this, accent, prefs.carPhoto(), prefs);
        root.addView(backdrop, new FrameLayout.LayoutParams(-1, -1));

        // Relógio
        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.VERTICAL);
        top.addView(brandRow());
        // Com o carro em render, a coluna de cartões vem logo abaixo: relógio um pouco menor.
        clock = Ui.text(this, "00:00", sp(backdrop.isRender() ? 78 : 92), Ui.light(), Ui.TEXT);
        Ui.tracking(clock, -0.02f);
        clock.setShadowLayer(px(12), 0, px(3), 0x99000000);
        clock.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { openClockApp(); }
        });
        LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(-2, -2);
        cl.setMargins(0, px(10), 0, 0);
        top.addView(clock, cl);
        date = Ui.text(this, "", sp(19), Ui.medium(), GLASS_TEXT_DIM);
        LinearLayout.LayoutParams dl = new LinearLayout.LayoutParams(-2, -2);
        dl.setMargins(px(3), px(2), 0, 0);
        top.addView(date, dl);
        if (!backdrop.isRender()) root.addView(top, at(-2, -2, Gravity.TOP | Gravity.LEFT, 40, 28, 0, 0));

        root.addView(buildPlayer(), at(px(396), -2, Gravity.TOP | Gravity.RIGHT, 0, 28, 36, 0));
        if (backdrop.isRender()) {
            // Carro em render à direita: velocidade e consumo numa coluna à esquerda,
            // embaixo do relógio, para nada ficar na frente do carro.
            LinearLayout col = new LinearLayout(this);
            col.setOrientation(LinearLayout.VERTICAL);
            View spd = buildGarageSpeed();
            col.addView(spd, new LinearLayout.LayoutParams(-1, -2));
            View co = buildGarageConsumption();
            // O cartão de consumo ocupa só o espaço que sobra até a barra de apps (o gráfico
            // estica ou encolhe): não passa mais por baixo da barra.
            LinearLayout.LayoutParams cl2 = new LinearLayout.LayoutParams(-1, 0, 1f);
            cl2.setMargins(0, px(12), 0, 0);
            col.addView(co, cl2);
            speed.setTextSize(android.util.TypedValue.COMPLEX_UNIT_DIP, sp(54));
            obdValue.setTextSize(android.util.TypedValue.COMPLEX_UNIT_DIP, sp(54));
            obdSub.setMaxLines(2);
            android.view.ViewGroup cc = (android.view.ViewGroup) co;
            cc.removeView(garageSpark);
            cc.addView(garageSpark, new LinearLayout.LayoutParams(-1, 0, 1f));
            ((LinearLayout.LayoutParams) garageSpark.getLayoutParams()).setMargins(0, px(8), 0, 0);
            // A coluna fica no mesmo bloco do relógio, logo abaixo da data: nunca passa por cima
            // dela, mesmo com a fonte do sistema maior (antes era uma posição fixa).
            top.setPadding(px(4), 0, 0, 0);
            LinearLayout stack = new LinearLayout(this);
            stack.setOrientation(LinearLayout.VERTICAL);
            stack.addView(top, new LinearLayout.LayoutParams(-2, -2));
            LinearLayout.LayoutParams colp = new LinearLayout.LayoutParams(px(290), 0, 1f);
            colp.setMargins(0, px(14), 0, 0);
            stack.addView(col, colp);
            // Vai do topo até logo acima da barra de apps (a altura dela + 22 de margem + 14 de folga).
            root.addView(stack, at(-2, -1, Gravity.TOP | Gravity.LEFT, 36, 28, 0, garageDockBottom() + garageDockH() + 14));
        } else {
            root.addView(buildGarageSpeed(), at(px(218), -2, Gravity.TOP | Gravity.LEFT, 36, 318, 0, 0));
            root.addView(buildGarageConsumption(), at(px(250), -2, Gravity.TOP | Gravity.RIGHT, 0, 300, 36, 0));
        }
        root.addView(buildGarageDock(), at(-1, px(garageDockH()), Gravity.BOTTOM, 36, 0, 36, garageDockBottom()));
        // Porta aberta: o carro visto de cima, acima do carro (onde fica o céu da foto).
        doorIcon = new DoorIcon(this);
        root.addView(doorIcon, at(px(150), px(178), Gravity.TOP | Gravity.LEFT, backdrop.isRender() ? 428 : 330, 14, 0, 0));
        return root;
    }

    /** Altura da barra de atalhos da Garagem: cresce junto com o ajuste "Tamanho dos ícones". */
    private static float garageDockH() { return 96 + Ui.ic(54) - 54; }

    /**
     * Margem de baixo da barra da Garagem deitada: com ícones maiores ela gasta a margem antes de
     * subir, para não passar por cima das rodas do carro (o chão do render fica logo acima dela).
     */
    private static float garageDockBottom() { return Math.max(6f, 22 - (Ui.ic(54) - 54)); }

    /**
     * Garagem na tela em pé: relógio e música em cima, o carro no meio, velocidade e consumo
     * lado a lado e os atalhos em duas fileiras embaixo.
     */
    private View buildGaragePortrait() {
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(0xFF06090C);
        final GarageBackdrop backdrop = new GarageBackdrop(this, accent, prefs.carPhoto(), prefs);
        root.addView(backdrop, new FrameLayout.LayoutParams(-1, -1));

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(px(28), px(26), px(28), px(22));
        root.addView(col, new FrameLayout.LayoutParams(-1, -1));

        // Em cima: marca, relógio e data à esquerda; música à direita.
        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.VERTICAL);
        top.addView(brandRow());
        clock = Ui.text(this, "00:00", sp(86), Ui.light(), Ui.TEXT);
        Ui.tracking(clock, -0.02f);
        clock.setShadowLayer(px(12), 0, px(3), 0x99000000);
        clock.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { openClockApp(); }
        });
        // Porta aberta: o carro visto de cima, ao lado do relógio (o carro grande fica livre).
        LinearLayout clockRow = new LinearLayout(this);
        clockRow.setOrientation(LinearLayout.HORIZONTAL);
        clockRow.setGravity(Gravity.CENTER_VERTICAL);
        clockRow.addView(clock, new LinearLayout.LayoutParams(-2, -2));
        doorIcon = new DoorIcon(this);
        LinearLayout.LayoutParams il = new LinearLayout.LayoutParams(px(84), px(104));
        il.setMargins(px(18), 0, 0, 0);
        clockRow.addView(doorIcon, il);
        LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(-2, -2);
        cl.setMargins(0, px(8), 0, 0);
        top.addView(clockRow, cl);
        date = Ui.text(this, "", sp(18), Ui.medium(), GLASS_TEXT_DIM);
        LinearLayout.LayoutParams dl = new LinearLayout.LayoutParams(-2, -2);
        dl.setMargins(px(3), px(2), 0, 0);
        top.addView(date, dl);
        head.addView(top, new LinearLayout.LayoutParams(0, -2, 1f));
        LinearLayout.LayoutParams pl = new LinearLayout.LayoutParams(px(380), -2);
        pl.setMargins(px(16), 0, 0, 0);
        head.addView(buildPlayer(), pl);
        col.addView(head, new LinearLayout.LayoutParams(-1, -2));

        // O carro: a faixa livre no meio diz ao fundo onde desenhar.
        final View band = new View(this);
        col.addView(band, new LinearLayout.LayoutParams(-1, 0, 1f));
        band.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {
            @Override public void onLayoutChange(View v, int l, int t, int r, int b, int ol, int ot, int or, int ob) {
                int[] at = new int[2], base = new int[2];
                v.getLocationInWindow(at);
                backdrop.getLocationInWindow(base);
                backdrop.setBand(at[1] - base[1], at[1] - base[1] + v.getHeight());
            }
        });

        LinearLayout cards = new LinearLayout(this);
        cards.setOrientation(LinearLayout.HORIZONTAL);
        cards.addView(buildGarageSpeed(), new LinearLayout.LayoutParams(0, -1, 1f));
        LinearLayout.LayoutParams ccl = new LinearLayout.LayoutParams(0, -1, 1f);
        ccl.setMargins(px(16), 0, 0, 0);
        View co = buildGarageConsumption();
        cards.addView(co, ccl);
        obdSub.setMaxLines(2);
        // O gráfico estica no espaço que sobra no cartão (o texto de baixo nunca some).
        android.view.ViewGroup cc = (android.view.ViewGroup) co;
        cc.removeView(garageSpark);
        cc.addView(garageSpark, 2, new LinearLayout.LayoutParams(-1, 0, 1f));
        ((LinearLayout.LayoutParams) garageSpark.getLayoutParams()).setMargins(0, px(8), 0, 0);
        col.addView(cards, new LinearLayout.LayoutParams(-1, px(206)));

        LinearLayout.LayoutParams dkl = new LinearLayout.LayoutParams(-1, px(196 + 2 * (Ui.ic(54) - 54)));
        dkl.setMargins(0, px(16), 0, 0);
        col.addView(buildGarageDockGrid(), dkl);
        return root;
    }

    /** Os atalhos da Garagem em duas fileiras de 5 (tela em pé). */
    private View buildGarageDockGrid() {
        LinearLayout dock = new LinearLayout(this);
        dock.setOrientation(LinearLayout.VERTICAL);
        dock.setBackgroundDrawable(glass(false));
        dock.setPadding(px(10), px(6), px(10), px(6));
        LinearLayout row = null;
        int n = Slots.ALL.length + 2;
        for (int i = 0; i < n; i++) {
            if (i % 5 == 0) {
                row = new LinearLayout(this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                dock.addView(row, new LinearLayout.LayoutParams(-1, 0, 1f));
            }
            View item;
            if (i < Slots.ALL.length) {
                item = dockApp(i);
            } else if (i == Slots.ALL.length) {
                item = dockAction(Glyph.APPS, "Apps");
                item.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        startActivity(new Intent(MainActivity.this, AppsActivity.class));
                    }
                });
            } else {
                item = dockAction(Glyph.PALETTE, "Visual");
                item.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) { showVisualDialog(); }
                });
            }
            row.addView(item, new LinearLayout.LayoutParams(0, -1, 1f));
        }
        return dock;
    }

    private View brandRow() {
        LinearLayout brand = new LinearLayout(this);
        brand.setOrientation(LinearLayout.HORIZONTAL);
        brand.setGravity(Gravity.CENTER_VERTICAL);
        TextView model = Ui.text(this, Car.UPPER, sp(16), Ui.bold(), Ui.TEXT);
        Ui.tracking(model, 0.22f);
        model.setPadding(0, 0, px(8), 0); // folga para a última letra com o espaçamento
        brand.addView(model);
        return brand;
    }

    private TextView glassLabel(String text) {
        TextView t = Ui.text(this, text, sp(12), Ui.bold(), GLASS_TEXT_DIM);
        Ui.tracking(t, 0.16f);
        return t;
    }

    /** Cartão da música: app de música do atalho e os botões anterior / tocar / próxima. */
    private View buildPlayer() {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setBackgroundDrawable(glass(false));
        card.setPadding(px(14), px(12), px(12), px(12));

        final int music = slotIndex("music");
        FrameLayout iconBox = new FrameLayout(this);
        iconBox.setClickable(true);
        iconBox.setContentDescription("Abrir o app de música");
        iconBox.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { if (music >= 0) openTile(music); }
        });
        iconBox.setOnLongClickListener(new View.OnLongClickListener() {
            @Override public boolean onLongClick(View v) {
                if (music >= 0) pickApp(Slots.ALL[music]);
                return true;
            }
        });
        musicIcon = new android.widget.ImageView(this);
        musicIcon.setScaleType(android.widget.ImageView.ScaleType.FIT_CENTER);
        iconBox.addView(musicIcon, new FrameLayout.LayoutParams(-1, -1));
        FrameLayout gb = new FrameLayout(this);
        gb.setBackgroundDrawable(Ui.rect(0x24FFFFFF, 0, 0, px(14)));
        gb.addView(new Glyph(this, Glyph.MUSIC, accent), new FrameLayout.LayoutParams(px(30), px(30), Gravity.CENTER));
        iconBox.addView(gb, new FrameLayout.LayoutParams(-1, -1));
        musicGlyphBox = gb;
        card.addView(iconBox, new LinearLayout.LayoutParams(px(52), px(52)));

        LinearLayout mid = new LinearLayout(this);
        mid.setOrientation(LinearLayout.VERTICAL);
        mid.addView(glassLabel("MÚSICA"));
        musicName = Ui.text(this, "", sp(18), Ui.medium(), Ui.TEXT);
        musicName.setSingleLine(true);
        musicName.setEllipsize(android.text.TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams nl = new LinearLayout.LayoutParams(-1, -2);
        nl.setMargins(0, px(3), 0, 0);
        mid.addView(musicName, nl);
        LinearLayout.LayoutParams ml = new LinearLayout.LayoutParams(0, -2, 1f);
        ml.setMargins(px(14), 0, px(8), 0);
        card.addView(mid, ml);

        card.addView(roundMediaButton(Glyph.PREV, KeyEvent.KEYCODE_MEDIA_PREVIOUS, "Faixa anterior", false));
        card.addView(roundMediaButton(Glyph.PLAY, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, "Tocar ou pausar", true));
        card.addView(roundMediaButton(Glyph.NEXT, KeyEvent.KEYCODE_MEDIA_NEXT, "Próxima faixa", false));
        return card;
    }

    private View roundMediaButton(int glyph, final int keyCode, String description, boolean filled) {
        FrameLayout b = new FrameLayout(this);
        int r = px(12);
        android.graphics.drawable.StateListDrawable s = new android.graphics.drawable.StateListDrawable();
        s.addState(new int[]{android.R.attr.state_pressed}, Ui.rect(Ui.alpha(accent, 0.45f), 0, 0, r));
        s.addState(new int[]{}, Ui.rect(filled ? 0x24FFFFFF : 0x00000000, 0, 0, r));
        b.setBackgroundDrawable(s);
        b.setClickable(true);
        b.setContentDescription(description);
        b.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { sendMediaKey(keyCode); }
        });
        b.addView(new Glyph(this, glyph, Ui.TEXT), new FrameLayout.LayoutParams(px(22), px(22), Gravity.CENTER));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(px(48), px(48));
        lp.setMargins(px(3), 0, 0, 0);
        b.setLayoutParams(lp);
        return b;
    }

    private View bigNumber(TextView value, TextView unit) {
        LinearLayout num = new LinearLayout(this);
        num.setOrientation(LinearLayout.HORIZONTAL);
        num.setGravity(Gravity.BOTTOM);
        num.addView(value);
        LinearLayout.LayoutParams ul = new LinearLayout.LayoutParams(-2, -2);
        ul.setMargins(px(9), 0, 0, px(9));
        num.addView(unit, ul);
        return num;
    }

    private View buildGarageSpeed() {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackgroundDrawable(glass(true));
        card.setPadding(px(22), px(16), px(20), px(16));
        card.setClickable(true);
        card.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (Obd.connected || hasLocationPermission()) openObd();
                else onSpeedPermissionTap();
            }
        });
        card.setOnLongClickListener(sportLongPress);
        speedLabel = glassLabel("VELOCIDADE");
        card.addView(speedLabel);
        speed = Ui.text(this, "--", sp(64), Ui.bold(), Ui.TEXT);
        speedUnit = Ui.text(this, "km/h", sp(18), Ui.medium(), accent);
        LinearLayout.LayoutParams nl = new LinearLayout.LayoutParams(-2, -2);
        nl.setMargins(0, px(2), 0, 0);
        card.addView(bigNumber(speed, speedUnit), nl);
        gpsStatus = Ui.text(this, "", sp(14), Ui.medium(), GLASS_TEXT_FAINT);
        gpsStatus.setSingleLine(true);
        gpsStatus.setEllipsize(android.text.TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams gl = new LinearLayout.LayoutParams(-1, -2);
        gl.setMargins(0, px(6), 0, 0);
        card.addView(gpsStatus, gl);
        return card;
    }

    private View buildGarageConsumption() {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackgroundDrawable(glass(true));
        card.setPadding(px(22), px(16), px(20), px(16));
        card.setClickable(true);
        card.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { openConsumption(); }
        });
        obdLabel = glassLabel("CONSUMO MÉDIO");
        card.addView(obdLabel);
        obdValue = Ui.text(this, "--", sp(64), Ui.bold(), Ui.TEXT);
        obdUnit = Ui.text(this, "km/L", sp(18), Ui.medium(), accent);
        LinearLayout.LayoutParams nl = new LinearLayout.LayoutParams(-2, -2);
        nl.setMargins(0, px(2), 0, 0);
        card.addView(bigNumber(obdValue, obdUnit), nl);
        garageSpark = new Sparkline(this, accent).compact();
        LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(-1, px(34));
        sl.setMargins(0, px(10), 0, 0);
        card.addView(garageSpark, sl);
        obdSub = Ui.text(this, "", sp(14), Ui.medium(), GLASS_TEXT_FAINT);
        // Até 4 linhas: o motivo de não conectar costuma ser uma frase inteira.
        obdSub.setMaxLines(4);
        obdSub.setEllipsize(android.text.TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams ol = new LinearLayout.LayoutParams(-1, -2);
        ol.setMargins(0, px(6), 0, 0);
        card.addView(obdSub, ol);
        return card;
    }

    /** Barra de baixo: os 8 atalhos com o ícone do app, mais Apps e Visual. */
    private View buildGarageDock() {
        LinearLayout dock = new LinearLayout(this);
        dock.setOrientation(LinearLayout.HORIZONTAL);
        dock.setGravity(Gravity.CENTER_VERTICAL);
        dock.setBackgroundDrawable(glass(false));
        dock.setPadding(px(10), 0, px(10), 0);

        for (int i = 0; i < Slots.ALL.length; i++) {
            dock.addView(dockApp(i), new LinearLayout.LayoutParams(0, -1, 1f));
        }
        View sep = new View(this);
        sep.setBackgroundColor(0x24FFFFFF);
        LinearLayout.LayoutParams spl = new LinearLayout.LayoutParams(Math.max(1, px(1)), px(60));
        spl.setMargins(px(6), 0, px(6), 0);
        dock.addView(sep, spl);

        View apps = dockAction(Glyph.APPS, "Apps");
        apps.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                startActivity(new Intent(MainActivity.this, AppsActivity.class));
            }
        });
        dock.addView(apps, new LinearLayout.LayoutParams(0, -1, 1f));
        View visual = dockAction(Glyph.PALETTE, "Visual");
        visual.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { showVisualDialog(); }
        });
        dock.addView(visual, new LinearLayout.LayoutParams(0, -1, 1f));
        return dock;
    }

    private android.graphics.drawable.Drawable dockPressed() {
        android.graphics.drawable.StateListDrawable s = new android.graphics.drawable.StateListDrawable();
        s.addState(new int[]{android.R.attr.state_pressed}, Ui.rect(0x1FFFFFFF, 0, 0, px(14)));
        s.addState(new int[]{}, Ui.rect(0x00000000, 0, 0, px(14)));
        return s;
    }

    private View dockApp(final int i) {
        final Slots.Slot slot = Slots.ALL[i];
        LinearLayout item = new LinearLayout(this);
        item.setOrientation(LinearLayout.VERTICAL);
        item.setGravity(Gravity.CENTER);
        item.setBackgroundDrawable(dockPressed());
        item.setClickable(true);
        item.setLongClickable(true);
        item.setContentDescription(slot.title);

        FrameLayout box = new FrameLayout(this);
        android.widget.ImageView icon = new android.widget.ImageView(this);
        icon.setScaleType(android.widget.ImageView.ScaleType.FIT_CENTER);
        box.addView(icon, new FrameLayout.LayoutParams(-1, -1));
        FrameLayout gb = new FrameLayout(this);
        gb.setBackgroundDrawable(Ui.rect(0x24FFFFFF, 0, 0, px(Ui.ic(15))));
        Glyph glyph = new Glyph(this, slot.glyph, accent);
        gb.addView(glyph, new FrameLayout.LayoutParams(px(Ui.ic(32)), px(Ui.ic(32)), Gravity.CENTER));
        box.addView(gb, new FrameLayout.LayoutParams(-1, -1));
        tileIcons[i] = icon;
        tileGlyphs[i] = glyph;
        item.addView(box, new LinearLayout.LayoutParams(px(Ui.ic(54)), px(Ui.ic(54))));

        TextView label = Ui.text(this, slot.title, sp(13), Ui.medium(), GLASS_TEXT_DIM);
        label.setSingleLine(true);
        label.setEllipsize(android.text.TextUtils.TruncateAt.END);
        label.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams ll = new LinearLayout.LayoutParams(-1, -2);
        ll.setMargins(px(2), px(7), px(2), 0);
        item.addView(label, ll);
        tileTitles[i] = label;

        item.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { openTile(i); }
        });
        item.setOnLongClickListener(new View.OnLongClickListener() {
            @Override public boolean onLongClick(View v) { pickApp(slot); return true; }
        });
        return item;
    }

    private View dockAction(int glyph, String text) {
        LinearLayout item = new LinearLayout(this);
        item.setOrientation(LinearLayout.VERTICAL);
        item.setGravity(Gravity.CENTER);
        item.setBackgroundDrawable(dockPressed());
        item.setClickable(true);
        item.setContentDescription(text);
        FrameLayout gb = new FrameLayout(this);
        gb.setBackgroundDrawable(Ui.rect(0x1FFFFFFF, 0, 0, px(Ui.ic(15))));
        gb.addView(new Glyph(this, glyph, accent), new FrameLayout.LayoutParams(px(Ui.ic(26)), px(Ui.ic(26)), Gravity.CENTER));
        item.addView(gb, new LinearLayout.LayoutParams(px(Ui.ic(54)), px(Ui.ic(54))));
        TextView label = Ui.text(this, text, sp(13), Ui.medium(), GLASS_TEXT_DIM);
        LinearLayout.LayoutParams ll = new LinearLayout.LayoutParams(-2, -2);
        ll.setMargins(0, px(7), 0, 0);
        item.addView(label, ll);
        return item;
    }

    private static int slotIndex(String key) {
        for (int i = 0; i < Slots.ALL.length; i++) if (Slots.ALL[i].key.equals(key)) return i;
        return -1;
    }

    private View dockButton(int glyph, String label, boolean accentGlyph) {
        LinearLayout b = new LinearLayout(this);
        b.setOrientation(LinearLayout.HORIZONTAL);
        b.setGravity(Gravity.CENTER);
        b.setBackgroundDrawable(Ui.panel(this, accent, false));
        b.setClickable(true);
        b.addView(new Glyph(this, glyph, accent), new LinearLayout.LayoutParams(px(28), px(28)));
        TextView t = Ui.text(this, label, sp(17), Ui.bold(), accentGlyph ? Ui.TEXT : Ui.TEXT_DIM);
        Ui.tracking(t, 0.14f);
        LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(-2, -2);
        tl.setMargins(px(14), 0, 0, 0);
        b.addView(t, tl);
        return b;
    }

    private View buildTile(final int i) {
        final Slots.Slot slot = Slots.ALL[i];
        LinearLayout tile = new LinearLayout(this);
        tile.setOrientation(LinearLayout.VERTICAL);
        tile.setGravity(Gravity.CENTER_HORIZONTAL);
        tile.setBackgroundDrawable(Ui.panel(this, accent, false));
        boolean tight = portrait && Ui.iconBoost > 1f;
        tile.setPadding(px(16), px(tight ? 10 : 18), px(16), px(tight ? 8 : 16));
        tile.setClickable(true);
        tile.setLongClickable(true);
        tile.setContentDescription(slot.title);

        tile.addView(new View(this), new LinearLayout.LayoutParams(1, 0, 1f));
        FrameLayout iconBox = new FrameLayout(this);
        android.widget.ImageView icon = new android.widget.ImageView(this);
        icon.setScaleType(android.widget.ImageView.ScaleType.FIT_CENTER);
        iconBox.addView(icon, new FrameLayout.LayoutParams(-1, -1));
        Glyph glyph = new Glyph(this, slot.glyph, accent);
        iconBox.addView(glyph, new FrameLayout.LayoutParams(px(Ui.ic(58)), px(Ui.ic(58)), Gravity.CENTER));
        tileIcons[i] = icon;
        tileGlyphs[i] = glyph;
        // Em pé com letras maiores o atalho é mais baixo: ícone um pouco menor para o título caber.
        int iconSize = px(Ui.ic(portrait && Ui.textBoost > 1f ? 64 : 76));
        tile.addView(iconBox, new LinearLayout.LayoutParams(iconSize, iconSize));
        tile.addView(new View(this), new LinearLayout.LayoutParams(1, 0, 1f));

        TextView title = Ui.text(this, slot.title.toUpperCase(PT_BR), sp(17), Ui.bold(), Ui.TEXT);
        Ui.tracking(title, 0.08f);
        title.setGravity(Gravity.CENTER);
        title.setSingleLine(true);
        title.setEllipsize(android.text.TextUtils.TruncateAt.END);
        tile.addView(title, new LinearLayout.LayoutParams(-1, -2));
        tileTitles[i] = title;

        TextView sub = Ui.text(this, "", sp(13), Ui.medium(), Ui.TEXT_FAINT);
        sub.setGravity(Gravity.CENTER);
        sub.setEllipsize(android.text.TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(-1, -2);
        sl.setMargins(0, px(5), 0, 0);
        tile.addView(sub, sl);
        tileSubtitles[i] = sub;
        // Em pé com letras maiores não cabe o nome do app embaixo do título: fica só o título.
        if (portrait && Ui.textBoost > 1f) sub.setVisibility(View.GONE);
        fitTileIcon(tile, iconBox, glyph, iconSize, px(Ui.ic(58)));

        tile.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { openTile(i); }
        });
        tile.setOnLongClickListener(new View.OnLongClickListener() {
            @Override public boolean onLongClick(View v) { pickApp(slot); return true; }
        });
        return tile;
    }

    /**
     * Ícone do quadro do Clássico: do tamanho pedido no menu Visual, mas nunca maior que o espaço
     * que sobra no quadro depois do título e do nome do app (em pé os quadros são baixos).
     */
    private void fitTileIcon(final LinearLayout tile, final View box, final View glyph, final int want,
                             final int glyphWant) {
        tile.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {
            @Override public void onLayoutChange(View v, int l, int t, int r, int b, int ol, int ot, int or, int ob) {
                int used = tile.getPaddingTop() + tile.getPaddingBottom() + px(6);
                for (int c = 0; c < tile.getChildCount(); c++) {
                    View ch = tile.getChildAt(c);
                    LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) ch.getLayoutParams();
                    if (ch == box || lp.weight > 0 || ch.getVisibility() == View.GONE) continue;
                    used += ch.getMeasuredHeight() + lp.topMargin + lp.bottomMargin;
                }
                int room = Math.min(b - t - used, r - l - tile.getPaddingLeft() - tile.getPaddingRight());
                int size = Math.max(Math.min(want, px(40)), Math.min(want, room));
                LinearLayout.LayoutParams bl = (LinearLayout.LayoutParams) box.getLayoutParams();
                if (bl.height == size) return;
                bl.width = size;
                bl.height = size;
                FrameLayout.LayoutParams gl = (FrameLayout.LayoutParams) glyph.getLayoutParams();
                gl.width = Math.min(glyphWant, size * 58 / 76);
                gl.height = gl.width;
                box.post(new Runnable() {
                    @Override public void run() { box.requestLayout(); }
                });
            }
        });
    }

    // ---------------------------------------------------------------- atalhos

    /** Cópia do ícone (o mesmo Drawable não pode estar em duas telas ao mesmo tempo). */
    private android.graphics.drawable.Drawable copy(android.graphics.drawable.Drawable d) {
        if (d == null) return null;
        android.graphics.drawable.Drawable.ConstantState cs = d.getConstantState();
        return cs != null ? cs.newDrawable(getResources()).mutate() : d;
    }

    private void refreshTiles() {
        List<ResolveInfo> apps = Slots.launchables(getPackageManager());
        String[] labels = Slots.labels(getPackageManager(), apps);
        for (int i = 0; i < Slots.ALL.length; i++) {
            targets[i] = Slots.resolve(this, Slots.ALL[i], prefs, apps, labels);
            if (panel != null) {
                boolean chosen = targets[i] != null && targets[i].chosen;
                String name = chosen ? String.valueOf(targets[i].label) : Slots.ALL[i].title;
                panel.setDockApp(i, targets[i] == null ? null : copy(targets[i].icon), name, targets[i] == null);
                continue;
            }
            if (garage) {
                if (tileTitles[i] == null) continue;
                boolean hasIcon = targets[i] != null && targets[i].icon != null;
                tileIcons[i].setImageDrawable(hasIcon ? targets[i].icon : null);
                tileIcons[i].setVisibility(hasIcon ? View.VISIBLE : View.GONE);
                ((View) tileGlyphs[i].getParent()).setVisibility(hasIcon ? View.GONE : View.VISIBLE);
                String name = targets[i] == null ? Slots.ALL[i].title : String.valueOf(targets[i].label);
                tileTitles[i].setText(name);
                tileTitles[i].setTextColor(targets[i] == null ? Ui.alpha(accent, 0.9f) : GLASS_TEXT_DIM);
                ((View) tileTitles[i].getParent()).setContentDescription(name);
                continue;
            }
            if (tileSubtitles[i] == null) continue;
            boolean hasIcon = targets[i] != null && targets[i].icon != null;
            tileIcons[i].setImageDrawable(hasIcon ? targets[i].icon : null);
            tileIcons[i].setVisibility(hasIcon ? View.VISIBLE : View.GONE);
            tileGlyphs[i].setVisibility(hasIcon ? View.GONE : View.VISIBLE);
            Slots.Slot slot = Slots.ALL[i];
            if (targets[i] == null) {
                setTileTitle(i, slot.title);
                tileSubtitles[i].setText("Toque para escolher");
                tileSubtitles[i].setTextColor(Ui.alpha(accent, 0.8f));
            } else if (targets[i].chosen) {
                // App escolhido pelo usuário: o nome do app vira o título do atalho.
                String name = String.valueOf(targets[i].label);
                setTileTitle(i, name);
                tileSubtitles[i].setText("");
                tileSubtitles[i].setTextColor(Ui.TEXT_FAINT);
            } else {
                setTileTitle(i, slot.title);
                tileSubtitles[i].setText(targets[i].label);
                tileSubtitles[i].setTextColor(Ui.TEXT_FAINT);
            }
        }
        updateMusicCard();
        tilesDirty = false;
    }

    private void updateMusicCard() {
        if (musicName == null) return;
        int m = slotIndex("music");
        Slots.Target t = m < 0 ? null : targets[m];
        boolean hasIcon = t != null && t.icon != null;
        musicIcon.setImageDrawable(hasIcon ? t.icon : null);
        musicIcon.setVisibility(hasIcon ? View.VISIBLE : View.GONE);
        musicGlyphBox.setVisibility(hasIcon ? View.GONE : View.VISIBLE);
        musicName.setText(t == null ? "Toque longo para escolher" : String.valueOf(t.label));
    }

    private void setTileTitle(int i, CharSequence text) {
        String t = String.valueOf(text);
        tileTitles[i].setText(t.toUpperCase(PT_BR));
        ((View) tileTitles[i].getParent()).setContentDescription(t);
    }

    private void openTile(int i) {
        Slots.Target t = targets[i];
        if (t == null) {
            pickApp(Slots.ALL[i]);
            return;
        }
        try {
            startActivity(t.intent);
        } catch (ActivityNotFoundException | SecurityException e) {
            Toast.makeText(this, "Não foi possível abrir " + t.label, Toast.LENGTH_SHORT).show();
            tilesDirty = true;
            refreshTiles();
        }
    }

    private void pickApp(Slots.Slot slot) {
        Intent i = new Intent(this, AppsActivity.class);
        i.putExtra(AppsActivity.EXTRA_SLOT, slot.key);
        startActivityForResult(i, REQ_PICK);
    }

    private void openClockApp() {
        try {
            startActivity(new Intent(AlarmClock.ACTION_SHOW_ALARMS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (ActivityNotFoundException e) {
            try {
                startActivity(new Intent(android.provider.Settings.ACTION_DATE_SETTINGS));
            } catch (ActivityNotFoundException ignored) {}
        }
    }

    private void sendMediaKey(int keyCode) {
        AudioManager am = (AudioManager) getSystemService(AUDIO_SERVICE);
        long now = SystemClock.uptimeMillis();
        am.dispatchMediaKeyEvent(new KeyEvent(now, now, KeyEvent.ACTION_DOWN, keyCode, 0));
        am.dispatchMediaKeyEvent(new KeyEvent(now, now, KeyEvent.ACTION_UP, keyCode, 0));
    }

    // ---------------------------------------------------------------- relógio

    private void updateClock() {
        if (clock == null) return;
        Date now = new Date();
        boolean is24 = android.text.format.DateFormat.is24HourFormat(this);
        clock.setText(new SimpleDateFormat(is24 ? "HH:mm" : "h:mm", PT_BR).format(now));
        String d = new SimpleDateFormat("EEEE, d 'de' MMMM", PT_BR).format(now);
        shownOutside = outsideTemp();
        d = d.substring(0, 1).toUpperCase(PT_BR) + d.substring(1);
        date.setText(shownOutside == null ? d : d + "  ·  " + shownOutside);
    }

    /** Temperatura de fora que está na linha da data (null = nenhuma). */
    private String shownOutside;

    /** Temperatura de fora pelo OBD2 ("27 °C"), como no painel do carro; null se o carro não informa. */
    private static String outsideTemp() {
        ObdEngine.Reading r = Obd.last;
        if (!Obd.connected || r == null || Double.isNaN(r.ambient)) return null;
        return Math.round(r.ambient) + " °C";
    }

    private final Runnable obdRefresher = new Runnable() {
        @Override public void run() { updateObdCard(); }
    };

    private final BroadcastReceiver timeReceiver = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            updateClock();
            NightLight.apply(MainActivity.this);
        }
    };

    private final BroadcastReceiver packageReceiver = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            tilesDirty = true;
            refreshTiles();
        }
    };

    // ---------------------------------------------------------------- visual Painel

    private final PanelHome.Host panelHost = new PanelHome.Host() {
        @Override public void openTile(int i) { MainActivity.this.openTile(i); }
        @Override public void pickApp(Slots.Slot s) { MainActivity.this.pickApp(s); }
        @Override public void openApps() { startActivity(new Intent(MainActivity.this, AppsActivity.class)); }
        @Override public void showVisual() { showVisualDialog(); }
        @Override public void openObd() { MainActivity.this.openObd(); }
        @Override public void openConsumption() { MainActivity.this.openConsumption(); }
        @Override public void openRefuel() {
            startActivity(new Intent(MainActivity.this, ObdActivity.class).putExtra(ObdActivity.EXTRA_OPEN, "level"));
        }
        @Override public void speedTap() {
            if (Obd.connected || hasLocationPermission()) MainActivity.this.openObd();
            else onSpeedPermissionTap();
        }
        @Override public void mediaKey(int keyCode) { sendMediaKey(keyCode); }
        @Override public void openClock() { openClockApp(); }
        @Override public View.OnLongClickListener sportLongPress() { return sportLongPress; }
        @Override public android.graphics.drawable.Drawable musicAppIcon() {
            String last = lastMusicApp();
            if (last != null) {
                try {
                    return getPackageManager().getApplicationIcon(last);
                } catch (PackageManager.NameNotFoundException ignored) {
                }
            }
            int m = slotIndex("music");
            return m < 0 || targets[m] == null ? null : copy(targets[m].icon);
        }
        @Override public String lastMusicApp() {
            String pkg = prefs.lastMusicPkg();
            return pkg != null && getPackageManager().getLaunchIntentForPackage(pkg) != null ? pkg : null;
        }
        @Override public String musicAppName() {
            String last = lastMusicApp();
            if (last != null) {
                try {
                    PackageManager pm = getPackageManager();
                    return String.valueOf(pm.getApplicationLabel(pm.getApplicationInfo(last, 0)));
                } catch (PackageManager.NameNotFoundException ignored) {
                }
            }
            int m = slotIndex("music");
            return m < 0 || targets[m] == null ? null : String.valueOf(targets[m].label);
        }
    };

    // ---------------------------------------------------------------- velocímetro GPS

    private boolean hasLocationPermission() {
        return Build.VERSION.SDK_INT < 23
                || checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED;
    }

    private void askLocationPermission() {
        if (Build.VERSION.SDK_INT >= 23) {
            prefs.setAskedLocation();
            requestPermissions(new String[]{Manifest.permission.ACCESS_FINE_LOCATION}, REQ_LOCATION);
        }
    }

    @Override
    public void onRequestPermissionsResult(int req, String[] perms, int[] results) {
        if (req == REQ_LOCATION) startSpeed();
    }

    private void startSpeed() {
        if (locationManager == null) {
            setGpsStatus("Central sem GPS");
            return;
        }
        if (!hasLocationPermission()) {
            setGpsStatus("Toque para ativar");
            if (!prefs.askedLocation() && !askingDefault) askLocationPermission();
            return;
        }
        if (!locationManager.isProviderEnabled(LocationManager.GPS_PROVIDER)) {
            setGpsStatus("GPS desligado");
            return;
        }
        if (!listening) {
            try {
                locationManager.requestLocationUpdates(LocationManager.GPS_PROVIDER, 500, 0, locationListener);
                listening = true;
            } catch (SecurityException | IllegalArgumentException e) {
                setGpsStatus("GPS indisponível");
                return;
            }
        }
        handler.removeCallbacks(staleCheck);
        handler.post(staleCheck);
    }

    private void stopSpeed() {
        handler.removeCallbacks(staleCheck);
        if (listening && locationManager != null) {
            try { locationManager.removeUpdates(locationListener); } catch (SecurityException ignored) {}
        }
        listening = false;
    }

    private int lastSpeedKmh = -1;

    /** A velocidade mudou (GPS ou OBD2): atualiza o lugar que mostra a velocidade. */
    private void updateSpeedText() {
        if (speed == null) return;
        refreshRange();
        if (prefs.homeData(0) == HomeData.SPEED) renderSlot(0);
        if (obdValue != null && prefs.homeData(1) == HomeData.SPEED) {
            renderSlot(1);
            applyAlert();
        }
    }

    /** Velocidade pelo OBD2 (com a autonomia embaixo) ou pelo GPS. */
    private void showSpeed(TextView v, TextView u, TextView sub) {
        ObdEngine.Reading r = Obd.last;
        boolean obd = Obd.connected && r != null && !Double.isNaN(r.speed);
        if (obd) {
            v.setText(String.valueOf((int) r.speed));
            v.setTextColor(Obd.speedWarn.over() ? 0xFFFF5A4F : baseColor(v));
            sub.setText(Double.isNaN(rangeKm) ? "OBD2" : "OBD2 · autonomia ≈ " + Ui.num(rangeKm, 0) + " km");
            u.setTextColor(accent);
        } else {
            v.setText(lastSpeedKmh < 0 ? "--" : String.valueOf(lastSpeedKmh));
            v.setTextColor(baseColor(v));
            sub.setText("GPS · " + gpsStatusText);
            u.setTextColor(listening && lastSpeedKmh >= 0 ? accent : Ui.TEXT_FAINT);
        }
    }

    private String gpsStatusText = "";
    private long rangeAt = -100000;
    private double rangeKm = Double.NaN;

    private void setGpsStatus(String s) {
        gpsStatusText = s;
        updateSpeedText();
        if (panel != null) panel.setGpsChip("Sinal OK".equals(s));
    }

    private final Runnable staleCheck = new Runnable() {
        @Override public void run() {
            if (SystemClock.elapsedRealtime() - lastFixAt > 4000) {
                lastSpeedKmh = -1;
                updateSpeedText();
                setGpsStatus("Procurando satélites");
            }
            handler.postDelayed(this, 1000);
        }
    };

    private final LocationListener locationListener = new LocationListener() {
        @Override public void onLocationChanged(Location l) {
            lastFixAt = SystemClock.elapsedRealtime();
            float ms = l.hasSpeed() ? l.getSpeed() : 0f;
            int kmh = Math.round(ms * 3.6f);
            lastSpeedKmh = kmh < 2 ? 0 : kmh; // ignora a oscilação parado
            if (locSavedAt == 0 || SystemClock.elapsedRealtime() - locSavedAt > 3600000) {
                locSavedAt = SystemClock.elapsedRealtime(); // para o horário do pôr do sol (brilho à noite)
                prefs.setLastLocation(l.getLatitude(), l.getLongitude());
            }
            updateSpeedText();
            setGpsStatus("Sinal OK");
            if (panel != null) panel.onLocation(l);
            NavClient.prefetchPlaces(l.getLatitude(), l.getLongitude()); // empresas em volta, para a busca
            RoadWatch.update(MainActivity.this, l.getLatitude(), l.getLongitude(),
                    l.hasBearing() && ms * 3.6f >= 5 ? l.getBearing() : Float.NaN, ms * 3.6f);
        }
        @Override public void onStatusChanged(String p, int s, Bundle b) {}
        @Override public void onProviderEnabled(String p) { startSpeed(); }
        @Override public void onProviderDisabled(String p) {
            lastSpeedKmh = -1;
            updateSpeedText();
            setGpsStatus("GPS desligado");
        }
    };
}
