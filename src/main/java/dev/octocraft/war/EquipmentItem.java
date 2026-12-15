package dev.octocraft.war;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;

import java.util.List;
import java.util.function.Function;

/**
 * Military equipment made by the war factories and used by divisions. One item per class for every nation (same
 * stats everywhere); the tooltip shows the real model of the player's culture, e.g. "Karabiner 98k" for a rifle
 * in a Central European nation (language keys {@code model.octocraft.<item>.<culture>}).
 */
public class EquipmentItem extends Item {
    /** the equipment class: infantry, artillery, vehicle, aircraft (also the item tags octocraft:equipment/<class>) */
    public final String equipmentClass;

    /** set by the client: item path -> the player's culture's model name, or null (no nation / no name) */
    public static Function<String, String> clientModel = path -> null;

    public EquipmentItem(Properties props, String equipmentClass) {
        super(props);
        this.equipmentClass = equipmentClass;
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext ctx, List<Component> tooltip, TooltipFlag flag) {
        String model = clientModel.apply(net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(this).getPath());
        if (model != null) tooltip.add(Component.literal(model).withStyle(ChatFormatting.GOLD));
        var ship = dev.octocraft.war.navy.ShipClass.byItem(net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(this).getPath());
        if (ship != null) tooltip.add(Component.literal(ship.kind()).withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("equipment.octocraft.class." + equipmentClass).withStyle(ChatFormatting.DARK_GRAY));
    }
}
