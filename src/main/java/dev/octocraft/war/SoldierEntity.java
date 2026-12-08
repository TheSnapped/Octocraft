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

    UUID division, nation;
    int slot;
    GunItem.Spec weapon = GunItem.Spec.RIFLE;
    public GunItem.Spec weapon() { return weapon; }
    private int rounds;
    private long nextShot, nextLook;
    private LivingEntity target;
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
    }

    public static AttributeSupplier.Builder attributes() {
        return Mob.createMobAttributes().add(Attributes.MAX_HEALTH, 20).add(Attributes.MOVEMENT_SPEED, 0.3).add(Attributes.FOLLOW_RANGE, 96);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder b) {
        super.defineSynchedData(b);
        b.define(CULTURE, "central_european");
        b.define(SKIN, 0);
        b.define(DIVISION, "");
        b.define(SLOT, 0);
    }

    public void setup(UUID division, UUID nation, int slot, String culture, GunItem.Spec weapon, ItemStack gun) {
        this.division = division;
        this.nation = nation;
        this.slot = slot;
        this.weapon = weapon;
        this.rounds = weapon.magazine;
        entityData.set(CULTURE, culture);
        entityData.set(DIVISION, division.toString());
        entityData.set(SLOT, slot);
        entityData.set(SKIN, Math.floorMod(slot * 7 + division.hashCode(), 3));
        CustomData.update(DataComponents.CUSTOM_DATA, gun, t -> t.putString("culture", culture));
        setItemSlot(EquipmentSlot.MAINHAND, gun);
        setDropChance(EquipmentSlot.MAINHAND, 0);
    }

    /** a city-defence garrison man (vehicle.Garrisons): his post's key, where it is and which way it faces */
    String garrison;
    private double gx, gy, gz;
    private float gface;

    public void garrison(UUID nation, String key, Vec3 at, float face, String culture, GunItem.Spec weapon, ItemStack gun) {
        this.nation = nation;
        this.garrison = key;
        this.gx = at.x;
        this.gy = at.y;
        this.gz = at.z;
        this.gface = face;
        this.slot = Math.floorMod(key.hashCode(), 32);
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

    public boolean garrisoned() { return garrison != null; }

    /** how steady the men are: a division's experience; town garrisons are drilled militia */
    private double xp() {
        if (garrison != null) return 0.3;
        Division d = division == null ? null : Soldiers.division(level().getServer(), division);
        return d == null ? 0.2 : d.xp;
    }

    /**
     * a garrison man at his post: he stays at his loophole, fire step or gun, watches his front, and fires at any
     * enemy in reach; under heavy fire he ducks below the parapet
     */
    private void standTo(ServerLevel level, long now) {
        suppression = Math.max(0, suppression - 0.0025f);
        double dist = Math.hypot(gx - getX(), gz - getZ());
        if (dist > 16) teleportTo(gx, gy, gz);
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
        if (target != null && (!target.isAlive() || target.distanceTo(this) > weapon.range * 1.2)) target = null;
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

    public String culture() { return entityData.get(CULTURE); }

    /** client and server: the division (as text) and the man's number in it (squad = slot / 8) */
    public String divisionTag() { return entityData.get(DIVISION); }

    public int slotTag() { return entityData.get(SLOT); }

    public int skin() { return entityData.get(SKIN); }

    private double[] cover, coverFor;
    private long coverUntil;

    public UUID division() { return division; }

    public UUID nation() { return nation; }

    @Override
    protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));
    }

    @Override
    public boolean shouldBeSaved() { return false; }

    @Override
    public boolean removeWhenFarAway(double d) { return false; }

    @Override
    public void tick() {
        super.tick();
        if (level().isClientSide) return;
        if (garrison != null) { standTo((ServerLevel) level(), level().getGameTime()); return; }
        if (division == null) return;
        ServerLevel level = (ServerLevel) level();
        long now = level.getGameTime();
        Division d = Soldiers.division(level.getServer(), division);
        if (d == null) { discard(); return; }
        suppression = Math.max(0, suppression - 0.0025f);         // about 20 s to shake off being pinned
        double xp = d.xp;
        // where my NCO wants me (the chain of command, war.Tactics); the plain formation before there's a plan
        if (now % 10 == slot % 10) {
            post = Tactics.post(d, slot);
            double[] place = post != null ? new double[] {post.x(), post.z()} : Soldiers.placeOf(d, slot, Soldiers.count(division));
            boolean wantsCover = post == null || post.cover() || target != null && post.act() != Tactics.Act.ASSAULT && post.act() != Tactics.Act.BOUND;
            // a position behind cover near my place while there's someone to shoot; given up when the line moves on
            if (cover != null && (Math.hypot(place[0] - coverFor[0], place[1] - coverFor[1]) > 4 || !wantsCover || target == null && now > coverUntil)) cover = null;
            if (cover == null && wantsCover && (target != null || post != null && post.act() == Tactics.Act.FIRE)) {
                Vec3 threat = target != null ? target.position() : Tactics.enemyNear(division);
                if (threat != null) {
                    cover = findCover(level, place, threat, (int) Math.round(COVER_SEARCH * (0.6 + 0.8 * xp)));
                    coverFor = place;
                    coverUntil = now + 200;
                }
            }
            double[] at = cover != null ? cover : place;
            double dx = at[0] - getX(), dz = at[1] - getZ(), dist = Math.hypot(dx, dz);
            // pinned: he stays down where he is, unless it's the assault (and green men freeze even then)
            boolean pinned = suppression > 0.45 + 0.35 * xp && (post == null || post.act() != Tactics.Act.ASSAULT || xp < 0.3);
            double speed = post != null ? post.speed() : target != null ? 0.9 : 1.0;
            if (dist > 12 && (post == null || post.act() == Tactics.Act.MOVE || post.act() == Tactics.Act.REST)) speed = Math.max(speed, 1.3);
            if (dist > 48) {                                              // fell far behind: catch up out of sight
                int y = level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, (int) Math.floor(at[0]), (int) Math.floor(at[1]));
                teleportTo(at[0], y, at[1]);
            } else if (pinned) {
                getNavigation().stop();
            } else if (dist > 1.8) {
                getNavigation().moveTo(at[0], getY(), at[1], speed);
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
            target = holdFire || d.roe == Doctrine.Roe.HOLD_FIRE ? null : findTarget(level, d);
            if (target != null) {
                Tactics.report(division, target, now);
                coverUntil = now + 200;
            }
        }
        if (target != null && (!target.isAlive() || target.distanceTo(this) > weapon.range * 1.2)) target = null;
        // down on one knee when firing from a position or pinned; up and running when moving
        boolean moving = getNavigation().isInProgress();
        boolean kneel = (target != null || suppression > 0.3 || post != null && post.act() == Tactics.Act.FIRE) && !moving;
        if (kneel != isShiftKeyDown()) {
            setShiftKeyDown(kneel);
            setPose(kneel ? net.minecraft.world.entity.Pose.CROUCHING : net.minecraft.world.entity.Pose.STANDING);
        }
        if (target != null) {
            getLookControl().setLookAt(target, 60, 60);
            // on a rush men don't stop to shoot unless the enemy is close; pinned men fire less
            boolean mayFire = post == null || post.fire() || target.distanceTo(this) < 14;
            if (suppression > 0.7 && random.nextFloat() < 0.6f) mayFire = false;
            if (mayFire && now >= nextShot && hasLineOfSight(target)) fire(level, now);
        }
    }

    /** blocks a soldier will go from his place in the line to get behind something */
    public static int COVER_SEARCH = 5;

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
        if (d != null && d.roe == Doctrine.Roe.RETURN_FIRE) {                          // only at whoever shot at us
            LivingEntity by = getLastHurtByMob();
            return by != null && by.isAlive() && by.distanceTo(this) < weapon.range ? by : null;
        }
        double range = weapon.range * 0.9;
        LivingEntity best = null;
        double bd = range * range;
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, getBoundingBox().inflate(range), x -> x != this && x.isAlive())) {
            UUID other;
            if (e instanceof SoldierEntity s) other = s.nation;
            else if (e instanceof ServerPlayer p && !p.isCreative() && !p.isSpectator()) {
                Nation n = w.nationOf(p.getUUID());
                other = n == null ? null : n.id;
            } else continue;
            if (other == null || w.relation(nation, other) != Relation.WAR) continue;
            double dd = e.distanceToSqr(this);
            // a marksman picks his man: the enemy's machine gunners and marksmen first, as if they were nearer
            if (weapon == GunItem.Spec.MARKSMAN && e instanceof SoldierEntity t && (t.weapon == GunItem.Spec.LMG || t.weapon == GunItem.Spec.MARKSMAN)) dd *= 0.3;
            if (dd < bd && hasLineOfSight(e)) { bd = dd; best = e; }
        }
        return best;
    }

    private void fire(ServerLevel level, long now) {
        if (rounds <= 0) {
            rounds = weapon.magazine;
            nextShot = now + weapon.reload;
            level.playSound(null, getX(), getEyeY(), getZ(), ModSounds.MAG_IN.get(), SoundSource.HOSTILE, 0.6f, 1);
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
        SoundEvent s = switch (weapon) { case SMG -> ModSounds.SMG.get(); case LMG -> ModSounds.LMG.get(); default -> ModSounds.RIFLE.get(); };
        level.playSound(null, getX(), getEyeY(), getZ(), s, SoundSource.HOSTILE, 2.5f, 0.95f + random.nextFloat() * 0.1f);
        rounds--;
        // bursts: automatic weapons fire 3-6 rounds then pause; riflemen work their bolts
        if (weapon.auto) nextShot = now + (rounds % (3 + random.nextInt(4)) == 0 ? 12 + random.nextInt(14) : weapon.interval);
        else nextShot = now + weapon.interval + 10 + random.nextInt(25);
    }

    @Override
    protected net.minecraft.world.entity.EntityDimensions getDefaultDimensions(net.minecraft.world.entity.Pose pose) {
        var d = super.getDefaultDimensions(pose);
        return pose == net.minecraft.world.entity.Pose.CROUCHING ? net.minecraft.world.entity.EntityDimensions.scalable(0.6f, 1.3f).withEyeHeight(1.15f) : d;
    }

    @Override
    public void die(DamageSource src) {
        super.die(src);
        if (!level().isClientSide && division != null) Soldiers.casualty((ServerLevel) level(), this);
        if (!level().isClientSide && garrison != null) dev.octocraft.vehicle.Garrisons.fallen((ServerLevel) level(), garrison);
    }
}
