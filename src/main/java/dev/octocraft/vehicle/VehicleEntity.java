package dev.octocraft.vehicle;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.entity.PartEntity;

import java.util.UUID;

/**
 * A real vehicle in the world: a truck, a horse wagon or one car of a train. Its model (train_models/) is
 * drawn by client.rail.VehicleRenderer; hitboxes run along its length ({@link VehiclePart}). Crew are town
 * citizens riding in its seats.
 *
 * AI vehicles belong to a shipment ({@link #freight}, unit {@link #unit}): {@link Convoys} places them along
 * the shipment's path each tick and handles hits, wrecks, crew losses and looting. They are not saved: the
 * shipment is, and the vehicles are put back whenever a player comes near.
 */
public class VehicleEntity extends Entity {
    public static final int PARTS = 16;
    private static final EntityDataAccessor<String> MODEL = SynchedEntityData.defineId(VehicleEntity.class, EntityDataSerializers.STRING);
    /** the culture whose design is drawn (a warship's own navy's look); the game's numbers stay the model's */
    private static final EntityDataAccessor<String> SKIN = SynchedEntityData.defineId(VehicleEntity.class, EntityDataSerializers.STRING);
    private static final EntityDataAccessor<Boolean> WRECK = SynchedEntityData.defineId(VehicleEntity.class, EntityDataSerializers.BOOLEAN);
    /** game time it was destroyed (1: a wreck from long ago, 0: not a wreck): how long it has been burning */
    private static final EntityDataAccessor<Long> WRECK_AT = SynchedEntityData.defineId(VehicleEntity.class, EntityDataSerializers.LONG);
    private static final EntityDataAccessor<Boolean> STOPPED = SynchedEntityData.defineId(VehicleEntity.class, EntityDataSerializers.BOOLEAN);
    /** a landing craft run up on the beach with her ramp down */
    private static final EntityDataAccessor<Boolean> BEACHED = SynchedEntityData.defineId(VehicleEntity.class, EntityDataSerializers.BOOLEAN);
    /** a road vehicle a player drives (free driving, saved with the world) */
    private static final EntityDataAccessor<Boolean> DRIVEN = SynchedEntityData.defineId(VehicleEntity.class, EntityDataSerializers.BOOLEAN);
    /** sideways lean (degrees, + = the right-hand side higher) */
    private static final EntityDataAccessor<Float> ROLL = SynchedEntityData.defineId(VehicleEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<String> FREIGHT = SynchedEntityData.defineId(VehicleEntity.class, EntityDataSerializers.STRING);
    /** a turret's traverse (degrees from the bow, + = to the right) and its gun's elevation (degrees, + = up) */
    private static final EntityDataAccessor<Float> TURRET = SynchedEntityData.defineId(VehicleEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> GUN = SynchedEntityData.defineId(VehicleEntity.class, EntityDataSerializers.FLOAT);
    /** rounds aboard by {@link Gunnery.Ammo} ("ap,he,mg,bombs"), the shell loaded (0 AP, 1 HE), modules out (bits of {@link Armour.Module}) */
    private static final EntityDataAccessor<String> AMMO = SynchedEntityData.defineId(VehicleEntity.class, EntityDataSerializers.STRING);
    /** an aircraft's bomb load as a share of what it can lift (synced: the flight model makes it heavier) */
    private static final EntityDataAccessor<Float> LOAD = SynchedEntityData.defineId(VehicleEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Integer> SHELL = SynchedEntityData.defineId(VehicleEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> MODULES = SynchedEntityData.defineId(VehicleEntity.class, EntityDataSerializers.INT);
    /** the tank, 0-1 full (-1: burns nothing, a horse wagon or a train); whether it is set up as a supply hub */
    private static final EntityDataAccessor<Float> FUEL = SynchedEntityData.defineId(VehicleEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Boolean> HUB = SynchedEntityData.defineId(VehicleEntity.class, EntityDataSerializers.BOOLEAN);

    private final VehiclePart[] parts = new VehiclePart[PARTS];
    /** the shipment and which of its vehicles / cars this is (server) */
    public UUID freight;
    public int unit;
    /** server: the lorry, horse wagon or horse a towed gun is hitched to (null: standing free) */
    public UUID towedBy;
    /** an indirect-fire gun's propellant charge (see Artillery); -1: direct fire (field guns) */
    public int charge = Integer.MIN_VALUE;

    // client: smooth movement and animation
    private int lerpSteps;
    private double lerpX, lerpY, lerpZ, lerpYRot, lerpXRot;
    /** distance driven (client), for turning wheels and horses' legs */
    public double travel, travelO;
    /** the driver's keys (set on the driving client each tick) and the speed along the heading, blocks a tick */
    public boolean inUp, inDown, inLeft, inRight;

    /** server: an AI crew driving it (a division's vehicle); null until one is needed */
    private AiDriver ai;

    public AiDriver ai() {
        if (ai == null) ai = new AiDriver(this);
        return ai;
    }

    public boolean aiDriving() { return ai != null && ai.active() && getControllingPassenger() == null; }

    /** blocks a tick along its heading (negative reversing) */
    public double speed() { return speed; }
    public double speed;

    public VehicleEntity(EntityType<? extends VehicleEntity> type, Level level) {
        super(type, level);
        for (int i = 0; i < PARTS; i++) parts[i] = new VehiclePart(this);
        setId(ENTITY_COUNTER.getAndAdd(PARTS + 1) + 1);     // parts get the ids after ours
        noPhysics = true;
    }

    @Override
    public void setId(int id) {
        super.setId(id);
        for (int i = 0; i < PARTS; i++) parts[i].setId(id + i + 1);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder b) {
        b.define(MODEL, "truck_central_european");
        b.define(SKIN, "");
        b.define(WRECK, false);
        b.define(WRECK_AT, 0L);
        b.define(STOPPED, false);
        b.define(BEACHED, false);
        b.define(DRIVEN, false);
        b.define(FREIGHT, "");
        b.define(ROLL, 0f);
        b.define(TURRET, 0f);
        b.define(GUN, 0f);
        b.define(AMMO, "");
        b.define(LOAD, 0f);
        b.define(SHELL, 0);
        b.define(MODULES, 0);
        b.define(FUEL, -1f);
        b.define(HUB, false);
    }

    /** the tank, 0-1 full, or -1 when this vehicle burns no fuel */
    public float fuel() { return entityData.get(FUEL); }

    public void setFuel(float f) { if (Math.abs(entityData.get(FUEL) - f) > 1e-4f) entityData.set(FUEL, f); }

    /** run dry: the engine gives nothing (it still coasts and steers) */
    public boolean dry() { float f = fuel(); return f >= 0 && f < 1e-4f; }

    public boolean hub() { return entityData.get(HUB); }

    public void setHub(boolean h) { entityData.set(HUB, h); }

    // ---------------------------------------------------------------- ammunition and damage

    /** server: rounds left in the opened item of each ammunition (a clip, a belt) */
    public final int[] loose = new int[Gunnery.Ammo.values().length];

    public int shell() { return entityData.get(SHELL); }

    public void setShell(int s) { entityData.set(SHELL, s); }

    /** rounds aboard of each ammunition (synced, for the HUD) */
    public int[] ammo() {
        int[] out = new int[Gunnery.Ammo.values().length];
        String s = entityData.get(AMMO);
        if (s.isEmpty()) return out;
        String[] p = s.split(",");
        for (int i = 0; i < out.length && i < p.length; i++) out[i] = Integer.parseInt(p[i]);
        return out;
    }

    /** server: recounts the rounds from the load (after a shot, or loading at a town) */
    public void refreshAmmo(dev.octocraft.world.Freight f) {
        StringBuilder b = new StringBuilder();
        for (Gunnery.Ammo a : Gunnery.Ammo.values()) {
            if (b.length() > 0) b.append(',');
            int n = a == Gunnery.Ammo.BOMB ? Bombs.count(f.cargo) : f.cargo.getOrDefault(a.item, 0) * Gunnery.perItem(model(), a) + loose[a.ordinal()];
            b.append(n);
        }
        String s = b.toString();
        if (!s.equals(entityData.get(AMMO))) entityData.set(AMMO, s);
        int cap = Bombs.capacity(model());
        float load = cap <= 0 ? 0 : Math.min(1, Bombs.loaded(f) / (float) cap);
        if (load != entityData.get(LOAD)) entityData.set(LOAD, load);
    }

    /** an airfield's fitters: every knocked-out module working again; true if any was out */
    public boolean repairModules() {
        if (entityData.get(MODULES) == 0) return false;
        entityData.set(MODULES, 0);
        return true;
    }

    public boolean broken(Armour.Module m) { return (entityData.get(MODULES) & m.bit()) != 0; }

    /** server: when each knocked-out module is working again, and how long a fire still burns */
    private final long[] repairAt = new long[Armour.Module.values().length];
    private int burning;

    /** server: a module knocked out by a penetration; the crew repair it in a while (an ammunition hit may blow the vehicle up) */
    public void knockOut(Armour.Module m) {
        if (!(level() instanceof ServerLevel sl)) return;
        if (m == Armour.Module.AMMO) {
            if (random.nextFloat() < 0.55f) {                  // the rack goes up
                sl.sendParticles(ParticleTypes.EXPLOSION_EMITTER, getX(), getY() + 1.5, getZ(), 1, 0, 0, 0, 0);
                sl.sendParticles(ParticleTypes.FLAME, getX(), getY() + 2, getZ(), 60, 0.6, 1.5, 0.6, 0.15);
                sl.playSound(null, getX(), getY(), getZ(), dev.octocraft.registry.ModSounds.EXPLOSION.get(), net.minecraft.sounds.SoundSource.HOSTILE, 10f, 0.7f);
                Convoys.hurt(sl, this, sl.damageSources().explosion(this, null), VehicleSizes.health(model()) * 2);
                return;
            }
            burning = Math.max(burning, 160);
        }
        if (m == Armour.Module.FUEL) burning = Math.max(burning, 200);
        entityData.set(MODULES, entityData.get(MODULES) | m.bit());
        repairAt[m.ordinal()] = sl.getGameTime() + (m == Armour.Module.TRACKS ? 240 : 360);
    }

    private void serverDamageTick(ServerLevel sl) {
        int mods = entityData.get(MODULES);
        if (mods != 0) {
            long now = sl.getGameTime();
            for (Armour.Module m : Armour.Module.values())
                if ((mods & m.bit()) != 0 && now >= repairAt[m.ordinal()]) {
                    mods &= ~m.bit();
                    if (getControllingPassenger() instanceof Player p)
                        p.displayClientMessage(net.minecraft.network.chat.Component.literal("§a" + m.label + " repaired"), true);
                }
            entityData.set(MODULES, mods);
        }
        if (burning > 0 && !wrecked()) {
            burning--;
            if (tickCount % 3 == 0) sl.sendParticles(ParticleTypes.FLAME, getX(), getY() + size().height() * 0.6, getZ(), 4, 0.5, 0.3, 0.5, 0.02);
            if (tickCount % 5 == 0) sl.sendParticles(ParticleTypes.LARGE_SMOKE, getX(), getY() + size().height(), getZ(), 3, 0.4, 0.2, 0.4, 0.05);
            if (burning % 20 == 0) Convoys.hurt(sl, this, sl.damageSources().onFire(), VehicleSizes.health(model()) * 0.025f);
        }
    }

    public float turret() { return entityData.get(TURRET); }

    public float gun() { return entityData.get(GUN); }

    /** client: smoothed turret and gun for drawing, and how long the engine has run (propellers) */
    public float turretO, turretC, gunO, gunC, spinO, spinC, rev;
    /** client: the gun run back by its last shot (1 = full recoil); server: when the weapon is loaded again */
    public float recoil, recoilO;
    /** server: when the main weapon and the coaxial MG are loaded again; client: game time of the last main shot */
    public long readyAt, readyAt2, readyAt3, firedAt = -1000;
    /** server: moved each tick by an AI (a wing's aircraft shown near a player), not by physics */
    public boolean puppet;
    /** server: how the vehicle has moved this last tick (a released bomb keeps it) */
    public Vec3 motion = Vec3.ZERO;
    private Vec3 lastPos;
    private double lastMoved;

    @Override
    public void handleEntityEvent(byte id) {
        if (id >= Gunnery.EVENT && id < Gunnery.EVENT + Gunnery.Weapon.values().length) {
            Gunnery.Weapon w = Gunnery.Weapon.values()[id - Gunnery.EVENT];
            if (w == Gunnery.weapon(model())) firedAt = level().getGameTime();
            if (w == Gunnery.Weapon.MAIN) recoil = 1f;
            if (w == Gunnery.Weapon.MAIN || w == Gunnery.Weapon.AUTOCANNON) reloadTicks = w.cooldown();
            else if (w == Gunnery.Weapon.AUTOCANNON) recoil = Math.max(recoil, 0.45f);
            return;
        }
        if (id == Gunnery.RELOADING) {                          // a shell change empties the breech
            Gunnery.Weapon w = Gunnery.weapon(model());
            firedAt = level().getGameTime();
            if (w != null) reloadTicks = w.cooldown();
            return;
        }
        super.handleEntityEvent(id);
    }

    /** client: how long the reload that started at {@link #firedAt} takes */
    public int reloadTicks = 1;

    /** where the gunner wants the gun (world yaw, pitch in degrees) and when he last said so (server) */
    private float layYaw, layPitch;
    private long laidAt = -100;

    /** the sight's lay (world yaw, pitch) */
    public float[] lay() { return new float[] {layYaw, layPitch}; }

    public void layOn(float[] yawPitch, long now) {
        layYaw = yawPitch[0];
        layPitch = yawPitch[1];
        laidAt = now;
    }

    /** an aim packed into one int: yaw and pitch in tenths of a degree */
    public static int packAim(float yaw, float pitch) {
        int y = Math.round((net.minecraft.util.Mth.wrapDegrees(yaw) + 180f) * 10f), p = Math.round((net.minecraft.util.Mth.clamp(pitch, -90f, 90f) + 90f) * 10f);
        return y * 2000 + p;
    }

    public static float[] unpackAim(int a) { return new float[] {(a / 2000) / 10f - 180f, (a % 2000) / 10f - 90f}; }

    /** turret traverse and gun elevation, degrees a tick: tanks' powered traverse, light turrets' hand cranks */
    public float traverseRate() {
        String m = model();
        if (antiAir(m)) return 4.0f;                                   // AA mounts slew fast
        if (m.startsWith("htank_")) return 0.9f;
        return VehicleSizes.armoured(m) ? 1.4f : 2.2f;
    }

    public float elevationRate() { return antiAir(model()) ? 2.5f : VehicleSizes.armoured(model()) ? 0.6f : 1.0f; }

    /** anti-aircraft guns, towed or self-propelled: they elevate to near the vertical */
    public static boolean antiAir(String m) { return m.startsWith("spaa_") || m.startsWith("aagun_") || m.startsWith("haa_"); }

    /**
     * the turret traverses towards where the gunner's sight is laid (stabilised: the hull can turn under it),
     * or where the driver looks if no sight is laid
     */
    private void aim(Player p) {
        boolean laid = level().getGameTime() - laidAt < 10;
        float want = net.minecraft.util.Mth.wrapDegrees((laid ? layYaw : p.getYRot()) - getYRot());
        float cur = turret();
        float rate = broken(Armour.Module.TURRET) ? 0.15f : traverseRate();     // a knocked-out drive: by hand
        float d = net.minecraft.util.Mth.clamp(net.minecraft.util.Mth.wrapDegrees(want - cur), -rate, rate);
        if (Math.abs(d) > 0.01f) entityData.set(TURRET, net.minecraft.util.Mth.wrapDegrees(cur + d));
        float g = net.minecraft.util.Mth.clamp(laid ? layPitch : -p.getXRot(), -8f, antiAir(model()) ? 85f : 20f);
        float e = elevationRate();
        if (Math.abs(g - gun()) > 0.05f) entityData.set(GUN, gun() + net.minecraft.util.Mth.clamp(g - gun(), -e, e));
    }

    /**
     * an AI crew lays the turret toward world yaw {@code yaw} and the gun to {@code pitch} at the vehicle's own rates;
     * true once both are on (within 2 degrees)
     */
    public boolean crewLay(float yaw, float pitch) {
        float want = net.minecraft.util.Mth.wrapDegrees(yaw - getYRot());
        float cur = turret();
        float rate = broken(Armour.Module.TURRET) ? 0.15f : traverseRate();
        float d = net.minecraft.util.Mth.clamp(net.minecraft.util.Mth.wrapDegrees(want - cur), -rate, rate);
        if (Math.abs(d) > 0.01f) entityData.set(TURRET, net.minecraft.util.Mth.wrapDegrees(cur + d));
        float g = net.minecraft.util.Mth.clamp(pitch, -8f, antiAir(model()) ? 85f : 20f);
        float e = elevationRate();
        if (Math.abs(g - gun()) > 0.05f) entityData.set(GUN, gun() + net.minecraft.util.Mth.clamp(g - gun(), -e, e));
        return Math.abs(net.minecraft.util.Mth.wrapDegrees(want - turret())) < 2 && Math.abs(g - gun()) < 2;
    }

    public String model() { return entityData.get(MODEL); }

    public String skin() { return entityData.get(SKIN); }

    public void setSkin(String culture) { entityData.set(SKIN, culture == null ? "" : culture); }

    /** the mesh to draw: the skin's design of this model ("ship_cruiser" + "_french") when there is one */
    public String look() {
        String s = skin();
        return s.isEmpty() ? model() : model() + "_" + s;
    }

    public void setModel(String model) {
        entityData.set(MODEL, model);
        resize();
    }

    public boolean wrecked() { return entityData.get(WRECK); }

    public void setWrecked(boolean w) {
        // a wreck brought back (a convoy's, re-spawned) is an old one: no fire, no explosion
        if (w && entityData.get(WRECK_AT) == 0) entityData.set(WRECK_AT, 1L);
        entityData.set(WRECK, w);
    }

    /** when it was destroyed: game time, 1 for long ago */
    public long wreckedAt() { return entityData.get(WRECK_AT); }

    /** destroyed just now (Convoys.hurt): starts the fire and the clock */
    public void markDestroyed(long now) { entityData.set(WRECK_AT, Math.max(2, now)); }

    public boolean stoppedHere() { return entityData.get(STOPPED); }

    /** a landing craft (LCVP, LCT): runs her bow up onto the beach and drops her ramp */
    public boolean beachCraft() { return VehicleSizes.beach(model()); }

    /** aground on the beach, ramp down */
    public boolean beached() { return entityData.get(BEACHED); }

    public void setBeached(boolean b) { if (b != beached()) entityData.set(BEACHED, b); }

    public void setStopped(boolean s) { entityData.set(STOPPED, s); }

    public VehicleSizes.Size size() { return VehicleSizes.get(model()); }

    public boolean driven() { return entityData.get(DRIVEN); }

    public float getRoll() { return entityData.get(ROLL); }

    public void setRoll(float r) { if (Math.abs(r - getRoll()) > 0.05f) entityData.set(ROLL, r); }


    public void setDriven(boolean d) {
        entityData.set(DRIVEN, d);
        noPhysics = !d;
    }

    /** the shipment this belongs to (synced, for the vehicle screen) */
    public UUID freightId() {
        String s = entityData.get(FREIGHT);
        return s.isEmpty() ? null : UUID.fromString(s);
    }

    public void link(UUID freight, int unit) {
        this.freight = freight;
        this.unit = unit;
        entityData.set(FREIGHT, freight == null ? "" : freight.toString());
    }

    /** a train car or engine (rail-bound) rather than a road vehicle */
    public boolean rail() { return model().startsWith("loco_") || model().startsWith("wagon_") || model().startsWith("brake_van") || model().startsWith("coach"); }

    @Override
    public net.minecraft.world.entity.LivingEntity getControllingPassenger() {
        if (driven() && getFirstPassenger() instanceof Player p) return p;
        return null;
    }

    @Override
    public float maxUpStep() { return driven() && !ship() ? 1.05f : 0f; }

    public boolean ship() { return model().startsWith("ship_"); }

    /** the water's surface under (x, z) (the waterline), or NaN on land */
    private double waterAt(double x, double z) {
        int bx = (int) Math.floor(x), bz = (int) Math.floor(z);
        int y = level().getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, bx, bz) - 1;
        return level().getFluidState(new net.minecraft.core.BlockPos(bx, y, bz)).is(net.minecraft.tags.FluidTags.WATER) ? y + 0.88 : Double.NaN;
    }

    /** a ship at the helm: slow to gather way and to stop, turns slowly (long ships slower), can't sail onto land */
    private void steer() {
        float real = size().length(), len = real / VehicleSizes.scale(model());   // handling by her real length
        boolean craft = beachCraft();
        double max = len < 70 ? 0.3 : 0.36, accel = len < 70 ? 0.002 : 0.0012;
        if (inUp && !dry()) speed = Math.min(max, speed + accel);
        else if (inDown && !dry()) speed = Math.max(-max * 0.3, speed - accel * (speed > 0 ? 1.6 : 0.8));
        else speed *= 0.996;
        if (Math.abs(speed) < 0.001 && !inUp && !inDown) speed = 0;
        float turn = (float) (45.0 / Math.max(20, len) * Math.min(1, Math.abs(speed) / 0.08) * Math.signum(speed == 0 ? 1 : speed));
        float dyaw = (inRight ? turn : 0) - (inLeft ? turn : 0);
        if (dyaw != 0) {
            setYRot(getYRot() + dyaw);
            if (getControllingPassenger() instanceof Player p) {
                p.setYRot(p.getYRot() + dyaw);
                p.setYHeadRot(p.getYHeadRot() + dyaw);
            }
        }
        double[] f = forward();
        if (craft && beached()) {                              // aground: only going astern takes her off
            if (inDown) setBeached(false);
            else { speed = 0; return; }
        }
        double nx = getX() + f[0] * speed, nz = getZ() + f[1] * speed;
        // a landing craft runs her bow right up the sand (her forefoot draws almost nothing); a ship keeps off
        double end = craft && speed > 0 ? real / 2 - 0.4 : (real / 2 + 2) * Math.signum(speed);
        if (speed != 0 && Double.isNaN(waterAt(nx + f[0] * end, nz + f[1] * end))) {   // the bow (or stern) would ground
            if (craft && speed > 0 && !level().isClientSide) {
                // aground: on a shelving beach the ramp goes down; against a cliff or a quay wall she only stops
                int bx = net.minecraft.util.Mth.floor(nx + f[0] * end), bz = net.minecraft.util.Mth.floor(nz + f[1] * end);
                int top = level().getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, bx, bz);
                if (top - getY() <= 3.0) setBeached(true);      // sand or shingle within 3 blocks of the waterline
            }
            speed = 0;
            return;
        }
        double y = waterAt(nx, nz);
        setPos(nx, Double.isNaN(y) ? getY() : y, nz);
        setDeltaMovement(f[0] * speed, 0, f[1] * speed);
    }

    /** driving a road vehicle: accelerate, brake and reverse, steer with the speed; climbs one-block steps */
    private void drive() {
        if (ship()) {
            steer();
            return;
        }
        String mdl = model();
        if (VehicleSizes.aircraft(mdl)) {
            fly();
            return;
        }
        boolean wagon = mdl.startsWith("horse_wagon"), tracked = VehicleSizes.armoured(mdl), plane = false;
        boolean emplaced = VehicleSizes.emplaced(mdl);
        // top speeds in blocks a tick: tanks ~ 30 km/h, light cars ~ 70 km/h, aircraft taxi at a walk; a towed gun
        // is manhandled by its crew at a walk (it needs a lorry to go further)
        // guns don't roll: machine guns and mortars are packed up and carried, the heavy pieces towed (Emplacements);
        // the crew only swings the trail round to lay it
        double max = emplaced ? 0
                : wagon ? 0.2 : mdl.startsWith("htank_") ? 0.3 : mdl.startsWith("ltank_") ? 0.52 : tracked ? 0.42
                : mdl.startsWith("jeep_") || mdl.startsWith("moto_") ? 0.95 : plane ? 0.3 : 0.55;
        double accel = emplaced ? 0.01 : wagon ? 0.006 : mdl.startsWith("htank_") ? 0.004 : tracked ? 0.006 : plane ? 0.004 : 0.012;
        boolean dead = broken(Armour.Module.ENGINE) || (broken(Armour.Module.TRACKS) && (tracked || Armour.TrainModelsInfo.tracked(mdl)));
        if (broken(Armour.Module.TRACKS) && !dead) max *= 0.35;  // a wheel shot off: limping
        if (emplaced) {                                         // a gun: the crew swings the trail, nothing rolls
            speed = 0;
            float dyaw = dead ? 0 : (inRight ? 1.2f : 0) - (inLeft ? 1.2f : 0);
            if (dyaw != 0) turnBy(dyaw, mdl);
            setDeltaMovement(0, onGround() ? -0.04 : Math.max(-1.5, getDeltaMovement().y - 0.08), 0);
            move(net.minecraft.world.entity.MoverType.SELF, getDeltaMovement());
            return;
        }
        // the ground: what it is, how it slopes, how deep the water
        Terrain.Feel t = Terrain.feel(level(), this, mdl);
        boolean onTracks = Terrain.tracks(mdl);
        boolean ground = onGround();
        double cap = max * t.speed();                            // road speed cut by the going
        double climbMax = Terrain.climb(mdl);
        double uphill = speed >= 0 ? t.ahead() : -t.pitch();     // the slope in the way it is going (+ = up)
        if (uphill > 0) cap *= Math.max(0.15, 1 - uphill / climbMax * 0.75);      // a climb takes the speed off
        boolean drives = !dead && !dry() && !t.flooded();
        double push = accel * (ground ? Math.max(0.25, t.grip()) : 0);           // tracks or wheels can only push what they grip
        if (inUp && drives) {
            if (speed < cap) speed = Math.min(cap, speed + push);
            else speed += (cap - speed) * 0.08;                  // too fast for the going: it drags it back
        } else if (inDown && (speed > 0 || drives)) {
            double brake = accel * (speed > 0 ? 2.5 : 1) * (ground ? Math.max(0.15, t.grip()) : 0.05);
            speed = Math.max(-cap * 0.3, speed - brake);
        } else if (ground) {
            speed *= t.roll();                                   // rolling resistance: mud stops it, ice hardly at all
        }
        if (dead) speed *= 0.9;
        // gravity along the slope: it runs away downhill and stalls going up
        if (ground) {
            double g = Math.sin(Math.toRadians(t.pitch())) * SLOPE_GRAVITY;
            speed -= g;
            if (t.ahead() > climbMax && speed > 0) speed = Math.min(speed, 0) - 0.01;           // too steep: it can't get up
            if (-t.pitch() > climbMax && speed < 0 && !inDown) speed = Math.max(speed, 0) + 0.01;  // nor back up it
        }
        if (Math.abs(speed) < 0.002 && !inUp && !inDown) speed = 0;
        // steering: wheels need way on, tracks turn on the spot; neither turns where it can't grip
        float turn = (wagon ? 3.5f : 3f) * (float) Math.min(1, Math.abs(speed) / (max * 0.35)) * (speed < 0 ? -1 : 1);
        if (onTracks && Math.abs(speed) < max * 0.35) turn = mdl.startsWith("htank_") ? 1.1f : 1.6f;   // neutral steer
        turn *= (float) Math.max(0.2, Math.min(1, t.grip() * 1.15));
        if (!ground) turn *= 0.2f;
        float dyaw = dead ? 0 : (inRight ? turn : 0) - (inLeft ? turn : 0);
        if (dyaw != 0) turnBy(dyaw, mdl);
        // the way it actually goes: towards where it points, as fast as the grip lets it (ice and mud slide)
        double[] f = forward();
        Vec3 was = getDeltaMovement();
        double gx = f[0] * speed, gz = f[1] * speed;
        double take = ground ? Math.max(0.06, Math.min(1, t.grip())) : 0.02;
        double vx = was.x + (gx - was.x) * take, vz = was.z + (gz - was.z) * take;
        // across a slope steeper than it can hold: it slides down the side
        double lean = Math.abs(t.rollAngle()) - Terrain.sideSlope(mdl);
        if (ground && lean > 0) {
            double dir = Math.signum(t.rollAngle());             // + = right side higher: it slides to the left
            vx += -f[1] * dir * 0.02 * Math.min(3, lean / 4);
            vz += f[0] * dir * 0.02 * Math.min(3, lean / 4);
            speed *= 0.95;
        }
        double vy = ground ? -0.04 : was.y - 0.08;
        if (t.water() > 0) vy = Math.max(vy, -0.15);            // it sinks slowly through water
        setDeltaMovement(vx, Math.max(-1.5, vy), vz);
        double y0 = getY();
        move(net.minecraft.world.entity.MoverType.SELF, getDeltaMovement());
        if (horizontalCollision) speed *= 0.3;
        if (getY() - y0 > 0.4 && ground) speed *= onTracks ? 0.9 : 0.72;            // a jolt over a step: wheels feel it more
        // the hull sits on the ground it is on: nose up a climb, leaning across a slope
        if (ground) setXRot(getXRot() + Mth.clamp((float) -t.pitch() - getXRot(), -3f, 3f));
        lastFeel = t;
    }

    private double fallSpeed;
    /** server: a shot-down aircraft's way through the air, and whether she has hit the ground */
    private Vec3 plungeVel;
    private boolean crashed;

    /**
     * a shot-down aircraft: no lift and no engine, she carries on along her path, drops away under gravity with the
     * nose following it, rolling over as she goes, and hits the ground in a fireball where her path ends
     */
    private void plunge(ServerLevel sl) {
        if (plungeVel == null) {
            Vec3 m = motion.lengthSqr() > 0.01 ? motion : getDeltaMovement();
            if (m.horizontalDistanceSqr() < 0.04) {                 // parked or crawling when hit: she just sits
                crashed = onGround();
                if (crashed) return;
            }
            plungeVel = m;
            spin = (random.nextBoolean() ? 1 : -1) * (2f + random.nextFloat() * 5f);
        }
        Vec3 v = plungeVel;
        v = new Vec3(v.x * 0.993, Math.max(-3.2, v.y - 0.035), v.z * 0.993);    // a little drag, gravity
        plungeVel = v;
        setDeltaMovement(v);
        move(net.minecraft.world.entity.MoverType.SELF, v);
        double flat = v.horizontalDistance();
        if (flat > 0.05) setYRot((float) Math.toDegrees(Math.atan2(v.z, v.x)) - 90);
        setXRot((float) -Math.toDegrees(Math.atan2(v.y, Math.max(0.01, flat))));  // the nose follows her path down
        setRoll(Mth.wrapDegrees(getRoll() + spin));
        if (onGround() || horizontalCollision || isInWater()) {
            crashed = true;
            double hit = v.length();
            if (hit > 0.6)
                sl.explode(this, getX(), getY() + 0.5, getZ(), (float) Math.min(3.5, 1.2 + hit), net.minecraft.world.level.Level.ExplosionInteraction.NONE);
            setXRot(Mth.clamp(getXRot(), -15, 15));
            setDeltaMovement(Vec3.ZERO);
            plungeVel = null;
        }
    }

    private float spin;

    /** a shot-down aircraft still on her way down (tick it from outside where her chunk isn't ticking entities) */
    public boolean falling() { return wrecked() && VehicleSizes.aircraft(model()) && !crashed && !isRemoved(); }

    public void fallFromOutside(ServerLevel sl) {
        if (falling() && !sl.isPositionEntityTicking(blockPosition())) plunge(sl);
    }

    /**
     * server: a ground vehicle against the world it drives over: it leans with the ground across, flattens what's
     * soft in its way (tanks go through fences and hedges), runs down whoever doesn't get out of the way, and a drop
     * off a bank hurts it
     */
    private void groundContact(ServerLevel sl) {
        String mdl = model();
        if (tickCount % 2 == 0) {
            Terrain.Feel t = Terrain.feel(sl, this, mdl);
            if (onGround()) setRoll(getRoll() + ((float) Mth.clamp(t.rollAngle(), -35, 35) - getRoll()) * 0.4f);
            if (getControllingPassenger() == null && onGround()) setXRot(getXRot() + Mth.clamp((float) -t.pitch() - getXRot(), -3f, 3f));
        }
        // a hard landing: off a bank, a bridge, a cliff
        if (onGround() && fallSpeed > 0.75 && !wrecked()) {
            float hurt = (float) ((fallSpeed - 0.75) * VehicleSizes.health(mdl) * 0.9);
            Convoys.hurt(sl, this, sl.damageSources().fall(), hurt);
            sl.playSound(null, blockPosition(), net.minecraft.sounds.SoundEvents.ANVIL_LAND, net.minecraft.sounds.SoundSource.NEUTRAL, 0.8f, 0.6f);
        }
        fallSpeed = onGround() ? 0 : Math.max(fallSpeed, -motion.y);
        double flat = Math.hypot(motion.x, motion.z);
        if (getControllingPassenger() == null && !aiDriving() || flat < 0.05 || wrecked()) return;
        boolean heavy = VehicleSizes.armoured(mdl) || Terrain.tracks(mdl);
        double[] f = forward();
        double dir = Math.signum(motion.x * f[0] + motion.z * f[1]);
        if (dir == 0) return;
        float L = size().length(), W = Math.min(size().width(), 3.6f);
        // the strip just ahead of the nose (or the tail, reversing), from the ground to the hull top
        double nx = getX() + f[0] * dir * (L / 2 + 0.6), nz = getZ() + f[1] * dir * (L / 2 + 0.6);
        AABB front = new AABB(nx - W / 2, getY(), nz - W / 2, nx + W / 2, getY() + Math.min(2.6, size().height()), nz + W / 2);
        if (dev.octocraft.OctoConfig.VEHICLE_CRUSH.get()) {
            int broke = 0;
            for (net.minecraft.core.BlockPos bp : net.minecraft.core.BlockPos.betweenClosed(
                    net.minecraft.core.BlockPos.containing(front.minX, front.minY, front.minZ), net.minecraft.core.BlockPos.containing(front.maxX, front.maxY, front.maxZ))) {
                var st = sl.getBlockState(bp);
                if (!Terrain.crushable(st, heavy) || sl.getBlockEntity(bp) != null && !st.is(net.minecraft.tags.BlockTags.BEDS)
                        && !st.is(net.minecraft.tags.BlockTags.BANNERS) && !st.is(net.minecraft.tags.BlockTags.ALL_SIGNS)) continue;
                sl.destroyBlock(bp, false, this);
                if (++broke >= 6) break;
            }
            if (broke > 0 && heavy) speed *= 0.97;
            // farmland under the tracks or wheels is trampled flat
            var under = net.minecraft.core.BlockPos.containing(getX(), getY() - 0.2, getZ());
            if (sl.getBlockState(under).is(net.minecraft.world.level.block.Blocks.FARMLAND))
                sl.setBlockAndUpdate(under, net.minecraft.world.level.block.Blocks.DIRT.defaultBlockState());
        }
        // run down: a few tonnes at speed hurt; anyone in the way is shoved aside
        if (flat < 0.12) return;
        for (Entity e : sl.getEntities(this, front.inflate(0.2), x -> x instanceof net.minecraft.world.entity.LivingEntity && x.isAlive()
                && x.getVehicle() != this && !(x instanceof VehiclePart))) {
            Vec3 push = new Vec3(e.getX() - getX(), 0, e.getZ() - getZ()).normalize().scale(0.6 + flat);
            e.push(push.x, 0.25, push.z);
            if (aiDriving()) continue;                          // an AI crew edges past men, it doesn't run them down
            float dmg = (float) (flat * (heavy ? 40 : 22));
            e.hurt(sl.damageSources().mobAttack(getControllingPassenger() instanceof net.minecraft.world.entity.LivingEntity le ? le : null), dmg);
            if (!heavy) speed *= 0.8;                            // a car hitting a man loses way
        }
    }

    /** gravity along a slope, blocks a tick a tick for a 90° one (gentler than falling: the drive train holds it) */
    public static double SLOPE_GRAVITY = 0.012;
    /** the ground felt last tick (client: the HUD shows it) */
    public Terrain.Feel lastFeel;

    private void turnBy(float dyaw, String mdl) {
        setYRot(getYRot() + dyaw);
        // the driver's view turns with a car; a turreted vehicle's sight stays where it is laid
        if (getControllingPassenger() instanceof Player p && !VehicleSizes.turreted(mdl)) {
            p.setYRot(p.getYRot() + dyaw);
            p.setYHeadRot(p.getYHeadRot() + dyaw);
        }
    }

    // ---------------------------------------------------------------- flight

    /** client: the engine's throttle (0-1); 0 flying by the mouse, 1 looking round (the course held); the course held */
    public float throttle;
    public int station;
    public float holdYaw, holdPitch;
    /** client: whether the controls follow the mouse (War Thunder's mouse aim) */
    public boolean mouseAim = true;

    /** top speed (blocks a tick) and how fast it turns (degrees a tick) for this type */
    private double topSpeed() {
        String m = model();
        return m.startsWith("bomber_") ? 2.6 : m.startsWith("transport_") ? 2.4 : m.startsWith("cas_") ? 3.0 : m.startsWith("recon_") ? 3.0 : 3.6;
    }

    private float turnRate() {
        String m = model();
        return m.startsWith("bomber_") ? 1.1f : m.startsWith("transport_") ? 1.0f : m.startsWith("cas_") ? 2.0f : m.startsWith("recon_") ? 2.0f : 3.2f;
    }

    /** gravity, blocks a tick squared (9.81 m/s²) */
    private static final double G = 9.81 / 400.0;

    /** the engine's pull at full throttle (blocks a tick squared): what sets climb, acceleration and top speed */
    private double thrustMax() {
        String m = model();
        // multi-engined types pull harder than their top speed suggests: enough to get a load off a field runway
        return m.startsWith("bomber_") ? 0.014 : m.startsWith("transport_") ? 0.013 : m.startsWith("cas_") ? 0.016 : m.startsWith("recon_") ? 0.014 : 0.020;
    }

    /** full-deflection roll and pitch rates (degrees a tick, at speed) and the load the airframe takes (g) */
    private float rollRate() {
        String m = model();
        return m.startsWith("bomber_") ? 2.0f : m.startsWith("transport_") ? 1.8f : m.startsWith("cas_") ? 4.5f : m.startsWith("recon_") ? 4f : 7f;
    }

    private float pitchRate() {
        String m = model();
        return m.startsWith("bomber_") ? 0.9f : m.startsWith("transport_") ? 0.8f : m.startsWith("cas_") ? 1.8f : m.startsWith("recon_") ? 2f : 2.6f;
    }

    private double gLimit() {
        String m = model();
        return m.startsWith("bomber_") ? 3 : m.startsWith("transport_") ? 2.5 : m.startsWith("cas_") ? 6 : m.startsWith("recon_") ? 5 : 7;
    }

    /** the pilot's client: the aircraft's velocity (blocks a tick) and roll (degrees, + = right wing down) */
    private Vec3 flightVel;
    public float roll;
    /** the pilot's client, for the instruments: the load pulled (g) and the angle of attack (degrees) */
    public float gLoad = 1, aoa;

    /** the aircraft's axes: forward, up and right, from yaw, pitch (degrees, + = nose up) and roll */
    private static Vec3[] axes(float yaw, float pitch, float roll) {
        double y = Math.toRadians(yaw), p = Math.toRadians(pitch), r = Math.toRadians(roll);
        Vec3 fwd = new Vec3(-Math.sin(y) * Math.cos(p), Math.sin(p), Math.cos(y) * Math.cos(p));
        Vec3 right0 = new Vec3(-Math.cos(y), 0, -Math.sin(y));
        Vec3 up0 = right0.cross(fwd);
        Vec3 up = up0.scale(Math.cos(r)).add(right0.scale(Math.sin(r)));
        return new Vec3[] {fwd, up, fwd.cross(up)};
    }

    /**
     * flight by forces. Thrust along the nose; drag against the motion, growing with the square of the speed and
     * with the lift being made; lift square to the motion, from the speed and the angle the wing meets the air at,
     * up to the stall (15 degrees), past which it falls away; weight; and the fin and tailplane turning the nose
     * into the airflow. So the aircraft has momentum: it turns by banking and pulling, bleeds speed in a hard
     * turn and gains it in a dive, mushes and stalls when slow, and sideslips if the rudder is crossed.
     * <p>
     * Flown with the mouse, a pilot model does the stick work: it rolls to put the lift toward where the pilot
     * looks and pulls (within the airframe's g limit), wings level for small corrections. W/S throttle, A/D rudder.
     * Looking round with the course held (or at a gunner's station) it holds its last heading and attitude.
     * On the ground it rolls on its wheels, steers by rudder and tail wheel, brakes with the throttle shut, and
     * lifts off when the wing carries its weight.
     */
    /** the stall as a share of top speed: light-winged types fly slower for their speed (Bf 109 about 0.26, a heavy bomber 0.35) */
    private double stallShare() {
        String m = model();
        // flaps down on the ground and the approach: every type gets off and back onto a 66-block field runway
        // (a loaded bomber in about 20 blocks, a fighter in about 27, each stopping in 10 to 15)
        return m.startsWith("bomber_") ? 0.23 : m.startsWith("transport_") ? 0.24 : m.startsWith("cas_") ? 0.24 : m.startsWith("recon_") ? 0.23 : 0.24;
    }

    private boolean wasAirborne;
    /** the pilot's client: just off the ground, the aircraft holds a climbing attitude until it has some height */
    private boolean climbOut;

    private void fly() {
        double top = topSpeed(), stall = top * stallShare();
        Player p = getControllingPassenger() instanceof Player pp ? pp : null;
        boolean engine = !broken(Armour.Module.ENGINE) && !wrecked() && !dry();
        if (inUp) throttle = Math.min(1, throttle + 0.04f);
        if (inDown) throttle = Math.max(0, throttle - 0.04f);
        boolean ground = onGround();
        Vec3[] ax = axes(getYRot(), -getXRot(), roll);
        Vec3 fwd = ax[0], up = ax[1], right = ax[2];
        if (flightVel == null) flightVel = fwd.scale(speed);
        Vec3 vel = flightVel;
        double v = vel.length();
        double authority = Mth.clamp(v / (stall * 1.4), 0.12, 1);  // the controls bite with the air over them
        float rudder = (inRight ? 1 : 0) - (inLeft ? 1 : 0);
        // ---- the pilot
        Vec3 want;
        if (station == 0 && mouseAim && p != null) {
            float look = p.getXRot();
            // climbing out: hold about 10 degrees nose-up unless the pilot looks well down
            if (climbOut && !ground && look > -10 && look < 5) look = -10;
            want = Vec3.directionFromRotation(look, p.getYRot());
            holdYaw = getYRot();
            holdPitch = Mth.clamp(getXRot(), -8, 8);
        } else {
            holdYaw += rudder * 0.6f;
            want = Vec3.directionFromRotation(holdPitch, holdYaw);
        }
        if (ground) {
            // taxiing: rudder and tail wheel steer; past flying speed the stick lifts the tail and then the nose
            double along = new Vec3(fwd.x, 0, fwd.z).normalize().dot(vel);
            float dyaw = rudder * 2f * (float) Math.min(1, Math.abs(along) / 0.15 + 0.3);
            if (station == 0 && mouseAim && p != null) dyaw += Mth.clamp(Mth.wrapDegrees(p.getYRot() - getYRot()), -1.5f, 1.5f) * (float) Math.min(1, along / 0.3);
            // past rotation speed the pilot eases the stick back: the nose comes up to the lift-off attitude
            // (looking well down holds it on the runway)
            float noseUp = v > stall * 1.05 && p_pitch(p) < 20 ? Mth.clamp(8 - p_pitch(p) * 0.5f, 4, 14) : 0;
            if (v > stall * 0.6) climbOut = true;
            setYRot(getYRot() + dyaw);
            setXRot(getXRot() + Mth.clamp(-noseUp - getXRot(), -1, 1));
            roll *= 0.8f;
            ax = axes(getYRot(), -getXRot(), roll);
            fwd = ax[0]; up = ax[1]; right = ax[2];
        } else {
            double eF = want.dot(fwd), eU = want.dot(up), eR = want.dot(right);
            double off = Math.toDegrees(Math.acos(Mth.clamp(eF, -1, 1)));
            String mdl = model();                                    // how far the type is banked in a turn
            double maxBank = mdl.startsWith("bomber_") ? 40 : mdl.startsWith("transport_") ? 35 : mdl.startsWith("cas_") ? 70 : 85;
            double wantRoll;
            if (off > 75) {
                // a hard reversal: roll the lift straight at the aim and pull
                wantRoll = Mth.clamp(Mth.wrapDegrees(roll + Math.toDegrees(Math.atan2(eR, eU))), -maxBank, maxBank);
            } else {
                // as a pilot flies: bank in proportion to the change of heading wanted, the stick takes the nose
                // up or down; small corrections with the wings near level
                Vec3 fh = new Vec3(fwd.x, 0, fwd.z);
                if (fh.lengthSqr() < 1e-6) fh = new Vec3(-Math.sin(Math.toRadians(getYRot())), 0, Math.cos(Math.toRadians(getYRot())));
                fh = fh.normalize();
                Vec3 rh = new Vec3(-fh.z, 0, fh.x);
                double lat = Math.toDegrees(Math.atan2(want.dot(rh), want.dot(fh)));
                wantRoll = Mth.clamp(lat * 2.5, -maxBank, maxBank);
            }
            double rollCmd = Mth.clamp(Mth.wrapDegrees(wantRoll - roll) * 0.3, -rollRate(), rollRate()) * authority;
            double pull = Math.toDegrees(Math.atan2(eU, Math.max(0.05, eF)));
            double pitchCmd = Mth.clamp(pull * 0.3, -pitchRate() * 0.6, pitchRate()) * authority;
            double yawCmd = (Mth.clamp(Math.toDegrees(Math.atan2(eR, Math.max(0.05, eF))) * 0.06, -0.4, 0.4) + rudder * 0.7) * authority;
            // stick and rudder: pitch about the wing's axis, yaw about the vertical of the aircraft, roll about the nose
            double a = Math.toRadians(pitchCmd);
            Vec3 f2 = fwd.scale(Math.cos(a)).add(up.scale(Math.sin(a)));
            up = up.scale(Math.cos(a)).subtract(fwd.scale(Math.sin(a)));
            fwd = f2;
            a = Math.toRadians(yawCmd);
            f2 = fwd.scale(Math.cos(a)).add(right.scale(Math.sin(a)));
            right = right.scale(Math.cos(a)).subtract(fwd.scale(Math.sin(a)));
            fwd = f2;
            a = Math.toRadians(rollCmd);
            Vec3 u2 = up.scale(Math.cos(a)).add(right.scale(Math.sin(a)));
            right = right.scale(Math.cos(a)).subtract(up.scale(Math.sin(a)));
            up = u2;
            // the tail weathervanes the nose into the airflow
            if (v > 0.05) {
                Vec3 vh = vel.scale(1 / v);
                fwd = fwd.add(vh.subtract(fwd).scale(0.05 * authority)).normalize();
            }
            up = up.subtract(fwd.scale(up.dot(fwd))).normalize();
            right = fwd.cross(up);
        }
        // ---- the forces (all but weight shared out over the mass: a full bomb load and full tanks make it heavier,
        // so it takes off faster and longer, climbs slower and stalls sooner)
        double fuelShare = Math.max(0, fuel());
        double mass = 1 + 0.2 * entityData.get(LOAD) + 0.06 * Math.min(1, fuelShare);
        // a propeller pulls hardest at a standstill and less as the speed builds
        Vec3 acc = fwd.scale(engine ? throttle * thrustMax() * Math.max(0.6, 1.45 - 0.7 * v / top) : 0);
        if (climbOut && !ground) {
            int below = level().getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, getBlockX(), getBlockZ());
            if (getY() - below > 18 || v < stall) climbOut = false;
        }
        gLoad = 0;
        aoa = 0;
        if (v > 1e-4) {
            Vec3 vh = vel.scale(1 / v);
            // the wing is rigged a few degrees nose-up on the fuselage; on the ground a tail-dragger sits tail-down on top
            double alpha = Math.atan2(-vel.dot(up), vel.dot(fwd)) + Math.toRadians(ground ? 10 : 3);
            double stallA = Math.toRadians(15), abs = Math.abs(alpha);
            double cl = abs <= stallA ? alpha / stallA : Math.signum(alpha) * Math.max(0.35, 1 - (abs - stallA) / stallA);
            double q = (v / stall) * (v / stall);
            double lift = Mth.clamp(G * q * cl, -G * gLimit() * 0.5, G * gLimit());
            Vec3 ld = up.subtract(vh.scale(up.dot(vh)));
            if (ld.lengthSqr() > 1e-9) acc = acc.add(ld.normalize().scale(lift));
            double beta = vel.dot(right) / v;                       // sideslip: the fin pushes the air back in line
            acc = acc.subtract(right.scale(beta * Math.min(q, 4) * G * 1.5));
            double k = thrustMax() / (top * top);
            double drag = k * v * v * (1 + 0.6 * cl * cl + (abs > stallA ? 1.5 : 0)) + (ground ? 0.0015 : 0);
            // landing flaps: throttle shut low over the ground, they come down and the drag takes her to the stall
            // and onto the runway instead of floating the length of it
            if (throttle < 0.05f && !ground && v > stall) {
                int below = level().getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, getBlockX(), getBlockZ());
                if (getY() - below < 15) drag += k * v * v * 2.5;
            }
            acc = acc.subtract(vh.scale(Math.min(drag, v)));
            gLoad = (float) (lift / G / (1 + 0.2 * entityData.get(LOAD)));
            aoa = (float) Math.toDegrees(alpha);
        }
        acc = acc.scale(1 / mass).add(0, -G, 0);
        if (ground) {                                               // on its wheels: no sliding sideways
            Vec3 hf = new Vec3(fwd.x, 0, fwd.z).normalize();
            double along = vel.add(acc).dot(hf);
            if (throttle < 0.05f) along = Math.max(0, along * 0.965 - 0.008);   // throttle closed: wheel brakes on
            double vy = Math.max(0, vel.y) + acc.y;                // once the wing carries it, it lifts off
            vel = hf.scale(Math.max(0, along)).add(0, vy < 0 ? -0.04 : vy, 0);
        } else {
            vel = vel.add(acc);
        }
        if (vel.length() > top * 2.2) vel = vel.normalize().scale(top * 2.2);
        speed = vel.length();
        setDeltaMovement(vel);
        double before = speed;
        move(net.minecraft.world.entity.MoverType.SELF, vel);
        if (horizontalCollision) vel = vel.scale(before > 1.2 ? 0.05 : 0.3);   // flew into something
        if (verticalCollision && vel.y < 0) vel = new Vec3(vel.x, -0.04, vel.z);
        flightVel = vel;
        speed = vel.length();
        // the attitude back to yaw, pitch and roll
        double fy = Mth.clamp(fwd.y, -0.996, 0.996);
        float yaw = (float) Math.toDegrees(Math.atan2(-fwd.x, fwd.z));
        float pitch = (float) Math.toDegrees(Math.asin(fy));
        if (!ground) {
            Vec3[] base = axes(yaw, pitch, 0);
            roll = (float) Math.toDegrees(Math.atan2(up.dot(base[2]), up.dot(base[1])));
            setYRot(yaw);
            setXRot(-pitch);
        }
        bankO = bankC;
        bankC = -roll;                                              // the renderer's bank: + = left wing down
    }

    /** the pilot's client: put the aircraft in flight at this velocity (tests, an air start) */
    public void launch(Vec3 vel) {
        flightVel = vel;
        speed = vel.length();
        wasAirborne = true;
    }

    private static float p_pitch(Player p) { return p == null ? 0 : p.getXRot(); }

    /**
     * server: an aircraft meeting the ground. Gear takes a sink of about 3 m/s (0.15 blocks a tick) as a normal
     * landing; harder and it is damaged (the undercarriage, the airframe); a crash into the ground at 14 m/s or
     * nose-down at speed wrecks it
     */
    private void touchdown(ServerLevel sl) {
        int ground = sl.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, getBlockX(), getBlockZ());
        double agl = getY() - ground;
        // the hardest sink of the last few ticks: the client may stop it a tick before the server sees it down
        prevSink = Math.min(prevSink * 0.6, motion.y);
        if (agl > 1.5) wasAirborne = true;
        if (agl < 0.6 && wasAirborne) {
            wasAirborne = false;
            double sink = Math.max(0, -prevSink), along = Math.hypot(motion.x, motion.z);
            if (along > 5 || sink > 5) { prevSink = 0; return; }                        // a teleport, not a landing
            float hp = VehicleSizes.health(model());
            if (sink > 0.7 || getXRot() > 15 && along > 1.2) {
                Convoys.hurt(sl, this, sl.damageSources().flyIntoWall(), hp * 3);
            } else if (sink > 0.3) {
                Convoys.hurt(sl, this, sl.damageSources().fall(), hp * (float) ((sink - 0.3) * 1.5));
                if (getControllingPassenger() instanceof Player p) p.displayClientMessage(net.minecraft.network.chat.Component.literal("§cHeavy landing"), true);
            }
            prevSink = 0;
        }
    }

