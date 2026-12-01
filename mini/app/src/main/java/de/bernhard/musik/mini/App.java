package de.bernhard.musik.mini;

import android.content.Context;

import androidx.multidex.MultiDexApplication;

public class App extends MultiDexApplication {
    private static App inst;

    public static Context ctx() {
        return inst;
    }

    public static String lastCrash() {
        try {
            java.io.File f = new java.io.File(inst.getFilesDir(), "crash.txt");
            if (!f.isFile()) return null;
            java.io.FileInputStream in = new java.io.FileInputStream(f);
            String s = new String(Net.readAll(in), "UTF-8");
            in.close();
            return s.length() > 6000 ? s.substring(0, 6000) : s;
        } catch (Exception e) {
            return null;
        }
    }

    @Override
    public void onCreate() {
        super.onCreate();
        inst = this;
        // Abstürze merken, damit man sie über die Fernbedienung (/api/log) nachlesen kann
        final Thread.UncaughtExceptionHandler def = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((th, ex) -> {
            try {
                java.io.StringWriter sw = new java.io.StringWriter();
                ex.printStackTrace(new java.io.PrintWriter(sw));
                String s = new java.util.Date() + " (" + th.getName() + ")\n" + sw;
                java.io.FileOutputStream o = new java.io.FileOutputStream(new java.io.File(getFilesDir(), "crash.txt"));
                o.write(s.getBytes("UTF-8"));
                o.close();
            } catch (Throwable ignored) {
            }
            if (def != null) def.uncaughtException(th, ex);
        });
        // TLS + Zertifikate im Hintergrund vorbereiten, Netzwerkzugriffe warten bei Bedarf darauf
        new Thread(Net::ensureInit, "net-init").start();
    }
}
