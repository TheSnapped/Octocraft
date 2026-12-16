package dev.octocraft.world;

import dev.octocraft.network.OctoNetwork;
import dev.octocraft.town.BuildingTypes;
import dev.octocraft.town.PlacedBuilding;
import dev.octocraft.town.TownData;
import dev.octocraft.town.TownService;
import dev.octocraft.town.TownState;
import dev.octocraft.war.Division;
import dev.octocraft.war.Order;
import dev.octocraft.world.diplo.AgreementType;
import dev.octocraft.world.diplo.DiplomacyService;
import dev.octocraft.world.diplo.NativeDiplomacy;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;

/**
 * A town held by the enemy. A division that stands in an enemy town for {@link #TAKE_SECONDS} with none of its defenders
 * near occupies it. The town stays its nation's on paper, and is out of its hands: it can't be managed, supplied from or
 * recruited in, its taxes are lost, and the nation's political power and stability fall by the share of its people under
 * occupation. The occupier decides how the town is treated ({@link Policy}); every choice has its price. The people resist:
 * a garrison too small for them is driven out ({@link #rise}). Occupation ends when the town is freed, left or the war
 * ends; what the peace gives away is handed over for good ({@link #ceded}), and so is a town its occupier claims ({@link #claim}).
 * <p>Goods taken are real: the troops carry them ({@link Division#loot}) and they reach the occupier's stores only when
 * the column marches into one of its own towns. Those who flee walk to another town of their own nation.
 */
public final class Occupation {
    public enum Policy {
        PEACEFUL("Peaceful occupation", "The town keeps its peace, its stores and half its taxes; the other half is yours. Resistance dies down with time."),
        REQUISITION("Requisition the stores", "The garrison takes goods from the stores every minute, as much as it can carry: march it home to unload them. Resistance grows."),
        PILLAGE("Pillage", "Once: half the stores, the town's share of the treasury, buildings wrecked, and many flee. Your troops lose their order, resistance flares up, and it costs political power."),
        MASSACRE("Massacre", "Most of the people die and the rest flee. Gains: all its stores and money at once, a town that never rises and needs no garrison, and for 10 days a cowed enemy: its towns fall twice as fast and resist less, and its stability drops. Price: an emptied town that pays nothing, broken troops, political power, native peoples set against you, trade and your subject states' loyalty lost, and for 20 days an outcast that no pact protects.");

        public final String title, what;
        Policy(String title, String what) { this.title = title; this.what = what; }
    }

    /** tuning: seconds to take, to free and to lose an ungarrisoned town; how near the troops must be, how near a defender bars it */
    public static int TAKE_SECONDS = 90, FREE_SECONDS = 45, ABANDON_SECONDS = 600;
    public static double RANGE = 56, DEFENDER = 110;
    /** goods a man carries; the share of each store taken a minute by requisition, and at once by pillage */
    public static int PER_MAN = 6;
    public static double REQUISITION_SHARE = 0.08, PILLAGE_SHARE = 0.5;
    public static int PILLAGE_PP = 15, MASSACRE_PP = 60, CLAIM_PP = 25;
    /** a town must be held this long before its occupier can claim it for good (ticks) */
    public static long CLAIM_AFTER = 12000L;
    /** how long a nation that ordered a massacre is an outcast (ticks) */
    public static long OUTCAST = 20 * 24000L;
    /** how long the nation it was done to is cowed: its towns fall in half the time and resist less, its stability is lower */
    public static long COWED = 10 * 24000L;
    /** men needed to hold a town: this share of its people at full resistance */
    public static double GARRISON = 0.5;
    /** a nation held whole this long may be given its terms; a town can be pillaged again after this long */
    public static long DICTATE_AFTER = 24000L, PILLAGE_AGAIN = 24000L;

    public final UUID town, owner;
    /** the nation whose troops hold it */
    public final UUID by;
    public final long since;
    public Policy policy = Policy.PEACEFUL;
    /** 0 to 100 */
    public double resistance = 30;
    public long pillaged = -1;
    /** what it has cost the town so far */
    public int goods, fled, killed;
    /** its people now (for the clients and the nation's sums); men of the garrison and those needed; seconds without one */
    public int people, garrison, needed, empty;
    /** it was the nation's capital when it fell: the government moved to another town, and comes back when it is freed */
    public boolean seat;

    public Occupation(UUID town, UUID owner, UUID by, long since) {
        this.town = town;
        this.owner = owner;
        this.by = by;
        this.since = since;
    }

    public CompoundTag toTag() {
        CompoundTag t = new CompoundTag();
        t.putUUID("town", town);
        t.putUUID("owner", owner);
        t.putUUID("by", by);
        t.putLong("since", since);
        t.putString("policy", policy.name());
        t.putDouble("resistance", resistance);
        t.putLong("pillaged", pillaged);
        if (seat) t.putBoolean("seat", true);
        t.putIntArray("n", new int[] {goods, fled, killed, people, garrison, needed, empty});
        return t;
    }

