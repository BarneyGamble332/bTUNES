package de.bernhard.musik.mini;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Nach dem Einschalten des Handys: App öffnen und weiterspielen (Radio-Modus). */
public class BootReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context c, Intent i) {
        if (!Store.flag("autostart", true)) return;
        Intent a = new Intent(c, MainActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                .putExtra(MainActivity.EXTRA_BOOT, true);
        try {
            c.startActivity(a);
        } catch (Exception ignored) {
            // neuere Androids erlauben das nicht mehr – dort einfach nichts tun
        }
    }
}
