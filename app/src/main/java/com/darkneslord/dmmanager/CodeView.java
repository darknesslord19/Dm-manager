package com.darkneslord.dmmanager;

import android.content.*;
import android.graphics.*;
import android.text.*;
import android.text.style.ForegroundColorSpan;
import android.text.style.StyleSpan;
import android.view.*;
import android.widget.*;
import java.util.Arrays;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Satır numaralı, görünen kısmı renklendirilen kod alanı. */
class CodeView extends EditText {
    private static final Pattern GENERIC = Pattern.compile(
            "(<!--.*?-->|/\\*.*?\\*/|//[^\\n]*|(?m:^\\s*#[^\\n]*))|(\"(?:[^\"\\\\\\n]++|\\\\.)*+\")|(</?[\\w:.\\-]+|/?>)"
            + "|\\b(abstract|boolean|break|case|catch|class|const|continue|default|do|double|else|extends|false|final|finally|float|for|function|if|implements|import|int|interface|let|long|new|null|package|private|protected|public|return|static|super|switch|this|throw|throws|true|try|var|void|while)\\b|\\b(\\d+)\\b", Pattern.DOTALL);
    /** Gruplar: yorum, metin, tür, yönerge, erişim sözcüğü, dallanma komutu, komut, sayı, yazmaç, etiket, üye adı. */
    private static final Pattern SMALI = Pattern.compile(
            "(#[^\\n]*)|(\"(?:[^\"\\\\\\n]++|\\\\.)*+\")|(\\[*L[\\w$\\-]+(?:/[\\w$\\-]+)*;|\\[+[ZBSCIJFD])"
            + "|((?<![\\w$])\\.(?:end [a-z\\-]+|[a-z][a-z\\-]*))"
            + "|(?<![\\w$/\\->])(public|private|protected|static|final|abstract|synthetic|constructor|system|runtime|build|interface|enum|bridge|varargs|declared-synchronized|synchronized|transient|volatile|native|value)(?![\\w$\\-(:])"
            + "|(?m:^[ \\t]*((?:if|goto|return|throw|packed-switch|sparse-switch)(?:[\\-/][\\w\\-/]*)?)(?![\\w.]))"
            + "|(?m:^[ \\t]*((?:invoke|const|move|iget|iput|sget|sput|new|check|instance|aget|aput|add|sub|mul|div|rem|and|or|xor|shl|shr|ushr|cmp[lg]?|array|fill|filled|monitor|neg|not|int|long|float|double|nop|rsub)(?:[\\-/][\\w\\-/]*)?)(?![\\w.]))"
            + "|((?<![\\w$])-?0x[0-9a-fA-F]+[LlSst]?|(?<![\\w$])\\d+\\b)"
            + "|((?<![\\w$/])[vp]\\d+(?![\\w$]))"
            + "|((?<![^\\s{,]):[A-Za-z_][\\w$]*)"
            + "|((?<=->)[\\w$<>\\-]+)");
    /** Gruplar: yorum, metin, etiket, önek, öznitelik. */
    private static final Pattern MARKUP = Pattern.compile(
            "(<!--[\\s\\S]*?(?:-->|\\z))|(\"[^\"\\n]*\")|((?<=<)\\??[\\w.\\-]+|(?<=</)[\\w.\\-]+)"
            + "|((?<=xmlns:)[\\w\\-]+|(?<![\\w:\\-])(?!xmlns)[\\w\\-]+(?=:[\\w.\\-]+\\s*=))|([\\w.\\-:]+(?=\\s*=\\s*\"))");
    private static final int[][] MARKUP_COLORS = {
            {0xff8c8c8c, 0xff067d17, 0xff0033b3, 0xff871094, 0xff174ad4},
            {0xff7f8b7f, 0xff6aab73, 0xffe8bf6a, 0xffc792ea, 0xff6c95eb}};
    private static final class Italic extends StyleSpan { Italic() { super(Typeface.ITALIC); } }
    private static final int[][] GENERIC_COLORS = {
            {0xff8c8c8c, 0xff067d17, 0xff800000, 0xff0b1c9c, 0xff1750eb},
            {0xff6a9955, 0xffce9178, 0xff4ec9b0, 0xff569cd6, 0xffb5cea8}};
    /** MT Dex Editör plus renkleri (açık tema videodan ölçüldü). */
    private static final int[][] SMALI_COLORS = {
            {0xff8c8c8c, 0xff1a8a1a, 0xff758000, 0xff7a0000, 0xff0010a0, 0xff7a0000, 0xff0010a0, 0xff1a4fe0, 0xff2050d0, 0xff6452d8, 0xff284850},
            {0xff7f8b7f, 0xff6aab73, 0xffbbb529, 0xffe06c75, 0xff6c95eb, 0xffe06c75, 0xff6c95eb, 0xff6897bb, 0xff8fb3ff, 0xffb39ddb, 0xff9fb8c0}};
    private static final class Colored extends ForegroundColorSpan { Colored(int c) { super(c); } }

