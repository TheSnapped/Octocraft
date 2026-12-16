package dev.octocraft.world;

import dev.octocraft.logistics.LogisticsService;
import dev.octocraft.network.OctoNetwork;
import dev.octocraft.registry.ModItems;
import dev.octocraft.town.BuildingType;
import dev.octocraft.town.BuildingTypes;
import dev.octocraft.town.ItemReq;
import dev.octocraft.town.Labour;
import dev.octocraft.town.TownData;
import dev.octocraft.town.TownService;
import dev.octocraft.town.TownState;
import dev.octocraft.town.TownStats;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;

/**
 * What money is for. Four things, all in real goods, people and coin:
 * <ul>
 *   <li><b>The exchange</b>: a nation's standing orders to buy or sell goods at one of its towns. Where a buyer's price
 *       meets a seller's and the two may trade, the seller's own wagons, trains or ships carry the goods over; the buyer's
 *       money is set aside when the order is placed and paid on delivery. What is lost on the way is not paid for. Prices
 *       follow the trade: up when goods are bought, down when they are sold, and back to the cost of making them in time.</li>
 *   <li><b>Customs</b>: every load a convoy delivers to another nation brings both treasuries a duty on its value, trade
 *       lines as well as exchange orders.</li>
 *   <li><b>The counter</b>: a player standing in a town may buy from its stores with coins and sell to them for coins.</li>
 *   <li><b>The public purse</b>: bonds sold to the people (money now, paid back with interest), overtime for a town's
 *       builders, and festivals.</li>
 * </ul>
 */
public final class Market {
    /** money a worker's minute of labour puts into what they make */
    public static double WAGE = 0.3;
    public static double DUTY = 0.06;
    public static int MAX_ORDERS = 24, MAX_AMOUNT = 10_000;
    /** the counter's margin either way */
    public static double MARGIN = 0.2;
    /** bonds: the days of taxes the people will lend, the interest, days to repay */
    public static double LEND_DAYS = 8, INTEREST = 0.15;
    public static int BOND_DAYS = 10;
    /** a day's overtime and a festival, per head */
    public static double OVERTIME_COST = 0.25, FESTIVAL_COST = 0.25;
    public static double OVERTIME_SPEED = 0.5, FESTIVAL_JOY = 12;
    private static final long DAY = 24000;
    private static final long FESTIVAL_AGAIN = 3 * DAY;

    /** a standing order at a town; a buyer's money is set aside ({@code left * price}) */
    public static final class Order {
        public final UUID id, nation, town;
        public final String item;
        public final boolean buy;
        public final double price;
        public int left;
        public String status = "Waiting for an offer";

        public Order(UUID id, UUID nation, UUID town, String item, boolean buy, double price, int left) {
            this.id = id; this.nation = nation; this.town = town; this.item = item; this.buy = buy; this.price = price; this.left = left;
        }

        CompoundTag toTag() {
            CompoundTag t = new CompoundTag();
            t.putUUID("id", id);
            t.putUUID("nation", nation);
            t.putUUID("town", town);
            t.putString("item", item);
            t.putBoolean("buy", buy);
            t.putDouble("price", price);
            t.putInt("left", left);
            t.putString("status", status);
            return t;
        }

        static Order fromTag(CompoundTag t) {
            Order o = new Order(t.getUUID("id"), t.getUUID("nation"), t.getUUID("town"), t.getString("item"), t.getBoolean("buy"), t.getDouble("price"), t.getInt("left"));
            o.status = t.getString("status");
            return o;
        }
    }

    /** goods sold and on their way: paid for what arrives */
    public record Sale(UUID freight, UUID buyer, UUID seller, String item, int amount, double price) {
        CompoundTag toTag() {
            CompoundTag t = new CompoundTag();
            t.putUUID("freight", freight);
            t.putUUID("buyer", buyer);
            t.putUUID("seller", seller);
            t.putString("item", item);
            t.putInt("amount", amount);
            t.putDouble("price", price);
            return t;
        }

        static Sale fromTag(CompoundTag t) {
            return new Sale(t.getUUID("freight"), t.getUUID("buyer"), t.getUUID("seller"), t.getString("item"), t.getInt("amount"), t.getDouble("price"));
        }
    }

    // ------------------------------------------------------------------------------------------- prices

