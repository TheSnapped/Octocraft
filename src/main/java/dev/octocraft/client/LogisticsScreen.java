package dev.octocraft.client;

import dev.octocraft.logistics.LogisticsService;
import dev.octocraft.logistics.Sites;
import dev.octocraft.network.OctoNetwork;
import dev.octocraft.town.BuildingTypes;
import dev.octocraft.town.Defs;
import dev.octocraft.town.PlacedBuilding;
import dev.octocraft.town.TownState;
import dev.octocraft.world.Freight;
import dev.octocraft.world.Nation;
import dev.octocraft.world.SupplyLine;
import dev.octocraft.world.TownRecord;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * The nation's logistics: standing supply lines (keep a town stocked with goods, or send so much a day), a form for
 * new ones (drop-down choices; a line may carry several kinds of goods and leave from a chosen depot, station or
 * port), and per town its fleets and the automatic request for building supplies. The lines and the towns scroll.
 */
public class LogisticsScreen extends Screen implements StrategicUi {
    private static final int W = 480, GOLD = 0xFFE0C060, TEXT = 0xFFD8D8D8, DIM = 0xFF9A9A9A, GREEN = 0xFF7FD07F;
    private static final int ROW = 14, TROW = 20, FORM_H = 12 + 22 * 3 + 14, MAX_H = 460;

    // the new-line form survives reopening
    @Nullable private static UUID from, to;
    @Nullable private static String item;
    private static boolean keep = true;
    private static String carrier = "auto", amountText = "500";
    private static int terminal = SupplyLine.ANY;
    /** goods added to the new line so far (item -> amount); empty: the line carries just the chosen item */
    private static final Map<String, Integer> cargo = new LinkedHashMap<>();

    private final Screen parent;
    private EditBox amount;
    private int seenVersion;
    private int linesH = ROW, townsH = TROW, panelH;
    private final Scroller linesScroll = new Scroller(this::rebuild), townsScroll = new Scroller(this::rebuild);

    public LogisticsScreen(Screen parent) {
        super(Component.translatable("ui.octocraft.logistics"));
        this.parent = parent;
    }

    @Override
    public boolean isPauseScreen() { return false; }

    private void rebuild() {
        if (amount != null) amountText = amount.getValue();
        rebuildWidgets();
    }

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

    private static String typeName(ResourceLocation type) {
        return BuildingTypes.get(type).map(e -> e.type().name()).orElse(type.getPath().replace('_', ' '));
    }

    /** the source town's stock, most first */
    private static List<String> items(@Nullable UUID town) {
        TownState st = town == null ? null : ClientTowns.state(town);
        List<String> out = new ArrayList<>();
        if (st == null) return out;
        st.stockpile.entrySet().stream().sorted(Map.Entry.<String, Integer>comparingByValue().reversed()).forEach(e -> out.add(e.getKey()));
        return out;
    }

    /** the town's own finished buildings some carrier leaves from (a remote depot keeps its own store: not one) */
    private static List<PlacedBuilding> terminals(@Nullable UUID town) {
        List<PlacedBuilding> out = new ArrayList<>();
        TownState st = town == null ? null : ClientTowns.state(town);
        TownRecord t = town == null ? null : ClientTowns.town(town).orElse(null);
        if (st == null) return out;
        for (PlacedBuilding b : st.buildings) {
            if (!b.complete) continue;
            if (Defs.CARRIERS.client().values().stream().noneMatch(c -> c.terminal().equals(b.type))) continue;
            if (t != null && Sites.kind(b) && Math.hypot(b.origin.getX() - t.centre().getX(), b.origin.getZ() - t.centre().getZ()) > Sites.REMOTE) continue;
            out.add(b);
        }
        return out;
    }

    private static String terminalName(@Nullable UUID town, int id) {
        if (id == SupplyLine.ANY) return "any";
        TownState st = town == null ? null : ClientTowns.state(town);
        PlacedBuilding b = st == null ? null : st.building(id).orElse(null);
        return b == null ? "gone" : typeName(b.type) + " at " + b.origin.getX() + ", " + b.origin.getZ();
    }

