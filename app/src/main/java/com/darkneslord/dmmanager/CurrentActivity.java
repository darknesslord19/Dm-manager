package com.darkneslord.dmmanager;

import android.accessibilityservice.AccessibilityService;
import android.content.*;
import android.content.pm.*;
import android.graphics.PixelFormat;
import android.graphics.Typeface;
import android.view.*;
import android.widget.*;
import java.util.*;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Geçerli etkinlik: öndeki uygulamanın paket ve etkinlik (Activity) adını sürüklenebilir küçük bir
 * pencerede gösterir. DM Düzen inceleyici erişilebilirlik hizmetinin pencere olaylarını kullanır;
 * ek izin istemez. Görülen etkinlikler geçmişe yazılır (cihazda kalır).
 */
final class CurrentActivity {
    private final AccessibilityService service;
    private final WindowManager windows;
    private final PackageManager pm;
    private final Map<String, Boolean> isActivity = new HashMap<>();
    private LinearLayout card;
    private WindowManager.LayoutParams params;
    private TextView app, pkg, cls;
    private String curPkg = "", curCls = "";
    private boolean small;

    CurrentActivity(AccessibilityService s) {
        service = s;
        windows = s.getSystemService(WindowManager.class);
        pm = s.getPackageManager();
    }

    static boolean enabled(Context c) { return Ui.prefs(c).getBoolean("caOn", false); }

    static void setEnabled(Context c, boolean on) { Ui.prefs(c).edit().putBoolean("caOn", on).apply(); }

    /** Pencere olayı: bir Activity'ye geçildiyse göster ve geçmişe yaz. */
    void onWindow(String p, String c) {
        if (p == null || c == null || c.isEmpty()) return;
        String key = p + "/" + c;
        Boolean real = isActivity.get(key);
        if (real == null) {
            try { pm.getActivityInfo(new ComponentName(p, c), 0); real = true; } catch (Exception e) { real = false; }
            isActivity.put(key, real);
        }
        if (!real) return;
        if (p.equals(curPkg) && c.equals(curCls)) return;
        curPkg = p;
        curCls = c;
        remember(service, p, c);
        refresh();
    }

    void show() {
        if (card != null) { refresh(); return; }
        int dark = 0xee1f2329;
        card = Ui.column(service);
        card.setBackground(Ui.round(dark, Ui.dp(service, 12)));
        Ui.pad(card, 12, 8, 6, 8);
        LinearLayout top = Ui.row(service);
        app = Ui.text(service, "", 13, 0xffffffff);
        app.setTypeface(Typeface.DEFAULT_BOLD);
        app.setSingleLine(true);
        top.addView(app, new LinearLayout.LayoutParams(0, -2, 1));
        top.addView(button("⧉", "Paket/etkinliği kopyala", () -> copy(curPkg + "/" + curCls)));
        top.addView(button("☰", "Geçmiş", this::openHistory));
        top.addView(button("–", "Küçült", () -> { small = !small; refresh(); }));
        top.addView(button("×", "Kapat", () -> { setEnabled(service, false); hide(); }));
        card.addView(top);
        pkg = line(0xff9ccc65);
        cls = line(0xff64b5f6);
        card.addView(pkg);
        card.addView(cls);
        params = new WindowManager.LayoutParams(Ui.dp(service, 300), -2, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN, PixelFormat.TRANSLUCENT);
        params.gravity = Gravity.TOP | Gravity.LEFT;
        params.x = Ui.prefs(service).getInt("caX", Ui.dp(service, 12));
        params.y = Ui.prefs(service).getInt("caY", Ui.dp(service, 90));
        drag(card);
        windows.addView(card, params);
        refresh();
    }

    void hide() {
        if (card != null) try { windows.removeView(card); } catch (Exception ignored) { }
        card = null;
    }

    private TextView line(int color) {
        TextView t = Ui.text(service, "", 12, color);
        t.setTypeface(Typeface.MONOSPACE);
        Ui.pad(t, 0, 3, 6, 3);
        // dokununca o satırı kopyala
        t.setOnClickListener(v -> copy(((TextView) v).getText().toString()));
        return t;
    }

