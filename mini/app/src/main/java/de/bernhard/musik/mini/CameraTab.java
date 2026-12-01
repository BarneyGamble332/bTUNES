package de.bernhard.musik.mini;

import android.content.pm.PackageManager;
import android.graphics.ImageFormat;
import android.graphics.Rect;
import android.graphics.YuvImage;
import android.hardware.Camera;
import android.view.Gravity;
import android.view.Surface;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.io.ByteArrayOutputStream;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

import static de.bernhard.musik.mini.Ui.*;

/**
 * Kamera: Vorschau am Handy, gleichzeitig Live-Bild für die Fernbedienung im Browser.
 * Die Kamera läuft nur, solange dieser Reiter offen ist.
 */
@SuppressWarnings("deprecation") // die alte Kamera-Schnittstelle ist die, die Android 4.4 kann
public class CameraTab extends Tab implements SurfaceHolder.Callback, Camera.PreviewCallback {
    private static final int[] QUALITY_W = {640, 960, 1280};
    private static final String[] QUALITY_N = {"Niedrig", "Mittel", "Hoch"};

    private final SurfaceView surface;
    private final AspectFrame frame;
    private final TextView status, link;
    private final Button bFace, bQual, bLight;
    private Camera cam;
    private int camId = -1;
    private boolean surfaceReady, visibleTab;
    private int prevW, prevH;
    private boolean torch;
    private final ExecutorService enc = Executors.newSingleThreadExecutor();
    private final AtomicBoolean encoding = new AtomicBoolean();
    private long lastEnc;
    private byte[] encBuf;

    public CameraTab(MainActivity a) {
        super(a);
        int pad = dp(a, 10);
        LinearLayout root = col(a);

        frame = new AspectFrame(a);
        frame.setBackgroundColor(0xFF000000);
        surface = new SurfaceView(a);
        surface.getHolder().addCallback(this);
        frame.addView(surface, new FrameLayout.LayoutParams(MATCH, MATCH));
        status = text(a, "", 16, DIM, false);
        status.setGravity(Gravity.CENTER);
        status.setPadding(pad * 2, pad * 2, pad * 2, pad * 2);
        FrameLayout stage = new FrameLayout(a);
        stage.addView(frame, new FrameLayout.LayoutParams(MATCH, MATCH, Gravity.CENTER));
        stage.addView(status, new FrameLayout.LayoutParams(MATCH, MATCH));
        root.addView(stage, lp(MATCH, 0, 1));

        LinearLayout keys = row(a);
        keys.setPadding(pad, pad, pad, 0);
        bFace = key(a, "Vorne", 15);
        bQual = key(a, "", 15);
        bLight = key(a, "Licht", 15);
        keys.addView(bFace, lpm(0, dp(a, 44), 1, 0, 0, dp(a, 4), 0));
        keys.addView(bQual, lpm(0, dp(a, 44), 1, dp(a, 4), 0, dp(a, 4), 0));
        keys.addView(bLight, lpm(0, dp(a, 44), 1, dp(a, 4), 0, 0, 0));
        root.addView(keys);
        link = line(a, "", 13, DIM, false);
        link.setGravity(Gravity.CENTER_HORIZONTAL);
        link.setPadding(pad, pad / 2, pad, pad / 2);
        root.addView(link);
        addView(root);

        bFace.setOnClickListener(v -> {
            Store.setFlag("camFront", !Store.flag("camFront", false));
            restart();
        });
        bQual.setOnClickListener(v -> {
            Store.p().edit().putInt("camQ", (quality() + 1) % QUALITY_W.length).apply();
            restart();
        });
        bLight.setOnClickListener(v -> {
            torch = !torch;
            applyTorch();
        });
        updateButtons();
    }

    private int quality() {
        return Math.max(0, Math.min(QUALITY_W.length - 1, Store.p().getInt("camQ", 0)));
    }

    private void updateButtons() {
        bFace.setText(Store.flag("camFront", false) ? "Hinten" : "Vorne");
        bQual.setText("Bild: " + QUALITY_N[quality()]);
        bLight.setTextColor(torch ? ACCENT : TEXT);
    }

    // ---------- Lebenszyklus ----------

    @Override
    public void shown() {
        visibleTab = true;
        update();
    }

    @Override
    public void hidden() {
        visibleTab = false;
        update();
    }

    /** Vom Activity-Lebenszyklus (Pause/Fortsetzen). */
    public void update() {
        boolean want = visibleTab && act.isResumedNow() && surfaceReady;
        if (want && cam == null) start();
        else if (!want && cam != null) stop();
        if (!visibleTab) return;
        if (!act.hasCameraPermission()) {
            status.setText("bTUNES Mini braucht die Erlaubnis für die Kamera.");
            status.setVisibility(VISIBLE);
            act.askCameraPermission();
        }
        tickLink();
    }

