package dev.octocraft.world;

import dev.octocraft.world.diplo.Agreement;
import dev.octocraft.world.diplo.AgreementType;
import dev.octocraft.world.diplo.Offer;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.LongArrayTag;
import net.minecraft.nbt.Tag;

/**
 * The shared political state: nations, chunk claims and relations. The server keeps it in {@link OctoWorldData}
 * (saved with the world); clients get a copy over the network for the map. Shared contract with the
 * city-builder side: towns will reference nations by {@link Nation#id}.
 */
public final class WorldSnapshot {
    public final Map<UUID, Nation> nations = new LinkedHashMap<>();
    /** overworld chunk (ChunkPos.toLong) -> owning nation */
    public final Long2ObjectOpenHashMap<UUID> claims = new Long2ObjectOpenHashMap<>();
    /** pairKey(a, b) -> relation; absent = neutral */
    public final Map<String, Relation> relations = new HashMap<>();
    public final Map<UUID, Faction> factions = new LinkedHashMap<>();
    public final List<Agreement> agreements = new ArrayList<>();
    public final List<Offer> offers = new ArrayList<>();
    /** settlers travelling to found new settlements */
    public final List<SettlerConvoy> convoys = new ArrayList<>();
    /** roads and railways drawn on the world map */
    public final List<Route> routes = new ArrayList<>();
    /** trench lines drawn on the map (war.Trenches) */
    public final List<dev.octocraft.war.Trench> trenches = new ArrayList<>();
    /** goods on the move between towns, and the standing orders that send them */
    public final List<Freight> freight = new ArrayList<>();
    public final List<SupplyLine> supplyLines = new ArrayList<>();
    /** the exchange ({@link Market}): standing orders, goods sold and on their way, and how trade has moved each price */
    public final List<Market.Order> orders = new ArrayList<>();
    public final List<Market.Sale> sales = new ArrayList<>();
    public final Map<String, Double> prices = new java.util.HashMap<>();
    /** towns held by an enemy */
    public final Map<UUID, Occupation> occupations = new LinkedHashMap<>();
    /** the nations' division designs and the divisions raised from them */
    public final List<dev.octocraft.war.DivisionTemplate> templates = new ArrayList<>();
    /** the nations' fleet designs (war.navy.FleetDesigns) */
    public final List<dev.octocraft.war.navy.FleetTemplate> fleetTemplates = new ArrayList<>();
    public final List<dev.octocraft.war.Division> divisions = new ArrayList<>();
    /** the nations' generals and their armies' operations (war.General, war.Operations) */
    public final List<dev.octocraft.war.General> generals = new ArrayList<>();
    /** the nations' fleets (war.navy) */
    public final List<dev.octocraft.war.navy.Fleet> fleets = new ArrayList<>();
    /** the nations' squadrons of aeroplanes (war.air) */
    public final List<dev.octocraft.war.air.Wing> wings = new ArrayList<>();
    /** the nations' admirals and their fleets' operations (war.navy.Admiral, war.navy.NavalOps) */
    public final List<dev.octocraft.war.navy.Admiral> admirals = new ArrayList<>();
    /** sea areas the nations' commanders have drawn (war.Region) */
    public final List<dev.octocraft.war.Region> regions = new ArrayList<>();
    /**
     * native peoples' diplomacy for the Diplomacy screen (Q2, diplo.NativeDiplomacy): "tribe>nation" -> their last answer
     * and what they would say now, two lines. Derived from the server-only TribesData and rebuilt by the server.
     */
    public final Map<String, String> nativeStance = new HashMap<>();

    @Nullable
    public dev.octocraft.war.Trench trench(int id) {
        for (dev.octocraft.war.Trench t : trenches) if (t.id == id) return t;
        return null;
    }

    public Route route(int id) {
        for (Route r : routes) if (r.id() == id) return r;
        return null;
    }

    /** the agreement of this type between x and y (directed types: x is the giver `a`), or null */
    @Nullable
    public Agreement agreement(AgreementType type, UUID x, UUID y) {
        for (Agreement g : agreements) {
            if (g.type() != type) continue;
            if (type.mutual ? g.between(x, y) : (g.a().equals(x) && g.b().equals(y))) return g;
        }
        return null;
    }

