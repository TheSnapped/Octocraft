package dev.octocraft.world.season;

import dev.octocraft.OctoConfig;
import dev.octocraft.Octocraft;
import dev.octocraft.world.MapScale;
import io.netty.buffer.ByteBuf;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.level.saveddata.SavedData;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

/**
 * Wires the {@link Calendar}, the {@link Climate} and the regional {@link Weather} into the game; the mixins in
 * dev.octocraft.mixin call the hooks here (see docs/SEASONS.md).
 *
 * <p>The only stored state is the /weather override: vanilla's weather command still works, as an override for the
 * whole overworld (clear, rain or thunder everywhere) for the command's duration; after that the regional weather is
 * back. It is saved with the world (data/octocraft_seasons.dat) and sent to the clients.
 */
public final class Seasons {
    public enum Mode { NONE, CLEAR, RAIN, THUNDER }

    /** the /weather override and the game time it ends (both sides; the client's comes from {@link SyncPayload}) */
    private static volatile Mode override = Mode.NONE;
    private static volatile long overrideUntil;
    /** the threads and their overworld day times, for the biome temperature hook (which doesn't know its level) */
    private static volatile Thread serverThread, clientThread;
    private static volatile long serverDay, clientDay;

    /** the client's rain and thunder strength at the camera (installed by the client) */
    public interface RainHook {
        float rain(float partialTick);

        float thunder(float partialTick);
    }

    @Nullable public static volatile RainHook clientRain;

    private Seasons() {}

    public static void init(IEventBus modBus) {
        modBus.addListener(RegisterPayloadHandlersEvent.class, e -> e.registrar("1").playToClient(SyncPayload.TYPE, SyncPayload.CODEC,
                (p, ctx) -> setOverride(Mode.values()[Math.floorMod(p.mode(), Mode.values().length)], p.until())));
        NeoForge.EVENT_BUS.addListener(ServerTickEvent.Pre.class, e -> {
            serverThread = Thread.currentThread();
            serverDay = e.getServer().overworld().getDayTime();
        });
        NeoForge.EVENT_BUS.addListener(ServerStartedEvent.class, e -> {
            Data d = Data.get(e.getServer());
            setOverride(d.mode, d.until);
        });
        NeoForge.EVENT_BUS.addListener(ServerStoppedEvent.class, e -> {
            serverThread = null;
            setOverride(Mode.NONE, 0);
        });
        NeoForge.EVENT_BUS.addListener(PlayerEvent.PlayerLoggedInEvent.class, e -> {
            if (e.getEntity() instanceof ServerPlayer sp) PacketDistributor.sendToPlayer(sp, new SyncPayload(override.ordinal(), overrideUntil));
        });
    }

    public static boolean enabled() {
        try {
            return OctoConfig.SEASONS_ENABLED.get();
        } catch (IllegalStateException e) {
            return false;
        }
    }

    /** the regional weather applies to this level (the overworld, with seasons on) */
    public static boolean applies(Level level) {
        return level != null && level.dimension() == Level.OVERWORLD && enabled();
    }

    /** the client calls this every tick with its overworld day time */
    public static void clientTick(long dayTime) {
        clientThread = Thread.currentThread();
        clientDay = dayTime;
    }

    public static void clientLeft() { clientThread = null; }

    // ---- the /weather override ------------------------------------------------------------------------------------

    public static void setOverride(Mode mode, long until) {
        override = mode;
        overrideUntil = until;
    }

    public static Mode overrideMode() { return override; }

    public static long overrideUntil() { return overrideUntil; }

    /** the override in force at game time {@code gameTime}, NONE when there is none or it ran out */
    public static Mode activeOverride(long gameTime) {
        Mode m = override;
        return m != Mode.NONE && gameTime < overrideUntil ? m : Mode.NONE;
    }

    /** ServerLevel.setWeatherParameters (the /weather command): the new weather overrides the regional one for its duration */
    public static void onWeatherCommand(ServerLevel level, int clearTime, int weatherTime, boolean rain, boolean thunder) {
        if (level.dimension() != Level.OVERWORLD) return;
        Mode m = !rain ? Mode.CLEAR : thunder ? Mode.THUNDER : Mode.RAIN;
        long until = level.getGameTime() + Math.max(0, rain ? weatherTime : clearTime);
        setOverride(m, until);
        Data d = Data.get(level.getServer());
        d.mode = m;
        d.until = until;
        d.setDirty();
        PacketDistributor.sendToAllPlayers(new SyncPayload(m.ordinal(), until));
    }

