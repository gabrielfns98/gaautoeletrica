package br.com.gaautoeletrica.c4launcher;

import java.util.Locale;

/** Nota de direção econômica (0 a 100) e detecção de arrancadas/freadas fortes. Java puro. */
final class Eco {
    private Eco() {}

    /** km/h ganhos por segundo para contar como arrancada forte (~0,2 g; o 2.0 AT6 faz 0–100 em ~11 s). */
    static final double HARD_ACCEL = 7.5;
    /** km/h perdidos por segundo para contar como freada forte (~0,37 g). */
    static final double HARD_BRAKE = 13.0;
    /** Rotação considerada alta para o 2.0 automático em uso normal. */
    static final double HIGH_RPM = 3200;
    static final double SPEEDING = 120;

    /**
     * Mede a aceleração em janelas de pelo menos 1 s (a velocidade do OBD2 vem em km/h
     * inteiros, então janelas curtas dariam picos falsos) e conta cada arrancada/freada uma vez.
     */
    static final class Detector {
        private double refSpeed = Double.NaN;
        private long refAt;
        private boolean inAccel, inBrake;

        /** @return 1 = começou uma arrancada forte, -1 = começou uma freada forte, 0 = nada */
        int sample(double speed, long now) {
            if (Double.isNaN(speed)) {
                refSpeed = Double.NaN;
                return 0;
            }
            if (Double.isNaN(refSpeed)) {
                refSpeed = speed;
                refAt = now;
                return 0;
            }
            double dt = (now - refAt) / 1000.0;
            if (dt < 1.0) return 0;
            double from = refSpeed;
            refSpeed = speed;
            refAt = now;
            if (dt > 4) return 0; // buraco nos dados
            double a = (speed - from) / dt;
            int ev = 0;
            if (a >= HARD_ACCEL) {
                if (!inAccel) ev = 1;
                inAccel = true;
            } else if (a < HARD_ACCEL / 2) {
                inAccel = false;
            }
            if (-a >= HARD_BRAKE) {
                if (!inBrake) ev = -1;
                inBrake = true;
            } else if (-a < HARD_BRAKE / 2) {
                inBrake = false;
            }
            return ev;
        }
    }

    static final class Score {
        int value;
        String label, tip;
        double penAccel, penBrake, penRpm, penIdle, penSpeed;
    }

    /** Nota da viagem; null se ela for curta demais para avaliar (menos de 1 km ou 2 min rodando). */
    static Score score(Accum a) {
        if (a == null || a.km < 1 || a.drivingSec < 120) return null;
        Score s = new Score();
        double per10 = 10.0 / a.km;
        s.penAccel = Math.min(25, a.hardAccel * per10 * 5);
        s.penBrake = Math.min(20, a.hardBrake * per10 * 5);
        s.penRpm = Math.min(25, a.highRpmSec / a.drivingSec * 150);
        double total = a.drivingSec + a.idleSec;
        // Um pouco de tempo parado é normal (sinal, trânsito); só pesa o excesso.
        s.penIdle = Math.min(15, Math.max(0, a.idleSec / total - 0.20) * 50);
        s.penSpeed = Math.min(15, a.speedingSec / a.drivingSec * 100);
        double v = 100 - s.penAccel - s.penBrake - s.penRpm - s.penIdle - s.penSpeed;
        s.value = (int) Math.round(Math.max(0, Math.min(100, v)));
        s.label = label(s.value);
        double[] p = {s.penAccel, s.penBrake, s.penRpm, s.penIdle, s.penSpeed};
        String[] tips = {
                "Acelere com mais calma: arrancadas fortes gastam mais (e o câmbio AT6 agradece).",
                "Antecipe as freadas: tirar o pé antes economiza combustível e freio.",
                "Muito tempo em rotação alta: pise mais leve para o câmbio trocar de marcha antes.",
                "Muito tempo parado com o motor ligado: em paradas longas, desligue o motor.",
                "Acima de 120 km/h o consumo sobe muito: a 100–110 km/h rende bem mais."};
        int worst = 0;
        for (int i = 1; i < p.length; i++) if (p[i] > p[worst]) worst = i;
        s.tip = p[worst] < 3 ? "Direção econômica. Continue assim!" : tips[worst];
        return s;
    }

    static String label(int v) {
        return v >= 85 ? "Ótima" : v >= 70 ? "Boa" : v >= 50 ? "Regular" : "Precisa melhorar";
    }

    /** Detalhes para mostrar ao tocar na nota. */
    static String details(Accum a) {
        StringBuilder b = new StringBuilder();
        b.append("Arrancadas fortes: ").append(a.hardAccel).append('\n');
        b.append("Freadas fortes: ").append(a.hardBrake).append('\n');
        b.append("Rotação acima de ").append((int) HIGH_RPM).append(" rpm: ").append(pct(a.highRpmSec, a.drivingSec)).append(" do tempo rodando\n");
        b.append("Parado com o motor ligado: ").append(pct(a.idleSec, a.idleSec + a.drivingSec)).append(" do tempo\n");
        double moving = a.kmPerLiterMoving();
        if (a.idleLiters >= 0.01 && moving > 0 && moving < 99) {
            Locale br = new Locale("pt", "BR");
            b.append("Gasto parado: ").append(String.format(br, "%.2f L", a.idleLiters))
                    .append(" · sem ele, a média seria ").append(String.format(br, "%.1f km/L", moving)).append('\n');
        }
        b.append("Acima de ").append((int) SPEEDING).append(" km/h: ").append(pct(a.speedingSec, a.drivingSec)).append(" do tempo rodando\n");
        b.append("Velocidade máxima: ").append((int) Math.round(a.maxSpeed)).append(" km/h");
        return b.toString();
    }

    private static String pct(double part, double total) {
        if (!(total > 0)) return "--";
        return String.format(Locale.ROOT, "%d%%", Math.round(part / total * 100));
    }
}
