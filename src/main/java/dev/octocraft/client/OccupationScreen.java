package dev.octocraft.client;

import dev.octocraft.network.OctoNetwork;
import dev.octocraft.world.Nation;
import dev.octocraft.world.Occupation;
import dev.octocraft.world.Relation;
import dev.octocraft.world.TownRecord;
import dev.octocraft.world.WorldSnapshot;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * Towns under occupation ({@link Occupation}): those the player's nation holds, with how each is treated, its garrison
 * and its people's resistance, and those of its own the enemy holds; the standing order for native villages; and the
 * peace that can be dictated to a nation held whole.
 */
public class OccupationScreen extends Screen implements StrategicUi {
    private static final int W = 400;
    private final Screen parent;
    @Nullable private UUID pick;
    private int seen, scroll;

    public OccupationScreen(Screen parent) {
        super(Component.literal("Occupied towns"));
        this.parent = parent;
    }

    @Override public boolean isPauseScreen() { return false; }

    private int h() { return Math.min(height - 6, 250); }
    private int x0() { return (width - W) / 2; }
    private int y0() { return (height - h()) / 2; }

    private static WorldSnapshot s() { return ClientState.snapshot; }

    private static String town(UUID id) { return ClientTowns.towns().stream().filter(t -> t.id().equals(id)).map(TownRecord::name).findFirst().orElse("A town"); }

    private static String nation(UUID id) { Nation n = s().nations.get(id); return n == null ? "?" : n.name; }

    /** the towns shown: those we hold first, then ours in enemy hands */
    private static List<Occupation> list() {
        Nation m = ClientState.myNation();
        List<Occupation> l = new ArrayList<>();
        if (m == null) return l;
        for (Occupation o : s().occupations.values()) if (o.by.equals(m.id)) l.add(o);
        for (Occupation o : s().occupations.values()) if (o.owner.equals(m.id)) l.add(o);
        return l;
    }

    /** the nations at war with ours whose every town is occupied, mostly by us */
    private static List<Nation> beaten() {
        Nation m = ClientState.myNation();
        List<Nation> l = new ArrayList<>();
        if (m == null) return l;
        for (Nation n : s().nations.values()) {
            if (n.heldWhole <= 0 || s().relation(n.id, m.id) != Relation.WAR) continue;
            if (m.id.equals(Occupation.wholly(ClientTowns.towns().stream().filter(t -> n.id.equals(t.nation())).toList(), s()))) l.add(n);
        }
        return l;
    }

    private void send(Occupation.Op op, UUID target, String arg) {
        PacketDistributor.sendToServer(new OctoNetwork.OccupationOp(op.ordinal(), target == null ? "" : target.toString(), arg));
    }

