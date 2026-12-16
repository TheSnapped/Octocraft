package dev.octocraft.world.diplo;

import com.mojang.brigadier.arguments.StringArgumentType;
import dev.octocraft.network.OctoNetwork;
import dev.octocraft.world.Faction;
import dev.octocraft.world.Nation;
import dev.octocraft.world.OctoWorldData;
import dev.octocraft.world.Relation;
import dev.octocraft.world.TerritoryService;
import dev.octocraft.world.WorldSnapshot;
import dev.octocraft.world.diplo.Offer.Kind;
import dev.octocraft.world.law.LawService;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

/**
 * Server rules for diplomacy between player nations: offers (proposed by one leader, accepted or declined by the
 * other), standing agreements, unilateral acts, and wars (with guarantees, pacts, factions and subjects joining).
 * Goods never move here: trade agreements and embargoes only decide which convoys the logistics system lets
 * through, once it exists.
 */
public final class DiplomacyService {
    public static final int MESSAGE_MAX = 200;
    /** proposer-chosen terms: agreement length in days (0 = indefinite) and reply deadline in in-game hours */
    public static final int MAX_DURATION_DAYS = 120, MIN_REPLY_HOURS = 1, MAX_REPLY_HOURS = 120, MAX_NOTICE_DAYS = 30;
    public static final long HOUR = LawService.DAY / 24;

    public enum Op { PROPOSE, ACCEPT, DECLINE, CANCEL_OFFER, END_AGREEMENT, GRANT_ACCESS, GUARANTEE, EMBARGO, DECLARE_INDEPENDENCE,
        SET_TRIBUTE,             // the overlord sets its subject's tribute: duration = share percent (0: fixed goods), message = "item=n,item=n" (both empty: none)
        GIFT,                    // to a native people: duration = money, message = "item=n,..." from the giver's town nearest them
        GRANT_LAND,              // an overlord hands land to its subject, nothing asked: give = chunks (a town's centre among them: the whole town)
        BUY_CAPTIVES,            // from a native people that sells them (world/BondedTrade): duration = people, message = "item=n,..." toward the price
        ANNEX_NATIVES            // a beaten native people at war with us, whole: every village and all its land
    }
    // a BONDED_SALE proposal (world/BondedTrade): subject = the seller's town, give = [people, money], message = "item=n,..." asked of the buyer

    private DiplomacyService() {}

    public static void init() {
        NeoForge.EVENT_BUS.addListener(RegisterCommandsEvent.class, e -> e.getDispatcher().register(
                Commands.literal("octocraft").then(Commands.literal("offer")
                        .then(Commands.literal("accept").then(Commands.argument("id", StringArgumentType.word())
                                .executes(c -> respond(c.getSource().getPlayerOrException(), StringArgumentType.getString(c, "id"), true))))
                        .then(Commands.literal("decline").then(Commands.argument("id", StringArgumentType.word())
                                .executes(c -> respond(c.getSource().getPlayerOrException(), StringArgumentType.getString(c, "id"), false)))))));
    }

    private static int respond(ServerPlayer p, String id, boolean accept) {
        handle(p, accept ? Op.ACCEPT : Op.DECLINE, id, "", "", List.of(), List.of(), "", 0, 0);
        return 1;
    }

    // ---- entry point from the network ----------------------------------------------------------------
    public static void handle(ServerPlayer p, Op op, String target, String kind, String subject,
                              List<Long> give, List<Long> take, String message, int duration, int replyHours) {
        duration = Math.max(0, Math.min(duration, op == Op.END_AGREEMENT ? MAX_NOTICE_DAYS : op == Op.GIFT ? NativeDiplomacy.MAX_GIFT_MONEY : MAX_DURATION_DAYS));
        replyHours = Math.max(MIN_REPLY_HOURS, Math.min(replyHours, MAX_REPLY_HOURS));
        OctoWorldData data = OctoWorldData.get(p.server);
        WorldSnapshot s = data.state;
        Nation n = s.nationOf(p.getUUID());
        if (n == null) { reply(p, "no_nation"); return; }
        if (!n.may(p.getUUID(), dev.octocraft.world.Council.Power.DIPLOMACY)) { reply(p, "leader_only"); return; }
        UUID tid = uuid(target);
        if (tid == null) return;
        Component err = switch (op) {
            case PROPOSE -> propose(p, s, n, s.nations.get(tid), kind, uuid(subject), give, take, message, duration, replyHours);
            case ACCEPT -> accept(p.server, s, n, s.offer(tid));
            case DECLINE -> decline(p.server, s, n, s.offer(tid));
            case CANCEL_OFFER -> cancel(s, n, s.offer(tid));
            case END_AGREEMENT -> end(p.server, s, n, tid, duration);
            case GRANT_ACCESS -> unilateral(p.server, s, n, s.nations.get(tid), AgreementType.MILITARY_ACCESS, duration);
            case GUARANTEE -> unilateral(p.server, s, n, s.nations.get(tid), AgreementType.GUARANTEE, duration);
            case EMBARGO -> unilateral(p.server, s, n, s.nations.get(tid), AgreementType.EMBARGO, duration);
            case DECLARE_INDEPENDENCE -> independence(p.server, s, n);
            case SET_TRIBUTE -> TributeService.set(p.server, s, n, tid, duration, message);
            case GIFT -> NativeDiplomacy.gift(p.server, s, n, s.nations.get(tid), duration, message);
            case ANNEX_NATIVES -> NativeDiplomacy.annex(p.server, s, n, s.nations.get(tid));
            case GRANT_LAND -> grantLand(p.server, s, n, s.nations.get(tid), give);
            case BUY_CAPTIVES -> dev.octocraft.world.BondedTrade.buyFromNatives(p.server, s, n, s.nations.get(tid), duration, message);
        };
        if (err != null) {
            OctoNetwork.feedback(p, err.copy().withStyle(ChatFormatting.RED));
            return;
        }
        data.setDirty();
        OctoNetwork.syncAll(p.server);
    }

