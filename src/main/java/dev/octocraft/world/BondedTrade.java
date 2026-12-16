package dev.octocraft.world;

import dev.octocraft.network.OctoNetwork;
import dev.octocraft.town.TownData;
import dev.octocraft.town.TownService;
import dev.octocraft.town.TownState;
import dev.octocraft.world.diplo.DiplomacyService;
import dev.octocraft.world.diplo.NativeDiplomacy;
import dev.octocraft.world.diplo.Offer;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

/**
 * The trade in people (decided 2026-12-14, reversing the earlier "people are never traded"): bonded workers
 * ({@link TownState#enslaved}, see {@link Bondage}) are a population that can be sold, moved and bought, as they were
 * in the period. Abolition stays the strong counter: it frees them, on the way too.
 * <ul>
 *   <li><b>Between nations</b> (Diplomacy offer {@link Offer.Kind#BONDED_SALE}, from the seller): {@code people} of the
 *       seller's chosen town for money and/or goods. Allowed only while <i>both</i> nations keep the slavery law (never
 *       for a nation that has abolished it), not at war, with an embassy; at most {@link #MAX_SALE} people an offer. The
 *       <b>price is settled on acceptance</b>: the money goes from the buyer's treasury to the seller's, the goods from
 *       the buyer's receiving town to the seller's town. Nothing is refunded if the people are freed on the way.</li>
 *   <li><b>Within a nation</b> (Towns screen, {@link SettlementService.Op#MOVE_BONDED}): from one of its towns to another.</li>
 *   <li><b>From native peoples</b> whose data says {@code "sells_captives": true} (Tribes.People): {@link #NATIVE_PRICE}
 *       money a head, {@link #NATIVE_PRICE_RISE} more for every earlier purchase by the same nation; goods count at the
 *       gifts' rate ({@link #GOODS_VALUE} money an item). At most {@link #NATIVE_MAX} a purchase; not at war, not while
 *       their goodwill toward you is below 0. Each purchase raises that people's goodwill by {@link #NATIVE_GOODWILL};
 *       other peoples are not affected.</li>
 * </ul>
 * The people travel by the settler-convoy machinery ({@link SettlerConvoy} with a {@link SettlerConvoy.Transfer}):
 * overland in a straight line or by ship from a port along a sea lane (the sending town's port, or else the receiving
 * town's ships fetch them), to the buyer's town nearest the source, and arrive there as bonded workers (as free people
 * if the receiving nation no longer keeps slaves). If either side abolishes slavery before they arrive, they are freed
 * into the abolishing nation's town nearest where they are (or the destination if it has none), as free citizens.
 * A nation that has bought or sold people counts as slaveholding for the war on slavery until it abolishes
 * ({@link Bondage#slaveholding}).
 */
public final class BondedTrade {
    public static final int MAX_SALE = 200, MAX_MONEY = 100_000, MAX_KINDS = 8;
    public static int NATIVE_PRICE = 30, NATIVE_PRICE_RISE = 5, NATIVE_MAX = 50, NATIVE_GOODWILL = 2;
    /** money an item of goods counts for in a native people's price (the gifts' 10 money = 16 goods) */
    public static final double GOODS_VALUE = 10.0 / 16;

    private BondedTrade() {}

    // ---- who may trade ------------------------------------------------------------------------------------

    /** why this nation can't buy or sell people, or null if it can (the slavery law, never after abolition) */
    @Nullable
    public static String cannotTrade(@Nullable Nation n) {
        if (n == null) return "The nation is gone";
        if (Tribes.isTribe(n)) return "The " + n.name + " deal in captives only as sellers";
        if (Bondage.abolitionist(n)) return n.name + " has abolished slavery and trades in no one";
        if (!Bondage.holdsSlaves(n))
            return n.name + " does not keep slaves (its labour law is " + n.laws.getOrDefault("labour", "free_labour").replace('_', ' ') + ")";
        return null;
    }

