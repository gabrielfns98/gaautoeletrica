package br.com.gaautoeletrica.c4launcher;

import android.app.NotificationManager;
import android.app.Service;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothSocket;
import android.bluetooth.BluetoothClass;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.IBinder;
import android.os.SystemClock;

import java.io.Closeable;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.lang.reflect.Method;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.util.UUID;

/**
 * Mantém a conexão com o adaptador OBD2 e registra o consumo mesmo com outro app
 * (Waze, Spotify...) na frente. Reconecta sozinho quando o carro liga de novo.
 */
public class ObdService extends Service implements ObdEngine.Params, ObdEngine.Listener {
    private static final UUID SPP = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB");

    private Prefs prefs;
    private TripStore store;
    private Thread worker;
    private volatile boolean stopped;
    private volatile Closeable conn;
    private volatile ObdEngine engine;
    private long lastReadingAt, lastSave, lastNotify;
    /** Adaptador achado na busca automática; vira o escolhido quando responder. */
    private volatile String[] pendingAuto;
    private int searchRound;
    /** Tentativas seguidas em que o adaptador salvo nem respondeu. */
    private int silentStreak;
    /** A conexão atual já leu o motor ligado: se cair agora, é queda no meio do caminho. */
    private boolean sessionRan;
    /** Depois de uma queda com o motor ligado, tenta de novo logo (não espera o intervalo maior). */
    static final long QUICK_RETRY_MS = 2000;
    /** O adaptador respondeu nesta tentativa (mesmo com o carro desligado). */
    private volatile boolean adapterAnswered;
    private final Alerts alerts = new Alerts();
    private FuelInfo fuelInfo;
    private long fuelInfoAt;
    /** Nota de direção: arrancadas e freadas fortes. */
    private final Eco.Detector detector = new Eco.Detector();
    /** Andou desde o último resumo; o resumo aparece quando o motor fica desligado por alguns segundos. */
    private boolean summaryPending;
    private long engineOffSince;

    /** Última busca por aparelhos Bluetooth ainda não pareados. */
    private long lastDiscovery;
    private int discoveries;
    private static final long DISCOVERY_EVERY_MS = 120000, DISCOVERY_MS = 12000, BLE_SCAN_MS = 8000;
    /** Quantas vezes já pedimos a senha a cada adaptador (1234 primeiro, depois 0000). */
    private final java.util.Map<String, Integer> pinTries = new java.util.HashMap<>();

