package dev.octocraft.town;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;

/**
 * Who works where. Every town job is a row with a number of places: each construction site, each production
 * line, gathering wood and stone, and the town's services (shops, schools: the buildings' "jobs" effect).
 * <p>
 * The player may fix the number of villagers on any job ({@link TownState#assigned}); fixed jobs are filled
 * first, in list order. Everyone left over is spread over the remaining ("auto") jobs one at a time, so a new
 * settlement of 4 puts one each on its site, wood, stone and services until the player says otherwise.
 * Villagers nobody employs are unemployed (unhappy).
 * <p>
 * The effect of the numbers: construction progress per site scales with its builders (a full crew lays one
 * block per build tick), gatherers bring logs and cobblestone into the stockpile, production lines run at
 * staffed/needed speed. Every job carries its own goods to and from the stockpile ({@link Hauling}): there is no
 * hauling job. The walking citizens go to their job's post ({@code Citizens}).
 * <p>
 * Construction priority (C19, {@link #HIGH}/{@link #NORMAL}/{@link #LOW} on a site, road or earthwork): high sites get
 * their full crews before anyone is spread; low sites get builders only once every other site has its crew; supplies
 * are fetched for high sites first ({@link Hauling#supplySites}).
 * <p>
 * Bonded workers (slavery, {@link TownState#enslaved}) are put only on plantations and mines ({@link #bondedWork}),
 * before the free workforce is spread; any left over stand idle.
 */
public final class Labour {
    /** builders a site can use; a full crew lays one block per build tick */
    public static final int BUILDERS_PER_SITE = 4, BUILDERS_PER_ROAD = 3;
    /** a railway gang lays this many blocks for a road crew's one, and its trolley brings as many loads at a time */
    public static final int TRACK_PACE = 4;

    /** is it a railway (a road with a track on it)? */
    public static boolean railway(PlacedRoad r) {
        Defs.Road d = Defs.ROADS.server().get(r.type);
        return d != null && d.track().isPresent();
    }

    /** gatherers the town's surroundings support, per resource */
    public static final int GATHERERS = 6;
    /** land richness bounds: every town can gather everything (poor land = half speed), rich land = double */
    public static final double POOR = 0.5, RICH = 2.0;

    public static final String WOOD = "gather:wood", STONE = "gather:stone", SERVICES = "services";
    /** going out to explore the country (world.Explorers): nobody does it until the player puts people on it */
    public static final String EXPLORE = "explore";
    public static final int EXPLORERS = 4;

    /** A raw material villagers gather. {@code perMinute}: items per gatherer per minute on average land. */
    public record Resource(String key, String label, Item item, double perMinute) {}

    public static final List<Resource> RESOURCES = List.of(
            new Resource(WOOD, "Fell timber", Items.OAK_LOG, 2),
            new Resource(STONE, "Quarry stone", Items.COBBLESTONE, 6),
            new Resource("gather:clay", "Dig clay", Items.CLAY_BALL, 4),
            new Resource("gather:sand", "Dig sand", Items.SAND, 6),
            new Resource("gather:iron", "Mine iron ore", Items.RAW_IRON, 1.5),
            new Resource("gather:food", "Forage, hunt and fish", Items.SWEET_BERRIES, 2));

    public enum Kind { BUILD, WORK, GATHER, SERVICES }

    /** One job row. {@code key}: "build:&lt;site id&gt;", "work:&lt;building id&gt;", "gather:wood|stone", "services". */
    public record Job(String key, String label, int capacity, Kind kind) {}

    public static String build(int siteId) { return "build:" + siteId; }

    /** construction priorities (C19) */
    public static final int HIGH = 1, NORMAL = 0, LOW = -1;

    /** the priority of the site, road or earthwork with this id (NORMAL if none) */
    public static int priority(TownState st, int id) {
        for (PlacedBuilding b : st.buildings) if (b.id == id) return b.priority;
        for (PlacedRoad r : st.roads) if (r.id == id) return r.priority;
        for (Earthwork w : st.works) if (w.id == id) return w.priority;
        return NORMAL;
    }

    /** a job's construction priority (NORMAL for anything that isn't building) */
    public static int priority(TownState st, Job j) {
        if (j.kind != Kind.BUILD) return NORMAL;
        try {
            return priority(st, Integer.parseInt(j.key.substring(j.key.indexOf(':') + 1)));
        } catch (NumberFormatException e) {
            return NORMAL;
        }
    }

    public static String work(int buildingId) { return "work:" + buildingId; }