    // ---- land to a subject --------------------------------------------------------------------------
    /**
     * the overlord gives land to its subject, its own or land nobody claims: no embassy, no acceptance. Its own has no
     * limit; unclaimed land counts against the subject's claim limit, all or nothing. Where the centre of a
     * town is among the chunks the whole town goes with its people and stores (never the capital); the rest of the
     * land of a town that stays is left with it. Null if done, else why not (public for the devtests).
     */
    @Nullable
    public static Component grantLand(MinecraftServer server, WorldSnapshot s, Nation n, @Nullable Nation subject, List<Long> give) {
        if (subject == null || !n.id.equals(s.overlordOf(subject.id))) return msg("not_your_subject");
        long[] land = owned(s, n.id, give);
        long[] free = TerritoryService.free(server.overworld(), s, subject.id, give, land);
        if (land.length + free.length == 0) return msg("no_land_marked");
        if (free.length > 0) {
            TerritoryService.refreshPopulation(server, s);
            int room = Math.max(0, TerritoryService.claimCap(subject) - TerritoryService.landClaims(server.overworld(), s, subject.id));
            int dry = TerritoryService.dry(server.overworld(), free);
            if (dry > room) return msg("grant_cap", dry, subject.name, room);
        }
        Set<Long> marked = new LinkedHashSet<>();
        for (long c : land) marked.add(c);
        List<String> names = new ArrayList<>();
        List<dev.octocraft.world.TownRecord> towns = new ArrayList<>();
        for (var t : dev.octocraft.world.OctoWorld.get(server).towns()) {
            if (!n.id.equals(t.nation()) || !t.dimension().equals(net.minecraft.world.level.Level.OVERWORLD)) continue;
            if (marked.contains(new net.minecraft.world.level.ChunkPos(t.centre()).toLong())) {
                if (t.id().equals(n.capital)) return msg("grant_capital", t.name());
                towns.add(t);
                names.add(t.name());
            }
        }
        var stays = dev.octocraft.world.SettlementService.townChunks(server, n.id);
        for (var t : towns) for (var c : t.claims()) stays.remove(c.toLong());
        int chunks = 0;
        for (long c : marked) if (!stays.contains(c)) { s.claims.put(c, subject.id); chunks++; }
        for (long c : free) { s.claims.put(c, subject.id); chunks++; }
        for (var t : towns) dev.octocraft.world.Handover.town(server, s, t, subject);
        if (chunks == 0) return msg("grant_town_land");
        if (dev.octocraft.world.StateAi.led(subject) && dev.octocraft.world.TerritoryService.regrowTowns(server, subject.id) > 0)
            for (ServerPlayer p : server.getPlayerList().getPlayers()) dev.octocraft.world.OctoWorld.get(server).syncTo(p);   // its towns grow into it
        broadcast(server, names.isEmpty() ? msg("granted", n.name, subject.name, chunks)
                : msg("granted_towns", n.name, subject.name, chunks, String.join(", ", names)));
        return null;
    }

