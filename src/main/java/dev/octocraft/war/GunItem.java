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
 * fires, right click aims down the sights, R reloads from cartridges, X fixes the bayonet: with it fixed a left click
 * on someone within its reach, at a run or with the gun empty thrusts instead.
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
        /** the magazine rifle of 1886 on (Lebel, Lee-Enfield, Gewehr 98...): smokeless, eight rounds and a clip to fill it */
        MAGAZINE(13f, 26, 8, 210, 2.6f, 0.14f, 3.2f, false, 46, "magazine"),
        /** the muzzle-loading rifle-musket (Enfield P1853, Springfield 1861, Lorenz...): Minie ball and percussion cap,
         *  the militia's and the reserve's arm; hits as hard as a breech-loader but takes four times as long to load */
        MUSKET(13f, 30, 1, 130, 3.0f, 0.3f, 4.0f, false, 80, "musket"),
        /** the smoothbore of 1836 (Brown Bess, Charleville, Potsdam): flint or match, a loose ball; past eighty paces only a volley hits.
         *  No item of its own: the musket of a nation that can't rifle a barrel yet ({@link #spec}) */
        SMOOTHBORE(12f, 30, 1, 70, 5f, 1.2f, 4.0f, false, 90, "smoothbore"),
        /** the sharpshooter: the service rifle with a long telescope; slow to work, deadly far off */
        MARKSMAN(17f, 40, 1, 320, 3.5f, 0.05f, 3.8f, false, 36, "marksman"),
        FLAME(2.5f, 2, 60, 16, 7f, 5f, 0.2f, true, 70, "flamethrower"),
        /** the native warriors' bow (world.Tribes): a real arrow in flight, short-ranged, light and slow to draw again */
        BOW(5f, 40, 1, 36, 5f, 2f, 0f, false, 24, "bow"),
        /** the native warriors' spear or pike: no shot at all, he closes and thrusts; twice as deadly to a horseman */
        SPEAR(8f, 20, 1, 3, 0f, 0f, 0f, false, 0, "spear");

        /** spear, pike: fights hand to hand only */
        public boolean melee() { return this == SPEAR; }

        /** loaded from the muzzle with a ramrod */
        public boolean muzzle() { return this == MUSKET || this == SMOOTHBORE; }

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

    /** what this very gun is: a musket issued by a nation without rifled barrels is a smoothbore */
    public Spec spec(ItemStack stack) { return spec == Spec.MUSKET && data(stack).getBoolean("smooth") ? Spec.SMOOTHBORE : spec; }

    /** the bayonet that fits this gun ("socket", "sabre"), or null: none does */
    public String bayonetKind(ItemStack stack) {
        return switch (spec(stack)) {
            case MUSKET -> "socket";
            case SMOOTHBORE -> culture(stack).equals("japanese") || culture(stack).equals("chinese") ? null : "socket";   // a matchlock takes none
            case RIFLE -> "sabre";
            case MAGAZINE -> "knife";
            default -> null;
        };
    }

    public static boolean bayonet(ItemStack stack) { return data(stack).getBoolean("bayonet"); }

    public static void setBayonet(ItemStack stack, boolean on) {
        CustomData.update(DataComponents.CUSTOM_DATA, stack, t -> { if (on) t.putBoolean("bayonet", true); else t.remove("bayonet"); });
    }

    /** can this nation rifle a barrel? */
    public static boolean rifled(net.minecraft.server.MinecraftServer server, java.util.UUID nation) {
        if (server == null) return true;
        var w = dev.octocraft.world.OctoWorldData.get(server).state;
        return dev.octocraft.world.tech.TechService.allowed(w, nation == null ? null : w.nations.get(nation), "recipe:rifle");
    }

    /** {@code wanted} as this nation can really issue it (world.tech); puts the fitting gun in {@code gun} */
    public static Spec issue(net.minecraft.server.MinecraftServer server, java.util.UUID nation, Spec wanted, ItemStack gun) {
        if (wanted != Spec.RIFLE && wanted != Spec.MUSKET || rifled(server, nation)) return wanted;
        CustomData.update(DataComponents.CUSTOM_DATA, gun, t -> t.putBoolean("smooth", true));
        return Spec.SMOOTHBORE;
    }

    @Override
    public net.minecraft.network.chat.Component getName(ItemStack stack) {
        return spec(stack) == Spec.SMOOTHBORE ? net.minecraft.network.chat.Component.literal("Smoothbore Musket") : super.getName(stack);
    }

    /** the model to draw: wpn_rifle_<culture> etc. */
    public String model(ItemStack stack, String culture) {
        Spec spec = spec(stack);
        if (spec == Spec.FLAME) return "wpn_flamethrower";
        // the native peoples carry no firearms (decided 2026-12-13); a captured gun in their hands still draws
        if (culture != null && culture.startsWith("native_")) culture = "british";
        if (spec == Spec.MAGAZINE && "indian".equals(culture)) culture = "british";      // (not a playable culture: no model of its own)
        return "wpn_" + spec.model + "_" + (culture == null || culture.isEmpty() ? dev.octocraft.world.Culture.DEFAULT.id() : culture);
    }

    @Override
    public void inventoryTick(ItemStack stack, Level level, Entity entity, int slot, boolean selected) {
        if (level.isClientSide || !(entity instanceof ServerPlayer p) || level.getGameTime() % 20 != slot % 20) return;
        if (!culture(stack).isEmpty()) return;
        var nation = dev.octocraft.world.OctoWorldData.get(p.server).state.nationOf(p.getUUID());
        if (nation == null) return;
        boolean smooth = spec == Spec.MUSKET && !dev.octocraft.world.tech.TechService.allowed(dev.octocraft.world.OctoWorldData.get(p.server).state, nation, "recipe:rifle");
        CustomData.update(DataComponents.CUSTOM_DATA, stack, t -> { t.putString("culture", nation.culture); if (smooth) t.putBoolean("smooth", true); });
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
