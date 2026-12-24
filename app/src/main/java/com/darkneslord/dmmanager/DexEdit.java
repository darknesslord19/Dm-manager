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
import com.android.tools.smali.dexlib2.rewriter.DexRewriter;
import com.android.tools.smali.dexlib2.rewriter.Rewriter;
import com.android.tools.smali.dexlib2.rewriter.RewriterModule;
import com.android.tools.smali.dexlib2.rewriter.Rewriters;
import com.android.tools.smali.dexlib2.rewriter.TypeRewriter;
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

    /** Yapısı değişen (sınıf eklenen, silinen, adlandırılan) dex'ler ve yeni sınıflar. */
    private final Set<String> dirty = new HashSet<>(), touched = new HashSet<>();
    /** Kaydederken APK'ya yazılacak ek/ham girişler (örn. şifreli assets). Yol -> baytlar. */
    final Map<String, byte[]> extraEntries = new LinkedHashMap<>();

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

    /**
     * Sınıfın başvurduğu adlardan ve metinlerden biri eşleşiyor mu? Smali'ye çevirmeden yapılan hızlı ön eleme;
     * emin olunamayan durumda true döner.
     */
    boolean refers(String type, java.util.function.Predicate<String> m) {
        ClassDef c = def(type);
        if (m.test(c.getType()) || test(m, c.getSuperclass()) || test(m, c.getSourceFile())) return true;
        for (String i : c.getInterfaces()) if (m.test(i)) return true;
        if (annotated(c.getAnnotations(), m)) return true;
        for (com.android.tools.smali.dexlib2.iface.Field f : c.getFields())
            if (m.test(f.getName()) || m.test(f.getType()) || annotated(f.getAnnotations(), m)
                    || f.getInitialValue() != null && value(f.getInitialValue(), m)) return true;
        for (Method method : c.getMethods()) {
            if (m.test(method.getName()) || m.test(method.getReturnType()) || annotated(method.getAnnotations(), m)) return true;
            for (com.android.tools.smali.dexlib2.iface.MethodParameter p : method.getParameters())
                if (m.test(p.getType()) || test(m, p.getName()) || test(m, p.getSignature()) || annotated(p.getAnnotations(), m)) return true;
            MethodImplementation code = method.getImplementation();
            if (code == null) continue;
            for (Instruction i : code.getInstructions()) {
                if (!(i instanceof ReferenceInstruction)) continue;
                Object r = ((ReferenceInstruction) i).getReference();
                if (r instanceof StringReference) { if (m.test(((StringReference) r).getString())) return true; }
                else if (r instanceof com.android.tools.smali.dexlib2.iface.reference.TypeReference) {
                    if (m.test(((com.android.tools.smali.dexlib2.iface.reference.TypeReference) r).getType())) return true;
                } else if (r instanceof com.android.tools.smali.dexlib2.iface.reference.MethodReference) {
                    if (method((com.android.tools.smali.dexlib2.iface.reference.MethodReference) r, m)) return true;
                } else if (r instanceof com.android.tools.smali.dexlib2.iface.reference.FieldReference) {
                    if (field((com.android.tools.smali.dexlib2.iface.reference.FieldReference) r, m)) return true;
                } else return true;
            }
            for (com.android.tools.smali.dexlib2.iface.TryBlock<? extends com.android.tools.smali.dexlib2.iface.ExceptionHandler> t : code.getTryBlocks())
                for (com.android.tools.smali.dexlib2.iface.ExceptionHandler h : t.getExceptionHandlers())
                    if (test(m, h.getExceptionType())) return true;
            for (com.android.tools.smali.dexlib2.iface.debug.DebugItem d : code.getDebugItems()) {
                if (d instanceof com.android.tools.smali.dexlib2.iface.debug.StartLocal) {
                    com.android.tools.smali.dexlib2.iface.debug.StartLocal l = (com.android.tools.smali.dexlib2.iface.debug.StartLocal) d;
                    if (test(m, l.getName()) || test(m, l.getType()) || test(m, l.getSignature())) return true;
                } else if (d instanceof com.android.tools.smali.dexlib2.iface.debug.SetSourceFile
                        && test(m, ((com.android.tools.smali.dexlib2.iface.debug.SetSourceFile) d).getSourceFile())) return true;
            }
        }
        return false;
    }

    private static boolean test(java.util.function.Predicate<String> m, String s) { return s != null && m.test(s); }

    private static boolean method(com.android.tools.smali.dexlib2.iface.reference.MethodReference r, java.util.function.Predicate<String> m) {
        if (m.test(r.getDefiningClass()) || m.test(r.getName()) || m.test(r.getReturnType())) return true;
        for (CharSequence p : r.getParameterTypes()) if (m.test(p.toString())) return true;
        return false;
    }

    private static boolean field(com.android.tools.smali.dexlib2.iface.reference.FieldReference r, java.util.function.Predicate<String> m) {
        return m.test(r.getDefiningClass()) || m.test(r.getName()) || m.test(r.getType());
    }

    private static boolean annotated(Set<? extends com.android.tools.smali.dexlib2.iface.Annotation> all, java.util.function.Predicate<String> m) {
        for (com.android.tools.smali.dexlib2.iface.Annotation a : all) {
            if (m.test(a.getType())) return true;
            for (com.android.tools.smali.dexlib2.iface.AnnotationElement e : a.getElements())
                if (m.test(e.getName()) || value(e.getValue(), m)) return true;
        }
        return false;
    }

    private static boolean value(com.android.tools.smali.dexlib2.iface.value.EncodedValue v, java.util.function.Predicate<String> m) {
        if (v instanceof com.android.tools.smali.dexlib2.iface.value.StringEncodedValue)
            return m.test(((com.android.tools.smali.dexlib2.iface.value.StringEncodedValue) v).getValue());
        if (v instanceof com.android.tools.smali.dexlib2.iface.value.TypeEncodedValue)
            return m.test(((com.android.tools.smali.dexlib2.iface.value.TypeEncodedValue) v).getValue());
        if (v instanceof com.android.tools.smali.dexlib2.iface.value.FieldEncodedValue)
            return field(((com.android.tools.smali.dexlib2.iface.value.FieldEncodedValue) v).getValue(), m);
        if (v instanceof com.android.tools.smali.dexlib2.iface.value.EnumEncodedValue)
            return field(((com.android.tools.smali.dexlib2.iface.value.EnumEncodedValue) v).getValue(), m);
        if (v instanceof com.android.tools.smali.dexlib2.iface.value.MethodEncodedValue)
            return method(((com.android.tools.smali.dexlib2.iface.value.MethodEncodedValue) v).getValue(), m);
        if (v instanceof com.android.tools.smali.dexlib2.iface.value.ArrayEncodedValue) {
            for (com.android.tools.smali.dexlib2.iface.value.EncodedValue x : ((com.android.tools.smali.dexlib2.iface.value.ArrayEncodedValue) v).getValue())
                if (value(x, m)) return true;
        }
        if (v instanceof com.android.tools.smali.dexlib2.iface.value.AnnotationEncodedValue) {
            com.android.tools.smali.dexlib2.iface.value.AnnotationEncodedValue a = (com.android.tools.smali.dexlib2.iface.value.AnnotationEncodedValue) v;
            if (m.test(a.getType())) return true;
            for (com.android.tools.smali.dexlib2.iface.AnnotationElement e : a.getElements())
                if (m.test(e.getName()) || value(e.getValue(), m)) return true;
        }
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

    /**
     * Hazır ifadeler için: regex tüm sınıf metninde (çok satırlı) uygulanır; derlenemeyen sınıf atlanır.
     * @param dryRun true ise yalnız sayar
     * @return {değişen sınıf, toplam eşleşme, hata listesi}
     */
    Object[] replaceRegex(Collection<String> types, java.util.regex.Pattern what, String to, boolean dryRun, File dir,
                          java.util.function.Consumer<String> progress) {
        int classes = 0, hits = 0, done = 0;
        List<String> errors = new ArrayList<>();
        for (String type : types) {
            if (progress != null && ++done % 200 == 0) progress.accept(done + "/" + types.size());
            String text;
            try { text = smali(type); } catch (Exception e) { continue; }
            java.util.regex.Matcher m = what.matcher(text);
            int n = 0;
            while (m.find()) n++;
            if (n == 0) continue;
            hits += n;
            if (dryRun) { classes++; continue; }
            try {
                String now = what.matcher(text).replaceAll(to);
                if (now.equals(text)) continue;
                compile(type, now, dir);
                classes++;
            } catch (Exception e) {
                if (errors.size() < 50) errors.add(type.substring(1, type.length() - 1).replace('/', '.') + ": " + String.valueOf(e.getMessage()).split("\n")[0]);
            }
        }
        return new Object[]{classes, hits, errors};
    }

    /**
     * Belirtilen metodun (ad+imza, örn. "isPro()Z") gövdesini sabit dönüşle değiştirir ve sınıfı yeniden derler.
     * Z/I/B/S için 0 ya da 1 döndürür. Değiştirilen metot sayısını verir; hiçbiri bulunmazsa hata atar.
     */
    int forceReturn(String type, String sig, int value, File dir) throws Exception {
        String text = smali(type);
        java.util.regex.Matcher m = java.util.regex.Pattern.compile(
                "(?ms)^(\\.method\\b[^\\n]* )(" + java.util.regex.Pattern.quote(sig) + ")$\\n(.*?)^\\.end method$").matcher(text);
        StringBuffer out = new StringBuffer();
        int n = 0;
        while (m.find()) {
            String head = m.group(1), body = m.group(3);
            if (head.contains(" abstract ") || head.contains(" native ") || body.trim().isEmpty()) { m.appendReplacement(out, java.util.regex.Matcher.quoteReplacement(m.group())); continue; }
            String repl = m.group(1) + m.group(2) + "\n    .locals 1\n\n    const/4 v0, 0x" + (value & 0xf) + "\n\n    return v0\n.end method";
            m.appendReplacement(out, java.util.regex.Matcher.quoteReplacement(repl));
            n++;
        }
        m.appendTail(out);
        if (n == 0) throw new IOException("Metot bulunamadı: " + sig);
        compile(type, out.toString(), dir);
        return n;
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

    boolean isChanged(String type) { return changed.containsKey(type) || touched.contains(type); }

    int changes() { return changed.size() + dirty.size() + extraEntries.size(); }

    /** Tüm dex'lerdeki string havuzlarının birleşimi (yansıma/kaynak referanslarını tespit için). */
    Set<String> allStrings() {
        HashSet<String> s = new HashSet<>();
        for (DexBackedDexFile d : files.values()) {
            for (int i = 0, n = d.getStringSection().size(); i < n; i++) s.add(d.getStringSection().get(i));
        }
        return s;
    }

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
        String before = baselines.containsKey(type) ? null : smali(type);
        ClassDef found = assemble(text, files.get(where.get(type)).getOpcodes().api, dir);
        if (!found.getType().equals(type)) throw new IOException("Sınıf adı değiştirilemez: " + type);
        changed.put(type, found);
        texts.put(type, text);
        if (before != null) baselines.put(type, before);
    }

    /** Yama kaydı için: oturumda değişen sınıfların ilk hâli. */
    private final Map<String, String> baselines = new HashMap<>();

    /** {dex adı, tür, ilk hâl} — kaydetmeden önce alınır. */
    List<String[]> changeSet() {
        List<String[]> r = new ArrayList<>();
        for (String type : changed.keySet()) if (baselines.containsKey(type)) r.add(new String[]{where.get(type), type, baselines.get(type)});
        return r;
    }

    /** Tek sınıflık smali metninden sınıf tanımı. */
    private static ClassDef assemble(String text, int api, File dir) throws Exception {
        File out = assembleDex(text, api, dir);
        try {
            for (ClassDef c : new DexBackedDexFile((Opcodes) null, Files.readAllBytes(out.toPath())).getClasses()) return c;
            throw new IOException("Sınıf bulunamadı");
        } finally {
            out.delete();
        }
    }

    /** Tek sınıflık smali metnini tek sınıflık bir .dex dosyasına derler (dosyayı çağıran siler). */
    static File assembleDex(String text, int api, File dir) throws Exception {
        File in = File.createTempFile("sinif", ".smali", dir), out = File.createTempFile("sinif", ".dex", dir);
        PrintStream err = System.err;
        ByteArrayOutputStream log = new ByteArrayOutputStream();
        boolean ok = false;
        try {
            Files.write(in.toPath(), text.getBytes(StandardCharsets.UTF_8));
            SmaliOptions o = new SmaliOptions();
            o.apiLevel = api;
            o.outputDexFile = out.getPath();
            o.jobs = 1;
            System.setErr(new PrintStream(log, true, "UTF-8"));
            try { ok = Smali.assemble(o, in.getPath()); }
            finally { System.setErr(err); }
            if (!ok) throw new IOException(log.toString("UTF-8").replace(in.getPath() + ":", "Satır ").trim());
            return out;
        } finally {
            in.delete();
            if (!ok) out.delete();
        }
    }

    /** Sınıfın bulunduğu dex'in API düzeyi (smali derlerken kullanılır). */
    int apiOf(String type) {
        String d = where.get(type);
        return d == null || files.get(d) == null ? 30 : files.get(d).getOpcodes().api;
    }

    // ---- sınıf ekleme, silme, adlandırma ----

    List<String> dexList() { return new ArrayList<>(files.keySet()); }

    /** Paket öneki ("a/b/") altındaki ya da verilen ("La/b/C;") sınıflar. */
    List<String> under(String key) {
        if (key.startsWith("L") && key.endsWith(";")) return new ArrayList<>(Collections.singletonList(key));
        return new ArrayList<>(where.subMap("L" + key, "L" + key + '\uffff').keySet());
    }

    /** İlk (ana) dex adı; yeni eklenen sınıflar buraya konur. */
    String mainDex() { return files.keySet().iterator().next(); }

    void create(String type, String dexName, File dir) throws Exception {
        if (where.containsKey(type)) throw new IOException("Bu sınıf zaten var");
        String text = ".class public " + type + "\n.super Ljava/lang/Object;\n\n# direct methods\n"
                + ".method public constructor <init>()V\n    .registers 1\n\n"
                + "    invoke-direct {p0}, Ljava/lang/Object;-><init>()V\n\n    return-void\n.end method\n";
        ClassDef c = assemble(text, files.get(dexName).getOpcodes().api, dir);
        rebuild(Collections.emptySet(), Collections.emptyMap(), Collections.singletonMap(dexName, Collections.singletonList(c)), dir);
        touched.add(type);
    }

    /** Bir .smali ya da içinde .smali olan .zip; var olan sınıfların üzerine yazar. */
    int importSmali(File file, String dexName, File dir) throws Exception {
        List<String> sources = new ArrayList<>();
        if (file.getName().toLowerCase(Locale.ROOT).endsWith(".zip")) {
            try (ZipFile z = new ZipFile(file)) {
                for (ZipEntry e : Collections.list(z.entries())) {
                    if (e.isDirectory() || !e.getName().endsWith(".smali")) continue;
                    try (InputStream in = z.getInputStream(e)) { sources.add(new String(Engine.readUpTo(in, 8 << 20), StandardCharsets.UTF_8)); }
                }
            }
        } else sources.add(new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8));
        if (sources.isEmpty()) throw new IOException("Zip içinde .smali yok");
        Set<String> old = new HashSet<>(), types = new HashSet<>();
        Map<String, List<ClassDef>> adds = new HashMap<>();
        for (String text : sources) {
            ClassDef c = assemble(text, files.get(dexName).getOpcodes().api, dir);
            if (!types.add(c.getType())) throw new IOException("Sınıf iki kez var: " + c.getType());
            String target = where.containsKey(c.getType()) ? where.get(c.getType()) : dexName;
            if (where.containsKey(c.getType())) old.add(c.getType());
            adds.computeIfAbsent(target, k -> new ArrayList<>()).add(c);
        }
        rebuild(old, Collections.emptyMap(), adds, dir);
        touched.addAll(types);
        return types.size();
    }

    void delete(Collection<String> types, File dir) throws Exception {
        rebuild(new HashSet<>(types), Collections.emptyMap(), Collections.emptyMap(), dir);
    }

    /** eski tür -> yeni tür. Bütün başvurular da güncellenir. */
    void rename(Map<String, String> names, File dir) throws Exception {
        Set<String> targets = new HashSet<>();
        for (Map.Entry<String, String> e : names.entrySet())
            if (!targets.add(e.getValue()) || where.containsKey(e.getValue()) && !names.containsKey(e.getValue()))
                throw new IOException("Bu ad zaten kullanılıyor: " + e.getValue());
        rebuild(Collections.emptySet(), names, Collections.emptyMap(), dir);
        touched.removeAll(names.keySet());
        touched.addAll(names.values());
    }

    private boolean refers(String name, Set<String> types) {
        for (String type : changed.keySet()) if (name.equals(where.get(type))) return true;
        DexBackedDexFile dex = files.get(name);
        for (int i = 0, n = dex.getStringSection().size(); i < n; i++) {
            String s = dex.getStringSection().get(i);
            int k = 0;
            while (k < s.length() && s.charAt(k) == '[') k++;
            if (types.contains(s.substring(k))) return true;
        }
        return false;
    }

    /** Etkilenen dex'leri bellekte yeniden kurar; hepsi başarılı olursa oturuma uygular. */
    private synchronized void rebuild(Set<String> delete, Map<String, String> renames, Map<String, List<ClassDef>> adds, File work) throws Exception {
        DexRewriter rewriter = new DexRewriter(new RewriterModule() {
            @Override public Rewriter<String> getTypeRewriter(Rewriters r) {
                return new TypeRewriter() {
                    @Override protected String rewriteUnwrappedType(String value) { return renames.getOrDefault(value, value); }
                };
            }
        });
        Map<String, DexBackedDexFile> built = new LinkedHashMap<>();
        for (String name : files.keySet()) {
            boolean affected = adds.containsKey(name);
            for (String t : delete) affected |= name.equals(where.get(t));
            if (!affected && !renames.isEmpty()) affected = refers(name, renames.keySet());
            if (!affected) continue;
            DexBackedDexFile dex = files.get(name);
            DexPool pool = new DexPool(dex.getOpcodes());
            for (ClassDef c : dex.getClasses()) {
                boolean primary = name.equals(where.get(c.getType()));
                if (primary && delete.contains(c.getType())) continue;
                ClassDef now = primary && changed.containsKey(c.getType()) ? changed.get(c.getType()) : c;
                pool.internClass(renames.isEmpty() ? now : rewriter.getClassDefRewriter().rewrite(now));
            }
            if (adds.containsKey(name)) for (ClassDef c : adds.get(name)) pool.internClass(c);
            File tmp = File.createTempFile("dex", ".dex", work);
            try {
                pool.writeTo(new FileDataStore(tmp));
                built.put(name, new DexBackedDexFile((Opcodes) null, Files.readAllBytes(tmp.toPath())));
            } finally {
                tmp.delete();
            }
        }
        for (String type : new ArrayList<>(where.keySet())) {
            if (!built.containsKey(where.get(type))) continue;
            changed.remove(type);
            texts.remove(type);
        }
        files.putAll(built);
        dirty.addAll(built.keySet());
        touched.removeAll(delete);
        where.clear();
        original.clear();
        for (Map.Entry<String, DexBackedDexFile> e : files.entrySet())
            for (ClassDef c : e.getValue().getClasses()) {
                if (where.containsKey(c.getType())) continue;
                where.put(c.getType(), e.getKey());
                original.put(c.getType(), c);
            }
        List<String> history = new ArrayList<>(opened);
        opened.clear();
        for (String type : history) {
            String now = renames.getOrDefault(type, type);
            if (where.containsKey(now)) opened.add(now);
        }
    }

    /** Sınıfları klasör yapısıyla .smali olarak yazar. */
    void export(Collection<String> types, File out) throws IOException {
        for (String type : types) {
            File f = new File(out, type.substring(1, type.length() - 1) + ".smali");
            if (!f.getCanonicalPath().startsWith(out.getCanonicalPath() + "/")) throw new IOException("Geçersiz sınıf adı: " + type);
            f.getParentFile().mkdirs();
            Files.write(f.toPath(), smali(type).getBytes(StandardCharsets.UTF_8));
        }
    }

    /** Yalnız değişen DEX'leri yeniden yazar; kaynak dosyaya dokunmaz. */
    File save(File work) throws Exception {
        Map<String, byte[]> built = new LinkedHashMap<>();
        Set<String> write = new HashSet<>(dirty);
        for (String type : changed.keySet()) write.add(where.get(type));
        for (String name : write) {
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
            built.putAll(extraEntries);
            return ApkEdit.inPlace(source, tmp -> ApkEdit.saveEntries(source, built, tmp));
        }
        File out = Engine.unique(source.getParentFile(), source.getName().replaceAll("(?i)\\.dex$", "") + "_mod.dex");
        Files.write(out.toPath(), built.values().iterator().next());
        return out;
    }

    private static final java.util.regex.Pattern SHORT = java.util.regex.Pattern.compile("[A-Za-z]{1,2}");
    private static final java.util.regex.Pattern LOCALS = java.util.regex.Pattern.compile("(?m)^(    \\.locals )(\\d+)$");

    /**
     * Kısa, anlamsız (a, b, aa gibi) paket ve sınıf adlarını okunur adlarla değiştirme önerisi döner
     * (eski tür -> yeni tür). Kütüphane paketlerine (android, androidx, kotlin, java, com.google) dokunmaz.
     */
    Map<String, String> suggestRename() {
        Map<String, String> segMap = new HashMap<>();
        int[] pkgSeq = {0};
        Map<String, Integer> classSeq = new HashMap<>();
        Map<String, String> result = new TreeMap<>();
        for (String type : classes()) {
            String body = type.substring(1, type.length() - 1);
            int slash = body.lastIndexOf('/');
            String pkg = slash < 0 ? "" : body.substring(0, slash);
            String leaf = slash < 0 ? body : body.substring(slash + 1);
            if (pkg.startsWith("android/") || pkg.startsWith("androidx/") || pkg.startsWith("kotlin")
                    || pkg.startsWith("java/") || pkg.startsWith("javax/") || pkg.startsWith("com/google/")
                    || pkg.startsWith("com/darkneslord/")) continue;
            StringBuilder origPrefix = new StringBuilder(), newPkg = new StringBuilder();
            boolean changed = false;
            if (!pkg.isEmpty()) for (String seg : pkg.split("/")) {
                origPrefix.append(seg).append('/');
                String key = origPrefix.toString();
                String mapped = segMap.computeIfAbsent(key, k -> SHORT.matcher(seg).matches() ? "pkg" + (++pkgSeq[0]) : seg);
                if (!mapped.equals(seg)) changed = true;
                newPkg.append(mapped).append('/');
            }
            String np = newPkg.toString();
            String[] parts = leaf.split("\\$");
            StringBuilder newLeaf = new StringBuilder(), innerPrefix = new StringBuilder(origPrefix);
            for (int i = 0; i < parts.length; i++) {
                String seg = parts[i];
                innerPrefix.append(seg);
                String key = np + "#" + innerPrefix;
                String mapped = segMap.computeIfAbsent(key, k -> SHORT.matcher(seg).matches()
                        ? "C" + classSeq.merge(np, 1, Integer::sum) : seg);
                if (!mapped.equals(seg)) changed = true;
                if (i > 0) newLeaf.append('$');
                newLeaf.append(mapped);
                innerPrefix.append('$');
            }
            if (changed) result.put(type, "L" + np + newLeaf + ";");
        }
        return result;
    }

    /** Seçilen sınıfların her metodunun başına basit bir Log.d çağrısı ekler (izleme/hata ayıklama için). */
    int addLogging(Collection<String> types, File dir) throws Exception {
        int count = 0;
        for (String type : types) {
            String text = smali(type);
            java.util.regex.Matcher m = LOCALS.matcher(text);
            StringBuffer out = new StringBuffer();
            String tag = escape(type.substring(1, type.length() - 1).replace('/', '.'));
            int injected = 0;
            while (m.find()) {
                int n = Integer.parseInt(m.group(2));
                String rep = m.group(1) + (n + 2) + "\n"
                        + "    const-string v" + n + ", \"DM\"\n"
                        + "    const-string v" + (n + 1) + ", \"" + tag + "\"\n"
                        + "    invoke-static {v" + n + ", v" + (n + 1) + "}, Landroid/util/Log;->d(Ljava/lang/String;Ljava/lang/String;)I";
                m.appendReplacement(out, java.util.regex.Matcher.quoteReplacement(rep));
                injected++;
            }
            m.appendTail(out);
            if (injected == 0) continue;
            compile(type, out.toString(), dir);
            count++;
        }
        return count;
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
