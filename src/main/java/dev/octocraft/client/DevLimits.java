package dev.octocraft.client;

import dev.octocraft.Octocraft;
import dev.octocraft.network.*;
import dev.octocraft.town.BuildingTypes;
import dev.octocraft.town.TownData;
import dev.octocraft.town.TownState;
import dev.octocraft.world.OctoWorld;
import dev.octocraft.world.OctoWorldData;
import dev.octocraft.world.TownRecord;
import java.lang.reflect.Proxy;
import java.lang.reflect.RecordComponent;
import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.TreeMap;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.ConnectionProtocol;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import net.neoforged.neoforge.network.handling.IPayloadHandler;
import net.neoforged.neoforge.network.handling.MainThreadPayloadHandler;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import net.neoforged.neoforge.network.registration.PayloadRegistration;

/**
 * Devtests that push the server to its limits: {@link #fuzz} sends nonsense and hostile values through the handler of
 * every request a client can make, as a changed client could.
 */
final class DevLimits {
    private DevLimits() {}

    private static final List<Class<?>> KINDS = List.of(FoundTownPayload.class, PlaceRoadPayload.class, TravelRequestPayload.class, EagleViewPayload.class,
            PlaceEarthworkPayload.class, SetJobPayload.class, SetLinePayload.class, TownOpPayload.class, SetSiteLevelPayload.class, DevelopPayload.class,
            PlaceBuildingPayload.class, RemoveBuildingPayload.class, WithdrawPayload.class, ExplorePayload.class,
            OctoNetwork.GunAction.class, OctoNetwork.ArmyCommand.class, OctoNetwork.VehicleAction.class, OctoNetwork.CreateNation.class, OctoNetwork.StateOp.class,
            OctoNetwork.OccupationOp.class, OctoNetwork.MarketOp.class, OctoNetwork.CouncilOp.class, OctoNetwork.ChooseTech.class, OctoNetwork.SetFlag.class, OctoNetwork.RenameNation.class,
            OctoNetwork.ArmyRequest.class, OctoNetwork.DiploRequest.class, OctoNetwork.TownOp.class, OctoNetwork.RouteRequest.class, OctoNetwork.LogisticsRequest.class,
            OctoNetwork.SetLaw.class, OctoNetwork.FactionAction.class, OctoNetwork.Claim.class, OctoNetwork.Diplomacy.class);

    static final Map<String, Integer> FAULTS = new TreeMap<>();
    private static final Map<String, String> FIRST = new TreeMap<>();
    static final Map<String, Long> SLOWEST = new TreeMap<>();
    static int sent;

    private final static List<String> WORDS = new ArrayList<>();
    private final static List<UUID> IDS = new ArrayList<>();
    private static BlockPos home = BlockPos.ZERO;

    /** the words and ids of this world, good ones and bad ones */
    static void pool(MinecraftServer s, BlockPos at) {
        home = at;
        WORDS.clear();
        IDS.clear();
        var w = OctoWorldData.get(s).state;
        for (TownRecord t : OctoWorld.get(s).towns()) { IDS.add(t.id()); IDS.add(t.id()); }
        var mine = w.nationOf(s.getPlayerList().getPlayers().getFirst().getUUID());
        if (mine != null) for (int i = 0; i < 4; i++) IDS.add(mine.id);
        int k = 0;
        for (UUID n : w.nations.keySet()) if (k++ < 12 || w.nations.get(n).name.contains("Test")) IDS.add(n);
        for (var d : w.divisions) IDS.add(d.id);
        for (var f : w.fleets) { IDS.add(f.id); for (var x : f.ships) IDS.add(x.id); }
        for (var l : w.supplyLines) WORDS.add("" + l.id);
        IDS.add(new UUID(0, 0));
        IDS.add(UUID.randomUUID());
        for (UUID u : IDS) WORDS.add(u.toString());
        for (UUID u : IDS) WORDS.add(u.toString());
        for (var e : BuildingTypes.server().values()) WORDS.add(e.id().toString());
        for (var t : dev.octocraft.world.tech.TechTree.all().values()) WORDS.add(t.id);
        WORDS.addAll(List.of("", " ", "null", "NaN", "-1", "0", "1", "6", "999999999999999999", "-2147483648", "1e309", "minecraft:air", "minecraft:oak_log", "minecraft:bread", "minecraft:coal",
                "octocraft:rifle", "octocraft:truck", "bad id!", ":", "a:b:c", "\u00a7k\u00a7c", "%s%n%d", "../../x", "\u0000", "x".repeat(40), "\ud83d\ude80".repeat(10),
                "gather:stone", "build:1", "work:1", "services", "explore", "gravel_road", "railway", "trench", "trench_deep", "british_isles", "all_americas",
                "british", "german", "conscription", "slavery", "economy", "minecraft:oak_log=5;minecraft:coal=-5", "minecraft:oak_log=2147483647", "frigate,frigate", "wedge", "WEDGE",
                "light_infantry", "artillery", "medium_tank", "all", "domestic", "low", "high", "1;2;3", "a|b|c", "{}", "[]", "true"));
    }

