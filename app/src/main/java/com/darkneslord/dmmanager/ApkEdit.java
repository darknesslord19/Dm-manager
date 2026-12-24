package com.darkneslord.dmmanager;

import com.reandroid.apk.ApkModule;
import com.reandroid.archive.ByteInputSource;
import com.reandroid.archive.InputSource;
import com.reandroid.arsc.chunk.PackageBlock;
import com.reandroid.arsc.chunk.TableBlock;
import com.reandroid.arsc.chunk.xml.ResXmlAttribute;
import com.reandroid.arsc.chunk.xml.ResXmlElement;
import com.reandroid.arsc.chunk.xml.AndroidManifestBlock;
import com.reandroid.arsc.chunk.xml.ResXmlDocument;
import com.reandroid.arsc.model.ResourceEntry;
import com.reandroid.arsc.value.Entry;
import com.reandroid.arsc.value.ResValue;
import com.reandroid.arsc.value.ValueType;
import com.reandroid.xml.XMLFactory;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.util.*;

/** Manifest, ikili XML ve resources.arsc okuma/yazma (ARSCLib). Kaynak APK'ya dokunulmaz. */
final class ApkEdit {
    private ApkEdit() { }

    private static final String MANIFEST = "AndroidManifest.xml", TABLE = "resources.arsc";

    static final class Text {
        int id;
        String name, value, changed;
    }

    static String manifest(File apk) throws Exception {
        try (ApkModule m = ApkModule.loadApkFile(apk)) {
            m.getTableBlock();
            AndroidManifestBlock manifest = m.getAndroidManifest();
            if (manifest == null) throw new IOException("Manifest bulunamadı");
            return manifest.serializeToXml();
        }
    }

    /** Manifest'ten tek bir uses-permission'ı kaldırır; APK'yı yerinde günceller (.bak yedekli). */
    static File removePermission(File apk, String perm) throws Exception {
        String xml = manifest(apk);
        String out = stripPermission(xml, perm);
        if (out.equals(xml)) throw new IOException("İzin manifestte bulunamadı");
        return inPlace(apk, tmp -> saveManifest(apk, out, tmp));
    }

    /** Manifest'ten bir bileşeni (activity/service/receiver/provider) ada göre kaldırır; APK yerinde güncellenir. */
    static File removeComponent(File apk, String kind, String fullName) throws Exception {
        String xml = manifest(apk);
        String pkg = pkgOf(xml);
        java.util.LinkedHashSet<String> cands = new java.util.LinkedHashSet<>();
        cands.add(fullName);
        if (pkg != null && fullName.startsWith(pkg + ".")) cands.add(fullName.substring(pkg.length()));
        String out = xml;
        for (String nm : cands) {
            String q = java.util.regex.Pattern.quote(nm);
            String self = "(?s)[ \\t]*<" + kind + "\\b[^>]*android:name=\"" + q + "\"[^>]*/>[ \\t]*\\r?\\n?";
            String t1 = out.replaceAll(self, "");
            if (!t1.equals(out)) { out = t1; break; }
            String pair = "(?s)[ \\t]*<" + kind + "\\b[^>]*android:name=\"" + q + "\"[^>]*>.*?</" + kind + ">[ \\t]*\\r?\\n?";
            String t2 = out.replaceAll(pair, "");
            if (!t2.equals(out)) { out = t2; break; }
        }
        if (out.equals(xml)) throw new IOException("Bileşen manifestte bulunamadı");
        final String fout = out;
        return inPlace(apk, tmp -> saveManifest(apk, fout, tmp));
    }

    private static String pkgOf(String xml) {
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("<manifest\\b[^>]*\\bpackage=\"([^\"]+)\"").matcher(xml);
        return m.find() ? m.group(1) : null;
    }

    private static String stripPermission(String xml, String perm) {
        String q = java.util.regex.Pattern.quote(perm);
        String self = "(?s)[ \\t]*<uses-permission\\b[^>]*android:name=\"" + q + "\"[^>]*/>[ \\t]*\\r?\\n?";
        String out = xml.replaceAll(self, "");
        if (!out.equals(xml)) return out;
        String pair = "(?s)[ \\t]*<uses-permission\\b[^>]*android:name=\"" + q + "\"[^>]*>.*?</uses-permission>[ \\t]*\\r?\\n?";
        return xml.replaceAll(pair, "");
    }

