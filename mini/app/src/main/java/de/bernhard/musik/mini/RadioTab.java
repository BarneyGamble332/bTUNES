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

import java.util.ArrayList;
import java.util.List;

import static de.bernhard.musik.mini.Ui.*;

/** Internetradio: meine Sender und Sendersuche. */
public class RadioTab extends Tab {
    private List<Item> shown = new ArrayList<>();
    private boolean searching; // zeigt Suchergebnisse statt meiner Sender
    private final EditText field;
    private final TextView status;
    private final Button bMine;
    private final BaseAdapter ad;
    private boolean busy;

    public RadioTab(MainActivity a) {
        super(a);
        final Context c = a;
        int pad = dp(c, 10);
        LinearLayout root = col(c);

        LinearLayout head = row(c);
        head.setPadding(pad, pad, pad, pad / 2);
        field = field(c, "Sender suchen (z. B. Bayern 3)");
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
        head.addView(field, lp(0, dp(c, 42), 1));
        head.addView(bSearch, lpm(WRAP, dp(c, 42), 0, dp(c, 6), 0, 0, 0));
        root.addView(head);

        LinearLayout sub = row(c);
        sub.setPadding(pad, 0, pad, pad / 2);
        status = line(c, "", 14, DIM, false);
        sub.addView(status, lp(0, WRAP, 1));
        bMine = key(c, "‹ Meine Sender", 14);
        bMine.setOnClickListener(v -> back());
        sub.addView(bMine, lp(WRAP, dp(c, 36), 0));
        root.addView(sub);

        ListView list = new ListView(c);
        list.setDivider(null);
        ad = new BaseAdapter() {
            public int getCount() {
                return shown.size();
            }

            public Object getItem(int i) {
                return shown.get(i);
            }

            public long getItemId(int i) {
                return i;
            }

            public View getView(int i, View v, ViewGroup parent) {
                Row r = v instanceof Row ? (Row) v : new Row(c, 48);
                final Item it = shown.get(i);
                PlayerService s = svc();
                Item cur = s == null ? null : s.current();
                boolean now = cur != null && it.id.equals(cur.id);
                r.t1.setText(searching ? it.title : (i + 1) + "   " + it.title);
                r.t1.setTextColor(now ? ACCENT : TEXT);
                r.t2.setText(now && s.streamTitle() != null ? "Jetzt: " + s.streamTitle() : it.sub);
                Images.into(r.img, it.art, 120, android.R.color.transparent);
                r.img.setBackgroundColor(PANEL);
                if (searching) {
                    boolean fav = Radio.isFavorite(it.id);
                    r.right.setText(fav ? "gemerkt" : "+ merken");
                    r.right.setTextColor(fav ? DIM : ACCENT);
                    r.right.setPadding(dp(c, 10), dp(c, 12), dp(c, 4), dp(c, 12));
                    r.right.setOnClickListener(x -> {
                        if (!Radio.isFavorite(it.id)) {
                            Radio.addFavorite(it);
                            Ui.toast(c, it.title + " gemerkt");
                        }
                        notifyDataSetChanged();
                    });
                } else {
                    r.right.setText(now ? "läuft" : "");
                    r.right.setOnClickListener(null);
                    r.right.setClickable(false);
                }
                return r;
            }
        };
        list.setAdapter(ad);
        list.setOnItemClickListener((p, v, i, id) -> play(i));
        list.setOnItemLongClickListener((p, v, i, id) -> {
            if (!searching) menu(shown.get(i));
            return true;
        });
        root.addView(list, lp(MATCH, 0, 1));
        addView(root);
        showMine();
    }

    @Override
    public void shown() {
        if (!searching) showMine();
    }

    private void showMine() {
        searching = false;
        bMine.setVisibility(GONE);
        shown = Radio.favorites();
        ad.notifyDataSetChanged();
        if (shown.isEmpty() && Radio.needsDefaults()) loadDefaults();
        else status.setText(shown.isEmpty() ? "Noch keine Sender – oben suchen und „+ merken“" :
                "Meine Sender · antippen zum Hören, lange drücken zum Sortieren");
    }

    private void loadDefaults() {
        if (busy) return;
        busy = true;
        status.setText("Lade Sender (Bayern 1, Bayern 3, Deutschlandfunk …)");
        new Thread(() -> {
            String err = null;
            try {
                Radio.loadDefaults();
            } catch (Exception e) {
                err = e.getMessage();
            }
            final String fErr = err;
            post(() -> {
                busy = false;
                if (fErr != null && Radio.favorites().isEmpty())
                    status.setText("Kein Internet? Sender konnten nicht geladen werden. Reiter neu öffnen zum Wiederholen.");
                else if (!searching) showMine();
            });
        }, "radio-defaults").start();
    }

    private void search() {
        final String q = field.getText().toString().trim();
        if (q.isEmpty() || busy) return;
        InputMethodManager im = (InputMethodManager) getContext().getSystemService(Context.INPUT_METHOD_SERVICE);
        im.hideSoftInputFromWindow(field.getWindowToken(), 0);
        busy = true;
        status.setText("Suche „" + q + "“ …");
        new Thread(() -> {
            List<Item> r = null;
            String err = null;
            try {
                r = Radio.search(q, null, 60);
            } catch (Exception e) {
                err = e.getMessage();
            }
            final List<Item> fr = r;
            final String fErr = err;
            post(() -> {
                busy = false;
                searching = true;
                bMine.setVisibility(VISIBLE);
                shown = fr != null ? fr : new ArrayList<>();
                ad.notifyDataSetChanged();
                status.setText(fErr != null ? "Suche fehlgeschlagen (Internet?)" :
                        shown.isEmpty() ? "Nichts gefunden" : shown.size() + " Sender gefunden");
            });
        }, "radio-search").start();
    }

    private void play(int i) {
        PlayerService s = svc();
        if (s == null) return;
        if (searching) {
            List<Item> one = new ArrayList<>();
            one.add(shown.get(i));
            s.play(one, 0, -1);
        } else s.play(new ArrayList<>(shown), i, -1); // Wischen auf der Platte schaltet durch meine Sender
        act.showPlatte();
    }

    private void menu(final Item it) {
        new AlertDialog.Builder(getContext())
                .setTitle(it.title)
                .setItems(new String[]{"Nach oben", "Nach unten", "Entfernen"}, (d, w) -> {
                    if (w == 0) Radio.move(it.id, -1);
                    else if (w == 1) Radio.move(it.id, 1);
                    else Radio.removeFavorite(it.id);
                    showMine();
                })
                .setNegativeButton("Abbrechen", null)
                .show();
    }

    @Override
    public void playerChanged() {
        ad.notifyDataSetChanged();
    }

    @Override
    public boolean back() {
        if (searching) {
            field.setText("");
            showMine();
            return true;
        }
        return false;
    }
}
