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