    private static int number(Random r) {
        return switch (r.nextInt(10)) {
            case 0 -> Integer.MAX_VALUE;
            case 1 -> Integer.MIN_VALUE;
            case 2 -> -1;
            case 3 -> 0;
            case 4 -> 1_000_000;
            case 5 -> home.getX() + r.nextInt(400) - 200;
            case 6 -> home.getZ() + r.nextInt(400) - 200;
            default -> r.nextInt(24);
        };
    }

    private static double real(Random r) {
        return switch (r.nextInt(12)) {
            case 0 -> Double.NaN;
            case 1 -> Double.POSITIVE_INFINITY;
            case 2 -> -1e300;
            case 3 -> 0;
            case 4 -> -1;
            case 5 -> 1e9;
            case 6, 7 -> home.getX() + r.nextInt(800) - 400;
            case 8, 9 -> home.getZ() + r.nextInt(800) - 400;
            default -> r.nextDouble() * 20;
        };
    }

    private static long packed(Random r) {
        return switch (r.nextInt(8)) {
            case 0 -> Long.MAX_VALUE;
            case 1 -> Long.MIN_VALUE;
            case 2 -> -1;
            case 3 -> net.minecraft.world.level.ChunkPos.asLong((home.getX() >> 4) + r.nextInt(12) - 6, (home.getZ() >> 4) + r.nextInt(12) - 6);
            default -> dev.octocraft.world.Route.pack(home.getX() + r.nextInt(600) - 300, home.getZ() + r.nextInt(600) - 300);
        };
    }

    private static int op(Class<?> c, Random r) {
        if (c == OctoNetwork.ArmyCommand.class) return (r.nextInt(5) == 0 ? number(r) : r.nextInt(5) * 100 + r.nextInt(34));
        return r.nextInt(20) == 0 ? number(r) : r.nextInt(24);
    }

    private static Object value(Class<?> in, RecordComponent c, Random r) {
        Class<?> t = c.getType();
        if (t == int.class) return c.getName().equals("op") || c.getName().equals("action") ? op(in, r) : c.getName().equals("rotation") || c.getName().equals("facing") ? r.nextInt(6) - 1 : number(r);
        if (t == double.class) return real(r);
        if (t == boolean.class) return r.nextBoolean();
        if (t == String.class) return WORDS.get(r.nextInt(WORDS.size()));
        if (t == UUID.class) return IDS.get(r.nextInt(IDS.size()));
        if (t == BlockPos.class) return r.nextInt(4) == 0 ? new BlockPos(29_000_000, 400, -29_000_000) : home.offset(r.nextInt(300) - 150, r.nextInt(12) - 4, r.nextInt(300) - 150);
        if (t == ResourceLocation.class) {
            ResourceLocation id = ResourceLocation.tryParse(WORDS.get(r.nextInt(WORDS.size())));
            return id == null || id.getPath().isEmpty() ? Octocraft.id("port") : id;
        }
        if (t == int[].class) {
            int[] a = new int[r.nextInt(6) == 0 ? r.nextInt(8) : 5];
            for (int i = 0; i < a.length; i++) a[i] = r.nextBoolean() ? number(r) : (i % 2 == 0 ? home.getX() : home.getZ()) + r.nextInt(200) - 100;
            return a;
        }
        if (t == CompoundTag.class) {
            CompoundTag g = new CompoundTag();
            for (String k : List.of("town", "name", "item", "amount", "money", "tax", "colour", "culture", "land", "people", "goods", "flag", "terms", "chunks", "kind", "to", "from")) switch (r.nextInt(5)) {
                case 0 -> g.putInt(k, number(r));
                case 1 -> g.putString(k, WORDS.get(r.nextInt(WORDS.size())));
                case 2 -> g.putDouble(k, real(r));
                case 3 -> g.putLongArray(k, new long[] {packed(r), packed(r)});
                default -> {}
            }
            return g;
        }
        if (t == List.class) {
            Type e = ((java.lang.reflect.ParameterizedType) c.getGenericType()).getActualTypeArguments()[0];
            List<Object> l = new ArrayList<>();
            int n = r.nextInt(8) == 0 ? 64 : r.nextInt(7);
            for (int i = 0; i < n; i++) l.add(e == String.class ? WORDS.get(r.nextInt(WORDS.size())) : e == Double.class ? (Object) real(r) : (Object) packed(r));
            return l;
        }
        throw new IllegalStateException(in + " " + t);
    }

    @SuppressWarnings("unchecked")
    private static Map<ResourceLocation, PayloadRegistration<?>> registered() throws ReflectiveOperationException {
        var f = NetworkRegistry.class.getDeclaredField("PAYLOAD_REGISTRATIONS");
        f.setAccessible(true);
        return ((Map<ConnectionProtocol, Map<ResourceLocation, PayloadRegistration<?>>>) f.get(null)).get(ConnectionProtocol.PLAY);
    }

