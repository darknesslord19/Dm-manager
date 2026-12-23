package com.darkneslord.dmmanager;

import android.content.Context;
import android.view.*;
import android.widget.*;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Editörün altındaki işlev çubuğu, MT Manager'daki gibi çekmeceli:
 * kapalıyken tek satır (yatay kayar); yukarı çekince grup sekmeleri ve tüm düğmeler 8 sütunlu ızgarada açılır;
 * açıkken sağa/sola kaydırmak grubu değiştirir, aşağı çekmek kapatır.
 */
final class FuncBarView extends LinearLayout {
    interface Host {
        void action(JSONObject item, boolean longPress);
        void edit();
    }

    private final Host host;
    private final int slop, columns = 8;
    private boolean open;
    private float downX, downY;
    private boolean decided, vertical;

    FuncBarView(Context c, Host host) {
        super(c);
        this.host = host;
        setOrientation(VERTICAL);
        slop = ViewConfiguration.get(c).getScaledTouchSlop() * 2;
        open = Ui.prefs(c).getBoolean("fbOpen", false);
        build();
    }

    private int bg() { return Ui.dark(getContext()) ? 0xff252525 : 0xffffffff; }

    void build() {
        removeAllViews();
        setBackgroundColor(bg());
        Context c = getContext();
        List<FuncBar.Group> groups = FuncBar.groups(c);
        int cur = FuncBar.current(c, groups.size());
        JSONArray items = groups.get(cur).items;
        // tutamaç çizgisi (çekilebileceğini gösterir)
        View grip = new View(c);
        grip.setBackground(Ui.round(Ui.dark(c) ? 0xff555555 : 0xffcccccc, Ui.dp(c, 2)));
        LayoutParams gp = new LayoutParams(Ui.dp(c, 28), Ui.dp(c, 3));
        gp.gravity = Gravity.CENTER_HORIZONTAL;
        gp.topMargin = Ui.dp(c, 2);
        addView(grip, gp);
        if (!open) {
            LinearLayout bar = Ui.row(c);
            HorizontalScrollView scroll = new HorizontalScrollView(c);
            scroll.setHorizontalScrollBarEnabled(false);
            LinearLayout row = Ui.row(c);
            int w = getResources().getDisplayMetrics().widthPixels / columns;
            for (int i = 0; i < items.length(); i++) {
                JSONObject o = items.optJSONObject(i);
                if (o != null) row.addView(button(o, w), -2, -1);
            }
            scroll.addView(row, -2, -1);
            bar.addView(scroll, new LayoutParams(0, -1, 1));
            TextView more = cell("⋯", Ui.mu(c));
            more.setContentDescription("İşlev çubuğu grupları");
            more.setOnClickListener(v -> groupMenu());
            bar.addView(more, Ui.dp(c, 40), -1);
            addView(bar, -1, Ui.dp(c, 35));
            return;
        }
        // sekmeler
        HorizontalScrollView ts = new HorizontalScrollView(c);
        ts.setHorizontalScrollBarEnabled(false);
        LinearLayout tabs = Ui.row(c);
        for (int i = 0; i < groups.size(); i++) {
            int k = i;
            TextView t = Ui.text(c, groups.get(i).name, 12, i == cur ? Ui.accent(c) : Ui.mu(c));
            t.setGravity(Gravity.CENTER);
            Ui.pad(t, 14, 0, 14, 0);
            if (i == cur) {
                android.graphics.drawable.GradientDrawable line = new android.graphics.drawable.GradientDrawable();
                line.setColor(Ui.accent(c));
                android.graphics.drawable.LayerDrawable d = new android.graphics.drawable.LayerDrawable(new android.graphics.drawable.Drawable[]{line});
                d.setLayerInset(0, Ui.dp(c, 8), Ui.dp(c, 26), Ui.dp(c, 8), 0);
                t.setBackground(d);
            }
            t.setOnClickListener(v -> switchTo(k));
            tabs.addView(t, -2, Ui.dp(c, 28));
        }
        ts.addView(tabs);
        LayoutParams tp = new LayoutParams(-2, -2);
        tp.gravity = Gravity.CENTER_HORIZONTAL;
        addView(ts, tp);
        // ızgara
        LinearLayout grid = Ui.column(c);
        LinearLayout row = null;
        int count = items.length() + 1;
        for (int i = 0; i < count; i++) {
            if (i % columns == 0) { row = Ui.row(c); grid.addView(row, -1, Ui.dp(c, 36)); }
            View cell;
            if (i < items.length()) {
                JSONObject o = items.optJSONObject(i);
                cell = o == null ? new View(c) : button(o, 0);
            } else {
                TextView more = cell("…", Ui.mu(c));
                more.setContentDescription("İşlev çubuğunu düzenle");
                more.setOnClickListener(v -> host.edit());
                cell = more;
            }
            row.addView(cell, new LayoutParams(0, -1, 1));
        }
        for (int i = count; i % columns != 0; i++) row.addView(new View(c), new LayoutParams(0, -1, 1));
        ScrollView sv = new ScrollView(c);
        sv.addView(grid);
        int maxH = getResources().getDisplayMetrics().heightPixels / 3;
        int rows = (count + columns - 1) / columns;
        addView(sv, -1, Math.min(maxH, rows * Ui.dp(c, 36)));
    }

