package de.bernhard.musik.mini;

import android.content.ContentUris;
import android.content.Context;
import android.database.Cursor;
import android.media.MediaScannerConnection;
import android.net.Uri;
import android.os.Environment;
import android.provider.MediaStore;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Liest die Musik auf dem Handy über die Android-Medienbibliothek. */
public final class MusicLib {
    private MusicLib() {}

    public static class Album {
        public long id;
        public String name, artist;
        public int count;

        public String art() {
            return "content://media/external/audio/albumart/" + id;
        }
    }

    public static List<Album> albums(Context c) {
        List<Album> l = new ArrayList<>();
        String[] cols = {MediaStore.Audio.Albums._ID, MediaStore.Audio.Albums.ALBUM,
                MediaStore.Audio.Albums.ARTIST, MediaStore.Audio.Albums.NUMBER_OF_SONGS};
        try (Cursor cu = c.getContentResolver().query(MediaStore.Audio.Albums.EXTERNAL_CONTENT_URI, cols,
                null, null, MediaStore.Audio.Albums.ARTIST + " COLLATE NOCASE, " + MediaStore.Audio.Albums.ALBUM + " COLLATE NOCASE")) {
            if (cu == null) return l;
            while (cu.moveToNext()) {
                Album a = new Album();
                a.id = cu.getLong(0);
                a.name = nz(cu.getString(1), "Unbekanntes Album");
                a.artist = nz(cu.getString(2), "");
                a.count = cu.getInt(3);
                if (a.artist.equals("<unknown>")) a.artist = "";
                l.add(a);
            }
        } catch (Exception ignored) {
        }
        return l;
    }

    /**
     * Nur vollständige Alben: mindestens 4 Titel, und wenn Titelnummern da sind,
     * lückenlos ab 1 (je CD). So fallen einzelne Lieder und halbe Alben heraus.
     */
    public static List<Album> completeAlbums(Context c) {
        java.util.Map<Long, java.util.Set<Integer>> nums = new java.util.HashMap<>();
        java.util.Map<Long, int[]> count = new java.util.HashMap<>();
        String[] cols = {MediaStore.Audio.Media.ALBUM_ID, MediaStore.Audio.Media.TRACK};
        try (Cursor cu = c.getContentResolver().query(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, cols,
                MediaStore.Audio.Media.IS_MUSIC + "!=0", null, null)) {
            if (cu != null) while (cu.moveToNext()) {
                long a = cu.getLong(0);
                int t = cu.getInt(1); // 2003 = CD 2, Titel 3
                java.util.Set<Integer> s = nums.get(a);
                if (s == null) {
                    s = new java.util.HashSet<>();
                    nums.put(a, s);
                    count.put(a, new int[1]);
                }
                count.get(a)[0]++;
                if (t > 0) s.add(t);
            }
        } catch (Exception ignored) {
        }
        List<Album> out = new ArrayList<>();
        for (Album al : albums(c)) {
            java.util.Set<Integer> s = nums.get(al.id);
            int n = count.containsKey(al.id) ? count.get(al.id)[0] : 0;
            if (s == null || n < 4) continue;
            if (al.name.equals("Unbekanntes Album") || al.name.equalsIgnoreCase("<unknown>")) continue;
            if (!s.isEmpty()) {
                // je CD lückenlos 1..max
                java.util.Map<Integer, Integer> maxPerDisc = new java.util.HashMap<>();
                for (int t : s) {
                    int disc = t / 1000, tr = t % 1000;
                    Integer m = maxPerDisc.get(disc);
                    if (m == null || tr > m) maxPerDisc.put(disc, tr);
                }
                boolean ok = true;
                for (java.util.Map.Entry<Integer, Integer> e : maxPerDisc.entrySet())
                    for (int tr = 1; tr <= e.getValue() && ok; tr++)
                        if (!s.contains(e.getKey() * 1000 + tr)) ok = false;
                if (!ok) continue;
            } else if (n < 6) continue; // ohne Titelnummern nur größere Alben
            out.add(al);
        }
        return out;
    }

