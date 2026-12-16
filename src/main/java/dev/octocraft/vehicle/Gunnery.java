package dev.octocraft.vehicle;

import dev.octocraft.registry.ModSounds;
import dev.octocraft.world.Freight;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * The guns of field pieces and warships, worked by whoever is at the controls (a player, or an AI crew through
 * {@link #fire}). Ammunition comes out of the piece's own load (its cargo): solid shot and explosive shell, so a
 * gun has to be supplied from a town like any other shipment. They fire real shells ({@link Ballistics}).
 */
public final class Gunnery {
    /** cooldown ticks, rays per shot, spread (degrees), damage per ray, range */
    public enum Weapon {
        MAIN(90, 1, 0.12f, 0, 0), MG(8, 4, 1.3f, 6, 160);

        final int cooldown, rays;
        final float spread, damage;
        final double range;

        Weapon(int cooldown, int rays, float spread, float damage, double range) {
            this.cooldown = cooldown; this.rays = rays; this.spread = spread; this.damage = damage; this.range = range;
        }

        /** ticks between shots */
        public int cooldown() { return cooldown; }
    }

    /** what a vehicle carries, from its load: the item, and rounds per item */
    public enum Ammo {
        AP("octocraft:ap_shells", "AP", "Armour-Piercing Shells"), HE("octocraft:artillery_shells", "HE", "Artillery Shells");

        public final String item, label, itemName;

        Ammo(String item, String label, String itemName) { this.item = item; this.label = label; this.itemName = itemName; }
    }

    public static final byte EVENT = 70, RELOADING = 80;
    private static final Random RND = new Random();

    /** the weapon a model carries, or null (wagons, trains, unarmed ships) */
    public static Weapon weapon(String model) {
        if (model.startsWith("ship_") && VehicleSizes.turreted(model)) return Weapon.MAIN;    // a warship's main battery
        return switch (VehicleSizes.type(model)) {
            case "fgun", "qfgun", "hhow", "siege", "lrgun", "aagun", "tank", "fturret", "mortar" -> Weapon.MAIN;
            case "ltank" -> model.equals("ltank_british") ? Weapon.MG : Weapon.MAIN;     // the Whippet has Hotchkiss guns only
            case "mg", "armcar" -> Weapon.MG;
            default -> null;
        };
    }

    /** ticks to load this gun again: the recoil brake lets a quick-firer stay laid, the heavy shell is winched up */
    public static int reload(String model) {
        Weapon w = weapon(model);
        return w == null ? 0 : model.startsWith("qfgun_") ? 36 : model.startsWith("hhow_") || model.startsWith("fturret_") ? 170 : model.startsWith("siege_") ? 420 : model.startsWith("lrgun_") ? 240 : model.startsWith("aagun_") ? 44 : model.startsWith("ltank_") && w == Weapon.MAIN ? 60 : w.cooldown;
    }

    /** a mortar: high-explosive bombs only, lobbed at 45 to 85 degrees */
    public static boolean mortar(String model) { return model.startsWith("mortar_"); }

    /** whether this model has a weapon (client side too: the attack key fires instead of punching) */
    public static boolean armed(String model) { return weapon(model) != null; }

    /** rounds per item of the load: one shell each */
    public static int perItem(String model, Ammo a) { return 1; }

    /** what a vehicle starts with when it is issued (the test command): a full combat load */
    public static java.util.Map<String, Integer> issue(String model) {
        java.util.Map<String, Integer> m = new java.util.LinkedHashMap<>();
        String k = VehicleSizes.type(model);
        if (weapon(model) == null) return m;
        if (mortar(model)) m.put(Ammo.HE.item, 24);
        else if (weapon(model) == Weapon.MG) m.put("octocraft:small_arms_ammo", 64);
        else if (VehicleSizes.piece(model)) { m.put(Ammo.AP.item, 6); m.put(Ammo.HE.item, 24); }
        else { m.put(Ammo.AP.item, 12); m.put(Ammo.HE.item, 24); m.put("octocraft:small_arms_ammo", 32); }
        return m;
    }

    // ---------------------------------------------------------------- ammunition from the load

    /** takes one round: from the opened item first, else opens another from the load */
    public static boolean take(ServerLevel level, VehicleEntity v, Ammo a) {
        Freight f = Convoys.freight(level.getServer(), v.freight);
        if (f == null) return true;                                  // a loose vehicle (no record): no bookkeeping
        int i = a.ordinal();
        if (v.loose[i] > 0) v.loose[i]--;
        else {
            int n = f.cargo.getOrDefault(a.item, 0);
            if (n <= 0) {
                v.refreshAmmo(f);
                return false;
            }
            if (n == 1) f.cargo.remove(a.item);
            else f.cargo.put(a.item, n - 1);
            v.loose[i] = perItem(v.model(), a) - 1;
            dev.octocraft.logistics.LogisticsService.changed();
        }
        v.refreshAmmo(f);
        return true;
    }

    /** a machine gun's rounds: one packet of cartridges to five bursts */
    public static boolean belt(ServerLevel level, VehicleEntity v) {
        Freight f = Convoys.freight(level.getServer(), v.freight);
        if (f == null) return true;
        if (v.loose[1] > 0) { v.loose[1]--; return true; }
        int n = f.cargo.getOrDefault("octocraft:small_arms_ammo", 0);
        if (n <= 0) return false;
        if (n == 1) f.cargo.remove("octocraft:small_arms_ammo"); else f.cargo.put("octocraft:small_arms_ammo", n - 1);
        v.loose[1] = 4;
        dev.octocraft.logistics.LogisticsService.changed();
        return true;
    }

    /** four rounds close together */
    public static void mgSound(ServerLevel level, Vec3 at) {
        level.playSound(null, at.x, at.y, at.z, ModSounds.MG_BURST.get(), SoundSource.HOSTILE, 5f, 0.95f + level.random.nextFloat() * 0.1f);
        level.sendParticles(ParticleTypes.SMOKE, at.x, at.y, at.z, 2, 0.05, 0.05, 0.05, 0.01);
    }

    private static void empty(Entity shooter, Ammo a) {
        if (shooter instanceof Player p) p.displayClientMessage(Component.literal("§cOut of " + a.label
                + ": load " + a.itemName + " (sneak + right-click the vehicle at a town)"), true);
    }

    // ---------------------------------------------------------------- the player's trigger

    /** fire from the client: the main weapon (mode 0; other modes are no longer used) */
    public static void trigger(ServerLevel level, VehicleEntity v, Player p, int mode) {
        if (p.getVehicle() != v || v.getControllingPassenger() != p || mode != 0) return;
        String m = v.model();
        Vec3 aim = VehicleSizes.turreted(m) ? null : p.getEyePosition().add(p.getLookAngle().scale(100));
        fire(level, v, p, aim);
    }

    /** switches the shell for the next round (the loaded one is cleared: a full reload) */
    /** the gun's charge: mortars default to the top one, field guns to direct fire */
    public static int charge(VehicleEntity v) {
        if (v.charge == Integer.MIN_VALUE) v.charge = Artillery.mortar(v.model()) ? Artillery.CHARGES.length - 1 : -1;
        if (Artillery.mortar(v.model()) && v.charge < 0) v.charge = 0;
        return v.charge;
    }

    /**
     * an AI crew's round from an indirect-fire piece (vehicle.GunCrews): the crew has laid it (dir) and made up the
     * charge; needs the gun loaded and a high-explosive round in its load. True if it fired.
     */
    public static boolean crewFire(ServerLevel level, VehicleEntity v, Vec3 from, Vec3 dir) {
        Weapon w = weapon(v.model());
        if (w == null || v.wrecked() || !Artillery.indirect(v.model())) return false;
        long now = level.getGameTime();
        if (now < v.readyAt || v.broken(Armour.Module.GUN)) return false;
        if (!take(level, v, Ammo.HE)) return false;
        v.readyAt = now + reload(v.model());
        boolean mortar = mortar(v.model());
        level.playSound(null, from.x, from.y, from.z, ModSounds.TANK_GUN.get(), SoundSource.HOSTILE, mortar ? 4f : 8f,
                (mortar ? 0.5f : 0.92f) + level.random.nextFloat() * 0.1f);
        level.sendParticles(ParticleTypes.FLASH, from.x, from.y, from.z, 1, 0, 0, 0, 0);
        level.sendParticles(ParticleTypes.LARGE_SMOKE, from.x, from.y, from.z, mortar ? 4 : 14, 0.25, 0.15, 0.25, 0.05);
        level.broadcastEntityEvent(v, (byte) (EVENT + w.ordinal()));
        Artillery.fire(level, v, null, from, spread(dir, w.spread * 0.5f));
        return true;
    }

    /** an indirect-fire gun's crew makes up a charge (-1: direct fire, field guns only) */
    public static void charge(VehicleEntity v, Player p, int c) {
        if (p.getVehicle() != v || !Artillery.indirect(v.model())) return;
        c = Math.max(Artillery.mortar(v.model()) ? 0 : -1, Math.min(Artillery.CHARGES.length - 1, c));
        v.charge = c;
        if (c < 0) { p.displayClientMessage(Component.literal("Direct fire"), true); return; }
        double[] b = Artillery.band(v.model(), c);
        p.displayClientMessage(Component.literal(String.format("Charge %d: %d-%d blocks", c + 1, Math.round(b[0]), Math.round(b[1]))), true);
    }

    public static void select(ServerLevel level, VehicleEntity v, Player p, int shell) {
        if (p.getVehicle() != v || weapon(v.model()) == null) return;
        shell = Math.floorMod(shell, 2);
        if (shell == v.shell()) return;
        if (weapon(v.model()) == Weapon.MG) return;
        v.setShell(shell);
        v.readyAt = level.getGameTime() + reload(v.model());
        level.broadcastEntityEvent(v, RELOADING);
        p.displayClientMessage(Component.literal("Loading " + (shell == 0 ? "armour-piercing" : "high-explosive")), true);
    }

    /**
     * fires the vehicle's weapon if it is loaded and has the ammunition: turreted guns where the turret and gun
     * point, guns on a carriage toward {@code aimAt} within their traverse (or ahead). True if it fired.
     */
    public static boolean fire(ServerLevel level, VehicleEntity v, Entity shooter, Vec3 aimAt) {
        Weapon w = weapon(v.model());
        if (w == null || v.wrecked()) return false;
        long now = level.getGameTime();
        if (now < v.readyAt) return false;
        if (v.broken(Armour.Module.GUN)) {
            if (shooter instanceof Player p) p.displayClientMessage(Component.literal("§cGun breech knocked out: repairing"), true);
            v.readyAt = now + 20;
            return false;
        }
        if (w == Weapon.MG) {                                        // a burst of its belt
            if (!(shooter instanceof net.minecraft.world.entity.LivingEntity who) || aimAt == null) return false;
            v.readyAt = now + w.cooldown;
            if (who instanceof Player p && !p.getAbilities().instabuild && !belt(level, v)) {
                p.displayClientMessage(Component.literal("§cOut of cartridges: load Small Arms Ammunition (sneak + right-click it at a town)"), true);
                v.readyAt = now + 20;
                return false;
            }
            float[] tg = VehicleSizes.gun(v.model());
            Vec3[] fd = tg != null && VehicleSizes.turreted(v.model()) ? laid(v, tg) : casemate(v, shooter, aimAt);
            for (int i = 0; i < w.rays; i++) dev.octocraft.war.GunFire.shot(level, who, fd[0], spread(fd[1], w.spread), w.damage, w.range, i == 0 ? 0 : 1);
            mgSound(level, fd[0]);
            return true;
        }
        Ammo a = v.shell() == 0 && !mortar(v.model()) ? Ammo.AP : Ammo.HE;
        if (!take(level, v, a)) {
            empty(shooter, a);
            v.readyAt = now + 20;
            return false;
        }
        v.readyAt = now + reload(v.model());

        double[] f = v.forward();
        Vec3 from, dir;
        float[] g = VehicleSizes.gun(v.model());
        if (g != null && VehicleSizes.turreted(v.model())) {
            Vec3[] fd = laid(v, g);
            from = fd[0];
            dir = fd[1];
        } else if (aimAt != null) {
            Vec3[] fd = casemate(v, shooter, aimAt);
            from = fd[0];
            dir = fd[1];
        } else {
            float L = v.size().length();
            double pitch = Math.toRadians(-v.getXRot());
            dir = new Vec3(f[0] * Math.cos(pitch), Math.sin(pitch), f[1] * Math.cos(pitch));
            from = new Vec3(v.getX() + f[0] * L * 0.5, v.getY() + Math.min(1.6, v.size().height() * 0.5), v.getZ() + f[1] * L * 0.5).add(dir.scale(1.5));
        }

        SoundEvent sound = ModSounds.TANK_GUN.get();
        boolean mortar = mortar(v.model());
        float vol = mortar ? 4f : 8f;
        // a mortar: the dull cough of the bomb leaving the tube (the crack pitched well down), no breech to work
        float pitch = (mortar ? 0.5f : 0.92f) + level.random.nextFloat() * (mortar ? 0.08f : 0.16f);
        level.playSound(null, from.x, from.y, from.z, sound, SoundSource.HOSTILE, vol, pitch);
        if (!mortar) level.playSound(null, v.getX(), v.getY() + 1, v.getZ(), ModSounds.RELOAD.get(), SoundSource.HOSTILE, 1.2f, 1f);
        level.sendParticles(ParticleTypes.FLASH, from.x, from.y, from.z, 1, 0, 0, 0, 0);
        level.sendParticles(ParticleTypes.LARGE_SMOKE, from.x, from.y, from.z, 14, 0.25, 0.15, 0.25, 0.05);
        level.sendParticles(ParticleTypes.CAMPFIRE_COSY_SMOKE, from.x, v.getY() + 0.3, from.z, 6, 1.2, 0.1, 1.2, 0.01);
        level.broadcastEntityEvent(v, (byte) (EVENT + w.ordinal()));

        if (Artillery.indirect(v.model()) && charge(v) >= 0) {
            Artillery.fire(level, v, shooter, from, spread(dir, w.spread * 0.5f));
            return true;
        }
        Ballistics.shell(level, v, shooter, from, spread(dir, w.spread), Armour.gun(v.model()), a == Ammo.HE);
        return true;
    }

    /**
     * a gun without a turret (a field gun on its carriage): it points where the gunner looks
     * within its traverse either side of the bow and its elevation, the round leaving from the front of the piece
     */
    public static Vec3[] casemate(VehicleEntity v, Entity shooter, Vec3 aimAt) {
        String m = v.model();
        boolean mortar = mortar(m), emplaced = VehicleSizes.emplaced(m);
        double[] f = v.forward();
        double bow = Math.atan2(f[1], f[0]);
        Vec3 eye = shooter != null ? shooter.getEyePosition() : v.position().add(0, 1.5, 0);     // an AI crew: from the piece
        Vec3 want = aimAt.subtract(eye);
        double yaw = Math.atan2(want.z, want.x);
        double arc = Math.toRadians(emplaced ? (mortar ? 25 : 30) : 12);
        double d = Math.atan2(Math.sin(yaw - bow), Math.cos(yaw - bow));
        yaw = bow + Math.max(-arc, Math.min(arc, d));
        double pitch = Math.atan2(want.y, Math.hypot(want.x, want.z));
        pitch = mortar ? Math.toRadians(45) + Math.max(0, Math.min(Math.toRadians(40), pitch + Math.toRadians(20)))
                : Math.max(Math.toRadians(-8), Math.min(Math.toRadians(emplaced ? (Artillery.indirect(m) && v.charge >= 0 ? 45 : 40) : 20), pitch));
        Vec3 dir = new Vec3(Math.cos(yaw) * Math.cos(pitch), Math.sin(pitch), Math.sin(yaw) * Math.cos(pitch));
        VehicleSizes.Size s = v.size();
        float h = mortar ? 1.0f : Math.min(1.8f, Math.max(0.8f, s.height() * 0.55f));
        Vec3 from = new Vec3(v.getX() + f[0] * s.length() * 0.5, v.getY() + h, v.getZ() + f[1] * s.length() * 0.5).add(dir.scale(0.6));
        return new Vec3[] {from, dir};
    }

    /** the muzzle and the way the gun points, from the turret's traverse and the gun's elevation */
    public static Vec3[] laid(VehicleEntity v, float[] g) {
        double[] f = v.forward();
        double[] right = {-f[1], f[0]};
        double yaw = Math.toRadians(v.getYRot() + v.turret()), pitch = Math.toRadians(v.gun());
        double hx = -Math.sin(yaw), hz = Math.cos(yaw);
        Vec3 dir = new Vec3(hx * Math.cos(pitch), Math.sin(pitch), hz * Math.cos(pitch));
        double px = v.getX() + f[0] * g[0] + right[0] * g[1], pz = v.getZ() + f[1] * g[0] + right[1] * g[1];
        double reach = g[2] - g[0];
        return new Vec3[] {new Vec3(px + hx * reach * Math.cos(pitch), v.getY() + g[3] + Math.sin(pitch) * reach, pz + hz * reach * Math.cos(pitch)), dir};
    }

    static Vec3 spread(Vec3 d, float deg) {
        double s = Math.toRadians(deg);
        return d.add(RND.nextGaussian() * s, RND.nextGaussian() * s, RND.nextGaussian() * s).normalize();
    }

    private Gunnery() {}
}
