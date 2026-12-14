package com.darkneslord.dmmanager;

import android.app.Activity;
import android.app.AlertDialog;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import com.android.tools.smali.dexlib2.HiddenApiRestriction;
import com.android.tools.smali.dexlib2.Opcode;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

/** Dex araması: sınıflar bütün çekirdeklerde birlikte taranır, ilerleme görünür ve durdurulabilir. */
final class DexSearch {
    private DexSearch() { }

    /** Bu kadar sonuçtan sonra "devam edilsin mi" diye sorulur. */
    private static final int ASK = 1000;

    /** Bir sınıfı inceler; eşleşme yoksa null. weight: sayaca eklenecek sonuç sayısı. */
    interface Scan<T> { T scan(String type) throws Exception; }
    interface Weight<T> { int of(T hit); }

    static <T> void run(Activity a, List<String> scope, int limit, Scan<T> scan, Weight<T> weight, Consumer<List<T>> done) {
        AtomicInteger next = new AtomicInteger(), read = new AtomicInteger(), found = new AtomicInteger(), hits = new AtomicInteger();
        AtomicBoolean stop = new AtomicBoolean(), asked = new AtomicBoolean();
        Object gate = new Object();
        boolean[] paused = {false};
        Object[] out = new Object[scope.size()];
        Throwable[] fail = {null};

        LinearLayout box = Ui.row(a);
        Ui.pad(box, 24, 20, 24, 12);
        box.addView(new ProgressBar(a));
        TextView t = Ui.text(a, "İşleniyor…", 15, Ui.tx(a));
        Ui.pad(t, 16, 0, 0, 0);
        box.addView(t);
        AlertDialog wait = new AlertDialog.Builder(a).setView(box).setCancelable(false).setNegativeButton("Dur", null).create();
        wait.show();
        wait.getButton(AlertDialog.BUTTON_NEGATIVE).setOnClickListener(v -> stop.set(true));

        Runnable tick = new Runnable() {
            @Override public void run() {
                if (!wait.isShowing()) return;
                t.setText("İşleniyor…\n" + read.get() + " / " + scope.size() + " sınıf\n" + found.get() + " sonuç");
                Ui.MAIN.postDelayed(this, 150);
            }
        };
        Ui.MAIN.post(tick);

        Runnable ask = () -> {
            Runnable resume = () -> {
                synchronized (gate) { paused[0] = false; gate.notifyAll(); }
            };
            if (a.isDestroyed()) { stop.set(true); resume.run(); return; }
            new AlertDialog.Builder(a).setTitle("Uyarı")
                    .setMessage("Şu ana kadar " + ASK + "+ sonuç bulundu. Devam etmek istediğinizden emin misin?")
                    .setCancelable(false)
                    .setPositiveButton("Devam et", (d, w) -> resume.run())
                    .setNegativeButton("Dur", (d, w) -> { stop.set(true); resume.run(); })
                    .show();
        };

        int threads = Math.max(2, Math.min(8, Runtime.getRuntime().availableProcessors()));
        Ui.WORK.execute(() -> {
            ExecutorService pool = Executors.newFixedThreadPool(threads);
            for (int n = 0; n < threads; n++) pool.execute(() -> {
                try {
                    int i;
                    while (!stop.get() && (i = next.getAndIncrement()) < scope.size()) {
                        synchronized (gate) { while (paused[0]) gate.wait(); }
                        if (stop.get()) break;
                        T hit = scan.scan(scope.get(i));
                        read.incrementAndGet();
                        if (hit == null) continue;
                        out[i] = hit;
                        if (hits.incrementAndGet() >= limit) stop.set(true);
                        if (found.addAndGet(weight.of(hit)) >= ASK && asked.compareAndSet(false, true) && !stop.get()) {
                            synchronized (gate) { paused[0] = true; }
                            Ui.MAIN.post(ask);
                        }
                    }
                } catch (Throwable e) {
                    fail[0] = e;
                    stop.set(true);
                }
            });
            pool.shutdown();
            try { pool.awaitTermination(1, TimeUnit.DAYS); } catch (InterruptedException ignored) { }
            List<T> r = new ArrayList<>();
            for (Object o : out) {
                if (o == null || r.size() >= limit) continue;
                @SuppressWarnings("unchecked") T hit = (T) o;
                r.add(hit);
            }
            Ui.MAIN.post(() -> {
                if (a.isDestroyed()) return;
                wait.dismiss();
                if (fail[0] != null) Ui.toast(a, Ui.error(fail[0]));
                else done.accept(r);
            });
        });
    }

    /** Smali yazımının kendisine ait sözcükler; bunlar aranıyorsa ön eleme yapılamaz. */
    private static String syntax;

    private static synchronized String syntax() {
        if (syntax == null) {
            StringBuilder s = new StringBuilder(".method .end .registers .locals .line .local .restart .field .class .super .source .implements"
                    + " .annotation .subannotation .param .parameter .prologue .epilogue .catch .catchall .array-data .packed-switch .sparse-switch .enum"
                    + " public private protected static final synchronized volatile bridge transient varargs native interface abstract strictfp"
                    + " synthetic annotation constructor declared-synchronized system runtime build true false null"
                    + " :cond_ :goto_ :try_start_ :try_end_ :catch_ :catchall_ :array_ :pswitch_data_ :pswitch_ :sswitch_data_ :sswitch_"
                    + " invoke-custom # direct virtual static instance fields methods interfaces annotations");
            for (Opcode o : Opcode.values()) s.append(' ').append(o.name);
            for (HiddenApiRestriction h : HiddenApiRestriction.values()) s.append(' ').append(h.toString());
            syntax = s.toString().toLowerCase(Locale.ROOT);
        }
        return syntax;
    }

    /**
     * Sorgu yalnız bir ad ya da metin parçası olabiliyorsa true: o zaman sınıfın başvurduğu adlarda
     * geçmiyorsa smali metninde de geçmez ve sınıfı metne çevirmeye gerek kalmaz.
     */
    static boolean selective(String q) {
        if (!q.matches("[A-Za-z0-9_$/.]{3,}") || !q.matches(".*[A-Za-z].*")) return false;
        String l = q.toLowerCase(Locale.ROOT);
        return !syntax().contains(l) && !l.matches("-?0x[0-9a-f]+[lst]?|[vp]\\d+|(cond|goto|try|catch|catchall|array|pswitch|sswitch)_.*");
    }
}
