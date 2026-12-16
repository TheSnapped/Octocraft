package dev.octocraft.client.worldmap;

import dev.octocraft.Octocraft;
import dev.octocraft.client.ClientTowns;
import dev.octocraft.network.ExplorePayload;
import dev.octocraft.network.ExploredPayload;
import dev.octocraft.world.Explorers;
import dev.octocraft.world.TownRecord;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.io.ByteArrayInputStream;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.zip.InflaterInputStream;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.world.level.ChunkPos;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * The client's side of the explorers (server: {@link Explorers}): asks for the areas they have surveyed, has
 * {@link LiveTiles} draw them, and shows the explorers and the edge of the known land on the world map. Which areas
 * this player already has is kept beside the live map's tiles, so only new ones are sent.
 */
public final class ExploredMap {
    private static UUID owner;
    private static final LongArrayList have = new LongArrayList();
    private static final LongOpenHashSet set = new LongOpenHashSet();
    /** the edge of the known land: x, z (areas), 1 = along the top, 0 = down the left side */
    private static final List<int[]> edge = new ArrayList<>();
    private static boolean edgeStale, unsaved;
    private static int ticks;
    public static List<ExploredPayload.Party> parties = List.of();

    private ExploredMap() {}

    static void tick() {
        if (++ticks % 40 != 0 || Minecraft.getInstance().getConnection() == null) return;
        if (owner != null || ClientTowns.towns().stream().anyMatch(t -> t.nation() != null)) ask();
    }

    private static void ask() { PacketDistributor.sendToServer(new ExplorePayload(have.size(), Explorers.ASK, 0, 0, "")); }

    public static void send(double x, double z) {
        PacketDistributor.sendToServer(new ExplorePayload(have.size(), Explorers.TO_SPOT, (int) Math.floor(x), (int) Math.floor(z), ""));
    }

    /** an order for a whole region (Explorers.ONE_TO_REGION, ALL_TO_REGION), or FREE */
    public static void order(int op, String region) {
        PacketDistributor.sendToServer(new ExplorePayload(have.size(), op, 0, 0, region));
    }

    private static final java.util.Map<String, Double> known = new java.util.HashMap<>();
    private static int knownAt = -1;

    /** how much of a region the nation knows, 0 to 1 */
    public static double known(String region) {
        if (knownAt != have.size()) {
            known.clear();
            knownAt = have.size();
        }
        return known.computeIfAbsent(region, r -> dev.octocraft.world.Regions.known(r, set::contains));
    }

    public static void on(ExploredPayload p) {
        parties = p.parties();
        if (!p.owner().equals(owner)) {
            save();
            owner = p.owner();
            load();
        }
        if (p.start() != have.size()) {
            if (have.size() <= p.total()) return;              // an answer to an older question: the next one is right
            have.clear();                                      // not the world we knew: from the beginning
            set.clear();
            edgeStale = unsaved = true;
            if (p.start() != 0) return;
        }
        for (ExploredPayload.Area a : p.areas()) {
            try (var in = new InflaterInputStream(new ByteArrayInputStream(a.colours()))) {
                byte[] c = in.readNBytes(Explorers.BLOCKS * Explorers.BLOCKS);
                if (c.length == Explorers.BLOCKS * Explorers.BLOCKS) LiveTiles.surveyed(a.cell(), c);
            } catch (Exception e) {
                Octocraft.LOGGER.warn("explored area unreadable: {}", e.toString());
            }
            have.add(a.cell());
            set.add(a.cell());
            edgeStale = unsaved = true;
        }
    }

    private static Path file() { return LiveTiles.folder().resolve("explored_" + owner + ".dat"); }

    private static void load() {
        have.clear();
        set.clear();
        edgeStale = true;
        unsaved = false;
        try {
            if (!Files.exists(file())) return;
            ByteBuffer b = ByteBuffer.wrap(Files.readAllBytes(file()));
            while (b.remaining() >= 8) have.add(b.getLong());
            set.addAll(have);
        } catch (Exception e) {
            Octocraft.LOGGER.warn("explored areas unreadable: {}", e.toString());
        }
    }

