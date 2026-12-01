package de.bernhard.musik.mini;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Intent;
import android.net.Uri;
import android.os.Binder;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;

import com.google.android.exoplayer2.C;
import com.google.android.exoplayer2.ExoPlayer;
import com.google.android.exoplayer2.MediaItem;
import com.google.android.exoplayer2.PlaybackException;
import com.google.android.exoplayer2.Player;
import com.google.android.exoplayer2.audio.AudioAttributes;
import com.google.android.exoplayer2.metadata.Metadata;
import com.google.android.exoplayer2.metadata.icy.IcyInfo;
import com.google.android.exoplayer2.source.DefaultMediaSourceFactory;
import com.google.android.exoplayer2.upstream.DataSource;
import com.google.android.exoplayer2.upstream.DataSpec;
import com.google.android.exoplayer2.upstream.DefaultDataSource;
import com.google.android.exoplayer2.upstream.DefaultHttpDataSource;
import com.google.android.exoplayer2.upstream.TransferListener;
import com.google.android.exoplayer2.util.MimeTypes;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Hintergrund-Dienst mit dem Player. Spielt weiter, auch wenn die Oberfläche zu ist. */
public class PlayerService extends Service {
    public static final String ACT_TOGGLE = "mini.toggle", ACT_NEXT = "mini.next", ACT_PREV = "mini.prev";
    private static final String CH = "wiedergabe";
    private static final int NOTE = 7;

    private static PlayerService inst;

    public static PlayerService get() {
        return inst;
    }

    public interface Listener {
        void changed();
    }

    public class Local extends Binder {
        public PlayerService svc() {
            return PlayerService.this;
        }
    }

    private final Local binder = new Local();
    private final Handler h = new Handler(Looper.getMainLooper());
    private final List<Listener> listeners = new ArrayList<>();
    private ExoPlayer player;
    private final List<Item> queue = new ArrayList<>();
    private boolean want;          // Nutzer möchte, dass es läuft (für Radio-Neuverbindung)
    private int retries;
    private String streamTitle;    // laufender Titel beim Radio
    private String error;
    private boolean foreground;

    // ---------- Lebenszyklus ----------

    @Override
    public void onCreate() {
        super.onCreate();
        inst = this;
        DefaultHttpDataSource.Factory http = new DefaultHttpDataSource.Factory()
                .setUserAgent(Net.UA)
                .setAllowCrossProtocolRedirects(true)
                .setConnectTimeoutMs(15000)
                .setReadTimeoutMs(20000);
        DataSource.Factory ds = new InitFactory(new DefaultDataSource.Factory(this, http));
        player = new ExoPlayer.Builder(this)
                .setMediaSourceFactory(new DefaultMediaSourceFactory(ds))
                .setWakeMode(C.WAKE_MODE_NETWORK)
                .setAudioAttributes(new AudioAttributes.Builder()
                        .setUsage(C.USAGE_MEDIA)
                        .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(), true)
                .build();
        player.addListener(new Player.Listener() {
            @Override
            public void onIsPlayingChanged(boolean isPlaying) {
                if (isPlaying) {
                    retries = 0;
                    error = null;
                }
                saveSoon();
                notifyAll2();
            }

            @Override
            public void onPlaybackStateChanged(int state) {
                if (state == Player.STATE_ENDED) {
                    Item it = current();
                    if (it != null && it.type == Item.PODCAST) {
                        Store.done(it.id, true);
                        Store.pos(it.id, 0);
                    }
                    want = false;
                }
                notifyAll2();
            }

            @Override
            public void onMediaItemTransition(MediaItem mi, int reason) {
                streamTitle = null;
                // vorige Podcast-Folge als gehört merken, wenn sie zu Ende lief
                notifyAll2();
                save();
            }

            @Override
            public void onMetadata(Metadata md) {
                for (int i = 0; i < md.length(); i++) {
                    Metadata.Entry e = md.get(i);
                    if (e instanceof IcyInfo) {
                        String t = ((IcyInfo) e).title;
                        streamTitle = t == null || t.trim().isEmpty() ? null : t.trim();
                        notifyAll2();
                    }
                }
            }

            @Override
            public void onPlayerError(PlaybackException err) {
                onError(err);
            }
        });
        h.postDelayed(ticker, 15000);
        remote = new RemoteServer(this);
        if (Store.flag("remote", true)) remote.start();
    }

    private RemoteServer remote;

