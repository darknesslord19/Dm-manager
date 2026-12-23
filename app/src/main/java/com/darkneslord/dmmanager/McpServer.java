package com.darkneslord.dmmanager;

import android.content.Context;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.StatFs;
import android.util.Base64;
import org.json.*;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.*;

/**
 * Model Context Protocol sunucusu (Streamable HTTP, yanıtlar düz JSON).
 * Her istek gizli anahtar ister: "Authorization: Bearer X" ya da adres sonunda /mcp/X.
 */
final class McpServer {
    private static final int LIMIT = 32 * 1024 * 1024;
    private final Context context;
    private final String token;
    private ServerSocket socket;
    private final ExecutorService pool = Executors.newFixedThreadPool(4);
    /** Dosya yazan işler üst üste binmesin. */
    private final Object work = new Object();
    /** Konsol metrikleri (HTTP + relay ortak). */
    static volatile int requests;
    static volatile long started;

    static int toolCount() { return TOOLS.length; }

    /** Tek ya da toplu JSON gövdesini işler; anahtar doğrulaması çağırana aittir (relay için). */
    String process(String text) throws JSONException {
        text = text.trim();
        requests++;
        if (text.startsWith("[")) {
            JSONArray calls = new JSONArray(text), answers = new JSONArray();
            for (int i = 0; i < calls.length(); i++) {
                JSONObject a = handle(calls.getJSONObject(i));
                if (a != null) answers.put(a);
            }
            return answers.length() == 0 ? null : answers.toString();
        }
        JSONObject a = handle(new JSONObject(text));
        return a == null ? null : a.toString();
    }

    McpServer(Context c, String token) {
        context = c.getApplicationContext();
        this.token = token;
    }

    void start(int port) throws IOException {
        socket = new ServerSocket();
        socket.setReuseAddress(true);
        socket.bind(new InetSocketAddress(port));
        requests = 0;
        started = System.currentTimeMillis();
        new Thread(() -> {
            while (!socket.isClosed()) {
                try {
                    Socket s = socket.accept();
                    pool.execute(() -> serve(s));
                } catch (IOException | RejectedExecutionException e) {
                    return;
                }
            }
        }, "mcp").start();
    }

    void stop() {
        try { socket.close(); } catch (Exception ignored) { }
        pool.shutdownNow();
    }

    // ---- HTTP ----

    private static String line(InputStream in) throws IOException {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        for (int c; (c = in.read()) != -1 && c != '\n'; ) {
            if (c != '\r') b.write(c);
            if (b.size() > 16384) throw new IOException("Satır çok uzun");
        }
        return b.toString("UTF-8");
    }

    private static void exact(InputStream in, ByteArrayOutputStream out, long n) throws IOException {
        if (n < 0 || out.size() + n > LIMIT) throw new IOException("İstek çok büyük");
        byte[] b = new byte[65536];
        while (n > 0) {
            int r = in.read(b, 0, (int) Math.min(b.length, n));
            if (r < 0) throw new EOFException();
            out.write(b, 0, r);
            n -= r;
        }
    }

    private boolean secret(String given) {
        return java.security.MessageDigest.isEqual(token.getBytes(StandardCharsets.UTF_8), given.getBytes(StandardCharsets.UTF_8));
    }

    private void serve(Socket s) {
        try (Socket client = s) {
            client.setSoTimeout(30000);
            InputStream in = new BufferedInputStream(client.getInputStream());
            String[] first = line(in).split(" ");
            if (first.length < 2) return;
            Map<String, String> headers = new HashMap<>();
            for (String h; !(h = line(in)).isEmpty() && headers.size() < 100; ) {
                int colon = h.indexOf(':');
                if (colon > 0) headers.put(h.substring(0, colon).trim().toLowerCase(Locale.ROOT), h.substring(colon + 1).trim());
            }
            String path = first[1].split("\\?")[0];
            String auth = headers.getOrDefault("authorization", "");
            boolean ok = path.startsWith("/mcp/") ? secret(path.substring(5).replaceAll("/+$", ""))
                    : path.startsWith("/mcp") && auth.startsWith("Bearer ") && secret(auth.substring(7).trim());
            OutputStream out = client.getOutputStream();
            if (!ok) { respond(out, "401 Unauthorized", ""); return; }
            if (!first[0].equals("POST")) { respond(out, "405 Method Not Allowed", ""); return; }
            ByteArrayOutputStream body = new ByteArrayOutputStream();
            if (headers.getOrDefault("transfer-encoding", "").toLowerCase(Locale.ROOT).contains("chunked")) {
                for (long n; (n = Long.parseLong(line(in).split(";")[0].trim(), 16)) > 0; line(in)) exact(in, body, n);
            } else exact(in, body, Long.parseLong(headers.getOrDefault("content-length", "0")));
            String text = body.toString("UTF-8").trim();
            String answer = process(text);
            respond(out, answer == null ? "202 Accepted" : "200 OK", answer == null ? "" : answer);
        } catch (Exception ignored) {
            // Bozuk istek: bağlantı kapatılır.
        }
    }

