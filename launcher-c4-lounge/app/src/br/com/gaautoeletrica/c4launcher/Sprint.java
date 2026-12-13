package br.com.gaautoeletrica.c4launcher;

/**
 * Cronômetro de 0 a 100 km/h. Começa sozinho quando o carro sai do zero e para ao
 * passar de 100 (interpolando entre as leituras, que vêm a cada ~0,3–0,6 s). Java puro.
 */
final class Sprint {
    static final double TARGET = 100;
    private static final long MAX_MS = 40000;

    /** Último tempo e melhor tempo (ms); -1 = ainda nenhum. */
    volatile long lastMs = -1, bestMs = -1;
    /** Cronometrando agora (ms desde a largada) ou -1. */
    private volatile long startAt = -1;
    private long stoppedAt = -1, prevAt;
    private double prevSpeed = Double.NaN, peak;

    /** @return true se acabou de completar um 0–100 */
    synchronized boolean sample(double speed, long now) {
        if (Double.isNaN(speed)) {
            startAt = -1;
            stoppedAt = -1;
            prevSpeed = Double.NaN;
            return false;
        }
        boolean done = false;
        if (speed < 1) {
            stoppedAt = now;
            startAt = -1;
        } else if (startAt < 0 && stoppedAt >= 0 && prevSpeed < 1) {
            startAt = stoppedAt; // última leitura parada: o carro saiu entre ela e esta
            peak = speed;
        }
        if (startAt >= 0 && speed >= 1) {
            if (speed >= TARGET && prevSpeed < TARGET && !Double.isNaN(prevSpeed)) {
                double f = (TARGET - prevSpeed) / (speed - prevSpeed);
                long t = Math.round(prevAt + f * (now - prevAt)) - startAt;
                lastMs = t;
                if (bestMs < 0 || t < bestMs) bestMs = t;
                startAt = -1;
                stoppedAt = -1;
                done = true;
            } else if (speed < peak - 5 || now - startAt > MAX_MS) {
                startAt = -1; // aliviou ou demorou demais: não vale
                stoppedAt = -1;
            } else {
                peak = Math.max(peak, speed);
            }
        }
        prevSpeed = speed;
        prevAt = now;
        return done;
    }

    /** ms cronometrados até agora, ou -1 se não está cronometrando. */
    long running(long now) {
        long s = startAt;
        return s < 0 ? -1 : now - s;
    }
}
