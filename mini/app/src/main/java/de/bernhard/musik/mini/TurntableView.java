package de.bernhard.musik.mini;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.View;

/**
 * Der Plattenspieler: Das Cover liegt als Etikett auf der Platte, die sich beim Abspielen
 * mit 33⅓ Umdrehungen dreht; der Tonarm schwenkt auf die Platte.
 */
public class TurntableView extends View {
    public interface Actions {
        void tap();

        void swipe(int dir); // +1 = nächstes, −1 = voriges
    }

    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private Bitmap record;          // Platte ohne Etikett, einmal je Größe gezeichnet
    private Bitmap cover;
    private BitmapShader coverShader;
    private String labelText = "";
    private float angle;            // Grad
    private float arm;              // 0 = Ruhe, 1 = auf der Platte
    private boolean spinning;
    private long lastFrame;
    private Actions actions;
    private final GestureDetector gd;

    public TurntableView(Context c) {
        super(c);
        setLayerType(LAYER_TYPE_HARDWARE, null);
        gd = new GestureDetector(c, new GestureDetector.SimpleOnGestureListener() {
            @Override
            public boolean onDown(MotionEvent e) {
                return true;
            }

            @Override
            public boolean onSingleTapUp(MotionEvent e) {
                if (actions != null) actions.tap();
                return true;
            }

            @Override
            public boolean onFling(MotionEvent a, MotionEvent b, float vx, float vy) {
                if (a == null || actions == null) return false;
                float dx = b.getX() - a.getX(), dy = b.getY() - a.getY();
                if (Math.abs(dx) > Math.abs(dy) && Math.abs(dx) > getWidth() / 6f) {
                    actions.swipe(dx < 0 ? 1 : -1);
                    return true;
                }
                return false;
            }
        });
    }

    public void setActions(Actions a) {
        actions = a;
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        return gd.onTouchEvent(e) || super.onTouchEvent(e);
    }

