package br.com.gaautoeletrica.c4launcher;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.StateListDrawable;
import android.location.Location;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.SystemClock;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;

/**
 * Visual "Painel": mapa de verdade à esquerda (busca, rota e navegação falada), o carro em
 * 3D com os dados do OBD2 e a música tocando à direita, e uma barra de apps embaixo.
 */
final class PanelHome {
    interface Host {
        void openTile(int i);
        void pickApp(Slots.Slot s);
        void openApps();
        void showVisual();
        void openObd();
        /** Abre o computador de bordo perguntando quanto tem no tanque (autonomia desconhecida). */
        void openRefuel();
        void openConsumption();
        void speedTap();
        void mediaKey(int keyCode);
        void openClock();
        View.OnLongClickListener sportLongPress();
        String musicAppName();

        /** Último app que tocou música, se ainda instalado (null = usar o botão Música). */
        String lastMusicApp();
        /** Ícone do app escolhido no atalho Música (null se não há). */
        Drawable musicAppIcon();
    }

    static final int BG = 0xFF0B0C0E, CARD = 0xFF16181C, CHIP = 0xFF24272C, CHIP_ON = 0xFF33373D,
            TEXT = 0xFFECEDEF, SOFT = 0xFFC9CDD2, DIM = 0xFF8B9097, FAINT = 0xFF6E737A, DOCK = 0xFF121417,
            LINE = 0x0FFFFFFF, GREEN = 0xFF46C27A, RED = 0xFFFF6B5E;

    private final Activity a;
    private final Prefs prefs;
    private final Host host;
    private final int accent;
    private final float k;
    /** Tela em pé (centrais estilo Tesla). */
    private final boolean portrait;
    private final Handler handler = new Handler();
    private final Typeface regular = Typeface.create("sans-serif", Typeface.NORMAL);
    private final Typeface medium = Typeface.create("sans-serif-medium", Typeface.NORMAL);

    // Campos que a MainActivity atualiza (mesmos nomes dos outros visuais).
    TextView clock, date, speed, speedUnit, gpsStatus, obdValue, obdUnit, obdSub;
    final TextView[] dockLabels = new TextView[Slots.ALL.length];
    private final ImageView[] dockIcons = new ImageView[Slots.ALL.length];
    private final View[] dockGlyphs = new View[Slots.ALL.length];
    private ImageView artAppIcon;
    private String extIconFor;

    private TextView obdChip, gpsChip;

    // Mapa
    private MapView map;
    private View mapCard;
    private TextView cardAppChip;
    private View searchPill, recenter, quickRow, navRow, sheet, results, zoomBox;
    private TextView segMaps, segWaze, statusPill;
    private LinearLayout banner;
    private TurnArrow bannerArrow;
    private ImageView bannerIcon;
    private TextView bannerDist, bannerText, bannerEta, bannerFrom;
    private TextView sheetTitle, sheetSub, sheetStart, sheetExt;
    private TextView resultsTitle;
    private LinearLayout resultsList;
    private Glyph soundGlyph;
    private TextView extChip;
    private List<Places.Place> shown; // resultados na lista / pinos
    private Route drawnRoute;
    private LinearLayout sheetOptions;
    private java.util.List<Route> shownOptions;
    private Route shownPick;
    private boolean navWasOn, extWasOn;

    // Carro
    private TextView carStatus, statMotor, statBatt, statRange, statRangeLabel;
    private boolean rangeUnknown;

    // Música
    private ImageView artImage;
    private View artGlyph;
    private TextView mediaSrc, mediaTitle, mediaArtist, timeNow, timeEnd;
    private Progress progress;
    private Glyph playGlyph;
    private View progressBox;

    PanelHome(Activity a, Prefs prefs, Host host, int accent, float k) {
        this.a = a;
        this.prefs = prefs;
        this.host = host;
        this.accent = accent;
        this.k = k;
        this.portrait = Ui.portrait(a);
    }

    // ------------------------------------------------------------ medidas e peças

    private int px(float v) { return Ui.dp(a, v * k); }

