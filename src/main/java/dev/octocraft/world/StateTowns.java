package dev.octocraft.world;

import dev.octocraft.OctoConfig;
import dev.octocraft.Octocraft;
import dev.octocraft.town.BuildingTemplate;
import dev.octocraft.town.BuildingType;
import dev.octocraft.town.BuildingTypes;
import dev.octocraft.town.Defs;
import dev.octocraft.town.Deposits;
import dev.octocraft.town.Ground;
import dev.octocraft.town.ItemReq;
import dev.octocraft.town.Labour;
import dev.octocraft.town.Levels;
import dev.octocraft.town.Lines;
import dev.octocraft.town.PlacedBuilding;
import dev.octocraft.town.PlacedRoad;
import dev.octocraft.town.Placement;
import dev.octocraft.town.TownData;
import dev.octocraft.town.TownService;
import dev.octocraft.town.TownState;
import dev.octocraft.town.TownStats;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

/**
 * The town side of an AI governor ({@link StateAi}): what a town should build next, on which site, and what its
 * workshops should make. It orders through the same rules as a player ({@link TownService}, {@link Placement}): the
 * villagers fetch the materials and build, and nothing is made from nothing.
 * <p>To get a product it works back through the recipes: a line that makes it, the goods that line takes, the workshops
 * that make those ({@link #provide}), down to what the villagers gather or the land's deposits give.
 */
final class StateTowns {
    private StateTowns() {}

    /** seconds before a kind of building is tried again in a town with no site for it */
    private static final int NO_SITE_RETRY = 900;
    /** the stock of a product the governor is content with */
    private static final int ENOUGH = 120;
    /** what every town's people gather by hand ({@link Labour#RESOURCES}) */
    private static final Set<String> GATHERED = new HashSet<>();

    static { for (var r : Labour.RESOURCES) GATHERED.add(TownState.key(r.item())); }

    private record Source(BuildingTypes.Entry entry, BuildingType.Production production, BuildingType.Recipe recipe) {}

    /** one thing to do: set a line of a standing building to a product, or put up a building (which then makes it) */
    private record Step(PlacedBuilding building, int line, String recipe, BuildingTypes.Entry build, String why) {}

    private static Map<ResourceLocation, BuildingTypes.Entry> indexed;
    private static final Map<String, List<Source>> MAKERS = new HashMap<>();
    /** town id + building path -> game time before which it isn't tried again */
    private static final Map<String, Long> NO_SITE = new HashMap<>();

    static void clear() {
        WANTS.clear(); NO_SITE.clear(); indexed = null; }

    /** item key -> every recipe that makes it */
    private static Map<String, List<Source>> makers() {
        if (indexed != BuildingTypes.server()) {
            MAKERS.clear();
            indexed = BuildingTypes.server();
            for (var e : indexed.values()) {
                if (!e.type().placeable() || e.type().landmark()) continue;
                e.type().production().ifPresent(p -> {
                    for (BuildingType.Recipe r : p.selectable() ? p.recipes() : List.of(p.fixed()))
                        for (ItemReq out : r.outputs().keySet())
                            for (Item i : out.items()) MAKERS.computeIfAbsent(TownState.key(i), k -> new ArrayList<>()).add(new Source(e, p, r));
                });
            }
        }
        return MAKERS;
    }

    // ------------------------------------------------------------------------------------------- the town's next work

    /** one look at a town: develops it, sets its workshops, orders at most one building. Returns what it is about. */
    static String run(MinecraftServer server, WorldSnapshot w, Nation n, Charter c, TownRecord t, List<String> arms, long day) {
        TownState st = TownData.get(server).state(t.id());
        ServerLevel level = server.getLevel(t.dimension());
        if (level == null || st.stats == null) return "";
        st.autoSupply = TownState.AUTO_ALLIES;                            // it draws on its partners' stores and opens its own
        if (TownService.develop(server, t) == null) {
            c.note(day, t.name() + " is now a " + t.tier().displayName().toLowerCase() + ".");
            return t.name() + ": raised to a " + t.tier().displayName().toLowerCase();
        }
        priorities(st);
        hands(n, t, st);
        int sites = 0;
        String first = null;
        for (PlacedBuilding b : st.buildings)
            if (!b.complete) { sites++; if (first == null) first = name(b.type); }
        for (PlacedRoad r : st.roads) if (!r.complete && !r.pathway) sites++;
        // lines are set at any time; building waits its turn
        Step s = next(server, w, n, c, t, st, level, arms, sites, true);
        if (s != null && s.building != null) {
            String err = Lines.set(s.building, production(s.building), s.line, s.recipe, t.tier(), n.culture);
            if (err == null) {
                TownService.recompute(st);
                TownService.sync(server, t, st);
                c.note(day, t.name() + "'s " + name(s.building.type).toLowerCase() + " turns to " + product(s.building, s.recipe) + ": " + s.why + ".");
            }
            return t.name() + ": " + s.why;
        }
        int most = t.tier().ordinal() == 0 ? st.population >= 16 ? 2 : 1 : t.tier().ordinal() == 1 ? 2 : 3;
        if (sites >= most) return t.name() + ": building " + (first == null ? "a road" : "a " + first.toLowerCase());
        if (mainStreet(server, t, st)) { c.note(day, t.name() + " lays out its main street."); return t.name() + ": laying out its street"; }
        if (s == null) {
            SettlementTier up = t.tier().next();
            Defs.Level lv = up == null ? null : Defs.LEVELS.server().get(up.getSerializedName());
            String lacks = lv == null || c.aim(Charter.Aim.GROWTH) == 0 ? null : TownService.missingForLevel(st, lv, BuildingTypes.server(), Defs.SUPPLIES.server());
            PlacedBuilding up1 = raisable(w, n, st);                  // nothing to build: its workshops go up a level
            if (up1 != null) {
                TownService.raise(up1);
                c.note(day, t.name() + " raises its " + name(up1.type).toLowerCase() + " to level " + Levels.name(up1.level + 1) + ".");
                return t.name() + ": raising its " + name(up1.type).toLowerCase();
            }
            return t.name() + (lacks == null ? ": content for now" : ": to become a " + up.displayName().toLowerCase() + " it lacks " + lacks);
        }
        return order(server, w, n, c, t, st, level, s, day);
    }