    private TextView cell(String label, int color) {
        TextView t = Ui.text(getContext(), label, 16, color);
        t.setGravity(Gravity.CENTER);
        t.setSingleLine(true);
        t.setEllipsize(android.text.TextUtils.TruncateAt.END);
        Ui.ripple(t);
        return t;
    }

    private TextView button(JSONObject o, int minWidth) {
        TextView t = cell(o.optString("b", "?"), Ui.tx(getContext()));
        if (minWidth > 0) { t.setMinWidth(minWidth); Ui.pad(t, 6, 0, 6, 0); }
        else Ui.pad(t, 2, 0, 2, 0);
        t.setOnClickListener(v -> host.action(o, false));
        t.setOnLongClickListener(v -> {
            if (o.optInt("g", FuncBar.NONE) == FuncBar.NONE) return false;
            host.action(o, true);
            return true;
        });
        return t;
    }

    private void groupMenu() {
        List<FuncBar.Group> groups = FuncBar.groups(getContext());
        List<String> names = new java.util.ArrayList<>();
        for (FuncBar.Group g : groups) names.add(g.name);
        names.add("Çekmeceyi aç");
        names.add("İşlev çubuğunu düzenle");
        Ui.list(getContext(), "İşlev çubuğu", names, k -> {
            if (k == groups.size()) setOpen(true);
            else if (k == groups.size() + 1) host.edit();
            else switchTo(k);
        });
    }

    private void switchTo(int k) {
        FuncBar.setCurrent(getContext(), k);
        build();
    }

    void setOpen(boolean on) {
        if (open == on) return;
        open = on;
        Ui.prefs(getContext()).edit().putBoolean("fbOpen", on).apply();
        build();
    }

    // ---- çekme hareketleri ----

    @Override public boolean onInterceptTouchEvent(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downX = e.getRawX(); downY = e.getRawY(); decided = false;
                return false;
            case MotionEvent.ACTION_MOVE:
                if (decided) return true;
                float dx = e.getRawX() - downX, dy = e.getRawY() - downY;
                if (Math.abs(dy) > slop && Math.abs(dy) > Math.abs(dx) * 1.3f) { decided = true; vertical = true; return true; }
                // açıkken yatay kaydırma grubu değiştirir (kapalıyken satır kendi kayar)
                if (open && Math.abs(dx) > slop && Math.abs(dx) > Math.abs(dy) * 1.3f) { decided = true; vertical = false; return true; }
                return false;
        }
        return false;
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        int a = e.getActionMasked();
        if (a == MotionEvent.ACTION_DOWN) { downX = e.getRawX(); downY = e.getRawY(); decided = false; return true; }
        if (a == MotionEvent.ACTION_MOVE && !decided) {
            float dx = e.getRawX() - downX, dy = e.getRawY() - downY;
            if (Math.abs(dy) > slop || Math.abs(dx) > slop) { decided = true; vertical = Math.abs(dy) >= Math.abs(dx); }
        }
        if (a == MotionEvent.ACTION_UP && decided) {
            float dx = e.getRawX() - downX, dy = e.getRawY() - downY;
            if (vertical) setOpen(dy < 0);
            else {
                List<FuncBar.Group> groups = FuncBar.groups(getContext());
                int cur = FuncBar.current(getContext(), groups.size());
                int next = dx < 0 ? cur + 1 : cur - 1;
                if (next >= 0 && next < groups.size()) switchTo(next);
            }
            decided = false;
        }
        return true;
    }
}
