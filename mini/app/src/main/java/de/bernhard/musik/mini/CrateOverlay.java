package de.bernhard.musik.mini;

import android.graphics.Bitmap;
import android.view.Gravity;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.json.JSONArray;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static de.bernhard.musik.mini.Ui.*;

/** Vollbild mit der Plattenkiste: zufällige, vollständige Alben mit Cover. */
public class CrateOverlay extends FrameLayout {
    private static final int N = 24;      // Platten in der Kiste (Speicher des alten Handys schonen)
    private static final int PX = 384;    // Covergröße in der Kiste

    private final MainActivity act;
    private final CrateView crate;
    private final TextView tTitle, tArtist, tLoad;
    private int loadId;
    private boolean open;

    public CrateOverlay(MainActivity a) {
        super(a);
        act = a;
        setBackgroundColor(BG);
        setClickable(true); // nichts darunter antippen
        int pad = dp(a, 10);
        LinearLayout root = col(a);

        LinearLayout head = row(a);
        head.setPadding(pad, pad, pad, 0);
        TextView h = line(a, "Plattenkiste", 20, TEXT, true);
        head.addView(h, lp(0, WRAP, 1));
        Button bMix = key(a, "Neu mischen", 15);
        Button bClose = key(a, "Schließen", 15);
        head.addView(bMix, lpm(WRAP, dp(a, 40), 0, dp(a, 6), 0, 0, 0));
        head.addView(bClose, lpm(WRAP, dp(a, 40), 0, dp(a, 6), 0, 0, 0));
        root.addView(head);

        FrameLayout stage = new FrameLayout(a);
        crate = new CrateView(a);
        stage.addView(crate, new FrameLayout.LayoutParams(MATCH, MATCH));
        tLoad = text(a, "Suche Platten …", 15, DIM, false);
        tLoad.setGravity(Gravity.CENTER);
        stage.addView(tLoad, new FrameLayout.LayoutParams(MATCH, MATCH));
        root.addView(stage, lp(MATCH, 0, 1));

        tTitle = line(a, "", 20, TEXT, true);
        tArtist = line(a, "", 15, DIM, false);
        tTitle.setGravity(Gravity.CENTER_HORIZONTAL);
        tArtist.setGravity(Gravity.CENTER_HORIZONTAL);
        root.addView(tTitle, lpm(MATCH, WRAP, 0, pad, 0, pad, 0));
        root.addView(tArtist, lpm(MATCH, WRAP, 0, pad, 0, pad, 0));

        LinearLayout keys = row(a);
        keys.setGravity(Gravity.CENTER);
        keys.setPadding(pad, pad, pad, pad);
        Button bUp = key(a, "‹", 22);
        Button bPlay = key(a, "Auflegen", 17);
        bPlay.setTextColor(0xFF231A0E);
        bPlay.setBackgroundDrawable(pressable(a, ACCENT, 0xFFB57F2E, 12));
        Button bDown = key(a, "›", 22);
        keys.addView(bUp, lpm(dp(a, 56), dp(a, 48), 0, 0, 0, dp(a, 8), 0));
        keys.addView(bPlay, lpm(0, dp(a, 48), 1, 0, 0, 0, 0));
        keys.addView(bDown, lpm(dp(a, 56), dp(a, 48), 0, dp(a, 8), 0, 0, 0));
        root.addView(keys);
        TextView hint = line(a, "Nach unten oder links wischen zum Blättern · Cover antippen zum Auflegen", 12, DIM, false);
        hint.setGravity(Gravity.CENTER_HORIZONTAL);
        root.addView(hint, lpm(MATCH, WRAP, 0, pad, 0, pad, pad));
        addView(root);

        bClose.setOnClickListener(v -> close());
        bMix.setOnClickListener(v -> fill());
        bUp.setOnClickListener(v -> crate.nudge(-1));
        bDown.setOnClickListener(v -> crate.nudge(1));
        bPlay.setOnClickListener(v -> crate.pickCurrent());

        crate.setListener(new CrateView.Listener() {
            @Override
            public void index(int i) {
                CrateView.Entry e = crate.entry(i);
                if (e == null) return;
                tTitle.setText(e.album.name);
                tArtist.setText(e.album.artist);
            }

            @Override
            public void pick(int i) {
                CrateView.Entry e = crate.entry(i);
                if (e != null) playAlbum(e.album);
            }
        });
        setVisibility(GONE);
    }

