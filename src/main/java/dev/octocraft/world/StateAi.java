package dev.octocraft.world;

import dev.octocraft.network.OctoNetwork;
import dev.octocraft.town.TownData;
import dev.octocraft.town.TownState;
import dev.octocraft.war.ArmyService;
import dev.octocraft.war.Brigades;
import dev.octocraft.war.Division;
import dev.octocraft.war.DivisionTemplate;
import dev.octocraft.war.Formations;
import dev.octocraft.war.General;
import dev.octocraft.war.Operations;
import dev.octocraft.world.diplo.Agreement;
import dev.octocraft.world.diplo.AgreementType;
import dev.octocraft.world.diplo.DiplomacyService;
import dev.octocraft.world.diplo.Offer;
import dev.octocraft.world.law.LawService;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * States a player nation sets up and the game leads: a Dutch or British East India Company, a settler colony, a military
 * frontier. The founder hands over one or more of its towns, names the state, gives it a flag and writes its
 * {@link Charter}; from then on a governor runs it as the founder's subject: he builds and supplies its towns
 * ({@link StateTowns}), raises and commands its regiments, settles the land it is given, deals with its neighbours and the native
 * peoples, all by the same rules, goods and people as a player's nation.
 * <p>He never takes land: the state holds what its overlord gives it (its founding towns, then grants of land), its towns
 * grow and its settlers settle only there, and native land it conquers goes to the overlord.
 * <p>He is loyal or not: tribute, neglect and meddling wear loyalty down, gifts, trade and a free hand build it up. A state
 * of little loyalty won't answer its overlord's calls to arms, but it never breaks away, and its overlord can take it back
 * into its own nation whenever it likes.
 */
public final class StateAi {
    private StateAi() {}

    /** server ticks between a governor's rounds */
    public static int EVERY = 200;
    /** the most AI-led states one nation may have under it, and their towns */
    public static final int MAX_STATES = 4, MAX_TOWNS = 8;
    /** loyalty a change of the charter costs (a free hand: twice), what 10 money of a gift is worth */
    public static double CHANGE_LOYALTY = 6;
    /** below this it won't join its overlord's wars */
    public static final int ARMS_LOYALTY = 25;

    public enum Op { ESTABLISH, SET_TERMS, GIFT, ANNEX, SET_FLAG, AID }

    /** the fewest people a party of aid may be, the goods each of them can bring, what a newcomer's passage costs an unhappy state */
    public static final int AID_LEAST = 2, AID_LOAD = 40, PASSAGE = 5;

    public static boolean led(Nation n) { return n != null && n.charter != null; }

    // ------------------------------------------------------------------------------------------- the player's orders

    public static void handle(ServerPlayer p, int op, String target, CompoundTag data) {
        if (op < 0 || op >= Op.values().length) return;
        OctoWorldData od = OctoWorldData.get(p.server);
        WorldSnapshot s = od.state;
        Nation n = s.nationOf(p.getUUID());
        if (n == null) { OctoNetwork.feedback(p, Component.translatable("msg.octocraft.no_nation")); return; }
        if (!n.may(p.getUUID(), dev.octocraft.world.Council.Power.DIPLOMACY)) { OctoNetwork.feedback(p, Component.translatable("msg.octocraft.leader_only")); return; }
        Nation t = null;
        try { t = target.isEmpty() ? null : s.nations.get(UUID.fromString(target)); } catch (IllegalArgumentException ignored) {}
        String err = switch (Op.values()[op]) {
            case ESTABLISH -> establish(p.server, s, n, data);
            case SET_TERMS -> setTerms(p.server, s, n, t, data);
            case GIFT -> gift(p.server, s, n, t, data.getInt("money"));
            case ANNEX -> annex(p.server, s, n, t);
            case AID -> {
                UUID a = null, b = null;
                try { a = UUID.fromString(data.getString("from")); b = UUID.fromString(data.getString("to")); } catch (IllegalArgumentException ignored) {}
                yield a == null || b == null ? "Pick two towns." : aid(p.server, s, n, t, a, b, data.getInt("people"), data.getInt("goods"));
            }
            case SET_FLAG -> {
                Flag f = Flag.parse(data.getString("flag"));
                if (!mine(s, n, t) || f == null) yield "That isn't a state of yours.";
                t.flag = f.text();
                yield null;
            }
        };
        if (err != null) { OctoNetwork.feedback(p, Component.literal(err).withStyle(ChatFormatting.RED)); return; }
        od.setDirty();
        OctoNetwork.syncAll(p.server);
    }

    private static boolean mine(WorldSnapshot s, Nation n, @Nullable Nation t) { return led(t) && n.id.equals(s.overlordOf(t.id)); }