    static void saveManifest(File apk, String xml, File out) throws Exception {
        try (ApkModule m = ApkModule.loadApkFile(apk)) {
            m.getTableBlock();
            AndroidManifestBlock old = m.getAndroidManifest();
            if (old == null) throw new IOException("Manifest bulunamadı");
            AndroidManifestBlock manifest = new AndroidManifestBlock();
            manifest.setApkFile(m);
            manifest.setPackageBlock(old.getPackageBlock());
            manifest.parse(XMLFactory.newPullParser(xml));
            manifest.refreshFull();
            replace(m, MANIFEST, manifest.getBytes());
            write(m, out);
        }
    }

    /** APK içindeki herhangi bir ikili XML girdisini (metinden) yeniden derleyip yeni APK'ya yazar.
     *  Tüm tabloyu yeniden serileştirmez (ağır modlu APK'larda çökmesin): sadece o girdiyi ham zip kopyasıyla değiştirir. */
    static void saveXml(File apk, String entry, String xml, File out) throws Exception {
        byte[] bytes;
        try (ApkModule m = ApkModule.loadApkFile(apk)) {
            TableBlock table = m.getTableBlock();
            PackageBlock pkg = table == null ? null : mainPackage(table);
            bytes = entry.equals(MANIFEST)
                    ? compileManifest(m, m.getAndroidManifest().getPackageBlock(), xml)
                    : compileXml(m, pkg, xml);
        }
        replaceRaw(apk, entry, bytes, out);
    }

    /** Tek bir zip girdisini değiştirir; diğerleri yeniden yazılır ama içerik aynı kalır. Android'de zipfs yok, elle kopya. */
    static void replaceRaw(File apk, String entry, byte[] data, File out) throws Exception {
        byte[] buf = new byte[65536];
        try (java.util.zip.ZipFile zin = new java.util.zip.ZipFile(apk);
             java.util.zip.ZipOutputStream zout = new java.util.zip.ZipOutputStream(
                     new java.io.BufferedOutputStream(new java.io.FileOutputStream(out)))) {
            Set<String> seen = new HashSet<>();
            Enumeration<? extends java.util.zip.ZipEntry> en = zin.entries();
            while (en.hasMoreElements()) {
                java.util.zip.ZipEntry e = en.nextElement();
                if (!seen.add(e.getName())) continue;
                copyEntry(zin, zout, e, e.getName(), e.getName().equals(entry) ? data : null, buf);
            }
        }
        verifyZip(out);
    }

    /** Arşiv/APK içindeki bir girdiyi yeniden adlandırır (elle kopya). */
    static void renameEntry(File apk, String oldEntry, String newEntry, File out) throws Exception {
        byte[] buf = new byte[65536];
        try (java.util.zip.ZipFile zin = new java.util.zip.ZipFile(apk);
             java.util.zip.ZipOutputStream zout = new java.util.zip.ZipOutputStream(
                     new java.io.BufferedOutputStream(new java.io.FileOutputStream(out)))) {
            Set<String> seen = new HashSet<>();
            Enumeration<? extends java.util.zip.ZipEntry> en = zin.entries();
            while (en.hasMoreElements()) {
                java.util.zip.ZipEntry e = en.nextElement();
                String name = e.getName().equals(oldEntry) ? newEntry : e.getName();
                if (!seen.add(name)) continue;
                copyEntry(zin, zout, e, name, null, buf);
            }
        }
        verifyZip(out);
    }

    /** Bir girdiyi çıktıya yazar; replacement!=null ise içerik onunla değiştirilir. STORED girdiler STORED kalır. */
    private static void copyEntry(java.util.zip.ZipFile zin, java.util.zip.ZipOutputStream zout,
                                  java.util.zip.ZipEntry e, String name, byte[] replacement, byte[] buf) throws IOException {
        boolean stored = e.getMethod() == java.util.zip.ZipEntry.STORED;
        java.util.zip.ZipEntry ne = new java.util.zip.ZipEntry(name);
        ne.setMethod(stored ? java.util.zip.ZipEntry.STORED : java.util.zip.ZipEntry.DEFLATED);
        if (e.getTime() >= 0) ne.setTime(e.getTime());
        if (replacement != null) {
            if (stored) {
                java.util.zip.CRC32 c = new java.util.zip.CRC32();
                c.update(replacement);
                ne.setSize(replacement.length);
                ne.setCompressedSize(replacement.length);
                ne.setCrc(c.getValue());
            }
            zout.putNextEntry(ne);
            zout.write(replacement);
        } else {
            if (stored) {
                ne.setSize(e.getSize());
                ne.setCompressedSize(e.getSize());
                ne.setCrc(e.getCrc());
            }
            zout.putNextEntry(ne);
            if (!e.isDirectory()) try (InputStream in = zin.getInputStream(e)) {
                for (int n; (n = in.read(buf)) > 0; ) zout.write(buf, 0, n);
            }
        }
        zout.closeEntry();
    }

