package br.com.gaautoeletrica.c4launcher;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Consumo medido na bomba, para quem não tem OBD2 (e como conferência para quem tem):
 * a cada "Abasteci" a pessoa informa os km do painel e os litros. Entre dois tanques cheios,
 * km rodados ÷ litros que entraram = média real daquele tanque.
 */
final class PumpLog {
    static final int MAX = 40;

    static final class Fill {
        final long at;
        final double odo;      // km do painel; NaN se não informado
        final double liters;   // litros que entraram; 0 se não informado
        final boolean full;
        final int fuel;

        Fill(long at, double odo, double liters, boolean full, int fuel) {
            this.at = at;
            this.odo = odo;
            this.liters = liters;
            this.full = full;
            this.fuel = fuel;
        }
    }

    /** Um tanque medido: de um tanque cheio até o seguinte. */
    static final class Tank {
        final double km, liters;
        final long at;

        Tank(double km, double liters, long at) {
            this.km = km;
            this.liters = liters;
            this.at = at;
        }

        double kmPerLiter() { return km / liters; }
    }

    final List<Fill> fills = new ArrayList<>();

    static PumpLog parse(String s) {
        PumpLog log = new PumpLog();
        if (s == null || s.isEmpty()) return log;
        for (String part : s.split("\\|")) {
            String[] f = part.split(";");
            if (f.length < 5) continue;
            try {
                log.fills.add(new Fill(Long.parseLong(f[0]), Double.parseDouble(f[1]), Double.parseDouble(f[2]),
                        "1".equals(f[3]), Integer.parseInt(f[4])));
            } catch (NumberFormatException ignored) {
            }
        }
        return log;
    }

    String serialize() {
        StringBuilder b = new StringBuilder();
        for (Fill f : fills) {
            if (b.length() > 0) b.append('|');
            b.append(f.at).append(';').append(String.format(Locale.US, "%.1f", f.odo)).append(';')
                    .append(String.format(Locale.US, "%.2f", f.liters)).append(';').append(f.full ? '1' : '0')
                    .append(';').append(f.fuel);
        }
        return b.toString();
    }

    /** Maior km do painel já informado (NaN se nenhum). */
    double lastOdo() {
        double m = Double.NaN;
        for (Fill f : fills) if (!Double.isNaN(f.odo) && (Double.isNaN(m) || f.odo > m)) m = f.odo;
        return m;
    }

    /** O km informado serve? Tem que ser maior que o último (e não um salto absurdo). */
    boolean odoOk(double odo) {
        if (Double.isNaN(odo) || odo <= 0) return false;
        double last = lastOdo();
        return Double.isNaN(last) || (odo > last && odo - last < 3000);
    }

    /**
     * km do painel rodados desde o abastecimento que começou o tanque atual do computador de bordo
     * (o que começou em {@code tankStartedAt}), se ele foi de tanque cheio e teve o km informado.
     * NaN se não der para saber.
     */
    double kmSinceFull(double odoNow, long tankStartedAt) {
        if (fills.isEmpty() || Double.isNaN(odoNow)) return Double.NaN;
        Fill last = fills.get(fills.size() - 1);
        if (!last.full || Double.isNaN(last.odo) || Math.abs(last.at - tankStartedAt) > 120000) return Double.NaN;
        double d = odoNow - last.odo;
        return d > 0 ? d : Double.NaN;
    }

    /**
     * Abasteceu e não anotou (o "SÓ ZERAR"): entra um abastecimento sem litros, e a média da bomba
     * recomeça no próximo tanque cheio com km, em vez de dividir os km de dois tanques pelos
     * litros de um só.
     */
    void unlogged(long at, int fuel) {
        if (!fills.isEmpty()) add(new Fill(at, Double.NaN, 0, false, fuel));
    }

    void add(Fill f) {
        fills.add(f);
        while (fills.size() > MAX) fills.remove(0);
    }

    /**
     * Tanques medidos, do mais antigo ao mais novo. Conta de um tanque cheio com km até o
     * próximo tanque cheio com km; os abastecimentos no meio entram na soma dos litros e
     * precisam ter os litros informados.
     */
    List<Tank> tanks() {
        List<Tank> out = new ArrayList<>();
        int start = -1;
        for (int i = 0; i < fills.size(); i++) {
            Fill f = fills.get(i);
            boolean anchor = f.full && !Double.isNaN(f.odo);
            if (start >= 0) {
                if (f.liters <= 0) {
                    // Sem os litros não dá para fechar a conta: recomeça daqui se for um ponto válido.
                    start = anchor ? i : -1;
                    continue;
                }
                if (anchor) {
                    double liters = 0;
                    for (int k = start + 1; k <= i; k++) liters += fills.get(k).liters;
                    double km = f.odo - fills.get(start).odo;
                    double kml = km / liters;
                    if (km > 0 && kml >= 2 && kml <= 40) out.add(new Tank(km, liters, f.at));
                }
            }
            if (anchor) start = i;
        }
        return out;
    }

    /** O último tanque medido, ou null. */
    Tank lastTank() {
        List<Tank> t = tanks();
        return t.isEmpty() ? null : t.get(t.size() - 1);
    }

    /** Média dos últimos {@code n} tanques: {km/L, quantos tanques}, ou null. */
    double[] average(int n) {
        List<Tank> t = tanks();
        if (t.isEmpty()) return null;
        double km = 0, l = 0;
        int used = 0;
        for (int i = t.size() - 1; i >= 0 && used < n; i--, used++) {
            km += t.get(i).km;
            l += t.get(i).liters;
        }
        return new double[]{km / l, used};
    }
}