    /** a workshop that can go up a level with what the town has in store; null: none, or one is under way */
    private static PlacedBuilding raisable(WorldSnapshot w, Nation n, TownState st) {
        PlacedBuilding best = null;
        for (PlacedBuilding b : st.buildings) {
            if (b.levelTo > b.level) return null;
            if (b.paused || b.staffed <= 0 || TownService.levelRefusal(w, n, b) != null) continue;
            var e = BuildingTypes.get(b.type);
            if (e.isEmpty() || b.level == 1 && st.stockpile.getOrDefault("minecraft:coal", 0) < 30) continue;
            boolean has = true;
            for (var m : Levels.cost(e.get().type(), b.level + 1).entrySet()) {
                Defs.Supply s = supply(m.getKey());
                if (s != null && st.supply(s) < m.getValue()) { has = false; break; }
            }
            if (has && (best == null || b.level < best.level)) best = b;
        }
        return best;
    }

    private static String order(MinecraftServer server, WorldSnapshot w, Nation n, Charter c, TownRecord t, TownState st, ServerLevel level, Step s, long day) {
        long now = server.overworld().getGameTime();
        String key = t.id() + "/" + s.build.id().getPath() + "/" + s.recipe;
        Spot spot = site(level, w, n, t, st, s.build, s.recipe);
        if (spot == null) {
            NO_SITE.put(key, now + NO_SITE_RETRY * 20L);
            NO_SITE.put(t.id() + "/" + s.build.id().getPath(), now + NO_SITE_RETRY * 20L / (s.recipe.isEmpty() ? 1 : 4));
            return t.name() + ": no site for a " + s.build.type().name().toLowerCase();
        }
        var err = TownService.placeBuilding(server, t, s.build.id(), spot.variant, spot.origin, spot.rot);
        if (err != null) {
            NO_SITE.put(key, now + NO_SITE_RETRY * 20L);
            return t.name() + ": can't build a " + s.build.type().name().toLowerCase() + " (" + err.getString() + ")";
        }
        PlacedBuilding b = st.buildings.getLast();
        if (!s.recipe.isEmpty() && b.type.equals(s.build.id()))
            s.build.type().production().ifPresent(p -> { if (p.selectable()) Lines.set(b, p, 0, s.recipe, t.tier(), n.culture); });
        c.note(day, t.name() + " begins a " + s.build.type().name().toLowerCase() + ": " + s.why + ".");
        return t.name() + ": building a " + s.build.type().name().toLowerCase() + ", " + s.why;
    }

    /** who works where: a hungry town puts its people on food first; a small one doesn't dig what nobody needs yet */
    private static void hands(Nation n, TownRecord t, TownState st) {
        TownStats s = st.stats;
        int all = Labour.workforce(st);
        boolean hungry = st.hunger > 0 || s.food < Math.max(1, s.foodPerMinute) * 8;
        st.assigned.clear();
        if (hungry && all > 0) {
            int forage = Math.min(Labour.GATHERERS, Math.max(1, all / 3)), left = all - forage;
            st.assigned.put("gather:food", forage);
            for (PlacedBuilding b : st.buildings) {
                if (!b.complete || left <= 0 || !BuildingTypes.get(b.type).map(e -> e.type().category().equals("food")).orElse(false)) continue;
                BuildingType.Production p = production(b);
                if (p == null) continue;
                int k = Math.min(left, Math.max(1, Math.min(p.workers(), (all - forage + 1) / 2)));
                st.assigned.put(Labour.work(b.id), k);
                left -= k;
            }
        }
        if (!hungry && s.food > Math.max(1, s.foodPerMinute) * 40) st.assigned.put("gather:food", 0);   // the larder is full
        for (String g : List.of("gather:clay", "gather:sand", "gather:iron")) {
            String item = g.endsWith("clay") ? "minecraft:clay_ball" : g.endsWith("sand") ? "minecraft:sand" : "minecraft:raw_iron";
            int have = st.stockpile.getOrDefault(item, 0);
            boolean bricks = g.endsWith("clay") && st.hunger <= 0 && have < 40 && t.tier().ordinal() == 0 && st.population >= 16
                    && st.supply(supply("brick")) < 100;                 // it can't grow into a town without, nor get more land to farm
            if (bricks) { st.assigned.put(g, Math.max(1, all / 10)); continue; }
            if (hungry || have > 300 || st.population < 12 && have > 40) st.assigned.put(g, 0);
            else if (st.population < 12) st.assigned.put(g, 1);
        }
        // timber and stone: enough hands for what the sites wait for, none when the stores are full of it
        Map<String, Integer> need = dev.octocraft.logistics.LogisticsService.remainingNeeds(st);
        var up = t.tier().next();
        Defs.Level lv = up == null ? null : Defs.LEVELS.server().get(up.getSerializedName());       // and for the town's next level
        if (lv != null && st.population >= lv.population() * 0.6) lv.cost().forEach((k, v) -> need.merge(k, v, Integer::sum));
        int spare = Math.max(1, (all - st.assigned.values().stream().mapToInt(Integer::intValue).sum()) / 2);
        for (String g : List.of(Labour.STONE, Labour.WOOD)) {
            boolean wood = g.equals(Labour.WOOD);
            Defs.Supply s1 = supply(wood ? "wood" : "stone");
            int have = s1 == null ? 0 : st.supply(s1), want = need.getOrDefault(wood ? "wood" : "stone", 0);
            if (have > (wood ? 2400 : 600) + want) st.assigned.put(g, 0);
            else if (have < want + (wood ? 120 : 60)) {
                int k = Math.max(1, Math.min(Labour.GATHERERS, spare));
                st.assigned.put(g, k);
                spare = Math.max(1, spare - k);
                if (n != null && want > have && st.richness.getOrDefault(g, 1.0) <= 0.7)      // bare land: bought from those who have it
                    want(n, wood ? "minecraft:oak_log" : "minecraft:cobblestone", want - have);
            }
        }
        for (PlacedRoad r : st.roads) if (r.pathway && !r.complete) r.priority = Labour.LOW;      // footpaths when there is nothing better to do
    }

