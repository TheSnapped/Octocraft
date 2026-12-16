package dev.octocraft.client;

import dev.octocraft.network.OctoNetwork;
import dev.octocraft.world.Culture;
import dev.octocraft.world.Faction;
import dev.octocraft.world.Nation;
import dev.octocraft.world.WorldSnapshot;
import dev.octocraft.world.law.LawCategory;
import dev.octocraft.world.law.LawLevel;
import dev.octocraft.world.law.LawService;
import dev.octocraft.world.law.Laws;
import dev.octocraft.world.law.Mod;
import java.util.List;
import java.util.Map;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.neoforged.neoforge.network.PacketDistributor;

/** National and faction laws: pick a category on the left, enact a level on the right. */
public class LawScreen extends Screen implements StrategicUi {
    private static final int ROWS = 11;       // a law with more levels than this shows them in two columns
    private int W = 580;
    private int H = 280;                      // as tall as the longer column needs, see init()
    private static final int GOLD = Theme.BRASS, TEXT = Theme.PAPER, DIM = Theme.DIM;

    private final Screen parent;
    private static boolean factionTab;
    private static String selected = Laws.CONSCRIPTION.id;
    private int seenVersion;

    public LawScreen(Screen parent) {
        super(Component.translatable("ui.octocraft.laws"));
        this.parent = parent;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    private static int rows(Nation n, LawCategory c) {
        return (int) c.levels.stream().filter(l -> LawService.visibleTo(n, l)).count();
    }

    private int left() {
        return (width - W) / 2;
    }

    private int top() {
        return (height - H) / 2;
    }

    @Override
    protected void init() {
        seenVersion = ClientState.version;
        H = Math.min(height - 8, 62 + 21 * Math.max(Laws.NATIONAL.size(), Laws.FACTION.size()) + 30);
        Nation n = ClientState.myNation();
        if (n == null) return;
        int most = 0;                                                   // one size for every law, so nothing moves from one to the next
        for (LawCategory c : Laws.NATIONAL) { int k = rows(n, c); most = Math.max(most, k > ROWS ? (k + 1) / 2 : k); }
        W = Math.min(width - 8, 580);
        H = Math.min(height - 8, Math.max(H, 62 + 20 * most + 30));
        WorldSnapshot s = ClientState.snapshot;
        Faction f = s.factionOf(n.id);
        if (f == null) factionTab = false;
        int x = left(), y = top();                                      // (after W and H are known)

        addRenderableWidget(dev.octocraft.client.Theme.button(tab("ui.octocraft.laws.national", !factionTab), b -> { factionTab = false; pickFirst(); rebuildWidgets(); })
                .bounds(x + 8, y + 40, 90, 16).build());
        Button ft = addRenderableWidget(dev.octocraft.client.Theme.button(tab("ui.octocraft.laws.faction", factionTab), b -> { factionTab = true; pickFirst(); rebuildWidgets(); })
                .bounds(x + 102, y + 40, 90, 16).build());
        ft.active = f != null;
        if (f == null) ft.setTooltip(Tooltip.create(Component.translatable("law.octocraft.req.no_faction")));

        List<LawCategory> cats = factionTab ? Laws.FACTION : Laws.NATIONAL;
        if (cats.stream().noneMatch(c -> c.id.equals(selected))) selected = cats.get(0).id;
        int cy = y + 62, step = Math.max(16, Math.min(21, (H - 62 - 28) / Math.max(1, cats.size())));
        for (LawCategory c : cats) {
            Component label = c.id.equals(selected) ? Component.literal("» ").append(c.title()) : c.title();
            addRenderableWidget(dev.octocraft.client.Theme.button(label, b -> { selected = c.id; rebuildWidgets(); })
                    .bounds(x + 8, cy, 120, Math.min(18, step - 1)).tooltip(Tooltip.create(c.description())).build());
            cy += step;
        }

        // levels of the selected category
        LawCategory cat = Laws.category(selected);
        Map<String, String> laws = factionTab && f != null ? f.laws : n.laws;
        Map<String, Nation.Pending> pending = factionTab && f != null ? f.pending : n.pending;
        LawLevel cur = LawService.current(laws, cat);
        Nation.Pending pen = pending.get(cat.id);
        boolean canAct = ClientState.may(dev.octocraft.world.Council.Power.LAWS) && (!factionTab || (f != null && f.leader.equals(n.id)));
        int ly = y + 62;
        int columns = rows(n, cat) > ROWS ? 2 : 1, each = Math.max(1, (rows(n, cat) + columns - 1) / columns);
        int high = Math.max(14, Math.min(20, (H - 62 - 28) / each)), at = 0;
        int lw = (W - 148 - 4 * (columns - 1)) / columns;
        for (LawLevel l : cat.levels) {
            if (!LawService.visibleTo(n, l)) continue;
            MutableComponent label = Component.empty();
            if (l == cur && LawService.rests(s, n, l)) label.append(Component.literal("(rests) ").withStyle(ChatFormatting.GRAY));
            else if (l == cur) label.append(Component.literal("✔ ").withStyle(ChatFormatting.GREEN));
            else if (pen != null && pen.level().equals(l.id)) label.append(Component.literal("⌛ ").withStyle(ChatFormatting.YELLOW));
            label.append(l.title());
            if (l.culture != null || l.government != null) label.append(Component.literal(" ★").withStyle(ChatFormatting.GOLD));
            if (l != cur) label.append(Component.literal("  " + LawService.cost(n, l) + " PP").withStyle(ChatFormatting.GRAY));
            Component why = LawService.blocker(s, n, l);
            Button b = addRenderableWidget(dev.octocraft.client.Theme.button(label,
                            btn -> PacketDistributor.sendToServer(new OctoNetwork.SetLaw(cat.id, l.id)))
                    .bounds(x + 140 + at / each * (lw + 4), ly + at % each * high, lw, high - 2).tooltip(Tooltip.create(details(l, why, l == cur && LawService.rests(s, n, l)))).build());
            b.active = canAct && why == null;
            at++;
        }

        addRenderableWidget(dev.octocraft.client.Theme.button(Component.translatable("gui.back"), b -> onClose())
                .bounds(x + Theme.PAD, y + H - 24, 60, 18).build());
    }

    private static Component tab(String key, boolean on) {
        return on ? Component.literal("» ").append(Component.translatable(key)) : Component.translatable(key);
    }

    private void pickFirst() {
        selected = (factionTab ? Laws.FACTION : Laws.NATIONAL).get(0).id;
    }

    /** tooltip: description, modifiers, requirements and why it's blocked */
    private static Component details(LawLevel l, Component why, boolean rests) {
        MutableComponent c = Component.empty().append(l.title().copy().withStyle(ChatFormatting.GOLD)).append("\n");
        c.append(l.description().copy().withStyle(ChatFormatting.GRAY));
        if (rests) c.append("\n").append(Component.literal("It rests: your nation may not use it now, and the usual law stands in for it").withStyle(ChatFormatting.YELLOW));
        if (l.mods.isEmpty()) c.append("\n").append(Component.translatable("law.octocraft.no_effects").withStyle(ChatFormatting.GRAY));
        for (Map.Entry<Mod, Double> e : l.mods.entrySet()) c.append("\n").append(e.getKey().describe(e.getValue()));
        if (l.culture != null) c.append("\n").append(Component.translatable("law.octocraft.culture_unique",
                Culture.byId(l.culture).title()).withStyle(ChatFormatting.GOLD));
        if (l.government != null) c.append("\n").append(Component.translatable("law.octocraft.req.government",
                Component.translatable("law.octocraft." + l.government)).withStyle(ChatFormatting.GOLD));
        if (l.minWarSupport > 0) c.append("\n").append(Component.translatable("law.octocraft.req.war_support",
                Math.round(l.minWarSupport * 100)).withStyle(ChatFormatting.GRAY));
        if (l.needsWar) c.append("\n").append(Component.translatable("law.octocraft.req.war").withStyle(ChatFormatting.GRAY));
        if (l.needsPeace) c.append("\n").append(Component.translatable("law.octocraft.req.peace").withStyle(ChatFormatting.GRAY));
        if (l.minFactionMembers > 0) c.append("\n").append(Component.translatable("law.octocraft.req.members",
                l.minFactionMembers).withStyle(ChatFormatting.GRAY));
        if (why != null) c.append("\n").append(why.copy().withStyle(ChatFormatting.RED));
        return c;
    }

    @Override
    public void tick() {
        if (seenVersion != ClientState.version) rebuildWidgets();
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
        Nation n = ClientState.myNation();
        if (n == null) {
            g.drawCenteredString(font, Component.translatable("ui.octocraft.no_nation"), width / 2, y + 20, TEXT);
            for (var w : renderables) w.render(g, mouseX, mouseY, partialTick);
            return;
        }
        WorldSnapshot s = ClientState.snapshot;
        g.drawString(font, title, x + 8, y + 7, GOLD);
        // the treasury (top right): coins, taxes and spending a day; red when the bills go unpaid
        Component tr = Component.translatable("ui.octocraft.laws.treasury", (int) n.treasury, Math.round(n.income), Math.round(n.spending));
        g.drawString(font, tr, x + W - 8 - font.width(tr), y + 7, n.unpaid ? 0xFFD0503C : TEXT);
        dev.octocraft.client.ui.Tips.region(mouseX, mouseY, x + W - 8 - font.width(tr), y + 6, font.width(tr), 10,
                "Coins in the treasury. Taxes come in from the towns each day; spending is the army's pay, upkeep and laws."
                        + " If it runs dry the bills go unpaid: stability falls and the towns grow unhappy");
        if (n.unpaid) {
            Component up = Component.translatable("ui.octocraft.laws.unpaid");
            g.drawString(font, up, x + W - 8 - font.width(up), y + 19, 0xFFD0503C);
        }
        // national summary
        String gov = Component.translatable("law.octocraft." + LawService.governmentId(s, n)).getString();
        g.drawString(font, Component.translatable("ui.octocraft.laws.summary",
                (int) n.politicalPower, String.format("%.1f", LawService.ppPerDay(s, n)),
                Math.round(LawService.stability(s, n) * 100), Math.round(LawService.warSupport(s, n) * 100)), x + 8, y + 19, TEXT);
        dev.octocraft.client.ui.Tips.region(mouseX, mouseY, x + 8, y + 18, W - 16, 10,
                "Political power: spent to change laws, gained each day.\nStability: how content the nation is; low stability slows"
                        + " work and growth.\nWar support: how willing the people are to fight; it limits harsh war laws");
        Component about = Component.translatable("ui.octocraft.laws.summary2", gov, Culture.byId(n.culture).title(),
                String.format("%.1f", LawService.modifier(s, n, Mod.RECRUITABLE) * 100));
        g.drawString(font, about, x + 8, y + 29, DIM);
        if (!n.landmarks.isEmpty()) {                                  // the nation's landmark (world/Landmarks)
            String lm = dev.octocraft.client.army.MapKeys.ellipsis(font, "Landmark: " + dev.octocraft.world.Landmarks.describe(n, dev.octocraft.town.BuildingTypes.client()), W - 28 - font.width(about));
            g.drawString(font, lm, x + W - 8 - font.width(lm), y + 29, GOLD);
        }
        dev.octocraft.client.ui.Tips.region(mouseX, mouseY, x + 8, y + 28, W - 16, 10,
                "Government (set by the laws), culture, and the share of the people who may be raised as soldiers (Conscription)");

        // selected category info + pending countdown
        LawCategory cat = Laws.category(selected);
        Faction f = s.factionOf(n.id);
        Map<String, Nation.Pending> pending = factionTab && f != null ? f.pending : n.pending;
        g.drawString(font, cat.title(), x + 200, y + 44, GOLD);
        Nation.Pending pen = pending.get(cat.id);
        if (pen != null) {
            double days = Math.max(0, (pen.readyAt() - s.gameTime) / (double) LawService.DAY);
            LawLevel l = cat.level(pen.level());
            g.drawString(font, Component.translatable("ui.octocraft.laws.enacting", l == null ? "?" : l.title(),
                    String.format("%.1f", days)), x + 140, y + H - 20, 0xFFE0D060);
        } else if (cat.budget) {
            g.drawString(font, Component.translatable("ui.octocraft.laws.budget"), x + 140, y + H - 20, DIM);
        }
        if (factionTab && f != null) {
            Nation lead = s.nations.get(f.leader);
            g.drawString(font, Component.translatable("ui.octocraft.laws.faction_info", f.name, f.members.size(),
                    lead == null ? "?" : lead.name), x + Theme.PAD + 64, y + H - 20, DIM);      // right of Back
        }
        for (var w : renderables) w.render(g, mouseX, mouseY, partialTick);
    }

    @Override
    public void onClose() {
        minecraft.setScreen(parent);
    }
}
