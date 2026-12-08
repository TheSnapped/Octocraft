package dev.octocraft.client.rail;

import dev.octocraft.Octocraft;
import dev.octocraft.client.OctocraftClient;
import dev.octocraft.network.OctoNetwork;
import dev.octocraft.vehicle.Armour;
import dev.octocraft.vehicle.Ballistics;
import dev.octocraft.vehicle.Convoys;
import dev.octocraft.vehicle.Gunnery;
import dev.octocraft.vehicle.VehicleEntity;
import dev.octocraft.vehicle.VehicleSizes;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.levelgen.Heightmap;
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

import java.util.ArrayList;
import java.util.List;

/**
 * Aircraft flown War Thunder's way by one player from the pilot's seat, doing every crew job at once: the
 * aircraft flies towards the mouse (W/S throttle, A/D rudder). Holding the right mouse button looks round
 * freely while the aircraft holds its course, and the gunners swing onto the crosshair. Left click fires:
 * fighters' and attack aircraft's forward guns straight ahead, and bombers' and two-seaters' gunners at the
 * crosshair (every position that can bear). Space releases a bomb; a red cross marks where it would land.
 */
@EventBusSubscriber(modid = Octocraft.MOD_ID, value = Dist.CLIENT)
public final class AirControls {
    /** v.station: 0 flying by the mouse, 1 looking round (the aircraft holds its course) */
    public static final int PILOT = 0, FREE_LOOK = 1;
    private static VehicleEntity plane;
    private static CameraType before;
    private static int fireIn, bombIn;
    private static double fov = 70;
    /** the automated test holds "look round" without the mouse button */
    public static boolean devLook;

    /** the aircraft the local player flies */
    public static VehicleEntity flown(Minecraft mc) {
        if (mc.player == null || !(mc.player.getVehicle() instanceof VehicleEntity v)) return null;
        if (!v.driven() || v.getControllingPassenger() != mc.player || v.wrecked()) return null;
        return VehicleSizes.aircraft(v.model()) ? v : null;
    }

    @SubscribeEvent
    static void tick(ClientTickEvent.Post e) {
        Minecraft mc = Minecraft.getInstance();
        VehicleEntity v = flown(mc);
        if (v != plane) {
            if (v != null && plane == null) {
                before = mc.options.getCameraType();
                mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
                v.station = PILOT;
                v.holdYaw = v.getYRot();
                v.holdPitch = 0;
                if (mc.player != null) {                           // look where the aircraft points, so it doesn't swing
                    mc.player.setYRot(v.getYRot());
                    mc.player.setXRot(v.getXRot());
                }
            } else if (v == null && before != null) {
                mc.options.setCameraType(before);
                before = null;
            }
            plane = v;
        }
        if (v == null || mc.isPaused() || mc.player == null) return;
        while (OctocraftClient.CREW_VIEW.consumeClick()) {}            // no crew stations: everything from the pilot's seat
        boolean look = devLook || (mc.options.keyUse.isDown() && mc.screen == null);
        if (look && v.station == PILOT) {                          // free look: hold the course
            v.holdYaw = v.getYRot();
            v.holdPitch = Mth.clamp(v.getXRot(), -5, 5);
            v.station = FREE_LOOK;
        } else if (!look && v.station == FREE_LOOK) {              // back on the stick: the mouse picks up where it points
            mc.player.setYRot(v.getYRot());
            mc.player.setXRot(v.getXRot());
            v.station = PILOT;
        }
        if (mc.screen != null) return;
        float[] aim = aimFrom(mc, v);                              // the gunners follow the crosshair
        send(Convoys.Op.AIM, v, VehicleEntity.packAim(aim[0], aim[1]));
        boolean gunners = !Gunnery.stations(v.model()).isEmpty();
        if (mc.options.keyAttack.isDown() && --fireIn <= 0) {
            fireIn = 3;
            boolean forward = Gunnery.weapon(v.model()) != null && (v.station == PILOT || !gunners);
            send(Convoys.Op.FIRE, v, forward ? 0 : 2);
        }
        if (mc.options.keyJump.isDown() && Gunnery.carriesBombs(v.model()) && --bombIn <= 0) {
            bombIn = 4;
            send(Convoys.Op.FIRE, v, 3);
        }
    }

    private static void send(Convoys.Op op, VehicleEntity v, int n) {
        PacketDistributor.sendToServer(new OctoNetwork.VehicleAction(op.ordinal(), v.getId(), "", "", n));
    }