    private static List<String> carriers() {
        List<String> out = new ArrayList<>(List.of("auto"));
        Defs.CARRIERS.client().entrySet().stream().sorted(Comparator.comparingInt(e -> e.getValue().order())).forEach(e -> out.add(e.getKey()));
        return out;
    }

    private static String carrierName(String id) {
        Defs.Carrier c = Defs.CARRIERS.client().get(id);
        return c == null ? "fastest available" : c.name();
    }

    private static String autoName(int mode) {
        return switch (mode) {
            case TownState.AUTO_OFF -> "Auto-supply: off";
            case TownState.AUTO_ALLIES -> "Auto-supply: + allies";
            default -> "Auto-supply: domestic";
        };
    }

    private int left() { return (width - W) / 2; }

    private int top() { return Math.max(4, (height - panelH) / 2); }

    /** fits the panel to the screen: the lines and the towns share what the form leaves, each scrolling */
    private void layout(int lines, int towns) {
        int fixed = 40 + FORM_H + 4 + 14 + 30;
        int maxH = Math.min(MAX_H, height - 8);
        int avail = Math.max(ROW + TROW, maxH - fixed);
        int lw = Math.max(1, lines) * ROW, tw = Math.max(1, towns) * TROW;
        if (lw + tw <= avail) {
            linesH = lw;
            townsH = tw;
        } else {
            linesH = Math.max(ROW, Math.min(lw, Math.max(avail / 2, avail - tw)));
            townsH = Math.max(TROW, Math.min(tw, avail - linesH));
        }
        panelH = fixed + linesH + townsH;
    }