    public static List<Item> tracks(Context c, Album album) {
        return query(c, MediaStore.Audio.Media.ALBUM_ID + "=? AND " + MediaStore.Audio.Media.IS_MUSIC + "!=0",
                new String[]{String.valueOf(album.id)}, MediaStore.Audio.Media.TRACK + ", " + MediaStore.Audio.Media.TITLE + " COLLATE NOCASE");
    }

    public static List<Item> all(Context c) {
        return query(c, MediaStore.Audio.Media.IS_MUSIC + "!=0", null,
                MediaStore.Audio.Media.ARTIST + " COLLATE NOCASE, " + MediaStore.Audio.Media.ALBUM + " COLLATE NOCASE, " + MediaStore.Audio.Media.TRACK);
    }

    private static List<Item> query(Context c, String sel, String[] args, String order) {
        List<Item> l = new ArrayList<>();
        String[] cols = {MediaStore.Audio.Media._ID, MediaStore.Audio.Media.TITLE, MediaStore.Audio.Media.ARTIST,
                MediaStore.Audio.Media.DURATION, MediaStore.Audio.Media.ALBUM_ID, MediaStore.Audio.Media.ALBUM};
        try (Cursor cu = c.getContentResolver().query(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, cols, sel, args, order)) {
            if (cu == null) return l;
            while (cu.moveToNext()) {
                Item it = new Item();
                it.type = Item.MUSIC;
                long id = cu.getLong(0);
                it.id = "m" + id;
                it.title = nz(cu.getString(1), "Ohne Titel");
                String artist = nz(cu.getString(2), "");
                if (artist.equals("<unknown>")) artist = "";
                String album = nz(cu.getString(5), "");
                it.sub = artist.isEmpty() ? album : album.isEmpty() ? artist : artist + " · " + album;
                it.durMs = cu.getLong(3);
                long albumId = cu.getLong(4);
                it.group = "a" + albumId;
                it.art = "content://media/external/audio/albumart/" + albumId;
                it.uri = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id).toString();
                l.add(it);
            }
        } catch (Exception ignored) {
        }
        return l;
    }

    private static String nz(String s, String d) {
        return s == null || s.trim().isEmpty() ? d : s;
    }

    /** Sucht Musikdateien auf dem Speicher und meldet sie der Medienbibliothek (falls sie per USB kamen und noch fehlen). */
    public static void rescan(Context c, Runnable done) {
        new Thread(() -> {
            List<String> files = new ArrayList<>();
            File root = Environment.getExternalStorageDirectory();
            walk(root, files, 0);
            // auch SD-Karte (falls vorhanden)
            File[] dirs = c.getExternalFilesDirs(null);
            if (dirs != null) for (File d : dirs) {
                if (d == null) continue;
                String p = d.getAbsolutePath();
                int i = p.indexOf("/Android/");
                if (i > 0) {
                    File r = new File(p.substring(0, i));
                    if (!r.equals(root)) walk(r, files, 0);
                }
            }
            if (files.isEmpty()) {
                if (done != null) done.run();
                return;
            }
            final int[] left = {files.size()};
            MediaScannerConnection.scanFile(c, files.toArray(new String[0]), null, (path, uri) -> {
                synchronized (left) {
                    left[0]--;
                    if (left[0] == 0 && done != null) done.run();
                }
            });
        }, "rescan").start();
    }

    private static void walk(File d, List<String> out, int depth) {
        if (depth > 7 || d == null) return;
        File[] fs = d.listFiles();
        if (fs == null) return;
        for (File f : fs) {
            String n = f.getName();
            if (n.startsWith(".")) continue;
            if (f.isDirectory()) {
                if (depth == 0 && n.equals("Android")) continue;
                walk(f, out, depth + 1);
            } else {
                String l = n.toLowerCase(Locale.ROOT);
                if (l.endsWith(".mp3") || l.endsWith(".m4a") || l.endsWith(".flac") || l.endsWith(".ogg")
                        || l.endsWith(".opus") || l.endsWith(".wav") || l.endsWith(".aac") || l.endsWith(".wma"))
                    out.add(f.getAbsolutePath());
            }
        }
    }

    public static Uri artUri(long albumId) {
        return Uri.parse("content://media/external/audio/albumart/" + albumId);
    }
}