    public void setCover(Bitmap b, String fallbackText) {
        cover = b;
        coverShader = b == null ? null : new BitmapShader(b, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
        labelText = fallbackText == null ? "" : fallbackText;
        invalidate();
    }

    public void setSpinning(boolean on) {
        if (spinning != on) {
            spinning = on;
            lastFrame = 0;
        }
        // auch nach Reiterwechsel wieder anstoßen (unsichtbare Views zeichnen nicht weiter)
        postInvalidateOnAnimation();
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        record = null;
    }

    private float cx, cy, rr; // Mittelpunkt und Radius der Platte

    private void geometry() {
        int w = getWidth(), h = getHeight();
        float size = Math.min(w, h);
        rr = size * 0.43f;
        cx = w / 2f - size * 0.04f;
        cy = h / 2f;
    }

    private Bitmap drawRecord(int w, int h) {
        Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        Paint q = new Paint(Paint.ANTI_ALIAS_FLAG);
        // Plattenteller (Rand)
        q.setColor(0xFF2B2B2B);
        c.drawCircle(cx, cy, rr * 1.035f, q);
        q.setColor(0xFF8A8A8A);
        q.setStyle(Paint.Style.STROKE);
        q.setStrokeWidth(rr * 0.012f);
        c.drawCircle(cx, cy, rr * 1.03f, q);
        q.setStyle(Paint.Style.FILL);
        // Platte
        q.setShader(new RadialGradient(cx, cy, rr, new int[]{0xFF1A1A1A, 0xFF0B0B0B, 0xFF161616},
                new float[]{0.3f, 0.85f, 1f}, Shader.TileMode.CLAMP));
        c.drawCircle(cx, cy, rr, q);
        q.setShader(null);
        // Rillen
        q.setStyle(Paint.Style.STROKE);
        q.setStrokeWidth(Math.max(1f, rr * 0.003f));
        for (float r = rr * 0.38f; r < rr * 0.97f; r += rr * 0.012f) {
            q.setColor(((int) (r * 7) % 3 == 0) ? 0x22FFFFFF : 0x14FFFFFF);
            c.drawCircle(cx, cy, r, q);
        }
        // Liedpausen
        q.setColor(0x30000000);
        q.setStrokeWidth(rr * 0.01f);
        for (float f : new float[]{0.52f, 0.66f, 0.8f}) c.drawCircle(cx, cy, rr * f, q);
        // Glanz
        q.setStyle(Paint.Style.FILL);
        q.setShader(new LinearGradient(cx - rr, cy - rr, cx + rr, cy + rr,
                new int[]{0x00FFFFFF, 0x1EFFFFFF, 0x00FFFFFF, 0x00FFFFFF, 0x14FFFFFF, 0x00FFFFFF},
                new float[]{0.15f, 0.3f, 0.42f, 0.6f, 0.72f, 0.85f}, Shader.TileMode.CLAMP));
        c.drawCircle(cx, cy, rr, q);
        q.setShader(null);
        return b;
    }

    @Override
    protected void onDraw(Canvas c) {
        int w = getWidth(), h = getHeight();
        if (w == 0 || h == 0) return;
        geometry();
        if (record == null) record = drawRecord(w, h);

        long now = System.nanoTime();
        float dt = lastFrame == 0 ? 0 : (now - lastFrame) / 1e9f;
        lastFrame = now;
        if (dt > 0.1f) dt = 0.1f;
        if (spinning) angle = (angle + dt * 200f) % 360f; // 33⅓ U/min = 200°/s
        float target = spinning ? 1f : 0f;
        if (arm != target) {
            float step = dt * 0.9f;
            arm = arm < target ? Math.min(target, arm + step) : Math.max(target, arm - step);
        }

        c.drawBitmap(record, 0, 0, p);

        // Etikett (Cover) dreht sich
        float lr = rr * 0.34f;
        if (coverShader != null) {
            Matrix m = new Matrix();
            float s = (2 * lr) / Math.min(cover.getWidth(), cover.getHeight());
            m.setScale(s, s);
            m.postTranslate(cx - cover.getWidth() * s / 2f, cy - cover.getHeight() * s / 2f);
            m.postRotate(angle, cx, cy);
            coverShader.setLocalMatrix(m);
            p.setShader(coverShader);
            c.drawCircle(cx, cy, lr, p);
            p.setShader(null);
        } else {
            p.setColor(Ui.ACCENT);
            c.drawCircle(cx, cy, lr, p);
            c.save();
            c.rotate(angle, cx, cy);
            p.setColor(0xFF3A2A12);
            p.setTextAlign(Paint.Align.CENTER);
            p.setTextSize(lr * 0.22f);
            p.setFakeBoldText(true);
            String t = labelText.length() > 18 ? labelText.substring(0, 17) + "…" : labelText;
            c.drawText(t, cx, cy - lr * 0.35f, p);
            p.setFakeBoldText(false);
            p.setTextSize(lr * 0.16f);
            c.drawText("bTUNES", cx, cy + lr * 0.55f, p);
            c.restore();
        }
        // Mittelloch
        p.setColor(0xFFCFCFCF);
        c.drawCircle(cx, cy, rr * 0.022f, p);

        drawArm(c);

        if (spinning || arm != target) postInvalidateOnAnimation();
    }

    private final RectF rect = new RectF();

    private void drawArm(Canvas c) {
        float px = cx + rr * 1.0f, py = cy - rr * 0.82f; // Drehpunkt rechts oben
        float len = rr * 1.2f;
        // Ruhe: senkrecht nach unten neben der Platte; spielend: auf die äußeren Rillen
        float rest = -6f, play = 15f;
        float deg = rest + (play - rest) * arm;
        // Sockel
        p.setColor(0xFF3C3C3C);
        c.drawCircle(px, py, rr * 0.11f, p);
        p.setColor(0xFF9A9A9A);
        c.drawCircle(px, py, rr * 0.07f, p);
        c.save();
        c.rotate(deg, px, py);
        // Gegengewicht
        p.setColor(0xFF555555);
        rect.set(px - rr * 0.05f, py - rr * 0.24f, px + rr * 0.05f, py - rr * 0.1f);
        c.drawRoundRect(rect, rr * 0.02f, rr * 0.02f, p);
        // Arm
        p.setColor(0xFFC8C8C8);
        p.setStrokeWidth(rr * 0.025f);
        p.setStrokeCap(Paint.Cap.ROUND);
        c.drawLine(px, py, px, py + len, p);
        // Tonkopf
        p.setColor(0xFF2A2A2A);
        rect.set(px - rr * 0.045f, py + len - rr * 0.02f, px + rr * 0.045f, py + len + rr * 0.13f);
        c.drawRoundRect(rect, rr * 0.015f, rr * 0.015f, p);
        p.setColor(Ui.ACCENT);
        c.drawCircle(px, py + len + rr * 0.1f, rr * 0.012f, p);
        c.restore();
        // Lämpchen: an, wenn sie läuft
        p.setColor(spinning ? Color.rgb(255, 80, 60) : 0xFF3A1A16);
        c.drawCircle(cx - rr * 0.98f, cy + rr * 1.0f, rr * 0.025f, p);
    }
}
