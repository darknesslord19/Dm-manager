package com.darkneslord.dmmanager;

import android.app.AlertDialog;
import android.os.Bundle;
import android.text.InputType;
import android.widget.*;
import com.hierynomus.msdtyp.AccessMask;
import com.hierynomus.msfscc.FileAttributes;
import com.hierynomus.msfscc.fileinformation.FileIdBothDirectoryInformation;
import com.hierynomus.mssmb2.SMB2CreateDisposition;
import com.hierynomus.mssmb2.SMB2ShareAccess;
import com.hierynomus.smbj.SMBClient;
import com.hierynomus.smbj.auth.AuthenticationContext;
import com.hierynomus.smbj.connection.Connection;
import com.hierynomus.smbj.session.Session;
import com.hierynomus.smbj.share.DiskShare;
import com.hierynomus.smbj.share.File;
import java.io.*;
import java.util.*;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Basit SMB/CIFS istemcisi: gez, indir, yükle, sil, adlandır. */
public class SmbClientActivity extends BaseActivity {
    private final ExecutorService net = Executors.newSingleThreadExecutor();
    private SMBClient client;
    private Connection connection;
    private Session session;
    private DiskShare share;
    private String path = "";
    private final List<FileIdBothDirectoryInformation> files = new ArrayList<>();
    private ArrayAdapter<String> adapter;
    private TextView pathView;
    private String local;

