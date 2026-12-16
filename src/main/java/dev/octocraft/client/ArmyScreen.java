package dev.octocraft.client;

import dev.octocraft.client.army.ClientArmy;
import dev.octocraft.client.ui.Choice;
import dev.octocraft.client.ui.ContextMenu;
import dev.octocraft.client.ui.DoubleClick;
import dev.octocraft.client.ui.Dropdown;
import dev.octocraft.client.ui.FilterSortBar;
import dev.octocraft.client.ui.Tips;
import dev.octocraft.client.ui.UiMemory;
import dev.octocraft.client.ui.UiOverlay;
import dev.octocraft.network.OctoNetwork;
import dev.octocraft.town.TownState;
import dev.octocraft.war.ArmyService;
import dev.octocraft.war.Command;
import dev.octocraft.war.Division;
import dev.octocraft.war.DivisionStats;
import dev.octocraft.war.DivisionTemplate;
import dev.octocraft.war.Doctrine;
import dev.octocraft.war.General;
import dev.octocraft.war.UnitType;
import dev.octocraft.world.Nation;
import dev.octocraft.world.TownRecord;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
import javax.annotation.Nullable;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * The army: the nation's formations to raise (with what each needs from the chosen barracks town), the divisions
 * raised and the generals. The division and general lists can be narrowed, sorted and searched; a right click (or a
 * row's ▾) offers what can be done with one, a double click finds a division on the map. The tab, the town and the
 * filters are remembered while the game runs.
 */
public class ArmyScreen extends Screen implements StrategicUi {
    private static final int MAX_W = 660, MAX_H = 380, ROW = 22;
    private int W = MAX_W, H = MAX_H;
    private static final int GOLD = Theme.BRASS, TEXT = Theme.PAPER, DIM = Theme.DIM, GREEN = Theme.GREEN, RED = Theme.RED;
    private static final Map<String, String> SHORT = Map.ofEntries(
            Map.entry("light_infantry", "Line inf."), Map.entry("rifle_company", "Rifles"), Map.entry("grenadiers", "Grenadiers"),
            Map.entry("militia", "Militia"), Map.entry("artillery", "Field bty"),
            Map.entry("siege_battery", "Siege bty"), Map.entry("cavalry", "Hussars"),
            Map.entry("heavy_cavalry", "Cuirassiers"), Map.entry("dragoons", "Dragoons"), Map.entry("engineers", "Sappers"), Map.entry("marines", "Marines"),
            Map.entry("highlanders", "Highlanders"), Map.entry("sharpshooters", "Sharpshtrs"), Map.entry("zouaves", "Zouaves"),
            Map.entry("guard_infantry", "Guard"), Map.entry("grenzer", "Grenzer"), Map.entry("bersaglieri", "Bersaglieri"),
            Map.entry("cazadores", "Cazadores"), Map.entry("cossacks", "Cossacks"), Map.entry("fieldjagers", "Fältjägare"),
            Map.entry("colonial_infantry", "KNIL"), Map.entry("bashi_bazouks", "Bashi-bzk"), Map.entry("gauchos", "Gauchos"),
            Map.entry("kiheitai", "Kiheitai"), Map.entry("ever_victorious", "E.V. Army"),
            Map.entry("hq", "Staff"), Map.entry("supply_company", "Commissariat"), Map.entry("radio_company", "Telegraph"),
            Map.entry("field_hospital", "Ambulance"), Map.entry("engineer_company", "Pontoons"), Map.entry("recon_company", "Scouts"),
            Map.entry("artillery_company", "Horse arty"), Map.entry("military_police", "Provost"), Map.entry("balloon_company", "Balloon"), Map.entry("division_staff", "Div. staff"), Map.entry("observers", "Signallers"),
            Map.entry("light_company", "Light inf."), Map.entry("lancers", "Lancers"), Map.entry("mounted_rifles", "Mtd rifles"),
            Map.entry("howitzer_battery", "Howitzers"), Map.entry("rocket_battery", "Rockets"), Map.entry("gatling_section", "Gatlings"),
            Map.entry("mg_company", "MG coy"), Map.entry("mortar_company", "Mortars"), Map.entry("storm_company", "Storm trps"), Map.entry("qf_battery", "QF bty"), Map.entry("heavy_howitzer_battery", "Hvy how."),
            Map.entry("siege_howitzer_battery", "Siege how."), Map.entry("long_range_battery", "Long guns"), Map.entry("aa_battery", "AA bty"),
            Map.entry("armoured_car_troop", "Arm. cars"), Map.entry("tank_company", "Tanks"), Map.entry("light_tank_company", "Lt tanks"));

    private final Screen parent;
    /** the tab: set from the session memory, or by a test before the screen opens */
    boolean divisionsTab, generalsTab;
    /** the design being edited: its id ("" = new, unsaved), name and 20 slots */
    private String editId = "";
    private String editName = "New division";
    private final String[] slots = new String[DivisionTemplate.LINE + DivisionTemplate.SUPPORT];
    private int seenVersion, ticks;
    private EditBox nameBox;
    private final Scroller scroll = new Scroller(this::rebuildWidgets);

    final FilterSortBar<Division> divisionBar = new FilterSortBar<Division>("army.divisions", this::rebuildWidgets)
            .filter("All divisions", d -> true)
            .filter("Ready", d -> !d.training(), "Raised and able to take orders")
            .filter("Training", Division::training, "Still being drilled at the barracks")
            .filter("In barracks", Division::stationed, "Stationed in a barracks, off the field (war.Barracks)")
            .filter("In the field", d -> !d.stationed() && !d.training())
            .filter("In battle", d -> ClientArmy.inBattle(d.id))
            .filter("Short of supplies", ArmyScreen::shortOfSupplies, "Ammunition, food or (with horses) fodder below 20%")
            .filter("Without a general", d -> commanderOf(d.id) == null)
            .filter("Formation: line", d -> d.foot == dev.octocraft.war.Drill.Form.LINE)
            .filter("Formation: column", d -> d.foot == dev.octocraft.war.Drill.Form.COLUMN)
            .filter("Formation: square or skirmish", d -> d.foot == dev.octocraft.war.Drill.Form.SQUARE || d.foot == dev.octocraft.war.Drill.Form.SKIRMISH)
            .filter("Detachments", d -> d.parent != null, "Units split off a division (they rejoin it from the map)")
            .filter("Routing or shattered", d -> d.routing || d.shattered)
            .sort("Name", Comparator.comparing((Division d) -> d.name, String.CASE_INSENSITIVE_ORDER))
            .sort("Most men", Comparator.comparingInt((Division d) -> -d.men))
            .sort("Strength", Comparator.comparingDouble((Division d) -> -d.men * d.equipment),
                    "Men times how well equipped they are")
            .sort("Lowest supplies first", Comparator.comparingDouble(ArmyScreen::lowestSupply))
            .sort("Barracks town", Comparator.comparing((Division d) -> ClientTowns.town(d.home).map(TownRecord::name).orElse("?")))
            .search(d -> d.name)
            .counting(this::divisions);

    final FilterSortBar<General> generalBar = new FilterSortBar<General>("army.generals", this::rebuildWidgets)
            .filter("All generals", g -> true)
            .filter("Leading a division", g -> g.division != null)
            .filter("Without a division", g -> g.division == null)
            .filter("On an operation", g -> g.plan != General.Plan.NONE)
            .sort("Name", Comparator.comparing((General g) -> g.name, String.CASE_INSENSITIVE_ORDER))
            .sort("Most battles", Comparator.comparingInt((General g) -> -g.battles))
            .sort("Largest army", Comparator.comparingInt((General g) -> -g.army().size()))
            .search(g -> g.title())
            .counting(this::generals);

    public ArmyScreen(Screen parent) {
        super(Component.literal("Army"));
        this.parent = parent;
        Arrays.fill(slots, "");
        int tab = UiMemory.getInt("army.tab", 0);
        divisionsTab = tab == 1;
        generalsTab = tab == 2;
    }

    @Override
    public boolean isPauseScreen() { return false; }

    public static String shortName(String id) { return SHORT.getOrDefault(id, id); }

    private int left() { return (width - W) / 2; }

    private int top() { return Math.max(4, (height - H) / 2); }

    private List<DivisionTemplate> designs() {
        Nation n = ClientState.myNation();
        if (n == null) return List.of();
        return ClientState.snapshot.templates.stream().filter(t -> t.nation.equals(n.id)).toList();
    }

    List<Division> divisions() {
        Nation n = ClientState.myNation();
        if (n == null) return List.of();
        return ClientState.snapshot.divisions.stream().filter(d -> d.nation.equals(n.id)).toList();
    }

    private static boolean shortOfSupplies(Division d) {
        int horses = dev.octocraft.war.Logistics.horses(d);
        return d.supply < 0.2 || d.food < 0.2 || horses > 0 && d.fodder < 0.2;
    }

    private static double lowestSupply(Division d) {
        int horses = dev.octocraft.war.Logistics.horses(d);
        return Math.min(Math.min(d.supply, d.food), horses > 0 ? d.fodder : 1);
    }

    /** the nation's towns that have barracks */
    private List<TownRecord> barracksTowns() {
        Nation n = ClientState.myNation();
        List<TownRecord> out = new ArrayList<>();
        if (n == null) return out;
        for (TownRecord t : ClientTowns.towns()) {
            TownState st = ClientTowns.state(t.id());
            if (n.id.equals(t.nation()) && st != null && st.stats != null && st.stats.barracks > 0) out.add(t);
        }
        return out;
    }

    /** the barracks town chosen to raise at (remembered), or the first one */
    private TownRecord trainTown() {
        List<TownRecord> l = barracksTowns();
        String want = UiMemory.get("army.town", "");
        for (TownRecord t : l) if (t.id().toString().equals(want)) return t;
        return l.isEmpty() ? null : l.get(0);
    }

    private ArmyService.Manpower manpower() {
        Nation n = ClientState.myNation();
        return n == null ? null : ArmyService.manpower(ClientState.snapshot, ClientTowns.towns(), ClientTowns::state, n.id);
    }

    private DivisionStats stats() {
        return DivisionStats.of(Arrays.asList(slots).subList(0, DivisionTemplate.LINE),
                Arrays.asList(slots).subList(DivisionTemplate.LINE, slots.length));
    }

    void load(DivisionTemplate t) {
        editId = t == null ? "" : t.id.toString();
        editName = t == null ? "New division" : t.name;
        List<String> s = t == null ? List.of() : t.slots();
        for (int i = 0; i < slots.length; i++) slots[i] = i < s.size() ? s.get(i) : "";
    }

    private static void send(ArmyService.Op op, String a, String b, List<String> s) {
        PacketDistributor.sendToServer(new OctoNetwork.ArmyRequest(op.ordinal(), a, b, s));
    }

    // ---------------------------------------------------------------- widgets

    private void tab(int t) {
        divisionsTab = t == 1;
        generalsTab = t == 2;
        UiMemory.put("army.tab", t);
        logOf = null;
        rebuildWidgets();
    }

    @Override
    protected void init() {
        W = Theme.fit(width, MAX_W);
        H = Math.min(MAX_H, height - 8);
        seenVersion = ClientState.version;
        int x = left(), y = top();
        boolean leader = ClientState.may(dev.octocraft.world.Council.Power.ARMY);
        int tw = 64, tx = x + W - 3 * (tw + 3) - 5;
        addRenderableWidget(Theme.button(Component.literal("Raise"), b -> tab(0)).bounds(tx, y + 4, tw, 16)
                .tooltip(Tooltip.create(Component.literal("The nation's formations: what each needs, and raising one"))).build()).active = divisionsTab || generalsTab;
        addRenderableWidget(Theme.button(Component.literal("Divisions"), b -> tab(1)).bounds(tx + tw + 3, y + 4, tw, 16)
                .tooltip(Tooltip.create(Component.literal("The divisions raised: men, supplies, generals, status"))).build()).active = !divisionsTab || generalsTab;
        addRenderableWidget(Theme.button(Component.literal("Generals"), b -> tab(2)).bounds(tx + 2 * (tw + 3), y + 4, tw, 16)
                .tooltip(Tooltip.create(Component.literal("Raise generals and see their reports"))).build()).active = !generalsTab;
        addRenderableWidget(Theme.button(Component.translatable("gui.back"), b -> onClose()).bounds(x + Theme.PAD, y + H - 24, 60, 18).build());
        if (generalsTab) initGenerals(x, y, leader);
        else if (divisionsTab) initDivisions(x, y, leader);
        else initDesigns(x, y, leader);
    }

    /** the nation's three formations, cheapest first */
    private List<DivisionTemplate> formations() {
        List<DivisionTemplate> out = new ArrayList<>();
        Nation n = ClientState.myNation();
        if (n == null) return out;
        for (dev.octocraft.war.Formations.Tier t : dev.octocraft.war.Formations.Tier.values()) {
            UUID id = dev.octocraft.war.Formations.id(n.id, t);
            for (DivisionTemplate d : designs()) if (d.id.equals(id)) out.add(d);
        }
        return out;
    }

    private int colW() { return (W - 12) / Math.max(3, formations().size()); }

    /** why the formation can't be raised now, or null */
    @Nullable
    private String raiseBlocker(DivisionTemplate t, @Nullable TownRecord town) {
        if (!ClientState.may(dev.octocraft.world.Council.Power.ARMY)) return "Only the nation's leader raises troops.";
        if (town == null) return "No town has barracks: build one (Military buildings).";
        TownState st = ClientTowns.state(town.id());
        if (st == null) return null;
        String no = ArmyService.blocked(ClientState.snapshot, ClientState.myNation(), t, town, ClientTowns.towns(), ClientTowns::state);
        if (no != null) return no;
        List<String> missing = new ArrayList<>();
        for (var e : t.stats(ClientState.snapshot, ClientState.myNation()).equipment.entrySet())
            if (st.stockpile.getOrDefault(e.getKey(), 0) < e.getValue()) missing.add(TownState.item(e.getKey()).getDescription().getString());
        if (!missing.isEmpty()) return town.name() + " is short of " + String.join(", ", missing) + " (the server checks again when you raise).";
        Nation n = ClientState.myNation();
        if (n != null && n.treasury < t.stats(ClientState.snapshot, ClientState.myNation()).cost) return "Raising it costs " + t.stats(ClientState.snapshot, ClientState.myNation()).cost + " coins; the treasury holds " + (int) n.treasury + ".";
        return null;
    }

    private void initDesigns(int x, int y, boolean leader) {
        TownRecord town = trainTown();
        int by = y + H - 24;
        List<TownRecord> bt = barracksTowns();
        ArmyService.Manpower mp = manpower();
        Dropdown<String> where = new Dropdown<>(x + W - 172, by, 164, 18, "At", () -> bt.stream().map(t -> {
            int[] here = mp == null ? new int[] {0, 0} : mp.towns().getOrDefault(t.id(), new int[] {0, 0});
            TownState st = ClientTowns.state(t.id());
            return new Choice<>(t.id().toString(), t.name() + "  (" + Math.max(0, here[0] - here[1]) + " beds free)", true,
                    (st == null ? "" : st.population + " civilians. ") + "Its barracks house the men; its stock equips them.");
        }).toList(), town == null ? null : town.id().toString(), id -> { UiMemory.put("army.town", id); rebuildWidgets(); });
        where.active = !bt.isEmpty();
        where.setTooltip(Tooltip.create(Component.literal(bt.isEmpty() ? "No town has barracks yet: build one (Military buildings)."
                : "The town whose barracks house the men and whose stockpile equips them")));
        addRenderableWidget(where);
        addRenderableWidget(Theme.button(Component.literal("Design an army…"), b -> minecraft.setScreen(new dev.octocraft.client.army.ArmyBuilderScreen(this)))
                .bounds(x + 72, by, 100, 18).tooltip(Tooltip.create(Component.literal(
                        "The army designer: build your own armies from every unit type, set their training, arms and strength, save them and raise them again and again"))).build());
        List<DivisionTemplate> f = formations();
        for (int i = 0; i < f.size(); i++) {
            DivisionTemplate t = f.get(i);
            int cx = x + 6 + i * colW();
            String label = font.width("Raise " + t.name) <= colW() - 16 ? "Raise " + t.name : "Raise";
            String why = raiseBlocker(t, town);
            Button raise = addRenderableWidget(Theme.button(Component.literal(label),
                    b -> send(ArmyService.Op.TRAIN, t.id.toString(), trainTown().id().toString(), List.of()))
                    .bounds(cx + 4, by - 26, colW() - 12, 18).build());
            raise.active = leader && town != null;
            raise.setTooltip(Tooltip.create(Component.literal(why != null ? why
                    : "Raise a " + t.name + " at " + town.name() + ": the men leave its people, the equipment its stock. Press again to raise another.")));
        }
    }

    /** right-hand columns of the division list, from the right edge: menu, status, general, supplies, men, home */
    private int colMenu() { return left() + W - 22; }

    private int colStatus() { return colMenu() - 64; }

    private int colGeneral() { return colStatus() - 104; }

    private int colSupply() { return colGeneral() - 78; }

    private int colMen() { return colSupply() - 34; }

    private int colHome() { return colMen() - 76; }

    private boolean showHome() { return colHome() - (left() + 8) >= 100; }

    private int listTop() { return top() + 70; }

    private int listBottom() { return top() + H - 30; }

    private void initDivisions(int x, int y, boolean leader) {
        divisionBar.layout(x + Theme.PAD, y + 36, W - 2 * Theme.PAD).forEach(this::addRenderableWidget);
        divisionBar.refocus(this);
        List<Division> shown = divisionBar.apply(divisions());
        scroll.place(x + 4, listTop(), x + W - 4, listBottom());
        scroll.content(shown.size() * ROW);
        boolean anyGenerals = !generals().isEmpty();
        for (int i = 0; i < shown.size(); i++) {
            Division d = shown.get(i);
            int ry = scroll.y(i * ROW) + 2;
            General cur = commanderOf(d.id);
            Dropdown<String> gd = new Dropdown<>(colGeneral(), ry, 98, 17, "", () -> generalChoices(d), generalValue(d), v -> setGeneral(d, v));
            gd.active = leader && anyGenerals;
            gd.setTooltip(Tooltip.create(Component.literal((cur == null ? "No general." : (d.id.equals(cur.division) ? "Led by " : "In the army of ")
                    + cur.title() + " (" + cur.traitList() + ", " + cur.battles + " battles).")
                    + (!anyGenerals ? "\nRaise a general on the Generals tab first." : !leader ? "\nOnly the leader assigns generals."
                    : "\nA general leads one division; attached divisions (›) follow his operations."))));
            addRenderableWidget(scroll.clip(gd));
            addRenderableWidget(scroll.clip(Theme.button(Component.literal("▾"), b -> divisionMenu(d, b.getX(), b.getY() + b.getHeight()))
                    .bounds(colMenu(), ry, 14, 17).tooltip(Tooltip.create(Component.literal("Orders, renaming, disbanding (or right-click the row)"))).build()));
        }
    }

    // ---------------------------------------------------------------- generals

    List<General> generals() {
        Nation n = ClientState.myNation();
        if (n == null) return List.of();
        return ClientState.snapshot.generals.stream().filter(g -> g.nation.equals(n.id)).toList();
    }

    @Nullable
    private static General commanderOf(UUID div) {
        Nation n = ClientState.myNation();
        if (n == null) return null;
        for (General g : ClientState.snapshot.generals) if (g.nation.equals(n.id) && g.commands(div)) return g;
        return null;
    }

    /** a division's general as a choice value: "" none, "lead|id" or "attach|id" */
    private static String generalValue(Division d) {
        General cur = commanderOf(d.id);
        if (cur == null) return "";
        return (d.id.equals(cur.division) ? "lead|" : "attach|") + cur.id;
    }

    private List<Choice<String>> generalChoices(Division d) {
        List<Choice<String>> out = new ArrayList<>();
        out.add(new Choice<>("", "-  no general", true, "Out of any general's hands: it takes your orders only"));
        for (General g : generals()) {
            if (g.division == null || g.division.equals(d.id))
                out.add(new Choice<>("lead|" + g.id, g.name, true, g.title() + " (" + g.traitList() + ") leads it himself"));
            if (!d.id.equals(g.division))
                out.add(new Choice<>("attach|" + g.id, "› " + g.name + "'s army", true,
                        "Attach it to the army of " + g.title() + ": it follows his operations"));
        }
        return out;
    }

    /** puts the division under the chosen general (or none) */
    private void setGeneral(Division d, String choice) {
        String div = d.id.toString();
        General cur = commanderOf(d.id);
        if (choice.isEmpty()) {                                              // none: out of his hands
            if (cur != null && d.id.equals(cur.division)) send(ArmyService.Op.ASSIGN_GENERAL, cur.id.toString(), "", List.of());
            else if (cur != null) send(ArmyService.Op.ATTACH_DIVISION, cur.id.toString(), div, List.of());
            return;
        }
        String[] p = choice.split("\\|", 2);
        if (p[0].equals("lead")) send(ArmyService.Op.ASSIGN_GENERAL, p[1], div, List.of());
        else send(ArmyService.Op.ATTACH_DIVISION, p[1], div, List.of());
    }

    /** selects divisions on the commander's map and looks at the first (the strategic view, or the world map) */
    private void showOnMap(List<UUID> ids) {
        ClientArmy.SELECTED.clear();
        ClientArmy.SELECTED.addAll(ids);
        Division first = divisions().stream().filter(d -> ids.contains(d.id)).findFirst().orElse(null);
        if (first == null) return;
        if (StrategicCamera.isActive()) {
            StrategicCamera.lookAt(first.x, first.z);
            minecraft.setScreen(new StrategicMapScreen());
        } else {
            dev.octocraft.client.worldmap.WorldMapScreen.focus(first.x, first.z, 2);
            minecraft.setScreen(new dev.octocraft.client.worldmap.WorldMapScreen(this));
        }
    }

    private static void order(Division d, Command.Op op, String arg) {
        ClientArmy.sendIds(op.ordinal(), List.of(d.id.toString()), List.of(), arg, false);
    }

    private static String orderHelp(dev.octocraft.war.Order.Type t) {
        return t.title + ": " + t.help;
    }

    /** a division's menu: find it, orders, its general, rename, disband */
    void divisionMenu(Division d, double mx, double my) {
        boolean leader = ClientState.may(dev.octocraft.world.Council.Power.ARMY);
        boolean ready = !d.training();
        String notReady = "Still training: it takes orders once it's raised.";
        ContextMenu m = ContextMenu.titled(d.name + " · " + d.men + " men")
                .item("Show on the map", d.placed, d.placed ? "Select it on the commander's map and look at it (double-click does the same)"
                        : "Not in the field yet", () -> showOnMap(List.of(d.id)))
                .separator()
                .item("Hold and dig in", ready, ready ? orderHelp(dev.octocraft.war.Order.Type.HOLD) : notReady, () -> order(d, Command.Op.ORDER, "HOLD"))
                .item("Reserve", ready, ready ? orderHelp(dev.octocraft.war.Order.Type.RESERVE) : notReady, () -> order(d, Command.Op.ORDER, "RESERVE"))
                .item("Resupply", ready, ready ? orderHelp(dev.octocraft.war.Order.Type.RESUPPLY) : notReady, () -> order(d, Command.Op.ORDER, "RESUPPLY"))
                .item("Stop all orders", ready, ready ? "Cancel its orders: it stands where it is" : notReady, () -> order(d, Command.Op.STOP, ""))
                .separator()
                .item(d.stationed() ? "Transfer to…" : "Station at…", leader && ready && d.parent == null,
                        !leader ? "Only the nation's leader commands the army." : !ready ? notReady : d.parent != null ? "A detachment: rejoin it first."
                                : "Choose a barracks: it marches there (or goes by troop train between barracks the railway joins)",
                        () -> dev.octocraft.client.army.BarracksUi.stationMenu(List.of(d), mx, my));
        if (d.stationed())
            m.item("Muster", leader && d.railTo == null, leader ? "Bring it out to the field beside its barracks" : "Only the nation's leader commands the army.",
                    () -> send(ArmyService.Op.MUSTER, d.id.toString(), "", List.of()));
        m.item((d.returnIdle ? "☑" : "☐") + " Return to barracks when idle", leader, leader
                        ? "Once its orders are done and the fighting is over, it marches to the nearest barracks with room"
                        : "Only the nation's leader commands the army.",
                () -> send(ArmyService.Op.RETURN_IDLE, d.id.toString(), "toggle", List.of()))
                .separator();
        General cur = commanderOf(d.id);
        if (cur != null)
            m.item("Out of " + cur.name + "'s hands", leader, leader ? "No general: it takes your orders only" : "Only the leader assigns generals.",
                    () -> setGeneral(d, ""));
        m.item("Rename…", () -> minecraft.setScreen(new NamePromptScreen(this, Component.literal("Rename division"), Component.literal(d.name),
                        d.name, 1, ArmyService.NAME_MAX, name -> order(d, Command.Op.RENAME, name))))
                .separator()
                .item("Disband", leader, leader ? "The men go home to their town and the equipment back into its stockpile."
                        : "Only the nation's leader disbands divisions.", () -> send(ArmyService.Op.DISBAND, d.id.toString(), "", List.of()));
        m.openAt(mx, my);
    }

    /** the general whose log is open (null: the list) */
    private java.util.UUID logOf;
    /** the general whose skills page is open (null: the list) */
    private java.util.UUID skillsOf;
    /** the academy picked for officer school: an index into academyChoices() (0: whichever has a free place) */
    private int academyPick;

    /**
     * the academy choices: null first (the server picks the first with a free place), then the nation's academies the
     * client knows of. Kept as a plain list so a dropdown can replace the cycling button later.
     */
    private List<General.Academy> academyChoices(Nation n) {
        List<General.Academy> out = new ArrayList<>();
        out.add(null);
        out.addAll(General.academies(ClientTowns.towns(), ClientTowns::state, n.id));
        return out;
    }

    private String academyLabel(General.Academy a) {
        if (a == null) return "Academy: any with a free place";
        int used = General.students(ClientState.snapshot.generals, a.town());
        return "Academy: " + a.name() + " (" + (a.places() - used) + " of " + a.places() + " free)";
    }

    private long clientTime() { return minecraft != null && minecraft.level != null ? minecraft.level.getGameTime() : 0; }

    /** the skills page's buttons: the academy choice, a Study button a skill, or Recall while he is away */
    private void initSkills(int x, int y, boolean leader, Nation n) {
        General gen = generals().stream().filter(o -> o.id.equals(skillsOf)).findFirst().orElse(null);
        if (gen == null) return;
        String gid = gen.id.toString();
        int sy = y + 78;
        if (gen.atSchool()) {
            Button rc = addRenderableWidget(dev.octocraft.client.Theme.button(Component.literal("Recall"),
                    b -> send(ArmyService.Op.SCHOOL, gid, "RECALL", List.of())).bounds(x + W - 90, sy + 4 * 32 + 10, 82, 18).build());
            rc.active = leader;
            rc.setTooltip(Tooltip.create(Component.literal("Call him back now: the course is lost, and the fee is not refunded.")));
            return;
        }
        List<General.Academy> choices = academyChoices(n);
        academyPick = Math.floorMod(academyPick, choices.size());
        General.Academy pick = choices.get(academyPick);
        Button ac = addRenderableWidget(dev.octocraft.client.Theme.button(Component.literal(academyLabel(pick)),
                b -> { academyPick++; rebuildWidgets(); }).bounds(x + 8, sy + 4 * 32 + 10, 260, 18).build());
        ac.setTooltip(Tooltip.create(Component.literal("Click for the next academy. A Military Academy (or the Ecole Polytechnique)"
                + " takes one student at a time.")));
        for (General.Skill s : General.Skill.values()) {
            int to = gen.level(s) + 1;
            double cost = General.schoolCost(to);
            boolean can = to <= General.SCHOOL_CAP;
            Button st = addRenderableWidget(dev.octocraft.client.Theme.button(Component.literal(can
                            ? "Study (" + Math.round(cost) + ", " + General.schoolTicks(to) / 1200 + " min)" : "Battle only"),
                    b -> send(ArmyService.Op.SCHOOL, gid, s.name() + "|" + (pick == null ? "" : pick.town().toString()), List.of()))
                    .bounds(x + W - 140, sy + 2, 132, 18).build());
            st.active = leader && can && n.treasury >= cost && choices.size() > 1
                    && (pick == null || General.students(ClientState.snapshot.generals, pick.town()) < pick.places());
            st.setTooltip(Tooltip.create(Component.literal(can
                    ? "Send him to officer school to study " + s.title + " (to level " + to + "). He gives up his division and army, which keep"
                    + " their orders, and is away " + General.schoolTicks(to) / 1200 + " minutes. " + Math.round(cost) + " from the treasury."
                    + (choices.size() > 1 ? "" : " The nation has no Military Academy yet.")
                    : "The academy teaches up to level " + General.SCHOOL_CAP + ": the rest only comes in battle.")));
            sy += 32;
        }
    }

    private void renderSkills(GuiGraphics g, int x, int y, General gen) {
        g.drawString(font, gen.title() + (gen.traits.isEmpty() ? "" : " (" + gen.traitList() + ")"), x + 8, y + 50, GOLD);
        g.drawString(font, gen.battles + " battles. Skills rise with battle (a victory teaches more than a defeat) and at officer school.",
                x + 8, y + 62, DIM);
        int sy = y + 78;
        for (General.Skill s : General.Skill.values()) {
            int l = gen.level(s);
            g.drawString(font, s.title + "  " + l + " / " + General.MAX_LEVEL, x + 8, sy + 2, TEXT);
            int bx = x + 120, bw = Math.max(60, W - 140 - 140), p = (int) Math.round(bw * gen.progress(s));
            g.fill(bx, sy + 2, bx + bw, sy + 10, 0xFF303030);
            g.fill(bx, sy + 2, bx + p, sy + 10, l >= General.MAX_LEVEL ? GOLD : GREEN);
            String need = l >= General.MAX_LEVEL ? "top level" : Math.round(gen.skillXp[s.ordinal()]) + " / " + Math.round(General.need(l)) + " to " + (l + 1);
            g.drawString(font, need, bx + 4, sy + 12, DIM);
            Theme.line(g, font, s.effect, W - 20, x + 8, sy + 22, DIM, true);
            sy += 32;
        }
        if (gen.atSchool()) {
            long now = clientTime(), left = Math.max(0, gen.schoolUntil - now) / 20;
            String line = "At the academy at " + gen.schoolName + ": " + gen.studying.title + " " + gen.level(gen.studying) + " to "
                    + (gen.level(gen.studying) + 1) + ", " + left / 60 + ":" + String.format("%02d", left % 60) + " left";
            Theme.line(g, font, line, W - 110, x + 8, sy + 10, TEXT, true);
            int bw = Math.max(60, W - 120), p = (int) Math.round(bw * gen.schoolProgress(now));
            g.fill(x + 8, sy + 22, x + 8 + bw, sy + 28, 0xFF303030);
            g.fill(x + 8, sy + 22, x + 8 + p, sy + 28, GREEN);
        }
    }

    private void initGenerals(int x, int y, boolean leader) {
        Nation n = ClientState.myNation();
        if (n == null) return;
        String why = !leader ? "Only the nation's leader raises generals."
                : n.treasury < General.COST ? "Costs " + Math.round(General.COST) + "; the treasury has " + Math.round(n.treasury) + "."
                : generals().size() >= General.MAX_PER_NATION ? "A nation keeps at most " + General.MAX_PER_NATION + " generals." : null;
        Button raise = addRenderableWidget(Theme.button(Component.literal("Raise a general (" + Math.round(General.COST) + ")"),
                b -> minecraft.setScreen(new NamePromptScreen(this, Component.literal("Raise a general"), Component.literal("His name"),
                        General.randomName(n.culture, new java.util.Random()), 1, General.NAME_MAX,
                        name -> send(ArmyService.Op.RAISE_GENERAL, name, "", List.of())))).bounds(x + W - 160, y + H - 24, 152, 18).build());
        raise.active = why == null;
        raise.setTooltip(Tooltip.create(Component.literal("A general costs " + Math.round(General.COST) + " from the treasury. He comes with a"
                + " period name (change it if you like), one or two traits and four skills at level 1-2. Battle brings rank and skill; a Military Academy trains a skill."
                + (why == null ? "" : "\n" + why))));
        if (logOf != null || skillsOf != null) {
            addRenderableWidget(Theme.button(Component.literal("All generals"), b -> { logOf = null; skillsOf = null; rebuildWidgets(); })
                    .bounds(x + W - 266, y + H - 24, 102, 18).build());
            if (skillsOf != null) initSkills(x, y, leader, n);
            return;
        }
        generalBar.layout(x + Theme.PAD, y + 36, W - 2 * Theme.PAD).forEach(this::addRenderableWidget);
        generalBar.refocus(this);
        List<General> shown = generalBar.apply(generals());
        scroll.place(x + 4, listTop(), x + W - 4, listBottom());
        scroll.content(shown.size() * ROW);
        for (int i = 0; i < shown.size(); i++) {
            General g = shown.get(i);
            int ry = scroll.y(i * ROW) + 2;
            addRenderableWidget(scroll.clip(Theme.button(Component.literal("Skills"), b -> { skillsOf = g.id; rebuildWidgets(); })
                    .bounds(x + W - 130, ry, 52, 17).tooltip(Tooltip.create(Component.literal("His skills, what the next level needs, and officer school"))).build()));
            addRenderableWidget(scroll.clip(Theme.button(Component.literal("Log"), b -> { logOf = g.id; rebuildWidgets(); })
                    .bounds(x + W - 76, ry, 50, 17).tooltip(Tooltip.create(Component.literal("His reports, newest last"))).build()));
            addRenderableWidget(scroll.clip(Theme.button(Component.literal("▾"), b -> generalMenu(g, b.getX(), b.getY() + b.getHeight()))
                    .bounds(x + W - 22, ry, 14, 17).tooltip(Tooltip.create(Component.literal("Rename, retire, his operation (or right-click the row)"))).build()));
        }
    }

    private static void operation(General g, String arg) {
        PacketDistributor.sendToServer(new OctoNetwork.ArmyRequest(ArmyService.Op.OPERATION.ordinal(), g.id.toString(), arg, List.of()));
    }

    void generalMenu(General g, double mx, double my) {
        boolean leader = ClientState.may(dev.octocraft.world.Council.Power.ARMY);
        String notLeader = "Only the nation's leader commands generals.";
        boolean op = g.plan != General.Plan.NONE;
        ContextMenu.titled(g.title())
                .item("Read his log", () -> { logOf = g.id; rebuildWidgets(); })
                .item("Skills and officer school", () -> { skillsOf = g.id; rebuildWidgets(); })
                .item(g.adviseOnly ? "Let him command" : "Advise only (you command)", leader, !leader ? notLeader : g.adviseOnly
                        ? "He may be given operations again and acts on his own"
                        : "He keeps his bonuses but never acts on his own: you give every order. Ends his operation",
                        () -> send(ArmyService.Op.ADVISE, g.id.toString(), g.adviseOnly ? "off" : "on", List.of()))
                .item("Risk: " + g.risk.title + ". Change to " + g.risk.next().title, leader, !leader ? notLeader : g.risk.next().what,
                        () -> send(ArmyService.Op.RISK, g.id.toString(), g.risk.next().name(), List.of()))
                .item("Show his army on the map", !g.army().isEmpty(), g.army().isEmpty() ? "He has no divisions: put him at the head of one on the Divisions tab"
                        : "Select his " + g.army().size() + " division(s) on the commander's map", () -> showOnMap(g.army()))
                .separator()
                .item("Halt the operation", leader && op, !leader ? notLeader : op ? "The army stands where it is" : "He has no operation",
                        () -> operation(g, "HALT"))
                .item("Return home", leader && op, !leader ? notLeader : op ? "End the operation: the army marches home" : "He has no operation",
                        () -> operation(g, "RETURN"))
                .separator()
                .item("Rename…", leader, leader ? null : notLeader, () -> minecraft.setScreen(new NamePromptScreen(this, Component.literal("Rename general"),
                        Component.literal("His name"), g.name, 1, General.NAME_MAX,
                        name -> send(ArmyService.Op.RENAME_GENERAL, g.id.toString(), name, List.of()))))
                .item("Retire", leader, leader ? "He leaves the army (the money is not refunded); his divisions stay." : notLeader,
                        () -> send(ArmyService.Op.DISMISS_GENERAL, g.id.toString(), "", List.of()))
                .openAt(mx, my);
    }

    private void renderGenerals(GuiGraphics g, int x, int y, int mouseX, int mouseY) {
        Nation n = ClientState.myNation();
        Tips.shadowed(g, font, "Treasury " + Math.round(n.treasury), x + 8, y + 22, DIM, mouseX, mouseY,
                "Money in the treasury: a general costs " + Math.round(General.COST));
        Tips.shadowed(g, font, "Generals " + generals().size() + " / " + General.MAX_PER_NATION, x + 110, y + 22, DIM, mouseX, mouseY,
                "Generals the nation has, and the most it may keep");
        if (logOf != null) {
            General gen = generals().stream().filter(o -> o.id.equals(logOf)).findFirst().orElse(null);
            if (gen == null) { logOf = null; return; }
            g.drawString(font, gen.title() + " (" + gen.traitList() + ")", x + 8, y + 40, GOLD);
            int ly = y + 54;
            int rows = (y + H - 32 - ly) / 10;
            List<String> log = gen.log.subList(Math.max(0, gen.log.size() - rows), gen.log.size());
            if (log.isEmpty()) g.drawString(font, "No reports yet.", x + 8, ly, DIM);
            for (String l : log) { Theme.line(g, font, l, W - 20, x + 8, ly, TEXT, true); ly += 10; }
            return;
        }
        if (skillsOf != null) {
            General sk = generals().stream().filter(o -> o.id.equals(skillsOf)).findFirst().orElse(null);
            if (sk == null) { skillsOf = null; return; }
            renderSkills(g, x, y, sk);
            return;
        }
        List<General> all = generals(), shown = generalBar.apply(all);
        int hy = y + 58;
        g.drawString(font, "General (" + generalBar.count(shown.size(), all.size()) + ")", x + 8, hy, DIM);
        Tips.shadowed(g, font, "Battles", x + 200, hy, DIM, mouseX, mouseY, "Battles fought: generals gain rank and traits in battle");
        Tips.shadowed(g, font, "Army", x + 245, hy, DIM, mouseX, mouseY, "The division he leads, + the divisions attached to his army, and his operation");
        if (all.isEmpty()) Theme.line(g, font, "No generals. Raise one, then put him at the head of a division on the Divisions tab.", W - 16, x + 8, listTop() + 4, DIM, true);
        General hover = UiOverlay.covers(mouseX, mouseY) ? null : generalAt(mouseX, mouseY);
        scroll.scissor(g);
        for (int i = 0; i < shown.size(); i++) {
            General gen = shown.get(i);
            int ry = scroll.y(i * ROW);
            if (ry + ROW < scroll.top || ry > scroll.bottom) continue;
            if (gen == hover) g.fill(x + 4, ry, x + W - 134, ry + ROW, 0x30FFFFFF);
            else if (i % 2 == 1) g.fill(x + 4, ry, x + W - 134, ry + ROW, 0x14FFFFFF);
            Theme.line(g, font, gen.title(), 188, x + 8, ry + 2, GOLD, true);
            Theme.line(g, font, gen.skillLine() + " · " + gen.traitList(), 188, x + 8, ry + 11, DIM, true);
            g.drawString(font, String.valueOf(gen.battles), x + 200, ry + 6, TEXT);
            Division own = gen.division == null ? null : divisions().stream().filter(d -> d.id.equals(gen.division)).findFirst().orElse(null);
            String army = gen.atSchool() ? "at the academy (" + gen.studying.title + ")" : (own == null ? "no division" : own.name) + (gen.attached.isEmpty() ? "" : " +" + gen.attached.size())
                    + (gen.adviseOnly ? " · advising" : gen.plan == General.Plan.NONE ? "" : gen.plan == General.Plan.OFFENSIVE ? " · offensive"
                    : gen.plan == General.Plan.MARCH ? " · marching" : " · defending") + (gen.queue.isEmpty() ? "" : " (+" + gen.queue.size() + " planned)");
            Theme.line(g, font, army, Math.max(20, W - 136 - 245), x + 245, ry + 6, gen.atSchool() ? DIM : TEXT, true);
        }
        g.disableScissor();
        scroll.renderBar(g, mouseX, mouseY);
    }

    @Nullable
    private General generalAt(double mx, double my) {
        if (!generalsTab || logOf != null || !scroll.over(mx, my) || mx >= left() + W - 80) return null;
        List<General> shown = generalBar.apply(generals());
        int i = (int) ((my - scroll.y(0)) / ROW);
        return i >= 0 && i < shown.size() ? shown.get(i) : null;
    }

    @Nullable
    private Division divisionAt(double mx, double my) {
        if (!divisionsTab || generalsTab || !scroll.over(mx, my) || mx >= colGeneral() - 2) return null;
        List<Division> shown = divisionBar.apply(divisions());
        int i = (int) ((my - scroll.y(0)) / ROW);
        return i >= 0 && i < shown.size() ? shown.get(i) : null;
    }

    @Override
    public void tick() {
        if (++ticks % 10 == 0 && seenVersion != ClientState.version) {
            // a design we just saved shows up with its new id: keep editing it
            if (editId.isEmpty())
                for (DivisionTemplate t : designs()) if (t.name.equals(editName) && t.slots().equals(Arrays.asList(slots))) editId = t.id.toString();
            rebuildWidgets();
        }
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (button == 0 && (divisionsTab || generalsTab) && scroll.clicked(mx, my)) return true;
        if (super.mouseClicked(mx, my, button)) return true;
        Division d = divisionAt(mx, my);
        if (d != null) {
            if (button == 1) { divisionMenu(d, mx, my); return true; }
            if (button == 0 && DoubleClick.check("div:" + d.id) && d.placed) showOnMap(List.of(d.id));
            return true;
        }
        General g = generalAt(mx, my);
        if (g != null) {
            if (button == 1) { generalMenu(g, mx, my); return true; }
            if (button == 0 && DoubleClick.check("gen:" + g.id)) { logOf = g.id; rebuildWidgets(); }
            return true;
        }
        return false;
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
    public boolean mouseScrolled(double mx, double my, double dx, double dy) {
        if ((divisionsTab || generalsTab) && scroll.scrolled(mx, my, dy)) return true;
        return super.mouseScrolled(mx, my, dx, dy);
    }

    // ---------------------------------------------------------------- drawing

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        renderBackground(g, mouseX, mouseY, partialTick);
        int x = left(), y = top();
        Theme.panel(g, x, y, x + W, y + H);
        Nation n = ClientState.myNation();
        ArmyService.Manpower mp = manpower();
        String head = "Army" + (n == null ? "" : " of " + n.name);
        Theme.line(g, font, head, 140, x + Theme.PAD, y + 8, GOLD, true);
        if (mp != null) {
            String sold = "Soldiers " + mp.soldiers() + " / " + mp.beds() + " beds";
            int sx = x + Theme.PAD + Math.min(140, font.width(head)) + 10;
            if (sx + font.width(sold) < x + W - 3 * 67 - 8)
                Tips.shadowed(g, font, sold, sx, y + 8, mp.beds() == 0 ? RED : TEXT, mouseX, mouseY,
                        "Soldiers in the nation's divisions / beds in its barracks. Each soldier needs a bed: build barracks to raise more.");
        }
        if (n == null) g.drawString(font, "You have no nation.", x + 8, y + 30, TEXT);
        else if (generalsTab) renderGenerals(g, x, y, mouseX, mouseY);
        else if (divisionsTab) renderDivisions(g, x, y, mp, mouseX, mouseY);
        else renderDesigns(g, x, y, mouseX, mouseY);
        for (var w : renderables) w.render(g, mouseX, mouseY, partialTick);
    }

    private void renderDesigns(GuiGraphics g, int x, int y, int mouseX, int mouseY) {
        TownRecord town = trainTown();
        TownState st = town == null ? null : ClientTowns.state(town.id());
        List<DivisionTemplate> f = formations();
        if (f.isEmpty()) { g.drawString(font, ClientState.myNation() == null ? "Found a nation to raise troops." : "Drawing up the formations...", x + 8, y + 30, DIM); return; }
        for (int i = 0; i < f.size(); i++) {
            DivisionTemplate t = f.get(i);
            dev.octocraft.war.Formations.Tier tier = dev.octocraft.war.Formations.tierOf(t);
            DivisionStats d = t.stats(ClientState.snapshot, ClientState.myNation());
            int cx = x + 6 + i * colW(), cw = colW() - 8, cy = y + 26;
            g.fill(cx, cy - 2, cx + cw + 4, y + H - 54, 0x40000000);
            Theme.line(g, font, t.name, cw - 24, cx + 4, cy, GOLD, true);
            if (tier != dev.octocraft.war.Formations.Tier.CAVALRY)               // the infantry's three grades; the horse apart
                g.drawString(font, "★".repeat(i + 1), cx + cw - font.width("★★★") + 2, cy, GOLD);
            cy += 12;
            if (tier != null) Tips.region(mouseX, mouseY, cx, cy - 13, cw + 4, 11, t.name + "\n" + tier.description);
            if (H >= 350) for (var line : font.split(Component.literal(tier == null ? "" : tier.description), cw)) { g.drawString(font, line, cx + 4, cy, DIM); cy += 9; }
            cy += 3;
            // what's in it
            java.util.Map<String, Integer> parts = new java.util.LinkedHashMap<>();
            for (String sid : t.slots()) if (!sid.isEmpty()) parts.merge(sid, 1, Integer::sum);
            StringBuilder sb = new StringBuilder();
            for (var e : parts.entrySet()) {
                UnitType u = UnitType.get(e.getKey());
                sb.append(sb.isEmpty() ? "" : ", ").append(e.getValue() > 1 ? e.getValue() + "× " : "").append(u == null ? e.getKey() : u.name());
            }
            for (var line : font.split(Component.literal(sb.toString()), cw)) { g.drawString(font, line, cx + 4, cy, TEXT); cy += 9; }
            cy += 4;
            String[][] rows = {
                    {"Men", String.valueOf(d.men), "Soldiers it takes from the town's people (and barracks beds)"},
                    {"Training", d.trainSeconds / 60 + " min " + d.trainSeconds % 60 + " s", "How long the barracks drill it before it can take orders"},
                    {"Attack", String.format("%.0f", d.soft), "Its firepower against men in the field, summed over its companies"},
                    {"Defence", String.format("%.0f", d.defence), "How well it holds when attacked, summed over its companies"},
                    {"Morale", String.format("%.0f", d.org), "Organisation: how long it fights before it breaks and falls back"},
                    {"March", Math.round(d.speed) + " km/h", "Its marching speed on open ground: the slowest company sets it"}};
            for (String[] r : rows) {
                g.drawString(font, r[0], cx + 4, cy, TEXT);
                g.drawString(font, r[1], cx + cw - font.width(r[1]), cy, GOLD);
                Tips.region(mouseX, mouseY, cx, cy - 1, cw + 4, 9, r[0] + ": " + r[1] + "\n" + r[2]);
                cy += 9;
            }
            cy += 3;
            Theme.line(g, font, "Needs" + (town == null ? "" : " (in " + town.name() + ")"), cw, cx + 4, cy, DIM, true);
            cy += 10;
            for (var e : d.equipment.entrySet()) {
                if (cy > y + H - 64) { g.drawString(font, "…", cx + 4, cy, DIM); break; }
                int have = st == null ? 0 : st.stockpile.getOrDefault(e.getKey(), 0);
                String name = TownState.item(e.getKey()).getDescription().getString();
                String c = e.getValue() + " / " + have;
                Theme.line(g, font, name, cw - font.width(c) - 8, cx + 4, cy, TEXT, true);
                g.drawString(font, c, cx + cw - font.width(c), cy, have >= e.getValue() ? GREEN : RED);
                Tips.region(mouseX, mouseY, cx, cy - 1, cw + 4, 9, name + ": needs " + e.getValue() + ", "
                        + (town == null ? "no barracks town" : town.name() + " has " + have) + (have >= e.getValue() ? "" : " (short " + (e.getValue() - have) + ")"));
                cy += 9;
            }
        }
        if (st != null) {
            ArmyService.Manpower mp = manpower();
            int[] here = mp == null ? new int[] {0, 0} : mp.towns().getOrDefault(town.id(), new int[] {0, 0});
            String free = "Free beds " + Math.max(0, here[0] - here[1]) + " · civilians " + st.population;
            if (x + 178 + font.width(free) < x + W - 176)
                Tips.shadowed(g, font, free, x + 178, y + H - 19, DIM, mouseX, mouseY, "Barracks beds still free in " + town.name()
                        + ", and the people living there (a town keeps at least " + ArmyService.MIN_CIVILIANS + " civilians)");
        }
    }

    private void renderDivisions(GuiGraphics g, int x, int y, ArmyService.Manpower mp, int mouseX, int mouseY) {
        // barracks per town
        StringBuilder towns = new StringBuilder();
        if (mp != null) for (var e : mp.towns().entrySet()) {
            if (e.getValue()[0] == 0) continue;
            String name = ClientTowns.town(e.getKey()).map(TownRecord::name).orElse("?");
            towns.append(towns.isEmpty() ? "" : "   ").append(name).append(' ').append(e.getValue()[1]).append('/').append(e.getValue()[0]);
        }
        String bl = dev.octocraft.client.army.MapKeys.ellipsis(font, towns.isEmpty() ? "No barracks yet: build one in a town (Military buildings)." : "Barracks: " + towns, W - 16);
        g.drawString(font, bl, x + 8, y + 24, towns.isEmpty() ? RED : DIM);
        Tips.region(mouseX, mouseY, x + 8, y + 22, font.width(bl), 11, towns.isEmpty() ? null : "Soldiers / beds in each town's barracks");
        List<Division> all = divisions(), shown = divisionBar.apply(all);
        int hy = y + 58;
        g.drawString(font, "Division (" + divisionBar.count(shown.size(), all.size()) + ")", x + 8, hy, DIM);
        if (showHome()) Tips.shadowed(g, font, "Barracks", colHome(), hy, DIM, mouseX, mouseY, "The town it was raised in: its men go home there when disbanded");
        Tips.shadowed(g, font, "Men", colMen(), hy, DIM, mouseX, mouseY, "Men in the division now");
        Tips.shadowed(g, font, "Supplies", colSupply(), hy, DIM, mouseX, mouseY,
                "Ammunition / food / fodder, % of full. Red: something under 20%. Fodder only for divisions with horses");
        Tips.shadowed(g, font, "General", colGeneral(), hy, DIM, mouseX, mouseY, "Who leads it, or whose army (›) it is in. Pick from the list");
        Tips.shadowed(g, font, "Status", colStatus(), hy, DIM, mouseX, mouseY, "Training (time left) or ready for orders");
        long now = minecraft.level == null ? 0 : minecraft.level.getGameTime();
        if (all.isEmpty()) g.drawString(font, "No divisions. Raise one at a town with barracks.", x + 8, listTop() + 4, DIM);
        else if (shown.isEmpty()) g.drawString(font, "No division matches.", x + 8, listTop() + 4, DIM);
        Division hover = UiOverlay.covers(mouseX, mouseY) ? null : divisionAt(mouseX, mouseY);
        scroll.scissor(g);
        int nameW = (showHome() ? colHome() : colMen()) - x - 12;
        for (int i = 0; i < shown.size(); i++) {
            Division d = shown.get(i);
            int ry = scroll.y(i * ROW);
            if (ry + ROW < scroll.top || ry > scroll.bottom) continue;
            if (d == hover) g.fill(x + 4, ry, colGeneral() - 2, ry + ROW, 0x30FFFFFF);
            else if (i % 2 == 1) g.fill(x + 4, ry, x + W - 10, ry + ROW, 0x14FFFFFF);
            Theme.line(g, font, (ClientArmy.inBattle(d.id) ? "⚔ " : "") + d.name, nameW, x + 8, ry + 7, ClientArmy.inBattle(d.id) ? RED : TEXT, true);
            if (showHome())
                Theme.line(g, font, ClientTowns.town(d.home).map(TownRecord::name).orElse("?"), 66, colHome(), ry + 7, TEXT, true);
            g.drawString(font, String.valueOf(d.men), colMen(), ry + 7, TEXT);
            int horses = dev.octocraft.war.Logistics.horses(d);
            String sup = Math.round(d.supply * 100) + "/" + Math.round(d.food * 100) + "/" + (horses > 0 ? String.valueOf(Math.round(d.fodder * 100)) : "-");
            g.drawString(font, sup, colSupply(), ry + 7, shortOfSupplies(d) ? RED : TEXT);
            Tips.region(mouseX, mouseY, colSupply(), ry, 64, ROW, dev.octocraft.war.Logistics.readout(d.supply, d.food, d.fodder, horses)
                    + ".\nFood: any food the towns stock (bread, the period dishes, meat, fish). Fodder: hay, wheat, oats or barley."
                    + " Out of food the men desert and lose heart; out of fodder the horses can't charge and the guns crawl.");
            String status = d.training() ? "Training " + Math.max(0, (d.readyAt - now) / 20) + "s" : d.railTo != null ? "By train"
                    : d.stationed() ? "In barracks" : "In the field";
            Theme.line(g, font, status, 58, colStatus(), ry + 7, d.training() ? GOLD : d.stationed() ? TEXT : GREEN, true);
            Tips.region(mouseX, mouseY, colStatus(), ry, 58, ROW, dev.octocraft.client.army.BarracksUi.where(d));
        }
        g.disableScissor();
        scroll.renderBar(g, mouseX, mouseY);
    }

    @Override
    public void onClose() { minecraft.setScreen(parent); }

    // ---------------------------------------------------------------- the unit picker

    /** chooses a unit for one slot: line units or support companies, with what each costs and does */
    static class Picker extends Screen implements StrategicUi {
        private final Screen parent;
        private final boolean support;
        private final Consumer<String> done;

        Picker(Screen parent, boolean support, Consumer<String> done) {
            super(Component.literal(support ? "Support company" : "Line unit"));
            this.parent = parent;
            this.support = support;
            this.done = done;
        }

        @Override
        public boolean isPauseScreen() { return false; }

        private List<UnitType> units() {
            var mc = net.minecraft.client.Minecraft.getInstance();
            var me = mc.player == null ? null : dev.octocraft.client.ClientState.snapshot.nationOf(mc.player.getUUID());
            String culture = me == null ? null : me.culture;
            return (support ? UnitType.supportUnits() : UnitType.line()).stream().filter(u -> u.availableTo(culture)).toList();
        }

        @Override
        protected void init() {
            List<UnitType> us = units();
            int cols = 2, bw = 200, rows = (us.size() + 1 + cols - 1) / cols;
            int x = (width - cols * (bw + 4)) / 2, y = Math.max(20, (height - rows * 22) / 2);
            for (int i = 0; i <= us.size(); i++) {
                UnitType u = i < us.size() ? us.get(i) : null;
                Component label = Component.literal(u == null ? "(empty slot)" : u.name() + "  · " + u.men() + " men");
                Button b = addRenderableWidget(dev.octocraft.client.Theme.button(label, x2 -> done.accept(u == null ? "" : u.id()))
                        .bounds(x + (i % cols) * (bw + 4), y + (i / cols) * 22, bw, 20).build());
                if (u != null) {
                    StringBuilder eq = new StringBuilder();
                    u.equipment().forEach((k, n) -> eq.append(eq.isEmpty() ? "" : ", ").append(n).append("× ")
                            .append(TownState.item(k).getDescription().getString()));
                    b.setTooltip(Tooltip.create(Component.literal(u.description() + "\n\nNeeds " + u.men() + " men and " + eq)));
                }
            }
        }

        @Override
        public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
            renderBackground(g, mouseX, mouseY, partialTick);
            g.drawCenteredString(font, title, width / 2, 8, GOLD);
            for (var w : renderables) w.render(g, mouseX, mouseY, partialTick);
        }

        @Override
        public void onClose() { minecraft.setScreen(parent); }
    }
}