    public static Occupation fromTag(CompoundTag t) {
        Occupation o = new Occupation(t.getUUID("town"), t.getUUID("owner"), t.getUUID("by"), t.getLong("since"));
        o.policy = policy(t.getString("policy"), Policy.PEACEFUL);
        o.resistance = t.getDouble("resistance");
        o.pillaged = t.getLong("pillaged");
        o.seat = t.getBoolean("seat");
        int[] n = t.getIntArray("n");
        if (n.length == 7) { o.goods = n[0]; o.fled = n[1]; o.killed = n[2]; o.people = n[3]; o.garrison = n[4]; o.needed = n[5]; o.empty = n[6]; }
        return o;
    }

    public static Policy policy(String s, Policy or) { try { return Policy.valueOf(s); } catch (IllegalArgumentException e) { return or; } }

    // ------------------------------------------------------------------------------------------- what it does to a nation

    /** the share of the nation's people under enemy occupation, 0 to 1 */
    public static double share(WorldSnapshot s, Nation n) {
        if (s.occupations.isEmpty() || n.population <= 0) return 0;
        int k = 0;
        for (Occupation o : s.occupations.values()) if (o.owner.equals(n.id)) k += o.people;
        return Math.min(1, k / (double) n.population);
    }

    /** its capital is in enemy hands (or the town that was, before the government moved) */
    private static boolean seatLost(WorldSnapshot s, Nation n) {
        for (Occupation o : s.occupations.values()) if (o.owner.equals(n.id) && (o.seat || o.town.equals(n.capital))) return true;
        return false;
    }

    /** the enemy has ordered a massacre among its people */
    public static boolean cowed(Nation n) { return n.cowedLeft > 0; }

    /** stability lost: by the towns in enemy hands, the capital above all, and the shame of an outcast */
    public static double unrest(WorldSnapshot s, Nation n) {
        double v = 0.35 * share(s, n);
        if (seatLost(s, n)) v += 0.15;
        if (outcast(n)) v += 0.15;
        if (cowed(n)) v += 0.1;
        return v;
    }

    /** the part of its political power a nation still makes */
    public static double power(WorldSnapshot s, Nation n) {
        double v = 1 - 0.7 * share(s, n);
        if (seatLost(s, n)) v *= 0.5;
        if (outcast(n)) v *= 0.6;
        return v;
    }

    /** the heads that pay it tax: those of its occupied towns are lost, half those of the towns it holds peacefully come in */
    public static double taxed(WorldSnapshot s, Nation n) {
        double v = n.population;
        for (Occupation o : s.occupations.values()) {
            if (o.owner.equals(n.id)) v -= o.policy == Policy.PEACEFUL ? o.people * 0.5 : o.people;
            if (o.by.equals(n.id) && o.policy == Policy.PEACEFUL) v += o.people * 0.5;
        }
        return Math.max(0, v);
    }

    /** points of happiness a town loses */
    public static double gloom(WorldSnapshot s, UUID town) {
        Occupation o = s.occupations.get(town);
        return o == null ? 0 : switch (o.policy) { case PEACEFUL -> 8; case REQUISITION -> 20; case PILLAGE -> 35; case MASSACRE -> 50; };
    }

    public static boolean outcast(Nation n) { return n.outcastLeft > 0; }

    // ------------------------------------------------------------------------------------------- each second

    /** seconds a would-be occupier or liberator has stood in a town, and whose troops they are */
    private static final Map<UUID, Integer> STANDING = new HashMap<>();
    private static final Map<UUID, UUID> WHO = new HashMap<>();

    public static void clear() { STANDING.clear(); WHO.clear(); }

    public static void tick(MinecraftServer server) {
        long now = server.overworld().getGameTime();
        if (now % 20 != 15) return;
        OctoWorldData data = OctoWorldData.get(server);
        WorldSnapshot s = data.state;
        boolean changed = unload(server, s);
        if (now % 1200 == 15)
            for (Nation n : s.nations.values()) {
                if (n.outcastLeft > 0) { n.outcastLeft = Math.max(0, n.outcastLeft - 1200); changed = true; }
                if (n.cowedLeft > 0) { n.cowedLeft = Math.max(0, n.cowedLeft - 1200); changed = true; }
            }
        if (!s.occupations.isEmpty() || s.relations.containsValue(Relation.WAR)) changed |= towns(server, s, now);
        if (changed) { data.setDirty(); OctoNetwork.syncAll(server); }
    }

    private static boolean stands(Division d) { return d.placed && !d.training() && d.embarked.isEmpty() && d.men > 0; }

    private static double away(Division d, TownRecord t) { return Math.hypot(d.x - t.centre().getX(), d.z - t.centre().getZ()); }

    private static List<Division> garrison(WorldSnapshot s, TownRecord t, UUID by) {
        return s.divisions.stream().filter(d -> d.nation.equals(by) && stands(d) && away(d, t) <= DEFENDER).toList();
    }

