package dev.octocraft.war;

import dev.octocraft.network.OctoNetwork;
import dev.octocraft.world.Nation;
import dev.octocraft.world.WorldSnapshot;
import dev.octocraft.world.tech.TechService;
import java.util.UUID;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;

/**
 * The field manuals: how a regiment has been taught to fight (docs/TECH_TREE.md, "Ways of fighting"). A technology opens a manual to
 * the nation; a regiment raised from then on knows it, an older one learns it by drill in barracks or standing idle on its own
 * nation's land, and fights by the old one until then. With the tree off every regiment fights as it did before there was one.
 */
public enum Manual {
    LINE(1836, "Line and column", null, 0.5, "Close order, shoulder to shoulder: volleys on command, then the bayonet. No loose order, and only a force"
            + " that is half light troops can skirmish."),
    SCREENS(1857, "Skirmish screens", "manual:skirmish", 0.25, "Riflemen ahead in pairs, the line behind them: loose order, and skirmishing with a quarter of light troops.");

    /** days of drill a green regiment needs for a new manual; a veteran one half */
    public static double DAYS = 6;

    public final int year;
    public final String title, help;
    /** the share of light troops that lets the whole force skirmish */
    public final double skirmish;
    private final String key;

    Manual(int year, String title, String key, double skirmish, String help) {
        this.year = year;
        this.title = title;
        this.key = key;
        this.skirmish = skirmish;
        this.help = help;
    }

    /** the newest manual this nation has */
    public static Manual known(WorldSnapshot w, Nation n) {
        Manual m = LINE;
        for (Manual x : values()) if (x.key == null || TechService.allowed(w, n, x.key)) m = x;
        return m;
    }

    /** the one this force fights by */
    public static Manual of(Division d) { return d.manual < 0 || d.manual >= values().length ? SCREENS : values()[d.manual]; }

    /** days of drill left before it knows the next one */
    public static double left(Division d) { return Math.max(0, DAYS * (1 - 0.5 * Math.min(1, d.xp)) - d.manualDrill); }

    /** {@code days} of drill for every force; called by LawService's minute, which saves and syncs */
    public static void tick(MinecraftServer server, WorldSnapshot w, double days) {
        for (Division d : w.divisions) {
            Nation n = w.nations.get(d.nation);
            if (n == null) continue;
            int best = known(w, n).ordinal();
            if (d.manual < 0 || d.manual > best) { d.manual = best; d.manualDrill = 0; }     // raised by the newest; or the world went back an age
            if (d.manual >= best) continue;
            UUID land = w.claims.get(ChunkPos.asLong((int) Math.floor(d.x) >> 4, (int) Math.floor(d.z) >> 4));
            if (d.placed && (d.status != Division.Status.IDLE || !d.nation.equals(land))) continue;
            d.manualDrill += days;
            if (left(d) > 0) continue;
            d.manual++;
            d.manualDrill = 0;
            for (ServerPlayer p : server.getPlayerList().getPlayers())
                if (n.members.contains(p.getUUID())) OctoNetwork.feedback(p, Component.literal(d.name + " now fights by a new manual: " + of(d).title + ". " + of(d).help));
        }
    }
}
