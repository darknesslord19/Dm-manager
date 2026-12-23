package com.darkneslord.dmmanager;

import android.app.Activity;
import android.app.AlertDialog;
import android.widget.*;
import com.android.tools.smali.dexlib2.Opcodes;
import com.android.tools.smali.dexlib2.dexbacked.DexBackedDexFile;
import com.android.tools.smali.dexlib2.iface.ClassDef;
import com.android.tools.smali.dexlib2.writer.io.FileDataStore;
import com.android.tools.smali.dexlib2.writer.pool.DexPool;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.*;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/** Dosya karşılaştırma araçları: metin, hex, DEX, APK; DEX birleştir ve onar (MT Manager'daki gibi). */
final class Compare {
    private Compare() { }

    interface Picked { void run(File oldFile, File newFile, int flags); }

    static final String[] DEX_OPTIONS = {"Hata ayıklama bilgilerini yoksay", "Derleme optimizasyonlarını yoksay", "Kayıt sayısını yoksay",
            "nop talimatını yoksay", "Adres etiketi değişikliklerini yoksay", "Kaynak kimliği değişikliklerini yoksay"};
    private static final int[] DEX_FLAGS = {Diff.IGNORE_DEBUG, Diff.IGNORE_OPT, Diff.IGNORE_REGS, Diff.IGNORE_NOP, Diff.IGNORE_LABELS, Diff.IGNORE_RES_ID};