    /** the town's jobs, in display (and fill) order (server side; the client gets them in the town sync) */
    public static List<Job> jobs(TownState st) {
        List<Job> out = new ArrayList<>();
        int services = 0;
        for (PlacedBuilding b : st.buildings) {
            BuildingTypes.Entry e = BuildingTypes.get(b.type).orElse(null);
            String name = b.label(e == null ? b.type.getPath() : e.type().name());
            if (!b.complete) {
                out.add(new Job(build(b.id), "Build " + name, BUILDERS_PER_SITE, Kind.BUILD));
                continue;
            }
            if (e == null) continue;
            if (b.damaged()) out.add(new Job(build(b.id), "Repair " + name, BUILDERS_PER_SITE, Kind.BUILD));
            else if (b.raising()) out.add(new Job(build(b.id), "Raise " + name, BUILDERS_PER_SITE, Kind.BUILD));
            services += (int) e.type().effect(TownStats.JOBS);
            e.type().production().ifPresent(p -> {
                int cap = Lines.capacity(b, p, st.tier);
                if (cap > 0) out.add(new Job(work(b.id), name, cap, Kind.WORK));
            });
            int crew = dev.octocraft.vehicle.Garrisons.crew(b.type);           // a defence work's garrison
            if (crew > 0) out.add(new Job(work(b.id), "Man the " + name, crew, Kind.WORK));
        }
        for (PlacedRoad r : st.roads) {
            if (r.complete || st.queuedBehind(r)) continue;     // a route's stretches are laid one after another
            Defs.Road road = Defs.ROADS.server().get(r.type);
            out.add(new Job(build(r.id), (r.pathway ? "Lay path: " : "Lay ") + (road == null ? r.type : road.name()), BUILDERS_PER_ROAD, Kind.BUILD));
        }
        for (Earthwork w : st.works)
            if (!w.complete) out.add(new Job(build(w.id), w.label(), Earthwork.CREW, Kind.BUILD));
        for (Resource r : RESOURCES) {
            double rich = st.richness.getOrDefault(r.key(), 1.0);
            String land = rich >= 1.4 ? " (rich land)" : rich <= 0.7 ? " (poor land)" : "";
            out.add(new Job(r.key(), r.label() + land, GATHERERS, Kind.GATHER));
        }
        out.add(new Job(EXPLORE, "Explore the country", EXPLORERS, Kind.GATHER));
        if (services > 0) out.add(new Job(SERVICES, "Services (shops, schools...)", services, Kind.SERVICES));
        return out;
    }

    /** a job bonded workers may be put on: the work of a plantation or a mine */
    public static boolean bondedWork(TownState st, Job j) {
        if (j.kind != Kind.WORK) return false;
        try {
            int id = Integer.parseInt(j.key.substring(j.key.indexOf(':') + 1));
            return st.building(id).map(b -> BONDED_TYPES.contains(b.type.getPath())).orElse(false);
        } catch (NumberFormatException e) {
            return false;
        }
    }

    /** building types bonded workers work in (their output bonus goes only there) */
    public static final java.util.Set<String> BONDED_TYPES = java.util.Set.of("plantation", "mine");