    /** the food first when people go hungry: the builders' hands back to the farms by way of the sites' priority */
    private static void priorities(TownState st) {
        for (PlacedBuilding b : st.buildings) {
            if (b.complete) continue;
            var e = BuildingTypes.get(b.type);
            boolean food = e.isPresent() && e.get().type().category().equals("food");
            if (food && b.priority <= 0) b.priority = 1;
        }
    }

    /** what the town needs most, the first need that can be met */
    private static Step next(MinecraftServer server, WorldSnapshot w, Nation n, Charter c, TownRecord t, TownState st, ServerLevel level,
                             List<String> arms, int sites, boolean build) {
        Ctx x = new Ctx(server, w, n, t, st);
        TownStats s = st.stats;
        int free = Math.max(0, (int) (Labour.workforce(st) - s.employed));
        // food for a quarter of an hour, by what the fields and foragers bring in against what is eaten
        int eat = Math.max(1, s.foodPerMinute);
        // (its first farm early, hungry or not: fields want more room than a grown settlement has left)
        int farms = count(st, "farm", "fishery", "estancia");
        if (s.food < eat * 12 && farms < 1 + st.population / 14 || farms == 0 && st.population >= 8 && pending(st, "farm", "fishery", "estancia") == 0) {
            Step f = food(x);
            if (f != null) return f;
        }
        // workshops at a stand for want of their goods, and idle lines
        Step fix = supplyChain(x);
        if (fix != null && fix.building != null) return fix;
        // homes for the next people; a settlement with people enough to be raised sees to its next level first
        var up = t.tier().next();
        Defs.Level ul = up == null ? null : Defs.LEVELS.server().get(up.getSerializedName());
        boolean enough = ul != null && c.aim(Charter.Aim.GROWTH) > 0 && st.population >= ul.population() * 1.4;
        // (where few come of themselves, beds stand ready for settlers the overlord sends)
        if (st.population >= s.housing - (s.happiness < 50 ? 5 : 1) && pendingHousing(st) == 0 && (!enough || sites > 0)) {
            Step h = x.build(st.supply(supply("brick")) >= 130 && t.tier().ordinal() > 0 ? "workers_housing" : "timber_cottages", "homes for " + st.population + " people");
            if (h == null) h = x.build("timber_cottages", "homes for " + st.population + " people");
            if (h != null) return h;
        }
        if (fix != null) return fix;
        // the next level's buildings, the goods it costs
        var tier = t.tier().next();
        Defs.Level lv = tier == null || c.aim(Charter.Aim.GROWTH) == 0 ? null : Defs.LEVELS.server().get(tier.getSerializedName());
        List<Scored> want = new ArrayList<>();
        if (lv != null && st.population >= lv.population() * 0.6) {
            for (var b : lv.buildings().entrySet()) {
                long have = st.buildings.stream().filter(q -> q.type.equals(b.getKey())).count();
                if (have < b.getValue()) want.add(new Scored(x.build(b.getKey().getPath(), "needed to become a " + tier.displayName().toLowerCase()), 5 + 2 * c.aim(Charter.Aim.GROWTH)));
            }
            for (var g : lv.cost().entrySet()) want.add(new Scored(x.material(g.getKey(), g.getValue(), "for the town's next level"), 4 + 2 * c.aim(Charter.Aim.GROWTH)));
        }
        // the needs that cost the town the most happiness
        for (int i = 0; i < TownStats.NEEDS.size() && i < s.needCover.length; i++) {
            TownStats.Need need = TownStats.NEEDS.get(i);
            boolean glum = s.happiness < 53;                              // (below 50 nobody comes to live here, however few they are)
            if (need.types().isEmpty() || s.needCover[i] >= 80 || st.population < TownStats.EXPECT_FROM && !glum) continue;
            double worth = (need.bonus() + need.malus() * TownStats.expectation(st.population)) * (1 - s.needCover[i] / 100.0);
            for (String type : serving(need)) {
                Step b = x.build(type, need.label().toLowerCase() + " for the people");
                if (b != null) { want.add(new Scored(b, worth * (glum ? 2 : 0.7) + c.aim(Charter.Aim.GROWTH))); break; }
            }
        }
        if (s.needCover.length > 1 && s.needCover[1] < 60 && st.population >= 16) want.add(new Scored(variety(x), 4 + c.aim(Charter.Aim.FARMS)));
        // work for idle hands, by the charter's aims; nothing new while there is no one to man it
        if (free >= 5 || st.population >= 14 && s.jobless <= -6) {
            if (c.aim(Charter.Aim.FARMS) > 0) want.add(new Scored(deposit(x), 3.0 * c.aim(Charter.Aim.FARMS) / (1 + count(st, "mine", "plantation", "camp"))));
            if (c.aim(Charter.Aim.INDUSTRY) > 0) for (String item : List.of("minecraft:iron_ingot", "minecraft:brick", "octocraft:cloth", "minecraft:glass"))
                want.add(new Scored(x.product(item, ENOUGH * c.aim(Charter.Aim.INDUSTRY), "industry"), 2.5 * c.aim(Charter.Aim.INDUSTRY) / (1 + count(st, "works", "foundry", "mill"))));
            if (c.aim(Charter.Aim.TRADE) > 0) {
                if (count(st, "supply_depot") == 0) want.add(new Scored(x.build("supply_depot", "wagons for trade"), 3.0 * c.aim(Charter.Aim.TRADE)));
                if (count(st, "port") == 0 && coastal(level, t)) want.add(new Scored(x.build("port", "a harbour for trade"), 2.5 * c.aim(Charter.Aim.TRADE)));
                if (count(st, "trading_house") == 0) want.add(new Scored(x.build("trading_house", "trade"), 2.0 * c.aim(Charter.Aim.TRADE)));
            }
        }
        if (c.aim(Charter.Aim.ARMY) > 0 && st.population >= 16) {
            // (no more beds than the people could fill: ground is short, and canteens and kitchens need it)
            int beds = Math.min(REGIMENT, Math.max(8, st.population / 3));
            if (s.barracks < beds && pending(st, "small_barracks", "barracks") == 0) want.add(new Scored(x.build("small_barracks", "quarters for its troops"), 3.0 * c.aim(Charter.Aim.ARMY) + (w.atWar(n.id) || s.barracks == 0 ? 8 : 0)));      // the first while there is still a site for it
            for (String a : arms) {
                int nl = a.indexOf('=');
                want.add(new Scored(x.product(a.substring(0, nl), Integer.parseInt(a.substring(nl + 1)), "to arm its troops"), 2.2 * c.aim(Charter.Aim.ARMY)));
            }
        }
        if (c.aim(Charter.Aim.DEFENCE) > 0 && st.population >= (w.atWar(n.id) ? 18 : 40)) {
            int have = count(st, "blockhouse", "rifle_pits", "redan", "gun_battery", "martello_tower");
            if (have < c.aim(Charter.Aim.DEFENCE) * (w.atWar(n.id) ? 2 : 1)) {
                String type = have % 2 == 0 ? "blockhouse" : t.tier().ordinal() > 0 ? "gun_battery" : "rifle_pits";
                want.add(new Scored(x.build(type, "the town's defence"), 2.0 * c.aim(Charter.Aim.DEFENCE) + (w.atWar(n.id) ? 6 : 0)));
            }
        }
        want.removeIf(q -> q.step == null);
        want.sort((p, q) -> Double.compare(q.score, p.score));
        for (Scored q : want) if (q.step.building != null || build) return q.step;
        return null;
    }

