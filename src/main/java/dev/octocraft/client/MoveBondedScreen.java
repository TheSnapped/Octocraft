package dev.octocraft.client;

import dev.octocraft.network.OctoNetwork;
import dev.octocraft.town.TownState;
import dev.octocraft.world.Nation;
import dev.octocraft.world.SettlementService;
import dev.octocraft.world.TownRecord;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * "Move bonded workers" (world/BondedTrade#move): N of a town's bonded workers are taken to another of the nation's
 * towns, overland or by ship like settlers, and are put to work there when they arrive. Only under the slavery law.
 */
public class MoveBondedScreen extends Screen implements StrategicUi {
    private static final int W = 320, H = 130;
    private final Screen parent;
    private UUID source, dest;
    private static String count = "10";
    private EditBox countBox;

    public MoveBondedScreen(Screen parent, UUID source) {
        super(Component.literal("Move bonded workers"));
        this.parent = parent;
        this.source = source;
    }

    @Override
    public boolean isPauseScreen() { return false; }

    private List<TownRecord> myTowns() {
        List<TownRecord> out = new ArrayList<>();
        Nation n = ClientState.myNation();
        if (n == null) return out;
        for (TownRecord t : ClientTowns.towns()) if (n.id.equals(t.nation())) out.add(t);
        out.sort(Comparator.comparing(TownRecord::name));
        return out;
    }

    static int bonded(UUID town) {
        TownState st = town == null ? null : ClientTowns.state(town);
        if (st == null) return 0;
        return Math.max(st.enslaved, st.stats == null ? 0 : st.stats.enslaved);
    }

    private int left() { return (width - W) / 2; }

    private int top() { return Math.max(4, (height - H) / 2); }

    @Override
    protected void init() {
        int x = left(), y = top();
        List<TownRecord> towns = myTowns();
        if (dest == null || dest.equals(source))
            dest = towns.stream().map(TownRecord::id).filter(id -> !id.equals(source)).findFirst().orElse(null);
        String srcName = source == null ? "-" : ClientTowns.town(source).map(TownRecord::name).orElse("-");
        String dstName = dest == null ? "-" : ClientTowns.town(dest).map(TownRecord::name).orElse("-");
        addRenderableWidget(Dropdown.button(Component.literal("From: " + srcName),
                () -> towns.stream().map(t -> new Dropdown.Choice<>(t.id(), t.name() + " (" + bonded(t.id()) + " bonded)")).toList(),
                source, id -> { keep(); source = id; rebuildWidgets(); }).bounds(x + 8, y + 22, 200, 18).build());
        addRenderableWidget(Dropdown.button(Component.literal("To: " + dstName),
                () -> towns.stream().filter(t -> !t.id().equals(source)).map(t -> new Dropdown.Choice<>(t.id(), t.name())).toList(),
                dest, id -> { keep(); dest = id; rebuildWidgets(); }).bounds(x + 8, y + 44, 200, 18).build());
        countBox = new EditBox(font, x + 260, y + 22, 52, 18, Component.empty());
        countBox.setValue(count);
        countBox.setFilter(s -> s.matches("\\d{0,4}"));
        addRenderableWidget(countBox);
        Nation n = ClientState.myNation();
        String why = dev.octocraft.world.BondedTrade.cannotTrade(n);
        Button send = Theme.button(Component.literal("Move them"), b -> {
            keep();
            PacketDistributor.sendToServer(new OctoNetwork.TownOp(SettlementService.Op.MOVE_BONDED.ordinal(),
                    source + "|" + dest + "|" + parse(count)));
            onClose();
        }).bounds(x + W / 2 + 2, y + H - 26, 90, 18).build();
        send.active = source != null && dest != null && ClientState.may(dev.octocraft.world.Council.Power.TOWNS) && why == null;
        if (why != null) send.setTooltip(net.minecraft.client.gui.components.Tooltip.create(Component.literal(why + ".")));
        addRenderableWidget(send);
        addRenderableWidget(Theme.button(Component.translatable("gui.back"), b -> onClose()).bounds(x + W / 2 - 92, y + H - 26, 90, 18).build());
    }

    private void keep() {
        if (countBox != null) count = countBox.getValue();
    }

    private static int parse(String s) {
        try { return Integer.parseInt(s.trim()); } catch (NumberFormatException e) { return 0; }
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        renderBackground(g, mouseX, mouseY, partialTick);
        int x = left(), y = top();
        Theme.panel(g, x, y, x + W, y + H);
        g.drawString(font, title, x + 8, y + 7, Theme.BRASS);
        g.drawString(font, "People:", x + 216, y + 27, Theme.KHAKI);
        int n = parse(countBox == null ? count : countBox.getValue()), have = bonded(source);
        g.drawString(font, have + " bonded in the town; " + n + " to move", x + 8, y + 70, n >= 1 && n <= have ? Theme.GREEN : Theme.AMBER);
        g.drawString(font, "They go overland, or by ship from a port, and work where they arrive.", x + 8, y + 82, Theme.DIM);
        if (!ClientState.may(dev.octocraft.world.Council.Power.TOWNS)) g.drawString(font, "Only the nation's leader moves them.", x + 8, y + 94, Theme.RED);
        for (var w : renderables) w.render(g, mouseX, mouseY, partialTick);
        Dropdown.renderOpen(g, mouseX, mouseY);
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (Dropdown.clicked(mx, my)) return true;
        return super.mouseClicked(mx, my, button);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double sx, double sy) {
        if (Dropdown.scrolled(mx, my, sy)) return true;
        return super.mouseScrolled(mx, my, sx, sy);
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (Dropdown.keyPressed(key)) return true;
        return super.keyPressed(key, scan, mods);
    }

    @Override
    public void onClose() {
        Dropdown.close();
        minecraft.setScreen(parent);
    }
}
