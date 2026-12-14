package dev.octocraft.client.ui;

import java.util.HashMap;
import java.util.Map;

/**
 * What the screens remember for the rest of the session (not saved): the last tab, filter, sort and search of each
 * screen, so reopening one puts the player back where they were. Keys are "screen.thing".
 */
public final class UiMemory {
    private static final Map<String, Object> VALUES = new HashMap<>();

    private UiMemory() {}

    @SuppressWarnings("unchecked")
    public static <T> T get(String key, T fallback) {
        Object v = VALUES.get(key);
        if (v == null || fallback != null && !fallback.getClass().isInstance(v)) return fallback;
        return (T) v;
    }

    public static int getInt(String key, int fallback) { return get(key, fallback); }

    public static void put(String key, Object value) {
        if (value == null) VALUES.remove(key);
        else VALUES.put(key, value);
    }
}