    /** beds a militia regiment takes, with a few to spare: no use building quarters for fewer */
    private static final int REGIMENT = 40;

    private record Scored(Step step, double score) {}

    /** the buildings that serve a need, the plainest first */
    private static List<String> serving(TownStats.Need need) {
        List<String> out = new ArrayList<>();
        for (String s : List.of("park", "pub", "workers_canteen", "church", "market", "clinic", "police_station", "school")) if (need.types().contains(s)) out.add(s);
        for (String s : need.types()) if (!out.contains(s)) out.add(s);
        return out;
    }

    // ------------------------------------------------------------------------------------------- goods

    /** a town's means, looked up once a step */
    private static final class Ctx {
        final MinecraftServer server;
        final WorldSnapshot w;
        final Nation n;
        final TownRecord t;
        final TownState st;
        final long now;

        Ctx(MinecraftServer server, WorldSnapshot w, Nation n, TownRecord t, TownState st) {
            this.server = server; this.w = w; this.n = n; this.t = t; this.st = st;
            now = server.overworld().getGameTime();
        }

        boolean mayBuild(BuildingTypes.Entry e, String recipe) {
            BuildingType ty = e.type();
            if (!ty.placeable() || ty.minTier().ordinal() > t.tier().ordinal()) return false;
            if (ty.unique() && st.buildings.stream().anyMatch(b -> b.type.equals(e.id()))) return false;
            if (NO_SITE.getOrDefault(t.id() + "/" + e.id().getPath() + "/" + recipe, 0L) > now) return false;
            if (!recipe.isEmpty() && !dev.octocraft.world.tech.TechService.allowed(w, n, "recipe:" + recipe)) return false;
            return Placement.nationRules(t, st, BuildingTypes.server(), e, w) == null;
        }

        /** put up a building, or first see to the materials it takes that nobody here makes */
        Step build(String path, String why) { return build(path, "", why, new HashSet<>()); }

        Step build(String path, String recipe, String why, Set<String> seen) {
            var e = BuildingTypes.get(Octocraft.id(path));
            if (e.isEmpty() || !mayBuild(e.get(), recipe)) return null;
            if (pending(st, path) > 0) return null;                       // one of a kind at a time
            for (var g : e.get().type().cost().entrySet()) {
                Step m = material(g.getKey(), g.getValue(), "for a " + e.get().type().name().toLowerCase(), seen);
                if (m == BLOCKED) return null;
                if (m != null) return m;
            }
            return new Step(null, 0, recipe, e.get(), why);
        }

        Step material(String id, int units, String why) { Step s = material(id, units, why, new HashSet<>()); return s == BLOCKED ? null : s; }

