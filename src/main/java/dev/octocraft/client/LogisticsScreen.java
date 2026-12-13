package dev.octocraft.client;

import dev.octocraft.logistics.LogisticsService;
import dev.octocraft.network.OctoNetwork;
import dev.octocraft.town.Defs;
import dev.octocraft.town.PlacedBuilding;
import dev.octocraft.town.TownState;
import dev.octocraft.world.Freight;
import dev.octocraft.world.Nation;
import dev.octocraft.world.SupplyLine;
import dev.octocraft.world.TownRecord;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * The nation's logistics: standing supply lines (keep a town stocked with an item, or send so much a day),
 * a form for new ones, and per town its fleets and the automatic request for building supplies.
 */
public class LogisticsScreen extends Screen implements StrategicUi {
    private static final int W = 460, GOLD = 0xFFE0C060, TEXT = 0xFFD8D8D8, DIM = 0xFF9A9A9A, GREEN = 0xFF7FD07F;
    private static final int ROW = 14, TROW = 20;

    // the new-line form survives reopening
    @Nullable private static UUID from, to;
    @Nullable private static String item;
    private static boolean keep = true;
    private static String carrier = "auto", amountText = "500";

    private final Screen parent;
    private EditBox amount;
    private int seenVersion, ticks, lineRows, townRows;

    public LogisticsScreen(Screen parent) {
        super(Component.translatable("ui.octocraft.logistics"));
        this.parent = parent;
    }

    @Override
    public boolean isPauseScreen() { return false; }

    private List<TownRecord> myTowns() {
        List<TownRecord> out = new ArrayList<>();
        Nation n = ClientState.myNation();
        if (n == null) return out;
        for (TownRecord t : ClientTowns.towns()) if (n.id.equals(t.nation())) out.add(t);
        out.sort(Comparator.comparing(TownRecord::name));
        return out;
    }

    /** own towns, then the towns of nations we may trade with (a trade line delivers into their stock) */
    private List<TownRecord> destinations() {
        List<TownRecord> out = new ArrayList<>(myTowns());
        Nation n = ClientState.myNation();
        if (n == null) return out;
        List<TownRecord> foreign = new ArrayList<>();
        for (TownRecord t : ClientTowns.towns())
            if (t.nation() != null && !n.id.equals(t.nation()) && ClientState.snapshot.trades(n.id, t.nation())) foreign.add(t);
        foreign.sort(Comparator.comparing(TownRecord::name));
        out.addAll(foreign);
        return out;
    }

    private List<SupplyLine> myLines() {
        Nation n = ClientState.myNation();
        List<SupplyLine> out = new ArrayList<>();
        if (n != null) for (SupplyLine l : ClientState.snapshot.supplyLines) if (l.nation.equals(n.id)) out.add(l);
        return out;
    }

    private static boolean foreign(UUID town) {
        Nation n = ClientState.myNation();
        return town != null && n != null && ClientTowns.town(town).map(t -> !n.id.equals(t.nation())).orElse(false);
    }

    private static String townName(UUID id) {
        return id == null ? "-" : ClientTowns.town(id).map(TownRecord::name).orElse("?");
    }

    private static String itemName(String key) {
        return key == null ? "-" : TownState.item(key).getDescription().getString();
    }

    /** the source town's stock, most first */
    private static List<String> items(@Nullable UUID town) {
        TownState st = town == null ? null : ClientTowns.state(town);
        List<String> out = new ArrayList<>();
        if (st == null) return out;
        st.stockpile.entrySet().stream().sorted(Map.Entry.<String, Integer>comparingByValue().reversed()).forEach(e -> out.add(e.getKey()));
        return out;
    }

    private static <T> T next(List<T> list, @Nullable T cur) {
        if (list.isEmpty()) return null;
        int i = list.indexOf(cur);
        return list.get((i + 1) % list.size());
    }

    private int left() { return (width - W) / 2; }

    private int heightPx() { return 28 + 12 + Math.max(1, lineRows) * ROW + 12 + 58 + 14 + Math.max(1, townRows) * TROW + 30; }

    private int top() { return Math.max(4, (height - heightPx()) / 2); }

