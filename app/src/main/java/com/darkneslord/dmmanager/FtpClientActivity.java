package com.darkneslord.dmmanager;

import android.app.AlertDialog;
import android.os.Bundle;
import android.text.InputType;
import android.widget.*;
import java.io.*;
import java.util.*;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.apache.commons.net.ftp.FTP;
import org.apache.commons.net.ftp.FTPClient;
import org.apache.commons.net.ftp.FTPFile;
import org.apache.commons.net.ftp.FTPSClient;

/** Basit FTP istemcisi: gez, indir, yükle, sil, adlandır. */
public class FtpClientActivity extends BaseActivity {
    private final ExecutorService net = Executors.newSingleThreadExecutor();
    /** Çekmecedeki kayıtlı bağlantı FTPS ise (tls) açık TLS istemcisi kullanılır. */
    private FTPClient ftp = new FTPClient();
    private boolean tls;
    private final List<FTPFile> files = new ArrayList<>();
    private ArrayAdapter<String> adapter;
    private TextView path;
    private String local;

    private interface Job { void run() throws Exception; }

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        local = getIntent().getStringExtra("local");
        tls = getIntent().getBooleanExtra("tls", false);
        if (tls) ftp = new FTPSClient(false);
        if (local == null || !new File(local).isDirectory()) local = "/storage/emulated/0/Download";
        LinearLayout root = Ui.column(this);
        String named = getIntent().getStringExtra("title");
        LinearLayout h = header(named != null ? named : tls ? "FTPS istemcisi" : "FTP istemcisi");
        action(h, R.drawable.g_upload, "Yükle", this::upload);
        action(h, R.drawable.g_add, "Yeni klasör", () -> Ui.ask(this, "Klasör adı", "", n -> run(() -> { check(ftp.makeDirectory(n)); refresh(); })));
        root.addView(h);
        path = Ui.text(this, "Bağlı değil", 13, Ui.mu(this));
        Ui.pad(path, 16, 8, 16, 8);
        root.addView(path);
        ListView list = new ListView(this);
        adapter = new ArrayAdapter<>(this, android.R.layout.simple_list_item_1);
        list.setAdapter(adapter);
        list.setOnItemClickListener((p, v, i, id) -> {
            if (i == 0) { run(() -> { ftp.changeToParentDirectory(); refresh(); }); return; }
            FTPFile f = files.get(i - 1);
            if (f.isDirectory()) run(() -> { check(ftp.changeWorkingDirectory(f.getName())); refresh(); });
            else Ui.confirm(this, f.getName(), "Şuraya indirilsin mi?\n" + local, "İndir", () -> download(f));
        });
        list.setOnItemLongClickListener((p, v, i, id) -> {
            if (i == 0) return true;
            FTPFile f = files.get(i - 1);
            Ui.list(this, f.getName(), Arrays.asList("Adlandır", "Sil"), k -> {
                if (k == 0) Ui.ask(this, "Yeni ad", f.getName(), n -> run(() -> { check(ftp.rename(f.getName(), n)); refresh(); }));
                else Ui.confirm(this, "Sil", f.getName() + " sunucudan silinsin mi?", "Sil", () ->
                        run(() -> { check(f.isDirectory() ? ftp.removeDirectory(f.getName()) : ftp.deleteFile(f.getName())); refresh(); }));
            });
            return true;
        });
        root.addView(list);
        setContentView(root);
        connect();
    }

    private void connect() {
        android.content.SharedPreferences s = Ui.prefs(this);
        android.content.Intent in = getIntent();
        boolean saved = in.hasExtra("host"); // çekmecedeki kayıtlı ağ depolama alanından açıldı
        if (saved && in.getStringExtra("pass") != null) {
            open(in.getStringExtra("host"), in.getStringExtra("port"), in.getStringExtra("user"), in.getStringExtra("pass"));
            return;
        }
        EditText host = Ui.field(this, saved ? in.getStringExtra("host") : s.getString("cHost", ""), "Sunucu (ör. 192.168.1.10)");
        EditText port = Ui.field(this, saved ? in.getStringExtra("port") : s.getString("cPort", "21"), "Port");
        EditText user = Ui.field(this, saved ? in.getStringExtra("user") : s.getString("cUser", "anonymous"), "Kullanıcı adı");
        EditText pass = Ui.field(this, "", "Parola (saklanmaz)");
        port.setInputType(InputType.TYPE_CLASS_NUMBER);
        pass.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        new AlertDialog.Builder(this).setTitle(tls ? "FTPS bağlantısı" : "FTP bağlantısı").setView(Ui.boxed(this, host, port, user, pass))
                .setNegativeButton("İptal", (d, w) -> finish())
                .setPositiveButton("Bağlan", (d, w) -> {
                    String h = host.getText().toString().trim().replaceFirst("^ftp://", ""), u = user.getText().toString().trim();
                    String pw = pass.getText().toString(), pt = port.getText().toString();
                    if (!saved) s.edit().putString("cHost", h).putString("cPort", pt).putString("cUser", u).apply();
                    open(h, pt, u, pw);
                }).show();
    }

    private void open(String h, String pt, String u, String pw) {
        run(() -> {
            ftp.setConnectTimeout(10000);
            ftp.setDefaultTimeout(20000);
            ftp.setControlEncoding("UTF-8");
            ftp.connect(h, pt == null || pt.isEmpty() ? 21 : Integer.parseInt(pt.trim()));
            check(ftp.login(u, pw));
            if (tls) { // veri kanalı da şifreli olsun
                ((FTPSClient) ftp).execPBSZ(0);
                ((FTPSClient) ftp).execPROT("P");
            }
            ftp.enterLocalPassiveMode();
            ftp.setFileType(FTP.BINARY_FILE_TYPE);
            refresh();
        });
    }

    private void check(boolean ok) throws IOException {
        if (!ok) throw new IOException(String.valueOf(ftp.getReplyString()).trim());
    }

    private void run(Job job) {
        path.setText("İşleniyor…");
        net.execute(() -> {
            try { job.run(); }
            catch (Exception e) {
                Ui.MAIN.post(() -> { path.setText("Hata: " + Ui.error(e)); Ui.toast(this, Ui.error(e)); });
            }
        });
    }

    private void refresh() throws IOException {
        String dir = ftp.printWorkingDirectory();
        FTPFile[] all = ftp.listFiles();
        Arrays.sort(all, (a, b) -> a.isDirectory() != b.isDirectory() ? (a.isDirectory() ? -1 : 1) : a.getName().compareToIgnoreCase(b.getName()));
        Ui.MAIN.post(() -> {
            path.setText(dir);
            files.clear();
            adapter.clear();
            adapter.add("..");
            for (FTPFile f : all) {
                if (f.getName().equals(".") || f.getName().equals("..")) continue;
                files.add(f);
                adapter.add(f.isDirectory() ? f.getName() + "/" : f.getName() + "  (" + Ui.mt(f.getSize()) + ")");
            }
        });
    }

    private void download(FTPFile f) {
        run(() -> {
            // Sunucudan gelen ad klasör dışına çıkamaz; unique() bunu reddeder.
            File out = Engine.unique(new File(local), f.getName());
            boolean ok = false;
            try (OutputStream o = new FileOutputStream(out)) { ok = ftp.retrieveFile(f.getName(), o); }
            finally { if (!ok) out.delete(); }
            check(ok);
            Ui.MAIN.post(() -> Ui.toast(this, "İndirildi: " + out.getName()));
            refresh();
        });
    }

    private void upload() {
        if (!ftp.isConnected()) { connect(); return; }
        Chooser.pick(this, new File(local), "Yüklenecek dosya", x -> true, f -> run(() -> {
            try (InputStream in = new FileInputStream(f)) { check(ftp.storeFile(f.getName(), in)); }
            Ui.MAIN.post(() -> Ui.toast(this, "Yüklendi: " + f.getName()));
            refresh();
        }));
    }

    @Override protected void onDestroy() {
        super.onDestroy();
        net.execute(() -> {
            try { ftp.disconnect(); } catch (IOException ignored) { }
        });
        net.shutdown();
    }
}
