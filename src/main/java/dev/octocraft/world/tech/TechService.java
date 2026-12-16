package dev.octocraft.world.tech;

import dev.octocraft.network.OctoNetwork;
import dev.octocraft.town.BuildingType;
import dev.octocraft.town.BuildingTypes;
import dev.octocraft.town.ItemReq;
import dev.octocraft.town.PlacedBuilding;
import dev.octocraft.town.PlacedRoad;
import dev.octocraft.town.TownData;
import dev.octocraft.town.TownState;
import dev.octocraft.war.ArmyQuality;
import dev.octocraft.war.Division;
import dev.octocraft.war.navy.Fleet;
import dev.octocraft.world.Council;
import dev.octocraft.world.Nation;
import dev.octocraft.world.OctoWorld;
import dev.octocraft.world.OctoWorldData;
import dev.octocraft.world.Relation;
import dev.octocraft.world.TownRecord;
import dev.octocraft.world.WorldSnapshot;
import dev.octocraft.world.diplo.Agreement;
import dev.octocraft.world.diplo.AgreementType;
import dev.octocraft.world.law.Mod;
import dev.octocraft.world.season.Calendar;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;

/**
 * What a nation knows and may therefore use, and its research (docs/TECH_TREE.md). Every lock in the mod asks
 * {@link #allowed}, so the tree being on, off ({@link WorldSnapshot#techOn}) or held at an age can't be answered in two ways.
 */
public final class TechService {
    /** technologies a nation may line up */
    public static final int QUEUE = 8;
    /** points a nation with a capital makes without any school, and the people taught who make one point a day */
    private static final double BASE = 2, TAUGHT_PER_POINT = 20;
    /** days of points kept while nothing is being researched */
    private static final double BANK_DAYS = 10;

    /**
     * Is the tech tree part of the game? Taken out on 16 December 2026: every nation plays with what 0.3 had, nobody sees,
     * researches or makes anything later, whatever the saved world says. The code and what nations had learned are kept.
     */
    public static final boolean TREE = false;

    /** a new world starts with the tree on (the older automatic tests play without it) */
    public static boolean startOn = TREE;

    private TechService() {}

    // ---- what is known ---------------------------------------------------------------------------------------
    /** the last year whose technologies may be used in this world */
    public static int lastYear(WorldSnapshot s) {
        if (s.techAge.isEmpty()) return Integer.MAX_VALUE;
        try { return Tech.Age.valueOf(s.techAge).until; } catch (IllegalArgumentException e) { return Integer.MAX_VALUE; }
    }

    /** a native people: outside the tree */
    private static boolean outside(Nation n) { return n.homeland.length > 0 || n.culture != null && n.culture.startsWith("native"); }

    /** has it learned this itself, or does the nation it serves know it? */
    public static boolean knows(WorldSnapshot s, Nation n, Tech t) {
        if (t.start || n.techs.contains(t.id)) return true;
        UUID over = n.charter == null ? null : s.overlordOf(n.id);
        Nation o = over == null ? null : s.nations.get(over);
        return o != null && o != n && o.techs.contains(t.id);
    }

    /** may this nation (null: people without one) use {@code key}, e.g. "recipe:rifle"? */
    public static boolean allowed(WorldSnapshot s, Nation n, String key) {
        List<Tech> by = TechTree.givers(key);
        if (by.isEmpty()) return true;
        boolean had = !s.techOn || n != null && (outside(n) || !n.techGiven);      // the mod as it was before the tree
        int last = lastYear(s);
        for (Tech t : by) {
            if (had ? t.had : n == null ? t.start : t.year <= last && knows(s, n, t)) return true;
        }
        return false;
    }

    /** a thing only the tech tree brings, while the tree isn't in the game: not shown at all */
    public static boolean gone(String key) {
        List<Tech> by = TREE ? List.of() : TechTree.givers(key);
        return !by.isEmpty() && by.stream().noneMatch(t -> t.had);
    }

    /** does this nation know what {@code resource} is worth? Until then its fields aren't on its map and can't be worked */
    public static boolean sees(WorldSnapshot s, Nation n, String resource) { return allowed(s, n, "resource:" + resource); }

