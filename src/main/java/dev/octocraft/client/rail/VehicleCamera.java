package dev.octocraft.client.rail;

import dev.octocraft.Octocraft;
import dev.octocraft.vehicle.VehicleEntity;
import dev.octocraft.vehicle.VehicleSizes;
import net.minecraft.client.Camera;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ViewportEvent;

import java.util.HashMap;
import java.util.Map;

/**
 * Where the camera stands for anyone in a vehicle. First person: the driver's eyes (a tank driver's head out
 * of his hatch at the front of the hull, otherwise sitting in the seat), or the gun's own sight. Third person:
 * an orbit round the vehicle at a distance that suits its size, from a pivot above it (so a truck or a ship
 * isn't seen from inside its own hull), kept out of walls and hills.
 */
@EventBusSubscriber(modid = Octocraft.MOD_ID, value = Dist.CLIENT)
public final class VehicleCamera {
    private static final Map<String, Vec3> DRIVER_EYES = new HashMap<>();

    /**
     * the camera is placed once it is set up for the frame and before anything is drawn: NeoForge fires the
     * main field-of-view event just then (the angles event comes too early, inside the setup)
     */
    @SubscribeEvent(priority = EventPriority.LOW)
    static void place(ViewportEvent.ComputeFov e) {
        if (!e.usedConfiguredFov()) return;                         // the hand's own pass, not the world's
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null || !(mc.player.getVehicle() instanceof VehicleEntity v)) return;
        Camera cam = e.getCamera();
        if (cam.getEntity() != mc.player) return;
        float pt = (float) e.getPartialTick();
        Vec3 base = v.getPosition(pt);
        float yaw = Mth.rotLerp(pt, v.yRotO, v.getYRot()), pitch = Mth.lerp(pt, v.xRotO, v.getXRot());
        CameraType type = mc.options.getCameraType();
        if (type.isFirstPerson()) {
            Vec3 local = TankControls.inSight() ? sight(v) : eye(v, mc.player.getVehicle() == v && v.getFirstPassenger() == mc.player);
            if (local != null) cam.setPosition(toWorld(base, yaw, pitch, local));
        } else if (!type.isMirrored()) {
            double dist = distance(v);
            Vec3 pivot = base.add(0, pivotHeight(v), 0);
            Vec3 look = Vec3.directionFromRotation(cam.getXRot(), cam.getYRot());
            Vec3 want = pivot.subtract(look.scale(dist));
            var hit = mc.level.clip(new ClipContext(pivot, want, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, mc.player));
            cam.setPosition(hit.getType() == HitResult.Type.MISS ? want : hit.getLocation().add(look.scale(0.35)));
        }
    }

    /** how far back the orbit camera stands */
    public static double distance(VehicleEntity v) {
        float L = v.size().length();
        String m = v.model();
        if (VehicleSizes.aircraft(m)) return Math.max(10, L * 1.5 + 4);
        if (VehicleSizes.armoured(m) || VehicleSizes.turreted(m)) return Math.max(6.5, L * 1.2);
        if (v.ship()) return Math.max(14, L * 0.9 + 6);
        return Math.max(4.5, L * 0.95 + 2);
    }

    private static double pivotHeight(VehicleEntity v) {
        float h = v.size().height();
        return VehicleSizes.aircraft(v.model()) ? Math.min(h, 4.5) * 0.6 + 3.2 : v.ship() ? h * 0.55 : h * 0.85 + 1.0;
    }

    /** model space to the world, with the vehicle's heading and pitch */
    static Vec3 toWorld(Vec3 base, float yaw, float pitch, Vec3 p) {
        double pr = Math.toRadians(-pitch);
        double x = p.x * Math.cos(pr) - p.y * Math.sin(pr), y = p.x * Math.sin(pr) + p.y * Math.cos(pr);
        double r = Math.toRadians(yaw), fx = -Math.sin(r), fz = Math.cos(r);
        return base.add(fx * x - fz * p.z, y, fz * x + fx * p.z);
    }

    /** the gunner's sight: just above the gun's trunnion, turned with the turret */
    private static Vec3 sight(VehicleEntity v) {
        float[] g = VehicleSizes.gun(v.model());
        if (g == null || !VehicleSizes.turreted(v.model()))          // a casemate or towed gun: the sight by the breech
            return new Vec3(v.size().length() * 0.15, Math.max(0.7, v.size().height() * 0.75) + 0.15, -0.3);
        double a = Math.toRadians(v.turret());
        double ox = 0.35;                                           // a little forward of the pivot, by the gun
        return new Vec3(g[0] + ox * Math.cos(a), g[3] + 0.32, g[1] + ox * Math.sin(a));
    }

    /**
     * a driver's eyes: in a turreted vehicle the driver's hatch at the front left of the hull (head just above
     * the roof there), in anything else sitting in the seat (seats are hip points; eyes ~0.8 m above)
     */
    private static Vec3 eye(VehicleEntity v, boolean driver) {
        String m = v.model();
        float[][] seats = v.size().seats();
        if (driver && VehicleSizes.turreted(m) && !VehicleSizes.aircraft(m)) return DRIVER_EYES.computeIfAbsent(m, k -> hatch(v));
        if (seats.length == 0) return null;
        int i = Math.max(0, Math.min(seats.length - 1, v.getPassengers().indexOf(Minecraft.getInstance().player)));
        float[] s = seats[i];
        return new Vec3(s[0], s[1] + 1.0, s[2]);
    }

    private static Vec3 hatch(VehicleEntity v) {
        TrainModels.Model model = TrainModels.get(v.model());
        float L = model.length() > 0 ? model.length() : v.size().length();
        double x = L / 2 - Math.min(1.3, L * 0.22), z = -0.45;
        double roof = 0;
        for (TrainModels.Part part : model.parts()) {
            float[] a = part.anim();
            int kind = a == null ? 0 : (int) a[0];
            if (kind == 5 || kind == 6) continue;                   // not the turret or gun
            float[] vs = part.verts();
            for (int o = 0; o < vs.length; o += 5)
                if (Math.abs(vs[o] - x) < 0.4 && Math.abs(vs[o + 2] - z) < 0.45) roof = Math.max(roof, vs[o + 1]);
        }
        if (roof <= 0) roof = v.size().height() * 0.62;
        return new Vec3(x, roof + 0.3, z);
    }

    private VehicleCamera() {}
}
