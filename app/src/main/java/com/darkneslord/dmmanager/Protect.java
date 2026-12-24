package com.darkneslord.dmmanager;

import java.io.BufferedOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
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

    // ================= assets HTML şifreleme (çalışır kalır) =================

    private static final String HP = "Lcom/darkneslord/Hp;";
    private static final Pattern LOADURL = Pattern.compile(
            "^(\\s*)invoke-virtual(/range)?\\s*\\{([^}]*)\\},\\s*L[^;]*;->loadUrl\\(Ljava/lang/String;(Ljava/util/Map;)?\\)V\\s*$");
    private static final Pattern ASSETOPEN = Pattern.compile(
            "^\\s*invoke-virtual(/range)?\\s*\\{[^}]*\\},\\s*Landroid/content/res/AssetManager;->open\\(Ljava/lang/String;I?\\)Ljava/io/InputStream;\\s*$");
    private static final Pattern MRO = Pattern.compile("^(\\s*)move-result-object\\s+([vp]\\d+)\\s*$");

    /** assets içindeki *.html dosyalarını AES ile şifreler; WebView yüklemesine çözücü istemci enjekte eder.
     *  {şifrelenen html sayısı, hook sayısı} döner. */
    static int[] encryptAssetsHtml(DexEdit dex, File dir) throws Exception {
        // 0) zaten korumalı mı? (web2 builder / WebViewAssetLoader gibi) — çakışmayı önle
        for (String s : dex.allStrings()) {
            if (s.contains("WebViewAssetLoader") || s.contains("appassets")) throw new IOException(
                    "Bu APK zaten kendi HTML koruma/çözme sistemine (WebViewAssetLoader) sahip görünüyor.\n\n"
                    + "DM Manager ile tekrar şifrelemek çakışır ve uygulamayı bozar. Bu tür (web2 builder) apk'larda kendi yerleşik korumasını kullan.");
        }
        // 1) assets/*.html topla + şifrele
        byte[] key = new byte[16];
        new java.security.SecureRandom().nextBytes(key);
        String keyB64 = android.util.Base64.encodeToString(key, android.util.Base64.NO_WRAP);
        List<String> targets = new ArrayList<>();
        try (ZipFile z = new ZipFile(dex.source)) {
            for (ZipEntry e : java.util.Collections.list(z.entries())) {
                String n = e.getName();
                if (e.isDirectory() || !n.startsWith("assets/")) continue;
                String low = n.toLowerCase(java.util.Locale.ROOT);
                if (!low.endsWith(".html") && !low.endsWith(".htm")) continue;
                byte[] plain;
                try (InputStream in = z.getInputStream(e)) { plain = Engine.readUpTo(in, 16 << 20); }
                if (plain.length >= 4 && plain[0] == 'D' && plain[1] == 'M' && plain[2] == 'H' && plain[3] == '1') continue; // zaten DM şifreli
                if (!looksText(plain)) continue; // zaten şifreli/ikili — çift şifreleme yapma
                dex.extraEntries.put(n, aesEncrypt(plain, key));
                targets.add(n);
            }
        }
        if (targets.isEmpty()) throw new IOException("Şifrelenecek düz HTML bulunamadı.\n\nassets içinde .html yok ya da dosyalar zaten şifreli/ikili.");

        // 2) WebView.loadUrl çağrılarına hook enjekte et + Hp sınıfını ekle
        File zip = new File(dir, "hp_" + System.nanoTime() + ".zip");
        int hooks = 0, idx = 0;
        try (ZipOutputStream zo = new ZipOutputStream(new BufferedOutputStream(new FileOutputStream(zip)))) {
            for (String type : dex.classes()) {
                if (type.equals(HP)) continue;
                String smali = dex.smali(type);
                boolean hasLoad = smali.contains("->loadUrl(Ljava/lang/String;");
                boolean hasOpen = smali.contains("Landroid/content/res/AssetManager;->open(Ljava/lang/String;");
                if (!hasLoad && !hasOpen) continue;
                int[] c = {0};
                String out = hookLoadUrl(smali, c);
                out = hookAssetOpen(out, c);
                if (c[0] > 0) {
                    hooks += c[0];
                    zo.putNextEntry(new ZipEntry("h" + (idx++) + ".smali"));
                    zo.write(out.getBytes(StandardCharsets.UTF_8));
                    zo.closeEntry();
                }
            }
            zo.putNextEntry(new ZipEntry("Hp.smali"));
            zo.write(hpClass(keyB64).getBytes(StandardCharsets.UTF_8));
            zo.closeEntry();
        }
        try { dex.importSmali(zip, dex.mainDex(), dir); }
        finally { zip.delete(); }
        return new int[]{targets.size(), hooks};
    }

    /** Her WebView.loadUrl'den hemen önce Hp.hook(webview) çağrısı ekler. */
    private static String hookLoadUrl(String smali, int[] count) {
        String[] lines = smali.split("\n", -1);
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < lines.length; i++) {
            Matcher m = LOADURL.matcher(lines[i]);
            if (m.matches()) {
                String indent = m.group(1);
                boolean range = m.group(2) != null;
                String regs = m.group(3).trim();
                String first = regs.split("[,\\s]+")[0].trim();
                if (range) sb.append(indent).append("invoke-static/range {").append(first).append(" .. ").append(first)
                        .append("}, ").append(HP).append("->hook(Landroid/webkit/WebView;)V\n");
                else sb.append(indent).append("invoke-static {").append(first).append("}, ")
                        .append(HP).append("->hook(Landroid/webkit/WebView;)V\n");
                count[0]++;
            }
            sb.append(lines[i]);
            if (i < lines.length - 1) sb.append('\n');
        }
        return sb.toString();
    }

    /** İçerik düz metin/HTML gibi mi görünüyor (zaten şifreli/ikili değil mi)? */
    private static boolean looksText(byte[] d) {
        if (d.length == 0) return false;
        int n = Math.min(d.length, 2048), ctrl = 0;
        for (int i = 0; i < n; i++) {
            int c = d[i] & 0xff;
            if (c == 0) return false;
            if (c < 9 || (c > 13 && c < 32)) ctrl++;
        }
        if (ctrl > n / 16) return false; // çok fazla kontrol karakteri → ikili
        return java.util.Arrays.equals(new String(d, StandardCharsets.UTF_8).getBytes(StandardCharsets.UTF_8), d);
    }

    /** Her AssetManager.open(...) sonucunu Hp.ds ile sarar (okunduğunda şifre çözülür). */
    private static String hookAssetOpen(String smali, int[] count) {
        String[] lines = smali.split("\n", -1);
        StringBuilder sb = new StringBuilder();
        boolean pending = false; // en son AssetManager.open görüldü, move-result-object bekleniyor
        for (String line : lines) {
            sb.append(line).append('\n');
            if (pending) {
                Matcher mm = MRO.matcher(line);
                String t = line.trim();
                if (mm.matches()) {
                    String indent = mm.group(1), reg = mm.group(2);
                    sb.append(indent).append("invoke-static/range {").append(reg).append(" .. ").append(reg)
                            .append("}, ").append(HP).append("->ds(Ljava/io/InputStream;)Ljava/io/InputStream;\n");
                    sb.append(indent).append("move-result-object ").append(reg).append('\n');
                    count[0]++;
                    pending = false;
                } else if (!t.isEmpty() && !t.startsWith(".") && !t.startsWith(":")) {
                    pending = false; // gerçek bir komut ama move-result-object değil → vazgeç
                } // .line/.local/boş/etiket → beklemeye devam
            }
            if (ASSETOPEN.matcher(line).matches()) pending = true;
        }
        return sb.toString();
    }

    private static byte[] aesEncrypt(byte[] data, byte[] key) throws Exception {
        javax.crypto.Cipher c = javax.crypto.Cipher.getInstance("AES/ECB/PKCS5Padding");
        c.init(javax.crypto.Cipher.ENCRYPT_MODE, new javax.crypto.spec.SecretKeySpec(key, "AES"));
        byte[] enc = c.doFinal(data);
        byte[] out = new byte[enc.length + 4];
        out[0] = 'D'; out[1] = 'M'; out[2] = 'H'; out[3] = '1'; // şifreli işareti
        System.arraycopy(enc, 0, out, 4, enc.length);
        return out;
    }

    /** WebViewClient alt sınıfı: şifreli .html asset isteklerini çözüp döndürür; gömülü AES anahtarı. */
    private static String hpClass(String keyB64) {
        return ".class public " + HP + "\n.super Landroid/webkit/WebViewClient;\n\n"
                + ".method public constructor <init>()V\n    .registers 1\n"
                + "    invoke-direct {p0}, Landroid/webkit/WebViewClient;-><init>()V\n    return-void\n.end method\n\n"
                + ".method public static hook(Landroid/webkit/WebView;)V\n    .registers 2\n"
                + "    new-instance v0, " + HP + "\n    invoke-direct {v0}, " + HP + "-><init>()V\n"
                + "    invoke-virtual {p0, v0}, Landroid/webkit/WebView;->setWebViewClient(Landroid/webkit/WebViewClient;)V\n"
                + "    return-void\n.end method\n\n"
                + ".method public static rd(Ljava/io/InputStream;)[B\n    .registers 5\n"
                + "    new-instance v0, Ljava/io/ByteArrayOutputStream;\n    invoke-direct {v0}, Ljava/io/ByteArrayOutputStream;-><init>()V\n"
                + "    const/16 v1, 0x1000\n    new-array v1, v1, [B\n"
                + "    :loop\n    invoke-virtual {p0, v1}, Ljava/io/InputStream;->read([B)I\n    move-result v2\n"
                + "    if-ltz v2, :done\n    const/4 v3, 0x0\n"
                + "    invoke-virtual {v0, v1, v3, v2}, Ljava/io/ByteArrayOutputStream;->write([BII)V\n    goto :loop\n"
                + "    :done\n    invoke-virtual {v0}, Ljava/io/ByteArrayOutputStream;->toByteArray()[B\n    move-result-object v0\n"
                + "    return-object v0\n.end method\n\n"
                + ".method public static ds(Ljava/io/InputStream;)Ljava/io/InputStream;\n    .registers 7\n"
                + "    :try_start\n    const/4 v0, 0x4\n    new-array v1, v0, [B\n    const/4 v2, 0x0\n"
                + "    :rl\n    if-ge v2, v0, :rd\n    sub-int v3, v0, v2\n"
                + "    invoke-virtual {p0, v1, v2, v3}, Ljava/io/InputStream;->read([BII)I\n    move-result v3\n"
                + "    if-ltz v3, :rd\n    add-int/2addr v2, v3\n    goto :rl\n    :rd\n"
                + "    const/4 v3, 0x4\n    if-ne v2, v3, :plain\n"
                + "    const/4 v3, 0x0\n    aget-byte v4, v1, v3\n    const/16 v5, 0x44\n    if-ne v4, v5, :plain\n"
                + "    const/4 v3, 0x1\n    aget-byte v4, v1, v3\n    const/16 v5, 0x4d\n    if-ne v4, v5, :plain\n"
                + "    const/4 v3, 0x2\n    aget-byte v4, v1, v3\n    const/16 v5, 0x48\n    if-ne v4, v5, :plain\n"
                + "    const/4 v3, 0x3\n    aget-byte v4, v1, v3\n    const/16 v5, 0x31\n    if-ne v4, v5, :plain\n"
                + "    invoke-static {p0}, " + HP + "->rd(Ljava/io/InputStream;)[B\n    move-result-object v0\n"
                + "    invoke-static {v0}, " + HP + "->dec([B)[B\n    move-result-object v0\n"
                + "    new-instance v1, Ljava/io/ByteArrayInputStream;\n    invoke-direct {v1, v0}, Ljava/io/ByteArrayInputStream;-><init>([B)V\n"
                + "    return-object v1\n    :plain\n"
                + "    new-instance v3, Ljava/io/ByteArrayInputStream;\n    const/4 v4, 0x0\n"
                + "    invoke-direct {v3, v1, v4, v2}, Ljava/io/ByteArrayInputStream;-><init>([BII)V\n"
                + "    new-instance v4, Ljava/io/SequenceInputStream;\n"
                + "    invoke-direct {v4, v3, p0}, Ljava/io/SequenceInputStream;-><init>(Ljava/io/InputStream;Ljava/io/InputStream;)V\n"
                + "    return-object v4\n    :try_end\n    :catch\n    move-exception v0\n    return-object p0\n"
                + "    .catch Ljava/lang/Exception; {:try_start .. :try_end} :catch\n.end method\n\n"
                + ".method public static dec([B)[B\n    .registers 6\n"
                + "    const-string v0, \"" + keyB64 + "\"\n    const/4 v1, 0x0\n"
                + "    invoke-static {v0, v1}, Landroid/util/Base64;->decode(Ljava/lang/String;I)[B\n    move-result-object v0\n"
                + "    new-instance v1, Ljavax/crypto/spec/SecretKeySpec;\n    const-string v2, \"AES\"\n"
                + "    invoke-direct {v1, v0, v2}, Ljavax/crypto/spec/SecretKeySpec;-><init>([BLjava/lang/String;)V\n"
                + "    const-string v0, \"AES/ECB/PKCS5Padding\"\n"
                + "    invoke-static {v0}, Ljavax/crypto/Cipher;->getInstance(Ljava/lang/String;)Ljavax/crypto/Cipher;\n    move-result-object v0\n"
                + "    const/4 v2, 0x2\n    invoke-virtual {v0, v2, v1}, Ljavax/crypto/Cipher;->init(ILjava/security/Key;)V\n"
                + "    invoke-virtual {v0, p0}, Ljavax/crypto/Cipher;->doFinal([B)[B\n    move-result-object v0\n"
                + "    return-object v0\n.end method\n\n"
                + ".method public shouldInterceptRequest(Landroid/webkit/WebView;Landroid/webkit/WebResourceRequest;)Landroid/webkit/WebResourceResponse;\n"
                + "    .registers 12\n"
                + "    :try_start\n"
                + "    invoke-interface {p2}, Landroid/webkit/WebResourceRequest;->getUrl()Landroid/net/Uri;\n    move-result-object v0\n"
                + "    invoke-virtual {v0}, Landroid/net/Uri;->toString()Ljava/lang/String;\n    move-result-object v0\n"
                + "    const-string v1, \"/android_asset/\"\n"
                + "    invoke-virtual {v0, v1}, Ljava/lang/String;->indexOf(Ljava/lang/String;)I\n    move-result v2\n"
                + "    if-ltz v2, :pass\n"
                + "    const-string v3, \".htm\"\n"
                + "    invoke-virtual {v0, v3}, Ljava/lang/String;->contains(Ljava/lang/CharSequence;)Z\n    move-result v3\n"
                + "    if-eqz v3, :pass\n"
                + "    add-int/lit8 v2, v2, 0xf\n"
                + "    invoke-virtual {v0, v2}, Ljava/lang/String;->substring(I)Ljava/lang/String;\n    move-result-object v0\n"
                + "    const/16 v1, 0x3f\n"
                + "    invoke-virtual {v0, v1}, Ljava/lang/String;->indexOf(I)I\n    move-result v2\n"
                + "    if-ltz v2, :noq\n    const/4 v3, 0x0\n"
                + "    invoke-virtual {v0, v3, v2}, Ljava/lang/String;->substring(II)Ljava/lang/String;\n    move-result-object v0\n"
                + "    :noq\n"
                + "    invoke-virtual {p1}, Landroid/webkit/WebView;->getContext()Landroid/content/Context;\n    move-result-object v1\n"
                + "    invoke-virtual {v1}, Landroid/content/Context;->getAssets()Landroid/content/res/AssetManager;\n    move-result-object v1\n"
                + "    invoke-virtual {v1, v0}, Landroid/content/res/AssetManager;->open(Ljava/lang/String;)Ljava/io/InputStream;\n    move-result-object v1\n"
                + "    invoke-static {v1}, " + HP + "->rd(Ljava/io/InputStream;)[B\n    move-result-object v2\n"
                + "    invoke-virtual {v1}, Ljava/io/InputStream;->close()V\n"
                + "    array-length v3, v2\n    const/4 v4, 0x4\n    sub-int v5, v3, v4\n"
                + "    invoke-static {v2, v4, v3}, Ljava/util/Arrays;->copyOfRange([BII)[B\n    move-result-object v2\n"
                + "    invoke-static {v2}, " + HP + "->dec([B)[B\n    move-result-object v2\n"
                + "    new-instance v3, Landroid/webkit/WebResourceResponse;\n"
                + "    const-string v4, \"text/html\"\n    const-string v5, \"UTF-8\"\n"
                + "    new-instance v6, Ljava/io/ByteArrayInputStream;\n    invoke-direct {v6, v2}, Ljava/io/ByteArrayInputStream;-><init>([B)V\n"
                + "    invoke-direct {v3, v4, v5, v6}, Landroid/webkit/WebResourceResponse;-><init>(Ljava/lang/String;Ljava/lang/String;Ljava/io/InputStream;)V\n"
                + "    return-object v3\n"
                + "    :pass\n    :try_end\n"
                + "    invoke-super {p0, p1, p2}, Landroid/webkit/WebViewClient;->shouldInterceptRequest(Landroid/webkit/WebView;Landroid/webkit/WebResourceRequest;)Landroid/webkit/WebResourceResponse;\n"
                + "    move-result-object v0\n    return-object v0\n"
                + "    :catch\n    move-exception v0\n"
                + "    invoke-super {p0, p1, p2}, Landroid/webkit/WebViewClient;->shouldInterceptRequest(Landroid/webkit/WebView;Landroid/webkit/WebResourceRequest;)Landroid/webkit/WebResourceResponse;\n"
                + "    move-result-object v0\n    return-object v0\n"
                + "    .catch Ljava/lang/Exception; {:try_start .. :try_end} :catch\n"
                + ".end method\n";
    }

    // ================= isim karıştırma (obfuscation) =================

    /** Uygulama paketindeki güvenli sınıfları anlamsız adlara çevirir. {değişen, aday} döner. */
    static int[] obfuscate(DexEdit dex, File dir) throws Exception {
        String manifest = ApkEdit.xml(dex.source, "AndroidManifest.xml");
        String pkg = attr(manifest, Pattern.compile("<manifest\\b[^>]*\\bpackage=\"([^\"]+)\""));
        if (pkg == null) throw new IOException("Paket adı okunamadı");
        Set<String> strings = dex.allStrings();
        Set<String> res = resourceStrings(dex.source);

        List<String> cands = new ArrayList<>();
        for (String type : dex.classes()) {
            String dotted = type.substring(1, type.length() - 1).replace('/', '.');
            if (!dotted.startsWith(pkg + ".")) continue;
            String simple = dotted.substring(dotted.lastIndexOf('.') + 1);
            if (simple.equals("R") || simple.startsWith("R$") || simple.equals("BuildConfig")
                    || simple.equals("Manifest") || simple.startsWith("Manifest$")) continue;
            String slashed = type.substring(1, type.length() - 1);
            if (strings.contains(dotted) || strings.contains(slashed) || strings.contains(type)) continue; // yansıma
            if (res.contains(dotted)) continue;        // layout/arsc özel view, fragment
            if (manifest.contains(dotted)) continue;   // manifest (name, meta-data, provider...)
            cands.add(type);
        }
        List<String> keep = new ArrayList<>();
        for (String type : cands) {
            String sm = dex.smali(type);
            if (sm.contains(" native ")) continue;     // JNI ad-bağlama kırılmasın
            keep.add(type);
        }
        if (keep.isEmpty()) throw new IOException("Yeniden adlandırılacak güvenli sınıf bulunamadı.\n\nTüm uygulama sınıfları manifest/yansıma/kaynakta geçiyor olabilir.");

        String prefix = null;
        for (String p : new String[]{"o0", "x1", "z9", "q7", "l1"}) {
            boolean used = false;
            for (String t : dex.classes()) if (t.startsWith("L" + p + "/")) { used = true; break; }
            if (!used) { prefix = p; break; }
        }
        if (prefix == null) prefix = "obf" + Integer.toHexString((int) (System.nanoTime() & 0xffff));
        Map<String, String> map = new LinkedHashMap<>();
        int i = 0;
        for (String type : keep) map.put(type, "L" + prefix + "/" + Integer.toString(i++, 36) + ";");
        dex.rename(map, dir);
        return new int[]{keep.size(), cands.size()};
    }

    private static Set<String> resourceStrings(File apk) throws Exception {
        HashSet<String> set = new HashSet<>();
        try (ZipFile z = new ZipFile(apk)) {
            for (ZipEntry e : Collections.list(z.entries())) {
                String n = e.getName();
                if (e.isDirectory()) continue;
                boolean arsc = n.equals("resources.arsc");
                boolean xml = n.startsWith("res/") && n.toLowerCase(Locale.ROOT).endsWith(".xml");
                if (!arsc && !xml) continue;
                byte[] b;
                try (InputStream in = z.getInputStream(e)) { b = Engine.readUpTo(in, 48 << 20); }
                collectDotted(b, set);
            }
        }
        return set;
    }

    private static void collectDotted(byte[] b, Set<String> out) {
        StringBuilder cur = new StringBuilder();
        for (byte x : b) { // ASCII dizileri
            int c = x & 0xff;
            if (c >= 0x20 && c < 0x7f) cur.append((char) c);
            else { flush(cur, out); cur.setLength(0); }
        }
        flush(cur, out);
        cur.setLength(0);
        for (int i = 0; i + 1 < b.length; i += 2) { // UTF-16LE dizileri
            int lo = b[i] & 0xff, hi = b[i + 1] & 0xff;
            if (hi == 0 && lo >= 0x20 && lo < 0x7f) cur.append((char) lo);
            else { flush(cur, out); cur.setLength(0); }
        }
        flush(cur, out);
    }

    private static void flush(StringBuilder s, Set<String> out) {
        if (s.length() > 2 && s.indexOf(".") > 0) out.add(s.toString());
    }

    // ================= anti-decompile (decompiler kirletme) =================

    /** Çalışmayan ama decompiler çıktısını kirleten/karıştıran n adet junk sınıf enjekte eder. */
    static int antiDecompile(DexEdit dex, File dir, int n) throws Exception {
        String prefix = null;
        for (String p : new String[]{"jj", "ll", "oo", "ii"}) {
            boolean used = false;
            for (String t : dex.classes()) if (t.startsWith("L" + p + "/")) { used = true; break; }
            if (!used) { prefix = p; break; }
        }
        if (prefix == null) prefix = "jk" + Integer.toHexString((int) (System.nanoTime() & 0xfff));
        File zip = new File(dir, "anti_" + System.nanoTime() + ".zip");
        try (ZipOutputStream zo = new ZipOutputStream(new BufferedOutputStream(new FileOutputStream(zip)))) {
            for (int i = 0; i < n; i++) {
                zo.putNextEntry(new ZipEntry("j" + i + ".smali"));
                zo.write(junkClass(prefix, i).getBytes(StandardCharsets.UTF_8));
                zo.closeEntry();
            }
        }
        try { dex.importSmali(zip, dex.mainDex(), dir); }
        finally { zip.delete(); }
        return n;
    }

    private static String junkClass(String prefix, int i) {
        String t = "L" + prefix + "/" + Integer.toString(i, 36) + ";";
        return ".class public " + t + "\n.super Ljava/lang/Object;\n\n"
                + ".field private static a:I\n.field private b:Ljava/lang/String;\n\n"
                + ".method public static a(II)I\n    .registers 6\n"
                + "    move v0, p0\n    const/4 v2, 0x0\n"
                + "    :loop\n    if-ge v2, p1, :end\n"
                + "    mul-int/lit8 v0, v0, 0x1f\n    add-int/2addr v0, v2\n    xor-int/lit8 v0, v0, 0x5a\n"
                + "    rem-int/lit8 v1, v0, 0x3\n    if-nez v1, :odd\n    add-int/lit8 v0, v0, 0x7\n    goto :step\n"
                + "    :odd\n    sub-int/2addr v0, v2\n    :step\n    add-int/lit8 v2, v2, 0x1\n    goto :loop\n"
                + "    :end\n    return v0\n.end method\n\n"
                + ".method public static b(Ljava/lang/String;)Ljava/lang/String;\n    .registers 5\n"
                + "    :try_start\n    new-instance v0, Ljava/lang/StringBuilder;\n    invoke-direct {v0}, Ljava/lang/StringBuilder;-><init>()V\n"
                + "    invoke-virtual {p0}, Ljava/lang/String;->length()I\n    move-result v1\n    const/4 v2, 0x0\n"
                + "    :l\n    if-ge v2, v1, :e\n    invoke-virtual {p0, v2}, Ljava/lang/String;->charAt(I)C\n    move-result v3\n"
                + "    xor-int/lit8 v3, v3, 0x11\n    int-to-char v3, v3\n    invoke-virtual {v0, v3}, Ljava/lang/StringBuilder;->append(C)Ljava/lang/StringBuilder;\n"
                + "    add-int/lit8 v2, v2, 0x1\n    goto :l\n    :e\n    invoke-virtual {v0}, Ljava/lang/StringBuilder;->toString()Ljava/lang/String;\n"
                + "    move-result-object v0\n    return-object v0\n    :try_end\n    :catch\n    move-exception v0\n    return-object p0\n"
                + "    .catch Ljava/lang/Exception; {:try_start .. :try_end} :catch\n.end method\n";
    }
}
