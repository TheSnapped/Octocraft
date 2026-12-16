package dev.octocraft.client;

import dev.octocraft.network.OctoNetwork;
import dev.octocraft.world.Culture;
import dev.octocraft.world.Faction;
import dev.octocraft.world.Nation;
import dev.octocraft.world.Relation;
import dev.octocraft.world.TownRecord;
import dev.octocraft.world.WorldSnapshot;
import dev.octocraft.world.diplo.Agreement;
import dev.octocraft.world.diplo.AgreementType;
import dev.octocraft.world.diplo.DiplomacyService;
import dev.octocraft.world.diplo.DiplomacyService.Op;
import dev.octocraft.world.diplo.Offer;
import dev.octocraft.world.diplo.Offer.Kind;
import dev.octocraft.world.law.LawService;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

/** Diplomacy with other player nations: agreements, proposals, and an inbox of offers. */
public class DiplomacyScreen extends Screen implements StrategicUi {
    private static final int LIST_W = 120;
    private int W = 480;                     // narrower on a small window, see init()
    private int H = 300;                     // grows with the window, see init()
    private static final int GOLD = Theme.BRASS, TEXT = Theme.PAPER, DIM = Theme.DIM;

    private final Screen parent;
    @Nullable private static UUID target;
    private static boolean inbox;
    /** the enemy a call to arms is against */
    @Nullable private static UUID callAgainst;
    /** the nation list: players (default), native peoples, all, at war, allies, embassies; sorted and searched */
    final dev.octocraft.client.ui.FilterSortBar<Nation> bar = new dev.octocraft.client.ui.FilterSortBar<Nation>("diplo.nations", this::rebuild)
            .filter("Nations", n -> !native_(n), "Nations led by players, and the states they have set up")
            .filter("AI-led states", n -> n.charter != null, "States set up by players and run by a governor")
            .filter("Native peoples", DiplomacyScreen::native_, "Peoples the game runs")
            .filter("All nations", n -> true)
            .filter("At war with us", n -> relationTo(n) == Relation.WAR)
            .filter("Allies", n -> relationTo(n) == Relation.ALLIANCE)
            .filter("With an embassy", n -> {
                Nation me = ClientState.myNation();
                return me != null && ClientState.snapshot.hasEmbassy(me.id, n.id);
            }, "Nations we have an embassy with: we see their government and political power")
            .sort("Name", java.util.Comparator.comparing((Nation n) -> n.name, String.CASE_INSENSITIVE_ORDER))
            .sort("At war first", java.util.Comparator.comparing((Nation n) -> relationTo(n) != Relation.WAR)
                    .thenComparing(n -> n.name, String.CASE_INSENSITIVE_ORDER))
            .sort("Largest territory", java.util.Comparator.comparingInt((Nation n) -> -ClientState.claimCount(n.id)))
            .search(n -> n.name);
    /** the nation buttons of the list, for the right-click menu */
    private final java.util.Map<net.minecraft.client.gui.components.AbstractWidget, Nation> nationRows = new java.util.HashMap<>();
    /** proposer's terms, kept between visits: agreement length in days (0 = indefinite), reply time in hours */
    private static int durationDays = 0, replyHours = 48;
    /** notice period when ending an agreement (days, 0 = immediately) and the ultimatum deadline (hours) */
    private static int noticeDays = 0, ultimatumHours = 24;
    /** the peace offer's "become our subject" term (C31) */
    private static boolean peaceSubject;
    private EditBox message;
    private String draft = "";
    private int seenVersion;
    private final List<Line> lines = new ArrayList<>();     // text drawn in render()

    /** a text line; {@code fixed} lines sit outside the scrolled area (always drawn) */
    private record Line(Component text, int x, int y, int colour, boolean fixed) {
        Line(Component text, int x, int y, int colour) { this(text, x, y, colour, false); }
    }

    /** scroll offsets (pixels) of the nation list, the nation's page and the inbox, and how far each can go */
    private static int listScroll, detailScroll, inboxScroll;
    private int listMax, detailMax, inboxMax;
    /** the slider being dragged: 0 none, 1 list, 2 page, 3 inbox */
    private int dragging;
    private static final int BAR = 5, STEP = 18;
    private UUID shownTarget;

