package dev.octocraft.world;

import dev.octocraft.mixin.ChunkMapAccess;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.level.ChunkPos;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * The eagle view looking far from the player: while the camera is out over the nation's land, the server loads the
 * chunks around the camera (a ticket) and sends those, not the ones around the player, to that player's client
 * (see the ChunkMap mixin), so a mine forty chunks away can be watched and worked without walking there. Only the
 * player's own nation's land (and a little margin) can be looked at this way. The player's body stays put and its
 * own chunks stay loaded. Cleared when the view closes or moves back near the player, on logout, death or a change
 * of dimension.
 */
public final class EagleView {
    /** chunks around the camera loaded and sent (capped by the player's view distance) */
    public static final int RADIUS = 10;
    /** chunks past the nation's land the camera may still look */
    public static final int MARGIN = 3;
    /** blocks from its own nation's and allied divisions a player may look in the battle view */
    public static final double BATTLE_RANGE = 220;
    private static final TicketType<Integer> TICKET = TicketType.create("octocraft_eagle_view", Integer::compare);

    private record View(ServerLevel level, ChunkPos centre, int ticket) {}

    private static final Map<UUID, View> VIEWS = new HashMap<>();

    private static final int EDGE = 29_900_000 >> 4;

    private EagleView() {}

    public static void register() {
        NeoForge.EVENT_BUS.addListener(PlayerEvent.PlayerLoggedOutEvent.class, e -> {
            if (e.getEntity() instanceof ServerPlayer p) drop(p, false);
        });
        NeoForge.EVENT_BUS.addListener(PlayerEvent.PlayerChangedDimensionEvent.class, e -> {
            if (e.getEntity() instanceof ServerPlayer p) drop(p, true);
        });
        NeoForge.EVENT_BUS.addListener(PlayerEvent.PlayerRespawnEvent.class, e -> {
            if (e.getEntity() instanceof ServerPlayer p) drop(p, true);
        });
        NeoForge.EVENT_BUS.addListener(ServerStoppedEvent.class, e -> VIEWS.clear());
        NeoForge.EVENT_BUS.addListener(ServerTickEvent.Post.class, e -> {
            if (VIEWS.isEmpty() || e.getServer().getTickCount() % 20 != 0) return;
            for (UUID id : Set.copyOf(VIEWS.keySet())) {           // entities near the camera come and go: re-pair them
                ServerPlayer p = e.getServer().getPlayerList().getPlayer(id);
                if (p == null) VIEWS.remove(id);
                else if (centre(p) != null) p.serverLevel().getChunkSource().chunkMap.move(p);
            }
        });
    }

    /** where this player's chunks are centred instead of on the player, or null */
    public static ChunkPos centre(ServerPlayer p) {
        View v = VIEWS.get(p.getUUID());
        return v == null || v.level != p.level() ? null : v.centre;
    }

    /** the client's camera moved: look around (cx, cz), or back at the player when {@code on} is false */
    public static void set(ServerPlayer p, boolean on, int cx, int cz) {
        ChunkPos want = on && allowed(p, cx, cz) ? new ChunkPos(cx, cz) : null;
        View old = VIEWS.get(p.getUUID());
        if (old != null && old.level == p.level() && old.centre.equals(want)) return;
        if (old == null && want == null) return;
        release(old);
        if (want == null) VIEWS.remove(p.getUUID());
        else {
            View v = new View(p.serverLevel(), want, p.getId());
            v.level.getChunkSource().addRegionTicket(TICKET, want, RADIUS, v.ticket);
            VIEWS.put(p.getUUID(), v);
        }
        refresh(p);
    }

    private static void drop(ServerPlayer p, boolean inWorld) {
        View old = VIEWS.remove(p.getUUID());
        if (old == null) return;
        release(old);
        if (inWorld) refresh(p);
    }

    private static void release(View v) {
        if (v != null) v.level.getChunkSource().removeRegionTicket(TICKET, v.centre, RADIUS, v.ticket);
    }

    private static void refresh(ServerPlayer p) {
        var map = p.serverLevel().getChunkSource().chunkMap;
        ((ChunkMapAccess) map).octocraft$updateChunkTracking(p);
        map.move(p);
    }

    /** the camera may look here: near the player anyway, or on (or just off) the player's nation's land */
    public static boolean allowed(ServerPlayer p, int cx, int cz) {
        if (cx < -EDGE || cx > EDGE || cz < -EDGE || cz > EDGE) return false;      // beyond the world: a ticket there brings the server down
        ChunkPos at = p.chunkPosition();
        if (Math.max(Math.abs(at.x - cx), Math.abs(at.z - cz)) <= p.server.getPlayerList().getViewDistance()) return true;
        if (p.hasPermissions(2)) return true;
        if (p.level().dimension().equals(net.minecraft.world.level.Level.OVERWORLD)) {     // the battle view: over the troops
            var w = OctoWorldData.get(p.server).state;
            Nation n = w.nationOf(p.getUUID());
            if (n != null)
                for (var d : w.divisions)
                    if (d.placed && (d.nation.equals(n.id) || w.relation(n.id, d.nation) == Relation.ALLIANCE)
                            && Math.hypot(d.x - (cx * 16 + 8), d.z - (cz * 16 + 8)) <= BATTLE_RANGE + 16) return true;
        }
        Set<UUID> mine = new HashSet<>();
        for (TownRecord t : OctoWorld.get(p.server).towns())
            if (t.nation() != null && t.dimension().equals(p.level().dimension()) && SettlementService.manages(p.server, p.getUUID(), t)) {
                mine.add(t.nation());
                for (ChunkPos c : t.claims())
                    if (Math.max(Math.abs(c.x - cx), Math.abs(c.z - cz)) <= MARGIN) return true;
            }
        if (mine.isEmpty() || !p.level().dimension().equals(net.minecraft.world.level.Level.OVERWORLD)) return false;
        var claims = OctoWorldData.get(p.server).state.claims;
        for (int dx = -MARGIN; dx <= MARGIN; dx++)
            for (int dz = -MARGIN; dz <= MARGIN; dz++)
                if (mine.contains(claims.get(ChunkPos.asLong(cx + dx, cz + dz)))) return true;
        return false;
    }
}
