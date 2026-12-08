package dev.octocraft.war;

import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.Level;

/**
 * A hand-held weapon: the infantry equipment a division is issued is also a gun a player can carry. Left click
 * fires (held: automatic fire), right click aims down the sights, R reloads from small-arms ammunition (the
 * flamethrower refills from fuel). Every nation's rifle has the same numbers (and so its SMG,
 * machine gun and marksman rifle); what it looks like follows the
 * culture of the nation it was issued in (custom data "culture", set the first time a nation member carries it).
 * The stack's custom data also holds the rounds in the magazine.
 */
public class GunItem extends EquipmentItem {
    /**
     * damage per hit, ticks between rounds, magazine, effective range (blocks), spread at the hip and aimed
     * (degrees), recoil (degrees of muzzle climb), automatic, reload ticks, model prefix
     */
    public enum Spec {
        RIFLE(11f, 22, 5, 160, 2.5f, 0.15f, 3.2f, false, 50, "rifle"),
        SMG(5f, 2, 32, 70, 3.5f, 1.2f, 0.9f, true, 45, "smg"),
        LMG(7f, 2, 40, 140, 5.5f, 0.7f, 1.1f, true, 80, "lmg"),
        /** the squad's sniper: the service rifle picked for accuracy, with a telescope; slow to work, deadly far off */
        MARKSMAN(16f, 30, 5, 320, 3.5f, 0.04f, 3.6f, false, 60, "marksman"),
        FLAME(2.5f, 2, 60, 16, 7f, 5f, 0.2f, true, 70, "flamethrower");

        public final float damage, hipSpread, aimSpread, recoil;
        public final int interval, magazine, range, reload;
        public final boolean auto;
        public final String model;

        Spec(float damage, int interval, int magazine, int range, float hipSpread, float aimSpread, float recoil, boolean auto,
             int reload, String model) {
            this.damage = damage;
            this.interval = interval;
            this.magazine = magazine;
            this.range = range;
            this.hipSpread = hipSpread;
            this.aimSpread = aimSpread;
            this.recoil = recoil;
            this.auto = auto;
            this.reload = reload;
            this.model = model;
        }
    }

    public final Spec spec;

    public GunItem(Properties props, Spec spec) {
        super(props, "infantry");
        this.spec = spec;
    }

    public static CompoundTag data(ItemStack stack) {
        return stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
    }

    public static int rounds(ItemStack stack) {
        CompoundTag t = data(stack);
        return t.contains("rounds") ? t.getInt("rounds") : 0;
    }

    public static void setRounds(ItemStack stack, int n) {
        CustomData.update(DataComponents.CUSTOM_DATA, stack, t -> t.putInt("rounds", n));
    }

    /** the culture whose model this gun is ("" until it has been carried by a nation member) */
    public static String culture(ItemStack stack) {
        return data(stack).getString("culture");
    }

    /** the model to draw: wpn_rifle_<culture> etc. */
    public String model(String culture) {
        if (spec == Spec.FLAME) return "wpn_flamethrower";
        return "wpn_" + spec.model + "_" + (culture == null || culture.isEmpty() ? dev.octocraft.world.Culture.DEFAULT.id() : culture);
    }

    @Override
    public void inventoryTick(ItemStack stack, Level level, Entity entity, int slot, boolean selected) {
        if (level.isClientSide || !(entity instanceof ServerPlayer p) || level.getGameTime() % 20 != slot % 20) return;
        if (!culture(stack).isEmpty()) return;
        var nation = dev.octocraft.world.OctoWorldData.get(p.server).state.nationOf(p.getUUID());
        if (nation != null) CustomData.update(DataComponents.CUSTOM_DATA, stack, t -> t.putString("culture", nation.culture));
    }

    /** right click is the aim (held, handled on the client); nothing happens on the server */
    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        return InteractionResultHolder.pass(player.getItemInHand(hand));
    }

    @Override
    public boolean shouldCauseReequipAnimation(ItemStack oldStack, ItemStack newStack, boolean slotChanged) {
        return slotChanged || oldStack.getItem() != newStack.getItem();      // not every time a round is fired
    }

    @Override
    public boolean canAttackBlock(net.minecraft.world.level.block.state.BlockState state, Level level, net.minecraft.core.BlockPos pos, Player player) {
        return false;
    }
}
