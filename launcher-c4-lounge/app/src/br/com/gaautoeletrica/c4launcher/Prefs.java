package br.com.gaautoeletrica.c4launcher;

import android.content.ComponentName;
import android.content.Context;
import android.content.SharedPreferences;

/** Preferências: app escolhido para cada atalho e cor de destaque. */
final class Prefs {
    private final SharedPreferences p;

    Prefs(Context c) {
        p = c.getSharedPreferences("c4launcher", Context.MODE_PRIVATE);
        Car.use(carModel());
        if (Edition.EXCLUSIVO && !p.getBoolean("exclusivo_aplicado", false)) {
            // Edição exclusiva: na primeira vez o C4 Lounge abre com o render do carro do cliente (também
            // se já tinha o app), sem perguntar qual C4 Lounge é. Depois troca de cor como quiser.
            // Quem já estava com o 2008 continua com a cor que tinha.
            SharedPreferences.Editor e = p.edit().putBoolean("exclusivo_aplicado", true);
            if (carModel() == Car.C4_LOUNGE) {
                e.putInt("car_color", Car.C4_EXCLUSIVO).putBoolean("c4_modelo_perguntado", true);
            }
            e.apply();
        }
        FuelPlan.TANK_L = Car.TANK_L[carColor()];
    }

    ComponentName slot(String key) {
        String v = p.getString("slot_" + key, null);
        return v == null ? null : ComponentName.unflattenFromString(v);
    }

    void setSlot(String key, ComponentName cn) {
        if (cn == null) p.edit().remove("slot_" + key).apply();
        else p.edit().putString("slot_" + key, cn.flattenToString()).apply();
    }

    int accentIndex() {
        int i = p.getInt("accent", 0);
        return (i < 0 || i >= Ui.ACCENTS.length) ? 0 : i;
    }

    void setAccentIndex(int i) { p.edit().putInt("accent", i).apply(); }

    int accent() { return Ui.ACCENTS[accentIndex()]; }

    // ------------------------------------------------------------ visual

    static final int THEME_CLASSIC = 0, THEME_GARAGE = 1, THEME_PANEL = 2;
    static final String[] THEME_NAMES = {"Clássico", "Garagem", "Painel"};

    int theme() {
        int t = p.getInt("theme", THEME_GARAGE);
        return t == THEME_GARAGE || t == THEME_PANEL ? t : THEME_CLASSIC;
    }

    /** Ordem do botão "trocar visual". */
    static int nextTheme(int t) {
        return t == THEME_CLASSIC ? THEME_GARAGE : t == THEME_GARAGE ? THEME_PANEL : THEME_CLASSIC;
    }

    static int prevTheme(int t) {
        return t == THEME_CLASSIC ? THEME_PANEL : t == THEME_PANEL ? THEME_GARAGE : THEME_CLASSIC;
    }

    void setTheme(int t) { p.edit().putInt("theme", t).apply(); }

    /** Foto do carro no visual Garagem: a foto inteira com o fundo escurecido, o recorte ou nenhuma. */
    static final int CAR_SCENE = 0, CAR_CUTOUT = 1, CAR_NONE = 2, CAR_RENDER = 3;
    static final String[] CAR_NAMES = {"foto inteira", "recortada", "sem foto", "render 3D"};
    /** Ordem do botão "trocar". */
    private static final int[] CAR_CYCLE = {CAR_RENDER, CAR_SCENE, CAR_CUTOUT, CAR_NONE};

    int carPhoto() {
        int c = p.getInt("car_photo", CAR_RENDER);
        if ((!Edition.FOTO_DO_DONO || !Car.C4) && (c == CAR_SCENE || c == CAR_CUTOUT)) return CAR_RENDER;
        return c >= 0 && c < CAR_NAMES.length ? c : CAR_RENDER;
    }

    void setCarPhoto(int c) { p.edit().putInt("car_photo", c).apply(); }

    static int nextCarPhoto(int c) {
        // Edição de venda: só render 3D e sem foto (a foto do dono não vai no APK).
        if (!Edition.FOTO_DO_DONO || !Car.C4) return c == CAR_RENDER ? CAR_NONE : CAR_RENDER;
        for (int i = 0; i < CAR_CYCLE.length; i++) if (CAR_CYCLE[i] == c) return CAR_CYCLE[(i + 1) % CAR_CYCLE.length];
        return CAR_RENDER;
    }

