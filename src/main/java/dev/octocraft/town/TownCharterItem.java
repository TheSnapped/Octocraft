package dev.octocraft.town;

import dev.octocraft.network.FoundTownPayload;
import dev.octocraft.registry.ModBlocks;
import dev.octocraft.registry.ModItems;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;

import java.util.List;

/**
 * Town Charter. On the ground: opens the style picker, then founds a town with a prebuilt town hall facing
 * you. On the registry desk of an abandoned (world-generated) town centre: takes that town over.
 */
public class TownCharterItem extends Item {
    public TownCharterItem(Properties props) {
        super(props);
    }

    @Override
    public InteractionResult useOn(UseOnContext ctx) {
        boolean onDesk = ctx.getLevel().getBlockState(ctx.getClickedPos()).is(ModBlocks.TOWN_REGISTRY.get());
        if (ctx.getLevel().isClientSide) {
            if (!onDesk && ctx.getPlayer() != null) {
                ItemStack stack = ctx.getItemInHand();
                String name = stack.has(DataComponents.CUSTOM_NAME) ? stack.getHoverName().getString() : "";
                dev.octocraft.client.StylePickerScreen.open(ctx.getClickedPos(), ctx.getPlayer().getDirection().getOpposite(), name);
            }
            return InteractionResult.SUCCESS;
        }
        if (!onDesk || !(ctx.getLevel() instanceof ServerLevel level) || !(ctx.getPlayer() instanceof ServerPlayer player))
            return InteractionResult.CONSUME;   // founding goes through the style picker
        ItemStack stack = ctx.getItemInHand();
        String name = stack.has(DataComponents.CUSTOM_NAME) ? stack.getHoverName().getString() : TownService.randomName(level.random);
        Component err = TownService.takeOver(player, level, ctx.getClickedPos(), name);
        if (err != null) {
            player.displayClientMessage(err.copy().withStyle(ChatFormatting.RED), true);
            return InteractionResult.FAIL;
        }
        player.displayClientMessage(Component.literal("You took over the town centre: welcome to " + name + "."), false);
        if (!player.getAbilities().instabuild) stack.shrink(1);
        return InteractionResult.CONSUME;
    }

    /** Server side of the style picker: checks the charter is in hand and close, then founds the town. */
    public static Component found(ServerPlayer player, FoundTownPayload p) {
        InteractionHand hand = player.getMainHandItem().is(ModItems.TOWN_CHARTER.get()) ? InteractionHand.MAIN_HAND
                : player.getOffhandItem().is(ModItems.TOWN_CHARTER.get()) ? InteractionHand.OFF_HAND : null;
        if (hand == null) return Component.literal("Hold the Town Charter.");
        if (player.blockPosition().distSqr(p.ground()) > 16 * 16) return Component.literal("Too far from the chosen spot.");
        String name = p.name().isBlank() ? TownService.randomName(player.getRandom()) : p.name().strip();
        if (name.length() > 32) name = name.substring(0, 32);
        Component err = TownService.foundTown(player, player.serverLevel(), p.ground(), Direction.from2DDataValue(p.facing()), name, p.style());
        if (err != null) return err;
        player.displayClientMessage(Component.literal("You founded " + name + ". Press the eagle view key (B) to plan the town."), false);
        if (!player.getAbilities().instabuild) player.getItemInHand(hand).shrink(1);
        return null;
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext ctx, List<Component> lines, TooltipFlag flag) {
        lines.add(Component.literal("Use on the ground to found a town (pick its style).").withStyle(ChatFormatting.GRAY));
        lines.add(Component.literal("Use on an abandoned registry desk to take it over.").withStyle(ChatFormatting.GRAY));
    }
}