    /**
     * founds an AI-led state: {@code data}: name, colour, culture, flag, terms (Charter), towns (a list of ids, the first
     * its capital), funds from the founder's treasury. Null when done, else why not.
     */
    @Nullable
    public static String establish(MinecraftServer server, WorldSnapshot s, Nation n, CompoundTag data) {
        String name = data.getString("name").strip().replaceAll("\\s+", " ");
        if (name.length() < TerritoryService.NAME_MIN || name.length() > TerritoryService.NAME_MAX || !name.matches("[\\p{L}\\p{N} '\\-.&]+"))
            return "A name has " + TerritoryService.NAME_MIN + " to " + TerritoryService.NAME_MAX + " letters, numbers and simple punctuation.";
        for (Nation o : s.nations.values()) if (o.name.equalsIgnoreCase(name)) return "There is already a nation called " + name + ".";
        if (s.overlordOf(n.id) != null) return "A subject can't found states of its own.";
        long have = s.nations.values().stream().filter(x -> mine(s, n, x)).count();
        if (have >= MAX_STATES) return "You have " + MAX_STATES + " such states already.";
        List<TownRecord> towns = new ArrayList<>();
        for (String id : data.getString("towns").split(",")) {
            TownRecord t = null;
            try { t = OctoWorld.get(server).town(UUID.fromString(id)).orElse(null); } catch (IllegalArgumentException ignored) {}
            if (t == null || !n.id.equals(t.nation())) return "Pick one of your own towns for its capital.";
            if (t.id().equals(n.capital)) return t.name() + " is your capital: pick another town (send settlers to found one first).";
            if (!towns.contains(t)) towns.add(t);
        }
        if (towns.isEmpty()) return "Pick one of your own towns for its capital.";
        if (towns.size() > MAX_TOWNS) return "At most " + MAX_TOWNS + " towns.";
        int funds = Math.max(0, data.getInt("funds"));
        if (funds > n.treasury) return "Your treasury holds " + (int) n.treasury + ".";

        long now = server.overworld().getGameTime();
        Nation st = new Nation(UUID.randomUUID(), name, data.getInt("colour"), UUID.randomUUID());
        String culture = data.getString("culture");
        st.culture = culture.isEmpty() ? n.culture : Culture.byId(culture).id();
        Flag f = Flag.parse(data.getString("flag"));
        if (f != null) st.flag = f.text();
        Charter c = new Charter();
        c.setTerms(data.getCompound("terms"));
        c.founder = n.id;
        String governor = data.getString("governor").strip();
        c.governor = governor.matches("[\\p{L} '\\-.]{3,32}") ? governor : General.randomName(st.culture, new Random());
        c.changedAt = now;
        st.charter = c;
        st.laws.putAll(n.laws);
        st.politicalPower = 50;
        st.treasury = funds;
        n.treasury -= funds;
        s.nations.put(st.id, st);
        for (TownRecord t : towns) Handover.town(server, s, t, st);
        st.capital = towns.getFirst().id();
        for (TownRecord t : towns) SettlementService.alignCulture(server, st, t);
        DiplomacyService.bind(s, AgreementType.SUBJECT, n.id, st.id, now);
        DiplomacyService.bind(s, AgreementType.EMBASSY, n.id, st.id, now);
        DiplomacyService.bind(s, AgreementType.TRADE_AGREEMENT, n.id, st.id, now);
        s.setRelation(n.id, st.id, Relation.ALLIANCE);
        for (Nation e : s.nations.values())                                // it stands in the founder's wars
            if (!e.id.equals(st.id) && s.relation(n.id, e.id) == Relation.WAR) s.setRelation(st.id, e.id, Relation.WAR);
        Formations.ensure(s);
        TerritoryService.refreshPopulation(server, s);
        c.note(day(server), "Chartered by " + n.name + " with " + towns.getFirst().name() + " as its capital.");
        DiplomacyService.broadcast(server, Component.literal("§6" + n.name + " establishes the state of " + name + ", governed by " + c.governor + " from " + towns.getFirst().name() + "."));
        return null;
    }

    private static String setTerms(MinecraftServer server, WorldSnapshot s, Nation n, @Nullable Nation t, CompoundTag data) {
        if (!mine(s, n, t)) return "That isn't a state of yours.";
        Charter c = t.charter;
        CompoundTag old = c.terms();
        long now = server.overworld().getGameTime();
        Charter.Freedom before = c.freedom;
        c.setTerms(data.getCompound("terms"));
        if (c.terms().equals(old)) return null;
        double cost = switch (before) { case TIED -> 0; case SELF_GOVERNING -> CHANGE_LOYALTY / 2; case FREE_HAND -> CHANGE_LOYALTY * 2; };
        if (now - c.changedAt < 2 * LawService.DAY) cost *= 1.5;              // told twice in two days
        c.loyalty = Math.max(0, c.loyalty - cost);
        c.changedAt = now;
        c.note(day(server), "The charter was changed by " + n.name + (cost > 0 ? " (loyalty -" + Math.round(cost) + ")." : "."));
        tell(server, n, t.name + " takes its new charter" + (cost > 0 ? ": loyalty -" + Math.round(cost) + ", now " + (int) c.loyalty + "." : "."));
        return null;
    }

    private static String gift(MinecraftServer server, WorldSnapshot s, Nation n, @Nullable Nation t, int money) {
        if (!led(t)) return "Such gifts go to AI-led states.";
        if (money <= 0 || money > n.treasury) return "Your treasury holds " + (int) n.treasury + ".";
        n.treasury -= money;
        t.treasury += money;
        if (n.id.equals(s.overlordOf(t.id))) {
            double up = Math.min(20, 2.5 * Math.sqrt(money / 10.0));
            t.charter.loyalty = Math.min(100, t.charter.loyalty + up);
            tell(server, n, t.name + " thanks you for " + money + " money: loyalty +" + Math.round(up) + ", now " + (int) t.charter.loyalty + ".");
        }
        t.charter.note(day(server), n.name + " gave " + money + " money.");
        return null;
    }

    /** what a young town needs, in the order it is packed */
    private static final List<String> AID_GOODS = List.of("minecraft:bread", "minecraft:wheat", "minecraft:oak_log", "minecraft:cobblestone", "minecraft:brick", "minecraft:iron_ingot");

