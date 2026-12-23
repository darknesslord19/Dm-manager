package com.darkneslord.dmmanager;

import android.content.Intent;
import android.graphics.Typeface;
import android.os.Build;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.*;

/** FTP sunucusu ve MCP hizmeti ekranı. */
public class ServerActivity extends BaseActivity {
    private boolean mcp;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        mcp = getIntent().getBooleanExtra("mcp", false);
        if (Build.VERSION.SDK_INT >= 33) requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, 2);
    }

    @Override protected void onResume() {
        super.onResume();
        ServerService.changed = this::build;
        if (mcp) RelayClient.onChange = this::build;
        build();
    }

    @Override protected void onPause() {
        super.onPause();
        ServerService.changed = null;
        RelayClient.onChange = null;
    }

    private void build() {
        LinearLayout root = Ui.column(this);
        root.addView(header(mcp ? "MCP Hizmeti" : "FTP sunucusu"));
        LinearLayout l = Ui.column(this);
        Ui.pad(l, 16, 10, 16, 28);
        boolean on = ServerService.running(mcp);
        if (mcp) {
            mcpInfo(l, on);
        } else {
            TextView state = Ui.text(this, on ? "● Çalışıyor" : "○ Kapalı", 18, on ? 0xff43a047 : Ui.mu(this));
            l.addView(state);
            if (ServerService.error != null) l.addView(Ui.text(this, "Başlatılamadı: " + ServerService.error, 14, 0xffe53935));
            Button toggle = new Button(this);
            toggle.setText(on ? "Durdur" : "Başlat");
            toggle.setOnClickListener(v -> startForegroundService(new Intent(this, ServerService.class)
                    .setAction("ftp." + (on ? "stop" : "start"))));
            l.addView(toggle, -1, -2);
            ftpInfo(l);
        }
        ScrollView s = new ScrollView(this);
        s.addView(l);
        root.addView(s);
        setContentView(root);
    }

    // ---- ortak yardımcılar ----

    private void value(LinearLayout l, String name, String value) {
        TextView t = Ui.text(this, name, 13, Ui.accent(this));
        Ui.pad(t, 0, 14, 0, 2);
        l.addView(t);
        TextView v = Ui.text(this, value, 15, Ui.tx(this));
        v.setContentDescription(name);
        Ui.ripple(v);
        v.setOnClickListener(x -> Dialogs.copy(this, name, value));
        l.addView(v);
    }

    private void note(LinearLayout l, String text) {
        TextView t = Ui.text(this, text, 12, Ui.mu(this));
        Ui.pad(t, 4, 16, 4, 0);
        l.addView(t);
    }

    private void sectionLabel(LinearLayout l, String s) {
        TextView t = Ui.text(this, s.toUpperCase(), 11, Ui.mu(this));
        t.setLetterSpacing(0.08f);
        Ui.pad(t, 4, 20, 4, 4);
        l.addView(t);
    }

    private LinearLayout cardBox() {
        LinearLayout c = Ui.column(this);
        c.setBackground(Ui.round(Ui.card(this), 14));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = Ui.dp(this, 8);
        c.setLayoutParams(lp);
        return c;
    }

    /** İkon + etiket/değer + kopyala satırı. */
    private void fieldRow(LinearLayout card, int iconRes, String label, String value, boolean first) {
        if (!first) {
            View sep = new View(this);
            sep.setBackgroundColor(Ui.line(this));
            card.addView(sep, -1, 1);
        }
        LinearLayout row = Ui.row(this);
        Ui.pad(row, 12, 11, 8, 11);
        ImageView ic = new ImageView(this);
        ic.setImageDrawable(Ui.icon(this, iconRes, Ui.themeTint(this)));
        LinearLayout.LayoutParams ip = new LinearLayout.LayoutParams(Ui.dp(this, 22), Ui.dp(this, 22));
        ip.topMargin = Ui.dp(this, 2);
        ip.rightMargin = Ui.dp(this, 11);
        row.addView(ic, ip);

        LinearLayout bd = Ui.column(this);
        TextView lb = Ui.text(this, label, 11, Ui.themeTint(this));
        TextView vl = Ui.text(this, value, 13, Ui.tx(this));
        vl.setTypeface(Typeface.MONOSPACE);
        bd.addView(lb);
        bd.addView(vl);
        row.addView(bd, new LinearLayout.LayoutParams(0, -2, 1));

        ImageView cp = new ImageView(this);
        cp.setImageDrawable(Ui.icon(this, R.drawable.g_copy, Ui.mu(this)));
        Ui.ripple(cp);
        cp.setOnClickListener(x -> Dialogs.copy(this, label, value));
        LinearLayout.LayoutParams cpp = new LinearLayout.LayoutParams(Ui.dp(this, 36), Ui.dp(this, 36));
        cpp.gravity = Gravity.CENTER_VERTICAL;
        row.addView(cp, cpp);

        card.addView(row);
    }

    private void metric(LinearLayout row, String v, String k) {
        LinearLayout box = Ui.column(this);
        box.setGravity(Gravity.CENTER_HORIZONTAL);
        box.setBackground(Ui.round(Ui.bg(this), 11));
        Ui.pad(box, 4, 9, 4, 9);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1);
        lp.leftMargin = Ui.dp(this, 3);
        lp.rightMargin = Ui.dp(this, 3);
        TextView tv = Ui.text(this, v, 15, Ui.tx(this));
        tv.setTypeface(Typeface.MONOSPACE);
        box.addView(tv);
        box.addView(Ui.text(this, k, 9, Ui.mu(this)));
        row.addView(box, lp);
    }

    private static String uptime(long since) {
        if (since <= 0) return "—";
        long s = (System.currentTimeMillis() - since) / 1000;
        return String.format(java.util.Locale.US, "%d:%02d", s / 60, s % 60);
    }

    // ---- FTP ----

    private void ftpInfo(LinearLayout l) {
        for (String a : ServerService.addresses()) value(l, "Adres", "ftp://" + a + ":" + ServerService.FTP_PORT);
        value(l, "Kullanıcı adı", Ui.prefs(this).getString("ftpUser", "dm"));
        value(l, "Parola", ServerService.secret(this, "ftpPass", 4));
        value(l, "Paylaşılan klasör", Ui.prefs(this).getString("ftpRoot", "/storage/emulated/0"));
        Button edit = new Button(this);
        edit.setText("Ayarları değiştir");
        edit.setOnClickListener(v -> Ui.ask(this, "Kullanıcı adı", Ui.prefs(this).getString("ftpUser", "dm"), user ->
                Ui.ask(this, "Parola", ServerService.secret(this, "ftpPass", 4), pass ->
                        Ui.ask(this, "Paylaşılan klasör", Ui.prefs(this).getString("ftpRoot", "/storage/emulated/0"), dir -> {
                            if (user.isEmpty() || pass.isEmpty() || !new java.io.File(dir).isDirectory()) { Ui.toast(this, "Geçersiz değer"); return; }
                            Ui.prefs(this).edit().putString("ftpUser", user).putString("ftpPass", pass).putString("ftpRoot", dir).apply();
                            Ui.toast(this, ServerService.running(false) ? "Durdurup yeniden başlat" : "Kaydedildi");
                            build();
                        }))));
        l.addView(edit, -1, -2);
        note(l, "Bilgisayarda dosya yöneticisinin adres çubuğuna adresi yaz. FTP şifrelenmez; yalnız güvendiğin Wi-Fi ağında aç.");
    }

    // ---- MCP ----

    private void mcpInfo(LinearLayout l, boolean on) {
        String token = ServerService.secret(this, "mcpToken", 16);
        String first = "";
        for (String a : ServerService.addresses()) {
            String url = "http://" + a + ":" + ServerService.MCP_PORT + "/mcp";
            if (first.isEmpty()) first = url;
        }

        // --- konsol hero ---
        LinearLayout hero = Ui.column(this);
        hero.setBackground(Ui.round(Ui.card(this), 16));
        Ui.pad(hero, 16, 15, 16, 15);
        LinearLayout.LayoutParams hp = new LinearLayout.LayoutParams(-1, -2);
        hp.topMargin = Ui.dp(this, 6);
        hero.setLayoutParams(hp);

        LinearLayout hrow = Ui.row(this);
        hrow.setGravity(Gravity.CENTER_VERTICAL);
        TextView st = Ui.text(this, (on ? "● " : "○ ") + (on ? "Çalışıyor" : "Kapalı"), 17, on ? 0xff43c47a : Ui.mu(this));
        hrow.addView(st, new LinearLayout.LayoutParams(0, -2, 1));
        TextView pill = Ui.text(this, McpServer.toolCount() + " ARAÇ", 11, on ? 0xff43c47a : Ui.mu(this));
        pill.setBackground(Ui.round(on ? 0x2243c47a : Ui.sel(this), 999));
        Ui.pad(pill, 10, 4, 10, 4);
        hrow.addView(pill);
        hero.addView(hrow);

        if (ServerService.error != null)
            hero.addView(Ui.text(this, "Başlatılamadı: " + ServerService.error, 13, 0xffe53935));

        LinearLayout m = Ui.row(this);
        LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(-1, -2);
        mlp.topMargin = Ui.dp(this, 14);
        m.setLayoutParams(mlp);
        metric(m, String.valueOf(ServerService.MCP_PORT), "PORT");
        metric(m, on ? String.valueOf(McpServer.requests) : "—", "İSTEK");
        metric(m, RelayClient.running() ? "Açık" : "—", "RELAY");
        metric(m, on ? uptime(McpServer.started) : "—", "SÜRE");
        hero.addView(m);

        Button toggle = new Button(this);
        toggle.setText(on ? "■  Durdur" : "▶  Başlat");
        toggle.setOnClickListener(v -> startForegroundService(new Intent(this, ServerService.class)
                .setAction("mcp." + (on ? "stop" : "start"))));
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(-1, -2);
        tlp.topMargin = Ui.dp(this, 12);
        hero.addView(toggle, tlp);
        l.addView(hero);

        // --- bağlantı ---
        sectionLabel(l, "Bağlantı");
        LinearLayout c1 = cardBox();
        fieldRow(c1, R.drawable.i_globe, "Adres", first.isEmpty() ? "—" : first, true);
        fieldRow(c1, R.drawable.i_key, "Gizli anahtar", token, false);
        fieldRow(c1, R.drawable.i_code, "Claude Code (aynı ağ)",
                "claude mcp add --transport http dm-manager " + first + " --header \"Authorization: Bearer " + token + "\"", false);
        fieldRow(c1, R.drawable.i_link, "Anahtarlı adres", first.isEmpty() ? "—" : first + "/" + token, false);
        l.addView(c1);

        // --- bulut relay ---
        relaySection(l, token);

        Button renew = new Button(this);
        renew.setText("↻  Anahtarı yenile");
        renew.setOnClickListener(v -> {
            Ui.prefs(this).edit().remove("mcpToken").apply();
            if (ServerService.running(true)) startForegroundService(new Intent(this, ServerService.class).setAction("mcp.stop"));
            else build();
        });
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(-1, -2);
        rlp.topMargin = Ui.dp(this, 12);
        l.addView(renew, rlp);

        note(l, "Bağlanan yapay zekâ dosya okur/yazar/siler, komut çalıştırır, APK düzenleyip imzalar. Anahtarı yalnız güvendiğin araca ver.\n\n"
                + "Aynı ağ: adresi doğrudan kullan. İnternet: HTTPS tüneli (cloudflared) ya da aşağıdaki bulut relay. İş bitince durdur.");
    }

    private void relaySection(LinearLayout l, String token) {
        sectionLabel(l, "Bulut relay (tünelsiz)");
        String saved = Ui.prefs(this).getString("mcpRelay", "").trim();
        boolean conn = RelayClient.running();

        LinearLayout card = cardBox();

        LinearLayout row = Ui.row(this);
        Ui.pad(row, 12, 12, 8, 12);
        ImageView ic = new ImageView(this);
        ic.setImageDrawable(Ui.icon(this, R.drawable.g_cloud, Ui.themeTint(this)));
        LinearLayout.LayoutParams ip = new LinearLayout.LayoutParams(Ui.dp(this, 22), Ui.dp(this, 22));
        ip.topMargin = Ui.dp(this, 2);
        ip.rightMargin = Ui.dp(this, 11);
        row.addView(ic, ip);
        LinearLayout bd = Ui.column(this);
        bd.addView(Ui.text(this, "Relay adresi", 11, Ui.themeTint(this)));
        TextView vl = Ui.text(this, saved.isEmpty() ? "Dokun ve yapıştır (https://…/mcp/anahtar)" : saved, 13,
                saved.isEmpty() ? Ui.mu(this) : Ui.tx(this));
        vl.setTypeface(Typeface.MONOSPACE);
        bd.addView(vl);
        row.addView(bd, new LinearLayout.LayoutParams(0, -2, 1));
        ImageView ed = new ImageView(this);
        ed.setImageDrawable(Ui.icon(this, R.drawable.g_pen, Ui.mu(this)));
        LinearLayout.LayoutParams edp = new LinearLayout.LayoutParams(Ui.dp(this, 36), Ui.dp(this, 36));
        edp.gravity = Gravity.CENTER_VERTICAL;
        row.addView(ed, edp);
        Ui.ripple(row);
        row.setOnClickListener(v -> editRelay(saved));
        card.addView(row);

        View sep = new View(this);
        sep.setBackgroundColor(Ui.line(this));
        card.addView(sep, -1, 1);
        LinearLayout srow = Ui.row(this);
        srow.setGravity(Gravity.CENTER_VERTICAL);
        Ui.pad(srow, 12, 10, 12, 10);
        TextView dot = Ui.text(this, conn ? "● " : "○ ", 13, conn ? 0xff43c47a : Ui.mu(this));
        srow.addView(dot);
        srow.addView(Ui.text(this, conn ? RelayClient.status() : "Bağlı değil", 12, conn ? 0xff43c47a : Ui.mu(this)));
        card.addView(srow);
        l.addView(card);

        LinearLayout btns = Ui.row(this);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(-1, -2);
        blp.topMargin = Ui.dp(this, 8);
        Button connect = new Button(this);
        connect.setText("Bağlan");
        connect.setEnabled(!saved.isEmpty() && !conn);
        connect.setOnClickListener(v -> {
            String u = Ui.prefs(this).getString("mcpRelay", "").trim();
            if (u.isEmpty()) { Ui.toast(this, "Önce relay adresi gir"); return; }
            if (!u.startsWith("http")) { Ui.toast(this, "Adres http(s):// ile başlamalı"); return; }
            RelayClient.onChange = this::build;
            RelayClient.connect(this, u, token);
            build();
        });
        Button stop = new Button(this);
        stop.setText("Bağlantıyı kes");
        stop.setEnabled(conn);
        stop.setOnClickListener(v -> { RelayClient.disconnect(); build(); });
        LinearLayout.LayoutParams e1 = new LinearLayout.LayoutParams(0, -2, 1);
        e1.rightMargin = Ui.dp(this, 6);
        LinearLayout.LayoutParams e2 = new LinearLayout.LayoutParams(0, -2, 1);
        btns.addView(connect, e1);
        btns.addView(stop, e2);
        l.addView(btns, blp);
    }

    private void editRelay(String current) {
        Ui.ask(this, "Relay adresi", current, v -> {
            Ui.prefs(this).edit().putString("mcpRelay", v.trim()).apply();
            build();
        });
    }
}