    private double prevSink;


    /** client: landing gear, 0 down and locked .. 1 up (eased in the renderer) */
    public float gearO, gearC;
    private boolean gearSelected;                              // the lever: true = up

    /**
     * client: what a pilot does with the gear lever. Up once it is climbing away clear of the ground; down on the
     * approach (descending, slowed, low) and always on the ground. Every client works it out from the motion it
     * sees, so the pilot's and everyone else's agree closely enough. Fixed-gear types have no gear parts to move.
     */
    private void gear() {
        double ground = level().getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, getBlockX(), getBlockZ());
        double agl = getY() - ground, climb = getY() - yo, pace = Math.hypot(getX() - xo, getZ() - zo);
        if (onGround() || agl < 2.5 || wrecked() && agl < 6) gearSelected = false;
        else if (!gearSelected && (agl > 6 && climb > 0.03 || agl > 45)) gearSelected = true;          // positive climb: gear up
        else if (gearSelected && agl < 24 && climb < -0.02 && pace < topSpeed() * 0.7) gearSelected = false;   // on finals
        // a fighter's gear ran through in about 6 seconds, a bomber's or a transport's in 10-15
        String m = model();
        float rate = 1f / (20 * (m.startsWith("bomber_") || m.startsWith("transport_") ? 11 : 6));
        gearO = gearC;
        gearC = Mth.clamp(gearC + (gearSelected ? rate : -rate), 0, 1);
        if (gearHeld >= 0) gearO = gearC = gearHeld;
    }

    /** devtest: hold every aircraft's gear at this position (-1: off) */
    public static float gearHeld = -1;

    /** client: the visual bank of an aircraft in a turn (degrees) */
    public float bankO, bankC;
    private float yawSeen;

    @Override
    public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
        super.onSyncedDataUpdated(key);
        if (MODEL.equals(key)) resize();
        if (DRIVEN.equals(key)) noPhysics = !driven();       // the driver's client collides too
    }

    private void resize() {
        VehicleSizes.Size s = size();
        refreshDimensions();
        float w = Math.min(s.width(), 3.2f), h = Math.max(1f, s.height());
        float[][] deck = VehicleSizes.deck(model());
        for (int i = 0; i < PARTS; i++) {
            if (deck != null) {                                // a ship: boxes the beam's width, up to the deck, to walk on
                float[] d = deck[i * deck.length / PARTS];
                parts[i].resize(Math.max(1f, d[1] * 2 * 0.92f), Math.max(1f, d[0]));
            } else {
                parts[i].resize(w, h);
            }
        }
        placeParts();
    }

    @Override
    public EntityDimensions getDimensions(Pose pose) {
        VehicleSizes.Size s = size();
        return EntityDimensions.scalable(Math.min(s.width(), 3.2f), Math.max(1f, s.height()));
    }

    @Override
    public boolean isMultipartEntity() { return true; }

    @Override
    public PartEntity<?>[] getParts() { return parts; }

    /** forward direction (x, z) for the yaw */
    public double[] forward() {
        double r = Math.toRadians(getYRot());
        return new double[] {-Math.sin(r), Math.cos(r)};
    }

    private void placeParts() {
        double[] f = forward();
        float L = size().length();
        double pitch = Math.toRadians(-getXRot());
        for (int i = 0; i < PARTS; i++) {
            double off = ((i + 0.5) / PARTS - 0.5) * (ship() ? L : Math.max(0, L - Math.min(size().width(), 3.2f)));
            VehiclePart p = parts[i];
            double y = getY() + Math.sin(pitch) * off;
            p.xo = p.getX();
            p.yo = p.getY();
            p.zo = p.getZ();
            p.setPos(getX() + f[0] * off * Math.cos(pitch), y, getZ() + f[1] * off * Math.cos(pitch));
        }
    }

    @Override
    public void tick() {
        super.tick();
        if (puppet && !level().isClientSide) { }               // flown from outside (war.air.WingVisuals)
        else if (driven() && isControlledByLocalInstance() && (level().isClientSide || getControllingPassenger() != null)) drive();
        else if (driven() && !level().isClientSide && aiDriving() && !ship() && !VehicleSizes.aircraft(model())) {
            ai.tick((ServerLevel) level());                    // an AI crew at the controls: the same driving as a player's
            drive();
        }
        else if (driven() && ship() && !level().isClientSide && aiDriving()) {
            ai.tick((ServerLevel) level());                    // an AI coxswain (landing craft): straight for the goal
            steer();
        }
        else if (driven() && ship() && !level().isClientSide && getControllingPassenger() == null) {
            speed = 0;                                         // a ship lying idle floats where she is
            double y = waterAt(getX(), getZ());
            if (!Double.isNaN(y)) setPos(getX(), wrecked() ? y - 4 : y, getZ());
            setDeltaMovement(0, 0, 0);
        } else if (driven() && !level().isClientSide && wrecked() && VehicleSizes.aircraft(model()) && !crashed) {
            plunge((ServerLevel) level());                     // shot down: she falls on along her path into the ground
        } else if (driven() && !level().isClientSide && getControllingPassenger() == null) {
            speed = 0;                                         // parked: settle on the ground
            // pressed lightly onto the ground: a zero move would read as airborne the next tick, and it flickered
            // between the two (aircraft visibly twitched on and off their tail wheels)
            setDeltaMovement(0, onGround() ? -0.04 : Math.max(-1.5, getDeltaMovement().y - 0.08), 0);
            if (onGround() && getXRot() != 0 && VehicleSizes.aircraft(model())) setXRot(0);
            move(net.minecraft.world.entity.MoverType.SELF, getDeltaMovement());
        }
        if (!level().isClientSide && driven() && getControllingPassenger() instanceof Player p && VehicleSizes.turreted(model())) aim(p);
        if (level() instanceof ServerLevel sl) {
            if (towedBy != null) Emplacements.tow(sl, this);
            serverDamageTick(sl);
            Vec3 now = position();
            if (lastPos != null) {
                motion = now.subtract(lastPos);
                double moved = motion.length();
                // an aircraft flown into the ground or a hill at speed: the client stops it dead
                // (a jump longer than any aircraft flies in a tick is a teleport, not flight)
                if (VehicleSizes.aircraft(model()) && driven() && getControllingPassenger() != null && lastMoved > 1.3 && lastMoved < 5
                        && moved < lastMoved * 0.25 && !wrecked()
                        // something in the way: a hill or a building, not the runway under its wheels
                        && !sl.noCollision(this, getBoundingBox().inflate(0.8, 0, 0.8).move(0, 0.6, 0)))
                    Convoys.hurt(sl, this, sl.damageSources().flyIntoWall(), VehicleSizes.health(model()) * 2);
                lastMoved = moved;
                if (VehicleSizes.aircraft(model()) && driven() && getControllingPassenger() != null && !wrecked()) touchdown(sl);
                Supply.tick(sl, this, Math.hypot(motion.x, motion.z), moved);
                if (driven() && !ship() && !rail() && !VehicleSizes.aircraft(model()) && !puppet) groundContact(sl);
                // a mine under its tracks or wheels (every vehicle on land, a division's too)
                if (tickCount % 2 == 1 && !ship() && !rail() && !wrecked() && (moved > 0.01 || tickCount % 20 == 1)) MineBlock.under(sl, this);
            }
            lastPos = now;
        }
        if (level().isClientSide && wrecked()) Wrecks.burn(this);
        if (level().isClientSide) {
            turretO = turretC;
            gunO = gunC;
            recoilO = recoil;
            recoil = recoil > 0.6f ? recoil - 0.35f : Math.max(0, recoil - 0.06f);     // slammed back, then run out
            turretC = turretO + net.minecraft.util.Mth.wrapDegrees(turret() - turretO);
            gunC = gun();
            // propellers: run up while someone is at the controls or it is moving, run down when left
            boolean running = !wrecked() && (getFirstPassenger() != null || Math.abs(travel - travelO) > 0.01);
            rev = (float) net.minecraft.util.Mth.clamp(rev + (running ? 0.02 : -0.01), 0, 1);
            spinO = spinC;
            spinC += rev;
            if (VehicleSizes.aircraft(model())) gear();
            if (lerpSteps > 0) {
                double t = 1.0 / lerpSteps;
                double x = getX() + (lerpX - getX()) * t, y = getY() + (lerpY - getY()) * t, z = getZ() + (lerpZ - getZ()) * t;
                setYRot(getYRot() + (float) (net.minecraft.util.Mth.wrapDegrees(lerpYRot - getYRot()) * t));
                setXRot(getXRot() + (float) ((lerpXRot - getXRot()) * t));
                lerpSteps--;
                setPos(x, y, z);
            }
            if (VehicleSizes.aircraft(model()) && !isControlledByLocalInstance()) {   // others' aircraft bank from their turning
                float turned = Mth.wrapDegrees(getYRot() - yawSeen);
                bankO = bankC;
                bankC += (Mth.clamp(-turned * 14f, -60, 60) - bankC) * 0.2f;
            }
            yawSeen = getYRot();
            travelO = travel;
            double mx = getX() - xo, mz = getZ() - zo, moved = Math.hypot(mx, mz);
            double[] fw = forward();
            if (moved < 4) travel += (mx * fw[0] + mz * fw[1]) < -1e-4 ? -moved : moved;   // backwards turns the wheels back
            if ((moved > 0.02 || (ship() && random.nextInt(4) == 0)) && !wrecked()) smoke();
            if (ship() && moved > 0.03 && !wrecked()) wake(moved);
        } else if (freight == null || (tickCount % 40 == 0 && !Convoys.exists(getServer(), freight))) {
            discard();                                         // left over from a shipment that is gone
            return;
        } else if (driven() && tickCount % 20 == 0) {
            Convoys.drivenAt(getServer(), this);               // where the player's vehicle is, for the map
            var fr = Convoys.freight(getServer(), freight);
            if (fr != null && Gunnery.armed(model())) refreshAmmo(fr);   // loaded or unloaded at a town
        }
        if (ship()) carry();
        placeParts();
    }

    // ---------------------------------------------------------------- walking the decks

    private Vec3 carryPos;
    private float carryYaw;

    /**
     * people and things standing on a ship's deck go with her: moved by her way and turned with her helm (the
     * local player on each client, everything else on the server)
     */
    private void carry() {
        Vec3 now = position();
        if (carryPos != null) {
            double dx = now.x - carryPos.x, dy = now.y - carryPos.y, dz = now.z - carryPos.z;
            float dyaw = Mth.wrapDegrees(getYRot() - carryYaw);
            boolean moved = Math.abs(dx) + Math.abs(dy) + Math.abs(dz) > 1e-5 || Math.abs(dyaw) > 1e-4;
            if (moved && Math.abs(dx) + Math.abs(dz) < 8) {
                AABB all = null;
                for (VehiclePart p : parts) all = all == null ? p.getBoundingBox() : all.minmax(p.getBoundingBox());
                java.util.List<? extends Entity> near = level().isClientSide
                        ? level().players().stream().filter(Player::isLocalPlayer).toList()
                        : level().getEntities(this, all.inflate(0, 1, 0), e -> !(e instanceof Player) && !(e instanceof VehiclePart)
                                && !(e instanceof VehicleEntity ve && (ve.ship() || ve.rail() || ve.getControllingPassenger() != null))
                                && !e.isPassenger() && !(e instanceof net.minecraft.world.entity.Display));   // cargo vehicles ride along
                double a = Math.toRadians(dyaw), c = Math.cos(a), s = Math.sin(a);
                for (Entity e : near) {
                    if (e.isPassenger() || !onDeck(e)) continue;
                    double rx = e.getX() - carryPos.x, rz = e.getZ() - carryPos.z;
                    e.setPos(now.x + rx * c - rz * s, e.getY() + dy, now.z + rx * s + rz * c);
                    if (dyaw != 0) {
                        e.setYRot(e.getYRot() + dyaw);
                        e.setYHeadRot(e.getYHeadRot() + dyaw);
                    }
                }
            }
        }
        carryPos = now;
        carryYaw = getYRot();
    }

    /** a ground vehicle standing on a ship's deck: that ship, else null */
    public VehicleEntity shipUnder() {
        if (ship()) return null;
        for (Entity e : level().getEntities(this, getBoundingBox().inflate(0.3, 0.8, 0.3), x -> x instanceof VehiclePart)) {
            VehiclePart p = (VehiclePart) e;
            double top = p.getBoundingBox().maxY;
            if (p.getParent().ship() && top <= getY() + 0.5 && top >= getY() - 0.7) return p.getParent();
        }
        return null;
    }

    /**
     * a ship: a free stretch of open deck for a vehicle of this length (clear of the superstructure round the funnel
     * and of the vehicles already aboard), as (x, y, z) on the deck; null when she's full
     */
    public Vec3 deckSlot(VehicleEntity cargo) {
        if (!ship()) return null;
        float L = size().length(), need = cargo.size().length();
        float[] ch = size().chimney();
        double funnel = ch == null ? 0 : ch[0];
        int[] order = new int[PARTS];                                  // from amidships out, fore and aft in turn
        for (int k = 0, a = PARTS / 2, b = PARTS / 2 - 1; k < PARTS; k++) order[k] = k % 2 == 0 ? a++ : b--;
        for (int i : order) {
            if (i < 1 || i > PARTS - 2) continue;                      // not on the bow or stern rake
            double along = ((i + 0.5) / PARTS - 0.5) * L;
            if (Math.abs(along - funnel) < 0.16 * L + need / 2) continue;      // the bridge house and funnel
            AABB d = parts[i].getBoundingBox();
            AABB fore = parts[i + 1].getBoundingBox(), aft = parts[i - 1].getBoundingBox();
            if (Math.abs(fore.maxY - d.maxY) > 0.6 || Math.abs(aft.maxY - d.maxY) > 0.6) continue;   // a step in the deck
            Vec3 at = new Vec3(d.getCenter().x, d.maxY + 0.05, d.getCenter().z);
            boolean taken = !level().getEntities(this, new AABB(at, at).inflate(need / 2 + 2.5, 3, need / 2 + 2.5),
                    e -> e instanceof VehicleEntity v && v != cargo && !v.ship()).isEmpty();
            if (!taken) return at;
        }
        return null;
    }

    /** standing on one of the deck boxes (as they were before this tick's move) */
    private boolean onDeck(Entity e) {
        AABB b = e.getBoundingBox();
        for (VehiclePart p : parts) {
            AABB d = p.getBoundingBox();
            if (b.maxX > d.minX && b.minX < d.maxX && b.maxZ > d.minZ && b.minZ < d.maxZ && b.minY >= d.maxY - 0.35 && b.minY <= d.maxY + 0.6)
                return true;
        }
        return false;
    }

    /** a vehicle never runs into its own hitboxes */
    @Override
    public boolean canCollideWith(Entity other) {
        return !(other instanceof VehiclePart p && p.getParent() == this) && super.canCollideWith(other);
    }

    /** a ship under way: spray at the bow, foam along the sides and astern */
    private void wake(double moved) {
        double[] f = forward();
        float len = size().length(), w = size().width();
        int n = (int) Math.min(6, 1 + moved * 6);
        double wy = getY() + 0.3;
        for (int i = 0; i < n; i++) {
            for (int side = -1; side <= 1; side += 2) {
                double bx = getX() + f[0] * (len / 2 - 4) - f[1] * side * w * 0.3, bz = getZ() + f[1] * (len / 2 - 4) + f[0] * side * w * 0.3;
                level().addParticle(ParticleTypes.SPLASH, bx + random.nextGaussian() * 0.6, wy + 0.4, bz + random.nextGaussian() * 0.6,
                        -f[1] * side * 0.2, 0.15, f[0] * side * 0.2);
                double t = random.nextDouble() - 0.5;           // along the sides
                double sx = getX() + f[0] * len * t - f[1] * side * (w / 2 + 0.5), sz = getZ() + f[1] * len * t + f[0] * side * (w / 2 + 0.5);
                if (random.nextInt(3) == 0) level().addParticle(ParticleTypes.BUBBLE_POP, sx, wy, sz, 0, 0.02, 0);
            }
            double ax = getX() - f[0] * (len / 2 + 2 + random.nextDouble() * 8), az = getZ() - f[1] * (len / 2 + 2 + random.nextDouble() * 8);
            level().addParticle(ParticleTypes.CLOUD, ax + random.nextGaussian(), wy, az + random.nextGaussian(), 0, 0.01, 0);
        }
    }

    /** steam from a locomotive's chimney while it runs */
    private void smoke() {
        float[] ch = size().chimney();
        if (ch == null || VehicleSizes.emplaced(model()) || random.nextInt(2) != 0) return;   // guns have no engine
        double[] f = forward();
        level().addParticle(random.nextInt(3) == 0 ? ParticleTypes.LARGE_SMOKE : ParticleTypes.CAMPFIRE_COSY_SMOKE,
                getX() + f[0] * ch[0], getY() + ch[1] + 0.2, getZ() + f[1] * ch[0], 0, 0.08, 0);
    }

    @Override
    public void lerpTo(double x, double y, double z, float yRot, float xRot, int steps) {
        if (isControlledByLocalInstance()) return;             // the driver's own client moves it
        lerpX = x;
        lerpY = y;
        lerpZ = z;
        lerpYRot = yRot;
        lerpXRot = xRot;
        lerpSteps = 3;
    }

    @Override
    public double lerpTargetX() { return lerpSteps > 0 ? lerpX : getX(); }

    @Override
    public double lerpTargetY() { return lerpSteps > 0 ? lerpY : getY(); }

    @Override
    public double lerpTargetZ() { return lerpSteps > 0 ? lerpZ : getZ(); }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        if (isInvulnerableTo(source) || isRemoved()) return false;
        if (level().isClientSide) return true;
        return Convoys.hurt((ServerLevel) level(), this, source, amount);
    }

    @Override
    public InteractionResult interact(Player player, InteractionHand hand) {
        if (level().isClientSide) return InteractionResult.SUCCESS;
        return Convoys.interact((ServerLevel) level(), this, player);
    }

    @Override
    public boolean isPickable() { return !isRemoved(); }

    @Override
    public boolean canBeCollidedWith() { return !ship() && solid(); }

    /** whether the hitboxes are solid to walk on and bump into (a ship's are its decks; her own centre box never is) */
    public boolean solid() { return ship() || stoppedHere() || wrecked() || (driven() && getControllingPassenger() == null); }

    @Override
    public boolean isPushable() { return false; }

    // ---- crew seats

    @Override
    protected boolean canAddPassenger(Entity passenger) {
        // a ship's people walk her decks; a landing craft's troops ride in her well
        return getPassengers().size() < (ship() && !beachCraft() ? 1 : size().seats().length);
    }

    @Override
    protected void positionRider(Entity passenger, MoveFunction move) {
        if (!hasPassenger(passenger)) return;
        float[][] seats = size().seats();
        int i = Math.min(getPassengers().indexOf(passenger), seats.length - 1);
        if (i < 0) return;
        float[] s = seats[i];
        double[] f = forward();
        // model x forward, z right: right of forward (fx, fz) is (-fz, fx)
        double x = getX() + f[0] * s[0] - f[1] * s[2], z = getZ() + f[1] * s[0] + f[0] * s[2];
        move.accept(passenger, x, getY() + s[1] - passenger.getVehicleAttachmentPoint(this).y, z);
        if (passenger instanceof Player) {                     // players look round freely; their body faces the bow
            if (passenger instanceof net.minecraft.world.entity.LivingEntity le) le.setYBodyRot(getYRot());
        } else {
            passenger.setYRot(getYRot());
            passenger.setYHeadRot(getYRot());
        }
    }

    @Override
    public Vec3 getDismountLocationForPassenger(net.minecraft.world.entity.LivingEntity passenger) {
        if (beachCraft() && beached()) {                       // down the ramp and up the beach
            double[] f = forward();
            int i = Math.floorMod(passenger.getId(), 12);             // (he has already left his seat): spread them out
            double ahead = size().length() / 2 + 2.5 + (i % 4), across = (i / 4 - 1) * 1.3;
            double x = getX() + f[0] * ahead - f[1] * across, z = getZ() + f[1] * ahead + f[0] * across;
            int y = level().getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, (int) Math.floor(x), (int) Math.floor(z));
            return new Vec3(x, y + 0.05, z);
        }
        if (ship()) {                                          // off the helm onto the deck beside it
            VehiclePart best = null;
            for (VehiclePart p : parts) if (best == null || p.distanceToSqr(passenger) < best.distanceToSqr(passenger)) best = p;
            AABB d = best.getBoundingBox();
            return new Vec3(d.getCenter().x, d.maxY + 0.05, d.getCenter().z);
        }
        double[] f = forward();
        float[][] seats = size().seats();
        int i = Math.min(getPassengers().indexOf(passenger), seats.length - 1);
        float side = i >= 0 && seats[i][2] > 0.05f ? 1 : -1;            // out on the side of the seat
        float along = i >= 0 ? seats[i][0] : 0;
        float w = (size().width() / 2 + 0.8f) * side;
        return new Vec3(getX() + f[0] * along - f[1] * w, getY() + 0.5, getZ() + f[1] * along + f[0] * w);
    }

    @Override
    public AABB getBoundingBoxForCulling() { return getBoundingBox().inflate(size().length() / 2 + 1); }

    @Override
    public boolean shouldRenderAtSqrDistance(double d) { return d < 256 * 256; }

    @Override
    public boolean shouldBeSaved() { return driven(); }      // shipments' vehicles are put back by Convoys

    @Override
    protected void readAdditionalSaveData(CompoundTag t) {
        setModel(t.getString("model"));
        setSkin(t.getString("skin"));
        setDriven(t.getBoolean("driven"));
        if (t.hasUUID("freight")) link(t.getUUID("freight"), t.getInt("unit"));
        if (t.hasUUID("towedBy")) towedBy = t.getUUID("towedBy");
        if (t.contains("charge")) charge = t.getInt("charge");
        entityData.set(MODULES, t.getInt("modules"));             // knocked-out modules stay out across a reload
        entityData.set(WRECK_AT, t.getLong("wreckedAt"));
        entityData.set(WRECK, t.getBoolean("wrecked"));           // a driven vehicle is saved itself: its wreck must stay a wreck
        long[] left = t.getLongArray("repairLeft");
        long now = level().getGameTime();
        for (int i = 0; i < Math.min(left.length, repairAt.length); i++) repairAt[i] = now + left[i];
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag t) {
        t.putString("model", model());
        if (!skin().isEmpty()) t.putString("skin", skin());
        t.putBoolean("driven", driven());
        if (freight != null) {
            t.putUUID("freight", freight);
            t.putInt("unit", unit);
        }
        if (towedBy != null) t.putUUID("towedBy", towedBy);
        if (charge != Integer.MIN_VALUE) t.putInt("charge", charge);
        t.putInt("modules", entityData.get(MODULES));
        t.putLong("wreckedAt", entityData.get(WRECK_AT));
        t.putBoolean("wrecked", wrecked());
        long now = level().getGameTime();
        long[] left = new long[repairAt.length];
        for (int i = 0; i < left.length; i++) left[i] = Math.max(0, repairAt[i] - now);
        t.putLongArray("repairLeft", left);
    }
}
