#!/usr/bin/env python3
"""DM Manager eklentilerini üretir: python3 yap.py <çıktı klasörü>. Her eklenti kendi başına bir .mtp'dir."""
import json, os, sys, zipfile

P = []   # (kimlik, ad, açıklama, kaynak listesi, hedefler, gövde, ayarlar)
ENC = ["Kodla", "Çöz"]
CIP = ["Şifrele", "Çöz"]
HASH = ["Hesapla"]

def add(i, ad, aciklama, hedef, govde, ayar=(), kaynak=None):
    P.append((i, ad, aciklama, kaynak or [ad], hedef, govde, list(ayar)))

def inp(baslik, anahtar, varsayilan="", ipucu=""): return ("input", baslik, anahtar, varsayilan, ipucu)
def lst(baslik, anahtar, secenekler): return ("list", baslik, anahtar, secenekler)

# ---- kodlamalar ----
add("base64", "Base64", "Base64 kodlar ve çözer (standart ve URL güvenli).", ENC, r'''
    String run(String t, String s, boolean d) throws Exception {
        boolean url = s.endsWith("URL");
        if (d) {
            String x = t.replaceAll("\\s", "").replace('-', '+').replace('_', '/');
            return utf(java.util.Base64.getDecoder().decode(x));
        }
        java.util.Base64.Encoder e = url ? java.util.Base64.getUrlEncoder().withoutPadding() : java.util.Base64.getEncoder();
        return e.encodeToString(bytes(t));
    }''', kaynak=["Base64", "Base64 URL"])

add("base32", "Base32", "RFC 4648 Base32.", ENC, r'''
    String run(String t, String s, boolean d) throws Exception {
        String abc = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567";
        StringBuilder out = new StringBuilder();
        int buf = 0, bits = 0;
        if (!d) {
            for (byte b : bytes(t)) {
                buf = buf << 8 | (b & 255);
                bits += 8;
                while (bits >= 5) { out.append(abc.charAt(buf >>> (bits - 5) & 31)); bits -= 5; }
            }
            if (bits > 0) out.append(abc.charAt(buf << (5 - bits) & 31));
            while (out.length() % 8 != 0) out.append('=');
            return out.toString();
        }
        java.io.ByteArrayOutputStream o = new java.io.ByteArrayOutputStream();
        for (char c : t.replaceAll("[\\s=]", "").toUpperCase(java.util.Locale.ROOT).toCharArray()) {
            int v = abc.indexOf(c);
            if (v < 0) throw new IllegalArgumentException("Base32 olmayan karakter: " + c);
            buf = buf << 5 | v;
            bits += 5;
            if (bits >= 8) { o.write(buf >>> (bits - 8)); bits -= 8; }
        }
        return utf(o.toByteArray());
    }''')

add("base58", "Base58", "Bitcoin alfabesiyle Base58.", ENC, r'''
    String run(String t, String s, boolean d) throws Exception {
        String abc = "123456789ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz";
        java.math.BigInteger base = java.math.BigInteger.valueOf(58), n = java.math.BigInteger.ZERO;
        if (!d) {
            byte[] in = bytes(t);
            if (in.length > 8000) throw new IllegalArgumentException("Metin çok uzun");
            n = new java.math.BigInteger(1, in);
            StringBuilder out = new StringBuilder();
            while (n.signum() > 0) { java.math.BigInteger[] q = n.divideAndRemainder(base); out.append(abc.charAt(q[1].intValue())); n = q[0]; }
            for (int i = 0; i < in.length && in[i] == 0; i++) out.append('1');
            return out.reverse().toString();
        }
        String x = t.trim();
        if (x.length() > 11000) throw new IllegalArgumentException("Metin çok uzun");
        for (char c : x.toCharArray()) {
            int v = abc.indexOf(c);
            if (v < 0) throw new IllegalArgumentException("Base58 olmayan karakter: " + c);
            n = n.multiply(base).add(java.math.BigInteger.valueOf(v));
        }
        byte[] r = n.signum() == 0 ? new byte[0] : n.toByteArray();
        int skip = r.length > 1 && r[0] == 0 ? 1 : 0, zeros = 0;
        while (zeros < x.length() && x.charAt(zeros) == '1') zeros++;
        byte[] out = new byte[zeros + r.length - skip];
        System.arraycopy(r, skip, out, zeros, r.length - skip);
        return utf(out);
    }''')

add("base85", "Base85", "Ascii85 (Adobe) kodlaması.", ENC, r'''
    String run(String t, String s, boolean d) throws Exception {
        java.io.ByteArrayOutputStream o = new java.io.ByteArrayOutputStream();
        if (!d) {
            byte[] in = bytes(t);
            StringBuilder out = new StringBuilder();
            for (int i = 0; i < in.length; i += 4) {
                int n = Math.min(4, in.length - i);
                long v = 0;
                for (int k = 0; k < 4; k++) v = v << 8 | (k < n ? in[i + k] & 255 : 0);
                if (v == 0 && n == 4) { out.append('z'); continue; }
                char[] c = new char[5];
                for (int k = 4; k >= 0; k--) { c[k] = (char) ('!' + v % 85); v /= 85; }
                out.append(c, 0, n + 1);
            }
            return out.toString();
        }
        String x = t.trim();
        if (x.startsWith("<~")) x = x.substring(2);
        if (x.endsWith("~>")) x = x.substring(0, x.length() - 2);
        long v = 0;
        int n = 0;
        for (char c : x.toCharArray()) {
            if (Character.isWhitespace(c)) continue;
            if (c == 'z' && n == 0) { o.write(new byte[4]); continue; }
            if (c < '!' || c > 'u') throw new IllegalArgumentException("Base85 olmayan karakter: " + c);
            v = v * 85 + c - '!';
            if (++n == 5) { for (int k = 3; k >= 0; k--) o.write((int) (v >>> (8 * k))); v = 0; n = 0; }
        }
        if (n > 0) {
            for (int k = n; k < 5; k++) v = v * 85 + 84;
            for (int k = 3; k > 4 - n; k--) o.write((int) (v >>> (8 * k)));
        }
        return utf(o.toByteArray());
    }''')

