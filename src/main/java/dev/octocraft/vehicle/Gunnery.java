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
 * Combat vehicles' weapons, worked by whoever is at the controls (a player, or later the AI through
 * {@link #fire}). Ammunition comes out of the vehicle's own load (its cargo): armour-piercing and
 * high-explosive shells, small-arms belts, bombs, so a vehicle has to be loaded at a town like any other
 * shipment. Main and light guns fire real shells ({@link Ballistics}); machine guns are hitscan bursts. Bombers
 * and two-seaters have gun stations (nose, dorsal, ventral, tail, rear cockpit) that fire where the gunner aims
 * if they can bear, and a bomb bay.
 */
public final class Gunnery {
    /** cooldown ticks, rays per shot, spread (degrees), damage per ray, range */
    public enum Weapon {
        MAIN(90, 1, 0.12f, 0, 0),
        AUTOCANNON(14, 1, 0.4f, 0, 0),
        MG(12, 5, 1.6f, 6, 140),
        AIR_GUNS(3, 2, 1.2f, 7, 180);                  // a steady stream (the stick fires every 3 ticks): ~ the old 6 rounds every 14 ticks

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
        AP("octocraft:ap_shells", "AP", "Armour-Piercing Shells"), HE("octocraft:artillery_shells", "HE", "Artillery Shells"),
        MG("octocraft:small_arms_ammo", "MG", "Small Arms Ammunition"), BOMB("octocraft:aerial_bombs", "Bombs", "Aerial Bombs");

        public final String item, label, itemName;

        Ammo(String item, String label, String itemName) { this.item = item; this.label = label; this.itemName = itemName; }
    }

    public static final byte EVENT = 70, RELOADING = 80;
    private static final Random RND = new Random();

    /** the weapon a model carries, or null (trucks, trains, ships) */
    public static Weapon weapon(String model) {
        if (VehicleSizes.aircraft(model)) return model.startsWith("bomber_") || model.startsWith("transport_") ? null : Weapon.AIR_GUNS;
        if (MG_ONLY.contains(model)) return Weapon.MG;
        if (AUTOCANNON.contains(model)) return Weapon.AUTOCANNON;
        if (heavyAa(model)) return Weapon.MAIN;              // the 88: one heavy shell at a time, hand-loaded
        if (model.startsWith("ship_") && VehicleSizes.turreted(model)) return Weapon.MAIN;    // a warship's main battery
        return switch (VehicleSizes.type(model)) {
            case "tank", "ltank", "htank", "td", "atgun", "fgun", "mortar" -> Weapon.MAIN;
            case "spaa", "aagun" -> Weapon.AUTOCANNON;
            case "apc" -> VehicleSizes.turreted(model) ? Weapon.AUTOCANNON : model.equals("apc_french") ? null : Weapon.MG;   // the UE: unarmed
            case "mg" -> Weapon.MG;
            case "jeep" -> null;                                       // staff cars and jeeps: no mounted gun on any model
            case "moto" -> model.equals("moto_central_european") || model.equals("moto_eastern_european") ? Weapon.MG : null;
            default -> null;
        };
    }

    /** machine guns only: the L3/35's twin Bredas, quadruple Maxims and .50s */
    private static final java.util.Set<String> MG_ONLY = java.util.Set.of("ltank_mediterranean", "spaa_eastern_european",
            "spaa_anglo_american", "spaa_south_american");
    /** tanks with a 20 mm gun (clips of shells, fired as fast as they are fed) */
    private static final java.util.Set<String> AUTOCANNON = java.util.Set.of("ltank_central_european", "ltank_eastern_european");
    /** heavy AA guns: one big shell at a time (the 88) */
    private static final java.util.Set<String> HEAVY_AA = java.util.Set.of("aagun_central_european");

    /** a heavy flak gun: the 8.8 cm, or a nation's own (haa_*: 3.7-inch, 52-K, 90/53, Type 88) */
    public static boolean heavyAa(String model) { return HEAVY_AA.contains(model) || model.startsWith("haa_"); }

    /** a mortar: high-explosive bombs only, lobbed at 45 to 85 degrees */
    public static boolean mortar(String model) { return model.startsWith("mortar_"); }

    /** whether this model has a weapon (client side too: the attack key fires instead of punching) */
    public static boolean armed(String model) {
        return weapon(model) != null || model.startsWith("bomber_") || model.startsWith("transport_");
    }

    public static boolean carriesBombs(String model) { return model.startsWith("bomber_") || model.startsWith("cas_"); }

    /** rounds per item of the load: a light gun's clip of four, a belt of four bursts */
    public static int perItem(String model, Ammo a) {
        return switch (a) {
            case AP, HE -> weapon(model) == Weapon.MAIN || HEAVY_AA.contains(model) ? 1 : 4;
            case MG -> 4;
            case BOMB -> 1;
        };
    }

    /** what a vehicle starts with when it is issued (the test command): a full combat load */
    public static java.util.Map<String, Integer> issue(String model) {
        java.util.Map<String, Integer> m = new java.util.LinkedHashMap<>();
        String k = VehicleSizes.type(model);
        switch (k) {
            case "recon", "fighter" -> { m.put(Ammo.MG.item, 40); return m; }
            case "cas" -> { m.put(Ammo.MG.item, 40); m.put(Ammo.BOMB.item, 2); return m; }
            case "transport" -> { m.put(Ammo.MG.item, 20); return m; }
            case "bomber" -> { m.put(Ammo.MG.item, 50); m.put(Ammo.BOMB.item, VehicleSizes.get(model).length() > 19 ? 12 : 8); return m; }
            default -> {}
        }
        Weapon w = weapon(model);
        if (w == null) return m;
        boolean coax = VehicleSizes.turreted(model) && !VehicleSizes.emplaced(model);
        switch (w) {
            case MAIN -> {
                if (heavyAa(model)) { m.put(Ammo.AP.item, 10); m.put(Ammo.HE.item, 30); return m; }
                if (mortar(model)) m.put(Ammo.HE.item, 24);
                else if (k.equals("fgun")) { m.put(Ammo.AP.item, 6); m.put(Ammo.HE.item, 24); }
                else if (VehicleSizes.emplaced(model)) { m.put(Ammo.AP.item, 24); m.put(Ammo.HE.item, 8); }
                else if (k.equals("td")) { m.put(Ammo.AP.item, 30); m.put(Ammo.HE.item, 10); }
                else { m.put(Ammo.AP.item, 26); m.put(Ammo.HE.item, 16); }
                if (!VehicleSizes.emplaced(model)) m.put(Ammo.MG.item, 30);
            }
            case AUTOCANNON -> {
                if (heavyAa(model)) { m.put(Ammo.AP.item, 10); m.put(Ammo.HE.item, 30); return m; }
                m.put(Ammo.AP.item, 20); m.put(Ammo.HE.item, k.equals("spaa") || k.equals("aagun") ? 30 : 12);
                if (coax || k.equals("apc")) m.put(Ammo.MG.item, 30);
            }
            case MG -> m.put(Ammo.MG.item, k.equals("mg") || k.equals("spaa") ? 60 : 40);
            default -> {}
        }
        return m;
    }

    // ---------------------------------------------------------------- ammunition from the load

    /** takes one round: from the opened item first, else opens another from the load */
    static boolean take(ServerLevel level, VehicleEntity v, Ammo a) {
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

    private static void empty(Entity shooter, Ammo a) {
        if (shooter instanceof Player p) p.displayClientMessage(Component.literal("§cOut of " + a.label
                + ": load " + a.itemName + " (sneak + right-click the vehicle at a town)"), true);
    }

    // ---------------------------------------------------------------- the player's trigger

    /** fire modes from the client: 0 main weapon, 1 coaxial MG, 2 defensive guns, 3 bomb */
    public static void trigger(ServerLevel level, VehicleEntity v, Player p, int mode) {
        if (p.getVehicle() != v || v.getFirstPassenger() != p) return;
        String m = v.model();
        switch (mode) {
            case 1 -> { if (VehicleSizes.turreted(m)) fireCoax(level, v, p); }
            case 2 -> fireDefensive(level, v, p);
            case 3 -> dropBomb(level, v, p);
            default -> {
                if (m.startsWith("bomber_") || m.startsWith("transport_")) fireDefensive(level, v, p);
                else {
                    Vec3 aim = VehicleSizes.turreted(m) || VehicleSizes.aircraft(m) ? null : p.getEyePosition().add(p.getLookAngle().scale(100));
                    fire(level, v, p, aim);
                }
            }
        }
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
        v.readyAt = now + w.cooldown;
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
        if (p.getVehicle() != v || weapon(v.model()) == null || !(weapon(v.model()) == Weapon.MAIN || weapon(v.model()) == Weapon.AUTOCANNON)) return;
        shell = Math.floorMod(shell, 2);
        if (shell == v.shell()) return;
        v.setShell(shell);
        v.readyAt = level.getGameTime() + weapon(v.model()).cooldown;
        level.broadcastEntityEvent(v, RELOADING);
        p.displayClientMessage(Component.literal("Loading " + (shell == 0 ? "armour-piercing" : "high-explosive")), true);
    }

    /**
     * fires the vehicle's weapon if it is loaded and has the ammunition: turreted guns where the turret and gun
     * point, aircraft guns straight ahead, pintle machine guns at {@code aimAt} (or ahead). True if it fired.
     */
    public static boolean fire(ServerLevel level, VehicleEntity v, Entity shooter, Vec3 aimAt) {
        Weapon w = weapon(v.model());
        if (w == null || v.wrecked()) return false;
        long now = level.getGameTime();
        if (now < v.readyAt) return false;
        boolean gun = w == Weapon.MAIN || w == Weapon.AUTOCANNON;
        if (gun && v.broken(Armour.Module.GUN)) {
            if (shooter instanceof Player p) p.displayClientMessage(Component.literal("§cGun breech knocked out: repairing"), true);
            v.readyAt = now + 20;
            return false;
        }
        Ammo a = gun ? (v.shell() == 0 && !mortar(v.model()) ? Ammo.AP : Ammo.HE) : Ammo.MG;
        // aircraft guns: one ammunition count every fifth burst (the bursts are small and frequent)
        boolean pay = w != Weapon.AIR_GUNS || (now / w.cooldown) % 5 == 0;
        if (pay && !take(level, v, a)) {
            empty(shooter, a);
            v.readyAt = now + 20;
            return false;
        }
        v.readyAt = now + w.cooldown;

        double[] f = v.forward();
        double[] right = {-f[1], f[0]};
        Vec3 from, dir;
        float[] g = VehicleSizes.gun(v.model());
        if (g != null && VehicleSizes.turreted(v.model())) {
            Vec3[] fd = laid(v, g);
            from = fd[0];
            dir = fd[1];
        } else if (gun && aimAt != null && !VehicleSizes.aircraft(v.model())) {
            Vec3[] fd = casemate(v, shooter, aimAt);
            from = fd[0];
            dir = fd[1];
        } else if (VehicleSizes.aircraft(v.model()) || aimAt == null) {
            float L = v.size().length();
            double pitch = Math.toRadians(-v.getXRot());
            dir = new Vec3(f[0] * Math.cos(pitch), Math.sin(pitch), f[1] * Math.cos(pitch));
            from = new Vec3(v.getX() + f[0] * L * 0.5, v.getY() + Math.min(1.6, v.size().height() * 0.5), v.getZ() + f[1] * L * 0.5).add(dir.scale(1.5));
        } else {
            float[] seat = v.size().seats().length > 0 ? v.size().seats()[0] : new float[] {0, 1.2f, 0};
            from = new Vec3(v.getX() + f[0] * seat[0] + right[0] * seat[2], v.getY() + seat[1] + 0.9, v.getZ() + f[1] * seat[0] + right[1] * seat[2]);
            dir = aimAt.subtract(from).normalize();
        }

        SoundEvent sound = switch (w) {
            case MAIN -> ModSounds.TANK_GUN.get();
            case AUTOCANNON -> ModSounds.SMALL_GUN.get();
            case MG -> ModSounds.MG.get();
            case AIR_GUNS -> ModSounds.CANNON.get();
        };
        boolean mortar = mortar(v.model());
        float vol = mortar ? 4f : w == Weapon.MAIN ? 8f : w == Weapon.AUTOCANNON ? 5f : 4f;
        // a mortar: the dull cough of the bomb leaving the tube (the crack pitched well down), no breech to work
        float pitch = (mortar ? 0.5f : 0.92f) + level.random.nextFloat() * (mortar ? 0.08f : 0.16f);
        level.playSound(null, from.x, from.y, from.z, sound, SoundSource.HOSTILE, vol, pitch);
        if (w == Weapon.MAIN && !mortar) level.playSound(null, v.getX(), v.getY() + 1, v.getZ(), ModSounds.RELOAD.get(), SoundSource.HOSTILE, 1.2f, 1f);
        level.sendParticles(ParticleTypes.FLASH, from.x, from.y, from.z, 1, 0, 0, 0, 0);
        level.sendParticles(w == Weapon.MAIN ? ParticleTypes.LARGE_SMOKE : ParticleTypes.SMOKE, from.x, from.y, from.z,
                w == Weapon.MAIN ? 14 : 4, 0.25, 0.15, 0.25, 0.05);
        if (w == Weapon.MAIN) level.sendParticles(ParticleTypes.CAMPFIRE_COSY_SMOKE, from.x, v.getY() + 0.3, from.z, 6, 1.2, 0.1, 1.2, 0.01);
        level.broadcastEntityEvent(v, (byte) (EVENT + w.ordinal()));

        if (gun && Artillery.indirect(v.model()) && charge(v) >= 0) {
            Artillery.fire(level, v, shooter, from, spread(dir, w.spread * 0.5f));
            return true;
        }
        if (gun) {
            Ballistics.shell(level, v, shooter, from, spread(dir, w.spread), Armour.gun(v.model()), a == Ammo.HE);
            return true;
        }
        Armour.Gun bullet = Armour.bullet(v.model());
        if (w == Weapon.AIR_GUNS) {
            // the guns in each wing, harmonised to converge about 150 blocks ahead; every round drawn as a tracer, so the pilot sees where the stream goes
            double[] fw = v.forward();
            Vec3 side = new Vec3(-fw[1], 0, fw[0]);
            double half = Math.max(1.2, v.size().width() * 0.28);
            Vec3 meet = from.add(dir.scale(150));
            List<float[]> tr = new ArrayList<>();
            int colour = tracerColour(v.model());
            for (int i = 0; i < w.rays; i++) {
                Vec3 muzzle = from.add(side.scale(i % 2 == 0 ? half : -half)).subtract(dir.scale(1.5));
                Vec3 d = spread(meet.subtract(muzzle).normalize(), w.spread * 0.6f);
                double flown = airShot(level, v, shooter, muzzle, d, w.damage, w.range, bullet, i);
                tr.add(new float[] {(float) muzzle.x, (float) muzzle.y, (float) muzzle.z, (float) d.x, (float) d.y, (float) d.z,
                        (float) flown, Float.intBitsToFloat(colour)});
            }
            tracers(level, from, tr);
            return true;
        }
        for (int i = 0; i < w.rays; i++) shot(level, v, shooter, from, spread(dir, w.spread), w.damage, w.range, bullet, i);
        return true;
    }

    /** the tracer's burning colour by the nation's practice: Soviet green, German yellow-white, Anglo-American red */
    static int tracerColour(String model) {
        if (model.endsWith("eastern_european")) return 0x60FF60;
        if (model.endsWith("central_european") || model.endsWith("nordic")) return 0xFFC030;
        if (model.endsWith("mediterranean")) return 0xFFE8B0;
        return 0xFF6A30;
    }

    /** tracer rounds to everyone near enough to see them */
    static void tracers(ServerLevel level, Vec3 at, List<float[]> rounds) {
        if (rounds.isEmpty()) return;
        float[] d = new float[rounds.size() * 8];
        for (int i = 0; i < rounds.size(); i++) System.arraycopy(rounds.get(i), 0, d, i * 8, 8);
        var pkt = new dev.octocraft.network.OctoNetwork.Tracers(d);
        for (net.minecraft.server.level.ServerPlayer p : level.players())
            if (p.position().distanceToSqr(at) < 400 * 400) net.neoforged.neoforge.network.PacketDistributor.sendToPlayer(p, pkt);
    }

    /** a turreted vehicle's coaxial machine gun, laid with the main gun */
    public static boolean fireCoax(ServerLevel level, VehicleEntity v, Entity shooter) {
        float[] g = VehicleSizes.gun(v.model());
        if (g == null || v.wrecked()) return false;
        long now = level.getGameTime();
        if (now < v.readyAt2) return false;
        if (!take(level, v, Ammo.MG)) {
            empty(shooter, Ammo.MG);
            v.readyAt2 = now + 20;
            return false;
        }
        v.readyAt2 = now + Weapon.MG.cooldown;
        Vec3[] fd = laid(v, g);
        Vec3 from = fd[0].add(fd[1].scale(-0.6)).add(0, -0.08, 0);
        level.playSound(null, from.x, from.y, from.z, ModSounds.MG.get(), SoundSource.HOSTILE, 4f, 0.95f + level.random.nextFloat() * 0.1f);
        level.sendParticles(ParticleTypes.SMOKE, from.x, from.y, from.z, 3, 0.1, 0.1, 0.1, 0.02);
        for (int i = 0; i < Weapon.MG.rays; i++)
            shot(level, v, shooter, from, spread(fd[1], Weapon.MG.spread * 0.6f), Weapon.MG.damage, Weapon.MG.range, Armour.bullet(v.model()), i);
        return true;
    }

    /**
     * a gun without a turret (casemate tank destroyers, towed guns, mortars): it points where the gunner looks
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

    // ---------------------------------------------------------------- aircraft: gun stations and the bomb bay

    /** a gun position: where it sits (model space) and the axis and half-angle of its field of fire */
    public record Station(String name, Vec3 at, Vec3 axis, double arc) {}

    /** a bomber's or two-seater's defensive positions, placed from its size */
    public static List<Station> stations(String model) {
        List<Station> out = new ArrayList<>();
        VehicleSizes.Size s = VehicleSizes.get(model);
        float L = s.length();
        float sy = s.seats().length > 0 ? s.seats()[0][1] : 1.5f;
        if (model.startsWith("bomber_")) {
            out.add(new Station("nose", new Vec3(L / 2 - 0.4, sy - 0.3, 0), new Vec3(1, 0, 0), 75));
            out.add(new Station("dorsal", new Vec3(L * 0.1, sy + 0.7, 0), new Vec3(0, 1, 0), 95));
            out.add(new Station("tail", new Vec3(-L / 2 + 0.4, sy + 0.2, 0), new Vec3(-1, 0, 0), 75));
            if (L > 19) out.add(new Station("ventral", new Vec3(-L * 0.08, sy - 1.1, 0), new Vec3(0, -1, 0), 85));
        } else if (model.startsWith("transport_")) {                // a dorsal gun where it has one (Ju 52, Li-2, SM.82)
            out.add(new Station("dorsal", new Vec3(L * 0.05, sy + 0.7, 0), new Vec3(0, 1, 0), 95));
        } else if ((model.startsWith("cas_") || model.startsWith("recon_")) && s.seats().length > 1) {
            float[] rs = s.seats()[0];
            out.add(new Station("rear gunner", new Vec3(rs[0] - 1.2, sy + 0.4, 0), new Vec3(-1, 0.35, 0).normalize(), 70));
        }
        return out;
    }

    /** a model-space point or direction into the world, with the aircraft's heading and pitch */
    static Vec3 toWorld(VehicleEntity v, Vec3 p, boolean point) {
        double pitch = Math.toRadians(-v.getXRot());
        double x = p.x * Math.cos(pitch) - p.y * Math.sin(pitch), y = p.x * Math.sin(pitch) + p.y * Math.cos(pitch);
        double[] f = v.forward();
        Vec3 w = new Vec3(f[0] * x - f[1] * p.z, y, f[1] * x + f[0] * p.z);
        return point ? v.position().add(w) : w;
    }

    /** whether any station can fire along world direction dir (the gunner's HUD shows it) */
    public static boolean bears(VehicleEntity v, Vec3 dir) {
        for (Station st : stations(v.model()))
            if (Math.toDegrees(Math.acos(Math.max(-1, Math.min(1, toWorld(v, st.axis(), false).normalize().dot(dir))))) < st.arc()) return true;
        return false;
    }

    /** every station that can bear fires a burst where the gunner aims (the sight laid by the client) */
    public static boolean fireDefensive(ServerLevel level, VehicleEntity v, Entity shooter) {
        long now = level.getGameTime();
        if (v.wrecked() || now < v.readyAt2) return false;
        float[] lay = v.lay();
        double yaw = Math.toRadians(lay[0]), pitch = Math.toRadians(lay[1]);
        Vec3 dir = new Vec3(-Math.sin(yaw) * Math.cos(pitch), Math.sin(pitch), Math.cos(yaw) * Math.cos(pitch));
        List<Station> can = new ArrayList<>();
        for (Station st : stations(v.model()))
            if (Math.toDegrees(Math.acos(Math.max(-1, Math.min(1, toWorld(v, st.axis(), false).normalize().dot(dir))))) < st.arc()) can.add(st);
        if (can.isEmpty()) {
            v.readyAt2 = now + 4;
            return false;
        }
        if (!take(level, v, Ammo.MG)) {
            empty(shooter, Ammo.MG);
            v.readyAt2 = now + 20;
            return false;
        }
        v.readyAt2 = now + Weapon.MG.cooldown;
        for (Station st : can) {
            Vec3 from = toWorld(v, st.at(), true).add(dir.scale(1.2));
            level.playSound(null, from.x, from.y, from.z, ModSounds.MG.get(), SoundSource.HOSTILE, 4f, 0.95f + level.random.nextFloat() * 0.1f);
            for (int i = 0; i < 4; i++) shot(level, v, shooter, from, spread(dir, 1.3f), 7, 200, Armour.bullet(v.model()), i);
        }
        return true;
    }

    /** opens the bomb bay for one bomb: it leaves with the aircraft's own speed */
    public static boolean dropBomb(ServerLevel level, VehicleEntity v, Entity shooter) {
        if (!carriesBombs(v.model()) || v.wrecked()) return false;
        long now = level.getGameTime();
        if (now < v.readyAt3) return false;
        Bombs bomb = Bombs.take(level, v);
        if (bomb == null) {
            empty(shooter, Ammo.BOMB);
            v.readyAt3 = now + 20;
            return false;
        }
        v.readyAt3 = now + (v.model().startsWith("bomber_") ? 8 : 15);
        Vec3 at = v.position().add(0, -0.6, 0);
        Ballistics.bomb(level, v, shooter, at, v.motion, bomb);
        if (shooter instanceof Player p) p.displayClientMessage(Component.literal(bomb.label + " bomb away"), true);
        level.playSound(null, at.x, at.y, at.z, net.minecraft.sounds.SoundEvents.IRON_TRAPDOOR_OPEN, SoundSource.HOSTILE, 1.5f, 0.6f);
        return true;
    }

    // ---------------------------------------------------------------- bullets

    static Vec3 spread(Vec3 d, float deg) {
        double s = Math.toRadians(deg);
        return d.add(RND.nextGaussian() * s, RND.nextGaussian() * s, RND.nextGaussian() * s).normalize();
    }

    private static boolean own(VehicleEntity v, Entity e) {
        return e == v || (e instanceof VehiclePart p && p.getParent() == v) || v.hasPassenger(e);
    }

    private static Entity root(Entity e) { return e instanceof VehiclePart p ? p.getParent() : e; }

    /** an aircraft's round: as any other, but a strike on the ground throws up a big plume (strafing); how far it flew */
    private static double airShot(ServerLevel level, VehicleEntity v, Entity shooter, Vec3 from, Vec3 dir, float damage, double range, Armour.Gun bullet, int ray) {
        return shot(level, v, shooter, from, dir, damage, range, bullet, ray, true);
    }

    private static void shot(ServerLevel level, VehicleEntity v, Entity shooter, Vec3 from, Vec3 dir, float damage, double range, Armour.Gun bullet, int ray) {
        shot(level, v, shooter, from, dir, damage, range, bullet, ray, false);
    }

    private static double shot(ServerLevel level, VehicleEntity v, Entity shooter, Vec3 from, Vec3 dir, float damage, double range, Armour.Gun bullet, int ray, boolean air) {
        Vec3 to = from.add(dir.scale(range));
        Entity clipper = shooter != null ? shooter : v;
        BlockHitResult bh = level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.ANY, clipper));
        Vec3 end = bh.getType() == HitResult.Type.MISS ? to : bh.getLocation();
        EntityHitResult eh = ProjectileUtil.getEntityHitResult(level, clipper, from, end, new AABB(from, end).inflate(1),
                e -> !own(v, e) && e.isAlive() && e.isPickable() && !e.isSpectator() && !(e instanceof net.minecraft.world.entity.Display), 0.3f);
        Vec3 hit = eh != null ? eh.getLocation() : end;
        if (!air && ray % 4 == 0) {                                  // tracer: every fourth round (aircraft send theirs to be drawn moving)
            double len = hit.distanceTo(from);
            for (double t = 2; t < len; t += 2.5) {
                Vec3 p = from.add(dir.scale(t));
                level.sendParticles(ParticleTypes.ELECTRIC_SPARK, p.x, p.y, p.z, 1, 0, 0, 0, 0);
            }
        }
        DamageSource src = shooter instanceof Player p ? level.damageSources().playerAttack(p) : level.damageSources().mobProjectile(v, null);
        if (eh != null) {
            Entity target = root(eh.getEntity());
            if (target instanceof VehicleEntity tv) {
                Armour.Result res = Armour.strike(tv, hit, dir, Armour.atRange(bullet.ap(), hit.distanceTo(from)), damage, false, RND);
                if (res.outcome() == Armour.Outcome.PENETRATION || res.outcome() == Armour.Outcome.HIT) {
                    tv.hurt(src, damage);
                    if (res.module() != null && RND.nextInt(6) == 0) tv.knockOut(res.module());
                }
                if (ray % 2 == 0) Impacts.armour(level, hit, dir, res.outcome(), Impacts.Size.BULLET);
            } else {
                eh.getEntity().hurt(src, damage);
                if (eh.getEntity() instanceof net.minecraft.world.entity.LivingEntity) Impacts.flesh(level, hit, eh.getEntity(), Impacts.Size.BULLET);
                else Impacts.block(level, hit, dir, Impacts.Size.BULLET);
            }
        } else if (bh.getType() != HitResult.Type.MISS) {          // a bullet strikes the ground, a wall or the water
            if (air) Impacts.strafe(level, hit, dir);
            else Impacts.block(level, hit, dir, Impacts.Size.BULLET);
            if (level.random.nextInt(8) == 0)
                level.playSound(null, hit.x, hit.y, hit.z, ModSounds.RICOCHET.get(), SoundSource.HOSTILE, 1f, 0.8f + level.random.nextFloat() * 0.4f);
        }
        return hit.distanceTo(from);
    }

    private Gunnery() {}
}
