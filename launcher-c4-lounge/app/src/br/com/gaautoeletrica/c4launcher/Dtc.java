package br.com.gaautoeletrica.c4launcher;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Códigos de falha (DTC) do OBD2: leitura das respostas do modo 03 (gravados) e 07
 * (pendentes) e descrição em português dos códigos mais comuns. Java puro.
 */
final class Dtc {
    private Dtc() {}

    static final class Item {
        final String code, ecu;
        final boolean pending;

        Item(String code, String ecu, boolean pending) {
            this.code = code;
            this.ecu = ecu;
            this.pending = pending;
        }

        String description() { return describe(code); }
    }

    /** Resultado de uma leitura (ou de um apagamento seguido de leitura). */
    static final class Result {
        final List<Item> items;
        /** null = leu certo; senão o motivo de não ter lido. */
        final String error;
        /** Apagou os códigos nesta operação (null = não tentou apagar). */
        final Boolean cleared;
        final long time;
        /** Prontidão (0101) lida junto com os códigos; null se o carro não informou. */
        Ready ready;
        /**
         * Desde que as falhas foram apagadas (PIDs 31, 30 e 4E) e com a luz de injeção acesa
         * (PIDs 21 e 4D); -1 = o carro não informa.
         */
        int sinceKm = -1, sinceWarmups = -1, sinceMinutes = -1, milKm = -1, milMinutes = -1;
        /** Como o carro estava quando a falha gravou (modo 02); null se não veio. */
        Freeze freeze;

        Result(List<Item> items, String error, Boolean cleared, long time) {
            this.items = items;
            this.error = error;
            this.cleared = cleared;
            this.time = time;
        }
    }

    /** Dois bytes do OBD2 no formato de texto: 0x01 0x33 = P0133. */
    static String decode(int a, int b) {
        char sys = "PCBU".charAt((a >> 6) & 3);
        return sys + Integer.toString((a >> 4) & 3) + Integer.toHexString(a & 0xF).toUpperCase()
                + String.format("%02X", b & 0xFF);
    }

    /** Nome da central pelo cabeçalho CAN (7E8 = motor, 7E9 = câmbio...). */
    static String ecuName(String header) {
        if (header == null || header.isEmpty()) return "";
        String h = header.toUpperCase();
        String src = h.length() == 8 ? h.substring(6) : null;
        if ("7E8".equals(h) || "10".equals(src)) return "Motor";
        if ("7E9".equals(h) || "18".equals(src)) return "Câmbio";
        return "Central " + h;
    }

    /**
     * Resposta do modo 03/07 em CAN com cabeçalhos ligados (ATH1). Junta os quadros de cada
     * central (ISO-TP: quadro único, primeiro quadro e consecutivos) e lê os códigos.
     * sid = 0x43 (gravados) ou 0x47 (pendentes).
     */
    static List<Item> parseCan(String resp, int sid) {
        Map<String, List<Integer>> done = new LinkedHashMap<>();
        Map<String, List<Integer>> partial = new LinkedHashMap<>();
        Map<String, Integer> total = new HashMap<>();
        for (String l : Elm.lines(resp)) {
            if (!l.matches("[0-9A-F]+")) continue;
            int h = headerLength(l);
            if (l.length() < h + 2) continue;
            String hdr = l.substring(0, h);
            int[] b = hex(l.substring(h));
            if (b.length == 0) continue;
            int type = b[0] >> 4;
            if (type == 0) {
                List<Integer> d = new ArrayList<>();
                for (int i = 1; i <= (b[0] & 0xF) && i < b.length; i++) d.add(b[i]);
                done.put(hdr, d);
            } else if (type == 1 && b.length >= 2) {
                List<Integer> d = new ArrayList<>();
                for (int i = 2; i < b.length; i++) d.add(b[i]);
                partial.put(hdr, d);
                total.put(hdr, ((b[0] & 0xF) << 8) | b[1]);
            } else if (type == 2) {
                List<Integer> d = partial.get(hdr);
                if (d == null) continue;
                for (int i = 1; i < b.length; i++) d.add(b[i]);
            }
        }
        for (Map.Entry<String, List<Integer>> e : partial.entrySet()) {
            List<Integer> d = e.getValue();
            Integer n = total.get(e.getKey());
            while (n != null && d.size() > n) d.remove(d.size() - 1);
            done.put(e.getKey(), d);
        }
        List<Item> out = new ArrayList<>();
        for (Map.Entry<String, List<Integer>> e : done.entrySet()) {
            List<Integer> d = e.getValue();
            if (d.size() < 2 || d.get(0) != sid) continue;
            int count = d.get(1);
            for (int k = 0; k < count && 2 + 2 * k + 1 < d.size(); k++) {
                int a = d.get(2 + 2 * k), b = d.get(3 + 2 * k);
                if (a == 0 && b == 0) continue;
                add(out, new Item(decode(a, b), ecuName(e.getKey()), sid == 0x47));
            }
        }
        return out;
    }

