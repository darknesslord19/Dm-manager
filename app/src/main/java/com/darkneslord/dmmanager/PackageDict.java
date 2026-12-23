package com.darkneslord.dmmanager;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.text.SimpleDateFormat;
import java.util.*;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Uygulamaya özel çeviri sözlüğü: çeviri kaydedildiğinde paket adıyla DMManager/Ceviriler/<paket>.json'a yazılır.
 * Kayıt kaynak adına (string adı) göre tutulur; özgün metin de saklanır, böylece yeni sürümde
 * aynı kalan / değişen / yeni eklenen dizeler ayırt edilir.
 *  {"paket","kaynakDil","hedefDil","diller":[…],"guncelleme","dizeler":{"ad":{"s":özgün,"t":çeviri}}}
 */
final class PackageDict {
    private PackageDict() { }

    static File dir() {
        File d = new File(android.os.Environment.getExternalStorageDirectory(), "DMManager/Ceviriler");
        d.mkdirs();
        return d;
    }

    static File file(String pkg) { return new File(dir(), pkg.replaceAll("[^\\w.\\-]", "_") + ".json"); }

    static JSONObject load(String pkg) {
        if (pkg == null) return null;
        try { return new JSONObject(new String(Files.readAllBytes(file(pkg).toPath()), StandardCharsets.UTF_8)); } catch (Exception e) { return null; }
    }

    /** Çevirileri ekler/günceller. entries: ad → {özgün, çeviri}. */
    static int record(String pkg, String sourceLang, String targetLang, List<String> languages, Map<String, String[]> entries) {
        if (pkg == null || entries.isEmpty()) return 0;
        try {
            JSONObject o = load(pkg);
            if (o == null) o = new JSONObject().put("paket", pkg).put("dizeler", new JSONObject());
            o.put("kaynakDil", sourceLang).put("hedefDil", targetLang).put("guncelleme", new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(new Date()));
            o.put("diller", new JSONArray(languages));
            JSONObject d = o.getJSONObject("dizeler");
            for (Map.Entry<String, String[]> e : entries.entrySet()) d.put(e.getKey(), new JSONObject().put("s", e.getValue()[0]).put("t", e.getValue()[1]));
            Files.write(file(pkg).toPath(), o.toString(1).getBytes(StandardCharsets.UTF_8));
            return d.length();
        } catch (Exception e) {
            return 0;
        }
    }

    static List<String> languages(JSONObject o) {
        List<String> r = new ArrayList<>();
        JSONArray a = o == null ? null : o.optJSONArray("diller");
        for (int i = 0; a != null && i < a.length(); i++) r.add(a.optString(i));
        return r;
    }

    static String label(String q) { return q == null || q.isEmpty() ? "[DEFAULT]" : q.substring(1).replace("-r", "-"); }
}
