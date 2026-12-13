package com.darkneslord.dmmanager;

import android.content.ComponentName;
import android.content.Context;
import android.content.ServiceConnection;
import android.content.pm.PackageManager;
import android.os.IBinder;
import android.os.Looper;
import android.os.ParcelFileDescriptor;
import java.io.*;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;
import rikka.shizuku.Shizuku;

/** Android/data ve Android/obb: Android uygulamalara kapalı tutar, Shizuku ile açılır. */
final class Restricted {
    private Restricted() { }

    private static final Pattern PATH = Pattern.compile("(/storage/emulated/0|/sdcard)/Android/(data|obb)(/.*)?");
    private static volatile IShell shell;
    private static volatile CountDownLatch waiting = new CountDownLatch(1);
    private static boolean binding;

    static boolean is(String path) { return PATH.matcher(path).matches(); }

    static boolean granted() {
        try { return Shizuku.pingBinder() && Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED; }
        catch (RuntimeException e) { return false; }
    }

    /** Bu yol Shizuku üzerinden mi işlenmeli? */
    static boolean use(File f) { return is(f.getPath()) && granted(); }

    private static synchronized void bind() {
        if (binding) return;
        binding = true;
        waiting = new CountDownLatch(1);
        Shizuku.UserServiceArgs args = new Shizuku.UserServiceArgs(new ComponentName("com.darkneslord.dmmanager", ShellService.class.getName()))
                .daemon(false).processNameSuffix("shell").version(1);
        Shizuku.bindUserService(args, new ServiceConnection() {
            @Override public void onServiceConnected(ComponentName n, IBinder binder) {
                shell = IShell.Stub.asInterface(binder);
                waiting.countDown();
            }
            @Override public void onServiceDisconnected(ComponentName n) {
                shell = null;
                synchronized (Restricted.class) { binding = false; }
            }
        });
    }

    private static IShell shell() throws IOException {
        if (shell != null) return shell;
        bind();
        // Bağlantı ana iş parçacığında bildirilir; orada beklenemez.
        if (Looper.myLooper() != Looper.getMainLooper()) {
            try { waiting.await(8, TimeUnit.SECONDS); }
            catch (InterruptedException e) { Thread.currentThread().interrupt(); }
        }
        if (shell == null) throw new IOException("Shizuku hizmetine bağlanılamadı; tekrar dene");
        return shell;
    }

    static java.util.List<String> list(String dir) throws IOException {
        try { return shell().list(dir); }
        catch (android.os.RemoteException e) { throw new IOException(e.getMessage()); }
    }

    static boolean exists(File f) throws IOException {
        try { return shell().exists(f.getPath()); }
        catch (android.os.RemoteException e) { throw new IOException(e.getMessage()); }
    }

    static InputStream in(File f) throws IOException {
        try { return new ParcelFileDescriptor.AutoCloseInputStream(shell().open(f.getPath(), false)); }
        catch (android.os.RemoteException | RuntimeException e) { throw new IOException(e.getMessage()); }
    }

    static OutputStream out(File f) throws IOException {
        try { return new ParcelFileDescriptor.AutoCloseOutputStream(shell().open(f.getPath(), true)); }
        catch (android.os.RemoteException | RuntimeException e) { throw new IOException(e.getMessage()); }
    }

    /** cp, mv, rm, mkdir, touch... shell kullanıcısıyla. */
    static void run(String... command) throws IOException {
        String error;
        try { error = shell().run(command); }
        catch (android.os.RemoteException e) { throw new IOException(e.getMessage()); }
        if (!error.isEmpty()) throw new IOException(error.trim());
    }

    /** İzin yoksa neden gerektiğini anlatır ve ister. */
    static void ask(android.app.Activity a) {
        boolean running;
        try { running = Shizuku.pingBinder(); } catch (RuntimeException e) { running = false; }
        if (running) { Shizuku.requestPermission(7); return; }
        boolean installed = a.getPackageManager().getLaunchIntentForPackage("moe.shizuku.privileged.api") != null;
        Ui.confirm(a, "Android/data için Shizuku gerekli",
                "Android bu klasörü uygulamalara kapatır. Shizuku uygulamasını kurup (kablosuz hata ayıklama ile) başlat, sonra buraya dönüp izni ver.",
                installed ? "Shizuku'yu aç" : "Shizuku'yu indir", () -> a.startActivity(installed
                        ? a.getPackageManager().getLaunchIntentForPackage("moe.shizuku.privileged.api")
                        : new android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse("https://shizuku.rikka.app/download/"))));
    }
}