    /** Cores do carro em render 3D (o mesmo render pintado; "preto" é o original). */

    /** Carro do dono (Car.C4_LOUNGE, ONIX, HB20). Quem já usava o app antes da escolha é do C4. */
    int carModel() {
        if (Edition.SO_C4) return Car.C4_LOUNGE;
        int m = p.getInt("car_model", Car.C4_LOUNGE);
        return Car.offered(m) ? m : Car.C4_LOUNGE;
    }

    /** Já escolheu o carro (ou já usava o app quando só havia o C4)? Um carro que a edição não tem não conta. */
    boolean carChosen() {
        return Edition.SO_C4 || (p.contains("car_model") && Car.offered(p.getInt("car_model", Car.C4_LOUNGE)));
    }

    /** Troca o carro: volta para a primeira cor e o primeiro motor dele. */
    void setCarModel(int m) {
        boolean same = p.contains("car_model") && carModel() == m;
        SharedPreferences.Editor e = p.edit().putInt("car_model", m);
        if (!same) {
            e.putInt("engine", 0);
            // edição exclusiva: o C4 Lounge volta para o render do carro do cliente, sem perguntar o modelo
            if (Edition.EXCLUSIVO && m == Car.C4_LOUNGE) {
                e.putInt("car_color", Car.C4_EXCLUSIVO).putBoolean("c4_modelo_perguntado", true);
            } else {
                e.putInt("car_color", 0);
            }
        }
        e.apply();
        Car.use(m);
        FuelPlan.TANK_L = Car.TANK_L[carColor()];
    }

    /**
     * O que aparece nos dois lugares de dados da tela inicial (HomeData): 0 é onde fica a
     * velocidade, 1 é onde fica o consumo. Vale para os três visuais.
     */
    int homeData(int slot) {
        int d = p.getInt("home_data_" + slot, slot == 0 ? HomeData.SPEED : HomeData.AVG);
        return d >= 0 && d < HomeData.NAMES.length ? d : (slot == 0 ? HomeData.SPEED : HomeData.AVG);
    }

    void setHomeData(int slot, int d) { p.edit().putInt("home_data_" + slot, d).apply(); }

    int carColor() {
        int c = p.getInt("car_color", 0);
        return c >= 0 && c < Car.KEYS.length ? c : 0;
    }

    void setCarColor(int c) {
        p.edit().putInt("car_color", c).apply();
        FuelPlan.TANK_L = Car.TANK_L[carColor()];
    }

    /** Já perguntou qual é o C4 Lounge (2013 a 2016 ou 2017 em diante)? Uma vez só. */
    boolean c4ModelAsked() { return p.getBoolean("c4_modelo_perguntado", false); }

    void setC4ModelAsked() { p.edit().putBoolean("c4_modelo_perguntado", true).apply(); }

    /** Acessórios do render 3D (camadas por cima de qualquer cor). */
    static final String[] CAR_MODS = {"mod_cromo", "mod_rodas_prata", "mod_vidro", "mod_led"};
    static final String[] CAR_MOD_NAMES = {
            "Cromados da frente pretos (grade, chevrons, faróis de milha)",
            "Rodas diamantadas (prata)  ·  desmarcado: pretas",
            "Vidros escuros (insulfilm)",
            "Faixa de LED nos faróis de milha (com os faróis acesos)"};

    boolean carMod(int i) { return p.getBoolean(CAR_MODS[i], false); }

    void setCarMod(int i, boolean on) { p.edit().putBoolean(CAR_MODS[i], on).apply(); }

    /** Texto da placa do render ("" = C4 LOUNGE, como vem na imagem). */
    String plateText() { return p.getString("plate_text", ""); }

    void setPlateText(String t) { p.edit().putString("plate_text", cleanPlate(t)).apply(); }

