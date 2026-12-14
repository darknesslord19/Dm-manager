package com.darkneslord.dmmanager;

import android.app.Activity;
import android.view.Gravity;
import android.view.View;
import android.widget.*;
import bin.mt.plugin.api.translation.BaseTranslationEngine;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.json.JSONArray;

/** "Sağlayıcı" listesi: yerleşik Google ve kurulu eklentiler. */
final class Translators {
    private Translators() { }

    interface Translator {
        String name();
        List<String> sources();
        List<String> targets(String source);
        String label(String code);
        default void start() { }
        /** null: bu metin atlanmalı. */
        String translate(String text, String source, String target) throws Exception;
        default void finish() { }
    }

    private static final String[] TARGETS = {"tr", "en", "de", "fr", "es", "it", "pt", "ru", "uk", "ar", "fa", "ur", "az", "uz", "kk", "ky",
            "tg", "ug", "ku", "el", "bg", "ro", "sr", "bs", "hr", "pl", "cs", "sk", "hu", "nl", "sv", "no", "da", "fi", "et", "lv", "lt",
            "sq", "mk", "ka", "hy", "iw", "hi", "bn", "ta", "te", "th", "vi", "id", "ms", "tl", "zh-CN", "zh-TW", "ja", "ko", "sw", "af", "am"};

    static List<Translator> all(Activity a) {
        List<Translator> r = new ArrayList<>();
        r.add(new Google());
        for (Plugins.Info info : Plugins.installed(a))
            if (Store.enabled(a, info.id)) for (String name : info.interfaces) {
                try {
                    Object o = Plugins.create(a, info, name);
                    if (!(o instanceof BaseTranslationEngine)) continue;
                    BaseTranslationEngine engine = (BaseTranslationEngine) o;
                    engine.attach(Plugins.context(a, info));
                    r.add(plugin(engine, engine.name()));
                } catch (Exception | LinkageError e) {
                    Ui.toast(a, info.name + " yüklenemedi: " + Ui.error(e));
                }
            }
        return r;
    }

    private static Translator plugin(BaseTranslationEngine e, String name) {
        return new Translator() {
            @Override public String name() { return name; }
            @Override public List<String> sources() { return e.loadSourceLanguages(); }
            @Override public List<String> targets(String s) { return e.loadTargetLanguages(s); }
            @Override public String label(String code) { return e.getLanguageDisplayName(code); }
            @Override public void start() { e.onStart(); }
            @Override public String translate(String t, String s, String d) throws Exception { return e.translate(t, s, d); }
            @Override public void finish() { e.onFinish(); }
        };
    }

    private static final class Google implements Translator {
        @Override public String name() { return "Google Translator"; }
        @Override public List<String> sources() {
            List<String> r = new ArrayList<>(Arrays.asList(TARGETS));
            r.add(0, "auto");
            return r;
        }
        @Override public List<String> targets(String source) { return Arrays.asList(TARGETS); }
        @Override public String label(String code) {
            if (code.equals("auto")) return "Otomatik";
            if (code.equals("zh-CN")) return "Çince";
            if (code.equals("zh-TW")) return "Çince (Geleneksel)";
            Locale turkish = new Locale("tr");
            String n = Locale.forLanguageTag(code).getDisplayLanguage(turkish);
            return n.isEmpty() ? code : n.substring(0, 1).toUpperCase(turkish) + n.substring(1);
        }
        @Override public String translate(String text, String s, String d) throws Exception { return keepingPlaceholders(text, s, d); }
    }

    private static final java.util.regex.Pattern PLACEHOLDER = java.util.regex.Pattern.compile("%(\\d+\\$)?[-#+0,(]*\\d*(\\.\\d+)?[a-zA-Z%]|\\\\n|\\n");

    /** %1$s gibi yer tutucular çeviriye girmez; geri konamazsa null. */
    private static String keepingPlaceholders(String text, String sl, String tl) throws Exception {
        List<String> kept = new ArrayList<>();
        java.util.regex.Matcher m = PLACEHOLDER.matcher(text);
        StringBuffer masked = new StringBuffer();
        while (m.find()) {
            m.appendReplacement(masked, "{" + kept.size() + "}");
            kept.add(m.group());
        }
        m.appendTail(masked);
        String r = google(masked.toString(), sl, tl);
        for (int i = 0; i < kept.size(); i++) {
            if (!r.contains("{" + i + "}")) return null;
            r = r.replace("{" + i + "}", kept.get(i));
        }
        return r;
    }

