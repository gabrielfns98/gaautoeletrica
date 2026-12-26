package br.com.gaautoeletrica.c4launcher;

import java.text.NumberFormat;
import java.util.Calendar;
import java.util.Locale;

/**
 * Lembretes de manutenção por km e por tempo. Java puro.
 * No C4 Lounge, intervalos sugeridos para o 2.0 16V Flex automático em uso misto/severo
 * (cidade, trânsito, flex); nos outros carros, intervalos comuns de carro flex, sem peças de um
 * modelo só (câmbio AT6). Todos podem ser mudados pelo usuário.
 */
final class Maint {
    private Maint() {}

    static final int OK = 0, SOON = 1, OVERDUE = 2, UNKNOWN = -1;
    static final long DAY = 24L * 3600 * 1000;

    static final class Item {
        final String key, name, shortName;
        int everyKm, everyMonths;
        /** km do painel e data da última troca; -1 / 0 = não informado. */
        double lastKm = -1;
        long lastAt;

        Item(String key, String name, String shortName, int everyKm, int everyMonths) {
            this.key = key;
            this.name = name;
            this.shortName = shortName;
            this.everyKm = everyKm;
            this.everyMonths = everyMonths;
        }
    }

    /** Padrões do carro escolhido: os do C4 Lounge só nele (Car.C4), os comuns nos outros. */
    static Item[] defaults() {
        return Car.C4 ? c4Lounge() : generic();
    }

    /** De onde vêm os intervalos sugeridos, para o texto embaixo da lista. */
    static String note() {
        return Car.C4
                ? "Intervalos sugeridos para o 2.0 Flex automático em uso severo (cidade, trânsito, álcool/gasolina). "
                        + "Confira o manual e o seu mecânico e mude o que quiser tocando no item."
                : "Intervalos comuns de carro flex em uso severo (cidade, trânsito, álcool/gasolina). Cada carro tem "
                        + "os seus: confira o manual e o seu mecânico e mude o que quiser tocando no item.";
    }

    private static Item[] generic() {
        return new Item[]{
                new Item("oleo", "Óleo do motor e filtro de óleo", "Óleo do motor", 10000, 12),
                new Item("ar", "Filtro de ar do motor", "Filtro de ar", 20000, 24),
                new Item("comb", "Filtro de combustível", "Filtro de combustível", 20000, 24),
                new Item("cabine", "Filtro do ar-condicionado (cabine)", "Filtro de cabine", 10000, 12),
                new Item("velas", "Velas de ignição", "Velas", 30000, 36),
                new Item("correia", "Correia dentada (se o motor tiver)", "Correia dentada", 50000, 48),
                new Item("cambio", "Óleo do câmbio", "Óleo do câmbio", 60000, 60),
                new Item("freio", "Fluido de freio", "Fluido de freio", 0, 24),
                new Item("arref", "Líquido de arrefecimento", "Arrefecimento", 60000, 48),
                new Item("alinh", "Alinhamento e balanceamento", "Alinhamento", 10000, 12),
        };
    }

    private static Item[] c4Lounge() {
        return new Item[]{
                new Item("oleo", "Óleo do motor e filtro de óleo", "Óleo do motor", 10000, 12),
                new Item("ar", "Filtro de ar do motor", "Filtro de ar", 20000, 24),
                new Item("comb", "Filtro de combustível", "Filtro de combustível", 20000, 24),
                new Item("cabine", "Filtro do ar-condicionado (cabine)", "Filtro de cabine", 15000, 12),
                new Item("velas", "Velas de ignição", "Velas", 30000, 36),
                new Item("correia", "Correia dentada e tensor", "Correia dentada", 60000, 60),
                new Item("cambio", "Óleo do câmbio automático AT6", "Óleo do câmbio", 60000, 60),
                new Item("freio", "Fluido de freio", "Fluido de freio", 0, 24),
                new Item("arref", "Líquido de arrefecimento", "Arrefecimento", 60000, 48),
                new Item("alinh", "Alinhamento e balanceamento", "Alinhamento", 10000, 12),
        };
    }

    static final class Status {
        int level = UNKNOWN;
        double kmLeft = Double.NaN;
        double daysLeft = Double.NaN;
        String text;
    }