    private static void verifyZip(File f) throws IOException {
        try (java.util.zip.ZipFile z = new java.util.zip.ZipFile(f)) {
            if (z.size() <= 0) throw new IOException("Çıktı arşivi boş");
        }
    }

    /** Tek girdiyi ham kopyayla değiştirip APK'yı yerinde günceller (yeni dosya döner = aynı yol). */
    static File replaceInPlace(File apk, String entry, byte[] data) throws Exception {
        return inPlace(apk, tmp -> replaceRaw(apk, entry, data, tmp));
    }

    /** APK içindeki ikili bir XML dosyasını okunur metne çevirir. */
    static String xml(File apk, String entry) throws Exception {
        try (ApkModule m = ApkModule.loadApkFile(apk)) {
            m.getTableBlock();
            ResXmlDocument d = m.loadResXmlDocument(entry);
            return d.serializeToXml();
        }
    }

    /** Metni içeren ikili XML girdileri. */
    static List<String> searchXml(File apk, String query) throws Exception {
        String q = query.toLowerCase(Locale.ROOT);
        List<String> names = new ArrayList<>(), hits = new ArrayList<>();
        try (java.util.zip.ZipFile z = new java.util.zip.ZipFile(apk)) {
            z.stream().map(java.util.zip.ZipEntry::getName)
                    .filter(n -> n.equals(MANIFEST) || (n.startsWith("res/") && n.endsWith(".xml"))).forEach(names::add);
        }
        try (ApkModule m = ApkModule.loadApkFile(apk)) {
            m.getTableBlock();
            for (String n : names) {
                try {
                    String x = n.equals(MANIFEST) ? m.getAndroidManifest().serializeToXml() : m.loadResXmlDocument(n).serializeToXml();
                    if (x.toLowerCase(Locale.ROOT).contains(q)) hits.add(n);
                } catch (Exception ignored) { } // ikili olmayan XML
            }
        }
        return hits;
    }

    static List<Text> strings(File apk) throws Exception {
        try (ApkModule m = ApkModule.loadApkFile(apk)) {
            TableBlock table = m.getTableBlock();
            if (table == null) throw new IOException("resources.arsc yok");
            List<Text> r = new ArrayList<>();
            for (Iterator<ResourceEntry> i = table.getLocalResources("string"); i.hasNext(); ) {
                ResourceEntry re = i.next();
                ResValue v = value(re);
                if (v == null) continue;
                Text t = new Text();
                t.id = re.getResourceId();
                t.name = re.getName();
                t.value = v.getValueAsString();
                r.add(t);
            }
            return r;
        }
    }

    /** Varsayılan dildeki düz metin değeri; yoksa null. */
    private static ResValue value(ResourceEntry re) {
        Entry e = re.get();
        if (e == null) return null;
        ResValue v = e.getResValue();
        return v != null && v.getValueType() == ValueType.STRING ? v : null;
    }

    static void saveStrings(File apk, Map<Integer, String> changes, File out) throws Exception {
        try (ApkModule m = ApkModule.loadApkFile(apk)) {
            TableBlock table = m.getTableBlock();
            if (table == null) throw new IOException("resources.arsc yok");
            for (Iterator<ResourceEntry> i = table.getLocalResources("string"); i.hasNext(); ) {
                ResourceEntry re = i.next();
                String s = changes.get(re.getResourceId());
                ResValue v = s == null ? null : value(re);
                if (v != null) v.setValueAsString(s);
            }
            table.refresh();
            replace(m, TABLE, table.getBytes());
            write(m, out);
        }
    }