    private static void respond(OutputStream out, String status, String body) throws IOException {
        byte[] b = body.getBytes(StandardCharsets.UTF_8);
        out.write(("HTTP/1.1 " + status + "\r\nContent-Type: application/json\r\nContent-Length: " + b.length
                + "\r\nConnection: close\r\n\r\n").getBytes(StandardCharsets.US_ASCII));
        out.write(b);
        out.flush();
    }

    // ---- JSON-RPC ----

    private JSONObject handle(JSONObject request) throws JSONException {
        if (!request.has("id") || !request.has("method")) return null; // bildirim
        JSONObject answer = new JSONObject().put("jsonrpc", "2.0").put("id", request.get("id"));
        String method = request.getString("method");
        JSONObject params = request.optJSONObject("params");
        if (params == null) params = new JSONObject();
        switch (method) {
            case "initialize":
                return answer.put("result", new JSONObject()
                        .put("protocolVersion", params.optString("protocolVersion", "2025-06-18"))
                        .put("capabilities", new JSONObject().put("tools", new JSONObject()))
                        .put("serverInfo", new JSONObject().put("name", "DM Manager").put("version", "4.8"))
                        .put("instructions", "Android telefondaki DM Manager. Depolama kökü /storage/emulated/0. "
                                + "delete varsayılan olarak geri dönüşüm kutusuna taşır. APK değişiklikleri yeni dosyaya yazılır, kurmak için apk_sign gerekir."));
            case "ping":
                return answer.put("result", new JSONObject());
            case "tools/list":
                return answer.put("result", new JSONObject().put("tools", tools()));
            case "tools/call": {
                String text;
                boolean failed = false;
                try {
                    JSONObject args = params.optJSONObject("arguments");
                    synchronized (work) { text = call(params.getString("name"), args == null ? new JSONObject() : args); }
                } catch (Throwable e) {
                    text = "Hata: " + Ui.error(e);
                    failed = true;
                }
                return answer.put("result", new JSONObject().put("isError", failed)
                        .put("content", new JSONArray().put(new JSONObject().put("type", "text").put("text", text))));
            }
            default:
                return answer.put("error", new JSONObject().put("code", -32601).put("message", "Method not found: " + method));
        }
    }

    /** "ad:tür" biçiminde; sonunda ? olan isteğe bağlı. Türler: s metin, i sayı, b evet/hayır, a metin listesi, o nesne. */
    private static final String[][] TOOLS = {
            {"device_info", "Cihaz, Android sürümü ve depolama durumu"},
            {"list_dir", "Klasör ya da zip/apk içeriği", "path:s"},
            {"file_info", "Boyut, tarih ve SHA-256", "path:s"},
            {"read_file", "Dosya oku (arşiv içindekiler dahil). En çok 256 KB döner; offset ile devam et", "path:s", "offset:i?", "length:i?", "base64:b?"},
            {"write_file", "Dosya yaz", "path:s", "content:s", "base64:b?", "append:b?"},
            {"make_dir", "Klasör oluştur (ara klasörlerle)", "path:s"},
            {"delete", "Sil. permanent=true değilse geri dönüşüm kutusuna taşır", "path:s", "permanent:b?"},
            {"move", "Taşı ya da adlandır (hedef tam yol, var olmamalı)", "from:s", "to:s"},
            {"copy", "Kopyala (hedef tam yol, var olmamalı)", "from:s", "to:s"},
            {"search", "Ada ya da içeriğe göre ara", "dir:s", "query:s", "content:b?"},
            {"zip", "Dosyaları sıkıştır", "paths:a", "output:s"},
            {"unzip", "Arşivi klasöre çıkar", "archive:s", "dir:s"},
            {"run_shell", "Uygulama kullanıcısıyla sh komutu (root değil, 15 sn sınırı)", "command:s", "cwd:s?"},
            {"list_apps", "Yüklü uygulamalar", "system:b?"},
            {"extract_app", "Yüklü uygulamanın APK'sını klasöre çıkar", "package:s", "dir:s"},
            {"apk_info", "APK paket adı, sürüm, SDK, imza, koruma", "path:s"},
            {"apk_signature", "İmzayı doğrula", "path:s"},
            {"apk_manifest_read", "AndroidManifest.xml metni", "path:s"},
            {"apk_manifest_write", "Manifesti değiştirip yeni APK yaz", "path:s", "xml:s", "output:s"},
            {"apk_xml_read", "APK içindeki ikili XML", "path:s", "entry:s"},
            {"apk_strings_read", "resources.arsc metinleri", "path:s", "filter:s?"},
            {"apk_strings_write", "Metinleri (ad: değer) değiştirip yeni APK yaz", "path:s", "values:o", "output:s"},
            {"apk_edit", "Uygulama adı, paket (klon), sürüm ve SDK değiştir", "path:s", "output:s", "label:s?", "package:s?", "versionName:s?", "versionCode:i?", "minSdk:i?", "targetSdk:i?"},
            {"apk_sign", "APK'yı cihazdaki deneme anahtarıyla imzala", "path:s", "output:s"},
            {"dex_classes", "APK/dex sınıf listesi; filter ad süzer, text kod içindeki metni arar", "path:s", "filter:s?", "text:s?"},
            {"dex_read", "Sınıfın smali kodu (Lpaket/Sinif; biçiminde)", "path:s", "class:s"},
            {"dex_write", "Sınıfın smali kodunu derleyip yeni dosya üret", "path:s", "class:s", "smali:s"}};

