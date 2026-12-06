package dev.octocraft.world.law;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

/**
 * National modifiers that laws (and later other sources) add up. This is the contract with the systems that will
 * read them: the economy, factories, towns and divisions call {@link LawService#modifier} and apply the total.
 * All values are fractions (+0.10 = +10%) except {@link #RECRUITABLE} (share of population) and
 * {@link #DAILY_COST} (share of daily income spent).
 */
public enum Mod {
    RECRUITABLE(false), WORKFORCE(false), STABILITY(false), WAR_SUPPORT(false), PP_GAIN(false),
    INCOME(false), DAILY_COST(true), MIL_OUTPUT(false), CIV_OUTPUT(false), CONVERSION(false),
    CONSTRUCTION(false), TRADE_PROFIT(false), TARIFF_INCOME(false), RESOURCE_OUTPUT(false),
    TRAINING_SPEED(false), UNIT_EXPERIENCE(false), UNIT_QUALITY(false), ORGANISATION(false), SUPPLY(false),
    EQUIPMENT_UPKEEP(true), GROWTH(false), HAPPINESS(false), WORKER_SKILL(false);

    /** true when a negative value is the good direction (shown green) */
    public final boolean lowerIsBetter;

    Mod(boolean lowerIsBetter) {
        this.lowerIsBetter = lowerIsBetter;
    }

    public String key() {
        return "mod.octocraft." + name().toLowerCase();
    }

    /** e.g. "Factory output (military): +15%" in green/red */
    public Component describe(double v) {
        String num;
        if (this == RECRUITABLE || this == DAILY_COST) {
            num = fmt(v * 100) + "%";
        } else {
            num = (v >= 0 ? "+" : "") + fmt(v * 100) + "%";
        }
        boolean good = this == RECRUITABLE || ((v >= 0) != lowerIsBetter);
        MutableComponent c = Component.translatable(key()).append(": ");
        return c.append(Component.literal(num).withStyle(
                this == RECRUITABLE || this == DAILY_COST ? ChatFormatting.YELLOW : good ? ChatFormatting.GREEN : ChatFormatting.RED));
    }

    private static String fmt(double pct) {
        return Math.abs(pct - Math.round(pct)) < 1e-6 ? String.valueOf(Math.round(pct)) : String.format("%.1f", pct);
    }
}