    /** Eski/Yeni dosya penceresi; TAKAS ikisinin yerini değiştirir. options null değilse onay kutuları eklenir. */
    static void pick(Activity a, String title, File first, File second, boolean dexOptions, Picked done) {
        File[] f = {first, second};
        LinearLayout box = Ui.column(a);
        Ui.pad(box, 24, 8, 24, 0);
        TextView oldLabel = Ui.text(a, "Eski dosya", 13, Ui.mu(a)), newLabel = Ui.text(a, "Yeni dosya", 13, Ui.mu(a));
        TextView oldName = Ui.text(a, "", 17, Ui.tx(a)), newName = Ui.text(a, "", 17, Ui.tx(a));
        Ui.pad(oldName, 0, 4, 0, 12);
        Ui.pad(newName, 0, 4, 0, 8);
        Runnable names = () -> { oldName.setText(f[0].getName()); newName.setText(f[1].getName()); };
        names.run();
        box.addView(oldLabel); box.addView(oldName); box.addView(newLabel); box.addView(newName);
        CheckBox[] boxes = new CheckBox[dexOptions ? DEX_OPTIONS.length : 0];
        int saved = Ui.prefs(a).getInt("dexCmpFlags", Diff.IGNORE_DEBUG | Diff.IGNORE_OPT | Diff.IGNORE_REGS | Diff.IGNORE_NOP);
        for (int i = 0; i < boxes.length; i++) {
            boxes[i] = new CheckBox(a);
            boxes[i].setText(DEX_OPTIONS[i]);
            boxes[i].setChecked((saved & DEX_FLAGS[i]) != 0);
            box.addView(boxes[i]);
        }
        AlertDialog d = new AlertDialog.Builder(a).setTitle(title).setView(box)
                .setNeutralButton("Takas", null).setNegativeButton("İptal", null)
                .setPositiveButton("Tamam", (x, w) -> {
                    int flags = 0;
                    for (int i = 0; i < boxes.length; i++) if (boxes[i].isChecked()) flags |= DEX_FLAGS[i];
                    if (dexOptions) Ui.prefs(a).edit().putInt("dexCmpFlags", flags).apply();
                    done.run(f[0], f[1], flags);
                }).create();
        d.setOnShowListener(x -> d.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v -> {
            File t = f[0]; f[0] = f[1]; f[1] = t;
            names.run();
        }));
        d.show();
    }

    // ---- metin ----

    static String readText(File f) throws IOException {
        try (InputStream in = Engine.open(f)) { return new String(Engine.readUpTo(in, 8 * 1024 * 1024), StandardCharsets.UTF_8); }
    }

    static void text(Activity a, File oldF, File newF) {
        Ui.task(a, () -> Diff.lines(readText(oldF), readText(newF)), l -> {
            if (l != null) DiffActivity.show(a, "Metni karşılaştır", oldF.getName(), newF.getName(), l);
        });
    }

    // ---- hex ----

    static void hex(Activity a, File oldF, File newF) {
        Ui.task(a, () -> hexReport(oldF, newF), r -> {
            if (r == null) return;
            MonoActivity.pending = r;
            a.startActivity(new android.content.Intent(a, MonoActivity.class).putExtra("title", "Hex karşılaştır"));
        });
    }

    static String hexReport(File oldF, File newF) throws IOException {
        StringBuilder out = new StringBuilder();
        long la = oldF.length(), lb = newF.length();
        out.append("Eski: ").append(oldF.getName()).append("  (").append(la).append(" bayt)\n");
        out.append("Yeni: ").append(newF.getName()).append("  (").append(lb).append(" bayt)\n\n");
        int ranges = 0;
        long diffBytes = 0;
        try (InputStream x = new BufferedInputStream(new FileInputStream(oldF), 1 << 16); InputStream y = new BufferedInputStream(new FileInputStream(newF), 1 << 16)) {
            long pos = 0, start = -1;
            ByteArrayOutputStream ba = new ByteArrayOutputStream(), bb = new ByteArrayOutputStream();
            while (true) {
                int p = x.read(), q = y.read();
                if (p < 0 && q < 0) break;
                if (p != q) {
                    if (start < 0) { start = pos; ba.reset(); bb.reset(); }
                    if (p >= 0 && ba.size() < 16) ba.write(p);
                    if (q >= 0 && bb.size() < 16) bb.write(q);
                    diffBytes++;
                } else if (start >= 0) {
                    if (ranges < 3000) line(out, start, pos - start, ba.toByteArray(), bb.toByteArray());
                    ranges++;
                    start = -1;
                }
                pos++;
            }
            if (start >= 0) { if (ranges < 3000) line(out, start, pos - start, ba.toByteArray(), bb.toByteArray()); ranges++; }
        }
        String head = ranges == 0 ? "Dosyalar bayt bayt aynı.\n" : ranges + " farklı bölge, " + diffBytes + " farklı bayt" + (ranges > 3000 ? " (ilk 3000 bölge gösteriliyor)" : "") + "\n\n";
        out.insert(out.indexOf("\n\n") + 2, head);
        return out.toString();
    }

    private static void line(StringBuilder out, long at, long len, byte[] a, byte[] b) {
        out.append(String.format(Locale.US, "0x%08X  %d bayt\n  − %s\n  + %s\n", at, len, hexBytes(a, len), hexBytes(b, len)));
    }

    private static String hexBytes(byte[] b, long len) {
        if (b.length == 0) return "(yok)";
        StringBuilder s = new StringBuilder();
        for (byte x : b) s.append(String.format("%02X ", x & 0xff));
        if (len > b.length) s.append("…");
        return s.toString().trim();
    }

    // ---- DEX ----

    static final class Result {
        final List<String[]> items = new ArrayList<>(); // {grup: Değişti/Eklendi/Silindi, ad, ayrıntı}
        Object a, b;
    }

    static void dex(Activity a, File oldF, File newF, int flags) {
        Ui.task(a, () -> dexResult(oldF, newF, flags), r -> {
            if (r == null) return;
            DexEdit da = (DexEdit) r.a, db = (DexEdit) r.b;
            CompareListActivity.show(a, "Dex karşılaştır", oldF.getName() + " ↔ " + newF.getName(), r.items, (act, item) -> {
                String type = item[1];
                Ui.task(act, () -> {
                    String x = da.where.containsKey(type) ? da.smali(type) : "", y = db.where.containsKey(type) ? db.smali(type) : "";
                    String[][] fx = Diff.filtered(x, flags), fy = Diff.filtered(y, flags);
                    return Diff.lines(fx[0], fy[0], fx[1], fy[1]);
                }, l -> { if (l != null) DiffActivity.show(act, simple(type), oldF.getName(), newF.getName(), l); });
            }, (act, none) -> savePatch(act, oldF, newF, () -> dexPatchItems(da, db, r.items, "")));
        });
    }

    interface Items { List<String[]> get() throws Exception; }

    /** Karşılaştırma farklarını yamaya yazar (Değişti + Eklendi); sonra Yama yöneticisini önerir. */
    static void savePatch(Activity a, File oldF, File newF, Items items) {
        Ui.confirm(a, "Farkları yamaya kaydet", oldF.getName() + " → " + newF.getName() + " arasında değişen ve eklenen sınıflar (ve Manifest) bir yama olarak kaydedilir.\n\n"
                + "Sonra eski dosyanın yeni sürümlerine uzun bas › Araçlar › Yama uygula ile aynı değişiklikleri yaparsın.", "Kaydet", () ->
                Ui.task(a, () -> {
                    List<String[]> list = items.get();
                    if (list.isEmpty()) throw new IOException("Kaydedilecek fark yok");
                    return new Object[]{Yama.fromCompare(a, oldF, newF, list), list.size()};
                }, r -> {
                    if (r == null) return;
                    new AlertDialog.Builder(a).setTitle("Yama oluşturuldu").setMessage(r[1] + " öğe → " + ((File) r[0]).getName())
                            .setNegativeButton("Kapat", null)
                            .setPositiveButton("Yama yöneticisi", (d, w) -> a.startActivity(new android.content.Intent(a, YamaActivity.class))).show();
                }));
    }

    /** DEX sonuçlarından yama öğeleri: {smali, dex, tür, eski ("" = yeni sınıf), yeni}. */
    static List<String[]> dexPatchItems(DexEdit da, DexEdit db, List<String[]> results, String dexPrefix) throws Exception {
        List<String[]> out = new ArrayList<>();
        for (String[] it : results) {
            String type = it[1];
            if (it[0].equals("Değişti")) out.add(new String[]{"smali", db.where.get(type), type, da.smali(type), db.smali(type)});
            else if (it[0].equals("Eklendi")) out.add(new String[]{"smali", db.where.get(type), type, "", db.smali(type)});
        }
        return out;
    }

    static String simple(String type) {
        return type.startsWith("L") && type.endsWith(";") ? type.substring(1, type.length() - 1).replace('/', '.') : type;
    }

    static Result dexResult(File oldF, File newF, int flags) throws Exception {
        DexEdit da = DexEdit.open(oldF, null), db = DexEdit.open(newF, null);
        Result r = new Result();
        r.a = da; r.b = db;
        for (String t : da.where.keySet()) if (!db.where.containsKey(t)) r.items.add(new String[]{"Silindi", t, da.where.get(t)});
        for (String t : db.where.keySet()) if (!da.where.containsKey(t)) r.items.add(new String[]{"Eklendi", t, db.where.get(t)});
        for (String t : da.where.keySet()) {
            if (!db.where.containsKey(t)) continue;
            String x = da.smali(t), y = db.smali(t);
            if (x.equals(y) || Diff.sameSmali(x, y, flags)) continue;
            String[][] fx = Diff.filtered(x, flags), fy = Diff.filtered(y, flags);
            List<Diff.Line> l = Diff.lines(fx[0], fy[0], fx[1], fy[1]);
            r.items.add(new String[]{"Değişti", t, "+" + Diff.count(l, Diff.ADD) + " −" + Diff.count(l, Diff.DEL)});
        }
        sort(r.items);
        return r;
    }

    private static void sort(List<String[]> items) {
        List<String> order = Arrays.asList("Değişti", "Eklendi", "Silindi");
        items.sort((p, q) -> p[0].equals(q[0]) ? p[1].compareTo(q[1]) : order.indexOf(p[0]) - order.indexOf(q[0]));
    }

    // ---- APK ----

    static void apk(Activity a, File oldF, File newF) {
        Ui.task(a, () -> apkResult(oldF, newF), items -> {
            if (items == null) return;
            CompareListActivity.show(a, "Apk karşılaştır", oldF.getName() + " ↔ " + newF.getName(), items, (act, item) -> apkEntry(act, oldF, newF, item),
                    (act, none) -> savePatch(act, oldF, newF, () -> apkPatchItems(act, oldF, newF, items)));
        });
    }

    static List<String[]> apkResult(File oldF, File newF) throws IOException {
        Map<String, long[]> x = index(oldF), y = index(newF);
        List<String[]> r = new ArrayList<>();
        for (String n : x.keySet()) if (!y.containsKey(n)) r.add(new String[]{"Silindi", n, Ui.mt(x.get(n)[0])});
        for (String n : y.keySet()) if (!x.containsKey(n)) r.add(new String[]{"Eklendi", n, Ui.mt(y.get(n)[0])});
        for (String n : x.keySet()) {
            long[] p = x.get(n), q = y.get(n);
            if (q != null && (p[0] != q[0] || p[1] != q[1])) r.add(new String[]{"Değişti", n, Ui.mt(p[0]) + " → " + Ui.mt(q[0])});
        }
        sort(r);
        return r;
    }

    private static Map<String, long[]> index(File f) throws IOException {
        Map<String, long[]> m = new TreeMap<>();
        try (ZipFile z = new ZipFile(f)) {
            for (Enumeration<? extends ZipEntry> e = z.entries(); e.hasMoreElements(); ) {
                ZipEntry x = e.nextElement();
                if (!x.isDirectory()) m.put(x.getName(), new long[]{x.getSize(), x.getCrc()});
            }
        }
        return m;
    }

    private static final Set<String> TEXT = new HashSet<>(Arrays.asList("txt", "json", "js", "html", "htm", "css", "properties", "smali", "java",
            "kt", "md", "cfg", "ini", "yml", "yaml", "csv", "pro", "version", "mf", "sf", "kotlin_module"));

    /** APK girdisi: dex → DEX karşılaştırma, ikili XML → çözülmüş metin farkı, metin → fark, diğer → hex. */
    private static void apkEntry(Activity a, File oldF, File newF, String[] item) {
        String name = item[1], ext = Pane.ext(name);
        File dir = a.getCacheDir();
        if (name.matches("classes\\d*\\.dex")) {
            Ui.task(a, () -> new File[]{entry(oldF, name, dir, "eski_"), entry(newF, name, dir, "yeni_")}, f -> {
                if (f == null) return;
                if (f[0] == null || f[1] == null) { Ui.message(a, name, item[0] + " — karşılaştırılacak eşi yok."); return; }
                pick(a, "Dex karşılaştır", f[0], f[1], true, (o, n, flags) -> dex(a, o, n, flags));
            });
            return;
        }
        boolean xml = ext.equals("xml") && (name.equals("AndroidManifest.xml") || name.startsWith("res/"));
        Ui.task(a, () -> {
            String x, y;
            if (xml) { x = has(oldF, name) ? ApkEdit.xml(oldF, name) : ""; y = has(newF, name) ? ApkEdit.xml(newF, name) : ""; }
            else if (TEXT.contains(ext) || name.startsWith("META-INF/") && !name.endsWith(".RSA") && !name.endsWith(".DSA") && !name.endsWith(".EC")) {
                x = entryText(oldF, name); y = entryText(newF, name);
            } else {
                File p = entry(oldF, name, dir, "eski_"), q = entry(newF, name, dir, "yeni_");
                if (p == null || q == null) return item[0] + ": " + name + " (" + item[2] + ")";
                try { return hexReport(p, q); } finally { p.delete(); q.delete(); }
            }
            return Diff.lines(x, y);
        }, res -> {
            if (res instanceof String) { MonoActivity.pending = (String) res; a.startActivity(new android.content.Intent(a, MonoActivity.class).putExtra("title", name)); }
            else if (res != null) {
                @SuppressWarnings("unchecked") List<Diff.Line> l = (List<Diff.Line>) res;
                DiffActivity.show(a, name, oldF.getName(), newF.getName(), l);
            }
        });
    }

    /** APK farklarından yama öğeleri: tüm dex'lerdeki sınıf farkları + Manifest. */
    static List<String[]> apkPatchItems(Activity a, File oldF, File newF, List<String[]> entries) throws Exception {
        List<String[]> out = new ArrayList<>();
        boolean dexChanged = false, manifest = false;
        for (String[] e : entries) {
            if (e[1].matches("classes\\d*\\.dex")) dexChanged = true;
            if (e[1].equals("AndroidManifest.xml") && e[0].equals("Değişti")) manifest = true;
        }
        if (manifest) out.add(new String[]{"manifest", "", "AndroidManifest.xml", ApkEdit.xml(oldF, "AndroidManifest.xml"), ApkEdit.xml(newF, "AndroidManifest.xml")});
        if (dexChanged) {
            int flags = Ui.prefs(a).getInt("dexCmpFlags", Diff.IGNORE_DEBUG | Diff.IGNORE_OPT | Diff.IGNORE_REGS | Diff.IGNORE_NOP);
            Result r = dexResult(oldF, newF, flags);
            out.addAll(dexPatchItems((DexEdit) r.a, (DexEdit) r.b, r.items, ""));
        }
        return out;
    }

    private static boolean has(File apk, String name) throws IOException {
        try (ZipFile z = new ZipFile(apk)) { return z.getEntry(name) != null; }
    }

    private static String entryText(File apk, String name) throws IOException {
        try (ZipFile z = new ZipFile(apk)) {
            ZipEntry e = z.getEntry(name);
            if (e == null) return "";
            try (InputStream in = z.getInputStream(e)) { return new String(Engine.readUpTo(in, 8 * 1024 * 1024), StandardCharsets.UTF_8); }
        }
    }

    private static File entry(File apk, String name, File dir, String prefix) throws IOException {
        try (ZipFile z = new ZipFile(apk)) {
            ZipEntry e = z.getEntry(name);
            if (e == null) return null;
            File out = new File(dir, prefix + name.replace('/', '_'));
            try (InputStream in = z.getInputStream(e)) { Files.copy(in, out.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING); }
            return out;
        }
    }

    // ---- DEX birleştir / onar ----

    static File mergeDex(File first, File second, File outDir) throws Exception {
        DexBackedDexFile a = DexBackedDexFile.fromInputStream(null, new BufferedInputStream(new FileInputStream(first)));
        DexBackedDexFile b = DexBackedDexFile.fromInputStream(null, new BufferedInputStream(new FileInputStream(second)));
        DexPool pool = new DexPool(a.getOpcodes().api >= b.getOpcodes().api ? a.getOpcodes() : b.getOpcodes());
        Set<String> seen = new HashSet<>();
        int skipped = 0;
        for (ClassDef c : a.getClasses()) if (seen.add(c.getType())) pool.internClass(c);
        for (ClassDef c : b.getClasses()) { if (seen.add(c.getType())) pool.internClass(c); else skipped++; }
        File out = Engine.unique(outDir, first.getName().replaceAll("(?i)\\.dex$", "") + "_birlesik.dex");
        try {
            pool.writeTo(new FileDataStore(out));
        } catch (Exception e) {
            out.delete();
            throw new IOException("Birleştirilemedi (65536 metot/alan sınırı aşılmış olabilir): " + Ui.error(e));
        }
        if (skipped > 0) lastNote = skipped + " yinelenen sınıf ikinci dosyadan alınmadı";
        else lastNote = null;
        return out;
    }

    static String lastNote;

    /** Başlığı (sihirli sayı, boyut, SHA-1, Adler-32) düzeltir ve mümkünse dexlib2 ile baştan yazar. */
    static File repairDex(File in, File outDir) throws Exception {
        byte[] d = Files.readAllBytes(in.toPath());
        if (d.length < 0x70) throw new IOException("Dosya DEX başlığı için çok küçük");
        String ver = new String(d, 4, 3, StandardCharsets.US_ASCII);
        if (!ver.matches("0[3-4][0-9]")) ver = "035";
        byte[] magic = ("dex\n" + ver + "\0").getBytes(StandardCharsets.US_ASCII);
        System.arraycopy(magic, 0, d, 0, 8);
        putInt(d, 32, d.length);
        java.security.MessageDigest sha = java.security.MessageDigest.getInstance("SHA-1");
        sha.update(d, 32, d.length - 32);
        System.arraycopy(sha.digest(), 0, d, 12, 20);
        java.util.zip.Adler32 ad = new java.util.zip.Adler32();
        ad.update(d, 12, d.length - 12);
        putInt(d, 8, (int) ad.getValue());
        File out = Engine.unique(outDir, in.getName().replaceAll("(?i)\\.dex$", "") + "_onarildi.dex");
        try {
            DexBackedDexFile dex = new DexBackedDexFile((Opcodes) null, d);
            DexPool pool = new DexPool(dex.getOpcodes());
            for (ClassDef c : dex.getClasses()) pool.internClass(c);
            pool.writeTo(new FileDataStore(out));
            lastNote = "Başlık düzeltildi ve dex yeniden yazıldı (" + dex.getClasses().size() + " sınıf)";
        } catch (Throwable e) {
            Files.write(out.toPath(), d);
            lastNote = "Yalnız başlık düzeltildi; yeniden yazılamadı: " + Ui.error(e);
        }
        return out;
    }

    private static void putInt(byte[] d, int at, int v) {
        d[at] = (byte) v; d[at + 1] = (byte) (v >> 8); d[at + 2] = (byte) (v >> 16); d[at + 3] = (byte) (v >> 24);
    }
}
