package com.darkneslord.dmmanager;

import android.content.Context;
import android.content.SharedPreferences;
import java.io.*;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.json.JSONArray;
import org.json.JSONObject;

/** GitHub'daki eklenti klasörü: listeleme, indirip kurma. Depoda hiçbir şey değiştirilmez. */
final class Store {
    private Store() { }

    static final String DEFAULT = "https://github.com/darknesslord19/dm-manager/tree/main/eklentiler/mtp";

    static final class Item {
        String file, url, sha = "", id = "", name, version = "", description = "";
        long size;
    }

    private static SharedPreferences prefs(Context c) { return c.getSharedPreferences("plugin_store", 0); }

    static String link(Context c) {
        String v = Ui.prefs(c).getString("pluginRepo", "").trim();
        return v.isEmpty() ? DEFAULT : v;
    }

    static boolean enabled(Context c, String id) { return !prefs(c).getBoolean("off_" + id, false); }

    static void enable(Context c, String id, boolean on) { prefs(c).edit().putBoolean("off_" + id, !on).apply(); }

    private static final Pattern REPO = Pattern.compile(
            "^(?:(?:https?://)?(?:www\\.)?github\\.com/)?([\\w.-]+)/([\\w.-]+?)(?:\\.git)?(?:/(?:tree|blob)/([^/]+)(?:/(.*?))?)?/?$");

    /** Kabul edilenler: depo, depodaki klasör ya da tek bir .mtp/.zip bağlantısı. */
    static List<Item> list(Context c) throws Exception {
        String link = link(c);
        Matcher m = REPO.matcher(link);
        boolean repo = m.matches() && !m.group(1).contains("githubusercontent");
        if (link.startsWith("https://") && link.matches("(?i).*\\.(mtp|zip)") && !(repo && m.group(3) != null)) {
            Item i = new Item();
            i.url = link;
            i.file = i.name = link.substring(link.lastIndexOf('/') + 1);
            return new ArrayList<>(Collections.singletonList(i));
        }
        if (!repo) throw new IOException("GitHub bağlantısı anlaşılamadı:\n" + link);
        String path = m.group(4) == null ? "" : m.group(4);
        String api = "https://api.github.com/repos/" + m.group(1) + "/" + m.group(2) + "/contents/" + path.replace(" ", "%20")
                + (m.group(3) == null ? "" : "?ref=" + m.group(3));
        String reply = text(api).trim();
        JSONArray files = reply.startsWith("[") ? new JSONArray(reply) : new JSONArray().put(new JSONObject(reply));
        JSONObject index = new JSONObject();
        for (int k = 0; k < files.length(); k++) {
            JSONObject f = files.getJSONObject(k);
            if (f.getString("name").equals("index.json"))
                try { index = new JSONObject(text(f.getString("download_url"))); } catch (Exception e) { /* adlar dosyadan gelir */ }
        }
        List<Item> r = new ArrayList<>();
        for (int k = 0; k < files.length(); k++) {
            JSONObject f = files.getJSONObject(k);
            String name = f.getString("name"), low = name.toLowerCase(Locale.ROOT);
            if (!f.optString("type").equals("file") || !(low.endsWith(".mtp") || low.endsWith(".zip"))) continue;
            Item i = new Item();
            i.file = name;
            i.url = f.getString("download_url");
            i.sha = f.optString("sha");
            i.size = f.optLong("size");
            JSONObject info = index.optJSONObject(name);
            i.name = info == null ? name : info.optString("name", name);
            if (info != null) {
                i.id = info.optString("id");
                i.version = info.optString("version");
                i.description = info.optString("description");
            }
            String known = prefs(c).getString("src_" + i.url, "");
            if (!known.isEmpty()) i.id = known.split("\n", -1)[0];
            r.add(i);
        }
        Collections.sort(r, (a, b) -> a.name.compareToIgnoreCase(b.name));
        return r;
    }

    /** Kurulu dosya depodakinden farklı mı? */
    static boolean outdated(Context c, Item i) {
        String[] known = prefs(c).getString("src_" + i.url, "").split("\n", -1);
        return known.length == 2 && !i.sha.isEmpty() && !known[1].equals(i.sha);
    }

    /** İndirir ve kurar; uzun sürer. */
    static Plugins.Info install(Context c, Item item) throws Exception {
        File file = new File(c.getCacheDir(), "indirilen.mtp");
        try {
            try (OutputStream out = new FileOutputStream(file)) { out.write(bytes(item.url)); }
            Plugins.Info info = Plugins.install(c, file);
            prefs(c).edit().putString("src_" + item.url, info.id + "\n" + item.sha).apply();
            return info;
        } finally {
            file.delete();
        }
    }

    private static String text(String url) throws Exception { return new String(bytes(url), StandardCharsets.UTF_8); }

    private static byte[] bytes(String url) throws Exception {
        if (!url.startsWith("https://")) throw new IOException("Yalnız https bağlantısı kullanılabilir");
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(10000);
        c.setReadTimeout(20000);
        c.setRequestProperty("User-Agent", "DM-Manager");
        try {
            int code = c.getResponseCode();
            if (code == 404) throw new IOException("Bulunamadı (404): bağlantıyı ve deponun herkese açık olduğunu denetle");
            if (code == 403 || code == 429) throw new IOException("GitHub istek sınırı doldu; bir süre sonra yeniden dene");
            if (code != 200) throw new IOException("Sunucu hatası (" + code + ")");
            try (InputStream in = c.getInputStream()) { return Engine.readUpTo(in, 20 << 20); }
        } finally {
            c.disconnect();
        }
    }
}
