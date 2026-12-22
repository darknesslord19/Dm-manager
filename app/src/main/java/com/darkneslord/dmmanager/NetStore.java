package com.darkneslord.dmmanager;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.text.InputType;
import android.view.Gravity;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import org.json.JSONArray;
import org.json.JSONObject;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

/**
 * Çekmecedeki kayıtlı ağ depolama alanları (FTP, FTPS, SFTP, SMB) ve ağ grupları.
 * MT Manager'daki "Ağ depolama alanı ekle" / "Ağ grubu ekle" karşılığı.
 *
 * Tercihlerde iki JSON tutulur:
 *  - "netGroups":   ["Ev", "İş"]  (kullanıcının açtığı gruplar; "Ağ" varsayılan gruptur, listede tutulmaz)
 *  - "netStorages": [{id, tur, ad, host, port, user, pass?, share?, grup}]
 * Parola yalnızca "Parolayı kaydet" işaretliyse, uygulamaya özel tercih dosyasında saklanır.
 */
final class NetStore {
    private NetStore() { }

    static final String DEFAULT_GROUP = "Ağ";
    static final String[] TYPES = {"ftp", "ftps", "sftp", "smb"};
    static final String[] TYPE_NAMES = {"FTP", "FTPS", "SFTP", "SMB"};

    static String typeName(String t) {
        int i = Arrays.asList(TYPES).indexOf(t);
        return i < 0 ? t.toUpperCase() : TYPE_NAMES[i];
    }

    static int defaultPort(String t) {
        switch (t) {
            case "sftp": return 22;
            case "smb": return 445;
            default: return 21;
        }
    }

    // ------------------------------------------------------------------ gruplar

    static List<String> groups(Activity a) {
        List<String> r = new ArrayList<>();
        try {
            JSONArray j = new JSONArray(Ui.prefs(a).getString("netGroups", "[]"));
            for (int i = 0; i < j.length(); i++) r.add(j.getString(i));
        } catch (Exception ignored) { }
        return r;
    }

    private static void saveGroups(Activity a, List<String> g) {
        Ui.prefs(a).edit().putString("netGroups", new JSONArray(g).toString()).apply();
    }

    /** "Ağ" + kullanıcının grupları (sırasıyla). */
    static List<String> allGroups(Activity a) {
        List<String> r = new ArrayList<>();
        r.add(DEFAULT_GROUP);
        r.addAll(groups(a));
        return r;
    }

    static void addGroup(Activity a, Runnable done) {
        Ui.ask(a, "Ağ grubu ekle", "", name -> {
            String n = name.trim();
            if (n.isEmpty()) return;
            List<String> g = groups(a);
            if (n.equalsIgnoreCase(DEFAULT_GROUP) || g.contains(n)) { Ui.toast(a, "Bu adda bir grup zaten var"); return; }
            g.add(n);
            saveGroups(a, g);
            Ui.toast(a, "\"" + n + "\" grubu eklendi");
            done.run();
        });
    }

    static void groupMenu(Activity a, String group, Runnable done) {
        if (group.equals(DEFAULT_GROUP)) return;
        Ui.list(a, group, Arrays.asList("Yeniden adlandır", "Grubu sil"), k -> {
            if (k == 0) Ui.ask(a, "Grup adı", group, name -> {
                String n = name.trim();
                List<String> g = groups(a);
                if (n.isEmpty() || n.equals(group)) return;
                if (n.equalsIgnoreCase(DEFAULT_GROUP) || g.contains(n)) { Ui.toast(a, "Bu adda bir grup zaten var"); return; }
                g.set(g.indexOf(group), n);
                saveGroups(a, g);
                List<JSONObject> all = list(a);
                for (JSONObject e : all) if (group.equals(e.optString("grup"))) put(e, "grup", n);
                saveList(a, all);
                done.run();
            });
            else Ui.confirm(a, "Grup silinsin mi?", "\"" + group + "\" kaldırılır. İçindeki bağlantılar silinmez, \"" + DEFAULT_GROUP + "\" grubuna taşınır.", "Sil", () -> {
                List<String> g = groups(a);
                g.remove(group);
                saveGroups(a, g);
                List<JSONObject> all = list(a);
                for (JSONObject e : all) if (group.equals(e.optString("grup"))) put(e, "grup", DEFAULT_GROUP);
                saveList(a, all);
                done.run();
            });
        });
    }

