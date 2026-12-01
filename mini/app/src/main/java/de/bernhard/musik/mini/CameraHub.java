package de.bernhard.musik.mini;

import java.util.concurrent.atomic.AtomicInteger;

/** Letztes Kamerabild (JPEG) für die Fernbedienung; Zuschauer warten hier auf neue Bilder. */
public final class CameraHub {
    private CameraHub() {}

    private static final Object lock = new Object();
    private static byte[] jpeg;
    private static long seq;
    private static volatile boolean running;
    private static volatile int rotation;   // so weit muss der Browser das Bild drehen (Grad)
    private static volatile boolean mirror; // Frontkamera: spiegeln
    private static volatile String facing = "hinten";
    public static final AtomicInteger viewers = new AtomicInteger();

    public static void started(int rot, boolean mir, String face) {
        rotation = rot;
        mirror = mir;
        facing = face;
        running = true;
    }

    public static void stopped() {
        running = false;
        synchronized (lock) {
            jpeg = null;
            seq++;
            lock.notifyAll();
        }
    }

    public static boolean running() {
        return running;
    }

    /** Bilder nur umrechnen, wenn jemand zuschaut. */
    public static boolean wanted() {
        return running && viewers.get() > 0;
    }

    public static void put(byte[] j) {
        synchronized (lock) {
            jpeg = j;
            seq++;
            lock.notifyAll();
        }
    }

    /** Wartet auf ein Bild, das neuer ist als last. Ergebnis: {seq, jpeg} oder null bei Zeitablauf/Kamera aus. */
    public static Object[] next(long last, long timeoutMs) throws InterruptedException {
        long until = System.currentTimeMillis() + timeoutMs;
        synchronized (lock) {
            while (seq <= last || jpeg == null) {
                long w = until - System.currentTimeMillis();
                if (w <= 0) return null;
                lock.wait(w);
            }
            return new Object[]{seq, jpeg};
        }
    }

    public static byte[] latest() {
        synchronized (lock) {
            return jpeg;
        }
    }

    public static int rotation() {
        return rotation;
    }

    public static boolean mirror() {
        return mirror;
    }

    public static String facing() {
        return facing;
    }
}