        /** null: the supply is at hand or on its way; a step to get it; {@link #BLOCKED}: no way to get it here */
        Step material(String id, int units, String why, Set<String> seen) {
            Defs.Supply s = supply(id);
            if (s == null || st.supply(s) >= units) return null;
            String item = switch (id) {
                case "brick" -> "minecraft:brick";
                case "glass" -> "minecraft:glass";
                case "metal" -> "minecraft:iron_ingot";
                case "luxury" -> "octocraft:cigars";
                default -> null;                                          // timber, stone and food are gathered
            };
            return item == null ? null : provide(this, item, why, seen, 0);
        }

        Step product(String item, int enough, String why) {
            if (st.stockpile.getOrDefault(item, 0) >= enough) return null;
            Step s = provide(this, item, why, new HashSet<>(), 0);
            if (s == BLOCKED) want(n, item, enough - st.stockpile.getOrDefault(item, 0));
            return s == BLOCKED ? null : s;
        }
    }

    /** what each state's towns need and can't make, for its orders on the exchange ({@link Market#governor}) */
    private static final Map<java.util.UUID, Map<String, Integer>> WANTS = new HashMap<>();

    private static void want(Nation n, String item, int amount) {
        if (amount > 0) WANTS.computeIfAbsent(n.id, k -> new LinkedHashMap<>()).merge(item, Math.min(400, amount), Math::max);
    }

    /** the list since the last call, with food when the first town runs short; the next one starts afresh */
    static Map<String, Integer> wants(Nation n, TownState first) {
        Map<String, Integer> l = WANTS.remove(n.id);
        if (l == null) l = new LinkedHashMap<>();
        if (first.hunger > 0 || first.stats.food < Math.max(1, first.stats.foodPerMinute) * 6) l.put("minecraft:bread", 60);
        return l;
    }

    private static final Step BLOCKED = new Step(null, 0, "", null, "");

    /**
     * the next thing to do to have {@code item} made in this town. Null: it is being made and has what it needs (or it is
     * gathered by hand); {@link #BLOCKED}: it can't be had here.
     */
    private static Step provide(Ctx x, String item, String why, Set<String> seen, int depth) {
        if (GATHERED.contains(item)) return null;
        if (depth > 5 || !seen.add(item)) return BLOCKED;
        TownState st = x.st;
        String label = "to make " + TownState.item(item).getDescription().getString().toLowerCase();
        // already made here: is it short of anything?
        for (PlacedBuilding b : st.buildings) {
            BuildingType.Production p = production(b);
            if (p == null) continue;
            for (Lines.Active a : Lines.active(b, p, x.t.tier())) {
                if (!makes(a.recipe(), item)) continue;
                if (!b.complete) return null;                             // on its way
                return inputs(x, a.recipe(), why.isEmpty() ? label : why, seen, depth);
            }
        }
        // on its way from another town by the supply lines? the logistics see to it; here the choice of a workshop
        Step best = null;
        double cost = Double.MAX_VALUE;
        for (Source s : makers().getOrDefault(item, List.of())) {
            if (!usable(x, s)) continue;
            double k = cost(x, s, seen, depth);
            if (k >= cost) continue;
            Step st1 = open(x, s, why.isEmpty() ? label : why, seen);
            if (st1 == null || st1 == BLOCKED) continue;
            best = st1;
            cost = k;
        }
        if (best == null) return BLOCKED;
        return best;
    }

    private static boolean makes(BuildingType.Recipe r, String item) {
        for (ItemReq q : r.outputs().keySet()) if (q.matches(TownState.item(item))) return true;
        return false;
    }

    /** a step to fill the first of a recipe's inputs that is short and that nobody makes; null when all are seen to */
    private static Step inputs(Ctx x, BuildingType.Recipe r, String why, Set<String> seen, int depth) {
        for (var in : r.inputs().entrySet()) {
            int have = 0;
            for (var e : x.st.stockpile.entrySet()) if (in.getKey().matches(TownState.item(e.getKey()))) have += e.getValue();
            if (have >= in.getValue() * 6) continue;
            Step best = BLOCKED;
            for (Item i : in.getKey().items()) {
                Step s = provide(x, TownState.key(i), why, new HashSet<>(seen), depth + 1);
                if (s == null) { best = null; break; }
                if (s != BLOCKED && best == BLOCKED) best = s;
            }
            if (best == BLOCKED) {                                        // it can't be made here: perhaps it can be bought
                want(x.n, TownState.key(in.getKey().items().getFirst()), in.getValue() * 12);
                return have > 0 ? null : BLOCKED;
            }
            if (best != null) return best;
        }
        return null;
    }

    /** how hard a recipe is to run here: 0 with everything at hand, more for every workshop still missing */
    private static double cost(Ctx x, Source s, Set<String> seen, int depth) {
        double k = hasRoom(x, s) ? 0 : 2;
        if (s.recipe.deposit().isPresent()) k += 0.5;
        for (var in : s.recipe.inputs().entrySet()) {
            double least = 50;
            for (Item i : in.getKey().items()) least = Math.min(least, itemCost(x, TownState.key(i), seen, depth + 1));
            k += least;
        }
        return k;
    }

    private static double itemCost(Ctx x, String item, Set<String> seen, int depth) {
        if (GATHERED.contains(item) || x.st.stockpile.getOrDefault(item, 0) >= 40) return 0;
        if (depth > 4 || seen.contains(item)) return 50;
        Set<String> s2 = new HashSet<>(seen);
        s2.add(item);
        double least = 50;
        for (Source s : makers().getOrDefault(item, List.of())) {
            if (!usable(x, s) || s.entry.type().minTier().ordinal() > x.t.tier().ordinal()) continue;
            for (PlacedBuilding b : x.st.buildings)
                if (b.type.equals(s.entry.id())) for (Lines.Active a : Lines.active(b, s.production, x.t.tier())) if (a.recipe().id().equals(s.recipe.id())) return 0;
            least = Math.min(least, 1 + cost(x, s, s2, depth));
        }
        return least;
    }