    private TextView text(String s, float size, boolean med, int color) {
        TextView t = new TextView(a);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_DIP, Ui.t(size) * k);
        t.setTypeface(med ? medium : regular);
        t.setTextColor(color);
        t.setIncludeFontPadding(false);
        return t;
    }

    private TextView oneLine(String s, float size, boolean med, int color) {
        TextView t = text(s, size, med, color);
        t.setSingleLine(true);
        t.setEllipsize(TextUtils.TruncateAt.END);
        Ui.fit(t);
        return t;
    }

    private Drawable chipBg(int fill, int radius) {
        StateListDrawable s = new StateListDrawable();
        s.addState(new int[]{android.R.attr.state_pressed}, Ui.rect(CHIP_ON, 0, 0, px(radius)));
        s.addState(new int[]{}, Ui.rect(fill, 0, 0, px(radius)));
        return s;
    }

    private FrameLayout.LayoutParams at(int w, int h, int gravity, float l, float t, float r, float b) {
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(w, h, gravity);
        lp.setMargins(px(l), px(t), px(r), px(b));
        return lp;
    }

    /** Botão "pílula" com ícone e texto. */
    private TextView chip(int glyph, String label) {
        TextView t = text(label, 15, false, 0xFFD5D8DC);
        t.setGravity(Gravity.CENTER_VERTICAL);
        t.setPadding(px(14), 0, px(16), 0);
        t.setBackgroundDrawable(chipBg(CHIP, 12));
        t.setClickable(true);
        if (glyph >= 0) {
            GlyphDrawable d = new GlyphDrawable(a, glyph, SOFT, px(18));
            t.setCompoundDrawables(d, null, null, null);
            t.setCompoundDrawablePadding(px(8));
        }
        return t;
    }

    // ------------------------------------------------------------ montagem

    View build() {
        if (portrait) return buildPortrait();
        FrameLayout root = new FrameLayout(a);
        root.setBackgroundColor(BG);
        root.addView(buildTop(), at(-1, px(44), Gravity.TOP, 28, 0, 28, 0));
        root.addView(buildMap(), at(px(700), px(548), Gravity.TOP | Gravity.LEFT, 20, 48, 0, 0));
        root.addView(buildCar(), at(px(524), px(300), Gravity.TOP | Gravity.LEFT, 736, 48, 0, 0));
        root.addView(buildMedia(), at(px(524), px(236), Gravity.TOP | Gravity.LEFT, 736, 360, 0, 0));
        // A barra tem 112 de altura: os atalhos (72) crescem com o ajuste dos ícones dentro dela.
        root.addView(buildDock(), at(-1, px(112), Gravity.BOTTOM, 0, 0, 0, 0));
        return root;
    }

    /** Tela em pé (estilo Tesla): mapa em cima, carro e música lado a lado, atalhos embaixo. */
    private View buildPortrait() {
        FrameLayout root = new FrameLayout(a);
        root.setBackgroundColor(BG);
        LinearLayout col = new LinearLayout(a);
        col.setOrientation(LinearLayout.VERTICAL);
        root.addView(col, new FrameLayout.LayoutParams(-1, -1));
        LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(-1, px(48));
        tl.setMargins(px(28), 0, px(28), 0);
        col.addView(buildTop(), tl);
        LinearLayout.LayoutParams ml = new LinearLayout.LayoutParams(-1, 0, 1f);
        ml.setMargins(px(20), 0, px(20), 0);
        col.addView(buildMap(), ml);
        LinearLayout row = new LinearLayout(a);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.addView(buildCar(), new LinearLayout.LayoutParams(0, -1, 1f));
        LinearLayout.LayoutParams rl = new LinearLayout.LayoutParams(0, -1, 1f);
        rl.setMargins(px(16), 0, 0, 0);
        row.addView(buildMedia(), rl);
        LinearLayout.LayoutParams rwl = new LinearLayout.LayoutParams(-1, px(290));
        rwl.setMargins(px(20), px(16), px(20), px(16));
        col.addView(row, rwl);
        col.addView(buildDock(), new LinearLayout.LayoutParams(-1, -2));
        return root;
    }

    private View buildTop() {
        LinearLayout top = new LinearLayout(a);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        clock = text("00:00", 16, true, TEXT);
        clock.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { host.openClock(); }
        });
        top.addView(clock);
        date = text("", 14, false, DIM);
        LinearLayout.LayoutParams dl = new LinearLayout.LayoutParams(-2, -2);
        dl.setMargins(px(16), 0, 0, 0);
        top.addView(date, dl);
        top.addView(new View(a), new LinearLayout.LayoutParams(0, 1, 1f));

        obdChip = text("OBD2", 14, false, DIM);
        GlyphDrawable og = new GlyphDrawable(a, Glyph.GAUGE, DIM, px(17));
        obdChip.setCompoundDrawables(og, null, null, null);
        obdChip.setCompoundDrawablePadding(px(6));
        obdChip.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { host.openObd(); }
        });
        top.addView(obdChip);
        gpsChip = text("GPS", 14, false, DIM);
        gpsChip.setCompoundDrawables(new GlyphDrawable(a, Glyph.LOCATE, DIM, px(16)), null, null, null);
        gpsChip.setCompoundDrawablePadding(px(6));
        LinearLayout.LayoutParams gl = new LinearLayout.LayoutParams(-2, -2);
        gl.setMargins(px(18), 0, 0, 0);
        top.addView(gpsChip, gl);
        return top;
    }

    // ------------------------------------------------------------ mapa

    private View buildMap() {
        RoundFrame card = new RoundFrame(a, px(16), 0xFF1A1D21);
        mapCard = card;
        card.blockSwipe = true; // arrastar no mapa mexe no mapa, não troca o visual
        // Rota na cor de destaque; com o destaque branco, azul (branco some no mapa).
        int lum = ((accent >> 16) & 0xFF) + ((accent >> 8) & 0xFF) + (accent & 0xFF);
        map = new MapView(a, lum > 600 ? 0xFF4C8DF6 : accent, prefs.mapZoom());
        map.setHeadingUp(prefs.mapHeadingUp());
        map.setListener(new MapView.Listener() {
            @Override public void onFollowChanged(boolean follow) { recenter.setVisibility(follow ? View.GONE : View.VISIBLE); }
            @Override public void onPinTapped(int i) {
                if (shown != null && i < shown.size()) preview(shown.get(i));
            }
            @Override public void onLongPress(double lat, double lon) { pointOnMap(lat, lon); }
        });
        card.addView(map, new FrameLayout.LayoutParams(-1, -1));

        // Busca
        TextView search = chip(Glyph.SEARCH, "Buscar destino");
        search.setTextColor(DIM);
        search.setTextSize(TypedValue.COMPLEX_UNIT_DIP, Ui.t(16) * k);
        search.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { showSearch(null); }
        });
        searchPill = search;
        card.addView(search, at(px(420), px(48), Gravity.TOP | Gravity.LEFT, 16, 16, 0, 0));

        // Faixa da navegação (substitui a busca)
        card.addView(buildBanner(), at(px(440), -2, Gravity.TOP | Gravity.LEFT, 16, 16, 0, 0));

        // Maps | Waze
        LinearLayout seg = new LinearLayout(a);
        seg.setOrientation(LinearLayout.HORIZONTAL);
        seg.setBackgroundDrawable(Ui.rect(CHIP, 0, 0, px(12)));
        seg.setPadding(px(4), px(4), px(4), px(4));
        segMaps = segItem("Maps", Prefs.NAV_MAPS);
        segWaze = segItem("Waze", Prefs.NAV_WAZE);
        seg.addView(segMaps, new LinearLayout.LayoutParams(-2, -1));
        seg.addView(segWaze, new LinearLayout.LayoutParams(-2, -1));
        card.addView(seg, at(-2, px(48), Gravity.TOP | Gravity.RIGHT, 0, 16, 16, 0));
        paintSeg();

        // Waze / celular (ZLINK) numa janela em cima do cartão
        cardAppChip = chip(-1, "");
        cardAppChip.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { openCardApp(); }
        });
        cardAppChip.setOnLongClickListener(new View.OnLongClickListener() {
            @Override public boolean onLongClick(View v) {
                chooseCardApp(true);
                return true;
            }
        });
        paintCardApp();
        card.addView(cardAppChip, at(-2, px(44), Gravity.TOP | Gravity.RIGHT, 0, 76, 16, 0));

        // Aviso (calculando, erro)
        statusPill = text("", 14, false, TEXT);
        statusPill.setBackgroundDrawable(Ui.rect(0xE6202328, 0, 0, px(10)));
        statusPill.setPadding(px(14), px(9), px(14), px(9));
        statusPill.setVisibility(View.GONE);
        card.addView(statusPill, at(-2, -2, Gravity.TOP | Gravity.LEFT, 16, 76, 16, 0));

        // Casa / Trabalho / Postos
        LinearLayout quick = new LinearLayout(a);
        quick.setOrientation(LinearLayout.HORIZONTAL);
        quick.addView(placeChip(Glyph.HOME, "Casa", "home"), new LinearLayout.LayoutParams(-2, px(44)));
        quick.addView(placeChip(Glyph.PIN, "Trabalho", "work"), spaced());
        TextView fuel = chip(Glyph.FUEL, "Postos");
        fuel.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { findFuel(); }
        });
        quick.addView(fuel, spaced());
        quickRow = quick;
        card.addView(quick, at(-2, -2, Gravity.BOTTOM | Gravity.LEFT, 16, 0, 0, 16));

        // Navegando: encerrar, voz, mandar para o Waze/Maps
        LinearLayout nr = new LinearLayout(a);
        nr.setOrientation(LinearLayout.HORIZONTAL);
        TextView end = chip(Glyph.CLOSE, "Encerrar");
        end.setTextColor(RED);
        end.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { endNav(); }
        });
        nr.addView(end, new LinearLayout.LayoutParams(-2, px(44)));
        FrameLayout snd = new FrameLayout(a);
        snd.setBackgroundDrawable(chipBg(CHIP, 12));
        snd.setClickable(true);
        snd.setContentDescription("Voz da navegação");
        soundGlyph = new Glyph(a, prefs.navVoice() ? Glyph.SOUND : Glyph.MUTE, SOFT);
        snd.addView(soundGlyph, new FrameLayout.LayoutParams(px(22), px(22), Gravity.CENTER));
        snd.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                prefs.setNavVoice(!prefs.navVoice());
                soundGlyph.setKind(prefs.navVoice() ? Glyph.SOUND : Glyph.MUTE);
                Toast.makeText(a, prefs.navVoice() ? "Voz ligada" : "Voz desligada", Toast.LENGTH_SHORT).show();
            }
        });
        LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(px(48), px(44));
        sl.setMargins(px(8), 0, 0, 0);
        nr.addView(snd, sl);
        final TextView north = chip(-1, "");
        north.setText(prefs.mapHeadingUp() ? "Mapa: frente" : "Mapa: norte");
        north.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                boolean h = !prefs.mapHeadingUp();
                prefs.setMapHeadingUp(h);
                map.setHeadingUp(h);
                north.setText(h ? "Mapa: frente" : "Mapa: norte");
            }
        });
        nr.addView(north, spaced());
        extChip = chip(-1, "");
        extChip.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                Places.Place d = NavState.dest;
                if (NavState.guidedBy != null) openApp(NavState.guidedBy);
                else if (d != null) handOff(d);
            }
        });
        nr.addView(extChip, spaced());
        navRow = nr;
        card.addView(nr, at(-2, -2, Gravity.BOTTOM | Gravity.LEFT, 16, 0, 0, 16));

        // Zoom e centralizar
        LinearLayout zoom = new LinearLayout(a);
        zoom.setOrientation(LinearLayout.VERTICAL);
        zoom.setBackgroundDrawable(Ui.rect(CHIP, 0, 0, px(12)));
        zoom.addView(zoomButton(Glyph.PLUS, 1), new LinearLayout.LayoutParams(px(44), px(44)));
        View line = new View(a);
        line.setBackgroundColor(CHIP_ON);
        zoom.addView(line, new LinearLayout.LayoutParams(-1, Math.max(1, px(1))));
        zoom.addView(zoomButton(Glyph.MINUS, -1), new LinearLayout.LayoutParams(px(44), px(44)));
        zoomBox = zoom;
        card.addView(zoom, at(-2, -2, Gravity.BOTTOM | Gravity.RIGHT, 0, 0, 16, 16));
        FrameLayout rc = new FrameLayout(a);
        rc.setBackgroundDrawable(chipBg(CHIP, 12));
        rc.setClickable(true);
        rc.setContentDescription("Voltar para o carro");
        rc.addView(new Glyph(a, Glyph.LOCATE, SOFT), new FrameLayout.LayoutParams(px(22), px(22), Gravity.CENTER));
        rc.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (!map.hasCar()) Toast.makeText(a, "Esperando o sinal do GPS", Toast.LENGTH_SHORT).show();
                map.setFollow(true);
            }
        });
        rc.setVisibility(View.GONE);
        recenter = rc;
        card.addView(rc, at(px(44), px(44), Gravity.BOTTOM | Gravity.RIGHT, 0, 0, 16, 16 + 89 + 10));

        card.addView(buildSheet(), at(px(440), -2, Gravity.BOTTOM | Gravity.LEFT, 16, 0, 0, 16));
        card.addView(buildResults(), at(px(420), -2, Gravity.TOP | Gravity.LEFT, 16, 76, 0, 16));
        return card;
    }

    // ------------------------------------------------------------ app no cartão (janela livre)

    private String cardAppLabel() {
        String pkg = prefs.cardApp();
        if (pkg == null) return null;
        try {
            return String.valueOf(a.getPackageManager().getApplicationLabel(a.getPackageManager().getApplicationInfo(pkg, 0)));
        } catch (Exception e) {
            return null; // desinstalado
        }
    }

    private void paintCardApp() {
        if (cardAppChip == null) return;
        String l = cardAppLabel();
        cardAppChip.setText(l == null ? "Celular / app no mapa" : l + " no mapa");
    }

    /** Toque: abre o app escolhido em cima do cartão. Segurar: troca o app. */
    private void openCardApp() {
        if (cardAppLabel() == null) {
            chooseCardApp(false);
            return;
        }
        if (!AppWindow.supported(a)) {
            explainCardApp();
            return;
        }
        launchCardApp();
    }

    private void launchCardApp() {
        launchInCard(prefs.cardApp());
    }

    private void launchInCard(String pkg) {
        int[] at = new int[2];
        mapCard.getLocationOnScreen(at);
        android.graphics.Rect r = new android.graphics.Rect(at[0], at[1], at[0] + mapCard.getWidth(), at[1] + mapCard.getHeight());
        try {
            if (!AppWindow.open(a, pkg, r)) {
                Toast.makeText(a, "Esse app não está mais instalado. Segure o botão para escolher outro", Toast.LENGTH_LONG).show();
                return;
            }
        } catch (Exception e) {
            Toast.makeText(a, "Não deu para abrir: " + e.getMessage(), Toast.LENGTH_LONG).show();
            return;
        }
        AppWindow.cardActive = pkg;
        coverCaption(pkg, r);
    }

    /**
     * A barra de título (quadradinho e X) do Android fica no alto da janela, 42 dp: cobre com a
     * nossa faixa, no visual do cartão. Precisa de "Sobrepor a outros apps" (pede uma vez).
     */
    private void coverCaption(final String pkg, final android.graphics.Rect r) {
        if (!CardCover.allowed(a)) {
            if (!askedCover) {
                askedCover = true;
                mapCard.postDelayed(new Runnable() {
                    @Override public void run() { askCoverPermission(); }
                }, 1200);
            }
            return;
        }
        int h = Math.round(AppWindow.CAPTION_DP * a.getResources().getDisplayMetrics().density);
        Drawable icon = null;
        try {
            icon = a.getPackageManager().getApplicationIcon(pkg);
        } catch (Exception ignored) {
            // sem ícone
        }
        final android.graphics.Rect bar = new android.graphics.Rect(r.left, r.top, r.right, r.top + h);
        final Drawable ic = icon;
        // Um instante depois: a janela do app precisa aparecer antes (a faixa fica por cima dela).
        mapCard.postDelayed(new Runnable() {
            @Override public void run() {
                if (pkg.equals(AppWindow.cardActive)) {
                    CardCover.show(a, bar, labelOf(pkg), ic, new Runnable() {
                        @Override public void run() { closeCard(); }
                    });
                }
            }
        }, 400);
    }

    private static boolean askedCover;

    private void askCoverPermission() {
        android.app.ActivityManager am = (android.app.ActivityManager) a.getSystemService(Context.ACTIVITY_SERVICE);
        if (am != null && am.isLowRamDevice()) {
            // Android 10 "de pouca memória": o sistema trava a opção Sobrepor a outros apps.
            Toast.makeText(a, "Esta central não deixa cobrir a barrinha (Android de pouca memória)", Toast.LENGTH_LONG).show();
            return;
        }
        new AlertDialog.Builder(a, AlertDialog.THEME_DEVICE_DEFAULT_DARK)
                .setTitle("Esconder a barrinha com o X")
                .setMessage("Para o painel cobrir a barrinha de cima da janela (com o quadradinho e o X), "
                        + "permita \"Sobrepor a outros apps\" para o " + Car.NAME + " na próxima tela. Depois volte "
                        + "e toque de novo no botão do mapa.")
                .setPositiveButton("Permitir", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        try {
                            a.startActivity(new Intent(android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                    Uri.parse("package:" + a.getPackageName())).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                        } catch (Exception e) {
                            Toast.makeText(a, "Abra Configurações → Apps → " + Car.NAME + " → Sobrepor a outros apps",
                                    Toast.LENGTH_LONG).show();
                        }
                    }
                })
                .setNegativeButton("Agora não", null)
                .show();
    }

    /** X da nossa faixa: tira o app do cartão (a tela inicial vem para a frente e cobre a janela). */
    private void closeCard() {
        AppWindow.cardActive = null;
        CardCover.hide(a);
        try {
            a.startActivity(new Intent(a, a.getClass()).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                    | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT));
        } catch (Exception ignored) {
            // segue: o botão Início da central faz o mesmo
        }
    }

    /** Voltou para a tela inicial com um app no cartão: traz a janela dele de volta. */
    void reopenCard() {
        final String pkg = AppWindow.cardActive;
        if (pkg == null || mapCard == null) return;
        mapCard.postDelayed(new Runnable() {
            @Override public void run() {
                if (pkg.equals(AppWindow.cardActive) && mapCard.getWidth() > 0) launchInCard(pkg);
            }
        }, 500);
    }

    private void chooseCardApp(final boolean thenOpen) {
        final List<AppWindow.App> apps = AppWindow.apps(a);
        String[] names = new String[apps.size()];
        for (int i = 0; i < names.length; i++) names[i] = apps.get(i).label;
        new AlertDialog.Builder(a, AlertDialog.THEME_DEVICE_DEFAULT_DARK)
                .setTitle("Qual app abrir em cima do mapa?")
                .setItems(names, new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int which) {
                        prefs.setCardApp(apps.get(which).pkg);
                        paintCardApp();
                        openCardApp();
                    }
                })
                .setNegativeButton("Cancelar", null)
                .show();
    }

    /** Voltou para a tela inicial e o app tinha aberto em tela cheia: diz o que tentar. */
    void cardAppCovered() {
        final String pkg = AppWindow.lastPkg != null ? AppWindow.lastPkg : prefs.cardApp();
        final String app = labelOf(pkg);
        if (AppWindow.lastWasRetry) {
            AppWindow.lastWasRetry = false;
            new AlertDialog.Builder(a, AlertDialog.THEME_DEVICE_DEFAULT_DARK)
                    .setTitle("O " + app + " não aceita abrir no cartão")
                    .setMessage("Mesmo fechado, ele abriu em tela cheia: esse app abre a própria janela por "
                            + "conta dele e a central não deixa mudar. Use o Waze no cartão.\n\n" + AppWindow.details(a))
                    .setPositiveButton("Ok", null)
                    .show();
            return;
        }
        // Quase sempre: o app já estava aberto em tela cheia, e o Android reaproveita essa
        // janela (não dá para mudar uma janela que já existe). Fechando o app, a próxima abre no
        // cartão. "Forçar parada" fecha de vez, inclusive o que fica nos recentes.
        new AlertDialog.Builder(a, AlertDialog.THEME_DEVICE_DEFAULT_DARK)
                .setTitle("O " + app + " abriu em tela cheia")
                .setMessage("Ele já estava aberto, e aí a central usa a janela antiga, em tela cheia.\n\n"
                        + "Toque em \"Fechar e tentar de novo\": na tela que abrir, toque em \"Forçar parada\" → OK "
                        + "e volte. O " + app + " abre sozinho no cartão.\n\n" + AppWindow.details(a))
                .setPositiveButton("Fechar e tentar de novo", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) { closeAndRetry(pkg, app); }
                })
                .setNegativeButton("Agora não", null)
                .show();
    }

    private String labelOf(String pkg) {
        try {
            return String.valueOf(a.getPackageManager().getApplicationLabel(a.getPackageManager().getApplicationInfo(pkg, 0)));
        } catch (Exception e) {
            return "app";
        }
    }

    private void closeAndRetry(String pkg, String app) {
        try {
            a.startActivity(new Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.parse("package:" + pkg)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            AppWindow.retryPkg = pkg;
            Toast.makeText(a, "Toque em \"Forçar parada\" → OK e volte para a tela inicial", Toast.LENGTH_LONG).show();
        } catch (Exception e) {
            Toast.makeText(a, "Feche o " + app + " nos apps recentes e toque de novo", Toast.LENGTH_LONG).show();
        }
    }

    /** Voltou da tela do app (depois de "Forçar parada"): abre no cartão sozinho. */
    void retryCardApp() {
        final String pkg = AppWindow.retryPkg;
        AppWindow.retryPkg = null;
        if (pkg == null || mapCard == null) return;
        // Espera a tela inicial assentar (o cartão precisa estar medido no lugar).
        mapCard.postDelayed(new Runnable() {
            @Override public void run() {
                if (mapCard.getWidth() > 0) {
                    launchInCard(pkg);
                    AppWindow.lastWasRetry = true;
                }
            }
        }, 700);
    }

    private void openDevOptions() {
        try {
            a.startActivity(new Intent(android.provider.Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (Exception e) {
            try {
                a.startActivity(new Intent(android.provider.Settings.ACTION_DEVICE_INFO_SETTINGS)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            } catch (Exception e2) {
                Toast.makeText(a, "Abra as Configurações da central", Toast.LENGTH_LONG).show();
            }
        }
    }

    /** As janelas livres vêm desligadas: explica como ligar (uma vez só, nas opções do desenvolvedor). */
    private void explainCardApp() {
        boolean forced = AppWindow.forced(a);
        new AlertDialog.Builder(a, AlertDialog.THEME_DEVICE_DEFAULT_DARK)
                .setTitle("Falta ligar uma opção da central")
                .setMessage("Para o " + cardAppLabel() + " abrir dentro do cartão do mapa, ligue uma vez:\n\n"
                        + "1. Configurações → Sobre → toque 7 vezes em \"Número da versão\".\n"
                        + "2. Volte e entre em \"Opções do desenvolvedor\".\n"
                        + "3. Ligue \"Ativar janelas de formato livre\""
                        + (forced ? "" : " e \"Forçar atividades a serem redimensionáveis\"") + ".\n"
                        + "4. Reinicie a central.\n\nSem isso, o app abre em tela cheia.\n\n" + AppWindow.details(a))
                .setPositiveButton("Abrir opções", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        try {
                            a.startActivity(new Intent(android.provider.Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS)
                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                        } catch (Exception e) {
                            try {
                                a.startActivity(new Intent(android.provider.Settings.ACTION_DEVICE_INFO_SETTINGS)
                                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                            } catch (Exception e2) {
                                Toast.makeText(a, "Abra as Configurações da central", Toast.LENGTH_LONG).show();
                            }
                        }
                    }
                })
                .setNeutralButton("Abrir em tela cheia", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) { launchCardApp(); }
                })
                .setNegativeButton("Cancelar", null)
                .show();
    }

    private LinearLayout.LayoutParams spaced() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, px(44));
        lp.setMargins(px(8), 0, 0, 0);
        return lp;
    }

    private TextView segItem(String label, final int app) {
        TextView t = text(label, 14, true, 0xFF9CA1A8);
        t.setGravity(Gravity.CENTER);
        t.setPadding(px(16), 0, px(16), 0);
        t.setClickable(true);
        t.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                prefs.setNavApp(app);
                paintSeg();
                refresh();
                Toast.makeText(a, "Rotas enviadas para o " + (app == Prefs.NAV_WAZE ? "Waze" : "Google Maps")
                        + " quando você escolher", Toast.LENGTH_SHORT).show();
            }
        });
        return t;
    }

    private void paintSeg() {
        boolean waze = prefs.navApp() == Prefs.NAV_WAZE;
        segWaze.setBackgroundDrawable(waze ? Ui.rect(CHIP_ON, 0, 0, px(9)) : null);
        segMaps.setBackgroundDrawable(!waze ? Ui.rect(CHIP_ON, 0, 0, px(9)) : null);
        segWaze.setTextColor(waze ? TEXT : 0xFF9CA1A8);
        segMaps.setTextColor(!waze ? TEXT : 0xFF9CA1A8);
    }

    private View zoomButton(int glyph, final int d) {
        FrameLayout b = new FrameLayout(a);
        b.setBackgroundDrawable(chipBg(0x00000000, 12));
        b.setClickable(true);
        b.setContentDescription(d > 0 ? "Aproximar" : "Afastar");
        b.addView(new Glyph(a, glyph, SOFT), new FrameLayout.LayoutParams(px(20), px(20), Gravity.CENTER));
        b.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { map.zoomBy(d); }
        });
        return b;
    }

    private TextView placeChip(int glyph, final String label, final String key) {
        TextView t = chip(glyph, label);
        t.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                Places.Place p = prefs.place(key);
                if (p == null) showSearch(key);
                else preview(new Places.Place(label, p.name.equals(label) ? p.detail : p.name, p.lat, p.lon));
            }
        });
        t.setOnLongClickListener(new View.OnLongClickListener() {
            @Override public boolean onLongClick(View v) {
                showSearch(key);
                return true;
            }
        });
        return t;
    }

    private View buildBanner() {
        LinearLayout b = new LinearLayout(a);
        b.setOrientation(LinearLayout.VERTICAL);
        b.setBackgroundDrawable(Ui.rect(0xF2202328, 0, 0, px(14)));
        b.setClickable(true);
        b.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (NavState.navigating() && NavState.guidedBy != null) openApp(NavState.guidedBy);
                else if (NavState.navigating()) map.setFollow(true);
                else if (NavState.extActive()) openApp(NavState.extPkg);
            }
        });
        LinearLayout row = new LinearLayout(a);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(px(12), px(12), px(16), px(12));
        FrameLayout box = new FrameLayout(a);
        box.setBackgroundDrawable(Ui.rect(accent, 0, 0, px(12)));
        bannerArrow = new TurnArrow(a, 0xFFFFFFFF);
        box.addView(bannerArrow, new FrameLayout.LayoutParams(px(54), px(54), Gravity.CENTER));
        bannerIcon = new ImageView(a);
        bannerIcon.setScaleType(ImageView.ScaleType.FIT_CENTER);
        box.addView(bannerIcon, new FrameLayout.LayoutParams(px(56), px(56), Gravity.CENTER));
        row.addView(box, new LinearLayout.LayoutParams(px(72), px(72)));
        LinearLayout col = new LinearLayout(a);
        col.setOrientation(LinearLayout.VERTICAL);
        bannerDist = oneLine("", 30, true, TEXT);
        col.addView(bannerDist);
        bannerText = text("", 16, false, SOFT);
        bannerText.setMaxLines(2);
        bannerText.setEllipsize(TextUtils.TruncateAt.END);
        bannerText.setLineSpacing(0, 1.1f);
        LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(-1, -2);
        tl.setMargins(0, px(4), 0, 0);
        col.addView(bannerText, tl);
        LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(0, -2, 1f);
        cl.setMargins(px(14), 0, 0, 0);
        row.addView(col, cl);
        b.addView(row);
        View sep = new View(a);
        sep.setBackgroundColor(0x14FFFFFF);
        b.addView(sep, new LinearLayout.LayoutParams(-1, Math.max(1, px(1))));
        LinearLayout foot = new LinearLayout(a);
        foot.setOrientation(LinearLayout.HORIZONTAL);
        foot.setGravity(Gravity.CENTER_VERTICAL);
        foot.setPadding(px(16), px(10), px(16), px(10));
        bannerEta = oneLine("", 14, true, TEXT);
        foot.addView(bannerEta, new LinearLayout.LayoutParams(0, -2, 1f));
        bannerFrom = oneLine("", 12, false, DIM);
        foot.addView(bannerFrom);
        b.addView(foot);
        b.setVisibility(View.GONE);
        banner = b;
        return b;
    }

    private View buildSheet() {
        LinearLayout s = new LinearLayout(a);
        s.setOrientation(LinearLayout.VERTICAL);
        s.setBackgroundDrawable(Ui.rect(0xF2202328, 0, 0, px(14)));
        s.setPadding(px(18), px(16), px(16), px(16));
        s.setClickable(true);
        sheetTitle = oneLine("", 18, true, TEXT);
        s.addView(sheetTitle);
        sheetSub = oneLine("", 14, false, DIM);
        LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(-1, -2);
        sl.setMargins(0, px(5), 0, px(14));
        s.addView(sheetSub, sl);
        // Caminhos diferentes (quando o servidor acha): toca para escolher.
        sheetOptions = new LinearLayout(a);
        sheetOptions.setOrientation(LinearLayout.HORIZONTAL);
        sheetOptions.setVisibility(View.GONE);
        LinearLayout.LayoutParams ol = new LinearLayout.LayoutParams(-1, -2);
        ol.setMargins(0, -px(4), 0, px(12));
        s.addView(sheetOptions, ol);
        LinearLayout row = new LinearLayout(a);
        row.setOrientation(LinearLayout.HORIZONTAL);
        sheetStart = text("Iniciar", 16, true, 0xFFFFFFFF);
        sheetStart.setGravity(Gravity.CENTER);
        StateListDrawable go = new StateListDrawable();
        go.addState(new int[]{android.R.attr.state_pressed}, Ui.rect(Ui.alpha(accent, 0.75f), 0, 0, px(12)));
        go.addState(new int[]{}, Ui.rect(accent, 0, 0, px(12)));
        sheetStart.setBackgroundDrawable(go);
        sheetStart.setClickable(true);
        sheetStart.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { startNav(); }
        });
        row.addView(sheetStart, new LinearLayout.LayoutParams(0, px(48), 1f));
        sheetExt = chip(-1, "");
        sheetExt.setGravity(Gravity.CENTER);
        sheetExt.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (NavState.dest != null) handOff(NavState.dest);
            }
        });
        LinearLayout.LayoutParams el = new LinearLayout.LayoutParams(0, px(48), 1f);
        el.setMargins(px(8), 0, 0, 0);
        row.addView(sheetExt, el);
        FrameLayout close = new FrameLayout(a);
        close.setBackgroundDrawable(chipBg(CHIP, 12));
        close.setClickable(true);
        close.setContentDescription("Cancelar");
        close.addView(new Glyph(a, Glyph.CLOSE, SOFT), new FrameLayout.LayoutParams(px(20), px(20), Gravity.CENTER));
        close.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                NavState.clearRoute();
                map.setRoute(null);
                drawnRoute = null;
                map.setFollow(true);
            }
        });
        LinearLayout.LayoutParams xl = new LinearLayout.LayoutParams(px(48), px(48));
        xl.setMargins(px(8), 0, 0, 0);
        row.addView(close, xl);
        s.addView(row);
        s.setVisibility(View.GONE);
        sheet = s;
        return s;
    }

    private View buildResults() {
        LinearLayout r = new LinearLayout(a);
        r.setOrientation(LinearLayout.VERTICAL);
        r.setBackgroundDrawable(Ui.rect(0xF71C1E22, 0, 0, px(14)));
        r.setClickable(true);
        LinearLayout head = new LinearLayout(a);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPadding(px(18), px(4), px(6), px(4));
        resultsTitle = text("", 15, true, TEXT);
        resultsTitle.setMaxLines(3);
        resultsTitle.setEllipsize(TextUtils.TruncateAt.END);
        head.addView(resultsTitle, new LinearLayout.LayoutParams(0, -2, 1f));
        FrameLayout close = new FrameLayout(a);
        close.setBackgroundDrawable(chipBg(0x00000000, 10));
        close.setClickable(true);
        close.setContentDescription("Fechar");
        close.addView(new Glyph(a, Glyph.CLOSE, DIM), new FrameLayout.LayoutParams(px(18), px(18), Gravity.CENTER));
        close.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { closeResults(); }
        });
        head.addView(close, new LinearLayout.LayoutParams(px(44), px(44)));
        head.setMinimumHeight(px(52));
        r.addView(head, new LinearLayout.LayoutParams(-1, -2));
        ScrollView sv = new ScrollView(a);
        sv.setVerticalScrollBarEnabled(false);
        resultsList = new LinearLayout(a);
        resultsList.setOrientation(LinearLayout.VERTICAL);
        resultsList.setPadding(0, 0, 0, px(8));
        sv.addView(resultsList, new FrameLayout.LayoutParams(-1, -2));
        r.addView(sv, new LinearLayout.LayoutParams(-1, -2)); // a lista cresce até a borda do mapa e rola
        r.setVisibility(View.GONE);
        results = r;
        return r;
    }

    // ------------------------------------------------------------ carro

    private View buildCar() {
        RoundFrame card = new RoundFrame(a, px(16), 0xFF0C1117);
        final GarageBackdrop car = new GarageBackdrop(a, accent, Prefs.CAR_RENDER, prefs);
        if (portrait) {
            // Cartão estreito: o carro fica entre o título e os números, sem passar por baixo do texto.
            card.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {
                @Override public void onLayoutChange(View v, int l, int t, int r, int b, int ol, int ot, int or, int ob) {
                    car.setBand(px(78), (b - t) - px(80), 0xFF0C1117);
                }
            });
        } else {
            car.setCardMode(true);
        }
        card.addView(car, new FrameLayout.LayoutParams(-1, -1));

        LinearLayout hd = new LinearLayout(a);
        hd.setOrientation(LinearLayout.VERTICAL);
        hd.addView(text(Car.NAME, 18, true, TEXT));
        carStatus = oneLine("", 13, false, DIM);
        LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(-2, -2);
        sl.setMargins(0, px(4), 0, 0);
        hd.addView(carStatus, sl);
        if (car.isRender() && Car.C4 && !portrait) {
            TextView hint = text("Toque no carro para os faróis", 12, false, FAINT);
            hint.setMaxWidth(px(170)); // letra grande: quebra a linha em vez de passar por cima do carro
            LinearLayout.LayoutParams hl = new LinearLayout.LayoutParams(-2, -2);
            hl.setMargins(0, px(10), 0, 0);
            hd.addView(hint, hl);
        }
        card.addView(hd, at(px(300), -2, Gravity.TOP | Gravity.LEFT, 22, 18, 0, 0));

        LinearLayout stats = new LinearLayout(a);
        stats.setOrientation(LinearLayout.HORIZONTAL);
        stats.setBackgroundDrawable(Ui.rect(0xB80C1117, 0, 0, 0));
        stats.setClickable(true);
        stats.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { host.openObd(); }
        });
        statMotor = stat(stats, "Motor", false);
        statBatt = stat(stats, "Bateria", true);
        statRange = stat(stats, "Autonomia", true);
        // Sem autonomia (o carro não informa o nível do tanque e ainda não houve um ABASTECI de
        // tanque cheio): tocar aqui abre direto o ABASTECI.
        View rangeCell = (View) statRange.getParent();
        statRangeLabel = (TextView) ((ViewGroup) rangeCell).getChildAt(1);
        rangeCell.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (rangeUnknown) host.openRefuel(); else host.openObd();
            }
        });
        View top = new View(a);
        top.setBackgroundColor(LINE);
        card.addView(stats, at(-1, px(76), Gravity.BOTTOM, 0, 0, 0, 0));
        card.addView(top, at(-1, Math.max(1, px(1)), Gravity.BOTTOM, 0, 0, 0, 76));
        return card;
    }

    private TextView stat(LinearLayout parent, String label, boolean sep) {
        if (sep) {
            View s = new View(a);
            s.setBackgroundColor(LINE);
            parent.addView(s, new LinearLayout.LayoutParams(Math.max(1, px(1)), -1));
        }
        LinearLayout cell = new LinearLayout(a);
        cell.setOrientation(LinearLayout.VERTICAL);
        cell.setPadding(px(22), px(14), px(12), 0);
        TextView v = oneLine("--", 22, true, TEXT);
        cell.addView(v);
        TextView l = text(label, 12, false, DIM);
        if (Ui.textBoost > 1f) {
            // Letra maior: numa linha só, diminuindo até caber (em duas linhas a de baixo era cortada).
            l.setSingleLine(true);
            l.setEllipsize(TextUtils.TruncateAt.END);
            Ui.fit(l);
        }
        LinearLayout.LayoutParams ll = new LinearLayout.LayoutParams(-2, -2);
        ll.setMargins(0, px(5), 0, 0);
        cell.addView(l, ll);
        parent.addView(cell, new LinearLayout.LayoutParams(0, -1, 1f));
        return v;
    }

    private CharSequence valueUnit(String v, String unit) {
        android.text.SpannableString s = new android.text.SpannableString(v + " " + unit);
        int st = v.length() + 1;
        s.setSpan(new android.text.style.AbsoluteSizeSpan(Math.round(Ui.t(14) * k), true), st, s.length(), 0);
        s.setSpan(new android.text.style.ForegroundColorSpan(DIM), st, s.length(), 0);
        return s;
    }

    /** Dados do OBD2 no cartão do carro e na barra de cima (chamado quando o OBD2 muda). */
    void updateCar(double rangeKm) {
        ObdEngine.Reading r = Obd.last;
        boolean on = Obd.connected && r != null;
        statMotor.setText(valueUnit(on && !Double.isNaN(r.coolant) ? String.valueOf(Math.round(r.coolant)) : "--", "°C"));
        statBatt.setText(valueUnit(on && !Double.isNaN(r.volts) ? Ui.num(r.volts, 1) : "--", "V"));
        statRange.setText(valueUnit(Double.isNaN(rangeKm) ? "--" : Ui.num(rangeKm, 0), "km"));
        rangeUnknown = on && Double.isNaN(rangeKm);
        statRangeLabel.setText(rangeUnknown ? (portrait && Ui.textBoost > 1f ? "Informar" : "Toque e informe") : "Autonomia");
        String st;
        int color = DIM;
        if (on) {
            if (Obd.alert != null) { st = Obd.alert; color = 0xFFFFB13B; }
            else if (r.mil) { st = "Luz de injeção acesa"; color = 0xFFFFB13B; }
            else if (r.dtcCount == 0) st = "Nenhuma falha registrada";
            else if (r.dtcCount > 0) { st = r.dtcCount + (r.dtcCount == 1 ? " falha registrada" : " falhas registradas"); color = 0xFFFFB13B; }
            else st = "OBD2 conectado";
        } else {
            st = Obd.running ? "OBD2 conectando…" : "OBD2 desligado · toque nos números para ligar";
        }
        carStatus.setText(st);
        carStatus.setTextColor(color);
        int chip = Obd.connected ? GREEN : DIM;
        obdChip.setTextColor(chip);
        obdChip.setCompoundDrawables(new GlyphDrawable(a, Glyph.GAUGE, chip, px(17)), null, null, null);
    }

    void setGpsChip(boolean ok) {
        int c = ok ? TEXT : DIM;
        gpsChip.setTextColor(c);
        gpsChip.setCompoundDrawables(new GlyphDrawable(a, Glyph.LOCATE, ok ? GREEN : DIM, px(16)), null, null, null);
    }

    // ------------------------------------------------------------ música

    private View buildMedia() {
        RoundFrame card = new RoundFrame(a, px(16), CARD);
        LinearLayout col = new LinearLayout(a);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(px(22), px(20), px(22), px(12));
        card.addView(col, new FrameLayout.LayoutParams(-1, -1));

        LinearLayout row = new LinearLayout(a);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        RoundFrame art = new RoundFrame(a, px(10), 0xFF2A2D32);
        art.setClickable(true);
        art.setContentDescription("Abrir o app de música");
        artGlyph = new Glyph(a, Glyph.MUSIC, FAINT);
        art.addView(artGlyph, new FrameLayout.LayoutParams(px(34), px(34), Gravity.CENTER));
        artAppIcon = new ImageView(a);
        artAppIcon.setScaleType(ImageView.ScaleType.FIT_CENTER);
        artAppIcon.setVisibility(View.GONE);
        art.addView(artAppIcon, new FrameLayout.LayoutParams(px(48), px(48), Gravity.CENTER));
        artImage = new ImageView(a);
        artImage.setScaleType(ImageView.ScaleType.CENTER_CROP);
        art.addView(artImage, new FrameLayout.LayoutParams(-1, -1));
        art.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { openMusic(); }
        });
        art.setOnLongClickListener(new View.OnLongClickListener() {
            @Override public boolean onLongClick(View v) {
                int m = slot("music");
                if (m >= 0) host.pickApp(Slots.ALL[m]);
                return true;
            }
        });
        row.addView(art, new LinearLayout.LayoutParams(px(96), px(96)));

        LinearLayout info = new LinearLayout(a);
        info.setOrientation(LinearLayout.VERTICAL);
        info.setClickable(true);
        info.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (Build.VERSION.SDK_INT >= 21 && !NavNotifications.enabled(a)) askNotificationAccess();
                else openMusic();
            }
        });
        info.setOnLongClickListener(new View.OnLongClickListener() {
            @Override public boolean onLongClick(View v) { showMusicReport(); return true; }
        });
        mediaSrc = oneLine("", 12, false, DIM);
        info.addView(mediaSrc);
        mediaTitle = oneLine("", 19, true, TEXT);
        LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(-1, -2);
        tl.setMargins(0, px(8), 0, 0);
        info.addView(mediaTitle, tl);
        mediaArtist = text("", 14, false, DIM);
        mediaArtist.setMaxLines(2);
        mediaArtist.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams al = new LinearLayout.LayoutParams(-1, -2);
        al.setMargins(0, px(5), 0, 0);
        info.addView(mediaArtist, al);
        LinearLayout.LayoutParams il = new LinearLayout.LayoutParams(0, -2, 1f);
        il.setMargins(px(18), 0, 0, 0);
        row.addView(info, il);
        col.addView(row);

        LinearLayout pb = new LinearLayout(a);
        pb.setOrientation(LinearLayout.VERTICAL);
        progress = new Progress(a);
        pb.addView(progress, new LinearLayout.LayoutParams(-1, px(3)));
        LinearLayout times = new LinearLayout(a);
        times.setOrientation(LinearLayout.HORIZONTAL);
        timeNow = text("", 11, false, FAINT);
        timeEnd = text("", 11, false, FAINT);
        times.addView(timeNow, new LinearLayout.LayoutParams(0, -2, 1f));
        times.addView(timeEnd);
        LinearLayout.LayoutParams tml = new LinearLayout.LayoutParams(-1, -2);
        tml.setMargins(0, px(6), 0, 0);
        pb.addView(times, tml);
        LinearLayout.LayoutParams pl = new LinearLayout.LayoutParams(-1, -2);
        pl.setMargins(0, px(18), 0, 0);
        col.addView(pb, pl);
        progressBox = pb;

        col.addView(new View(a), new LinearLayout.LayoutParams(1, 0, 1f));
        LinearLayout ctrls = new LinearLayout(a);
        ctrls.setOrientation(LinearLayout.HORIZONTAL);
        ctrls.setGravity(Gravity.CENTER);
        ctrls.addView(mediaButton(Glyph.PREV, KeyEvent.KEYCODE_MEDIA_PREVIOUS, "Faixa anterior", 22, SOFT));
        View play = mediaButton(Glyph.PLAY_ONLY, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, "Tocar ou pausar", 28, TEXT);
        playGlyph = (Glyph) ((ViewGroup) play).getChildAt(0);
        LinearLayout.LayoutParams ml = new LinearLayout.LayoutParams(px(64), px(56));
        ml.setMargins(px(36), 0, px(36), 0);
        ctrls.addView(play, ml);
        ctrls.addView(mediaButton(Glyph.NEXT, KeyEvent.KEYCODE_MEDIA_NEXT, "Próxima faixa", 22, SOFT));
        col.addView(ctrls, new LinearLayout.LayoutParams(-1, px(56)));
        return card;
    }

    private View mediaButton(int glyph, final int keyCode, String desc, int size, int color) {
        FrameLayout b = new FrameLayout(a);
        b.setBackgroundDrawable(chipBg(0x00000000, 28));
        b.setClickable(true);
        b.setContentDescription(desc);
        b.addView(new Glyph(a, glyph, color), new FrameLayout.LayoutParams(px(size), px(size), Gravity.CENTER));
        b.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (Build.VERSION.SDK_INT >= 21 && MediaWatch.control(keyCode)) return;
                host.mediaKey(keyCode);
            }
        });
        b.setLayoutParams(new LinearLayout.LayoutParams(px(56), px(56)));
        return b;
    }

    private void openMusic() {
        if (Build.VERSION.SDK_INT >= 21 && NavState.mediaPkg != null) {
            try {
                if (MediaWatch.open(a)) return;
            } catch (RuntimeException ignored) {
            }
            // Música pelo Bluetooth: abre o app Bluetooth da central.
            Intent bi = a.getPackageManager().getLaunchIntentForPackage(NavState.mediaPkg);
            if (bi != null) {
                try {
                    a.startActivity(bi.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                    return;
                } catch (ActivityNotFoundException ignored) {
                }
            }
        }
        String last = host.lastMusicApp();
        if (last != null) {
            Intent i = a.getPackageManager().getLaunchIntentForPackage(last);
            if (i != null) {
                try {
                    a.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                    return;
                } catch (ActivityNotFoundException ignored) {
                }
            }
        }
        int m = slot("music");
        if (m >= 0) host.openTile(m);
    }

    /** Segurar o nome da música: o que o launcher está vendo (para achar o app Bluetooth da central). */
    private void showMusicReport() {
        boolean access = Build.VERSION.SDK_INT < 21 || NavNotifications.enabled(a);
        String msg = "Acesso a notificações: " + (access ? "liberado" : "DESLIGADO")
                + (NavState.listenerConnected ? " · serviço ligado" : " · serviço não ligou") + "\n\n"
                + "Players do Android:\n" + (Build.VERSION.SDK_INT >= 21 ? MediaWatch.report() : "—\n")
                + "\nMúsica do Bluetooth e avisos:\n" + BtMusic.report()
                + "\nCom a música tocando, tire uma foto desta tela e mande para quem configurou o launcher.";
        new AlertDialog.Builder(a, AlertDialog.THEME_DEVICE_DEFAULT_DARK)
                .setTitle("O que o cartão de música vê")
                .setMessage(msg)
                .setPositiveButton("OK", null)
                .show();
    }

    private void askNotificationAccess() {
        new AlertDialog.Builder(a, AlertDialog.THEME_DEVICE_DEFAULT_DARK)
                .setTitle("Música e Waze no painel")
                .setMessage("Para mostrar a música que está tocando e as instruções do Waze/Maps aqui, "
                        + "libere o " + Car.NAME + " em \"Acesso a notificações\". O app só lê a música e a "
                        + "navegação; nada é guardado nem enviado.")
                .setPositiveButton("Abrir ajustes", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        try {
                            a.startActivity(new Intent("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS"));
                        } catch (ActivityNotFoundException e) {
                            Toast.makeText(a, "Esta central não tem essa tela de ajustes", Toast.LENGTH_LONG).show();
                        }
                    }
                })
                .setNeutralButton("Abrir música", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        int m = slot("music");
                        if (m >= 0) host.openTile(m);
                    }
                })
                .setNegativeButton("Agora não", null)
                .show();
    }

    private void refreshMedia() {
        boolean has = NavState.mediaTitle != null;
        if (has) {
            mediaSrc.setText(NavState.mediaApp == null ? "" : NavState.mediaApp);
            mediaTitle.setText(NavState.mediaTitle);
            mediaArtist.setText(NavState.mediaArtist == null ? "" : NavState.mediaArtist);
        } else {
            String app = host.musicAppName();
            mediaSrc.setText(app == null ? "Música" : app);
            mediaTitle.setText("Nada tocando");
            boolean noAccess = Build.VERSION.SDK_INT >= 21 && !NavNotifications.enabled(a);
            mediaArtist.setText(noAccess ? "Toque aqui para mostrar a música que está tocando" : "Toque na capa para abrir");
        }
        artImage.setImageBitmap(NavState.mediaArt);
        artImage.setVisibility(NavState.mediaArt != null ? View.VISIBLE : View.GONE);
        // Sem capa: o ícone do app que está tocando (ou do app de música escolhido).
        Drawable appIc = null;
        if (NavState.mediaArt == null) {
            appIc = NavState.mediaPkg != null ? appIcon(NavState.mediaPkg) : null;
            if (appIc == null) appIc = host.musicAppIcon();
        }
        artAppIcon.setImageDrawable(appIc);
        artAppIcon.setVisibility(appIc != null ? View.VISIBLE : View.GONE);
        artGlyph.setVisibility(NavState.mediaArt == null && appIc == null ? View.VISIBLE : View.GONE);
        playGlyph.setKind(NavState.mediaPlaying ? Glyph.PAUSE : Glyph.PLAY_ONLY);
        tickProgress();
    }

    private final Runnable ticker = new Runnable() {
        @Override public void run() {
            tickProgress();
            if (NavState.mediaPlaying) handler.postDelayed(this, 1000);
        }
    };

    private void tickProgress() {
        long dur = NavState.mediaDuration, pos = NavState.mediaPosition;
        boolean show = NavState.mediaTitle != null && dur > 0 && pos >= 0;
        progressBox.setVisibility(show ? View.VISIBLE : View.INVISIBLE);
        if (!show) return;
        if (NavState.mediaPlaying) pos += SystemClock.elapsedRealtime() - NavState.mediaPositionAt;
        pos = Math.max(0, Math.min(dur, pos));
        progress.set(pos / (float) dur);
        timeNow.setText(mmss(pos));
        timeEnd.setText(mmss(dur));
        handler.removeCallbacks(ticker);
        if (NavState.mediaPlaying) handler.postDelayed(ticker, 1000);
    }

    private static String mmss(long ms) {
        long s = ms / 1000;
        return s / 60 + ":" + (s % 60 < 10 ? "0" : "") + s % 60;
    }

    // ------------------------------------------------------------ barra de baixo

    private View buildDock() {
        LinearLayout dock = new LinearLayout(a);
        dock.setOrientation(LinearLayout.HORIZONTAL);
        dock.setGravity(Gravity.CENTER_VERTICAL);
        dock.setBackgroundColor(DOCK);
        dock.setPadding(px(28), 0, px(28), 0);

        LinearLayout left = new LinearLayout(a);
        left.setOrientation(LinearLayout.VERTICAL);
        left.setClickable(true);
        left.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { host.speedTap(); }
        });
        left.setOnLongClickListener(host.sportLongPress());
        speed = text("--", 30, true, TEXT);
        speedUnit = text("km/h", 14, true, DIM);
        left.addView(inline(speed, speedUnit));
        gpsStatus = oneLine("", 12, false, FAINT);
        LinearLayout.LayoutParams gl = new LinearLayout.LayoutParams(-1, -2);
        gl.setMargins(0, px(5), 0, 0);
        left.addView(gpsStatus, gl);
        if (!portrait) dock.addView(left, new LinearLayout.LayoutParams(px(190), -2));

        LinearLayout apps = new LinearLayout(a);
        apps.setOrientation(LinearLayout.HORIZONTAL);
        apps.setGravity(Gravity.CENTER);
        for (int i = 0; i < Slots.ALL.length; i++) {
            apps.addView(dockItem(i), new LinearLayout.LayoutParams(0, px(72 + dockExtra()), 1f));
        }
        View sep = new View(a);
        sep.setBackgroundColor(0xFF2A2D32);
        LinearLayout.LayoutParams spl = new LinearLayout.LayoutParams(Math.max(1, px(1)), px(36));
        spl.setMargins(px(6), 0, px(6), 0);
        apps.addView(sep, spl);
        View all = dockAction(Glyph.APPS, "Apps");
        all.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { host.openApps(); }
        });
        apps.addView(all, new LinearLayout.LayoutParams(0, px(72 + dockExtra()), 1f));
        View vis = dockAction(Glyph.PALETTE, "Visual");
        vis.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { host.showVisual(); }
        });
        apps.addView(vis, new LinearLayout.LayoutParams(0, px(72 + dockExtra()), 1f));
        if (!portrait) dock.addView(apps, new LinearLayout.LayoutParams(0, -1, 1f));

        LinearLayout right = new LinearLayout(a);
        right.setOrientation(LinearLayout.VERTICAL);
        right.setGravity(Gravity.RIGHT);
        right.setClickable(true);
        right.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { host.openConsumption(); }
        });
        obdValue = text("--", 30, true, TEXT);
        obdUnit = text("km/L", 14, true, DIM);
        View ov = inline(obdValue, obdUnit);
        right.addView(ov, new LinearLayout.LayoutParams(-2, -2));
        obdSub = oneLine("", 12, false, FAINT);
        obdSub.setGravity(Gravity.RIGHT);
        LinearLayout.LayoutParams ol = new LinearLayout.LayoutParams(-1, -2);
        ol.setMargins(0, px(5), 0, 0);
        right.addView(obdSub, ol);
        View topLine = new View(a);
        topLine.setBackgroundColor(0x0DFFFFFF);
        FrameLayout wrap = new FrameLayout(a);
        if (portrait) {
            // Em pé: velocidade e consumo numa linha, os atalhos na linha de baixo.
            dock.setOrientation(LinearLayout.VERTICAL);
            dock.setPadding(px(28), px(14), px(28), px(10));
            LinearLayout nums = new LinearLayout(a);
            nums.setOrientation(LinearLayout.HORIZONTAL);
            nums.addView(left, new LinearLayout.LayoutParams(0, -2, 1f));
            nums.addView(right, new LinearLayout.LayoutParams(0, -2, 1f));
            dock.addView(nums, new LinearLayout.LayoutParams(-1, -2));
            LinearLayout.LayoutParams al = new LinearLayout.LayoutParams(-1, px(80 + dockExtra()));
            al.setMargins(0, px(6), 0, 0);
            dock.addView(apps, al);
            wrap.addView(dock, new FrameLayout.LayoutParams(-1, -2));
        } else {
            dock.addView(right, new LinearLayout.LayoutParams(px(190), -2));
            wrap.addView(dock, new FrameLayout.LayoutParams(-1, -1));
        }
        wrap.addView(topLine, new FrameLayout.LayoutParams(-1, Math.max(1, px(1)), Gravity.TOP));
        return wrap;
    }

    private View inline(TextView value, TextView unit) {
        LinearLayout l = new LinearLayout(a);
        l.setOrientation(LinearLayout.HORIZONTAL);
        l.setGravity(Gravity.BOTTOM);
        l.addView(value);
        LinearLayout.LayoutParams ul = new LinearLayout.LayoutParams(-2, -2);
        ul.setMargins(px(5), 0, 0, px(3));
        l.addView(unit, ul);
        return l;
    }

    /** Quanto a barra de atalhos cresce com o ajuste "Tamanho dos ícones" (dp). */
    private static float dockExtra() { return Ui.ic(36) - 36; }

    private Drawable dockPressed() {
        StateListDrawable s = new StateListDrawable();
        s.addState(new int[]{android.R.attr.state_pressed}, Ui.rect(0xFF1F2226, 0, 0, px(12)));
        s.addState(new int[]{}, Ui.rect(0x00000000, 0, 0, px(12)));
        return s;
    }

    private View dockItem(final int i) {
        final Slots.Slot slot = Slots.ALL[i];
        LinearLayout item = new LinearLayout(a);
        item.setOrientation(LinearLayout.VERTICAL);
        item.setGravity(Gravity.CENTER);
        item.setBackgroundDrawable(dockPressed());
        item.setClickable(true);
        item.setLongClickable(true);
        item.setContentDescription(slot.title);
        // Ícone de verdade do app do atalho; o desenhado só quando não há app.
        FrameLayout box = new FrameLayout(a);
        View g = new Glyph(a, slot.glyph, SOFT);
        box.addView(g, new FrameLayout.LayoutParams(px(Ui.ic(24)), px(Ui.ic(24)), Gravity.CENTER));
        ImageView icon = new ImageView(a);
        icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
        icon.setVisibility(View.GONE);
        box.addView(icon, new FrameLayout.LayoutParams(-1, -1));
        item.addView(box, new LinearLayout.LayoutParams(px(Ui.ic(36)), px(Ui.ic(36))));
        dockIcons[i] = icon;
        dockGlyphs[i] = g;
        TextView label = oneLine(slot.title, 11, false, DIM);
        label.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams ll = new LinearLayout.LayoutParams(-1, -2);
        ll.setMargins(px(2), px(5), px(2), 0);
        item.addView(label, ll);
        dockLabels[i] = label;
        item.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { host.openTile(i); }
        });
        item.setOnLongClickListener(new View.OnLongClickListener() {
            @Override public boolean onLongClick(View v) { host.pickApp(slot); return true; }
        });
        return item;
    }

    /** Atalho da barra de baixo: ícone e nome do app instalado (MainActivity.refreshTiles). */
    void setDockApp(int i, Drawable icon, String name, boolean missing) {
        if (dockIcons[i] == null) return;
        dockIcons[i].setImageDrawable(icon);
        dockIcons[i].setVisibility(icon != null ? View.VISIBLE : View.GONE);
        dockGlyphs[i].setVisibility(icon != null ? View.GONE : View.VISIBLE);
        dockLabels[i].setText(name);
        dockLabels[i].setTextColor(missing ? Ui.alpha(accent, 0.9f) : DIM);
        ((View) dockLabels[i].getParent()).setContentDescription(name);
    }

    /** Ícone de um app instalado (cópia própria: o mesmo ícone pode estar em dois lugares). */
    private Drawable appIcon(String pkg) {
        if (pkg == null) return null;
        try {
            Drawable d = a.getPackageManager().getApplicationIcon(pkg);
            Drawable.ConstantState cs = d.getConstantState();
            return cs != null ? cs.newDrawable(a.getResources()).mutate() : d;
        } catch (android.content.pm.PackageManager.NameNotFoundException | RuntimeException e) {
            return null;
        }
    }

    /** Ícone do Waze/Maps nos botões "Abrir no Waze" (troca quando muda o app de navegação). */
    private void setExtIcons() {
        String pkg = prefs.navApp() == Prefs.NAV_WAZE ? NavNotifications.WAZE : NavNotifications.MAPS;
        if (pkg.equals(extIconFor)) return;
        extIconFor = pkg;
        TextView[] chips = {extChip, sheetExt};
        for (TextView t : chips) {
            if (t == null) continue;
            Drawable d = appIcon(pkg);
            if (d != null) {
                d.setBounds(0, 0, px(22), px(22));
                t.setCompoundDrawables(d, null, null, null);
                t.setCompoundDrawablePadding(px(8));
            } else {
                t.setCompoundDrawables(null, null, null, null);
            }
        }
    }

    private View dockAction(int glyph, String text) {
        LinearLayout item = new LinearLayout(a);
        item.setOrientation(LinearLayout.VERTICAL);
        item.setGravity(Gravity.CENTER);
        item.setBackgroundDrawable(dockPressed());
        item.setClickable(true);
        item.setContentDescription(text);
        item.addView(new Glyph(a, glyph, SOFT), new LinearLayout.LayoutParams(px(Ui.ic(22)), px(Ui.ic(22))));
        TextView label = oneLine(text, 11, false, DIM);
        LinearLayout.LayoutParams ll = new LinearLayout.LayoutParams(-2, -2);
        ll.setMargins(0, px(8), 0, 0);
        item.addView(label, ll);
        return item;
    }

    private static int slot(String key) {
        for (int i = 0; i < Slots.ALL.length; i++) if (Slots.ALL[i].key.equals(key)) return i;
        return -1;
    }

    // ------------------------------------------------------------ ciclo de vida

    private final Runnable onNav = new Runnable() {
        @Override public void run() {
            refresh();
            map.invalidate(); // placa do limite da rua
        }
    };

    void attach() {
        NavState.addListener(onNav);
        if (NavState.hasFix()) map.setCar(NavState.lat, NavState.lon, NavState.bearing, NavState.speedKmh);
        refresh();
    }

    void detach() {
        NavState.removeListener(onNav);
        handler.removeCallbacksAndMessages(null);
    }

    /** Nova posição do GPS da tela inicial. */
    void onLocation(Location l) {
        float kmh = l.hasSpeed() ? l.getSpeed() * 3.6f : 0f;
        float brg = l.hasBearing() && kmh >= 5 ? l.getBearing() : Float.NaN;
        // Navegando, quem manda é o serviço (1 leitura por segundo); aqui só anima o carro.
        if (!NavState.navigating()) {
            NavState.lat = l.getLatitude();
            NavState.lon = l.getLongitude();
            NavState.speedKmh = kmh;
            NavState.accuracy = l.hasAccuracy() ? l.getAccuracy() : 0f;
            if (!Float.isNaN(brg)) NavState.bearing = brg;
            NavState.fixAt = System.currentTimeMillis();
        }
        map.setCar(l.getLatitude(), l.getLongitude(), Float.isNaN(brg) ? NavState.bearing : brg, kmh);
        // A prévia ficou esperando o GPS: calcula agora.
        if (waitingFix && NavState.dest != null && NavState.route == null && !NavState.navigating()) {
            waitingFix = false;
            String g = NavState.guidedBy; // mandado ao Waze/Maps antes do GPS responder
            preview(NavState.dest);
            NavState.guidedBy = g;
        }
    }

    private boolean waitingFix;

    // ------------------------------------------------------------ estado da navegação na tela

    void refresh() {
        Nav nav = NavState.nav;
        Route route = NavState.route;
        boolean navOn = nav != null;
        boolean ext = !navOn && route == null && NavState.extActive();
        String extName = prefs.navApp() == Prefs.NAV_WAZE ? "Waze" : "Maps";
        String guided = navOn ? NavState.guidedBy : null;
        // O Waze/Maps guiando: a instrução vem dele (sabe o caminho que ele escolheu).
        boolean guidedText = guided != null && NavState.extActive() && !nav.arrived;
        if (ext != extWasOn) {
            // Navegando pelo Waze/Maps aberto direto neles: o mapinha acompanha o carro.
            if (ext) {
                map.setFollow(true);
                if (map.zoom() < 16) map.zoomBy(16 - map.zoom());
            }
            extWasOn = ext;
        }

        if (route != drawnRoute) {
            map.setRoute(route);
            drawnRoute = route;
        }
        if (navOn != navWasOn) {
            map.setNavigating(navOn);
            if (navOn) {
                map.setFollow(true);
                if (map.zoom() < 16) map.zoomBy(16 - map.zoom());
            }
            navWasOn = navOn;
        }
        if (navOn) map.setRouteProgress(nav.along);

        banner.setVisibility(navOn || ext ? View.VISIBLE : View.GONE);
        searchPill.setVisibility(navOn || ext ? View.GONE : View.VISIBLE);
        navRow.setVisibility(navOn ? View.VISIBLE : View.GONE);
        sheet.setVisibility(!navOn && route != null ? View.VISIBLE : View.GONE);
        boolean listOpen = results.getVisibility() == View.VISIBLE;
        quickRow.setVisibility(!navOn && route == null && !listOpen ? View.VISIBLE : View.GONE);
        extChip.setText("Abrir no " + extName);
        setExtIcons();

        if (guidedText) {
            handler.removeCallbacks(onNav);
            handler.postDelayed(onNav, Math.max(1000, NavState.EXT_TIMEOUT - (System.currentTimeMillis() - NavState.extAt) + 500));
            bannerIcon.setImageBitmap(NavState.extIcon);
            bannerIcon.setVisibility(NavState.extIcon != null ? View.VISIBLE : View.GONE);
            bannerArrow.setArrow(Route.ARROW_STRAIGHT);
            bannerArrow.setVisibility(NavState.extIcon != null ? View.GONE : View.VISIBLE);
            bannerDist.setText(NavState.extTitle != null ? NavState.extTitle : guidedName(guided));
            bannerText.setText(NavState.extText != null ? NavState.extText : "");
            bannerEta.setText(nav.next < 0 ? Geo.fmtDuration(nav.route.duration) + "  ·  " + Geo.fmtDistance(nav.route.distance)
                    : "Chegada " + hhmm(nav.etaMillis(System.currentTimeMillis()))
                    + "  ·  " + Geo.fmtDuration(nav.remainingS) + "  ·  " + Geo.fmtDistance(nav.remainingM));
            bannerFrom.setText("pelo " + guidedName(guided));
        } else if (navOn) {
            if (nav.arrived) {
                bannerArrow.setArrow(Route.ARROW_ARRIVE);
                bannerDist.setText("Você chegou");
                bannerText.setText(nav.destName);
                bannerEta.setText("");
                bannerFrom.setText("");
            } else if (nav.next < 0) {
                // Iniciou e o GPS ainda não respondeu.
                bannerArrow.setArrow(Route.ARROW_STRAIGHT);
                bannerDist.setText("");
                bannerText.setText(NavState.status != null ? NavState.status : "Esperando o sinal do GPS…");
                bannerEta.setText(Geo.fmtDuration(nav.route.duration) + "  ·  " + Geo.fmtDistance(nav.route.distance));
                bannerFrom.setText(nav.destName);
            } else {
                Route.Step st = nav.route.steps.get(nav.next);
                bannerArrow.setArrow(st.arrow());
                bannerDist.setText(nav.next < 0 ? "" : Geo.fmtDistance(nav.toNext));
                String road = st.isArrive() ? "" : st.onRoad();
                bannerText.setText(NavState.status != null ? NavState.status
                        : st.action() + (road.isEmpty() ? "" : " " + road));
                bannerEta.setText("Chegada " + hhmm(nav.etaMillis(System.currentTimeMillis()))
                        + "  ·  " + Geo.fmtDuration(nav.remainingS) + "  ·  " + Geo.fmtDistance(nav.remainingM));
                bannerFrom.setText(guided != null ? "pelo " + guidedName(guided) : nav.destName);
            }
            bannerArrow.setVisibility(View.VISIBLE);
            bannerIcon.setVisibility(View.GONE);
        } else if (ext) {
            // Some sozinho se o Waze/Maps parar de atualizar (sem precisar de outro aviso).
            handler.removeCallbacks(onNav);
            handler.postDelayed(onNav, Math.max(1000, NavState.EXT_TIMEOUT - (System.currentTimeMillis() - NavState.extAt) + 500));
            boolean waze = NavNotifications.WAZE.equals(NavState.extPkg);
            bannerIcon.setImageBitmap(NavState.extIcon);
            bannerIcon.setVisibility(NavState.extIcon != null ? View.VISIBLE : View.GONE);
            bannerArrow.setArrow(Route.ARROW_STRAIGHT);
            bannerArrow.setVisibility(NavState.extIcon != null ? View.GONE : View.VISIBLE);
            bannerDist.setText(NavState.extTitle != null ? NavState.extTitle : (waze ? "Waze" : "Google Maps"));
            bannerText.setText(NavState.extText != null ? NavState.extText : "");
            bannerEta.setText(waze ? "Navegando pelo Waze" : "Navegando pelo Google Maps");
            bannerFrom.setText("toque para abrir");
        }

        if (!navOn && route == null && NavState.dest != null) {
            // Ainda calculando a prévia (ou deu erro): mostra na folha.
            sheet.setVisibility(View.VISIBLE);
            quickRow.setVisibility(View.GONE);
        }
        java.util.List<Route> opts = !navOn && route != null && NavState.options != null
                && NavState.options.size() > 1 ? NavState.options : null;
        if (opts != shownOptions || (opts != null && route != shownPick)) {
            shownOptions = opts;
            shownPick = route;
            fillOptions(opts, route);
            java.util.List<Route> others = null;
            if (opts != null) {
                others = new java.util.ArrayList<>(opts);
                others.remove(route);
            }
            map.setAlternatives(others);
        }
        if (sheet.getVisibility() == View.VISIBLE && NavState.dest != null) {
            sheetTitle.setText(NavState.dest.name);
            if (route != null) {
                long eta = System.currentTimeMillis() + Math.round(route.duration * 1000);
                sheetSub.setText(Geo.fmtDuration(route.duration) + "  ·  " + Geo.fmtDistance(route.distance)
                        + "  ·  chegada " + hhmm(eta));
            } else {
                sheetSub.setText(NavState.status != null ? NavState.status : "Calculando rota…");
            }
            sheetStart.setEnabled(route != null);
            sheetStart.setAlpha(route != null ? 1f : 0.4f);
            sheetExt.setText(extName);
        }
        String st = NavState.status;
        boolean pill = st != null && !navOn && NavState.dest == null;
        statusPill.setText(pill ? st : "");
        statusPill.setVisibility(pill ? View.VISIBLE : View.GONE);
        refreshMedia();
    }

    /** Os caminhos da prévia, lado a lado: tempo, km e por onde vai. O escolhido fica destacado. */
    private void fillOptions(java.util.List<Route> opts, Route pick) {
        sheetOptions.removeAllViews();
        sheetOptions.setVisibility(opts == null ? View.GONE : View.VISIBLE);
        if (opts == null) return;
        double fastest = opts.get(0).duration;
        for (int i = 0; i < opts.size(); i++) {
            final Route r = opts.get(i);
            boolean on = r == pick;
            LinearLayout box = new LinearLayout(a);
            box.setOrientation(LinearLayout.VERTICAL);
            box.setPadding(px(12), px(8), px(10), px(9));
            StateListDrawable bg = new StateListDrawable();
            bg.addState(new int[]{android.R.attr.state_pressed}, Ui.rect(CHIP_ON, 0, 0, px(10)));
            bg.addState(new int[]{}, on ? Ui.rect(Ui.alpha(accent, 0.22f), accent, px(2), px(10)) : Ui.rect(CHIP, 0, 0, px(10)));
            box.setBackgroundDrawable(bg);
            box.setClickable(true);
            String extra = i == 0 ? "mais rápida" : "+" + Geo.fmtDuration(Math.max(60, r.duration - fastest));
            box.addView(oneLine(Geo.fmtDuration(r.duration), 16, true, on ? TEXT : SOFT));
            box.addView(oneLine(Geo.fmtDistance(r.distance) + " · " + extra, 12, false, DIM));
            String via = r.via(i == 0 ? (opts.size() > 1 ? opts.get(1) : null) : opts.get(0));
            if (!via.isEmpty()) box.addView(oneLine("via " + via, 12, false, DIM));
            box.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    if (NavState.navigating() || NavState.route == r) return;
                    NavState.route = r;
                    NavState.changed();
                }
            });
            LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(0, -2, 1f);
            if (i > 0) bl.setMargins(px(8), 0, 0, 0);
            sheetOptions.addView(box, bl);
        }
    }

    private String hhmm(long t) {
        boolean is24 = android.text.format.DateFormat.is24HourFormat(a);
        return new SimpleDateFormat(is24 ? "HH:mm" : "h:mm", Ui.PT_BR).format(new Date(t));
    }

    // ------------------------------------------------------------ busca, postos e rota

    private double[] position() {
        if (NavState.hasFix()) return new double[]{NavState.lat, NavState.lon};
        if (map.hasCar()) return new double[]{map.carLat(), map.carLon()};
        return null;
    }

    private void showSearch(final String saveKey) {
        final EditText e = new EditText(a);
        e.setSingleLine(true);
        e.setHint(saveKey == null ? "Endereço, lugar, ou link do Maps/Waze" : "Endereço completo (rua, número, cidade)");
        e.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        e.setTextSize(TypedValue.COMPLEX_UNIT_DIP, Ui.t(20) * k);
        FrameLayout box = new FrameLayout(a);
        box.setPadding(px(24), px(8), px(24), 0);
        box.addView(e);
        String title = saveKey == null ? "Para onde?" : "Endereço de " + ("home".equals(saveKey) ? "Casa" : "Trabalho");
        final AlertDialog d = new AlertDialog.Builder(a, AlertDialog.THEME_DEVICE_DEFAULT_DARK)
                .setTitle(title)
                .setMessage(saveKey == null ? "Não achou? Segure o dedo no mapa, no lugar do destino. "
                        + "Ou, no Maps ou no Waze, toque em Compartilhar e escolha " + Car.NAME + "." : null)
                .setView(box)
                .setPositiveButton("Buscar", null)
                .setNegativeButton("Cancelar", null)
                .create();
        final boolean[] sent = {false};
        final Runnable go = new Runnable() {
            @Override public void run() {
                String q = e.getText().toString().trim();
                if (q.length() < 2 || sent[0]) return; // Enter chega duas vezes (aperta e solta)
                sent[0] = true;
                d.dismiss();
                search(q, saveKey);
            }
        };
        e.setOnEditorActionListener(new TextView.OnEditorActionListener() {
            @Override public boolean onEditorAction(TextView v, int actionId, KeyEvent ev) {
                go.run();
                return true;
            }
        });
        d.setOnShowListener(new DialogInterface.OnShowListener() {
            @Override public void onShow(DialogInterface di) {
                d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) { go.run(); }
                });
            }
        });
        if (d.getWindow() != null) {
            d.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE);
        }
        d.show();
        e.requestFocus();
    }

    /** Texto compartilhado pelo Maps/Waze (ShareActivity) ou um link colado na busca. */
    void openShared(String text) {
        if (text == null || text.trim().isEmpty()) return;
        String t = text.trim();
        Links.Shared sh = Links.parse(t);
        // Viagem compartilhada pelo Waze/Maps: ele já navega; o painel só desenha o trajeto.
        followPkg = sh != null && sh.driving
                ? (sh.url != null && sh.url.toLowerCase(java.util.Locale.ROOT).contains("waze") ? NavNotifications.WAZE : NavNotifications.MAPS)
                : null;
        if (sh == null) {
            // Só texto (nome e endereço em linhas, sem link): busca tudo numa linha e, se não
            // achar, mostra o que chegou do app.
            received = new Links.Shared();
            received.raw = t;
            t = t.replaceAll("\\s*\\n\\s*", ", ");
        }
        search(t, null);
    }

    private void search(final String q, final String saveKey) {
        final Links.Shared sh = Links.parse(q);
        if (sh != null) {
            openLink(sh, saveKey);
            return;
        }
        double[] p = position();
        if (p == null) p = prefs.lastLocation();
        openResults("Buscando \"" + q + "\"…");
        NavClient.search(q, p[0], p[1], new NavClient.Callback<List<Places.Place>>() {
            @Override public void done(List<Places.Place> list, String error) {
                if (results.getVisibility() != View.VISIBLE) return; // fechou antes
                Links.Shared got = received;
                received = null;
                String fp = followPkg;
                followPkg = null;
                if (list == null || list.isEmpty()) {
                    resultsTitle.setText(error);
                    if (saveKey == null) addOtherWays(q, true);
                    showReceived(got);
                    return;
                }
                Places.Place best = list.get(0);
                if (saveKey == null && fp != null && (Double.isNaN(best.distance) || best.distance < 150000)) {
                    followPkg = fp;
                    choose(best, null); // viagem do Waze: segue o destino sem pedir para escolher
                    return;
                }
                resultsTitle.setText(saveKey == null ? "Resultados" : "Escolha o endereço para salvar");
                showList(list, saveKey);
                if (saveKey == null) addOtherWays(q, false);
            }
        });
    }

    /** Link ou coordenadas: vai direto ao ponto; link curto do Google: abre primeiro. */
    private void openLink(final Links.Shared sh, final String saveKey) {
        if (sh.hasPoint()) {
            String name = sh.name != null ? sh.name : "Local compartilhado";
            choose(new Places.Place(name, sh.text == null || sh.text.equals(name) ? "" : sh.text, sh.lat, sh.lon), saveKey);
            return;
        }
        if (sh.driving && sh.text != null) {
            if (saveKey == null) {
                searchTrip(sh); // o link é da viagem, não do lugar: o destino vem do texto
                return;
            }
            received = sh;
            search(sh.text, saveKey);
            return;
        }
        if (Links.canOpen(sh.url)) {
            // Link sem coordenadas (link curto do Google, lugar do Waze): abre e procura o ponto.
            openResults("Abrindo o link…");
            NavClient.expand(sh.url, new NavClient.Callback<Links.Shared>() {
                @Override public void done(Links.Shared got, String error) {
                    if (results.getVisibility() != View.VISIBLE) return;
                    if (got != null) {
                        if (sh.name != null) got.name = sh.name;
                        got.text = sh.text;
                        openLink(got, saveKey);
                    } else if (sh.text != null) {
                        received = sh; // se a busca também não achar, mostra o que chegou
                        search(sh.text, saveKey); // o endereço que veio junto com o link
                    } else {
                        resultsTitle.setText("O link não trouxe o lugar (" + error + ")");
                        showReceived(sh);
                    }
                }
            });
            return;
        }
        if (sh.text != null) {
            received = sh;
            search(sh.text, saveKey);
            return;
        }
        openResults("Esse link não traz um lugar. Tente o endereço ou segure o dedo no mapa");
        showReceived(sh);
    }

    /**
     * Viagem compartilhada pelo Waze/Maps: acha o destino perto do carro (a chegada que o app
     * disse limita a distância). Se o mapa aberto não tem o endereço, não chuta um lugar longe:
     * avisa e deixa as setas do Waze no painel.
     */
    private void searchTrip(final Links.Shared sh) {
        double[] p = position();
        if (p == null) p = prefs.lastLocation();
        final String fp = followPkg;
        final String dest = sh.name != null ? sh.name : sh.text;
        openResults("Procurando \"" + dest + "\" perto de você…");
        NavClient.searchNear(Places.tripQueries(dest, sh.addr), p[0], p[1], tripRadius(sh.arriveMin),
                new NavClient.Callback<List<Places.Place>>() {
                    @Override public void done(List<Places.Place> list, String error) {
                        if (results.getVisibility() != View.VISIBLE) return;
                        followPkg = null;
                        if (list != null && !list.isEmpty()) {
                            Places.Place best = list.get(0);
                            Places.Place p = new Places.Place(dest, best.name.equals(dest) ? best.detail
                                    : best.name + (best.detail.isEmpty() ? "" : ", " + best.detail), best.lat, best.lon);
                            followPkg = fp;
                            choose(p, null);
                            return;
                        }
                        tripNotOnMap(sh, fp, error);
                    }
                });
    }

    /** Até onde o destino pode estar, pela hora de chegada que o app disse. */
    static double tripRadius(int arriveMin) {
        java.util.Calendar c = java.util.Calendar.getInstance();
        return Links.tripRadius(arriveMin, c.get(java.util.Calendar.HOUR_OF_DAY) * 60 + c.get(java.util.Calendar.MINUTE));
    }

    private void tripNotOnMap(final Links.Shared sh, final String pkg, String error) {
        final boolean waze = !NavNotifications.MAPS.equals(pkg);
        final String app = waze ? "Waze" : "Google Maps";
        String dest = sh.name != null ? sh.name : sh.text;
        resultsTitle.setText(error != null ? error : "O " + app + " está levando você até " + dest);
        LinearLayout row = new LinearLayout(a);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setPadding(px(18), px(12), px(16), px(12));
        row.setBackgroundDrawable(dockPressed());
        row.setClickable(true);
        row.addView(oneLine("Continuar pelo " + app, 16, true, TEXT));
        row.addView(text(error != null ? "Sem internet agora, então o trajeto fica só no " + app + "."
                : "Esse endereço ainda não está no mapa do painel (rua nova ou comércio pequeno), então "
                + "o trajeto fica só no " + app + ". As setas dele aparecem aqui em cima. Para ver o caminho "
                + "no mapa, segure o dedo no lugar do destino.", 13, false, DIM));
        row.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                closeResults();
                openApp(waze ? NavNotifications.WAZE : NavNotifications.MAPS);
            }
        });
        resultsList.addView(row, new LinearLayout.LayoutParams(-1, -2));
        Links.Shared raw = new Links.Shared();
        raw.raw = sh.raw;
        raw.driving = true;
        showReceived(raw);
    }

    /** Texto compartilhado que não deu lugar: aparece na lista (para saber o formato do app). */
    private Links.Shared received;

    private String versionName() {
        try {
            return a.getPackageManager().getPackageInfo(a.getPackageName(), 0).versionName;
        } catch (Exception e) {
            return "?";
        }
    }

    private void showReceived(final Links.Shared sh) {
        if (sh == null || sh.raw == null) return;
        final boolean waze = sh.url != null && sh.url.toLowerCase(java.util.Locale.ROOT).contains("waze.com");
        if (!sh.driving && sh.url != null && sh.url.toLowerCase(java.util.Locale.ROOT).startsWith("http")) {
            // O lugar do Waze às vezes vem só com o código dele: navega por lá mesmo.
            LinearLayout row = new LinearLayout(a);
            row.setOrientation(LinearLayout.VERTICAL);
            row.setPadding(px(18), px(12), px(16), px(12));
            row.setBackgroundDrawable(dockPressed());
            row.setClickable(true);
            row.addView(oneLine("Ir pelo " + (waze ? "Waze" : "app") + " até este lugar", 16, true, TEXT));
            row.addView(text("O link não traz as coordenadas, então o trajeto fica só no "
                    + (waze ? "Waze" : "app") + ". As instruções aparecem aqui no painel.", 13, false, DIM));
            row.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    try {
                        Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse(sh.url));
                        if (waze && installed(NavNotifications.WAZE)) i.setPackage(NavNotifications.WAZE);
                        a.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                        closeResults();
                    } catch (ActivityNotFoundException e) {
                        Toast.makeText(a, "Nenhum app abre esse link", Toast.LENGTH_LONG).show();
                    }
                }
            });
            resultsList.addView(row, new LinearLayout.LayoutParams(-1, -2));
        }
        TextView t = text("Recebido do app (launcher " + versionName() + "): " + sh.raw, 12, false, FAINT);
        t.setMaxLines(6);
        t.setEllipsize(TextUtils.TruncateAt.END);
        t.setTextIsSelectable(true);
        t.setPadding(px(18), px(8), px(18), px(10));
        resultsList.addView(t, new LinearLayout.LayoutParams(-1, -2));
    }

    /** Escolheu um lugar: salva como Casa/Trabalho ou mostra a rota. */
    private void choose(Places.Place p, String saveKey) {
        if (saveKey != null) {
            String label = "home".equals(saveKey) ? "Casa" : "Trabalho";
            prefs.setPlace(saveKey, p);
            Toast.makeText(a, "Salvo como " + label + ". Segure o botão para trocar.", Toast.LENGTH_LONG).show();
            preview(new Places.Place(label, p.name, p.lat, p.lon));
        } else if (followPkg != null) {
            String pkg = followPkg;
            followPkg = null;
            Toast.makeText(a, "Trajeto do " + guidedName(pkg) + " no painel: " + p.name, Toast.LENGTH_LONG).show();
            followAlong(p, pkg);
        } else {
            preview(p);
        }
    }

    /** O destino veio de uma viagem compartilhada pelo Waze/Maps: segue junto, sem mandar de novo. */
    private String followPkg;

    /** Segurou o dedo no mapa: rota até esse ponto, com o nome da rua quando der. */
    private void pointOnMap(final double lat, final double lon) {
        if (NavState.navigating() && !NavState.arrived) {
            Toast.makeText(a, "Encerre a navegação atual para escolher outro ponto", Toast.LENGTH_SHORT).show();
            return;
        }
        Toast.makeText(a, "Ponto marcado. Calculando a rota…", Toast.LENGTH_SHORT).show();
        NavClient.reverse(lat, lon, new NavClient.Callback<Places.Place>() {
            @Override public void done(Places.Place near, String error) {
                if (NavState.navigating() && !NavState.arrived) return;
                // O mais próximo pode ser um lugar vizinho: fica como referência, não como nome.
                String name = near == null ? "Ponto no mapa" : "Perto de " + near.name;
                preview(new Places.Place(name, near == null ? "" : near.detail, lat, lon));
            }
        });
    }

    /**
     * O mapa aberto não tem todo comércio (a oficina do bairro costuma estar só no Google e no
     * Waze): oferece procurar lá e as outras formas de chegar no lugar.
     */
    private void addOtherWays(final String q, boolean empty) {
        final boolean waze = prefs.navApp() == Prefs.NAV_WAZE;
        LinearLayout row = new LinearLayout(a);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(px(14), px(12), px(16), px(12));
        row.setBackgroundDrawable(dockPressed());
        row.setClickable(true);
        FrameLayout ic = new FrameLayout(a);
        ic.setBackgroundDrawable(Ui.rect(CHIP, 0, 0, px(13)));
        ic.addView(new Glyph(a, Glyph.SEARCH, TEXT), new FrameLayout.LayoutParams(px(14), px(14), Gravity.CENTER));
        row.addView(ic, new LinearLayout.LayoutParams(px(26), px(26)));
        LinearLayout col = new LinearLayout(a);
        col.setOrientation(LinearLayout.VERTICAL);
        col.addView(oneLine((empty ? "Procurar" : "Não é nenhum desses? Procurar") + " no " + (waze ? "Waze" : "Google Maps"), 16, true, TEXT));
        TextView dt = text("Comércio pequeno costuma estar só lá. Achou? Toque em Compartilhar → Rota no " + Car.NAME + " "
                + "para ver o trajeto aqui também. Ou segure o dedo no mapa, no lugar do destino.", 13, false, DIM);
        LinearLayout.LayoutParams dl = new LinearLayout.LayoutParams(-1, -2);
        dl.setMargins(0, px(3), 0, 0);
        col.addView(dt, dl);
        LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(0, -2, 1f);
        cl.setMargins(px(12), 0, 0, 0);
        row.addView(col, cl);
        row.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { searchElsewhere(q, waze); }
        });
        resultsList.addView(row, new LinearLayout.LayoutParams(-1, -2));
    }

    /** Abre a busca do Waze ou do Google Maps com o mesmo texto (o painel espelha a navegação deles). */
    private void searchElsewhere(String q, boolean waze) {
        double[] p = position();
        if (p == null) p = prefs.lastLocation();
        Intent i;
        try {
            String enc = enc(q);
            if (waze) {
                i = waze("q=" + enc);
            } else {
                i = new Intent(Intent.ACTION_VIEW, Uri.parse("geo:" + p[0] + "," + p[1] + "?q=" + enc));
                if (installed(NavNotifications.MAPS)) i.setPackage(NavNotifications.MAPS);
            }
            a.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            closeResults();
        } catch (ActivityNotFoundException e) {
            Toast.makeText(a, (waze ? "Waze" : "Google Maps") + " não está instalado", Toast.LENGTH_LONG).show();
        }
    }

    private void findFuel() {
        final double[] p = position();
        if (p == null) {
            Toast.makeText(a, "Esperando o sinal do GPS para achar postos por perto", Toast.LENGTH_LONG).show();
            return;
        }
        openResults("Procurando postos…");
        NavClient.fuel(p[0], p[1], new NavClient.Callback<List<Places.Place>>() {
            @Override public void done(List<Places.Place> list, String error) {
                if (results.getVisibility() != View.VISIBLE) return;
                if (list == null || list.isEmpty()) {
                    resultsTitle.setText(error);
                    return;
                }
                resultsTitle.setText("Postos perto de você");
                showList(list, null);
            }
        });
    }

    private void openResults(String title) {
        resultsList.removeAllViews();
        resultsTitle.setText(title);
        results.setVisibility(View.VISIBLE);
        quickRow.setVisibility(View.GONE);
        shown = null;
        map.setPins(null);
    }

    private void closeResults() {
        followPkg = null;
        results.setVisibility(View.GONE);
        shown = null;
        map.setPins(null);
        refresh();
    }

    private void showList(final List<Places.Place> list, final String saveKey) {
        resultsList.removeAllViews();
        shown = list;
        // Os pinos ficam à direita da lista de resultados.
        map.setPins(list, new int[]{px(436), px(64), px(60), px(16)});
        for (int i = 0; i < list.size(); i++) {
            final Places.Place p = list.get(i);
            LinearLayout row = new LinearLayout(a);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(px(14), px(10), px(16), px(10));
            row.setBackgroundDrawable(dockPressed());
            row.setClickable(true);
            TextView n = text(String.valueOf(i + 1), 13, true, 0xFF0B0C0E);
            n.setGravity(Gravity.CENTER);
            n.setBackgroundDrawable(Ui.rect(0xFFFFB13B, 0, 0, px(13)));
            row.addView(n, new LinearLayout.LayoutParams(px(26), px(26)));
            LinearLayout col = new LinearLayout(a);
            col.setOrientation(LinearLayout.VERTICAL);
            col.addView(oneLine(p.name, 16, true, TEXT));
            if (p.detail != null && !p.detail.isEmpty()) {
                TextView dt = oneLine(p.detail, 13, false, DIM);
                LinearLayout.LayoutParams dl = new LinearLayout.LayoutParams(-1, -2);
                dl.setMargins(0, px(3), 0, 0);
                col.addView(dt, dl);
            }
            LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(0, -2, 1f);
            cl.setMargins(px(12), 0, px(10), 0);
            row.addView(col, cl);
            if (!Double.isNaN(p.distance)) row.addView(text(Geo.fmtDistance(p.distance), 13, false, DIM));
            row.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { choose(p, saveKey); }
            });
            resultsList.addView(row, new LinearLayout.LayoutParams(-1, -2));
        }
    }

    /** Calcula a rota até o lugar e mostra a prévia (Iniciar / Waze / cancelar). */
    void preview(final Places.Place p) {
        // Escolher outro destino troca o atual (antes só avisava "Encerre a navegação atual" num
        // aviso rápido, e parecia que nada acontecia: ex. um trajeto calado seguindo o Waze).
        if (NavState.navigating()) NavService.stop(a);
        results.setVisibility(View.GONE);
        shown = null;
        map.setPins(null);
        double[] from = position();
        NavState.guidedBy = null; // destino novo: ainda não foi mandado ao Waze/Maps
        NavState.dest = p;
        NavState.route = null;
        NavState.options = null;
        NavState.nav = null;
        NavState.arrived = false;
        waitingFix = from == null;
        if (from == null) {
            NavState.status = "Esperando o GPS para calcular · ou mande para o " + (prefs.navApp() == Prefs.NAV_WAZE ? "Waze" : "Maps");
            NavState.changed();
            return;
        }
        NavState.status = "Calculando rota…";
        NavState.changed();
        float brg = NavState.speedKmh >= 5 ? NavState.bearing : Float.NaN;
        NavClient.routes(from[0], from[1], p.lat, p.lon, brg, true, new NavClient.Callback<java.util.List<Route>>() {
            @Override public void done(java.util.List<Route> list, String error) {
                if (NavState.dest != p || NavState.nav != null) return;
                Route r = list == null ? null : list.get(0);
                NavState.options = list;
                NavState.route = r;
                NavState.status = r == null ? error : null;
                NavState.changed();
                if (r != null && NavState.guidedBy != null) {
                    startNav(); // já foi mandado ao Waze/Maps: segue o trajeto calado
                } else if (r != null) {
                    refresh();
                    // Livre: embaixo da busca e acima da folha "Iniciar".
                    map.showRoutes(list, new int[]{0, px(80), px(60), px(list.size() > 1 ? 255 : 175)});
                }
            }
        });
    }

    private void startNav() {
        Route r = NavState.route;
        Places.Place d = NavState.dest;
        if (r == null || d == null) return;
        NavState.nav = new Nav(r, d.name);
        NavState.arrived = false;
        NavState.status = null;
        NavService.start(a);
        NavState.changed();
    }

    private void endNav() {
        NavService.stop(a);
        map.setRoute(null);
        drawnRoute = null;
        refresh();
    }

    private static String guidedName(String pkg) {
        return NavNotifications.WAZE.equals(pkg) ? "Waze" : "Google Maps";
    }

    /**
     * O Waze/Maps guia (com a voz deles) e o cartão continua mostrando o trajeto até o mesmo
     * destino, calado: o carro andando na linha, chegada e distância. Se o carro for por outro
     * caminho, a linha se refaz por onde ele está.
     */
    private void followAlong(Places.Place p, String pkg) {
        if (NavState.navigating()) {
            NavState.guidedBy = pkg; // já navegava aqui: só passa a voz para o outro app
            NavState.changed();
            return;
        }
        if (NavState.route != null && NavState.dest == p) {
            NavState.guidedBy = pkg;
            startNav();
            return;
        }
        preview(p); // calcula a rota e começa sozinho quando ela chegar (guidedBy)
        NavState.guidedBy = pkg;
    }

    /** Manda o destino para o Waze ou o Google Maps; o mapinha daqui continua com o trajeto. */
    private void handOff(Places.Place p) {
        boolean waze = prefs.navApp() == Prefs.NAV_WAZE;
        Intent i;
        if (waze) {
            i = waze(String.format(java.util.Locale.US, "ll=%.6f,%.6f&navigate=yes&zoom=17", p.lat, p.lon));
        } else {
            i = new Intent(Intent.ACTION_VIEW, Uri.parse("google.navigation:q=" + p.lat + "," + p.lon));
            if (installed(NavNotifications.MAPS)) i.setPackage(NavNotifications.MAPS);
            else i = new Intent(Intent.ACTION_VIEW, Uri.parse("geo:" + p.lat + "," + p.lon + "?q=" + p.lat + "," + p.lon));
        }
        try {
            a.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (ActivityNotFoundException e) {
            Toast.makeText(a, (waze ? "Waze" : "Google Maps") + " não está instalado", Toast.LENGTH_LONG).show();
            return;
        }
        String pkg = waze ? NavNotifications.WAZE : NavNotifications.MAPS;
        if (waze) Toast.makeText(a, "Destino enviado ao Waze. Se ele mostrar a rota parada, toque em Ir.", Toast.LENGTH_LONG).show();
        followAlong(p, pkg);
        resendIfIgnored(i, p, pkg);
    }

    /**
     * O Waze aberto "do zero" às vezes mostra só o mapa e esquece o destino do link. Com o acesso
     * a notificações dá para saber se ele começou a navegar: se em 10 s não começou, manda o
     * destino de novo (uma vez), já com o Waze aberto.
     */
    private void resendIfIgnored(final Intent i, final Places.Place p, final String pkg) {
        if (!NavState.listenerConnected) return;
        handler.postDelayed(new Runnable() {
            @Override public void run() {
                if (NavState.dest != p || !pkg.equals(NavState.guidedBy)) return; // encerrou ou trocou
                if (NavState.extActive() && pkg.equals(NavState.extPkg)) return; // já está navegando
                try {
                    a.startActivity(new Intent(i).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                } catch (ActivityNotFoundException ignored) {
                }
            }
        }, 10000);
    }

    /**
     * Link para o Waze. O "waze://" é o que todo Waze instalado abre; o "https://waze.com/ul" nem
     * sempre abre o app direto (nesta central não abriu), então fica só para quando não há Waze.
     */
    private Intent waze(String query) {
        // Formato oficial do Waze (https://waze.com/ul), entregue direto ao app; "waze://" se essa
        // versão do Waze não aceitar o https; o https solto (navegador) se não há Waze.
        Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse("https://waze.com/ul?" + query));
        i.setPackage(NavNotifications.WAZE);
        if (i.resolveActivity(a.getPackageManager()) != null) return i;
        i = new Intent(Intent.ACTION_VIEW, Uri.parse("waze://?" + query));
        i.setPackage(NavNotifications.WAZE);
        if (i.resolveActivity(a.getPackageManager()) != null) return i;
        return new Intent(Intent.ACTION_VIEW, Uri.parse("https://waze.com/ul?" + query));
    }

    /** Texto para link: espaço vira %20 (o Waze não entende o "+" do URLEncoder). */
    private static String enc(String s) {
        try {
            return java.net.URLEncoder.encode(s, "UTF-8").replace("+", "%20");
        } catch (java.io.UnsupportedEncodingException e) {
            return s;
        }
    }

    private boolean installed(String pkg) {
        try {
            a.getPackageManager().getPackageInfo(pkg, 0);
            return true;
        } catch (android.content.pm.PackageManager.NameNotFoundException e) {
            return false;
        }
    }

    private void openApp(String pkg) {
        if (pkg == null) return;
        Intent i = a.getPackageManager().getLaunchIntentForPackage(pkg);
        if (i != null) a.startActivity(i);
    }

    // ------------------------------------------------------------ peças desenhadas

    /** Moldura com cantos arredondados que corta o que está dentro (mapa, imagem). */
    static final class RoundFrame extends FrameLayout {
        private final float radius;
        private final Path clip = new Path();
        private final RectF rect = new RectF();
        private final Paint border = new Paint(Paint.ANTI_ALIAS_FLAG);
        boolean blockSwipe;

        RoundFrame(Context c, float radius, int fill) {
            super(c);
            this.radius = radius;
            setBackgroundDrawable(Ui.rect(fill, 0, 0, Math.round(radius)));
            border.setStyle(Paint.Style.STROKE);
            border.setStrokeWidth(Math.max(1f, c.getResources().getDisplayMetrics().density * 0.75f));
            border.setColor(0x0DFFFFFF);
            setWillNotDraw(false);
        }

        @Override
        protected void onSizeChanged(int w, int h, int ow, int oh) {
            super.onSizeChanged(w, h, ow, oh);
            rect.set(0, 0, w, h);
            clip.reset();
            clip.addRoundRect(rect, radius, radius, Path.Direction.CW);
        }

        @Override
        public boolean onInterceptTouchEvent(android.view.MotionEvent e) {
            if (blockSwipe && e.getActionMasked() == android.view.MotionEvent.ACTION_DOWN && getParent() != null) {
                getParent().requestDisallowInterceptTouchEvent(true);
            }
            return false;
        }

        @Override
        protected void dispatchDraw(Canvas c) {
            int save = c.save();
            c.clipPath(clip);
            super.dispatchDraw(c);
            c.restoreToCount(save);
            float h = border.getStrokeWidth() / 2f;
            c.drawRoundRect(new RectF(h, h, getWidth() - h, getHeight() - h), radius, radius, border);
        }
    }

    /** Barra fina de progresso da música. */
    static final class Progress extends View {
        private float f;
        private final Paint track = new Paint(Paint.ANTI_ALIAS_FLAG), bar = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF();

        Progress(Context c) {
            super(c);
            track.setColor(0xFF2E3136);
            bar.setColor(TEXT);
        }

        void set(float v) {
            f = Math.max(0, Math.min(1, v));
            invalidate();
        }

        @Override
        protected void onDraw(Canvas c) {
            float h = getHeight(), rad = h / 2f;
            r.set(0, 0, getWidth(), h);
            c.drawRoundRect(r, rad, rad, track);
            r.set(0, 0, getWidth() * f, h);
            c.drawRoundRect(r, rad, rad, bar);
        }
    }

    /** Ícone do Glyph como Drawable (para ficar ao lado do texto). */
    static final class GlyphDrawable extends Drawable {
        private final Glyph g;
        private final int size;

        GlyphDrawable(Context c, int kind, int color, int size) {
            g = new Glyph(c, kind, color);
            this.size = size;
            g.layout(0, 0, size, size);
            setBounds(0, 0, size, size);
        }

        @Override public void draw(Canvas c) {
            c.save();
            c.translate(getBounds().left, getBounds().top);
            g.draw(c);
            c.restore();
        }

        @Override public int getIntrinsicWidth() { return size; }
        @Override public int getIntrinsicHeight() { return size; }
        @Override public void setAlpha(int alpha) {}
        @Override public void setColorFilter(android.graphics.ColorFilter cf) {}
        @Override public int getOpacity() { return android.graphics.PixelFormat.TRANSLUCENT; }
    }
}
