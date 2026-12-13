package br.com.gaautoeletrica.c4launcher;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/**
 * Central ligou (ou o launcher foi atualizado): começa a procurar o OBD2 na hora,
 * mesmo que outro app esteja na frente da tela inicial.
 */
public class BootReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context c, Intent i) {
        NightLight.apply(c); // central ligou de noite: já escurece
        Prefs prefs = new Prefs(c);
        if (!prefs.autoConnect()) return;
        if (Obd.running) {
            ObdService.kick();
        } else {
            ObdService.startFromBackground(c);
        }
    }
}
