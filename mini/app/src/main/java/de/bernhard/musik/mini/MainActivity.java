package de.bernhard.musik.mini;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;

import java.util.ArrayList;
import java.util.List;

import static de.bernhard.musik.mini.Ui.*;

public class MainActivity extends Activity implements PlayerService.Listener {
    public static final String EXTRA_BOOT = "boot";
    public static final String EXTRA_CONFIRM = "confirm";
    private static java.lang.ref.WeakReference<MainActivity> shown = new java.lang.ref.WeakReference<>(null);
    private boolean resumed;
    private AlertDialog confirmDlg;

    /** Die App, wenn sie gerade im Vordergrund ist. */
    public static MainActivity visible() {
        MainActivity a = shown.get();
        return a != null && a.resumed ? a : null;
    }
    private static final long DIM_AFTER = 60000;

    private final List<Tab> tabs = new ArrayList<>();
    private final List<Button> tabKeys = new ArrayList<>();
    private int current = -1;
    private PlatteTab platte;
    private MusikTab musik;
    private PlayerService svc;
    private CrateOverlay crate;
    private CameraTab camera;
    private boolean bootStart;
    private final Handler h = new Handler(Looper.getMainLooper());
    private boolean dimmed, swallow;

    private final ServiceConnection conn = new ServiceConnection() {
        @Override
        public void onServiceConnected(ComponentName n, IBinder b) {
            svc = ((PlayerService.Local) b).svc();
            svc.addListener(MainActivity.this);
            if (bootStart || (getIntent() != null && getIntent().getBooleanExtra(EXTRA_CONFIRM, false))) {
                bootStart = false;
                if (!svc.active()) svc.resumeLast();
            }
            changed();
        }

        @Override
        public void onServiceDisconnected(ComponentName n) {
            svc = null;
        }
    };

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        bootStart = getIntent() != null && getIntent().getBooleanExtra(EXTRA_BOOT, false);
        if (bootStart || (getIntent() != null && getIntent().getBooleanExtra(EXTRA_CONFIRM, false))) {
            // nach dem Einschalten auch über der Sperre anzeigen
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED
                    | WindowManager.LayoutParams.FLAG_DISMISS_KEYGUARD | WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON);
        }
        getWindow().getDecorView().setBackgroundColor(BG);

        LinearLayout root = col(this);
        root.setBackgroundColor(BG);
        FrameLayout content = new FrameLayout(this);
        root.addView(content, lp(MATCH, 0, 1));

        platte = new PlatteTab(this);
        musik = new MusikTab(this);
        tabs.add(platte);
        tabs.add(musik);
        tabs.add(new RadioTab(this));
        tabs.add(new PodcastTab(this));
        camera = new CameraTab(this);
        tabs.add(camera);
        for (Tab t : tabs) {
            t.setVisibility(View.GONE);
            content.addView(t, new FrameLayout.LayoutParams(MATCH, MATCH));
        }

        LinearLayout bar = row(this);
        bar.setBackgroundColor(PANEL);
        bar.setPadding(dp(this, 4), dp(this, 4), dp(this, 4), dp(this, 4));
        String[] names = {"Platte", "Musik", "Radio", "Podcasts", "Kamera"};
        for (int i = 0; i < names.length; i++) {
            final int idx = i;
            Button b = key(this, names[i], 14);
            b.setGravity(Gravity.CENTER);
            b.setOnClickListener(v -> show(idx));
            tabKeys.add(b);
            bar.addView(b, lpm(0, dp(this, 46), 1, dp(this, 2), 0, dp(this, 2), 0));
        }
        root.addView(bar, lp(MATCH, WRAP, 0));
        FrameLayout top = new FrameLayout(this);
        top.addView(root, new FrameLayout.LayoutParams(MATCH, MATCH));
        crate = new CrateOverlay(this);
        top.addView(crate, new FrameLayout.LayoutParams(MATCH, MATCH));
        setContentView(top);

        Intent si = new Intent(this, PlayerService.class);
        try {
            startService(si);
        } catch (Exception ignored) {
        }
        bindService(si, conn, Context.BIND_AUTO_CREATE);

        show(0);
        askPermissions();
    }

    @Override
    protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        if (i != null && i.getBooleanExtra(EXTRA_CONFIRM, false))
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED
                    | WindowManager.LayoutParams.FLAG_DISMISS_KEYGUARD | WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON);
        if (i != null && i.getBooleanExtra(EXTRA_BOOT, false)) {
            if (svc != null && !svc.active()) svc.resumeLast();
            else bootStart = true;
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        resumed = true;
        shown = new java.lang.ref.WeakReference<>(this);
        h.post(this::confirmPending);
        camera.update();
        applyScreenMode();
        wake();
        if (current >= 0) tabs.get(current).shown();
    }

    @Override
    protected void onPause() {
        resumed = false;
        camera.update(); // Kamera freigeben, wenn die App nicht sichtbar ist
        h.removeCallbacks(dimR);
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        if (svc != null) svc.removeListener(this);
        try {
            unbindService(conn);
        } catch (Exception ignored) {
        }
        super.onDestroy();
    }

    public void show(int i) {
        if (i == current) {
            tabs.get(i).back();
            return;
        }
        if (current >= 0) tabs.get(current).hidden();
        current = i;
        for (int k = 0; k < tabs.size(); k++) {
            tabs.get(k).setVisibility(k == i ? View.VISIBLE : View.GONE);
            tabKeys.get(k).setTextColor(k == i ? ACCENT : DIM);
        }
        tabs.get(i).shown();
    }

    public void showPlatte() {
        show(0);
    }

    public void openCrate() {
        crate.open();
    }

    @Override
    public void onBackPressed() {
        if (crate.isOpen()) {
            crate.close();
            return;
        }
        if (current >= 0 && tabs.get(current).back()) return;
        if (current != 0) {
            show(0);
            return;
        }
        moveTaskToBack(true); // nicht beenden – Musik läuft weiter
    }

    @Override
    public void changed() {
        for (Tab t : tabs) t.playerChanged();
    }

    // ---------- Löschen bestätigen (angefordert über die Fernbedienung) ----------

    public void confirmPending() {
        if (confirmDlg != null && confirmDlg.isShowing()) return;
        final Transfer.DeleteReq r = Transfer.nextPending();
        if (r == null) return;
        wake();
        String who = r.artist == null || r.artist.isEmpty() ? "" : " von " + r.artist;
        confirmDlg = new AlertDialog.Builder(this)
                .setTitle("Album löschen?")
                .setMessage("„" + r.name + "“" + who + "\n" + r.count + " Titel · " + Transfer.size(r.bytes)
                        + "\n\nDas Löschen wurde über die Fernbedienung angefordert. Die Dateien werden vom Handy entfernt.")
                .setCancelable(false)
                .setPositiveButton("Löschen", (d, w) -> {
                    if (!"waiting".equals(r.state)) {
                        Ui.toast(this, "Anfrage ist abgelaufen – nichts gelöscht");
                        h.post(this::confirmPending);
                        return;
                    }
                    // läuft gerade etwas aus diesem Album? Dann anhalten
                    if (svc != null && svc.current() != null && ("a" + r.albumId).equals(svc.current().group)) svc.pause();
                    Transfer.delete(this, r, () -> {
                        Ui.toast(this, "deleted".equals(r.state) ? "Gelöscht: " + r.name : "Nicht alles ließ sich löschen");
                        musik.reload();
                        confirmPending();
                    });
                })
                .setNegativeButton("Behalten", (d, w) -> {
                    Transfer.keep(r);
                    h.post(this::confirmPending);
                })
                .create();
        confirmDlg.show();
        // abgelaufene Anfrage: Frage wieder schließen
        h.postDelayed(new Runnable() {
            @Override
            public void run() {
                if (confirmDlg == null || !confirmDlg.isShowing()) return;
                if (!"waiting".equals(r.state)) {
                    confirmDlg.dismiss();
                    confirmPending();
                } else h.postDelayed(this, 3000);
            }
        }, 3000);
    }

    // ---------- Berechtigungen ----------

    public boolean isResumedNow() {
        return resumed;
    }

    public boolean hasCameraPermission() {
        return Build.VERSION.SDK_INT < 23 || checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED;
    }

    private boolean askedCam;

    public void askCameraPermission() {
        if (Build.VERSION.SDK_INT < 23 || askedCam) return;
        askedCam = true;
        requestPermissions(new String[]{Manifest.permission.CAMERA}, 2);
    }

    private String audioPerm() {
        return Build.VERSION.SDK_INT >= 33 ? "android.permission.READ_MEDIA_AUDIO" : Manifest.permission.READ_EXTERNAL_STORAGE;
    }

    public boolean hasAudioPermission() {
        return Build.VERSION.SDK_INT < 23 || checkSelfPermission(audioPerm()) == PackageManager.PERMISSION_GRANTED;
    }

    private boolean asked;

    public void askPermissions() {
        if (Build.VERSION.SDK_INT < 23 || asked) return;
        asked = true;
        List<String> l = new ArrayList<>();
        if (!hasAudioPermission()) l.add(audioPerm());
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission("android.permission.POST_NOTIFICATIONS") != PackageManager.PERMISSION_GRANTED)
            l.add("android.permission.POST_NOTIFICATIONS");
        if (!l.isEmpty()) requestPermissions(l.toArray(new String[0]), 1);
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] perms, int[] res) {
        if (code == 2) {
            camera.update();
            return;
        }
        if (hasAudioPermission()) musik.reload();
    }

    // ---------- Radio-Modus: Bildschirm an, abdunkeln, Autostart ----------

    public void radioModeDialog() {
        final String[] items = {"Bildschirm anlassen", "Nach 1 Minute ohne Berührung abdunkeln",
                "Nach dem Einschalten des Handys automatisch weiterspielen",
                "Fernsteuerung im WLAN erlauben (Browser oder bTUNES)"};
        final String[] keys = {"keepOn", "dim", "autostart", "remote"};
        final boolean[] on = new boolean[keys.length];
        for (int i = 0; i < keys.length; i++) on[i] = Store.flag(keys[i], true);
        new AlertDialog.Builder(this)
                .setTitle("Radio-Modus")
                .setMultiChoiceItems(items, on, (d, i, v) -> on[i] = v)
                .setPositiveButton("OK", (d, w) -> {
                    for (int i = 0; i < keys.length; i++) Store.setFlag(keys[i], on[i]);
                    if (svc != null) svc.setRemote(on[3]);
                    applyScreenMode();
                    wake();
                })
                .setNegativeButton("Abbrechen", null)
                .show();
    }

    private void applyScreenMode() {
        if (Store.flag("keepOn", true)) getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        else getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
    }

    private final Runnable dimR = () -> setDim(true);

    private void wake() {
        if (dimmed) setDim(false);
        h.removeCallbacks(dimR);
        if (Store.flag("dim", true) && Store.flag("keepOn", true)) h.postDelayed(dimR, DIM_AFTER);
    }

    private void setDim(boolean d) {
        dimmed = d;
        WindowManager.LayoutParams a = getWindow().getAttributes();
        a.screenBrightness = d ? 0.02f : WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE;
        getWindow().setAttributes(a);
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent ev) {
        int a = ev.getActionMasked();
        if (a == MotionEvent.ACTION_DOWN) {
            swallow = dimmed; // erste Berührung im abgedunkelten Zustand weckt nur auf
            wake();
        }
        if (swallow) {
            if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) swallow = false;
            return true;
        }
        return super.dispatchTouchEvent(ev);
    }
}