    private final Paint numbers = new Paint(Paint.ANTI_ALIAS_FLAG), mark = new Paint(Paint.ANTI_ALIAS_FLAG), paintBg = new Paint();
    private final boolean dark;
    boolean smali, markup, plain;
    /** Her satırın başladığı konum. */
    private int[] starts = new int[64];
    private int lines = 1, gutter;
    /** Renklendirilmiş parçalar (CHUNK satırlık). Kaydırırken yalnızca yeni görünen parçalar boyanır. */
    private static final int CHUNK = 48, KEEP = 60;
    private final java.util.BitSet painted = new java.util.BitSet();
    private boolean dirty = true;
    private final Runnable paint = this::highlight;
    private Thumb thumb;
    /** Parmakla savurma (EditText'te yok; MT'deki gibi akıcı kaydırma için). */
    private final android.widget.OverScroller fling;
    private VelocityTracker velocity;
    private final int slop, minFling, maxFling;
    private float downX, downY, lastY;
    private boolean dragging, catching, longPressed;
    private int downOffset = -1;
    private int[] picked;

    CodeView(Context c) {
        super(c);
        dark = Ui.dark(c);
        setTextSize(15);
        setTextColor(dark ? 0xffd4d4d4 : 0xff111111);
        setBackgroundColor(dark ? 0xff1e1e1e : 0xffffffff);
        setGravity(Gravity.TOP | Gravity.START);
        setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        setImeOptions(android.view.inputmethod.EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        setHorizontallyScrolling(true);
        numbers.setColor(dark ? 0xff777777 : 0xff9e9e9e);
        numbers.setTextAlign(Paint.Align.RIGHT);
        mark.setColor(dark ? 0xff5a5a5a : 0xffc4c4c4);
        setVerticalScrollBarEnabled(false);
        thumb = new Thumb(this);
        fling = new android.widget.OverScroller(c);
        ViewConfiguration vc = ViewConfiguration.get(c);
        slop = vc.getScaledTouchSlop();
        minFling = vc.getScaledMinimumFlingVelocity();
        maxFling = vc.getScaledMaximumFlingVelocity();
    }

    private int maxY() { return Math.max(0, range() - getHeight()); }

    private int range() { return getLayout() == null ? 0 : getLayout().getHeight() + getPaddingTop() + getPaddingBottom(); }

    @Override public boolean onTouchEvent(MotionEvent e) {
        if (thumb.touch(e, f -> { fling.forceFinished(true); scrollTo(getScrollX(), Math.round(f * maxY())); })) return true;
        int a = e.getActionMasked();
        if (a == MotionEvent.ACTION_DOWN) {
            catching = !fling.isFinished();
            fling.forceFinished(true);
            dragging = longPressed = false;
            picked = null;
            downX = e.getX(); downY = lastY = e.getY();
            downOffset = getLayout() == null ? -1 : getOffsetForPosition(e.getX(), e.getY());
            if (velocity == null) velocity = VelocityTracker.obtain(); else velocity.clear();
        }
        if (velocity != null) velocity.addMovement(e);
        if (a == MotionEvent.ACTION_MOVE && !dragging && !longPressed
                && (Math.abs(e.getY() - downY) > slop || Math.abs(e.getX() - downX) > slop)) dragging = true;
        // Savrulan metni durdurmak için dokunma: imleç oynamasın, klavye açılmasın; sadece kaydır.
        if (catching) {
            if (a == MotionEvent.ACTION_MOVE) scrollTo(getScrollX(), Math.max(0, Math.min(maxY(), getScrollY() + Math.round(lastY - e.getY()))));
            lastY = e.getY();
            if (a == MotionEvent.ACTION_UP) flingIfFast();
            if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) catching = false;
            return true;
        }
        lastY = e.getY();
        boolean r = super.onTouchEvent(e);
        if (a == MotionEvent.ACTION_UP) {
            if (dragging && !longPressed) flingIfFast();
            // Uzun basmadan sonra sistem seçimi değiştirdiyse dokunulan öğeye geri getir.
            if (longPressed && !dragging && picked != null && hasSelection()
                    && (getSelectionStart() != picked[0] || getSelectionEnd() != picked[1])) setSelection(picked[0], picked[1]);
        }
        return r;
    }

