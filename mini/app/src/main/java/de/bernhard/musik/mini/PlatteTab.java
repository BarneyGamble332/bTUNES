package de.bernhard.musik.mini;

import android.app.AlertDialog;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;

import static de.bernhard.musik.mini.Ui.*;

/** Startansicht: der Plattenspieler mit Tasten. */
public class PlatteTab extends Tab {
    private TurntableView tt;
    private TextView title, sub, info, tPos, tDur, remoteLine;
    private long lastAddr;
    private SeekBar seek;
    private IconKey bPlay, bPrev, bNext;
    private Button bShuffle, bRepeat, bBack15, bFwd30, bChapPrev, bChapNext;
    private LinearLayout seekRow, extraRow, modeRow;
    private boolean dragging;
    private String coverSrc = "\u0000";

    public PlatteTab(MainActivity a) {
        super(a);
        build();
    }

    public void build() {
        removeAllViews();
        coverSrc = "\u0000";
        boolean land = getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE;
        android.content.Context c = getContext();
        int pad = dp(c, 12);

        tt = new TurntableView(c);
        tt.setActions(new TurntableView.Actions() {
            @Override
            public void tap() {
                PlayerService s = svc();
                if (s != null) s.toggle();
            }

            @Override
            public void swipe(int dir) {
                PlayerService s = svc();
                if (s == null) return;
                if (dir > 0) s.next();
                else s.prev();
            }
        });

        LinearLayout panel = col(c);
        panel.setPadding(pad, 0, pad, pad);
        title = line(c, "", 22, TEXT, true);
        sub = line(c, "", 15, DIM, false);
        info = line(c, "", 14, ACCENT, false);
        title.setGravity(Gravity.CENTER_HORIZONTAL);
        sub.setGravity(Gravity.CENTER_HORIZONTAL);
        info.setGravity(Gravity.CENTER_HORIZONTAL);
        info.setOnClickListener(v -> chapterList());
        panel.addView(title, lp(MATCH, WRAP, 0));
        panel.addView(sub, lp(MATCH, WRAP, 0));
        panel.addView(info, lp(MATCH, WRAP, 0));

        seekRow = row(c);
        tPos = text(c, "0:00", 13, DIM, false);
        tDur = text(c, "0:00", 13, DIM, false);
        seek = new SeekBar(c);
        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar sb, int v, boolean user) {
                if (user) tPos.setText(time(v * 1000L));
            }

            @Override
            public void onStartTrackingTouch(SeekBar sb) {
                dragging = true;
            }