    // ---- the hooks ------------------------------------------------------------------------------------------------

    /** is it raining or snowing over x/z (ignoring roofs)? null where the regional weather doesn't apply */
    @Nullable
    public static Boolean rainingAt(Level level, int x, int z) {
        if (!applies(level)) return null;
        return switch (activeOverride(level.getGameTime())) {
            case CLEAR -> false;
            case RAIN, THUNDER -> true;
            case NONE -> (weatherBits(x, z, level.getDayTime()) & 1) != 0;
        };
    }

    /**
     * the weather field, cached per thread by 16-block cell and second (the field changes over hundreds of blocks and
     * minutes): isRainingAt is asked for many entities every tick. Bits: 1 raining, 2 thunder.
     */
    private static final ThreadLocal<long[]> CACHE = ThreadLocal.withInitial(() -> new long[2048]);

    private static int weatherBits(int x, int z, long dayTime) {
        int cx = x >> 4, cz = z >> 4;
        long t = Math.floorDiv(dayTime, 20);
        long key = (cx & 0x1FFFFFL) | (cz & 0x1FFFFFL) << 21 | (t & 0x1FFFFFL) << 42;
        long[] c = CACHE.get();
        int slot = (int) ((key * 0x9E3779B97F4A7C15L) >>> 54) << 1;      // 1024 entries
        if (c[slot] == key && c[slot + 1] != 0) return (int) c[slot + 1] & 3;
        Weather.Sample s = Weather.at(x, z, dayTime);
        int bits = (s.raining() ? 1 : 0) | (s.thunder() ? 2 : 0);
        c[slot] = key;
        c[slot + 1] = bits | 4;
        return bits;
    }

    /** is there a thunderstorm over x/z? null where the regional weather doesn't apply */
    @Nullable
    public static Boolean thunderAt(Level level, int x, int z) {
        if (!applies(level)) return null;
        return switch (activeOverride(level.getGameTime())) {
            case CLEAR, RAIN -> false;
            case THUNDER -> true;
            case NONE -> (weatherBits(x, z, level.getDayTime()) & 2) != 0;
        };
    }

    /**
     * Biome.warmEnoughToRain: false where it is cold enough to snow and freeze at this place and time; null to keep
     * vanilla's answer (seasons off, or a thread other than the game's: world generation keeps vanilla's climate)
     */
    @Nullable
    public static Boolean warmEnoughToRain(BlockPos pos) {
        if (!enabled()) return null;
        Thread t = Thread.currentThread();
        long day;
        if (t == serverThread) day = serverDay;
        else if (t == clientThread) day = clientDay;
        else return null;
        return !coldCached(pos.getX(), pos.getY(), pos.getZ(), day);
    }

    /** {@link #coldAt}, cached per thread by 16-block column, 4 blocks of height and second */
    private static final ThreadLocal<long[]> COLD_CACHE = ThreadLocal.withInitial(() -> new long[2048]);

    private static boolean coldCached(int x, int y, int z, long dayTime) {
        long key = ((x >> 4) & 0x3FFFFL) | ((long) (z >> 4) & 0x3FFFFL) << 18 | ((long) ((y + 64) >> 2) & 0x7FL) << 36
                | (Math.floorDiv(dayTime, 20) & 0x1FFFFFL) << 43;
        long[] c = COLD_CACHE.get();
        int slot = (int) ((key * 0x9E3779B97F4A7C15L) >>> 54) << 1;
        if (c[slot] == key && c[slot + 1] != 0) return c[slot + 1] == 2;
        boolean cold = coldAt(x, y, z, dayTime);
        c[slot] = key;
        c[slot + 1] = cold ? 2 : 1;
        return cold;
    }

    /** cold enough for snow and ice at x/y/z, day time {@code dayTime}: never where the climate has no winters */
    public static boolean coldAt(int x, int y, int z, long dayTime) {
        return temperatureIfWinters(x, y, z, dayTime) < Climate.SNOW_BELOW;
    }