add("hex", "Hex", "Onaltılık (Base16) kodlama.", ENC, r'''
    String run(String t, String s, boolean d) throws Exception { return d ? utf(unhex(t)) : hex(bytes(t)); }''')

def radix(i, ad, taban, genislik):
    add(i, ad, "Her baytı %s tabanında yazar." % taban, ENC, r'''
    String run(String t, String s, boolean d) throws Exception {
        if (!d) {
            StringBuilder out = new StringBuilder();
            for (byte b : bytes(t)) {
                String v = Integer.toString(b & 255, RADIX);
                while (v.length() < WIDTH) v = "0" + v;
                if (out.length() > 0) out.append(' ');
                out.append(v);
            }
            return out.toString();
        }
        java.io.ByteArrayOutputStream o = new java.io.ByteArrayOutputStream();
        for (String p : t.trim().split("[\\s,]+")) {
            int v = Integer.parseInt(p, RADIX);
            if (v < 0 || v > 255) throw new IllegalArgumentException("Bayt değil: " + p);
            o.write(v);
        }
        return utf(o.toByteArray());
    }'''.replace("RADIX", str(taban)).replace("WIDTH", str(genislik)))
radix("binary", "Binary", 2, 8)
radix("octal", "Octal", 8, 3)
radix("decimal", "Decimal ASCII", 10, 1)

add("url", "URL Kodlama", "%XX biçiminde URL kodlar ve çözer.", ENC, r'''
    String run(String t, String s, boolean d) throws Exception {
        return d ? java.net.URLDecoder.decode(t, "UTF-8") : java.net.URLEncoder.encode(t, "UTF-8").replace("+", "%20");
    }''')

add("html", "HTML Varlık", "&amp; ve &#...; dönüşümü.", ENC, r'''
    String run(String t, String s, boolean d) throws Exception {
        if (!d) {
            StringBuilder out = new StringBuilder();
            for (int i = 0; i < t.length(); ) {
                int c = t.codePointAt(i);
                i += Character.charCount(c);
                if (c == '&') out.append("&amp;");
                else if (c == '<') out.append("&lt;");
                else if (c == '>') out.append("&gt;");
                else if (c == '"') out.append("&quot;");
                else if (c == '\'') out.append("&#39;");
                else if (c > 126) out.append("&#").append(c).append(';');
                else out.appendCodePoint(c);
            }
            return out.toString();
        }
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("&(#[xX][0-9a-fA-F]{1,6}|#\\d{1,7}|amp|lt|gt|quot|apos|nbsp);").matcher(t);
        StringBuffer out = new StringBuffer();
        while (m.find()) {
            String g = m.group(1), r;
            if (g.charAt(0) == '#') {
                int c = g.charAt(1) == 'x' || g.charAt(1) == 'X' ? Integer.parseInt(g.substring(2), 16) : Integer.parseInt(g.substring(1));
                r = Character.isValidCodePoint(c) ? new String(Character.toChars(c)) : m.group();
            } else r = g.equals("amp") ? "&" : g.equals("lt") ? "<" : g.equals("gt") ? ">" : g.equals("quot") ? "\"" : g.equals("apos") ? "'" : " ";
            m.appendReplacement(out, java.util.regex.Matcher.quoteReplacement(r));
        }
        m.appendTail(out);
        return out.toString();
    }''')

add("unicode", "Unicode Kaçış", "\\uXXXX dönüşümü (smali metinleri için).", ENC, r'''
    String run(String t, String s, boolean d) throws Exception {
        StringBuilder out = new StringBuilder();
        if (!d) {
            for (char c : t.toCharArray()) {
                String h = Integer.toHexString(c);
                out.append('\\').append('u').append("0000".substring(h.length())).append(h);
            }
            return out.toString();
        }
        for (int i = 0; i < t.length(); i++) {
            if (t.charAt(i) == '\\' && i + 5 < t.length() && t.charAt(i + 1) == 'u' && t.substring(i + 2, i + 6).matches("[0-9a-fA-F]{4}")) {
                out.append((char) Integer.parseInt(t.substring(i + 2, i + 6), 16));
                i += 5;
            } else out.append(t.charAt(i));
        }
        return out.toString();
    }''')

add("morse", "Mors Alfabesi", "Harf ve rakamları mors koduna çevirir; kelimeler / ile ayrılır.", ENC, r'''
    String run(String t, String s, boolean d) throws Exception {
        String abc = "ABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789.,?!/=+-@:'\"()";
        String[] code = (".- -... -.-. -.. . ..-. --. .... .. .--- -.- .-.. -- -. --- .--. --.- .-. ... - ..- ...- .-- -..- -.-- --.. "
                + "----- .---- ..--- ...-- ....- ..... -.... --... ---.. ----. .-.-.- --..-- ..--.. -.-.-- -..-. -...- .-.-. -....- .--.-. ---... .----. .-..-. -.--. -.--.-").split(" ");
        StringBuilder out = new StringBuilder();
        if (!d) {
            String x = t.replace('ı', 'i').replace('İ', 'I').replace('ş', 's').replace('Ş', 'S').replace('ğ', 'g').replace('Ğ', 'G')
                    .replace('ü', 'u').replace('Ü', 'U').replace('ö', 'o').replace('Ö', 'O').replace('ç', 'c').replace('Ç', 'C').toUpperCase(java.util.Locale.ROOT);
            for (char c : x.toCharArray()) {
                int i = abc.indexOf(c);
                String v = Character.isWhitespace(c) ? "/" : i < 0 ? null : code[i];
                if (v == null) throw new IllegalArgumentException("Mors karşılığı yok: " + c);
                if (out.length() > 0) out.append(' ');
                out.append(v);
            }
            return out.toString();
        }
        java.util.List<String> codes = java.util.Arrays.asList(code);
        for (String p : t.trim().split("\\s+")) {
            if (p.equals("/")) { out.append(' '); continue; }
            int i = codes.indexOf(p);
            if (i < 0) throw new IllegalArgumentException("Bilinmeyen mors: " + p);
            out.append(abc.charAt(i));
        }
        return out.toString();
    }''')

