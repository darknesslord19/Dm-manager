package com.darkneslord.dmmanager;

import java.io.*;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.*;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/** APK'yı baştan sona okumadan imza şemasını ve bilinen paketleyicileri bulur. */
final class ApkInfo {
    private ApkInfo() { }

    /** PackageManager imzasız APK'yı okuyamazsa manifest'ten temel bilgiler: {paket, sürümAdı, sürümKodu, minSdk, targetSdk, etiket}. */
    static String[] basic(File apk) {
        try {
            String xml = ApkEdit.xml(apk, "AndroidManifest.xml");
            String pkg = attr(xml, "<manifest\\b[^>]*\\bpackage=\"([^\"]+)\"");
            String vn = attr(xml, "\\bandroid:versionName=\"([^\"]+)\"");
            String vc = attr(xml, "\\bandroid:versionCode=\"([^\"]+)\"");
            String min = attr(xml, "\\bandroid:minSdkVersion=\"([^\"]+)\"");
            String tgt = attr(xml, "\\bandroid:targetSdkVersion=\"([^\"]+)\"");
            String label = attr(xml, "<application\\b[^>]*\\bandroid:label=\"([^\"]+)\"");
            if (label == null || label.startsWith("@") || label.startsWith("0x")) label = apk.getName().replaceAll("(?i)\\.apk$", "");
            return new String[]{pkg == null ? "?" : pkg, vn == null ? "?" : vn, vc == null ? "?" : vc,
                    min == null ? "0" : min, tgt == null ? "0" : tgt, label};
        } catch (Exception e) { return null; }
    }

    private static String attr(String s, String regex) {
        java.util.regex.Matcher m = java.util.regex.Pattern.compile(regex).matcher(s);
        return m.find() ? m.group(1) : null;
    }

    static String schemes(File apk) {
        List<String> r = new ArrayList<>();
        try (ZipFile z = new ZipFile(apk)) {
            if (z.stream().anyMatch(e -> e.getName().matches("META-INF/[^/]+\\.(RSA|DSA|EC)"))) r.add("V1");
        } catch (IOException e) {
            return "Okunamadı";
        }
        try (RandomAccessFile f = new RandomAccessFile(apk, "r")) {
            // ZIP sonu kaydından merkez dizinin yerini bul; imza bloğu hemen onun önündedir.
            int tail = (int) Math.min(f.length(), 65557);
            ByteBuffer end = read(f, f.length() - tail, tail);
            int eocd = tail - 22;
            while (eocd >= 0 && end.getInt(eocd) != 0x06054b50) eocd--;
            if (eocd >= 0) {
                long directory = end.getInt(eocd + 16) & 0xffffffffL;
                if (directory >= 32) {
                    ByteBuffer foot = read(f, directory - 24, 24);
                    long size = foot.getLong(0);
                    byte[] magic = new byte[16];
                    foot.position(8);
                    foot.get(magic);
                    long pos = directory - size;
                    if (new String(magic, "US-ASCII").equals("APK Sig Block 42") && pos >= 0) {
                        boolean v2 = false, v3 = false;
                        while (pos + 12 <= directory - 24) {
                            ByteBuffer pair = read(f, pos, 12);
                            long length = pair.getLong(0);
                            int id = pair.getInt(8);
                            if (id == 0x7109871a) v2 = true;
                            if (id == 0xf05368c0 || id == 0x1b93ad61) v3 = true;
                            if (length < 4 || length > directory - pos) break;
                            pos += 8 + length;
                        }
                        if (v2) r.add("V2");
                        if (v3) r.add("V3");
                    }
                }
            }
        } catch (IOException | RuntimeException ignored) { }
        return r.isEmpty() ? "İmzasız" : String.join(" + ", r);
    }

    private static ByteBuffer read(RandomAccessFile f, long at, int count) throws IOException {
        byte[] b = new byte[count];
        f.seek(at);
        f.readFully(b);
        return ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN);
    }

    private static final String[][] PACKERS = {
            {"libjiagu", "360 Jiagu"}, {"libshella", "Tencent Legu"}, {"libshellx", "Tencent Legu"},
            {"libsecexe", "Bangcle"}, {"libsecmain", "Bangcle"}, {"libdexhelper", "SecNeo"},
            {"libexecmain", "Ijiami"}, {"libmobisec", "Alibaba"}, {"libnqshield", "NetQin"},
            {"libbaiduprotect", "Baidu"}, {"libapktoolplus", "ApkToolPlus"}, {"libnesec", "NetEase"}};

    static String protection(File apk) {
        try (ZipFile z = new ZipFile(apk)) {
            for (Enumeration<? extends ZipEntry> e = z.entries(); e.hasMoreElements(); ) {
                String name = e.nextElement().getName().toLowerCase(Locale.ROOT);
                if (!name.startsWith("lib/") && !name.startsWith("assets/")) continue;
                String file = name.substring(name.lastIndexOf('/') + 1);
                for (String[] p : PACKERS) if (file.startsWith(p[0])) return p[1];
            }
            return "Algılanmadı";
        } catch (IOException e) {
            return "Okunamadı";
        }
    }

    static String android(int api) {
        String[] v = {"5", "5.1", "6", "7", "7.1", "8", "8.1", "9", "10", "11", "12", "12L", "13", "14", "15", "16"};
        return api >= 21 && api - 21 < v.length ? "Android " + v[api - 21] + " (API " + api + ")" : "API " + api;
    }
}
