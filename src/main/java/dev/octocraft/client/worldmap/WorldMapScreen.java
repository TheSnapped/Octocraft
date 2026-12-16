package dev.octocraft.client.worldmap;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import dev.octocraft.client.ClientState;
import dev.octocraft.client.ClientTowns;
import dev.octocraft.client.DiplomacyScreen;
import dev.octocraft.client.Lasso;
import dev.octocraft.client.LawScreen;
import dev.octocraft.client.MapMode;
import dev.octocraft.client.MapOverlayRenderer;
import dev.octocraft.client.StrategicMapScreen;
import dev.octocraft.client.StrategicUi;
import dev.octocraft.client.TownsScreen;
import dev.octocraft.network.OctoNetwork;
import dev.octocraft.town.Defs;
import dev.octocraft.town.PlacedRoad;
import dev.octocraft.world.Nation;
import dev.octocraft.war.Trench;
import dev.octocraft.world.Route;
import dev.octocraft.world.RouteService;
import dev.octocraft.world.Relation;
import dev.octocraft.world.SettlerConvoy;
import dev.octocraft.world.TownRecord;
import dev.octocraft.world.WorldSnapshot;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ChunkPos;
import org.joml.Matrix4f;
import org.lwjgl.glfw.GLFW;

/**
 * The whole world at once, Dynmap style: zoom from the planet down to single blocks over a tiled base map, with
 * nation territory, names, towns, settler convoys and friendly players on top. Click a nation to select it.
 */
public class WorldMapScreen extends Screen implements StrategicUi {
    private static final int GOLD = dev.octocraft.client.Theme.BRASS, TEXT = dev.octocraft.client.Theme.KHAKI, DIM = dev.octocraft.client.Theme.DIM, OCEAN = 0xFF1C2448;
    private static final double MIN_BPP = 0.25, MAX_BPP = 96;   // blocks per GUI pixel

    // view survives closing and reopening
    private static double centreX = Double.NaN, centreZ, bpp = 24;

    private final dev.octocraft.client.army.ArmyMapUi.View view = new dev.octocraft.client.army.ArmyMapUi.View() {
        @Override public float[] screen(double x, double z) { return new float[] {sx(x), sy(z)}; }

        @Override public double[] world(double mx, double my) { return new double[] {toX(mx), toZ(my)}; }

        @Override public float scale() { return (float) Mth.clamp(1.15 - Math.log10(Math.max(1, bpp)) * 0.3, 0.6, 1.1); }

        @Override public boolean plainDragSelects() { return false; }
    };
    /** overlay of the strategic resource deposits (coal, oil, bauxite, rubber) */
    private static boolean showResources;

    /** the dev tests switch the resources overlay */
    public static void showResources(boolean on) { showResources = on; }
    /** the roads & rail tool: the line being drawn (packed x/z waypoints), its road type and width */
    private static boolean roadTool;
    @Nullable private static String roadType;
    private static int roadWidth = 3;
    private static final List<Long> roadPts = new ArrayList<>();
    private int roadBarEnd, widthLabelX = -1;
    @Nullable private static UUID selected;
    /** C18: the own town whose stock panel stays up (clicked), and the one under the cursor this frame */
    @Nullable private static UUID pinnedTown;
    @Nullable private TownRecord hoverTown;

    private final Screen parent;
    private boolean dragged;
    private int seenVersion;

    /** the world map with the Roads & Rail tool already on (from the strategic map) */
    public static WorldMapScreen roads(Screen parent) {
        roadTool = true;
        return new WorldMapScreen(parent);
    }

    /** picking a settlement's site: who asked, the town they leave from, and where the answer goes (pickSite) */
    private record Pick(Screen back, @Nullable TownRecord from, java.util.function.BiConsumer<Integer, Integer> done) {}

    @Nullable private Pick pick;

    /** opens the map to choose a spot with a click ({@code back} comes up again with the answer, or unchanged on Esc) */
    public static void pickSite(Screen back, @Nullable TownRecord from, java.util.function.BiConsumer<Integer, Integer> done) {
        WorldMapScreen m = new WorldMapScreen(back);
        m.pick = new Pick(back, from, done);
        roadTool = false;
        roadPts.clear();
        Lasso.cancel();
        if (from != null) focus(from.centre().getX(), from.centre().getZ(), Math.max(2, Math.min(bpp, 8)));
        net.minecraft.client.Minecraft.getInstance().setScreen(m);
    }

    /** the spot at the mouse is the site (devtest too) */
    public void choose(double wx, double wz) {
        Pick p = pick;
        if (p == null) return;
        pick = null;
        p.done.accept(Mth.floor(wx), Mth.floor(wz));
        minecraft.setScreen(p.back);
    }

    /** the line from the town to the cursor, and whether a settlement may stand there as far as the map knows */
    private void drawPick(GuiGraphics g, int mouseX, int mouseY) {
        if (pick == null) return;
        String hint = "Click where the settlement should stand · Esc: back";
        int x0 = LP_X + LP_W + 8, x1 = width - dev.octocraft.client.army.ArmyMapUi.COLUMN_W - 10;       // between the side panels
        int w = Math.min(font.width(hint), x1 - x0 - 10), cx = Math.max(x0 + w / 2 + 5, Math.min(width / 2, x1 - w / 2 - 5));
        g.fill(cx - w / 2 - 5, 30, cx + w / 2 + 5, 44, 0xE0201810);
        dev.octocraft.client.Theme.line(g, font, hint, w, cx - w / 2, 33, GOLD, true);
        if (overPanels(mouseX, mouseY)) return;
        double wx = toX(mouseX), wz = toZ(mouseY);
        Nation mine = ClientState.myNation(), owner = ClientState.snapshot.owner(ChunkPos.asLong(Mth.floor(wx) >> 4, Mth.floor(wz) >> 4));
        boolean foreign = owner != null && (mine == null || !owner.id.equals(mine.id));
        int col = foreign ? 0xFFE04030 : 0xFF9FE09F;
        String label = foreign ? owner.name + "'s land" : "";
        if (pick.from != null) {
            double tx = pick.from.centre().getX(), tz = pick.from.centre().getZ();
            line(g, sx(tx), sy(tz), mouseX, mouseY, 2, col, true);
            if (!foreign) label = String.format("%,d blocks from %s", Math.round(Math.hypot(wx - tx, wz - tz)), pick.from.name());
        }
        g.renderOutline(mouseX - 4, mouseY - 4, 9, 9, col);
        if (!label.isEmpty()) g.drawString(font, label, mouseX + 8, mouseY + 6, col, true);
    }

    /** centre the map on a point at a scale (blocks a pixel), for tests and jumps */
    /** devtest: the road tool on, set to {@code type}, with these points clicked */
    public static void devTool(String type, long... pts) {
        roadTool = !type.isEmpty();
        roadType = type.isEmpty() ? null : type;
        roadPts.clear();
        for (long p : pts) roadPts.add(p);
    }

    public static void focus(double x, double z, double blocksPerPixel) {
        centreX = x;
        centreZ = z;
        bpp = blocksPerPixel;
    }

