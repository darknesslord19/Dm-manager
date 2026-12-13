package com.darkneslord.dmmanager;

import com.android.tools.smali.baksmali.Adaptors.ClassDefinition;
import com.android.tools.smali.baksmali.BaksmaliOptions;
import com.android.tools.smali.baksmali.formatter.BaksmaliWriter;
import com.android.tools.smali.dexlib2.Opcodes;
import com.android.tools.smali.dexlib2.dexbacked.DexBackedDexFile;
import com.android.tools.smali.dexlib2.iface.ClassDef;
import com.android.tools.smali.dexlib2.iface.Method;
import com.android.tools.smali.dexlib2.iface.MethodImplementation;
import com.android.tools.smali.dexlib2.iface.instruction.Instruction;
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction;
import com.android.tools.smali.dexlib2.iface.reference.StringReference;
import com.android.tools.smali.dexlib2.writer.io.FileDataStore;
import com.android.tools.smali.dexlib2.writer.pool.DexPool;
import com.android.tools.smali.smali.Smali;
import com.android.tools.smali.smali.SmaliOptions;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.*;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/** Bir APK'daki tüm DEX'ler (ya da tek bir .dex): smali'ye çevirme, derleme, yazma. */
final class DexEdit {
    /** Düzenleyici ile sınıf listesi arasında paylaşılan açık oturum. */
    static DexEdit current;

    File source;
    /** Kullanıcının seçtiği dex adları; boşsa hepsi. */
    Set<String> selected = new TreeSet<>();
    /** Düzenleyicide açılan sınıflar (çekmece listesi). */
    final LinkedHashSet<String> opened = new LinkedHashSet<>();
    private final boolean apk;
    private final Map<String, DexBackedDexFile> files = new LinkedHashMap<>();
    /** Tür ("La/b/C;") -> içinde bulunduğu DEX. */
    final TreeMap<String, String> where = new TreeMap<>();
    private final Map<String, ClassDef> original = new HashMap<>(), changed = new HashMap<>();
    private final Map<String, String> texts = new HashMap<>();

    private DexEdit(File source, boolean apk) {
        this.source = source;
        this.apk = apk;
    }

    /** APK'daki dex girdilerinin adları, sırayla. */
    static List<String> names(File apk) throws IOException {
        List<String> r = new ArrayList<>();
        try (ZipFile z = new ZipFile(apk)) {
            for (int n = 1; ; n++) {
                String name = "classes" + (n == 1 ? "" : n) + ".dex";
                if (z.getEntry(name) == null) return r;
                r.add(name);
            }
        }
    }

    static DexEdit open(File source, Collection<String> pick) throws IOException {
        boolean apk = !source.getName().toLowerCase(Locale.ROOT).endsWith(".dex");
        DexEdit s = new DexEdit(source, apk);
        if (pick != null) s.selected.addAll(pick);
        if (!apk) s.add(source.getName(), Files.readAllBytes(source.toPath()));
        else try (ZipFile z = new ZipFile(source)) {
            for (int n = 1; ; n++) {
                String name = "classes" + (n == 1 ? "" : n) + ".dex";
                ZipEntry e = z.getEntry(name);
                if (e == null) break;
                if (!s.selected.isEmpty() && !s.selected.contains(name)) continue;
                try (InputStream in = z.getInputStream(e)) { s.add(name, Engine.readUpTo(in, Integer.MAX_VALUE - 8)); }
            }
        }
        if (s.files.isEmpty()) throw new IOException("DEX bulunamadı");
        return s;
    }

    private void add(String name, byte[] data) {
        DexBackedDexFile dex = new DexBackedDexFile((Opcodes) null, data);
        files.put(name, dex);
        for (ClassDef c : dex.getClasses()) {
            if (where.containsKey(c.getType())) continue;
            where.put(c.getType(), name);
            original.put(c.getType(), c);
        }
    }

    boolean isChanged(String type) { return changed.containsKey(type); }

    int changes() { return changed.size(); }