add("gzip", "GZip Base64", "Metni GZip ile sıkıştırıp Base64 yazar.", ENC, r'''
    String run(String t, String s, boolean d) throws Exception {
        java.io.ByteArrayOutputStream o = new java.io.ByteArrayOutputStream();
        if (!d) {
            java.util.zip.GZIPOutputStream z = new java.util.zip.GZIPOutputStream(o);
            z.write(bytes(t));
            z.close();
            return java.util.Base64.getEncoder().encodeToString(o.toByteArray());
        }
        java.util.zip.GZIPInputStream z = new java.util.zip.GZIPInputStream(
                new java.io.ByteArrayInputStream(java.util.Base64.getDecoder().decode(t.replaceAll("\\s", ""))));
        byte[] b = new byte[4096];
        int n;
        while ((n = z.read(b)) > 0) {
            o.write(b, 0, n);
            if (o.size() > 4000000) throw new IllegalArgumentException("Sonuç çok büyük");
        }
        return utf(o.toByteArray());
    }''')

# ---- klasik şifreler (A-Z; diğer karakterler aynen kalır) ----
LETTERS = r'''
    static char shift(char c, int k) {
        if (c >= 'a' && c <= 'z') return (char) ('a' + ((c - 'a' + k) % 26 + 26) % 26);
        if (c >= 'A' && c <= 'Z') return (char) ('A' + ((c - 'A' + k) % 26 + 26) % 26);
        return c;
    }'''

add("caesar", "Sezar", "Harfleri seçilen sayı kadar kaydırır.", CIP, LETTERS + r'''
    String run(String t, String s, boolean d) throws Exception {
        int k = number("kaydirma", 3);
        StringBuilder out = new StringBuilder();
        for (char c : t.toCharArray()) out.append(shift(c, d ? -k : k));
        return out.toString();
    }''', [inp("Kaydırma sayısı", "kaydirma", "3")])

add("rot13", "ROT13", "Harfleri 13 kaydırır.", CIP, LETTERS + r'''
    String run(String t, String s, boolean d) throws Exception {
        StringBuilder out = new StringBuilder();
        for (char c : t.toCharArray()) out.append(shift(c, 13));
        return out.toString();
    }''')

add("rot47", "ROT47", "Görünen ASCII karakterleri 47 kaydırır.", CIP, r'''
    String run(String t, String s, boolean d) throws Exception {
        StringBuilder out = new StringBuilder();
        for (char c : t.toCharArray()) out.append(c >= 33 && c <= 126 ? (char) (33 + (c - 33 + 47) % 94) : c);
        return out.toString();
    }''')

add("atbash", "Atbash", "Alfabeyi ters çevirir (A↔Z).", CIP, r'''
    String run(String t, String s, boolean d) throws Exception {
        StringBuilder out = new StringBuilder();
        for (char c : t.toCharArray())
            out.append(c >= 'a' && c <= 'z' ? (char) ('z' - c + 'a') : c >= 'A' && c <= 'Z' ? (char) ('Z' - c + 'A') : c);
        return out.toString();
    }''')

add("vigenere", "Vigenere", "Anahtar kelimeyle kaydırma.", CIP, LETTERS + r'''
    String run(String t, String s, boolean d) throws Exception {
        String k = need("anahtar", "Anahtar kelime").toUpperCase(java.util.Locale.ROOT).replaceAll("[^A-Z]", "");
        if (k.isEmpty()) throw new IllegalArgumentException("Anahtarda A-Z harfi olmalı");
        StringBuilder out = new StringBuilder();
        int i = 0;
        for (char c : t.toCharArray()) {
            if (c >= 'a' && c <= 'z' || c >= 'A' && c <= 'Z') {
                int n = k.charAt(i++ % k.length()) - 'A';
                out.append(shift(c, d ? -n : n));
            } else out.append(c);
        }
        return out.toString();
    }''', [inp("Anahtar kelime", "anahtar")])

add("affine", "Affine", "(a·x + b) mod 26 şifresi.", CIP, r'''
    String run(String t, String s, boolean d) throws Exception {
        int a = number("a", 5), b = number("b", 8), inv = -1;
        for (int i = 1; i < 26; i++) if (((a % 26 + 26) % 26) * i % 26 == 1) inv = i;
        if (inv < 0) throw new IllegalArgumentException("a, 26 ile aralarında asal olmalı (1,3,5,7,9,11,15...)");
        StringBuilder out = new StringBuilder();
        for (char c : t.toCharArray()) {
            char base = c >= 'a' && c <= 'z' ? 'a' : c >= 'A' && c <= 'Z' ? 'A' : 0;
            if (base == 0) { out.append(c); continue; }
            int x = c - base, y = d ? inv * (x - b % 26 + 26) : a % 26 * x + b % 26;
            out.append((char) (base + (y % 26 + 26) % 26));
        }
        return out.toString();
    }''', [inp("a", "a", "5"), inp("b", "b", "8")])

add("railfence", "Rail Fence", "Zikzak sıralama şifresi.", CIP, r'''
    String run(String t, String s, boolean d) throws Exception {
        int rows = number("satir", 3), n = t.length();
        if (rows < 2) throw new IllegalArgumentException("Satır sayısı en az 2 olmalı");
        int cycle = 2 * (rows - 1);
        int[] order = new int[n];
        int k = 0;
        for (int r = 0; r < rows && k < n; r++)
            for (int i = 0; i < n; i++) {
                int m = i % cycle;
                if ((m < rows ? m : cycle - m) == r) order[k++] = i;
            }
        char[] out = new char[n];
        for (int i = 0; i < n; i++) if (d) out[order[i]] = t.charAt(i); else out[i] = t.charAt(order[i]);
        return new String(out);
    }''', [inp("Satır sayısı", "satir", "3")])