    /** Açık modülün bellekteki kaynak tablosunu yeni APK'ya yazar. */
    static void saveTable(ApkModule m, File out) throws IOException {
        replace(m, TABLE, m.getTableBlock().getBytes());
        write(m, out);
    }

    /** Verilen girdileri (classes.dex gibi) değiştirip yeni APK yazar. */
    static void saveEntries(File apk, Map<String, byte[]> entries, File out) throws Exception {
        try (ApkModule m = ApkModule.loadApkFile(apk)) {
            for (Map.Entry<String, byte[]> e : entries.entrySet()) replace(m, e.getKey(), e.getValue());
            write(m, out);
        }
    }

    /** Girdiyi, sıkıştırma yöntemini ve sırasını koruyarak değiştirir. */
    private static void replace(ApkModule m, String name, byte[] data) {
        InputSource old = m.getInputSource(name);
        ByteInputSource source = new ByteInputSource(data, name);
        if (old != null) {
            source.setMethod(old.getMethod());
            source.setSort(old.getSort());
        }
        m.add(source);
    }

    /** Split APK'ları (base + config.*) tek universal APK'da birleştirir. Çıktı imzalanmalı. */
    static void mergeSplits(java.util.List<File> apks, File out) throws Exception {
        File base = apks.get(0);
        for (File f : apks) if (f.getName().equalsIgnoreCase("base.apk")) { base = f; break; }
        try (ApkModule m = ApkModule.loadApkFile(base)) {
            byte[] buf = new byte[65536];
            for (File f : apks) {
                if (f.equals(base)) continue;
                try (java.util.zip.ZipFile z = new java.util.zip.ZipFile(f)) {
                    Enumeration<? extends java.util.zip.ZipEntry> en = z.entries();
                    while (en.hasMoreElements()) {
                        java.util.zip.ZipEntry e = en.nextElement();
                        if (e.isDirectory()) continue;
                        String name = e.getName();
                        if (name.equals(MANIFEST) || name.equals(TABLE) || name.startsWith("META-INF/")) continue;
                        if (m.getInputSource(name) != null) continue;
                        java.io.ByteArrayOutputStream bos = new java.io.ByteArrayOutputStream();
                        try (java.io.InputStream in = z.getInputStream(e)) {
                            int n;
                            while ((n = in.read(buf)) > 0) bos.write(buf, 0, n);
                        }
                        m.add(new ByteInputSource(bos.toByteArray(), name));
                    }
                }
            }
            write(m, out);
        }
    }

    /** 0: ham açılmış APK (binary manifest) — derlenebilir; 1: manifest yok; 2: apktool kaynak projesi (text xml). */
    static int projectKind(File dir) {
        File mf = new File(dir, "AndroidManifest.xml");
        if (!mf.isFile()) return 1;
        try (java.io.InputStream in = new java.io.FileInputStream(mf)) {
            int b = in.read();
            while (b == 0xEF || b == 0xBB || b == 0xBF || b == ' ' || b == '\n' || b == '\r' || b == '\t') b = in.read();
            if (b == '<') return 2;
        } catch (Exception e) { return 1; }
        return 0;
    }

    /** Ham açılmış APK klasöründen (smali klasörleri + binary kaynaklar) APK derler. Çıktı imzalanmalı. */
    static void buildProject(File dir, int api, File out) throws Exception {
        java.util.TreeMap<String, File> smali = new java.util.TreeMap<>();
        File[] kids = dir.listFiles();
        if (kids != null) for (File k : kids) {
            if (!k.isDirectory()) continue;
            if (k.getName().equals("smali")) smali.put("classes.dex", k);
            else if (k.getName().matches("smali_classes\\d+"))
                smali.put("classes" + k.getName().substring("smali_classes".length()) + ".dex", k);
        }
        File work = new File(dir.getParentFile(), "." + dir.getName() + ".build");
        deleteDir(work);
        work.mkdirs();
        try {
            java.util.Map<String, File> dexes = new java.util.LinkedHashMap<>();
            for (java.util.Map.Entry<String, File> e : smali.entrySet()) {
                File dex = new File(work, e.getKey());
                com.android.tools.smali.smali.SmaliOptions o = new com.android.tools.smali.smali.SmaliOptions();
                o.apiLevel = api;
                o.outputDexFile = dex.getPath();
                o.jobs = 1;
                if (!com.android.tools.smali.smali.Smali.assemble(o, e.getValue().getPath()))
                    throw new IOException(e.getValue().getName() + " derlenemedi (smali hatası)");
                dexes.put(e.getKey(), dex);
            }
            File raw = new File(work, "raw.zip");
            zipProject(dir, raw);
            try (ApkModule m = ApkModule.loadApkFile(raw)) {
                for (java.util.Map.Entry<String, File> e : dexes.entrySet())
                    m.add(new ByteInputSource(java.nio.file.Files.readAllBytes(e.getValue().toPath()), e.getKey()));
                write(m, out);
            }
        } finally {
            deleteDir(work);
        }
    }