    /**
     * may x's convoys deliver to y's towns (and use y's roads)? the same nation, allies, or a trade agreement; never
     * at war, and not if y embargoes x
     */
    public boolean trades(UUID x, UUID y) {
        if (x == null || y == null) return false;
        if (x.equals(y)) return true;
        if (relation(x, y) == Relation.WAR) return false;
        if (agreement(AgreementType.EMBARGO, y, x) != null) return false;
        return relation(x, y) == Relation.ALLIANCE || agreement(AgreementType.TRADE_AGREEMENT, x, y) != null;
    }

    /** why x can't trade with y (null if it can) */
    public String tradeBlock(UUID x, UUID y) {
        if (trades(x, y)) return null;
        Nation n = nations.get(y);
        String name = n == null ? "them" : n.name;
        if (relation(x, y) == Relation.WAR) return "At war with " + name;
        if (agreement(AgreementType.EMBARGO, y, x) != null) return name + " embargoes us";
        return "No trade agreement with " + name;
    }

    public boolean hasEmbassy(UUID x, UUID y) {
        return agreement(AgreementType.EMBASSY, x, y) != null;
    }

    @Nullable
    public UUID overlordOf(UUID nation) {
        for (Agreement g : agreements) if (g.type() == AgreementType.SUBJECT && g.b().equals(nation)) return g.a();
        return null;
    }

    public boolean hasSubjects(UUID nation) {
        for (Agreement g : agreements) if (g.type() == AgreementType.SUBJECT && g.a().equals(nation)) return true;
        return false;
    }

    @Nullable
    public Offer offer(UUID id) {
        for (Offer o : offers) if (o.id().equals(id)) return o;
        return null;
    }
    /** overworld game time when this was sent (clients use it for law countdowns) */
    public long gameTime;

    @Nullable
    public Faction factionOf(UUID nation) {
        for (Faction f : factions.values()) if (f.members.contains(nation)) return f;
        return null;
    }

    /** nations under truce: none of their players is online ({@link Truce}) */
    public final java.util.Set<UUID> safe = new java.util.HashSet<>();

    /** at war, and neither of them under truce: whether their troops fight. Battles ask this, diplomacy asks {@link #relation} */
    public boolean fights(UUID x, UUID y) {
        return relation(x, y) == Relation.WAR && (safe.isEmpty() || !safe.contains(x) && !safe.contains(y));
    }

    public boolean atWar(UUID nation) {
        for (Nation o : nations.values()) if (!o.id.equals(nation) && relation(nation, o.id) == Relation.WAR) return true;
        return false;
    }

    @Nullable
    public Nation nationOf(UUID player) {
        for (Nation n : nations.values()) if (n.members.contains(player)) return n;
        return null;
    }

    /** whose land this chunk is: a nation's claim, else a native people's homeland (null = nobody's) */
    @Nullable
    public Nation owner(long chunk) {
        UUID id = ownerId(chunk);
        return id == null ? null : nations.get(id);
    }

    /** the owner of a chunk: its claim, else the native people whose homeland it lies in (claims win over homelands) */
    @Nullable
    public UUID ownerId(long chunk) {
        UUID id = claims.get(chunk);
        return id != null ? id : nativeLand().get(chunk);
    }

    /** the native people whose homeland holds this chunk (ignoring claims), or null */
    @Nullable
    public UUID nativeOwner(long chunk) {
        return nativeLand().get(chunk);
    }

    /** the native people whose unclaimed homeland this is, if not {@code nation}'s own: its land until a war takes it (Tribes), or null */
    @Nullable
    public UUID nativeHeld(long chunk, UUID nation) {
        if (claims.containsKey(chunk)) return null;
        UUID people = nativeLand().get(chunk);
        return people == null || people.equals(nation) || !nations.containsKey(people) ? null : people;
    }

    // the native homelands as chunks, built from the peoples' circles (Nation#homeland) when first asked for. Shared
    // between snapshots with the same circles: the client gets a new snapshot on every sync, the circles rarely change.
    private Long2ObjectOpenHashMap<UUID> nativeLand;
    private static Long2ObjectOpenHashMap<UUID> lastLand = new Long2ObjectOpenHashMap<>();
    private static long lastLandHash = 0;