    private static boolean towns(MinecraftServer server, WorldSnapshot s, long now) {
        boolean changed = false;
        TownData td = TownData.get(server);
        for (TownRecord t : new ArrayList<>(OctoWorld.get(server).towns())) {
            Occupation o = s.occupations.get(t.id());
            Nation owner = t.nation() == null ? null : s.nations.get(t.nation());
            if (owner == null || Tribes.isTribe(owner)) {                     // native villages fall their own way (world.Tribes)
                if (o != null) { s.occupations.remove(t.id()); changed = true; }
                continue;
            }
            if (o != null && (!o.owner.equals(owner.id) || !s.nations.containsKey(o.by) || s.relation(o.by, owner.id) != Relation.WAR)) {
                s.occupations.remove(t.id());                                  // peace, or the town changed hands
                home(server, t, o, owner);
                owner.heldWhole = 0;
                tell(server, owner, "§a" + t.name() + " is no longer under occupation.");
                changed = true;
                o = null;
            }
            if (o == null && !s.atWar(owner.id)) continue;
            if (s.safe.contains(owner.id)) {                                  // under truce (world.Truce): everything rests as it is
                STANDING.remove(t.id());
                if (owner.heldWhole > 0 && t.id().equals(owner.capital)) owner.heldWhole += 20;
                continue;
            }
            int friends = 0, men = 0;
            Map<UUID, Integer> foes = new HashMap<>();
            for (Division d : s.divisions) {
                if (!stands(d)) continue;
                double r = away(d, t);
                if (r > DEFENDER) continue;
                Relation rel = s.relation(d.nation, owner.id);
                if (d.nation.equals(owner.id) || rel == Relation.ALLIANCE) friends += d.men;
                else if (s.fights(d.nation, owner.id) && r <= RANGE) foes.merge(d.nation, d.men, Integer::sum);
                if (o != null && d.nation.equals(o.by)) men += d.men;
            }
            TownState st = td.state(t.id());
            if (o == null) {
                UUID who = foes.entrySet().stream().max(Map.Entry.comparingByValue()).map(Map.Entry::getKey).orElse(null);
                if (who == null || friends > 0) { STANDING.remove(t.id()); WHO.remove(t.id()); continue; }
                if (!who.equals(WHO.put(t.id(), who))) STANDING.remove(t.id());
                int k = STANDING.merge(t.id(), 1, Integer::sum);
                if (k == 1) {
                    tell(server, owner, "§c" + s.nations.get(who).name + "'s troops are in " + t.name() + ". Drive them out within " + TAKE_SECONDS + " seconds or it is occupied.");
                    tell(server, s.nations.get(who), "§6Your troops are in " + t.name() + ". Hold it " + TAKE_SECONDS + " seconds to occupy it.");
                }
                if (k >= (cowed(owner) ? TAKE_SECONDS / 2 : TAKE_SECONDS)) { take(server, s, t, owner, s.nations.get(who), st, now); changed = true; }
                continue;
            }
            // an occupied town
            o.people = st.population;
            o.garrison = men;
            o.needed = (int) Math.ceil(st.population * GARRISON * o.resistance / 100);
            if (friends > 0 && foes.isEmpty()) {
                if (STANDING.merge(t.id(), 1, Integer::sum) >= FREE_SECONDS) { free(server, s, t, o, owner, "is free again: its own troops are back in the town"); changed = true; continue; }
            } else STANDING.remove(t.id());
            if (s.safe.contains(o.by)) continue;                               // its garrison rests under truce
            o.empty = men == 0 ? o.empty + 1 : 0;
            boolean emptied = o.policy == Policy.MASSACRE;                     // nobody is left to rise: it stays theirs with no garrison
            if (emptied) o.empty = 0;
            boolean rebel = o.resistance >= 60 && o.empty >= 60;
            if (o.empty >= ABANDON_SECONDS || rebel) {
                free(server, s, t, o, owner, rebel ? "has risen: there was no garrison to hold it" : "is free again: the enemy has gone");
                changed = true;
                continue;
            }
            if ((now / 20) % 60 == Math.floorMod(t.id().hashCode(), 60)) { minute(server, s, t, o, owner, st, now); changed = true; }
        }
        return changed;
    }

    /** {@code by}'s troops hold the town */
    public static Occupation take(MinecraftServer server, WorldSnapshot s, TownRecord t, Nation owner, Nation by, TownState st, long now) {
        Occupation o = new Occupation(t.id(), owner.id, by.id, now);
        o.people = st.population;
        if (by.charter != null && by.charter.natives == Charter.Natives.CONQUEST) o.policy = Policy.REQUISITION;
        if (cowed(owner)) o.resistance = 10;
        s.occupations.put(t.id(), o);
        if (t.id().equals(owner.capital)) {                                     // the government moves to its largest free town
            o.seat = true;
            TownRecord to = Handover.largest(server, s, owner.id);
            if (to != null) {
                owner.capital = to.id();
                owner.capitalMove = null;
                DiplomacyService.broadcast(server, Component.literal("§6The government of " + owner.name + " has moved from " + t.name() + " to " + to.name() + "."));
            }
        }
        STANDING.remove(t.id());
        WHO.remove(t.id());
        boolean whole = wholly(server, s, owner.id) != null;
        if (whole) owner.heldWhole = now;
        DiplomacyService.broadcast(server, Component.literal("§6" + by.name + " has occupied " + t.name() + " of " + owner.name + "."));
        tell(server, by, "§aYou hold " + t.name() + ". Choose how it is treated under Diplomacy, Occupied towns. Keep troops there, or its people will rise.");
        tell(server, owner, "§c" + t.name() + " is under enemy occupation: its taxes, recruits and stores are out of your hands until it is freed or peace is made."
                + (whole ? " Every town of the nation is occupied: after a day the enemy can dictate the peace." : ""));
        return o;
    }

