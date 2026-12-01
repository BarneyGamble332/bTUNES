package de.bernhard.musik.mini;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.View;

/** Runde Taste mit gezeichnetem Symbol (funktioniert auch mit den alten Schriften von Android 4.4). */
public class IconKey extends View {
    public static final int PLAY = 0, PAUSE = 1, PREV = 2, NEXT = 3;
    private int kind;
    private boolean big;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();

    public IconKey(Context c, int kind, boolean big) {
        super(c);
        this.kind = kind;
        this.big = big;
        setClickable(true);
        setBackgroundDrawable(Ui.pressable(c, big ? Ui.ACCENT : Ui.PANEL, big ? 0xFFB57F2E : Ui.LINE, 40));
    }

    public void setKind(int k) {
        if (k != kind) {
            kind = k;
            invalidate();
        }
    }

    @Override
    protected void onDraw(Canvas c) {
        float w = getWidth(), h = getHeight(), s = Math.min(w, h) * (big ? 0.38f : 0.34f);
        float x = w / 2f, y = h / 2f;
        p.setColor(big ? 0xFF231A0E : Ui.TEXT);
        path.reset();
        switch (kind) {
            case PLAY:
                path.moveTo(x - s * 0.4f, y - s * 0.6f);
                path.lineTo(x + s * 0.6f, y);
                path.lineTo(x - s * 0.4f, y + s * 0.6f);
                path.close();
                c.drawPath(path, p);
                break;
            case PAUSE:
                c.drawRect(x - s * 0.45f, y - s * 0.55f, x - s * 0.12f, y + s * 0.55f, p);
                c.drawRect(x + s * 0.12f, y - s * 0.55f, x + s * 0.45f, y + s * 0.55f, p);
                break;
            case PREV:
            case NEXT:
                float d = kind == NEXT ? 1 : -1;
                for (int i = 0; i < 2; i++) {
                    float ox = x + d * (i == 0 ? -s * 0.45f : s * 0.05f);
                    path.moveTo(ox - d * s * 0.0f, y - s * 0.45f);
                    path.lineTo(ox + d * s * 0.5f, y);
                    path.lineTo(ox, y + s * 0.45f);
                    path.close();
                }
                c.drawPath(path, p);
                float bx = x + d * s * 0.62f;
                c.drawRect(bx - s * 0.07f, y - s * 0.45f, bx + s * 0.07f, y + s * 0.45f, p);
                break;
        }
    }
}
