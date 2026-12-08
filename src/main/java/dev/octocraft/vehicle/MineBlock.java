package dev.octocraft.vehicle;

import dev.octocraft.registry.ModSounds;
import dev.octocraft.war.SoldierEntity;
import dev.octocraft.world.Freight;
import dev.octocraft.world.Nation;
import dev.octocraft.world.OctoWorld;
import dev.octocraft.world.OctoWorldData;
import dev.octocraft.world.TownRecord;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.UUID;

/**
 * A buried mine (city defences: the minefields). Anti-personnel: set off by a man (player or soldier) of a nation
 * other than the one whose town's land it lies in; the blast cuts down whoever trod on it and those close by.
 * Anti-tank: only a vehicle's weight sets it off, and the charge strikes up through the belly and the running gear.
 * The town's own people know the lanes. Mines on land of no town go off for anyone.
 */
public class MineBlock extends Block {
    private static final VoxelShape SHAPE = box(3, 0, 3, 13, 1, 13);
    public final boolean antiTank;

    public MineBlock(Properties p, boolean antiTank) {
        super(p);
        this.antiTank = antiTank;
    }

    @Override
    protected VoxelShape getShape(BlockState s, BlockGetter l, BlockPos p, CollisionContext c) { return SHAPE; }

    @Override
    protected VoxelShape getCollisionShape(BlockState s, BlockGetter l, BlockPos p, CollisionContext c) { return Shapes.empty(); }

    @Override
    protected void entityInside(BlockState state, Level level, BlockPos pos, Entity e) {
        if (!(level instanceof ServerLevel sl) || antiTank) return;     // vehicles are checked from their own tick
        if (!(e instanceof ServerPlayer p && !p.isCreative() && !p.isSpectator()) && !(e instanceof SoldierEntity)) return;
        if (friend(sl, pos, e)) return;
        detonate(sl, pos, e);
    }

    /** a vehicle over the ground (from its server tick): sets off any mine under its tracks or wheels */
    public static void under(ServerLevel level, VehicleEntity v) {
        if (VehicleSizes.aircraft(v.model()) && !v.onGround() || v.ship()) return;
        AABB box = v.getBoundingBox();
        int y0 = (int) Math.floor(box.minY) - 1, y1 = (int) Math.floor(box.minY) + 1;
        for (int x = (int) Math.floor(box.minX); x <= (int) Math.floor(box.maxX); x++)
            for (int z = (int) Math.floor(box.minZ); z <= (int) Math.floor(box.maxZ); z++)
                for (int y = y0; y <= y1; y++) {
                    BlockPos p = new BlockPos(x, y, z);
                    if (level.getBlockState(p).getBlock() instanceof MineBlock && !friend(level, p, v)) {
                        detonate(level, p, v);
                        return;
                    }
                }
    }

    private static boolean friend(ServerLevel level, BlockPos pos, Entity e) {
        TownRecord t = OctoWorld.get(level.getServer()).townAt(level.dimension(), pos).orElse(null);
        if (t == null || t.nation() == null) return false;
        UUID n = null;
        if (e instanceof VehicleEntity v) {
            Freight f = Convoys.freight(level.getServer(), v.freight);
            n = f == null ? null : f.nation;
        } else if (e instanceof SoldierEntity s) n = s.nation();
        else if (e instanceof ServerPlayer p) {
            Nation nn = OctoWorldData.get(level.getServer()).state.nationOf(p.getUUID());
            n = nn == null ? null : nn.id;
        }
        return t.nation().equals(n);
    }

    public static void detonate(ServerLevel level, BlockPos pos, Entity by) {
        BlockState s = level.getBlockState(pos);
        if (!(s.getBlock() instanceof MineBlock m)) return;
        level.setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
        if (System.getenv("OCTOCRAFT_DEV") != null) dev.octocraft.Octocraft.LOGGER.info("DEVTEST mine {} set off by {}",
                m.antiTank ? "AT" : "AP", by instanceof VehicleEntity v ? v.model() : by.getType().toShortString());
        Vec3 at = Vec3.atBottomCenterOf(pos);
        boolean at_ = m.antiTank;
        level.sendParticles(at_ ? ParticleTypes.EXPLOSION_EMITTER : ParticleTypes.EXPLOSION, at.x, at.y + 0.3, at.z, 1, 0, 0, 0, 0);
        level.sendParticles(ParticleTypes.CAMPFIRE_COSY_SMOKE, at.x, at.y + 0.5, at.z, at_ ? 20 : 8, 0.6, 0.4, 0.6, 0.04);
        level.sendParticles(new net.minecraft.core.particles.BlockParticleOption(ParticleTypes.BLOCK, Blocks.DIRT.defaultBlockState()),
                at.x, at.y + 0.5, at.z, at_ ? 60 : 25, 0.8, 0.8, 0.8, 0.3);
        level.playSound(null, at.x, at.y, at.z, ModSounds.EXPLOSION.get(), SoundSource.HOSTILE, at_ ? 8f : 4f, at_ ? 0.9f : 1.3f);
        dev.octocraft.war.Tactics.blast(level, at, at_ ? 6 : 4);
        var src = level.damageSources().explosion(null, null);
        if (at_ && by instanceof VehicleEntity v) {
            // the charge goes off under the running gear: a track or wheel blown off for certain; often the belly
            // plate stoved in and the engine wrecked; a soft-skinned lorry or car is torn apart
            boolean tracked = Terrain.tracks(v.model());
            float hp = VehicleSizes.health(v.model());
            Convoys.hurt(level, v, src, tracked ? hp * (0.25f + level.random.nextFloat() * 0.2f) : hp * 1.5f);
            if (!v.wrecked()) {
                v.knockOut(Armour.Module.TRACKS);
                if (level.random.nextFloat() < 0.3f) v.knockOut(Armour.Module.ENGINE);
            }
            if (System.getenv("OCTOCRAFT_DEV") != null) dev.octocraft.Octocraft.LOGGER.info("DEVTEST mine under {}: tracks {}, engine {}, wrecked {}",
                    v.model(), v.broken(Armour.Module.TRACKS), v.broken(Armour.Module.ENGINE), v.wrecked());
        }
        double radius = at_ ? 4 : 3.5;
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(at, at).inflate(radius))) {
            double d = e.position().distanceTo(at);
            if (d < radius) e.hurt(src, (float) ((at_ ? 30 : 26) * (1 - d / radius) + (e == by ? 12 : 0)));
        }
    }
}