    /** null: allowed; else what to tell the player */
    public static String refusal(WorldSnapshot s, Nation n, String key, String what) {
        if (s == null || allowed(s, n, key)) return null;
        Tech t = TechTree.givers(key).getFirst();
        if (!TREE) return what + ": not in the game";
        if (!s.techOn || t.year > lastYear(s)) return what + ": not in this world yet";
        return what + " needs the technology " + t.title;
    }

    /** the share this nation's technologies add to {@code m} */
    public static double mod(WorldSnapshot s, Nation n, Mod m) {
        if (!s.techOn || outside(n)) return 0;
        double v = 0;
        int last = lastYear(s);
        for (Tech t : TechTree.all().values()) {
            Double d = t.mods.get(m);
            if (d != null && t.year <= last && knows(s, n, t)) v += d;
        }
        return v;
    }

    /** the arms its regiments are really issued: muskets and smoothbores until it knows the rifle */
    public static ArmyQuality issue(WorldSnapshot s, Nation n, ArmyQuality q) {
        if (s == null || n == null || q.arms() == ArmyQuality.Arms.OLD || allowed(s, n, "recipe:rifle")) return q;
        return new ArmyQuality(q.training(), ArmyQuality.Arms.OLD, q.strength());
    }

    // ---- research --------------------------------------------------------------------------------------------
    public static int slots(WorldSnapshot s, Nation n) {
        return 1 + (n.techs.contains("university") ? 1 : 0) + (n.techs.contains("laboratory") ? 1 : 0);
    }

    /** null: it can be researched now; else why not */
    public static String blocker(WorldSnapshot s, Nation n, Tech t) {
        if (!s.techOn) return "Research is resting in this world";
        if (n.techs.contains(t.id) || t.start) return "Known";
        if (t.coming) return "Comes in a later update";
        if (t.year > lastYear(s)) return "Past the age this world is held at";
        for (String need : t.needs) if (!knowsSelf(n, need)) return "Needs " + TechTree.get(need).title;
        return null;
    }

    private static boolean knowsSelf(Nation n, String id) { return TechTree.get(id).start || n.techs.contains(id); }

    /** friends who know it already (three count) */
    public static int abroad(WorldSnapshot s, Nation n, Tech t) {
        int k = 0;
        for (Nation o : s.nations.values()) {
            if (o == n || !o.techs.contains(t.id)) continue;
            boolean friend = s.relation(n.id, o.id) == Relation.ALLIANCE;
            if (!friend) for (Agreement a : s.agreements)
                if (a.between(n.id, o.id) && (a.type() == AgreementType.TRADE_AGREEMENT || a.type() == AgreementType.SUBJECT)) { friend = true; break; }
            if (friend && ++k == 3) break;
        }
        return k;
    }

    /** points it takes in {@code year}: 15% dearer for each year ahead of its time, 5% cheaper for each year after (to half) */
    public static double cost(WorldSnapshot s, Nation n, Tech t, int year) {
        double plain = (60 + 6 * (t.year - Calendar.START_YEAR)) * Calendar.yearDays() / 26.0;
        int ahead = t.year - year;
        double time = ahead > 0 ? 1 + 0.15 * ahead : Math.max(0.5, 1 + 0.05 * ahead);
        return plain * time * (1 - 0.1 * abroad(s, n, t));
    }

    /** points a day from one town's schools */
    private static double schools(WorldSnapshot s, TownRecord town, TownState st) {
        if (st.hunger > 0 || s.occupations.containsKey(town.id())) return 0;
        double seats = 0;
        for (PlacedBuilding b : st.buildings) if (b.complete && !b.paused && b.type.getPath().equals("school")) seats += 150;
        return Math.min(seats, st.population) / TAUGHT_PER_POINT;
    }

    private static double perDay(MinecraftServer server, WorldSnapshot s, Nation n) {
        double v = n.capital == null ? 0 : BASE;
        TownData td = TownData.get(server);
        for (TownRecord t : OctoWorld.get(server).towns()) if (n.id.equals(t.nation())) v += schools(s, t, td.state(t.id()));
        double share = 1;
        if (n.techs.contains("compulsory_schooling")) share += 0.25;
        if (n.techs.contains("laboratory")) share += 0.25;
        return v * share;
    }

