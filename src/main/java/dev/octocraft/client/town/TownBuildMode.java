package dev.octocraft.client.town;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.octocraft.client.ClientTowns;
import dev.octocraft.client.WorldGfx;
import dev.octocraft.client.camera.CameraMode;
import dev.octocraft.client.camera.TopDownCamera;
import dev.octocraft.network.PlaceBuildingPayload;
import dev.octocraft.network.RemoveBuildingPayload;
import dev.octocraft.network.WithdrawPayload;
import dev.octocraft.town.BuildingTemplate;
import dev.octocraft.town.BuildingType;
import dev.octocraft.town.BuildingTypes;
import dev.octocraft.town.ItemReq;
import dev.octocraft.town.PlacedBuilding;
import dev.octocraft.town.Placement;
import dev.octocraft.town.TownState;
import dev.octocraft.town.TownStats;
import dev.octocraft.world.TownRecord;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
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
 * Town-building mode of the eagle view: pick a building on the left, place its ghost on town land, and the
 * town builds it block by block from the stockpile. Top bar: town numbers. Bottom: stockpile (click to take).
 */
public class TownBuildMode implements CameraMode {
    // WW2 field-manual palette
    static final int PANEL = 0xE0262B1A, PANEL_LIGHT = 0xE0353B24, EDGE = 0xFF6B6F3A, KHAKI = 0xFFD9CBA0,
            PAPER = 0xFFEDE3C4, RED = 0xFFD0503C, GREEN = 0xFF8FC07A, DIM = 0xFF8A8670, AMBER = 0xFFE0A040;
    static final int TOP = 20, LEFT_W = 124, RIGHT_W = 160, BOTTOM = 26, ROW = 13, STOCK_X = 46, STOCK_STEP = 26;
    /** Category order in the build menu; unknown categories follow alphabetically. */
    static final List<String> CATEGORY_ORDER = List.of("civic", "housing", "services", "industry", "logistics", "military");

