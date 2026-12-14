package dev.octocraft.client.ui;

import java.util.Objects;

/** Tells a double click on the same row from two single ones: {@code if (DoubleClick.check(row.id)) open(row);} */
public final class DoubleClick {
    public static final long WINDOW_MS = 400;
    private static Object last;
    private static long at;

    private DoubleClick() {}

    /** records a click on {@code key}; true when it's the second within the window */
    public static boolean check(Object key) {
        long now = System.currentTimeMillis();
        boolean twice = Objects.equals(key, last) && now - at < WINDOW_MS;
        last = twice ? null : key;
        at = now;
        return twice;
    }
}
