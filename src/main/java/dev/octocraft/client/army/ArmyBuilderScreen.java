package dev.octocraft.client.army;

import dev.octocraft.client.ArmyScreen;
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
import dev.octocraft.town.TownState;
import dev.octocraft.war.ArmyBuilder;
import dev.octocraft.war.ArmyQuality;
import dev.octocraft.war.ArmyService;
import dev.octocraft.war.Division;
import dev.octocraft.war.DivisionStats;
import dev.octocraft.war.DivisionTemplate;
import dev.octocraft.war.Formations;
import dev.octocraft.war.Logistics;
import dev.octocraft.war.UnitProfile;
import dev.octocraft.war.UnitType;
import dev.octocraft.world.Nation;
import dev.octocraft.world.TownRecord;
import java.util.ArrayList;
import java.util.Arrays;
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
 * The army designer: a nation's saved army designs on the left (the four starter formations, fixed, then its own),
 * the roster being edited in the middle (16 line slots, 4 support slots, the three quality dials and a live summary),
 * and the unit cards on the right, grouped by arm, each with its cost, men, key figures, kit and whether the nation can
 * raise it now. Designs are saved, duplicated, renamed and deleted on the server (war.ArmyBuilder) and raised once or
 * several times through the ordinary raise at the chosen barracks town.
 */
public class ArmyBuilderScreen extends Screen implements StrategicUi {
    private static final int MAX_W = 660, MAX_H = 350, CELL_W = 56, CELL_H = 20, CARD_H = 24, ROW = 11;
    private static final int GOLD = Theme.BRASS, TEXT = Theme.PAPER, DIM = Theme.DIM, GREEN = Theme.GREEN, RED = Theme.RED;
    private static final String[] ARMS = {UnitProfile.INFANTRY, UnitProfile.CAVALRY, UnitProfile.ARTILLERY, UnitProfile.SUPPORT};
    private static final String[] ARM_TITLES = {"Infantry", "Cavalry", "Guns", "Support"};

    private final Screen parent;
    private int W = MAX_W, H = MAX_H;
    // the design being edited (kept while the game runs)
    private static String editId = "";
    private static String editName = "New army";
    private static final String[] slots = new String[DivisionTemplate.LINE + DivisionTemplate.SUPPORT];
    private static ArmyQuality quality = ArmyQuality.STANDARD;
    private static int arm, raiseCount = 2;
    static { Arrays.fill(slots, ""); }
    private int designScroll, cardScroll, seenVersion, ticks;
    private EditBox nameBox;
    /** why it can't be raised now, written above the buttons (null: it can) */
    private String raiseNote;

    public ArmyBuilderScreen(Screen parent) {
        super(Component.literal("Army designer"));
        this.parent = parent;
    }

    @Override
    public boolean isPauseScreen() { return false; }

    private int left() { return (width - W) / 2; }

    private int top() { return Math.max(4, (height - H) / 2); }

    // ---------------------------------------------------------------- model

    private static List<DivisionTemplate> designs() {
        Nation n = ClientState.myNation();
        return n == null ? List.of() : ArmyBuilder.designs(ClientState.snapshot, n.id);
    }

    @Nullable
    private static DivisionTemplate edited() {
        for (DivisionTemplate t : designs()) if (t.id.toString().equals(editId)) return t;
        return null;
    }

    private static boolean builtIn() { DivisionTemplate t = edited(); return t != null && Formations.builtIn(t); }

    /** the editor differs from the saved design (or isn't saved) */
    private static boolean dirty() {
        DivisionTemplate t = edited();
        return t == null || !t.slots().equals(Arrays.asList(slots)) || !t.quality.equals(quality) || !t.name.equals(editName.strip());
    }

    /** loads a design into the editor (null: a new, empty one) */
    public static void load(@Nullable DivisionTemplate t) {
        editId = t == null ? "" : t.id.toString();
        editName = t == null ? "New army" : t.name;
        quality = t == null ? ArmyQuality.STANDARD : t.quality;
        List<String> s = t == null ? List.of() : t.slots();
        for (int i = 0; i < slots.length; i++) slots[i] = i < s.size() ? s.get(i) : "";
    }

    private static DivisionStats stats() {
        List<String> s = Arrays.asList(slots);
        return DivisionStats.of(s.subList(0, DivisionTemplate.LINE), s.subList(DivisionTemplate.LINE, slots.length), issued());
    }

    /** one unit at the current quality (its cost, men, kit and figures as the server will count them) */
    private static DivisionStats one(UnitType u) {
        return u.support() ? DivisionStats.of(List.of(), List.of(u.id()), issued()) : DivisionStats.of(List.of(u.id()), List.of(), issued());
    }

