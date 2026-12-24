package com.darkneslord.dmmanager;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import javax.crypto.Cipher;
import javax.crypto.spec.SecretKeySpec;

/** Metin kodlayıcı/şifre motoru: tek yön ve çift yön dönüşümler. Anahtar gerektirenler için key kullanılır. */
final class Codec {

    /** Kullanılabilir kodlayıcılar ve anahtar/geri-çevrilebilirlik durumu. */
    public static final String[] NAMES = {
            "Base64", "Base32", "Hex (Base16)", "Base58", "Binary", "Octal", "Decimal",
            "URL", "Unicode", "ROT13", "Caesar", "Atbash", "Vigenere", "Morse", "Reverse",
            "XOR", "AES", "MD5", "SHA-1", "SHA-256", "SHA-512"
    };

    static boolean needsKey(String n) { return n.equals("Caesar") || n.equals("Vigenere") || n.equals("XOR") || n.equals("AES"); }
    static boolean reversible(String n) { return !(n.startsWith("MD5") || n.startsWith("SHA")); }

    static String encode(String name, String s, String key) throws Exception {
        switch (name) {
            case "Base64": return b64(s.getBytes(StandardCharsets.UTF_8));
            case "Base32": return base32(s.getBytes(StandardCharsets.UTF_8));
            case "Hex (Base16)": return hex(s.getBytes(StandardCharsets.UTF_8));
            case "Base58": return base58(s.getBytes(StandardCharsets.UTF_8));
            case "Binary": return radix(s, 2, 8);
            case "Octal": return radix(s, 8, 3);
            case "Decimal": return radix(s, 10, 0);
            case "URL": return url(s);
            case "Unicode": return unicode(s);
            case "ROT13": return caesar(s, 13);
            case "Caesar": return caesar(s, intKey(key));
            case "Atbash": return atbash(s);
            case "Vigenere": return vigenere(s, key, true);
            case "Morse": return morse(s);
            case "Reverse": return new StringBuilder(s).reverse().toString();
            case "XOR": return hex(xor(s.getBytes(StandardCharsets.UTF_8), key));
            case "AES": return b64(aes(Cipher.ENCRYPT_MODE, s.getBytes(StandardCharsets.UTF_8), key));
            case "MD5": return hex(digest("MD5", s));
            case "SHA-1": return hex(digest("SHA-1", s));
            case "SHA-256": return hex(digest("SHA-256", s));
            case "SHA-512": return hex(digest("SHA-512", s));
        }
        return s;
    }

    static String decode(String name, String s, String key) throws Exception {
        switch (name) {
            case "Base64": return new String(ub64(s), StandardCharsets.UTF_8);
            case "Base32": return new String(unbase32(s), StandardCharsets.UTF_8);
            case "Hex (Base16)": return new String(unhex(s), StandardCharsets.UTF_8);
            case "Base58": return new String(unbase58(s), StandardCharsets.UTF_8);
            case "Binary": return unradix(s, 2);
            case "Octal": return unradix(s, 8);
            case "Decimal": return unradix(s, 10);
            case "URL": return java.net.URLDecoder.decode(s, "UTF-8");
            case "Unicode": return deUnicode(s);
            case "ROT13": return caesar(s, 13);
            case "Caesar": return caesar(s, 26 - (intKey(key) % 26));
            case "Atbash": return atbash(s);
            case "Vigenere": return vigenere(s, key, false);
            case "Morse": return unmorse(s);
            case "Reverse": return new StringBuilder(s).reverse().toString();
            case "XOR": return new String(xor(unhex(s), key), StandardCharsets.UTF_8);
            case "AES": return new String(aes(Cipher.DECRYPT_MODE, ub64(s), key), StandardCharsets.UTF_8);
        }
        return s;
    }

    // ---- base64 / hex ----
    private static String b64(byte[] b) { return android.util.Base64.encodeToString(b, android.util.Base64.NO_WRAP); }
    private static byte[] ub64(String s) { return android.util.Base64.decode(s.trim(), android.util.Base64.DEFAULT); }

