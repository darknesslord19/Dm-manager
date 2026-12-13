package com.darkneslord.dmmanager;

import android.app.*;
import android.content.ClipData;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.*;
import android.widget.*;
import java.util.*;
import java.util.function.IntConsumer;

/** "Yönler" penceresi: sınıf, alanlar ve metotlar; uzun basınca üyeye özel işlemler. */
final class Navigator {
    private Navigator() { }

    /** Sınıf listesinde arama isteyen işlemler; yapılamadıysa false. */
    interface Finder { boolean find(String what, String member); }

    private static final class Member {
        char kind;
        String name, desc, ref, access;
        int line, end;
    }

    /** {tür, anahtar, ad} */
    private static final String[][] ACTIONS = {
            {"C", "usages", "Kullanımları bulun"}, {"C", "subclasses", "Alt classları bul"}, {"C", "signature", "Class imzasını kopyala"},
            {"C", "frida", "Frida snippet olarak kopyala"}, {"C", "xposed", "Xposed snippet olarak kopyala"},
            {"F", "usages", "Kullanımları bulun"}, {"F", "signature", "Alan imzasını kopyala"}, {"F", "get", "Alan alma kodunu kopyala"},
            {"F", "put", "Alan yerleştirme kodunu kopyala"}, {"F", "frida", "Frida snippet olarak kopyala"}, {"F", "xposed", "Xposed snippet olarak kopyala"},
            {"M", "usages", "Kullanımları bulun"}, {"M", "overrides", "Geçersiz kılma yöntemlerini bul"}, {"M", "signature", "Yöntem imzasını kopyala"},
            {"M", "code", "Yöntem kodunu kopyala"}, {"M", "invoke", "Yöntem çağırma kodunu kopyala"},
            {"M", "frida", "Frida snippet olarak kopyala"}, {"M", "xposed", "Xposed snippet olarak kopyala"}};

    private static List<Member> parse(String type, String[] rows) {
        List<Member> r = new ArrayList<>();
        Member open = null;
        for (int i = 0; i < rows.length; i++) {
            String s = rows[i];
            if (s.startsWith(".end method") && open != null) { open.end = i; open = null; continue; }
            boolean method = s.startsWith(".method "), field = s.startsWith(".field ");
            if (!method && !field && !s.startsWith(".class ")) continue;
            Member m = new Member();
            m.line = i + 1;
            String head = field ? s.split(" = ")[0] : s;
            String last = head.substring(head.lastIndexOf(' ') + 1);
            m.access = head.substring(0, head.length() - last.length());
            if (method) {
                m.kind = 'M';
                m.name = last.substring(0, last.indexOf('('));
                m.desc = last.substring(last.indexOf('('));
                m.ref = last;
                open = m;
            } else if (field) {
                m.kind = 'F';
                m.name = last.substring(0, last.indexOf(':'));
                m.desc = last.substring(last.indexOf(':') + 1) + (head.length() < s.length() ? s.substring(head.length()) : "");
                m.ref = last;
            } else {
                m.kind = 'C';
                m.name = last.substring(last.lastIndexOf('/') + 1).replace(";", "");
                m.desc = last;
                m.ref = "";
            }
            r.add(m);
        }
        return r;
    }

