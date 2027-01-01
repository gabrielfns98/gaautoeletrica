package br.com.gaautoeletrica.c4launcher;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/** Teste da porta: textos dos apps da central (.dex) e o que foi e voltou junto com a porta. */
public class DoorTest {
    static int fails = 0;

    static void check(String name, boolean ok) {
        System.out.println((ok ? "  OK   " : "  FALHOU ") + name);
        if (!ok) fails++;
    }

    /** Um .dex mínimo: cabeçalho, a lista de onde ficam os textos e os textos. */
    static byte[] dex(String... strings) {
        ByteArrayOutputStream data = new ByteArrayOutputStream();
        int base = 0x70 + 4 * strings.length;
        int[] offs = new int[strings.length];
        for (int i = 0; i < strings.length; i++) {
            offs[i] = base + data.size();
            byte[] b = strings[i].getBytes(java.nio.charset.StandardCharsets.UTF_8);
            data.write(strings[i].length()); // tamanho (cabe em 1 byte de uleb128)
            data.write(b, 0, b.length);
            data.write(0);
        }
        byte[] out = new byte[base + data.size()];
        byte[] magic = {'d', 'e', 'x', '\n', '0', '3', '5', 0};
        System.arraycopy(magic, 0, out, 0, 8);
        put(out, 0x38, strings.length);
        put(out, 0x3C, 0x70);
        for (int i = 0; i < strings.length; i++) put(out, 0x70 + 4 * i, offs[i]);
        byte[] d = data.toByteArray();
        System.arraycopy(d, 0, out, base, d.length);
        return out;
    }

    static void put(byte[] b, int o, int v) {
        b[o] = (byte) v;
        b[o + 1] = (byte) (v >> 8);
        b[o + 2] = (byte) (v >> 16);
        b[o + 3] = (byte) (v >> 24);
    }

