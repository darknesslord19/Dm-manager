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
    /** Gruplar: yorum, metin, tür, yönerge, erişim sözcüğü, komut, sayı. */
    private static final Pattern SMALI = Pattern.compile(
            "(#[^\\n]*)|(\"(?:[^\"\\\\\\n]++|\\\\.)*+\")|(\\[*L[\\w$\\-]+(?:/[\\w$\\-]+)*;|\\[+[ZBSCIJFD])"
            + "|((?<![\\w$])\\.(?:end [a-z\\-]+|[a-z][a-z\\-]*))"
            + "|(?<![\\w$/\\->])(public|private|protected|static|final|abstract|synthetic|constructor|system|runtime|build|interface|enum|bridge|varargs|declared-synchronized|synchronized|transient|volatile|native|value)(?![\\w$\\-(:])"
            + "|(?m:^[ \\t]*((?:invoke|const|move|return|iget|iput|sget|sput|if|goto|new|check|instance|throw|aget|aput|add|sub|mul|div|rem|and|or|xor|shl|shr|ushr|cmp[lg]?|array|fill|filled|monitor|packed|sparse|neg|not|int|long|float|double|nop|rsub)(?:[\\-/][\\w\\-/]*)?)(?![\\w.]))"
            + "|((?<![\\w$])-?0x[0-9a-fA-F]+[LlSst]?|(?<![\\w$])\\d+\\b)");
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
    private static final int[][] SMALI_COLORS = {
            {0xff8c8c8c, 0xff067d17, 0xff808000, 0xff800000, 0xff0b1c9c, 0xff6a1b9a, 0xff1750eb},
            {0xff7f8b7f, 0xff6aab73, 0xffbbb529, 0xffe06c75, 0xff6c95eb, 0xffc792ea, 0xff6897bb}};
    private static final class Colored extends ForegroundColorSpan { Colored(int c) { super(c); } }

    private final Paint numbers = new Paint(Paint.ANTI_ALIAS_FLAG), mark = new Paint(Paint.ANTI_ALIAS_FLAG), paintBg = new Paint();
    private final boolean dark;
    boolean smali, markup;
    /** Her satırın başladığı konum. */
    private int[] starts = new int[64];
    private int lines = 1, gutter, paintedFrom = -1, paintedTo = -1;
    private final Runnable paint = this::highlight;
    private Thumb thumb;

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
    }

    private int range() { return getLayout() == null ? 0 : getLayout().getHeight() + getPaddingTop() + getPaddingBottom(); }

    @Override public boolean onTouchEvent(android.view.MotionEvent e) {
        if (thumb.touch(e, f -> scrollTo(getScrollX(), Math.round(f * Math.max(0, range() - getHeight()))))) return true;
        return super.onTouchEvent(e);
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
        paintedFrom = -1;
        CharSequence t = getText();
        lines = 1;
        for (int i = 0; i < t.length(); i++) if (t.charAt(i) == '\n') {
            if (lines == starts.length) starts = Arrays.copyOf(starts, lines * 2);
            starts[lines++] = i + 1;
        }
        numbers.setTextSize(getTextSize());
        mark.setTextSize(getTextSize() * 0.7f);
        gutter = Math.max(Ui.dp(getContext(), 56), (int) numbers.measureText(String.valueOf(lines)) + Ui.dp(getContext(), 14));
        setPadding(gutter + Ui.dp(getContext(), 12), 0, Ui.dp(getContext(), 8), Ui.dp(getContext(), 24));
        removeCallbacks(paint);
        postDelayed(paint, 120);
    }

    /** Yalnızca görünen satırlar (ve biraz çevresi) renklendirilir. */
    private void highlight() {
        Layout l = getLayout();
        if (l == null) { postDelayed(paint, 60); return; }
        int first = Math.max(0, l.getLineForVertical(getScrollY()) - 60);
        int last = Math.min(l.getLineCount() - 1, l.getLineForVertical(getScrollY() + getHeight()) + 60);
        int from = l.getLineStart(first), to = l.getLineEnd(last);
        // Sarılmış bir satırın ortasından başlamak yorum ve metinleri bozar.
        from = lineStart(lineOf(from));
        Editable t = getText();
        for (Colored s : t.getSpans(0, t.length(), Colored.class)) t.removeSpan(s);
        for (Italic s : t.getSpans(0, t.length(), Italic.class)) t.removeSpan(s);
        int[] c = (smali ? SMALI_COLORS : markup ? MARKUP_COLORS : GENERIC_COLORS)[dark ? 1 : 0];
        Matcher m = (smali ? SMALI : markup ? MARKUP : GENERIC).matcher(t.subSequence(from, to));
        while (m.find())
            for (int g = 1; g <= c.length; g++)
                if (m.group(g) != null) {
                    t.setSpan(new Colored(c[g - 1]), from + m.start(g), from + m.end(g), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    if (g == 1) t.setSpan(new Italic(), from + m.start(g), from + m.end(g), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    break;
                }
        paintedFrom = first + 30;
        paintedTo = last - 30;
    }

    @Override protected void onScrollChanged(int x, int y, int ox, int oy) {
        super.onScrollChanged(x, y, ox, oy);
        Layout l = getLayout();
        if (l == null || paint == null) return;
        if (l.getLineForVertical(y) < paintedFrom || l.getLineForVertical(y + getHeight()) > paintedTo) {
            removeCallbacks(paint);
            postDelayed(paint, 40);
        }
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
