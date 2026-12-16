package dev.octocraft.citizen;

import dev.octocraft.town.BuildingTemplate;
import dev.octocraft.town.BuildingTypes;
import dev.octocraft.town.PlacedBuilding;
import dev.octocraft.town.Defs;
import dev.octocraft.town.TownData;
import dev.octocraft.town.TownState;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.OpenDoorGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomStrollGoal;
import net.minecraft.world.entity.ai.navigation.GroundPathNavigation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

import java.util.EnumSet;
import java.util.List;
import java.util.UUID;

/**
 * A citizen of a town: looks follow the town's style (one of several skins), walks between the town's
 * buildings. A visual stand-in for the population number for now: not saved with the world, the town
 * spawns as many as it needs when a player is near (see {@link Citizens}).
 */
public class CitizenEntity extends PathfinderMob {
    private static final EntityDataAccessor<String> STYLE = SynchedEntityData.defineId(CitizenEntity.class, EntityDataSerializers.STRING);
    private static final EntityDataAccessor<Integer> SKIN = SynchedEntityData.defineId(CitizenEntity.class, EntityDataSerializers.INT);
    /** the town's id for the client, which dresses them by what its nation knows (world.tech) */
    private static final EntityDataAccessor<String> TOWN = SynchedEntityData.defineId(CitizenEntity.class, EntityDataSerializers.STRING);
    private UUID town;
    /** crew of a shipment's vehicle (vehicle.Convoys): can be killed; the seat key is the vehicle or engine seat */
    private UUID crewOf;
    private int crewSeat;
    /** server side: where this villager's job is (null = no job: wander and visit) */
    private BlockPos post;
    private String job;
    /** carrying (builders fetching a site's supplies): the far end of the trip (post = the store), what they carry and on which leg */
    private BlockPos far;
    private net.minecraft.world.item.ItemStack load = net.minecraft.world.item.ItemStack.EMPTY;
    private boolean loadedOut, toFar;
    /** the door of the house this citizen lives in; walked back to when the town needs fewer walkers */
    private BlockPos home;
    private boolean goingHome;
    private int homeTicks;

    public CitizenEntity(EntityType<? extends PathfinderMob> type, Level level) {
        super(type, level);
        if (getNavigation() instanceof GroundPathNavigation nav) nav.setCanOpenDoors(true);
    }

    public static AttributeSupplier.Builder attributes() {
        return Mob.createMobAttributes().add(Attributes.MAX_HEALTH, 20).add(Attributes.MOVEMENT_SPEED, 0.25);
    }

    public void setup(UUID town, String style, int skin) {
        this.town = town;
        entityData.set(TOWN, town == null ? "" : town.toString());
        entityData.set(STYLE, style);
        entityData.set(SKIN, skin);
    }

    public UUID town() { return town; }

    /** the same, on the client ("": none) */
    public String townText() { return entityData.get(TOWN); }

    public void setCrew(UUID freight, int seat) {
        crewOf = freight;
        crewSeat = seat;
    }

    public UUID crewOf() { return crewOf; }

    public int crewSeat() { return crewSeat; }

    /** an explorer out in the country (world.Explorers), or null */
    private UUID explorer;

    public void setExplorer(UUID id) { explorer = id; }

    public UUID explorer() { return explorer; }

    public boolean isCrew() { return crewOf != null; }

    /** crew errands: walk to a vehicle and get in, or walk to the yard door and go in */
    private net.minecraft.world.entity.Entity boardTarget;
    private BlockPos leaveAt;
    private int errand;

    public void board(net.minecraft.world.entity.Entity vehicle) {
        boardTarget = vehicle;
        leaveAt = null;
        errand = 0;
    }

    public void leave(BlockPos door) {
        leaveAt = door;
        boardTarget = null;
        errand = 0;
    }

    static final class CrewGoal extends Goal {
        private final CitizenEntity mob;

        CrewGoal(CitizenEntity mob) {
            this.mob = mob;
            setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
        }

        @Override
        public boolean canUse() { return mob.crewOf != null && !mob.isPassenger() && (mob.boardTarget != null || mob.leaveAt != null); }

        @Override
        public boolean requiresUpdateEveryTick() { return true; }

