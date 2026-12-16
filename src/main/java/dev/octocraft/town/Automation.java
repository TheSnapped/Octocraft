package dev.octocraft.town;

import dev.octocraft.world.SettlementTier;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import net.minecraft.world.item.Item;

/**
 * The town's automation ({@link TownState#automate}, off by default): every few seconds it adds up what the town is
 * short of (building sites and repairs, food, what its own workshops and engines use, the stock ledger's "always keep",
 * luxuries, the next town level), works each back through the recipes to raw materials, and sets the lines of every
 * production facility (workshops, mines, farms, plantations, camps, fisheries...) to make it. The villagers who gather by
 * hand go to the materials that are wanted first.
 * <p>
 * A line keeps in mind what its owner had it make ({@link PlacedBuilding.Line#own}) and goes back to that once nothing is
 * short, or when the automation is switched off. Paused buildings, buildings left out ({@link PlacedBuilding#noAuto}) and
 * ones the owner allows no workers are never touched.
 */
public final class Automation {
    /** seconds between two looks, the least time a line stays with a product, and the most lines put on one product */
    public static final int EVERY = 5, HOLD = 45;
    private static final int LINES = 3;
    /** raw materials are got ready for this many cycles at a time, not for the whole job at once */
    private static final int BATCH = 20;
    private static final double NONE = 1e9;
    private static final String SITES = "the building sites";

    /** a recipe a standing building can run now, with the building */
    private record Source(PlacedBuilding b, BuildingType.Production p, BuildingType.Recipe r) {}

    /** one good to make: how much of it is short (0: enough for now, lines on it just carry on) */
    private static final class Want {
        final String key;
        final String why;
        int n;
        /** its own inputs aren't there yet */
        boolean blocked;
        /** how pressing: the turn it came up in (0: most) */
        final int rank;

        Want(String key, String why, int rank) { this.key = key; this.why = why; this.rank = rank; }
    }

    private final TownState st;
    private int rank;
    /** lines on each good, and the good each line is on */
    private final Map<String, Integer> on = new HashMap<>();
    private final Map<PlacedBuilding.Line, String> busy = new HashMap<>();
    private final Map<String, List<Source>> makers = new HashMap<>();
    private final Map<String, Integer> have = new HashMap<>();
    private final Map<String, Double> costs = new HashMap<>();
    private final LinkedHashMap<String, Want> wants = new LinkedHashMap<>();
    private final Set<String> lacking = new java.util.LinkedHashSet<>();

    /** one look at the town; {@code allowed}: may the owner make this recipe id? Returns true when a line was changed */
    public static boolean run(TownState st, Predicate<String> allowed) {
        return new Automation(st, allowed).plan();
    }

    /** switched off: every line goes back to what its owner had it make */
    public static void stop(TownState st) {
        for (PlacedBuilding b : st.buildings) release(st, b);
        st.autoWanted.clear();
        st.automateNote.clear();
    }

    /** gives a building's lines back to what its owner set */
    public static void release(TownState st, PlacedBuilding b) {
        var p = BuildingTypes.get(b.type).flatMap(e -> e.type().production()).orElse(null);
        for (int i = 0; i < b.lines.size(); i++) {
            if (b.lines.get(i).auto && p != null) giveBack(st, b, p, i);
            b.lines.get(i).wanted = false;
        }
    }

    private static void giveBack(TownState st, PlacedBuilding b, BuildingType.Production p, int i) {
        PlacedBuilding.Line l = b.line(i);
        Lines.set(b, p, i, l.own, st.tier);
        l.cap = l.ownCap;
        l.auto = false;
        l.own = l.why = "";
        l.ownCap = 0;
    }

    private Automation(TownState st, Predicate<String> allowed) {
        this.st = st;
        for (String k : st.stockpile.keySet()) have.put(k, st.spare(k));
        for (PlacedBuilding b : st.buildings) {
            if (!usable(st, b)) continue;
            BuildingType.Production p = BuildingTypes.get(b.type).flatMap(e -> e.type().production()).orElse(null);
            if (p == null || p.noRecipe()) continue;
            for (BuildingType.Recipe r : p.selectable() ? p.recipes() : List.of(p.fixed())) {
                if (p.selectable() && !allowed.test(r.id())) continue;
                if (r.deposit().isPresent() && !onDeposit(b, r.deposit().get())) continue;
                for (ItemReq out : r.outputs().keySet())
                    for (Item i : out.items()) makers.computeIfAbsent(TownState.key(i), k -> new ArrayList<>()).add(new Source(b, p, r));
            }
        }
    }

