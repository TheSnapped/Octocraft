package dev.octocraft.world;

import com.mojang.serialization.Codec;
import net.minecraft.util.StringRepresentable;

/**
 * Development level of a town. Shared contract: the map reads it, the city builder raises it (the
 * "Develop" action, requirements in data/octocraft/town_level/). The level sets the town's size.
 */
public enum SettlementTier implements StringRepresentable {
    SETTLEMENT("settlement", 3),
    TOWN("town", 4),
    CITY("city", 6),
    METROPOLIS("metropolis", 8);

    public static final Codec<SettlementTier> CODEC = StringRepresentable.fromEnum(SettlementTier::values);

    private final String name;
    /** Claim radius in chunks around the town centre (radius 3 = 7x7 chunks = 112x112 blocks); 3/4/6/8 since 0.3 (was 2/3/5/7),
     *  older towns regrow on server load (TerritoryService.regrowTowns). */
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