    public WorldMapScreen(Screen parent) {
        super(Component.translatable("ui.octocraft.worldmap"));
        this.parent = parent;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    protected void init() {
        MapTiles.init();
        seenVersion = ClientState.version;
        if (Double.isNaN(centreX) && minecraft.player != null) {
            centreX = minecraft.player.getX();
            centreZ = minecraft.player.getZ();
        }
        // map modes, Me and Resources share the room left of the nation buttons (narrow at big GUI scales)
        int rightStart = ClientState.myNation() != null ? width - 156 - 122 : width;       // Technology and Army stand before the three on the right
        int bw = Math.max(32, Math.min(80, (rightStart - 6 - 6 - 4 * 4) / 5));
        int bx = 6;
        for (MapMode m : new MapMode[] {MapMode.POLITICAL, MapMode.DIPLOMACY, MapMode.TERRAIN}) {
            Component label = m == mode() ? Component.literal("» ").append(m.title()) : m.title();
            addRenderableWidget(dev.octocraft.client.Theme.button(label, b -> { StrategicMapScreen.mode = m; rebuildWidgets(); }).bounds(bx, 6, bw, 18)
                    .tooltip(net.minecraft.client.gui.components.Tooltip.create(m.description())).build());
            bx += bw + 4;
        }
        bx -= 8;
        addRenderableWidget(dev.octocraft.client.Theme.button(Component.translatable("ui.octocraft.worldmap.me"), b -> {
            centreX = minecraft.player.getX();
            centreZ = minecraft.player.getZ();
        }).bounds(bx + 8, 6, bw, 18).tooltip(net.minecraft.client.gui.components.Tooltip.create(Component.literal("Centre the map on where you stand"))).build());
        Component res = Component.translatable("ui.octocraft.worldmap.resources");
        addRenderableWidget(dev.octocraft.client.Theme.button(showResources ? Component.literal("» ").append(res) : res, b -> {
            showResources = !showResources;
            rebuildWidgets();
        }).bounds(bx + 12 + bw, 6, bw, 18).tooltip(net.minecraft.client.gui.components.Tooltip.create(Component.literal("Show where coal, iron and the other resources lie"))).build());

        boolean typing = resourceSearch != null && resourceSearch.isFocused();
        resourceSearch = null;
        if (showResources) {
            int[] b = ResourcePanel.searchBox(LP_X, resourceTop(), LP_W);
            resourceSearch = new net.minecraft.client.gui.components.EditBox(font, b[0], b[1], b[2], b[3], Component.literal("Search resources"));
            resourceSearch.setHint(Component.literal("Search…").withStyle(net.minecraft.ChatFormatting.DARK_GRAY));
            resourceSearch.setValue(ResourcePanel.search);
            resourceSearch.setResponder(v -> ResourcePanel.search = v);
            addRenderableWidget(resourceSearch);
            if (typing) setFocused(resourceSearch);
        }

        Nation mine = ClientState.myNation();
        WorldSnapshot snap = ClientState.snapshot;
        // left: my nation, territory tools (leaders), faction
        int lx = LP_X + 4, lw = LP_W - 8, half = (lw - 2) / 2;
        if (mine == null) {
            addRenderableWidget(dev.octocraft.client.Theme.button(Component.translatable("ui.octocraft.found_nation"),
                    b -> minecraft.setScreen(new dev.octocraft.client.NationCreateScreen(this))).bounds(lx, LP_Y + 30, lw, 18).build());
        } else if (ClientState.may(dev.octocraft.world.Council.Power.TOWNS)) {
            for (StrategicMapScreen.Tool t : StrategicMapScreen.Tool.values()) {
                Component label = Component.translatable("ui.octocraft.tool." + t.name().toLowerCase());
                if (t == StrategicMapScreen.tool) label = Component.literal("» ").append(label);
                addRenderableWidget(dev.octocraft.client.Theme.button(label, b -> { StrategicMapScreen.tool = t; Lasso.cancel(); rebuildWidgets(); })
                        .bounds(lx + (t.ordinal() % 2) * (half + 2), LP_Y + 48 + (t.ordinal() / 2) * 20, half, 18)
                        .tooltip(net.minecraft.client.gui.components.Tooltip.create(StrategicMapScreen.toolTip(t))).build());
            }
            var myF = snap.factionOf(mine.id);
            if (myF == null) {
                addRenderableWidget(dev.octocraft.client.Theme.button(Component.translatable("ui.octocraft.found_faction"), b -> minecraft.setScreen(
                        new dev.octocraft.client.NamePromptScreen(this, Component.translatable("ui.octocraft.found_faction"),
                                Component.translatable("ui.octocraft.faction_name_hint"),
                                name -> faction(dev.octocraft.world.FactionService.Action.CREATE, name)))).bounds(lx, LP_Y + 102, lw, 18).build());
            } else {
                addRenderableWidget(dev.octocraft.client.Theme.button(Component.translatable("ui.octocraft.leave_faction"),
                        b -> faction(dev.octocraft.world.FactionService.Action.LEAVE, "")).bounds(lx, LP_Y + 102, lw, 18).build());
            }
        }

        // right: quick diplomacy with the selected nation (leaders)
        Nation sel = selected == null ? null : snap.nations.get(selected);
        if (sel != null && mine != null && ClientState.may(dev.octocraft.world.Council.Power.TOWNS) && !sel.id.equals(mine.id)) {
            int dx = width - 156, dy = 30 + 68;
            Relation r = snap.relation(mine.id, sel.id);
            var myF = snap.factionOf(mine.id);
            var selF = snap.factionOf(sel.id);
            boolean mates = myF != null && myF == selF;
            if (r == Relation.WAR) dy = diplo(dx, dy, "make_peace", dev.octocraft.world.TerritoryService.DiploAction.MAKE_PEACE, sel.id);
            else if (!mates) dy = diplo(dx, dy, "declare_war", dev.octocraft.world.TerritoryService.DiploAction.DECLARE_WAR, sel.id);
            if (r == Relation.ALLIANCE && !mates) dy = diplo(dx, dy, "break_alliance", dev.octocraft.world.TerritoryService.DiploAction.BREAK_ALLIANCE, sel.id);
            else if (r == Relation.NEUTRAL)
                dy = diplo(dx, dy, sel.allianceOffers.contains(mine.id) ? "accept_alliance" : "offer_alliance",
                        dev.octocraft.world.TerritoryService.DiploAction.OFFER_ALLIANCE, sel.id);
            if (myF != null && myF.leader.equals(mine.id) && selF == null && r == Relation.ALLIANCE && !myF.invites.contains(sel.id)) {
                addRenderableWidget(dev.octocraft.client.Theme.button(Component.translatable("ui.octocraft.invite_faction"),
                        b -> faction(dev.octocraft.world.FactionService.Action.INVITE, sel.id + "|0")).bounds(dx, dy, 150, 18).build());
            } else if (myF == null && selF != null && selF.invites.contains(mine.id)) {
                addRenderableWidget(dev.octocraft.client.Theme.button(Component.translatable("ui.octocraft.join_faction", selF.name),
                        b -> faction(dev.octocraft.world.FactionService.Action.JOIN, selF.id.toString())).bounds(dx, dy, 150, 18).build());
            }
        }

        if (mine != null) roadButtons();

        int rx = width - 156;
        if (mine != null) {
            if (dev.octocraft.client.TechScreen.offered()) addRenderableWidget(dev.octocraft.client.Theme.button(Component.literal("Technology"), b -> minecraft.setScreen(new dev.octocraft.client.TechScreen(this)))
                    .bounds(rx - 120, 6, 68, 18).tooltip(net.minecraft.client.gui.components.Tooltip.create(Component.literal("What your nation knows, and what its schools work on"))).build());
            addRenderableWidget(dev.octocraft.client.Theme.button(Component.literal("Army"), b -> minecraft.setScreen(new dev.octocraft.client.ArmyScreen(this)))
                    .bounds(rx - 50, 6, 48, 18).tooltip(net.minecraft.client.gui.components.Tooltip.create(Component.literal("Army: divisions, generals, raising troops"))).build());
            addRenderableWidget(dev.octocraft.client.Theme.button(Component.translatable("ui.octocraft.laws"), b -> minecraft.setScreen(new LawScreen(this)))
                    .bounds(rx, 6, 48, 18).tooltip(net.minecraft.client.gui.components.Tooltip.create(Component.literal("Laws, the treasury and political power"))).build());
            addRenderableWidget(dev.octocraft.client.Theme.button(Component.translatable("ui.octocraft.towns"), b -> minecraft.setScreen(new TownsScreen(this)))
                    .bounds(rx + 50, 6, 48, 18).tooltip(net.minecraft.client.gui.components.Tooltip.create(Component.literal("Your towns: the capital, settlers, disbanding"))).build());
            addRenderableWidget(dev.octocraft.client.Theme.button(Component.translatable("ui.octocraft.diplomacy"),
                    b -> minecraft.setScreen(new DiplomacyScreen(this, selected))).bounds(rx + 100, 6, 50, 18).tooltip(net.minecraft.client.gui.components.Tooltip.create(Component.literal("Diplomacy with the selected nation (or any other): agreements and offers"))).build());
        }
    }

    private static final int LP_X = 6, LP_Y = 30, LP_W = 150, LP_H = 124;

    // ---- roads & rail tool ---------------------------------------------------------------------------
    private static List<Map.Entry<String, Defs.Road>> roadTypes() {
        List<Map.Entry<String, Defs.Road>> out = new ArrayList<>(Defs.ROADS.client().entrySet());
        out.sort(java.util.Comparator.comparingInt(e -> e.getValue().order()));
        return out;
    }

    private int barY() { return height - 14 - 22; }

    /** bottom-left: the tool toggle and, while it's on, road type, width, undo and build */
    private void roadButtons() {
        int by = barY();
        Component label = Component.translatable("ui.octocraft.worldmap.roads");
        addRenderableWidget(dev.octocraft.client.Theme.button(roadTool ? Component.literal("» ").append(label) : label, b -> {
            roadTool = !roadTool;
            roadPts.clear();
            Lasso.cancel();
            rebuildWidgets();
        }).bounds(6, by, 96, 18).build());
        roadBarEnd = 104;
        widthLabelX = -1;
        if (!roadTool) {
            addRenderableWidget(dev.octocraft.client.Theme.button(Component.translatable("ui.octocraft.logistics"),
                    b -> minecraft.setScreen(new dev.octocraft.client.LogisticsScreen(this))).bounds(106, by, 80, 18).build());
            if (dev.octocraft.client.ClientState.myNation() != null) addRenderableWidget(dev.octocraft.client.Theme.button(Component.literal("Market"),
                    b -> minecraft.setScreen(new dev.octocraft.client.MarketScreen(this))).bounds(190, by, 54, 18)
                    .tooltip(net.minecraft.client.gui.components.Tooltip.create(Component.literal("Buying and selling goods, the town counter, bonds, overtime and festivals"))).build());
            roadBarEnd = 246;
            return;
        }
        var types = roadTypes();
        if (types.isEmpty()) return;
        Trench.Kind trench = trenchKind();
        if (trench == null && (roadType == null || !Defs.ROADS.client().containsKey(roadType))) roadType = types.get(0).getKey();
        Defs.Road road = Defs.ROADS.client().get(roadType);
        int x = 106;
        List<dev.octocraft.client.ui.Choice<String>> kinds = new ArrayList<>();
        for (var e : types) {
            Defs.Road r = e.getValue();
            kinds.add(new dev.octocraft.client.ui.Choice<>(e.getKey(), r.name(), true, r.name() + ": "
                    + (r.width().isPresent() ? r.width().get() + " blocks wide" : PlacedRoad.MIN_WIDTH + "-" + PlacedRoad.MAX_WIDTH + " blocks wide (- and +)")
                    + ", from " + r.minTier().displayName().toLowerCase(java.util.Locale.ROOT) + " level"));
        }
        for (Trench.Kind k : Trench.Kind.values()) {
            String no = dev.octocraft.world.tech.TechService.refusal(ClientState.snapshot, ClientState.myNation(), k.tech, k.title);
            if (no == null || ClientState.snapshot.techOn) kinds.add(new dev.octocraft.client.ui.Choice<>(k.id(), k.title, no == null,
                    no != null ? no : k.title + ": click along the line, the enemy on its left (the toothed side). Soldiers standing on it dig it." + (k.system() ? " Two more lines, ways between them and dugouts are laid out behind it." : "") + (k.wire() ? " Takes barbed wire" + (k.system() ? ", planks" : "") + (k == Trench.Kind.DEEP ? ", stone and steel." : ".") : "")));
        }
        var kind = new dev.octocraft.client.ui.Dropdown<>(x, by, 100, 18, "", kinds, roadType, k -> { roadType = k; rebuildWidgets(); });
        kind.setTooltip(net.minecraft.client.gui.components.Tooltip.create(Component.literal("The kind of road, railway or trench to lay")));
        addRenderableWidget(kind);
        x += 104;
        if (trench == null && road.width().isEmpty()) {
            addRenderableWidget(dev.octocraft.client.Theme.button(Component.literal("-"), b -> roadWidth = Math.max(PlacedRoad.MIN_WIDTH, roadWidth - 1))
                    .bounds(x, by, 14, 18).build());
            widthLabelX = x + 16;
            addRenderableWidget(dev.octocraft.client.Theme.button(Component.literal("+"), b -> roadWidth = Math.min(PlacedRoad.MAX_WIDTH, roadWidth + 1))
                    .bounds(x + 54, by, 14, 18).build());
            x += 72;
        }
        addRenderableWidget(dev.octocraft.client.Theme.button(Component.translatable("ui.octocraft.worldmap.roads.undo"), b -> {
            if (!roadPts.isEmpty()) roadPts.remove(roadPts.size() - 1);
        }).bounds(x, by, 40, 18).build());
        x += 44;
        Button build = dev.octocraft.client.Theme.button(Component.translatable("ui.octocraft.worldmap.roads.build"), b -> {
            if (roadPts.size() < 2) return;
            net.neoforged.neoforge.network.PacketDistributor.sendToServer(new OctoNetwork.RouteRequest(
                    RouteService.Op.BUILD.ordinal(), roadType, roadWidth, new ArrayList<>(roadPts), 0));
            roadPts.clear();
        }).bounds(x, by, 48, 18).build();
        addRenderableWidget(build);
        roadBarEnd = x + 50;
    }

    /** a waypoint under the cursor, snapped to my towns, my lines' ends and points along my lines */
    private long snappedPoint(double mx, double my) {
        Nation mine = ClientState.myNation();
        double best = 8 * 8;
        long out = Route.pack(Mth.floor(toX(mx)), Mth.floor(toZ(my)));
        List<int[]> ends = new ArrayList<>();
        for (TownRecord t : ClientTowns.towns())
            if (mine != null && mine.id.equals(t.nation())) ends.add(new int[] {t.centre().getX(), t.centre().getZ()});
        for (Route r : ClientState.snapshot.routes) {
            if (mine == null || !r.nation().equals(mine.id)) continue;
            for (long p : r.points()) ends.add(new int[] {Route.x(p), Route.z(p)});
        }
        boolean digs = trenchKind() != null;
        if (digs && mine != null) {                                // trenches join on to trenches
            ends.clear();
            for (Trench t : ClientState.snapshot.trenches) if (t.nation.equals(mine.id)) for (long p : t.points) ends.add(new int[] {Route.x(p), Route.z(p)});
        }
        if (!roadPts.isEmpty()) ends.add(new int[] {Route.x(roadPts.get(0)), Route.z(roadPts.get(0))});
        for (int[] e : ends) {
            double d = sq(sx(e[0]) - mx) + sq(sy(e[1]) - my);
            if (d < best) {
                best = d;
                out = Route.pack(e[0], e[1]);
            }
        }
        if (best < 8 * 8) return out;
        best = 6 * 6;                                              // a junction partway along one of my lines
        if (digs) {
            for (Trench t : ClientState.snapshot.trenches) {
                if (mine == null || !t.nation.equals(mine.id)) continue;
                for (Trench.Stretch st : t.stretches) {
                    double f = st.along(toX(mx), toZ(my)), x = st.ax() + (st.bx() - st.ax()) * f, z = st.az() + (st.bz() - st.az()) * f;
                    double d = sq(sx(x) - mx) + sq(sy(z) - my);
                    if (d < best) { best = d; out = Route.pack(Mth.floor(x), Mth.floor(z)); }
                }
            }
            return out;
        }
        for (Route r : ClientState.snapshot.routes) {
            if (mine == null || !r.nation().equals(mine.id)) continue;
            for (Route.Stretch st : r.stretches()) {
                double ax = sx(st.ax), ay = sy(st.az), bx = sx(st.bx), by = sy(st.bz);
                double dx = bx - ax, dy = by - ay, l2 = dx * dx + dy * dy;
                double f = l2 == 0 ? 0 : Mth.clamp(((mx - ax) * dx + (my - ay) * dy) / l2, 0, 1);
                double d = sq(ax + f * dx - mx) + sq(ay + f * dy - my);
                if (d < best) {
                    best = d;
                    out = Route.pack((int) Math.round(st.ax + (st.bx - st.ax) * f), (int) Math.round(st.az + (st.bz - st.az) * f));
                }
            }
        }
        return out;
    }

    private static double sq(double v) { return v * v; }

    /** the trench the road tool is set to, or null: it lays a road */
    @Nullable
    private static Trench.Kind trenchKind() { return roadType == null ? null : Trench.Kind.byId(roadType); }

    private static final int TRENCH_COL = 0xFF6B4A2A;

    /** my nation's trench under the cursor (within 6 px), or null */
    @Nullable
    private Trench trenchUnder(double mx, double my) {
        Nation mine = ClientState.myNation();
        Trench found = null;
        double best = 6 * 6;
        for (Trench t : ClientState.snapshot.trenches) {
            if (mine == null || !t.nation.equals(mine.id)) continue;
            for (Trench.Stretch st : t.stretches) {
                double f = st.along(toX(mx), toZ(my)), d = sq(sx(st.ax() + (st.bx() - st.ax()) * f) - mx) + sq(sy(st.az() + (st.bz() - st.az()) * f) - my);
                if (d < best) { best = d; found = t; }
            }
        }
        return found;
    }

    /** a trench on the map: a brown line, teeth toward the enemy */
    /** its second and third lines, behind it */
    private void backLines(GuiGraphics g, Trench.Kind k, double ax, double az, double bx, double bz, int argb, boolean plan) {
        double len = Math.hypot(bx - ax, bz - az);
        if (!k.system() || len < 0.5 || 21 / bpp < 3) return;
        double rx = -(bz - az) / len, rz = (bx - ax) / len;
        for (int i = 1; i < 3; i++) line(g, sx(ax + rx * 21 * i), sy(az + rz * 21 * i), sx(bx + rx * 21 * i), sy(bz + rz * 21 * i), 1, argb, plan);
    }

    private void trenchLine(GuiGraphics g, double ax, double az, double bx, double bz, int argb, boolean plan) {
        double x0 = sx(ax), y0 = sy(az), x1 = sx(bx), y1 = sy(bz), len = Math.sqrt(sq(x1 - x0) + sq(y1 - y0));
        line(g, x0, y0, x1, y1, 2, argb, plan);
        if (len < 1) return;
        double ux = (x1 - x0) / len, uy = (y1 - y0) / len;
        int n = (int) (len / 7);
        if (n > 400) return;
        for (int i = 0; i <= n; i++) {
            double k = n == 0 ? len / 2 : (i + 0.5) * len / (n + 1), px = x0 + ux * k, py = y0 + uy * k;
            if (px < -8 || py < -8 || px > width + 8 || py > height + 8) continue;
            for (int q = 1; q <= 3; q++) g.fill((int) (px + uy * q), (int) (py - ux * q), (int) (px + uy * q) + 1, (int) (py - ux * q) + 1, argb);
        }
    }

    /** my trenches and my allies', dug and planned; other nations' where my soldiers can see them */
    private void drawTrenches(GuiGraphics g, int mouseX, int mouseY) {
        WorldSnapshot s = ClientState.snapshot;
        Nation mine = ClientState.myNation();
        for (Trench t : s.trenches) {
            boolean ours = mine != null && (t.nation.equals(mine.id) || s.relation(t.nation, mine.id) == Relation.ALLIANCE);
            Nation of = s.nations.get(t.nation);
            for (int i = 0; i < t.dug.length; i++) {
                Trench.Stretch st = t.stretches.get(i);
                if (!ours && (t.dug[i] < 1 || !seen(st))) continue;
                backLines(g, t.kind, st.ax(), st.az(), st.bx(), st.bz(), ours ? TRENCH_COL : 0xFF000000 | (of == null ? 0x803030 : of.colour), t.dug[i] < 1);
                trenchLine(g, st.ax(), st.az(), st.bx(), st.bz(), ours ? t.dug[i] >= 1 ? TRENCH_COL : 0xC0906A40 : 0xFF000000 | (of == null ? 0x803030 : of.colour), t.dug[i] < 1);
            }
        }
        if (roadTool && roadPts.isEmpty() && !overPanels(mouseX, mouseY)) {
            Trench t = trenchUnder(mouseX, mouseY);
            if (t != null) g.renderTooltip(font, Component.literal(t.kind.title + ", " + Math.round(t.length()) + " blocks, "
                    + (t.done() ? "dug" : Math.round(t.progress() * 100) + "% dug") + " · Shift-right-click: fill it in"), mouseX, mouseY);
        }
    }

    private static boolean seen(Trench.Stretch st) {
        Nation mine = ClientState.myNation();
        if (mine == null) return false;
        for (var u : dev.octocraft.client.army.ClientArmy.UNITS.values()) if (u.nation.equals(mine.id) && st.distance(u.x, u.z) < 300) return true;
        return mine.id.equals(ClientState.snapshot.claims.get(ChunkPos.asLong((int) Math.floor(st.ax()) >> 4, (int) Math.floor(st.az()) >> 4)));
    }

    /** true if a trench may not run straight from a to b: land of a nation that is neither friend nor enemy */
    private static boolean trenchBarred(long a, long b) {
        Nation mine = ClientState.myNation();
        int ax = Route.x(a), az = Route.z(a), bx = Route.x(b), bz = Route.z(b), n = (int) (Math.sqrt(sq(bx - ax) + sq(bz - az)) / 8) + 1;
        for (int i = 0; i <= n; i++) {
            UUID o = ClientState.snapshot.claims.get(ChunkPos.asLong((ax + (bx - ax) * i / n) >> 4, (az + (bz - az) * i / n) >> 4));
            if (o == null || mine != null && o.equals(mine.id)) continue;
            Relation r = mine == null ? Relation.NEUTRAL : ClientState.snapshot.relation(mine.id, o);
            if (r != Relation.WAR && r != Relation.ALLIANCE) return true;
        }
        return false;
    }

    /** my nation's line under the cursor (within 6 px), or null */
    @Nullable
    private Route routeAt(double mx, double my) {
        Nation mine = ClientState.myNation();
        Route found = null;
        double best = 6 * 6;
        for (Route r : ClientState.snapshot.routes) {
            if (mine == null || !r.nation().equals(mine.id) || routeAlpha(Defs.ROADS.client().get(r.type())) <= 12) continue;
            for (Route.Stretch st : r.stretches()) {
                double ax = sx(st.ax), ay = sy(st.az), bx = sx(st.bx), by = sy(st.bz);
                double dx = bx - ax, dy = by - ay, l2 = dx * dx + dy * dy;
                double f = l2 == 0 ? 0 : Mth.clamp(((mx - ax) * dx + (my - ay) * dy) / l2, 0, 1);
                double d = sq(ax + f * dx - mx) + sq(ay + f * dy - my);
                if (d < best) {
                    best = d;
                    found = r;
                }
            }
        }
        return found;
    }

    /** true if the straight line a-b passes through another nation's land (sampled every 8 blocks) */
    private static boolean crossesForeign(long a, long b) {
        Nation mine = ClientState.myNation();
        int ax = Route.x(a), az = Route.z(a), bx = Route.x(b), bz = Route.z(b);
        int n = (int) (Math.sqrt(sq(bx - ax) + sq(bz - az)) / 8) + 1;
        for (int i = 0; i <= n; i++) {
            int x = ax + (bx - ax) * i / n, z = az + (bz - az) * i / n;
            UUID owner = ClientState.snapshot.claims.get(ChunkPos.asLong(x >> 4, z >> 4));
            if (owner != null && (mine == null || !owner.equals(mine.id))) return true;
        }
        return false;
    }

    private static int roadColour(@Nullable Defs.Road road) {
        if (road == null) return 0xFF909090;
        if (road.track().isPresent()) return 0xFF262626;
        return 0xFF000000 | road.surface().defaultMapColor().col;
    }

    /** a line of {@code t}-pixel squares, clipped to the screen; dashed = 4 on, 4 off */
    private void line(GuiGraphics g, double x0, double y0, double x1, double y1, double t, int argb, boolean dashed) {
        double pad = t + 2, lo = 0, hi = 1, dx = x1 - x0, dy = y1 - y0;
        double[] p = {-dx, dx, -dy, dy}, q = {x0 + pad, width + pad - x0, y0 + pad, height + pad - y0};
        for (int i = 0; i < 4; i++) {                              // Liang-Barsky: keep only the part on screen
            if (p[i] == 0) {
                if (q[i] < 0) return;
                continue;
            }
            double r = q[i] / p[i];
            if (p[i] < 0) lo = Math.max(lo, r); else hi = Math.min(hi, r);
            if (lo > hi) return;
        }
        double sx0 = x0 + dx * lo, sy0 = y0 + dy * lo, len = Math.sqrt(dx * dx + dy * dy) * (hi - lo);
        int n = Math.max(1, (int) Math.ceil(len)), h = Math.max(1, (int) Math.round(t)), half = h / 2;
        double ux = dx * (hi - lo) / n, uy = dy * (hi - lo) / n;
        for (int k = 0; k <= n; k++) {
            if (dashed && (k / 4) % 2 == 1) continue;
            int px = (int) (sx0 + ux * k) - half, py = (int) (sy0 + uy * k) - half;
            g.fill(px, py, px + h, py + h, argb);
        }
    }

    /** how strongly a line is drawn at this zoom: like the towns' names, roads go first and railways later; all while laying one */
    private static int routeAlpha(@Nullable Defs.Road road) {
        return roadTool ? 255 : dev.octocraft.client.worldmap.WorldMapScreen.townNameAlpha(road != null && road.track().isPresent()
                ? dev.octocraft.world.SettlementTier.CITY : dev.octocraft.world.SettlementTier.TOWN, false, bpp);
    }

    private static int faded(int argb, int alpha) { return argb & 0xFFFFFF | (argb >>> 24) * alpha / 255 << 24; }

    /** every nation's finished lines; my own unfinished ones dashed; the line being drawn with its length and cost */
    private void drawRoutes(GuiGraphics g, int mouseX, int mouseY) {
        WorldSnapshot s = ClientState.snapshot;
        Nation mine = ClientState.myNation();
        for (Route r : s.routes) {
            boolean own = mine != null && r.nation().equals(mine.id);
            Defs.Road road = Defs.ROADS.client().get(r.type());
            int fade = routeAlpha(road);
            if (fade <= 12) continue;
            int col = faded(roadColour(road), fade);
            double t = Math.max(2, r.width() / bpp);
            boolean rail = road != null && road.track().isPresent();
            for (Route.Stretch st : r.stretches()) {
                if (!st.done && !own) continue;                    // plans are secret
                double ax = sx(st.ax), ay = sy(st.az), bx = sx(st.bx), by = sy(st.bz);
                if (st.done) {
                    line(g, ax, ay, bx, by, t + 2, faded(0x90000000, fade), false);
                    line(g, ax, ay, bx, by, t, col, false);
                    if (rail && t >= 3) line(g, ax, ay, bx, by, 1, faded(0xFFE8E8E8, fade), true);
                } else {
                    line(g, ax, ay, bx, by, Math.max(2, t), faded((col & 0x00FFFFFF) | 0xC0000000, fade), true);
                }
            }
        }
        // a fast-travel journey picked to be shown (travel screen's "Map"): trains gold, ships blue dashed
        for (var leg : dev.octocraft.client.ClientTravel.mapLegs()) {
            long[] pts = leg.pts();
            for (int i = 1; i < pts.length; i++) {
                double ax = sx(Route.x(pts[i - 1])), ay = sy(Route.z(pts[i - 1])), bx = sx(Route.x(pts[i])), by = sy(Route.z(pts[i]));
                line(g, ax, ay, bx, by, 5, 0xC0000000, false);
                line(g, ax, ay, bx, by, 3, leg.sea() ? 0xFF4A90E0 : GOLD, leg.sea());
            }
        }
        if (!roadTool || mine == null) return;
        Trench.Kind trench = trenchKind();
        Defs.Road road = roadType == null ? null : Defs.ROADS.client().get(roadType);
        if (road == null && trench == null) return;
        int col = trench != null ? TRENCH_COL : roadColour(road) | 0xFF000000;
        double t = trench != null ? 2 : Math.max(2, road.widthFor(roadWidth) / bpp);
        boolean cursorOn = !overPanels(mouseX, mouseY);
        List<Long> pts = new ArrayList<>(roadPts);
        long cursor = snappedPoint(mouseX, mouseY);
        if (cursorOn && !pts.isEmpty()) pts.add(cursor);
        double total = 0;
        boolean foreign = false;
        for (int i = 1; i < pts.size(); i++) {
            long a = pts.get(i - 1), b = pts.get(i);
            boolean bad = trench != null ? trenchBarred(a, b) : crossesForeign(a, b);
            foreign |= bad;
            total += Math.sqrt(sq(Route.x(b) - Route.x(a)) + sq(Route.z(b) - Route.z(a)));
            if (trench != null) { backLines(g, trench, Route.x(a), Route.z(a), Route.x(b), Route.z(b), bad ? 0xFFE04030 : col, i == pts.size() - 1 && cursorOn); trenchLine(g, Route.x(a), Route.z(a), Route.x(b), Route.z(b), bad ? 0xFFE04030 : col, i == pts.size() - 1 && cursorOn); continue; }
            line(g, sx(Route.x(a)), sy(Route.z(a)), sx(Route.x(b)), sy(Route.z(b)), t + 2, 0xC0000000, false);
            line(g, sx(Route.x(a)), sy(Route.z(a)), sx(Route.x(b)), sy(Route.z(b)), t, bad ? 0xFFE04030 : col, i == pts.size() - 1 && cursorOn);
        }
        for (long p : roadPts) {
            int px = (int) sx(Route.x(p)), py = (int) sy(Route.z(p));
            g.fill(px - 3, py - 3, px + 3, py + 3, 0xFF000000);
            g.fill(px - 2, py - 2, px + 2, py + 2, GOLD);
        }
        if (cursorOn) {
            int px = (int) sx(Route.x(cursor)), py = (int) sy(Route.z(cursor));
            g.renderOutline(px - 3, py - 3, 7, 7, 0xFFFFFFFF);
        }
        // readout above the tool bar
        int y = barY() - 12;
        g.fill(140, y - 2, width, y + 9, 0xC0140E0A);                        // over the map's own names, beside the left-hand panels
        dev.octocraft.client.Theme.line(g, font, Component.translatable("ui.octocraft.worldmap.roads.hint").getString(), width - 150, 144, y, DIM, true);
        if (widthLabelX >= 0) {                                              // on its own plate: the map's names run under it
            g.pose().pushPose();
            g.pose().translate(0, 0, 1);
            g.fill(widthLabelX - 2, barY(), widthLabelX + 38, barY() + 18, 0xF02A1F16);
            dev.octocraft.client.Theme.line(g, font, "Width " + roadWidth, 38, widthLabelX + 18 - Math.min(38, font.width("Width " + roadWidth)) / 2, barY() + 5, TEXT, true);
            g.pose().popPose();
        }
        if (total >= 1 && trench != null) {
            double have = 0, limit = dev.octocraft.war.Trenches.limit(mine);
            for (Trench x : ClientState.snapshot.trenches) if (x.nation.equals(mine.id)) have += x.length();
            int men = 100, secs = (int) (trench.work * total / Trench.STRETCH / men);
            String txt = String.format("%,d blocks  ·  %d min for %d men%s  ·  %,d of %,d blocks your people can keep", Math.round(total), Math.max(1, Math.round(secs / 60f)), men,
                    trench.materials(total).entrySet().stream().map(q -> ", " + q.getValue() + " " + net.minecraft.core.registries.BuiltInRegistries.ITEM.get(net.minecraft.resources.ResourceLocation.parse(q.getKey())).getDescription().getString().toLowerCase(java.util.Locale.ROOT)).collect(java.util.stream.Collectors.joining()), Math.round(have + total), Math.round(limit));
            dev.octocraft.client.Theme.line(g, font, txt, width - 150, 144, y - 12, foreign || have + total > limit ? 0xFFE04030 : GOLD, true);
        } else if (total >= 1) {
            Map<String, Integer> cost = new LinkedHashMap<>();
            double len = total;
            road.costPer10().forEach((k, v) -> cost.put(k, (int) Math.ceil(v * len / 10.0)));
            StringBuilder sb = new StringBuilder(String.format("%,d blocks", Math.round(total)));
            cost.forEach((k, v) -> {
                Defs.Supply sup = Defs.SUPPLIES.client().get(k);
                sb.append(sb.indexOf("·") < 0 ? "  ·  " : ", ").append(sup == null ? k : sup.name().toLowerCase()).append(' ').append(v);
            });
            sb.append("  (+ bridges, viaducts and tunnels on the way)");
            dev.octocraft.client.Theme.line(g, font, sb.toString(), width - 150, 144, y - 12, foreign ? 0xFFE04030 : GOLD, true);
            if (foreign) dev.octocraft.client.Theme.line(g, font, Component.translatable("ui.octocraft.worldmap.roads.foreign").getString(), width - 150, 144, y - 24, 0xFFE04030, true);
        }
    }

    private int diplo(int x, int y, String key, dev.octocraft.world.TerritoryService.DiploAction a, UUID target) {
        addRenderableWidget(dev.octocraft.client.Theme.button(Component.translatable("ui.octocraft.diplo." + key),
                b -> net.neoforged.neoforge.network.PacketDistributor.sendToServer(
                        new dev.octocraft.network.OctoNetwork.Diplomacy(target.toString(), a.ordinal()))).bounds(x, y, 150, 18).build());
        return y + 20;
    }

    private static void faction(dev.octocraft.world.FactionService.Action a, String arg) {
        net.neoforged.neoforge.network.PacketDistributor.sendToServer(new dev.octocraft.network.OctoNetwork.FactionAction(a.ordinal(), arg));
    }

    /** the resource list's search box (only while the resources show) */
    @Nullable private net.minecraft.client.gui.components.EditBox resourceSearch;

    /** the resource list hangs under the nation panel */
    private static int resourceTop() {
        return LP_Y + (ClientState.myNation() == null ? 52 : ClientState.may(dev.octocraft.world.Council.Power.TOWNS) ? LP_H : 50) + 4;
    }

    private boolean overPanels(double mx, double my) {
        if (showResources && ResourcePanel.over(mx, my)) return true;
        if (my < 28 || my > height - 14) return true;
        if (ClientState.myNation() != null && my >= barY() - 2 && mx < roadBarEnd) return true;
        if (mx >= LP_X && mx < LP_X + LP_W && my >= LP_Y && my < LP_Y + LP_H) return true;
        return selected != null && mx >= width - 156 && my < 30 + 68 + 60;
    }

    private static boolean lassoTool() {
        return !roadTool && ClientState.may(dev.octocraft.world.Council.Power.TOWNS) && StrategicMapScreen.tool != StrategicMapScreen.Tool.SELECT;
    }

    private static MapMode mode() {
        MapMode m = StrategicMapScreen.mode;
        return m == MapMode.DIPLOMACY || m == MapMode.TERRAIN ? m : MapMode.POLITICAL;
    }

    // ---- coordinates ---------------------------------------------------------------------------------
    private double toX(double sx) { return centreX + (sx - width / 2.0) * bpp; }
    private double toZ(double sy) { return centreZ + (sy - height / 2.0) * bpp; }
    float sx(double x) { return (float) ((x - centreX) / bpp + width / 2.0); }
    float sy(double z) { return (float) ((z - centreZ) / bpp + height / 2.0); }

    // ---- input ---------------------------------------------------------------------------------------
    @Override
    public boolean mouseScrolled(double mx, double my, double dx, double dy) {
        if (!roadTool && dev.octocraft.client.army.ArmyMapUi.mouseScrolled(mx, my, dy)) return true;   // the division or barracks list
        if (showResources && ResourcePanel.scrolled(mx, my, dy)) return true;
        double wx = toX(mx), wz = toZ(my);
        bpp = Mth.clamp(bpp * Math.pow(0.8, dy), MIN_BPP, MAX_BPP);
        centreX = wx - (mx - width / 2.0) * bpp;           // keep the point under the cursor in place
        centreZ = wz - (my - height / 2.0) * bpp;
        return true;
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        dragged = false;
        if (!roadTool && pick == null && dev.octocraft.client.army.ArmyMapUi.over(mx, my) && dev.octocraft.client.army.ArmyMapUi.mouseClicked(view, mx, my, button)) { dragged = true; return true; }
        if (super.mouseClicked(mx, my, button)) return true;
        if (getFocused() == resourceSearch) setFocused(null);           // a click elsewhere: the keys are the map's again
        if (showResources && ResourcePanel.clicked(mx, my, button)) { dragged = true; return true; }
        if (pick != null) return true;                                  // chosen on release, if it wasn't a drag
        if (!roadTool && dev.octocraft.client.army.ArmyMapUi.mouseClicked(view, mx, my, button)) { dragged = true; return true; }
        if (button == 0 && lassoTool() && !overPanels(mx, my)) {
            Lasso.begin(toX(mx), toZ(my));
            return true;
        }
        return false;
    }

    @Override
    public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
        if (Lasso.active() && button == 0) {
            Lasso.extend(toX(mx), toZ(my), bpp * 2);
            return true;
        }
        if (dev.octocraft.client.army.ArmyMapUi.mouseDragged(mx, my, button) || dev.octocraft.client.army.ArmyMapUi.busy() && button == 0) return true;
        if (super.mouseDragged(mx, my, button, dx, dy)) return true;
        centreX -= dx * bpp;
        centreZ -= dy * bpp;
        if (Math.abs(dx) + Math.abs(dy) > 0.5) dragged = true;
        return true;
    }

