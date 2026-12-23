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
import java.text.Collator;
import java.text.SimpleDateFormat;

/** Bir dosya paneli: yol, geçmiş, seçim ve geri dönüştürülen satırlar. */
final class Pane extends BaseAdapter {
    final MainActivity app;
    final ListView view;
    final FrameLayout frame;
    String path, query = "";
    final ArrayDeque<String> back = new ArrayDeque<>(), forward = new ArrayDeque<>();
    final LinkedHashSet<String> sel = new LinkedHashSet<>();
    List<Engine.Item> items = new ArrayList<>();
    private List<Engine.Item> all = new ArrayList<>();
    boolean archive;
    /** Az önce eklenen adlar; yeşil gösterilir. */
    final Set<String> fresh = new HashSet<>();
    /** Geri dönüşüm kutusu açıkken içeriği; değilse null. */
    Bin.Content bin;
    private int generation;
    private SimpleDateFormat date;
    private int downX, downY, downPos;
    private boolean swiping, atTop, pulling;
    /** Parmak altında simgesi dışarı kaymış satır ve bırakınca geri girecek satır; yoksa -1. */
    private int slidPos = -1, returnPos = -1;
    private final Balloon balloon;
    /** Klasör -> {ilk satır, üstten boşluk}: geri dönünce aynı yerde durulur. */
    private final Map<String, int[]> positions = new HashMap<>();
    /** Geri dönünce, çıkılan satır kısa süre gri gösterilir. */
    private String came;