    /** goods as "item=n,item=n": the map, or why not (a String) */
    public static Object parseGoods(String spec) {
        Map<String, Integer> goods = new LinkedHashMap<>();
        spec = spec == null ? "" : spec.strip();
        if (spec.isEmpty()) return goods;
        for (String part : spec.split(",")) {
            String[] kv = part.split("=", 2);
            ResourceLocation item = ResourceLocation.tryParse(kv[0].trim());
            if (item == null || !BuiltInRegistries.ITEM.containsKey(item) || item.getPath().equals("air")) return "Unknown item: " + kv[0].trim();
            int c;
            try { c = Integer.parseInt(kv.length > 1 ? kv[1].trim() : ""); } catch (NumberFormatException e) { return "Goods as item=amount"; }
            if (c < 1) return "Goods as item=amount";
            goods.merge(item.toString(), c, Integer::sum);
        }
        if (goods.size() > MAX_KINDS) return "At most " + MAX_KINDS + " kinds of goods";
        return goods;
    }

    // ---- between nations ----------------------------------------------------------------------------------

    /** the sale terms of a Diplomacy request (town = the seller's town, nums = [people, money], goods spec), or why not */
    public static Object saleTerms(@Nullable UUID town, List<Long> nums, String goodsSpec) {
        if (town == null) return "Choose the town they leave from";
        if (nums.size() < 2) return "Name the number of people and the price";
        Object g = parseGoods(goodsSpec);
        if (g instanceof String err) return err;
        @SuppressWarnings("unchecked") Map<String, Integer> goods = (Map<String, Integer>) g;
        long people = nums.get(0), money = nums.get(1);
        return new Offer.Sale(town, (int) Math.max(Integer.MIN_VALUE, Math.min(Integer.MAX_VALUE, people)),
                (int) Math.max(Integer.MIN_VALUE, Math.min(Integer.MAX_VALUE, money)), goods);
    }

    /** why this sale can't be offered (or go through), or null */
    @Nullable
    public static String saleRefusal(MinecraftServer server, WorldSnapshot s, Nation seller, @Nullable Nation buyer, Offer.Sale sale) {
        if (buyer == null) return "The buyer is gone";
        if (Tribes.isTribe(buyer)) return "The " + buyer.name + " buy no one";
        String r = cannotTrade(seller);
        if (r == null) r = cannotTrade(buyer);
        if (r != null) return r;
        if (s.relation(seller.id, buyer.id) == Relation.WAR) return "Not while " + seller.name + " and " + buyer.name + " are at war";
        if (sale.people() < 1 || sale.people() > MAX_SALE) return "Between 1 and " + MAX_SALE + " people an offer";
        if (sale.money() < 0 || sale.money() > MAX_MONEY) return "A price between 0 and " + MAX_MONEY + " money";
        if (sale.money() == 0 && sale.goods().isEmpty()) return "Name a price in money or goods";
        TownRecord t = OctoWorld.get(server).town(sale.town()).orElse(null);
        if (t == null || !seller.id.equals(t.nation())) return "That town is not " + seller.name + "'s";
        int bonded = TownData.get(server).state(t.id()).enslaved;
        if (bonded < sale.people()) return t.name() + " has only " + bonded + " bonded workers";
        return null;
    }

