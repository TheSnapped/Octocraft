package dev.octocraft.client.army;

import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.RenderType;
import org.joml.Matrix4f;

/** GUI shapes at sub-pixel positions: lines of any angle and width, rings, arrows, NATO symbols, counters */
public final class Draw {
    private Draw() {}

    public static void quad(GuiGraphics g, float x0, float y0, float x1, float y1, float x2, float y2, float x3, float y3, int argb) {
        // the GUI culls back faces: wind every quad the way fill() does
        float area = (x1 - x0) * (y2 - y0) - (x2 - x0) * (y1 - y0);
        if (area > 0) {                                    // fill() winds (x0,y0),(x0,y1),(x1,y1): negative here
            float tx = x1, ty = y1;
            x1 = x3; y1 = y3; x3 = tx; y3 = ty;
        }
        Matrix4f m = g.pose().last().pose();
        VertexConsumer vc = g.bufferSource().getBuffer(RenderType.gui());
        vc.addVertex(m, x0, y0, 0).setColor(argb);
        vc.addVertex(m, x1, y1, 0).setColor(argb);
        vc.addVertex(m, x2, y2, 0).setColor(argb);
        vc.addVertex(m, x3, y3, 0).setColor(argb);
    }

    public static void rect(GuiGraphics g, float x0, float y0, float x1, float y1, int argb) {
        quad(g, x0, y0, x0, y1, x1, y1, x1, y0, argb);
    }

    public static void line(GuiGraphics g, float x0, float y0, float x1, float y1, float w, int argb) {
        float dx = x1 - x0, dy = y1 - y0, l = (float) Math.sqrt(dx * dx + dy * dy);
        if (l < 1e-3f) return;
        float nx = -dy / l * w / 2, ny = dx / l * w / 2;
        quad(g, x0 + nx, y0 + ny, x0 - nx, y0 - ny, x1 - nx, y1 - ny, x1 + nx, y1 + ny, argb);
    }

    public static void dashed(GuiGraphics g, float x0, float y0, float x1, float y1, float w, float dash, int argb) {
        float dx = x1 - x0, dy = y1 - y0, l = (float) Math.sqrt(dx * dx + dy * dy);
        for (float s = 0; s < l; s += dash * 2) {
            float e = Math.min(l, s + dash);
            line(g, x0 + dx * s / l, y0 + dy * s / l, x0 + dx * e / l, y0 + dy * e / l, w, argb);
        }
    }

    public static void ring(GuiGraphics g, float cx, float cy, float rx, float ry, float w, int argb) {
        int n = 20;
        for (int i = 0; i < n; i++) {
            double a = i * Math.PI * 2 / n, b = (i + 1) * Math.PI * 2 / n;
            line(g, cx + (float) Math.cos(a) * rx, cy + (float) Math.sin(a) * ry, cx + (float) Math.cos(b) * rx, cy + (float) Math.sin(b) * ry, w, argb);
        }
    }

    public static void disc(GuiGraphics g, float cx, float cy, float r, int argb) {
        int n = 14;
        for (int i = 0; i < n; i++) {
            double a = i * Math.PI * 2 / n, b = (i + 1) * Math.PI * 2 / n;
            quad(g, cx, cy, cx, cy, cx + (float) Math.cos(b) * r, cy + (float) Math.sin(b) * r, cx + (float) Math.cos(a) * r, cy + (float) Math.sin(a) * r, argb);
        }
    }

    /** an arrow from a to b with a head */
    public static void arrow(GuiGraphics g, float x0, float y0, float x1, float y1, float w, int argb) {
        line(g, x0, y0, x1, y1, w, argb);
        float dx = x1 - x0, dy = y1 - y0, l = (float) Math.sqrt(dx * dx + dy * dy);
        if (l < 1) return;
        dx /= l; dy /= l;
        float hs = 4 + w * 2;
        float bx = x1 - dx * hs, by = y1 - dy * hs;
        quad(g, x1, y1, x1, y1, bx - dy * hs * 0.6f, by + dx * hs * 0.6f, bx + dy * hs * 0.6f, by - dx * hs * 0.6f, argb);
    }

