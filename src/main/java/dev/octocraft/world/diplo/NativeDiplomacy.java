package dev.octocraft.world.diplo;

import dev.octocraft.town.TownData;
import dev.octocraft.town.TownService;
import dev.octocraft.town.TownState;
import dev.octocraft.world.Nation;
import dev.octocraft.world.OctoWorld;
import dev.octocraft.world.Relation;
import dev.octocraft.world.TownRecord;
import dev.octocraft.world.Tribes;
import dev.octocraft.world.TribesData;
import dev.octocraft.world.WorldSnapshot;
import dev.octocraft.world.diplo.Offer.Kind;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

/**
 * Native peoples answer diplomacy (Q2: still no AI nations; this is the small step the review recommends). Offers to a
 * people are answered at once, by fixed rules, and the reason is told to the proposer and shown in the Diplomacy screen:
 * <ul>
 *   <li><b>embassy:</b> accepted unless at war;</li>
 *   <li><b>peace:</b> accepted once the war has lasted {@link #PEACE_AFTER_SECONDS}, or they have lost a village to you,
 *       or your gifts during the war come to {@link #PEACE_GIFTS} points. Never as subjects. For land (the chunks marked)
 *       only when beaten: a village lost to you, or half their warriors fallen; then up to half of what they hold, never the
 *       land round a standing village ({@link #cedable}). A demand (ultimatum) goes by the same rule; refused, it is war. Peace halves
 *       their grievance and starts a truce ({@link #TRUCE_SECONDS}, or the offer's longer one);</li>
 *   <li><b>trade agreement:</b> accepted if not at war, their goodwill is not below 0 and you haven't encroached on their
 *       land in the last {@link #ENCROACH_MEMORY_SECONDS};</li>
 *   <li><b>gifts</b> (money from the treasury, goods from your town nearest them): a point per 10 money or 16 goods;
 *       goodwill rises by the points and grievance falls by a point per {@link #GIFT_PER_GRIEVANCE};</li>
 *   <li><b>captives:</b> a people whose data says {@code "sells_captives": true} sells captives to a slaveholding nation
 *       that is not at war with it and has its goodwill (world/BondedTrade#buyFromNatives: price, rise, goodwill);</li>
 *   <li>everything else (alliances, pacts, subjects...) is refused: they don't make such agreements.</li>
 * </ul>
 * War costs {@link #WAR_GOODWILL} goodwill; goodwill drifts back to 0 by a point a review. State in {@link TribesData}.
 */
public final class NativeDiplomacy {
    /** chunks round a standing village that it never hands over: it has to be taken */
    public static final int VILLAGE_KEEPS = 3;
    public static int PEACE_AFTER_SECONDS = 900, PEACE_GIFTS = 10, TRUCE_SECONDS = 2400, ENCROACH_MEMORY_SECONDS = 600;
    public static final int WAR_GOODWILL = 10, GIFT_PER_GRIEVANCE = 5, MONEY_PER_POINT = 10, GOODS_PER_POINT = 16, MAX_GIFT_MONEY = 100_000;

    private NativeDiplomacy() {}

    public static String key(UUID tribe, UUID nation) { return tribe + ">" + nation; }

    // ---- answering ---------------------------------------------------------------------------------------

