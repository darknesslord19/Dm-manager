package com.darkneslord.dmmanager;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Satır tabanlı fark (Myers O(ND) algoritması). Karşılaştırma isteğe bağlı olarak normalleştirilmiş
 * satırlarla yapılır; gösterilen metin her zaman özgün satırdır.
 */
final class Diff {
    private Diff() { }

    static final int SAME = 0, DEL = 1, ADD = 2;

    /** Bir fark satırı: tür, eski satır no (1'den, yoksa 0), yeni satır no, metin. */
    static final class Line {
        final int kind, oldNo, newNo;
        final String text;
        Line(int kind, int oldNo, int newNo, String text) { this.kind = kind; this.oldNo = oldNo; this.newNo = newNo; this.text = text; }
    }

    static List<Line> lines(String a, String b) { return lines(split(a), split(b), null, null); }

    static String[] split(String s) {
        if (s.isEmpty()) return new String[0];
        String[] r = s.split("\n", -1);
        if (r.length > 0 && r[r.length - 1].isEmpty()) r = Arrays.copyOf(r, r.length - 1);
        return r;
    }

    /** ka/kb: karşılaştırma anahtarları (normalleştirilmiş satırlar); null ise satırın kendisi. */
    static List<Line> lines(String[] a, String[] b, String[] ka, String[] kb) {
        String[] x = ka == null ? a : ka, y = kb == null ? b : kb;
        // ortak baş ve son kısımları ayır (büyük dosyalarda hız için)
        int start = 0, endA = x.length, endB = y.length;
        while (start < endA && start < endB && x[start].equals(y[start])) start++;
        while (endA > start && endB > start && x[endA - 1].equals(y[endB - 1])) { endA--; endB--; }
        List<Line> out = new ArrayList<>();
        for (int i = 0; i < start; i++) out.add(new Line(SAME, i + 1, i + 1, a[i]));
        List<int[]> ops = myers(x, start, endA, y, start, endB);
        for (int[] op : ops) {
            if (op[0] == SAME) out.add(new Line(SAME, op[1] + 1, op[2] + 1, a[op[1]]));
            else if (op[0] == DEL) out.add(new Line(DEL, op[1] + 1, 0, a[op[1]]));
            else out.add(new Line(ADD, 0, op[2] + 1, b[op[2]]));
        }
        for (int i = endA, j = endB; i < x.length; i++, j++) out.add(new Line(SAME, i + 1, j + 1, a[i]));
        return out;
    }

    /** {tür, eski indeks, yeni indeks} listesi. Çok büyük farklarda basit satır eşlemesine düşer. */
    private static List<int[]> myers(String[] a, int a0, int a1, String[] b, int b0, int b1) {
        int n = a1 - a0, m = b1 - b0, max = n + m;
        List<int[]> ops = new ArrayList<>();
        if (n == 0) { for (int j = b0; j < b1; j++) ops.add(new int[]{ADD, -1, j}); return ops; }
        if (m == 0) { for (int i = a0; i < a1; i++) ops.add(new int[]{DEL, i, -1}); return ops; }
        // iz: her d adımında yalnızca k = -d..d aralığı saklanır (toplam ~D² tamsayı); D en fazla 6000
        int limit = Math.min(max, 2500), off = max;  // bellek güvenliği (iz ~ D² tamsayı)
        int[] v;
        try { v = new int[2 * max + 3]; }
        catch (OutOfMemoryError e) { return allChanged(a0, a1, b0, b1); }
        List<int[]> trace = new ArrayList<>();
        int found = -1;
        try {
        for (int d = 0; d <= limit; d++) {
            int[] snap = new int[2 * d + 1];
            for (int k = -d; k <= d; k++) snap[k + d] = v[off + k];
            trace.add(snap);
            for (int k = -d; k <= d; k += 2) {
                int xx = (k == -d || (k != d && v[off + k - 1] < v[off + k + 1])) ? v[off + k + 1] : v[off + k - 1] + 1;
                int yy = xx - k;
                while (xx < n && yy < m && a[a0 + xx].equals(b[b0 + yy])) { xx++; yy++; }
                v[off + k] = xx;
                if (xx >= n && yy >= m) { found = d; break; }
            }
            if (found >= 0) break;
        }
        } catch (OutOfMemoryError e) { return allChanged(a0, a1, b0, b1); }
        if (found < 0) return allChanged(a0, a1, b0, b1); // çok farklı / sınır aşıldı
        int xx = n, yy = m;
        List<int[]> rev = new ArrayList<>();
        for (int d = found; d > 0; d--) {
            int[] vv = trace.get(d);
            int k = xx - yy;
            int prevK = (k == -d || (k != d && vv[k - 1 + d] < vv[k + 1 + d])) ? k + 1 : k - 1;
            int px = vv[prevK + d], py = px - prevK;
            while (xx > px && yy > py) { rev.add(new int[]{SAME, a0 + xx - 1, b0 + yy - 1}); xx--; yy--; }
            if (xx == px) rev.add(new int[]{ADD, -1, b0 + yy - 1}); else rev.add(new int[]{DEL, a0 + xx - 1, -1});
            xx = px; yy = py;
        }
        while (xx > 0 && yy > 0) { rev.add(new int[]{SAME, a0 + xx - 1, b0 + yy - 1}); xx--; yy--; }
        for (int i = rev.size() - 1; i >= 0; i--) ops.add(rev.get(i));
        return ops;
    }

