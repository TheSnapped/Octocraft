package dev.octocraft.client.worldmap;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import dev.octocraft.client.ClientState;
import dev.octocraft.client.ClientTowns;
import dev.octocraft.client.DiplomacyScreen;
import dev.octocraft.client.LawScreen;
import dev.octocraft.client.MapMode;
import dev.octocraft.client.MapOverlayRenderer;
import dev.octocraft.client.StrategicMapScreen;
import dev.octocraft.client.StrategicUi;
import dev.octocraft.client.TownsScreen;
import dev.octocraft.world.Nation;
import dev.octocraft.world.Relation;
import dev.octocraft.world.SettlerConvoy;
import dev.octocraft.world.TownRecord;
import dev.octocraft.world.WorldSnapshot;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ChunkPos;
import org.joml.Matrix4f;
import org.lwjgl.glfw.GLFW;

/**
 * The whole world at once, Dynmap style: zoom from the planet down to single blocks over a tiled base map, with
 * nation territory, names, towns, settler convoys and friendly players on top. Click a nation to select it.
 */
public class WorldMapScreen extends Screen implements StrategicUi {
    private static final int GOLD = 0xFFE0C060, TEXT = 0xFFD8D8D8, DIM = 0xFF9A9A9A, OCEAN = 0xFF1C2448;
    private static final double MIN_BPP = 0.25, MAX_BPP = 96;   // blocks per GUI pixel

    // view survives closing and reopening
    private static double centreX = Double.NaN, centreZ, bpp = 24;
    @Nullable private static UUID selected;

    private final Screen parent;
    private boolean dragged;
    private int seenVersion;

    public WorldMapScreen(Screen parent) {
        super(Component.translatable("ui.octocraft.worldmap"));
        this.parent = parent;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    protected void init() {
        MapTiles.init();
        seenVersion = ClientState.version;
        if (Double.isNaN(centreX) && minecraft.player != null) {
            centreX = minecraft.player.getX();
            centreZ = minecraft.player.getZ();
        }
        // map modes
        int bx = 6;
        for (MapMode m : new MapMode[] {MapMode.POLITICAL, MapMode.DIPLOMACY, MapMode.TERRAIN}) {
            Component label = m == mode() ? Component.literal("» ").append(m.title()) : m.title();
            addRenderableWidget(Button.builder(label, b -> { StrategicMapScreen.mode = m; rebuildWidgets(); }).bounds(bx, 6, 80, 18).build());
            bx += 84;
        }
        addRenderableWidget(Button.builder(Component.translatable("ui.octocraft.worldmap.me"), b -> {
            centreX = minecraft.player.getX();
            centreZ = minecraft.player.getZ();
        }).bounds(bx + 8, 6, 70, 18).build());

        Nation mine = ClientState.myNation();
        int rx = width - 156;
        if (mine != null) {
            addRenderableWidget(Button.builder(Component.translatable("ui.octocraft.laws"), b -> minecraft.setScreen(new LawScreen(this)))
                    .bounds(rx, 6, 48, 18).build());
            addRenderableWidget(Button.builder(Component.translatable("ui.octocraft.towns"), b -> minecraft.setScreen(new TownsScreen(this)))
                    .bounds(rx + 50, 6, 48, 18).build());
            addRenderableWidget(Button.builder(Component.translatable("ui.octocraft.diplomacy"),
                    b -> minecraft.setScreen(new DiplomacyScreen(this, selected))).bounds(rx + 100, 6, 50, 18).build());
        }
    }

    private static MapMode mode() {
        MapMode m = StrategicMapScreen.mode;
        return m == MapMode.DIPLOMACY || m == MapMode.TERRAIN ? m : MapMode.POLITICAL;
    }

    // ---- coordinates ---------------------------------------------------------------------------------
    private double toX(double sx) { return centreX + (sx - width / 2.0) * bpp; }
    private double toZ(double sy) { return centreZ + (sy - height / 2.0) * bpp; }
    private float sx(double x) { return (float) ((x - centreX) / bpp + width / 2.0); }
    private float sy(double z) { return (float) ((z - centreZ) / bpp + height / 2.0); }

    // ---- input ---------------------------------------------------------------------------------------
    @Override
    public boolean mouseScrolled(double mx, double my, double dx, double dy) {
        double wx = toX(mx), wz = toZ(my);
        bpp = Mth.clamp(bpp * Math.pow(0.8, dy), MIN_BPP, MAX_BPP);
        centreX = wx - (mx - width / 2.0) * bpp;           // keep the point under the cursor in place
        centreZ = wz - (my - height / 2.0) * bpp;
        return true;
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        dragged = false;
        return super.mouseClicked(mx, my, button);
    }

    @Override
    public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
        if (super.mouseDragged(mx, my, button, dx, dy)) return true;
        centreX -= dx * bpp;
        centreZ -= dy * bpp;
        if (Math.abs(dx) + Math.abs(dy) > 0.5) dragged = true;
        return true;
    }