    /** may the nation work this: its culture and its technologies */
    private static boolean usable(Ctx x, Source s) {
        return s.entry.type().allowedFor(x.n.culture) && dev.octocraft.world.tech.TechService.allowed(x.w, x.n, "recipe:" + s.recipe.id());
    }

    private static boolean hasRoom(Ctx x, Source s) { return freeLine(x, s) != null; }

    /** a standing building of the recipe's kind with a line open for it: {building, line} */
    private static Object[] freeLine(Ctx x, Source s) {
        for (PlacedBuilding b : x.st.buildings) {
            if (!b.complete || !b.type.equals(s.entry.id()) || !s.production.selectable()) continue;
            if (s.recipe.deposit().isPresent() && richness(b, s.recipe.deposit().get()) <= 0) continue;
            for (int i = 0; i < s.production.lineCount(); i++) {
                if (!Lines.unlocked(s.production, i, x.t.tier())) continue;
                BuildingType.Recipe r = s.production.recipe(b.line(i).recipe);
                if (r == null || idle(x, r)) return new Object[] {b, i};
            }
        }
        return null;
    }

    /** a line whose goods are piled up, or that has nothing to work with and nobody here to bring it, is free for other work */
    private static boolean idle(Ctx x, BuildingType.Recipe r) {
        int least = Integer.MAX_VALUE;
        for (ItemReq q : r.outputs().keySet()) {
            int have = 0;
            for (var e : x.st.stockpile.entrySet()) if (q.matches(TownState.item(e.getKey()))) have += e.getValue();
            least = Math.min(least, have);
        }
        return least > ENOUGH * 4;
    }

    private static Step open(Ctx x, Source s, String why, Set<String> seen) {
        Object[] line = freeLine(x, s);
        Step in = inputs(x, s.recipe, why, seen, seen.size());
        if (in == BLOCKED) return BLOCKED;
        if (line != null) return new Step((PlacedBuilding) line[0], (int) line[1], s.recipe.id(), null, why);
        // a new workshop: only with people to work it
        if (s.entry.type().deposit().isPresent() || s.recipe.deposit().isPresent()) {
            String res = s.entry.type().deposit().orElseGet(() -> s.recipe.deposit().orElse(""));
            if (nearestDeposit(x, res) == null) return BLOCKED;
        }
        Step b = x.build(s.entry.id().getPath(), s.recipe.id(), why, seen);
        return b == null ? BLOCKED : b;
    }

    /** lines that stand idle for want of an input somebody here could make */
    private static Step supplyChain(Ctx x) {
        for (PlacedBuilding b : x.st.buildings) {
            BuildingType.Production p = production(b);
            if (p == null || !b.complete || b.paused) continue;
            for (Lines.Active a : Lines.active(b, p, x.t.tier())) {
                if (idle(x, a.recipe())) continue;
                Step s = inputs(x, a.recipe(), "goods for the " + name(b.type).toLowerCase(), new HashSet<>(), 0);
                if (s != null && s != BLOCKED) return s;
            }
        }
        return null;
    }

    private static Step food(Ctx x) {
        Step fish = coastal(x.server.overworld(), x.t) && count(x.st, "fishery") == 0 ? x.build("fishery", "fish", "food for the people", new HashSet<>()) : null;
        if (fish != null) return fish;
        Object[] farm = null;
        for (Source s : makers().getOrDefault("minecraft:potato", List.of())) if (s.entry.id().getPath().equals("farm")) farm = freeLine(x, s);
        if (farm != null) return new Step((PlacedBuilding) farm[0], (int) farm[1], "potato", null, "food for the people");
        return x.build("farm", "potato", "food for the people", new HashSet<>());
    }

    /** another kind of food than those eaten lately */
    private static Step variety(Ctx x) {
        for (String[] f : new String[][] {{"minecraft:bread"}, {"octocraft:cheese"}, {"minecraft:beef"}, {"minecraft:chicken"}, {"octocraft:porridge"}, {"octocraft:cornbread"}}) {
            if (x.st.eaten.getOrDefault(f[0], 0.0) > 0.5 || x.st.stockpile.getOrDefault(f[0], 0) > 20) continue;
            Step s = x.product(f[0], 40, "a better table");
            if (s != null) return s;
        }
        return null;
    }

    /** the best deposit on the nation's land near the town not worked yet */
    private static Step deposit(Ctx x) {
        String best = null;
        double rich = 0;
        for (String res : Deposits.DEFS.server().keySet()) {
            double[] d = dev.octocraft.world.tech.TechService.sees(x.w, x.n, res) ? nearestDeposit(x, res) : null;
            if (d == null || d[2] <= rich || worked(x, res)) continue;
            Source s = digs(x, res);
            if (s == null || !x.mayBuild(s.entry, s.recipe.id())) continue;
            rich = d[2];
            best = res;
        }
        if (best == null) return null;
        Source s = digs(x, best);
        return x.build(s.entry.id().getPath(), s.recipe.id(), Deposits.DEFS.server().get(best).name().toLowerCase() + " lies nearby", new HashSet<>());
    }

    private static Source digs(Ctx x, String res) {
        for (var l : makers().values())
            for (Source s : l)
                if (s.recipe.deposit().isPresent() && s.recipe.deposit().get().equals(res) && s.recipe.inputs().isEmpty() && s.entry.type().needsWater() <= 0
                        && s.entry.type().minTier().ordinal() <= x.t.tier().ordinal() && usable(x, s)) return s;
        return null;
    }

