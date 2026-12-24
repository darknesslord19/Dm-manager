package com.darkneslord.dmmanager;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.GZIPInputStream;

/**
 * Yerleşik Material Design Icons (MDI) kaynağı: assets/mdi.tsv.gz içinden
 * ikon adı → SVG path verisini yükler; path'i android Path'e çevirip çizer,
 * PNG/Vektör/SVG olarak dışa aktarır.
 */
final class IconLib {
    static List<String> names;
    private static Map<String, String> data;

    static synchronized void load(Context c) {
        if (names != null && !names.isEmpty()) return;
        names = new ArrayList<>();
        data = new HashMap<>();
        android.content.res.AssetManager am = c.getApplicationContext().getAssets();
        // Derleme .gz'i açıp düz koyabiliyor; her iki adı da dene.
        try (BufferedReader r = reader(am)) {
            if (r == null) return;
            for (String line; (line = r.readLine()) != null; ) {
                int t = line.indexOf('\t');
                if (t < 0) continue;
                String n = line.substring(0, t);
                String d = line.substring(t + 1);
                int sep = d.indexOf('\u0001');
                if (sep >= 0) d = d.substring(0, sep);
                names.add(n);
                data.put(n, d);
            }
        } catch (Exception ignored) { }
    }

    private static BufferedReader reader(android.content.res.AssetManager am) {
        try { return new BufferedReader(new InputStreamReader(am.open("mdi.tsv"), "UTF-8")); } catch (Exception e) { }
        try { return new BufferedReader(new InputStreamReader(new GZIPInputStream(am.open("mdi.tsv.gz")), "UTF-8")); } catch (Exception e) { }
        return null;
    }

    static String pathData(String name) { return data == null ? null : data.get(name); }

    /** Adı içinde geçenleri süzer (boşsa tümü). */
    static List<String> filter(String q) {
        if (names == null) return new ArrayList<>();
        if (q == null || q.trim().isEmpty()) return names;
        String s = q.trim().toLowerCase();
        List<String> out = new ArrayList<>();
        for (String n : names) if (n.contains(s)) out.add(n);
        return out;
    }

    // ---- çizim ----

    static Bitmap render(String d, int size, int color) {
        Path p = parse(d);
        Bitmap bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas cv = new Canvas(bmp);
        float sc = size / 24f;
        Matrix m = new Matrix();
        m.setScale(sc, sc);
        p.transform(m);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setColor(color);
        paint.setStyle(Paint.Style.FILL);
        cv.drawPath(p, paint);
        return bmp;
    }

    static String vectorXml(String d, int w, int h, int color) {
        return "<vector xmlns:android=\"http://schemas.android.com/apk/res/android\"\n" +
                "    android:width=\"" + w + "dp\"\n" +
                "    android:height=\"" + h + "dp\"\n" +
                "    android:viewportWidth=\"24\"\n" +
                "    android:viewportHeight=\"24\">\n" +
                "  <path android:fillColor=\"" + hex(color) + "\"\n" +
                "        android:pathData=\"" + d + "\"/>\n" +
                "</vector>\n";
    }

    static String svg(String d, int color) {
        return "<svg xmlns=\"http://www.w3.org/2000/svg\" width=\"24\" height=\"24\" viewBox=\"0 0 24 24\">" +
                "<path fill=\"" + hexRgb(color) + "\" d=\"" + d + "\"/></svg>\n";
    }

    private static String hex(int c) { return String.format("#%08X", c); }
    private static String hexRgb(int c) { return String.format("#%06X", c & 0xffffff); }

    // ---- SVG path -> android Path ----

