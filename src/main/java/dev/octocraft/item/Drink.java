package dev.octocraft.item;

import dev.octocraft.Octocraft;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * Drunkenness: one effect, its strength read from how long it has still to run ({@link #level}), so every drink adds to
 * it and it wears off by degrees. Tipsy men stand their ground (a little less hurt); further on the sight sways, the
 * feet wander (client.DrunkClient) and guns shoot wide, then comes the spinning, and at last the drinker passes out.
 */
public final class Drink {
    public static final DeferredRegister<MobEffect> EFFECTS = DeferredRegister.create(Registries.MOB_EFFECT, Octocraft.MOD_ID);
    public static final DeferredHolder<MobEffect, MobEffect> DRUNK = EFFECTS.register("drunk", () -> new Drunk());

    private static final class Drunk extends MobEffect {
        Drunk() { super(MobEffectCategory.NEUTRAL, 0xB5651D); }
    }

    /** seconds of drunkenness a measure brings (a beer is one, wine two, spirits three), and the most one can have */
    public static final int MEASURE = 30, MOST = 360;
    /** seconds left from which one is merry, drunk, very drunk, and out cold */
    private static final int MERRY = 60, DRUNKEN = 120, REELING = 190, OUT = 290;

    private Drink() {}

    /** 0 sober, 1 tipsy, 2 merry, 3 drunk, 4 reeling, 5 passes out */
    public static int level(LivingEntity e) {
        MobEffectInstance i = e.getEffect(DRUNK);
        if (i == null) return 0;
        int s = i.getDuration() / 20;
        return s >= OUT ? 5 : s >= REELING ? 4 : s >= DRUNKEN ? 3 : s >= MERRY ? 2 : 1;
    }

    /** drinks {@code measures} more, or (negative) sobers up by that much */
    public static void add(LivingEntity e, int measures) {
        MobEffectInstance i = e.getEffect(DRUNK);
        int s = (i == null ? 0 : i.getDuration() / 20) + measures * MEASURE;
        e.removeEffect(DRUNK);
        if (s > 0) e.addEffect(new MobEffectInstance(DRUNK, Math.min(MOST, s) * 20, 0, false, false, true));
        if (measures <= 0) {
            if (level(e) < 4) e.removeEffect(MobEffects.CONFUSION);
            return;
        }
        int lv = level(e);
        if (lv == 1 || lv == 2) e.addEffect(new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE, 20 * 20, 0, false, false, true));
        if (lv >= 4) e.addEffect(new MobEffectInstance(MobEffects.CONFUSION, (Math.min(MOST, s) - REELING + 5) * 20, 0, false, false, true));
        if (lv >= 5) {
            e.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, 10 * 20, 0, false, false, true));
            e.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 10 * 20, 5, false, false, true));
            if (e instanceof net.minecraft.server.level.ServerPlayer p) p.displayClientMessage(net.minecraft.network.chat.Component.literal("You have had far too much and pass out."), true);
        }
    }

    /** how much wider a drinker's shots go */
    public static float spread(LivingEntity e) { return 1 + 0.6f * Math.max(0, level(e) - 1); }
}
