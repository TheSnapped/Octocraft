package dev.octocraft.client;

import dev.octocraft.client.ui.Choice;
import dev.octocraft.client.ui.Dropdown;
import dev.octocraft.network.OctoNetwork;
import dev.octocraft.world.Council;
import dev.octocraft.world.Nation;
import dev.octocraft.world.Occupation;
import dev.octocraft.world.Relation;
import dev.octocraft.world.Tribes;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * Playing one nation together ({@link Council}). With a nation: its members and their offices, invitations, the
 * elections and civil war. Without one: the nations that invite the player, and those they can ask to join.
 */
public class CouncilScreen extends Screen implements StrategicUi {
    private static final int W = 380;
    private final Screen parent;
    private int seen, scroll;
    private String typed = "";

    public CouncilScreen(Screen parent) {
        super(Component.literal(ClientState.myNation() == null ? "Join a nation" : "Council of " + ClientState.myNation().name));
        this.parent = parent;
    }

    @Override public boolean isPauseScreen() { return false; }

    private int h() { return Math.min(height - 6, 250); }
    private int x0() { return (width - W) / 2; }
    private int y0() { return (height - h()) / 2; }

    private static void send(Council.Op op, String target, String arg) { PacketDistributor.sendToServer(new OctoNetwork.CouncilOp(op.ordinal(), target, arg)); }

    private static long now() { var l = net.minecraft.client.Minecraft.getInstance().level; return l == null ? 0 : l.getGameTime(); }

    private static String span(long ticks) { return ticks >= 36000 ? Math.round(ticks / 24000.0) + " days" : ticks >= 24000 ? "a day" : Math.max(1, ticks / 1200) + " min"; }

    private Button button(String label, int x, int y, int w, boolean on, String tip, Runnable r) {
        Button b = addRenderableWidget(Theme.button(Component.literal(label), q -> r.run()).bounds(x, y, w, 15).tooltip(Tooltip.create(Component.literal(tip))).build());
        b.active = on;
        return b;
    }

    /** nations run by players that this one could join */
    private static List<Nation> open() {
        UUID me = net.minecraft.client.Minecraft.getInstance().player.getUUID();
        List<Nation> l = new ArrayList<>();
        for (Nation n : ClientState.snapshot.nations.values()) if (!Tribes.isTribe(n) && n.charter == null && !n.members.contains(me)) l.add(n);
        l.sort(java.util.Comparator.comparing((Nation n) -> !n.council.invited.contains(me)).thenComparing(n -> n.name));
        return l;
    }

