package dev.octocraft.client.army;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.octocraft.client.ClientState;
import dev.octocraft.client.MapPicker;
import dev.octocraft.client.StrategicCamera;
import dev.octocraft.client.Theme;
import dev.octocraft.client.WorldGfx;
import dev.octocraft.client.camera.CameraMode;
import dev.octocraft.client.camera.TopDownCamera;
import dev.octocraft.war.SoldierEntity;
import dev.octocraft.world.Nation;
import dev.octocraft.world.Relation;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.lwjgl.glfw.GLFW;

import javax.annotation.Nullable;
import java.util.UUID;

/**
 * The battle view: command on the spot. A free camera over the field (down among the ranks, or high over the whole
 * line), with the commander's layer of the maps ({@link ArmyMapUi}) laid over the real men: click a division's counter or
 * any of its soldiers, right-click to send it, right-drag to set where its line stands and which way it faces. It opens
 * on the selected division, else the nearest of your own, and may go anywhere near your nation's and its allies'
 * divisions, however far the player is (the server then sends the land round the camera: world.EagleView).
 *
 * <p>Q and E always turn the camera here; Square and Face are Alt+Q and Alt+E (or their buttons).
 */
public final class BattleView implements CameraMode {
    /** blocks from a division the camera may go (the server allows the same: EagleView.BATTLE_RANGE) */
    public static final double RANGE = dev.octocraft.world.EagleView.BATTLE_RANGE;
    /** the counters float this far over the men */
    private static final double LIFT = 7;

    private static int width, height;

    /** the field through the battle camera */
    public static final ArmyMapUi.View VIEW = new ArmyMapUi.View() {
        @Override public float[] screen(double x, double z) { return MapPicker.project(x, ground(x, z) + 0.3, z, width, height); }

        @Override public float[] unit(double x, double z) { return MapPicker.project(x, ground(x, z) + LIFT, z, width, height); }

        @Override public double[] world(double mx, double my) { return groundUnder(mx, my); }

        @Override public float scale() { return 1f; }

        @Override public boolean plainDragSelects() { return true; }

        @Override public boolean inTheField() { return true; }

        @Override public UUID soldierAt(double mx, double my) { return soldierUnder(mx, my, ""); }

        @Override public UUID generalAt(double mx, double my) { return soldierUnder(mx, my, "general:"); }
    };

    // ------------------------------------------------------------------------------------------------ opening

