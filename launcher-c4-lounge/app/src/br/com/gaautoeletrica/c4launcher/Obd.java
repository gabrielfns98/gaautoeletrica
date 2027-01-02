package br.com.gaautoeletrica.c4launcher;

import android.os.Handler;
import android.os.Looper;

import java.util.concurrent.CopyOnWriteArrayList;

/** Estado ao vivo do OBD2, compartilhado entre o serviço e as telas. */
final class Obd {
    private Obd() {}

    static volatile boolean running, connected;

    /** O usuário tocou em DESCONECTAR: não reconecta sozinho até ele conectar de novo. */

    static volatile boolean userStopped;
    /**
     * A pessoa abriu a tela do OBD2: se o Bluetooth da central estiver desligado, o serviço pode
     * ligar sozinho (uma vez), como o Torque faz.
     */
    static volatile boolean btWanted;
    static volatile String status = "Desconectado";
    static volatile String info = "";
    static volatile ObdEngine.Reading last;
    /** O carro já informou a temperatura de fora (aparece o cartão LÁ FORA). */
    static volatile boolean ambientSeen;
    /** Alerta atual (motor esquentando, bateria...) ou null. */
    static volatile String alert;
    /** Última leitura dos códigos de falha (null = ainda não leu). */
    static volatile Dtc.Result dtc;

    /** Painel esportivo aberto (o serviço pede leituras mais frequentes). */
    static volatile boolean sport;
    /** Quando conectou (para mostrar o lembrete de manutenção só no começo). */
    static volatile long connectedAt;
    /** Cronômetro 0–100 km/h, alimentado pelo serviço a cada leitura. */
    static final Sprint sprint = new Sprint();
    /** Aviso de velocidade (o serviço alimenta; a tela inicial pinta a velocidade quando passa). */
    static final SpeedWarn speedWarn = new SpeedWarn();

    /** Resumo da última viagem (motor desligado); summarySeq muda a cada resumo novo. */
    static volatile String summaryTitle, summary;
    static volatile int summarySeq, summarySeen;

    static void setSummary(String title, String text) {
        summaryTitle = title;
        summary = text;
        summarySeq++;
        changed();
    }

    static void setDtc(Dtc.Result r) {
        dtc = r;
        changed();
    }

    /** Velocidade (km/h) e consumo (L/h) suavizados para exibição. */
    static volatile double speed = Double.NaN, lph = Double.NaN;

    /** Consumo instantâneo em km/L dos últimos 2 minutos (1 ponto por segundo; NaN = parado). */
    static final int SPARK = 120;
    private static final float[] spark = new float[SPARK];
    private static int sparkCount;
    private static long lastSparkAt;

    private static final CopyOnWriteArrayList<Runnable> listeners = new CopyOnWriteArrayList<>();
    private static final Handler main = new Handler(Looper.getMainLooper());
    private static volatile boolean posted;

    static void addListener(Runnable r) { listeners.addIfAbsent(r); }

    static void removeListener(Runnable r) { listeners.remove(r); }

    static void setStatus(String s, boolean isConnected) {
        status = s;
        if (isConnected && !connected) connectedAt = System.currentTimeMillis();
        connected = isConnected;
        if (!isConnected) {
            speed = Double.NaN;
            lph = Double.NaN;
            alert = null;
        }
        changed();
    }

    static void update(ObdEngine.Reading r) {
        last = r;
        if (!Double.isNaN(r.ambient)) ambientSeen = true;
        double sp = Double.isNaN(r.speed) ? 0 : r.speed;
        speed = Double.isNaN(speed) ? sp : speed * 0.6 + sp * 0.4;
        lph = Double.isNaN(lph) || r.fuelCut ? r.litersPerHour : lph * 0.7 + r.litersPerHour * 0.3;
        if (r.speed >= 0 && Math.abs(sp - speed) > 15) speed = sp; // sem atraso em mudanças grandes
        if (r.time - lastSparkAt >= 1000) {
            lastSparkAt = r.time;
            double v = instantKmL();
            synchronized (spark) {
                System.arraycopy(spark, 1, spark, 0, SPARK - 1);
                spark[SPARK - 1] = Double.isNaN(v) ? Float.NaN : (float) Math.min(v, 99);
                if (sparkCount < SPARK) sparkCount++;
            }
        }
        changed();
    }

    /** km/L instantâneo; NaN quando parado (abaixo de 5 km/h). Infinity = corte de combustível. */
    static double instantKmL() {
        double s = speed, l = lph;
        if (!(s >= 5)) return Double.NaN;
        if (!(l > 0.05)) return Double.POSITIVE_INFINITY;
        return s / l;
    }

    static float[] sparkline() {
        synchronized (spark) {
            float[] out = new float[sparkCount];
            System.arraycopy(spark, SPARK - sparkCount, out, 0, sparkCount);
            return out;
        }
    }

    /** Avisa as telas, no máximo ~5 vezes por segundo. */
    static void changed() {
        if (posted) return;
        posted = true;
        main.postDelayed(new Runnable() {
            @Override public void run() {
                posted = false;
                for (Runnable r : listeners) r.run();
            }
        }, 200);
    }
}
