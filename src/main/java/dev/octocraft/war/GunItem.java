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
 * fires, right click aims down the sights, R reloads from cartridges.
 * Every nation's rifle has the same numbers (and so its carbine, rifle-musket and sharpshooter's rifle); what it looks like follows the
 * culture of the nation it was issued in (custom data "culture", set the first time a nation member carries it).
 * The stack's custom data also holds the rounds in the magazine.
 */
public class GunItem extends EquipmentItem {
    /**
     * damage per hit, ticks between rounds, magazine, effective range (blocks), spread at the hip and aimed
     * (degrees), recoil (degrees of muzzle climb), automatic, reload ticks, model prefix
     */
    public enum Spec {
        /** the single-shot breech-loader of 1866-1880 (Chassepot, Martini-Henry, Mauser 71...): one round, a quick reload */
        RIFLE(13f, 30, 1, 150, 2.8f, 0.2f, 3.6f, false, 28, "rifle"),
        /** the cavalry carbine: the same action, shorter, less accurate and lighter-hitting */
        SMG(10f, 26, 1, 100, 3.2f, 0.45f, 3.0f, false, 24, "smg"),
        /** the muzzle-loading rifle-musket (Enfield P1853, Springfield 1861, Lorenz...): Minie ball and percussion cap,
         *  the militia's and the reserve's arm; hits as hard as a breech-loader but takes four times as long to load */
        MUSKET(13f, 30, 1, 130, 3.0f, 0.3f, 4.0f, false, 80, "musket"),
        /** the sharpshooter: the service rifle with a long telescope; slow to work, deadly far off */
        MARKSMAN(17f, 40, 1, 320, 3.5f, 0.05f, 3.8f, false, 36, "marksman"),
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

    /** the native peoples' arms came by trade: American guns in North America, Latin American in the south */
    private static final java.util.Map<String, String> TRADE_GUNS = java.util.Map.of("native_plains", "american", "native_woodland", "american",
            "native_northwest", "american", "native_pueblo", "american", "native_southeast", "american", "native_arctic", "american",
            "native_amazon", "south_american", "native_mapuche", "south_american", "native_ainu", "japanese", "native_mongol", "russian");

    /** the model to draw: wpn_rifle_<culture> etc. */
    public String model(String culture) {
        if (spec == Spec.FLAME) return "wpn_flamethrower";
        if (culture != null && culture.startsWith("native_")) culture = TRADE_GUNS.getOrDefault(culture, "british");   // trade guns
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