    /** {@code days} of research for every nation; called by LawService's minute, which saves and syncs */
    public static void tick(MinecraftServer server, WorldSnapshot s, double days) {
        int year = Calendar.of(server.overworld().getDayTime()).year();
        dev.octocraft.town.Deposits.year = year;
        if (!s.techOn) return;
        for (Nation n : s.nations.values()) if (!outside(n) && !n.techGiven) grant(server, s, n);
        for (Nation n : s.nations.values()) if (!outside(n)) n.researchPerDay = perDay(server, s, n);
        for (Nation n : s.nations.values()) {                           // a state under another adds a third of its own
            UUID over = outside(n) || n.charter == null ? null : s.overlordOf(n.id);
            Nation o = over == null ? null : s.nations.get(over);
            if (o != null) { o.researchPerDay += n.researchPerDay / 3; n.researchPerDay = 0; }
        }
        for (Nation n : s.nations.values()) if (!outside(n)) work(server, s, n, n.researchPerDay * days, year);
    }

    private static void work(MinecraftServer server, WorldSnapshot s, Nation n, double points, int year) {
        double left = points + n.researchBank;
        n.researchBank = 0;
        for (int guard = 0; guard < 64 && left > 1e-6; guard++) {
            List<Tech> now = n.researching.stream().map(TechTree::get).filter(t -> t != null && blocker(s, n, t) == null).limit(slots(s, n)).toList();
            if (now.isEmpty()) break;
            double each = left / now.size();
            left = 0;
            for (Tech t : now) {
                double have = n.research.getOrDefault(t.id, 0.0) + each, cost = cost(s, n, t, year);
                if (have < cost) { n.research.put(t.id, have); continue; }
                left += have - cost;                                    // what is over goes to the next
                learn(server, n, t);
            }
        }
        n.researchBank = Math.min(left, Math.max(BASE, n.researchPerDay) * BANK_DAYS);
    }

    private static void learn(MinecraftServer server, Nation n, Tech t) {
        n.techs.add(t.id);
        String seen = t.gives.stream().filter(k -> k.startsWith("resource:")).map(k -> dev.octocraft.town.Deposits.DEFS.server().get(k.substring(9)))
                .filter(java.util.Objects::nonNull).map(d -> d.name().toLowerCase(java.util.Locale.ROOT)).collect(java.util.stream.Collectors.joining(" and "));
        n.research.remove(t.id);
        n.researching.remove(t.id);
        dev.octocraft.war.DivisionTemplate drawn = dev.octocraft.war.Formations.drawnUp(n, t.id);   // a new pattern among the army's designs
        if (drawn != null) {
            WorldSnapshot w = OctoWorldData.get(server).state;
            long own = w.templates.stream().filter(x -> x.nation.equals(n.id)).count();
            if (own < dev.octocraft.war.ArmyService.MAX_TEMPLATES && w.templates.stream().noneMatch(x -> x.nation.equals(n.id) && (x.id.equals(drawn.id) || x.name.equals(drawn.name)))) w.templates.add(drawn);
        }
        for (ServerPlayer p : server.getPlayerList().getPlayers())
            if (n.members.contains(p.getUUID())) OctoNetwork.feedback(p, Component.literal("New technology: " + t.title + ". " + t.what
                    + (seen.isEmpty() ? "" : " The world map now shows " + seen + " (Resources).")));
    }