    /** the quality as the nation can arm it (world.tech) */
    private static ArmyQuality issued() { return dev.octocraft.world.tech.TechService.issue(ClientState.snapshot, ClientState.myNation(), quality); }

    private static List<UnitType> cards() {
        Nation n = ClientState.myNation();
        String culture = n == null ? null : n.culture;
        List<UnitType> out = new ArrayList<>();
        for (UnitType u : UnitType.ALL.values())                 // another culture's own units are not shown at all
            if (u.availableTo(culture) && !UnitType.NATIVE.equals(u.culture())
                    && dev.octocraft.world.tech.TechService.allowed(ClientState.snapshot, n, "unit:" + u.id()) && u.profile().arm().equals(ARMS[arm])) out.add(u);
        return out;
    }

    private static List<TownRecord> barracksTowns() {
        Nation n = ClientState.myNation();
        List<TownRecord> out = new ArrayList<>();
        if (n == null) return out;
        for (TownRecord t : ClientTowns.towns()) {
            TownState st = ClientTowns.state(t.id());
            if (n.id.equals(t.nation()) && st != null && st.stats != null && st.stats.barracks > 0) out.add(t);
        }
        return out;
    }

    @Nullable
    private static TownRecord town() {
        List<TownRecord> l = barracksTowns();
        String want = UiMemory.get("army.town", "");
        for (TownRecord t : l) if (t.id().toString().equals(want)) return t;
        return l.isEmpty() ? null : l.get(0);
    }

    private static void send(ArmyService.Op op, String a, String b, List<String> s) {
        PacketDistributor.sendToServer(new OctoNetwork.ArmyRequest(op.ordinal(), a, b, s));
    }

    private static boolean add(UnitType u) {
        int from = u.support() ? DivisionTemplate.LINE : 0, to = u.support() ? slots.length : DivisionTemplate.LINE;
        for (int i = from; i < to; i++) if (slots[i].isEmpty()) { slots[i] = u.id(); return true; }
        return false;
    }

    /** moves slot i one place within its block (line or support), d = -1 / +1 */
    private static void move(int i, int d) {
        int j = i + d;
        boolean sup = i >= DivisionTemplate.LINE;
        if (j < 0 || j >= slots.length || (j >= DivisionTemplate.LINE) != sup) return;
        String t = slots[i]; slots[i] = slots[j]; slots[j] = t;
    }

    /** packs the units of each block to the front, keeping their order */
    private static void compact() {
        for (int[] b : new int[][] {{0, DivisionTemplate.LINE}, {DivisionTemplate.LINE, slots.length}}) {
            List<String> l = new ArrayList<>();
            for (int i = b[0]; i < b[1]; i++) if (!slots[i].isEmpty()) l.add(slots[i]);
            for (int i = b[0]; i < b[1]; i++) slots[i] = i - b[0] < l.size() ? l.get(i - b[0]) : "";
        }
    }

    // ---------------------------------------------------------------- layout

    private int midX() { return left() + 152; }

    private int cardsX() { return midX() + 4 * (CELL_W + 2) + 8; }

    private int cellX(int i) { return midX() + (i < DivisionTemplate.LINE ? i % 4 : i - DivisionTemplate.LINE) * (CELL_W + 2); }

    private int cellY(int i) {
        return i < DivisionTemplate.LINE ? top() + 34 + (i / 4) * (CELL_H + 2) : top() + 34 + 4 * (CELL_H + 2) + 12;
    }

    private int qualityY() { return cellY(DivisionTemplate.LINE) + CELL_H + 6; }

    private int summaryY() { return qualityY() + 3 * 18 + 4; }

    private int cardsTop() { return top() + 42; }

    private int cardsBottom() { return top() + H - 30; }

    private int designsTop() { return top() + 34; }

    private int designRows() { return 8; }

