package com.darkneslord.dmmanager;

import android.app.*;
import android.content.*;
import android.graphics.*;
import android.graphics.drawable.*;
import android.os.*;
import android.text.*;
import android.view.*;
import android.widget.*;
import java.io.File;
import java.util.*;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.media.ThumbnailUtils;
import android.util.Size;

/** Renkli dosya türü karosu; APK kendi ikonunu, resim kendi küçük görüntüsünü gösterir. */
final class Tile extends FrameLayout {
    private final ImageView icon;
    private final TextView label;
    private final GradientDrawable back;
    private final int size;

    Tile(Context c, int sizeDp) {
        super(c);
        size = Ui.dp(c, sizeDp);
        back = Ui.round(0, Ui.dp(c, 5));
        icon = new ImageView(c);
        label = Ui.text(c, "", 10, Color.WHITE);
        label.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        label.setGravity(Gravity.CENTER);
        addView(icon, new LayoutParams(-1, -1));
        addView(label, new LayoutParams(-1, -1));
    }

    private void glyph(int res, int color) {
        back.setColor(color);
        setBackground(back);
        int p = size / 6;
        icon.setPadding(p, p, p, p);
        icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
        icon.setTag(null);
        icon.setImageDrawable(Ui.icon(getContext(), res, Color.WHITE));
        label.setText("");
        label.setTextColor(Color.WHITE);
        label.setTextSize(10);
        label.setPadding(0, 0, 0, 0);
    }

    private void picture() {
        setBackground(null);
        icon.setPadding(0, 0, 0, 0);
        icon.setScaleType(ImageView.ScaleType.CENTER_CROP);
        label.setText("");
    }

