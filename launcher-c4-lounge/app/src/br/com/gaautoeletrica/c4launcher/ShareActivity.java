package br.com.gaautoeletrica.c4launcher;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.widget.Toast;

/**
 * "Compartilhar → C4 Lounge" no Google Maps ou no Waze (e endereços "geo:" de outros apps):
 * leva o lugar para o mapa do visual Painel. Serve para o que o OpenStreetMap não tem.
 * Não mostra tela: guarda o texto e abre a tela inicial.
 */
public class ShareActivity extends Activity {
    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        Intent i = getIntent();
        String text = null;
        if (i != null && Intent.ACTION_SEND.equals(i.getAction())) {
            CharSequence t = i.getCharSequenceExtra(Intent.EXTRA_TEXT);
            text = t == null ? null : t.toString();
            String subject = i.getStringExtra(Intent.EXTRA_SUBJECT);
            if (text != null && subject != null && !subject.trim().isEmpty() && !text.contains(subject.trim())
                    && Links.parse(text) != null && Links.parse(text).name == null) {
                text = subject.trim() + "\n" + text;
            }
        } else if (i != null && i.getData() != null) {
            text = i.getData().toString();
        }
        if (text != null && !text.trim().isEmpty()) {
            NavState.sharedText = text.trim();
            startActivity(new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } else {
            Toast.makeText(this, "Nada para abrir no mapa", Toast.LENGTH_SHORT).show();
        }
        finish();
    }
}
