package com.darkneslord.dmmanager;

import android.app.*;
import android.content.pm.*;
import android.graphics.Bitmap;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.text.InputType;
import android.view.*;
import android.widget.*;
import java.io.File;
import java.util.*;

/** "Hızlı düzenleme" / "Klonla": ad, paket, sürüm, SDK, kurulum yeri ve simge. Premium kart düzeni. */
final class QuickEdit {
    private QuickEdit() { }

    private static final String[] PLACES = {"Ayarlama", "Otomatik", "Yalnız dahili", "Harici tercih edilir"};

    /** Klonla düğmesi: hızlı klon ya da tam düzenle. */
    static void start(Activity a, File apk, Runnable done) {
        Ui.list(a, apk.getName(), Arrays.asList("Klonla", "Tam düzenleme"), k -> {
            if (k == 0) quickClone(a, apk, done);
            else open(a, apk, done);
        });
    }

    /** Hızlı klon: yalnız yeni paket adı sorulur, imzalanır. */
    static void quickClone(Activity a, File apk, Runnable done) {
        PackageManager pm = a.getPackageManager();
        Ui.task(a, () -> pm.getPackageArchiveInfo(apk.getPath(), 0), info -> {
            if (info == null) { Ui.toast(a, "APK okunamadı"); return; }
            String pkg = info.packageName;
            EditText e = Ui.field(a, next(pkg), "Yeni paket adı");
            e.setSingleLine(true);
            new AlertDialog.Builder(a).setTitle("APK Klonlama")
                    .setView(Ui.boxed(a, Ui.text(a, "Yeni paket adı", 12, Ui.mu(a)), e))
                    .setNegativeButton("İptal", null)
                    .setPositiveButton("Klonla", (d, w) -> {
                        String np = e.getText().toString().trim();
                        if (!np.matches("[A-Za-z]\\w*(\\.[A-Za-z]\\w*)+")) { Ui.toast(a, "Geçersiz paket adı"); return; }
                        ApkEdit.Quick q = new ApkEdit.Quick();
                        q.packageName = np;
                        Ui.task(a, () -> {
                            File out = Engine.unique(apk.getParentFile(), apk.getName().replaceAll("(?i)\\.apk$", "") + "_klon.apk");
                            ApkEdit.quickEdit(apk, q, out);
                            return out;
                        }, out -> { if (out == null) return; done.run(); SignDialog.open(a, out, done); });
                    }).show();
        });
    }

    static void open(Activity a, File apk, Runnable done) {
        PackageManager pm = a.getPackageManager();
        Ui.task(a, () -> {
            PackageInfo info = pm.getPackageArchiveInfo(apk.getPath(), 0);
            if (info == null || info.applicationInfo == null) throw new java.io.IOException("APK okunamadı");
            info.applicationInfo.sourceDir = apk.getPath();
            info.applicationInfo.publicSourceDir = apk.getPath();
            return new Object[]{info, String.valueOf(info.applicationInfo.loadLabel(pm)), info.applicationInfo.loadIcon(pm)};
        }, r -> {
            if (r != null) show(a, apk, (PackageInfo) r[0], (String) r[1], (Drawable) r[2], done);
        });
    }

