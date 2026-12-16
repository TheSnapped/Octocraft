package dev.octocraft.client;

import dev.octocraft.client.ui.ContextMenu;
import dev.octocraft.client.ui.DoubleClick;
import dev.octocraft.client.ui.FilterSortBar;
import dev.octocraft.client.ui.Tips;
import dev.octocraft.client.ui.UiOverlay;
import dev.octocraft.network.OctoNetwork;
import dev.octocraft.world.Nation;
import dev.octocraft.world.SettlementService;
import dev.octocraft.world.SettlementTier;
import dev.octocraft.world.SettlerConvoy;
import dev.octocraft.world.TownRecord;
import dev.octocraft.world.WorldSnapshot;
import dev.octocraft.world.law.LawService;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * The nation's towns: capital, settlements, settlers on the road. Leaders move the capital here. The list can be
 * narrowed by size, sorted and searched; a right click (or the ▾ at the end of a row) offers everything that can
 * be done with a town, a double click opens it in the town view.
 */
public class TownsScreen extends Screen implements StrategicUi {
    private static final int MAX_W = 520, ROW = 20, MAX_CONVOYS = 4;
    private static final int GOLD = Theme.BRASS, TEXT = Theme.PAPER, DIM = Theme.DIM, GREEN = Theme.GREEN;

    private final Screen parent;
    private int seenVersion, seenTowns, ticks, W = MAX_W, H = 300;
    private final Scroller scroll = new Scroller(this::rebuildWidgets);
    final FilterSortBar<TownRecord> bar = new FilterSortBar<TownRecord>("towns", this::rebuildWidgets)
            .filter("All towns", t -> true)
            .filter("Settlements", t -> t.tier() == SettlementTier.SETTLEMENT)
            .filter("Towns", t -> t.tier() == SettlementTier.TOWN)
            .filter("Cities and up", t -> t.tier().ordinal() >= SettlementTier.CITY.ordinal())
            .filter("Short of people", t -> {
                var st = ClientTowns.state(t.id());
                return st != null && st.stats != null && st.population < st.stats.housing / 2;
            }, "Towns living in less than half of their housing")
            .sort("Capital first", Comparator.comparing((TownRecord t) -> !isCapital(t)).thenComparing(TownRecord::name))
            .sort("Name", Comparator.comparing(TownRecord::name, String.CASE_INSENSITIVE_ORDER))
            .sort("Most people", Comparator.comparingInt((TownRecord t) -> -population(t)).thenComparing(TownRecord::name))
            .sort("Largest level", Comparator.comparingInt((TownRecord t) -> -t.tier().ordinal()).thenComparing(TownRecord::name))
            .sort("Nearest", Comparator.comparingDouble(TownsScreen::distance))
            .search(TownRecord::name)
            .counting(this::myTowns);

