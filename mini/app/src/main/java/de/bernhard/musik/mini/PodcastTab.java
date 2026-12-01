package de.bernhard.musik.mini;

import android.app.AlertDialog;
import android.content.Context;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import static de.bernhard.musik.mini.Ui.*;

/** Podcasts: Abos, Suche, Folgen mit Download und Kapiteln. */
public class PodcastTab extends Tab {
    private static final int SUBS = 0, RESULTS = 1, EPISODES = 2;
    private int mode = SUBS;
    private List<Podcasts.Show> shows = new ArrayList<>();
    private List<Podcasts.Episode> eps = new ArrayList<>();
    private Podcasts.Show show;
    private final EditText field;
    private final TextView status;
    private final Button bBack, bSub;
    private final LinearLayout searchRow;
    private final BaseAdapter ad;
    private boolean busy;
    private static final ExecutorService dl = Executors.newSingleThreadExecutor();

    public PodcastTab(MainActivity a) {
        super(a);
        final Context c = a;
        int pad = dp(c, 10);
        LinearLayout root = col(c);

        searchRow = row(c);
        searchRow.setPadding(pad, pad, pad, pad / 2);
        field = field(c, "Podcast suchen (z. B. Sendung mit der Maus)");
        field.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        field.setOnEditorActionListener((v, id, ev) -> {
            if (id == EditorInfo.IME_ACTION_SEARCH || (ev != null && ev.getKeyCode() == KeyEvent.KEYCODE_ENTER)) {
                search();
                return true;
            }
            return false;
        });
        Button bSearch = key(c, "Suchen", 15);
        bSearch.setOnClickListener(v -> search());
        searchRow.addView(field, lp(0, dp(c, 42), 1));
        searchRow.addView(bSearch, lpm(WRAP, dp(c, 42), 0, dp(c, 6), 0, 0, 0));
        root.addView(searchRow);

        LinearLayout sub = row(c);
        sub.setPadding(pad, pad / 2, pad, pad / 2);
        bBack = key(c, "‹ Zurück", 14);
        bBack.setOnClickListener(v -> back());
        sub.addView(bBack, lpm(WRAP, dp(c, 38), 0, 0, 0, dp(c, 8), 0));
        status = line(c, "", 14, DIM, false);
        sub.addView(status, lp(0, WRAP, 1));
        bSub = key(c, "Abonnieren", 14);
        bSub.setOnClickListener(v -> toggleSub());
        sub.addView(bSub, lpm(WRAP, dp(c, 38), 0, dp(c, 8), 0, 0, 0));
        root.addView(sub);

        ListView list = new ListView(c);
        list.setDivider(null);
        ad = new BaseAdapter() {
            public int getCount() {
                return mode == EPISODES ? eps.size() : shows.size();
            }

            public Object getItem(int i) {
                return null;
            }

            public long getItemId(int i) {
                return i;
            }

            public View getView(int i, View v, ViewGroup parent) {
                Row r = v instanceof Row ? (Row) v : new Row(c, 52);
                r.img.setBackgroundColor(PANEL);
                if (mode == EPISODES) bindEpisode(r, eps.get(i));
                else {
                    Podcasts.Show s = shows.get(i);
                    r.t1.setText(s.title);
                    r.t1.setTextColor(TEXT);
                    r.t2.setText(s.author);
                    r.right.setText(mode == RESULTS && Podcasts.subscribed(s.feed) ? "abonniert" : "");
                    r.right.setTextColor(DIM);
                    r.right.setOnClickListener(null);
                    r.right.setClickable(false);
                    Images.into(r.img, s.art, 140, android.R.color.transparent);
                }
                return r;
            }
        };
        list.setAdapter(ad);
        list.setOnItemClickListener((p, v, i, id) -> {
            if (mode == EPISODES) play(eps.get(i));
            else openShow(shows.get(i));
        });
        list.setOnItemLongClickListener((p, v, i, id) -> {
            if (mode == EPISODES) episodeMenu(eps.get(i));
            else if (mode == SUBS) showMenu(shows.get(i));
            return true;
        });
        root.addView(list, lp(MATCH, 0, 1));
        addView(root);
        showSubs();
    }

