package com.darkneslord.dmmanager;

import android.app.*;
import android.content.*;
import android.graphics.*;
import android.graphics.drawable.*;
import android.os.*;
import android.text.*;
import android.view.*;
import android.widget.*;
import java.io.File;
import java.util.*;
/** Sabit genişlikli metin ekranı: hex, karşılaştırma, analiz ve terminal. */
public class MonoActivity extends BaseActivity {
    /** Uzun metin Intent sınırına takılmasın diye buradan verilir. */
    static String pending = "";

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        String cwd = getIntent().getStringExtra("cwd");
        LinearLayout root = Ui.column(this);
        root.addView(header(getIntent().getStringExtra("title")));
        TextView out = Ui.text(this, cwd == null ? pending : cwd + " içinde sh. Her komut ayrı çalışır.\n", 11, Ui.tx(this));
        out.setTypeface(Typeface.MONOSPACE);
        out.setTextIsSelectable(true);
        Ui.pad(out, 8, 8, 8, 8);
        ScrollView sv = new ScrollView(this);
        HorizontalScrollView hs = new HorizontalScrollView(this);
        hs.addView(out);
        sv.addView(hs);
        root.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1));
        if (cwd != null) {
            EditText in = Ui.field(this, "", "$ komut");
            in.setTypeface(Typeface.MONOSPACE);
            in.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
            in.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_GO);
            in.setOnEditorActionListener((v, a, e) -> {
                String command = in.getText().toString().trim();
                if (command.isEmpty()) return true;
                in.setText("");
                Ui.task(this, () -> Engine.shell(getApplicationContext(), command, new File(cwd)), r -> {
                    if (r == null) return;
                    out.append("$ " + command + "\n" + r + "\n");
                    sv.post(() -> sv.fullScroll(View.FOCUS_DOWN));
                });
                return true;
            });
            root.addView(in);
        }
        setContentView(root);
    }
}
