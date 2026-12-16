package dev.octocraft.war;

import dev.octocraft.registry.ModSounds;
import dev.octocraft.world.Nation;
import dev.octocraft.world.OctoWorldData;
import dev.octocraft.world.Relation;
import dev.octocraft.world.WorldSnapshot;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import java.util.UUID;

/**
 * One man of a division unpacked near a player (see {@link Soldiers}): wears his army's uniform, carries its rifle,
 * sub-machine gun or machine gun, keeps his place in the division's formation, and fires real rounds at enemy
 * soldiers and at players of nations at war with his. Killing him is a real loss to his division. Soldiers aren't
 * saved: a division far from every player is packed again and fights by the field maths.
 */
public class SoldierEntity extends PathfinderMob {
    private static final EntityDataAccessor<String> CULTURE = SynchedEntityData.defineId(SoldierEntity.class, EntityDataSerializers.STRING);
    private static final EntityDataAccessor<Integer> SKIN = SynchedEntityData.defineId(SoldierEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<String> DIVISION = SynchedEntityData.defineId(SoldierEntity.class, EntityDataSerializers.STRING);
    private static final EntityDataAccessor<Integer> SLOT = SynchedEntityData.defineId(SoldierEntity.class, EntityDataSerializers.INT);
    /** his unit's id (war.UnitType) or "officer": the client picks his uniform by it (client.SoldierRenderer) */
    private static final EntityDataAccessor<String> DRESS = SynchedEntityData.defineId(SoldierEntity.class, EntityDataSerializers.STRING);

    /** he rides his own horse (client.SoldierRenderer draws it under him) */
    /** whose soldier he is, for his uniform (world.tech: which looks his nation knows) */
    private static final EntityDataAccessor<String> NATION = SynchedEntityData.defineId(SoldierEntity.class, EntityDataSerializers.STRING);
    private static final EntityDataAccessor<Boolean> MOUNTED = SynchedEntityData.defineId(SoldierEntity.class, EntityDataSerializers.BOOLEAN);
    /** what he is doing at a gun (DivisionVehicles.ACT_*) */
    private static final EntityDataAccessor<Integer> GUN_ACT = SynchedEntityData.defineId(SoldierEntity.class, EntityDataSerializers.INT);

    UUID division, nation;
    int slot;
    /** his arm of the service and his number in it (his place in its formation, or at its guns) */
    Drill.Arm arm = Drill.Arm.FOOT;
    int armIndex;
    /** his rifle, slung while he serves a gun */
    private ItemStack slung = ItemStack.EMPTY;

    public boolean mounted() { return entityData.get(MOUNTED); }

    /** the general this rider is (war.Commanders), or null for a soldier */
    UUID general;

    void asGeneral(UUID id) {
        general = id;
        entityData.set(DIVISION, "general:" + id);
        setDress("general");
        setMounted(true);
        getAttribute(Attributes.MAX_HEALTH).setBaseValue(60);
        setHealth(getMaxHealth());
        setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);                    // he leads; his staff do the shooting
    }

    public UUID general() { return general; }

    public void setMounted(boolean on) {
        entityData.set(MOUNTED, on);
        getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(on ? 0.42 : 0.3);
        getAttribute(Attributes.STEP_HEIGHT).setBaseValue(on ? 1.1 : 0.6);
        getAttribute(Attributes.MAX_HEALTH).setBaseValue(on ? 30 : 20);     // the horse takes some of it
        setHealth(getMaxHealth());
        refreshDimensions();
    }

    /** gunners work in among their pieces, limbers and teams: those don't stand in their way */
    @Override
    public boolean canCollideWith(net.minecraft.world.entity.Entity e) {
        return !(arm == Drill.Arm.GUNS && (e instanceof dev.octocraft.vehicle.VehicleEntity || e instanceof dev.octocraft.vehicle.VehiclePart)) && super.canCollideWith(e);
    }

    public int gunAct() { return entityData.get(GUN_ACT); }