    @Override
    protected void init() {
        seenVersion = ClientState.version;
        List<TownRecord> towns = myTowns();
        List<SupplyLine> lines = myLines();
        layout(lines.size(), towns.size());
        int x = left(), y = top();
        if (from == null || towns.stream().noneMatch(t -> t.id().equals(from))) from = towns.isEmpty() ? null : towns.get(0).id();
        List<TownRecord> dests = destinations();
        if (to == null || dests.stream().noneMatch(t -> t.id().equals(to)) || to.equals(from))
            to = dests.stream().map(TownRecord::id).filter(id -> !id.equals(from)).findFirst().orElse(null);
        List<String> stock = items(from);
        if (item == null || !stock.contains(item)) item = stock.isEmpty() ? null : stock.get(0);
        if (terminal != SupplyLine.ANY && terminals(from).stream().noneMatch(b -> b.id == terminal)) terminal = SupplyLine.ANY;
        if (ClientState.myNation() == null) {
            addRenderableWidget(Theme.button(Component.translatable("gui.back"), b -> onClose()).bounds(x + W / 2 - 40, y + panelH - 24, 80, 18).build());
            return;
        }

        // supply lines (scrolled): remove buttons
        linesScroll.place(x + 4, y + 40, x + W - 4, y + 40 + linesH);
        linesScroll.content(Math.max(1, lines.size()) * ROW);
        for (int i = 0; i < lines.size(); i++) {
            SupplyLine l = lines.get(i);
            int ry = linesScroll.y(i * ROW);
            Button rm = Theme.button(Component.literal("×"), b -> send(LogisticsService.Op.REMOVE_LINE, "", "", "", l.id, 0))
                    .bounds(x + W - 28, ry, 12, 12).build();
            if (l.locked()) {                                   // a subject's tribute (C30): set by the overlord, ends with independence
                rm.active = false;
                rm.setTooltip(net.minecraft.client.gui.components.Tooltip.create(Component.literal(
                        "Tribute to your overlord: it can't be removed or changed. It ends with independence or release.")));
            }
            addRenderableWidget(linesScroll.clip(rm));
        }

        // new line form
        int fy = y + 40 + linesH + 4 + 12;
        List<TownRecord> mine = towns;
        addRenderableWidget(Dropdown.button(Component.literal("From: " + townName(from)),
                () -> mine.stream().map(t -> new Dropdown.Choice<>(t.id(), t.name())).toList(), from, id -> {
                    if (!id.equals(from)) { item = null; cargo.clear(); terminal = SupplyLine.ANY; }
                    from = id;
                    rebuild();
                }).bounds(x + 8, fy, 140, 18).build());
        addRenderableWidget(Dropdown.button(Component.literal("To: " + townName(to) + (foreign(to) ? " (trade)" : "")),
                () -> dests.stream().map(t -> new Dropdown.Choice<>(t.id(), t.name() + (foreign(t.id()) ? " (trade)" : ""), !t.id().equals(from))).toList(),
                to, id -> { to = id; rebuild(); }).bounds(x + 152, fy, 150, 18).build());
        addRenderableWidget(Dropdown.button(Component.literal(keep ? "Keep stocked at" : "Send per day"),
                () -> List.of(new Dropdown.Choice<>(true, "Keep stocked at"), new Dropdown.Choice<>(false, "Send per day")),
                keep, v -> { keep = v; rebuild(); }).bounds(x + 306, fy, 108, 18).build());
        amount = new EditBox(font, x + 418, fy, 54, 18, Component.literal("amount"));
        amount.setValue(amountText);
        amount.setFilter(s -> s.matches("\\d{0,7}"));
        amount.setResponder(s -> amountText = s);
        addRenderableWidget(amount);

        int fy2 = fy + 22;
        UUID src = from;
        addRenderableWidget(Dropdown.button(Component.literal("Item: " + (item == null ? "nothing in stock" : itemName(item))), () -> {
            TownState st = src == null ? null : ClientTowns.state(src);
            return items(src).stream().map(k -> new Dropdown.Choice<>(k, itemName(k) + " (" + (st == null ? 0 : st.stockpile.getOrDefault(k, 0)) + ")")).toList();
        }, item, k -> { item = k; rebuild(); }).bounds(x + 8, fy2, 220, 18).build());
        Button addItem = Theme.button(Component.literal("+ Add to cargo"), b -> {
            int n = parse(amountText);
            if (item == null || n <= 0) return;
            if (!cargo.containsKey(item) && cargo.size() >= LogisticsService.MAX_ITEMS) return;
            cargo.put(item, n);
            rebuild();
        }).bounds(x + 232, fy2, 100, 18).build();
        addItem.active = item != null && (cargo.containsKey(item) || cargo.size() < LogisticsService.MAX_ITEMS);
        addRenderableWidget(addItem);
        addRenderableWidget(Theme.button(Component.literal("Clear cargo"), b -> { cargo.clear(); rebuild(); })
                .bounds(x + 336, fy2, 80, 18).build()).active = !cargo.isEmpty();

        int fy3 = fy2 + 22;
        PlacedBuilding chosen = terminal == SupplyLine.ANY ? null
                : terminals(from).stream().filter(b -> b.id == terminal).findFirst().orElse(null);
        addRenderableWidget(Dropdown.button(Component.literal("By: " + carrierName(carrier)), () -> carriers().stream()
                .map(id -> new Dropdown.Choice<>(id, carrierName(id), id.equals("auto") || chosen == null
                        || Defs.CARRIERS.client().get(id).terminal().equals(chosen.type))).toList(),
                carrier, id -> { carrier = id; rebuild(); }).bounds(x + 8, fy3, 150, 18).build());
        addRenderableWidget(Dropdown.button(Component.literal("Leaves from: " + terminalName(from, terminal)), () -> {
            List<Dropdown.Choice<Integer>> out = new ArrayList<>();
            out.add(new Dropdown.Choice<>(SupplyLine.ANY, "any (the one with most vehicles in)"));
            Defs.Carrier cc = Defs.CARRIERS.client().get(carrier);
            for (PlacedBuilding b : terminals(src))
                out.add(new Dropdown.Choice<>(b.id, terminalName(src, b.id), cc == null || cc.terminal().equals(b.type)));
            return out;
        }, terminal, id -> { terminal = id; rebuild(); }).bounds(x + 162, fy3, 230, 18).build());
        Button add = Theme.button(Component.translatable("ui.octocraft.logistics.add"), b -> {
            int n = parse(amountText);
            String what;
            if (cargo.isEmpty()) {
                if (item == null || n <= 0) return;
                what = item;
            } else {
                StringBuilder sb = new StringBuilder();
                cargo.forEach((k, v) -> sb.append(sb.length() == 0 ? "" : ",").append(k).append('=').append(v));
                what = sb.toString();
            }
            send(LogisticsService.Op.ADD_LINE, from.toString(), to.toString(), what + "|" + carrier + "|" + terminal, Math.max(1, n), keep ? 1 : 0);
            cargo.clear();
        }).bounds(x + 396, fy3, 76, 18).build();
        add.active = from != null && to != null && !from.equals(to) && (!cargo.isEmpty() || item != null);
        addRenderableWidget(add);

        // towns (scrolled): driving and auto-supply
        int ty0 = fy3 + 22 + 14 + 14;
        townsScroll.place(x + 4, ty0, x + W - 4, ty0 + townsH);
        townsScroll.content(Math.max(1, towns.size()) * TROW);
        for (int i = 0; i < towns.size(); i++) {
            TownRecord t = towns.get(i);
            int ty = townsScroll.y(i * TROW);
            TownState st = ClientTowns.state(t.id());
            int mode = st == null ? TownState.AUTO_DOMESTIC : st.autoSupply;
            addRenderableWidget(townsScroll.clip(Dropdown.button(Component.literal(autoName(mode)), () -> List.of(
                    new Dropdown.Choice<>(TownState.AUTO_OFF, "Off"),
                    new Dropdown.Choice<>(TownState.AUTO_DOMESTIC, "Domestic: from our own towns"),
                    new Dropdown.Choice<>(TownState.AUTO_ALLIES, "Domestic + allies (and share with them)")), mode, m -> {
                send(LogisticsService.Op.SET_AUTO, t.id().toString(), "", "", 0, m);
                TownState cur = ClientTowns.state(t.id());
                if (cur != null) cur.autoSupply = m;                    // show it at once; the server's sync confirms
                rebuild();
            }).bounds(x + W - 150, ty, 132, 18).build()));
            addRenderableWidget(townsScroll.clip(Theme.button(Component.literal("Drive"), b -> minecraft.setScreen(
                    new dev.octocraft.client.rail.VehicleScreens.DriveScreen(this, t.id()))).bounds(x + W - 198, ty, 44, 18).build()));
        }
        addRenderableWidget(Theme.button(Component.translatable("gui.back"), b -> onClose())
                .bounds(x + W / 2 - 40, y + panelH - 24, 80, 18).build());
    }