    /** Fernsteuerung übers WLAN ein-/ausschalten. */
    public void setRemote(boolean on) {
        Store.setFlag("remote", on);
        if (on) remote.start();
        else remote.stop();
    }

    @Override
    public int onStartCommand(Intent i, int flags, int startId) {
        String a = i == null ? null : i.getAction();
        if (ACT_TOGGLE.equals(a)) toggle();
        else if (ACT_NEXT.equals(a)) next();
        else if (ACT_PREV.equals(a)) prev();
        return START_STICKY; // nach einem Absturz startet Android den Dienst (und die Fernbedienung) neu
    }

    @Override
    public IBinder onBind(Intent intent) {
        return binder;
    }

    @Override
    public void onDestroy() {
        save();
        remote.stop();
        h.removeCallbacksAndMessages(null);
        player.release();
        inst = null;
        super.onDestroy();
    }

    // ---------- Steuerung ----------

    public void addListener(Listener l) {
        if (!listeners.contains(l)) listeners.add(l);
    }

    public void removeListener(Listener l) {
        listeners.remove(l);
    }

    /** Spielt eine Liste ab Index idx. pos < 0 = gemerkte Position (Podcast) bzw. Anfang. */
    public void play(List<Item> items, int idx, long pos) {
        if (items == null || items.isEmpty()) return;
        queue.clear();
        queue.addAll(items);
        List<MediaItem> mis = new ArrayList<>();
        for (Item it : queue) mis.add(toMedia(it));
        Item first = queue.get(Math.max(0, Math.min(idx, queue.size() - 1)));
        if (pos < 0) pos = first.type == Item.PODCAST && !Store.done(first.id) ? Store.pos(first.id) : 0;
        boolean radio = first.type == Item.RADIO;
        player.setShuffleModeEnabled(!radio && first.type == Item.MUSIC && Store.flag("shuffle", false));
        player.setRepeatMode(radio ? Player.REPEAT_MODE_ALL : first.type == Item.MUSIC ? repeatPref() : Player.REPEAT_MODE_OFF);
        player.setMediaItems(mis, idx, radio ? C.TIME_UNSET : pos);
        streamTitle = null;
        error = null;
        retries = 0;
        want = true;
        player.prepare();
        player.play();
        startSelf();
        save();
        notifyAll2();
    }

    public void toggle() {
        if (queue.isEmpty()) {
            resumeLast();
            return;
        }
        if (player.isPlaying() || (want && player.getPlaybackState() == Player.STATE_BUFFERING)) pause();
        else resume();
    }

    public void pause() {
        want = false;
        h.removeCallbacks(retry);
        player.pause();
        savePos();
        notifyAll2();
    }

    public void resume() {
        if (queue.isEmpty()) return;
        want = true;
        error = null;
        Item it = current();
        if (player.getPlaybackState() == Player.STATE_IDLE || player.getPlaybackState() == Player.STATE_ENDED) {
            if (player.getPlaybackState() == Player.STATE_ENDED) player.seekTo(0, 0);
            player.prepare();
        } else if (it != null && it.type == Item.RADIO) {
            // nach längerer Pause neu verbinden, sonst kommt alter Puffer
            player.seekToDefaultPosition();
        }
        player.play();
        startSelf();
        notifyAll2();
    }

    public void next() {
        if (queue.isEmpty()) return;
        if (player.hasNextMediaItem()) player.seekToNextMediaItem();
        else if (current() != null && current().type == Item.MUSIC) player.seekTo(0, 0);
        else return;
        want = true;
        player.prepare();
        player.play();
    }

    public void prev() {
        if (queue.isEmpty()) return;
        Item it = current();
        if (it != null && it.type != Item.RADIO && player.getCurrentPosition() > 4000) player.seekTo(0);
        else if (player.hasPreviousMediaItem()) player.seekToPreviousMediaItem();
        else player.seekTo(0);
        want = true;
        player.prepare();
        player.play();
    }

    public void seek(long ms) {
        player.seekTo(Math.max(0, ms));
        savePos();
    }

    public void skip(long deltaMs) {
        seek(player.getCurrentPosition() + deltaMs);
    }

    public boolean shuffle() {
        return Store.flag("shuffle", false);
    }

    public void setShuffle(boolean on) {
        Store.setFlag("shuffle", on);
        Item it = current();
        if (it != null && it.type == Item.MUSIC) player.setShuffleModeEnabled(on);
        notifyAll2();
    }

    /** 0 = aus, 1 = alle, 2 = einen */
    public int repeat() {
        return Store.p().getInt("repeat", 0);
    }