    @Override
    protected void init() {
        W = Theme.fit(width, MAX_W);
        H = Math.min(MAX_H, height - 8);
        seenVersion = ClientState.version;
        int x = left(), y = top(), by = y + H - 24;
        boolean leader = ClientState.may(dev.octocraft.world.Council.Power.ARMY);
        // ---- the designs
        int bx = x + 6;
        DivisionTemplate cur = edited();
        addRenderableWidget(Theme.button(Component.literal("New"), b -> { load(null); rebuildWidgets(); }).bounds(bx, y + 134, 68, 16)
                .tooltip(Tooltip.create(Component.literal("Start a new, empty design"))).build());
        Button copy = addRenderableWidget(Theme.button(Component.literal("Duplicate"), b -> send(ArmyService.Op.DUPLICATE_TEMPLATE, editId, "", List.of()))
                .bounds(bx + 72, y + 134, 68, 16).build());
        copy.active = leader && cur != null;
        copy.setTooltip(Tooltip.create(Component.literal(cur == null ? "Save the design first" : "Save a copy of " + cur.name + " to change it")));
        Button ren = addRenderableWidget(Theme.button(Component.literal("Rename"), b -> minecraft.setScreen(new NamePromptScreen(this,
                Component.literal("Rename design"), Component.literal("Its name"), editName, 1, ArmyService.NAME_MAX, name -> {
                    editName = name;
                    send(ArmyService.Op.RENAME_TEMPLATE, editId, name, List.of());
                }))).bounds(bx, y + 152, 68, 16).build());
        ren.active = leader && cur != null && !builtIn();
        ren.setTooltip(Tooltip.create(Component.literal(builtIn() ? "The starter formations keep their names" : "Rename the saved design")));
        Button del = addRenderableWidget(Theme.button(Component.literal("Delete"), b -> {
            send(ArmyService.Op.DELETE_TEMPLATE, editId, "", List.of());
            load(null);
            rebuildWidgets();
        }).bounds(bx + 72, y + 152, 68, 16).build());
        del.active = leader && cur != null && !builtIn();
        del.setTooltip(Tooltip.create(Component.literal(builtIn() ? "The starter formations can't be deleted"
                : "Delete the design (divisions raised from it keep their units)")));
        // ---- the arms of the cards
        int tw = (x + W - 6 - cardsX()) / 4;
        for (int i = 0; i < 4; i++) {
            int k = i;
            Button t = addRenderableWidget(Theme.button(Component.literal(ARM_TITLES[i]), b -> { arm = k; cardScroll = 0; rebuildWidgets(); })
                    .bounds(cardsX() + i * tw, y + 22, tw - 2, 16).build());
            t.active = arm != i;
        }
        // ---- the quality dials
        int qx = midX(), qw = 4 * (CELL_W + 2) - 2, qy = qualityY();
        addRenderableWidget(new Dropdown<>(qx, qy, qw, 16, "Training", Arrays.stream(ArmyQuality.Training.values())
                .map(t -> new Choice<>(t, t.title, true, t.tip)).toList(), quality.training(),
                v -> { quality = new ArmyQuality(v, quality.arms(), quality.strength()); rebuildWidgets(); }));
        addRenderableWidget(new Dropdown<>(qx, qy + 18, qw, 16, "Arms", Arrays.stream(ArmyQuality.Arms.values())
                .map(t -> new Choice<>(t, t.title, true, t.tip)).toList(), quality.arms(),
                v -> { quality = new ArmyQuality(quality.training(), v, quality.strength()); rebuildWidgets(); }));
        addRenderableWidget(new Dropdown<>(qx, qy + 36, qw, 16, "Strength", Arrays.stream(ArmyQuality.Strength.values())
                .map(t -> new Choice<>(t, t.title, true, t.tip)).toList(), quality.strength(),
                v -> { quality = new ArmyQuality(quality.training(), quality.arms(), v); rebuildWidgets(); }));
        // ---- the bottom row: back, name, save, town, raise, raise N
        addRenderableWidget(Theme.button(Component.translatable("gui.back"), b -> onClose()).bounds(x + 6, by, 44, 18).build());
        nameBox = new EditBox(font, x + 54, by + 1, 120, 16, Component.literal("Name"));
        nameBox.setMaxLength(ArmyService.NAME_MAX);
        nameBox.setValue(editName);
        nameBox.setResponder(s -> editName = s);
        nameBox.setTooltip(Tooltip.create(Component.literal("The design's name")));
        addRenderableWidget(nameBox);
        boolean asNew = cur == null || builtIn();
        DivisionStats d = stats();
        String saveWhy = !leader ? "Only the nation's leader designs armies." : d.lineUnits == 0 ? "Add at least one line unit."
                : editName.isBlank() ? "Give the design a name." : null;
        Button save = addRenderableWidget(Theme.button(Component.literal(asNew ? "Save new" : "Save"), b -> {
            List<String> s = new ArrayList<>(Arrays.asList(slots));
            s.add(quality.encode());
            send(ArmyService.Op.SAVE_TEMPLATE, asNew ? "" : editId, editName.strip(), s);
            if (asNew) editId = "";
        }).bounds(x + 178, by, 54, 18).build());
        save.active = saveWhy == null;
        save.setTooltip(Tooltip.create(Component.literal(saveWhy != null ? saveWhy : asNew ? "Save as a new design of the nation's" : "Save the changes")));
        List<TownRecord> bt = barracksTowns();
        TownRecord town = town();
        Dropdown<String> where = new Dropdown<>(x + 236, by, 140, 18, "At", () -> bt.stream()
                .map(t -> new Choice<>(t.id().toString(), t.name(), true, "Its barracks house the men; its stock equips them")).toList(),
                town == null ? null : town.id().toString(), id -> { UiMemory.put("army.town", id); rebuildWidgets(); });
        where.active = !bt.isEmpty();
        addRenderableWidget(where);
        String raiseWhy = !leader ? "Only the nation's leader raises troops." : town == null ? "No town has barracks: build one (Military buildings)."
                : dirty() ? "Save the design first: what is raised is the saved design." : null;
        raiseNote = d.lineUnits == 0 ? null : raiseWhy != null ? raiseWhy : shortOf(cur, d, town);       // (the button stays live: the server has the last word)
        Button raise = addRenderableWidget(Theme.button(Component.literal("Raise"), b -> send(ArmyService.Op.TRAIN, editId, town().id().toString(), List.of()))
                .bounds(x + 380, by, 52, 18).build());
        raise.active = raiseWhy == null;
        raise.setTooltip(Tooltip.create(Component.literal(raiseWhy != null ? raiseWhy : "Raise one " + editName + " at " + town.name()
                + ": " + d.men + " men, " + d.cost + " coins and its kit from the town's stock")));
        List<Choice<Integer>> counts = new ArrayList<>();
        for (int k = 2; k <= ArmyBuilder.MAX_RAISE; k++) counts.add(new Choice<>(k, "×" + k));
        addRenderableWidget(new Dropdown<>(x + 436, by, 40, 18, "", counts, raiseCount, v -> { raiseCount = v; rebuildWidgets(); }));
        Button many = addRenderableWidget(Theme.button(Component.literal("Raise ×" + raiseCount), b -> send(ArmyService.Op.TRAIN_MANY, editId,
                town().id().toString(), List.of(String.valueOf(raiseCount)))).bounds(x + 480, by, Math.min(70, x + W - 6 - (x + 480)), 18).build());
        many.active = raiseWhy == null;
        many.setTooltip(Tooltip.create(Component.literal(raiseWhy != null ? raiseWhy : "Raise " + raiseCount + " of them: " + raiseCount * d.men
                + " men, " + raiseCount * d.cost + " coins. Stops at the first that can't be raised (beds, people, kit, coins).")));
    }

