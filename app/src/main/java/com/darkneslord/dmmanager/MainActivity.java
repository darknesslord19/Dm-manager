package com.darkneslord.dmmanager;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.provider.Settings;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.FileNotFoundException;

public class MainActivity extends Activity {
    static final String ORIGIN = "https://appassets.androidplatform.net";
    WebView web;
    private Fs fs;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().setStatusBarColor(0xff333333);
        web = new WebView(this);
                setContentView(web);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setAllowFileAccess(false);
        s.setAllowContentAccess(false);
        s.setTextZoom(100);
        final Fs fs = this.fs = new Fs(this);
        web.addJavascriptInterface(fs, "Android");
        web.setWebViewClient(new WebViewClient() {
            // Sayfa dışarıya çıkamaz: köprü yalnızca kendi arayüzümüze açık.
            @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) { return true; }

            @Override public WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest r) {
                return serve(fs, r.getUrl());
            }
        });
        web.loadUrl(ORIGIN + "/index.html");
        askPermission();
    }

    private WebResourceResponse serve(Fs fs, Uri u) {
        try {
            if (!ORIGIN.equals(u.getScheme() + "://" + u.getHost())) throw new FileNotFoundException();
            String path = u.getPath();
            if ("/apkicon".equals(path))
                return image("image/png", fs.apkIcon(u.getQueryParameter("p")));
            if ("/appicon".equals(path))
                return image("image/png", fs.appIcon(u.getQueryParameter("p")));
            if ("/file".equals(path)) {
                String file = u.getQueryParameter("p");
                String ext = file.substring(file.lastIndexOf('.') + 1).toLowerCase(java.util.Locale.ROOT);
                return new WebResourceResponse(android.webkit.MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext), null, new java.io.FileInputStream(file));
            }
            if ("/thumb".equals(path))
                return image("image/jpeg", fs.thumb(u.getQueryParameter("p")));
            String name = path.substring(1);
            String type = name.endsWith(".js") ? "text/javascript" : "text/html";
            return new WebResourceResponse(type, "utf-8", getAssets().open(name));
        } catch (Exception e) {
            return new WebResourceResponse("text/plain", "utf-8", 404, "Yok", null, new ByteArrayInputStream(new byte[0]));
        }
    }

    private static WebResourceResponse image(String type, byte[] data) {
        return new WebResourceResponse(type, null, 200, "OK",
                java.util.Collections.singletonMap("Cache-Control", "max-age=600"), new ByteArrayInputStream(data));
    }

    boolean hasPermission() {
        if (Build.VERSION.SDK_INT >= 30) return Environment.isExternalStorageManager();
        return checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED;
    }

    void askPermission() {
        if (hasPermission()) return;
        if (Build.VERSION.SDK_INT >= 30) {
            try {
                startActivity(new Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:" + getPackageName())));
            } catch (Exception e) {
                startActivity(new Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION));
            }
        } else {
            requestPermissions(new String[]{Manifest.permission.READ_EXTERNAL_STORAGE, Manifest.permission.WRITE_EXTERNAL_STORAGE}, 1);
        }
    }

    @Override public void onRequestPermissionsResult(int c, String[] p, int[] r) { refresh(); }
    @Override protected void onDestroy() { if (fs != null) fs.stop(); super.onDestroy(); }
    @Override protected void onResume() { super.onResume(); refresh(); }

    private void refresh() {
        if (web != null) web.evaluateJavascript("window.refresh&&refresh()", null);
    }

    @Override public void onBackPressed() {
        web.evaluateJavascript("window.appBack?appBack():false", v -> { if (!"true".equals(v)) finish(); });
    }
}
