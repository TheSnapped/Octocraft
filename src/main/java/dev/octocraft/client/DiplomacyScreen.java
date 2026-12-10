package dev.octocraft.client;

import dev.octocraft.network.OctoNetwork;
import dev.octocraft.world.Culture;
import dev.octocraft.world.Faction;
import dev.octocraft.world.Nation;
import dev.octocraft.world.Relation;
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
    private static final int W = 480, LIST_W = 120;
    private int H = 300;                     // grows with the window, see init()
    private static final int GOLD = 0xFFE0C060, TEXT = 0xFFD8D8D8, DIM = 0xFF9A9A9A;

    private final Screen parent;
    @Nullable private static UUID target;
    private static boolean inbox;
    private static int enemyIndex;
    /** proposer's terms, kept between visits: agreement length in days (0 = indefinite), reply time in hours */
    private static int durationDays = 0, replyHours = 48;
    /** notice period when ending an agreement (days, 0 = immediately) and the ultimatum deadline (hours) */
    private static int noticeDays = 0, ultimatumHours = 24;
    private EditBox message;
    private String draft = "";
    private int seenVersion;
    private final List<Line> lines = new ArrayList<>();     // text drawn in render()

    private record Line(Component text, int x, int y, int colour) {}

    public DiplomacyScreen(Screen parent, @Nullable UUID focus) {
        super(Component.translatable("ui.octocraft.diplomacy"));
        this.parent = parent;
        if (focus != null) {
            target = focus;
            inbox = false;
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    private int left() { return (width - W) / 2; }
    private int top() { return (height - H) / 2; }

    @Override
    protected void init() {
        H = Math.max(260, Math.min(380, height - 8));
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
        if (inbox) initInbox(s, mine); else initNations(s, mine);
        back();
    }

    private void back() {
        addRenderableWidget(dev.octocraft.client.Theme.button(Component.translatable("gui.back"), b -> onClose())
                .bounds(left() + W - 58, top() + H - 22, 50, 16).build());
    }

    private void rebuild() {
        if (message != null) draft = message.getValue();
        rebuildWidgets();
    }

    private static Component tab(Component c, boolean on) {
        return on ? Component.literal("» ").append(c) : c;
    }

    // ---- nations tab --------------------------------------------------------------------------------
    private void initNations(WorldSnapshot s, Nation mine) {
        int x = left(), y = top() + 42;
        List<Nation> others = s.nations.values().stream().filter(n -> !n.id.equals(mine.id)).toList();
        if (target != null && !s.nations.containsKey(target)) target = null;
        if (target == null && !others.isEmpty()) target = others.get(0).id;
        if (others.isEmpty()) lines.add(new Line(Component.translatable("ui.octocraft.diplo.alone"), x + 10, y, DIM));
        int ly = y;
        for (Nation n : others) {
            if (ly > top() + H - 40) break;
            Component label = Component.literal(n.id.equals(target) ? "» " + n.name : n.name)
                    .withStyle(s.relation(mine.id, n.id) == Relation.WAR ? ChatFormatting.RED : ChatFormatting.WHITE);
            addRenderableWidget(dev.octocraft.client.Theme.button(label, b -> { target = n.id; rebuild(); }).bounds(x + 8, ly, LIST_W - 8, 16).build());
            ly += 18;
        }
        Nation t = target == null ? null : s.nations.get(target);
        if (t == null) return;

        int rx = x + LIST_W + 10, ry = y;
        boolean leader = ClientState.amLeader();
        boolean embassy = s.hasEmbassy(mine.id, t.id);
        Relation rel = s.relation(mine.id, t.id);
        lines.add(new Line(Component.literal(t.name).withStyle(st -> st.withColor(t.colour).withBold(true)), rx, ry, GOLD));
        lines.add(new Line(Component.translatable("ui.octocraft.rel." + rel.name().toLowerCase())
                .append(subjectNote(s, mine, t)), rx + 150, ry, 0xFF000000 | MapOverlayRenderer.relationColour(s, mine, t)));
        ry += 12;
        if (dev.octocraft.world.Bondage.holdsSlaves(t) || dev.octocraft.world.Bondage.abolitionist(t)) {
            boolean slaver = dev.octocraft.world.Bondage.holdsSlaves(t);
            lines.add(new Line(Component.translatable(slaver ? "ui.octocraft.diplo.keeps_slaves" : "ui.octocraft.diplo.abolitionist"),
                    rx, ry, slaver ? 0xFFC8553D : 0xFF9FBF6A));
            ry += 12;
        }
        Faction tf = s.factionOf(t.id);
        lines.add(new Line(Component.translatable("ui.octocraft.diplo.info", Culture.byId(t.culture).title(),
                tf == null ? Component.translatable("ui.octocraft.no_faction") : Component.literal(tf.name)), rx, ry, DIM));
        ry += 11;
        // embassy: see their government and political power
        lines.add(new Line(embassy
                ? Component.translatable("ui.octocraft.diplo.embassy_info",
                        Component.translatable("law.octocraft." + LawService.governmentId(t)), (int) t.politicalPower,
                        Math.round(LawService.stability(s, t) * 100), Math.round(LawService.warSupport(s, t) * 100))
                : Component.translatable("ui.octocraft.diplo.no_embassy"), rx, ry, embassy ? TEXT : DIM));
        ry += 14;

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
            lines.add(new Line(txt, rx, ry + 4, TEXT));
            Component endLabel = endLabel(g, mine);
            if (endLabel != null && leader) {
                Button end = addRenderableWidget(dev.octocraft.client.Theme.button(endLabel, btn -> PacketDistributor.sendToServer(new OctoNetwork.DiploRequest(
                                Op.END_AGREEMENT.ordinal(), g.id().toString(), "", "", List.of(), List.of(), "", noticeDays, 0)))
                        .bounds(x + W - 78, ry, 70, 14).build());
                end.setTooltip(Tooltip.create(Component.translatable("ui.octocraft.diplo.end_hint")));
            }
            ry += 15;
        }
        if (!any) {
            lines.add(new Line(Component.translatable("ui.octocraft.diplo.none"), rx, ry, DIM));
            ry += 12;
        }
        ry += 4;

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
        List<Button> buttons = new ArrayList<>();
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
            Nation enemy = enemies.get(Math.floorMod(enemyIndex, enemies.size()));
            Button b = offer(Kind.CALL_TO_ARMS, t, enemy.id);
            b.setMessage(Component.translatable("ui.octocraft.diplo.call_to_arms", enemy.name));
            buttons.add(b);
            if (enemies.size() > 1) buttons.add(dev.octocraft.client.Theme.button(Component.translatable("ui.octocraft.diplo.next_enemy"),
                    btn -> { enemyIndex++; rebuild(); }).build());
        }
        int give = 0, take = 0;
        for (long c : StrategicMapScreen.marked) {
            UUID o = s.claims.get(c);
            if (mine.id.equals(o)) give++;
            else if (t.id.equals(o)) take++;
        }
        Button ex = offer(Kind.LAND_EXCHANGE, t, null);
        ex.setMessage(Component.translatable("ui.octocraft.diplo.land_exchange", give, take));
        if (give + take == 0) ex.active = false;
        buttons.add(ex);
        if (rel == Relation.WAR) {                  // terms: the marked land either way, a truce of the chosen length
            Button pc = offer(Kind.PEACE, t, null);
            pc.setMessage(Component.translatable("ui.octocraft.diplo.peace", give, take));
            buttons.add(pc);
            if (dev.octocraft.world.Bondage.abolitionist(mine) && dev.octocraft.world.Bondage.holdsSlaves(t)) {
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
            Button b = buttons.get(i);
            b.setRectangle(bw, 16, rx + (i % 2) * (bw + 4), ry + (i / 2) * 18);
            if (!leader) b.active = false;
            addRenderableWidget(b);
        }
        ry += ((buttons.size() + 1) / 2) * 18 + 4;

        message = new EditBox(font, rx, Math.min(ry, top() + H - 44), W - LIST_W - 26, 16, Component.translatable("ui.octocraft.diplo.message"));
        message.setMaxLength(DiplomacyService.MESSAGE_MAX);
        message.setHint(Component.translatable("ui.octocraft.diplo.message_hint"));
        message.setValue(draft);
        addRenderableWidget(message);
        lines.add(new Line(Component.translatable("ui.octocraft.diplo.mark_hint"), x + 8, top() + H - 18, DIM));
    }

    private static Component subjectNote(WorldSnapshot s, Nation mine, Nation t) {
        if (mine.id.equals(s.overlordOf(t.id))) return Component.translatable("ui.octocraft.diplo.your_subject");
        if (t.id.equals(s.overlordOf(mine.id))) return Component.translatable("ui.octocraft.diplo.your_overlord");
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
                    UUID o = s.claims.get(c);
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
        int x = left() + 10, y = top() + 44;
        boolean leader = ClientState.amLeader();
        lines.add(new Line(Component.translatable("ui.octocraft.diplo.incoming"), x, y, GOLD));
        y += 12;
        boolean any = false;
        for (Offer o : s.offers) {
            if (!o.to().equals(mine.id) || y > top() + H - 60) continue;
            any = true;
            Nation from = s.nations.get(o.from());
            lines.add(new Line(describe(s, o, from == null ? "?" : from.name), x, y + 3, TEXT));
            if (o.kind() != Kind.MESSAGE) {
                Button a = addRenderableWidget(dev.octocraft.client.Theme.button(Component.translatable("ui.octocraft.offer.accept"),
                        b -> send(Op.ACCEPT, o.id().toString())).bounds(left() + W - 128, y, 58, 14).build());
                a.active = leader;
            }
            Button d = addRenderableWidget(dev.octocraft.client.Theme.button(Component.translatable(o.kind() == Kind.MESSAGE ? "ui.octocraft.offer.dismiss" : "ui.octocraft.offer.decline"),
                    b -> send(Op.DECLINE, o.id().toString())).bounds(left() + W - 66, y, 58, 14).build());
            d.active = leader;
            y += 16;
            if (!o.message().isEmpty()) {
                lines.add(new Line(Component.literal("\"" + font.plainSubstrByWidth(o.message(), W - 160) + "\"").withStyle(ChatFormatting.ITALIC), x + 8, y, DIM));
                y += 11;
            }
        }
        if (!any) { lines.add(new Line(Component.translatable("ui.octocraft.diplo.none"), x, y, DIM)); y += 12; }
        y += 8;
        lines.add(new Line(Component.translatable("ui.octocraft.diplo.outgoing"), x, y, GOLD));
        y += 12;
        any = false;
        for (Offer o : s.offers) {
            if (!o.from().equals(mine.id) || y > top() + H - 30) continue;
            any = true;
            Nation to = s.nations.get(o.to());
            lines.add(new Line(Component.translatable("ui.octocraft.diplo.outgoing_line", o.kind().title(), to == null ? "?" : to.name,
                    String.format("%.1f", Math.max(0, (o.expires() - s.gameTime) / (double) LawService.DAY))), x, y + 3, TEXT));
            Button c = addRenderableWidget(dev.octocraft.client.Theme.button(Component.translatable("gui.cancel"),
                    b -> send(Op.CANCEL_OFFER, o.id().toString())).bounds(left() + W - 66, y, 58, 14).build());
            c.active = leader;
            y += 16;
        }
        if (!any) lines.add(new Line(Component.translatable("ui.octocraft.diplo.none"), x, y, DIM));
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
        if (o.kind().hasDuration()) c = c.copy().append(termText(o.duration()));
        return c;
    }

    static Component termText(int days) {
        return days == 0 ? Component.translatable("ui.octocraft.diplo.term_forever") : Component.translatable("ui.octocraft.diplo.term_days", days);
    }

    // ---- drawing ------------------------------------------------------------------------------------
    @Override
    public void tick() {
        if (seenVersion != ClientState.version) rebuild();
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
        if (!inbox) g.fill(x + LIST_W + 4, y + 40, x + LIST_W + 5, y + H - 26, 0xFF6B5A3A);
        for (Line l : lines) g.drawString(font, l.text, l.x, l.y, l.colour);
        for (var w : renderables) w.render(g, mouseX, mouseY, partialTick);
    }

    @Override
    public void onClose() {
        minecraft.setScreen(parent);
    }

}
