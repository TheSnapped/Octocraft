package dev.octocraft.town;

import dev.octocraft.registry.ModBlocks;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;

import java.util.List;

/**
 * Town Charter. On the ground: founds a town and places a prebuilt town hall facing you. On the registry
 * desk of an abandoned town centre: takes that town over. Rename it in an anvil to name the town.
 */
public class TownCharterItem extends Item {
    public TownCharterItem(Properties props) {
        super(props);
    }

    @Override
    public InteractionResult useOn(UseOnContext ctx) {
        if (!(ctx.getLevel() instanceof ServerLevel level) || !(ctx.getPlayer() instanceof ServerPlayer player))
            return InteractionResult.SUCCESS;
        ItemStack stack = ctx.getItemInHand();
        String name = stack.has(DataComponents.CUSTOM_NAME) ? stack.getHoverName().getString() : TownService.randomName(level.random);
        Component err;
        if (level.getBlockState(ctx.getClickedPos()).is(ModBlocks.TOWN_REGISTRY.get())) {
            err = TownService.takeOver(player, level, ctx.getClickedPos(), name);
            if (err == null) player.displayClientMessage(Component.literal("You took over the town centre: welcome to " + name + "."), false);
        } else {
            err = TownService.foundTown(player, level, ctx.getClickedPos(), player.getDirection().getOpposite(), name);
            if (err == null) player.displayClientMessage(Component.literal("You founded " + name + ". Press the eagle view key to plan the town."), false);
        }
        if (err != null) {
            player.displayClientMessage(err.copy().withStyle(ChatFormatting.RED), true);
            return InteractionResult.FAIL;
        }
        if (!player.getAbilities().instabuild) stack.shrink(1);
        return InteractionResult.CONSUME;
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext ctx, List<Component> lines, TooltipFlag flag) {
        lines.add(Component.literal("Use on the ground to found a town.").withStyle(ChatFormatting.GRAY));
        lines.add(Component.literal("Use on an abandoned registry desk to take it over.").withStyle(ChatFormatting.GRAY));
        lines.add(Component.literal("Rename in an anvil to name the town.").withStyle(ChatFormatting.DARK_GRAY));
    }
}