    /** the occupation has ended: the government goes home if the town was its capital and is still the nation's */
    private static void home(MinecraftServer server, TownRecord t, Occupation o, Nation owner) {
        if (!o.seat || !o.owner.equals(owner.id) || !owner.id.equals(t.nation()) || t.id().equals(owner.capital)) return;
        owner.capital = t.id();
        tell(server, owner, "§aYour government is back in " + t.name() + ", its capital.");
    }

    private static void free(MinecraftServer server, WorldSnapshot s, TownRecord t, Occupation o, Nation owner, String how) {
        s.occupations.remove(t.id());
        home(server, t, o, owner);
        STANDING.remove(t.id());
        owner.heldWhole = 0;
        DiplomacyService.broadcast(server, Component.literal("§6" + t.name() + " of " + owner.name + " " + how + "."));
    }

    /** a minute of occupation: requisitions, resistance, risings */
    static void minute(MinecraftServer server, WorldSnapshot s, TownRecord t, Occupation o, Nation owner, TownState st, long now) {
        Nation by = s.nations.get(o.by);
        if (o.policy == Policy.REQUISITION && o.garrison > 0 && carry(server, s, t, o, st, REQUISITION_SHARE) == 0 && st.total() > 50 && (now / 1200) % 5 == 0)
            tell(server, by, "The garrison of " + t.name() + " can carry no more: march a division home to unload, or send another.");
        double goal = switch (o.policy) { case PEACEFUL -> 10; case REQUISITION -> 65; case PILLAGE -> 75; case MASSACRE -> 5; };
        if (cowed(owner)) goal = Math.max(5, goal - 30);
        o.resistance += Math.signum(goal - o.resistance) * Math.min(Math.abs(goal - o.resistance), goal > o.resistance ? 1.5 : 0.75);
        if (o.garrison > 0 && o.garrison < o.needed && server.overworld().getRandom().nextInt(4) == 0) rise(server, s, t, o, owner, by, st);
    }

    /** devtests: the people of an occupied town rise at once */
    public static void riseNow(MinecraftServer server, WorldSnapshot s, UUID town) {
        Occupation o = s.occupations.get(town);
        TownRecord t = OctoWorld.get(server).town(town).orElseThrow();
        rise(server, s, t, o, s.nations.get(o.owner), s.nations.get(o.by), TownData.get(server).state(town));
    }

    /** the townspeople rise against a garrison too small to hold them */
    static void rise(MinecraftServer server, WorldSnapshot s, TownRecord t, Occupation o, Nation owner, Nation by, TownState st) {
        double odds = o.needed / (double) Math.max(1, o.garrison);              // above 1
        int dead = (int) Math.min(st.population * 0.15, o.garrison * 0.3), lost = 0;
        List<Division> them = garrison(s, t, o.by);
        for (Division d : them) {
            int k = (int) Math.min(d.men - 1, Math.ceil(d.men * Math.min(0.35, 0.08 * odds)));
            d.men -= k;
            lost += k;
            d.org *= 0.5;
        }
        st.population = Math.max(1, st.population - dead);
        o.killed += dead;
        if (odds >= 2) {
            free(server, s, t, o, owner, "has risen and driven the garrison out (" + lost + " soldiers and " + dead + " townspeople dead)");
            for (Division d : them) {                                          // what is left of it falls back on its own country
                TownRecord home = nearest(server, s, o.by, d.x, d.z);
                if (home == null) continue;
                d.order = new Order(Order.Type.MOVE);
                d.order.points.add(new double[] {home.centre().getX(), home.centre().getZ()});
            }
        } else {
            String msg = "A rising in " + t.name() + " was put down: " + lost + " soldiers and " + dead + " townspeople dead. The garrison is " + o.garrison + " of the " + o.needed + " men it needs.";
            tell(server, by, "§c" + msg);
            tell(server, owner, "§6" + msg);
        }
        TownService.recompute(st);
        TownService.sync(server, t, st);
    }

    // ------------------------------------------------------------------------------------------- goods and people

    public static int loaded(Division d) { return d.loot.values().stream().mapToInt(Integer::intValue).sum(); }

    /** goods the division's men can still take up */
    public static int room(Division d) { return Math.max(0, d.men * PER_MAN - loaded(d)); }

    /** the garrison loads up to {@code share} of the stores; returns the items taken */
    private static int carry(MinecraftServer server, WorldSnapshot s, TownRecord t, Occupation o, TownState st, double share) {
        List<Division> them = garrison(s, t, o.by);
        int got = 0;
        for (var e : new ArrayList<>(st.stockpile.entrySet())) {
            int want = (int) Math.ceil(e.getValue() * share);
            for (Division d : them) {
                int k = Math.min(want, room(d));
                if (k > 0) k = st.take(TownState.item(e.getKey()), k);
                if (k <= 0) continue;
                d.loot.merge(e.getKey(), k, Integer::sum);
                want -= k;
                got += k;
            }
        }
        o.goods += got;
        if (got > 0) TownService.sync(server, t, st);
        TownData.get(server).setDirty();
        return got;
    }