    private static boolean worked(Ctx x, String res) {
        for (PlacedBuilding b : x.st.buildings) {
            BuildingType.Production p = production(b);
            if (p != null) for (Lines.Active a : Lines.active(b, p, x.t.tier())) if (a.recipe().deposit().isPresent() && a.recipe().deposit().get().equals(res)) return true;
        }
        return false;
    }

    /** {x, z, richness} of the richest spot of a resource on the nation's land by the town, or null */
    private static double[] nearestDeposit(Ctx x, String res) {
        BlockPos c = x.t.centre();
        double[] best = null;
        double reach = Math.min(OctoConfig.RURAL_BUILD_RANGE.get(), 160);
        for (double r = 24; r <= reach; r += 16)
            for (int a = 0, k = (int) Math.max(8, r / 6); a < k; a++) {
                int px = c.getX() + (int) (Math.cos(a * Math.PI * 2 / k) * r), pz = c.getZ() + (int) (Math.sin(a * Math.PI * 2 / k) * r);
                if (!x.n.id.equals(x.w.claims.get(ChunkPos.asLong(px >> 4, pz >> 4)))) continue;
                double q = Deposits.richness(res, px, pz, false);
                if (q > 0.15 && (best == null || q > best[2] + 0.2)) best = new double[] {px, pz, q};
            }
        return best;
    }

    private static double richness(PlacedBuilding b, String res) {
        var e = BuildingTypes.get(b.type).orElse(null);
        if (e == null) return 0;
        var box = b.template(e).box(b.origin, b.rotation);
        return Deposits.richness(res, (box.minX() + box.maxX()) / 2.0, (box.minZ() + box.maxZ()) / 2.0, false);
    }

    // ------------------------------------------------------------------------------------------- sites

    private record Spot(BlockPos origin, Rotation rot, int variant) {}

    /**
     * a place for a building: near the town hall, facing it, a lane's width from its neighbours; on a deposit for what is
     * dug or grown on one; with its front to the water for a port or a fishery. Null if there is none.
     */
    private static Spot site(ServerLevel level, WorldSnapshot w, Nation n, TownRecord t, TownState st, BuildingTypes.Entry e, String recipe) {
        BuildingType ty = e.type();
        var types = BuildingTypes.server();
        Placement.Land land = Placement.land(level, c -> n.id.equals(w.claims.get(c.toLong())));
        int variant = Math.floorMod((int) (t.id().getLeastSignificantBits() >>> 3) + st.nextBuildingId, Math.max(1, e.variantCount(st.style)));
        var p = ty.production().orElse(null);
        if (p != null && p.selectable() && p.recipe(recipe) != null && p.recipe(recipe).design() >= 0) variant = Math.floorMod(p.recipe(recipe).design(), Math.max(1, e.variantCount(st.style)));
        BuildingTemplate tpl = e.template(st.style, variant);
        int half = Math.max(tpl.sizeX, tpl.sizeZ) / 2;
        BlockPos c = t.centre();
        double from = 10 + half, to = Math.min(t.tier().claimRadius * 16 + 8 - half, 120);
        String res = ty.deposit().orElse(p != null && p.recipe(recipe) != null ? p.recipe(recipe).deposit().orElse(null) : null);
        BlockPos about = c;
        if (res != null) {
            double[] d = nearestDeposit(new Ctx(level.getServer(), w, n, t, st), res);
            if (d == null) return null;
            about = BlockPos.containing(d[0], 0, d[1]);
            from = 0;
            to = 60;
        } else if (ty.production().isPresent() && !ty.category().equals("services")) from += 14;       // workshops and fields stand further out
        List<BoundingBox> taken = new ArrayList<>();
        for (PlacedBuilding b : st.buildings) {
            var be = types.get(b.type);
            if (be != null) taken.add(b.template(be).box(b.origin, b.rotation));
        }
        int checks = 0;
        for (double r = from; r <= to && checks < 70; r += 6) {
            int k = Math.max(1, (int) (r * 2 * Math.PI / 9));
            int turn = Math.floorMod(st.nextBuildingId * 7, k);
            for (int i = 0; i < k && checks < 70; i++) {
                double a = (i + turn) * Math.PI * 2 / k;
                int px = about.getX() + (int) Math.round(Math.cos(a) * r), pz = about.getZ() + (int) Math.round(Math.sin(a) * r);
                if (!(ty.national() ? n.id.equals(w.claims.get(ChunkPos.asLong(px >> 4, pz >> 4))) : t.claims(new ChunkPos(px >> 4, pz >> 4)))) continue;
                Direction face = Math.abs(px - c.getX()) > Math.abs(pz - c.getZ()) ? (px > c.getX() ? Direction.WEST : Direction.EAST) : (pz > c.getZ() ? Direction.NORTH : Direction.SOUTH);
                Rotation rot = TownService.rotationFacing(face);
                BoundingBox flat = tpl.box(tpl.originCentredOn(new BlockPos(px, 0, pz), rot), rot);
                if (crowded(flat, taken, 4)) continue;
                level.getChunk(flat.minX() >> 4, flat.minZ() >> 4);
                level.getChunk(flat.maxX() >> 4, flat.maxZ() >> 4);
                boolean wet = land.water(px, pz);
                if (ty.needsWater() > 0) {
                    if (!shore(land, px, pz, half)) continue;
                    for (Rotation rr : Rotation.values()) {
                        checks++;
                        Spot s = attempt(level, t, st, types, e, variant, tpl, px, pz, rr, land);
                        if (s != null) return s;
                    }
                    continue;
                }
                if (wet) continue;
                int y0 = Ground.groundY(level, px, pz);
                if (Math.abs(Ground.groundY(level, flat.minX(), flat.minZ()) - y0) > 6 || Math.abs(Ground.groundY(level, flat.maxX(), flat.maxZ()) - y0) > 6) continue;
                checks++;
                Spot s = attempt(level, t, st, types, e, variant, tpl, px, pz, rot, land);
                if (s != null) return s;
            }
        }
        return null;
    }

