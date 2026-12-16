package dev.octocraft.client;

import dev.octocraft.Octocraft;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.BiConsumer;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.util.FormattedCharSequence;
import org.joml.Vector3f;

/**
 * Devtest: opens every screen at several GUI scales, presses every button on it, and notes text that is cut off, runs
 * over other text or leaves the window, and widgets that cover each other. A picture is kept of each screen and of
 * whatever looks wrong.
 */
final class DevUi {
    record Page(String name, Supplier<Screen> open, Runnable after) {}

    private record Text(String s, float x0, float y0, float x1, float y1, float z, int[] clip, int at) {}

    private record Box(float x0, float y0, float x1, float y1, int at) {}

    /** draws as usual, and remembers what was written where */
    private static final class Spy extends GuiGraphics {
        final List<Text> texts = new ArrayList<>();
        final List<Box> boxes = new ArrayList<>();
        private final Deque<int[]> clips = new ArrayDeque<>();
        private int n;
        private final int w, h;

        Spy(Minecraft mc, MultiBufferSource.BufferSource b, int w, int h) {
            super(mc, b);
            this.w = w;
            this.h = h;
        }

        private void note(Font f, String s, float x, float y) {
            if (s == null || s.isBlank()) return;
            Vector3f a = pose().last().pose().transformPosition(new Vector3f(x, y, 0)), b = pose().last().pose().transformPosition(new Vector3f(x + f.width(s), y + 8, 0));
            if (Math.abs(b.y - a.y) < 0.5 || Math.abs(pose().last().pose().m01()) > 0.01) return;      // turned: a label on the map
            texts.add(new Text(s, a.x, a.y, b.x, b.y, a.z, clips.isEmpty() ? new int[] {0, 0, w, h} : clips.peek(), n++));
        }

        @Override
        public int drawString(Font f, String s, float x, float y, int c, boolean shadow) {
            if ((c & 0xFC000000) == 0 && (c >>> 24) != 0 || true) note(f, s == null ? null : net.minecraft.ChatFormatting.stripFormatting(s), x, y);
            return super.drawString(f, s, x, y, c, shadow);
        }

        @Override
        public int drawString(Font f, FormattedCharSequence q, float x, float y, int c, boolean shadow) {
            StringBuilder b = new StringBuilder();
            q.accept((i, st, cp) -> { b.appendCodePoint(cp); return true; });
            note(f, b.toString(), x, y);
            return super.drawString(f, q, x, y, c, shadow);
        }

        @Override
        public void fill(RenderType t, int x0, int y0, int x1, int y1, int z, int colour) {
            if ((colour >>> 24) > 0xB0) {
                Vector3f a = pose().last().pose().transformPosition(new Vector3f(Math.min(x0, x1), Math.min(y0, y1), 0)), b = pose().last().pose().transformPosition(new Vector3f(Math.max(x0, x1), Math.max(y0, y1), 0));
                boxes.add(new Box(a.x, a.y, b.x, b.y, n++));
            }
            super.fill(t, x0, y0, x1, y1, z, colour);
        }

        @Override
        public void enableScissor(int x0, int y0, int x1, int y1) {
            int[] o = clips.peek(), c = {x0, y0, x1, y1};
            if (o != null) c = new int[] {Math.max(o[0], x0), Math.max(o[1], y0), Math.min(o[2], x1), Math.min(o[3], y1)};
            clips.push(c);
            super.enableScissor(x0, y0, x1, y1);
        }

        @Override
        public void disableScissor() {
            if (!clips.isEmpty()) clips.pop();
            super.disableScissor();
        }
    }

    private final List<Page> pages;
    private final BiConsumer<Minecraft, String> shot;
    private final int[][] views;                           // window width, height, GUI scale; the first is crawled
    final Map<String, String> found = new TreeMap<>();
    int opened, pressed, pictures;
    private int view, page, button = -1, wait, buttons;
    private String now = "", snap;
    private int hold;
    private boolean fresh = true;
    boolean done;

