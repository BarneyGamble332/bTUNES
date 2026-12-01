package de.bernhard.musik.mini;

import android.content.Context;
import android.graphics.Bitmap;
import android.media.AudioManager;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.NetworkInterface;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URLDecoder;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/**
 * Fernsteuerung übers WLAN: kleiner Webserver auf Port 8686.
 * Im Browser (PC, anderes Handy) http://<Adresse>:8686 öffnen – oder bTUNES nutzt dieselbe Schnittstelle (/api/…).
 */
public class RemoteServer {
    public static final int PORT = 8686;
    private static final String TAG = "mini-remote";

    private final Context ctx;
    private final Handler main = new Handler(Looper.getMainLooper());
    // eigene Threads je Verbindung, damit eine Übertragung nie hinter Cover-Anfragen wartet
    private final ExecutorService pool = Executors.newCachedThreadPool();
    // Cover umrechnen kostet Speicher und Rechenzeit: höchstens zwei gleichzeitig
    private static final java.util.concurrent.Semaphore artSlots = new java.util.concurrent.Semaphore(2);

    // ---------- Fehlerprotokoll (abrufbar unter /api/log) ----------
    private static final java.util.LinkedList<String> logLines = new java.util.LinkedList<>();

    public static void log(String s) {
        synchronized (logLines) {
            logLines.add(new java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.GERMAN).format(new java.util.Date()) + "  " + s);
            while (logLines.size() > 80) logLines.removeFirst();
        }
        Log.i(TAG, s);
    }
    private ServerSocket server;
    private Thread acceptor;
    private volatile boolean running;

    public RemoteServer(Context c) {
        ctx = c.getApplicationContext();
    }

    public synchronized void start() {
        if (running) return;
        running = true;
        acceptor = new Thread(() -> {
            while (running) {
                try {
                    ServerSocket s = new ServerSocket();
                    s.setReuseAddress(true);
                    s.setReceiveBufferSize(512 * 1024); // größere Pakete übers WLAN
                    s.bind(new InetSocketAddress(PORT));
                    server = s;
                    while (running) {
                        final Socket c = s.accept();
                        pool.execute(() -> handle(c));
                    }
                } catch (IOException e) {
                    if (!running) break;
                    Log.w(TAG, "Server neu starten", e);
                    try {
                        Thread.sleep(5000);
                    } catch (InterruptedException ie) {
                        break;
                    }
                }
            }
        }, "remote");
        acceptor.start();
    }

    public synchronized void stop() {
        running = false;
        try {
            if (server != null) server.close();
        } catch (IOException ignored) {
        }
        server = null;
    }

    /** Adresse(n) im WLAN, z. B. 192.168.1.23 */
    public static String address() {
        try {
            List<String> l = new ArrayList<>();
            for (Enumeration<NetworkInterface> en = NetworkInterface.getNetworkInterfaces(); en != null && en.hasMoreElements(); ) {
                NetworkInterface ni = en.nextElement();
                if (!ni.isUp() || ni.isLoopback()) continue;
                for (InetAddress a : Collections.list(ni.getInetAddresses()))
                    if (a instanceof Inet4Address && a.isSiteLocalAddress()) {
                        String s = a.getHostAddress();
                        if (ni.getName().startsWith("wlan")) l.add(0, s);
                        else l.add(s);
                    }
            }
            return l.isEmpty() ? null : l.get(0);
        } catch (Exception e) {
            return null;
        }
    }

    // ---------- HTTP ----------

    private void handle(Socket s) {
        try {
            s.setSoTimeout(10000);
            InputStream in = new BufferedInputStream(s.getInputStream());
            String reqLine = readLine(in);
            if (reqLine == null) return;
            String[] parts = reqLine.split(" ");
            if (parts.length < 2) return;
            String method = parts[0], target = parts[1];
            long len = 0;
            String h;
            while ((h = readLine(in)) != null && !h.isEmpty()) {
                int c = h.indexOf(':');
                if (c > 0 && h.substring(0, c).trim().equalsIgnoreCase("content-length"))
                    len = Long.parseLong(h.substring(c + 1).trim());
            }
            OutputStream out0 = s.getOutputStream();
            String p0 = target.indexOf('?') >= 0 ? target.substring(0, target.indexOf('?')) : target;
            if (p0.equals("/api/camera.mjpg")) {
                if (!Store.flag("remote", true)) {
                    send(out0, 403, "text/plain", new byte[0]);
                    return;
                }
                streamCamera(s, out0);
                return;
            }
            if (p0.equals("/api/upload") && method.equals("POST")) {
                // Datei direkt auf den Speicher schreiben, nicht in den Arbeitsspeicher
                Map<String, String> uq = new HashMap<>();
                if (target.indexOf('?') >= 0) parseQuery(target.substring(target.indexOf('?') + 1), uq);
                if (!Store.flag("remote", true)) {
                    send(out0, 403, "text/plain", new byte[0]);
                    return;
                }
                s.setSoTimeout(60000);
                s.setReceiveBufferSize(512 * 1024);
                Transfer.busy(ctx);
                long t0 = System.currentTimeMillis();
                JSONObject res;
                try {
                    res = Transfer.upload(ctx, uq.get("path"), len, in);
                } catch (Throwable e) {
                    log("Übertragung abgebrochen (" + uq.get("path") + "): " + e);
                    res = new JSONObject().put("ok", false).put("error", "Übertragung abgebrochen: " + e.getMessage());
                }
                long ms = Math.max(1, System.currentTimeMillis() - t0);
                if (!res.optBoolean("ok")) log("Datei nicht gespeichert (" + uq.get("path") + "): " + res.optString("error"));
                else log(String.format(java.util.Locale.GERMAN, "Empfangen: %s (%.1f MB in %.1f s, %.2f MB/s)", uq.get("path"),
                        len / 1048576.0, ms / 1000.0, len / 1048576.0 / (ms / 1000.0)));
                json(out0, res);
                return;
            }
            String body = "";
            if (len > 0 && len < 4000000) {
                byte[] b = new byte[(int) len];
                int got = 0;
                while (got < len) {
                    int n = in.read(b, got, (int) len - got);
                    if (n < 0) break;
                    got += n;
                }
                body = new String(b, 0, got, "UTF-8");
            }
            String path = target;
            Map<String, String> q = new HashMap<>();
            int qi = target.indexOf('?');
            if (qi >= 0) {
                path = target.substring(0, qi);
                parseQuery(target.substring(qi + 1), q);
            }
            boolean jsonBody = body.trim().startsWith("{") || body.trim().startsWith("[");
            if (!body.isEmpty() && !jsonBody) parseQuery(body, q);
            else if (!body.isEmpty()) {
                try {
                    JSONObject o = new JSONObject(body);
                    for (java.util.Iterator<String> it = o.keys(); it.hasNext(); ) {
                        String k = it.next();
                        q.put(k, o.optString(k));
                    }
                } catch (Exception ignored) {
                }
            }
            OutputStream out = s.getOutputStream();
            if (method.equals("OPTIONS")) {
                send(out, 204, "text/plain", new byte[0]);
                return;
            }
            route(method, path, q, jsonBody ? body : "", out);
        } catch (Throwable e) {
            log("Fehler bei Anfrage: " + e);
        } finally {
            try {
                s.close();
            } catch (IOException ignored) {
            }
        }
    }

    /** Live-Bild als MJPEG (zeigt jeder Browser direkt in einem <img> an). */
    private void streamCamera(Socket s, OutputStream out) throws Exception {
        s.setSoTimeout(0);
        s.setTcpNoDelay(true);
        String head = "HTTP/1.1 200 OK\r\n"
                + "Content-Type: multipart/x-mixed-replace; boundary=frame\r\n"
                + "Cache-Control: no-store, no-cache\r\nPragma: no-cache\r\n"
                + "Access-Control-Allow-Origin: *\r\nAccess-Control-Allow-Private-Network: true\r\n"
                + "Connection: close\r\n\r\n";
        out.write(head.getBytes("UTF-8"));
        out.flush();
        CameraHub.viewers.incrementAndGet();
        log("Kamera: Zuschauer verbunden");
        try {
            long last = 0, idle = System.currentTimeMillis();
            while (running) {
                Object[] f = CameraHub.next(last, 3000);
                long now = System.currentTimeMillis();
                if (f == null) {
                    if (!CameraHub.running() && now - idle > 5000) break; // Kamera am Handy aus
                    continue;
                }
                last = (Long) f[0];
                byte[] j = (byte[]) f[1];
                out.write(("--frame\r\nContent-Type: image/jpeg\r\nContent-Length: " + j.length + "\r\n\r\n").getBytes("UTF-8"));
                out.write(j);
                out.write("\r\n".getBytes("UTF-8"));
                out.flush();
                idle = now;
            }
        } catch (IOException ignored) {
            // Browser hat die Seite geschlossen
        } finally {
            CameraHub.viewers.decrementAndGet();
            log("Kamera: Zuschauer getrennt");
        }
    }

    private static String readLine(InputStream in) throws IOException {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        int c;
        while ((c = in.read()) >= 0) {
            if (c == '\n') break;
            if (c != '\r') b.write(c);
            if (b.size() > 8192) break;
        }
        if (c < 0 && b.size() == 0) return null;
        return b.toString("UTF-8");
    }

    private static void parseQuery(String s, Map<String, String> q) {
        for (String kv : s.split("&")) {
            if (kv.isEmpty()) continue;
            int e = kv.indexOf('=');
            try {
                if (e < 0) q.put(URLDecoder.decode(kv, "UTF-8"), "");
                else q.put(URLDecoder.decode(kv.substring(0, e), "UTF-8"), URLDecoder.decode(kv.substring(e + 1), "UTF-8"));
            } catch (Exception ignored) {
            }
        }
    }

    private static void send(OutputStream out, int code, String type, byte[] data) throws IOException {
        String status = code == 200 ? "OK" : code == 204 ? "No Content" : code == 404 ? "Not Found" : code == 400 ? "Bad Request" : "Error";
        String head = "HTTP/1.1 " + code + " " + status + "\r\n"
                + "Content-Type: " + type + "\r\n"
                + "Content-Length: " + data.length + "\r\n"
                + "Access-Control-Allow-Origin: *\r\n"
                + "Access-Control-Allow-Methods: GET, POST, OPTIONS\r\n"
                + "Access-Control-Allow-Headers: Content-Type\r\n"
                + "Access-Control-Allow-Private-Network: true\r\n"
                + "Cache-Control: no-store\r\n"
                + "Connection: close\r\n\r\n";
        out.write(head.getBytes("UTF-8"));
        out.write(data);
        out.flush();
    }

    private static void json(OutputStream out, Object o) throws IOException {
        send(out, 200, "application/json; charset=utf-8", String.valueOf(o).getBytes("UTF-8"));
    }

    /** Läuft im Haupt-Thread (der Player verlangt das) und wartet aufs Ergebnis. */
    private <T> T onMain(final Callable<T> c) throws Exception {
        final Object[] res = new Object[1];
        final Exception[] err = new Exception[1];
        final CountDownLatch l = new CountDownLatch(1);
        main.post(() -> {
            try {
                res[0] = c.call();
            } catch (Exception e) {
                err[0] = e;
            }
            l.countDown();
        });
        if (!l.await(5, TimeUnit.SECONDS)) throw new IOException("Zeitüberschreitung");
        if (err[0] != null) throw err[0];
        @SuppressWarnings("unchecked") T t = (T) res[0];
        return t;
    }

    private void route(String method, String path, Map<String, String> q, String body, OutputStream out) throws Exception {
        if (!Store.flag("remote", true)) {
            send(out, 403, "text/plain; charset=utf-8", "Fernsteuerung ist in bTUNES Mini ausgeschaltet".getBytes("UTF-8"));
            return;
        }
        switch (path) {
            case "/":
            case "/index.html": {
                InputStream in = ctx.getAssets().open("remote.html");
                send(out, 200, "text/html; charset=utf-8", Net.readAll(in));
                in.close();
                return;
            }
            case "/api/state":
                json(out, onMain(this::state));
                return;
            case "/api/cmd":
                json(out, onMain(() -> {
                    cmd(q);
                    return state();
                }));
                return;
            case "/api/radio": {
                JSONArray a = new JSONArray();
                List<Item> fav = Radio.favorites();
                for (int i = 0; i < fav.size(); i++) a.put(brief(fav.get(i)).put("i", i));
                json(out, a);
                return;
            }
            case "/api/albums": {
                boolean complete = "1".equals(q.get("complete"));
                JSONArray a = new JSONArray();
                for (MusicLib.Album al : complete ? MusicLib.completeAlbums(ctx) : MusicLib.albums(ctx))
                    a.put(new JSONObject().put("id", al.id).put("name", al.name).put("artist", al.artist)
                            .put("count", al.count).put("art", artUrl(al.art())));
                json(out, a);
                return;
            }
            case "/api/podcasts": {
                JSONArray a = new JSONArray();
                List<Podcasts.Show> subs = Podcasts.subs();
                for (int i = 0; i < subs.size(); i++) {
                    Podcasts.Show s = subs.get(i);
                    a.put(new JSONObject().put("i", i).put("title", s.title).put("author", s.author).put("art", artUrl(s.art)));
                }
                json(out, a);
                return;
            }
            case "/api/episodes": {
                Podcasts.Show s = show(q);
                if (s == null) {
                    send(out, 404, "text/plain", new byte[0]);
                    return;
                }
                List<Podcasts.Episode> eps;
                try {
                    eps = Podcasts.episodes(s, false);
                } catch (Exception e) {
                    eps = Podcasts.episodes(s, true);
                }
                JSONArray a = new JSONArray();
                for (int i = 0; i < eps.size() && i < 60; i++) {
                    Podcasts.Episode e = eps.get(i);
                    a.put(brief(e.item).put("date", e.date).put("done", Store.done(e.item.id))
                            .put("pos", Store.pos(e.item.id)).put("saved", Podcasts.downloaded(e.item)));
                }
                json(out, a);
                return;
            }
            case "/api/play":
                play(q);
                json(out, onMain(this::state));
                return;
            case "/api/log": {
                StringBuilder sb = new StringBuilder("bTUNES Mini – Protokoll\n\n");
                String crash = App.lastCrash();
                if (crash != null) sb.append("Letzter Absturz:\n").append(crash).append("\n\n");
                synchronized (logLines) {
                    for (String l : logLines) sb.append(l).append('\n');
                }
                send(out, 200, "text/plain; charset=utf-8", sb.toString().getBytes("UTF-8"));
                return;
            }
            case "/api/camera":
                json(out, new JSONObject().put("running", CameraHub.running()).put("rotation", CameraHub.rotation())
                        .put("mirror", CameraHub.mirror()).put("facing", CameraHub.facing()).put("viewers", CameraHub.viewers.get()));
                return;
            case "/api/camera.jpg": {
                byte[] j = CameraHub.latest();
                if (j == null && CameraHub.running()) { // es schaut gerade niemand zu: ein Bild anfordern
                    CameraHub.viewers.incrementAndGet();
                    try {
                        Object[] f = CameraHub.next(0, 3000);
                        if (f != null) j = (byte[]) f[1];
                    } finally {
                        CameraHub.viewers.decrementAndGet();
                    }
                }
                if (j == null) send(out, 404, "text/plain; charset=utf-8", "Kamera ist aus".getBytes("UTF-8"));
                else send(out, 200, "image/jpeg", j);
                return;
            }
            case "/api/storage":
                json(out, Transfer.storage());
                return;
            case "/api/check":
                json(out, Transfer.check(body));
                return;
            case "/api/library":
                json(out, Transfer.library(ctx));
                return;
            case "/api/delete":
                if (q.containsKey("req")) json(out, Transfer.deleteState(q.get("req")));
                else if (q.containsKey("album")) json(out, Transfer.requestDelete(ctx, Long.parseLong(q.get("album"))));
                else send(out, 400, "text/plain", new byte[0]);
                return;
            case "/api/art": {
                String src = q.get("src");
                int px = 300;
                try {
                    px = Math.max(64, Math.min(800, Integer.parseInt(q.containsKey("px") ? q.get("px") : "300")));
                } catch (Exception ignored) {
                }
                if (src == null || !(src.startsWith("content://media/external/audio/albumart/") || src.startsWith("http"))) {
                    send(out, 400, "text/plain", new byte[0]);
                    return;
                }
                byte[] jpg = null;
                artSlots.acquire();
                try {
                    Bitmap b = Images.loadSync(src, px);
                    if (b != null) {
                        ByteArrayOutputStream bo = new ByteArrayOutputStream();
                        b.compress(Bitmap.CompressFormat.JPEG, 85, bo);
                        jpg = bo.toByteArray();
                    }
                } catch (Throwable e) {
                    log("Cover fehlgeschlagen: " + e);
                } finally {
                    artSlots.release();
                }
                if (jpg == null) {
                    send(out, 404, "text/plain", new byte[0]);
                    return;
                }
                ByteArrayOutputStream bo = new ByteArrayOutputStream();
                bo.write(jpg);
                send(out, 200, "image/jpeg", bo.toByteArray());
                return;
            }
        }
        send(out, 404, "text/plain; charset=utf-8", "Nicht gefunden".getBytes("UTF-8"));
    }

    private static String artUrl(String src) {
        return src == null ? null : "/api/art?src=" + Net.enc(src);
    }

    private static JSONObject brief(Item it) throws Exception {
        JSONObject o = new JSONObject().put("id", it.id).put("title", it.title).put("sub", it.sub).put("dur", it.durMs)
                .put("type", it.type == Item.RADIO ? "radio" : it.type == Item.PODCAST ? "podcast" : "music");
        if (it.art != null) o.put("art", artUrl(it.art));
        return o;
    }

    private Podcasts.Show show(Map<String, String> q) {
        try {
            List<Podcasts.Show> subs = Podcasts.subs();
            int i = Integer.parseInt(q.get("show"));
            return i >= 0 && i < subs.size() ? subs.get(i) : null;
        } catch (Exception e) {
            return null;
        }
    }

    private JSONObject state() throws Exception {
        PlayerService s = PlayerService.get();
        AudioManager am = (AudioManager) ctx.getSystemService(Context.AUDIO_SERVICE);
        JSONObject o = new JSONObject().put("name", "bTUNES Mini").put("version", 1)
                .put("vol", am.getStreamVolume(AudioManager.STREAM_MUSIC))
                .put("volMax", am.getStreamMaxVolume(AudioManager.STREAM_MUSIC));
        Item it = s == null ? null : s.current();
        if (it == null) return o.put("kind", "none").put("resumable", s != null && s.hasLast());
        o.put("kind", it.type == Item.RADIO ? "radio" : it.type == Item.PODCAST ? "podcast" : "music")
                .put("id", it.id).put("title", it.title).put("sub", it.sub)
                .put("playing", s.playing()).put("active", s.active()).put("buffering", s.buffering())
                .put("pos", s.position()).put("dur", s.duration())
                .put("shuffle", s.shuffle()).put("repeat", s.repeat())
                .put("index", s.index()).put("count", s.queue().size());
        if (s.streamTitle() != null) o.put("stream", s.streamTitle());
        if (s.error() != null) o.put("error", s.error());
        if (it.art != null) o.put("art", artUrl(it.art));
        if (!it.chapStarts.isEmpty()) {
            JSONArray c = new JSONArray();
            for (int i = 0; i < it.chapStarts.size(); i++)
                c.put(new JSONObject().put("t", it.chapStarts.get(i)[0]).put("title", it.chapTitles.get(i)));
            o.put("chapters", c).put("chapter", it.chapterAt(s.position()));
        }
        return o;
    }

    private void cmd(Map<String, String> q) {
        PlayerService s = PlayerService.get();
        AudioManager am = (AudioManager) ctx.getSystemService(Context.AUDIO_SERVICE);
        String c = q.get("c");
        if (c == null) return;
        long n = 0;
        try {
            if (q.containsKey("v")) n = Long.parseLong(q.get("v"));
        } catch (Exception ignored) {
        }
        switch (c) {
            case "vol": {
                int max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
                am.setStreamVolume(AudioManager.STREAM_MUSIC, (int) Math.max(0, Math.min(max, n)), 0);
                return;
            }
            case "volup":
                am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_RAISE, 0);
                return;
            case "voldown":
                am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_LOWER, 0);
                return;
        }
        if (s == null) return;
        switch (c) {
            case "toggle":
                s.toggle();
                break;
            case "play":
                if (s.current() == null) s.resumeLast();
                else s.resume();
                break;
            case "pause":
                s.pause();
                break;
            case "next":
                s.next();
                break;
            case "prev":
                s.prev();
                break;
            case "seek":
                s.seek(n);
                break;
            case "skip":
                s.skip(n);
                break;
            case "shuffle":
                s.setShuffle(q.containsKey("v") ? n != 0 : !s.shuffle());
                break;
            case "repeat":
                s.cycleRepeat();
                break;
        }
    }

    /** Abspielen: radio=i | album=id[&shuffle=1] | crate=1 | show=i&ep=id */
    private void play(Map<String, String> q) throws Exception {
        if (q.containsKey("radio")) {
            final List<Item> fav = Radio.favorites();
            final int i = Integer.parseInt(q.get("radio"));
            if (i < 0 || i >= fav.size()) return;
            onMain(() -> {
                PlayerService s = PlayerService.get();
                if (s != null) s.play(fav, i, -1);
                return null;
            });
        } else if (q.containsKey("album") || q.containsKey("crate")) {
            MusicLib.Album al = null;
            if (q.containsKey("crate")) {
                List<MusicLib.Album> l = MusicLib.completeAlbums(ctx);
                if (!l.isEmpty()) al = l.get((int) (Math.random() * l.size()));
            } else {
                long id = Long.parseLong(q.get("album"));
                for (MusicLib.Album a : MusicLib.albums(ctx)) if (a.id == id) al = a;
            }
            if (al == null) return;
            final List<Item> tracks = MusicLib.tracks(ctx, al);
            final boolean shuffle = "1".equals(q.get("shuffle"));
            if (tracks.isEmpty()) return;
            onMain(() -> {
                PlayerService s = PlayerService.get();
                if (s != null) {
                    s.setShuffle(shuffle);
                    s.play(tracks, shuffle ? (int) (Math.random() * tracks.size()) : 0, 0);
                }
                return null;
            });
        } else if (q.containsKey("show")) {
            Podcasts.Show sh = show(q);
            String ep = q.get("ep");
            if (sh == null || ep == null) return;
            List<Podcasts.Episode> eps;
            try {
                eps = Podcasts.episodes(sh, false);
            } catch (Exception e) {
                eps = Podcasts.episodes(sh, true);
            }
            for (Podcasts.Episode e : eps)
                if (ep.equals(e.item.id)) {
                    final List<Item> one = new ArrayList<>();
                    one.add(Podcasts.playable(e.item));
                    onMain(() -> {
                        PlayerService s = PlayerService.get();
                        if (s != null) s.play(one, 0, -1);
                        return null;
                    });
                    break;
                }
        }
    }
}
