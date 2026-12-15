package br.com.gaautoeletrica.c4launcher;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.provider.Settings;

import java.text.Normalizer;
import java.util.List;
import java.util.Locale;

/**
 * Os 8 atalhos da tela inicial. Cada um tenta achar sozinho o app certo:
 * 1) o app que o usuário escolheu (toque longo), 2) pacotes conhecidos,
 * 3) apps da central cujo nome contém uma palavra-chave (rádio, câmera...),
 * 4) uma intent genérica do Android.
 */
final class Slots {

    static final class Slot {
        final String key, title;
        final int glyph;
        final String[] packages;
        final String[] keywords;
        final Intent fallback;

        Slot(String key, String title, int glyph, String[] packages, String[] keywords, Intent fallback) {
            this.key = key; this.title = title; this.glyph = glyph;
            this.packages = packages; this.keywords = keywords; this.fallback = fallback;
        }
    }

    /** O que um atalho vai abrir de fato. */
    static final class Target {
        final Intent intent;
        final ComponentName component; // null quando é uma intent genérica
        final CharSequence label;
        final android.graphics.drawable.Drawable icon;
        /** true quando é o app que o usuário escolheu com o toque longo. */
        final boolean chosen;

        Target(Intent intent, ComponentName component, CharSequence label, android.graphics.drawable.Drawable icon) {
            this(intent, component, label, icon, false);
        }

        Target(Intent intent, ComponentName component, CharSequence label, android.graphics.drawable.Drawable icon,
               boolean chosen) {
            this.intent = intent; this.component = component; this.label = label; this.icon = icon;
            this.chosen = chosen;
        }
    }

