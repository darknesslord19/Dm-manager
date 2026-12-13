package com.darkneslord.dmmanager;

import android.content.Context;
import android.graphics.Canvas;
import android.view.MotionEvent;
import android.view.View;
import android.widget.ListView;

/** Sürüklenebilir tutamaçlı liste. */
class ThumbList extends ListView {
    private final Thumb thumb;

    ThumbList(Context c) {
        super(c);
        thumb = new Thumb(this);
        setVerticalScrollBarEnabled(false);
    }

    @Override protected void dispatchDraw(Canvas c) {
        super.dispatchDraw(c);
        thumb.draw(c, computeVerticalScrollOffset(), computeVerticalScrollRange(), computeVerticalScrollExtent(), 0, 0);
    }

    @Override public boolean dispatchTouchEvent(MotionEvent e) {
        if (thumb.touch(e, this::jump)) return true;
        return super.dispatchTouchEvent(e);
    }

    private void jump(float fraction) {
        View first = getChildAt(0);
        if (first == null || getHeight() == 0) return;
        int total = 0;
        for (int i = 0; i < getChildCount(); i++) total += getChildAt(i).getHeight();
        float row = total / (float) getChildCount();
        float position = fraction * Math.max(0, getCount() - getHeight() / row);
        int index = (int) position;
        setSelectionFromTop(index, -Math.round((position - index) * row));
    }
}
