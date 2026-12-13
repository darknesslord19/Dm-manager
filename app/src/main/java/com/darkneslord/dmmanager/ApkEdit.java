package com.darkneslord.dmmanager;

import com.reandroid.apk.ApkModule;
import com.reandroid.archive.ByteInputSource;
import com.reandroid.archive.InputSource;
import com.reandroid.arsc.chunk.TableBlock;
import com.reandroid.arsc.chunk.xml.AndroidManifestBlock;
import com.reandroid.arsc.chunk.xml.ResXmlDocument;
import com.reandroid.arsc.model.ResourceEntry;
import com.reandroid.arsc.value.Entry;
import com.reandroid.arsc.value.ResValue;
import com.reandroid.arsc.value.ValueType;
import com.reandroid.xml.XMLFactory;
import java.io.File;
import java.io.IOException;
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

    /** APK içindeki ikili bir XML dosyasını okunur metne çevirir. */
    static String xml(File apk, String entry) throws Exception {
        try (ApkModule m = ApkModule.loadApkFile(apk)) {
            m.getTableBlock();
            ResXmlDocument d = m.loadResXmlDocument(entry);
            return d.serializeToXml();
        }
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

    private static void write(ApkModule m, File out) throws IOException {
        File tmp = File.createTempFile("duzenle", ".tmp", out.getParentFile());
        try {
            m.writeApk(tmp);
            if (!tmp.renameTo(out)) throw new IOException("Çıktı yazılamadı");
        } finally {
            tmp.delete();
        }
    }

    static File target(File apk) throws IOException {
        return Engine.unique(apk.getParentFile(), apk.getName().replaceAll("(?i)\\.apk$", "") + "_mod.apk");
    }
}
