package br.com.gaautoeletrica.c4launcher;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.widget.TextView;

/** Cores, fontes e utilitários visuais compartilhados. */
final class Ui {
    private Ui() {}

    /** Cores de destaque inspiradas nas cores do painel digital do C4 Lounge. */
    static final int[] ACCENTS = {
            0xFF3FA9F5, // Azul painel
            0xFFE6EEF5, // Branco gelo
            0xFFFFB13B, // Âmbar
            0xFFFF4F4F, // Vermelho
            0xFF3EE0B0, // Verde água
    };
    static final String[] ACCENT_NAMES = {"Azul", "Branco", "Âmbar", "Vermelho", "Verde"};

    static final int BG_TOP = 0xFF0C1015;
    static final int BG_BOTTOM = 0xFF05070A;
    static final int PANEL = 0xFF131920;
    static final int PANEL_PRESSED = 0xFF1C252F;
    static final int LINE = 0xFF27313C;
    static final int TEXT = 0xFFF2F5F8;
    static final int TEXT_DIM = 0xFF8B97A3;
    static final int TEXT_FAINT = 0xFF56616C;

    private static Typeface light, medium, bold;

    /** Ajuste "Tamanho das letras" (1 = normal), lido das preferências a cada tela aberta. */
    static float textBoost = 1f;

    /**
     * Tamanho de letra (na grade da tela) com o ajuste "Tamanho das letras": as letras pequenas
     * crescem o ajuste inteiro; números e títulos grandes quase não mudam (não estouram a tela).
     */
    static float t(float v) { return t(v, 1f); }

    /** Ajuste "Tamanho dos ícones" do menu Visual (1 = normal). */
    static float iconBoost = 1f;

    /** Tamanho em dp de um ícone de atalho ou de app, já com o ajuste. */
    static float ic(float dp) { return dp * iconBoost; }

    /** Idem, com só uma parte do ajuste (telas cheias, como a do OBD2, onde não cabe tudo maior). */
    static float t(float v, float share) {
        if (textBoost == 1f) return v;
        float w = v <= 16 ? 1f : v >= 30 ? 0f : (30 - v) / 14f;
        return v * (1 + (textBoost - 1) * share * w);
    }

    /**
     * Com as letras maiores: texto de uma linha que não cabe na largura diminui até caber, no
     * mínimo até o tamanho normal (daí em diante corta com "…", como antes do ajuste).
     */
    static void fit(final TextView t) {
        if (textBoost <= 1f) return;
        final float[] min = {-1};
        t.addOnLayoutChangeListener(new android.view.View.OnLayoutChangeListener() {
            @Override public void onLayoutChange(android.view.View v, int l, int top, int r, int b,
                                                 int ol, int ot, int or, int ob) {
                final float size = t.getTextSize();
                if (min[0] < 0) min[0] = size / textBoost;
                int avail = r - l - t.getCompoundPaddingLeft() - t.getCompoundPaddingRight();
                CharSequence s = t.getText();
                if (avail <= 0 || s == null || s.length() == 0) return;
                float need = t.getPaint().measureText(s, 0, s.length());
                if (need <= avail + 0.5f) return;
                final float fitted = Math.max(min[0], size * avail / need * 0.97f);
                if (fitted >= size - 0.5f) return;
                t.post(new Runnable() {
                    @Override public void run() {
                        float old = t.getTextSize();
                        t.setTextSize(TypedValue.COMPLEX_UNIT_PX, fitted);
                        int mw = t.getMinWidth(); // espaço reservado pelo tracking() encolhe junto
                        if (mw > 0 && old > 0) t.setMinWidth(Math.round(mw * fitted / old));
                    }
                });
            }
        });
    }

    static void loadFonts(Context c) {
        Prefs pf = new Prefs(c);
        textBoost = pf.textSize() / 100f;
        iconBoost = pf.iconSize() / 100f;
        if (light != null) return;
        try {
            light = Typeface.createFromAsset(c.getAssets(), "fonts/Saira-Light.ttf");
            medium = Typeface.createFromAsset(c.getAssets(), "fonts/Saira-Medium.ttf");
            bold = Typeface.createFromAsset(c.getAssets(), "fonts/Saira-Bold.ttf");
        } catch (RuntimeException e) {
            light = Typeface.create("sans-serif-light", Typeface.NORMAL);
            medium = Typeface.DEFAULT;
            bold = Typeface.DEFAULT_BOLD;
        }
    }

