package br.com.gaautoeletrica.c4launcher;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;

/** Totais por mês para o relatório (guarda os últimos 24 meses). Java puro. */
final class Months {
    static final int KEEP = 24;

    static final class Month {
        final int year, month; // month: 0 = janeiro
        double km, liters, seconds, cost, refuelL, refuelCost, scoreKm, scoredKm;
        int trips;

        Month(int year, int month) {
            this.year = year;
            this.month = month;
        }

        int key() { return year * 12 + month; }

        double kmPerLiter() { return liters >= 0.05 && km >= 0.1 ? km / liters : Double.NaN; }

        /** Nota média ponderada pelos km; -1 sem viagens avaliadas. */
        int score() { return scoredKm > 0 ? (int) Math.round(scoreKm / scoredKm) : -1; }
    }

    /** Mais recente primeiro. */
    private final List<Month> list = new ArrayList<>();

    synchronized Month at(long time) {
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(time);
        int y = c.get(Calendar.YEAR), m = c.get(Calendar.MONTH);
        int key = y * 12 + m;
        for (int i = 0; i < list.size(); i++) {
            Month x = list.get(i);
            if (x.key() == key) return x;
            if (x.key() < key) {
                Month n = new Month(y, m);
                list.add(i, n);
                trim();
                return n;
            }
        }
        Month n = new Month(y, m);
        list.add(n);
        trim();
        return n;
    }

    private void trim() { while (list.size() > KEEP) list.remove(list.size() - 1); }

    synchronized void add(long now, double km, double liters, double seconds, double cost) {
        Month m = at(now);
        m.km += km;
        m.liters += liters;
        m.seconds += seconds;
        m.cost += cost;
    }

    /** Uma viagem terminou: conta no mês em que começou; score -1 = sem nota. */
    synchronized void addTrip(long startedAt, double km, int score) {
        Month m = at(startedAt);
        m.trips++;
        if (score >= 0) {
            m.scoreKm += score * km;
            m.scoredKm += km;
        }
    }

    synchronized void addRefuel(long now, double liters, double cost) {
        Month m = at(now);
        m.refuelL += liters;
        m.refuelCost += cost;
    }

    synchronized List<Month> snapshot() { return new ArrayList<>(list); }

    synchronized String serialize() {
        StringBuilder b = new StringBuilder();
        for (Month m : list) {
            if (b.length() > 0) b.append('|');
            b.append(m.year).append(';').append(m.month).append(';').append(m.km).append(';').append(m.liters)
                    .append(';').append(m.seconds).append(';').append(m.cost).append(';').append(m.refuelL)
                    .append(';').append(m.refuelCost).append(';').append(m.scoreKm).append(';').append(m.scoredKm)
                    .append(';').append(m.trips);
        }
        return b.toString();
    }

    static Months parse(String s) {
        Months out = new Months();
        if (s == null || s.isEmpty()) return out;
        for (String e : s.split("\\|")) {
            try {
                String[] p = e.split(";");
                Month m = new Month(Integer.parseInt(p[0]), Integer.parseInt(p[1]));
                m.km = Double.parseDouble(p[2]);
                m.liters = Double.parseDouble(p[3]);
                m.seconds = Double.parseDouble(p[4]);
                m.cost = Double.parseDouble(p[5]);
                m.refuelL = Double.parseDouble(p[6]);
                m.refuelCost = Double.parseDouble(p[7]);
                m.scoreKm = Double.parseDouble(p[8]);
                m.scoredKm = Double.parseDouble(p[9]);
                m.trips = Integer.parseInt(p[10]);
                out.list.add(m);
            } catch (RuntimeException ignored) {
            }
        }
        java.util.Collections.sort(out.list, new java.util.Comparator<Month>() {
            @Override public int compare(Month a, Month b) { return b.key() - a.key(); }
        });
        out.trim();
        return out;
    }

    static final String[] NAMES = {"janeiro", "fevereiro", "março", "abril", "maio", "junho", "julho",
            "agosto", "setembro", "outubro", "novembro", "dezembro"};

    static String name(Month m) {
        String n = NAMES[m.month];
        return Character.toUpperCase(n.charAt(0)) + n.substring(1) + " de " + m.year;
    }
}
