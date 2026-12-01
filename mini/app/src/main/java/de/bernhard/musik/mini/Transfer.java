package de.bernhard.musik.mini;

import android.content.Context;
import android.content.Intent;
import android.database.Cursor;
import android.media.MediaScannerConnection;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.os.StatFs;
import android.provider.MediaStore;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Musik übers WLAN aufs Handy bringen und Alben löschen.
 * Löschen passiert nur, wenn es am Handy selbst bestätigt wird.
 */
public final class Transfer {
    private Transfer() {}

    private static final Handler main = new Handler(Looper.getMainLooper());
    private static final Set<String> AUDIO = new HashSet<>(java.util.Arrays.asList(
            "mp3", "m4a", "aac", "flac", "ogg", "opus", "wav", "wma", "alac", "ape", "mka"));
    private static final Set<String> EXTRA = new HashSet<>(java.util.Arrays.asList(
            "jpg", "jpeg", "png", "webp", "gif", "bmp", "cue", "m3u", "m3u8", "nfo", "txt", "log", "sfv", "lrc"));
    private static final long RESERVE = 50L * 1024 * 1024; // so viel bleibt immer frei

    // Während einer Übertragung: WLAN nicht in den Stromsparmodus, Prozessor wach
    private static android.net.wifi.WifiManager.WifiLock wifiLock;
    private static android.os.PowerManager.WakeLock wakeLock;
    private static final Runnable release = () -> {
        try {
            if (wifiLock != null && wifiLock.isHeld()) wifiLock.release();
            if (wakeLock != null && wakeLock.isHeld()) wakeLock.release();
        } catch (Exception ignored) {
        }
    };

    public static void busy(Context c) {
        main.post(() -> {
            try {
                if (wifiLock == null) {
                    android.net.wifi.WifiManager wm = (android.net.wifi.WifiManager) c.getApplicationContext().getSystemService(Context.WIFI_SERVICE);
                    wifiLock = wm.createWifiLock(android.net.wifi.WifiManager.WIFI_MODE_FULL_HIGH_PERF, "mini-upload");
                    wifiLock.setReferenceCounted(false);
                    android.os.PowerManager pm = (android.os.PowerManager) c.getSystemService(Context.POWER_SERVICE);
                    wakeLock = pm.newWakeLock(android.os.PowerManager.PARTIAL_WAKE_LOCK, "mini:upload");
                    wakeLock.setReferenceCounted(false);
                }
                if (!wifiLock.isHeld()) wifiLock.acquire();
                if (!wakeLock.isHeld()) wakeLock.acquire();
                main.removeCallbacks(release);
                main.postDelayed(release, 90000); // 1½ Minuten nach der letzten Datei wieder freigeben
            } catch (Exception ignored) {
            }
        });
    }

    /** Zähler, damit die Musikliste weiß, dass sich etwas geändert hat. */
    public static volatile int libVersion;