    public void cycleRepeat() {
        Store.p().edit().putInt("repeat", (repeat() + 1) % 3).apply();
        Item it = current();
        if (it != null && it.type == Item.MUSIC) player.setRepeatMode(repeatPref());
        notifyAll2();
    }

    private int repeatPref() {
        int r = repeat();
        return r == 1 ? Player.REPEAT_MODE_ALL : r == 2 ? Player.REPEAT_MODE_ONE : Player.REPEAT_MODE_OFF;
    }

    // ---------- Zustand ----------

    public Item current() {
        int i = player.getCurrentMediaItemIndex();
        return i >= 0 && i < queue.size() ? queue.get(i) : null;
    }

    public List<Item> queue() {
        return queue;
    }

    public int index() {
        return player.getCurrentMediaItemIndex();
    }

    public boolean playing() {
        return player.isPlaying();
    }

    /** läuft oder lädt gerade */
    public boolean active() {
        return want && !queue.isEmpty();
    }

    public boolean buffering() {
        return want && player.getPlaybackState() == Player.STATE_BUFFERING;
    }

    public long position() {
        return player.getCurrentPosition();
    }

    public long duration() {
        long d = player.getDuration();
        if (d == C.TIME_UNSET || d <= 0) {
            Item it = current();
            return it != null ? it.durMs : 0;
        }
        return d;
    }

    public String streamTitle() {
        return streamTitle;
    }

    public String error() {
        return error;
    }

    // ---------- intern ----------

    private MediaItem toMedia(Item it) {
        MediaItem.Builder b = new MediaItem.Builder().setUri(Uri.parse(it.uri)).setMediaId(it.id == null ? it.uri : it.id);
        if (it.hls || it.uri.toLowerCase().contains(".m3u8")) b.setMimeType(MimeTypes.APPLICATION_M3U8);
        return b.build();
    }

    private void onError(PlaybackException err) {
        Item it = current();
        if (it == null) return;
        if (it.type == Item.RADIO) {
            // Stream abgerissen oder noch kein Netz (z. B. direkt nach dem Einschalten): neu versuchen
            error = "Keine Verbindung – neuer Versuch …";
            if (want) {
                retries++;
                h.removeCallbacks(retry);
                h.postDelayed(retry, retries < 12 ? 5000 : 30000);
            }
        } else if (player.hasNextMediaItem() && retries < queue.size()) {
            retries++;
            error = "Übersprungen: " + it.title;
            player.seekToNextMediaItem();
            player.prepare();
            player.play();
        } else {
            error = it.type == Item.PODCAST ? "Folge lässt sich nicht laden (WLAN?)" : "Datei lässt sich nicht abspielen";
            want = false;
        }
        notifyAll2();
    }

    private final Runnable retry = new Runnable() {
        @Override
        public void run() {
            if (!want || queue.isEmpty()) return;
            player.prepare();
            player.seekToDefaultPosition();
            player.play();
        }
    };

    private final Runnable ticker = new Runnable() {
        @Override
        public void run() {
            if (player.isPlaying()) savePos();
            h.postDelayed(this, 15000);
        }
    };

    private void savePos() {
        Item it = current();
        if (it == null) return;
        if (it.type == Item.PODCAST) {
            long p = player.getCurrentPosition(), d = duration();
            if (d > 0 && d - p < 30000) {
                Store.done(it.id, true);
                Store.pos(it.id, 0);
            } else Store.pos(it.id, p);
        }
        save();
    }

    private void saveSoon() {
        h.removeCallbacks(saveR);
        h.postDelayed(saveR, 1000);
    }

    private final Runnable saveR = this::save;

    /** Merkt Liste und Stelle, damit es nach dem Einschalten weitergeht. */
    private void save() {
        if (queue.isEmpty()) return;
        try {
            int idx = Math.max(0, player.getCurrentMediaItemIndex());
            // höchstens 400 Einträge rund um das aktuelle Stück merken
            int from = Math.max(0, idx - 200), to = Math.min(queue.size(), from + 400);
            JSONArray a = new JSONArray();
            for (int i = from; i < to; i++) a.put(queue.get(i).toJson());
            JSONObject o = new JSONObject().put("q", a).put("i", idx - from).put("pos", player.getCurrentPosition());
            Store.obj("last", o);
        } catch (Exception ignored) {
        }
    }

    public boolean hasLast() {
        return Store.obj("last") != null;
    }