    private static int parse(String s) {
        try { return Integer.parseInt(s); } catch (NumberFormatException e) { return 0; }
    }

    private static void send(LogisticsService.Op op, String a, String b, String c, int amount, int flag) {
        PacketDistributor.sendToServer(new OctoNetwork.LogisticsRequest(op.ordinal(), a, b, c, amount, flag));
    }

    @Override
    public void tick() {
        if (seenVersion != ClientState.version) rebuild();
    }

    /** "Wagons 1/4 · Trains 6/6" for a town: free / total of each carrier it has a terminal for */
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
            for (Freight f : ClientState.snapshot.freight) if (f.from.equals(t.id()) && f.carrier.equals(e.getKey())) out += f.running();
            sb.append(sb.length() == 0 ? "" : " · ").append(c.name()).append("s ").append(Math.max(0, total - out)).append('/').append(total);
        });
        return sb.length() == 0 ? "no depot, station or port" : sb.toString();
    }

    private static String describe(SupplyLine l) {
        StringBuilder what = new StringBuilder();
        int shown = 0;
        for (var e : l.items.entrySet()) {
            if (shown++ == 2) { what.append(" +").append(l.items.size() - 2); break; }
            what.append(what.length() == 0 ? "" : ", ").append(e.getValue()).append(' ').append(itemName(e.getKey()));
        }
        Defs.Carrier c = Defs.CARRIERS.client().get(l.carrier);
        return (l.locked() ? "Tribute: " : "") + townName(l.from) + " → " + townName(l.to) + ": " + (l.keep ? "keep " : "") + what + (l.keep ? "" : " /day")
                + (c == null ? "" : " by " + c.name().toLowerCase())
                + (l.terminal == SupplyLine.ANY ? "" : " from " + terminalName(l.from, l.terminal).replaceAll(" at .*", "").toLowerCase());
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        renderBackground(g, mouseX, mouseY, partialTick);
        int x = left(), y = top(), h = panelH;
        Theme.panel(g, x, y, x + W, y + h);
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
        linesScroll.scissor(g);
        if (lines.isEmpty()) g.drawString(font, Component.translatable("ui.octocraft.logistics.no_lines"), x + 12, linesScroll.y(0) + 1, DIM);
        for (int i = 0; i < lines.size(); i++) {                      // lines can change before the next rebuild
            SupplyLine l = lines.get(i);
            int ry = linesScroll.y(i * ROW);
            if (ry + ROW < linesScroll.top || ry > linesScroll.bottom) continue;
            String what = describe(l);
            g.drawString(font, font.plainSubstrByWidth(what, 270), x + 12, ry + 1, TEXT);
            g.drawString(font, font.plainSubstrByWidth(l.status, W - 320), x + 288, ry + 1,
                    l.status.startsWith("Sent") || l.status.equals("Stocked") ? GREEN : DIM);
        }
        g.disableScissor();
        linesScroll.renderBar(g, mouseX, mouseY);
        int fy = y + 40 + linesH + 4;
        g.drawString(font, Component.translatable("ui.octocraft.logistics.new"), x + 8, fy, GOLD);
        // the cargo put together so far
        int cy = fy + 12 + 22 * 3;
        String c;
        if (cargo.isEmpty()) c = "Cargo: just the item above (or add several with + Add to cargo)";
        else {
            StringBuilder sb = new StringBuilder("Cargo: ");
            cargo.forEach((k, v) -> sb.append(sb.length() > 7 ? ", " : "").append(v).append(' ').append(itemName(k)));
            c = sb.toString();
        }
        g.drawString(font, font.plainSubstrByWidth(c, W - 16), x + 8, cy + 2, cargo.isEmpty() ? DIM : TEXT);
        int ty = cy + 14;
        g.drawString(font, Component.translatable("ui.octocraft.logistics.towns"), x + 8, ty + 2, GOLD);
        List<TownRecord> towns = myTowns();
        townsScroll.scissor(g);
        for (int i = 0; i < towns.size(); i++) {
            TownRecord t = towns.get(i);
            int ry = townsScroll.y(i * TROW);
            if (ry + TROW < townsScroll.top || ry > townsScroll.bottom) continue;
            g.drawString(font, font.plainSubstrByWidth(t.name(), 96), x + 12, ry + 5, TEXT);
            g.drawString(font, font.plainSubstrByWidth(fleets(t), W - 320), x + 110, ry + 5, DIM);
        }
        g.disableScissor();
        townsScroll.renderBar(g, mouseX, mouseY);
        for (var w : renderables) w.render(g, mouseX, mouseY, partialTick);
        Dropdown.renderOpen(g, mouseX, mouseY);
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (Dropdown.clicked(mx, my)) return true;
        if (button == 0 && (linesScroll.clicked(mx, my) || townsScroll.clicked(mx, my))) return true;
        return super.mouseClicked(mx, my, button);
    }

    @Override
    public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
        if (linesScroll.dragged(my) || townsScroll.dragged(my)) return true;
        return super.mouseDragged(mx, my, button, dx, dy);
    }

    @Override
    public boolean mouseReleased(double mx, double my, int button) {
        linesScroll.released();
        townsScroll.released();
        return super.mouseReleased(mx, my, button);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double sx, double sy) {
        if (Dropdown.scrolled(mx, my, sy)) return true;
        if (linesScroll.scrolled(mx, my, sy) || townsScroll.scrolled(mx, my, sy)) return true;
        return super.mouseScrolled(mx, my, sx, sy);
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (Dropdown.keyPressed(key)) return true;
        return super.keyPressed(key, scan, mods);
    }

    @Override
    public void onClose() {
        Dropdown.close();
        minecraft.setScreen(parent);
    }

    @Override
    public void removed() {
        Dropdown.close();
        super.removed();
    }
}