    /** Tümü değişmiş say: eski hepsi silindi, yeni hepsi eklendi. */
    private static List<int[]> allChanged(int a0, int a1, int b0, int b1) {
        List<int[]> ops = new ArrayList<>();
        for (int i = a0; i < a1; i++) ops.add(new int[]{DEL, i, -1});
        for (int j = b0; j < b1; j++) ops.add(new int[]{ADD, -1, j});
        return ops;
    }

    /** Değişen blok sayısı. */
    static int hunks(List<Line> l) {
        int n = 0;
        boolean in = false;
        for (Line x : l) { boolean ch = x.kind != SAME; if (ch && !in) n++; in = ch; }
        return n;
    }

    static int count(List<Line> l, int kind) { int n = 0; for (Line x : l) if (x.kind == kind) n++; return n; }

    // ---- smali normalleştirme (DEX karşılaştırma seçenekleri) ----

    static final int IGNORE_DEBUG = 1, IGNORE_OPT = 2, IGNORE_REGS = 4, IGNORE_NOP = 8, IGNORE_LABELS = 16, IGNORE_RES_ID = 32;

    private static final java.util.regex.Pattern LABEL = java.util.regex.Pattern.compile(":([a-z_]+)_[0-9a-f]+\\b");
    private static final java.util.regex.Pattern RES_ID = java.util.regex.Pattern.compile("0x7f[0-9a-f]{6}\\b");

    /** Seçeneklere göre yok sayılan satırlar boş anahtar ("") olur ve ardından atılır. */
    static String normalize(String line, int flags) {
        String t = line.trim();
        if ((flags & IGNORE_DEBUG) != 0 && (t.startsWith(".line ") || t.startsWith(".local ") || t.startsWith(".end local") || t.startsWith(".restart local")
                || t.startsWith(".prologue") || t.startsWith(".epilogue") || t.startsWith(".source ") || t.startsWith(".param ") || t.equals(".end param"))) return "";
        if ((flags & IGNORE_REGS) != 0 && (t.startsWith(".registers ") || t.startsWith(".locals "))) return "";
        if ((flags & IGNORE_NOP) != 0 && t.equals("nop")) return "";
        if ((flags & IGNORE_OPT) != 0) t = t.replace("-quick", "").replace("/jumbo", "").replaceAll("^(invoke-[a-z]+)/range", "$1");
        if ((flags & IGNORE_LABELS) != 0) t = LABEL.matcher(t).replaceAll(":$1");
        if ((flags & IGNORE_RES_ID) != 0) t = RES_ID.matcher(t).replaceAll("0x7f??????");
        return t.isEmpty() ? "" : t;
    }

    /** Yok sayılan satırlar atılmış (metin, anahtar) çifti. */
    static String[][] filtered(String text, int flags) {
        String[] all = split(text);
        List<String> keep = new ArrayList<>(), keys = new ArrayList<>();
        for (String l : all) {
            String k = normalize(l, flags);
            if (k.isEmpty() && !l.trim().isEmpty()) continue;
            keep.add(l);
            keys.add(k);
        }
        return new String[][]{keep.toArray(new String[0]), keys.toArray(new String[0])};
    }

    static boolean sameSmali(String a, String b, int flags) {
        return Arrays.equals(filtered(a, flags)[1], filtered(b, flags)[1]);
    }
}