    private static boolean usable(TownState st, PlacedBuilding b) {
        return b.complete && !b.paused && !b.noAuto && st.assigned.getOrDefault(Labour.work(b.id), 1) > 0;
    }

    private static boolean onDeposit(PlacedBuilding b, String deposit) {
        var box = b.template(BuildingTypes.get(b.type).orElseThrow()).box(b.origin, b.rotation);
        return Deposits.richness(deposit, (box.minX() + box.maxX()) / 2.0, (box.minZ() + box.maxZ()) / 2.0, false) > 0;
    }

    private static Labour.Resource gathered(String key) {
        for (Labour.Resource r : Labour.RESOURCES) if (TownState.key(r.item()).equals(key)) return r;
        return null;
    }

    private boolean gatherable(String key) {
        Labour.Resource r = gathered(key);
        return r != null && st.assigned.getOrDefault(r.key(), 1) > 0;
    }

    // ------------------------------------------------------------------------------------------- what is short

    private boolean plan() {
        double eats = Food.perMinute(st), likes = st.population * Luxuries.PER_PERSON_PER_MINUTE;
        people(Food.SUPPLY, eats, 10, "the people are short of food");
        rank++;
        for (var n : dev.octocraft.logistics.LogisticsService.remainingNeeds(st).entrySet()) supply(n.getKey(), n.getValue(), SITES);
        rank++;
        people(Food.SUPPLY, eats, 40, "the people's food");
        rank++;
        workshops();
        fuel();
        rank++;
        for (var r : st.reserve.entrySet()) {
            int short1 = r.getValue() - st.stockpile.getOrDefault(r.getKey(), 0);
            if (short1 > 0) make(r.getKey(), short1, "the stock ledger", new HashSet<>());
        }
        rank++;
        people(Luxuries.SUPPLY, likes, 20, "the people's luxuries");
        rank++;
        SettlementTier up = st.tier.next();
        Defs.Level next = up == null ? null : Defs.LEVELS.server().get(up.getSerializedName());
        // (only once the sites have what they need: it would eat up the same coal and clay)
        if (next != null && wants.values().stream().noneMatch(w -> w.n > 0 && w.why.equals(SITES))) for (var c : next.cost().entrySet()) supply(c.getKey(), c.getValue(), "the next town level");
        // enough for now, but a line on it carries on: the larder isn't emptied before anyone sows again
        rank++;
        carryOn(Food.SUPPLY, eats, 120, "the people's food");
        carryOn(Luxuries.SUPPLY, likes, 60, "the people's luxuries");
        return assign();
    }

    /** a line whose work is done but whose inputs aren't there (or whose product has no room) */
    private boolean stalled(Lines.Active a) {
        for (var in : a.recipe().inputs().entrySet()) if (st.spare(in.getKey()) < in.getValue()) return a.line().cycle >= 1 || a.line().cycle <= 0;
        return false;
    }

    /** food or luxuries: a stock for this many minutes */
    private void people(String supply, double perMinute, int minutes, String why) {
        Defs.Supply s = Defs.SUPPLIES.server().get(supply);
        if (s == null || perMinute <= 0) return;
        int units = (int) Math.ceil(perMinute * minutes) - st.peopleSupply(s);
        if (units <= 0) return;
        String best = cheapest(s, true);
        if (best == null) lacking.add(s.name().toLowerCase(java.util.Locale.ROOT));
        else make(best, (units + s.value(TownState.item(best)) - 1) / s.value(TownState.item(best)), why, new HashSet<>());
    }

    /** lines that make the people's food (or what it is made of) aren't taken away before there is this much */
    private void carryOn(String supply, double perMinute, int minutes, String why) {
        Defs.Supply s = Defs.SUPPLIES.server().get(supply);
        if (s == null || st.peopleSupply(s) >= perMinute * minutes) return;
        Set<String> chain = new HashSet<>();
        for (PlacedBuilding b : st.buildings) {
            BuildingType.Production p = BuildingTypes.get(b.type).flatMap(e -> e.type().production()).orElse(null);
            if (p == null || !usable(st, b)) continue;
            for (Lines.Active a : Lines.active(b, p, st.tier)) {
                if (stalled(a)) continue;                          // it makes nothing anyway
                for (ItemReq out : a.recipe().outputs().keySet())
                    if (out.items().stream().anyMatch(i -> s.value(i) > 0 && st.peopleMayUse(TownState.key(i)))) {
                        for (Item i : out.items()) chain.add(TownState.key(i));
                        for (ItemReq in : a.recipe().inputs().keySet()) for (Item i : in.items()) if (makers.containsKey(TownState.key(i))) chain.add(TownState.key(i));
                    }
            }
        }
        for (String k : chain) wants.computeIfAbsent(k, x -> new Want(x, why, rank));
    }

