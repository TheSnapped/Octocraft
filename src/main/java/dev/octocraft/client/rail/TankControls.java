package dev.octocraft.client.rail;

import com.mojang.math.Axis;
import dev.octocraft.Octocraft;
import dev.octocraft.client.ClientState;
import dev.octocraft.network.OctoNetwork;
import dev.octocraft.vehicle.Convoys;
import dev.octocraft.vehicle.Gunnery;
import dev.octocraft.vehicle.VehicleEntity;
import dev.octocraft.vehicle.VehicleSizes;
import dev.octocraft.world.Freight;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.CalculateDetachedCameraDistanceEvent;
import net.neoforged.neoforge.client.event.CalculatePlayerTurnEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.RenderGuiLayerEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * Turreted vehicles played the War Thunder way, one player doing the whole crew's work: WASD drives the hull,
 * the mouse lays the gun (the camera orbits the vehicle and the turret traverses, stabilised, towards whatever
 * is under the crosshair), left click fires the main gun, space the coaxial MG, right click toggles the
 * gunner's sight (zoomed, slower mouse, a reticle with range marks worked out from the gun's muzzle velocity),
 * 1 / 2 load armour-piercing or high-explosive, V the driver's view, C (held) the binoculars. The HUD shows
 * where the shell will really land (its flight traced with drop), the reload, the rounds left, knocked-out
 * modules, the hull and turret against the view, speed and damage.
 */
@EventBusSubscriber(modid = Octocraft.MOD_ID, value = Dist.CLIENT)
public final class TankControls {
    private static VehicleEntity tank;
    private static boolean sight, useWas, driver, binoculars;
    private static CameraType before;
    private static int coaxIn;
    /** this frame's field of view (degrees), for putting world points on the screen */
    private static double fov = 70;
    /** where the gun points, on screen (NaN: off screen) */
    private static float gunX = Float.NaN, gunY = Float.NaN;

    /** the vehicle the local player commands, if it is a fighting vehicle with a gun: turreted, a casemate (tank
     * destroyers, assault guns) or a towed gun / mortar crewed where it stands */
    public static VehicleEntity commanded(Minecraft mc) {
        if (mc.player == null || !(mc.player.getVehicle() instanceof VehicleEntity v)) return null;
        if (!v.driven() || v.getControllingPassenger() != mc.player || v.wrecked()) return null;
        String m = v.model();
        if (VehicleSizes.aircraft(m)) return null;
        return VehicleSizes.turreted(m) && VehicleSizes.gun(m) != null || fixedGun(m) ? v : null;
    }

    /** a gun without a turret: it is laid by turning the whole vehicle or swinging the trail, within a small arc */
    public static boolean fixedGun(String m) {
        var w = Gunnery.weapon(m);
        return !VehicleSizes.turreted(m) && (w == Gunnery.Weapon.MAIN || w == Gunnery.Weapon.AUTOCANNON);
    }

