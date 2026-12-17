package br.com.gaautoeletrica.c4launcher;

import android.app.Activity;
import android.app.ActivityOptions;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Rect;
import android.os.Build;
import android.provider.Settings;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * Outro app (Waze, Google Maps, ZLINK / CarPlay / Android Auto) aberto numa janela do tamanho do
 * cartão do mapa, por cima dele. Usa as "janelas de formato livre" do Android 7+: precisa ligar
 * nas opções do desenvolvedor da central (e reiniciar). Sem isso, o app abre em tela cheia.
 */
final class AppWindow {
    private AppWindow() {}

    /** Altura da barra de título das janelas livres no Android 10 (decor_caption.xml). */
    static final int CAPTION_DP = 42;

    /** Quando abriu o app no cartão (para saber se ele cobriu a tela toda). */
    static long launchedAt;
    private static boolean covered;
    private static String lastHow = "-";
    /** O último app aberto no cartão. */
    static String lastPkg;
    /** Foi fechar o app (Forçar parada) para tentar de novo: abre sozinho na volta. */
    static String retryPkg;
    /** A última abertura foi a nova tentativa depois de fechar o app. */
    static boolean lastWasRetry;
    /** App que está (ou deveria estar) aberto no cartão; null = cartão com o nosso mapa. */
    static String cardActive;
    /** Apps já abertos no cartão nesta sessão: a janela livre deles pode ser reaproveitada. */
    static final java.util.Set<String> opened = new java.util.HashSet<>();

    /** A tela inicial sumiu logo depois de abrir: o app veio em tela cheia, não na janela. */
    static void onHostStop() {
        if (launchedAt > 0 && System.currentTimeMillis() - launchedAt < 4000) covered = true;
        launchedAt = 0;
    }

    static boolean consumeCovered() {
        boolean c = covered;
        covered = false;
        if (c) cardActive = null;
        return c;
    }

    /** O que a central diz sobre janelas livres (para o dono mandar quando não funcionar). */
    static String details(Context c) {
        return "Android " + Build.VERSION.RELEASE
                + " · recurso " + (c.getPackageManager().hasSystemFeature("android.software.freeform_window_management") ? "sim" : "não")
                + " · janelas livres " + (setting(c, "enable_freeform_support") != 0 ? "sim" : "não")
                + " · forçar " + (forced(c) ? "sim" : "não") + " · " + lastHow
                + " · pouca memória " + (lowRam(c) ? "sim" : "não")
                + " · sobrepor " + (CardCover.allowed(c) ? "sim" : "não");
    }

    /** Windowing mode "freeform" do Android (constante oculta no SDK). */
    private static final int FREEFORM = 5;

    /** A central aceita janelas livres? (recurso de fábrica ou ligado nas opções do desenvolvedor) */
    static boolean supported(Context c) {
        if (Build.VERSION.SDK_INT < 24) return false;
        if (c.getPackageManager().hasSystemFeature("android.software.freeform_window_management")) return true;
        return setting(c, "enable_freeform_support") != 0;
    }

    /** "Forçar atividades a serem redimensionáveis" (apps que só abrem em tela cheia). */
    static boolean forced(Context c) {
        return setting(c, "force_resizable_activities") != 0;
    }

    static boolean lowRam(Context c) {
        android.app.ActivityManager am = (android.app.ActivityManager) c.getSystemService(Context.ACTIVITY_SERVICE);
        return am != null && am.isLowRamDevice();
    }

    private static int setting(Context c, String key) {
        try {
            return Settings.Global.getInt(c.getContentResolver(), key, 0);
        } catch (Exception e) {
            return 0;
        }
    }

    /**
     * Abre o app na área "bounds" (pixels da tela). Retorna false se o app não está instalado.
     * Com as janelas livres desligadas, o Android ignora a área e abre em tela cheia.
     */
    static boolean open(Activity a, String pkg, Rect bounds) {
        Intent i = a.getPackageManager().getLaunchIntentForPackage(pkg);
        if (i == null) return false;
        lastPkg = pkg;
        lastWasRetry = false;
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        if (Build.VERSION.SDK_INT >= 24 && bounds != null) {
            // Janela nova mesmo se o app já estiver aberto em tela cheia (o Android reaproveita a
            // tarefa antiga e ignora a área).
            // Se já abriu no cartão antes, reaproveita aquela janela (senão cada toque criaria outra).
            if (!opened.contains(pkg)) i.addFlags(Intent.FLAG_ACTIVITY_MULTIPLE_TASK);
            try {
                ActivityOptions o = ActivityOptions.makeBasic();
                ActivityOptions.class.getMethod("setLaunchBounds", Rect.class).invoke(o, bounds);
                boolean mode;
                try {
                    ActivityOptions.class.getMethod("setLaunchWindowingMode", int.class).invoke(o, FREEFORM);
                    mode = true;
                } catch (Throwable blocked) {
                    mode = false; // o Android 10 esconde esse método dos apps
                }
                android.os.Bundle b = o.toBundle();
                // Sem o modo "livre" pedido, a tela cheia ganha e a área é ignorada. A mesma
                // informação vai direto no pacote de opções (é o que o método oculto faz).
                b.putInt("android.activity.windowingMode", FREEFORM);
                lastHow = (mode ? "método" : "pacote") + " " + bounds.toShortString();
                launchedAt = System.currentTimeMillis();
                a.startActivity(i, b);
                opened.add(pkg);
                return true;
            } catch (Throwable e) {
                lastHow = "erro " + e.getClass().getSimpleName() + ": " + e.getMessage(); // cai para o jeito normal
            }
        }
        a.startActivity(i);
        return true;
    }

    static final class App {
        final String pkg, label;

        App(String pkg, String label) { this.pkg = pkg; this.label = label; }
    }

    private static final String[] MAP_WORDS = {"waze", "maps", "zlink", "carplay", "android auto", "carlink",
            "autokit", "easyconn", "tlink", "cplay", "espelh", "mirror", "phonelink", "link"};

    /** Apps que dá para abrir: os de mapa e espelhamento primeiro, depois o resto em ordem. */
    static List<App> apps(Context c) {
        PackageManager pm = c.getPackageManager();
        Intent main = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
        List<App> top = new ArrayList<>(), rest = new ArrayList<>();
        List<String> seen = new ArrayList<>();
        for (ResolveInfo r : pm.queryIntentActivities(main, 0)) {
            String pkg = r.activityInfo.packageName;
            if (pkg.equals(c.getPackageName()) || seen.contains(pkg)) continue;
            seen.add(pkg);
            String label = String.valueOf(r.loadLabel(pm));
            String low = (label + " " + pkg).toLowerCase(Locale.ROOT);
            boolean map = false;
            for (String w : MAP_WORDS) if (low.contains(w)) map = true;
            (map ? top : rest).add(new App(pkg, label));
        }
        Comparator<App> byName = new Comparator<App>() {
            @Override public int compare(App x, App y) { return x.label.compareToIgnoreCase(y.label); }
        };
        Collections.sort(top, byName);
        Collections.sort(rest, byName);
        top.addAll(rest);
        return top;
    }
}
