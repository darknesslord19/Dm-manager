package com.darkneslord.dmmanager;

import android.os.Bundle;
import android.webkit.*;
import android.widget.*;
import java.io.File;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

/** HTML dosyasını uygulama içinde çalıştırır. */
public class PreviewActivity extends BaseActivity {
    private WebView web;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        File page = new File(getIntent().getStringExtra("page"));
        File base = new File(getIntent().getStringExtra("base"));
        LinearLayout root = Ui.column(this);
        LinearLayout h = header(base.getName());
        TextView title = h.findViewById(android.R.id.title);
        web = new WebView(this);
        action(h, R.drawable.i_left, "Sayfada geri", () -> { if (web.canGoBack()) web.goBack(); });
        action(h, R.drawable.i_right, "Sayfada ileri", () -> { if (web.canGoForward()) web.goForward(); });
        action(h, R.drawable.m_refresh, "Yenile", () -> load(page, base));
        root.addView(h);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        // Yanındaki resim ve stil dosyaları görünsün. Betikler başka dosyaları okuyamaz (varsayılan kapalı).
        s.setAllowFileAccess(true);
        s.setMediaPlaybackRequiresUserGesture(false);
        web.setWebViewClient(new WebViewClient());
        web.setWebChromeClient(new WebChromeClient() {
            @Override public void onReceivedTitle(WebView v, String t) { if (t != null && !t.startsWith("file:") && !t.startsWith("data:")) title.setText(t); }
        });
        root.addView(web, new LinearLayout.LayoutParams(-1, 0, 1));
        setContentView(root);
        load(page, base);
    }

    private void load(File page, File base) {
        try (InputStream in = Engine.open(page)) {
            String html = new String(Engine.readUpTo(in, 4 * 1024 * 1024), StandardCharsets.UTF_8);
            web.loadDataWithBaseURL("file://" + android.net.Uri.encode(base.getPath(), "/"), html, "text/html", "UTF-8", null);
        } catch (Exception e) {
            Ui.toast(this, Ui.error(e));
        }
    }

    @Override protected void onDestroy() {
        web.destroy();
        super.onDestroy();
    }
}