    private static volatile Map<ResourceLocation, BuildingTypes.Entry> of;
    private static volatile Map<String, Double> costs = Map.of();

    /** what an item costs to make, in money: the labour in it and in all that goes into it, by its cheapest recipe */
    public static double cost(String item) {
        var types = BuildingTypes.server().isEmpty() ? BuildingTypes.client() : BuildingTypes.server();
        if (types != of) work(types);
        return costs.getOrDefault(item, 1.0);
    }

    /** does anybody make or gather it? (only such goods are traded) */
    public static boolean traded(String item) { cost(item); return costs.containsKey(item); }

    public static List<String> goods() { cost(""); return costs.keySet().stream().sorted(Comparator.comparing(k -> TownState.item(k).getDescription().getString())).toList(); }

    private static synchronized void work(Map<ResourceLocation, BuildingTypes.Entry> types) {
        Map<String, Double> c = new HashMap<>();
        for (Labour.Resource r : Labour.RESOURCES) c.put(TownState.key(r.item()), WAGE / r.perMinute());
        for (int round = 0; round < 12; round++) {
            boolean moved = false;
            for (var e : types.values()) {
                var p = e.type().production().orElse(null);
                if (p == null || p.noRecipe()) continue;
                for (BuildingType.Recipe r : p.selectable() ? p.recipes() : List.of(p.fixed())) {
                    double in = WAGE * p.workers() * r.cycleSeconds() / 60.0;
                    for (var i : r.inputs().entrySet()) {
                        double least = Double.MAX_VALUE;
                        for (Item x : i.getKey().items()) least = Math.min(least, c.getOrDefault(TownState.key(x), Double.MAX_VALUE));
                        in = least == Double.MAX_VALUE ? Double.MAX_VALUE : in + least * i.getValue();
                        if (in == Double.MAX_VALUE) break;
                    }
                    int out = r.outputs().values().stream().mapToInt(Integer::intValue).sum();
                    if (in == Double.MAX_VALUE || out <= 0) continue;
                    double each = Math.max(0.02, in / out);
                    for (ItemReq q : r.outputs().keySet())
                        for (Item x : q.items()) {
                            Double had = c.get(TownState.key(x));
                            if (had == null || each < had - 1e-6) { c.put(TownState.key(x), each); moved = true; }
                        }
                }
            }
            if (!moved) break;
        }
        costs = c;
        of = types;
    }

    /** the going price of an item: its cost moved by the trade in it */
    public static double price(WorldSnapshot s, String item) { return cost(item) * 1.25 * s.prices.getOrDefault(item, 1.0); }

    /** {@code amount} of an item changed hands: {@code up} bought, else sold */
    private static void moved(WorldSnapshot s, String item, int amount, boolean up) {
        double value = amount * cost(item), k = Math.min(0.15, value / 2000);
        s.prices.merge(item, up ? 1 + k : 1 - k, (a, b) -> Math.max(0.4, Math.min(3, a * b)));
    }

    public static int perHead(Nation n, double each) { return (int) Math.ceil(Math.max(1, n.population) * each); }

    // ------------------------------------------------------------------------------------------- the exchange

    public static void tick(MinecraftServer server) {
        long now = server.overworld().getGameTime();
        if (now % 100 != 57) return;
        OctoWorldData od = OctoWorldData.get(server);
        WorldSnapshot s = od.state;
        boolean changed = settle(server, s);
        if (!s.orders.isEmpty()) changed |= match(server, s);
        if (now % 1200 == 57 && !s.prices.isEmpty()) {                          // back toward the cost of making it
            s.prices.replaceAll((k, v) -> v + (1 - v) * 0.02);
            s.prices.values().removeIf(v -> Math.abs(v - 1) < 0.01);
            changed = true;
        }
        if (changed) { od.setDirty(); OctoNetwork.syncAll(server); }
    }

