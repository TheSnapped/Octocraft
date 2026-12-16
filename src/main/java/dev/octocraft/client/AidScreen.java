package dev.octocraft.client;

import dev.octocraft.network.OctoNetwork;
import dev.octocraft.town.TownState;
import dev.octocraft.world.Nation;
import dev.octocraft.world.SettlementService;
import dev.octocraft.world.StateAi;
import dev.octocraft.world.TownRecord;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

/** settlers and goods from one of our towns to one of an AI-led state's (world.StateAi#aid): they travel there by road or sea */
public class AidScreen extends Screen {
    private static final int W = 300, H = 132;
    private final Screen parent;
    private final UUID state;
    private UUID from, to;
    private String people = "10", goods = "200";
    private EditBox peopleBox, goodsBox;

    public AidScreen(Screen parent, UUID state) {
        super(Component.literal("Send settlers and goods"));
        this.parent = parent;
        this.state = state;
    }

    private static List<TownRecord> towns(UUID nation) {
        return ClientTowns.towns().stream().filter(t -> nation != null && nation.equals(t.nation())).sorted(Comparator.comparing(TownRecord::name)).toList();
    }

    private static String label(TownRecord t) {
        TownState st = ClientTowns.state(t.id());
        return t.name() + (st == null ? "" : " (" + st.population + " people)");
    }

    private static int parse(String s) {
        try { return Integer.parseInt(s.trim()); } catch (NumberFormatException e) { return 0; }
    }

    private void keep() {
        if (peopleBox != null) people = peopleBox.getValue();
        if (goodsBox != null) goods = goodsBox.getValue();
    }

    @Override
    protected void init() {
        int x = (width - W) / 2, y = (height - H) / 2;
        Nation n = ClientState.myNation();
        List<TownRecord> mine = towns(n == null ? null : n.id), theirs = towns(state);
        if (from == null && !mine.isEmpty()) from = mine.getFirst().id();
        if (to == null && !theirs.isEmpty()) to = theirs.getFirst().id();
        addRenderableWidget(Dropdown.button(Component.literal("From: " + (from == null ? "-" : ClientTowns.town(from).map(TownRecord::name).orElse("-"))),
                () -> mine.stream().map(t -> new Dropdown.Choice<>(t.id(), label(t))).toList(), from, id -> { keep(); from = id; rebuildWidgets(); }).bounds(x + 8, y + 20, 140, 18).build());
        addRenderableWidget(Dropdown.button(Component.literal("To: " + (to == null ? "-" : ClientTowns.town(to).map(TownRecord::name).orElse("-"))),
                () -> theirs.stream().map(t -> new Dropdown.Choice<>(t.id(), label(t))).toList(), to, id -> { keep(); to = id; rebuildWidgets(); }).bounds(x + 152, y + 20, 140, 18).build());
        peopleBox = box(x + 64, y + 44, people, "At least " + StateAi.AID_LEAST + "; " + SettlementService.MIN_LEFT_BEHIND + " must stay behind, and they need free beds where they go");
        goodsBox = box(x + 208, y + 44, goods, "Food, timber, stone and bricks, what the town lacks first. At most " + StateAi.AID_LOAD + " a person, and half of any store");
        Button send = addRenderableWidget(Theme.button(Component.literal("Send"), b -> {
            keep();
            CompoundTag t = new CompoundTag();
            t.putString("from", from.toString());
            t.putString("to", to.toString());
            t.putInt("people", parse(people));
            t.putInt("goods", parse(goods));
            PacketDistributor.sendToServer(new OctoNetwork.StateOp(StateAi.Op.AID.ordinal(), state.toString(), t));
            onClose();
        }).bounds(x + W / 2 + 2, y + H - 24, 90, 18).build());
        send.active = from != null && to != null;
        addRenderableWidget(Theme.button(Component.translatable("gui.back"), b -> onClose()).bounds(x + W / 2 - 92, y + H - 24, 90, 18).build());
    }

    private EditBox box(int x, int y, String value, String tip) {
        EditBox b = new EditBox(font, x, y, 60, 18, Component.empty());
        b.setValue(value);
        b.setFilter(s -> s.matches("\\d{0,4}"));
        b.setTooltip(Tooltip.create(Component.literal(tip)));
        return addRenderableWidget(b);
    }

    @Override
    public void renderBackground(GuiGraphics g, int mx, int my, float pt) { g.fill(0, 0, width, height, 0x50000000); }

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        renderBackground(g, mx, my, pt);
        int x = (width - W) / 2, y = (height - H) / 2;
        Theme.panel(g, x, y, x + W, y + H);
        g.drawString(font, title, x + 8, y + 7, Theme.BRASS);
        g.drawString(font, "Settlers:", x + 8, y + 49, Theme.KHAKI);
        g.drawString(font, "Goods:", x + 160, y + 49, Theme.KHAKI);
        TownState st = to == null ? null : ClientTowns.state(to);
        g.drawWordWrap(font, Component.literal((st == null ? "" : st.population + " people live there, with beds for " + st.stats.housing + ". ")
                + "A state under harsh laws draws few people of its own: this is how it grows."), x + 8, y + 68, W - 16, Theme.PAPER);
        for (var w : renderables) w.render(g, mx, my, pt);
    }

    @Override
    public boolean isPauseScreen() { return false; }

    @Override
    public void onClose() { minecraft.setScreen(parent); }
}