    // ------------------------------------------------------------------ bağlantılar

    static List<JSONObject> list(Activity a) {
        List<JSONObject> r = new ArrayList<>();
        try {
            JSONArray j = new JSONArray(Ui.prefs(a).getString("netStorages", "[]"));
            for (int i = 0; i < j.length(); i++) r.add(j.getJSONObject(i));
        } catch (Exception ignored) { }
        return r;
    }

    private static void saveList(Activity a, List<JSONObject> l) {
        JSONArray j = new JSONArray();
        for (JSONObject o : l) j.put(o);
        Ui.prefs(a).edit().putString("netStorages", j.toString()).apply();
    }

    static List<JSONObject> inGroup(Activity a, String group) {
        List<String> known = allGroups(a);
        List<JSONObject> r = new ArrayList<>();
        for (JSONObject e : list(a)) {
            String g = e.optString("grup", DEFAULT_GROUP);
            if (!known.contains(g)) g = DEFAULT_GROUP; // grubu silinmiş eski kayıtlar
            if (g.equals(group)) r.add(e);
        }
        return r;
    }

    private static void put(JSONObject o, String k, Object v) {
        try { o.put(k, v); } catch (Exception ignored) { }
    }

    /** Çekmecede görünen alt satır: "sftp://kullanici@192.168.1.10:22". */
    static String address(JSONObject e) {
        String t = e.optString("tur"), u = e.optString("user"), h = e.optString("host");
        int port = e.optInt("port", defaultPort(t));
        String share = e.optString("share");
        return t + "://" + (u.isEmpty() ? "" : u + "@") + h + (port == defaultPort(t) ? "" : ":" + port)
                + (t.equals("smb") && !share.isEmpty() ? "/" + share : "");
    }

    static String title(JSONObject e) {
        String n = e.optString("ad");
        return n.isEmpty() ? e.optString("host") : n;
    }

    /** "Ağ depolama alanı ekle ▸": önce tür seçilir, sonra form açılır. */
    static void add(Activity a, Runnable done) {
        Ui.list(a, "Ağ depolama alanı ekle", Arrays.asList(TYPE_NAMES), k -> edit(a, null, TYPES[k], done));
    }

