package com.darkneslord.dmmanager;

import com.android.tools.smali.baksmali.Adaptors.ClassDefinition;
import com.android.tools.smali.baksmali.BaksmaliOptions;
import com.android.tools.smali.baksmali.formatter.BaksmaliWriter;
import com.android.tools.smali.dexlib2.Opcodes;
import com.android.tools.smali.dexlib2.dexbacked.DexBackedDexFile;
import com.android.tools.smali.dexlib2.iface.ClassDef;
import java.io.*;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.zip.Adler32;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/** "İle aç" penceresindeki tek adımlık dex araçları. entry boşsa source doğrudan .dex dosyasıdır. */
final class DexTools {
    private DexTools() { }

    // ---- Tüm string'leri şifrele (çalışma anında çözen kod enjekte edilir) ----

    private static final int XKEY = 0x5a;
    private static final String DEC = "Lcom/darkneslord/Pp;";
    private static final java.util.regex.Pattern CONST = java.util.regex.Pattern.compile(
            "^([ \\t]*)const-string(/jumbo)?[ \\t]+([vp]\\d+),[ \\t]*\"((?:\\\\.|[^\"\\\\])*)\"[ \\t]*$",
            java.util.regex.Pattern.MULTILINE);

    /** Verilen dex'teki tüm const-string literalini şifreler + decryptor sınıfı ekler. Şifrelenen adet döner. */
    static int encryptStrings(DexEdit dex, File dir) throws Exception {
        File zip = new File(dir, "enc_" + System.nanoTime() + ".zip");
        int total = 0, idx = 0;
        try (java.util.zip.ZipOutputStream zo = new java.util.zip.ZipOutputStream(
                new BufferedOutputStream(new FileOutputStream(zip)))) {
            for (String type : dex.classes()) {
                if (type.equals(DEC)) continue;
                int[] c = {0};
                String out = rewrite(dex.smali(type), c);
                if (c[0] > 0) {
                    total += c[0];
                    zo.putNextEntry(new ZipEntry("c" + (idx++) + ".smali"));
                    zo.write(out.getBytes(StandardCharsets.UTF_8));
                    zo.closeEntry();
                }
            }
            if (total == 0) { zip.delete(); return 0; }
            zo.putNextEntry(new ZipEntry("Pp.smali"));
            zo.write(decryptor().getBytes(StandardCharsets.UTF_8));
            zo.closeEntry();
        }
        try { dex.importSmali(zip, dex.mainDex(), dir); }
        finally { zip.delete(); }
        return total;
    }

    private static String rewrite(String smali, int[] count) {
        java.util.regex.Matcher m = CONST.matcher(smali);
        StringBuffer sb = new StringBuffer();
        while (m.find()) {
            String raw = unescape(m.group(4));
            String rep;
            if (raw.isEmpty()) {
                rep = m.group(0);
            } else {
                String indent = m.group(1), reg = m.group(3);
                boolean jumbo = m.group(2) != null;
                String enc = b64(xor(raw.getBytes(StandardCharsets.UTF_8)));
                rep = indent + "const-string" + (jumbo ? "/jumbo" : "") + " " + reg + ", \"" + enc + "\"\n"
                        + indent + "invoke-static/range {" + reg + " .. " + reg + "}, " + DEC + "->d(Ljava/lang/String;)Ljava/lang/String;\n"
                        + indent + "move-result-object " + reg;
                count[0]++;
            }
            m.appendReplacement(sb, java.util.regex.Matcher.quoteReplacement(rep));
        }
        m.appendTail(sb);
        return sb.toString();
    }

    private static byte[] xor(byte[] b) {
        byte[] o = new byte[b.length];
        for (int i = 0; i < b.length; i++) o[i] = (byte) (b[i] ^ XKEY);
        return o;
    }
    private static String b64(byte[] b) { return android.util.Base64.encodeToString(b, android.util.Base64.NO_WRAP); }

