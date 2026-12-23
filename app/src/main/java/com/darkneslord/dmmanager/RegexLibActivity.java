package com.darkneslord.dmmanager;

import android.app.AlertDialog;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.widget.*;
import java.io.File;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.*;
import org.json.JSONArray;
import org.json.JSONObject;

/** Hazır ifadeler kütüphanesi: hazır olanları gör, kendi ifadelerini ekle/düzenle/sil, içe/dışa al, dene. */
public class RegexLibActivity extends BaseActivity {
    private static final int REQ_IMPORT = 61;
    private LinearLayout list;

    @Override protected void onCreate(Bundle s) {
        super.onCreate(s);
        LinearLayout root = Ui.column(this);
        root.setBackgroundColor(Ui.bg(this));
        LinearLayout h = header("Hazır ifadeler");
        action(h, R.drawable.i_plus, "Yeni ifade", () -> edit(-1));
        action(h, R.drawable.i_more, "Seçenekler", () -> Ui.list(this, null, Arrays.asList("İçe al (.json / .txt)", "Kendi ifadelerimi Download'a dışa ver", "Nasıl kullanılır?"), w -> {
            if (w == 0) startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"), REQ_IMPORT);
            else if (w == 1) exportUser();
            else Ui.message(this, "Hazır ifadeler",
                        "DEX düzenleyicide: Ara sekmesi › Hazır ifadeler. İfade önce sayılabilir, sonra tüm sınıflarda ya da arama sonuçlarında uygulanır.\n\n"
                                + "Metin/smali editöründe: Bul çubuğundaki 📚 düğmesi ifadeyi Bul/Değiştir alanlarına koyar.\n\n"
                                + "İfadeler tüm sınıf metninde çalışır; \\n ile birden çok satırı kapsayabilir. Değiştirmede $1, $2 grupları kullanılır.\n\n"
                                + "Kendi ifadelerin DMManager/Regex/kendi.json dosyasında durur. İçe alırken .json ya da her satırı \"ad<TAB>bul<TAB>değiştir\" olan .txt kabul edilir.");
        }));
        root.addView(h);
        ScrollView sv = new ScrollView(this);
        list = Ui.column(this);
        sv.addView(list);
        root.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1));
        setContentView(root);
        fill();
    }

    private void fill() {
        list.removeAllViews();
        List<RegexLib.Item> user = RegexLib.user();
        section("Benim ifadelerim (" + user.size() + ")");
        if (user.isEmpty()) {
            TextView e = Ui.text(this, "Henüz yok. Sağ üstteki + ile ekle ya da hazır bir ifadeye dokunup \"Kopyasını düzenle\" de.", 13, Ui.mu(this));
            Ui.pad(e, 16, 4, 16, 10);
            list.addView(e);
        }
        for (int i = 0; i < user.size(); i++) { int k = i; row(user.get(i), () -> userMenu(k)); }
        String cat = null;
        for (RegexLib.Item it : RegexLib.builtins()) {
            if (!it.cat.equals(cat)) { cat = it.cat; section("Hazır · " + cat); }
            row(it, () -> builtinMenu(it));
        }
    }

    private void section(String t) {
        TextView v = Ui.text(this, t, 13, Ui.accent(this));
        Ui.pad(v, 16, 16, 16, 4);
        list.addView(v);
    }

    private void row(RegexLib.Item it, Runnable tap) {
        LinearLayout r = Ui.column(this);
        Ui.pad(r, 16, 8, 16, 8);
        Ui.ripple(r);
        r.addView(Ui.text(this, (it.risky ? "⚠ " : "") + it.name, 15, Ui.tx(this)));
        TextView f = Ui.text(this, it.find.length() > 90 ? it.find.substring(0, 90) + "…" : it.find, 11, Ui.mu(this));
        f.setTypeface(android.graphics.Typeface.MONOSPACE);
        f.setSingleLine(true);
        r.addView(f);
        r.setOnClickListener(v -> tap.run());
        list.addView(r);
    }

    private void builtinMenu(RegexLib.Item it) {
        Ui.list(this, it.name, Arrays.asList("Ayrıntılar", "Kopyasını düzenle", "Dene (örnek metinde)", "İfadeyi kopyala"), w -> {
            if (w == 0) Ui.message(this, it.name, (it.note == null || it.note.isEmpty() ? "" : it.note + "\n\n") + "Bul:\n" + it.find + "\n\nDeğiştir:\n" + it.repl);
            else if (w == 1) { RegexLib.Item c = new RegexLib.Item("Benim", it.name, it.find, it.repl, it.note, it.risky); editItem(c, -1); }
            else if (w == 2) test(it.find, it.repl);
            else Dialogs.copy(this, "İfade", it.find);
        });
    }

    private void userMenu(int k) {
        List<RegexLib.Item> user = RegexLib.user();
        RegexLib.Item it = user.get(k);
        Ui.list(this, it.name, Arrays.asList("Düzenle", "Dene (örnek metinde)", "Yukarı taşı", "Sil"), w -> {
            try {
                if (w == 0) edit(k);
                else if (w == 1) test(it.find, it.repl);
                else if (w == 2 && k > 0) { Collections.swap(user, k, k - 1); RegexLib.saveUser(user); fill(); }
                else if (w == 3) Ui.confirm(this, "Sil", it.name + " silinsin mi?", "Sil", () -> {
                    user.remove(k);
                    try { RegexLib.saveUser(user); } catch (Exception e) { Ui.toast(this, Ui.error(e)); }
                    fill();
                });
            } catch (Exception e) { Ui.toast(this, Ui.error(e)); }
        });
    }

    private void edit(int k) {
        List<RegexLib.Item> user = RegexLib.user();
        editItem(k < 0 ? new RegexLib.Item("Benim", "", "", "", "", false) : user.get(k), k);
    }

    private void editItem(RegexLib.Item it, int k) {
        EditText name = Ui.field(this, it.name, "Ad"), cat = Ui.field(this, it.cat, "Kategori (ör. Reklam)");
        EditText find = Ui.field(this, it.find, "Bul (regex)"), repl = Ui.field(this, it.repl, "Değiştir"), note = Ui.field(this, it.note == null ? "" : it.note, "Not (isteğe bağlı)");
        for (EditText e : new EditText[]{find, repl, note}) { e.setSingleLine(false); e.setMaxLines(8); }
        find.setTypeface(android.graphics.Typeface.MONOSPACE);
        repl.setTypeface(android.graphics.Typeface.MONOSPACE);
        CheckBox risky = new CheckBox(this);
        risky.setText("Riskli (uygularken uyar)");
        risky.setChecked(it.risky);
        LinearLayout box = Ui.boxed(this, name, cat, find, repl, note, risky);
        ScrollView sv = new ScrollView(this);
        sv.addView(box);
        AlertDialog d = new AlertDialog.Builder(this).setTitle(k < 0 ? "Yeni ifade" : "Düzenle").setView(sv)
                .setNegativeButton("İptal", null).setNeutralButton("Dene", null).setPositiveButton("Kaydet", null).create();
        d.setOnShowListener(x -> {
            d.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v -> test(find.getText().toString(), repl.getText().toString()));
            d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
                String err = RegexLib.check(find.getText().toString());
                if (find.getText().toString().isEmpty()) err = "Bul alanı boş";
                if (err != null) { Ui.message(this, "Geçersiz ifade", err); return; }
                try {
                    List<RegexLib.Item> user = RegexLib.user();
                    RegexLib.Item n = new RegexLib.Item(cat.getText().toString().trim().isEmpty() ? "Benim" : cat.getText().toString().trim(),
                            name.getText().toString().trim().isEmpty() ? "İsimsiz" : name.getText().toString().trim(),
                            find.getText().toString(), repl.getText().toString(), note.getText().toString(), risky.isChecked());
                    if (k >= 0 && k < user.size()) user.set(k, n); else user.add(0, n);
                    RegexLib.saveUser(user);
                    d.dismiss();
                    fill();
                } catch (Exception e) { Ui.toast(this, Ui.error(e)); }
            });
        });
        d.show();
    }

    /** İfadeyi kullanıcının yapıştırdığı smali/metin üzerinde dener, sonucu gösterir. */
    private void test(String findText, String replText) {
        String err = RegexLib.check(findText);
        if (err != null) { Ui.message(this, "Geçersiz ifade", err); return; }
        EditText sample = Ui.field(this, Ui.prefs(this).getString("rxSample", ""), "Örnek smali / metin yapıştır");
        sample.setSingleLine(false);
        sample.setMinLines(6);
        sample.setTypeface(android.graphics.Typeface.MONOSPACE);
        sample.setTextSize(12);
        new AlertDialog.Builder(this).setTitle("Dene").setView(Ui.boxed(this, sample)).setNegativeButton("Kapat", null)
                .setPositiveButton("Uygula", (d, w) -> {
                    String in = sample.getText().toString();
                    Ui.prefs(this).edit().putString("rxSample", in.length() > 20000 ? in.substring(0, 20000) : in).apply();
                    try {
                        java.util.regex.Pattern p = java.util.regex.Pattern.compile(findText);
                        java.util.regex.Matcher m = p.matcher(in);
                        int n = 0;
                        while (m.find()) n++;
                        String out = p.matcher(in).replaceAll(replText);
                        DiffActivity.show(this, n + " eşleşme", "önce", "sonra", Diff.lines(in, out));
                    } catch (Exception e) { Ui.message(this, "Hata", Ui.error(e)); }
                }).show();
    }

    private void exportUser() {
        try {
            File out = Engine.unique(new File(android.os.Environment.getExternalStorageDirectory(), "Download"), "dm_regex.json");
            Files.copy(RegexLib.userFile().toPath(), out.toPath());
            Ui.message(this, "Dışa verildi", out.getPath());
        } catch (Exception e) {
            Ui.message(this, "Dışa verilemedi", "Henüz kendi ifaden yok ya da dosya yazılamadı.\n" + Ui.error(e));
        }
    }

    @Override protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req != REQ_IMPORT || res != RESULT_OK || data == null || data.getData() == null) return;
        Uri u = data.getData();
        try (InputStream in = getContentResolver().openInputStream(u)) {
            java.io.ByteArrayOutputStream buf = new java.io.ByteArrayOutputStream();
            byte[] b = new byte[8192];
            for (int n; (n = in.read(b)) > 0; ) buf.write(b, 0, n);
            String text = new String(buf.toByteArray(), StandardCharsets.UTF_8).trim();
            List<RegexLib.Item> user = RegexLib.user(), add = new ArrayList<>();
            if (text.startsWith("[")) {
                JSONArray a = new JSONArray(text);
                for (int i = 0; i < a.length(); i++) add.add(RegexLib.Item.of(a.getJSONObject(i)));
            } else for (String line : text.split("\n")) {
                String[] p = line.split("\t");
                if (p.length >= 3) add.add(new RegexLib.Item("İçe alınan", p[0].trim(), p[1], p[2], p.length > 3 ? p[3] : "", false));
            }
            int bad = 0;
            for (RegexLib.Item it : add) if (RegexLib.check(it.find) == null) user.add(it); else bad++;
            RegexLib.saveUser(user);
            fill();
            Ui.message(this, "İçe alındı", (add.size() - bad) + " ifade eklendi" + (bad > 0 ? ", " + bad + " geçersiz ifade atlandı" : ""));
        } catch (Exception e) {
            Ui.message(this, "İçe alınamadı", Ui.error(e));
        }
    }
}