    /** warm enough for laid snow and ice to melt (only where the climate has winters) */
    public static boolean thawingAt(int x, int y, int z, long dayTime) {
        double t = temperatureIfWinters(x, y, z, dayTime);
        return t != Double.MAX_VALUE && t > Climate.THAW_ABOVE;
    }

    private static double temperatureIfWinters(int x, int y, int z, long dayTime) {
        int s = MapScale.scale();
        double lon = MapScale.lon(x, s), lat = MapScale.lat(z, s);
        if (!Climate.zone(lon, lat, y).winters) return Double.MAX_VALUE;
        return Climate.temperature(lon, lat, y, Calendar.yearFraction(dayTime), Weather.spell(x, z, dayTime));
    }

    /** the temperature (degrees C) at x/y/z: for the screens */
    public static double temperatureAt(int x, int y, int z, long dayTime) {
        int s = MapScale.scale();
        return Climate.temperature(MapScale.lon(x, s), MapScale.lat(z, s), y, Calendar.yearFraction(dayTime), Weather.spell(x, z, dayTime));
    }

    /**
     * ServerLevel.tickPrecipitation's random column (vanilla's pace for laying snow: one column a chunk every 16 ticks):
     * in a thaw, the snow layer on top loses a layer and surface ice over water melts. Only where the climate has
     * winters and it is now above {@link Climate#THAW_ABOVE}: summer melts snow and ice that winter laid (and the
     * natural snow of those zones, which winter lays again); deserts, the tropics and polar ice are never touched.
     */
    public static void melt(ServerLevel level, BlockPos column) {
        if (!applies(level)) return;
        BlockPos top = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING, column);
        if (!level.isAreaLoaded(top, 1)) return;
        if (!thawingAt(top.getX(), top.getY(), top.getZ(), level.getDayTime())) return;
        BlockState s = level.getBlockState(top);
        if (s.is(Blocks.SNOW)) {
            int layers = s.getValue(SnowLayerBlock.LAYERS);
            if (layers > 1) level.setBlockAndUpdate(top, s.setValue(SnowLayerBlock.LAYERS, layers - 1));
            else level.removeBlock(top, false);
            return;
        }
        BlockPos ice = top.below();
        if (level.getBlockState(ice).is(Blocks.ICE) && byWater(level, ice))
            level.setBlockAndUpdate(ice, Blocks.WATER.defaultBlockState());
    }

    /** frozen-over water: water under it or beside it (a 1-deep pond's ice touches other ice: that counts too) */
    private static boolean byWater(ServerLevel level, BlockPos ice) {
        if (level.getFluidState(ice.below()).is(Fluids.WATER)) return true;
        for (var d : net.minecraft.core.Direction.Plane.HORIZONTAL) {
            BlockPos n = ice.relative(d);
            if (level.getFluidState(n).is(Fluids.WATER) || level.getBlockState(n).is(Blocks.ICE) && level.getFluidState(n.below()).is(Fluids.WATER))
                return true;
        }
        return false;
    }

    // ---- saving and syncing ---------------------------------------------------------------------------------------

    /** the saved /weather override (data/octocraft_seasons.dat in the overworld folder) */
    public static final class Data extends SavedData {
        private static final SavedData.Factory<Data> FACTORY = new SavedData.Factory<>(Data::new, Data::load);
        public Mode mode = Mode.NONE;
        public long until;

        public static Data get(MinecraftServer server) {
            return server.overworld().getDataStorage().computeIfAbsent(FACTORY, "octocraft_seasons");
        }

        public static Data load(CompoundTag tag, HolderLookup.Provider registries) {
            Data d = new Data();
            try {
                d.mode = Mode.valueOf(tag.getString("override"));
            } catch (IllegalArgumentException e) {
                d.mode = Mode.NONE;
            }
            d.until = tag.getLong("until");
            return d;
        }

        @Override
        public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
            tag.putString("override", mode.name());
            tag.putLong("until", until);
            return tag;
        }
    }

    /** server -> client: the /weather override (mode ordinal) and the game time it ends */
    public record SyncPayload(int mode, long until) implements CustomPacketPayload {
        public static final Type<SyncPayload> TYPE = new Type<>(Octocraft.id("seasons_sync"));
        public static final StreamCodec<ByteBuf, SyncPayload> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, SyncPayload::mode,
                ByteBufCodecs.VAR_LONG, SyncPayload::until,
                SyncPayload::new);

        @Override
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }
}