    static Path parse(String d) {
        Path path = new Path();
        P p = new P(d);
        float cx = 0, cy = 0, sx = 0, sy = 0;   // geçerli nokta, alt-yol başlangıcı
        float lastC2x = 0, lastC2y = 0;          // önceki kübik kontrol (S için)
        float lastQx = 0, lastQy = 0;            // önceki quad kontrol (T için)
        char prev = 0;
        char cmd = 0;
        while (p.more()) {
            p.ws();
            char c = p.peek();
            if (Character.isLetter(c)) { cmd = c; p.i++; }
            else if (cmd == 0) break;
            boolean rel = Character.isLowerCase(cmd);
            char u = Character.toUpperCase(cmd);
            switch (u) {
                case 'M': {
                    float x = p.num(), y = p.num();
                    if (rel) { x += cx; y += cy; }
                    path.moveTo(x, y); cx = x; cy = y; sx = x; sy = y;
                    cmd = rel ? 'l' : 'L';
                    break;
                }
                case 'L': {
                    float x = p.num(), y = p.num();
                    if (rel) { x += cx; y += cy; }
                    path.lineTo(x, y); cx = x; cy = y;
                    break;
                }
                case 'H': {
                    float x = p.num(); if (rel) x += cx;
                    path.lineTo(x, cy); cx = x;
                    break;
                }
                case 'V': {
                    float y = p.num(); if (rel) y += cy;
                    path.lineTo(cx, y); cy = y;
                    break;
                }
                case 'C': {
                    float x1 = p.num(), y1 = p.num(), x2 = p.num(), y2 = p.num(), x = p.num(), y = p.num();
                    if (rel) { x1 += cx; y1 += cy; x2 += cx; y2 += cy; x += cx; y += cy; }
                    path.cubicTo(x1, y1, x2, y2, x, y);
                    lastC2x = x2; lastC2y = y2; cx = x; cy = y;
                    break;
                }
                case 'S': {
                    float x2 = p.num(), y2 = p.num(), x = p.num(), y = p.num();
                    if (rel) { x2 += cx; y2 += cy; x += cx; y += cy; }
                    float x1, y1;
                    if (prev == 'C' || prev == 'S') { x1 = 2 * cx - lastC2x; y1 = 2 * cy - lastC2y; }
                    else { x1 = cx; y1 = cy; }
                    path.cubicTo(x1, y1, x2, y2, x, y);
                    lastC2x = x2; lastC2y = y2; cx = x; cy = y;
                    break;
                }
                case 'Q': {
                    float x1 = p.num(), y1 = p.num(), x = p.num(), y = p.num();
                    if (rel) { x1 += cx; y1 += cy; x += cx; y += cy; }
                    path.quadTo(x1, y1, x, y);
                    lastQx = x1; lastQy = y1; cx = x; cy = y;
                    break;
                }
                case 'T': {
                    float x = p.num(), y = p.num();
                    if (rel) { x += cx; y += cy; }
                    float x1, y1;
                    if (prev == 'Q' || prev == 'T') { x1 = 2 * cx - lastQx; y1 = 2 * cy - lastQy; }
                    else { x1 = cx; y1 = cy; }
                    path.quadTo(x1, y1, x, y);
                    lastQx = x1; lastQy = y1; cx = x; cy = y;
                    break;
                }
                case 'A': {
                    float rx = p.num(), ry = p.num(), rot = p.num();
                    int large = p.flag(), sweep = p.flag();
                    float x = p.num(), y = p.num();
                    if (rel) { x += cx; y += cy; }
                    arc(path, cx, cy, rx, ry, rot, large == 1, sweep == 1, x, y);
                    cx = x; cy = y;
                    break;
                }
                case 'Z': {
                    path.close(); cx = sx; cy = sy;
                    break;
                }
                default:
                    return path;
            }
            prev = u;
        }
        return path;
    }