    /**
     * a NATO unit symbol inside the box x, y, w, h: infantry (crossed), armour (oval), mechanised (both), motorised
     * (cross over wheels), cavalry/recon (one slash), artillery (dot), anti-tank (chevron), air defence (arc),
     * engineers (bridge), plus ships and air wings for the other maps
     */
    public static void symbol(GuiGraphics g, String s, float x, float y, float w, float h, int ink) {
        float lw = Math.max(1f, h / 9f);
        float cx = x + w / 2, cy = y + h / 2;
        switch (s) {
            case "infantry" -> { line(g, x, y, x + w, y + h, lw, ink); line(g, x, y + h, x + w, y, lw, ink); }
            case "armour" -> ring(g, cx, cy, w * 0.34f, h * 0.3f, lw, ink);
            case "mech" -> { line(g, x, y, x + w, y + h, lw, ink); line(g, x, y + h, x + w, y, lw, ink); ring(g, cx, cy, w * 0.34f, h * 0.3f, lw, ink); }
            case "motor" -> {
                line(g, x, y, x + w, y + h, lw, ink); line(g, x, y + h, x + w, y, lw, ink);
                line(g, cx, y, cx, y + h, lw, ink);
            }
            case "cavalry", "recon" -> line(g, x, y + h, x + w, y, lw, ink);
            case "artillery" -> disc(g, cx, cy, h * 0.22f, ink);
            case "at" -> { line(g, x, y + h, cx, y, lw, ink); line(g, cx, y, x + w, y + h, lw, ink); }
            case "aa" -> {
                int n = 10;
                for (int i = 0; i < n; i++) {
                    double a = Math.PI + i * Math.PI / n, b = Math.PI + (i + 1) * Math.PI / n;
                    line(g, cx + (float) Math.cos(a) * w * 0.35f, y + h - 1 + (float) Math.sin(a) * h * 0.6f,
                            cx + (float) Math.cos(b) * w * 0.35f, y + h - 1 + (float) Math.sin(b) * h * 0.6f, lw, ink);
                }
            }
            case "engineer" -> {
                line(g, x + w * 0.2f, cy - h * 0.15f, x + w * 0.8f, cy - h * 0.15f, lw, ink);
                line(g, x + w * 0.2f, cy - h * 0.15f, x + w * 0.2f, cy + h * 0.25f, lw, ink);
                line(g, cx, cy - h * 0.15f, cx, cy + h * 0.25f, lw, ink);
                line(g, x + w * 0.8f, cy - h * 0.15f, x + w * 0.8f, cy + h * 0.25f, lw, ink);
            }
            case "fighter", "bomber", "recon_air" -> {                // an aeroplane from above: wings, body, tail
                line(g, x + w * 0.15f, cy - h * 0.08f, x + w * 0.85f, cy - h * 0.08f, lw * 1.3f, ink);
                line(g, cx, y + h * 0.15f, cx, y + h * 0.88f, lw, ink);
                line(g, cx - w * 0.12f, y + h * 0.82f, cx + w * 0.12f, y + h * 0.82f, lw, ink);
                if (s.equals("bomber")) { disc(g, x + w * 0.32f, cy - h * 0.08f, h * 0.12f, ink); disc(g, x + w * 0.68f, cy - h * 0.08f, h * 0.12f, ink); }
                if (s.equals("recon_air")) ring(g, cx, cy - h * 0.08f, h * 0.24f, h * 0.24f, lw * 0.8f, ink);
            }
            // ships: a hull, with a mark for the kind
            default -> {
                if (s.startsWith("ship_")) {
                    float hy = cy + h * 0.15f;
                    quad(g, x + w * 0.1f, hy, x + w * 0.25f, hy + h * 0.2f, x + w * 0.75f, hy + h * 0.2f, x + w * 0.9f, hy, ink);
                    switch (s) {
                        case "ship_ironclad" -> {                       // two turrets and a funnel
                            rect(g, x + w * 0.25f, hy - h * 0.15f, x + w * 0.35f, hy, ink);
                            rect(g, x + w * 0.65f, hy - h * 0.15f, x + w * 0.75f, hy, ink);
                            rect(g, cx - 0.8f, hy - h * 0.3f, cx + 0.8f, hy, ink);
                        }
                        case "ship_battleship", "ship_dreadnought" -> {  // big guns fore and aft, two funnels
                            for (float q : s.equals("ship_dreadnought") ? new float[] {0.2f, 0.34f, 0.5f, 0.66f, 0.8f} : new float[] {0.25f, 0.75f})
                                rect(g, x + w * (q - 0.045f), hy - h * 0.15f, x + w * (q + 0.045f), hy, ink);
                            rect(g, x + w * 0.42f - 0.8f, hy - h * 0.34f, x + w * 0.42f + 0.8f, hy, ink);
                            rect(g, x + w * 0.58f - 0.8f, hy - h * 0.34f, x + w * 0.58f + 0.8f, hy, ink);
                        }
                        case "ship_destroyer", "ship_torpedo_cruiser" -> {      // a row of funnels
                            int k = s.equals("ship_destroyer") ? 4 : 2;
                            for (int i = 0; i < k; i++) {
                                float q = x + w * (0.5f + (i - (k - 1) / 2f) * 0.1f);
                                rect(g, q - 0.7f, hy - h * 0.25f, q + 0.7f, hy, ink);
                            }
                        }
                        case "ship_submarine" -> {                       // the little tower and the periscope
                            rect(g, cx - w * 0.06f, hy - h * 0.14f, cx + w * 0.06f, hy, ink);
                            line(g, cx, hy - h * 0.36f, cx, hy, lw, ink);
                        }
                        case "ship_steel_steamer", "ship_troopship" -> {      // upper works and funnels
                            boolean liner = s.equals("ship_troopship");
                            rect(g, x + w * 0.3f, hy - h * 0.12f, x + w * 0.7f, hy, ink);
                            for (int i = 0; i < (liner ? 4 : 1); i++) {
                                float q = x + w * (liner ? 0.35f + 0.1f * i : 0.5f);
                                rect(g, q - 0.8f, hy - h * 0.34f, q + 0.8f, hy, ink);
                            }
                        }
                        case "ship_monitor" -> {                        // one round turret on a flat raft
                            Draw.disc(g, cx, hy - h * 0.08f, h * 0.12f, ink);
                        }
                        case "ship_frigate", "ship_steam_corvette" -> {                        // three masts, a funnel, one gun deck
                            for (int i = 0; i < 3; i++) {
                                float mx = x + w * (0.3f + 0.2f * i);
                                line(g, mx, hy - h * 0.38f, mx, hy, lw, ink);
                            }
                            rect(g, cx + w * 0.08f, hy - h * 0.2f, cx + w * 0.08f + 1.6f, hy, ink);
                        }
                        default -> {                                    // masts: three on a man-of-war or clipper, two and a funnel on a steamer
                            int masts = s.equals("ship_steam_clipper") ? 2 : 3;
                            for (int i = 0; i < masts; i++) {
                                float mx = x + w * (0.3f + 0.4f * i / (float) (masts - 1));
                                line(g, mx, hy - h * 0.45f, mx, hy, lw, ink);
                            }
                            if (s.equals("ship_steam_clipper")) rect(g, cx - 0.8f, hy - h * 0.25f, cx + 0.8f, hy, ink);
                            if (s.equals("ship_man_of_war")) line(g, x + w * 0.2f, hy + h * 0.1f, x + w * 0.8f, hy + h * 0.1f, lw, ink);
                        }
                    }
                } else { line(g, x, y, x + w, y + h, lw, ink); line(g, x, y + h, x + w, y, lw, ink); }
            }
        }
    }

