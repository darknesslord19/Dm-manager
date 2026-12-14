package com.darkneslord.dmmanager;

import android.app.Activity;
import android.app.AlertDialog;
import android.text.InputType;
import android.widget.*;
import java.util.function.Consumer;

/** Seçili metni bir sağlayıcıyla çevirir / şifreler / çözer. */
final class TranslateDialog {
    private TranslateDialog() { }

    static void show(Activity a, String text, Consumer<String> replace) {
        LinearLayout box = Ui.boxed(a);
        Translators.Picker picker = new Translators.Picker(a, box);
        EditText in = field(a, text), out = field(a, "");
        in.setHint("Metin");
        out.setHint("Sonuç");
        box.addView(in);
        box.addView(out);
        ScrollView scroll = new ScrollView(a);
        scroll.addView(box);
        AlertDialog d = new AlertDialog.Builder(a).setTitle("Çevir ya da dönüştür").setView(scroll)
                .setNeutralButton("Eklentiler", (x, w) -> a.startActivity(new android.content.Intent(a, PluginActivity.class)))
                .setNegativeButton("Değiştir", null)
                .setPositiveButton("Çevir", null)
                .create();
        d.show();
        Button change = d.getButton(AlertDialog.BUTTON_NEGATIVE), go = d.getButton(AlertDialog.BUTTON_POSITIVE);
        change.setEnabled(false);
        change.setOnClickListener(v -> {
            replace.accept(out.getText().toString());
            d.dismiss();
        });
        go.setOnClickListener(v -> {
            if (!picker.ready() || in.length() == 0) return;
            picker.remember();
            Translators.Translator t = picker.translator();
            String s = picker.source(), to = picker.target(), value = in.getText().toString();
            go.setEnabled(false);
            out.setText("…");
            new Thread(() -> {
                String result = null, error = null;
                try {
                    t.start();
                    result = t.translate(value, s, to);
                    t.finish();
                } catch (Exception | LinkageError e) {
                    error = Translators.error(e);
                }
                String r = result, m = error;
                a.runOnUiThread(() -> {
                    if (!d.isShowing()) return;
                    go.setEnabled(true);
                    out.setText(r == null ? "" : r);
                    change.setEnabled(r != null);
                    if (m != null) Ui.toast(a, m);
                });
            }).start();
        });
    }

    private static EditText field(Activity a, String value) {
        EditText e = Ui.field(a, value, null);
        e.setSingleLine(false);
        e.setMaxLines(5);
        e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        return e;
    }
}