    /** columns with plunder in one of their own towns put it in the stores there */
    private static boolean unload(MinecraftServer server, WorldSnapshot s) {
        boolean any = false;
        for (Division d : s.divisions) {
            if (d.loot.isEmpty() || !stands(d)) continue;
            TownRecord t = OctoWorld.get(server).townAt(Level.OVERWORLD, BlockPos.containing(d.x, 64, d.z)).orElse(null);
            if (t == null || !d.nation.equals(t.nation()) || s.occupations.containsKey(t.id())) continue;
            TownState st = TownData.get(server).state(t.id());
            int n = 0;
            for (var it = d.loot.entrySet().iterator(); it.hasNext(); ) {
                var e = it.next();
                int k = Math.min(e.getValue(), st.freeSpace());
                if (k <= 0) continue;
                st.stockpile.merge(e.getKey(), k, Integer::sum);
                n += k;
                if (k >= e.getValue()) it.remove(); else e.setValue(e.getValue() - k);
            }
            if (n == 0) continue;
            any = true;
            TownService.sync(server, t, st);
            TownData.get(server).setDirty();
            tell(server, s.nations.get(d.nation), d.name + " brought " + n + " captured goods into " + t.name() + (d.loot.isEmpty() ? "." : "; its stores are full, the rest stays with the column."));
        }
        return any;
    }

    /** people leave an occupied town for the nearest free one of their nation, on foot or by ship, and arrive there */
    private static int flee(MinecraftServer server, WorldSnapshot s, TownRecord t, Nation owner, TownState st, Occupation o, int people) {
        int k = Math.min(people, Math.max(0, st.population - 1));
        if (k <= 0) return 0;
        st.population -= k;
        o.fled += k;
        TownRecord to = null;
        double best = Double.MAX_VALUE;
        for (TownRecord x : SettlementService.townsOfNation(server, owner.id)) {
            double d = x.centre().distSqr(t.centre());
            if (!x.id().equals(t.id()) && !s.occupations.containsKey(x.id()) && d < best) { best = d; to = x; }
        }
        if (to != null && BondedTrade.route(server.overworld(), t, to) instanceof SettlementService.Way w)
            BondedTrade.dispatch(server, s, owner.id, t.id(), t.centre(), to, k, new SettlerConvoy.Transfer(SettlerConvoy.Transfer.Kind.REFUGEES, null, to.id()), w);
        return k;                                                               // (with nowhere of their own to go they scatter)
    }

    @Nullable
    private static TownRecord nearest(MinecraftServer server, WorldSnapshot s, UUID nation, double x, double z) {
        TownRecord best = null;
        double bd = Double.MAX_VALUE;
        for (TownRecord t : SettlementService.townsOfNation(server, nation)) {
            double d = Math.hypot(t.centre().getX() - x, t.centre().getZ() - z);
            if (!s.occupations.containsKey(t.id()) && d < bd) { bd = d; best = t; }
        }
        return best;
    }

    /** some of the town's buildings wrecked: holes in roofs and walls, which its builders can mend later */
    private static int wreck(MinecraftServer server, TownRecord t, TownState st, double share, Random r) {
        ServerLevel level = server.getLevel(t.dimension());
        if (level == null) return 0;
        int hit = 0;
        for (PlacedBuilding b : st.buildings) {
            if (!b.complete || b.type.equals(BuildingTypes.TOWN_HALL) || r.nextDouble() > share) continue;
            var e = BuildingTypes.get(b.type).orElse(null);
            if (e == null) continue;
            var tpl = b.template(e);
            for (int hole = 0; hole < 4; hole++) {
                BlockPos at = tpl.worldPos(tpl.steps() / 3 + r.nextInt(Math.max(1, tpl.steps() * 2 / 3)), b.origin, b.rotation);
                for (BlockPos p : BlockPos.betweenClosed(at.offset(-1, -1, -1), at.offset(1, 1, 1)))
                    if (r.nextInt(4) > 0 && p.getY() > b.origin.getY() && level.getBlockEntity(p) == null && !level.getBlockState(p).isAir() && level.getFluidState(p).isEmpty())
                        level.setBlock(p, Blocks.AIR.defaultBlockState(), 2);
            }
            b.checkDamage = true;
            hit++;
        }
        return hit;
    }

    // ------------------------------------------------------------------------------------------- the occupier's orders

    public enum Op { POLICY, LEAVE, VILLAGES, DICTATE, CLAIM }

    public static void handle(ServerPlayer p, int op, String target, String arg) {
        if (op < 0 || op >= Op.values().length) return;
        OctoWorldData od = OctoWorldData.get(p.server);
        WorldSnapshot s = od.state;
        Nation n = s.nationOf(p.getUUID());
        if (n == null || !n.may(p.getUUID(), dev.octocraft.world.Council.Power.ARMY)) { OctoNetwork.feedback(p, Component.translatable(n == null ? "msg.octocraft.no_nation" : "msg.octocraft.leader_only")); return; }
        UUID id = null;
        try { id = target.isEmpty() ? null : UUID.fromString(target); } catch (IllegalArgumentException ignored) {}
        String err = switch (Op.values()[op]) {
            case POLICY -> policy(p.server, s, n, id, policy(arg, Policy.PEACEFUL));
            case LEAVE -> {
                Occupation o = id == null ? null : s.occupations.get(id);
                if (o == null || !o.by.equals(n.id)) yield "You don't hold that town.";
                TownRecord t = OctoWorld.get(p.server).town(id).orElse(null);
                if (t != null) free(p.server, s, t, o, s.nations.get(o.owner), "is given back by " + n.name);
                yield null;
            }
            case CLAIM -> claim(p.server, s, n, id);
            case VILLAGES -> { n.villagePolicy = policy(arg, Policy.REQUISITION); yield null; }
            case DICTATE -> dictate(p.server, s, n, id == null ? null : s.nations.get(id), arg);
        };
        if (err != null) { OctoNetwork.feedback(p, Component.literal(err).withStyle(ChatFormatting.RED)); return; }
        od.setDirty();
        OctoNetwork.syncAll(p.server);
    }

