package com.darkneslord.dmmanager;

import android.app.AlertDialog;
import android.os.Bundle;
import android.text.InputType;
import android.widget.*;
import java.io.*;
import java.util.*;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import net.schmizz.sshj.SSHClient;
import net.schmizz.sshj.sftp.FileAttributes;
import net.schmizz.sshj.sftp.FileMode;
import net.schmizz.sshj.sftp.RemoteResourceInfo;
import net.schmizz.sshj.sftp.SFTPClient;
import net.schmizz.sshj.transport.verification.PromiscuousVerifier;
import net.schmizz.sshj.xfer.FileSystemFile;

/** Basit SFTP istemcisi: gez, indir, yükle, sil, adlandır. */
public class SftpClientActivity extends BaseActivity {
    private final ExecutorService net = Executors.newSingleThreadExecutor();
    private SSHClient ssh;
    private SFTPClient sftp;
    private String path = "/";
    private final List<RemoteResourceInfo> files = new ArrayList<>();
    private ArrayAdapter<String> adapter;
    private TextView pathView;
    private String local;

    private interface Job { void run() throws Exception; }

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        local = getIntent().getStringExtra("local");
        if (local == null || !new File(local).isDirectory()) local = "/storage/emulated/0/Download";
        LinearLayout root = Ui.column(this);
        String named = getIntent().getStringExtra("title");
        LinearLayout h = header(named != null ? named : "SFTP istemcisi");
        action(h, R.drawable.g_upload, "Yükle", this::upload);
        action(h, R.drawable.g_add, "Yeni klasör", () -> Ui.ask(this, "Klasör adı", "", n -> run(() -> { sftp.mkdir(join(path, n)); refresh(); })));
        root.addView(h);
        pathView = Ui.text(this, "Bağlı değil", 13, Ui.mu(this));
        Ui.pad(pathView, 16, 8, 16, 8);
        root.addView(pathView);
        ListView list = new ListView(this);
        adapter = new ArrayAdapter<>(this, android.R.layout.simple_list_item_1);
        list.setAdapter(adapter);
        list.setOnItemClickListener((p, v, i, id) -> {
            if (i == 0) { go(parent(path)); return; }
            RemoteResourceInfo f = files.get(i - 1);
            if (f.getAttributes().getType() == FileMode.Type.DIRECTORY) go(f.getPath());
            else Ui.confirm(this, f.getName(), "Şuraya indirilsin mi?\n" + local, "İndir", () -> download(f));
        });
        list.setOnItemLongClickListener((p, v, i, id) -> {
            if (i == 0) return true;
            RemoteResourceInfo f = files.get(i - 1);
            Ui.list(this, f.getName(), Arrays.asList("Adlandır", "Sil"), k -> {
                if (k == 0) Ui.ask(this, "Yeni ad", f.getName(), n -> run(() -> { sftp.rename(f.getPath(), join(path, n)); refresh(); }));
                else Ui.confirm(this, "Sil", f.getName() + " sunucudan silinsin mi?", "Sil", () -> run(() -> {
                    if (f.getAttributes().getType() == FileMode.Type.DIRECTORY) sftp.rmdir(f.getPath()); else sftp.rm(f.getPath());
                    refresh();
                }));
            });
            return true;
        });
        root.addView(list);
        setContentView(root);
        connect();
    }

    private String join(String dir, String name) { return (dir.endsWith("/") ? dir : dir + "/") + name; }

    private String parent(String p) {
        if (p.equals("/")) return "/";
        int slash = p.lastIndexOf('/');
        return slash <= 0 ? "/" : p.substring(0, slash);
    }

    private void connect() {
        android.content.SharedPreferences s = Ui.prefs(this);
        android.content.Intent in = getIntent();
        boolean saved = in.hasExtra("host"); // çekmecedeki kayıtlı ağ depolama alanından açıldı
        if (saved && in.getStringExtra("pass") != null) {
            open(in.getStringExtra("host"), in.getStringExtra("port"), in.getStringExtra("user"), in.getStringExtra("pass"));
            return;
        }
        EditText host = Ui.field(this, saved ? in.getStringExtra("host") : s.getString("sHost", ""), "Sunucu (ör. 192.168.1.10)");
        EditText port = Ui.field(this, saved ? in.getStringExtra("port") : s.getString("sPort", "22"), "Port");
        EditText user = Ui.field(this, saved ? in.getStringExtra("user") : s.getString("sUser", ""), "Kullanıcı adı");
        EditText pass = Ui.field(this, "", "Parola (saklanmaz)");
        port.setInputType(InputType.TYPE_CLASS_NUMBER);
        pass.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        new AlertDialog.Builder(this).setTitle("SFTP bağlantısı").setView(Ui.boxed(this, host, port, user, pass))
                .setNegativeButton("İptal", (d, w) -> finish())
                .setPositiveButton("Bağlan", (d, w) -> {
                    String h = host.getText().toString().trim(), u = user.getText().toString().trim(), pt = port.getText().toString().trim();
                    String pw = pass.getText().toString();
                    if (!saved) s.edit().putString("sHost", h).putString("sPort", pt).putString("sUser", u).apply();
                    open(h, pt, u, pw);
                }).show();
    }

    private void open(String h, String pt, String u, String pw) {
        run(() -> {
            ssh = new SSHClient();
            ssh.addHostKeyVerifier(new PromiscuousVerifier());
            ssh.setConnectTimeout(10000);
            ssh.connect(h, pt == null || pt.isEmpty() ? 22 : Integer.parseInt(pt.trim()));
            ssh.authPassword(u, pw);
            sftp = ssh.newSFTPClient();
            go("/");
        });
    }

    private void go(String p) { path = p; refresh(); }

    private void run(Job job) {
        pathView.setText("İşleniyor…");
        net.execute(() -> {
            try { job.run(); }
            catch (Exception e) {
                Ui.MAIN.post(() -> { pathView.setText("Hata: " + Ui.error(e)); Ui.toast(this, Ui.error(e)); });
            }
        });
    }

    private void refresh() {
        run(() -> {
            List<RemoteResourceInfo> all = sftp.ls(path);
            Collections.sort(all, (a, b) -> {
                boolean da = a.getAttributes().getType() == FileMode.Type.DIRECTORY, db = b.getAttributes().getType() == FileMode.Type.DIRECTORY;
                return da != db ? (da ? -1 : 1) : a.getName().compareToIgnoreCase(b.getName());
            });
            Ui.MAIN.post(() -> {
                pathView.setText(path);
                files.clear();
                adapter.clear();
                adapter.add("..");
                for (RemoteResourceInfo f : all) {
                    if (f.getName().equals(".") || f.getName().equals("..")) continue;
                    files.add(f);
                    FileAttributes a = f.getAttributes();
                    adapter.add(a.getType() == FileMode.Type.DIRECTORY ? f.getName() + "/" : f.getName() + "  (" + Ui.mt(a.getSize()) + ")");
                }
            });
        });
    }

    private void download(RemoteResourceInfo f) {
        run(() -> {
            File out = Engine.unique(new File(local), f.getName());
            try { sftp.get(f.getPath(), new FileSystemFile(out)); }
            catch (Exception e) { out.delete(); throw e; }
            Ui.MAIN.post(() -> Ui.toast(this, "İndirildi: " + out.getName()));
        });
    }

    private void upload() {
        if (sftp == null) { connect(); return; }
        Chooser.pick(this, new File(local), "Yüklenecek dosya", x -> true, f -> run(() -> {
            sftp.put(new FileSystemFile(f), join(path, f.getName()));
            Ui.MAIN.post(() -> Ui.toast(this, "Yüklendi: " + f.getName()));
            refresh();
        }));
    }

    @Override protected void onDestroy() {
        super.onDestroy();
        net.execute(() -> {
            try { if (sftp != null) sftp.close(); } catch (IOException ignored) { }
            try { if (ssh != null) ssh.disconnect(); } catch (IOException ignored) { }
        });
        net.shutdown();
    }
}
