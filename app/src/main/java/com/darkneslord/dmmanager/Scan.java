package com.darkneslord.dmmanager;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Dialog;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Environment;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.regex.Pattern;
import org.json.JSONArray;

/**
 * Anahtar kelime taraması: bir uygulamada premium/VIP/kilit kontrollerinin NEREDE olduğunu bulur,
 * her birinin NE YAPTIĞINI (sabit, alan döndürüyor, koşullu, devrediyor) söyler ve NASIL
 * değiştirileceğini önerir. Sadece okuma/analiz yapar; değişikliği kullanıcı onaylar.
 */
final class Scan {
    private Scan() { }

    static final int GATE = 0, FIELD = 1, STRING = 2;

    static final class Finding {
        String type;      // Lcom/app/Store;
        String member;    // isPro()Z  ya da  mIsPro:Z  ya da  dize metni
        String title, sub, advice;
        int kind, line, score;
        boolean patched, concrete = true;
        boolean booleanGate() { return kind == GATE && member.endsWith(")Z") && concrete; }
    }

    // ---- kelime listesi ----

    static final String[] DEFAULTS = {
            "isPro", "isPremium", "isVip", "isPaid", "isPurchased", "isSubscribed",
            "isUnlocked", "isProUser", "isPremiumUser", "isAdFree", "isActivated", "isRegistered",
            "isFull", "hasPremium", "hasPro", "hasSubscription", "hasPurchased", "checkPremium",
            "checkVip", "premium", "vip", "unlock", "subscri", "purchas",
            "billing", "licen", "trial", "adfree", "ad_free", "entitled",
            "upgrade", "paywall", "sku_", "vipuser", "alreadyvip", "unlocked",
            "adremoved", "gopremium", "removed_ads", "is_subscribed", "subscribe_pro", "ispurchase",
            "purchase", "getpremium", "mispremium", "subscribe", "isuservip", "vipaccess",
            "proaccess", "premiumaccess", "subscribeduser", "prosubscription", "premiumsubscription", "purchasedsubscription",
            "vipsubscription", "is_vip_subscribed", "is_pro_subscribed", "is_premium_subscribed", "pro_member", "premium_member",
            "subscribed_member", "pro_membership", "premium_membership", "purchased_membership", "vip_membership", "is_vip_member",
            "is_pro_member", "is_premium_member", "vip_status", "pro_status", "premium_status", "vip_plan",
            "pro_plan", "premium_plan", "vip_upgrade", "pro_upgrade", "premium_upgrade", "vip_feature",
            "pro_feature", "premium_feature", "vip_content", "pro_content", "premium_content", "accountType",
            "pro_offer", "premium_offer", "vip_offer", "donate", "isdonate", "is_vip_purchased",
            "donate_and_remove_ads", "donate_remove_ads", "no_ads", "remove_ads", "ad_removal", "vip_purchase",
            "pro_purchase", "premium_purchase", "subscription_plan", "subscribed_plan", "vip_plan_purchase", "pro_plan_purchase",
            "premium_plan_purchase", "upgrade_to_vip", "upgrade_to_pro", "upgrade_to_premium", "buy_premium", "buy_pro",
            "buy_vip", "purchased_vip", "purchased_pro", "purchased_premium", "membership_plan", "vip_membership_plan",
            "pro_membership_plan", "premium_membership_plan", "get_member_features", "user_features", "avail_vip_features", "avail_pro_features",
            "avail_premium_features", "membership_status", "vip_membership_status", "pro_membership_status", "premium_membership_status", "show_vip_content",
            "show_pro_content", "show_premium_content", "unlock_member_benefits", "member_discounts", "special_offers", "exclusive_access",
            "get_all_features", "complete_feature_set", "liftime", "Remove Ads", "Restore Successful", "Hitellimit",
            "UserCreditCount"};

    static File keywordsFile() {
        File d = new File(Environment.getExternalStorageDirectory(), "DMManager/Regex");
        d.mkdirs();
        return new File(d, "kelimeler.json");
    }