    private static JSONArray tools() throws JSONException {
        JSONArray r = new JSONArray();
        Map<String, String> types = new HashMap<>();
        types.put("s", "string");
        types.put("i", "integer");
        types.put("b", "boolean");
        types.put("a", "array");
        types.put("o", "object");
        for (String[] t : TOOLS) {
            JSONObject properties = new JSONObject();
            JSONArray required = new JSONArray();
            for (int i = 2; i < t.length; i++) {
                String[] p = t[i].split(":");
                JSONObject type = new JSONObject().put("type", types.get(p[1].substring(0, 1)));
                if (p[1].startsWith("a")) type.put("items", new JSONObject().put("type", "string"));
                properties.put(p[0], type);
                if (!p[1].endsWith("?")) required.put(p[0]);
            }
            r.put(new JSONObject().put("name", t[0]).put("description", t[1]).put("inputSchema",
                    new JSONObject().put("type", "object").put("properties", properties).put("required", required)));
        }
        return r;
    }

    private static File file(JSONObject a, String key) throws Exception {
        String p = a.getString(key);
        if (!p.startsWith("/")) throw new IOException("Tam yol gerekli: " + p);
        return new File(p);
    }

    private static File fresh(JSONObject a, String key) throws Exception {
        File f = file(a, key);
        if (f.exists()) throw new IOException("Hedef zaten var: " + f);
        File parent = f.getParentFile();
        if (parent == null || !(parent.isDirectory() || parent.mkdirs())) throw new IOException("Hedef klasör yok");
        return f;
    }