    private TextView button(String label, String desc, Runnable run) {
        TextView b = Ui.text(service, label, 17, 0xffdddddd);
        b.setGravity(Gravity.CENTER);
        b.setContentDescription(desc);
        b.setOnClickListener(v -> run.run());
        b.setLayoutParams(new LinearLayout.LayoutParams(Ui.dp(service, 32), Ui.dp(service, 30)));
        return b;
    }

    private void refresh() {
        if (card == null) return;
        String label = curPkg;
        try { label = pm.getApplicationLabel(pm.getApplicationInfo(curPkg, 0)).toString(); } catch (Exception ignored) { }
        app.setText(curPkg.isEmpty() ? "Bir uygulamaya geç…" : label);
        pkg.setText(curPkg);
        cls.setText(shortName(curPkg, curCls));
        pkg.setVisibility(small || curPkg.isEmpty() ? View.GONE : View.VISIBLE);
        cls.setVisibility(curCls.isEmpty() ? View.GONE : View.VISIBLE);
    }

    /** Paketin içindeki sınıflar ".Ad" diye kısaltılır (am start biçimi). */
    static String shortName(String p, String c) {
        return c.startsWith(p + ".") ? c.substring(p.length()) : c;
    }

    private void drag(View v) {
        final float[] start = new float[2];
        final int[] origin = new int[2];
        final boolean[] moved = new boolean[1];
        v.setOnTouchListener((view, e) -> {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    start[0] = e.getRawX(); start[1] = e.getRawY();
                    origin[0] = params.x; origin[1] = params.y;
                    moved[0] = false;
                    return true;
                case MotionEvent.ACTION_MOVE:
                    float dx = e.getRawX() - start[0], dy = e.getRawY() - start[1];
                    if (!moved[0] && Math.hypot(dx, dy) < Ui.dp(service, 8)) return false;
                    moved[0] = true;
                    params.x = origin[0] + Math.round(dx);
                    params.y = origin[1] + Math.round(dy);
                    windows.updateViewLayout(card, params);
                    return true;
                case MotionEvent.ACTION_UP:
                    if (moved[0]) Ui.prefs(service).edit().putInt("caX", params.x).putInt("caY", params.y).apply();
                    return moved[0];
            }
            return false;
        });
        // alt görünümler dokunmayı yutmasın diye sürükleme onlara da bağlanır
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) {
            View child = ((ViewGroup) v).getChildAt(i);
            if (child instanceof ViewGroup) drag(child);
        }
    }

    private void copy(String text) {
        if (text == null || text.isEmpty() || text.equals("/")) return;
        service.getSystemService(ClipboardManager.class).setPrimaryClip(ClipData.newPlainText("Etkinlik", text));
        Ui.toast(service, "Kopyalandı: " + text);
    }

    private void openHistory() {
        service.startActivity(new Intent(service, CurrentActivityActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
    }

    // ---- Geçmiş ----

    static final int MAX = 300;

    static void remember(Context c, String p, String cls) {
        try {
            JSONArray old = history(c), out = new JSONArray();
            out.put(new JSONObject().put("p", p).put("c", cls).put("t", System.currentTimeMillis()));
            for (int i = 0; i < old.length() && out.length() < MAX; i++) {
                JSONObject o = old.getJSONObject(i);
                if (!(o.optString("p").equals(p) && o.optString("c").equals(cls))) out.put(o);
            }
            Ui.prefs(c).edit().putString("caHistory", out.toString()).apply();
        } catch (Exception ignored) { }
    }

    static JSONArray history(Context c) {
        try { return new JSONArray(Ui.prefs(c).getString("caHistory", "[]")); } catch (Exception e) { return new JSONArray(); }
    }

    static void clear(Context c) { Ui.prefs(c).edit().remove("caHistory").apply(); }
}