    /** Só letras, números, espaço e hífen; maiúsculas; até 9 caracteres. */
    static String cleanPlate(String t) {
        if (t == null) return "";
        String u = t.toUpperCase(java.util.Locale.ROOT).replaceAll("[^A-Z0-9 \\-]", "").replaceAll("\\s+", " ").trim();
        return u.length() > 9 ? u.substring(0, 9).trim() : u;
    }

    /** Faróis do carro em render 3D: acesos ou apagados (toque no carro troca). */
    boolean headlights() { return p.getBoolean("headlights", true); }

    void setHeadlights(boolean on) { p.edit().putBoolean("headlights", on).apply(); }

    // ------------------------------------------------------------ abertura

    /** Toca a animação da Citroën quando a central liga. */
    boolean bootSplash() { return p.getBoolean("boot_splash", true); }

    void setBootSplash(boolean on) { p.edit().putBoolean("boot_splash", on).apply(); }

    int lastSplashBoot() { return p.getInt("splash_boot", -1); }

    void setLastSplashBoot(int boot) { p.edit().putInt("splash_boot", boot).apply(); }

    // ------------------------------------------------------------ abrir ao ligar

    /** Traz o launcher para a frente quando a central liga (centrais que abrem o menu delas nessa hora). */
    boolean openOnPowerOn() { return p.getBoolean("open_on_power_on", true); }

    void setOpenOnPowerOn(boolean on) { p.edit().putBoolean("open_on_power_on", on).apply(); }

    /** Tentou vir para a frente quando a central ligou e o Android não deixou (falta a permissão). */
    boolean frontBlocked() { return p.getBoolean("front_blocked", false); }

    void setFrontBlocked(boolean blocked) { p.edit().putBoolean("front_blocked", blocked).apply(); }

    /** Já explicou uma vez, sozinho, a permissão "Sobrepor a outros apps" para abrir ao ligar. */
    boolean frontAsked() { return p.getBoolean("front_asked", false); }

    void setFrontAsked() { p.edit().putBoolean("front_asked", true).apply(); }

    boolean askedLocation() { return p.getBoolean("asked_location", false); }

    void setAskedLocation() { p.edit().putBoolean("asked_location", true).apply(); }

    /** Quantas vezes já pediu para ser a tela inicial padrão (pede no máximo 3 vezes sozinho). */
    int askedDefaultHome() { return p.getInt("asked_default_home", 0); }

    void countAskedDefaultHome() { p.edit().putInt("asked_default_home", askedDefaultHome() + 1).apply(); }

    // ------------------------------------------------------------ OBD2

    static final String BT = "bt", WIFI = "wifi", BLE = "ble";

    /** "bt", "wifi" ou null (nenhum adaptador escolhido). */
    String obdKind() { return p.getString("obd_kind", null); }

    /** MAC do Bluetooth ou host:porta do Wi-Fi. */
    String obdAddress() { return p.getString("obd_addr", null); }

    String obdName() { return p.getString("obd_name", null); }

    /** Último app que tocou música (Deezer, Spotify...): o cartão de música mostra e abre ele. */
    String lastMusicPkg() { return p.getString("last_music_pkg", null); }

    void setLastMusicPkg(String pkg) {
        if (pkg != null && !pkg.equals(lastMusicPkg())) p.edit().putString("last_music_pkg", pkg).apply();
    }

    void setObd(String kind, String address, String name) {
        p.edit().putString("obd_kind", kind).putString("obd_addr", address).putString("obd_name", name).apply();
    }

    void clearObd() {
        p.edit().remove("obd_kind").remove("obd_addr").remove("obd_name").apply();
    }

    /** Nomes comuns de adaptadores OBD2 Bluetooth. */
    static boolean looksLikeObd(String name) {
        if (name == null || looksLikePhone(name)) return false;
        String n = name.toUpperCase(java.util.Locale.ROOT);
        String[] keys = {"OBD", "ELM", "327", "V-LINK", "VLINK", "VGATE", "ICAR", "KONNWEI", "VIECAR",
                "VEEPEAK", "CARISTA", "KW90", "KW9", "LELINK", "BAFX", "SCAN", "CHX", "IOS-V"};
        for (String k : keys) if (n.contains(k)) return true;
        return false;
    }