    /** sales whose goods have arrived are paid, those lost on the way refunded */
    private static boolean settle(MinecraftServer server, WorldSnapshot s) {
        boolean any = false;
        for (Sale x : new ArrayList<>(s.sales)) {
            Freight f = s.freight.stream().filter(q -> q.id.equals(x.freight)).findFirst().orElse(null);
            boolean unloaded = f != null && (f.returning || f.dwellUntil > 0);
            if (f != null && !unloaded && f.line != Freight.PLAYER && f.line != Freight.ABANDONED) continue;
            s.sales.remove(x);
            any = true;
            int short_ = f == null ? x.amount : f.cargo.getOrDefault(x.item, 0);
            int got = unloaded ? Math.max(0, x.amount - short_) : 0;
            Nation b = s.nations.get(x.buyer), v = s.nations.get(x.seller);
            if (v != null) v.treasury += got * x.price;
            if (b != null) b.treasury += (x.amount - got) * x.price;
            String what = got + " " + name(x.item);
            if (got > 0) {
                tell(server, v, what + " delivered to " + (b == null ? "?" : b.name) + ": " + money(got * x.price) + " money paid.");
                tell(server, b, what + " from " + (v == null ? "?" : v.name) + " have arrived: " + money(got * x.price) + " money paid.");
            }
            if (got < x.amount) tell(server, b, (x.amount - got) + " " + name(x.item) + " you had bought never arrived: " + money((x.amount - got) * x.price) + " money returned.");
        }
        return any;
    }

    private static boolean match(MinecraftServer server, WorldSnapshot s) {
        boolean any = false;
        OctoWorld world = OctoWorld.get(server);
        TownData td = TownData.get(server);
        for (Order o : new ArrayList<>(s.orders)) {                             // towns and nations that are gone
            TownRecord t = world.town(o.town).orElse(null);
            if (t != null && o.nation.equals(t.nation()) && s.nations.containsKey(o.nation)) continue;
            cancel(s, o);
            any = true;
        }
        List<Order> buys = s.orders.stream().filter(o -> o.buy).sorted(Comparator.comparingDouble(o -> -o.price)).toList();
        for (Order b : buys) {
            List<Order> sells = s.orders.stream().filter(o -> !o.buy && o.item.equals(b.item) && o.price <= b.price + 1e-9 && !o.nation.equals(b.nation))
                    .sorted(Comparator.comparingDouble(o -> o.price)).toList();
            String was = b.status;
            if (sells.isEmpty()) b.status = s.orders.stream().anyMatch(o -> !o.buy && o.item.equals(b.item) && !o.nation.equals(b.nation)) ? "Offered, but for more than this" : "Waiting for an offer";
            for (Order v : sells) {
                String sold = v.status, why = s.tradeBlock(v.nation, b.nation);
                TownRecord from = world.town(v.town).orElse(null), to = world.town(b.town).orElse(null);
                if (from == null || to == null) continue;
                if (why == null && (s.occupations.containsKey(v.town) || s.occupations.containsKey(b.town))) why = "A town is under enemy occupation";
                TownState sa = td.state(v.town), sb = td.state(b.town);
                int n = Math.min(Math.min(b.left, v.left), Math.min(sa.spare(b.item), sb.freeSpace()));
                if (why == null && n <= 0) why = sb.freeSpace() <= 0 ? to.name() + "'s storage is full" : (sa.stockpile.getOrDefault(b.item, 0) > 0 ? "Kept back by the stock ledger of " : "None in stock in ") + from.name();
                if (why == null) {
                    Object r = LogisticsService.ship(server, s, v.nation, from, sa, to, sb, TownState.item(b.item), n);
                    if (r instanceof Freight f) {
                        int sent = f.items();
                        s.sales.add(new Sale(f.id, b.nation, v.nation, b.item, sent, v.price));
                        s.nations.get(b.nation).treasury += sent * (b.price - v.price);      // set aside at their own price: the difference back
                        b.left -= sent;
                        v.left -= sent;
                        moved(s, b.item, sent, true);
                        b.status = sent + " on the way from " + from.name();
                        v.status = sent + " on the way to " + to.name();
                        any = true;
                    } else why = (String) r;
                }
                if (why != null) { b.status = why; v.status = why; }
                any |= !v.status.equals(sold);
                if (b.left <= 0) break;
            }
            any |= !b.status.equals(was);
        }
        any |= s.orders.removeIf(o -> o.left <= 0);
        return any;
    }

    /** a nation is no more: its orders go, and what it has bought or sold on the way passes to {@code heir} (null: nobody) */
    static void leave(WorldSnapshot s, UUID nation, @Nullable UUID heir) {
        for (Order o : new ArrayList<>(s.orders)) if (o.nation.equals(nation)) cancel(s, o);
        if (heir != null) s.sales.replaceAll(x -> new Sale(x.freight, x.buyer.equals(nation) ? heir : x.buyer, x.seller.equals(nation) ? heir : x.seller, x.item, x.amount, x.price));
    }