    @Override
    public void tick() {
        if (ticks % 20 == 19 && town() != null && !dirty() && ClientState.may(dev.octocraft.world.Council.Power.ARMY)) raiseNote = shortOf(edited(), stats(), town());
        if (++ticks % 10 == 0 && seenVersion != ClientState.version) {
            if (editId.isEmpty())                       // a design just saved shows up with its id: keep editing it
                for (DivisionTemplate t : designs())
                    if (t.name.equals(editName.strip()) && t.slots().equals(Arrays.asList(slots))) editId = t.id.toString();
            if (!editId.isEmpty() && edited() == null) editId = "";
            rebuildWidgets();
        }
    }

    // ---------------------------------------------------------------- input

    private int slotAt(double mx, double my) {
        for (int i = 0; i < slots.length; i++)
            if (mx >= cellX(i) && mx < cellX(i) + CELL_W && my >= cellY(i) && my < cellY(i) + CELL_H) return i;
        return -1;
    }

    @Nullable
    private UnitType cardAt(double mx, double my) {
        if (mx < cardsX() || mx >= left() + W - 6 || my < cardsTop() || my >= cardsBottom()) return null;
        int i = (int) ((my - cardsTop()) / CARD_H) + cardScroll;
        List<UnitType> c = cards();
        return i >= 0 && i < c.size() ? c.get(i) : null;
    }

