package com.darkneslord.dmmanager;

import android.os.ParcelFileDescriptor;
import java.io.File;
import java.io.FileNotFoundException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

/** Shizuku'nun "shell" kullanıcısıyla başlattığı süreçte çalışır; Android/data'ya erişebilir. */
public class ShellService extends IShell.Stub {
    @Override public void destroy() { System.exit(0); }

    @Override public List<String> list(String dir) {
        File[] children = new File(dir).listFiles();
        if (children == null) return null;
        List<String> r = new ArrayList<>(children.length);
        for (File f : children) {
            boolean d = f.isDirectory();
            r.add((d ? "d" : "f") + "\t" + (d ? 0 : f.length()) + "\t" + f.lastModified() + "\t" + f.getName());
        }
        return r;
    }

    @Override public ParcelFileDescriptor open(String path, boolean write) {
        try {
            return ParcelFileDescriptor.open(new File(path), write
                    ? ParcelFileDescriptor.MODE_WRITE_ONLY | ParcelFileDescriptor.MODE_CREATE | ParcelFileDescriptor.MODE_TRUNCATE
                    : ParcelFileDescriptor.MODE_READ_ONLY);
        } catch (FileNotFoundException e) {
            throw new IllegalStateException(e.getMessage());
        }
    }

    @Override public String run(String[] command) {
        try {
            Process p = new ProcessBuilder(command).redirectErrorStream(true).start();
            byte[] out;
            try (InputStream in = p.getInputStream()) { out = Engine.readUpTo(in, 4096); in.skip(Long.MAX_VALUE); }
            int code = p.waitFor();
            return code == 0 ? "" : out.length == 0 ? "Komut başarısız: " + code : new String(out, "UTF-8");
        } catch (Exception e) {
            return String.valueOf(e.getMessage());
        }
    }

    @Override public boolean exists(String path) { return new File(path).exists(); }
}
