package dev.octocraft.client;

import dev.octocraft.network.OctoNetwork;
import dev.octocraft.town.TownState;
import dev.octocraft.war.ArmyService;
import dev.octocraft.war.Division;
import dev.octocraft.war.DivisionStats;
import dev.octocraft.war.DivisionTemplate;
import dev.octocraft.war.General;
import dev.octocraft.war.UnitType;
import dev.octocraft.world.Nation;
import dev.octocraft.world.TownRecord;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * The army: the division designer (4 support companies, 16 line units, live stats, cost and combination
 * bonuses) and the divisions raised, with the nation's barracks beds.
 */
public class ArmyScreen extends Screen implements StrategicUi {
    private static final int MAX_W = 570, MAX_H = 318, SLOT = 58, STEP = 60;
    private int W = MAX_W, H = MAX_H;
    private static final int GOLD = 0xFFE0C060, TEXT = 0xFFD8D8D8, DIM = 0xFF9A9A9A, GREEN = 0xFF7FD07F, RED = 0xFFE08060;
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
            Map.entry("artillery_company", "Horse arty"), Map.entry("military_police", "Provost"), Map.entry("observers", "Signallers"));

    private final Screen parent;
    boolean divisionsTab, generalsTab;
    /** the design being edited: its id ("" = new, unsaved), name and 20 slots */
    private String editId = "";
    private String editName = "New division";
    private final String[] slots = new String[DivisionTemplate.LINE + DivisionTemplate.SUPPORT];
    private int townIndex, seenVersion, ticks, scroll;
    private EditBox nameBox;

    public ArmyScreen(Screen parent) {
        super(Component.literal("Army"));
        this.parent = parent;
        Arrays.fill(slots, "");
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

    private List<Division> divisions() {
        Nation n = ClientState.myNation();
        if (n == null) return List.of();
        return ClientState.snapshot.divisions.stream().filter(d -> d.nation.equals(n.id)).toList();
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

    private TownRecord trainTown() {
        List<TownRecord> l = barracksTowns();
        return l.isEmpty() ? null : l.get(Math.floorMod(townIndex, l.size()));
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

    @Override
    protected void init() {
        W = Math.min(MAX_W, width - 6);
        H = Math.min(MAX_H, height - 6);
        seenVersion = ClientState.version;
        int x = left(), y = top();
        boolean leader = ClientState.amLeader();
        addRenderableWidget(dev.octocraft.client.Theme.button(Component.literal("Raise"), b -> { divisionsTab = false; generalsTab = false; rebuildWidgets(); })
                .bounds(x + W - 224, y + 4, 70, 16).build()).active = divisionsTab || generalsTab;
        addRenderableWidget(dev.octocraft.client.Theme.button(Component.literal("Divisions"), b -> { divisionsTab = true; generalsTab = false; rebuildWidgets(); })
                .bounds(x + W - 150, y + 4, 70, 16).build()).active = !divisionsTab || generalsTab;
        addRenderableWidget(dev.octocraft.client.Theme.button(Component.literal("Generals"), b -> { generalsTab = true; rebuildWidgets(); })
                .bounds(x + W - 76, y + 4, 70, 16).build()).active = !generalsTab;
        addRenderableWidget(dev.octocraft.client.Theme.button(Component.translatable("gui.back"), b -> onClose()).bounds(x + 8, y + H - 24, 60, 18).build());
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
            java.util.UUID id = dev.octocraft.war.Formations.id(n.id, t);
            for (DivisionTemplate d : designs()) if (d.id.equals(id)) out.add(d);
        }
        return out;
    }

    private int colW() { return (W - 12) / Math.max(3, formations().size()); }

    private void initDesigns(int x, int y, boolean leader) {
        TownRecord town = trainTown();
        int by = y + H - 24;
        Button where = addRenderableWidget(dev.octocraft.client.Theme.button(Component.literal(town == null ? "No barracks" : "At: " + town.name()),
                b -> { townIndex++; rebuildWidgets(); }).bounds(x + W - 150, by, 142, 18).build());
        where.active = barracksTowns().size() > 1;
        where.setTooltip(Tooltip.create(Component.literal("The town whose barracks house the men and whose stockpile equips them. Click for the next one.")));
        List<DivisionTemplate> f = formations();
        for (int i = 0; i < f.size(); i++) {
            DivisionTemplate t = f.get(i);
            int cx = x + 6 + i * colW();
            String label = font.width("Raise " + t.name) <= colW() - 16 ? "Raise " + t.name : "Raise";
            Button raise = addRenderableWidget(dev.octocraft.client.Theme.button(Component.literal(label),
                    b -> send(ArmyService.Op.TRAIN, t.id.toString(), trainTown().id().toString(), List.of()))
                    .bounds(cx + 4, by - 26, colW() - 12, 18).build());
            raise.active = leader && town != null;
        }
    }

    private void initDivisions(int x, int y, boolean leader) {
        int ry = y + 62 - scroll * 22;
        for (Division d : divisions()) {
            if (ry >= y + 58 && ry < y + H - 48) {
                Button b = addRenderableWidget(dev.octocraft.client.Theme.button(Component.literal("Disband"),
                        x2 -> send(ArmyService.Op.DISBAND, d.id.toString(), "", List.of())).bounds(x + W - 60, ry, 54, 18).build());
                b.active = leader;
                b.setTooltip(Tooltip.create(Component.literal("The men go home to their town and the equipment back into its stockpile.")));
                // its general: leading it, or the army it is attached to; click for the next choice
                General cur = commanderOf(d.id);
                String label = cur == null ? "-" : (d.id.equals(cur.division) ? "" : "› ") + cur.name;
                Button gb = addRenderableWidget(dev.octocraft.client.Theme.button(Component.literal(font.plainSubstrByWidth(label, 92)),
                        x2 -> nextGeneral(d)).bounds(x + 330, ry, 100, 18).build());
                gb.active = leader && !generals().isEmpty();
                gb.setTooltip(Tooltip.create(Component.literal((cur == null ? "No general." : (d.id.equals(cur.division) ? "Led by " : "In the army of ")
                        + cur.title() + " (" + cur.traitList() + ", " + cur.battles + " battles).")
                        + "\nClick: lead it with the next general, or attach it to his army (›), or none. A general leads one division;"
                        + " attached divisions follow his operations.")));
            }
            ry += 22;
        }
    }

    // ---------------------------------------------------------------- generals

    private List<General> generals() {
        Nation n = ClientState.myNation();
        if (n == null) return List.of();
        return ClientState.snapshot.generals.stream().filter(g -> g.nation.equals(n.id)).toList();
    }

    private General commanderOf(java.util.UUID div) {
        for (General g : generals()) if (g.commands(div)) return g;
        return null;
    }

    /** the next choice for a division's general: none, then each general leading it, then each one's army */
    private void nextGeneral(Division d) {
        List<String[]> options = new ArrayList<>();                     // {op, general id} ("" op: none)
        options.add(new String[] {"", ""});
        for (General g : generals()) {
            if (g.division == null || g.division.equals(d.id)) options.add(new String[] {"lead", g.id.toString()});
            if (!d.id.equals(g.division)) options.add(new String[] {"attach", g.id.toString()});
        }
        General cur = commanderOf(d.id);
        int at = 0;
        for (int i = 0; i < options.size(); i++) {
            String[] o = options.get(i);
            if (cur != null && o[1].equals(cur.id.toString()) && o[0].equals(d.id.equals(cur.division) ? "lead" : "attach")) at = i;
        }
        String[] next = options.get((at + 1) % options.size());
        String div = d.id.toString();
        switch (next[0]) {
            case "lead" -> send(ArmyService.Op.ASSIGN_GENERAL, next[1], div, List.of());
            case "attach" -> send(ArmyService.Op.ATTACH_DIVISION, next[1], div, List.of());
            default -> {                                                     // none: out of his hands
                if (cur != null && d.id.equals(cur.division)) send(ArmyService.Op.ASSIGN_GENERAL, cur.id.toString(), "", List.of());
                else if (cur != null) send(ArmyService.Op.ATTACH_DIVISION, cur.id.toString(), div, List.of());
            }
        }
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
            g.drawString(font, font.plainSubstrByWidth(s.effect, W - 20), x + 8, sy + 22, DIM);
            sy += 32;
        }
        if (gen.atSchool()) {
            long now = clientTime(), left = Math.max(0, gen.schoolUntil - now) / 20;
            String line = "At the academy at " + gen.schoolName + ": " + gen.studying.title + " " + gen.level(gen.studying) + " to "
                    + (gen.level(gen.studying) + 1) + ", " + left / 60 + ":" + String.format("%02d", left % 60) + " left";
            g.drawString(font, font.plainSubstrByWidth(line, W - 110), x + 8, sy + 10, TEXT);
            int bw = Math.max(60, W - 120), p = (int) Math.round(bw * gen.schoolProgress(now));
            g.fill(x + 8, sy + 22, x + 8 + bw, sy + 28, 0xFF303030);
            g.fill(x + 8, sy + 22, x + 8 + p, sy + 28, GREEN);
        }
    }

    private void initGenerals(int x, int y, boolean leader) {
        Nation n = ClientState.myNation();
        if (n == null) return;
        Button raise = addRenderableWidget(dev.octocraft.client.Theme.button(Component.literal("Raise a general (" + Math.round(General.COST) + ")"),
                b -> minecraft.setScreen(new NamePromptScreen(this, Component.literal("Raise a general"), Component.literal("His name"),
                        General.randomName(n.culture, new java.util.Random()), 1, General.NAME_MAX,
                        name -> send(ArmyService.Op.RAISE_GENERAL, name, "", List.of())))).bounds(x + W - 160, y + 26, 152, 18).build());
        raise.active = leader && n.treasury >= General.COST && generals().size() < General.MAX_PER_NATION;
        raise.setTooltip(Tooltip.create(Component.literal("A general costs " + Math.round(General.COST) + " from the treasury. He comes with a"
                + " period name (change it if you like), one or two traits and four skills at level 1-2. Battle brings rank and skill; a Military Academy trains a skill.")));
        if (logOf != null || skillsOf != null) {
            addRenderableWidget(dev.octocraft.client.Theme.button(Component.literal("All generals"), b -> { logOf = null; skillsOf = null; rebuildWidgets(); })
                    .bounds(x + W - 110, y + H - 24, 102, 18).build());
            if (skillsOf != null) initSkills(x, y, leader, n);
            return;
        }
        int ry = y + 62 - scroll * 22;
        for (General g : generals()) {
            if (ry >= y + 58 && ry < y + H - 48) {
                String gid = g.id.toString();
                addRenderableWidget(dev.octocraft.client.Theme.button(Component.literal("Skills"), b -> { skillsOf = g.id; rebuildWidgets(); })
                        .bounds(x + W - 230, ry, 52, 18).build())
                        .setTooltip(Tooltip.create(Component.literal("His skills, what the next level needs, and officer school.")));
                addRenderableWidget(dev.octocraft.client.Theme.button(Component.literal("Log"), b -> { logOf = g.id; rebuildWidgets(); })
                        .bounds(x + W - 176, ry, 50, 18).build());
                Button rn = addRenderableWidget(dev.octocraft.client.Theme.button(Component.literal("Rename"), b ->
                        minecraft.setScreen(new NamePromptScreen(this, Component.literal("Rename general"), Component.literal("His name"),
                                g.name, 1, General.NAME_MAX, name -> send(ArmyService.Op.RENAME_GENERAL, gid, name, List.of()))))
                        .bounds(x + W - 124, ry, 58, 18).build());
                rn.active = leader;
                Button dm = addRenderableWidget(dev.octocraft.client.Theme.button(Component.literal("Retire"),
                        b -> send(ArmyService.Op.DISMISS_GENERAL, gid, "", List.of())).bounds(x + W - 64, ry, 56, 18).build());
                dm.active = leader;
                dm.setTooltip(Tooltip.create(Component.literal("He leaves the army (the money is not refunded); his divisions stay.")));
            }
            ry += 22;
        }
    }

    private void renderGenerals(GuiGraphics g, int x, int y) {
        Nation n = ClientState.myNation();
        g.drawString(font, "Treasury " + Math.round(n.treasury) + "   Generals " + generals().size() + " / " + General.MAX_PER_NATION, x + 8, y + 31, DIM);
        if (logOf != null) {
            General gen = generals().stream().filter(o -> o.id.equals(logOf)).findFirst().orElse(null);
            if (gen == null) { logOf = null; return; }
            g.drawString(font, gen.title() + " (" + gen.traitList() + ")", x + 8, y + 50, GOLD);
            int ly = y + 64;
            int rows = (y + H - 32 - ly) / 10;
            List<String> log = gen.log.subList(Math.max(0, gen.log.size() - rows), gen.log.size());
            if (log.isEmpty()) g.drawString(font, "No reports yet.", x + 8, ly, DIM);
            for (String l : log) { g.drawString(font, font.plainSubstrByWidth(l, W - 20), x + 8, ly, TEXT); ly += 10; }
            return;
        }
        if (skillsOf != null) {
            General gen = generals().stream().filter(o -> o.id.equals(skillsOf)).findFirst().orElse(null);
            if (gen == null) { skillsOf = null; return; }
            renderSkills(g, x, y, gen);
            return;
        }
        g.drawString(font, "General", x + 8, y + 46, DIM);
        g.drawString(font, "Battles", x + 200, y + 46, DIM);
        g.drawString(font, "Army", x + 245, y + 46, DIM);
        int ry = y + 62 - scroll * 22;
        List<General> all = generals();
        if (all.isEmpty()) g.drawString(font, "No generals. Raise one, then put him at the head of a division on the Divisions tab.", x + 8, y + 64, DIM);
        for (General gen : all) {
            if (ry >= y + 58 && ry < y + H - 48) {
                g.drawString(font, font.plainSubstrByWidth(gen.title(), 188), x + 8, ry + 1, GOLD);
                g.drawString(font, font.plainSubstrByWidth(gen.skillLine() + " · " + gen.traitList(), 188), x + 8, ry + 10, DIM);
                g.drawString(font, String.valueOf(gen.battles), x + 200, ry + 5, TEXT);
                Division own = gen.division == null ? null : divisions().stream().filter(d -> d.id.equals(gen.division)).findFirst().orElse(null);
                String army = gen.atSchool() ? "at the academy (" + gen.studying.title + ")"
                        : (own == null ? "no division" : own.name) + (gen.attached.isEmpty() ? "" : " +" + gen.attached.size())
                        + (gen.plan == General.Plan.NONE ? "" : gen.plan == General.Plan.OFFENSIVE ? " · offensive" : " · defending");
                g.drawString(font, font.plainSubstrByWidth(army, Math.max(40, W - 232 - 250)), x + 245, ry + 5, gen.atSchool() ? DIM : TEXT);
            }
            ry += 22;
        }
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
    public boolean mouseScrolled(double mx, double my, double dx, double dy) {
        if (divisionsTab || generalsTab) {
            int rows = generalsTab ? generals().size() : divisions().size();
            scroll = Math.max(0, Math.min(Math.max(0, rows - 8), scroll - (int) Math.signum(dy)));
            rebuildWidgets();
        }
        return true;
    }

    // ---------------------------------------------------------------- drawing

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        renderBackground(g, mouseX, mouseY, partialTick);
        mouseXAt = mouseX;
        mouseYAt = mouseY;
        hoverText = null;
        int x = left(), y = top();
        dev.octocraft.client.Theme.panel(g, x, y, x + W, y + H);
        g.renderOutline(x, y, W, h(), 0xFF6B5A3A);
        Nation n = ClientState.myNation();
        ArmyService.Manpower mp = manpower();
        g.drawString(font, "Army" + (n == null ? "" : " of " + n.name), x + 8, y + 8, GOLD);
        if (mp != null) g.drawString(font, "Soldiers " + mp.soldiers() + " / " + mp.beds() + " barracks beds", x + 150, y + 8,
                mp.beds() == 0 ? RED : TEXT);
        if (n == null) g.drawString(font, "You have no nation.", x + 8, y + 30, TEXT);
        else if (generalsTab) renderGenerals(g, x, y);
        else if (divisionsTab) renderDivisions(g, x, y, mp);
        else renderDesigns(g, x, y);
        for (var w : renderables) w.render(g, mouseX, mouseY, partialTick);
        if (hoverText != null) g.renderTooltip(font, font.split(Component.literal(hoverText), 220), mouseX, mouseY);
    }

    private int mouseXAt, mouseYAt;
    private String hoverText;

    private int h() { return H; }

    private void renderDesigns(GuiGraphics g, int x, int y) {
        TownRecord town = trainTown();
        TownState st = town == null ? null : ClientTowns.state(town.id());
        List<DivisionTemplate> f = formations();
        if (f.isEmpty()) { g.drawString(font, ClientState.myNation() == null ? "Found a nation to raise troops." : "Drawing up the formations...", x + 8, y + 30, DIM); return; }
        for (int i = 0; i < f.size(); i++) {
            DivisionTemplate t = f.get(i);
            dev.octocraft.war.Formations.Tier tier = dev.octocraft.war.Formations.tierOf(t);
            DivisionStats d = t.stats();
            int cx = x + 6 + i * colW(), cw = colW() - 8, cy = y + 26;
            g.fill(cx, cy - 2, cx + cw + 4, y + H - 54, 0x40000000);
            g.drawString(font, t.name, cx + 4, cy, GOLD);
            if (tier != dev.octocraft.war.Formations.Tier.CAVALRY)               // the infantry's three grades; the horse apart
                g.drawString(font, "★".repeat(i + 1), cx + cw - font.width("★★★") + 2, cy, GOLD);
            cy += 12;
            for (var line : font.split(Component.literal(tier == null ? "" : tier.description), cw)) { g.drawString(font, line, cx + 4, cy, DIM); cy += 9; }
            cy += 3;
            // what's in it
            java.util.Map<String, Integer> parts = new java.util.LinkedHashMap<>();
            for (String sid : t.slots()) if (!sid.isEmpty()) parts.merge(sid, 1, Integer::sum);
            StringBuilder sb = new StringBuilder();
            for (var e : parts.entrySet()) {
                dev.octocraft.war.UnitType u = dev.octocraft.war.UnitType.get(e.getKey());
                sb.append(sb.isEmpty() ? "" : ", ").append(e.getValue() > 1 ? e.getValue() + "× " : "").append(u == null ? e.getKey() : u.name());
            }
            for (var line : font.split(Component.literal(sb.toString()), cw)) { g.drawString(font, line, cx + 4, cy, TEXT); cy += 9; }
            cy += 4;
            String[][] rows = {{"Men", String.valueOf(d.men)}, {"Training", d.trainSeconds / 60 + " min " + d.trainSeconds % 60 + " s"},
                    {"Attack", String.format("%.0f", d.soft)}, {"Defence", String.format("%.0f", d.defence)},
                    {"Morale", String.format("%.0f", d.org)}, {"March", Math.round(d.speed) + " km/h"}};
            for (String[] r : rows) {
                g.drawString(font, r[0], cx + 4, cy, TEXT);
                g.drawString(font, r[1], cx + cw - font.width(r[1]), cy, GOLD);
                cy += 9;
            }
            cy += 3;
            g.drawString(font, "Needs" + (town == null ? "" : " (in " + town.name() + ")"), cx + 4, cy, DIM);
            cy += 10;
            for (var e : d.equipment.entrySet()) {
                if (cy > y + H - 64) { g.drawString(font, "…", cx + 4, cy, DIM); break; }
                int have = st == null ? 0 : st.stockpile.getOrDefault(e.getKey(), 0);
                String name = TownState.item(e.getKey()).getDescription().getString();
                String c = e.getValue() + " / " + have;
                g.drawString(font, font.plainSubstrByWidth(name, cw - font.width(c) - 8), cx + 4, cy, TEXT);
                g.drawString(font, c, cx + cw - font.width(c), cy, have >= e.getValue() ? GREEN : RED);
                cy += 9;
            }
        }
        if (st != null) {
            ArmyService.Manpower mp = manpower();
            int[] here = mp == null ? new int[] {0, 0} : mp.towns().getOrDefault(town.id(), new int[] {0, 0});
            g.drawString(font, "Free barracks beds " + Math.max(0, here[0] - here[1]) + ", civilians " + st.population, x + 76, y + H - 19, DIM);
        }
    }

    private void renderDivisions(GuiGraphics g, int x, int y, ArmyService.Manpower mp) {
        // barracks per town
        StringBuilder towns = new StringBuilder();
        if (mp != null) for (var e : mp.towns().entrySet()) {
            if (e.getValue()[0] == 0) continue;
            String name = ClientTowns.town(e.getKey()).map(TownRecord::name).orElse("?");
            towns.append(towns.isEmpty() ? "" : "   ").append(name).append(' ').append(e.getValue()[1]).append('/').append(e.getValue()[0]);
        }
        g.drawString(font, font.plainSubstrByWidth(towns.isEmpty() ? "No barracks yet: build one in a town (Military buildings)." : "Barracks: " + towns, W - 16),
                x + 8, y + 26, towns.isEmpty() ? RED : DIM);
        g.drawString(font, "Division", x + 8, y + 46, DIM);
        g.drawString(font, "Men", x + 150, y + 46, DIM);
        g.drawString(font, "Barracks", x + 182, y + 46, DIM);
        g.drawString(font, "Amm/Food/Fod", x + 252, y + 46, DIM);
        g.drawString(font, "General", x + 330, y + 46, DIM);
        g.drawString(font, "Status", x + 436, y + 46, DIM);
        int ry = y + 62 - scroll * 22;
        long now = minecraft.level == null ? 0 : minecraft.level.getGameTime();
        List<Division> all = divisions();
        if (all.isEmpty()) g.drawString(font, "No divisions. Raise one at a town with barracks.", x + 8, y + 64, DIM);
        for (Division d : all) {
            if (ry >= y + 58 && ry < y + H - 48) {
                g.drawString(font, font.plainSubstrByWidth(d.name, 138), x + 8, ry + 5, TEXT);
                g.drawString(font, String.valueOf(d.men), x + 150, ry + 5, TEXT);
                g.drawString(font, font.plainSubstrByWidth(ClientTowns.town(d.home).map(TownRecord::name).orElse("?"), 66), x + 182, ry + 5, TEXT);
                int horses = dev.octocraft.war.Logistics.horses(d);
                String sup = Math.round(d.supply * 100) + "/" + Math.round(d.food * 100) + "/" + (horses > 0 ? String.valueOf(Math.round(d.fodder * 100)) : "-");
                boolean short_ = d.supply < 0.2 || d.food < 0.2 || horses > 0 && d.fodder < 0.2;
                g.drawString(font, sup, x + 252, ry + 5, short_ ? RED : TEXT);
                if (mouseXAt >= x + 252 && mouseXAt < x + 328 && mouseYAt >= ry && mouseYAt < ry + 18)
                    hoverText = dev.octocraft.war.Logistics.readout(d.supply, d.food, d.fodder, horses)
                            + ". Food: any food the towns stock (bread, the period dishes, meat, fish). Fodder: hay, wheat, oats or barley."
                            + " Out of food the men desert and lose heart; out of fodder the horses can't charge and the guns crawl.";
                String status = d.training() ? "Training " + Math.max(0, (d.readyAt - now) / 20) + "s" : "Ready";
                g.drawString(font, font.plainSubstrByWidth(status, 70), x + 436, ry + 5, d.training() ? GOLD : GREEN);
            }
            ry += 22;
        }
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
