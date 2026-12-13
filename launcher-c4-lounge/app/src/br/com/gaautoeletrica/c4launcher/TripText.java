package br.com.gaautoeletrica.c4launcher;

/** Textos do resumo de viagem (usado pelo serviço, pela tela inicial e pelo computador de bordo). */
final class TripText {
    private TripText() {}

    static String summary(Accum t, Prefs prefs) {
        Eco.Score sc = Eco.score(t);
        double cost = t.liters * prefs.price(t.fuelType);
        String fuel = t.fuelType == Fuel.ETHANOL ? "etanol" : t.fuelType == Fuel.GASOLINE ? "gasolina" : "combustível";
        StringBuilder b = new StringBuilder();
        b.append(Ui.num(t.km, 1)).append(" km · ").append(Ui.duration(t.seconds))
                .append(" · média ").append(Ui.num(t.kmPerLiter(), 1)).append(" km/L\n");
        b.append(Ui.num(t.liters, 2)).append(" L de ").append(fuel).append(" · ").append(Ui.money(cost));
        if (t.km >= 1) b.append(" (").append(Ui.money(cost / t.km)).append(" por km)");
        if (t.seconds > 60) {
            b.append("\nVelocidade média ").append(Ui.num(t.km / (t.seconds / 3600.0), 0)).append(" km/h");
            if (t.maxSpeed > 0) b.append(" · máxima ").append(Ui.num(t.maxSpeed, 0)).append(" km/h");
        }
        if (sc != null) {
            b.append("\n\nNota de direção: ").append(sc.value).append(" (").append(sc.label).append(")\n").append(sc.tip);
        }
        return b.toString();
    }

    /** Versão curta para falar quando o motor desliga. */
    static String spoken(Accum t, Prefs prefs) {
        Eco.Score sc = Eco.score(t);
        StringBuilder b = new StringBuilder("Fim da viagem: ");
        b.append(Ui.num(t.km, 1)).append(" km");
        double avg = t.kmPerLiter();
        if (!Double.isNaN(avg)) b.append(", média de ").append(Ui.num(avg, 1)).append(" km/L");
        b.append(", custo de ").append(Ui.money(t.liters * prefs.price(t.fuelType))).append('.');
        if (sc != null) b.append(" Nota de direção ").append(sc.value).append('.');
        return b.toString();
    }
}
