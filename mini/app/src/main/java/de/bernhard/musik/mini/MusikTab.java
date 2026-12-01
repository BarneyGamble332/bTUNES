package de.bernhard.musik.mini;

import android.content.Context;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AbsListView;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.GridView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import static de.bernhard.musik.mini.Ui.*;

/** Eigene Musik: Alben mit Cover, Titel eines Albums. */
public class MusikTab extends Tab {
    private List<MusicLib.Album> albums = new ArrayList<>();
    private MusicLib.Album open;
    private List<Item> tracks = new ArrayList<>();
    private final LinearLayout gridPane, trackPane;
    private final GridView grid;
    private final ListView list;
    private final TextView empty, albumTitle, albumSub;
    private final BaseAdapter gridAd, listAd;
    private boolean loaded, loading;

    public MusikTab(MainActivity a) {
        super(a);
        final Context c = a;
        int pad = dp(c, 10);

        // ----- Alben -----
        gridPane = col(c);
        LinearLayout head = row(c);
        head.setPadding(pad, pad, pad, pad / 2);
        TextView h = line(c, "Meine Musik", 20, TEXT, true);
        head.addView(h, lp(0, WRAP, 1));
        Button bAll = key(c, "Alles zufällig", 14);
        Button bScan = key(c, "Neu einlesen", 14);
        head.addView(bAll, lpm(WRAP, dp(c, 38), 0, dp(c, 6), 0, 0, 0));
        head.addView(bScan, lpm(WRAP, dp(c, 38), 0, dp(c, 6), 0, 0, 0));
        gridPane.addView(head);
        empty = text(c, "", 15, DIM, false);
        empty.setPadding(pad * 2, pad * 2, pad * 2, pad * 2);
        empty.setGravity(Gravity.CENTER);
        gridPane.addView(empty, lp(MATCH, WRAP, 0));
        grid = new GridView(c);
        grid.setColumnWidth(dp(c, 118));
        grid.setNumColumns(GridView.AUTO_FIT);
        grid.setStretchMode(GridView.STRETCH_COLUMN_WIDTH);
        grid.setVerticalSpacing(dp(c, 8));
        grid.setHorizontalSpacing(dp(c, 8));
        grid.setPadding(pad, 0, pad, pad);
        grid.setClipToPadding(false);
        grid.setSelector(android.R.color.transparent);
        gridAd = new BaseAdapter() {
            public int getCount() {
                return albums.size();
            }

            public Object getItem(int i) {
                return albums.get(i);
            }

            public long getItemId(int i) {
                return i;
            }

            public View getView(int i, View v, ViewGroup parent) {
                Cell cell = v instanceof Cell ? (Cell) v : new Cell(c);
                MusicLib.Album al = albums.get(i);
                cell.t1.setText(al.name);
                cell.t2.setText(al.artist);
                Images.into(cell.img, al.art(), 300, android.R.color.transparent);
                return cell;
            }
        };
        grid.setAdapter(gridAd);
        grid.setOnItemClickListener((p, v, i, id) -> openAlbum(albums.get(i)));
        gridPane.addView(grid, lp(MATCH, 0, 1));

        // ----- Titel eines Albums -----
        trackPane = col(c);
        LinearLayout th = row(c);
        th.setPadding(pad, pad, pad, pad / 2);
        Button bBack = key(c, "‹ Alben", 15);
        bBack.setOnClickListener(v -> back());
        th.addView(bBack, lp(WRAP, dp(c, 40), 0));
        LinearLayout tt = col(c);
        tt.setPadding(dp(c, 12), 0, 0, 0);
        albumTitle = line(c, "", 18, TEXT, true);
        albumSub = line(c, "", 14, DIM, false);
        tt.addView(albumTitle);
        tt.addView(albumSub);
        th.addView(tt, lp(0, WRAP, 1));
        trackPane.addView(th);
        LinearLayout tk = row(c);
        tk.setPadding(pad, 0, pad, pad / 2);
        Button bPlay = key(c, "Album abspielen", 15);
        Button bShuf = key(c, "Zufällig", 15);
        tk.addView(bPlay, lpm(0, dp(c, 42), 1, 0, 0, dp(c, 6), 0));
        tk.addView(bShuf, lpm(0, dp(c, 42), 1, dp(c, 6), 0, 0, 0));
        trackPane.addView(tk);
        list = new ListView(c);
        list.setDivider(null);
        listAd = new BaseAdapter() {
            public int getCount() {
                return tracks.size();
            }

            public Object getItem(int i) {
                return tracks.get(i);
            }

            public long getItemId(int i) {
                return i;
            }

            public View getView(int i, View v, ViewGroup parent) {
                Row r = v instanceof Row ? (Row) v : new Row(c, 0);
                Item it = tracks.get(i);
                PlayerService s = svc();
                Item cur = s == null ? null : s.current();
                boolean now = cur != null && it.id.equals(cur.id);
                r.t1.setText((i + 1) + ".  " + it.title);
                r.t1.setTextColor(now ? ACCENT : TEXT);
                r.t2.setText(it.sub);
                r.right.setText(time(it.durMs));
                r.right.setTextColor(DIM);
                return r;
            }
        };
        list.setAdapter(listAd);
        list.setOnItemClickListener((p, v, i, id) -> playTracks(tracks, i, false));
        trackPane.addView(list, lp(MATCH, 0, 1));
        trackPane.setVisibility(GONE);

        addView(gridPane);
        addView(trackPane);

        bAll.setOnClickListener(v -> playAllShuffled());
        bScan.setOnClickListener(v -> {
            Ui.toast(c, "Suche nach neuer Musik …");
            MusicLib.rescan(c, () -> post(() -> {
                loaded = false;
                load();
                Ui.toast(c, "Musik neu eingelesen");
            }));
        });
        bPlay.setOnClickListener(v -> playTracks(tracks, 0, false));
        bShuf.setOnClickListener(v -> playTracks(tracks, -1, true));
    }

