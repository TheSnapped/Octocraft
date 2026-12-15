package dev.octocraft.client;

import dev.octocraft.client.ui.Choice;
import dev.octocraft.client.ui.Dropdown;
import dev.octocraft.world.Flag;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * The flag designer: many ready flags by region on the left (a click takes one as the start), and on the right the flag
 * being made: its layout, its colours, the emblem on it, where that stands and its colour, or up to four letters.
 */
public class FlagScreen extends Screen implements StrategicUi {
    private static final int[] INKS = {0xF4F1E6, 0x1B1B1B, 0xB5202B, 0x7A1420, 0xD9822B, 0xE8B923, 0xF2DE7E, 0x1E6B3A, 0x0F3D22, 0x6FA35A,
            0x1F3C7A, 0x1B2A5C, 0x3F87C6, 0x7FB2DC, 0x4A1E5C, 0x6B4423, 0x8A6A3A, 0xC9CCD0};
    private static final int CELL = 38;

    private final Screen parent;
    private final Consumer<Flag> done;
    private Flag flag;
    private String group = "";
    private double scroll;
    private EditBox letters;

    public FlagScreen(Screen parent, Flag initial, Consumer<Flag> done) {
        super(Component.literal("Flag designer"));
        this.parent = parent;
        this.flag = initial;
        this.done = done;
    }

    public Flag flag() { return flag; }

    public void take(Flag f) { flag = f; rebuildWidgets(); }

    @Override public boolean isPauseScreen() { return false; }

    private int w() { return Math.min(440, width - 8); }
    private int h() { return Math.min(270, height - 8); }
    private int x0() { return (width - w()) / 2; }
    private int y0() { return (height - h()) / 2; }
    private int split() { return x0() + w() - 206; }

    private List<Flag.Preset> shown() {
        return Flag.presets().stream().filter(p -> group.isEmpty() || p.group().equals(group)).toList();
    }

    @Override
    protected void init() {
        int x = split() + 6, y = y0() + 92, cw = 194;
        List<Choice<String>> groups = new ArrayList<>();
        groups.add(new Choice<>("", "All"));
        for (Flag.Preset p : Flag.presets()) if (groups.stream().noneMatch(c -> c.value().equals(p.group()))) groups.add(new Choice<>(p.group(), p.group()));
        addRenderableWidget(new Dropdown<>(x0() + 6, y0() + 18, split() - x0() - 14, 16, "Flags", groups, group, g -> { group = g; scroll = 0; }));
        List<Choice<Flag.Layout>> layouts = new ArrayList<>();
        for (Flag.Layout l : Flag.Layout.values()) layouts.add(new Choice<>(l, l.title));
        addRenderableWidget(new Dropdown<>(x, y, cw, 16, "Layout", layouts, flag.layout(),
                l -> take(new Flag(l, flag.a(), flag.b(), flag.c(), flag.emblem(), flag.ink(), flag.place(), flag.letters()))));
        List<Choice<Flag.Emblem>> emblems = new ArrayList<>();
        for (Flag.Emblem e : Flag.Emblem.values()) emblems.add(new Choice<>(e, e.title));
        addRenderableWidget(new Dropdown<>(x, y + 60, 118, 16, "Emblem", emblems, flag.emblem(),
                e -> take(new Flag(flag.layout(), flag.a(), flag.b(), flag.c(), e, flag.ink(), flag.place(), flag.letters()))));
        List<Choice<Flag.Place>> places = new ArrayList<>();
        for (Flag.Place p : Flag.Place.values()) places.add(new Choice<>(p, p.title));
        addRenderableWidget(new Dropdown<>(x + 120, y + 60, 74, 16, "", places, flag.place(),
                p -> take(new Flag(flag.layout(), flag.a(), flag.b(), flag.c(), flag.emblem(), flag.ink(), p, flag.letters()))));
        letters = null;
        if (flag.emblem() == Flag.Emblem.LETTERS) {
            letters = new EditBox(font, x + 40, y + 98, 60, 14, Component.literal("Letters"));
            letters.setMaxLength(Flag.LETTERS_MAX);
            letters.setValue(flag.letters());
            letters.setResponder(v -> flag = new Flag(flag.layout(), flag.a(), flag.b(), flag.c(), flag.emblem(), flag.ink(), flag.place(), Flag.letters(v)));
            addRenderableWidget(letters);
        }
        int by = y0() + h() - 22;
        addRenderableWidget(Theme.button(Component.literal("Raise it"), b -> { done.accept(flag); onClose(); }).bounds(x + cw - 70, by, 70, 16)
                .tooltip(Tooltip.create(Component.literal("Take this flag (Enter)"))).build());
        addRenderableWidget(Theme.button(Component.translatable("gui.back"), b -> onClose()).bounds(x, by, 50, 16).build());
        addRenderableWidget(Theme.button(Component.literal("Surprise me"), b -> take(random())).bounds(x + 53, by, 68, 16)
                .tooltip(Tooltip.create(Component.literal("A flag put together at random"))).build());
    }