add("bacon", "Bacon", "Her harfi 5 adet A/B ile yazar.", CIP, r'''
    String run(String t, String s, boolean d) throws Exception {
        StringBuilder out = new StringBuilder();
        if (!d) {
            for (char c : t.toUpperCase(java.util.Locale.ROOT).toCharArray()) {
                if (c == ' ') { out.append("/ "); continue; }
                if (c < 'A' || c > 'Z') continue;
                for (int i = 4; i >= 0; i--) out.append(((c - 'A') >> i & 1) == 0 ? 'A' : 'B');
                out.append(' ');
            }
            return out.toString().trim();
        }
        for (String p : t.trim().toUpperCase(java.util.Locale.ROOT).split("\\s+")) {
            if (p.equals("/")) { out.append(' '); continue; }
            if (!p.matches("([AB]{5})+")) throw new IllegalArgumentException("5'li A/B grubu değil: " + p);
            for (int i = 0; i < p.length(); i += 5) out.append((char) ('A' + Integer.parseInt(p.substring(i, i + 5).replace('A', '0').replace('B', '1'), 2)));
        }
        return out.toString();
    }''')

add("a1z26", "A1Z26", "Harfleri alfabe sırasına çevirir (A=1).", ENC, r'''
    String run(String t, String s, boolean d) throws Exception {
        StringBuilder out = new StringBuilder();
        if (!d) {
            for (char c : t.toUpperCase(java.util.Locale.ROOT).toCharArray()) {
                if (c == ' ') out.append(" / ");
                else if (c >= 'A' && c <= 'Z') {
                    if (out.length() > 0 && out.charAt(out.length() - 1) != ' ') out.append('-');
                    out.append(c - 'A' + 1);
                }
            }
            return out.toString();
        }
        for (String word : t.trim().split("/")) {
            if (out.length() > 0) out.append(' ');
            for (String p : word.trim().split("[-\\s]+")) {
                int v = Integer.parseInt(p);
                if (v < 1 || v > 26) throw new IllegalArgumentException("1-26 arası olmalı: " + p);
                out.append((char) ('A' + v - 1));
            }
        }
        return out.toString();
    }''')

add("ters", "Ters Çevir", "Metni sondan başa yazar.", CIP, r'''
    String run(String t, String s, boolean d) throws Exception { return new StringBuilder(t).reverse().toString(); }''')

add("xor", "XOR", "Anahtarla XOR; şifreli metin Hex ya da Base64.", CIP, r'''
    String run(String t, String s, boolean d) throws Exception {
        byte[] k = key("anahtar", "Anahtar"), in = d ? read(t) : bytes(t);
        for (int i = 0; i < in.length; i++) in[i] ^= k[i % k.length];
        return d ? utf(in) : write(in);
    }''', [inp("Anahtar (hex:0a1b... de olur)", "anahtar"), lst("Şifreli metin biçimi", "bicim", ["Base64", "Hex"])])

# ---- blok ve akış şifreleri ----
def block(i, ad, alg, blok, uzunluk, aciklama, gcm=False):
    modlar = ["CBC", "ECB", "CTR"] + (["GCM"] if gcm else [])
    add(i, ad, aciklama, CIP, r'''
    String run(String t, String s, boolean d) throws Exception {
        byte[] k = key("anahtar", "Anahtar");
        SIZES
        String mode = pref("mod", "CBC"), pad = pref("dolgu", "PKCS5Padding");
        boolean stream = mode.equals("CTR") || mode.equals("GCM");
        javax.crypto.Cipher c = javax.crypto.Cipher.getInstance("ALG/" + mode + "/" + (stream ? "NoPadding" : pad));
        javax.crypto.spec.SecretKeySpec spec = new javax.crypto.spec.SecretKeySpec(k, "ALG");
        int op = d ? javax.crypto.Cipher.DECRYPT_MODE : javax.crypto.Cipher.ENCRYPT_MODE;
        if (mode.equals("ECB")) c.init(op, spec);
        else {
            int size = mode.equals("GCM") ? 12 : BLOCK;
            String text = pref("iv", "");
            byte[] iv = new byte[size];
            if (!text.isEmpty()) {
                byte[] v = text.startsWith("hex:") ? unhex(text.substring(4)) : bytes(text);
                if (mode.equals("GCM")) iv = v;
                else if (v.length != size) throw new IllegalArgumentException("IV " + size + " bayt olmalı");
                else iv = v;
            }
            java.security.spec.AlgorithmParameterSpec p = mode.equals("GCM")
                    ? new javax.crypto.spec.GCMParameterSpec(128, iv) : new javax.crypto.spec.IvParameterSpec(iv);
            c.init(op, spec, p);
        }
        return d ? utf(c.doFinal(read(t))) : write(c.doFinal(bytes(t)));
    }'''.replace("ALG", alg).replace("BLOCK", str(blok)).replace("SIZES", uzunluk),
        [inp("Anahtar (hex:0a1b... de olur)", "anahtar"), lst("Mod", "mod", modlar),
         lst("Dolgu (CBC/ECB)", "dolgu", ["PKCS5Padding", "NoPadding"]),
         inp("IV (boşsa sıfır; hex: de olur)", "iv"), lst("Şifreli metin biçimi", "bicim", ["Base64", "Hex"])])