    /** chunk -> native people, from every people's homeland circles (the first people listed wins where two overlap) */
    public Long2ObjectOpenHashMap<UUID> nativeLand() {
        if (nativeLand != null) return nativeLand;
        long hash = 1;
        for (Nation n : nations.values()) {
            if (n.homeland.length == 0) continue;
            hash = hash * 31 + n.id.hashCode();
            hash = hash * 31 + java.util.Arrays.hashCode(n.homeland);
        }
        synchronized (WorldSnapshot.class) {
            if (hash == lastLandHash) return nativeLand = lastLand;
            Long2ObjectOpenHashMap<UUID> m = new Long2ObjectOpenHashMap<>();
            for (Nation n : nations.values()) {
                int[] h = n.homeland;
                for (int i = 0; i + 2 < h.length; i += 3) {
                    int cx = h[i], cz = h[i + 1], r = h[i + 2];
                    for (int dx = -r; dx <= r; dx++)
                        for (int dz = -r; dz <= r; dz++)
                            if (dx * dx + dz * dz <= r * r + r) m.putIfAbsent(net.minecraft.world.level.ChunkPos.asLong(cx + dx, cz + dz), n.id);
                }
            }
            lastLand = m;
            lastLandHash = hash;
            return nativeLand = m;
        }
    }

    /** a people's homeland changed (server side; a client snapshot is rebuilt on every sync anyway) */
    public void homelandChanged() {
        nativeLand = null;
    }

    /** every nation's {@link #claimCount} in one pass over the land: for lists, where asking for each in turn took seconds */
    public Map<UUID, Integer> claimCounts() {
        Map<UUID, Integer> out = new HashMap<>();
        for (UUID u : claims.values()) out.merge(u, 1, Integer::sum);
        for (var e : nativeLand().long2ObjectEntrySet()) if (!claims.containsKey(e.getLongKey())) out.merge(e.getValue(), 1, Integer::sum);
        return out;
    }

    public int claimCount(UUID nation) {
        int c = 0;
        for (UUID u : claims.values()) if (u.equals(nation)) c++;
        Nation n = nations.get(nation);
        if (n != null && n.homeland.length > 0)                 // a native people: its homeland, where nobody has claimed
            for (var e : nativeLand().long2ObjectEntrySet()) if (nation.equals(e.getValue()) && !claims.containsKey(e.getLongKey())) c++;
        return c;
    }

    public Relation relation(UUID a, UUID b) {
        if (a.equals(b)) return Relation.ALLIANCE;
        return relations.getOrDefault(pairKey(a, b), Relation.NEUTRAL);
    }

    public void setRelation(UUID a, UUID b, Relation r) {
        if (r == Relation.NEUTRAL) relations.remove(pairKey(a, b)); else relations.put(pairKey(a, b), r);
    }

    public static String pairKey(UUID a, UUID b) {
        return a.compareTo(b) < 0 ? a + "|" + b : b + "|" + a;
    }

    /** the tech tree (world.tech): on, and the last age allowed ("": all) */
    public boolean techOn = dev.octocraft.world.tech.TechService.startOn;
    public String techAge = "";
    /** the calendar this world runs by (world.season.Calendar): days in a year (0: not kept yet), and months its date is moved by */
    public int yearDays;
    public double yearShift;