    private static void zipProject(File dir, File out) throws IOException {
        try (java.util.zip.ZipOutputStream z = new java.util.zip.ZipOutputStream(
                new java.io.BufferedOutputStream(new java.io.FileOutputStream(out)))) {
            addTree(dir, dir, z, new byte[65536]);
        }
    }

    private static void addTree(File root, File f, java.util.zip.ZipOutputStream z, byte[] buf) throws IOException {
        File[] kids = f.listFiles();
        if (kids == null) return;
        for (File k : kids) {
            String rel = root.toURI().relativize(k.toURI()).getPath();
            if (k.isDirectory()) {
                String top = rel.split("/")[0];
                if (top.equals("smali") || top.matches("smali_classes\\d+") || top.equals("original")
                        || top.equals("build") || top.equals("META-INF")) continue;
                addTree(root, k, z, buf);
            } else {
                if (rel.equals("apktool.yml") || rel.startsWith("META-INF/") || rel.matches("classes\\d*\\.dex")) continue;
                z.putNextEntry(new java.util.zip.ZipEntry(rel));
                try (java.io.InputStream in = new java.io.FileInputStream(k)) {
                    int n;
                    while ((n = in.read(buf)) > 0) z.write(buf, 0, n);
                }
                z.closeEntry();
            }
        }
    }

    private static void deleteDir(File d) {
        File[] kids = d.listFiles();
        if (kids != null) for (File k : kids) { if (k.isDirectory()) deleteDir(k); else k.delete(); }
        d.delete();
    }

    private static void write(ApkModule m, File out) throws IOException {
        File tmp = File.createTempFile("duzenle", ".tmp", out.getParentFile());
        try {
            m.writeApk(tmp);
            if (!tmp.renameTo(out)) throw new IOException("Çıktı yazılamadı");
        } finally {
            tmp.delete();
        }
    }

    /** APK'nın ana (genellikle 0x7f) kaynak paketi. */
    private static PackageBlock mainPackage(TableBlock table) {
        PackageBlock target = null;
        for (PackageBlock p : table.listPackages()) if (target == null || p.getId() == 0x7f) target = p;
        return target;
    }

    /** Taze bir ikili XML belgesi derler (var olanın üzerine yazılmaz, bağlam için paket verilir). */
    private static byte[] compileXml(ApkModule m, PackageBlock pkg, String xmlText) throws Exception {
        ResXmlDocument doc = new ResXmlDocument();
        doc.setApkFile(m);
        if (pkg != null) doc.setPackageBlock(pkg);
        doc.parse(XMLFactory.newPullParser(xmlText));
        doc.refreshFull();
        return doc.getBytes();
    }

    /**
     * Manifest ve res/*.xml (ikili) dosyalarında düz metin arama/değiştirme.
     * Eşleşme olursa değiştirilen dosya sayısını döner ve APK'yı out'a yazar; yoksa hiçbir şey yazmaz.
     */
    static int batchReplaceXml(File apk, String find, String to, File out) throws Exception {
        List<String> names = new ArrayList<>();
        try (java.util.zip.ZipFile z = new java.util.zip.ZipFile(apk)) {
            z.stream().map(java.util.zip.ZipEntry::getName)
                    .filter(n -> n.equals(MANIFEST) || (n.startsWith("res/") && n.endsWith(".xml"))).forEach(names::add);
        }
        int count = 0;
        try (ApkModule m = ApkModule.loadApkFile(apk)) {
            TableBlock table = m.getTableBlock();
            PackageBlock pkg = table == null ? null : mainPackage(table);
            for (String n : names) {
                String text;
                try {
                    text = n.equals(MANIFEST) ? m.getAndroidManifest().serializeToXml() : m.loadResXmlDocument(n).serializeToXml();
                } catch (Exception skip) { continue; } // ikili XML değil
                if (!text.contains(find)) continue;
                String now = text.replace(find, to);
                byte[] bytes = n.equals(MANIFEST) ? compileManifest(m, m.getAndroidManifest().getPackageBlock(), now) : compileXml(m, pkg, now);
                replace(m, n, bytes);
                count++;
            }
            if (count > 0) write(m, out);
        }
        return count;
    }