block("aes", "AES", "AES", 16, 'if (k.length != 16 && k.length != 24 && k.length != 32) throw new IllegalArgumentException("AES anahtarı 16, 24 ya da 32 bayt olmalı");', "AES şifreleme ve çözme (CBC, ECB, CTR, GCM).", True)
block("des", "DES", "DES", 8, 'if (k.length != 8) throw new IllegalArgumentException("DES anahtarı 8 bayt olmalı");', "DES şifreleme ve çözme.")
block("tripledes", "3DES", "DESede", 8, 'if (k.length != 24) throw new IllegalArgumentException("3DES anahtarı 24 bayt olmalı");', "Triple DES şifreleme ve çözme.")
block("blowfish", "Blowfish", "Blowfish", 8, 'if (k.length < 4 || k.length > 56) throw new IllegalArgumentException("Blowfish anahtarı 4-56 bayt olmalı");', "Blowfish şifreleme ve çözme.")

add("aesparola", "AES Parola", "Yalnız parolayla güvenli şifreleme (AES-256-GCM).", CIP, r'''
    String run(String t, String s, boolean d) throws Exception {
        char[] pass = need("parola", "Parola").toCharArray();
        byte[] head = new byte[28], data = null;
        if (d) {
            byte[] in = java.util.Base64.getDecoder().decode(t.replaceAll("\\s", ""));
            if (in.length < 44) throw new IllegalArgumentException("Bu eklentinin ürettiği bir metin değil");
            System.arraycopy(in, 0, head, 0, 28);
            data = java.util.Arrays.copyOfRange(in, 28, in.length);
        } else new java.security.SecureRandom().nextBytes(head);
        byte[] k = javax.crypto.SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(
                new javax.crypto.spec.PBEKeySpec(pass, java.util.Arrays.copyOfRange(head, 0, 16), 120000, 256)).getEncoded();
        javax.crypto.Cipher c = javax.crypto.Cipher.getInstance("AES/GCM/NoPadding");
        c.init(d ? javax.crypto.Cipher.DECRYPT_MODE : javax.crypto.Cipher.ENCRYPT_MODE, new javax.crypto.spec.SecretKeySpec(k, "AES"),
                new javax.crypto.spec.GCMParameterSpec(128, java.util.Arrays.copyOfRange(head, 16, 28)));
        if (d) return utf(c.doFinal(data));
        byte[] out = c.doFinal(bytes(t)), all = java.util.Arrays.copyOf(head, 28 + out.length);
        System.arraycopy(out, 0, all, 28, out.length);
        return java.util.Base64.getEncoder().encodeToString(all);
    }''', [inp("Parola", "parola")])

add("rc4", "RC4", "RC4 akış şifresi.", CIP, r'''
    String run(String t, String s, boolean d) throws Exception {
        byte[] k = key("anahtar", "Anahtar"), in = d ? read(t) : bytes(t);
        int[] box = new int[256];
        for (int i = 0; i < 256; i++) box[i] = i;
        for (int i = 0, j = 0; i < 256; i++) {
            j = (j + box[i] + (k[i % k.length] & 255)) & 255;
            int x = box[i]; box[i] = box[j]; box[j] = x;
        }
        for (int n = 0, i = 0, j = 0; n < in.length; n++) {
            i = (i + 1) & 255;
            j = (j + box[i]) & 255;
            int x = box[i]; box[i] = box[j]; box[j] = x;
            in[n] ^= box[(box[i] + box[j]) & 255];
        }
        return d ? utf(in) : write(in);
    }''', [inp("Anahtar (hex:0a1b... de olur)", "anahtar"), lst("Şifreli metin biçimi", "bicim", ["Base64", "Hex"])])

add("chacha20", "ChaCha20", "ChaCha20 (RFC 8439): 32 bayt anahtar, 12 bayt nonce.", CIP, r'''
    static int le(byte[] b, int i) { return b[i] & 255 | (b[i + 1] & 255) << 8 | (b[i + 2] & 255) << 16 | (b[i + 3] & 255) << 24; }

    static void quarter(int[] x, int a, int b, int c, int d) {
        x[a] += x[b]; x[d] = Integer.rotateLeft(x[d] ^ x[a], 16);
        x[c] += x[d]; x[b] = Integer.rotateLeft(x[b] ^ x[c], 12);
        x[a] += x[b]; x[d] = Integer.rotateLeft(x[d] ^ x[a], 8);
        x[c] += x[d]; x[b] = Integer.rotateLeft(x[b] ^ x[c], 7);
    }

    static byte[] chacha(byte[] key, byte[] nonce, int counter, byte[] in) {
        int[] s = new int[16];
        s[0] = 0x61707865; s[1] = 0x3320646e; s[2] = 0x79622d32; s[3] = 0x6b206574;
        for (int i = 0; i < 8; i++) s[4 + i] = le(key, 4 * i);
        for (int i = 0; i < 3; i++) s[13 + i] = le(nonce, 4 * i);
        byte[] out = new byte[in.length];
        for (int off = 0; off < in.length; off += 64) {
            s[12] = counter++;
            int[] x = s.clone();
            for (int r = 0; r < 10; r++) {
                quarter(x, 0, 4, 8, 12); quarter(x, 1, 5, 9, 13); quarter(x, 2, 6, 10, 14); quarter(x, 3, 7, 11, 15);
                quarter(x, 0, 5, 10, 15); quarter(x, 1, 6, 11, 12); quarter(x, 2, 7, 8, 13); quarter(x, 3, 4, 9, 14);
            }
            for (int i = 0; i < 64 && off + i < in.length; i++)
                out[off + i] = (byte) (in[off + i] ^ (x[i / 4] + s[i / 4]) >>> (8 * (i % 4)));
        }
        return out;
    }

    String run(String t, String s, boolean d) throws Exception {
        byte[] k = key("anahtar", "Anahtar");
        if (k.length != 32) throw new IllegalArgumentException("Anahtar 32 bayt olmalı");
        String text = pref("nonce", "");
        byte[] nonce = text.isEmpty() ? new byte[12] : text.startsWith("hex:") ? unhex(text.substring(4)) : bytes(text);
        if (nonce.length != 12) throw new IllegalArgumentException("Nonce 12 bayt olmalı");
        byte[] out = chacha(k, nonce, number("sayac", 1), d ? read(t) : bytes(t));
        return d ? utf(out) : write(out);
    }''', [inp("Anahtar (hex:0a1b... de olur)", "anahtar"), inp("Nonce (boşsa sıfır)", "nonce"), inp("Sayaç başlangıcı", "sayac", "1"),
           lst("Şifreli metin biçimi", "bicim", ["Base64", "Hex"])])

