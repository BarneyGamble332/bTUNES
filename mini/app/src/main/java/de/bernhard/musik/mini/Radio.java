package de.bernhard.musik.mini;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/** Internetradio: Sender aus dem freien Verzeichnis radio-browser.info, Lieblingssender gespeichert. */
public final class Radio {
    private Radio() {}

    private static final String[] SERVERS = {
            "https://de1.api.radio-browser.info", "https://de2.api.radio-browser.info",
            "https://at1.api.radio-browser.info", "https://nl1.api.radio-browser.info"};

    /** Voreingestellte Sender (Name für die Suche, Länderkürzel). */
    private static final String[][] DEFAULTS = {
            {"Bayern 1", "DE"}, {"Bayern 2", "DE"}, {"Bayern 3", "DE"}, {"BR24", "DE"},
            {"BR-Klassik", "DE"}, {"Antenne Bayern", "DE"}, {"Deutschlandfunk", "DE"},
            {"Deutschlandfunk Kultur", "DE"}, {"Hitradio Ö3", "AT"}, {"FM4", "AT"}};

    public static List<Item> favorites() {
        JSONArray a = Store.arr("radioFav");
        List<Item> l = new ArrayList<>();
        for (int i = 0; i < a.length(); i++) {
            Item it = Item.fromJson(a.optJSONObject(i));
            if (it != null) l.add(it);
        }
        return l;
    }

    public static void saveFavorites(List<Item> l) {
        JSONArray a = new JSONArray();
        for (Item it : l) a.put(it.toJson());
        Store.arr("radioFav", a);
    }

    public static boolean isFavorite(String id) {
        for (Item it : favorites()) if (it.id.equals(id)) return true;
        return false;
    }

    public static void addFavorite(Item it) {
        List<Item> l = favorites();
        for (Item x : l) if (x.id.equals(it.id)) return;
        l.add(it);
        saveFavorites(l);
    }

    public static void removeFavorite(String id) {
        List<Item> l = favorites();
        for (int i = l.size() - 1; i >= 0; i--) if (l.get(i).id.equals(id)) l.remove(i);
        saveFavorites(l);
    }

    public static void move(String id, int delta) {
        List<Item> l = favorites();
        for (int i = 0; i < l.size(); i++)
            if (l.get(i).id.equals(id)) {
                int j = Math.max(0, Math.min(l.size() - 1, i + delta));
                Item it = l.remove(i);
                l.add(j, it);
                break;
            }
        saveFavorites(l);
    }

    /** Beim ersten Start die voreingestellten Sender suchen und eintragen (braucht WLAN). */
    public static boolean needsDefaults() {
        return !Store.flag("radioInit", false);
    }

    public static void loadDefaults() throws Exception {
        List<Item> l = favorites();
        for (String[] d : DEFAULTS) {
            List<Item> r = search(d[0], d[1], 10);
            Item best = null;
            for (Item it : r) if (it.title.equalsIgnoreCase(d[0])) {
                best = it;
                break;
            }
            if (best == null) for (Item it : r) if (it.title.toLowerCase().startsWith(d[0].toLowerCase())) {
                best = it;
                break;
            }
            if (best == null && !r.isEmpty()) best = r.get(0);
            if (best != null) {
                boolean have = false;
                for (Item x : l) if (x.id.equals(best.id)) have = true;
                if (!have) {
                    best.title = d[0];
                    l.add(best);
                }
            }
        }
        if (l.isEmpty()) throw new Exception("Keine Sender gefunden");
        saveFavorites(l);
        Store.setFlag("radioInit", true);
    }

    /** Sendersuche nach Name (optional Land). */
    public static List<Item> search(String name, String country, int limit) throws Exception {
        String q = "/json/stations/search?hidebroken=true&order=clickcount&reverse=true&limit=" + limit
                + "&name=" + Net.enc(name) + (country != null ? "&countrycode=" + country : "");
        Exception last = null;
        for (String s : SERVERS) {
            try {
                return parse(new JSONArray(Net.text(s + q)));
            } catch (Exception e) {
                last = e;
            }
        }
        throw last != null ? last : new Exception("Senderverzeichnis nicht erreichbar");
    }

    private static List<Item> parse(JSONArray a) {
        List<Item> l = new ArrayList<>();
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.optJSONObject(i);
            if (o == null) continue;
            String url = o.optString("url_resolved", "");
            if (url.isEmpty()) url = o.optString("url", "");
            if (url.isEmpty()) continue;
            Item it = new Item();
            it.type = Item.RADIO;
            it.id = "r" + o.optString("stationuuid", url);
            it.title = o.optString("name", "Sender").trim();
            StringBuilder sub = new StringBuilder();
            String tags = o.optString("tags", "");
            if (!tags.isEmpty()) sub.append(tags.split(",")[0].trim());
            String cc = o.optString("countrycode", "");
            if (!cc.isEmpty()) sub.append(sub.length() > 0 ? " · " : "").append(cc);
            int br = o.optInt("bitrate");
            if (br > 0) sub.append(sub.length() > 0 ? " · " : "").append(br).append(" kbit/s");
            it.sub = sub.toString();
            it.uri = url;
            String fav = o.optString("favicon", "");
            it.art = fav.startsWith("http") ? fav : null;
            it.hls = o.optInt("hls") == 1 || o.optBoolean("hls");
            l.add(it);
        }
        return l;
    }
}