    @Override
    protected void init() {
        seen = ClientState.version;
        Nation n = ClientState.myNation();
        UUID me = minecraft.player.getUUID();
        int x = x0() + 8, y = y0() + 34, bottom = y0() + h() - 22;
        addRenderableWidget(Theme.button(Component.translatable("gui.back"), b -> onClose()).bounds(x, bottom, 50, 16).build());
        if (n == null) { joinRows(x, y, bottom, me, false); return; }
        Council.State c = n.council;
        boolean leader = n.isLeader(me);
        List<UUID> members = new ArrayList<>(n.members);
        int rows = Math.max(2, (h() - 150) / 17);
        scroll = Math.max(0, Math.min(scroll, members.size() - rows));
        for (int i = scroll; i < Math.min(members.size(), scroll + rows); i++) {
            UUID m = members.get(i);
            int ry = y + (i - scroll) * 17;
            if (leader && !m.equals(me)) {
                List<Choice<Council.Office>> l = new ArrayList<>();
                for (Council.Office o : Council.Office.values()) l.add(new Choice<>(o, o.title, true, o.what));
                addRenderableWidget(new Dropdown<>(x + 120, ry, 118, 15, "", l, c.offices.getOrDefault(m, Council.Office.CITIZEN), o -> send(Council.Op.OFFICE, m.toString(), o.name())));
                button("Hand over", x + 242, ry, 60, true, "Make them the leader. You stay as deputy", () -> sure("Make " + c.name(m) + " the leader of " + n.name + "?", "You become deputy.", Council.Op.HAND_OVER, m.toString(), ""));
                if (!c.voting()) button("Expel", x + 306, ry, 56, true, "Put them out of the nation", () -> sure("Expel " + c.name(m) + "?", "They leave the nation; its towns stay.", Council.Op.EXPEL, m.toString(), ""));
            }
            if (c.voting() && c.candidates.contains(m) && !(leader && m.equals(me))) button(m.equals(c.votes.get(me)) ? "» Voted" : "Vote", x + 306, ry, 56, true, "Vote for " + c.name(m), () -> send(Council.Op.VOTE, m.toString(), ""));
        }
        y += Math.min(rows, members.size()) * 17 + 4;
        if (leader) {
            for (UUID a : c.asking) {                                          // one at a time
                button("Admit", x + 242, y, 60, true, "They join the nation", () -> send(Council.Op.ADMIT, a.toString(), ""));
                button("Refuse", x + 306, y, 56, true, "", () -> send(Council.Op.REFUSE, a.toString(), ""));
                y += 17;
                break;
            }
            EditBox who = new EditBox(font, x, y, 236, 15, Component.literal("Player"));
            who.setHint(Component.literal("Player to invite (they must be online)"));
            who.setMaxLength(16);
            who.setValue(typed);
            who.setResponder(v -> typed = v);
            addRenderableWidget(who);
            button("Invite", x + 242, y, 120, true, "They may join with or without a nation of their own", () -> { send(Council.Op.INVITE, typed.strip(), ""); typed = ""; rebuildWidgets(); });
            y += 19;
        }
        if (n.members.size() > 1) {
            int half = 179;
            if (leader && !c.voting()) {
                List<Choice<Integer>> l = new ArrayList<>();
                for (int d : Council.TERMS) l.add(new Choice<>(d, d == 0 ? "none" : "every " + d + " days"));
                addRenderableWidget(new Dropdown<>(x, y + 12, half, 15, "Elections", l, c.term, d -> send(Council.Op.TERM, "", "" + d)));
            }
            if (c.voting()) {
                button(c.candidates.contains(me) ? "Stand down" : "Stand for leader", x, y + 12, half, !leader, "Candidates can be voted for by every member", () -> send(Council.Op.STAND, "", ""));
                if (leader) button(me.equals(c.votes.get(me)) ? "» Voted for myself" : "Vote for myself", x + 183, y + 12, half, true, "You always stand", () -> send(Council.Op.VOTE, me.toString(), ""));
            } else button(c.petition.contains(me) ? "Withdraw my signature" : "Call an election", x + 183, y + 12, half, now() >= c.quiet,
                    Council.needed(n) + " signatures open the polls for a day. The leader always stands and stays on even votes", () -> send(Council.Op.PETITION, "", ""));
            y += 31;
            if (!leader) {
                button("Leave the nation", x, y, half, true, "You go your own way; the nation's towns stay with it", () -> sure("Leave " + n.name + "?", "Its towns stay with it.", Council.Op.LEAVE, "", ""));
                button("Rise against the leader", x + 183, y, half, now() >= c.quiet && c.brother == null,
                        "Civil war: the unhappiest and furthest towns, with the troops raised there, go over to you as a new nation. The other members may choose a side", () ->
                                minecraft.setScreen(new NamePromptScreen(this, Component.literal("Proclaim a nation: civil war"), Component.literal("Free " + n.name), v -> send(Council.Op.REBEL, "", v))));
                y += 19;
            }
        } else if (leader) joinRows(x, y + 14, bottom, me, true);
        Nation b = c.brother == null ? null : ClientState.snapshot.nations.get(c.brother);
        if (b != null) {
            boolean whole = n.id.equals(Occupation.wholly(ClientTowns.towns().stream().filter(t -> b.id.equals(t.nation())).toList(), ClientState.snapshot));
            if (leader) button("Reunite the nation", x + 183, bottom, 179, whole, "Once every town of " + b.name + " is in your hands, the two are one nation again", () -> send(Council.Op.REUNITE, "", ""));
            else if (b.council.invited.contains(me)) button("Join " + b.name, x + 183, bottom, 179, true, "Choose the other side in the civil war", () ->
                    minecraft.setScreen(new ConfirmScreen(yes -> { if (yes) { send(Council.Op.LEAVE, "", ""); send(Council.Op.JOIN, b.id.toString(), ""); } minecraft.setScreen(this); },
                            Component.literal("Go over to " + b.name + "?"), Component.literal("You leave " + n.name + " and fight on the other side."))));
        }
    }

    /** the nations to join, those that invite the player first; {@code bring}: the player leads a nation and can bring it in */
    private void joinRows(int x, int y, int bottom, UUID me, boolean bring) {
        List<Nation> l = open();
        if (bring) l.removeIf(q -> !q.council.invited.contains(me));
        int rows = Math.max(0, (bottom - y - 4) / 17);
        scroll = Math.max(0, Math.min(scroll, l.size() - rows));
        for (int i = scroll; i < Math.min(l.size(), scroll + rows); i++) {
            Nation q = l.get(i);
            int ry = y + (i - scroll) * 17;
            boolean invited = q.council.invited.contains(me), asked = q.council.asking.contains(me);
            if (bring) button("Bring my nation into " + q.name, x, ry, 362, true, "They invite you. Your towns, land, troops and treasury become theirs, and you a member",
                    () -> sure("Join " + q.name + " with your whole nation?", "Your nation is no more: its towns, land, troops and treasury pass to " + q.name + ". This can't be undone.", Council.Op.BRING, q.id.toString(), ""));
            else button(invited ? "Join" : asked ? "Asked" : "Ask to join", x + 276, ry, 86, invited || !asked, invited ? "They have invited you" : "Their leader decides",
                    () -> { send(invited ? Council.Op.JOIN : Council.Op.ASK, q.id.toString(), ""); if (invited) onClose(); });
        }
    }

