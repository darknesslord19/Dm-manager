package com.darkneslord.dmmanager;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;

import com.reandroid.apk.ApkModule;
import com.reandroid.arsc.chunk.xml.ResXmlDocument;
import com.reandroid.arsc.io.BlockReader;

import java.io.File;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** İkili (AXML) VectorDrawable'ı çözüp çizer / SVG'ye çevirir. IconLib path motorunu kullanır. */
final class Vec {

    /** İkili AXML baytlarını metin XML'e çevirir (tablo gerekmez; değişmez değerler korunur). */
    static String toXml(byte[] axml) throws Exception {
        ResXmlDocument doc = new ResXmlDocument();
        doc.readBytes(new BlockReader(axml));
        return doc.serializeToXml();
    }

    /** Liste thumbnail'ı için hızlı, referansları çözen decode: APK modülünü önbellekte tutar. */
    private static ApkModule cachedModule;
    private static String cachedPath;

    static synchronized String cachedXml(File apk, String entry) throws Exception {
        String p = apk.getPath();
        if (!p.equals(cachedPath)) {
            if (cachedModule != null) try { cachedModule.close(); } catch (Exception ignored) { }
            cachedModule = ApkModule.loadApkFile(apk);
            cachedModule.getTableBlock();
            cachedPath = p;
        }
        return cachedModule.loadResXmlDocument(entry).serializeToXml();
    }

    /** Arşiv içindeki bir XML girdisini metin XML'e çevirir. */
    static String entryXml(File archive, String entry) throws Exception {
        byte[] b;
        try (InputStream in = Engine.open(new File(archive.getPath() + "/" + entry))) {
            b = Engine.readUpTo(in, 4 * 1024 * 1024);
        }
        if (b.length >= 2 && b[0] == 0x03 && b[1] == 0x00) return toXml(b); // AXML sihirli baytı
        return new String(b, "UTF-8");
    }

    static final class VPath { String d; int color; }

    static final class Vector {
        float vw = 24, vh = 24;
        final List<VPath> paths = new ArrayList<>();
        boolean ok() { return !paths.isEmpty(); }
    }

    private static final Pattern VW = Pattern.compile("viewportWidth=\"([\\d.]+)\"");
    private static final Pattern VH = Pattern.compile("viewportHeight=\"([\\d.]+)\"");
    private static final Pattern PATH = Pattern.compile("<path\\b[^>]*?/?>", Pattern.DOTALL);
    private static final Pattern PDATA = Pattern.compile("pathData=\"([^\"]*)\"");
    private static final Pattern FILL = Pattern.compile("fillColor=\"([^\"]*)\"");
    private static final Pattern STROKE = Pattern.compile("strokeColor=\"([^\"]*)\"");
    private static final Pattern SWIDTH = Pattern.compile("strokeWidth=\"([\\d.]+)\"");
    private static final Pattern ELEM = Pattern.compile("</group>|<(path|clip-path|group)\\b[^>]*?/?>", Pattern.DOTALL);

    /** Metin vektör XML'ini ayrıştırır (grup/clip yok sayılır; thumbnail için yeterli). */
    static Vector parse(String xml) {
        Vector v = new Vector();
        Matcher m = VW.matcher(xml); if (m.find()) v.vw = f(m.group(1), 24);
        m = VH.matcher(xml); if (m.find()) v.vh = f(m.group(1), 24);
        Matcher pe = PATH.matcher(xml);
        while (pe.find()) {
            String el = pe.group();
            Matcher pd = PDATA.matcher(el);
            if (!pd.find()) continue;
            VPath p = new VPath();
            p.d = pd.group(1);
            Matcher fc = FILL.matcher(el);
            p.color = fc.find() ? color(fc.group(1), 0xff444444) : 0xff000000;
            v.paths.add(p);
        }
        return v;
    }

    /** Vektörü kare bir bitmap'e çizer. override!=0 ise tüm yolları o renkle doldurur. */
    static Bitmap render(Vector v, int size, int override) {
        Bitmap bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        if (!v.ok()) return bmp;
        Canvas cv = new Canvas(bmp);
        float sc = Math.min(size / v.vw, size / v.vh);
        Matrix mx = new Matrix();
        mx.setScale(sc, sc);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setStyle(Paint.Style.FILL);
        for (VPath p : v.paths) {
            try {
                Path ap = IconLib.parse(p.d);
                ap.transform(mx);
                paint.setColor(override != 0 ? override : p.color);
                cv.drawPath(ap, paint);
            } catch (Exception ignored) { }
        }
        return bmp;
    }

