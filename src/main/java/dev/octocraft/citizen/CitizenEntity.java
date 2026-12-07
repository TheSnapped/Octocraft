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
    private UUID town;
    /** server side: where this villager's job is (null = no job: wander and visit) */
    private BlockPos post;
    private String job;

    public CitizenEntity(EntityType<? extends PathfinderMob> type, Level level) {
        super(type, level);
        if (getNavigation() instanceof GroundPathNavigation nav) nav.setCanOpenDoors(true);
    }

    public static AttributeSupplier.Builder attributes() {
        return Mob.createMobAttributes().add(Attributes.MAX_HEALTH, 20).add(Attributes.MOVEMENT_SPEED, 0.25);
    }

    public void setup(UUID town, String style, int skin) {
        this.town = town;
        entityData.set(STYLE, style);
        entityData.set(SKIN, skin);
    }

    public UUID town() { return town; }

    /** gives the villager a job post ({@code post} null = none) */
    public void assign(String job, BlockPos post) {
        this.job = job;
        this.post = post;
    }

    public String job() { return job; }

    public String style() { return entityData.get(STYLE); }

    public int skin() { return entityData.get(SKIN); }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder b) {
        super.defineSynchedData(b);
        b.define(STYLE, Defs.DEFAULT_STYLE);
        b.define(SKIN, 0);
    }

    @Override
    protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));
        goalSelector.addGoal(1, new OpenDoorGoal(this, true));
        goalSelector.addGoal(2, new WorkGoal(this));
        goalSelector.addGoal(3, new VisitBuildingGoal(this));
        goalSelector.addGoal(4, new WaterAvoidingRandomStrollGoal(this, 0.5));
        goalSelector.addGoal(5, new LookAtPlayerGoal(this, Player.class, 6f));
        goalSelector.addGoal(6, new RandomLookAroundGoal(this));
    }

    /** Only the town keeps them alive; the world never saves them. */
    @Override
    public boolean shouldBeSaved() { return false; }

    @Override
    public boolean isInvulnerableTo(DamageSource source) {
        return !source.is(net.minecraft.tags.DamageTypeTags.BYPASSES_INVULNERABILITY);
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
            BlockPos p = mob.post;
            if (p == null) return;
            double d2 = mob.distanceToSqr(p.getX() + 0.5, mob.getY(), p.getZ() + 0.5);
            if (d2 > 36) {                                           // on the way to work
                if (mob.getNavigation().isDone() || mob.tickCount % 40 == 0)
                    mob.getNavigation().moveTo(p.getX() + 0.5, p.getY() + 1, p.getZ() + 0.5, 0.6);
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
