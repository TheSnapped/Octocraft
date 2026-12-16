package dev.octocraft.client.town;

import dev.octocraft.client.Theme;
import dev.octocraft.client.SeasonsClient;
import dev.octocraft.client.ui.Tips;
import dev.octocraft.client.ui.UiOverlay;
import com.mojang.blaze3d.vertex.PoseStack;
import dev.octocraft.client.ClientTowns;
import dev.octocraft.client.WorldGfx;
import dev.octocraft.client.camera.CameraMode;
import dev.octocraft.client.camera.TopDownCamera;
import dev.octocraft.network.DevelopPayload;
import dev.octocraft.network.PlaceBuildingPayload;
import dev.octocraft.network.PlaceRoadPayload;
import dev.octocraft.network.RemoveBuildingPayload;
import dev.octocraft.network.TownOpPayload;
import dev.octocraft.network.WithdrawPayload;
import dev.octocraft.town.BuildingTemplate;
import dev.octocraft.town.BuildingType;
import dev.octocraft.town.BuildingTypes;
import dev.octocraft.town.Labour;
import dev.octocraft.town.Lines;
import dev.octocraft.town.Defs;
import dev.octocraft.town.Earthwork;
import dev.octocraft.town.Ground;
import dev.octocraft.town.ItemReq;
import dev.octocraft.town.PlacedBuilding;
import dev.octocraft.town.PlacedRoad;
import dev.octocraft.town.Placement;
import dev.octocraft.town.TownService;
import dev.octocraft.town.TownState;
import dev.octocraft.town.TownStats;
import dev.octocraft.town.Uses;
import dev.octocraft.world.SettlementTier;
import dev.octocraft.world.TownRecord;
import dev.octocraft.client.ui.Tips;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Town-planning mode of the eagle view. Left: buildings and roads to build. Top: town numbers and the
 * Develop button. Right: details of the selection. Bottom: building supplies and the raw stockpile.
 */
public class TownBuildMode implements CameraMode {
    // WW2 field-manual palette
    static final int PANEL = 0xE02A1F16, PANEL_LIGHT = dev.octocraft.client.Theme.PANEL_LIGHT, EDGE = dev.octocraft.client.Theme.EDGE,
            KHAKI = dev.octocraft.client.Theme.KHAKI, PAPER = dev.octocraft.client.Theme.PAPER, RED = dev.octocraft.client.Theme.RED,
            GREEN = dev.octocraft.client.Theme.GREEN, DIM = dev.octocraft.client.Theme.DIM, AMBER = dev.octocraft.client.Theme.AMBER,
            OLIVE = dev.octocraft.client.Theme.OLIVE;
    static final int TOP = 20, LEFT_W = 124, RIGHT_W = 160, BOTTOM = 26, ROW = 13, STOCK_X = 46, STOCK_STEP = 26;
    /** Category order in the build menu; unknown categories follow. Roads always come last. */
    static final List<String> CATEGORY_ORDER = List.of("civic", "housing", "services", "food", "industry", "resources", "heavy_industry", "power", "military", "defence", "logistics", "infrastructure");
    static final int LEVEL_PANEL = -2, JOBS_PANEL = -3, TOWN_PANEL = -4;

    /** the town being planned: follows the camera across the nation (its land, or the owner of the sites near it) */
    private UUID townId;
    private ResourceLocation selected;
    private String selectedRoad;
    private int[] roadStart;
    private int roadWidth = 3;
    /** land work being laid out: its kind, the first corner, and the level (or trench depth) */
    private Earthwork.Kind selectedWork;
    private int[] workStart;
    private int workTarget = 64, workDepth = 2;
    private boolean workTargetSet;
    private final List<int[]> workButtons = new ArrayList<>();
    private Rotation rotation = Rotation.NONE;
    /** Design variant of the selected building (random per placement, V cycles). */
    private int variant;
    /** Build menu: the expanded category ("" = all collapsed, null = the first) and the scroll offset. */
    private String openCategory;
    private int leftScroll;
    /** the right panel's scroll offset, its content height last frame, and what it showed (a new subject starts at the top) */
    private int rightScroll, rightContent;
    private Object rightSubject;
    /** the slider being dragged: 0 none, 1 the build menu's, 2 the right panel's */
    private int dragging;
    /** clickable width buttons of the road panel, filled while drawing: rect and width */
    private final List<int[]> roadWidthButtons = new ArrayList<>();
    static final int BAR_W = 5;
    private BlockHitResult hit;
    private int hoveredBuilding = -1, inspected = -1, confirmRemove = -1;
    private long confirmUntil;
    private double mouseX, mouseY;
    /** Test driver hook: when set, used instead of the real mouse position for world picking. */
    public double[] debugCursor;

    /** Id of the building or road under the cursor, or -1 (test driver). */
    public int hovered() { return hoveredBuilding; }

    public TownBuildMode(UUID townId) {
        this.townId = townId;
    }

    public UUID townId() { return townId; }

    /** plans another of the nation's towns (its buildings, stockpile, jobs); a half-laid road or work is dropped */
    public void switchTown(UUID id) {
        if (id == null || id.equals(townId)) return;
        townId = id;
        inspected = -1;
        hoveredBuilding = -1;
        confirmRemove = -1;
        roadStart = null;
        workStart = null;
        if (selected != null) pickVariant();
    }

    /** One of the nation's sites out in its land: a mine, quarry, plantation, camp, or anything built far off. */
    public record Site(TownRecord town, PlacedBuilding b, String name, int rank, double x, double z) {}

    /** the nation's sites, mines first, then other works on deposits, then anything else off the towns' own land */
    public List<Site> sites() {
        List<Site> out = new ArrayList<>();
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return out;
        for (TownRecord t : ClientTowns.towns()) {
            if (!ClientTowns.ownsTown(mc.player.getUUID(), t)) continue;
            TownState st = ClientTowns.state(t.id());
            if (st == null) continue;
            for (PlacedBuilding b : st.buildings) {
                var e = types().get(b.type);
                if (e == null) continue;
                var box = b.template(e).box(b.origin, b.rotation);
                boolean out_ = !t.claims(new ChunkPos(b.origin));
                String path = b.type.getPath();
                int rank = path.contains("mine") || path.contains("quarry") || path.contains("pit") || path.contains("diggings") ? 0
                        : e.type().usesDeposits() || "resources".equals(e.type().category()) ? 1 : out_ ? 2 : -1;
                if (rank < 0) continue;
                out.add(new Site(t, b, b.label(e.type().name()), rank, (box.minX() + box.maxX() + 1) / 2.0, (box.minZ() + box.maxZ() + 1) / 2.0));
            }
        }
        out.sort(java.util.Comparator.comparingInt(Site::rank).thenComparing(Site::name).thenComparing(x -> x.town().name()));
        return out;
    }

    /** flies the camera to a site and opens its panel (its town becomes the one planned) */
    public void flyTo(Site site) {
        select(null);
        selectRoad(null);
        switchTown(site.town().id());
        inspected = site.b().id;
        TopDownCamera.INSTANCE.focusOn(site.x(), site.z());
    }

    // ------------------------------------------------------------------------ the nation's towns by region

    /** the nation's towns in one part of the world, the biggest first, and its pieces of land there away from them */
    public record Reach(String name, List<TownRecord> towns, List<Tract> lands) {}

    /** a piece of the nation's land: a chunk in the middle of it, how many chunks it has */
    public record Tract(ChunkPos at, int chunks) {
        String label() {
            double lat = dev.octocraft.world.MapScale.lat(at.getMiddleBlockZ(), dev.octocraft.world.MapScale.scale()), lon = dev.octocraft.world.MapScale.lon(at.getMiddleBlockX(), dev.octocraft.world.MapScale.scale());
            return String.format(java.util.Locale.ROOT, "Your land, %d chunk%s · %.0f°%s %.0f°%s", chunks, chunks == 1 ? "" : "s", Math.abs(lat), lat < 0 ? "S" : "N", Math.abs(lon), lon < 0 ? "W" : "E");
        }
    }

    /** every region the nation has towns in, continent by continent (world.Regions) */
    public List<Reach> regions() {
        Minecraft mc = Minecraft.getInstance();
        Map<String, List<TownRecord>> by = new LinkedHashMap<>();
        for (String g : dev.octocraft.world.Regions.GROUPS) for (var r : dev.octocraft.world.Regions.of(g)) if (r.outline() != null) by.put(regionName(r), new ArrayList<>());
        by.put("Islands and elsewhere", new ArrayList<>());
        if (mc.player == null || mc.level == null) return List.of();
        for (TownRecord t : ClientTowns.towns())
            if (ClientTowns.ownsTown(mc.player.getUUID(), t) && t.dimension().equals(mc.level.dimension())) by.get(regionOf(t)).add(t);
        Map<String, List<ChunkPos>> lands = new LinkedHashMap<>();
        var nation = dev.octocraft.client.ClientState.myNation();
        if (nation != null && mc.level.dimension() == Level.OVERWORLD)
            for (var e : dev.octocraft.client.ClientState.snapshot.claims.long2ObjectEntrySet()) {
                if (!nation.id.equals(e.getValue())) continue;
                ChunkPos c = new ChunkPos(e.getLongKey());
                String n = regionOf(c.getMiddleBlockX(), c.getMiddleBlockZ());
                if (by.get(n).stream().allMatch(t -> Math.hypot(t.centre().getX() - c.getMiddleBlockX(), t.centre().getZ() - c.getMiddleBlockZ()) > 480)) lands.computeIfAbsent(n, k -> new ArrayList<>()).add(c);
            }
        List<Reach> out = new ArrayList<>();
        by.forEach((n, l) -> {
            List<Tract> away = tracts(lands.getOrDefault(n, List.of()));
            if (l.isEmpty() && away.isEmpty()) return;
            l.sort(java.util.Comparator.comparingInt((TownRecord t) -> -t.tier().ordinal()).thenComparingInt(t -> -people(t)).thenComparing(TownRecord::name));
            out.add(new Reach(n, l, away));
        });
        return out;
    }

