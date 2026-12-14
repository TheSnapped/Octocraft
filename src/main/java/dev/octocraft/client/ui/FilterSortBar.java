package dev.octocraft.client.ui;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.Supplier;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/**
 * A bar above a long list: a "Show" drop-down (categories), a "Sort" drop-down and a search box. A screen names its
 * own filters and orders, lays the bar out with {@link #layout} (adding the widgets it returns) and lists
 * {@link #apply}(its rows). The choices are remembered for the session under {@code key}.
 *
 * <pre>{@code
 * bar = new FilterSortBar<TownRecord>("towns", this::rebuildWidgets)
 *         .filter("All", t -> true).filter("Cities", t -> t.tier() == CITY)
 *         .sort("Name", Comparator.comparing(TownRecord::name)).search(TownRecord::name);
 * }</pre>
 */
public final class FilterSortBar<T> {
    public static final int H = 16;

    public record Filter<T>(String label, Predicate<T> test, @Nullable String tip) {}

    public record Sort<T>(String label, Comparator<T> order, @Nullable String tip) {}

    private final String key;
    private final Runnable onChange;
    private final List<Filter<T>> filters = new ArrayList<>();
    private final List<Sort<T>> sorts = new ArrayList<>();
    @Nullable private Function<T, String> searchText;
    @Nullable private Supplier<? extends Collection<T>> source;
    @Nullable private EditBox box;
    private boolean typing;

    public FilterSortBar(String key, Runnable onChange) {
        this.key = "bar." + key;
        this.onChange = onChange;
    }

    public FilterSortBar<T> filter(String label, Predicate<T> test) { return filter(label, test, null); }

    public FilterSortBar<T> filter(String label, Predicate<T> test, @Nullable String tip) {
        filters.add(new Filter<>(label, test, tip));
        return this;
    }

    public FilterSortBar<T> sort(String label, Comparator<T> order) { return sort(label, order, null); }

    public FilterSortBar<T> sort(String label, Comparator<T> order, @Nullable String tip) {
        sorts.add(new Sort<>(label, order, tip));
        return this;
    }

    /** a search box matching the text of each row (case ignored) */
    public FilterSortBar<T> search(Function<T, String> text) {
        searchText = text;
        return this;
    }

    /** the full list, so the "Show" choices can say how many rows each would show */
    public FilterSortBar<T> counting(Supplier<? extends Collection<T>> all) {
        source = all;
        return this;
    }

    // ------------------------------------------------------------------------------------------- state

    public int filterIndex() { return clamp(UiMemory.getInt(key + ".filter", 0), filters.size()); }

    public int sortIndex() { return clamp(UiMemory.getInt(key + ".sort", 0), sorts.size()); }

    public String query() { return UiMemory.get(key + ".query", ""); }

    private static int clamp(int i, int n) { return n == 0 ? 0 : Math.max(0, Math.min(n - 1, i)); }

    public void setFilter(int i) {
        if (i == filterIndex()) return;
        UiMemory.put(key + ".filter", i);
        onChange.run();
    }

    /** sets the filter and clears the search, without the change callback (before the screen is built) */
    public void setFilterQuietly(int i) {
        UiMemory.put(key + ".filter", i);
        UiMemory.put(key + ".query", "");
    }

    /** would the current filter and search show {@code item} */
    public boolean shows(T item) {
        return !apply(java.util.List.of(item)).isEmpty();
    }

    public void setSort(int i) {
        if (i == sortIndex()) return;
        UiMemory.put(key + ".sort", i);
        onChange.run();
    }

    public void setQuery(String q) {
        if (q.equals(query())) return;
        UiMemory.put(key + ".query", q);
        if (box != null && !box.getValue().equals(q)) box.setValue(q);
        onChange.run();
    }

    /** is anything narrowing the list */
    public boolean narrowed() { return filterIndex() > 0 || !query().isBlank(); }

    /** the rows to show, filtered, searched and in order */
    public List<T> apply(Collection<T> items) {
        List<T> out = new ArrayList<>();
        Predicate<T> f = filters.isEmpty() ? t -> true : filters.get(filterIndex()).test();
        String q = query().toLowerCase(Locale.ROOT).trim();
        for (T t : items) {
            if (!f.test(t)) continue;
            if (!q.isEmpty() && searchText != null && !searchText.apply(t).toLowerCase(Locale.ROOT).contains(q)) continue;
            out.add(t);
        }
        if (!sorts.isEmpty()) out.sort(sorts.get(sortIndex()).order());
        return out;
    }

    // ------------------------------------------------------------------------------------------- widgets

    /** the bar's widgets at {@code x, y}, {@code w} wide, {@link #H} high (add them all to the screen) */
    public List<AbstractWidget> layout(int x, int y, int w) {
        List<AbstractWidget> out = new ArrayList<>();
        int parts = (filters.size() > 1 ? 1 : 0) + (sorts.size() > 1 ? 1 : 0) + (searchText != null ? 1 : 0);
        if (parts == 0) return out;
        int gap = 3, pw = (w - gap * (parts - 1)) / parts, at = x;
        if (filters.size() > 1) {
            Dropdown<Integer> d = new Dropdown<>(at, y, pw, H, "Show", this::filterChoices, filterIndex(), this::setFilter);
            d.setTooltip(Tooltip.create(Component.literal("Show only some of the list")));
            out.add(d);
            at += pw + gap;
        }
        if (sorts.size() > 1) {
            List<Choice<Integer>> cs = new ArrayList<>();
            for (int i = 0; i < sorts.size(); i++) cs.add(new Choice<>(i, sorts.get(i).label(), true, sorts.get(i).tip()));
            Dropdown<Integer> d = new Dropdown<>(at, y, pw, H, "Sort", cs, sortIndex(), this::setSort);
            d.setTooltip(Tooltip.create(Component.literal("The order of the list")));
            out.add(d);
            at += pw + gap;
        }
        if (searchText != null) {
            EditBox b = new EditBox(Minecraft.getInstance().font, at + 1, y + 1, x + w - at - 2, H - 2, Component.literal("Search"));
            b.setHint(Component.literal("Search…"));
            b.setMaxLength(40);
            b.setValue(query());
            b.setResponder(v -> {
                typing = true;
                setQuery(v);
            });
            box = b;
            out.add(b);
        }
        return out;
    }

    private List<Choice<Integer>> filterChoices() {
        List<Choice<Integer>> cs = new ArrayList<>();
        Collection<T> all = source == null ? null : source.get();
        for (int i = 0; i < filters.size(); i++) {
            Filter<T> f = filters.get(i);
            String label = f.label();
            if (all != null) label += " (" + all.stream().filter(f.test()).count() + ")";
            cs.add(new Choice<>(i, label, true, f.tip()));
        }
        return cs;
    }

    /** after the screen rebuilt itself while the player was typing: the search box keeps the keyboard */
    public void refocus(Screen screen) {
        if (box != null && typing) {
            screen.setFocused(box);
            box.setFocused(true);
            box.moveCursorToEnd(false);
        }
        typing = false;
    }

    /** "12 of 30 shown" when narrowed, else "30" */
    public String count(int shown, int total) {
        return shown == total ? String.valueOf(total) : shown + " of " + total;
    }
}