    /** {@code n} requests of random kinds, straight into their handlers; whatever is thrown is counted */
    @SuppressWarnings({"unchecked", "rawtypes"})
    static void fuzz(ServerPlayer p, long seed, int n) {
        Random r = new Random(seed);
        IPayloadContext ctx = (IPayloadContext) Proxy.newProxyInstance(DevLimits.class.getClassLoader(), new Class<?>[] {IPayloadContext.class},
                (o, m, a) -> m.getName().equals("player") ? p : null);
        for (int i = 0; i < n; i++) {
            Class<?> c = KINDS.get(r.nextInt(KINDS.size()));
            String what = c.getSimpleName();
            try {
                RecordComponent[] rc = c.getRecordComponents();
                Class<?>[] types = new Class<?>[rc.length];
                Object[] v = new Object[rc.length];
                for (int k = 0; k < rc.length; k++) { types[k] = rc[k].getType(); v[k] = value(c, rc[k], r); }
                var make = c.getDeclaredConstructor(types);
                make.setAccessible(true);
                var payload = (CustomPacketPayload) make.newInstance(v);
                if (c == OctoNetwork.StateOp.class || v.length > 0 && v[0] instanceof Integer) what += " op " + v[0];
                var reg = registered().get(payload.type().id());
                IPayloadHandler h = reg.handler();
                if (h instanceof MainThreadPayloadHandler m) h = m.handler();
                long t0 = System.nanoTime();
                try { h.handle(payload, ctx); }
                catch (Throwable e) {
                    StackTraceElement at = null;
                    for (StackTraceElement x : e.getStackTrace()) if (x.getClassName().startsWith("dev.octocraft") && !x.getClassName().contains("DevLimits")) { at = x; break; }
                    String key = what + ": " + e.getClass().getSimpleName() + " at " + (at == null ? "?" : at.getFileName() + ":" + at.getLineNumber());
                    if (FAULTS.merge(key, 1, Integer::sum) == 1) {
                        String say = payload.toString();
                        FIRST.put(key, say.substring(0, Math.min(300, say.length())));
                        Octocraft.LOGGER.info("DEVTEST fuzz fault {} from {}", key, FIRST.get(key), e);
                    }
                }
                long ms = (System.nanoTime() - t0) / 1_000_000;
                if (ms > 150 && ms > SLOWEST.getOrDefault(what, 0L)) {
                    SLOWEST.put(what, ms);
                    String say = payload.toString();
                    Octocraft.LOGGER.info("DEVTEST fuzz slow {} ms: {}", ms, say.substring(0, Math.min(260, say.length())));
                }
                sent++;
            } catch (ReflectiveOperationException e) {
                FAULTS.merge("TEST " + what + " " + e, 1, Integer::sum);
            }
        }
    }

    /** what can't be true of any town or nation, whatever was asked for */
    static List<String> nonsense(MinecraftServer s) {
        List<String> out = new ArrayList<>();
        var w = OctoWorldData.get(s).state;
        for (TownRecord t : OctoWorld.get(s).towns()) {
            TownState st = TownData.get(s).state(t.id());
            if (st == null) continue;
            st.stockpile.forEach((k, v) -> { if (v < 0 || v > 5_000_000) out.add(t.name() + " holds " + v + " " + k); if (k.equals("minecraft:air")) out.add(t.name() + " holds air"); });
            if (st.population < 0 || st.population > 100_000) out.add(t.name() + " has " + st.population + " people");
            if (Double.isNaN(st.foodAcc)) out.add(t.name() + " food is not a number");
            if (t.name().length() > 64) out.add("a name of " + t.name().length());
            try { TownState.load(st.save()); } catch (RuntimeException e) { out.add(t.name() + " can't be saved and loaded: " + e); }
        }
        for (var n : w.nations.values()) {
            if (Double.isNaN(n.politicalPower) || Double.isInfinite(n.politicalPower)) out.add(n.name + " political power " + n.politicalPower);
            if (Double.isNaN(n.treasury) || Double.isInfinite(n.treasury)) out.add(n.name + " money " + n.treasury);
        }
        for (var d : w.divisions) if (Double.isNaN(d.x) || Double.isNaN(d.z) || Double.isInfinite(d.x) || Math.abs(d.x) > 3e7) out.add("division " + d.name + " at " + d.x + ", " + d.z);
        for (var f : w.fleets) {
            if (Double.isNaN(f.x) || Double.isNaN(f.z) || Math.abs(f.x) > 3e7) out.add("fleet " + f.name + " at " + f.x + ", " + f.z);
            for (double[] q : f.points) if (!Double.isFinite(q[0]) || !Double.isFinite(q[1])) out.add("fleet " + f.name + " is sent to " + q[0] + ", " + q[1]);
        }
        return out;
    }
}
