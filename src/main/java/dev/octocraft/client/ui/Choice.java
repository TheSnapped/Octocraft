package dev.octocraft.client.ui;

import javax.annotation.Nullable;

/**
 * One choice of a {@link Dropdown} list: its value, what the list shows, whether it can be picked (greyed when not)
 * and an optional hover explanation (why it's greyed, what it does).
 */
public record Choice<T>(T value, String label, boolean enabled, @Nullable String tip) {
    public Choice(T value, String label) { this(value, label, true, null); }

    public Choice(T value, String label, boolean enabled) { this(value, label, enabled, null); }

    public static <T> Choice<T> of(T value, String label, String tip) { return new Choice<>(value, label, true, tip); }
}
