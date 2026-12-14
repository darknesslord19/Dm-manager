package com.darkneslord.dmmanager;

import android.content.Context;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.nio.charset.StandardCharsets;
import org.json.JSONObject;

/** Çeviri sözlüğü: özgün metin -> çeviri. */
final class Glossary {
    private Glossary() { }

    private static File file(Context c) { return new File(c.getFilesDir(), "sozluk.json"); }

    static Map<String, String> load(Context c) {
        Map<String, String> r = new LinkedHashMap<>();
        try (FileInputStream in = new FileInputStream(file(c))) {
            JSONObject o = new JSONObject(new String(Engine.readUpTo(in, 8 << 20), StandardCharsets.UTF_8));
            for (Iterator<String> k = o.keys(); k.hasNext(); ) {
                String from = k.next();
                r.put(from, o.getString(from));
            }
        } catch (IOException | org.json.JSONException ignored) {
            // Henüz sözlük yok.
        }
        return r;
    }

    static void save(Context c, Map<String, String> all) {
        try {
            Engine.write(file(c), new JSONObject(all).toString(), false);
        } catch (IOException e) {
            Ui.toast(c, Ui.error(e));
        }
    }
}