    private final UUID townId;
    private ResourceLocation selected;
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
        inspected = -1;
    }

    public ResourceLocation selected() { return selected; }

    @Override
    public String title() { return "Town planning"; }

    @Override
    public String help() {
        return selected != null ? "LMB place  R rotate  RMB/Esc cancel  WASD pan  Q/E turn  scroll zoom"
                : "LMB inspect  RMB remove  WASD pan  Q/E turn  scroll zoom  Esc/B leave";
    }

    @Override
    public void onEnter(TopDownCamera cam) {
        cam.setZoom(55);
    }

    private TownRecord town() { return ClientTowns.town(townId).orElse(null); }

    private TownState state() { return ClientTowns.state(townId); }

    private Map<ResourceLocation, BuildingTypes.Entry> types() { return BuildingTypes.client(); }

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
                if (e != null && e.template().box(b.origin, b.rotation).isInside(p)) hoveredBuilding = b.id;
            }
        }
    }

    /** Where the selected building would go: origin (min corner), or null. */
    private BlockPos ghostOrigin(BuildingTemplate tpl) {
        if (hit == null) return null;
        BlockPos c = hit.getBlockPos();
        var level = Minecraft.getInstance().level;
        int y = TopDownCamera.groundY(level, c.getX(), c.getZ());
        return tpl.originCentredOn(new BlockPos(c.getX(), y, c.getZ()), rotation);
    }

    private String ghostProblem(BuildingTypes.Entry e, BlockPos origin) {
        TownRecord t = town();
        TownState st = state();
        if (t == null || st == null) return "Town data not loaded yet";
        if (origin == null) return "Point at the ground";
        return Placement.check(t, st, types(), e, origin, rotation);
    }

    // ================= input =================

    @Override
    public boolean mouseClicked(double mx, double my, int button, TopDownCamera cam) {
        if (clickTopOrPanels(mx, my, button)) return true;
        TownState st = state();
        if (selected != null) {
            if (button == GLFW.GLFW_MOUSE_BUTTON_RIGHT) {
                selected = null;
                return true;
            }
            var e = types().get(selected);
            if (button == GLFW.GLFW_MOUSE_BUTTON_LEFT && e != null) {
                BlockPos origin = ghostOrigin(e.template());
                String problem = ghostProblem(e, origin);
                if (problem != null) {
                    notice(problem);
                } else {
                    PacketDistributor.sendToServer(new PlaceBuildingPayload(townId, selected, origin, rotation.ordinal()));
                    if (!Screen.hasShiftDown()) selected = null;   // shift: keep placing the same building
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
            long now = Minecraft.getInstance().level.getGameTime();
            if (confirmRemove == hoveredBuilding && now < confirmUntil) {
                PacketDistributor.sendToServer(new RemoveBuildingPayload(townId, hoveredBuilding));
                confirmRemove = -1;
                inspected = -1;
            } else {
                confirmRemove = hoveredBuilding;
                confirmUntil = now + 60;
                PlacedBuilding b = st.building(hoveredBuilding).orElse(null);
                if (b != null) notice((b.complete ? "Right-click again to demolish " : "Right-click again to cancel ") + name(b.type));
            }
            return true;
        }
        return false;
    }

    @Override
    public boolean keyPressed(int key, int scanCode, int modifiers, TopDownCamera cam) {
        if (key == GLFW.GLFW_KEY_R && selected != null) {
            rotation = rotation.getRotated(Screen.hasShiftDown() ? Rotation.COUNTERCLOCKWISE_90 : Rotation.CLOCKWISE_90);
            return true;
        }
        if (key == GLFW.GLFW_KEY_ESCAPE && (selected != null || inspected >= 0)) {
            selected = null;
            inspected = -1;
            return true;
        }
        return false;
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double delta, TopDownCamera cam) {
        return isOverUi(mx, my);   // no zooming while scrolling over panels
    }

    @Override
    public boolean isOverUi(double guiX, double guiY) {
        double mx = guiX / ui(), my = guiY / ui();
        int w = vw(), h = vh();
        if (my < TOP || my > h - BOTTOM) return true;
        if (mx < LEFT_W) return true;
        return rightPanelVisible() && mx > w - RIGHT_W;
    }

    private boolean rightPanelVisible() { return selected != null || inspected >= 0; }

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

    private boolean clickTopOrPanels(double guiX, double guiY, int button) {
        if (!isOverUi(guiX, guiY)) return false;
        double mx = guiX / ui(), my = guiY / ui();
        int h = vh();
        // build list
        if (mx < LEFT_W && my >= TOP) {
            for (Row r : rows()) {
                if (r.type != null && my >= r.y && my < r.y + ROW) {
                    select(r.type.equals(selected) ? null : r.type);
                    return true;
                }
            }
            return true;
        }
        // stockpile strip: left = a stack, right = one
        if (my > h - BOTTOM) {
            TownState st = state();
            if (st == null) return true;
            int x = STOCK_X;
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
        ClientTowns.noticeTime = Minecraft.getInstance().level.getGameTime();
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
        if (st != null) {
            for (PlacedBuilding b : st.buildings) {
                var e = types().get(b.type);
                if (e == null) continue;
                BuildingTemplate tpl = e.template();
                AABB box = AABB.of(tpl.box(b.origin, b.rotation)).inflate(0.02);
                boolean hl = b.id == hoveredBuilding || b.id == inspected;
                if (!b.complete) {
                    WorldGfx.box(pose, box, 1f, 0.65f, 0.2f, hl ? 1f : 0.8f);
                    // remaining blocks as a faint ghost
                    for (int i = b.step; i < tpl.steps(); i++) {
                        var s = tpl.worldState(i, b.rotation);
                        if (!s.isAir()) WorldGfx.ghost(pose, s, tpl.worldPos(i, b.origin, b.rotation), 0.75f, 0.85f, 1f, 0.28f);
                    }
                } else if (hl) {
                    WorldGfx.box(pose, box, 1f, 1f, 0.9f, 1f);
                }
            }
        }
        if (selected != null) {
            var e = types().get(selected);
            if (e != null) {
                BuildingTemplate tpl = e.template();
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
        WorldGfx.flush();
        pose.popPose();
    }

    /** Town border: a line along the edge of the claimed chunks, following the terrain. */
    private void drawClaims(PoseStack pose, TownRecord t) {
        var level = Minecraft.getInstance().level;
        for (ChunkPos cp : t.claims()) {
            int x0 = cp.getMinBlockX(), z0 = cp.getMinBlockZ();
            if (!t.claims(new ChunkPos(cp.x, cp.z - 1))) edge(pose, level, x0, z0, 1, 0);
            if (!t.claims(new ChunkPos(cp.x, cp.z + 1))) edge(pose, level, x0, z0 + 16, 1, 0);
            if (!t.claims(new ChunkPos(cp.x - 1, cp.z))) edge(pose, level, x0, z0, 0, 1);
            if (!t.claims(new ChunkPos(cp.x + 1, cp.z))) edge(pose, level, x0 + 16, z0, 0, 1);
        }
    }

    private void edge(PoseStack pose, net.minecraft.world.level.Level level, int x, int z, int dx, int dz) {
        double prevY = TopDownCamera.groundY(level, x, z) + 1.08;
        for (int i = 0; i < 16; i++) {
            int nx = x + dx * (i + 1), nz = z + dz * (i + 1);
            double y = TopDownCamera.groundY(level, nx - (dx > 0 ? 1 : 0), nz - (dz > 0 ? 1 : 0)) + 1.08;
            WorldGfx.line(pose, x + dx * i, prevY, z + dz * i, nx, y, nz, 0.85f, 0.8f, 0.6f, 0.9f);
            prevY = y;
        }
    }

    // ================= HUD =================

    private record Row(int y, String header, ResourceLocation type) {}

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
            out.add(new Row(y, cat.toUpperCase(), null));
            y += ROW;
            for (var e : list) {
                out.add(new Row(y, null, e.id()));
                y += ROW;
            }
            y += 3;
        }
        return out;
    }

    @Override
    public void renderHud(GuiGraphics g, int guiX, int guiY, float pt, TopDownCamera cam) {
        mouseX = guiX;
        mouseY = guiY;
        Minecraft mc = Minecraft.getInstance();
        Font f = mc.font;
        float s = ui();
        int w = vw(), h = vh();
        int mx = (int) (guiX / s), my = (int) (guiY / s);
        g.pose().pushPose();
        g.pose().scale(s, s, 1f);
        drawHud(g, f, mc, w, h, mx, my, guiX, guiY);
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
        if (st != null) {
            TownStats s = st.stats;
            int x = Math.max(6 + f.width(name) + 16, LEFT_W + 6);
            x = stat(g, f, x, "Population", s.population + "/" + s.housing, s.population >= s.housing && s.housing > 0 ? AMBER : KHAKI);
            x = stat(g, f, x, "Jobs", s.employed + "/" + s.jobs, s.employed < s.jobs ? AMBER : KHAKI);
            x = stat(g, f, x, "Happiness", s.happiness + "%", s.happiness >= 50 ? GREEN : s.happiness >= 30 ? AMBER : RED);
            x = stat(g, f, x, "Quality of life", s.qualityOfLife + "%", s.qualityOfLife >= 50 ? GREEN : AMBER);
            x = stat(g, f, x, "Stockpile", s.stored + "/" + s.storage, s.stored >= s.storage ? RED : KHAKI);
            stat(g, f, x, "Sites", String.valueOf(s.sites), KHAKI);
        } else {
            g.drawString(f, "Waiting for town data...", 200, 6, DIM, false);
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
            var e = types().get(r.type);
            boolean locked = t != null && t.tier().ordinal() < e.type().minTier().ordinal();
            boolean hover = mx < LEFT_W && my >= r.y && my < r.y + ROW;
            if (r.type.equals(selected)) g.fill(2, r.y, LEFT_W - 3, r.y + ROW, 0xFF4B5320);
            else if (hover) g.fill(2, r.y, LEFT_W - 3, r.y + ROW, PANEL_LIGHT);
            g.drawString(f, e.type().name(), 10, r.y + 3, locked ? DIM : KHAKI, false);
        }

        // ---- right info panel ----
        if (rightPanelVisible() && st != null) {
            int x0 = w - RIGHT_W;
            g.fill(x0, TOP, w, h - BOTTOM, PANEL);
            g.fill(x0, TOP, x0 + 1, h - BOTTOM, EDGE);
            if (selected != null && types().get(selected) != null) drawTypeInfo(g, f, x0 + 6, TOP + 6, types().get(selected), st, null);
            else st.building(inspected).ifPresent(b -> {
                var e = types().get(b.type);
                if (e != null) drawTypeInfo(g, f, x0 + 6, TOP + 6, e, st, b);
            });
        }

        // ---- stockpile strip ----
        g.fill(0, h - BOTTOM, w, h, PANEL);
        g.fill(0, h - BOTTOM, w, h - BOTTOM + 1, EDGE);
        g.drawString(f, "STOCK", 6, h - BOTTOM + 9, PAPER, false);
        if (st != null) {
            int x = STOCK_X;
            ItemStack hoverStack = null;
            int hoverCount = 0;
            for (var e : st.stockpile.entrySet()) {
                if (x > w - STOCK_STEP) break;
                ItemStack stack = new ItemStack(TownState.item(e.getKey()));
                g.renderItem(stack, x, h - BOTTOM + 3);
                String n = shortCount(e.getValue());
                g.pose().pushPose();
                g.pose().translate(0, 0, 200);
                g.pose().scale(0.75f, 0.75f, 1f);
                g.drawString(f, n, (int) ((x + 8) / 0.75f) - f.width(n) / 2, (int) ((h - 6) / 0.75f), PAPER, true);
                g.pose().popPose();
                if (mx >= x && mx < x + STOCK_STEP && my > h - BOTTOM) {
                    hoverStack = stack;
                    hoverCount = e.getValue();
                }
                x += STOCK_STEP;
            }
            if (st.stockpile.isEmpty()) g.drawString(f, "Empty. Deliver materials to a Supply Crate.", STOCK_X, h - BOTTOM + 9, DIM, false);
            if (hoverStack != null)
                g.renderTooltip(f, List.of(hoverStack.getHoverName().getVisualOrderText(),
                        net.minecraft.network.chat.Component.literal(hoverCount + " in stock  (LMB: take a stack, RMB: take one)").getVisualOrderText()), mx, my - 10);
        }

        // ---- hovered building tooltip ----
        if (hoveredBuilding >= 0 && st != null && selected == null && !isOverUi(guiX, guiY)) {
            st.building(hoveredBuilding).ifPresent(b -> {
                var e = types().get(b.type);
                if (e == null) return;
                List<net.minecraft.util.FormattedCharSequence> lines = new ArrayList<>();
                lines.add(net.minecraft.network.chat.Component.literal(e.type().name()).getVisualOrderText());
                if (!b.complete) {
                    int pct = e.template().solidCount == 0 ? 100 : b.placed * 100 / e.template().solidCount;
                    lines.add(net.minecraft.network.chat.Component.literal("Construction " + pct + "%").getVisualOrderText());
                }
                if (!b.status.isEmpty()) lines.add(net.minecraft.network.chat.Component.literal(b.status).getVisualOrderText());
                g.renderTooltip(f, lines, mx, my);
            });
        }

        // ---- notice + help ----
        if (mc.level != null && mc.level.getGameTime() - ClientTowns.noticeTime < 80 && !ClientTowns.notice.isEmpty()) {
            int nw = f.width(ClientTowns.notice);
            int nx = (LEFT_W + (rightPanelVisible() ? w - RIGHT_W : w)) / 2 - nw / 2;
            g.fill(nx - 6, TOP + 8, nx + nw + 6, TOP + 22, 0xE0401812);
            g.drawString(f, ClientTowns.notice, nx, TOP + 11, PAPER, false);
        }
        // help line centred over the map area, only if it fits
        int left = LEFT_W, right = rightPanelVisible() ? w - RIGHT_W : w;
        String help = help();
        if (f.width(help) + 12 <= right - left)
            g.drawString(f, help, (left + right) / 2 - f.width(help) / 2, h - BOTTOM - 11, 0xC0D9CBA0, true);
    }

    private static int stat(GuiGraphics g, Font f, int x, String label, String value, int color) {
        g.drawString(f, label, x, 6, DIM, false);
        x += f.width(label) + 4;
        g.drawString(f, value, x, 6, color, false);
        return x + f.width(value) + 14;
    }

    private void drawTypeInfo(GuiGraphics g, Font f, int x, int y, BuildingTypes.Entry e, TownState st, PlacedBuilding placed) {
        BuildingType t = e.type();
        int w = RIGHT_W - 12;
        g.drawString(f, t.name().toUpperCase(), x, y, PAPER, false);
        y += 11;
        g.drawString(f, t.category() + (t.minTier().ordinal() > 0 ? " - needs " + t.minTier().displayName() : ""), x, y, DIM, false);
        y += 12;
        if (!t.description().isEmpty()) {
            for (var line : f.split(net.minecraft.network.chat.Component.literal(t.description()), w)) {
                g.drawString(f, line, x, y, KHAKI, false);
                y += 10;
            }
            y += 4;
        }
        if (placed != null) {
            if (!placed.complete) {
                int pct = e.template().solidCount == 0 ? 100 : placed.placed * 100 / e.template().solidCount;
                g.drawString(f, "Construction " + pct + "%", x, y, AMBER, false);
                y += 10;
                g.fill(x, y, x + w, y + 4, 0xFF1A1D12);
                g.fill(x, y, x + w * pct / 100, y + 4, AMBER);
                y += 8;
            }
            if (!placed.status.isEmpty()) {
                for (var line : f.split(net.minecraft.network.chat.Component.literal(placed.status), w)) {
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
                int have = placed == null ? st.count(c.getKey()) : placed.paid.getOrDefault(c.getKey().raw(), 0);
                y = reqLine(g, f, x, y, c.getKey(), have + "/" + c.getValue(), have >= c.getValue() ? GREEN : (placed == null ? RED : AMBER));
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
            g.drawString(f, "PRODUCTION  " + p.workers() + " workers, " + (int) p.cycleSeconds() + "s", x, y, PAPER, false);
            y += 11;
            for (var in : p.inputs().entrySet()) y = reqLine(g, f, x, y, in.getKey(), "-" + in.getValue(), RED);
            for (var out : p.outputs().entrySet()) y = reqLine(g, f, x, y, out.getKey(), "+" + out.getValue(), GREEN);
            if (placed != null && placed.complete) {
                g.drawString(f, "Workers " + placed.staffed + "/" + p.workers(), x, y + 2, placed.staffed < p.workers() ? AMBER : KHAKI, false);
                y += 12;
            }
            y += 4;
        }
        if (placed == null) {
            String problem = ghostProblem(e, ghostOrigin(e.template()));
            if (problem != null && hit != null) {
                for (var line : f.split(net.minecraft.network.chat.Component.literal(problem), w)) {
                    g.drawString(f, line, x, y, RED, false);
                    y += 10;
                }
            }
        }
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
        return e == null ? type.toString() : e.type().name();
    }
}