    /** a people's answer to an offer just made to it (DiplomacyService#propose) */
    public static void answer(MinecraftServer server, WorldSnapshot s, Offer o) {
        Nation tribe = s.nations.get(o.to()), from = s.nations.get(o.from());
        if (tribe == null || from == null) return;
        TribesData data = TribesData.get(server);
        long now = server.overworld().getGameTime();
        String k = key(tribe.id, from.id);
        String why;
        boolean yes;
        switch (o.kind()) {
            case EMBASSY -> {
                yes = s.relation(tribe.id, from.id) != Relation.WAR;
                why = yes ? "they will receive your envoys" : "not while you make war on them";
            }
            case PEACE -> {
                String[] r = peace(server, s, data, tribe, from, o, now);
                yes = r[0] != null;
                why = yes ? r[0] : r[1];
            }
            case ULTIMATUM -> {                                       // a demand for land: yielded only by a beaten people
                why = landRefusal(s, data, tribe, from, o.take().length);
                yes = why == null;
                if (yes) why = "they can't stand another war";
            }
            case LAND_EXCHANGE -> { yes = false; why = "they will not trade their land away. Only a lost war makes them give it up (a demand, or the terms of a peace)"; }
            case TRADE_AGREEMENT -> {
                String r = tradeRefusal(s, data, tribe, from, now);
                yes = r == null;
                why = yes ? "they will trade: goodwill " + data.goodwill.getOrDefault(k, 0) + ", no war, no recent encroachment" : r;
            }
            case MESSAGE -> {
                s.offers.remove(o);
                reply(server, data, tribe, from, "The " + tribe.name + " listen to your message.");
                refresh(server, s);
                return;
            }
            default -> { yes = false; why = "they don't make such agreements"; }
        }
        if (yes) {
            Component err = DiplomacyService.accept(server, s, tribe, o);
            if (err != null) { yes = false; why = err.getString(); }
            else if (o.kind() == Kind.PEACE || o.kind() == Kind.ULTIMATUM) {
                for (long c : o.take()) data.ceded.add(c);
                madePeace(data, tribe, from, o, now);                   // (a demand met brings the same truce)
            }
        } else {
            DiplomacyService.decline(server, s, tribe, o);
        }
        reply(server, data, tribe, from, "The " + tribe.name + (yes ? " accept your " : " refuse your ")
                + o.kind().title().getString().toLowerCase() + ": " + why + ".");
        data.setDirty();
        refresh(server, s);
    }

    /** {accept reason, null} or {null, refuse reason} */
    private static String[] peace(MinecraftServer server, WorldSnapshot s, TribesData data, Nation tribe, Nation from, Offer o, long now) {
        if (s.relation(tribe.id, from.id) != Relation.WAR) return new String[] {null, "there is no war"};
        if (o.subject() != null) return new String[] {null, "they will not become anyone's subjects"};
        if (o.take().length > 0) {
            String r = landRefusal(s, data, tribe, from, o.take().length);
            return r == null ? new String[] {"they are beaten, and give up " + o.take().length + " chunks of their land", null} : new String[] {null, r};
        }
        String k = key(tribe.id, from.id);
        long began = data.warBegan.computeIfAbsent(k, x -> data.warSince.getOrDefault(x, now));
        long age = (now - began) / 20;
        int lost = villagesLost(data, tribe.id, from.id);
        int gifts = data.gifted.getOrDefault(k, 0);
        if (lost > 0) return new String[] {"they have lost " + lost + (lost == 1 ? " village" : " villages") + " to you", null};
        if (age >= PEACE_AFTER_SECONDS) return new String[] {"the war has gone on " + age / 60 + " minutes", null};
        if (gifts >= PEACE_GIFTS) return new String[] {"your gifts (" + gifts + " points) speak for you", null};
        return new String[] {null, "the war is only " + age / 60 + " of " + PEACE_AFTER_SECONDS / 60 + " minutes old, they have lost no village to you, and your gifts come to "
                + gifts + " of " + PEACE_GIFTS + " points"};
    }

    /** a people gives up land only to a nation that has beaten it: a village taken, or half its warriors fallen */
    private static boolean beaten(TribesData data, UUID tribe, UUID nation) {
        return villagesLost(data, tribe, nation) > 0 || Tribes.broken(data, tribe);
    }

    /** a beaten people annexed whole: its villages are our towns and its land ours, and the people are a nation no more */
    @Nullable
    static Component annex(MinecraftServer server, WorldSnapshot s, Nation n, @Nullable Nation tribe) {
        if (tribe == null || !Tribes.isTribe(tribe)) return Component.literal("Only native peoples can be annexed this way.");
        if (s.relation(tribe.id, n.id) != Relation.WAR) return Component.literal("You have to be at war with the " + tribe.name + " to annex them.");
        if (!beaten(TribesData.get(server), tribe.id, n.id))
            return Component.literal("The " + tribe.name + " are not beaten: take a village of theirs, or fell half their warriors, and they can be annexed.");
        DiplomacyService.broadcast(server, Component.literal("§6" + n.name + " has annexed the " + tribe.name + "."));
        Tribes.annex(server, s, tribe.id, n.id);
        refresh(server, s);
        return null;
    }