    /** the gunner's aim: world yaw and pitch from the aircraft to what is under the crosshair */
    private static float[] aimFrom(Minecraft mc, VehicleEntity v) {
        var cam = mc.gameRenderer.getMainCamera();
        var lv = cam.getLookVector();
        Vec3 target = cam.getPosition().add(lv.x() * 300, lv.y() * 300, lv.z() * 300);
        Vec3 d = target.subtract(v.position());
        return new float[] {(float) Math.toDegrees(Math.atan2(-d.x, d.z)), (float) Math.toDegrees(Math.atan2(d.y, Math.hypot(d.x, d.z)))};
    }

    @SubscribeEvent
    static void keys(InputEvent.InteractionKeyMappingTriggered e) {
        if (plane != null && (e.isUseItem() || e.isAttack())) {
            e.setCanceled(true);
            e.setSwingHand(false);
        }
    }

    @SubscribeEvent
    static void fov(ViewportEvent.ComputeFov e) {
        fov = e.getFOV();
    }

    @SubscribeEvent
    static void hud(RenderGuiLayerEvent.Pre e) {
        if (plane == null) return;
        if (e.getName().equals(VanillaGuiLayers.CROSSHAIR)) {
            e.setCanceled(true);
            draw(Minecraft.getInstance(), e.getGuiGraphics(), e.getPartialTick().getGameTimeDeltaPartialTick(true));
        } else if (e.getName().equals(VanillaGuiLayers.HOTBAR) || e.getName().equals(VanillaGuiLayers.EXPERIENCE_BAR)
                || e.getName().equals(VanillaGuiLayers.FOOD_LEVEL) || e.getName().equals(VanillaGuiLayers.VEHICLE_HEALTH)) {
            e.setCanceled(true);
        }
    }

    // ---------------------------------------------------------------- the HUD

    private static final int WHITE = 0xE6FFFFFF, AMBER = 0xFFFFC040, RED = 0xFFFF4A3A, GREEN = 0xFF7CE07C, DARK = 0xC0000000, DIM = 0xA0FFFFFF;

    private static void draw(Minecraft mc, GuiGraphics g, float partial) {
        VehicleEntity v = plane;
        int w = g.guiWidth(), h = g.guiHeight(), cx = w / 2, cy = h / 2;
        boolean gunners = !Gunnery.stations(v.model()).isEmpty();
        // the crosshair: green where the gunners can bear on it
        cross(g, cx, cy, gunners && (v.station == FREE_LOOK || Gunnery.weapon(v.model()) == null) ? (Gunnery.bears(v, look(mc)) ? GREEN : RED) : WHITE);
        double yaw = Math.toRadians(v.getYRot()), pitch = Math.toRadians(-v.getXRot());     // where the nose points: the guns' line
        Vec3 nose = v.position().add(-Math.sin(yaw) * Math.cos(pitch) * 300, Math.sin(pitch) * 300, Math.cos(yaw) * Math.cos(pitch) * 300);
        float[] ns = screen(mc, nose, w, h);
        if (ns != null) TankControls.ring(g, ns[0], ns[1], 6, AMBER);
        if (Gunnery.carriesBombs(v.model()) && v.ammo()[Gunnery.Ammo.BOMB.ordinal()] > 0 && !v.onGround()) bombMark(mc, g, v, w, h);
        // flight data (bottom left)
        double kmh = v.speed * 20 * 3.6;
        int ground = mc.level.getHeight(Heightmap.Types.MOTION_BLOCKING, (int) Math.floor(v.getX()), (int) Math.floor(v.getZ()));
        int tx = 10, ty = h - 62;
        g.drawString(mc.font, String.format("%d km/h", Math.round(kmh)), tx, ty, v.speed < 0.36 * 2.6 && !v.onGround() ? RED : WHITE);
        g.drawString(mc.font, String.format("Alt %d m", Math.round(v.getY() - ground)), tx, ty + 11, WHITE);
        g.drawString(mc.font, String.format("Throttle %d%%", Math.round(v.throttle * 100)), tx, ty + 22, WHITE);
        g.fill(tx, ty + 34, tx + 70, ty + 38, DARK);
        g.fill(tx + 1, ty + 35, tx + 1 + (int) (68 * v.throttle), ty + 37, AMBER);
        float hp = 1 - TankControls.damage(v) / VehicleSizes.health(v.model());
        g.fill(tx, ty + 42, tx + 70, ty + 47, DARK);
        g.fill(tx + 1, ty + 43, tx + 1 + (int) (68 * Mth.clamp(hp, 0, 1)), ty + 46, hp > 0.5f ? GREEN : hp > 0.25f ? AMBER : RED);
        // rounds and bombs (bottom right)
        int[] am = v.ammo();
        int rx = w - 8, ry = h - 40;
        String mg = "Guns  " + am[Gunnery.Ammo.MG.ordinal()];
        g.drawString(mc.font, mg, rx - mc.font.width(mg), ry, am[Gunnery.Ammo.MG.ordinal()] == 0 ? RED : WHITE);
        if (Gunnery.carriesBombs(v.model())) {
            String b = "Bombs  " + am[Gunnery.Ammo.BOMB.ordinal()];
            g.drawString(mc.font, b, rx - mc.font.width(b), ry + 11, am[Gunnery.Ammo.BOMB.ordinal()] == 0 ? RED : WHITE);
        }
        int my = 8;
        for (var m : Armour.Module.values())
            if (v.broken(m)) {
                g.drawCenteredString(mc.font, m.label.toUpperCase() + " (repairing)", cx, my, RED);
                my += 10;
            }
        if (v.station == FREE_LOOK) g.drawCenteredString(mc.font, "LOOKING ROUND: holding course", cx, h - 30, AMBER);
        String help = "Mouse: fly   W/S: throttle   A/D: rudder   LMB: " + (Gunnery.weapon(v.model()) != null ? "guns" : "gunners")
                + (gunners ? "   RMB (hold): look round, gunners follow" : "") + (Gunnery.carriesBombs(v.model()) ? "   SPACE: bomb" : "");
        g.drawCenteredString(mc.font, help, cx, h - 18, DIM);
    }

