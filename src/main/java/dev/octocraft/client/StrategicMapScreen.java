package dev.octocraft.client;

import dev.octocraft.network.OctoNetwork;
import dev.octocraft.world.Faction;
import dev.octocraft.world.FactionService;
import dev.octocraft.world.Nation;
import dev.octocraft.world.law.LawService;
import dev.octocraft.world.Relation;
import dev.octocraft.world.TerritoryService;
import dev.octocraft.world.TerritoryService.DiploAction;
import dev.octocraft.world.WorldSnapshot;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import dev.octocraft.world.Seas;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.ChunkPos;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;

/**
 * The grand-strategy map UI shown over the strategic camera: map modes, the nation panel, territory brushes,
 * a selected-nation panel with diplomacy, and hover info. The world itself is the map.
 */
public class StrategicMapScreen extends Screen implements StrategicUi {
    public enum Tool { SELECT, CLAIM, UNCLAIM, MARK }

    // shared with the overlay renderer
    public static MapMode mode = MapMode.POLITICAL;
    public static Tool tool = Tool.SELECT;
    public static final LongSet brush = new LongOpenHashSet();
    /** land marked for a land exchange or ultimatum (yours to give, theirs to ask for) */
    public static final LongSet marked = new LongOpenHashSet();

    @Nullable private static UUID selected;

    /** select a nation (shared with the world map) */
    public static void select(@Nullable UUID nation) {
        selected = nation;
    }
    private boolean brushing;
    /** lasso stroke in world x,z */
    private final List<double[]> stroke = new ArrayList<>();
    private int seenVersion = -1;

    private static final int PANEL_W = 160, PAD = 6;
    private static final int BG = 0xB0101418, EDGE = 0xFF6B5A3A, GOLD = 0xFFE0C060, TEXT = 0xFFD8D8D8, DIM = 0xFF9A9A9A;

    public StrategicMapScreen() {
        super(Component.translatable("screen.octocraft.strategic_map"));
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        // no blur or dimming: the world is the map
    }

