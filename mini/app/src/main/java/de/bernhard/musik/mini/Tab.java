package de.bernhard.musik.mini;

import android.widget.FrameLayout;

/** Ein Reiter der App. */
public abstract class Tab extends FrameLayout {
    protected final MainActivity act;

    protected Tab(MainActivity a) {
        super(a);
        act = a;
    }

    /** Zurück-Taste innerhalb des Reiters; true = erledigt. */
    public boolean back() {
        return false;
    }

    /** Reiter wird angezeigt. */
    public void shown() {}

    /** Reiter wird verlassen. */
    public void hidden() {}

    /** Wiedergabe hat sich geändert. */
    public void playerChanged() {}

    protected PlayerService svc() {
        return PlayerService.get();
    }
}
