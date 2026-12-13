package br.com.gaautoeletrica.c4launcher;

import android.content.Context;
import android.media.AudioManager;
import android.os.Handler;
import android.os.Looper;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;

/**
 * Avisos falados com a voz do Android (português do Brasil). Abaixa a música enquanto fala.
 * Se a central não tiver voz em português, fica indisponível e o resto segue normal.
 */
final class Voice extends UtteranceProgressListener implements TextToSpeech.OnInitListener {
    static final int STARTING = 0, READY = 1, UNAVAILABLE = -1;

    private static Voice instance;
    private final Context app;
    private final AudioManager audio;
    private TextToSpeech tts;
    volatile int state = STARTING;
    private final List<String> pending = new ArrayList<>();
    private int speaking, seq;

    static synchronized Voice get(Context c) {
        if (instance == null) instance = new Voice(c.getApplicationContext());
        return instance;
    }

    private Voice(Context c) {
        app = c;
        audio = (AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
        new Handler(Looper.getMainLooper()).post(new Runnable() {
            @Override public void run() {
                try {
                    tts = new TextToSpeech(app, Voice.this);
                } catch (RuntimeException e) {
                    state = UNAVAILABLE;
                }
            }
        });
    }

    /** Fala o texto da tela (já convertido para frase falada) se os avisos falados estiverem ligados. */
    static void say(Context c, String screenText) {
        if (!new Prefs(c).voice() || screenText == null) return;
        get(c).speak(Speech.normalize(screenText));
    }

    synchronized void speak(String text) {
        if (text.isEmpty()) return;
        if (state == READY) speakNow(text);
        else if (state == STARTING && pending.size() < 5) pending.add(text);
    }

    @Override
    public synchronized void onInit(int status) {
        if (status != TextToSpeech.SUCCESS || tts == null) {
            state = UNAVAILABLE;
            pending.clear();
            return;
        }
        int r = tts.setLanguage(new Locale("pt", "BR"));
        if (r < 0) r = tts.setLanguage(new Locale("pt"));
        if (r < 0) {
            state = UNAVAILABLE;
            pending.clear();
            return;
        }
        tts.setOnUtteranceProgressListener(this);
        state = READY;
        for (String p : pending) speakNow(p);
        pending.clear();
    }

    @SuppressWarnings("deprecation")
    private void speakNow(String text) {
        try {
            if (speaking++ == 0) {
                audio.requestAudioFocus(null, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK);
            }
            HashMap<String, String> p = new HashMap<>();
            p.put(TextToSpeech.Engine.KEY_PARAM_STREAM, String.valueOf(AudioManager.STREAM_MUSIC));
            p.put(TextToSpeech.Engine.KEY_PARAM_UTTERANCE_ID, "c4-" + (++seq));
            if (tts.speak(text, TextToSpeech.QUEUE_ADD, p) != TextToSpeech.SUCCESS) finished();
        } catch (RuntimeException e) {
            finished();
        }
    }

    private synchronized void finished() {
        if (speaking > 0 && --speaking == 0) {
            try { audio.abandonAudioFocus(null); } catch (RuntimeException ignored) {}
        }
    }

    @Override public void onStart(String id) {}

    @Override public void onDone(String id) { finished(); }

    @Override public void onError(String id) { finished(); }

    /** Para os ajustes. */
    String statusText() {
        return state == READY ? "" : state == STARTING ? " (preparando a voz…)"
                : " (a central não tem voz em português: instale em Ajustes > Idioma > Saída de texto para voz)";
    }
}
