package com.darkneslord.dmmanager;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;

import java.io.File;
import java.io.FileNotFoundException;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Yalnızca uygulamanın kendisinin paylaştığı dosyaları, rastgele bir anahtarla verir. */
public class FileShare extends ContentProvider {
    private static final Map<String, File> SHARED = new ConcurrentHashMap<>();

    static Uri share(File f) {
        String token = UUID.randomUUID().toString();
        SHARED.put(token, f);
        return Uri.parse("content://com.darkneslord.dmmanager.files/" + token + "/" + Uri.encode(f.getName()));
    }

    private File file(Uri uri) throws FileNotFoundException {
        File f = uri.getPathSegments().isEmpty() ? null : SHARED.get(uri.getPathSegments().get(0));
        if (f == null) throw new FileNotFoundException();
        return f;
    }

    @Override public boolean onCreate() { return true; }

    @Override public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
        if (!"r".equals(mode)) throw new SecurityException("salt okunur");
        return ParcelFileDescriptor.open(file(uri), ParcelFileDescriptor.MODE_READ_ONLY);
    }

    @Override public Cursor query(Uri uri, String[] projection, String s, String[] a, String o) {
        try {
            File f = file(uri);
            MatrixCursor c = new MatrixCursor(new String[]{OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE});
            c.addRow(new Object[]{f.getName(), f.length()});
            return c;
        } catch (FileNotFoundException e) {
            return null;
        }
    }

    @Override public String getType(Uri uri) {
        String n = uri.getLastPathSegment();
        return n != null && n.endsWith(".apk") ? "application/vnd.android.package-archive" : "application/octet-stream";
    }

    @Override public Uri insert(Uri u, ContentValues v) { return null; }
    @Override public int delete(Uri u, String s, String[] a) { return 0; }
    @Override public int update(Uri u, ContentValues v, String s, String[] a) { return 0; }
}