    public static void main(String[] a) throws Exception {
        Pattern door = Pattern.compile("(?i)(?!.*(outdoor|indoor)).*door.*");
        String longName = "com.tw.canbus.action.DOOR_STATE_CHANGED_NOW"; // 43 letras: o tamanho vira "+"
        byte[] d = dex("Lcom/tw/canbus/DoorView;", "com.tw.canbus.action.DOOR_STATE", "door porta aberta",
                "outdoor_mode", "door", "persist.sys.can.door", "com.tw.music", "abc", longName);
        Set<String> got = new LinkedHashSet<>();
        DexStrings.scan(d, DexStrings.collect(door, got, 50));
        check("acha os textos de porta do .dex: " + got, got.contains("Lcom/tw/canbus/DoorView;")
                && got.contains("com.tw.canbus.action.DOOR_STATE") && got.contains("door") && got.contains("persist.sys.can.door"));
        check("o byte de tamanho que gruda na frente sai: " + longName, got.contains(longName) && !got.contains("+" + longName));
        check("texto com espaço fica de fora (é frase da tela, não nome)", !got.contains("door porta aberta"));
        check("\"outdoor\" não é porta", !got.contains("outdoor_mode"));
        Set<String> two = new LinkedHashSet<>();
        DexStrings.scan(d, DexStrings.collect(door, two, 2));
        check("para quando já tem o bastante", two.size() == 2);
        byte[] junk = new byte[200000];
        new java.util.Random(7).nextBytes(junk);
        Set<String> none = new LinkedHashSet<>();
        DexStrings.scan(junk, DexStrings.collect(door, none, 50));
        DexStrings.scan(new byte[0], DexStrings.collect(door, none, 50));
        check("arquivo qualquer (bytes soltos) não derruba nada", none.isEmpty());
        byte[] edge = new byte[65536 + 64];
        byte[] name = "persist.tw.door_rr".getBytes("UTF-8");
        System.arraycopy(name, 0, edge, 65536 - 7, name.length); // metade de cada lado do pedaço de leitura
        Set<String> cross = new LinkedHashSet<>();
        DexStrings.scan(edge, DexStrings.collect(door, cross, 50));
        check("texto partido entre dois pedaços da leitura: " + cross, cross.contains("persist.tw.door_rr"));
        byte[] huge = new byte[400];
        java.util.Arrays.fill(huge, (byte) 'd');
        System.arraycopy("door".getBytes("UTF-8"), 0, huge, 100, 4);
        Set<String> big = new LinkedHashSet<>();
        DexStrings.scan(huge, DexStrings.collect(door, big, 50));
        check("pedaço longo demais (não é nome) fica de fora", big.isEmpty());

        // Dentro de um APK (zip com classes.dex e classes2.dex).
        File dir = java.nio.file.Files.createTempDirectory("central").toFile();
        File apk = new File(dir, "Canbus.apk");
        try (ZipOutputStream z = new ZipOutputStream(new FileOutputStream(apk))) {
            z.putNextEntry(new ZipEntry("classes.dex"));
            z.write(dex("com.tw.launcher.Home", "persist.tw.door_fl"));
            z.closeEntry();
            z.putNextEntry(new ZipEntry("classes2.dex"));
            z.write(dex("com.tw.canbus.DOOR_CHANGED"));
            z.closeEntry();
            z.putNextEntry(new ZipEntry("res/door.txt"));
            z.write("door.nao.e.dex".getBytes("UTF-8"));
            z.closeEntry();
        }
        Set<String> inApk = new LinkedHashSet<>();
        boolean whole = DexStrings.scanApp(apk.getPath(), DexStrings.collect(door, inApk, 50));
        check("lê os .dex de dentro do APK: " + inApk, whole && inApk.contains("persist.tw.door_fl")
                && inApk.contains("com.tw.canbus.DOOR_CHANGED") && !inApk.contains("door.nao.e.dex"));
        check("APK que não existe não derruba nada", DexStrings.scanApp("/nao/existe.apk", DexStrings.collect(door, inApk, 50)));

        // Central que tirou o código do APK: ele fica em oat/arm64/Nome.vdex.
        File sys = new File(dir, "CanUI");
        new File(sys, "oat/arm64").mkdirs();
        File stripped = new File(sys, "CanUI.apk");
        try (ZipOutputStream z = new ZipOutputStream(new FileOutputStream(stripped))) {
            z.putNextEntry(new ZipEntry("AndroidManifest.xml"));
            z.write(new byte[]{3, 0, 8, 0});
            z.closeEntry();
        }
        try (FileOutputStream f = new FileOutputStream(new File(sys, "oat/arm64/CanUI.vdex"))) {
            f.write("vdex021\0".getBytes("UTF-8"));
            f.write(dex("com.fyt.car.DOOR_INFO", "sys.fyt.door_state"));
        }
        check("acha o .vdex ao lado do APK", DexStrings.oatFiles(stripped.getPath()).size() == 1
                && DexStrings.oatFiles(apk.getPath()).isEmpty());
        Set<String> inVdex = new LinkedHashSet<>();
        DexStrings.scanApp(stripped.getPath(), DexStrings.collect(door, inVdex, 50));
        check("lê o código que ficou fora do APK: " + inVdex, inVdex.contains("com.fyt.car.DOOR_INFO")
                && inVdex.contains("sys.fyt.door_state"));

        // O que foi e voltou junto com a porta.
        Toggles t = new Toggles();
        t.base("prop persist.can.door", "0");
        t.base("prop sys.counter", "1");
        t.base("ajuste system volume", "5");
        t.base("prop sys.brilho", "10");
        for (int i = 0; i < 3; i++) { // abre e fecha 3 vezes
            t.see("prop persist.can.door", "1");
            t.see("ajuste system luz_teto", "acesa");
            t.see("prop persist.can.door", "0");
            t.see("ajuste system luz_teto", "apagada");
        }
        for (int i = 2; i < 60; i++) t.see("prop sys.counter", String.valueOf(i)); // relógio/contador
        t.see("ajuste system volume", "6"); // mudou uma vez só
        t.see("prop sys.brilho", "12");
        t.see("prop sys.brilho", "14");
        t.see("prop sys.brilho", "16");
        t.see("prop sys.brilho", "18"); // muitos valores diferentes
        List<Toggles.Item> c = t.candidates();
        List<String> keys = new ArrayList<>();
        for (Toggles.Item it : c) keys.add(it.key);
        check("candidatos são só os que foram e voltaram: " + keys, keys.size() == 2
                && keys.contains("prop persist.can.door") && keys.contains("ajuste system luz_teto"));
        check("o que tem \"door\" no nome vem primeiro", "prop persist.can.door".equals(keys.get(0)));
        Toggles.Item doorItem = c.get(0);
        check("porta: 6 mudanças entre 0 e 1, fechada = 0", doorItem.changes == 6 && doorItem.values.size() == 2
                && "0".equals(doorItem.closed()));
        check("algo que só apareceu no teste: fechada = o valor do fim", "apagada".equals(c.get(1).closed()));
        check("nada mudou: sem candidatos", new Toggles().candidates().isEmpty());
        check("conta quantas coisas mudaram", t.changed() == 5);
        check("see devolve o valor anterior quando muda", "0".equals(t.see("prop persist.can.door", "1"))
                && t.see("prop persist.can.door", "1") == null);

        // Aviso de porta aberta com o que foi aprendido.
        check("valor diferente do de fechada = porta aberta", Toggles.isOpen("1", "0") && Toggles.isOpen("0x80", "0"));
        check("igual ao de fechada = fechada", !Toggles.isOpen("0", "0"));
        check("sem leitura ou propriedade sumida não acende o aviso",
                !Toggles.isOpen(null, "0") && !Toggles.isOpen(Toggles.NADA, "0"));
        check("sinal que só existe com a porta aberta", Toggles.isOpen("1", Toggles.NADA) && !Toggles.isOpen(Toggles.NADA, Toggles.NADA));
        check("vazio vira \"(nada)\"", Toggles.NADA.equals(Toggles.norm("")) && Toggles.NADA.equals(Toggles.norm(null)));

        // Qual porta: valores ensinados (desenho do carro visto de cima).
        String map = DoorMap.put("", "1", DoorMap.FL); // o teste ensina a do motorista
        check("teste da porta: valor da porta do motorista", DoorMap.mask("1", "0", map) == DoorMap.FL);
        check("fechada: nada aberto", DoorMap.mask("0", "0", map) == 0 && DoorMap.mask(null, "0", map) == 0
                && DoorMap.mask(Toggles.NADA, "0", map) == 0);
        check("valor que ninguém ensinou: alguma porta", DoorMap.mask("2", "0", map) == (DoorMap.FL | DoorMap.ANY)
                || DoorMap.mask("2", "0", map) == DoorMap.ANY);
        check("alguma porta sozinha desenha as quatro", DoorMap.drawn(DoorMap.ANY)
                == (DoorMap.FL | DoorMap.FR | DoorMap.RL | DoorMap.RR));
        check("tudo fechado não desenha nada", DoorMap.drawn(0) == 0);
        String bits = "";
        bits = DoorMap.put(bits, "128", DoorMap.FL);
        bits = DoorMap.put(bits, "64", DoorMap.FR);
        bits = DoorMap.put(bits, "32", DoorMap.RL);
        bits = DoorMap.put(bits, "16", DoorMap.RR);
        bits = DoorMap.put(bits, "8", DoorMap.TRUNK);
        check("um bit por porta: " + bits, "128=1;64=2;32=4;16=8;8=16".equals(bits));
        check("motorista e passageiro juntas (192)", DoorMap.mask("192", "0", bits) == (DoorMap.FL | DoorMap.FR));
        check("motorista e porta-malas (136)", DoorMap.mask("136", "0", bits) == (DoorMap.FL | DoorMap.TRUNK));
        check("as cinco abertas (248)", DoorMap.mask("248", "0", bits)
                == (DoorMap.FL | DoorMap.FR | DoorMap.RL | DoorMap.RR | DoorMap.TRUNK));
        check("bit que não foi ensinado junto: as conhecidas + alguma", DoorMap.mask("129", "0", bits)
                == (DoorMap.FL | DoorMap.ANY) && DoorMap.drawn(DoorMap.FL | DoorMap.ANY) == DoorMap.FL);
        check("número em hexadecimal (0x80)", DoorMap.mask("0x80", "0", bits) == DoorMap.FL);
        String inv = DoorMap.put("", "127", DoorMap.FL); // fechada = 255, cada porta apaga um bit
        inv = DoorMap.put(inv, "191", DoorMap.FR);
        check("bit apagado quando abre (fechada 255)", DoorMap.mask("63", "255", inv) == (DoorMap.FL | DoorMap.FR));
        String words = DoorMap.put("", "aberta", DoorMap.FL);
        check("valor em texto", DoorMap.mask("aberta", "fechada", words) == DoorMap.FL
                && DoorMap.mask("outra", "fechada", words) == DoorMap.ANY);
        String same = DoorMap.put(DoorMap.put("", "1", DoorMap.FL), "1", DoorMap.FR);
        check("mesmo valor para duas portas: só dá para dizer \"alguma porta\"", DoorMap.mask("1", "0", same) == DoorMap.ANY
                && DoorMap.drawn(DoorMap.mask("1", "0", same)) == (DoorMap.FL | DoorMap.FR | DoorMap.RL | DoorMap.RR));
        check("ensinar de novo a mesma porta não estraga", DoorMap.mask("1", "0", DoorMap.put(map, "1", DoorMap.FL)) == DoorMap.FL);
        check("mapa vazio ou quebrado não derruba nada", DoorMap.parse("x;=;5=a;7=2").size() == 1
                && DoorMap.mask("7", "0", "x;=;5=a;7=2") == DoorMap.FR);

        // Tabelas dos apps do CAN (content://): quais olhar e como cada célula vira uma chave.
        check("tabela do CAN achada no app", DoorContent.wantedUri("content://com.tw.canbus.provider/carinfo"));
        check("tabela de outro app de carro", DoorContent.wantedUri("content://com.syu.car/door")
                && DoorContent.wantedUri("content://com.example.vehicle.data"));
        check("agenda, ligações, música e arquivos nunca", !DoorContent.wantedUri("content://com.tw.bt.phonebook/contacts")
                && !DoorContent.wantedUri("content://com.tw.canbus.calllog/x") && !DoorContent.wantedUri("content://com.tw.music.media")
                && !DoorContent.wantedUri("content://com.tw.canbus.fileprovider/x"));
        check("sem cara de CAN não olha", !DoorContent.wantedUri("content://com.example.notes/items")
                && !DoorContent.wantedUri("content://carrier.x/y") && !DoorContent.wantedUri("https://com.tw.canbus/x")
                && !DoorContent.wantedUri("content://com.tw.can bus/x") && !DoorContent.wantedUri(null));
        check("tabela de app do CAN: só não pode ser pessoal", DoorContent.allowedAuthority("com.tw.canbus.settingprovider")
                && !DoorContent.allowedAuthority("com.tw.canbus.fileprovider") && !DoorContent.allowedAuthority("")
                && !DoorContent.allowedAuthority(null));
        check("endereço só com o app", DoorContent.authority("content://Com.TW.Canbus/info/1").equals("com.tw.canbus")
                && DoorContent.authority("content://com.tw.canbus").equals("com.tw.canbus"));
        String ck = DoorContent.key("content://com.tw.canbus/info", "door_fl", "value");
        check("chave da célula", ck.equals("conteudo content://com.tw.canbus/info · door_fl:value"));
        check("endereço de volta da chave", "content://com.tw.canbus/info".equals(DoorContent.uriOf(ck))
                && DoorContent.uriOf("prop x") == null && DoorContent.uriOf("conteudo sem-separador") == null);
        check("coluna de nome da linha", DoorContent.labelColumn(new String[]{"_id", "Name", "value"}) == 1
                && DoorContent.labelColumn(new String[]{"_id", "key", "name"}) == 2
                && DoorContent.labelColumn(new String[]{"_id", "fl", "fr"}) == -1 && DoorContent.labelColumn(null) == -1);
        check("linha sem nome vira o número", DoorContent.rowName(null, 3).equals("3") && DoorContent.rowName("  ", 0).equals("0")
                && DoorContent.rowName("door\nfl", 0).equals("door fl"));
        check("valor comprido corta", DoorContent.clean("0123456789", 4).equals("0123") && DoorContent.clean(null, 4) == null);

        // Aviso de porta que a própria central mostra na tela (acessibilidade).
        String own = "br.com.gaautoeletrica.c4launcher";
        check("apps da central entram", ScreenFeatures.headUnit("com.tw.service", own) && ScreenFeatures.headUnit("com.tw.car", own)
                && ScreenFeatures.headUnit("cn.cardoor.zt360", own) && ScreenFeatures.headUnit("com.android.systemui", own)
                && ScreenFeatures.headUnit("com.syu.canbus", own) && ScreenFeatures.headUnit("com.android.launcher", own));
        check("outros apps e o próprio launcher não", !ScreenFeatures.headUnit("com.waze", own)
                && !ScreenFeatures.headUnit("com.spotify.music", own) && !ScreenFeatures.headUnit("com.whatsapp", own)
                && !ScreenFeatures.headUnit(own, own) && !ScreenFeatures.headUnit(null, own) && !ScreenFeatures.headUnit("", own)
                && !ScreenFeatures.headUnit("com.android.systemuix", own) && !ScreenFeatures.headUnit("com.android.launcher4", own));
        check("telefone, música, vídeo e fotos da central nunca", !ScreenFeatures.headUnit("com.tw.bt", own)
                && !ScreenFeatures.headUnit("com.tw.bt.phone", own) && !ScreenFeatures.headUnit("com.tw.music", own)
                && !ScreenFeatures.headUnit("com.tw.video", own) && !ScreenFeatures.headUnit("com.tw.photo", own)
                && !ScreenFeatures.headUnit("com.tw.filemanager", own));
        check("id curto", "iv_lf".equals(ScreenFeatures.shortId("com.tw.service:id/iv_lf")) && "a_b".equals(ScreenFeatures.shortId("a+b"))
                && ScreenFeatures.shortId(null) == null && "FrameLayout".equals(ScreenFeatures.shortClass("android.widget.FrameLayout"))
                && "janela".equals(ScreenFeatures.shortClass(null)));
        java.util.Set<String> used = new java.util.HashSet<>();
        String l1 = ScreenFeatures.label("com.tw.service", "Titulo", "com.tw.service:id/door_layout", "android.widget.FrameLayout", used);
        String l2 = ScreenFeatures.label("com.tw.service", null, null, "android.widget.FrameLayout", used);
        String l3 = ScreenFeatures.label("com.tw.service", null, null, "android.widget.FrameLayout", used);
        String l4 = ScreenFeatures.label("com.tw.car", " Porta ", null, "android.widget.FrameLayout", used);
        check("nome da janela: id, título ou tipo; repetido ganha número", "door_layout".equals(l1) && "FrameLayout".equals(l2)
                && "FrameLayout#2".equals(l3) && "Porta".equals(l4));
        java.util.List<ScreenFeatures.Node> nodes = new java.util.ArrayList<>();
        nodes.add(new ScreenFeatures.Node("com.tw.service:id/iv_car", true));
        nodes.add(new ScreenFeatures.Node("com.tw.service:id/iv_door_lf", true));
        nodes.add(new ScreenFeatures.Node("com.tw.service:id/iv_door_rf", false));
        nodes.add(new ScreenFeatures.Node(null, true));
        java.util.Map<String, String> win = new java.util.LinkedHashMap<>();
        ScreenFeatures.window("com.tw.service", "door_layout", nodes, win);
        check("janela vira chaves", "1".equals(win.get("tela com.tw.service · janela door_layout"))
                && "iv_car+iv_door_lf".equals(win.get("tela com.tw.service · janela door_layout · vistas"))
                && "1".equals(win.get("tela com.tw.service · vista iv_door_lf"))
                && !win.containsKey("tela com.tw.service · vista iv_door_rf") && !win.containsKey("tela com.tw.service · vista iv_car")
                && win.size() == 3);
        check("janela sem partes com nome: só a janela", new java.util.HashMap<String, String>() {{
            ScreenFeatures.window("com.tw.car", "FrameLayout", new java.util.ArrayList<ScreenFeatures.Node>(), this);
        }}.size() == 1);
        check("chaves da tela", ScreenFeatures.isWindow("tela com.tw.service · janela X")
                && !ScreenFeatures.isWindow("tela com.tw.service · janela X · vistas") && !ScreenFeatures.isWindow("prop x")
                && "tela com.tw.service · apareceu FrameLayout".equals(ScreenFeatures.popupKey("com.tw.service", "android.widget.FrameLayout"))
                && ScreenFeatures.rank("tela a · janela X", false) == 1 && ScreenFeatures.rank("tela a · vista iv_door", true) == 2
                && ScreenFeatures.rank("tela a · janela X · vistas", false) == 4
                && ScreenFeatures.rank("tela a · apareceu FrameLayout", false) == 5
                && ScreenFeatures.rank("prop x.door", true) == 0 && ScreenFeatures.rank("prop x", false) == 3);
        // Na lista do teste: a janela inteira antes das partes e do "apareceu"; "cn.cardoor" não é porta.
        Toggles tl = new Toggles();
        for (String k : new String[]{"tela com.tw.service · apareceu FrameLayout", "tela com.tw.service · janela FrameLayout · vistas",
                "tela cn.cardoor.zt360 · janela FrameLayout", "tela com.tw.service · janela FrameLayout"}) {
            tl.base(k, "0");
            tl.see(k, "1");
            tl.see(k, "0");
            tl.see(k, "1");
            tl.see(k, "0");
        }
        java.util.List<Toggles.Item> tc = tl.candidates();
        check("ordem da tela", tc.size() == 4 && tc.get(0).key.endsWith(" · janela FrameLayout") && tc.get(1).key.endsWith(" · janela FrameLayout")
                && tc.get(2).key.endsWith(" · vistas") && tc.get(3).key.contains(" · apareceu ")
                && !tc.get(0).doorish() && !tc.get(1).doorish());
        Toggles td = new Toggles();
        td.base("tela com.tw.service · janela FrameLayout", "0");
        td.base("tela com.tw.service · vista iv_door_lf", "0");
        for (String k : new String[]{"tela com.tw.service · janela FrameLayout", "tela com.tw.service · vista iv_door_lf"}) {
            td.see(k, "1"); td.see(k, "0");
        }
        check("janela inteira antes da parte com nome de porta (pega qualquer porta)",
                td.candidates().get(0).key.endsWith(" · janela FrameLayout"));
        Toggles tp = new Toggles();
        for (String k : new String[]{"prop sys.qualquer", "tela com.android.systemui · vista iv_door"}) {
            tp.base(k, "0"); tp.see(k, "1"); tp.see(k, "0"); tp.see(k, "1"); tp.see(k, "0");
        }
        tp.see("prop sys.qualquer", "1"); tp.see("prop sys.qualquer", "0");
        check("parte com nome de porta antes do resto", tp.candidates().get(0).key.endsWith("iv_door"));
        // Janela que aparece só durante o teste: fechada = 0 (não aparece).
        Toggles tw = new Toggles();
        String wk = "tela com.tw.service · janela FrameLayout";
        tw.see(wk, "1"); tw.see(wk, "0"); tw.see(wk, "1"); tw.see(wk, "0");
        Toggles.Item wi = tw.candidates().get(0);
        check("janela que surgiu no teste: fechada = 0", "0".equals(wi.closed()) && Toggles.isOpen("1", wi.closed())
                && !Toggles.isOpen("0", wi.closed()));
        // Qual porta pelas partes do aviso.
        String pm = DoorMap.put(DoorMap.put("", "iv_car+iv_lf", DoorMap.FL), "iv_car+iv_rf", DoorMap.FR);
        check("partes: uma porta", DoorMap.mask("iv_car+iv_lf", "0", pm) == DoorMap.FL && DoorMap.mask("iv_car+iv_rf", "0", pm) == DoorMap.FR);
        check("partes: duas portas juntas", DoorMap.mask("iv_car+iv_lf+iv_rf", "0", pm) == (DoorMap.FL | DoorMap.FR));
        check("partes: porta que não foi ensinada", DoorMap.mask("iv_car+iv_lf+iv_trunk", "0", pm) == (DoorMap.FL | DoorMap.ANY)
                && DoorMap.mask("iv_x", "0", pm) == DoorMap.ANY);
        check("partes: aviso fechado ou sem leitura", DoorMap.mask("0", "0", pm) == 0 && DoorMap.mask(null, "0", pm) == 0
                && DoorMap.mask(Toggles.NADA, "0", pm) == 0);
        String pm2 = DoorMap.put(DoorMap.put("", "base+lf", DoorMap.FL), "base+rr", DoorMap.RR);
        check("partes: janela que fica sempre (fechado = base)", DoorMap.mask("base+lf+rr", "base", pm2) == (DoorMap.FL | DoorMap.RR)
                && DoorMap.mask("base", "base", pm2) == 0);
        check("janela inteira: alguma porta", DoorMap.drawn(DoorMap.mask("1", "0", DoorMap.put("", "1", DoorMap.FL))) == DoorMap.FL
                && DoorMap.drawn(DoorMap.mask("1", "0", DoorMap.put(DoorMap.put("", "1", DoorMap.FL), "1", DoorMap.FR)))
                == (DoorMap.FL | DoorMap.FR | DoorMap.RL | DoorMap.RR));
        check("números seguem iguais", DoorMap.mask("3", "0", DoorMap.put(DoorMap.put("", "1", DoorMap.FL), "2", DoorMap.FR))
                == (DoorMap.FL | DoorMap.FR));

        if (fails > 0) { System.out.println("FALHAS: " + fails); System.exit(1); }
        System.out.println("PORTA OK");
    }
}