    String smali(String type) throws IOException {
        String t = texts.get(type);
        if (t != null) return t;
        StringWriter out = new StringWriter();
        try (BaksmaliWriter w = new BaksmaliWriter(out, type)) {
            new ClassDefinition(new BaksmaliOptions(), original.get(type)).writeTo(w);
        }
        return out.toString();
    }

    /** Metni derler; hata varsa satır bilgisiyle birlikte fırlatır. */
    synchronized void compile(String type, String text, File dir) throws Exception {
        File in = File.createTempFile("sinif", ".smali", dir), out = File.createTempFile("sinif", ".dex", dir);
        PrintStream err = System.err;
        ByteArrayOutputStream log = new ByteArrayOutputStream();
        try {
            Files.write(in.toPath(), text.getBytes(StandardCharsets.UTF_8));
            SmaliOptions o = new SmaliOptions();
            o.apiLevel = files.get(where.get(type)).getOpcodes().api;
            o.outputDexFile = out.getPath();
            o.jobs = 1;
            boolean ok;
            System.setErr(new PrintStream(log, true, "UTF-8"));
            try { ok = Smali.assemble(o, in.getPath()); }
            finally { System.setErr(err); }
            if (!ok) throw new IOException(log.toString("UTF-8").replace(in.getPath() + ":", "Satır ").trim());
            DexBackedDexFile built = new DexBackedDexFile((Opcodes) null, Files.readAllBytes(out.toPath()));
            ClassDef found = null;
            for (ClassDef c : built.getClasses()) if (c.getType().equals(type)) found = c;
            if (found == null) throw new IOException("Sınıf adı değiştirilemez: " + type);
            changed.put(type, found);
            texts.put(type, text);
        } finally {
            in.delete();
            out.delete();
        }
    }

    /** Yalnız değişen DEX'leri yeniden yazar; kaynak dosyaya dokunmaz. */
    File save(File work) throws Exception {
        Map<String, byte[]> built = new LinkedHashMap<>();
        Set<String> dirty = new HashSet<>();
        for (String type : changed.keySet()) dirty.add(where.get(type));
        for (String name : dirty) {
            DexBackedDexFile dex = files.get(name);
            DexPool pool = new DexPool(dex.getOpcodes());
            for (ClassDef c : dex.getClasses()) {
                ClassDef now = name.equals(where.get(c.getType())) ? changed.get(c.getType()) : null;
                pool.internClass(now != null ? now : c);
            }
            File tmp = File.createTempFile("dex", ".dex", work);
            try {
                pool.writeTo(new FileDataStore(tmp));
                built.put(name, Files.readAllBytes(tmp.toPath()));
            } finally {
                tmp.delete();
            }
        }
        if (apk) {
            File out = ApkEdit.target(source);
            ApkEdit.saveEntries(source, built, out);
            return out;
        }
        File out = Engine.unique(source.getParentFile(), source.getName().replaceAll("(?i)\\.dex$", "") + "_mod.dex");
        Files.write(out.toPath(), built.values().iterator().next());
        return out;
    }

    /** Kod içindeki metin sabitlerinde arar. */
    List<String> searchStrings(String query) {
        String q = query.toLowerCase(Locale.ROOT);
        List<String> r = new ArrayList<>();
        for (String type : where.keySet()) {
            ClassDef c = changed.containsKey(type) ? changed.get(type) : original.get(type);
            if (contains(c, q)) r.add(type);
        }
        return r;
    }

    private static boolean contains(ClassDef c, String q) {
        for (Method m : c.getMethods()) {
            MethodImplementation code = m.getImplementation();
            if (code == null) continue;
            for (Instruction i : code.getInstructions()) {
                if (i instanceof ReferenceInstruction && ((ReferenceInstruction) i).getReference() instanceof StringReference
                        && ((StringReference) ((ReferenceInstruction) i).getReference()).getString().toLowerCase(Locale.ROOT).contains(q))
                    return true;
            }
        }
        return false;
    }
}
