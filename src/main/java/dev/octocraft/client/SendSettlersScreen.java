package dev.octocraft.client;

import dev.octocraft.network.OctoNetwork;
import dev.octocraft.town.Defs;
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
 * "Send settlers": N people (at least {@link SettlementService#MIN_SETTLERS}, the town keeping
 * {@link SettlementService#MIN_LEFT_BEHIND}) and the building supplies for them leave one of the nation's towns to found
 * a settlement at a chosen spot. Over the sea they go by ship from the town's port. The Town Charter does the same with
 * the standard party of {@link SettlementService#SETTLERS} from the nearest town.
 */
public class SendSettlersScreen extends Screen implements StrategicUi {
    private static final int W = 320, H = 196;
    private final Screen parent;
    private UUID source;
    private static String count = "8", name = "";
    private String xText, zText;
    private EditBox countBox, xBox, zBox, nameBox;

    public SendSettlersScreen(Screen parent, UUID source) {
        super(Component.literal("Send settlers"));
        this.parent = parent;
        this.source = source;
    }

    /** with the site already chosen (a spot on a map): from {@code source}, or the nation's town nearest to it */
    public SendSettlersScreen(Screen parent, UUID source, int x, int z) {
        this(parent, source);
        xText = Integer.toString(x);
        zText = Integer.toString(z);
        if (source == null) this.source = myTowns().stream().min(Comparator.comparingDouble(t ->
                Math.pow(t.centre().getX() - x, 2) + Math.pow(t.centre().getZ() - z, 2))).map(TownRecord::id).orElse(null);
    }

    /** the world map opens to pick the site with a click, then this screen comes back with it filled in */
    private void pickOnMap() {
        keep();
        TownRecord src = source == null ? null : ClientTowns.town(source).orElse(null);
        dev.octocraft.client.worldmap.WorldMapScreen.pickSite(this, src, (x, z) -> {
            xText = Integer.toString(x);
            zText = Integer.toString(z);
        });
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

    private int left() { return (width - W) / 2; }

    private int top() { return Math.max(4, (height - H) / 2); }

    private void keep() {
        if (countBox != null) count = countBox.getValue();
        if (xBox != null) xText = xBox.getValue();
        if (zBox != null) zText = zBox.getValue();
        if (nameBox != null) name = nameBox.getValue();
    }

    @Override
    protected void init() {
        if (xText == null) {                                            // where the player stands, to start with
            xText = Integer.toString(minecraft.player.getBlockX());
            zText = Integer.toString(minecraft.player.getBlockZ());
        }
        int x = left(), y = top();
        List<TownRecord> towns = myTowns();
        if (source == null && !towns.isEmpty()) source = towns.get(0).id();
        String srcName = source == null ? "-" : ClientTowns.town(source).map(TownRecord::name).orElse("-");
        addRenderableWidget(Dropdown.button(Component.literal("From: " + srcName),
                () -> towns.stream().map(t -> {
                    TownState st = ClientTowns.state(t.id());
                    return new Dropdown.Choice<>(t.id(), t.name() + (st == null ? "" : " (" + st.population + " people)"));
                }).toList(), source, id -> { keep(); source = id; rebuildWidgets(); }).bounds(x + 8, y + 22, 200, 18).build());
        countBox = box(x + 260, y + 22, 52, count, "\\d{0,3}");
        countBox.setTooltip(net.minecraft.client.gui.components.Tooltip.create(Component.literal("How many people go: at least " + SettlementService.MIN_SETTLERS + ", and " + SettlementService.MIN_LEFT_BEHIND + " must stay behind")));
        xBox = box(x + 60, y + 48, 60, xText, "-?\\d{0,8}");
        zBox = box(x + 150, y + 48, 60, zText, "-?\\d{0,8}");
        addRenderableWidget(Theme.button(Component.literal("Here"), b -> {
            xBox.setValue(Integer.toString(minecraft.player.getBlockX()));
            zBox.setValue(Integer.toString(minecraft.player.getBlockZ()));
        }).bounds(x + 216, y + 48, 40, 18).tooltip(net.minecraft.client.gui.components.Tooltip.create(Component.literal("Where you stand now"))).build());
        addRenderableWidget(Theme.button(Component.literal("Map…"), b -> pickOnMap()).bounds(x + 260, y + 48, 52, 18)
                .tooltip(net.minecraft.client.gui.components.Tooltip.create(Component.literal("Pick the site on the world map"))).build());
        nameBox = new EditBox(font, x + 60, y + 74, 160, 18, Component.literal("name"));
        nameBox.setMaxLength(32);
        nameBox.setValue(name);
        nameBox.setHint(Component.literal("empty = a random name"));
        addRenderableWidget(nameBox);
        send = Theme.button(Component.literal("Send settlers"), b -> send()).bounds(x + W / 2 + 2, y + H - 26, 90, 18).build();
        send.active = source != null && ClientState.may(dev.octocraft.world.Council.Power.TOWNS);
        send.setTooltip(net.minecraft.client.gui.components.Tooltip.create(Component.literal("" + (send.active ? "Enter: send them · Esc: back" : source == null ? "You have no town to send from" : "Only the nation's leader sends settlers") + "")));
        addRenderableWidget(send);
        addRenderableWidget(Theme.button(Component.translatable("gui.back"), b -> onClose()).bounds(x + W / 2 - 92, y + H - 26, 90, 18).build());
    }

    private Button send;

    private void send() {
        keep();
        int n = parse(count), sx = parse(xText), sz = parse(zText);
        PacketDistributor.sendToServer(new OctoNetwork.TownOp(SettlementService.Op.SEND_SETTLERS.ordinal(),
                source + "|" + n + "|" + sx + "|" + sz + "|" + name.replace("|", "")));
        onClose();
    }

    private EditBox box(int x, int y, int w, String value, String filter) {
        EditBox b = new EditBox(font, x, y, w, 18, Component.empty());
        b.setValue(value == null ? "" : value);
        b.setFilter(s -> s.matches(filter));
        addRenderableWidget(b);
        return b;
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
        g.drawString(font, "Settlers:", x + 214, y + 27, Theme.KHAKI);
        g.drawString(font, "Site X:", x + 8, y + 53, Theme.KHAKI);
        g.drawString(font, "Z:", x + 134, y + 53, Theme.KHAKI);
        g.drawString(font, "Name:", x + 8, y + 79, Theme.KHAKI);
        // what the town can spare and what the party takes
        int n = parse(countBox == null ? count : countBox.getValue());
        TownState st = source == null ? null : ClientTowns.state(source);
        int ly = y + 102;
        if (st != null) {
            int most = Math.max(0, st.population - SettlementService.MIN_LEFT_BEHIND);
            boolean okPeople = n >= SettlementService.MIN_SETTLERS && n <= most;
            g.drawString(font, "People: " + st.population + " in town, up to " + most + " can go (at least "
                    + SettlementService.MIN_SETTLERS + ", " + SettlementService.MIN_LEFT_BEHIND + " stay)", x + 8, ly, okPeople ? Theme.GREEN : Theme.AMBER);
            ly += 12;
            StringBuilder sb = new StringBuilder("Supplies: ");
            boolean okSupplies = true;
            for (var e : SettlementService.supplies(Math.max(1, n), ClientState.myNation()).entrySet()) {
                Defs.Supply sup = Defs.SUPPLIES.client().get(e.getKey());
                int have = sup == null ? 0 : st.supply(sup);
                okSupplies &= have >= e.getValue();
                sb.append(sup == null ? e.getKey() : sup.name()).append(' ').append(have).append('/').append(e.getValue()).append("  ");
            }
            g.drawString(font, font.plainSubstrByWidth(sb.toString(), W - 16), x + 8, ly, okSupplies ? Theme.GREEN : Theme.AMBER);
            dev.octocraft.client.ui.Tips.region(mouseX, mouseY, x + 8, ly - 1, W - 16, 10, "Building supplies the party takes (in town / needed): "
                    + sb.toString().substring(10).strip());
            ly += 12;
        }
        TownRecord src = source == null ? null : ClientTowns.town(source).orElse(null);
        if (src != null) {
            int d = (int) Math.hypot(parse(xBox == null ? xText : xBox.getValue()) - src.centre().getX(),
                    parse(zBox == null ? zText : zBox.getValue()) - src.centre().getZ());
            g.drawString(font, d + " blocks from " + src.name(), x + 8, ly, Theme.DIM);
            ly += 12;
            g.drawString(font, "Across the sea they sail from its port.", x + 8, ly, Theme.DIM);
            ly += 12;
        }
        if (!ClientState.may(dev.octocraft.world.Council.Power.TOWNS)) g.drawString(font, "Only the nation's leader sends settlers.", x + 8, ly, Theme.RED);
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
        if ((key == org.lwjgl.glfw.GLFW.GLFW_KEY_ENTER || key == org.lwjgl.glfw.GLFW.GLFW_KEY_KP_ENTER) && send != null && send.active) {
            send();
            return true;
        }
        return super.keyPressed(key, scan, mods);
    }

    @Override
    public void onClose() {
        Dropdown.close();
        minecraft.setScreen(parent);
    }
}