add("xxtea", "XXTEA", "Oyun ve uygulamalarda sık görülen XXTEA.", CIP, r'''
    static int[] ints(byte[] b, boolean length) {
        int n = (b.length + 3) / 4;
        int[] r = new int[length ? n + 1 : n];
        for (int i = 0; i < b.length; i++) r[i / 4] |= (b[i] & 255) << (8 * (i % 4));
        if (length) r[n] = b.length;
        return r;
    }

    static void tea(int[] v, int[] k, boolean d) {
        int n = v.length - 1, rounds = 6 + 52 / (n + 1), sum = d ? rounds * 0x9E3779B9 : 0, y, z, p;
        if (n < 1) return;
        y = v[0];
        z = v[n];
        while (rounds-- > 0) {
            if (!d) sum += 0x9E3779B9;
            int e = sum >>> 2 & 3;
            if (d) {
                for (p = n; p >= 0; p--) {
                    z = v[p > 0 ? p - 1 : n];
                    y = v[p] -= ((z >>> 5 ^ y << 2) + (y >>> 3 ^ z << 4)) ^ ((sum ^ y) + (k[p & 3 ^ e] ^ z));
                }
                sum -= 0x9E3779B9;
            } else {
                for (p = 0; p <= n; p++) {
                    y = v[p < n ? p + 1 : 0];
                    z = v[p] += ((z >>> 5 ^ y << 2) + (y >>> 3 ^ z << 4)) ^ ((sum ^ y) + (k[p & 3 ^ e] ^ z));
                }
            }
        }
    }

    String run(String t, String s, boolean d) throws Exception {
        byte[] raw = java.util.Arrays.copyOf(key("anahtar", "Anahtar"), 16);
        byte[] in = d ? read(t) : bytes(t);
        if (in.length == 0) return "";
        if (d && (in.length < 8 || in.length % 4 != 0)) throw new IllegalArgumentException("XXTEA verisi değil");
        int[] v = ints(in, !d);
        tea(v, ints(raw, false), d);
        int n = v.length * 4;
        if (d) {
            int m = v[v.length - 1];
            if (m < n - 7 || m > n - 4) throw new IllegalArgumentException("Anahtar yanlış ya da veri bozuk");
            n = m;
        }
        byte[] out = new byte[n];
        for (int i = 0; i < n; i++) out[i] = (byte) (v[i / 4] >>> (8 * (i % 4)));
        return d ? utf(out) : write(out);
    }''', [inp("Anahtar (hex:0a1b... de olur)", "anahtar"), lst("Şifreli metin biçimi", "bicim", ["Base64", "Hex"])])

add("rsa", "RSA", "Genel anahtarla şifreler, özel anahtarla çözer (Base64 anahtar).", CIP, r'''
    static byte[] pem(String s) {
        return java.util.Base64.getDecoder().decode(s.replaceAll("-----[^-]+-----", "").replaceAll("\\s", ""));
    }

    String run(String t, String s, boolean d) throws Exception {
        javax.crypto.Cipher c = javax.crypto.Cipher.getInstance("RSA/ECB/" + pref("dolgu", "PKCS1Padding"));
        java.security.KeyFactory f = java.security.KeyFactory.getInstance("RSA");
        if (d) {
            c.init(javax.crypto.Cipher.DECRYPT_MODE, f.generatePrivate(new java.security.spec.PKCS8EncodedKeySpec(pem(need("ozel", "Özel anahtar")))));
            return utf(c.doFinal(read(t)));
        }
        c.init(javax.crypto.Cipher.ENCRYPT_MODE, f.generatePublic(new java.security.spec.X509EncodedKeySpec(pem(need("genel", "Genel anahtar")))));
        return write(c.doFinal(bytes(t)));
    }''', [inp("Genel anahtar (X.509)", "genel"), inp("Özel anahtar (PKCS#8)", "ozel"),
           lst("Dolgu", "dolgu", ["PKCS1Padding", "OAEPWithSHA-1AndMGF1Padding"]), lst("Şifreli metin biçimi", "bicim", ["Base64", "Hex"])])

# ---- özetler (geri çözülemez) ----
for i, ad, alg in (("md5", "MD5", "MD5"), ("sha1", "SHA-1", "SHA-1"), ("sha256", "SHA-256", "SHA-256"), ("sha512", "SHA-512", "SHA-512")):
    add(i, ad, ad + " özeti. Özetler geri çözülemez.", HASH, r'''
    String run(String t, String s, boolean d) throws Exception { return hex(java.security.MessageDigest.getInstance("ALG").digest(bytes(t))); }'''.replace("ALG", alg))

add("crc32", "CRC32", "CRC32 sağlama değeri.", HASH, r'''
    String run(String t, String s, boolean d) throws Exception {
        java.util.zip.CRC32 c = new java.util.zip.CRC32();
        c.update(bytes(t));
        String h = Long.toHexString(c.getValue());
        return "00000000".substring(h.length()) + h;
    }''')

add("hmac", "HMAC", "Anahtarlı özet (MD5, SHA-1, SHA-256, SHA-512).", HASH, r'''
    String run(String t, String s, boolean d) throws Exception {
        String alg = "Hmac" + s.substring(5).replace("-", "");
        javax.crypto.Mac m = javax.crypto.Mac.getInstance(alg);
        m.init(new javax.crypto.spec.SecretKeySpec(key("anahtar", "Anahtar"), alg));
        return hex(m.doFinal(bytes(t)));
    }''', [inp("Anahtar (hex:0a1b... de olur)", "anahtar")], kaynak=["HMAC-SHA-256", "HMAC-SHA-1", "HMAC-SHA-512", "HMAC-MD5"])