    /** why {@code n} can't claim the town it occupies, or null (the server and the screen ask alike; {@code towns}: every town) */
    @Nullable
    public static String cannotClaim(WorldSnapshot s, Nation n, @Nullable UUID town, java.util.Collection<TownRecord> towns, long now) {
        Occupation o = town == null ? null : s.occupations.get(town);
        if (o == null || !o.by.equals(n.id)) return "You don't hold that town.";
        Nation owner = s.nations.get(o.owner);
        if (owner == null) return "That town is gone.";
        if (owner.id.equals(n.council.brother)) return "This is a civil war: reunite the nation instead (Council).";
        if (s.safe.contains(owner.id)) return "Nobody of " + owner.name + " is online: it is under truce until they are back.";
        if (towns.stream().filter(t -> owner.id.equals(t.nation())).count() < 2) return "It is the last town of " + owner.name + ": hold it for a day, then annex the nation.";
        long left = CLAIM_AFTER - (now - o.since);
        if (left > 0) return "It must be held for " + CLAIM_AFTER / 1200 + " minutes first: " + Math.max(1, (left + 1199) / 1200) + " more.";
        if (o.policy != Policy.MASSACRE && (o.garrison < 1 || o.garrison < o.needed)) return "The garrison is too small: " + o.garrison + " of the " + Math.max(1, o.needed) + " men it needs.";
        if (n.politicalPower < CLAIM_PP) return "It costs " + CLAIM_PP + " political power; you have " + (int) n.politicalPower + ".";
        return null;
    }

    /** the occupier takes the town for good, with its land, people, buildings and stores; the war goes on. Null when done, else why not */
    @Nullable
    public static String claim(MinecraftServer server, WorldSnapshot s, Nation n, @Nullable UUID town) {
        String no = cannotClaim(s, n, town, OctoWorld.get(server).towns(), server.overworld().getGameTime());
        if (no != null) return no;
        TownRecord t = OctoWorld.get(server).town(town).orElse(null);
        Nation owner = s.nations.get(s.occupations.get(town).owner);
        if (t == null) return "That town is gone.";
        n.politicalPower -= CLAIM_PP;
        s.occupations.remove(town);
        STANDING.remove(town);
        WHO.remove(town);
        Handover.town(server, s, t, n);
        TownState st = TownData.get(server).state(town);
        TownService.recompute(st);
        TownService.sync(server, OctoWorld.get(server).town(town).orElse(t), st);
        TownData.get(server).setDirty();
        TerritoryService.refreshPopulation(server, s);
        DiplomacyService.broadcast(server, Component.literal("§6" + n.name + " has claimed " + t.name() + " from " + owner.name + ": the town is its own now."));
        return null;
    }

    /** how an occupied town is treated from now on; null when ordered, else why not */
    @Nullable
    public static String policy(MinecraftServer server, WorldSnapshot s, Nation n, @Nullable UUID town, Policy to) {
        Occupation o = town == null ? null : s.occupations.get(town);
        if (o == null || !o.by.equals(n.id)) return "You don't hold that town.";
        TownRecord t = OctoWorld.get(server).town(town).orElse(null);
        Nation owner = s.nations.get(o.owner);
        if (t == null || owner == null) return "That town is gone.";
        TownState st = TownData.get(server).state(town);
        long now = server.overworld().getGameTime();
        if (s.safe.contains(owner.id)) return "Nobody of " + owner.name + " is online: it is under truce, and " + t.name() + " stays as it is.";
        if (to == Policy.PILLAGE || to == Policy.MASSACRE) {
            if (garrison(s, t, n.id).isEmpty()) return "You have no troops in " + t.name() + " to carry it out.";
            if (to == Policy.PILLAGE && o.pillaged >= 0 && now - o.pillaged < PILLAGE_AGAIN) return t.name() + " has been stripped already: there is nothing left to take for a day.";
            int pp = to == Policy.PILLAGE ? PILLAGE_PP : MASSACRE_PP;
            if (n.politicalPower < pp) return "It costs " + pp + " political power; you have " + (int) n.politicalPower + ".";
            n.politicalPower -= pp;
        }
        if (to == Policy.PILLAGE) {
            o.pillaged = now;
            int got = carry(server, s, t, o, st, PILLAGE_SHARE);
            int money = (int) (owner.treasury * 0.5 * Math.min(1, st.population / (double) Math.max(1, owner.population)));
            owner.treasury -= money;
            n.treasury += money;
            int hit = wreck(server, t, st, 0.35, new Random(now ^ town.getLeastSignificantBits()));
            int gone = flee(server, s, t, owner, st, o, (int) Math.ceil(st.population * 0.25));
            o.resistance = Math.min(100, o.resistance + 35);
            shaken(s, t, n, 0.6);
            goodwill(server, s, n, -6);
            DiplomacyService.broadcast(server, Component.literal("§c" + n.name + " has pillaged " + t.name() + ": " + got + " goods and " + money + " money taken, " + hit + " buildings wrecked, " + gone + " people fled."));
        } else if (to == Policy.MASSACRE) {
            int loot = carry(server, s, t, o, st, 1);                           // stores and strongboxes whole
            int money = (int) (owner.treasury * Math.min(1, st.population / (double) Math.max(1, owner.population)));
            owner.treasury -= money;
            n.treasury += money;
            int all = Math.max(0, st.population), dead = (int) Math.round(all * 0.6);
            st.population = all - dead;
            o.killed += dead;
            int gone = flee(server, s, t, owner, st, o, (int) Math.round(st.population * 0.8));
            owner.cowedLeft = COWED;
            for (Occupation x : s.occupations.values()) if (x.owner.equals(owner.id)) x.resistance = Math.max(5, x.resistance - 30);
            o.resistance = 5;
            shaken(s, t, n, 0.3);
            condemned(server, s, n);
            DiplomacyService.broadcast(server, Component.literal("§4" + n.name + " has massacred the people of " + t.name() + ": " + dead + " are dead and " + gone + " fled; " + loot + " goods and " + money + " money are carried off. " + owner.name + " is cowed, and " + n.name + " is an outcast among nations."));
        }
        o.policy = to;
        o.people = st.population;
        TownService.recompute(st);
        TownService.sync(server, t, st);
        TownData.get(server).setDirty();
        return null;
    }