    /** fills {@link TownState#workers}: bonded workers on plantations and mines first, then the free population:
     *  fixed jobs first, then the rest spread round-robin */
    public static void allocate(TownState st, List<Job> jobs) {
        Map<String, Integer> w = new LinkedHashMap<>();
        st.assigned.keySet().removeIf(k -> jobs.stream().noneMatch(j -> j.key.equals(k)));   // finished sites
        // bonded workers: plantations and mines only, spread one at a time
        int bonded = st.enslaved;
        List<Job> fields = new ArrayList<>(jobs.stream().filter(j -> bondedWork(st, j)).toList());
        while (bonded > 0 && !fields.isEmpty()) {
            for (var it = fields.iterator(); it.hasNext() && bonded > 0; ) {
                Job j = it.next();
                int n = w.getOrDefault(j.key, 0);
                if (n >= j.capacity) {
                    it.remove();
                    continue;
                }
                w.put(j.key, n + 1);
                bonded--;
            }
        }
        st.bondedWorking = st.enslaved - bonded;
        int free = Math.max(0, workforce(st) - st.away);          // explorers called back are still walking home
        for (Job j : jobs) {
            Integer fixed = st.assigned.get(j.key);
            if (fixed == null) continue;
            int have = w.getOrDefault(j.key, 0);
            int n = Math.max(0, Math.min(Math.min(fixed, j.capacity) - have, free));
            w.put(j.key, have + n);
            free -= n;
        }
        List<Job> auto = new ArrayList<>(jobs.stream().filter(j -> !st.assigned.containsKey(j.key) && !EXPLORE.equals(j.key)).toList());
        List<Job> done = new ArrayList<>(auto.stream().filter(j -> enough(st, j)).toList());
        auto.removeAll(done);
        // high-priority sites: full crews first
        for (var it = auto.iterator(); it.hasNext() && free > 0; ) {
            Job j = it.next();
            if (priority(st, j) <= NORMAL) continue;
            int have = w.getOrDefault(j.key, 0);
            int n = Math.max(0, Math.min(j.capacity - have, free));
            w.put(j.key, have + n);
            free -= n;
            it.remove();
        }
        // an automated town: building, services and the goods it is short of before everything else
        if (st.automate && !st.autoWanted.isEmpty()) {
            List<Job> first = new ArrayList<>(auto.stream().filter(j -> st.autoWanted.contains(j.key)
                    || j.kind == Kind.SERVICES || j.kind == Kind.BUILD && priority(st, j) == NORMAL).toList());
            while (free > 0 && !first.isEmpty())
                for (var it = first.iterator(); it.hasNext() && free > 0; ) {
                    Job j = it.next();
                    int n = w.getOrDefault(j.key, 0);
                    if (n >= j.capacity) { it.remove(); continue; }
                    w.put(j.key, n + 1);
                    free--;
                }
        }
        // the rest one at a time, round and round; a low-priority site skips its turn while another site is short
        // of builders (it still gets people before they'd stand idle)
        java.util.Set<String> low = new java.util.HashSet<>();
        for (Job j : auto) if (priority(st, j) < NORMAL) low.add(j.key);
        while (free > 0 && !auto.isEmpty()) {
            boolean sitesShort = false;
            for (Job j : auto) if (j.kind == Kind.BUILD && !low.contains(j.key) && w.getOrDefault(j.key, 0) < j.capacity) sitesShort = true;
            boolean gave = false;
            for (var it = auto.iterator(); it.hasNext() && free > 0; ) {
                Job j = it.next();
                int n = w.getOrDefault(j.key, 0);
                if (n >= j.capacity) {
                    it.remove();
                    continue;
                }
                if (sitesShort && low.contains(j.key)) continue;
                w.put(j.key, n + 1);
                free--;
                gave = true;
            }
            if (!gave && !sitesShort) break;
        }
        // last the jobs with nothing to do: enough of what they make is in stock
        while (free > 0 && !done.isEmpty()) {
            for (var it = done.iterator(); it.hasNext() && free > 0; ) {
                Job j = it.next();
                int n = w.getOrDefault(j.key, 0);
                if (n >= j.capacity) {
                    it.remove();
                    continue;
                }
                w.put(j.key, n + 1);
                free--;
            }
        }
        st.workers = w;
    }

    /** a job with nothing to do: the stock ledger has enough of all it makes */
    private static boolean enough(TownState st, Job j) {
        if (j.kind == Kind.GATHER) {
            for (Resource r : RESOURCES) if (r.key().equals(j.key)) return st.full(TownState.key(r.item()));
            return false;
        }
        if (j.kind != Kind.WORK) return false;
        for (PlacedBuilding b : st.buildings) {
            if (!work(b.id).equals(j.key)) continue;
            var p = BuildingTypes.get(b.type).flatMap(e -> e.type().production()).orElse(null);
            if (p == null) return false;
            List<Lines.Active> act = Lines.active(b, p, st.tier);
            return !act.isEmpty() && act.stream().allMatch(a -> a.line().held);
        }
        return false;
    }

    /** share of the people who take a job: everyone (the user's wish, 2026-12-15; it was 90%, and the rest looked idle).
     *  Only heavy conscription laws keep some at home. */
    public static double WORKFORCE_BASE = 1;

    /** the free people who take a job (bonded workers are put to work apart, see {@link #allocate}) */
    public static int workforce(TownState st) {
        double share = Math.max(0.4, Math.min(1, WORKFORCE_BASE + st.law(dev.octocraft.world.law.Mod.WORKFORCE)));
        return (int) Math.round(st.population * share);
    }

    /** gatherers' output for one second, carried to the stockpile by the gatherers themselves (see {@link Hauling#gatherRate}) */
    public static void gather(TownState st, net.minecraft.core.BlockPos centre, int reach) {
        st.gatherStatus = "";
        double pace = Food.workFactor(st) * Math.max(0.2, 1 + st.law(dev.octocraft.world.law.Mod.RESOURCE_OUTPUT));
        for (Resource r : RESOURCES) {
            double perSecond = Hauling.gatherRate(st, centre, reach, st.workers(r.key()),
                    r.perMinute() * st.richness.getOrDefault(r.key(), 1.0) * pace);
            if (st.full(TownState.key(r.item()))) {
                if (st.workers(r.key()) > 0) st.gatherStatus = "Enough " + new net.minecraft.world.item.ItemStack(r.item()).getHoverName().getString().toLowerCase(java.util.Locale.ROOT)
                        + " in stock (the ledger's limit)";
                continue;
            }
            st.gatherAcc.put(r.key(), gatherOne(st, st.gatherAcc.getOrDefault(r.key(), 0.0), perSecond, r.item()));
        }
    }