    // ---- widgets ------------------------------------------------------------------------------------
    @Override
    protected void init() {
        seenVersion = ClientState.version;
        int bw = 78, gap = 3, total = MapMode.values().length * (bw + gap) - gap;
        int x = (width - total) / 2;
        for (MapMode m : MapMode.values()) {
            Component label = m == mode ? Component.literal("» ").append(m.title()) : m.title();
            addRenderableWidget(Button.builder(label, b -> { mode = m; rebuildWidgets(); })
                    .bounds(x, PAD, bw, 18).tooltip(net.minecraft.client.gui.components.Tooltip.create(m.description())).build());
            x += bw + gap;
        }
        addRenderableWidget(Button.builder(Component.translatable("ui.octocraft.worldmap"),
                b -> minecraft.setScreen(new dev.octocraft.client.worldmap.WorldMapScreen(this)))
                .bounds(x + 8, PAD, 90, 18).build());

        Nation mine = ClientState.myNation();
        int px = PAD + 6, y = 104;
        if (mine == null) {
            addRenderableWidget(Button.builder(Component.translatable("ui.octocraft.found_nation"),
                    b -> minecraft.setScreen(new NationCreateScreen(this))).bounds(px, 70, PANEL_W - 12, 18).build());
        } else if (ClientState.amLeader()) {
            int tw = (PANEL_W - 12 - gap) / 2;
            for (Tool t : Tool.values()) {
                Component label = Component.translatable("ui.octocraft.tool." + t.name().toLowerCase());
                if (t == tool) label = Component.literal("» ").append(label);
                addRenderableWidget(Button.builder(label, b -> { tool = t; brush.clear(); rebuildWidgets(); })
                        .bounds(px + (t.ordinal() % 2) * (tw + gap), y + (t.ordinal() / 2) * 20, tw, 18).build());
            }
        }
        if (mine != null) {
            int row = ClientState.amLeader() ? 156 : 104, half = (PANEL_W - 12 - gap) / 2;
            addRenderableWidget(Button.builder(Component.translatable("ui.octocraft.laws"), b -> minecraft.setScreen(new LawScreen(this)))
                    .bounds(px, row, half, 18).build());
            addRenderableWidget(Button.builder(Component.translatable("ui.octocraft.diplomacy"),
                    b -> minecraft.setScreen(new DiplomacyScreen(this, selected))).bounds(px + half + gap, row, half, 18).build());
            row += 20;
            addRenderableWidget(Button.builder(Component.translatable("ui.octocraft.towns"), b -> minecraft.setScreen(new TownsScreen(this)))
                    .bounds(px, row, half, 18).build());
            Faction myF = ClientState.snapshot.factionOf(mine.id);
            if (ClientState.amLeader() && myF == null) {
                addRenderableWidget(Button.builder(Component.translatable("ui.octocraft.found_faction"), b -> minecraft.setScreen(
                        new NamePromptScreen(this, Component.translatable("ui.octocraft.found_faction"),
                                Component.translatable("ui.octocraft.faction_name_hint"),
                                name -> faction(FactionService.Action.CREATE, name)))).bounds(px + half + gap, row, half, 18).build());
            } else if (ClientState.amLeader()) {
                addRenderableWidget(Button.builder(Component.translatable("ui.octocraft.leave_faction"),
                        b -> faction(FactionService.Action.LEAVE, "")).bounds(px + half + gap, row, half, 18).build());
            }
        }

        // selected foreign nation: diplomacy buttons (leaders only)
        WorldSnapshot s = ClientState.snapshot;
        Nation sel = selected == null ? null : s.nations.get(selected);
        if (sel != null && mine != null && !sel.id.equals(mine.id) && ClientState.amLeader()) {
            int rx = width - PANEL_W - PAD + 6, ry = 34 + 52;
            Relation r = s.relation(mine.id, sel.id);
            if (r == Relation.WAR) {
                ry = diploButton(rx, ry, "make_peace", DiploAction.MAKE_PEACE, sel.id);
            } else {
                ry = diploButton(rx, ry, "declare_war", DiploAction.DECLARE_WAR, sel.id);
                if (r == Relation.ALLIANCE) {
                    ry = diploButton(rx, ry, "break_alliance", DiploAction.BREAK_ALLIANCE, sel.id);
                } else if (!mine.allianceOffers.contains(sel.id)) {
                    String key = sel.allianceOffers.contains(mine.id) ? "accept_alliance" : "offer_alliance";
                    ry = diploButton(rx, ry, key, DiploAction.OFFER_ALLIANCE, sel.id);
                }
            }
            Faction myF = s.factionOf(mine.id), selF = s.factionOf(sel.id);
            if (myF != null && myF.leader.equals(mine.id) && selF == null && r == Relation.ALLIANCE && !myF.invites.contains(sel.id)) {
                addRenderableWidget(Button.builder(Component.translatable("ui.octocraft.invite_faction"),
                        b -> faction(FactionService.Action.INVITE, sel.id + "|0")).bounds(rx, ry, PANEL_W - 12, 18).build());
            } else if (myF == null && selF != null && selF.invites.contains(mine.id)) {
                addRenderableWidget(Button.builder(Component.translatable("ui.octocraft.join_faction", selF.name),
                        b -> faction(FactionService.Action.JOIN, selF.id.toString())).bounds(rx, ry, PANEL_W - 12, 18).build());
            }
        }
    }

    private static void faction(FactionService.Action a, String arg) {
        PacketDistributor.sendToServer(new OctoNetwork.FactionAction(a.ordinal(), arg));
    }

    private int diploButton(int x, int y, String key, DiploAction a, UUID target) {
        addRenderableWidget(Button.builder(Component.translatable("ui.octocraft.diplo." + key),
                b -> PacketDistributor.sendToServer(new OctoNetwork.Diplomacy(target.toString(), a.ordinal())))
                .bounds(x, y, PANEL_W - 12, 18).build());
        return y + 21;
    }

    @Override
    public void tick() {
        if (seenVersion != ClientState.version) rebuildWidgets();     // state changed on the server
    }

    // ---- drawing ------------------------------------------------------------------------------------
    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        MapPicker.update(mouseX, mouseY, width, height);
        if (brushing && MapPicker.hit != null) extendStroke(MapPicker.hit.x, MapPicker.hit.z);

        WorldSnapshot s = ClientState.snapshot;
        Nation mine = ClientState.myNation();

        // mode description under the mode bar
        g.drawCenteredString(font, mode.description(), width / 2, PAD + 22, DIM);