    /** a building supply the town is short of: the easiest good that counts as it */
    private void supply(String id, int units, String why) {
        Defs.Supply s = Defs.SUPPLIES.server().get(id);
        if (s == null || units <= 0) return;
        // what is in stock goes to the sites first, whatever else would use it
        int left = units;
        for (String k : new ArrayList<>(have.keySet())) {
            int v = st.neverSpend.contains(k) ? 0 : s.value(TownState.item(k)), n = v <= 0 ? 0 : Math.min(have.get(k), (left + v - 1) / v);
            if (n <= 0) continue;
            have.merge(k, -n, Integer::sum);
            left -= n * v;
            if (left <= 0) return;
        }
        String best = cheapest(s, false);
        if (best == null) { lacking.add(s.name().toLowerCase(java.util.Locale.ROOT)); return; }
        int v = s.value(TownState.item(best));
        make(best, (left + v - 1) / v, why, new HashSet<>());
    }

    private String cheapest(Defs.Supply s, boolean people) {
        String best = null;
        double least = NONE;
        Set<String> keys = new HashSet<>(makers.keySet());
        for (Labour.Resource r : Labour.RESOURCES) keys.add(TownState.key(r.item()));
        for (String k : keys) {
            int v = s.value(TownState.item(k));
            if (v <= 0 || (people ? !st.peopleMayUse(k) : st.neverSpend.contains(k)) || st.full(k)) continue;
            double c = cost(k, new HashSet<>()) - Math.min(0.3, v * 0.05);
            if (making(k)) c -= 0.5;                                // what is being made already, before something new
            if (c < least || c == least && best != null && k.compareTo(best) < 0) { least = c; best = k; }
        }
        return least >= NONE / 2 ? null : best;
    }

    private boolean making(String key) {
        for (Source s : makers.getOrDefault(key, List.of()))
            for (Lines.Active a : Lines.active(s.b, s.p, st.tier)) if (a.recipe().id().equals(s.r.id())) return true;
        return false;
    }

    /** what the lines their owner set use in the next minutes */
    private void workshops() {
        Map<ItemReq, Integer> use = new LinkedHashMap<>();
        for (PlacedBuilding b : st.buildings) {
            if (!b.complete || b.paused) continue;
            BuildingType.Production p = BuildingTypes.get(b.type).flatMap(e -> e.type().production()).orElse(null);
            if (p == null) continue;
            for (Lines.Active a : Lines.active(b, p, st.tier)) {
                if (a.line().auto || a.line().held) continue;
                int cycles = Math.max(1, (int) Math.ceil(300 / Math.max(1, a.recipe().cycleSeconds())));
                a.recipe().inputs().forEach((in, n) -> use.merge(in, n * cycles, Integer::sum));
            }
        }
        use.forEach((in, n) -> input(in, n, "its own workshops", new HashSet<>()));
    }

    /** coal for the engines, and fuel for the trains and ships that leave from here */
    private void fuel() {
        Set<String> seen = new HashSet<>();
        for (var c : Defs.CARRIERS.server().values()) {
            if (c.fuel().isEmpty() || !seen.add(c.terminal() + c.fuel().get().raw())) continue;
            if (st.buildings.stream().anyMatch(b -> b.complete && b.type.equals(c.terminal()))) input(c.fuel().get(), 100, "trains and ships", new HashSet<>());
        }
        int engines = (int) st.buildings.stream().filter(b -> b.complete && b.level >= 2).count();
        if (engines > 0) make("minecraft:coal", engines * 20 - have.getOrDefault("minecraft:coal", 0), "the steam engines", new HashSet<>());
    }

    // ------------------------------------------------------------------------------------------- back through the recipes

    /** how far off a good is: next to nothing in stock, more for each step of work still to do, {@link #NONE} if nobody can */
    private double cost(String key, Set<String> seen) {
        if (have.getOrDefault(key, 0) >= 16) return 0.2;
        Double known = costs.get(key);
        if (known != null) return known;
        if (!seen.add(key)) return NONE;
        double best = gatherable(key) ? 1.5 : NONE;
        for (Source s : makers.getOrDefault(key, List.of())) best = Math.min(best, cost(s.r, seen));
        seen.remove(key);
        if (seen.isEmpty() || best < NONE) costs.put(key, best);
        return best;
    }

