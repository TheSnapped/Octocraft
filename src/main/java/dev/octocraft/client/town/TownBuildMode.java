package dev.octocraft.client.town;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.octocraft.client.ClientTowns;
import dev.octocraft.client.WorldGfx;
import dev.octocraft.client.camera.CameraMode;
import dev.octocraft.client.camera.TopDownCamera;
import dev.octocraft.network.DevelopPayload;
import dev.octocraft.network.PlaceBuildingPayload;
import dev.octocraft.network.PlaceRoadPayload;
import dev.octocraft.network.RemoveBuildingPayload;
import dev.octocraft.network.WithdrawPayload;
import dev.octocraft.town.BuildingTemplate;
import dev.octocraft.town.BuildingType;
import dev.octocraft.town.BuildingTypes;
import dev.octocraft.town.Defs;
import dev.octocraft.town.Ground;
import dev.octocraft.town.ItemReq;
import dev.octocraft.town.PlacedBuilding;
import dev.octocraft.town.PlacedRoad;
import dev.octocraft.town.Placement;
import dev.octocraft.town.TownService;
import dev.octocraft.town.TownState;
import dev.octocraft.town.TownStats;
import dev.octocraft.world.SettlementTier;
import dev.octocraft.world.TownRecord;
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
    static final int PANEL = 0xE0262B1A, PANEL_LIGHT = 0xE0353B24, EDGE = 0xFF6B6F3A, KHAKI = 0xFFD9CBA0,
            PAPER = 0xFFEDE3C4, RED = 0xFFD0503C, GREEN = 0xFF8FC07A, DIM = 0xFF8A8670, AMBER = 0xFFE0A040, OLIVE = 0xFF4B5320;
    static final int TOP = 20, LEFT_W = 124, RIGHT_W = 160, BOTTOM = 26, ROW = 13, STOCK_X = 46, STOCK_STEP = 26;
    /** Category order in the build menu; unknown categories follow. Roads always come last. */
    static final List<String> CATEGORY_ORDER = List.of("civic", "housing", "services", "industry", "military", "logistics");
    static final int LEVEL_PANEL = -2;

    private final UUID townId;
    private ResourceLocation selected;
    private String selectedRoad;
    private int[] roadStart;
    private int roadWidth = 3;
    private Rotation rotation = Rotation.NONE;
    private BlockHitResult hit;
    private int hoveredBuilding = -1, inspected = -1, confirmRemove = -1;
    private long confirmUntil;
    private double mouseX, mouseY;
    /** Test driver hook: when set, used instead of the real mouse position for world picking. */
    public double[] debugCursor;

    public TownBuildMode(UUID townId) {
        this.townId = townId;
    }

    public UUID townId() { return townId; }

    public void select(ResourceLocation type) {
        selected = type;
        selectedRoad = null;
        roadStart = null;
        if (type != null) inspected = -1;
    }

    public void selectRoad(String road) {
        selectedRoad = road;
        selected = null;
        roadStart = null;
        if (road != null) inspected = -1;
    }

    public void setRoadWidth(int w) { roadWidth = Math.max(PlacedRoad.MIN_WIDTH, Math.min(PlacedRoad.MAX_WIDTH, w)); }

    public void showLevelPanel() {
        select(null);
        inspected = LEVEL_PANEL;
    }

    public ResourceLocation selected() { return selected; }

    @Override
    public String title() { return "Town planning"; }

    @Override
    public String help() {
        if (selectedRoad != null)
            return (roadStart == null ? "LMB start" : "LMB end") + "  2-5 width  Shift 45 deg  RMB/Esc cancel  WASD pan";
        return selected != null ? "LMB place  R rotate  Shift keep placing  RMB/Esc cancel  WASD pan"
                : "LMB inspect  RMB remove  WASD pan  Q/E turn  scroll zoom  Esc/B leave";
    }

    @Override
    public void onEnter(TopDownCamera cam) {
        cam.setZoom(55);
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
                for (PlacedRoad r : st.roads)
                    for (PlacedRoad.Column c : r.columns())
                        if (c.x() == p.getX() && c.z() == p.getZ()) hoveredBuilding = r.id;
        }
    }

    /** Where the selected building would go: origin (min corner), or null. */
    private BlockPos ghostOrigin(BuildingTemplate tpl) {
        if (hit == null) return null;
        BlockPos c = hit.getBlockPos();
        int y = Ground.groundY(level(), c.getX(), c.getZ());
        return tpl.originCentredOn(new BlockPos(c.getX(), y, c.getZ()), rotation);
    }

    private String ghostProblem(BuildingTypes.Entry e, BlockPos origin) {
        TownRecord t = town();
        TownState st = state();
        if (t == null || st == null) return "Town data not loaded yet";
        if (origin == null) return "Point at the ground";
        return Placement.check(t, st, types(), e, origin, rotation);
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
        return Placement.checkRoad(t, st, types(), road, a[0], a[1], b[0], b[1], roadWidth);
    }

    // ================= input =================

    @Override
    public boolean mouseClicked(double mx, double my, int button, TopDownCamera cam) {
        if (clickPanels(mx, my, button)) return true;
        TownState st = state();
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
                BlockPos origin = ghostOrigin(e.template(style()));
                String problem = ghostProblem(e, origin);
                if (problem != null) notice(problem);
                else {
                    PacketDistributor.sendToServer(new PlaceBuildingPayload(townId, selected, origin, rotation.ordinal()));
                    if (!Screen.hasShiftDown()) selected = null;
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
            if (confirmRemove == hoveredBuilding && now < confirmUntil) {
                PacketDistributor.sendToServer(new RemoveBuildingPayload(townId, hoveredBuilding));
                confirmRemove = -1;
                inspected = -1;
            } else {
                confirmRemove = hoveredBuilding;
                confirmUntil = now + 60;
                notice("Right-click again to remove " + label(st, hoveredBuilding));
            }
            return true;
        }
        return false;
    }

    private String label(TownState st, int id) {
        var b = st.building(id);
        if (b.isPresent()) return name(b.get().type);
        var r = st.road(id);
        if (r.isPresent()) {
            Defs.Road road = Defs.ROADS.client().get(r.get().type);
            return road == null ? "road" : road.name().toLowerCase();
        }
        return "it";
    }

    @Override
    public boolean keyPressed(int key, int scanCode, int modifiers, TopDownCamera cam) {
        if (key == GLFW.GLFW_KEY_R && selected != null) {
            rotation = rotation.getRotated(Screen.hasShiftDown() ? Rotation.COUNTERCLOCKWISE_90 : Rotation.CLOCKWISE_90);
            return true;
        }
        if (selectedRoad != null && key >= GLFW.GLFW_KEY_2 && key <= GLFW.GLFW_KEY_5) {
            setRoadWidth(key - GLFW.GLFW_KEY_0);
            return true;
        }
        if (key == GLFW.GLFW_KEY_ESCAPE && (selected != null || selectedRoad != null || inspected != -1)) {
            if (roadStart != null) roadStart = null;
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
        return isOverUi(mx, my);   // no zooming while scrolling over panels
    }

    /**
     * The HUD is laid out in virtual units, scaled so the screen is always at least ~640 units wide
     * (at 1080p with GUI scale 4 the plain GUI would only be 480 wide and the panels would cover the map).
     */
    static float ui() {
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

    private boolean rightPanelVisible() { return selected != null || selectedRoad != null || inspected != -1; }

    /** The "Develop" button in the top bar (virtual coordinates). */
    private int[] developButton(Font f, int w) {
        TownRecord t = town();
        if (t == null || t.tier().next() == null) return null;
        String label = "DEVELOP > " + t.tier().next().displayName();
        int bw = f.width(label) + 12;
        return new int[]{w - bw - 4, 3, bw, TOP - 6};
    }

    /** The Develop confirm button inside the level panel. */
    private int[] levelPanelButton(int w, int h) {
        return new int[]{w - RIGHT_W + 6, h - BOTTOM - 26, RIGHT_W - 12, 16};
    }

    private static boolean inside(int[] r, double x, double y) {
        return r != null && x >= r[0] && x < r[0] + r[2] && y >= r[1] && y < r[1] + r[3];
    }

    private boolean clickPanels(double guiX, double guiY, int button) {
        if (!isOverUi(guiX, guiY)) return false;
        double mx = guiX / ui(), my = guiY / ui();
        int w = vw(), h = vh();
        Font f = Minecraft.getInstance().font;
        if (inside(developButton(f, w), mx, my)) {
            if (inspected == LEVEL_PANEL) inspected = -1;
            else showLevelPanel();
            return true;
        }
        if (inspected == LEVEL_PANEL && inside(levelPanelButton(w, h), mx, my)) {
            PacketDistributor.sendToServer(new DevelopPayload(townId));
            return true;
        }
        if (selectedRoad != null && mx > w - RIGHT_W) {          // width buttons
            int bx = w - RIGHT_W + 6, by = TOP + 40;
            for (int wd = PlacedRoad.MIN_WIDTH; wd <= PlacedRoad.MAX_WIDTH; wd++) {
                int x0 = bx + (wd - PlacedRoad.MIN_WIDTH) * 22;
                if (mx >= x0 && mx < x0 + 20 && my >= by && my < by + 14) setRoadWidth(wd);
            }
            return true;
        }
        if (mx < LEFT_W && my >= TOP) {
            for (Row r : rows()) {
                if (my < r.y || my >= r.y + ROW) continue;
                if (r.type != null) select(r.type.equals(selected) ? null : r.type);
                if (r.road != null) selectRoad(r.road.equals(selectedRoad) ? null : r.road);
                return true;
            }
            return true;
        }
        if (my > h - BOTTOM) {                                    // stockpile: left = a stack, right = one
            TownState st = state();
            if (st == null) return true;
            int x = stockStart(f);
            for (var e : st.stockpile.entrySet()) {
                if (mx >= x && mx < x + STOCK_STEP) {
                    Item item = TownState.item(e.getKey());
                    PacketDistributor.sendToServer(new WithdrawPayload(townId, BuiltInRegistries.ITEM.getKey(item),
                            button == GLFW.GLFW_MOUSE_BUTTON_RIGHT ? 1 : item.getDefaultMaxStackSize()));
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
                    BlockPos p = new BlockPos(col.x(), Ground.groundY(level, col.x(), col.z()), col.z());
                    WorldGfx.ghost(pose, road.blockFor(col.edge(), r.width).defaultBlockState(), p, 1f, 0.8f, 0.55f, 0.45f);
                }
                if (hl) for (var col : cols) {
                    int y = Ground.groundY(level, col.x(), col.z());
                    WorldGfx.box(pose, new AABB(col.x(), y + 1.01, col.z(), col.x() + 1, y + 1.02, col.z() + 1), 1f, 1f, 0.9f, 0.9f);
                }
            }
        }
        if (selected != null) {
            var e = types().get(selected);
            if (e != null) {
                BuildingTemplate tpl = e.template(style());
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
                for (var col : PlacedRoad.columns(start[0], start[1], end[0], end[1], roadWidth)) {
                    BlockPos p = new BlockPos(col.x(), Ground.groundY(level, col.x(), col.z()), col.z());
                    WorldGfx.ghost(pose, road.blockFor(col.edge(), roadWidth).defaultBlockState(), p, r, g, b, 0.65f);
                }
            }
        }
        WorldGfx.flush();
        pose.popPose();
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

    private record Row(int y, String header, ResourceLocation type, String road) {}

    private List<Row> rows() {
        Map<String, List<BuildingTypes.Entry>> byCat = new LinkedHashMap<>();
        List<String> cats = new ArrayList<>(CATEGORY_ORDER);
        for (var e : types().values()) {
            if (!e.type().placeable()) continue;
            if (!cats.contains(e.type().category())) cats.add(e.type().category());
            byCat.computeIfAbsent(e.type().category(), k -> new ArrayList<>()).add(e);
        }
        List<Row> out = new ArrayList<>();
        int y = TOP + 18;
        for (String cat : cats) {
            List<BuildingTypes.Entry> list = byCat.get(cat);
            if (list == null) continue;
            out.add(new Row(y, cat.toUpperCase(), null, null));
            y += ROW;
            for (var e : list) {
                out.add(new Row(y, null, e.id(), null));
                y += ROW;
            }
            y += 3;
        }
        List<Map.Entry<String, Defs.Road>> roads = new ArrayList<>(Defs.ROADS.client().entrySet());
        roads.sort((a, b) -> a.getValue().order() - b.getValue().order());
        if (!roads.isEmpty()) {
            out.add(new Row(y, "ROADS", null, null));
            y += ROW;
            for (var r : roads) {
                out.add(new Row(y, null, null, r.getKey()));
                y += ROW;
            }
        }
        return out;
    }

    @Override
    public void renderHud(GuiGraphics g, int guiX, int guiY, float pt, TopDownCamera cam) {
        mouseX = guiX;
        mouseY = guiY;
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

        // ---- top bar ----
        g.fill(0, 0, w, TOP, PANEL);
        g.fill(0, TOP - 1, w, TOP, EDGE);
        String name = t == null ? "No town" : t.name().toUpperCase() + "  " + t.tier().displayName();
        g.drawString(f, name, 6, 6, PAPER, false);
        int[] dev = developButton(f, w);
        if (st != null) {
            TownStats s = st.stats;
            int x = Math.max(6 + f.width(name) + 16, LEFT_W + 6);
            x = stat(g, f, x, "Pop", s.population + "/" + s.housing, s.population >= s.housing && s.housing > 0 ? AMBER : KHAKI);
            x = stat(g, f, x, "Jobs", s.employed + "/" + s.jobs, s.employed < s.jobs ? AMBER : KHAKI);
            x = stat(g, f, x, "Happiness", s.happiness + "%", s.happiness >= 50 ? GREEN : s.happiness >= 30 ? AMBER : RED);
            x = stat(g, f, x, "Quality of life", s.qualityOfLife + "%", s.qualityOfLife >= 50 ? GREEN : AMBER);
            x = stat(g, f, x, "Stock", s.stored + "/" + s.storage, s.stored >= s.storage ? RED : KHAKI);
            stat(g, f, x, "Sites", String.valueOf(s.sites), KHAKI);
        } else {
            g.drawString(f, "Waiting for town data...", LEFT_W + 6, 6, DIM, false);
        }
        if (dev != null) {
            boolean ready = st != null && levelMissing(st, t) == null;
            boolean hover = inside(dev, mx, my);
            g.fill(dev[0], dev[1], dev[0] + dev[2], dev[1] + dev[3], inspected == LEVEL_PANEL ? OLIVE : hover ? PANEL_LIGHT : 0xFF1E2214);
            g.renderOutline(dev[0], dev[1], dev[2], dev[3], ready ? AMBER : EDGE);
            g.drawString(f, "DEVELOP > " + t.tier().next().displayName(), dev[0] + 6, dev[1] + 4, ready ? AMBER : KHAKI, false);
        }

        // ---- build list ----
        g.fill(0, TOP, LEFT_W, h - BOTTOM, PANEL);
        g.fill(LEFT_W - 1, TOP, LEFT_W, h - BOTTOM, EDGE);
        g.drawString(f, "CONSTRUCTION", 6, TOP + 5, PAPER, false);
        for (Row r : rows()) {
            if (r.header != null) {
                g.drawString(f, r.header, 6, r.y + 3, DIM, false);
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
            } else {
                Defs.Road road = Defs.ROADS.client().get(r.road);
                label = road.name();
                min = road.minTier();
                sel = r.road.equals(selectedRoad);
            }
            boolean locked = t != null && t.tier().ordinal() < min.ordinal();
            boolean hover = mx < LEFT_W && my >= r.y && my < r.y + ROW;
            if (sel) g.fill(2, r.y, LEFT_W - 3, r.y + ROW, OLIVE);
            else if (hover) g.fill(2, r.y, LEFT_W - 3, r.y + ROW, PANEL_LIGHT);
            g.drawString(f, label, 10, r.y + 3, locked ? DIM : KHAKI, false);
        }

        // ---- right panel ----
        if (rightPanelVisible() && st != null) {
            int x0 = w - RIGHT_W;
            g.fill(x0, TOP, w, h - BOTTOM, PANEL);
            g.fill(x0, TOP, x0 + 1, h - BOTTOM, EDGE);
            if (inspected == LEVEL_PANEL && t != null) drawLevelPanel(g, f, x0 + 6, TOP + 6, w, h, mx, my, t, st);
            else if (selectedRoad != null) drawRoadPanel(g, f, x0 + 6, TOP + 6, st, mx, my);
            else if (selected != null && types().get(selected) != null) drawTypeInfo(g, f, x0 + 6, TOP + 6, types().get(selected), st, null);
            else if (st.building(inspected).isPresent()) {
                PlacedBuilding b = st.building(inspected).get();
                var e = types().get(b.type);
                if (e != null) drawTypeInfo(g, f, x0 + 6, TOP + 6, e, st, b);
            } else st.road(inspected).ifPresent(r -> drawPlacedRoad(g, f, x0 + 6, TOP + 6, r));
        }

        // ---- supplies + stockpile strip ----
        g.fill(0, h - BOTTOM, w, h, PANEL);
        g.fill(0, h - BOTTOM, w, h - BOTTOM + 1, EDGE);
        g.drawString(f, "STOCK", 6, h - BOTTOM + 9, PAPER, false);
        if (st != null) {
            int x = STOCK_X;
            List<FormattedCharSequence> tip = null;
            for (var e : supplies()) {
                int units = st.supply(e.getValue());
                drawStockCell(g, f, x, h, e.getValue().iconStack(), shortCount(units), AMBER);
                if (mx >= x && mx < x + STOCK_STEP && my > h - BOTTOM)
                    tip = List.of(Component.literal(e.getValue().name() + " supply: " + units).getVisualOrderText(),
                            Component.literal("Counts " + itemsText(e.getValue())).getVisualOrderText());
                x += STOCK_STEP;
            }
            g.fill(x + 2, h - BOTTOM + 4, x + 3, h - 3, EDGE);
            x += 8;
            for (var e : st.stockpile.entrySet()) {
                if (x > w - STOCK_STEP) break;
                ItemStack stack = new ItemStack(TownState.item(e.getKey()));
                drawStockCell(g, f, x, h, stack, shortCount(e.getValue()), PAPER);
                if (mx >= x && mx < x + STOCK_STEP && my > h - BOTTOM)
                    tip = List.of(stack.getHoverName().getVisualOrderText(),
                            Component.literal(e.getValue() + " in stock  (LMB: take a stack, RMB: take one)").getVisualOrderText());
                x += STOCK_STEP;
            }
            if (st.stockpile.isEmpty()) g.drawString(f, "Empty. Deliver materials to a Supply Crate.", x, h - BOTTOM + 9, DIM, false);
            if (tip != null) g.renderTooltip(f, tip, mx, my - 10);
        }

        // ---- hovered building tooltip ----
        if (hoveredBuilding >= 0 && st != null && selected == null && selectedRoad == null && !isOverUi(guiX, guiY)) {
            List<FormattedCharSequence> lines = new ArrayList<>();
            st.building(hoveredBuilding).ifPresent(b -> {
                var e = types().get(b.type);
                if (e == null) return;
                lines.add(Component.literal(e.type().name()).getVisualOrderText());
                if (!b.complete) {
                    int sc = b.template(e).solidCount;
                    lines.add(Component.literal("Construction " + (sc == 0 ? 100 : b.placed * 100 / sc) + "%").getVisualOrderText());
                }
                if (!b.status.isEmpty()) lines.add(Component.literal(b.status).getVisualOrderText());
            });
            st.road(hoveredBuilding).ifPresent(r -> {
                lines.add(Component.literal(label(st, r.id) + ", " + r.width + " wide").getVisualOrderText());
                if (!r.complete) lines.add(Component.literal("Construction " + r.step * 100 / Math.max(1, r.columns().size()) + "%").getVisualOrderText());
                if (!r.status.isEmpty()) lines.add(Component.literal(r.status).getVisualOrderText());
            });
            if (!lines.isEmpty()) g.renderTooltip(f, lines, mx, my);
        }

        // ---- notice + help ----
        if (mc.level != null && mc.level.getGameTime() - ClientTowns.noticeTime < 80 && !ClientTowns.notice.isEmpty()) {
            int nw = f.width(ClientTowns.notice);
            int nx = (LEFT_W + (rightPanelVisible() ? w - RIGHT_W : w)) / 2 - nw / 2;
            g.fill(nx - 6, TOP + 8, nx + nw + 6, TOP + 22, 0xE0401812);
            g.drawString(f, ClientTowns.notice, nx, TOP + 11, PAPER, false);
        }
        int left = LEFT_W, right = rightPanelVisible() ? w - RIGHT_W : w;
        String help = help();
        if (f.width(help) + 12 <= right - left)
            g.drawString(f, help, (left + right) / 2 - f.width(help) / 2, h - BOTTOM - 11, 0xC0D9CBA0, true);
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
        g.renderItem(stack, x, h - BOTTOM + 3);
        g.pose().pushPose();
        g.pose().translate(0, 0, 200);
        g.pose().scale(0.75f, 0.75f, 1f);
        g.drawString(f, n, (int) ((x + 8) / 0.75f) - f.width(n) / 2, (int) ((h - 6) / 0.75f), color, true);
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

    private void drawLevelPanel(GuiGraphics g, Font f, int x, int y, int w, int h, int mx, int my, TownRecord t, TownState st) {
        SettlementTier next = t.tier().next();
        g.drawString(f, "DEVELOP TO " + next.displayName().toUpperCase(), x, y, PAPER, false);
        y += 12;
        g.drawString(f, "Land: " + side(t.tier()) + " -> " + side(next) + " blocks", x, y, DIM, false);
        y += 13;
        Defs.Level req = Defs.LEVELS.client().get(next.getSerializedName());
        if (req == null) {
            g.drawString(f, "No requirements defined.", x, y, RED, false);
            return;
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
        int[] b = levelPanelButton(w, h);
        boolean hover = inside(b, mx, my);
        g.fill(b[0], b[1], b[0] + b[2], b[1] + b[3], missing == null ? (hover ? 0xFF6B7A2E : OLIVE) : 0xFF1E2214);
        g.renderOutline(b[0], b[1], b[2], b[3], missing == null ? AMBER : EDGE);
        String label = missing == null ? "DEVELOP NOW" : "Not ready";
        g.drawString(f, label, b[0] + b[2] / 2 - f.width(label) / 2, b[1] + 4, missing == null ? PAPER : DIM, false);
    }

    private static int side(SettlementTier t) { return (t.claimRadius * 2 + 1) * 16; }

    private static int check(GuiGraphics g, Font f, int x, int y, String label, int have, int need) {
        g.drawString(f, (have >= need ? "+ " : "- ") + label, x, y, have >= need ? GREEN : KHAKI, false);
        String n = have + "/" + need;
        g.drawString(f, n, x + RIGHT_W - 14 - f.width(n), y, have >= need ? GREEN : RED, false);
        return y + 10;
    }

    private void drawRoadPanel(GuiGraphics g, Font f, int x, int y, TownState st, int mx, int my) {
        Defs.Road road = Defs.ROADS.client().get(selectedRoad);
        if (road == null) return;
        g.drawString(f, road.name().toUpperCase(), x, y, PAPER, false);
        y += 12;
        g.drawString(f, "Width (keys 2-5)", x, y, DIM, false);
        y += 10;
        for (int wd = PlacedRoad.MIN_WIDTH; wd <= PlacedRoad.MAX_WIDTH; wd++) {
            int bx = x + (wd - PlacedRoad.MIN_WIDTH) * 22;
            g.fill(bx, y, bx + 20, y + 14, wd == roadWidth ? OLIVE : 0xFF1E2214);
            g.renderOutline(bx, y, 20, 14, wd == roadWidth ? AMBER : EDGE);
            g.drawString(f, String.valueOf(wd), bx + 8, y + 3, PAPER, false);
        }
        y += 22;
        g.drawString(f, "COST PER 10 BLOCKS", x, y, PAPER, false);
        y += 11;
        for (var c : road.costPer10().entrySet()) {
            Defs.Supply s = Defs.SUPPLIES.client().get(c.getKey());
            y = supplyLine(g, f, x, y, s, c.getKey(), String.valueOf(c.getValue()), KHAKI);
        }
        y += 4;
        int[] end = roadEnd();
        if (roadStart != null && end != null) {
            List<PlacedRoad.Column> cols = PlacedRoad.columns(roadStart[0], roadStart[1], end[0], end[1], roadWidth);
            double len = Math.sqrt(Math.pow(end[0] - roadStart[0], 2) + Math.pow(end[1] - roadStart[1], 2));
            g.drawString(f, String.format("Length %.0f, %d blocks", len, cols.size()), x, y, KHAKI, false);
            y += 11;
            for (var c : road.costPer10().entrySet()) {
                Defs.Supply s = Defs.SUPPLIES.client().get(c.getKey());
                int need = (int) Math.ceil(c.getValue() * cols.size() / 10.0);
                int have = s == null ? 0 : st.supply(s);
                y = supplyLine(g, f, x, y, s, c.getKey(), have + "/" + need, have >= need ? GREEN : AMBER);
            }
            String problem = roadProblem(roadStart, end);
            if (problem != null) {
                y += 2;
                for (var line : f.split(Component.literal(problem), RIGHT_W - 12)) {
                    g.drawString(f, line, x, y, RED, false);
                    y += 10;
                }
            }
        } else {
            g.drawString(f, "Click where the road starts.", x, y, DIM, false);
        }
    }

    private void drawPlacedRoad(GuiGraphics g, Font f, int x, int y, PlacedRoad r) {
        Defs.Road road = Defs.ROADS.client().get(r.type);
        g.drawString(f, (road == null ? r.type : road.name()).toUpperCase(), x, y, PAPER, false);
        y += 12;
        g.drawString(f, r.width + " wide, " + r.columns().size() + " blocks", x, y, KHAKI, false);
        y += 11;
        if (!r.complete) {
            int pct = r.step * 100 / Math.max(1, r.columns().size());
            g.drawString(f, "Construction " + pct + "%", x, y, AMBER, false);
            y += 10;
            g.fill(x, y, x + RIGHT_W - 12, y + 4, 0xFF1A1D12);
            g.fill(x, y, x + (RIGHT_W - 12) * pct / 100, y + 4, AMBER);
            y += 8;
        }
        g.drawString(f, r.status, x, y, KHAKI, false);
    }

    private void drawTypeInfo(GuiGraphics g, Font f, int x, int y, BuildingTypes.Entry e, TownState st, PlacedBuilding placed) {
        BuildingType t = e.type();
        int w = RIGHT_W - 12;
        g.drawString(f, t.name().toUpperCase(), x, y, PAPER, false);
        y += 11;
        String sub = t.category() + (t.minTier().ordinal() > 0 ? " - needs " + t.minTier().displayName() : "");
        Defs.Style style = Defs.STYLES.client().get(placed != null ? placed.style : st.style);
        if (style != null && e.hasStyle(placed != null ? placed.style : st.style)) sub += " - " + style.name();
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
            if (!placed.complete) {
                int sc = placed.template(e).solidCount;
                int pct = sc == 0 ? 100 : placed.placed * 100 / sc;
                g.drawString(f, "Construction " + pct + "%", x, y, AMBER, false);
                y += 10;
                g.fill(x, y, x + w, y + 4, 0xFF1A1D12);
                g.fill(x, y, x + w * pct / 100, y + 4, AMBER);
                y += 8;
            }
            if (!placed.status.isEmpty()) {
                for (var line : f.split(Component.literal(placed.status), w)) {
                    g.drawString(f, line, x, y, KHAKI, false);
                    y += 10;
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
        if (t.production().isPresent()) {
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
            }
            y += 4;
        }
        if (placed == null && hit != null) {
            String problem = ghostProblem(e, ghostOrigin(e.template(style())));
            if (problem != null)
                for (var line : f.split(Component.literal(problem), w)) {
                    g.drawString(f, line, x, y, RED, false);
                    y += 10;
                }
        }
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
