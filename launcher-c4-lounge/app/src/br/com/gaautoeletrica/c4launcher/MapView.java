package br.com.gaautoeletrica.c4launcher;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.os.SystemClock;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;

import java.util.ArrayList;
import java.util.List;

/**
 * Mapa da tela inicial: blocos do OpenStreetMap escurecidos, posição do carro, rota e pinos.
 * Arrastar solta o mapa do carro; o botão de centralizar (no cartão) volta a seguir.
 * Navegando, o mapa gira para a frente do carro (como no Waze).
 */
final class MapView extends View {
    interface Listener {
        void onFollowChanged(boolean follow);
        void onPinTapped(int index);
        /** Segurou o dedo num ponto do mapa (para ir até lá). */
        void onLongPress(double lat, double lon);
    }

    static final int MIN_Z = 4, MAX_Z = 19;

    private final Tiles tiles;
    private final float density, tile;
    private Listener listener;

    // Câmera
    private int z;
    private double centerLat, centerLon;
    private float rotation; // graus; 0 = norte para cima
    private float lastAx, lastAy; // onde ficou o centro do mapa no último desenho
    private boolean follow = true;

    // Carro (animado entre as leituras do GPS)
    private double carLat = Double.NaN, carLon = Double.NaN, fromLat, fromLon, toLat, toLon;
    private long animStart;
    private float carBearing, shownBearing;
    private boolean moving, bearingKnown;
    private static final long ANIM_MS = 900;

    // Rota e pinos
    private double[] routeWX, routeWY; // coordenadas no zoom 0 (0..1)
    private double[] routeCum;
    private double routeAlong;
    private double destWX = Double.NaN, destWY;
    private final List<double[]> pins = new ArrayList<>(); // wx, wy
    private final List<double[]> alts = new ArrayList<>(); // outros caminhos da prévia: wx, wy, wx, wy...
    private final Paint altLine = new Paint(Paint.ANTI_ALIAS_FLAG), altCase = new Paint(Paint.ANTI_ALIAS_FLAG);
    private boolean navigating, headingUp = true;

    private final Paint tilePaint = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final Paint bgPaint = new Paint();
    private final Paint routeCase = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint routeLine = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint routeDone = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint arrowEdge = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path(), done = new Path(), arrow = new Path();
    private final Rect src = new Rect();
    private final RectF dst = new RectF();

    private final GestureDetector gestures;
    private final ScaleGestureDetector pinch;
    private float pinchAcc = 1f;
    private boolean pinching;
    private final Runnable redraw = new Runnable() {
        @Override public void run() { invalidate(); }
    };