    DevUi(List<Page> pages, int[][] views, BiConsumer<Minecraft, String> shot) {
        this.pages = pages;
        this.views = views;
        this.shot = shot;
    }

    /** one step each client tick */
    void tick(Minecraft mc) {
        if (done) return;
        if (hold > 0) { if (--hold == 0) { shot.accept(mc, snap); snap = null; } return; }
        if (wait > 0) { wait--; if (wait == 0) look(mc); return; }
        if (page >= pages.size()) {
            page = 0; button = -1; view++; fresh = true;
            if (view >= views.length) { done = true; mc.setScreen(null); return; }
        }
        if (fresh) {
            fresh = false;
            int[] v = views[view];
            org.lwjgl.glfw.GLFW.glfwSetWindowSize(mc.getWindow().getWindow(), v[0], v[1]);
            mc.options.guiScale().set(v[2]);
            mc.resizeDisplay();
            wait = 0;
            return;
        }
        Page p = pages.get(page);
        try {
            mc.setScreen(p.open.get());
            if (p.after != null) p.after.run();
            opened++;
            now = p.name;
            if (button >= 0) {
                var all = buttons(mc.screen);
                if (button < all.size()) {
                    AbstractWidget b = all.get(button);
                    now = p.name + " > " + b.getMessage().getString().replace("\n", " ");
                    if (b.active && b.visible) {
                        if (b instanceof AbstractButton x) x.onPress();
                        else b.mouseClicked(b.getX() + b.getWidth() / 2.0, b.getY() + b.getHeight() / 2.0, 0);
                        pressed++;
                    }
                }
            }
        } catch (Throwable e) {
            found.putIfAbsent(now + ": " + e, "");
            Octocraft.LOGGER.error("DEVTEST uisweep {}", now, e);
            mc.setScreen(null);
        }
        wait = button < 0 ? 5 : 3;
    }

    private static List<AbstractWidget> buttons(Screen s) {
        List<AbstractWidget> out = new ArrayList<>();
        if (s != null) for (var c : s.children())
            if (c instanceof AbstractWidget w && !(c instanceof net.minecraft.client.gui.components.EditBox) && !(c instanceof net.minecraft.client.gui.components.AbstractSliderButton)) out.add(w);
        return out;
    }

    private void look(Minecraft mc) {
        Page p = pages.get(page);
        int[] v = views[view];
        String at = v[0] + "x" + v[1] + "/" + v[2];
        int before = found.size();
        if (mc.screen != null) {
            try {
                int W = mc.getWindow().getGuiScaledWidth(), H = mc.getWindow().getGuiScaledHeight();
                Spy g = new Spy(mc, mc.renderBuffers().bufferSource(), W, H);
                mc.screen.render(g, -200, -200, 0);
                g.flush();
                check(mc, g, W, H, at);
            } catch (Throwable e) {
                found.putIfAbsent(now + ": drawing " + e, at);
                Octocraft.LOGGER.error("DEVTEST uisweep drawing {}", now, e);
            }
        }
        if (button < 0) {
            buttons = view == 0 && !p.name.equals("title") ? Math.min(60, buttons(mc.screen).size()) : 0;
            snap = "oc_sweep_" + p.name + "_" + view;
        } else if (found.size() > before && pictures < 160) {
            pictures++;
            snap = "oc_sweepx_" + now.replaceAll("[^A-Za-z0-9]+", "_");
        }
        if (snap != null) hold = 3;                          // the screen as the game draws it, not as drawn twice here
        button++;
        if (button >= buttons) { button = -1; page++; }
    }

    private void bad(String what, String at) { found.putIfAbsent(now + ": " + what, at); }

    /** does this text begin on a panel and end beyond its edge? */
    private static boolean past(Spy g, Text t) {
        Box on = null;
        for (Box b : g.boxes) if (b.at < t.at && b.x1 - b.x0 >= 60 && b.y1 - b.y0 >= 40 && b.x0 <= t.x0 && b.x1 > t.x0 + 2 && b.y0 <= t.y0 && b.y1 >= t.y1) on = b;
        return on != null && t.x1 > on.x1 + 1;
    }

