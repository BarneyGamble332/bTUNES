package de.bernhard.musik.mini;

import android.content.ContentUris;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.util.LruCache;
import android.util.Size;
import android.widget.ImageView;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.security.MessageDigest;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Lädt Cover und Senderlogos (Speicher + Datei-Zwischenspeicher). */
public final class Images {
    private Images() {}

    public interface Got {
        void got(Bitmap b);
    }

    private static final LruCache<String, Bitmap> mem = new LruCache<String, Bitmap>(12 * 1024 * 1024) {
        @Override
        protected int sizeOf(String k, Bitmap b) {
            return b.getRowBytes() * b.getHeight();
        }
    };
    private static final ExecutorService pool = Executors.newFixedThreadPool(3);
    private static final Handler main = new Handler(Looper.getMainLooper());
    private static final Bitmap NONE = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888);

    /** Lädt ein Bild (max. Kantenlänge px) und gibt es im Haupt-Thread zurück; null wenn keins. */
    public static void load(final String src, final int px, final Got cb) {
        if (src == null) {
            cb.got(null);
            return;
        }
        final String key = src + "@" + px;
        Bitmap c = mem.get(key);
        if (c != null) {
            cb.got(c == NONE ? null : c);
            return;
        }
        pool.execute(() -> {
            Bitmap b = null;
            try {
                b = decode(fetch(src), px);
            } catch (Throwable ignored) {
            }
            mem.put(key, b == null ? NONE : b);
            final Bitmap r = b;
            main.post(() -> cb.got(r));
        });
    }

    /** Wie load, aber im aufrufenden (Hintergrund-)Thread. */
    public static Bitmap loadSync(String src, int px) {
        if (src == null) return null;
        String key = src + "@" + px;
        Bitmap c = mem.get(key);
        if (c != null) return c == NONE ? null : c;
        Bitmap b = null;
        try {
            b = decode(fetch(src), px);
        } catch (Throwable ignored) {
        }
        mem.put(key, b == null ? NONE : b);
        return b;
    }

    /** Setzt ein Bild in eine Liste; prüft, dass die Zeile inzwischen nicht neu belegt wurde. */
    public static void into(final ImageView v, final String src, int px, final int placeholder) {
        v.setTag(src);
        v.setImageResource(placeholder);
        load(src, px, b -> {
            if (src != null && src.equals(v.getTag()) && b != null) v.setImageBitmap(b);
        });
    }

    private static byte[] fetch(String src) throws Exception {
        if (src.startsWith("http")) {
            File dir = new File(App.ctx().getCacheDir(), "img");
            dir.mkdirs();
            File f = new File(dir, md5(src));
            if (f.exists() && f.length() > 0) {
                try (InputStream in = new java.io.FileInputStream(f)) {
                    return Net.readAll(in);
                }
            }
            byte[] d = Net.bytes(src);
            if (d.length > 0 && d.length < 8 * 1024 * 1024) {
                try (FileOutputStream o = new FileOutputStream(f)) {
                    o.write(d);
                }
            }
            return d;
        }
        if (src.startsWith("content://media/external/audio/albumart/") && Build.VERSION.SDK_INT >= 29) {
            long id = Long.parseLong(src.substring(src.lastIndexOf('/') + 1));
            Uri u = ContentUris.withAppendedId(MediaStore.Audio.Albums.EXTERNAL_CONTENT_URI, id);
            Bitmap b = App.ctx().getContentResolver().loadThumbnail(u, new Size(512, 512), null);
            java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
            b.compress(Bitmap.CompressFormat.JPEG, 90, bo);
            return bo.toByteArray();
        }
        Uri u = src.startsWith("/") ? Uri.fromFile(new File(src)) : Uri.parse(src);
        try (InputStream in = App.ctx().getContentResolver().openInputStream(u)) {
            return in == null ? null : Net.readAll(in);
        }
    }

    private static Bitmap decode(byte[] d, int px) {
        if (d == null || d.length == 0) return null;
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        BitmapFactory.decodeByteArray(d, 0, d.length, o);
        if (o.outWidth <= 0) return null;
        int s = 1;
        while (o.outWidth / (s * 2) >= px && o.outHeight / (s * 2) >= px) s *= 2;
        o = new BitmapFactory.Options();
        o.inSampleSize = s;
        return BitmapFactory.decodeByteArray(d, 0, d.length, o);
    }

    public static String md5(String s) {
        try {
            MessageDigest md = MessageDigest.getInstance("MD5");
            byte[] h = md.digest(s.getBytes("UTF-8"));
            StringBuilder sb = new StringBuilder();
            for (byte x : h) sb.append(String.format("%02x", x));
            return sb.toString();
        } catch (Exception e) {
            return String.valueOf(s.hashCode());
        }
    }
}