# ---- çeviri ----
WEB = r'''
    static String send(String url, String type, String auth, String body) throws Exception {
        java.net.HttpURLConnection c = (java.net.HttpURLConnection) new java.net.URL(url).openConnection();
        c.setConnectTimeout(10000);
        c.setReadTimeout(60000);
        c.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 14)");
        if (auth != null) c.setRequestProperty("Authorization", auth);
        c.setRequestMethod("POST");
        c.setDoOutput(true);
        c.setRequestProperty("Content-Type", type);
        try {
            java.io.OutputStream o = c.getOutputStream();
            o.write(bytes(body));
            o.close();
            int code = c.getResponseCode();
            if (code == 401) throw new java.io.IOException("API anahtarı geçersiz (401)");
            if (code == 402) throw new java.io.IOException("Hesapta bakiye yok (402)");
            if (code == 429) throw new java.io.IOException("Çok fazla istek; biraz sonra dene (429)");
            if (code >= 400) throw new java.io.IOException("Sunucu isteği reddetti (" + code + ")");
            java.io.InputStream in = c.getInputStream();
            java.io.ByteArrayOutputStream r = new java.io.ByteArrayOutputStream();
            byte[] b = new byte[4096];
            int n;
            while ((n = in.read(b)) > 0 && r.size() < 2000000) r.write(b, 0, n);
            in.close();
            return utf(r.toByteArray());
        } finally {
            c.disconnect();
        }
    }

    static String form(String s) throws Exception { return java.net.URLEncoder.encode(s, "UTF-8"); }'''

LANG = ["tr", "en", "de", "fr", "es", "it", "pt", "ru", "uk", "ar", "fa", "az", "uz", "kk", "el", "bg", "ro", "pl", "cs", "hu", "nl",
        "sv", "no", "da", "fi", "sr", "hr", "sq", "ka", "hy", "he", "hi", "bn", "th", "vi", "id", "ms", "zh", "ja", "ko"]

def translator(i, ad, aciklama, govde, ayar=()):
    P.append((i, ad, aciklama, ["auto"] + LANG, LANG, WEB + govde, list(ayar)))

translator("google", "Google Çeviri", "Google'ın ücretsiz çeviri adresi (anahtar gerekmez).", r'''
    String run(String t, String from, String to) throws Exception {
        String lang = to.equals("zh") ? "zh-CN" : to.equals("he") ? "iw" : to;
        String src = from.equals("zh") ? "zh-CN" : from.equals("he") ? "iw" : from;
        org.json.JSONArray parts = new org.json.JSONArray(send("https://translate.googleapis.com/translate_a/single?client=gtx&dt=t&sl="
                + src + "&tl=" + lang, "application/x-www-form-urlencoded", null, "q=" + form(t))).getJSONArray(0);
        StringBuilder r = new StringBuilder();
        for (int i = 0; i < parts.length(); i++) r.append(parts.getJSONArray(i).getString(0));
        return r.toString();
    }''')

translator("yandex", "Yandex Çeviri", "Yandex çevirisi. Anahtarsız adres resmî değildir; anahtar girilirse Yandex Cloud kullanılır.", r'''
    String run(String t, String from, String to) throws Exception {
        String key = pref("anahtar", "").trim();
        if (!key.isEmpty()) {
            org.json.JSONObject body = new org.json.JSONObject().put("targetLanguageCode", to).put("texts", new org.json.JSONArray().put(t));
            if (!from.equals("auto")) body.put("sourceLanguageCode", from);
            String folder = pref("klasor", "").trim();
            if (!folder.isEmpty()) body.put("folderId", folder);
            return new org.json.JSONObject(send("https://translate.api.cloud.yandex.net/translate/v2/translate", "application/json",
                    "Api-Key " + key, body.toString())).getJSONArray("translations").getJSONObject(0).getString("text");
        }
        String id = java.util.UUID.randomUUID().toString().replace("-", "");
        String lang = from.equals("auto") ? to : from + "-" + to;
        org.json.JSONObject r = new org.json.JSONObject(send("https://translate.yandex.net/api/v1/tr.json/translate?srv=android&id=" + id + "-0-0",
                "application/x-www-form-urlencoded", null, "lang=" + form(lang) + "&text=" + form(t)));
        return r.getJSONArray("text").getString(0);
    }''', [inp("Yandex Cloud API anahtarı (isteğe bağlı)", "anahtar"), inp("Klasör kimliği (folderId)", "klasor")])

translator("deepseek", "DeepSeek Çeviri", "DeepSeek API ile çeviri. Kendi API anahtarını ayarlardan gir (ücretlidir).", r'''
    String run(String t, String from, String to) throws Exception {
        String key = pref("anahtar", "").trim();
        if (key.isEmpty()) throw new IllegalArgumentException("Eklenti Yöneticisi > DeepSeek Çeviri > Ayarlar'dan API anahtarını gir");
        String language = new java.util.Locale(to).getDisplayLanguage(java.util.Locale.ENGLISH);
        String system = "You are a translation engine. Translate the user's text into " + language
                + ". Reply with the translation only. Keep placeholders such as %s and %1$d, tags and line breaks unchanged.";
        org.json.JSONObject body = new org.json.JSONObject().put("model", pref("model", "deepseek-flash")).put("stream", false)
                .put("thinking", new org.json.JSONObject().put("type", "disabled"))
                .put("messages", new org.json.JSONArray()
                        .put(new org.json.JSONObject().put("role", "system").put("content", system))
                        .put(new org.json.JSONObject().put("role", "user").put("content", t)));
        return new org.json.JSONObject(send("https://api.deepseek.com/chat/completions", "application/json", "Bearer " + key, body.toString()))
                .getJSONArray("choices").getJSONObject(0).getJSONObject("message").getString("content").trim();
    }''', [inp("DeepSeek API anahtarı", "anahtar"), lst("Model", "model", ["deepseek-flash", "deepseek-v4-pro"])])

