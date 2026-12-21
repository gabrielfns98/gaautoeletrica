package br.com.gaautoeletrica.c4launcher;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/**
 * Central ligou (ou o launcher foi atualizado): começa a procurar o OBD2 na hora,
 * mesmo que outro app esteja na frente da tela inicial. Quando é a central ligando (e não
 * uma atualização do app), traz o launcher para a frente: algumas centrais abrem o menu
 * original delas nessa hora (veja AutoFront).
 */
public class BootReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context c, Intent i) {
        NightLight.apply(c); // central ligou de noite: já escurece
        Prefs prefs = new Prefs(c);
        if (prefs.autoConnect()) {
            if (Obd.running) {
                ObdService.kick();
            } else {
                ObdService.startFromBackground(c);
            }
        }
        if (Intent.ACTION_MY_PACKAGE_REPLACED.equals(i.getAction())) return;
        AutoFront.watchScreen(c);
        final PendingResult r = goAsync();
        AutoFront.poweredOn(c, new Runnable() {
            @Override
            public void run() {
                if (r != null) r.finish();
            }
        });
    }
}
