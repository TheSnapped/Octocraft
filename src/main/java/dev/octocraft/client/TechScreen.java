package dev.octocraft.client;

import dev.octocraft.network.OctoNetwork;
import dev.octocraft.world.Council;
import dev.octocraft.world.Nation;
import dev.octocraft.world.WorldSnapshot;
import dev.octocraft.world.law.Mod;
import dev.octocraft.world.season.Calendar;
import dev.octocraft.world.tech.Tech;
import dev.octocraft.world.tech.TechService;
import dev.octocraft.world.tech.TechTree;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * The tech tree: branches on the left, one branch's technologies in columns by year and age on the right, and below them what the
 * one under the pointer (or the one picked) needs, gives and costs. A click picks it, a second click or the button researches it.
 */
public class TechScreen extends Screen implements StrategicUi {
    private static final int NW = 148, NH = 30, GAP = 30, STEP = NW + GAP, GY = 12, SIDE = 118, INFO = 84, MARGIN = 13;
    private static final int KNOWN = 0xFF6F9A4A, CHAIN = 0xFF6A5A40;
    private static Tech.Branch branch = Tech.Branch.INDUSTRY;
    /** the one picked with a click */
    private static Tech picked;

    private final Screen parent;
    /** column and lane of each technology of the branch */
    private final Map<Tech, int[]> at = new HashMap<>();
    /** the age and the first year of each column */
    private final List<Tech.Age> ages = new ArrayList<>();
    private final List<Integer> years = new ArrayList<>();
    private net.minecraft.client.gui.components.Button research;
    private double sx, sy;
    private int lanes, seen;
    private boolean placed;

    public TechScreen(Screen parent) {
        super(Component.literal("Technology"));
        this.parent = parent;
    }

    /** the branch shown when the screen next opens */
    public static void show(Tech.Branch b) { branch = b; }

    private int w() { return Math.min(width - 16, 900); }
    private int h() { return Math.min(height - 16, 460); }
    private int x0() { return (width - w()) / 2; }
    private int y0() { return (height - h()) / 2; }
    private int gx0() { return x0() + SIDE + 8; }
    private int gx1() { return x0() + w() - 8; }
    private int gy0() { return y0() + 64; }
    private int gy1() { return y0() + h() - 10 - INFO; }
    /** from one row to the next: the rows spread over the height there is */
    private int pitch() { return Math.max(NH + GY, Math.min(NH + 34, (gy1() - gy0() - MARGIN + GY) / Math.max(1, lanes))); }
    private int rows() { return Math.max(2, (gy1() - gy0() - MARGIN + GY) / (NH + GY)); }

    private static int year() {
        var l = net.minecraft.client.Minecraft.getInstance().level;
        return l == null ? Calendar.START_YEAR : Calendar.of(l.getDayTime()).year();
    }

    /** does this player own the server? It only tells its owner of the command */
    private static boolean owner() {
        var c = net.minecraft.client.Minecraft.getInstance().getConnection();
        var o = c == null ? null : c.getCommands().getRoot().getChild("octocraft");
        return o != null && o.getChild("tech") != null;
    }

    /** nobody but the owner needs the Technology buttons while the tree is off */
    public static boolean offered() { return ClientState.snapshot.techOn || owner(); }

    private boolean sure;

    @Override
    protected void init() {
        seen = ClientState.version;
        int y = y0() + 34;
        for (Tech.Branch b : Tech.Branch.values()) {
            addRenderableWidget(Theme.button(Component.literal((b == branch ? "» " : "") + b.title), q -> { branch = b; placed = false; rebuildWidgets(); })
                    .bounds(x0() + 8, y, SIDE - 8, 16).build());
            y += 18;
        }
        addRenderableWidget(Theme.button(Component.translatable("gui.back"), b -> onClose()).bounds(x0() + 8, y0() + h() - 24, 60, 18).build());
        research = addRenderableWidget(Theme.button(Component.literal("Research"), b -> choose(picked)).bounds(gx1() - 96, gy1() + INFO - 18, 90, 16).build());
        if (owner()) {
            boolean on = ClientState.snapshot.techOn;
            addRenderableWidget(Theme.button(Component.literal(sure ? "Click again: off for all" : on ? "Turn off for everybody" : "Turn on for everybody"), b -> {
                if (on && !sure) { sure = true; rebuildWidgets(); return; }
                sure = false;
                minecraft.getConnection().sendCommand("octocraft tech " + (on ? "off" : "on"));
            }).bounds(gx1() - 130, y0() + 17, 130, 14).tooltip(net.minecraft.client.gui.components.Tooltip.create(Component.literal(
                    "Only you, the server's owner, see this. Off: no one researches, and everything from the tree rests. Nothing learned is lost"))).build());
        }
        layout();
        if (!placed) {                                                  // open on the present day
            placed = true;
            int c = 0;
            for (int i = 0; i < years.size(); i++) if (years.get(i) <= year()) c = i;
            sx = Math.max(0, (c - 1) * STEP);
            sy = 0;
        }
        clamp();
    }