    /**
     * settlers and goods from a town of the overlord's to one of the state's: they leave the one and travel to the other.
     * Null when they are on their way, else why not.
     */
    @Nullable
    public static String aid(MinecraftServer server, WorldSnapshot s, Nation n, @Nullable Nation t, UUID from, UUID to, int people, int goods) {
        if (!mine(s, n, t)) return "That isn't a state of yours.";
        TownRecord a = OctoWorld.get(server).town(from).orElse(null), b = OctoWorld.get(server).town(to).orElse(null);
        if (a == null || b == null || !n.id.equals(a.nation()) || !t.id.equals(b.nation())) return "Pick one of your towns and one of " + t.name + "'s.";
        if (s.occupations.containsKey(from) || s.occupations.containsKey(to)) return (s.occupations.containsKey(from) ? a : b).name() + " is under enemy occupation.";
        TownData td = TownData.get(server);
        TownState st = td.state(from), dt = td.state(to);
        if (people < AID_LEAST) return "At least " + AID_LEAST + " people must go.";
        if (st.population < people + SettlementService.MIN_LEFT_BEHIND) return a.name() + " has " + st.population + " people, and " + SettlementService.MIN_LEFT_BEHIND + " must stay.";
        int coming = s.convoys.stream().filter(v -> v.bonded() && to.equals(v.transfer().destTown())).mapToInt(SettlerConvoy::settlers).sum();
        int beds = Math.max(0, dt.stats.housing - dt.population - coming);
        if (people > beds) return b.name() + " has beds for " + beds + " more" + (coming > 0 ? " besides those on their way" : "") + ". Its governor builds homes when it is nearly full.";
        if (!(BondedTrade.route(server.overworld(), a, b) instanceof SettlementService.Way w)) return "There is no way from " + a.name() + " to " + b.name() + ": over the sea it takes a port.";
        Map<String, Integer> load = new java.util.LinkedHashMap<>();
        int left = Math.max(0, Math.min(goods, people * AID_LOAD));
        List<String> order = new ArrayList<>(AID_GOODS);
        order.sort(java.util.Comparator.comparingInt(i -> dt.stockpile.getOrDefault(i, 0)));            // what it has least of first
        for (int pass = 0; pass < 2 && left > 0; pass++) for (String item : order) {
            int share = pass == 0 ? Math.max(1, left / 3) : left;
            int k = Math.min(Math.min(left, share), st.stockpile.getOrDefault(item, 0) / 2);
            if (k <= 0) continue;
            k = st.take(TownState.item(item), k);
            load.merge(item, k, Integer::sum);
            left -= k;
        }
        st.population -= people;
        dev.octocraft.town.TownService.recompute(st);
        dev.octocraft.town.TownService.sync(server, a, st);
        td.setDirty();
        long ticks = BondedTrade.dispatch(server, s, t.id, a.id(), a.centre(), b, people, load, new SettlerConvoy.Transfer(SettlerConvoy.Transfer.Kind.AID, null, b.id()), w);
        int packed = load.values().stream().mapToInt(Integer::intValue).sum();
        double up = Math.min(8, people * 0.25 + packed / 100.0);
        t.charter.loyalty = Math.min(100, t.charter.loyalty + up);
        tell(server, n, people + " settlers with " + packed + " goods leave " + a.name() + " for " + b.name() + ", arriving in " + SettlementService.duration(ticks) + ".");
        return null;
    }

    /**
     * below the happiness at which people come of themselves (harsh laws, hard times) the state pays newcomers their
     * passage, so it still grows as long as its overlord or its taxes fund it; one with good laws grows for nothing
     */
    private static void passage(MinecraftServer server, Nation n, Charter c, TownRecord t, long day) {
        TownState st = TownData.get(server).state(t.id());
        if (st.stats.happiness >= 50 || st.hunger > 0.1 || st.population >= st.stats.housing) return;
        if (n.treasury < PASSAGE * 10) { c.note(day, "Few come to " + t.name() + " of themselves, and the treasury can't pay their passage: settlers or money from the overlord would help."); return; }
        n.treasury -= PASSAGE;
        st.population++;
        dev.octocraft.town.TownService.recompute(st);
        dev.octocraft.town.TownService.sync(server, t, st);
        TownData.get(server).setDirty();
    }

    /** the state comes back into its overlord's nation: towns, treasury, regiments and all */
    private static String annex(MinecraftServer server, WorldSnapshot s, Nation n, @Nullable Nation t) {
        if (!mine(s, n, t)) return "That isn't a state of yours.";
        absorb(server, s, t, n);
        DiplomacyService.broadcast(server, Component.literal("§6" + n.name + " takes " + t.name + " back under its own rule."));
        return null;
    }

    /** everything of {@code t} passes to {@code n}, and {@code t} is no more */
    static void absorb(MinecraftServer server, WorldSnapshot s, Nation t, Nation n) {
        for (TownRecord town : new ArrayList<>(SettlementService.townsOfNation(server, t.id))) Handover.town(server, s, town, n);
        for (var e : s.claims.long2ObjectEntrySet()) if (t.id.equals(e.getValue())) e.setValue(n.id);
        Market.leave(s, t.id, n.id);
        n.treasury += t.treasury;
        n.debt += t.debt;
        n.repay += t.repay;
        List<Division> theirs = s.divisions.stream().filter(d -> t.id.equals(d.nation)).toList();
        for (Division d : theirs) s.divisions.set(s.divisions.indexOf(d), recolour(d, n.id));     // the regiments change their colours
        Disband.removeNation(server, s, t);
        TerritoryService.refreshPopulation(server, s);
    }

    /** the same division under another nation's flag */
    static Division recolour(Division d, UUID nation) {
        CompoundTag tag = d.toTag();
        tag.putUUID("nation", nation);
        return Division.fromTag(tag);
    }

    // ------------------------------------------------------------------------------------------- the governors' rounds

    private static long day(MinecraftServer server) { return server.overworld().getDayTime() / 24000L; }

    /** the state whose town is looked at next (one town a round: the search for a site is the dear part) */
    private static final Map<UUID, Integer> TURN = new HashMap<>();

    public static void clear() { TURN.clear(); ARMS.clear(); StateTowns.clear(); }

    public static void tick(MinecraftServer server) {
        long now = server.overworld().getGameTime();
        if (now % 20 != 11) return;
        OctoWorldData data = OctoWorldData.get(server);
        WorldSnapshot s = data.state;
        boolean changed = false;
        int slots = Math.max(1, EVERY / 20);
        for (Nation n : new ArrayList<>(s.nations.values())) {
            if (!led(n) || Math.floorMod(now / 20 + n.id.hashCode(), slots) != 0) continue;
            try {
                round(server, s, n, now);
            } catch (RuntimeException e) {                                  // one state's trouble never stops the server
                dev.octocraft.Octocraft.LOGGER.error("The governor of {} failed", n.name, e);
            }
            changed = true;
        }
        if (changed) { data.setDirty(); OctoNetwork.syncAll(server); }
    }

    /** devtests: a round at once */
    public static void roundNow(MinecraftServer server, Nation n) { round(server, OctoWorldData.get(server).state, n, server.overworld().getGameTime()); }

