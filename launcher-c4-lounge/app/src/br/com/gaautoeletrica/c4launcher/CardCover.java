package br.com.gaautoeletrica.c4launcher;

import android.content.Context;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.provider.Settings;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * Faixa do painel por cima da barra de título (com o quadradinho e o X) que o Android põe em toda
 * janela livre. Não dá para tirar a barra de outro app; dá para cobrir com uma janela "sobre outros
 * apps", no visual do cartão, com o nosso próprio botão de fechar.
 */
final class CardCover {
    private CardCover() {}

    private static View shown;

    static boolean allowed(Context c) {
        return Build.VERSION.SDK_INT < 23 || Settings.canDrawOverlays(c);
    }

    /** Mostra a faixa em "area" (pixels da tela). Toque no X chama onClose. */
    static void show(Context c, Rect area, String label, Drawable icon, final Runnable onClose) {
        hide(c);
        if (!allowed(c)) return;
        Context app = c.getApplicationContext();
        float d = app.getResources().getDisplayMetrics().density;

        LinearLayout bar = new LinearLayout(app);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setBackgroundColor(0xFF1A1D21);
        bar.setPadding(Math.round(14 * d), 0, Math.round(6 * d), 0);
        if (icon != null) {
            ImageView iv = new ImageView(app);
            iv.setImageDrawable(icon);
            bar.addView(iv, new LinearLayout.LayoutParams(Math.round(22 * d), Math.round(22 * d)));
        }
        TextView t = new TextView(app);
        t.setText(label);
        t.setTextColor(0xFFD5D8DC);
        t.setTextSize(TypedValue.COMPLEX_UNIT_PX, 15 * d);
        Typeface tf = Ui.medium();
        if (tf != null) t.setTypeface(tf);
        LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(0, -2, 1f);
        tl.setMargins(Math.round(10 * d), 0, 0, 0);
        bar.addView(t, tl);

        FrameLayout close = new FrameLayout(app);
        close.setClickable(true);
        close.setContentDescription("Fechar o " + label + " no mapa");
        TextView x = new TextView(app);
        x.setText("✕");
        x.setTextColor(0xFFD5D8DC);
        x.setTextSize(TypedValue.COMPLEX_UNIT_PX, 18 * d);
        x.setGravity(Gravity.CENTER);
        close.addView(x, new FrameLayout.LayoutParams(-1, -1));
        close.setBackgroundDrawable(Ui.rect(0xFF2A2E34, 0, 0, Math.round(10 * d)));
        close.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (onClose != null) onClose.run();
            }
        });
        LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(Math.round(56 * d), Math.round(32 * d));
        bar.addView(close, cl);

        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                area.width(), area.height(),
                Build.VERSION.SDK_INT >= 26 ? 2038 /* TYPE_APPLICATION_OVERLAY */ : 2002 /* TYPE_PHONE */,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.OPAQUE);
        lp.gravity = Gravity.TOP | Gravity.LEFT;
        lp.x = area.left;
        lp.y = area.top;
        lp.setTitle("CardCover");
        try {
            ((WindowManager) app.getSystemService(Context.WINDOW_SERVICE)).addView(bar, lp);
            shown = bar;
        } catch (Exception e) {
            shown = null; // sem permissão ou a central recusou: fica a barra do Android
        }
    }

    static void hide(Context c) {
        if (shown == null) return;
        try {
            ((WindowManager) c.getApplicationContext().getSystemService(Context.WINDOW_SERVICE)).removeView(shown);
        } catch (Exception ignored) {
            // já saiu
        }
        shown = null;
    }

    static boolean showing() { return shown != null; }
}
