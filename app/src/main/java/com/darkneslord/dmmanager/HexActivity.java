package com.darkneslord.dmmanager;

import android.app.*;
import android.content.*;
import android.graphics.*;
import android.os.*;
import android.text.*;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** Gerçek hex editör: 16 bayt/satır, dokununca bayt seçilir ve alttaki kutudan değiştirilir. */
public class HexActivity extends BaseActivity {
    /** Bundan büyük dosyalar yalnız ilk bu kadar baytıyla, salt okunur açılır. */
    private static final int LIMIT = 8 * 1024 * 1024;

    private File file;
    private byte[] data = new byte[0], original = new byte[0];
    private boolean loaded, truncated, readOnly;
    private int selected = -1;

    private ListView list;
    private Adapter adapter;
    private TextView title, offsetLabel;
    private EditText valueBox;
    private ImageView saveButton;

    private final Paint offsetPaint = new Paint(Paint.ANTI_ALIAS_FLAG), hexPaint = new Paint(Paint.ANTI_ALIAS_FLAG),
            asciiPaint = new Paint(Paint.ANTI_ALIAS_FLAG), highlightPaint = new Paint();
    private float offsetWidth, cellWidth, asciiStart, asciiWidth, baseline;
    private int rowHeight;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        file = new File(getIntent().getStringExtra("path"));
        LinearLayout root = Ui.column(this);
        int on = Ui.onBar(this);
        LinearLayout h = Ui.row(this);
        h.setBackgroundColor(Ui.bar(this));
        button(h, R.drawable.i_left, "Geri", 56, this::onBackPressed);
        title = Ui.text(this, file.getName(), 17, on);
        title.setSingleLine(true);
        title.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        Ui.pad(title, 4, 0, 0, 0);
        h.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
        button(h, R.drawable.e_goto, "Git", 46, this::goTo);
        button(h, R.drawable.i_search, "Ara", 46, this::find);
        saveButton = button(h, R.drawable.e_save, "Kaydet", 46, this::save);
        button(h, R.drawable.i_more, "Seçenekler", 46, this::more);
        root.addView(h, -1, Ui.dp(this, 52));

        setupPaint();

        list = new ListView(this);
        list.setDivider(null);
        list.setFastScrollEnabled(true);
        root.addView(list, new LinearLayout.LayoutParams(-1, 0, 1));