    @Override
    public boolean mouseReleased(double mx, double my, int button) {
        boolean handled = super.mouseReleased(mx, my, button);
        if (!handled && !dragged && button == 0 && my > 28) {
            UUID owner = ClientState.snapshot.claims.get(ChunkPos.asLong(Mth.floor(toX(mx)) >> 4, Mth.floor(toZ(my)) >> 4));
            selected = owner;
            StrategicMapScreen.select(owner);
            rebuildWidgets();
        }
        return true;
    }

    @Override
    public void tick() {
        long win = minecraft.getWindow().getWindow();
        double step = bpp * 12;
        if (getFocused() == null) {
            if (GLFW.glfwGetKey(win, GLFW.GLFW_KEY_W) == GLFW.GLFW_PRESS) centreZ -= step;
            if (GLFW.glfwGetKey(win, GLFW.GLFW_KEY_S) == GLFW.GLFW_PRESS) centreZ += step;
            if (GLFW.glfwGetKey(win, GLFW.GLFW_KEY_A) == GLFW.GLFW_PRESS) centreX -= step;
            if (GLFW.glfwGetKey(win, GLFW.GLFW_KEY_D) == GLFW.GLFW_PRESS) centreX += step;
        }
        if (seenVersion != ClientState.version) {
            seenVersion = ClientState.version;
            rebuildWidgets();
        }
    }

    @Override
    public void onClose() {
        minecraft.setScreen(parent);
    }