    /** why they won't hand over this much land (null: they would) */
    @Nullable
    private static String landRefusal(WorldSnapshot s, TribesData data, Nation tribe, Nation from, int chunks) {
        if (!beaten(data, tribe.id, from.id)) return "they are not beaten: they give up land only once you have taken a village of theirs, or half their warriors have fallen";
        int most = s.claimCount(tribe.id) / 2;
        return chunks > most ? "you ask for " + chunks + " chunks, and they will give up " + most + " at most at one time (half of what they hold)" : null;
    }

    /** of the land asked of a people, what it could hand over: not the ground round its standing villages, which have to be taken */
    static long[] cedable(MinecraftServer server, Nation tribe, long[] take) {
        java.util.Set<net.minecraft.world.level.ChunkPos> kept = new java.util.HashSet<>();
        for (TownRecord t : OctoWorld.get(server).towns()) if (tribe.id.equals(t.nation())) kept.addAll(t.claims());
        int[] h = tribe.homeland;
        return java.util.Arrays.stream(take).filter(c -> {
            var p = new net.minecraft.world.level.ChunkPos(c);
            if (kept.contains(p)) return false;
            for (int i = 0; i + 2 < h.length; i += 3)
                if (Math.abs(h[i] - p.x) <= VILLAGE_KEEPS && Math.abs(h[i + 1] - p.z) <= VILLAGE_KEEPS) return false;
            return true;
        }).toArray();
    }

    /** minutes left of a truce with a people, 0 without one (no demands while it lasts) */
    static long truceMinutes(MinecraftServer server, UUID tribe, UUID nation) {
        Long until = TribesData.get(server).truce.get(key(tribe, nation));
        long now = server.overworld().getGameTime();
        return until == null || until <= now ? 0 : (until - now + 1199) / 1200;
    }

    /** after a peace with a people: half the grievance forgiven, a truce, the war's record cleared */
    private static void madePeace(TribesData data, Nation tribe, Nation from, Offer o, long now) {
        String k = key(tribe.id, from.id);
        Integer g = data.grievance.get(k);
        if (g != null) { if (g / 2 > 0) data.grievance.put(k, g / 2); else data.grievance.remove(k); }
        long truce = Math.max(TRUCE_SECONDS * 20L, o.duration() * dev.octocraft.world.law.LawService.DAY);
        data.truce.put(k, now + truce);
        data.warSince.remove(k);
        data.warBegan.remove(k);
        data.gifted.remove(k);
    }

    @Nullable
    private static String tradeRefusal(WorldSnapshot s, TribesData data, Nation tribe, Nation from, long now) {
        String k = key(tribe.id, from.id);
        if (s.relation(tribe.id, from.id) == Relation.WAR) return "not while you make war on them";
        int gw = data.goodwill.getOrDefault(k, 0);
        if (gw < 0) return "their goodwill toward you is " + gw + " (gifts would mend it)";
        Long enc = data.encroached.get(k);
        if (enc != null && now - enc < ENCROACH_MEMORY_SECONDS * 20L)
            return "you have pressed on their land in the last " + ENCROACH_MEMORY_SECONDS / 60 + " minutes";
        return null;
    }

    /** villages of this people taken by this nation */
    public static int villagesLost(TribesData data, UUID tribe, UUID nation) {
        String people = Tribes.keyOf(tribe);
        if (people == null) return 0;
        int n = 0;
        for (var e : data.taken.entrySet()) if (e.getKey().startsWith(people + "/") && nation.equals(e.getValue())) n++;
        return n;
    }

    /** is there a truce after a peace? */
    public static boolean truce(TribesData data, String key, long now) {
        Long until = data.truce.get(key);
        return until != null && now < until;
    }

    /** a war began between a people and a nation (either side started it) */
    public static void warBegun(MinecraftServer server, UUID tribe, UUID nation) {
        TribesData data = TribesData.get(server);
        String k = key(tribe, nation);
        data.warBegan.put(k, server.overworld().getGameTime());
        data.goodwill.merge(k, -WAR_GOODWILL, Integer::sum);
        data.gifted.remove(k);
        data.truce.remove(k);
        data.setDirty();
    }

    // ---- gifts --------------------------------------------------------------------------------------------

