package com.darkneslord.dmmanager;

import android.app.Activity;
import android.app.AlertDialog;
import android.widget.TextView;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

/**
 * Geçici bağlantı: dosyayı aynı ağdaki cihazların tarayıcıdan indirebileceği, rastgele adresli,
 * süresi dolan (15 dk) küçük bir HTTP bağlantısıyla paylaşır. Pencere kapatılınca ya da süre dolunca kapanır.
 */
final class TempLink {
    private TempLink() { }

    private static ServerSocket server;

    static void start(Activity a, File file) {
        stop();
        String token = Long.toHexString(new java.security.SecureRandom().nextLong()).replace("-", "");
        String name;
        try { name = URLEncoder.encode(file.getName(), "UTF-8").replace("+", "%20"); } catch (Exception e) { name = "dosya"; }
        try {
            server = new ServerSocket(0);
        } catch (IOException e) { Ui.message(a, "Geçici bağlantı", Ui.error(e)); return; }
        ServerSocket s = server;
        long until = System.currentTimeMillis() + 15 * 60_000L;
        String path = "/" + token + "/" + name;
        Thread t = new Thread(() -> {
            try {
                s.setSoTimeout(1000);
                while (!s.isClosed() && System.currentTimeMillis() < until) {
                    Socket c;
                    try { c = s.accept(); } catch (SocketTimeoutException x) { continue; }
                    new Thread(() -> serve(c, path, file)).start();
                }
            } catch (IOException ignored) { }
            try { s.close(); } catch (IOException ignored) { }
        }, "gecici-baglanti");
        t.setDaemon(true);
        t.start();
        List<String> urls = new ArrayList<>();
        for (String ip : addresses()) urls.add("http://" + ip + ":" + s.getLocalPort() + path);
        if (urls.isEmpty()) { stop(); Ui.message(a, "Geçici bağlantı", "Ağ bağlantısı yok. Wi-Fi'ye ya da erişim noktasına bağlan."); return; }
        TextView text = Ui.text(a, "", 14, Ui.tx(a));
        text.setTextIsSelectable(true);
        text.setText(file.getName() + " (" + Ui.mt(file.length()) + ")\n\nAynı ağdaki bir cihazın tarayıcısında aç:\n\n" + String.join("\n\n", urls)
                + "\n\nBağlantı 15 dakika geçerli; bu pencereyi kapatınca hemen sona erer.");
        Ui.pad(text, 24, 12, 24, 0);
        AlertDialog d = new AlertDialog.Builder(a).setTitle("Geçici bağlantı").setView(text)
                .setNeutralButton("Kopyala", null)
                .setPositiveButton("Kapat", (x, w) -> stop())
                .setOnCancelListener(x -> stop()).create();
        // Kopyala pencereyi kapatmasın (bağlantı açık kalır)
        d.setOnShowListener(x -> d.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v -> Dialogs.copy(a, "Bağlantı", urls.get(0))));
        d.show();
    }

    static void stop() {
        if (server != null) try { server.close(); } catch (IOException ignored) { }
        server = null;
    }

    private static void serve(Socket c, String path, File file) {
        try (Socket sock = c; BufferedReader in = new BufferedReader(new InputStreamReader(sock.getInputStream(), StandardCharsets.ISO_8859_1));
             OutputStream out = new BufferedOutputStream(sock.getOutputStream())) {
            sock.setSoTimeout(15000);
            String first = in.readLine();
            if (first == null) return;
            for (String l; (l = in.readLine()) != null && !l.isEmpty(); ) { }
            String[] parts = first.split(" ");
            if (parts.length < 2 || !parts[1].equals(path)) {
                out.write("HTTP/1.1 404 Not Found\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".getBytes(StandardCharsets.ISO_8859_1));
                return;
            }
            String head = "HTTP/1.1 200 OK\r\nContent-Type: application/octet-stream\r\nContent-Length: " + file.length()
                    + "\r\nContent-Disposition: attachment; filename*=UTF-8''" + path.substring(path.lastIndexOf('/') + 1) + "\r\nConnection: close\r\n\r\n";
            out.write(head.getBytes(StandardCharsets.ISO_8859_1));
            if (parts[0].equals("HEAD")) return;
            try (InputStream f = new FileInputStream(file)) {
                byte[] b = new byte[64 * 1024];
                for (int n; (n = f.read(b)) > 0; ) out.write(b, 0, n);
            }
        } catch (IOException ignored) { }
    }

    private static List<String> addresses() {
        List<String> r = new ArrayList<>();
        try {
            for (NetworkInterface n : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                if (!n.isUp() || n.isLoopback()) continue;
                for (InetAddress a : Collections.list(n.getInetAddresses()))
                    if (a instanceof Inet4Address && a.isSiteLocalAddress()) r.add(a.getHostAddress());
            }
        } catch (Exception ignored) { }
        return r;
    }
}