    /** Eliptik arc -> kübik bezier dizisi. */
    private static void arc(Path path, double x0, double y0, double rx, double ry,
                            double rotDeg, boolean large, boolean sweep, double x, double y) {
        if (rx == 0 || ry == 0) { path.lineTo((float) x, (float) y); return; }
        rx = Math.abs(rx); ry = Math.abs(ry);
        double phi = Math.toRadians(rotDeg % 360.0);
        double cosP = Math.cos(phi), sinP = Math.sin(phi);
        double dx2 = (x0 - x) / 2.0, dy2 = (y0 - y) / 2.0;
        double x1p = cosP * dx2 + sinP * dy2;
        double y1p = -sinP * dx2 + cosP * dy2;
        double rxs = rx * rx, rys = ry * ry;
        double x1ps = x1p * x1p, y1ps = y1p * y1p;
        double lambda = x1ps / rxs + y1ps / rys;
        if (lambda > 1) { double s = Math.sqrt(lambda); rx *= s; ry *= s; rxs = rx * rx; rys = ry * ry; }
        double sign = (large == sweep) ? -1 : 1;
        double num = rxs * rys - rxs * y1ps - rys * x1ps;
        double den = rxs * y1ps + rys * x1ps;
        double co = sign * Math.sqrt(Math.max(0, num / den));
        double cxp = co * (rx * y1p / ry);
        double cyp = co * (-ry * x1p / rx);
        double cxc = cosP * cxp - sinP * cyp + (x0 + x) / 2.0;
        double cyc = sinP * cxp + cosP * cyp + (y0 + y) / 2.0;
        double th1 = angle(1, 0, (x1p - cxp) / rx, (y1p - cyp) / ry);
        double dth = angle((x1p - cxp) / rx, (y1p - cyp) / ry, (-x1p - cxp) / rx, (-y1p - cyp) / ry);
        if (!sweep && dth > 0) dth -= 2 * Math.PI;
        else if (sweep && dth < 0) dth += 2 * Math.PI;
        int segs = (int) Math.ceil(Math.abs(dth) / (Math.PI / 2));
        if (segs < 1) segs = 1;
        double delta = dth / segs;
        double t = 8.0 / 3.0 * Math.sin(delta / 4) * Math.sin(delta / 4) / Math.sin(delta / 2);
        double cur = th1, cpx = x0, cpy = y0;
        for (int i = 0; i < segs; i++) {
            double next = cur + delta;
            double cosA = Math.cos(cur), sinA = Math.sin(cur);
            double cosB = Math.cos(next), sinB = Math.sin(next);
            double e1x = cxc + (rx * cosA * cosP - ry * sinA * sinP);
            double e1y = cyc + (rx * cosA * sinP + ry * sinA * cosP);
            double e2x = cxc + (rx * cosB * cosP - ry * sinB * sinP);
            double e2y = cyc + (rx * cosB * sinP + ry * sinB * cosP);
            double d1x = -rx * sinA * cosP - ry * cosA * sinP;
            double d1y = -rx * sinA * sinP + ry * cosA * cosP;
            double d2x = -rx * sinB * cosP - ry * cosB * sinP;
            double d2y = -rx * sinB * sinP + ry * cosB * cosP;
            path.cubicTo((float) (cpx + t * d1x), (float) (cpy + t * d1y),
                    (float) (e2x - t * d2x), (float) (e2y - t * d2y),
                    (float) e2x, (float) e2y);
            cur = next; cpx = e2x; cpy = e2y;
        }
    }

    private static double angle(double ux, double uy, double vx, double vy) {
        double dot = ux * vx + uy * vy;
        double len = Math.sqrt((ux * ux + uy * uy) * (vx * vx + vy * vy));
        double a = Math.acos(Math.max(-1, Math.min(1, dot / len)));
        if (ux * vy - uy * vx < 0) a = -a;
        return a;
    }

    /** Küçük sayı/komut tarayıcı (SVG path). */
    private static final class P {
        final String s; int i;
        P(String s) { this.s = s; }
        boolean more() { ws(); return i < s.length(); }
        char peek() { return i < s.length() ? s.charAt(i) : 0; }
        void ws() { while (i < s.length()) { char c = s.charAt(i); if (c == ' ' || c == ',' || c == '\t' || c == '\n' || c == '\r') i++; else break; } }
        int flag() { ws(); char c = peek(); if (c == '0' || c == '1') { i++; return c - '0'; } return (int) num(); }
        float num() {
            ws();
            int st = i;
            if (i < s.length() && (s.charAt(i) == '+' || s.charAt(i) == '-')) i++;
            boolean dot = false, dig = false;
            while (i < s.length()) {
                char c = s.charAt(i);
                if (c >= '0' && c <= '9') { dig = true; i++; }
                else if (c == '.' && !dot) { dot = true; i++; }
                else break;
            }
            if (i < s.length() && (s.charAt(i) == 'e' || s.charAt(i) == 'E')) {
                i++;
                if (i < s.length() && (s.charAt(i) == '+' || s.charAt(i) == '-')) i++;
                while (i < s.length() && s.charAt(i) >= '0' && s.charAt(i) <= '9') i++;
            }
            if (!dig) { i = st + 1; return 0; }
            try { return Float.parseFloat(s.substring(st, i)); } catch (Exception e) { return 0; }
        }
    }
}