    private static byte[] compileManifest(ApkModule m, PackageBlock pkg, String xml) throws Exception {
        AndroidManifestBlock manifest = new AndroidManifestBlock();
        manifest.setApkFile(m);
        manifest.setPackageBlock(pkg);
        manifest.parse(XMLFactory.newPullParser(xml));
        manifest.refreshFull();
        return manifest.getBytes();
    }

    /**
     * Manifest'e bir FileProvider <provider> bloğu ve içerik yolları için yeni bir xml kaynağı ekler.
     * Hedef APK'da androidx.core.content.FileProvider sınıfı yoksa çalışma anında etkisizdir.
     */
    static void addProvider(File apk, File out) throws Exception {
        try (ApkModule m = ApkModule.loadApkFile(apk)) {
            TableBlock table = m.getTableBlock();
            AndroidManifestBlock manifest = m.getAndroidManifest();
            if (manifest == null) throw new IOException("Manifest bulunamadı");
            if (table == null) throw new IOException("resources.arsc yok");
            String pkgName = manifest.getPackageName();
            String authority = pkgName + ".dmpaths";
            String manifestXml = manifest.serializeToXml();
            if (manifestXml.contains(authority)) throw new IOException("Zaten eklenmiş");
            PackageBlock target = mainPackage(table);
            if (target == null) throw new IOException("Kaynak paketi yok");
            com.reandroid.arsc.value.Entry entry = target.getOrCreate("", "xml", "dm_paths");
            entry.setValueAsString("res/dm_paths.xml");
            String pathsXml = "<?xml version=\"1.0\" encoding=\"utf-8\"?>\n"
                    + "<paths xmlns:android=\"http://schemas.android.com/apk/res/android\">\n"
                    + "    <external-path name=\"dm\" path=\".\" />\n"
                    + "    <files-path name=\"dm_files\" path=\".\" />\n"
                    + "    <cache-path name=\"dm_cache\" path=\".\" />\n"
                    + "</paths>\n";
            m.add(new ByteInputSource(compileXml(m, target, pathsXml), "res/dm_paths.xml"));
            String providerXml = "    <provider\n"
                    + "        android:name=\"androidx.core.content.FileProvider\"\n"
                    + "        android:authorities=\"" + authority + "\"\n"
                    + "        android:exported=\"false\"\n"
                    + "        android:grantUriPermissions=\"true\">\n"
                    + "        <meta-data\n"
                    + "            android:name=\"android.support.FILE_PROVIDER_PATHS\"\n"
                    + "            android:resource=\"@xml/dm_paths\" />\n"
                    + "    </provider>\n";
            String newManifest = manifestXml.replaceFirst("(?s)</application>", java.util.regex.Matcher.quoteReplacement(providerXml) + "</application>");
            if (newManifest.equals(manifestXml)) throw new IOException("<application> etiketi bulunamadı");
            replace(m, MANIFEST, compileManifest(m, manifest.getPackageBlock(), newManifest));
            table.refresh();
            replace(m, TABLE, table.getBytes());
            write(m, out);
        }
    }

    /** assets/ altındaki .htm(l) dosyaları. */
    static List<String> htmlAssets(File apk) throws IOException {
        List<String> r = new ArrayList<>();
        try (java.util.zip.ZipFile z = new java.util.zip.ZipFile(apk)) {
            z.stream().map(java.util.zip.ZipEntry::getName)
                    .filter(n -> n.startsWith("assets/") && n.toLowerCase(Locale.ROOT).matches(".*\\.html?"))
                    .forEach(r::add);
        }
        return r;
    }

