package de.bernhard.musik.mini;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

/** Kleine Helfer, damit die Oberfläche ohne viele XML-Dateien auskommt. */
public final class Ui {
    private Ui() {}

    public static final int BG = 0xFF15120F;        // dunkles Holz
    public static final int PANEL = 0xFF221D18;
    public static final int LINE = 0xFF3A322A;
    public static final int TEXT = 0xFFF2EBE0;
    public static final int DIM = 0xFFA89C8C;
    public static final int ACCENT = 0xFFE0A042;    // Bernstein wie ein Röhrenradio

    public static int dp(Context c, float v) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, c.getResources().getDisplayMetrics()));
    }

    public static TextView text(Context c, String s, float sp, int color, boolean bold) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    public static TextView line(Context c, String s, float sp, int color, boolean bold) {
        TextView t = text(c, s, sp, color, bold);
        t.setSingleLine(true);
        t.setEllipsize(TextUtils.TruncateAt.END);
        return t;
    }

    public static GradientDrawable round(int color, float radiusPx) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(radiusPx);
        return g;
    }

    public static StateListDrawable pressable(Context c, int color, int pressed, float r) {
        StateListDrawable s = new StateListDrawable();
        s.addState(new int[]{android.R.attr.state_pressed}, round(pressed, dp(c, r)));
        s.addState(new int[]{}, round(color, dp(c, r)));
        return s;
    }

    /** Runde Taste mit Symbol/Text. */
    public static Button key(Context c, String label, float sp) {
        Button b = new Button(c);
        b.setText(label);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        b.setTextColor(TEXT);
        b.setAllCaps(false);
        b.setPadding(dp(c, 6), 0, dp(c, 6), 0);
        b.setMinWidth(0);
        b.setMinHeight(0);
        b.setMinimumWidth(0);
        b.setMinimumHeight(0);
        b.setBackgroundDrawable(pressable(c, PANEL, LINE, 12));
        return b;
    }

    public static EditText field(Context c, String hint) {
        EditText e = new EditText(c);
        e.setHint(hint);
        e.setSingleLine(true);
        e.setTextColor(TEXT);
        e.setHintTextColor(DIM);
        e.setBackgroundDrawable(round(PANEL, dp(c, 10)));
        e.setPadding(dp(c, 12), dp(c, 8), dp(c, 12), dp(c, 8));
        return e;
    }

    public static LinearLayout row(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.HORIZONTAL);
        l.setGravity(Gravity.CENTER_VERTICAL);
        return l;
    }

    public static LinearLayout col(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    public static LinearLayout.LayoutParams lp(int w, int h, float weight) {
        return new LinearLayout.LayoutParams(w, h, weight);
    }

    public static LinearLayout.LayoutParams lpm(int w, int h, float weight, int l, int t, int r, int b) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(w, h, weight);
        p.setMargins(l, t, r, b);
        return p;
    }

    public static final int MATCH = ViewGroup.LayoutParams.MATCH_PARENT, WRAP = ViewGroup.LayoutParams.WRAP_CONTENT;

    /** Zeile für Listen: Bild + zwei Textzeilen. */
    public static class Row extends LinearLayout {
        public final ImageView img;
        public final TextView t1, t2, right;

        public Row(Context c, int imgDp) {
            super(c);
            setOrientation(HORIZONTAL);
            setGravity(Gravity.CENTER_VERTICAL);
            int pad = dp(c, 10);
            setPadding(pad, dp(c, 7), pad, dp(c, 7));
            setBackgroundDrawable(pressable(c, 0x00000000, LINE, 0));
            img = new ImageView(c);
            img.setScaleType(ImageView.ScaleType.CENTER_CROP);
            addView(img, new LayoutParams(dp(c, imgDp), dp(c, imgDp)));
            if (imgDp == 0) img.setVisibility(GONE);
            LinearLayout tx = col(c);
            tx.setPadding(dp(c, 12), 0, dp(c, 6), 0);
            t1 = line(c, "", 17, TEXT, false);
            t2 = line(c, "", 13, DIM, false);
            tx.addView(t1);
            tx.addView(t2);
            addView(tx, new LayoutParams(0, WRAP, 1));
            right = text(c, "", 14, ACCENT, false);
            addView(right, new LayoutParams(WRAP, WRAP));
        }
    }

    public static View divider(Context c) {
        View v = new View(c);
        v.setBackgroundColor(LINE);
        v.setLayoutParams(new LinearLayout.LayoutParams(MATCH, 1));
        return v;
    }

    public static void toast(Context c, String s) {
        Toast.makeText(c, s, Toast.LENGTH_SHORT).show();
    }

    public static String time(long ms) {
        if (ms < 0) ms = 0;
        long s = ms / 1000, h = s / 3600, m = (s / 60) % 60;
        s %= 60;
        return h > 0 ? String.format("%d:%02d:%02d", h, m, s) : String.format("%d:%02d", m, s);
    }

    public static int alpha(int color, float a) {
        return Color.argb(Math.round(a * 255), Color.red(color), Color.green(color), Color.blue(color));
    }
}
