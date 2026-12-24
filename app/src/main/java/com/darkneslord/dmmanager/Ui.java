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
import android.util.LruCache;
import java.text.SimpleDateFormat;
import java.util.concurrent.*;
import java.util.function.Consumer;

/** Ortak görünüm yardımcıları, ayarlar ve arka plan işleri. */
final class Ui {
    private Ui() { }

    static final Handler MAIN = new Handler(Looper.getMainLooper());
    static final ExecutorService WORK = Executors.newSingleThreadExecutor();
    static final ExecutorService IO = Executors.newFixedThreadPool(3);
    static final LruCache<String, Bitmap> CACHE = new LruCache<String, Bitmap>(12 * 1024 * 1024) {
        @Override protected int sizeOf(String k, Bitmap b) { return b.getByteCount(); }
    };
    static final String[] DATES = {"yy-MM-dd HH:mm", "yyyy-MM-dd HH:mm:ss", "dd.MM.yyyy HH:mm"};

    static SharedPreferences prefs(Context c) { return c.getSharedPreferences("dm", Context.MODE_PRIVATE); }
    static int dp(Context c, float v) { return Math.round(v * c.getResources().getDisplayMetrics().density); }

    static boolean dark(Context c) {
        int t = prefs(c).getInt("theme", 1);
        if (t == 0) return (c.getResources().getConfiguration().uiMode & 0x30) == 0x20;
        return t == 2;
    }
    static int bg(Context c) { return dark(c) ? 0xff303030 : 0xfffafafa; }
    static int card(Context c) { return dark(c) ? 0xff3a3a3a : 0xffffffff; }
    static int tx(Context c) { return dark(c) ? 0xffe6e6e6 : 0xff141414; }
    static int mu(Context c) { return dark(c) ? 0xffa0a0a0 : 0xff646464; }
    static int line(Context c) { return dark(c) ? 0xff484848 : 0xffd4d4d4; }
    static int sel(Context c) { return dark(c) ? 0x33ffffff : 0x22000000; }
    /** Klasör karoları tema rengini alır; gri tonlarda ve çok açık renklerde koyu karo kalır. */
    static int tileColor(Context c) {
        int b = bar(c);
        if (b == 0xff303030 || b == 0xff000000 || Color.luminance(b) > 0.5) return dark(c) ? 0xff4a4a4a : 0xff333333;
        return b;
    }
    static int accent(Context c) {
        int b = bar(c);
        return b == 0xff303030 || b == 0xff000000 || Color.luminance(b) > 0.5 ? 0xff1e88e5 : b;
    }
    static int bar(Context c) { return prefs(c).getInt("color", 0xff303030); }

    /** Seçilen tema renginin, mevcut yüzeyde (açık/koyu kart) okunur tonu. İkon/etiket rengi için; maviye düşmez, temanın kendi rengini izler. */
    static int themeTint(Context c) {
        float[] hsv = new float[3];
        android.graphics.Color.colorToHSV(bar(c), hsv);
        if (dark(c)) hsv[2] = Math.max(hsv[2], 0.85f);   // koyu yüzey → parlat
        else hsv[2] = Math.min(hsv[2], 0.45f);           // açık yüzey → koyult
        return android.graphics.Color.HSVToColor(hsv);
    }
    static int onBar(Context c) { return Color.luminance(bar(c)) > 0.5 ? 0xff222222 : 0xffffffff; }

    static String mt(long b) {
        if (b < 1024) return b + "B";
        if (b < 1048576) return String.format(Locale.US, "%.2fK", b / 1024.0);
        if (b < 1073741824) return String.format(Locale.US, "%.2fM", b / 1048576.0);
        return String.format(Locale.US, "%.2fG", b / 1073741824.0);
    }
    static SimpleDateFormat dateFormat(Context c) {
        return new SimpleDateFormat(DATES[prefs(c).getInt("date", 0)], Locale.US);
    }