    @Override
    public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
        super.onSyncedDataUpdated(key);
        if (MOUNTED.equals(key)) refreshDimensions();
    }

    @Override
    protected void playStepSound(net.minecraft.core.BlockPos pos, net.minecraft.world.level.block.state.BlockState state) {
        if (mounted() && !isPassenger())
            playSound(getDeltaMovement().horizontalDistanceSqr() > 0.03 ? net.minecraft.sounds.SoundEvents.HORSE_GALLOP
                    : net.minecraft.sounds.SoundEvents.HORSE_STEP, 0.3f, 0.9f + random.nextFloat() * 0.2f);
        else super.playStepSound(pos, state);
    }
    GunItem.Spec weapon = GunItem.Spec.RIFLE;
    public GunItem.Spec weapon() { return weapon; }
    private int rounds;
    private long nextShot, nextLook;
    private LivingEntity target;

    boolean aiming() { return target != null && target.isAlive(); }
    /** pinned down, 0..1: near misses and shell bursts put it up, it ebbs away (war.Tactics) */
    public float suppression;
    private Tactics.Post post;

    /** a round cracked past or a shell burst near: he flinches, less if he's been under fire before */
    public void suppress(double amount) {
        suppression = (float) Math.min(1, suppression + amount * (1.3 - xp()));
    }

    /** shooting at this (for the devtest and the crews: an order to engage) */
    public boolean holdFire;

    public SoldierEntity(EntityType<? extends PathfinderMob> type, Level level) {
        super(type, level);
        setPersistenceRequired();
        if (getNavigation() instanceof net.minecraft.world.entity.ai.navigation.GroundPathNavigation g) {
            g.setCanOpenDoors(true);                              // in and out of houses
            g.setCanPassDoors(true);
        }
    }

    public static AttributeSupplier.Builder attributes() {
        return Mob.createMobAttributes().add(Attributes.MAX_HEALTH, 20).add(Attributes.MOVEMENT_SPEED, 0.3).add(Attributes.FOLLOW_RANGE, 96);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder b) {
        super.defineSynchedData(b);
        b.define(CULTURE, "german");
        b.define(SKIN, 0);
        b.define(DIVISION, "");
        b.define(SLOT, 0);
        b.define(DRESS, "");
        b.define(NATION, "");
        b.define(MOUNTED, false);
        b.define(GUN_ACT, 0);
    }

    public void setup(UUID division, UUID nation, int slot, String culture, GunItem.Spec wanted, ItemStack held) {
        this.division = division;
        this.nation = nation;
        entityData.set(NATION, nation == null ? "" : nation.toString());
        this.slot = slot;
        ItemStack gun = wanted == GunItem.Spec.RIFLE && !GunItem.rifled(getServer(), nation) ? new ItemStack(dev.octocraft.registry.ModItems.MUSKET.get()) : held;
        GunItem.Spec weapon = GunItem.issue(getServer(), nation, wanted, gun);
        this.weapon = weapon;
        this.rounds = weapon.magazine;
        entityData.set(CULTURE, culture);
        entityData.set(DIVISION, division == null ? "" : division.toString());
        entityData.set(SLOT, slot);
        entityData.set(SKIN, Math.floorMod(slot * 7 + java.util.Objects.hashCode(division), 3));
        CustomData.update(DataComponents.CUSTOM_DATA, gun, t -> t.putString("culture", culture));
        setItemSlot(EquipmentSlot.MAINHAND, gun);
        setDropChance(EquipmentSlot.MAINHAND, 0);
    }

    /** hands him another gun; nothing if it is the one he has */
    void reissue(GunItem.Spec wanted) {
        if (wanted == weapon || weapon.melee() || weapon == GunItem.Spec.BOW) return;
        ItemStack gun = new ItemStack(switch (wanted) {
            case MUSKET -> dev.octocraft.registry.ModItems.MUSKET.get();
            case MAGAZINE -> dev.octocraft.registry.ModItems.MAGAZINE_RIFLE.get();
            default -> dev.octocraft.registry.ModItems.RIFLE.get();
        });
        weapon = GunItem.issue(getServer(), nation, wanted, gun);
        rounds = weapon.magazine;
        String culture = entityData.get(CULTURE);
        CustomData.update(DataComponents.CUSTOM_DATA, gun, t -> t.putString("culture", culture));
        setItemSlot(EquipmentSlot.MAINHAND, gun);
        setDropChance(EquipmentSlot.MAINHAND, 0);
    }

    /** a city-defence garrison man (vehicle.Garrisons): his post's key, where it is and which way it faces */
    String garrison;
    private double gx, gy, gz;
    private float gface;

    public void garrison(UUID nation, String key, Vec3 at, float face, String culture, GunItem.Spec wanted, ItemStack held) {
        this.nation = nation;
        entityData.set(NATION, nation == null ? "" : nation.toString());
        this.garrison = key;
        this.gx = at.x;
        this.gy = at.y;
        this.gz = at.z;
        this.gface = face;
        this.slot = Math.floorMod(key.hashCode(), 32);
        ItemStack gun = wanted == GunItem.Spec.RIFLE && !GunItem.rifled(getServer(), nation) ? new ItemStack(dev.octocraft.registry.ModItems.MUSKET.get()) : held;
        GunItem.Spec weapon = GunItem.issue(getServer(), nation, wanted, gun);
        this.weapon = weapon;
        this.rounds = weapon.magazine;
        entityData.set(CULTURE, culture);
        entityData.set(DIVISION, "garrison");
        entityData.set(SLOT, slot);
        entityData.set(SKIN, Math.floorMod(key.hashCode(), 3));
        CustomData.update(DataComponents.CUSTOM_DATA, gun, t -> t.putString("culture", culture));
        setItemSlot(EquipmentSlot.MAINHAND, gun);
        setDropChance(EquipmentSlot.MAINHAND, 0);
    }

    /** a garrison's steadiness: drilled militia, or trained men where the town has barracks (set by Garrisons) */
    public double garrisonXp = 0.2;

    public boolean garrisoned() { return garrison != null; }

    /** his garrison post key (null for a division man) */
    public String garrisonKey() { return garrison; }

    /** how steady the men are: a division's experience; town garrisons are drilled militia */
    private double xp() {
        if (garrison != null) return garrisonXp;
        Division d = division == null ? null : Soldiers.division(level().getServer(), division);
        return d == null ? 0.2 : d.xp;
    }

    /**
     * a garrison man at his post: he stays at his loophole, fire step or gun, watches his front, and fires at any
     * enemy in reach; under heavy fire he ducks below the parapet
     */
    /** his post moves with the deck he stands on (vehicle.FleetShips) */
    public void post(Vec3 at, float face) {
        gx = at.x; gy = at.y; gz = at.z; gface = face;
        if (position().distanceToSqr(at) > 0.0025) setPos(at.x, at.y, at.z);
        setDeltaMovement(0, 0, 0);
        fallDistance = 0;
    }

    private void standTo(ServerLevel level, long now) {
        suppression = Math.max(0, suppression - 0.0025f);
        double dist = Math.hypot(gx - getX(), gz - getZ());
        if (weapon.melee() && target != null && dist < LEASH) {
            // a spearman doesn't hold a loophole: he runs at the enemy near his village and thrusts
            if (now % 5 == slot % 5) getNavigation().moveTo(target, 1.25);
            getLookControl().setLookAt(target, 60, 60);
            if (now >= nextShot) fire(level, now);
            if (now >= nextLook) {
                nextLook = now + 18 + random.nextInt(12);
                target = holdFire ? null : findTarget(level, null);
            }
            if (target != null && (!target.isAlive() || target.distanceTo(this) > reach() * 1.2)) target = null;
            return;
        }
        if (dist > (weapon.melee() ? LEASH + 8 : 16)) teleportTo(gx, gy, gz);
        else if (dist > 0.7 && now % 10 == slot % 10) getNavigation().moveTo(gx, gy, gz, 1.0);
        else if (dist <= 0.7) {
            getNavigation().stop();
            if (target == null) {
                float face = gface + (float) Math.sin((now + slot * 37) * 0.015) * 30;   // watching his arc
                setYRot(face);
                yHeadRot = face;
            }
        }
        if (now >= nextLook) {
            nextLook = now + 18 + random.nextInt(12);
            target = holdFire ? null : findTarget(level, null);
        }
        if (target != null && (!target.isAlive() || target.distanceTo(this) > reach() * 1.2)) target = null;
        boolean down = suppression > 0.6;
        if (down != isShiftKeyDown()) {
            setShiftKeyDown(down);
            setPose(down ? net.minecraft.world.entity.Pose.CROUCHING : net.minecraft.world.entity.Pose.STANDING);
        }
        if (target != null) {
            getLookControl().setLookAt(target, 60, 60);
            if (!down && now >= nextShot && hasLineOfSight(target)) fire(level, now);
        }
    }

    /** an enemy this near and the men fix bayonets; this long without one and they put them away (ticks) */
    private static final double FIX_AT = 14;
    private static final int UNFIX_AFTER = 200;
    private long wanted;

    /** on foot he fixes his bayonet for a charge, in square, or when an enemy comes close; it comes off when they are gone */
    private void bayonet() {
        ItemStack gun = getMainHandItem();
        if (!(gun.getItem() instanceof GunItem g) || g.bayonetKind(gun) == null) return;
        long now = level().getGameTime();
        Division d = garrison != null || division == null ? null : Soldiers.division(level().getServer(), division);
        boolean want = !mounted() && (target != null && target.isAlive() && distanceToSqr(target) < FIX_AT * FIX_AT
                || d != null && (d.order.type == Order.Type.CHARGE || d.foot == Drill.Form.SQUARE));
        if (want) wanted = now;
        boolean on = GunItem.bayonet(gun);
        if (want == on || on && now - wanted < UNFIX_AFTER && !mounted()) return;
        ItemStack next = gun.copy();                                   // a fresh stack, so those watching are told
        GunItem.setBayonet(next, want);
        setItemSlot(EquipmentSlot.MAINHAND, next);
        if (want) {
            nextShot = Math.max(nextShot, now + 12);
            level().playSound(null, getX(), getEyeY(), getZ(), ModSounds.BOLT.get(), SoundSource.HOSTILE, 0.5f, 1.35f);
        }
    }

    public String culture() { return entityData.get(CULTURE); }

    /** the uniform he wears: his unit's id, "officer", or "" for his army's line infantry */
    public String dress() { return entityData.get(DRESS); }

    public void setDress(String dress) { entityData.set(DRESS, dress == null ? "" : dress); }

    /** client and server: the division (as text) and the man's number in it (squad = slot / 8) */
    public String divisionTag() { return entityData.get(DIVISION); }

    public int slotTag() { return entityData.get(SLOT); }

    public int skin() { return entityData.get(SKIN); }

    private double[] cover, coverFor;
    private long coverUntil;

    public UUID division() { return division; }

    public UUID nation() { return nation; }

    private String nationText = "";
    private UUID nationId;

    /** his nation, known on both sides */
    public UUID nationId() {
        String t = entityData.get(NATION);
        if (!t.equals(nationText)) {
            nationText = t;
            nationId = t.isEmpty() ? null : UUID.fromString(t);
        }
        return nationId;
    }

    @Override
    protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));
        goalSelector.addGoal(1, new net.minecraft.world.entity.ai.goal.OpenDoorGoal(this, true));
    }

    @Override
    public boolean shouldBeSaved() { return false; }

    @Override
    public boolean removeWhenFarAway(double d) { return false; }

    @Override
    public void tick() {
        super.tick();
        if (level().isClientSide) return;
        if (tickCount % 10 == slot % 10) bayonet();
        if (garrison != null) { standTo((ServerLevel) level(), level().getGameTime()); return; }
        if (division == null) return;
        ServerLevel level = (ServerLevel) level();
        long now = level.getGameTime();
        if (general != null) { Commanders.ride(level, this, now); return; }
        Division d = Soldiers.division(level.getServer(), division);
        if (d != null && slot == 0) music(level, d, level.getGameTime());
        if (d == null) { discard(); return; }
        if (embus(level, d, now)) return;
        if (arm == Drill.Arm.GUNS && serve(level, d, now)) return;
        suppression = Math.max(0, suppression - 0.0025f);         // about 20 s to shake off being pinned
        double xp = d.xp;
        if (ride(level, d, now)) return;
        // where my NCO wants me (the chain of command, war.Tactics); the plain formation before there's a plan
        if (now % 10 == slot % 10) {
            post = Tactics.post(d, this);
            double[] place = post != null ? new double[] {post.x(), post.z()} : Soldiers.placeOf(d, slot, Soldiers.count(division));
            if (d.status != Division.Status.MOVING && d.status != Division.Status.RETREATING) place = Soldiers.dry(level, place);
            boolean wantsCover = !mounted() && (post == null || post.cover() || target != null && post.act() != Tactics.Act.ASSAULT && post.act() != Tactics.Act.BOUND);
            // a position behind cover near my place while there's someone to shoot; given up when the line moves on
            // (a window is kept while his place stays within reach of it: houses don't move with the line)
            double drift = window != null ? WINDOW_SEARCH : 4;
            if (cover != null && (Math.hypot(place[0] - coverFor[0], place[1] - coverFor[1]) > drift || !wantsCover
                    || target == null && now > coverUntil && window == null)) cover = null;
            if (cover == null && wantsCover && (target != null || post != null && post.act() == Tactics.Act.FIRE)) {
                Vec3 threat = target != null ? target.position() : Tactics.enemyNear(division);
                if (threat != null) {
                    // holding ground with houses about: a window upstairs or down beats a wall in the open
                    boolean holding = post == null || post.act() == Tactics.Act.HOLD || post.act() == Tactics.Act.FIRE;
                    if (holding && now >= windowRetry) {
                        windowRetry = now + 60;
                        cover = findWindow(level, place, threat, (int) Math.round(WINDOW_SEARCH * (0.6 + 0.6 * xp)));
                    }
                    if (cover == null) cover = findCover(level, place, threat, (int) Math.round(COVER_SEARCH * (0.6 + 0.8 * xp)));
                    coverFor = place;
                    coverUntil = now + 200;
                }
            }
            if (cover == null) window = null;
            double[] at = cover != null ? cover : place;
            double atY = at.length > 2 ? at[2] : getY();
            double dx = at[0] - getX(), dz = at[1] - getZ(), dist = Math.hypot(dx, dz);
            // pinned: he stays down where he is, unless it's the assault (and green men freeze even then)
            boolean pinned = suppression > 0.45 + 0.35 * xp && (post == null || post.act() != Tactics.Act.ASSAULT || xp < 0.3);
            double speed = post != null ? post.speed() : target != null ? 0.9 : 1.0;
            if (dist > 12 && (post == null || post.act() == Tactics.Act.MOVE || post.act() == Tactics.Act.REST)) speed = Math.max(speed, 1.3);
            // behind the others with nobody to shoot at: ten seconds to close up, then he is put back among them
            if (dist <= 12 || target != null || d.status == Division.Status.ATTACKING || d.status == Division.Status.DEFENDING || d.status == Division.Status.FIRING || lateSince > now) lateSince = now;
            if (dist > CATCH_UP || now - lateSince > 200) {
                lateSince = now;
                int y = Soldiers.standY(level, (int) Math.floor(at[0]), (int) Math.floor(at[1]));
                if (at.length > 2) { cover = null; window = null; }  // not into a house out of sight: back to the line
                teleportTo(at[0], y, at[1]);
            } else if (pinned) {
                getNavigation().stop();
            } else if (dist > (window != null ? 0.6 : 1.8) || window != null && Math.abs(atY - getY()) > 1.2) {
                // no way in (a locked house, no stairs): give the window up
                if (!getNavigation().moveTo(at[0], atY, at[1], speed) && window != null) { cover = null; window = null; }
            } else if (window != null) {
                getNavigation().stop();
                setPos(at[0], getY(), at[1]);                              // right up at the sill
                knockOut(level);
                Vec3 threat = target != null ? target.position() : Tactics.enemyNear(division);
                if (target == null && threat != null) {
                    float face = Field.yaw(threat.x - getX(), threat.z - getZ());
                    setYRot(face);
                    yHeadRot = face;
                }
            } else if (target == null) {
                getNavigation().stop();
                float face = post != null ? post.face() : d.facing;
                Vec3 threat = Tactics.enemyNear(division);
                if (threat != null) face = Field.yaw(threat.x - getX(), threat.z - getZ());
                // keeping watch: a slow look round his arc now and then
                face += (float) Math.sin((now + slot * 37) * 0.02) * (threat != null ? 10 : 35);
                setYRot(face);
                yHeadRot = face;
            }
        }
        // find someone to shoot (veterans pick targets up sooner)
        if (now >= nextLook) {
            nextLook = now + 12 + (long) ((1 - xp) * 20) + random.nextInt(10);
            target = holdFire || d.roe(slot / Soldiers.SQUAD) == Doctrine.Roe.HOLD_FIRE ? null : findTarget(level, d);
            if (target != null) {
                Tactics.report(division, target, now);
                coverUntil = now + 200;
            }
        }
        if (target != null && (!target.isAlive() || target.distanceTo(this) > reach() * 1.2)) target = null;
        // down on one knee when firing from a position or pinned; up and running when moving
        boolean moving = getNavigation().isInProgress();
        // at a window he stands to see over the sill (and ducks below it when the fire gets heavy)
        boolean kneel = window != null && !moving ? suppression > 0.6
                : (target != null || suppression > 0.3 || post != null && post.act() == Tactics.Act.FIRE) && !moving;
        if (mounted()) kneel = false;
        // pinned in the open with nothing to get behind: flat on the ground, a much smaller target
        boolean prone = kneel && cover == null && window == null && suppression > 0.65 && !isInWater();
        var want = prone ? net.minecraft.world.entity.Pose.SWIMMING : kneel ? net.minecraft.world.entity.Pose.CROUCHING
                : net.minecraft.world.entity.Pose.STANDING;
        if (kneel != isShiftKeyDown() || getPose() != want) {
            setShiftKeyDown(kneel);
            setPose(want);
        }
        if (target != null) {
            getLookControl().setLookAt(target, 60, 60);
            // on a rush men don't stop to shoot unless the enemy is close; pinned men fire less
            boolean mayFire = post == null || post.fire() || target.distanceTo(this) < 14;
            if (suppression > 0.7 && random.nextFloat() < 0.6f) mayFire = false;
            if (mayFire && now >= nextShot && hasLineOfSight(target)) fire(level, now);
        }
        grenade(level, d, now);                                   // (none before 1915: the bayonet does the close work, in fire())
        if (now % 10 == (slot + 5) % 10) duck(level);
        if (now % 4 == slot % 4) doors(level);
    }

    /** keeping pace by hand until then he finds his own way round something (a wall, a ditch) */
    private long detourUntil;
    private int baulked;
    /** speed (blocks a second) of a mob with speed attribute x modifier s: 43.2 s squared (its own friction and thrust) */
    private static double modifierFor(double blocksPerSecond, double attribute) {
        return Math.sqrt(Math.max(0, blocksPerSecond) / 43.2) / attribute;
    }

    /**
     * a charge, or horse on the move: he keeps his place in the moving line without a break. The line's place is
     * worked out once a second; between the steps he rides on at the line's own pace, a little faster when behind and
     * slower when ahead, so nobody runs, stops and runs again. Within reach of the enemy a charging man picks his own
     * and goes for him. False: he finds his way as usual (an obstacle, no movement to keep up with).
     */
    private boolean ride(ServerLevel level, Division d, long now) {
        boolean charge = d.order.type == Order.Type.CHARGE && !d.routing;
        double pace = Math.hypot(d.vx, d.vz);
        if (now < detourUntil && pace >= 0.5 && getNavigation().isInProgress() && !horizontalCollision) return true;   // on his way round
        if (isPassenger() || isInWater() || now < detourUntil || !charge && (!mounted() || pace < 0.5)) { steer(false); return false; }
        if (charge && now >= nextLook) {
            nextLook = now + 8 + random.nextInt(6);
            target = findTarget(level, d);
            if (target != null) Tactics.report(division, target, now);
        }
        if (target != null && (!target.isAlive() || target.distanceTo(this) > reach() * 1.2)) target = null;
        double x, z, want;
        double foe = charge && target != null ? distanceTo(target) : 999;
        boolean home = foe < (d.chargeAt > 0 ? 30 : 14);
        if (home) {                                                         // in among them: each at his own man
            x = target.getX();
            z = target.getZ();
            want = foe < 2 ? 0.5 : mounted() ? Math.min(Field.HORSE_GALLOP, 4 + foe * 0.8) : Field.FOOT_RUSH;
        } else {
            if (pace < 0.5) { steer(false); return false; }
            double[] p = Drill.place(d, arm, armIndex, Math.max(1, Soldiers.armCount(d.id, arm)), Soldiers.armCount(d.id, Drill.Arm.FOOT));
            // the line glides: it was at p - v when the second began and reaches p as it ends
            double f = Math.min(1.5, (now - d.steppedAt) / 20.0) - 1;
            double px = p[0] + d.vx * f, pz = p[1] + d.vz * f, ux = d.vx / pace, uz = d.vz / pace;
            double ex = px - getX(), ez = pz - getZ(), behind = ex * ux + ez * uz, err = Math.hypot(ex, ez);
            if (err > CATCH_UP) { steer(false); return false; }                   // fell far behind: the ordinary way catches him up
            want = Math.max(0.5, Math.min(pace * 1.6 + 2, pace + behind * 0.9));
            x = px + ux * Math.max(3, pace);                              // aims a second ahead of his place
            z = pz + uz * Math.max(3, pace);
        }
        // the ground ahead: no cliff, no deep water; held up by a wall he goes round it
        double dx = x - getX(), dz = z - getZ(), l = Math.max(1e-6, Math.hypot(dx, dz));
        double look = Math.min(l, mounted() ? 2.5 : 1.5);
        int ax = (int) Math.floor(getX() + dx / l * look), az = (int) Math.floor(getZ() + dz / l * look);
        int drop = level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, ax, az) - blockPosition().getY();
        boolean water = !level.getFluidState(new net.minecraft.core.BlockPos(ax, blockPosition().getY() + drop - 1, az)).isEmpty();
        baulked = horizontalCollision && getDeltaMovement().horizontalDistanceSqr() < 0.004 ? baulked + 1 : 0;
        if (water || drop < -4 || baulked > 4) {
            baulked = 0;
            detourUntil = now + 30;
            steer(false);
            for (double ahead : new double[] {6, 11})                      // a way round to the far side of it
                if (getNavigation().moveTo(getX() + dx / l * ahead, getY(), getZ() + dz / l * ahead, mounted() ? 1.1 : 1.3)
                        && getNavigation().getPath() != null && getNavigation().getPath().canReach()) return true;
            return false;
        }
        steer(true);
        cover = null;
        window = null;
        getNavigation().stop();
        if (isShiftKeyDown()) setShiftKeyDown(false);
        if (getPose() != net.minecraft.world.entity.Pose.STANDING) setPose(net.minecraft.world.entity.Pose.STANDING);
        getMoveControl().setWantedPosition(x, getY(), z, modifierFor(want, getAttributeValue(Attributes.MOVEMENT_SPEED)));
        if (target != null && foe < 4.5) getLookControl().setLookAt(target, 60, 60);
        if (target != null && now >= nextShot && foe < 3.6) fire(level, now);   // the sabre or the bayonet, no halting to shoot
        return true;
    }

    private boolean steered;

    /** riding free he takes a one-block bank in his stride, man or horse */
    private void steer(boolean on) {
        if (on == steered) return;
        steered = on;
        if (!mounted()) getAttribute(Attributes.STEP_HEIGHT).setBaseValue(on ? 1.1 : 0.6);
    }

    /**
     * a gunner at his piece: he goes to his place in its crew and keeps it as the gun is moved, his rifle slung, and
     * works it (the battery fires it, DivisionVehicles). False when he has no gun, or the enemy is upon them: then he
     * fights like the rest.
     */
    private boolean serve(ServerLevel level, Division d, long now) {
        DivisionVehicles.CrewPost p = DivisionVehicles.crewPost(d.id, armIndex);
        if (p != null && now >= nextLook) {
            nextLook = now + 20 + random.nextInt(10);
            target = holdFire ? null : findTarget(level, d);
        }
        if (p == null || target != null && target.isAlive() && target.distanceTo(this) < GUN_DEFENCE) {
            if (!slung.isEmpty()) { setItemSlot(EquipmentSlot.MAINHAND, slung); slung = ItemStack.EMPTY; }
            entityData.set(GUN_ACT, 0);
            return false;
        }
        target = null;
        cover = null;
        window = null;
        suppression = Math.max(0, suppression - 0.0025f);
        if (slung.isEmpty() && !getMainHandItem().isEmpty()) { slung = getMainHandItem(); setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY); }
        double dx = p.x() - getX(), dz = p.z() - getZ(), dist = Math.hypot(dx, dz);
        if (dist > 48) {
            teleportTo(p.x(), Soldiers.standY(level, (int) Math.floor(p.x()), (int) Math.floor(p.z())), p.z());
        } else if (dist > 1.5) {
            if (now % 5 == slot % 5) getNavigation().moveTo(p.x(), getY(), p.z(), dist > 8 ? 1.35 : 1.0);
        } else {
            getNavigation().stop();
            if (dist > 0.25) getMoveControl().setWantedPosition(p.x(), getY(), p.z(), 0.7);
            setYRot(p.face());
            yHeadRot = yBodyRot = p.face();
            setXRot(0);
        }
        int act = dist <= 1.5 ? p.act() : 0;
        if (gunAct() != act) entityData.set(GUN_ACT, act);
        boolean kneel = act == DivisionVehicles.ACT_LAY;                     // the gunner down at the trail, laying her
        if (kneel != isShiftKeyDown() || getPose() == net.minecraft.world.entity.Pose.SWIMMING) {
            setShiftKeyDown(kneel);
            setPose(kneel ? net.minecraft.world.entity.Pose.CROUCHING : net.minecraft.world.entity.Pose.STANDING);
        }
        return true;
    }

    /** blocks: an enemy this near the guns and their crews take up their rifles */
    public static double GUN_DEFENCE = 12;

    // ---------------------------------------------------------------- grenades

    private long nextGrenade;

    /**
     * a rifleman or sub-machine gunner within throwing range of an enemy he can't get at with his rifle (behind a
     * wall, down in a trench, inside a house) or on the final rush lobs a grenade at him, from the division's stock,
     * now and then; never onto his own men
     */
    private void grenade(ServerLevel level, Division d, long now) {
        if (nextGrenade == 0) { nextGrenade = now + 60 + random.nextInt(300); return; }   // not all at once
        if (now < nextGrenade || d.grenades <= 0 || target == null || isPassenger() || holdFire) return;
        if (weapon != GunItem.Spec.RIFLE && weapon != GunItem.Spec.MAGAZINE) return;
        double dist = distanceTo(target);
        if (dist < 7 || dist > GRENADE_RANGE) return;
        boolean hidden = !hasLineOfSight(target) || target.getY() < level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.OCEAN_FLOOR, target.getBlockX() + 2, target.getBlockZ() + 2) - 0.4 || target.isShiftKeyDown()
                || !level.canSeeSky(target.blockPosition().above());
        boolean assault = post != null && post.act() == Tactics.Act.ASSAULT;
        if (!hidden && !assault) return;
        nextGrenade = now + 300 + random.nextInt(300);
        double miss = (1.3 - d.xp) * 2;
        Vec3 at = target.position().add((random.nextDouble() - 0.5) * miss, 0, (random.nextDouble() - 0.5) * miss);
        if (!level.getEntitiesOfClass(SoldierEntity.class, new net.minecraft.world.phys.AABB(at, at).inflate(5),
                x -> x != this && nation != null && nation.equals(x.nation)).isEmpty()) return;    // our own men there
        GrenadeEntity g = new GrenadeEntity(level, this);
        g.setPos(getX(), getEyeY() - 0.1, getZ());
        ItemStack nade = new ItemStack(dev.octocraft.registry.ModItems.HAND_GRENADE.get());
        net.minecraft.world.item.component.CustomData.update(net.minecraft.core.component.DataComponents.CUSTOM_DATA, nade,
                t -> t.putString("culture", culture()));                       // drawn as his army's grenade
        g.setItem(nade);
        g.lob(g.position(), at);
        level.addFreshEntity(g);
        d.grenades--;
        thrown++;
        swing(net.minecraft.world.InteractionHand.MAIN_HAND);
        level.playSound(null, getX(), getY(), getZ(), net.minecraft.sounds.SoundEvents.SNOWBALL_THROW, SoundSource.HOSTILE, 0.6f, 0.6f);
    }

    /** blocks a man throws a grenade (and no nearer than 7) */
    public static double GRENADE_RANGE = 28;

    /** a live grenade near him: he gets away from it (or flat, if there's no time) */
    private void duck(ServerLevel level) {
        for (GrenadeEntity g : level.getEntitiesOfClass(GrenadeEntity.class, getBoundingBox().inflate(5))) {
            if (g.getOwner() == this) continue;
            Vec3 away = position().subtract(g.position()).multiply(1, 0, 1);
            if (away.lengthSqr() < 1e-4) away = new Vec3(random.nextDouble() - 0.5, 0, random.nextDouble() - 0.5);
            Vec3 to = position().add(away.normalize().scale(6));
            getNavigation().moveTo(to.x, getY(), to.z, 1.5);
            suppression = Math.min(1, suppression + 0.2f);
            cover = null;
            window = null;
            return;
        }
    }

    /** a closed wooden door on the next steps of his way: he opens it (and leaves it open behind him) */
    private void doors(ServerLevel level) {
        var path = getNavigation().getPath();
        if (path == null || path.isDone()) return;
        for (int i = path.getNextNodeIndex(); i < Math.min(path.getNodeCount(), path.getNextNodeIndex() + 2); i++) {
            net.minecraft.core.BlockPos bp = path.getNode(i).asBlockPos();
            for (net.minecraft.core.BlockPos q : new net.minecraft.core.BlockPos[] {bp, bp.above()}) {
                var st = level.getBlockState(q);
                if (st.getBlock() instanceof net.minecraft.world.level.block.DoorBlock door && door.type().canOpenByHand()
                        && !st.getValue(net.minecraft.world.level.block.DoorBlock.OPEN) && distanceToSqr(Vec3.atCenterOf(q)) < 6.25) {
                    door.setOpen(this, level, st, q, true);
                    return;
                }
            }
        }
    }

    // ---------------------------------------------------------------- windows

    /** blocks a man looks round for a window to fire from when holding ground */
    public static int WINDOW_SEARCH = 9;
    private net.minecraft.core.BlockPos window;

    /** devtest: where he is, where he is going and why */
    public String debug() {
        var path = getNavigation().getPath();
        return String.format("%.1f,%.1f,%.1f cover %s window %s path %s sup %.2f", getX(), getY(), getZ(),
                cover == null ? "-" : String.format("%.1f,%.1f%s", cover[0], cover[1], cover.length > 2 ? "," + (int) cover[2] : ""),
                window == null ? "-" : window.toShortString(), path == null ? "none" : (path.isDone() ? "done" : path.canReach() ? "ok" : "partial")
                        + "->" + (path.getTarget() == null ? "" : path.getTarget().toShortString()), suppression);
    }

    /** at a window he has chosen (devtest) */
    public boolean atWindow() { return window != null; }

    /** grenades this man has thrown (devtest) */
    public int thrown;
    private long windowRetry;

    private static boolean solid(ServerLevel level, net.minecraft.core.BlockPos p) {
        return !level.getBlockState(p).getCollisionShape(level, p).isEmpty();
    }

    private static boolean glass(net.minecraft.world.level.block.state.BlockState s) {
        return s.is(net.neoforged.neoforge.common.Tags.Blocks.GLASS_BLOCKS) || s.is(net.neoforged.neoforge.common.Tags.Blocks.GLASS_PANES);
    }

    /**
     * a place indoors (a roof over it) within {@code search} of his place, on any floor near his own level, where he
     * stands at a window facing the enemy: the wall in front of him to the sill, and above it glass or an opening he
     * can see the enemy through. Returns {x, z, y} (and remembers the window), or null.
     */
    private double[] findWindow(ServerLevel level, double[] place, Vec3 enemy, int search) {
        int baseY = (int) Math.floor(getY());
        double[] best = null;
        net.minecraft.core.BlockPos bestWin = null;
        double bd = Double.MAX_VALUE;
        for (int ox = -search; ox <= search; ox++)
            for (int oz = -search; oz <= search; oz++) {
                double dd = ox * ox + oz * oz;
                if (dd > search * search || dd >= bd) continue;
                int x = (int) Math.floor(place[0]) + ox, z = (int) Math.floor(place[1]) + oz;
                double ex = enemy.x - (x + 0.5), ez = enemy.z - (z + 0.5);
                if (ex * ex + ez * ez < 36) continue;
                net.minecraft.core.Direction toward = Math.abs(ex) > Math.abs(ez) ? (ex > 0 ? net.minecraft.core.Direction.EAST : net.minecraft.core.Direction.WEST)
                        : (ez > 0 ? net.minecraft.core.Direction.SOUTH : net.minecraft.core.Direction.NORTH);
                for (int y = baseY - 8; y <= baseY + 9; y++) {
                    double score = dd + Math.abs(y - baseY) * 3;
                    if (score >= bd) continue;
                    net.minecraft.core.BlockPos feet = new net.minecraft.core.BlockPos(x, y, z);
                    if (!solid(level, feet.below()) || solid(level, feet) || solid(level, feet.above())) continue;
                    if (level.canSeeSky(feet.above())) continue;                         // out of doors
                    net.minecraft.core.BlockPos sill = feet.relative(toward), win = sill.above();
                    if (!solid(level, sill)) continue;                                   // nothing to lean on
                    var ws = level.getBlockState(win);
                    if (!glass(ws) && solid(level, win)) continue;                       // a wall, not a window
                    if (!solid(level, win.above()) && !glass(level.getBlockState(win.above()))) continue;   // a low wall in the open, not a window
                    // he can see out toward the enemy from there
                    Vec3 eye = new Vec3(x + 0.5, y + 1.55, z + 0.5), out = Vec3.atCenterOf(win).add(Vec3.atLowerCornerOf(toward.getNormal()).scale(0.6));
                    var hit = level.clip(new net.minecraft.world.level.ClipContext(out, enemy.add(0, 1.2, 0),
                            net.minecraft.world.level.ClipContext.Block.COLLIDER, net.minecraft.world.level.ClipContext.Fluid.NONE, this));
                    if (hit.getType() != net.minecraft.world.phys.HitResult.Type.MISS && hit.getLocation().distanceTo(out) < 8) continue;
                    bd = score;
                    // stand a little back from the sill, square in front of the window
                    best = new double[] {x + 0.5 + toward.getStepX() * 0.2, z + 0.5 + toward.getStepZ() * 0.2, y};
                    bestWin = win;
                }
            }
        window = bestWin;
        return best;
    }

    /** at his window: the glass goes first */
    private void knockOut(ServerLevel level) {
        if (window == null) return;
        var s = level.getBlockState(window);
        if (glass(s) && !dev.octocraft.world.Truce.guarded(level, window)) level.destroyBlock(window, false, this);
    }

    /**
     * on the march a motorised division's men ride: each goes to his squad's lorry or half-track and climbs in, and
     * sits there until the division gets down (an enemy near, or the march over), when he jumps down and goes back to
     * his place in the line. True while he is riding or on his way to board (nothing else to do then).
     */
    private boolean embus(ServerLevel level, Division d, long now) {
        dev.octocraft.vehicle.VehicleEntity ride = d.mounted ? DivisionVehicles.rideFor(d.id, slot, d.afloat() && mounted() ? armIndex : -1) : null;
        if (ride == null) {
            if (getVehicle() instanceof dev.octocraft.vehicle.VehicleEntity) stopRiding();    // debus
            return false;
        }
        if (getVehicle() == ride) {
            getNavigation().stop();
            target = null;
            if (isShiftKeyDown()) { setShiftKeyDown(false); setPose(net.minecraft.world.entity.Pose.STANDING); }
            return true;
        }
        if (isPassenger()) stopRiding();
        double dist = distanceTo(ride);
        if (dist < Math.max(4, ride.size().length() / 2 + 1.5)) {
            if (!startRiding(ride)) return false;                 // no room left: he marches with the rest
            return true;
        }
        if (dist > CATCH_UP || d.afloat()) {                            // left far behind (or put aboard his landing craft)
            teleportTo(ride.getX(), ride.getY(), ride.getZ());
            startRiding(ride);
        } else if (now % 10 == slot % 10) getNavigation().moveTo(ride, 1.3);
        return true;
    }

    /** blocks behind his place at which a man is put back among the others at once (a shorter way behind, after ten seconds) */
    private static final double CATCH_UP = 32;
    /** the last time he was up with the others, or had an enemy before him */
    private long lateSince = Long.MAX_VALUE / 2;

    /** blocks a soldier will go from his place in the line to get behind something */
    public static int COVER_SEARCH = 8;

    /**
     * the nearest spot within {@link #COVER_SEARCH} of {@code place} where a man kneeling has a solid block between
     * him and the enemy at chest height (a wall, a sandbag, a hedge's trunk), with his feet and head clear
     */
    private double[] findCover(ServerLevel level, double[] place, Vec3 enemy, int search) {
        double[] best = null;
        double bd = Double.MAX_VALUE;
        for (int ox = -search; ox <= search; ox++)
            for (int oz = -search; oz <= search; oz++) {
                double dd = ox * ox + oz * oz;
                if (dd > search * search || dd >= bd) continue;
                int x = (int) Math.floor(place[0]) + ox, z = (int) Math.floor(place[1]) + oz;
                int y = level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
                net.minecraft.core.BlockPos feet = new net.minecraft.core.BlockPos(x, y, z);
                if (!level.getBlockState(feet).getCollisionShape(level, feet).isEmpty()
                        || !level.getBlockState(feet.above()).getCollisionShape(level, feet.above()).isEmpty()) continue;
                double ex = enemy.x - (x + 0.5), ez = enemy.z - (z + 0.5), el = Math.hypot(ex, ez);
                if (el < 4) continue;
                // the block one step toward the enemy, at the height of a kneeling man's chest
                net.minecraft.core.BlockPos shield = net.minecraft.core.BlockPos.containing(x + 0.5 + ex / el * 1.0, y, z + 0.5 + ez / el * 1.0);
                if (shield.getX() == x && shield.getZ() == z) continue;
                if (level.getBlockState(shield).getCollisionShape(level, shield).isEmpty()) continue;
                bd = dd;
                best = new double[] {x + 0.5, z + 0.5};
            }
        return best;
    }

    private LivingEntity findTarget(ServerLevel level, Division d) {
        WorldSnapshot w = OctoWorldData.get(level.getServer()).state;
        if (d != null && d.roe(slot / Soldiers.SQUAD) == Doctrine.Roe.RETURN_FIRE) {                          // only at whoever shot at us
            LivingEntity by = getLastHurtByMob();
            return by != null && by.isAlive() && by.distanceTo(this) < reach() ? by : null;
        }
        double range = reach() * 0.9;
        LivingEntity best = null;
        double bd = range * range;
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, getBoundingBox().inflate(range), x -> x != this && x.isAlive())) {
            UUID other;
            if (e instanceof SoldierEntity s) other = s.nation;
            else if (e instanceof ServerPlayer p && !p.isCreative() && !p.isSpectator()) {
                Nation n = w.nationOf(p.getUUID());
                other = n == null ? null : n.id;
            } else continue;
            if (other == null || !w.fights(nation, other)) continue;
            double dd = e.distanceToSqr(this);
            // a marksman picks his man: the enemy's machine gunners and marksmen first, as if they were nearer
            if (weapon == GunItem.Spec.MARKSMAN && e instanceof SoldierEntity t && (t.weapon == GunItem.Spec.MARKSMAN)) dd *= 0.3;
            if (dd < bd && hasLineOfSight(e)) { bd = dd; best = e; }
        }
        return best;
    }

    /** the division's drummer and bugler (its first man): drums on the march, the bugle when it goes in */
    private Division.Status heard;

    private void music(ServerLevel level, Division d, long now) {
        if (d.status == Division.Status.ATTACKING && heard != Division.Status.ATTACKING)
            level.playSound(null, getX(), getEyeY(), getZ(), ModSounds.BUGLE.get(), SoundSource.HOSTILE, 3.0f, 1f);
        else if (d.status == Division.Status.MOVING && now % 160 == 0)
            level.playSound(null, getX(), getEyeY(), getZ(), ModSounds.DRUM.get(), SoundSource.HOSTILE, 2.0f, 1f);
        heard = d.status;
    }

    /** blocks: how far a spearman runs out from his post after an enemy */
    static final double LEASH = 28;

    /** how far he looks for someone to fight: a spearman as far as he would run, the rest as far as they shoot */
    private double reach() {
        return weapon.melee() ? LEASH : weapon.range;
    }

    private static boolean horsed(LivingEntity e) { return e instanceof SoldierEntity s && s.mounted(); }

    private void fire(ServerLevel level, long now) {
        if (weapon.melee()) {                                             // the spear: only hand to hand
            if (distanceTo(target) >= 2.8 + (horsed(target) ? 0.6 : 0)) return;
            swing(net.minecraft.world.InteractionHand.MAIN_HAND);
            float dmg = weapon.damage * (float) (0.8 + 0.4 * xp());
            // the pike rule (war.Field#hit): a horseman ridden onto the points takes twice the harm
            if (target.isPassenger() || horsed(target) || target instanceof net.minecraft.world.entity.animal.horse.AbstractHorse) dmg *= 2;
            target.hurt(damageSources().mobAttack(this), dmg);
            level.playSound(null, getX(), getY(), getZ(), net.minecraft.sounds.SoundEvents.PLAYER_ATTACK_STRONG, SoundSource.HOSTILE, 0.8f, 1.0f);
            nextShot = now + weapon.interval + random.nextInt(10);
            return;
        }
        if (weapon == GunItem.Spec.BOW) {                                 // a real arrow, dropping with distance
            if (distanceTo(target) < 2.6) {                               // too close to draw: a blow with the bow
                swing(net.minecraft.world.InteractionHand.MAIN_HAND);
                target.hurt(damageSources().mobAttack(this), 3);
                nextShot = now + 16 + random.nextInt(10);
                return;
            }
            var arrow = new net.minecraft.world.entity.projectile.Arrow(level, this, new ItemStack(net.minecraft.world.item.Items.ARROW), null);
            arrow.pickup = net.minecraft.world.entity.projectile.AbstractArrow.Pickup.DISALLOWED;
            double dx = target.getX() - getX(), dz = target.getZ() - getZ();
            double dy = target.getY(0.33) - arrow.getY();
            double flat = Math.sqrt(dx * dx + dz * dz);
            float speed = 1.6f;
            arrow.setBaseDamage(weapon.damage / speed);                 // arrow damage is base x speed
            arrow.shoot(dx, dy + flat * 0.2, dz, speed, (float) ((weapon.aimSpread * 4) * (1.4 - 0.8 * xp()) + suppression * 6));
            level.addFreshEntity(arrow);
            level.playSound(null, getX(), getEyeY(), getZ(), net.minecraft.sounds.SoundEvents.ARROW_SHOOT, SoundSource.HOSTILE, 1.0f,
                    1.0f / (random.nextFloat() * 0.4f + 0.8f));
            nextShot = now + weapon.interval + weapon.reload + random.nextInt(20);
            return;
        }
        boolean point = GunItem.bayonet(getMainHandItem());
        if (distanceTo(target) < (point ? 3.0 : 2.6) + (mounted() ? 1 : 0) + (horsed(target) ? 0.6 : 0)) {   // too close to load and fire: the bayonet
            swing(net.minecraft.world.InteractionHand.MAIN_HAND);
            float dmg = (float) (6 + 6 * xp()) * (mounted() ? 1.35f : 1);   // the sabre, from the saddle
            target.hurt(damageSources().mobAttack(this), dmg);
            level.playSound(null, getX(), getY(), getZ(), net.minecraft.sounds.SoundEvents.PLAYER_ATTACK_STRONG, SoundSource.HOSTILE, 0.8f, 0.9f);
            nextShot = now + 16 + random.nextInt(10);
            return;
        }
        if (rounds <= 0) {
            rounds = weapon.magazine;
            nextShot = now + weapon.reload;
            level.playSound(null, getX(), getEyeY(), getZ(), weapon.muzzle() ? ModSounds.RAMROD.get() : ModSounds.MAG_IN.get(),
                    SoundSource.HOSTILE, 0.6f, 1);
            return;
        }
        Vec3 eye = getEyePosition();
        Vec3 aim = target.getBoundingBox().getCenter().add(0, 0.25, 0).subtract(eye).normalize();
        // a man firing at someone shooting back is not on a range: spread grows with distance and movement
        double xp = xp();
        float spread = (weapon.aimSpread * 4 + (getNavigation().isInProgress() ? 2 : 0) + (float) (eye.distanceTo(target.position()) / 40))
                * (float) (1.4 - 0.8 * xp) + suppression * 6;
        Vec3 dir = dev.octocraft.war.GunFire.spread(aim, spread);
        dev.octocraft.war.GunFire.shot(level, this, eye, dir, weapon.damage * 0.8f, weapon.range, random.nextInt(5));
        SoundEvent s = switch (weapon) { case MUSKET, SMOOTHBORE -> ModSounds.MUSKET.get(); default -> ModSounds.RIFLE.get(); };
        level.playSound(null, getX(), getEyeY(), getZ(), s, SoundSource.HOSTILE, 2.5f, 0.95f + random.nextFloat() * 0.1f);
        rounds--;
        // bursts: automatic weapons fire 3-6 rounds then pause; riflemen work their bolts
        if (weapon.auto) nextShot = now + (rounds % (3 + random.nextInt(4)) == 0 ? 12 + random.nextInt(14) : weapon.interval);
        else nextShot = now + weapon.interval + 10 + random.nextInt(25);
    }

    @Override
    protected net.minecraft.world.entity.EntityDimensions getDefaultDimensions(net.minecraft.world.entity.Pose pose) {
        if (mounted()) return net.minecraft.world.entity.EntityDimensions.scalable(1.2f, 2.6f).withEyeHeight(2.45f);
        var d = super.getDefaultDimensions(pose);
        if (pose == net.minecraft.world.entity.Pose.SWIMMING)                          // lying prone
            return net.minecraft.world.entity.EntityDimensions.scalable(0.6f, 0.6f).withEyeHeight(0.4f);
        return pose == net.minecraft.world.entity.Pose.CROUCHING ? net.minecraft.world.entity.EntityDimensions.scalable(0.6f, 1.3f).withEyeHeight(1.15f) : d;
    }

    @Override
    public void die(DamageSource src) {
        super.die(src);
        if (!level().isClientSide && general != null) Commanders.fallen((ServerLevel) level(), this);
        else if (!level().isClientSide && division != null) Soldiers.casualty((ServerLevel) level(), this);
        if (!level().isClientSide && garrison != null && garrison.contains(":deck:")) dev.octocraft.vehicle.FleetShips.fallen((ServerLevel) level(), garrison);
        else if (!level().isClientSide && garrison != null && garrison.contains(":barracks:")) Parade.fallen((ServerLevel) level(), garrison);
        else if (!level().isClientSide && garrison != null) dev.octocraft.vehicle.Garrisons.fallen((ServerLevel) level(), garrison);
        if (!level().isClientSide && garrison != null && garrison.contains(":tribe:"))
            dev.octocraft.world.Tribes.fallen(((ServerLevel) level()).getServer(), garrison);
    }
}