    private void flingIfFast() {
        if (velocity == null) return;
        velocity.computeCurrentVelocity(1000, maxFling);
        float vy = velocity.getYVelocity();
        if (Math.abs(vy) < minFling * 2) return;
        fling.fling(getScrollX(), getScrollY(), 0, Math.round(-vy), getScrollX(), getScrollX(), 0, maxY());
        postInvalidateOnAnimation();
    }

    @Override public void computeScroll() {
        super.computeScroll();
        if (fling.computeScrollOffset()) {
            scrollTo(getScrollX(), Math.max(0, Math.min(maxY(), fling.getCurrY())));
            postInvalidateOnAnimation();
        }
    }

    /** Uzun basınca MT'deki gibi yalnızca dokunulan öğe seçilsin (sınıf, üye adı, etiket, yazmaç, sözcük). */
    @Override public boolean performLongClick() {
        boolean r = super.performLongClick();
        longPressed = true;
        if (smali && downOffset >= 0 && hasSelection()) {
            picked = token(downOffset);
            if (picked != null) setSelection(picked[0], picked[1]);
        }
        return r;
    }

    private static final Pattern TOKEN = Pattern.compile(
            "\\[*L[\\w$\\-]+(?:/[\\w$\\-]+)*;|(?<=->)[\\w$<>\\-]+|:[A-Za-z_][\\w$]*|\"(?:[^\"\\\\\\n]|\\\\.)*\"|[\\w$.<>]+(?:-[\\w$/]+)*");

    /** Konumdaki smali öğesinin [başlangıç, bitiş] aralığı. */
    int[] token(int at) {
        CharSequence t = getText();
        if (t.length() == 0) return null;
        at = Math.max(0, Math.min(at, t.length() - 1));
        int ls = lineStart(lineOf(at)), le = ls;
        while (le < t.length() && t.charAt(le) != '\n') le++;
        Matcher m = TOKEN.matcher(t.subSequence(ls, le));
        int rel = at - ls, best = -1, bestEnd = -1;
        while (m.find()) {
            if (m.start() > rel) break;
            if (rel < m.end()) { best = m.start(); bestEnd = m.end(); break; }
            if (rel == m.end()) { best = m.start(); bestEnd = m.end(); }
        }
        return best < 0 || bestEnd <= best ? null : new int[]{ls + best, ls + bestEnd};
    }

    /** Satır no (1'den) -> metindeki konumu. */
    int lineStart(int line) { return starts[Math.max(1, Math.min(lines, line)) - 1]; }