    // ---- drawing -------------------------------------------------------------------------------------
    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        g.fill(0, 0, width, height, OCEAN);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        renderBackground(g, mouseX, mouseY, partialTick);
        if (!MapTiles.present) {
            g.drawCenteredString(font, Component.translatable("ui.octocraft.worldmap.missing"), width / 2, height / 2 - 6, TEXT);
            g.drawCenteredString(font, "config/octocraft/worldmap/worldmap.json", width / 2, height / 2 + 6, DIM);
            for (var w : renderables) w.render(g, mouseX, mouseY, partialTick);
            return;
        }
        g.flush();
        drawTiles(g);
        drawLive(g);
        MapMode mode = mode();
        if (mode != MapMode.TERRAIN) {
            ClaimLayer.update(mode);
            float x0 = sx(ClaimLayer.cx0 * 16.0), y0 = sy(ClaimLayer.cz0 * 16.0);
            float x1 = sx((ClaimLayer.cx0 + ClaimLayer.w) * 16.0), y1 = sy((ClaimLayer.cz0 + ClaimLayer.h) * 16.0);
            quad(g, ClaimLayer.TEXTURE, x0, y0, x1, y1, 0, 0, 1, 1, true);
        }
        drawMarkers(g, mode);
        drawPanel(g, mouseX, mouseY);
        for (var w : renderables) w.render(g, mouseX, mouseY, partialTick);
    }

    /** base tiles at the level matching the zoom; a coarser tile stands in while a finer one loads */
    private void drawTiles(GuiGraphics g) {
        double realBpp = bpp / minecraft.getWindow().getGuiScale();
        int level = Mth.clamp((int) Math.floor(Math.log(Math.max(realBpp, 1)) / Math.log(2)), 0, MapTiles.levels - 1);
        int span = MapTiles.TILE << level;                  // blocks per tile
        int tx0 = Math.floorDiv((int) Math.floor(toX(0)), span), tx1 = Math.floorDiv((int) Math.floor(toX(width)), span);
        int tz0 = Math.floorDiv((int) Math.floor(toZ(0)), span), tz1 = Math.floorDiv((int) Math.floor(toZ(height)), span);
        for (int tz = tz0; tz <= tz1; tz++) {
            for (int tx = tx0; tx <= tx1; tx++) {
                float x0 = sx((double) tx * span), y0 = sy((double) tz * span);
                float x1 = sx((double) (tx + 1) * span), y1 = sy((double) (tz + 1) * span);
                ResourceLocation tex = MapTiles.get(level, tx, tz);
                if (tex != null) {
                    quad(g, tex, x0, y0, x1, y1, 0, 0, 1, 1, false);
                    continue;
                }
                // stand-in: the part of a coarser tile that covers this one
                for (int up = 1; level + up < MapTiles.levels; up++) {
                    int px = tx >> up, pz = tz >> up;
                    ResourceLocation p = MapTiles.get(level + up, px, pz);
                    if (p == null) continue;
                    float n = 1 << up;
                    float u = ((tx - (px << up)) / n), v = ((tz - (pz << up)) / n);
                    quad(g, p, x0, y0, x1, y1, u, v, u + 1 / n, v + 1 / n, false);
                    break;
                }
            }
        }
    }

    /** the real-blocks layer over the base map, once zoomed in to 4 blocks per pixel or closer */
    private void drawLive(GuiGraphics g) {
        if (bpp / minecraft.getWindow().getGuiScale() > 4) return;
        int r0x = Math.floorDiv(Mth.floor(toX(0)), 512), r1x = Math.floorDiv(Mth.floor(toX(width)), 512);
        int r0z = Math.floorDiv(Mth.floor(toZ(0)), 512), r1z = Math.floorDiv(Mth.floor(toZ(height)), 512);
        for (int rz = r0z; rz <= r1z; rz++) {
            for (int rx = r0x; rx <= r1x; rx++) {
                ResourceLocation t = LiveTiles.texture(rx, rz);
                if (t != null) quad(g, t, sx(rx * 512.0), sy(rz * 512.0), sx(rx * 512.0 + 512), sy(rz * 512.0 + 512), 0, 0, 1, 1, true);
            }
        }
    }

    private static void quad(GuiGraphics g, ResourceLocation tex, float x0, float y0, float x1, float y1,
                             float u0, float v0, float u1, float v1, boolean blend) {
        RenderSystem.setShader(GameRenderer::getPositionTexShader);
        RenderSystem.setShaderTexture(0, tex);
        if (blend) RenderSystem.enableBlend();
        Matrix4f m = g.pose().last().pose();
        BufferBuilder bb = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX);
        bb.addVertex(m, x0, y0, 0).setUv(u0, v0);
        bb.addVertex(m, x0, y1, 0).setUv(u0, v1);
        bb.addVertex(m, x1, y1, 0).setUv(u1, v1);
        bb.addVertex(m, x1, y0, 0).setUv(u1, v0);
        BufferUploader.drawWithShader(bb.buildOrThrow());
        if (blend) RenderSystem.disableBlend();
    }

    private void drawMarkers(GuiGraphics g, MapMode mode) {
        WorldSnapshot s = ClientState.snapshot;
        Nation mine = ClientState.myNation();
        // nation names, sized by the territory's width on screen
        if (mode != MapMode.TERRAIN) {
            ClaimLayer.labels.forEach((id, l) -> {
                Nation n = s.nations.get(id);
                if (n == null) return;
                float px = sx(l[0]), py = sy(l[1]);
                float widthPx = (float) ((l[4] - l[3]) / bpp);
                float scale = Mth.clamp(widthPx / Math.max(1, font.width(n.name)) * 0.8f, 0.6f, 4f);
                if (px < -200 || px > width + 200 || py < -50 || py > height + 50) return;
                g.pose().pushPose();
                g.pose().translate(px, py, 0);
                g.pose().scale(scale, scale, 1);
                g.drawString(font, n.name, -font.width(n.name) / 2, -4, 0xFFFFFFFF, true);
                g.pose().popPose();
            });
        }
        // towns: dots grow with the level; names once zoomed in enough (capitals always)
        for (TownRecord t : ClientTowns.towns()) {
            float px = sx(t.centre().getX()), py = sy(t.centre().getZ());
            if (px < -40 || px > width + 40 || py < -20 || py > height + 20) continue;
            Nation owner = t.nation() == null ? null : s.nations.get(t.nation());
            boolean capital = owner != null && t.id().equals(owner.capital);
            int r = 1 + t.tier().ordinal();
            int c = owner == null ? 0xFFBBBBBB : 0xFF000000 | owner.colour;
            g.fill((int) px - r - 1, (int) py - r - 1, (int) px + r + 1, (int) py + r + 1, 0xFF000000);
            g.fill((int) px - r, (int) py - r, (int) px + r, (int) py + r, capital ? GOLD : c);
            if (capital || bpp < 12) {
                String name = (capital ? "★ " : "") + t.name();
                g.drawString(font, name, (int) px + r + 3, (int) py - 4, capital ? GOLD : TEXT, true);
            }
        }
        // settler convoys of my nation
        long now = minecraft.level != null ? minecraft.level.getGameTime() : s.gameTime;
        for (SettlerConvoy v : s.convoys) {
            if (mine == null || !v.nation().equals(mine.id)) continue;
            double[] p = v.position(now);
            float px = sx(p[0]), py = sy(p[1]);
            g.fill((int) px - 2, (int) py - 2, (int) px + 2, (int) py + 2, 0xFF9FE09F);
            g.drawString(font, v.name(), (int) px + 4, (int) py - 4, 0xFF9FE09F, true);
        }
        // players I may see: me, my nation, my allies
        for (Player p : minecraft.level.players()) {
            Nation pn = s.nationOf(p.getUUID());
            boolean me = p == minecraft.player;
            boolean friend = mine != null && pn != null && (pn.id.equals(mine.id) || s.relation(mine.id, pn.id) == Relation.ALLIANCE);
            if (!me && !friend) continue;
            float px = sx(p.getX()), py = sy(p.getZ());
            g.fill((int) px - 2, (int) py - 2, (int) px + 3, (int) py + 3, me ? 0xFFFFFFFF : 0xFF60C0FF);
            g.drawString(font, p.getName().getString(), (int) px + 5, (int) py - 4, me ? 0xFFFFFFFF : 0xFF60C0FF, true);
        }
    }

    private void drawPanel(GuiGraphics g, int mouseX, int mouseY) {
        WorldSnapshot s = ClientState.snapshot;
        // cursor readout: block and lon/lat
        double wx = toX(mouseX), wz = toZ(mouseY);
        double k = 43008.0 * (1000.0 / MapTiles.scale) / 360.0;
        double lon = wx / k, lat = -wz / (k * 1.005);
        Nation under = s.owner(ChunkPos.asLong(Mth.floor(wx) >> 4, Mth.floor(wz) >> 4));
        String where = String.format("%d, %d   %.2f°%s %.2f°%s", Mth.floor(wx), Mth.floor(wz),
                Math.abs(lat), lat >= 0 ? "N" : "S", Math.abs(lon), lon >= 0 ? "E" : "W");
        g.fill(0, height - 14, width, height, 0xC0000000);
        g.drawString(font, where + (under != null ? "   " + under.name : ""), 6, height - 11, TEXT);
        String zoom = bpp >= 1 ? String.format("1 px = %.0f blocks", bpp) : String.format("%.0f px = 1 block", 1 / bpp);
        g.drawString(font, zoom, width - font.width(zoom) - 6, height - 11, DIM);

        // selected nation
        Nation sel = selected == null ? null : s.nations.get(selected);
        if (sel == null) return;
        Nation mine = ClientState.myNation();
        int x = width - 156, y = 30, w = 150;
        g.fill(x, y, x + w, y + 64, 0xD0101418);
        g.renderOutline(x, y, w, 64, 0xFF6B5A3A);
        g.fill(x + 6, y + 6, x + 16, y + 16, 0xFF000000 | sel.colour);
        g.drawString(font, sel.name, x + 20, y + 7, GOLD);
        long towns = ClientTowns.towns().stream().filter(t -> sel.id.equals(t.nation())).count();
        g.drawString(font, Component.translatable("ui.octocraft.worldmap.nation_info", s.claimCount(sel.id), towns), x + 6, y + 21, TEXT);
        TownRecord cap = sel.capital == null ? null : ClientTowns.town(sel.capital).orElse(null);
        g.drawString(font, cap == null ? Component.translatable("ui.octocraft.worldmap.no_capital")
                : Component.literal("★ " + cap.name()), x + 6, y + 33, cap == null ? DIM : GOLD);
        Component rel = mine == null ? Component.translatable("ui.octocraft.rel.none")
                : sel.id.equals(mine.id) ? Component.translatable("ui.octocraft.rel.own")
                : Component.translatable("ui.octocraft.rel." + s.relation(mine.id, sel.id).name().toLowerCase());
        int rc = mine == null ? DIM : 0xFF000000 | MapOverlayRenderer.relationColour(s, mine, sel);
        g.drawString(font, rel, x + 6, y + 45, rc);
    }
}
