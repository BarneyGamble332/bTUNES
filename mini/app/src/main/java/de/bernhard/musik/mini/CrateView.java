package de.bernhard.musik.mini;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.MotionEvent;
import android.view.View;
import android.view.animation.DecelerateInterpolator;

import java.util.ArrayList;
import java.util.List;

/**
 * Plattenkiste wie in bTUNES: Hüllen stehen hintereinander in einer Holzkiste.
 * Nach unten oder links wischen blättert weiter (die vordere kippt nach vorn weg),
 * mit Schwung und Einrasten. Antippen zieht die Platte heraus.
 */
public class CrateView extends View {
    public interface Listener {
        void index(int i);

        void pick(int i);
    }

    public static class Entry {
        public final MusicLib.Album album;
        public final Bitmap cover;

        public Entry(MusicLib.Album a, Bitmap b) {
            album = a;
            cover = b;
        }
    }

    private final List<Entry> list = new ArrayList<>();
    private float pos, vel;
    private boolean dragging, animating;
    private float downX, downY, p0, lastX, lastY, v;
    private long downT, lastT;
    private float moved;
    private int shownIdx = -1;
    private float pick;          // 0..1 Herausziehen
    private Listener listener;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint wood = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Matrix m = new Matrix();
    private final RectF r = new RectF();
    private final float step;    // Fingerweg pro Platte

    public CrateView(Context c) {
        super(c);
        step = Ui.dp(c, 70);
    }

    public void setListener(Listener l) {
        listener = l;
    }

    public void clear() {
        list.clear();
        pos = vel = 0;
        shownIdx = -1;
        pick = 0;
        animating = false;
        invalidate();
    }

    public void add(Entry e) {
        list.add(e);
        if (list.size() == 1) info();
        invalidate();
    }

    public int count() {
        return list.size();
    }

    public int current() {
        return Math.max(0, Math.min(list.size() - 1, Math.round(pos)));
    }

    public Entry entry(int i) {
        return i >= 0 && i < list.size() ? list.get(i) : null;
    }

    // ---------- Zeichnen ----------

    private float R, cx, baseY;

    private void geometry() {
        int w = getWidth(), h = getHeight();
        R = Math.min(Math.min(w * 0.8f, h * 0.62f), Ui.dp(getContext(), 420));
        cx = w / 2f;
        baseY = h * 0.52f + R * 0.42f;
    }

    @Override
    protected void onDraw(Canvas c) {
        if (getWidth() == 0) return;
        geometry();
        physics();

        // Rückwand der Kiste
        drawPlanks(c, cx - R * 0.6f, baseY - R * 0.95f, cx + R * 0.6f, baseY + R * 0.1f, 0xFF3B2716, 0xFF2C1C0F);

        int n = list.size();
        // stehende Hüllen von hinten nach vorne
        for (int i = Math.min(n - 1, (int) Math.floor(pos + 7.5f)); i >= 0; i--) {
            float d = i - pos;
            if (d < 0) break;
            float k = Math.min(d, 6);
            float s = 1 - k * 0.05f;
            float dy = -k * R * 0.075f;
            float shade = Math.min(0.6f, d * 0.13f);
            float alpha = d < 5.5f ? 1 : Math.max(0, 1 - (d - 5.5f) / 2);
            float lift = (i == current() ? pick : 0);
            drawSleeve(c, list.get(i), s, dy - lift * R * 0.55f, 0, shade, alpha, i == current() ? pick : 0);
        }
        // nach vorn weggeblätterte
        for (int i = Math.max(0, (int) Math.ceil(pos - 1.5f)); i < n; i++) {
            float d = i - pos;
            if (d >= 0) break;
            float t = Math.min(-d, 1.5f), e = Math.min(t, 1);
            float alpha = t < 0.45f ? 1 : Math.max(0, 1 - (t - 0.45f) / 0.45f);
            drawSleeve(c, list.get(i), 1 + e * 0.04f, t * R * 0.95f, e * -4f, 0, alpha, 0);
        }
        // Vorderwand: Hüllen schauen oben heraus
        drawPlanks(c, cx - R * 0.64f, baseY - R * 0.42f, cx + R * 0.64f, baseY + R * 0.14f, 0xFF8A5A30, 0xFF6E4524);
        p.setColor(0xFF2A1A0C);
        float hw = R * 0.16f, hy = baseY - R * 0.2f;
        r.set(cx - hw, hy - R * 0.04f, cx + hw, hy + R * 0.04f);
        c.drawRoundRect(r, R * 0.04f, R * 0.04f, p); // Griffloch

        if (needsFrame()) postInvalidateOnAnimation();
    }

    private void drawPlanks(Canvas c, float l, float t, float rr, float b, int c1, int c2) {
        wood.setShader(new LinearGradient(l, t, l, b, c1, c2, Shader.TileMode.CLAMP));
        r.set(l, t, rr, b);
        c.drawRoundRect(r, R * 0.02f, R * 0.02f, wood);
        wood.setShader(null);
        wood.setColor(0x33000000);
        wood.setStrokeWidth(Math.max(1, R * 0.006f));
        float h = (b - t) / 3f;
        for (int i = 1; i < 3; i++) c.drawLine(l, t + h * i, rr, t + h * i, wood);
    }