    private static void cancel(WorldSnapshot s, Order o) {
        s.orders.remove(o);
        Nation n = s.nations.get(o.nation);
        if (o.buy && n != null) n.treasury += o.left * o.price;
    }

    /** places an order; null when placed, else why not */
    @Nullable
    public static String place(MinecraftServer server, WorldSnapshot s, Nation n, @Nullable TownRecord t, String item, boolean buy, int amount, double price) {
        if (t == null || !n.id.equals(t.nation())) return "Pick one of your towns.";
        if (!traded(item)) return "Nobody deals in that.";
        if (amount <= 0 || amount > MAX_AMOUNT) return "Between 1 and " + MAX_AMOUNT + " at a time.";
        if (!(price >= 0.01 && price <= 10_000)) return "Name a price.";
        if (s.orders.stream().filter(o -> o.nation.equals(n.id)).count() >= MAX_ORDERS) return "You have " + MAX_ORDERS + " orders standing: cancel one first.";
        if (buy && n.treasury < amount * price) return "That is " + money(amount * price) + " money; the treasury holds " + money(n.treasury) + ".";
        if (buy) n.treasury -= amount * price;
        s.orders.add(new Order(UUID.randomUUID(), n.id, t.id(), item, buy, price, amount));
        return null;
    }

    /** a convoy delivered goods in another nation's town: both treasuries take their duty */
    public static void duty(WorldSnapshot s, UUID from, UUID to, String item, int amount) {
        if (from == null || to == null || from.equals(to) || amount <= 0) return;
        double d = amount * cost(item) * DUTY;
        for (UUID u : new UUID[] {from, to}) {
            Nation n = s.nations.get(u);
            if (n == null) continue;
            double take = Math.min(d, n.dutyRoom);                  // merchants pay only so much a day: shipping the same goods to and fro is no mint
            n.dutyRoom -= take;
            n.treasury += take;
            n.duties += take;
        }
    }

    // ------------------------------------------------------------------------------------------- a nation's debt

    /** what the nation owes its people, paid back a little each tick; called with the day's taxes. Paid before anything
     *  else: a treasury it empties leaves the state's other bills unpaid ({@link dev.octocraft.world.law.Treasury}) */
    public static void repay(Nation n, double dayShare) {
        double most = Math.max(30, n.income);
        n.dutyRoom = Math.min(most, n.dutyRoom + most * dayShare);
        if (n.debt <= 0) return;
        double pay = Math.min(n.debt, n.repay * dayShare);
        n.debt -= pay;
        n.treasury -= pay;
        if (n.debt < 0.5) { n.debt = 0; n.repay = 0; }
    }

    /** money the people would still lend */
    public static int credit(Nation n) { return n.unpaid ? 0 : (int) Math.max(0, n.income * LEND_DAYS - n.debt); }

    // ------------------------------------------------------------------------------------------- orders from players

    public enum Op { BUY_ORDER, SELL_ORDER, CANCEL, BOND, OVERTIME, FESTIVAL, COUNTER_BUY, COUNTER_SELL, SEND_MONEY }

    public static void handle(ServerPlayer p, int op, String target, String item, int amount, double price) {
        if (op < 0 || op >= Op.values().length) return;
        OctoWorldData od = OctoWorldData.get(p.server);
        WorldSnapshot s = od.state;
        Op o = Op.values()[op];
        Nation n = s.nationOf(p.getUUID());
        String err;
        if (o == Op.COUNTER_BUY || o == Op.COUNTER_SELL) err = counter(p, s, n, item, amount, o == Op.COUNTER_BUY);
        else if (n == null) err = "You belong to no nation.";
        else if (!n.may(p.getUUID(), Council.Power.TOWNS)) err = "Only the leader or the steward spends the nation's money.";
        else err = act(p.server, s, n, o, target, item, amount, price);
        if (err != null) { OctoNetwork.feedback(p, Component.literal(err).withStyle(ChatFormatting.RED)); return; }
        od.setDirty();
        OctoNetwork.syncAll(p.server);
    }