    private static void round(MinecraftServer server, WorldSnapshot s, Nation n, long now) {
        Charter c = n.charter;
        long day = day(server);
        List<TownRecord> towns = SettlementService.townsOfNation(server, n.id);
        if (towns.isEmpty()) { c.doing = "It holds no town."; return; }
        if (n.capital == null) n.capital = towns.getFirst().id();
        Nation lord = lord(s, n);
        loyalty(server, s, n, lord, EVERY / (double) LawService.DAY);
        if (!s.nations.containsKey(n.id)) return;
        if (lord != null && c.freedom == Charter.Freedom.TIED) { n.laws.clear(); n.laws.putAll(lord.laws); }
        peaceWithLord(s, n, lord);
        int turn = TURN.merge(n.id, 1, Integer::sum);
        TownRecord t = towns.get(Math.floorMod(turn, towns.size()));
        c.doing = StateTowns.run(server, s, n, c, t, t.id().equals(armoury(server, towns).id()) ? ARMS.getOrDefault(n.id, List.of()) : List.of(), day);
        if (turn % 2 == 0 && !s.occupations.containsKey(t.id())) passage(server, n, c, t, day);
        if (turn % 3 == 0) Market.governor(server, s, n, towns, StateTowns.wants(n, TownData.get(server).state(towns.getFirst().id())), towns.getFirst());
        army(server, s, n, c, towns, now, day);
        if (turn % 6 == 0) settle(server, s, n, c, towns, now, day);
        if (turn % 9 == 0) natives(server, s, n, c, towns, now, day);
    }

    @Nullable
    private static Nation lord(WorldSnapshot s, Nation n) {
        UUID o = s.overlordOf(n.id);
        return o == null ? null : s.nations.get(o);
    }

    // ------------------------------------------------------------------------------------------- loyalty

    /** what moves loyalty each day, for the screen and the tick: {reason, points a day} */
    public static List<Object[]> feelings(WorldSnapshot s, Nation n) {
        List<Object[]> out = new ArrayList<>();
        Nation lord = lord(s, n);
        if (lord == null || n.charter == null) return out;
        Charter c = n.charter;
        out.add(new Object[] {c.freedom.title, switch (c.freedom) { case TIED -> -1.0; case SELF_GOVERNING -> 0.5; case FREE_HAND -> 1.5; }});
        Agreement g = s.agreement(AgreementType.SUBJECT, lord.id, n.id);
        if (g != null && g.tribute() != null) {
            if (g.tribute().share > 0) out.add(new Object[] {"Tribute of " + g.tribute().share + "%", -g.tribute().share / 4.0});
            else out.add(new Object[] {"Tribute in goods", -2.0});
            if (g.tribute().desire > 0) out.add(new Object[] {"Tribute it can't pay", -g.tribute().desire / 20.0});
        }
        boolean trade = s.trades(lord.id, n.id);
        out.add(new Object[] {trade ? "Trade with the overlord" : "Shut out of the overlord's trade", trade ? 1.0 : -3.0});
        if (s.atWar(lord.id)) {
            boolean together = s.nations.values().stream().anyMatch(e -> s.relation(lord.id, e.id) == Relation.WAR && s.relation(n.id, e.id) == Relation.WAR);
            if (together && c.war == Charter.War.DEFENSIVE) out.add(new Object[] {"Drawn into the overlord's war", -1.5});
        }
        if (n.unpaid) out.add(new Object[] {"An empty treasury", -1.0});
        if (n.population > 60 && c.loyalty > 40) out.add(new Object[] {"Grown enough to stand alone", -0.5});
        return out;
    }

    private static void loyalty(MinecraftServer server, WorldSnapshot s, Nation n, @Nullable Nation lord, double days) {
        if (lord == null) return;
        Charter c = n.charter;
        double before = c.loyalty, sum = 0;
        for (Object[] f : feelings(s, n)) sum += (double) f[1];
        c.loyalty = Math.max(0, Math.min(100, c.loyalty + sum * days));
        if (before >= 30 && c.loyalty < 30) tell(server, lord, "§c" + n.name + " grows restless: loyalty " + (int) c.loyalty + ". Ease its tribute, send a gift or leave it a freer hand.");
        if (before >= ARMS_LOYALTY && c.loyalty < ARMS_LOYALTY) tell(server, lord, "§c" + n.name + " will not answer your calls to arms any more (loyalty " + (int) c.loyalty + ").");
    }

    /** it was drawn into its overlord's wars, and it leaves them when the overlord makes peace */
    private static void peaceWithLord(WorldSnapshot s, Nation n, @Nullable Nation lord) {
        if (lord == null) return;
        for (Nation e : s.nations.values()) {
            if (s.relation(n.id, e.id) != Relation.WAR || s.relation(lord.id, e.id) == Relation.WAR) continue;
            if (Tribes.isTribe(e) && n.charter.natives == Charter.Natives.CONQUEST) continue;    // its own war
            if (Tribes.isTribe(e)) continue;                                // a people makes its own peace (NativeDiplomacy)
            s.setRelation(n.id, e.id, Relation.NEUTRAL);
        }
    }

    // ------------------------------------------------------------------------------------------- the army

    /** the day a state last asked its overlord for land */
    private static final Map<UUID, Long> ASKED = new HashMap<>();

    /** what its next regiment lacks ("item=amount"), for the town with the armoury */
    private static final Map<UUID, List<String>> ARMS = new HashMap<>();

    private static TownRecord armoury(MinecraftServer server, List<TownRecord> towns) {
        TownData td = TownData.get(server);
        TownRecord best = towns.getFirst();
        double score = -1;
        for (TownRecord t : towns) {
            TownState st = td.state(t.id());
            double q = (st.stats == null ? 0 : st.stats.barracks) * 2 + StateTowns.count(st, "armoury") * 200 + st.population;
            if (q > score) { score = q; best = t; }
        }
        return best;
    }

    /** regiments it means to keep up */
    private static int wanted(WorldSnapshot s, Nation n, Charter c, int towns) {
        int aim = c.aim(Charter.Aim.ARMY);
        if (aim == 0) return 0;
        double k = Math.max(1, n.population / 45.0) * aim / 2.0;
        if (s.atWar(n.id)) k *= 1.5;
        return (int) Math.max(1, Math.min(10, Math.round(k)));
    }

