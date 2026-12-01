package de.bernhard.musik.mini;

import android.content.Context;

import androidx.multidex.MultiDexApplication;

public class App extends MultiDexApplication {
    private static App inst;

    public static Context ctx() {
        return inst;
    }

    @Override
    public void onCreate() {
        super.onCreate();
        inst = this;
        // TLS + Zertifikate im Hintergrund vorbereiten, Netzwerkzugriffe warten bei Bedarf darauf
        new Thread(Net::ensureInit, "net-init").start();
    }
}