    /** Tamanho do cabeçalho CAN numa linha com ATH1: 8 no CAN 29 bits (18DAF110), senão 3 (7E8). */
    static int headerLength(String l) {
        return (l.startsWith("18DA") || l.startsWith("18DB")) && l.length() >= 10 ? 8 : 3;
    }

    /** Resposta do modo 03/07 nos protocolos antigos (sem cabeçalho): "43" + 3 códigos por linha. */
    static List<Item> parsePlain(String resp, int sid) {
        List<Item> out = new ArrayList<>();
        String tag = String.format("%02X", sid);
        for (String l : Elm.lines(resp)) {
            if (!l.startsWith(tag) || !l.matches("[0-9A-F]+")) continue;
            int[] b = hex(l.substring(2));
            for (int i = 0; i + 1 < b.length; i += 2) {
                if (b[i] == 0 && b[i + 1] == 0) continue;
                add(out, new Item(decode(b[i], b[i + 1]), "", sid == 0x47));
            }
        }
        return out;
    }

    private static void add(List<Item> out, Item it) {
        for (Item o : out) if (o.code.equals(it.code) && o.ecu.equals(it.ecu)) return;
        out.add(it);
    }

    private static int[] hex(String s) {
        int n = s.length() / 2;
        int[] b = new int[n];
        for (int i = 0; i < n; i++) b[i] = Integer.parseInt(s.substring(2 * i, 2 * i + 2), 16);
        return b;
    }

    // ------------------------------------------------------------ descrições

    private static final Map<String, String> TEXT = new HashMap<>();

    private static void t(String code, String text) { TEXT.put(code, text); }

