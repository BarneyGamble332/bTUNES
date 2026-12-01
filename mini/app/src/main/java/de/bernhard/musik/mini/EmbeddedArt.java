package de.bernhard.musik.mini;

import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.util.Locale;

/**
 * Liest eingebettete Cover direkt aus der Musikdatei – unabhängig von der Medienbibliothek
 * des alten Androids (die bei vielen Dateien kein Cover findet).
 * M4A/MP4 (covr), MP3 (ID3v2 APIC/PIC), FLAC (PICTURE). Reines Java, ohne Android-Klassen.
 */
public final class EmbeddedArt {
    private EmbeddedArt() {}

    private static final int MAX = 12 * 1024 * 1024;

    public static byte[] read(File f) {
        if (f == null || !f.isFile()) return null;
        try (RandomAccessFile r = new RandomAccessFile(f, "r")) {
            byte[] head = new byte[12];
            if (r.length() < 12) return null;
            r.readFully(head);
            String n = f.getName().toLowerCase(Locale.ROOT);
            if (head[0] == 'I' && head[1] == 'D' && head[2] == '3') return id3(r);
            if (head[0] == 'f' && head[1] == 'L' && head[2] == 'a' && head[3] == 'C') return flac(r);
            if (head[4] == 'f' && head[5] == 't' && head[6] == 'y' && head[7] == 'p') return mp4(r);
            if (n.endsWith(".m4a") || n.endsWith(".mp4") || n.endsWith(".m4b")) return mp4(r);
        } catch (Exception ignored) {
        }
        return null;
    }

    // ---------- MP4: moov/udta/meta/ilst/covr/data ----------

    private static byte[] mp4(RandomAccessFile r) throws IOException {
        long[] moov = find(r, 0, r.length(), "moov");
        if (moov == null) return null;
        long[] udta = find(r, moov[0], moov[1], "udta");
        long[] meta = null;
        if (udta != null) meta = find(r, udta[0], udta[1], "meta");
        if (meta == null) meta = find(r, moov[0], moov[1], "meta");
        if (meta == null) return null;
        // "meta" ist ein Full-Atom: 4 Byte Version/Flags überspringen (manche Programme lassen sie weg)
        long ms = meta[0];
        r.seek(ms + 4);
        byte[] t = new byte[4];
        r.readFully(t);
        if (!new String(t, "ISO-8859-1").equals("hdlr")) ms += 4;
        long[] ilst = find(r, ms, meta[1], "ilst");
        if (ilst == null) return null;
        long[] covr = find(r, ilst[0], ilst[1], "covr");
        if (covr == null) return null;
        long[] data = find(r, covr[0], covr[1], "data");
        if (data == null) return null;
        long len = data[1] - data[0] - 8; // Typ (4) + Sprache (4)
        if (len <= 0 || len > MAX) return null;
        byte[] b = new byte[(int) len];
        r.seek(data[0] + 8);
        r.readFully(b);
        return b;
    }

    /** Sucht ein Atom zwischen start und end; Ergebnis {Inhalt-Anfang, Ende}. */
    private static long[] find(RandomAccessFile r, long start, long end, String type) throws IOException {
        long off = start;
        byte[] h = new byte[8];
        while (off + 8 <= end) {
            r.seek(off);
            r.readFully(h);
            long size = ((h[0] & 0xffL) << 24) | ((h[1] & 0xffL) << 16) | ((h[2] & 0xffL) << 8) | (h[3] & 0xffL);
            String t = new String(h, 4, 4, "ISO-8859-1");
            int hdr = 8;
            if (size == 1) {
                size = r.readLong();
                hdr = 16;
            } else if (size == 0) size = end - off;
            if (size < hdr) return null;
            if (t.equals(type)) return new long[]{off + hdr, Math.min(end, off + size)};
            off += size;
        }
        return null;
    }

    // ---------- MP3: ID3v2.2 / 2.3 / 2.4 ----------

