package com.darkneslord.dmmanager;

import android.accessibilityservice.AccessibilityService;
import android.graphics.*;
import android.view.*;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.*;
import java.util.*;

/** Düzen inceleyici: öndeki uygulamanın görünüm ağacını erişilebilirlik hizmetiyle okur. */
public class InspectorService extends AccessibilityService {
    static InspectorService running;
    private WindowManager windows;
    private View button, layer;
    private String packageName = "", activity = "";
    CurrentActivity current;

    private static final class Node {
        Rect bounds = new Rect();
        String type, id, text, description, flags;
        int depth;
    }

    @Override protected void onServiceConnected() {
        running = this;
        windows = getSystemService(WindowManager.class);
        current = new CurrentActivity(this);
        // Hizmet "Geçerli etkinlik" için açıldıysa inceleme düğmesi çıkmaz.
        if (Ui.prefs(this).getBoolean("inspOn", true)) show();
        if (CurrentActivity.enabled(this)) current.show();
    }

    @Override public void onAccessibilityEvent(AccessibilityEvent e) {
        if (e.getEventType() != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED || e.getPackageName() == null) return;
        String p = e.getPackageName().toString();
        if (current != null && CurrentActivity.enabled(this)) current.onWindow(p, e.getClassName() == null ? null : e.getClassName().toString());
        if (p.equals(getPackageName()) && layer != null) return;
        packageName = p;
        activity = String.valueOf(e.getClassName());
    }

    @Override public void onInterrupt() { }

    @Override public boolean onUnbind(android.content.Intent i) {
        close();
        if (current != null) current.hide();
        if (button != null) windows.removeView(button);
        button = null;
        running = null;
        return false;
    }

    private WindowManager.LayoutParams params(int w, int h) {
        WindowManager.LayoutParams p = new WindowManager.LayoutParams(w, h, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS, PixelFormat.TRANSLUCENT);
        p.gravity = Gravity.TOP | Gravity.LEFT;
        return p;
    }

    /** Yüzen düğme: dokununca ekranı inceler, sürüklenince taşınır. */
    void show() {
        if (button != null) return;
        ImageView b = new ImageView(this);
        b.setImageDrawable(Ui.icon(this, R.drawable.g_layers, 0xffffffff));
        b.setBackground(Ui.round(0xdd1e88e5, Ui.dp(this, 26)));
        b.setContentDescription("Düzeni incele");
        Ui.pad(b, 12, 12, 12, 12);
        WindowManager.LayoutParams p = params(Ui.dp(this, 52), Ui.dp(this, 52));
        p.x = Ui.dp(this, 8);
        p.y = Ui.dp(this, 160);
        b.setOnTouchListener(new View.OnTouchListener() {
            private float x0, y0;
            private int left, top;
            private boolean moved, held;
            private final Runnable hold = () -> { held = true; hideButton(); };

            @Override public boolean onTouch(View v, MotionEvent e) {
                float dx = e.getRawX() - x0, dy = e.getRawY() - y0;
                if (e.getActionMasked() == MotionEvent.ACTION_DOWN) {
                    // uzun bas: düğmeyi kapat
                    held = false;
                    v.postDelayed(hold, 700);
                    x0 = e.getRawX();
                    y0 = e.getRawY();
                    left = p.x;
                    top = p.y;
                    moved = false;
                } else if (e.getActionMasked() == MotionEvent.ACTION_MOVE && (moved || Math.hypot(dx, dy) > Ui.dp(v.getContext(), 10))) {
                    v.removeCallbacks(hold);
                    if (held) return true;
                    moved = true;
                    p.x = left + Math.round(dx);
                    p.y = top + Math.round(dy);
                    windows.updateViewLayout(v, p);
                } else if (e.getActionMasked() == MotionEvent.ACTION_UP) {
                    v.removeCallbacks(hold);
                    if (!moved && !held) inspect();
                } else if (e.getActionMasked() == MotionEvent.ACTION_CANCEL) v.removeCallbacks(hold);
                return true;
            }
        });
        button = b;
        windows.addView(button, p);
    }

    private void walk(AccessibilityNodeInfo n, int depth, List<Node> out) {
        if (n == null || out.size() > 3000) return;
        Node x = new Node();
        n.getBoundsInScreen(x.bounds);
        x.type = String.valueOf(n.getClassName());
        x.id = n.getViewIdResourceName() == null ? "" : n.getViewIdResourceName();
        x.text = n.getText() == null ? "" : n.getText().toString();
        x.description = n.getContentDescription() == null ? "" : n.getContentDescription().toString();
        x.flags = (n.isClickable() ? "tıklanır " : "") + (n.isLongClickable() ? "uzun-basılır " : "") + (n.isScrollable() ? "kaydırılır " : "")
                + (n.isEditable() ? "düzenlenir " : "") + (n.isCheckable() ? "işaretlenir " : "") + (n.isEnabled() ? "" : "devre-dışı");
        x.depth = depth;
        out.add(x);
        for (int i = 0; i < n.getChildCount(); i++) walk(n.getChild(i), depth + 1, out);
    }

