package com.darkneslord.dmmanager;

import android.app.Activity;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageInstaller;
import android.os.Build;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.List;

/** Split (çok parçalı) APK'ları PackageInstaller oturumu ile kurar. */
final class Installer {
    private Installer() { }

    static void install(Activity a, List<File> apks) {
        if (apks == null || apks.isEmpty()) return;
        try {
            PackageInstaller pi = a.getPackageManager().getPackageInstaller();
            PackageInstaller.SessionParams params =
                    new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
            final int sid = pi.createSession(params);
            PackageInstaller.Session ses = pi.openSession(sid);
            byte[] buf = new byte[1 << 16];
            for (File f : apks) {
                try (InputStream in = new FileInputStream(f);
                     OutputStream out = ses.openWrite(f.getName(), 0, f.length())) {
                    int n;
                    while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
                    ses.fsync(out);
                }
            }
            String action = a.getPackageName() + ".SPLIT_INSTALL." + sid;
            BroadcastReceiver rcv = new BroadcastReceiver() {
                @Override public void onReceive(Context c, Intent it) {
                    int status = it.getIntExtra(PackageInstaller.EXTRA_STATUS, -999);
                    if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
                        Intent confirm = it.getParcelableExtra(Intent.EXTRA_INTENT);
                        if (confirm != null) {
                            confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                            try { a.startActivity(confirm); } catch (Exception ignore) { }
                        }
                        return;
                    }
                    try { c.unregisterReceiver(this); } catch (Exception ignore) { }
                    if (status == PackageInstaller.STATUS_SUCCESS) Ui.toast(a, "Kuruldu ✓");
                    else {
                        String msg = it.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE);
                        Ui.toast(a, "Kurulum başarısız: " + (msg == null ? status : msg));
                    }
                }
            };
            IntentFilter filter = new IntentFilter(action);
            if (Build.VERSION.SDK_INT >= 33) a.registerReceiver(rcv, filter, Context.RECEIVER_NOT_EXPORTED);
            else a.registerReceiver(rcv, filter);
            int piFlag = PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 31 ? PendingIntent.FLAG_MUTABLE : 0);
            PendingIntent pend = PendingIntent.getBroadcast(a, sid,
                    new Intent(action).setPackage(a.getPackageName()), piFlag);
            ses.commit(pend.getIntentSender());
            ses.close();
            Ui.toast(a, "Kurulum başlatıldı…");
        } catch (Exception e) {
            Ui.message(a, "Kurulum", "Hata: " + Ui.error(e));
        }
    }
}
