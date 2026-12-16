package dev.octocraft.world;

import dev.octocraft.citizen.CitizenEntity;
import dev.octocraft.network.ExplorePayload;
import dev.octocraft.network.ExploredPayload;
import dev.octocraft.network.OctoNetwork;
import dev.octocraft.registry.ModEntities;
import dev.octocraft.town.Defs;
import dev.octocraft.town.Ground;
import dev.octocraft.town.Labour;
import dev.octocraft.town.TownData;
import dev.octocraft.town.TownService;
import dev.octocraft.town.TownState;
import it.unimi.dsi.fastutil.longs.Long2DoubleOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2LongOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongArrayFIFOQueue;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.UUID;
import java.util.function.LongPredicate;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * Explorers: townspeople on the "Explore" job ({@link Labour#EXPLORE}) leave their town and walk the country, area by
 * area ({@link #CELL} chunks square), the nearest unseen land first, or towards a spot the player picked on the map.
 * In each new area they stop to survey it: its chunks are loaded, their colours written down ({@link ExploredLand})
 * and sent to everyone in the nation, whose world map then shows it. Over the sea they go only from a town with a
 * port. They are out in the world: a player near one sees them walk, and they can be killed.
 */
public final class Explorers extends SavedData {
    /** an area's side in chunks and blocks */
    public static final int CELL = 8, BLOCKS = CELL * 16;
    /** blocks a second */
    public static final double WALK = 3, SAIL = 6;
    /** areas surveyed at once on the whole server; areas sent to one player at a time; the furthest search, in areas */
    private static final int SURVEYS = 2, BATCH = 24, SEARCH = 30000;
    /** nothing left to explore: looks again after this many ticks */
    private static final int RETRY = 20 * 120;

    /** what a client asks for (ExplorePayload) */
    public static final int ASK = 0, TO_SPOT = 1, ONE_TO_REGION = 2, ALL_TO_REGION = 3, FREE = 4;
    public static final byte WALKING = 0, SURVEYING = 1, WAITING = 2, HOMEWARD = 3;
    private static final TicketType<ChunkPos> TICKET =
            TicketType.create("octocraft_explorer", Comparator.comparingLong(ChunkPos::toLong));

    private static final class Party {
        UUID id = UUID.randomUUID(), town;
        int fx, fz, tx, tz;                                  // the stretch being walked
        long departed, arrives;
        byte doing = WAITING;
        boolean recalled;
        int surveyed;
        @Nullable Long focus;                                // where the player sent them
        boolean reached;
        String region = "";                                  // the region they were sent to explore (Regions), or ""
        final LongArrayList way = new LongArrayList();       // areas still ahead
        long retry;                                          // nothing to explore: look again then

        CompoundTag toTag() {
            CompoundTag t = new CompoundTag();
            t.putUUID("id", id);
            t.putUUID("town", town);
            t.putIntArray("leg", new int[] {fx, fz, tx, tz});
            t.putLong("departed", departed);
            t.putLong("arrives", arrives);
            t.putByte("doing", doing);
            t.putBoolean("recalled", recalled);
            t.putInt("surveyed", surveyed);
            if (focus != null) t.putLong("focus", focus);
            t.putBoolean("reached", reached);
            t.putString("region", region);
            t.putLongArray("way", way.toLongArray());
            return t;
        }

        static Party fromTag(CompoundTag t) {
            Party p = new Party();
            p.id = t.getUUID("id");
            p.town = t.getUUID("town");
            int[] l = t.getIntArray("leg");
            if (l.length == 4) {
                p.fx = l[0];
                p.fz = l[1];
                p.tx = l[2];
                p.tz = l[3];
            }
            p.departed = t.getLong("departed");
            p.arrives = t.getLong("arrives");
            p.doing = t.getByte("doing");
            p.recalled = t.getBoolean("recalled");
            p.surveyed = t.getInt("surveyed");
            if (t.contains("focus")) p.focus = t.getLong("focus");
            p.reached = t.getBoolean("reached");
            if (Regions.get(t.getString("region")) != null) p.region = t.getString("region");
            for (long c : t.getLongArray("way")) p.way.add(c);
            return p;
        }

        double[] at(long now) {
            double f = arrives <= departed ? 1 : Math.max(0, Math.min(1, (now - departed) / (double) (arrives - departed)));
            return new double[] {fx + (tx - fx) * f, fz + (tz - fz) * f};
        }
    }

    /** an area being surveyed: its chunks come in one by one */
    private static final class Survey {
        final long cell;
        final List<ChunkPos> waiting = new ArrayList<>();
        final byte[] colour = new byte[BLOCKS * BLOCKS];
        final int[] height = new int[BLOCKS * BLOCKS];

        Survey(long cell) { this.cell = cell; }
    }

    private final List<Party> parties = new ArrayList<>();

    // known only while the server runs
    private static final Map<UUID, Survey> surveys = new HashMap<>();
    private static final Map<UUID, ExploredLand> lands = new HashMap<>();
    private static final Map<UUID, CitizenEntity> walkers = new HashMap<>();
    private static final Map<UUID, Long> asked = new HashMap<>();

    private static final SavedData.Factory<Explorers> FACTORY = new SavedData.Factory<>(Explorers::new, Explorers::load);

    private static Explorers get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(FACTORY, "octocraft_explorers");
    }

    private static Explorers load(CompoundTag tag, HolderLookup.Provider registries) {
        Explorers e = new Explorers();
        for (Tag x : tag.getList("parties", Tag.TAG_COMPOUND)) e.parties.add(Party.fromTag((CompoundTag) x));
        return e;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag l = new ListTag();
        for (Party p : parties) l.add(p.toTag());
        tag.put("parties", l);
        return tag;
    }

    public static void init() {
        NeoForge.EVENT_BUS.addListener(ServerTickEvent.Post.class, e -> tick(e.getServer()));
        NeoForge.EVENT_BUS.addListener(ServerStoppedEvent.class, e -> {
            surveys.clear();
            lands.clear();
            walkers.clear();
            asked.clear();
            masses = null;
        });
    }

    // ---- areas -----------------------------------------------------------------------------------------
    public static long cell(double x, double z) {
        return ChunkPos.asLong(Math.floorDiv((int) Math.floor(x), BLOCKS), Math.floorDiv((int) Math.floor(z), BLOCKS));
    }

    private static int mid(int c) { return c * BLOCKS + BLOCKS / 2; }

    /** the 1:500 map's land, one pixel an area, from its picture (the sea mask only knows the deep oceans) */
    private static BitSet land500;
    private static final int LAND_W = 584, LAND_H = 294;

    private static synchronized BitSet land500() {
        if (land500 != null) return land500;
        BitSet b = new BitSet();
        try (var in = Explorers.class.getResourceAsStream("/assets/octocraft/worldmap/landmask.png")) {
            var im = javax.imageio.ImageIO.read(in);
            for (int z = 0; z < LAND_H; z++)
                for (int x = 0; x < LAND_W; x++) if ((im.getRGB(x, z) & 0xFF) > 127) b.set(z * LAND_W + x);
        } catch (Exception e) {
            dev.octocraft.Octocraft.LOGGER.warn("Land map unreadable: {}", e.toString());
            b.set(0, LAND_W * LAND_H);
        }
        return land500 = b;
    }

    /** a fair part of the area is land (it's all land on a map without a mask) */
    static boolean land(long cell) {
        if (MapScale.scale() == 500) {
            int cx = ChunkPos.getX(cell) + LAND_W / 2, cz = ChunkPos.getZ(cell) + LAND_H / 2;
            return cx >= 0 && cz >= 0 && cx < LAND_W && cz < LAND_H && land500().get(cz * LAND_W + cx);
        }
        int x = ChunkPos.getX(cell) * CELL, z = ChunkPos.getZ(cell) * CELL;
        return !sea(x + 4, z + 4) || !sea(x + 2, z + 2) || !sea(x + 6, z + 2) || !sea(x + 2, z + 6) || !sea(x + 6, z + 6);
    }

    private static boolean sea(int cx, int cz) { return Boolean.TRUE.equals(SeaMask.isSea(cx, cz)); }

    private static ExploredLand known(MinecraftServer server, UUID owner) {
        return lands.computeIfAbsent(owner,
                o -> new ExploredLand(server.getWorldPath(LevelResource.ROOT).resolve("octocraft_explored"), o));
    }

    /** how many areas a nation's explorers have surveyed */
    public static int surveyed(MinecraftServer server, UUID owner) { return known(server, owner).size(); }

    private static double dist(long a, long b) {
        return Math.hypot(ChunkPos.getX(a) - ChunkPos.getX(b), ChunkPos.getZ(a) - ChunkPos.getZ(b));
    }

    /**
     * The way from one area to the nearest that {@code want} accepts (the one closest to {@code near} of those equally
     * far), over land, or over the sea too: the areas after {@code from}, in order. Null if there is none.
     */
    @Nullable
    private static LongArrayList way(long from, LongPredicate want, long near, boolean bySea) {
        Long2LongOpenHashMap came = new Long2LongOpenHashMap();
        LongArrayFIFOQueue open = new LongArrayFIFOQueue();
        came.put(from, from);
        open.enqueue(from);
        while (!open.isEmpty() && came.size() < SEARCH) {
            long best = 0;
            boolean found = false;
            for (int ring = open.size(); ring > 0; ring--) {             // everything the same number of areas away
                long c = open.dequeueLong();
                if (c != from && want.test(c) && (!found || dist(c, near) < dist(best, near))) {
                    best = c;
                    found = true;
                }
                if (found) continue;
                int x = ChunkPos.getX(c), z = ChunkPos.getZ(c);
                for (int dz = -1; dz <= 1; dz++) {
                    for (int dx = -1; dx <= 1; dx++) {
                        long n = ChunkPos.asLong(x + dx, z + dz);
                        if (came.containsKey(n) || !bySea && !land(n)) continue;
                        came.put(n, c);
                        open.enqueue(n);
                    }
                }
            }
            if (!found) continue;
            LongArrayList out = new LongArrayList();
            for (long c = best; c != from; c = came.get(c)) out.add(0, c);
            return out;
        }
        return null;
    }

    /** which land each area belongs to, so "can they walk there" needs no search: areas that touch are one land */
    private static Long2IntOpenHashMap masses;

    private static int mass(long cell) {
        if (masses == null) {
            masses = new Long2IntOpenHashMap();
            if (MapScale.scale() == 500 || SeaMask.isSea(0, 0) != null) {
                int w = (int) Math.ceil(MapScale.halfWidth() / BLOCKS) + 1, h = w / 2 + 1, n = 0;
                LongArrayList open = new LongArrayList();
                for (int cz = -h; cz <= h; cz++) {
                    for (int cx = -w; cx <= w; cx++) {
                        long c = ChunkPos.asLong(cx, cz);
                        if (masses.containsKey(c) || !land(c)) continue;
                        masses.put(c, ++n);
                        open.add(c);
                        while (!open.isEmpty()) {
                            long o = open.removeLong(open.size() - 1);
                            for (int k = 0; k < 9; k++) {
                                long q = ChunkPos.asLong(ChunkPos.getX(o) + k % 3 - 1, ChunkPos.getZ(o) + k / 3 - 1);
                                if (masses.containsKey(q) || !land(q)) continue;
                                masses.put(q, n);
                                open.add(q);
                            }
                        }
                    }
                }
            }
        }
        return masses.get(cell);
    }

    private static boolean canReach(long from, long goal, boolean bySea) {
        return bySea || mass(from) == mass(goal);
    }

    /** the way to an area anywhere in the world (A*: straight across the sea, round it on foot); null if there is none */
    @Nullable
    private static LongArrayList wayTo(long from, long goal, boolean bySea) {
        if (!canReach(from, goal, bySea)) return null;
        Long2LongOpenHashMap came = new Long2LongOpenHashMap();
        Long2DoubleOpenHashMap cost = new Long2DoubleOpenHashMap();
        record Open(long cell, double cost, double guess) {}
        PriorityQueue<Open> open = new PriorityQueue<>(Comparator.comparingDouble(Open::guess));
        came.put(from, from);
        cost.put(from, 0);
        open.add(new Open(from, 0, dist(from, goal)));
        while (!open.isEmpty() && came.size() < 4 * SEARCH) {
            Open o = open.poll();
            if (o.cell == goal) {
                LongArrayList out = new LongArrayList();
                for (long c = goal; c != from; c = came.get(c)) out.add(c);
                java.util.Collections.reverse(out);
                return out;
            }
            if (o.cost > cost.get(o.cell)) continue;
            int x = ChunkPos.getX(o.cell), z = ChunkPos.getZ(o.cell);
            for (int k = 0; k < 9; k++) {
                if (k == 4) continue;
                long n = ChunkPos.asLong(x + k % 3 - 1, z + k / 3 - 1);
                if (!bySea && !land(n)) continue;
                double c = o.cost + (k % 2 == 0 ? 1.41421356 : 1);
                if (cost.containsKey(n) && cost.get(n) <= c) continue;
                cost.put(n, c);
                came.put(n, o.cell);
                open.add(new Open(n, c, c + dist(n, goal)));
            }
        }
        return null;
    }

    // ---- orders ----------------------------------------------------------------------------------------
    /** a player's map asks for news, or sends an explorer to a spot */
    public static void handle(ServerPlayer p, ExplorePayload q) {
        if (q.op() != ASK) {
            Component msg = switch (q.op()) {
                case TO_SPOT -> send(p, q.x(), q.z());
                case ONE_TO_REGION, ALL_TO_REGION -> sendTo(p, q.region(), q.op() == ALL_TO_REGION);
                case FREE -> free(p);
                default -> null;
            };
            if (msg != null) OctoNetwork.feedback(p, msg);
        }
        long now = p.server.getTickCount();
        Long last = asked.get(p.getUUID());
        if (q.op() == ASK && last != null && now - last < 10 && now >= last) return;
        asked.put(p.getUUID(), now);
        UUID owner = SettlementService.ownerId(p.server, p.getUUID());
        ExploredLand land = known(p.server, owner);
        int have = q.have() < 0 || q.have() > land.size() ? 0 : q.have();
        List<ExploredPayload.Party> out = new ArrayList<>();
        for (Party a : get(p.server).parties) {
            TownRecord t = OctoWorld.get(p.server).town(a.town).orElse(null);
            if (t == null || !owner.equals(t.nation())) continue;
            out.add(new ExploredPayload.Party(a.id, a.town, a.fx, a.fz, a.tx, a.tz, a.departed, a.arrives,
                    a.recalled && a.doing == WALKING ? HOMEWARD : a.doing, a.surveyed, a.region));
        }
        PacketDistributor.sendToPlayer(p, new ExploredPayload(owner, have, land.size(), land.read(have, BATCH), out));
    }

    /** sends the nearest explorer that has no orders yet (or one more from a nearer town with room) to a spot */
    public static Component send(ServerPlayer p, int x, int z) {
        long goal = cell(x, z);
        if (!land(goal)) return Component.literal("That is open sea. Explorers are sent to land.");
        return send(p, x, z, goal, "");
    }

    /** sends one explorer, or all of the nation's, to explore a region */
    public static Component sendTo(ServerPlayer p, String id, boolean all) {
        Regions.Region r = Regions.get(id);
        if (r == null) return null;
        MinecraftServer server = p.server;
        UUID owner = SettlementService.ownerId(server, p.getUUID());
        ExploredLand seen = known(server, owner);
        LongArrayList left = new LongArrayList();
        for (long c : Regions.cells(id)) if (!seen.has(c)) left.add(c);
        if (left.isEmpty()) return Component.literal("Your explorers have already seen " + r.name() + ".");
        Explorers data = get(server);
        if (all) {
            int n = 0, cannot = 0;
            for (Party a : data.parties) {
                TownRecord t = OctoWorld.get(server).town(a.town).orElse(null);
                if (a.recalled || t == null || !owner.equals(t.nation()) || !TownService.canManage(p, t)) continue;
                if (nearest(left, cell(a.tx, a.tz), port(server, a.town), c -> true) == null) { cannot++; continue; }
                order(a, null, id);
                n++;
            }
            data.setDirty();
            if (n > 0) return Component.literal(n + (n == 1 ? " explorer sets" : " explorers set") + " out to explore " + r.name() + "."
                    + (cannot > 0 ? " " + cannot + " can't get there: their towns have no port." : ""));
            if (cannot > 0) return Component.literal("Your explorers can't get to " + r.name() + " on foot. They need a town with a port to sail from.");
        }
        // one: the spot of the region nearest to a town of ours stands for it
        long best = left.getLong(0);
        double near = Double.MAX_VALUE;
        boolean reach = false;
        for (TownRecord t : SettlementService.townsOfNation(server, owner)) {
            Long c = nearest(left, cell(t.centre().getX(), t.centre().getZ()), port(server, t.id()), q -> true);
            if (c == null) continue;
            double d = dist(c, cell(t.centre().getX(), t.centre().getZ()));
            if (d < near) { near = d; best = c; reach = true; }
        }
        if (!reach && !SettlementService.townsOfNation(server, owner).isEmpty())
            return Component.literal("Your explorers can't get to " + r.name() + " on foot. They need a town with a port to sail from.");
        return send(p, mid(ChunkPos.getX(best)), mid(ChunkPos.getZ(best)), best, id);
    }

    /** takes back every order: they explore the nearest unknown land again */
    private static Component free(ServerPlayer p) {
        Explorers data = get(p.server);
        int n = 0;
        for (Party a : data.parties) {
            TownRecord t = OctoWorld.get(p.server).town(a.town).orElse(null);
            if (a.recalled || t == null || !TownService.canManage(p, t) || a.focus == null && a.region.isEmpty()) continue;
            if (!SettlementService.ownerId(p.server, p.getUUID()).equals(t.nation())) continue;
            order(a, null, "");
            n++;
        }
        data.setDirty();
        return Component.literal(n == 0 ? "None of your explorers has orders." : "Your explorers go where they like again.");
    }

    private static void order(Party p, @Nullable Long focus, String region) {
        p.focus = focus;
        p.reached = false;
        p.region = region;
        p.retry = 0;
        p.way.clear();                                                   // the new way starts at the next stop
    }

    /** the closest of these areas that can be reached, or null */
    @Nullable
    private static Long nearest(LongArrayList cells, long from, boolean bySea, LongPredicate want) {
        long best = 0;
        double near = Double.MAX_VALUE;
        int land = bySea ? 0 : mass(from);
        for (int i = 0; i < cells.size(); i++) {
            long c = cells.getLong(i);
            double d = dist(c, from);
            if (d >= near || !bySea && mass(c) != land || !want.test(c)) continue;
            near = d;
            best = c;
        }
        return near == Double.MAX_VALUE ? null : best;
    }

    private static Component send(ServerPlayer p, int x, int z, long goal, String region) {
        MinecraftServer server = p.server;
        UUID owner = SettlementService.ownerId(server, p.getUUID());
        long now = server.overworld().getGameTime();
        Explorers data = get(server);
        List<TownRecord> towns = new ArrayList<>(SettlementService.townsOfNation(server, owner));
        towns.removeIf(t -> t.dimension() != Level.OVERWORLD || !TownService.canManage(p, t));
        if (towns.isEmpty()) return Component.literal("You need a town to send explorers from.");
        towns.sort(Comparator.comparingDouble(t -> Math.hypot(t.centre().getX() - x, t.centre().getZ() - z)));
        List<Party> free = new ArrayList<>();
        for (Party a : data.parties)
            if (!a.recalled && (a.focus == null || a.reached) && a.region.isEmpty() && towns.stream().anyMatch(t -> t.id().equals(a.town))) free.add(a);
        free.sort(Comparator.comparingDouble(a -> away(a, x, z, now)));
        Party best = null;
        for (Party a : free) {
            if (!canReach(cell(a.tx, a.tz), goal, port(server, a.town))) continue;
            best = a;
            break;
        }
        boolean reachable = best != null;
        double near = best == null ? Double.MAX_VALUE : away(best, x, z, now);
        for (TownRecord t : towns) {                                     // someone new, if a town is nearer than anyone out there
            if (Math.hypot(t.centre().getX() - x, t.centre().getZ() - z) >= near) break;
            TownState st = TownData.get(server).state(t.id());
            if (!canReach(cell(t.centre().getX(), t.centre().getZ()), goal, port(server, t.id()))) continue;
            reachable = true;
            int on = st.workers(Labour.EXPLORE);
            if (on >= Labour.EXPLORERS || st.population <= 1) continue;
            Component err = TownService.setJob(p, t.id(), Labour.EXPLORE, on + 1);
            if (err != null) return err;
            if (st.workers(Labour.EXPLORE) <= on) {
                TownService.setJob(p, t.id(), Labour.EXPLORE, on);
                continue;                                                // nobody free in this town
            }
            best = setOut(t, now);
            data.parties.add(best);
            break;
        }
        if (best == null)
            return Component.literal(reachable ? "Nobody is free to go: every explorer has orders and the towns have no one to spare."
                    : "Your explorers can't get there on foot. A town with a port can send them over the sea.");
        order(best, region.isEmpty() ? goal : null, region);
        data.setDirty();
        String town = OctoWorld.get(server).town(best.town).map(TownRecord::name).orElse("?");
        if (!region.isEmpty()) return Component.literal("An explorer from " + town + " sets out to explore " + Regions.name(region) + ".");
        return Component.literal("An explorer from " + town + " sets out: " + (int) away(best, x, z, now) + " blocks to go.");
    }

    private static double away(Party p, int x, int z, long now) {
        double[] at = p.at(now);
        return Math.hypot(at[0] - x, at[1] - z);
    }

    private static Party setOut(TownRecord t, long now) {
        Party p = new Party();
        p.town = t.id();
        p.fx = p.tx = t.centre().getX();
        p.fz = p.tz = t.centre().getZ();
        p.departed = p.arrives = now;
        return p;
    }

    private static boolean port(MinecraftServer server, UUID town) {
        return TownData.get(server).state(town).buildings.stream().anyMatch(b -> b.complete && b.type.getPath().equals("port"));
    }

    /** explorers of a town still walking home after being called back can't take other work yet */
    private static void countAway(MinecraftServer server, List<Party> all, TownRecord t) {
        int n = 0;
        for (Party p : all) if (p.recalled && p.town.equals(t.id())) n++;
        TownData.get(server).state(t.id()).away = n;
    }

    // ---- the journey -----------------------------------------------------------------------------------
    private static void tick(MinecraftServer server) {
        ServerLevel level = server.overworld();
        survey(server, level);
        long now = level.getGameTime();
        if (server.getTickCount() % 20 != 7) return;
        Explorers data = get(server);
        OctoWorld world = OctoWorld.get(server);
        for (TownRecord t : world.towns()) {                               // as many out as the towns have put on the job
            if (t.nation() == null || t.dimension() != Level.OVERWORLD) continue;
            int want = TownData.get(server).state(t.id()).workers(Labour.EXPLORE), out = 0;
            for (Party p : data.parties) if (p.town.equals(t.id()) && !p.recalled) out++;
            for (int i = data.parties.size() - 1; i >= 0 && out > want; i--) {
                Party p = data.parties.get(i);
                if (!p.town.equals(t.id()) || p.recalled) continue;
                p.recalled = true;
                p.way.clear();
                p.retry = 0;
                out--;
                data.setDirty();
            }
            for (; out < want; out++) {
                Party back = null;                                         // one on the way home turns round
                for (Party p : data.parties) if (p.recalled && p.town.equals(t.id())) back = p;
                if (back != null) {
                    back.recalled = false;
                    back.way.clear();
                } else {
                    data.parties.add(setOut(t, now));
                }
                data.setDirty();
            }
            countAway(server, data.parties, t);
        }
        for (Party p : new ArrayList<>(data.parties)) {
            TownRecord t = world.town(p.town).orElse(null);
            if (t == null || t.nation() == null) {                         // the town is gone
                remove(level, data, p);
                continue;
            }
            // (a survey the server was stopped in the middle of starts again)
            if (now >= p.arrives && !surveys.containsKey(p.id)) arrived(server, data, t, p, now);
            if (data.parties.contains(p)) show(level, t, p, now);
        }
    }

    private static void remove(ServerLevel level, Explorers data, Party p) {
        drop(level, p);
        data.parties.remove(p);
        data.setDirty();
    }

    private static void arrived(MinecraftServer server, Explorers data, TownRecord t, Party p, long now) {
        if (p.retry > now) return;
        ExploredLand seen = known(server, t.nation());
        long here = cell(p.tx, p.tz), home = cell(t.centre().getX(), t.centre().getZ());
        if (!p.recalled && !seen.has(here) && land(here)) {                // new land: stop and survey it
            p.doing = WAITING;
            if (surveys.size() >= SURVEYS || server.getAverageTickTimeNanos() > 45_000_000L) return;
            for (Survey o : surveys.values()) if (o.cell == here) return;  // another explorer is at it
            Survey s = new Survey(here);
            for (int z = 0; z < CELL; z++) {
                for (int x = 0; x < CELL; x++) {
                    ChunkPos c = new ChunkPos(ChunkPos.getX(here) * CELL + x, ChunkPos.getZ(here) * CELL + z);
                    s.waiting.add(c);
                    server.overworld().getChunkSource().addRegionTicket(TICKET, c, 0, c);
                }
            }
            surveys.put(p.id, s);
            p.doing = SURVEYING;
            data.setDirty();
            return;
        }
        if (p.focus != null && !p.reached && here == p.focus) {
            p.reached = true;
            p.way.clear();
            tell(server, t, "Your explorer from " + t.name() + " has reached the place you picked and explores the land around it.");
        }
        if (p.way.isEmpty() && !plan(server, data, t, p, seen, here, home, now)) return;
        long next = p.way.removeLong(0);
        walk(p, mid(ChunkPos.getX(next)), mid(ChunkPos.getZ(next)), land(here) && land(next) ? WALK : SAIL, now);
        data.setDirty();
    }

    /** where to go from here; false if they stay (nothing left to explore, or home again) */
    private static boolean plan(MinecraftServer server, Explorers data, TownRecord t, Party p, ExploredLand seen, long here, long home, long now) {
        boolean sea = port(server, t.id()) || !land(here);                 // never left standing in the sea
        LongArrayList way;
        if (p.recalled) {
            if (here == home) {
                if (Math.hypot(p.tx - t.centre().getX(), p.tz - t.centre().getZ()) > 4) {
                    walk(p, t.centre().getX(), t.centre().getZ(), WALK, now);
                    data.setDirty();
                } else {
                    remove(server.overworld(), data, p);
                    countAway(server, data.parties, t);
                }
                return false;
            }
            way = wayTo(here, home, sea);
            if (way == null) way = wayTo(here, home, true);
            if (way == null) {                                             // too far to find: they make their own way
                remove(server.overworld(), data, p);
                countAway(server, data.parties, t);
                return false;
            }
        } else if (p.focus != null && !p.reached) {
            long goal = p.focus;
            way = wayTo(here, goal, sea);
            if (way == null) {
                p.focus = null;
                tell(server, t, "Your explorer from " + t.name() + " found no way to the place you picked.");
                return false;
            }
        } else {
            LongOpenHashSet taken = new LongOpenHashSet();                 // where the others are headed
            for (Party o : data.parties)
                if (o != p && !o.recalled) taken.add(o.way.isEmpty() ? cell(o.tx, o.tz) : o.way.getLong(o.way.size() - 1));
            way = null;
            if (!p.region.isEmpty()) {
                LongArrayList all = Regions.cells(p.region);
                Long goal = nearest(all, here, sea, c -> !seen.has(c) && !taken.contains(c));
                if (goal != null) way = wayTo(here, goal, sea);
                if (way == null) {
                    boolean done = Regions.known(p.region, seen::has) >= 1;
                    if (!done && nearest(all, here, sea, c -> !seen.has(c)) != null) {       // the others have the last of it
                        p.doing = WAITING;
                        p.retry = now + 200;
                        return false;
                    }
                    tell(server, t, "Your explorer from " + t.name() + (done ? " has explored all of " : " has explored what can be reached of ")
                            + Regions.name(p.region).replaceFirst("^all of ", "") + ".");
                    p.region = "";
                    p.focus = here;                                        // and goes on from there
                    p.reached = true;
                }
            }
            if (way == null) way = way(here, c -> !seen.has(c) && !taken.contains(c) && land(c), p.focus != null ? p.focus : home, sea);
            if (way == null) {                                             // all seen that can be reached
                p.doing = WAITING;
                p.retry = now + RETRY;
                return false;
            }
        }
        p.way.addAll(way);
        return true;
    }

    private static void walk(Party p, int x, int z, double speed, long now) {
        p.fx = p.tx;
        p.fz = p.tz;
        p.tx = x;
        p.tz = z;
        p.departed = now;
        p.arrives = now + Math.max(20, Math.round(Math.hypot(p.tx - p.fx, p.tz - p.fz) / speed * 20));
        p.doing = WALKING;
    }

    // ---- the survey ------------------------------------------------------------------------------------
    private static void survey(MinecraftServer server, ServerLevel level) {
        if (surveys.isEmpty() || !server.isRunning()) return;
        Explorers data = get(server);
        long until = System.nanoTime() + 3_000_000L;                        // at most 3 ms a tick
        for (var it = surveys.entrySet().iterator(); it.hasNext(); ) {
            var en = it.next();
            Survey s = en.getValue();
            for (var w = s.waiting.iterator(); w.hasNext() && System.nanoTime() < until; ) {
                ChunkPos c = w.next();
                LevelChunk chunk = level.getChunkSource().getChunkNow(c.x, c.z);          // never waits for one still being read
                if (chunk == null) continue;
                draw(level, chunk, s);
                level.getChunkSource().removeRegionTicket(TICKET, c, 0, c);
                w.remove();
            }
            if (!s.waiting.isEmpty()) continue;
            it.remove();
            Party p = null;
            for (Party q : data.parties) if (q.id.equals(en.getKey())) p = q;
            TownRecord t = p == null ? null : OctoWorld.get(server).town(p.town).orElse(null);
            if (t == null || t.nation() == null) continue;
            known(server, t.nation()).add(s.cell, shaded(s));
            p.surveyed++;
            p.doing = WAITING;
            data.setDirty();
        }
    }

    /** a chunk's colours, as the world map draws them (client.worldmap.LiveTiles) */
    private static void draw(ServerLevel level, LevelChunk chunk, Survey s) {
        int ox = Math.floorMod(chunk.getPos().x, CELL) * 16, oz = Math.floorMod(chunk.getPos().z, CELL) * 16;
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int z = 0; z < 16; z++) {
            for (int x = 0; x < 16; x++) {
                int y = chunk.getHeight(Heightmap.Types.WORLD_SURFACE, x, z);
                pos.set(chunk.getPos().getMinBlockX() + x, y, chunk.getPos().getMinBlockZ() + z);
                MapColor c = chunk.getBlockState(pos).getMapColor(level, pos);
                if (c == MapColor.NONE && y > level.getMinBuildHeight()) {
                    pos.setY(y - 1);
                    c = chunk.getBlockState(pos).getMapColor(level, pos);
                }
                int i = (oz + z) * BLOCKS + ox + x;
                s.colour[i] = (byte) c.id;
                s.height[i] = y;
            }
        }
    }

    private static byte[] shaded(Survey s) {
        byte[] out = new byte[s.colour.length];
        for (int i = 0; i < out.length; i++) {
            MapColor c = MapColor.byId(s.colour[i] & 63);
            int north = i < BLOCKS ? s.height[i] : s.height[i - BLOCKS];
            MapColor.Brightness b = c == MapColor.WATER || s.height[i] == north ? MapColor.Brightness.NORMAL
                    : s.height[i] > north ? MapColor.Brightness.HIGH : MapColor.Brightness.LOW;
            out[i] = c == MapColor.NONE ? 0 : c.getPackedId(b);
        }
        return out;
    }

    // ---- in the world ----------------------------------------------------------------------------------
    /** while a player is near, the explorer is there in person */
    private static void show(ServerLevel level, TownRecord t, Party p, long now) {
        double[] at = p.at(now);
        int bx = (int) Math.floor(at[0]), bz = (int) Math.floor(at[1]);
        CitizenEntity e = walkers.get(p.id);
        if (e != null && e.isRemoved()) {
            walkers.remove(p.id);
            e = null;
        }
        boolean near = level.hasChunk(bx >> 4, bz >> 4)
                && level.players().stream().anyMatch(q -> Math.hypot(q.getX() - at[0], q.getZ() - at[1]) < 112);
        // they swim a river they come to, but nobody appears in the middle of one; over the sea they are aboard a ship
        if (near && (e == null || !land(cell(bx, bz)))) near = !water(level, bx, bz);
        if (!near) {
            drop(level, p);
            return;
        }
        if (e == null) {
            e = ModEntities.CITIZEN.get().create(level);
            if (e == null) return;
            String culture = TownData.get(level.getServer()).state(t.id()).style;
            Defs.Style style = Defs.STYLES.server().get(culture);
            e.setup(t.id(), culture, Math.floorMod(p.id.hashCode(), style == null ? 1 : Math.max(1, style.citizenSkins())));
            e.setExplorer(p.id);
            e.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.SPYGLASS));
            put(level, e, bx, bz);
            level.addFreshEntity(e);
            walkers.put(p.id, e);
        } else if (Math.hypot(e.getX() - at[0], e.getZ() - at[1]) > 20) {
            put(level, e, bx, bz);                                         // stuck behind a cliff: caught up
        }
        double left = Math.hypot(p.tx - at[0], p.tz - at[1]), f = left < 1 ? 0 : Math.min(1, 12 / left);
        int x = (int) Math.floor(at[0] + (p.tx - at[0]) * f), z = (int) Math.floor(at[1] + (p.tz - at[1]) * f);
        if (level.hasChunk(x >> 4, z >> 4)) e.assign(Labour.EXPLORE, new BlockPos(x, Ground.groundY(level, x, z), z));
    }

    private static void put(ServerLevel level, CitizenEntity e, int x, int z) {
        int y = water(level, x, z) ? level.getHeight(Heightmap.Types.WORLD_SURFACE, x, z) - 1 : Ground.groundY(level, x, z) + 1;
        e.moveTo(x + 0.5, y, z + 0.5, e.getYRot(), 0);
    }

    private static boolean water(ServerLevel level, int x, int z) {
        return !level.getFluidState(new BlockPos(x, level.getHeight(Heightmap.Types.WORLD_SURFACE, x, z) - 1, z)).isEmpty();
    }

    private static void drop(ServerLevel level, Party p) {
        CitizenEntity e = walkers.remove(p.id);
        if (e != null && !e.isRemoved()) e.discard();
    }

    /** killed out there (citizen.CitizenEntity): the job stands empty until the player fills it again */
    public static void killed(ServerLevel level, UUID explorer) {
        MinecraftServer server = level.getServer();
        Explorers data = get(server);
        walkers.remove(explorer);
        for (Party p : new ArrayList<>(data.parties)) {
            if (!p.id.equals(explorer)) continue;
            data.parties.remove(p);
            data.setDirty();
            OctoWorld.get(server).town(p.town).ifPresent(t -> {
                TownState st = TownData.get(server).state(t.id());
                if (!p.recalled) st.assigned.computeIfPresent(Labour.EXPLORE, (k, n) -> Math.max(0, n - 1));
                double[] at = p.at(level.getGameTime());
                tell(server, t, "An explorer from " + t.name() + " was killed near " + (int) at[0] + ", " + (int) at[1] + ".");
            });
        }
    }

    private static void tell(MinecraftServer server, TownRecord t, String msg) {
        for (ServerPlayer o : server.getPlayerList().getPlayers()) {
            if (!SettlementService.manages(server, o.getUUID(), t)) continue;
            OctoNetwork.feedback(o, Component.literal(msg));
            o.sendSystemMessage(Component.literal(msg));
        }
    }
}