    /** Spielt da weiter, wo zuletzt aufgehört wurde. */
    public void resumeLast() {
        JSONObject o = Store.obj("last");
        if (o == null) return;
        JSONArray a = o.optJSONArray("q");
        if (a == null) return;
        List<Item> l = new ArrayList<>();
        for (int i = 0; i < a.length(); i++) {
            Item it = Item.fromJson(a.optJSONObject(i));
            if (it != null) l.add(it);
        }
        if (l.isEmpty()) return;
        int idx = Math.min(o.optInt("i"), l.size() - 1);
        Item it = l.get(idx);
        play(l, idx, it.type == Item.MUSIC ? o.optLong("pos") : -1);
    }

    private void notifyAll2() {
        for (Listener l : new ArrayList<>(listeners)) l.changed();
        updateNotification();
    }

    private void startSelf() {
        Intent i = new Intent(this, PlayerService.class);
        try {
            if (Build.VERSION.SDK_INT >= 26) startForegroundService(i);
            else startService(i);
        } catch (Exception ignored) {
        }
    }

    private PendingIntent pi(String action) {
        int fl = PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 23 ? PendingIntent.FLAG_IMMUTABLE : 0);
        return PendingIntent.getService(this, action.hashCode(), new Intent(this, PlayerService.class).setAction(action), fl);
    }

    @SuppressWarnings("deprecation")
    private void updateNotification() {
        Item it = current();
        boolean on = want && it != null;
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (it == null) {
            if (foreground) stopForeground(true);
            foreground = false;
            return;
        }
        if (Build.VERSION.SDK_INT >= 26 && nm.getNotificationChannel(CH) == null) {
            NotificationChannel c = new NotificationChannel(CH, "Wiedergabe", NotificationManager.IMPORTANCE_LOW);
            c.setShowBadge(false);
            nm.createNotificationChannel(c);
        }
        Notification.Builder b = Build.VERSION.SDK_INT >= 26 ? new Notification.Builder(this, CH) : new Notification.Builder(this);
        int fl = PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 23 ? PendingIntent.FLAG_IMMUTABLE : 0);
        PendingIntent open = PendingIntent.getActivity(this, 1, new Intent(this, MainActivity.class), fl);
        String text = it.type == Item.RADIO && streamTitle != null ? streamTitle : it.sub;
        b.setSmallIcon(on ? android.R.drawable.ic_media_play : android.R.drawable.ic_media_pause)
                .setContentTitle(it.title)
                .setContentText(text == null ? "" : text)
                .setContentIntent(open)
                .setOngoing(on)
                .setShowWhen(false)
                .addAction(android.R.drawable.ic_media_previous, "", pi(ACT_PREV))
                .addAction(on ? android.R.drawable.ic_media_pause : android.R.drawable.ic_media_play, "", pi(ACT_TOGGLE))
                .addAction(android.R.drawable.ic_media_next, "", pi(ACT_NEXT));
        if (Build.VERSION.SDK_INT >= 21) b.setVisibility(Notification.VISIBILITY_PUBLIC);
        Notification n = b.build();
        if (on) {
            try {
                startForeground(NOTE, n);
                foreground = true;
            } catch (Exception e) {
                nm.notify(NOTE, n);
            }
        } else {
            if (foreground) stopForeground(false);
            foreground = false;
            nm.notify(NOTE, n);
        }
    }

    // ---------- Datenquelle, die vorher TLS einrichtet ----------

    private static final class InitFactory implements DataSource.Factory {
        private final DataSource.Factory d;

        InitFactory(DataSource.Factory d) {
            this.d = d;
        }

        @Override
        public DataSource createDataSource() {
            return new InitSource(d.createDataSource());
        }
    }

    private static final class InitSource implements DataSource {
        private final DataSource d;

        InitSource(DataSource d) {
            this.d = d;
        }

        @Override
        public void addTransferListener(TransferListener l) {
            d.addTransferListener(l);
        }

        @Override
        public long open(DataSpec spec) throws IOException {
            Net.ensureInit(); // läuft im Lade-Thread des Players
            return d.open(spec);
        }

        @Override
        public int read(byte[] buf, int off, int len) throws IOException {
            return d.read(buf, off, len);
        }

        @Override
        public Uri getUri() {
            return d.getUri();
        }

        @Override
        public Map<String, List<String>> getResponseHeaders() {
            return d.getResponseHeaders();
        }

        @Override
        public void close() throws IOException {
            d.close();
        }
    }
}