    public TownsScreen(Screen parent) {
        super(Component.translatable("ui.octocraft.towns"));
        this.parent = parent;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    private static boolean isCapital(TownRecord t) {
        Nation n = ClientState.myNation();
        return n != null && t.id().equals(n.capital);
    }

    private static int population(TownRecord t) {
        var st = ClientTowns.state(t.id());
        return st == null ? 0 : st.population;
    }

    private static double distance(TownRecord t) {
        var p = net.minecraft.client.Minecraft.getInstance().player;
        return p == null ? 0 : Math.sqrt(t.centre().distSqr(p.blockPosition()));
    }

    List<TownRecord> myTowns() {
        List<TownRecord> out = new ArrayList<>();
        var me = minecraft.player.getUUID();
        for (TownRecord t : ClientTowns.towns()) if (ClientTowns.ownsTown(me, t)) out.add(t);
        return out;
    }

    /** the rows shown: filtered, searched and sorted */
    List<TownRecord> shownTowns() { return bar.apply(myTowns()); }

    private List<SettlerConvoy> myConvoys() {
        Nation n = ClientState.myNation();
        List<SettlerConvoy> out = new ArrayList<>();
        if (n != null) for (SettlerConvoy v : ClientState.snapshot.convoys) if (v.nation().equals(n.id)) out.add(v);
        return out;
    }

    private int left() { return (width - W) / 2; }

    private int top() { return Math.max(4, (height - H) / 2); }

    private int convoysH(List<SettlerConvoy> convoys) {
        return convoys.isEmpty() ? 0 : 16 + Math.min(convoys.size(), MAX_CONVOYS) * 12;
    }

    /** the list's top and bottom on screen */
    private int listTop() { return top() + 80; }

    private int listBottom() { return top() + H - 30 - convoysH(myConvoys()); }

    @Override
    protected void init() {
        seenVersion = ClientState.version;
        seenTowns = ClientTowns.towns().hashCode();
        W = Theme.fit(width, MAX_W);
        List<TownRecord> towns = shownTowns();
        int want = 80 + Math.max(3, towns.size()) * ROW + convoysH(myConvoys()) + 34;
        H = Math.max(180, Math.min(height - 8, want));
        Nation n = ClientState.myNation();
        int x = left(), y = top();
        if (n != null) {
            bar.layout(x + Theme.PAD, y + 46, W - 2 * Theme.PAD).forEach(this::addRenderableWidget);
            bar.refocus(this);
        }
        scroll.place(x + 4, listTop(), x + W - 4, listBottom());
        scroll.content(towns.size() * ROW);
        boolean leader = n != null && ClientState.may(dev.octocraft.world.Council.Power.TOWNS);
        for (int i = 0; i < towns.size() && n != null; i++) {
            TownRecord t = towns.get(i);
            int ry = scroll.y(i * ROW) + 1;
            addRenderableWidget(scroll.clip(Theme.button(Component.literal("▾"), b -> menu(t, b.getX(), b.getY() + b.getHeight()))
                    .bounds(x + W - 24, ry, 14, 18).tooltip(Tooltip.create(Component.literal("Everything you can do with " + t.name()
                            + " (or right-click the row)"))).build()));
            if (!leader) continue;
            addRenderableWidget(scroll.clip(Theme.button(Component.literal("Settlers"),
                    x2 -> minecraft.setScreen(new SendSettlersScreen(this, t.id()))).bounds(x + W - 186, ry, 60, 18).build()))
                    .setTooltip(Tooltip.create(Component.literal("Send settlers from " + t.name() + " to found a new settlement")));
            if (t.id().equals(n.capital)) continue;
            Button b = addRenderableWidget(scroll.clip(Theme.button(Component.translatable("ui.octocraft.towns.make_capital"),
                    x2 -> send(SettlementService.Op.MOVE_CAPITAL, t.id().toString())).bounds(x + W - 122, ry, 94, 18).build()));
            String why = capitalBlocker(n);
            b.active = why == null;
            b.setTooltip(Tooltip.create(Component.translatable("ui.octocraft.towns.make_capital_tip",
                    (int) SettlementService.MOVE_CAPITAL_PP, SettlementService.MOVE_CAPITAL_DAYS)
                    .append(why == null ? "" : "\n" + why)));
        }
        if (n != null && leader && n.capitalMove != null) {
            addRenderableWidget(Theme.button(Component.translatable("ui.octocraft.towns.cancel_move"),
                    b -> send(SettlementService.Op.CANCEL_MOVE, "")).bounds(x + W - 108, y + 28, 100, 16).build());
        }
        // the bottom row: Back at the left, the other screens after it, Disband at the right; narrower on a small screen
        int by = y + H - 24;
        TownRecord withBonded = towns.stream().filter(t -> MoveBondedScreen.bonded(t.id()) > 0).findFirst().orElse(null);
        boolean bondedBtn = n != null && leader && withBonded != null && towns.size() > 1 && dev.octocraft.world.Bondage.holdsSlaves(n);
        int rowWant = 60 + 80 + 84 + (bondedBtn ? 84 : 0) + (leader ? 110 : 0), gaps = Theme.GAP * (2 + (bondedBtn ? 1 : 0) + (leader ? 1 : 0));
        double k = Math.min(1, (W - 2 * Theme.PAD - gaps) / (double) rowWant);
        int bx = x + Theme.PAD;
        int wBack = (int) (60 * k), wBott = (int) (80 * k), wLed = (int) (84 * k), wBond = (int) (84 * k), wDis = (int) (110 * k);
        addRenderableWidget(Theme.button(Component.translatable("gui.back"), b -> onClose()).bounds(bx, by, wBack, 18).build());
        bx += wBack + Theme.GAP;
        addRenderableWidget(Theme.button(Component.literal("Bottlenecks"), b -> minecraft.setScreen(new BottleneckScreen(this)))
                .bounds(bx, by, wBott, 18)
                .tooltip(Tooltip.create(Component.literal("What each town is short of, and what holds its production back"))).build());
        bx += wBott + Theme.GAP;
        addRenderableWidget(Theme.button(Component.literal("Stock ledger"), b -> minecraft.setScreen(new StockLedgerScreen(this, null)))
                .bounds(bx, by, wLed, 18)
                .tooltip(Tooltip.create(Component.literal("Every good you can make: how much there is, how much to keep and when to stop making it"))).build());
        bx += wLed + Theme.GAP;
        if (bondedBtn)
            addRenderableWidget(Theme.button(Component.literal("Move bonded"),       // the slavery law (world/BondedTrade)
                    b -> minecraft.setScreen(new MoveBondedScreen(this, withBonded.id()))).bounds(bx, by, wBond, 18)
                    .tooltip(Tooltip.create(Component.literal("Move bonded workers from one of your towns to another"))).build());
        if (leader)
            addRenderableWidget(Theme.button(Component.translatable("ui.octocraft.nation.disband"),
                    b -> confirm(Component.translatable("ui.octocraft.nation.disband_confirm", n.name),
                            Component.translatable("ui.octocraft.nation.disband_detail"),
                            () -> send(SettlementService.Op.DISBAND_NATION, "")))
                    .bounds(x + W - Theme.PAD - wDis, by, wDis, 18).build());
    }

    /** why the capital can't move now, or null */
    @Nullable
    private static String capitalBlocker(Nation n) {
        if (!ClientState.may(dev.octocraft.world.Council.Power.TOWNS)) return "Only the nation's leader can move the capital.";
        if (n.capitalMove != null) return "The capital is already moving.";
        if (n.politicalPower < SettlementService.MOVE_CAPITAL_PP)
            return "Needs " + (int) SettlementService.MOVE_CAPITAL_PP + " political power (you have " + (int) n.politicalPower + ").";
        return null;
    }

    /** the town's menu: open it, its settlers, the capital, the map, logistics, disband */
    void menu(TownRecord t, double mx, double my) {
        Nation n = ClientState.myNation();
        if (n == null) return;
        boolean leader = ClientState.may(dev.octocraft.world.Council.Power.TOWNS);
        String notLeader = "Only the nation's leader can do this.";
        ContextMenu m = ContextMenu.titled(t.name() + " · " + t.tier().displayName())
                .item("Open in the town view", "Plan its buildings, jobs and stock (double-click the row does the same)",
                        () -> OctocraftClient.openTownView(minecraft, t.id()))
                .item("Show on the world map", () -> {
                    dev.octocraft.client.worldmap.WorldMapScreen.focus(t.centre().getX(), t.centre().getZ(), 4);
                    dev.octocraft.client.worldmap.WorldMapScreen.pinTown(t.id());
                    minecraft.setScreen(new dev.octocraft.client.worldmap.WorldMapScreen(this));
                })
                .item("Stock ledger…", "Every good: what there is, how much to keep and when to stop making it",
                        () -> minecraft.setScreen(new StockLedgerScreen(this, t.id())))
                .item("Supply lines and fleets…", () -> minecraft.setScreen(new LogisticsScreen(this)));
        MapMenus.travelEntry(m, t);
        m.separator()
                .item("Send settlers…", leader, leader ? "Found a new settlement with people from " + t.name() : notLeader,
                        () -> minecraft.setScreen(new SendSettlersScreen(this, t.id())));
        int bondedHere = MoveBondedScreen.bonded(t.id());
        if (bondedHere > 0 && dev.octocraft.world.Bondage.holdsSlaves(n))
            m.item("Move bonded workers…", leader, leader ? bondedHere + " bonded workers here: move some to another of your towns" : notLeader,
                    () -> minecraft.setScreen(new MoveBondedScreen(this, t.id())));
        if (!t.id().equals(n.capital)) {
            String why = capitalBlocker(n);
            m.item("Make capital (" + (int) SettlementService.MOVE_CAPITAL_PP + " PP)", why == null,
                    why == null ? "Move the government here: takes " + SettlementService.MOVE_CAPITAL_DAYS + " days" : why,
                    () -> send(SettlementService.Op.MOVE_CAPITAL, t.id().toString()));
        }
        m.separator().item("Disband…", leader, leader ? "Asks first: the town and its land are gone for good" : notLeader,
                () -> confirm(Component.translatable("ui.octocraft.towns.disband_confirm", t.name()),
                        Component.translatable("ui.octocraft.towns.disband_detail"),
                        () -> send(SettlementService.Op.DISBAND_TOWN, t.id().toString())));
        m.openAt(mx, my);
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

    /** a point on shown row {@code i}, clear of its buttons (tests), or null when it's scrolled out */
    @Nullable
    double[] rowPoint(int i) {
        double y = scroll.y(i * ROW) + ROW / 2.0;
        return scroll.over(left() + 20, y) ? new double[]{left() + 20, y} : null;
    }

    /** the town in the row under the mouse (left of the row's buttons), or null */
    @Nullable
    private TownRecord rowAt(double mx, double my) {
        if (!scroll.over(mx, my) || mx >= left() + W - 190 || mx < left() + 4) return null;
        List<TownRecord> towns = shownTowns();
        int i = (int) ((my - scroll.y(0)) / ROW);
        return i >= 0 && i < towns.size() ? towns.get(i) : null;
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        renderBackground(g, mouseX, mouseY, partialTick);
        Nation n = ClientState.myNation();
        WorldSnapshot s = ClientState.snapshot;
        List<TownRecord> all = myTowns(), towns = shownTowns();
        List<SettlerConvoy> convoys = myConvoys();
        long now = minecraft.level != null ? minecraft.level.getGameTime() : s.gameTime;
        int x = left(), y = top();
        Theme.panel(g, x, y, x + W, y + H);
        g.drawString(font, title, x + Theme.PAD, y + 7, GOLD);
        if (n == null) {
            g.drawString(font, Component.translatable("ui.octocraft.no_nation"), x + Theme.PAD, y + 22, TEXT);
            for (var w : renderables) w.render(g, mouseX, mouseY, partialTick);
            return;
        }
        String hint = "Right-click a town for more · double-click opens it";
        if (font.width(title) + font.width(hint) + 30 < W) g.drawString(font, hint, x + W - Theme.PAD - font.width(hint), y + 7, DIM, false);
        // capital line
        TownRecord cap = all.stream().filter(t -> t.id().equals(n.capital)).findFirst().orElse(null);
        g.drawString(font, cap != null ? Component.translatable("ui.octocraft.towns.capital", cap.name())
                : Component.translatable("ui.octocraft.towns.no_capital"), x + Theme.PAD, y + 20, cap != null ? TEXT : Theme.RED);
        Component second;
        int secondColour = DIM;
        if (n.capitalMove != null) {
            String to = all.stream().filter(t -> t.id().equals(n.capitalMove.town())).map(TownRecord::name).findFirst().orElse("?");
            double days = Math.max(0, (n.capitalMove.readyAt() - now) / (double) LawService.DAY);
            second = Component.translatable("ui.octocraft.towns.moving", to, String.format("%.1f", days));
            secondColour = GOLD;
        } else second = Component.translatable(cap == null ? "ui.octocraft.towns.no_capital_hint" : "ui.octocraft.towns.found_hint");
        int lw = W - 2 * Theme.PAD - (n.capitalMove != null && ClientState.may(dev.octocraft.world.Council.Power.TOWNS) ? 110 : 0);
        var lines = font.split(second, lw);
        if (lines.size() > 1) Theme.line(g, font, second, lw, x + Theme.PAD, y + 33, secondColour, false);       // one line: the filters stand below it
        else g.drawString(font, second, x + Theme.PAD, y + 33, secondColour, false);

        // column heads
        int hy = y + 67;
        g.drawString(font, "Town (" + bar.count(towns.size(), all.size()) + ")", x + 12, hy, DIM, false);
        Tips.text(g, font, "Level", x + 150, hy, DIM, mouseX, mouseY, "Settlement, town, city, metropolis: develop a town in the town view (DEVELOP) to claim more land and unlock buildings");
        Tips.text(g, font, "People", x + 230, hy, DIM, mouseX, mouseY, "People living in the town / housing for them. Towns grow when happy and housed");
        Tips.text(g, font, "Distance", x + 282, hy, DIM, mouseX, mouseY, "Straight-line distance from where you stand, in blocks");

        // towns (scrolled)
        TownRecord hovered = UiOverlay.covers(mouseX, mouseY) ? null : rowAt(mouseX, mouseY);
        var me = minecraft.player;
        scroll.scissor(g);
        if (towns.isEmpty())
            g.drawString(font, all.isEmpty() ? Component.translatable("ui.octocraft.towns.none") : Component.literal("No town matches."),
                    x + 12, scroll.y(0) + 6, DIM);
        for (int i = 0; i < towns.size(); i++) {
            TownRecord t = towns.get(i);
            int ry = scroll.y(i * ROW);
            if (ry + ROW < scroll.top || ry > scroll.bottom) continue;
            if (i % 2 == 1) g.fill(x + 4, ry, x + W - 10, ry + ROW, 0x14FFFFFF);
            if (t == hovered) g.fill(x + 4, ry, x + W - 190, ry + ROW, 0x30FFFFFF);
            boolean capital = t.id().equals(n.capital);
            Theme.line(g, font, (capital ? "★ " : "• ") + t.name(), 134, x + 12, ry + 6, capital ? GOLD : TEXT, true);
            var st = ClientTowns.state(t.id());
            g.drawString(font, t.tier().displayName(), x + 150, ry + 6, DIM);
            if (st != null) {
                String pop = st.population + (st.stats != null ? "/" + st.stats.housing : "");
                Theme.line(g, font, pop, 49, x + 230, ry + 6, st.stats != null && st.population >= st.stats.housing ? Theme.AMBER : TEXT, true);
                Tips.region(mouseX, mouseY, x + 230, ry, 49, ROW,
                        st.population + " people live here" + (st.stats != null ? ", housing for " + st.stats.housing
                                + (st.stats.happiness > 0 ? ", " + st.stats.happiness + "% happy" : "") : ""));
            }
            int dist = (int) Math.sqrt(t.centre().distSqr(me.blockPosition()));
            int bonded = MoveBondedScreen.bonded(t.id());
            if (bonded > 0) Tips.shadowed(g, font, bonded + " bonded", x + 282, ry + 6, 0xFFC8A060, mouseX, mouseY,
                    bonded + " bonded workers (the slavery law): " + dist + " m away");
            else Theme.line(g, font, dist < 10000 ? dist + " m" : String.format("%,d km", dist / 1000), W - 190 - 282, x + 282, ry + 6, DIM, false);
        }
        g.disableScissor();
        scroll.renderBar(g, mouseX, mouseY);

        // convoys
        if (!convoys.isEmpty()) {
            int ry = listBottom() + 4;
            Theme.heading(g, Component.translatable("ui.octocraft.towns.convoys").getString(), x + Theme.PAD, ry, x + W - Theme.PAD);
            ry += 13;
            for (int i = 0; i < Math.min(convoys.size(), MAX_CONVOYS); i++) {
                SettlerConvoy v = convoys.get(i);
                long left = Math.max(0, v.arrives() - now);
                if (v.bonded())                                            // bonded people bought or moved (world/BondedTrade)
                    g.drawString(font, Component.translatable(v.atSea(now) ? "ui.octocraft.towns.bonded_sea" : "ui.octocraft.towns.bonded",
                            v.name(), v.settlers(), SettlementService.duration(left)), x + 12, ry, 0xFFC8A060);
                else g.drawString(font, Component.translatable(v.atSea(now) ? "ui.octocraft.towns.convoy_sea" : "ui.octocraft.towns.convoy", v.name(), v.settlers(),
                        SettlementService.duration(left)), x + 12, ry, GREEN);
                ry += 12;
            }
            if (convoys.size() > MAX_CONVOYS) g.drawString(font, "+" + (convoys.size() - MAX_CONVOYS) + " more", x + W - 60, ry - 12, DIM);
        }
        for (var w : renderables) w.render(g, mouseX, mouseY, partialTick);
        if (hovered != null && Tips.pending() == null) {          // C18: the stock and today's ledger, no build menu needed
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
    public boolean mouseClicked(double mx, double my, int button) {
        if (button == 0 && scroll.clicked(mx, my)) return true;
        if (super.mouseClicked(mx, my, button)) return true;
        TownRecord t = rowAt(mx, my);
        if (t == null) return false;
        if (button == 1) {
            menu(t, mx, my);
            return true;
        }
        if (button == 0 && DoubleClick.check("town:" + t.id())) {
            OctocraftClient.openTownView(minecraft, t.id());
            return true;
        }
        return button == 0;
    }

    @Override
    public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
        if (scroll.dragged(my)) return true;
        return super.mouseDragged(mx, my, button, dx, dy);
    }

    @Override
    public boolean mouseReleased(double mx, double my, int button) {
        scroll.released();
        return super.mouseReleased(mx, my, button);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double sx, double sy) {
        if (scroll.scrolled(mx, my, sy)) return true;
        return super.mouseScrolled(mx, my, sx, sy);
    }

    @Override
    public void onClose() {
        minecraft.setScreen(parent);
    }
}