    static String hex(byte[] b) {
        StringBuilder sb = new StringBuilder();
        for (byte x : b) sb.append(String.format("%02x", x & 0xff));
        return sb.toString();
    }
    static byte[] unhex(String s) {
        s = s.replaceAll("[^0-9a-fA-F]", "");
        byte[] out = new byte[s.length() / 2];
        for (int i = 0; i < out.length; i++) out[i] = (byte) Integer.parseInt(s.substring(i * 2, i * 2 + 2), 16);
        return out;
    }

    // ---- base32 (RFC4648) ----
    private static final String B32 = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567";
    private static String base32(byte[] b) {
        StringBuilder sb = new StringBuilder();
        int buf = 0, bits = 0;
        for (byte x : b) {
            buf = (buf << 8) | (x & 0xff); bits += 8;
            while (bits >= 5) { bits -= 5; sb.append(B32.charAt((buf >> bits) & 31)); }
        }
        if (bits > 0) sb.append(B32.charAt((buf << (5 - bits)) & 31));
        return sb.toString();
    }
    private static byte[] unbase32(String s) {
        s = s.trim().replace("=", "").toUpperCase();
        java.io.ByteArrayOutputStream o = new java.io.ByteArrayOutputStream();
        int buf = 0, bits = 0;
        for (char c : s.toCharArray()) {
            int v = B32.indexOf(c); if (v < 0) continue;
            buf = (buf << 5) | v; bits += 5;
            if (bits >= 8) { bits -= 8; o.write((buf >> bits) & 0xff); }
        }
        return o.toByteArray();
    }

    // ---- base58 ----
    private static final String B58 = "123456789ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz";
    private static String base58(byte[] b) {
        java.math.BigInteger x = new java.math.BigInteger(1, b), base = java.math.BigInteger.valueOf(58);
        StringBuilder sb = new StringBuilder();
        while (x.signum() > 0) { java.math.BigInteger[] qr = x.divideAndRemainder(base); sb.append(B58.charAt(qr[1].intValue())); x = qr[0]; }
        for (byte z : b) { if (z == 0) sb.append('1'); else break; }
        return sb.reverse().toString();
    }
    private static byte[] unbase58(String s) {
        java.math.BigInteger x = java.math.BigInteger.ZERO, base = java.math.BigInteger.valueOf(58);
        for (char c : s.trim().toCharArray()) { int v = B58.indexOf(c); if (v < 0) continue; x = x.multiply(base).add(java.math.BigInteger.valueOf(v)); }
        byte[] bytes = x.toByteArray();
        int lead = 0; for (char c : s.toCharArray()) { if (c == '1') lead++; else break; }
        int skip = (bytes.length > 1 && bytes[0] == 0) ? 1 : 0;
        byte[] out = new byte[lead + bytes.length - skip];
        System.arraycopy(bytes, skip, out, lead, bytes.length - skip);
        return out;
    }

    // ---- sayı tabanları ----
    private static String radix(String s, int base, int pad) {
        StringBuilder sb = new StringBuilder();
        for (byte x : s.getBytes(StandardCharsets.UTF_8)) {
            String t = Integer.toString(x & 0xff, base);
            if (pad > 0) while (t.length() < pad) t = "0" + t;
            sb.append(t).append(' ');
        }
        return sb.toString().trim();
    }
    private static String unradix(String s, int base) {
        String[] parts = s.trim().split("\\s+");
        byte[] b = new byte[parts.length];
        int n = 0;
        for (String p : parts) { if (p.isEmpty()) continue; b[n++] = (byte) Integer.parseInt(p, base); }
        return new String(b, 0, n, StandardCharsets.UTF_8);
    }

