package com.darkneslord.dmmanager;

import android.app.AlertDialog;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.provider.OpenableColumns;
import android.view.Gravity;
import android.view.View;
import android.widget.*;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.json.JSONArray;
import org.json.JSONObject;

/** İşlev çubuğunu düzenle: gruplar, düğme ekle/düzenle/taşı/sil, MT .json içe al / dışa ver. */
public class FuncBarActivity extends BaseActivity {
    private static final int REQ_IMPORT = 41, REQ_EXPORT = 42;
    private List<FuncBar.Group> groups;
    private int cur;
    private LinearLayout tabs, list;

    @Override protected void onCreate(Bundle s) {
        super.onCreate(s);
        groups = FuncBar.groups(this);
        cur = FuncBar.current(this, groups.size());
        LinearLayout root = Ui.column(this);
        root.setBackgroundColor(Ui.bg(this));
        LinearLayout h = header("İşlev çubuğu");
        action(h, R.drawable.i_plus, "Ekle", () -> edit(-1));
        action(h, R.drawable.i_more, "Seçenekler", this::more);
        root.addView(h);
        HorizontalScrollView ts = new HorizontalScrollView(this);
        ts.setHorizontalScrollBarEnabled(false);
        tabs = Ui.row(this);
        ts.addView(tabs);
        root.addView(ts, -1, Ui.dp(this, 44));
        ScrollView sv = new ScrollView(this);
        list = Ui.column(this);
        sv.addView(list);
        root.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1));
        setContentView(root);
        fill();
    }

    private FuncBar.Group group() { return groups.get(cur); }

    private void commit() {
        FuncBar.save(this, groups);
        FuncBar.setCurrent(this, cur);
        fill();
    }

    private void fill() {
        tabs.removeAllViews();
        for (int i = 0; i < groups.size(); i++) {
            int k = i;
            TextView t = Ui.text(this, groups.get(i).name, 14, i == cur ? Ui.accent(this) : Ui.mu(this));
            t.setGravity(Gravity.CENTER);
            Ui.pad(t, 16, 0, 16, 0);
            Ui.ripple(t);
            if (i == cur) t.setBackground(underline());
            t.setOnClickListener(v -> { cur = k; commit(); });
            tabs.addView(t, -2, -1);
        }
        tabs.addView(Ui.button(this, R.drawable.m_gear, Ui.mu(this), "Grup ayarları", this::groupMenu), Ui.dp(this, 44), -1);

        list.removeAllViews();
        JSONArray items = group().items;
        for (int i = 0; i < items.length(); i++) {
            JSONObject o = items.optJSONObject(i);
            if (o == null) continue;
            int k = i;
            LinearLayout row = Ui.row(this);
            Ui.pad(row, 16, 8, 8, 8);
            Ui.ripple(row);
            LinearLayout texts = Ui.column(this);
            TextView label = Ui.text(this, o.optString("b", "?"), 17, Ui.tx(this));
            label.setSingleLine(true);
            texts.addView(label);
            String sub = FuncBar.name(o.optInt("a"));
            if (o.has("g") && o.optInt("g", FuncBar.NONE) != FuncBar.NONE) sub += "  ·  uzun: " + FuncBar.name(o.optInt("g"));
            texts.addView(Ui.text(this, sub, 12, Ui.mu(this)));
            row.addView(texts, new LinearLayout.LayoutParams(0, -2, 1));
            row.addView(Ui.button(this, R.drawable.i_up, Ui.mu(this), "Yukarı", () -> move(k, -1)), Ui.dp(this, 40), Ui.dp(this, 40));
            row.addView(Ui.button(this, R.drawable.i_down, Ui.mu(this), "Aşağı", () -> move(k, 1)), Ui.dp(this, 40), Ui.dp(this, 40));
            row.setOnClickListener(v -> edit(k));
            row.setOnLongClickListener(v -> {
                Ui.list(this, o.optString("b"), Arrays.asList("Düzenle", "Kopyasını oluştur", "Başka gruba taşı", "Sil"), w -> {
                    if (w == 0) edit(k);
                    else if (w == 1) { try { insertAt(group().items, k + 1, new JSONObject(o.toString())); commit(); } catch (Exception ignored) { } }
                    else if (w == 2) moveToGroup(k);
                    else Ui.confirm(this, "Sil", "\"" + o.optString("b") + "\" silinsin mi?", "Sil", () -> { group().items.remove(k); commit(); });
                });
                return true;
            });
            list.addView(row);
        }
        if (items.length() == 0) {
            TextView e = Ui.text(this, "Bu grupta düğme yok. Sağ üstteki + ile ekle ya da ⋮ › İçe al ile bir .json dosyası yükle.", 14, Ui.mu(this));
            Ui.pad(e, 16, 20, 16, 20);
            list.addView(e);
        }
    }

    private android.graphics.drawable.Drawable underline() {
        android.graphics.drawable.GradientDrawable line = new android.graphics.drawable.GradientDrawable();
        line.setColor(Ui.accent(this));
        android.graphics.drawable.LayerDrawable d = new android.graphics.drawable.LayerDrawable(new android.graphics.drawable.Drawable[]{line});
        d.setLayerInset(0, 0, Ui.dp(this, 41), 0, 0);
        return d;
    }

    private static void insertAt(JSONArray a, int at, Object v) throws Exception {
        for (int i = a.length(); i > at; i--) a.put(i, a.get(i - 1));
        a.put(at, v);
    }

    private void move(int i, int d) {
        JSONArray a = group().items;
        int j = i + d;
        if (j < 0 || j >= a.length()) return;
        try { Object x = a.get(i); a.put(i, a.get(j)); a.put(j, x); } catch (Exception ignored) { }
        commit();
    }

    private void moveToGroup(int i) {
        List<String> names = new ArrayList<>();
        for (FuncBar.Group g : groups) names.add(g.name);
        Ui.list(this, "Hangi gruba?", names, w -> {
            if (w == cur) return;
            groups.get(w).items.put(group().items.opt(i));
            group().items.remove(i);
            commit();
        });
    }

    // ---- Grup işlemleri ----

    private void more() {
        Ui.list(this, null, Arrays.asList("Grup ekle", "İçe al", "Dışa ver", "Varsayılana sıfırla"), w -> {
            if (w == 0) Ui.ask(this, "Grup ekle", "", n -> {
                if (n.isEmpty()) return;
                groups.add(new FuncBar.Group(n, new JSONArray()));
                cur = groups.size() - 1;
                commit();
            });
            else if (w == 1) startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"), REQ_IMPORT);
            else if (w == 2) startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                    .setType("application/json").putExtra(Intent.EXTRA_TITLE, group().name + ".islevcubugu.json"), REQ_EXPORT);
            else Ui.confirm(this, "Varsayılana sıfırla", "\"" + group().name + "\" grubu varsayılan sembol düğmelerine dönsün mü?", "Sıfırla", () -> {
                group().items = FuncBar.defaults();
                commit();
            });
        });
    }

    private void groupMenu() {
        Ui.list(this, group().name, Arrays.asList("Yeniden adlandır", "Grubu sil"), w -> {
            if (w == 0) Ui.ask(this, "Yeniden adlandır", group().name, n -> { if (!n.isEmpty()) { group().name = n; commit(); } });
            else if (groups.size() == 1) Ui.toast(this, "Son grup silinemez");
            else Ui.confirm(this, "Grubu sil", "\"" + group().name + "\" ve içindeki düğmeler silinsin mi?", "Sil", () -> {
                groups.remove(cur);
                cur = Math.max(0, cur - 1);
                commit();
            });
        });
    }

    @Override protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (res != RESULT_OK || data == null || data.getData() == null) return;
        Uri u = data.getData();
        if (req == REQ_IMPORT) {
            try (InputStream in = getContentResolver().openInputStream(u)) {
                java.io.ByteArrayOutputStream buf = new java.io.ByteArrayOutputStream();
                byte[] b = new byte[8192];
                for (int n; (n = in.read(b)) > 0; ) { buf.write(b, 0, n); if (buf.size() > 2_000_000) throw new Exception("Dosya çok büyük"); }
                String text = new String(buf.toByteArray(), StandardCharsets.UTF_8);
                FuncBar.Group g = FuncBar.parse(text, displayName(u));
                groups.add(g);
                cur = groups.size() - 1;
                commit();
                Ui.toast(this, "\"" + g.name + "\" grubu eklendi: " + g.items.length() + " düğme");
            } catch (Exception e) {
                Ui.message(this, "İçe alınamadı", "Geçerli bir işlev çubuğu .json dosyası değil.\n\n" + Ui.error(e));
            }
        } else if (req == REQ_EXPORT) {
            try (OutputStream out = getContentResolver().openOutputStream(u, "wt")) {
                out.write(FuncBar.export(group()).getBytes(StandardCharsets.UTF_8));
                Ui.toast(this, "Dışa verildi");
            } catch (Exception e) {
                Ui.message(this, "Dışa verilemedi", Ui.error(e));
            }
        }
    }

    private String displayName(Uri u) {
        try (android.database.Cursor c = getContentResolver().query(u, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (c != null && c.moveToFirst()) return c.getString(0);
        } catch (Exception ignored) { }
        return u.getLastPathSegment();
    }

    // ---- Ekle / düzenle penceresi (MT: Başlık, Kısa basma, Uzun basma) ----

    private static final class Part {
        int code;
        TextView picker;
        LinearLayout params;
        EditText text, find, with;
        CheckBox regex, nocase;
    }

    private void edit(int index) {
        JSONObject src = index >= 0 ? group().items.optJSONObject(index) : new JSONObject();
        LinearLayout box = Ui.column(this);
        Ui.pad(box, 20, 8, 20, 0);
        box.addView(Ui.text(this, "Başlık", 13, Ui.mu(this)));
        EditText title = Ui.field(this, src.optString("b", ""), "Düğmede görünen yazı");
        box.addView(title);
        Part shortPress = part(box, "Kısa basma", src.optInt("a", FuncBar.TEXT), src.optString("c", ""), src.optJSONObject("f"), false);
        Part longPress = part(box, "Uzun basma", src.has("g") ? src.optInt("g") : FuncBar.NONE, src.optString("h", ""), src.optJSONObject("i"), true);
        TextView help = Ui.text(this, "$$ tek bir $ yazar\n$S seçimin başlayacağı yer\n$E seçimin biteceği yer\n$T şu an seçili metin", 12, Ui.mu(this));
        Ui.pad(help, 0, 10, 0, 6);
        box.addView(help);
        ScrollView sv = new ScrollView(this);
        sv.addView(box);
        new AlertDialog.Builder(this).setTitle(index >= 0 ? "Düzenle" : "Ekle").setView(sv)
                .setNegativeButton("İptal", null)
                .setPositiveButton("Tamam", (d, w) -> {
                    try {
                        // bilinmeyen MT alanları korunur
                        JSONObject o = new JSONObject(src.toString());
                        String t = title.getText().toString();
                        o.put("b", t.isEmpty() ? FuncBar.name(shortPress.code) : t);
                        store(o, shortPress, "a", "c", "f");
                        if (longPress.code == FuncBar.NONE) { o.remove("g"); o.remove("h"); o.remove("i"); }
                        else store(o, longPress, "g", "h", "i");
                        if (index >= 0) group().items.put(index, o); else group().items.put(o);
                        commit();
                    } catch (Exception e) {
                        Ui.toast(this, Ui.error(e));
                    }
                }).show();
    }

    private void store(JSONObject o, Part p, String codeKey, String textKey, String replaceKey) throws Exception {
        o.put(codeKey, p.code);
        if (p.code == FuncBar.TEXT) o.put(textKey, p.text.getText().toString()); else o.remove(textKey);
        if (p.code == FuncBar.REPLACE) {
            JSONObject f = o.optJSONObject(replaceKey) == null ? new JSONObject().put("e", 0) : o.optJSONObject(replaceKey);
            f.put("a", p.find.getText().toString()).put("b", p.with.getText().toString())
                    .put("c", p.nocase.isChecked()).put("d", p.regex.isChecked() ? 1 : 0);
            o.put(replaceKey, f);
        } else o.remove(replaceKey);
    }

    private Part part(LinearLayout box, String label, int code, String text, JSONObject f, boolean isLong) {
        Part p = new Part();
        p.code = code;
        LinearLayout row = Ui.row(this);
        Ui.pad(row, 0, 14, 0, 0);
        TextView l = Ui.text(this, label, 14, Ui.tx(this));
        row.addView(l, Ui.dp(this, 96), -2);
        p.picker = Ui.text(this, FuncBar.name(code) + "  ▾", 14, Ui.accent(this));
        Ui.pad(p.picker, 0, 8, 0, 8);
        row.addView(p.picker, new LinearLayout.LayoutParams(0, -2, 1));
        box.addView(row);
        p.params = Ui.column(this);
        box.addView(p.params);
        p.text = Ui.field(this, text, "Eklenecek metin");
        p.text.setSingleLine(false);
        p.find = Ui.field(this, f == null ? "" : f.optString("a"), "Aranan (satırda ya da seçimde)");
        p.with = Ui.field(this, f == null ? "" : f.optString("b"), "Yerine ($1 = 1. grup, \\n = yeni satır)");
        p.regex = new CheckBox(this);
        p.regex.setText("Normal ifade");
        p.regex.setChecked(f == null || f.optInt("d", 1) == 1);
        p.nocase = new CheckBox(this);
        p.nocase.setText("Büyük/küçük harf duyarsız");
        p.nocase.setChecked(f != null && f.optBoolean("c", false));
        Runnable show = () -> {
            p.params.removeAllViews();
            if (p.code == FuncBar.TEXT) p.params.addView(p.text);
            if (p.code == FuncBar.REPLACE) { p.params.addView(p.find); p.params.addView(p.with); p.params.addView(p.regex); p.params.addView(p.nocase); }
        };
        show.run();
        p.picker.setOnClickListener(v -> {
            List<Integer> codes = new ArrayList<>();
            List<String> names = new ArrayList<>();
            if (isLong) { codes.add(FuncBar.NONE); codes.add(FuncBar.REPEAT); }
            for (Object[] a : FuncBar.ACTIONS) codes.add((Integer) a[0]);
            for (int c : codes) names.add(FuncBar.name(c));
            Ui.list(this, label, names, w -> {
                p.code = codes.get(w);
                p.picker.setText(FuncBar.name(p.code) + "  ▾");
                show.run();
            });
        });
        return p;
    }
}
