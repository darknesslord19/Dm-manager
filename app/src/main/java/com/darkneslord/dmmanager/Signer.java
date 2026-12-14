package com.darkneslord.dmmanager;

import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;
import com.android.apksig.ApkSigner;
import com.android.apksig.ApkVerifier;
import com.android.apksig.apk.MinSdkVersionException;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.*;
import java.security.cert.*;
import java.security.spec.PKCS8EncodedKeySpec;
import java.util.*;
import javax.security.auth.x500.X500Principal;

/** APK imzalama ve doğrulama (Google apksig). */
final class Signer {
    private Signer() { }

    static final class Key {
        final PrivateKey key;
        final List<X509Certificate> certs;
        Key(PrivateKey k, List<X509Certificate> c) { key = k; certs = c; }
    }

    private static final String TEST = "dm_test";

    /** Cihazda üretilen ve cihazdan çıkarılamayan deneme anahtarı. */
    static Key testKey() throws Exception {
        KeyStore ks = KeyStore.getInstance("AndroidKeyStore");
        ks.load(null);
        if (!ks.containsAlias(TEST)) {
            KeyPairGenerator g = KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_RSA, "AndroidKeyStore");
            g.initialize(new KeyGenParameterSpec.Builder(TEST, KeyProperties.PURPOSE_SIGN)
                    .setKeySize(2048)
                    .setCertificateSubject(new X500Principal("CN=DM Manager Test"))
                    .setDigests(KeyProperties.DIGEST_SHA1, KeyProperties.DIGEST_SHA256, KeyProperties.DIGEST_SHA512)
                    .setSignaturePaddings(KeyProperties.SIGNATURE_PADDING_RSA_PKCS1)
                    .build());
            g.generateKeyPair();
        }
        return new Key((PrivateKey) ks.getKey(TEST, null), Collections.singletonList((X509Certificate) ks.getCertificate(TEST)));
    }

    /** .pk8 (şifresiz PKCS#8, DER veya PEM) + .x509.pem */
    static Key pk8(File key, File cert) throws Exception {
        byte[] data = Files.readAllBytes(key.toPath());
        String text = new String(data, StandardCharsets.US_ASCII);
        if (text.contains("-----BEGIN"))
            data = Base64.decode(text.replaceAll("-----[^-]+-----", "").trim(), Base64.DEFAULT);
        PrivateKey k = null;
        for (String type : new String[]{"RSA", "EC", "DSA"}) {
            try { k = KeyFactory.getInstance(type).generatePrivate(new PKCS8EncodedKeySpec(data)); break; }
            catch (GeneralSecurityException ignored) { }
        }
        if (k == null) throw new IOException("Özel anahtar okunamadı (şifresiz .pk8 olmalı)");
        List<X509Certificate> certs = new ArrayList<>();
        try (InputStream in = new FileInputStream(cert)) {
            for (java.security.cert.Certificate c : CertificateFactory.getInstance("X.509").generateCertificates(in))
                certs.add((X509Certificate) c);
        }
        if (certs.isEmpty()) throw new IOException("Sertifika okunamadı");
        return new Key(k, certs);
    }

    /** .p12 / .pfx / .bks anahtar deposu; depodaki ilk anahtar kullanılır. */
    static Key keystore(File file, char[] password) throws Exception {
        String type = file.getName().toLowerCase(Locale.ROOT).endsWith(".bks") ? "BKS" : "PKCS12";
        KeyStore ks = KeyStore.getInstance(type);
        try (InputStream in = new FileInputStream(file)) { ks.load(in, password); }
        catch (IOException e) { throw new IOException("Anahtar deposu açılamadı (parolayı kontrol et)"); }
        for (Enumeration<String> a = ks.aliases(); a.hasMoreElements(); ) {
            String alias = a.nextElement();
            if (!ks.isKeyEntry(alias)) continue;
            List<X509Certificate> certs = new ArrayList<>();
            for (java.security.cert.Certificate c : ks.getCertificateChain(alias)) certs.add((X509Certificate) c);
            return new Key((PrivateKey) ks.getKey(alias, password), certs);
        }
        throw new IOException("Depoda özel anahtar yok");
    }

    static String sign(File in, File out, Key key, boolean v1, boolean v2, boolean v3) throws Exception {
        return sign(in, out, key, v1, v2, v3, "CERT");
    }

    /** İmzalar, doğrular ve sonucu ancak o zaman hedefe taşır. signerName: V1 imza verisi (META-INF/ad.SF, ad.RSA) dosya adı. */
    static String sign(File in, File out, Key key, boolean v1, boolean v2, boolean v3, String signerName) throws Exception {
        File tmp = File.createTempFile("imza", ".tmp", out.getParentFile());
        try {
            try { run(in, tmp, key, v1, v2, v3, signerName, 0); }
            catch (MinSdkVersionException e) { run(in, tmp, key, v1, v2, v3, signerName, 21); }
            String report = verify(tmp);
            if (!tmp.renameTo(out)) throw new IOException("Çıktı yazılamadı");
            return report;
        } finally {
            tmp.delete();
        }
    }

    private static void run(File in, File out, Key key, boolean v1, boolean v2, boolean v3, String signerName, int minSdk) throws Exception {
        ApkSigner.SignerConfig config = new ApkSigner.SignerConfig.Builder(signerName, key.key, key.certs).build();
        ApkSigner.Builder b = new ApkSigner.Builder(Collections.singletonList(config))
                .setInputApk(in).setOutputApk(out)
                .setV1SigningEnabled(v1).setV2SigningEnabled(v2).setV3SigningEnabled(v3)
                .setV4SigningEnabled(false);
        if (minSdk > 0) b.setMinSdkVersion(minSdk);
        b.build().sign();
    }

    private static boolean hasV1(File apk) throws IOException {
        try (java.util.zip.ZipFile z = new java.util.zip.ZipFile(apk)) {
            return z.stream().anyMatch(e -> e.getName().matches("META-INF/[^/]+\\.(RSA|DSA|EC)"));
        }
    }

    static String verify(File apk) throws Exception {
        ApkVerifier.Result r;
        try { r = new ApkVerifier.Builder(apk).build().verify(); }
        catch (MinSdkVersionException e) { r = new ApkVerifier.Builder(apk).setMinCheckedPlatformVersion(21).build().verify(); }
        StringBuilder s = new StringBuilder(r.isVerified() ? "Doğrulama başarılı" : "Doğrulama BAŞARISIZ");
        // Android 7+ hedefleyen APK'larda doğrulayıcı v1'e bakmaz; dosyanın varlığı ayrıca kontrol edilir.
        s.append("\nv1: ").append(r.isVerifiedUsingV1Scheme() || hasV1(apk) ? "var" : "yok");
        s.append("\nv2: ").append(r.isVerifiedUsingV2Scheme() ? "var" : "yok");
        s.append("\nv3: ").append(r.isVerifiedUsingV3Scheme() ? "var" : "yok");
        for (X509Certificate c : r.getSignerCertificates()) {
            s.append("\n\n").append(c.getSubjectX500Principal().getName());
            s.append("\nSHA-256: ").append(Engine.hex(MessageDigest.getInstance("SHA-256").digest(c.getEncoded())));
        }
        if (!r.isVerified() && !r.getErrors().isEmpty()) s.append("\n\n").append(r.getErrors().get(0));
        return s.toString();
    }
}