    public CompoundTag toTag() {
        CompoundTag t = new CompoundTag();
        if (!techOn && dev.octocraft.world.tech.TechService.TREE) t.putBoolean("techOff", true);
        if (yearDays > 0) t.putInt("yearDays", yearDays);
        if (yearShift != 0) t.putDouble("yearShift", yearShift);
        if (!techAge.isEmpty()) t.putString("techAge", techAge);
        ListTag ns = new ListTag();
        Map<UUID, LongArrayList> byNation = new HashMap<>();
        claims.long2ObjectEntrySet().forEach(e -> byNation.computeIfAbsent(e.getValue(), k -> new LongArrayList()).add(e.getLongKey()));
        for (Nation n : nations.values()) {
            CompoundTag nt = n.toTag();
            LongArrayList c = byNation.get(n.id);
            nt.put("claims", new LongArrayTag(c == null ? new long[0] : c.toLongArray()));
            ns.add(nt);
        }
        t.put("nations", ns);
        CompoundTag rel = new CompoundTag();
        relations.forEach((k, v) -> rel.putString(k, v.name()));
        t.put("relations", rel);
        ListTag fs = new ListTag();
        factions.values().forEach(f -> fs.add(f.toTag()));
        t.put("factions", fs);
        t.putLong("gameTime", gameTime);
        ListTag ag = new ListTag();
        agreements.forEach(g -> ag.add(g.toTag()));
        t.put("agreements", ag);
        ListTag of = new ListTag();
        offers.forEach(o -> of.add(o.toTag()));
        t.put("offers", of);
        ListTag cv = new ListTag();
        convoys.forEach(c -> cv.add(c.toTag()));
        t.put("convoys", cv);
        ListTag rt = new ListTag();
        routes.forEach(r -> rt.add(r.toTag()));
        t.put("routes", rt);
        if (!trenches.isEmpty()) {
            ListTag tr = new ListTag();
            trenches.forEach(x -> tr.add(x.toTag()));
            t.put("trenches", tr);
        }
        ListTag fr = new ListTag();
        freight.forEach(f -> fr.add(f.toTag()));
        t.put("freight", fr);
        ListTag sl = new ListTag();
        supplyLines.forEach(l -> sl.add(l.toTag()));
        t.put("supplyLines", sl);
        ListTag mo = new ListTag(), ms = new ListTag();
        orders.forEach(o -> mo.add(o.toTag()));
        sales.forEach(x -> ms.add(x.toTag()));
        CompoundTag mp = new CompoundTag();
        prices.forEach(mp::putDouble);
        t.put("marketOrders", mo);
        t.put("marketSales", ms);
        t.put("marketPrices", mp);
        ListTag oc = new ListTag();
        occupations.values().forEach(o -> oc.add(o.toTag()));
        t.put("occupations", oc);
        ListTag tp = new ListTag();
        templates.forEach(x -> tp.add(x.toTag()));
        t.put("templates", tp);
        ListTag ft = new ListTag();
        fleetTemplates.forEach(x -> ft.add(x.toTag()));
        if (!ft.isEmpty()) t.put("fleetTemplates", ft);
        ListTag dv = new ListTag();
        divisions.forEach(x -> dv.add(x.toTag()));
        t.put("divisions", dv);
        ListTag gn = new ListTag();
        generals.forEach(x -> gn.add(x.toTag()));
        t.put("generals", gn);
        ListTag fl = new ListTag();
        fleets.forEach(x -> fl.add(x.toTag()));
        t.put("fleets", fl);
        if (!wings.isEmpty()) {
            ListTag wl = new ListTag();
            wings.forEach(x -> wl.add(x.toTag()));
            t.put("wings", wl);
        }
        ListTag ad = new ListTag();
        admirals.forEach(x -> ad.add(x.toTag()));
        t.put("admirals", ad);
        ListTag rl = new ListTag();
        regions.forEach(x -> rl.add(x.toTag()));
        t.put("regions", rl);
        CompoundTag nst = new CompoundTag();
        nativeStance.forEach(nst::putString);
        t.put("nativeStance", nst);
        if (!safe.isEmpty()) {
            ListTag sf = new ListTag();
            for (UUID u : safe) sf.add(net.minecraft.nbt.NbtUtils.createUUID(u));
            t.put("safe", sf);
        }
        return t;
    }