    @Nullable
    public static String act(MinecraftServer server, WorldSnapshot s, Nation n, Op op, String target, String item, int amount, double price) {
        UUID id;
        try { id = target.isEmpty() ? null : UUID.fromString(target); } catch (IllegalArgumentException e) { return "No such thing."; }
        TownRecord t = id == null ? null : OctoWorld.get(server).town(id).orElse(null);
        long now = server.overworld().getGameTime();
        switch (op) {
            case BUY_ORDER, SELL_ORDER -> { return place(server, s, n, t, item, op == Op.BUY_ORDER, amount, price); }
            case CANCEL -> {
                Order o = s.orders.stream().filter(x -> x.id.equals(id) && x.nation.equals(n.id)).findFirst().orElse(null);
                if (o == null) return "That order is gone.";
                cancel(s, o);
                return null;
            }
            case BOND -> {
                int can = credit(n);
                if (amount < 10) return "Bonds start at 10 money.";
                if (amount > can) return n.unpaid ? "Nobody lends to a state that doesn't pay its bills." : "The people would lend " + can + " more.";
                n.treasury += amount;
                n.debt += amount * (1 + INTEREST);
                n.repay = n.debt / BOND_DAYS;
                return null;
            }
            case OVERTIME, FESTIVAL -> {
                if (t == null || !n.id.equals(t.nation())) return "Pick one of your towns.";
                if (s.occupations.containsKey(t.id())) return t.name() + " is under enemy occupation.";
                TownState st = TownData.get(server).state(t.id());
                boolean fete = op == Op.FESTIVAL;
                int cost = (int) Math.ceil(Math.max(1, st.population) * (fete ? FESTIVAL_COST : OVERTIME_COST));
                if (n.treasury < cost) return "It costs " + cost + " money; the treasury holds " + money(n.treasury) + ".";
                if (fete && st.festival > 0 && now < st.festival + FESTIVAL_AGAIN - DAY) return t.name() + " has had its festival: not again so soon.";
                if (!fete && st.overtime > now) return t.name() + "'s builders are on overtime already.";
                n.treasury -= cost;
                if (fete) st.festival = now + DAY; else st.overtime = now + DAY;
                st.now = now;
                TownService.recompute(st);
                TownService.sync(server, t, st);
                TownData.get(server).setDirty();
                return null;
            }
            case SEND_MONEY -> {
                Nation to = id == null ? null : s.nations.get(id);
                if (to == null || to.id.equals(n.id)) return "Send it to whom?";
                if (s.relation(n.id, to.id) == Relation.WAR) return "Not while there is war between you.";
                if (n.debt > 0) return "Not while the state owes its people money: pay off the bonds first.";   // (or a borrowed treasury could be sent off and the nation disbanded)
                if (amount <= 0 || amount > n.treasury) return "The treasury holds " + money(n.treasury) + ".";
                n.treasury -= amount;
                to.treasury += amount;
                tell(server, to, n.name + " has sent you " + amount + " money.");
                tell(server, n, amount + " money sent to " + to.name + ".");
                return null;
            }
            default -> { return "Nothing to do."; }
        }
    }

    /** coins for {@code amount} of an item over a town's counter (at least one) */
    public static int coins(WorldSnapshot s, String item, int amount, boolean buying) {
        double v = price(s, item) * amount * (buying ? 1 + MARGIN : 1 - MARGIN);
        return buying ? (int) Math.max(1, Math.ceil(v)) : (int) Math.floor(v);
    }