    /** Bir assets girdisini AES/CBC/PKCS5Padding ile şifreler; IV baytların başına eklenir. */
    static void encryptAsset(File apk, String entry, byte[] key, byte[] iv, File out) throws Exception {
        byte[] data;
        try (java.util.zip.ZipFile z = new java.util.zip.ZipFile(apk); InputStream in = z.getInputStream(z.getEntry(entry))) {
            data = Engine.readUpTo(in, 64 << 20);
        }
        javax.crypto.Cipher c = javax.crypto.Cipher.getInstance("AES/CBC/PKCS5Padding");
        c.init(javax.crypto.Cipher.ENCRYPT_MODE, new javax.crypto.spec.SecretKeySpec(key, "AES"), new javax.crypto.spec.IvParameterSpec(iv));
        byte[] enc = c.doFinal(data);
        byte[] whole = new byte[iv.length + enc.length];
        System.arraycopy(iv, 0, whole, 0, iv.length);
        System.arraycopy(enc, 0, whole, iv.length, enc.length);
        try (ApkModule m = ApkModule.loadApkFile(apk)) {
            replace(m, entry, whole);
            write(m, out);
        }
    }

    static final class Quick {
        /** null olan alanlar değiştirilmez. */
        String label, packageName, versionName;
        Integer versionCode, minSdk, targetSdk, installLocation;
        /** Yeni uygulama simgesi (PNG). */
        byte[] icon;
    }

    static void quickEdit(File apk, Quick q, File out) throws Exception {
        try (ApkModule m = ApkModule.loadApkFile(apk)) {
            TableBlock table = m.getTableBlock();
            AndroidManifestBlock manifest = m.getAndroidManifest();
            if (manifest == null) throw new IOException("Manifest bulunamadı");
            ResXmlElement root = manifest.getManifestElement();
            if (q.versionCode != null) manifest.setVersionCode(q.versionCode);
            if (q.versionName != null) manifest.setVersionName(q.versionName);
            if (q.minSdk != null) manifest.setMinSdkVersion(q.minSdk);
            if (q.targetSdk != null) manifest.setTargetSdkVersion(q.targetSdk);
            if (q.installLocation != null)
                root.getOrCreateAndroidAttribute("installLocation", android.R.attr.installLocation)
                        .setTypeAndData(ValueType.DEC, q.installLocation);
            if (q.label != null) {
                manifest.setApplicationLabel(q.label);
                // Başlatıcıdaki ad etkinliğin kendi etiketinden gelebilir.
                for (ResXmlElement a : manifest.listActivities()) {
                    ResXmlAttribute label = a.searchAttributeByResourceId(android.R.attr.label);
                    if (label != null && launcher(a)) label.setValueAsString(q.label);
                }
            }
            if (q.icon != null) setIcon(m, table, manifest, root, q.icon);
            String old = manifest.getPackageName();
            boolean renamed = q.packageName != null && !q.packageName.equals(old);
            if (renamed) rename(manifest, root, old, q.packageName);
            manifest.refreshFull();
            replace(m, MANIFEST, manifest.getBytes());
            if (table != null && (renamed || q.icon != null)) {
                boolean changed = q.icon != null;
                if (renamed) for (PackageBlock p : table.listPackages())
                    if (old.equals(p.getName())) { p.setName(q.packageName); changed = true; }
                if (changed) {
                    table.refresh();
                    replace(m, TABLE, table.getBytes());
                }
            }
            write(m, out);
        }
    }

    /**
     * Yeni bir çizim kaynağı ekleyip uygulama ve başlatıcı etkinliği simgelerini ona bağlar.
     * Eski simgenin yoğunluk ve uyarlanabilir sürümlerine dokunulmaz.
     */
    private static void setIcon(ApkModule m, TableBlock table, AndroidManifestBlock manifest, ResXmlElement root, byte[] png) throws IOException {
        if (table == null) throw new IOException("resources.arsc yok, simge değiştirilemez");
        PackageBlock target = null;
        for (PackageBlock p : table.listPackages()) if (target == null || p.getId() == 0x7f) target = p;
        if (target == null) throw new IOException("Kaynak paketi yok");
        com.reandroid.arsc.value.Entry entry = target.getOrCreate("xxxhdpi", "drawable", "dm_icon");
        entry.setValueAsString("res/dm_icon.png");
        m.add(new ByteInputSource(png, "res/dm_icon.png"));
        int id = entry.getResourceId();
        List<ResXmlElement> wanted = new ArrayList<>();
        for (Iterator<ResXmlAttribute> i = root.recursiveAttributes(); i.hasNext(); ) {
            ResXmlElement e = i.next().getParentElement();
            String tag = e.getName();
            if ((tag.equals("application") || (tag.startsWith("activity") && launcher(e))) && !wanted.contains(e)) wanted.add(e);
        }
        for (ResXmlElement e : wanted) {
            boolean app = e.getName().equals("application");
            if (app || e.searchAttributeByResourceId(android.R.attr.icon) != null)
                e.getOrCreateAndroidAttribute("icon", android.R.attr.icon).setTypeAndData(ValueType.REFERENCE, id);
            if (e.searchAttributeByResourceId(android.R.attr.roundIcon) != null)
                e.getOrCreateAndroidAttribute("roundIcon", android.R.attr.roundIcon).setTypeAndData(ValueType.REFERENCE, id);
        }
    }

