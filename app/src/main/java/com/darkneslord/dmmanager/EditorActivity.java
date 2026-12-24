package com.darkneslord.dmmanager;

import android.app.*;
import android.content.*;
import android.graphics.drawable.*;
import android.os.*;
import android.text.*;
import android.view.*;
import android.widget.*;
import java.io.File;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.*;

public class EditorActivity extends BaseActivity {
    static final int LIMIT = 512 * 1024;
    /** Renklendirme uygulanmayan düz-metin uzantıları (net ve hızlı açılır). */
    private static final java.util.Set<String> PLAIN_EXT = new java.util.HashSet<>(Arrays.asList(
            "txt", "text", "log", "m3u", "m3u8", "pls", "nfo", "list", "dict",
            "csv", "tsv", "srt", "vtt", "webvtt", "sub", "ass", "ssa", "cue", "lrc"));

    private static final class Change {
        int at;
        String before, after;
        long time;
    }

    private CodeView code;
    private FindBar finder;
    private TextView name, position;
    private ImageView undoButton, redoButton, saveButton;
    private LinearLayout root;
    private PopupWindow popup;
    private boolean markup;
    private File file;
    /** Doluysa dosya bir APK'nın manifest/res XML metnidir; kaydetme yeni APK üretir. */
    private String apk;
    /** apk ile birlikte: düzenlenen girdi (varsayılan AndroidManifest.xml). */
    private String entry;
    /** Doluysa dosya açık DEX oturumundaki bir sınıfın smali metnidir. */
    private String dexType;
    private String saved = "";
    /** forced: dosya yazılamaz; readOnly: kullanıcı menüden de açabilir. */
    private boolean loaded, replaying, forced, readOnly;
    private final ArrayDeque<Change> undo = new ArrayDeque<>(), redo = new ArrayDeque<>();
    /** Atlamalardan önceki ve sonraki imleç konumları. */
    private final ArrayDeque<Integer> back = new ArrayDeque<>(), forward = new ArrayDeque<>();

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        file = new File(getIntent().getStringExtra("path"));
        apk = getIntent().getStringExtra("apk");
        entry = getIntent().getStringExtra("entry");
        if (entry == null) entry = "AndroidManifest.xml";
        dexType = getIntent().getStringExtra("dexType");
        root = Ui.column(this);
        int on = Ui.onBar(this);
        LinearLayout h = Ui.row(this);
        h.setBackgroundColor(Ui.bar(this));
        button(h, R.drawable.i_menu, "Menü", 54, this::drawer);
        h.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1));
        button(h, dexType != null || file.getName().endsWith(".smali") ? R.drawable.e_compass : R.drawable.e_pin, "Gezgin", 46, this::navigate);
        if (file.getName().toLowerCase(Locale.ROOT).matches(".*\\.(html?|xhtml|svg)")) button(h, R.drawable.i_globe, "Çalıştır", 46, this::preview);
        undoButton = button(h, R.drawable.i_undo, "Geri al", 46, () -> replay(undo, redo, true));
        redoButton = button(h, R.drawable.i_redo, "Yinele", 46, () -> replay(redo, undo, false));
        saveButton = button(h, R.drawable.e_save, "Kaydet", 46, () -> save(null));
        button(h, R.drawable.e_pencil, "Düzenle", 46, this::lineTools);
        button(h, R.drawable.i_more, "Seçenekler", 46, this::more);
        root.addView(h, -1, Ui.dp(this, 52));
        View divider = new View(this);
        divider.setBackgroundColor(0x33ffffff);
        root.addView(divider, -1, 1);
        LinearLayout info = Ui.row(this);
        info.setBackgroundColor(Ui.bar(this));
        Ui.pad(info, 14, 0, 14, 0);
        name = Ui.text(this, "", 12, on);
        name.setSingleLine(true);
        position = Ui.text(this, "1:1", 12, on);
        position.setOnClickListener(v -> Ui.message(this, "Dosya", title() + "\n" + code.lineOf(code.length()) + " satır, " + code.length() + " karakter\nUTF-8"));
        info.addView(name, new LinearLayout.LayoutParams(0, -2, 1));
        info.addView(position);
        root.addView(info, -1, Ui.dp(this, 20));
        code = new CodeView(this) {
            @Override protected void onSelectionChanged(int a, int b) {
                super.onSelectionChanged(a, b);
                cursor();
                if (loaded) updateSuggestions();
            }
        };
        root.addView(code, new LinearLayout.LayoutParams(-1, 0, 1));
        // Seçim çubuğuna "Çevir"; smali'de MT'deki gibi "Takip" (») — sınıf/metot/alan/etiket tanımına git.
        code.setCustomSelectionActionModeCallback(new ActionMode.Callback() {
            @Override public boolean onCreateActionMode(ActionMode mode, Menu menu) {
                if (code.smali) {
                    // MT'deki gibi yalnızca » işareti. (Sistem seçim çubuğu özel simge çizmiyor; başlık olarak » yazılır.)
                    android.text.SpannableString t = new android.text.SpannableString("»");
                    t.setSpan(new android.text.style.RelativeSizeSpan(1.6f), 0, 1, 0);
                    t.setSpan(new android.text.style.StyleSpan(android.graphics.Typeface.BOLD), 0, 1, 0);
                    MenuItem f = menu.add(0, 2, 0, t).setIcon(Ui.icon(EditorActivity.this, R.drawable.e_follow, Ui.tx(EditorActivity.this)));
                    f.setShowAsAction(MenuItem.SHOW_AS_ACTION_ALWAYS);
                    if (android.os.Build.VERSION.SDK_INT >= 26) { f.setContentDescription("Takip"); f.setTooltipText("Takip"); }
                }
                menu.add(0, 1, 0, "Çevir").setShowAsAction(MenuItem.SHOW_AS_ACTION_IF_ROOM);
                return true;
            }
            @Override public boolean onPrepareActionMode(ActionMode mode, Menu menu) { return false; }
            @Override public boolean onActionItemClicked(ActionMode mode, MenuItem item) {
                if (item.getItemId() == 2) { follow(); mode.finish(); return true; }
                if (item.getItemId() != 1) return false;
                translate();
                mode.finish();
                return true;
            }
            @Override public void onDestroyActionMode(ActionMode mode) { }
        });
        root.addView(suggestBar(), -1, Ui.dp(this, 36));
        barHolder = new FrameLayout(this);
        root.addView(barHolder, -1, -2);
        fillBar();
        finder = new FindBar(this, new FindBar.Host() {
            @Override public CharSequence text() { return code.getText(); }
            @Override public int selectionStart() { return Math.max(0, Math.min(code.getSelectionStart(), code.getSelectionEnd())); }
            @Override public int selectionEnd() { return Math.max(0, Math.max(code.getSelectionStart(), code.getSelectionEnd())); }
            @Override public void select(int from, int to) { jump(from, to); }
            @Override public boolean editable() { return EditorActivity.this.editable(); }
            @Override public void replace(int from, int to, String with) { code.getText().replace(from, to, with); }
        });
        root.addView(finder, -1, -2);
        setContentView(root);
        code.smali = dexType != null || file.getName().endsWith(".smali");
        markup = !code.smali && (apk != null || file.getName().toLowerCase(Locale.ROOT).matches(".*\\.(xml|html?|svg)"));
        code.markup = markup;
        code.plain = !code.smali && !markup && PLAIN_EXT.contains(Pane.ext(file.getName()));
        code.setTextSize(Ui.prefs(this).getInt("edfont", 15));
        code.wrap(Ui.prefs(this).getBoolean("edwrap", true));
        code.addTextChangedListener(new TextWatcher() {
            private String before;
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) { before = s.subSequence(start, start + count).toString(); }
            @Override public void onTextChanged(CharSequence s, int start, int b, int count) {
                if (!loaded || replaying) return;
                Change c = new Change();
                c.at = start;
                c.before = before;
                c.after = s.subSequence(start, start + count).toString();
                c.time = SystemClock.uptimeMillis();
                if (c.before.equals(c.after)) return;
                undo.push(c);
                if (undo.size() > 300) undo.removeLast();
                redo.clear();
            }
            @Override public void afterTextChanged(Editable e) {
                if (!loaded) return;
                code.changed();
                refreshState();
                if (markup && !autoClosing) {
                    int pos = code.getSelectionStart();
                    if (pos == code.getSelectionEnd() && pos > 0 && code.getText().charAt(pos - 1) == '>' && autoCloseEnabled()) maybeAutoClose(pos);
                }
                updateSuggestions();
            }
        });
        refreshState();
        load();
    }

    private ImageView button(LinearLayout h, int icon, String label, int width, Runnable run) {
        ImageView v = Ui.button(this, icon, Ui.onBar(this), label, run);
        Ui.pad(v, (width - 22) / 2, 15, (width - 22) / 2, 15);
        h.addView(v, Ui.dp(this, width), Ui.dp(this, 52));
        return v;
    }

    // ---- İşlev çubuğu (MT uyumlu; Tercihler › Araçlar ve hareketler) ----

    private FrameLayout barHolder;
    private String barShown;

    private void fillBar() {
        String now = Ui.prefs(this).getString("fbGroups", "") + Ui.prefs(this).getInt("fbCur", 0) + FuncBar.enabled(this);
        if (now.equals(barShown)) return;
        barShown = now;
        barHolder.removeAllViews();
        barHolder.setVisibility(FuncBar.enabled(this) ? View.VISIBLE : View.GONE);
        if (!FuncBar.enabled(this)) return;
        barHolder.addView(new FuncBarView(this, new FuncBarView.Host() {
            @Override public void action(org.json.JSONObject item, boolean longPress) { barAction(item, longPress); }
            @Override public void edit() { startActivity(new Intent(EditorActivity.this, FuncBarActivity.class)); }
        }), -1, -2);
    }

    @Override protected void onResume() {
        super.onResume();
        if (barHolder != null) fillBar();
    }

    private void barAction(org.json.JSONObject o, boolean longPress) {
        int op = longPress ? o.optInt("g") : o.optInt("a");
        if (op == FuncBar.REPEAT) { longPress = false; op = o.optInt("a"); }
        String text = longPress ? o.optString("h", "") : o.optString("c", "");
        org.json.JSONObject f = longPress ? o.optJSONObject("i") : o.optJSONObject("f");
        runBar(op, text, f);
    }

    private void runBar(int op, String text, org.json.JSONObject f) {
        if (!loaded) return;
        Editable t = code.getText();
        int a = Math.max(0, Math.min(code.getSelectionStart(), code.getSelectionEnd()));
        int b = Math.max(0, Math.max(code.getSelectionStart(), code.getSelectionEnd()));
        int ls = code.lineStart(code.lineOf(a)), le = ls;
        while (le < t.length() && t.charAt(le) != '\n') le++;
        switch (op) {
            case FuncBar.TEXT: barText(text, a, b); break;
            case FuncBar.REPLACE: barReplace(f, a, b, ls, le); break;
            case FuncBar.DELETE_LINE: tool(2); break;
            case 100: if (b > a) Dialogs.copy(this, "Metin", t.subSequence(a, b)); break;
            case 101: if (b > a && editable()) { Dialogs.copy(this, "Metin", t.subSequence(a, b)); t.delete(a, b); } break;
            case 102: {
                ClipData c = getSystemService(android.content.ClipboardManager.class).getPrimaryClip();
                if (c != null && c.getItemCount() > 0) insert(c.getItemAt(0).coerceToText(this).toString());
                break;
            }
            case 129: code.selectAll(); break;
            case 103: tool(0); break;
            case 104: tool(1); break;
            case 105: tool(3); break;
            case 106: tool(4); break;
            case 107: tool(5); break;
            case 108: tool(6); break;
            case 109: tool(7); break;
            case 110: if (b > a) tool(8); else insert("    "); break;
            case 111: tool(9); break;
            case 112: tool(10); break;
            case 113: tool(11); break;
            case 114: find(); break;
            case 130: undoButton.performClick(); break;
            case 131: redoButton.performClick(); break;
            case 115: history(back, forward); break;
            case 116: history(forward, back); break;
            case 132: Ui.ask(this, "Satıra atla", "1", this::toLine); break;
            case 118: { int x = ls; while (x < le && (t.charAt(x) == ' ' || t.charAt(x) == '\t')) x++; code.setSelection(a == x ? ls : x); break; }
            case 119: code.setSelection(le); break;
            case 120: code.setSelection(0); break;
            case 121: code.setSelection(t.length()); break;
            case 122: code.setSelection(Math.max(0, a - 1)); break;
            case 123: code.setSelection(Math.min(t.length(), b + 1)); break;
            case 124: case 125: {
                int line = code.lineOf(a) + (op == 124 ? -1 : 1);
                if (line < 1 || line > code.lineOf(t.length())) break;
                int s = code.lineStart(line), e = s;
                while (e < t.length() && t.charAt(e) != '\n') e++;
                code.setSelection(Math.min(e, s + (a - ls)));
                break;
            }
            case 126: { int m = bracket(t, a); if (m >= 0) code.setSelection(m); else Ui.toast(this, "Eşleşen parantez yok"); break; }
            case 127: selectInside(t, a); break;
            case 117: startActivity(new Intent(this, PrefsActivity.class)); break;
            case 128: startActivity(new Intent(this, FuncBarActivity.class)); break;
            default: Ui.toast(this, FuncBar.name(op) + " desteklenmiyor"); break;
        }
    }

    /** $$ → $, $S/$E seçim sınırları, $T seçili metin. */
    private void barText(String raw, int a, int b) {
        if (!editable()) return;
        Editable t = code.getText();
        String selected = t.subSequence(a, b).toString();
        StringBuilder out = new StringBuilder();
        int selS = -1, selE = -1;
        for (int i = 0; i < raw.length(); i++) {
            char ch = raw.charAt(i);
            if (ch == '$' && i + 1 < raw.length()) {
                char n = raw.charAt(i + 1);
                if (n == '$') { out.append('$'); i++; continue; }
                if (n == 'S') { selS = out.length(); i++; continue; }
                if (n == 'E') { selE = out.length(); i++; continue; }
                if (n == 'T') { out.append(selected); i++; continue; }
            }
            out.append(ch);
        }
        t.replace(a, b, out);
        if (selS >= 0 || selE >= 0) {
            int s = a + (selS >= 0 ? selS : selE), e = a + (selE >= 0 ? selE : selS);
            code.setSelection(Math.min(s, e), Math.max(s, e));
        }
    }

    /** Seçim varsa seçimde, yoksa imlecin satırında bul ve değiştir (MT işlev çubuğu bul-değiştir). */
    private void barReplace(org.json.JSONObject f, int a, int b, int ls, int le) {
        if (f == null || !editable()) return;
        Editable t = code.getText();
        int from = b > a ? a : ls, to = b > a ? b : le;
        String find = f.optString("a"), with = f.optString("b");
        boolean regex = f.optInt("d", 1) == 1;
        try {
            java.util.regex.Pattern p = java.util.regex.Pattern.compile(regex ? find : java.util.regex.Pattern.quote(find),
                    f.optBoolean("c", false) ? java.util.regex.Pattern.CASE_INSENSITIVE | java.util.regex.Pattern.UNICODE_CASE : 0);
            String repl = regex ? with.replace("\\n", "\n").replace("\\t", "\t") : java.util.regex.Matcher.quoteReplacement(with);
            String part = t.subSequence(from, to).toString();
            java.util.regex.Matcher m = p.matcher(part);
            if (!m.find()) { Ui.toast(this, "Eşleşme yok"); return; }
            String done = m.replaceAll(repl);
            t.replace(from, to, done);
            if (b > a) code.setSelection(from, from + done.length());
        } catch (Exception e) {
            Ui.message(this, "Bul ve değiştir", Ui.error(e));
        }
    }

    private static int bracket(CharSequence t, int at) {
        String open = "([{", close = ")]}";
        for (int pos : new int[]{at, at - 1}) {
            if (pos < 0 || pos >= t.length()) continue;
            char c = t.charAt(pos);
            int o = open.indexOf(c), cl = close.indexOf(c);
            if (o < 0 && cl < 0) continue;
            int dir = o >= 0 ? 1 : -1, depth = 0;
            char me = c, other = o >= 0 ? close.charAt(o) : open.charAt(cl);
            for (int i = pos; i >= 0 && i < t.length(); i += dir) {
                if (t.charAt(i) == me) depth++;
                else if (t.charAt(i) == other && --depth == 0) return i;
            }
        }
        return -1;
    }

    private void selectInside(CharSequence t, int at) {
        String open = "([{\"", close = ")]}\"";
        for (int i = at - 1, depth = 0; i >= 0; i--) {
            char c = t.charAt(i);
            if (close.indexOf(c) >= 0 && c != '"') depth++;
            else if (open.indexOf(c) >= 0) {
                if (depth > 0 && c != '"') { depth--; continue; }
                int m = c == '"' ? t.toString().indexOf('"', at) : bracket(t, i);
                if (m >= at) { code.setSelection(i + 1, m); return; }
            }
        }
        Ui.toast(this, "Parantez bulunamadı");
    }

    private void insert(String s) {
        if (!editable()) return;
        int a = Math.max(0, code.getSelectionStart()), b = Math.max(0, code.getSelectionEnd());
        code.getText().replace(Math.min(a, b), Math.max(a, b), s);
    }

    // ---- XML otomatik tamamlama ----

    private HorizontalScrollView suggestBar;
    private LinearLayout suggestRow;
    /** Programatik ekleme sırasında geri çağrıların yeniden tetiklenmesini önler. */
    private boolean autoClosing;

    private View suggestBar() {
        suggestBar = new HorizontalScrollView(this);
        suggestBar.setHorizontalScrollBarEnabled(false);
        suggestBar.setBackgroundColor(Ui.dark(this) ? 0xff252525 : 0xffffffff);
        suggestRow = Ui.row(this);
        suggestBar.addView(suggestRow, -2, -1);
        suggestBar.setVisibility(View.GONE);
        return suggestBar;
    }

    private boolean autoCloseEnabled() { return !forced && !readOnly && Ui.prefs(this).getBoolean("autocomplete", true); }

    /** Bir etiket ">" ile kapanınca, kendiliğinden kapanmıyorsa karşılığını ekler. */
    private void maybeAutoClose(int pos) {
        String text = code.getText().toString();
        int lt = text.lastIndexOf('<', pos - 2);
        if (lt < 0) return;
        String tag = text.substring(lt, pos);
        if (tag.startsWith("</") || tag.endsWith("/>") || tag.startsWith("<!") || tag.startsWith("<?")) return;
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("^<([\\w:.\\-]+)").matcher(tag);
        if (!m.find()) return;
        String name = m.group(1);
        String after = text.substring(pos, Math.min(text.length(), pos + name.length() + 3));
        if (after.equals("</" + name + ">")) return;
        autoClosing = true;
        code.getText().insert(pos, "</" + name + ">");
        code.setSelection(pos);
        autoClosing = false;
    }

    private static boolean nameChar(char c) { return Character.isLetterOrDigit(c) || c == ':' || c == '-' || c == '_' || c == '.'; }

    /** İmlecin bir etiketin içinde (ad ya da öznitelik bölgesinde) olup olmadığı. */
    private boolean insideTag(String text, int at) {
        int lt = text.lastIndexOf('<', at - 1), gt = text.lastIndexOf('>', at - 1);
        return lt > gt;
    }

    /** Dosyadaki mevcut etiket ve öznitelik adlarından öneri listesi çıkarır. */
    private void updateSuggestions() {
        if (suggestBar == null || !loaded || !markup || autoClosing || !autoCloseEnabled() || code.length() > 300000) {
            if (suggestBar != null) suggestBar.setVisibility(View.GONE);
            return;
        }
        int pos = code.getSelectionStart();
        if (pos != code.getSelectionEnd() || pos <= 0) { suggestBar.setVisibility(View.GONE); return; }
        String text = code.getText().toString();
        int tokenStart = pos;
        while (tokenStart > 0 && nameChar(text.charAt(tokenStart - 1))) tokenStart--;
        String token = text.substring(tokenStart, pos);
        char before = tokenStart > 0 ? text.charAt(tokenStart - 1) : ' ';
        List<String> candidates;
        boolean attribute;
        if (token.isEmpty()) { suggestBar.setVisibility(View.GONE); return; }
        if (before == '<') { candidates = names("</?([\\w:.\\-]+)", text); attribute = false; }
        else if ((before == ' ' || before == '\n' || before == '\t') && insideTag(text, tokenStart)) { candidates = names("([\\w:.\\-]+)=\"", text); attribute = true; }
        else { suggestBar.setVisibility(View.GONE); return; }
        List<String> shown = new ArrayList<>();
        for (String c : candidates) if (c.startsWith(token) && !c.equals(token) && !shown.contains(c)) shown.add(c);
        if (shown.isEmpty()) { suggestBar.setVisibility(View.GONE); return; }
        fillSuggestions(shown, tokenStart, pos, attribute);
    }

    private List<String> names(String regex, String text) {
        LinkedHashSet<String> set = new LinkedHashSet<>();
        java.util.regex.Matcher m = java.util.regex.Pattern.compile(regex).matcher(text);
        while (m.find()) set.add(m.group(1));
        return new ArrayList<>(set);
    }

    private void fillSuggestions(List<String> items, int from, int to, boolean attribute) {
        suggestRow.removeAllViews();
        for (String s : items.subList(0, Math.min(items.size(), 20))) {
            TextView t = Ui.text(this, s, 14, Ui.tx(this));
            t.setGravity(Gravity.CENTER);
            Ui.pad(t, 14, 0, 14, 0);
            Ui.ripple(t);
            t.setOnClickListener(v -> applySuggestion(s, from, to, attribute));
            suggestRow.addView(t, -2, -1);
        }
        suggestBar.setVisibility(View.VISIBLE);
    }

    private void applySuggestion(String s, int from, int to, boolean attribute) {
        autoClosing = true;
        String insert = attribute ? s + "=\"\"" : s;
        code.getText().replace(from, to, insert);
        code.setSelection(attribute ? from + s.length() + 2 : from + insert.length());
        autoClosing = false;
        suggestBar.setVisibility(View.GONE);
    }

    private boolean editable() {
        if (!loaded) return false;
        if (forced || readOnly) { Ui.toast(this, "Salt okunur"); return false; }
        return true;
    }

    private void lock() {
        boolean on = forced || readOnly;
        code.setFilters(on ? new InputFilter[]{(s, start, end, dest, from, to) -> dest.subSequence(from, to)} : new InputFilter[0]);
        code.setShowSoftInputOnFocus(!on);
    }

    private String title() {
        if (dexType == null) return file.getName();
        String full = dexType.substring(1, dexType.length() - 1);
        return full.substring(full.lastIndexOf('/') + 1);
    }

    private void load() {
        Ui.task(this, () -> {
            try (InputStream in = Engine.open(file)) {
                byte[] d = Engine.readUpTo(in, 16 * LIMIT + 1);
                if (d.length > 16 * LIMIT) throw new java.io.IOException("Dosya düzenlemek için çok büyük");
                String s = new String(d, StandardCharsets.UTF_8);
                // UTF-8 olmayan dosya kaydedilirse bozulur; büyük dosyalar da salt okunur açılır.
                forced = !file.isFile() || !Arrays.equals(s.getBytes(StandardCharsets.UTF_8), d) || d.length > 4 * LIMIT;
                return apk != null ? describe(Format.xml(s)) : s;
            }
        }, s -> {
            if (s == null) { finish(); return; }
            loaded = false;
            code.setFilters(new InputFilter[0]);
            undo.clear();
            redo.clear();
            back.clear();
            forward.clear();
            saved = s;
            code.setText(s);
            code.changed();
            code.setSelection(0);
            code.scrollTo(0, 0);
            loaded = true;
            lock();
            refreshState();
            int line = getIntent().getIntExtra("line", 0);
            if (line > 0) {
                getIntent().removeExtra("line");
                code.post(() -> toLine(String.valueOf(line)));
            }
            if (forced) Ui.toast(this, "Salt okunur");
        });
    }

    private boolean dirty() { return loaded && !saved.contentEquals(code.getText()); }

    private void refreshState() {
        boolean d = dirty();
        name.setText((d ? "*" : "") + title());
        undoButton.setAlpha(undo.isEmpty() ? 0.4f : 1f);
        redoButton.setAlpha(redo.isEmpty() ? 0.4f : 1f);
        saveButton.setAlpha(d ? 1f : 0.4f);
    }

    private void cursor() {
        if (position == null || code == null) return;
        int at = Math.max(0, code.getSelectionStart()), line = code.lineOf(at);
        int selected = Math.abs(code.getSelectionEnd() - code.getSelectionStart());
        String here = line + ":" + (at - code.lineStart(line) + 1) + (selected > 0 ? " (" + selected + ")" : "");
        if (dexType == null) { position.setText(here + (apk != null ? "   AXML" : "   UTF-8")); return; }
        int[] m = code.method(at);
        String context = title();
        if (m != null) {
            int from = code.lineStart(m[0]);
            String head = code.getText().toString().substring(from);
            head = head.substring(0, Math.max(0, head.indexOf('(')));
            context = "[" + m[0] + " - " + m[1] + "] : " + head.substring(head.lastIndexOf(' ') + 1) + "()";
        }
        code.marked = m == null ? 0 : m[0];
        position.setText(here + "  |  " + context);
    }

    private void replay(ArrayDeque<Change> from, ArrayDeque<Change> to, boolean backwards) {
        if (from.isEmpty() || !editable()) return;
        Change c = from.pop();
        to.push(c);
        replaying = true;
        String old = backwards ? c.after : c.before, now = backwards ? c.before : c.after;
        code.getText().replace(c.at, c.at + old.length(), now);
        code.setSelection(c.at + now.length());
        replaying = false;
        refreshState();
    }

    private void save(Runnable after) {
        if (!editable()) return;
        if (apk != null) { build(); return; }
        if (dexType != null) { compile(after); return; }
        try {
            String text = code.getText().toString();
            Engine.write(file, text, Ui.prefs(this).getBoolean("backup", true) && !file.getName().endsWith(".bak"));
            saved = text;
            refreshState();
            Ui.toast(this, "Kaydedildi");
            if (after != null) after.run();
        } catch (Exception e) {
            Ui.toast(this, Ui.error(e));
        }
    }

    private void compile(Runnable after) {
        DexEdit dex = DexEdit.current;
        if (dex == null) { Ui.toast(this, "DEX oturumu kapandı, sınıfı yeniden aç"); return; }
        String text = code.getText().toString();
        Ui.task(this, () -> {
            try {
                dex.compile(dexType, text, getCacheDir());
                return "";
            } catch (Exception x) {
                return Ui.error(x);
            }
        }, error -> {
            if (error == null) return;
            if (!error.isEmpty()) { Ui.message(this, "Derlenemedi", error); return; }
            saved = text;
            refreshState();
            Ui.toast(this, "Derlendi. APK için sınıf listesinde Kaydet'e bas.");
            if (after != null) after.run();
        });
    }

    private void build() {
        String text = code.getText().toString();
        File source = new File(apk);
        boolean manifest = entry.equals("AndroidManifest.xml");
        Ui.task(this, () -> {
            // İkili XML yorum tutmaz; izin açıklamaları yalnız ekranda görünür.
            String clean = text.replaceAll("(?s)<!--.*?-->", "");
            String before = Yama.enabled(this) ? ApkEdit.xml(source, entry) : null;
            File done = ApkEdit.inPlace(source, tmp -> {
                if (manifest) ApkEdit.saveManifest(source, clean, tmp);
                else ApkEdit.saveXml(source, entry, clean, tmp);
            });
            if (before != null) try { Yama.record(this, done, manifest ? "manifest" : "xml", "", entry, before, ApkEdit.xml(done, entry)); } catch (Exception ignored) { }
            return done;
        }, out -> {
            if (out == null) return;
            saved = text;
            apk = out.getPath();
            refreshState();
            SignDialog.offer(this, out);
        });
    }

    /** Orijinaldeki gibi izinlerin üstüne telefonun dilinde açıklama yorumu ekler. */
    private String describe(String xml) {
        StringBuilder out = new StringBuilder();
        java.util.regex.Pattern name = java.util.regex.Pattern.compile("android:name=\"([^\"]+)\"");
        String[] lines = xml.split("\n", -1);
        for (int i = 0; i < lines.length; i++) {
            String s = lines[i].trim();
            if (s.startsWith("<uses-permission")) {
                try {
                    // Ad, etiketle aynı satırda ya da hemen altında olur.
                    java.util.regex.Matcher m = name.matcher(lines[i]);
                    for (int j = i + 1; !m.find(); j++) m = name.matcher(lines[j]);
                    String found = m.group(1);
                    CharSequence label = getPackageManager().getPermissionInfo(found, 0).loadLabel(getPackageManager());
                    if (!label.toString().equals(found))
                        out.append(lines[i], 0, lines[i].indexOf('<')).append("<!-- ").append(label.toString().replace("--", "- ")).append(" -->\n");
                } catch (Exception ignored) { }
            }
            out.append(lines[i]);
            if (i + 1 < lines.length) out.append('\n');
        }
        return out.toString();
    }

    // ---- atlama ----

    private void jump(int from, int to) {
        back.push(Math.max(0, code.getSelectionStart()));
        forward.clear();
        show(from, to);
    }

    private void show(int from, int to) {
        code.requestFocus();
        code.setSelection(Math.min(from, code.length()), Math.min(to, code.length()));
        code.post(() -> code.bringPointIntoView(Math.min(from, code.length())));
    }

    private void history(ArrayDeque<Integer> from, ArrayDeque<Integer> to) {
        if (from.isEmpty()) return;
        to.push(Math.max(0, code.getSelectionStart()));
        int at = from.pop();
        show(at, at);
    }

    // ---- Takip: seçili referansın tanımına git (MT Dex Editör plus » düğmesi) ----

    /** Lpaket/Sinif;  Lpaket/Sinif;->ad(args)dönüş  Lpaket/Sinif;->ad:Tür  ve  :cond_0 gibi etiketler. */
    private static final java.util.regex.Pattern REF = java.util.regex.Pattern.compile(
            "(L[^;\\s,(){}\\[]+;)(?:->([^\\s,(){}:]+)(\\([^)]*\\)\\S*|:\\S+))?|(:[A-Za-z_][\\w$]*)");

    private void follow() {
        if (!loaded) return;
        String text = code.getText().toString();
        int a = Math.max(0, Math.min(code.getSelectionStart(), code.getSelectionEnd()));
        int line = code.lineOf(a), ls = code.lineStart(line);
        int le = text.indexOf('\n', ls);
        if (le < 0) le = text.length();
        java.util.regex.Matcher m = REF.matcher(text.substring(ls, le));
        int rel = a - ls;
        while (m.find()) {
            if (rel < m.start() || rel > m.end()) continue;
            if (m.group(4) != null) { followLabel(m.group(4), a); return; }
            String type = m.group(1), member = m.group(2) == null ? null : m.group(2) + m.group(3);
            followType(type, member);
            return;
        }
        Ui.toast(this, "Seçili yerde takip edilecek bir sınıf, metot, alan ya da etiket yok");
    }

    /** :cond_0 → metodun içinde ":cond_0" satırına (tanımdaysan ilk kullanımına). */
    private void followLabel(String label, int at) {
        String text = code.getText().toString();
        int[] m = code.method(at);
        int from = m == null ? 0 : code.lineStart(m[0]);
        int to = m == null ? text.length() : Math.min(text.length(), code.lineStart(m[1] + 1));
        String body = text.substring(from, to);
        java.util.regex.Matcher def = java.util.regex.Pattern.compile("(?m)^\\s*" + java.util.regex.Pattern.quote(label) + "\\s*$").matcher(body);
        int here = code.lineStart(code.lineOf(at));
        if (def.find()) {
            int target = from + def.start() + (def.group().length() - def.group().replaceFirst("^\\s*", "").length());
            if (code.lineStart(code.lineOf(target)) != here) { jump(target, target + label.length()); return; }
            // tanım satırındayız: ilk kullanımına git
            java.util.regex.Matcher use = java.util.regex.Pattern.compile(java.util.regex.Pattern.quote(label) + "(?![\\w$])").matcher(body);
            while (use.find()) {
                int u = from + use.start();
                if (code.lineStart(code.lineOf(u)) != here) { jump(u, u + label.length()); return; }
            }
        }
        Ui.toast(this, label + " bu metotta bulunamadı");
    }

    private void followType(String type, String member) {
        if (type.equals(dexType)) {
            int at = memberLine(code.getText().toString(), member);
            if (at >= 0) jump(at, at); else if (member != null) Ui.toast(this, "Bu sınıfta tanımlı değil: " + member);
            return;
        }
        DexEdit dex = DexEdit.current;
        if (dex == null || !dex.where.containsKey(type)) {
            String dotted = type.substring(1, type.length() - 1).replace('/', '.');
            Ui.message(this, "Hata", "Sınıf bulunamadı: " + dotted);
            return;
        }
        Ui.task(this, () -> {
            String smali = dex.smali(type);
            File dir = new File(getCacheDir(), "smali");
            dir.mkdirs();
            String full = type.substring(1, type.length() - 1);
            File out = new File(dir, full.substring(full.lastIndexOf('/') + 1) + ".smali");
            Engine.write(out, smali, false);
            int at = memberLine(smali, member);
            int lineNo = at < 0 ? 0 : smali.substring(0, at).split("\n", -1).length;
            return new Object[]{out, lineNo};
        }, r -> {
            if (r == null) return;
            dex.opened.remove(type);
            dex.opened.add(type);
            startActivity(new Intent(this, EditorActivity.class).putExtra("path", ((File) r[0]).getPath())
                    .putExtra("dexType", type).putExtra("line", (int) r[1]));
        });
    }

    /** .method/.field tanımının karakter konumu; bulunamazsa -1. */
    private static int memberLine(String smali, String member) {
        if (member == null) return -1;
        boolean method = member.contains("(");
        String key = method ? " " + member : " " + member.substring(0, member.indexOf(':')) + member.substring(member.indexOf(':'));
        int pos = 0;
        for (String l : smali.split("\n", -1)) {
            String t = l.trim();
            if ((method && t.startsWith(".method ") && (t + "\n").contains(key + "\n"))
                    || (!method && t.startsWith(".field ") && (t.contains(key + " ") || t.endsWith(key)))) return pos;
            pos += l.length() + 1;
        }
        return -1;
    }

    private void toLine(String v) {
        int n;
        try { n = Integer.parseInt(v); } catch (NumberFormatException e) { return; }
        int at = code.lineStart(n);
        jump(at, at);
    }

    /** Pusula: sınıftaki alan ve metotlara atlar; diğer dosyalarda satır sorar. */
    private void navigate() {
        if (!loaded) return;
        if (!code.smali) {
            if (!markup) { Ui.ask(this, "Satıra atla", "1", this::toLine); return; }
            String[] rows = code.getText().toString().split("\n");
            List<String> names = new ArrayList<>();
            List<Integer> where = new ArrayList<>();
            java.util.regex.Pattern tag = java.util.regex.Pattern.compile("^\\s*<(application|activity|activity-alias|service|receiver|provider|permission)(\\s|>|$)");
            java.util.regex.Pattern named = java.util.regex.Pattern.compile("android:name=\"([^\"]+)\"");
            for (int i = 0; i < rows.length; i++) {
                java.util.regex.Matcher t = tag.matcher(rows[i]);
                if (!t.find()) continue;
                String label = t.group(1);
                for (int j = i; j < rows.length && (j == i || !rows[j].trim().startsWith("<")); j++) {
                    java.util.regex.Matcher n = named.matcher(rows[j]);
                    if (n.find()) { label += "  " + n.group(1).substring(n.group(1).lastIndexOf('.') + 1); break; }
                }
                names.add(label);
                where.add(i + 1);
            }
            if (names.isEmpty()) Ui.ask(this, "Satıra atla", "1", this::toLine);
            else Ui.list(this, "Gezgin", names, i -> toLine(String.valueOf(where.get(i))));
            return;
        }
        if (dexType != null) Navigator.show(this, dexType, code.getText().toString(), code.lineOf(Math.max(0, code.getSelectionStart())),
                line -> toLine(String.valueOf(line)), (what, member) -> {
                    if (dirty()) { Ui.toast(this, "Önce kaydet"); return false; }
                    if (DexEdit.current == null) return false;
                    DexEdit.current.request = new String[]{what, dexType, member};
                    finish();
                    return true;
                });
        else Navigator.show(this, "", code.getText().toString(), code.lineOf(Math.max(0, code.getSelectionStart())),
                line -> toLine(String.valueOf(line)), null);
    }

    /** Menü düğmesi: bu DEX oturumunda açılan sınıflar. */
    private void drawer() {
        DexEdit dex = DexEdit.current;
        if (dexType == null || dex == null) { Ui.list(this, title(), Collections.singletonList("Dosyayı kapat"), i -> onBackPressed()); return; }
        List<String> types = new ArrayList<>(dex.opened);
        File source = dex.source;
        Project.show(this, this::onBackPressed, source.getName().endsWith(".apk")
                ? () -> startActivity(new Intent(this, ArscActivity.class).putExtra("apk", source.getPath())) : null,
                types, dexType, type -> {
                    if (type.equals(dexType)) return;
                    if (dirty()) { Ui.toast(this, "Önce kaydet"); return; }
                    Ui.task(this, () -> {
                        File out = new File(file.getParentFile(), "acik.smali");
                        Engine.write(out, dex.smali(type), false);
                        return out;
                    }, out -> {
                        if (out == null) return;
                        file = out;
                        dexType = type;
                        load();
                    });
                }, this::onBackPressed);
    }

    private static final String[] TOOLS = {"Satırı kopyala", "Satırı kes", "Satırı sil", "Boş satır", "Satırı değiştir", "Satırı yinele",
            "Büyük harfe dönüştür", "Küçük harfe dönüştür", "Girintiyi Artır", "Girintiyi Azalt", "Yorumu aç/kapat", "Kodu yeniden biçimlendir"};
    private static final int[] TOOL_ICONS = {R.drawable.e_copy, R.drawable.e_cut, R.drawable.e_delete, R.drawable.e_empty, R.drawable.e_replace,
            R.drawable.e_duplicate, R.drawable.e_upper, R.drawable.e_lower, R.drawable.e_fwd, R.drawable.e_back, R.drawable.e_hash, R.drawable.e_format};

    private void lineTools() {
        if (!loaded) return;
        int hidden = Ui.prefs(this).getInt("hiddenTools", 0);
        LinearLayout l = Ui.column(this);
        for (int i = 0; i < TOOLS.length; i++) {
            int k = i;
            if ((hidden & 1 << i) == 0) item(l, TOOL_ICONS[i], TOOLS[i], null, true, () -> tool(k));
        }
        item(l, R.drawable.m_gear, "Özelleştir", null, true, this::customize);
        show(l, 240);
    }

    private void customize() {
        int hidden = Ui.prefs(this).getInt("hiddenTools", 0);
        boolean[] on = new boolean[TOOLS.length];
        for (int i = 0; i < on.length; i++) on[i] = (hidden & 1 << i) == 0;
        new AlertDialog.Builder(this).setTitle("Özelleştir")
                .setMultiChoiceItems(TOOLS, on, (d, i, c) -> on[i] = c)
                .setNegativeButton("İptal", null)
                .setPositiveButton("Tamam", (d, w) -> {
                    int mask = 0;
                    for (int i = 0; i < on.length; i++) if (!on[i]) mask |= 1 << i;
                    Ui.prefs(this).edit().putInt("hiddenTools", mask).apply();
                }).show();
    }

    /** Satır işlemleri; seçim birden çok satıra yayılıyorsa hepsine uygulanır. Her işlem tek adımda geri alınır. */
    private void tool(int k) {
        if (k != 0 && !editable()) return;
        Editable t = code.getText();
        int a = Math.max(0, Math.min(code.getSelectionStart(), code.getSelectionEnd()));
        int b = Math.max(0, Math.max(code.getSelectionStart(), code.getSelectionEnd()));
        int start = code.lineStart(code.lineOf(a)), end = code.lineStart(code.lineOf(b > a ? b - 1 : b));
        while (end < t.length() && t.charAt(end) != '\n') end++;
        String s = t.subSequence(start, end).toString();
        int next = Math.min(t.length(), end + 1);
        android.content.ClipboardManager clip = getSystemService(android.content.ClipboardManager.class);
        if (k == 0 || k == 1) clip.setPrimaryClip(ClipData.newPlainText("satır", s));
        if (k == 0) Ui.toast(this, "Kopyalandı");
        else if (k == 1 || k == 2) t.delete(start, next);
        else if (k == 3) t.delete(start, end);
        else if (k == 4) {
            ClipData data = clip.getPrimaryClip();
            if (data == null || data.getItemCount() == 0) { Ui.toast(this, "Pano boş"); return; }
            t.replace(start, end, data.getItemAt(0).coerceToText(this));
        } else if (k == 5) t.insert(end, "\n" + s);
        else if (k == 6 || k == 7) {
            int from = b > a ? a : start, to = b > a ? b : end;
            String x = t.subSequence(from, to).toString();
            t.replace(from, to, k == 6 ? x.toUpperCase(Locale.ROOT) : x.toLowerCase(Locale.ROOT));
        } else if (k == 8) t.replace(start, end, s.replaceAll("(?m)^", "    "));
        else if (k == 9) t.replace(start, end, s.replaceAll("(?m)^(\t| {1,4})", ""));
        else if (k == 10) comment(t, start, end, s);
        else if (k == 11) {
            if (!code.smali && !markup) { Ui.toast(this, "Yalnız XML ve smali"); return; }
            String all = t.toString(), done = code.smali ? Format.smali(all) : Format.xml(all);
            if (!done.equals(all)) t.replace(0, t.length(), done);
        }
    }

    private void comment(Editable t, int start, int end, String s) {
        String trimmed = s.trim();
        if (trimmed.isEmpty()) return;
        if (markup) {
            int indent = s.indexOf(trimmed.charAt(0));
            if (trimmed.startsWith("<!--") && trimmed.endsWith("-->"))
                t.replace(start, end, s.substring(0, indent) + trimmed.substring(4, trimmed.length() - 3).trim());
            else t.replace(start, end, s.substring(0, indent) + "<!-- " + trimmed + " -->");
            return;
        }
        String sign = code.smali ? "#" : "//";
        boolean all = true;
        for (String line : s.split("\n")) if (!line.trim().isEmpty() && !line.trim().startsWith(sign)) all = false;
        t.replace(start, end, all ? s.replaceAll("(?m)^(\\s*)" + sign + " ?", "$1") : s.replaceAll("(?m)^(\\s*)(?=\\S)", "$1" + sign + " "));
    }

    // ---- üç nokta menüsü ----

    private void show(LinearLayout l, int width) {
        ScrollView sv = new ScrollView(this);
        sv.addView(l);
        popup = new PopupWindow(sv, Ui.dp(this, width), -2, true);
        popup.setBackgroundDrawable(new ColorDrawable(Ui.card(this)));
        popup.setElevation(Ui.dp(this, 16));
        popup.showAtLocation(root, Gravity.TOP | Gravity.END, 0, Ui.dp(this, 39));
    }

    private void fileMenu() {
        LinearLayout l = Ui.column(this);
        item(l, R.drawable.e_save, "Kaydet", null, true, () -> save(null));
        item(l, R.drawable.m_refresh, "Yeniden yükle", null, true, () -> {
            if (dirty()) Ui.confirm(this, "Yeniden yükle", "Kaydedilmemiş değişiklikler silinecek.", "Yükle", this::load);
            else load();
        });
        item(l, R.drawable.e_export, "Dışa ver", null, true, this::export);
        show(l, 222);
    }

    private void more() {
        android.content.SharedPreferences p = Ui.prefs(this);
        boolean wrap = p.getBoolean("edwrap", true);
        LinearLayout l = Ui.column(this);
        if (!code.smali) item(l, R.drawable.e_file, "Dosya  ▸", null, true, this::fileMenu);
        item(l, R.drawable.i_search, "Ara", null, true, this::find);
        item(l, R.drawable.i_globe, "Çevir", null, true, this::translate);
        if (code.smali) {
            item(l, R.drawable.e_java, "SMALI'den JAVA'ya", null, true, this::toJava);
            item(l, R.drawable.g_layers, "Akış diyagramı", null, true, this::flow);
            item(l, R.drawable.g_link, "Çağrı ağacı", null, true, this::callTree);
            item(l, R.drawable.e_query, "Talimat sorgusu", null, true, this::instructions);
            item(l, R.drawable.e_learn, "Metoda log ekle", null, true, this::logInject);
        }
        item(l, R.drawable.e_back, "Önceki pozisyon", null, !back.isEmpty(), () -> history(back, forward));
        item(l, R.drawable.e_fwd, "Sonraki pozisyon", null, !forward.isEmpty(), () -> history(forward, back));
        item(l, R.drawable.e_goto, "Satıra atla", null, true, () -> Ui.ask(this, "Satıra atla", "1", this::toLine));
        item(l, R.drawable.e_wrap, "Sözdizimi", wrap, true, () -> {
            p.edit().putBoolean("edwrap", !wrap).apply();
            code.wrap(!wrap);
        });
        item(l, R.drawable.m_eye, "Salt-okunur mod", forced || readOnly, true, () -> {
            if (forced) { Ui.toast(this, "Bu dosya yalnız okunabilir"); return; }
            readOnly = !readOnly;
            lock();
        });
        item(l, R.drawable.e_trend, "Sade mod", false, true, this::missing);
        item(l, R.drawable.e_learn, "Kod tamamlama", Ui.prefs(this).getBoolean("autocomplete", true), markup, () -> {
            boolean on = Ui.prefs(this).getBoolean("autocomplete", true);
            Ui.prefs(this).edit().putBoolean("autocomplete", !on).apply();
            suggestBar.setVisibility(View.GONE);
        });
        if (apk != null) item(l, R.drawable.e_id, "ID2Name", true, true, () -> Ui.toast(this, "Kaynak adları hep gösteriliyor; kapatma henüz yok"));
        if (code.smali) item(l, R.drawable.e_export, "Dışa ver", null, true, this::export);
        item(l, R.drawable.m_gear, "Tercihler", null, true, () -> startActivity(new Intent(this, PrefsActivity.class)));
        item(l, R.drawable.e_close, code.smali ? "Kapat" : "Dosyayı kapat", null, true, this::onBackPressed);
        show(l, 222);
    }

    private void item(LinearLayout l, int icon, String label, Boolean checked, boolean enabled, Runnable run) {
        LinearLayout r = Ui.row(this);
        Ui.pad(r, 10, 0, 6, 0);
        Ui.ripple(r);
        ImageView v = new ImageView(this);
        v.setImageDrawable(Ui.icon(this, icon, Ui.tx(this)));
        r.addView(v, Ui.dp(this, 21), Ui.dp(this, 21));
        TextView t = Ui.text(this, label, 16, Ui.tx(this));
        t.setSingleLine(true);
        Ui.pad(t, 10, 0, 0, 0);
        r.addView(t, new LinearLayout.LayoutParams(0, -2, 1));
        if (checked != null) {
            CheckBox box = new CheckBox(this);
            box.setChecked(checked);
            box.setClickable(false);
            box.setFocusable(false);
            r.addView(box, -2, -2);
        }
        r.setAlpha(enabled ? 1f : 0.4f);
        if (enabled) r.setOnClickListener(x -> { popup.dismiss(); run.run(); });
        l.addView(r, -1, Ui.dp(this, 46));
    }

    private void missing() { Ui.toast(this, "Bu henüz yok"); }

    // ---- Metot akış diyagramı ----

    private static final int REQ_FLOW = 4711;

    /** İmleç bir metodun içindeyse onu çizer; değilse sınıftaki metotlardan seçtirir. */
    private void flow() {
        if (!loaded) return;
        if (!Premium.gate(this, "Akış diyagramı")) return;
        String text = code.getText().toString();
        int[] m = code.method(Math.max(0, code.getSelectionStart()));
        if (m != null) { drawFlow(m[0], m[1]); return; }
        List<int[]> ranges = new ArrayList<>();
        List<String> names = new ArrayList<>();
        String[] lines = text.split("\n", -1);
        for (int i = 0, start = -1; i < lines.length; i++) {
            String t = lines[i].trim();
            if (t.startsWith(".method ")) start = i + 1;
            else if (t.equals(".end method") && start > 0) {
                ranges.add(new int[]{start, i + 1});
                names.add(lines[start - 1].trim().substring(lines[start - 1].trim().lastIndexOf(' ') + 1));
                start = -1;
            }
        }
        if (names.isEmpty()) { Ui.toast(this, "Bu dosyada metot yok"); return; }
        Ui.list(this, "Akış diyagramı", names, k -> drawFlow(ranges.get(k)[0], ranges.get(k)[1]));
    }

    private void drawFlow(int firstLine, int lastLine) {
        String text = code.getText().toString();
        int from = code.lineStart(firstLine);
        int to = lastLine >= code.lineOf(text.length()) ? text.length() : code.lineStart(lastLine + 1);
        String method = text.substring(from, to);
        String head = method.split("\n", 2)[0].trim();
        String name = head.substring(head.lastIndexOf(' ') + 1);
        String dot = FlowGraph.dot(FlowGraph.parse(method, firstLine), hex(Ui.card(this)), hex(Ui.tx(this)), hex(Ui.line(this)), "#f2c14e");
        startActivityForResult(new Intent(this, FlowActivity.class).putExtra(FlowActivity.EXTRA_DOT, dot)
                .putExtra(FlowActivity.EXTRA_TITLE, title() + " · " + name), REQ_FLOW);
    }

    private static String hex(int color) { return String.format("#%06x", color & 0xffffff); }

    @Override protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req == REQ_FLOW && res == RESULT_OK && data != null) {
            int line = data.getIntExtra(FlowActivity.RESULT_LINE, 0);
            if (line > 0) code.post(() -> toLine(String.valueOf(line)));
        }
    }

    /** SMALI'den JAVA'ya (JADX): imleç bir metodun içindeyse "tüm sınıf" ya da "sadece bu metot" sorulur. */
    private void toJava() {
        if (!loaded) return;
        if (!Premium.gate(this, "SMALI'den JAVA'ya")) return;
        String text = code.getText().toString();
        int[] m = code.method(Math.max(0, code.getSelectionStart()));
        if (m == null) { decompile(text, null); return; }
        int from = code.lineStart(m[0]);
        int to = m[1] >= code.lineOf(text.length()) ? text.length() : code.lineStart(m[1] + 1);
        String method = text.substring(from, to);
        String head = method.substring(0, Math.max(0, method.indexOf('(')));
        String name = head.substring(head.lastIndexOf(' ') + 1);
        Ui.list(this, "SMALI'den JAVA'ya", Arrays.asList("Tüm sınıf", "Sadece bu metot: " + name + "()"), k ->
                decompile(k == 0 ? text : SmaliJava.methodOnly(text, method), k == 0 ? null : name));
    }

    private void decompile(String smali, String method) {
        DexEdit dex = DexEdit.current;
        int api = dex != null && dexType != null ? dex.apiOf(dexType) : 30;
        String base = title().replaceAll("[^\\w$.-]", "_").replaceFirst("\\.smali$", "");
        Ui.task(this, () -> {
            String java = SmaliJava.decompile(smali, api, getCacheDir());
            File dir = new File(getCacheDir(), "java");
            dir.mkdirs();
            File out = new File(dir, base + (method == null ? "" : "_" + method.replaceAll("[^\\w$]", "_")) + ".java");
            Engine.write(out, java, false);
            return out;
        }, out -> { if (out != null) startActivity(new Intent(this, EditorActivity.class).putExtra("path", out.getPath())); });
    }

    /** Çağrı ağacı: bu metodu kimler çağırıyor + bu metot kimleri çağırıyor. */
    private void callTree() {
        if (!code.smali || dexType == null) { Ui.toast(this, "Smali sınıfı değil"); return; }
        if (!Premium.gate(this, "Çağrı ağacı")) return;
        String text = code.getText().toString();
        int[] m = code.method(Math.max(0, code.getSelectionStart()));
        if (m == null) { Ui.toast(this, "İmleci bir metodun içine koy"); return; }
        int from = code.lineStart(m[0]);
        int to = m[1] >= code.lineOf(text.length()) ? text.length() : code.lineStart(m[1] + 1);
        String method = text.substring(from, to);
        int nl = method.indexOf('\n');
        String firstLine = nl < 0 ? method : method.substring(0, nl);
        int paren = firstLine.indexOf('(');
        if (paren < 0) { Ui.toast(this, "Metot imzası okunamadı"); return; }
        String head = firstLine.substring(0, paren);
        final String name = head.substring(head.lastIndexOf(' ') + 1);
        final String ref = dexType + "->" + name + firstLine.substring(paren).trim();
        final DexEdit dex = DexEdit.current;
        if (dex == null) return;
        java.util.LinkedHashSet<String> calleeSet = new java.util.LinkedHashSet<>();
        for (String line : method.split("\n")) {
            String t = line.trim();
            if (!t.startsWith("invoke-")) continue;
            int b = t.indexOf("}, ");
            if (b >= 0) calleeSet.add(t.substring(b + 3));
        }
        final java.util.List<String> callees = new ArrayList<>(calleeSet);
        Ui.task(this, () -> {
            java.util.List<String> callers = new ArrayList<>();
            for (String c : dex.where.keySet()) {
                if (c.equals(dexType)) continue;
                try { if (dex.refers(c, s -> s.contains(ref))) callers.add(c); } catch (Exception ignored) { }
            }
            return callers;
        }, callers -> {
            if (callers == null) return;
            Ui.list(this, name + "()", Arrays.asList("Çağıranlar (" + callers.size() + ")", "Çağırdıkları (" + callees.size() + ")"), k -> {
                if (k == 0) {
                    if (callers.isEmpty()) { Ui.message(this, "Çağıranlar", "Bu metodu çağıran sınıf bulunamadı (yetim ya da yalnızca yansıma ile)."); return; }
                    java.util.List<String> labels = new ArrayList<>();
                    for (String c : callers) labels.add(c.substring(1, c.length() - 1).replace('/', '.'));
                    Ui.list(this, "Çağıranlar (" + labels.size() + ")", labels, i -> Ui.copy(this, "Sınıf", callers.get(i)));
                } else {
                    if (callees.isEmpty()) { Ui.message(this, "Çağırdıkları", "Bu metot başka bir metot çağırmıyor."); return; }
                    Ui.list(this, "Çağırdıkları (" + callees.size() + ")", callees, i -> Ui.copy(this, "Çağrı", callees.get(i)));
                }
            });
        });
    }

    /** Seçili metodun başına Log.d ekler (çağrıldığında logcat'e yazar). .locals gerektirir, kaydedene kadar yazmaz. */
    private void logInject() {
        if (!code.smali || dexType == null) { Ui.toast(this, "Smali sınıfı değil"); return; }
        if (!Premium.gate(this, "Metoda log ekle")) return;
        String text = code.getText().toString();
        int[] m = code.method(Math.max(0, code.getSelectionStart()));
        if (m == null) { Ui.toast(this, "İmleci bir metodun içine koy"); return; }
        int from = code.lineStart(m[0]);
        int to = m[1] >= code.lineOf(text.length()) ? text.length() : code.lineStart(m[1] + 1);
        String method = text.substring(from, to);
        int nl = method.indexOf('\n');
        String firstLine = nl < 0 ? method : method.substring(0, nl);
        int paren = firstLine.indexOf('(');
        String head = paren < 0 ? firstLine : firstLine.substring(0, paren);
        String name = head.substring(head.lastIndexOf(' ') + 1);
        String cls = dexType.substring(dexType.lastIndexOf('/') + 1).replace(";", "");
        String out = injectLog(method, "DM", cls + "." + name + " cagrildi");
        if (out == null) { Ui.message(this, "Log eklenemedi", "Bu metoda eklenemedi (soyut/yerel ya da .registers kullanıyor). Baksmali .locals çıktısı gerekir."); return; }
        code.setText(text.substring(0, from) + out + text.substring(to));
        Ui.toast(this, "Log eklendi — Kaydet'e bas");
    }

    /** Metot smali'sinin başına Log.d enjekte eder. .locals'ı 2 artırır, yeni iki yerel register'ı kullanır. */
    static String injectLog(String method, String tag, String msg) {
        String[] lines = method.split("\n", -1);
        int locIdx = -1, locVal = -1;
        for (int i = 0; i < lines.length; i++) {
            String t = lines[i].trim();
            if (t.startsWith(".method") && (t.contains(" abstract ") || t.contains(" native "))) return null;
            if (t.startsWith(".registers ")) return null;
            if (t.startsWith(".locals ")) { try { locVal = Integer.parseInt(t.substring(8).trim()); } catch (Exception e) { return null; } locIdx = i; break; }
        }
        if (locIdx < 0) return null;
        int ins = -1;
        boolean inAnno = false;
        for (int i = locIdx + 1; i < lines.length; i++) {
            String t = lines[i].trim();
            if (t.isEmpty() || t.startsWith("#")) continue;
            if (t.startsWith(".annotation")) { inAnno = true; continue; }
            if (t.startsWith(".end annotation")) { inAnno = false; continue; }
            if (inAnno) continue;
            if (t.startsWith(".") || t.startsWith(":")) continue;
            ins = i; break;
        }
        if (ins < 0) return null;
        int r0 = locVal, r1 = locVal + 1;
        String ind = lines[ins].substring(0, lines[ins].length() - lines[ins].replaceAll("^\\s+", "").length());
        if (ind.isEmpty()) ind = "    ";
        java.util.List<String> add = new ArrayList<>();
        add.add(ind + "const-string v" + r0 + ", \"" + tag + "\"");
        add.add(ind + "const-string v" + r1 + ", \"" + msg.replace("\\", "\\\\").replace("\"", "\\\"") + "\"");
        if (r1 < 16) add.add(ind + "invoke-static {v" + r0 + ", v" + r1 + "}, Landroid/util/Log;->d(Ljava/lang/String;Ljava/lang/String;)I");
        else add.add(ind + "invoke-static/range {v" + r0 + " .. v" + r1 + "}, Landroid/util/Log;->d(Ljava/lang/String;Ljava/lang/String;)I");
        lines[locIdx] = lines[locIdx].replaceFirst("(\\.locals\\s+)\\d+", "$1" + (locVal + 2));
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < lines.length; i++) {
            if (i == ins) for (String x : add) sb.append(x).append('\n');
            sb.append(lines[i]);
            if (i < lines.length - 1) sb.append('\n');
        }
        return sb.toString();
    }

    private void export() {
        if (!loaded) return;
        DexEdit dex = DexEdit.current;
        File near = dexType != null && dex != null ? dex.source : apk != null ? new File(apk) : file;
        try {
            File out = Engine.unique(near.getParentFile(), dexType != null ? title() + ".smali" : file.getName());
            Engine.write(out, code.getText().toString(), false);
            Ui.message(this, "Dışa verildi", out.getPath());
        } catch (Exception e) {
            Ui.toast(this, Ui.error(e));
        }
    }

    /** MT'deki "Küçük Talimatlar": başlıkta arama, mavi komut başlığı ve altında açıklama. */
    private void instructions() {
        int accent = 0xff42a5f5;
        LinearLayout title = Ui.row(this);
        Ui.pad(title, 24, 18, 12, 6);
        TextView name = Ui.text(this, "Küçük Talimatlar", 22, Ui.tx(this));
        title.addView(name, new LinearLayout.LayoutParams(0, -2, 1));
        EditText q = Ui.field(this, "", "Komut ya da açıklama ara");
        q.setVisibility(View.GONE);
        title.addView(q, new LinearLayout.LayoutParams(0, -2, 1));
        title.addView(Ui.button(this, R.drawable.i_search, Ui.tx(this), "Ara", () -> {
            boolean open = q.getVisibility() != View.VISIBLE;
            q.setVisibility(open ? View.VISIBLE : View.GONE);
            name.setVisibility(open ? View.GONE : View.VISIBLE);
            if (open) { q.requestFocus(); ((android.view.inputmethod.InputMethodManager) getSystemService(INPUT_METHOD_SERVICE)).showSoftInput(q, 0); }
            else q.setText("");
        }), Ui.dp(this, 48), Ui.dp(this, 48));

        LinearLayout list = Ui.column(this);
        Ui.pad(list, 24, 4, 24, 12);
        ScrollView scroll = new ScrollView(this);
        scroll.addView(list);
        List<View[]> rows = new ArrayList<>();
        for (String[] i : Opcode.INSTRUCTIONS) {
            boolean section = i[0].startsWith("#");
            TextView h = Ui.text(this, section ? i[0].substring(1) : i[0], 17, accent);
            Ui.pad(h, 0, 10, 0, 2);
            TextView d = Ui.text(this, i[1], 14, Ui.tx(this));
            d.setLineSpacing(0, 1.15f);
            d.setTextIsSelectable(true);
            // başlığa uzun basınca komutu kopyala
            if (!section) h.setOnLongClickListener(v -> { Dialogs.copy(this, "Komut", i[0].split(" ")[0]); return true; });
            list.addView(h);
            list.addView(d);
            rows.add(new View[]{h, d});
        }
        TextView none = Ui.text(this, "Bulunamadı", 14, Ui.mu(this));
        none.setVisibility(View.GONE);
        Ui.pad(none, 0, 16, 0, 0);
        list.addView(none);
        q.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void afterTextChanged(Editable e) {
                String f = e.toString().trim().toLowerCase(new Locale("tr"));
                int shown = 0;
                for (int k = 0; k < rows.size(); k++) {
                    String[] i = Opcode.INSTRUCTIONS[k];
                    boolean on = f.isEmpty() || i[0].toLowerCase(new Locale("tr")).contains(f) || i[1].toLowerCase(new Locale("tr")).contains(f);
                    rows.get(k)[0].setVisibility(on ? View.VISIBLE : View.GONE);
                    rows.get(k)[1].setVisibility(on ? View.VISIBLE : View.GONE);
                    if (on) shown++;
                }
                none.setVisibility(shown == 0 ? View.VISIBLE : View.GONE);
                scroll.scrollTo(0, 0);
            }
        });
        new AlertDialog.Builder(this).setCustomTitle(title).setView(scroll).setPositiveButton("Kapat", null).show();
    }

    private void find() { if (loaded) finder.open(); }

    /** Seçili yazı; seçim yoksa imlecin bulunduğu tırnak içi. */
    private void translate() {
        if (!loaded) return;
        int a = Math.max(0, Math.min(code.getSelectionStart(), code.getSelectionEnd()));
        int b = Math.max(0, Math.max(code.getSelectionStart(), code.getSelectionEnd()));
        if (a == b) {
            String t = code.getText().toString();
            int from = t.lastIndexOf('\n', a - 1) + 1, to = t.indexOf('\n', a);
            java.util.regex.Matcher m = java.util.regex.Pattern.compile("\"((?:[^\"\\\\]|\\\\.)*)\"").matcher(t.substring(from, to < 0 ? t.length() : to));
            while (m.find())
                if (from + m.start() <= a && a <= from + m.end()) {
                    a = from + m.start(1);
                    b = from + m.end(1);
                    break;
                }
        }
        int start = a, end = b;
        String chosen = code.getText().subSequence(start, end).toString();
        TranslateDialog.show(this, chosen, result -> {
            if (!editable() || end > code.length() || !code.getText().subSequence(start, end).toString().equals(chosen)) return;
            code.getText().replace(start, end, result);
        });
    }

    /** Kaydedilmemiş hâliyle çalıştırır. */
    private void preview() {
        if (!loaded) return;
        try {
            File page = new File(getCacheDir(), "onizleme.html");
            Engine.write(page, code.getText().toString(), false);
            startActivity(new Intent(this, PreviewActivity.class).putExtra("page", page.getPath()).putExtra("base", file.getPath()));
        } catch (Exception e) {
            Ui.toast(this, Ui.error(e));
        }
    }

    @Override public void onBackPressed() {
        if (finder != null && finder.shown()) { finder.close(); return; }
        if (!dirty()) { super.onBackPressed(); return; }
        new AlertDialog.Builder(this).setTitle("Değişiklikler kaydedilsin mi?")
                .setNeutralButton("Vazgeç", null)
                .setNegativeButton("Kaydetme", (d, w) -> finish())
                .setPositiveButton("Kaydet", (d, w) -> save(this::finish)).show();
    }
}