    public boolean isOpen() {
        return open;
    }

    public void open() {
        if (!act.hasAudioPermission()) {
            Ui.toast(getContext(), "Erst den Zugriff auf die Musik erlauben");
            act.askPermissions();
            return;
        }
        open = true;
        setVisibility(VISIBLE);
        fill();
    }

    public void close() {
        open = false;
        loadId++;
        setVisibility(GONE);
        crate.clear();
    }

    /** Neue zufällige Auswahl. Zuerst Alben, die zuletzt nicht in der Kiste waren. */
    private void fill() {
        final int id = ++loadId;
        crate.clear();
        tTitle.setText("");
        tArtist.setText("");
        tLoad.setText("Suche Platten …");
        tLoad.setVisibility(VISIBLE);
        new Thread(() -> {
            List<MusicLib.Album> all = MusicLib.completeAlbums(getContext());
            Set<Long> seen = new HashSet<>();
            JSONArray js = Store.arr("crateSeen");
            for (int i = 0; i < js.length(); i++) seen.add(js.optLong(i));
            List<MusicLib.Album> fresh = new ArrayList<>(), old = new ArrayList<>();
            for (MusicLib.Album a : all) (seen.contains(a.id) ? old : fresh).add(a);
            if (fresh.size() < 12) { // alle schon gesehen: von vorn anfangen
                seen.clear();
                fresh.addAll(old);
                old.clear();
            }
            Collections.shuffle(fresh);
            Collections.shuffle(old);
            List<MusicLib.Album> pool = new ArrayList<>(fresh);
            pool.addAll(old);
            int got = 0;
            for (MusicLib.Album a : pool) {
                if (id != loadId || got >= N) break;
                final Bitmap b = coverSync(a.art());
                if (b == null) continue; // nur Alben mit Cover
                got++;
                seen.add(a.id);
                final MusicLib.Album fa = a;
                post(() -> {
                    if (id != loadId) return;
                    crate.add(new CrateView.Entry(fa, b));
                    tLoad.setVisibility(GONE);
                });
            }
            JSONArray out = new JSONArray();
            for (Long s : seen) out.put(s);
            Store.arr("crateSeen", out);
            final int fGot = got, fAll = all.size();
            post(() -> {
                if (id != loadId || fGot > 0) return;
                tLoad.setText(fAll == 0
                        ? "Keine vollständigen Alben gefunden.\n(Alben mit mindestens 4 Titeln und lückenlosen Titelnummern)"
                        : "Keine Alben mit Cover gefunden.");
                tLoad.setVisibility(VISIBLE);
            });
        }, "crate").start();
    }

    /** Cover laden und auf feste Größe bringen (spart Speicher). */
    private Bitmap coverSync(String src) {
        final Bitmap[] res = {null};
        final Object lock = new Object();
        final boolean[] done = {false};
        Images.load(src, PX, b -> {
            synchronized (lock) {
                res[0] = b;
                done[0] = true;
                lock.notifyAll();
            }
        });
        synchronized (lock) {
            long until = System.currentTimeMillis() + 8000;
            while (!done[0]) {
                long w = until - System.currentTimeMillis();
                if (w <= 0) break;
                try {
                    lock.wait(w);
                } catch (InterruptedException e) {
                    return null;
                }
            }
        }
        Bitmap b = res[0];
        if (b == null || b.getWidth() < 32) return null;
        return Bitmap.createScaledBitmap(b, PX, PX, true);
    }

    private void playAlbum(final MusicLib.Album al) {
        new Thread(() -> {
            final List<Item> l = MusicLib.tracks(getContext(), al);
            post(() -> {
                PlayerService s = PlayerService.get();
                if (s != null && !l.isEmpty()) {
                    s.setShuffle(false); // gemischt wird in der Kiste – das Album läuft in seiner Reihenfolge
                    s.play(l, 0, 0);
                }
                close();
                act.showPlatte();
            });
        }, "crate-play").start();
    }
}