    @Override
    protected void init() {
        seenVersion = ClientState.version;
        List<TownRecord> towns = myTowns();
        List<SupplyLine> lines = myLines();
        int budget = height - 8 - (28 + 12 + 12 + 58 + 14 + 30);         // rows that fit on screen
        townRows = Math.min(towns.size(), Math.max(1, budget / 3 / TROW));
        lineRows = Math.min(lines.size(), Math.max(1, (budget - townRows * TROW) / ROW));
        int x = left(), y = top();
        if (from == null || towns.stream().noneMatch(t -> t.id().equals(from))) from = towns.isEmpty() ? null : towns.get(0).id();
        List<TownRecord> dests = destinations();
        if (to == null || dests.stream().noneMatch(t -> t.id().equals(to)) || to.equals(from))
            to = dests.stream().map(TownRecord::id).filter(id -> !id.equals(from)).findFirst().orElse(null);
        List<String> stock = items(from);
        if (item == null || !stock.contains(item)) item = stock.isEmpty() ? null : stock.get(0);

        // supply lines: remove buttons
        int ry = y + 40;
        for (int i = 0; i < lineRows; i++, ry += ROW) {
            SupplyLine l = lines.get(i);
            addRenderableWidget(dev.octocraft.client.Theme.button(Component.literal("×"), b -> send(LogisticsService.Op.REMOVE_LINE, "", "", "", l.id, 0))
                    .bounds(x + W - 18, ry - 1, 12, 12).build());
        }
        // new line form
        int fy = y + 40 + Math.max(1, lineRows) * ROW + 14;
        List<UUID> ids = towns.stream().map(TownRecord::id).toList();
        addRenderableWidget(dev.octocraft.client.Theme.button(Component.literal("From: " + townName(from)), b -> {
            from = next(ids, from);
            item = null;
            rebuildWidgets();
        }).bounds(x + 8, fy, 140, 18).build());
        List<UUID> destIds = dests.stream().map(TownRecord::id).toList();
        addRenderableWidget(dev.octocraft.client.Theme.button(Component.literal("To: " + townName(to) + (foreign(to) ? " (trade)" : "")), b -> {
            to = next(destIds, to);
            if (to != null && to.equals(from)) to = next(destIds, to);
            rebuildWidgets();
        }).bounds(x + 152, fy, 140, 18).build());
        addRenderableWidget(dev.octocraft.client.Theme.button(Component.literal(keep ? "Keep stocked at" : "Send per day"), b -> {
            keep = !keep;
            rebuildWidgets();
        }).bounds(x + 296, fy, 100, 18).build());
        amount = new EditBox(font, x + 400, fy, 52, 18, Component.literal("amount"));
        amount.setValue(amountText);
        amount.setFilter(s -> s.matches("\\d{0,7}"));
        amount.setResponder(s -> amountText = s);
        addRenderableWidget(amount);
        int fy2 = fy + 22;
        addRenderableWidget(dev.octocraft.client.Theme.button(Component.literal("Item: " + (item == null ? "nothing in stock" : itemName(item))), b -> {
            item = next(items(from), item);
            rebuildWidgets();
        }).bounds(x + 8, fy2, 200, 18).build());
        List<String> carriers = new ArrayList<>(List.of("auto"));
        Defs.CARRIERS.client().entrySet().stream().sorted(Comparator.comparingInt(e -> e.getValue().order())).forEach(e -> carriers.add(e.getKey()));
        Defs.Carrier cc = Defs.CARRIERS.client().get(carrier);
        addRenderableWidget(dev.octocraft.client.Theme.button(Component.literal("By: " + (cc == null ? "fastest available" : cc.name())), b -> {
            carrier = next(carriers, carrier);
            rebuildWidgets();
        }).bounds(x + 212, fy2, 160, 18).build());
        Button add = dev.octocraft.client.Theme.button(Component.translatable("ui.octocraft.logistics.add"), b -> {
            int n;
            try { n = Integer.parseInt(amountText); } catch (NumberFormatException e) { return; }
            send(LogisticsService.Op.ADD_LINE, from.toString(), to.toString(), item + "|" + carrier, n, keep ? 1 : 0);
        }).bounds(x + 376, fy2, 76, 18).build();
        add.active = from != null && to != null && item != null && !from.equals(to);
        addRenderableWidget(add);

        // towns: auto-supply toggles
        int ty = fy2 + 22 + 16;
        for (int i = 0; i < townRows; i++, ty += TROW) {
            TownRecord t = towns.get(i);
            TownState st = ClientTowns.state(t.id());
            boolean on = st == null || st.autoSupply;
            addRenderableWidget(dev.octocraft.client.Theme.button(Component.literal(on ? "Auto-supply: on" : "Auto-supply: off"), b -> {
                TownState cur = ClientTowns.state(t.id());
                boolean now = cur == null || cur.autoSupply;
                send(LogisticsService.Op.SET_AUTO, t.id().toString(), "", "", 0, now ? 0 : 1);
                if (cur != null) cur.autoSupply = !now;                     // show it at once; the server's sync confirms
                b.setMessage(Component.literal(now ? "Auto-supply: off" : "Auto-supply: on"));
            }).bounds(x + W - 106, ty, 98, 18).build());
            addRenderableWidget(dev.octocraft.client.Theme.button(Component.literal("Drive"), b -> minecraft.setScreen(
                    new dev.octocraft.client.rail.VehicleScreens.DriveScreen(this, t.id()))).bounds(x + W - 156, ty, 46, 18).build());
        }
        addRenderableWidget(dev.octocraft.client.Theme.button(Component.translatable("gui.back"), b -> onClose())
                .bounds(x + W / 2 - 40, y + heightPx() - 24, 80, 18).build());
    }