    /** @param odo km atual do painel (NaN se o usuário ainda não informou) */
    static Status status(Item it, double odo, long now) {
        Status s = new Status();
        if (it.everyKm > 0 && it.lastKm >= 0 && !Double.isNaN(odo)) s.kmLeft = it.lastKm + it.everyKm - odo;
        if (it.everyMonths > 0 && it.lastAt > 0) {
            Calendar c = Calendar.getInstance();
            c.setTimeInMillis(it.lastAt);
            c.add(Calendar.MONTH, it.everyMonths);
            s.daysLeft = (c.getTimeInMillis() - now) / (double) DAY;
        }
        boolean hasKm = !Double.isNaN(s.kmLeft), hasDays = !Double.isNaN(s.daysLeft);
        if (!hasKm && !hasDays) {
            s.text = it.lastKm < 0 && it.lastAt == 0 ? "Toque para informar a última troca"
                    : "Informe o km do painel para contar por km";
            return s;
        }
        double soonKm = it.everyKm > 0 ? Math.min(1000, it.everyKm * 0.1) : 0;
        boolean over = (hasKm && s.kmLeft < 0) || (hasDays && s.daysLeft < 0);
        boolean soon = (hasKm && s.kmLeft <= soonKm) || (hasDays && s.daysLeft <= 30);
        s.level = over ? OVERDUE : soon ? SOON : OK;
        StringBuilder b = new StringBuilder();
        if (over) {
            b.append("Venceu");
            if (hasKm && s.kmLeft < 0) b.append(" há ").append(km(-s.kmLeft));
            else b.append(" há ").append(time(-s.daysLeft));
        } else {
            b.append("Faltam ");
            if (hasKm) b.append(km(s.kmLeft));
            if (hasKm && hasDays) b.append(" ou ");
            if (hasDays) b.append(time(s.daysLeft));
        }
        s.text = b.toString();
        return s;
    }

    /** Item mais urgente que está vencendo/vencido, ou null. */
    static Item mostUrgent(Item[] items, double odo, long now) {
        Item best = null;
        int bestLevel = SOON - 1;
        double bestLeft = Double.MAX_VALUE;
        for (Item it : items) {
            Status s = status(it, odo, now);
            if (s.level < SOON) continue;
            double left = Math.min(Double.isNaN(s.kmLeft) ? Double.MAX_VALUE : s.kmLeft / 40.0, // ~40 km/dia
                    Double.isNaN(s.daysLeft) ? Double.MAX_VALUE : s.daysLeft);
            if (s.level > bestLevel || (s.level == bestLevel && left < bestLeft)) {
                best = it;
                bestLevel = s.level;
                bestLeft = left;
            }
        }
        return best;
    }

    /** Uma linha curta, ex.: "Óleo do motor: faltam 500 km". null se nada vence. */
    static String reminder(Item[] items, double odo, long now) {
        Item it = mostUrgent(items, odo, now);
        if (it == null) return null;
        String t = status(it, odo, now).text;
        return it.shortName + ": " + Character.toLowerCase(t.charAt(0)) + t.substring(1);
    }

    static int countDue(Item[] items, double odo, long now) {
        int n = 0;
        for (Item it : items) if (status(it, odo, now).level >= SOON) n++;
        return n;
    }

    static String km(double v) {
        NumberFormat f = NumberFormat.getIntegerInstance(new Locale("pt", "BR"));
        return f.format(Math.round(v)) + " km";
    }

    static String time(double days) {
        long d = Math.round(Math.floor(days));
        if (d < 1) return "hoje";
        if (d < 45) return d + (d == 1 ? " dia" : " dias");
        long m = Math.round(days / 30.44);
        if (m < 24) return m + (m == 1 ? " mês" : " meses");
        return Math.round(days / 365.25) + " anos";
    }

    static String serialize(Item[] items) {
        StringBuilder b = new StringBuilder();
        for (Item it : items) {
            if (b.length() > 0) b.append('|');
            b.append(it.key).append(';').append(it.everyKm).append(';').append(it.everyMonths).append(';')
                    .append(it.lastKm).append(';').append(it.lastAt);
        }
        return b.toString();
    }

    /** Lê o que foi salvo por cima dos padrões (itens novos de versões futuras ficam com o padrão). */
    static Item[] parse(String s) {
        Item[] items = defaults();
        if (s == null || s.isEmpty()) return items;
        for (String e : s.split("\\|")) {
            String[] p = e.split(";");
            if (p.length < 5) continue;
            for (Item it : items) {
                if (!it.key.equals(p[0])) continue;
                try {
                    it.everyKm = Integer.parseInt(p[1]);
                    it.everyMonths = Integer.parseInt(p[2]);
                    it.lastKm = Double.parseDouble(p[3]);
                    it.lastAt = Long.parseLong(p[4]);
                } catch (RuntimeException ignored) {
                }
            }
        }
        return items;
    }
}
