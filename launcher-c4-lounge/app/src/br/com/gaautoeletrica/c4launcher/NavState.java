package br.com.gaautoeletrica.c4launcher;

import android.graphics.Bitmap;
import android.os.Handler;
import android.os.Looper;

import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Estado compartilhado da navegação do cartão e do que outros apps estão mostrando
 * (instrução do Waze/Maps e a música tocando). Só mexido na thread principal.
 */
final class NavState {
    private NavState() {}

    // ---- rota do próprio cartão
    /** Destino escolhido (prévia ou navegando). */
    static Places.Place dest;
    /** Rota da prévia ou da navegação. */
    static Route route;
    /** Caminhos para escolher na prévia (o escolhido é route); null ou 1 = sem escolha. */
    static java.util.List<Route> options;
    /** Navegação em andamento (null na prévia). */
    static Nav nav;
    /** Texto de estado: "Calculando rota…", erro, "Recalculando…". */
    static String status;
    static boolean busy;
    /** Chegou: o cartão mostra "Você chegou" por alguns segundos. */
    static boolean arrived;

    static boolean navigating() { return nav != null; }

    /**
     * Pacote do Waze/Maps que está guiando (com a voz dele) enquanto o cartão só mostra o trajeto
     * até o mesmo destino, calado. null = o próprio cartão guia.
     */
    static String guidedBy;

    // ---- última posição do GPS (de quem ouviu por último: tela inicial ou serviço)
    static double lat = Double.NaN, lon = Double.NaN;
    static float bearing = Float.NaN, speedKmh, accuracy;
    static long fixAt;

    static boolean hasFix() { return !Double.isNaN(lat) && System.currentTimeMillis() - fixAt < 120000; }

    // ---- Waze / Google Maps navegando (lido da notificação deles)
    static String extPkg, extTitle, extText;
    static Bitmap extIcon;
    static long extAt;

    static final long EXT_TIMEOUT = 5 * 60000;

    static boolean extActive() { return extPkg != null && System.currentTimeMillis() - extAt < EXT_TIMEOUT; }

    // ---- música tocando (sessão de mídia do app)
    static String mediaPkg, mediaApp, mediaTitle, mediaArtist;
    /** Lugar compartilhado pelo Maps/Waze esperando a tela inicial abrir (ShareActivity). */
    static String sharedText;
    static Bitmap mediaArt;
    static boolean mediaPlaying;
    static long mediaDuration = -1, mediaPosition = -1, mediaPositionAt;
    /** O acesso às notificações foi liberado (dá para ler o Waze e a música). */
    static boolean listenerConnected;

    private static final CopyOnWriteArrayList<Runnable> listeners = new CopyOnWriteArrayList<>();
    private static final Handler main = new Handler(Looper.getMainLooper());
    private static boolean posted;

    static void addListener(Runnable r) { listeners.addIfAbsent(r); }

    static void removeListener(Runnable r) { listeners.remove(r); }

    /** Avisa a tela (junta vários avisos seguidos num só). */
    static void changed() {
        if (posted) return;
        posted = true;
        main.post(new Runnable() {
            @Override public void run() {
                posted = false;
                for (Runnable r : listeners) r.run();
            }
        });
    }

    static void clearRoute() {
        dest = null;
        route = null;
        options = null;
        nav = null;
        status = null;
        busy = false;
        arrived = false;
        guidedBy = null;
        changed();
    }
}