    @Override
    public boolean mouseReleased(double mx, double my, int button) {
        if (Lasso.active() && button == 0) {
            Lasso.finish();
            return true;
        }
        if (!roadTool && pick == null && dev.octocraft.client.army.ArmyMapUi.mouseReleased(view, mx, my, button)) return true;
        boolean handled = super.mouseReleased(mx, my, button);
        if (pick != null) {
            if (!handled && !dragged && button == 0 && !overPanels(mx, my)) choose(toX(mx), toZ(my));
            return true;
        }
        if (!handled && !dragged && roadTool && !overPanels(mx, my)) {
            if (button == 0 && roadPts.size() < RouteService.MAX_POINTS) {
                long p = snappedPoint(mx, my);
                if (roadPts.isEmpty() || roadPts.get(roadPts.size() - 1) != p) roadPts.add(p);
            } else if (button == 1) {
                if (hasShiftDown()) {
                    Route r = routeAt(mx, my);
                    Trench tr = trenchKind() != null || r == null ? trenchUnder(mx, my) : null;
                    if (tr != null) net.neoforged.neoforge.network.PacketDistributor.sendToServer(new OctoNetwork.RouteRequest(
                            RouteService.Op.REMOVE.ordinal(), "trench", 0, List.of(), tr.id));
                    else if (r != null) net.neoforged.neoforge.network.PacketDistributor.sendToServer(new OctoNetwork.RouteRequest(
                            RouteService.Op.REMOVE.ordinal(), "", 0, List.of(), r.id()));
                } else if (!roadPts.isEmpty()) roadPts.remove(roadPts.size() - 1);
            }
            return true;
        }
        if (!handled && !dragged && button == 1 && !roadTool && !overPanels(mx, my)) {       // the spot's menu
            double wx = toX(mx), wz = toZ(my);
            dev.octocraft.client.MapMenus.open(this, wx, wz, mx, my, id -> {
                selected = id;
                StrategicMapScreen.select(id);
                rebuildWidgets();
            }, () -> { centreX = wx; centreZ = wz; });
            return true;
        }
        if (!handled && !dragged && button == 0 && !overPanels(mx, my) && !hasShiftDown() && !hasControlDown()
                && dev.octocraft.client.army.ArmyMapUi.clickOff()) return true;                  // a click off the army or fleet puts its panel away
        if (!handled && !dragged && button == 0 && !overPanels(mx, my) && hoverTown != null) {   // C18: pin its stock
            pinnedTown = hoverTown.id().equals(pinnedTown) ? null : hoverTown.id();
            return true;
        }
        if (!handled && !dragged && button == 0 && !overPanels(mx, my)) {
            pinnedTown = null;
            UUID owner = ClientState.snapshot.ownerId(ChunkPos.asLong(Mth.floor(toX(mx)) >> 4, Mth.floor(toZ(my)) >> 4));
            selected = owner;
            StrategicMapScreen.select(owner);
            rebuildWidgets();
        }
        return true;
    }

