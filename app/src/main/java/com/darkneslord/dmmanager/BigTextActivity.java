package com.darkneslord.dmmanager;

import android.os.Bundle;
import android.widget.LinearLayout;
import java.io.File;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

/** Büyük düz-metin dosyaları (m3u, liste, log…) için sanallaştırılmış hızlı görüntüleyici. */
public class BigTextActivity extends BaseActivity {
    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        String path = getIntent().getStringExtra("path");
        File file = new File(path);
        LinearLayout root = Ui.column(this);
        root.addView(header(file.getName()));
        BigText view = new BigText(this);
        root.addView(view, new LinearLayout.LayoutParams(-1, 0, 1));
        setContentView(root);
        Ui.task(this, () -> {
            try (InputStream in = Engine.open(file)) {
                byte[] d = Engine.readUpTo(in, 48 * 1024 * 1024); // 48 MB'ye kadar
                return new String(d, StandardCharsets.UTF_8);
            }
        }, s -> { if (s != null) view.setData(s); });
    }
}