    /** Yuvarlak içinde harf: sınıf, alan, metot. */
    void badge(String letter, int color) {
        android.graphics.drawable.GradientDrawable oval = new android.graphics.drawable.GradientDrawable();
        oval.setShape(android.graphics.drawable.GradientDrawable.OVAL);
        oval.setColor(color);
        setBackground(oval);
        icon.setImageDrawable(null);
        label.setText(letter);
        label.setTextColor(Color.WHITE);
        label.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, size * 0.5f);
        label.setPadding(0, 0, 0, 0);
    }

    void code() { glyph(R.drawable.i_code, 0xff673ab7); }

    void folder() { glyph(R.drawable.i_folder, Ui.tileColor(getContext())); }

    static boolean isImage(String n) { return Pane.ext(n).matches("jpe?g|png|webp|gif|bmp"); }
    static boolean isAudio(String n) { return Pane.ext(n).matches("mp3|wav|ogg|m4a|flac|aac"); }
    static boolean isVideo(String n) { return Pane.ext(n).matches("mp4|mkv|webm|3gp"); }

    void show(Engine.Item i) {
        Context c = getContext().getApplicationContext();
        if (i.dir) { folder(); return; }
        String e = Pane.ext(i.name), key = i.path + ":" + i.time + ":" + i.size;
        if (i.archived && isImage(i.name)) {                 // APK içi resim/mipmap
            picture();
            Ui.image(icon, "ax:" + key, () -> {
                try (java.io.InputStream in = Engine.open(new File(i.path))) {
                    byte[] b = Engine.readUpTo(in, 2 * 1024 * 1024);
                    return BitmapFactory.decodeByteArray(b, 0, b.length);
                } catch (Exception ex) { return null; }
            });
            return;
        }
        if (i.archived && e.equals("xml")) {                 // APK içi vektör XML → kırık-beyaz zeminde ikon
            File arch = Engine.archiveOf(i.path);
            if (arch != null && Pane.ext(arch.getName()).equals("apk")) {
                String entry = i.path.substring(arch.getPath().length() + 1);
                boolean drawable = entry.contains("res/drawable") || entry.contains("res/mipmap") || entry.contains("res/color");
                picture();
                Ui.image(icon, "vx2:" + key, () -> {
                    if (drawable) {
                        try {
                            String xml = Vec.cachedXml(arch, entry);
                            if (Vec.parse(xml).ok()) return vectorBitmap(xml, 96);
                        } catch (Exception ignored) { }
                    }
                    return glyphBitmap(c, R.drawable.i_code, 0xff673ab7, 96);
                });
                return;
            }
        }
        if (!i.archived && e.equals("apk")) {
            picture();
            Ui.image(icon, key, () -> {
                PackageManager pm = c.getPackageManager();
                // İmza istenmez: imza doğrulaması tüm APK'yı okur.
                PackageInfo p = pm.getPackageArchiveInfo(i.path, 0);
                if (p == null || p.applicationInfo == null) return Ui.bitmap(pm.getDefaultActivityIcon(), 96);
                p.applicationInfo.sourceDir = i.path;
                p.applicationInfo.publicSourceDir = i.path;
                return Ui.bitmap(p.applicationInfo.loadIcon(pm), 96);
            });
            return;
        }
        if (!i.archived && (isImage(i.name) || isVideo(i.name))) {
            picture();
            Ui.image(icon, key, () -> {
                if (Build.VERSION.SDK_INT < 29) return isImage(i.name) ? Ui.decode(i.path, 128) : null;
                Size s = new Size(96, 96);
                return isImage(i.name) ? ThumbnailUtils.createImageThumbnail(new File(i.path), s, null)
                        : ThumbnailUtils.createVideoThumbnail(new File(i.path), s, null);
            });
            return;
        }
        if (e.matches("zip|rar|7z|tar|gz|jar|apks|xapk")) glyph(R.drawable.i_zip, 0xff6d4c41);
        else if (e.equals("apk")) glyph(R.drawable.i_apk, 0xff4caf50);
        else if (isImage(i.name)) glyph(R.drawable.i_image, 0xffff9800);
        else if (isAudio(i.name)) glyph(R.drawable.i_music, 0xffe53935);
        else if (isVideo(i.name)) glyph(R.drawable.i_video, 0xffb23b5e);
        else if (i.name.equals("AndroidManifest.xml")) paper("<>", 0xff3961ac);
        else if (e.matches("java|kt|smali|xml|js|c|cpp|h")) glyph(R.drawable.i_code, 0xff673ab7);
        else if (e.matches("html?")) glyph(R.drawable.i_globe, 0xff2185bd);
        else if (e.matches("txt|md|csv|json|log|m3u|css|properties|prop")) glyph(R.drawable.i_text, 0xff314d9d);
        else if (e.equals("pdf")) glyph(R.drawable.i_book, 0xfff44336);
        else if (e.equals("sh")) glyph(R.drawable.i_term, 0xff455a64);
        else if (e.equals("arsc")) glyph(R.drawable.i_layers, 0xffd9a033);
        else if (e.equals("bak")) glyph(R.drawable.i_file, 0xff607d8b);
        else if (e.equals("dex")) paper("01", 0xff5f9ea0);
        else if (e.equals("py")) { glyph(R.drawable.i_file, 0xff3961ac); icon.setImageDrawable(null); label.setText("Py"); }
        else glyph(R.drawable.i_file, 0xff607d8b);
    }

    /** Kırık-beyaz yuvarlak zemin + ortada vektör (beyaz ikonlar da görünür). */
    private static Bitmap vectorBitmap(String xml, int size) {
        Bitmap bg = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas cv = new Canvas(bg);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(0xfff1ede4);                 // kırık beyaz
        float r = size * 0.16f;
        cv.drawRoundRect(0, 0, size, size, r, r, p);
        Bitmap v = Vec.renderXml(xml, (int) (size * 0.74f), 0);
        cv.drawBitmap(v, (size - v.getWidth()) / 2f, (size - v.getHeight()) / 2f, null);
        return bg;
    }

    /** Yuvarlak renkli zemin + ortada beyaz ikon (vektör olmayan XML'ler için). */
    private static Bitmap glyphBitmap(Context c, int res, int color, int size) {
        Bitmap bg = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas cv = new Canvas(bg);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(color);
        float r = size * 0.16f;
        cv.drawRoundRect(0, 0, size, size, r, r, p);
        Bitmap ic = Ui.bitmap(Ui.icon(c, res, Color.WHITE), (int) (size * 0.6f));
        cv.drawBitmap(ic, (size - ic.getWidth()) / 2f, (size - ic.getHeight()) / 2f, null);
        return bg;
    }

    /** Beyaz kâğıt üstünde kısa yazı: dex "01", manifest "<>". */
    private void paper(String text, int color) {
        glyph(R.drawable.g_file, color);
        label.setText(text);
        label.setTextColor(color);
        label.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, size * 0.24f);
        label.setPadding(0, size / 5, 0, 0);
    }
}
