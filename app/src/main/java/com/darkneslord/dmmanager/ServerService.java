package com.darkneslord.dmmanager;

import android.app.*;
import android.content.*;
import android.content.pm.ServiceInfo;
import android.os.*;
import java.io.File;
import java.io.IOException;
import java.net.*;
import java.util.*;
import org.apache.ftpserver.FtpServer;
import org.apache.ftpserver.FtpServerFactory;
import org.apache.ftpserver.ftplet.*;
import org.apache.ftpserver.listener.ListenerFactory;
import org.apache.ftpserver.usermanager.UsernamePasswordAuthentication;
import org.apache.ftpserver.usermanager.impl.BaseUser;
import org.apache.ftpserver.usermanager.impl.WritePermission;

/** FTP ve MCP sunucularını bildirimli bir ön plan hizmetinde tutar. */
public class ServerService extends Service {
    static final int FTP_PORT = 2121, MCP_PORT = 8765;
    private static FtpServer ftp;
    private static McpServer mcp;
    /** Ekran açıkken durum değişimini ve hatayı duyurur. */
    static Runnable changed;
    static String error;

    static boolean running(boolean isMcp) { return isMcp ? mcp != null : ftp != null; }

    @Override public IBinder onBind(Intent i) { return null; }

    /** Gizli anahtar ya da parola yoksa rastgele üretilir. */
    static String secret(Context c, String key, int bytes) {
        String s = Ui.prefs(c).getString(key, "");
        if (s.isEmpty()) {
            byte[] b = new byte[bytes];
            new java.security.SecureRandom().nextBytes(b);
            s = Engine.hex(b);
            Ui.prefs(c).edit().putString(key, s).apply();
        }
        return s;
    }

    static List<String> addresses() {
        List<String> r = new ArrayList<>();
        try {
            for (NetworkInterface n : Collections.list(NetworkInterface.getNetworkInterfaces()))
                if (n.isUp() && !n.isLoopback())
                    for (InetAddress a : Collections.list(n.getInetAddresses()))
                        if (a instanceof Inet4Address) r.add(a.getHostAddress());
        } catch (SocketException ignored) { }
        if (r.isEmpty()) r.add("127.0.0.1");
        return r;
    }

    @Override public int onStartCommand(Intent intent, int flags, int id) {
        String action = intent == null || intent.getAction() == null ? "stop" : intent.getAction();
        error = null;
        foreground();
        try {
            if (action.equals("ftp.start") && ftp == null) ftp = startFtp();
            else if (action.equals("ftp.stop") && ftp != null) { ftp.stop(); ftp = null; }
            else if (action.equals("mcp.start") && mcp == null) {
                McpServer s = new McpServer(this, secret(this, "mcpToken", 16));
                s.start(MCP_PORT);
                mcp = s;
            } else if (action.equals("mcp.stop") && mcp != null) { mcp.stop(); mcp = null; }
            else if (action.equals("stop")) stopAll();
        } catch (Throwable e) {
            error = Ui.error(e);
        }
        if (ftp == null && mcp == null) stopSelf();
        else foreground();
        if (changed != null) changed.run();
        return START_NOT_STICKY;
    }

    private void foreground() {
        NotificationManager n = getSystemService(NotificationManager.class);
        n.createNotificationChannel(new NotificationChannel("server", "Sunucular", NotificationManager.IMPORTANCE_LOW));
        PendingIntent stop = PendingIntent.getService(this, 1, new Intent(this, ServerService.class).setAction("stop"), PendingIntent.FLAG_IMMUTABLE);
        String what = (mcp != null ? "MCP " : "") + (ftp != null ? "FTP " : "");
        Notification note = new Notification.Builder(this, "server").setSmallIcon(R.drawable.g_dns)
                .setContentTitle(what + "sunucusu açık").setContentText("Durdurmak için dokun").setContentIntent(stop).build();
        if (Build.VERSION.SDK_INT >= 29) startForeground(32, note, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC);
        else startForeground(32, note);
    }

    private void stopAll() {
        if (ftp != null) ftp.stop();
        if (mcp != null) mcp.stop();
        ftp = null;
        mcp = null;
    }

    @Override public void onDestroy() {
        stopAll();
        if (changed != null) changed.run();
        super.onDestroy();
    }

    private FtpServer startFtp() throws Exception {
        String name = Ui.prefs(this).getString("ftpUser", "dm");
        String password = secret(this, "ftpPass", 4);
        BaseUser user = new BaseUser();
        user.setName(name);
        user.setPassword(password);
        user.setHomeDirectory(Ui.prefs(this).getString("ftpRoot", "/storage/emulated/0"));
        user.setAuthorities(Arrays.asList(new WritePermission(), new org.apache.ftpserver.usermanager.impl.ConcurrentLoginPermission(10, 10)));
        FtpServerFactory factory = new FtpServerFactory();
        ListenerFactory listener = new ListenerFactory();
        listener.setPort(FTP_PORT);
        org.apache.ftpserver.DataConnectionConfigurationFactory data = new org.apache.ftpserver.DataConnectionConfigurationFactory();
        data.setPassivePorts("2300-2309");
        listener.setDataConnectionConfiguration(data.createDataConnectionConfiguration());
        factory.addListener("default", listener.createListener());
        factory.setUserManager(new org.apache.ftpserver.ftplet.UserManager() {
            @Override public User getUserByName(String n) { return name.equals(n) ? user : null; }
            @Override public String[] getAllUserNames() { return new String[]{name}; }
            @Override public void delete(String n) { }
            @Override public void save(User u) { }
            @Override public boolean doesExist(String n) { return name.equals(n); }
            @Override public User authenticate(Authentication a) throws AuthenticationFailedException {
                if (a instanceof UsernamePasswordAuthentication) {
                    UsernamePasswordAuthentication p = (UsernamePasswordAuthentication) a;
                    if (name.equals(p.getUsername()) && password.equals(p.getPassword())) return user;
                }
                throw new AuthenticationFailedException("Hatalı kullanıcı adı ya da parola");
            }
            @Override public String getAdminName() { return name; }
            @Override public boolean isAdmin(String n) { return false; }
        });
        FtpServer server = factory.createServer();
        server.start();
        return server;
    }
}
