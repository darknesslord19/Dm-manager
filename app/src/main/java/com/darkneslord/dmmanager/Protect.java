package com.darkneslord.dmmanager;

import java.io.BufferedOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/** APK sertleştirme (hardening): imza kilidi (anti-tamper) vb. Enjekte edilen smali cihazda assemble edilir. */
final class Protect {
    private Protect() {}

    static final String GEC = "f15c6124e920f6ba52089b0abf38c55a54cf22e1f2190d578c062a08dd31942b"; // DM Manager geçici anahtar cert SHA-256
    private static final String CHK = "Lcom/darkneslord/Gk;";

    /** Çalışma anında kendi imza SHA-256'sını kontrol eder; farklıysa uygulamayı kapatır. expectedHex = cert SHA-256 (64 hex). */
    static String signatureLock(DexEdit dex, File dir, String expectedHex) throws Exception {
        byte[] exp = hexToBytes(expectedHex);
        if (exp.length != 32) throw new IOException("Geçersiz SHA-256 (64 hex karakter olmalı)");
        String b64 = android.util.Base64.encodeToString(exp, android.util.Base64.NO_WRAP);

        String[] info = manifestInfo(dex.source); // {pkg, appType|null, launcherType|null}
        List<String> classes = dex.classes();
        String entry = null; boolean isApp = false;
        if (info[1] != null && classes.contains(info[1])) { entry = info[1]; isApp = true; }
        else if (info[2] != null && classes.contains(info[2])) { entry = info[2]; isApp = false; }
        if (entry == null)
            throw new IOException("Giriş sınıfı (Application/başlatıcı Activity) dex içinde bulunamadı.\n\nÇok-dex bir uygulamada giriş sınıfı başka bir classes.dex'te olabilir; o dex'i açıp tekrar dene.");

        String smali = dex.smali(entry);
        String injected = injectCheck(smali, isApp);
        if (injected == null) throw new IOException("onCreate'e giriş noktası eklenemedi: " + entry);

        File zip = new File(dir, "lock_" + System.nanoTime() + ".zip");
        try (ZipOutputStream zo = new ZipOutputStream(new BufferedOutputStream(new FileOutputStream(zip)))) {
            zo.putNextEntry(new ZipEntry("entry.smali"));
            zo.write(injected.getBytes(StandardCharsets.UTF_8));
            zo.closeEntry();
            zo.putNextEntry(new ZipEntry("Gk.smali"));
            zo.write(checker(b64).getBytes(StandardCharsets.UTF_8));
            zo.closeEntry();
        }
        try { dex.importSmali(zip, dex.mainDex(), dir); }
        finally { zip.delete(); }
        return entry.substring(1, entry.length() - 1).replace('/', '.'); // okunur sınıf adı
    }

    // ---- smali enjeksiyonu ----

    private static final String CALL = "    invoke-static {p0}, " + CHK + "->c(Landroid/content/Context;)V\n";

    /** onCreate'in super çağrısından hemen sonra (yoksa .locals'tan sonra) kontrol çağrısını ekler; onCreate yoksa ekler. */
    private static String injectCheck(String smali, boolean isApp) {
        String sig = isApp ? "onCreate()V" : "onCreate(Landroid/os/Bundle;)V";
        String[] lines = smali.split("\n", -1);
        int mStart = -1, mEnd = -1;
        for (int i = 0; i < lines.length; i++) {
            String t = lines[i].trim();
            if (mStart < 0 && t.startsWith(".method") && t.endsWith(sig)) {
                mStart = i;
            } else if (mStart >= 0 && t.equals(".end method")) { mEnd = i; break; }
        }
        StringBuilder sb = new StringBuilder();
        if (mStart >= 0 && mEnd > mStart) {
            int insert = -1;
            for (int i = mStart + 1; i < mEnd; i++) {
                if (lines[i].contains("invoke-super") && lines[i].contains("onCreate")) { insert = i + 1; break; }
            }
            if (insert < 0) {
                for (int i = mStart + 1; i < mEnd; i++) {
                    String t = lines[i].trim();
                    if (t.startsWith(".locals") || t.startsWith(".registers")) { insert = i + 1; break; }
                }
            }
            if (insert < 0) return null;
            for (int i = 0; i < lines.length; i++) {
                if (i == insert) sb.append(CALL);
                sb.append(lines[i]);
                if (i < lines.length - 1) sb.append('\n');
            }
            return sb.toString();
        }
        // onCreate yok: yeni metot ekle (super tipini .super'dan al)
        Matcher sm = Pattern.compile("(?m)^\\.super\\s+(L[^;\\s]+;)").matcher(smali);
        if (!sm.find()) return null;
        String sup = sm.group(1);
        String method = isApp
                ? ".method public onCreate()V\n    .registers 1\n    invoke-super {p0}, " + sup + "->onCreate()V\n"
                    + CALL + "    return-void\n.end method\n"
                : ".method public onCreate(Landroid/os/Bundle;)V\n    .registers 2\n    invoke-super {p0, p1}, " + sup
                    + "->onCreate(Landroid/os/Bundle;)V\n" + CALL + "    return-void\n.end method\n";
        String body = smali.endsWith("\n") ? smali : smali + "\n";
        return body + "\n" + method;
    }