    /**
     * Surveys the town's land (a sample of loaded columns) and sets how rich it is in each resource: trees for
     * timber, bare rock for stone, water and wet ground for clay, sand and deserts for sand, hills and mountains
     * for iron. Unloaded land keeps the last survey. Never below {@link #POOR}, so any site can start.
     */
    public static void survey(net.minecraft.server.level.ServerLevel level, dev.octocraft.world.TownRecord town, TownState st) {
        int n = 0, trees = 0, rock = 0, wet = 0, sand = 0;
        int minY = Integer.MAX_VALUE, maxY = Integer.MIN_VALUE, hills = 0;
        var rnd = level.random;
        java.util.List<net.minecraft.world.level.ChunkPos> land = new java.util.ArrayList<>(town.claims());
        if (land.isEmpty()) return;
        for (int i = 0; i < 96; i++) {
            var c = land.get(rnd.nextInt(land.size()));
            if (!level.hasChunk(c.x, c.z)) continue;
            int x = c.getMinBlockX() + rnd.nextInt(16), z = c.getMinBlockZ() + rnd.nextInt(16);
            int top = level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, x, z) - 1;
            int ground = Ground.groundY(level, x, z);
            var pos = new net.minecraft.core.BlockPos(x, top, z);
            var s = level.getBlockState(pos);
            var g = level.getBlockState(new net.minecraft.core.BlockPos(x, ground, z));
            var biome = level.getBiome(pos);
            n++;
            if (s.is(net.minecraft.tags.BlockTags.LOGS) || s.is(net.minecraft.tags.BlockTags.LEAVES)) trees++;
            if (g.is(net.minecraft.tags.BlockTags.BASE_STONE_OVERWORLD) || g.is(net.minecraft.world.level.block.Blocks.GRAVEL)) rock++;
            if (!level.getFluidState(pos).isEmpty() || g.is(net.minecraft.world.level.block.Blocks.CLAY)
                    || g.is(net.minecraft.world.level.block.Blocks.MUD) || biome.is(net.minecraft.tags.BiomeTags.IS_RIVER)
                    || biome.is(net.minecraft.world.level.biome.Biomes.SWAMP) || biome.is(net.minecraft.world.level.biome.Biomes.MANGROVE_SWAMP)) wet++;
            if (g.is(net.minecraft.tags.BlockTags.SAND) || g.is(net.minecraft.world.level.block.Blocks.SANDSTONE)
                    || biome.is(net.minecraft.tags.BiomeTags.IS_BEACH) || biome.is(net.minecraft.world.level.biome.Biomes.DESERT)) sand++;
            if (biome.is(net.minecraft.tags.BiomeTags.IS_MOUNTAIN) || biome.is(net.minecraft.tags.BiomeTags.IS_HILL)) hills++;
            minY = Math.min(minY, ground);
            maxY = Math.max(maxY, ground);
        }
        if (n < 16) return;                                         // too little loaded to judge
        double relief = Math.min(1, (maxY - minY) / 40.0);          // rugged land: ore near the surface
        st.richness.put(WOOD, scale(trees / (double) n, 0.35));
        st.richness.put(STONE, scale(rock / (double) n, 0.25));
        st.richness.put("gather:clay", scale(wet / (double) n, 0.15));
        st.richness.put("gather:sand", scale(sand / (double) n, 0.15));
        st.richness.put("gather:iron", scale(Math.max(hills / (double) n, relief), 0.4));
        st.richness.put("gather:food", scale((trees + wet) / (double) n, 0.4));    // woods, rivers and marsh feed foragers
    }

    /** share of land with the resource -> richness: 0 = poor, {@code typical} = average (1.0), twice that = rich */
    private static double scale(double share, double typical) {
        return Math.max(POOR, Math.min(RICH, POOR + (1 - POOR) * share / typical));
    }

    private static double gatherOne(TownState st, double acc, double perSecond, Item item) {
        if (perSecond <= 0) return 0;
        acc += perSecond;
        int whole = (int) acc;
        if (whole > 0) {
            int added = st.add(item, whole);
            st.produced(TownState.key(item), added);
            if (added < whole) {
                st.gatherStatus = "Stockpile full: gatherers wait";
                return 0;
            }
            acc -= whole;
        }
        return acc;
    }

    private Labour() {}
}