    // ---- offers -------------------------------------------------------------------------------------
    @Nullable
    private static Component propose(ServerPlayer p, WorldSnapshot s, Nation n, @Nullable Nation t, String kindName,
                                     @Nullable UUID subject, List<Long> give, List<Long> take, String message,
                                     int duration, int replyHours) {
        Kind kind;
        try { kind = Kind.valueOf(kindName); } catch (IllegalArgumentException e) { return null; }
        if (t == null || t.id.equals(n.id)) return null;
        if (kind.needsEmbassy() && !s.hasEmbassy(n.id, t.id)) return msg("needs_embassy", t.name);
        for (Offer o : s.offers) {
            if (o.kind() == kind && o.from().equals(n.id) && o.to().equals(t.id)) return msg("offer_pending");
        }
        message = message.strip();
        if (message.length() > MESSAGE_MAX) message = message.substring(0, MESSAGE_MAX);
        Relation r = s.relation(n.id, t.id);
        long[] giveArr = new long[0], takeArr = new long[0];
        Offer.Sale[] sale = {null};
        String goodsSpec = message;
        Component bad = switch (kind) {
            case EMBASSY -> s.hasEmbassy(n.id, t.id) ? msg("already_agreed") : null;
            case ALLIANCE -> r != Relation.NEUTRAL ? msg("not_neutral") : null;
            case REQUEST_ACCESS -> s.agreement(AgreementType.MILITARY_ACCESS, t.id, n.id) != null ? msg("already_agreed") : null;
            case NON_AGGRESSION, DEFENSIVE_PACT, TRADE_AGREEMENT -> {
                AgreementType at = AgreementType.valueOf(kind.name());     // same names as the agreements
                yield r == Relation.WAR ? msg("at_war") : s.agreement(at, n.id, t.id) != null ? msg("already_agreed") : null;
            }
            case CALL_TO_ARMS -> {
                Nation enemy = subject == null ? null : s.nations.get(subject);
                if (enemy == null || s.relation(n.id, enemy.id) != Relation.WAR) yield msg("not_at_war_with");
                if (s.relation(t.id, enemy.id) == Relation.WAR) yield msg("already_fighting", t.name);
                yield r == Relation.ALLIANCE || s.agreement(AgreementType.DEFENSIVE_PACT, n.id, t.id) != null
                        ? null : msg("allies_only");
            }
            case LAND_EXCHANGE, ULTIMATUM -> {
                giveArr = kind == Kind.ULTIMATUM ? new long[0] : owned(s, n.id, give);
                takeArr = owned(s, t.id, take);
                if (kind == Kind.ULTIMATUM && dev.octocraft.world.Tribes.isTribe(t)) {
                    long truce = NativeDiplomacy.truceMinutes(p.server, t.id, n.id);
                    if (truce > 0) yield Component.literal("There is a truce with the " + t.name + ": no demands for another " + truce + " minutes.");
                }
                if (takeArr.length > 0 && dev.octocraft.world.Tribes.isTribe(t) && (takeArr = NativeDiplomacy.cedable(p.server, t, takeArr)).length == 0)
                    yield Component.literal(VILLAGE_LAND);
                if (giveArr.length + takeArr.length == 0) yield msg("no_land_marked");
                if (kind == Kind.ULTIMATUM && takeArr.length == 0) yield msg("no_land_marked");
                if (kind == Kind.ULTIMATUM && r == Relation.WAR) yield msg("at_war");
                if (kind == Kind.ULTIMATUM && s.agreement(AgreementType.NON_AGGRESSION, n.id, t.id) != null) yield msg("nap_blocks");
                yield null;
            }
            case VASSALISE -> canBeSubject(s, t.id, n.id);
            case SUBMIT -> canBeSubject(s, n.id, t.id);
            case PEACE -> {                                       // terms: any land either way (none: white peace)
                giveArr = owned(s, n.id, give);
                takeArr = owned(s, t.id, take);
                if (r != Relation.WAR) yield msg("not_at_war");
                if (takeArr.length > 0 && dev.octocraft.world.Tribes.isTribe(t) && (takeArr = NativeDiplomacy.cedable(p.server, t, takeArr)).length == 0)
                    yield Component.literal(VILLAGE_LAND);
                // the "become our subject" term: subject = the proposer, who would be overlord (C31)
                if (subject != null && !subject.equals(n.id)) yield msg("subject_invalid");
                yield subject != null ? canBeSubject(s, t.id, n.id) : null;
            }
            case MESSAGE -> message.isEmpty() ? msg("empty_message") : null;
            case EMANCIPATION -> r != Relation.WAR ? msg("not_at_war")
                    : !dev.octocraft.world.Bondage.abolitionist(n) ? msg("not_abolitionist") : !dev.octocraft.world.Bondage.slaveholding(t) ? msg("keeps_no_slaves", t.name) : null;
            case BONDED_SALE -> {                                 // the terms travel in subject/give/message (see Op)
                Object terms = dev.octocraft.world.BondedTrade.saleTerms(subject, give, goodsSpec);
                if (terms instanceof String err) yield Component.literal(err + ".");
                sale[0] = (Offer.Sale) terms;
                String why = dev.octocraft.world.BondedTrade.saleRefusal(p.server, s, n, t, sale[0]);
                yield why == null ? null : Component.literal(why + ".");
            }
        };
        if (bad != null) return bad;
        if (kind == Kind.BONDED_SALE) message = "";                // it held the goods asked
        if (kind == Kind.CALL_TO_ARMS) giveArr = new long[0];
        long now = p.server.overworld().getGameTime();
        Offer o = new Offer(UUID.randomUUID(), kind, n.id, t.id, giveArr, takeArr,
                kind == Kind.CALL_TO_ARMS || kind == Kind.PEACE ? subject : null, message, kind.hasDuration() ? duration : 0, now + replyHours * HOUR,
                sale[0]);
        s.offers.add(o);
        OctoNetwork.feedback(p, msg("offer_sent", kind.title(), t.name));
        notifyOffer(p.server, s, o);
        answer(p.server, s, o, t);
        return null;
    }

