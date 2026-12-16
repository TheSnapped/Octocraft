package dev.octocraft.item;

import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.stats.Stats;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUtils;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.UseAnim;
import net.minecraft.world.level.Level;

import java.util.List;

/** Luxuries a player can have for themselves (hold right click): drinks, a smoke, chocolate. The towns use them as before. */
public class LuxuryItem extends Item {
    public enum Kind {
        BEER(1, "Drink: one measure. Filling, and it braces you"),
        WINE(2, "Drink: two measures. Braces you for a fight, the first one or two"),
        RUM(3, "Drink: three measures. Braces you for a fight, the first one or two"),
        SPIRITS(3, "Drink: three measures. Braces you for a fight, the first one or two"),
        COFFEE(-2, "Drink: quick on your feet for a minute and a half, and it sobers you up"),
        TEA(-1, "Drink: soothes wounds and clears the head a little"),
        CHOCOLATE(0, "Eat: a little food and a burst of energy"),
        TOBACCO(0, "Smoke: steadies the nerves and dulls hunger"),
        CIGARS(0, "Smoke: steadies the nerves, for longer"),
        OPIUM(0, "Smoke: kills pain and heals, but leaves you slow and dizzy");

        /** measures of drink, or (negative) how far it sobers */
        public final int measures;
        final String tip;

        Kind(int measures, String tip) {
            this.measures = measures;
            this.tip = tip;
        }

        boolean smoked() { return this == TOBACCO || this == CIGARS || this == OPIUM; }
    }

    public final Kind kind;

    public LuxuryItem(Kind kind, Properties p) {
        super(p);
        this.kind = kind;
    }

    @Override
    public UseAnim getUseAnimation(ItemStack s) { return kind.smoked() ? UseAnim.TOOT_HORN : kind == Kind.CHOCOLATE ? UseAnim.EAT : UseAnim.DRINK; }

    @Override
    public int getUseDuration(ItemStack s, LivingEntity e) { return kind.smoked() ? 48 : 32; }

    @Override
    public SoundEvent getDrinkingSound() { return SoundEvents.GENERIC_DRINK; }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player p, InteractionHand hand) {
        return ItemUtils.startUsingInstantly(level, p, hand);
    }

    @Override
    public void onUseTick(Level level, LivingEntity e, ItemStack s, int left) {
        if (kind.smoked() && level.isClientSide && left % 6 == 0) puff(level, e, 1);
    }

    private static void puff(Level level, LivingEntity e, int n) {
        var v = e.getLookAngle();
        for (int i = 0; i < n; i++)
            level.addParticle(n > 1 ? ParticleTypes.CAMPFIRE_COSY_SMOKE : ParticleTypes.SMOKE, e.getX() + v.x * 0.5, e.getEyeY() - 0.15 + v.y * 0.5, e.getZ() + v.z * 0.5,
                    v.x * 0.03, 0.02, v.z * 0.03);
    }

    @Override
    public ItemStack finishUsingItem(ItemStack s, Level level, LivingEntity e) {
        if (kind.smoked() && level.isClientSide) puff(level, e, 3);
        if (!level.isClientSide) {
            switch (kind) {
                case BEER -> feed(e, 2, 0.3f);
                case WINE -> feed(e, 1, 0.2f);
                case COFFEE -> {
                    give(e, new MobEffectInstance(MobEffects.MOVEMENT_SPEED, 90 * 20));
                    give(e, new MobEffectInstance(MobEffects.DIG_SPEED, 90 * 20));
                }
                case TEA -> give(e, new MobEffectInstance(MobEffects.REGENERATION, 8 * 20));
                case CHOCOLATE -> {
                    feed(e, 4, 0.4f);
                    give(e, new MobEffectInstance(MobEffects.MOVEMENT_SPEED, 20 * 20));
                }
                case TOBACCO, CIGARS -> {
                    feed(e, 0, 0);
                    give(e, new MobEffectInstance(MobEffects.ABSORPTION, (kind == Kind.CIGARS ? 120 : 45) * 20));
                    if (e instanceof Player p) p.getFoodData().setExhaustion(0);
                }
                case OPIUM -> {
                    give(e, new MobEffectInstance(MobEffects.REGENERATION, 12 * 20, 1));
                    give(e, new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 30 * 20, 1));
                    give(e, new MobEffectInstance(MobEffects.CONFUSION, 15 * 20));
                }
                default -> { }
            }
            if (kind.measures != 0) Drink.add(e, kind.measures);
            if (kind == Kind.CHOCOLATE) level.playSound(null, e.getX(), e.getY(), e.getZ(), SoundEvents.PLAYER_BURP, SoundSource.PLAYERS, 0.4f, 1.1f);
            if (e instanceof Player p) p.awardStat(Stats.ITEM_USED.get(this));
        }
        s.consume(1, e);
        return s;
    }

    private static void feed(LivingEntity e, int food, float saturation) {
        if (food > 0 && e instanceof Player p) p.getFoodData().eat(food, saturation);
    }

    private static void give(LivingEntity e, MobEffectInstance i) { e.addEffect(i); }

    @Override
    public void appendHoverText(ItemStack s, TooltipContext ctx, List<Component> lines, TooltipFlag flag) {
        lines.add(Component.literal(kind.tip).withStyle(ChatFormatting.GRAY));
    }
}