        @Override
        public void tick() {
            mob.errand++;
            if (mob.boardTarget != null) {
                net.minecraft.world.entity.Entity v = mob.boardTarget;
                if (!v.isAlive()) {
                    mob.boardTarget = null;
                    mob.discard();
                    return;
                }
                mob.getLookControl().setLookAt(v);
                boolean ship = v instanceof dev.octocraft.vehicle.VehicleEntity ve && ve.ship();
                double reach = ship ? ((dev.octocraft.vehicle.VehicleEntity) v).size().width() / 2 + 6 : 3.2;
                double hx = mob.getX() - v.getX(), hz = mob.getZ() - v.getZ();
                // off the quay into the water: the ship's boat picks them up (else they drown walking out to her)
                if (hx * hx + hz * hz < reach * reach || ship && mob.isInWater()) {
                    mob.getNavigation().stop();
                    mob.boardTarget = null;
                    mob.startRiding(v, true);
                } else if (mob.getNavigation().isDone() || mob.errand % 20 == 0) {
                    mob.getNavigation().moveTo(v.getX(), v.getY(), v.getZ(), 0.75);
                }
            } else if (mob.leaveAt != null) {
                BlockPos d = mob.leaveAt;
                if (mob.distanceToSqr(d.getX() + 0.5, d.getY(), d.getZ() + 0.5) < 2.5 || mob.errand > 900) mob.discard();
                else if (mob.getNavigation().isDone() || mob.errand % 20 == 0)
                    mob.getNavigation().moveTo(d.getX() + 0.5, d.getY(), d.getZ() + 0.5, 0.6);
            }
        }
    }

    @Override
    public void aiStep() {
        super.aiStep();
        if (!level().isClientSide && tickCount % 20 == 1) pace();
        // crew who got out (their vehicle wrecked) go home once nobody is watching
        if (crewOf != null && !isPassenger() && boardTarget == null && tickCount % 100 == 0 && !level().isClientSide
                && level().getNearestPlayer(this, 64) == null) discard();
    }

    private static final net.minecraft.resources.ResourceLocation PACE = dev.octocraft.Octocraft.id("citizen_pace");

    /**
     * Townspeople walk at the configured pace ({@code citizenSpeed}, a multiplier on the walk every goal asks
     * for); a crew on its way to a vehicle keeps the plain pace. The modifier is transient (not saved), so a
     * config change shows within a second.
     */
    /** townspeople walk this much faster than the plain mob pace before the config multiplier (0.3: workers move faster) */
    public static final double BRISK = 1.5;

    private void pace() {
        var speed = getAttribute(Attributes.MOVEMENT_SPEED);
        if (speed == null) return;
        double want = isCrew() ? 0 : BRISK * dev.octocraft.OctoConfig.CITIZEN_SPEED.get() - 1;
        var have = speed.getModifier(PACE);
        if (have != null && have.amount() == want) return;
        speed.removeModifier(PACE);
        if (want != 0) speed.addTransientModifier(new net.minecraft.world.entity.ai.attributes.AttributeModifier(PACE, want,
                net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation.ADD_MULTIPLIED_BASE));
    }