    private double cost(BuildingType.Recipe r, Set<String> seen) {
        double c = 1;
        for (ItemReq in : r.inputs().keySet()) {
            double least = NONE;
            for (Item i : in.items()) least = Math.min(least, cost(TownState.key(i), seen));
            if (least >= NONE) return NONE;
            c += least;
        }
        return c;
    }

    /** {@code n} of an input: from the stock as far as it goes, the rest to be made. Returns true if a little of it is there */
    private boolean input(ItemReq in, int n, String why, Set<String> seen) {
        int left = n;
        String best = null;
        double least = NONE;
        for (Item i : in.items()) {
            String k = TownState.key(i);
            int take = Math.min(left, Math.max(0, have.getOrDefault(k, 0)));
            if (take > 0) { have.merge(k, -take, Integer::sum); left -= take; }
            if (left <= 0) return true;
        }
        for (Item i : in.items()) {
            double c = cost(TownState.key(i), new HashSet<>());
            if (c < least) { least = c; best = TownState.key(i); }
        }
        if (best == null) lacking.add(in.label().toLowerCase(java.util.Locale.ROOT));
        else make(best, left, why, seen);
        return left < n;
    }

    /** {@code n} more of a good, and before it whatever that takes */
    private void make(String key, int n, String why, Set<String> seen) {
        if (n <= 0 || seen.contains(key) || seen.size() > 8) return;
        int most = st.limit.getOrDefault(key, 0);                  // never past what the ledger allows
        if (most > 0) n = Math.min(n, most - st.stockpile.getOrDefault(key, 0));
        if (n <= 0) return;
        Source s = easiest(key);
        if (s == null && !gatherable(key)) { lacking.add(new net.minecraft.world.item.ItemStack(TownState.item(key)).getHoverName().getString().toLowerCase(java.util.Locale.ROOT)); return; }
        boolean blocked = false;
        if (s != null) {
            int each = 1;
            for (var o : s.r.outputs().entrySet()) if (o.getKey().matches(TownState.item(key))) each = Math.max(1, o.getValue());
            int cycles = Math.min(BATCH, (n + each - 1) / each);
            seen.add(key);
            for (var in : s.r.inputs().entrySet())
                if (!input(in.getKey(), in.getValue() * cycles, why, seen) || st.spare(in.getKey()) < in.getValue()) blocked = true;
            seen.remove(key);
        }
        Want w = wants.computeIfAbsent(key, k -> new Want(k, why, rank));
        w.n += n;
        w.blocked |= blocked;
    }

    private Source easiest(String key) {
        Source best = null;
        double least = NONE;
        for (Source s : makers.getOrDefault(key, List.of())) {
            double c = cost(s.r, new HashSet<>());
            for (Lines.Active a : Lines.active(s.b, s.p, st.tier)) if (a.recipe().id().equals(s.r.id())) { c -= 0.5; break; }
            if (c < least) { least = c; best = s; }
        }
        return best;
    }

    // ------------------------------------------------------------------------------------------- who makes it

