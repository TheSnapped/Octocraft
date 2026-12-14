package dev.octocraft.client;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;

/**
 * On the train or the ship: a darkened view with the journey's progress. It can't be closed (Esc does nothing); the
 * only way out is to get off at the next stop (or, still at the platform, not to go). It closes on arrival.
 */
public class TravelProgressScreen extends Screen {
    private Button off;
    private int ticks;

    public TravelProgressScreen() {
        super(Component.literal("Travelling"));
    }

    @Override
    public boolean isPauseScreen() { return false; }

    @Override
    public boolean shouldCloseOnEsc() { return false; }

    @Override
    protected void init() {
        off = addRenderableWidget(Theme.button(Component.literal("Get off at the next stop"), b -> ClientTravel.getOff())
                .bounds(width / 2 - 90, height / 2 + 46, 180, 18).build());
        update();
    }

    @Override
    public void tick() {
        ticks++;
        update();
    }

    private void update() {
        CompoundTag t = ClientTravel.trip;
        if (t == null || off == null) return;
        boolean platform = ClientTravel.elapsed() < t.getInt("board");
        String next = t.getString("next");
        off.setMessage(Component.literal(platform ? "Step off: don't go" : next.isEmpty() ? "Non-stop to " + t.getString("to") : "Get off at " + next));
        off.active = !t.getBoolean("arriving") && (platform || !next.isEmpty());
        off.setTooltip(Tooltip.create(Component.literal(platform ? "Still at the platform: stay here, the fare is returned"
                : next.isEmpty() ? "No stop before " + t.getString("to") : "Leave the journey at the next station or port on the way")));
    }

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        g.fill(0, 0, width, height, 0xF0100C08);                    // the fade: the world is out of sight while travelling
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        renderBackground(g, mouseX, mouseY, partialTick);
        CompoundTag t = ClientTravel.trip;
        if (t == null) return;
        boolean sea = t.getString("mode").equals("SEA");
        int total = Math.max(1, t.getInt("total")), done = ClientTravel.elapsed();
        int cx = width / 2, cy = height / 2;
        String head = t.getBoolean("arriving") ? "Arriving at " + t.getString("to") + "…"
                : (sea ? "At sea" : t.getString("mode").equals("MIXED") ? "By rail and sea" : "On the train") + " to " + t.getString("to");
        g.drawCenteredString(font, head, cx, cy - 46, Theme.BRASS);
        g.drawCenteredString(font, "from " + t.getString("from") + (t.getString("dest").equals(t.getString("to")) ? "" : " (booked to " + t.getString("dest") + ")"),
                cx, cy - 32, Theme.DIM);
        int bw = Math.min(320, width - 40), bx = cx - bw / 2, by = cy - 10;
        g.fill(bx - 1, by - 1, bx + bw + 1, by + 9, Theme.EDGE);
        g.fill(bx, by, bx + bw, by + 8, 0xFF2A1F16);
        int fill = (int) (bw * Math.min(1.0, done / (double) total));
        g.fill(bx, by, bx + fill, by + 8, sea ? 0xFF3A78C0 : 0xFFC8A45A);
        // the train (or ship) itself, with a little smoke
        int vx = bx + fill;
        if (sea) {
            g.fill(vx - 10, by - 6, vx + 2, by - 2, 0xFF3A2B1E);         // hull
            g.fill(vx - 6, by - 11, vx - 3, by - 6, 0xFF202020);         // funnel
        } else {
            g.fill(vx - 12, by - 7, vx, by - 2, 0xFF202020);             // boiler
            g.fill(vx - 12, by - 11, vx - 8, by - 7, 0xFF202020);        // cab
            g.fill(vx - 3, by - 10, vx - 1, by - 7, 0xFF202020);         // chimney
        }
        int puff = (ticks / 4) % 3;
        g.fill(vx - 6 - puff * 3, by - 14 - puff * 2, vx - 4 - puff * 3, by - 12 - puff * 2, 0x90C0C0C0);
        int left = Math.max(0, total - done);
        String when = t.getBoolean("arriving") ? "The doors open…" : ClientTravel.time(left / 20.0) + " to go";
        g.drawCenteredString(font, when, cx, cy + 6, Theme.PAPER);
        String legs = t.getString("legs");
        if (legs.contains(",")) g.drawCenteredString(font, legs.replace("rail", "train").replace("sea", "ship").replace(",", " → "), cx, cy + 20, Theme.DIM);
        g.drawCenteredString(font, "You are safe while you travel; your body waits on the platform.", cx, cy + 32, Theme.DIM);
        for (var w : renderables) w.render(g, mouseX, mouseY, partialTick);
    }
}
