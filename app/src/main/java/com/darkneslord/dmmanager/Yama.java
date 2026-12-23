package com.darkneslord.dmmanager;

import android.content.Context;
import android.content.pm.PackageInfo;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.text.SimpleDateFormat;
import java.util.*;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Değişiklik raporu / yama: DEX sınıflarında ve AndroidManifest'te yapılan değişiklikler kaydedildikçe
 * uygulamaya (paket adına) göre bir yama dosyasına yazılır. Yama, uygulamanın yeni sürümüne tek dokunuşla
 * yeniden uygulanabilir: her değişiklik bloğu çevresindeki satırlarla (bağlam) aranır, .line numaraları ve
 * :cond_/:goto_ etiket numaraları sürümler arasında değiştiği için eşleştirmede yok sayılır.
 *
 * Dosya: /sdcard/DMManager/Yamalar/<paket>.dmyama.json
 *  {"ad","paket","olusturma","guncelleme","ogeler":[{"tur":"smali|manifest","dex","sinif","base","now","acik":true}]}
 */
final class Yama {
    private Yama() { }

    static File dir() {
        File d = new File(android.os.Environment.getExternalStorageDirectory(), "DMManager/Yamalar");
        d.mkdirs();
        return d;
    }

    static boolean enabled(Context c) { return Ui.prefs(c).getBoolean("yamaOn", true); }

    /** Yama anahtarı: APK ise paket adı, değilse dosya adı (sürüm numarası olmadan). */
    static String key(Context c, File source) {
        String n = source.getName().toLowerCase(Locale.ROOT);
        if (n.endsWith(".apk") || n.endsWith(".apks") || n.endsWith(".xapk")) {
            try {
                PackageInfo p = c.getPackageManager().getPackageArchiveInfo(source.getPath(), 0);
                if (p != null && p.packageName != null) return p.packageName;
            } catch (Exception ignored) { }
        }
        return source.getName().replaceAll("(?i)(_mod|_sign|_yamali|_dp)*(\\.bak)?\\.(apk|dex)$", "").replaceAll("[-_ ]?v?\\d+(\\.\\d+)+.*$", "");
    }

    static File file(String key) { return new File(dir(), key.replaceAll("[^\\w.\\-]", "_") + ".dmyama.json"); }

