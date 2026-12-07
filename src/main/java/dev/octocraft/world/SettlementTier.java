package dev.octocraft.world;

import com.mojang.serialization.Codec;
import net.minecraft.util.StringRepresentable;

/**
 * Development level of a town. Shared contract: the map reads it, the city builder raises it (the
 * "Develop" action, requirements in data/octocraft/town_level/). The level sets the town's size.
 */
public enum SettlementTier implements StringRepresentable {
    SETTLEMENT("settlement", 2),
    TOWN("town", 3),
    CITY("city", 5),
    METROPOLIS("metropolis", 7);

    public static final Codec<SettlementTier> CODEC = StringRepresentable.fromEnum(SettlementTier::values);

    private final String name;
    /** Claim radius in chunks around the town centre (radius 2 = 5x5 chunks = 80x80 blocks). */
    public final int claimRadius;

    SettlementTier(String name, int claimRadius) {
        this.name = name;
        this.claimRadius = claimRadius;
    }

    /** The next level, or null at the top. */
    public SettlementTier next() {
        return ordinal() + 1 < values().length ? values()[ordinal() + 1] : null;
    }

    public static SettlementTier byName(String s) {
        for (SettlementTier t : values()) if (t.name.equals(s)) return t;
        return SETTLEMENT;
    }

    @Override
    public String getSerializedName() {
        return name;
    }

    public String displayName() {
        return name.substring(0, 1).toUpperCase() + name.substring(1);
    }
}
