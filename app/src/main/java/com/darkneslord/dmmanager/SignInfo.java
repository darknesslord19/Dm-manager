package com.darkneslord.dmmanager;

import android.app.Activity;
import android.app.AlertDialog;
import android.widget.*;
import com.android.apksig.ApkVerifier;
import com.android.apksig.apk.MinSdkVersionException;
import java.io.File;
import java.security.MessageDigest;
import java.security.cert.X509Certificate;
import java.security.interfaces.RSAPublicKey;
import java.text.SimpleDateFormat;
import java.util.*;

/** "İmza bilgileri" penceresi: sertifika, özetler, karşılaştırma. */
final class SignInfo {
    private SignInfo() { }

    private static final class Data {
        String schemes;
        boolean verified;
        X509Certificate cert;
        byte[] encoded;
    }

    private static Data read(File apk) throws Exception {
        ApkVerifier.Result r;
        try { r = new ApkVerifier.Builder(apk).build().verify(); }
        catch (MinSdkVersionException e) { r = new ApkVerifier.Builder(apk).setMinCheckedPlatformVersion(21).build().verify(); }
        Data d = new Data();
        d.schemes = ApkInfo.schemes(apk);
        d.verified = r.isVerified();
        if (r.getSignerCertificates().isEmpty()) throw new java.io.IOException("İmza sertifikası bulunamadı");
        d.cert = r.getSignerCertificates().get(0);
        d.encoded = d.cert.getEncoded();
        return d;
    }

    private static String digest(String algorithm, byte[] data, boolean colon, boolean upper) {
        try {
            StringBuilder s = new StringBuilder();
            for (byte b : MessageDigest.getInstance(algorithm).digest(data)) {
                if (colon && s.length() > 0) s.append(':');
                s.append(String.format("%02x", b & 0xff));
            }
            return upper ? s.toString().toUpperCase(Locale.ROOT) : s.toString();
        } catch (java.security.NoSuchAlgorithmException e) {
            return "";
        }
    }

    static void open(Activity a, File apk) {
        Ui.task(a, () -> read(apk), d -> { if (d != null) show(a, apk, d); });
    }

    private static void show(Activity a, File apk, Data d) {
        SimpleDateFormat date = new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US);
        LinearLayout box = Ui.column(a);
        Ui.pad(box, 24, 6, 24, 6);
        String key = d.cert.getPublicKey().getAlgorithm();
        if (d.cert.getPublicKey() instanceof RSAPublicKey)
            key += " • " + ((RSAPublicKey) d.cert.getPublicKey()).getModulus().bitLength() + " bit";
        row(a, box, "Dosya", apk.getName());
        row(a, box, "Şema", d.schemes);
        row(a, box, "Durum", d.verified ? "Doğrulama başarılı" : "Doğrulama başarısız");
        row(a, box, "Algoritma", d.cert.getSigAlgName());
        TextView publicKey = row(a, box, "Açık anahtar", key + " ›");
        ((LinearLayout) publicKey.getParent()).setOnClickListener(v -> detail(a, "Açık anahtar", d.cert.getPublicKey().toString()));
        row(a, box, "Geçerlilik başlangıcı", date.format(d.cert.getNotBefore()));
        row(a, box, "Geçerlilik bitişi", date.format(d.cert.getNotAfter()));
        row(a, box, "Sahip", d.cert.getSubjectX500Principal().getName());
        int hash = Arrays.hashCode(d.encoded);
        java.util.zip.CRC32 crc = new java.util.zip.CRC32();
        crc.update(d.encoded);
        row(a, box, "HASH", String.format("0x%08X\n(%d)", hash, hash));
        row(a, box, "CRC32", String.format("0x%08X\n(%d)", (int) crc.getValue(), (int) crc.getValue()));
        TextView md5 = row(a, box, "MD5", ""), sha1 = row(a, box, "SHA1", ""), sha256 = row(a, box, "SHA256", "");
        LinearLayout format = new LinearLayout(a);
        Ui.pad(format, 0, 8, 0, 4);
        format.addView(Ui.text(a, "Format", 15, Ui.tx(a)), new LinearLayout.LayoutParams(Ui.dp(a, 150), -2));
        LinearLayout toggles = Ui.column(a);
        Switch colon = new Switch(a), upper = new Switch(a);
        colon.setText("Sütun ekle  ");
        upper.setText("Büyük harf  ");
        upper.setChecked(true);
        toggles.addView(colon);
        toggles.addView(upper);
        format.addView(toggles);
        box.addView(format);
        Runnable fill = () -> {
            md5.setText(digest("MD5", d.encoded, colon.isChecked(), upper.isChecked()));
            sha1.setText(digest("SHA-1", d.encoded, colon.isChecked(), upper.isChecked()));
            sha256.setText(digest("SHA-256", d.encoded, colon.isChecked(), upper.isChecked()));
        };
        colon.setOnCheckedChangeListener((v, on) -> fill.run());
        upper.setOnCheckedChangeListener((v, on) -> fill.run());
        fill.run();
        ScrollView scroll = new ScrollView(a);
        scroll.addView(box);
        AlertDialog dialog = new AlertDialog.Builder(a).setTitle("İmza bilgileri").setView(scroll)
                .setPositiveButton("Kapat", null).setNegativeButton("Karşılaştırma", null).setNeutralButton("Veriyi görüntüle", null).show();
        dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setOnClickListener(v ->
                Chooser.pick(a, apk.getParentFile(), "Karşılaştırılacak APK", f -> Pane.ext(f.getName()).equals("apk"), other ->
                        Ui.task(a, () -> read(other), o -> {
                            if (o == null) return;
                            boolean same = Arrays.equals(o.encoded, d.encoded);
                            Ui.message(a, same ? "İmzalar aynı" : "İmzalar FARKLI",
                                    apk.getName() + "\n" + digest("SHA-256", d.encoded, false, true)
                                            + "\n\n" + other.getName() + "\n" + digest("SHA-256", o.encoded, false, true));
                        })));
        dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v -> detail(a, "Sertifika", d.cert.toString()
                + "\n-----BEGIN CERTIFICATE-----\n" + android.util.Base64.encodeToString(d.encoded, android.util.Base64.DEFAULT) + "-----END CERTIFICATE-----"));
    }

    private static void detail(Activity a, String title, String text) {
        TextView t = Ui.text(a, text, 12, Ui.tx(a));
        t.setTextIsSelectable(true);
        Ui.pad(t, 20, 8, 20, 8);
        ScrollView s = new ScrollView(a);
        s.addView(t);
        new AlertDialog.Builder(a).setTitle(title).setView(s).setPositiveButton("Kapat", null).show();
    }

    private static TextView row(Activity a, LinearLayout box, String name, String value) {
        LinearLayout r = new LinearLayout(a);
        Ui.pad(r, 0, 7, 0, 7);
        Ui.ripple(r);
        r.addView(Ui.text(a, name, 15, Ui.tx(a)), new LinearLayout.LayoutParams(Ui.dp(a, 150), -2));
        TextView v = Ui.text(a, value, 14, Ui.mu(a));
        r.addView(v, new LinearLayout.LayoutParams(0, -2, 1));
        r.setOnClickListener(x -> {
            a.getSystemService(android.content.ClipboardManager.class).setPrimaryClip(android.content.ClipData.newPlainText(name, v.getText()));
            Ui.toast(a, name + " kopyalandı");
        });
        box.addView(r);
        return v;
    }
}
