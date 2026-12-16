package dev.octocraft.client;

import dev.octocraft.client.ui.Choice;
import dev.octocraft.client.ui.ContextMenu;
import dev.octocraft.client.ui.DoubleClick;
import dev.octocraft.client.ui.Dropdown;
import dev.octocraft.client.ui.FilterSortBar;
import dev.octocraft.client.ui.Tips;
import dev.octocraft.client.ui.UiMemory;
import dev.octocraft.client.ui.UiOverlay;
import dev.octocraft.network.OctoNetwork;
import dev.octocraft.war.ArmyService;
import dev.octocraft.war.navy.Admiral;
import dev.octocraft.war.navy.Fleet;
import dev.octocraft.war.navy.Fleets;
import dev.octocraft.war.navy.ShipNames;
import dev.octocraft.world.Nation;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * The navy: its admirals and its fleets. The Admirals tab raises admirals and shows each one's command, skills (with
 * the Naval Academy) and log, like the Army's Generals tab; the Fleets tab lists every fleet with its ships by name,
 * who commands it, and lets a fleet be given to an admiral (as his flagship's fleet, or attached to his command) and a
 * ship or fleet be renamed. Operations are given on the commander's map (the navy layer). Right-click a row (or its ▾)
 * for what can be done with it.
 */
public class NavyScreen extends Screen implements StrategicUi {
    private static final int MAX_W = 570, MAX_H = 318, ROW = 22;
    private int W = MAX_W, H = MAX_H;
    private static final int GOLD = Theme.BRASS, TEXT = Theme.PAPER, DIM = Theme.DIM, GREEN = Theme.GREEN;

    private final Screen parent;
    /** the tab: true the fleets, false the admirals (remembered while the game runs) */
    boolean fleetsTab;
    /** the admiral whose log or skills page is open (null: the list) */
    private UUID logOf, skillsOf;
    private int academyPick, ticks, seenVersion;
    private final Scroller scroll = new Scroller(this::rebuildWidgets);

    final FilterSortBar<Admiral> admiralBar = new FilterSortBar<Admiral>("navy.admirals", this::rebuildWidgets)
            .filter("All admirals", a -> true)
            .filter("Flying his flag", a -> a.flagship != null)
            .filter("Ashore", a -> a.flagship == null)
            .filter("On an operation", a -> a.plan != Admiral.Plan.NONE)
            .sort("Name", Comparator.comparing((Admiral a) -> a.name, String.CASE_INSENSITIVE_ORDER))
            .sort("Most battles", Comparator.comparingInt((Admiral a) -> -a.battles))
            .sort("Largest command", Comparator.comparingInt((Admiral a) -> -a.fleets().size()))
            .search(Admiral::title)
            .counting(this::admirals);

    public NavyScreen(Screen parent) {
        super(Component.literal("Navy"));
        this.parent = parent;
        fleetsTab = UiMemory.getInt("navy.tab", 0) == 1;
    }

    @Override
    public boolean isPauseScreen() { return false; }

    @Override
    public void onClose() { minecraft.setScreen(parent); }

    private int left() { return (width - W) / 2; }

    private int top() { return Math.max(4, (height - H) / 2); }

    private int listTop() { return top() + 70; }

    private int listBottom() { return top() + H - 30; }

    List<Admiral> admirals() {
        Nation n = ClientState.myNation();
        if (n == null) return List.of();
        return ClientState.snapshot.admirals.stream().filter(a -> a.nation.equals(n.id)).toList();
    }

    List<Fleet> fleets() {
        Nation n = ClientState.myNation();
        if (n == null) return List.of();
        return ClientState.snapshot.fleets.stream().filter(f -> f.nation.equals(n.id)).toList();
    }

    @Nullable
    private static Admiral commanderOf(UUID fleet) {
        for (Admiral a : ClientState.snapshot.admirals) if (a.commands(fleet)) return a;
        return null;
    }

    static void send(ArmyService.Op op, String a, String b) {
        PacketDistributor.sendToServer(new OctoNetwork.ArmyRequest(op.ordinal(), a, b, List.of()));
    }

    private static void fleetOp(Fleets.Op op, UUID fleet, String arg) {
        PacketDistributor.sendToServer(new OctoNetwork.ArmyCommand(200 + op.ordinal(), List.of(fleet.toString()), List.of(), arg, false));
    }

    private void tab(boolean fleets) {
        fleetsTab = fleets;
        UiMemory.put("navy.tab", fleets ? 1 : 0);
        logOf = null;
        skillsOf = null;
        rebuildWidgets();
    }

    private long clientTime() { return minecraft != null && minecraft.level != null ? minecraft.level.getGameTime() : 0; }

    // ---------------------------------------------------------------- widgets

    @Override
    protected void init() {
        W = Theme.fit(width, MAX_W);
        H = Math.min(MAX_H, height - 8);
        seenVersion = ClientState.version;
        int x = left(), y = top();
        boolean leader = ClientState.may(dev.octocraft.world.Council.Power.ARMY);
        int tw = 64, tx = x + W - 2 * (tw + 3) - 5;
        addRenderableWidget(Theme.button(Component.literal("Admirals"), b -> tab(false)).bounds(tx, y + 4, tw, 16)
                .tooltip(Tooltip.create(Component.literal("Raise admirals, their skills, Naval Academy and reports"))).build()).active = fleetsTab;
        addRenderableWidget(Theme.button(Component.literal("Fleets"), b -> tab(true)).bounds(tx + tw + 3, y + 4, tw, 16)
                .tooltip(Tooltip.create(Component.literal("The fleets and their ships by name; who commands them"))).build()).active = !fleetsTab;
        addRenderableWidget(Theme.button(Component.translatable("gui.back"), b -> onClose()).bounds(x + Theme.PAD, y + H - 24, 60, 18).build());
        if (fleetsTab) initFleets(x, y, leader);
        else initAdmirals(x, y, leader);
    }

    private void initAdmirals(int x, int y, boolean leader) {
        Nation n = ClientState.myNation();
        if (n == null) return;
        String why = !leader ? "Only the nation's leader raises admirals."
                : n.treasury < Admiral.COST ? "Costs " + Math.round(Admiral.COST) + "; the treasury has " + Math.round(n.treasury) + "."
                : admirals().size() >= Admiral.MAX_PER_NATION ? "A nation keeps at most " + Admiral.MAX_PER_NATION + " admirals." : null;
        Button raise = addRenderableWidget(Theme.button(Component.literal("Raise an admiral (" + Math.round(Admiral.COST) + ")"),
                b -> minecraft.setScreen(new NamePromptScreen(this, Component.literal("Raise an admiral"), Component.literal("His name"),
                        Admiral.randomName(n.culture, new java.util.Random()), 1, Admiral.NAME_MAX,
                        name -> send(ArmyService.Op.RAISE_ADMIRAL, name, "")))).bounds(x + W - 160, y + H - 24, 152, 18).build());
        raise.active = why == null;
        raise.setTooltip(Tooltip.create(Component.literal("An admiral costs " + Math.round(Admiral.COST) + " from the treasury. He comes with a"
                + " period name, one or two traits and four naval skills at level 1-2. Hoist his flag in a fleet on the Fleets tab."
                + " Battle and long voyages bring rank and skill; a Naval Academy in a port town trains a skill."
                + (why == null ? "" : "\n" + why))));
        if (logOf != null || skillsOf != null) {
            addRenderableWidget(Theme.button(Component.literal("All admirals"), b -> { logOf = null; skillsOf = null; rebuildWidgets(); })
                    .bounds(x + W - 266, y + H - 24, 102, 18).build());
            if (skillsOf != null) initSkills(x, y, leader, n);
            return;
        }
        admiralBar.layout(x + Theme.PAD, y + 36, W - 2 * Theme.PAD).forEach(this::addRenderableWidget);
        admiralBar.refocus(this);
        List<Admiral> shown = admiralBar.apply(admirals());
        scroll.place(x + 4, listTop(), x + W - 4, listBottom());
        scroll.content(shown.size() * ROW);
        for (int i = 0; i < shown.size(); i++) {
            Admiral a = shown.get(i);
            int ry = scroll.y(i * ROW) + 2;
            addRenderableWidget(scroll.clip(Theme.button(Component.literal("Skills"), b -> { skillsOf = a.id; rebuildWidgets(); })
                    .bounds(x + W - 130, ry, 52, 17).tooltip(Tooltip.create(Component.literal("His skills, what the next level needs, and the Naval Academy"))).build()));
            addRenderableWidget(scroll.clip(Theme.button(Component.literal("Log"), b -> { logOf = a.id; rebuildWidgets(); })
                    .bounds(x + W - 76, ry, 50, 17).tooltip(Tooltip.create(Component.literal("His reports, newest last"))).build()));
            addRenderableWidget(scroll.clip(Theme.button(Component.literal("▾"), b -> admiralMenu(a, b.getX(), b.getY() + b.getHeight()))
                    .bounds(x + W - 22, ry, 14, 17).tooltip(Tooltip.create(Component.literal("His flag, rename, retire, his operation (or right-click the row)"))).build()));
        }
    }

    private List<Admiral.Academy> academyChoices(Nation n) {
        List<Admiral.Academy> out = new ArrayList<>();
        out.add(null);
        out.addAll(Admiral.academies(ClientTowns.towns(), ClientTowns::state, n.id, Admiral.ACADEMIES, true));
        return out;
    }

    private String academyLabel(Admiral.Academy a) {
        if (a == null) return "Naval Academy: any with a free place";
        int used = Admiral.students(ClientState.snapshot.admirals, a.town());
        return "Naval Academy: " + a.name() + " (" + (a.places() - used) + " of " + a.places() + " free)";
    }

    private void initSkills(int x, int y, boolean leader, Nation n) {
        Admiral adm = admirals().stream().filter(o -> o.id.equals(skillsOf)).findFirst().orElse(null);
        if (adm == null) return;
        String id = adm.id.toString();
        int sy = y + 78;
        if (adm.atSchool()) {
            Button rc = addRenderableWidget(Theme.button(Component.literal("Recall"),
                    b -> send(ArmyService.Op.NAVAL_SCHOOL, id, "RECALL")).bounds(x + W - 90, sy + 4 * 32 + 10, 82, 18).build());
            rc.active = leader;
            rc.setTooltip(Tooltip.create(Component.literal("Call him back now: the course is lost, and the fee is not refunded.")));
            return;
        }
        List<Admiral.Academy> choices = academyChoices(n);
        academyPick = Math.floorMod(academyPick, choices.size());
        Admiral.Academy pick = choices.get(academyPick);
        addRenderableWidget(new Dropdown<>(x + 8, sy + 4 * 32 + 10, 260, 18, "", () -> {
            List<Choice<Integer>> l = new ArrayList<>();
            for (int i = 0; i < choices.size(); i++) l.add(new Choice<>(i, academyLabel(choices.get(i))));
            return l;
        }, academyPick, v -> { academyPick = v; rebuildWidgets(); }))
                .setTooltip(Tooltip.create(Component.literal("Which Naval Academy he goes to. Each takes one student at a time, and teaches only in a town with a port.")));
        for (Admiral.Skill s : Admiral.Skill.values()) {
            int to = adm.level(s) + 1;
            double cost = Admiral.schoolCost(to);
            boolean can = to <= Admiral.SCHOOL_CAP;
            Button st = addRenderableWidget(Theme.button(Component.literal(can
                            ? "Study (" + Math.round(cost) + ", " + Admiral.schoolTicks(to) / 1200 + " min)" : "Sea time only"),
                    b -> send(ArmyService.Op.NAVAL_SCHOOL, id, s.name() + "|" + (pick == null ? "" : pick.town().toString())))
                    .bounds(x + W - 140, sy + 2, 132, 18).build());
            st.active = leader && can && n.treasury >= cost && choices.size() > 1
                    && (pick == null || Admiral.students(ClientState.snapshot.admirals, pick.town()) < pick.places());
            st.setTooltip(Tooltip.create(Component.literal(can
                    ? "Send him to the Naval Academy to study " + s.title + " (to level " + to + "). He strikes his flag and gives up his"
                    + " command (the fleets keep their missions) and is away " + Admiral.schoolTicks(to) / 1200 + " minutes. "
                    + Math.round(cost) + " from the treasury." + (choices.size() > 1 ? "" : " The nation has no Naval Academy in a port town yet.")
                    : "The academy teaches up to level " + Admiral.SCHOOL_CAP + ": the rest only comes at sea and in battle.")));
            sy += 32;
        }
    }

    private void initFleets(int x, int y, boolean leader) {
        List<Fleet> all = fleets();
        addRenderableWidget(Theme.button(Component.literal("Design a fleet…"), b -> minecraft.setScreen(new dev.octocraft.client.army.FleetDesignerScreen(this)))
                .bounds(x + Theme.PAD + 64, y + H - 24, 100, 18).tooltip(Tooltip.create(Component.literal(
                        "The fleet designer: put together your own fleets, save them, and form them from the ships in a port's stock"))).build());
        scroll.place(x + 4, top() + 40, x + W - 4, listBottom());
        int rows = 0;
        for (Fleet f : all) rows += 1 + f.ships.size();
        scroll.content(rows * 12 + all.size() * 14);
        boolean anyAdmirals = !admirals().isEmpty();
        int cy = 0;
        for (Fleet f : all) {
            int ry = scroll.y(cy) + 1;
            Admiral cmd = commanderOf(f.id);
            Dropdown<String> ad = new Dropdown<>(x + W - 200, ry, 160, 17, "", () -> admiralChoices(f), admiralValue(f), v -> setAdmiral(f, v));
            ad.active = leader && anyAdmirals;
            ad.setTooltip(Tooltip.create(Component.literal((cmd == null ? "No admiral." : (f.id.equals(cmd.fleet) ? "His flag flies here: " : "Attached to ")
                    + cmd.title() + ".") + (!anyAdmirals ? "\nRaise an admiral on the Admirals tab first." : !leader ? "\nOnly the leader appoints admirals."
                    : "\nAn admiral flies his flag in one fleet; attached fleets (›) follow his operations."))));
            addRenderableWidget(scroll.clip(ad));
            addRenderableWidget(scroll.clip(Theme.button(Component.literal("▾"), b -> fleetMenu(f, b.getX(), b.getY() + b.getHeight()))
                    .bounds(x + W - 22, ry, 14, 17).tooltip(Tooltip.create(Component.literal("Rename the fleet or a ship (or right-click a row)"))).build()));
            cy += 26 + f.ships.size() * 12;
        }
    }

    /** a fleet's admiral as a choice value: "" none, "flag|id" or "attach|id" */
    private static String admiralValue(Fleet f) {
        Admiral a = commanderOf(f.id);
        if (a == null) return "";
        return (f.id.equals(a.fleet) ? "flag|" : "attach|") + a.id;
    }

    private List<Choice<String>> admiralChoices(Fleet f) {
        List<Choice<String>> out = new ArrayList<>();
        out.add(new Choice<>("", "-  no admiral", true, "Out of any admiral's hands: it takes your orders only"));
        for (Admiral a : admirals()) {
            boolean away = a.atSchool();
            out.add(new Choice<>("flag|" + a.id, "⚑ " + a.name, !away, away ? "At the naval academy" : "He hoists his flag in its biggest ship: its own admiral"));
            out.add(new Choice<>("attach|" + a.id, "› " + a.name, !away, away ? "At the naval academy" : "Attached to his command: it follows his operations"));
        }
        return out;
    }

    private void setAdmiral(Fleet f, String choice) {
        Admiral cur = commanderOf(f.id);
        if (choice == null || choice.isEmpty()) {
            if (cur == null) return;
            if (f.id.equals(cur.fleet)) send(ArmyService.Op.ASSIGN_ADMIRAL, cur.id.toString(), "");
            else send(ArmyService.Op.ATTACH_FLEET, cur.id.toString(), f.id.toString());
            return;
        }
        String[] p = choice.split("\\|", 2);
        if (p[0].equals("flag")) send(ArmyService.Op.ASSIGN_ADMIRAL, p[1], f.id + "|");
        else send(ArmyService.Op.ATTACH_FLEET, p[1], f.id.toString());
    }

    /** a fleet's menu: rename it, rename or flag one of its ships */
    void fleetMenu(Fleet f, double mx, double my) {
        boolean leader = ClientState.may(dev.octocraft.world.Council.Power.ARMY);
        String notLeader = "Only the nation's leader names ships.";
        ContextMenu m = ContextMenu.titled(f.name)
                .item("Rename the fleet…", leader, leader ? null : notLeader, () -> minecraft.setScreen(new NamePromptScreen(this,
                        Component.literal("Rename fleet"), Component.literal("Its name"), f.name, 1, Admiral.NAME_MAX,
                        name -> fleetOp(Fleets.Op.RENAME, f.id, name))))
                .separator();
        for (var o : dev.octocraft.war.navy.Formation.values())
            m.item((o == f.formation ? "✓ " : "") + "Formation: " + o.title.toLowerCase(java.util.Locale.ROOT), o.tip, () -> fleetOp(Fleets.Op.FORMATION, f.id, o.name()));
        m.separator();
        for (Fleet.Ship s : f.ships) m.item("Rename " + s.name + "…", leader, leader ? s.cls.title() : notLeader, () -> renameShip(f, s));
        m.openAt(mx, my);
    }

    /** a ship's menu: rename her (with a fresh name of her navy's style offered), or hoist an admiral's flag in her */
    void shipMenu(Fleet f, Fleet.Ship s, double mx, double my) {
        boolean leader = ClientState.may(dev.octocraft.world.Council.Power.ARMY);
        ContextMenu m = ContextMenu.titled(s.name + " · " + s.cls.title())
                .item("Rename…", leader, leader ? null : "Only the nation's leader names ships.", () -> renameShip(f, s))
                .separator();
        for (Admiral a : admirals())
            m.item("Hoist " + a.name + "'s flag in her", leader && !a.atSchool(), a.atSchool() ? "At the naval academy" : "Make her his flagship",
                    () -> send(ArmyService.Op.ASSIGN_ADMIRAL, a.id.toString(), f.id + "|" + s.id));
        m.openAt(mx, my);
    }

    private void renameShip(Fleet f, Fleet.Ship s) {
        Nation n = ClientState.myNation();
        String fresh = ShipNames.pick(n == null ? null : n.culture, s.cls, ShipNames.afloat(ClientState.snapshot, f.nation), new java.util.Random());
        minecraft.setScreen(new NamePromptScreen(this, Component.literal("Rename " + s.name),
                Component.literal("Her name (a new one of her navy's style is filled in)"), fresh, 1, Admiral.NAME_MAX,
                name -> fleetOp(Fleets.Op.RENAME_SHIP, f.id, s.id + "|" + name)));
    }

    private static void operation(Admiral a, String arg) { send(ArmyService.Op.NAVAL_OPERATION, a.id.toString(), arg); }

    void admiralMenu(Admiral a, double mx, double my) {
        boolean leader = ClientState.may(dev.octocraft.world.Council.Power.ARMY);
        String notLeader = "Only the nation's leader commands admirals.";
        boolean op = a.plan != Admiral.Plan.NONE;
        ContextMenu.titled(a.title())
                .item("Read his log", () -> { logOf = a.id; rebuildWidgets(); })
                .item("Skills and the Naval Academy", () -> { skillsOf = a.id; rebuildWidgets(); })
                .item("Show his fleets", () -> tab(true))
                .separator()
                .item("Halt the operation", leader && op, !leader ? notLeader : op ? "His fleets heave to where they are" : "He has no operation",
                        () -> operation(a, "HALT"))
                .item("Return to port", leader && op, !leader ? notLeader : op ? "End the operation: his fleets go home" : "He has no operation",
                        () -> operation(a, "RETURN"))
                .item("Strike his flag (come ashore)", leader && a.flagship != null, leader ? "He leaves his flagship; the fleets keep their missions" : notLeader,
                        () -> send(ArmyService.Op.ASSIGN_ADMIRAL, a.id.toString(), ""))
                .separator()
                .item("Rename…", leader, leader ? null : notLeader, () -> minecraft.setScreen(new NamePromptScreen(this, Component.literal("Rename admiral"),
                        Component.literal("His name"), a.name, 1, Admiral.NAME_MAX, name -> send(ArmyService.Op.RENAME_ADMIRAL, a.id.toString(), name))))
                .item("Retire", leader, leader ? "He leaves the navy (the money is not refunded); his fleets stay." : notLeader,
                        () -> send(ArmyService.Op.DISMISS_ADMIRAL, a.id.toString(), ""))
                .openAt(mx, my);
    }

    // ---------------------------------------------------------------- drawing

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        renderBackground(g, mouseX, mouseY, partialTick);
        int x = left(), y = top();
        Theme.panel(g, x, y, x + W, y + H);
        Nation n = ClientState.myNation();
        Theme.line(g, font, "Navy" + (n == null ? "" : " of " + n.name), 200, x + Theme.PAD, y + 8, GOLD, true);
        if (n == null) g.drawString(font, "You have no nation.", x + 8, y + 30, TEXT);
        else if (fleetsTab) renderFleets(g, x, y, mouseX, mouseY);
        else renderAdmirals(g, x, y, n, mouseX, mouseY);
        for (var w : renderables) w.render(g, mouseX, mouseY, partialTick);
    }

    private String commandLine(Admiral a) {
        if (a.atSchool()) return "at the naval academy (" + (a.studying == null ? "" : a.studying.title) + ")";
        Fleet own = a.fleet == null ? null : ClientState.snapshot.fleets.stream().filter(f -> f.id.equals(a.fleet)).findFirst().orElse(null);
        Fleet.Ship flag = own == null || a.flagship == null ? null : own.ship(a.flagship);
        String plan = switch (a.plan) {
            case HUNT -> " · hunting";
            case BLOCKADE -> " · blockading";
            case ESCORT -> " · escorting";
            case BOMBARD -> " · bombarding";
            default -> "";
        };
        return (own == null ? "ashore" : (flag == null ? "" : flag.name + ", ") + own.name) + (a.attached.isEmpty() ? "" : " +" + a.attached.size()) + plan;
    }

    private void renderAdmirals(GuiGraphics g, int x, int y, Nation n, int mouseX, int mouseY) {
        Tips.shadowed(g, font, "Treasury " + Math.round(n.treasury), x + 8, y + 22, DIM, mouseX, mouseY,
                "Money in the treasury: an admiral costs " + Math.round(Admiral.COST));
        Tips.shadowed(g, font, "Admirals " + admirals().size() + " / " + Admiral.MAX_PER_NATION, x + 110, y + 22, DIM, mouseX, mouseY,
                "Admirals the nation has, and the most it may keep");
        if (logOf != null) {
            Admiral a = admirals().stream().filter(o -> o.id.equals(logOf)).findFirst().orElse(null);
            if (a == null) { logOf = null; return; }
            g.drawString(font, a.title() + " (" + a.traitList() + ")", x + 8, y + 40, GOLD);
            int ly = y + 54, rows = (y + H - 32 - ly) / 10;
            List<String> log = a.log.subList(Math.max(0, a.log.size() - rows), a.log.size());
            if (log.isEmpty()) g.drawString(font, "No reports yet.", x + 8, ly, DIM);
            for (String l : log) { Theme.line(g, font, l, W - 20, x + 8, ly, TEXT, true); ly += 10; }
            return;
        }
        if (skillsOf != null) {
            Admiral a = admirals().stream().filter(o -> o.id.equals(skillsOf)).findFirst().orElse(null);
            if (a == null) { skillsOf = null; return; }
            renderSkills(g, x, y, a);
            return;
        }
        List<Admiral> all = admirals(), shown = admiralBar.apply(all);
        int hy = y + 58;
        g.drawString(font, "Admiral (" + admiralBar.count(shown.size(), all.size()) + ")", x + 8, hy, DIM);
        Tips.shadowed(g, font, "Battles", x + 200, hy, DIM, mouseX, mouseY, "Naval battles fought: admirals gain rank in battle");
        Tips.shadowed(g, font, "Command", x + 245, hy, DIM, mouseX, mouseY, "His flagship and fleet, + the fleets attached to him, and his operation");
        if (all.isEmpty()) g.drawString(font, "No admirals. Raise one, then hoist his flag in a fleet on the Fleets tab.", x + 8, listTop() + 4, DIM);
        Admiral hover = UiOverlay.covers(mouseX, mouseY) ? null : admiralAt(mouseX, mouseY);
        scroll.scissor(g);
        for (int i = 0; i < shown.size(); i++) {
            Admiral a = shown.get(i);
            int ry = scroll.y(i * ROW);
            if (ry + ROW < scroll.top || ry > scroll.bottom) continue;
            if (a == hover) g.fill(x + 4, ry, x + W - 134, ry + ROW, 0x30FFFFFF);
            else if (i % 2 == 1) g.fill(x + 4, ry, x + W - 134, ry + ROW, 0x14FFFFFF);
            Theme.line(g, font, a.title(), 188, x + 8, ry + 2, GOLD, true);
            Theme.line(g, font, a.skillLine() + " · " + a.traitList(), 188, x + 8, ry + 11, DIM, true);
            g.drawString(font, String.valueOf(a.battles), x + 200, ry + 6, TEXT);
            Theme.line(g, font, commandLine(a), Math.max(20, W - 136 - 245), x + 245, ry + 6, a.atSchool() ? DIM : TEXT, true);
        }
        g.disableScissor();
        scroll.renderBar(g, mouseX, mouseY);
    }

    private void renderSkills(GuiGraphics g, int x, int y, Admiral a) {
        g.drawString(font, a.title() + (a.traits.isEmpty() ? "" : " (" + a.traitList() + ")"), x + 8, y + 50, GOLD);
        Theme.line(g, font, a.battles + " battles. Skills rise in naval battle (a victory teaches more), on long voyages,"
                + " holding a blockade and at the Naval Academy.", W - 16, x + 8, y + 62, DIM, true);
        int sy = y + 78;
        for (Admiral.Skill s : Admiral.Skill.values()) {
            int l = a.level(s);
            g.drawString(font, s.title + "  " + l + " / " + Admiral.MAX_LEVEL, x + 8, sy + 2, TEXT);
            int bx = x + 120, bw = Math.max(60, W - 140 - 140), p = (int) Math.round(bw * a.progress(s));
            g.fill(bx, sy + 2, bx + bw, sy + 10, 0xFF303030);
            g.fill(bx, sy + 2, bx + p, sy + 10, l >= Admiral.MAX_LEVEL ? GOLD : GREEN);
            String need = l >= Admiral.MAX_LEVEL ? "top level" : Math.round(a.skillXp[s.ordinal()]) + " / " + Math.round(Admiral.need(l)) + " to " + (l + 1);
            g.drawString(font, need, bx + 4, sy + 12, DIM);
            Theme.line(g, font, s.effect, W - 20, x + 8, sy + 22, DIM, true);
            sy += 32;
        }
        if (a.atSchool() && a.studying != null) {
            long now = clientTime(), left = Math.max(0, a.schoolUntil - now) / 20;
            String line = "At the naval academy at " + a.schoolName + ": " + a.studying.title + " " + a.level(a.studying) + " to "
                    + (a.level(a.studying) + 1) + ", " + left / 60 + ":" + String.format("%02d", left % 60) + " left";
            Theme.line(g, font, line, W - 110, x + 8, sy + 10, TEXT, true);
            int bw = Math.max(60, W - 120), p = (int) Math.round(bw * a.schoolProgress(now));
            g.fill(x + 8, sy + 22, x + 8 + bw, sy + 28, 0xFF303030);
            g.fill(x + 8, sy + 22, x + 8 + p, sy + 28, GREEN);
        }
    }

    private void renderFleets(GuiGraphics g, int x, int y, int mouseX, int mouseY) {
        List<Fleet> all = fleets();
        Theme.line(g, font, "Fleets " + all.size() + ". Form them, and give admirals' operations, on the commander's map (navy layer).", W - 16, x + 8, y + 24, DIM, true);
        if (all.isEmpty()) { g.drawString(font, "No fleets. Build warships at a naval dockyard and form a fleet at a port.", x + 8, y + 44, DIM); return; }
        Object hover = UiOverlay.covers(mouseX, mouseY) ? null : rowAt(mouseX, mouseY);
        scroll.scissor(g);
        int cy = 0;
        for (Fleet f : all) {
            int ry = scroll.y(cy);
            Admiral cmd = commanderOf(f.id);
            if (hover == f) g.fill(x + 4, ry, x + W - 204, ry + 14, 0x30FFFFFF);
            Theme.line(g, font, f.name + "  ·  " + NavyStrings.mission(f) + (cmd == null ? "" : "  ·  " + cmd.title()), W - 220, x + 8, ry + 4, GOLD, true);
            int sy = ry + 18;
            for (Fleet.Ship s : f.ships) {
                if (hover == s) g.fill(x + 16, sy - 1, x + W - 204, sy + 10, 0x30FFFFFF);
                boolean flag = cmd != null && s.id.equals(cmd.flagship);
                g.drawString(font, (flag ? "⚑ " : "   ") + s.name, x + 16, sy, flag ? GOLD : TEXT);
                g.drawString(font, s.cls.title() + "  " + Math.round(s.share() * 100) + "%", x + 230, sy, DIM);
                sy += 12;
            }
            cy += 26 + f.ships.size() * 12;
        }
        g.disableScissor();
        scroll.renderBar(g, mouseX, mouseY);
    }

    /** the fleet header or ship under the mouse on the Fleets tab */
    @Nullable
    private Object rowAt(double mx, double my) {
        if (!fleetsTab || !scroll.over(mx, my) || mx >= left() + W - 204) return null;
        int cy = 0;
        for (Fleet f : fleets()) {
            int ry = scroll.y(cy);
            if (my >= ry && my < ry + 14) return f;
            int sy = ry + 18;
            for (Fleet.Ship s : f.ships) {
                if (my >= sy - 1 && my < sy + 11) return s;
                sy += 12;
            }
            cy += 26 + f.ships.size() * 12;
        }
        return null;
    }

    @Nullable
    private Admiral admiralAt(double mx, double my) {
        if (fleetsTab || logOf != null || skillsOf != null || !scroll.over(mx, my) || mx >= left() + W - 134) return null;
        List<Admiral> shown = admiralBar.apply(admirals());
        int i = (int) ((my - scroll.y(0)) / ROW);
        return i >= 0 && i < shown.size() ? shown.get(i) : null;
    }

    @Override
    public void tick() {
        if (++ticks % 10 == 0 && seenVersion != ClientState.version) rebuildWidgets();
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (button == 0 && scroll.clicked(mx, my)) return true;
        if (super.mouseClicked(mx, my, button)) return true;
        Admiral a = admiralAt(mx, my);
        if (a != null) {
            if (button == 1) { admiralMenu(a, mx, my); return true; }
            if (button == 0 && DoubleClick.check("adm:" + a.id)) { logOf = a.id; rebuildWidgets(); }
            return true;
        }
        Object row = rowAt(mx, my);
        if (row instanceof Fleet f && button == 1) { fleetMenu(f, mx, my); return true; }
        if (row instanceof Fleet.Ship s) {
            Fleet f = fleets().stream().filter(x -> x.ships.contains(s)).findFirst().orElse(null);
            if (f != null && (button == 1 || DoubleClick.check("ship:" + s.id))) { shipMenu(f, s, mx, my); return true; }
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
        if (scroll.scrolled(mx, my, dy)) return true;
        return super.mouseScrolled(mx, my, dx, dy);
    }

    /** small words for the fleet list */
    static final class NavyStrings {
        static String mission(Fleet f) {
            String m = f.mission.name().toLowerCase().replace('_', ' ');
            String s = f.status.name().toLowerCase().replace('_', ' ');
            return Character.toUpperCase(m.charAt(0)) + m.substring(1) + ", " + s;
        }
    }
}