    /** Yeni (old == null) ya da var olan bağlantının formu. */
    static void edit(Activity a, JSONObject old, String type, Runnable done) {
        String t = old != null ? old.optString("tur", type) : type;
        EditText name = Ui.field(a, old == null ? "" : old.optString("ad"), "Görünen ad (boşsa sunucu adresi)");
        EditText host = Ui.field(a, old == null ? "" : old.optString("host"), "Sunucu (ör. 192.168.1.10)");
        EditText port = Ui.field(a, String.valueOf(old == null ? defaultPort(t) : old.optInt("port", defaultPort(t))), "Port");
        port.setInputType(InputType.TYPE_CLASS_NUMBER);
        EditText share = Ui.field(a, old == null ? "" : old.optString("share"), "Paylaşım adı (ör. Ortak)");
        EditText user = Ui.field(a, old == null ? (t.startsWith("ftp") ? "anonymous" : "") : old.optString("user"), "Kullanıcı adı");
        EditText pass = Ui.field(a, old == null ? "" : old.optString("pass"), "Parola");
        pass.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        CheckBox keep = new CheckBox(a);
        keep.setText("Parolayı kaydet");
        keep.setChecked(old == null || old.has("pass"));

        String[] group = {old == null ? DEFAULT_GROUP : old.optString("grup", DEFAULT_GROUP)};
        TextView groupView = Ui.text(a, "", 15, Ui.tx(a));
        Runnable showGroup = () -> groupView.setText("Grup: " + group[0] + "  ▾");
        showGroup.run();
        Ui.pad(groupView, 4, 14, 4, 10);
        groupView.setOnClickListener(v -> {
            List<String> g = allGroups(a);
            Ui.list(a, "Grup seç", g, k -> { group[0] = g.get(k); showGroup.run(); });
        });

        TextView hint = Ui.text(a, "Kaydedilen parola yalnızca bu cihazda, uygulamaya özel alanda tutulur. "
                + "İşaretlemezsen her bağlantıda sorulur.", 12, Ui.mu(a));
        Ui.pad(hint, 4, 0, 4, 0);

        LinearLayout box = Ui.column(a);
        box.addView(name);
        box.addView(host);
        if (t.equals("smb")) box.addView(share); else box.addView(port);
        box.addView(user);
        box.addView(pass);
        box.addView(keep);
        box.addView(hint);
        box.addView(groupView);

        AlertDialog d = new AlertDialog.Builder(a)
                .setTitle((old == null ? "Yeni " : "Düzenle: ") + typeName(t))
                .setView(Ui.boxed(a, box))
                .setNegativeButton("İptal", null)
                .setPositiveButton("Kaydet", null)
                .create();
        d.setOnShowListener(x -> d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String h = host.getText().toString().trim().replaceFirst("^[a-zA-Z]+://", "");
            if (h.isEmpty()) { host.setError("Sunucu adresi gerekli"); return; }
            if (t.equals("smb") && share.getText().toString().trim().isEmpty()) { share.setError("Paylaşım adı gerekli"); return; }
            int p;
            try { p = Integer.parseInt(port.getText().toString().trim()); } catch (Exception e) { p = defaultPort(t); }
            JSONObject e = old != null ? old : new JSONObject();
            if (old == null) put(e, "id", UUID.randomUUID().toString());
            put(e, "tur", t);
            put(e, "ad", name.getText().toString().trim());
            put(e, "host", h);
            put(e, "port", p);
            put(e, "user", user.getText().toString().trim());
            if (t.equals("smb")) put(e, "share", share.getText().toString().trim());
            if (keep.isChecked()) put(e, "pass", pass.getText().toString()); else e.remove("pass");
            put(e, "grup", group[0]);
            List<JSONObject> all = list(a);
            if (old == null) all.add(e);
            else for (int i = 0; i < all.size(); i++) if (all.get(i).optString("id").equals(e.optString("id"))) all.set(i, e);
            saveList(a, all);
            d.dismiss();
            Ui.toast(a, old == null ? "Ağ depolama alanı eklendi" : "Kaydedildi");
            done.run();
        }));
        d.show();
    }

    /** Uzun basma: düzenle / gruba taşı / sil. */
    static void menu(Activity a, JSONObject e, Runnable done) {
        Ui.list(a, title(e), Arrays.asList("Düzenle", "Gruba taşı", "Sil"), k -> {
            if (k == 0) edit(a, e, e.optString("tur"), done);
            else if (k == 1) {
                List<String> g = allGroups(a);
                Ui.list(a, "Gruba taşı", g, i -> {
                    List<JSONObject> all = list(a);
                    for (JSONObject o : all) if (o.optString("id").equals(e.optString("id"))) put(o, "grup", g.get(i));
                    saveList(a, all);
                    done.run();
                });
            } else Ui.confirm(a, "Silinsin mi?", title(e) + "\n" + address(e), "Sil", () -> {
                List<JSONObject> all = list(a);
                all.removeIf(o -> o.optString("id").equals(e.optString("id")));
                saveList(a, all);
                done.run();
            });
        });
    }

    /** Dokunma: ilgili istemciyi bilgilerle açar; parola kayıtlıysa doğrudan bağlanır. */
    static void open(Activity a, JSONObject e, String local) {
        String t = e.optString("tur");
        Class<?> cls = t.equals("sftp") ? SftpClientActivity.class : t.equals("smb") ? SmbClientActivity.class : FtpClientActivity.class;
        Intent in = new Intent(a, cls)
                .putExtra("local", local)
                .putExtra("title", title(e))
                .putExtra("host", e.optString("host"))
                .putExtra("port", String.valueOf(e.optInt("port", defaultPort(t))))
                .putExtra("user", e.optString("user"))
                .putExtra("share", e.optString("share"))
                .putExtra("tls", t.equals("ftps"));
        if (e.has("pass")) in.putExtra("pass", e.optString("pass"));
        a.startActivity(in);
    }
}
