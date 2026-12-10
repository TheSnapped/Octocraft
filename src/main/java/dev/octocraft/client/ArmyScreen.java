package dev.octocraft.client;

import dev.octocraft.network.OctoNetwork;
import dev.octocraft.town.TownState;
import dev.octocraft.war.ArmyService;
import dev.octocraft.war.Division;
import dev.octocraft.war.DivisionStats;
import dev.octocraft.war.DivisionTemplate;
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
            Map.entry("mortar_team", "Mortars"), Map.entry("siege_battery", "Siege bty"), Map.entry("cavalry", "Lt. cav."),
            Map.entry("heavy_cavalry", "Hvy. cav."), Map.entry("engineers", "Sappers"), Map.entry("marines", "Marines"),
            Map.entry("highlanders", "Highlanders"), Map.entry("sharpshooters", "Sharpshtrs"), Map.entry("zouaves", "Zouaves"),
            Map.entry("guard_infantry", "Guard"), Map.entry("grenzer", "Grenzer"), Map.entry("bersaglieri", "Bersaglieri"),
            Map.entry("cazadores", "Cazadores"), Map.entry("cossacks", "Cossacks"), Map.entry("fieldjagers", "Fältjägare"),
            Map.entry("colonial_infantry", "KNIL"), Map.entry("bashi_bazouks", "Bashi-bzk"), Map.entry("gauchos", "Gauchos"),
            Map.entry("kiheitai", "Kiheitai"), Map.entry("ever_victorious", "E.V. Army"), Map.entry("gurkhas", "Gurkhas"),
            Map.entry("hq", "Staff"), Map.entry("supply_company", "Commissariat"), Map.entry("radio_company", "Telegraph"),
            Map.entry("field_hospital", "Ambulance"), Map.entry("engineer_company", "Pontoons"), Map.entry("recon_company", "Scouts"),
            Map.entry("artillery_company", "Horse arty"), Map.entry("military_police", "Provost"), Map.entry("observers", "Signallers"));

    private final Screen parent;
    boolean divisionsTab;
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
        addRenderableWidget(dev.octocraft.client.Theme.button(Component.literal("Designs"), b -> { divisionsTab = false; rebuildWidgets(); })
                .bounds(x + W - 172, y + 4, 80, 16).build()).active = divisionsTab;
        addRenderableWidget(dev.octocraft.client.Theme.button(Component.literal("Divisions"), b -> { divisionsTab = true; rebuildWidgets(); })
                .bounds(x + W - 88, y + 4, 80, 16).build()).active = !divisionsTab;
        addRenderableWidget(dev.octocraft.client.Theme.button(Component.translatable("gui.back"), b -> onClose()).bounds(x + 8, y + H - 24, 60, 18).build());
        if (divisionsTab) initDivisions(x, y, leader);
        else initDesigns(x, y, leader);
    }

    private void initDesigns(int x, int y, boolean leader) {
        // designs
        int ry = y + 34;
        for (DivisionTemplate t : designs()) {
            if (ry > y + H - 70) break;
            Button b = addRenderableWidget(dev.octocraft.client.Theme.button(Component.literal(font.plainSubstrByWidth(t.name, 104)), x2 -> { load(t); rebuildWidgets(); })
                    .bounds(x + 6, ry, 112, 18).build());
            b.active = !t.id.toString().equals(editId);
            ry += 20;
        }
        addRenderableWidget(dev.octocraft.client.Theme.button(Component.literal("+ New design"), b -> { load(null); rebuildWidgets(); })
                .bounds(x + 6, ry + 4, 112, 18).build());
        // name
        int cx = x + 124;
        nameBox = new EditBox(font, cx, y + 28, 4 * STEP - 2, 16, Component.literal("Name"));
        nameBox.setMaxLength(ArmyService.NAME_MAX);
        nameBox.setValue(editName);
        nameBox.setResponder(v -> editName = v);
        addRenderableWidget(nameBox);
        // support companies, then the 4 x 4 line
        for (int i = 0; i < DivisionTemplate.SUPPORT; i++) slotButton(DivisionTemplate.LINE + i, cx + i * STEP, y + 62, true);
        for (int i = 0; i < DivisionTemplate.LINE; i++) slotButton(i, cx + (i % 4) * STEP, y + 96 + (i / 4) * 21, false);
        // save, delete, train
        int by = y + H - 24;
        Button save = addRenderableWidget(dev.octocraft.client.Theme.button(Component.literal(editId.isEmpty() ? "Save design" : "Save changes"),
                b -> send(ArmyService.Op.SAVE_TEMPLATE, editId, editName, Arrays.asList(slots))).bounds(x + 76, by, 90, 18).build());
        save.active = leader;
        Button del = addRenderableWidget(dev.octocraft.client.Theme.button(Component.literal("Delete"), b -> {
            send(ArmyService.Op.DELETE_TEMPLATE, editId, "", List.of());
            load(null);
        }).bounds(x + 170, by, 60, 18).build());
        del.active = leader && !editId.isEmpty();
        TownRecord town = trainTown();
        Button where = addRenderableWidget(dev.octocraft.client.Theme.button(Component.literal(town == null ? "No barracks" : "At: " + town.name()),
                b -> { townIndex++; rebuildWidgets(); }).bounds(x + W - 238, by, 130, 18).build());
        where.active = barracksTowns().size() > 1;
        where.setTooltip(Tooltip.create(Component.literal("The town whose barracks house the division and whose stockpile equips it. Click for the next one.")));
        Button train = addRenderableWidget(dev.octocraft.client.Theme.button(Component.literal("Train division"),
                b -> send(ArmyService.Op.TRAIN, editId, trainTown().id().toString(), List.of())).bounds(x + W - 104, by, 96, 18).build());
        train.active = leader && town != null && !editId.isEmpty() && stats().lineUnits > 0;
        if (editId.isEmpty()) train.setTooltip(Tooltip.create(Component.literal("Save the design first.")));
    }

    private void slotButton(int i, int bx, int by, boolean support) {
        String id = slots[i];
        UnitType u = UnitType.get(id);
        Button b = addRenderableWidget(dev.octocraft.client.Theme.button(Component.literal(u == null ? "+" : shortName(id)),
                x2 -> minecraft.setScreen(new Picker(this, support, pick -> { slots[i] = pick; minecraft.setScreen(this); }))).bounds(bx, by, SLOT, 19).build());
        if (u != null) b.setTooltip(Tooltip.create(Component.literal(u.name() + " — " + u.men() + " men\n" + u.description())));
    }

    private void initDivisions(int x, int y, boolean leader) {
        int ry = y + 62 - scroll * 22;
        for (Division d : divisions()) {
            if (ry >= y + 58 && ry < y + H - 48) {
                Button b = addRenderableWidget(dev.octocraft.client.Theme.button(Component.literal("Disband"),
                        x2 -> send(ArmyService.Op.DISBAND, d.id.toString(), "", List.of())).bounds(x + W - 76, ry, 68, 18).build());
                b.active = leader;
                b.setTooltip(Tooltip.create(Component.literal("The men go home to their town and the equipment back into its stockpile.")));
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
        if (divisionsTab) {
            scroll = Math.max(0, Math.min(Math.max(0, divisions().size() - 8), scroll - (int) Math.signum(dy)));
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
        else if (divisionsTab) renderDivisions(g, x, y, mp);
        else renderDesigns(g, x, y);
        for (var w : renderables) w.render(g, mouseX, mouseY, partialTick);
        if (hoverText != null) g.renderTooltip(font, font.split(Component.literal(hoverText), 220), mouseX, mouseY);
    }

    private int mouseXAt, mouseYAt;
    private String hoverText;

    private int h() { return H; }

    private void renderDesigns(GuiGraphics g, int x, int y) {
        g.drawString(font, "Designs", x + 6, y + 24, DIM);
        int cx = x + 124;
        g.drawString(font, "Support companies (4)", cx, y + 51, DIM);
        g.drawString(font, "Line units (16)", cx, y + 85, DIM);
        DivisionStats d = stats();
        // combination bonuses under the grid: name, then what it does (wrapped)
        int by = y + 182, bw = 4 * STEP - 2;
        g.drawString(font, d.bonuses.isEmpty() ? "No combination bonuses: mix units." : "Combination bonuses", cx, by, DIM);
        by += 11;
        for (DivisionStats.Bonus b : d.bonuses) {
            if (by > y + H - 38) break;
            g.drawString(font, (b.penalty() ? "▼ " : "▲ ") + b.name(), cx, by, b.penalty() ? RED : GREEN);
            boolean hover = mouseXAt >= cx && mouseXAt < cx + bw && mouseYAt >= by && mouseYAt < by + 10;
            if (hover) hoverText = b.effect();
            by += 10;
        }
        if (d.bonuses.size() > 0) g.drawString(font, "(hover a bonus for details)", cx, Math.min(by + 1, y + H - 36), DIM);
        // stats
        int sx = x + 372, sw = W - 372 - 6, sy = y + 28;
        String[][] rows = {
                {"Men", String.valueOf(d.men)},
                {"Training", d.trainSeconds / 60 + " min " + d.trainSeconds % 60 + " s"},
                {"Speed", Math.round(d.lineUnits == 0 ? 0 : d.speed) + " km/h"},
                {"Organisation", String.format("%.0f", d.org)},
                {"Soft attack", String.format("%.1f", d.soft)},
                {"Hard attack", String.format("%.1f", d.hard)},
                {"Defence", String.format("%.1f", d.defence)},
                {"Breakthrough", String.format("%.1f", d.breakthrough)},
                {"Armour", String.format("%.0f mm", d.armour)},
                {"Piercing", String.format("%.0f mm", d.piercing)},
                {"Hardness", Math.round(d.hardness * 100) + "%"},
                {"Strength", String.format("%.0f", d.hp)},
                {"Recon", String.format("%.0f", d.recon)},
                {"Air defence", String.format("%.0f", d.aa)}};
        g.drawString(font, "Division", sx, sy - 4, DIM);
        sy += 8;
        for (String[] r : rows) {
            g.drawString(font, r[0], sx, sy, TEXT);
            g.drawString(font, r[1], sx + sw - font.width(r[1]), sy, GOLD);
            sy += 9;
        }
        // cost, against the training town's stock
        TownRecord town = trainTown();
        TownState st = town == null ? null : ClientTowns.state(town.id());
        sy += 4;
        g.drawString(font, "Equipment" + (town == null ? "" : " (in " + town.name() + ")"), sx, sy, DIM);
        sy += 11;
        for (var e : d.equipment.entrySet()) {
            if (sy > y + H - 46) { g.drawString(font, "…", sx, sy, DIM); break; }
            int have = st == null ? 0 : st.stockpile.getOrDefault(e.getKey(), 0);
            String name = TownState.item(e.getKey()).getDescription().getString();
            String c = e.getValue() + " / " + have;
            g.drawString(font, font.plainSubstrByWidth(name, sw - font.width(c) - 4), sx, sy, TEXT);
            g.drawString(font, c, sx + sw - font.width(c), sy, have >= e.getValue() ? GREEN : RED);
            sy += 9;
        }
        if (st != null) {
            ArmyService.Manpower mp = manpower();
            int[] here = mp == null ? new int[] {0, 0} : mp.towns().getOrDefault(town.id(), new int[] {0, 0});
            g.drawString(font, "Free beds " + Math.max(0, here[0] - here[1]) + ", civilians " + st.population, sx, y + H - 36,
                    here[0] - here[1] >= d.men ? DIM : RED);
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
        g.drawString(font, "Men", x + 230, y + 46, DIM);
        g.drawString(font, "Barracks", x + 270, y + 46, DIM);
        g.drawString(font, "Status", x + 380, y + 46, DIM);
        int ry = y + 62 - scroll * 22;
        long now = minecraft.level == null ? 0 : minecraft.level.getGameTime();
        List<Division> all = divisions();
        if (all.isEmpty()) g.drawString(font, "No divisions. Design one, then train it at a town with barracks.", x + 8, y + 64, DIM);
        for (Division d : all) {
            if (ry >= y + 58 && ry < y + H - 48) {
                g.drawString(font, font.plainSubstrByWidth(d.name, 216), x + 8, ry + 5, TEXT);
                g.drawString(font, String.valueOf(d.men), x + 230, ry + 5, TEXT);
                g.drawString(font, ClientTowns.town(d.home).map(TownRecord::name).orElse("?"), x + 270, ry + 5, TEXT);
                String status = d.training() ? "Training, " + Math.max(0, (d.readyAt - now) / 20) + " s" : "Ready";
                g.drawString(font, status, x + 380, ry + 5, d.training() ? GOLD : GREEN);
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
