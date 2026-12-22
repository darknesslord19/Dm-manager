package com.darkneslord.dmmanager;

import android.annotation.SuppressLint;
import android.content.Intent;
import android.os.Bundle;
import android.util.Base64;
import android.webkit.JavascriptInterface;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.widget.LinearLayout;
import java.nio.charset.StandardCharsets;

/**
 * Metot akış diyagramı: FlowGraph'ın ürettiği DOT çizgesi, Graphviz (viz.js) ile SVG'ye çizilir;
 * iki parmakla yakınlaştırılır, sürüklenir. Bir düğüme dokununca editörde o satıra dönülür.
 * viz.js ve svg-pan-zoom uygulamanın içinden (assets/flow) yüklenir; internet gerekmez.
 */
public class FlowActivity extends BaseActivity {
    static final String EXTRA_DOT = "dot", EXTRA_TITLE = "title", RESULT_LINE = "line";

    @SuppressLint({"SetJavaScriptEnabled", "AddJavascriptInterface"})
    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        LinearLayout root = Ui.column(this);
        String title = getIntent().getStringExtra(EXTRA_TITLE);
        root.addView(header(title == null ? "Akış diyagramı" : title));
        WebView web = new WebView(this);
        web.setBackgroundColor(Ui.bg(this));
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setAllowFileAccess(false);
        s.setAllowContentAccess(false);
        s.setBuiltInZoomControls(false);
        web.addJavascriptInterface(new Object() {
            @JavascriptInterface public void open(int line) {
                runOnUiThread(() -> { setResult(RESULT_OK, new Intent().putExtra(RESULT_LINE, line)); finish(); });
            }
        }, "DM");
        root.addView(web, new LinearLayout.LayoutParams(-1, 0, 1));
        setContentView(root);

        String dot = getIntent().getStringExtra(EXTRA_DOT);
        if (dot == null) dot = "digraph G { a [label=\"boş\"]; }";
        String b64 = Base64.encodeToString(dot.getBytes(StandardCharsets.UTF_8), Base64.NO_WRAP);
        String mu = String.format("#%06x", Ui.mu(this) & 0xffffff), bg = String.format("#%06x", Ui.bg(this) & 0xffffff);
        String html = "<!doctype html><html><head><meta name=viewport content='width=device-width,initial-scale=1,maximum-scale=1'>"
                + "<style>html,body{margin:0;height:100%;background:" + bg + ";overflow:hidden;font-family:sans-serif}"
                + "#g{width:100%;height:100%}#g svg text{font-family:monospace!important}#g svg{width:100%;height:100%}.node{cursor:pointer}"
                + ".msg{color:" + mu + ";padding:20px;font-size:14px}"
                + ".hint{position:fixed;left:0;right:0;bottom:10px;text-align:center;color:" + mu + ";font-size:12px;pointer-events:none}</style>"
                + "<script src='https://appassets.local/flow/viz-standalone.js'></script>"
                + "<script src='https://appassets.local/flow/svg-pan-zoom.min.js'></script></head><body>"
                + "<div id=g><div class=msg>Çiziliyor…</div></div>"
                + "<div class=hint>İki parmakla yakınlaştır · düğüme dokun: satıra git</div>"
                + "<script>"
                + "var dot=decodeURIComponent(escape(atob('" + b64 + "')));"
                + "function fail(m){document.getElementById('g').innerHTML='<div class=msg>'+m+'</div>';}"
                + "if(typeof Viz==='undefined'){fail('Çizim kütüphanesi yüklenemedi');}else{"
                + "Viz.instance().then(function(viz){"
                + " var svg=viz.renderSVGElement(dot);var g=document.getElementById('g');g.innerHTML='';g.appendChild(svg);"
                + " svg.querySelectorAll('g.node').forEach(function(n){var t=n.querySelector('title');"
                + "  var m=t&&/^node_(\\d+)$/.exec(t.textContent);if(m){n.addEventListener('click',function(){DM.open(parseInt(m[1]));});}});"
                + " try{svgPanZoom(svg,{zoomEnabled:true,controlIconsEnabled:false,fit:true,center:true,minZoom:0.2,maxZoom:20});}catch(e){}"
                + "}).catch(function(e){fail('Çizim hatası: '+e.message);});}"
                + "</script></body></html>";

        // assets/flow içindeki betikleri https://appassets.local/flow/ adresinden ver (dosya erişimi kapalı kalır).
        web.setWebViewClient(new android.webkit.WebViewClient() {
            @Override public android.webkit.WebResourceResponse shouldInterceptRequest(WebView v, android.webkit.WebResourceRequest r) {
                android.net.Uri u = r.getUrl();
                if ("appassets.local".equals(u.getHost()) && u.getPath() != null && u.getPath().startsWith("/flow/")) {
                    try {
                        return new android.webkit.WebResourceResponse("application/javascript", "UTF-8",
                                getAssets().open(u.getPath().substring(1)));
                    } catch (Exception ignored) { }
                }
                return super.shouldInterceptRequest(v, r);
            }
        });
        web.loadDataWithBaseURL("https://appassets.local/", html, "text/html", "UTF-8", null);
    }
}