    private void inspect() {
        List<Node> nodes = new ArrayList<>();
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null) { Ui.toast(this, "Ekran okunamadı"); return; }
        if (root.getPackageName() != null) packageName = root.getPackageName().toString();
        walk(root, 0, nodes);
        close();
        FrameLayout f = new FrameLayout(this);
        TextView info = Ui.text(this, "", 12, 0xffffffff);
        Node[] chosen = new Node[1];
        View drawing = new View(this) {
            private final Paint paint = new Paint();
            private final int[] origin = new int[2];

            @Override protected void onDraw(Canvas c) {
                getLocationOnScreen(origin);
                c.translate(-origin[0], -origin[1]);
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(2);
                paint.setColor(0xaa42a5f5);
                for (Node n : nodes) c.drawRect(n.bounds, paint);
                if (chosen[0] == null) return;
                paint.setStrokeWidth(6);
                paint.setColor(0xffff5252);
                c.drawRect(chosen[0].bounds, paint);
            }
        };
        drawing.setBackgroundColor(0x33000000);
        drawing.setOnTouchListener((v, e) -> {
            if (e.getActionMasked() != MotionEvent.ACTION_DOWN) return true;
            int x = (int) e.getRawX(), y = (int) e.getRawY();
            Node best = null;
            for (Node n : nodes)
                if (n.bounds.contains(x, y) && (best == null || area(n.bounds) <= area(best.bounds))) best = n;
            chosen[0] = best;
            if (best != null) info.setText(describe(best));
            drawing.invalidate();
            return true;
        });
        f.addView(drawing, -1, -1);
        LinearLayout panel = Ui.column(this);
        panel.setBackgroundColor(0xee202020);
        Ui.pad(panel, 12, 8, 12, 8);
        info.setText(packageName + "\n" + activity + "\n" + nodes.size() + " öğe. İncelemek için bir öğeye dokun.");
        ScrollView sv = new ScrollView(this);
        sv.addView(info);
        panel.addView(sv, -1, Ui.dp(this, 130));
        LinearLayout bar = Ui.row(this);
        bar.addView(action("Kopyala", () -> Dialogs.copy(this, "Öğe", info.getText())));
        bar.addView(action("Ağacı kopyala", () -> {
            StringBuilder s = new StringBuilder(packageName + "\n" + activity + "\n");
            for (Node n : nodes) {
                for (int i = 0; i < Math.min(n.depth, 30); i++) s.append("  ");
                s.append(n.type).append(' ').append(n.id).append(' ').append(n.text).append(' ').append(n.bounds.toShortString()).append('\n');
                if (s.length() > 200000) break;
            }
            Dialogs.copy(this, "Görünüm ağacı", s);
        }));
        bar.addView(action("Kapat", this::close));
        bar.addView(action("Düğmeyi kapat", () -> { close(); hideButton(); }));
        panel.addView(bar);
        FrameLayout.LayoutParams bottom = new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM);
        bottom.bottomMargin = Ui.dp(this, 48);
        f.addView(panel, bottom);
        layer = f;
        windows.addView(layer, params(-1, -1));
    }

    private static long area(Rect r) { return (long) r.width() * r.height(); }

    private String describe(Node n) {
        float d = getResources().getDisplayMetrics().density;
        return "Sınıf: " + n.type + "\nKimlik: " + n.id + "\nMetin: " + n.text + "\nAçıklama: " + n.description
                + "\nSınırlar: " + n.bounds.toShortString() + "\nBoyut: " + Math.round(n.bounds.width() / d) + " × " + Math.round(n.bounds.height() / d) + " dp"
                + "\nDerinlik: " + n.depth + "\nÖzellikler: " + n.flags + "\nPaket: " + packageName;
    }

    private TextView action(String label, Runnable run) {
        TextView t = Ui.text(this, label, 14, 0xff64b5f6);
        Ui.pad(t, 12, 10, 12, 10);
        t.setOnClickListener(v -> run.run());
        return t;
    }

    /** Yüzen düğmeyi kaldırır; Araçlar > Düzen inceleyici ile geri gelir. */
    void hideButton() {
        if (button != null) try { windows.removeView(button); } catch (Exception ignored) { }
        button = null;
        Ui.prefs(this).edit().putBoolean("inspOn", false).apply();
        Ui.toast(this, "İnceleme düğmesi kapatıldı. Tekrar açmak için: Araçlar › Düzen inceleyici");
    }

    private void close() {
        if (layer != null) windows.removeView(layer);
        layer = null;
    }
}