    private static void army(MinecraftServer server, WorldSnapshot s, Nation n, Charter c, List<TownRecord> towns, long now, long day) {
        List<Division> mine = s.divisions.stream().filter(d -> n.id.equals(d.nation)).toList();
        if (n.unpaid && mine.size() > 1 && !s.atWar(n.id)) {                // it can't pay them: the last raised goes home
            Division d = mine.getLast();
            if (d.stationed()) { c.note(day, d.name + " is paid off: the treasury is empty."); ArmyService.disband(server, s, n, d.id.toString()); return; }
        }
        TownRecord a = armoury(server, towns);
        TownState st = TownData.get(server).state(a.id());
        if (mine.size() < wanted(s, n, c, towns.size()) && !n.unpaid) {
            Formations.ensure(s);
            Formations.Tier first = c.aim(Charter.Aim.ARMY) >= 3 && mine.size() >= 1 ? Formations.Tier.LINE : Formations.Tier.MILITIA;
            DivisionTemplate later = first == Formations.Tier.LINE ? modern(s, n) : null;          // with machine guns and quick-firers, once it has them
            String err = later == null ? "" : ArmyService.train(server, s, n, later.id.toString(), a.id().toString());
            if (err != null) err = ArmyService.train(server, s, n, Formations.id(n.id, first).toString(), a.id().toString());
            if (err != null && first != Formations.Tier.MILITIA) err = ArmyService.train(server, s, n, Formations.id(n.id, Formations.Tier.MILITIA).toString(), a.id().toString());
            // a young state hasn't the people for a regiment: half of one, to begin with
            DivisionTemplate small = mine.isEmpty() ? garrison(s, n, 2) : null;
            if (err != null && small != null) err = ArmyService.train(server, s, n, small.id.toString(), a.id().toString());
            if (err != null && small != null && n.population < 60) {           // or a single company
                small = garrison(s, n, 1);
                err = ArmyService.train(server, s, n, small.id.toString(), a.id().toString());
            }
            if (err == null) {
                ARMS.remove(n.id);
                c.note(day, a.name() + " raises the " + s.divisions.getLast().name + ".");
            } else {
                DivisionTemplate t = small != null ? small : s.templates.stream().filter(x -> x.id.equals(Formations.id(n.id, Formations.Tier.MILITIA))).findFirst().orElse(null);
                if (t != null) ARMS.put(n.id, StateTowns.bill(t.stats(s, n).equipment, st));
            }
        } else {
            // the army it has is large enough: better rifles for it, when it knows how to make them (war.Rearm hands them out)
            int old = !dev.octocraft.world.tech.TechService.allowed(s, n, "recipe:magazine_rifle") ? 0
                    : mine.stream().mapToInt(d -> d.stats().equipment.getOrDefault("octocraft:rifle", 0)).sum();
            java.util.Map<String, Integer> kit = new java.util.LinkedHashMap<>();
            if (old > 0) kit.put("octocraft:magazine_rifle", old);
            if (c.aim(Charter.Aim.ARMY) >= 3) for (String gun : List.of("machine_gun", "qf_gun"))     // and guns in store for the next regiment
                if (dev.octocraft.world.tech.TechService.allowed(s, n, "recipe:" + gun) && st.stockpile.getOrDefault("octocraft:" + gun, 0) < 2) kit.put("octocraft:" + gun, 2);
            if (!kit.isEmpty()) ARMS.put(n.id, StateTowns.bill(kit, st)); else ARMS.remove(n.id);
        }
        if (mine.isEmpty()) return;

        General g = s.generals.stream().filter(x -> n.id.equals(x.nation) && !x.atSchool()).findFirst().orElse(null);
        if (g == null) {
            if (n.treasury < General.COST * 1.3) return;
            if (Operations.raise(server, s, n, "") != null) return;
            g = s.generals.getLast();
            c.note(day, g.title() + " takes command of its troops.");
        }
        Set<UUID> his = new HashSet<>(g.army());
        for (Division d : mine) {
            if (d.training() || d.detachment() || his.contains(d.id) || his.size() >= Brigades.MAX) continue;
            if (g.division == null) Operations.assign(s, n, g.id.toString(), d.id.toString());
            else Operations.attach(s, n, g.id.toString(), d.id.toString());
            his.add(d.id);
        }
        if (his.isEmpty()) return;
        command(server, s, n, c, g, towns, now, day);
    }

    /** its own line regiment with the support weapons it has learnt to make (null: none yet) */
    @Nullable
    private static DivisionTemplate modern(WorldSnapshot s, Nation n) {
        boolean mg = dev.octocraft.world.tech.TechService.allowed(s, n, "unit:mg_company"), qf = dev.octocraft.world.tech.TechService.allowed(s, n, "unit:qf_battery");
        if (!s.techOn || !mg && !qf) return null;
        String kind = (mg ? "mg" : "") + (qf ? "qf" : "");
        UUID id = UUID.nameUUIDFromBytes(("octocraft:modern:" + kind + n.id).getBytes(java.nio.charset.StandardCharsets.UTF_8));
        for (DivisionTemplate t : s.templates) if (t.id.equals(id)) return t;
        DivisionTemplate t = new DivisionTemplate(id, n.id, qf ? "Regiment with Guns" : "Machine-gun Regiment");
        List<String> slots = new ArrayList<>(List.of("light_infantry", "light_infantry", "light_infantry"));
        if (mg) slots.add("mg_company");
        if (qf) slots.add("qf_battery");
        while (slots.size() < DivisionTemplate.LINE) slots.add("");
        slots.addAll(List.of("hq", "supply_company"));
        while (slots.size() < DivisionTemplate.LINE + DivisionTemplate.SUPPORT) slots.add("");
        t.setSlots(slots);
        s.templates.add(t);
        return t;
    }

    /** two companies of militia, or one: what a state raises before it can fill a regiment */
    private static DivisionTemplate garrison(WorldSnapshot s, Nation n, int companies) {
        UUID id = UUID.nameUUIDFromBytes(("octocraft:garrison:" + (companies == 1 ? "one:" : "") + n.id).getBytes(java.nio.charset.StandardCharsets.UTF_8));
        for (DivisionTemplate t : s.templates) if (t.id.equals(id)) return t;
        DivisionTemplate t = new DivisionTemplate(id, n.id, companies == 1 ? "Town Guard" : "Garrison Company");
        List<String> slots = new ArrayList<>(java.util.Collections.nCopies(companies, "militia"));
        while (slots.size() < DivisionTemplate.LINE + DivisionTemplate.SUPPORT) slots.add("");
        t.setSlots(slots);
        s.templates.add(t);
        return t;
    }