    private static String google(String text, String from, String to) throws Exception {
        if (text.trim().isEmpty()) return text;
        HttpURLConnection c = (HttpURLConnection) new URL("https://translate.googleapis.com/translate_a/single?client=gtx&dt=t&sl="
                + from + "&tl=" + to + "&q=" + URLEncoder.encode(text, "UTF-8")).openConnection();
        c.setConnectTimeout(8000);
        c.setReadTimeout(8000);
        try (InputStream in = c.getInputStream()) {
            JSONArray parts = new JSONArray(new String(Engine.readUpTo(in, 1 << 20), StandardCharsets.UTF_8)).getJSONArray(0);
            StringBuilder r = new StringBuilder();
            for (int i = 0; i < parts.length(); i++) r.append(parts.getJSONArray(i).getString(0));
            return r.toString();
        } finally {
            c.disconnect();
        }
    }

    static String error(Throwable e) {
        String m = Ui.error(e);
        if (m.contains("/sorry/")) return "Google isteği reddetti (çok fazla istek). Biraz sonra dene.";
        return m.length() > 160 ? m.substring(0, 160) : m;
    }

    /** Sağlayıcı / Kaynak / Hedef seçicileri; son seçim hatırlanır. */
    static final class Picker {
        private final Activity a;
        private final List<Translator> all;
        private final Spinner provider, source, target;
        private List<String> sources = new ArrayList<>(), targets = new ArrayList<>();

        Picker(Activity a, LinearLayout box) {
            this.a = a;
            all = all(a);
            provider = row(box, "Sağlayıcı");
            source = row(box, "Kaynak");
            target = row(box, "Hedef");
            List<String> names = new ArrayList<>();
            for (Translator t : all) names.add(t.name());
            fill(provider, names, Math.max(0, names.indexOf(Ui.prefs(a).getString("tr_provider", ""))));
            fillSources();
            listen(provider, this::fillSources);
            listen(source, this::fillTargets);
        }

        Translator translator() { return all.get(Math.max(0, provider.getSelectedItemPosition())); }
        String source() { return sources.get(Math.max(0, source.getSelectedItemPosition())); }
        String target() { return targets.get(Math.max(0, target.getSelectedItemPosition())); }

        boolean ready() { return !sources.isEmpty() && !targets.isEmpty(); }

        void remember() {
            if (!ready()) return;
            String key = translator().name();
            Ui.prefs(a).edit().putString("tr_provider", key).putString("tr_s_" + key, source()).putString("tr_t_" + key, target()).apply();
        }

        private void fillSources() {
            Translator t = translator();
            List<String> now = safe(t::sources);
            if (now.equals(sources) && source.getTag() == t) return;
            source.setTag(t);
            sources = now;
            List<String> labels = new ArrayList<>();
            for (String s : now) labels.add(t.label(s));
            fill(source, labels, Math.max(0, now.indexOf(Ui.prefs(a).getString("tr_s_" + t.name(), ""))));
            target.setTag(null);
            fillTargets();
        }

        private void fillTargets() {
            Translator t = translator();
            if (sources.isEmpty()) return;
            String from = source();
            List<String> now = safe(() -> t.targets(from));
            if (now.equals(targets) && target.getTag() == t) return;
            target.setTag(t);
            targets = now;
            List<String> labels = new ArrayList<>();
            for (String s : now) labels.add(t.label(s));
            fill(target, labels, Math.max(0, now.indexOf(Ui.prefs(a).getString("tr_t_" + t.name(), "tr"))));
        }

        private List<String> safe(java.util.concurrent.Callable<List<String>> call) {
            try { return call.call(); }
            catch (Exception e) {
                Ui.toast(a, Ui.error(e));
                return new ArrayList<>();
            }
        }

        private void fill(Spinner s, List<String> items, int at) {
            s.setAdapter(new ArrayAdapter<>(a, android.R.layout.simple_spinner_dropdown_item, items));
            if (!items.isEmpty()) s.setSelection(at);
        }

        private static void listen(Spinner s, Runnable run) {
            s.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
                @Override public void onItemSelected(AdapterView<?> p, View v, int i, long id) { run.run(); }
                @Override public void onNothingSelected(AdapterView<?> p) { }
            });
        }

        private Spinner row(LinearLayout box, String label) {
            LinearLayout row = Ui.row(a);
            TextView t = Ui.text(a, label, 15, Ui.tx(a));
            t.setGravity(Gravity.END);
            row.addView(t, Ui.dp(a, 76), -2);
            Spinner s = new Spinner(a);
            s.setContentDescription(label);
            row.addView(s, new LinearLayout.LayoutParams(0, Ui.dp(a, 44), 1));
            box.addView(row);
            return s;
        }
    }
}