    /** gives the villager a job post ({@code post} null = none) */
    public void assign(String job, BlockPos post) {
        this.job = job;
        this.post = post;
        this.far = null;
        if (!load.isEmpty()) setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, net.minecraft.world.item.ItemStack.EMPTY);
        this.load = net.minecraft.world.item.ItemStack.EMPTY;
    }

    /** a worker carrying for its job ({@code job}): between the store ({@code depot}) and {@code far}, with {@code load}
     *  out or back (builders fetching a site's supplies) */
    public void haul(String job, BlockPos depot, BlockPos far, net.minecraft.world.item.ItemStack load, boolean loadedOut) {
        boolean same = far != null && far.equals(this.far) && depot.equals(this.post);
        this.job = job;
        this.post = depot;
        this.far = far;
        this.load = load;
        this.loadedOut = loadedOut;
        if (!same) toFar = true;
    }

    public void setHome(BlockPos home) { this.home = home; }

    public BlockPos home() { return home; }

    /** walk home and go in (the walker leaves the world at the door) */
    public void sendHome() {
        if (home == null) {
            discard();
            return;
        }
        goingHome = true;
        post = null;
        far = null;
    }

    public boolean goingHome() { return goingHome; }

    public String job() { return job; }

    public String style() { return entityData.get(STYLE); }

    public int skin() { return entityData.get(SKIN); }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder b) {
        super.defineSynchedData(b);
        b.define(STYLE, Defs.DEFAULT_STYLE);
        b.define(SKIN, 0);
        b.define(TOWN, "");
    }

    @Override
    protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));
        goalSelector.addGoal(0, new CrewGoal(this));
        goalSelector.addGoal(1, new OpenDoorGoal(this, true));
        goalSelector.addGoal(1, new HomeGoal(this));
        goalSelector.addGoal(2, new WorkGoal(this));
        goalSelector.addGoal(3, new VisitBuildingGoal(this));
        goalSelector.addGoal(4, new WaterAvoidingRandomStrollGoal(this, 0.5));
        goalSelector.addGoal(5, new LookAtPlayerGoal(this, Player.class, 6f));
        goalSelector.addGoal(6, new RandomLookAroundGoal(this));
    }

    /** Only the town keeps them alive; the world never saves them. */
    @Override
    public boolean shouldBeSaved() { return false; }

    /**
     * Townsfolk don't fall, drown or suffocate on their errands, but anyone can hurt them: a player (their own
     * nation's too), a soldier, a shell. Crew out on the roads take any other harm too, but not drowning, being
     * stuck in a wall or falls (riding a vehicle that clips terrain must not stop the convoy).
     */
    @Override
    public boolean isInvulnerableTo(DamageSource source) {
        if (crewOf != null) {
            if (source.is(net.minecraft.tags.DamageTypeTags.IS_DROWNING) || source.is(net.minecraft.tags.DamageTypeTags.IS_FALL)
                    || source.is(net.minecraft.world.damagesource.DamageTypes.IN_WALL))
                return !source.is(net.minecraft.tags.DamageTypeTags.BYPASSES_INVULNERABILITY);
            return super.isInvulnerableTo(source);
        }
        if (source.getEntity() != null || source.is(net.minecraft.tags.DamageTypeTags.IS_EXPLOSION)) return super.isInvulnerableTo(source);
        return !source.is(net.minecraft.tags.DamageTypeTags.BYPASSES_INVULNERABILITY);
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        boolean hit = super.hurt(source, amount);
        if (hit && crewOf != null && level() instanceof net.minecraft.server.level.ServerLevel sl)
            dev.octocraft.vehicle.Convoys.crewHurt(sl, this, source);
        return hit;
    }

    @Override
    public void die(DamageSource source) {
        super.die(source);
        if (!(level() instanceof net.minecraft.server.level.ServerLevel sl)) return;
        if (crewOf != null) dev.octocraft.vehicle.Convoys.crewDied(sl, this, source);
        else if (explorer != null) dev.octocraft.world.Explorers.killed(sl, explorer);
        if (crewOf == null && town != null) dev.octocraft.town.TownService.citizenKilled(sl.getServer(), town);   // one fewer in the town
    }

    @Override
    public boolean removeWhenFarAway(double dist) { return false; }

    /** Goes to the job post and works there: moves about within a few blocks of it, swinging its arm. */
    static final class WorkGoal extends Goal {
        private final CitizenEntity mob;
        private int pause;

        WorkGoal(CitizenEntity mob) {
            this.mob = mob;
            setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
        }

        @Override
        public boolean canUse() { return mob.post != null; }

        @Override
        public boolean canContinueToUse() { return mob.post != null; }

        @Override
        public void tick() {
            if (mob.far != null) {                                   // carrying: back and forth with the load
                BlockPos t = mob.toFar ? mob.far : mob.post;
                boolean carrying = mob.toFar == mob.loadedOut;
                var hand = mob.getItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND);
                if (carrying && hand.isEmpty()) mob.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, mob.load.copy());
                if (!carrying && !hand.isEmpty()) mob.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, net.minecraft.world.item.ItemStack.EMPTY);
                if (mob.distanceToSqr(t.getX() + 0.5, mob.getY(), t.getZ() + 0.5) < 6.25) {
                    mob.toFar = !mob.toFar;
                    mob.swing(net.minecraft.world.InteractionHand.MAIN_HAND);
                } else if (mob.getNavigation().isDone() || mob.tickCount % 40 == 0) {
                    mob.getNavigation().moveTo(t.getX() + 0.5, t.getY() + 1, t.getZ() + 0.5, 0.6);
                }
                return;
            }
            BlockPos p = mob.post;
            if (p == null) return;
            double d2 = mob.distanceToSqr(p.getX() + 0.5, mob.getY(), p.getZ() + 0.5);
            if (d2 > 36) {                                           // on the way to work
                if (mob.getNavigation().isDone() || mob.tickCount % 40 == 0)
                    mob.getNavigation().moveTo(p.getX() + 0.5, p.getY() + 1, p.getZ() + 0.5, mob.explorer != null ? 0.85 : 0.6);
                return;
            }
            if (--pause > 0) return;                                 // at work: short moves and swings
            pause = 30 + mob.getRandom().nextInt(50);
            if (mob.getRandom().nextInt(3) == 0) {
                mob.getNavigation().moveTo(p.getX() + 0.5 + mob.getRandom().nextInt(5) - 2, p.getY() + 1,
                        p.getZ() + 0.5 + mob.getRandom().nextInt(5) - 2, 0.5);
            } else {
                mob.getNavigation().stop();
                mob.getLookControl().setLookAt(p.getX() + 0.5, p.getY() + 0.5, p.getZ() + 0.5);
                mob.swing(net.minecraft.world.InteractionHand.MAIN_HAND);
            }
        }

        @Override
        public boolean requiresUpdateEveryTick() { return true; }

        @Override
        public void stop() { mob.getNavigation().stop(); }
    }

    /** Evening: walk home and go in. */
    static final class HomeGoal extends Goal {
        private final CitizenEntity mob;

        HomeGoal(CitizenEntity mob) {
            this.mob = mob;
            setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
        }

        @Override
        public boolean canUse() { return mob.goingHome && mob.home != null; }

        @Override
        public void tick() {
            BlockPos h = mob.home;
            if (++mob.homeTicks > 1200 || mob.distanceToSqr(h.getX() + 0.5, mob.getY(), h.getZ() + 0.5) < 4) {
                mob.discard();                                       // went in (or gave up the long walk)
                return;
            }
            if (mob.getNavigation().isDone() || mob.tickCount % 40 == 0)
                mob.getNavigation().moveTo(h.getX() + 0.5, h.getY(), h.getZ() + 0.5, 0.6);
        }

        @Override
        public boolean requiresUpdateEveryTick() { return true; }
    }

    /** Walks to the front door of a random finished building of the town, lingers, repeats. */
    static final class VisitBuildingGoal extends Goal {
        private final CitizenEntity mob;
        private BlockPos target;
        private int linger;

        VisitBuildingGoal(CitizenEntity mob) {
            this.mob = mob;
            setFlags(EnumSet.of(Flag.MOVE));
        }

        @Override
        public boolean canUse() {
            if (mob.town == null || !(mob.level() instanceof ServerLevel sl) || mob.getRandom().nextInt(80) != 0) return false;
            TownState st = TownData.get(sl.getServer()).state(mob.town);
            List<PlacedBuilding> done = st.buildings.stream().filter(b -> b.complete).toList();
            if (done.isEmpty()) return false;
            PlacedBuilding b = done.get(mob.getRandom().nextInt(done.size()));
            var e = BuildingTypes.get(b.type);
            if (e.isEmpty()) return false;
            target = frontDoor(b, b.template(e.get()));
            return true;
        }

        @Override
        public void start() {
            linger = 60 + mob.getRandom().nextInt(120);
            mob.getNavigation().moveTo(target.getX() + 0.5, target.getY(), target.getZ() + 0.5, 0.55);
        }

        @Override
        public boolean canContinueToUse() {
            if (mob.getNavigation().isDone()) return --linger > 0;
            return true;
        }

        @Override
        public void stop() {
            mob.getNavigation().stop();
        }
    }

    /** The spot just outside the middle of a building's front (templates face south). */
    public static BlockPos frontDoor(PlacedBuilding b, BuildingTemplate tpl) {
        BoundingBox box = tpl.box(b.origin, b.rotation);
        Direction front = b.rotation.rotate(Direction.SOUTH);
        int cx = (box.minX() + box.maxX()) / 2, cz = (box.minZ() + box.maxZ()) / 2;
        return switch (front) {
            case SOUTH -> new BlockPos(cx, box.minY() + 1, box.maxZ() + 1);
            case NORTH -> new BlockPos(cx, box.minY() + 1, box.minZ() - 1);
            case EAST -> new BlockPos(box.maxX() + 1, box.minY() + 1, cz);
            default -> new BlockPos(box.minX() - 1, box.minY() + 1, cz);
        };
    }
}