    static JSONObject load(File f) {
        try { return new JSONObject(new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8)); } catch (Exception e) { return null; }
    }

    static void save(File f, JSONObject o) throws Exception {
        o.put("guncelleme", now());
        Files.write(f.toPath(), o.toString(1).getBytes(StandardCharsets.UTF_8));
    }

    private static String now() { return new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(new Date()); }

    /**
     * Bir değişikliği kaydeder. Aynı öğe daha önce kaydedildiyse ve önceki "son hâl" bu değişikliğin başlangıcıysa
     * (aynı dosyada art arda düzenleme) ilk hâl korunur; böylece yama hep toplam değişikliği tutar.
     * @return kaydedilen yama dosyası; değişiklik yoksa null
     */
    static File record(Context c, File source, String kind, String dexName, String id, String before, String after) {
        if (!enabled(c) || before == null || after == null) return null;
        try {
            String key = key(c, source);
            File f = file(key);
            JSONObject o = load(f);
            if (o == null) o = new JSONObject().put("ad", key).put("paket", key).put("olusturma", now()).put("ogeler", new JSONArray());
            o.put("kaynak", source.getName());
            JSONArray items = o.getJSONArray("ogeler");
            String base = before;
            int at = -1;
            for (int i = 0; i < items.length(); i++) {
                JSONObject it = items.getJSONObject(i);
                if (it.optString("tur").equals(kind) && it.optString("sinif").equals(id)) {
                    at = i;
                    if (normalized(it.optString("now")).equals(normalized(before))) base = it.optString("base");
                }
            }
            boolean same = normalized(base).equals(normalized(after));
            if (same) { if (at >= 0) items.remove(at); }
            else {
                JSONObject it = new JSONObject().put("tur", kind).put("dex", dexName).put("sinif", id).put("base", base).put("now", after)
                        .put("acik", true).put("zaman", now());
                if (at >= 0) items.put(at, it); else items.put(it);
            }
            save(f, o);
            return same ? null : f;
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * Karşılaştırmadan yama: eski (ör. free) → yeni (ör. premium) farkları ayrı bir yama dosyasına yazılır.
     * @param items {tür, dex, kimlik, eski metin ("" = yeni sınıf), yeni metin}
     */
    static File fromCompare(Context c, File oldFile, File newFile, List<String[]> items) throws Exception {
        String key = key(c, oldFile);
        File f = Engine.unique(dir(), file(key + "_fark").getName());
        JSONArray a = new JSONArray();
        for (String[] it : items)
            a.put(new JSONObject().put("tur", it[0]).put("dex", it[1]).put("sinif", it[2]).put("base", it[3]).put("now", it[4]).put("acik", true).put("zaman", now()));
        JSONObject o = new JSONObject().put("ad", key + " (" + oldFile.getName() + " → " + newFile.getName() + ")").put("paket", key)
                .put("kaynak", oldFile.getName() + " ↔ " + newFile.getName()).put("olusturma", now()).put("ogeler", a);
        save(f, o);
        return f;
    }

    private static String normalized(String s) {
        StringBuilder b = new StringBuilder();
        for (String l : Diff.filtered(s, Diff.IGNORE_DEBUG)[1]) b.append(l).append('\n');
        return b.toString();
    }

    // ---- bloklar (hunk) ----

    static final class Hunk {
        final List<String> before = new ArrayList<>(), del = new ArrayList<>(), add = new ArrayList<>(), after = new ArrayList<>();
    }

    /** base → now farkından 3 satır bağlamlı bloklar (hata ayıklama satırları yok sayılır). */
    static List<Hunk> hunks(String base, String now) {
        String[][] a = Diff.filtered(base, Diff.IGNORE_DEBUG), b = Diff.filtered(now, Diff.IGNORE_DEBUG);
        List<Diff.Line> l = Diff.lines(a[0], b[0], a[1], b[1]);
        List<Hunk> out = new ArrayList<>();
        int i = 0;
        while (i < l.size()) {
            if (l.get(i).kind == Diff.SAME) { i++; continue; }
            Hunk h = new Hunk();
            for (int k = Math.max(0, i - 3); k < i; k++) h.before.add(l.get(k).text);
            while (i < l.size() && l.get(i).kind != Diff.SAME) {
                if (l.get(i).kind == Diff.DEL) h.del.add(l.get(i).text); else h.add.add(l.get(i).text);
                i++;
            }
            for (int k = i; k < Math.min(l.size(), i + 3); k++) {
                if (l.get(k).kind != Diff.SAME) break;
                h.after.add(l.get(k).text);
            }
            out.add(h);
        }
        return out;
    }

    private static final java.util.regex.Pattern LABEL = java.util.regex.Pattern.compile(":([a-z_]+?)_[0-9a-f]+\\b");

    /** Eşleştirme anahtarı: boşluksuz, etiket numaraları atılmış. */
    static String matchKey(String line) { return LABEL.matcher(line.trim()).replaceAll(":$1"); }

    private static boolean ignorable(String line) {
        return Diff.normalize(line, Diff.IGNORE_DEBUG).isEmpty();
    }

    /**
     * Blokları hedef metne uygular. Her blok için: önce bağlam + silinenler + bağlam birlikte, olmazsa yalnız
     * önceki bağlam + silinenler, olmazsa yalnız silinenler (tek eşleşme varsa) aranır.
     * @param log her blok için "✓ …" ya da "✗ …" satırları eklenir
     * @return yeni metin (hiçbir blok uymadıysa null)
     */
    static String apply(String text, List<Hunk> hunks, List<String> log) {
        List<String> lines = new ArrayList<>(Arrays.asList(Diff.split(text)));
        int applied = 0, n = 0;
        for (Hunk h : hunks) {
            n++;
            // anlamlı satırların (hata ayıklama ve boş satırlar hariç) dizinleri ve anahtarları
            List<Integer> idx = new ArrayList<>();
            List<String> keys = new ArrayList<>();
            for (int i = 0; i < lines.size(); i++) if (!ignorable(lines.get(i))) { idx.add(i); keys.add(matchKey(lines.get(i))); }
            List<String> b = keys(h.before), d = keys(h.del), a = keys(h.after);
            // bağlam kademeli kısaltılır; ilk TEK eşleşme kullanılır
            int[] hit = null;
            int ambiguous = 0;
            String how = "";
            List<String> useB = b;
            outer:
            for (int k = Math.max(b.size(), a.size()); k >= 0; k--) {
                List<String> bk = b.subList(Math.max(0, b.size() - k), b.size()), ak = a.subList(0, Math.min(k, a.size()));
                List<List<String>[]> tries = new ArrayList<>();
                tries.add(new List[]{bk, ak});
                tries.add(new List[]{bk, Collections.emptyList()});
                tries.add(new List[]{Collections.emptyList(), ak});
                for (List<String>[] t : tries) {
                    int ctx = t[0].size() + t[1].size();
                    if (d.size() + ctx < 2 || (d.isEmpty() && (ctx < 2 || t[0].isEmpty() && t[1].isEmpty()))) continue;
                    if (d.isEmpty() && t[0].isEmpty() && t[1].isEmpty()) continue;
                    int[] r = find(keys, t[0], d, t[1]);
                    if (r == null) continue;
                    if (r[1] == 1) {
                        hit = r;
                        useB = t[0];
                        how = ctx == b.size() + a.size() ? "tam bağlam" : ctx == 0 ? "yalnız değişen satırlar" : ctx + " bağlam satırı";
                        // yalnız ekleme + yalnız sonraki bağlam: ekleme sonraki bağlamın önüne
                        if (d.isEmpty() && t[0].isEmpty()) { hit = new int[]{r[0], 1, 1}; }
                        break outer;
                    }
                    ambiguous = Math.max(ambiguous, r[1]);
                }
            }
            if (hit == null) {
                log.add("✗ Blok " + n + ": " + (ambiguous > 1 ? ambiguous + " farklı yerde eşleşti, hangisi olduğu belirsiz" : "yeri bulunamadı") + " (" + preview(h) + ")");
                continue;
            }
            b = useB;
            int start = hit[0] + b.size(); // anlamlı satırlarda silinecek ilk satır
            int from, to; // özgün satır aralığı [from, to)
            if (d.isEmpty()) {
                // yalnız ekleme: önceki bağlamın son satırından sonra; önceki bağlam yoksa sonraki bağlamın önüne
                if (hit.length > 2 || b.isEmpty()) from = to = idx.get(hit[0]);
                else from = to = idx.get(start - 1) + 1;
            } else {
                from = idx.get(start);
                to = idx.get(start + d.size() - 1) + 1;
            }
            List<String> repl = new ArrayList<>(h.add);
            for (int k = from; k < to; k++) lines.remove(from);
            lines.addAll(from, repl);
            applied++;
            log.add("✓ Blok " + n + " uygulandı (" + how + "): " + preview(h));
        }
        if (applied == 0) return null;
        return String.join("\n", lines) + "\n";
    }

    private static List<String> keys(List<String> l) {
        List<String> r = new ArrayList<>();
        for (String s : l) if (!ignorable(s)) r.add(matchKey(s));
        return r;
    }

    /** {ilk eşleşmenin başı, eşleşme sayısı}; yoksa null. */
    private static int[] find(List<String> keys, List<String> b, List<String> d, List<String> a) {
        List<String> seq = new ArrayList<>(b);
        seq.addAll(d);
        seq.addAll(a);
        if (seq.isEmpty()) return null;
        int first = -1, count = 0;
        outer:
        for (int i = 0; i + seq.size() <= keys.size(); i++) {
            for (int j = 0; j < seq.size(); j++) if (!keys.get(i + j).equals(seq.get(j))) continue outer;
            if (first < 0) first = i;
            count++;
        }
        return first < 0 ? null : new int[]{first, count};
    }

    private static String preview(Hunk h) {
        String s = !h.del.isEmpty() ? h.del.get(0).trim() : !h.add.isEmpty() ? "+ " + h.add.get(0).trim() : "";
        return s.length() > 60 ? s.substring(0, 60) + "…" : s;
    }

    // ---- rapor ----

    /** Okunur rapor: her öğe, kaç blok, eklenen/silinen satırlar. */
    static String report(JSONObject o) {
        StringBuilder s = new StringBuilder();
        JSONArray items = o.optJSONArray("ogeler");
        s.append("Yama: ").append(o.optString("ad")).append("\nKaynak: ").append(o.optString("kaynak")).append("\nOluşturma: ").append(o.optString("olusturma"))
                .append("   Güncelleme: ").append(o.optString("guncelleme")).append("\nÖğe: ").append(items == null ? 0 : items.length()).append("\n");
        if (items == null) return s.toString();
        for (int i = 0; i < items.length(); i++) {
            JSONObject it = items.optJSONObject(i);
            if (it.optString("base").isEmpty()) {
                s.append("\n").append(it.optBoolean("acik", true) ? "■ " : "□ (kapalı) ").append(label(it)).append("  ·  yeni sınıf eklenir\n");
                continue;
            }
            List<Hunk> hs = hunks(it.optString("base"), it.optString("now"));
            s.append("\n").append(it.optBoolean("acik", true) ? "■ " : "□ (kapalı) ").append(label(it)).append("  ·  ").append(hs.size()).append(" blok  ·  ").append(it.optString("zaman")).append('\n');
            int k = 0;
            for (Hunk h : hs) {
                s.append("  ── blok ").append(++k).append('\n');
                for (String l : h.del) s.append("  - ").append(l.trim()).append('\n');
                for (String l : h.add) s.append("  + ").append(l.trim()).append('\n');
            }
        }
        return s.toString();
    }

    static String label(JSONObject it) {
        String id = it.optString("sinif");
        if (it.optString("tur").equals("manifest")) return "AndroidManifest.xml";
        return Compare.simple(id) + (it.optString("dex").isEmpty() ? "" : "  (" + it.optString("dex") + ")");
    }

    // ---- uygulama ----

    /**
     * Yamayı hedef APK/DEX'in bir kopyasına uygular (özgün dosyaya dokunmaz).
     * @param deep sınıf adı değişmişse (karıştırma) blokları tüm sınıflarda ara
     * @return {çıktı dosyası ya da null, rapor}
     */
    static Object[] applyTo(Context c, File target, JSONObject patch, boolean deep) throws Exception {
        List<String> log = new ArrayList<>();
        log.add("Yama: " + patch.optString("ad") + "  →  " + target.getName());
        log.add("Tarih: " + now());
        log.add("");
        boolean apk = !target.getName().toLowerCase(Locale.ROOT).endsWith(".dex");
        File copy = Engine.unique(target.getParentFile(), target.getName().replaceAll("(?i)\\.(apk|dex)$", "") + "_yamali." + (apk ? "apk" : "dex"));
        Files.copy(target.toPath(), copy.toPath());
        boolean changed = false;
        try {
            JSONArray items = patch.getJSONArray("ogeler");
            // manifest önce (ApkEdit dosyayı yeniden yazar), sonra DEX
            for (int i = 0; i < items.length(); i++) {
                JSONObject it = items.getJSONObject(i);
                if (!it.optBoolean("acik", true) || !it.optString("tur").equals("manifest")) continue;
                if (!apk) { log.add("— AndroidManifest.xml: hedef APK değil, atlandı"); continue; }
                log.add("AndroidManifest.xml");
                String xml = ApkEdit.xml(copy, "AndroidManifest.xml");
                String now = apply(xml, hunks(it.optString("base"), it.optString("now")), log);
                if (now != null) {
                    String done = now.replaceAll("(?s)<!--.*?-->", "");
                    File into = copy;
                    ApkEdit.inPlace(into, tmp -> ApkEdit.saveManifest(into, done, tmp));
                    new File(into.getPath() + ".bak").delete();
                    changed = true;
                }
                log.add("");
            }
            DexEdit dex = null;
            int dexItems = 0;
            for (int i = 0; i < items.length(); i++) {
                JSONObject it = items.getJSONObject(i);
                if (it.optBoolean("acik", true) && it.optString("tur").equals("smali")) dexItems++;
            }
            if (dexItems > 0) dex = DexEdit.open(copy, null);
            int compiled = 0;
            for (int i = 0; dex != null && i < items.length(); i++) {
                JSONObject it = items.getJSONObject(i);
                if (!it.optBoolean("acik", true) || !it.optString("tur").equals("smali")) continue;
                String type = it.optString("sinif");
                List<Hunk> hs = hunks(it.optString("base"), it.optString("now"));
                log.add(Compare.simple(type) + "  (" + hs.size() + " blok)");
                if (it.optString("base").isEmpty()) {
                    // karşılaştırmadan gelen yeni sınıf: hedefte yoksa eklenir
                    if (dex.where.containsKey(type)) { log.add("  — sınıf zaten var, atlandı"); log.add(""); continue; }
                    try {
                        List<String> dexes = dex.dexList();
                        String into = dexes.contains(it.optString("dex")) ? it.optString("dex") : dexes.get(0);
                        dex.create(type, into, c.getCacheDir());
                        dex.compile(type, it.optString("now"), c.getCacheDir());
                        compiled++;
                        log.add("  ✓ yeni sınıf eklendi (" + into + ")");
                    } catch (Exception e) { log.add("  ✗ sınıf eklenemedi: " + Ui.error(e)); }
                    log.add("");
                    continue;
                }
                List<String> candidates = new ArrayList<>();
                if (dex.where.containsKey(type)) candidates.add(type);
                else if (deep) {
                    log.add("  sınıf bu adla yok; değişen satırlar tüm sınıflarda aranıyor…");
                    String probe = firstChanged(hs);
                    if (probe != null) for (String t : dex.classes()) {
                        try { if (dex.smali(t).contains(probe)) candidates.add(t); } catch (Exception ignored) { }
                        if (candidates.size() > 5) break;
                    }
                }
                if (candidates.isEmpty()) { log.add("  ✗ sınıf bulunamadı" + (deep ? "" : " (adı değişmiş olabilir; \"Derin arama\" ile dene)")); log.add(""); continue; }
                boolean ok = false;
                for (String t : candidates) {
                    List<String> l = new ArrayList<>();
                    String result = apply(dex.smali(t), hs, l);
                    if (result == null) { if (candidates.size() == 1) for (String x : l) log.add("  " + x); continue; }
                    if (!t.equals(type)) log.add("  → " + Compare.simple(t) + " sınıfında bulundu");
                    for (String x : l) log.add("  " + x);
                    try {
                        dex.compile(t, result, c.getCacheDir());
                        compiled++;
                        ok = true;
                    } catch (Exception e) {
                        log.add("  ✗ derlenemedi: " + Ui.error(e));
                    }
                    break;
                }
                if (!ok && candidates.size() > 1) log.add("  ✗ adaylardan hiçbirine uymadı");
                log.add("");
            }
            if (dex != null && compiled > 0) {
                File out = dex.save(c.getCacheDir());
                new File(out.getPath() + ".bak").delete();
                if (!apk && !out.equals(copy)) { copy.delete(); copy = out; }
                changed = true;
            }
        } catch (Exception e) {
            log.add("✗ Hata: " + Ui.error(e));
        }
        int okCount = 0, fail = 0;
        for (String l : log) { if (l.contains("✓")) okCount++; if (l.contains("✗")) fail++; }
        log.add(2, "Sonuç: " + okCount + " blok uygulandı, " + fail + " sorun" + (changed ? "  →  " + copy.getName() : "  (dosya oluşturulmadı)"));
        if (!changed) copy.delete();
        String report = String.join("\n", log);
        try {
            Files.write(new File(dir(), patch.optString("ad").replaceAll("[^\\w.\\-]", "_") + "_rapor_" + new SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(new Date()) + ".txt").toPath(),
                    report.getBytes(StandardCharsets.UTF_8));
        } catch (Exception ignored) { }
        return new Object[]{changed ? copy : null, report};
    }

    private static String firstChanged(List<Hunk> hs) {
        for (Hunk h : hs) for (String l : h.del) {
            String t = l.trim();
            if (t.length() > 12 && !t.startsWith(".") && !t.startsWith(":")) return t;
        }
        return null;
    }

    static List<File> all() {
        File[] f = dir().listFiles((d, n) -> n.endsWith(".dmyama.json"));
        List<File> r = f == null ? new ArrayList<>() : new ArrayList<>(Arrays.asList(f));
        r.sort((a, b) -> Long.compare(b.lastModified(), a.lastModified()));
        return r;
    }
}
