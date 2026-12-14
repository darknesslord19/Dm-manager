import bin.mt.plugin.api.LocalString;
import bin.mt.plugin.api.MTPluginContext;
import bin.mt.plugin.api.translation.BaseTranslationEngine;
import java.util.*;

/** Eklentileri bilgisayarda dener: gidiş-dönüş ve bilinen değerler. "ag" verilirse çeviriler de denenir. */
public class Dene {
    static final Map<String, String> prefs = new HashMap<>();
    static int fail, ok;

    static BaseTranslationEngine load(String id) throws Exception {
        BaseTranslationEngine e = (BaseTranslationEngine) Class.forName("dm." + id + ".Motor").getDeclaredConstructor().newInstance();
        e.attach(new MTPluginContext() {
            public android.content.Context getContext() { return null; }
            public android.content.SharedPreferences getPreferences() { return (k, d) -> prefs.getOrDefault(k, d); }
            public LocalString getLocalString() { return k -> k; }
            public LocalString getAssetLocalString(String n) { return k -> k; }
            public String getString(String k) { return k; }
        });
        return e;
    }

    static void set(String... kv) {
        prefs.clear();
        for (int i = 0; i < kv.length; i += 2) prefs.put(kv[i], kv[i + 1]);
    }

    static void check(boolean good, String what) {
        if (good) ok++;
        else { fail++; System.out.println("HATA " + what); }
    }

    static void round(String id, String text) {
        try {
            BaseTranslationEngine e = load(id);
            for (String s : e.loadSourceLanguages()) {
                List<String> t = e.loadTargetLanguages(s);
                String a = e.translate(text, s, t.get(0));
                if (t.size() > 1) check(e.translate(a, s, t.get(1)).equals(text), id + " " + s + " " + prefs + " -> " + a);
                else check(a.length() >= 8, id);
            }
        } catch (Exception x) { check(false, id + " " + prefs + " " + x); }
    }

    static void is(String id, String source, String target, String in, String want) {
        try {
            String got = load(id).translate(in, source, target);
            check(got.equals(want), id + ": " + got + " != " + want);
        } catch (Exception x) { check(false, id + " " + x); }
    }

    public static void main(String[] args) throws Exception {
        String tr = "Merhaba Dünya! şğİ 123 <a&b> \"x\" 😀";
        for (String id : "base64 base32 base58 base85 hex binary octal decimal url html unicode gzip rot13 rot47 atbash ters".split(" ")) {
            set();
            for (String t : new String[]{tr, "a", "ab", "abc", "abcd", "abcde"}) round(id, t);
        }
        set(); round("morse", "MERHABA DUNYA 42"); round("bacon", "MERHABA DUNYA"); round("a1z26", "MERHABA DUNYA");
        set(); round("caesar", tr); round("affine", tr); round("railfence", tr);
        set("anahtar", "Limon"); round("vigenere", tr);
        for (String f : new String[]{"Base64", "Hex"}) {
            set("anahtar", "gizli", "bicim", f); round("xor", tr); round("rc4", tr); round("xxtea", tr); round("xxtea", "a");
            for (String mode : new String[]{"CBC", "ECB", "CTR", "GCM"}) {
                set("anahtar", "0123456789abcdef", "mod", mode, "bicim", f); round("aes", tr);
                if (mode.equals("GCM")) continue;
                set("anahtar", "01234567", "mod", mode, "bicim", f); round("des", tr); round("blowfish", tr);
                set("anahtar", "0123456789abcdefghijklmn", "mod", mode, "bicim", f); round("tripledes", tr);
            }
            set("anahtar", "0123456789abcdef0123456789abcdef", "bicim", f); round("chacha20", tr);
        }
        set("parola", "çok gizli"); round("aesparola", tr);
        java.security.KeyPairGenerator g = java.security.KeyPairGenerator.getInstance("RSA");
        g.initialize(2048);
        java.security.KeyPair k = g.generateKeyPair();
        set("genel", Base64.getEncoder().encodeToString(k.getPublic().getEncoded()), "ozel", Base64.getEncoder().encodeToString(k.getPrivate().getEncoded()));
        round("rsa", "merhaba");
        set(); for (String id : "md5 sha1 sha256 sha512 crc32".split(" ")) round(id, "abc");
        set("anahtar", "key"); round("hmac", "abc");

        set();
        is("base64", "Base64", "Kodla", "posta", "cG9zdGE=");
        is("base32", "Base32", "Kodla", "foobar", "MZXW6YTBOI======");
        is("base58", "Base58", "Kodla", "Hello World!", "2NEpo7TZRRrLZSi2U");
        is("base85", "Base85", "Kodla", "Man ", "9jqo^");
        is("md5", "MD5", "Hesapla", "abc", "900150983cd24fb0d6963f7d28e17f72");
        is("sha256", "SHA-256", "Hesapla", "abc", "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad");
        is("crc32", "CRC32", "Hesapla", "123456789", "cbf43926");
        is("railfence", "Rail Fence", "Şifrele", "WEAREDISCOVEREDFLEEATONCE", "WECRLTEERDSOEEFEAOCAIVDEN");
        set("anahtar", "LEMON"); is("vigenere", "Vigenere", "Şifrele", "ATTACKATDAWN", "LXFOPVEFRNHR");
        set("anahtar", "Key", "bicim", "Hex"); is("rc4", "RC4", "Şifrele", "Plaintext", "bbf316e8d940af0ad3");
        set("anahtar", "key"); is("hmac", "HMAC-SHA-256", "Hesapla", "The quick brown fox jumps over the lazy dog", "f7bc83f430538424b13298e6aa6fb143ef4d59a14946175997479dbc2d1a3cd8");
        // RFC 8439 2.4.2
        set("anahtar", "hex:000102030405060708090a0b0c0d0e0f101112131415161718191a1b1c1d1e1f", "nonce", "hex:000000000000004a00000000", "bicim", "Hex");
        try {
            String c = load("chacha20").translate("Ladies and Gentlemen of the class of '99", "ChaCha20", "Şifrele");
            check(c.startsWith("6e2e359a2568f98041ba0728dd0d6981e97e7aec1d4360c2"), "chacha20 " + c);
        } catch (Exception x) { check(false, "chacha20 " + x); }

        if (args.length > 0) {
            for (String id : new String[]{"google", "yandex", "deepseek"}) {
                set();
                if (id.equals("deepseek")) set("anahtar", "sk-gecersiz");
                try {
                    System.out.println(id + ": " + load(id).translate("Good morning, how are you?", "auto", "tr"));
                } catch (Exception x) { System.out.println(id + " yanıtı: " + x.getMessage()); }
            }
        }
        System.out.println("geçen " + ok + ", hatalı " + fail);
    }
}
