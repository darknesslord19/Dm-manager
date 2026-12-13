package com.darkneslord.dmmanager;

import android.content.Intent;
import android.os.Build;
import android.os.Bundle;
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
        build();
    }

    @Override protected void onPause() {
        super.onPause();
        ServerService.changed = null;
    }

    private void build() {
        LinearLayout root = Ui.column(this);
        root.addView(header(mcp ? "MCP Hizmeti" : "FTP sunucusu"));
        LinearLayout l = Ui.column(this);
        Ui.pad(l, 20, 16, 20, 24);
        boolean on = ServerService.running(mcp);
        TextView state = Ui.text(this, on ? "● Çalışıyor" : "○ Kapalı", 18, on ? 0xff43a047 : Ui.mu(this));
        l.addView(state);
        if (ServerService.error != null) l.addView(Ui.text(this, "Başlatılamadı: " + ServerService.error, 14, 0xffe53935));
        Button toggle = new Button(this);
        toggle.setText(on ? "Durdur" : "Başlat");
        toggle.setOnClickListener(v -> startForegroundService(new Intent(this, ServerService.class)
                .setAction((mcp ? "mcp." : "ftp.") + (on ? "stop" : "start"))));
        l.addView(toggle, -1, -2);
        if (mcp) mcpInfo(l); else ftpInfo(l);
        ScrollView s = new ScrollView(this);
        s.addView(l);
        root.addView(s);
        setContentView(root);
    }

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
        TextView t = Ui.text(this, text, 13, Ui.mu(this));
        Ui.pad(t, 0, 16, 0, 0);
        l.addView(t);
    }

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

    private void mcpInfo(LinearLayout l) {
        String token = ServerService.secret(this, "mcpToken", 16);
        String first = "";
        for (String a : ServerService.addresses()) {
            String url = "http://" + a + ":" + ServerService.MCP_PORT + "/mcp";
            if (first.isEmpty()) first = url;
            value(l, "Adres", url);
        }
        value(l, "Gizli anahtar", token);
        value(l, "Claude Code (aynı ağ)", "claude mcp add --transport http dm-manager " + first + " --header \"Authorization: Bearer " + token + "\"");
        value(l, "Anahtarlı adres", first + "/" + token);
        Button renew = new Button(this);
        renew.setText("Anahtarı yenile");
        renew.setOnClickListener(v -> {
            Ui.prefs(this).edit().remove("mcpToken").apply();
            if (ServerService.running(true)) startForegroundService(new Intent(this, ServerService.class).setAction("mcp.stop"));
            else build();
        });
        l.addView(renew, -1, -2);
        note(l, "Bağlanan yapay zekâ dosyalarını okuyup değiştirebilir, silebilir ve komut çalıştırabilir. Anahtarı yalnız güvendiğin araca ver.\n\n"
                + "claude.ai ve Claude uygulaması internetten bağlanır: bu adresi HTTPS tüneliyle (ör. Termux'ta cloudflared) dışarı açman gerekir. "
                + "Sonra Bağlayıcılar › Özel bağlayıcı ekle alanına https://tünel-adresin/mcp/" + token + " yaz. İşin bitince sunucuyu durdur.");
    }
}