    /** the pieces a region's land is in (within 16 chunks is together), the five biggest */
    private static List<Tract> tracts(List<ChunkPos> own) {
        Map<Long, List<ChunkPos>> cells = new LinkedHashMap<>();
        for (ChunkPos c : own) cells.computeIfAbsent(ChunkPos.asLong(c.x >> 4, c.z >> 4), k -> new ArrayList<>()).add(c);
        List<Tract> out = new ArrayList<>();
        while (!cells.isEmpty()) {
            List<ChunkPos> piece = new ArrayList<>();
            java.util.ArrayDeque<Long> todo = new java.util.ArrayDeque<>(List.of(cells.keySet().iterator().next()));
            while (!todo.isEmpty()) {
                long k = todo.poll();
                List<ChunkPos> in = cells.remove(k);
                if (in == null) continue;
                piece.addAll(in);
                for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) todo.add(ChunkPos.asLong(ChunkPos.getX(k) + dx, ChunkPos.getZ(k) + dz));
            }
            double ax = piece.stream().mapToInt(c -> c.x).average().orElse(0), az = piece.stream().mapToInt(c -> c.z).average().orElse(0);
            out.add(new Tract(piece.stream().min(java.util.Comparator.comparingDouble(c -> Math.hypot(c.x - ax, c.z - az))).orElseThrow(), piece.size()));
        }
        out.sort(java.util.Comparator.comparingInt(t -> -t.chunks()));
        return out.size() > 5 ? out.subList(0, 5) : out;
    }

    private static String regionName(dev.octocraft.world.Regions.Region r) {
        String n = r.name().startsWith("the ") ? r.name().substring(4) : r.name();
        return n.contains(r.group()) ? n : r.group() + " · " + n;
    }

    private static String regionOf(TownRecord t) { return regionOf(t.centre().getX(), t.centre().getZ()); }

    private static String regionOf(double x, double z) {
        var r = dev.octocraft.world.Regions.at(x, z);
        return r == null ? "Islands and elsewhere" : regionName(r);
    }

    private static int people(TownRecord t) {
        TownState st = ClientTowns.state(t.id());
        return st == null ? 0 : st.stats.population;
    }

    /** the camera goes to a town of the nation, wherever it lies, and that town is the one planned */
    public void jumpTo(TownRecord t) {
        inspected = -1;
        switchTown(t.id());
        TopDownCamera.INSTANCE.jumpTo(t.centre().getX() + 0.5, t.centre().getZ() + 0.5);
    }

    /** the next (or the last) region the nation has towns in: its biggest town */
    public void nextRegion(int dir) {
        List<Reach> all = regions();
        if (all.size() < 2) { notice(all.isEmpty() ? "No land" : "All your land is in " + all.getFirst().name()); return; }
        int at = 0;
        String here = regionOf(TopDownCamera.INSTANCE.focusX(), TopDownCamera.INSTANCE.focusZ());
        for (int i = 0; i < all.size(); i++) if (all.get(i).name().equals(here)) at = i;
        Reach to = all.get(Math.floorMod(at + dir, all.size()));
        boolean bare = to.towns().isEmpty();
        if (bare) jumpTo(to.lands().getFirst().at());
        else jumpTo(to.towns().getFirst());
        notice(to.name() + ": " + (bare ? "your land, no town yet" : to.towns().getFirst().name()));
    }

    /** the camera goes to the nation's land somewhere; the nearest town is the one planned */
    public void jumpTo(ChunkPos c) {
        inspected = -1;
        TopDownCamera.INSTANCE.jumpTo(c.getMiddleBlockX() + 0.5, c.getMiddleBlockZ() + 0.5);
    }

    /** the list under the town's name: every town by region; a long one is searched by typing */
    public void openTowns(double guiX, double guiY) {
        var m = dev.octocraft.client.ui.ContextMenu.create();
        for (Reach r : regions()) {
            m.header(r.name() + (r.towns().isEmpty() ? "" : " (" + r.towns().size() + ")"));
            for (TownRecord t : r.towns())
                m.item((t.id().equals(townId) ? "» " : "") + t.name(), t.tier().displayName() + ", " + people(t) + " people. Go there to build", () -> jumpTo(t));
            for (Tract l : r.lands())
                m.item(l.label(), "No town there yet. Go there to build: the nearest town does the work", () -> jumpTo(l.at()));
        }
        m.openAt(guiX, guiY);
    }

    private int[] nameButton() {
        TownRecord t = town();
        return new int[] {3, 2, Minecraft.getInstance().font.width(townLabel(t)) + 8, TOP - 5};
    }

    private static String townLabel(TownRecord t) { return (t == null ? "No town" : t.name().toUpperCase() + "  " + t.tier().displayName()) + " ▾"; }

    private int followTick;

    /**
     * The town planned follows the camera: the town whose land it is over, else the town owning the nearest site
     * within 48 blocks, else the nearest of the nation's towns. Not while a road or work is half laid out.
     */
    private void followCamera(TopDownCamera cam) {
        if (++followTick % 10 != 0 || roadStart != null || workStart != null) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) return;
        double fx = cam.focusX(), fz = cam.focusZ();
        TownState cur = state();
        if (inspected >= 0 && cur != null) {                   // the building whose panel is open keeps its town while in view
            var b = cur.building(inspected).orElse(null);
            if (b != null && Math.hypot(b.origin.getX() - fx, b.origin.getZ() - fz) < 64) return;
        }
        ChunkPos c = new ChunkPos(net.minecraft.core.BlockPos.containing(fx, 0, fz));
        TownRecord best = null;
        double bd = Double.MAX_VALUE;
        for (TownRecord t : ClientTowns.towns()) {
            if (!ClientTowns.ownsTown(mc.player.getUUID(), t) || !t.dimension().equals(mc.level.dimension())) continue;
            if (t.claims(c)) {
                switchTown(t.id());
                return;
            }
            double d = Math.hypot(t.centre().getX() - fx, t.centre().getZ() - fz);
            if (d < bd) {
                bd = d;
                best = t;
            }
        }
        Site near = null;
        double nd = 48;
        for (Site st : sites()) {
            double d = Math.hypot(st.x() - fx, st.z() - fz);
            if (d < nd && st.town().dimension().equals(mc.level.dimension())) {
                nd = d;
                near = st;
            }
        }
        if (near != null) switchTown(near.town().id());
        else if (best != null && inspected < 0) switchTown(best.id());
    }

    /** the sites list in the build menu, opened and scrolled to (J) */
    public void showSites() {
        openCategory = SITES;
        leftScroll = 0;
        for (Row r : rows())
            if (SITES.equals(r.header() == null ? null : r.cat()) && r.header() != null) leftScroll = Math.max(0, r.y() - (TOP + 18));
    }

    public void select(ResourceLocation type) {
        selected = type;
        selectedRoad = null;
        roadStart = null;
        selectedWork = null;
        workStart = null;
        if (type != null) {
            inspected = -1;
            pickVariant();
            var e = types().get(type);
            if (e != null) openCategory = e.type().category();
        }
    }

    /** true once the player picked a design with V: no more automatic design by deposit */
    private boolean manualVariant;

    /**
     * A plantation or mine shows the design of what it would make where the cursor is: the first product whose
     * deposit lies there (its recipe's "design").
     */
    private void autoVariant(BuildingTypes.Entry e) {
        if (manualVariant || hit == null) return;
        var p = e.type().production().orElse(null);
        if (p == null || p.recipeDeposits().isEmpty()) return;
        TownRecord t = town();
        if (t == null) return;
        var land = land(t);
        BlockPos c = hit.getBlockPos();
        for (BuildingType.Recipe r : p.recipes())
            if (r.design() >= 0 && r.deposit().isPresent() && land.deposit(r.deposit().get(), c.getX(), c.getZ()) > 0) {
                variant = Math.floorMod(r.design(), e.variantCount(style()));
                return;
            }
        for (BuildingType.Recipe r : p.recipes())                // no deposit here: the look of what it can make anywhere
            if (r.design() >= 0 && r.deposit().isEmpty()) {
                variant = Math.floorMod(r.design(), e.variantCount(style()));
                return;
            }
    }

    /** A random design for the next placement. */
    private void pickVariant() {
        manualVariant = false;
        var e = selected == null ? null : types().get(selected);
        int n = e == null ? 1 : e.variantCount(style());
        variant = n <= 1 ? 0 : (int) (Math.random() * n);
    }

    public void setVariant(int v) { variant = v; }

    private BuildingTemplate selectedTemplate(BuildingTypes.Entry e) { return e.template(style(), variant); }

    public void selectRoad(String road) {
        selectedRoad = road;
        selected = null;
        roadStart = null;
        selectedWork = null;
        workStart = null;
        if (road != null) {
            inspected = -1;
            openCategory = ROADS;
        }
    }

    /** picks a kind of land work to lay out (null: none) */
    public void selectWork(Earthwork.Kind k) {
        selectRoad(null);
        selectedWork = k;
        workStart = null;
        workTargetSet = false;
        if (k != null) {
            inspected = -1;
            openCategory = LAND;
        }
    }

    /** the work rectangle's far corner under the cursor (each side at most Earthwork.MAX_SIDE) */
    private int[] workEnd() {
        if (hit == null) return null;
        int ex = hit.getBlockPos().getX(), ez = hit.getBlockPos().getZ();
        if (workStart != null) {
            int m = Earthwork.MAX_SIDE - 1;
            ex = Math.max(workStart[0] - m, Math.min(workStart[0] + m, ex));
            ez = Math.max(workStart[1] - m, Math.min(workStart[1] + m, ez));
        }
        return new int[]{ex, ez};
    }

    /** the level or depth that would be sent */
    private int workValue() { return selectedWork == Earthwork.Kind.TRENCH ? workDepth : workTarget; }

    private String workProblem(int[] a, int[] b) {
        TownRecord t = town();
        if (t == null) return "Town data not loaded yet";
        if (b == null) return "Point at the ground";
        for (int x = Math.min(a[0], b[0]) >> 4; x <= Math.max(a[0], b[0]) >> 4; x++)
            for (int z = Math.min(a[1], b[1]) >> 4; z <= Math.max(a[1], b[1]) >> 4; z++)
                if (!t.claims(new ChunkPos(x, z)) && !land(t).nationLand(new ChunkPos(x, z))) return "The whole area must be on the nation's own land.";
        return null;
    }

    /** test driver: lays out a work from corner to corner with the level or depth given */
    public void orderWork(Earthwork.Kind k, int ax, int az, int bx, int bz, int value) {
        PacketDistributor.sendToServer(new dev.octocraft.network.PlaceEarthworkPayload(townId, k.ordinal(), new int[]{ax, az, bx, bz, value}));
    }

    public void setRoadWidth(int w) { roadWidth = Math.max(PlacedRoad.MIN_WIDTH, Math.min(PlacedRoad.MAX_WIDTH, w)); }

    /** Opens the info panel of a placed building (test driver). */
    public void inspect(int buildingId) {
        select(null);
        inspected = buildingId;
    }

    /** opens the jobs panel (test driver) */
    public void showJobsPanel() {
        select(null);
        inspected = JOBS_PANEL;
    }

    public void showLevelPanel() {
        select(null);
        inspected = LEVEL_PANEL;
        TownRecord t = town();
        levelPanelTier = t == null ? null : t.tier();
    }

    /** opens the town panel: happiness needs, the day's ledger, goods nothing uses (test driver too) */
    public void showTownPanel() {
        select(null);
        inspected = TOWN_PANEL;
    }

    /** the level the town was at when the Develop panel opened: once it has developed the panel closes (B1) */
    private SettlementTier levelPanelTier;
    /** a stock item armed for throwing out (shift + right-click twice), and when */
    private String discardArmed;
    private long discardArmedAt;
    /** the mouse while the HUD draws (panels drawn without it), and whether the happiness stat is hovered */
    private int lastMx, lastMy;
    private boolean happyTip;

    public ResourceLocation selected() { return selected; }

    @Override
    public String title() { return "Town planning"; }

    @Override
    public String help() {
        if (selectedRoad != null)
            return (roadStart == null ? "LMB start" : "LMB end") + "  2-5 width  Shift 45 deg  RMB/Esc cancel  WASD pan";
        if (selectedWork != null)
            return (workStart == null ? "LMB first corner" : "LMB far corner") + (selectedWork.usesHeight() ? "  +/- or wheel over panel: " + (selectedWork == Earthwork.Kind.TRENCH ? "depth" : "level") : "") + "  RMB/Esc cancel";
        return selected != null ? "LMB place  R rotate  V design  Shift keep placing  RMB/Esc cancel"
                : "LMB inspect  RMB menu  WASD pan  Q/E turn  scroll zoom  J sites  Esc/B leave";
    }

    @Override
    public void onEnter(TopDownCamera cam) {
        cam.setZoom(55);
    }

    /** the stock ledger and the name prompt lie over the view and come back to it */
    @Override
    public boolean keepsUnder(net.minecraft.client.gui.screens.Screen s) {
        return s instanceof dev.octocraft.client.StockLedgerScreen || s instanceof dev.octocraft.client.NamePromptScreen;
    }

    private TownRecord town() { return ClientTowns.town(townId).orElse(null); }

    private TownState state() { return ClientTowns.state(townId); }

    private String style() {
        TownState st = state();
        return st == null ? Defs.DEFAULT_STYLE : st.style;
    }

    private Map<ResourceLocation, BuildingTypes.Entry> types() { return BuildingTypes.client(); }

    private static Level level() { return Minecraft.getInstance().level; }

    // ================= world picking =================

    @Override
    public void tick(TopDownCamera cam) {
        followCamera(cam);
        double mx = debugCursor != null ? debugCursor[0] : mouseX, my = debugCursor != null ? debugCursor[1] : mouseY;
        hit = (debugCursor == null && isOverUi(mx, my)) ? null : cam.pick(mx, my);
        hoveredBuilding = -1;
        TownState st = state();
        if (hit != null && st != null) {
            BlockPos p = hit.getBlockPos();
            for (PlacedBuilding b : st.buildings) {
                var e = types().get(b.type);
                if (e != null && b.template(e).box(b.origin, b.rotation).isInside(p)) hoveredBuilding = b.id;
            }
            if (hoveredBuilding < 0)
                for (Earthwork w : st.works)
                    if (!w.complete && p.getX() >= w.x0 && p.getX() <= w.x1 && p.getZ() >= w.z0 && p.getZ() <= w.z1) hoveredBuilding = w.id;
            if (hoveredBuilding < 0)
                for (PlacedRoad r : st.roads)
                    for (PlacedRoad.Column c : r.columns())
                        if (c.x() == p.getX() && c.z() == p.getZ()) hoveredBuilding = r.id;
        }
    }

    /** Where the selected building would go: origin (min corner), or null. */
    private BlockPos ghostOrigin(BuildingTemplate tpl) {
        if (hit == null) return null;
        BlockPos c = hit.getBlockPos();
        // a level pad at the footprint's median ground height
        int y = Ground.padY(level(), tpl, c.getX(), c.getZ(), rotation, Ground.groundY(level(), c.getX(), c.getZ()));
        // over water (a port aimed at the harbour): stand on the water surface, not the sea bed
        int surface = level().getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.WORLD_SURFACE, c.getX(), c.getZ()) - 1;
        if (!level().getFluidState(new BlockPos(c.getX(), surface, c.getZ())).isEmpty()) y = Math.max(y, surface);
        return tpl.originCentredOn(new BlockPos(c.getX(), y, c.getZ()), rotation);
    }

    private String ghostProblem(BuildingTypes.Entry e, BlockPos origin) {
        TownRecord t = town();
        TownState st = state();
        if (t == null || st == null) return "Town data not loaded yet";
        if (origin == null) return "Point at the ground";
        String err = Placement.check(t, st, types(), e, variant, origin, rotation, land(t), dev.octocraft.client.ClientState.snapshot);
        return err != null ? err : dev.octocraft.town.TownService.ruralRange(t, e, origin);
    }

    /** Current road end under the cursor (snapped to 45 degrees with Shift). */
    private int[] roadEnd() {
        if (hit == null) return null;
        int ex = hit.getBlockPos().getX(), ez = hit.getBlockPos().getZ();
        if (roadStart != null && Screen.hasShiftDown()) {
            int dx = ex - roadStart[0], dz = ez - roadStart[1];
            double ang = Math.round(Math.atan2(dz, dx) / (Math.PI / 4)) * (Math.PI / 4);
            double len = Math.sqrt(dx * dx + dz * dz);
            ex = roadStart[0] + (int) Math.round(Math.cos(ang) * len);
            ez = roadStart[1] + (int) Math.round(Math.sin(ang) * len);
        }
        return new int[]{ex, ez};
    }

    private String roadProblem(int[] a, int[] b) {
        TownRecord t = town();
        TownState st = state();
        Defs.Road road = Defs.ROADS.client().get(selectedRoad);
        if (t == null || st == null || road == null) return "Town data not loaded yet";
        if (b == null) return "Point at the ground";
        String tech = dev.octocraft.world.tech.TechService.refusal(dev.octocraft.client.ClientState.snapshot, dev.octocraft.client.ClientState.myNation(), "road:" + selectedRoad, road.name());
        if (tech != null) return tech;
        return Placement.checkRoad(t, st, types(), road, a[0], a[1], b[0], b[1], roadWidth, land(t));
    }

    /** the placement rules' view: the town's nation's territory (from the strategic snapshot) and the loaded terrain */
    private static Placement.Land land(TownRecord t) {
        var claims = dev.octocraft.client.ClientState.snapshot.claims;
        UUID nation = t.nation();
        return Placement.land(level(), c -> nation != null && nation.equals(claims.get(c.toLong())));
    }

    // ================= input =================

    @Override
    public boolean mouseClicked(double mx, double my, int button, TopDownCamera cam) {
        if (clickPanels(mx, my, button)) return true;
        TownState st = state();
        if (selectedWork != null) {
            if (button == GLFW.GLFW_MOUSE_BUTTON_RIGHT) {
                if (workStart != null) workStart = null;
                else selectedWork = null;
                return true;
            }
            int[] end = workEnd();
            if (button == GLFW.GLFW_MOUSE_BUTTON_LEFT && end != null) {
                if (workStart == null) {
                    workStart = end;
                    if (!workTargetSet) workTarget = Ground.groundY(level(), end[0], end[1]);
                } else {
                    String problem = workProblem(workStart, end);
                    if (problem != null) notice(problem);
                    else {
                        orderWork(selectedWork, workStart[0], workStart[1], end[0], end[1], workValue());
                        workStart = null;
                        workTargetSet = false;
                    }
                }
                return true;
            }
            return false;
        }
        if (selectedRoad != null) {
            if (button == GLFW.GLFW_MOUSE_BUTTON_RIGHT) {
                if (roadStart != null) roadStart = null;
                else selectedRoad = null;
                return true;
            }
            int[] end = roadEnd();
            if (button == GLFW.GLFW_MOUSE_BUTTON_LEFT && end != null) {
                if (roadStart == null) {
                    roadStart = end;
                } else {
                    String problem = roadProblem(roadStart, end);
                    if (problem != null) notice(problem);
                    else {
                        PacketDistributor.sendToServer(new PlaceRoadPayload(townId, selectedRoad,
                                new int[]{roadStart[0], roadStart[1], end[0], end[1], roadWidth}));
                        roadStart = end;   // chain the next segment from here
                    }
                }
                return true;
            }
            return false;
        }
        if (selected != null) {
            if (button == GLFW.GLFW_MOUSE_BUTTON_RIGHT) {
                selected = null;
                return true;
            }
            var e = types().get(selected);
            if (button == GLFW.GLFW_MOUSE_BUTTON_LEFT && e != null) {
                BlockPos origin = ghostOrigin(selectedTemplate(e));
                String problem = ghostProblem(e, origin);
                if (problem != null) notice(problem);
                else {
                    PacketDistributor.sendToServer(new PlaceBuildingPayload(townId, selected, variant, origin, rotation.ordinal()));
                    if (!Screen.hasShiftDown()) selected = null;
                    else pickVariant();
                }
                return true;
            }
            return false;
        }
        if (button == GLFW.GLFW_MOUSE_BUTTON_LEFT) {
            inspected = hoveredBuilding;
            return true;
        }
        if (button == GLFW.GLFW_MOUSE_BUTTON_RIGHT && hoveredBuilding >= 0 && st != null) {
            long now = level().getGameTime();
            if (confirmRemove == hoveredBuilding && now < confirmUntil) {      // a quick second right click still removes it
                dev.octocraft.client.ui.UiOverlay.close();
                PacketDistributor.sendToServer(new RemoveBuildingPayload(townId, hoveredBuilding));
                confirmRemove = -1;
                inspected = -1;
            } else {
                confirmRemove = hoveredBuilding;
                confirmUntil = now + 60;
                buildingMenu(st, hoveredBuilding, mx, my);
            }
            return true;
        }
        return false;
    }

    /** what the top bar's figures mean, in their order there (happiness has its own panel) */
    private static final String[] STAT_TIPS = {
            "People / homes for them. Full homes stop growth: build houses. Bonded people work but don't count toward the town's level",
            "Workers employed / jobs open. Fewer workers than jobs: some buildings run short-handed",
            "",
            "Goods in the warehouses / room for them. When full, production stops: build storage",
            "Construction sites still being built",
            "Steam power used / made, in horsepower. Machines without power stand idle: build engines and give them coal",
            "Food in stock and what the people eat a minute. Hunger makes them unhappy and then they leave"};

    /** the "Find" button in the build list's title (virtual units) */
    private int[] findButton() { return new int[]{LEFT_W - 46, TOP + 2, 40, 12}; }

    /**
     * A searchable list of every building the town may place, by category; picking one selects it to place, as a
     * click in the build list does. Locked ones (the town is too small) are greyed with the reason.
     */
    void openFind(double guiX, double guiY) {
        TownRecord t = town();
        List<dev.octocraft.client.ui.Choice<ResourceLocation>> all = new ArrayList<>();
        Map<String, List<BuildingTypes.Entry>> byCat = new LinkedHashMap<>();
        for (String cat : categories(byCat)) {
            List<BuildingTypes.Entry> list = byCat.get(cat);
            if (list == null) continue;
            for (var e : list) {
                boolean ok = t == null || t.tier().ordinal() >= e.type().minTier().ordinal();
                String c = cat.replace('_', ' ');
                String tech = dev.octocraft.world.tech.TechService.refusal(dev.octocraft.client.ClientState.snapshot, dev.octocraft.client.ClientState.myNation(), "building:" + e.id().getPath(), e.type().name());
                all.add(new dev.octocraft.client.ui.Choice<>(e.id(), e.type().name() + "  · " + c, ok && tech == null,
                        !ok ? "Needs a " + e.type().minTier().displayName() : tech));
            }
        }
        dev.octocraft.client.ui.Dropdown.openList((int) guiX, (int) guiY, 160, (int) guiY, all, selected, this::select);
    }

    /** a placed building's menu (a right click on it): look at it, name it, pause it, remove it */
    private void buildingMenu(TownState st, int id, double mx, double my) {
        String what = label(st, id);
        var placed = st.building(id).orElse(null);
        var m = dev.octocraft.client.ui.ContextMenu.titled(what)
                .item("Inspect", "Its panel: workers, production, stock (or left-click it)", () -> inspected = id);
        if (placed != null) {
            m.item("Rename…", () -> {
                Minecraft mc = Minecraft.getInstance();
                mc.setScreen(new dev.octocraft.client.NamePromptScreen(mc.screen, Component.literal("Name this building"),
                        Component.literal("blank = its type's name"), placed.name, 0, dev.octocraft.town.TownService.BUILDING_NAME_MAX,
                        v -> PacketDistributor.sendToServer(new TownOpPayload(townId, TownOpPayload.RENAME, id, 0, 0, v))));
            });
            var e = types().get(placed.type);
            if (placed.complete && e != null && e.type().production().isPresent())
                m.item(placed.paused ? "Resume work" : "Pause work", placed.paused ? "Its workers go back to work"
                                : "Its workers stop and its inputs stay in stock",
                        () -> PacketDistributor.sendToServer(new TownOpPayload(townId, TownOpPayload.PAUSE, id, 0, placed.paused ? 0 : 1, "")));
        }
        m.separator().item("Remove", "Pull it down", () -> {
            PacketDistributor.sendToServer(new RemoveBuildingPayload(townId, id));
            confirmRemove = -1;
            if (inspected == id) inspected = -1;
        });
        m.openAt(mx, my);
    }

    private String label(TownState st, int id) {
        var b = st.building(id);
        if (b.isPresent()) return b.get().label(name(b.get().type));
        var wk = st.work(id);
        if (wk.isPresent()) return wk.get().kind.label.toLowerCase();
        var r = st.road(id);
        if (r.isPresent()) {
            Defs.Road road = Defs.ROADS.client().get(r.get().type);
            return road == null ? "road" : road.name().toLowerCase();
        }
        return "it";
    }

    @Override
    public boolean keyPressed(int key, int scanCode, int modifiers, TopDownCamera cam) {
        if (key == GLFW.GLFW_KEY_PAGE_UP || key == GLFW.GLFW_KEY_PAGE_DOWN) {     // from colony to colony
            nextRegion(key == GLFW.GLFW_KEY_PAGE_DOWN ? 1 : -1);
            return true;
        }
        if (key == GLFW.GLFW_KEY_J) {
            showSites();
            return true;
        }
        if (key == GLFW.GLFW_KEY_F) {                            // find a building by name
            var win = Minecraft.getInstance().getWindow();
            var mh = Minecraft.getInstance().mouseHandler;
            openFind(mh.xpos() * win.getGuiScaledWidth() / win.getScreenWidth(), mh.ypos() * win.getGuiScaledHeight() / win.getScreenHeight());
            return true;
        }
        if (key == GLFW.GLFW_KEY_V && selected != null) {
            var e = types().get(selected);
            int n = e == null ? 1 : e.variantCount(style());
            variant = Math.floorMod(variant + (Screen.hasShiftDown() ? -1 : 1), n);
            manualVariant = true;
            return true;
        }
        if (key == GLFW.GLFW_KEY_R && selected != null) {
            rotation = rotation.getRotated(Screen.hasShiftDown() ? Rotation.COUNTERCLOCKWISE_90 : Rotation.CLOCKWISE_90);
            return true;
        }
        if (selectedWork != null && selectedWork.usesHeight() && (key == GLFW.GLFW_KEY_EQUAL || key == GLFW.GLFW_KEY_KP_ADD
                || key == GLFW.GLFW_KEY_MINUS || key == GLFW.GLFW_KEY_KP_SUBTRACT)) {
            stepWork(key == GLFW.GLFW_KEY_EQUAL || key == GLFW.GLFW_KEY_KP_ADD ? 1 : -1);
            return true;
        }
        if (selectedRoad != null && key >= GLFW.GLFW_KEY_2 && key <= GLFW.GLFW_KEY_5) {
            setRoadWidth(key - GLFW.GLFW_KEY_0);
            return true;
        }
        if (key == GLFW.GLFW_KEY_ESCAPE && (selected != null || selectedRoad != null || selectedWork != null || inspected != -1)) {
            if (roadStart != null) roadStart = null;
            else if (workStart != null) workStart = null;
            else {
                select(null);
                inspected = -1;
            }
            return true;
        }
        return false;
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double delta, TopDownCamera cam) {
        if (my / ui() > vh() - BOTTOM) {                      // the stockpile strip: sideways
            stockScroll = Math.max(0, Math.min(maxStockScroll(), stockScroll - (int) Math.signum(delta) * 3));
            return true;
        }
        if (mx / ui() < LEFT_W && my / ui() > TOP) {          // scroll the build menu when it overflows
            leftScroll = Math.max(0, Math.min(maxLeftScroll(), leftScroll - (int) Math.signum(delta) * ROW * 2));
            return true;
        }
        if (rightPanelVisible() && mx / ui() > vw() - RIGHT_W && my / ui() > TOP && my / ui() < vh() - BOTTOM) {
            rightScroll = Math.max(0, Math.min(maxRightScroll(), rightScroll - (int) Math.signum(delta) * 20));
            return true;
        }
        return isOverUi(mx, my);   // no zooming while scrolling over panels
    }

    /**
     * The HUD is laid out in virtual units, scaled so the screen is always at least ~640 units wide
     * (at 1080p with GUI scale 4 the plain GUI would only be 480 wide and the panels would cover the map).
     */
    public static float ui() {
        var win = Minecraft.getInstance().getWindow();
        int gs = Math.max(1, (int) win.getGuiScale());
        int px = Math.max(1, Math.min(gs, win.getWidth() / 640));
        return px / (float) gs;
    }

    static int vw() { return (int) (Minecraft.getInstance().getWindow().getGuiScaledWidth() / ui()); }

    static int vh() { return (int) (Minecraft.getInstance().getWindow().getGuiScaledHeight() / ui()); }

    @Override
    public boolean isOverUi(double guiX, double guiY) {
        double mx = guiX / ui(), my = guiY / ui();
        int w = vw(), h = vh();
        if (my < TOP || my > h - BOTTOM) return true;
        if (mx < LEFT_W) return true;
        return rightPanelVisible() && mx > w - RIGHT_W;
    }

    /** test driver: scroll the right panel to the end (or back to the top) */
    public void scrollRightToEnd(boolean end) { rightScroll = end ? maxRightScroll() : 0; }

    /** test driver: the right panel's content height and how far it scrolls */
    public String rightScrollInfo() { return "content " + rightContent + " max " + maxRightScroll() + " at " + rightScroll; }

    /** goods scrolled off the left of the stockpile strip; how many can be; how many fit */
    private int stockScroll;

    private int stockFits() { return Math.max(1, (vw() - stockStart(Minecraft.getInstance().font)) / STOCK_STEP); }

    private int maxStockScroll() {
        TownState st = state();
        return st == null ? 0 : Math.max(0, st.stockpile.size() + st.kept.size() - stockFits());
    }

    /** the strip's bar: its left end and width, along the strip's bottom */
    private int[] stockBar() {
        int x = stockStart(Minecraft.getInstance().font), w = vw() - x - 4, all = maxStockScroll() + stockFits();
        int len = Math.max(16, w * stockFits() / Math.max(1, all));
        return new int[] {x, w, x + (w - len) * stockScroll / Math.max(1, maxStockScroll()), len};
    }

    private void dragStock(double mx) {
        int[] b = stockBar();
        stockScroll = Math.max(0, Math.min(maxStockScroll(), (int) Math.round((mx - b[0] - b[3] / 2.0) / Math.max(1, b[1] - b[3]) * maxStockScroll())));
    }

    private int maxRightScroll() { return Math.max(0, rightContent + 8 - (vh() - BOTTOM - TOP)); }

    /** a slider: track from y0 to y1 at x, content scrolled by {@code scroll} of {@code max}; returns the thumb {y, height} */
    private static int[] thumb(int y0, int y1, int scroll, int max) {
        int track = y1 - y0;
        int h = Math.max(14, track * track / (track + max));
        return new int[]{y0 + (track - h) * scroll / Math.max(1, max), h};
    }

    private static void drawBar(GuiGraphics g, int x, int y0, int y1, int scroll, int max, boolean active) {
        g.fill(x, y0, x + BAR_W, y1, 0xFF1E150F);
        int[] t = thumb(y0, y1, scroll, max);
        g.fill(x, t[0], x + BAR_W, t[0] + t[1], active ? AMBER : EDGE);
        g.fill(x + 1, t[0] + 1, x + BAR_W - 1, t[0] + t[1] - 1, active ? AMBER : KHAKI);
    }

    /** where on a track a drag at {@code my} puts the scroll (the thumb centred under the cursor) */
    private static int dragTo(int y0, int y1, int max, double my) {
        int[] t = thumb(y0, y1, 0, max);
        int track = y1 - y0 - t[1];
        if (track <= 0) return 0;
        return (int) Math.max(0, Math.min(max, Math.round((my - y0 - t[1] / 2.0) * max / track)));
    }

    private int leftBarY0() { return TOP + 18; }

    private int rightBarY0() { return TOP + 2; }

    @Override
    public boolean mouseDragged(double guiX, double guiY, int button, TopDownCamera cam) {
        if (dragging == 0 || button != GLFW.GLFW_MOUSE_BUTTON_LEFT) return false;
        double my = guiY / ui();
        int h = vh();
        if (dragging == 3) dragStock(guiX / ui());
        else if (dragging == 1) leftScroll = dragTo(leftBarY0(), h - BOTTOM - 2, maxLeftScroll(), my);
        else rightScroll = dragTo(rightBarY0(), h - BOTTOM - 2, maxRightScroll(), my);
        return true;
    }

    @Override
    public void mouseReleased(double guiX, double guiY, int button, TopDownCamera cam) {
        dragging = 0;
    }

    private boolean rightPanelVisible() { return selected != null || selectedRoad != null || selectedWork != null || inspected != -1; }

    /** raises or lowers the work's level (or deepens the trench) */
    private void stepWork(int d) {
        if (selectedWork == Earthwork.Kind.TRENCH) workDepth = Math.max(1, Math.min(Earthwork.MAX_DEPTH, workDepth + d));
        else {
            if (!workTargetSet && hit != null && workStart == null) workTarget = Ground.groundY(level(), hit.getBlockPos().getX(), hit.getBlockPos().getZ());
            workTarget += d;
            workTargetSet = true;
        }
    }

    /** The "Develop" button in the top bar (virtual coordinates). */
    private int[] developButton(Font f, int w) {
        TownRecord t = town();
        if (t == null || t.tier().next() == null) return null;
        String label = "DEVELOP > " + t.tier().next().displayName();
        int bw = f.width(label) + 12;
        return new int[]{w - bw - 4, 3, bw, TOP - 6};
    }

    /** The "Jobs" button in the top bar, left of Develop (virtual coordinates). */
    private int[] jobsButton(Font f, int w) {
        int[] dev = developButton(f, w);
        int bw = f.width("JOBS") + 12;
        return new int[]{(dev != null ? dev[0] : w) - bw - 4, 3, bw, TOP - 6};
    }

    /** The "Town" button (happiness, ledger, unused goods), left of Jobs. */
    private int[] townButton(Font f, int w) {
        int[] jobs = jobsButton(f, w);
        int bw = f.width("TOWN") + 12;
        return new int[]{jobs[0] - bw - 4, 3, bw, TOP - 6};
    }

    /** a building order button in the right panel: pause, a line's cap, discarding the unused goods */
    private record OpButton(int[] rect, int op, int building, int line, int value, String item) {}
    private final List<OpButton> opButtons = new ArrayList<>();
    /** the "stop at" steps a line's cap goes through (0 = no cap) */
    private static final int[] CAPS = {0, 32, 64, 128, 256, 512, 1000, 2000, 5000, 10000, 25000};

    private static int capStep(int cap, int dir) {
        int i = 0;
        while (i < CAPS.length - 1 && CAPS[i] < cap) i++;
        if (CAPS[i] != cap && dir < 0) return CAPS[Math.max(0, i - 1)];
        return CAPS[Math.max(0, Math.min(CAPS.length - 1, i + dir))];
    }

    /** clickable parts of the jobs panel, filled while drawing: rect, job key, action (-1 less, +1 more, 0 auto/fix) */
    private record JobButton(int[] rect, String job, int action) {}
    private final List<JobButton> jobButtons = new ArrayList<>();
    /** the arrows that step a production line through its products ({@code dir} -1 / +1) */
    private record LineButton(int[] rect, int building, int line, int dir) {}
    private record LevelButton(int[] rect, int building, String item, int level) {}
    private final List<LevelButton> levelButtons = new ArrayList<>();
    private final List<LineButton> lineButtons = new ArrayList<>();

    private int lastLevelButtonY = -1;

    /** The Develop confirm button inside the level panel. */
    private int[] levelPanelButton(int w, int h) {
        int y = lastLevelButtonY >= 0 ? lastLevelButtonY : h - BOTTOM - 26;
        return new int[]{w - RIGHT_W + 6, y, RIGHT_W - 12, 16};
    }

    private static boolean inside(int[] r, double x, double y) {
        return r != null && x >= r[0] && x < r[0] + r[2] && y >= r[1] && y < r[1] + r[3];
    }

    private boolean clickPanels(double guiX, double guiY, int button) {
        if (!isOverUi(guiX, guiY)) return false;
        double mx = guiX / ui(), my = guiY / ui();
        int w = vw(), h = vh();
        Font f = Minecraft.getInstance().font;
        if (button == GLFW.GLFW_MOUSE_BUTTON_LEFT && inside(nameButton(), mx, my)) {
            openTowns(3 * ui(), TOP * ui());
            return true;
        }
        if (button == GLFW.GLFW_MOUSE_BUTTON_LEFT && inside(findButton(), mx, my)) {
            int[] fb = findButton();
            openFind(fb[0] * ui(), (fb[1] + fb[3]) * ui());
            return true;
        }
        if (button == GLFW.GLFW_MOUSE_BUTTON_LEFT && my > TOP && my < h - BOTTOM) {
            if (maxLeftScroll() > 0 && mx >= LEFT_W - BAR_W - 2 && mx < LEFT_W) {
                dragging = 1;
                leftScroll = dragTo(leftBarY0(), h - BOTTOM - 2, maxLeftScroll(), my);
                return true;
            }
            if (rightPanelVisible() && maxRightScroll() > 0 && mx >= w - BAR_W - 2) {
                dragging = 2;
                rightScroll = dragTo(rightBarY0(), h - BOTTOM - 2, maxRightScroll(), my);
                return true;
            }
        }
        if (inside(townButton(f, w), mx, my)) {
            if (inspected == TOWN_PANEL) inspected = -1;
            else showTownPanel();
            return true;
        }
        if ((inspected >= 0 || inspected == TOWN_PANEL || inspected == JOBS_PANEL) && mx > w - RIGHT_W) {
            for (OpButton ob : opButtons)
                if (inside(ob.rect(), mx, my)) {
                    if (ob.op() == TownOpPayload.RENAME) {                              // C8: ask for the name
                        Minecraft mc = Minecraft.getInstance();
                        int id = ob.building();
                        mc.setScreen(new dev.octocraft.client.NamePromptScreen(mc.screen, Component.literal("Name this building"),
                                Component.literal("blank = its type's name"), ob.item(), 0, dev.octocraft.town.TownService.BUILDING_NAME_MAX,
                                v -> PacketDistributor.sendToServer(new TownOpPayload(townId, TownOpPayload.RENAME, id, 0, 0, v))));
                        return true;
                    }
                    if (ob.op() == TownOpPayload.DISCARD && ob.item().isEmpty()) {     // every unused good
                        TownState st = state();
                        if (st != null) for (String k : unused(st))
                            PacketDistributor.sendToServer(new TownOpPayload(townId, ob.op(), 0, 0, 0, k));
                    } else PacketDistributor.sendToServer(new TownOpPayload(townId, ob.op(), ob.building(), ob.line(), ob.value(), ob.item()));
                    return true;
                }
        }
        if (inside(jobsButton(f, w), mx, my)) {
            inspected = inspected == JOBS_PANEL ? -1 : JOBS_PANEL;
            if (inspected == JOBS_PANEL) { selected = null; selectedRoad = null; roadStart = null; selectedWork = null; workStart = null; }
            return true;
        }
        if (inspected == JOBS_PANEL && mx > w - RIGHT_W) {
            TownState st = state();
            for (JobButton jb : jobButtons) {
                if (!inside(jb.rect(), mx, my) || st == null) continue;
                int on = st.workers(jb.job());
                int count = jb.action() == 0 ? (st.assigned.containsKey(jb.job()) ? -1 : on) : Math.max(0, on + jb.action());
                PacketDistributor.sendToServer(new dev.octocraft.network.SetJobPayload(townId, jb.job(), count));
                return true;
            }
            return true;
        }
        if (inspected >= 0 && mx > w - RIGHT_W) {
            for (LineButton lb : lineButtons)
                if (inside(lb.rect(), mx, my)) {
                    stepLine(lb.building(), lb.line(), lb.dir());
                    return true;
                }
            for (LevelButton lb : levelButtons)
                if (inside(lb.rect(), mx, my)) {
                    PacketDistributor.sendToServer(new dev.octocraft.network.SetSiteLevelPayload(townId, lb.building(), lb.item(), lb.level()));
                    return true;
                }
        }
        if (inside(developButton(f, w), mx, my)) {
            if (inspected == LEVEL_PANEL) inspected = -1;
            else showLevelPanel();
            return true;
        }
        if (inspected == LEVEL_PANEL && inside(levelPanelButton(w, h), mx, my)) {
            PacketDistributor.sendToServer(new DevelopPayload(townId));
            return true;
        }
        if (selectedWork != null && mx > w - RIGHT_W) {          // level / depth buttons
            for (int[] b : workButtons)
                if (inside(b, mx, my)) stepWork(b[4]);
            return true;
        }
        if (selectedRoad != null && mx > w - RIGHT_W) {          // width buttons
            for (int[] r : roadWidthButtons)
                if (inside(r, mx, my)) setRoadWidth(r[4]);
            return true;
        }
        if (mx < LEFT_W && my >= TOP + 16 && my <= h - BOTTOM) {          // not the strip below it
            for (Row r : rows()) {
                if (my < r.y || my >= r.y + ROW) continue;
                if (r.header != null) {
                    openCategory = r.cat.equals(openCategoryOrFirst()) ? "" : r.cat;
                    leftScroll = 0;
                }
                if (r.type != null) select(r.type.equals(selected) ? null : r.type);
                if (r.road != null && r.road.startsWith(SITE_ROW)) {
                    Site x = site(r.road);
                    if (x != null) flyTo(x);
                } else if (r.road != null && r.road.startsWith(WORK_ROW)) {
                    Earthwork.Kind k = Earthwork.Kind.valueOf(r.road.substring(WORK_ROW.length()));
                    selectWork(k == selectedWork ? null : k);
                } else if (r.road != null) selectRoad(r.road.equals(selectedRoad) ? null : r.road);
                return true;
            }
            return true;
        }
        if (my > h - BOTTOM) {                                    // stockpile: left = a stack, right = one
            TownState st = state();
            if (st == null) return true;
            int from = stockStart(f), x = from - stockScroll * STOCK_STEP;
            if (button == GLFW.GLFW_MOUSE_BUTTON_LEFT && maxStockScroll() > 0 && mx >= from && my >= h - 4) {
                dragging = 3;
                dragStock(mx);
                return true;
            }
            if (mx < STOCK_X - 2) {
                Minecraft mc = Minecraft.getInstance();
                mc.setScreen(new dev.octocraft.client.StockLedgerScreen(mc.screen, townId));
                return true;
            }
            if (mx < from) return true;
            for (var e : st.stockpile.entrySet()) {
                if (mx >= x && mx < x + STOCK_STEP) {
                    Item item = TownState.item(e.getKey());
                    if (button == GLFW.GLFW_MOUSE_BUTTON_LEFT && net.minecraft.client.gui.screens.Screen.hasControlDown()) {
                        boolean never = !st.neverSpend.contains(e.getKey());     // C21: toggle the never-spend list
                        PacketDistributor.sendToServer(new TownOpPayload(townId, TownOpPayload.NEVER_SPEND, 0, 0, never ? 1 : 0, e.getKey()));
                        notice((never ? "Never spending " : "May spend ") + new ItemStack(item).getHoverName().getString() + " on building supplies");
                        return true;
                    }
                    if (button == GLFW.GLFW_MOUSE_BUTTON_RIGHT && net.minecraft.client.gui.screens.Screen.hasShiftDown()) {
                        long now = level().getGameTime();             // shift + right-click twice: throw it all out
                        if (e.getKey().equals(discardArmed) && now - discardArmedAt < 60) {
                            PacketDistributor.sendToServer(new TownOpPayload(townId,
                                    TownOpPayload.DISCARD, 0, 0, 0, e.getKey()));
                            discardArmed = null;
                        } else {
                            discardArmed = e.getKey();
                            discardArmedAt = now;
                            notice("Shift + right-click again to throw out all " + e.getValue() + " " + new ItemStack(item).getHoverName().getString());
                        }
                        return true;
                    }
                    PacketDistributor.sendToServer(new WithdrawPayload(townId, BuiltInRegistries.ITEM.getKey(item),
                            button == GLFW.GLFW_MOUSE_BUTTON_RIGHT ? 1 : item.getDefaultMaxStackSize()));
                    return true;
                }
                x += STOCK_STEP;
            }
            for (int i = 0; i < st.kept.size(); i++) {             // kept whole (worn tools...): taken as they are
                if (mx >= x && mx < x + STOCK_STEP) {
                    PacketDistributor.sendToServer(new WithdrawPayload(townId, BuiltInRegistries.ITEM.getKey(st.kept.get(i).getItem()), -1 - i));
                    return true;
                }
                x += STOCK_STEP;
            }
        }
        return true;
    }

    private void notice(String s) {
        ClientTowns.notice = s;
        ClientTowns.noticeTime = level().getGameTime();
    }

    // ================= world rendering =================

    @Override
    public void renderWorld(RenderLevelStageEvent event, TopDownCamera cam) {
        TownRecord t = town();
        TownState st = state();
        if (t == null) return;
        PoseStack pose = event.getPoseStack();
        Vec3 c = event.getCamera().getPosition();
        pose.pushPose();
        pose.translate(-c.x, -c.y, -c.z);
        drawClaims(pose, t);
        Level level = level();
        if (st != null) {
            for (PlacedBuilding b : st.buildings) {
                var e = types().get(b.type);
                if (e == null) continue;
                BuildingTemplate tpl = b.template(e);
                AABB box = AABB.of(tpl.box(b.origin, b.rotation)).inflate(0.02);
                boolean hl = b.id == hoveredBuilding || b.id == inspected;
                if (!b.complete) {
                    WorldGfx.box(pose, box, 1f, 0.65f, 0.2f, hl ? 1f : 0.8f);
                    for (int i = b.step; i < tpl.steps(); i++) {
                        var s = tpl.worldState(i, b.rotation);
                        if (!s.isAir()) WorldGfx.ghost(pose, s, tpl.worldPos(i, b.origin, b.rotation), 0.75f, 0.85f, 1f, 0.28f);
                    }
                } else if (hl) {
                    WorldGfx.box(pose, box, 1f, 1f, 0.9f, 1f);
                }
            }
            for (PlacedRoad r : st.roads) {
                Defs.Road road = Defs.ROADS.client().get(r.type);
                if (road == null) continue;
                boolean hl = r.id == hoveredBuilding || r.id == inspected;
                List<PlacedRoad.Column> cols = r.columns();
                for (int i = r.complete ? cols.size() : r.step; i < cols.size(); i++) {
                    var col = cols.get(i);
                    BlockPos p = new BlockPos(col.x(), r.profile != null ? r.profile[Math.min(r.profile.length - 1, r.sampleOf(col.x(), col.z()))] : Ground.groundY(level, col.x(), col.z()), col.z());
                    WorldGfx.plate(pose, road.blockFor(col.edge(), r.width).defaultBlockState(), p, 1f, 0.8f, 0.55f, 0.7f);
                }
                if (hl) for (var col : cols) {
                    int y = Ground.groundY(level, col.x(), col.z());
                    WorldGfx.box(pose, new AABB(col.x(), y + 1.01, col.z(), col.x() + 1, y + 1.02, col.z() + 1), 1f, 1f, 0.9f, 0.9f);
                }
            }
        }
        if (st != null)
            for (Earthwork w : st.works) {
                if (w.complete) continue;
                boolean hl = w.id == hoveredBuilding || w.id == inspected;
                workOutline(pose, level, w.x0, w.z0, w.x1, w.z1, w.kind == Earthwork.Kind.TRENCH || !w.kind.usesHeight() ? null : w.target,
                        hl ? 1f : 0.9f, hl ? 1f : 0.7f, hl ? 0.9f : 0.3f);
            }
        if (selectedWork != null) {
            int[] end = workEnd();
            if (end != null) {
                int[] a = workStart != null ? workStart : end;
                boolean ok = workProblem(a, end) == null;
                Integer lvl = selectedWork.usesHeight() && selectedWork != Earthwork.Kind.TRENCH
                        ? (workTargetSet || workStart != null ? workTarget : Ground.groundY(level, end[0], end[1])) : null;
                workOutline(pose, level, Math.min(a[0], end[0]), Math.min(a[1], end[1]), Math.max(a[0], end[0]), Math.max(a[1], end[1]), lvl,
                        ok ? 0.55f : 1f, ok ? 1f : 0.45f, ok ? 0.55f : 0.4f);
            }
        }
        if (selected != null) {
            var e = types().get(selected);
            if (e != null) {
                autoVariant(e);
                BuildingTemplate tpl = selectedTemplate(e);
                BlockPos origin = ghostOrigin(tpl);
                if (origin != null) {
                    boolean ok = ghostProblem(e, origin) == null;
                    float r = ok ? 0.55f : 1f, g = ok ? 1f : 0.45f, b = ok ? 0.55f : 0.4f;
                    for (int i = 0; i < tpl.steps(); i++) {
                        var s = tpl.worldState(i, rotation);
                        if (!s.isAir()) WorldGfx.ghost(pose, s, tpl.worldPos(i, origin, rotation), r, g, b, 0.6f);
                    }
                    WorldGfx.box(pose, AABB.of(tpl.box(origin, rotation)).inflate(0.03), r, g, b, 1f);
                }
            }
        }
        if (selectedRoad != null) {
            Defs.Road road = Defs.ROADS.client().get(selectedRoad);
            int[] end = roadEnd();
            if (road != null && end != null) {
                int[] start = roadStart != null ? roadStart : end;
                boolean ok = roadStart == null || roadProblem(roadStart, end) == null;
                float r = ok ? 0.55f : 1f, g = ok ? 1f : 0.45f, b = ok ? 0.55f : 0.4f;
                for (var col : PlacedRoad.columns(start[0], start[1], end[0], end[1], road.widthFor(roadWidth))) {
                    BlockPos p = new BlockPos(col.x(), Ground.groundY(level, col.x(), col.z()), col.z());
                    WorldGfx.plate(pose, road.blockFor(col.edge(), road.widthFor(roadWidth)).defaultBlockState(), p, r, g, b, 0.85f);
                }
            }
        }
        WorldGfx.flush();
        pose.popPose();
    }

    /** a work's rectangle: its edge along the ground, and the level it works to as a flat frame */
    private void workOutline(PoseStack pose, Level level, int x0, int z0, int x1, int z1, Integer lvl, float r, float g, float b) {
        for (int x = x0; x <= x1; x++)
            for (int z : new int[]{z0, z1}) {
                int y = Ground.groundY(level, x, z);
                WorldGfx.box(pose, new AABB(x, y + 1.01, z, x + 1, y + 1.03, z + 1), r, g, b, 0.9f);
            }
        for (int z = z0 + 1; z < z1; z++)
            for (int x : new int[]{x0, x1}) {
                int y = Ground.groundY(level, x, z);
                WorldGfx.box(pose, new AABB(x, y + 1.01, z, x + 1, y + 1.03, z + 1), r, g, b, 0.9f);
            }
        if (lvl != null) WorldGfx.box(pose, new AABB(x0, lvl + 1.0, z0, x1 + 1, lvl + 1.02, z1 + 1), r, g, b, 1f);
    }

    /** Town border: a line along the edge of the claimed chunks, following the terrain. */
    private void drawClaims(PoseStack pose, TownRecord t) {
        Level level = level();
        for (ChunkPos cp : t.claims()) {
            int x0 = cp.getMinBlockX(), z0 = cp.getMinBlockZ();
            if (!t.claims(new ChunkPos(cp.x, cp.z - 1))) edge(pose, level, x0, z0, 1, 0);
            if (!t.claims(new ChunkPos(cp.x, cp.z + 1))) edge(pose, level, x0, z0 + 16, 1, 0);
            if (!t.claims(new ChunkPos(cp.x - 1, cp.z))) edge(pose, level, x0, z0, 0, 1);
            if (!t.claims(new ChunkPos(cp.x + 1, cp.z))) edge(pose, level, x0 + 16, z0, 0, 1);
        }
    }

    private void edge(PoseStack pose, Level level, int x, int z, int dx, int dz) {
        double prevY = Ground.groundY(level, x, z) + 1.08;
        for (int i = 0; i < 16; i++) {
            int nx = x + dx * (i + 1), nz = z + dz * (i + 1);
            double y = Ground.groundY(level, nx - (dx > 0 ? 1 : 0), nz - (dz > 0 ? 1 : 0)) + 1.08;
            WorldGfx.line(pose, x + dx * i, prevY, z + dz * i, nx, y, nz, 0.85f, 0.8f, 0.6f, 0.9f);
            prevY = y;
        }
    }

    // ================= HUD =================

    private record Row(int y, String header, String cat, ResourceLocation type, String road, int count) {}

    static final String ROADS = "roads", LAND = "land", WORK_ROW = "work:", SITES = "sites", SITE_ROW = "site:";

    private List<String> categories(Map<String, List<BuildingTypes.Entry>> byCat) {
        List<String> cats = new ArrayList<>(CATEGORY_ORDER);
        TownRecord town = town();
        TownState state = state();
        // culture buildings and landmarks only for the towns of their culture (the server refuses the rest too)
        String culture = town == null || state == null ? null : Placement.culture(town, state, dev.octocraft.client.ClientState.snapshot);
        for (var e : types().values()) {
            if (!e.type().placeable()) continue;
            if (!e.type().allowedFor(culture) || dev.octocraft.world.tech.TechService.gone("building:" + e.id().getPath())) continue;
            if (!cats.contains(e.type().category())) cats.add(e.type().category());
            byCat.computeIfAbsent(e.type().category(), k -> new ArrayList<>()).add(e);
        }
        cats.removeIf(c -> !byCat.containsKey(c));
        for (var list : byCat.values()) list.sort((a, b) -> {
            int t = a.type().minTier().ordinal() - b.type().minTier().ordinal();
            return t != 0 ? t : a.type().name().compareTo(b.type().name());
        });
        if (!Defs.ROADS.client().isEmpty()) cats.add(ROADS);
        cats.add(LAND);
        cats.add(SITES);
        return cats;
    }

    private String openCategoryOrFirst() {
        if (openCategory != null) return openCategory;
        List<String> cats = categories(new LinkedHashMap<>());
        return cats.isEmpty() ? "" : cats.getFirst();
    }

    /** The build menu: one header per category, only the open category lists its entries. */
    private List<Row> rows() {
        Map<String, List<BuildingTypes.Entry>> byCat = new LinkedHashMap<>();
        List<String> cats = categories(byCat);
        String open = openCategory != null ? openCategory : (cats.isEmpty() ? "" : cats.getFirst());
        List<Row> out = new ArrayList<>();
        int y = TOP + 18 - leftScroll;
        List<Map.Entry<String, Defs.Road>> roads = new ArrayList<>(Defs.ROADS.client().entrySet());
        roads.sort((a, b) -> a.getValue().order() - b.getValue().order());
        for (String cat : cats) {
            boolean isRoads = cat.equals(ROADS), isLand = cat.equals(LAND), isSites = cat.equals(SITES);
            List<Site> sites = isSites ? sites() : List.of();
            int n = isSites ? sites.size() : isLand ? Earthwork.Kind.values().length : isRoads ? roads.size() : byCat.get(cat).size();
            out.add(new Row(y, cat.replace('_', ' ').toUpperCase(), cat, null, null, n));
            y += ROW;
            if (!cat.equals(open)) continue;
            if (isSites) for (Site x : sites) {
                out.add(new Row(y, null, cat, null, SITE_ROW + x.town().id() + "/" + x.b().id, 0));
                y += ROW;
            }
            else if (isLand) for (Earthwork.Kind k : Earthwork.Kind.values()) {
                out.add(new Row(y, null, cat, null, WORK_ROW + k.name(), 0));
                y += ROW;
            }
            else if (isRoads) for (var r : roads) {
                out.add(new Row(y, null, cat, null, r.getKey(), 0));
                y += ROW;
            }
            else for (var e : byCat.get(cat)) {
                out.add(new Row(y, null, cat, e.id(), null, 0));
                y += ROW;
            }
            y += 3;
        }
        return out;
    }

    /** the site a menu row stands for, or null */
    private Site site(String row) {
        String[] p = row.substring(SITE_ROW.length()).split("/");
        for (Site x : sites()) if (x.town().id().toString().equals(p[0]) && String.valueOf(x.b().id).equals(p[1])) return x;
        return null;
    }

    private int maxLeftScroll() {
        List<Row> rows = rows();
        if (rows.isEmpty()) return 0;
        int bottom = rows.getLast().y + ROW + leftScroll;
        return Math.max(0, bottom - (vh() - BOTTOM - 4));
    }

    @Override
    public void renderHud(GuiGraphics g, int guiX, int guiY, float pt, TopDownCamera cam) {
        mouseX = guiX;
        mouseY = guiY;
        if (debugCursor != null) {                      // test driver: the HUD reacts to the virtual cursor too
            guiX = (int) debugCursor[0];
            guiY = (int) debugCursor[1];
        }
        Minecraft mc = Minecraft.getInstance();
        float s = ui();
        int w = vw(), h = vh();
        int mx = (int) (guiX / s), my = (int) (guiY / s);
        g.pose().pushPose();
        g.pose().scale(s, s, 1f);
        drawHud(g, mc.font, mc, w, h, mx, my, guiX, guiY);
        g.pose().popPose();
    }

    private void drawHud(GuiGraphics g, Font f, Minecraft mc, int w, int h, int mx, int my, int guiX, int guiY) {
        TownRecord t = town();
        TownState st = state();
        happyTip = false;
        lastMx = mx;
        lastMy = my;
        if (inspected == LEVEL_PANEL && t != null && (t.tier().next() == null || levelPanelTier != null && t.tier() != levelPanelTier))
            inspected = -1;                                    // developed (or at the top already): the panel's job is done

        // ---- top bar ----
        g.fill(0, 0, w, TOP, PANEL);
        g.fill(0, TOP - 1, w, TOP, EDGE);
        String name = townLabel(t);
        int[] nb = nameButton();
        boolean nameHover = inside(nb, mx, my) && !UiOverlay.isOpen();
        g.fill(nb[0], nb[1], nb[0] + nb[2], nb[1] + nb[3], nameHover ? 0x60FFE0A0 : 0x30FFE0A0);
        g.drawString(f, name, 6, 6, PAPER, false);
        if (nameHover)
            dev.octocraft.client.ui.Tips.show("Your towns and colonies, by region: click one to go there and build.\n" + (t == null ? "" : "Now in " + regionOf(t) + ". ") + "Page Up and Page Down go from region to region.");
        int[] dev = developButton(f, w);
        if (st != null) {
            TownStats s = st.stats;
            int x = Math.max(6 + f.width(name) + 16, LEFT_W + 6);
            int limit = townButton(f, w)[0] - 6;
            String[][] stats = {
                    {"Pop", "Pop", s.population + "/" + s.housing + (s.enslaved > 0 ? " +" + s.enslaved + " bonded" : "")},
                    {"Jobs", "Jobs", s.employed + "/" + s.jobs},
                    {"Happiness", "Happy", s.happiness + "%"},
                    {"Stock", "Stock", s.stored + "/" + s.storage},
                    {"Sites", "Sites", String.valueOf(s.sites)},
                    {"Steam power", "Steam", s.powerUsed + "/" + s.power + " hp"},
                    {"Food", "Food", s.food + " (-" + s.foodPerMinute + "/min)" + (s.hunger > 0 ? " HUNGRY " + s.hunger + "%" : "")}};
            int[] colors = {s.population >= s.housing && s.housing > 0 ? AMBER : KHAKI, s.employed < s.jobs ? AMBER : KHAKI,
                    s.happiness >= 50 ? GREEN : s.happiness >= 30 ? AMBER : RED,
                    s.stored >= s.storage ? RED : KHAKI, KHAKI, s.power > 0 && s.powerUsed >= s.power ? AMBER : KHAKI,
                    s.hunger > 20 ? RED : s.hunger > 0 || s.food < s.foodPerMinute * 5 ? AMBER : GREEN};
            int full = x;
            for (String[] st2 : stats) full += f.width(st2[0]) + 4 + f.width(st2[2]) + 12;
            int labelIdx = full <= limit ? 0 : 1;
            for (int i = 0; i < stats.length; i++) {
                int need = f.width(stats[i][labelIdx]) + 4 + f.width(stats[i][2]);
                if (x + need > limit) break;
                int x0 = x;
                x = stat(g, f, x, stats[i][labelIdx], stats[i][2], colors[i]);
                if (i == 2 && mx >= x0 && mx < x && my < TOP) happyTip = true;       // the happiness needs, on hover
                else if (mx >= x0 && mx < x && my < TOP && !UiOverlay.isOpen()) Tips.show(STAT_TIPS[i]);
            }
            // the date and the season, right of the figures when there is room (hover: the climate and the weather here)
            if (mc.player != null) {
                var p = mc.player;
                String date = SeasonsClient.headline(p.getX(), p.getZ());
                int dw = f.width(date), dx = limit - dw;
                if (!date.isEmpty() && dx >= x + 8) {
                    g.drawString(f, date, dx, 6, DIM, false);
                    if (mx >= dx && mx < dx + dw && my < TOP && !UiOverlay.isOpen())
                        Tips.show(SeasonsClient.tip(p.getX(), p.getBlockY(), p.getZ()));
                }
            }
        } else {
            g.drawString(f, "Waiting for town data...", LEFT_W + 6, 6, DIM, false);
        }
        {
            int[] tb = townButton(f, w);
            boolean hover = inside(tb, mx, my);
            boolean low = st != null && st.stats.happiness < 50;
            g.fill(tb[0], tb[1], tb[0] + tb[2], tb[1] + tb[3], inspected == TOWN_PANEL ? OLIVE : hover ? PANEL_LIGHT : 0xFF241A12);
            g.renderOutline(tb[0], tb[1], tb[2], tb[3], low ? AMBER : EDGE);
            g.drawString(f, "TOWN", tb[0] + 6, tb[1] + 4, low ? AMBER : KHAKI, false);
        }
        {
            int[] jb = jobsButton(f, w);
            boolean hover = inside(jb, mx, my);
            boolean idle = st != null && st.stats.employed < st.population;
            g.fill(jb[0], jb[1], jb[0] + jb[2], jb[1] + jb[3], inspected == JOBS_PANEL ? OLIVE : hover ? PANEL_LIGHT : 0xFF241A12);
            g.renderOutline(jb[0], jb[1], jb[2], jb[3], idle ? AMBER : EDGE);
            g.drawString(f, "JOBS", jb[0] + 6, jb[1] + 4, idle ? AMBER : KHAKI, false);
        }
        if (dev != null) {
            boolean ready = st != null && levelMissing(st, t) == null;
            boolean hover = inside(dev, mx, my);
            g.fill(dev[0], dev[1], dev[0] + dev[2], dev[1] + dev[3], inspected == LEVEL_PANEL ? OLIVE : hover ? PANEL_LIGHT : 0xFF241A12);
            g.renderOutline(dev[0], dev[1], dev[2], dev[3], ready ? AMBER : EDGE);
            g.drawString(f, "DEVELOP > " + t.tier().next().displayName(), dev[0] + 6, dev[1] + 4, ready ? AMBER : KHAKI, false);
        }

        // ---- build list ----
        g.fill(0, TOP, LEFT_W, h - BOTTOM, PANEL);
        g.fill(LEFT_W - 1, TOP, LEFT_W, h - BOTTOM, EDGE);
        g.drawString(f, "CONSTRUCTION", 6, TOP + 5, PAPER, false);
        int[] fb = findButton();
        boolean findHover = inside(fb, mx, my) && !UiOverlay.isOpen();
        g.fill(fb[0], fb[1], fb[0] + fb[2], fb[1] + fb[3], findHover ? PANEL_LIGHT : 0xFF241A12);
        g.drawString(f, "Find ▾", fb[0] + 4, fb[1] + 2, findHover ? PAPER : KHAKI, false);
        if (findHover) Tips.show("Find a building by name and pick it to place (key F)");
        leftScroll = Math.min(leftScroll, maxLeftScroll());
        float sc = ui();
        g.enableScissor(0, (int) ((TOP + 16) * sc), (int) (LEFT_W * sc), (int) ((h - BOTTOM) * sc));
        String open = openCategoryOrFirst();
        for (Row r : rows()) {
            if (r.y + ROW < TOP + 16 || r.y > h - BOTTOM) continue;
            boolean hover = mx < LEFT_W && my >= r.y && my < r.y + ROW && my >= TOP + 16;
            if (r.header != null) {
                boolean isOpen = r.cat.equals(open);
                if (hover) g.fill(2, r.y, LEFT_W - 3, r.y + ROW, PANEL_LIGHT);
                g.drawString(f, (isOpen ? "- " : "+ ") + r.header, 6, r.y + 3, isOpen ? PAPER : DIM, false);
                String n = String.valueOf(r.count);
                g.drawString(f, n, LEFT_W - 8 - f.width(n), r.y + 3, DIM, false);
                continue;
            }
            String label;
            SettlementTier min;
            boolean sel;
            if (r.type != null) {
                var e = types().get(r.type);
                label = e.type().name();
                min = e.type().minTier();
                sel = r.type.equals(selected);
            } else if (r.road.startsWith(SITE_ROW)) {
                Site x = site(r.road);
                if (x == null) continue;
                boolean here = x.town().id().equals(townId) && inspected == x.b().id;
                if (here) g.fill(2, r.y, LEFT_W - 3, r.y + ROW, OLIVE);
                else if (hover) g.fill(2, r.y, LEFT_W - 3, r.y + ROW, PANEL_LIGHT);
                int col = !x.b().complete ? AMBER : x.b().damage > 0 ? RED : KHAKI;
                String tag = x.town().name().length() > 3 ? x.town().name().substring(0, 3) : x.town().name();
                Theme.line(g, f, x.name(), LEFT_W - 22 - f.width(tag), 8, r.y + 3, col, false);
                g.drawString(f, tag, LEFT_W - 8 - f.width(tag), r.y + 3, DIM, false);
                continue;
            } else if (r.road.startsWith(WORK_ROW)) {
                Earthwork.Kind k = Earthwork.Kind.valueOf(r.road.substring(WORK_ROW.length()));
                label = k.label;
                min = SettlementTier.values()[0];
                sel = k == selectedWork;
            } else {
                Defs.Road road = Defs.ROADS.client().get(r.road);
                label = road.name();
                min = road.minTier();
                sel = r.road.equals(selectedRoad);
            }
            boolean locked = t != null && t.tier().ordinal() < min.ordinal();
            if (sel) g.fill(2, r.y, LEFT_W - 3, r.y + ROW, OLIVE);
            else if (hover) g.fill(2, r.y, LEFT_W - 3, r.y + ROW, PANEL_LIGHT);
            Theme.line(g, f, label, LEFT_W - 22, 12, r.y + 3, locked ? DIM : KHAKI, false);
            if (locked) g.drawString(f, "*", LEFT_W - 10, r.y + 3, DIM, false);
        }
        g.disableScissor();
        if (maxLeftScroll() > 0)                                      // a slider: drag it or use the wheel
            drawBar(g, LEFT_W - BAR_W - 1, leftBarY0(), h - BOTTOM - 2, leftScroll, maxLeftScroll(),
                    dragging == 1 || (mx >= LEFT_W - BAR_W - 2 && mx < LEFT_W && my > TOP && my < h - BOTTOM));

        // ---- right panel ----
        if (rightPanelVisible() && st != null) {
            int x0 = w - RIGHT_W;
            g.fill(x0, TOP, w, h - BOTTOM, PANEL);
            g.fill(x0, TOP, x0 + 1, h - BOTTOM, EDGE);
            g.enableScissor((int) (x0 * sc), (int) (TOP * sc), (int) (w * sc), (int) ((h - BOTTOM) * sc));
            lineButtons.clear();
            levelButtons.clear();
            opButtons.clear();
            Object subject = inspected == -1 ? (selected != null ? selected : selectedRoad != null ? selectedRoad : selectedWork) : (Object) inspected;
            if (!java.util.Objects.equals(subject, rightSubject)) {   // something else shown: back to its top
                rightSubject = subject;
                rightScroll = 0;
            }
            rightScroll = Math.min(rightScroll, maxRightScroll());
            int y0 = TOP + 6 - rightScroll, end = y0;
            if (inspected == LEVEL_PANEL && t != null) end = drawLevelPanel(g, f, x0 + 6, y0, w, h, mx, my, t, st);
            else if (inspected == JOBS_PANEL) end = drawJobsPanel(g, f, x0 + 6, y0, mx, my, st);
            else if (inspected == TOWN_PANEL) end = drawTownPanel(g, f, x0 + 6, y0, mx, my, st);
            else if (selectedRoad != null) end = drawRoadPanel(g, f, x0 + 6, y0, st, mx, my);
            else if (selectedWork != null) end = drawWorkPanel(g, f, x0 + 6, y0);
            else if (selected != null && types().get(selected) != null) end = drawTypeInfo(g, f, x0 + 6, y0, types().get(selected), st, null);
            else if (st.building(inspected).isPresent()) {
                PlacedBuilding b = st.building(inspected).get();
                var e = types().get(b.type);
                if (e != null) end = drawTypeInfo(g, f, x0 + 6, y0, e, st, b);
            } else if (st.road(inspected).isPresent()) end = drawPlacedRoad(g, f, x0 + 6, y0, st.road(inspected).get());
            else if (st.work(inspected).isPresent()) end = drawPlacedWork(g, f, x0 + 6, y0, st, st.work(inspected).get());
            rightContent = end - y0 + 6;
            g.disableScissor();
            if (maxRightScroll() > 0)
                drawBar(g, w - BAR_W - 1, rightBarY0(), h - BOTTOM - 2, rightScroll, maxRightScroll(),
                        dragging == 2 || (mx >= w - BAR_W - 2 && my > TOP && my < h - BOTTOM));
        }

        // ---- supplies + stockpile strip ----
        g.fill(0, h - BOTTOM, w, h, PANEL);
        g.fill(0, h - BOTTOM, w, h - BOTTOM + 1, EDGE);
        int[] lb = {3, h - BOTTOM + 6, STOCK_X - 6, 14};
        boolean onLedger = inside(lb, mx, my);
        g.fill(lb[0], lb[1], lb[0] + lb[2], lb[1] + lb[3], onLedger ? BTN_HOVER : BTN);
        g.renderOutline(lb[0], lb[1], lb[2], lb[3], onLedger ? 0xFFC8A45A : EDGE);
        g.drawString(f, "Ledger", lb[0] + (lb[2] - f.width("Ledger")) / 2, lb[1] + 3, PAPER, false);
        if (onLedger) Tips.show("The stock ledger: every good you can make, how much to keep in stock and when to stop making it");
        if (st != null) {
            int x = STOCK_X;
            List<FormattedCharSequence> tip = null;
            for (var e : supplies()) {
                int units = st.supply(e.getValue());
                drawStockCell(g, f, x, h, e.getValue().iconStack(), shortCount(units), AMBER);
                if (mx >= x && mx < x + STOCK_STEP && my > h - BOTTOM) {
                    List<FormattedCharSequence> it = new ArrayList<>();
                    it.add(Component.literal(e.getValue().name() + " supply: " + units).getVisualOrderText());
                    for (var line : f.split(Component.literal("Counts " + itemsText(e.getValue())), 260)) it.add(line);
                    List<String> never = new ArrayList<>();
                    for (String k : st.neverSpend)
                        if (e.getValue().value(TownState.item(k)) > 0) never.add(new ItemStack(TownState.item(k)).getHoverName().getString());
                    if (!never.isEmpty())
                        for (var line : f.split(Component.literal("Never spent: " + String.join(", ", never)), 260)) it.add(line);
                    it.add(Component.literal("Ctrl + click a good in stock: never spend it on supplies").getVisualOrderText());
                    tip = it;
                }
                x += STOCK_STEP;
            }
            g.fill(x + 2, h - BOTTOM + 4, x + 3, h - 3, EDGE);
            x += 8;
            int from = x;
            stockScroll = Math.max(0, Math.min(maxStockScroll(), stockScroll));
            x -= stockScroll * STOCK_STEP;
            for (var e : st.stockpile.entrySet()) {
                if (x > w - STOCK_STEP) break;
                if (x < from) { x += STOCK_STEP; continue; }
                ItemStack stack = new ItemStack(TownState.item(e.getKey()));
                boolean used = Uses.used(stack.getItem(), types(), Defs.SUPPLIES.client());
                drawStockCell(g, f, x, h, stack, shortCount(e.getValue()), used ? PAPER : RED);
                boolean never = st.neverSpend.contains(e.getKey());
                if (never) g.drawString(f, "x", x + 1, h - BOTTOM + 2, RED, true);       // C21: kept back from supplies
                if (mx >= x && mx < x + STOCK_STEP && my > h - BOTTOM) {
                    List<FormattedCharSequence> it = new ArrayList<>();
                    it.add(stack.getHoverName().getVisualOrderText());
                    it.add(Component.literal(e.getValue() + " in stock  (LMB: take a stack, RMB: take one)").getVisualOrderText());
                    if (!used) it.add(Component.literal("Nothing in the economy uses this").getVisualOrderText());
                    List<String> pays = new ArrayList<>();
                    for (var sp : supplies()) if (sp.getValue().value(stack.getItem()) > 0) pays.add(sp.getValue().name().toLowerCase());
                    if (!pays.isEmpty()) it.add(Component.literal(never ? "NEVER spent on " + String.join(", ", pays) + " supplies (Ctrl + LMB: allow)"
                            : "Pays for " + String.join(", ", pays) + " supplies (Ctrl + LMB: never spend it)").getVisualOrderText());
                    int keepN = st.reserve.getOrDefault(e.getKey(), 0), stopN = st.limit.getOrDefault(e.getKey(), 0);
                    if (keepN > 0 || stopN > 0) it.add(Component.literal("Ledger: " + (keepN > 0 ? "keep " + keepN : "") + (keepN > 0 && stopN > 0 ? ", " : "")
                            + (stopN > 0 ? "stop making at " + stopN : "")).getVisualOrderText());
                    if (st.keptFromPeople.contains(e.getKey())) it.add(Component.literal("KEPT from the people (TOWN panel: let them use it)").getVisualOrderText());
                    it.add(Component.literal("Shift + RMB twice: throw it all out").getVisualOrderText());
                    tip = it;
                }
                x += STOCK_STEP;
            }
            for (ItemStack k : st.kept) {
                if (x > w - STOCK_STEP) break;
                if (x < from) { x += STOCK_STEP; continue; }
                drawStockCell(g, f, x, h, k, shortCount(k.getCount()), KHAKI);
                g.renderItemDecorations(f, k, x, h - BOTTOM + 1, "");     // the tool's wear bar, as in the inventory
                if (mx >= x && mx < x + STOCK_STEP && my > h - BOTTOM) {
                    List<FormattedCharSequence> kt = new ArrayList<>();
                    kt.add(k.getHoverName().getVisualOrderText());
                    if (k.isDamageableItem())
                        kt.add(Component.literal("Durability " + (k.getMaxDamage() - k.getDamageValue()) + "/" + k.getMaxDamage()).getVisualOrderText());
                    kt.add(Component.literal("Kept as it came in  (click: take it)").getVisualOrderText());
                    tip = kt;
                }
                x += STOCK_STEP;
            }
            if (maxStockScroll() > 0) {                                           // more than fits: the wheel or the bar
                int[] b = stockBar();
                g.fill(b[0], h - 2, b[0] + b[1], h, 0x60000000);
                g.fill(b[2], h - 2, b[2] + b[3], h, dragging == 3 || my >= h - 4 && mx >= from ? AMBER : KHAKI);
            }
            if (st.stockpile.isEmpty() && st.kept.isEmpty()) g.drawString(f, "Empty. Deliver materials to a Supply Crate.", x, h - BOTTOM + 9, DIM, false);
            if (tip != null) drawTip(g, f, tip, mx, my - 10, 0, w, h);
            if (happyTip) {
                List<FormattedCharSequence> ht = new ArrayList<>();
                ht.add(Component.literal("Happiness " + st.stats.happiness + "%: above 50 the town grows, below 30 people leave").getVisualOrderText());
                for (String line : happinessLines(st)) ht.add(Component.literal(line).getVisualOrderText());
                ht.add(Component.literal("TOWN: the needs, the ledger and goods nothing uses").getVisualOrderText());
                drawTip(g, f, ht, mx, TOP + 4 + ht.size() * 10 + 8, LEFT_W, w, h - BOTTOM);
            }
        }

        // ---- hovered building tooltip ----
        if (hoveredBuilding >= 0 && st != null && selected == null && selectedRoad == null && selectedWork == null && !isOverUi(guiX, guiY)) {
            List<FormattedCharSequence> lines = new ArrayList<>();
            st.building(hoveredBuilding).ifPresent(b -> {
                var e = types().get(b.type);
                if (e == null) return;
                lines.add(Component.literal(b.label(e.type().name())).getVisualOrderText());
                if (!b.name.isEmpty()) lines.add(Component.literal(e.type().name()).withStyle(net.minecraft.ChatFormatting.GRAY).getVisualOrderText());
                if (!b.complete) {
                    int solid = b.template(e).solidCount;
                    lines.add(Component.literal("Construction " + (solid == 0 ? 100 : b.placed * 100 / solid) + "%").getVisualOrderText());
                }
                if (!b.status.isEmpty()) lines.add(Component.literal(b.status).getVisualOrderText());
            });
            st.road(hoveredBuilding).ifPresent(r -> {
                lines.add(Component.literal(label(st, r.id) + ", " + r.width + " wide").getVisualOrderText());
                if (!r.complete) lines.add(Component.literal("Construction " + r.step * 100 / Math.max(1, r.columns().size()) + "%").getVisualOrderText());
                if (!r.status.isEmpty()) lines.add(Component.literal(r.status).getVisualOrderText());
            });
            if (!lines.isEmpty()) drawTip(g, f, lines, mx, my, LEFT_W, rightPanelVisible() ? w - RIGHT_W : w, h - BOTTOM);
        }

        // ---- notice + help ----
        if (mc.level != null && mc.level.getGameTime() - ClientTowns.noticeTime < 80 && !ClientTowns.notice.isEmpty()) {
            int area = (rightPanelVisible() ? w - RIGHT_W : w) - LEFT_W - 24;
            var lines = f.split(Component.literal(ClientTowns.notice), Math.max(60, area));
            int nw = 0;
            for (var l : lines) nw = Math.max(nw, f.width(l));
            int nx = (LEFT_W + (rightPanelVisible() ? w - RIGHT_W : w)) / 2 - nw / 2;
            g.fill(nx - 6, TOP + 8, nx + nw + 6, TOP + 14 + lines.size() * 10, 0xE0401812);
            for (int i = 0; i < lines.size(); i++) g.drawString(f, lines.get(i), nx, TOP + 11 + i * 10, PAPER, false);
        }
        int left = LEFT_W, right = rightPanelVisible() ? w - RIGHT_W : w;
        String help = help();
        if (f.width(help) + 12 <= right - left)
            g.drawString(f, help, (left + right) / 2 - f.width(help) / 2, h - BOTTOM - 11, 0xC0D9CBA0, true);
    }

    /** A tooltip in the HUD palette, kept between minX and maxX and above maxY. */
    private static void drawTip(GuiGraphics g, Font f, List<FormattedCharSequence> lines, int mx, int my, int minX, int maxX, int maxY) {
        int tw = 0;
        for (var l : lines) tw = Math.max(tw, f.width(l));
        int th = lines.size() * 10 + 4;
        int x = mx + 10, y = my - th - 4;
        if (x + tw + 8 > maxX) x = mx - 10 - tw - 8;
        x = Math.max(minX + 2, Math.min(x, maxX - tw - 8));
        y = Math.max(TOP + 2, Math.min(y, maxY - th - 2));
        g.pose().pushPose();
        g.pose().translate(0, 0, 400);
        g.fill(x, y, x + tw + 8, y + th, 0xF01E150F);
        g.renderOutline(x, y, tw + 8, th, EDGE);
        for (int i = 0; i < lines.size(); i++) g.drawString(f, lines.get(i), x + 4, y + 3 + i * 10, i == 0 ? PAPER : KHAKI, false);
        g.pose().popPose();
    }

    private static List<Map.Entry<String, Defs.Supply>> supplies() {
        List<Map.Entry<String, Defs.Supply>> l = new ArrayList<>(Defs.SUPPLIES.client().entrySet());
        l.sort((a, b) -> a.getValue().order() - b.getValue().order());
        return l;
    }

    private static String itemsText(Defs.Supply s) {
        List<String> parts = new ArrayList<>();
        for (var e : s.items().entrySet()) parts.add(e.getKey().label().toLowerCase() + " x" + e.getValue());
        return String.join(", ", parts);
    }

    private int stockStart(Font f) {
        return STOCK_X + supplies().size() * STOCK_STEP + 8;
    }

    private static void drawStockCell(GuiGraphics g, Font f, int x, int h, ItemStack stack, String n, int color) {
        g.renderItem(stack, x, h - BOTTOM + 1);
        g.pose().pushPose();
        g.pose().translate(0, 0, 200);
        g.pose().scale(0.75f, 0.75f, 1f);
        g.drawString(f, n, (int) ((x + 8) / 0.75f) - f.width(n) / 2, (int) ((h - 8) / 0.75f), color, true);
        g.pose().popPose();
    }

    private static int stat(GuiGraphics g, Font f, int x, String label, String value, int color) {
        g.drawString(f, label, x, 6, DIM, false);
        x += f.width(label) + 4;
        g.drawString(f, value, x, 6, color, false);
        return x + f.width(value) + 12;
    }

    private String levelMissing(TownState st, TownRecord t) {
        SettlementTier next = t.tier().next();
        if (next == null) return "top level";
        Defs.Level req = Defs.LEVELS.client().get(next.getSerializedName());
        if (req == null) return "no requirements defined";
        return TownService.missingForLevel(st, req, types(), Defs.SUPPLIES.client());
    }

    private int drawLevelPanel(GuiGraphics g, Font f, int x, int y, int w, int h, int mx, int my, TownRecord t, TownState st) {
        SettlementTier next = t.tier().next();
        if (next == null) {                                    // a metropolis: nothing left to develop to
            g.drawString(f, t.tier().displayName().toUpperCase() + ": THE TOP LEVEL", x, y, PAPER, false);
            return y + 12;
        }
        g.drawString(f, "DEVELOP TO " + next.displayName().toUpperCase(), x, y, PAPER, false);
        y += 12;
        g.drawString(f, "Land: " + side(t.tier()) + " -> " + side(next) + " blocks", x, y, DIM, false);
        y += 13;
        Defs.Level req = Defs.LEVELS.client().get(next.getSerializedName());
        if (req == null) {
            g.drawString(f, "No requirements defined.", x, y, RED, false);
            return y + 10;
        }
        for (var line : f.split(Component.literal(req.description()), RIGHT_W - 12)) {
            g.drawString(f, line, x, y, KHAKI, false);
            y += 10;
        }
        y += 5;
        g.drawString(f, "REQUIRES", x, y, PAPER, false);
        y += 11;
        y = check(g, f, x, y, "Population", st.population, req.population());
        for (var b : req.buildings().entrySet()) {
            int have = (int) st.buildings.stream().filter(p -> p.complete && p.type.equals(b.getKey())).count();
            y = check(g, f, x, y, name(b.getKey()), have, b.getValue());
        }
        y += 4;
        g.drawString(f, "COSTS", x, y, PAPER, false);
        y += 11;
        for (var c : req.cost().entrySet()) {
            Defs.Supply s = Defs.SUPPLIES.client().get(c.getKey());
            y = check(g, f, x, y, s == null ? c.getKey() : s.name(), s == null ? 0 : st.supply(s), c.getValue());
        }
        String missing = levelMissing(st, t);
        int[] b = {w - RIGHT_W + 6, h - BOTTOM - 26 - rightScroll, RIGHT_W - 12, 16};
        if (y + 6 > b[1]) b[1] = y + 6;                     // never draw the button over the list
        lastLevelButtonY = b[1];
        boolean hover = inside(b, mx, my);
        g.fill(b[0], b[1], b[0] + b[2], b[1] + b[3], missing == null ? (hover ? 0xFF7A5232 : OLIVE) : 0xFF241A12);
        g.renderOutline(b[0], b[1], b[2], b[3], missing == null ? AMBER : EDGE);
        String label = missing == null ? "DEVELOP NOW" : "Not ready";
        g.drawString(f, label, b[0] + b[2] / 2 - f.width(label) / 2, b[1] + 4, missing == null ? PAPER : DIM, false);
        return Math.max(y, b[1] + b[3]);
    }

    private static int side(SettlementTier t) { return (t.claimRadius * 2 + 1) * 16; }

    private static int check(GuiGraphics g, Font f, int x, int y, String label, int have, int need) {
        g.drawString(f, (have >= need ? "+ " : "- ") + label, x, y, have >= need ? GREEN : KHAKI, false);
        String n = have + "/" + need;
        g.drawString(f, n, x + RIGHT_W - 14 - f.width(n), y, have >= need ? GREEN : RED, false);
        return y + 10;
    }

    /**
     * The settlement's jobs, grouped: construction sites, gathering, production, services. Each row shows the
     * villagers on it and the places; [-] [+] fix a number, the AUTO/FIXED tag toggles back to automatic.
     */
    // jobs panel colours: an opaque dark desk, bright text with shadow, banded rows, three clear button states
    static final int JOB_BG = 0xFF150F0A, JOB_ROW_A = 0xFF1F1610, JOB_ROW_B = 0xFF281D14, JOB_RULE = 0xFF6A5030,
            JOB_HEAD_BG = 0xFF4A3220, JOB_TEXT = 0xFFF6EED6, JOB_SUB = 0xFFCDBF98, JOB_GOOD = 0xFFA6E08C,
            JOB_WARN = 0xFFFFC04A, JOB_BAD = 0xFFFF6E56, BTN = 0xFF3A2B1E, BTN_HOVER = 0xFF6A5236, BTN_ON = 0xFF8A5A2A;

    /** a button: normal (dark, brass edge), hover (lighter, bright edge), selected (amber fill and edge) */
    private static void jobButton(GuiGraphics g, Font f, int[] r, String label, boolean hover, boolean on) {
        g.fill(r[0], r[1], r[0] + r[2], r[1] + r[3], on ? BTN_ON : hover ? BTN_HOVER : BTN);
        g.renderOutline(r[0], r[1], r[2], r[3], on ? JOB_WARN : hover ? dev.octocraft.client.Theme.BRASS : EDGE);
        g.drawString(f, label, r[0] + r[2] / 2 - f.width(label) / 2 + (label.length() == 1 ? 1 : 0), r[1] + 2,
                on || hover ? JOB_TEXT : JOB_SUB, true);
    }

    private int drawJobsPanel(GuiGraphics g, Font f, int x, int y, int mx, int my, TownState st) {
        jobButtons.clear();
        int x0 = x - 6, x1 = x0 + RIGHT_W;
        g.fill(x0 + 1, TOP, x1, vh() - BOTTOM, JOB_BG);                       // opaque: readable over snow or sand
        int idle = Math.max(0, st.population + st.stats.enslaved - st.stats.employed);
        g.drawString(f, "JOBS", x, y, dev.octocraft.client.Theme.BRASS, true);
        String sum = st.stats.employed + "/" + (st.population + st.stats.enslaved) + " working" + (st.stats.enslaved > 0 ? " (" + st.stats.enslaved + " bonded)" : "");
        g.drawString(f, sum, x + RIGHT_W - 14 - f.width(sum), y, idle > 0 ? JOB_WARN : JOB_GOOD, true);
        y += 11;
        // places left that fill by themselves, and still people without work: the conscription law keeps them home
        boolean room = st.jobs.stream().anyMatch(j -> !st.assigned.containsKey(j.key()) && !Labour.EXPLORE.equals(j.key()) && st.workers(j.key()) < j.capacity());
        Theme.line(g, f, idle > 0 ? room ? idle + " kept home by your laws" : idle + " idle - add places or free a job" : "Set a number to fix it; others fill", RIGHT_W - 12, x, y, JOB_SUB, false);
        y += 13;
        y = drawAutomate(g, f, x, y, mx, my, st);
        String[] heads = {"CONSTRUCTION", "PRODUCTION", "GATHERING", "SERVICES"};
        Labour.Kind last = null;
        int row = 0;
        // each kind once, under one heading: the town lists its jobs building by building, building sites in between
        for (Labour.Job j : st.jobs.stream().sorted(java.util.Comparator.comparing(Labour.Job::kind)).toList()) {
            if (j.kind() != last) {
                last = j.kind();
                g.fill(x0 + 1, y, x1, y + 12, JOB_HEAD_BG);
                g.fill(x0 + 1, y + 12, x1, y + 13, JOB_RULE);
                g.drawString(f, heads[last.ordinal()], x, y + 2, dev.octocraft.client.Theme.BRASS, true);
                y += 15;
                row = 0;
            }
            g.fill(x0 + 1, y - 2, x1, y + 23, row++ % 2 == 0 ? JOB_ROW_A : JOB_ROW_B);
            g.fill(x0 + 1, y + 23, x1, y + 24, 0xFF3A2C1E);
            int on = st.workers(j.key());
            boolean fixed = st.assigned.containsKey(j.key());
            int prio = Labour.priority(st, j);                  // C19: high / low priority sites marked
            String jl = (prio > 0 ? "▲ " : prio < 0 ? "▼ " : "") + j.label();
            Theme.line(g, f, jl, RIGHT_W - 50, x + 2, y, JOB_TEXT, true);
            String n = on + "/" + j.capacity();
            g.drawString(f, n, x + RIGHT_W - 14 - f.width(n), y, on == 0 ? JOB_BAD : on < j.capacity() ? JOB_WARN : JOB_GOOD, true);
            y += 10;
            int[] minus = {x + 2, y, 12, 11}, plus = {x + 16, y, 12, 11}, tag = {x + 32, y, 34, 11};
            jobButton(g, f, minus, "-", inside(minus, mx, my), false);
            jobButton(g, f, plus, "+", inside(plus, mx, my), false);
            jobButton(g, f, tag, fixed ? "FIXED" : "AUTO", inside(tag, mx, my), fixed);
            jobButtons.add(new JobButton(minus, j.key(), -1));
            jobButtons.add(new JobButton(plus, j.key(), 1));
            jobButtons.add(new JobButton(tag, j.key(), 0));
            String status = jobStatus(st, j);
            if (f.width(status) * 0.7f > RIGHT_W - 84 && status.contains(" (")) status = status.substring(0, status.indexOf(" ("));   // the reason is on the building's own panel
            if (!status.isEmpty())
                Theme.line(g, f, status, RIGHT_W - 84, x + 70, y + 2, JOB_SUB, false);
            y += 16;
        }
        return y;
    }

    /** the switch of the town's automation, and what it is about */
    private int drawAutomate(GuiGraphics g, Font f, int x, int y, int mx, int my, TownState st) {
        int w = RIGHT_W - 14;
        int[] ab = {x, y, w, 13};
        jobButton(g, f, ab, st.automate ? "Automate production: ON" : "Automate production: OFF", inside(ab, mx, my), st.automate);
        opButtons.add(new OpButton(ab, TownOpPayload.AUTOMATE, 0, 0, st.automate ? 0 : 1, ""));
        y += 16;
        if (!st.automate) {
            for (var line : f.split(Component.literal("On: mines, farms and workshops make what the town is short of."), w)) {
                g.drawString(f, line, x, y, JOB_SUB, false);
                y += 10;
            }
            return y + 4;
        }
        if (st.automateNote.isEmpty()) {
            g.drawString(f, "Nothing is short.", x, y, JOB_GOOD, false);
            y += 10;
        }
        for (String n : st.automateNote) {
            if (n.startsWith("!")) {
                Theme.line(g, f, "No one here makes " + n.substring(1), w, x, y, JOB_BAD, false);
                y += 10;
                continue;
            }
            String[] p = n.substring(1).split("\\|");
            if (p.length < 3) continue;
            boolean on = n.startsWith("+");
            ItemStack icon = new ItemStack(TownState.item(p[0]));
            g.pose().pushPose();
            g.pose().translate(x, y - 1, 0);
            g.pose().scale(0.6f, 0.6f, 1f);
            g.renderItem(icon, 0, 0);
            g.pose().popPose();
            Theme.line(g, f, shortCount(Integer.parseInt(p[1])) + " " + icon.getHoverName().getString() + (on ? ": " + p[2] : ": waiting for a line"), w - 12, x + 12, y, on ? JOB_TEXT : JOB_WARN, false);
            y += 11;
        }
        return y + 4;
    }

    private static String jobStatus(TownState st, Labour.Job j) {
        String k = j.key();
        try {
            if (k.startsWith("build:") || k.startsWith("work:")) {
                int id = Integer.parseInt(k.substring(k.indexOf(':') + 1));
                var b = st.building(id);
                if (b.isPresent()) return b.get().status;
                var r = st.road(id);
                if (r.isPresent()) return r.get().status;
                var wk = st.work(id);
                if (wk.isPresent()) return wk.get().status;
            }
        } catch (NumberFormatException ignored) {
        }
        if (k.equals(Labour.EXPLORE)) return dev.octocraft.client.worldmap.ExploredMap.status(st.town);
        return j.kind() == Labour.Kind.GATHER ? st.gatherStatus : "";
    }

    private int drawRoadPanel(GuiGraphics g, Font f, int x, int y, TownState st, int mx, int my) {
        Defs.Road road = Defs.ROADS.client().get(selectedRoad);
        if (road == null) return y;
        g.drawString(f, road.name().toUpperCase(), x, y, PAPER, false);
        y += 12;
        if (road.width().isPresent()) {
            g.drawString(f, "Width " + road.width().get() + (road.national() ? " - anywhere in your territory" : ""), x, y, DIM, false);
            y += 14;
        } else {
            g.drawString(f, "Width (keys 2-5)", x, y, DIM, false);
            y += 10;
            roadWidthButtons.clear();
            for (int wd = PlacedRoad.MIN_WIDTH; wd <= PlacedRoad.MAX_WIDTH; wd++) {
                int bx = x + (wd - PlacedRoad.MIN_WIDTH) * 22;
                roadWidthButtons.add(new int[]{bx, y, 20, 14, wd});
                g.fill(bx, y, bx + 20, y + 14, wd == roadWidth ? OLIVE : 0xFF241A12);
                g.renderOutline(bx, y, 20, 14, wd == roadWidth ? AMBER : EDGE);
                g.drawString(f, String.valueOf(wd), bx + 8, y + 3, PAPER, false);
            }
            y += 22;
        }
        g.drawString(f, "COST PER 10 BLOCKS", x, y, PAPER, false);
        y += 11;
        for (var c : road.costPer10().entrySet()) {
            Defs.Supply s = Defs.SUPPLIES.client().get(c.getKey());
            y = supplyLine(g, f, x, y, s, c.getKey(), String.valueOf(c.getValue()), KHAKI);
        }
        y += 4;
        int[] end = roadEnd();
        if (roadStart != null && end != null) {
            List<PlacedRoad.Column> cols = PlacedRoad.columns(roadStart[0], roadStart[1], end[0], end[1], road.widthFor(roadWidth));
            double len = Math.sqrt(Math.pow(end[0] - roadStart[0], 2) + Math.pow(end[1] - roadStart[1], 2));
            g.drawString(f, String.format("Length %.0f, %d blocks", len, cols.size()), x, y, KHAKI, false);
            y += 11;
            String problem = roadProblem(roadStart, end);
            int[] works = problem == null ? roadWorks(road, roadStart, end, cols) : new int[2];      // bridge and tunnel columns
            if (works[0] > 0) y = text(g, f, x, y, "Bridges and viaducts: " + Math.max(1, works[0] / road.widthFor(roadWidth)) + " blocks", AMBER);
            if (works[1] > 0) y = text(g, f, x, y, "Tunnel: " + Math.max(1, works[1] / road.widthFor(roadWidth)) + " blocks", AMBER);
            for (var c : new java.util.TreeMap<>(road.cost(cols.size(), works[0], works[1])).entrySet()) {
                Defs.Supply s = Defs.SUPPLIES.client().get(c.getKey());
                int need = c.getValue();
                int have = s == null ? 0 : st.supply(s);
                y = supplyLine(g, f, x, y, s, c.getKey(), have + "/" + need, have >= need ? GREEN : AMBER);
            }
            if (problem != null) {
                y += 2;
                for (var line : f.split(Component.literal(problem), RIGHT_W - 12)) {
                    g.drawString(f, line, x, y, RED, false);
                    y += 10;
                }
            }
        } else {
            g.drawString(f, "Click where the road starts.", x, y, DIM, false);
            y += 10;
        }
        return y;
    }

    private String worksKey = "";
    private int[] worksOf = new int[2];

    /** the bridge and tunnel columns the road being drawn would need, from the ground as it lies (loaded land only) */
    private int[] roadWorks(Defs.Road road, int[] a, int[] b, List<PlacedRoad.Column> cols) {
        int wd = road.widthFor(roadWidth);
        String key = selectedRoad + "|" + a[0] + "|" + a[1] + "|" + b[0] + "|" + b[1] + "|" + wd;
        if (key.equals(worksKey)) return worksOf;
        worksKey = key;
        worksOf = new int[2];
        var level = level();
        for (PlacedRoad.Column c : cols) if (!level.hasChunk(c.x() >> 4, c.z() >> 4)) return worksOf;
        PlacedRoad r = new PlacedRoad(0, selectedRoad, a[0], a[1], b[0], b[1], wd);
        r.kinds = dev.octocraft.town.RoadSurvey.survey(level, r, road.track().isPresent(), null, null, true, true).kind();
        for (PlacedRoad.Column c : cols) {
            int k = r.kindAt(c.x(), c.z());
            if (k == dev.octocraft.town.RoadSurvey.TUNNEL) worksOf[1]++;
            else if (k == dev.octocraft.town.RoadSurvey.VIADUCT || TownService.waterY(level, c.x(), c.z()) != TownService.NO_WATER) worksOf[0]++;
        }
        return worksOf;
    }

    private int text(GuiGraphics g, Font f, int x, int y, String s, int color) {
        for (var line : f.split(Component.literal(s), RIGHT_W - 12)) {
            g.drawString(f, line, x, y, color, false);
            y += 10;
        }
        return y;
    }

    private int drawWorkPanel(GuiGraphics g, Font f, int x, int y) {
        g.drawString(f, selectedWork.label.toUpperCase(), x, y, PAPER, false);
        y += 12;
        y = text(g, f, x, y, selectedWork.help + ". The town's labourers do it a block at a time (job: "
                + selectedWork.label + "); only natural ground and plants are dug, never anything built.", DIM) + 4;
        workButtons.clear();
        if (selectedWork.usesHeight()) {
            boolean trench = selectedWork == Earthwork.Kind.TRENCH;
            int v = trench ? workDepth : (workTargetSet || workStart != null ? workTarget
                    : hit == null ? workTarget : Ground.groundY(level(), hit.getBlockPos().getX(), hit.getBlockPos().getZ()));
            g.drawString(f, trench ? "Depth" : "Level (ground at y)", x, y, KHAKI, false);
            y += 11;
            int[][] bs = {{x, -5}, {x + 22, -1}, {x + 90, 1}, {x + 112, 5}};
            for (int[] b : bs) {
                workButtons.add(new int[]{b[0], y, 20, 14, b[1]});
                g.fill(b[0], y, b[0] + 20, y + 14, 0xFF241A12);
                g.renderOutline(b[0], y, 20, 14, EDGE);
                String l = (b[1] > 0 ? "+" : "") + b[1];
                g.drawString(f, l, b[0] + 10 - f.width(l) / 2, y + 3, PAPER, false);
            }
            String vs = trench ? v + " deep" : "y " + v;
            g.drawString(f, vs, x + 67 - f.width(vs) / 2, y + 3, AMBER, false);
            y += 20;
        }
        int[] end = workEnd();
        if (workStart != null && end != null) {
            int wd = Math.abs(end[0] - workStart[0]) + 1, dp = Math.abs(end[1] - workStart[1]) + 1;
            g.drawString(f, wd + " x " + dp + " blocks", x, y, KHAKI, false);
            y += 11;
            String problem = workProblem(workStart, end);
            if (problem != null) y = text(g, f, x, y, problem, RED);
        } else y = text(g, f, x, y, "Click one corner of the area, then the other (up to " + Earthwork.MAX_SIDE + " a side).", DIM);
        return y;
    }

    private int drawPlacedWork(GuiGraphics g, Font f, int x, int y, TownState st, Earthwork w) {
        g.drawString(f, w.label().toUpperCase(), x, y, PAPER, false);
        y += 12;
        g.drawString(f, (w.x1 - w.x0 + 1) + " x " + (w.z1 - w.z0 + 1) + " blocks", x, y, KHAKI, false);
        y += 11;
        int pct = w.complete ? 100 : w.step * 100 / Math.max(1, w.columns());
        g.drawString(f, "Done " + pct + "%  (" + w.moved + " blocks moved)", x, y, AMBER, false);
        y += 10;
        g.fill(x, y, x + RIGHT_W - 12, y + 4, 0xFF1E150F);
        g.fill(x, y, x + (RIGHT_W - 12) * pct / 100, y + 4, AMBER);
        y += 8;
        g.drawString(f, "Labourers: " + st.workers(Labour.build(w.id)) + "/" + Earthwork.CREW, x, y, KHAKI, false);
        y += 11;
        y = text(g, f, x, y, w.status, KHAKI);
        if (!w.complete) y = priorityRow(g, f, x, y + 2, RIGHT_W - 12, w.id, w.priority);
        return text(g, f, x, y + 2, "Right-click it twice to call the work off.", DIM);
    }

    private int drawPlacedRoad(GuiGraphics g, Font f, int x, int y, PlacedRoad r) {
        Defs.Road road = Defs.ROADS.client().get(r.type);
        g.drawString(f, (road == null ? r.type : road.name()).toUpperCase(), x, y, PAPER, false);
        y += 12;
        g.drawString(f, r.width + " wide, " + r.columns().size() + " blocks" + (r.pathway ? " (town pathway)" : ""), x, y, KHAKI, false);
        y += 11;
        if (r.bridgeCols > 0) y = text(g, f, x, y, "Bridges and viaducts: " + Math.max(1, r.bridgeCols / r.width) + " blocks", KHAKI) + 1;
        if (r.tunnelCols > 0) y = text(g, f, x, y, "Tunnel: " + Math.max(1, r.tunnelCols / r.width) + " blocks", KHAKI) + 1;
        if (!r.complete) y = priorityRow(g, f, x, y, RIGHT_W - 12, r.id, r.priority);
        if (!r.complete) {
            int pct = r.step * 100 / Math.max(1, r.columns().size());
            g.drawString(f, "Construction " + pct + "%", x, y, AMBER, false);
            y += 10;
            g.fill(x, y, x + RIGHT_W - 12, y + 4, 0xFF1E150F);
            g.fill(x, y, x + (RIGHT_W - 12) * pct / 100, y + 4, AMBER);
            y += 8;
        }
        g.drawString(f, r.status, x, y, KHAKI, false);
        return y + 10;
    }

    private int drawTypeInfo(GuiGraphics g, Font f, int x, int y, BuildingTypes.Entry e, TownState st, PlacedBuilding placed) {
        BuildingType t = e.type();
        int w = RIGHT_W - 12;
        boolean named = placed != null && !placed.name.isEmpty();
        Theme.line(g, f, (named ? placed.name : t.name()).toUpperCase(), placed != null ? w - 44 : w, x, y, PAPER, false);
        if (placed != null) {                                   // C8: the owner's own name for it
            int[] rb = {x + w - 40, y - 2, 40, 12};
            jobButton(g, f, rb, "Rename", inside(rb, lastMx, lastMy), false);
            opButtons.add(new OpButton(rb, TownOpPayload.RENAME, placed.id, 0, 0, placed.name));
        }
        y += 11;
        String sub = (named ? t.name() + " - " : "") + (t.landmark() ? "national landmark" : t.category())
                + (t.cultures().isEmpty() ? "" : " - " + String.join("/", t.cultures().stream().map(Placement::cultureName).toList()) + " only")
                + (t.minTier().ordinal() > 0 ? " - needs " + t.minTier().displayName() : "");
        Defs.Style style = Defs.STYLES.client().get(placed != null ? placed.style : st.style);
        if (style != null && e.hasStyle(placed != null ? placed.style : st.style)) sub += " - " + style.name();
        int designs = e.variantCount(placed != null ? placed.style : st.style);
        if (designs > 1) sub += " - design " + ((placed != null ? placed.variant : Math.floorMod(variant, designs)) + 1) + "/" + designs
                + (placed == null ? " (V)" : "");
        for (var line : f.split(Component.literal(sub), w)) {
            g.drawString(f, line, x, y, DIM, false);
            y += 10;
        }
        y += 2;
        if (!t.description().isEmpty()) {
            for (var line : f.split(Component.literal(t.description()), w)) {
                g.drawString(f, line, x, y, KHAKI, false);
                y += 10;
            }
            y += 4;
        }
        if (placed != null) {
            if (!placed.complete || placed.damaged()) y = priorityRow(g, f, x, y, w, placed.id, placed.priority);
            if (!placed.complete) {
                int sc = placed.template(e).solidCount;
                int pct = sc == 0 ? 100 : placed.placed * 100 / sc;
                g.drawString(f, "Construction " + pct + "%", x, y, AMBER, false);
                y += 10;
                g.fill(x, y, x + w, y + 4, 0xFF1E150F);
                g.fill(x, y, x + w * pct / 100, y + 4, AMBER);
                y += 8;
            }
            if (!placed.status.isEmpty()) {
                for (var line : f.split(Component.literal(placed.status), w)) {
                    g.drawString(f, line, x, y, KHAKI, false);
                    y += 10;
                }
            }
            if (placed.complete && dev.octocraft.logistics.Sites.kind(placed) && placed.status.startsWith("Remote")) {
                y += 3;                                         // the standing levels the town's lorries keep it at
                g.drawString(f, "STOCK LEVELS (wagons keep it at)", x, y, PAPER, false);
                y += 11;
                for (var lv : dev.octocraft.logistics.Sites.targets(placed).entrySet()) {
                    String name = lv.getKey().replaceAll(".*:", "").replace('_', ' ');
                    int lvl = lv.getValue(), step = 16;
                    boolean held = dev.octocraft.logistics.Sites.holds(placed, lv.getKey());
                    // the box: hold this item here or not (a depot for one resource holds only what's ticked)
                    int[] box = {x, y - 1, 9, 9};
                    g.fill(box[0], box[1], box[0] + 9, box[1] + 9, PANEL_LIGHT);
                    if (held) g.fill(box[0] + 2, box[1] + 2, box[0] + 7, box[1] + 7, GREEN);
                    levelButtons.add(new LevelButton(box, placed.id, lv.getKey(), dev.octocraft.town.TownService.SITE_TOGGLE_HELD));
                    int have = placed.store.getOrDefault(lv.getKey(), 0);
                    Theme.line(g, f, name, w - 92, x + 13, y, held ? KHAKI : DIM, false);
                    if (held) {
                        int[] minus = {x + w - 46, y - 1, 10, 10}, plus = {x + w - 10, y - 1, 10, 10};
                        g.fill(minus[0], minus[1], minus[0] + 10, minus[1] + 10, PANEL_LIGHT);
                        g.fill(plus[0], plus[1], plus[0] + 10, plus[1] + 10, PANEL_LIGHT);
                        g.drawString(f, "-", minus[0] + 3, y, PAPER, false);
                        g.drawString(f, "+", plus[0] + 2, y, PAPER, false);
                        levelButtons.add(new LevelButton(minus, placed.id, lv.getKey(), Math.max(0, lvl - step)));
                        levelButtons.add(new LevelButton(plus, placed.id, lv.getKey(), lvl + step));
                        String v = String.valueOf(lvl);
                        g.drawString(f, v, x + w - 23 - f.width(v) / 2, y, have >= lvl ? GREEN : AMBER, false);
                    } else {
                        String v = have > 0 ? "not held (" + have + " left)" : "not held";
                        g.drawString(f, v, x + w - f.width(v), y, DIM, false);
                    }
                    y += 11;
                }
            }
            y += 4;
        }
        if (!t.cost().isEmpty() && (placed == null || !placed.complete)) {
            g.drawString(f, placed == null ? "COST" : "DELIVERED", x, y, PAPER, false);
            y += 11;
            for (var c : t.cost().entrySet()) {
                Defs.Supply s = Defs.SUPPLIES.client().get(c.getKey());
                int have = placed == null ? (s == null ? 0 : st.supply(s)) : placed.paid.getOrDefault(c.getKey(), 0);
                y = supplyLine(g, f, x, y, s, c.getKey(), have + "/" + c.getValue(), have >= c.getValue() ? GREEN : (placed == null ? RED : AMBER));
            }
            y += 4;
        }
        if (!t.effects().isEmpty()) {
            g.drawString(f, "EFFECTS", x, y, PAPER, false);
            y += 11;
            for (var ef : t.effects().entrySet()) {
                double v = ef.getValue();
                String label = ef.getKey().replace('_', ' ');
                g.drawString(f, label + " " + (v > 0 ? "+" : "") + (v == Math.rint(v) ? String.valueOf((int) v) : String.valueOf(v)), x, y, KHAKI, false);
                y += 10;
            }
            y += 4;
        }
        if (placed != null && placed.complete && t.production().isPresent()) {
            int[] pb = {x, y, w, 13};
            boolean hov = inside(pb, lastMx, lastMy);
            jobButton(g, f, pb, placed.paused ? "PAUSED - click to resume" : "Running - click to pause", hov, placed.paused);
            opButtons.add(new OpButton(pb, TownOpPayload.PAUSE, placed.id, 0, placed.paused ? 0 : 1, ""));
            y += 17;
            if (st.automate && t.production().get().selectable()) {
                int[] ab = {x, y, w, 13};
                jobButton(g, f, ab, placed.noAuto ? "Automation: leaves it alone" : "Automation: sets its lines", inside(ab, lastMx, lastMy), !placed.noAuto);
                opButtons.add(new OpButton(ab, TownOpPayload.AUTOMATE, placed.id, 0, placed.noAuto ? 1 : 0, ""));
                y += 17;
            }
            if (dev.octocraft.world.tech.TechService.TREE && dev.octocraft.town.Levels.has(placed.type.getPath())) y = levelRows(g, f, x, y, w, t, st, placed);
        }
        if (t.production().isPresent() && t.production().get().selectable()) {
            y = drawLines(g, f, x, y, w, t.production().get(), st, placed);
        } else if (t.production().isPresent()) {
            var p = t.production().get();
            g.drawString(f, "PRODUCTION  " + p.workers() + " workers", x, y, PAPER, false);
            y += 11;
            if (p.noRecipe()) {
                g.drawString(f, "Recipe not decided yet", x, y, DIM, false);
                y += 10;
            }
            for (var in : p.inputs().entrySet()) y = reqLine(g, f, x, y, in.getKey(), "-" + in.getValue(), RED);
            for (var out : p.outputs().entrySet()) y = reqLine(g, f, x, y, out.getKey(), "+" + out.getValue(), GREEN);
            if (placed != null && placed.complete) {
                g.drawString(f, "Workers " + placed.staffed + "/" + p.workers(), x, y + 2, placed.staffed < p.workers() ? AMBER : KHAKI, false);
                y += 12;
                if (!p.outputs().isEmpty()) y = capRow(g, f, x, y, w, placed, 0);
            }
            y += 4;
        }
        if (placed == null && hit != null) {
            String problem = ghostProblem(e, ghostOrigin(selectedTemplate(e)));
            if (problem != null)
                for (var line : f.split(Component.literal(problem), w)) {
                    g.drawString(f, line, x, y, RED, false);
                    y += 10;
                }
        }
        return y;
    }

    /** the building's level, what it works at, and the way up: what it costs, how far it is, or the technology it needs */
    private int levelRows(GuiGraphics g, Font f, int x, int y, int w, BuildingType t, TownState st, PlacedBuilding b) {
        g.drawString(f, "LEVEL " + dev.octocraft.town.Levels.name(b.level), x, y, PAPER, false);
        String out = Math.round(dev.octocraft.town.Levels.output(b.working) * 100) + "% output";
        g.drawString(f, out, x + w - f.width(out), y, b.working < b.level ? AMBER : KHAKI, false);
        y += 11;
        if (b.working < b.level && !b.paused && b.staffed > 0) {
            Theme.line(g, f, "Works at level " + dev.octocraft.town.Levels.name(b.working) + ": short of " + (b.working == 1 ? "coal" : "power"), w, x, y, AMBER, false);
            y += 10;
        }
        int[] r = {x, y, w, 13};
        if (b.levelTo > b.level) {
            jobButton(g, f, r, "Raising to " + dev.octocraft.town.Levels.name(b.levelTo) + " " + b.levelStep * 100 / dev.octocraft.town.Levels.STEPS + "% - click to call off", inside(r, lastMx, lastMy), true);
            opButtons.add(new OpButton(r, TownOpPayload.LEVEL, b.id, 0, 0, ""));
            return priorityRow(g, f, x, y + 17, w, b.id, b.priority);
        }
        if (b.level >= dev.octocraft.town.Levels.MAX) return y + 2;
        String no = dev.octocraft.town.TownService.levelRefusal(dev.octocraft.client.ClientState.snapshot, dev.octocraft.client.ClientState.myNation(), b);
        if (no != null) {
            for (var line : f.split(Component.literal(no), w)) { g.drawString(f, line, x, y, DIM, false); y += 10; }
            return y + 4;
        }
        boolean hov = inside(r, lastMx, lastMy);
        jobButton(g, f, r, "Raise to " + dev.octocraft.town.Levels.name(b.level + 1), hov, false);
        opButtons.add(new OpButton(r, TownOpPayload.LEVEL, b.id, 0, 1, ""));
        y += 17;
        for (var c : dev.octocraft.town.Levels.cost(t, b.level + 1).entrySet()) {
            Defs.Supply s = Defs.SUPPLIES.client().get(c.getKey());
            int have = s == null ? 0 : st.supply(s);
            y = supplyLine(g, f, x, y, s, c.getKey(), have + "/" + c.getValue(), have >= c.getValue() ? GREEN : AMBER);
        }
        return y + 4;
    }

    /** C19: High / Normal / Low construction priority of a site, road or earthwork */
    private int priorityRow(GuiGraphics g, Font f, int x, int y, int w, int id, int prio) {
        g.drawString(f, "PRIORITY", x, y + 2, PAPER, false);
        int bx = x + 48, bw = (w - 48) / 3;
        String[] names = {"High", "Normal", "Low"};
        int[] values = {Labour.HIGH, Labour.NORMAL, Labour.LOW};
        for (int i = 0; i < 3; i++) {
            int[] r = {bx + i * bw, y, bw - 2, 12};
            jobButton(g, f, r, names[i], inside(r, lastMx, lastMy), prio == values[i]);
            opButtons.add(new OpButton(r, TownOpPayload.PRIORITY, id, 0, values[i], ""));
        }
        return y + 16;
    }

    /** Production lines of a factory: per line its product (arrows to change it), inputs and outputs, status. */
    private int drawLines(GuiGraphics g, Font f, int x, int y, int w, BuildingType.Production p, TownState st, PlacedBuilding placed) {
        String style = placed != null ? placed.style : st.style;
        g.drawString(f, "PRODUCTION LINES", x, y, PAPER, false);
        y += 10;
        g.drawString(f, (placed == null ? p.workers() : dev.octocraft.town.Levels.hands(placed, p)) + " workers per running line", x, y, DIM, false);
        y += 12;
        if (placed == null) {                                   // build menu: what it can make, when lines open
            for (int i = 0; i < p.lineCount(); i++) {
                g.drawString(f, "Line " + (i + 1) + ": from " + p.lineTier(i).displayName(), x, y,
                        Lines.unlocked(p, i, st.tier) ? KHAKI : DIM, false);
                y += 10;
            }
            y += 3;
            g.drawString(f, "PRODUCTS", x, y, PAPER, false);
            y += 11;
            for (BuildingType.Recipe r : p.recipes()) {
                if (dev.octocraft.world.tech.TechService.gone("recipe:" + r.id())) continue;
                String tech = dev.octocraft.world.tech.TechService.refusal(dev.octocraft.client.ClientState.snapshot, dev.octocraft.client.ClientState.myNation(), "recipe:" + r.id(), r.label());
                Theme.line(g, f, tech == null ? r.label() : tech, w, x, y, tech == null ? KHAKI : DIM, false);
                y += 10;
                String model = modelName(r, style);
                if (model != null) {
                    Theme.line(g, f, model, w - 6, x + 6, y, DIM, false);
                    y += 10;
                }
                y = drawFlow(g, f, x + 6, y, r);
            }
            return y + 4;
        }
        for (int i = 0; i < p.lineCount(); i++) {
            if (!Lines.unlocked(p, i, st.tier)) {
                g.drawString(f, "Line " + (i + 1) + " - opens at " + p.lineTier(i).displayName(), x, y, DIM, false);
                y += 12;
                continue;
            }
            PlacedBuilding.Line l = i < placed.lines.size() ? placed.lines.get(i) : null;
            BuildingType.Recipe r = l == null ? null : p.recipe(l.recipe);
            int[] prev = {x, y - 1, 10, 10}, next = {x + w - 10, y - 1, 10, 10};
            g.fill(prev[0], prev[1], prev[0] + prev[2], prev[1] + prev[3], PANEL_LIGHT);
            g.fill(next[0], next[1], next[0] + next[2], next[1] + next[3], PANEL_LIGHT);
            g.drawString(f, "<", prev[0] + 2, y, PAPER, false);
            g.drawString(f, ">", next[0] + 3, y, PAPER, false);
            lineButtons.add(new LineButton(prev, placed.id, i, -1));
            lineButtons.add(new LineButton(next, placed.id, i, 1));
            String label = (i + 1) + "  " + (r == null ? "Idle" : r.label());
            Theme.line(g, f, label, w - 26, x + 13, y, r == null ? DIM : PAPER, false);
            y += 11;
            if (r == null) {
                y += 3;
                continue;
            }
            String model = modelName(r, style);
            if (model != null) {
                Theme.line(g, f, model, w - 6, x + 6, y, DIM, false);
                y += 10;
            }
            y = drawFlow(g, f, x + 6, y, r);
            if (placed.complete) {
                if (l.efficiency < 1) {                             // retooling bar
                    int bw = w - 6;
                    g.fill(x + 6, y + 1, x + 6 + bw, y + 4, 0xFF1E150F);
                    g.fill(x + 6, y + 1, x + 6 + (int) (bw * l.efficiency), y + 4, AMBER);
                    y += 6;
                }
                String status = l.status.isEmpty() ? "Starting" : l.status;
                for (var line : f.split(Component.literal(status), w - 6)) {
                    g.drawString(f, line, x + 6, y, status.startsWith("Producing") ? KHAKI : AMBER, false);
                    y += 10;
                }
                if (l.auto) {
                    BuildingType.Recipe own = p.recipe(l.own);
                    for (String s : new String[] {"Automatic, for " + l.why, "Your setting: " + (own == null ? "idle" : own.label())}) {
                        Theme.line(g, f, s, w - 6, x + 6, y, JOB_GOOD, false);
                        y += 10;
                    }
                } else y = capRow(g, f, x + 6, y, w - 6, placed, i);
            }
            y += 4;
        }
        return y;
    }

    /** a line's "stop at N in stock" with - and + (C15) */
    private int capRow(GuiGraphics g, Font f, int x, int y, int w, PlacedBuilding b, int line) {
        int cap = line < b.lines.size() ? b.lines.get(line).cap : 0;
        g.drawString(f, "Stop at", x, y + 1, DIM, false);
        int[] minus = {x + w - 66, y, 12, 11}, plus = {x + w - 12, y, 12, 11};
        jobButton(g, f, minus, "-", inside(minus, lastMx, lastMy), false);
        jobButton(g, f, plus, "+", inside(plus, lastMx, lastMy), false);
        String v = cap <= 0 ? "no cap" : shortCount(cap);
        g.drawString(f, v, x + w - 33 - f.width(v) / 2, y + 2, cap > 0 ? AMBER : KHAKI, false);
        opButtons.add(new OpButton(minus, TownOpPayload.CAP, b.id, line, capStep(cap, -1), ""));
        opButtons.add(new OpButton(plus, TownOpPayload.CAP, b.id, line, capStep(cap, 1), ""));
        return y + 14;
    }

    /** the stock items nothing in the economy uses (item keys) */
    private List<String> unused(TownState st) {
        List<String> out = new ArrayList<>();
        for (String k : st.stockpile.keySet())
            if (!Uses.used(TownState.item(k), types(), Defs.SUPPLIES.client())) out.add(k);
        return out;
    }

    /** the happiness score's parts, one line each */
    private static List<String> happinessLines(TownState st) {
        TownStats s = st.stats;
        List<String> out = new ArrayList<>();
        for (int i = 0; i < TownStats.NEEDS.size(); i++) {
            var n = TownStats.NEEDS.get(i);
            String extra = n.key().equals("variety") ? " (" + s.variety + " foods)" : "";
            out.add(n.label() + extra + ": " + s.needCover[i] + "%  " + (s.needPoints[i] >= 0 ? "+" : "") + s.needPoints[i]);
        }
        if (s.jobless != 0) out.add("Out of work: " + s.jobless);
        if (s.crowding != 0) out.add("Overcrowding: " + s.crowding);
        if (s.laws != 0) out.add("Laws and treasury: " + (s.laws > 0 ? "+" : "") + s.laws);
        if (s.buildings != 0) out.add("Buildings: " + (s.buildings > 0 ? "+" : "") + s.buildings);
        return out;
    }

    /** the town panel: happiness and its needs, the per-day ledger, the goods nothing uses */
    private int drawTownPanel(GuiGraphics g, Font f, int x, int y, int mx, int my, TownState st) {
        int w = RIGHT_W - 12;
        TownStats s = st.stats;
        g.drawString(f, "HAPPINESS", x, y, PAPER, false);
        String hv = s.happiness + "%";
        g.drawString(f, hv, x + w - f.width(hv), y, s.happiness >= 50 ? GREEN : s.happiness >= 30 ? AMBER : RED, false);
        y += 11;
        y = text(g, f, x, y, "Above 50 the town grows, below 30 people leave. Needs are worth points when met and cost some "
                + "when not (the services only once the town has grown).", DIM);
        for (int i = 0; i < TownStats.NEEDS.size(); i++) {
            var n = TownStats.NEEDS.get(i);
            String label = n.label() + (n.key().equals("variety") ? " (" + s.variety + ")" : "");
            String pts = (s.needPoints[i] >= 0 ? "+" : "") + s.needPoints[i];
            Theme.line(g, f, label, w - 60, x, y, KHAKI, false);
            String cov = s.needCover[i] + "%";
            g.drawString(f, cov, x + w - 30 - f.width(cov), y, s.needCover[i] >= 100 ? GREEN : s.needCover[i] >= 50 ? AMBER : RED, false);
            g.drawString(f, pts, x + w - f.width(pts), y, s.needPoints[i] >= 0 ? GREEN : RED, false);
            y += 10;
        }
        String[][] other = {{"Out of work", String.valueOf(s.jobless)}, {"Overcrowding", String.valueOf(s.crowding)},
                {"Laws and treasury", String.valueOf(s.laws)}, {"Buildings", String.valueOf(s.buildings)}};
        for (String[] o : other) {
            if (o[1].equals("0")) continue;
            int v = Integer.parseInt(o[1]);
            g.drawString(f, o[0], x, y, KHAKI, false);
            String pv = (v > 0 ? "+" : "") + v;
            g.drawString(f, pv, x + w - f.width(pv), y, v >= 0 ? GREEN : RED, false);
            y += 10;
        }
        y += 6;
        y = drawPeopleUse(g, f, x, y, w, mx, my, st);
        g.drawString(f, "LEDGER", x, y, PAPER, false);
        y += 11;
        if (st.ledger.isEmpty()) y = text(g, f, x, y, "Nothing made or used yet.", DIM);
        int shown = 0;
        for (var day : st.ledger.descendingMap().entrySet()) {
            if (shown++ >= 2) break;
            g.drawString(f, (day.getKey() == st.ledger.lastKey() ? "Today" : "Day " + (day.getKey() + 1)) + "  made / used", x, y, DIM, false);
            y += 10;
            List<Map.Entry<String, int[]>> rows = new ArrayList<>(day.getValue().entrySet());
            rows.sort((a, b) -> (b.getValue()[0] + b.getValue()[1]) - (a.getValue()[0] + a.getValue()[1]));
            for (var r : rows.subList(0, Math.min(rows.size(), 16))) {
                ItemStack icon = new ItemStack(TownState.item(r.getKey()));
                g.pose().pushPose();
                g.pose().translate(x, y - 1, 0);
                g.pose().scale(0.6f, 0.6f, 1f);
                g.renderItem(icon, 0, 0);
                g.pose().popPose();
                Theme.line(g, f, icon.getHoverName().getString(), w - 72, x + 12, y, KHAKI, false);
                String made = r.getValue()[0] > 0 ? "+" + shortCount(r.getValue()[0]) : "", usedN = r.getValue()[1] > 0 ? "-" + shortCount(r.getValue()[1]) : "";
                g.drawString(f, made, x + w - 32 - f.width(made), y, GREEN, false);
                g.drawString(f, usedN, x + w - f.width(usedN), y, RED, false);
                y += 10;
            }
            if (rows.size() > 16) y = text(g, f, x, y, "+" + (rows.size() - 16) + " more", DIM);
            y += 3;
        }
        y += 4;
        // C35 + C21: pathways and the goods kept back from building supplies
        g.drawString(f, "BUILDING", x, y, PAPER, false);
        y += 11;
        int[] pb = {x, y, w, 13};
        jobButton(g, f, pb, st.autoPaths ? "Pathways to new buildings: ON" : "Pathways to new buildings: OFF", inside(pb, mx, my), st.autoPaths);
        opButtons.add(new OpButton(pb, TownOpPayload.AUTO_PATHS, 0, 0, st.autoPaths ? 0 : 1, ""));
        y += 15;
        y = text(g, f, x, y, "When a building is finished the builders lay a narrow path from its door to the nearest road "
                + "(low priority; it costs work and stone).", DIM);
        y += 2;
        g.drawString(f, "Never spent on supplies", x, y, KHAKI, false);
        y += 10;
        if (st.neverSpend.isEmpty()) y = text(g, f, x, y, "None. Ctrl + click a good in the stock bar to keep it back.", DIM);
        for (String k : st.neverSpend) {
            int[] nb = {x, y, w, 12};
            String nm = new ItemStack(TownState.item(k)).getHoverName().getString();
            jobButton(g, f, nb, dev.octocraft.client.army.MapKeys.ellipsis(f, nm, w - 50) + "  (click: allow)", inside(nb, mx, my), true);
            opButtons.add(new OpButton(nb, TownOpPayload.NEVER_SPEND, 0, 0, 0, k));
            y += 14;
        }
        y += 4;
        List<String> idle = unused(st);
        g.drawString(f, "NOTHING USES", x, y, PAPER, false);
        y += 11;
        if (idle.isEmpty()) return text(g, f, x, y, "Every good in stock has a use.", DIM);
        StringBuilder names = new StringBuilder();
        for (String k : idle) names.append(names.length() > 0 ? ", " : "").append(new ItemStack(TownState.item(k)).getHoverName().getString())
                .append(" ").append(st.stockpile.getOrDefault(k, 0));
        y = text(g, f, x, y, names.toString(), RED);
        int[] db = {x, y + 2, w, 13};
        jobButton(g, f, db, "Throw all of these out", inside(db, mx, my), false);
        opButtons.add(new OpButton(db, TownOpPayload.DISCARD, 0, 0, 0, ""));
        return y + 17;
    }

    /** the foods and luxuries in stock, each with a button: the people use it, or it is kept for the stockpile */
    private int drawPeopleUse(GuiGraphics g, Font f, int x, int y, int w, int mx, int my, TownState st) {
        g.drawString(f, "WHAT THE PEOPLE USE", x, y, PAPER, false);
        y += 11;
        y = text(g, f, x, y, "Click USED to keep a good for the stockpile. Factories, builders, the army and trade can still take it.", DIM);
        boolean any = false;
        for (String id : new String[]{dev.octocraft.town.Luxuries.SUPPLY, dev.octocraft.town.Food.SUPPLY}) {
            Defs.Supply s = Defs.SUPPLIES.client().get(id);
            if (s == null) continue;
            java.util.Set<String> keys = new java.util.TreeSet<>(st.keptFromPeople);
            keys.addAll(st.stockpile.keySet());
            keys.removeIf(k -> s.value(TownState.item(k)) <= 0);
            if (keys.isEmpty()) continue;
            any = true;
            g.drawString(f, s.name(), x, y + 1, KHAKI, false);
            y += 12;
            for (String k : keys) {
                boolean used = st.peopleMayUse(k);
                ItemStack icon = new ItemStack(TownState.item(k));
                g.pose().pushPose();
                g.pose().translate(x, y, 0);
                g.pose().scale(0.6f, 0.6f, 1f);
                g.renderItem(icon, 0, 0);
                g.pose().popPose();
                String n = shortCount(st.stockpile.getOrDefault(k, 0));
                g.drawString(f, dev.octocraft.client.army.MapKeys.ellipsis(f, icon.getHoverName().getString(), w - 56 - f.width(n)), x + 12, y + 1, KHAKI, false);
                g.drawString(f, n, x + w - 40 - f.width(n), y + 1, PAPER, false);
                int[] b = {x + w - 36, y - 1, 36, 12};
                jobButton(g, f, b, used ? "USED" : "KEPT", inside(b, mx, my), !used);
                opButtons.add(new OpButton(b, TownOpPayload.KEEP, 0, 0, used ? 1 : 0, k));
                y += 13;
            }
            if (keys.stream().noneMatch(k -> st.peopleMayUse(k) && st.stockpile.getOrDefault(k, 0) > 0))
                y = text(g, f, x, y, id.equals(dev.octocraft.town.Food.SUPPLY) ? "No food left for the people: they will go hungry!" : "No luxuries for the people: they grow less happy.", RED);
            y += 2;
        }
        if (!any) y = text(g, f, x, y, "No food or luxuries in stock.", DIM);
        return y + 6;
    }

    /** one row: input icons with counts, an arrow, output icons with counts (power and cycle time after) */
    private static int drawFlow(GuiGraphics g, Font f, int x, int y, BuildingType.Recipe r) {
        int cx = x;
        for (var in : r.inputs().entrySet()) cx = flowItem(g, f, cx, y, in.getKey(), in.getValue());
        g.drawString(f, ">", cx, y, DIM, false);
        cx += 8;
        for (var out : r.outputs().entrySet()) cx = flowItem(g, f, cx, y, out.getKey(), out.getValue());
        String extra = (int) r.cycleSeconds() + "s" + (r.power() > 0 ? " " + r.power() + " hp" : "");
        int right = x + RIGHT_W - 18;
        if (cx + 4 + f.width(extra) > right) y += 10;           // a long recipe: time and power on their own row
        g.drawString(f, extra, right - f.width(extra), y, DIM, false);
        return y + 11;
    }

    private static int flowItem(GuiGraphics g, Font f, int x, int y, ItemReq req, int n) {
        g.pose().pushPose();
        g.pose().translate(x, y - 1, 0);
        g.pose().scale(0.6f, 0.6f, 1f);
        g.renderItem(req.icon(), 0, 0);
        g.pose().popPose();
        String c = String.valueOf(n);
        g.drawString(f, c, x + 10, y, KHAKI, false);
        return x + 12 + f.width(c);
    }

    /** the culture's real model name for a recipe's first output ("Karabiner 98k"), if the language has one */
    private static String modelName(BuildingType.Recipe r, String style) {
        if (r.outputs().isEmpty()) return null;
        ItemReq out = r.outputs().keySet().iterator().next();
        if (out.item() == null) return null;
        ResourceLocation id = BuiltInRegistries.ITEM.getKey(out.item());
        String key = "model." + id.getNamespace() + "." + id.getPath() + "." + style;
        return net.minecraft.client.resources.language.I18n.exists(key) ? net.minecraft.client.resources.language.I18n.get(key) : null;
    }

    /** steps a line to the previous/next product (through "idle") and asks the server */
    private void stepLine(int buildingId, int line, int dir) {
        TownState st = state();
        if (st == null) return;
        PlacedBuilding b = st.building(buildingId).orElse(null);
        var p = b == null ? null : types().get(b.type) == null ? null : types().get(b.type).type().production().orElse(null);
        if (p == null || !p.selectable()) return;
        String cur = line < b.lines.size() ? b.lines.get(line).recipe : "";
        int n = p.recipes().size();                             // positions 0..n-1 = products, n = idle
        int at = p.recipeIndex(cur);
        if (at < 0) at = n;
        var mine = dev.octocraft.client.ClientState.myNation();
        String culture = mine == null ? null : mine.culture;
        int nextAt = Math.floorMod(at + dir, n + 1);
        var e = types().get(b.type);
        var box = b.template(e).box(b.origin, b.rotation);
        TownRecord t = town();
        var land = t == null ? null : land(t);
        int cx = (box.minX() + box.maxX()) / 2, cz = (box.minZ() + box.maxZ()) / 2;
        java.util.function.IntPredicate skip = k2 -> land != null && !p.recipes().get(k2).usableAt(res -> land.deposit(res, cx, cz))
                || !dev.octocraft.world.tech.TechService.allowed(dev.octocraft.client.ClientState.snapshot, mine, "recipe:" + p.recipes().get(k2).id());
        for (int k = 0; k < n && nextAt != n && skip.test(nextAt); k++)
            nextAt = Math.floorMod(nextAt + dir, n + 1);                // past products this nation doesn't make
        String id = nextAt == n ? "" : p.recipes().get(nextAt).id();
        PacketDistributor.sendToServer(new dev.octocraft.network.SetLinePayload(townId, buildingId, line, id));
    }

    private static int supplyLine(GuiGraphics g, Font f, int x, int y, Defs.Supply s, String id, String amount, int color) {
        if (s != null) {
            g.pose().pushPose();
            g.pose().translate(x, y - 1, 0);
            g.pose().scale(0.6f, 0.6f, 1f);
            g.renderItem(s.iconStack(), 0, 0);
            g.pose().popPose();
        }
        g.drawString(f, s == null ? id : s.name(), x + 13, y, KHAKI, false);
        g.drawString(f, amount, x + RIGHT_W - 14 - f.width(amount), y, color, false);
        return y + 11;
    }

    private static int reqLine(GuiGraphics g, Font f, int x, int y, ItemReq req, String amount, int color) {
        g.pose().pushPose();
        g.pose().translate(x, y - 1, 0);
        g.pose().scale(0.6f, 0.6f, 1f);
        g.renderItem(req.icon(), 0, 0);
        g.pose().popPose();
        g.drawString(f, req.label(), x + 13, y, KHAKI, false);
        g.drawString(f, amount, x + RIGHT_W - 14 - f.width(amount), y, color, false);
        return y + 11;
    }

    private static String shortCount(int n) {
        if (n < 1000) return String.valueOf(n);
        if (n < 10000) return String.format("%.1fk", n / 1000.0);
        return (n / 1000) + "k";
    }

    private String name(ResourceLocation type) {
        var e = types().get(type);
        return e == null ? type.getPath() : e.type().name();
    }
}