    /**
     * a division counter centred at cx, cy: a frame in the relation's colour, the nation's colour down the left,
     * the NATO symbol with the size mark above, organisation (green) and strength (amber) bars below
     */
    public static void counter(GuiGraphics g, float cx, float cy, float scale, String symbol, String size, int nation, int frame,
                               float org, float equipment, boolean selected, boolean battle, String status) {
        float w = 26 * scale, h = 17 * scale;
        float x = cx - w / 2, y = cy - h / 2;
        if (selected) rect(g, x - 2, y - 2, x + w + 2, y + h + 7 * scale + 2, 0xFFFFE060);
        rect(g, x - 1, y - 1, x + w + 1, y + h + 1, frame);
        rect(g, x, y, x + w, y + h, 0xFFE8E4D8);
        rect(g, x, y, x + 4 * scale, y + h, 0xFF000000 | nation);
        float sx = x + 6 * scale, sw = w - 8 * scale, sy = y + 4.5f * scale, sh = h - 6.5f * scale;
        rect(g, sx - 0.5f, sy - 0.5f, sx + sw + 0.5f, sy + sh + 0.5f, 0xFF202020);
        rect(g, sx + 0.5f, sy + 0.5f, sx + sw - 0.5f, sy + sh - 0.5f, 0xFFE8E4D8);
        symbol(g, symbol, sx + 1.5f, sy + 1.5f, sw - 3, sh - 3, 0xFF202020);
        // size marks (XX: a division) over the symbol box
        if (!size.isEmpty()) {
            float mx = sx + sw / 2, my = y + 0.8f * scale, ms = 1.4f * scale;
            int n = size.length();
            for (int i = 0; i < n; i++) {
                float ox = mx + (i - (n - 1) / 2f) * 3.2f * scale;
                char c = size.charAt(i);
                if (c == 'X') { line(g, ox - ms, my, ox + ms, my + ms * 2, 0.8f * scale, 0xFF202020); line(g, ox - ms, my + ms * 2, ox + ms, my, 0.8f * scale, 0xFF202020); }
                else rect(g, ox - 0.4f * scale, my, ox + 0.4f * scale, my + ms * 2, 0xFF202020);
            }
        }
        // bars
        float by = y + h + 1;
        rect(g, x - 1, by, x + w + 1, by + 6 * scale, 0xE0101010);
        rect(g, x, by + 0.5f * scale, x + w * Math.max(0, Math.min(1, org)), by + 2.7f * scale, 0xFF4CC24C);
        rect(g, x, by + 3.2f * scale, x + w * Math.max(0, Math.min(1, equipment)), by + 5.4f * scale, 0xFFE0A030);
        // status marks
        if (battle) {
            float bx = x + w + 4 * scale, byy = y + 2;
            line(g, bx - 3 * scale, byy, bx + 3 * scale, byy + 6 * scale, 1.4f * scale, 0xFFE03020);
            line(g, bx + 3 * scale, byy, bx - 3 * scale, byy + 6 * scale, 1.4f * scale, 0xFFE03020);
        }
        switch (status) {
            case "DUG_IN" -> line(g, x - 2, y + h + 7 * scale + 1, x + w + 2, y + h + 7 * scale + 1, 1.5f * scale, 0xFF8B5A2B);
            case "ROUTED", "RETREATING" -> rect(g, x - 1, y - 1, x + w + 1, y, 0xFFFFD000);
            case "FIRING" -> disc(g, x + w + 3 * scale, y + h - 2, 1.8f * scale, 0xFFFF8000);
            default -> { }
        }
    }
}
