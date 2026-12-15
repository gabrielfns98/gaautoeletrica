package br.com.gaautoeletrica.c4launcher;

/** Acumulador de distância e combustível (uma viagem ou um tanque). Java puro. */
final class Accum {
    double km, liters, seconds;
    /** Litros gastos parado com o motor ligado (abaixo de 3 km/h). */
    double idleLiters;
    long startedAt, lastAt;
    int fuelType;
    /** Para a nota de direção: tempos (s) e contagens desta viagem. */
    double drivingSec, idleSec, highRpmSec, speedingSec, maxSpeed;
    int hardAccel, hardBrake;

    Accum(long now, int fuelType) {
        this.startedAt = now;
        this.lastAt = now;
        this.fuelType = fuelType;
    }

    void add(double dtSeconds, double speedKmh, double litersPerHour, long now) {
        if (!(dtSeconds > 0)) return;
        if (speedKmh > 0) km += speedKmh * dtSeconds / 3600.0;
        if (litersPerHour > 0) {
            liters += litersPerHour * dtSeconds / 3600.0;
            if (speedKmh < 3) idleLiters += litersPerHour * dtSeconds / 3600.0;
        }
        seconds += dtSeconds;
        lastAt = now;
    }

    /**
     * Dados de direção para a nota (só nas viagens).
     * @param event 1 = arrancada forte, -1 = freada forte, 0 = nada (ver {@link Eco.Detector})
     */
    void addDriving(double dtSeconds, double speedKmh, double rpm, int event) {
        if (event > 0) hardAccel++;
        if (event < 0) hardBrake++;
        if (speedKmh > maxSpeed) maxSpeed = speedKmh;
        if (!(dtSeconds > 0)) return;
        if (speedKmh >= 3) {
            drivingSec += dtSeconds;
            if (rpm > Eco.HIGH_RPM) highRpmSec += dtSeconds;
            if (speedKmh > Eco.SPEEDING) speedingSec += dtSeconds;
        } else if (rpm > 300) {
            idleSec += dtSeconds;
        }
    }

    /** km/L sem contar o combustível gasto parado; NaN se não houver dados. */
    double kmPerLiterMoving() {
        double l = liters - idleLiters;
        return l >= 0.02 && km >= 0.05 ? km / l : Double.NaN;
    }

    /** km/L médio; NaN enquanto não houver dados suficientes. */
    double kmPerLiter() {
        return liters >= 0.02 && km >= 0.05 ? km / liters : Double.NaN;
    }

    String serialize() {
        return km + ";" + liters + ";" + seconds + ";" + startedAt + ";" + lastAt + ";" + fuelType
                + ";" + drivingSec + ";" + idleSec + ";" + highRpmSec + ";" + speedingSec + ";" + maxSpeed
                + ";" + hardAccel + ";" + hardBrake + ";" + idleLiters;
    }

    static Accum parse(String s) {
        if (s == null) return null;
        try {
            String[] p = s.split(";");
            Accum a = new Accum(Long.parseLong(p[3]), Integer.parseInt(p[5]));
            a.km = Double.parseDouble(p[0]);
            a.liters = Double.parseDouble(p[1]);
            a.seconds = Double.parseDouble(p[2]);
            a.lastAt = Long.parseLong(p[4]);
            if (p.length >= 13) { // versões até a 2.6 não tinham os dados de direção
                a.drivingSec = Double.parseDouble(p[6]);
                a.idleSec = Double.parseDouble(p[7]);
                a.highRpmSec = Double.parseDouble(p[8]);
                a.speedingSec = Double.parseDouble(p[9]);
                a.maxSpeed = Double.parseDouble(p[10]);
                a.hardAccel = Integer.parseInt(p[11]);
                a.hardBrake = Integer.parseInt(p[12]);
            }
            if (p.length >= 14) a.idleLiters = Double.parseDouble(p[13]); // desde a 2.9.22
            return a;
        } catch (RuntimeException e) {
            return null;
        }
    }
}