    private void restart() {
        stop();
        updateButtons();
        update();
    }

    @Override
    public void surfaceCreated(SurfaceHolder h) {
        surfaceReady = true;
        update();
    }

    @Override
    public void surfaceChanged(SurfaceHolder h, int f, int w, int hh) {}

    @Override
    public void surfaceDestroyed(SurfaceHolder h) {
        surfaceReady = false;
        stop();
    }

    @Override
    protected void onConfigurationChanged(android.content.res.Configuration nc) {
        super.onConfigurationChanged(nc);
        if (cam != null) restart(); // Drehrichtung neu einstellen
    }

    // ---------- Kamera ----------

    private void start() {
        if (!act.hasCameraPermission()) return;
        if (!getContext().getPackageManager().hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY)
                && Camera.getNumberOfCameras() == 0) {
            status.setText("Dieses Gerät hat keine Kamera.");
            status.setVisibility(VISIBLE);
            return;
        }
        boolean front = Store.flag("camFront", false);
        int n = Camera.getNumberOfCameras();
        camId = -1;
        Camera.CameraInfo info = new Camera.CameraInfo();
        for (int i = 0; i < n; i++) {
            Camera.getCameraInfo(i, info);
            if ((info.facing == Camera.CameraInfo.CAMERA_FACING_FRONT) == front) {
                camId = i;
                break;
            }
        }
        if (camId < 0) camId = 0;
        try {
            cam = Camera.open(camId);
        } catch (Exception e) {
            cam = null;
            status.setText("Kamera lässt sich nicht öffnen (wird sie von einer anderen App benutzt?)");
            status.setVisibility(VISIBLE);
            return;
        }
        Camera.getCameraInfo(camId, info);
        try {
            Camera.Parameters p = cam.getParameters();
            Camera.Size s = pick(p.getSupportedPreviewSizes(), QUALITY_W[quality()]);
            if (s != null) p.setPreviewSize(s.width, s.height);
            p.setPreviewFormat(ImageFormat.NV21);
            List<String> fm = p.getSupportedFocusModes();
            if (fm != null && fm.contains(Camera.Parameters.FOCUS_MODE_CONTINUOUS_VIDEO))
                p.setFocusMode(Camera.Parameters.FOCUS_MODE_CONTINUOUS_VIDEO);
            int[] fps = bestFps(p.getSupportedPreviewFpsRange());
            if (fps != null) p.setPreviewFpsRange(fps[0], fps[1]);
            cam.setParameters(p);
            Camera.Size real = cam.getParameters().getPreviewSize();
            prevW = real.width;
            prevH = real.height;

            int disp = displayDegrees();
            int screenRot, viewRot;
            if (info.facing == Camera.CameraInfo.CAMERA_FACING_FRONT) {
                screenRot = (360 - (info.orientation + disp) % 360) % 360; // Vorschau ist gespiegelt
                viewRot = (info.orientation + disp) % 360;
            } else {
                screenRot = (info.orientation - disp + 360) % 360;
                viewRot = screenRot;
            }
            cam.setDisplayOrientation(screenRot);
            boolean sideways = screenRot == 90 || screenRot == 270;
            frame.setAspect(sideways ? prevH : prevW, sideways ? prevW : prevH);

            cam.setPreviewDisplay(surface.getHolder());
            int bufSize = prevW * prevH * ImageFormat.getBitsPerPixel(ImageFormat.NV21) / 8;
            for (int i = 0; i < 3; i++) cam.addCallbackBuffer(new byte[bufSize]);
            cam.setPreviewCallbackWithBuffer(this);
            cam.startPreview();
            torch = false;
            CameraHub.started(viewRot, false, info.facing == Camera.CameraInfo.CAMERA_FACING_FRONT ? "vorne" : "hinten");
            status.setVisibility(GONE);
            bLight.setVisibility(info.facing == Camera.CameraInfo.CAMERA_FACING_FRONT ? INVISIBLE : VISIBLE);
            updateButtons();
            RemoteServer.log("Kamera an: " + prevW + "×" + prevH + ", " + CameraHub.facing());
        } catch (Exception e) {
            RemoteServer.log("Kamera-Fehler: " + e);
            status.setText("Kamera-Fehler: " + e.getMessage());
            status.setVisibility(VISIBLE);
            stop();
        }
    }

    private void stop() {
        if (cam == null) return;
        try {
            cam.setPreviewCallbackWithBuffer(null);
            cam.stopPreview();
        } catch (Exception ignored) {
        }
        try {
            cam.release();
        } catch (Exception ignored) {
        }
        cam = null;
        torch = false;
        CameraHub.stopped();
        RemoteServer.log("Kamera aus");
    }

    private void applyTorch() {
        if (cam == null) return;
        try {
            Camera.Parameters p = cam.getParameters();
            List<String> m = p.getSupportedFlashModes();
            String want = torch ? Camera.Parameters.FLASH_MODE_TORCH : Camera.Parameters.FLASH_MODE_OFF;
            if (m != null && m.contains(want)) {
                p.setFlashMode(want);
                cam.setParameters(p);
            } else if (torch) {
                torch = false;
                Ui.toast(getContext(), "Kein Licht an dieser Kamera");
            }
        } catch (Exception ignored) {
        }
        updateButtons();
    }

    private static Camera.Size pick(List<Camera.Size> l, int targetW) {
        if (l == null || l.isEmpty()) return null;
        Camera.Size best = null;
        for (Camera.Size s : l) {
            // Querformat 4:3 oder 16:9, möglichst nah an der Wunschbreite
            if (best == null || Math.abs(s.width - targetW) < Math.abs(best.width - targetW)
                    || (Math.abs(s.width - targetW) == Math.abs(best.width - targetW) && s.height > best.height))
                best = s;
        }
        return best;
    }

    private static int[] bestFps(List<int[]> l) {
        if (l == null) return null;
        int[] best = null;
        for (int[] r : l) // möglichst bis 15–30 Bilder/s, aber mit gleitender Untergrenze (heller bei wenig Licht)
            if (best == null || (r[1] >= 15000 && (best[1] < 15000 || r[0] < best[0]))) best = r;
        return best;
    }

    private int displayDegrees() {
        int r = act.getWindowManager().getDefaultDisplay().getRotation();
        return r == Surface.ROTATION_90 ? 90 : r == Surface.ROTATION_180 ? 180 : r == Surface.ROTATION_270 ? 270 : 0;
    }

    // ---------- Bilder für die Fernbedienung ----------

    @Override
    public void onPreviewFrame(byte[] data, Camera c) {
        long now = System.currentTimeMillis();
        int interval = quality() == 0 ? 80 : quality() == 1 ? 110 : 150; // ~12/9/7 Bilder pro Sekunde
        if (CameraHub.wanted() && now - lastEnc >= interval && encoding.compareAndSet(false, true)) {
            lastEnc = now;
            if (encBuf == null || encBuf.length != data.length) encBuf = new byte[data.length];
            System.arraycopy(data, 0, encBuf, 0, data.length);
            final byte[] buf = encBuf;
            final int w = prevW, h = prevH;
            enc.execute(() -> {
                try {
                    YuvImage y = new YuvImage(buf, ImageFormat.NV21, w, h, null);
                    ByteArrayOutputStream bo = new ByteArrayOutputStream(64 * 1024);
                    y.compressToJpeg(new Rect(0, 0, w, h), 62, bo);
                    CameraHub.put(bo.toByteArray());
                } catch (Throwable ignored) {
                } finally {
                    encoding.set(false);
                }
            });
        }
        if (c != null) c.addCallbackBuffer(data);
    }

    private long lastLink;

    /** Adresse und Zuschauerzahl anzeigen. */
    private void tickLink() {
        long now = System.currentTimeMillis();
        if (now - lastLink < 2000) return;
        lastLink = now;
        String a = Store.flag("remote", true) ? RemoteServer.address() : null;
        int v = CameraHub.viewers.get();
        link.setText(a == null ? "Fernsteuerung ist aus (Radio-Modus …)" :
                "Im Browser: http://" + a + ":" + RemoteServer.PORT + "  →  Kamera" + (v > 0 ? "   ·   " + v + " schaut zu" : ""));
    }

    private final Runnable ticker = new Runnable() {
        @Override
        public void run() {
            if (visibleTab) tickLink();
            postDelayed(this, 2000);
        }
    };

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        post(ticker);
    }

    @Override
    protected void onDetachedFromWindow() {
        removeCallbacks(ticker);
        super.onDetachedFromWindow();
    }

    /** Hält das Seitenverhältnis der Vorschau (kein verzerrtes Bild). */
    private static class AspectFrame extends FrameLayout {
        private int aw = 4, ah = 3;

        AspectFrame(android.content.Context c) {
            super(c);
        }

        void setAspect(int w, int h) {
            if (w > 0 && h > 0 && (w != aw || h != ah)) {
                aw = w;
                ah = h;
                requestLayout();
            }
        }

        @Override
        protected void onMeasure(int ws, int hs) {
            int W = MeasureSpec.getSize(ws), H = MeasureSpec.getSize(hs);
            if (W == 0 || H == 0) {
                super.onMeasure(ws, hs);
                return;
            }
            int w = W, h = W * ah / aw;
            if (h > H) {
                h = H;
                w = H * aw / ah;
            }
            super.onMeasure(MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(h, MeasureSpec.EXACTLY));
        }
    }
}