    // ---- url / unicode ----
    private static String url(String s) throws Exception { return java.net.URLEncoder.encode(s, "UTF-8"); }
    private static String unicode(String s) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < s.length(); i++) sb.append(String.format("\\u%04x", (int) s.charAt(i)));
        return sb.toString();
    }
    private static String deUnicode(String s) {
        StringBuilder sb = new StringBuilder();
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("\\\\u([0-9a-fA-F]{4})").matcher(s);
        while (m.find()) sb.append((char) Integer.parseInt(m.group(1), 16));
        return sb.length() == 0 ? s : sb.toString();
    }

    // ---- caesar / atbash / vigenere ----
    private static String caesar(String s, int k) {
        k = ((k % 26) + 26) % 26;
        StringBuilder sb = new StringBuilder();
        for (char c : s.toCharArray()) {
            if (c >= 'a' && c <= 'z') sb.append((char) ('a' + (c - 'a' + k) % 26));
            else if (c >= 'A' && c <= 'Z') sb.append((char) ('A' + (c - 'A' + k) % 26));
            else sb.append(c);
        }
        return sb.toString();
    }
    private static String atbash(String s) {
        StringBuilder sb = new StringBuilder();
        for (char c : s.toCharArray()) {
            if (c >= 'a' && c <= 'z') sb.append((char) ('z' - (c - 'a')));
            else if (c >= 'A' && c <= 'Z') sb.append((char) ('Z' - (c - 'A')));
            else sb.append(c);
        }
        return sb.toString();
    }
    private static String vigenere(String s, String key, boolean enc) {
        if (key == null || key.isEmpty()) return s;
        key = key.toLowerCase().replaceAll("[^a-z]", "");
        if (key.isEmpty()) return s;
        StringBuilder sb = new StringBuilder();
        int ki = 0;
        for (char c : s.toCharArray()) {
            int k = key.charAt(ki % key.length()) - 'a';
            if (!enc) k = 26 - k;
            if (c >= 'a' && c <= 'z') { sb.append((char) ('a' + (c - 'a' + k) % 26)); ki++; }
            else if (c >= 'A' && c <= 'Z') { sb.append((char) ('A' + (c - 'A' + k) % 26)); ki++; }
            else sb.append(c);
        }
        return sb.toString();
    }

    // ---- morse ----
    private static final Map<Character, String> MORSE = new LinkedHashMap<>();
    static {
        String[] m = {"a.-","b-...","c-.-.","d-..","e.","f..-.","g--.","h....","i..","j.---","k-.-","l.-..","m--",
                "n-.","o---","p.--.","q--.-","r.-.","s...","t-","u..-","v...-","w.--","x-..-","y-.--","z--..",
                "0-----","1.----","2..---","3...--","4....-","5.....","6-....","7--...","8---..","9----."};
        for (String e : m) MORSE.put(e.charAt(0), e.substring(1));
    }
    private static String morse(String s) {
        StringBuilder sb = new StringBuilder();
        for (char c : s.toLowerCase().toCharArray()) {
            if (c == ' ') sb.append("/ ");
            else { String code = MORSE.get(c); if (code != null) sb.append(code).append(' '); }
        }
        return sb.toString().trim();
    }
    private static String unmorse(String s) {
        StringBuilder sb = new StringBuilder();
        for (String tok : s.trim().split(" ")) {
            if (tok.equals("/")) { sb.append(' '); continue; }
            for (Map.Entry<Character, String> e : MORSE.entrySet()) if (e.getValue().equals(tok)) { sb.append(e.getKey()); break; }
        }
        return sb.toString();
    }

    // ---- xor / aes / hash ----
    private static byte[] xor(byte[] data, String key) {
        byte[] k = (key == null || key.isEmpty() ? "dm" : key).getBytes(StandardCharsets.UTF_8);
        byte[] out = new byte[data.length];
        for (int i = 0; i < data.length; i++) out[i] = (byte) (data[i] ^ k[i % k.length]);
        return out;
    }
    private static byte[] aes(int mode, byte[] data, String key) throws Exception {
        byte[] k = MessageDigest.getInstance("SHA-256").digest((key == null ? "" : key).getBytes(StandardCharsets.UTF_8));
        Cipher c = Cipher.getInstance("AES/ECB/PKCS5Padding");
        c.init(mode, new SecretKeySpec(k, "AES"));
        return c.doFinal(data);
    }
    private static byte[] digest(String algo, String s) throws Exception {
        return MessageDigest.getInstance(algo).digest(s.getBytes(StandardCharsets.UTF_8));
    }
    private static int intKey(String key) { try { return Integer.parseInt(key.trim()); } catch (Exception e) { return 3; } }

    static List<String> names() { return Arrays.asList(NAMES); }
}