    static List<String> keywords() {
        try {
            File f = keywordsFile();
            if (f.exists()) {
                JSONArray a = new JSONArray(new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8));
                List<String> r = new ArrayList<>();
                for (int i = 0; i < a.length(); i++) { String s = a.getString(i).trim(); if (!s.isEmpty()) r.add(s); }
                if (!r.isEmpty()) return r;
            }
        } catch (Exception ignored) { }
        return new ArrayList<>(Arrays.asList(DEFAULTS));
    }

    static void saveKeywords(List<String> k) throws Exception {
        JSONArray a = new JSONArray();
        for (String s : k) { String t = s.trim(); if (!t.isEmpty()) a.put(t); }
        Files.write(keywordsFile().toPath(), a.toString(1).getBytes(StandardCharsets.UTF_8));
    }

    static Pattern pattern(List<String> words) {
        StringBuilder sb = new StringBuilder();
        for (String w : words) { if (sb.length() > 0) sb.append('|'); sb.append(Pattern.quote(w)); }
        return Pattern.compile(sb.length() == 0 ? "\\u0000" : sb.toString(), Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    }

    // ---- bir sınıfın analizi ----

    static List<Finding> inClass(String type, String smali, Pattern kw) {
        List<Finding> r = new ArrayList<>();
        String[] rows = smali.split("\n");
        int s = type.lastIndexOf('/');
        String cls = type.substring(s < 0 ? 1 : s + 1, type.length() - 1);
        for (int i = 0; i < rows.length; i++) {
            String row = rows[i].trim();
            if (row.startsWith(".method ")) {
                String nd = row.substring(row.lastIndexOf(' ') + 1);  // ad(args)Dönüş
                int par = nd.indexOf('(');
                if (par < 0) continue;
                String name = nd.substring(0, par), ret = nd.substring(nd.lastIndexOf(')') + 1);
                if (!kw.matcher(name).find()) continue;
                boolean abs = row.contains(" abstract ") || row.contains(" native ");
                Finding f = new Finding();
                f.type = type; f.member = nd; f.line = i + 1; f.kind = GATE; f.concrete = !abs;
                f.title = cls + " › " + nd;
                if (ret.equals("Z")) {
                    f.score = abs ? 55 : 100;
                    f.sub = abs ? "Boolean kapı · soyut/arabirim — gerçek gövdeyi uygulayan sınıfı bul" : "Boolean kapı · " + behavior(rows, i);
                    f.advice = abs ? "\"Kullanımlar\" ile çağıran ve uygulayan sınıfları bul." : "\"Hep açık\" dokunuşu: gövdeyi  const/4 v0, 0x1  +  return v0  yapar.";
                } else if (ret.equals("V")) {
                    f.score = 45;
                    f.sub = "Dönüşsüz metot · kurulum/kilit çağrısı olabilir";
                    f.advice = "Çağrısını \"Kullanımlar\" ile bul; gerekirse nop'la.";
                } else {
                    f.score = 40;
                    f.sub = "Metot (" + ret + ") · ad eşleşti";
                    f.advice = "Mantığını \"Aç\" ile incele.";
                }
                r.add(f);
            } else if (row.startsWith(".field ")) {
                String decl = row.split(" = ")[0];
                String nt = decl.substring(decl.lastIndexOf(' ') + 1);  // ad:Tip
                int col = nt.indexOf(':');
                if (col < 0) continue;
                String name = nt.substring(0, col), ftype = nt.substring(col + 1);
                if (!kw.matcher(name).find()) continue;
                Finding f = new Finding();
                f.type = type; f.member = nt; f.line = i + 1; f.kind = FIELD;
                f.title = cls + " › " + nt;
                boolean b = ftype.equals("Z");
                f.score = b ? 70 : 30;
                f.sub = b ? "Boolean alan · bu alanı okuyan iget'ler kontrol noktasıdır" : "Alan (" + ftype + ")";
                f.advice = "\"Kullanımlar\" ile bu alanı okuyan yerleri bul.";
                r.add(f);
            } else if (row.startsWith("const-string")) {
                int q = row.indexOf('"');
                if (q < 0 || row.length() - q < 3) continue;
                String val = row.substring(q + 1, row.length() - 1);
                if (val.length() > 60 || val.contains(" ") || !kw.matcher(val).find()) continue;
                Finding f = new Finding();
                f.type = type; f.member = val; f.line = i + 1; f.kind = STRING; f.score = 20;
                f.title = "\"" + val + "\"";
                f.sub = cls + " · dize (SKU / bayrak olabilir)";
                f.advice = "Bu dizeyi kullanan kontrolü \"Kullanımlar\" ile bul.";
                r.add(f);
            }
        }
        return r;
    }

    /** Boolean metot gövdesinin özeti: asıl kontrolün fikri. */
    private static String behavior(String[] rows, int start) {
        boolean field = false, invoke = false, cond = false, cTrue = false, cFalse = false;
        String fname = null;
        int body = 0;
        for (int j = start + 1; j < rows.length; j++) {
            String t = rows[j].trim();
            if (t.equals(".end method")) break;
            if (t.isEmpty() || t.startsWith(".") || t.startsWith("#") || t.startsWith(":")) continue;
            body++;
            if (t.startsWith("iget-boolean") || t.startsWith("sget-boolean")) {
                field = true;
                int a = t.indexOf("->"), c = a < 0 ? -1 : t.indexOf(':', a);
                if (a > 0 && c > 0) fname = t.substring(a + 2, c);
            } else if (t.startsWith("invoke-")) invoke = true;
            else if (t.startsWith("if-")) cond = true;
            else if (t.matches("const(?:/4|/16)? [vp]\\d+, 0x1")) cTrue = true;
            else if (t.matches("const(?:/4|/16)? [vp]\\d+, 0x0")) cFalse = true;
        }
        if (body <= 2 && cTrue && !cond) return "sabit TRUE (zaten açık)";
        if (body <= 2 && cFalse && !cond) return "sabit FALSE (kilitli)";
        if (field && !cond) return "alan döndürüyor: " + (fname == null ? "?" : fname);
        if (cond) return "koşullu kontrol";
        if (invoke) return "başka metoda devrediyor";
        return "karmaşık";
    }

    // ---- sonuç ekranı ----

    interface Callbacks {
        void open(Finding f);
        void patch(Finding f);
        void usages(Finding f);
        void keywords();
    }

    static void show(Activity a, List<Finding> all, Callbacks cb) {
        boolean dk = Ui.dark(a);
        int accent = Ui.accent(a);
        Dialog d = new Dialog(a);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout box = Ui.column(a);

        LinearLayout head = Ui.row(a);
        head.setGravity(Gravity.CENTER_VERTICAL);
        Ui.pad(head, 20, 14, 6, 6);
        ImageView ic = new ImageView(a);
        ic.setImageDrawable(Ui.icon(a, R.drawable.g_scan, accent));
        head.addView(ic, Ui.dp(a, 24), Ui.dp(a, 24));
        TextView title = Ui.text(a, "Anahtar kelime taraması", 20, Ui.tx(a));
        title.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        Ui.pad(title, 12, 0, 0, 0);
        head.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
        head.addView(Ui.button(a, R.drawable.g_x, Ui.tx(a), "Kapat", d::dismiss), Ui.dp(a, 48), Ui.dp(a, 48));
        box.addView(head);

        int gates = 0, fields = 0, strings = 0;
        for (Finding f : all) { if (f.kind == GATE) gates++; else if (f.kind == FIELD) fields++; else strings++; }
        TextView sum = Ui.text(a, gates + " kapı · " + fields + " alan · " + strings + " dize. En olası kontrol en üstte.", 13, Ui.mu(a));
        Ui.pad(sum, 20, 0, 20, 8);
        box.addView(sum);

        LinearLayout body = Ui.column(a);
        Ui.pad(body, 12, 0, 12, 8);
        ScrollView sv = new ScrollView(a);
        sv.addView(body);
        box.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1));

        for (Finding f : all) body.addView(card(a, f, dk, accent, cb));

        View line = new View(a);
        line.setBackgroundColor(dk ? 0xff444444 : 0xffe8eaed);
        box.addView(line, -1, Ui.dp(a, 1));
        LinearLayout foot = Ui.row(a);
        foot.setGravity(Gravity.CENTER_VERTICAL);
        Ui.pad(foot, 8, 4, 8, 8);
        LinearLayout kw = Ui.row(a);
        kw.setGravity(Gravity.CENTER_VERTICAL);
        Ui.pad(kw, 12, 0, 12, 0);
        Ui.ripple(kw);
        ImageView ki = new ImageView(a);
        ki.setImageDrawable(Ui.icon(a, R.drawable.g_edit, accent));
        kw.addView(ki, Ui.dp(a, 20), Ui.dp(a, 20));
        TextView kt = Ui.text(a, "Kelimeleri düzenle", 14, accent);
        kt.setTypeface(Typeface.DEFAULT_BOLD);
        Ui.pad(kt, 8, 0, 0, 0);
        kw.addView(kt);
        kw.setOnClickListener(v -> { d.dismiss(); cb.keywords(); });
        foot.addView(kw, new LinearLayout.LayoutParams(-2, Ui.dp(a, 48)));
        foot.addView(new View(a), new LinearLayout.LayoutParams(0, 1, 1));
        TextView close = Ui.text(a, "Kapat", 14, accent);
        close.setTypeface(Typeface.DEFAULT_BOLD);
        close.setGravity(Gravity.CENTER);
        Ui.pad(close, 16, 0, 16, 0);
        Ui.ripple(close);
        close.setOnClickListener(v -> d.dismiss());
        foot.addView(close, new LinearLayout.LayoutParams(-2, Ui.dp(a, 48)));
        box.addView(foot);

        d.setContentView(box);
        d.getWindow().setBackgroundDrawableResource(dk ? R.drawable.dialog_bg_rounded_dark : R.drawable.dialog_bg_rounded);
        d.show();
        android.util.DisplayMetrics dm = a.getResources().getDisplayMetrics();
        d.getWindow().setLayout(Math.min(Ui.dp(a, 460), dm.widthPixels - Ui.dp(a, 24)), (int) (dm.heightPixels * 0.88f));
    }

    private static int[] typeColors(int kind, boolean dk) {
        if (kind == GATE) return new int[]{0xff39b77a, dk ? 0xff16331f : 0xffe4f5ea};
        if (kind == FIELD) return new int[]{0xff4d9ee8, dk ? 0xff14293b : 0xffe6f1fb};
        return new int[]{0xffb07ce0, dk ? 0xff2c1f3b : 0xfff1e9fb};
    }

    private static TextView pill(Activity a, String text, int fg, int bgc, int leftMargin) {
        TextView p = Ui.text(a, text, 9.5f, fg);
        p.setTypeface(Typeface.DEFAULT_BOLD);
        p.setBackground(Ui.round(bgc, Ui.dp(a, 6)));
        Ui.pad(p, 7, 3, 7, 3);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
        lp.leftMargin = Ui.dp(a, leftMargin);
        p.setLayoutParams(lp);
        return p;
    }

    private static View card(Activity a, Finding f, boolean dk, int accent, Callbacks cb) {
        int tint = Ui.themeTint(a);
        LinearLayout c = Ui.column(a);
        GradientDrawable bg = Ui.round(dk ? 0xff1c242a : 0xffffffff, Ui.dp(a, 15));
        bg.setStroke(Ui.dp(a, 1), dk ? 0xff2a333a : 0xffe3e5e8);
        c.setBackground(bg);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = Ui.dp(a, 9);
        c.setLayoutParams(lp);

        LinearLayout top = Ui.row(a);
        top.setGravity(Gravity.CENTER_VERTICAL);
        Ui.pad(top, 13, 12, 13, 8);
        int[] col = typeColors(f.kind, dk);
        int ticon = f.kind == GATE ? R.drawable.g_lock : f.kind == FIELD ? R.drawable.g_db : R.drawable.g_str;
        ImageView chip = new ImageView(a);
        chip.setImageDrawable(Ui.icon(a, ticon, col[0]));
        chip.setBackground(Ui.round(col[1], Ui.dp(a, 10)));
        int pad = Ui.dp(a, 7);
        chip.setPadding(pad, pad, pad, pad);
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(Ui.dp(a, 34), Ui.dp(a, 34));
        clp.rightMargin = Ui.dp(a, 11);
        top.addView(chip, clp);

        LinearLayout mid = Ui.column(a);
        TextView t = Ui.text(a, f.title, 13.5f, Ui.tx(a));
        t.setTypeface(Typeface.create(Typeface.MONOSPACE, Typeface.BOLD));
        t.setSingleLine(true);
        t.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        mid.addView(t);
        TextView meta = Ui.text(a, f.sub, 11.5f, Ui.mu(a));
        meta.setSingleLine(true);
        meta.setEllipsize(TextUtils.TruncateAt.END);
        Ui.pad(meta, 0, 3, 0, 0);
        mid.addView(meta);
        top.addView(mid, new LinearLayout.LayoutParams(0, -2, 1));

        LinearLayout pills = Ui.row(a);
        pills.addView(pill(a, f.kind == GATE ? "KAPI" : f.kind == FIELD ? "ALAN" : "DİZE", col[0], col[1], 0));
        if (f.booleanGate()) pills.addView(pill(a, "RİSKLİ", 0xffe0675c, dk ? 0xff3a1b1a : 0xfffdeae8, 5));
        top.addView(pills);
        c.addView(top);

        TextView adv = Ui.text(a, f.advice, 11.5f, dk ? 0xff9aa6ad : 0xff5f6368);
        Ui.pad(adv, 13, 0, 13, 10);
        c.addView(adv);

        View sep = new View(a);
        sep.setBackgroundColor(dk ? 0xff2a333a : 0xfff1f3f4);
        c.addView(sep, new LinearLayout.LayoutParams(-1, Ui.dp(a, 1)));

        LinearLayout row = Ui.row(a);
        row.addView(tile(a, R.drawable.g_folder_open, "Aç", tint, () -> cb.open(f)));
        row.addView(vsep(a, dk));
        row.addView(tile(a, R.drawable.g_link, "Kullanımlar", tint, () -> cb.usages(f)));
        if (f.booleanGate()) {
            row.addView(vsep(a, dk));
            int amber = 0xffd98f24, green = 0xff39b77a;
            LinearLayout patch = tile(a, f.patched ? R.drawable.g_done : R.drawable.g_unlock,
                    f.patched ? "✓ Kilit açık" : "Kilidi aç", f.patched ? green : amber, null);
            ImageView pi = (ImageView) patch.getChildAt(0);
            TextView pt = (TextView) patch.getChildAt(1);
            patch.setOnClickListener(v -> {
                cb.patch(f);
                f.patched = true;
                pi.setImageDrawable(Ui.icon(a, R.drawable.g_done, green));
                pt.setText("✓ Kilit açık");
                pt.setTextColor(green);
            });
            row.addView(patch);
        }
        c.addView(row);
        return c;
    }

    private static View vsep(Activity a, boolean dk) {
        View v = new View(a);
        v.setBackgroundColor(dk ? 0xff2a333a : 0xfff1f3f4);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(Ui.dp(a, 1), Ui.dp(a, 30));
        lp.gravity = Gravity.CENTER_VERTICAL;
        v.setLayoutParams(lp);
        return v;
    }

    /** İkon üstte, altında kısa yazı; tıklanabilir aksiyon tile'ı. run null ise tıklama çağıran ayarlar. */
    private static LinearLayout tile(Activity a, int icon, String label, int color, Runnable run) {
        LinearLayout t = Ui.column(a);
        t.setGravity(Gravity.CENTER);
        Ui.pad(t, 2, 10, 2, 10);
        Ui.ripple(t);
        t.setClickable(true);
        if (run != null) t.setOnClickListener(v -> run.run());
        ImageView iv = new ImageView(a);
        iv.setImageDrawable(Ui.icon(a, icon, color));
        t.addView(iv, Ui.dp(a, 20), Ui.dp(a, 20));
        TextView lb = Ui.text(a, label, 11.5f, color);
        lb.setGravity(Gravity.CENTER);
        lb.setSingleLine(true);
        Ui.pad(lb, 0, 5, 0, 0);
        t.addView(lb);
        t.setLayoutParams(new LinearLayout.LayoutParams(0, -2, 1));
        return t;
    }

    /** Kelime listesi düzenleyici (satır başına bir kelime). */
    static void editKeywords(Activity a, Runnable after) {
        EditText e = new EditText(a);
        e.setText(TextUtils.join("\n", keywords()));
        e.setGravity(Gravity.TOP);
        e.setTextSize(14);
        e.setTypeface(Typeface.MONOSPACE);
        e.setMinLines(8);
        ScrollView sv = new ScrollView(a);
        LinearLayout box = Ui.boxed(a,
                Ui.text(a, "Her satıra bir kelime. Metot, alan ve dize adlarında bu parçalar aranır (büyük/küçük harf önemsiz).", 13, Ui.mu(a)), e);
        sv.addView(box);
        new AlertDialog.Builder(a).setTitle("Taranacak kelimeler").setView(sv)
                .setNeutralButton("Varsayılana dön", (d, w) -> {
                    try { saveKeywords(Arrays.asList(DEFAULTS)); } catch (Exception ex) { Ui.toast(a, Ui.error(ex)); }
                    if (after != null) after.run();
                })
                .setNegativeButton("İptal", null)
                .setPositiveButton("Kaydet", (d, w) -> {
                    try { saveKeywords(Arrays.asList(e.getText().toString().split("\n"))); Ui.toast(a, "Kaydedildi"); }
                    catch (Exception ex) { Ui.toast(a, Ui.error(ex)); }
                    if (after != null) after.run();
                }).show();
    }
}