    @Nullable
    private DivisionTemplate designAt(double mx, double my) {
        if (mx < left() + 6 || mx >= left() + 146 || my < designsTop() || my >= designsTop() + designRows() * ROW) return null;
        int i = (int) ((my - designsTop()) / ROW) + designScroll;
        List<DivisionTemplate> l = designs();
        return i >= 0 && i < l.size() ? l.get(i) : null;
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (super.mouseClicked(mx, my, button)) return true;
        if (UiOverlay.covers(mx, my)) return false;
        int s = slotAt(mx, my);
        if (s >= 0) {
            if (button == 0 && !slots[s].isEmpty()) { slots[s] = ""; compact(); rebuildWidgets(); return true; }
            if (button == 1 && !slots[s].isEmpty()) {
                UnitType u = UnitType.get(slots[s]);
                ContextMenu.titled(u == null ? slots[s] : u.name())
                        .item("Remove", () -> { slots[s] = ""; compact(); rebuildWidgets(); })
                        .item("Move earlier", () -> { move(s, -1); rebuildWidgets(); })
                        .item("Move later", () -> { move(s, 1); rebuildWidgets(); })
                        .item("Add another", u != null, null, () -> { add(u); rebuildWidgets(); })
                        .openAt(mx, my);
                return true;
            }
            return false;
        }
        UnitType c = cardAt(mx, my);
        if (c != null && button == 0) { add(c); rebuildWidgets(); return true; }
        DivisionTemplate t = designAt(mx, my);
        if (t != null && button == 0) { load(t); rebuildWidgets(); return true; }
        return false;
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double dx, double dy) {
        if (mx >= cardsX() && my >= cardsTop() && my < cardsBottom()) {
            int max = Math.max(0, cards().size() - (cardsBottom() - cardsTop()) / CARD_H);
            cardScroll = Math.max(0, Math.min(max, cardScroll - (int) Math.signum(dy)));
            return true;
        }
        if (designAt(mx, my) != null || mx < left() + 146 && my < designsTop() + designRows() * ROW) {
            int max = Math.max(0, designs().size() - designRows());
            designScroll = Math.max(0, Math.min(max, designScroll - (int) Math.signum(dy)));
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
        Nation n = ClientState.myNation();
        g.drawString(font, "Army designer", x + 8, y + 8, GOLD);
        if (n == null) {
            g.drawString(font, "Found a nation to design its armies.", x + 8, y + 30, TEXT);
            for (var w : renderables) w.render(g, mouseX, mouseY, partialTick);
            return;
        }
        Tips.shadowed(g, font, "Treasury " + Math.round(n.treasury), x + 90, y + 8, DIM, mouseX, mouseY,
                "Coins in the treasury: raising an army costs coins, keeping it costs its men's daily pay");
        boolean hover = !UiOverlay.covers(mouseX, mouseY);
        TownRecord town = town();
        TownState st = town == null ? null : ClientTowns.state(town.id());
        DivisionStats d = stats();
        renderDesigns(g, x, y, hover, mouseX, mouseY);
        renderRoster(g, hover, mouseX, mouseY);
        renderSummary(g, d, hover, mouseX, mouseY);
        renderKit(g, x, y, d, town, st, hover, mouseX, mouseY);
        renderCards(g, town, st, hover, mouseX, mouseY);
        if (raiseNote != null) {
            var lines = font.split(Component.literal(raiseNote), 4 * (CELL_W + 2) - 2);
            int k = Math.min(4, lines.size()), ny = y + H - 29 - k * 9;
            if (ny > summaryY() + 70) for (int i = 0; i < k; i++) g.drawString(font, lines.get(i), midX(), ny + i * 9, RED);
        }
        for (var w : renderables) w.render(g, mouseX, mouseY, partialTick);
    }

    private void renderDesigns(GuiGraphics g, int x, int y, boolean hover, int mx, int my) {
        List<DivisionTemplate> l = designs();
        g.drawString(font, "Designs (" + l.size() + "/" + ArmyService.MAX_TEMPLATES + ")", x + 8, y + 22, DIM);
        DivisionTemplate over = hover ? designAt(mx, my) : null;
        for (int r = 0; r < designRows() && r + designScroll < l.size(); r++) {
            DivisionTemplate t = l.get(r + designScroll);
            int ry = designsTop() + r * ROW;
            boolean sel = t.id.toString().equals(editId);
            if (sel) g.fill(x + 6, ry - 1, x + 146, ry + ROW - 1, 0x40C8A45A);
            else if (t == over) g.fill(x + 6, ry - 1, x + 146, ry + ROW - 1, 0x30FFFFFF);
            boolean star = Formations.builtIn(t);
            dev.octocraft.client.Theme.line(g, font, (star ? "★ " : "") + t.name, 136, x + 8, ry, sel ? GOLD : TEXT, true);
            if (t == over) {
                DivisionStats s = t.stats(ClientState.snapshot, ClientState.myNation());
                Tips.show(t.name + (star ? " (starter formation: fixed, duplicate it to change it)" : "") + "\n" + s.men + " men, "
                        + s.cost + " coins, " + Math.round(s.upkeepPerDay()) + " coins a day\n" + s.quality.label() + "\nClick to open it.");
            }
        }
        if (l.size() > designRows()) g.drawString(font, (designScroll + 1) + "-" + Math.min(l.size(), designScroll + designRows()) + " ↕", x + 100, y + 22, DIM);
    }

    private void renderRoster(GuiGraphics g, boolean hover, int mx, int my) {
        int lines = 0, sups = 0;
        for (int i = 0; i < slots.length; i++) if (!slots[i].isEmpty()) { if (i < DivisionTemplate.LINE) lines++; else sups++; }
        String title = (dirty() ? "• " : "") + (editName.isBlank() ? "(unnamed)" : editName) + (builtIn() ? " ★" : "");
        dev.octocraft.client.Theme.line(g, font, title, 112, midX(), top() + 22, GOLD, true);
        dev.octocraft.client.Theme.line(g, font, "Line " + lines + "/" + DivisionTemplate.LINE + " · Support " + sups + "/" + DivisionTemplate.SUPPORT,
                cardsX() - midX() - 118, midX() + 114, top() + 22, DIM, true);
        g.drawString(font, "Support companies", midX(), cellY(DivisionTemplate.LINE) - 10, DIM);
        for (int i = 0; i < slots.length; i++) {
            int cx = cellX(i), cy = cellY(i);
            boolean over = hover && mx >= cx && mx < cx + CELL_W && my >= cy && my < cy + CELL_H;
            UnitType u = UnitType.get(slots[i]);
            int fill = u == null ? 0x30000000 : switch (u.profile().arm()) {
                case UnitProfile.CAVALRY -> 0x60406A30;
                case UnitProfile.ARTILLERY -> 0x606A4030;
                case UnitProfile.SUPPORT -> 0x6040506A;
                default -> 0x60304A6A;
            };
            g.fill(cx, cy, cx + CELL_W, cy + CELL_H, over ? fill + 0x20000000 : fill);
            g.renderOutline(cx, cy, CELL_W, CELL_H, over ? 0xFFC8A45A : 0x60C8A45A);
            if (u != null) {
                dev.octocraft.client.Theme.line(g, font, ArmyScreen.shortName(u.id()), CELL_W - 4, cx + 3, cy + 2, TEXT, true);
                g.drawString(font, quality.men(u.men()) + " men", cx + 3, cy + 11, DIM);
                if (over) Tips.show(u.name() + "\nLeft click: remove. Right click: move or add another.");
            } else if (over) Tips.show(i < DivisionTemplate.LINE ? "An empty line slot: click a unit card to fill it" : "An empty support slot: pick from Support");
        }
    }

    private void renderSummary(GuiGraphics g, DivisionStats d, boolean hover, int mx, int my) {
        int sx = midX(), sy = summaryY(), sw = 4 * (CELL_W + 2);
        if (d.lineUnits + d.supportUnits == 0) { g.drawString(font, "Empty: click the unit cards to add companies.", sx, sy, DIM); return; }
        UnitType slowest = null;
        for (String id : slots) {
            UnitType u = UnitType.get(id);
            if (u != null && (slowest == null || u.stats().speed() < slowest.stats().speed())) slowest = u;
        }
        Division probe = new Division(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), "", "", Arrays.asList(slots), d.men, 0);
        probe.quality = quality.encode();
        Map<String, Integer> ammo = Logistics.fullLoad(probe);
        int horses = Logistics.horses(probe);
        String[][] rows = {
                {"Men " + d.men + " · cost " + d.cost + " (" + String.format("%.1f", d.costPerMan()) + " a man)",
                        "Coins from the treasury to raise it, and per man. Training, arms and strength move it a lot: a raw militia horde costs a"
                                + " fraction of a veteran elite per man."},
                {"Pay " + String.format("%.1f", d.upkeepPerDay()) + " a day · train " + d.trainSeconds / 60 + "m " + d.trainSeconds % 60 + "s",
                        "Its men's daily pay (" + dev.octocraft.world.law.Treasury.SOLDIER_PAY + " a man, x" + String.format("%.2f", d.upkeepFactor)
                                + " for horses, guns and veterans), and how long the barracks drill it"},
                {String.format("Attack %.0f · Defence %.0f · Shock %.0f", d.soft, d.defence, d.breakthrough),
                        "Firepower against men, staying power when attacked, and weight in the attack, summed over its companies"},
                {String.format("Morale %.0f · March %.1f km/h", d.org, d.speed),
                        "Organisation: how long it fights before it breaks. March: the slowest unit sets it" + (slowest == null ? "" : " (" + slowest.name() + ")")},
                {String.format("Range %.0f · reload %.1fs · aim %.0f%%", d.fireRange, d.reload, d.accuracy * 100),
                        "Its longest reach in blocks, the line's mean time between volleys and the share of aimed shots that tell"},
                {"Supply: ammo " + ammo.getOrDefault("octocraft:small_arms_ammo", 0) + ", shells " + ammo.getOrDefault("octocraft:artillery_shells", 0)
                        + ", food " + Logistics.foodLoad(probe) + ", fodder " + Logistics.fodderLoad(probe),
                        "A full load from the depots. It scales with the men raised (ammunition, food), the horses (" + horses
                                + ", fodder) and the batteries (shells), never with the number of units: big armies are fed by the same wagons and depots."}};
        for (String[] r : rows) {
            dev.octocraft.client.Theme.line(g, font, r[0], sw, sx, sy, TEXT, true);
            if (hover) Tips.region(mx, my, sx, sy - 1, sw, 10, r[1]);
            sy += 10;
        }
        StringBuilder b = new StringBuilder();
        for (DivisionStats.Bonus bo : d.bonuses) b.append(b.isEmpty() ? "" : ", ").append(bo.name());
        if (!b.isEmpty() && sy < cardsBottom() - 8) {
            String l = font.plainSubstrByWidth(b.toString(), sw);
            g.drawString(font, l, sx, sy, GOLD);
            if (hover) {
                StringBuilder tip = new StringBuilder();
                for (DivisionStats.Bonus bo : d.bonuses) tip.append(tip.isEmpty() ? "" : "\n").append(bo.penalty() ? "- " : "+ ").append(bo.name()).append(": ").append(bo.effect());
                Tips.region(mx, my, sx, sy - 1, sw, 10, tip.toString());
            }
        }
    }