    /** a player starts, lines up or takes off a technology */
    public static void choose(ServerPlayer p, String id) {
        OctoWorldData data = OctoWorldData.get(p.server);
        WorldSnapshot s = data.state;
        Nation n = s.nationOf(p.getUUID());
        Tech t = TechTree.get(id);
        if (n == null || t == null) return;
        if (!n.may(p.getUUID(), Council.Power.LAWS)) { OctoNetwork.feedback(p, Component.translatable("msg.octocraft.leader_only")); return; }
        if (!n.researching.remove(id)) {
            // what it still needs is lined up before it
            Set<String> chain = new java.util.LinkedHashSet<>();
            chain(n, t, chain);
            String why = null;
            for (String c : chain) {
                Tech x = TechTree.get(c);
                if (x.coming || x.year > lastYear(s) || !s.techOn) { why = (x == t ? "" : x.title + ": ") + blocker(s, n, x); break; }
            }
            if (n.techs.contains(id) || t.start) why = "Known";
            chain.removeAll(n.researching);
            if (why == null && n.researching.size() + chain.size() > QUEUE) why = "At most " + QUEUE + " technologies can be lined up";
            if (why != null) { OctoNetwork.feedback(p, Component.literal(t.title + ": " + why)); return; }
            n.researching.addAll(chain);
        } else {
            n.researching.removeIf(q -> { Set<String> c = new HashSet<>(); chain(n, TechTree.get(q), c); return c.contains(id); });
        }
        data.setDirty();
        OctoNetwork.syncAll(p.server);
    }

    /** {@code t} and everything unknown it needs, the first needed first */
    private static void chain(Nation n, Tech t, Set<String> out) {
        if (t == null || knowsSelf(n, t.id) || out.contains(t.id)) return;
        for (String need : t.needs) chain(n, TechTree.get(need), out);
        out.add(t.id);
    }

    // ---- worlds older than the tree --------------------------------------------------------------------------
    /** once for each nation: the technologies behind everything it owns, and what those need */
    static void grant(MinecraftServer server, WorldSnapshot s, Nation n) {
        Set<String> keys = new HashSet<>(), items = new HashSet<>();
        TownData td = TownData.get(server);
        for (TownRecord town : OctoWorld.get(server).towns()) {
            if (!n.id.equals(town.nation())) continue;
            TownState st = td.state(town.id());
            st.stockpile.forEach((k, v) -> { if (v > 0) items.add(k); });
            for (PlacedBuilding b : st.buildings) {
                keys.add("building:" + b.type.getPath());
                for (PlacedBuilding.Line l : b.lines) if (!l.recipe.isEmpty()) keys.add("recipe:" + l.recipe);
            }
            for (PlacedRoad r : st.roads) keys.add("road:" + r.type);
        }
        s.routes.forEach(r -> { if (n.id.equals(r.nation())) keys.add("road:" + r.type()); });
        for (Division d : s.divisions) if (n.id.equals(d.nation)) {
            items.addAll(d.stats().equipment.keySet());
            d.slots.forEach(u -> keys.add("unit:" + u));
            if (d.loose || dev.octocraft.war.Drill.traits(d).skirmish() >= dev.octocraft.war.Drill.SKIRMISH_SHARE) keys.add("manual:skirmish");
        }
        for (Fleet f : s.fleets) if (n.id.equals(f.nation)) for (Fleet.Ship x : f.ships) keys.add("recipe:" + x.cls.item.replaceFirst("^.*:", ""));
        for (var e : BuildingTypes.server().values()) {
            BuildingType.Production p = e.type().production().orElse(null);
            if (p == null || !p.selectable()) continue;
            for (BuildingType.Recipe r : p.recipes()) {
                if (TechTree.givers("recipe:" + r.id()).isEmpty()) continue;
                for (ItemReq q : r.outputs().keySet()) for (Item i : q.items())
                    if (items.contains(BuiltInRegistries.ITEM.getKey(i).toString())) keys.add("recipe:" + r.id());
            }
        }
        Set<String> got = new java.util.LinkedHashSet<>();
        boolean later = false;
        for (Tech t : TechTree.all().values()) {
            if (!t.had || t.start) continue;
            for (String k : t.gives) if (keys.contains(k)) { chain(n, t, got); later |= t.year >= 1849; }
        }
        if (later) for (Tech t : TechTree.all().values())               // its people and soldiers keep the clothes they wear
            if (t.gives.stream().anyMatch(k -> k.startsWith("look:")) && t.had) chain(n, t, got);
        n.techs.addAll(got);
        n.techGiven = true;
        if (!got.isEmpty()) com.mojang.logging.LogUtils.getLogger().info("Technologies {} owns already: {}", n.name, String.join(", ", got));
    }
}
