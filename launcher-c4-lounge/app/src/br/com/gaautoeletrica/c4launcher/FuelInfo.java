package br.com.gaautoeletrica.c4launcher;

import java.util.List;

/** Autonomia e "álcool ou gasolina?" com os dados salvos no aparelho (ponte Android para o {@link FuelPlan}). */
final class FuelInfo {
    /** Litros no tanque e km que ainda dá para rodar (NaN = não sabe: falta um ABASTECI de tanque cheio). */
    double litersLeft = Double.NaN, rangeKm = Double.NaN;
    /** Autonomia para o aviso de reserva: só com o nível vindo do carro (NaN = não avisa). */
    double reserveKm = Double.NaN;
    /** A conta do tanque zerou sem o carro informar o nível: abastecimento que não foi marcado. */
    boolean refuelMissed;
    FuelPlan.Advice advice;

    static FuelInfo get(Prefs prefs, TripStore store, ObdEngine.Reading r) {
        FuelInfo fi = new FuelInfo();
        List<Accum> trips = store.allTrips();
        double[] measured = FuelPlan.measured(trips);
        fi.advice = FuelPlan.advise(measured, prefs.price(Fuel.GASOLINE), prefs.price(Fuel.ETHANOL),
                prefs.calibration(Fuel.GASOLINE), prefs.calibration(Fuel.ETHANOL));
        Accum tank = store.tankSnapshot();
        double level = r == null ? Double.NaN : r.fuelLevel;
        fi.litersLeft = FuelPlan.litersLeft(level, prefs.tankStartLiters(), tank.liters);
        if (FuelPlan.refuelMissed(level, prefs.tankStartLiters(), tank.liters)) {
            fi.refuelMissed = true;
            fi.litersLeft = Double.NaN; // "0 L" com o carro andando não é verdade
        }
        if (!Double.isNaN(fi.litersLeft)) fi.rangeKm = fi.litersLeft * FuelPlan.rangeKmL(tank, measured);
        fi.reserveKm = FuelPlan.reserveRangeKm(level, fi.rangeKm);
        return fi;
    }

    /** "R$ 0,61/km (7,0 km/L medido)" de um combustível. */
    static String costLine(FuelPlan.Advice a, int fuel) {
        boolean eth = fuel == Fuel.ETHANOL;
        return Ui.money(eth ? a.costEth : a.costGas) + "/km (" + Ui.num(eth ? a.kmLEth : a.kmLGas, 1) + " km/L "
                + ((eth ? a.measuredEth : a.measuredGas) ? "medido" : "estimado") + ")";
    }
}