    /** the buyer accepted: the price is paid now, the people leave the seller's town for the buyer's nearest. Error or null */
    @Nullable
    public static Component acceptSale(MinecraftServer server, WorldSnapshot s, Nation seller, Nation buyer, @Nullable Offer.Sale sale) {
        if (sale == null) return Component.translatable("msg.octocraft.diplo.offer_gone");
        String why = saleRefusal(server, s, seller, buyer, sale);
        if (why != null) return Component.literal(why + ".");
        TownRecord src = OctoWorld.get(server).town(sale.town()).orElseThrow();
        TownRecord dest = nearestTown(server, buyer.id, src.centre().getX(), src.centre().getZ());
        if (dest == null) return Component.literal(buyer.name + " has no town to take them to.");
        TownData td = TownData.get(server);
        TownState sst = td.state(src.id()), dst = td.state(dest.id());
        for (var e : sale.goods().entrySet())
            if (dst.stockpile.getOrDefault(e.getKey(), 0) < e.getValue())
                return Component.literal(dest.name() + " hasn't " + e.getValue() + " " + e.getKey().replaceAll(".*:", "").replace('_', ' ') + " to pay with.");
        if (buyer.treasury + 1e-9 < sale.money()) return Component.literal(buyer.name + "'s treasury holds only " + (int) buyer.treasury + ".");
        Object way = route(server.overworld(), src, dest);
        if (!(way instanceof SettlementService.Way w)) return (Component) way;
        // the price, settled on acceptance
        buyer.treasury -= sale.money();
        seller.treasury += sale.money();
        for (var e : sale.goods().entrySet()) {
            int got = dst.take(TownState.item(e.getKey()), e.getValue());
            if (got > 0) sst.stockpile.merge(e.getKey(), got, Integer::sum);
        }
        sst.enslaved -= sale.people();
        TownService.recompute(sst);
        TownService.recompute(dst);
        TownService.sync(server, src, sst);
        TownService.sync(server, dest, dst);
        td.setDirty();
        long ticks = dispatch(server, s, buyer.id, src.id(), src.centre(), dest, sale.people(),
                new SettlerConvoy.Transfer(SettlerConvoy.Transfer.Kind.SALE, seller.id, dest.id()), w);
        seller.peopleSold += sale.people();
        buyer.peopleBought += sale.people();
        String price = (sale.money() > 0 ? sale.money() + " money" : "") + (sale.money() > 0 && !sale.goods().isEmpty() ? " and " : "") + sale.goodsText();
        DiplomacyService.broadcast(server, Component.literal("§6" + seller.name + " has sold " + sale.people() + " bonded people from " + src.name()
                + " to " + buyer.name + " for " + price + ". They are taken to " + dest.name() + ", arriving in " + SettlementService.duration(ticks) + "."));
        return null;
    }

    // ---- within a nation ----------------------------------------------------------------------------------

    /** the Towns screen's "Move bonded": a leader moves people between two of the nation's towns. Error or null */
    @Nullable
    public static Component move(ServerPlayer p, String fromId, String toId, int people) {
        MinecraftServer server = p.server;
        WorldSnapshot s = OctoWorldData.get(server).state;
        Nation n = s.nationOf(p.getUUID());
        if (n == null) return Component.translatable("msg.octocraft.no_nation");
        if (!n.may(p.getUUID(), dev.octocraft.world.Council.Power.TOWNS)) return Component.translatable("msg.octocraft.town.leader_only");
        return move(server, s, n, town(server, fromId), town(server, toId), people);
    }

    @Nullable
    public static Component move(MinecraftServer server, WorldSnapshot s, Nation n, @Nullable TownRecord from, @Nullable TownRecord to, int people) {
        String r = cannotTrade(n);
        if (r != null) return Component.literal(r + ".");
        if (from == null || to == null || !n.id.equals(from.nation()) || !n.id.equals(to.nation()))
            return Component.translatable("msg.octocraft.town.not_yours");
        if (from.id().equals(to.id())) return Component.literal("Choose two different towns.");
        TownData td = TownData.get(server);
        TownState st = td.state(from.id());
        if (people < 1) return Component.literal("Move at least one person.");
        if (st.enslaved < people) return Component.literal(from.name() + " has only " + st.enslaved + " bonded workers.");
        Object way = route(server.overworld(), from, to);
        if (!(way instanceof SettlementService.Way w)) return (Component) way;
        st.enslaved -= people;
        TownService.recompute(st);
        TownService.sync(server, from, st);
        td.setDirty();
        long ticks = dispatch(server, s, n.id, from.id(), from.centre(), to, people,
                new SettlerConvoy.Transfer(SettlerConvoy.Transfer.Kind.MOVE, null, to.id()), w);
        tell(server, n, "§6" + people + " bonded workers are taken from " + from.name() + " to " + to.name() + ", arriving in "
                + SettlementService.duration(ticks) + ".");
        changed(server);
        return null;
    }

    // ---- from native peoples ------------------------------------------------------------------------------

    /** the price a head this people asks of this nation now */
    public static int nativePrice(TribesData data, UUID tribe, UUID nation) {
        return NATIVE_PRICE + NATIVE_PRICE_RISE * data.purchases.getOrDefault(NativeDiplomacy.key(tribe, nation), 0);
    }

