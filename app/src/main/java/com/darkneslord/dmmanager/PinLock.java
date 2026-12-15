package com.darkneslord.dmmanager;

import android.app.AlertDialog;
import android.content.SharedPreferences;
import android.text.InputType;
import android.view.Gravity;
import android.widget.EditText;
import android.widget.LinearLayout;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.HashSet;
import java.util.Set;

/**
 * Gizli klasör PIN kilidi. PIN hiçbir yerde düz metin tutulmaz: rastgele bir "tuz" (salt) ile
 * birlikte SHA-256 özeti saklanır. Kilitli klasörler "lockedFolders" setinde tutulur; bir klasör
 * bu oturumda bir kez doğru PIN'le açıldıysa, uygulama kapanana kadar tekrar sorulmaz
 * (unlockedThisSession, sadece bellekte — kalıcı değil).
 */
final class PinLock {
    private PinLock() { }

    private static final Set<String> unlockedThisSession = new HashSet<>();

    static boolean hasPin(android.content.Context c) {
        return !Ui.prefs(c).getString("pinHash", "").isEmpty();
    }

    private static String hash(String pin, String salt) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] d = md.digest((salt + pin).getBytes("UTF-8"));
            StringBuilder sb = new StringBuilder();
            for (byte b : d) sb.append(String.format("%02x", b));
            return sb.toString();
        } catch (Exception e) { throw new RuntimeException(e); }
    }

    private static void savePin(android.content.Context c, String pin) {
        SecureRandom r = new SecureRandom();
        byte[] saltBytes = new byte[16];
        r.nextBytes(saltBytes);
        StringBuilder salt = new StringBuilder();
        for (byte b : saltBytes) salt.append(String.format("%02x", b));
        SharedPreferences.Editor e = Ui.prefs(c).edit();
        e.putString("pinSalt", salt.toString());
        e.putString("pinHash", hash(pin, salt.toString()));
        e.apply();
    }

    private static boolean checkPin(android.content.Context c, String pin) {
        SharedPreferences p = Ui.prefs(c);
        return hash(pin, p.getString("pinSalt", "")).equals(p.getString("pinHash", ""));
    }

    static Set<String> lockedFolders(android.content.Context c) {
        return new HashSet<>(Ui.prefs(c).getStringSet("lockedFolders", new HashSet<>()));
    }

    static boolean isLocked(android.content.Context c, String path) {
        return lockedFolders(c).contains(normalize(path));
    }

    private static String normalize(String path) {
        return path.endsWith("/") && path.length() > 1 ? path.substring(0, path.length() - 1) : path;
    }

    static void setLocked(android.content.Context c, String path, boolean locked) {
        Set<String> s = lockedFolders(c);
        if (locked) s.add(normalize(path)); else s.remove(normalize(path));
        Ui.prefs(c).edit().putStringSet("lockedFolders", s).apply();
        if (!locked) unlockedThisSession.remove(normalize(path));
    }

    /** path kilitli değilse ya da bu oturumda zaten açıldıysa direkt onUnlocked çalışır;
     *  aksi halde PIN sorulur, doğruysa oturum için açılır ve onUnlocked çalışır. */
    static void ensureUnlocked(MainActivity a, String path, Runnable onUnlocked) {
        String key = normalize(path);
        if (!isLocked(a, key) || unlockedThisSession.contains(key)) { onUnlocked.run(); return; }
        promptPin(a, "Gizli Klasör", "Devam etmek için PIN gir", pin -> {
            if (checkPin(a, pin)) { unlockedThisSession.add(key); onUnlocked.run(); }
            else Ui.toast(a, "Yanlış PIN");
        });
    }

    /** İlk kilitlemede PIN henüz yoksa önce oluşturulur (iki kez girilip doğrulanır), sonra onReady çalışır. */
    static void ensurePinThenLock(MainActivity a, String path, Runnable onReady) {
        if (hasPin(a)) { setLocked(a, path, true); onReady.run(); return; }
        promptPin(a, "PIN Oluştur", "Gizli klasörler için 4+ haneli bir PIN belirle", pin1 -> {
            if (pin1.length() < 4) { Ui.toast(a, "PIN en az 4 haneli olmalı"); return; }
            promptPin(a, "PIN Oluştur", "PIN'i tekrar gir", pin2 -> {
                if (!pin1.equals(pin2)) { Ui.toast(a, "PIN'ler uyuşmuyor"); return; }
                savePin(a, pin1);
                setLocked(a, path, true);
                Ui.toast(a, "PIN oluşturuldu, klasör gizlendi");
                onReady.run();
            });
        });
    }

    private interface PinCallback { void run(String pin); }

    private static void promptPin(MainActivity a, String title, String message, PinCallback cb) {
        EditText field = new EditText(a);
        field.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        field.setGravity(Gravity.CENTER);
        field.setTextSize(22);
        LinearLayout box = Ui.column(a);
        Ui.pad(box, 24, 8, 24, 0);
        box.addView(field);
        new AlertDialog.Builder(a)
                .setTitle(title)
                .setMessage(message)
                .setView(box)
                .setPositiveButton("Tamam", (d, w) -> cb.run(field.getText().toString().trim()))
                .setNegativeButton("İptal", null)
                .show();
    }
}
