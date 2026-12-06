package dev.octocraft.town;

import dev.octocraft.world.OctoWorld;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.neoforge.items.IItemHandler;

/**
 * Drop-off point for the town stockpile. Right-click with items to deliver them; hoppers and pipes can
 * insert too (item handler capability). Withdraw from the stockpile in the eagle view.
 */
public class SupplyCrateBlock extends Block {
    public SupplyCrateBlock(Properties props) {
        super(props);
    }

    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player,
                                              InteractionHand hand, BlockHitResult hit) {
        if (stack.isEmpty()) return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        if (!level.isClientSide) {
            int fit = TownService.deposit(level, pos, stack, false);
            if (fit > 0) {
                player.displayClientMessage(Component.literal("Delivered " + fit + " " + stack.getHoverName().getString() + " to the stockpile."), true);
                stack.shrink(fit);
            } else {
                boolean inTown = OctoWorld.get(((ServerLevel) level).getServer()).townAt(level.dimension(), pos).isPresent();
                player.displayClientMessage(Component.literal(inTown ? "The stockpile is full." : "This crate isn't on town land."), true);
            }
        }
        return ItemInteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (level instanceof ServerLevel sl) {
            var town = OctoWorld.get(sl.getServer()).townAt(level.dimension(), pos);
            if (town.isEmpty()) {
                player.displayClientMessage(Component.literal("This crate isn't on town land."), true);
            } else {
                TownState st = TownData.get(sl.getServer()).state(town.get().id());
                player.displayClientMessage(Component.literal(town.get().name() + " stockpile: " + st.total() + "/" + st.stats.storage + " items"), true);
            }
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    /** Insert-only item handler: whatever goes in lands in the town stockpile. */
    public record Inserter(Level level, BlockPos pos) implements IItemHandler {
        @Override public int getSlots() { return 1; }
        @Override public ItemStack getStackInSlot(int slot) { return ItemStack.EMPTY; }
        @Override public ItemStack extractItem(int slot, int amount, boolean simulate) { return ItemStack.EMPTY; }
        @Override public int getSlotLimit(int slot) { return 64; }
        @Override public boolean isItemValid(int slot, ItemStack stack) { return true; }

        @Override
        public ItemStack insertItem(int slot, ItemStack stack, boolean simulate) {
            int fit = TownService.deposit(level, pos, stack, simulate);
            if (fit <= 0) return stack;
            return stack.copyWithCount(stack.getCount() - fit);
        }
    }
}
