package dev.octocraft.client;

import dev.octocraft.OctoClientConfig;
import dev.octocraft.world.MapScale;
import dev.octocraft.world.season.Calendar;
import dev.octocraft.world.season.Climate;
import dev.octocraft.world.season.Seasons;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.level.Level;

/**
 * Seasonal grass and leaf colours (client). Applied to the blended biome colour by ClientLevelTintMixin, so the
 * result sits in vanilla's per-chunk tint cache and costs nothing after the first lookup. The tint changes once a
 * month (every two days in a 24-day year): then the caches are cleared and the loaded sections re-meshed, once.
 * Spruce and birch leaves keep their fixed colours (vanilla doesn't tint them by biome).
 */
public final class SeasonTint {
    /** the month being shown (0..11), -1 = no tint */
    private static volatile int month = -1;
    private static long applied = Long.MIN_VALUE;

    private static final int GOLD = 0xD8A030, ORANGE = 0xD0702A, RUSSET = 0xA0452A, BARE = 0x8A7A55, FRESH = 0x7CC845,
            STRAW = 0xC8B060, BROWN = 0x9A8550, DULL = 0x8C9060, LUSH = 0x3FA034, OLIVE = 0x8A9A48, DRY = 0xA89A50;

    private SeasonTint() {}

    public static boolean active(ClientLevel level) { return month >= 0 && level.dimension() == Level.OVERWORLD; }

    public static int apply(int rgb, int x, int z, boolean foliage) {
        int m = month;
        if (m < 0) return rgb;
        int s = MapScale.scale();
        return tint(rgb, MapScale.lon(x, s), MapScale.lat(z, s), m, foliage);
    }

    /** the colour {@code rgb} of grass (or leaves) at lon/lat in calendar month 0..11 */
    public static int tint(int rgb, double lon, double lat, int month, boolean foliage) {
        Climate.Zone z = Climate.base(lon, lat);
        int lm = Climate.localMonth(month, lat);
        int target = 0;
        double k = 0;
        switch (z) {
            case OCEANIC, CONTINENTAL -> {
                if (foliage) {
                    switch (lm) {
                        case 8 -> { target = GOLD; k = 0.25; }
                        case 9 -> { target = ORANGE; k = 0.5; }
                        case 10 -> { target = RUSSET; k = 0.55; }
                        case 11, 0, 1 -> { target = BARE; k = 0.35; }
                        case 2 -> { target = BARE; k = 0.2; }
                        case 3, 4 -> { target = FRESH; k = 0.2; }
                        default -> { }
                    }
                } else {
                    switch (lm) {
                        case 8 -> { target = STRAW; k = 0.1; }
                        case 9 -> { target = STRAW; k = 0.2; }
                        case 10 -> { target = BROWN; k = 0.3; }
                        case 11, 0, 1 -> { target = DULL; k = 0.35; }
                        case 2 -> { target = DULL; k = 0.2; }
                        case 3, 4 -> { target = FRESH; k = 0.15; }
                        default -> { }
                    }
                }
                if (z == Climate.Zone.CONTINENTAL) k = Math.min(0.7, k * 1.3);
            }
            case MEDITERRANEAN -> {
                if (foliage) {
                    if (lm >= 6 && lm <= 8) { target = OLIVE; k = 0.15; }
                } else {
                    switch (lm) {
                        case 5 -> { target = STRAW; k = 0.3; }
                        case 6 -> { target = STRAW; k = 0.5; }
                        case 7 -> { target = STRAW; k = 0.55; }
                        case 8 -> { target = STRAW; k = 0.45; }
                        case 9 -> { target = STRAW; k = 0.2; }
                        case 11, 0, 1, 2 -> { target = LUSH; k = 0.1; }
                        default -> { }
                    }
                }
            }
            case SAVANNA, MONSOON -> {
                double r = Climate.monthRain(z, lat, month);
                if (r < 0.1) { target = foliage ? DRY : STRAW; k = foliage ? 0.25 : 0.5; }
                else if (r >= 0.4) { target = LUSH; k = foliage ? 0.15 : 0.25; }
            }
            case RAINFOREST -> { target = LUSH; k = 0.1; }
            default -> { }
        }
        return k <= 0 ? rgb : mix(rgb, target, k);
    }

    static int mix(int a, int b, double k) {
        int r = (int) Math.round(((a >> 16) & 255) * (1 - k) + ((b >> 16) & 255) * k);
        int g = (int) Math.round(((a >> 8) & 255) * (1 - k) + ((b >> 8) & 255) * k);
        int bl = (int) Math.round((a & 255) * (1 - k) + (b & 255) * k);
        return (a & 0xFF000000) | r << 16 | g << 8 | bl;
    }

    /** every client tick: on a new month (or the tint switched on or off) clear the tint caches and re-mesh, once */
    static void tick(Minecraft mc) {
        ClientLevel level = mc.level;
        if (level == null) {
            applied = Long.MIN_VALUE;
            month = -1;
            return;
        }
        boolean on = Seasons.applies(level) && tintSetting();
        Calendar.Date d = Calendar.of(level.getDayTime());
        long key = on ? d.monthIndex() : -1;
        if (key == applied) return;
        applied = key;
        month = on ? d.month() : -1;
        level.clearTintCaches();
        int r = mc.options.getEffectiveRenderDistance() + 1;
        var cam = mc.gameRenderer.getMainCamera().getPosition();
        int cx = (int) Math.floor(cam.x) >> 4, cz = (int) Math.floor(cam.z) >> 4;
        for (int x = cx - r; x <= cx + r; x++)
            for (int z = cz - r; z <= cz + r; z++) {
                if (!level.hasChunk(x, z)) continue;
                for (int y = level.getMinSection(); y < level.getMaxSection(); y++) mc.levelRenderer.setSectionDirty(x, y, z);
            }
    }

    private static boolean tintSetting() {
        try {
            return OctoClientConfig.SEASON_TINT.get();
        } catch (IllegalStateException e) {
            return true;
        }
    }
}