    private interface Job { void run() throws Exception; }

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        local = getIntent().getStringExtra("local");
        if (local == null || !new java.io.File(local).isDirectory()) local = "/storage/emulated/0/Download";
        LinearLayout root = Ui.column(this);
        String named = getIntent().getStringExtra("title");
        LinearLayout h = header(named != null ? named : "SMB istemcisi");
        action(h, R.drawable.g_upload, "Yükle", this::upload);
        action(h, R.drawable.g_add, "Yeni klasör", () -> Ui.ask(this, "Klasör adı", "", n -> run(() -> { share.mkdir(join(path, n)); refresh(); })));
        root.addView(h);
        pathView = Ui.text(this, "Bağlı değil", 13, Ui.mu(this));
        Ui.pad(pathView, 16, 8, 16, 8);
        root.addView(pathView);
        ListView list = new ListView(this);
        adapter = new ArrayAdapter<>(this, android.R.layout.simple_list_item_1);
        list.setAdapter(adapter);
        list.setOnItemClickListener((p, v, i, id) -> {
            if (i == 0) { go(parent(path)); return; }
            FileIdBothDirectoryInformation f = files.get(i - 1);
            if (isDir(f)) go(join(path, f.getFileName()));
            else Ui.confirm(this, f.getFileName(), "Şuraya indirilsin mi?\n" + local, "İndir", () -> download(f));
        });
        list.setOnItemLongClickListener((p, v, i, id) -> {
            if (i == 0) return true;
            FileIdBothDirectoryInformation f = files.get(i - 1);
            Ui.list(this, f.getFileName(), Arrays.asList("Adlandır", "Sil"), k -> {
                if (k == 0) Ui.ask(this, "Yeni ad", f.getFileName(), n -> run(() -> { rename(join(path, f.getFileName()), n, isDir(f)); refresh(); }));
                else Ui.confirm(this, "Sil", f.getFileName() + " sunucudan silinsin mi?", "Sil", () -> run(() -> {
                    String p2 = join(path, f.getFileName());
                    if (isDir(f)) share.rmdir(p2, true); else share.rm(p2);
                    refresh();
                }));
            });
            return true;
        });
        root.addView(list);
        setContentView(root);
        connect();
    }

    private boolean isDir(FileIdBothDirectoryInformation f) { return (f.getFileAttributes() & FileAttributes.FILE_ATTRIBUTE_DIRECTORY.getValue()) != 0; }

    private String join(String dir, String name) { return dir.isEmpty() ? name : dir + "\\" + name; }

    private String parent(String p) {
        int slash = p.lastIndexOf('\\');
        return slash < 0 ? "" : p.substring(0, slash);
    }

    private void rename(String from, String to, boolean dir) throws Exception {
        java.util.EnumSet<com.hierynomus.mssmb2.SMB2CreateDisposition> open = java.util.EnumSet.of(SMB2CreateDisposition.FILE_OPEN);
        if (dir) {
            try (com.hierynomus.smbj.share.Directory d = share.openDirectory(from,
                    java.util.EnumSet.of(AccessMask.GENERIC_ALL), null, SMB2ShareAccess.ALL, SMB2CreateDisposition.FILE_OPEN, null)) {
                d.rename(to, false);
            }
        } else {
            try (File f = share.openFile(from, java.util.EnumSet.of(AccessMask.GENERIC_ALL), null, SMB2ShareAccess.ALL, SMB2CreateDisposition.FILE_OPEN, null)) {
                f.rename(to, false);
            }
        }
    }

    private void connect() {
        android.content.SharedPreferences s = Ui.prefs(this);
        android.content.Intent in = getIntent();
        boolean saved = in.hasExtra("host"); // çekmecedeki kayıtlı ağ depolama alanından açıldı
        if (saved && in.getStringExtra("pass") != null) {
            open(in.getStringExtra("host"), in.getStringExtra("share"), in.getStringExtra("user"), in.getStringExtra("pass"));
            return;
        }
        EditText host = Ui.field(this, saved ? in.getStringExtra("host") : s.getString("mHost", ""), "Sunucu (ör. 192.168.1.10)");
        EditText shareName = Ui.field(this, saved ? in.getStringExtra("share") : s.getString("mShare", ""), "Paylaşım adı");
        EditText user = Ui.field(this, saved ? in.getStringExtra("user") : s.getString("mUser", ""), "Kullanıcı adı");
        EditText pass = Ui.field(this, "", "Parola (saklanmaz)");
        pass.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        new AlertDialog.Builder(this).setTitle("SMB bağlantısı").setView(Ui.boxed(this, host, shareName, user, pass))
                .setNegativeButton("İptal", (d, w) -> finish())
                .setPositiveButton("Bağlan", (d, w) -> {
                    String h = host.getText().toString().trim(), sh = shareName.getText().toString().trim(), u = user.getText().toString().trim();
                    String pw = pass.getText().toString();
                    if (!saved) s.edit().putString("mHost", h).putString("mShare", sh).putString("mUser", u).apply();
                    open(h, sh, u, pw);
                }).show();
    }

    private void open(String h, String sh, String u, String pw) {
        run(() -> {
            client = new SMBClient();
            connection = client.connect(h);
            session = connection.authenticate(new AuthenticationContext(u, pw.toCharArray(), null));
            share = (DiskShare) session.connectShare(sh);
            go("");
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
            List<FileIdBothDirectoryInformation> all = share.list(path);
            Collections.sort(all, (a, b) -> {
                boolean da = isDir(a), db = isDir(b);
                return da != db ? (da ? -1 : 1) : a.getFileName().compareToIgnoreCase(b.getFileName());
            });
            Ui.MAIN.post(() -> {
                pathView.setText("\\\\" + path);
                files.clear();
                adapter.clear();
                adapter.add("..");
                for (FileIdBothDirectoryInformation f : all) {
                    if (f.getFileName().equals(".") || f.getFileName().equals("..")) continue;
                    files.add(f);
                    adapter.add(isDir(f) ? f.getFileName() + "/" : f.getFileName() + "  (" + Ui.mt(f.getEndOfFile()) + ")");
                }
            });
        });
    }

    private void download(FileIdBothDirectoryInformation f) {
        run(() -> {
            java.io.File out = Engine.unique(new java.io.File(local), f.getFileName());
            String remote = join(path, f.getFileName());
            try (File rf = share.openFile(remote, java.util.EnumSet.of(AccessMask.GENERIC_READ), null, SMB2ShareAccess.ALL, SMB2CreateDisposition.FILE_OPEN, null);
                    InputStream in = rf.getInputStream(); OutputStream o = new FileOutputStream(out)) {
                Engine.copyStream(in, o);
            } catch (Exception e) { out.delete(); throw e; }
            Ui.MAIN.post(() -> Ui.toast(this, "İndirildi: " + out.getName()));
        });
    }

    private void upload() {
        if (share == null) { connect(); return; }
        Chooser.pick(this, new java.io.File(local), "Yüklenecek dosya", x -> true, f -> run(() -> {
            String remote = join(path, f.getName());
            try (File rf = share.openFile(remote, java.util.EnumSet.of(AccessMask.GENERIC_WRITE), null, SMB2ShareAccess.ALL, SMB2CreateDisposition.FILE_OVERWRITE_IF, null);
                    OutputStream out = rf.getOutputStream(); InputStream in = new FileInputStream(f)) {
                Engine.copyStream(in, out);
            }
            Ui.MAIN.post(() -> Ui.toast(this, "Yüklendi: " + f.getName()));
            refresh();
        }));
    }

    @Override protected void onDestroy() {
        super.onDestroy();
        net.execute(() -> {
            try { if (connection != null) connection.close(); } catch (IOException ignored) { }
        });
        net.shutdown();
    }
}