    private void renderKit(GuiGraphics g, int x, int y, DivisionStats d, @Nullable TownRecord town, @Nullable TownState st, boolean hover, int mx, int my) {
        int ky = y + 176;
        dev.octocraft.client.Theme.line(g, font, "Kit needed" + (town == null ? "" : " / in " + town.name()), 138, x + 8, ky, DIM, true);
        ky += 11;
        for (var e : d.equipment.entrySet()) {
            if (ky > y + H - 38) { g.drawString(font, "…", x + 8, ky, DIM); break; }
            int have = st == null ? 0 : st.stockpile.getOrDefault(e.getKey(), 0);
            String name = TownState.item(e.getKey()).getDescription().getString();
            String c = e.getValue() + "/" + have;
            dev.octocraft.client.Theme.line(g, font, name, 136 - font.width(c) - 4, x + 8, ky, TEXT, true);
            g.drawString(font, c, x + 144 - font.width(c), ky, have >= e.getValue() ? GREEN : RED);
            if (hover) Tips.region(mx, my, x + 6, ky - 1, 140, 10, name + ": the design needs " + e.getValue() + ", "
                    + (town == null ? "no barracks town" : town.name() + " has " + have));
            ky += 10;
        }
    }

    /** why the saved design can't be raised at the town, as the server will judge it, or null */
    @Nullable
    private static String shortOf(@Nullable DivisionTemplate t, DivisionStats d, TownRecord town) {
        Nation n = ClientState.myNation();
        TownState st = ClientTowns.state(town.id());
        if (t == null || n == null || st == null) return null;
        String no = ArmyService.blocked(ClientState.snapshot, n, t, town, ClientTowns.towns(), ClientTowns::state);
        if (no != null) return no;
        List<String> miss = new ArrayList<>();
        d.equipment.forEach((k, v) -> { int have = st.stockpile.getOrDefault(k, 0); if (have < v) miss.add(v - have + " " + TownState.item(k).getDescription().getString()); });
        if (!miss.isEmpty()) return town.name() + " is short of " + String.join(", ", miss) + ".";
        return n.treasury < d.cost ? "Raising it costs " + d.cost + " coins; the treasury holds " + (int) n.treasury + "." : null;
    }