    /** Celulares, fones e relógios: nunca são o adaptador OBD2. */
    static boolean looksLikePhone(String name) {
        if (name == null) return false;
        String n = name.toUpperCase(java.util.Locale.ROOT);
        String[] keys = {"IPHONE", "IPAD", "APPLE WATCH", "AIRPODS", "GALAXY", "SAMSUNG", "SM-", "REDMI",
                "XIAOMI", "POCO", "MOTO", "MOTOROLA", "PIXEL", "HUAWEI", "HONOR", "NOKIA", "ASUS", "ZENFONE",
                "REALME", "OPPO", "VIVO", "ONEPLUS", "LG-", "BUDS", "JBL", "WATCH", "MACBOOK"};
        for (String k : keys) if (n.contains(k)) return true;
        return false;
    }

    boolean obdConfigured() { return obdKind() != null && obdAddress() != null; }

    /** Litros no tanque logo depois do último abastecimento (-1 = não sabe). */
    double tankStartLiters() { return p.getFloat("tank_start_l", -1f); }

    void setTankStartLiters(double l) { p.edit().putFloat("tank_start_l", (float) l).apply(); }

    boolean autoConnect() { return p.getBoolean("obd_auto", true); }

    void setAutoConnect(boolean v) { p.edit().putBoolean("obd_auto", v).apply(); }

    int fuelType() { return p.getInt("fuel", Fuel.GASOLINE); }

    void setFuelType(int t) { p.edit().putInt("fuel", t).apply(); }

    int engine() {
        int e = p.getInt("engine", 0);
        return e < 0 || e >= Car.ENGINES.length ? 0 : e;
    }

    void setEngine(int e) { p.edit().putInt("engine", e).apply(); }

    double displacementL() { return Car.ENGINE_L[engine()]; }

    /** Preço do litro; o modo automático usa o preço da gasolina. */
    double price(int fuel) {
        return fuel == Fuel.ETHANOL ? p.getFloat("price_eth", 4.29f) : p.getFloat("price_gas", 6.29f);
    }

    void setPrice(int fuel, double v) {
        p.edit().putFloat(fuel == Fuel.ETHANOL ? "price_eth" : "price_gas", (float) v).apply();
    }

    double calibration(int fuel) {
        return p.getFloat(fuel == Fuel.ETHANOL ? "cal_eth" : "cal_gas", 1f);
    }

    /** O tanque atual começou cheio (só então o próximo tanque cheio pode calibrar). */
    boolean tankStartedFull() { return p.getBoolean("tank_full", false); }

    void setTankStartedFull(boolean v) { p.edit().putBoolean("tank_full", v).apply(); }

    boolean calFixDone() { return p.getBoolean("cal_fix_2917", false); }

    void setCalFixDone() { p.edit().putBoolean("cal_fix_2917", true).apply(); }

    void setCalibration(int fuel, double v) {
        p.edit().putFloat(fuel == Fuel.ETHANOL ? "cal_eth" : "cal_gas", (float) v).apply();
    }

    /** A calibração deste combustível veio da média da bomba (km do painel): só ela pode mudar de novo. */
    boolean calFromPump(int fuel) { return p.getBoolean(fuel == Fuel.ETHANOL ? "cal_pump_eth" : "cal_pump_gas", false); }

    void setCalFromPump(int fuel, boolean v) {
        p.edit().putBoolean(fuel == Fuel.ETHANOL ? "cal_pump_eth" : "cal_pump_gas", v).apply();
    }

    // ------------------------------------------------------------ manutenção

    Maint.Item[] maintItems() { return Maint.parse(p.getString("maint", null)); }

    void setMaintItems(Maint.Item[] items) { p.edit().putString("maint", Maint.serialize(items)).apply(); }

    /**
     * km do painel agora: o que o usuário informou mais o que o OBD2 contou depois.
     * NaN enquanto ele não informar.
     */
    double odometer(TripStore store) {
        float base = p.getFloat("odo_base", -1f);
        if (base < 0) return Double.NaN;
        return base + Math.max(0, store.totalKm() - p.getFloat("odo_at_total", 0f));
    }

    /** Abastecimentos com km do painel e litros (consumo medido na bomba). */
    PumpLog pumpLog() { return PumpLog.parse(p.getString("pump_log", "")); }