    int lineOf(int at) {
        int i = Arrays.binarySearch(starts, 0, lines, at);
        return i >= 0 ? i + 1 : -i - 1;
    }

    /** Konumun içinde bulunduğu metot: {ilk satır, son satır}; yoksa null. */
    int[] method(int at) {
        if (!smali) return null;
        String t = getText().toString();
        int here = lineOf(at), first = 0;
        for (int l = here; l > 0 && first == 0; l--) {
            if (t.startsWith(".method ", lineStart(l))) first = l;
            else if (l < here && t.startsWith(".end method", lineStart(l))) return null;
        }
        if (first == 0) return null;
        for (int l = first; l <= lines; l++) if (t.startsWith(".end method", lineStart(l))) return new int[]{first, l};
        return null;
    }

    /** İmleçteki metodun ilk satırı; pembe gösterilir. */
    int marked;

    void changed() {
        dirty = true;
        CharSequence t = getText();
        lines = 1;
        for (int i = 0; i < t.length(); i++) if (t.charAt(i) == '\n') {
            if (lines == starts.length) starts = Arrays.copyOf(starts, lines * 2);
            starts[lines++] = i + 1;
        }
        numbers.setTextSize(getTextSize());
        mark.setTextSize(getTextSize() * 0.7f);
        gutter = Math.max(Ui.dp(getContext(), 28), (int) numbers.measureText(String.valueOf(lines)) + Ui.dp(getContext(), 11));
        setPadding(gutter + Ui.dp(getContext(), 6), 0, Ui.dp(getContext(), 8), Ui.dp(getContext(), 24));
        removeCallbacks(paint);
        postDelayed(paint, 120);
    }

    /** Görünen satırların (ve bir ekran ötesinin) parça aralığı: {ilk, son}. */
    private int[] wanted() {
        Layout l = getLayout();
        int h = getHeight();
        int top = Math.max(0, getScrollY() - h), bottom = getScrollY() + 2 * h;
        int a = lineOf(l.getLineStart(l.getLineForVertical(top))), b = lineOf(l.getLineStart(l.getLineForVertical(bottom)));
        return new int[]{(a - 1) / CHUNK, (b - 1) / CHUNK};
    }