    /** why the nation can't raise one of these now at the town, or null */
    @Nullable
    private static String blocker(UnitType u, DivisionStats one, @Nullable TownRecord town, @Nullable TownState st) {
        if (town == null) return "No town has barracks.";
        if (st == null) return null;
        List<String> short_ = new ArrayList<>();
        for (var e : one.equipment.entrySet())
            if (st.stockpile.getOrDefault(e.getKey(), 0) < e.getValue()) short_.add(TownState.item(e.getKey()).getDescription().getString());
        return short_.isEmpty() ? null : town.name() + " is short of " + String.join(", ", short_) + ".";
    }

    private void renderCards(GuiGraphics g, @Nullable TownRecord town, @Nullable TownState st, boolean hover, int mx, int my) {
        int cx = cardsX(), cw = left() + W - 6 - cx;
        List<UnitType> c = cards();
        UnitType over = hover ? cardAt(mx, my) : null;
        int rows = (cardsBottom() - cardsTop()) / CARD_H;
        g.enableScissor(cx, cardsTop(), cx + cw, cardsBottom());
        for (int r = 0; r < rows && r + cardScroll < c.size(); r++) {
            UnitType u = c.get(r + cardScroll);
            DivisionStats one = one(u);
            UnitProfile p = u.profile();
            int ry = cardsTop() + r * CARD_H;
            g.fill(cx, ry, cx + cw, ry + CARD_H - 2, u == over ? 0x40FFFFFF : 0x28000000);
            String why = blocker(u, one, town, st);
            g.fill(cx + 2, ry + 3, cx + 5, ry + 8, why == null ? GREEN : RED);
            String costs = one.cost + "c";
            dev.octocraft.client.Theme.line(g, font, u.name() + (u.culture() != null ? " ✦" : ""), cw - 12 - font.width(costs), cx + 8, ry + 2, u.culture() != null ? GOLD : TEXT, true);
            g.drawString(font, costs, cx + cw - 3 - font.width(costs), ry + 2, GOLD);
            String line = one.men + " men · atk " + Math.round(one.soft) + " def " + Math.round(one.defence) + " · " + String.format("%.0f", one.speed) + " km/h"
                    + (p.skirmish() ? " · skirm." : "") + (p.chargeBonus() >= 1 ? " · charge" : "") + (p.indirect() ? " · indirect" : "");
            dev.octocraft.client.Theme.line(g, font, line, cw - 10, cx + 8, ry + 12, DIM, true);
            if (u == over) Tips.show(cardTip(u, one, p, why));
        }
        g.disableScissor();
        if (c.size() > rows) g.drawString(font, "↕ " + (cardScroll + 1) + "-" + Math.min(c.size(), cardScroll + rows) + " of " + c.size(),
                cx + cw - 70, cardsBottom() + 2, DIM);
    }