    @Nullable
    private static Component canBeSubject(WorldSnapshot s, UUID subject, UUID overlord) {
        if (s.overlordOf(subject) != null || s.hasSubjects(subject)) return msg("subject_invalid");
        if (s.overlordOf(overlord) != null) return msg("subject_invalid");
        return null;
    }

    private static final String VILLAGE_LAND = "That is the ground round their village: a village has to be taken by force. Mark land further out.";

    /** the chunks of `list` that `nation` owns (a native people: its homeland too) */
    private static long[] owned(WorldSnapshot s, UUID nation, List<Long> list) {
        return list.stream().limit(TerritoryService.MAX_BATCH).filter(c -> nation.equals(s.ownerId(c)))
                .distinct().mapToLong(Long::longValue).toArray();
    }

    /** chat line to the receiving nation's members with clickable [Accept] [Decline] */
    private static void notifyOffer(MinecraftServer server, WorldSnapshot s, Offer o) {
        Nation from = s.nations.get(o.from()), to = s.nations.get(o.to());
        if (from == null || to == null) return;
        MutableComponent line = Component.translatable("msg.octocraft.offer_received", from.name, o.kind().title())
                .withStyle(ChatFormatting.GOLD);
        if (o.take().length + o.give().length > 0) {
            line.append(Component.translatable("msg.octocraft.offer_land", o.give().length, o.take().length).withStyle(ChatFormatting.GRAY));
        }
        if (o.kind() == Kind.PEACE && o.subject() != null) {
            line.append(Component.translatable("ui.octocraft.diplo.peace_subject_term").withStyle(ChatFormatting.GRAY));
        }
        if (o.sale() != null) line.append(Component.literal(": " + o.sale().describe()).withStyle(ChatFormatting.GRAY));
        if (o.kind().hasDuration()) {
            line.append(Component.translatable(o.duration() == 0 ? "ui.octocraft.diplo.term_forever" : "ui.octocraft.diplo.term_days",
                    o.duration()).withStyle(ChatFormatting.GRAY));
        }
        line.append(Component.translatable("msg.octocraft.offer_deadline",
                String.format("%.1f", Math.max(0, o.expires() - server.overworld().getGameTime()) / (double) HOUR)).withStyle(ChatFormatting.GRAY));
        if (!o.message().isEmpty()) line.append(Component.literal("\n  \"" + o.message() + "\"").withStyle(ChatFormatting.WHITE));
        if (o.kind() != Kind.MESSAGE) {
            line.append("\n  ").append(button("accept", ChatFormatting.GREEN, o)).append("  ").append(button("decline", ChatFormatting.RED, o));
        }
        for (ServerPlayer pl : server.getPlayerList().getPlayers()) if (to.members.contains(pl.getUUID())) pl.sendSystemMessage(line);
    }

