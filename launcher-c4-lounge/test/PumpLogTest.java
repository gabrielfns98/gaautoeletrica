package br.com.gaautoeletrica.c4launcher;

/** Consumo pela bomba (sem OBD2): km do painel e litros a cada abastecimento. */
public class PumpLogTest {
    static int fails = 0;

    static void check(String name, boolean ok) {
        System.out.println((ok ? "  OK   " : "  FALHOU ") + name);
        if (!ok) fails++;
    }

    static boolean near(double a, double b) { return Math.abs(a - b) < 0.01; }

    public static void main(String[] a) {
        PumpLog log = new PumpLog();
        check("vazio: sem média", log.lastTank() == null && log.average(5) == null);

        log.add(new PumpLog.Fill(1, 10000, 40, true, Fuel.GASOLINE));
        check("um tanque cheio só: ainda sem média", log.lastTank() == null);

        log.add(new PumpLog.Fill(2, 10450, 38, true, Fuel.GASOLINE));
        PumpLog.Tank t = log.lastTank();
        check("dois tanques cheios: 450 km / 38 L = 11,84", t != null && near(t.kmPerLiter(), 450.0 / 38));

        // Abastecimento parcial no meio, sem km: os litros entram na conta do próximo tanque cheio.
        log.add(new PumpLog.Fill(3, Double.NaN, 15, false, Fuel.GASOLINE));
        log.add(new PumpLog.Fill(4, 10900, 20, true, Fuel.GASOLINE));
        t = log.lastTank();
        check("parcial no meio: 450 km / 35 L", t != null && near(t.kmPerLiter(), 450.0 / 35));
        double[] avg = log.average(5);
        check("média de 2 tanques: 900 km / 73 L", avg != null && near(avg[0], 900.0 / 73) && avg[1] == 2);

        // Parcial sem litros: não dá para fechar; o próximo par de tanques cheios volta a medir.
        log.add(new PumpLog.Fill(5, Double.NaN, 0, false, Fuel.GASOLINE));
        log.add(new PumpLog.Fill(6, 11300, 30, true, Fuel.GASOLINE));
        check("sem os litros de um parcial: não mede esse tanque", log.tanks().size() == 2);
        log.add(new PumpLog.Fill(7, 11700, 36, true, Fuel.ETHANOL));
        check("e volta a medir no tanque seguinte", log.tanks().size() == 3 && near(log.lastTank().kmPerLiter(), 400.0 / 36));

        check("km menor que o último é recusado", !log.odoOk(11000));
        check("km maior é aceito", log.odoOk(12100));
        check("salto absurdo é recusado", !log.odoOk(50000));

        PumpLog back = PumpLog.parse(log.serialize());
        check("salva e lê de volta", back.fills.size() == log.fills.size() && back.tanks().size() == 3
                && near(back.lastTank().kmPerLiter(), log.lastTank().kmPerLiter()) && Double.isNaN(back.fills.get(2).odo));

        PumpLog odd = new PumpLog();
        odd.add(new PumpLog.Fill(1, 10000, 40, true, Fuel.GASOLINE));
        odd.add(new PumpLog.Fill(2, 10010, 40, true, Fuel.GASOLINE));
        check("média impossível (0,25 km/L) é ignorada", odd.lastTank() == null);

        // km desde o tanque cheio que começou o tanque do computador de bordo (para calibrar pela bomba).
        PumpLog k = new PumpLog();
        k.add(new PumpLog.Fill(1000, 50000, 45, true, Fuel.ETHANOL));
        check("km desde o tanque cheio anterior", near(k.kmSinceFull(50400, 1000), 400));
        check("tanque do app começou em outro abastecimento: não sabe", Double.isNaN(k.kmSinceFull(50400, 999999)));
        k.add(new PumpLog.Fill(2000, Double.NaN, 20, false, Fuel.ETHANOL));
        check("último foi parcial: não sabe", Double.isNaN(k.kmSinceFull(50400, 2000)));
        k.add(new PumpLog.Fill(3000, 50500, 30, true, Fuel.ETHANOL));
        check("km menor que o do último: não sabe", Double.isNaN(k.kmSinceFull(50400, 3000)));

        // "SÓ ZERAR": abasteceu e não anotou. Sem isso, os km de dois tanques eram divididos
        // pelos litros de um só (média de 15 km/L num carro que faz 7,5).
        PumpLog z = new PumpLog();
        z.unlogged(500, Fuel.GASOLINE);
        check("zerar sem nada anotado não guarda nada", z.fills.isEmpty());
        z.add(new PumpLog.Fill(1000, 20000, 40, true, Fuel.GASOLINE));
        z.unlogged(2000, Fuel.GASOLINE);
        z.add(new PumpLog.Fill(3000, 20600, 40, true, Fuel.GASOLINE));
        check("abastecimento não anotado no meio: não inventa a média de 15 km/L", z.tanks().isEmpty());
        z.add(new PumpLog.Fill(4000, 20900, 40, true, Fuel.GASOLINE));
        check("e volta a medir no tanque cheio seguinte (300 km / 40 L)",
                z.tanks().size() == 1 && near(z.lastTank().kmPerLiter(), 300.0 / 40));
        check("o abastecimento não anotado não atrapalha o km do painel", z.odoOk(21000) && !z.odoOk(20800));

        if (fails > 0) { System.out.println("FALHAS: " + fails); System.exit(1); }
        System.out.println("BOMBA OK");
    }
}