    MapView(Context c, int accent, int zoom) {
        super(c);
        tiles = Tiles.get(c);
        density = c.getResources().getDisplayMetrics().density;
        tile = 256f * Math.max(1f, density);
        z = Math.max(MIN_Z, Math.min(MAX_Z, zoom));
        double[] last = new Prefs(c).lastLocation();
        centerLat = last[0];
        centerLon = last[1];

        // Mapa claro do OSM virado escuro: inverte, volta o matiz, tira cor e escurece.
        tilePaint.setColorFilter(new ColorMatrixColorFilter(new ColorMatrix(new float[]{
                -0.0105f, -0.5756f, -0.0580f, 0f, 183.0f,
                -0.1789f, -0.4326f, -0.0605f, 0f, 190.9f,
                -0.1957f, -0.6569f, 0.1176f, 0f, 208.8f,
                0f, 0f, 0f, 1f, 0f})));
        bgPaint.setColor(0xFF1A1D21);
        routeCase.setStyle(Paint.Style.STROKE);
        routeCase.setStrokeCap(Paint.Cap.ROUND);
        routeCase.setStrokeJoin(Paint.Join.ROUND);
        routeCase.setColor(0xFF0E2A55);
        routeCase.setStrokeWidth(10 * density);
        routeLine.set(routeCase);
        routeLine.setColor(accent);
        routeLine.setStrokeWidth(6 * density);
        routeDone.set(routeLine);
        routeDone.setColor(0xFF5A6068);
        altCase.set(routeCase);
        altCase.setColor(0xFF2A3038);
        altLine.set(routeLine);
        altLine.setColor(0xFF7D8794);
        text.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));

        gestures = new GestureDetector(c, new GestureDetector.SimpleOnGestureListener() {
            @Override public boolean onDown(MotionEvent e) { return true; }

            @Override public boolean onScroll(MotionEvent a, MotionEvent b, float dx, float dy) {
                setFollow(false);
                panBy(dx, dy);
                return true;
            }

            @Override public boolean onDoubleTap(MotionEvent e) {
                zoomBy(1);
                return true;
            }

            @Override public void onLongPress(MotionEvent e) {
                if (listener == null || pinching) return;
                double[] p = toLatLon(e.getX(), e.getY());
                performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS);
                listener.onLongPress(p[0], p[1]);
            }

            @Override public boolean onSingleTapConfirmed(MotionEvent e) {
                int i = pinAt(e.getX(), e.getY());
                if (i >= 0 && listener != null) listener.onPinTapped(i);
                return i >= 0;
            }
        });
        pinch = new ScaleGestureDetector(c, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
            @Override public boolean onScaleBegin(ScaleGestureDetector d) {
                pinchAcc = 1f;
                return true;
            }

            @Override public boolean onScale(ScaleGestureDetector d) {
                pinchAcc *= d.getScaleFactor();
                if (pinchAcc > 1.6f) { zoomBy(1); pinchAcc = 1f; }
                else if (pinchAcc < 0.62f) { zoomBy(-1); pinchAcc = 1f; }
                return true;
            }
        });
        setContentDescription("Mapa");
    }

    void setListener(Listener l) { listener = l; }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        tiles.addListener(redraw);
    }

    @Override
    protected void onDetachedFromWindow() {
        tiles.removeListener(redraw);
        super.onDetachedFromWindow();
    }

    // ------------------------------------------------------------ controle

    int zoom() { return z; }

    void zoomBy(int d) {
        int nz = Math.max(MIN_Z, Math.min(MAX_Z, z + d));
        if (nz == z) return;
        z = nz;
        new Prefs(getContext()).setMapZoom(z);
        invalidate();
    }

    boolean following() { return follow; }

    void setFollow(boolean f) {
        if (follow == f) return;
        follow = f;
        if (f && !Double.isNaN(carLat)) { centerLat = carLat; centerLon = carLon; }
        if (listener != null) listener.onFollowChanged(f);
        invalidate();
    }

    /** Nova posição do GPS (bearing em graus, NaN se parado). */
    void setCar(double lat, double lon, float bearing, float speedKmh) {
        long now = SystemClock.uptimeMillis();
        if (Double.isNaN(carLat)) {
            carLat = fromLat = toLat = lat;
            carLon = fromLon = toLon = lon;
            animStart = now - ANIM_MS;
            if (follow) { centerLat = lat; centerLon = lon; }
        } else {
            fromLat = carLat;
            fromLon = carLon;
            toLat = lat;
            toLon = lon;
            animStart = now;
        }
        moving = speedKmh >= 5 && !Float.isNaN(bearing);
        if (moving) {
            carBearing = bearing;
            bearingKnown = true; // parado no sinal, o mapa continua virado para onde ia
        }
        invalidate();
    }

    boolean hasCar() { return !Double.isNaN(carLat); }

    double carLat() { return carLat; }

    double carLon() { return carLon; }

    void setNavigating(boolean n) {
        navigating = n;
        if (!n) rotation = 0;
        invalidate();
    }

    void setHeadingUp(boolean h) {
        headingUp = h;
        invalidate();
    }

    void setRoute(Route r) {
        if (r == null) {
            routeWX = routeWY = null;
            routeCum = null;
            destWX = Double.NaN;
        } else {
            int n = r.pts.length / 2;
            routeWX = new double[n];
            routeWY = new double[n];
            for (int i = 0; i < n; i++) {
                routeWX[i] = Geo.tileX(r.pts[2 * i + 1], 0);
                routeWY[i] = Geo.tileY(r.pts[2 * i], 0);
            }
            routeCum = r.cum;
            destWX = routeWX[n - 1];
            destWY = routeWY[n - 1];
        }
        routeAlong = 0;
        invalidate();
    }

    /** Outros caminhos da prévia, em cinza embaixo da rota escolhida (null = nenhum). */
    void setAlternatives(List<Route> list) {
        alts.clear();
        if (list != null) {
            for (Route r : list) {
                int n = r.pts.length / 2;
                double[] w = new double[n * 2];
                for (int i = 0; i < n; i++) {
                    w[2 * i] = Geo.tileX(r.pts[2 * i + 1], 0);
                    w[2 * i + 1] = Geo.tileY(r.pts[2 * i], 0);
                }
                alts.add(w);
            }
        }
        invalidate();
    }

    void setRouteProgress(double along) {
        routeAlong = along;
        invalidate();
    }

    /** Enquadra a rota inteira (prévia antes de iniciar). */
    void showRoute(Route r, int[] insets) {
        if (r == null) return;
        List<Route> one = new ArrayList<>();
        one.add(r);
        showRoutes(one, insets);
    }

    /** Enquadra todos os caminhos da prévia. */
    void showRoutes(List<Route> list, int[] insets) {
        if (list == null || list.isEmpty() || getWidth() == 0) return;
        double minX = 1, maxX = 0, minY = 1, maxY = 0;
        for (Route r : list) {
            for (int i = 0; i < r.pts.length / 2; i++) {
                double x = Geo.tileX(r.pts[2 * i + 1], 0), y = Geo.tileY(r.pts[2 * i], 0);
                minX = Math.min(minX, x); maxX = Math.max(maxX, x);
                minY = Math.min(minY, y); maxY = Math.max(maxY, y);
            }
        }
        fitBox(minX, minY, maxX, maxY, insets);
    }

    void setPins(List<Places.Place> list) { setPins(list, null); }

    /** insets: px livres na esquerda, em cima, na direita e embaixo (lista, botões por cima do mapa). */
    void setPins(List<Places.Place> list, int[] insets) {
        pins.clear();
        if (list != null) {
            double minX = 1, maxX = 0, minY = 1, maxY = 0;
            for (Places.Place p : list) {
                double x = Geo.tileX(p.lon, 0), y = Geo.tileY(p.lat, 0);
                pins.add(new double[]{x, y});
                minX = Math.min(minX, x); maxX = Math.max(maxX, x);
                minY = Math.min(minY, y); maxY = Math.max(maxY, y);
            }
            if (!list.isEmpty() && hasCar()) {
                double cx = Geo.tileX(carLon, 0), cy = Geo.tileY(carLat, 0);
                minX = Math.min(minX, cx); maxX = Math.max(maxX, cx);
                minY = Math.min(minY, cy); maxY = Math.max(maxY, cy);
            }
            if (!list.isEmpty()) fitBox(minX, minY, maxX, maxY, insets);
        }
        invalidate();
    }

    private void fitBox(double minX, double minY, double maxX, double maxY, int[] in) {
        setFollow(false);
        rotation = 0;
        if (in == null) in = new int[]{0, 0, 0, 0};
        // Área livre (sem a lista e os botões por cima), com uma folga em volta.
        float pad = 36 * density;
        double w = Math.max(1, getWidth() - in[0] - in[2] - 2 * pad);
        double h = Math.max(1, getHeight() - in[1] - in[3] - 2 * pad);
        int nz = MAX_Z - 2;
        while (nz > MIN_Z && ((maxX - minX) * (1 << nz) * tile > w || (maxY - minY) * (1 << nz) * tile > h)) nz--;
        z = nz;
        // O centro da caixa vai para o meio da área livre, não da view.
        double scale = (1 << z) * tile;
        double dx = (in[0] - in[2]) / 2.0, dy = (in[1] - in[3]) / 2.0;
        centerLon = Geo.lonOf((minX + maxX) / 2 - dx / scale, 0);
        centerLat = Geo.latOf(Math.max(0.001, Math.min(0.999, (minY + maxY) / 2 - dy / scale)), 0);
        invalidate();
    }

    private void panBy(float sx, float sy) {
        // O mapa pode estar girado: o arrasto na tela vira deslocamento no mapa.
        double r = Math.toRadians(rotation);
        float dx = (float) (sx * Math.cos(r) - sy * Math.sin(r)), dy = (float) (sx * Math.sin(r) + sy * Math.cos(r));
        double scale = (1 << z) * tile;
        double cx = Geo.tileX(centerLon, 0) + dx / scale, cy = Geo.tileY(centerLat, 0) + dy / scale;
        cy = Math.max(0.001, Math.min(0.999, cy));
        centerLon = Geo.lonOf(cx, 0);
        centerLat = Geo.latOf(cy, 0);
        invalidate();
    }

    /** Ponto da tela para latitude/longitude (com o mapa girado e o carro mais embaixo). */
    double[] toLatLon(float sx, float sy) {
        float dx = sx - lastAx, dy = sy - lastAy;
        double r = Math.toRadians(rotation);
        double ux = dx * Math.cos(r) - dy * Math.sin(r), uy = dx * Math.sin(r) + dy * Math.cos(r);
        double scale = (1 << z) * tile;
        double x = Geo.tileX(centerLon, 0) + ux / scale;
        double y = Math.max(0.001, Math.min(0.999, Geo.tileY(centerLat, 0) + uy / scale));
        return new double[]{Geo.latOf(y, 0), Geo.lonOf(x, 0)};
    }

    private int pinAt(float x, float y) {
        float ax = getWidth() / 2f, ay = getHeight() / 2f;
        double scale = (1 << z) * tile;
        double cx = Geo.tileX(centerLon, 0) * scale, cy = Geo.tileY(centerLat, 0) * scale;
        float r = 26 * density;
        for (int i = 0; i < pins.size(); i++) {
            float px = (float) (pins.get(i)[0] * scale - cx + ax), py = (float) (pins.get(i)[1] * scale - cy + ay);
            if (Math.hypot(px - x, py - y) < r) return i;
        }
        return -1;
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        pinch.onTouchEvent(e);
        if (pinch.isInProgress()) {
            if (!pinching) {
                // Começou a pinça: o detector de toque esquece o toque (sem toque simples ou duplo).
                pinching = true;
                MotionEvent cancel = MotionEvent.obtain(e);
                cancel.setAction(MotionEvent.ACTION_CANCEL);
                gestures.onTouchEvent(cancel);
                cancel.recycle();
            }
        } else if (!pinching) {
            gestures.onTouchEvent(e);
        }
        int act = e.getActionMasked();
        if (act == MotionEvent.ACTION_UP || act == MotionEvent.ACTION_CANCEL) pinching = false;
        if (act == MotionEvent.ACTION_DOWN && getParent() != null) {
            getParent().requestDisallowInterceptTouchEvent(true);
        }
        return true;
    }

    // ------------------------------------------------------------ desenho

    @Override
    protected void onDraw(Canvas c) {
        int w = getWidth(), h = getHeight();
        long now = SystemClock.uptimeMillis();
        float f = Math.min(1f, (now - animStart) / (float) ANIM_MS);
        if (!Double.isNaN(carLat)) {
            carLat = fromLat + (toLat - fromLat) * f;
            carLon = fromLon + (toLon - fromLon) * f;
        }
        boolean headUp = navigating && follow && bearingKnown && headingUp;
        float targetRot = headUp ? carBearing : 0f;
        rotation = approach(rotation, targetRot, 0.18f);
        shownBearing = approach(shownBearing, carBearing, 0.25f);
        if (follow && !Double.isNaN(carLat)) {
            centerLat = carLat;
            centerLon = carLon;
        }

        // Ponto da tela onde fica o centro do mapa: navegando, o carro desce para mostrar a frente.
        float ax = w / 2f, ay = navigating ? h * 0.68f : h / 2f;
        lastAx = ax;
        lastAy = ay;
        double scale = (1 << z) * tile;
        double cx = Geo.tileX(centerLon, 0) * scale, cy = Geo.tileY(centerLat, 0) * scale;

        c.drawRect(0, 0, w, h, bgPaint);
        c.save();
        c.rotate(-rotation, ax, ay);
        float rad = (float) Math.hypot(Math.max(ax, w - ax), Math.max(ay, h - ay));
        int x0 = (int) Math.floor((cx - rad) / tile), x1 = (int) Math.floor((cx + rad) / tile);
        int y0 = (int) Math.floor((cy - rad) / tile), y1 = (int) Math.floor((cy + rad) / tile);
        int n = 1 << z;
        boolean any = false;
        for (int ty = Math.max(0, y0); ty <= Math.min(n - 1, y1); ty++) {
            for (int tx = x0; tx <= x1; tx++) {
                float left = (float) (tx * tile - cx + ax), top = (float) (ty * tile - cy + ay);
                dst.set(left, top, left + tile, top + tile);
                Bitmap b = tiles.get(z, tx, ty);
                if (b != null) {
                    c.drawBitmap(b, null, dst, tilePaint);
                    any = true;
                } else {
                    any |= drawParent(c, tx, ty);
                }
            }
        }
        drawRoute(c, scale, cx, cy, ax, ay);
        drawPins(c, scale, cx, cy, ax, ay);
        c.restore();
        drawCar(c, scale, cx, cy, ax, ay);

        drawLimit(c, w, h);

        text.setTextSize(10 * density);
        text.setColor(0x99FFFFFF);
        text.setTextAlign(Paint.Align.RIGHT);
        c.drawText("© OpenStreetMap", w - 8 * density, h - 6 * density, text);
        if (!any && tiles.offline) {
            text.setTextAlign(Paint.Align.CENTER);
            text.setTextSize(14 * density);
            text.setColor(0xFF8B9097);
            c.drawText("Sem internet: o mapa aparece onde você já passou", w / 2f, h / 2f + 40 * density, text);
        }
        if (f < 1f || Math.abs(rotation - targetRot) > 0.5f || Math.abs(shownBearing - carBearing) > 0.5f) {
            postInvalidateOnAnimation();
        }
    }

    /** Espaço livre embaixo à esquerda (botões por cima do mapa), para a placa do limite. */
    private int limitBottom = -1;

    void setLimitBottom(int px) {
        if (limitBottom == px) return;
        limitBottom = px;
        invalidate();
    }

    /** Placa do limite da rua (do mapa aberto), embaixo à esquerda; o número fica vermelho acima dele. */
    private void drawLimit(Canvas c, int w, int h) {
        int lim = RoadWatch.limit;
        if (lim <= 0 || Double.isNaN(carLat)) return;
        float r = 25 * density;
        float x = 14 * density + r, y = h - (limitBottom >= 0 ? limitBottom : 74 * density) - 10 * density - r;
        fill.setColor(0x66000000);
        c.drawCircle(x, y + 1.5f * density, r + 1.5f * density, fill);
        fill.setColor(0xFFFFFFFF);
        c.drawCircle(x, y, r, fill);
        arrowEdge.setStyle(Paint.Style.STROKE);
        arrowEdge.setStrokeWidth(5 * density);
        arrowEdge.setColor(0xFFE0262B);
        c.drawCircle(x, y, r - 2.5f * density, arrowEdge);
        text.setTextAlign(Paint.Align.CENTER);
        text.setTypeface(Typeface.create("sans-serif", Typeface.BOLD));
        text.setTextSize((lim >= 100 ? 16 : 19) * density);
        text.setColor(RoadWatch.over ? 0xFFE0262B : 0xFF111111);
        c.drawText(String.valueOf(lim), x, y + 6.5f * density * (lim >= 100 ? 0.86f : 1f), text);
        text.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
    }

    /** Enquanto o bloco não chega, usa um pedaço ampliado de um zoom menor que já está na memória. */
    private boolean drawParent(Canvas c, int tx, int ty) {
        int n = 1 << z;
        int x = ((tx % n) + n) % n;
        for (int d = 1; d <= 4 && z - d >= 0; d++) {
            Bitmap p = tiles.cached(z - d, x >> d, ty >> d);
            if (p == null) continue;
            int size = p.getWidth() >> d, mask = (1 << d) - 1;
            int sx = (x & mask) * size, sy = (ty & mask) * size;
            src.set(sx, sy, sx + size, sy + size);
            c.drawBitmap(p, src, dst, tilePaint);
            return true;
        }
        return false;
    }

    private void drawRoute(Canvas c, double scale, double cx, double cy, float ax, float ay) {
        for (double[] w : alts) {
            path.reset();
            for (int i = 0; i < w.length; i += 2) {
                float x = (float) (w[i] * scale - cx + ax), y = (float) (w[i + 1] * scale - cy + ay);
                if (i == 0) path.moveTo(x, y); else path.lineTo(x, y);
            }
            c.drawPath(path, altCase);
            c.drawPath(path, altLine);
        }
        if (routeWX == null) return;
        path.reset();
        done.reset();
        boolean inDone = routeAlong > 0;
        for (int i = 0; i < routeWX.length; i++) {
            float x = (float) (routeWX[i] * scale - cx + ax), y = (float) (routeWY[i] * scale - cy + ay);
            if (inDone && routeCum[i] <= routeAlong) {
                if (done.isEmpty()) done.moveTo(x, y); else done.lineTo(x, y);
                continue;
            }
            if (inDone) {
                // Emenda o trecho já feito com o que falta.
                if (!done.isEmpty()) done.lineTo(x, y);
                inDone = false;
            }
            if (path.isEmpty()) path.moveTo(x, y); else path.lineTo(x, y);
        }
        c.drawPath(done, routeDone);
        c.drawPath(path, routeCase);
        c.drawPath(path, routeLine);
        if (!Double.isNaN(destWX)) {
            float x = (float) (destWX * scale - cx + ax), y = (float) (destWY * scale - cy + ay);
            fill.setColor(0xFFFFFFFF);
            c.drawCircle(x, y, 9 * density, fill);
            fill.setColor(routeLine.getColor());
            c.drawCircle(x, y, 5.5f * density, fill);
        }
    }

    private void drawPins(Canvas c, double scale, double cx, double cy, float ax, float ay) {
        text.setTextAlign(Paint.Align.CENTER);
        text.setTextSize(13 * density);
        for (int i = 0; i < pins.size(); i++) {
            float x = (float) (pins.get(i)[0] * scale - cx + ax), y = (float) (pins.get(i)[1] * scale - cy + ay);
            c.save();
            c.rotate(rotation, x, y); // o número fica em pé mesmo com o mapa girado
            fill.setColor(0xFF0B0C0E);
            c.drawCircle(x, y, 15 * density, fill);
            fill.setColor(0xFFFFB13B);
            c.drawCircle(x, y, 13 * density, fill);
            text.setColor(0xFF0B0C0E);
            c.drawText(String.valueOf(i + 1), x, y + 4.6f * density, text);
            c.restore();
        }
    }

    private void drawCar(Canvas c, double scale, double cx, double cy, float ax, float ay) {
        if (Double.isNaN(carLat)) return;
        float x = (float) (Geo.tileX(carLon, 0) * scale - cx), y = (float) (Geo.tileY(carLat, 0) * scale - cy);
        // Gira junto com o mapa.
        double r = Math.toRadians(-rotation);
        float px = (float) (x * Math.cos(r) - y * Math.sin(r)) + ax, py = (float) (x * Math.sin(r) + y * Math.cos(r)) + ay;
        int blue = routeLine.getColor();
        if (navigating || moving) {
            c.save();
            c.rotate(shownBearing - rotation, px, py);
            float s = density;
            arrow.reset();
            arrow.moveTo(px, py - 15 * s);
            arrow.lineTo(px + 11 * s, py + 12 * s);
            arrow.lineTo(px, py + 6 * s);
            arrow.lineTo(px - 11 * s, py + 12 * s);
            arrow.close();
            fill.setColor(0x55000000);
            c.drawCircle(px, py + 2 * s, 18 * s, fill);
            fill.setColor(0xFFFFFFFF);
            c.drawPath(arrow, fill);
            arrowEdge.setStyle(Paint.Style.STROKE);
            arrowEdge.setStrokeJoin(Paint.Join.ROUND);
            arrowEdge.setStrokeWidth(3 * s);
            arrowEdge.setColor(blue);
            c.drawPath(arrow, arrowEdge);
            c.restore();
        } else {
            fill.setColor(Ui.alpha(blue, 0.18f));
            c.drawCircle(px, py, 22 * density, fill);
            fill.setColor(0xFFFFFFFF);
            c.drawCircle(px, py, 10 * density, fill);
            fill.setColor(blue);
            c.drawCircle(px, py, 7 * density, fill);
        }
    }

    /** Aproxima um ângulo de outro pelo caminho mais curto. */
    private static float approach(float cur, float target, float k) {
        float d = ((target - cur + 540) % 360) - 180;
        if (Math.abs(d) < 0.3f) return target;
        return (cur + d * k + 360) % 360;
    }
}
