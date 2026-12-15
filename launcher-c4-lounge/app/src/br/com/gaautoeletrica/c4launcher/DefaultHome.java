package br.com.gaautoeletrica.c4launcher;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.os.Build;
import android.provider.Settings;

import java.lang.reflect.Method;

/**
 * Tornar o app a tela inicial padrão. No Android 10 pede pelo RoleManager (a janela do sistema
 * "Definir como app de início padrão?"); sem ele, abre a tela de ajustes de app de início.
 * O RoleManager é chamado por reflexão porque o app compila com a API 23.
 */
final class DefaultHome {
    private static final String ROLE_HOME = "android.app.role.HOME";

    private DefaultHome() {}

    static boolean isDefault(Context c) {
        if (Build.VERSION.SDK_INT >= 29) {
            try {
                Object rm = c.getSystemService("role");
                Method held = rm.getClass().getMethod("isRoleHeld", String.class);
                return (Boolean) held.invoke(rm, ROLE_HOME);
            } catch (Exception ignored) { /* cai na conferência antiga */ }
        }
        Intent home = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME);
        ResolveInfo r = c.getPackageManager().resolveActivity(home, PackageManager.MATCH_DEFAULT_ONLY);
        return r != null && r.activityInfo != null && c.getPackageName().equals(r.activityInfo.packageName);
    }

    /** Abre a janela do sistema. Devolve true se abriu a janela com resposta (onActivityResult). */
    static boolean ask(Activity a, int req) {
        if (Build.VERSION.SDK_INT >= 29) {
            try {
                Object rm = a.getSystemService("role");
                Method avail = rm.getClass().getMethod("isRoleAvailable", String.class);
                if ((Boolean) avail.invoke(rm, ROLE_HOME)) {
                    Method create = rm.getClass().getMethod("createRequestRoleIntent", String.class);
                    a.startActivityForResult((Intent) create.invoke(rm, ROLE_HOME), req);
                    return true;
                }
            } catch (Exception ignored) { /* tenta os ajustes */ }
        }
        openSettings(a);
        return false;
    }

    /** Ajustes > Apps padrão > App de início. Sem essa tela, mostra a escolha do botão Home. */
    static void openSettings(Activity a) {
        try {
            a.startActivity(new Intent(Settings.ACTION_HOME_SETTINGS));
            return;
        } catch (Exception ignored) { /* algumas centrais não têm essa tela */ }
        try {
            a.startActivity(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
                    .setFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (Exception ignored) { }
    }
}