            @Override
            public void onStopTrackingTouch(SeekBar sb) {
                dragging = false;
                PlayerService s = svc();
                if (s != null) s.seek(sb.getProgress() * 1000L);
            }
        });
        seekRow.addView(tPos);
        seekRow.addView(seek, lp(0, WRAP, 1));
        seekRow.addView(tDur);
        panel.addView(seekRow, lpm(MATCH, WRAP, 0, 0, dp(c, 4), 0, 0));

        LinearLayout keys = row(c);
        keys.setGravity(Gravity.CENTER);
        int k = dp(c, 56), kb = dp(c, 76), m = dp(c, 6);
        bShuffle = key(c, "Zufall", 13);
        bPrev = new IconKey(c, IconKey.PREV, false);
        bPlay = new IconKey(c, IconKey.PLAY, true);
        bNext = new IconKey(c, IconKey.NEXT, false);
        bRepeat = key(c, "Wdh.", 13);
        keys.addView(bShuffle, lpm(dp(c, 64), dp(c, 40), 0, m, 0, m, 0));
        keys.addView(bPrev, lpm(k, k, 0, m, 0, m, 0));
        keys.addView(bPlay, lpm(kb, kb, 0, m, 0, m, 0));
        keys.addView(bNext, lpm(k, k, 0, m, 0, m, 0));
        keys.addView(bRepeat, lpm(dp(c, 64), dp(c, 40), 0, m, 0, m, 0));
        panel.addView(keys, lpm(MATCH, WRAP, 0, 0, dp(c, 6), 0, 0));

        extraRow = row(c);
        extraRow.setGravity(Gravity.CENTER);
        bBack15 = key(c, "−15 s", 14);
        bChapPrev = key(c, "‹ Kapitel", 14);
        bChapNext = key(c, "Kapitel ›", 14);
        bFwd30 = key(c, "+30 s", 14);
        int eh = dp(c, 40);
        extraRow.addView(bBack15, lpm(0, eh, 1, m, 0, m, 0));
        extraRow.addView(bChapPrev, lpm(0, eh, 1, m, 0, m, 0));
        extraRow.addView(bChapNext, lpm(0, eh, 1, m, 0, m, 0));
        extraRow.addView(bFwd30, lpm(0, eh, 1, m, 0, m, 0));
        panel.addView(extraRow, lpm(MATCH, WRAP, 0, 0, dp(c, 10), 0, 0));

        modeRow = row(c);
        modeRow.setGravity(Gravity.CENTER);
        Button bCrate = key(c, "Plattenkiste", 15);
        bCrate.setTextColor(ACCENT);
        bCrate.setOnClickListener(v -> act.openCrate());
        modeRow.addView(bCrate, lpm(0, dp(c, 40), 1, 0, 0, m, 0));
        Button bMode = key(c, "Radio-Modus …", 14);
        bMode.setTextColor(DIM);
        bMode.setOnClickListener(v -> act.radioModeDialog());
        modeRow.addView(bMode, lpm(0, dp(c, 40), 1, m, 0, 0, 0));
        panel.addView(modeRow, lpm(MATCH, WRAP, 0, 0, dp(c, 10), 0, 0));
        remoteLine = line(c, "", 13, DIM, false);
        remoteLine.setGravity(Gravity.CENTER_HORIZONTAL);
        panel.addView(remoteLine, lpm(MATCH, WRAP, 0, 0, dp(c, 6), 0, 0));
        lastAddr = 0;

        bPlay.setOnClickListener(v -> {
            PlayerService s = svc();
            if (s != null) s.toggle();
        });
        bPrev.setOnClickListener(v -> {
            PlayerService s = svc();
            if (s != null) s.prev();
        });
        bNext.setOnClickListener(v -> {
            PlayerService s = svc();
            if (s != null) s.next();
        });
        bShuffle.setOnClickListener(v -> {
            PlayerService s = svc();
            if (s != null) s.setShuffle(!s.shuffle());
        });
        bRepeat.setOnClickListener(v -> {
            PlayerService s = svc();
            if (s != null) s.cycleRepeat();
        });
        bBack15.setOnClickListener(v -> {
            PlayerService s = svc();
            if (s != null) s.skip(-15000);
        });
        bFwd30.setOnClickListener(v -> {
            PlayerService s = svc();
            if (s != null) s.skip(30000);
        });
        bChapPrev.setOnClickListener(v -> jumpChapter(-1));
        bChapNext.setOnClickListener(v -> jumpChapter(1));

        if (land) {
            LinearLayout r = row(c);
            r.addView(tt, lp(0, MATCH, 1));
            LinearLayout right = col(c);
            right.setGravity(Gravity.CENTER_VERTICAL);
            right.addView(panel, lp(MATCH, WRAP, 0));
            r.addView(right, lp(0, MATCH, 1));
            addView(r);
        } else {
            LinearLayout r = col(c);
            r.addView(tt, lp(MATCH, 0, 1));
            r.addView(panel, lp(MATCH, WRAP, 0));
            addView(r);
        }
        playerChanged();
    }

    @Override
    protected void onConfigurationChanged(Configuration nc) {
        super.onConfigurationChanged(nc);
        build();
    }

    private void jumpChapter(int dir) {
        PlayerService s = svc();
        if (s == null) return;
        Item it = s.current();
        if (it == null || it.chapStarts.isEmpty()) return;
        long pos = s.position();
        int c = it.chapterAt(pos);
        int t;
        if (dir < 0) {
            // innerhalb der ersten Sekunden eines Kapitels: zum vorigen, sonst an den Anfang des aktuellen
            if (c >= 0 && pos - it.chapStarts.get(c)[0] > 4000) t = c;
            else t = Math.max(0, c - 1);
        } else t = Math.min(it.chapStarts.size() - 1, c + 1);
        s.seek(it.chapStarts.get(t)[0]);
    }

    private void chapterList() {
        PlayerService s = svc();
        if (s == null) return;
        final Item it = s.current();
        if (it == null || it.chapStarts.isEmpty()) return;
        String[] names = new String[it.chapStarts.size()];
        for (int i = 0; i < names.length; i++) names[i] = time(it.chapStarts.get(i)[0]) + "   " + it.chapTitles.get(i);
        new AlertDialog.Builder(getContext())
                .setTitle("Kapitel")
                .setItems(names, (d, i) -> {
                    PlayerService s2 = svc();
                    if (s2 != null) s2.seek(it.chapStarts.get(i)[0]);
                })
                .setNegativeButton("Schließen", null)
                .show();
    }

    @Override
    public void playerChanged() {
        PlayerService s = svc();
        Item it = s == null ? null : s.current();
        if (it == null) {
            title.setText("bTUNES Mini");
            sub.setText(s != null && s.hasLast() ? "Auf die Platte tippen: weiterspielen" : "Musik, Radio oder Podcast auswählen");
            info.setText("");
            seekRow.setVisibility(View.INVISIBLE);
            extraRow.setVisibility(View.GONE);
            bPlay.setKind(IconKey.PLAY);
            tt.setSpinning(false);
            setCover(null, "bTUNES Mini");
            styleToggles(s);
            return;
        }
        boolean radio = it.type == Item.RADIO;
        title.setText(it.title);
        String err = s.error();
        if (radio) {
            sub.setText(s.streamTitle() != null ? s.streamTitle() : it.sub);
            info.setText(err != null ? err : s.buffering() ? "Verbinde …" : "Live");
        } else {
            sub.setText(it.sub);
            info.setText(err != null ? err : "");
        }
        seekRow.setVisibility(radio ? View.INVISIBLE : View.VISIBLE);
        extraRow.setVisibility(it.type == Item.PODCAST ? View.VISIBLE : View.GONE);
        boolean hasChap = !it.chapStarts.isEmpty();
        bChapPrev.setVisibility(hasChap ? View.VISIBLE : View.GONE);
        bChapNext.setVisibility(hasChap ? View.VISIBLE : View.GONE);
        boolean on = s.active();
        bPlay.setKind(on ? IconKey.PAUSE : IconKey.PLAY);
        tt.setSpinning(s.playing());
        setCover(it.art, radio ? it.title : it.sub);
        styleToggles(s);
        tick();
    }

    private void styleToggles(PlayerService s) {
        Item it = s == null ? null : s.current();
        boolean music = it == null || it.type == Item.MUSIC;
        bShuffle.setVisibility(music ? View.VISIBLE : View.INVISIBLE);
        bRepeat.setVisibility(music ? View.VISIBLE : View.INVISIBLE);
        if (s == null) return;
        bShuffle.setTextColor(s.shuffle() ? ACCENT : DIM);
        int r = s.repeat();
        bRepeat.setText(r == 2 ? "Wdh. 1" : "Wdh.");
        bRepeat.setTextColor(r > 0 ? ACCENT : DIM);
    }

    private void setCover(final String src, final String label) {
        if (src == null ? coverSrc == null : src.equals(coverSrc)) return;
        coverSrc = src;
        tt.setCover(null, label);
        if (src == null) return;
        Images.load(src, 600, (Bitmap b) -> {
            if (src.equals(coverSrc) && b != null) tt.setCover(b, label);
        });
    }

    /** Position und Kapitel aktualisieren (läuft alle halbe Sekunde). */
    private void tick() {
        long now = System.currentTimeMillis();
        if (now - lastAddr > 10000) { // Adresse für die Fernbedienung anzeigen
            lastAddr = now;
            String a = Store.flag("remote", true) ? RemoteServer.address() : null;
            remoteLine.setText(a == null ? "" : "Fernbedienung im Browser: http://" + a + ":" + RemoteServer.PORT);
        }
        PlayerService s = svc();
        if (s == null) return;
        Item it = s.current();
        if (it == null) return;
        long pos = s.position(), dur = s.duration();
        if (it.type != Item.RADIO && !dragging) {
            seek.setMax((int) Math.max(1, dur / 1000));
            seek.setProgress((int) (pos / 1000));
            tPos.setText(time(pos));
            tDur.setText(dur > 0 ? time(dur) : "–:––");
        }
        if (it.type == Item.PODCAST && !it.chapStarts.isEmpty() && s.error() == null) {
            int c = it.chapterAt(pos);
            info.setText(c >= 0 ? "Kapitel " + (c + 1) + "/" + it.chapStarts.size() + ": " + it.chapTitles.get(c) : "Kapitel anzeigen");
        }
        tt.setSpinning(s.playing());
    }

    private final Runnable ticker = new Runnable() {
        @Override
        public void run() {
            tick();
            postDelayed(this, 500);
        }
    };

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        removeCallbacks(ticker);
        post(ticker);
    }

    @Override
    protected void onDetachedFromWindow() {
        removeCallbacks(ticker);
        super.onDetachedFromWindow();
    }
}
