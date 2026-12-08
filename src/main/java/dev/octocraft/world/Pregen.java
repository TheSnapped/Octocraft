package dev.octocraft.world;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import dev.octocraft.Octocraft;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.status.ChunkStatus;

import java.util.ArrayDeque;
import java.util.Comparator;
import java.util.Deque;

/**
 * /octocraft pregen &lt;radius in chunks&gt; [x z] | stop | status: generates (or on the Earth map, loads and saves)
 * every chunk in a square round a point ahead of the players, a few dozen at a time on the world generator's own
 * threads, so the server never stalls. Distant Horizons then builds its far view from them. The work goes on
 * across restarts of the command (not of the server) and backs off when the server is busy (a tick over 40 ms).
 */
public final class Pregen {
    private Pregen() {}

    private static final TicketType<ChunkPos> TICKET = TicketType.create("octocraft_pregen", Comparator.comparingLong(ChunkPos::toLong), 300);

    /** chunks asked for at once at most, and fewer when the server is busy */
    static int IN_FLIGHT = 48;

    private static ServerLevel level;
    private static int cx, cz, radius;
    /** where in the spiral it has got to */
    private static long next, total, done;
    private static final Deque<ChunkPos> WAITING = new ArrayDeque<>();
    private static long started, lastReport;

    public static void register(CommandDispatcher<CommandSourceStack> d) {
        d.register(Commands.literal("octocraft").requires(s -> s.hasPermission(2))
                .then(Commands.literal("pregen")
                        .then(Commands.literal("stop").executes(c -> { String m = stop(); c.getSource().sendSuccess(() -> Component.literal(m), true); return 1; }))
                        .then(Commands.literal("status").executes(c -> { c.getSource().sendSuccess(() -> Component.literal(status()), false); return 1; }))
                        .then(Commands.argument("radius", IntegerArgumentType.integer(1, 2000))
                                .executes(c -> start(c.getSource(), IntegerArgumentType.getInteger(c, "radius"),
                                        (int) Math.floor(c.getSource().getPosition().x) >> 4, (int) Math.floor(c.getSource().getPosition().z) >> 4))
                                .then(Commands.argument("x", IntegerArgumentType.integer())
                                        .then(Commands.argument("z", IntegerArgumentType.integer())
                                                .executes(c -> start(c.getSource(), IntegerArgumentType.getInteger(c, "radius"),
                                                        IntegerArgumentType.getInteger(c, "x") >> 4, IntegerArgumentType.getInteger(c, "z") >> 4)))))));
    }

    static int start(CommandSourceStack src, int r, int x, int z) {
        if (level != null) stop();
        level = src.getLevel();
        cx = x;
        cz = z;
        radius = r;
        next = 0;
        done = 0;
        total = (long) (2 * r + 1) * (2 * r + 1);
        started = System.currentTimeMillis();
        lastReport = started;
        src.sendSuccess(() -> Component.literal(String.format("Generating %,d chunks round %d, %d (%d blocks each way)", total, x << 4, z << 4, r << 4)), true);
        return 1;
    }

    static String stop() {
        if (level == null) return "Nothing is being generated.";
        ServerChunkCache cache = level.getChunkSource();
        for (ChunkPos p : WAITING) cache.removeRegionTicket(TICKET, p, 0, p);
        WAITING.clear();
        String m = String.format("Stopped at %,d of %,d chunks.", done, total);
        level = null;
        return m;
    }

    static String status() {
        if (level == null) return "Nothing is being generated.";
        double secs = (System.currentTimeMillis() - started) / 1000.0, rate = done / Math.max(1, secs);
        return String.format("%,d of %,d chunks (%.0f%%), %.0f a second, about %s left", done, total, 100.0 * done / total, rate,
                rate <= 0 ? "?" : minutes((total - done) / rate));
    }

    private static String minutes(double s) { return s < 90 ? Math.round(s) + " s" : Math.round(s / 60) + " min"; }

    /** the n-th chunk of a square spiral out from the centre */
    static ChunkPos spiral(long n) {
        if (n == 0) return new ChunkPos(cx, cz);
        long k = (long) Math.ceil((Math.sqrt(n + 1) - 1) / 2);      // the ring
        long side = 2 * k, start = (2 * k - 1) * (2 * k - 1), m = n - start;
        long x, z;
        if (m < side) { x = k; z = -k + 1 + m; }
        else if (m < 2 * side) { x = k - 1 - (m - side); z = k; }
        else if (m < 3 * side) { x = -k; z = k - 1 - (m - 2 * side); }
        else { x = -k + 1 + (m - 3 * side); z = -k; }
        return new ChunkPos((int) (cx + x), (int) (cz + z));
    }

    public static void tick(MinecraftServer server) {
        if (level == null) return;
        ServerChunkCache cache = level.getChunkSource();
        // the finished ones let go (they unload and are saved by the game in its own time)
        int finished = 0;
        for (var it = WAITING.iterator(); it.hasNext(); ) {
            ChunkPos p = it.next();
            if (cache.getChunk(p.x, p.z, ChunkStatus.FULL, false) != null) {
                cache.removeRegionTicket(TICKET, p, 0, p);
                it.remove();
                done++;
                finished++;
            }
        }
        // ask for more, fewer if the server is falling behind
        float mspt = server.getAverageTickTimeNanos() / 1e6f;
        int cap = mspt > 40 ? IN_FLIGHT / 4 : mspt > 30 ? IN_FLIGHT / 2 : IN_FLIGHT;
        while (WAITING.size() < cap && next < total) {
            ChunkPos p = spiral(next++);
            cache.addRegionTicket(TICKET, p, 0, p);
            WAITING.add(p);
        }
        long now = System.currentTimeMillis();
        if (now - lastReport > 30000) {
            lastReport = now;
            String s = status();
            Octocraft.LOGGER.info("Pregen: {}", s);
            for (var pl : server.getPlayerList().getPlayers()) if (pl.hasPermissions(2)) pl.displayClientMessage(Component.literal("Generating: " + s), true);
        }
        if (next >= total && WAITING.isEmpty()) {
            String m = String.format("Finished: %,d chunks in %s.", total, minutes((now - started) / 1000.0));
            Octocraft.LOGGER.info("Pregen: {}", m);
            for (var pl : server.getPlayerList().getPlayers()) if (pl.hasPermissions(2)) pl.sendSystemMessage(Component.literal(m));
            level = null;
        }
    }
}