    /** the order the troops keep after such work */
    private static void shaken(WorldSnapshot s, TownRecord t, Nation n, double keep) {
        for (Division d : garrison(s, t, n.id)) d.org = Math.max(1, d.org * keep);
    }

    /** every native people's goodwill toward a nation moves */
    private static void goodwill(MinecraftServer server, WorldSnapshot s, Nation n, int by) {
        TribesData data = TribesData.get(server);
        for (Nation x : s.nations.values()) if (Tribes.isTribe(x)) data.goodwill.merge(NativeDiplomacy.key(x.id, n.id), by, Integer::sum);
        data.setDirty();
    }

    /** what a massacre costs the nation that ordered it, with the world and at home */
    static void condemned(MinecraftServer server, WorldSnapshot s, Nation n) {
        n.outcastLeft = OUTCAST;
        goodwill(server, s, n, -40);
        for (Nation x : s.nations.values()) if (StateAi.led(x) && n.id.equals(s.overlordOf(x.id))) {
            x.charter.loyalty = Math.max(0, x.charter.loyalty - 20);
            x.charter.note(server.overworld().getDayTime() / 24000L, "Horror at the massacre ordered by " + n.name + " (loyalty -20).");
        }
        // the native peoples and other nations' AI-led states trade with it no longer
        s.agreements.removeIf(g -> {
            if (g.type() != AgreementType.TRADE_AGREEMENT || !g.involves(n.id)) return false;
            Nation x = s.nations.get(g.other(n.id));
            return x != null && (Tribes.isTribe(x) || StateAi.led(x)) && !n.id.equals(s.overlordOf(x.id));
        });
    }

    // ------------------------------------------------------------------------------------------- the end of a war

    /** the nation holding the most of {@code nation}'s towns when every one of them is occupied; null while it still holds one */
    @Nullable
    public static UUID wholly(MinecraftServer server, WorldSnapshot s, UUID nation) { return wholly(SettlementService.townsOfNation(server, nation), s); }

    @Nullable
    public static UUID wholly(List<TownRecord> towns, WorldSnapshot s) {
        Map<UUID, Integer> k = new HashMap<>();
        for (TownRecord t : towns) {
            Occupation o = s.occupations.get(t.id());
            if (o == null) return null;
            k.merge(o.by, 1, Integer::sum);
        }
        return k.entrySet().stream().max(Map.Entry.comparingByValue()).map(Map.Entry::getKey).orElse(null);
    }