    /** Yalnızca görünen parçalar renklendirilir; boyanmış parça bir daha boyanmaz (metin değişene dek). */
    private void highlight() {
        Layout l = getLayout();
        if (l == null) { postDelayed(paint, 60); return; }
        Editable t = getText();
        int[] w = wanted();
        beginBatchEdit();
        try {
            if (dirty) {
                dirty = false;
                painted.clear();
                for (Colored s : t.getSpans(0, t.length(), Colored.class)) t.removeSpan(s);
                for (Italic s : t.getSpans(0, t.length(), Italic.class)) t.removeSpan(s);
            }
            if (plain) return; // düz metin (m3u, txt, liste…): renklendirme yok → net ve hızlı
            // Çok uzaktaki parçaların renklerini bırak (bellek ve düzen hızı için).
            if (painted.cardinality() > KEEP)
                for (int k = painted.nextSetBit(0); k >= 0; k = painted.nextSetBit(k + 1))
                    if (k < w[0] - KEEP / 3 || k > w[1] + KEEP / 3) { clear(t, k); painted.clear(k); }
            int[] c = (smali ? SMALI_COLORS : markup ? MARKUP_COLORS : GENERIC_COLORS)[dark ? 1 : 0];
            Pattern p = smali ? SMALI : markup ? MARKUP : GENERIC;
            for (int k = w[0]; k <= w[1]; k++) {
                if (painted.get(k)) continue;
                painted.set(k);
                int from = chunkStart(k), to = chunkStart(k + 1);
                if (from >= to) continue;
                Matcher m = p.matcher(t.subSequence(from, to));
                while (m.find())
                    for (int g = 1; g <= c.length; g++)
                        if (m.group(g) != null) {
                            t.setSpan(new Colored(c[g - 1]), from + m.start(g), from + m.end(g), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                            if (g == 1) t.setSpan(new Italic(), from + m.start(g), from + m.end(g), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                            break;
                        }
            }
        } finally {
            endBatchEdit();
        }
    }

    private int chunkStart(int k) {
        int line = k * CHUNK + 1;
        return line > lines ? length() : lineStart(line);
    }

    private void clear(Editable t, int k) {
        int from = chunkStart(k), to = chunkStart(k + 1);
        for (Colored s : t.getSpans(from, to, Colored.class)) if (t.getSpanStart(s) >= from && t.getSpanEnd(s) <= to) t.removeSpan(s);
        for (Italic s : t.getSpans(from, to, Italic.class)) if (t.getSpanStart(s) >= from && t.getSpanEnd(s) <= to) t.removeSpan(s);
    }

    @Override protected void onScrollChanged(int x, int y, int ox, int oy) {
        super.onScrollChanged(x, y, ox, oy);
        if (getLayout() == null || paint == null || dirty) return;
        int[] w = wanted();
        if (painted.nextClearBit(w[0]) <= w[1]) { removeCallbacks(paint); post(paint); }
    }

    @Override protected void onDraw(Canvas c) {
        Layout l = getLayout();
        int x = getScrollX(), top = getScrollY(), pad = getPaddingTop();
        if (l != null) {
            // imlecin bulunduğu satır
            int at = l.getLineForOffset(Math.max(0, getSelectionStart()));
            paintBg.setColor(dark ? 0xff2c2a1c : 0xfffffae3);
            c.drawRect(x, l.getLineTop(at) + pad, x + getWidth(), l.getLineBottom(at) + pad, paintBg);
        }
        if (l != null && marked > 0 && marked <= lines) {
            int row = l.getLineForOffset(Math.min(lineStart(marked), length()));
            paintBg.setColor(dark ? 0xff3a2426 : 0xffffecec);
            c.drawRect(x, l.getLineTop(row) + pad, x + getWidth(), l.getLineBottom(row) + pad, paintBg);
        }
        super.onDraw(c);
        if (l == null) return;
        paintBg.setColor(dark ? 0xff252525 : 0xfff5f5f5);
        c.drawRect(x, top, x + gutter, top + getHeight(), paintBg);
        paintBg.setColor(dark ? 0xff3c3c3c : 0xffdddddd);
        c.drawRect(x + gutter, top, x + gutter + Math.max(1, Ui.dp(getContext(), 0.5f)), top + getHeight(), paintBg);
        CharSequence t = getText();
        // girinti kılavuz çizgileri
        float step = 4 * getPaint().measureText(" ");
        for (int line = l.getLineForVertical(top), end = l.getLineForVertical(top + getHeight()); line <= end; line++) {
            int at = lineStart(lineOf(l.getLineStart(line))), spaces = 0;
            while (at + spaces < t.length() && t.charAt(at + spaces) == ' ') spaces++;
            for (int k = 1; k < spaces / 4; k++) {
                float gx = getPaddingLeft() + k * step;
                if (gx > x + gutter) c.drawRect(gx, l.getLineTop(line) + pad, gx + 2, l.getLineBottom(line) + pad, paintBg);
            }
        }
        int first = l.getLineForVertical(top), last = l.getLineForVertical(top + getHeight());
        for (int line = first; line <= last; line++) {
            int start = l.getLineStart(line);
            int y = l.getLineBaseline(line) + pad;
            if (start == 0 || t.charAt(start - 1) == '\n') c.drawText(String.valueOf(lineOf(start)), x + gutter - Ui.dp(getContext(), 6), y, numbers);
            else c.drawText("↳", x + gutter + Ui.dp(getContext(), 2), y, mark);
        }
        thumb.draw(c, getScrollY(), range(), getHeight(), getScrollX(), getScrollY());
    }

    void wrap(boolean on) {
        setHorizontallyScrolling(!on);
        if (on) scrollTo(0, getScrollY());
        requestLayout();
        changed();
    }
}
