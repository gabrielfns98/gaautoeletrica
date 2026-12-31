package br.com.gaautoeletrica.c4launcher;

import java.util.List;

/**
 * Autonomia e "álcool ou gasolina?" a partir do consumo medido no próprio carro. Java puro.
 */
final class FuelPlan {
    private FuelPlan() {}

    /** Tanque do carro escolhido (Car.TANK_L); quem acerta é o Prefs. */
    static double TANK_L = Car.TANK_L[0];
    /** Abaixo disso a média medida ainda não vale (poucos km). */
    static final double MIN_KM = 30;
    /** Reserva: avisa abaixo disto e para de avisar acima de RESERVE_OFF. */
    static final double RESERVE_KM = 80, RESERVE_OFF_KM = 100;

    /** km/L médio medido por combustível nas viagens dadas: {gasolina, etanol}; NaN se rodou pouco. */
    static double[] measured(List<Accum> trips) {
        double[] km = new double[2], l = new double[2];
        for (Accum a : trips) {
            if (a.fuelType != Fuel.GASOLINE && a.fuelType != Fuel.ETHANOL) continue;
            km[a.fuelType] += a.km;
            l[a.fuelType] += a.liters;
        }
        double[] out = new double[2];
        for (int f = 0; f < 2; f++) out[f] = km[f] >= MIN_KM && l[f] > 0.5 ? km[f] / l[f] : Double.NaN;
        return out;
    }

    /**
     * Quanto o etanol rende em relação à gasolina neste motor (≈ 0,70): pela energia de cada
     * combustível e pela calibração de cada um (que corrige o que o app estima).
     */
    static double ethanolToGasoline(double calGas, double calEth) {
        double[] g = Fuel.props(Fuel.GASOLINE, -1), e = Fuel.props(Fuel.ETHANOL, -1);
        double model = (e[0] * e[1]) / (g[0] * g[1]);
        return model * (calGas > 0 && calEth > 0 ? calGas / calEth : 1);
    }

    static final class Advice {
        /** km/L de cada combustível e se foi medido (true) ou estimado. */
        double kmLGas, kmLEth;
        boolean measuredGas, measuredEth;
        /** R$ por km. */
        double costGas, costEth;
        /** Fuel.GASOLINE, Fuel.ETHANOL ou -1 (tanto faz: diferença abaixo de 2%). */
        int best;
        /** Quanto o melhor economiza por km, em % do outro. */
        double savingPct;

        String headline() {
            if (best < 0) return "Tanto faz: os dois custam praticamente o mesmo por km";
            return "Abasteça com " + (best == Fuel.ETHANOL ? "etanol" : "gasolina")
                    + ": " + Math.round(savingPct) + "% mais barato por km";
        }
    }

    static Advice advise(double[] measured, double priceGas, double priceEth, double calGas, double calEth) {
        Advice a = new Advice();
        double r = ethanolToGasoline(calGas, calEth);
        a.measuredGas = !Double.isNaN(measured[Fuel.GASOLINE]);
        a.measuredEth = !Double.isNaN(measured[Fuel.ETHANOL]);
        if (a.measuredGas && a.measuredEth) {
            a.kmLGas = measured[Fuel.GASOLINE];
            a.kmLEth = measured[Fuel.ETHANOL];
        } else if (a.measuredGas) {
            a.kmLGas = measured[Fuel.GASOLINE];
            a.kmLEth = a.kmLGas * r;
        } else if (a.measuredEth) {
            a.kmLEth = measured[Fuel.ETHANOL];
            a.kmLGas = a.kmLEth / r;
        } else {
            a.kmLGas = Car.DEFAULT_GAS;
            a.kmLEth = Car.DEFAULT_GAS * r;
        }
        a.costGas = priceGas / a.kmLGas;
        a.costEth = priceEth / a.kmLEth;
        double hi = Math.max(a.costGas, a.costEth), lo = Math.min(a.costGas, a.costEth);
        a.savingPct = hi > 0 ? (hi - lo) / hi * 100 : 0;
        a.best = a.savingPct < 2 ? -1 : a.costEth < a.costGas ? Fuel.ETHANOL : Fuel.GASOLINE;
        return a;
    }

    /**
     * Litros no tanque: pelo nível do sensor (0–100%) se o carro informar; senão pelo que
     * havia no abastecimento menos o que foi gasto depois. NaN = não dá para saber.
     */
    static double litersLeft(double levelPct, double startLiters, double usedSinceRefuel) {
        if (levelPct >= 0 && levelPct <= 100) return levelPct / 100.0 * TANK_L;
        if (!(startLiters > 0)) return Double.NaN;
        return Math.max(0, startLiters - usedSinceRefuel);
    }

    /**
     * A conta do tanque passou do que havia sem o carro informar o nível: com o carro andando
     * não é tanque vazio, é abastecimento que não foi marcado em ABASTECI.
     */
    static boolean refuelMissed(double levelPct, double startLiters, double usedSinceRefuel) {
        return !(levelPct >= 0 && levelPct <= 100) && startLiters > 0 && usedSinceRefuel >= startLiters;
    }

    /**
     * Autonomia que vale para o aviso de reserva: só com o nível do tanque vindo do carro.
     * Pela conta do consumo o aviso disparava sem parar quando um abastecimento não era marcado.
     */
    static double reserveRangeKm(double levelPct, double rangeKm) {
        return levelPct >= 0 && levelPct <= 100 ? rangeKm : Double.NaN;
    }

    /** km/L para a autonomia: o tanque atual, senão a média medida desse combustível, senão a referência. */
    static double rangeKmL(Accum tank, double[] measured) {
        double t = tank.kmPerLiter();
        if (tank.km >= MIN_KM && t > 0) return t;
        int f = tank.fuelType == Fuel.ETHANOL ? Fuel.ETHANOL : Fuel.GASOLINE;
        if (!Double.isNaN(measured[f])) return measured[f];
        return f == Fuel.ETHANOL ? Car.DEFAULT_ETH : Car.DEFAULT_GAS;
    }
}
