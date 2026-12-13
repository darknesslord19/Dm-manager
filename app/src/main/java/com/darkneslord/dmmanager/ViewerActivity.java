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
/** Resim görüntüleyici: kaydır, iki parmakla büyüt, seç, paylaş. */
public class ViewerActivity extends BaseActivity {
    private List<String> paths;
    private int index;
    private ImageView image;
    private TextView title, count;
    private CheckBox check;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        paths = getIntent().getStringArrayListExtra("paths");
        index = Math.max(0, getIntent().getIntExtra("index", 0));
        LinearLayout root = Ui.column(this);
        root.setBackgroundColor(Color.BLACK);
        LinearLayout h = header("");
        h.setBackgroundColor(0xff111111);
        title = h.findViewById(android.R.id.title);
        title.setTextColor(Color.WHITE);
        ((ImageView) h.getChildAt(0)).setImageDrawable(Ui.icon(this, R.drawable.i_left, Color.WHITE));
        root.addView(h);
        image = new ImageView(this);
        image.setScaleType(ImageView.ScaleType.FIT_CENTER);
        FrameLayout stage = new FrameLayout(this);
        stage.addView(image, -1, -1);
        root.addView(stage, new LinearLayout.LayoutParams(-1, 0, 1));
        ScaleGestureDetector zoom = new ScaleGestureDetector(this, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
            @Override public boolean onScale(ScaleGestureDetector d) {
                float s = Math.max(1, Math.min(6, image.getScaleX() * d.getScaleFactor()));
                image.setScaleX(s);
                image.setScaleY(s);
                if (s == 1) { image.setTranslationX(0); image.setTranslationY(0); }
                return true;
            }
        });
        float[] last = new float[3];
        boolean[] multi = new boolean[1];
        stage.setOnTouchListener((v, e) -> {
            zoom.onTouchEvent(e);
            if (e.getPointerCount() > 1) multi[0] = true;
            if (e.getActionMasked() == MotionEvent.ACTION_DOWN) {
                last[0] = last[2] = e.getRawX();
                last[1] = e.getRawY();
                multi[0] = false;
            } else if (e.getActionMasked() == MotionEvent.ACTION_MOVE && !multi[0] && image.getScaleX() > 1) {
                image.setTranslationX(image.getTranslationX() + e.getRawX() - last[0]);
                image.setTranslationY(image.getTranslationY() + e.getRawY() - last[1]);
                last[0] = e.getRawX();
                last[1] = e.getRawY();
            } else if (e.getActionMasked() == MotionEvent.ACTION_UP && !multi[0] && image.getScaleX() == 1) {
                float d = e.getRawX() - last[2];
                if (Math.abs(d) > Ui.dp(this, 50)) {
                    index = (index + (d < 0 ? 1 : paths.size() - 1)) % paths.size();
                    show();
                }
            }
            return true;
        });
        LinearLayout bar = Ui.row(this);
        bar.setBackgroundColor(0xff111111);
        check = new CheckBox(this);
        check.setText("Seç");
        check.setTextColor(Color.WHITE);
        check.setOnClickListener(v -> {
            String n = new File(paths.get(index)).getName();
            if (MainActivity.viewerSelection == null) return;
            if (check.isChecked()) MainActivity.viewerSelection.add(n);
            else MainActivity.viewerSelection.remove(n);
        });
        count = Ui.text(this, "", 14, Color.WHITE);
        count.setGravity(Gravity.CENTER);
        bar.addView(check, new LinearLayout.LayoutParams(0, -2, 1));
        bar.addView(count, new LinearLayout.LayoutParams(0, -2, 1));
        bar.addView(Ui.button(this, R.drawable.i_share, Color.WHITE, "Paylaş", () -> {
            Intent i = new Intent(Intent.ACTION_SEND).setType("image/*").putExtra(Intent.EXTRA_STREAM, FileShare.share(new File(paths.get(index))));
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(Intent.createChooser(i, "Paylaş"));
        }), Ui.dp(this, 56), Ui.dp(this, 52));
        Ui.pad(bar, 12, 0, 0, 0);
        root.addView(bar, -1, Ui.dp(this, 56));
        setContentView(root);
        show();
    }

    private void show() {
        String p = paths.get(index);
        File f = new File(p);
        title.setText(f.getName());
        count.setText((index + 1) + "/" + paths.size());
        check.setChecked(MainActivity.viewerSelection != null && MainActivity.viewerSelection.contains(f.getName()));
        image.setScaleX(1);
        image.setScaleY(1);
        image.setTranslationX(0);
        image.setTranslationY(0);
        Ui.image(image, "view:" + p + ":" + f.lastModified(), () -> Ui.decode(p, 2048));
    }
}
