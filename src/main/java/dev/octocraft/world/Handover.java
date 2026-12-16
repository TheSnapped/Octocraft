package dev.octocraft.world;

import dev.octocraft.town.TownData;
import java.util.Comparator;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.ChunkPos;

/**
 * A town changes hands whole: its land, people, buildings and stores go with it. What the old owner ran from there is
 * wound up: its supply lines out of the town end, and forces that called it home are based at another of its towns.
 */
public final class Handover {
    private Handover() {}

    public static void town(MinecraftServer server, WorldSnapshot s, TownRecord t, Nation to) {
        Nation from = t.nation() == null ? null : s.nations.get(t.nation());
        for (ChunkPos c : t.claims()) {
            UUID had = s.claims.get(c.toLong());
            if (had == null || from != null && had.equals(from.id)) s.claims.put(c.toLong(), to.id);
        }
        OctoWorld.get(server).setNation(server, t, to.id);
        if (to.capital == null) to.capital = t.id();
        if (from == null || from.id.equals(to.id)) return;
        s.supplyLines.removeIf(l -> from.id.equals(l.nation) && t.id().equals(l.from));
        if (from.capitalMove != null && t.id().equals(from.capitalMove.town())) from.capitalMove = null;
        TownRecord next = largest(server, s, from.id);
        if (next == null) next = largest(server, null, from.id);             // every one of them occupied
        if (t.id().equals(from.capital)) {
            from.capital = next == null ? null : next.id();
            if (next != null) dev.octocraft.world.diplo.DiplomacyService.broadcast(server, net.minecraft.network.chat.Component.literal(
                    "§6" + from.name + " has lost " + t.name() + ": " + next.name() + " is its capital now."));
        }
        TownRecord home = from.capital == null ? null : OctoWorld.get(server).town(from.capital).orElse(next);
        for (int i = 0; i < s.divisions.size(); i++) {
            var d = s.divisions.get(i);
            if (from.id.equals(d.nation) && t.id().equals(d.home) && home != null) d.home = home.id();
        }
        for (var f : s.fleets) if (from.id.equals(f.nation) && t.id().equals(f.home)) f.home = null;
    }

    /** its largest town ({@code free}: of those not occupied) */
    @Nullable
    static TownRecord largest(MinecraftServer server, @Nullable WorldSnapshot free, UUID nation) {
        TownData td = TownData.get(server);
        return OctoWorld.get(server).towns().stream().filter(t -> nation.equals(t.nation()) && (free == null || !free.occupations.containsKey(t.id())))
                .max(Comparator.comparingInt(t -> td.state(t.id()).population)).orElse(null);
    }
}