    private static byte[] id3(RandomAccessFile r) throws IOException {
        r.seek(0);
        byte[] h = new byte[10];
        r.readFully(h);
        int ver = h[3];
        int flags = h[5];
        int size = syncsafe(h, 6);
        if (size <= 0 || size > 64 * 1024 * 1024) return null;
        byte[] tag = new byte[(int) Math.min(size, r.length() - 10)];
        r.readFully(tag);
        if ((flags & 0x80) != 0 && ver < 4) tag = unsync(tag); // ganzes Tag "unsynchronisiert"
        int p = 0;
        if ((flags & 0x40) != 0 && ver >= 3) { // erweiterter Kopf
            int ext = ver == 4 ? syncsafe(tag, 0) : be32(tag, 0) + 4;
            p += ext;
        }
        byte[] best = null;
        while (p < tag.length) {
            String id;
            int fsize, fh;
            int fflags = 0;
            if (ver == 2) {
                if (p + 6 > tag.length) break;
                id = new String(tag, p, 3, "ISO-8859-1");
                fsize = ((tag[p + 3] & 0xff) << 16) | ((tag[p + 4] & 0xff) << 8) | (tag[p + 5] & 0xff);
                fh = 6;
            } else {
                if (p + 10 > tag.length) break;
                id = new String(tag, p, 4, "ISO-8859-1");
                fsize = ver == 4 ? syncsafe(tag, p + 4) : be32(tag, p + 4);
                fflags = ((tag[p + 8] & 0xff) << 8) | (tag[p + 9] & 0xff);
                fh = 10;
            }
            if (id.charAt(0) == 0 || fsize <= 0 || p + fh + fsize > tag.length) break;
            if (id.equals("APIC") || id.equals("PIC")) {
                byte[] fr = new byte[fsize];
                System.arraycopy(tag, p + fh, fr, 0, fsize);
                if (ver == 4 && (fflags & 0x0002) != 0) fr = unsync(fr);
                if (ver == 4 && (fflags & 0x0001) != 0 && fr.length > 4) { // Länge vorangestellt
                    byte[] x = new byte[fr.length - 4];
                    System.arraycopy(fr, 4, x, 0, x.length);
                    fr = x;
                }
                int[] typ = new int[1];
                byte[] img = apic(fr, id.equals("PIC"), typ);
                if (img != null) {
                    if (typ[0] == 3) return img; // Vorderseite
                    if (best == null) best = img;
                }
            }
            p += fh + fsize;
        }
        return best;
    }

    private static byte[] apic(byte[] f, boolean v22, int[] typeOut) {
        if (f.length < 4) return null;
        int enc = f[0];
        int p = 1;
        if (v22) p += 3; // Bildformat "JPG"
        else {
            while (p < f.length && f[p] != 0) p++; // MIME-Typ
            p++;
        }
        if (p >= f.length) return null;
        typeOut[0] = f[p] & 0xff;
        p++;
        // Beschreibung bis zur Null (bei UTF-16 zwei Nullbytes)
        if (enc == 1 || enc == 2) {
            while (p + 1 < f.length && !(f[p] == 0 && f[p + 1] == 0)) p += 2;
            p += 2;
        } else {
            while (p < f.length && f[p] != 0) p++;
            p++;
        }
        if (p >= f.length) return null;
        byte[] img = new byte[f.length - p];
        System.arraycopy(f, p, img, 0, img.length);
        return looksLikeImage(img) ? img : null;
    }

    private static byte[] unsync(byte[] b) {
        byte[] o = new byte[b.length];
        int n = 0;
        for (int i = 0; i < b.length; i++) {
            o[n++] = b[i];
            if ((b[i] & 0xff) == 0xff && i + 1 < b.length && b[i + 1] == 0) i++;
        }
        byte[] r = new byte[n];
        System.arraycopy(o, 0, r, 0, n);
        return r;
    }

    private static int syncsafe(byte[] b, int o) {
        return ((b[o] & 0x7f) << 21) | ((b[o + 1] & 0x7f) << 14) | ((b[o + 2] & 0x7f) << 7) | (b[o + 3] & 0x7f);
    }

    private static int be32(byte[] b, int o) {
        return ((b[o] & 0xff) << 24) | ((b[o + 1] & 0xff) << 16) | ((b[o + 2] & 0xff) << 8) | (b[o + 3] & 0xff);
    }

    // ---------- FLAC: METADATA_BLOCK_PICTURE ----------

    private static byte[] flac(RandomAccessFile r) throws IOException {
        long off = 4;
        byte[] best = null;
        while (off + 4 <= r.length()) {
            r.seek(off);
            int b0 = r.read();
            int len = (r.read() << 16) | (r.read() << 8) | r.read();
            boolean last = (b0 & 0x80) != 0;
            int type = b0 & 0x7f;
            if (type == 6 && len > 32 && len < MAX) {
                byte[] d = new byte[len];
                r.readFully(d);
                int ptype = be32(d, 0);
                int p = 4;
                int ml = be32(d, p);
                p += 4 + ml;
                int dl = be32(d, p);
                p += 4 + dl + 16;
                int il = be32(d, p);
                p += 4;
                if (il > 0 && p + il <= d.length) {
                    byte[] img = new byte[il];
                    System.arraycopy(d, p, img, 0, il);
                    if (ptype == 3) return img;
                    if (best == null) best = img;
                }
            }
            if (last) break;
            off += 4 + len;
        }
        return best;
    }

    static boolean looksLikeImage(byte[] b) {
        if (b == null || b.length < 8) return false;
        if ((b[0] & 0xff) == 0xff && (b[1] & 0xff) == 0xd8) return true; // JPEG
        if ((b[0] & 0xff) == 0x89 && b[1] == 'P' && b[2] == 'N' && b[3] == 'G') return true;
        if (b[0] == 'G' && b[1] == 'I' && b[2] == 'F') return true;
        if (b[0] == 'R' && b[1] == 'I' && b[2] == 'F' && b[3] == 'F') return true; // WebP
        return b[0] == 'B' && b[1] == 'M';
    }
}
