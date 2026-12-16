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

    /** the commander's layer (divisions, air wings, fleets) projected through the strategic camera */
    private final dev.octocraft.client.army.ArmyMapUi.View view = new dev.octocraft.client.army.ArmyMapUi.View() {
        @Override public float[] screen(double x, double z) {
            var mc = net.minecraft.client.Minecraft.getInstance();
            int bx = net.minecraft.util.Mth.floor(x), bz = net.minecraft.util.Mth.floor(z);
            double y = mc.level != null && mc.level.hasChunk(bx >> 4, bz >> 4)
                    ? mc.level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, bx, bz) + 2 : 66;
            return MapPicker.project(x, y, z, width, height);
        }

        @Override public double[] world(double mx, double my) {
            var p = MapPicker.pick(mx, my, width, height);
            return p == null ? null : new double[] {p.x, p.z};
        }

        @Override public float scale() { return 1f; }

        @Override public boolean plainDragSelects() { return tool == Tool.SELECT || !ClientState.may(dev.octocraft.world.Council.Power.TOWNS); }
    };

    /** asks for the nation's new name (also from the world map's menu) */
    public static void rename(net.minecraft.client.gui.screens.Screen from, Nation mine) {
        net.minecraft.client.Minecraft.getInstance().setScreen(new NamePromptScreen(from, Component.literal("Rename your nation"), Component.literal(mine.name), mine.name,
                dev.octocraft.world.TerritoryService.NAME_MIN, dev.octocraft.world.TerritoryService.NAME_MAX, name -> PacketDistributor.sendToServer(new OctoNetwork.RenameNation(name))));
    }

    /** select a nation (shared with the world map) */
    public static void select(@Nullable UUID nation) {
        selected = nation;
    }
    private boolean brushing;
    private int seenVersion = -1;

    private static final int PANEL_W = 160, PAD = 6;
    private static final int BG = 0xD82A1F16, EDGE = Theme.EDGE, GOLD = Theme.BRASS, TEXT = Theme.KHAKI, DIM = Theme.DIM;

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
        int gap = 3, dw = 150, total = dw + gap + 90 + gap + 80;
        int x = (width - total) / 2;
        // the map mode: a list (the number keys 1-5 still switch it)
        java.util.List<dev.octocraft.client.ui.Choice<MapMode>> modes = new java.util.ArrayList<>();
        for (MapMode m : MapMode.values())
            modes.add(new dev.octocraft.client.ui.Choice<>(m, m.title().getString(), true, m.description().getString() + " (key " + (m.ordinal() + 1) + ")"));
        var modeBox = new dev.octocraft.client.ui.Dropdown<>(x, PAD, dw, 18, "Map", modes, mode, m -> { mode = m; rebuildWidgets(); });
        modeBox.setTooltip(net.minecraft.client.gui.components.Tooltip.create(Component.literal(mode.description().getString()
                + "\nKeys 1-" + MapMode.values().length + " switch the map mode")));
        addRenderableWidget(modeBox);
        x += dw + gap;
        addRenderableWidget(dev.octocraft.client.Theme.button(Component.translatable("ui.octocraft.worldmap"),
                b -> minecraft.setScreen(new dev.octocraft.client.worldmap.WorldMapScreen(this)))
                .bounds(x, PAD, 90, 18).tooltip(net.minecraft.client.gui.components.Tooltip.create(Component.literal(
                        "The whole world as a flat map: nations, towns, roads and railways"))).build());

        x += 90 + gap;
        addRenderableWidget(dev.octocraft.client.Theme.button(Component.literal("Battle view"), b -> dev.octocraft.client.army.BattleView.open())
                .bounds(x, PAD, 80, 18).tooltip(net.minecraft.client.gui.components.Tooltip.create(Component.literal(
                        "Command your divisions on the spot, with a free camera over the field (" + OctocraftClient.BATTLE_VIEW.getTranslatedKeyMessage().getString()
                                + "). Opens on the selected division, else the nearest"))).build());

        Nation mine = ClientState.myNation();
        int px = PAD + 6, y = 104;
        if (mine == null) {
            addRenderableWidget(dev.octocraft.client.Theme.button(Component.translatable("ui.octocraft.found_nation"),
                    b -> minecraft.setScreen(new NationCreateScreen(this))).bounds(px, 62, PANEL_W - 12, 15).build());
            addRenderableWidget(dev.octocraft.client.Theme.button(Component.literal("Join a nation…"), b -> minecraft.setScreen(new CouncilScreen(this))).bounds(px, 78, PANEL_W - 12, 15)
                    .tooltip(net.minecraft.client.gui.components.Tooltip.create(Component.literal("Run a nation together with other players"))).build());
        } else if (ClientState.amLeader()) {
            int tw = (PANEL_W - 12 - gap) / 2;
            for (Tool t : Tool.values()) {
                Component label = Component.translatable("ui.octocraft.tool." + t.name().toLowerCase());
                if (t == tool) label = Component.literal("» ").append(label);
                addRenderableWidget(dev.octocraft.client.Theme.button(label, b -> { tool = t; brush.clear(); rebuildWidgets(); })
                        .bounds(px + (t.ordinal() % 2) * (tw + gap), y + (t.ordinal() / 2) * 20, tw, 18)
                        .tooltip(net.minecraft.client.gui.components.Tooltip.create(toolTip(t))).build());
            }
        }
        if (mine != null && ClientState.amLeader())
            addRenderableWidget(dev.octocraft.client.Theme.button(Component.literal("Flag"), b -> minecraft.setScreen(new FlagScreen(this, dev.octocraft.world.Flag.of(mine),
                            f -> PacketDistributor.sendToServer(new OctoNetwork.SetFlag(f.text()))))).bounds(PAD + PANEL_W - 38, 63, 32, 12)
                    .tooltip(net.minecraft.client.gui.components.Tooltip.create(Component.literal("Design another flag for your nation"))).build());
        if (mine != null && ClientState.amLeader())
            addRenderableWidget(dev.octocraft.client.Theme.button(Component.literal("Rename"), b -> rename(this, mine)).bounds(PAD + PANEL_W - 86, 63, 46, 12)
                    .tooltip(net.minecraft.client.gui.components.Tooltip.create(Component.literal("Give your nation another name"))).build());
        if (mine != null && TechScreen.offered())
            addRenderableWidget(dev.octocraft.client.Theme.button(Component.literal("Tech"), b -> minecraft.setScreen(new TechScreen(this))).bounds(PAD + PANEL_W - 120, 63, 32, 12)
                    .tooltip(net.minecraft.client.gui.components.Tooltip.create(Component.literal("What your nation knows, and what its schools work on"))).build());
        if (mine != null)                                              // (co-op: only there for those who look for it)
            addRenderableWidget(dev.octocraft.client.Theme.button(Component.literal("Council"), b -> minecraft.setScreen(new CouncilScreen(this))).bounds(PAD + PANEL_W - 52, 77, 46, 12)
                    .tooltip(net.minecraft.client.gui.components.Tooltip.create(Component.literal("Run the nation together with other players: members, offices, elections"))).build());
        if (mine != null) {
            int row = ClientState.may(dev.octocraft.world.Council.Power.TOWNS) ? 156 : 104, half = (PANEL_W - 12 - gap) / 2;
            addRenderableWidget(dev.octocraft.client.Theme.button(Component.translatable("ui.octocraft.laws"), b -> minecraft.setScreen(new LawScreen(this)))
                    .bounds(px, row, half, 18).build());
            addRenderableWidget(dev.octocraft.client.Theme.button(Component.translatable("ui.octocraft.diplomacy"),
                    b -> minecraft.setScreen(new DiplomacyScreen(this, selected))).bounds(px + half + gap, row, half, 18).build());
            row += 20;
            addRenderableWidget(dev.octocraft.client.Theme.button(Component.translatable("ui.octocraft.towns"), b -> minecraft.setScreen(new TownsScreen(this)))
                    .bounds(px, row, half, 18).build());
            Faction myF = ClientState.snapshot.factionOf(mine.id);
            if (ClientState.may(dev.octocraft.world.Council.Power.TOWNS) && myF == null) {
                addRenderableWidget(dev.octocraft.client.Theme.button(Component.translatable("ui.octocraft.found_faction"), b -> minecraft.setScreen(
                        new NamePromptScreen(this, Component.translatable("ui.octocraft.found_faction"),
                                Component.translatable("ui.octocraft.faction_name_hint"),
                                name -> faction(FactionService.Action.CREATE, name)))).bounds(px + half + gap, row, half, 18).build());
            } else if (ClientState.amLeader()) {
                addRenderableWidget(dev.octocraft.client.Theme.button(Component.translatable("ui.octocraft.leave_faction"),
                        b -> faction(FactionService.Action.LEAVE, "")).bounds(px + half + gap, row, half, 18).build());
            }
            row += 20;
            addRenderableWidget(dev.octocraft.client.Theme.button(Component.translatable("ui.octocraft.worldmap.roads"),
                    b -> minecraft.setScreen(dev.octocraft.client.worldmap.WorldMapScreen.roads(this))).bounds(px, row, half, 18).build());
            addRenderableWidget(dev.octocraft.client.Theme.button(Component.translatable("ui.octocraft.logistics"),
                    b -> minecraft.setScreen(new LogisticsScreen(this))).bounds(px + half + gap, row, half, 18).build());
            row += 20;
            addRenderableWidget(dev.octocraft.client.Theme.button(Component.literal("Army"), b -> minecraft.setScreen(new ArmyScreen(this)))
                    .bounds(px, row, (PANEL_W - 12 - 2 * gap) / 3, 18).build());
            addRenderableWidget(dev.octocraft.client.Theme.button(Component.literal("Market"), b -> minecraft.setScreen(new MarketScreen(this)))
                    .bounds(px + 2 * ((PANEL_W - 12 - 2 * gap) / 3 + gap), row, (PANEL_W - 12 - 2 * gap) / 3, 18)
                    .tooltip(net.minecraft.client.gui.components.Tooltip.create(Component.literal("Buying and selling goods, the town counter, bonds, overtime and festivals"))).build());
            addRenderableWidget(dev.octocraft.client.Theme.button(Component.literal("Navy"), b -> minecraft.setScreen(new NavyScreen(this)))
                    .bounds(px + (PANEL_W - 12 - 2 * gap) / 3 + gap, row, (PANEL_W - 12 - 2 * gap) / 3, 18)
                    .tooltip(net.minecraft.client.gui.components.Tooltip.create(Component.literal("Admirals, the Naval Academy, and the fleets' ships by name"))).build());
        }

        // selected foreign nation: diplomacy buttons (leaders only)
        WorldSnapshot s = ClientState.snapshot;
        Nation sel = selected == null ? null : s.nations.get(selected);
        if (sel != null && mine != null && !sel.id.equals(mine.id) && ClientState.may(dev.octocraft.world.Council.Power.DIPLOMACY)) {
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
                addRenderableWidget(dev.octocraft.client.Theme.button(Component.translatable("ui.octocraft.invite_faction"),
                        b -> faction(FactionService.Action.INVITE, sel.id + "|0")).bounds(rx, ry, PANEL_W - 12, 18).build());
            } else if (myF == null && selF != null && selF.invites.contains(mine.id)) {
                addRenderableWidget(dev.octocraft.client.Theme.button(Component.translatable("ui.octocraft.join_faction", selF.name),
                        b -> faction(FactionService.Action.JOIN, selF.id.toString())).bounds(rx, ry, PANEL_W - 12, 18).build());
            }
        }
    }

    /** what a territory tool does */
    public static Component toolTip(Tool t) {
        return switch (t) {
            case MARK -> Component.literal("Mark land for a deal: drag over chunks. Yours are offered, theirs asked for, in a land"
                    + " exchange, peace or ultimatum (Diplomacy). Right-click a chunk: mark just that one");
            default -> Component.translatable("ui.octocraft.tool_hint." + t.name().toLowerCase());
        };
    }

    /** rebuilds the widgets (a menu changed the tool or the selection) */
    public void refresh() { rebuildWidgets(); }

    private static void faction(FactionService.Action a, String arg) {
        PacketDistributor.sendToServer(new OctoNetwork.FactionAction(a.ordinal(), arg));
    }

    private int diploButton(int x, int y, String key, DiploAction a, UUID target) {
        addRenderableWidget(dev.octocraft.client.Theme.button(Component.translatable("ui.octocraft.diplo." + key),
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
        if (brushing && MapPicker.hit != null) Lasso.extend(MapPicker.hit.x, MapPicker.hit.z, 2);

        WorldSnapshot s = ClientState.snapshot;
        Nation mine = ClientState.myNation();

        // mode description under the mode bar
        g.drawCenteredString(font, mode.description(), width / 2, PAD + 22, DIM);

        // the date and the season where you are (top right; hover: the climate and the weather there)
        if (minecraft.player != null) {
            var p = minecraft.player;
            String date = SeasonsClient.headline(p.getX(), p.getZ());
            int dw = font.width(date), dx = width - PAD - dw, dy = PAD + 22;
            g.drawString(font, date, dx, dy, DIM);
            if (dev.octocraft.client.ui.Tips.region(mouseX, mouseY, dx - 1, dy - 2, dw + 2, 11, null))
                dev.octocraft.client.ui.Tips.show(SeasonsClient.tip(p.getX(), p.getBlockY(), p.getZ()));
        }

        // left: my nation
        panel(g, PAD, 34, PANEL_W, mine == null ? 60 : (ClientState.may(dev.octocraft.world.Council.Power.TOWNS) ? 224 : 156));
        int x = PAD + 6, y = 40;
        if (mine == null) {
            g.drawString(font, Component.translatable("ui.octocraft.no_nation"), x, y, TEXT);
            g.drawString(font, Component.translatable("ui.octocraft.no_nation_hint"), x, y + 12, DIM);
        } else {
            FlagArt.draw(g, dev.octocraft.world.Flag.of(mine), x, y, 15);
            Theme.line(g, font, mine.name, 120, x + 20, y + 1, GOLD, true);
            y += 14;
            int count = ClientState.claimCount(mine.id);
            Theme.line(g, font, Component.translatable("ui.octocraft.territory", count, TerritoryService.claimCap(mine)), 140, x, y, TEXT, true);
            dev.octocraft.client.ui.Tips.region(mouseX, mouseY, x, y - 1, PANEL_W - 12, 10, "Chunks your nation claims / the most it may claim."
                    + " The cap grows with your towns and their people");
            y += 11;
            Theme.line(g, font, Component.translatable("ui.octocraft.members", mine.members.size()), PAD + PANEL_W - 90 - x, x, y, TEXT, true);
            dev.octocraft.client.ui.Tips.region(mouseX, mouseY, x, y - 1, PANEL_W - 12, 10, "Players in your nation");
            y += 11;
            Theme.line(g, font, Component.translatable(ClientState.may(dev.octocraft.world.Council.Power.TOWNS) ? "ui.octocraft.role_leader" : "ui.octocraft.role_member"), PAD + PANEL_W - 54 - x, x, y, DIM, true);
            g.drawString(font, Component.translatable("ui.octocraft.pp", (int) mine.politicalPower), x, y + 11, GOLD);
            dev.octocraft.client.ui.Tips.region(mouseX, mouseY, x, y + 10, PANEL_W - 12, 10, "Political power: earned each day by the capital,"
                    + " spent on laws, moving the capital and diplomacy. See Laws for the daily gain");
            Faction myF = s.factionOf(mine.id);
            Theme.line(g, font, myF == null ? Component.translatable("ui.octocraft.no_faction")
                    : Component.translatable("ui.octocraft.faction", myF.name), 140, x, ClientState.may(dev.octocraft.world.Council.Power.TOWNS) ? 246 : 166, DIM, true);
            if (ClientState.may(dev.octocraft.world.Council.Power.TOWNS)) Theme.line(g, font, Component.translatable("ui.octocraft.tool_hint." + tool.name().toLowerCase()), 140, x, 145, DIM, true);
        }

        // right: selected nation
        Nation sel = selected == null ? null : s.nations.get(selected);
        if (sel != null) {
            int rx = width - PANEL_W - PAD;
            panel(g, rx, 34, PANEL_W, 52 + 21 * 3);
            int tx = rx + 6;
            FlagArt.draw(g, dev.octocraft.world.Flag.of(sel), tx, 40, 15);
            g.drawString(font, sel.name, tx + 20, 41, GOLD);
            g.drawString(font, Component.translatable("ui.octocraft.territory_short", ClientState.claimCount(sel.id)), tx, 54, TEXT);
            Component rel = SubjectLook.relationText(s, mine, sel);
            g.drawString(font, rel, tx, 66, 0xFF000000 | MapOverlayRenderer.relationColour(s, mine, sel));
            dev.octocraft.client.ui.Tips.region(mouseX, mouseY, tx, 40, PANEL_W - 12, 46, "Right-click their land for war, peace, alliance,"
                    + " marking land and the Diplomacy screen");
            Faction selF = s.factionOf(sel.id);
            if (selF != null) g.drawString(font, Component.translatable("ui.octocraft.faction", selF.name), tx, 76, DIM);
        }

        super.render(g, mouseX, mouseY, partialTick);   // widgets
        dev.octocraft.client.army.ArmyMapUi.listTop = sel != null ? 34 + 52 + 21 * 3 + 4 : 40;     // the right-hand column: below the date and the nation panel
        dev.octocraft.client.army.ArmyMapUi.focus = p -> StrategicCamera.lookAt(p[0], p[1]);
        dev.octocraft.client.army.ArmyMapUi.render(g, view, mouseX, mouseY, width, height);

        // bottom: hover info + help
        if (MapPicker.hasHover && minecraft.level != null) {
            ChunkPos c = new ChunkPos(MapPicker.hoveredChunk);
            Nation owner = s.owner(MapPicker.hoveredChunk);
            Component info = Component.translatable("ui.octocraft.hover", c.x, c.z,
                    owner == null ? Component.translatable("ui.octocraft.unclaimed") : Component.literal(owner.name),
                    ResourceKind.at(minecraft.level, c.x * 16 + 8, c.z * 16 + 8).title(),
                    mine == null ? Component.literal("-") : Component.literal(MapOverlayRenderer.supply(s, mine.id, c.x, c.z) + "%"));
            int cx = Math.max(150 + 170, Math.min(width / 2, width - 166 - 170));      // clear of the buttons in the corner
            panel(g, cx - 170, height - 40, 340, 16);
            g.drawCenteredString(font, info, cx, height - 36, TEXT);
        }
        Theme.centred(g, font, Component.translatable("hud.octocraft.strategic_help").getString(), 6, width - 6, height - 14, DIM, true);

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
        // the commander's panels sit over the map's own: they take the click first
        if (dev.octocraft.client.army.ArmyMapUi.over(mouseX, mouseY) && dev.octocraft.client.army.ArmyMapUi.mouseClicked(view, mouseX, mouseY, button)) return true;
        if (super.mouseClicked(mouseX, mouseY, button)) return true;
        if (dev.octocraft.client.army.ArmyMapUi.mouseClicked(view, mouseX, mouseY, button)) return true;
        if (button == GLFW.GLFW_MOUSE_BUTTON_RIGHT && MapPicker.hasHover) {
            rightPressX = mouseX;                               // a menu on release, unless it turns into a camera drag
            rightPressY = mouseY;
        }
        if (button != GLFW.GLFW_MOUSE_BUTTON_LEFT || !MapPicker.hasHover) return false;
        if (tool == Tool.SELECT || !ClientState.may(dev.octocraft.world.Council.Power.TOWNS)) {
            Nation owner = ClientState.snapshot.owner(MapPicker.hoveredChunk);
            UUID next = owner == null ? null : owner.id;
            if (next == null ? selected != null : !next.equals(selected)) {
                selected = next;
                rebuildWidgets();
            }
        } else {
            brushing = true;
            Lasso.begin(MapPicker.hit.x, MapPicker.hit.z);
        }
        return true;
    }

    private double rightPressX = Double.NaN, rightPressY;

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        boolean click = button == GLFW.GLFW_MOUSE_BUTTON_RIGHT && !Double.isNaN(rightPressX)
                && Math.abs(mouseX - rightPressX) + Math.abs(mouseY - rightPressY) < 5;
        if (button == GLFW.GLFW_MOUSE_BUTTON_RIGHT) rightPressX = Double.NaN;
        if (dev.octocraft.client.army.ArmyMapUi.mouseReleased(view, mouseX, mouseY, button)) return true;
        if (click && MapPicker.hit != null && nothingSelected()) {
            double wx = MapPicker.hit.x, wz = MapPicker.hit.z;
            MapMenus.open(this, wx, wz, mouseX, mouseY, id -> { selected = id; rebuildWidgets(); }, () -> StrategicCamera.lookAt(wx, wz));
            return true;
        }
        if (brushing && button == GLFW.GLFW_MOUSE_BUTTON_LEFT) {
            brushing = false;
            Lasso.finish();
            return true;
        }
        return super.mouseReleased(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (dev.octocraft.client.army.ArmyMapUi.mouseScrolled(mouseX, mouseY, scrollY)) return true;   // the division or barracks list
        StrategicCamera.zoom(scrollY);
        return true;
    }

    /** nothing selected on the commander's map (a right click then is a menu, not a move order) */
    private static boolean nothingSelected() { return dev.octocraft.client.army.ClientArmy.SELECTED.isEmpty() && dev.octocraft.client.army.ClientArmy.selectedGeneral() == null; }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        if (button == GLFW.GLFW_MOUSE_BUTTON_RIGHT && !Double.isNaN(rightPressX)
                && Math.abs(mouseX - rightPressX) + Math.abs(mouseY - rightPressY) >= 5) rightPressX = Double.NaN;
        if (dev.octocraft.client.army.ArmyMapUi.mouseDragged(mouseX, mouseY, button)) return true;
        if (button == GLFW.GLFW_MOUSE_BUTTON_RIGHT || button == GLFW.GLFW_MOUSE_BUTTON_MIDDLE) {
            StrategicCamera.rotate(dragX, dragY);
            return true;
        }
        return super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        // a focused text box or list keeps its keys: no map orders while typing
        if (getFocused() instanceof net.minecraft.client.gui.components.EditBox) return super.keyPressed(keyCode, scanCode, modifiers);
        // the commander's map first (its keys only act with something selected), then M closes the map
        if (dev.octocraft.client.army.ArmyMapUi.keyPressed(keyCode, modifiers)) return true;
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
        Lasso.cancel();
        brushing = false;
        StrategicCamera.deactivate();
    }
}
