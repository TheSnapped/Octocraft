package dev.octocraft.client;

import dev.octocraft.world.MapScale;
import dev.octocraft.world.season.Calendar;
import dev.octocraft.world.season.Climate;
import dev.octocraft.world.season.Seasons;
import dev.octocraft.world.season.Weather;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;

/**
 * The client side of the seasons: the rain and thunder strength at the camera (eased like vanilla's, 0.01 a tick),
 * the season tint's monthly refresh, and the date and season text for the screens.
 */
public final class SeasonsClient {
    private static float oRain, rain, oThunder, thunder;
    private static boolean fresh = true;

    private SeasonsClient() {}

    public static void init() {
        Seasons.clientRain = new Seasons.RainHook() {
            @Override
            public float rain(float pt) { return Mth.lerp(pt, oRain, rain); }

            @Override
            public float thunder(float pt) { return Mth.lerp(pt, oThunder, thunder) * rain(pt); }
        };
        NeoForge.EVENT_BUS.addListener(ClientTickEvent.Post.class, e -> tick(Minecraft.getInstance()));
        NeoForge.EVENT_BUS.addListener(ClientPlayerNetworkEvent.LoggingOut.class, e -> {
            Seasons.clientLeft();
            fresh = true;
        });
    }

    private static void tick(Minecraft mc) {
        ClientLevel level = mc.level;
        if (level == null) {
            fresh = true;
            SeasonTint.tick(mc);
            return;
        }
        if (level.dimension() == Level.OVERWORLD) Seasons.clientTick(level.getDayTime());
        SeasonTint.tick(mc);
        if (!Seasons.applies(level)) return;
        Vec3 cam = mc.gameRenderer.getMainCamera().getPosition();
        float tr, tt;
        switch (Seasons.activeOverride(level.getGameTime())) {
            case CLEAR -> { tr = 0; tt = 0; }
            case RAIN -> { tr = 1; tt = 0; }
            case THUNDER -> { tr = 1; tt = 1; }
            default -> {
                Weather.Sample s = Weather.at(cam.x, cam.z, level.getDayTime());
                tr = s.raining() ? (float) (0.35 + 0.65 * s.intensity()) : 0;
                tt = s.thunder() ? 1 : 0;
            }
        }
        oRain = rain;
        oThunder = thunder;
        if (fresh) {
            rain = oRain = tr;
            thunder = oThunder = tt;
            fresh = false;
        } else {
            rain += Mth.clamp(tr - rain, -0.01f, 0.01f);
            thunder += Mth.clamp(tt - thunder, -0.01f, 0.01f);
        }
    }

    // ---- text for the screens -------------------------------------------------------------------------------------

    /** "12 April 1836" (empty with no world) */
    public static String date() {
        ClientLevel level = Minecraft.getInstance().level;
        return level == null ? "" : Calendar.of(level.getDayTime()).text();
    }

    /** the season at block x/z: Spring..Winter, or a wet or dry season in the tropics */
    public static String seasonAt(double x, double z) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) return "";
        int s = MapScale.scale();
        double lon = MapScale.lon(x, s), lat = MapScale.lat(z, s);
        Calendar.Date d = Calendar.of(level.getDayTime());
        Climate.Zone zone = Climate.base(lon, lat);
        return switch (zone) {
            case SAVANNA, MONSOON, RAINFOREST -> {
                double r = Climate.monthRain(zone, lat, d.month());
                yield zone == Climate.Zone.RAINFOREST ? "Wet season" : r >= 0.25 ? "Wet season" : r <= 0.08 ? "Dry season" : "Between seasons";
            }
            default -> d.seasonAt(lat).title;
        };
    }

    /** "12 April 1836, Spring" for the place at x/z */
    public static String headline(double x, double z) {
        String d = date();
        return d.isEmpty() ? "" : d + ", " + seasonAt(x, z);
    }

    /** the hover explanation: the climate and the weather at block x/y/z */
    public static String tip(double x, int y, double z) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) return null;
        int s = MapScale.scale();
        double lon = MapScale.lon(x, s), lat = MapScale.lat(z, s);
        long day = level.getDayTime();
        Climate.Zone zone = Climate.zone(lon, lat, y);
        StringBuilder b = new StringBuilder();
        b.append(Calendar.of(day).text()).append(": ").append(seasonAt(x, z)).append(" here\n");
        b.append(String.format("%s (%.1f°%s %.1f°%s)\n", zone.title, Math.abs(lat), lat >= 0 ? "N" : "S", Math.abs(lon), lon >= 0 ? "E" : "W"));
        b.append(zone.description).append('\n');
        if (lat < 0 && zone.winters) b.append("Southern hemisphere: the seasons are reversed.\n");
        if (Seasons.applies(level)) {
            int ix = Mth.floor(x), iz = Mth.floor(z);
            double t = Seasons.temperatureAt(ix, y, iz, day);
            Boolean raining = Seasons.rainingAt(level, ix, iz), storm = Seasons.thunderAt(level, ix, iz);
            boolean snow = Seasons.coldAt(ix, y, iz, day);
            String w = raining == null || !raining ? "fair" : storm != null && storm ? "thunderstorms" : snow ? "snow" : "rain";
            b.append(String.format("Now: about %.0f°C, %s.\n", t, w));
        }
        b.append("A year lasts ").append(Calendar.yearDays()).append(" days (").append(Calendar.yearDays() / 4).append(" a season).");
        return b.toString();
    }
}