    /** the point under the crosshair (blocks, out to 600 m) */
    private static Vec3 crosshair(Minecraft mc) {
        var cam = mc.gameRenderer.getMainCamera();
        Vec3 from = cam.getPosition();
        var lv = cam.getLookVector();
        Vec3 to = from.add(lv.x() * 600, lv.y() * 600, lv.z() * 600);
        var hit = mc.level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, mc.player));
        return hit.getType() == HitResult.Type.MISS ? to : hit.getLocation();
    }

    /** the automated test lays the gun itself */
    public static boolean devHold;

    /** the automated test: into or out of the sight */
    public static void devSight(Minecraft mc, boolean on) {
        sight = on;
        mc.options.setCameraType(on ? CameraType.FIRST_PERSON : CameraType.THIRD_PERSON_BACK);
    }

    public static boolean inSight() { return tank != null && sight; }

    @SubscribeEvent
    static void tick(ClientTickEvent.Post e) {
        Minecraft mc = Minecraft.getInstance();
        VehicleEntity v = commanded(mc);
        if (v != tank) {                                             // climbed in or out
            if (v != null && tank == null) {
                before = mc.options.getCameraType();
                mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
            } else if (v == null && before != null) {
                mc.options.setCameraType(before);
                before = null;
            }
            tank = v;
            sight = driver = binoculars = false;
        }
        if (v == null || mc.isPaused()) return;
        while (dev.octocraft.client.OctocraftClient.CREW_VIEW.consumeClick()) {     // V: the driver's view and back
            driver = !driver;
            sight = false;
            mc.options.setCameraType(driver ? CameraType.FIRST_PERSON : CameraType.THIRD_PERSON_BACK);
        }
        binoculars = dev.octocraft.client.OctocraftClient.BINOCULARS.isDown() && mc.screen == null && !sight;
        boolean use = mc.options.keyUse.isDown() && mc.screen == null;
        if (use && !useWas) {                                        // right click: into or out of the gunner's sight
            sight = !sight;
            driver = false;
            mc.options.setCameraType(sight ? CameraType.FIRST_PERSON : CameraType.THIRD_PERSON_BACK);
        }
        useWas = use;
        if (mc.screen == null && driver) {                           // driving: the gun stays where it was laid
            send(Convoys.Op.AIM, v, VehicleEntity.packAim(v.getYRot() + v.turret(), v.gun()));
        } else if (mc.screen == null && !devHold) {
            float[] aim = aimYawPitch(mc, v);
            send(Convoys.Op.AIM, v, VehicleEntity.packAim(aim[0], aim[1]));
            if (mc.options.keyJump.isDown() && --coaxIn <= 0) {    // space: the coaxial machine gun
                coaxIn = 3;
                send(Convoys.Op.FIRE, v, 1);
            }
        }
    }

    /** 1 and 2 load armour-piercing or high-explosive (before the hotbar takes the keys) */
    @SubscribeEvent
    static void shells(ClientTickEvent.Pre e) {
        Minecraft mc = Minecraft.getInstance();
        if (tank == null || mc.screen != null) return;
        for (int i = 0; i < 2; i++)
            while (mc.options.keyHotbarSlots[i].consumeClick()) if (tank.shell() != i) send(Convoys.Op.SHELL, tank, i);
        // 3-8: an indirect-fire gun's charge (field guns: 3 is direct fire, 4-8 charges 1-5; mortars 3-7 charges 1-5)
        if (dev.octocraft.vehicle.Artillery.indirect(tank.model())) {
            boolean mortar = dev.octocraft.vehicle.Artillery.mortar(tank.model());
            for (int i = 2; i < 8; i++)
                while (mc.options.keyHotbarSlots[i].consumeClick()) {
                    int c = mortar ? i - 2 : i - 3;
                    if (c >= dev.octocraft.vehicle.Artillery.CHARGES.length) continue;
                    tank.charge = c;                                   // mirrored here for the sight's range readout
                    send(Convoys.Op.SHELL, tank, c + 11);
                }
        }
    }

    /** a target marked on the map for the guns (x, z), or null: the sight shows the lay data for it */
    public static double[] gunTarget;

    private static void send(Convoys.Op op, VehicleEntity v, int n) {
        PacketDistributor.sendToServer(new OctoNetwork.VehicleAction(op.ordinal(), v.getId(), "", "", n));
    }

    /** the point under the crosshair (blocks, out to 600 m) and the world yaw / pitch from the gun's trunnion to it */
    private static float[] aimYawPitch(Minecraft mc, VehicleEntity v) {
        var cam = mc.gameRenderer.getMainCamera();
        Vec3 from = cam.getPosition();
        var lv = cam.getLookVector();
        Vec3 to = from.add(lv.x() * 600, lv.y() * 600, lv.z() * 600);
        var hit = mc.level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, mc.player));
        Vec3 target = hit.getType() == HitResult.Type.MISS ? to : hit.getLocation();
        float[] g = VehicleSizes.gun(v.model());
        if (g == null) g = new float[] {0, 0, 0, 1.2f};               // a fixed gun: the server lays it from the crosshair
        double[] f = v.forward();
        double px = v.getX() + f[0] * g[0] - f[1] * g[1], pz = v.getZ() + f[1] * g[0] + f[0] * g[1], py = v.getY() + g[3];
        double dx = target.x - px, dy = target.y - py, dz = target.z - pz;
        return new float[] {(float) Math.toDegrees(Math.atan2(-dx, dz)), (float) Math.toDegrees(Math.atan2(dy, Math.hypot(dx, dz)))};
    }

    /** right click and attack belong to the gun while commanding */
    @SubscribeEvent
    static void keys(InputEvent.InteractionKeyMappingTriggered e) {
        if (tank != null && (e.isUseItem() || e.isAttack())) {
            e.setCanceled(true);
            e.setSwingHand(false);
        }
    }

    @SubscribeEvent
    static void fov(ViewportEvent.ComputeFov e) {
        if (inSight()) e.setFOV(e.getFOV() / (dev.octocraft.vehicle.VehicleSizes.armoured(tank.model()) ? 4.0 : 3.0));
        else if (tank != null && binoculars) e.setFOV(e.getFOV() / 5.0);
        fov = e.getFOV();
    }

    /** a steadier hand on the gun in the sight */
    @SubscribeEvent
    static void turn(CalculatePlayerTurnEvent e) {
        if (inSight() || (tank != null && binoculars)) e.setMouseSensitivity(e.getMouseSensitivity() * 0.4);
    }

    @SubscribeEvent
    static void hud(RenderGuiLayerEvent.Pre e) {
        if (tank == null) return;
        if (e.getName().equals(VanillaGuiLayers.CROSSHAIR)) {
            e.setCanceled(true);
            draw(Minecraft.getInstance(), e.getGuiGraphics(), e.getPartialTick().getGameTimeDeltaPartialTick(true));
        } else if (e.getName().equals(VanillaGuiLayers.HOTBAR) || e.getName().equals(VanillaGuiLayers.EXPERIENCE_BAR)
                || e.getName().equals(VanillaGuiLayers.FOOD_LEVEL) || e.getName().equals(VanillaGuiLayers.VEHICLE_HEALTH)) {
            e.setCanceled(true);
        }
    }

    // ---------------------------------------------------------------- the HUD

    private static final int WHITE = 0xE6FFFFFF, AMBER = 0xFFFFC040, RED = 0xFFFF4A3A, GREEN = 0xFF7CE07C, DARK = 0xC0000000;

    private static void draw(Minecraft mc, GuiGraphics g, float partial) {
        VehicleEntity v = tank;
        int w = g.guiWidth(), h = g.guiHeight(), cx = w / 2, cy = h / 2;
        project(mc, v, w, h);
        if (sight) reticle(g, w, h, cx, cy, v);
        else if (binoculars) binocular(g, w, h, cx, cy);
        if (!sight) {                                                       // the camera's aim: a small cross
            g.fill(cx - 5, cy, cx - 1, cy + 1, WHITE);
            g.fill(cx + 2, cy, cx + 6, cy + 1, WHITE);
            g.fill(cx, cy - 5, cx + 1, cy - 1, WHITE);
            g.fill(cx, cy + 2, cx + 1, cy + 6, WHITE);
        }
        // where the gun points now: a ring, amber while the turret is still swinging onto the aim
        if (!Float.isNaN(gunX)) {
            boolean on = Math.hypot(gunX - cx, gunY - cy) < 4;
            ring(g, gunX, gunY, sight ? 9 : 7, on ? GREEN : AMBER);
        }
        // reload
        Gunnery.Weapon wpn = Gunnery.weapon(v.model());
        float loaded = wpn == null ? 1 : Mth.clamp((mc.level.getGameTime() + partial - v.firedAt) / v.reloadTicks, 0, 1);
        int bw = 80, bx = cx - bw / 2, by = sight ? cy + (int) (Math.min(w, h) * 0.46 * 0.42) : cy + 26;
        g.fill(bx - 1, by - 1, bx + bw + 1, by + 4, DARK);
        g.fill(bx, by, bx + (int) (bw * loaded), by + 3, loaded >= 1 ? GREEN : AMBER);
        if (loaded < 1) g.drawCenteredString(mc.font, String.format("Reloading %.1f s", (1 - loaded) * v.reloadTicks / 20f), cx, by + 6, AMBER);
        if (v.broken(dev.octocraft.vehicle.Armour.Module.GUN)) g.drawCenteredString(mc.font, "GUN BREECH OUT", cx, by + 17, RED);

        // rounds aboard (bottom right): the shell loaded highlighted
        int[] am = v.ammo();
        int rx = w - 8, ry = h - 52;
        String[] names = {"1  AP", "2  HE", "MG"};
        for (int i = 0; i < 3; i++) {
            String t = names[i] + "  " + am[i];
            int col = am[i] == 0 ? RED : i == v.shell() ? GREEN : i == 2 ? WHITE : 0xA0FFFFFF;
            if (i == v.shell()) t = "> " + t;
            g.drawString(mc.font, t, rx - mc.font.width(t), ry + i * 11, col);
        }
        // knocked-out modules (top centre), being repaired
        int my = 8;
        for (var m : dev.octocraft.vehicle.Armour.Module.values())
            if (v.broken(m)) {
                g.drawCenteredString(mc.font, m.label.toUpperCase() + " (repairing)", cx, my, RED);
                my += 10;
            }

        // the hull and turret against the view (bottom left), as in a tank's command display
        int ix = 44, iy = h - 44;
        g.fill(ix - 32, iy - 32, ix + 32, iy + 32, 0x60000000);
        float view = mc.gameRenderer.getMainCamera().getYRot();
        float hull = Mth.wrapDegrees(v.getYRot() - view);
        float tur = Mth.wrapDegrees(v.getYRot() + Mth.lerp(partial, v.turretO, v.turretC) - view);
        var pose = g.pose();
        pose.pushPose();
        pose.translate(ix, iy, 0);
        pose.mulPose(Axis.ZP.rotationDegrees(hull));
        g.renderOutline(-9, -15, 18, 30, WHITE);                     // the hull, bow up
        g.fill(-2, -15, 2, -12, WHITE);
        pose.popPose();
        pose.pushPose();
        pose.translate(ix, iy, 0);
        pose.mulPose(Axis.ZP.rotationDegrees(tur));
        g.fill(-5, -5, 5, 5, AMBER);                                 // the turret and its gun
        g.fill(-1, -24, 1, -5, AMBER);
        pose.popPose();
        g.fill(ix, iy - 30, ix + 1, iy - 26, 0x80FFFFFF);            // the view's own heading

        // speed, gun elevation, damage
        double kmh = Math.abs(v.speed) * 20 * 3.6;
        int tx = ix + 40, ty = h - 60;
        g.drawString(mc.font, String.format("%d km/h%s", Math.round(kmh), v.speed < -0.01 ? " R" : ""), tx, ty, WHITE);
        g.drawString(mc.font, String.format("Gun %+.1f°", v.gun()), tx, ty + 11, WHITE);
        float hp = 1 - damage(v) / VehicleSizes.health(v.model());
        g.fill(tx, ty + 24, tx + 70, ty + 29, DARK);
        g.fill(tx + 1, ty + 25, tx + 1 + (int) (68 * Mth.clamp(hp, 0, 1)), ty + 28, hp > 0.5f ? GREEN : hp > 0.25f ? AMBER : RED);
        if (dev.octocraft.vehicle.Artillery.indirect(v.model())) layData(g, mc, v, w, h);
        g.drawString(mc.font, sight ? "RMB: leave sight   LMB: fire   SPACE: MG   1/2: AP/HE" : driver ? "V: back to the gun   C: binoculars"
                : "RMB: sight   LMB: fire   SPACE: MG   1/2: AP/HE   V: drive   C: binoculars", tx, ty + 34, 0xA0FFFFFF);
    }

    /** an indirect-fire gun's readout: charge and band, where the current elevation lands, lay data for a marked target */
    private static void layData(GuiGraphics g, Minecraft mc, VehicleEntity v, int w, int h) {
        String m = v.model();
        int c = dev.octocraft.vehicle.Gunnery.charge(v);
        int x = w - 190, y = h - 120;
        g.fill(x - 4, y - 4, x + 186, y + 58, 0x80000000);
        if (c < 0) {
            g.drawString(mc.font, "DIRECT FIRE   (4-8: charges)", x, y, AMBER);
            return;
        }
        double[] band = dev.octocraft.vehicle.Artillery.band(m, c);
        g.drawString(mc.font, String.format("CHARGE %d  %d-%d m", c + 1, Math.round(band[0]), Math.round(band[1])), x, y, AMBER);
        Vec3[] fd = Gunnery.casemate(v, mc.player, crosshair(mc));
        double pitch = Math.asin(Mth.clamp(fd[1].y, -1, 1));
        double range = dev.octocraft.vehicle.Artillery.range(dev.octocraft.vehicle.Artillery.velocity(m, c), pitch, 0);
        double bearing = Mth.wrapDegrees(Math.toDegrees(Math.atan2(fd[1].x, -fd[1].z)));
        if (bearing < 0) bearing += 360;
        g.drawString(mc.font, String.format("Elev %.1f°  Brg %03.0f°  Range %d m", Math.toDegrees(pitch), bearing, Math.round(range)), x, y + 11, WHITE);
        if (gunTarget == null) {
            g.drawString(mc.font, "No target: mark one on the map", x, y + 24, 0xA0FFFFFF);
            return;
        }
        double dx = gunTarget[0] - fd[0].x, dz = gunTarget[1] - fd[0].z, r = Math.hypot(dx, dz);
        double tb = Mth.wrapDegrees(Math.toDegrees(Math.atan2(dx, -dz)));
        if (tb < 0) tb += 360;
        int gy = mc.level == null ? 64 : mc.level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING,
                (int) Math.floor(gunTarget[0]), (int) Math.floor(gunTarget[1]));
        double dy = mc.level != null && mc.level.hasChunk((int) Math.floor(gunTarget[0]) >> 4, (int) Math.floor(gunTarget[1]) >> 4) ? gy - fd[0].y : 0;
        double need = dev.octocraft.vehicle.Artillery.elevation(m, c, r, dy, dev.octocraft.vehicle.Artillery.mortar(m));
        g.drawString(mc.font, String.format("TARGET  Brg %03.0f°  Range %d m", tb, Math.round(r)), x, y + 24, GREEN);
        if (Double.isNaN(need)) g.drawString(mc.font, r > band[1] ? "Out of reach: more charge" : "Too close: less charge", x, y + 35, RED);
        else {
            double db = Mth.wrapDegrees(tb - bearing), de = need - Math.toDegrees(pitch);
            boolean on = Math.abs(db) < 0.6 && Math.abs(de) < 0.4;
            g.drawString(mc.font, String.format("Lay: Elev %.1f°  (%s%.1f° %s, %+.1f° elev)", need, db >= 0 ? "" : "", Math.abs(db),
                    db >= 0 ? "right" : "left", de), x, y + 35, on ? GREEN : WHITE);
            if (on) g.drawString(mc.font, "ON TARGET - FIRE", x, y + 46, GREEN);
        }
    }

    static float damage(VehicleEntity v) {
        var id = v.freightId();
        if (id == null) return 0;
        for (Freight f : ClientState.snapshot.freight) if (f.id.equals(id)) return f.damage.getOrDefault(0, 0f);
        return 0;
    }

    /** where the gun's line meets the ground or a wall, put on the screen */
    private static void project(Minecraft mc, VehicleEntity v, int w, int h) {
        gunX = gunY = Float.NaN;
        float[] gp = VehicleSizes.gun(v.model());
        Vec3[] fd = gp == null || !VehicleSizes.turreted(v.model()) ? Gunnery.casemate(v, mc.player, crosshair(mc)) : Gunnery.laid(v, gp);
        Vec3 p = impact(mc, v, fd[0], fd[1]);
        var cam = mc.gameRenderer.getMainCamera();
        Vec3 rel = p.subtract(cam.getPosition());
        double yaw = Math.toRadians(cam.getYRot()), pitch = Math.toRadians(cam.getXRot());
        Vec3 fwd = new Vec3(-Math.sin(yaw) * Math.cos(pitch), -Math.sin(pitch), Math.cos(yaw) * Math.cos(pitch));
        Vec3 right = new Vec3(-Math.cos(yaw), 0, -Math.sin(yaw));
        Vec3 up = right.cross(fwd);
        double z = rel.dot(fwd);
        if (z <= 0.1) return;
        double k = (h / 2.0) / Math.tan(Math.toRadians(fov) / 2);
        gunX = (float) (w / 2.0 + rel.dot(right) / z * k);
        gunY = (float) (h / 2.0 - rel.dot(up) / z * k);
    }

    /** the shell's flight, stepped as the server steps it (gravity, a little drag), to where it lands */
    static Vec3 impact(Minecraft mc, VehicleEntity v, Vec3 from, Vec3 dir) {
        Vec3 vel = dir.scale(dev.octocraft.vehicle.Ballistics.speed(dev.octocraft.vehicle.Armour.gun(v.model()), v.shell() == 1));
        Vec3 pos = from;
        for (int i = 0; i < 100; i++) {
            Vec3 next = pos.add(vel);
            var hit = mc.level.clip(new ClipContext(pos, next, ClipContext.Block.COLLIDER, ClipContext.Fluid.ANY, mc.player));
            if (hit.getType() != HitResult.Type.MISS) return hit.getLocation();
            pos = next;
            vel = vel.add(0, -dev.octocraft.vehicle.Ballistics.GRAVITY, 0).scale(0.999);
        }
        return pos;
    }

    /** how far below the bore a shell has fallen (radians, seen from the gun) at a range in metres */
    private static double dropAt(VehicleEntity v, double range) {
        double sp = dev.octocraft.vehicle.Ballistics.speed(dev.octocraft.vehicle.Armour.gun(v.model()), v.shell() == 1);
        double x = 0, y = 0, vx = sp, vy = 0;
        while (x < range) {
            x += vx;
            y += vy;
            vy = (vy - dev.octocraft.vehicle.Ballistics.GRAVITY) * 0.999;
            vx *= 0.999;
        }
        return Math.atan2(-y, x);
    }

    private static void binocular(GuiGraphics g, int w, int h, int cx, int cy) {
        int r = (int) (h * 0.42), off = (int) (r * 0.8);
        for (int y = -r; y <= r; y += 2) {
            int half = (int) Math.sqrt(Math.max(0, r * r - y * y));
            int l = cx - off - half, rr = cx + off + half;
            g.fill(0, cy + y, Math.max(0, l), cy + y + 2, 0xF0080808);
            g.fill(Math.min(w, rr), cy + y, w, cy + y + 2, 0xF0080808);
        }
        g.fill(0, 0, w, cy - r, 0xF0080808);
        g.fill(0, cy + r, w, h, 0xF0080808);
        int ink = 0xC0101010;
        g.fill(cx - 60, cy, cx + 60, cy + 1, ink);                  // the mil scale
        for (int i = -6; i <= 6; i++) g.fill(cx + i * 10, cy - (i % 5 == 0 ? 5 : 2), cx + i * 10 + 1, cy + 1, ink);
    }

    static void ring(GuiGraphics g, float x, float y, int r, int colour) {
        for (int i = 0; i < 40; i++) {
            double a = i * Math.PI * 2 / 40;
            int px = Math.round(x + (float) (Math.cos(a) * r)), py = Math.round(y + (float) (Math.sin(a) * r));
            g.fill(px, py, px + 1, py + 1, colour);
        }
    }

    /** the gunner's telescope: darkened edges, the aiming chevron and range stadia */
    private static void reticle(GuiGraphics g, int w, int h, int cx, int cy, VehicleEntity v) {
        int r = (int) (Math.min(w, h) * 0.46);
        for (int y = -r; y <= r; y += 2) {                           // everything outside the round eyepiece goes dark
            int half = (int) Math.sqrt(Math.max(0, r * r - y * y));
            g.fill(0, cy + y, cx - half, cy + y + 2, 0xF0080808);
            g.fill(cx + half, cy + y, w, cy + y + 2, 0xF0080808);
        }
        g.fill(0, 0, w, cy - r, 0xF0080808);
        g.fill(0, cy + r, w, h, 0xF0080808);
        int ink = 0xFF101010;
        for (int i = 0; i < 9; i++) {                                // the chevron: its tip is the aim
            g.fill(cx - i, cy + i, cx - i + 1, cy + i + 1, ink);
            g.fill(cx + i, cy + i, cx + i + 1, cy + i + 1, ink);
        }
        for (int s = 1; s <= 4; s++) {                               // side chevrons for leading a mover
            for (int dir = -1; dir <= 1; dir += 2) {
                int x0 = cx + dir * s * 22;
                for (int i = 0; i < 5; i++) {
                    g.fill(x0 - i, cy + i, x0 - i + 1, cy + i + 1, ink);
                    g.fill(x0 + i, cy + i, x0 + i + 1, cy + i + 1, ink);
                }
            }
        }
        g.fill(cx - r, cy, cx - 100, cy + 1, ink);                   // the horizontal bar
        g.fill(cx + 100, cy, cx + r, cy + 1, ink);
        // range marks: put the mark for the target's range on it and the shell's drop is allowed for
        double k = (h / 2.0) / Math.tan(Math.toRadians(fov) / 2);
        var font = Minecraft.getInstance().font;
        int last = cy, lastLabel = -100;
        for (int i = 2; i <= 20; i += 2) {
            int y = cy + (int) Math.round(Math.tan(dropAt(v, i * 100)) * k);
            if (y - last < 3 && i > 2) continue;
            int len = i % 4 == 0 ? 8 : 4;
            g.fill(cx - len, y, cx + len, y + 1, ink);
            if (i % 4 == 0 && y - lastLabel >= 9) {                 // labels on the left, only where they fit
                String lab = String.valueOf(i);
                g.drawString(font, lab, cx - len - 3 - font.width(lab), y - 3, ink, false);
                lastLabel = y;
            }
            last = y;
        }
        g.fill(cx, cy + 10, cx + 1, Math.max(cy + 12, last + 1), ink);
        g.drawString(font, v.shell() == 0 ? "AP" : "HE", cx - r + 12, cy + r - 16, ink, false);
    }

    private TankControls() {}
}