    public static File musicDir() {
        File d = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC);
        d.mkdirs();
        return d;
    }

    private static String ext(String name) {
        int i = name.lastIndexOf('.');
        return i < 0 ? "" : name.substring(i + 1).toLowerCase(Locale.ROOT);
    }

    /** Zielpfad unter Music/ – nur Musik- und Begleitdateien, kein Ausbrechen aus dem Ordner. */
    static File target(String rel) {
        if (rel == null) return null;
        rel = rel.replace('\\', '/');
        List<String> parts = new ArrayList<>();
        for (String p : rel.split("/")) {
            p = p.trim();
            if (p.isEmpty() || p.equals(".")) continue;
            if (p.equals("..")) return null;
            // Zeichen, die das Dateisystem der SD-Karte nicht mag
            p = p.replaceAll("[\\x00-\\x1f:*?\"<>|]", "_");
            if (p.length() > 120) p = p.substring(0, 120);
            parts.add(p);
        }
        if (parts.isEmpty() || parts.size() > 6) return null;
        String name = parts.get(parts.size() - 1);
        if (name.startsWith(".")) return null;
        String e = ext(name);
        if (!AUDIO.contains(e) && !EXTRA.contains(e)) return null;
        File f = musicDir();
        for (String p : parts) f = new File(f, p);
        return f;
    }

    public static JSONObject storage() throws Exception {
        File d = musicDir();
        StatFs st = new StatFs(d.getPath());
        long free = st.getAvailableBlocksLong() * st.getBlockSizeLong();
        long total = st.getBlockCountLong() * st.getBlockSizeLong();
        return new JSONObject().put("free", Math.max(0, free - RESERVE)).put("total", total).put("dir", "Music");
    }

    /** Welche Dateien fehlen noch? Eingabe: [{"p":"Album/01.mp3","s":1234}, …] */
    public static JSONObject check(String body) throws Exception {
        JSONArray in = body.trim().startsWith("[") ? new JSONArray(body) : new JSONObject(body).optJSONArray("files");
        JSONArray missing = new JSONArray(), skipped = new JSONArray();
        long need = 0;
        if (in != null) for (int i = 0; i < in.length(); i++) {
            JSONObject o = in.optJSONObject(i);
            if (o == null) continue;
            File f = target(o.optString("p"));
            long s = o.optLong("s", -1);
            if (f == null) skipped.put(i);
            else if (!(f.exists() && f.length() == s)) {
                missing.put(i);
                need += Math.max(0, s);
            }
        }
        return storage().put("missing", missing).put("skipped", skipped).put("need", need);
    }

    /** Eine Datei empfangen (Länge len aus dem Anfragekopf). */
    public static JSONObject upload(Context ctx, String rel, long len, InputStream in) throws Exception {
        File f = target(rel);
        if (f == null) return new JSONObject().put("ok", false).put("error", "Dateityp oder Pfad nicht erlaubt");
        if (len <= 0) return new JSONObject().put("ok", false).put("error", "Leere Datei");
        if (storage().getLong("free") < len) return new JSONObject().put("ok", false).put("error", "Speicher auf dem Handy ist voll");
        File dir = f.getParentFile();
        if (dir != null && !dir.isDirectory() && !dir.mkdirs())
            return new JSONObject().put("ok", false).put("error", "Ordner lässt sich nicht anlegen");
        File tmp = new File(f.getPath() + ".part");
        long got = 0;
        try (OutputStream out = new java.io.BufferedOutputStream(new FileOutputStream(tmp), 256 * 1024)) {
            byte[] buf = new byte[128 * 1024];
            while (got < len) {
                int n = in.read(buf, 0, (int) Math.min(buf.length, len - got));
                if (n < 0) break;
                out.write(buf, 0, n);
                got += n;
            }
        } catch (IOException e) {
            tmp.delete();
            throw e;
        }
        if (got != len) {
            tmp.delete();
            return new JSONObject().put("ok", false).put("error", "Übertragung abgebrochen");
        }
        if (f.exists()) f.delete();
        if (!tmp.renameTo(f)) {
            tmp.delete();
            return new JSONObject().put("ok", false).put("error", "Speichern fehlgeschlagen");
        }
        // gleich in die Medienbibliothek aufnehmen
        if (AUDIO.contains(ext(f.getName())))
            MediaScannerConnection.scanFile(ctx, new String[]{f.getPath()}, null, (p, u) -> libVersion++);
        return new JSONObject().put("ok", true);
    }

    // ---------- Alben auf dem Handy ----------

    private static class AlbumInfo {
        long id;
        String name, artist, folder;
        int count;
        long bytes;
        final List<String> files = new ArrayList<>();
    }

    private static Map<Long, AlbumInfo> scanAlbums(Context c, Long only) {
        Map<Long, AlbumInfo> m = new LinkedHashMap<>();
        String[] cols = {MediaStore.Audio.Media.ALBUM_ID, MediaStore.Audio.Media.ALBUM, MediaStore.Audio.Media.ARTIST,
                MediaStore.Audio.Media.DATA, MediaStore.Audio.Media.SIZE};
        String sel = MediaStore.Audio.Media.IS_MUSIC + "!=0" + (only != null ? " AND " + MediaStore.Audio.Media.ALBUM_ID + "=" + only : "");
        String root = Environment.getExternalStorageDirectory().getAbsolutePath();
        try (Cursor cu = c.getContentResolver().query(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, cols, sel, null,
                MediaStore.Audio.Media.ARTIST + " COLLATE NOCASE, " + MediaStore.Audio.Media.ALBUM + " COLLATE NOCASE")) {
            if (cu != null) while (cu.moveToNext()) {
                long id = cu.getLong(0);
                AlbumInfo a = m.get(id);
                if (a == null) {
                    a = new AlbumInfo();
                    a.id = id;
                    a.name = cu.getString(1) == null ? "Unbekanntes Album" : cu.getString(1);
                    a.artist = cu.getString(2) == null || cu.getString(2).equals("<unknown>") ? "" : cu.getString(2);
                    m.put(id, a);
                }
                String path = cu.getString(3);
                a.count++;
                a.bytes += cu.getLong(4);
                if (path != null) {
                    a.files.add(path);
                    String dir = new File(path).getParent();
                    if (a.folder == null) a.folder = dir != null && dir.startsWith(root) ? dir.substring(root.length()) : dir;
                }
            }
        } catch (Exception ignored) {
        }
        return m;
    }

    public static JSONArray library(Context c) throws Exception {
        JSONArray a = new JSONArray();
        for (AlbumInfo al : scanAlbums(c, null).values())
            a.put(new JSONObject().put("id", al.id).put("name", al.name).put("artist", al.artist)
                    .put("count", al.count).put("bytes", al.bytes).put("folder", al.folder)
                    .put("art", "/api/art?src=" + Net.enc("content://media/external/audio/albumart/" + al.id)));
        return a;
    }

    // ---------- Löschen mit Bestätigung am Handy ----------

    public static class DeleteReq {
        public final String id;
        public final long albumId;
        public final String name, artist;
        public final int count;
        public final long bytes;
        final List<String> files;
        public volatile String state = "waiting"; // waiting | deleted | kept | timeout | error
        final long created = System.currentTimeMillis();

        DeleteReq(AlbumInfo a) {
            id = Long.toHexString(System.nanoTime()) + Integer.toHexString((int) (Math.random() * 65535));
            albumId = a.id;
            name = a.name;
            artist = a.artist;
            count = a.count;
            bytes = a.bytes;
            files = new ArrayList<>(a.files);
        }
    }

    private static final Map<String, DeleteReq> reqs = new LinkedHashMap<>();

    public static JSONObject requestDelete(final Context c, long albumId) throws Exception {
        AlbumInfo a = scanAlbums(c, albumId).get(albumId);
        if (a == null || a.files.isEmpty()) return new JSONObject().put("state", "error").put("error", "Album nicht gefunden");
        final DeleteReq r = new DeleteReq(a);
        synchronized (reqs) {
            // alte Anfragen aufräumen
            for (java.util.Iterator<DeleteReq> it = reqs.values().iterator(); it.hasNext(); )
                if (System.currentTimeMillis() - it.next().created > 30 * 60 * 1000) it.remove();
            reqs.put(r.id, r);
        }
        main.post(() -> {
            MainActivity act = MainActivity.visible();
            if (act != null) act.confirmPending();
            else {
                // App nach vorne holen, damit die Frage am Handy erscheint
                Intent i = new Intent(c, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        .putExtra(MainActivity.EXTRA_CONFIRM, true);
                try {
                    c.startActivity(i);
                } catch (Exception ignored) {
                }
            }
        });
        // Wer nicht antwortet, behält das Album
        main.postDelayed(() -> {
            if ("waiting".equals(r.state)) r.state = "timeout";
        }, 3 * 60 * 1000);
        return new JSONObject().put("req", r.id).put("state", r.state);
    }

    public static JSONObject deleteState(String id) throws Exception {
        DeleteReq r;
        synchronized (reqs) {
            r = reqs.get(id);
        }
        return new JSONObject().put("req", id).put("state", r == null ? "error" : r.state);
    }

    /** Nächste Anfrage, die am Handy noch beantwortet werden muss. */
    public static DeleteReq nextPending() {
        synchronized (reqs) {
            for (DeleteReq r : reqs.values()) if ("waiting".equals(r.state)) return r;
        }
        return null;
    }

    public static void keep(DeleteReq r) {
        r.state = "kept";
    }

    /** Nach Bestätigung: Lieder des Albums löschen, leere Ordner (samt Cover-Bildern) aufräumen. */
    public static void delete(final Context c, final DeleteReq r, final Runnable done) {
        if (!"waiting".equals(r.state)) {
            if (done != null) done.run();
            return;
        }
        r.state = "deleting";
        new Thread(() -> {
            boolean ok = true;
            Set<File> dirs = new HashSet<>();
            String root = Environment.getExternalStorageDirectory().getAbsolutePath();
            for (String p : r.files) {
                if (!p.startsWith(root)) continue; // nur auf dem Handyspeicher
                File f = new File(p);
                if (f.exists() && !f.delete()) ok = false;
                if (f.getParentFile() != null) dirs.add(f.getParentFile());
            }
            try {
                c.getContentResolver().delete(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                        MediaStore.Audio.Media.ALBUM_ID + "=?", new String[]{String.valueOf(r.albumId)});
            } catch (Exception ignored) {
            }
            File music = musicDir(), ext = Environment.getExternalStorageDirectory();
            for (File d : dirs) cleanup(d, music, ext);
            libVersion++;
            r.state = ok ? "deleted" : "error";
            if (done != null) main.post(done);
        }, "delete").start();
    }

    /** Ordner entfernen, wenn keine Musik mehr drin ist (nur Begleitdateien wie cover.jpg) – dann eine Ebene höher weiter. */
    private static void cleanup(File d, File music, File ext) {
        while (d != null && !d.equals(music) && !d.equals(ext) && d.getAbsolutePath().startsWith(ext.getAbsolutePath())) {
            File[] fs = d.listFiles();
            if (fs == null) return;
            for (File f : fs) {
                if (f.isDirectory()) return;
                String e = ext(f.getName());
                if (!EXTRA.contains(e) && !e.equals("part")) return; // andere Dateien: Ordner bleibt
            }
            for (File f : fs) f.delete();
            if (!d.delete()) return;
            d = d.getParentFile();
        }
    }

    public static String size(long b) {
        if (b >= 1024L * 1024 * 1024) return String.format(Locale.GERMAN, "%.1f GB", b / (1024.0 * 1024 * 1024));
        return String.format(Locale.GERMAN, "%.0f MB", b / (1024.0 * 1024));
    }
}