        LinearLayout bottom = Ui.row(this);
        bottom.setBackgroundColor(Ui.card(this));
        bottom.setElevation(Ui.dp(this, 6));
        Ui.pad(bottom, 14, 8, 10, 8);
        offsetLabel = Ui.text(this, "Düzenlemek için bir bayta dokun", 13, Ui.mu(this));
        offsetLabel.setSingleLine(true);
        bottom.addView(offsetLabel, new LinearLayout.LayoutParams(0, -2, 1));
        valueBox = new EditText(this);
        valueBox.setHint("FF");
        valueBox.setSingleLine(true);
        valueBox.setGravity(Gravity.CENTER);
        valueBox.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS);
        valueBox.setFilters(new InputFilter[]{new InputFilter.LengthFilter(2), (s, start, end, dest, a, b) -> {
            for (int i = start; i < end; i++) if ("0123456789abcdefABCDEF".indexOf(s.charAt(i)) < 0) return "";
            return null;
        }});
        valueBox.setOnEditorActionListener((v, action, e) -> { apply(); return true; });
        bottom.addView(valueBox, Ui.dp(this, 56), -2);
        TextView apply = Ui.text(this, "Uygula", 14, Ui.accent(this));
        apply.setGravity(Gravity.CENTER);
        Ui.pad(apply, 14, 10, 4, 10);
        Ui.ripple(apply);
        apply.setOnClickListener(v -> apply());
        bottom.addView(apply);
        root.addView(bottom, -1, -2);

        setContentView(root);
        load();
    }

    private void setupPaint() {
        float size = Ui.dp(this, 13);
        for (Paint p : new Paint[]{offsetPaint, hexPaint, asciiPaint}) { p.setTypeface(Typeface.MONOSPACE); p.setTextSize(size); }
        offsetPaint.setColor(Ui.mu(this));
        hexPaint.setColor(Ui.tx(this));
        asciiPaint.setColor(Ui.tx(this));
        highlightPaint.setColor((Ui.accent(this) & 0xffffff) | 0x66000000);
        offsetWidth = offsetPaint.measureText("00000000") + Ui.dp(this, 14);
        cellWidth = hexPaint.measureText("FF ");
        asciiStart = offsetWidth + 16 * cellWidth + Ui.dp(this, 10);
        asciiWidth = asciiPaint.measureText("M");
        Paint.FontMetrics fm = hexPaint.getFontMetrics();
        rowHeight = Math.round((fm.descent - fm.ascent) * 1.7f);
        baseline = rowHeight / 2f - (fm.ascent + fm.descent) / 2f;
    }

    private ImageView button(LinearLayout h, int icon, String label, int width, Runnable run) {
        ImageView v = Ui.button(this, icon, Ui.onBar(this), label, run);
        Ui.pad(v, (width - 22) / 2, 15, (width - 22) / 2, 15);
        h.addView(v, Ui.dp(this, width), Ui.dp(this, 52));
        return v;
    }

    private boolean editable() { return !readOnly && (file.isFile() || Restricted.use(file)); }

    private void load() {
        Ui.task(this, () -> {
            try (InputStream in = Engine.open(file)) { return Engine.readUpTo(in, LIMIT + 1); }
        }, bytes -> {
            if (bytes == null) { finish(); return; }
            truncated = bytes.length > LIMIT;
            data = truncated ? Arrays.copyOf(bytes, LIMIT) : bytes;
            original = data.clone();
            loaded = true;
            adapter = new Adapter();
            list.setAdapter(adapter);
            refreshState();
            if (truncated) Ui.toast(this, "Dosya büyük; yalnız ilk 8 MB gösteriliyor (salt okunur)");
            else if (!editable()) Ui.toast(this, "Salt okunur");
        });
    }

    private boolean dirty() { return loaded && !Arrays.equals(original, data); }

    private void refreshState() {
        title.setText((dirty() ? "*" : "") + file.getName());
        saveButton.setAlpha(dirty() ? 1f : 0.4f);
    }

    private void select(int index) {
        if (!loaded || index < 0 || index >= data.length) return;
        selected = index;
        int row = index / 16;
        int first = list.getFirstVisiblePosition(), last = list.getLastVisiblePosition();
        if (row < first || row > last) list.setSelection(Math.max(0, row - 2));
        adapter.notifyDataSetChanged();
        offsetLabel.setText(String.format(Locale.US, "Konum: 0x%06X (%d)", index, index));
        valueBox.setText(String.format("%02X", data[index] & 0xff));
        if (editable()) { valueBox.requestFocus(); valueBox.selectAll(); }
    }

    private void apply() {
        if (selected < 0) return;
        if (!editable()) { Ui.toast(this, "Salt okunur"); return; }
        String s = valueBox.getText().toString().trim();
        if (s.isEmpty()) return;
        int v;
        try { v = Integer.parseInt(s, 16); } catch (NumberFormatException e) { Ui.toast(this, "Geçersiz değer"); return; }
        data[selected] = (byte) v;
        refreshState();
        if (selected + 1 < data.length) select(selected + 1);
        else adapter.notifyDataSetChanged();
    }

    private void save() {
        if (!dirty()) return;
        if (!editable()) { Ui.toast(this, "Salt okunur"); return; }
        Ui.task(this, () -> {
            Engine.writeBytes(file, data, Ui.prefs(this).getBoolean("backup", true));
            return true;
        }, ok -> {
            if (ok == null) return;
            original = data.clone();
            refreshState();
            Ui.toast(this, "Kaydedildi");
        });
    }

    private void goTo() {
        Ui.ask(this, "Git (onaltılık 0x.. ya da onluk)", selected < 0 ? "0" : String.valueOf(selected), v -> {
            v = v.trim();
            int at;
            try { at = v.toLowerCase(Locale.US).startsWith("0x") ? Integer.parseInt(v.substring(2), 16) : Integer.parseInt(v); }
            catch (NumberFormatException e) { Ui.toast(this, "Geçersiz konum"); return; }
            if (data.length == 0) return;
            select(Math.max(0, Math.min(data.length - 1, at)));
        });
    }

    private boolean findHex = true;

    private void find() {
        LinearLayout box = Ui.column(this);
        EditText q = Ui.field(this, "", findHex ? "Hex (ör. 4D 54)" : "Metin");
        LinearLayout modes = Ui.row(this);
        TextView hexMode = mode("Hex", true), textMode = mode("Metin", false);
        modes.addView(hexMode);
        modes.addView(textMode);
        box.addView(modes);
        box.addView(Ui.boxed(this, q));
        new AlertDialog.Builder(this).setTitle("Ara").setView(box)
                .setNegativeButton("İptal", null)
                .setPositiveButton("Ara", (d, w) -> search(q.getText().toString()))
                .show();
    }

    private TextView mode(String label, boolean hex) {
        TextView t = Ui.text(this, label, 14, findHex == hex ? Ui.accent(this) : Ui.mu(this));
        Ui.pad(t, 16, 10, 16, 10);
        Ui.ripple(t);
        t.setOnClickListener(v -> { findHex = hex; find(); });
        return t;
    }

    private void search(String q) {
        byte[] needle;
        if (findHex) {
            String clean = q.replaceAll("[^0-9a-fA-F]", "");
            if (clean.length() < 2) { Ui.toast(this, "En az 1 bayt gir"); return; }
            needle = new byte[clean.length() / 2];
            for (int i = 0; i < needle.length; i++) needle[i] = (byte) Integer.parseInt(clean.substring(i * 2, i * 2 + 2), 16);
        } else {
            if (q.isEmpty()) return;
            needle = q.getBytes(StandardCharsets.UTF_8);
        }
        int from = selected + 1;
        int at = indexOf(needle, from);
        if (at < 0 && from > 0) at = indexOf(needle, 0);
        if (at < 0) { Ui.toast(this, "Bulunamadı"); return; }
        select(at);
    }

    private int indexOf(byte[] needle, int from) {
        outer:
        for (int i = Math.max(0, from); i <= data.length - needle.length; i++) {
            for (int j = 0; j < needle.length; j++) if (data[i + j] != needle[j]) continue outer;
            return i;
        }
        return -1;
    }

    private void more() {
        List<String> labels = new ArrayList<>(Arrays.asList("Yeniden yükle", "Dışa aktar"));
        Ui.list(this, null, labels, i -> {
            if (i == 0) {
                if (dirty()) Ui.confirm(this, "Yeniden yükle", "Kaydedilmemiş değişiklikler silinecek.", "Yükle", () -> { selected = -1; load(); });
                else { selected = -1; load(); }
            } else {
                Ui.task(this, () -> {
                    File out = Engine.unique(file.getParentFile(), file.getName());
                    Engine.writeBytes(out, data, false);
                    return out;
                }, out -> { if (out != null) Ui.message(this, "Dışa verildi", out.getPath()); });
            }
        });
    }

    private final class Adapter extends BaseAdapter {
        @Override public int getCount() { return (data.length + 15) / 16; }
        @Override public Object getItem(int i) { return i; }
        @Override public long getItemId(int i) { return i; }
        @Override public View getView(int row, View convert, ViewGroup parent) {
            Row v = convert instanceof Row ? (Row) convert : new Row(HexActivity.this);
            v.row = row;
            v.invalidate();
            return v;
        }
    }

    private final class Row extends View {
        int row;
        Row(Context c) { super(c); }
        @Override protected void onMeasure(int w, int h) { setMeasuredDimension(MeasureSpec.getSize(w), rowHeight); }
        @Override protected void onDraw(Canvas c) {
            int base = row * 16;
            c.drawText(String.format(Locale.US, "%08X", base), 0, baseline, offsetPaint);
            for (int i = 0; i < 16 && base + i < data.length; i++) {
                int idx = base + i;
                float x = offsetWidth + i * cellWidth;
                float ax = asciiStart + i * asciiWidth;
                if (idx == selected) {
                    c.drawRect(x, 0, x + cellWidth - Ui.dp(getContext(), 2), rowHeight, highlightPaint);
                    c.drawRect(ax, 0, ax + asciiWidth, rowHeight, highlightPaint);
                }
                c.drawText(String.format(Locale.US, "%02X", data[idx] & 0xff), x, baseline, hexPaint);
                byte b = data[idx];
                char ch = b >= 32 && b < 127 ? (char) b : '.';
                c.drawText(String.valueOf(ch), ax, baseline, asciiPaint);
            }
        }
        @Override public boolean onTouchEvent(MotionEvent e) {
            if (e.getActionMasked() == MotionEvent.ACTION_UP) {
                float x = e.getX();
                int idx;
                if (x < offsetWidth) return false;
                if (x < asciiStart - Ui.dp(getContext(), 10)) idx = Math.min(15, (int) ((x - offsetWidth) / cellWidth));
                else idx = Math.min(15, Math.max(0, (int) ((x - asciiStart) / asciiWidth)));
                select(row * 16 + idx);
                return true;
            }
            return false;
        }
    }
}