    private static void show(Activity a, File apk, PackageInfo info, String label, Drawable icon, Runnable done) {
        boolean dk = Ui.dark(a);
        int tint = Ui.themeTint(a);
        LinearLayout box = Ui.column(a);

        // hero: büyük simge + kalem rozeti
        LinearLayout hero = Ui.column(a);
        hero.setGravity(Gravity.CENTER);
        Ui.pad(hero, 0, 14, 0, 8);
        FrameLayout ib = new FrameLayout(a);
        ImageView image = new ImageView(a);
        image.setImageDrawable(icon);
        GradientDrawable ibg = Ui.round(dk ? 0xff20282e : 0xffeef0f3, Ui.dp(a, 20));
        ibg.setStroke(Ui.dp(a, 1), dk ? 0xff2a333a : 0xffe3e5e8);
        image.setBackground(ibg);
        int ip = Ui.dp(a, 12);
        image.setPadding(ip, ip, ip, ip);
        ib.addView(image, new FrameLayout.LayoutParams(Ui.dp(a, 82), Ui.dp(a, 82)));
        ImageView badge = new ImageView(a);
        badge.setImageDrawable(Ui.icon(a, R.drawable.g_pen, dk ? 0xff06100e : 0xffffffff));
        GradientDrawable bb = new GradientDrawable();
        bb.setShape(GradientDrawable.OVAL);
        bb.setColor(tint);
        bb.setStroke(Ui.dp(a, 3), dk ? 0xff161d22 : 0xffffffff);
        badge.setBackground(bb);
        int bp = Ui.dp(a, 6);
        badge.setPadding(bp, bp, bp, bp);
        FrameLayout.LayoutParams blp = new FrameLayout.LayoutParams(Ui.dp(a, 30), Ui.dp(a, 30));
        blp.gravity = Gravity.BOTTOM | Gravity.END;
        ib.addView(badge, blp);
        byte[][] newIcon = new byte[1][];
        ib.setOnClickListener(v -> pickIcon(a, apk, image, newIcon));
        LinearLayout.LayoutParams ibLp = new LinearLayout.LayoutParams(Ui.dp(a, 82), Ui.dp(a, 82));
        ibLp.gravity = Gravity.CENTER_HORIZONTAL;
        hero.addView(ib, ibLp);
        TextView fn = Ui.text(a, apk.getName(), 12.5f, Ui.mu(a));
        fn.setGravity(Gravity.CENTER);
        Ui.pad(fn, 0, 10, 0, 0);
        hero.addView(fn);
        box.addView(hero);

        // KİMLİK
        LinearLayout c1 = card(a, box, dk, "KİMLİK");
        EditText name = field(a, c1, dk, tint, R.drawable.i_image, "Uygulama adı", label, false, 0, null);
        sep(a, c1, dk);
        String pkg = info.packageName;
        EditText[] pf = new EditText[1];
        pf[0] = field(a, c1, dk, tint, R.drawable.g_cloud, "Paket adı", pkg, false, R.drawable.m_refresh, () -> pf[0].setText(next(pf[0].getText().toString())));
        pf[0].setTypeface(Typeface.MONOSPACE);

        // SÜRÜM
        LinearLayout c2 = card(a, box, dk, "SÜRÜM");
        String versionName = info.versionName == null ? "" : info.versionName;
        EditText version = field(a, c2, dk, tint, R.drawable.g_info_line, "Sürüm adı", versionName, false, 0, null);
        sep(a, c2, dk);
        long code = info.getLongVersionCode();
        EditText[] cf = new EditText[1];
        cf[0] = field(a, c2, dk, tint, R.drawable.g_up_bar, "Yapı numarası", String.valueOf(code), true, R.drawable.g_up_bar, () -> {
            try { cf[0].setText(String.valueOf(Integer.parseInt(cf[0].getText().toString().trim()) + 1)); } catch (NumberFormatException ignored) { }
        });

        // UYUMLULUK
        LinearLayout c3 = card(a, box, dk, "UYUMLULUK");
        int min = info.applicationInfo.minSdkVersion, target = info.applicationInfo.targetSdkVersion;
        Spinner minSdk = sdkRow(a, c3, dk, tint, R.drawable.i_phone, "Minimum SDK", min);
        sep(a, c3, dk);
        Spinner targetSdk = sdkRow(a, c3, dk, tint, R.drawable.i_phone, "Hedef SDK", target);
        sep(a, c3, dk);
        Spinner place = spinnerRow(a, c3, dk, tint, R.drawable.g_folder_open, "Yükleme yeri", Arrays.asList(PLACES), 0);

        View spacer = new View(a);
        box.addView(spacer, -1, Ui.dp(a, 10));

        ScrollView scroll = new ScrollView(a);
        scroll.addView(box);
        AlertDialog d = new AlertDialog.Builder(a).setTitle("Hızlı düzenleme").setView(scroll)
                .setNegativeButton("İptal", null).setPositiveButton("Kaydet", null).show();
        d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            ApkEdit.Quick q = new ApkEdit.Quick();
            String newLabel = name.getText().toString().trim();
            String newPackage = pf[0].getText().toString().trim();
            String newVersion = version.getText().toString().trim();
            if (!newPackage.matches("[A-Za-z]\\w*(\\.[A-Za-z]\\w*)+")) { Ui.toast(a, "Geçersiz paket adı"); return; }
            if (!newLabel.isEmpty() && !newLabel.equals(label)) q.label = newLabel;
            if (!newPackage.equals(pkg)) q.packageName = newPackage;
            if (!newVersion.equals(versionName)) q.versionName = newVersion;
            try {
                int c = Integer.parseInt(cf[0].getText().toString().trim());
                if (c != code) q.versionCode = c;
            } catch (NumberFormatException e) { Ui.toast(a, "Geçersiz yapı numarası"); return; }
            int m = minSdk.getSelectedItemPosition() + 1, t = targetSdk.getSelectedItemPosition() + 1;
            if (m > t) { Ui.toast(a, "Minimum SDK hedefi geçemez"); return; }
            if (m != min) q.minSdk = m;
            if (t != target) q.targetSdk = t;
            if (place.getSelectedItemPosition() > 0) q.installLocation = place.getSelectedItemPosition() - 1;
            q.icon = newIcon[0];
            d.dismiss();
            Ui.task(a, () -> {
                String base = apk.getName().replaceAll("(?i)\\.apk$", "") + (q.packageName != null ? "_klon" : "_mod");
                File out = Engine.unique(apk.getParentFile(), base + ".apk");
                ApkEdit.quickEdit(apk, q, out);
                return out;
            }, out -> { if (out == null) return; done.run(); SignDialog.open(a, out, done); });
        });
    }

    // ---- premium simge seçici ----

    /** Galeri/dosya yöneticisi yerine uygulama içi ızgaralı seçici: son resimler + dosyadan + sıfırla. */
    private static void pickIcon(Activity a, File apk, ImageView target, byte[][] newIcon) {
        boolean dk = Ui.dark(a);
        int tint = Ui.themeTint(a);
        Dialog d = new Dialog(a);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout box = Ui.column(a);

        View grab = new View(a);
        grab.setBackground(Ui.round(dk ? 0xff39454d : 0xffccd2d7, Ui.dp(a, 3)));
        LinearLayout.LayoutParams gl = new LinearLayout.LayoutParams(Ui.dp(a, 38), Ui.dp(a, 4));
        gl.gravity = Gravity.CENTER_HORIZONTAL;
        gl.topMargin = gl.bottomMargin = Ui.dp(a, 8);
        box.addView(grab, gl);

        TextView title = Ui.text(a, "Simge değiştir", 18, Ui.tx(a));
        title.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        Ui.pad(title, 18, 2, 18, 2);
        box.addView(title);
        TextView sub = Ui.text(a, "Bir resme dokun ya da dosyadan seç (PNG/WEBP/JPG).", 12.5f, Ui.mu(a));
        Ui.pad(sub, 18, 2, 18, 10);
        box.addView(sub);

        // kaynak tile'ları
        LinearLayout srcs = Ui.row(a);
        Ui.pad(srcs, 14, 0, 14, 8);
        srcs.addView(srcTile(a, dk, tint, R.drawable.g_folder_open, "Dosyadan", () -> {
            d.dismiss();
            Chooser.pick(a, apk.getParentFile(), "Yeni simge (resim seç)", f -> Tile.isImage(f.getName()), f ->
                    Ui.task(a, () -> png(f), bytes -> apply(a, target, newIcon, bytes)));
        }));
        srcs.addView(srcTile(a, dk, 0xffd98f24, R.drawable.m_refresh, "Sıfırla", () -> { newIcon[0] = null; d.dismiss(); Ui.toast(a, "Özgün simge korunacak"); }));
        box.addView(srcs);

        TextView gl2 = Ui.text(a, "SON RESİMLER", 11, Ui.mu(a));
        gl2.setTypeface(Typeface.DEFAULT_BOLD);
        Ui.pad(gl2, 18, 8, 18, 6);
        box.addView(gl2);

        GridLayout grid = new GridLayout(a);
        grid.setColumnCount(4);
        Ui.pad(grid, 12, 0, 12, 14);
        TextView loading = Ui.text(a, "Yükleniyor…", 13, Ui.mu(a));
        Ui.pad(loading, 18, 10, 18, 20);
        box.addView(loading);
        ScrollView sv = new ScrollView(a);
        sv.addView(box);
        d.setContentView(sv);
        d.getWindow().setBackgroundDrawableResource(dk ? R.drawable.dialog_bg_rounded_dark : R.drawable.dialog_bg_rounded);
        d.show();
        android.util.DisplayMetrics dm = a.getResources().getDisplayMetrics();
        d.getWindow().setLayout(Math.min(Ui.dp(a, 420), dm.widthPixels - Ui.dp(a, 24)), (int) (dm.heightPixels * 0.82f));
        d.getWindow().setGravity(Gravity.BOTTOM);

        int cell = (Math.min(Ui.dp(a, 420), dm.widthPixels - Ui.dp(a, 24)) - Ui.dp(a, 24)) / 4 - Ui.dp(a, 8);
        Ui.task(a, QuickEdit::recentImages, files -> {
            box.removeView(loading);
            if (files == null || files.isEmpty()) {
                TextView none = Ui.text(a, "Yakın zamanda resim bulunamadı. \"Dosyadan\" ile seçebilirsin.", 13, Ui.mu(a));
                Ui.pad(none, 18, 6, 18, 20);
                box.addView(none);
                return;
            }
            box.addView(grid);
            for (File f : files) {
                ImageView iv = new ImageView(a);
                iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
                GradientDrawable fb = Ui.round(dk ? 0xff20282e : 0xffeef0f3, Ui.dp(a, 12));
                fb.setStroke(Ui.dp(a, 1), dk ? 0xff2a333a : 0xffe3e5e8);
                iv.setBackground(fb);
                iv.setClipToOutline(true);
                GridLayout.LayoutParams lp = new GridLayout.LayoutParams();
                lp.width = cell; lp.height = cell;
                lp.setMargins(Ui.dp(a, 4), Ui.dp(a, 4), Ui.dp(a, 4), Ui.dp(a, 4));
                iv.setLayoutParams(lp);
                Ui.ripple(iv);
                iv.setOnClickListener(v -> Ui.task(a, () -> png(f), bytes -> { apply(a, target, newIcon, bytes); d.dismiss(); }));
                grid.addView(iv);
                Ui.image(iv, f.getPath(), () -> Ui.decode(f.getPath(), cell * 2));   // cache'li, pencere açmaz
            }
        });
    }

    private static void apply(Activity a, ImageView target, byte[][] newIcon, byte[] bytes) {
        if (bytes == null) { Ui.toast(a, "Resim okunamadı"); return; }
        newIcon[0] = bytes;
        target.setImageBitmap(android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.length));
    }

    private static List<File> recentImages() {
        File root = android.os.Environment.getExternalStorageDirectory();
        String[] dirs = {"DCIM/Camera", "DCIM", "Pictures", "Download", "Pictures/Screenshots", "DMManager/Icons"};
        List<File> all = new ArrayList<>();
        for (String d : dirs) {
            File dir = new File(root, d);
            File[] fs = dir.listFiles();
            if (fs == null) continue;
            for (File f : fs) if (f.isFile() && Tile.isImage(f.getName())) all.add(f);
        }
        Collections.sort(all, (x, y) -> Long.compare(y.lastModified(), x.lastModified()));
        return all.size() > 32 ? new ArrayList<>(all.subList(0, 32)) : all;
    }

    private static View srcTile(Activity a, boolean dk, int color, int iconRes, String label, Runnable run) {
        LinearLayout t = Ui.column(a);
        t.setGravity(Gravity.CENTER);
        Ui.pad(t, 4, 14, 4, 12);
        GradientDrawable bg = Ui.round(dk ? 0xff1c242a : 0xfff5f6f8, Ui.dp(a, 14));
        bg.setStroke(Ui.dp(a, 1), dk ? 0xff2a333a : 0xffe6e8ec);
        t.setBackground(bg);
        Ui.ripple(t);
        t.setClickable(true);
        t.setOnClickListener(v -> run.run());
        ImageView iv = new ImageView(a);
        iv.setImageDrawable(Ui.icon(a, iconRes, color));
        t.addView(iv, Ui.dp(a, 24), Ui.dp(a, 24));
        TextView lb = Ui.text(a, label, 11.5f, Ui.tx(a));
        Ui.pad(lb, 0, 7, 0, 0);
        t.addView(lb);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1);
        lp.rightMargin = Ui.dp(a, 10);
        t.setLayoutParams(lp);
        return t;
    }

    // ---- kart/alan yardımcıları ----

    private static LinearLayout card(Activity a, LinearLayout box, boolean dk, String label) {
        TextView gl = Ui.text(a, label, 11, Ui.mu(a));
        gl.setTypeface(Typeface.DEFAULT_BOLD);
        Ui.pad(gl, 18, 16, 18, 6);
        box.addView(gl);
        LinearLayout c = Ui.column(a);
        GradientDrawable bg = Ui.round(dk ? 0xff1c242a : 0xfff5f6f8, Ui.dp(a, 16));
        bg.setStroke(Ui.dp(a, 1), dk ? 0xff2a333a : 0xffe6e8ec);
        c.setBackground(bg);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.leftMargin = lp.rightMargin = Ui.dp(a, 14);
        box.addView(c, lp);
        return c;
    }

    private static void sep(Activity a, LinearLayout c, boolean dk) {
        View v = new View(a);
        v.setBackgroundColor(dk ? 0xff2a333a : 0xffe9ebee);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, Ui.dp(a, 1));
        lp.leftMargin = Ui.dp(a, 60);
        c.addView(v, lp);
    }

    private static ImageView chip(Activity a, int iconRes, int tint) {
        ImageView iv = new ImageView(a);
        iv.setImageDrawable(Ui.icon(a, iconRes, tint));
        iv.setBackground(Ui.round((tint & 0x00ffffff) | 0x26000000, Ui.dp(a, 10)));
        int p = Ui.dp(a, 8);
        iv.setPadding(p, p, p, p);
        return iv;
    }

    private static LinearLayout.LayoutParams chipLp(Activity a) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(Ui.dp(a, 34), Ui.dp(a, 34));
        lp.rightMargin = Ui.dp(a, 12);
        return lp;
    }

    private static EditText field(Activity a, LinearLayout c, boolean dk, int tint, int iconRes, String label, String value, boolean numeric, int trailRes, Runnable trail) {
        LinearLayout r = Ui.row(a);
        r.setGravity(Gravity.CENTER_VERTICAL);
        Ui.pad(r, 13, 9, 8, 9);
        r.addView(chip(a, iconRes, tint), chipLp(a));
        LinearLayout mid = Ui.column(a);
        mid.addView(Ui.text(a, label, 11, Ui.mu(a)));
        EditText e = new EditText(a);
        e.setText(value);
        e.setBackground(null);
        e.setTextColor(Ui.tx(a));
        e.setTextSize(15);
        e.setSingleLine(true);
        e.setPadding(0, Ui.dp(a, 1), 0, Ui.dp(a, 2));
        if (numeric) e.setInputType(InputType.TYPE_CLASS_NUMBER);
        mid.addView(e);
        r.addView(mid, new LinearLayout.LayoutParams(0, -2, 1));
        if (trailRes != 0) r.addView(Ui.button(a, trailRes, tint, label, trail), Ui.dp(a, 40), Ui.dp(a, 40));
        c.addView(r);
        return e;
    }

    private static Spinner spinnerRow(Activity a, LinearLayout c, boolean dk, int tint, int iconRes, String label, List<String> items, int sel) {
        LinearLayout r = Ui.row(a);
        r.setGravity(Gravity.CENTER_VERTICAL);
        Ui.pad(r, 13, 7, 10, 7);
        r.addView(chip(a, iconRes, tint), chipLp(a));
        LinearLayout mid = Ui.column(a);
        mid.addView(Ui.text(a, label, 11, Ui.mu(a)));
        Spinner s = new Spinner(a);
        s.setAdapter(new ArrayAdapter<>(a, android.R.layout.simple_spinner_dropdown_item, items));
        s.setSelection(sel);
        s.setPadding(0, 0, 0, 0);
        mid.addView(s, -1, Ui.dp(a, 38));
        r.addView(mid, new LinearLayout.LayoutParams(0, -2, 1));
        c.addView(r);
        return s;
    }

    private static Spinner sdkRow(Activity a, LinearLayout c, boolean dk, int tint, int iconRes, String label, int current) {
        List<String> items = new ArrayList<>();
        for (int api = 1; api <= Math.max(36, current); api++) items.add(api + " · " + ApkInfo.android(api));
        return spinnerRow(a, c, dk, tint, iconRes, label, items, Math.max(1, current) - 1);
    }

    /** Resmi ortadan kare kırpıp 192 piksellik PNG yapar. */
    private static byte[] png(File f) throws Exception {
        Bitmap b = Ui.decode(f.getPath(), 768);
        if (b == null) throw new java.io.IOException("Resim okunamadı");
        int side = Math.min(b.getWidth(), b.getHeight());
        Bitmap square = Bitmap.createBitmap(b, (b.getWidth() - side) / 2, (b.getHeight() - side) / 2, side, side);
        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
        Bitmap.createScaledBitmap(square, 192, 192, true).compress(Bitmap.CompressFormat.PNG, 100, out);
        return out.toByteArray();
    }

    /** com.ornek -> com.ornek.clone1 -> com.ornek.clone2 */
    private static String next(String pkg) {
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("(.*\\.clone)(\\d{1,6})").matcher(pkg);
        return m.matches() ? m.group(1) + (Integer.parseInt(m.group(2)) + 1) : pkg + ".clone1";
    }
}
