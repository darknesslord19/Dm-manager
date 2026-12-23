package com.darkneslord.dmmanager;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

/**
 * Tünelsiz bulut bağlantısı: uygulama relay adresine DIŞARI bağlanır, relay'e gelen
 * MCP isteklerini çeker, yerelde McpServer ile işler ve yanıtı relay'e geri yollar.
 *
 * Genel long-poll protokolü (relay örneği gelince uyarlanacak):
 *   GET  <relay>        -> 200 + istek gövdesi (JSON-RPC) | 204 bekleme sonu
 *   POST <relay>        -> yanıt gövdesi (JSON)
 * Her istek "Authorization: Bearer <token>" taşır.
 */
final class RelayClient {
    private static Thread thread;
    private static volatile boolean running;
    private static volatile String status = "Bağlı değil";
    /** Bağlı olduğumuz adres (gösterim için). */
    static volatile String url = "";
    /** UI yenileme geri çağrısı (ana iş parçacığında çalışır). */
    static Runnable onChange;

    static boolean running() { return running; }
    static String status() { return status; }

    static void connect(Context ctx, String relayUrl, String token) {
        if (running) return;
        running = true;
        url = relayUrl.trim();
        set("Bağlanıyor…");
        Context app = ctx.getApplicationContext();
        McpServer engine = new McpServer(app, token);
        thread = new Thread(() -> loop(engine, token), "relay");
        thread.setDaemon(true);
        thread.start();
    }

    static void disconnect() {
        running = false;
        Thread t = thread;
        if (t != null) t.interrupt();
        thread = null;
        set("Bağlı değil");
    }

    private static void set(String s) {
        status = s;
        Runnable r = onChange;
        if (r != null) new Handler(Looper.getMainLooper()).post(() -> { try { r.run(); } catch (Exception ignored) { } });
    }

    private static void loop(McpServer engine, String token) {
        int fails = 0;
        while (running) {
            try {
                HttpURLConnection c = open(token, "GET");
                c.setReadTimeout(65000);
                int code = c.getResponseCode();
                if (code == 200) {
                    String req = read(c.getInputStream());
                    c.disconnect();
                    if (req != null && !req.trim().isEmpty()) {
                        set("Bağlı · istek işleniyor");
                        String ans;
                        try { ans = engine.process(req); } catch (Exception e) { ans = null; }
                        reply(token, ans == null ? "" : ans);
                    }
                    set("Bağlı");
                    fails = 0;
                } else if (code == 204 || code == 408) {
                    c.disconnect();
                    set("Bağlı");
                    fails = 0;
                } else {
                    c.disconnect();
                    throw new IOException("HTTP " + code);
                }
            } catch (Exception e) {
                if (!running) break;
                fails++;
                set("Yeniden deneniyor (" + fails + ")");
                try { Thread.sleep(Math.min(15000L, 1000L * fails)); } catch (InterruptedException ie) { break; }
            }
        }
        running = false;
        set("Bağlı değil");
    }

    private static HttpURLConnection open(String token, String method) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(15000);
        c.setRequestMethod(method);
        c.setRequestProperty("Authorization", "Bearer " + token);
        c.setRequestProperty("Accept", "application/json");
        c.setRequestProperty("User-Agent", "DM-Manager-Relay");
        return c;
    }

    private static void reply(String token, String body) throws IOException {
        HttpURLConnection c = open(token, "POST");
        c.setReadTimeout(30000);
        c.setDoOutput(true);
        c.setRequestProperty("Content-Type", "application/json");
        byte[] b = body.getBytes(StandardCharsets.UTF_8);
        OutputStream o = c.getOutputStream();
        o.write(b);
        o.close();
        c.getResponseCode();
        c.disconnect();
    }

    private static String read(InputStream in) throws IOException {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        for (int n; (n = in.read(buf)) != -1; ) b.write(buf, 0, n);
        return b.toString("UTF-8");
    }
}