    static void toast(Context c, String s) { Toast.makeText(c, s, Toast.LENGTH_SHORT).show(); }

    static void copy(Context c, String label, String value) {
        try {
            ((android.content.ClipboardManager) c.getSystemService(Context.CLIPBOARD_SERVICE))
                    .setPrimaryClip(android.content.ClipData.newPlainText(label, value));
            toast(c, "Kopyalandı");
        } catch (Throwable t) { toast(c, "Kopyalanamadı"); }
    }
    static String error(Throwable e) { return e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage(); }

    static TextView text(Context c, CharSequence s, float sp, int color) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        return t;
    }
    /** Orijinaldeki gibi: telefonun kendi yazı tipi, normal kalınlık. */
    static TextView bold(TextView t) { return t; }

    static LinearLayout column(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }
    static LinearLayout row(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setGravity(Gravity.CENTER_VERTICAL);
        return l;
    }
    static void pad(View v, int l, int t, int r, int b) {
        Context c = v.getContext();
        v.setPadding(dp(c, l), dp(c, t), dp(c, r), dp(c, b));
    }

    static Drawable icon(Context c, int res, int color) {
        Drawable d = c.getDrawable(res).mutate();
        d.setTint(color);
        return d;
    }

    static void ripple(View v) {
        android.util.TypedValue t = new android.util.TypedValue();
        v.getContext().getTheme().resolveAttribute(android.R.attr.selectableItemBackground, t, true);
        v.setBackgroundResource(t.resourceId);
    }

    /** ripple(v) gibi ama renkli/çizilmiş bir arka planı SİLMEDEN üzerine dokunma efekti bindirir.
     *  (Düz ripple(v), setBackgroundResource ile önceden ayarlanmış rengi tamamen değiştirip yok eder.) */
    static void rippleOver(View v, Drawable background) {
        v.setBackground(new RippleDrawable(android.content.res.ColorStateList.valueOf(0x33ffffff), background, null));
    }

    static ImageView button(Context c, int res, int color, String label, Runnable run) {
        ImageView v = new ImageView(c);
        v.setImageDrawable(icon(c, res, color));
        v.setContentDescription(label);
        pad(v, 12, 12, 12, 12);
        ripple(v);
        v.setOnClickListener(x -> run.run());
        return v;
    }

    static GradientDrawable round(int color, float radius) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(radius);
        return d;
    }

    /** Metinli menü satırı. */
    static TextView entry(Context c, String s, Runnable run) {
        TextView t = text(c, s, 15, tx(c));
        pad(t, 20, 13, 20, 13);
        ripple(t);
        t.setOnClickListener(x -> run.run());
        return t;
    }

    static Dialog list(Context c, String title, List<String> labels, Consumer<Integer> pick) {
        AlertDialog.Builder b = new AlertDialog.Builder(c).setItems(labels.toArray(new String[0]), (d, i) -> pick.accept(i));
        if (title != null) b.setTitle(title);
        return b.show();
    }

    /** Kart satırlarını box'a ekler; seçince dref[0]'ı kapatıp pick'i çağırır. cardList + cardSheet paylaşır. */
    private static void addCards(Context c, LinearLayout box, String[] labels, String[] subs,
                                 int[] icons, int[] colors, String[] badges, Dialog[] dref, Consumer<Integer> pick) {
        boolean dk = dark(c);
        int tint = themeTint(c);
        int cardCol = dk ? 0xff2b2b2b : 0xfff1f1f3, cardBorder = dk ? 0xff3a3a3a : 0xffe4e4e7;
        int iconBg = dk ? 0xff3a3a3a : 0xffe5e5e8;
        for (int i = 0; i < labels.length; i++) {
            LinearLayout r = row(c);
            r.setGravity(Gravity.CENTER_VERTICAL);
            pad(r, 12, 11, 12, 11);
            GradientDrawable cardBg = round(cardCol, dp(c, 14));
            cardBg.setStroke(dp(c, 1), cardBorder);
            ImageView iv = new ImageView(c);
            iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
            iv.setImageDrawable(icon(c, icons[i], tint));
            iv.setBackground(round(iconBg, dp(c, 11)));
            int ip = dp(c, 8);
            iv.setPadding(ip, ip, ip, ip);
            r.addView(iv, new LinearLayout.LayoutParams(dp(c, 40), dp(c, 40)));
            LinearLayout tcol = column(c);
            pad(tcol, 13, 0, 8, 0);
            tcol.addView(text(c, labels[i], 16, tx(c)));
            if (subs != null && i < subs.length && subs[i] != null)
                tcol.addView(text(c, subs[i], 12, mu(c)));
            r.addView(tcol, new LinearLayout.LayoutParams(0, -2, 1));
            if (badges != null && i < badges.length && badges[i] != null) {
                TextView badge = text(c, badges[i], 11, tint);
                pad(badge, 9, 3, 9, 3);
                badge.setBackground(round((tint & 0x00ffffff) | 0x22000000, dp(c, 20)));
                r.addView(badge);
            }
            rippleOver(r, cardBg);
            final int idx = i;
            r.setOnClickListener(v -> { if (dref[0] != null) dref[0].dismiss(); pick.accept(idx); });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
            lp.topMargin = dp(c, 6);
            box.addView(r, lp);
        }
    }

    /** İkonlu kart-liste (ortada diyalog). Seçince kapanır. */
    static Dialog cardList(Context c, String title, String[] labels, String[] subs,
                           int[] icons, int[] colors, String[] badges, Consumer<Integer> pick) {
        LinearLayout box = column(c);
        pad(box, 14, 6, 14, 12);
        final Dialog[] dref = new Dialog[1];
        addCards(c, box, labels, subs, icons, colors, badges, dref, pick);
        ScrollView sc = new ScrollView(c);
        sc.addView(box);
        AlertDialog d = new AlertDialog.Builder(c).setTitle(title).setView(sc).create();
        dref[0] = d;
        d.show();
        return d;
    }

    /** İkonlu kart-liste, alttan açılan çekmece (bottom sheet) biçiminde. */
    static Dialog cardSheet(Context c, String title, String[] labels, String[] subs,
                            int[] icons, int[] colors, String[] badges, Consumer<Integer> pick) {
        LinearLayout box = column(c);
        pad(box, 18, 14, 18, 22);
        View grab = new View(c);
        grab.setBackground(round(line(c), dp(c, 3)));
        LinearLayout.LayoutParams glp = new LinearLayout.LayoutParams(dp(c, 38), dp(c, 4));
        glp.gravity = Gravity.CENTER_HORIZONTAL;
        glp.bottomMargin = dp(c, 12);
        box.addView(grab, glp);
        if (title != null) {
            TextView t = text(c, title, 18, tx(c));
            pad(t, 4, 0, 0, 8);
            box.addView(t);
        }
        final Dialog[] dref = new Dialog[1];
        addCards(c, box, labels, subs, icons, colors, badges, dref, pick);
        ScrollView sc = new ScrollView(c);
        sc.addView(box);
        Dialog d = new Dialog(c);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        d.setContentView(sc);
        Window w = d.getWindow();
        if (w != null) {
            GradientDrawable sheet = new GradientDrawable();
            sheet.setColor(card(c));
            float r = dp(c, 20);
            sheet.setCornerRadii(new float[]{r, r, r, r, 0, 0, 0, 0});
            w.setBackgroundDrawable(sheet);
            w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            w.setGravity(Gravity.BOTTOM);
            w.setWindowAnimations(android.R.style.Animation_InputMethod);
        }
        dref[0] = d;
        d.show();
        return d;
    }

    /** Alttan açılan çekmece: nötr kart tile'lı 3 sütun grid; ikonlar seçilen tema rengine (themeTint) uyar. */
    static Dialog gridSheet(Context c, String title, String[] labels, int[] icons, Consumer<Integer> pick) {
        boolean dk = dark(c);
        LinearLayout box = column(c);
        pad(box, 14, 14, 14, 20);
        View grab = new View(c);
        grab.setBackground(round(line(c), dp(c, 3)));
        LinearLayout.LayoutParams glp = new LinearLayout.LayoutParams(dp(c, 38), dp(c, 4));
        glp.gravity = Gravity.CENTER_HORIZONTAL;
        glp.bottomMargin = dp(c, 12);
        box.addView(grab, glp);
        if (title != null) {
            TextView t = text(c, title, 18, tx(c));
            pad(t, 4, 0, 0, 10);
            box.addView(t);
        }
        final Dialog[] dref = new Dialog[1];
        LinearLayout rowl = null;
        for (int i = 0; i < labels.length; i++) {
            if (i % 3 == 0) {
                rowl = new LinearLayout(c);
                rowl.setOrientation(LinearLayout.HORIZONTAL);
                LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(-1, -2);
                if (i > 0) rlp.topMargin = dp(c, 9);
                box.addView(rowl, rlp);
            }
            LinearLayout tile = column(c);
            tile.setGravity(Gravity.CENTER);
            pad(tile, 6, 15, 6, 15);
            GradientDrawable bg = round(dk ? 0xff2b2b2b : 0xfff5f6f8, dp(c, 16));
            bg.setStroke(dp(c, 1), dk ? 0xff3a3a3a : 0xffe8eaed);
            tile.setBackground(new RippleDrawable(android.content.res.ColorStateList.valueOf(sel(c)), bg, null));
            tile.setClickable(true);
            final int idx = i;
            tile.setOnClickListener(v -> { if (dref[0] != null) dref[0].dismiss(); pick.accept(idx); });
            ImageView iv = new ImageView(c);
            iv.setImageDrawable(icon(c, icons[i], themeTint(c)));
            tile.addView(iv, dp(c, 28), dp(c, 28));
            TextView lb = text(c, labels[i], 12.5f, tx(c));
            lb.setGravity(Gravity.CENTER);
            pad(lb, 0, 9, 0, 0);
            tile.addView(lb);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1);
            if (i % 3 != 0) lp.leftMargin = dp(c, 9);
            rowl.addView(tile, lp);
        }
        int rem = labels.length % 3;
        if (rem != 0) for (int f = rem; f < 3; f++) {
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1);
            lp.leftMargin = dp(c, 9);
            rowl.addView(new View(c), lp);
        }
        ScrollView sc = new ScrollView(c);
        sc.addView(box);
        Dialog d = new Dialog(c);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        d.setContentView(sc);
        Window w = d.getWindow();
        if (w != null) {
            GradientDrawable sheet = new GradientDrawable();
            sheet.setColor(card(c));
            float r = dp(c, 20);
            sheet.setCornerRadii(new float[]{r, r, r, r, 0, 0, 0, 0});
            w.setBackgroundDrawable(sheet);
            w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            w.setGravity(Gravity.BOTTOM);
            w.setWindowAnimations(android.R.style.Animation_InputMethod);
        }
        dref[0] = d;
        d.show();
        return d;
    }

    static EditText field(Context c, String value, String hint) {
        EditText e = new EditText(c);
        e.setText(value);
        e.setHint(hint);
        e.setSingleLine(true);
        return e;
    }

    static LinearLayout boxed(Context c, View... views) {
        LinearLayout l = column(c);
        pad(l, 20, 8, 20, 0);
        for (View v : views) l.addView(v);
        return l;
    }

    static void ask(Context c, String title, String value, Consumer<String> ok) {
        EditText e = field(c, value, null);
        AlertDialog d = new AlertDialog.Builder(c).setTitle(title).setView(boxed(c, e))
                .setNegativeButton("İptal", null).setPositiveButton("Tamam", (x, w) -> ok.accept(e.getText().toString().trim())).create();
        d.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE);
        d.show();
        e.requestFocus();
        int dot = value.lastIndexOf('.');
        e.setSelection(0, dot > 0 ? dot : value.length());
    }

    static void confirm(Context c, String title, String message, String yes, Runnable run) {
        new AlertDialog.Builder(c).setTitle(title).setMessage(message)
                .setNegativeButton("İptal", null).setPositiveButton(yes, (d, w) -> run.run()).show();
    }

    static void message(Context c, String title, String message) {
        new AlertDialog.Builder(c).setTitle(title).setMessage(message).setPositiveButton("Kapat", null).show();
    }

    static View pairs(Context c, String... kv) {
        LinearLayout l = column(c);
        pad(l, 20, 10, 20, 0);
        for (int i = 0; i + 1 < kv.length; i += 2) {
            LinearLayout r = new LinearLayout(c);
            pad(r, 0, 4, 0, 4);
            r.addView(text(c, kv[i], 13, mu(c)), new LinearLayout.LayoutParams(dp(c, 100), -2));
            TextView v = text(c, kv[i + 1], 13, tx(c));
            v.setTextIsSelectable(true);
            r.addView(v, new LinearLayout.LayoutParams(0, -2, 1));
            l.addView(r);
        }
        ScrollView s = new ScrollView(c);
        s.addView(l);
        return s;
    }

    interface Job<T> { T run() throws Exception; }

    /** İşi arka planda yapar; uzun sürerse "İşleniyor" penceresi açar. */
    static <T> void task(Activity a, Job<T> job, Consumer<T> done) {
        ProgressBar bar = new ProgressBar(a);
        LinearLayout box = row(a);
        pad(box, 24, 20, 24, 20);
        box.addView(bar);
        TextView t = text(a, "İşleniyor…", 15, tx(a));
        pad(t, 16, 0, 0, 0);
        box.addView(t);
        AlertDialog wait = new AlertDialog.Builder(a).setView(box).setCancelable(false).create();
        Runnable show = () -> { if (!a.isDestroyed()) wait.show(); };
        MAIN.postDelayed(show, 200);
        WORK.execute(() -> {
            T value = null;
            Throwable fail = null;
            try { value = job.run(); } catch (Throwable e) { fail = e; }
            T v = value;
            Throwable f = fail;
            MAIN.post(() -> {
                MAIN.removeCallbacks(show);
                if (a.isDestroyed()) return;
                if (wait.isShowing()) wait.dismiss();
                if (f != null) { toast(a, error(f)); done.accept(null); }
                else done.accept(v);
            });
        });
    }

    /** Küçük resim/ikon yükler; satır bu arada başka dosyaya geçtiyse dokunmaz. */
    static void image(ImageView view, String key, Job<Bitmap> job) {
        view.setTag(key);
        Bitmap b = CACHE.get(key);
        if (b != null) { view.setImageBitmap(b); return; }
        view.setImageDrawable(null);
        IO.execute(() -> {
            if (!key.equals(view.getTag())) return;
            Bitmap r;
            try { r = job.run(); } catch (Throwable e) { return; }
            if (r == null) return;
            CACHE.put(key, r);
            MAIN.post(() -> { if (key.equals(view.getTag())) view.setImageBitmap(r); });
        });
    }

    static Bitmap bitmap(Drawable d, int size) {
        Bitmap b = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        d.setBounds(0, 0, size, size);
        d.draw(new Canvas(b));
        return b;
    }

    static Bitmap decode(String path, int max) {
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(path, o);
        o.inSampleSize = 1;
        while (Math.max(o.outWidth, o.outHeight) / o.inSampleSize > max) o.inSampleSize *= 2;
        o.inJustDecodeBounds = false;
        return BitmapFactory.decodeFile(path, o);
    }
}
