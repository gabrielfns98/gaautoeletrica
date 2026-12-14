package br.com.gaautoeletrica.c4launcher;

import android.content.Context;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.ViewConfiguration;
import android.widget.FrameLayout;

/**
 * Raiz da tela inicial: deslizar o dedo para o lado troca o visual (Painel, Garagem, Clássico).
 * Toques e toques longos nos atalhos continuam normais; o mapa (que pede para não ser
 * interrompido) continua arrastando o mapa.
 */
final class SwipeFrame extends FrameLayout {
    interface Listener {
        /** dir = +1 para o próximo visual (dedo para a esquerda), -1 para o anterior. */
        void onSwipe(int dir);
    }

    private final Listener listener;
    private final int slop, minDistance, minVelocity;
    private float downX, downY;
    private boolean dragging, blocked;
    private VelocityTracker vt;

    SwipeFrame(Context c, Listener l) {
        super(c);
        listener = l;
        ViewConfiguration vc = ViewConfiguration.get(c);
        float d = c.getResources().getDisplayMetrics().density;
        slop = Math.max(vc.getScaledTouchSlop() * 2, Math.round(24 * d));
        minDistance = Math.round(110 * d);
        minVelocity = Math.round(500 * d);
    }

    @Override
    public void requestDisallowInterceptTouchEvent(boolean disallow) {
        // O mapa e listas que rolam pedem isso no começo do toque: aí não troca o visual.
        if (disallow) blocked = true;
        super.requestDisallowInterceptTouchEvent(disallow);
    }

    @Override
    public boolean onInterceptTouchEvent(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downX = e.getX();
                downY = e.getY();
                dragging = false;
                blocked = false;
                track(e, true);
                break;
            case MotionEvent.ACTION_MOVE:
                track(e, false);
                if (blocked || e.getPointerCount() > 1) break;
                float dx = e.getX() - downX, dy = e.getY() - downY;
                // Só um gesto claramente na horizontal vira troca de visual.
                if (Math.abs(dx) > slop && Math.abs(dx) > 2 * Math.abs(dy)) dragging = true;
                break;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                release();
                break;
        }
        return dragging;
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                // Ninguém pegou o toque (área vazia): acompanha daqui mesmo.
                downX = e.getX();
                downY = e.getY();
                blocked = false;
                track(e, true);
                return true;
            case MotionEvent.ACTION_MOVE:
                track(e, false);
                float dx = e.getX() - downX, dy = e.getY() - downY;
                if (!dragging && Math.abs(dx) > slop && Math.abs(dx) > 2 * Math.abs(dy)) dragging = true;
                return true;
            case MotionEvent.ACTION_UP:
                track(e, false);
                if (dragging) {
                    float total = e.getX() - downX;
                    vt.computeCurrentVelocity(1000);
                    float v = vt.getXVelocity();
                    if (Math.abs(total) > minDistance || (Math.abs(v) > minVelocity && Math.abs(total) > slop)) {
                        listener.onSwipe(total < 0 ? 1 : -1);
                    }
                }
                release();
                return true;
            case MotionEvent.ACTION_CANCEL:
                release();
                return true;
        }
        return true;
    }

    private void track(MotionEvent e, boolean reset) {
        if (vt == null) vt = VelocityTracker.obtain();
        if (reset) vt.clear();
        vt.addMovement(e);
    }

    private void release() {
        dragging = false;
        if (vt != null) {
            vt.recycle();
            vt = null;
        }
    }
}
