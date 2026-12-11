package dev.octocraft.town;

import com.mojang.serialization.MapCodec;
import dev.octocraft.registry.ModItems;
import dev.octocraft.world.OctoWorld;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * The registry desk inside every town hall. Right-click: town summary. Use a Town Charter on the desk of an
 * abandoned (world-generated) town centre to take it over.
 */
public class TownRegistryBlock extends HorizontalDirectionalBlock {
    public static final MapCodec<TownRegistryBlock> CODEC = simpleCodec(TownRegistryBlock::new);
    private static final VoxelShape SHAPE = Block.box(0, 0, 0, 16, 13, 16);

    public TownRegistryBlock(Properties props) {
        super(props);
        registerDefaultState(stateDefinition.any().setValue(FACING, net.minecraft.core.Direction.SOUTH));
    }

    @Override
    protected MapCodec<? extends HorizontalDirectionalBlock> codec() { return CODEC; }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) { b.add(FACING); }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        return defaultBlockState().setValue(FACING, ctx.getHorizontalDirection().getOpposite());
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) { return SHAPE; }

    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player,
                                              InteractionHand hand, BlockHitResult hit) {
        // Let the charter's own useOn handle it (takeover).
        if (stack.is(ModItems.TOWN_CHARTER.get())) return ItemInteractionResult.SKIP_DEFAULT_BLOCK_INTERACTION;
        return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
    }

    /** the town's own people can take their desk down (an abandoned one: anyone); others can't scratch it */
    @Override
    protected float getDestroyProgress(BlockState state, Player player, BlockGetter getter, BlockPos pos) {
        if (getter instanceof ServerLevel sl) {
            var town = OctoWorld.get(sl.getServer()).townAt(sl.dimension(), pos);
            if (town.isPresent() && town.get().centre().equals(pos)
                    && !dev.octocraft.world.SettlementService.manages(sl.getServer(), player.getUUID(), town.get())) return 0f;
        }
        return super.getDestroyProgress(state, player, getter, pos);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (level instanceof ServerLevel sl) {
            var town = OctoWorld.get(sl.getServer()).townAt(level.dimension(), pos);
            if (town.isEmpty()) {
                player.displayClientMessage(Component.literal("An abandoned town centre. Use a Town Charter on this desk to take it over."), false);
            } else {
                TownState st = TownData.get(sl.getServer()).state(town.get().id());
                TownStats s = st.stats;
                player.displayClientMessage(Component.literal(town.get().name() + " (" + town.get().tier().displayName() + ") - population "
                        + s.population + "/" + s.housing + ", jobs " + s.employed + "/" + s.jobs + ", happiness " + s.happiness
                        + "%, quality of life " + s.qualityOfLife + "%. Press the eagle view key to manage it."), false);
            }
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }
}
