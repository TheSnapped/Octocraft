package dev.octocraft.client.army;

import dev.octocraft.Octocraft;
import dev.octocraft.client.ClientState;
import dev.octocraft.client.ClientTowns;
import dev.octocraft.client.NamePromptScreen;
import dev.octocraft.client.StrategicUi;
import dev.octocraft.client.Theme;
import dev.octocraft.client.ui.Choice;
import dev.octocraft.client.ui.ContextMenu;
import dev.octocraft.client.ui.Dropdown;
import dev.octocraft.client.ui.Tips;
import dev.octocraft.client.ui.UiMemory;
import dev.octocraft.client.ui.UiOverlay;
import dev.octocraft.network.OctoNetwork;
import dev.octocraft.town.BuildingTypes;
import dev.octocraft.town.ItemReq;
import dev.octocraft.town.PlacedBuilding;
import dev.octocraft.town.TownState;
import dev.octocraft.war.ArmyService;
import dev.octocraft.war.navy.Fleet;
import dev.octocraft.war.navy.FleetDesigns;
import dev.octocraft.war.navy.FleetTemplate;
import dev.octocraft.war.navy.ShipClass;
import dev.octocraft.world.Nation;
import dev.octocraft.world.TownRecord;
import dev.octocraft.world.tech.TechService;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * The fleet designer, laid out like the army designer ({@link ArmyBuilderScreen}): the nation's saved fleet designs on the
 * left with the ships the open one needs against what the port holds, the fleet being edited in the middle
 * ({@link FleetTemplate#SHIPS} places) with its figures and what its ships take to build, and the ship cards on the right.
 * Forming a fleet takes its ships from the port's stock, as "Form fleet" on the map does: no other cost.
 */
public class FleetDesignerScreen extends Screen implements StrategicUi {
    private static final int MAX_W = 660, MAX_H = 350, CELL_W = 56, CELL_H = 20, CARD_H = 24, ROW = 11;
    private static final int GOLD = Theme.BRASS, TEXT = Theme.PAPER, DIM = Theme.DIM, GREEN = Theme.GREEN, RED = Theme.RED;
    private static final String NEW = "New fleet";

    private final Screen parent;
    private int W = MAX_W, H = MAX_H;
    // the design being edited (kept while the game runs)
    private static String editId = "", editName = NEW;
    private static final List<ShipClass> ships = new ArrayList<>();
    private int designScroll, cardScroll, seenVersion, ticks;
    private String formNote;

    public FleetDesignerScreen(Screen parent) {
        super(Component.literal("Fleet designer"));
        this.parent = parent;
    }

    @Override
    public boolean isPauseScreen() { return false; }

    @Override
    public void onClose() { minecraft.setScreen(parent); }

    private int left() { return (width - W) / 2; }

    private int top() { return Math.max(4, (height - H) / 2); }

    // ---------------------------------------------------------------- model

    private static List<FleetTemplate> designs() {
        Nation n = ClientState.myNation();
        return n == null ? List.of() : FleetDesigns.designs(ClientState.snapshot, n.id);
    }

    @Nullable
    private static FleetTemplate edited() {
        for (FleetTemplate t : designs()) if (t.id.toString().equals(editId)) return t;
        return null;
    }

    /** the editor differs from the saved design (or isn't saved) */
    private static boolean dirty() {
        FleetTemplate t = edited();
        return t == null || !t.ships.equals(ships) || !t.name.equals(editName.strip());
    }

    /** loads a design into the editor (null: a new, empty one) */
    public static void load(@Nullable FleetTemplate t) {
        editId = t == null ? "" : t.id.toString();
        editName = t == null ? NEW : t.name;
        ships.clear();
        if (t != null) ships.addAll(t.ships);
    }

    private static List<TownRecord> portTowns() {
        Nation n = ClientState.myNation();
        List<TownRecord> out = new ArrayList<>();
        if (n == null) return out;
        for (TownRecord t : ClientTowns.towns()) {
            TownState st = ClientTowns.state(t.id());
            if (!n.id.equals(t.nation()) || st == null) continue;
            for (PlacedBuilding b : st.buildings) if (b.complete && b.type.equals(Octocraft.id("port"))) { out.add(t); break; }
        }
        return out;
    }

    @Nullable
    private static TownRecord town() {
        List<TownRecord> l = portTowns();
        String want = UiMemory.get("navy.port", "");
        for (TownRecord t : l) if (t.id().toString().equals(want)) return t;
        return l.isEmpty() ? null : l.getFirst();
    }

    private static int stock(@Nullable TownRecord town, ShipClass c) {
        TownState st = town == null ? null : ClientTowns.state(town.id());
        return st == null ? 0 : st.stockpile.getOrDefault("octocraft:" + c.item, 0);
    }

    /** the ships the nation can build, and any other it has in port */
    private static List<ShipClass> cards() {
        Nation n = ClientState.myNation();
        List<TownRecord> ports = portTowns();
        List<ShipClass> out = new ArrayList<>();
        for (ShipClass c : ShipClass.values())
            if (TechService.allowed(ClientState.snapshot, n, "recipe:" + c.item) || ports.stream().anyMatch(t -> stock(t, c) > 0)) out.add(c);
        return out;
    }

    /** what the naval dockyard takes to build these ships */
    private static Map<ItemReq, Integer> buildCost(List<ShipClass> l) {
        Map<ItemReq, Integer> out = new LinkedHashMap<>();
        var dock = BuildingTypes.client().get(Octocraft.id("naval_dockyard"));
        if (dock == null || dock.type().production().isEmpty()) return out;
        for (var r : dock.type().production().get().recipes())
            for (ShipClass c : l) if (r.id().equals(c.item)) r.inputs().forEach((k, v) -> out.merge(k, v, Integer::sum));
        return out;
    }

    private static String list(Map<ItemReq, Integer> cost) {
        StringBuilder b = new StringBuilder();
        cost.forEach((k, v) -> b.append(b.isEmpty() ? "" : ", ").append(v).append("× ").append(k.label()));
        return b.toString();
    }

    private static String roll(List<ShipClass> l) {
        StringBuilder b = new StringBuilder();
        FleetTemplate.count(l).forEach((c, k) -> b.append(b.isEmpty() ? "" : ", ").append(k).append("× ").append(c.title()));
        return b.toString();
    }

    private static String cap(String s) { return s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1); }

    private static void send(ArmyService.Op op, String a, String b, List<String> s) {
        PacketDistributor.sendToServer(new OctoNetwork.ArmyRequest(op.ordinal(), a, b, s));
    }

    private static void add(ShipClass c) { if (ships.size() < FleetTemplate.SHIPS) ships.add(c); }

    // ---------------------------------------------------------------- layout

    private int midX() { return left() + 152; }

    private int midW() { return 4 * (CELL_W + 2) - 2; }

    private int cardsX() { return midX() + 4 * (CELL_W + 2) + 8; }

    private int cellX(int i) { return midX() + i % 4 * (CELL_W + 2); }

    private int cellY(int i) { return top() + 34 + i / 4 * (CELL_H + 2); }

    private int summaryY() { return cellY(FleetTemplate.SHIPS - 1) + CELL_H + 8; }

    private int cardsTop() { return top() + 34; }

    private int cardsBottom() { return top() + H - 30; }

    private int cardRows() { return (cardsBottom() - cardsTop()) / CARD_H; }

    private int designsTop() { return top() + 34; }

    private int designRows() { return 8; }

    @Override
    protected void init() {
        W = Theme.fit(width, MAX_W);
        H = Math.min(MAX_H, height - 8);
        seenVersion = ClientState.version;
        int x = left(), y = top(), by = y + H - 24, bx = x + 6;
        addRenderableWidget(Theme.button(Component.translatable("gui.back"), b -> onClose()).bounds(x + 6, by, 44, 18).build());
        if (ClientState.myNation() == null) return;
        boolean leader = ClientState.may(dev.octocraft.world.Council.Power.ARMY);
        FleetTemplate cur = edited();
        addRenderableWidget(Theme.button(Component.literal("New"), b -> { load(null); rebuildWidgets(); }).bounds(bx, y + 126, 68, 16)
                .tooltip(Tooltip.create(Component.literal("Start a new, empty design"))).build());
        Button copy = addRenderableWidget(Theme.button(Component.literal("Duplicate"), b -> send(ArmyService.Op.DUPLICATE_FLEET, editId, "", List.of()))
                .bounds(bx + 72, y + 126, 68, 16).build());
        copy.active = leader && cur != null;
        copy.setTooltip(Tooltip.create(Component.literal(cur == null ? "Save the design first" : "Save a copy of " + cur.name + " to change it")));
        Button ren = addRenderableWidget(Theme.button(Component.literal("Rename"), b -> minecraft.setScreen(new NamePromptScreen(this,
                Component.literal("Rename design"), Component.literal("Its name"), editName, 1, ArmyService.NAME_MAX, name -> {
                    editName = name;
                    send(ArmyService.Op.RENAME_FLEET, editId, name, List.of());
                }))).bounds(bx, y + 144, 68, 16).build());
        ren.active = leader && cur != null;
        ren.setTooltip(Tooltip.create(Component.literal("Rename the saved design")));
        Button del = addRenderableWidget(Theme.button(Component.literal("Delete"), b -> {
            send(ArmyService.Op.DELETE_FLEET, editId, "", List.of());
            load(null);
            rebuildWidgets();
        }).bounds(bx + 72, y + 144, 68, 16).build());
        del.active = leader && cur != null;
        del.setTooltip(Tooltip.create(Component.literal("Delete the design (fleets formed from it stay as they are)")));
        // ---- the bottom row: back, name, save, port, form
        EditBox nameBox = new EditBox(font, x + 54, by + 1, 120, 16, Component.literal("Name"));
        nameBox.setMaxLength(ArmyService.NAME_MAX);
        nameBox.setValue(editName);
        nameBox.setResponder(s -> editName = s);
        nameBox.setTooltip(Tooltip.create(Component.literal("The design's name. Its fleets are numbered: 1st, 2nd ...")));
        addRenderableWidget(nameBox);
        String saveWhy = !leader ? "Only the nation's leader designs fleets." : ships.isEmpty() ? "Add at least one ship." : null;
        Button save = addRenderableWidget(Theme.button(Component.literal(cur == null ? "Save new" : "Save"),
                b -> send(ArmyService.Op.SAVE_FLEET, edited() == null ? "" : editId, editName.strip(), ships.stream().map(c -> c.item).toList()))
                .bounds(x + 178, by, 54, 18).build());
        save.active = saveWhy == null;
        save.setTooltip(Tooltip.create(Component.literal(saveWhy != null ? saveWhy : cur == null ? "Save as a new design of the nation's" : "Save the changes")));
        List<TownRecord> pt = portTowns();
        TownRecord town = town();
        Dropdown<String> where = new Dropdown<>(x + 236, by, 160, 18, "At", () -> pt.stream()
                .map(t -> new Choice<>(t.id().toString(), t.name(), true, "The ships come out of its stock and coal at its quay")).toList(),
                town == null ? null : town.id().toString(), id -> { UiMemory.put("navy.port", id); rebuildWidgets(); });
        where.active = !pt.isEmpty();
        addRenderableWidget(where);
        String formWhy = formNote = formWhy(leader, town);
        Button form = addRenderableWidget(Theme.button(Component.literal("Form fleet"), b -> {
            if (!dirty()) send(ArmyService.Op.FORM_FLEET, editId, town().id().toString(), List.of());     // (renamed since the button was drawn: save first)
        }).bounds(x + 400, by, 80, 18).build());
        form.active = formWhy == null;
        form.setTooltip(Tooltip.create(Component.literal(formWhy != null ? formWhy : "Form a fleet of this design at " + town.name() + ": takes its "
                + ships.size() + (ships.size() == 1 ? " ship" : " ships") + " from the town's stock, and coal for their bunkers")));
    }

    @Nullable
    private static String formWhy(boolean leader, @Nullable TownRecord town) {
        if (!leader) return "Only the nation's leader forms fleets.";
        if (town == null) return "No town of yours has a port.";
        if (dirty()) return "Save the design first: what is formed is the saved design.";
        StringBuilder b = new StringBuilder();
        FleetTemplate.count(ships).forEach((c, k) -> {
            if (stock(town, c) < k) b.append(b.isEmpty() ? "" : ", ").append(k - stock(town, c)).append(' ').append(c.title());
        });
        return b.isEmpty() ? null : town.name() + " is short of " + b + ". A naval dockyard builds them.";
    }

    @Override
    public void tick() {
        if (++ticks % 10 == 0 && (seenVersion != ClientState.version || ClientState.myNation() != null
                && !java.util.Objects.equals(formNote, formWhy(ClientState.may(dev.octocraft.world.Council.Power.ARMY), town())))) {
            if (editId.isEmpty())                       // a design just saved shows up with its id: keep editing it
                for (FleetTemplate t : designs()) if (t.name.equals(editName.strip()) && t.ships.equals(ships)) editId = t.id.toString();
            if (!editId.isEmpty() && edited() == null) editId = "";
            boolean typing = getFocused() instanceof EditBox;
            rebuildWidgets();
            if (typing) for (var c : children()) if (c instanceof EditBox e) { setFocused(e); e.moveCursorToEnd(false); break; }
        }
    }

    // ---------------------------------------------------------------- input

    private int cellAt(double mx, double my) {
        for (int i = 0; i < FleetTemplate.SHIPS; i++)
            if (mx >= cellX(i) && mx < cellX(i) + CELL_W && my >= cellY(i) && my < cellY(i) + CELL_H) return i;
        return -1;
    }

    @Nullable
    private ShipClass cardAt(double mx, double my) {
        if (mx < cardsX() || mx >= left() + W - 6 || my < cardsTop() || my >= cardsTop() + cardRows() * CARD_H) return null;
        int i = (int) ((my - cardsTop()) / CARD_H) + cardScroll;
        List<ShipClass> c = cards();
        return i < c.size() ? c.get(i) : null;
    }

    @Nullable
    private FleetTemplate designAt(double mx, double my) {
        if (mx < left() + 6 || mx >= left() + 146 || my < designsTop() || my >= designsTop() + designRows() * ROW) return null;
        int i = (int) ((my - designsTop()) / ROW) + designScroll;
        List<FleetTemplate> l = designs();
        return i < l.size() ? l.get(i) : null;
    }

    private void swap(int i, int j) {
        if (j >= 0 && Math.max(i, j) < ships.size()) java.util.Collections.swap(ships, i, j);
        rebuildWidgets();
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (super.mouseClicked(mx, my, button)) return true;
        if (UiOverlay.covers(mx, my) || ClientState.myNation() == null) return false;
        int s = cellAt(mx, my);
        if (s >= 0) {
            if (s >= ships.size()) return false;
            if (button == 0) { ships.remove(s); rebuildWidgets(); return true; }
            if (button == 1) {
                ShipClass c = ships.get(s);
                ContextMenu.titled(cap(c.title()))
                        .item("Remove", () -> { if (s < ships.size()) ships.remove(s); rebuildWidgets(); })
                        .item("Move earlier", () -> swap(s, s - 1))
                        .item("Move later", () -> swap(s, s + 1))
                        .item("Add another", () -> { add(c); rebuildWidgets(); })
                        .openAt(mx, my);
                return true;
            }
            return false;
        }
        if (button != 0) return false;
        ShipClass c = cardAt(mx, my);
        if (c != null) { add(c); rebuildWidgets(); return true; }
        FleetTemplate t = designAt(mx, my);
        if (t != null) { load(t); rebuildWidgets(); return true; }
        return false;
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double dx, double dy) {
        int d = (int) Math.signum(dy);
        if (mx >= cardsX() && my >= cardsTop() && my < cardsBottom()) {
            cardScroll = Math.max(0, Math.min(Math.max(0, cards().size() - cardRows()), cardScroll - d));
            return true;
        }
        if (mx < left() + 146 && my >= designsTop() && my < designsTop() + designRows() * ROW) {
            designScroll = Math.max(0, Math.min(Math.max(0, designs().size() - designRows()), designScroll - d));
            return true;
        }
        return super.mouseScrolled(mx, my, dx, dy);
    }

    // ---------------------------------------------------------------- drawing

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        renderBackground(g, mouseX, mouseY, partialTick);
        int x = left(), y = top();
        Theme.panel(g, x, y, x + W, y + H);
        g.drawString(font, "Fleet designer", x + 8, y + 8, GOLD);
        if (ClientState.myNation() == null) g.drawString(font, "Found a nation to design its fleets.", x + 8, y + 30, TEXT);
        else {
            boolean hover = !UiOverlay.covers(mouseX, mouseY);
            TownRecord town = town();
            renderDesigns(g, x, y, hover, mouseX, mouseY);
            renderNeeded(g, x, y, town, hover, mouseX, mouseY);
            renderShips(g, hover, mouseX, mouseY);
            renderSummary(g, hover, mouseX, mouseY);
            renderCards(g, town, hover, mouseX, mouseY);
        }
        for (var w : renderables) w.render(g, mouseX, mouseY, partialTick);
    }

    private void renderDesigns(GuiGraphics g, int x, int y, boolean hover, int mx, int my) {
        List<FleetTemplate> l = designs();
        g.drawString(font, "Designs (" + l.size() + "/" + ArmyService.MAX_TEMPLATES + ")", x + 8, y + 22, DIM);
        if (l.isEmpty()) Theme.line(g, font, "None saved yet", 136, x + 8, designsTop(), DIM, true);
        FleetTemplate over = hover ? designAt(mx, my) : null;
        for (int r = 0; r < designRows() && r + designScroll < l.size(); r++) {
            FleetTemplate t = l.get(r + designScroll);
            int ry = designsTop() + r * ROW;
            boolean sel = t.id.toString().equals(editId);
            if (sel) g.fill(x + 6, ry - 1, x + 146, ry + ROW - 1, 0x40C8A45A);
            else if (t == over) g.fill(x + 6, ry - 1, x + 146, ry + ROW - 1, 0x30FFFFFF);
            Theme.line(g, font, t.name, 136, x + 8, ry, sel ? GOLD : TEXT, true);
            if (t == over) Tips.show(t.name + "\n" + roll(t.ships) + "\nClick to open it.");
        }
        if (l.size() > designRows()) {
            String at = (designScroll + 1) + "-" + Math.min(l.size(), designScroll + designRows()) + " ↕";
            g.drawString(font, at, x + 146 - font.width(at), y + 22, DIM);
        }
    }

    private void renderNeeded(GuiGraphics g, int x, int y, @Nullable TownRecord town, boolean hover, int mx, int my) {
        int ky = y + 168;
        Theme.line(g, font, "Ships needed" + (town == null ? "" : " / in " + town.name()), 138, x + 8, ky, DIM, true);
        ky += 11;
        for (var e : FleetTemplate.count(ships).entrySet()) {
            if (ky > y + H - 38) { g.drawString(font, "…", x + 8, ky, DIM); break; }
            int have = stock(town, e.getKey());
            String c = e.getValue() + "/" + have, name = cap(e.getKey().title());
            Theme.line(g, font, name, 136 - font.width(c) - 4, x + 8, ky, TEXT, true);
            g.drawString(font, c, x + 144 - font.width(c), ky, have >= e.getValue() ? GREEN : RED);
            if (hover) Tips.region(mx, my, x + 6, ky - 1, 140, 10, name + ": the design needs " + e.getValue() + ", "
                    + (town == null ? "no town of yours has a port" : town.name() + " has " + have + " in stock"));
            ky += 10;
        }
    }

    private void renderShips(GuiGraphics g, boolean hover, int mx, int my) {
        Theme.line(g, font, (dirty() ? "• " : "") + (editName.isBlank() ? "(unnamed)" : editName), 160, midX(), top() + 22, GOLD, true);
        String n = "Ships " + ships.size() + "/" + FleetTemplate.SHIPS;
        g.drawString(font, n, midX() + midW() - font.width(n), top() + 22, DIM);
        for (int i = 0; i < FleetTemplate.SHIPS; i++) {
            int cx = cellX(i), cy = cellY(i);
            boolean over = hover && mx >= cx && mx < cx + CELL_W && my >= cy && my < cy + CELL_H;
            ShipClass c = i < ships.size() ? ships.get(i) : null;
            int fill = c == null ? 0x30000000 : c.transport() ? 0x60406A30 : c.capital() ? 0x606A4030 : 0x60304A6A;
            g.fill(cx, cy, cx + CELL_W, cy + CELL_H, over ? fill + 0x20000000 : fill);
            g.renderOutline(cx, cy, CELL_W, CELL_H, over ? 0xFFC8A45A : 0x60C8A45A);
            if (c != null) {
                String[] w = cap(c.title()).split(" ", 2);                  // two words on two lines
                Theme.line(g, font, w[0], CELL_W - 5, cx + 3, cy + (w.length > 1 ? 2 : 6), TEXT, true);
                if (w.length > 1) Theme.line(g, font, w[1], CELL_W - 5, cx + 3, cy + 11, TEXT, true);
                if (over) Tips.show(cap(c.title()) + "\n" + c.kind() + "\nLeft click: remove. Right click: move or add another.");
            } else if (over) Tips.show("An empty place: click a ship card to fill it");
        }
    }

    private void renderSummary(GuiGraphics g, boolean hover, int mx, int my) {
        int sx = midX(), sy = summaryY(), sw = midW(), end = top() + H - 30;
        if (ships.isEmpty()) { Theme.line(g, font, "Empty: click the ship cards to add ships.", sw, sx, sy, DIM, true); return; }
        Fleet f = new Fleet(new UUID(0, 0), new UUID(0, 0), "");             // the fleet as it would sail: whole and coaled
        double guns = 0, hull = 0;
        int bunkers = 0, spare = 0, torpedoes = 0;
        ShipClass slow = ships.getFirst();
        for (ShipClass c : ships) {
            f.ships.add(new Fleet.Ship(c, ""));
            guns += c.surface;
            hull += c.hp;
            bunkers += c.bunker();
            spare += c.spareCoal();
            torpedoes += c.torpedoes();
            if (c.speed < slow.speed) slow = c;
        }
        if (spare > 0) f.stores.put(Fleet.COAL, spare);
        double range = f.range();
        String[][] rows = {
                {String.format("Guns %.0f · Hull %.0f", guns, hull) + (torpedoes > 0 ? " · Torpedoes " + torpedoes : ""),
                        "The weight of its broadsides and the damage it can take, summed over its ships"},
                {String.format("Speed %.0f blocks/s", slow.speed * 20), "The slowest ship sets it: " + slow.title()},
                {"Range " + (range == Double.MAX_VALUE ? "unlimited, under sail" : String.format("%,.0f blocks", range)),
                        "How far it steams on full bunkers and the transports' spare coal"},
                {String.format("Coal %,d", bunkers + spare) + (f.capacity() > 0 ? " · Carries " + f.capacity() + (f.capacity() == 1 ? " division" : " divisions") : ""),
                        "Coal taken from the port when it is formed: " + bunkers + " for the bunkers, " + spare
                                + " spare in the transports' holds. If the port is short, it coals as coal comes in."}};
        for (String[] r : rows) {
            if (sy > end - 8) return;
            Theme.line(g, font, r[0], sw, sx, sy, TEXT, true);
            if (hover) Tips.region(mx, my, sx, sy - 1, sw, 10, r[1]);
            sy += 10;
        }
        Map<ItemReq, Integer> cost = buildCost(ships);
        sy += 4;
        if (cost.isEmpty() || sy > end - 20) return;
        int from = sy, col = 0;
        g.drawString(font, "To build all its ships", sx, sy, DIM);
        sy += 11;
        for (var e : cost.entrySet()) {
            if (sy > end - 8) break;
            Theme.line(g, font, String.format("%,d ", e.getValue()) + e.getKey().label(), sw / 2 - 4, sx + col * (sw / 2), sy, TEXT, true);
            if (++col == 2) { col = 0; sy += 10; }
        }
        if (hover) Tips.region(mx, my, sx, from - 1, sw, Math.min(end, sy + 10) - from, "At a naval dockyard: " + list(cost)
                + ".\nForming the fleet only takes the finished ships and their coal.");
    }

    private void renderCards(GuiGraphics g, @Nullable TownRecord town, boolean hover, int mx, int my) {
        int cx = cardsX(), cw = left() + W - 6 - cx, rows = cardRows();
        List<ShipClass> c = cards();
        g.drawString(font, "Ships", cx, top() + 22, DIM);
        ShipClass over = hover ? cardAt(mx, my) : null;
        for (int r = 0; r < rows && r + cardScroll < c.size(); r++) {
            ShipClass s = c.get(r + cardScroll);
            int ry = cardsTop() + r * CARD_H, have = stock(town, s);
            g.fill(cx, ry, cx + cw, ry + CARD_H - 2, s == over ? 0x40FFFFFF : 0x28000000);
            g.fill(cx + 2, ry + 3, cx + 5, ry + 8, have > 0 ? GREEN : RED);
            String in = have + " in port";
            Theme.line(g, font, cap(s.title()), cw - 14 - font.width(in), cx + 8, ry + 2, TEXT, true);
            g.drawString(font, in, cx + cw - 3 - font.width(in), ry + 2, have > 0 ? GOLD : DIM);
            Theme.line(g, font, String.format("guns %.0f · hull %.0f · speed %.0f", s.surface, s.hp, s.speed * 20) + (s.carries > 0 ? " · carries " + s.carries : ""),
                    cw - 10, cx + 8, ry + 12, DIM, true);
            if (s == over) Tips.show(cardTip(s, town, have));
        }
        if (c.size() > rows) {
            String at = "↕ " + (cardScroll + 1) + "-" + Math.min(c.size(), cardScroll + rows) + " of " + c.size();
            g.drawString(font, at, cx + cw - font.width(at), top() + 22, DIM);
        }
    }

    private static String cardTip(ShipClass s, @Nullable TownRecord town, int have) {
        return cap(s.title()) + "\n" + s.kind() + "\n\n"
                + String.format("Guns %.0f, hull %.0f, armour %.0f, piercing %.0f, speed %.0f blocks/s", s.surface, s.hp, s.armour, s.piercing, s.speed * 20)
                + (s.torpedoes() > 0 ? ", " + s.torpedoes() + " torpedoes" : "") + "\n"
                + (s.sail() ? "Needs no coal" : "Bunkers: " + s.bunker() + " coal") + (s.carries > 0 ? ", carries " + s.carries + " divisions" : "")
                + "\nBuilt at a naval dockyard from " + list(buildCost(List.of(s)))
                + "\n" + (town == null ? "No town of yours has a port." : have + " in " + town.name() + "'s stock.")
                + (ships.size() >= FleetTemplate.SHIPS ? "\nThe design is full." : "\nClick to add one.");
    }
}
