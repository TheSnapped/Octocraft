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
    public static final int PARTS = 8;
    private static final EntityDataAccessor<String> MODEL = SynchedEntityData.defineId(VehicleEntity.class, EntityDataSerializers.STRING);
    private static final EntityDataAccessor<Boolean> WRECK = SynchedEntityData.defineId(VehicleEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Boolean> STOPPED = SynchedEntityData.defineId(VehicleEntity.class, EntityDataSerializers.BOOLEAN);
    /** a road vehicle a player drives (free driving, saved with the world) */
    private static final EntityDataAccessor<Boolean> DRIVEN = SynchedEntityData.defineId(VehicleEntity.class, EntityDataSerializers.BOOLEAN);
    /** sideways lean (degrees, + = the right-hand side higher) */
    private static final EntityDataAccessor<Float> ROLL = SynchedEntityData.defineId(VehicleEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<String> FREIGHT = SynchedEntityData.defineId(VehicleEntity.class, EntityDataSerializers.STRING);

    private final VehiclePart[] parts = new VehiclePart[PARTS];
    /** the shipment and which of its vehicles / cars this is (server) */
    public UUID freight;
    public int unit;

    // client: smooth movement and animation
    private int lerpSteps;
    private double lerpX, lerpY, lerpZ, lerpYRot, lerpXRot;
    /** distance driven (client), for turning wheels and horses' legs */
    public double travel, travelO;
    /** the driver's keys (set on the driving client each tick) and the speed along the heading, blocks a tick */
    public boolean inUp, inDown, inLeft, inRight;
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
        b.define(WRECK, false);
        b.define(STOPPED, false);
        b.define(DRIVEN, false);
        b.define(FREIGHT, "");
        b.define(ROLL, 0f);
    }

    public String model() { return entityData.get(MODEL); }

    public void setModel(String model) {
        entityData.set(MODEL, model);
        resize();
    }

    public boolean wrecked() { return entityData.get(WRECK); }

    public void setWrecked(boolean w) { entityData.set(WRECK, w); }

    public boolean stoppedHere() { return entityData.get(STOPPED); }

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
        float len = size().length();
        double max = len < 70 ? 0.3 : 0.36, accel = len < 70 ? 0.002 : 0.0012;
        if (inUp) speed = Math.min(max, speed + accel);
        else if (inDown) speed = Math.max(-max * 0.3, speed - accel * (speed > 0 ? 1.6 : 0.8));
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
        double nx = getX() + f[0] * speed, nz = getZ() + f[1] * speed;
        double end = (len / 2 + 2) * Math.signum(speed);
        if (speed != 0 && Double.isNaN(waterAt(nx + f[0] * end, nz + f[1] * end))) {   // the bow (or stern) would ground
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
        boolean wagon = model().startsWith("horse_wagon");
        double max = wagon ? 0.2 : 0.55, accel = wagon ? 0.006 : 0.012;
        if (inUp) speed = Math.min(max, speed + accel);
        else if (inDown) speed = Math.max(-max * 0.3, speed - accel * (speed > 0 ? 2.5 : 1));
        else speed *= 0.97;
        if (Math.abs(speed) < 0.002 && !inUp && !inDown) speed = 0;
        float turn = (wagon ? 3.5f : 3f) * (float) Math.min(1, Math.abs(speed) / (max * 0.35)) * (speed < 0 ? -1 : 1);
        float dyaw = (inRight ? turn : 0) - (inLeft ? turn : 0);
        if (dyaw != 0) {
            setYRot(getYRot() + dyaw);
            if (getControllingPassenger() instanceof Player p) {   // the driver's view turns with the vehicle
                p.setYRot(p.getYRot() + dyaw);
                p.setYHeadRot(p.getYHeadRot() + dyaw);
            }
        }
        double[] f = forward();
        double vy = onGround() ? -0.04 : getDeltaMovement().y - 0.08;
        setDeltaMovement(f[0] * speed, Math.max(-1.5, vy), f[1] * speed);
        move(net.minecraft.world.entity.MoverType.SELF, getDeltaMovement());
        if (horizontalCollision) speed *= 0.3;
    }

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
        for (VehiclePart p : parts) p.resize(w, h);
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
            double off = ((i + 0.5) / PARTS - 0.5) * Math.max(0, L - Math.min(size().width(), 3.2f));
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
        if (driven() && isControlledByLocalInstance()) drive();
        else if (driven() && ship() && !level().isClientSide && getControllingPassenger() == null) {
            speed = 0;                                         // a ship lying idle floats where she is
            double y = waterAt(getX(), getZ());
            if (!Double.isNaN(y)) setPos(getX(), wrecked() ? y - 4 : y, getZ());
            setDeltaMovement(0, 0, 0);
        } else if (driven() && !level().isClientSide && getControllingPassenger() == null) {
            speed = 0;                                         // parked: settle on the ground
            setDeltaMovement(0, onGround() ? 0 : Math.max(-1.5, getDeltaMovement().y - 0.08), 0);
            move(net.minecraft.world.entity.MoverType.SELF, getDeltaMovement());
        }
        if (level().isClientSide) {
            if (lerpSteps > 0) {
                double t = 1.0 / lerpSteps;
                double x = getX() + (lerpX - getX()) * t, y = getY() + (lerpY - getY()) * t, z = getZ() + (lerpZ - getZ()) * t;
                setYRot(getYRot() + (float) (net.minecraft.util.Mth.wrapDegrees(lerpYRot - getYRot()) * t));
                setXRot(getXRot() + (float) ((lerpXRot - getXRot()) * t));
                lerpSteps--;
                setPos(x, y, z);
            }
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
        }
        placeParts();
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
        if (ch == null || random.nextInt(2) != 0) return;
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
    public boolean canBeCollidedWith() { return stoppedHere() || wrecked() || (driven() && getControllingPassenger() == null); }

    @Override
    public boolean isPushable() { return false; }

    // ---- crew seats

    @Override
    protected boolean canAddPassenger(Entity passenger) { return getPassengers().size() < size().seats().length; }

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
        passenger.setYRot(getYRot());
        passenger.setYHeadRot(getYRot());
    }

    @Override
    public Vec3 getDismountLocationForPassenger(net.minecraft.world.entity.LivingEntity passenger) {
        double[] f = forward();
        float w = size().width() / 2 + 0.8f;
        return new Vec3(getX() - f[1] * w, getY() + 0.5, getZ() + f[0] * w);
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
        setDriven(t.getBoolean("driven"));
        if (t.hasUUID("freight")) link(t.getUUID("freight"), t.getInt("unit"));
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag t) {
        t.putString("model", model());
        t.putBoolean("driven", driven());
        if (freight != null) {
            t.putUUID("freight", freight);
            t.putInt("unit", unit);
        }
    }
}