    private void layout() {
        at.clear();
        years.clear();
        ages.clear();
        List<Tech> l = new ArrayList<>();
        for (Tech t : TechTree.all().values()) if (t.branch == branch) l.add(t);
        l.sort(java.util.Comparator.comparingInt(t -> t.year));
        int max = rows();
        java.util.Set<Integer> taken = new java.util.HashSet<>();
        List<Tech> column = new ArrayList<>();
        lanes = 0;
        for (Tech t : l) {
            boolean after = false;                                      // it follows one that stands in this very column
            for (String n : t.needs) after |= column.contains(TechTree.get(n));
            if (years.isEmpty() || after || column.size() >= max || ages.get(ages.size() - 1) != t.age()) {
                years.add(t.year);
                ages.add(t.age());
                taken.clear();
                column.clear();
            }
            double want = 0;                                            // beside what it follows, as near as there is room
            int k = 0;
            for (String n : t.needs) { int[] p = at.get(TechTree.get(n)); if (p != null) { want += p[1]; k++; } }
            want = k == 0 ? 0 : want / k;
            int lane = -1;
            for (int i = 0; i < max; i++) if (!taken.contains(i) && (lane < 0 || Math.abs(i - want) < Math.abs(lane - want))) lane = i;
            taken.add(lane);
            column.add(t);
            lanes = Math.max(lanes, lane + 1);
            at.put(t, new int[]{years.size() - 1, lane});
        }
        if (picked == null || picked.branch != branch) {                // begin with the one being worked on, or the first that can be
            picked = null;
            Nation n = ClientState.myNation();
            if (n != null) for (String id : n.researching) if (picked == null && TechTree.get(id) != null && TechTree.get(id).branch == branch) picked = TechTree.get(id);
            if (n != null) for (Tech t : l) if (picked == null && TechService.blocker(ClientState.snapshot, n, t) == null && !TechService.knows(ClientState.snapshot, n, t)) picked = t;
            if (picked == null && !l.isEmpty()) picked = l.get(0);
        }
    }

    private void clamp() {
        sx = Math.max(0, Math.min(sx, (years.size() - 1) * STEP + NW - (gx1() - gx0())));
        sy = Math.max(0, Math.min(sy, (lanes - 1) * pitch() + NH + MARGIN + 2 - (gy1() - gy0())));
    }

    private int nx(int[] p) { return gx0() + p[0] * STEP - (int) sx; }
    private int ny(int[] p) { return gy0() + MARGIN + p[1] * pitch() - (int) sy; }

    private Tech pointed(double mx, double my) {
        if (mx < gx0() || mx >= gx1() || my < gy0() || my >= gy1()) return null;
        for (var e : at.entrySet()) {
            int x = nx(e.getValue()), y = ny(e.getValue());
            if (mx >= x && mx < x + NW && my >= y && my < y + NH) return e.getKey();
        }
        return null;
    }

    @Override
    public void tick() { if (seen != ClientState.version) rebuildWidgets(); }

    @Override
    public boolean isPauseScreen() { return false; }