    /** where the general stands or strikes: before a town the enemy is near, else by the charter's word on war */
    private static void command(MinecraftServer server, WorldSnapshot s, Nation n, Charter c, General g, List<TownRecord> towns, long now, long day) {
        g.risk = switch (c.war) { case DEFENSIVE -> General.Risk.LOW; case LOYAL -> General.Risk.MEDIUM; case BOLD -> General.Risk.HIGH; };
        if (Brigades.fighting(g)) return;                                  // in the thick of it: his battle is his own
        List<Division> foes = new ArrayList<>();
        boolean war = false;
        for (Nation e : s.nations.values()) if (!e.id.equals(n.id) && s.fights(n.id, e.id)) war = true;
        if (war) for (Division d : s.divisions) if (d.placed && !d.training() && d.embarked.isEmpty() && s.fights(n.id, d.nation)) foes.add(d);
        double own = 0, hx = 0, hz = 0;
        int k = 0;
        for (Division d : s.divisions) if (g.army().contains(d.id)) { own += Operations.power(d); hx += d.x; hz += d.z; k++; }
        if (k == 0) return;
        hx /= k; hz /= k;
        // a town with the enemy before it
        TownRecord threatened = null;
        double near = 900;
        for (Division f : foes) for (TownRecord t : towns) {
            double d = Math.hypot(f.x - t.centre().getX(), f.z - t.centre().getZ());
            if (d < near) { near = d; threatened = t; }
        }
        if (threatened != null) {
            order(server, s, n, c, g, General.Plan.DEFEND, threatened.centre().getX(), threatened.centre().getZ(), "", "to stand before " + threatened.name(), day);
            return;
        }
        if (!war) {
            if (g.plan != General.Plan.NONE) Operations.operation(server, s, n, g.id.toString(), "RETURN");
            return;
        }
        if (c.war != Charter.War.DEFENSIVE || s.overlordOf(n.id) == null) {
            double need = c.war == Charter.War.BOLD ? 1.0 : 1.3;
            double[] best = null;
            String what = "", id = "";
            double bd = c.war == Charter.War.BOLD ? 6000 : 3500;
            for (TownRecord t : OctoWorld.get(server).towns()) {
                if (t.nation() == null || !s.fights(n.id, t.nation())) continue;
                double d = Math.hypot(t.centre().getX() - hx, t.centre().getZ() - hz);
                if (d >= bd || power(foes, t.centre().getX(), t.centre().getZ(), 500) * need > own) continue;
                bd = d; best = new double[] {t.centre().getX(), t.centre().getZ()}; what = t.name(); id = t.id().toString();
            }
            for (Nation e : s.nations.values()) {                            // native villages at war with it, built or not
                if (!Tribes.isTribe(e) || s.relation(n.id, e.id) != Relation.WAR) continue;
                for (int i = 0; i + 2 < e.homeland.length; i += 3) {
                    double x = e.homeland[i] * 16 + 8, z = e.homeland[i + 1] * 16 + 8, d = Math.hypot(x - hx, z - hz);
                    if (d < bd) { bd = d; best = new double[] {x, z}; what = "the " + e.name; id = ""; }
                }
            }
            if (best != null) {
                order(server, s, n, c, g, General.Plan.OFFENSIVE, best[0], best[1], id, "against " + what, day);
                return;
            }
        }
        TownRecord cap = towns.stream().filter(t -> t.id().equals(n.capital)).findFirst().orElse(towns.getFirst());
        order(server, s, n, c, g, General.Plan.DEFEND, cap.centre().getX(), cap.centre().getZ(), "", "to guard " + cap.name(), day);
    }

    private static double power(List<Division> foes, double x, double z, double r) {
        double p = 0;
        for (Division f : foes) if (Math.hypot(f.x - x, f.z - z) < r) p += Operations.power(f);
        return p;
    }

    private static void order(MinecraftServer server, WorldSnapshot s, Nation n, Charter c, General g, General.Plan plan, double x, double z, String target, String why, long day) {
        if (g.plan == plan && Math.hypot(g.tx - x, g.tz - z) < 60) return;     // he is about it
        String err = Operations.operation(server, s, n, g.id.toString(), plan.name() + "|" + x + "|" + z + (target.isEmpty() ? "" : "|" + target));
        if (err == null) c.note(day, g.name + " is ordered " + why + ".");
    }

    // ------------------------------------------------------------------------------------------- settlements

    /** devtests: looks for a place to settle at once */
    public static void settleNow(MinecraftServer server, Nation n) {
        settle(server, OctoWorldData.get(server).state, n, n.charter, SettlementService.townsOfNation(server, n.id), server.overworld().getGameTime(), day(server));
    }

    /** every chunk a new settlement at this chunk would hold is the state's own already */
    private static boolean given(WorldSnapshot s, Nation n, int cx, int cz) {
        int r = SettlementTier.SETTLEMENT.claimRadius;
        for (int dx = -r; dx <= r; dx++) for (int dz = -r; dz <= r; dz++) if (!n.id.equals(s.claims.get(ChunkPos.asLong(cx + dx, cz + dz)))) return false;
        return true;
    }

