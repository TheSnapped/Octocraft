package dev.octocraft;

import net.neoforged.neoforge.common.ModConfigSpec;

/** settings for this player's game only (config/octocraft-client.toml) */
public final class OctoClientConfig {
    public static final ModConfigSpec SPEC;
    public static final ModConfigSpec.IntValue DISTANT_VIEW_CHUNKS;
    public static final ModConfigSpec.BooleanValue DISTANT_WORLD_GENERATION;

    static {
        ModConfigSpec.Builder b = new ModConfigSpec.Builder();
        b.push("distant_view");
        DISTANT_VIEW_CHUNKS = b.comment("How far Distant Horizons (bundled with Octocraft) draws the land, in chunks (256 = about 4 km, what a pilot",
                        "sees at altitude). Only applied while you haven't set your own LOD distance in Distant Horizons' menu. 0 leaves it alone.")
                .defineInRange("lod_chunks", 256, 0, 4096);
        DISTANT_WORLD_GENERATION = b.comment("Let Distant Horizons generate far-off land that no one has visited yet (on the Earth map the land",
                        "already exists, so this mostly matters beyond its edges).")
                .define("distant_generation", true);
        b.pop();
        SPEC = b.build();
    }

    private OctoClientConfig() {}
}
