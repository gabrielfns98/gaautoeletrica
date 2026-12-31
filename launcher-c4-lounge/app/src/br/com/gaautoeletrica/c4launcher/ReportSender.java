package br.com.gaautoeletrica.c4launcher;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONObject;

import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.SecureRandom;

/**
 * Manda o relatório do teste da porta com um toque (botão ENVIAR), para não precisar tirar foto da
 * tela. Só manda o texto que a pessoa está vendo, e só quando ela toca. Vai junto um código curto
 * para achar o relatório do outro lado.
 */
final class ReportSender {
    private ReportSender() {}

    static final String URL = "https://launcher-relatorios.vercel.app/api/relatorio";
    private static final String CODE_CHARS = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"; // sem 0/O e 1/I
    private static final SecureRandom RANDOM = new SecureRandom();

    interface Done {
        /** No thread principal. {@code error} é null quando chegou. */
        void done(String code, String error);
    }

    static String newCode() {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < 6; i++) b.append(CODE_CHARS.charAt(RANDOM.nextInt(CODE_CHARS.length())));
        return b.toString();
    }

    static void send(final Context ctx, final String text, final String version, final Done done) {
        final String code = newCode();
        final String pkg = ctx.getPackageName();
        final Handler main = new Handler(Looper.getMainLooper());
        new Thread(new Runnable() {
            @Override public void run() {
                String error = null;
                HttpURLConnection c = null;
                try {
                    JSONObject o = new JSONObject();
                    o.put("id", code);
                    o.put("v", version);
                    o.put("app", pkg);
                    o.put("texto", text);
                    byte[] body = o.toString().getBytes("UTF-8");
                    c = (HttpURLConnection) new URL(URL).openConnection();
                    c.setConnectTimeout(15_000);
                    c.setReadTimeout(20_000);
                    c.setRequestMethod("POST");
                    c.setDoOutput(true);
                    c.setRequestProperty("Content-Type", "application/json; charset=utf-8");
                    c.setFixedLengthStreamingMode(body.length);
                    OutputStream os = c.getOutputStream();
                    os.write(body);
                    os.close();
                    int status = c.getResponseCode();
                    if (status != 200) error = "resposta " + status;
                } catch (Exception e) {
                    error = e.getClass().getSimpleName();
                } finally {
                    if (c != null) c.disconnect();
                }
                final String err = error;
                main.post(new Runnable() {
                    @Override public void run() { done.done(code, err); }
                });
            }
        }, "envia-relatorio").start();
    }
}
