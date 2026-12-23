package de.drmanima.jarvisclock;

import android.graphics.drawable.Drawable;

/** One sector of the clock's radial menu, shown as an icon or as a label. */
final class MenuItem {

    /** A line break splits the label in two; the label is ignored if there is an icon. */
    final String label;
    final Drawable icon;
    final Runnable action;
    /** Highlighted, because what it stands for is switched on. */
    boolean active;
    /** Leaves the menu open after a tap, to repeat the item or to show another menu. */
    boolean keepsOpen;

    MenuItem(String label, Runnable action) {
        this(label, null, action);
    }

    MenuItem(String label, Drawable icon, Runnable action) {
        this.label = label;
        this.icon = icon;
        this.action = action;
    }

    MenuItem active(boolean active) {
        this.active = active;
        return this;
    }

    MenuItem keepOpen() {
        keepsOpen = true;
        return this;
    }
}