    static void show(Activity a, String type, String text, int line, IntConsumer jump, Finder finder) {
        String[] rows = text.split("\n");
        List<Member> all = parse(type, rows), shown = new ArrayList<>(all);
        if (all.isEmpty()) { Ui.toast(a, "Alan ya da metot yok"); return; }
        Member current = all.get(0);
        for (Member m : all) if (m.line <= line) current = m;
        Member now = current;
        BaseAdapter adapter = new BaseAdapter() {
            @Override public int getCount() { return shown.size(); }
            @Override public Object getItem(int i) { return shown.get(i); }
            @Override public long getItemId(int i) { return i; }
            @Override public View getView(int i, View v, ViewGroup parent) {
                if (v == null) {
                    LinearLayout r = Ui.row(a);
                    Ui.pad(r, 24, 4, 12, 4);
                    r.addView(new Tile(a, 22), Ui.dp(a, 22), Ui.dp(a, 22));
                    LinearLayout col = Ui.column(a);
                    Ui.pad(col, 9, 0, 0, 0);
                    col.addView(Ui.text(a, "", 13, Ui.tx(a)));
                    col.addView(Ui.text(a, "", 11, Ui.tx(a)));
                    r.addView(col, new LinearLayout.LayoutParams(0, -2, 1));
                    v = r;
                }
                Member m = shown.get(i);
                ((Tile) ((ViewGroup) v).getChildAt(0)).badge(String.valueOf(m.kind), m.kind == 'C' ? 0xff3961ac : m.kind == 'F' ? 0xfffb8c00 : 0xffe53935);
                ViewGroup col = (ViewGroup) ((ViewGroup) v).getChildAt(1);
                ((TextView) col.getChildAt(0)).setText(m.name);
                ((TextView) col.getChildAt(1)).setText(m.desc);
                v.setBackgroundColor(m == now ? (Ui.dark(a) ? 0xff2a6478 : 0xff64c1e3) : 0);
                return v;
            }
        };
        ListView list = new ListView(a);
        list.setDivider(null);
        list.setFastScrollEnabled(true);
        list.setAdapter(adapter);

        EditText query = Ui.field(a, "", "Ara");
        query.setVisibility(View.GONE);
        boolean[] sorted = {false};
        Runnable fill = () -> {
            shown.clear();
            String q = query.getText().toString().toLowerCase(Locale.ROOT);
            for (Member m : all) if (q.isEmpty() || (m.name + " " + m.desc).toLowerCase(Locale.ROOT).contains(q)) shown.add(m);
            if (sorted[0]) shown.sort((x, y) -> x.name.compareToIgnoreCase(y.name));
            adapter.notifyDataSetChanged();
        };
        query.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int b, int c, int n) { }
            @Override public void onTextChanged(CharSequence s, int b, int c, int n) { }
            @Override public void afterTextChanged(Editable e) { fill.run(); }
        });
        LinearLayout head = Ui.row(a);
        Ui.pad(head, 24, 14, 10, 6);
        head.addView(Ui.text(a, "Yönler", 20, Ui.tx(a)), new LinearLayout.LayoutParams(0, -2, 1));
        head.addView(Ui.button(a, R.drawable.g_search, Ui.mu(a), "Üyelerde ara", () -> {
            boolean on = query.getVisibility() != View.VISIBLE;
            query.setVisibility(on ? View.VISIBLE : View.GONE);
            if (on) query.requestFocus(); else query.setText("");
        }), Ui.dp(a, 46), Ui.dp(a, 46));
        LinearLayout top = Ui.column(a);
        top.addView(head);
        top.addView(query);

        AlertDialog.Builder b = new AlertDialog.Builder(a).setCustomTitle(top).setView(list).setPositiveButton("Kapat", null);
        if (!type.isEmpty()) b.setNeutralButton("Anahtar", null).setNegativeButton("Tercihler", null);
        AlertDialog d = b.show();
        list.setSelection(Math.max(0, all.indexOf(now) - 3));
        list.setOnItemClickListener((p, v, i, id) -> { d.dismiss(); jump.accept(shown.get(i).line); });
        if (type.isEmpty()) return;
        list.setOnItemLongClickListener((p, v, i, id) -> {
            actions(a, type, shown.get(i), rows, d, finder);
            return true;
        });
        d.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v -> { sorted[0] = !sorted[0]; fill.run(); });
        d.getButton(AlertDialog.BUTTON_NEGATIVE).setOnClickListener(v -> preferences(a));
    }

    private static Set<String> off(Activity a) { return new HashSet<>(Ui.prefs(a).getStringSet("navOff", new HashSet<>())); }

    private static void actions(Activity a, String type, Member m, String[] rows, Dialog parent, Finder finder) {
        Set<String> off = off(a);
        List<String> keys = new ArrayList<>(), labels = new ArrayList<>();
        for (String[] x : ACTIONS) if (x[0].charAt(0) == m.kind && !off.contains(x[0] + x[1])) { keys.add(x[1]); labels.add(x[2]); }
        if (keys.isEmpty()) return;
        Ui.list(a, m.name, labels, k -> {
            String key = keys.get(k), copy;
            boolean isStatic = m.access.contains(" static ");
            switch (key) {
                case "usages": case "subclasses": case "overrides":
                    if (finder != null && finder.find(key, m.ref)) parent.dismiss();
                    return;
                case "signature": copy = m.kind == 'C' ? type : type + "->" + m.ref; break;
                case "get": copy = Snippets.get(type, m.ref, isStatic); break;
                case "put": copy = Snippets.put(type, m.ref, isStatic); break;
                case "code":
                    copy = String.join("\n", Arrays.asList(rows).subList(m.line - 1, Math.min(rows.length, Math.max(m.line, m.end + 1))));
                    break;
                case "invoke":
                    copy = Snippets.invoke(type, m.ref, m.access, DexEdit.current != null && DexEdit.current.isInterface(type));
                    break;
                case "frida":
                    copy = m.kind == 'C' ? Snippets.fridaClass(type) : m.kind == 'F' ? Snippets.fridaField(type, m.ref) : Snippets.fridaMethod(type, m.ref);
                    break;
                default:
                    copy = m.kind == 'C' ? Snippets.xposedClass(type) : m.kind == 'F' ? Snippets.xposedField(type, m.ref, isStatic) : Snippets.xposedMethod(type, m.ref);
            }
            a.getSystemService(android.content.ClipboardManager.class).setPrimaryClip(ClipData.newPlainText(m.name, copy));
            Ui.toast(a, "Kopyalandı");
        });
    }

    /** Uzun basma menüsünde hangi işlemlerin görüneceği. */
    private static void preferences(Activity a) {
        Set<String> off = off(a);
        LinearLayout box = Ui.column(a);
        Ui.pad(box, 24, 0, 24, 0);
        char last = 0;
        for (String[] x : ACTIONS) {
            if (x[0].charAt(0) != last) {
                last = x[0].charAt(0);
                TextView t = Ui.text(a, last == 'C' ? "Class" : last == 'F' ? "Alanlar" : "Yöntem", 18, Ui.tx(a));
                Ui.pad(t, 0, 10, 0, 4);
                box.addView(t);
            }
            Switch s = new Switch(a);
            s.setText(x[2]);
            s.setTextSize(15);
            s.setChecked(!off.contains(x[0] + x[1]));
            s.setOnCheckedChangeListener((v, on) -> { if (on) off.remove(x[0] + x[1]); else off.add(x[0] + x[1]); });
            box.addView(s, -1, Ui.dp(a, 34));
        }
        ScrollView scroll = new ScrollView(a);
        scroll.addView(box);
        new AlertDialog.Builder(a).setTitle("Menü").setView(scroll)
                .setNegativeButton("İptal", null)
                .setPositiveButton("Tamam", (d, w) -> Ui.prefs(a).edit().putStringSet("navOff", off).apply())
                .show();
    }
}
