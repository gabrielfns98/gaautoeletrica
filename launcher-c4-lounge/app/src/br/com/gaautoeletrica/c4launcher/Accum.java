package br.com.gaautoeletrica.c4launcher;

/** Acumulador de distância e combustível (uma viagem ou um tanque). Java puro. */
final class Accum {
    double km, liters, seconds;
    long startedAt, lastAt;
    int fuelType;

    Accum(long now, int fuelType) {
        this.startedAt = now;
        this.lastAt = now;
        this.fuelType = fuelType;
    }

    void add(double dtSeconds, double speedKmh, double litersPerHour, long now) {
        if (!(dtSeconds > 0)) return;
        if (speedKmh > 0) km += speedKmh * dtSeconds / 3600.0;
        if (litersPerHour > 0) liters += litersPerHour * dtSeconds / 3600.0;
        seconds += dtSeconds;
        lastAt = now;
    }

    /** km/L médio; NaN enquanto não houver dados suficientes. */
    double kmPerLiter() {
        return liters >= 0.02 && km >= 0.05 ? km / liters : Double.NaN;
    }

    String serialize() {
        return km + ";" + liters + ";" + seconds + ";" + startedAt + ";" + lastAt + ";" + fuelType;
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
            return a;
        } catch (RuntimeException e) {
            return null;
        }
    }
}