    /** settlers go only to land the overlord has given the state */
    private static void settle(MinecraftServer server, WorldSnapshot s, Nation n, Charter c, List<TownRecord> towns, long now, long day) {
        if (c.expansion == Charter.Expansion.NONE || towns.size() >= MAX_TOWNS) return;
        for (Nation e : s.nations.values()) if (!Tribes.isTribe(e) && s.relation(n.id, e.id) == Relation.WAR) return;   // (a quarrel with natives stops nobody)
        boolean eager = c.expansion == Charter.Expansion.EAGER;
        for (SettlerConvoy v : s.convoys) if (n.id.equals(v.nation())) return;       // one party at a time
        int need = eager ? 20 : 30;
        TownData td = TownData.get(server);
        TownRecord from = towns.stream().filter(t -> td.state(t.id()).population >= need)
                .max(java.util.Comparator.comparingInt(t -> td.state(t.id()).population)).orElse(null);
        if (from == null) return;
        ServerLevel level = server.overworld();
        int min = dev.octocraft.OctoConfig.MIN_CHUNKS_BETWEEN_TOWNS.get() + 1;
        Random r = new Random(now ^ n.id.getLeastSignificantBits());
        var natives = s.nativeLand();
        int[] best = null;
        double worth = -1e9;
        // the state's own land far enough from every town; a careful governor stays near his
        List<ChunkPos> open = new ArrayList<>();
        for (var e : s.claims.long2ObjectEntrySet()) {
            if (!n.id.equals(e.getValue())) continue;
            ChunkPos p = new ChunkPos(e.getLongKey());
            int near = OctoWorld.get(server).chunksToNearestTown(level.dimension(), new BlockPos(p.getMiddleBlockX(), 64, p.getMiddleBlockZ()));
            if (near < min || !eager && near > min * 3 || natives.get(p.toLong()) != null || !given(s, n, p.x, p.z)) continue;
            open.add(p);
        }
        if (open.isEmpty()) { c.note(day, from.name() + " could spare settlers, but there is no room for a new town on the state's land: its overlord can give it some.");
            Nation lord = s.nations.get(s.overlordOf(n.id) == null ? n.id : s.overlordOf(n.id));
            if (lord != null && lord != n && day - ASKED.getOrDefault(n.id, -99L) >= 10) {
                ASKED.put(n.id, day);
                tell(server, lord, "§6" + n.name + " has people to spare but no land for a new town. You can give it some on the map.");
            }
            return;
        }
        for (int i = 0; i < 24; i++) {
            ChunkPos p = open.get(r.nextInt(open.size()));
            int cx = p.x, cz = p.z;
            double dist = Math.hypot(cx - (from.centre().getX() >> 4), cz - (from.centre().getZ() >> 4));
            if (Seas.isOpenSea(level, cx, cz)) continue;
            double q = -Math.abs(dist - min * 1.4) * 0.05;
            for (String res : dev.octocraft.town.Deposits.DEFS.server().keySet())
                if (dev.octocraft.world.tech.TechService.sees(s, n, res)) q += dev.octocraft.town.Deposits.richness(res, cx * 16 + 8, cz * 16 + 8, false) * (1 + c.aim(Charter.Aim.FARMS) * 0.5);
            if (Seas.isOpenSea(level, cx + 3, cz) || Seas.isOpenSea(level, cx - 3, cz) || Seas.isOpenSea(level, cx, cz + 3) || Seas.isOpenSea(level, cx, cz - 3)) q += 0.4 * c.aim(Charter.Aim.TRADE);
            if (q > worth) { worth = q; best = new int[] {cx * 16 + 8, cz * 16 + 8}; }
        }
        if (best == null) return;
        // dry, gentle ground for the hall
        for (int i = 0; i < 12; i++) {
            int x = best[0] + (i == 0 ? 0 : r.nextInt(65) - 32), z = best[1] + (i == 0 ? 0 : r.nextInt(65) - 32);
            if (!given(s, n, x >> 4, z >> 4)) continue;
            int lo = Integer.MAX_VALUE, hi = Integer.MIN_VALUE;
            boolean wet = false;
            for (int[] d : new int[][] {{0, 0}, {10, 10}, {-10, 10}, {10, -10}, {-10, -10}}) {
                level.getChunk((x + d[0]) >> 4, (z + d[1]) >> 4);
                int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x + d[0], z + d[1]);
                lo = Math.min(lo, y); hi = Math.max(hi, y);
                if (!level.getFluidState(new BlockPos(x + d[0], y - 1, z + d[1])).isEmpty()) wet = true;
            }
            if (wet || hi - lo > 5) continue;
            String name = placeName(n, towns, r);
            Component err = SettlementService.sendSettlers(server, s, n, from, SettlementService.SETTLERS, x, z, name);
            if (err == null) c.note(day, "Settlers leave " + from.name() + " to found " + name + ".");
            else c.note(day, "No settlers can go out yet: " + err.getString());
            return;
        }
    }

    private static final String[] FORT = {"Fort %s", "%s Landing", "New %s", "%s's Rest", "Port %s", "%s Hill", "%s Station", "Mount %s"};

    private static String placeName(Nation n, List<TownRecord> towns, Random r) {
        for (int i = 0; i < 20; i++) {
            String[] who = General.randomName(n.culture, r).split(" ");
            String name = String.format(FORT[r.nextInt(FORT.length)], who[who.length - 1]);
            if (name.length() <= 30 && towns.stream().noneMatch(t -> t.name().equals(name))) return name;
        }
        return n.name.substring(0, Math.min(20, n.name.length())) + " " + (towns.size() + 1);
    }

    // ------------------------------------------------------------------------------------------- native peoples

    private static void natives(MinecraftServer server, WorldSnapshot s, Nation n, Charter c, List<TownRecord> towns, long now, long day) {
        if (c.natives == Charter.Natives.DISTANT) return;
        TownRecord cap = towns.getFirst();
        Nation best = null;
        double bd = 2500;
        for (Nation e : s.nations.values()) {
            if (!Tribes.isTribe(e)) continue;
            for (int i = 0; i + 2 < e.homeland.length; i += 3)
                for (TownRecord t : towns) {
                    double d = Math.hypot(e.homeland[i] * 16 - t.centre().getX(), e.homeland[i + 1] * 16 - t.centre().getZ());
                    if (d < bd) { bd = d; best = e; }
                }
        }
        if (best == null) return;
        boolean war = s.relation(n.id, best.id) == Relation.WAR;
        if (c.natives == Charter.Natives.FRIENDLY) {
            if (war) { DiplomacyService.offer(server, s, n, best, Offer.Kind.PEACE, 10); return; }
            if (!s.hasEmbassy(n.id, best.id)) { DiplomacyService.offer(server, s, n, best, Offer.Kind.EMBASSY, 0); if (s.hasEmbassy(n.id, best.id)) c.note(day, "Envoys are received by the " + best.name + "."); return; }
            if (s.agreement(AgreementType.TRADE_AGREEMENT, n.id, best.id) == null) {
                DiplomacyService.offer(server, s, n, best, Offer.Kind.TRADE_AGREEMENT, 0);
                if (s.agreement(AgreementType.TRADE_AGREEMENT, n.id, best.id) != null) c.note(day, "A trade agreement with the " + best.name + ".");
                else if (n.treasury > 150 && dev.octocraft.world.diplo.NativeDiplomacy.gift(server, s, n, best, 30, "") == null) c.note(day, "A gift of 30 money to the " + best.name + ".");
            }
            return;
        }
        // conquest, for the overlord: only with a force that can carry it
        if (war || lord(s, n) == null) return;
        double own = 0;
        for (Division d : s.divisions) if (n.id.equals(d.nation) && !d.training() && d.orgShare() > 0.7) own += d.men;
        int need = c.war == Charter.War.BOLD ? 30 : 60;
        if (own < need || n.unpaid) return;
        if (DiplomacyService.declareWar(server, s, n, best, false) == null) c.note(day, "War on the " + best.name + ": " + (int) own + " men against their villages.");
    }

    // ------------------------------------------------------------------------------------------- answering offers

    /** the governor's answer to an offer just made to his state, with his reason */
    public static void answer(MinecraftServer server, WorldSnapshot s, Offer o) {
        Nation n = s.nations.get(o.to()), from = s.nations.get(o.from());
        if (!led(n) || from == null) return;
        Charter c = n.charter;
        Nation lord = lord(s, n);
        boolean fromLord = lord != null && lord.id.equals(from.id);
        boolean war = s.relation(n.id, from.id) == Relation.WAR;
        boolean lordsEnemy = lord != null && s.relation(lord.id, from.id) == Relation.WAR;
        String no = null;
        if (o.give().length > 0 && lord != null && !fromLord) no = "it takes no land but from " + lord.name;
        else switch (o.kind()) {
            case EMBASSY -> { if (war || lordsEnemy) no = "not while there is war between us"; }
            case TRADE_AGREEMENT -> {
                if (war || lordsEnemy) no = "not while there is war between us";
                else if (!fromLord && c.freedom == Charter.Freedom.TIED) no = "its trade is for " + lord0(lord) + " to grant";
            }
            case REQUEST_ACCESS, DEFENSIVE_PACT -> { if (!fromLord) no = lord != null ? "that is for " + lord.name + " to decide" : "it trusts its own arms"; }
            case ALLIANCE -> { if (lord != null) no = "that is for " + lord.name + " to decide"; else if (!s.trades(n.id, from.id)) no = "you are no friends of theirs yet (a trade agreement first)"; }
            case NON_AGGRESSION -> { if (lord != null && !fromLord && c.freedom == Charter.Freedom.TIED) no = "that is for " + lord.name + " to decide"; }
            case CALL_TO_ARMS -> { if (!fromLord) no = "it fights only beside its overlord"; else if (c.loyalty < ARMS_LOYALTY) no = "it has no heart for your wars (loyalty " + (int) c.loyalty + ")"; }
            case LAND_EXCHANGE -> {
                boolean town = false;
                for (long l : o.take()) for (TownRecord t : SettlementService.townsOfNation(server, n.id)) if (t.claims(new ChunkPos(l))) town = true;
                if (town) no = "it gives up no town land";
                else if (o.give().length < o.take().length && !(fromLord && c.loyalty >= 60)) no = "it would give more land than it gets";
            }
            case ULTIMATUM -> {
                double mine = strength(s, n, lord), theirs = strength(s, from, null);
                boolean town = false;
                for (long l : o.take()) for (TownRecord t : SettlementService.townsOfNation(server, n.id)) if (new ChunkPos(t.centre()).toLong() == l) town = true;
                if (town || mine * 2.5 > theirs) no = "it will fight for its land";
            }
            case VASSALISE -> { if (lord != null) no = "it has an overlord"; else if (strength(s, n, null) * 3 > strength(s, from, null)) no = "it means to stay free"; }
            case SUBMIT -> no = "it takes no subjects";
            case PEACE -> no = peace(server, s, n, from, lord, o);
            case EMANCIPATION -> { if (strength(s, n, lord) > strength(s, from, null) * 0.7) no = "it won't be told its laws"; }
            case BONDED_SALE -> no = "its governor buys no one";
            case MESSAGE -> { s.offers.remove(o); c.note(day(server), from.name + " writes: \"" + o.message() + "\""); return; }
        }
        Component err = null;
        if (no == null) err = DiplomacyService.accept(server, s, n, o);
        else DiplomacyService.decline(server, s, n, o);
        String line = n.name + (no == null && err == null ? " accepts your " : " refuses your ") + o.kind().title().getString().toLowerCase()
                + (no != null ? ": " + no : err != null ? ": " + err.getString() : "") + ".";
        tell(server, from, line);
        c.note(day(server), (no == null && err == null ? "Accepted " : "Refused ") + from.name + "'s " + o.kind().title().getString().toLowerCase() + (no == null ? "" : ": " + no) + ".");
    }

    private static String lord0(@Nullable Nation lord) { return lord == null ? "no one" : lord.name; }

    /** why it refuses these terms of peace; null if it takes them */
    @Nullable
    private static String peace(MinecraftServer server, WorldSnapshot s, Nation n, Nation from, @Nullable Nation lord, Offer o) {
        if (lord != null && s.relation(lord.id, from.id) == Relation.WAR) return "it makes peace when " + lord.name + " does";
        double mine = strength(s, n, lord), theirs = strength(s, from, null);
        boolean losing = mine < theirs * 0.6;
        if (o.subject() != null && !(mine * 4 < theirs)) return "it will not be a subject";
        for (TownRecord t : SettlementService.townsOfNation(server, n.id))
            for (long l : o.take()) if (new ChunkPos(t.centre()).toLong() == l && !(mine * 4 < theirs)) return "it will not give up " + t.name();
        if (o.take().length > o.give().length && !losing) return "it is not beaten: no land for peace";
        if (mine > theirs * 1.8 && o.give().length == 0) return "it is winning";
        return null;
    }

    private static double strength(WorldSnapshot s, Nation n, @Nullable Nation with) {
        double p = 10;
        for (Division d : s.divisions) if (n.id.equals(d.nation) || with != null && with.id.equals(d.nation)) p += Operations.power(d);
        return p;
    }

    private static void tell(MinecraftServer server, Nation n, String msg) {
        for (ServerPlayer p : server.getPlayerList().getPlayers()) if (n.members.contains(p.getUUID())) p.sendSystemMessage(Component.literal(msg));
    }
}