    private static void send(LogisticsService.Op op, String a, String b, String c, int amount, int flag) {
        PacketDistributor.sendToServer(new OctoNetwork.LogisticsRequest(op.ordinal(), a, b, c, amount, flag));
    }

    @Override
    public void tick() {
        if (seenVersion != ClientState.version) {
            amountText = amount.getValue();
            rebuildWidgets();
        }
    }

    /** "Wagons 1/4 · Trucks 6/6" for a town: free / total of each carrier it has a terminal for */
    private static String fleets(TownRecord t) {
        TownState st = ClientTowns.state(t.id());
        if (st == null) return "";
        StringBuilder sb = new StringBuilder();
        Defs.CARRIERS.client().entrySet().stream().sorted(Comparator.comparingInt(e -> e.getValue().order())).forEach(e -> {
            Defs.Carrier c = e.getValue();
            int total = 0;
            for (PlacedBuilding b : st.buildings) if (b.complete && b.type.equals(c.terminal())) total += c.fleet();
            if (total == 0) return;
            int out = 0;
            for (Freight f : ClientState.snapshot.freight) if (f.from.equals(t.id()) && f.carrier.equals(e.getKey())) out += f.vehicles;
            sb.append(sb.length() == 0 ? "" : " · ").append(c.name()).append("s ").append(total - out).append('/').append(total);
        });
        return sb.length() == 0 ? "no depot, motor pool, station or port" : sb.toString();
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        renderBackground(g, mouseX, mouseY, partialTick);
        int x = left(), y = top(), h = heightPx();
        dev.octocraft.client.Theme.panel(g, x, y, x + W, y + h);
        g.renderOutline(x, y, W, h, 0xFF6B5A3A);
        g.drawString(font, title, x + 8, y + 7, GOLD);
        if (ClientState.myNation() == null) {
            g.drawString(font, Component.translatable("ui.octocraft.no_nation"), x + 8, y + 22, TEXT);
            for (var w : renderables) w.render(g, mouseX, mouseY, partialTick);
            return;
        }
        g.drawString(font, Component.translatable("ui.octocraft.logistics.hint"), x + 8, y + 18, DIM);
        g.drawString(font, Component.translatable("ui.octocraft.logistics.lines"), x + 8, y + 30, GOLD);
        List<SupplyLine> lines = myLines();
        int ry = y + 40;
        if (lines.isEmpty()) g.drawString(font, Component.translatable("ui.octocraft.logistics.no_lines"), x + 12, ry + 1, DIM);
        for (int i = 0; i < Math.min(lineRows, lines.size()); i++, ry += ROW) {   // lines can change before the next rebuild
            SupplyLine l = lines.get(i);
            Defs.Carrier c = Defs.CARRIERS.client().get(l.carrier);
            String what = townName(l.from) + " → " + townName(l.to) + ": " + itemName(l.item) + ", "
                    + (l.keep ? "keep " + l.amount : l.amount + "/day") + (c == null ? "" : " by " + c.name().toLowerCase());
            g.drawString(font, font.plainSubstrByWidth(what, 250), x + 12, ry + 1, TEXT);
            g.drawString(font, font.plainSubstrByWidth(l.status, W - 290), x + 268, ry + 1,
                    l.status.startsWith("Sent") || l.status.equals("Stocked") ? GREEN : DIM);
        }
        if (lines.size() > lineRows) g.drawString(font, "+" + (lines.size() - lineRows) + " more", x + 12, ry + 1, DIM);
        int fy = y + 40 + Math.max(1, lineRows) * ROW + 2;
        g.drawString(font, Component.translatable("ui.octocraft.logistics.new"), x + 8, fy, GOLD);
        int ty = fy + 12 + 44 + 4;
        g.drawString(font, Component.translatable("ui.octocraft.logistics.towns"), x + 8, ty, GOLD);
        ty += 12;
        List<TownRecord> towns = myTowns();
        for (int i = 0; i < Math.min(townRows, towns.size()); i++, ty += TROW) {
            TownRecord t = towns.get(i);
            g.drawString(font, t.name(), x + 12, ty + 5, TEXT);
            g.drawString(font, font.plainSubstrByWidth(fleets(t), W - 280), x + 110, ty + 5, DIM);
        }
        for (var w : renderables) w.render(g, mouseX, mouseY, partialTick);
    }

    @Override
    public void onClose() {
        minecraft.setScreen(parent);
    }
}