    private void check(Minecraft mc, Spy g, int W, int H, String at) {
        boolean map = mc.screen.getClass().getSimpleName().contains("Map");
        List<Text> seen = new ArrayList<>();
        for (Text t : g.texts) {
            if (t.y1 <= t.clip[1] + 1 || t.y0 >= t.clip[3] - 1 || t.x1 <= t.clip[0] || t.x0 >= t.clip[2]) continue;
            boolean hidden = false;
            for (Box b : g.boxes) if (b.at > t.at && b.x0 <= t.x0 + 2 && b.x1 >= t.x1 - 2 && b.y0 <= t.y0 + 1 && b.y1 >= t.y1 - 1) { hidden = true; break; }
            if (!hidden) seen.add(t);
        }
        boolean tree = mc.screen instanceof TechScreen;                     // scrolls sideways under its frame
        for (Text t : seen) {
            if (tree && t.clip[2] < W - 2 && t.x0 < t.clip[2]) continue;
            if (!map && (t.x0 < -1 || t.x1 > W + 1 || t.y0 < -1 || t.y1 > H + 1)) bad("leaves the window: \"" + t.s + "\"", at);
            else if (!map && past(g, t)) bad("runs out of its panel: \"" + t.s + "\"", at);
            else if (!map && (t.x1 > t.clip[2] + 1 || t.x0 < t.clip[0] - 1)) bad("cut off: \"" + t.s + "\"", at);
        }
        for (int i = 0; i < seen.size(); i++) for (int j = i + 1; j < seen.size(); j++) {
            Text a = seen.get(i), b = seen.get(j);
            if (a.s.equals(b.s) || Math.abs(a.z - b.z) >= 100) continue;
            float x0 = Math.max(a.x0, b.x0), x1 = Math.min(a.x1, b.x1), y0 = Math.max(a.y0, b.y0), y1 = Math.min(a.y1, b.y1);
            if (x1 - x0 < 2 || y1 - y0 < 2.5) continue;
            boolean covered = false;
            for (Box q : g.boxes) if (q.at > Math.min(a.at, b.at) && q.at < Math.max(a.at, b.at) && q.x0 <= x0 + 1 && q.x1 >= x1 - 1 && q.y0 <= y0 + 1 && q.y1 >= y1 - 1) { covered = true; break; }
            if (!covered) bad("\"" + a.s + "\" over \"" + b.s + "\"", at);
        }
        List<AbstractWidget> ws = new ArrayList<>();
        for (var c : mc.screen.children()) if (c instanceof AbstractWidget w && w.visible) ws.add(w);
        for (AbstractWidget w : ws) {
            String m = w.getMessage().getString();
            if (w.getX() < 0 || w.getY() < 0 || w.getX() + w.getWidth() > W || w.getY() + w.getHeight() > H) bad("widget leaves the window: \"" + m + "\"", at);
            if (w instanceof AbstractButton && mc.font.width(w.getMessage()) * 0.7f > w.getWidth() - 2
                    && ClientState.snapshot.nations.values().stream().noneMatch(n -> m.contains(n.name))) bad("label wider than its button: \"" + m + "\" " + mc.font.width(w.getMessage()) + " in " + w.getWidth(), at);
        }
        for (int i = 0; i < ws.size(); i++) for (int j = i + 1; j < ws.size(); j++) {
            AbstractWidget a = ws.get(i), b = ws.get(j);
            int dx = Math.min(a.getRight(), b.getRight()) - Math.max(a.getX(), b.getX()), dy = Math.min(a.getBottom(), b.getBottom()) - Math.max(a.getY(), b.getY());
            if (dx > 2 && dy > 2) bad("widgets cover each other: \"" + a.getMessage().getString() + "\" and \"" + b.getMessage().getString() + "\"", at);
        }
    }
}