    /** a gift to a people: money from the treasury and goods ("item=n,...") from the giver's town nearest them */
    @Nullable
    public static Component gift(MinecraftServer server, WorldSnapshot s, Nation n, @Nullable Nation tribe, int money, String goodsSpec) {
        if (tribe == null || !Tribes.isTribe(tribe)) return Component.literal("Gifts go to native peoples only.");
        if (money < 0 || money > n.treasury) return Component.literal("The treasury holds " + (int) n.treasury + ".");
        Map<String, Integer> goods = new LinkedHashMap<>();
        goodsSpec = goodsSpec == null ? "" : goodsSpec.strip();
        if (!goodsSpec.isEmpty())
            for (String part : goodsSpec.split(",")) {
                String[] kv = part.split("=", 2);
                ResourceLocation item = ResourceLocation.tryParse(kv[0].trim());
                if (item == null || !BuiltInRegistries.ITEM.containsKey(item)) return Component.literal("Unknown item: " + kv[0].trim() + ".");
                int c;
                try { c = Integer.parseInt(kv.length > 1 ? kv[1].trim() : ""); } catch (NumberFormatException e) { return Component.literal("Goods as item=amount."); }
                if (c < 1) return Component.literal("Goods as item=amount.");
                goods.merge(item.toString(), c, Integer::sum);
            }
        int items = goods.values().stream().mapToInt(Integer::intValue).sum();
        int points = money / MONEY_PER_POINT + items / GOODS_PER_POINT;
        if (points <= 0) return Component.literal("Too small a gift: a point is " + MONEY_PER_POINT + " money or " + GOODS_PER_POINT + " goods.");
        TownRecord town = null;
        TownState st = null;
        if (!goods.isEmpty()) {
            town = nearestTown(server, n.id, tribe);
            if (town == null) return Component.literal("You have no town to send goods from.");
            st = TownData.get(server).state(town.id());
            for (var e : goods.entrySet())
                if (st.stockpile.getOrDefault(e.getKey(), 0) < e.getValue())
                    return Component.literal(town.name() + " hasn't " + e.getValue() + " " + e.getKey().replaceAll(".*:", "").replace('_', ' ') + ".");
            for (var e : goods.entrySet()) st.take(TownState.item(e.getKey()), e.getValue());
            TownService.sync(server, town, st);
        }
        n.treasury -= money;
        TribesData data = TribesData.get(server);
        String k = key(tribe.id, n.id);
        data.goodwill.merge(k, points, Integer::sum);
        int less = points / GIFT_PER_GRIEVANCE;
        Integer g = data.grievance.get(k);
        int was = g == null ? 0 : g;
        if (g != null) { if (g - less > 0) data.grievance.put(k, g - less); else data.grievance.remove(k); }
        if (s.relation(tribe.id, n.id) == Relation.WAR) data.gifted.merge(k, points, Integer::sum);
        reply(server, data, tribe, n, "The " + tribe.name + " accept your gift" + (town == null ? "" : " from " + town.name())
                + ": goodwill +" + points + " (now " + data.goodwill.get(k) + "), grievance " + was + " -> " + data.grievance.getOrDefault(k, 0)
                + (s.relation(tribe.id, n.id) == Relation.WAR ? ", gifts this war " + data.gifted.get(k) + " of " + PEACE_GIFTS + " for peace" : "") + ".");
        data.setDirty();
        refresh(server, s);
        return null;
    }

    @Nullable
    private static TownRecord nearestTown(MinecraftServer server, UUID nation, Nation tribe) {
        double x = 0, z = 0;
        if (tribe.homeland.length >= 3) { x = tribe.homeland[0] * 16 + 8; z = tribe.homeland[1] * 16 + 8; }
        TownRecord best = null;
        double bd = Double.MAX_VALUE;
        for (TownRecord t : OctoWorld.get(server).towns()) {
            if (!nation.equals(t.nation())) continue;
            double d = Math.hypot(t.centre().getX() - x, t.centre().getZ() - z);
            if (d < bd) { bd = d; best = t; }
        }
        return best;
    }

    // ---- what the Diplomacy screen shows ------------------------------------------------------------------