    private void sure(String title, String text, Council.Op op, String target, String arg) {
        minecraft.setScreen(new ConfirmScreen(yes -> { if (yes) send(op, target, arg); minecraft.setScreen(this); }, Component.literal(title), Component.literal(text)));
    }

    @Override
    public void tick() {
        if (seen == ClientState.version || getFocused() instanceof EditBox e && e.isFocused() && !typed.isEmpty()) return;
        rebuildWidgets();
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double dx, double dy) { scroll -= (int) Math.signum(dy); rebuildWidgets(); return true; }

    @Override
    public void renderBackground(GuiGraphics g, int mx, int my, float pt) { g.fill(0, 0, width, height, 0x50000000); }

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        renderBackground(g, mx, my, pt);
        int x = x0() + 8, y = y0() + 20;
        Theme.panel(g, x0(), y0(), x0() + W, y0() + h());
        Theme.header(g, x0(), y0(), x0() + W, getTitle().getString());
        Nation n = ClientState.myNation();
        UUID me = minecraft.player.getUUID();
        if (n == null) {
            List<Nation> l = open();
            g.drawString(font, l.isEmpty() ? "There is no other players' nation yet." : "Play a nation together with the players who run it", x, y, Theme.KHAKI, false);
            int rows = Math.max(0, (h() - 60) / 17);
            for (int i = scroll; i < Math.min(l.size(), scroll + rows); i++) {
                Nation q = l.get(i);
                int ry = y + 14 + (i - scroll) * 17;
                FlagArt.draw(g, dev.octocraft.world.Flag.of(q), x, ry + 2, 15);
                g.drawString(font, font.plainSubstrByWidth(q.name + ", " + q.members.size() + (q.members.size() == 1 ? " player, " : " players, ") + q.population + " people", 250), x + 20, ry + 4, Theme.PAPER, false);
            }
        } else {
            Council.State c = n.council;
            boolean leader = n.isLeader(me);
            g.drawString(font, n.members.size() == 1 ? "You run this nation alone. Invite a player to run it together." : n.members.size() + " members", x, y, Theme.KHAKI, false);
            List<UUID> members = new ArrayList<>(n.members);
            int rows = Math.max(2, (h() - 150) / 17), ry = y + 14;
            for (int i = scroll; i < Math.min(members.size(), scroll + rows); i++) {
                UUID m = members.get(i);
                boolean lead = n.isLeader(m);
                g.drawString(font, (lead ? "★ " : "") + (m.equals(me) ? minecraft.player.getGameProfile().getName() : c.name(m)), x, ry + 4, lead ? Theme.BRASS : Theme.PAPER, false);
                if (lead || !leader) g.drawString(font, lead ? "Leader" : c.offices.getOrDefault(m, Council.Office.CITIZEN).title, x + 124, ry + 4, Theme.KHAKI, false);
                ry += 17;
            }
            ry += 4;
            if (leader) {
                if (!c.asking.isEmpty()) { g.drawString(font, c.name(c.asking.iterator().next()) + " asks to join", x, ry + 4, Theme.BRASS, false); ry += 17; }
                ry += 19;
            }
            if (n.members.size() > 1) {
                String line = c.voting() ? "Election: " + c.candidates.size() + " standing, " + c.votes.size() + " of " + n.members.size() + " voted, polls close in " + span(c.closes - now())
                        : c.petition.isEmpty() ? c.term == 0 ? "No regular elections" : "Next election in " + span(c.next - now()) : "An election is called for: " + c.petition.size() + " of " + Council.needed(n) + " signatures";
                g.drawString(font, line, x, ry + 1, Theme.KHAKI, false);
            } else if (leader && open().stream().anyMatch(q -> q.council.invited.contains(me))) g.drawString(font, "Invitations", x, ry + 4, Theme.KHAKI, false);
            Nation b = c.brother == null ? null : ClientState.snapshot.nations.get(c.brother);
            if (b != null && ClientState.snapshot.relation(n.id, b.id) == Relation.WAR) g.drawString(font, "Civil war with " + b.name, x + 56, y0() + h() - 18, 0xFFC8553D, false);
        }
        for (var w : renderables) w.render(g, mx, my, pt);
    }

    @Override
    public void onClose() { minecraft.setScreen(parent); }
}