    void setPumpLog(PumpLog log) { p.edit().putString("pump_log", log.serialize()).apply(); }

    void setOdometer(double panelKm, TripStore store) {
        p.edit().putFloat("odo_base", (float) panelKm).putFloat("odo_at_total", (float) store.totalKm()).apply();
    }

    /** Dia (yyyymmdd) do último aviso de manutenção, para avisar no máximo uma vez por dia. */
    int maintNotifiedDay() { return p.getInt("maint_day", 0); }

    void setMaintNotifiedDay(int d) { p.edit().putInt("maint_day", d).apply(); }

    // ------------------------------------------------------------ painel esportivo

    long best0to100() { return p.getLong("best_0_100", -1); }

    void setBest0to100(long ms) { p.edit().putLong("best_0_100", ms).apply(); }

    // ------------------------------------------------------------ voz, velocidade e brilho

    /** Avisos falados (alertas, velocidade, resumo da viagem, manutenção). */
    boolean voice() { return p.getBoolean("voice", true); }

    void setVoice(boolean v) { p.edit().putBoolean("voice", v).apply(); }

    /** Correção da tensão lida pelo adaptador, em volts (somada à leitura; 0 = sem correção). */
    double voltsFix() { return p.getFloat("volts_fix", 0f); }

    void setVoltsFix(double v) { p.edit().putFloat("volts_fix", (float) v).apply(); }

    /** Quedas da conexão com o adaptador com o motor ligado (ver {@link Drops}). */
    String obdDrops() { return p.getString("obd_drops", ""); }

    void setObdDrops(String s) { p.edit().putString("obd_drops", s).apply(); }

    /** Avisos de tensão (bateria/alternador fraco e tensão alta). */
    boolean voltageAlerts() { return p.getBoolean("volt_alerts", true); }

    void setVoltageAlerts(boolean on) { p.edit().putBoolean("volt_alerts", on).apply(); }

    /** Aviso de porta aberta: de onde ler na central (achado no teste da porta) e o valor com a porta fechada. */
    String doorSource() { return p.getString("door_src", ""); }

    String doorClosed() { return p.getString("door_closed", ""); }

    /** Valor de cada porta ensinada ({@link DoorMap}): "128=1;64=2". */
    String doorMap() { return p.getString("door_map", ""); }

    void setDoorMap(String m) { p.edit().putString("door_map", m).apply(); }

    void setDoor(String src, String closed, String map) {
        p.edit().putString("door_src", src).putString("door_closed", closed).putString("door_map", map).apply();
    }

    /** Aviso de velocidade pelo limite da rua (do mapa), em vez de um número fixo. */
    static final int LIMIT_ROAD = -1;

    /** Limite do aviso de velocidade em km/h; 0 = desligado; LIMIT_ROAD = o limite da rua. */
    int speedLimit() { return p.getInt("speed_limit", 0); }

    /** Placa com o limite da rua no mapa (baixa os limites do mapa aberto). */
    boolean roadAlerts() { return p.getBoolean("road_limits", true); }

    void setRoadAlerts(boolean v) { p.edit().putBoolean("road_limits", v).apply(); }

    void setSpeedLimit(int v) { p.edit().putInt("speed_limit", v).apply(); }

    /** Tamanho das letras em % (100 = normal), do menu Visual. */
    static final int[] TEXT_SIZES = {100, 115, 130, 145};
    static final String[] TEXT_SIZE_NAMES = {"Normal", "Grande", "Maior", "Muito grande"};

    int textSize() { return p.getInt("text_size", 100); }

    void setTextSize(int v) { p.edit().putInt("text_size", v).apply(); }

    /** Tamanho dos ícones dos atalhos e da tela de apps em % (100 = normal), do menu Visual. */
    static final int[] ICON_SIZES = {100, 115, 130, 145};

    int iconSize() { return p.getInt("icon_size", 100); }

    void setIconSize(int v) { p.edit().putInt("icon_size", v).apply(); }

    /** Brilho à noite em %; 0 = desligado. */
    int nightLevel() { return p.getInt("night_level", 0); }

    void setNightLevel(int v) { p.edit().putInt("night_level", v).apply(); }