    /** a nation buys captives from a native people that sells them (Diplomacy op BUY_CAPTIVES). Error or null */
    @Nullable
    public static Component buyFromNatives(MinecraftServer server, WorldSnapshot s, Nation n, @Nullable Nation tribe, int people, String goodsSpec) {
        if (tribe == null || !Tribes.isTribe(tribe)) return Component.literal("Only native peoples sell captives.");
        if (!Tribes.sellsCaptives(tribe.id, false)) return Component.literal("The " + tribe.name + " do not sell captives.");
        String r = cannotTrade(n);
        if (r != null) return Component.literal(r + ".");
        if (s.relation(tribe.id, n.id) == Relation.WAR) return Component.literal("Not while you make war on the " + tribe.name + ".");
        TribesData data = TribesData.get(server);
        String k = NativeDiplomacy.key(tribe.id, n.id);
        int gw = data.goodwill.getOrDefault(k, 0);
        if (gw < 0) return Component.literal("The " + tribe.name + " will not deal with you: their goodwill toward you is " + gw + ".");
        if (people < 1 || people > NATIVE_MAX) return Component.literal("Between 1 and " + NATIVE_MAX + " captives a purchase.");
        Object g = parseGoods(goodsSpec);
        if (g instanceof String err) return Component.literal(err + ".");
        @SuppressWarnings("unchecked") Map<String, Integer> goods = (Map<String, Integer>) g;
        int perHead = nativePrice(data, tribe.id, n.id), total = perHead * people;
        int items = goods.values().stream().mapToInt(Integer::intValue).sum();
        int goodsWorth = (int) Math.floor(items * GOODS_VALUE);
        int money = Math.max(0, total - goodsWorth);
        if (n.treasury + 1e-9 < money)
            return Component.literal("The price is " + total + " (" + perHead + " a head)" + (goodsWorth > 0 ? ", your goods count for " + goodsWorth : "")
                    + ": the treasury holds only " + (int) n.treasury + ".");
        TownRecord dest = null;                                  // the nearest pair: one of our towns and one of their villages
        Tribes.Place place = null;
        double best = Double.MAX_VALUE;
        for (TownRecord t : OctoWorld.get(server).towns()) {
            if (!n.id.equals(t.nation())) continue;
            Tribes.Place v = Tribes.villageNear(server, tribe.id, t.centre().getX(), t.centre().getZ());
            if (v == null) continue;
            double d = Math.hypot(v.x() - t.centre().getX(), v.z() - t.centre().getZ());
            if (d < best) { best = d; dest = t; place = v; }
        }
        if (nearestTown(server, n.id, 0, 0) == null) return Component.literal("You have no town to take them to.");
        if (dest == null) return Component.literal("The " + tribe.name + " have no village left.");
        TownData td = TownData.get(server);
        TownState dst = td.state(dest.id());
        for (var e : goods.entrySet())
            if (dst.stockpile.getOrDefault(e.getKey(), 0) < e.getValue())
                return Component.literal(dest.name() + " hasn't " + e.getValue() + " " + e.getKey().replaceAll(".*:", "").replace('_', ' ') + ".");
        BlockPos at = place.town() != null ? place.town().centre() : new BlockPos(place.x(), dest.centre().getY(), place.z());
        Object way = SettlementService.way(server.overworld(), dest, at);        // the buyer's own wagons or ships fetch them
        if (!(way instanceof SettlementService.Way w)) return (Component) way;
        n.treasury -= money;
        tribe.treasury += money;
        for (var e : goods.entrySet()) dst.take(TownState.item(e.getKey()), e.getValue());
        TownService.sync(server, dest, dst);
        td.setDirty();
        long ticks = dispatch(server, s, n.id, place.town() != null ? place.town().id() : tribe.id, at, dest, people,
                new SettlerConvoy.Transfer(SettlerConvoy.Transfer.Kind.PURCHASE, tribe.id, dest.id()), reverse(w));
        data.purchases.merge(k, 1, Integer::sum);
        data.goodwill.merge(k, NATIVE_GOODWILL, Integer::sum);
        n.peopleBought += people;
        NativeDiplomacy.reply(server, data, tribe, n, "The " + tribe.name + " sell you " + people + " captives at " + perHead + " a head ("
                + total + (goodsWorth > 0 ? "; " + money + " money and goods worth " + goodsWorth : " money") + "). They are taken from "
                + place.name() + " to " + dest.name() + ", arriving in " + SettlementService.duration(ticks) + ". Goodwill +" + NATIVE_GOODWILL
                + "; their next price is " + nativePrice(data, tribe.id, n.id) + " a head.");
        DiplomacyService.broadcast(server, Component.literal("§6" + n.name + " has bought " + people + " captives from the " + tribe.name + "."));
        data.setDirty();
        NativeDiplomacy.refresh(server, s);
        return null;
    }

