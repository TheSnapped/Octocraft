package dev.octocraft.client;

import dev.octocraft.network.OctoNetwork;
import dev.octocraft.world.Culture;
import dev.octocraft.world.TerritoryService;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

/** Found a nation: pick a name and a map colour. The server validates and replies through the map HUD. */
public class NationCreateScreen extends Screen implements StrategicUi {
    /** map colours in a period atlas style */
    public static final int[] PALETTE = {
            0x8B1A1A, 0xC0392B, 0xE67E22, 0xD4AC0D, 0xF7DC6F, 0x7D6608,
            0x556B2F, 0x27AE60, 0x145A32, 0x82E0AA, 0x1ABC9C, 0x117A65,
            0x2E86C1, 0x1B4F72, 0x5DADE2, 0x6C3483, 0xA569BD, 0xE91E63,
            0x6E2C00, 0xA04000, 0xF5CBA7, 0xBDC3C7, 0x566573, 0x17202A,
    };
    private static final int SW = 18, COLS = 6;

    private final Screen parent;
    private EditBox name;
    private int colour = PALETTE[0];
    private Culture culture = Culture.DEFAULT;
    /** the flag chosen, null for the one its culture suggests */
    private dev.octocraft.world.Flag flag;
    private String typed = "";

    public NationCreateScreen(Screen parent) {
        super(Component.translatable("ui.octocraft.found_nation"));
        this.parent = parent;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    private int left() {
        return width / 2 - 110;
    }

    private int top() {
        return height / 2 - 105;
    }

    @Override
    protected void init() {
        name = new EditBox(font, left() + 10, top() + 34, 200, 18, Component.translatable("ui.octocraft.nation_name"));
        name.setMaxLength(TerritoryService.NAME_MAX);
        name.setHint(Component.translatable("ui.octocraft.nation_name_hint"));
        name.setValue(typed);
        name.setResponder(v -> typed = v);
        addRenderableWidget(name);
        addRenderableWidget(dev.octocraft.client.Theme.button(Component.literal("Flag…"),
                        b -> minecraft.setScreen(new FlagScreen(this, shownFlag(), f -> flag = f)))
                .bounds(left() + 146, top() + 130, 64, 16)
                .tooltip(net.minecraft.client.gui.components.Tooltip.create(Component.literal("Choose from many flags, or make your own"))).build());
        setInitialFocus(name);
        java.util.List<dev.octocraft.client.ui.Choice<Culture>> cultures = new java.util.ArrayList<>();
        for (Culture c : Culture.values()) cultures.add(new dev.octocraft.client.ui.Choice<>(c, c.title().getString()));
        String cultureWord = Component.translatable("ui.octocraft.culture", "").getString().replace(":", "").strip();
        var cultureBox = new dev.octocraft.client.ui.Dropdown<>(left() + 10, top() + 154, 200, 18, cultureWord, cultures, culture,
                c -> culture = c);
        cultureBox.setTooltip(net.minecraft.client.gui.components.Tooltip.create(Component.translatable("ui.octocraft.culture_hint")));
        addRenderableWidget(cultureBox);
        addRenderableWidget(dev.octocraft.client.Theme.button(Component.translatable("ui.octocraft.found"), b -> found())
                .bounds(left() + 114, top() + 182, 96, 20)
                .tooltip(net.minecraft.client.gui.components.Tooltip.create(Component.literal("Enter: found · Esc: back"))).build());
        addRenderableWidget(dev.octocraft.client.Theme.button(Component.translatable("gui.back"), b -> onClose())
                .bounds(left() + 10, top() + 182, 96, 20).build());
    }

    /** the flag it will fly: the one designed, or the one that goes with the culture picked */
    private dev.octocraft.world.Flag shownFlag() {
        if (flag != null) return flag;
        String want = switch (culture) {
            case BRITISH -> "Great Britain"; case AMERICAN -> "United States"; case FRENCH -> "France"; case GERMAN -> "Prussia"; case AUSTRIAN -> "Habsburg Empire";
            case ITALIAN -> "Italy"; case SPANISH -> "Spain"; case RUSSIAN -> "Russia"; case SWEDISH -> "Sweden"; case DUTCH -> "Netherlands";
            case OTTOMAN -> "Ottoman Empire"; case SOUTH_AMERICAN -> "Argentina"; case JAPANESE -> "Japan"; case CHINESE -> "Great Qing";
        };
        for (var p : dev.octocraft.world.Flag.presets()) if (p.name().equals(want)) return p.flag();
        return dev.octocraft.world.Flag.presets().getFirst().flag();
    }

    private void found() {
        String n = name.getValue().strip();
        if (n.length() < TerritoryService.NAME_MIN) {
            ClientState.message(Component.translatable("msg.octocraft.bad_name", TerritoryService.NAME_MIN, TerritoryService.NAME_MAX));
            return;
        }
        PacketDistributor.sendToServer(new OctoNetwork.CreateNation(n, colour, culture.id(), shownFlag().text()));
        onClose();
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (key == org.lwjgl.glfw.GLFW.GLFW_KEY_ENTER || key == org.lwjgl.glfw.GLFW.GLFW_KEY_KP_ENTER) {
            found();
            return true;
        }
        return super.keyPressed(key, scan, mods);
    }

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        g.fill(0, 0, width, height, 0x50000000);   // light dim, no blur: the map stays readable behind
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        renderBackground(g, mouseX, mouseY, partialTick);
        int x = left(), y = top();
        dev.octocraft.client.Theme.panel(g, x, y, x + 220, y + 212);
        g.renderOutline(x, y, 220, 212, 0xFF6B5A3A);
        g.drawString(font, title, x + 10, y + 10, 0xFFE0C060);
        g.drawString(font, Component.translatable("ui.octocraft.nation_name"), x + 10, y + 23, 0xFFD8D8D8);
        g.drawString(font, Component.translatable("ui.octocraft.nation_colour"), x + 10, y + 60, 0xFFD8D8D8);
        for (int i = 0; i < PALETTE.length; i++) {
            int sx = x + 10 + (i % COLS) * (SW + 4), sy = y + 72 + (i / COLS) * (SW + 2);
            g.fill(sx, sy, sx + SW, sy + SW, 0xFF000000 | PALETTE[i]);
            if (PALETTE[i] == colour) g.renderOutline(sx - 2, sy - 2, SW + 4, SW + 4, 0xFFFFFFFF);
        }
        // the flag, with the map colour under it
        g.fill(x + 146, y + 70, x + 210, y + 116, 0xFF000000 | colour);
        FlagArt.draw(g, shownFlag(), x + 149, y + 73, 58);
        for (var w : renderables) w.render(g, mouseX, mouseY, partialTick);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        int x = left(), y = top();
        for (int i = 0; i < PALETTE.length; i++) {
            int sx = x + 10 + (i % COLS) * (SW + 4), sy = y + 72 + (i / COLS) * (SW + 2);
            if (mouseX >= sx && mouseX < sx + SW && mouseY >= sy && mouseY < sy + SW) {
                colour = PALETTE[i];
                return true;
            }
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public void onClose() {
        minecraft.setScreen(parent);
    }
}