    /** Zelle im Alben-Raster: quadratisches Cover und zwei Zeilen. */
    private static class Cell extends LinearLayout {
        final ImageView img;
        final TextView t1, t2;

        Cell(Context c) {
            super(c);
            setOrientation(VERTICAL);
            img = new ImageView(c) {
                @Override
                protected void onMeasure(int w, int h) {
                    super.onMeasure(w, w); // quadratisch
                }
            };
            img.setScaleType(ImageView.ScaleType.CENTER_CROP);
            img.setBackgroundColor(PANEL);
            addView(img, new LayoutParams(MATCH, WRAP));
            t1 = line(c, "", 14, TEXT, false);
            t2 = line(c, "", 12, DIM, false);
            t1.setPadding(0, dp(c, 4), 0, 0);
            addView(t1);
            addView(t2);
            setLayoutParams(new AbsListView.LayoutParams(MATCH, WRAP));
        }
    }

    @Override
    public void shown() {
        if (!loaded || loadedVersion != Transfer.libVersion) {
            loaded = false;
            load();
        }
    }

    private int loadedVersion = -1;

    public void reload() {
        loaded = false;
        load();
    }

    private void load() {
        if (loading) return;
        if (!act.hasAudioPermission()) {
            empty.setText("bTUNES Mini braucht die Erlaubnis, auf deine Musik zuzugreifen.");
            empty.setVisibility(VISIBLE);
            act.askPermissions();
            return;
        }
        loading = true;
        loadedVersion = Transfer.libVersion;
        empty.setText("Lade Musik …");
        empty.setVisibility(VISIBLE);
        new Thread(() -> {
            final List<MusicLib.Album> l = MusicLib.albums(getContext());
            post(() -> {
                loading = false;
                loaded = true;
                albums = l;
                gridAd.notifyDataSetChanged();
                if (l.isEmpty()) {
                    empty.setText("Noch keine Musik gefunden.\n\nKopiere deine Alben am PC per USB in den Ordner „Music“ auf dem Handy und tippe dann auf „Neu einlesen“.");
                    empty.setVisibility(VISIBLE);
                } else empty.setVisibility(GONE);
            });
        }, "albums").start();
    }

    private void openAlbum(final MusicLib.Album al) {
        open = al;
        albumTitle.setText(al.name);
        albumSub.setText(al.artist);
        tracks = new ArrayList<>();
        listAd.notifyDataSetChanged();
        gridPane.setVisibility(GONE);
        trackPane.setVisibility(VISIBLE);
        new Thread(() -> {
            final List<Item> l = MusicLib.tracks(getContext(), al);
            post(() -> {
                if (open != al) return;
                tracks = l;
                listAd.notifyDataSetChanged();
            });
        }, "tracks").start();
    }

    private void playTracks(List<Item> l, int idx, boolean shuffle) {
        PlayerService s = svc();
        if (s == null || l.isEmpty()) return;
        s.setShuffle(shuffle);
        if (idx < 0) idx = (int) (Math.random() * l.size());
        s.play(new ArrayList<>(l), idx, 0);
        act.showPlatte();
    }

    private void playAllShuffled() {
        new Thread(() -> {
            final List<Item> l = MusicLib.all(getContext());
            post(() -> {
                if (l.isEmpty()) {
                    Ui.toast(getContext(), "Keine Musik gefunden");
                    return;
                }
                Collections.shuffle(l);
                playTracks(l, 0, true);
            });
        }, "all").start();
    }

    @Override
    public void playerChanged() {
        if (trackPane.getVisibility() == VISIBLE) listAd.notifyDataSetChanged();
    }

    @Override
    public boolean back() {
        if (trackPane.getVisibility() == VISIBLE) {
            trackPane.setVisibility(GONE);
            gridPane.setVisibility(VISIBLE);
            open = null;
            return true;
        }
        return false;
    }
}
