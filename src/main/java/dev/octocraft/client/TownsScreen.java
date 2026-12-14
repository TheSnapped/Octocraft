package dev.octocraft.client;

import dev.octocraft.network.OctoNetwork;
import dev.octocraft.world.Nation;
import dev.octocraft.world.SettlementService;
import dev.octocraft.world.SettlerConvoy;
import dev.octocraft.world.TownRecord;
import dev.octocraft.world.WorldSnapshot;
import dev.octocraft.world.law.LawService;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

/** The nation's towns: capital, settlements, settlers on the road. Leaders move the capital here. */
public class TownsScreen extends Screen implements StrategicUi {
    private static final int W = 500, ROW = 22, MAX_ROWS = 8;
    private static final int GOLD = 0xFFE0C060, TEXT = 0xFFD8D8D8, DIM = 0xFF9A9A9A, GREEN = 0xFF7FD07F;

    private final Screen parent;
    private int seenVersion, seenTowns, ticks;

    public TownsScreen(Screen parent) {
        super(Component.translatable("ui.octocraft.towns"));
        this.parent = parent;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    private List<TownRecord> myTowns() {
        List<TownRecord> out = new ArrayList<>();
        var me = minecraft.player.getUUID();
        for (TownRecord t : ClientTowns.towns()) if (ClientTowns.ownsTown(me, t)) out.add(t);
        Nation n = ClientState.myNation();
        out.sort(Comparator.comparing((TownRecord t) -> n == null || !t.id().equals(n.capital)).thenComparing(TownRecord::name));
        return out;
    }

    private List<SettlerConvoy> myConvoys() {
        Nation n = ClientState.myNation();
        List<SettlerConvoy> out = new ArrayList<>();
        if (n != null) for (SettlerConvoy v : ClientState.snapshot.convoys) if (v.nation().equals(n.id)) out.add(v);
        return out;
    }

    private int height(List<TownRecord> towns, List<SettlerConvoy> convoys) {
        return 62 + Math.max(1, Math.min(towns.size(), MAX_ROWS)) * ROW + (convoys.isEmpty() ? 0 : 16 + convoys.size() * 12) + 30;
    }

    private int left() { return (width - W) / 2; }

    private int top(int h) { return Math.max(4, (height - h) / 2); }

    @Override
    protected void init() {
        seenVersion = ClientState.version;
        seenTowns = ClientTowns.towns().hashCode();
        Nation n = ClientState.myNation();
        List<TownRecord> towns = myTowns();
        int h = height(towns, myConvoys());
        int x = left(), y = top(h);
        if (n != null && ClientState.amLeader()) {
            int ry = y + 58;
            for (int i = 0; i < Math.min(towns.size(), MAX_ROWS); i++, ry += ROW) {
                TownRecord t = towns.get(i);
                addRenderableWidget(dev.octocraft.client.Theme.button(Component.translatable("ui.octocraft.towns.disband"),
                        x2 -> confirm(Component.translatable("ui.octocraft.towns.disband_confirm", t.name()),
                                Component.translatable("ui.octocraft.towns.disband_detail"),
                                () -> send(SettlementService.Op.DISBAND_TOWN, t.id().toString())))
                        .bounds(x + W - 170, ry, 58, 18).build());
                addRenderableWidget(dev.octocraft.client.Theme.button(Component.literal("Settlers"),
                        x2 -> minecraft.setScreen(new SendSettlersScreen(this, t.id()))).bounds(x + W - 232, ry, 58, 18).build())
                        .setTooltip(Tooltip.create(Component.literal("Send settlers from " + t.name() + " to found a new settlement")));
                if (t.id().equals(n.capital)) continue;
                Button b = addRenderableWidget(dev.octocraft.client.Theme.button(Component.translatable("ui.octocraft.towns.make_capital"),
                        x2 -> send(SettlementService.Op.MOVE_CAPITAL, t.id().toString())).bounds(x + W - 108, ry, 100, 18).build());
                b.active = n.capitalMove == null && n.politicalPower >= SettlementService.MOVE_CAPITAL_PP;
                b.setTooltip(Tooltip.create(Component.translatable("ui.octocraft.towns.make_capital_tip",
                        (int) SettlementService.MOVE_CAPITAL_PP, SettlementService.MOVE_CAPITAL_DAYS)));
            }
            if (n.capitalMove != null) {
                addRenderableWidget(dev.octocraft.client.Theme.button(Component.translatable("ui.octocraft.towns.cancel_move"),
                        b -> send(SettlementService.Op.CANCEL_MOVE, "")).bounds(x + W - 108, y + 30, 100, 18).build());
            }
        }
        if (n != null && ClientState.amLeader())
            addRenderableWidget(dev.octocraft.client.Theme.button(Component.translatable("ui.octocraft.nation.disband"),
                    b -> confirm(Component.translatable("ui.octocraft.nation.disband_confirm", n.name),
                            Component.translatable("ui.octocraft.nation.disband_detail"),
                            () -> send(SettlementService.Op.DISBAND_NATION, "")))
                    .bounds(x + W / 2 + 50, y + h - 24, 110, 18).build());
        TownRecord withBonded = towns.stream().filter(t -> MoveBondedScreen.bonded(t.id()) > 0).findFirst().orElse(null);
        if (n != null && ClientState.amLeader() && withBonded != null && towns.size() > 1 && dev.octocraft.world.Bondage.holdsSlaves(n))
            addRenderableWidget(dev.octocraft.client.Theme.button(Component.literal("Move bonded"),       // the slavery law (world/BondedTrade)
                    b -> minecraft.setScreen(new MoveBondedScreen(this, withBonded.id()))).bounds(x + W / 2 - 212, y + h - 24, 82, 18).build())
                    .setTooltip(Tooltip.create(Component.literal("Move bonded workers from one of your towns to another")));
        addRenderableWidget(dev.octocraft.client.Theme.button(Component.literal("Bottlenecks"), b -> minecraft.setScreen(new BottleneckScreen(this)))
                .bounds(x + W / 2 - 126, y + h - 24, 80, 18).build());
        addRenderableWidget(dev.octocraft.client.Theme.button(Component.translatable("gui.back"), b -> onClose())
                .bounds(x + W / 2 - 40, y + h - 24, 80, 18).build());
    }

    /** asks before something that can't be undone; back here either way */
    private void confirm(Component title, Component detail, Runnable yes) {
        minecraft.setScreen(new net.minecraft.client.gui.screens.ConfirmScreen(ok -> {
            if (ok) yes.run();
            minecraft.setScreen(this);
        }, title, detail));
    }

    private static void send(SettlementService.Op op, String town) {
        PacketDistributor.sendToServer(new OctoNetwork.TownOp(op.ordinal(), town));
    }

    @Override
    public void tick() {
        if (++ticks % 10 == 0 && (seenVersion != ClientState.version || seenTowns != ClientTowns.towns().hashCode())) rebuildWidgets();
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        renderBackground(g, mouseX, mouseY, partialTick);
        Nation n = ClientState.myNation();
        WorldSnapshot s = ClientState.snapshot;
        List<TownRecord> towns = myTowns();
        List<SettlerConvoy> convoys = myConvoys();
        long now = minecraft.level != null ? minecraft.level.getGameTime() : s.gameTime;
        int h = height(towns, convoys);
        int x = left(), y = top(h);
        dev.octocraft.client.Theme.panel(g, x, y, x + W, y + h);
        g.renderOutline(x, y, W, h, 0xFF6B5A3A);
        g.drawString(font, title, x + 8, y + 7, GOLD);
        if (n == null) {
            g.drawString(font, Component.translatable("ui.octocraft.no_nation"), x + 8, y + 22, TEXT);
            for (var w : renderables) w.render(g, mouseX, mouseY, partialTick);
            return;
        }
        // capital line
        TownRecord cap = towns.stream().filter(t -> t.id().equals(n.capital)).findFirst().orElse(null);
        g.drawString(font, cap != null ? Component.translatable("ui.octocraft.towns.capital", cap.name())
                : Component.translatable("ui.octocraft.towns.no_capital"), x + 8, y + 20, cap != null ? TEXT : 0xFFE08060);
        if (n.capitalMove != null) {
            String to = towns.stream().filter(t -> t.id().equals(n.capitalMove.town())).map(TownRecord::name).findFirst().orElse("?");
            double days = Math.max(0, (n.capitalMove.readyAt() - now) / (double) LawService.DAY);
            g.drawString(font, Component.translatable("ui.octocraft.towns.moving", to, String.format("%.1f", days)), x + 8, y + 32, GOLD);
        } else if (cap == null) {
            g.drawString(font, Component.translatable("ui.octocraft.towns.no_capital_hint"), x + 8, y + 32, DIM);
        } else {
            g.drawString(font, Component.translatable("ui.octocraft.towns.found_hint"), x + 8, y + 32, DIM);
        }
        g.drawString(font, Component.translatable("ui.octocraft.towns.header"), x + 8, y + 46, DIM);

        // towns
        int ry = y + 58;
        if (towns.isEmpty()) g.drawString(font, Component.translatable("ui.octocraft.towns.none"), x + 8, ry + 5, DIM);
        var me = minecraft.player;
        TownRecord hovered = null;
        for (int i = 0; i < Math.min(towns.size(), MAX_ROWS); i++, ry += ROW) {
            TownRecord t = towns.get(i);
            if (mouseX >= x + 4 && mouseX < x + W - 176 && mouseY >= ry && mouseY < ry + ROW) {
                hovered = t;
                g.fill(x + 4, ry + 1, x + W - 176, ry + ROW - 1, 0x30FFFFFF);
            }
            boolean capital = t.id().equals(n.capital);
            g.drawString(font, (capital ? "★ " : "• ") + t.name(), x + 8, ry + 5, capital ? GOLD : TEXT);
            var st = ClientTowns.state(t.id());
            int bonded = MoveBondedScreen.bonded(t.id());
            String info = t.tier().displayName() + (st != null ? " · " + st.population + " pop." : "");
            g.drawString(font, info, x + 140, ry + 5, DIM);
            int dist = (int) Math.sqrt(t.centre().distSqr(me.blockPosition()));
            if (bonded > 0) {                                          // in place of the distance, small to fit before the buttons
                g.pose().pushPose();
                g.pose().translate(x + 228, ry + 6, 0);
                g.pose().scale(0.75f, 0.75f, 1);
                g.drawString(font, bonded + " bonded", 0, 0, 0xFFC8A060);
                g.pose().popPose();
            } else g.drawString(font, dist + " m", x + 230, ry + 5, DIM);
        }
        if (towns.size() > MAX_ROWS) g.drawString(font, "+" + (towns.size() - MAX_ROWS), x + 8, ry, DIM);
        g.drawString(font, "Hover a town: its stock and today's production", x + W - 8 - font.width("Hover a town: its stock and today's production"), y + 7, DIM);

        // convoys
        if (!convoys.isEmpty()) {
            ry += 4;
            g.drawString(font, Component.translatable("ui.octocraft.towns.convoys"), x + 8, ry, GOLD);
            ry += 13;
            for (SettlerConvoy v : convoys) {
                long left = Math.max(0, v.arrives() - now);
                if (v.bonded())                                            // bonded people bought or moved (world/BondedTrade)
                    g.drawString(font, Component.translatable(v.atSea(now) ? "ui.octocraft.towns.bonded_sea" : "ui.octocraft.towns.bonded",
                            v.name(), v.settlers(), SettlementService.duration(left)), x + 12, ry, 0xFFC8A060);
                else g.drawString(font, Component.translatable(v.atSea(now) ? "ui.octocraft.towns.convoy_sea" : "ui.octocraft.towns.convoy", v.name(), v.settlers(),
                        SettlementService.duration(left)), x + 12, ry, GREEN);
                ry += 12;
            }
        }
        for (var w : renderables) w.render(g, mouseX, mouseY, partialTick);
        if (hovered != null) {                                  // C18: the stock and today's ledger, no build menu needed
            var st = ClientTowns.state(hovered.id());
            int ph = TownStockPanel.height(st);
            int px = Math.min(mouseX + 12, width - TownStockPanel.W - 2), py = Math.max(2, Math.min(mouseY - 10, height - ph - 2));
            g.pose().pushPose();
            g.pose().translate(0, 0, 400);
            TownStockPanel.draw(g, font, px, py, hovered, st);
            g.pose().popPose();
        }
    }

    @Override
    public void onClose() {
        minecraft.setScreen(parent);
    }
}
