package br.com.gaautoeletrica.c4launcher;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.media.MediaPlayer;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.SystemClock;
import android.provider.Settings;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.VideoView;

/**
 * Abertura com a animação da Citroën, tocada pelo launcher logo depois que a
 * central termina de ligar. Não substitui a animação do sistema ("Powered by
 * Android"): aparece em seguida, antes da tela inicial. Toque para pular.
 */
public class SplashActivity extends Activity {

    /** Só conta como "acabou de ligar" se o Android ligou há menos que isso. */
    private static final long BOOT_WINDOW_MS = 3 * 60 * 1000;
    /** Garante que a abertura nunca prende a tela inicial. */
    private static final long MAX_MS = 9000;

    private static boolean shownThisProcess;

    private final Handler handler = new Handler();
    private boolean done;

    /**
     * Chamado pela tela inicial ao abrir. Toca a abertura uma vez por
     * inicialização da central, se estiver ligada nos ajustes.
     */
    static void maybeShowAfterBoot(Activity from, Prefs prefs) {
        if (!Edition.C4 || shownThisProcess || !prefs.bootSplash()) return;
        shownThisProcess = true;
        if (SystemClock.elapsedRealtime() > BOOT_WINDOW_MS) return;
        int boot = bootCount(from);
        if (boot >= 0) {
            if (boot == prefs.lastSplashBoot()) return;
            prefs.setLastSplashBoot(boot);
        }
        show(from);
    }

    static void show(Context c) {
        Intent i = new Intent(c, SplashActivity.class);
        i.addFlags(Intent.FLAG_ACTIVITY_NO_ANIMATION);
        if (!(c instanceof Activity)) i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        c.startActivity(i);
    }

    /** Contador de inicializações do Android (7.0+); -1 quando não existe. */
    private static int bootCount(Context c) {
        if (Build.VERSION.SDK_INT < 24) return -1;
        try {
            return Settings.Global.getInt(c.getContentResolver(), "boot_count");
        } catch (Settings.SettingNotFoundException e) {
            return -1;
        }
    }

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        requestWindowFeature(Window.FEATURE_NO_TITLE);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN
                | WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);

        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(0xFF000000);
        final VideoView video = new VideoView(this);
        root.addView(video, new FrameLayout.LayoutParams(-1, -1, Gravity.CENTER));
        setContentView(root);

        root.setOnTouchListener(new View.OnTouchListener() {
            @Override public boolean onTouch(View v, MotionEvent e) {
                if (e.getAction() == MotionEvent.ACTION_UP) finishSplash();
                return true;
            }
        });

        video.setOnPreparedListener(new MediaPlayer.OnPreparedListener() {
            @Override public void onPrepared(MediaPlayer mp) {
                mp.setVolume(0f, 0f);
                mp.setLooping(false);
            }
        });
        video.setOnCompletionListener(new MediaPlayer.OnCompletionListener() {
            @Override public void onCompletion(MediaPlayer mp) {
                // Segura o último quadro um instante antes de sumir.
                handler.postDelayed(new Runnable() {
                    @Override public void run() { finishSplash(); }
                }, 400);
            }
        });
        video.setOnErrorListener(new MediaPlayer.OnErrorListener() {
            @Override public boolean onError(MediaPlayer mp, int what, int extra) {
                finishSplash();
                return true;
            }
        });
        video.setVideoURI(Uri.parse("android.resource://" + getPackageName() + "/" + R.raw.boot_citroen));
        video.start();

        handler.postDelayed(new Runnable() {
            @Override public void run() { finishSplash(); }
        }, MAX_MS);
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus && Build.VERSION.SDK_INT >= 19) {
            getWindow().getDecorView().setSystemUiVisibility(
                    View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                            | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                            | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                            | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                            | View.SYSTEM_UI_FLAG_FULLSCREEN
                            | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
        }
    }

    @Override
    public void onBackPressed() { finishSplash(); }

    @Override
    protected void onPause() {
        super.onPause();
        // Saiu por outro caminho (botão Home, câmera de ré...): não volta mais.
        if (!done) { done = true; handler.removeCallbacksAndMessages(null); finish(); }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        handler.removeCallbacksAndMessages(null);
    }

    private void finishSplash() {
        if (done) return;
        done = true;
        handler.removeCallbacksAndMessages(null);
        finish();
        overridePendingTransition(0, android.R.anim.fade_out);
    }
}