    private static boolean pan(long win, int key) {
        return GLFW.glfwGetKey(win, key) == GLFW.GLFW_PRESS && !dev.octocraft.client.army.MapKeys.claimed(key);
    }

    @Override
    public void tick() {
        long win = minecraft.getWindow().getWindow();
        double step = bpp * 12;
        // WASD pans, but not with ctrl held (ctrl+A selects all) nor with a key the commander's map took for an order
        if (getFocused() == null && !hasControlDown() && !dev.octocraft.client.ui.UiOverlay.isOpen()) {
            if (pan(win, GLFW.GLFW_KEY_W)) centreZ -= step;
            if (pan(win, GLFW.GLFW_KEY_S)) centreZ += step;
            if (pan(win, GLFW.GLFW_KEY_A)) centreX -= step;
            if (pan(win, GLFW.GLFW_KEY_D)) centreX += step;
        }
        if (seenVersion != ClientState.version) {
            seenVersion = ClientState.version;
            rebuildWidgets();
        }
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        // a focused text box keeps its keys: no map orders while typing
        if (getFocused() instanceof net.minecraft.client.gui.components.EditBox) return super.keyPressed(key, scan, mods);
        // the commander's map first: N is also the army's "loose order" key, so with divisions selected it doesn't close the map
        if (!roadTool && pick == null && dev.octocraft.client.army.ArmyMapUi.keyPressed(key, mods)) return true;
        if (dev.octocraft.client.StrategicClient.WORLD_MAP_KEY.matches(key, scan)) {
            onClose();
            return true;
        }
        if (roadTool && key == GLFW.GLFW_KEY_ESCAPE && !roadPts.isEmpty()) {
            roadPts.clear();
            return true;
        }
        if (roadTool && key == GLFW.GLFW_KEY_BACKSPACE && !roadPts.isEmpty()) {
            roadPts.remove(roadPts.size() - 1);
            return true;
        }
        // the same number for a map mode as on the strategic map (1 political, 2 terrain, 5 diplomacy); this map has no 3 or 4
        if (key >= GLFW.GLFW_KEY_1 && key < GLFW.GLFW_KEY_1 + MapMode.values().length && (mods & GLFW.GLFW_MOD_CONTROL) == 0) {
            MapMode m = MapMode.values()[key - GLFW.GLFW_KEY_1];
            if (m == MapMode.POLITICAL || m == MapMode.DIPLOMACY || m == MapMode.TERRAIN) {
                StrategicMapScreen.mode = m;
                rebuildWidgets();
            }
            return true;
        }
        return super.keyPressed(key, scan, mods);
    }