    @Override
    protected void init() {
        seen = ClientState.version;
        Nation m = ClientState.myNation();
        boolean leader = ClientState.may(dev.octocraft.world.Council.Power.ARMY);
        int x = x0() + 8, y = y0() + 20, right = x0() + 150;
        List<Occupation> all = list();
        if (pick == null || all.stream().noneMatch(o -> o.town.equals(pick))) pick = all.isEmpty() ? null : all.getFirst().town;
        int rows = Math.max(1, (h() - 92) / 17);
        scroll = Math.max(0, Math.min(scroll, all.size() - rows));
        for (int i = scroll; i < Math.min(all.size(), scroll + rows); i++) {
            Occupation o = all.get(i);
            boolean ours = m != null && o.by.equals(m.id);
            Button b = addRenderableWidget(Theme.button(Component.literal(dev.octocraft.client.army.MapKeys.ellipsis(font, (ours ? "" : "! ") + town(o.town), 120)), q -> { pick = o.town; rebuildWidgets(); })
                    .bounds(x, y + 12 + (i - scroll) * 17, 130, 15).tooltip(Tooltip.create(Component.literal(ours ? "Held by our troops; belongs to " + nation(o.owner) : "Ours, held by " + nation(o.by)))).build());
            b.active = !o.town.equals(pick);
        }
        Occupation o = pick == null ? null : s().occupations.get(pick);
        if (o != null && m != null && o.by.equals(m.id)) {
            int by = y + 88;
            for (Occupation.Policy p : Occupation.Policy.values()) {
                boolean grave = p == Occupation.Policy.PILLAGE || p == Occupation.Policy.MASSACRE;
                int cost = p == Occupation.Policy.PILLAGE ? Occupation.PILLAGE_PP : p == Occupation.Policy.MASSACRE ? Occupation.MASSACRE_PP : 0;
                Button b = addRenderableWidget(Theme.button(Component.literal((o.policy == p ? "» " : "") + p.title + (cost > 0 ? " (" + cost + " political power)" : "")), q -> {
                    if (!grave) send(Occupation.Op.POLICY, o.town, p.name());
                    else minecraft.setScreen(new ConfirmScreen(yes -> { if (yes) send(Occupation.Op.POLICY, o.town, p.name()); minecraft.setScreen(this); },
                            Component.literal(p.title + ": " + town(o.town) + "?"), Component.literal(p.what)));
                }).bounds(right, by, 242, 15).tooltip(Tooltip.create(Component.literal(p.what))).build());
                b.active = leader && (grave ? m.politicalPower >= cost : o.policy != p);
                by += 17;
            }
            String no = minecraft.level == null ? "" : Occupation.cannotClaim(s(), m, o.town, ClientTowns.towns(), minecraft.level.getGameTime());
            addRenderableWidget(Theme.button(Component.literal("Claim it as ours (" + Occupation.CLAIM_PP + " power)"), q -> minecraft.setScreen(new ConfirmScreen(yes -> { if (yes) send(Occupation.Op.CLAIM, o.town, ""); minecraft.setScreen(this); },
                    Component.literal("Claim " + town(o.town) + "?"), Component.literal("It becomes one of your towns for good, with its land, people, buildings and stores. The war goes on, and its old nation can try to take it back."))))
                    .bounds(right, by, 150, 15).tooltip(Tooltip.create(Component.literal(no != null ? no
                            : "It becomes one of your towns for good, with its land, people, buildings and stores. The war goes on"))).build()).active = leader && no == null;
            addRenderableWidget(Theme.button(Component.literal("Give it back"), q -> send(Occupation.Op.LEAVE, o.town, "")).bounds(right + 154, by, 88, 15)
                    .tooltip(Tooltip.create(Component.literal("Ends the occupation. Your troops can stay or go, the war goes on"))).build()).active = leader;
        }
        int by = y0() + h() - 46;
        for (Nation n : beaten()) {                                            // one at a time: the next when this one is settled
            long left = Occupation.DICTATE_AFTER - (minecraft.level == null ? 0 : minecraft.level.getGameTime() - n.heldWhole);
            String[][] terms = {{"SUBJECT", "Subject", "It becomes your subject and keeps its land"}, {"TOWNS", "Half", "You take half its towns; it keeps its capital"},
                    {"CAPITAL", "Capital", "You take half its towns, its capital first. Its capital moves to the largest town it has left"},
                    {"ANNEX", "Annex", "You take everything: towns, land and treasury. Its forces are disbanded and the nation is no more"}, {"LEAVE", "Leave", "It keeps all its land"}};
            int bx = right;
            for (String[] t : terms) {
                Button b = addRenderableWidget(Theme.button(Component.literal(t[1]), q -> {
                    if (!t[0].equals("ANNEX")) send(Occupation.Op.DICTATE, n.id, t[0]);
                    else minecraft.setScreen(new ConfirmScreen(yes -> { if (yes) send(Occupation.Op.DICTATE, n.id, t[0]); minecraft.setScreen(this); },
                            Component.literal("Annex " + n.name + "?"), Component.literal(t[2] + ".")));
                }).bounds(bx, by, 47, 15)
                        .tooltip(Tooltip.create(Component.literal(left > 0 ? "It must be held whole for a day: " + Math.max(1, left / 1200) + " more minutes"
                                : t[2] + ". Peace at once"))).build());
                b.active = leader && left <= 0;
                bx += 49;
            }
            break;
        }
        if (m != null) {
            List<dev.octocraft.client.ui.Choice<Occupation.Policy>> l = new ArrayList<>();
            String[] what = {"The people live on there under your rule, and the village becomes your town", "The village becomes your town and its people live on there; its stores go with the troops (and half its people, under the slavery law)",
                    "As requisition: the stores are taken", "The people are killed and you hold an empty village. An atrocity: the same lasting price as in a nation's town"};
            for (Occupation.Policy p : Occupation.Policy.values())
                if (p != Occupation.Policy.PILLAGE) l.add(new dev.octocraft.client.ui.Choice<>(p, p.title, true, what[p.ordinal()]));
            var d = addRenderableWidget(new dev.octocraft.client.ui.Dropdown<>(x + 58, y0() + h() - 22, 260, 16, "Native villages taken", l,
                    m.villagePolicy, v -> send(Occupation.Op.VILLAGES, null, v.name())));
            d.setTooltip(Tooltip.create(Component.literal("The standing order for native villages your troops take")));
            d.active = leader;
        }
        addRenderableWidget(Theme.button(Component.translatable("gui.back"), b -> onClose()).bounds(x, y0() + h() - 22, 50, 16).build());
    }