    private String call(String name, JSONObject a) throws Exception {
        switch (name) {
            case "device_info": {
                StatFs s = new StatFs("/storage/emulated/0");
                return Build.MANUFACTURER + " " + Build.MODEL + "\nAndroid " + Build.VERSION.RELEASE + " (API " + Build.VERSION.SDK_INT + ")\nBoş alan: "
                        + Ui.mt(s.getAvailableBytes()) + " / " + Ui.mt(s.getTotalBytes()) + "\nDepolama: /storage/emulated/0";
            }
            case "list_dir": {
                List<Engine.Item> l = Engine.list(context, file(a, "path").getPath());
                if (l == null) throw new IOException("Klasör bulunamadı");
                l.sort(Comparator.comparing((Engine.Item i) -> !i.dir).thenComparing(i -> i.name));
                StringBuilder r = new StringBuilder(l.size() + " öğe\n");
                for (Engine.Item i : l) {
                    r.append(i.dir ? "d " : "f ").append(i.size).append(' ').append(i.name).append('\n');
                    if (r.length() > 200000) { r.append("…kesildi"); break; }
                }
                return r.toString();
            }
            case "file_info": {
                File f = file(a, "path");
                if (!f.exists()) throw new FileNotFoundException(f.getPath());
                return (f.isDirectory() ? "klasör, " + Engine.size(f) : "dosya, " + f.length()) + " bayt\nDeğiştirilme: " + new Date(f.lastModified())
                        + (f.isFile() ? "\nSHA-256: " + Engine.hashes(f).get("SHA-256") : "");
            }
            case "read_file": {
                long offset = Math.max(0, a.optLong("offset", 0));
                int length = Math.min(262144, Math.max(1, a.optInt("length", 262144)));
                try (InputStream in = Engine.open(file(a, "path"))) {
                    long left = offset;
                    while (left > 0) {
                        long n = in.skip(left);
                        if (n <= 0) break;
                        left -= n;
                    }
                    byte[] d = left > 0 ? new byte[0] : Engine.readUpTo(in, length);
                    return a.optBoolean("base64") ? Base64.encodeToString(d, Base64.NO_WRAP) : new String(d, StandardCharsets.UTF_8);
                }
            }
            case "write_file": {
                File f = file(a, "path");
                byte[] d = a.optBoolean("base64") ? Base64.decode(a.getString("content"), Base64.DEFAULT) : a.getString("content").getBytes(StandardCharsets.UTF_8);
                try (OutputStream o = new FileOutputStream(f, a.optBoolean("append"))) { o.write(d); }
                return d.length + " bayt yazıldı";
            }
            case "make_dir": {
                File f = file(a, "path");
                if (!f.isDirectory() && !f.mkdirs()) throw new IOException("Oluşturulamadı");
                return "Tamam";
            }
            case "delete": {
                File f = file(a, "path").getCanonicalFile();
                if (!f.exists()) throw new FileNotFoundException(f.getPath());
                if (f.getPath().equals("/storage/emulated/0") || f.getPath().equals("/sdcard")) throw new IOException("Depolama kökü silinemez");
                if (a.optBoolean("permanent") || f.getPath().startsWith(MainActivity.TRASH)) { Engine.delete(f); return "Kalıcı silindi"; }
                File box = new File(MainActivity.TRASH, System.currentTimeMillis() + "_0"), data = new File(box, "data");
                if (!data.mkdirs()) throw new IOException("Geri dönüşüm kutusu oluşturulamadı");
                Engine.write(new File(box, "from.txt"), f.getParent(), false);
                Engine.transfer(f, data, true);
                return "Geri dönüşüm kutusuna taşındı";
            }
            case "move":
            case "copy": {
                File from = file(a, "from"), to = fresh(a, "to");
                if (!from.exists()) throw new FileNotFoundException(from.getPath());
                if ((to.getCanonicalPath() + "/").startsWith(from.getCanonicalPath() + "/")) throw new IOException("Klasör kendi içine aktarılamaz");
                if (name.equals("move") && from.renameTo(to)) return "Tamam";
                Engine.copy(from, to);
                if (name.equals("move")) Engine.delete(from);
                return "Tamam";
            }
            case "search": {
                List<File> hits = new ArrayList<>();
                Engine.search(file(a, "dir"), a.getString("query").toLowerCase(new Locale("tr")), a.optBoolean("content"), hits);
                StringBuilder r = new StringBuilder(hits.size() + " sonuç\n");
                for (File f : hits) r.append(f.getPath()).append('\n');
                return r.toString();
            }
            case "zip": {
                JSONArray paths = a.getJSONArray("paths");
                List<File> sources = new ArrayList<>();
                for (int i = 0; i < paths.length(); i++) sources.add(new File(paths.getString(i)));
                File out = fresh(a, "output");
                Engine.zipFiles(sources, out.getParentFile(), out.getName());
                return out.getPath();
            }
            case "unzip": {
                File dir = fresh(a, "dir");
                Engine.unzip(file(a, "archive"), dir);
                return dir.getPath();
            }
            case "run_shell":
                return Engine.shell(context, a.getString("command"), new File(a.optString("cwd", "/storage/emulated/0")));
            case "list_apps": {
                StringBuilder r = new StringBuilder();
                for (Engine.App x : Engine.apps(context))
                    if (!x.system || a.optBoolean("system")) r.append(x.pkg).append("  ").append(x.name).append(' ').append(x.ver).append('\n');
                return r.toString();
            }
            case "extract_app": {
                File dir = file(a, "dir");
                return new File(dir, Engine.extract(context, a.getString("package"), dir)).getPath();
            }
            case "apk_info": {
                File f = file(a, "path");
                PackageManager pm = context.getPackageManager();
                PackageInfo p = pm.getPackageArchiveInfo(f.getPath(), 0);
                if (p == null) throw new IOException("APK okunamadı");
                p.applicationInfo.sourceDir = p.applicationInfo.publicSourceDir = f.getPath();
                return "Ad: " + p.applicationInfo.loadLabel(pm) + "\nPaket: " + p.packageName + "\nSürüm: " + p.versionName + " (" + p.getLongVersionCode()
                        + ")\nMin SDK: " + p.applicationInfo.minSdkVersion + "\nHedef SDK: " + p.applicationInfo.targetSdkVersion
                        + "\nİmza: " + ApkInfo.schemes(f) + "\nKoruma: " + ApkInfo.protection(f);
            }
            case "apk_signature":
                return Signer.verify(file(a, "path"));
            case "apk_manifest_read":
                return ApkEdit.manifest(file(a, "path"));
            case "apk_manifest_write": {
                File out = fresh(a, "output");
                ApkEdit.saveManifest(file(a, "path"), a.getString("xml"), out);
                return out.getPath();
            }
            case "apk_xml_read":
                return ApkEdit.xml(file(a, "path"), a.getString("entry"));
            case "apk_strings_read": {
                String q = a.optString("filter", "").toLowerCase(Locale.ROOT);
                StringBuilder r = new StringBuilder();
                for (ApkEdit.Text t : ApkEdit.strings(file(a, "path"))) {
                    String row = t.name + " = " + t.value;
                    if (row.toLowerCase(Locale.ROOT).contains(q)) r.append(row).append('\n');
                    if (r.length() > 200000) { r.append("…kesildi, filter kullan"); break; }
                }
                return r.toString();
            }
            case "apk_strings_write": {
                File apk = file(a, "path"), out = fresh(a, "output");
                JSONObject values = a.getJSONObject("values");
                Map<Integer, String> changes = new HashMap<>();
                for (ApkEdit.Text t : ApkEdit.strings(apk)) if (values.has(t.name)) changes.put(t.id, values.getString(t.name));
                if (changes.isEmpty()) throw new IOException("Eşleşen metin adı yok");
                ApkEdit.saveStrings(apk, changes, out);
                return changes.size() + " metin değişti: " + out.getPath();
            }
            case "apk_edit": {
                File out = fresh(a, "output");
                ApkEdit.Quick q = new ApkEdit.Quick();
                if (a.has("label")) q.label = a.getString("label");
                if (a.has("package")) {
                    q.packageName = a.getString("package");
                    if (!q.packageName.matches("[A-Za-z]\\w*(\\.[A-Za-z]\\w*)+")) throw new IOException("Geçersiz paket adı");
                }
                if (a.has("versionName")) q.versionName = a.getString("versionName");
                if (a.has("versionCode")) q.versionCode = a.getInt("versionCode");
                if (a.has("minSdk")) q.minSdk = a.getInt("minSdk");
                if (a.has("targetSdk")) q.targetSdk = a.getInt("targetSdk");
                ApkEdit.quickEdit(file(a, "path"), q, out);
                return out.getPath();
            }
            case "apk_sign": {
                File out = fresh(a, "output");
                return out.getPath() + "\n" + Signer.sign(file(a, "path"), out, Signer.testKey(), true, true, true);
            }
            case "dex_classes": {
                DexEdit d = DexEdit.open(file(a, "path"), null);
                String q = a.optString("filter", "").toLowerCase(Locale.ROOT);
                List<String> l = a.has("text") ? d.searchStrings(a.getString("text")) : d.classes();
                StringBuilder r = new StringBuilder();
                for (String c : l) {
                    if (c.toLowerCase(Locale.ROOT).contains(q)) r.append(c).append('\n');
                    if (r.length() > 200000) { r.append("…kesildi, filter kullan"); break; }
                }
                return r.toString();
            }
            case "dex_read": {
                DexEdit d = DexEdit.open(file(a, "path"), null);
                if (!d.classes().contains(a.getString("class"))) throw new IOException("Sınıf bulunamadı");
                return d.smali(a.getString("class"));
            }
            case "dex_write": {
                DexEdit d = DexEdit.open(file(a, "path"), null);
                if (!d.classes().contains(a.getString("class"))) throw new IOException("Sınıf bulunamadı");
                d.compile(a.getString("class"), a.getString("smali"), context.getCacheDir());
                return d.save(context.getCacheDir()).getPath();
            }
            default:
                throw new IOException("Bilinmeyen araç: " + name);
        }
    }
}
