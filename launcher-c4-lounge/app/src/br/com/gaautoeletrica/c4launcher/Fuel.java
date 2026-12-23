package br.com.gaautoeletrica.c4launcher;

/**
 * Cálculo de consumo a partir dos dados do OBD2 (Java puro, sem Android).
 *
 * Sem sensor de fluxo de ar (MAF), o ar admitido é estimado pela pressão do coletor (MAP),
 * rotação e temperatura de admissão ("speed-density"). O resultado é uma estimativa;
 * a calibração no abastecimento corrige o erro sistemático.
 */
final class Fuel {
    private Fuel() {}

    static final int GASOLINE = 0, ETHANOL = 1, AUTO = 2;
    static final String[] NAMES = {"Gasolina", "Etanol", "Automático (sensor do carro)"};

    /** Eficiência volumétrica assumida para o cálculo por MAP, com o motor em carga. */
    static final double VE = 0.80;
    /** Em marcha lenta (vácuo alto) o cilindro enche menos: gás de escape que fica dentro. */
    static final double VE_IDLE = 0.65;

    /**
     * Eficiência volumétrica pela pressão do coletor: 0,65 em marcha lenta (até 30 kPa),
     * subindo até 0,80 a partir de 50 kPa (cidade andando e estrada continuam como antes).
     * Com 0,80 fixo, o carro parado ligado gastava ~1,35 L/h no cálculo; um 2.0 gasta ~1 L/h.
     */
    static double ve(double mapKpa) {
        double t = Math.max(0, Math.min(1, (mapKpa - 30) / 20.0));
        t = t * t * (3 - 2 * t);
        return VE_IDLE + (VE - VE_IDLE) * t;
    }

    // Gasolina pura / etanol hidratado: relação ar-combustível estequiométrica e densidade (g/L).
    private static final double AFR_GAS = 14.7, DENS_GAS = 740;
    private static final double AFR_ETH = 8.4, DENS_ETH = 809;
    /** Gasolina comum vendida no Brasil: 27% de etanol anidro. */
    static final double BR_GASOLINE_ETHANOL_PCT = 27;

    /** Mistura com {@code ethanolPct}% de etanol (em volume): {afr, densidade g/L}. */
    static double[] blend(double ethanolPct) {
        double e = Math.max(0, Math.min(100, ethanolPct)) / 100.0;
        double mg = (1 - e) * DENS_GAS, me = e * DENS_ETH;
        double dens = mg + me;
        double afr = (mg * AFR_GAS + me * AFR_ETH) / dens;
        return new double[]{afr, dens};
    }

    /** Propriedades do combustível escolhido; no modo automático usa o sensor, se houver. */
    static double[] props(int type, double sensorEthanolPct) {
        if (type == ETHANOL) return blend(100);
        if (type == AUTO && sensorEthanolPct >= 0) return blend(sensorEthanolPct);
        return blend(BR_GASOLINE_ETHANOL_PCT);
    }

    /**
     * Correção da calibração num abastecimento de tanque cheio: litros que couberam ÷ litros que o
     * app estimou desde o tanque cheio anterior. Diferença grande (mais de 33% para cima ou 25%
     * para baixo) quase sempre é um abastecimento anterior que não encheu o tanque, ou o app
     * desligado parte do tempo: aí não mexe (NaN).
     */
    static double calibrationRatio(double realLiters, double estimatedLiters) {
        if (!(realLiters > 0) || !(estimatedLiters >= 5)) return Double.NaN;
        double r = realLiters / estimatedLiters;
        return r >= 0.75 && r <= 1.33 ? r : Double.NaN;
    }

    /** Limites da calibração quando ela vem da média da bomba (km do painel): corrige até 2x. */
    static final double CAL_MIN = 0.5, CAL_MAX = 2.0;

    /**
     * Correção pela média da bomba, entre dois tanques cheios com o km do painel: litros por km de
     * verdade (litros que couberam ÷ km do painel) ÷ litros por km que o app estimou nos km que ele
     * acompanhou pelo OBD2. Por comparar médias, vale mesmo se o app ficou desligado em parte do
     * caminho (precisa ter acompanhado pelo menos metade). Diferença acima de 2x quase sempre é km
     * ou litros digitados errado: aí não mexe (NaN).
     */
    static double calibrationRatioByKm(double realLiters, double odoKm, double estLiters, double obdKm) {
        if (!(realLiters >= 10) || !(odoKm >= 60) || !(obdKm >= 30) || !(estLiters >= 3)) return Double.NaN;
        double coverage = obdKm / odoKm;
        if (coverage < 0.5 || coverage > 1.25) return Double.NaN;
        double r = (realLiters / odoKm) / (estLiters / obdKm);
        return r >= 0.5 && r <= 2.0 ? r : Double.NaN;
    }

    /** Calibração "estragada" por um abastecimento antigo (antes da 2.9.17 o limite era 60%–160%). */
    static boolean suspiciousCalibration(double cal) {
        return cal >= 1.4 || cal <= 0.7;
    }

    /** Ar admitido em g/s pelo método speed-density. */
    static double airFromMap(double mapKpa, double rpm, double iatC, double displacementL) {
        double tK = iatC + 273.15;
        return mapKpa * 1000.0 * (displacementL / 1000.0) * ve(mapKpa) * (rpm / 120.0) / (287.05 * tK) * 1000.0;
    }

    /**
     * Litros por hora.
     * @param trimPct soma das correções de combustível curta + longa (%)
     * @param phi     razão de equivalência comandada (1 = estequiométrico)
     * @param cal     fator de calibração (1 = sem correção)
     */
    static double litersPerHour(double airGs, double afr, double densityGL, double trimPct, double phi, double cal) {
        if (!(airGs > 0)) return 0;
        double fuelGs = airGs * phi / afr * (1 + trimPct / 100.0);
        return Math.max(0, fuelGs / densityGL * 3600.0 * cal);
    }
}