    static final Slot[] ALL = {
            new Slot("nav", "Navegação", Glyph.NAV,
                    new String[]{"com.google.android.apps.maps", "com.sygic.aura", "com.here.app.maps", "net.osmand"},
                    new String[]{"maps", "mapa", "navega", "gps"},
                    Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_MAPS)),
            new Slot("waze", "Waze", Glyph.WAZE,
                    new String[]{"com.waze"},
                    new String[]{"waze"}, null),
            new Slot("music", "Música", Glyph.MUSIC,
                    new String[]{"com.spotify.music", "com.google.android.apps.youtube.music", "deezer.android.app",
                            "com.amazon.mp3", "com.android.music"},
                    new String[]{"spotify", "musica", "music", "player", "audio"},
                    Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_MUSIC)),
            new Slot("radio", "Rádio", Glyph.RADIO,
                    new String[]{"com.android.fmradio", "com.syu.radio", "com.ts.radio", "com.microntek.radio",
                            "com.fyt.radio", "com.ex.dabplayer.pad"},
                    new String[]{"radio", "fm"}, null),
            new Slot("phone", "Telefone", Glyph.PHONE,
                    new String[]{"com.syu.bt", "com.microntek.bluetooth", "com.ts.bt", "com.fyt.bt"},
                    new String[]{"bluetooth", "telefone", "phone", "bt"},
                    new Intent(Intent.ACTION_DIAL)),
            new Slot("video", "YouTube", Glyph.VIDEO,
                    new String[]{"com.google.android.youtube", "com.google.android.youtube.tv", "com.netflix.mediaclient"},
                    new String[]{"youtube", "video"}, null),
            new Slot("camera", "Câmera de ré", Glyph.CAMERA,
                    new String[]{"com.syu.camera", "com.ts.camera", "com.microntek.avin", "com.fyt.camera"},
                    new String[]{"camera de re", "re", "reverse", "avin", "avm", "360", "camera"}, null),
            new Slot("settings", "Ajustes", Glyph.SETTINGS,
                    new String[]{"com.android.settings"},
                    new String[]{"ajustes", "configura", "settings"},
                    new Intent(Settings.ACTION_SETTINGS)),
    };

    static Slot byKey(String key) {
        for (Slot s : ALL) if (s.key.equals(key)) return s;
        return null;
    }

    static String norm(CharSequence s) {
        String n = Normalizer.normalize(s.toString(), Normalizer.Form.NFD).replaceAll("\\p{M}", "");
        return n.toLowerCase(Locale.ROOT).trim();
    }

    static Intent launchIntent(ComponentName cn) {
        Intent i = new Intent(Intent.ACTION_MAIN);
        i.addCategory(Intent.CATEGORY_LAUNCHER);
        i.setComponent(cn);
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
        return i;
    }

    static List<ResolveInfo> launchables(PackageManager pm) {
        Intent main = new Intent(Intent.ACTION_MAIN);
        main.addCategory(Intent.CATEGORY_LAUNCHER);
        return pm.queryIntentActivities(main, 0);
    }

    private static Target fromResolve(PackageManager pm, ResolveInfo ri) {
        return fromResolve(pm, ri, false);
    }

    private static Target fromResolve(PackageManager pm, ResolveInfo ri, boolean chosen) {
        ComponentName cn = new ComponentName(ri.activityInfo.packageName, ri.activityInfo.name);
        return new Target(launchIntent(cn), cn, ri.loadLabel(pm), ri.loadIcon(pm), chosen);
    }

    /** Nomes normalizados (sem acento, minúsculos) na mesma ordem de {@code apps}. */
    static String[] labels(PackageManager pm, List<ResolveInfo> apps) {
        String[] out = new String[apps.size()];
        for (int i = 0; i < out.length; i++) out[i] = norm(apps.get(i).loadLabel(pm));
        return out;
    }

    /** Descobre o que o atalho deve abrir; null = nada encontrado. */
    static Target resolve(Context c, Slot slot, Prefs prefs, List<ResolveInfo> apps, String[] labels) {
        PackageManager pm = c.getPackageManager();
        String own = c.getPackageName();

        ComponentName chosen = prefs.slot(slot.key);
        if (chosen != null) {
            for (ResolveInfo ri : apps) {
                if (ri.activityInfo.packageName.equals(chosen.getPackageName())
                        && ri.activityInfo.name.equals(chosen.getClassName())) {
                    return fromResolve(pm, ri, true);
                }
            }
            // App escolhido foi desinstalado: cai para a busca automática.
        }

        // Câmera de ré: abre a tela de manobra do próprio launcher (lá tem um botão para o
        // app da central). Quem escolheu outro app com o toque longo continua com ele.
        if ("camera".equals(slot.key) && Edition.MANOBRA) {
            Intent m = new Intent(c, ManobraActivity.class);
            return new Target(m, null, "Manobra & câmera", null);
        }
        return auto(c, slot, apps, labels);
    }

    /** App da central para o atalho (pacotes conhecidos, nome, intent genérica). */
    static Target central(Context c, Slot slot) {
        List<ResolveInfo> apps = launchables(c.getPackageManager());
        return auto(c, slot, apps, labels(c.getPackageManager(), apps));
    }

    private static Target auto(Context c, Slot slot, List<ResolveInfo> apps, String[] labels) {
        PackageManager pm = c.getPackageManager();
        String own = c.getPackageName();
        for (String pkg : slot.packages) {
            for (ResolveInfo ri : apps) {
                if (ri.activityInfo.packageName.equals(pkg)) return fromResolve(pm, ri);
            }
        }

        // Palavra-chave: prioridade para quem casa com a primeira palavra da lista.
        for (String kw : slot.keywords) {
            for (int i = 0; i < apps.size(); i++) {
                ResolveInfo ri = apps.get(i);
                if (ri.activityInfo.packageName.equals(own)) continue;
                if (matchesWord(labels[i], kw)) return fromResolve(pm, ri);
            }
        }

        if (slot.fallback != null) {
            Intent f = new Intent(slot.fallback);
            f.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            ResolveInfo ri = pm.resolveActivity(f, 0);
            if (ri != null && ri.activityInfo != null) {
                boolean isChooser = "android".equals(ri.activityInfo.packageName);
                CharSequence label = isChooser ? slot.title : ri.loadLabel(pm);
                return new Target(f, null, label, isChooser ? null : ri.loadIcon(pm));
            }
        }
        return null;
    }

    /** Palavras curtas (fm, bt, re, 360) só valem como palavra inteira. */
    private static boolean matchesWord(String label, String kw) {
        if (kw.length() > 3) return label.contains(kw);
        for (String w : label.split("[^a-z0-9]+")) if (w.equals(kw)) return true;
        return false;
    }
}
