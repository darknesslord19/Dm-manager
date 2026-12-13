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
import com.android.tools.smali.dexlib2.iface.instruction.WideLiteralInstruction;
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

    /** Açık dex'lerin metin havuzu; yinelenenler bir kez, dex sırasıyla. */
    List<String> pool() {
        LinkedHashSet<String> all = new LinkedHashSet<>();
        for (DexBackedDexFile dex : files.values())
            for (int i = 0, n = dex.getStringSection().size(); i < n; i++) all.add(dex.getStringSection().get(i));
        return new ArrayList<>(all);
    }

    String dexNames() { return String.join(", ", files.keySet()); }

    /** Üyelerin adlarında arar (metot ya da alan). */
    boolean member(String type, boolean method, java.util.function.Predicate<String> match) {
        ClassDef c = changed.containsKey(type) ? changed.get(type) : original.get(type);
        if (method) { for (Method m : c.getMethods()) if (match.test(m.getName())) return true; }
        else for (com.android.tools.smali.dexlib2.iface.Field x : c.getFields()) if (match.test(x.getName())) return true;
        return false;
    }

    /** Sınıfın kodundaki metin sabitleri. */
    List<String> constants(String type) {
        List<String> r = new ArrayList<>();
        ClassDef c = changed.containsKey(type) ? changed.get(type) : original.get(type);
        for (Method m : c.getMethods()) {
            MethodImplementation code = m.getImplementation();
            if (code == null) continue;
            for (Instruction i : code.getInstructions())
                if (i instanceof ReferenceInstruction && ((ReferenceInstruction) i).getReference() instanceof StringReference)
                    r.add(((StringReference) ((ReferenceInstruction) i).getReference()).getString());
        }
        return r;
    }

    private static final java.util.regex.Pattern CONSTANT =
            java.util.regex.Pattern.compile("(?m)^([ \\t]*const-string(?:/jumbo)? [vp]\\d+, )\"((?:[^\"\\\\\\n]++|\\\\.)*+)\"");

    /**
     * Koddaki metin sabitlerini değiştirir. whole: yalnız tamamı eşleşen sabit.
     * Dönen sayı değişen sınıf sayısıdır.
     */
    int replace(String from, String to, boolean whole, File dir) throws Exception {
        int count = 0;
        for (String type : where.keySet()) {
            boolean hit = false;
            for (String s : constants(type)) if (whole ? s.equals(from) : s.contains(from)) { hit = true; break; }
            if (!hit) continue;
            java.util.regex.Matcher m = CONSTANT.matcher(smali(type));
            StringBuffer out = new StringBuffer();
            while (m.find()) {
                String s = unescape(m.group(2));
                String now = whole ? (s.equals(from) ? to : s) : s.replace(from, to);
                m.appendReplacement(out, java.util.regex.Matcher.quoteReplacement(m.group(1) + "\"" + escape(now) + "\""));
            }
            m.appendTail(out);
            compile(type, out.toString(), dir);
            count++;
        }
        return count;
    }

    /** Düzenleyiciden sınıf listesine bırakılan istek: {usages|subclasses|overrides, tür, üye}. */
    String[] request;

    private ClassDef def(String type) { return changed.containsKey(type) ? changed.get(type) : original.get(type); }

    boolean isInterface(String type) { return where.containsKey(type) && (def(type).getAccessFlags() & 0x200) != 0; }

    /** Bu sınıftan (dolaylı olarak da) türeyen ya da onu uygulayan sınıflar. */
    List<String> subtypes(String type) {
        Set<String> known = new HashSet<>();
        known.add(type);
        List<String> r = new ArrayList<>();
        boolean more = true;
        while (more) {
            more = false;
            for (String t : where.keySet()) {
                if (known.contains(t)) continue;
                ClassDef c = def(t);
                boolean child = known.contains(c.getSuperclass());
                for (String i : c.getInterfaces()) child |= known.contains(i);
                if (child) { known.add(t); r.add(t); more = true; }
            }
        }
        Collections.sort(r);
        return r;
    }

    /** Kodda bu tamsayı sabiti geçiyor mu? */
    boolean literal(String type, long value) {
        for (Method m : def(type).getMethods()) {
            MethodImplementation code = m.getImplementation();
            if (code == null) continue;
            for (Instruction i : code.getInstructions())
                if (i instanceof WideLiteralInstruction && ((WideLiteralInstruction) i).getWideLiteral() == value) return true;
        }
        return false;
    }

    /**
     * Verilen sınıfların smali metninde değiştirir. stringsOnly: yalnız const-string değerleri.
     * literal: yeni metin olduğu gibi yazılır (yakalama grubu yorumlanmaz).
     */
    int replaceIn(Collection<String> types, java.util.regex.Pattern what, String to, boolean stringsOnly, boolean literal, File dir) throws Exception {
        int count = 0;
        String with = literal ? java.util.regex.Matcher.quoteReplacement(to) : to;
        for (String type : types) {
            String text = smali(type), now;
            if (stringsOnly) {
                java.util.regex.Matcher m = CONSTANT.matcher(text);
                StringBuffer out = new StringBuffer();
                while (m.find()) {
                    String s = what.matcher(unescape(m.group(2))).replaceAll(with);
                    m.appendReplacement(out, java.util.regex.Matcher.quoteReplacement(m.group(1) + "\"" + escape(s) + "\""));
                }
                m.appendTail(out);
                now = out.toString();
            } else {
                String[] rows = text.split("\n", -1);
                for (int i = 0; i < rows.length; i++) rows[i] = what.matcher(rows[i]).replaceAll(with);
                now = String.join("\n", rows);
            }
            if (now.equals(text)) continue;
            compile(type, now, dir);
            count++;
        }
        return count;
    }

    static String unescape(String s) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c != '\\' || i + 1 == s.length()) { b.append(c); continue; }
            char n = s.charAt(++i);
            if (n == 'n') b.append('\n');
            else if (n == 'r') b.append('\r');
            else if (n == 't') b.append('\t');
            else if (n == 'b') b.append('\b');
            else if (n == 'f') b.append('\f');
            else if (n == 'u' && i + 4 < s.length()) { b.append((char) Integer.parseInt(s.substring(i + 1, i + 5), 16)); i += 4; }
            else b.append(n);
        }
        return b.toString();
    }

    static String escape(String s) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '\n') b.append("\\n");
            else if (c == '\r') b.append("\\r");
            else if (c == '\t') b.append("\\t");
            else if (c == '"' || c == '\'' || c == '\\') b.append('\\').append(c);
            else if (c < 32 || c >= 127) b.append(String.format("\\u%04x", (int) c));
            else b.append(c);
        }
        return b.toString();
    }

    List<String> classes() { List<String> r = new ArrayList<>(where.keySet()); Collections.sort(r); return r; }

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
