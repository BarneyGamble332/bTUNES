package de.bernhard.musik.mini;

import android.content.ContentUris;
import android.content.Context;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Build;
import android.provider.MediaStore;
import android.util.Size;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Cover eines Albums finden: 1. eingebettet in den Liedern, 2. Bild im Album-Ordner
 * (cover.jpg, folder.jpg …), 3. was die Medienbibliothek von Android kennt.
 * Gefundene Cover werden zwischengespeichert.
 */
public final class Covers {
    private Covers() {}

    private static final String[] NAMES = {"cover", "folder", "front", "albumart", "album", "albumartsmall"};

    /** Album-ID aus "album:123" oder "content://media/external/audio/albumart/123", sonst −1. */
    public static long albumId(String src) {
        try {
            if (src.startsWith("album:")) return Long.parseLong(src.substring(6));
            if (src.startsWith("content://media/external/audio/albumart/"))
                return Long.parseLong(src.substring(src.lastIndexOf('/') + 1));
        } catch (Exception ignored) {
        }
        return -1;
    }

    public static byte[] forAlbum(Context c, long id) {
        File dir = new File(c.getCacheDir(), "covers");
        dir.mkdirs();
        File cached = new File(dir, id + ".img");
        if (cached.isFile() && cached.length() > 0) {
            try (InputStream in = new FileInputStream(cached)) {
                return Net.readAll(in);
            } catch (Exception ignored) {
            }
        }
        byte[] b = find(c, id);
        if (b != null) {
            try (FileOutputStream o = new FileOutputStream(cached)) {
                o.write(b);
            } catch (Exception ignored) {
            }
        }
        return b;
    }

    private static byte[] find(Context c, long id) {
        List<String> files = new ArrayList<>();
        try (Cursor cu = c.getContentResolver().query(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                new String[]{MediaStore.Audio.Media.DATA}, MediaStore.Audio.Media.ALBUM_ID + "=?",
                new String[]{String.valueOf(id)}, MediaStore.Audio.Media.TRACK)) {
            if (cu != null) while (cu.moveToNext() && files.size() < 40) {
                String p = cu.getString(0);
                if (p != null) files.add(p);
            }
        } catch (Exception ignored) {
        }
        // 1. eingebettet (die ersten Lieder reichen meist)
        for (int i = 0; i < files.size() && i < 3; i++) {
            byte[] b = EmbeddedArt.read(new File(files.get(i)));
            if (EmbeddedArt.looksLikeImage(b)) return b;
        }
        // 2. Bild im Ordner
        if (!files.isEmpty()) {
            File d = new File(files.get(0)).getParentFile();
            byte[] b = folderImage(d);
            if (b != null) return b;
        }
        // 3. Medienbibliothek
        try {
            if (Build.VERSION.SDK_INT >= 29) {
                Uri u = ContentUris.withAppendedId(MediaStore.Audio.Albums.EXTERNAL_CONTENT_URI, id);
                Bitmap bm = c.getContentResolver().loadThumbnail(u, new Size(512, 512), null);
                ByteArrayOutputStream bo = new ByteArrayOutputStream();
                bm.compress(Bitmap.CompressFormat.JPEG, 90, bo);
                return bo.toByteArray();
            }
            try (InputStream in = c.getContentResolver().openInputStream(Uri.parse("content://media/external/audio/albumart/" + id))) {
                if (in != null) {
                    byte[] b = Net.readAll(in);
                    if (EmbeddedArt.looksLikeImage(b)) return b;
                }
            }
        } catch (Exception ignored) {
        }
        return null;
    }

    private static byte[] folderImage(File d) {
        if (d == null) return null;
        File[] fs = d.listFiles();
        if (fs == null) return null;
        File best = null;
        int bestRank = Integer.MAX_VALUE;
        long bestSize = 0;
        for (File f : fs) {
            String n = f.getName().toLowerCase(Locale.ROOT);
            int dot = n.lastIndexOf('.');
            if (dot < 0 || !f.isFile() || f.length() > 15 * 1024 * 1024) continue;
            String ext = n.substring(dot + 1), base = n.substring(0, dot);
            if (!(ext.equals("jpg") || ext.equals("jpeg") || ext.equals("png") || ext.equals("webp"))) continue;
            int rank = NAMES.length + 1; // irgendein Bild
            for (int i = 0; i < NAMES.length; i++) if (base.equals(NAMES[i]) || base.startsWith(NAMES[i])) {
                rank = i;
                break;
            }
            if (base.contains("back") || base.contains("cd") && rank > NAMES.length) rank = NAMES.length + 2;
            if (rank < bestRank || (rank == bestRank && f.length() > bestSize)) {
                best = f;
                bestRank = rank;
                bestSize = f.length();
            }
        }
        if (best == null) return null;
        try (InputStream in = new FileInputStream(best)) {
            byte[] b = Net.readAll(in);
            return EmbeddedArt.looksLikeImage(b) ? b : null;
        } catch (Exception e) {
            return null;
        }
    }
}