    /**
     * terms for a nation held whole for a day: "TOWNS" takes half its towns but leaves its capital, "CAPITAL" takes half its
     * towns, its capital first (the capital moves to the largest town left), "ANNEX" takes everything and the nation is
     * no more, "SUBJECT" makes it a subject, anything else leaves it as it was.
     */
    @Nullable
    public static String dictate(MinecraftServer server, WorldSnapshot s, Nation n, @Nullable Nation beaten, String terms) {
        if (beaten == null || s.relation(n.id, beaten.id) != Relation.WAR) return "You are not at war with them.";
        if (s.safe.contains(beaten.id)) return "Nobody of " + beaten.name + " is online: it is under truce until they are back.";
        if (!n.id.equals(wholly(server, s, beaten.id))) return "Terms can be dictated only to a nation whose every town is occupied, by the one that holds the most.";
        long now = server.overworld().getGameTime(), held = now - beaten.heldWhole;
        if (beaten.heldWhole <= 0 || held < DICTATE_AFTER) return "It must be held whole for a day first" + (beaten.heldWhole <= 0 ? "." : ": " + Math.max(1, (DICTATE_AFTER - held) / 1200) + " more minutes.");
        String what;
        if (beaten.id.equals(n.council.brother)) return "This is a civil war: reunite the nation instead (Council).";
        List<TownRecord> theirs = new ArrayList<>(SettlementService.townsOfNation(server, beaten.id));
        UUID seat = s.occupations.values().stream().filter(o -> o.owner.equals(beaten.id) && o.seat)
                .min(java.util.Comparator.comparingLong(o -> o.since)).map(o -> o.town).orElse(beaten.capital);      // where it was governed from at first
        if (terms.equals("ANNEX")) {
            for (TownRecord t : theirs) if (!s.occupations.get(t.id()).by.equals(n.id)) return "Only the one who holds every town can annex it: " + t.name() + " is held by another.";
            annex(server, s, n, beaten, theirs, now);
            return null;
        }
        if (terms.equals("SUBJECT")) {
            if (s.overlordOf(n.id) != null || s.overlordOf(beaten.id) != null) return "A subject can't have subjects, or a second overlord.";
            s.setRelation(n.id, beaten.id, Relation.ALLIANCE);
            DiplomacyService.bind(s, AgreementType.SUBJECT, n.id, beaten.id, now);
            what = "it becomes a subject of " + n.name;
        } else {
            int k = 0;
            boolean head = terms.equals("CAPITAL");
            if (head && theirs.size() < 2) return beaten.name + " has no other town: annex it whole, or leave it its capital.";
            if (head && (seat == null || !s.occupations.containsKey(seat) || !s.occupations.get(seat).by.equals(n.id))) return "Its capital is held by another.";
            if (head) theirs.sort(java.util.Comparator.comparing(t -> !t.id().equals(seat)));
            if (head || terms.equals("TOWNS")) {
                for (TownRecord t : theirs) {
                    Occupation o = s.occupations.get(t.id());
                    if (k >= theirs.size() / 2 || !head && t.id().equals(seat) || o == null || !o.by.equals(n.id)) continue;
                    s.occupations.remove(t.id());
                    Handover.town(server, s, t, n);
                    k++;
                }
            }
            s.setRelation(n.id, beaten.id, Relation.NEUTRAL);
            what = k == 0 ? "it keeps all its land" : n.name + " takes " + k + (k == 1 ? " town" : " towns") + (head ? ", its capital first" : "");
        }
        beaten.heldWhole = 0;
        for (TownRecord t : SettlementService.townsOfNation(server, beaten.id)) {
            Occupation o = s.occupations.get(t.id());
            if (o == null || !o.by.equals(n.id)) continue;
            s.occupations.remove(t.id());
            home(server, t, o, beaten);
        }
        DiplomacyService.broadcast(server, Component.literal("§6" + beaten.name + " is beaten and takes the peace " + n.name + " dictates: " + what + "."));
        return null;
    }

    /** the whole of a beaten nation becomes the victor's: towns, land, treasury and its AI-led states; its forces are disbanded */
    private static void annex(MinecraftServer server, WorldSnapshot s, Nation n, Nation beaten, List<TownRecord> theirs, long now) {
        List<UUID> states = s.nations.values().stream().filter(x -> StateAi.led(x) && beaten.id.equals(s.overlordOf(x.id))).map(x -> x.id).toList();
        for (TownRecord t : theirs) s.occupations.remove(t.id());
        beaten.capital = null;                                                 // (no moving of it from town to town on the way)
        for (TownRecord t : theirs) Handover.town(server, s, t, n);
        for (var e : s.claims.long2ObjectEntrySet()) if (beaten.id.equals(e.getValue())) e.setValue(n.id);
        n.treasury += Math.max(0, beaten.treasury);
        Market.leave(s, beaten.id, n.id);
        tell(server, beaten, "§4" + beaten.name + " has been annexed by " + n.name + " and is no more. You can found a new nation.");
        Disband.removeNation(server, s, beaten);
        if (s.overlordOf(n.id) == null) for (UUID x : states) {
            s.setRelation(n.id, x, Relation.ALLIANCE);
            DiplomacyService.bind(s, AgreementType.SUBJECT, n.id, x, now);
        }
        TerritoryService.refreshPopulation(server, s);
        DiplomacyService.broadcast(server, Component.literal("§6" + n.name + " has annexed " + beaten.name + " with its " + theirs.size() + (theirs.size() == 1 ? " town" : " towns") + ": the nation is no more."));
    }

    /** a peace gave land from one nation to another: towns whose hall stands on it go with it */
    public static void ceded(MinecraftServer server, WorldSnapshot s, Nation from, Nation to, long[] land) {
        if (land.length == 0) return;
        java.util.Set<Long> gone = new java.util.HashSet<>();
        for (long c : land) gone.add(c);
        for (TownRecord t : new ArrayList<>(SettlementService.townsOfNation(server, from.id)))
            if (gone.contains(new ChunkPos(t.centre()).toLong())) {
                s.occupations.remove(t.id());
                Handover.town(server, s, t, to);
                DiplomacyService.broadcast(server, Component.literal("§6" + t.name() + " passes from " + from.name + " to " + to.name + "."));
            }
    }

    private static void tell(MinecraftServer server, @Nullable Nation n, String msg) {
        if (n == null) return;
        for (ServerPlayer p : server.getPlayerList().getPlayers()) if (n.members.contains(p.getUUID())) p.sendSystemMessage(Component.literal(msg));
    }
}