    /** Eine Hülle, unten mittig verankert; pick > 0 zieht die Platte rechts heraus. */
    private void drawSleeve(Canvas c, Entry e, float scale, float dy, float rot, float shade, float alpha, float pk) {
        float size = R * scale;
        float left = cx - size / 2, top = baseY + dy - size;
        c.save();
        c.rotate(rot, cx, baseY + dy);
        int a = Math.round(alpha * 255);
        if (pk > 0) {
            // Platte gleitet aus der Hülle
            float dr = size * 0.47f, dcx = cx + pk * size * 0.55f, dcy = top + size / 2;
            p.setAlpha(255);
            p.setColor(0xFF0E0E0E);
            p.setAlpha(a);
            c.drawCircle(dcx, dcy, dr, p);
            p.setColor(0x26FFFFFF);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(Math.max(1, dr * 0.004f));
            for (float g = dr * 0.4f; g < dr * 0.97f; g += dr * 0.05f) c.drawCircle(dcx, dcy, g, p);
            p.setStyle(Paint.Style.FILL);
            drawCover(c, e.cover, dcx, dcy, dr * 0.34f, a);
        }
        // Hülle mit Cover
        m.reset();
        float sx = size / e.cover.getWidth(), sy = size / e.cover.getHeight();
        m.setScale(sx, sy);
        m.postTranslate(left, top);
        p.setAlpha(a);
        c.drawBitmap(e.cover, m, p);
        if (shade > 0) {
            p.setColor(0xFF000000);
            p.setAlpha(Math.round(shade * alpha * 255));
            c.drawRect(left, top, left + size, top + size, p);
        }
        // feine Kante
        p.setColor(0x40000000);
        p.setAlpha(Math.round(0.25f * a));
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(Math.max(1, size * 0.004f));
        c.drawRect(left, top, left + size, top + size, p);
        p.setStyle(Paint.Style.FILL);
        p.setAlpha(255);
        c.restore();
    }

    private void drawCover(Canvas c, Bitmap b, float x, float y, float rad, int a) {
        BitmapShader sh = new BitmapShader(b, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
        Matrix mm = new Matrix();
        float s = 2 * rad / Math.min(b.getWidth(), b.getHeight());
        mm.setScale(s, s);
        mm.postTranslate(x - b.getWidth() * s / 2, y - b.getHeight() * s / 2);
        sh.setLocalMatrix(mm);
        p.setShader(sh);
        p.setAlpha(a);
        c.drawCircle(x, y, rad, p);
        p.setShader(null);
        p.setColor(0xFFCFCFCF);
        p.setAlpha(a);
        c.drawCircle(x, y, rad * 0.07f, p);
    }

    // ---------- Bewegung (wie in bTUNES: folgt dem Finger, Schwung, weich einrasten) ----------

    private boolean needsFrame() {
        if (dragging || animating) return true;
        return vel != 0 || Math.abs(pos - Math.round(pos)) > 0.002f;
    }

    private void physics() {
        int n = list.size();
        if (n == 0 || dragging || animating) return;
        float target = Math.round(Math.max(0, Math.min(n - 1, pos + vel * 6)));
        if (Math.abs(vel) > 0.008f) {
            pos += vel;
            vel *= 0.9f;
        } else {
            vel = 0;
            float diff = target - pos;
            pos += diff * 0.12f;
            if (Math.abs(diff) < 0.002f) pos = target;
        }
        if (pos < 0) {
            pos += (0 - pos) * 0.25f;
            vel *= 0.5f;
        }
        if (pos > n - 1) {
            pos += (n - 1 - pos) * 0.25f;
            vel *= 0.5f;
        }
        info();
    }

    private void info() {
        int i = current();
        if (i != shownIdx && !list.isEmpty()) {
            shownIdx = i;
            if (listener != null) listener.index(i);
        }
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (list.isEmpty() || animating) return true;
        float x = e.getX(), y = e.getY();
        long now = System.currentTimeMillis();
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                dragging = true;
                downX = lastX = x;
                downY = lastY = y;
                downT = lastT = now;
                p0 = pos;
                v = 0;
                vel = 0;
                moved = 0;
                getParent().requestDisallowInterceptTouchEvent(true);
                invalidate();
                return true;
            case MotionEvent.ACTION_MOVE: {
                float dx = x - downX, dy = y - downY;
                moved = Math.max(moved, Math.abs(dx) + Math.abs(dy));
                boolean vert = Math.abs(dy) >= Math.abs(dx);
                float delta = vert ? dy : -dx; // runter oder nach links = weiterblättern
                int n = list.size();
                float np = p0 + delta / step;
                if (np < 0) np = np * 0.35f;
                if (np > n - 1) np = n - 1 + (np - (n - 1)) * 0.35f;
                float dt = Math.max(1, now - lastT);
                float st = (vert ? (y - lastY) : -(x - lastX)) / step;
                v = v * 0.6f + (st / dt * 16.7f) * 0.4f;
                lastX = x;
                lastY = y;
                lastT = now;
                pos = np;
                info();
                invalidate();
                return true;
            }
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                dragging = false;
                if (e.getActionMasked() == MotionEvent.ACTION_UP && moved < Ui.dp(getContext(), 8) && now - downT < 350) pickCurrent();
                else vel = Math.max(-0.28f, Math.min(0.28f, v * 0.8f));
                invalidate();
                return true;
        }
        return super.onTouchEvent(e);
    }

    /** Platte herausziehen, danach meldet sich der Listener. */
    public void pickCurrent() {
        if (list.isEmpty() || animating) return;
        final int i = current();
        pos = i;
        vel = 0;
        animating = true;
        ValueAnimator a = ValueAnimator.ofFloat(0, 1);
        a.setDuration(700);
        a.setInterpolator(new DecelerateInterpolator());
        a.addUpdateListener(an -> {
            pick = (float) an.getAnimatedValue();
            invalidate();
        });
        a.addListener(new android.animation.AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(android.animation.Animator an) {
                animating = false;
                if (listener != null) listener.pick(i);
                pick = 0;
            }
        });
        a.start();
    }

    /** Pfeiltasten/Knöpfe: eine Platte weiter oder zurück. */
    public void nudge(int dir) {
        vel = dir * 0.16f;
        invalidate();
    }
}
