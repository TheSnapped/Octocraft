package dev.octocraft.client.ui;

import java.util.ArrayList;
import java.util.List;
import javax.annotation.Nullable;

/**
 * A right-click menu: {@code ContextMenu.titled("Hamburg").item("Open", run).item("Disband", false, "Only the
 * leader can", run).separator().openAt(mx, my)}. A greyed entry can't be picked; its reason shows on hover. The menu
 * closes on a pick, a click outside or Esc; the arrow keys and Enter work too.
 */
public final class ContextMenu {
    private final List<Menu.Row> rows = new ArrayList<>();

    private ContextMenu() {}

    public static ContextMenu create() { return new ContextMenu(); }

    /** a menu with a heading row (the thing it's about) */
    public static ContextMenu titled(String title) {
        ContextMenu m = new ContextMenu();
        m.header(title);
        return m;
    }

    public ContextMenu header(String label) {
        rows.add(new Menu.Row(Menu.Kind.HEADER, label, false, null, null, false));
        return this;
    }

    public ContextMenu item(String label, Runnable action) {
        return item(label, true, null, action);
    }

    public ContextMenu item(String label, @Nullable String tip, Runnable action) {
        return item(label, true, tip, action);
    }

    /** an entry; when {@code enabled} is false, {@code tip} should say why */
    public ContextMenu item(String label, boolean enabled, @Nullable String tip, Runnable action) {
        rows.add(new Menu.Row(Menu.Kind.ITEM, label, enabled, tip, action, false));
        return this;
    }

    /** a separator (none at the start, none twice in a row) */
    public ContextMenu separator() {
        if (!rows.isEmpty() && rows.getLast().kind() != Menu.Kind.SEPARATOR && rows.getLast().kind() != Menu.Kind.HEADER)
            rows.add(new Menu.Row(Menu.Kind.SEPARATOR, "", false, null, null, false));
        return this;
    }

    public boolean isEmpty() { return rows.stream().noneMatch(r -> r.kind() == Menu.Kind.ITEM); }

    /** opens it with its top-left at the mouse (kept on the screen); returns the menu (null when it has no entries) */
    @Nullable
    public Menu openAt(double mx, double my) {
        if (isEmpty()) return null;
        while (!rows.isEmpty() && rows.getLast().kind() == Menu.Kind.SEPARATOR) rows.removeLast();
        Menu m = new Menu(rows, (int) mx + 1, (int) my + 1, 90, (int) my, rows.size() >= Menu.SEARCH_FROM + 6);
        UiOverlay.open(m);
        return m;
    }
}
