package dev.octocraft.world;

import com.mojang.serialization.Codec;
import net.minecraft.util.StringRepresentable;

/**
 * Size class of a settlement. Shared contract: the map reads it, the city builder raises it.
 * Thresholds and claim radius are tuning values: change them here.
 */
public enum SettlementTier implements StringRepresentable {
    CAMP("camp", 0, 2),
    VILLAGE("village", 20, 3),
    TOWN("town", 60, 4),
    CITY("city", 150, 5);

    public static final Codec<SettlementTier> CODEC = StringRepresentable.fromEnum(SettlementTier::values);

    private final String name;
    /** Population needed to reach this tier. */
    public final int minPopulation;
    /** Claim radius in chunks around the town centre (radius 2 = 5x5 chunks). */
    public final int claimRadius;

    SettlementTier(String name, int minPopulation, int claimRadius) {
        this.name = name;
        this.minPopulation = minPopulation;
        this.claimRadius = claimRadius;
    }

    public static SettlementTier forPopulation(int population) {
        SettlementTier best = CAMP;
        for (SettlementTier t : values()) if (population >= t.minPopulation) best = t;
        return best;
    }

    @Override
    public String getSerializedName() {
        return name;
    }

    public String displayName() {
        return name.substring(0, 1).toUpperCase() + name.substring(1);
    }
}
