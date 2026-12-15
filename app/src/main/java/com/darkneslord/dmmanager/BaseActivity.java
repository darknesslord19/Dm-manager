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
/** Tema ve üst çubuk. */
public class BaseActivity extends Activity {
    private String look;

    private String look() { return Ui.dark(this) + ":" + Ui.bar(this) + ":" + Ui.prefs(this).getInt("date", 0) + ":" + Ui.prefs(this).getInt("listSize", 0)
            + ":" + Ui.prefs(this).getInt("nameLines", 2) + ":" + Ui.prefs(this).getInt("barGap", 0); }

    @Override protected void onCreate(Bundle state) {
        setTheme(Ui.dark(this) ? android.R.style.Theme_Material_NoActionBar : android.R.style.Theme_Material_Light_NoActionBar);
        String hex = String.format("A_%06x", Ui.accent(this) & 0xffffff);
        int overlay = getResources().getIdentifier(hex, "style", getPackageName());
        if (overlay != 0) getTheme().applyStyle(overlay, true);
        // Popup (AlertDialog) pencerelerine hafif köşe yuvarlama; açık/koyu moda göre doğru renk.
        getTheme().applyStyle(Ui.dark(this) ? R.style.RoundedDialogOverlayDark : R.style.RoundedDialogOverlay, true);
        super.onCreate(state);
        look = look();
        getWindow().setStatusBarColor(Ui.bar(this));
        getWindow().getDecorView().setSystemUiVisibility(Color.luminance(Ui.bar(this)) > 0.5 ? View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR : 0);
        getWindow().setBackgroundDrawable(new ColorDrawable(Ui.bg(this)));
    }

    @Override protected void onResume() {
        super.onResume();
        if (!look.equals(look())) recreate();
    }

    /** Geri düğmeli başlık; dönen satıra işlem düğmeleri eklenebilir. */
    LinearLayout header(String title) {
        LinearLayout h = Ui.row(this);
        h.setBackgroundColor(Ui.bar(this));
        h.setElevation(Ui.dp(this, 3));
        h.addView(Ui.button(this, R.drawable.i_left, Ui.onBar(this), "Geri", this::onBackPressed), Ui.dp(this, 56), Ui.dp(this, 56));
        TextView t = Ui.bold(Ui.text(this, title, 20, Ui.onBar(this)));
        t.setSingleLine(true);
        t.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        t.setId(android.R.id.title);
        Ui.pad(t, 4, 0, 0, 0);
        h.addView(t, new LinearLayout.LayoutParams(0, -2, 1));
        return h;
    }

    void action(LinearLayout header, int icon, String label, Runnable run) {
        header.addView(Ui.button(this, icon, Ui.onBar(this), label, run), Ui.dp(this, 52), Ui.dp(this, 56));
    }
}