    @Override
    public void onClose() { minecraft.setScreen(parent); }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (super.mouseClicked(mx, my, button)) return true;
        Tech t = button == 0 ? pointed(mx, my) : null;
        if (t == null) return false;
        if (t == picked) choose(t);
        picked = t;
        return true;
    }

    private static void choose(Tech t) { if (t != null) PacketDistributor.sendToServer(new OctoNetwork.ChooseTech(t.id)); }

    /** every technology on the way to this one, itself among them */
    private static void way(Tech t, java.util.Set<Tech> into) {
        if (t == null || !into.add(t)) return;
        for (String n : t.needs) way(TechTree.get(n), into);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double h, double v) {
        if (hasShiftDown()) sy -= v * 30; else sx -= v * 50;
        sx -= h * 50;
        clamp();
        return true;
    }

    @Override
    public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
        if (mx < gx0() || my < gy0()) return super.mouseDragged(mx, my, button, dx, dy);
        sx -= dx;
        sy -= dy;
        clamp();
        return true;
    }

    @Override
    public void renderBackground(GuiGraphics g, int mx, int my, float pt) { g.fill(0, 0, width, height, 0x50000000); }

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        renderBackground(g, mx, my, pt);
        int x = x0(), y = y0();
        Theme.panel(g, x, y, x + w(), y + h());
        Theme.header(g, x, y, x + w(), "Technology");
        Nation n = ClientState.myNation();
        WorldSnapshot s = ClientState.snapshot;
        if (n == null) {
            g.drawCenteredString(font, Component.translatable("ui.octocraft.no_nation"), width / 2, y + 30, Theme.PAPER);
            for (var r : renderables) r.render(g, mx, my, pt);
            return;
        }
        String state = !s.techOn ? "The tech tree is off in this world: research rests"
                : String.format(Locale.ROOT, "%d   ·   %.1f points a day   ·   %d at a time", year(), n.researchPerDay, TechService.slots(s, n))
                + (s.techAge.isEmpty() ? "" : "   ·   held at " + Tech.Age.valueOf(s.techAge).title);
        g.drawString(font, state, gx0(), y + 22, Theme.KHAKI, false);
        StringBuilder q = new StringBuilder();
        for (String id : n.researching) if (TechTree.get(id) != null) q.append(q.isEmpty() ? "Researching: " : ", then ").append(TechTree.get(id).title);
        Theme.line(g, font, q.isEmpty() ? s.techOn ? "Nothing is being researched: click a technology" : "Everything learned is kept for when it comes back on" : q.toString(), gx1() - gx0(), gx0(), y + 34, q.isEmpty() && s.techOn ? Theme.AMBER : Theme.PAPER, false);

        Tech over = pointed(mx, my);
        g.enableScissor(gx0(), gy0(), gx1(), gy1());
        java.util.Set<Tech> way = new java.util.HashSet<>();
        way(over != null ? over : picked, way);
        for (int i = 0; i < years.size(); i++)                          // a fence between two ages
            if (i > 0 && ages.get(i) != ages.get(i - 1)) g.vLine(gx0() + i * STEP - GAP / 2 - (int) sx, gy0() - 1, gy1(), 0x50C8A45A);
        for (int pass = 0; pass < 2; pass++)                            // the ones on the way to it last, so they lie on top
            for (var e : at.entrySet())
                for (String need : e.getKey().needs) {
                    Tech from = TechTree.get(need);
                    boolean on = way.contains(e.getKey()) && way.contains(from);
                    if (at.containsKey(from) && on == (pass == 1)) link(g, at.get(from), e.getValue(), on ? Theme.BRASS : TechService.knows(s, n, from) ? KNOWN : CHAIN);
                }
        for (var e : at.entrySet()) node(g, s, n, e.getKey(), nx(e.getValue()), ny(e.getValue()), e.getKey() == over, way.contains(e.getKey()));
        g.disableScissor();
        g.enableScissor(gx0(), y0() + 46, gx1(), gy0());
        for (int i = 0; i < years.size(); i++) {
            boolean first = i == 0 || ages.get(i) != ages.get(i - 1);
            if (!first) continue;
            int end = i;
            while (end + 1 < years.size() && ages.get(end + 1) == ages.get(i)) end++;
            int a = gx0() + i * STEP - (int) sx, b = gx0() + end * STEP + NW - (int) sx;
            String name = ages.get(i).title + ", to " + ages.get(i).until;
            int tx = Math.min(Math.max(a, gx0()), b - font.width(name));          // it stays in sight while its age is
            g.drawString(font, name, tx, y0() + 50, ages.get(i) == Tech.Age.of(year()) ? Theme.BRASS : Theme.DIM, false);
            g.hLine(a, b - 1, y0() + 60, 0x80C8A45A);
        }
        g.disableScissor();
        if (sx > 0) g.drawString(font, "\u00AB", gx0() - 7, (gy0() + gy1()) / 2, Theme.BRASS, false);
        if (sx < (years.size() - 1) * STEP + NW - (gx1() - gx0())) g.drawString(font, "\u00BB", gx1() + 1, (gy0() + gy1()) / 2, Theme.BRASS, false);
        Tech shown = over != null ? over : picked;
        research.visible = picked != null && shown == picked && s.techOn && !picked.coming && !TechService.knows(s, n, picked) && ClientState.may(Council.Power.LAWS);
        if (picked != null) research.setMessage(Component.literal(n.researching.contains(picked.id) ? "Take off the list" : "Research"));
        if (shown != null) info(g, s, n, shown);
        for (var r : renderables) r.render(g, mx, my, pt);
    }

    /** from one to the next: out to the gap, along between two rows if it has further to go, and in from the gap before it */
    private void link(GuiGraphics g, int[] a, int[] b, int c) {
        int ax = nx(a) + NW, ay = ny(a) + NH / 2, bx = nx(b) - 1, by = ny(b) + NH / 2, m1 = ax + 6 + a[1] * 4 % (GAP - 12);
        if (b[0] - a[0] <= 1) {
            g.hLine(ax, m1, ay, c);
            g.vLine(m1, Math.min(ay, by) - 1, Math.max(ay, by) + 1, c);
            g.hLine(m1, bx, by, c);
            return;
        }
        int m2 = bx - 5 - a[1] * 3 % 12, between = ny(b) - 3 - a[1] * 2 % 8;
        g.hLine(ax, m1, ay, c);
        g.vLine(m1, Math.min(ay, between) - 1, Math.max(ay, between) + 1, c);
        g.hLine(m1, m2, between, c);
        g.vLine(m2, between - 1, by + 1, c);
        g.hLine(m2, bx, by, c);
    }

    /** the one under the pointer, or the picked one: what it is and gives on the left, what it needs and costs on the right */
    private void info(GuiGraphics g, WorldSnapshot s, Nation n, Tech t) {
        int x = gx0(), y = gy1() + 6, x1 = gx1(), half = x + (x1 - x) * 3 / 5;
        g.fill(x, y, x1, y + INFO - 4, Theme.PANEL_DEEP);
        g.renderOutline(x, y, x1 - x, INFO - 4, Theme.EDGE);
        g.renderItem(icon(t), x + 6, y + 5);
        g.drawString(font, t.title + ", " + t.year, x + 28, y + 5, Theme.BRASS, false);
        int k = 0;
        for (var line : font.split(Component.literal(t.what), half - x - 34)) if (k < 2) g.drawString(font, line, x + 28, y + 16 + 10 * k++, Theme.KHAKI, false);
        List<Component> left = new ArrayList<>(), right = new ArrayList<>();
        details(s, n, t, left, right);
        column(g, left, x + 6, y + 20 + 10 * k, half - x - 12, k > 1 ? 3 : 4);
        column(g, right, half + 4, y + 5, x1 - half - 8, 5);
    }

    private void column(GuiGraphics g, List<Component> l, int x, int y, int w, int max) {
        int i = 0;
        for (Component c : l)
            for (var line : font.split(c, w)) {
                if (i >= max) return;
                g.drawString(font, line, x, y + 11 * i++, Theme.PAPER, false);
            }
    }

    private void node(GuiGraphics g, WorldSnapshot s, Nation n, Tech t, int x, int y, boolean over, boolean way) {
        boolean known = TechService.knows(s, n, t);
        int place = n.researching.indexOf(t.id);
        String why = TechService.blocker(s, n, t);
        g.fill(x, y, x + NW, y + NH, known ? 0xFF2F3A22 : place >= 0 ? 0xFF4A3A1C : over ? Theme.PANEL_LIGHT : Theme.PANEL_DEEP);
        g.renderOutline(x, y, NW, NH, way && !known || t == picked ? Theme.BRASS : known ? KNOWN : place >= 0 ? Theme.BRASS : why == null ? Theme.EDGE : CHAIN);
        g.renderItem(icon(t), x + 4, y + 6);
        Theme.line(g, font, t.title, NW - 27, x + 24, y + 4, known || why == null || place >= 0 ? Theme.PAPER : Theme.DIM, false);
        String line = t.year + "  " + (known ? "known" : t.coming ? "coming" : place >= 0 ? "no. " + (place + 1) : (int) Math.ceil(TechService.cost(s, n, t, year())) + " points");
        g.drawString(font, line, x + 24, y + 15, known ? 0xFF9CC070 : Theme.DIM, false);
        double have = n.research.getOrDefault(t.id, 0.0);
        if (!known && have > 0) {
            int k = (int) Math.min(NW - 28, (NW - 28) * have / TechService.cost(s, n, t, year()));
            g.fill(x + 24, y + NH - 4, x + NW - 4, y + NH - 2, 0xFF1A130C);
            g.fill(x + 24, y + NH - 4, x + 24 + k, y + NH - 2, Theme.BRASS);
        }
    }

    private void details(WorldSnapshot s, Nation n, Tech t, List<Component> o, List<Component> r) {
        List<String> allows = new ArrayList<>();
        for (String k : t.gives) { String name = given(k); if (name != null && !allows.contains(name)) allows.add(name); }
        if (!allows.isEmpty()) o.add(Component.literal("Allows: " + String.join(", ", allows)).withStyle(ChatFormatting.GREEN));
        for (Map.Entry<Mod, Double> e : t.mods.entrySet()) o.add(e.getKey().describe(e.getValue()));
        if (TechService.knows(s, n, t)) r.add(Component.literal("Known").withStyle(ChatFormatting.GREEN));
        else if (t.coming) r.add(Component.literal("Comes in a later update").withStyle(ChatFormatting.GRAY));
        else {
            double cost = TechService.cost(s, n, t, year()), have = n.research.getOrDefault(t.id, 0.0);
            r.add(Component.literal(String.format(Locale.ROOT, "%d of %d points", (int) have, (int) Math.ceil(cost))
                    + (n.researchPerDay > 0 ? String.format(Locale.ROOT, ", %.1f days", (cost - have) / n.researchPerDay) : "")).withStyle(ChatFormatting.YELLOW));
            if (t.year > year()) r.add(Component.literal("Ahead of its time: " + (t.year - year()) * 15 + "% dearer").withStyle(ChatFormatting.RED));
            int ab = TechService.abroad(s, n, t);
            if (ab > 0) r.add(Component.literal("Known to friends abroad: " + ab * 10 + "% cheaper").withStyle(ChatFormatting.GREEN));
        }
        for (String need : t.needs) {
            Tech q = TechTree.get(need);
            r.add(Component.literal("Needs " + q.title + (q.branch == t.branch ? "" : " (" + q.branch.title + ")"))
                    .withStyle(TechService.knows(s, n, q) ? ChatFormatting.GREEN : ChatFormatting.RED));
        }
    }

    private static final Map<String, net.minecraft.world.item.ItemStack> ICONS = new HashMap<>();

    private static net.minecraft.world.item.ItemStack icon(Tech t) {
        return ICONS.computeIfAbsent(t.id, k -> {
            String name = PICTURES.getOrDefault(k, "minecraft:paper");
            return new net.minecraft.world.item.ItemStack(net.minecraft.core.registries.BuiltInRegistries.ITEM.get(
                    net.minecraft.resources.ResourceLocation.parse(name.contains(":") ? name : "octocraft:" + name)));
        });
    }

    /** the item that stands for each technology (no name before it: one of ours) */
    private static final Map<String, String> PICTURES = new HashMap<>();
    static {
        String[] p = ("""
                workshops=minecraft:crafting_table factory_steam=steam_engine sewing_machine=cloth interchangeable_parts=gun_parts
                bessemer=steel_ingot open_hearth=minecraft:blast_furnace power_station=minecraft:lightning_rod
                electric_smelting=aluminium_ingot electric_motors=minecraft:redstone_block tool_steel=tool_steel
                assembly_line=minecraft:crafter pick_and_shovel=minecraft:iron_pickaxe mine_pumps=minecraft:bucket
                rock_drill=minecraft:diamond_pickaxe dynamite=minecraft:tnt oil_wells=crude_oil nickel_steel=nickel_steel
                petrol_refining=petrol oil_cracking=minecraft:brewing_stand crop_rotation=minecraft:wheat
                steel_plough=minecraft:iron_hoe superphosphate=minecraft:bone_meal tinned_food=salted_provisions
                barbed_wire_fencing=minecraft:oak_fence refrigeration=minecraft:ice tractor=minecraft:hay_block
                synthetic_fertiliser=fertiliser cart_roads=minecraft:saddle macadam=minecraft:gravel railways=rails
                steam_shipping=steam_clipper supply_corps=supply_crate steel_rails=minecraft:rail air_brakes=minecraft:minecart
                cargo_cranes=minecraft:chain petrol_engine=petrol_engine lorry=lorry tarmac=minecraft:cyan_terracotta
                motor_pool=gun_parts oil_fired_ships=crude_oil heavy_lorry=heavy_lorry timber_and_brick=minecraft:bricks
                gas_lighting=minecraft:lantern sewers=minecraft:cauldron iron_frames=minecraft:iron_bars
                reinforced_concrete=minecraft:light_gray_concrete steel_frames=minecraft:iron_block
                electric_trams=minecraft:powered_rail building_machinery=minecraft:piston village_schools=minecraft:bell
                telegraph=radio_set nursing=medical_supplies university=minecraft:bookshelf banking=coin antiseptics=spirits
                compulsory_schooling=minecraft:writable_book telephone=minecraft:note_block social_insurance=minecraft:emerald
                vaccination=minecraft:glass_bottle laboratory=glassware wireless=minecraft:jukebox smoothbore=musket rifle_musket=rifle
                sharpshooters=minecraft:spyglass gatling=small_arms_ammo breech_loader=shell_casings magazine_rifle=magazine_rifle
                machine_gun=small_arms_ammo general_staff=minecraft:filled_map front_lines=minecraft:red_banner permanent_divisions=minecraft:white_banner
                grenades=explosives trench_mortar=artillery_shells storm_troops=minecraft:iron_helmet bronze_cannon=cannon
                earthworks=minecraft:iron_shovel rifled_guns=gun_barrel steel_guns=field_gun field_entrenchments=minecraft:coarse_dirt
                barbed_wire=minecraft:cobweb ring_forts=minecraft:stone_bricks quick_firing=field_gun heavy_howitzer=artillery_shells
                trench_systems=minecraft:spruce_trapdoor siege_howitzer=siege_howitzer anti_aircraft=anti_aircraft_gun
                deep_defence=minecraft:cracked_stone_bricks long_range_gun=long_range_gun sail_navy=man_of_war steam_corvette=steam_engine
                ironclad=ironclad monitor=monitor steel_steamer=steam_clipper torpedo_cruiser=explosives battleship=armour_plate
                sea_mines=minecraft:heart_of_the_sea submarine=minecraft:nautilus_shell dreadnought=ap_shells destroyer=gun_barrel
                troopship=supply_crate balloon=observation_balloon aeroplane=aeroplane armoured_car=armoured_car
                fighter=fighter_plane bomber=bomber_plane tank=tank light_tank=light_tank line_uniform=uniform homespun=cotton
                field_tunic=minecraft:red_wool ready_made=fine_cloth department_stores=minecraft:leather_boots
                crown_and_parliament=minecraft:golden_helmet liberalism=minecraft:feather republicanism=minecraft:writable_book federalism=minecraft:map socialism=minecraft:bread nationalism=minecraft:blue_banner
                communism=minecraft:red_banner anarchism=minecraft:black_banner universal_suffrage=minecraft:paper social_democracy=minecraft:poppy
                corporatism=minecraft:smithing_table syndicalism=minecraft:anvil technocracy=minecraft:comparator fascism=minecraft:iron_sword
                bolshevism=minecraft:red_dye khaki=minecraft:brown_wool modern_dress=minecraft:black_wool trench_dress=minecraft:iron_helmet
                """).split("\\s+");
        for (String e : p) { int i = e.indexOf('='); if (i > 0) PICTURES.put(e.substring(0, i), e.substring(i + 1)); }
    }

    private static String given(String key) {
        String id = key.substring(key.indexOf(':') + 1);
        if (key.equals("order:divisions")) return "Twenty formations under one general, and a ready design";
        if (key.equals("order:front_lines")) return "Front and objective lines on the map";
        if (key.startsWith("unit:")) { var u = dev.octocraft.war.UnitType.get(id); return u == null ? null : u.name(); }
        if (key.startsWith("road:")) { var r = dev.octocraft.town.Defs.ROADS.client().get(id); return r == null ? null : r.name(); }
        if (key.startsWith("law:")) {
            String name = Component.translatable("law.octocraft." + id).getString();
            return dev.octocraft.world.law.Laws.GOVERNMENT.level(id) != null ? "the government " + name : "the law " + name;
        }
        if (key.startsWith("machine:")) return null;
        if (key.startsWith("carrier:")) return null;                         // the recipe's line says it
        if (key.startsWith("look:")) return id.startsWith("soldier") ? "new uniforms" : "new clothes for the people";
        for (var e : dev.octocraft.town.BuildingTypes.client().values()) {
            if (key.startsWith("building:")) { if (e.id().getPath().equals(id)) return e.type().name(); continue; }
            var p = e.type().production().orElse(null);
            if (p != null && p.selectable() && p.recipe(id) != null) return p.recipe(id).label();
        }
        return null;
    }
}
