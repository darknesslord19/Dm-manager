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
    /** Seçilebilir şifreleme yöntemleri (hepsi ASCII çıktı; çalışma anında kendi çözücüsüyle). */
    static final String[] METHODS = {"XOR + Base64 (önerilen)", "AES-128", "Base64", "Base64 + Ters", "Hex"};
    private static final java.util.regex.Pattern CONST = java.util.regex.Pattern.compile(
            "^([ \\t]*)const-string(/jumbo)?[ \\t]+([vp]\\d+),[ \\t]*\"((?:\\\\.|[^\"\\\\])*)\"[ \\t]*$",
            java.util.regex.Pattern.MULTILINE);

    /** Verilen dex'teki tüm const-string literalini seçilen yöntemle şifreler + decryptor sınıfı ekler. */
    static int encryptStrings(DexEdit dex, File dir, String method) throws Exception {
        byte[] key = method.startsWith("AES") ? random(16) : null;
        File zip = new File(dir, "enc_" + System.nanoTime() + ".zip");
        int total = 0, idx = 0;
        try (java.util.zip.ZipOutputStream zo = new java.util.zip.ZipOutputStream(
                new BufferedOutputStream(new FileOutputStream(zip)))) {
            for (String type : dex.classes()) {
                if (type.equals(DEC)) continue;
                int[] c = {0};
                String out = rewrite(dex.smali(type), c, method, key);
                if (c[0] > 0) {
                    total += c[0];
                    zo.putNextEntry(new ZipEntry("c" + (idx++) + ".smali"));
                    zo.write(out.getBytes(StandardCharsets.UTF_8));
                    zo.closeEntry();
                }
            }
            if (total == 0) { zip.delete(); return 0; }
            zo.putNextEntry(new ZipEntry("Pp.smali"));
            zo.write(decryptorFor(method, key).getBytes(StandardCharsets.UTF_8));
            zo.closeEntry();
        }
        try { dex.importSmali(zip, dex.mainDex(), dir); }
        finally { zip.delete(); }
        return total;
    }

    private static String rewrite(String smali, int[] count, String method, byte[] key) throws Exception {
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
                String enc = encodeOne(raw, method, key);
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

    /** Seçilen yönteme göre düz metni ASCII şifreli dizeye çevirir. */
    private static String encodeOne(String raw, String method, byte[] key) throws Exception {
        byte[] u = raw.getBytes(StandardCharsets.UTF_8);
        if (method.startsWith("AES")) return b64(aesEcb(u, key));
        if (method.startsWith("Base64 + Ters")) return new StringBuilder(b64(u)).reverse().toString();
        if (method.startsWith("Base64")) return b64(u);
        if (method.startsWith("Hex")) return hex(u);
        return b64(xor(u)); // XOR + Base64
    }

    private static byte[] random(int n) { byte[] b = new byte[n]; new java.security.SecureRandom().nextBytes(b); return b; }
    private static byte[] aesEcb(byte[] data, byte[] key) throws Exception {
        javax.crypto.Cipher c = javax.crypto.Cipher.getInstance("AES/ECB/PKCS5Padding");
        c.init(javax.crypto.Cipher.ENCRYPT_MODE, new javax.crypto.spec.SecretKeySpec(key, "AES"));
        return c.doFinal(data);
    }

    private static byte[] xor(byte[] b) {
        byte[] o = new byte[b.length];
        for (int i = 0; i < b.length; i++) o[i] = (byte) (b[i] ^ XKEY);
        return o;
    }
    private static String b64(byte[] b) { return android.util.Base64.encodeToString(b, android.util.Base64.NO_WRAP); }
    private static String hex(byte[] b) {
        StringBuilder s = new StringBuilder(b.length * 2);
        for (byte x : b) { int v = x & 0xff; s.append(Character.forDigit(v >> 4, 16)).append(Character.forDigit(v & 0xf, 16)); }
        return s.toString();
    }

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

    /** Seçilen yönteme uygun çalışma-anı çözücü sınıfı (d(String)String). */
    private static String decryptorFor(String method, byte[] key) {
        String head = ".class public " + DEC + "\n.super Ljava/lang/Object;\n\n"
                + ".method public static d(Ljava/lang/String;)Ljava/lang/String;\n";
        String s2 = "    new-instance v1, Ljava/lang/String;\n    const-string v2, \"UTF-8\"\n"
                + "    invoke-direct {v1, v0, v2}, Ljava/lang/String;-><init>([BLjava/lang/String;)V\n    return-object v1\n";
        String body;
        if (method.startsWith("AES")) {
            body = "    .registers 7\n    const/4 v0, 0x0\n"
                    + "    invoke-static {p0, v0}, Landroid/util/Base64;->decode(Ljava/lang/String;I)[B\n    move-result-object v0\n"
                    + "    const-string v1, \"" + b64(key) + "\"\n    const/4 v2, 0x0\n"
                    + "    invoke-static {v1, v2}, Landroid/util/Base64;->decode(Ljava/lang/String;I)[B\n    move-result-object v1\n"
                    + "    new-instance v2, Ljavax/crypto/spec/SecretKeySpec;\n    const-string v3, \"AES\"\n"
                    + "    invoke-direct {v2, v1, v3}, Ljavax/crypto/spec/SecretKeySpec;-><init>([BLjava/lang/String;)V\n"
                    + "    const-string v1, \"AES/ECB/PKCS5Padding\"\n"
                    + "    invoke-static {v1}, Ljavax/crypto/Cipher;->getInstance(Ljava/lang/String;)Ljavax/crypto/Cipher;\n    move-result-object v1\n"
                    + "    const/4 v3, 0x2\n    invoke-virtual {v1, v3, v2}, Ljavax/crypto/Cipher;->init(ILjava/security/Key;)V\n"
                    + "    invoke-virtual {v1, v0}, Ljavax/crypto/Cipher;->doFinal([B)[B\n    move-result-object v0\n" + s2;
        } else if (method.startsWith("Base64 + Ters")) {
            body = "    .registers 4\n    new-instance v0, Ljava/lang/StringBuilder;\n"
                    + "    invoke-direct {v0, p0}, Ljava/lang/StringBuilder;-><init>(Ljava/lang/String;)V\n"
                    + "    invoke-virtual {v0}, Ljava/lang/StringBuilder;->reverse()Ljava/lang/StringBuilder;\n    move-result-object v0\n"
                    + "    invoke-virtual {v0}, Ljava/lang/StringBuilder;->toString()Ljava/lang/String;\n    move-result-object v0\n"
                    + "    const/4 v1, 0x0\n    invoke-static {v0, v1}, Landroid/util/Base64;->decode(Ljava/lang/String;I)[B\n    move-result-object v0\n" + s2;
        } else if (method.startsWith("Base64")) {
            body = "    .registers 4\n    const/4 v0, 0x0\n"
                    + "    invoke-static {p0, v0}, Landroid/util/Base64;->decode(Ljava/lang/String;I)[B\n    move-result-object v0\n" + s2;
        } else if (method.startsWith("Hex")) {
            body = "    .registers 8\n    invoke-virtual {p0}, Ljava/lang/String;->length()I\n    move-result v0\n"
                    + "    div-int/lit8 v0, v0, 0x2\n    new-array v1, v0, [B\n    const/4 v2, 0x0\n"
                    + "    :loop\n    if-ge v2, v0, :done\n    mul-int/lit8 v3, v2, 0x2\n    add-int/lit8 v4, v3, 0x2\n"
                    + "    invoke-virtual {p0, v3, v4}, Ljava/lang/String;->substring(II)Ljava/lang/String;\n    move-result-object v3\n"
                    + "    const/16 v4, 0x10\n    invoke-static {v3, v4}, Ljava/lang/Integer;->parseInt(Ljava/lang/String;I)I\n    move-result v3\n"
                    + "    int-to-byte v3, v3\n    aput-byte v3, v1, v2\n    add-int/lit8 v2, v2, 0x1\n    goto :loop\n    :done\n"
                    + "    new-instance v2, Ljava/lang/String;\n    const-string v3, \"UTF-8\"\n"
                    + "    invoke-direct {v2, v1, v3}, Ljava/lang/String;-><init>([BLjava/lang/String;)V\n    return-object v2\n";
        } else { // XOR + Base64
            body = "    .registers 6\n    const/4 v0, 0x0\n"
                    + "    invoke-static {p0, v0}, Landroid/util/Base64;->decode(Ljava/lang/String;I)[B\n    move-result-object v0\n"
                    + "    array-length v1, v0\n    const/4 v2, 0x0\n    :loop\n    if-ge v2, v1, :done\n"
                    + "    aget-byte v3, v0, v2\n    xor-int/lit8 v3, v3, 0x5a\n    int-to-byte v3, v3\n    aput-byte v3, v0, v2\n"
                    + "    add-int/lit8 v2, v2, 0x1\n    goto :loop\n    :done\n" + s2;
        }
        return head + body + ".end method\n";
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