    @Override
    public void onClose() {
        Lasso.cancel();
        minecraft.setScreen(parent);
    }

    // ---- drawing -------------------------------------------------------------------------------------
    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        g.fill(0, 0, width, height, OCEAN);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        renderBackground(g, mouseX, mouseY, partialTick);
        if (!MapTiles.present) {
            g.drawCenteredString(font, Component.translatable("ui.octocraft.worldmap.missing"), width / 2, height / 2 - 6, TEXT);
            g.drawCenteredString(font, "config/octocraft/worldmap/worldmap.json", width / 2, height / 2 + 6, DIM);
            for (var w : renderables) w.render(g, mouseX, mouseY, partialTick);
            return;
        }
        g.flush();
        drawTiles(g);
        drawLive(g);
        MapMode mode = mode();
        if (mode != MapMode.TERRAIN) {
            ClaimLayer.update(mode);
            float x0 = sx(ClaimLayer.cx0 * 16.0), y0 = sy(ClaimLayer.cz0 * 16.0);
            float x1 = sx((ClaimLayer.cx0 + ClaimLayer.w) * 16.0), y1 = sy((ClaimLayer.cz0 + ClaimLayer.h) * 16.0);
            quad(g, ClaimLayer.TEXTURE, x0, y0, x1, y1, 0, 0, 1, 1, true);
        }
        if (showResources) drawResources(g, mouseX, mouseY);
        drawRoutes(g, mouseX, mouseY);
        drawTrenches(g, mouseX, mouseY);
        drawSelection(g);
        mouseXNow = mouseX;
        mouseYNow = mouseY;
        drawMarkers(g, mode);
        // the panels and buttons lie over every label of the map
        g.flush();
        g.pose().pushPose();
        g.pose().translate(0, 0, 60);
        drawPanel(g, mouseX, mouseY);
        drawNationPanel(g);
        if (resourceSearch != null) ResourcePanel.render(g, font, LP_X, resourceTop(), LP_W, barY() - 4, mouseX, mouseY);
        for (var w : renderables) w.render(g, mouseX, mouseY, partialTick);
        g.flush();
        g.pose().popPose();
        dev.octocraft.client.army.ArmyMapUi.listTop = selected != null ? 30 + 68 + 64 : 30;      // the right-hand column: below the nation panel
        dev.octocraft.client.army.ArmyMapUi.focus = p -> { centreX = p[0]; centreZ = p[1]; };
        dev.octocraft.client.army.ArmyMapUi.render(g, view, mouseX, mouseY, width, height);
        if (pick == null) drawTownStock(g, mouseX, mouseY);
        drawPick(g, mouseX, mouseY);
    }

    /** pins a town's stock panel (devtest) */
    public static void pinTown(@Nullable UUID town) { pinnedTown = town; }

    /** C18: an own town's stock and today's production, under the cursor or pinned by a click on its dot */
    private void drawTownStock(GuiGraphics g, int mouseX, int mouseY) {
        if (dev.octocraft.client.ui.UiOverlay.isOpen()) return;          // (its icons would show through the open menu)
        TownRecord t = dev.octocraft.client.army.ArmyMapUi.pointed ? null : hoverTown;
        int px, py;
        if (t != null) {
            int ph = dev.octocraft.client.TownStockPanel.height(ClientTowns.state(t.id()));
            px = Math.min(mouseX + 12, width - dev.octocraft.client.TownStockPanel.W - 2);
            py = Math.max(30, Math.min(mouseY - 10, height - ph - 16));
        } else {
            if (pinnedTown == null) return;
            t = ClientTowns.town(pinnedTown).orElse(null);
            if (t == null) { pinnedTown = null; return; }
            px = width - dev.octocraft.client.TownStockPanel.W - 6;
            py = Math.max(30, height - 16 - dev.octocraft.client.TownStockPanel.height(ClientTowns.state(t.id())));
        }
        g.pose().pushPose();
        g.pose().translate(0, 0, 400);
        dev.octocraft.client.TownStockPanel.draw(g, font, px, py, t, ClientTowns.state(t.id()));
        g.pose().popPose();
    }

    /** base tiles at the level matching the zoom; a coarser tile stands in while a finer one loads */
    private void drawTiles(GuiGraphics g) {
        double realBpp = bpp / minecraft.getWindow().getGuiScale();
        int level = Mth.clamp((int) Math.floor(Math.log(Math.max(realBpp, 1)) / Math.log(2)), 0, MapTiles.levels - 1);
        int span = MapTiles.TILE << level;                  // blocks per tile
        int tx0 = Math.floorDiv((int) Math.floor(toX(0)), span), tx1 = Math.floorDiv((int) Math.floor(toX(width)), span);
        int tz0 = Math.floorDiv((int) Math.floor(toZ(0)), span), tz1 = Math.floorDiv((int) Math.floor(toZ(height)), span);
        for (int tz = tz0; tz <= tz1; tz++) {
            for (int tx = tx0; tx <= tx1; tx++) {
                float x0 = sx((double) tx * span), y0 = sy((double) tz * span);
                float x1 = sx((double) (tx + 1) * span), y1 = sy((double) (tz + 1) * span);
                ResourceLocation tex = MapTiles.get(level, tx, tz);
                if (tex != null) {
                    quad(g, tex, x0, y0, x1, y1, 0, 0, 1, 1, false);
                    continue;
                }
                // stand-in: the part of a coarser tile that covers this one
                for (int up = 1; level + up < MapTiles.levels; up++) {
                    int px = tx >> up, pz = tz >> up;
                    ResourceLocation p = MapTiles.get(level + up, px, pz);
                    if (p == null) continue;
                    float n = 1 << up;
                    float u = ((tx - (px << up)) / n), v = ((tz - (pz << up)) / n);
                    quad(g, p, x0, y0, x1, y1, u, v, u + 1 / n, v + 1 / n, false);
                    break;
                }
            }
        }
    }

    /** the real-blocks layer over the base map, once zoomed in to 4 blocks per pixel or closer */
    private void drawLive(GuiGraphics g) {
        if (bpp / minecraft.getWindow().getGuiScale() > 4) return;
        int r0x = Math.floorDiv(Mth.floor(toX(0)), 512), r1x = Math.floorDiv(Mth.floor(toX(width)), 512);
        int r0z = Math.floorDiv(Mth.floor(toZ(0)), 512), r1z = Math.floorDiv(Mth.floor(toZ(height)), 512);
        for (int rz = r0z; rz <= r1z; rz++) {
            for (int rx = r0x; rx <= r1x; rx++) {
                ResourceLocation t = LiveTiles.texture(rx, rz);
                if (t != null) quad(g, t, sx(rx * 512.0), sy(rz * 512.0), sx(rx * 512.0 + 512), sy(rz * 512.0 + 512), 0, 0, 1, 1, true);
            }
        }
    }

    private static void quad(GuiGraphics g, ResourceLocation tex, float x0, float y0, float x1, float y1,
                             float u0, float v0, float u1, float v1, boolean blend) {
        RenderSystem.setShader(GameRenderer::getPositionTexShader);
        RenderSystem.setShaderTexture(0, tex);
        if (blend) RenderSystem.enableBlend();
        Matrix4f m = g.pose().last().pose();
        BufferBuilder bb = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX);
        bb.addVertex(m, x0, y0, 0).setUv(u0, v0);
        bb.addVertex(m, x0, y1, 0).setUv(u0, v1);
        bb.addVertex(m, x1, y1, 0).setUv(u1, v1);
        bb.addVertex(m, x1, y0, 0).setUv(u1, v0);
        BufferUploader.drawWithShader(bb.buildOrThrow());
        if (blend) RenderSystem.disableBlend();
    }

    /** lasso region (claim yellow, release red, mark cyan), marked land, and the stroke itself */
    /** deposits as translucent discs in their resource's colour, names when big enough, a legend, hover info */
    private void drawResources(GuiGraphics g, int mx, int my) {
        var sets = ResourcePanel.known();
        List<String> hover = new ArrayList<>();
        List<int[]> names = new ArrayList<>();
        String point = ResourcePanel.hovered;                         // pointed at in the list: its fields stand out, shown or not
        for (var en : sets.entrySet()) {
            var set = en.getValue();
            int rgb = set.rgb();
            boolean pointed = en.getKey().equals(point);
            int fill = pointed ? 0xB0000000 : point != null ? 0x38000000 : 0x70000000;
            for (var d : set.deposits()) {
                if (pointed ? !dev.octocraft.town.Deposits.found(en.getKey(), d) : !ResourcePanel.on(en.getKey(), d)) continue;
                float cx = sx(d.x()), cy = sy(d.z());
                double r = d.radius() / bpp;
                if (cx + r < 0 || cy + r < 0 || cx - r > width || cy - r > height) continue;
                if (r < 2.5) {
                    g.fill((int) cx - 2, (int) cy - 2, (int) cx + 3, (int) cy + 3, (point != null && !pointed ? 0x70000000 : 0xE0000000) | rgb);
                } else {
                    int ri = (int) Math.min(r, 4000);
                    for (int dy = -ri; dy <= ri; dy++) {
                        int y = (int) cy + dy;
                        if (y < 28 || y > height) continue;
                        int half = (int) Math.sqrt((double) ri * ri - (double) dy * dy);
                        g.fill(Math.max(0, (int) cx - half), y, Math.min(width, (int) cx + half + 1), y + 1, fill | rgb);
                    }
                    int nw = font.width(d.name()) / 2 + 2;
                    int[] at = {(int) cx - nw, (int) cy - 5, (int) cx + nw, (int) cy + 5};
                    if (r > 14 && cy > 36 && cy < height - 20                      // not over the buttons, nor over another name
                            && names.stream().noneMatch(o -> o[0] < at[2] && at[0] < o[2] && o[1] < at[3] && at[1] < o[3])) {
                        names.add(at);
                        g.drawCenteredString(font, d.name(), (int) cx, (int) cy - 4, 0xFFFFFFFF);
                    }
                }
                if (Math.hypot(mx - cx, my - cy) <= Math.max(r, 3))
                    hover.add(set.name() + ": " + d.name() + String.format(" (richness %.1f", d.richness())
                            + (d.discovered() > 0 ? ", found " + d.discovered() + ")" : ")"));
            }
        }
        if (!hover.isEmpty() && !overPanels(mx, my)) dev.octocraft.client.ui.Tips.show(String.join("\n", hover));
    }

    private void drawSelection(GuiGraphics g) {
        int bc = switch (StrategicMapScreen.tool) { case UNCLAIM -> 0x90E04030; case MARK -> 0x9030D0E0; default -> 0x90F0D040; };
        chunks(g, StrategicMapScreen.brush, bc);
        chunks(g, StrategicMapScreen.marked, 0x7030D0E0);
        var st = Lasso.stroke();
        for (int i = 1; i < st.size(); i++) {
            double[] a = st.get(i - 1), b = st.get(i);
            int n = (int) Math.max(Math.abs(sx(b[0]) - sx(a[0])), Math.abs(sy(b[1]) - sy(a[1]))) + 1;
            for (int k = 0; k <= n; k++) {
                float f = k / (float) n;
                int px = (int) (sx(a[0]) + (sx(b[0]) - sx(a[0])) * f), py = (int) (sy(a[1]) + (sy(b[1]) - sy(a[1])) * f);
                g.fill(px, py, px + 1, py + 1, 0xFFFFFFFF);
            }
        }
    }

    private void chunks(GuiGraphics g, it.unimi.dsi.fastutil.longs.LongSet set, int argb) {
        for (long k : set) {
            int cx = ChunkPos.getX(k), cz = ChunkPos.getZ(k);
            int x0 = (int) Math.floor(sx(cx * 16.0)), y0 = (int) Math.floor(sy(cz * 16.0));
            int x1 = Math.max(x0 + 1, (int) Math.floor(sx(cx * 16.0 + 16))), y1 = Math.max(y0 + 1, (int) Math.floor(sy(cz * 16.0 + 16)));
            if (x1 < 0 || y1 < 0 || x0 > width || y0 > height) continue;
            g.fill(x0, y0, x1, y1, argb);
        }
    }

    /** left panel: my nation */
    private void drawNationPanel(GuiGraphics g) {
        Nation mine = ClientState.myNation();
        WorldSnapshot s = ClientState.snapshot;
        int h = mine == null ? 52 : ClientState.may(dev.octocraft.world.Council.Power.TOWNS) ? LP_H : 50;
        dev.octocraft.client.Theme.panel(g, LP_X, LP_Y, LP_X + LP_W, LP_Y + h, 0xD82A1F16);
        g.renderOutline(LP_X, LP_Y, LP_W, h, 0xFF6B5A3A);
        int x = LP_X + 5, y = LP_Y + 5;
        if (mine == null) {
            g.drawString(font, Component.translatable("ui.octocraft.no_nation"), x, y, TEXT);
            return;
        }
        g.fill(x, y, x + 10, y + 10, 0xFF000000 | mine.colour);
        dev.octocraft.client.Theme.line(g, font, mine.name, LP_W - 24, x + 14, y + 1, GOLD, true);
        dev.octocraft.client.Theme.line(g, font, Component.translatable("ui.octocraft.territory", dev.octocraft.client.ClientState.claimCount(mine.id),
                dev.octocraft.world.TerritoryService.claimCap(mine)), LP_W - 10, x, y + 14, TEXT, true);
        g.drawString(font, Component.translatable("ui.octocraft.pp", (int) mine.politicalPower), x, y + 26, GOLD);
        if (ClientState.may(dev.octocraft.world.Council.Power.TOWNS))
            dev.octocraft.client.Theme.line(g, font, Component.translatable("ui.octocraft.tool_hint." + StrategicMapScreen.tool.name().toLowerCase()),
                    LP_W - 10, x, LP_Y + 90, DIM, true);
    }

    private int mouseXNow, mouseYNow;

    /** label boxes drawn this frame: a label that would overlap one already drawn is left out */
    private final List<int[]> nationBoxes = new ArrayList<>(), townBoxes = new ArrayList<>();

    /** nation labels drawn this frame as oriented boxes {centre x, centre y, axis x, axis y, half length, half height} */
    private final List<double[]> nationObbs = new ArrayList<>();
    /** smallest and largest text scale a nation label is drawn at (1 = the GUI font) */
    private static final float LABEL_MIN_SCALE = 0.6f, LABEL_MAX_SCALE = 14f;

    /** text, scale and letter spacing (px) chosen for one label */
    private record LabelFit(String text, float scale, float spacing, float width) {}

    private void drawNationLabels(GuiGraphics g, WorldSnapshot s) {
        nationObbs.clear();
        var list = NationLabels.get();
        g.drawManaged(() -> {
            for (NationLabels.Label l : list) {
                Nation n = s.nations.get(l.owner());
                if (n == null) continue;
                double lenPx = l.length() / bpp, hPx = l.height() / bpp;
                if (hPx < 6 || lenPx < 14) continue;                             // too small at this zoom
                float px = sx(l.x()), py = sy(l.z());
                double reach = lenPx / 2 + hPx;
                if (px + reach < 0 || px - reach > width || py + reach < 0 || py - reach > height) continue;
                String sub = dev.octocraft.client.SubjectLook.label(s, n);   // "X (subject of Y)" where it fits at a readable size (C31)
                LabelFit f = sub == null ? null : fitLabel(List.of(sub), lenPx, hPx, LABEL_MIN_SCALE * 1.5f);
                if (f == null) f = fitLabel(labelForms(n.name), lenPx, hPx, LABEL_MIN_SCALE);
                if (f == null) continue;
                double ux = Math.cos(l.angle()), uy = Math.sin(l.angle());
                double[] box = {px, py, ux, uy, f.width() / 2 + 2, 4.5 * f.scale() + 1};
                if (!obbFree(box)) continue;
                nationObbs.add(box);
                int colour = l.homeland() ? 0xE8F0E2C0 : 0xF0FFFFFF;
                g.pose().pushPose();
                g.pose().translate(px, py, 0);
                g.pose().mulPose(com.mojang.math.Axis.ZP.rotation((float) l.angle()));
                float x = -f.width() / 2;
                for (int i = 0; i < f.text().length(); ) {
                    int cp = f.text().codePointAt(i);
                    String ch = new String(Character.toChars(cp));
                    i += Character.charCount(cp);
                    g.pose().pushPose();
                    g.pose().translate(x, -4.5f * f.scale(), 0);
                    g.pose().scale(f.scale(), f.scale(), 1);
                    g.drawString(font, ch, 0, 0, colour, true);
                    g.pose().popPose();
                    x += font.width(ch) * f.scale() + f.spacing();
                }
                g.pose().popPose();
            }
        });
    }

    /**
     * The biggest text that fits a label's length and height on screen, letters spread out along the land when the
     * height limits the size; long names shrink, then fall back to a shorter form ("X of Y" -> "Y", initials, cut).
     */
    @Nullable
    private LabelFit fitLabel(List<String> forms, double lenPx, double hPx, float minScale) {
        for (String text : forms) {
            int fw = font.width(text), n = text.codePointCount(0, text.length());
            if (fw <= 0) continue;
            float scale = (float) Math.min(LABEL_MAX_SCALE, Math.min(lenPx / fw, hPx * 0.75 / 9));
            if (scale < minScale) continue;
            float left = (float) (lenPx - fw * scale);
            float spacing = n > 1 ? Math.max(0, Math.min(left / (n - 1), 1.8f * scale * fw / n)) : 0;
            return new LabelFit(text, scale, spacing, fw * scale + spacing * (n - 1));
        }
        return null;
    }

    private static List<String> labelForms(String name) {
        List<String> out = new ArrayList<>();
        out.add(name);
        String rest = name;
        int of = name.toLowerCase(java.util.Locale.ROOT).lastIndexOf(" of ");
        if (of > 0 && of + 4 < name.length()) out.add(rest = name.substring(of + 4));
        String[] words = rest.trim().split("\\s+");
        if (words.length > 1) {
            StringBuilder ini = new StringBuilder();
            for (String w : words) if (!w.isEmpty() && Character.isUpperCase(w.charAt(0))) ini.append(w.charAt(0)).append('.');
            if (ini.length() >= 4) out.add(ini.toString());
            String longest = words[0];
            for (String w : words) if (w.length() > longest.length()) longest = w;
            out.add(rest = longest);
        }
        if (rest.length() > 7) out.add(rest.substring(0, 5) + ".");
        return out;
    }

    /** true if the oriented box overlaps none drawn so far (separating axis test) */
    private boolean obbFree(double[] a) {
        for (double[] b : nationObbs) {
            double dx = b[0] - a[0], dy = b[1] - a[1];
            if (dx * dx + dy * dy > Math.pow(a[4] + a[5] + b[4] + b[5], 2)) continue;     // far apart
            if (obbOverlap(a, b, dx, dy)) return false;
        }
        return true;
    }

    private static boolean obbOverlap(double[] a, double[] b, double dx, double dy) {
        double[][] axes = {{a[2], a[3]}, {-a[3], a[2]}, {b[2], b[3]}, {-b[3], b[2]}};
        for (double[] ax : axes) {
            double ra = a[4] * Math.abs(a[2] * ax[0] + a[3] * ax[1]) + a[5] * Math.abs(-a[3] * ax[0] + a[2] * ax[1]);
            double rb = b[4] * Math.abs(b[2] * ax[0] + b[3] * ax[1]) + b[5] * Math.abs(-b[3] * ax[0] + b[2] * ax[1]);
            if (Math.abs(dx * ax[0] + dy * ax[1]) > ra + rb) return false;
        }
        return true;
    }

    /** nation names are only checked against nation names, town names against town names */
    private static boolean labelFits(List<int[]> boxes, int x0, int y0, int x1, int y1) {
        for (int[] b : boxes) if (x0 < b[2] && x1 > b[0] && y0 < b[3] && y1 > b[1]) return false;
        boxes.add(new int[] {x0, y0, x1, y1});
        return true;
    }

    /** how strongly a town's name is drawn at this zoom (0 to 255): whole near by, fading out over the last third of its range */
    public static int townNameAlpha(dev.octocraft.world.SettlementTier tier, boolean capital, double blocksPerPixel) {
        double range = (capital ? 20 : switch (tier) { case SETTLEMENT -> 4; case TOWN -> 6; case CITY -> 9; case METROPOLIS -> 14; })
                * dev.octocraft.world.MapScale.blocksPerKm();
        return (int) (255 * Mth.clamp((range - blocksPerPixel) / (range / 3), 0, 1));
    }

    private void drawMarkers(GuiGraphics g, MapMode mode) {
        WorldSnapshot s = ClientState.snapshot;
        Nation mine = ClientState.myNation();
        nationBoxes.clear();
        townBoxes.clear();
        // nation names, HOI4 style: every large enough piece of land, along its length (NationLabels)
        if (mode != MapMode.TERRAIN) drawNationLabels(g, s);
        // towns: dots grow with the level; names once zoomed in enough (capitals always, and first)
        List<TownRecord> towns = new ArrayList<>(ClientTowns.towns());
        towns.sort(java.util.Comparator.comparingInt(t -> {
            Nation o = t.nation() == null ? null : s.nations.get(t.nation());
            return o != null && t.id().equals(o.capital) ? 0 : 1;
        }));
        hoverTown = null;
        for (TownRecord t : towns) {
            float px = sx(t.centre().getX()), py = sy(t.centre().getZ());
            if (px < -40 || px > width + 40 || py < -20 || py > height + 20) continue;
            Nation owner = t.nation() == null ? null : s.nations.get(t.nation());
            boolean capital = owner != null && t.id().equals(owner.capital);
            int r = 1 + t.tier().ordinal();
            if (Math.abs(mouseXNow - px) <= r + 3 && Math.abs(mouseYNow - py) <= r + 3 && ClientTowns.ownsTown(minecraft.player.getUUID(), t))
                hoverTown = t;
            int c = owner == null ? 0xFFBBBBBB : 0xFF000000 | owner.colour;
            g.fill((int) px - r - 1, (int) py - r - 1, (int) px + r + 1, (int) py + r + 1, 0xFF000000);
            g.fill((int) px - r, (int) py - r, (int) px + r, (int) py + r, capital ? GOLD : c);
            var held = s.occupations.get(t.id());                           // under occupation: ringed in the occupier's colour
            if (held != null && s.nations.get(held.by) != null) {
                int oc = 0xFF000000 | s.nations.get(held.by).colour;
                g.renderOutline((int) px - r - 3, (int) py - r - 3, 2 * r + 6, 2 * r + 6, oc);
                g.renderOutline((int) px - r - 4, (int) py - r - 4, 2 * r + 8, 2 * r + 8, 0xFF000000);
            }
            // names go as you zoom out, small towns first, capitals last (like the nations' names); the one pointed at always shows
            boolean pointed = Math.abs(mouseXNow - px) <= r + 3 && Math.abs(mouseYNow - py) <= r + 3;
            int alpha = pointed ? 255 : townNameAlpha(t.tier(), capital, bpp);
            if (alpha > 12) {
                if (capital)                                                // the flag flies over the capital
                    dev.octocraft.client.FlagArt.draw(g, dev.octocraft.world.Flag.of(owner), (int) px - 7, (int) py - r - 13, 15);
                String name = (capital ? "★ " : "") + t.name();
                int lx = (int) px + r + 3, ly = (int) py - 4;
                if (labelFits(townBoxes, lx, ly, lx + font.width(name), ly + 9))
                    g.drawString(font, name, lx, ly, (capital ? GOLD : TEXT) & 0xFFFFFF | alpha << 24, true);
            }
        }
        // settler convoys of my nation
        long now = minecraft.level != null ? minecraft.level.getGameTime() : s.gameTime;
        for (SettlerConvoy v : s.convoys) {
            if (mine == null || !v.nation().equals(mine.id)) continue;
            double[] p = v.position(now);
            float px = sx(p[0]), py = sy(p[1]);
            boolean sea = v.atSea(now);                          // aboard ship: drawn as one
            int col = sea ? 0xFF8FC8F0 : 0xFF9FE09F;
            g.fill((int) px - 2, (int) py - 2, (int) px + 2, (int) py + 2, col);
            g.drawString(font, (sea ? "⛵ " : "") + v.name(), (int) px + 4, (int) py - 4, col, true);
        }
        // explorers, and freight of my nation on the move; details under the cursor
        String hover = ExploredMap.draw(g, this, (int) mouseXNow, (int) mouseYNow, now);
        for (dev.octocraft.world.Freight f : s.freight) {
            if (mine == null || !f.nation.equals(mine.id) || f.shown) continue;   // (a fleet's ship, a division's gun: on the map already)
            double[] p = f.position(now);
            int px = (int) sx(p[0]), py = (int) sy(p[1]);
            if (px < -10 || px > width + 10 || py < -10 || py > height + 10) continue;
            Defs.Carrier c = Defs.CARRIERS.client().get(f.carrier);
            int col = 0xFF000000 | (c == null ? 0xFFFFFF : c.colour());
            g.fill(px - 3, py - 3, px + 3, py + 3, 0xFF000000);
            g.fill(px - 2, py - 2, px + 2, py + 2, f.returning ? (col & 0x00FFFFFF) | 0x90000000 : col);
            if (Math.abs(mouseXNow - px) <= 4 && Math.abs(mouseYNow - py) <= 4) {
                String to = ClientTowns.town(f.returning ? f.from : f.to).map(TownRecord::name).orElse("?");
                String what = f.cargo.isEmpty() ? "empty" : f.cargo.entrySet().stream().map(e -> e.getValue() + " "
                        + dev.octocraft.town.TownState.item(e.getKey()).getDescription().getString()).reduce((a, b) -> a + ", " + b).orElse("");
                hover = f.vehicles + " " + (c == null ? f.carrier : c.name().toLowerCase()) + (f.vehicles > 1 ? "s" : "")
                        + (f.returning ? " returning to " : " to ") + to + ": " + what + " ("
                        + dev.octocraft.world.SettlementService.duration(Math.max(0, f.arrives - now)) + ")";
            }
        }
        if (hover != null && hoverTown == null && !dev.octocraft.client.army.ArmyMapUi.pointed) g.renderTooltip(font, Component.literal(hover), mouseXNow, mouseYNow);
        // players I may see: me, my nation, my allies
        for (Player p : minecraft.level.players()) {
            Nation pn = s.nationOf(p.getUUID());
            boolean me = p == minecraft.player;
            boolean friend = mine != null && pn != null && (pn.id.equals(mine.id) || s.relation(mine.id, pn.id) == Relation.ALLIANCE);
            if (!me && !friend) continue;
            float px = sx(p.getX()), py = sy(p.getZ());
            g.fill((int) px - 2, (int) py - 2, (int) px + 3, (int) py + 3, me ? 0xFFFFFFFF : 0xFF60C0FF);
            g.drawString(font, p.getName().getString(), (int) px + 5, (int) py - 4, me ? 0xFFFFFFFF : 0xFF60C0FF, true);
        }
    }

    private void drawPanel(GuiGraphics g, int mouseX, int mouseY) {
        WorldSnapshot s = ClientState.snapshot;
        // cursor readout: block and lon/lat
        double wx = toX(mouseX), wz = toZ(mouseY);
        double lon = dev.octocraft.world.MapScale.lon(wx, MapTiles.scale), lat = dev.octocraft.world.MapScale.lat(wz, MapTiles.scale);
        Nation under = s.owner(ChunkPos.asLong(Mth.floor(wx) >> 4, Mth.floor(wz) >> 4));
        String where = String.format("%d, %d   %.2f°%s %.2f°%s", Mth.floor(wx), Mth.floor(wz),
                Math.abs(lat), lat >= 0 ? "N" : "S", Math.abs(lon), lon >= 0 ? "E" : "W");
        g.fill(0, height - 14, width, height, 0xC0000000);
        String climate = dev.octocraft.world.season.Climate.base(lon, lat).title + ", " + dev.octocraft.client.SeasonsClient.seasonAt(wx, wz);
        String at = where + "   " + climate + (under != null ? "   " + under.name : "");
        g.drawString(font, at, 6, height - 11, TEXT);
        String zoom = bpp >= 1 ? String.format("1 px = %.0f blocks", bpp) : String.format("%.0f px = 1 block", 1 / bpp);
        g.drawString(font, zoom, width - font.width(zoom) - 6, height - 11, DIM);
        // the date in the middle of the bar (hover: the climate and the weather at the centre of the map)
        String date = dev.octocraft.client.SeasonsClient.date();
        if (!date.isEmpty()) {
            int dw = font.width(date), dx = width / 2 - dw / 2;
            if (dx > 6 + font.width(at) + 12 && dx + dw < width - font.width(zoom) - 18) {
                g.drawString(font, date, dx, height - 11, GOLD);
                if (dev.octocraft.client.ui.Tips.region(mouseX, mouseY, dx - 1, height - 13, dw + 2, 11, null))
                    dev.octocraft.client.ui.Tips.show(dev.octocraft.client.SeasonsClient.tip(centreX, dev.octocraft.world.season.Climate.SEA_LEVEL + 1, centreZ));
            }
        }

        // selected nation
        Nation sel = selected == null ? null : s.nations.get(selected);
        if (sel == null) return;
        Nation mine = ClientState.myNation();
        int x = width - 156, y = 30, w = 150;
        dev.octocraft.client.Theme.panel(g, x, y, x + w, y + 64, 0xD82A1F16);
        g.renderOutline(x, y, w, 64, 0xFF6B5A3A);
        dev.octocraft.client.FlagArt.draw(g, dev.octocraft.world.Flag.of(sel), x + 6, y + 6, 15);
        dev.octocraft.client.Theme.line(g, font, sel.name, w - 32, x + 26, y + 7, GOLD, true);
        long towns = ClientTowns.towns().stream().filter(t -> sel.id.equals(t.nation())).count();
        g.drawString(font, Component.translatable("ui.octocraft.worldmap.nation_info", dev.octocraft.client.ClientState.claimCount(sel.id), towns), x + 6, y + 21, TEXT);
        TownRecord cap = sel.capital == null ? null : ClientTowns.town(sel.capital).orElse(null);
        g.drawString(font, cap == null ? Component.translatable("ui.octocraft.worldmap.no_capital")
                : Component.literal("★ " + cap.name()), x + 6, y + 33, cap == null ? DIM : GOLD);
        Component rel = dev.octocraft.client.SubjectLook.relationText(s, mine, sel);
        int rc = mine == null ? DIM : 0xFF000000 | MapOverlayRenderer.relationColour(s, mine, sel);
        g.drawString(font, rel, x + 6, y + 45, rc);
    }
}
