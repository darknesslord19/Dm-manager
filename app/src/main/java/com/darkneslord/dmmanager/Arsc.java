package com.darkneslord.dmmanager;

import com.reandroid.apk.ApkModule;
import com.reandroid.arsc.chunk.PackageBlock;
import com.reandroid.arsc.chunk.TableBlock;
import com.reandroid.arsc.item.StringItem;
import com.reandroid.arsc.model.ResourceEntry;
import com.reandroid.arsc.value.Entry;
import com.reandroid.arsc.value.ResValue;
import com.reandroid.arsc.value.ValueType;
import java.io.File;
import java.io.IOException;
import java.util.*;

/** Açık bir resources.arsc: kaynak ağacı, değerler, dize havuzu, diller. */
final class Arsc implements AutoCloseable {
    private final ApkModule module;
    final TableBlock table;
    final File apk;
    boolean changed;
    private Map<String, Map<String, List<ResourceEntry>>> tree;

    /** Bir kaynağın tek yapılandırmadaki (dil, ekran...) değeri. */
    static final class Value {
        ResourceEntry resource;
        Entry entry;
        String qualifiers, text;
        /** Karmaşık (style, array, plurals) değerler burada değiştirilmez. */
        boolean editable;
    }

    Arsc(File apk) throws Exception {
        this.apk = apk;
        module = ApkModule.loadApkFile(apk);
        table = module.getTableBlock();
        if (table == null) {
            module.close();
            throw new IOException("resources.arsc yok");
        }
    }

    @Override public void close() {
        try { module.close(); } catch (IOException ignored) { }
    }

    static String hex(int id) { return String.format(Locale.US, "%08X", id); }

    List<PackageBlock> packages() {
        List<PackageBlock> r = new ArrayList<>();
        for (PackageBlock p : table.listPackages()) r.add(p);
        return r;
    }

    /** "paket" -> tür adı -> kaynaklar (türler kimlik sırasında). */
    Map<String, List<ResourceEntry>> types(PackageBlock p) {
        if (tree == null) tree = new HashMap<>();
        String key = p.getName() + '#' + p.getId();
        Map<String, List<ResourceEntry>> r = tree.get(key);
        if (r != null) return r;
        List<ResourceEntry> all = new ArrayList<>();
        for (Iterator<ResourceEntry> i = p.getResources(); i.hasNext(); ) {
            ResourceEntry re = i.next();
            if (re.getType() != null && re.getName() != null) all.add(re);
        }
        all.sort(Comparator.comparingInt(ResourceEntry::getResourceId));
        r = new LinkedHashMap<>();
        for (ResourceEntry re : all) r.computeIfAbsent(re.getType(), x -> new ArrayList<>()).add(re);
        tree.put(key, r);
        return r;
    }

    List<ResourceEntry> all() {
        List<ResourceEntry> r = new ArrayList<>();
        for (PackageBlock p : packages()) for (List<ResourceEntry> l : types(p).values()) r.addAll(l);
        return r;
    }

    ResourceEntry byId(int id) {
        for (ResourceEntry re : all()) if (re.getResourceId() == id) return re;
        return null;
    }

    static List<Value> values(ResourceEntry re) {
        List<Value> r = new ArrayList<>();
        for (Iterator<Entry> i = re.iterator(true); i.hasNext(); ) {
            Entry e = i.next();
            Value v = new Value();
            v.resource = re;
            v.entry = e;
            v.qualifiers = e.getResConfig().getQualifiers();
            ResValue raw = e.getResValue();
            if (raw == null) v.text = "{ " + re.getType() + " }";
            else {
                v.editable = true;
                String s = raw.getValueType() == ValueType.STRING ? raw.getValueAsString() : raw.decodeValue();
                v.text = s == null ? String.format(Locale.US, "0x%08X", raw.getData()) : s;
            }
            r.add(v);
        }
        return r;
    }

    /** Tür korunur: metin metin kalır; sayı, renk, mantıksal ve başvurular ham değer olarak okunur. */
    void set(Value v, String text) throws Exception {
        ResValue raw = v.entry.getResValue();
        ValueType type = raw.getValueType();
        String t = text.trim();
        if (type == ValueType.STRING) raw.setValueAsString(text);
        else if (t.equals("true") || t.equals("false")) raw.setValueAsBoolean(t.equals("true"));
        else if (t.startsWith("#")) {
            String h = t.substring(1);
            long n = Long.parseLong(h, 16);
            if (h.length() == 6) n |= 0xff000000L;
            else if (h.length() != 8) throw new IOException("Renk #RRGGBB ya da #AARRGGBB olmalı");
            raw.setData((int) n);
            if (!type.name().startsWith("COLOR")) raw.setValueType(ValueType.COLOR_ARGB8);
        } else if (t.startsWith("@0x")) {
            raw.setValueType(ValueType.REFERENCE);
            raw.setData((int) Long.parseLong(t.substring(3), 16));
        } else if (t.startsWith("0x")) raw.setData((int) Long.parseLong(t.substring(2), 16));
        else if (t.matches("-?\\d+")) {
            raw.setValueType(ValueType.DEC);
            raw.setData(Integer.parseInt(t));
        } else throw new IOException("Bu değer türü için #renk, true/false, sayı, 0x… ya da @0x… yaz");
        v.text = text;
        changed = true;
    }

    // ---- dize havuzu ----

    List<StringItem> pool() {
        List<StringItem> r = new ArrayList<>();
        for (Iterator<? extends StringItem> i = table.getTableStringPool().iterator(); i.hasNext(); ) r.add(i.next());
        return r;
    }

    void set(StringItem item, String text) {
        item.set(text);
        changed = true;
    }

    // ---- diller ----

    /** String kaynaklarında bulunan dil ekleri; varsayılan "". */
    List<String> languages() {
        Set<String> r = new TreeSet<>();
        r.add("");
        for (ResourceEntry re : all())
            if (re.getType().equals("string"))
                for (Iterator<Entry> i = re.iterator(true); i.hasNext(); ) r.add(i.next().getResConfig().getQualifiers());
        return new ArrayList<>(r);
    }

    /** Verilen dildeki düz metin; yoksa null. */
    static String string(ResourceEntry re, String qualifiers) {
        Entry e = re.get(qualifiers);
        ResValue v = e == null || e.isNull() ? null : e.getResValue();
        return v != null && v.getValueType() == ValueType.STRING ? v.getValueAsString() : null;
    }

    void translate(ResourceEntry re, String qualifiers, String text) {
        re.getOrCreate(qualifiers).setValueAsString(text);
        changed = true;
    }

    File save() throws Exception {
        table.refresh();
        File out = ApkEdit.inPlace(apk, tmp -> ApkEdit.saveTable(module, tmp));
        changed = false;
        return out;
    }
}