    Pane(MainActivity app, String path) {
        this.app = app;
        this.path = path;
        date = Ui.dateFormat(app);
        frame = new FrameLayout(app);
        view = new ThumbList(app);
        view.setDivider(null);
        view.setOverScrollMode(View.OVER_SCROLL_NEVER);
        view.setAdapter(this);
        frame.addView(view);
        balloon = new Balloon(app);
        frame.addView(balloon, new FrameLayout.LayoutParams(-1, Ui.dp(app, 150)));
        view.setOnItemClickListener((p, v, pos, id) -> {
            app.activate(this);
            if (pos == 0) { if (!isBin()) up(); }
            else if (!sel.isEmpty()) toggle(items.get(pos - 1).name);
            else if (isBin()) app.binChoices(this, items.get(pos - 1));
            else app.open(this, items.get(pos - 1));
        });
        view.setOnItemLongClickListener((p, v, pos, id) -> {
            app.activate(this);
            if (pos > 0) app.menu(this, items.get(pos - 1));
            return true;
        });
        // Satırı yana kaydırmak seçer.
        view.setOnTouchListener((v, e) -> {
            int x = (int) e.getX(), y = (int) e.getY();
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    app.activate(this);
                    downX = x;
                    downY = y;
                    downPos = view.pointToPosition(x, y);
                    swiping = false;
                    pulling = false;
                    View first = view.getChildAt(0);
                    atTop = view.getFirstVisiblePosition() == 0 && first != null && first.getTop() >= -2;
                    break;
                case MotionEvent.ACTION_MOVE:
                    // En üstteyken aşağı çekmek balonu sarkıtır; bırakınca yenilenir.
                    if (!pulling && !swiping && atTop && y - downY > Ui.dp(app, 20) && y - downY > 2 * Math.abs(x - downX)) {
                        pulling = true;
                        MotionEvent stop = MotionEvent.obtain(e);
                        stop.setAction(MotionEvent.ACTION_CANCEL);
                        view.onTouchEvent(stop);
                        stop.recycle();
                    }
                    if (pulling) {
                        boolean wasFull = balloon.full();
                        balloon.pull(y - downY, x);
                        if (!wasFull && balloon.full()) view.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK);
                        return true;
                    }
                    if (!swiping && downPos > 0 && Math.abs(x - downX) > Ui.dp(app, 10) && Math.abs(x - downX) > 2 * Math.abs(y - downY)) {
                        swiping = true;
                        MotionEvent cancel = MotionEvent.obtain(e);
                        cancel.setAction(MotionEvent.ACTION_CANCEL);
                        view.onTouchEvent(cancel);
                        cancel.recycle();
                        slidPos = downPos;
                        View held = view.getChildAt(downPos - view.getFirstVisiblePosition());
                        if (held != null) slide(held, true);
                    }
                    if (swiping) return true;
                    break;
                case MotionEvent.ACTION_UP:
                    if (pulling) {
                        pulling = false;
                        if (balloon.full()) {
                            view.performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY);
                            balloon.startRefresh();
                            flashReload(balloon::finishRefresh);
                        } else balloon.release();
                        return true;
                    }
                    if (swiping) {
                        swiping = false;
                        returnPos = slidPos;
                        slidPos = -1;
                        if (Math.abs(x - downX) > Ui.dp(app, 40) && downPos - 1 < items.size()) swipeSelect(downPos - 1);
                        else notifyDataSetChanged();
                        return true;
                    }
                    break;
                case MotionEvent.ACTION_CANCEL:
                    swiping = false;
                    if (slidPos >= 0) {
                        returnPos = slidPos;
                        slidPos = -1;
                        notifyDataSetChanged();
                    }
                    // Kendi gönderdiğimiz iptal olayı çekmeyi bitirmesin.
                    break;
                default:
                    break;
            }
            return false;
        });
    }

    /** Simgeyi sola, dışarı kaydırır; yazı onun yerine gelir. out=false ise geri girer. */
    private void slide(View row, boolean out) {
        if (!(row.getTag() instanceof Row)) return;
        Row h = (Row) row.getTag();
        View text = (View) h.name.getParent();
        int size = h.tile.getLayoutParams().width;
        float tileX = -(size + row.getPaddingLeft()), textX = -size;
        if (!out) {
            h.tile.setTranslationX(tileX);
            text.setTranslationX(textX);
        }
        h.tile.animate().translationX(out ? tileX : 0).setDuration(out ? 80 : 150).start();
        text.animate().translationX(out ? textX : 0).setDuration(out ? 80 : 150).start();
    }

    String parent() {
        File p = new File(path).getParentFile();
        return p == null ? "/" : p.getPath();
    }

    String child(String name) { return (path.endsWith("/") ? path : path + "/") + name; }

    boolean isBin() { return path.equals(Bin.PATH); }

    void up() {
        if (isBin()) {
            if (back.isEmpty()) go(MainActivity.STORAGE);
            else history(true);
        } else if (!path.equals("/")) go(parent());
    }

    void go(String to) {
        // Gizli (PIN kilitli) klasörse önce PIN doğrulanır, asıl gezinme ancak ondan sonra olur.
        PinLock.ensureUnlocked(app, to, () -> goUnlocked(to));
    }

    private void goUnlocked(String to) {
        if (to.equals(path)) { reload(null); return; }
        back.push(path);
        forward.clear();
        List<String> v = visited(app);
        v.remove(to);
        if (!to.equals(Bin.PATH)) v.add(0, to);
        saveVisited(app, v.size() > 50 ? v.subList(0, 50) : v);
        // Üst klasöre çıkılıyorsa bırakılan yere dönülür.
        move(to, path.startsWith(to.endsWith("/") ? to : to + "/"));
    }

    /** Gezilen klasörler, en yenisi başta. */
    static List<String> visited(android.content.Context c) {
        List<String> r = new ArrayList<>();
        for (String x : Ui.prefs(c).getString("visited", "").split("\n")) if (!x.isEmpty()) r.add(x);
        return r;
    }

    static void saveVisited(android.content.Context c, List<String> v) {
        Ui.prefs(c).edit().putString("visited", android.text.TextUtils.join("\n", v)).apply();
    }

    void history(boolean backwards) {
        ArrayDeque<String> from = backwards ? back : forward, to = backwards ? forward : back;
        if (from.isEmpty()) return;
        to.push(path);
        move(from.pop(), true);
    }

    private void move(String to, boolean restore) {
        View top = view.getChildAt(0);
        if (top != null && !items.isEmpty()) positions.put(path, new int[]{view.getFirstVisiblePosition(), top.getTop()});
        int[] at = restore ? positions.get(to) : null;
        came = null;
        String below = to.endsWith("/") ? to : to + "/";
        if (restore && path.startsWith(below)) came = path.substring(below.length()).split("/")[0];
        path = to;
        query = "";
        sel.clear();
        fresh.clear();
        all = new ArrayList<>();
        items = new ArrayList<>();
        notifyDataSetChanged();
        reload(() -> {
            if (at == null) view.setSelection(0);
            else view.setSelectionFromTop(at[0], at[1]);
            if (came != null) view.postDelayed(() -> {
                came = null;
                notifyDataSetChanged();
            }, 2000);
        });
    }

    /** Klasörü arka planda yeniden okur. */
    /** Elle yenileme: küçük resim önbelleğini temizler ve klasörü diskten yeniden okur. */
    void hardReload(Runnable after) {
        Ui.CACHE.evictAll();
        reload(after);
    }

    /** Görünür yenileme: liste kısaca soluklaşır, diskten yeniden okunur, sonra canlanır. */
    void flashReload(Runnable after) {
        Ui.CACHE.evictAll();
        view.animate().alpha(0.3f).setDuration(110).withEndAction(() -> reload(() -> {
            view.setAlpha(0.3f);
            view.animate().alpha(1f).setDuration(200).start();
            if (after != null) after.run();
        })).start();
    }

    void reload(Runnable after) {
        int g = ++generation;
        String p = path;
        date = Ui.dateFormat(app);
        Ui.IO.execute(() -> {
            Bin.Content trash = p.equals(Bin.PATH) ? Bin.load() : null;
            List<Engine.Item> list = trash != null ? trash.items : Engine.list(app, p);
            boolean inArchive = Engine.archiveOf(p) != null;
            Ui.MAIN.post(() -> {
                if (g != generation) return;
                if (Restricted.is(p) && !Restricted.granted() && (list == null || list.size() < 2)) Restricted.ask(app);
                if (list == null) {
                    if (!p.equals("/")) { path = parent(); reload(after); }
                    return;
                }
                all = list;
                bin = trash;
                archive = inArchive;
                Set<String> names = new HashSet<>();
                for (Engine.Item i : list) names.add(i.name);
                sel.retainAll(names);
                arrange();
                if (after != null) after.run();
                app.status();
            });
        });
    }

    /** Sıralar ve süzer (diske dokunmaz). */
    void arrange() {
        SharedPreferences s = Ui.prefs(app);
        boolean hidden = s.getBoolean("hidden", true), showManual = s.getBoolean("showManual", true);
        Set<String> manual = Dialogs.manualHidden(app);
        int[] chosen = Dialogs.order(app, app.side(this), path);
        boolean desc = chosen[1] == 1;
        int sort = chosen[0];
        Locale tr = new Locale("tr");
        Collator collator = Collator.getInstance(tr);
        // Önce uzantısız ad: classes.dex, classes2.dex'ten önce gelir.
        Comparator<Engine.Item> by = (a, b) -> {
            int c = natural(collator, stem(a.name), stem(b.name));
            return c != 0 ? c : natural(collator, a.name, b.name);
        };
        // APK içinde manifest, dex ve arsc dosyaları başta durur.
        if (sort == 0 && archive) by = Comparator.<Engine.Item>comparingInt(a -> apkRank(a.name)).thenComparing(by);
        if (sort == 1) by = Comparator.<Engine.Item>comparingLong(a -> a.size).thenComparing(by);
        if (sort == 2) by = Comparator.<Engine.Item>comparingLong(a -> a.time).thenComparing(by);
        if (sort == 3) by = Comparator.<Engine.Item, String>comparing(a -> ext(a.name)).thenComparing(by);
        if (desc) by = by.reversed();
        // Kutuda önce silinme dönemi; ada göre sıralama yerine en son silinen üstte durur.
        if (isBin() && bin != null) {
            Comparator<Engine.Item> when = Comparator.<Engine.Item>comparingLong(a -> bin.entries.get(a.name).when).reversed();
            by = sort == 0 ? when : Comparator.<Engine.Item, String>comparing(a -> Bin.group(bin.entries.get(a.name).when)).reversed().thenComparing(by);
        }
        java.util.function.Predicate<String> matches = filter(query, tr);
        List<Engine.Item> r = new ArrayList<>();
        for (Engine.Item i : all)
            if ((hidden || !i.name.startsWith(".")) && (showManual || !manual.contains(i.path)) && matches.test(i.name)) r.add(i);
        Comparator<Engine.Item> order = by;
        r.sort((a, b) -> !isBin() && a.dir != b.dir ? (a.dir ? -1 : 1) : order.compare(a, b));
        items = r;
        notifyDataSetChanged();
    }

    private static String stem(String n) {
        int dot = n.lastIndexOf('.');
        return dot > 0 ? n.substring(0, dot) : n;
    }

    private static int apkRank(String n) {
        if (n.equals("AndroidManifest.xml")) return 0;
        if (n.matches("classes\\d*\\.dex")) return 1;
        return n.equals("resources.arsc") ? 2 : 3;
    }

    /** "metin", "!metin" (içermeyen), "/regex" ve "!/regex" süzgeçleri. */
    private static java.util.function.Predicate<String> filter(String query, Locale tr) {
        boolean not = query.startsWith("!");
        String q = not ? query.substring(1) : query;
        if (q.isEmpty()) return n -> true;
        java.util.function.Predicate<String> p;
        if (q.startsWith("/")) {
            try {
                java.util.regex.Pattern re = java.util.regex.Pattern.compile(q.substring(1),
                        java.util.regex.Pattern.CASE_INSENSITIVE | java.util.regex.Pattern.UNICODE_CASE);
                p = n -> re.matcher(n).find();
            } catch (java.util.regex.PatternSyntaxException e) {
                return n -> false;
            }
        } else {
            String low = q.toLowerCase(tr);
            p = n -> n.toLowerCase(tr).contains(low);
        }
        return not ? p.negate() : p;
    }

    /** Sayıları değerine göre sıralar: dosya_2, dosya_10'dan önce gelir. */
    private static int natural(Collator c, String a, String b) {
        int i = 0, j = 0;
        while (i < a.length() && j < b.length()) {
            boolean digit = Character.isDigit(a.charAt(i));
            if (digit != Character.isDigit(b.charAt(j))) break;
            int x = i, y = j;
            while (x < a.length() && Character.isDigit(a.charAt(x)) == digit) x++;
            while (y < b.length() && Character.isDigit(b.charAt(y)) == digit) y++;
            String p = a.substring(i, x), q = b.substring(j, y);
            int r = digit ? new java.math.BigInteger(p).compareTo(new java.math.BigInteger(q)) : c.compare(p, q);
            if (r != 0) return r;
            i = x;
            j = y;
        }
        return c.compare(a.substring(i), b.substring(j));
    }

    /** Açık aralığın başlangıcı; yoksa null. */
    private String anchor;

    /** Kaydırmalar çift çalışır: ilki başlangıcı seçer, ikincisi aradakileri de seçip aralığı kapatır. */
    private void swipeSelect(int index) {
        String name = items.get(index).name;
        int from = -1;
        if (anchor != null && sel.contains(anchor) && !sel.contains(name))
            for (int i = 0; i < items.size(); i++)
                if (items.get(i).name.equals(anchor)) from = i;
        if (from < 0) {
            anchor = sel.contains(name) ? null : name;
            toggle(name);
            return;
        }
        for (int i = Math.min(from, index); i <= Math.max(from, index); i++) sel.add(items.get(i).name);
        anchor = null;
        notifyDataSetChanged();
        app.status();
    }

    void toggle(String name) {
        if (!sel.remove(name)) sel.add(name);
        notifyDataSetChanged();
        app.status();
    }

    static String ext(String n) {
        int d = n.lastIndexOf('.');
        return d < 0 ? "" : n.substring(d + 1).toLowerCase(Locale.ROOT);
    }

    Engine.Item find(String name) {
        for (Engine.Item i : items) if (i.name.equals(name)) return i;
        return null;
    }

    @Override public int getCount() { return items.size() + 1; }
    @Override public Object getItem(int i) { return i; }
    @Override public long getItemId(int i) { return i; }

    private static final class Row {
        TextView name, info;
        Tile tile;
    }

    private String group(int position) { return Bin.group(bin.entries.get(items.get(position - 1).name).when); }

    private TextView band(String text) {
        TextView t = Ui.text(app, text, 14, Ui.mu(app));
        t.setBackgroundColor(Ui.dark(app) ? 0xff2e2e2e : 0xffeeeeee);
        Ui.pad(t, 8, 5, 8, 5);
        return t;
    }

    /** Kutuda ilk satır bölüm başlığıdır; yeni dönem başlayan satırın üstüne de başlık gelir. */
    private boolean banded(int position) {
        return isBin() && bin != null && (position == 0 || position > 1 && !group(position).equals(group(position - 1)));
    }

    @Override public int getItemViewType(int position) { return banded(position) ? IGNORE_ITEM_VIEW_TYPE : 0; }

    @Override public View getView(int position, View convert, ViewGroup parent) {
        if (!banded(position)) return row(position, convert);
        if (position == 0) return band(items.isEmpty() ? "Kutu boş" : group(1));
        LinearLayout both = Ui.column(app);
        both.addView(band(group(position)), -1, -2);
        both.addView(row(position, null), -1, -2);
        return both;
    }

    private View row(int position, View convert) {
        Row h;
        if (convert == null) {
            h = new Row();
            LinearLayout r = Ui.row(app);
            Ui.pad(r, 5, 4, 3, 2);
            r.setMinimumHeight(Ui.dp(app, 40));
            int size = Ui.prefs(app).getInt("listSize", 0), tile = 28 + size * 6;
            h.tile = new Tile(app, tile);
            r.addView(h.tile, Ui.dp(app, tile), Ui.dp(app, tile));
            LinearLayout col = Ui.column(app);
            Ui.pad(col, 4, 0, 0, 0);
            h.name = Ui.bold(Ui.text(app, "", 13.5f + size * 1.75f, Ui.tx(app)));
            h.name.setMaxLines(Ui.prefs(app).getInt("nameLines", 2));
            h.name.setEllipsize(TextUtils.TruncateAt.END);
            h.info = Ui.text(app, "", 10 + size, Ui.mu(app));
            h.info.setSingleLine(true);
            col.addView(h.name);
            col.addView(h.info);
            r.addView(col, new LinearLayout.LayoutParams(0, -2, 1));
            r.setTag(h);
            convert = r;
        } else h = (Row) convert.getTag();
        if (position == 0) {
            h.name.setText("..");
            h.info.setVisibility(View.GONE);
            h.tile.folder();
            convert.setBackgroundColor(0);
            return convert;
        }
        Engine.Item i = items.get(position - 1);
        h.tile.animate().cancel();
        View text = (View) h.name.getParent();
        text.animate().cancel();
        int size = h.tile.getLayoutParams().width;
        h.tile.setTranslationX(position == slidPos ? -(size + convert.getPaddingLeft()) : 0);
        text.setTranslationX(position == slidPos ? -size : 0);
        if (position == returnPos) {
            returnPos = -1;
            slide(convert, false);
        }
        h.name.setText(i.name);
        h.name.setTextColor(fresh.contains(i.name) ? 0xff43a047 : Ui.tx(app));
        h.info.setVisibility(View.VISIBLE);
        h.info.setText(date.format(new Date(i.time)) + (i.dir && !i.archived ? "" : "  " + Ui.mt(i.size)));
        h.tile.show(i);
        convert.setBackgroundColor(sel.contains(i.name) ? (Ui.dark(app) ? 0xff2f6f80 : 0xff6cc8db) : i.name.equals(came) ? Ui.sel(app) : 0);
        return convert;
    }
}