    // ---- the way, the convoy, the arrival -----------------------------------------------------------------

    /** the way from one town to another: the sending town's own route, or else the receiving town's ships fetch them */
    static Object route(ServerLevel level, TownRecord from, TownRecord to) {
        Object w = SettlementService.way(level, from, to.centre());
        if (w instanceof SettlementService.Way) return w;
        Object back = SettlementService.way(level, to, from.centre());
        return back instanceof SettlementService.Way b ? reverse(b) : w;
    }

    /** the same way travelled the other way round (the sea voyage's first and last points swap ends) */
    static SettlementService.Way reverse(SettlementService.Way w) {
        long[] p = w.path();
        int n = p.length;
        long[] r = new long[n];
        for (int i = 0; i < n; i++) r[i] = p[n - 1 - i];
        return w.bySea() ? new SettlementService.Way(r, n - 1 - w.seaTo(), n - 1 - w.seaFrom()) : new SettlementService.Way(r, -1, -1);
    }

    /** starts the people on their way; returns the travel time in ticks */
    static long dispatch(MinecraftServer server, WorldSnapshot s, UUID nation, UUID sourceTown, BlockPos from, TownRecord dest, int people,
                         SettlerConvoy.Transfer tr, SettlementService.Way way) { return dispatch(server, s, nation, sourceTown, from, dest, people, Map.of(), tr, way); }

    /** {@code goods}: items they bring along (AID only) */
    static long dispatch(MinecraftServer server, WorldSnapshot s, UUID nation, UUID sourceTown, BlockPos from, TownRecord dest, int people, Map<String, Integer> goods,
                         SettlerConvoy.Transfer tr, SettlementService.Way way) {
        long now = server.overworld().getGameTime();
        long ticks = Math.max(SettlementService.MIN_TRAVEL_SECONDS, Math.round(SettlerConvoy.seconds(way.path(), way.seaFrom(), way.seaTo()))) * 20L;
        s.convoys.add(new SettlerConvoy(UUID.randomUUID(), nation, sourceTown, from, dest.centre(), 0, "", (tr.kind() == SettlerConvoy.Transfer.Kind.REFUGEES ? "Refugees to " : tr.kind() == SettlerConvoy.Transfer.Kind.AID ? "Settlers to " : "Bonded workers to ") + dest.name(),
                people, goods, now, now + ticks, way.bySea() ? way.path() : new long[0], way.seaFrom(), way.seaTo(), tr));
        changed(server);
        return ticks;
    }

