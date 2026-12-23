package com.darkneslord.dmmanager;

import android.os.Environment;
import org.bouncycastle.asn1.x500.X500Name;
import org.bouncycastle.cert.jcajce.JcaX509CertificateConverter;
import org.bouncycastle.cert.jcajce.JcaX509v3CertificateBuilder;
import org.bouncycastle.jce.provider.BouncyCastleProvider;
import org.bouncycastle.operator.ContentSigner;
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.math.BigInteger;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.KeyStore;
import java.security.PrivateKey;
import java.security.cert.Certificate;
import java.security.cert.X509Certificate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * İmza anahtarı yönetimi: self-signed anahtar üretimi (JKS=PKCS12 / BKS), keystore okuma,
 * ve APK imzalama (apksig v1/v2/v3). Anahtarlar yalnızca cihazda tutulur.
 */
final class Keys {
    private Keys() { }

    static File dir() {
        File d = new File(Environment.getExternalStorageDirectory(), "DMManager/Anahtarlar");
        d.mkdirs();
        return d;
    }

    /** JKS seçeneği Android'de PKCS12 olarak saklanır (keytool/Android Studio ile uyumlu). BKS ise BouncyCastle. */
    private static KeyStore newStore(String kind) throws Exception {
        if ("BKS".equalsIgnoreCase(kind)) return KeyStore.getInstance("BKS", new BouncyCastleProvider());
        return KeyStore.getInstance("PKCS12");
    }

    /** Dosyayı birkaç olası türle açmayı dener (PKCS12, BKS, JKS). */
    static KeyStore load(File ks, String storePass) throws Exception {
        String low = ks.getName().toLowerCase(Locale.ROOT);
        List<String> order = new ArrayList<>();
        if (low.endsWith(".bks")) order.add("BKS");
        order.add("PKCS12");
        order.add("BKS");
        order.add("JKS");
        Exception last = null;
        for (String kind : order) {
            try (FileInputStream in = new FileInputStream(ks)) {
                KeyStore k = "BKS".equals(kind) ? KeyStore.getInstance("BKS", new BouncyCastleProvider())
                        : KeyStore.getInstance(kind);
                k.load(in, storePass == null ? null : storePass.toCharArray());
                return k;
            } catch (Exception e) { last = e; }
        }
        throw last != null ? last : new Exception("Keystore açılamadı");
    }

    static List<String> aliases(File ks, String storePass) throws Exception {
        KeyStore k = load(ks, storePass);
        List<String> r = new ArrayList<>();
        for (java.util.Enumeration<String> e = k.aliases(); e.hasMoreElements(); ) r.add(e.nextElement());
        return r;
    }

    /** Yeni self-signed RSA-2048 anahtar üretir ve keystore dosyasına yazar. Dosyayı döndürür. */
    static File generate(String fileName, String kind, String storePass, String alias, String aliasPass,
                         int years, String cn, String org, String country) throws Exception {
        KeyPairGenerator kpg = KeyPairGenerator.getInstance("RSA");
        kpg.initialize(2048);
        KeyPair kp = kpg.generateKeyPair();

        StringBuilder dn = new StringBuilder("CN=").append(esc(cn == null || cn.isEmpty() ? "DM Manager" : cn));
        if (org != null && !org.isEmpty()) dn.append(", O=").append(esc(org));
        if (country != null && !country.isEmpty()) dn.append(", C=").append(esc(country));
        X500Name subject = new X500Name(dn.toString());
        long now = System.currentTimeMillis();
        Date from = new Date(now - 24L * 3600 * 1000);
        Date to = new Date(now + Math.max(1, years) * 365L * 24 * 3600 * 1000);
        ContentSigner signer = new JcaContentSignerBuilder("SHA256withRSA").build(kp.getPrivate());
        X509Certificate cert = new JcaX509CertificateConverter().getCertificate(
                new JcaX509v3CertificateBuilder(subject, BigInteger.valueOf(now), from, to, subject, kp.getPublic())
                        .build(signer));

        KeyStore ks = newStore(kind);
        ks.load(null, null);
        ks.setKeyEntry(alias, kp.getPrivate(), aliasPass.toCharArray(), new Certificate[]{cert});
        File out = new File(dir(), fileName);
        try (FileOutputStream os = new FileOutputStream(out)) { ks.store(os, storePass.toCharArray()); }
        return out;
    }

    private static String esc(String s) { return s.replace("\\", "\\\\").replace(",", "\\,").replace("+", "\\+").replace("\"", "\\\""); }
}
