package dev.octocraft.client;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;

/**
 * A scrolled region of a screen (the Diplomacy screen's pattern, reusable): rows are laid out from {@link #y(int)}
 * (their unscrolled place minus the offset), drawn inside a scissor between {@link #top} and {@link #bottom}, and a
 * thin brass bar at {@link #barX} can be dragged. Widgets outside the view are hidden ({@link #clip}). The screen
 * forwards mouse wheel, click, drag and release, and rebuilds itself when {@link #onChange} runs.
 */
public final class Scroller {
    public static final int BAR = 5, STEP = 18;
    public int top, bottom, left, right, barX;
    private int offset, max;
    private boolean dragging;
    private final Runnable onChange;

    public Scroller(Runnable onChange) { this.onChange = onChange; }

    /** where the region is on screen this frame (left..right: where the wheel scrolls it) */
    public void place(int left, int top, int right, int bottom) {
        this.left = left;
        this.top = top;
        this.right = right;
        this.bottom = Math.max(top, bottom);
        this.barX = right - BAR - 2;
    }

    /** the content's full height: sets how far it scrolls (and clamps the offset) */
    public void content(int height) {
        max = Math.max(0, height - (bottom - top));
        offset = Math.max(0, Math.min(max, offset));
    }

    public int offset() { return offset; }

    public boolean scrolls() { return max > 0; }

    /** a row's screen y: its place in the content (from 0) less the offset */
    public int y(int contentY) { return top + contentY - offset; }

    /** is a row of height h at screen y wholly in view? */
    public boolean shows(int y, int h) { return y >= top && y + h <= bottom; }

    /** hides a widget scrolled out of the view (so it can't be clicked through the frame) */
    public <W extends AbstractWidget> W clip(W w) {
        w.visible = shows(w.getY(), w.getHeight());
        return w;
    }

    public void scissor(GuiGraphics g) { g.enableScissor(left, top, right, bottom); }

    private void set(int v) {
        v = Math.max(0, Math.min(max, v));
        if (v == offset) return;
        offset = v;
        onChange.run();
    }

    private int[] thumb() {
        int track = bottom - top;
        int h = Math.max(14, track * track / Math.max(1, track + max));
        return new int[] {top + (track - h) * offset / Math.max(1, max), h};
    }

    private void dragTo(double my) {
        int[] t = thumb();
        int track = bottom - top - t[1];
        if (track > 0) set((int) Math.round((my - top - t[1] / 2.0) * max / track));
    }

    public boolean over(double mx, double my) { return mx >= left && mx < right && my >= top && my < bottom; }

    public boolean scrolled(double mx, double my, double sy) {
        if (!over(mx, my) || max <= 0) return false;
        set(offset - (int) Math.signum(sy) * STEP);
        return true;
    }

    public boolean clicked(double mx, double my) {
        if (max <= 0 || my < top || my > bottom || mx < barX - 1 || mx >= barX + BAR + 1) return false;
        dragging = true;
        dragTo(my);
        return true;
    }

    public boolean dragged(double my) {
        if (!dragging) return false;
        dragTo(my);
        return true;
    }

    public void released() { dragging = false; }

    public void renderBar(GuiGraphics g, int mouseX, int mouseY) {
        if (max <= 0) return;
        int[] t = thumb();
        boolean hot = dragging || (mouseX >= barX - 1 && mouseX < barX + BAR + 1 && mouseY >= top && mouseY <= bottom);
        g.fill(barX, top, barX + BAR, bottom, 0xFF1E150F);
        g.fill(barX, t[0], barX + BAR, t[0] + t[1], hot ? Theme.BRASS : 0xFF6B5A3A);
        g.fill(barX + 1, t[0] + 1, barX + BAR - 1, t[0] + t[1] - 1, hot ? Theme.BRASS : 0xFFB8A57A);
    }
}