    /** after the live map's tiles are saved (so a crash between never loses an area) */
    static void save() {
        if (owner == null || !unsaved) return;
        try {
            ByteBuffer b = ByteBuffer.allocate(have.size() * 8);
            for (int i = 0; i < have.size(); i++) b.putLong(have.getLong(i));
            Files.createDirectories(LiveTiles.folder());
            Files.write(file(), b.array());
            unsaved = false;
        } catch (Exception e) {
            Octocraft.LOGGER.warn("explored areas not saved: {}", e.toString());
        }
    }

    static void clear() {
        save();
        owner = null;
        knownAt = -1;
        have.clear();
        set.clear();
        edge.clear();
        unsaved = false;
        parties = List.of();
    }

    /** how many areas the nation's explorers have surveyed (that this client knows of) */
    public static int size() { return have.size(); }

    private static void edges() {
        edgeStale = false;
        edge.clear();
        for (int i = 0; i < have.size(); i++) {
            int x = ChunkPos.getX(have.getLong(i)), z = ChunkPos.getZ(have.getLong(i));
            if (!set.contains(ChunkPos.asLong(x, z - 1))) edge.add(new int[] {x, z, 1});
            if (!set.contains(ChunkPos.asLong(x, z + 1))) edge.add(new int[] {x, z + 1, 1});
            if (!set.contains(ChunkPos.asLong(x - 1, z))) edge.add(new int[] {x, z, 0});
            if (!set.contains(ChunkPos.asLong(x + 1, z))) edge.add(new int[] {x + 1, z, 0});
        }
    }

    /** the edge of the known land and the explorers; returns what to say about the one under the mouse, or null */
    static String draw(GuiGraphics g, WorldMapScreen m, int mx, int my, long now) {
        if (edgeStale) edges();
        double n = Explorers.BLOCKS;
        g.drawManaged(() -> {
            for (int[] e : edge) {
                int x0 = (int) m.sx(e[0] * n), y0 = (int) m.sy(e[1] * n);
                int x1 = (int) m.sx((e[0] + e[2]) * n), y1 = (int) m.sy((e[1] + 1 - e[2]) * n);
                if (x1 < 0 || y1 < 0 || x0 > m.width || y0 > m.height) continue;
                g.fill(x0, y0, x1 + 1, y1 + 1, 0x90F0DC9C);
            }
        });
        String hover = null;
        for (ExploredPayload.Party p : parties) {
            double[] at = p.position(now);
            int px = (int) m.sx(at[0]), py = (int) m.sy(at[1]);
            if (px < -10 || py < -10 || px > m.width + 10 || py > m.height + 10) continue;
            g.fill(px - 3, py - 3, px + 3, py + 3, 0xFF2A1C10);
            g.fill(px - 2, py - 2, px + 2, py + 2, 0xFFF0B040);
            if (Math.abs(mx - px) > 5 || Math.abs(my - py) > 5) continue;
            String town = ClientTowns.town(p.town()).map(TownRecord::name).orElse("?");
            hover = "Explorer from " + town + ", " + switch (p.doing()) {
                case Explorers.SURVEYING -> "surveying new land";
                case Explorers.WAITING -> "waiting";
                case Explorers.HOMEWARD -> "walking home";
                default -> "on the move";
            } + (p.region().isEmpty() ? "" : ", sent to " + dev.octocraft.world.Regions.name(p.region())) + " (" + p.surveyed() + (p.surveyed() == 1 ? " area" : " areas") + " explored)";
        }
        return hover;
    }

    /** the Explore job's line in a town's job list */
    public static String status(UUID town) {
        int out = 0, areas = 0;
        for (ExploredPayload.Party p : parties) {
            if (!p.town().equals(town)) continue;
            out++;
            areas += p.surveyed();
        }
        return out == 0 ? "" : out + " out, " + areas + " areas";
    }
}