        // left: my nation
        panel(g, PAD, 34, PANEL_W, mine == null ? 60 : (ClientState.amLeader() ? 182 : 136));
        int x = PAD + 6, y = 40;
        if (mine == null) {
            g.drawString(font, Component.translatable("ui.octocraft.no_nation"), x, y, TEXT);
            g.drawString(font, Component.translatable("ui.octocraft.no_nation_hint"), x, y + 12, DIM);
        } else {
            g.fill(x, y, x + 10, y + 10, 0xFF000000 | mine.colour);
            g.drawString(font, mine.name, x + 14, y + 1, GOLD);
            y += 14;
            int count = s.claimCount(mine.id);
            g.drawString(font, Component.translatable("ui.octocraft.territory", count, TerritoryService.claimCap(mine)), x, y, TEXT);
            y += 11;
            g.drawString(font, Component.translatable("ui.octocraft.members", mine.members.size()), x, y, TEXT);
            y += 11;
            g.drawString(font, Component.translatable(ClientState.amLeader() ? "ui.octocraft.role_leader" : "ui.octocraft.role_member"), x, y, DIM);
            g.drawString(font, Component.translatable("ui.octocraft.pp", (int) mine.politicalPower), x, y + 11, GOLD);
            Faction myF = s.factionOf(mine.id);
            g.drawString(font, myF == null ? Component.translatable("ui.octocraft.no_faction")
                    : Component.translatable("ui.octocraft.faction", myF.name), x, ClientState.amLeader() ? 202 : 146, DIM);
            if (ClientState.amLeader()) g.drawString(font, Component.translatable("ui.octocraft.tool_hint." + tool.name().toLowerCase()), x, 145, DIM);
        }

        // right: selected nation
        Nation sel = selected == null ? null : s.nations.get(selected);
        if (sel != null) {
            int rx = width - PANEL_W - PAD;
            panel(g, rx, 34, PANEL_W, 52 + 21 * 3);
            int tx = rx + 6;
            g.fill(tx, 40, tx + 10, 50, 0xFF000000 | sel.colour);
            g.drawString(font, sel.name, tx + 14, 41, GOLD);
            g.drawString(font, Component.translatable("ui.octocraft.territory_short", s.claimCount(sel.id)), tx, 54, TEXT);
            Component rel = mine == null ? Component.translatable("ui.octocraft.rel.none")
                    : sel.id.equals(mine.id) ? Component.translatable("ui.octocraft.rel.own")
                    : Component.translatable("ui.octocraft.rel." + s.relation(mine.id, sel.id).name().toLowerCase());
            g.drawString(font, rel, tx, 66, 0xFF000000 | MapOverlayRenderer.relationColour(s, mine, sel));
            Faction selF = s.factionOf(sel.id);
            if (selF != null) g.drawString(font, Component.translatable("ui.octocraft.faction", selF.name), tx, 76, DIM);
        }

        super.render(g, mouseX, mouseY, partialTick);   // widgets

        // bottom: hover info + help
        if (MapPicker.hasHover && minecraft.level != null) {
            ChunkPos c = new ChunkPos(MapPicker.hoveredChunk);
            Nation owner = s.owner(MapPicker.hoveredChunk);
            Component info = Component.translatable("ui.octocraft.hover", c.x, c.z,
                    owner == null ? Component.translatable("ui.octocraft.unclaimed") : Component.literal(owner.name),
                    ResourceKind.at(minecraft.level, c.x * 16 + 8, c.z * 16 + 8).title(),
                    mine == null ? Component.literal("-") : Component.literal(MapOverlayRenderer.supply(s, mine.id, c.x, c.z) + "%"));
            panel(g, width / 2 - 170, height - 40, 340, 16);
            g.drawCenteredString(font, info, width / 2, height - 36, TEXT);
        }
        g.drawCenteredString(font, Component.translatable("hud.octocraft.strategic_help"), width / 2, height - 14, DIM);