    static {
        t("P0010", "Atuador do comando variável (admissão): circuito elétrico");
        t("P0011", "Comando variável (admissão) adiantado demais ou fora do esperado");
        t("P0012", "Comando variável (admissão) atrasado demais");
        t("P0013", "Atuador do comando variável (escape): circuito elétrico");
        t("P0014", "Comando variável (escape) adiantado demais ou fora do esperado");
        t("P0016", "Virabrequim e comando fora de sincronia (correia/corrente ou sensores)");
        t("P0030", "Aquecimento da sonda lambda 1 (antes do catalisador): circuito");
        t("P0031", "Aquecimento da sonda lambda 1: tensão baixa");
        t("P0032", "Aquecimento da sonda lambda 1: tensão alta");
        t("P0036", "Aquecimento da sonda lambda 2 (depois do catalisador): circuito");
        t("P0037", "Aquecimento da sonda lambda 2: tensão baixa");
        t("P0038", "Aquecimento da sonda lambda 2: tensão alta");
        t("P0100", "Sensor de fluxo de ar (MAF): circuito");
        t("P0101", "Sensor de fluxo de ar (MAF): leitura fora da faixa");
        t("P0102", "Sensor de fluxo de ar (MAF): sinal baixo");
        t("P0103", "Sensor de fluxo de ar (MAF): sinal alto");
        t("P0105", "Sensor de pressão do coletor (MAP): circuito");
        t("P0106", "Sensor de pressão do coletor (MAP): leitura fora da faixa (entrada de ar falsa?)");
        t("P0107", "Sensor de pressão do coletor (MAP): sinal baixo");
        t("P0108", "Sensor de pressão do coletor (MAP): sinal alto");
        t("P0110", "Sensor de temperatura do ar (admissão): circuito");
        t("P0112", "Sensor de temperatura do ar (admissão): sinal baixo");
        t("P0113", "Sensor de temperatura do ar (admissão): sinal alto ou desligado");
        t("P0115", "Sensor de temperatura do motor: circuito");
        t("P0116", "Sensor de temperatura do motor: leitura fora da faixa");
        t("P0117", "Sensor de temperatura do motor: sinal baixo");
        t("P0118", "Sensor de temperatura do motor: sinal alto ou desligado");
        t("P0120", "Sensor de posição da borboleta (TPS): circuito");
        t("P0121", "Sensor de posição da borboleta (TPS): leitura fora da faixa");
        t("P0122", "Sensor de posição da borboleta (TPS): sinal baixo");
        t("P0123", "Sensor de posição da borboleta (TPS): sinal alto");
        t("P0125", "Motor demora a aquecer para a injeção entrar em malha fechada");
        t("P0128", "Motor abaixo da temperatura normal (válvula termostática travada aberta?)");
        t("P0130", "Sonda lambda 1 (antes do catalisador): circuito");
        t("P0131", "Sonda lambda 1 (antes do catalisador): tensão baixa");
        t("P0132", "Sonda lambda 1 (antes do catalisador): tensão alta");
        t("P0133", "Sonda lambda 1 (antes do catalisador): resposta lenta (sonda gasta)");
        t("P0134", "Sonda lambda 1 (antes do catalisador): sem atividade");
        t("P0135", "Sonda lambda 1: aquecimento com defeito");
        t("P0136", "Sonda lambda 2 (depois do catalisador): circuito");
        t("P0137", "Sonda lambda 2 (depois do catalisador): tensão baixa");
        t("P0138", "Sonda lambda 2 (depois do catalisador): tensão alta");
        t("P0140", "Sonda lambda 2 (depois do catalisador): sem atividade");
        t("P0141", "Sonda lambda 2: aquecimento com defeito");
        t("P0171", "Mistura pobre (entrada de ar falsa, bico, bomba ou filtro de combustível)");
        t("P0172", "Mistura rica (bico pingando, pressão alta de combustível, sensor)");
        t("P0219", "Rotação acima do limite do motor");
        t("P0230", "Bomba de combustível: circuito do relé");
        t("P0300", "Falha de combustão em vários cilindros (vela, bobina, bico ou combustível)");
        t("P0325", "Sensor de detonação: circuito");
        t("P0327", "Sensor de detonação: sinal baixo");
        t("P0328", "Sensor de detonação: sinal alto");
        t("P0335", "Sensor de rotação (virabrequim): circuito");
        t("P0336", "Sensor de rotação (virabrequim): sinal irregular");
        t("P0340", "Sensor de fase (comando): circuito");
        t("P0341", "Sensor de fase (comando): sinal irregular");
        t("P0400", "Recirculação de gases (EGR): fluxo");
        t("P0420", "Catalisador com eficiência abaixo do limite");
        t("P0440", "Sistema de vapores de combustível (cânister): falha");
        t("P0441", "Cânister: fluxo de purga incorreto");
        t("P0443", "Válvula de purga do cânister: circuito");
        t("P0444", "Válvula de purga do cânister: circuito aberto");
        t("P0445", "Válvula de purga do cânister: curto-circuito");
        t("P0455", "Vazamento grande de vapor de combustível (tampa do tanque solta?)");
        t("P0456", "Vazamento pequeno de vapor de combustível");
        t("P0480", "Ventoinha do radiador (velocidade 1): circuito de comando");
        t("P0481", "Ventoinha do radiador (velocidade 2): circuito de comando");
        t("P0500", "Sensor de velocidade do veículo");
        t("P0501", "Sensor de velocidade do veículo: leitura fora da faixa");
        t("P0505", "Controle da marcha lenta");
        t("P0506", "Marcha lenta abaixo do esperado");
        t("P0507", "Marcha lenta acima do esperado (entrada de ar falsa?)");
        t("P0560", "Tensão do sistema (bateria/alternador)");
        t("P0562", "Tensão do sistema baixa (bateria ou alternador)");
        t("P0563", "Tensão do sistema alta (regulador do alternador?)");
        t("P0600", "Falha de comunicação interna da central do motor");
        t("P0601", "Memória da central do motor com erro");
        t("P0603", "Memória de manutenção da central (bateria desligada recentemente?)");
        t("P0606", "Processador da central do motor");
        t("P0615", "Relé do motor de partida: circuito");
        t("P0627", "Bomba de combustível: circuito de comando");
        t("P0641", "Alimentação de 5 V dos sensores (referência A)");
        t("P0651", "Alimentação de 5 V dos sensores (referência B)");
        t("P0685", "Relé principal da central do motor: circuito");
        t("P0700", "Câmbio automático: a central do câmbio registrou falha (veja o código do câmbio)");
        t("P0705", "Câmbio: sensor da posição da alavanca (P-R-N-D)");
        t("P0710", "Câmbio: sensor de temperatura do óleo");
        t("P0711", "Câmbio: temperatura do óleo fora da faixa");
        t("P0715", "Câmbio: sensor de rotação de entrada (turbina)");
        t("P0717", "Câmbio: sem sinal do sensor de rotação de entrada");
        t("P0720", "Câmbio: sensor de rotação de saída");
        t("P0729", "Câmbio: relação da 6ª marcha incorreta (patinando?)");
        t("P0730", "Câmbio: relação de marcha incorreta (patinando?)");
        t("P0731", "Câmbio: relação da 1ª marcha incorreta");
        t("P0732", "Câmbio: relação da 2ª marcha incorreta");
        t("P0733", "Câmbio: relação da 3ª marcha incorreta");
        t("P0734", "Câmbio: relação da 4ª marcha incorreta");
        t("P0735", "Câmbio: relação da 5ª marcha incorreta");
        t("P0740", "Câmbio: embreagem do conversor de torque (circuito)");
        t("P0741", "Câmbio: embreagem do conversor de torque não trava (desempenho)");
        t("P0750", "Câmbio: solenoide de troca A");
        t("P0755", "Câmbio: solenoide de troca B");
        t("P0760", "Câmbio: solenoide de troca C");
        t("P0765", "Câmbio: solenoide de troca D");
        t("P0841", "Câmbio: sensor de pressão do óleo");
        t("P0868", "Câmbio: pressão do óleo baixa (nível ou óleo velho?)");
        t("P2096", "Correção de mistura depois do catalisador: pobre demais");
        t("P2097", "Correção de mistura depois do catalisador: rica demais");
        t("P2135", "Borboleta: os dois sensores de posição não concordam");
        t("P2138", "Pedal do acelerador: os dois sensores não concordam");
        t("P2187", "Mistura pobre em marcha lenta (entrada de ar falsa?)");
        t("P2188", "Mistura rica em marcha lenta");
        t("P2195", "Sonda lambda 1 indica pobre o tempo todo");
        t("P2196", "Sonda lambda 1 indica rica o tempo todo");
        t("P2270", "Sonda lambda 2 indica pobre o tempo todo");
        t("P2271", "Sonda lambda 2 indica rica o tempo todo");
        t("P2279", "Entrada de ar falsa na admissão");
        t("U0001", "Rede CAN de alta velocidade com falha");
        t("U0073", "Rede de comunicação desligada (bus off)");
        t("U0100", "Sem comunicação com a central do motor");
        t("U0101", "Sem comunicação com a central do câmbio");
        t("U0121", "Sem comunicação com o ABS");
        t("U0140", "Sem comunicação com a BSI (módulo da carroceria)");
        t("U0155", "Sem comunicação com o painel de instrumentos");
        for (int i = 1; i <= 6; i++) {
            t("P030" + i, "Falha de combustão no cilindro " + i + " (vela, bobina ou bico)");
            t("P020" + i, "Bico injetor do cilindro " + i + ": circuito");
            t("P035" + i, "Bobina de ignição do cilindro " + i + ": circuito");
        }
    }

    /** Descrição em português; códigos sem descrição dizem ao menos o sistema. */
    static String describe(String code) {
        String s = TEXT.get(code);
        if (s != null) return s;
        if (code.length() < 5) return "Código desconhecido";
        char sys = code.charAt(0), kind = code.charAt(1), group = code.charAt(2);
        if (sys == 'C') return "Chassi (ABS, controle de estabilidade ou direção)";
        if (sys == 'B') return "Carroceria (airbag, BSI, conforto)";
        if (sys == 'U') return "Rede de comunicação entre as centrais";
        if (kind == '1' || kind == '3') return "Código próprio da " + Car.MAKER_GROUP + " (detalhes só com scanner da marca)";
        switch (group) {
            case '0': case '1': case '2': return "Medição de ar e combustível";
            case '3': return "Ignição ou falha de combustão";
            case '4': return "Controle de emissões";
            case '5': return "Velocidade, marcha lenta ou tensão";
            case '6': return "Central do motor e suas saídas";
            case '7': case '8': case '9': return "Câmbio";
            default: return "Código genérico do motor";
        }
    }
}