    private static Component button(String what, ChatFormatting colour, Offer o) {
        return Component.translatable("ui.octocraft.offer." + what).withStyle(Style.EMPTY.withColor(colour).withBold(true)
                .withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/octocraft offer " + what + " " + o.id())));
    }

    @Nullable
    public static Component accept(MinecraftServer server, WorldSnapshot s, Nation n, @Nullable Offer o) {
        if (o == null) return msg("offer_gone");
        if (!o.to().equals(n.id)) return null;
        Nation from = s.nations.get(o.from());
        s.offers.remove(o);
        if (from == null) return msg("offer_gone");
        long now = server.overworld().getGameTime();
        switch (o.kind()) {
            case EMBASSY -> add(s, AgreementType.EMBASSY, from.id, n.id, now, -1);
            case ALLIANCE -> {
                if (s.relation(from.id, n.id) != Relation.NEUTRAL) return msg("not_neutral");
                s.setRelation(from.id, n.id, Relation.ALLIANCE);
                add(s, AgreementType.ALLIANCE, from.id, n.id, now, until(now, o.duration()));
            }
            case REQUEST_ACCESS -> add(s, AgreementType.MILITARY_ACCESS, n.id, from.id, now, until(now, o.duration()));
            case NON_AGGRESSION -> add(s, AgreementType.NON_AGGRESSION, from.id, n.id, now, until(now, o.duration()));
            case DEFENSIVE_PACT -> add(s, AgreementType.DEFENSIVE_PACT, from.id, n.id, now, until(now, o.duration()));
            case TRADE_AGREEMENT -> {
                s.agreements.removeIf(g -> g.type() == AgreementType.EMBARGO && g.between(from.id, n.id));
                add(s, AgreementType.TRADE_AGREEMENT, from.id, n.id, now, until(now, o.duration()));
            }
            case CALL_TO_ARMS -> {
                Nation enemy = o.subject() == null ? null : s.nations.get(o.subject());
                if (enemy == null) return msg("offer_gone");
                Component why = declareWar(server, s, n, enemy, false);
                if (why != null) return why;
            }
            case LAND_EXCHANGE, ULTIMATUM -> {
                for (long c : o.give()) if (!from.id.equals(s.claims.get(c))) return msg("land_changed");
                for (long c : o.take()) if (!n.id.equals(s.ownerId(c))) return msg("land_changed");
                for (long c : o.give()) s.claims.put(c, n.id);
                for (long c : o.take()) s.claims.put(c, from.id);
            }
            case VASSALISE, SUBMIT -> {
                UUID overlord = o.kind() == Kind.VASSALISE ? from.id : n.id, subject = o.kind() == Kind.VASSALISE ? n.id : from.id;
                Component bad = canBeSubject(s, subject, overlord);
                if (bad != null) return bad;
                add(s, AgreementType.SUBJECT, overlord, subject, now, -1);
                s.setRelation(overlord, subject, Relation.ALLIANCE);
            }
            case PEACE -> {
                if (s.relation(from.id, n.id) != Relation.WAR) return msg("not_at_war");
                boolean vassal = o.subject() != null;              // "become our subject": the proposer is the overlord
                if (vassal) {
                    Component bad = canBeSubject(s, n.id, from.id);
                    if (bad != null) return bad;
                }
                for (long c : o.give()) if (!from.id.equals(s.claims.get(c))) return msg("land_changed");
                for (long c : o.take()) if (!n.id.equals(s.ownerId(c))) return msg("land_changed");
                for (long c : o.give()) s.claims.put(c, n.id);
                for (long c : o.take()) s.claims.put(c, from.id);
                dev.octocraft.world.Occupation.ceded(server, s, from, n, o.give());
                dev.octocraft.world.Occupation.ceded(server, s, n, from, o.take());
                s.setRelation(from.id, n.id, Relation.NEUTRAL);
                if (vassal) {                                     // allied as overlord and subject; no truce needed
                    add(s, AgreementType.SUBJECT, from.id, n.id, now, -1);
                    s.setRelation(from.id, n.id, Relation.ALLIANCE);
                } else if (o.duration() > 0) add(s, AgreementType.NON_AGGRESSION, from.id, n.id, now, until(now, o.duration()));   // the truce
                broadcast(server, msg("peace_signed", from.name, n.name, o.give().length, o.take().length,
                        o.duration() > 0 && !vassal ? o.duration() : 0));
                if (vassal) broadcast(server, msg("peace_subject", n.name, from.name));
                return null;
            }
            case MESSAGE -> { return null; }
            case EMANCIPATION -> {                        // the abolitionist's peace: slavery ends for good, then a truce
                if (s.relation(from.id, n.id) != Relation.WAR) return msg("not_at_war");
                String labour = dev.octocraft.world.law.Laws.LABOUR.id;
                n.pending.remove(labour);
                n.laws.put(labour, "free_labour");
                n.laws.put(dev.octocraft.world.law.LawService.ABOLISHED, "yes");
                dev.octocraft.world.Bondage.free(server, n);
                s.setRelation(from.id, n.id, Relation.NEUTRAL);
                if (o.duration() > 0) add(s, AgreementType.NON_AGGRESSION, from.id, n.id, now, until(now, o.duration()));
                broadcast(server, msg("emancipation_signed", n.name, from.name));
                return null;
            }
            case BONDED_SALE -> {                         // the buyer accepts: paid now, the people leave (world/BondedTrade)
                return dev.octocraft.world.BondedTrade.acceptSale(server, s, from, n, o.sale());
            }
        }
        broadcast(server, msg("offer_accepted", n.name, o.kind().title(), from.name));
        return null;
    }

    @Nullable
    public static Component decline(MinecraftServer server, WorldSnapshot s, Nation n, @Nullable Offer o) {
        if (o == null || !o.to().equals(n.id)) return o == null ? msg("offer_gone") : null;
        s.offers.remove(o);
        Nation from = s.nations.get(o.from());
        if (from == null) return null;
        if (o.kind() == Kind.ULTIMATUM) {
            broadcast(server, msg("ultimatum_rejected", n.name, from.name));
            declareWar(server, s, from, n, false);
        } else if (o.kind() != Kind.MESSAGE) {
            for (ServerPlayer pl : server.getPlayerList().getPlayers()) {
                if (from.members.contains(pl.getUUID())) OctoNetwork.feedback(pl, msg("offer_declined", n.name, o.kind().title()));
            }
        }
        return null;
    }

    @Nullable
    private static Component cancel(WorldSnapshot s, Nation n, @Nullable Offer o) {
        if (o != null && o.from().equals(n.id)) s.offers.remove(o);
        return null;
    }

    // ---- agreements ---------------------------------------------------------------------------------
    private static long until(long now, int days) {
        return days <= 0 ? -1 : now + days * LawService.DAY;
    }

    /** an agreement made outside an offer (a state established by its founder: world.StateAi) */
    public static void bind(WorldSnapshot s, AgreementType type, UUID a, UUID b, long now) { add(s, type, a, b, now, -1); }

    /** an AI-led state's own offer, answered at once where the other side is the game's (native peoples) */
    public static void offer(MinecraftServer server, WorldSnapshot s, Nation from, Nation to, Kind kind, int days) {
        for (Offer o : s.offers) if (o.kind() == kind && o.from().equals(from.id) && o.to().equals(to.id)) return;
        Offer o = new Offer(UUID.randomUUID(), kind, from.id, to.id, new long[0], new long[0], null, "", days,
                server.overworld().getGameTime() + 48 * HOUR);
        s.offers.add(o);
        notifyOffer(server, s, o);
        answer(server, s, o, to);
    }

    private static void answer(MinecraftServer server, WorldSnapshot s, Offer o, Nation to) {
        if (dev.octocraft.world.Tribes.isTribe(to)) NativeDiplomacy.answer(server, s, o);             // native peoples answer at once (Q2)
        else if (to.charter != null) dev.octocraft.world.StateAi.answer(server, s, o);                // so does an AI-led state's governor
    }

    private static void add(WorldSnapshot s, AgreementType type, UUID a, UUID b, long now, long expires) {
        if (s.agreement(type, a, b) == null) s.agreements.add(new Agreement(UUID.randomUUID(), type, a, b, now, expires));
    }

    @Nullable
    private static Component unilateral(MinecraftServer server, WorldSnapshot s, Nation n, @Nullable Nation t, AgreementType type, int days) {
        if (t == null || t.id.equals(n.id)) return null;
        if (s.agreement(type, n.id, t.id) != null) return msg("already_agreed");
        if (type == AgreementType.MILITARY_ACCESS && !s.hasEmbassy(n.id, t.id)) return msg("needs_embassy", t.name);
        if (type == AgreementType.GUARANTEE && s.relation(n.id, t.id) == Relation.WAR) return msg("at_war");
        if (type == AgreementType.EMBARGO) s.agreements.removeIf(g -> g.type() == AgreementType.TRADE_AGREEMENT && g.between(n.id, t.id));
        long now = server.overworld().getGameTime();
        add(s, type, n.id, t.id, now, until(now, days));
        broadcast(server, msg("unilateral." + type.name().toLowerCase(), n.name, t.name));
        return null;
    }

    @Nullable
    private static Component end(MinecraftServer server, WorldSnapshot s, Nation n, UUID agreementId, int noticeDays) {
        Agreement g = null;
        for (Agreement x : s.agreements) if (x.id().equals(agreementId)) g = x;
        if (g == null || !g.involves(n.id)) return null;
        boolean giverOnly = g.type() == AgreementType.GUARANTEE || g.type() == AgreementType.EMBARGO || g.type() == AgreementType.SUBJECT;
        if (giverOnly && !g.a().equals(n.id)) {
            return g.type() == AgreementType.SUBJECT ? msg("use_independence") : msg("not_yours");
        }
        Nation other = s.nations.get(g.other(n.id));
        if (g.type() == AgreementType.ALLIANCE && other != null) {
            Faction f = s.factionOf(n.id);
            if (f != null && f.members.contains(other.id)) return Component.translatable("msg.octocraft.faction_mate", f.name);
        }
        long now = server.overworld().getGameTime();
        if (noticeDays > 0) {
            // a notice period: the agreement keeps binding both sides until it runs out
            long ends = now + noticeDays * LawService.DAY;
            if (g.expires() >= 0 && g.expires() <= ends) return msg("already_ending");
            s.agreements.set(s.agreements.indexOf(g), g.withExpires(ends));
            broadcast(server, msg("notice", n.name, g.type().title(), other == null ? "?" : other.name, noticeDays));
            return null;
        }
        s.agreements.remove(g);
        TributeService.ended(s, g);
        if (g.type() == AgreementType.ALLIANCE) s.setRelation(g.a(), g.b(), Relation.NEUTRAL);
        broadcast(server, msg("ended." + g.type().name().toLowerCase(), n.name, other == null ? "?" : other.name));
        return null;
    }

    /** a subject breaks free of its overlord: war with it (public for the devtests) */
    @Nullable
    public static Component independence(MinecraftServer server, WorldSnapshot s, Nation n) {
        UUID lord = s.overlordOf(n.id);
        Nation overlord = lord == null ? null : s.nations.get(lord);
        if (overlord == null || dev.octocraft.world.StateAi.led(n)) return null;      // an AI-led state never breaks away
        for (Agreement g : new ArrayList<>(s.agreements))
            if (g.type() == AgreementType.SUBJECT && g.b().equals(n.id)) { s.agreements.remove(g); TributeService.ended(s, g); }
        broadcast(server, msg("independence", n.name, overlord.name));
        return declareWar(server, s, n, overlord, true);
    }

    // ---- war ----------------------------------------------------------------------------------------
    /**
     * Declares war if the rules allow it and brings in everyone bound to either side. Returns why not, or null.
     * Subjects can't declare war except on their overlord via independence (`independence`).
     */
    @Nullable
    public static Component declareWar(MinecraftServer server, WorldSnapshot s, Nation attacker, Nation defender, boolean independence) {
        if (attacker.id.equals(defender.id)) return null;
        if (s.relation(attacker.id, defender.id) == Relation.WAR) return msg("at_war");
        // native peoples make war on each other at most: never on a nation that isn't native, unless it declares war on them
        if (!mayAttack(attacker, defender)) return Component.literal("The " + attacker.name + " only make war on other native peoples");
        // (an AI-led state chartered for conquest fights its own wars with native peoples)
        boolean frontier = attacker.charter != null && attacker.charter.natives == dev.octocraft.world.Charter.Natives.CONQUEST && dev.octocraft.world.Tribes.isTribe(defender);
        if (!independence && !frontier && s.overlordOf(attacker.id) != null) return msg("subjects_cant_war");
        // a war on slavery: a nation that has abolished it may strike one that keeps slaves, pact or no pact
        // (a nation that has bought or sold people counts as slaveholding: Bondage#slaveholding)
        boolean crusade = !independence && dev.octocraft.world.Bondage.abolitionist(attacker) && dev.octocraft.world.Bondage.slaveholding(defender);
        // and a nation that has ordered a massacre is an outcast: no pact protects it (world.Occupation)
        if (!crusade && !dev.octocraft.world.Occupation.outcast(defender) && s.agreement(AgreementType.NON_AGGRESSION, attacker.id, defender.id) != null) return msg("nap_blocks");
        if (!independence && s.safe.contains(defender.id)) return msg("under_truce", defender.name);
        Faction f = s.factionOf(attacker.id);
        if (f != null && f.members.contains(defender.id)) return Component.translatable("msg.octocraft.faction_mate", f.name);
        startWar(s, attacker, defender);
        nativeWar(server, attacker, defender);
        broadcast(server, crusade ? msg("war_on_slavery", attacker.name, defender.name)
                : Component.translatable("msg.octocraft.war_declared", attacker.name, defender.name));

        // who is pulled in: guarantors, pact partners, faction mates, overlord and subjects of the defender;
        // subjects of the attacker
        Set<UUID> defenders = new LinkedHashSet<>(), attackers = new LinkedHashSet<>();
        for (Agreement g : s.agreements) {
            if (g.type() == AgreementType.GUARANTEE && g.b().equals(defender.id)) defenders.add(g.a());
            if (g.type() == AgreementType.DEFENSIVE_PACT && g.involves(defender.id)) defenders.add(g.other(defender.id));
            if (g.type() == AgreementType.SUBJECT && g.involves(defender.id)) defenders.add(g.other(defender.id));
            if (g.type() == AgreementType.SUBJECT && g.a().equals(attacker.id)) attackers.add(g.b());
        }
        Faction df = s.factionOf(defender.id);
        if (df != null) defenders.addAll(df.members);
        if (crusade)                                    // no nation that has abolished slavery fights to keep it (subjects are bound)
            defenders.removeIf(id -> {
                Nation j = s.nations.get(id);
                boolean out = dev.octocraft.world.Bondage.abolitionist(j) && !defender.id.equals(s.overlordOf(id)) && !id.equals(s.overlordOf(defender.id));
                if (out) broadcast(server, msg("wont_defend_slavery", j.name, defender.name));
                return out;
            });
        join(server, s, defenders, attacker, defender);
        join(server, s, attackers, defender, attacker);
        return null;
    }

    /** a native people may only begin or join a war against another native people */
    private static boolean mayAttack(Nation a, Nation b) {
        return !dev.octocraft.world.Tribes.isTribe(a) || dev.octocraft.world.Tribes.isTribe(b);
    }

    private static void join(MinecraftServer server, WorldSnapshot s, Set<UUID> joiners, Nation enemy, Nation side) {
        for (UUID id : new ArrayList<>(joiners)) {
            Nation j = s.nations.get(id);
            if (j == null || j.id.equals(enemy.id) || j.id.equals(side.id) || s.relation(j.id, enemy.id) == Relation.WAR) continue;
            if (!mayAttack(j, enemy)) continue;                  // (nor are they drawn into one)
            Faction jf = s.factionOf(j.id);
            boolean bound = s.relation(j.id, enemy.id) == Relation.ALLIANCE
                    || s.agreement(AgreementType.NON_AGGRESSION, j.id, enemy.id) != null
                    || s.agreement(AgreementType.DEFENSIVE_PACT, j.id, enemy.id) != null
                    || (jf != null && jf.members.contains(enemy.id));
            if (bound) {
                broadcast(server, msg("torn", j.name, side.name, enemy.name));
                continue;
            }
            startWar(s, j, enemy);
            nativeWar(server, j, enemy);
            broadcast(server, msg("joins_war", j.name, side.name, enemy.name));
        }
    }

    /** a war with a native people: they remember when it began (NativeDiplomacy) */
    private static void nativeWar(MinecraftServer server, Nation a, Nation b) {
        if (dev.octocraft.world.Tribes.isTribe(a) && !dev.octocraft.world.Tribes.isTribe(b)) NativeDiplomacy.warBegun(server, a.id, b.id);
        else if (dev.octocraft.world.Tribes.isTribe(b) && !dev.octocraft.world.Tribes.isTribe(a)) NativeDiplomacy.warBegun(server, b.id, a.id);
    }

    /** set war and drop everything peaceful between the two (embassies stay open) */
    private static void startWar(WorldSnapshot s, Nation a, Nation b) {
        s.setRelation(a.id, b.id, Relation.WAR);
        a.allianceOffers.remove(b.id);
        b.allianceOffers.remove(a.id);
        s.agreements.removeIf(g -> g.between(a.id, b.id) && g.type() != AgreementType.EMBASSY && g.type() != AgreementType.EMBARGO);
        s.offers.removeIf(o -> (o.from().equals(a.id) && o.to().equals(b.id)) || (o.from().equals(b.id) && o.to().equals(a.id)));
    }

    // ---- daily tick ---------------------------------------------------------------------------------
    /** expires pacts and offers; returns true if anything changed */
    public static boolean tick(MinecraftServer server, WorldSnapshot s) {
        long now = server.overworld().getGameTime();
        boolean changed = false;
        for (Agreement g : new ArrayList<>(s.agreements)) {
            if (g.expires() >= 0 && g.expires() <= now) {
                s.agreements.remove(g);
                TributeService.ended(s, g);
                if (g.type() == AgreementType.ALLIANCE && s.relation(g.a(), g.b()) == Relation.ALLIANCE) {
                    Faction fa = s.factionOf(g.a());
                    if (fa == null || !fa.members.contains(g.b())) s.setRelation(g.a(), g.b(), Relation.NEUTRAL);
                }
                Nation a = s.nations.get(g.a()), b = s.nations.get(g.b());
                if (a != null && b != null) broadcast(server, msg("expired." + g.type().name().toLowerCase(), a.name, b.name));
                changed = true;
            }
        }
        for (Offer o : new ArrayList<>(s.offers)) {
            if (o.expires() > now) continue;
            s.offers.remove(o);
            changed = true;
            Nation from = s.nations.get(o.from()), to = s.nations.get(o.to());
            if (o.kind() == Kind.ULTIMATUM && from != null && to != null) {
                broadcast(server, msg("ultimatum_ignored", to.name, from.name));
                declareWar(server, s, from, to, false);
            }
        }
        changed |= dev.octocraft.world.FactionService.tick(server, s, now);
        changed |= TributeService.tick(server, s);
        return changed;
    }

    // ---- helpers ------------------------------------------------------------------------------------
    private static Component msg(String key, Object... args) {
        return Component.translatable("msg.octocraft.diplo." + key, args);
    }

    private static void reply(ServerPlayer p, String key) {
        OctoNetwork.feedback(p, Component.translatable("msg.octocraft." + key));
    }

    public static void broadcast(MinecraftServer server, Component c) {
        for (ServerPlayer o : server.getPlayerList().getPlayers()) {
            OctoNetwork.feedback(o, c);       // map HUD
            o.sendSystemMessage(c);           // and chat, so it's seen outside the map
        }
    }

    @Nullable
    private static UUID uuid(String s) {
        if (s == null || s.isEmpty()) return null;
        try {
            return UUID.fromString(s);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }
}