        // feedback messages (bottom right)
        long now = System.currentTimeMillis();
        int my = height - 56;
        for (ClientState.Message msg : ClientState.messages) {
            if (msg.until() < now) continue;
            int w = font.width(msg.text());
            panel(g, width - w - PAD - 8, my - 2, w + 8, 12);
            g.drawString(font, msg.text(), width - w - PAD - 4, my, TEXT);
            my -= 14;
        }
    }

    private static void panel(GuiGraphics g, int x, int y, int w, int h) {
        g.fill(x, y, x + w, y + h, BG);
        g.renderOutline(x, y, w, h, EDGE);
    }

    // ---- input --------------------------------------------------------------------------------------
    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (super.mouseClicked(mouseX, mouseY, button)) return true;
        if (button != GLFW.GLFW_MOUSE_BUTTON_LEFT || !MapPicker.hasHover) return false;
        if (tool == Tool.SELECT || !ClientState.amLeader()) {
            Nation owner = ClientState.snapshot.owner(MapPicker.hoveredChunk);
            UUID next = owner == null ? null : owner.id;
            if (next == null ? selected != null : !next.equals(selected)) {
                selected = next;
                rebuildWidgets();
            }
        } else {
            brushing = true;
            stroke.clear();
            brush.clear();
            extendStroke(MapPicker.hit.x, MapPicker.hit.z);
        }
        return true;
    }

    /** Adds a point to the lasso and recomputes the region: every chunk the stroke passes through plus every chunk
     *  whose centre lies inside the loop (the stroke is closed back to its start). */
    private void extendStroke(double x, double z) {
        if (!stroke.isEmpty()) {
            double[] last = stroke.get(stroke.size() - 1);
            if ((last[0] - x) * (last[0] - x) + (last[1] - z) * (last[1] - z) < 4) return;
        }
        stroke.add(new double[] {x, z});
        brush.clear();
        int minX = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE, maxX = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE;
        for (double[] p : stroke) {
            int cx = (int) Math.floor(p[0]) >> 4, cz = (int) Math.floor(p[1]) >> 4;
            brush.add(ChunkPos.asLong(cx, cz));
            minX = Math.min(minX, cx); maxX = Math.max(maxX, cx); minZ = Math.min(minZ, cz); maxZ = Math.max(maxZ, cz);
        }
        if (stroke.size() >= 3) {
            for (int cx = minX; cx <= maxX; cx++) {
                for (int cz = minZ; cz <= maxZ; cz++) {
                    if (inside(cx * 16 + 8, cz * 16 + 8)) brush.add(ChunkPos.asLong(cx, cz));
                }
            }
        }
        // show exactly what the server will accept
        WorldSnapshot s = ClientState.snapshot;
        Nation mine = ClientState.myNation();
        brush.removeIf((long k) -> {
            UUID owner = s.claims.get(k);
            if (tool == Tool.UNCLAIM) return mine == null || !mine.id.equals(owner);
            if (tool == Tool.MARK) return owner == null;          // any claimed land: yours to give, theirs to ask for
            ChunkPos c = new ChunkPos(k);
            return owner != null || minecraft.level == null || Seas.isOpenSea(minecraft.level, c.x, c.z);
        });
    }

    private boolean inside(double x, double z) {
        boolean in = false;
        for (int i = 0, j = stroke.size() - 1; i < stroke.size(); j = i++) {
            double[] a = stroke.get(i), b = stroke.get(j);
            if ((a[1] > z) != (b[1] > z) && x < (b[0] - a[0]) * (z - a[1]) / (b[1] - a[1]) + a[0]) in = !in;
        }
        return in;
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        if (brushing && button == GLFW.GLFW_MOUSE_BUTTON_LEFT) {
            brushing = false;
            if (tool == Tool.MARK) {
                marked.clear();
                marked.addAll(brush);
                ClientState.message(Component.translatable("msg.octocraft.marked", marked.size()));
            } else if (brush.size() > TerritoryService.MAX_BATCH) {
                ClientState.message(Component.translatable("msg.octocraft.lasso_too_big", TerritoryService.MAX_BATCH));
            } else if (!brush.isEmpty()) {
                PacketDistributor.sendToServer(new OctoNetwork.Claim(tool == Tool.CLAIM, new LongArrayList(brush)));
            }
            brush.clear();
            stroke.clear();
            return true;
        }
        return super.mouseReleased(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        StrategicCamera.zoom(scrollY);
        return true;
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        if (button == GLFW.GLFW_MOUSE_BUTTON_RIGHT || button == GLFW.GLFW_MOUSE_BUTTON_MIDDLE) {
            StrategicCamera.rotate(dragX, dragY);
            return true;
        }
        return super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (StrategicClient.STRATEGIC_MAP_KEY.matches(keyCode, scanCode)) {
            onClose();
            return true;
        }
        // number keys switch map modes
        if (keyCode >= GLFW.GLFW_KEY_1 && keyCode < GLFW.GLFW_KEY_1 + MapMode.values().length) {
            mode = MapMode.values()[keyCode - GLFW.GLFW_KEY_1];
            rebuildWidgets();
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);   // Esc -> onClose()
    }

    @Override
    public void onClose() {
        brush.clear();
        brushing = false;
        StrategicCamera.deactivate();
    }
}