    /** Smali string kaçışlarını gerçek karaktere çevirir. */
    private static String unescape(String s) {
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c != '\\' || i + 1 >= s.length()) { out.append(c); continue; }
            char n = s.charAt(++i);
            switch (n) {
                case 'n': out.append('\n'); break;
                case 't': out.append('\t'); break;
                case 'r': out.append('\r'); break;
                case 'b': out.append('\b'); break;
                case 'f': out.append('\f'); break;
                case '0': out.append('\0'); break;
                case '\'': out.append('\''); break;
                case '"': out.append('"'); break;
                case '\\': out.append('\\'); break;
                case 'u':
                    if (i + 4 < s.length()) { out.append((char) Integer.parseInt(s.substring(i + 1, i + 5), 16)); i += 4; }
                    break;
                default: out.append(n);
            }
        }
        return out.toString();
    }

    /** Base64 çöz → XOR → String. android.util.Base64 ile; ek kütüphane gerektirmez. */
    private static String decryptor() {
        return ".class public " + DEC + "\n"
                + ".super Ljava/lang/Object;\n\n"
                + ".method public static d(Ljava/lang/String;)Ljava/lang/String;\n"
                + "    .registers 6\n"
                + "    const/4 v0, 0x0\n"
                + "    invoke-static {p0, v0}, Landroid/util/Base64;->decode(Ljava/lang/String;I)[B\n"
                + "    move-result-object v0\n"
                + "    array-length v1, v0\n"
                + "    const/4 v2, 0x0\n"
                + "    :loop\n"
                + "    if-ge v2, v1, :done\n"
                + "    aget-byte v3, v0, v2\n"
                + "    xor-int/lit8 v3, v3, 0x5a\n"
                + "    int-to-byte v3, v3\n"
                + "    aput-byte v3, v0, v2\n"
                + "    add-int/lit8 v2, v2, 0x1\n"
                + "    goto :loop\n"
                + "    :done\n"
                + "    new-instance v1, Ljava/lang/String;\n"
                + "    const-string v2, \"UTF-8\"\n"
                + "    invoke-direct {v1, v0, v2}, Ljava/lang/String;-><init>([BLjava/lang/String;)V\n"
                + "    return-object v1\n"
                + ".end method\n";
    }

    private static byte[] read(File source, String entry) throws IOException {
        byte[] d;
        if (entry == null) d = Files.readAllBytes(source.toPath());
        else try (ZipFile z = new ZipFile(source)) {
            ZipEntry e = z.getEntry(entry);
            if (e == null) throw new IOException(entry + " bulunamadı");
            try (InputStream in = z.getInputStream(e)) { d = Engine.readUpTo(in, Integer.MAX_VALUE - 8); }
        }
        if (d.length < 112 || d[0] != 'd' || d[1] != 'e' || d[2] != 'x') throw new IOException("Geçerli bir dex dosyası değil");
        return d;
    }

    private static String baseName(File source, String entry) {
        return (entry == null ? source.getName() : entry).replaceAll("(?i)\\.dex$", "");
    }

    private static int checksum(byte[] d) {
        Adler32 a = new Adler32();
        a.update(d, 12, d.length - 12);
        return (int) a.getValue();
    }

    private static byte[] signature(byte[] d) throws Exception {
        MessageDigest m = MessageDigest.getInstance("SHA-1");
        m.update(d, 32, d.length - 32);
        return m.digest();
    }

    /** Başlıktaki SHA-1 imzasını ve sağlama toplamını yeniden hesaplar. */
    static File repair(File source, String entry) throws Exception {
        byte[] d = read(source, entry);
        System.arraycopy(signature(d), 0, d, 12, 20);
        ByteBuffer.wrap(d).order(ByteOrder.LITTLE_ENDIAN).putInt(8, checksum(d));
        File out = Engine.unique(source.getParentFile(), baseName(source, entry) + "_fix.dex");
        Files.write(out.toPath(), d);
        return out;
    }

    static String info(File source, String entry) throws Exception {
        byte[] d = read(source, entry);
        ByteBuffer b = ByteBuffer.wrap(d).order(ByteOrder.LITTLE_ENDIAN);
        return "Sürüm: " + new String(d, 4, 3, StandardCharsets.US_ASCII)
                + "\nBoyut: " + Ui.mt(d.length)
                + "\nSağlama: " + String.format("%08x", b.getInt(8)) + (b.getInt(8) == checksum(d) ? " (doğru)" : " (yanlış)")
                + "\nSHA-1: " + (Arrays.equals(signature(d), Arrays.copyOfRange(d, 12, 32)) ? "doğru" : "yanlış")
                + "\n\nSınıf: " + b.getInt(96)
                + "\nMetin: " + b.getInt(56)
                + "\nTür: " + b.getInt(64)
                + "\nPrototip: " + b.getInt(72)
                + "\nAlan: " + b.getInt(80)
                + "\nMetot: " + b.getInt(88);
    }

    /** Tüm sınıfları paket klasörlerine .smali olarak çıkarır. */
    static String toSmali(File source, String entry) throws Exception {
        DexBackedDexFile dex = new DexBackedDexFile((Opcodes) null, read(source, entry));
        File out = Engine.unique(source.getParentFile(), baseName(source, entry) + "_smali");
        if (!out.mkdirs()) throw new IOException("Klasör oluşturulamadı");
        String root = out.getCanonicalPath() + File.separator;
        int done = 0, failed = 0;
        for (ClassDef c : dex.getClasses()) {
            String type = c.getType();
            try {
                File f = new File(out, type.substring(1, type.length() - 1) + ".smali");
                // Bozuk bir dex, klasör dışına yazdırmaya çalışabilir.
                if (!f.getCanonicalPath().startsWith(root)) throw new IOException("Geçersiz sınıf adı");
                File dir = f.getParentFile();
                dir.mkdirs();
                // Depolama büyük/küçük harf ayırmaz; a ve A sınıfları üst üste yazılmasın.
                f = Engine.unique(dir, f.getName());
                StringWriter text = new StringWriter();
                try (BaksmaliWriter w = new BaksmaliWriter(text, type)) {
                    new ClassDefinition(new BaksmaliOptions(), c).writeTo(w);
                }
                Files.write(f.toPath(), text.toString().getBytes(StandardCharsets.UTF_8));
                done++;
            } catch (Exception x) {
                failed++;
            }
        }
        return done + " sınıf çıkarıldı" + (failed > 0 ? ", " + failed + " sınıf yazılamadı" : "") + "\n" + out.getPath();
    }
}
