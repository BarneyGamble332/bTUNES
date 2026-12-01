package de.bernhard.musik.mini;

import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

/** Kleiner Speicher für Einstellungen, Sender, Abos und Positionen. */
public final class Store {
    private Store() {}

    public static SharedPreferences p() {
        return App.ctx().getSharedPreferences("mini", 0);
    }

    public static boolean flag(String k, boolean def) {
        return p().getBoolean(k, def);
    }

    public static void setFlag(String k, boolean v) {
        p().edit().putBoolean(k, v).apply();
    }

    public static String str(String k) {
        return p().getString(k, null);
    }

    public static void str(String k, String v) {
        p().edit().putString(k, v).apply();
    }

    public static JSONArray arr(String k) {
        try {
            String s = str(k);
            return s == null ? new JSONArray() : new JSONArray(s);
        } catch (Exception e) {
            return new JSONArray();
        }
    }

    public static void arr(String k, JSONArray a) {
        str(k, a.toString());
    }

    public static JSONObject obj(String k) {
        try {
            String s = str(k);
            return s == null ? null : new JSONObject(s);
        } catch (Exception e) {
            return null;
        }
    }

    public static void obj(String k, JSONObject o) {
        str(k, o == null ? null : o.toString());
    }

    // Wiedergabeposition je Podcast-Folge
    public static long pos(String id) {
        return p().getLong("pos:" + id, 0);
    }

    public static void pos(String id, long ms) {
        p().edit().putLong("pos:" + id, ms).apply();
    }

    public static boolean done(String id) {
        return p().getBoolean("done:" + id, false);
    }

    public static void done(String id, boolean v) {
        p().edit().putBoolean("done:" + id, v).apply();
    }
}
