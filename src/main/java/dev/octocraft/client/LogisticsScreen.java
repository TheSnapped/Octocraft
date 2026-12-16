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
    private static final int MAX_W = 480, GOLD = Theme.BRASS, TEXT = Theme.PAPER, DIM = Theme.DIM, GREEN = Theme.GREEN;
    private int W = MAX_W;
    private static final int ROW = 14, TROW = 20, FORM_H = 12 + 22 * 4 + 14, MAX_H = 460;

    // the new-line form survives reopening
    @Nullable private static UUID from, to;
    @Nullable private static String item;
    private static boolean keep = true;
    private static String carrier = "auto", amountText = "500";
    private static int terminal = SupplyLine.ANY;
    /** goods added to the new line so far (item -> amount); empty: the line carries just the chosen item */
    private static final Map<String, Integer> cargo = new LinkedHashMap<>();

    /** what a load must hold before the vehicles set off: the form's choice, and that of the goods added so far */
    private static final Map<String, Integer> waits = new LinkedHashMap<>();
    private static boolean waiting;
    private static String waitText = "500";

    private final Screen parent;
    private EditBox amount, least;
    private int seenVersion;
    private int linesH = ROW, townsH = TROW, panelH;
    private final Scroller linesScroll = new Scroller(this::rebuild), townsScroll = new Scroller(this::rebuild);
    /** the supply lines shown: by kind or state, in an order, searched by what they carry and where */
    final dev.octocraft.client.ui.FilterSortBar<SupplyLine> bar = new dev.octocraft.client.ui.FilterSortBar<SupplyLine>("logistics.lines", this::rebuild)
            .filter("All lines", l -> true)
            .filter("Keep stocked", l -> l.keep, "Lines that top a town up to an amount")
            .filter("Per day", l -> !l.keep, "Lines that send so much a day")
            .filter("Trade", l -> foreign(l.to), "Lines into another nation's town")
            .filter("Tribute", SupplyLine::locked, "Tribute to an overlord: set by them")
            .filter("Not delivering", l -> !delivering(l), "Lines whose last report isn't a delivery")
            .sort("Oldest first", Comparator.comparingInt((SupplyLine l) -> l.id))
            .sort("From town", Comparator.comparing((SupplyLine l) -> townName(l.from)).thenComparing(l -> townName(l.to)))
            .sort("To town", Comparator.comparing((SupplyLine l) -> townName(l.to)).thenComparing(l -> townName(l.from)))
            .sort("Not delivering first", Comparator.comparing(LogisticsScreen::delivering).thenComparingInt(l -> l.id))
            .search(LogisticsScreen::describe);

    private static boolean delivering(SupplyLine l) { return l.status.startsWith("Sent") || l.status.equals("Stocked"); }

    /** the form's columns: fractions of the width inside the panel's margins, laid left to right */
    private int[] cols(int x, double... parts) {
        int inner = W - 16, gap = 4, at = x + 8;
        int[] out = new int[parts.length * 2];
        for (int i = 0; i < parts.length; i++) {
            int w = i == parts.length - 1 ? x + W - 8 - at : (int) Math.round((inner - gap * (parts.length - 1)) * parts[i]);
            out[i * 2] = at;
            out[i * 2 + 1] = w;
            at += w + gap;
        }
        return out;
    }

    public LogisticsScreen(Screen parent) {
        super(Component.translatable("ui.octocraft.logistics"));
        this.parent = parent;
    }

    @Override
    public boolean isPauseScreen() { return false; }

    private void rebuild() {
        if (amount != null) amountText = amount.getValue();
        if (least != null) waitText = least.getValue();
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

    /** an auto-supply choice: the mode, and the one town and depot it must come from (null: any of them) */
    record Auto(int mode, @Nullable UUID from, int terminal) {}

    private static Auto auto(@Nullable TownState st) {
        return st == null ? new Auto(TownState.AUTO_DOMESTIC, null, SupplyLine.ANY) : new Auto(st.autoSupply, st.autoFrom, st.autoFrom == null ? SupplyLine.ANY : st.autoTerminal);
    }

    private static String autoName(Auto a) {
        return a.from == null || a.mode == TownState.AUTO_OFF ? autoName(a.mode) : "Auto-supply: " + townName(a.from);
    }

    private static String autoTip(@Nullable TownState st) {
        String s = "Building supplies for its construction sites: none, from your own towns, from allies too (sharing with them), or only from the depot, station or port you pick";
        if (st == null || st.autoFrom == null || st.autoSupply == TownState.AUTO_OFF) return s;
        return "Only from " + townName(st.autoFrom) + ", " + (st.autoTerminal == SupplyLine.ANY ? "any depot, station or port" : terminalName(st.autoFrom, st.autoTerminal))
                + (st.autoNote.isEmpty() ? "" : "\nNot coming: " + st.autoNote) + "\n\n" + s;
    }

    /** everything a town's auto-supply can be set to: the modes, then each other town and its depots, stations and ports */
    private List<Dropdown.Choice<Auto>> autoChoices(TownRecord t) {
        List<Dropdown.Choice<Auto>> out = new ArrayList<>();
        out.add(new Dropdown.Choice<>(new Auto(TownState.AUTO_OFF, null, SupplyLine.ANY), "Off"));
        out.add(new Dropdown.Choice<>(new Auto(TownState.AUTO_DOMESTIC, null, SupplyLine.ANY), "Domestic: from our own towns"));
        out.add(new Dropdown.Choice<>(new Auto(TownState.AUTO_ALLIES, null, SupplyLine.ANY), "Domestic + allies (and share with them)"));
        for (TownRecord o : myTowns()) {
            if (o.id().equals(t.id())) continue;
            List<PlacedBuilding> yards = terminals(o.id());
            if (yards.isEmpty()) continue;
            out.add(new Dropdown.Choice<>(new Auto(TownState.AUTO_DOMESTIC, o.id(), SupplyLine.ANY), "Only from " + o.name() + ": any depot"));
            for (PlacedBuilding b : yards)
                out.add(new Dropdown.Choice<>(new Auto(TownState.AUTO_DOMESTIC, o.id(), b.id), "Only from " + o.name() + ": " + terminalName(o.id(), b.id)));
        }
        return out;
    }

    private void setAuto(TownRecord t, Auto a) {
        send(LogisticsService.Op.SET_AUTO, t.id().toString(), a.from == null ? "" : a.from.toString(), "", a.terminal, a.mode);
        TownState cur = ClientTowns.state(t.id());
        if (cur != null) {                                            // show it at once; the server's sync confirms
            cur.autoSupply = a.mode;
            cur.autoFrom = a.from;
            cur.autoTerminal = a.terminal;
            cur.autoNote = "";
        }
        rebuild();
    }

    private int left() { return (width - W) / 2; }

    private int top() { return Math.max(4, (height - panelH) / 2); }

    /** fits the panel to the screen: the lines and the towns share what the form leaves, each scrolling */
    private void layout(int lines, int towns) {
        int fixed = 62 + FORM_H + 4 + 14 + 30;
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
        W = Theme.fit(width, MAX_W);
        List<TownRecord> towns = myTowns();
        List<SupplyLine> lines = bar.apply(myLines());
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

        // supply lines (scrolled): the filter bar over them, a remove button and a menu each
        bar.layout(x + 8, y + 42, W - 16).forEach(this::addRenderableWidget);
        bar.refocus(this);
        linesScroll.place(x + 4, linesTop(), x + W - 4, linesTop() + linesH);
        linesScroll.content(Math.max(1, lines.size()) * ROW);
        for (int i = 0; i < lines.size(); i++) {
            SupplyLine l = lines.get(i);
            int ry = linesScroll.y(i * ROW);
            addRenderableWidget(linesScroll.clip(Theme.button(Component.literal("▾"), b -> lineMenu(l, b.getX(), b.getY() + b.getHeight()))
                    .bounds(x + W - 42, ry, 12, 12).tooltip(net.minecraft.client.gui.components.Tooltip.create(Component.literal(
                            "Copy it into the form, open its towns, remove it (or right-click the line)"))).build()));
            Button rm = Theme.button(Component.literal("×"), b -> send(LogisticsService.Op.REMOVE_LINE, "", "", "", l.id, 0))
                    .bounds(x + W - 28, ry, 12, 12).tooltip(net.minecraft.client.gui.components.Tooltip.create(Component.literal(
                            "Remove this supply line"))).build();
            if (l.locked()) {                                   // a subject's tribute (C30): set by the overlord, ends with independence
                rm.active = false;
                rm.setTooltip(net.minecraft.client.gui.components.Tooltip.create(Component.literal(
                        "Tribute to your overlord: it can't be removed or changed. It ends with independence or release.")));
            }
            addRenderableWidget(linesScroll.clip(rm));
        }

        // new line form
        int fy = linesTop() + linesH + 4 + 12;
        List<TownRecord> mine = towns;
        int[] r1 = cols(x, 0.30, 0.32, 0.25, 0.13), r2 = cols(x, 0.48, 0.28, 0.24), r3 = cols(x, 0.30, 0.50, 0.20);
        addRenderableWidget(Dropdown.button(Component.literal("From: " + townName(from)),
                () -> mine.stream().map(t -> new Dropdown.Choice<>(t.id(), t.name())).toList(), from, id -> {
                    if (!id.equals(from)) { item = null; cargo.clear(); waits.clear(); terminal = SupplyLine.ANY; }
                    from = id;
                    rebuild();
                }).bounds(r1[0], fy, r1[1], 18).build());
        addRenderableWidget(Dropdown.button(Component.literal("To: " + townName(to) + (foreign(to) ? " (trade)" : "")),
                () -> dests.stream().map(t -> new Dropdown.Choice<>(t.id(), t.name() + (foreign(t.id()) ? " (trade)" : ""), !t.id().equals(from))).toList(),
                to, id -> { to = id; rebuild(); }).bounds(r1[2], fy, r1[3], 18).build());
        addRenderableWidget(Dropdown.button(Component.literal(keep ? "Keep stocked at" : "Send per day"),
                () -> List.of(new Dropdown.Choice<>(true, "Keep stocked at"), new Dropdown.Choice<>(false, "Send per day")),
                keep, v -> { keep = v; rebuild(); }).bounds(r1[4], fy, r1[5], 18)
                .tooltip(net.minecraft.client.gui.components.Tooltip.create(Component.literal(
                        "Keep stocked at: top the town up to the amount. Send per day: so much every day"))).build());
        amount = new EditBox(font, r1[6] + 1, fy + 1, r1[7] - 2, 16, Component.literal("amount"));
        amount.setTooltip(net.minecraft.client.gui.components.Tooltip.create(Component.literal(keep ? "The amount to keep in the town" : "The amount to send a day")));
        amount.setValue(amountText);
        amount.setFilter(s -> s.matches("\\d{0,7}"));
        amount.setResponder(s -> amountText = s);
        addRenderableWidget(amount);

        int fy2 = fy + 22;
        UUID src = from;
        addRenderableWidget(Dropdown.button(Component.literal("Item: " + (item == null ? "nothing in stock" : itemName(item))), () -> {
            TownState st = src == null ? null : ClientTowns.state(src);
            return items(src).stream().map(k -> new Dropdown.Choice<>(k, itemName(k) + " (" + (st == null ? 0 : st.stockpile.getOrDefault(k, 0)) + ")")).toList();
        }, item, k -> { item = k; rebuild(); }).bounds(r2[0], fy2, r2[1], 18).build());
        Button addItem = Theme.button(Component.literal("+ Add to cargo"), b -> {
            int n = parse(amountText);
            if (item == null || n <= 0) return;
            if (!cargo.containsKey(item) && cargo.size() >= LogisticsService.MAX_ITEMS) return;
            cargo.put(item, n);
            if (leastOf(n) > 0) waits.put(item, leastOf(n)); else waits.remove(item);
            rebuild();
        }).bounds(r2[2], fy2, r2[3], 18).tooltip(net.minecraft.client.gui.components.Tooltip.create(Component.literal(
                "Add the item and amount to this line's cargo: one line can carry up to " + LogisticsService.MAX_ITEMS + " kinds of goods"))).build();
        addItem.active = item != null && (cargo.containsKey(item) || cargo.size() < LogisticsService.MAX_ITEMS);
        addRenderableWidget(addItem);
        addRenderableWidget(Theme.button(Component.literal("Clear cargo"), b -> { cargo.clear(); waits.clear(); rebuild(); })
                .bounds(r2[4], fy2, r2[5], 18).build()).active = !cargo.isEmpty();

        int fy3 = fy2 + 22;
        PlacedBuilding chosen = terminal == SupplyLine.ANY ? null
                : terminals(from).stream().filter(b -> b.id == terminal).findFirst().orElse(null);
        addRenderableWidget(Dropdown.button(Component.literal("By: " + carrierName(carrier)), () -> carriers().stream()
                .map(id -> new Dropdown.Choice<>(id, carrierName(id), id.equals("auto") || chosen == null
                        || Defs.CARRIERS.client().get(id).terminal().equals(chosen.type))).toList(),
                carrier, id -> { carrier = id; rebuild(); }).bounds(r3[0], fy3, r3[1], 18).build());
        addRenderableWidget(Dropdown.button(Component.literal("Leaves from: " + terminalName(from, terminal)), () -> {
            List<Dropdown.Choice<Integer>> out = new ArrayList<>();
            out.add(new Dropdown.Choice<>(SupplyLine.ANY, "any (the one with most vehicles in)"));
            Defs.Carrier cc = Defs.CARRIERS.client().get(carrier);
            for (PlacedBuilding b : terminals(src))
                out.add(new Dropdown.Choice<>(b.id, terminalName(src, b.id), cc == null || cc.terminal().equals(b.type)));
            return out;
        }, terminal, id -> { terminal = id; rebuild(); }).bounds(r3[2], fy3, r3[3], 18).build());
        Button add = Theme.button(Component.translatable("ui.octocraft.logistics.add"), b -> {
            int n = parse(amountText);
            String what;
            if (cargo.isEmpty()) {
                if (item == null || n <= 0) return;
                what = item + "=" + n + ":" + leastOf(n);
            } else {
                StringBuilder sb = new StringBuilder();
                cargo.forEach((k, v) -> sb.append(sb.length() == 0 ? "" : ",").append(k).append('=').append(v).append(':').append(waits.getOrDefault(k, 0)));
                what = sb.toString();
            }
            send(LogisticsService.Op.ADD_LINE, from.toString(), to.toString(), what + "|" + carrier + "|" + terminal, Math.max(1, n), keep ? 1 : 0);
            cargo.clear();
            waits.clear();
        }).bounds(r3[4], fy3, r3[5], 18).build();
        add.active = from != null && to != null && !from.equals(to) && (!cargo.isEmpty() || item != null);
        add.setTooltip(net.minecraft.client.gui.components.Tooltip.create(Component.literal(add.active ? "Start the supply line"
                : from == null ? "You need a town to send from" : to == null || to.equals(from) ? "Pick a different town to send to"
                : "Pick an item in stock to send")));
        addRenderableWidget(add);

        // when the vehicles leave: with any fair load, or only once so much of the item is aboard
        int fy4 = fy3 + 22;
        int[] r4 = cols(x, 0.40, 0.14, 0.46);
        addRenderableWidget(Dropdown.button(Component.literal(waiting ? "Don't send until filled with" : "Send with any fair load"),
                () -> List.of(new Dropdown.Choice<>(false, "Send with any fair load"), new Dropdown.Choice<>(true, "Don't send until filled with")),
                waiting, v -> { waiting = v; rebuild(); }).bounds(r4[0], fy4, r4[1], 18)
                .tooltip(net.minecraft.client.gui.components.Tooltip.create(Component.literal(
                        "Any fair load: the wagon, train or ship leaves with at least a quarter of one's room filled, or all that is wanted.\n"
                                + "Filled with: it waits in the yard until it can take that much of the item. With several goods, each has its own"))).build());
        least = new EditBox(font, r4[2] + 1, fy4 + 1, r4[3] - 2, 16, Component.literal("least"));
        least.setTooltip(net.minecraft.client.gui.components.Tooltip.create(Component.literal("The least of the item to have aboard before leaving: up to the amount above")));
        least.setValue(waitText);
        least.setFilter(s -> s.matches("\\d{0,7}"));
        least.setResponder(s -> waitText = s);
        least.visible = waiting;
        addRenderableWidget(least);

        // towns (scrolled): driving and auto-supply
        int ty0 = fy4 + 22 + 14 + 14;
        townsScroll.place(x + 4, ty0, x + W - 4, ty0 + townsH);
        townsScroll.content(Math.max(1, towns.size()) * TROW);
        for (int i = 0; i < towns.size(); i++) {
            TownRecord t = towns.get(i);
            int ty = townsScroll.y(i * TROW);
            TownState st = ClientTowns.state(t.id());
            Auto now = auto(st);
            addRenderableWidget(townsScroll.clip(Dropdown.button(Component.literal(autoName(now)), () -> autoChoices(t), now, a -> setAuto(t, a)).bounds(x + W - 150, ty, 132, 18).tooltip(net.minecraft.client.gui.components.Tooltip.create(Component.literal(autoTip(st)))).build()));
            addRenderableWidget(townsScroll.clip(Theme.button(Component.literal("Drive"), b -> minecraft.setScreen(
                    new dev.octocraft.client.rail.VehicleScreens.DriveScreen(this, t.id()))).bounds(x + W - 198, ty, 44, 18)
                    .tooltip(net.minecraft.client.gui.components.Tooltip.create(Component.literal("Take one of " + t.name()
                            + "'s vehicles and drive it yourself"))).build()));
        }
        addRenderableWidget(Theme.button(Component.translatable("gui.back"), b -> onClose())
                .bounds(x + W / 2 - 40, y + panelH - 24, 80, 18).build());
    }

    private int linesTop() { return top() + 62; }

    /** a supply line's menu: copy it into the form, its towns, remove it */
    void lineMenu(SupplyLine l, double mx, double my) {
        var m = dev.octocraft.client.ui.ContextMenu.titled(townName(l.from) + " → " + townName(l.to))
                .item("Copy into the form", "Fill the new-line form with this line's towns, goods and carrier (double-click does the same)",
                        () -> copy(l))
                .separator();
        if (ClientTowns.town(l.from).isPresent() && !foreign(l.from))
            m.item("Open " + townName(l.from), () -> OctocraftClient.openTownView(minecraft, l.from));
        if (ClientTowns.town(l.to).isPresent() && !foreign(l.to))
            m.item("Open " + townName(l.to), () -> OctocraftClient.openTownView(minecraft, l.to));
        m.separator().item("Remove", !l.locked(), l.locked() ? "Tribute to your overlord: it ends with independence or release" : null,
                () -> send(LogisticsService.Op.REMOVE_LINE, "", "", "", l.id, 0));
        m.openAt(mx, my);
    }

    /** fills the form with a line's settings (to start a similar one) */
    void copy(SupplyLine l) {
        from = l.from;
        to = l.to;
        keep = l.keep;
        carrier = l.carrier == null || l.carrier.isEmpty() ? "auto" : l.carrier;
        terminal = l.terminal;
        cargo.clear();
        waits.clear();
        waits.putAll(l.wait);
        waiting = !l.wait.isEmpty();
        if (waiting) waitText = String.valueOf(l.wait.getOrDefault(l.item(), l.wait.values().iterator().next()));
        if (least != null) least.setValue(waitText);
        if (l.items.size() == 1) {
            item = l.item();
            amountText = String.valueOf(l.total());
        } else {
            cargo.putAll(l.items);
            item = l.item();
        }
        if (amount != null) amount.setValue(amountText);
        rebuildWidgets();
    }

    /** a town's menu in the fleets list */
    void townMenu(TownRecord t, double mx, double my) {
        TownState st = ClientTowns.state(t.id());
        int mode = st == null ? TownState.AUTO_DOMESTIC : st.autoSupply;
        var m = dev.octocraft.client.ui.ContextMenu.titled(t.name())
                .item("Open in the town view", () -> OctocraftClient.openTownView(minecraft, t.id()))
                .item("Drive a vehicle…", () -> minecraft.setScreen(new dev.octocraft.client.rail.VehicleScreens.DriveScreen(this, t.id())))
                .item("Send from here", "Put it in the form's From", () -> { from = t.id(); item = null; cargo.clear(); waits.clear(); terminal = SupplyLine.ANY; rebuild(); })
                .item("Send to here", "Put it in the form's To", () -> { to = t.id(); rebuild(); })
                .separator();
        boolean one = st != null && st.autoFrom != null;
        int[] modes = {TownState.AUTO_OFF, TownState.AUTO_DOMESTIC, TownState.AUTO_ALLIES};
        for (int md : modes)
            m.item((md == mode && !one ? "✔ " : "    ") + autoName(md), md != mode || one, md == mode && !one ? "It is set so now" : null, () -> {
                setAuto(t, new Auto(md, null, SupplyLine.ANY));
            });
        m.openAt(mx, my);
    }

    /** what the form says a load of the item must hold, never more than the amount {@code n}; 0: any load will do */
    private static int leastOf(int n) { return waiting ? Math.min(n, parse(waitText)) : 0; }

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
            int yards = 0;
            for (PlacedBuilding b : st.buildings) if (b.complete && b.type.equals(c.terminal())) yards++;
            int total = c.owned(st, yards);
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
        StringBuilder full = new StringBuilder();
        l.wait.forEach((k, v) -> full.append(full.length() == 0 ? ", in loads of " : ", ").append(v).append('+').append(l.items.size() > 1 ? " " + itemName(k) : ""));
        return (l.locked() ? "Tribute: " : "") + townName(l.from) + " → " + townName(l.to) + ": " + (l.keep ? "keep " : "") + what + (l.keep ? "" : " /day") + full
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
        List<SupplyLine> all = myLines(), lines = bar.apply(all);
        g.drawString(font, Component.translatable("ui.octocraft.logistics.lines").getString() + " (" + bar.count(lines.size(), all.size()) + ")",
                x + 8, y + 30, GOLD);
        linesScroll.scissor(g);
        if (lines.isEmpty()) g.drawString(font, all.isEmpty() ? Component.translatable("ui.octocraft.logistics.no_lines")
                : Component.literal("No line matches."), x + 12, linesScroll.y(0) + 1, DIM);
        int textW = Math.max(80, (W - 60) * 3 / 5), statusX = x + 16 + textW;
        for (int i = 0; i < lines.size(); i++) {                      // lines can change before the next rebuild
            SupplyLine l = lines.get(i);
            int ry = linesScroll.y(i * ROW);
            if (ry + ROW < linesScroll.top || ry > linesScroll.bottom) continue;
            String what = describe(l);
            if (!dev.octocraft.client.ui.UiOverlay.covers(mouseX, mouseY) && linesScroll.over(mouseX, mouseY) && mouseY >= ry && mouseY < ry + ROW
                    && mouseX < x + W - 44) g.fill(x + 8, ry - 1, x + W - 44, ry + ROW - 2, 0x30FFFFFF);
            Theme.line(g, font, what, textW, x + 12, ry + 1, TEXT, true);
            Theme.line(g, font, l.status, x + W - 46 - statusX, statusX, ry + 1, delivering(l) ? GREEN : DIM, true);
            if (font.width(what) > textW) dev.octocraft.client.ui.Tips.region(mouseX, mouseY, x + 12, ry, textW, ROW, what);
            dev.octocraft.client.ui.Tips.region(mouseX, mouseY, statusX, ry, x + W - 46 - statusX, ROW, "Last report: " + l.status);
        }
        g.disableScissor();
        linesScroll.renderBar(g, mouseX, mouseY);
        int fy = linesTop() + linesH + 4;
        g.drawString(font, Component.translatable("ui.octocraft.logistics.new"), x + 8, fy, GOLD);
        // the cargo put together so far
        if (waiting) {
            int[] r4 = cols(x, 0.40, 0.14, 0.46);
            Theme.line(g, font, "of " + (item == null ? "the item" : itemName(item)) + " or more", r4[5], r4[4], fy + 12 + 22 * 3 + 5, TEXT, true);
        }
        int cy = fy + 12 + 22 * 4;
        String c;
        if (cargo.isEmpty()) c = "Cargo: just the item above (or add several with + Add to cargo)";
        else {
            StringBuilder sb = new StringBuilder("Cargo: ");
            cargo.forEach((k, v) -> sb.append(sb.length() > 7 ? ", " : "").append(v).append(' ').append(itemName(k))
                    .append(waits.containsKey(k) ? " (loads of " + waits.get(k) + "+)" : ""));
            c = sb.toString();
        }
        Theme.line(g, font, c, W - 16, x + 8, cy + 2, cargo.isEmpty() ? DIM : TEXT, true);
        int ty = cy + 14;
        g.drawString(font, Component.translatable("ui.octocraft.logistics.towns"), x + 8, ty + 2, GOLD);
        List<TownRecord> towns = myTowns();
        townsScroll.scissor(g);
        for (int i = 0; i < towns.size(); i++) {
            TownRecord t = towns.get(i);
            int ry = townsScroll.y(i * TROW);
            if (ry + TROW < townsScroll.top || ry > townsScroll.bottom) continue;
            Theme.line(g, font, t.name(), 96, x + 12, ry + 5, TEXT, true);
            String fl = dev.octocraft.client.army.MapKeys.ellipsis(font, fleets(t), Math.max(20, W - 320));
            g.drawString(font, fl, x + 110, ry + 5, DIM);
            dev.octocraft.client.ui.Tips.region(mouseX, mouseY, x + 110, ry, Math.max(20, W - 320), TROW,
                    "Vehicles free / in all, per kind, at " + t.name() + "'s depots, stations and ports: " + fleets(t)
                            + ". Right-click the town for more");
        }
        g.disableScissor();
        townsScroll.renderBar(g, mouseX, mouseY);
        for (var w : renderables) w.render(g, mouseX, mouseY, partialTick);
        Dropdown.renderOpen(g, mouseX, mouseY);
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (button == 0 && (linesScroll.clicked(mx, my) || townsScroll.clicked(mx, my))) return true;
        if (super.mouseClicked(mx, my, button)) return true;
        if (ClientState.myNation() == null) return false;
        if (linesScroll.over(mx, my) && mx < left() + W - 44) {
            List<SupplyLine> lines = bar.apply(myLines());
            int i = (int) ((my - linesScroll.y(0)) / ROW);
            if (i >= 0 && i < lines.size()) {
                SupplyLine l = lines.get(i);
                if (button == 1) lineMenu(l, mx, my);
                else if (button == 0 && dev.octocraft.client.ui.DoubleClick.check("line:" + l.id)) copy(l);
                return true;
            }
        }
        if (townsScroll.over(mx, my) && mx < left() + W - 200) {
            List<TownRecord> towns = myTowns();
            int i = (int) ((my - townsScroll.y(0)) / TROW);
            if (i >= 0 && i < towns.size()) {
                TownRecord t = towns.get(i);
                if (button == 1) townMenu(t, mx, my);
                else if (button == 0 && dev.octocraft.client.ui.DoubleClick.check("ltown:" + t.id())) OctocraftClient.openTownView(minecraft, t.id());
                return true;
            }
        }
        return false;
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
