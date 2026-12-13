package com.darkneslord.dmmanager;

import android.app.*;
import android.content.pm.*;
import android.graphics.drawable.Drawable;
import android.text.InputType;
import android.view.*;
import android.widget.*;
import java.io.File;
import java.util.*;

/** "Hızlı düzenleme" penceresi: ad, paket, sürüm, SDK ve kurulum yeri. Paket adı değişirse klon olur. */
final class QuickEdit {
    private QuickEdit() { }

    private static final String[] PLACES = {"Ayarlama", "Otomatik", "Yalnız dahili", "Harici tercih edilir"};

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
        LinearLayout box = Ui.column(a);
        Ui.pad(box, 22, 4, 20, 0);
        LinearLayout head = Ui.row(a);
        ImageView image = new ImageView(a);
        image.setImageDrawable(icon);
        image.setContentDescription("Simgeyi değiştir");
        byte[][] newIcon = new byte[1][];
        image.setOnClickListener(v -> Chooser.pick(a, apk.getParentFile(), "Yeni simge (resim seç)", f -> Tile.isImage(f.getName()), f ->
                Ui.task(a, () -> png(f), bytes -> {
                    if (bytes == null) return;
                    newIcon[0] = bytes;
                    image.setImageBitmap(android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.length));
                })));
        head.addView(image, Ui.dp(a, 60), Ui.dp(a, 60));
        TextView file = Ui.text(a, apk.getName(), 15, Ui.mu(a));
        Ui.pad(file, 8, 0, 0, 0);
        head.addView(file);
        box.addView(head);

        EditText name = input(a, box, "Uygulama adı", label, 0, null, null);
        String pkg = info.packageName;
        EditText[] packageField = new EditText[1];
        packageField[0] = input(a, box, "Paket adı", pkg, R.drawable.m_refresh, "Yeni paket adı", () -> packageField[0].setText(next(packageField[0].getText().toString())));
        String versionName = info.versionName == null ? "" : info.versionName;
        EditText version = input(a, box, "Sürüm", versionName, 0, null, null);
        long code = info.getLongVersionCode();
        EditText[] codeField = new EditText[1];
        codeField[0] = input(a, box, "Yapı numarası", String.valueOf(code), R.drawable.g_up_bar, "Yapı numarasını artır", () -> {
            try { codeField[0].setText(String.valueOf(Integer.parseInt(codeField[0].getText().toString()) + 1)); }
            catch (NumberFormatException ignored) { }
        });
        codeField[0].setInputType(InputType.TYPE_CLASS_NUMBER);
        int min = info.applicationInfo.minSdkVersion, target = info.applicationInfo.targetSdkVersion;
        Spinner minSdk = sdk(a, box, "Minimum SDK sürümü", min);
        Spinner targetSdk = sdk(a, box, "Hedef SDK sürümü", target);
        Spinner place = spinner(a, box, "Yükleme yeri", Arrays.asList(PLACES));

        ScrollView scroll = new ScrollView(a);
        scroll.addView(box);
        AlertDialog d = new AlertDialog.Builder(a).setTitle("Hızlı düzenleme").setView(scroll)
                .setNegativeButton("İptal", null).setPositiveButton("Kaydet", null).show();
        d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            ApkEdit.Quick q = new ApkEdit.Quick();
            String newLabel = name.getText().toString().trim();
            String newPackage = packageField[0].getText().toString().trim();
            String newVersion = version.getText().toString().trim();
            if (!newPackage.matches("[A-Za-z]\\w*(\\.[A-Za-z]\\w*)+")) { Ui.toast(a, "Geçersiz paket adı"); return; }
            if (!newLabel.isEmpty() && !newLabel.equals(label)) q.label = newLabel;
            if (!newPackage.equals(pkg)) q.packageName = newPackage;
            if (!newVersion.equals(versionName)) q.versionName = newVersion;
            try {
                int c = Integer.parseInt(codeField[0].getText().toString().trim());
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
            }, out -> {
                if (out == null) return;
                done.run();
                SignDialog.open(a, out, done);
            });
        });
    }

    /** Resmi ortadan kare kırpıp 192 piksellik PNG yapar. */
    private static byte[] png(File f) throws Exception {
        android.graphics.Bitmap b = Ui.decode(f.getPath(), 768);
        if (b == null) throw new java.io.IOException("Resim okunamadı");
        int side = Math.min(b.getWidth(), b.getHeight());
        android.graphics.Bitmap square = android.graphics.Bitmap.createBitmap(b, (b.getWidth() - side) / 2, (b.getHeight() - side) / 2, side, side);
        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
        android.graphics.Bitmap.createScaledBitmap(square, 192, 192, true).compress(android.graphics.Bitmap.CompressFormat.PNG, 100, out);
        return out.toByteArray();
    }

    /** com.ornek -> com.ornek.clone1 -> com.ornek.clone2 */
    private static String next(String pkg) {
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("(.*\\.clone)(\\d{1,6})").matcher(pkg);
        return m.matches() ? m.group(1) + (Integer.parseInt(m.group(2)) + 1) : pkg + ".clone1";
    }

    private static EditText input(Activity a, LinearLayout box, String title, String value, int symbol, String description, Runnable action) {
        heading(a, box, title);
        LinearLayout row = Ui.row(a);
        EditText e = Ui.field(a, value, null);
        row.addView(e, new LinearLayout.LayoutParams(0, -2, 1));
        if (symbol != 0) row.addView(Ui.button(a, symbol, Ui.tx(a), description, action), Ui.dp(a, 44), Ui.dp(a, 44));
        box.addView(row);
        return e;
    }

    private static void heading(Activity a, LinearLayout box, String title) {
        TextView t = Ui.text(a, title, 16, Ui.mu(a));
        Ui.pad(t, 0, 8, 0, 0);
        box.addView(t);
    }

    private static Spinner spinner(Activity a, LinearLayout box, String title, List<String> items) {
        heading(a, box, title);
        Spinner s = new Spinner(a);
        s.setAdapter(new ArrayAdapter<>(a, android.R.layout.simple_spinner_dropdown_item, items));
        box.addView(s, -1, Ui.dp(a, 42));
        return s;
    }

    private static Spinner sdk(Activity a, LinearLayout box, String title, int current) {
        List<String> items = new ArrayList<>();
        for (int api = 1; api <= Math.max(36, current); api++) items.add(api + " · " + ApkInfo.android(api));
        Spinner s = spinner(a, box, title, items);
        s.setSelection(Math.max(1, current) - 1);
        return s;
    }
}