    @Override
    public void tick() { if (seen != ClientState.version || minecraft.level != null && minecraft.level.getGameTime() % 200 == 0) rebuildWidgets(); }

    @Override
    public boolean mouseScrolled(double mx, double my, double dx, double dy) { scroll -= (int) Math.signum(dy); rebuildWidgets(); return true; }

    @Override
    public void renderBackground(GuiGraphics g, int mx, int my, float pt) { g.fill(0, 0, width, height, 0x50000000); }

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        renderBackground(g, mx, my, pt);
        int x = x0(), y = y0(), right = x + 150;
        Theme.panel(g, x, y, x + W, y + h());
        Theme.header(g, x, y, x + W, getTitle().getString());
        Nation m = ClientState.myNation();
        List<Occupation> all = list();
        g.drawString(font, "Towns (! ours)", x + 8, y + 20, Theme.KHAKI, false);
        Occupation o = pick == null ? null : s().occupations.get(pick);
        int ly = y + 20;
        if (all.isEmpty()) {
            for (var line : font.split(Component.literal("No town is occupied. Troops that hold an enemy town for " + Occupation.TAKE_SECONDS
                    + " seconds with none of its defenders near occupy it; you then choose how it is treated."), 242)) { g.drawString(font, line, right, ly, Theme.PAPER, false); ly += 11; }
        } else if (o != null && m != null) {
            boolean ours = o.by.equals(m.id);
            g.drawString(font, town(o.town) + (ours ? " of " + nation(o.owner) : ", held by " + nation(o.by)), right, ly, Theme.BRASS, false);
            ly += 13;
            g.drawString(font, o.people + " people. " + o.policy.title + ".", right, ly, Theme.PAPER, false);
            ly += 11;
            boolean thin = o.garrison < o.needed;
            g.drawString(font, "Garrison " + o.garrison + " men, " + o.needed + " needed" + (ours && thin ? ": a rising threatens" : ""), right, ly, thin == ours ? 0xFFC8553D : 0xFF9FBF6A, false);
            ly += 11;
            g.drawString(font, "Resistance " + (int) o.resistance, right, ly, Theme.PAPER, false);
            g.fill(right + 90, ly + 1, right + 242, ly + 7, 0xFF3A2B1E);
            g.fill(right + 90, ly + 1, right + 90 + (int) (152 * o.resistance / 100), ly + 7, o.resistance >= 60 ? 0xFFC8553D : Theme.BRASS);
            ly += 11;
            g.drawString(font, "So far: " + o.goods + " goods taken, " + o.fled + " fled, " + o.killed + " dead", right, ly, Theme.KHAKI, false);
            ly += 13;
            if (!ours) for (var line : font.split(Component.literal("Bring troops into the town and drive the enemy out: after " + Occupation.FREE_SECONDS
                    + " seconds it is free. Until then its taxes, recruits and stores are out of your hands."), 242)) { g.drawString(font, line, right, ly, Theme.PAPER, false); ly += 11; }
        }
        for (Nation n : beaten()) {
            g.drawString(font, n.name + " is occupied whole: dictate the peace", right, y + h() - 57, Theme.BRASS, false);
            break;
        }
        if (m != null) {
            double lost = Occupation.share(s(), m);
            if (lost > 0) Theme.line(g, font, Math.round(lost * 100) + "% of our people are occupied", 136, x + 8, y + h() - 57, 0xFFC8553D, false);
            if (Occupation.outcast(m)) g.drawString(font, "Outcast for " + Math.max(1, m.outcastLeft / 24000) + " more days", x + 8, y + h() - 45, 0xFFC8553D, false);
        }
        for (var w : renderables) w.render(g, mx, my, pt);
    }

    @Override
    public void onClose() { minecraft.setScreen(parent); }
}