    /** the people's answer: kept for the Diplomacy screen, told to the nation (also world/BondedTrade's purchases) */
    public static void reply(MinecraftServer server, TribesData data, Nation tribe, Nation to, String line) {
        data.replies.put(key(tribe.id, to.id), line);
        data.setDirty();
        Component c = Component.literal(line);
        for (ServerPlayer p : server.getPlayerList().getPlayers()) if (to.members.contains(p.getUUID())) {
            dev.octocraft.network.OctoNetwork.feedback(p, c);
            p.sendSystemMessage(c);
        }
    }

    /** what they'd say now to peace (at war) or a trade agreement (at peace) */
    public static String stance(WorldSnapshot s, TribesData data, Nation tribe, Nation n, long now) {
        String k = key(tribe.id, n.id);
        String gw = "goodwill " + data.goodwill.getOrDefault(k, 0) + ", grievance " + data.grievance.getOrDefault(k, 0);
        if (s.relation(tribe.id, n.id) == Relation.WAR) {
            long began = data.warBegan.getOrDefault(k, data.warSince.getOrDefault(k, now));
            long age = (now - began) / 20;
            int lost = villagesLost(data, tribe.id, n.id), gifts = data.gifted.getOrDefault(k, 0);
            boolean yes = lost > 0 || age >= PEACE_AFTER_SECONDS || gifts >= PEACE_GIFTS;
            return "Peace now: " + (yes ? "they would accept" : "they would refuse") + " (war " + age / 60 + "/" + PEACE_AFTER_SECONDS / 60
                    + " min, villages lost " + lost + ", gifts " + gifts + "/" + PEACE_GIFTS + "; " + gw + "). "
                    + (beaten(data, tribe.id, n.id) ? "Beaten: you can annex them whole, or take land you mark, up to half of theirs" : "Not beaten: they would give up no land");
        }
        String truce = truce(data, k, now) ? ", truce " + (data.truce.get(k) - now) / 1200 + " min left" : "";
        String r = tradeRefusal(s, data, tribe, n, now);
        return "Trade now: " + (r == null ? "they would accept" : "they would refuse: " + r) + " (" + gw + truce + ")" + captives(data, tribe, n);
    }

    /** a people that sells captives (world/BondedTrade): their price to this nation, or why they won't sell */
    private static String captives(TribesData data, Nation tribe, Nation n) {
        if (!Tribes.isTribe(tribe) || !Tribes.sellsCaptives(tribe.id, false)) return "";
        String why = dev.octocraft.world.BondedTrade.cannotTrade(n);
        int gw = data.goodwill.getOrDefault(key(tribe.id, n.id), 0);
        if (why == null && gw < 0) why = "their goodwill toward you is " + gw;
        int bought = data.purchases.getOrDefault(key(tribe.id, n.id), 0);
        return ". Captives: " + (why == null ? "they sell at " + dev.octocraft.world.BondedTrade.nativePrice(data, tribe.id, n.id) + " a head"
                + (bought > 0 ? " (" + bought + " purchases before)" : "") : "they won't sell to you: " + why);
    }

    /** rebuilds the synced stances for every nation and people with anything between them */
    public static void refresh(MinecraftServer server, WorldSnapshot s) {
        TribesData data = TribesData.get(server);
        long now = server.overworld().getGameTime();
        s.nativeStance.clear();
        for (Nation tribe : s.nations.values()) {
            if (!Tribes.isTribe(tribe)) continue;
            for (Nation n : s.nations.values()) {
                if (Tribes.isTribe(n)) continue;
                String k = key(tribe.id, n.id);
                boolean war = s.relation(tribe.id, n.id) == Relation.WAR;
                if (war) data.warBegan.putIfAbsent(k, data.warSince.getOrDefault(k, now));
                if (!war && !data.replies.containsKey(k) && !data.goodwill.containsKey(k) && !data.grievance.containsKey(k)
                        && !data.truce.containsKey(k) && !data.encroached.containsKey(k)
                        && !(dev.octocraft.world.Bondage.holdsSlaves(n) && Tribes.sellsCaptives(tribe.id, false))) continue;
                s.nativeStance.put(k, data.replies.getOrDefault(k, "") + "\n" + stance(s, data, tribe, n, now));
            }
        }
    }
}