# ---- şablon ----
HELPERS = r'''
    static byte[] bytes(String s) throws Exception { return s.getBytes("UTF-8"); }

    static String utf(byte[] b) throws Exception { return new String(b, "UTF-8"); }

    static String hex(byte[] b) {
        StringBuilder r = new StringBuilder();
        for (byte x : b) r.append(Character.forDigit((x & 255) >> 4, 16)).append(Character.forDigit(x & 15, 16));
        return r.toString();
    }

    static byte[] unhex(String s) {
        String x = s.replaceAll("(?i)0x|[\\s:,]", "");
        if (x.length() % 2 != 0) throw new IllegalArgumentException("Hex uzunluğu çift olmalı");
        byte[] r = new byte[x.length() / 2];
        for (int i = 0; i < r.length; i++) {
            int a = Character.digit(x.charAt(2 * i), 16), b = Character.digit(x.charAt(2 * i + 1), 16);
            if (a < 0 || b < 0) throw new IllegalArgumentException("Geçersiz hex");
            r[i] = (byte) (a * 16 + b);
        }
        return r;
    }

    String pref(String key, String fallback) { return getContext().getPreferences().getString(key, fallback); }

    String need(String key, String label) {
        String v = pref(key, "");
        if (v.isEmpty()) throw new IllegalArgumentException("Eklenti ayarlarından gir: " + label);
        return v;
    }

    int number(String key, int fallback) {
        String v = pref(key, "").trim();
        return v.isEmpty() ? fallback : Integer.parseInt(v);
    }

    byte[] key(String name, String label) throws Exception {
        String v = need(name, label);
        byte[] r = v.startsWith("hex:") ? unhex(v.substring(4)) : bytes(v);
        if (r.length == 0) throw new IllegalArgumentException(label + " boş");
        return r;
    }

    byte[] read(String s) throws Exception {
        return pref("bicim", "Base64").equals("Hex") ? unhex(s) : java.util.Base64.getDecoder().decode(s.replaceAll("\\s", ""));
    }

    String write(byte[] b) { return pref("bicim", "Base64").equals("Hex") ? hex(b) : java.util.Base64.getEncoder().encodeToString(b); }'''

def j(s): return '"' + s.replace('\\', '\\\\').replace('"', '\\"') + '"'
def arr(v): return "java.util.Arrays.asList(%s)" % ", ".join(map(j, v))

def engine(i, ad, aciklama, kaynak, hedef, govde, ayar):
    ceviri = kaynak[0] == "auto"
    call = "run(text, source, target)" if ceviri else 'run(text, source, target.equals("Çöz"))'
    return '''package dm.%s;

import bin.mt.plugin.api.translation.BaseTranslationEngine;
import java.io.IOException;
import java.util.List;

/** %s */
public class Motor extends BaseTranslationEngine {
    @Override public String name() { return %s; }
    @Override public List<String> loadSourceLanguages() { return %s; }
    @Override public List<String> loadTargetLanguages(String source) { return %s; }

    @Override public String translate(String text, String source, String target) throws IOException {
        try {
            return %s;
        } catch (IOException e) {
            throw e;
        } catch (javax.crypto.BadPaddingException e) {
            throw new IOException("Çözülemedi: anahtar, IV ya da mod yanlış");
        } catch (Exception e) {
            throw new IOException(e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage());
        }
    }
%s
%s
}
''' % (i, aciklama.replace(chr(92), ""), j(ad), arr(kaynak), arr(hedef), call, HELPERS, govde)

def screen(i, ayar):
    rows = []
    for a in ayar:
        if a[0] == "input":
            _, t, k, v, h = a
            rows.append("        b.addInput(%s, %s)%s;" % (j(t), j(k), ".defaultValue(%s)" % j(v) if v else ""))
        else:
            _, t, k, opts = a
            rows.append("        b.addList(%s, %s).defaultValue(%s)%s;" % (j(t), j(k), j(opts[0]), "".join(".addItem(%s, %s)" % (j(o), j(o)) for o in opts)))
    return '''package dm.%s;

import bin.mt.plugin.api.MTPluginContext;
import bin.mt.plugin.api.preference.PluginPreference;

public class Ayar implements PluginPreference {
    @Override public void onBuild(MTPluginContext context, Builder b) {
%s
    }
}
''' % (i, "\n".join(rows))

def build(out):
    os.makedirs(out, exist_ok=True)
    made, index = [], {}
    for p in P:
        i, ad, aciklama, kaynak, hedef, govde, ayar = p
        files = {"manifest.json": '{"pluginSdkVersion":2,"pluginID":"dm.%s","versionCode":1,"versionName":"v1","name":%s,"description":%s,"interfaces":["dm.%s.Motor"]%s}'
                 % (i, j(ad), j(aciklama), i, ',"mainPreference":"dm.%s.Ayar"' % i if ayar else ""),
                 "src/dm/%s/Motor.java" % i: engine(*p)}
        if ayar: files["src/dm/%s/Ayar.java" % i] = screen(i, ayar)
        path = os.path.join(out, "%s.mtp" % i)
        with zipfile.ZipFile(path, "w") as z:
            # sabit tarih: içerik değişmedikçe dosya (ve GitHub'daki sha) aynı kalır
            for n, c in files.items():
                z.writestr(zipfile.ZipInfo(n, (2026, 1, 1, 0, 0, 0)), c, zipfile.ZIP_DEFLATED)
        index["%s.mtp" % i] = {"id": "dm." + i, "name": ad, "version": "v1", "description": aciklama}
        made.append(path)
    with zipfile.ZipFile(os.path.join(out, "DM-Eklentiler.zip"), "w") as z:
        for m in made: z.write(m, os.path.basename(m))
    with open(os.path.join(out, "index.json"), "w", encoding="utf-8") as f:
        json.dump(index, f, ensure_ascii=False, indent=1)
    print(len(made), "eklenti")

if __name__ == "__main__": build(sys.argv[1])
