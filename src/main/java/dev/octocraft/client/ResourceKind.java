package dev.octocraft.client;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.network.chat.Component;
import net.minecraft.tags.BiomeTags;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.neoforged.neoforge.common.Tags;

/**
 * PLACEHOLDER for the resources map mode until the economy exists (a joint task, see docs/ROADMAP.md): each chunk's
 * likely resource is guessed from its biome. The real system will use surveyed deposits (coal, iron, oil...).
 */
public enum ResourceKind {
    FARMLAND(0xD8C85A), TIMBER(0x2F7D32), ORE(0x8D7B6A), FISH(0x3D7FD0), RUBBER(0x1BA389), OIL(0x2B2B2B),
    PEAT(0x6B5B3A), NONE(0xE8E8E8);

    public final int colour;

    ResourceKind(int colour) {
        this.colour = colour;
    }

    public Component title() {
        return Component.translatable("resource.octocraft." + name().toLowerCase());
    }

    public static ResourceKind at(Level level, int x, int z) {
        Holder<Biome> b = level.getBiome(new BlockPos(x, 64, z));
        if (b.is(BiomeTags.IS_OCEAN) || b.is(BiomeTags.IS_RIVER) || b.is(BiomeTags.IS_BEACH)) return FISH;
        if (b.is(BiomeTags.IS_JUNGLE)) return RUBBER;
        if (b.is(Tags.Biomes.IS_DESERT) || b.is(BiomeTags.IS_BADLANDS)) return OIL;   // prospecting hint only
        if (b.is(BiomeTags.IS_MOUNTAIN) || b.is(BiomeTags.IS_HILL)) return ORE;
        if (b.is(BiomeTags.IS_FOREST) || b.is(BiomeTags.IS_TAIGA)) return TIMBER;
        if (b.is(Tags.Biomes.IS_SWAMP)) return PEAT;
        if (b.is(Tags.Biomes.IS_SNOWY) && !b.is(BiomeTags.IS_TAIGA)) return NONE;
        return FARMLAND;
    }
}