    private static Spot attempt(ServerLevel level, TownRecord t, TownState st, Map<ResourceLocation, BuildingTypes.Entry> types, BuildingTypes.Entry e,
                                int variant, BuildingTemplate tpl, int x, int z, Rotation rot, Placement.Land land) {
        int y = Ground.padY(level, tpl, x, z, rot, level.getSeaLevel());
        BlockPos origin = tpl.originCentredOn(new BlockPos(x, y, z), rot);
        return Placement.site(t, st, types, e, variant, origin, rot, land) == null ? new Spot(origin, rot, variant) : null;
    }

    private static boolean crowded(BoundingBox b, List<BoundingBox> taken, int lane) {
        for (BoundingBox o : taken)
            if (b.minX() - lane <= o.maxX() && b.maxX() + lane >= o.minX() && b.minZ() - lane <= o.maxZ() && b.maxZ() + lane >= o.minZ()) return true;
        return false;
    }

    /** land and water within the building's reach of a spot */
    private static boolean shore(Placement.Land land, int x, int z, int half) {
        int wet = 0, dry = 0;
        for (int dx = -half; dx <= half; dx += Math.max(1, half / 2))
            for (int dz = -half; dz <= half; dz += Math.max(1, half / 2)) if (land.water(x + dx, z + dz)) wet++; else dry++;
        return wet > 0 && dry > 0;
    }

    private static final Map<UUID, Boolean> COAST = new HashMap<>();

    private static boolean coastal(ServerLevel level, TownRecord t) {
        return COAST.computeIfAbsent(t.id(), k -> {
            for (ChunkPos c : t.claims()) if (Seas.isOpenSea(level, c.x, c.z)) return true;
            return false;
        });
    }

    /** two streets crossing before the town hall, laid once, so the houses have something to stand along */
    private static boolean mainStreet(MinecraftServer server, TownRecord t, TownState st) {
        for (PlacedRoad r : st.roads) if (!r.pathway) return false;
        if (st.buildings.size() < 2 || st.buildings.size() > 8) return false;
        String key = t.id() + "/street";
        long now = server.overworld().getGameTime();
        if (NO_SITE.getOrDefault(key, 0L) > now) return false;
        var hall = st.buildings.getFirst();
        var e = BuildingTypes.get(hall.type).orElse(null);
        if (e == null) return false;
        BoundingBox b = hall.template(e).box(hall.origin, hall.rotation);
        Direction front = hall.rotation.rotate(Direction.SOUTH);
        String type = Defs.ROADS.server().containsKey("gravel_road") ? "gravel_road" : "dirt_road";
        for (Direction d : new Direction[] {front, front.getClockWise(), front.getCounterClockWise(), front.getOpposite()}) {
            int cx = (b.minX() + b.maxX()) / 2, cz = (b.minZ() + b.maxZ()) / 2;
            int out = (d.getAxis() == Direction.Axis.X ? b.getXSpan() : b.getZSpan()) / 2 + 4;
            int x = cx + d.getStepX() * out, z = cz + d.getStepZ() * out;
            Direction along = d.getClockWise();
            for (int len : new int[] {28, 18}) {
                server.overworld().getChunk(x >> 4, z >> 4);
                if (TownService.placeRoad(server, t, type, x - along.getStepX() * len, z - along.getStepZ() * len, x + along.getStepX() * len, z + along.getStepZ() * len, 3) == null) return true;
            }
        }
        NO_SITE.put(key, now + NO_SITE_RETRY * 20L);
        return false;
    }

    // ------------------------------------------------------------------------------------------- small things

    private static Defs.Supply supply(String id) { return Defs.SUPPLIES.server().get(id); }

    private static BuildingType.Production production(PlacedBuilding b) { return BuildingTypes.get(b.type).flatMap(e -> e.type().production()).orElse(null); }

    private static String name(ResourceLocation type) { return BuildingTypes.get(type).map(e -> e.type().name()).orElse(type.getPath()); }

    private static String product(PlacedBuilding b, String recipe) {
        var p = production(b);
        var r = p == null ? null : p.recipe(recipe);
        return r == null ? recipe.replace('_', ' ') : r.label().toLowerCase();
    }

    static int count(TownState st, String... paths) {
        int k = 0;
        for (PlacedBuilding b : st.buildings) for (String p : paths) if (b.type.getPath().equals(p)) k++;
        return k;
    }

    private static int pending(TownState st, String... paths) {
        int k = 0;
        for (PlacedBuilding b : st.buildings) if (!b.complete) for (String p : paths) if (b.type.getPath().equals(p)) k++;
        return k;
    }

    private static int pendingHousing(TownState st) {
        int k = 0;
        for (PlacedBuilding b : st.buildings)
            if (!b.complete && BuildingTypes.get(b.type).map(e -> e.type().effect(TownStats.HOUSING) > 0).orElse(false)) k++;
        return k;
    }

    /** {product -> what is short of it} the arms a regiment's bill asks for, as "item=amount" */
    static List<String> bill(Map<String, Integer> equipment, TownState st) {
        Map<String, Integer> out = new LinkedHashMap<>();
        equipment.forEach((k, v) -> { if (st.stockpile.getOrDefault(k, 0) < v) out.put(k, v); });
        return out.entrySet().stream().map(e -> e.getKey() + "=" + e.getValue()).toList();
    }
}