    static Typeface light() { return light; }
    static Typeface medium() { return medium; }
    static Typeface bold() { return bold; }

    /** Tela em pé (centrais estilo Tesla): mais alta que larga. */
    static boolean portrait(Context c) {
        android.util.DisplayMetrics m = c.getResources().getDisplayMetrics();
        return m.heightPixels > m.widthPixels;
    }

    /** Escala das telas: grade de 1280×720 deitada ou de 768×1024 em pé. */
    static float scale(Context c) {
        android.util.DisplayMetrics m = c.getResources().getDisplayMetrics();
        float h = m.heightPixels / m.density, w = m.widthPixels / m.density;
        return h > w ? Math.max(0.55f, Math.min(1.6f, Math.min(h / 1024f, w / 768f)))
                : Math.max(0.55f, Math.min(1.25f, Math.min(h / 720f, w / 1280f)));
    }

    static int dp(Context c, float v) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v,
                c.getResources().getDisplayMetrics()));
    }

    static int alpha(int color, float a) {
        return Color.argb(Math.round(255 * a), Color.red(color), Color.green(color), Color.blue(color));
    }

    static TextView text(Context c, String s, float sp, Typeface tf, int color) {
        TextView t = new TextView(c);
        t.setText(s);
        // DIP em vez de SP: a tela é desenhada para 1280x720 e não pode crescer com o
        // "tamanho da fonte" do Android (na central ele estava maior e o texto se sobrepunha).
        t.setTextSize(TypedValue.COMPLEX_UNIT_DIP, sp);
        t.setTypeface(tf);
        t.setTextColor(color);
        t.setIncludeFontPadding(false);
        t.setSingleLine(true);
        t.setGravity(Gravity.CENTER_VERTICAL);
        fit(t);
        return t;
    }

    static void tracking(TextView t, float em) {
        if (android.os.Build.VERSION.SDK_INT >= 21) t.setLetterSpacing(em);
        // Algumas centrais medem a largura sem o espaçamento entre letras e cortam o fim
        // ("TENDANCE 2014" aparecia "TENDANC"): reserva a largura medida com o espaçamento.
        if (em > 0) {
            float w = t.getPaint().measureText(t.getText().toString());
            t.setMinWidth((int) Math.ceil(w + t.getTextSize() * em) + t.getPaddingLeft() + t.getPaddingRight());
        }
    }

    static GradientDrawable rect(int fill, int strokeColor, int strokePx, int radiusPx) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill);
        g.setCornerRadius(radiusPx);
        if (strokePx > 0) g.setStroke(strokePx, strokeColor);
        return g;
    }

    static final java.util.Locale PT_BR = new java.util.Locale("pt", "BR");

    /** Número no formato brasileiro (vírgula decimal); "--" se não houver valor. */
    static String num(double v, int decimals) {
        if (Double.isNaN(v) || Double.isInfinite(v)) return "--";
        java.text.NumberFormat f = java.text.NumberFormat.getNumberInstance(PT_BR);
        f.setMinimumFractionDigits(decimals);
        f.setMaximumFractionDigits(decimals);
        return f.format(v);
    }

    static String money(double v) {
        return Double.isNaN(v) ? "--" : "R$ " + num(v, 2);
    }

    static String duration(double seconds) {
        long m = Math.round(seconds / 60.0);
        if (m < 60) return m + " min";
        return (m / 60) + "h" + String.format(java.util.Locale.ROOT, "%02d", m % 60);
    }

    /** Fundo de botão/painel com estado pressionado e borda na cor de destaque. */
    static Drawable panel(Context c, int accent, boolean accentEdge) {
        int r = dp(c, 14);
        int edge = accentEdge ? alpha(accent, 0.55f) : LINE;
        StateListDrawable s = new StateListDrawable();
        s.addState(new int[]{android.R.attr.state_pressed},
                rect(PANEL_PRESSED, accent, dp(c, 2), r));
        s.addState(new int[]{android.R.attr.state_focused},
                rect(PANEL, accent, dp(c, 2), r));
        s.addState(new int[]{}, rect(PANEL, edge, dp(c, 1), r));
        return s;
    }
}
