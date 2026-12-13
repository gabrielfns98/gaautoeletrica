package br.com.gaautoeletrica.c4launcher;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.ArrayList;
import java.util.List;

/**
 * Viagem atual, tanque atual (desde o último abastecimento) e histórico de viagens.
 * Compartilhado entre o serviço OBD2 e as telas (mesmo processo).
 */
final class TripStore {
    /** Ficar mais que isso sem dados = carro desligado: a próxima conexão começa outra viagem. */
    static final long NEW_TRIP_GAP_MS = 20 * 60 * 1000L;
    private static final int MAX_HISTORY = 60;
    private static TripStore instance;

    private final SharedPreferences sp;
    Accum trip, tank;
    final List<Accum> history = new ArrayList<>(); // mais recente primeiro
    private boolean dirty;

    static synchronized TripStore get(Context c) {
        if (instance == null) instance = new TripStore(c.getApplicationContext());
        return instance;
    }

    private TripStore(Context c) {
        sp = c.getSharedPreferences("c4trips", Context.MODE_PRIVATE);
        long now = System.currentTimeMillis();
        int fuel = new Prefs(c).fuelType();
        trip = Accum.parse(sp.getString("trip", null));
        tank = Accum.parse(sp.getString("tank", null));
        if (trip == null) trip = new Accum(now, fuel);
        if (tank == null) tank = new Accum(now, fuel);
        String h = sp.getString("history", "");
        for (String s : h.split("\\|")) {
            Accum a = Accum.parse(s);
            if (a != null) history.add(a);
        }
    }

    synchronized void add(double dt, double speed, double lph, long now) {
        trip.add(dt, speed, lph, now);
        tank.add(dt, speed, lph, now);
        dirty = true;
    }

    /** Chamado a cada nova conexão: se o carro ficou desligado, fecha a viagem anterior. */
    synchronized void onConnected(long now, int fuel) {
        if (now - trip.lastAt > NEW_TRIP_GAP_MS) closeTrip(now, fuel);
    }

    synchronized void resetTrip(long now, int fuel) {
        closeTrip(now, fuel);
        save();
    }

    private void closeTrip(long now, int fuel) {
        if (trip.km >= 0.3) {
            history.add(0, trip);
            while (history.size() > MAX_HISTORY) history.remove(history.size() - 1);
        }
        trip = new Accum(now, fuel);
        dirty = true;
    }

    /**
     * Novo abastecimento. Se {@code realLiters} vier preenchido e houver estimativa suficiente,
     * ajusta a calibração do combustível que estava no tanque.
     * @return razão real/estimado aplicada, ou NaN se não calibrou
     */
    synchronized double refuel(Prefs prefs, double realLiters, int newFuel, long now) {
        double ratio = Double.NaN;
        int oldFuel = tank.fuelType;
        if (realLiters > 0 && tank.liters >= 5 && oldFuel != Fuel.AUTO) {
            ratio = realLiters / tank.liters;
            ratio = Math.max(0.6, Math.min(1.6, ratio));
            double cal = prefs.calibration(oldFuel) * ratio;
            prefs.setCalibration(oldFuel, Math.max(0.5, Math.min(2.0, cal)));
        }
        tank = new Accum(now, newFuel);
        trip.fuelType = newFuel;
        dirty = true;
        save();
        return ratio;
    }

    /** Soma das viagens dos últimos {@code days} dias (inclui a atual): {km, litros}. */
    synchronized double[] lastDays(int days, long now) {
        long from = now - days * 24L * 3600 * 1000;
        double km = 0, l = 0;
        List<Accum> all = new ArrayList<>(history);
        all.add(trip);
        for (Accum a : all) {
            if (a.lastAt >= from) {
                km += a.km;
                l += a.liters;
            }
        }
        return new double[]{km, l};
    }

    synchronized List<Accum> historySnapshot() { return new ArrayList<>(history); }

    /** Histórico mais a viagem atual (para médias por combustível). */
    synchronized List<Accum> allTrips() {
        List<Accum> all = new ArrayList<>(history);
        all.add(trip);
        return all;
    }

    synchronized Accum tankSnapshot() { return tank; }

    synchronized void saveIfDirty() { if (dirty) save(); }

    synchronized void save() {
        StringBuilder h = new StringBuilder();
        for (Accum a : history) {
            if (h.length() > 0) h.append('|');
            h.append(a.serialize());
        }
        sp.edit().putString("trip", trip.serialize()).putString("tank", tank.serialize())
                .putString("history", h.toString()).apply();
        dirty = false;
    }
}