    /** a player at a town's counter: its stores for coins, or goods for its nation's coins */
    @Nullable
    private static String counter(ServerPlayer p, WorldSnapshot s, @Nullable Nation mine, String item, int amount, boolean buying) {
        ChunkPos at = p.chunkPosition();
        TownRecord t = OctoWorld.get(p.server).towns().stream().filter(x -> x.nation() != null && x.dimension() == p.level().dimension() && x.claims(at)).findFirst().orElse(null);
        Nation n = t == null ? null : s.nations.get(t.nation());
        if (n == null) return "Stand in a town to trade at its counter.";
        if (mine != null && s.relation(mine.id, n.id) == Relation.WAR) return n.name + " doesn't trade with its enemies.";
        if (s.occupations.containsKey(t.id())) return t.name() + " is under enemy occupation: its counter is shut.";
        if (!traded(item) || amount <= 0 || amount > 2304) return "The counter doesn't deal in that.";
        TownState st = TownData.get(p.server).state(t.id());
        Item it = TownState.item(item);
        int coins = coins(s, item, amount, buying);
        if (buying) {
            boolean own = mine != null && mine.id.equals(n.id);
            int keep = own ? 0 : 100;                                           // strangers don't empty the stores
            if (st.stockpile.getOrDefault(item, 0) - keep < amount) return t.name() + " has no " + amount + " " + name(item) + " to spare.";
            if (p.getInventory().countItem(ModItems.COIN.get()) < coins) return "That is " + coins + " coins. Draw coins from your treasury at your capital: /treasury withdraw.";
            remove(p, ModItems.COIN.get(), coins);
            n.treasury += coins;
            give(p, it, st.take(it, amount));
        } else {
            if (p.getInventory().countItem(it) < amount) return "You don't carry " + amount + " " + name(item) + ".";
            if (coins <= 0) return "So few aren't worth a coin: bring more.";
            if (st.freeSpace() < amount) return t.name() + "'s stores are full.";
            if (n.treasury < coins) return n.name + "'s treasury can't pay " + coins + " coins.";
            remove(p, it, amount);
            st.add(it, amount);
            n.treasury -= coins;
            give(p, ModItems.COIN.get(), coins);
        }
        moved(s, item, amount, buying);
        TownService.sync(p.server, t, st);
        TownData.get(p.server).setDirty();
        p.sendSystemMessage(Component.literal((buying ? "Bought " : "Sold ") + amount + " " + name(item) + " for " + coins + (coins == 1 ? " coin." : " coins.")));
        return null;
    }

    private static void remove(ServerPlayer p, Item it, int n) {
        var inv = p.getInventory();
        for (int i = 0; i < inv.getContainerSize() && n > 0; i++) {
            ItemStack x = inv.getItem(i);
            if (!x.is(it)) continue;
            int k = Math.min(n, x.getCount());
            x.shrink(k);
            n -= k;
        }
    }

    private static void give(ServerPlayer p, Item it, int n) {
        while (n > 0) {
            ItemStack x = new ItemStack(it, Math.min(n, it.getDefaultMaxStackSize()));
            n -= x.getCount();
            if (!p.getInventory().add(x)) p.drop(x, false);
        }
    }

    // ------------------------------------------------------------------------------------------- the governors' trade

    /** an AI-led state's dealings: it sells what it has plenty of, and buys what its works and troops are short of */
    static void governor(MinecraftServer server, WorldSnapshot s, Nation n, List<TownRecord> towns, Map<String, Integer> wants, TownRecord at) {
        s.orders.removeIf(o -> {                                                // its orders are renewed as things change
            if (!o.nation.equals(n.id) || o.buy && wants.containsKey(o.item) && o.town.equals(at.id())) return false;
            if (o.buy) n.treasury += o.left * o.price;
            return true;
        });
        double purse = n.treasury * 0.4;
        for (var w : wants.entrySet()) {
            if (s.orders.stream().anyMatch(o -> o.buy && o.nation.equals(n.id) && o.item.equals(w.getKey()))) continue;
            double price = price(s, w.getKey()) * 1.3;
            int k = (int) Math.min(w.getValue(), purse / Math.max(0.01, price));
            if (k <= 0) continue;
            if (place(server, s, n, at, w.getKey(), true, k, price) == null) purse -= k * price;
        }
        for (TownRecord t : towns) {
            TownState st = TownData.get(server).state(t.id());
            List<Map.Entry<String, Integer>> l = st.stockpile.entrySet().stream().filter(e -> e.getValue() > 350 && !wants.containsKey(e.getKey()) && traded(e.getKey()))
                    .sorted(Comparator.comparingDouble(e -> -e.getValue() * cost(e.getKey()))).limit(5).toList();
            for (var e : l) place(server, s, n, t, e.getKey(), false, e.getValue() - 250, price(s, e.getKey()) * 0.95);
        }
    }

    public static String name(String item) { return TownState.item(item).getDescription().getString().toLowerCase(); }

    public static String money(double v) { return v >= 100 ? String.valueOf(Math.round(v)) : String.format(java.util.Locale.ROOT, "%.1f", v); }

    private static void tell(MinecraftServer server, @Nullable Nation n, String msg) {
        if (n == null) return;
        for (ServerPlayer p : server.getPlayerList().getPlayers()) if (n.members.contains(p.getUUID())) p.sendSystemMessage(Component.literal(msg));
    }
}