    /** İmza kontrol sınıfı: getPackageInfo(GET_SIGNATURES) → SHA-256 → beklenenle karşılaştır; farklıysa süreci öldür. */
    private static String checker(String expectedB64) {
        return ".class public " + CHK + "\n.super Ljava/lang/Object;\n\n"
                + ".method public static c(Landroid/content/Context;)V\n"
                + "    .registers 6\n"
                + "    :try_start\n"
                + "    invoke-virtual {p0}, Landroid/content/Context;->getPackageManager()Landroid/content/pm/PackageManager;\n"
                + "    move-result-object v0\n"
                + "    invoke-virtual {p0}, Landroid/content/Context;->getPackageName()Ljava/lang/String;\n"
                + "    move-result-object v1\n"
                + "    const/16 v2, 0x40\n"
                + "    invoke-virtual {v0, v1, v2}, Landroid/content/pm/PackageManager;->getPackageInfo(Ljava/lang/String;I)Landroid/content/pm/PackageInfo;\n"
                + "    move-result-object v0\n"
                + "    iget-object v0, v0, Landroid/content/pm/PackageInfo;->signatures:[Landroid/content/pm/Signature;\n"
                + "    const/4 v1, 0x0\n"
                + "    aget-object v0, v0, v1\n"
                + "    invoke-virtual {v0}, Landroid/content/pm/Signature;->toByteArray()[B\n"
                + "    move-result-object v0\n"
                + "    const-string v1, \"SHA-256\"\n"
                + "    invoke-static {v1}, Ljava/security/MessageDigest;->getInstance(Ljava/lang/String;)Ljava/security/MessageDigest;\n"
                + "    move-result-object v1\n"
                + "    invoke-virtual {v1, v0}, Ljava/security/MessageDigest;->digest([B)[B\n"
                + "    move-result-object v0\n"
                + "    const-string v1, \"" + expectedB64 + "\"\n"
                + "    const/4 v2, 0x0\n"
                + "    invoke-static {v1, v2}, Landroid/util/Base64;->decode(Ljava/lang/String;I)[B\n"
                + "    move-result-object v1\n"
                + "    invoke-static {v0, v1}, Ljava/util/Arrays;->equals([B[B)Z\n"
                + "    move-result v0\n"
                + "    if-nez v0, :ok\n"
                + "    invoke-static {}, Landroid/os/Process;->myPid()I\n"
                + "    move-result v0\n"
                + "    invoke-static {v0}, Landroid/os/Process;->killProcess(I)V\n"
                + "    const/4 v0, 0x0\n"
                + "    invoke-static {v0}, Ljava/lang/System;->exit(I)V\n"
                + "    :ok\n"
                + "    :try_end\n"
                + "    return-void\n"
                + "    :catch\n"
                + "    move-exception v0\n"
                + "    return-void\n"
                + "    .catch Ljava/lang/Exception; {:try_start .. :try_end} :catch\n"
                + ".end method\n";
    }

    // ---- manifest ----

    /** {paket, application sınıfı (L..;|null), başlatıcı Activity (L..;|null)} döner. */
    static String[] manifestInfo(File apk) throws Exception {
        String xml = ApkEdit.xml(apk, "AndroidManifest.xml");
        String pkg = attr(xml, Pattern.compile("<manifest\\b[^>]*\\bpackage=\"([^\"]+)\""));
        String appName = attr(xml, Pattern.compile("<application\\b[^>]*\\bandroid:name=\"([^\"]+)\""));
        String launcher = findLauncher(xml, pkg);
        return new String[]{pkg, toType(appName, pkg), toType(launcher, pkg)};
    }

    private static String findLauncher(String xml, String pkg) {
        Pattern block = Pattern.compile("<(activity|activity-alias)\\b([^>]*)>(.*?)</\\1>", Pattern.DOTALL);
        Matcher m = block.matcher(xml);
        while (m.find()) {
            String body = m.group(3);
            if (body.contains("android.intent.action.MAIN") && body.contains("android.intent.category.LAUNCHER")) {
                String head = m.group(2);
                String target = attr(head, Pattern.compile("\\bandroid:targetActivity=\"([^\"]+)\""));
                if (target != null) return target;
                return attr(head, Pattern.compile("\\bandroid:name=\"([^\"]+)\""));
            }
        }
        return null;
    }

    private static String attr(String s, Pattern p) {
        Matcher m = p.matcher(s);
        return m.find() ? m.group(1) : null;
    }

    private static String toType(String name, String pkg) {
        if (name == null || name.isEmpty()) return null;
        String fq;
        if (name.startsWith(".")) fq = pkg + name;
        else if (!name.contains(".")) fq = pkg + "." + name;
        else fq = name;
        return "L" + fq.replace('.', '/') + ";";
    }

    private static byte[] hexToBytes(String h) {
        h = h.trim().replaceAll("\\s", "");
        int n = h.length() / 2;
        byte[] b = new byte[n];
        for (int i = 0; i < n; i++) b[i] = (byte) Integer.parseInt(h.substring(i * 2, i * 2 + 2), 16);
        return b;
    }
}