    private boolean assign() {
        boolean changed = false;
        for (PlacedBuilding b : st.buildings) for (PlacedBuilding.Line l : b.lines) l.wanted = false;
        Set<String> jobs = new HashSet<>();
        Set<PlacedBuilding.Line> taken = new HashSet<>();
        List<Want> order = new ArrayList<>(wants.values());
        order.sort(Comparator.comparing((Want w) -> w.n <= 0).thenComparing(w -> w.blocked));       // (a stable sort: the order they came up in)
        // the lines already on it, all of them
        for (Want w : order)
            for (Source s : makers.getOrDefault(w.key, List.of()))
                for (Lines.Active a : Lines.active(s.b, s.p, st.tier)) {
                    if (!a.recipe().id().equals(s.r.id()) || a.line().wanted) continue;
                    // one that waits for its inputs may be lent to whoever can work meanwhile
                    if (w.blocked && stalled(a) || taken.add(a.line())) {
                        a.line().wanted = true;
                        a.line().rank = w.rank;
                        busy.put(a.line(), w.key);
                        if (a.line().auto) { a.line().why = w.why; a.line().autoAt = st.clock; }
                    }
                    on.merge(w.key, 1, Integer::sum);
                    jobs.add(Labour.work(s.b.id));
                }
        for (int round = 0; round < LINES; round++)                  // a line for each, then more for what takes long
            for (Want w : order) {
                Labour.Resource hand = gathered(w.key);
                if (w.n > 0 && hand != null) jobs.add(hand.key());
                if (w.n <= 0 || on.getOrDefault(w.key, 0) > round) continue;
                Source s = easiest(w.key);
                if (s == null) continue;
                if (round > 0 && w.n / perMinute(s.r, w.key) < 6 * round) continue;
                if (take(w, taken, jobs, round > 0)) { on.merge(w.key, 1, Integer::sum); changed = true; }
            }
        // nothing is short any more: back to what the owner set
        for (PlacedBuilding b : st.buildings)
            for (int i = 0; i < b.lines.size(); i++) {
                PlacedBuilding.Line l = b.lines.get(i);
                if (!l.auto || l.wanted || st.clock - l.autoAt < HOLD && st.clock >= l.autoAt) continue;
                var p = BuildingTypes.get(b.type).flatMap(e -> e.type().production()).orElse(null);
                if (p == null) continue;
                giveBack(st, b, p, i);
                changed = true;
            }
        st.autoWanted.clear();
        st.autoWanted.addAll(jobs);
        st.automateNote.clear();
        List<Want> shown = new ArrayList<>(wants.values());          // what is wanted in the end first, then what goes into it
        java.util.Collections.reverse(shown);
        shown.sort(Comparator.comparing((Want w) -> gathered(w.key) != null));
        for (Want w : shown) if (w.n > 0 && st.automateNote.size() < 10)
            st.automateNote.add((on.getOrDefault(w.key, 0) > 0 || gatherable(w.key) ? "+" : "-") + w.key + "|" + w.n + "|" + w.why);
        for (String l : lacking) if (st.automateNote.size() < 14) st.automateNote.add("!" + l);
        return changed;
    }

    /** a line on something less pressing gives way, and so does the second line of a good to one that has none */
    private boolean yields(PlacedBuilding.Line l, Want w) {
        return l.rank > w.rank || l.rank == w.rank && on.getOrDefault(busy.getOrDefault(l, ""), 0) > 1;
    }

    private static double perMinute(BuildingType.Recipe r, String key) {
        int each = 1;
        for (var o : r.outputs().entrySet()) if (o.getKey().matches(TownState.item(key))) each = Math.max(1, o.getValue());
        return each * 60 / Math.max(1, r.cycleSeconds());
    }

    /** puts the best free line on a good: an idle one, one that stands still, one with nothing left to do, at last a busy one */
    private boolean take(Want w, Set<PlacedBuilding.Line> taken, Set<String> jobs, boolean spareOnly) {
        Source best = null;
        int line = -1;
        double least = NONE;
        for (Source s : makers.getOrDefault(w.key, List.of())) {
            if (!s.p.selectable()) continue;
            double c = cost(s.r, new HashSet<>());
            if (c >= NONE) continue;
            for (int i = 0; i < s.p.lineCount(); i++) {
                if (!Lines.unlocked(s.p, i, st.tier)) continue;
                PlacedBuilding.Line l = s.b.line(i);
                // a line at work on something less pressing is taken over, once it has had its time
                boolean over = taken.contains(l);
                if (l.wanted && !yields(l, w)) { if (over || w.blocked) continue; }
                if (over && (spareOnly || !l.auto || st.clock >= l.setAt && st.clock - l.setAt < HOLD)) continue;
                boolean idle = s.p.recipe(l.recipe) == null, still = l.held || !idle && stalled(new Lines.Active(i, l, s.p.recipe(l.recipe)));
                if (!over && l.auto && !idle && !still && st.clock >= l.autoAt && st.clock - l.autoAt < HOLD) continue;      // give it its time
                if (spareOnly && !(idle || still || l.auto)) continue;
                double k = c + (idle ? 0 : still ? 0.5 : over ? 3 + l.cycle - l.rank * 0.1 : l.auto ? 1 : 10 + l.cycle);
                if (k < least) { least = k; best = s; line = i; }
            }
        }
        if (best == null) return false;
        PlacedBuilding.Line l = best.b.line(line);
        String before = l.recipe;
        if (busy.containsKey(l)) on.merge(busy.get(l), -1, Integer::sum);
        busy.put(l, w.key);
        if (Lines.set(best.b, best.p, line, best.r.id(), st.tier) != null) return false;
        if (!l.auto) {
            l.auto = true;
            l.own = before;
            l.ownCap = l.cap;
            l.cap = 0;
        }
        l.autoAt = l.setAt = st.clock;
        l.why = w.why;
        l.rank = w.rank;
        l.wanted = true;
        taken.add(l);
        jobs.add(Labour.work(best.b.id));
        return true;
    }
}