    static Bitmap render(String xml, int size, int override) { return render(parse(xml), size, override); }

    /** XML metnini belge sırasıyla çizer: clip-path, group ve fill/stroke desteğiyle (daha sadık). */
    static Bitmap renderXml(String xml, int size, int override) {
        float vw = 24, vh = 24;
        Matcher m = VW.matcher(xml); if (m.find()) vw = f(m.group(1), 24);
        m = VH.matcher(xml); if (m.find()) vh = f(m.group(1), 24);
        Bitmap bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas cv = new Canvas(bmp);
        float sc = Math.min(size / vw, size / vh);
        Matrix mx = new Matrix();
        mx.setScale(sc, sc);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        Matcher e = ELEM.matcher(xml);
        while (e.find()) {
            String el = e.group();
            if (el.startsWith("</group")) { cv.restore(); continue; }
            if (el.startsWith("<group")) { cv.save(); continue; }
            Matcher pd = PDATA.matcher(el);
            if (!pd.find()) continue;
            Path ap;
            try { ap = IconLib.parse(pd.group(1)); ap.transform(mx); } catch (Exception ex) { continue; }
            if (el.startsWith("<clip-path")) { try { cv.clipPath(ap); } catch (Exception ex) { } continue; }
            boolean drew = false;
            Matcher fc = FILL.matcher(el);
            if (fc.find()) {
                int c = color(fc.group(1), 0);
                if (c != 0 || override != 0) {
                    paint.setStyle(Paint.Style.FILL);
                    paint.setColor(override != 0 ? override : c);
                    cv.drawPath(ap, paint); drew = true;
                }
            }
            Matcher st = STROKE.matcher(el);
            if (st.find()) {
                int c = color(st.group(1), 0);
                if (c != 0) {
                    Matcher sw = SWIDTH.matcher(el);
                    paint.setStyle(Paint.Style.STROKE);
                    paint.setStrokeWidth((sw.find() ? f(sw.group(1), 1) : 1) * sc);
                    paint.setColor(override != 0 ? override : c);
                    cv.drawPath(ap, paint); drew = true;
                }
            }
            if (!drew && override != 0) {
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(override);
                cv.drawPath(ap, paint);
            }
        }
        return bmp;
    }

    /** Vektör XML'ini SVG metnine çevirir. */
    static String toSvg(Vector v) {
        StringBuilder b = new StringBuilder();
        b.append("<svg xmlns=\"http://www.w3.org/2000/svg\" width=\"").append((int) v.vw)
                .append("\" height=\"").append((int) v.vh).append("\" viewBox=\"0 0 ")
                .append(trim(v.vw)).append(" ").append(trim(v.vh)).append("\">\n");
        for (VPath p : v.paths) {
            b.append("  <path fill=\"").append(hexRgb(p.color)).append("\" d=\"").append(p.d).append("\"/>\n");
        }
        b.append("</svg>\n");
        return b.toString();
    }

    private static float f(String s, float def) { try { return Float.parseFloat(s); } catch (Exception e) { return def; } }
    private static String trim(float v) { return v == (int) v ? String.valueOf((int) v) : String.valueOf(v); }
    private static String hexRgb(int c) { return String.format("#%06X", c & 0xffffff); }

    /** #RGB / #ARGB / #RRGGBB / #AARRGGBB; çözümlenemeyen (@,?) için fallback. */
    static int color(String s, int fallback) {
        if (s == null) return fallback;
        s = s.trim();
        if (!s.startsWith("#")) return fallback;
        try {
            String h = s.substring(1);
            if (h.length() == 3) h = "" + h.charAt(0) + h.charAt(0) + h.charAt(1) + h.charAt(1) + h.charAt(2) + h.charAt(2);
            if (h.length() == 4) {
                StringBuilder e = new StringBuilder();
                for (int i = 0; i < 4; i++) e.append(h.charAt(i)).append(h.charAt(i));
                h = e.toString();
            }
            long v = Long.parseLong(h, 16);
            if (h.length() == 6) v |= 0xff000000L;
            return (int) v;
        } catch (Exception e) { return fallback; }
    }
}