    public DiplomacyScreen(Screen parent, @Nullable UUID focus) {
        super(Component.translatable("ui.octocraft.diplomacy"));
        this.parent = parent;
        if (focus != null) {
            target = focus;
            inbox = false;
            Nation f = ClientState.snapshot.nations.get(focus);
            if (f != null && !bar.shows(f)) bar.setFilterQuietly(native_(f) ? 2 : 0);
            if (f != null && !bar.shows(f)) bar.setFilterQuietly(3);
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    private int left() { return (width - W) / 2; }
    private int top() { return (height - H) / 2; }
    private int viewTop() { return top() + 40; }
    private int viewBottom() { return top() + H - 26; }

    @Override
    protected void init() {
        H = Math.max(Math.min(260, height - 8), Math.min(380, height - 8));
        W = Theme.fit(width, 480);
        seenVersion = ClientState.version;
        lines.clear();
        int x = left(), y = top();
        Nation mine = ClientState.myNation();
        WorldSnapshot s = ClientState.snapshot;
        if (mine == null) {
            lines.add(new Line(Component.translatable("ui.octocraft.no_nation"), x + 10, y + 30, TEXT));
            back();
            return;
        }
        long incoming = s.offers.stream().filter(o -> o.to().equals(mine.id)).count();
        addRenderableWidget(dev.octocraft.client.Theme.button(tab(Component.translatable("ui.octocraft.diplo.nations"), !inbox),
                b -> { inbox = false; rebuild(); }).bounds(x + 8, y + 20, 80, 16).build());
        addRenderableWidget(dev.octocraft.client.Theme.button(tab(Component.translatable("ui.octocraft.diplo.inbox", incoming), inbox),
                b -> { inbox = true; rebuild(); }).bounds(x + 92, y + 20, 80, 16).build());
        addRenderableWidget(dev.octocraft.client.Theme.button(Component.literal("Establish a state…"), b -> minecraft.setScreen(new StateScreen(this, null)))
                .bounds(x + W - 114 - Theme.PAD, y + H - 22, 114, 16).tooltip(Tooltip.create(Component.literal(
                        "Set up a state under you that the game leads, such as an East India Company: name it, give it towns and say how it is to be run"))).build()).active = ClientState.may(dev.octocraft.world.Council.Power.DIPLOMACY);
        addRenderableWidget(dev.octocraft.client.Theme.button(Component.literal("Occupied towns" + (s.occupations.isEmpty() ? "" : " (" + s.occupations.size() + ")") + "…"), b -> minecraft.setScreen(new OccupationScreen(this)))
                .bounds(x + W - 232 - Theme.PAD, y + H - 22, 114, 16).tooltip(Tooltip.create(Component.literal(
                        "Enemy towns your troops hold and how they are treated, your own in enemy hands, and the peace dictated to a beaten nation"))).build());
        nationRows.clear();
        if (!inbox) {
            bar.layout(x + 176, y + 20, W - 184).forEach(this::addRenderableWidget);
            bar.refocus(this);
        }
        int first = children().size();
        if (inbox) initInbox(s, mine); else initNations(s, mine);
        // widgets scrolled out of the view are hidden (and so can't be clicked through the frame)
        for (int i = first; i < children().size(); i++)
            if (children().get(i) instanceof net.minecraft.client.gui.components.AbstractWidget w)
                w.visible = w.getY() >= viewTop() && w.getY() + w.getHeight() <= viewBottom();
        back();
    }

    private void back() {
        addRenderableWidget(dev.octocraft.client.Theme.button(Component.translatable("gui.back"), b -> onClose())
                .bounds(left() + Theme.PAD, top() + H - 22, 50, 16).build());
    }

    private void rebuild() {
        if (message != null) draft = message.getValue();
        rebuildWidgets();
    }

    /** a native people run by the game (world.Tribes#isTribe, checked here without loading the server class) */
    private static boolean native_(Nation n) { return n.culture != null && n.culture.startsWith("native_"); }

    private static Component tab(Component c, boolean on) {
        return on ? Component.literal("» ").append(c) : c;
    }

    // ---- nations tab --------------------------------------------------------------------------------
    private void initNations(WorldSnapshot s, Nation mine) {
        int x = left(), y = top() + 42;
        if (!java.util.Objects.equals(shownTarget, target)) detailScroll = 0;
        List<Nation> others = bar.apply(s.nations.values().stream().filter(n -> !n.id.equals(mine.id)).toList());
        if (target != null && !s.nations.containsKey(target)) target = null;
        if (target == null && !others.isEmpty()) target = others.get(0).id;
        if (others.isEmpty()) lines.add(new Line(Component.translatable("ui.octocraft.diplo.alone"), x + 10, y, DIM));
        int ly = y - listScroll;
        for (Nation n : others) {
            Component label = Component.literal(n.id.equals(target) ? "» " + n.name : n.name)
                    .withStyle(s.relation(mine.id, n.id) == Relation.WAR ? ChatFormatting.RED : ChatFormatting.WHITE);
            nationRows.put(addRenderableWidget(dev.octocraft.client.Theme.button(label, b -> { target = n.id; rebuild(); }).bounds(x + 8, ly, LIST_W - 12, 16)
                    .tooltip(net.minecraft.client.gui.components.Tooltip.create(Component.literal(n.name + ": "
                            + Component.translatable("ui.octocraft.rel." + s.relation(mine.id, n.id).name().toLowerCase()).getString()
                            + ", " + ClientState.claimCount(n.id) + " chunks. Right-click: war, peace, alliance"))).build()), n);
            ly += 18;
        }
        listMax = Math.max(0, ly + listScroll - viewBottom());
        if (listScroll > listMax) { listScroll = listMax; rebuildLater = true; }
        Nation t = target == null ? null : s.nations.get(target);
        shownTarget = target;
        if (t == null) return;

        int rx = x + LIST_W + 10, ry = y - detailScroll;
        boolean leader = ClientState.may(dev.octocraft.world.Council.Power.DIPLOMACY);
        boolean embassy = s.hasEmbassy(mine.id, t.id);
        Relation rel = s.relation(mine.id, t.id);
        lines.add(new Line(Component.literal(t.name).withStyle(st -> st.withColor(t.colour).withBold(true)), rx, ry, GOLD));
        lines.add(new Line(Component.translatable("ui.octocraft.rel." + rel.name().toLowerCase())
                .append(subjectNote(s, mine, t)), rx + Math.max(150, font.width(Component.literal(t.name).withStyle(ChatFormatting.BOLD)) + 10), ry, 0xFF000000 | MapOverlayRenderer.relationColour(s, mine, t)));
        ry += 12;
        if (dev.octocraft.world.Bondage.holdsSlaves(t) || dev.octocraft.world.Bondage.abolitionist(t)) {
            boolean slaver = dev.octocraft.world.Bondage.holdsSlaves(t);
            lines.add(new Line(Component.translatable(slaver ? "ui.octocraft.diplo.keeps_slaves" : "ui.octocraft.diplo.abolitionist"),
                    rx, ry, slaver ? 0xFFC8553D : 0xFF9FBF6A));
            ry += 12;
        }
        // the trade in people (world/BondedTrade): what this nation has bought and sold, or that it trades in no one
        Component trade = null;
        if (native_(t)) {
            if (dev.octocraft.world.Tribes.sellsCaptives(t.id, true)) trade = Component.translatable("ui.octocraft.diplo.trade_people_sells");
        } else if (dev.octocraft.world.Bondage.abolitionist(t)) trade = Component.translatable("ui.octocraft.diplo.trade_people_none");
        else if (dev.octocraft.world.Bondage.slaveholding(t))
            trade = Component.translatable("ui.octocraft.diplo.trade_people", t.peopleBought, t.peopleSold);
        if (trade != null) {
            lines.add(new Line(trade, rx, ry, dev.octocraft.world.Bondage.abolitionist(t) ? 0xFF9FBF6A : 0xFFC8553D));
            ry += 12;
        }
        Faction tf = s.factionOf(t.id);
        ry = wrapped(Component.translatable("ui.octocraft.diplo.info", native_(t) ? Component.literal("Native") : Culture.byId(t.culture).title(),
                tf == null ? Component.translatable("ui.octocraft.no_faction") : Component.literal(tf.name)), rx, ry, DIM, 11);
        if (!t.landmarks.isEmpty())                                     // its national landmark (world/Landmarks)
            ry = wrapped(Component.literal("Landmark: " + dev.octocraft.world.Landmarks.describe(t, dev.octocraft.town.BuildingTypes.client())),
                    rx, ry, GOLD, 11);
        // embassy: see their government and political power
        ry = wrapped(embassy
                ? Component.translatable("ui.octocraft.diplo.embassy_info",
                        Component.translatable("law.octocraft." + LawService.governmentId(ClientState.snapshot, t)), (int) t.politicalPower,
                        Math.round(LawService.stability(s, t) * 100), Math.round(LawService.warSupport(s, t) * 100))
                : Component.translatable("ui.octocraft.diplo.no_embassy"), rx, ry, embassy ? TEXT : DIM, 14);

        // agreements between us
        lines.add(new Line(Component.translatable("ui.octocraft.diplo.agreements"), rx, ry, GOLD));
        ry += 11;
        boolean any = false;
        for (Agreement g : s.agreements) {
            if (!g.between(mine.id, t.id)) continue;
            any = true;
            Nation a = s.nations.get(g.a()), b = s.nations.get(g.b());
            Component txt = Component.translatable("agreement.octocraft." + g.type().name().toLowerCase() + ".desc",
                    a == null ? "?" : a.name, b == null ? "?" : b.name);
            if (g.expires() >= 0) {
                txt = txt.copy().append(Component.translatable("ui.octocraft.diplo.days_left",
                        String.format("%.1f", Math.max(0, (g.expires() - s.gameTime) / (double) LawService.DAY))));
            }
            Component endLabel = endLabel(g, mine);
            int textEnd = wrappedTo(txt, rx, ry + 4, TEXT, left() + W - (endLabel != null && leader ? 92 : 12)) + 1;
            if (endLabel != null && leader) {
                Button end = addRenderableWidget(dev.octocraft.client.Theme.button(endLabel, btn -> PacketDistributor.sendToServer(new OctoNetwork.DiploRequest(
                                Op.END_AGREEMENT.ordinal(), g.id().toString(), "", "", List.of(), List.of(), "", noticeDays, 0)))
                        .bounds(x + W - 86, ry, 70, 14).build());
                end.setTooltip(Tooltip.create(Component.translatable("ui.octocraft.diplo.end_hint")));
            }
            ry = Math.max(ry + 15, textEnd);
        }
        if (!any) {
            lines.add(new Line(Component.translatable("ui.octocraft.diplo.none"), rx, ry, DIM));
            ry += 12;
        }
        ry += 4;
        if (s.safe.contains(t.id)) ry = wrapped(Component.literal("Under truce: nobody who leads it is online. It can't attack or be attacked."), rx, ry, GOLD, 11);
        if (t.charter != null) {                                       // an AI-led state (world.StateAi): its charter and governor
            boolean ours = mine.id.equals(s.overlordOf(t.id));
            ry = wrapped(Component.literal("Led by its governor, " + t.charter.governor + (ours ? ". Loyalty " + (int) t.charter.loyalty + " of 100." : ".")), rx, ry, GOLD, 11);
            addRenderableWidget(dev.octocraft.client.Theme.button(Component.literal("Charter and governor…"), b -> minecraft.setScreen(new StateScreen(this, t)))
                    .bounds(rx, ry, 130, 16).tooltip(Tooltip.create(Component.literal("How it is run, what its governor is doing, its loyalty, gifts"))).build());
            ry += 20;
        }
        ry = tributeSection(s, mine, t, rx, ry, leader);
        if (native_(t)) ry = nativeSection(s, mine, t, rx, ry, leader);
        else ry = saleSection(mine, t, rx, ry, leader);

        // terms the proposer sets
        int sw = (W - LIST_W - 26) / 2;
        addRenderableWidget(new TermSlider(rx, ry, sw, 16, 0, DiplomacyService.MAX_DURATION_DAYS, durationDays,
                v -> v == 0 ? Component.translatable("ui.octocraft.diplo.duration_forever")
                        : Component.translatable("ui.octocraft.diplo.duration", v), v -> durationDays = v))
                .setTooltip(Tooltip.create(Component.translatable("ui.octocraft.diplo.duration.desc")));
        addRenderableWidget(new TermSlider(rx + sw + 4, ry, sw, 16, DiplomacyService.MIN_REPLY_HOURS, DiplomacyService.MAX_REPLY_HOURS, replyHours,
                v -> Component.translatable("ui.octocraft.diplo.reply", v < 24 ? v + "h" : String.format("%.1f d", v / 24.0)),
                v -> replyHours = v))
                .setTooltip(Tooltip.create(Component.translatable("ui.octocraft.diplo.reply.desc")));
        ry += 18;
        addRenderableWidget(new TermSlider(rx, ry, sw, 16, 0, DiplomacyService.MAX_NOTICE_DAYS, noticeDays,
                v -> v == 0 ? Component.translatable("ui.octocraft.diplo.notice_none")
                        : Component.translatable("ui.octocraft.diplo.notice", v), v -> noticeDays = v))
                .setTooltip(Tooltip.create(Component.translatable("ui.octocraft.diplo.notice.desc")));
        addRenderableWidget(new TermSlider(rx + sw + 4, ry, sw, 16, DiplomacyService.MIN_REPLY_HOURS, DiplomacyService.MAX_REPLY_HOURS, ultimatumHours,
                v -> Component.translatable("ui.octocraft.diplo.ultimatum_deadline", v < 24 ? v + "h" : String.format("%.1f d", v / 24.0)),
                v -> ultimatumHours = v))
                .setTooltip(Tooltip.create(Component.translatable("ui.octocraft.diplo.ultimatum_deadline.desc")));
        ry += 20;

        // proposals (two columns)
        lines.add(new Line(Component.translatable(leader ? "ui.octocraft.diplo.propose" : "ui.octocraft.diplo.leader_only"), rx, ry, GOLD));
        ry += 11;
        List<net.minecraft.client.gui.components.AbstractWidget> buttons = new ArrayList<>();
        if (!embassy) buttons.add(offer(Kind.EMBASSY, t, null));
        if (rel == Relation.NEUTRAL) buttons.add(offer(Kind.ALLIANCE, t, null));
        if (s.agreement(AgreementType.MILITARY_ACCESS, t.id, mine.id) == null) buttons.add(offer(Kind.REQUEST_ACCESS, t, null));
        if (s.agreement(AgreementType.MILITARY_ACCESS, mine.id, t.id) == null) buttons.add(act(Op.GRANT_ACCESS, t, "grant_access", true));
        if (rel != Relation.WAR) {
            if (s.agreement(AgreementType.NON_AGGRESSION, mine.id, t.id) == null) buttons.add(offer(Kind.NON_AGGRESSION, t, null));
            if (s.agreement(AgreementType.DEFENSIVE_PACT, mine.id, t.id) == null) buttons.add(offer(Kind.DEFENSIVE_PACT, t, null));
            if (s.agreement(AgreementType.TRADE_AGREEMENT, mine.id, t.id) == null) buttons.add(offer(Kind.TRADE_AGREEMENT, t, null));
            if (s.agreement(AgreementType.GUARANTEE, mine.id, t.id) == null) buttons.add(act(Op.GUARANTEE, t, "guarantee", false));
        }
        if (s.agreement(AgreementType.EMBARGO, mine.id, t.id) == null) buttons.add(act(Op.EMBARGO, t, "embargo", false));
        List<Nation> enemies = s.nations.values().stream()
                .filter(e -> s.relation(mine.id, e.id) == Relation.WAR && s.relation(t.id, e.id) != Relation.WAR && !e.id.equals(t.id)).toList();
        if (!enemies.isEmpty() && (rel == Relation.ALLIANCE || s.agreement(AgreementType.DEFENSIVE_PACT, mine.id, t.id) != null)) {
            Nation enemy = enemies.stream().filter(e -> e.id.equals(callAgainst)).findFirst().orElse(enemies.get(0));
            Button b = offer(Kind.CALL_TO_ARMS, t, enemy.id);
            b.setMessage(Component.translatable("ui.octocraft.diplo.call_to_arms", enemy.name));
            buttons.add(b);
            if (enemies.size() > 1) {
                var against = new dev.octocraft.client.ui.Dropdown<>(0, 0, 10, 16, "Against",
                        enemies.stream().map(e -> new dev.octocraft.client.ui.Choice<>(e.id, e.name)).toList(), enemy.id,
                        id -> { callAgainst = id; rebuild(); });
                against.setTooltip(Tooltip.create(Component.literal("The enemy the call to arms is against")));
                buttons.add(against);
            }
        }
        int give = 0, take = 0;
        for (long c : StrategicMapScreen.marked) {
            UUID o = s.ownerId(c);
            if (mine.id.equals(o)) give++;
            else if (t.id.equals(o)) take++;
        }
        Button ex = offer(Kind.LAND_EXCHANGE, t, null);
        ex.setMessage(Component.translatable("ui.octocraft.diplo.land_exchange", give, take));
        if (give + take == 0) ex.active = false;
        buttons.add(ex);
        if (mine.id.equals(s.overlordOf(t.id))) {               // my subject: my marked land handed over outright
            List<Long> mineMarked = StrategicMapScreen.marked.stream().filter(c -> s.ownerId(c) == null || mine.id.equals(s.claims.get(c.longValue()))).toList();
            Button grant = dev.octocraft.client.Theme.button(Component.translatable("ui.octocraft.diplo.grant_land", mineMarked.size()), btn -> {
                PacketDistributor.sendToServer(new OctoNetwork.DiploRequest(Op.GRANT_LAND.ordinal(), t.id.toString(), "", "", mineMarked, List.of(), "", 0, replyHours));
                StrategicMapScreen.marked.clear();
            }).build();
            grant.setTooltip(Tooltip.create(Component.translatable("ui.octocraft.diplo.grant_land.desc")));
            if (mineMarked.isEmpty()) grant.active = false;
            buttons.add(grant);
        }
        if (rel == Relation.WAR && native_(t)) {
            Button an = dev.octocraft.client.Theme.button(Component.literal("Annex them whole…"), btn -> minecraft.setScreen(new net.minecraft.client.gui.screens.ConfirmScreen(yes -> {
                if (yes) PacketDistributor.sendToServer(new OctoNetwork.DiploRequest(Op.ANNEX_NATIVES, t.id.toString()));
                minecraft.setScreen(this);
            }, Component.literal("Annex the " + t.name + "?"), Component.literal("All their villages become your towns and all their land yours. Their people live on there in their own ways.")))).build();
            an.setTooltip(Tooltip.create(Component.literal("All their villages and land at once. They have to be beaten first: a village of theirs taken, or half their warriors fallen")));
            buttons.add(an);
        }
        if (rel == Relation.WAR) {                  // terms: the marked land either way, a truce of the chosen length
            // the "become our subject" term (C31): only where they could be our subject
            boolean canVassal = s.overlordOf(mine.id) == null && s.overlordOf(t.id) == null && !s.hasSubjects(t.id) && !native_(t);
            if (!canVassal) peaceSubject = false;
            Button pc = offer(Kind.PEACE, t, peaceSubject ? mine.id : null);
            pc.setMessage(Component.translatable(peaceSubject ? "ui.octocraft.diplo.peace_vassal" : "ui.octocraft.diplo.peace", give, take));
            buttons.add(pc);
            Button term = dev.octocraft.client.Theme.button(Component.translatable(peaceSubject ? "ui.octocraft.diplo.peace_subject_on"
                    : "ui.octocraft.diplo.peace_subject_off"), btn -> { peaceSubject = !peaceSubject; rebuild(); }).build();
            term.setTooltip(Tooltip.create(Component.translatable(canVassal ? "ui.octocraft.diplo.peace_subject.desc" : "msg.octocraft.diplo.subject_invalid")));
            term.active = canVassal;
            buttons.add(term);
            if (dev.octocraft.world.Bondage.abolitionist(mine) && dev.octocraft.world.Bondage.slaveholding(t)) {
                Button em = offer(Kind.EMANCIPATION, t, null);
                em.setTooltip(Tooltip.create(Component.translatable("ui.octocraft.diplo.emancipation.desc")));
                buttons.add(em);
            }
        }
        if (rel != Relation.WAR) {
            Button ul = offer(Kind.ULTIMATUM, t, null);
            ul.setMessage(Component.translatable("ui.octocraft.diplo.ultimatum", take));
            if (take == 0) ul.active = false;
            buttons.add(ul);
        }
        Faction myF = s.factionOf(mine.id);
        if (myF != null && myF.leader.equals(mine.id) && tf == null && rel == Relation.ALLIANCE && !myF.invites.contains(t.id)) {
            Button inv = dev.octocraft.client.Theme.button(Component.translatable("ui.octocraft.invite_faction"), btn -> PacketDistributor.sendToServer(
                    new OctoNetwork.FactionAction(dev.octocraft.world.FactionService.Action.INVITE.ordinal(), t.id + "|" + durationDays))).build();
            inv.setTooltip(Tooltip.create(Component.translatable("ui.octocraft.diplo.invite_faction.desc")));
            buttons.add(inv);
        }
        boolean iAmSubject = s.overlordOf(mine.id) != null, theyAreSubject = s.overlordOf(t.id) != null;
        if (!iAmSubject && !theyAreSubject && !s.hasSubjects(t.id)) buttons.add(offer(Kind.VASSALISE, t, null));
        if (!iAmSubject && !theyAreSubject && !s.hasSubjects(mine.id)) buttons.add(offer(Kind.SUBMIT, t, null));
        if (t.id.equals(s.overlordOf(mine.id))) buttons.add(act(Op.DECLARE_INDEPENDENCE, mine, "independence", false));
        buttons.add(offer(Kind.MESSAGE, t, null));

        int bw = (W - LIST_W - 26) / 2;
        for (int i = 0; i < buttons.size(); i++) {
            var b = buttons.get(i);
            b.setRectangle(bw, 16, rx + (i % 2) * (bw + 4), ry + (i / 2) * 18);
            if (!leader) b.active = false;
            addRenderableWidget(b);
        }
        ry += ((buttons.size() + 1) / 2) * 18 + 4;

        message = new EditBox(font, rx, ry, W - LIST_W - 26, 16, Component.translatable("ui.octocraft.diplo.message"));
        message.setMaxLength(DiplomacyService.MESSAGE_MAX);
        message.setHint(Component.translatable("ui.octocraft.diplo.message_hint"));
        message.setValue(draft);
        addRenderableWidget(message);
        ry += 20;
        detailMax = Math.max(0, ry + detailScroll - viewBottom());
        if (detailScroll > detailMax) { detailScroll = detailMax; rebuildLater = true; }
        lines.add(new Line(Component.translatable("ui.octocraft.diplo.mark_hint"), left() + Theme.PAD + 56, top() + H - 18, DIM, true));   // right of Back
    }

    /** tribute (C30): the overlord sets it here (a share of production, or goods per day); the subject sees its term */
    private int tributeSection(WorldSnapshot s, Nation mine, Nation t, int rx, int ry, boolean leader) {
        boolean overlord = mine.id.equals(s.overlordOf(t.id)), subject = t.id.equals(s.overlordOf(mine.id));
        if (!overlord && !subject) return ry;
        Agreement g = overlord ? s.agreement(AgreementType.SUBJECT, mine.id, t.id) : s.agreement(AgreementType.SUBJECT, t.id, mine.id);
        if (g == null) return ry;
        dev.octocraft.world.diplo.Tribute tr = g.tribute();
        lines.add(new Line(Component.translatable("ui.octocraft.diplo.tribute"), rx, ry, GOLD));
        ry += 11;
        Component term = tr == null ? Component.translatable("ui.octocraft.diplo.tribute_none")
                : Component.translatable("ui.octocraft.diplo.tribute_term", tr.describe());
        ry = wrapped(term, rx, ry, TEXT, 11);
        if (tr != null) {
            ry = wrapped(Component.translatable("ui.octocraft.diplo.tribute_record", tr.lastSent, tr.lastDue, tr.shortDays, tr.shortTotal,
                    tr.paidTotal, tr.desire), rx, ry, tr.desire >= 50 ? 0xFFC8553D : DIM, 11);
            if (!tr.problem.isEmpty()) ry = wrapped(Component.literal(tr.problem), rx, ry, 0xFFC8553D, 11);
            for (var l : s.supplyLines)
                if (g.id().equals(l.tribute)) ry = wrapped(Component.translatable("ui.octocraft.diplo.tribute_line", l.status), rx, ry, DIM, 11);
        }
        if (!overlord) return ry + 4;
        int sw = (W - LIST_W - 26) / 2;
        addRenderableWidget(new TermSlider(rx, ry, sw, 16, 0, dev.octocraft.world.diplo.Tribute.MAX_SHARE, tributeShare,
                v -> v == 0 ? Component.translatable("ui.octocraft.diplo.tribute_fixed")
                        : Component.translatable("ui.octocraft.diplo.tribute_share", v), v -> tributeShare = v))
                .setTooltip(Tooltip.create(Component.translatable("ui.octocraft.diplo.tribute_share.desc")));
        tributeGoods = new EditBox(font, rx + sw + 4, ry, sw, 16, Component.translatable("ui.octocraft.diplo.tribute_goods"));
        tributeGoods.setMaxLength(DiplomacyService.MESSAGE_MAX);
        tributeGoods.setHint(Component.translatable("ui.octocraft.diplo.tribute_goods_hint"));
        tributeGoods.setValue(tributeDraft);
        tributeGoods.setResponder(v -> tributeDraft = v);
        tributeGoods.setTooltip(Tooltip.create(Component.translatable("ui.octocraft.diplo.tribute_goods.desc")));
        addRenderableWidget(tributeGoods);
        ry += 18;
        Button set = addRenderableWidget(dev.octocraft.client.Theme.button(Component.translatable("ui.octocraft.diplo.tribute_set"),
                b -> PacketDistributor.sendToServer(new OctoNetwork.DiploRequest(Op.SET_TRIBUTE.ordinal(), t.id.toString(), "", "",
                        List.of(), List.of(), tributeShare > 0 ? "" : tributeDraft, tributeShare, 0))).bounds(rx, ry, sw, 16).build());
        set.active = leader;
        Button clear = addRenderableWidget(dev.octocraft.client.Theme.button(Component.translatable("ui.octocraft.diplo.tribute_clear"),
                b -> PacketDistributor.sendToServer(new OctoNetwork.DiploRequest(Op.SET_TRIBUTE.ordinal(), t.id.toString(), "", "",
                        List.of(), List.of(), "", 0, 0))).bounds(rx + sw + 4, ry, sw, 16).build());
        clear.active = leader && tr != null;
        return ry + 22;
    }

    /** a native people (Q2): their last answer and its reason, what they'd say now, and gifts */
    private int nativeSection(WorldSnapshot s, Nation mine, Nation t, int rx, int ry, boolean leader) {
        lines.add(new Line(Component.translatable("ui.octocraft.diplo.native"), rx, ry, GOLD));
        ry += 11;
        String st = s.nativeStance.get(t.id + ">" + mine.id);
        String[] parts = st == null ? new String[] {"", ""} : st.split("\n", 2);
        if (!parts[0].isEmpty()) ry = wrapped(Component.translatable("ui.octocraft.diplo.native_answer", parts[0]), rx, ry, TEXT, 11);
        ry = wrapped(parts.length > 1 && !parts[1].isEmpty() ? Component.literal(parts[1]) : Component.translatable("ui.octocraft.diplo.native_default"),
                rx, ry, DIM, 11);
        int sw = (W - LIST_W - 26) / 2;
        int maxMoney = Math.max(10, Math.min(5000, (int) mine.treasury / 10 * 10));
        if (giftMoney > maxMoney) giftMoney = maxMoney;
        addRenderableWidget(new TermSlider(rx, ry, sw, 16, 0, maxMoney, giftMoney,
                v -> Component.translatable("ui.octocraft.diplo.gift_money", v), v -> giftMoney = v))
                .setTooltip(Tooltip.create(Component.translatable("ui.octocraft.diplo.gift.desc")));
        EditBox goods = new EditBox(font, rx + sw + 4, ry, sw, 16, Component.translatable("ui.octocraft.diplo.gift_goods"));
        goods.setMaxLength(DiplomacyService.MESSAGE_MAX);
        goods.setHint(Component.translatable("ui.octocraft.diplo.gift_goods_hint"));
        goods.setValue(giftDraft);
        goods.setResponder(v -> giftDraft = v);
        addRenderableWidget(goods);
        ry += 18;
        Button send = addRenderableWidget(dev.octocraft.client.Theme.button(Component.translatable("ui.octocraft.diplo.gift_send"),
                b -> PacketDistributor.sendToServer(new OctoNetwork.DiploRequest(Op.GIFT.ordinal(), t.id.toString(), "", "",
                        List.of(), List.of(), giftDraft, giftMoney, 0))).bounds(rx, ry, sw, 16).build());
        send.setTooltip(Tooltip.create(Component.translatable("ui.octocraft.diplo.gift.desc")));
        send.active = leader;
        ry += 22;
        if (dev.octocraft.world.Tribes.sellsCaptives(t.id, true)) ry = captiveSection(mine, t, rx, ry, leader);
        return ry;
    }

    private static int giftMoney = 100;
    private static String giftDraft = "";

    // ---- the trade in people (world/BondedTrade) ----------------------------------------------------

    /** a people that sells captives: how many, goods toward the price (the rest from the treasury), buy */
    private int captiveSection(Nation mine, Nation t, int rx, int ry, boolean leader) {
        lines.add(new Line(Component.translatable("ui.octocraft.diplo.captives"), rx, ry, GOLD));
        ry += 11;
        ry = wrapped(Component.translatable("ui.octocraft.diplo.captives.desc", dev.octocraft.world.BondedTrade.NATIVE_PRICE,
                dev.octocraft.world.BondedTrade.NATIVE_PRICE_RISE), rx, ry, DIM, 11);
        int sw = (W - LIST_W - 26) / 2;
        addRenderableWidget(new TermSlider(rx, ry, sw, 16, 1, dev.octocraft.world.BondedTrade.NATIVE_MAX, captivePeople,
                v -> Component.translatable("ui.octocraft.diplo.captives_people", v), v -> captivePeople = v));
        EditBox goods = new EditBox(font, rx + sw + 4, ry, sw, 16, Component.translatable("ui.octocraft.diplo.gift_goods"));
        goods.setMaxLength(DiplomacyService.MESSAGE_MAX);
        goods.setHint(Component.translatable("ui.octocraft.diplo.gift_goods_hint"));
        goods.setValue(captiveDraft);
        goods.setResponder(v -> captiveDraft = v);
        addRenderableWidget(goods);
        ry += 18;
        Button buy = addRenderableWidget(dev.octocraft.client.Theme.button(Component.translatable("ui.octocraft.diplo.captives_buy"),
                b -> PacketDistributor.sendToServer(new OctoNetwork.DiploRequest(Op.BUY_CAPTIVES.ordinal(), t.id.toString(), "", "",
                        List.of(), List.of(), captiveDraft, captivePeople, 0))).bounds(rx, ry, sw, 16).build());
        String why = dev.octocraft.world.BondedTrade.cannotTrade(mine);
        buy.setTooltip(Tooltip.create(why != null ? Component.literal(why + ".") : Component.translatable("ui.octocraft.diplo.captives_buy.desc")));
        buy.active = leader && why == null;
        return ry + 22;
    }

    private static int captivePeople = 10;
    private static String captiveDraft = "";

    /** another nation: offer it bonded workers from one of our towns for money and/or goods (both must keep slaves) */
    private int saleSection(Nation mine, Nation t, int rx, int ry, boolean leader) {
        if (!dev.octocraft.world.Bondage.holdsSlaves(mine)) return ry;           // nothing to sell: no controls
        lines.add(new Line(Component.translatable("ui.octocraft.diplo.sale"), rx, ry, GOLD));
        ry += 11;
        List<TownRecord> towns = new ArrayList<>();
        var me = minecraft.player.getUUID();
        for (TownRecord tr : ClientTowns.towns()) if (ClientTowns.ownsTown(me, tr) && bonded(tr) > 0) towns.add(tr);
        towns.sort(java.util.Comparator.comparing(TownRecord::name));
        if (towns.isEmpty()) {
            lines.add(new Line(Component.translatable("ui.octocraft.diplo.sale_none"), rx, ry, DIM));
            return ry + 14;
        }
        TownRecord from = towns.get(Math.floorMod(saleTown, towns.size()));
        int bonded = bonded(from);
        int max = Math.max(2, Math.min(dev.octocraft.world.BondedTrade.MAX_SALE, bonded));
        if (salePeople > bonded) salePeople = Math.max(1, bonded);
        int sw = (W - LIST_W - 26) / 2;
        addRenderableWidget(dev.octocraft.client.Theme.button(Component.translatable("ui.octocraft.diplo.sale_from", from.name(), bonded),
                b -> { saleTown++; rebuild(); }).bounds(rx, ry, sw, 16).build())
                .setTooltip(Tooltip.create(Component.translatable("ui.octocraft.diplo.sale_from.desc")));
        addRenderableWidget(new TermSlider(rx + sw + 4, ry, sw, 16, 1, max, salePeople,
                v -> Component.translatable("ui.octocraft.diplo.captives_people", v), v -> salePeople = v));
        ry += 18;
        addRenderableWidget(new TermSlider(rx, ry, sw, 16, 0, 10000, saleMoney,
                v -> Component.translatable("ui.octocraft.diplo.sale_money", v / 10 * 10), v -> saleMoney = v / 10 * 10));
        EditBox goods = new EditBox(font, rx + sw + 4, ry, sw, 16, Component.translatable("ui.octocraft.diplo.gift_goods"));
        goods.setMaxLength(DiplomacyService.MESSAGE_MAX);
        goods.setHint(Component.translatable("ui.octocraft.diplo.sale_goods_hint"));
        goods.setValue(saleDraft);
        goods.setResponder(v -> saleDraft = v);
        addRenderableWidget(goods);
        ry += 18;
        Button offer = addRenderableWidget(dev.octocraft.client.Theme.button(Component.translatable("offer.octocraft.bonded_sale"),
                b -> PacketDistributor.sendToServer(new OctoNetwork.DiploRequest(Op.PROPOSE.ordinal(), t.id.toString(), Kind.BONDED_SALE.name(),
                        from.id().toString(), List.of((long) salePeople, (long) saleMoney), List.of(), saleDraft, 0, replyHours)))
                .bounds(rx, ry, sw, 16).build());
        String why = dev.octocraft.world.BondedTrade.cannotTrade(mine);
        if (why == null) why = dev.octocraft.world.BondedTrade.cannotTrade(t);
        if (why == null && ClientState.snapshot.relation(mine.id, t.id) == Relation.WAR) why = "Not while you are at war";
        if (why == null && !ClientState.snapshot.hasEmbassy(mine.id, t.id))
            why = Component.translatable("msg.octocraft.diplo.needs_embassy", t.name).getString();
        offer.setTooltip(Tooltip.create(why != null ? Component.literal(why + ".") : Component.translatable("offer.octocraft.bonded_sale.desc")));
        offer.active = leader && why == null;
        return ry + 22;
    }

    /** bonded workers in a town, as the client knows them */
    private static int bonded(TownRecord t) {
        var st = ClientTowns.state(t.id());
        if (st == null) return 0;
        return Math.max(st.enslaved, st.stats == null ? 0 : st.stats.enslaved);
    }

    private static int saleTown, salePeople = 10, saleMoney = 500;
    private static String saleDraft = "";

    private static int tributeShare = 10;
    private static String tributeDraft = "";
    private EditBox tributeGoods;

    /** a line wrapped to end before {@code right}; returns the y below its last line */
    private int wrappedTo(Component text, int x, int y, int colour, int right) {
        var parts = font.split(text, Math.max(40, right - x));
        for (var seq : parts) {
            StringBuilder sb = new StringBuilder();
            seq.accept((idx, style, cp) -> { sb.appendCodePoint(cp); return true; });
            lines.add(new Line(Component.literal(sb.toString()), x, y, colour));
            y += 10;
        }
        return y;
    }

    /** a line wrapped to the page's width (nothing runs off the edge); returns the y below it */
    private int wrapped(Component text, int x, int y, int colour, int step) {
        int maxW = left() + W - 12 - x;
        var parts = font.split(text, maxW);
        for (int i = 0; i < parts.size(); i++) {
            var seq = parts.get(i);
            StringBuilder sb = new StringBuilder();
            seq.accept((idx, style, cp) -> { sb.appendCodePoint(cp); return true; });
            lines.add(new Line(Component.literal(sb.toString()), x, y, colour));
            y += i == parts.size() - 1 ? step : 10;
        }
        return y;
    }

    private static Relation relationTo(Nation n) {
        Nation me = ClientState.myNation();
        return me == null ? Relation.NEUTRAL : ClientState.snapshot.relation(me.id, n.id);
    }

    private static Component subjectNote(WorldSnapshot s, Nation mine, Nation t) {
        if (mine.id.equals(s.overlordOf(t.id))) return Component.translatable("ui.octocraft.diplo.your_subject");
        if (t.id.equals(s.overlordOf(mine.id))) return Component.translatable("ui.octocraft.diplo.your_overlord");
        Nation lord = SubjectLook.overlord(s, t);
        if (lord != null) return Component.translatable("ui.octocraft.diplo.subject_of", lord.name);
        return Component.empty();
    }

    @Nullable
    private static Component endLabel(Agreement g, Nation mine) {
        boolean giver = g.a().equals(mine.id);
        return switch (g.type()) {
            case GUARANTEE, EMBARGO -> giver ? Component.translatable("ui.octocraft.diplo.end") : null;
            case SUBJECT -> giver ? Component.translatable("ui.octocraft.diplo.release") : null;
            case NON_AGGRESSION -> Component.translatable("ui.octocraft.diplo.break");
            case MILITARY_ACCESS -> Component.translatable(giver ? "ui.octocraft.diplo.revoke" : "ui.octocraft.diplo.end");
            default -> Component.translatable(g.type() == AgreementType.EMBASSY ? "ui.octocraft.diplo.close" : "ui.octocraft.diplo.end");
        };
    }

    /** a proposal button: sends the offer with the marked land and the typed message */
    private Button offer(Kind kind, Nation t, @Nullable UUID subject) {
        Button b = dev.octocraft.client.Theme.button(kind.title(), btn -> {
            WorldSnapshot s = ClientState.snapshot;
            Nation mine = ClientState.myNation();
            if (mine == null) return;
            List<Long> give = new ArrayList<>(), take = new ArrayList<>();
            if (kind == Kind.LAND_EXCHANGE || kind == Kind.ULTIMATUM || kind == Kind.PEACE) {
                for (long c : StrategicMapScreen.marked) {
                    UUID o = s.ownerId(c);
                    if (mine.id.equals(o) && kind != Kind.ULTIMATUM) give.add(c);
                    else if (t.id.equals(o)) take.add(c);
                }
            }
            String msg = message == null ? "" : message.getValue();
            PacketDistributor.sendToServer(new OctoNetwork.DiploRequest(Op.PROPOSE.ordinal(), t.id.toString(), kind.name(),
                    subject == null ? "" : subject.toString(), give, take, msg, durationDays,
                    kind == Kind.ULTIMATUM ? ultimatumHours : replyHours));
            if (kind == Kind.LAND_EXCHANGE || kind == Kind.ULTIMATUM || kind == Kind.PEACE) StrategicMapScreen.marked.clear();
            draft = "";
            if (message != null) message.setValue("");
        }).build();
        b.setTooltip(Tooltip.create(Component.translatable("offer.octocraft." + kind.name().toLowerCase() + ".desc")));
        if (kind.needsEmbassy() && !ClientState.snapshot.hasEmbassy(ClientState.myNation().id, t.id)) {
            b.active = false;
            b.setTooltip(Tooltip.create(Component.translatable("msg.octocraft.diplo.needs_embassy", t.name)));
        }
        return b;
    }

    private Button act(Op op, Nation t, String key, boolean needsEmbassy) {
        Button b = dev.octocraft.client.Theme.button(Component.translatable("ui.octocraft.diplo." + key), btn -> PacketDistributor.sendToServer(
                new OctoNetwork.DiploRequest(op.ordinal(), t.id.toString(), "", "", List.of(), List.of(), "", durationDays, replyHours))).build();
        b.setTooltip(Tooltip.create(Component.translatable("ui.octocraft.diplo." + key + ".desc")));
        if (needsEmbassy && !ClientState.snapshot.hasEmbassy(ClientState.myNation().id, t.id)) b.active = false;
        return b;
    }

    private static void send(Op op, String target) {
        PacketDistributor.sendToServer(new OctoNetwork.DiploRequest(op, target));
    }

    // ---- inbox --------------------------------------------------------------------------------------
    private void initInbox(WorldSnapshot s, Nation mine) {
        int x = left() + 10, y = top() + 44 - inboxScroll;
        boolean leader = ClientState.may(dev.octocraft.world.Council.Power.DIPLOMACY);
        lines.add(new Line(Component.translatable("ui.octocraft.diplo.incoming"), x, y, GOLD));
        y += 12;
        boolean any = false;
        for (Offer o : s.offers) {
            if (!o.to().equals(mine.id)) continue;
            any = true;
            Nation from = s.nations.get(o.from());
            int textEnd = wrappedTo(describe(s, o, from == null ? "?" : from.name), x, y + 3, TEXT, left() + W - 140);
            if (o.kind() != Kind.MESSAGE) {
                Button a = addRenderableWidget(dev.octocraft.client.Theme.button(Component.translatable("ui.octocraft.offer.accept"),
                        b -> send(Op.ACCEPT, o.id().toString())).bounds(left() + W - 136, y, 58, 14).build());
                a.active = leader;
            }
            Button d = addRenderableWidget(dev.octocraft.client.Theme.button(Component.translatable(o.kind() == Kind.MESSAGE ? "ui.octocraft.offer.dismiss" : "ui.octocraft.offer.decline"),
                    b -> send(Op.DECLINE, o.id().toString())).bounds(left() + W - 74, y, 58, 14).build());
            d.active = leader;
            y = Math.max(y + 16, textEnd + 3);
            if (!o.message().isEmpty()) {
                lines.add(new Line(Component.literal("\"" + dev.octocraft.client.army.MapKeys.ellipsis(font, o.message(), W - 160) + "\"").withStyle(ChatFormatting.ITALIC), x + 8, y, DIM));
                y += 11;
            }
        }
        if (!any) { lines.add(new Line(Component.translatable("ui.octocraft.diplo.none"), x, y, DIM)); y += 12; }
        y += 8;
        lines.add(new Line(Component.translatable("ui.octocraft.diplo.outgoing"), x, y, GOLD));
        y += 12;
        any = false;
        for (Offer o : s.offers) {
            if (!o.from().equals(mine.id)) continue;
            any = true;
            Nation to = s.nations.get(o.to());
            int textEnd = wrappedTo(Component.translatable("ui.octocraft.diplo.outgoing_line", o.kind().title(), to == null ? "?" : to.name,
                    String.format("%.1f", Math.max(0, (o.expires() - s.gameTime) / (double) LawService.DAY))), x, y + 3, TEXT, left() + W - 78);
            Button c = addRenderableWidget(dev.octocraft.client.Theme.button(Component.translatable("gui.cancel"),
                    b -> send(Op.CANCEL_OFFER, o.id().toString())).bounds(left() + W - 74, y, 58, 14).build());
            c.active = leader;
            y = Math.max(y + 16, textEnd + 3);
        }
        if (!any) { lines.add(new Line(Component.translatable("ui.octocraft.diplo.none"), x, y, DIM)); y += 12; }
        inboxMax = Math.max(0, y + 6 + inboxScroll - viewBottom());
        if (inboxScroll > inboxMax) { inboxScroll = inboxMax; rebuildLater = true; }
    }

    static Component describe(WorldSnapshot s, Offer o, String from) {
        Component c = Component.translatable("ui.octocraft.diplo.incoming_line", from, o.kind().title(),
                String.format("%.1f", Math.max(0, (o.expires() - s.gameTime) / (double) LawService.DAY)));
        if (o.kind() == Kind.CALL_TO_ARMS && o.subject() != null) {
            Nation e = s.nations.get(o.subject());
            c = c.copy().append(Component.translatable("ui.octocraft.diplo.against", e == null ? "?" : e.name));
        }
        if (o.give().length + o.take().length > 0) {
            c = c.copy().append(Component.translatable("msg.octocraft.offer_land", o.give().length, o.take().length));
        }
        if (o.kind() == Kind.PEACE && o.subject() != null) c = c.copy().append(Component.translatable("ui.octocraft.diplo.peace_subject_term"));
        if (o.sale() != null) c = c.copy().append(Component.literal(": " + o.sale().describe()));
        if (o.kind().hasDuration()) c = c.copy().append(termText(o.duration()));
        return c;
    }

    static Component termText(int days) {
        return days == 0 ? Component.translatable("ui.octocraft.diplo.term_forever") : Component.translatable("ui.octocraft.diplo.term_days", days);
    }

    // ---- drawing ------------------------------------------------------------------------------------
    @Override
    public void tick() {
        if (seenVersion != ClientState.version || rebuildLater) {
            rebuildLater = false;
            rebuild();
        }
    }

    /** a scroll offset was clamped while building: build again at the clamped place */
    private boolean rebuildLater;

    // ---- scrolling ----------------------------------------------------------------------------------
    private int barX(int which) {
        return switch (which) {
            case 1 -> left() + LIST_W - 2;
            default -> left() + W - 9;
        };
    }

    private int region(double mx) {
        if (inbox) return 3;
        return mx < left() + LIST_W + 4 ? 1 : 2;
    }

    private int max(int which) { return which == 1 ? listMax : which == 2 ? detailMax : inboxMax; }

    private int scroll(int which) { return which == 1 ? listScroll : which == 2 ? detailScroll : inboxScroll; }

    private void setScroll(int which, int v) {
        v = Math.max(0, Math.min(max(which), v));
        if (v == scroll(which)) return;
        if (which == 1) listScroll = v;
        else if (which == 2) detailScroll = v;
        else inboxScroll = v;
        rebuild();
    }

    private int[] thumb(int which) {
        int y0 = viewTop(), track = viewBottom() - y0, m = max(which);
        int h = Math.max(14, track * track / (track + m));
        return new int[]{y0 + (track - h) * scroll(which) / Math.max(1, m), h};
    }

    private void dragTo(int which, double my) {
        int[] t = thumb(which);
        int track = viewBottom() - viewTop() - t[1];
        if (track > 0) setScroll(which, (int) Math.round((my - viewTop() - t[1] / 2.0) * max(which) / track));
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double sx, double sy) {
        if (my < viewTop() || my > viewBottom() || ClientState.myNation() == null) return super.mouseScrolled(mx, my, sx, sy);
        int r = region(mx);
        setScroll(r, scroll(r) - (int) Math.signum(sy) * STEP);
        return true;
    }

    /** a nation's menu (a right click on its row): its page, the world map, and the quick diplomacy */
    private void nationMenu(Nation n, double mx, double my) {
        var m = dev.octocraft.client.ui.ContextMenu.titled(n.name)
                .item("Show its page", () -> { target = n.id; inbox = false; rebuild(); });
        var cap = n.capital == null ? java.util.Optional.<dev.octocraft.world.TownRecord>empty() : ClientTowns.town(n.capital);
        m.item("Find on the world map", cap.isPresent(), cap.isPresent() ? "Its capital, " + cap.get().name() : "No capital known", () -> {
            var c = cap.get().centre();
            dev.octocraft.client.worldmap.WorldMapScreen.focus(c.getX(), c.getZ(), 6);
            StrategicMapScreen.select(n.id);
            minecraft.setScreen(new dev.octocraft.client.worldmap.WorldMapScreen(this));
        }).separator();
        MapMenus.diplomacyEntries(m, n);
        m.openAt(mx, my);
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (button == 1 && !inbox && my >= viewTop() && my <= viewBottom())
            for (var e : nationRows.entrySet())
                if (e.getKey().visible && e.getKey().isMouseOver(mx, my)) {
                    nationMenu(e.getValue(), mx, my);
                    return true;
                }
        if (button == 0 && my >= viewTop() && my <= viewBottom()) {
            for (int which : inbox ? new int[]{3} : new int[]{1, 2})
                if (max(which) > 0 && mx >= barX(which) - 1 && mx < barX(which) + BAR + 1) {
                    dragging = which;
                    dragTo(which, my);
                    return true;
                }
        }
        return super.mouseClicked(mx, my, button);
    }

    @Override
    public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
        if (dragging != 0) {
            dragTo(dragging, my);
            return true;
        }
        return super.mouseDragged(mx, my, button, dx, dy);
    }

    @Override
    public boolean mouseReleased(double mx, double my, int button) {
        dragging = 0;
        return super.mouseReleased(mx, my, button);
    }

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        g.fill(0, 0, width, height, 0x50000000);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        renderBackground(g, mouseX, mouseY, partialTick);
        int x = left(), y = top();
        dev.octocraft.client.Theme.panel(g, x, y, x + W, y + H);
        g.renderOutline(x, y, W, H, 0xFF6B5A3A);
        g.drawString(font, title, x + 8, y + 7, GOLD);
        Nation seen = inbox || target == null ? null : ClientState.snapshot.nations.get(target);
        if (seen != null && !native_(seen)) FlagArt.draw(g, dev.octocraft.world.Flag.of(seen), x + W - 30, y + 3, 22);
        if (!inbox) g.fill(x + LIST_W + 4, y + 40, x + LIST_W + 5, y + H - 26, 0xFF6B5A3A);
        g.enableScissor(x, viewTop(), x + W, viewBottom());
        for (Line l : lines) if (!l.fixed) g.drawString(font, l.text, l.x, l.y, l.colour);
        g.disableScissor();
        for (Line l : lines) if (l.fixed) Theme.line(g, font, l.text, left() + W - 236 - Theme.PAD - l.x, l.x, l.y, l.colour, true);      // up to the buttons of the bottom row
        for (int which : inbox ? new int[]{3} : new int[]{1, 2}) {
            if (max(which) <= 0) continue;
            int bx = barX(which);
            int[] t = thumb(which);
            boolean hot = dragging == which || (mouseX >= bx - 1 && mouseX < bx + BAR + 1 && mouseY >= viewTop() && mouseY <= viewBottom());
            g.fill(bx, viewTop(), bx + BAR, viewBottom(), 0xFF1E150F);
            g.fill(bx, t[0], bx + BAR, t[0] + t[1], hot ? GOLD : 0xFF6B5A3A);
            g.fill(bx + 1, t[0] + 1, bx + BAR - 1, t[0] + t[1] - 1, hot ? GOLD : 0xFFB8A57A);
        }
        for (var w : renderables) w.render(g, mouseX, mouseY, partialTick);
    }

    @Override
    public void onClose() {
        minecraft.setScreen(parent);
    }

}