    public static WorldSnapshot fromTag(CompoundTag t) {
        WorldSnapshot s = new WorldSnapshot();
        s.techOn = dev.octocraft.world.tech.TechService.TREE && !t.getBoolean("techOff");
        s.techAge = t.getString("techAge");
        s.yearDays = t.getInt("yearDays");
        s.yearShift = t.getDouble("yearShift");
        for (Tag u : t.getList("safe", Tag.TAG_INT_ARRAY)) s.safe.add(net.minecraft.nbt.NbtUtils.loadUUID(u));
        for (Tag x : t.getList("nations", Tag.TAG_COMPOUND)) {
            CompoundTag nt = (CompoundTag) x;
            Nation n = Nation.fromTag(nt);
            s.nations.put(n.id, n);
            for (long c : nt.getLongArray("claims")) s.claims.put(c, n.id);
        }
        CompoundTag rel = t.getCompound("relations");
        for (String k : rel.getAllKeys()) {
            try {
                s.relations.put(k, Relation.valueOf(rel.getString(k)));
            } catch (IllegalArgumentException ignored) {
            }
        }
        for (Tag x : t.getList("factions", Tag.TAG_COMPOUND)) {
            Faction f = Faction.fromTag((CompoundTag) x);
            s.factions.put(f.id, f);
        }
        s.gameTime = t.getLong("gameTime");
        for (Tag x : t.getList("agreements", Tag.TAG_COMPOUND)) {
            try { s.agreements.add(Agreement.fromTag((CompoundTag) x)); } catch (IllegalArgumentException ignored) { }
        }
        for (Tag x : t.getList("offers", Tag.TAG_COMPOUND)) {
            try { s.offers.add(Offer.fromTag((CompoundTag) x)); } catch (IllegalArgumentException ignored) { }
        }
        for (Tag x : t.getList("convoys", Tag.TAG_COMPOUND)) s.convoys.add(SettlerConvoy.fromTag((CompoundTag) x));
        for (Tag x : t.getList("routes", Tag.TAG_COMPOUND)) s.routes.add(Route.fromTag((CompoundTag) x));
        for (Tag x : t.getList("trenches", Tag.TAG_COMPOUND)) s.trenches.add(dev.octocraft.war.Trench.fromTag((CompoundTag) x));
        for (Tag x : t.getList("freight", Tag.TAG_COMPOUND)) s.freight.add(Freight.fromTag((CompoundTag) x));
        for (Tag x : t.getList("supplyLines", Tag.TAG_COMPOUND)) { SupplyLine l = SupplyLine.fromTag((CompoundTag) x); if (!l.items.isEmpty()) s.supplyLines.add(l); }
        for (Tag x : t.getList("marketOrders", Tag.TAG_COMPOUND)) s.orders.add(Market.Order.fromTag((CompoundTag) x));
        for (Tag x : t.getList("marketSales", Tag.TAG_COMPOUND)) s.sales.add(Market.Sale.fromTag((CompoundTag) x));
        CompoundTag mp = t.getCompound("marketPrices");
        for (String k : mp.getAllKeys()) s.prices.put(k, mp.getDouble(k));
        for (Tag x : t.getList("occupations", Tag.TAG_COMPOUND)) { Occupation o = Occupation.fromTag((CompoundTag) x); s.occupations.put(o.town, o); }
        for (Tag x : t.getList("templates", Tag.TAG_COMPOUND)) s.templates.add(dev.octocraft.war.DivisionTemplate.fromTag((CompoundTag) x));
        for (Tag x : t.getList("fleetTemplates", Tag.TAG_COMPOUND)) s.fleetTemplates.add(dev.octocraft.war.navy.FleetTemplate.fromTag((CompoundTag) x));
        for (Tag x : t.getList("divisions", Tag.TAG_COMPOUND)) s.divisions.add(dev.octocraft.war.Division.fromTag((CompoundTag) x));
        for (Tag x : t.getList("generals", Tag.TAG_COMPOUND)) s.generals.add(dev.octocraft.war.General.fromTag((CompoundTag) x));   // none in older saves
        for (Tag x : t.getList("fleets", Tag.TAG_COMPOUND)) s.fleets.add(dev.octocraft.war.navy.Fleet.fromTag((CompoundTag) x));
        for (Tag x : t.getList("wings", Tag.TAG_COMPOUND)) { var wg = dev.octocraft.war.air.Wing.fromTag((CompoundTag) x); if (wg != null) s.wings.add(wg); }          // none in older saves
        dev.octocraft.war.navy.ShipNames.nameUnnamed(s);              // ships saved without names get their navy's
        for (Tag x : t.getList("admirals", Tag.TAG_COMPOUND)) s.admirals.add(dev.octocraft.war.navy.Admiral.fromTag((CompoundTag) x));   // none in older saves
        CompoundTag ns = t.getCompound("nativeStance");               // 0.3: absent in older saves
        for (String k : ns.getAllKeys()) s.nativeStance.put(k, ns.getString(k));
        for (Tag x : t.getList("regions", Tag.TAG_COMPOUND)) {
            var r = dev.octocraft.war.Region.fromTag((CompoundTag) x);
            if (r.kind != null) s.regions.add(r);                 // a kind this version doesn't know
        }
        return s;
    }
}
