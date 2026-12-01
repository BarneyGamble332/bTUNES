package de.bernhard.musik.mini;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/** Ein abspielbares Stück: Titel aus der eigenen Musik, Radiosender oder Podcast-Folge. */
public class Item {
    public static final int MUSIC = 0, RADIO = 1, PODCAST = 2;

    public int type;
    public String id;       // eindeutig (MediaStore-ID, Sender-UUID, Folgen-GUID)
    public String title;
    public String sub;      // Interpret / Sender-Info / Podcast-Name
    public String uri;      // was abgespielt wird (content://, Datei, http(s))
    public String art;      // Cover (content://, http(s)) oder null
    public long durMs;
    public String group;    // Album-ID oder Feed-URL
    public boolean hls;     // Stream ist HLS (.m3u8)
    public final List<long[]> chapStarts = new ArrayList<>(); // nur [0] benutzt (ms)
    public final List<String> chapTitles = new ArrayList<>();

    public void addChapter(long ms, String t) {
        long[] a = {ms};
        // sortiert einfügen
        int i = 0;
        while (i < chapStarts.size() && chapStarts.get(i)[0] <= ms) i++;
        chapStarts.add(i, a);
        chapTitles.add(i, t);
    }

    public int chapterAt(long ms) {
        int c = -1;
        for (int i = 0; i < chapStarts.size(); i++) if (chapStarts.get(i)[0] <= ms + 500) c = i;
        return c;
    }

    public JSONObject toJson() {
        JSONObject o = new JSONObject();
        try {
            o.put("type", type).put("id", id).put("title", title).put("sub", sub).put("uri", uri)
                    .put("art", art).put("dur", durMs).put("group", group).put("hls", hls);
            if (!chapStarts.isEmpty()) {
                JSONArray c = new JSONArray();
                for (int i = 0; i < chapStarts.size(); i++)
                    c.put(new JSONArray().put(chapStarts.get(i)[0]).put(chapTitles.get(i)));
                o.put("chap", c);
            }
        } catch (Exception ignored) {
        }
        return o;
    }

    public static Item fromJson(JSONObject o) {
        if (o == null) return null;
        Item it = new Item();
        it.type = o.optInt("type");
        it.id = o.optString("id", null);
        it.title = o.optString("title", "");
        it.sub = o.optString("sub", "");
        it.uri = o.optString("uri", null);
        it.art = o.isNull("art") ? null : o.optString("art", null);
        it.durMs = o.optLong("dur");
        it.group = o.isNull("group") ? null : o.optString("group", null);
        it.hls = o.optBoolean("hls");
        JSONArray c = o.optJSONArray("chap");
        if (c != null) for (int i = 0; i < c.length(); i++) {
            JSONArray e = c.optJSONArray(i);
            if (e != null) it.addChapter(e.optLong(0), e.optString(1));
        }
        return it.uri == null ? null : it;
    }
}
