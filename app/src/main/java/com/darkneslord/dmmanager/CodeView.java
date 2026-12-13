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
import android.text.style.ForegroundColorSpan;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Satır numaralı, görünen kısmı renklendirilen kod alanı. */
final class CodeView extends EditText {
    private static final Pattern TOKENS = Pattern.compile(
            "(<!--.*?-->|/\\*.*?\\*/|//[^\\n]*|(?m:^\\s*#[^\\n]*))|(\"(?:[^\"\\\\\\n]|\\\\.)*\")|(</?[\\w:.\\-]+|/?>)"
            + "|\\b(abstract|boolean|break|case|catch|class|const|continue|default|do|double|else|extends|false|final|finally|float|for|function|if|implements|import|int|interface|let|long|new|null|package|private|protected|public|return|static|super|switch|this|throw|throws|true|try|var|void|while)\\b|\\b(\\d+)\\b", Pattern.DOTALL);
    private static final int[] COLORS = {0xff6a9955, 0xffce9178, 0xff4ec9b0, 0xff569cd6, 0xffb5cea8};
    private static final class Colored extends ForegroundColorSpan { Colored(int c) { super(c); } }

    private final Paint numbers = new Paint(Paint.ANTI_ALIAS_FLAG), strip = new Paint();
    private int gutter, paintedFrom = -1, paintedTo = -1;
    private final Runnable paint = this::highlight;

    CodeView(Context c) {
        super(c);
        setTypeface(Typeface.MONOSPACE);
        setTextSize(12);
        setTextColor(0xffd4d4d4);
        setBackgroundColor(0xff1e1e1e);
        setGravity(Gravity.TOP | Gravity.START);
        setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        setImeOptions(android.view.inputmethod.EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        setHorizontallyScrolling(true);
        strip.setColor(0xff1e1e1e);
        numbers.setTypeface(Typeface.MONOSPACE);
        numbers.setColor(0xff858585);
        numbers.setTextAlign(Paint.Align.RIGHT);
    }

    void changed() {
        paintedFrom = -1;
        int lines = 1;
        CharSequence t = getText();
        for (int i = 0; i < t.length(); i++) if (t.charAt(i) == '\n') lines++;
        numbers.setTextSize(getTextSize());
        gutter = (int) numbers.measureText(String.valueOf(lines)) + Ui.dp(getContext(), 14);
        setPadding(gutter, Ui.dp(getContext(), 4), Ui.dp(getContext(), 8), Ui.dp(getContext(), 24));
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
        Editable t = getText();
        for (Colored s : t.getSpans(0, t.length(), Colored.class)) t.removeSpan(s);
        Matcher m = TOKENS.matcher(t.subSequence(from, to));
        while (m.find())
            for (int g = 1; g <= 5; g++)
                if (m.group(g) != null) {
                    t.setSpan(new Colored(COLORS[g - 1]), from + m.start(), from + m.end(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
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
        super.onDraw(c);
        Layout l = getLayout();
        if (l == null) return;
        int x = getScrollX(), top = getScrollY();
        c.drawRect(x, top, x + gutter - Ui.dp(getContext(), 4), top + getHeight(), strip);
        CharSequence t = getText();
        int first = l.getLineForVertical(top), last = l.getLineForVertical(top + getHeight());
        int number = 1;
        for (int i = 0, end = l.getLineStart(first); i < end; i++) if (t.charAt(i) == '\n') number++;
        for (int line = first; line <= last; line++) {
            int start = l.getLineStart(line);
            boolean begins = start == 0 || t.charAt(start - 1) == '\n';
            if (line > first && begins) number++;
            if (begins) c.drawText(String.valueOf(number), x + gutter - Ui.dp(getContext(), 8), l.getLineBaseline(line) + getPaddingTop(), numbers);
        }
    }

    void wrap(boolean on) {
        setHorizontallyScrolling(!on);
        if (on) scrollTo(0, getScrollY());
        requestLayout();
        changed();
    }
}
