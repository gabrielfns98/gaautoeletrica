package br.com.gaautoeletrica.c4launcher;

import java.util.Locale;

/**
 * Alertas a partir das leituras do OBD2: motor esquentando, bateria/alternador,
 * luz de injeção acesa e rotação alta com o motor frio. Java puro (testável no PC).
 */
final class Alerts {
    /** Ligam e desligam em pontos diferentes para não ficar piscando. */
    static final double HOT_ON = 108, HOT_OFF = 103;
    static final double LOW_V_ON = 12.8, LOW_V_OFF = 13.2, HIGH_V_ON = 15.2, HIGH_V_OFF = 14.9;
    static final double COLD = 55, COLD_RPM = 3500;
    /** A tensão baixa precisa durar um tempo (partida e ventoinha derrubam por instantes). */
    static final long LOW_V_MS = 20000;
    /** A alta também: uma leitura solta errada não pode acusar o alternador. */
    static final long HIGH_V_MS = 20000;
    /** Correção máxima da tensão: adaptador mais errado que isso é melhor desligar os avisos de tensão. */
    static final double MAX_VOLTS_FIX = 3;
    /** Faixa da tensão certa que a pessoa pode informar (carro 12 V, motor ligado ou desligado). */
    static final double FIX_MIN_V = 9, FIX_MAX_V = 16;

    private boolean hot, lowV, highV;
    private long lowVSince = -1, highVSince = -1;
    /** Avisos de tensão ligados (adaptador que mede a tensão errado: a pessoa pode desligar só eles). */
    private boolean voltageAlerts = true;

    void setVoltageAlerts(boolean on) { voltageAlerts = on; }

    /** Tensão lida mais a correção que a pessoa informou (diferença fixa, em volts). */
    static double fixVolts(double raw, double fix) {
        return Double.isNaN(raw) ? raw : raw + fix;
    }

    /**
     * Diferença para a tensão lida pelo adaptador virar a certa (a do indicador da central ou de um
     * voltímetro), em centésimos de volt; NaN sem leitura, com número fora de 9–16 V ou se a
     * diferença passar de 3 V.
     */
    static double voltsFix(double raw, double real) {
        if (Double.isNaN(raw) || Double.isNaN(real) || real < FIX_MIN_V || real > FIX_MAX_V) return Double.NaN;
        double fix = Math.round((real - raw) * 100) / 100.0;
        return Math.abs(fix) <= MAX_VOLTS_FIX ? fix : Double.NaN;
    }
    private String active;

    /** Alerta atual (o mais grave) ou null. */
    String active() { return active; }

    /** Atualiza com uma leitura. Devolve o texto quando um alerta NOVO começa (para avisar), senão null. */
    String update(ObdEngine.Reading r, long now) { return update(r, now, Double.NaN, null); }

    private boolean reserve;

    /**
     * @param rangeKm autonomia pelo nível do tanque que o carro informa (NaN = não sabe: não avisa reserva)
     * @param fuelHint combustível que compensa ("etanol"/"gasolina") para a dica da reserva, ou null
     */
    String update(ObdEngine.Reading r, long now, double rangeKm, String fuelHint) {
        boolean running = r.rpm > 500;
        if (!Double.isNaN(rangeKm)) {
            if (rangeKm < FuelPlan.RESERVE_KM) reserve = true;
            else if (rangeKm > FuelPlan.RESERVE_OFF_KM) reserve = false;
        } else {
            reserve = false;
        }

        if (!Double.isNaN(r.coolant)) {
            if (r.coolant >= HOT_ON) hot = true;
            else if (r.coolant <= HOT_OFF) hot = false;
        }

        if (!voltageAlerts) {
            lowVSince = highVSince = -1;
            lowV = highV = false;
        } else if (running && !Double.isNaN(r.volts) && r.volts > 5) {
            if (r.volts < LOW_V_ON) {
                if (lowVSince < 0) lowVSince = now;
                if (now - lowVSince >= LOW_V_MS) lowV = true;
            } else {
                lowVSince = -1;
                if (r.volts >= LOW_V_OFF) lowV = false;
            }
            if (r.volts >= HIGH_V_ON) {
                if (highVSince < 0) highVSince = now;
                if (now - highVSince >= HIGH_V_MS) highV = true;
            } else {
                highVSince = -1;
                if (r.volts <= HIGH_V_OFF) highV = false;
            }
        } else if (!running) {
            // Motor desligado: bateria abaixo de 12,8 V é normal, não é alternador.
            lowVSince = highVSince = -1;
            lowV = false;
            highV = false;
        }

        boolean cold = running && !Double.isNaN(r.coolant) && r.coolant < COLD && r.rpm > COLD_RPM;

        String next;
        if (hot) {
            next = String.format(Locale.ROOT, "Motor esquentando: %.0f °C. Pare em local seguro e desligue o motor", r.coolant);
        } else if (lowV) {
            next = String.format(new Locale("pt", "BR"), "Bateria/alternador: %.1f V com o motor ligado (normal 13,5–14,7 V)", r.volts);
        } else if (highV) {
            next = String.format(new Locale("pt", "BR"), "Tensão alta: %.1f V (regulador do alternador?)", r.volts);
        } else if (r.mil) {
            next = "Luz de injeção acesa" + (r.dtcCount > 0 ? " (" + r.dtcCount + (r.dtcCount == 1 ? " código)" : " códigos)") : "")
                    + ". Toque em FALHAS para ver";
        } else if (reserve) {
            next = String.format(Locale.ROOT, "Reserva: ≈ %.0f km de autonomia", Math.max(0, rangeKm))
                    + (fuelHint != null ? ". Compensa abastecer com " + fuelHint : "");
        } else if (cold) {
            next = String.format(Locale.ROOT, "Motor frio (%.0f °C): evite passar de 3.000 rpm", r.coolant);
        } else {
            next = null;
        }

        String old = active;
        active = next;
        if (next == null) return null;
        // Novo alerta = mudou de tipo (não só o número da temperatura/tensão).
        return old == null || !kind(old).equals(kind(next)) ? next : null;
    }

    void reset() {
        hot = lowV = highV = reserve = false;
        lowVSince = highVSince = -1;
        active = null;
    }

    /** Tipo do alerta: o começo do texto ("Motor esqu", "Bateria/al", "Luz de inj"...). */
    private static String kind(String s) { return s.length() > 10 ? s.substring(0, 10) : s; }
}