    /** a convoy of bonded people reached its town (SettlementService's tick): bonded workers there, or free if the law changed */
    static void arrive(MinecraftServer server, WorldSnapshot s, SettlerConvoy v) {
        Nation n = s.nations.get(v.nation());
        TownRecord dest = OctoWorld.get(server).town(v.transfer().destTown()).orElse(null);
        if (n != null && (dest == null || !n.id.equals(dest.nation()))) {        // the town was lost: the nation's nearest instead
            TownRecord near = nearestTown(server, n.id, v.site().getX(), v.site().getZ());
            if (near != null) dest = near;
        }
        if (dest == null) {
            if (n != null) tell(server, n, "§7The " + v.settlers() + " people taken to a town that is gone went their own way.");
            return;
        }
        TownState st = TownData.get(server).state(dest.id());
        boolean aid = v.transfer().kind() == SettlerConvoy.Transfer.Kind.AID, refugees = aid || v.transfer().kind() == SettlerConvoy.Transfer.Kind.REFUGEES;
        if (aid) {
            v.supplies().forEach((item, k) -> st.stockpile.merge(item, k, Integer::sum));
            if (StateAi.led(n)) n.charter.note(server.overworld().getDayTime() / 24000L, v.settlers() + " settlers" + (v.supplies().isEmpty() ? "" : " and " + v.supplies().values().stream().mapToInt(Integer::intValue).sum() + " goods") + " from the overlord reach " + dest.name() + ".");
        }
        boolean bound = !refugees && n != null && n.id.equals(dest.nation()) && Bondage.holdsSlaves(n);
        if (bound) st.enslaved += v.settlers();
        else st.population += v.settlers();
        TownService.recompute(st);
        TownService.sync(server, dest, st);
        TownData.get(server).setDirty();
        if (n != null && refugees) tell(server, n, v.settlers() + " refugees have reached " + dest.name() + ".");
        else if (n != null) tell(server, n, bound ? "§6" + v.settlers() + " bonded people reached " + dest.name() + ". They work there now, unpaid."
                : v.settlers() + " people reached " + dest.name() + " and are free there: " + n.name + " keeps no slaves now.");
    }

    /** abolition (Bondage#free): everyone bought, sold or moved by this nation and still on the way goes free. Returns how many */
    static int freeInTransit(MinecraftServer server, WorldSnapshot s, Nation n) {
        long now = server.overworld().getGameTime();
        int freed = 0;
        for (SettlerConvoy v : new ArrayList<>(s.convoys)) {
            if (!v.bonded() || v.transfer().kind() == SettlerConvoy.Transfer.Kind.REFUGEES || v.transfer().kind() == SettlerConvoy.Transfer.Kind.AID || !(n.id.equals(v.nation()) || n.id.equals(v.transfer().seller()))) continue;
            s.convoys.remove(v);
            freed += v.settlers();
            double[] p = v.position(now);
            TownRecord t = nearestTown(server, n.id, (int) p[0], (int) p[1]);
            if (t == null) t = OctoWorld.get(server).town(v.transfer().destTown()).orElse(null);
            if (t != null) {
                TownState st = TownData.get(server).state(t.id());
                st.population += v.settlers();
                TownService.recompute(st);
                TownService.sync(server, t, st);
            }
            String line = v.settlers() + " people on their way to bondage are free" + (t == null ? "" : " in " + t.name()) + ": " + n.name + " has abolished slavery.";
            Nation other = s.nations.get(n.id.equals(v.nation()) ? v.transfer().seller() : v.nation());
            tell(server, n, "§a" + line);
            if (other != null && other != n) tell(server, other, "§a" + line);
        }
        if (freed > 0) {
            TownData.get(server).setDirty();
            changed(server);
        }
        return freed;
    }

    // ---- helpers ------------------------------------------------------------------------------------------

    @Nullable
    private static TownRecord town(MinecraftServer server, String id) {
        try {
            return OctoWorld.get(server).town(UUID.fromString(id)).orElse(null);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    @Nullable
    static TownRecord nearestTown(MinecraftServer server, UUID nation, int x, int z) {
        TownRecord best = null;
        double bd = Double.MAX_VALUE;
        for (TownRecord t : OctoWorld.get(server).towns()) {
            if (!nation.equals(t.nation())) continue;
            double d = Math.hypot(t.centre().getX() - x, t.centre().getZ() - z);
            if (d < bd) { bd = d; best = t; }
        }
        return best;
    }

    private static void changed(MinecraftServer server) {
        OctoWorldData.get(server).setDirty();
        OctoNetwork.syncAll(server);
    }

    private static void tell(MinecraftServer server, Nation n, String msg) {
        Component c = Component.literal(msg);
        for (ServerPlayer p : server.getPlayerList().getPlayers())
            if (n.members.contains(p.getUUID())) {
                OctoNetwork.feedback(p, c);
                p.sendSystemMessage(c);
            }
    }
}
