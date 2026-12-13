package br.com.gaautoeletrica.c4launcher;

import java.util.Calendar;
import java.util.TimeZone;

/** Nascer e pôr do sol (algoritmo do Almanac for Computers, precisão de poucos minutos). Java puro. */
final class Sun {
    private Sun() {}

    /** Brasília, para quando o GPS nunca deu posição. */
    static final double DEFAULT_LAT = -15.8, DEFAULT_LON = -47.9;
    /** Escurece de fato uns minutos depois do pôr do sol (e clareia depois do nascer). */
    static final double MARGIN_H = 0.25;

    /** Hora UTC (0–24) do nascer (rise = true) ou do pôr do sol; NaN se não houver nesse dia. */
    static double utcHour(boolean rise, int dayOfYear, double lat, double lon) {
        double lngHour = lon / 15;
        double t = dayOfYear + ((rise ? 6 : 18) - lngHour) / 24;
        double m = 0.9856 * t - 3.289;
        double l = norm(m + 1.916 * sin(m) + 0.020 * sin(2 * m) + 282.634);
        double ra = norm(Math.toDegrees(Math.atan(0.91764 * Math.tan(Math.toRadians(l)))));
        ra += Math.floor(l / 90) * 90 - Math.floor(ra / 90) * 90;
        ra /= 15;
        double sinDec = 0.39782 * sin(l);
        double cosDec = Math.cos(Math.asin(sinDec));
        double cosH = (Math.cos(Math.toRadians(90.833)) - sinDec * sin(lat)) / (cosDec * Math.cos(Math.toRadians(lat)));
        if (cosH > 1 || cosH < -1) return Double.NaN;
        double h = Math.toDegrees(Math.acos(cosH));
        if (rise) h = 360 - h;
        h /= 15;
        double tt = h + ra - 0.06571 * t - 6.622;
        double ut = (tt - lngHour) % 24;
        return ut < 0 ? ut + 24 : ut;
    }

    /** Está escuro agora (depois do pôr do sol e antes do nascer, com a margem)? */
    static boolean isNight(long nowMs, double lat, double lon) {
        Calendar c = Calendar.getInstance(TimeZone.getTimeZone("UTC"));
        c.setTimeInMillis(nowMs);
        int doy = c.get(Calendar.DAY_OF_YEAR);
        double h = c.get(Calendar.HOUR_OF_DAY) + c.get(Calendar.MINUTE) / 60.0;
        double rise = utcHour(true, doy, lat, lon), set = utcHour(false, doy, lat, lon);
        if (Double.isNaN(rise) || Double.isNaN(set)) return false;
        double from = (rise + MARGIN_H) % 24, to = (set + MARGIN_H) % 24;
        boolean day = from < to ? h >= from && h < to : h >= from || h < to;
        return !day;
    }

    private static double sin(double deg) { return Math.sin(Math.toRadians(deg)); }

    private static double norm(double deg) {
        double d = deg % 360;
        return d < 0 ? d + 360 : d;
    }
}