    private static Flag random() {
        var r = new java.util.Random();
        int[] k = new int[4];
        for (int i = 0; i < 4; i++) { do k[i] = INKS[r.nextInt(INKS.length)]; while (i > 0 && k[i] == k[i - 1]); }
        Flag.Emblem[] e = Flag.Emblem.values();
        Flag.Emblem pick = r.nextInt(3) == 0 ? Flag.Emblem.NONE : e[2 + r.nextInt(e.length - 2)];
        return new Flag(Flag.Layout.values()[r.nextInt(Flag.Layout.values().length)], k[0], k[1], k[2], pick, k[3],
                r.nextInt(4) == 0 ? Flag.Place.CANTON : Flag.Place.MIDDLE, "");
    }

    /** the swatch rows: {x, y, which colour (0 to 2: the field, 3: the emblem)} */
    private int[][] rows() {
        int x = split() + 6, y = y0() + 92;
        return new int[][] {{x, y + 20, 0}, {x, y + 32, 1}, {x, y + 44, 2}, {x, y + 81, 3}};
    }

    @Override
    public void renderBackground(GuiGraphics g, int mx, int my, float pt) { g.fill(0, 0, width, height, 0x50000000); }

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        renderBackground(g, mx, my, pt);
        int x = x0(), y = y0();
        Theme.panel(g, x, y, x + w(), y + h());
        Theme.header(g, x, y, x + w(), getTitle().getString());
        // the ready flags
        int gx = x + 8, gy = y + 38, gw = split() - x - 14, gh = h() - 44, cols = Math.max(1, gw / (CELL + 4));
        List<Flag.Preset> l = shown();
        int rowsN = (l.size() + cols - 1) / cols, max = Math.max(0, rowsN * 30 - gh);
        scroll = Math.max(0, Math.min(scroll, max));
        g.enableScissor(gx - 2, gy - 1, gx + gw, gy + gh);
        Flag.Preset over = null;
        for (int i = 0; i < l.size(); i++) {
            int fx = gx + i % cols * (CELL + 4), fy = gy + i / cols * 30 - (int) scroll;
            if (fy < gy - 30 || fy > gy + gh) continue;
            boolean hot = mx >= fx && mx < fx + CELL && my >= fy && my < fy + 25 && my >= gy && my < gy + gh;
            if (l.get(i).flag().equals(flag)) g.fill(fx - 2, fy - 2, fx + CELL + 2, fy + 27, Theme.BRASS);
            else if (hot) g.fill(fx - 2, fy - 2, fx + CELL + 2, fy + 27, 0xFF8A6A3A);
            FlagArt.draw(g, l.get(i).flag(), fx, fy, CELL);
            if (hot) over = l.get(i);
        }
        g.disableScissor();
        // the one being made
        FlagArt.draw(g, flag, split() + 46, y + 20, 102);
        for (int[] r : rows()) {
            boolean off = r[2] < 3 ? r[2] >= flag.layout().colours : flag.emblem() == Flag.Emblem.NONE;
            int cur = r[2] == 0 ? flag.a() : r[2] == 1 ? flag.b() : r[2] == 2 ? flag.c() : flag.ink();
            for (int i = 0; i < INKS.length; i++) {
                int sx = r[0] + i * 11, sy = r[1];
                if (INKS[i] == cur && !off) g.fill(sx - 1, sy - 1, sx + 10, sy + 10, 0xFFFFFFFF);
                g.fill(sx, sy, sx + 9, sy + 9, off ? 0xFF3A2B1E : 0xFF000000 | INKS[i]);
            }
        }
        if (letters != null) g.drawString(font, "Letters", split() + 6, y + 193, Theme.KHAKI, false);
        for (var w : renderables) w.render(g, mx, my, pt);
        if (over != null) g.renderTooltip(font, Component.literal(over.name()), mx, my);
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (super.mouseClicked(mx, my, button)) return true;
        for (int[] r : rows()) {
            int i = (int) Math.floor((mx - r[0]) / 11);
            if (my < r[1] || my >= r[1] + 10 || i < 0 || i >= INKS.length) continue;
            int c = INKS[i];
            flag = new Flag(flag.layout(), r[2] == 0 ? c : flag.a(), r[2] == 1 ? c : flag.b(), r[2] == 2 ? c : flag.c(), flag.emblem(), r[2] == 3 ? c : flag.ink(), flag.place(), flag.letters());
            return true;
        }
        int gx = x0() + 8, gy = y0() + 38, gw = split() - x0() - 14, gh = h() - 44, cols = Math.max(1, gw / (CELL + 4));
        if (mx < gx || mx >= gx + gw || my < gy || my >= gy + gh) return false;
        int cx = (int) ((mx - gx) / (CELL + 4)), cy = (int) ((my - gy + scroll) / 30), k = cy * cols + cx;
        List<Flag.Preset> l = shown();
        if (cx < cols && k >= 0 && k < l.size()) { take(l.get(k).flag()); return true; }
        return false;
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double sx, double sy) {
        if (super.mouseScrolled(mx, my, sx, sy)) return true;
        scroll -= sy * 20;
        return true;
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (key == org.lwjgl.glfw.GLFW.GLFW_KEY_ENTER || key == org.lwjgl.glfw.GLFW.GLFW_KEY_KP_ENTER) { done.accept(flag); onClose(); return true; }
        return super.keyPressed(key, scan, mods);
    }

    @Override
    public void onClose() { minecraft.setScreen(parent); }
}
