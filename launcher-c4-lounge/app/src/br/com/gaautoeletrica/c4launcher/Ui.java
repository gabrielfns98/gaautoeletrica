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

    static void loadFonts(Context c) {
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
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTypeface(tf);
        t.setTextColor(color);
        t.setIncludeFontPadding(false);
        t.setSingleLine(true);
        t.setGravity(Gravity.CENTER_VERTICAL);
        return t;
    }

    static void tracking(TextView t, float em) {
        if (android.os.Build.VERSION.SDK_INT >= 21) t.setLetterSpacing(em);
    }

    static GradientDrawable rect(int fill, int strokeColor, int strokePx, int radiusPx) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill);
        g.setCornerRadius(radiusPx);
        if (strokePx > 0) g.setStroke(strokePx, strokeColor);
        return g;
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