    private String cardTip(UnitType u, DivisionStats one, UnitProfile p, @Nullable String why) {
        StringBuilder eq = new StringBuilder();
        one.equipment.forEach((k, n) -> eq.append(eq.isEmpty() ? "" : ", ").append(n).append("× ").append(TownState.item(k).getDescription().getString()));
        var s = u.stats();
        return u.name() + (u.culture() != null ? " (" + dev.octocraft.town.Placement.cultureName(u.culture()) + " nations only)" : "") + "\n"
                + u.description() + "\n\n"
                + one.men + " men · " + one.cost + " coins to raise · " + String.format("%.1f", one.upkeepPerDay()) + " a day in pay\n"
                + String.format("Attack %.0f, defence %.0f, shock %.0f, morale %.0f, march %.0f km/h", one.soft, one.defence, one.breakthrough, one.org, one.speed) + "\n"
                + String.format("Range %.0f blocks, reload %.1f s, aim %.0f%%", p.fireRange(), p.reload(), p.accuracy() * 100)
                + (p.chargeBonus() > 0 ? String.format(", charge +%.0f%%", p.chargeBonus() * 100) : "")
                + (p.skirmish() ? ", skirmishes" : "") + (p.square() ? ", forms square" : "") + (p.pursuit() ? ", pursues" : "")
                + (p.indirect() ? ", fires over cover" : "") + (p.shock() > 1 ? String.format(", shakes morale x%.1f", p.shock()) : "")
                + (p.vsWorks() > 1 ? String.format(", x%.1f against works", p.vsWorks()) : "") + (p.digIn() > 1 ? String.format(", digs in x%.1f", p.digIn()) : "")
                + (p.fromYear() > 1830 ? "\nFrom the " + (p.fromYear() / 10 * 10) + "s." : "")
                + (s.recon() > 0 ? "\nScouts (recon " + Math.round(s.recon()) + ")." : "")
                + "\nNeeds: " + eq
                + "\n" + (why == null ? "Can be raised now." : why)
                + "\nClick to add it to the first free " + (u.support() ? "support" : "line") + " slot.";
    }

    @Override
    public void onClose() { minecraft.setScreen(parent); }
}