    boolean nightActive() { return p.getBoolean("night_active", false); }

    void setNightActive(boolean v) { p.edit().putBoolean("night_active", v).apply(); }

    /** Brilho e modo (manual/automático) de antes de escurecer, para devolver de manhã. */
    int[] dayBrightness() { return new int[]{p.getInt("day_bright", -1), p.getInt("day_bright_mode", -1)}; }

    void setDayBrightness(int level, int mode) {
        p.edit().putInt("day_bright", level).putInt("day_bright_mode", mode).apply();
    }

    /** Última posição do GPS (para o horário do pôr do sol); Brasília se nunca teve. */
    double[] lastLocation() {
        float lat = p.getFloat("last_lat", 999f), lon = p.getFloat("last_lon", 999f);
        return lat > 90 ? new double[]{Sun.DEFAULT_LAT, Sun.DEFAULT_LON} : new double[]{lat, lon};
    }

    void setLastLocation(double lat, double lon) {
        p.edit().putFloat("last_lat", (float) lat).putFloat("last_lon", (float) lon).apply();
    }

    // ------------------------------------------------------------ navegação (visual Painel)

    static final int NAV_MAPS = 0, NAV_WAZE = 1;

    /** App para mandar a rota: Google Maps ou Waze. */
    int navApp() { return p.getInt("nav_app", NAV_WAZE); }

    void setNavApp(int a) { p.edit().putInt("nav_app", a).apply(); }

    /** Casa ("home") ou Trabalho ("work"); null se ainda não foi salvo. */
    Places.Place place(String key) { return Places.Place.parse(p.getString("place_" + key, null)); }

    void setPlace(String key, Places.Place pl) {
        p.edit().putString("place_" + key, pl == null ? null : pl.serialize()).apply();
    }

    /** Voz da navegação do cartão (independe dos outros avisos falados). */
    boolean navVoice() { return p.getBoolean("nav_voice", true); }

    void setNavVoice(boolean v) { p.edit().putBoolean("nav_voice", v).apply(); }

    /** Navegando, o mapa gira para a frente do carro (false = norte sempre para cima). */
    boolean mapHeadingUp() { return p.getBoolean("map_heading_up", true); }

    void setMapHeadingUp(boolean v) { p.edit().putBoolean("map_heading_up", v).apply(); }

    /** Zoom do mapa da tela inicial. */
    int mapZoom() { return p.getInt("map_zoom", 16); }

    void setMapZoom(int z) { p.edit().putInt("map_zoom", z).apply(); }

    // ------------------------------------------------------------ manobra (câmera de ré)

    boolean manobraLines() { return p.getBoolean("manobra_linhas", false); } // a câmera já desenha as dela

    void setManobraLines(boolean on) { p.edit().putBoolean("manobra_linhas", on).apply(); }

    boolean manobraMirror() { return p.getBoolean("manobra_espelho", false); }

    void setManobraMirror(boolean on) { p.edit().putBoolean("manobra_espelho", on).apply(); }

    /** -1 = escolher sozinho (a primeira câmera "de trás"). */
    int manobraCamera() { return p.getInt("manobra_camera2", -1); }

    void setManobraCamera(int id) { p.edit().putInt("manobra_camera2", id).apply(); }

    boolean manobraAuto() { return p.getBoolean("manobra_auto", true); }

    void setManobraAuto(boolean on) { p.edit().putBoolean("manobra_auto", on).apply(); }

    /** Já perguntou uma vez pela permissão "Sobrepor a outros apps". */
    boolean overlayAsked() { return p.getBoolean("overlay_asked", false); }

    void setOverlayAsked() { p.edit().putBoolean("overlay_asked", true).apply(); }

    /** -1 = o que a central diz; senão 0, 90, 180 ou 270 graus. */
    int manobraRotation() { return p.getInt("manobra_giro", -1); }

    void setManobraRotation(int deg) { p.edit().putInt("manobra_giro", deg).apply(); }

    /** "" = escolher sozinho; senão "720x480" etc. */
    String manobraSize() { return p.getString("manobra_tamanho", ""); }

    void setManobraSize(String s) { p.edit().putString("manobra_tamanho", s).apply(); }
}
