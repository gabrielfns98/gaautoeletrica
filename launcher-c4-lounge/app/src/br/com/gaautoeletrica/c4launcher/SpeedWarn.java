package br.com.gaautoeletrica.c4launcher;

/**
 * Aviso de velocidade: avisa depois de 2 s acima do limite (+3 km/h de folga), repete a
 * cada minuto enquanto continuar acima e só "desarma" abaixo do limite −3 km/h. Java puro.
 */
final class SpeedWarn {
    static final double MARGIN = 3;
    static final long SUSTAIN_MS = 2000, REPEAT_MS = 60000;

    volatile int limit;
    private volatile boolean over;
    private long overSince = -1, lastWarn = -1;

    boolean over() { return over; }

    /** @return true quando é hora de avisar */
    synchronized boolean update(double speed, long now) {
        if (limit <= 0 || Double.isNaN(speed)) {
            over = false;
            overSince = -1;
            return false;
        }
        if (speed >= limit + MARGIN) {
            if (overSince < 0) overSince = now;
            if (!over && now - overSince >= SUSTAIN_MS) {
                over = true;
                lastWarn = now;
                return true;
            }
            if (over && now - lastWarn >= REPEAT_MS) {
                lastWarn = now;
                return true;
            }
        } else if (speed <= limit - MARGIN) {
            over = false;
            overSince = -1;
        } else if (!over) {
            overSince = -1; // passou rapidinho do limite: não conta
        }
        return false;
    }
}
