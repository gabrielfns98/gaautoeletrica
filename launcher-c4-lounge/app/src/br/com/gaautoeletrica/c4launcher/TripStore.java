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
    /** Totais por mês (relatório) e km rodados desde a instalação (odômetro da manutenção). */
    final Months months;
    private double totalKm;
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
        months = Months.parse(sp.getString("months", null));
        totalKm = sp.getFloat("total_km", 0f);
        String h = sp.getString("history", "");
        for (String s : h.split("\\|")) {
            Accum a = Accum.parse(s);
            if (a != null) history.add(a);
        }
        fixCalibration(new Prefs(c)); // depois de ler tudo: save() grava o histórico também
    }

    synchronized void add(double dt, double speed, double lph, long now) {
        add(dt, speed, Double.NaN, lph, now, 0, 0);
    }

    /**
     * Uma leitura do OBD2.
     * @param event arrancada (1) / freada (-1) forte, para a nota de direção
     * @param price preço do litro agora, para o gasto do mês
     */
    synchronized void add(double dt, double speed, double rpm, double lph, long now, int event, double price) {
        double km0 = trip.km, l0 = trip.liters;
        trip.add(dt, speed, lph, now);
        tank.add(dt, speed, lph, now);
        trip.addDriving(dt, speed, rpm, event);
        double dKm = trip.km - km0, dL = trip.liters - l0;
        totalKm += dKm;
        if (dt > 0) months.add(now, dKm, dL, dt, dL * price);
        dirty = true;
    }

    /** km rodados (pelo OBD2) desde que o app começou a contar. */
    synchronized double totalKm() { return totalKm; }

    synchronized void addRefuel(long now, double liters, double cost) {
        months.addRefuel(now, liters, cost);
        dirty = true;
    }

    /** Chamado a cada nova conexão: se o carro ficou desligado, fecha a viagem anterior. */
    synchronized void onConnected(long now, int fuel) {
        if (now - trip.lastAt > NEW_TRIP_GAP_MS) closeTrip(now, fuel);
    }

    /** A viagem atual já foi mostrada no resumo até esta distância (para não repetir). */
    double summaryKm = -1;

    synchronized void resetTrip(long now, int fuel) {
        closeTrip(now, fuel);
        save();
    }

    private void closeTrip(long now, int fuel) {
        if (trip.km >= 0.3) {
            Eco.Score sc = Eco.score(trip);
            months.addTrip(trip.startedAt, trip.km, sc == null ? -1 : sc.value);
            history.add(0, trip);
            while (history.size() > MAX_HISTORY) history.remove(history.size() - 1);
        }
        trip = new Accum(now, fuel);
        summaryKm = -1;
        dirty = true;
    }

    /**
     * Até a 2.9.16 um "Abasteci" com tanque cheio calibrava mesmo sem o tanque anterior ter
     * começado cheio, e a calibração podia ir a 160%: o consumo mostrado ficava bem pior que o
     * real. Volta essa calibração para 100% e corrige os litros do tanque atual (uma vez).
     */
    private void fixCalibration(Prefs prefs) {
        if (prefs.calFixDone()) return;
        for (int f : new int[]{Fuel.GASOLINE, Fuel.ETHANOL}) {
            double cal = prefs.calibration(f);
            if (!Fuel.suspiciousCalibration(cal)) continue;
            prefs.setCalibration(f, 1);
            if (tank.fuelType == f) {
                tank.liters /= cal;
                if (trip.startedAt >= tank.startedAt) trip.liters /= cal;
                dirty = true;
            }
        }
        prefs.setCalFixDone();
        if (dirty) save();
    }

    /**
     * Novo abastecimento. Calibra o combustível que estava no tanque só quando este e o anterior
     * foram de tanque cheio. Com o km do painel nos dois, compara a média real da bomba com a do app
     * e corrige até 2x; sem ele, compara os litros e só aceita diferença de até ~33%.
     * @param odoKm km do painel rodados desde o tanque cheio anterior (NaN se não informados)
     * @return {fator aplicado ou NaN, razão real/estimado em litros ou NaN, 1 se foi pela média da bomba,
     *          1 se só vieram os litros e a calibração (que veio da bomba) ficou como estava}
     */
    synchronized double[] refuel(Prefs prefs, double realLiters, boolean full, int newFuel, long now, double odoKm) {
        double applied = Double.NaN, raw = Double.NaN;
        boolean byKm = false, keptPump = false;
        int oldFuel = tank.fuelType;
        if (full && realLiters > 0 && tank.liters >= 5) raw = realLiters / tank.liters;
        if (full && prefs.tankStartedFull() && oldFuel != Fuel.AUTO) {
            double ratio = Fuel.calibrationRatioByKm(realLiters, odoKm, tank.liters, tank.km);
            byKm = !Double.isNaN(ratio);
            if (!byKm) {
                // Só os litros (sem o km do painel) erram quando o app ficou desligado parte do
                // caminho: não mexem numa calibração que veio da média da bomba.
                if (prefs.calFromPump(oldFuel)) keptPump = true;
                else ratio = Fuel.calibrationRatio(realLiters, tank.liters);
            }
            if (!Double.isNaN(ratio)) {
                double cur = prefs.calibration(oldFuel);
                // Pela média da bomba pode ir até 2x; só pelos litros fica entre 70% e 140%.
                double lo = byKm ? Fuel.CAL_MIN : 0.7, hi = byKm ? Fuel.CAL_MAX : 1.4;
                double cal = Math.max(lo, Math.min(hi, cur * ratio));
                prefs.setCalibration(oldFuel, cal);
                if (byKm) prefs.setCalFromPump(oldFuel, true);
                applied = cal / cur;
            }
        }
        prefs.setTankStartedFull(full);
        tank = new Accum(now, newFuel);
        trip.fuelType = newFuel;
        dirty = true;
        save();
        return new double[]{applied, raw, byKm ? 1 : 0, keptPump ? 1 : 0};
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

    /**
     * Zera a conta "desde o abastecimento" sem calibrar nada: abastecimento que não foi marcado
     * na hora. O tanque novo não conta como cheio, para a calibração não comparar contas erradas.
     */
    synchronized void newTank(Prefs prefs, long now) {
        prefs.setTankStartedFull(false);
        tank = new Accum(now, prefs.fuelType());
        dirty = true;
        save();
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
                .putString("history", h.toString()).putString("months", months.serialize())
                .putFloat("total_km", (float) totalKm).apply();
        dirty = false;
    }
}