    private void bindEpisode(Row r, final Podcasts.Episode e) {
        final Item it = e.item;
        final Context c = getContext();
        PlayerService s = svc();
        Item cur = s == null ? null : s.current();
        boolean now = cur != null && it.id.equals(cur.id);
        r.t1.setText(it.title);
        boolean done = Store.done(it.id);
        r.t1.setTextColor(now ? ACCENT : done ? DIM : TEXT);
        StringBuilder sb = new StringBuilder(Podcasts.fmtDate(e.date));
        if (it.durMs > 0) sb.append(sb.length() > 0 ? " · " : "").append(time(it.durMs));
        long pos = Store.pos(it.id);
        if (done) sb.append(" · gehört");
        else if (pos > 0 && it.durMs > 0) sb.append(" · ").append(Math.min(99, pos * 100 / it.durMs)).append(" % gehört");
        if (!it.chapStarts.isEmpty()) sb.append(" · ").append(it.chapStarts.size()).append(" Kapitel");
        r.t2.setText(sb.toString());
        Images.into(r.img, it.art, 140, android.R.color.transparent);
        Integer prog;
        synchronized (Podcasts.running) {
            prog = Podcasts.running.get(it.id);
        }
        r.right.setPadding(dp(c, 10), dp(c, 12), dp(c, 4), dp(c, 12));
        if (prog != null) {
            r.right.setText(prog < 0 ? "wartet" : prog + " %");
            r.right.setTextColor(DIM);
            r.right.setOnClickListener(null);
        } else if (Podcasts.downloaded(it)) {
            r.right.setText("gespeichert");
            r.right.setTextColor(DIM);
            r.right.setOnClickListener(null);
        } else {
            r.right.setText("laden");
            r.right.setTextColor(ACCENT);
            r.right.setOnClickListener(x -> download(it));
        }
        r.right.setClickable(prog == null && !Podcasts.downloaded(it));
    }

    @Override
    public void shown() {
        if (mode == SUBS) showSubs();
        else ad.notifyDataSetChanged();
    }

    private void setMode(int m) {
        mode = m;
        searchRow.setVisibility(m == EPISODES ? GONE : VISIBLE);
        bBack.setVisibility(m == SUBS ? GONE : VISIBLE);
        bSub.setVisibility(m == EPISODES ? VISIBLE : GONE);
    }

    private void showSubs() {
        setMode(SUBS);
        shows = Podcasts.subs();
        ad.notifyDataSetChanged();
        status.setText(shows.isEmpty() ? "Noch keine Abos – oben einen Podcast suchen" : "Meine Podcasts");
    }

    private void search() {
        final String q = field.getText().toString().trim();
        if (q.isEmpty() || busy) return;
        InputMethodManager im = (InputMethodManager) getContext().getSystemService(Context.INPUT_METHOD_SERVICE);
        im.hideSoftInputFromWindow(field.getWindowToken(), 0);
        busy = true;
        status.setText("Suche „" + q + "“ …");
        new Thread(() -> {
            List<Podcasts.Show> r = null;
            try {
                r = Podcasts.search(q);
            } catch (Exception ignored) {
            }
            final List<Podcasts.Show> fr = r;
            post(() -> {
                busy = false;
                setMode(RESULTS);
                shows = fr != null ? fr : new ArrayList<>();
                ad.notifyDataSetChanged();
                status.setText(fr == null ? "Suche fehlgeschlagen (Internet?)" : shows.isEmpty() ? "Nichts gefunden" : shows.size() + " Podcasts");
            });
        }, "pod-search").start();
    }

    private int backTo = SUBS;

    private void openShow(final Podcasts.Show s) {
        backTo = mode;
        show = s;
        setMode(EPISODES);
        eps = new ArrayList<>();
        ad.notifyDataSetChanged();
        updateSubButton();
        status.setText(s.title + " – lade …");
        loadEpisodes(s, false);
        loadEpisodes(s, true); // danach aus dem Netz auffrischen
    }