    /** opens on the selected division, the nearest own one, or the player */
    public static void open() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        ClientArmy.Unit best = null;
        for (ClientArmy.Unit u : ClientArmy.selectedUnits()) if (best == null) best = u;
        if (best == null) {
            double bd = Double.MAX_VALUE;
            for (ClientArmy.Unit u : ClientArmy.UNITS.values()) {
                double d = Math.hypot(u.x - mc.player.getX(), u.z - mc.player.getZ());
                if (u.own != null && d < bd) { bd = d; best = u; }
            }
        }
        if (best == null) open(mc.player.getX(), mc.player.getZ());
        else open(best.x, best.z);
    }

    public static void open(double x, double z) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) return;
        if (mc.level.dimension() != net.minecraft.world.level.Level.OVERWORLD) {
            mc.player.displayClientMessage(Component.literal("Armies only fight in the overworld."), true);
            return;
        }
        StrategicCamera.deactivate();
        ArmyMapUi.layer = ArmyMapUi.Layer.ARMY;
        TopDownCamera.INSTANCE.enter(new BattleView(), x, z);
    }

    public static boolean isOpen() { return TopDownCamera.INSTANCE.mode() instanceof BattleView; }

    private static void focusSelection(TopDownCamera cam) {
        double x = 0, z = 0;
        int n = 0;
        for (ClientArmy.Unit u : ClientArmy.selectedUnits()) { x += u.x; z += u.z; n++; }
        if (n > 0) cam.focusOn(x / n, z / n);
        else if (ClientArmy.selectedGeneral() != null) cam.focusOn(ClientArmy.selectedGeneral().x, ClientArmy.selectedGeneral().z);
    }

    // ------------------------------------------------------------------------------------------------ the camera

    @Override public String title() { return "Battle view"; }

    @Override public void onEnter(TopDownCamera cam) { cam.setZoom(38); cam.rotate(0, -18); }

    @Override public float minPitch() { return 4; }

    @Override public double minDistance() { return 5; }

    @Override public double maxDistance() { return 260; }

    @Override public boolean rightDragTurns() { return true; }

    @Override public boolean keepsUnder(net.minecraft.client.gui.screens.Screen s) { return s instanceof dev.octocraft.client.NamePromptScreen; }

    @Override
    public boolean mayLook(double x, double z) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null && mc.player.hasPermissions(2)) return true;
        Nation mine = ClientState.myNation();
        for (ClientArmy.Unit u : ClientArmy.UNITS.values())
            if ((u.own != null || mine != null && ClientState.snapshot.relation(mine.id, u.nation) == Relation.ALLIANCE)
                    && Math.hypot(u.x - x, u.z - z) <= RANGE) return true;
        return false;
    }

    // ------------------------------------------------------------------------------------------------ the ground

    private static double ground(double x, double z) {
        var level = Minecraft.getInstance().level;
        int bx = Mth.floor(x), bz = Mth.floor(z);
        if (level == null || !level.hasChunk(bx >> 4, bz >> 4)) return TopDownCamera.INSTANCE.focusY();
        return TopDownCamera.groundY(level, bx, bz) + 1;
    }

    /** the ground under the cursor, through leaves and grass; beyond the loaded land, on the level of the view */
    @Nullable
    private static double[] groundUnder(double mx, double my) {
        var level = Minecraft.getInstance().level;
        if (level == null) return null;
        Vec3[] r = TopDownCamera.INSTANCE.ray(mx, my);
        for (double t = 0; t < 700; t += t < 150 ? 0.5 : 1.5) {
            double x = r[0].x + r[1].x * t, y = r[0].y + r[1].y * t, z = r[0].z + r[1].z * t;
            int bx = Mth.floor(x), bz = Mth.floor(z);
            if (!level.hasChunk(bx >> 4, bz >> 4)) {
                if (y <= TopDownCamera.INSTANCE.focusY()) return new double[] {x, z};
                continue;
            }
            if (y > level.getHeight(Heightmap.Types.MOTION_BLOCKING, bx, bz)) continue;
            if (y <= TopDownCamera.groundY(level, bx, bz) + 1) return new double[] {x, z};
        }
        return null;
    }

    /** the division of the soldier under the cursor, or the general he is with the tag prefix "general:" */
    @Nullable
    private static UUID soldierUnder(double mx, double my, String prefix) {
        var level = Minecraft.getInstance().level;
        if (level == null) return null;
        Vec3[] r = TopDownCamera.INSTANCE.ray(mx, my);
        Vec3 to = r[0].add(r[1].scale(400));
        double[] g = groundUnder(mx, my);
        double best = g == null ? 400 * 400 : sq(g[0] - r[0].x) + sq(g[1] - r[0].z) + sq(ground(g[0], g[1]) - r[0].y) + 40;
        UUID hit = null;
        for (Entity e : level.entitiesForRendering()) {
            if (!(e instanceof SoldierEntity s) || !s.isAlive() || s.divisionTag().isEmpty()) continue;
            if (s.divisionTag().startsWith("general:") != prefix.equals("general:")) continue;
            var at = s.getBoundingBox().inflate(0.35).clip(r[0], to);
            if (at.isEmpty()) continue;
            double d = at.get().distanceToSqr(r[0]);
            if (d >= best) continue;
            try { hit = UUID.fromString(s.divisionTag().substring(prefix.length())); best = d; } catch (IllegalArgumentException ignored) {}
        }
        return hit;
    }

    private static double sq(double v) { return v * v; }

    // ------------------------------------------------------------------------------------------------ drawing

    @Override
    public void renderWorld(RenderLevelStageEvent e, TopDownCamera cam) {
        Vec3 c = e.getCamera().getPosition();
        MapPicker.capture(e.getProjectionMatrix(), e.getModelViewMatrix(), c);
        PoseStack pose = e.getPoseStack();
        pose.pushPose();
        pose.translate(-c.x, -c.y, -c.z);
        // a ring on the ground under every man of the selected divisions
        var level = Minecraft.getInstance().level;
        if (level != null && !ClientArmy.SELECTED.isEmpty()) {
            java.util.Set<String> sel = new java.util.HashSet<>();
            for (UUID id : ClientArmy.SELECTED) sel.add(id.toString());
            float pt = e.getPartialTick().getGameTimeDeltaPartialTick(false);
            for (Entity en : level.entitiesForRendering())
                if (en instanceof SoldierEntity s && s.isAlive() && sel.contains(s.divisionTag())) {
                    Vec3 p = s.getPosition(pt);
                    ring(pose, p.x, p.y + 0.06, p.z, s.getBbWidth() * 0.75, 0.35f, 1f, 0.45f, 0.9f);
                }
        }
        // a right-drag: the line the selection will take up and the way it faces
        double[][] d = ArmyMapUi.formationDrag(VIEW);
        if (d != null) {
            double fx = d[1][0] - d[0][0], fz = d[1][1] - d[0][1], len = Math.hypot(fx, fz);
            if (len > 1) {
                fx /= len;
                fz /= len;
                double h = len / 2;
                trace(pose, d[0][0] + fz * h, d[0][1] - fx * h, d[0][0] - fz * h, d[0][1] + fx * h, 0.4f, 1f, 0.4f);
                trace(pose, d[0][0], d[0][1], d[1][0], d[1][1], 1f, 0.85f, 0.3f);
                double w = Math.min(4, len / 3);
                trace(pose, d[1][0], d[1][1], d[1][0] - fx * w + fz * w, d[1][1] - fz * w - fx * w, 1f, 0.85f, 0.3f);
                trace(pose, d[1][0], d[1][1], d[1][0] - fx * w - fz * w, d[1][1] - fz * w + fx * w, 1f, 0.85f, 0.3f);
            }
        }
        WorldGfx.flush();
        pose.popPose();
    }

    private static void ring(PoseStack pose, double x, double y, double z, double r, float cr, float cg, float cb, float a) {
        int n = 8;
        for (int i = 0; i < n; i++) {
            double p = i * 2 * Math.PI / n, q = (i + 1) * 2 * Math.PI / n;
            WorldGfx.line(pose, x + Math.cos(p) * r, y, z + Math.sin(p) * r, x + Math.cos(q) * r, y, z + Math.sin(q) * r, cr, cg, cb, a);
        }
    }

    /** a line over the ground, following its rise and fall */
    private static void trace(PoseStack pose, double x1, double z1, double x2, double z2, float r, float g, float b) {
        double len = Math.hypot(x2 - x1, z2 - z1);
        int n = Mth.clamp((int) Math.ceil(len / 1.5), 1, 200);
        double px = x1, pz = z1, py = ground(x1, z1) + 0.15;
        for (int i = 1; i <= n; i++) {
            double x = x1 + (x2 - x1) * i / n, z = z1 + (z2 - z1) * i / n, y = ground(x, z) + 0.15;
            for (double up = 0; up < 0.5; up += 0.2) WorldGfx.line(pose, px, py + up, pz, x, y + up, z, r, g, b, 1);
            px = x; py = y; pz = z;
        }
    }

    private static final int BAR_W = 236;

    @Override
    public void renderHud(GuiGraphics g, int mouseX, int mouseY, float partialTick, TopDownCamera cam) {
        Minecraft mc = Minecraft.getInstance();
        Font font = mc.font;
        width = g.guiWidth();
        height = g.guiHeight();
        Theme.panel(g, 4, 4, 4 + BAR_W, 38);
        g.drawString(font, "Battle view", 10, 10, Theme.BRASS, false);
        int own = 0;
        for (ClientArmy.Unit u : ClientArmy.UNITS.values()) if (u.own != null) own++;
        String s = ClientArmy.selectedUnits().size() + " of " + own + " selected";
        g.drawString(font, s, 4 + BAR_W - 6 - font.width(s), 10, Theme.KHAKI, false);
        for (int i = 0; i < BUTTONS.length; i++) {
            int x = 10 + i * 57;
            boolean over = mouseX >= x && mouseX < x + 54 && mouseY >= 21 && mouseY < 34;
            g.fill(x, 21, x + 54, 34, over ? Theme.BRASS : Theme.EDGE);
            g.fill(x + 1, 22, x + 53, 33, over ? 0xF074502E : 0xF05A3A22);
            g.drawCenteredString(font, BUTTONS[i][0], x + 27, 24, over ? Theme.PAPER : Theme.KHAKI);
            if (over) dev.octocraft.client.ui.Tips.show(BUTTONS[i][1]);
        }
        ArmyMapUi.listTop = 8;
        ArmyMapUi.focus = p -> cam.focusOn(p[0], p[1]);
        ArmyMapUi.render(g, VIEW, mouseX, mouseY, width, height);
        long now = System.currentTimeMillis();
        int y = 44;
        for (ClientState.Message m : ClientState.messages) {
            if (m.until() < now) continue;
            g.fill(4, y - 2, 12 + font.width(m.text()), y + 10, 0xC02A1F16);
            g.drawString(font, m.text(), 8, y, Theme.KHAKI);
            y += 13;
        }
        if (own == 0) g.drawCenteredString(font, "You have no divisions in the field.", width / 2, height / 3, Theme.KHAKI);
        if (ClientArmy.selectedUnits().isEmpty())
            Theme.line(g, font, help(), width - 12, Math.max(6, (width - font.width(help())) / 2), height - 12, Theme.DIM, true);
    }

    private static final String[][] BUTTONS = {
            {"Select all", "Select every division of yours (Ctrl+A)"},
            {"Go to", "Centre the view on the selected divisions (Space)"},
            {"Map", "The strategic map (M)"},
            {"Leave", "Back to yourself (Esc)"}};

    private void press(int i, TopDownCamera cam) {
        switch (i) {
            case 0 -> { for (ClientArmy.Unit u : ClientArmy.UNITS.values()) if (u.own != null) ClientArmy.SELECTED.add(u.id); }
            case 1 -> focusSelection(cam);
            case 2 -> map(cam);
            default -> cam.exit();
        }
    }

    private static void map(TopDownCamera cam) {
        double x = cam.focusX(), z = cam.focusZ();
        cam.exit();
        StrategicCamera.activate();
        StrategicCamera.lookAt(x, z);
    }

    // ------------------------------------------------------------------------------------------------ input

    @Override
    public boolean isOverUi(double mx, double my) { return mx < 4 + BAR_W && mx > 4 && my > 4 && my < 38 || ArmyMapUi.over(mx, my); }

    @Override
    public boolean mouseClicked(double mx, double my, int button, TopDownCamera cam) {
        if (!MapKeys.helpOpen && my >= 21 && my < 34)
            for (int i = 0; i < BUTTONS.length; i++)
                if (mx >= 10 + i * 57 && mx < 64 + i * 57) { press(i, cam); return true; }
        return ArmyMapUi.mouseClicked(VIEW, mx, my, button);
    }

    @Override
    public boolean mouseDragged(double mx, double my, int button, TopDownCamera cam) { return ArmyMapUi.mouseDragged(mx, my, button); }

    @Override
    public void mouseReleased(double mx, double my, int button, TopDownCamera cam) { ArmyMapUi.mouseReleased(VIEW, mx, my, button); }

    @Override
    public boolean mouseScrolled(double mx, double my, double delta, TopDownCamera cam) { return ArmyMapUi.mouseScrolled(mx, my, delta); }

    @Override
    public boolean keyPressed(int key, int scan, int mods, TopDownCamera cam) {
        boolean alt = (mods & GLFW.GLFW_MOD_ALT) != 0;
        if (!alt && !MapKeys.helpOpen && (key == GLFW.GLFW_KEY_Q || key == GLFW.GLFW_KEY_E)) return true;      // they turn the camera
        if (key == GLFW.GLFW_KEY_SPACE) { focusSelection(cam); return true; }
        if (ArmyMapUi.keyPressed(key, mods)) return true;
        if (dev.octocraft.client.StrategicClient.STRATEGIC_MAP_KEY.matches(key, scan)) { map(cam); return true; }
        if (dev.octocraft.client.OctocraftClient.BATTLE_VIEW.matches(key, scan)) { cam.exit(); return true; }
        return false;
    }

    @Override
    public String help() {
        return "WASD move (sprint key: faster) · Q/E, middle or right drag turn · wheel zoom · click men or their flag · right-click send · right-drag form line · F1 keys";
    }
}
