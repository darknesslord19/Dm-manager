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
import android.animation.ObjectAnimator;
import android.animation.ValueAnimator;
import android.media.MediaPlayer;
import android.view.animation.LinearInterpolator;

public class MusicActivity extends BaseActivity {
    private List<String> paths;
    private int index;
    private boolean repeat, dragging, ready;
    private MediaPlayer player;
    private TextView name, count, now, total;
    private SeekBar seek;
    private ImageView playButton;
    private ObjectAnimator spin;
    private final Runnable tick = new Runnable() {
        @Override public void run() {
            if (ready) {
                if (!dragging) seek.setProgress(player.getCurrentPosition());
                now.setText(time(player.getCurrentPosition()));
            }
            Ui.MAIN.postDelayed(this, 400);
        }
    };

    private static String time(int ms) { return String.format(Locale.US, "%d:%02d", ms / 60000, ms / 1000 % 60); }

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        paths = getIntent().getStringArrayListExtra("paths");
        index = Math.max(0, getIntent().getIntExtra("index", 0));
        LinearLayout root = Ui.column(this);
        root.addView(header("Müzik"));
        LinearLayout l = Ui.column(this);
        l.setGravity(Gravity.CENTER_HORIZONTAL);
        Ui.pad(l, 12, 14, 12, 12);
        name = Ui.text(this, "", 22, Ui.tx(this));
        name.setGravity(Gravity.CENTER);
        count = Ui.text(this, "", 14, Ui.mu(this));
        count.setGravity(Gravity.CENTER);
        l.addView(name, -1, -2);
        l.addView(count, -1, -2);
        ImageView disc = new ImageView(this);
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.OVAL);
        g.setGradientType(GradientDrawable.SWEEP_GRADIENT);
        g.setColors(new int[]{0xff333333, 0xff777777, 0xff333333, 0xff777777, 0xff333333});
        disc.setBackground(g);
        disc.setImageDrawable(Ui.icon(this, R.drawable.i_music, Color.WHITE));
        Ui.pad(disc, 70, 70, 70, 70);
        LinearLayout.LayoutParams dl = new LinearLayout.LayoutParams(Ui.dp(this, 220), Ui.dp(this, 220));
        dl.setMargins(0, Ui.dp(this, 20), 0, Ui.dp(this, 20));
        l.addView(disc, dl);
        spin = ObjectAnimator.ofFloat(disc, View.ROTATION, 0, 360);
        spin.setDuration(8000);
        spin.setInterpolator(new LinearInterpolator());
        spin.setRepeatCount(ValueAnimator.INFINITE);
        seek = new SeekBar(this);
        l.addView(seek, -1, -2);
        LinearLayout times = Ui.row(this);
        now = Ui.text(this, "0:00", 12, Ui.tx(this));
        total = Ui.text(this, "0:00", 12, Ui.tx(this));
        Ui.pad(times, 14, 0, 14, 0);
        times.addView(now, new LinearLayout.LayoutParams(0, -2, 1));
        times.addView(total);
        l.addView(times, -1, -2);
        LinearLayout buttons = Ui.row(this);
        buttons.setGravity(Gravity.CENTER);
        Ui.pad(buttons, 0, 20, 0, 0);
        ImageView[] loop = new ImageView[1];
        loop[0] = Ui.button(this, R.drawable.i_repeat, Ui.tx(this), "Tekrarla", () -> {
            repeat = !repeat;
            loop[0].setAlpha(repeat ? 1f : 0.35f);
        });
        loop[0].setAlpha(0.35f);
        playButton = Ui.button(this, R.drawable.i_pause, Ui.tx(this), "Çal/Duraklat", this::toggle);
        ImageView[] all = {loop[0], Ui.button(this, R.drawable.i_prev, Ui.tx(this), "Önceki", () -> step(-1)), playButton,
                Ui.button(this, R.drawable.i_next, Ui.tx(this), "Sonraki", () -> step(1)),
                Ui.button(this, R.drawable.i_menu, Ui.tx(this), "Liste", () -> {
                    List<String> labels = new ArrayList<>();
                    for (int i = 0; i < paths.size(); i++) labels.add((i == index ? "● " : "") + new File(paths.get(i)).getName());
                    Ui.list(this, "Çalma listesi", labels, i -> { index = i; play(); });
                })};
        for (ImageView b : all) buttons.addView(b, Ui.dp(this, b == playButton ? 68 : 54), Ui.dp(this, b == playButton ? 68 : 54));
        l.addView(buttons, -1, -2);
        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar s, int p, boolean user) { }
            @Override public void onStartTrackingTouch(SeekBar s) { dragging = true; }
            @Override public void onStopTrackingTouch(SeekBar s) { dragging = false; if (ready) player.seekTo(s.getProgress()); }
        });
        ScrollView sv = new ScrollView(this);
        sv.addView(l);
        root.addView(sv);
        setContentView(root);
        play();
        Ui.MAIN.post(tick);
    }

    private void release() {
        ready = false;
        if (player != null) { player.release(); player = null; }
    }

    private void play() {
        release();
        File f = new File(paths.get(index));
        name.setText(f.getName());
        count.setText((index + 1) + " / " + paths.size());
        try {
            player = new MediaPlayer();
            player.setDataSource(f.getPath());
            player.prepare();
            player.setOnCompletionListener(m -> {
                if (repeat) play();
                else if (index < paths.size() - 1) step(1);
                else playing(false);
            });
            player.start();
            ready = true;
            seek.setMax(player.getDuration());
            total.setText(time(player.getDuration()));
            playing(true);
        } catch (Exception e) {
            release();
            playing(false);
            Ui.toast(this, "Çalınamadı");
        }
    }

    private void playing(boolean on) {
        playButton.setImageDrawable(Ui.icon(this, on ? R.drawable.i_pause : R.drawable.i_play, Ui.tx(this)));
        if (on) { if (spin.isPaused()) spin.resume(); else if (!spin.isStarted()) spin.start(); }
        else spin.pause();
    }

    private void toggle() {
        if (!ready) return;
        if (player.isPlaying()) player.pause(); else player.start();
        playing(player.isPlaying());
    }

    private void step(int d) {
        index = (index + d + paths.size()) % paths.size();
        play();
    }

    @Override protected void onDestroy() {
        Ui.MAIN.removeCallbacks(tick);
        release();
        super.onDestroy();
    }
}