    private void loadEpisodes(final Podcasts.Show s, final boolean online) {
        new Thread(() -> {
            List<Podcasts.Episode> l = null;
            String err = null;
            try {
                l = Podcasts.episodes(s, online);
            } catch (Exception e) {
                err = e.getMessage();
            }
            final List<Podcasts.Episode> fl = l;
            final String fErr = err;
            post(() -> {
                if (show != s || mode != EPISODES) return;
                if (fl != null) {
                    eps = fl;
                    ad.notifyDataSetChanged();
                    status.setText(s.title + " · " + fl.size() + " Folgen");
                } else if (eps.isEmpty() && online)
                    status.setText("Feed nicht erreichbar" + (fErr != null ? " (" + fErr + ")" : ""));
            });
        }, "pod-feed").start();
    }

    private void updateSubButton() {
        bSub.setText(show != null && Podcasts.subscribed(show.feed) ? "Abo beenden" : "Abonnieren");
    }

    private void toggleSub() {
        if (show == null) return;
        if (Podcasts.subscribed(show.feed)) Podcasts.unsubscribe(show.feed);
        else {
            Podcasts.subscribe(show);
            Ui.toast(getContext(), "Abonniert: " + show.title);
        }
        updateSubButton();
    }

    private void play(Podcasts.Episode e) {
        PlayerService s = svc();
        if (s == null) return;
        List<Item> one = new ArrayList<>();
        one.add(Podcasts.playable(e.item));
        s.play(one, 0, -1);
        act.showPlatte();
    }

    private void download(final Item it) {
        synchronized (Podcasts.running) {
            if (Podcasts.running.containsKey(it.id)) return;
            Podcasts.running.put(it.id, -1);
        }
        ad.notifyDataSetChanged();
        dl.execute(() -> {
            String err = null;
            try {
                Net.download(it.uri, Podcasts.file(it), (done, total) -> {
                    synchronized (Podcasts.running) {
                        Podcasts.running.put(it.id, total > 0 ? (int) (done * 100 / total) : 0);
                    }
                    post(ad::notifyDataSetChanged);
                    return true;
                });
            } catch (Exception e) {
                err = e.getMessage();
            }
            synchronized (Podcasts.running) {
                Podcasts.running.remove(it.id);
            }
            final String fErr = err;
            post(() -> {
                ad.notifyDataSetChanged();
                Ui.toast(getContext(), fErr == null ? "Gespeichert: " + it.title : "Download fehlgeschlagen");
            });
        });
    }

    private void episodeMenu(final Podcasts.Episode e) {
        final Item it = e.item;
        final boolean have = Podcasts.downloaded(it);
        final boolean done = Store.done(it.id);
        new AlertDialog.Builder(getContext())
                .setTitle(it.title)
                .setItems(new String[]{have ? "Download löschen" : "Herunterladen", done ? "Als neu markieren" : "Als gehört markieren"}, (d, w) -> {
                    if (w == 0) {
                        if (have) {
                            File f = Podcasts.file(it);
                            f.delete();
                        } else download(it);
                    } else {
                        Store.done(it.id, !done);
                        Store.pos(it.id, 0);
                    }
                    ad.notifyDataSetChanged();
                })
                .setNegativeButton("Abbrechen", null)
                .show();
    }

    private void showMenu(final Podcasts.Show s) {
        new AlertDialog.Builder(getContext())
                .setTitle(s.title)
                .setItems(new String[]{"Abo beenden"}, (d, w) -> {
                    Podcasts.unsubscribe(s.feed);
                    showSubs();
                })
                .setNegativeButton("Abbrechen", null)
                .show();
    }

    @Override
    public void playerChanged() {
        if (mode == EPISODES) ad.notifyDataSetChanged();
    }

    @Override
    public boolean back() {
        if (mode == EPISODES) {
            show = null;
            if (backTo == RESULTS) {
                setMode(RESULTS);
                ad.notifyDataSetChanged();
                status.setText(shows.size() + " Podcasts");
            } else showSubs();
            return true;
        }
        if (mode == RESULTS) {
            field.setText("");
            showSubs();
            return true;
        }
        return false;
    }
}