    private static boolean launcher(ResXmlElement activity) {
        for (Iterator<ResXmlAttribute> i = activity.recursiveAttributes(); i.hasNext(); )
            if ("android.intent.category.LAUNCHER".equals(i.next().getValueAsString())) return true;
        return false;
    }

    /**
     * Paket adını değiştirir; kod aynı kaldığı için göreli sınıf adları tam ada çevrilir,
     * başka uygulamayla çakışacak izin ve sağlayıcı adları da yeni pakete taşınır.
     */
    private static void rename(AndroidManifestBlock manifest, ResXmlElement root, String old, String now) {
        Set<String> declared = new HashSet<>();
        List<ResXmlAttribute> all = new ArrayList<>();
        for (Iterator<ResXmlAttribute> i = root.recursiveAttributes(); i.hasNext(); ) all.add(i.next());
        for (ResXmlAttribute a : all) {
            String tag = a.getParentElement().getName(), value = a.getValueAsString();
            if (value != null && "name".equals(a.getName()) && tag.startsWith("permission") && value.startsWith(old + "."))
                declared.add(value);
        }
        for (ResXmlAttribute a : all) {
            if (a.getValueType() != ValueType.STRING) continue;
            String tag = a.getParentElement().getName(), name = a.getName(), value = a.getValueAsString();
            if (value == null || value.isEmpty()) continue;
            boolean component = tag.equals("application") || tag.startsWith("activity") || tag.equals("service")
                    || tag.equals("receiver") || tag.equals("provider") || tag.equals("instrumentation");
            if (declared.contains(value)) a.setValueAsString(now + value.substring(old.length()));
            else if (component && (name.equals("name") || name.equals("targetActivity") || name.equals("backupAgent")
                    || name.equals("manageSpaceActivity") || name.equals("parentActivityName") || name.equals("appComponentFactory"))) {
                if (value.startsWith(".")) a.setValueAsString(old + value);
                else if (value.indexOf('.') < 0) a.setValueAsString(old + "." + value);
            } else if (tag.equals("provider") && name.equals("authorities")) {
                StringBuilder b = new StringBuilder();
                for (String s : value.split(";")) {
                    if (b.length() > 0) b.append(';');
                    b.append(s.equals(old) || s.startsWith(old + ".") ? now + s.substring(old.length()) : now + "." + s);
                }
                a.setValueAsString(b.toString());
            } else if ((name.equals("process") || name.equals("taskAffinity")) && value.startsWith(old))
                a.setValueAsString(now + value.substring(old.length()));
        }
        manifest.setPackageName(now);
    }

    interface Writer { void write(File out) throws Exception; }

    /**
     * Değişikliği APK'nın kendisine yazar: önce geçici dosyaya, sonra yerine taşır.
     * Bir önceki hali "ad.apk.bak" olarak kalır.
     */
    static File inPlace(File apk, Writer writer) throws Exception {
        File tmp = Engine.unique(apk.getParentFile(), "." + apk.getName() + ".yeni");
        try {
            writer.write(tmp);
            java.nio.file.Files.move(apk.toPath(), new File(apk.getPath() + ".bak").toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            java.nio.file.Files.move(tmp.toPath(), apk.toPath());
        } finally {
            if (tmp.exists()) tmp.delete();
        }
        return apk;
    }

    static File target(File apk) throws IOException {
        return Engine.unique(apk.getParentFile(), apk.getName().replaceAll("(?i)\\.apk$", "") + "_mod.apk");
    }
}
