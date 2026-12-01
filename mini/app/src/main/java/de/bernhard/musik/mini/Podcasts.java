package de.bernhard.musik.mini;

import android.os.Environment;
import android.util.Xml;

import org.json.JSONArray;
import org.json.JSONObject;
import org.xmlpull.v1.XmlPullParser;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Podcasts: Suche (Apple-Verzeichnis), Abos, Feeds lesen, Folgen herunterladen, Kapitel. */
public final class Podcasts {
    private Podcasts() {}

    public static class Show {
        public String title, author, feed, art;

        JSONObject json() {
            JSONObject o = new JSONObject();
            try {
                o.put("title", title).put("author", author).put("feed", feed).put("art", art);
            } catch (Exception ignored) {
            }
            return o;
        }

        static Show of(JSONObject o) {
            Show s = new Show();
            s.title = o.optString("title", "Podcast");
            s.author = o.optString("author", "");
            s.feed = o.optString("feed", null);
            s.art = o.has("art") ? o.optString("art", null) : null;
            return s;
        }
    }

    public static class Episode {
        public Item item;
        public long date;   // ms
        public String desc;
    }

    // ---------- Abos ----------

    public static List<Show> subs() {
        JSONArray a = Store.arr("podSubs");
        List<Show> l = new ArrayList<>();
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.optJSONObject(i);
            if (o != null && o.has("feed")) l.add(Show.of(o));
        }
        return l;
    }

    public static boolean subscribed(String feed) {
        for (Show s : subs()) if (s.feed.equals(feed)) return true;
        return false;
    }

    public static void subscribe(Show s) {
        if (subscribed(s.feed)) return;
        JSONArray a = Store.arr("podSubs");
        a.put(s.json());
        Store.arr("podSubs", a);
    }

    public static void unsubscribe(String feed) {
        JSONArray a = Store.arr("podSubs"), b = new JSONArray();
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.optJSONObject(i);
            if (o != null && !feed.equals(o.optString("feed"))) b.put(o);
        }
        Store.arr("podSubs", b);
        cacheFile(feed).delete();
    }

    // ---------- Suche ----------

    public static List<Show> search(String term) throws Exception {
        String url = "https://itunes.apple.com/search?media=podcast&country=DE&limit=30&term=" + Net.enc(term);
        JSONArray r = new JSONObject(Net.text(url)).optJSONArray("results");
        List<Show> l = new ArrayList<>();
        if (r == null) return l;
        for (int i = 0; i < r.length(); i++) {
            JSONObject o = r.optJSONObject(i);
            if (o == null || !o.has("feedUrl")) continue;
            Show s = new Show();
            s.title = o.optString("collectionName", "Podcast");
            s.author = o.optString("artistName", "");
            s.feed = o.optString("feedUrl");
            s.art = o.optString("artworkUrl600", o.optString("artworkUrl100", null));
            l.add(s);
        }
        return l;
    }

    // ---------- Feeds ----------

    private static File cacheFile(String feed) {
        File d = new File(App.ctx().getFilesDir(), "feeds");
        d.mkdirs();
        return new File(d, Images.md5(feed) + ".xml");
    }

    /** Folgen eines Podcasts. online=true lädt den Feed neu, sonst Zwischenspeicher (falls vorhanden). */
    public static List<Episode> episodes(Show s, boolean online) throws Exception {
        File f = cacheFile(s.feed);
        byte[] data = null;
        if (online) {
            try {
                data = Net.bytes(s.feed);
                try (FileOutputStream o = new FileOutputStream(f)) {
                    o.write(data);
                }
            } catch (Exception e) {
                if (!f.exists()) throw e;
            }
        }
        if (data == null) {
            if (!f.exists()) throw new Exception("noch nicht geladen");
            try (InputStream in = new FileInputStream(f)) {
                data = Net.readAll(in);
            }
        }
        return parse(s, data);
    }

    private static final String NS_ITUNES = "http://www.itunes.com/dtds/podcast-1.0.dtd";
    private static final String NS_PSC = "http://podlove.org/simple-chapters";
    private static final String NS_CONTENT = "http://purl.org/rss/1.0/modules/content/";

    private static List<Episode> parse(Show s, byte[] data) throws Exception {
        XmlPullParser p = Xml.newPullParser();
        p.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, true);
        p.setInput(new ByteArrayInputStream(data), null);
        List<Episode> l = new ArrayList<>();
        Episode cur = null;
        String chanArt = null;
        boolean inImage = false;
        int ev;
        while ((ev = p.next()) != XmlPullParser.END_DOCUMENT) {
            if (ev == XmlPullParser.START_TAG) {
                String n = p.getName(), ns = p.getNamespace();
                if ("item".equals(n) && ns.isEmpty()) {
                    cur = new Episode();
                    cur.item = new Item();
                    cur.item.type = Item.PODCAST;
                    cur.item.sub = s.title;
                    cur.item.group = s.feed;
                } else if (cur == null) {
                    if ("image".equals(n) && NS_ITUNES.equals(ns) && chanArt == null) chanArt = p.getAttributeValue(null, "href");
                    else if ("image".equals(n) && ns.isEmpty()) inImage = true;
                    else if ("url".equals(n) && inImage && chanArt == null) chanArt = text(p);
                } else {
                    Item it = cur.item;
                    if ("title".equals(n) && ns.isEmpty()) it.title = text(p).trim();
                    else if ("guid".equals(n)) it.id = "p" + text(p).trim();
                    else if ("enclosure".equals(n)) {
                        String u = p.getAttributeValue(null, "url");
                        String t = p.getAttributeValue(null, "type");
                        if (u != null && (it.uri == null || (t != null && t.startsWith("audio")))) it.uri = u.trim();
                    } else if ("pubDate".equals(n)) cur.date = date(text(p));
                    else if ("duration".equals(n) && NS_ITUNES.equals(ns)) it.durMs = dur(text(p));
                    else if ("image".equals(n) && NS_ITUNES.equals(ns)) it.art = p.getAttributeValue(null, "href");
                    else if ("description".equals(n) && ns.isEmpty() && cur.desc == null) cur.desc = text(p);
                    else if ("summary".equals(n) && NS_ITUNES.equals(ns) && cur.desc == null) cur.desc = text(p);
                    else if ("encoded".equals(n) && NS_CONTENT.equals(ns)) cur.desc = text(p);
                    else if ("chapter".equals(n) && NS_PSC.equals(ns)) {
                        long st = dur(p.getAttributeValue(null, "start"));
                        String t = p.getAttributeValue(null, "title");
                        it.addChapter(st, t == null ? "Kapitel" : t.trim());
                    }
                }
            } else if (ev == XmlPullParser.END_TAG) {
                if ("item".equals(p.getName()) && p.getNamespace().isEmpty() && cur != null) {
                    Item it = cur.item;
                    if (it.uri != null) {
                        if (it.id == null) it.id = "p" + it.uri;
                        if (it.title == null) it.title = "Folge";
                        if (it.art == null) it.art = chanArt != null ? chanArt : s.art;
                        if (it.chapStarts.isEmpty() && cur.desc != null) chaptersFromText(it, cur.desc);
                        l.add(cur);
                    }
                    cur = null;
                } else if ("image".equals(p.getName()) && p.getNamespace().isEmpty()) inImage = false;
            }
        }
        if (chanArt != null && s.art == null) s.art = chanArt;
        return l;
    }

    private static String text(XmlPullParser p) {
        try {
            StringBuilder sb = new StringBuilder();
            int depth = 1, ev;
            while (depth > 0 && (ev = p.next()) != XmlPullParser.END_DOCUMENT) {
                if (ev == XmlPullParser.START_TAG) depth++;
                else if (ev == XmlPullParser.END_TAG) depth--;
                else if (ev == XmlPullParser.TEXT) sb.append(p.getText());
            }
            return sb.toString();
        } catch (Exception e) {
            return "";
        }
    }

    private static final String[] DATE_FMT = {"EEE, dd MMM yyyy HH:mm:ss Z", "EEE, d MMM yyyy HH:mm:ss Z",
            "EEE, dd MMM yyyy HH:mm:ss zzz", "dd MMM yyyy HH:mm:ss Z", "EEE, dd MMM yyyy HH:mm Z"};

    private static long date(String s) {
        s = s.trim();
        for (String f : DATE_FMT) {
            try {
                Date d = new SimpleDateFormat(f, Locale.US).parse(s);
                if (d != null) return d.getTime();
            } catch (Exception ignored) {
            }
        }
        return 0;
    }

    /** "1:02:03", "62:03", "3723", "00:01:02.500" → ms */
    static long dur(String s) {
        if (s == null) return 0;
        s = s.trim();
        try {
            if (!s.contains(":")) return (long) (Double.parseDouble(s) * 1000);
            String[] p = s.split(":");
            double t = 0;
            for (String x : p) t = t * 60 + Double.parseDouble(x);
            return (long) (t * 1000);
        } catch (Exception e) {
            return 0;
        }
    }

    // Zeitmarken in der Beschreibung, z. B. "12:34 Thema" oder "(1:02:03) Thema"
    private static final Pattern TS = Pattern.compile(
            "(?:^|\\n|<br\\s*/?>|<p>|<li>)\\s*[\\[(]?((?:\\d{1,2}:)?\\d{1,2}:\\d{2})[\\])]?\\s*(?:[-–—:|]\\s*)?([^\\n<]{2,120})");

    private static void chaptersFromText(Item it, String desc) {
        Matcher m = TS.matcher(desc);
        List<long[]> st = new ArrayList<>();
        List<String> ti = new ArrayList<>();
        while (m.find()) {
            String t = m.group(2).replaceAll("&amp;", "&").replaceAll("&[a-z]+;", " ").trim();
            if (t.isEmpty()) continue;
            st.add(new long[]{dur(m.group(1))});
            ti.add(t);
        }
        if (st.size() < 2) return; // eine einzelne Zahl ist eher keine Kapitelliste
        for (int i = 0; i < st.size(); i++) it.addChapter(st.get(i)[0], ti.get(i));
    }

    // ---------- Herunterladen ----------

    public static File dir() {
        File d = App.ctx().getExternalFilesDir(Environment.DIRECTORY_PODCASTS);
        if (d == null) d = new File(App.ctx().getFilesDir(), "podcasts");
        d.mkdirs();
        return d;
    }

    public static File file(Item it) {
        String ext = ".mp3";
        String u = it.uri.toLowerCase(Locale.ROOT);
        int q = u.indexOf('?');
        if (q > 0) u = u.substring(0, q);
        if (u.endsWith(".m4a")) ext = ".m4a";
        else if (u.endsWith(".ogg") || u.endsWith(".opus")) ext = ".ogg";
        return new File(dir(), Images.md5(it.id) + ext);
    }

    public static boolean downloaded(Item it) {
        return file(it).exists();
    }

    /** Laufende Downloads: Folgen-ID → Prozent (−1 = wartet) */
    public static final Map<String, Integer> running = new HashMap<>();

    /** Ausspielbare Fassung: heruntergeladene Datei, wenn vorhanden. */
    public static Item playable(Item it) {
        Item c = Item.fromJson(it.toJson());
        if (c == null) return it;
        File f = file(it);
        if (f.exists()) c.uri = Uri2.file(f);
        return c;
    }

    static final class Uri2 {
        static String file(File f) {
            return android.net.Uri.fromFile(f).toString();
        }
    }

    public static String fmtDate(long ms) {
        if (ms <= 0) return "";
        return new SimpleDateFormat("d. MMM yyyy", Locale.GERMAN).format(new Date(ms));
    }
}