    /**
     * Responde sozinho ao pedido de senha do adaptador OBD2 ao parear
     * (1234 na primeira vez, 0000 na seguinte). Se a central não deixar,
     * aparece a janela normal de senha do Android.
     */
    private final BroadcastReceiver pairing = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            BluetoothDevice d = i.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE);
            if (d == null) return;
            String name;
            try { name = d.getName(); } catch (SecurityException e) { return; }
            if (!Prefs.looksLikeObd(name)) return;
            int variant = i.getIntExtra(BluetoothDevice.EXTRA_PAIRING_VARIANT, -1);
            if (variant != BluetoothDevice.PAIRING_VARIANT_PIN) return;
            Integer n = pinTries.get(d.getAddress());
            int tries = n == null ? 0 : n;
            pinTries.put(d.getAddress(), tries + 1);
            String pin = tries % 2 == 0 ? "1234" : "0000";
            try {
                if (d.setPin(pin.getBytes("US-ASCII"))) {
                    Obd.setStatus("Pareando com " + name + " (senha " + pin + ")…", false);
                    try { abortBroadcast(); } catch (RuntimeException ignored) {}
                }
            } catch (Exception ignored) {
                // Sem permissão: fica a janela de senha do sistema.
            }
        }
    };

    /** Endereços padrão dos adaptadores ELM327 Wi-Fi. */
    private static final String[] WIFI_DEFAULTS = {"192.168.0.10:35000", "192.168.1.10:35000"};

    static void start(Context c) { c.startService(new Intent(c, ObdService.class)); }

    /**
     * Pede a leitura (ou o apagamento) dos códigos de falha. Devolve false se não está
     * conectado ao carro agora. O resultado chega em {@link Obd#dtc}.
     */
    static boolean requestDtc(boolean clear) {
        ObdService s = instance;
        ObdEngine e = s == null ? null : s.engine;
        if (e == null || !Obd.connected) return false;
        if (clear) e.requestClear();
        else e.requestDtc();
        return true;
    }

    /**
     * Liga o serviço de fora da tela (central ligou, app atualizado). No Android 8+
     * precisa ser startForegroundService (chamado por reflexão: compilamos com a API 23).
     */
    static void startFromBackground(Context c) {
        Intent i = new Intent(c, ObdService.class);
        try {
            if (Build.VERSION.SDK_INT >= 26) {
                Context.class.getMethod("startForegroundService", Intent.class).invoke(c, i);
            } else {
                c.startService(i);
            }
        } catch (Exception e) {
            try { c.startService(i); } catch (RuntimeException ignored) {}
        }
    }

    private static volatile ObdService instance;
    private final Object wake = new Object();
    private boolean kicked;
    /** Pode ligar o Bluetooth sozinho uma vez a cada vez que a central liga ou acorda. */
    private volatile boolean btAutoOn = true;

    static final String BT_OFF = "O Bluetooth da central está desligado. Ligue nos ajustes de Bluetooth da central";

    /**
     * Tenta conectar agora, sem esperar o fim da pausa entre tentativas
     * (central acordou, Bluetooth voltou, tela inicial apareceu).
     */
    static void kick() {
        ObdService s = instance;
        if (s == null) return;
        synchronized (s.wake) {
            s.kicked = true;
            s.wake.notifyAll();
        }
    }

    /** Central acordou (tela ligou) ou o Bluetooth acabou de ligar: tenta já. */
    private final BroadcastReceiver wakeUp = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            String a = i.getAction();
            if (BluetoothAdapter.ACTION_STATE_CHANGED.equals(a)) {
                if (i.getIntExtra(BluetoothAdapter.EXTRA_STATE, -1) != BluetoothAdapter.STATE_ON) return;
            } else {
                btAutoOn = true; // central acordou: pode ligar o Bluetooth de novo, como ao abrir o Torque
            }
            kick();
        }
    };

    static void stop(Context c) { c.stopService(new Intent(c, ObdService.class)); }

    static void restart(Context c) {
        stop(c);
        start(c);
    }

    @Override
    public void onCreate() {
        super.onCreate();
        prefs = new Prefs(this);
        store = TripStore.get(this);
        if (Obd.sprint.bestMs < 0) Obd.sprint.bestMs = prefs.best0to100();
        if (prefs.voice()) Voice.get(this); // a voz demora a carregar: já deixa pronta
        startForeground(Compat.NOTIFICATION_ID,
                Compat.obdNotification(this, "Computador de bordo", "Conectando ao OBD2…"));
        Obd.running = true;
        instance = this;
        try {
            IntentFilter w = new IntentFilter(Intent.ACTION_SCREEN_ON);
            w.addAction(Intent.ACTION_USER_PRESENT);
            w.addAction(BluetoothAdapter.ACTION_STATE_CHANGED);
            registerReceiver(wakeUp, w);
        } catch (RuntimeException ignored) {}
        try {
            IntentFilter f = new IntentFilter(BluetoothDevice.ACTION_PAIRING_REQUEST);
            f.setPriority(IntentFilter.SYSTEM_HIGH_PRIORITY - 1);
            registerReceiver(pairing, f);
        } catch (RuntimeException ignored) {}
        worker = new Thread(new Runnable() {
            @Override public void run() { loop(); }
        }, "obd");
        worker.start();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) { return START_STICKY; }

    @Override
    public IBinder onBind(Intent intent) { return null; }

    @Override
    public void onDestroy() {
        stopped = true;
        ObdEngine e = engine;
        if (e != null) e.stop();
        closeQuietly(conn);
        if (worker != null) worker.interrupt();
        try { unregisterReceiver(pairing); } catch (RuntimeException ignored) {}
        try { unregisterReceiver(wakeUp); } catch (RuntimeException ignored) {}
        if (instance == this) instance = null;
        store.save();
        Obd.running = false;
        Obd.setStatus(prefs.obdConfigured() ? "Desconectado" : "Nenhum adaptador OBD2 encontrado", false);
        super.onDestroy();
    }

    private void loop() {
        long backoff = 3000;
        while (!stopped) {
            adapterAnswered = false;
            sessionRan = false;
            try {
                connectAndRun();
                backoff = 3000;
            } catch (Exception e) {
                silentStreak = adapterAnswered ? 0 : silentStreak + 1;
                if (stopped) break;
                String msg = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
                // Caiu com o motor ligado (não foi a ignição desligando nem a central indo dormir):
                // anota e tenta de novo logo, sem esperar o intervalo das tentativas anteriores,
                // que chega a 15 s.
                if (sessionRan && !(e instanceof ObdEngine.CarSilent) && screenOn()) {
                    backoff = QUICK_RETRY_MS;
                    prefs.setObdDrops(Drops.add(prefs.obdDrops(), System.currentTimeMillis(), msg));
                }
                Obd.setStatus(msg + " · tentando de novo em " + backoff / 1000 + " s", false);
                notifyText(msg);
            } finally {
                closeQuietly(conn);
                conn = null;
                engine = null;
                if (summaryPending) showTripSummary(); // ignição desligada: o carro parou de responder
                store.save();
                alerts.reset();
                cancelAlert();
            }
            boolean woke;
            try {
                woke = pause(backoff);
            } catch (InterruptedException ie) {
                break;
            }
            // Acordou por aviso (central ligou, Bluetooth voltou): recomeça do intervalo curto.
            // O adaptador salvo não responde há um tempo (carro desligado, tirado da tomada):
            // tenta com menos frequência para não ocupar o Bluetooth da central à toa.
            long max = !prefs.obdConfigured() ? 60000 : silentStreak >= 6 ? 60000 : 15000;
            backoff = woke ? 3000 : Math.min(backoff * 2, max);
        }
    }

    /** Tela acesa: a central está ligada. Com a tela apagada ela está indo dormir (carro desligado). */
    @SuppressWarnings("deprecation")
    private boolean screenOn() {
        try {
            android.os.PowerManager pm = (android.os.PowerManager) getSystemService(POWER_SERVICE);
            return pm == null || (Build.VERSION.SDK_INT >= 20 ? pm.isInteractive() : pm.isScreenOn());
        } catch (RuntimeException e) {
            return true;
        }
    }

    /** Espera até ms milissegundos ou até um {@link #kick()}; devolve true se foi chamado. */
    private boolean pause(long ms) throws InterruptedException {
        long end = System.currentTimeMillis() + ms;
        synchronized (wake) {
            while (!kicked && !stopped) {
                long left = end - System.currentTimeMillis();
                if (left <= 0) break;
                wake.wait(left);
            }
            boolean k = kicked;
            kicked = false;
            if (!k) return false;
        }
        Thread.sleep(1500); // o Bluetooth recém-ligado ainda precisa de um instante
        return true;
    }

    private void connectAndRun() throws IOException {
        if (!prefs.obdConfigured()) {
            if (!prefs.autoConnect()) {
                Obd.setStatus("Escolha o adaptador OBD2 em Ajustes", false);
                stopSelf();
                stopped = true;
                return;
            }
            searchAndRun(null, true);
            return;
        }
        // O adaptador salvo não responde há várias tentativas: procura outro
        // (pode ter sido escolhido o aparelho errado ou trocado de adaptador).
        if (prefs.autoConnect() && silentStreak >= 3 && silentStreak % 3 == 0) {
            if (searchAndRun(prefs.obdAddress(), false)) return;
        }
        String name = prefs.obdName() == null ? prefs.obdAddress() : prefs.obdName();
        // Salvo um celular (ex.: o iPhone escolhido sem querer): esquece e procura o OBD2 de verdade.
        if (!Prefs.WIFI.equals(prefs.obdKind()) && savedIsPhone()) {
            prefs.clearObd();
            Obd.setStatus(name + " é um celular, não o OBD2. Procurando o adaptador…", false);
            searchAndRun(null, true);
            return;
        }
        Obd.setStatus("Conectando a " + name + "…", false);
        InputStream in;
        OutputStream out;
        if (Prefs.WIFI.equals(prefs.obdKind())) {
            String[] hp = prefs.obdAddress().split(":");
            Socket s = new Socket();
            conn = s;
            s.connect(new InetSocketAddress(hp[0], hp.length > 1 ? Integer.parseInt(hp[1]) : 35000), 6000);
            s.setTcpNoDelay(true);
            in = s.getInputStream();
            out = s.getOutputStream();
        } else if (Prefs.BLE.equals(prefs.obdKind())) {
            BluetoothAdapter a = BluetoothAdapter.getDefaultAdapter();
            if (a == null) throw new IOException("Esta central não tem Bluetooth Android padrão. Use um adaptador Wi-Fi");
            if (!turnOnBluetooth(a)) throw new IOException(BT_OFF);
            if (Build.VERSION.SDK_INT < 18) throw new IOException("Esta central não tem Bluetooth 4.0 (BLE)");
            BleLink l = new BleLink();
            conn = l;
            l.connect(this, a.getRemoteDevice(prefs.obdAddress()));
            in = l.input();
            out = l.output();
        } else {
            BluetoothSocket s = connectBluetooth(prefs.obdAddress());
            in = s.getInputStream();
            out = s.getOutputStream();
        }
        runEngine(in, out);
    }

    private boolean savedIsPhone() {
        if (Prefs.looksLikePhone(prefs.obdName())) return true;
        BluetoothAdapter a = BluetoothAdapter.getDefaultAdapter();
        if (a == null || prefs.obdAddress() == null) return false;
        try {
            return notObd(a.getRemoteDevice(prefs.obdAddress()));
        } catch (RuntimeException e) {
            return false;
        }
    }

    /**
     * Busca automática. Ordem:
     * <ol>
     * <li>aparelhos Bluetooth pareados com nome de OBD2 (OBDII, ELM327, V-LINK, Vgate...);</li>
     * <li>outros pareados sem categoria (muitos ELM327 baratos não dizem o que são);</li>
     * <li>busca por aparelhos OBD2 ainda não pareados (no máximo a cada 2 min);
     *     ao conectar, o Android pareia e a senha 1234/0000 é respondida sozinha;</li>
     * <li>os endereços padrão dos adaptadores Wi-Fi.</li>
     * </ol>
     * O primeiro que responder como ELM327 fica salvo como o adaptador.
     */
    private boolean searchAndRun(String exclude, boolean failIfNone) throws IOException {
        Obd.setStatus("Procurando adaptador OBD2…", false);
        notifyText("Procurando adaptador OBD2…");
        java.util.List<BluetoothDevice> bt = new java.util.ArrayList<>();
        java.util.List<String> pairedNames = new java.util.ArrayList<>();
        BluetoothAdapter a = BluetoothAdapter.getDefaultAdapter();
        boolean btOn = turnOnBluetooth(a);
        // Mesmo com o Android dizendo "desligado" olha os pareados: em algumas centrais o
        // Bluetooth funciona assim mesmo (o desligado de verdade devolve a lista vazia).
        if (a != null) {
            try {
                java.util.List<BluetoothDevice> other = new java.util.ArrayList<>();
                java.util.Set<BluetoothDevice> bonded = a.getBondedDevices();
                if (bonded == null) bonded = java.util.Collections.emptySet();
                for (BluetoothDevice d : bonded) {
                    String nm = d.getName();
                    boolean phone = notObd(d);
                    pairedNames.add((nm == null ? d.getAddress() : nm) + (phone ? " (celular/som, ignorado)" : ""));
                    if (phone || d.getAddress().equals(exclude)) continue;
                    if (Prefs.looksLikeObd(nm)) bt.add(d);
                    else if (uncategorized(d)) other.add(d);
                }
                bt.addAll(other);
            } catch (RuntimeException ignored) {}
        }
        // Começa por um candidato diferente a cada rodada, para um aparelho que
        // só parece OBD não travar a busca nos outros.
        int n = bt.size(), start = n == 0 ? 0 : searchRound++ % n;
        for (int i = 0; i < n && !stopped; i++) {
            if (tryBluetooth(bt.get((start + i) % n))) return true;
        }
        // Nenhum pareado respondeu: procura adaptadores por perto ainda não pareados.
        boolean noLocation = false;
        // A busca por aparelhos novos ocupa o rádio da central por ~20 s e atrapalha o Wi-Fi e o
        // som do celular (é o mesmo chip): só sem adaptador salvo e no máximo 3 vezes por partida.
        if (a != null && btOn && !stopped && !prefs.obdConfigured() && discoveries < 3
                && System.currentTimeMillis() - lastDiscovery > DISCOVERY_EVERY_MS) {
            lastDiscovery = System.currentTimeMillis();
            discoveries++;
            if (!canDiscover()) {
                noLocation = true;
            } else {
                for (BluetoothDevice d : discover(a, exclude)) {
                    if (stopped) return true;
                    if (tryBluetooth(d)) return true;
                }
                // Adaptadores Bluetooth 4.0 (BLE), os "compatíveis com iPhone": não pareiam nem
                // aparecem na busca normal.
                if (Build.VERSION.SDK_INT >= 18 && !stopped) {
                    Obd.setStatus("Procurando OBD2 Bluetooth 4.0 (BLE)…", false);
                    for (BluetoothDevice d : BleLink.scan(a, BLE_SCAN_MS, exclude)) {
                        if (stopped) return true;
                        if (tryBle(d)) return true;
                    }
                }
            }
        }
        for (String addr : WIFI_DEFAULTS) {
            if (stopped) return true;
            if (addr.equals(exclude)) continue;
            String[] hp = addr.split(":");
            Socket s = new Socket();
            conn = s;
            try {
                s.connect(new InetSocketAddress(hp[0], Integer.parseInt(hp[1])), 1500);
            } catch (IOException e) {
                closeQuietly(s);
                conn = null;
                continue;
            }
            s.setTcpNoDelay(true);
            pendingAuto = new String[]{Prefs.WIFI, addr, "Wi-Fi " + addr};
            runEngine(s.getInputStream(), s.getOutputStream());
            return true;
        }
        if (!failIfNone) return false;
        if (a == null) throw new IOException("Esta central não tem Bluetooth Android padrão. Use um adaptador Wi-Fi");
        if (!btOn && !bluetoothOn(a)) throw new IOException(BT_OFF);
        if (noLocation) {
            throw new IOException("Permita a Localização para o launcher (Ajustes do Android > Apps > " + Car.NAME + ") "
                    + "para ele achar o OBD2, ou pareie o OBD2 no Bluetooth da central (senha 1234)");
        }
        if (n == 0) {
            throw new IOException("O OBD2 não está pareado. Ligue a ignição e pareie o OBD2 (OBDII/ELM327) no "
                    + "Bluetooth da central, senha 1234. Pareados: " + (pairedNames.isEmpty() ? "nenhum" : join(pairedNames)));
        }
        throw new IOException("Adaptador OBD2 não respondeu. Está na tomada OBD e com a ignição ligada?");
    }

    private boolean tryBluetooth(BluetoothDevice d) throws IOException {
        String name;
        try { name = d.getName(); } catch (SecurityException e) { name = null; }
        if (name == null) name = d.getAddress();
        Obd.setStatus("Tentando " + name + "…", false);
        BluetoothSocket s;
        try {
            s = connectBluetooth(d.getAddress());
        } catch (IOException e) {
            return false;
        }
        pendingAuto = new String[]{Prefs.BT, d.getAddress(), name};
        runEngine(s.getInputStream(), s.getOutputStream());
        return true;
    }

    private boolean tryBle(BluetoothDevice d) throws IOException {
        String name;
        try { name = d.getName(); } catch (SecurityException e) { name = null; }
        if (name == null) name = d.getAddress();
        Obd.setStatus("Tentando " + name + " (BLE)…", false);
        BleLink l = new BleLink();
        conn = l;
        try {
            l.connect(this, d);
        } catch (IOException e) {
            closeQuietly(l);
            conn = null;
            return false;
        }
        pendingAuto = new String[]{Prefs.BLE, d.getAddress(), name};
        runEngine(l.input(), l.output());
        return true;
    }

    /** ELM327 baratos costumam se apresentar sem categoria (nem telefone, nem som). */
    private static boolean uncategorized(BluetoothDevice d) {
        if (notObd(d)) return false;
        BluetoothClass c;
        try { c = d.getBluetoothClass(); } catch (RuntimeException e) { return false; }
        if (c == null) return true;
        int major = c.getMajorDeviceClass();
        return major == BluetoothClass.Device.Major.UNCATEGORIZED || major == BluetoothClass.Device.Major.MISC;
    }

    /**
     * Celular, computador, som ou relógio: nunca é o OBD2. Olha a categoria e
     * também o nome, porque algumas centrais não informam a categoria (e o
     * iPhone acabava tratado como um adaptador sem categoria).
     */
    static boolean notObd(BluetoothDevice d) {
        String nm;
        try { nm = d.getName(); } catch (RuntimeException e) { nm = null; }
        if (Prefs.looksLikePhone(nm)) return true;
        BluetoothClass c;
        try { c = d.getBluetoothClass(); } catch (RuntimeException e) { return false; }
        if (c == null) return false;
        int major = c.getMajorDeviceClass();
        return major == BluetoothClass.Device.Major.PHONE || major == BluetoothClass.Device.Major.COMPUTER
                || major == BluetoothClass.Device.Major.AUDIO_VIDEO || major == BluetoothClass.Device.Major.WEARABLE;
    }

    /** No Android 6 ou mais novo, a busca Bluetooth só acha aparelhos com a Localização permitida. */
    private boolean canDiscover() {
        if (Build.VERSION.SDK_INT < 23) return true;
        return checkSelfPermission(android.Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
                || checkSelfPermission(android.Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED;
    }

    /** Procura aparelhos por perto por até 12 s e devolve os que parecem OBD2. */
    private java.util.List<BluetoothDevice> discover(BluetoothAdapter a, final String exclude) {
        final java.util.List<BluetoothDevice> found = new java.util.ArrayList<>();
        final java.util.concurrent.CountDownLatch done = new java.util.concurrent.CountDownLatch(1);
        BroadcastReceiver r = new BroadcastReceiver() {
            @Override public void onReceive(Context c, Intent i) {
                if (BluetoothAdapter.ACTION_DISCOVERY_FINISHED.equals(i.getAction())) {
                    done.countDown();
                    return;
                }
                BluetoothDevice d = i.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE);
                if (d == null || d.getAddress().equals(exclude)) return;
                String nm = i.getStringExtra(BluetoothDevice.EXTRA_NAME);
                try { if (nm == null) nm = d.getName(); } catch (SecurityException ignored) {}
                if (!Prefs.looksLikeObd(nm)) return;
                synchronized (found) {
                    for (BluetoothDevice f : found) if (f.getAddress().equals(d.getAddress())) return;
                    found.add(d);
                }
                Obd.setStatus("Achei " + nm + "…", false);
            }
        };
        IntentFilter f = new IntentFilter(BluetoothDevice.ACTION_FOUND);
        f.addAction(BluetoothAdapter.ACTION_DISCOVERY_FINISHED);
        try {
            registerReceiver(r, f);
        } catch (RuntimeException e) {
            return found;
        }
        try {
            Obd.setStatus("Procurando OBD2 por perto (Bluetooth)…", false);
            a.cancelDiscovery();
            if (a.startDiscovery()) done.await(DISCOVERY_MS, java.util.concurrent.TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (RuntimeException ignored) {
        } finally {
            try { a.cancelDiscovery(); } catch (RuntimeException ignored) {}
            try { unregisterReceiver(r); } catch (RuntimeException ignored) {}
        }
        synchronized (found) { return new java.util.ArrayList<>(found); }
    }

    private static String join(java.util.List<String> l) {
        StringBuilder b = new StringBuilder();
        for (String x : l) {
            if (b.length() > 0) b.append(", ");
            b.append(x);
        }
        return b.toString();
    }

    private void runEngine(InputStream in, OutputStream out) throws IOException {
        lastReadingAt = 0;
        ObdEngine e = new ObdEngine(new Elm(in, out), this, this);
        engine = e;
        if (stopped) return;
        try {
            e.run();
        } finally {
            pendingAuto = null;
        }
    }

    private BluetoothSocket connectBluetooth(String mac) throws IOException {
        BluetoothAdapter a = BluetoothAdapter.getDefaultAdapter();
        if (a == null) throw new IOException("Esta central não tem Bluetooth Android padrão. Use um adaptador Wi-Fi");
        // Desligado: liga (adaptador Bluetooth salvo) e tenta mesmo assim, porque em algumas
        // centrais o Android diz "desligado" e o Bluetooth funciona.
        turnOnBluetooth(a);
        try { a.cancelDiscovery(); } catch (RuntimeException ignored) {}
        BluetoothDevice d = a.getRemoteDevice(mac);
        IOException last = null;
        for (int attempt = 0; attempt < 3 && !stopped; attempt++) {
            BluetoothSocket s = null;
            try {
                if (attempt == 0) s = d.createRfcommSocketToServiceRecord(SPP);
                else if (attempt == 1) s = d.createInsecureRfcommSocketToServiceRecord(SPP);
                else {
                    // Alguns adaptadores baratos só aceitam o canal 1 direto.
                    Method m = d.getClass().getMethod("createRfcommSocket", int.class);
                    s = (BluetoothSocket) m.invoke(d, 1);
                }
                conn = s;
                s.connect();
                return s;
            } catch (IOException e) {
                last = e;
                closeQuietly(s);
            } catch (ReflectiveOperationException | RuntimeException e) {
                last = new IOException(e.getMessage());
                closeQuietly(s);
            }
        }
        if (!bluetoothOn(a)) throw new IOException(BT_OFF, last);
        throw new IOException("Adaptador não respondeu. Está ligado na tomada OBD e pareado?", last);
    }

    private static boolean bluetoothOn(BluetoothAdapter a) {
        try {
            return a != null && a.isEnabled();
        } catch (RuntimeException e) {
            return false;
        }
    }

    /**
     * Liga o Bluetooth da central se estiver desligado, como o Torque faz: em muitas centrais o
     * Bluetooth "do Android" fica desligado (o do telefone do carro é outro). Só para quem usa
     * OBD2 Bluetooth: com o adaptador Bluetooth salvo, uma vez a cada vez que a central liga ou
     * acorda; sem adaptador salvo, quando a pessoa abre a tela do OBD2. Espera até ~10 s.
     */
    private boolean turnOnBluetooth(BluetoothAdapter a) {
        if (a == null) return false;
        if (bluetoothOn(a)) return true;
        String k = prefs.obdKind();
        if (Prefs.WIFI.equals(k)) return false;
        boolean savedBt = Prefs.BT.equals(k) || Prefs.BLE.equals(k);
        if (!Obd.btWanted && !(savedBt && btAutoOn)) return false;
        Obd.btWanted = false;
        btAutoOn = false;
        Obd.setStatus("Ligando o Bluetooth da central…", false);
        try {
            if (!a.enable()) return false;
        } catch (RuntimeException e) {
            return false; // sem permissão nesta central
        }
        for (int i = 0; i < 50 && !stopped; i++) {
            SystemClock.sleep(200);
            if (bluetoothOn(a)) {
                Obd.setStatus("Bluetooth da central ligado. Procurando o OBD2…", false);
                SystemClock.sleep(1500); // recém-ligado: a lista de pareados ainda está carregando
                return true;
            }
        }
        return bluetoothOn(a);
    }

    // ------------------------------------------------------------ ObdEngine.Params

    @Override public int fuelType() { return prefs.fuelType(); }

    @Override public double displacementL() { return prefs.displacementL(); }

    @Override public double calibration(int fuelType) { return prefs.calibration(fuelType); }

    // ------------------------------------------------------------ ObdEngine.Listener

    @Override
    public void onStatus(String text) { Obd.setStatus(text, text.startsWith("Conectado")); }

    @Override
    public void onAdapter(String version) {
        adapterAnswered = true;
        silentStreak = 0;
        String[] p = pendingAuto;
        if (p == null || version == null) return;
        String v = version.toUpperCase(java.util.Locale.ROOT);
        if (v.contains("ELM") || v.contains("OBD") || v.contains("STN") || v.contains("V1.") || v.contains("V2.")) {
            prefs.setObd(p[0], p[1], p[2]);
            pendingAuto = null;
            notifyText("Adaptador OBD2 encontrado: " + p[2]);
        }
    }

    @Override
    public void onConnected(String info) {
        Obd.info = info;
        store.onConnected(System.currentTimeMillis(), prefs.fuelType());
        prefs.setObdDrops(Drops.back(prefs.obdDrops(), System.currentTimeMillis()));
        Obd.setStatus("Conectado", true);
        notifyText("Conectado · " + info);
        remindMaintenance();
    }

    /** Lembrete de manutenção: no máximo uma notificação por dia. */
    private void remindMaintenance() {
        long now = System.currentTimeMillis();
        String rem = Maint.reminder(prefs.maintItems(), prefs.odometer(store), now);
        java.util.Calendar c = java.util.Calendar.getInstance();
        int today = c.get(java.util.Calendar.YEAR) * 10000 + (c.get(java.util.Calendar.MONTH) + 1) * 100
                + c.get(java.util.Calendar.DAY_OF_MONTH);
        if (rem == null || prefs.maintNotifiedDay() == today) return;
        prefs.setMaintNotifiedDay(today);
        Voice.say(this, "Manutenção: " + rem);
        try {
            ((NotificationManager) getSystemService(NOTIFICATION_SERVICE)).notify(Compat.MAINT_ID,
                    Compat.infoNotification(this, "Manutenção", rem, "maint"));
        } catch (RuntimeException ignored) {}
    }

    /** Motor desligado: mostra o resumo da viagem (na tela inicial e na notificação). */
    private void showTripSummary() {
        summaryPending = false;
        Accum t = store.trip;
        double since = Math.max(0, store.summaryKm);
        if (t.km < 0.5 || t.km - since < 0.3) return;
        store.summaryKm = t.km;
        String text = TripText.summary(t, prefs);
        Obd.setSummary("Resumo da viagem", text);
        Voice.say(this, TripText.spoken(t, prefs));
        store.save();
        try {
            ((NotificationManager) getSystemService(NOTIFICATION_SERVICE)).notify(Compat.SUMMARY_ID,
                    Compat.infoNotification(this, "Resumo da viagem", text, "trip"));
        } catch (RuntimeException ignored) {}
    }

    @Override
    public void onReading(ObdEngine.Reading r) {
        if (r.engineRunning()) sessionRan = true;
        // Adaptador que mede a tensão errado: a correção vale para a tela e para os avisos.
        r.volts = Alerts.fixVolts(r.volts, prefs.voltsFix());
        alerts.setVoltageAlerts(prefs.voltageAlerts());
        double dt = lastReadingAt == 0 ? 0 : (r.time - lastReadingAt) / 1000.0;
        if (dt > 5) dt = 0; // buraco nos dados: não inventa distância
        lastReadingAt = r.time;
        int event = detector.sample(r.speed, r.time);
        if (r.engineRunning() || r.speed > 0) {
            store.add(dt, Double.isNaN(r.speed) ? 0 : r.speed, r.rpm, r.litersPerHour, r.time, event,
                    prefs.price(store.trip.fuelType));
        }
        ObdEngine e = engine;
        if (e != null) e.sport = Obd.sport;
        if (Obd.sprint.sample(r.speed, r.time) && Obd.sprint.bestMs == Obd.sprint.lastMs) {
            prefs.setBest0to100(Obd.sprint.bestMs);
        }
        // Resumo da viagem: depois de andar, motor desligado (ou sem resposta) por 5 s.
        if (r.engineRunning()) {
            engineOffSince = 0;
            if (r.speed > 0) summaryPending = true;
        } else {
            if (engineOffSince == 0) engineOffSince = r.time;
            if (summaryPending && r.time - engineOffSince >= 5000) showTripSummary();
        }
        if (!Obd.connected || (!Double.isNaN(r.rpm) && !"Conectado".equals(Obd.status))) Obd.setStatus("Conectado", true);
        if (fuelInfo == null || r.time - fuelInfoAt > 30000) { // autonomia muda devagar
            fuelInfo = FuelInfo.get(prefs, store, r);
            fuelInfoAt = r.time;
        }
        FuelPlan.Advice adv = fuelInfo.advice;
        String hint = adv.best < 0 ? null : adv.best == Fuel.ETHANOL ? "etanol" : "gasolina";
        String fresh = alerts.update(r, r.time, fuelInfo.reserveKm, hint);
        Obd.alert = alerts.active();
        // Com som só o que é grave (motor esquentando, bateria/alternador); luz de injeção e
        // motor frio aparecem só na tela, para não apitar toda vez que o carro liga.
        if (fresh != null && (fresh.startsWith("Motor esq") || fresh.startsWith("Bateria") || fresh.startsWith("Tensão"))) {
            showAlert(fresh);
        }
        if (fresh != null) Voice.say(this, "Atenção: " + fresh);
        // Aviso de velocidade: bipe e, com a voz ligada, fala o limite.
        int lim = prefs.speedLimit();
        Obd.speedWarn.limit = lim == Prefs.LIMIT_ROAD ? RoadWatch.limit : lim;
        if (Obd.speedWarn.update(r.speed, r.time)) {
            beep();
            Voice.say(this, "Velocidade acima de " + Obd.speedWarn.limit);
        }
        if (r.time - lastNightCheck > 60000) { // brilho à noite também com outro app na frente
            lastNightCheck = r.time;
            NightLight.apply(this);
        }
        else if (Obd.alert == null) cancelAlert();
        Obd.update(r);
        if (r.time - lastSave > 15000) {
            lastSave = r.time;
            store.saveIfDirty();
        }
        if (r.time - lastNotify > 5000) {
            lastNotify = r.time;
            Accum t = store.trip;
            notifyText("Viagem: " + Ui.num(t.km, 1) + " km · média " + Ui.num(t.kmPerLiter(), 1) + " km/L");
        }
    }

    @Override
    public void onDtc(Dtc.Result r) { Obd.setDtc(r); }

    private boolean alertShown;
    private long lastNightCheck;
    private android.media.ToneGenerator tone;

    private void beep() {
        try {
            if (tone == null) tone = new android.media.ToneGenerator(android.media.AudioManager.STREAM_MUSIC, 90);
            tone.startTone(android.media.ToneGenerator.TONE_PROP_BEEP2, 500);
        } catch (RuntimeException ignored) {}
    }

    private void showAlert(String text) {
        try {
            NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
            nm.notify(Compat.ALERT_ID, Compat.alertNotification(this, text));
            alertShown = true;
        } catch (RuntimeException ignored) {}
    }

    private void cancelAlert() {
        if (!alertShown) return;
        alertShown = false;
        try {
            ((NotificationManager) getSystemService(NOTIFICATION_SERVICE)).cancel(Compat.ALERT_ID);
        } catch (RuntimeException ignored) {}
    }

    private void notifyText(String text) {
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        nm.notify(Compat.NOTIFICATION_ID, Compat.obdNotification(this, "Computador de bordo", text));
    }

    private static void closeQuietly(Closeable c) {
        if (c == null) return;
        try {
            c.close();
        } catch (IOException | RuntimeException ignored) {}
    }
}