    private static Vec3 look(Minecraft mc) {
        var lv = mc.gameRenderer.getMainCamera().getLookVector();
        return new Vec3(lv.x(), lv.y(), lv.z());
    }

    private static void cross(GuiGraphics g, int cx, int cy, int c) {
        g.fill(cx - 6, cy, cx - 1, cy + 1, c);
        g.fill(cx + 2, cy, cx + 7, cy + 1, c);
        g.fill(cx, cy - 6, cx + 1, cy - 1, c);
        g.fill(cx, cy + 2, cx + 1, cy + 7, c);
    }

    /** where a bomb released now would land: a red cross on the ground, with the height of the release */
    private static void bombMark(Minecraft mc, GuiGraphics g, VehicleEntity v, int w, int h) {
        Vec3 fall = fallPoint(mc, v);
        float[] s = fall == null ? null : screen(mc, fall, w, h);
        if (s == null) return;
        int x = Math.round(s[0]), y = Math.round(s[1]);
        g.fill(x - 8, y, x + 9, y + 1, RED);
        g.fill(x, y - 8, x + 1, y + 9, RED);
        TankControls.ring(g, s[0], s[1], 4, RED);
        double alt = v.getY() - fall.y;
        g.drawString(mc.font, String.format("%d m", Math.round(alt)), x + 7, y + 4, alt < 15 ? RED : WHITE);
    }

    /** where a bomb released now would land: the aircraft's own velocity, gravity and drag as the server steps them */
    private static Vec3 fallPoint(Minecraft mc, VehicleEntity v) {
        Vec3 pos = v.position().add(0, -0.6, 0), vel = v.getDeltaMovement();
        for (int i = 0; i < 1200; i++) {
            Vec3 next = pos.add(vel);
            var hit = mc.level.clip(new ClipContext(pos, next, ClipContext.Block.COLLIDER, ClipContext.Fluid.ANY, mc.player));
            if (hit.getType() != HitResult.Type.MISS) return hit.getLocation();
            pos = next;
            vel = vel.add(0, -Ballistics.GRAVITY, 0).scale(0.998);
        }
        return null;
    }

    /** a world point on the screen, or null behind the camera */
    private static float[] screen(Minecraft mc, Vec3 p, int w, int h) {
        var cam = mc.gameRenderer.getMainCamera();
        Vec3 rel = p.subtract(cam.getPosition());
        var lv = cam.getLookVector();
        var uv = cam.getUpVector();
        var lf = cam.getLeftVector();
        Vec3 fwd = new Vec3(lv.x(), lv.y(), lv.z()), up = new Vec3(uv.x(), uv.y(), uv.z()), right = new Vec3(-lf.x(), -lf.y(), -lf.z());
        double z = rel.dot(fwd);
        if (z <= 0.1) return null;
        double k = (h / 2.0) / Math.tan(Math.toRadians(fov) / 2);
        return new float[] {(float) (w / 2.0 + rel.dot(right) / z * k), (float) (h / 2.0 - rel.dot(up) / z * k)};
    }

    private AirControls() {}
}
