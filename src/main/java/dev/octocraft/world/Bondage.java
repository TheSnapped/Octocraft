package dev.octocraft.world;

import dev.octocraft.town.TownData;
import dev.octocraft.town.TownState;
import dev.octocraft.war.Division;
import dev.octocraft.world.law.LawService;
import dev.octocraft.world.law.Laws;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;

/**
 * Slavery in war (decided 2026-12-10). A nation under the slavery labour law whose division stands in an enemy
 * town (a player nation's or a native people's) while at war with it, with no enemy division close, carries people
 * off: a few every {@link #RAID_SECONDS} from the town's population, up to one captive per man in the division.
 * They march with the division and are put to work when it reaches one of its own towns: bonded workers who add to
 * the town's workforce, eat, but need no housing and are not counted for happiness or growth.
 * Abolition (free labour enacted) frees them: every bonded worker of the nation becomes a citizen of the town they
 * are in, and every captive still marching is let go into the division's home town.
 * Since 2026-12-14 bonded workers can also be bought, sold and moved (world/BondedTrade); abolition frees those still
 * on the way too, and a nation that has traded in people counts as slaveholding ({@link #slaveholding}).
 */
public final class Bondage {
    public static int RAID_SECONDS = 20;
    /** people carried off per raid: one for every this many men (at least one) */
    public static int MEN_PER_CAPTIVE = 40;
    /** an enemy division this close stops the raiding */
    public static double ENEMY_NEAR = 96;

    /** under the slavery labour law */
    public static boolean holdsSlaves(Nation n) {
        return n != null && "slavery".equals(n.laws.get(Laws.LABOUR.id));
    }

    /** has bought or sold people (BondedTrade) and not abolished since */
    public static boolean tradesInPeople(Nation n) {
        return n != null && n.peopleBought + n.peopleSold > 0 && !abolitionist(n);
    }

    /** counts as slaveholding for the war on slavery: keeps slaves, or has traded in people and not abolished */
    public static boolean slaveholding(Nation n) {
        return holdsSlaves(n) || tradesInPeople(n);
    }

    /** has abolished bound labour and keeps free labour: may make war on slavery (DiplomacyService.declareWar) */
    public static boolean abolitionist(Nation n) {
        return n != null && n.laws.containsKey(LawService.ABOLISHED)
                && "free_labour".equals(n.laws.getOrDefault(Laws.LABOUR.id, "free_labour"));
    }

    public static void tick(MinecraftServer server) {
        long now = server.overworld().getGameTime();
        if (now % (RAID_SECONDS * 20L) != 7) return;
        raid(server);
    }

    /** one round: raiding parties take captives, columns at home put theirs to work */
    public static void raid(MinecraftServer server) {
        OctoWorldData data = OctoWorldData.get(server);
        WorldSnapshot w = data.state;
        OctoWorld world = OctoWorld.get(server);
        TownData towns = TownData.get(server);
        boolean changed = false;
        for (Division d : w.divisions) {
            if (d.training() || !d.placed || !d.embarked.isEmpty()) continue;
            Nation n = w.nations.get(d.nation);
            if (n == null) continue;
            TownRecord t = world.townAt(Level.OVERWORLD, BlockPos.containing(d.x, 64, d.z)).orElse(null);
            if (t == null) continue;
            TownState st = towns.state(t.id());
            if (d.nation.equals(t.nation())) {                       // home with captives: put them to work
                if (d.captives > 0) {
                    if (holdsSlaves(n)) {
                        st.enslaved += d.captives;
                        tell(server, n, "§6" + d.name + " brought " + d.captives + " captives to " + t.name()
                                + ". They work there now, unpaid.");
                    } else {                                     // the law changed on the march: they go free here
                        st.population += d.captives;
                        tell(server, n, d.name + " let " + d.captives + " captives go free in " + t.name() + ".");
                    }
                    d.captives = 0;
                    changed = true;
                }
                continue;
            }
            if (!holdsSlaves(n) || t.nation() == null || w.relation(d.nation, t.nation()) != Relation.WAR) continue;
            if (enemyNear(w, d)) continue;
            int room = Math.max(0, d.men - d.captives);
            int k = Math.min(room, Math.max(1, d.men / MEN_PER_CAPTIVE));
            int fromFree = Math.min(k, Math.max(0, st.population));
            int fromBound = Math.min(k - fromFree, st.enslaved);
            if (fromFree + fromBound <= 0) continue;
            st.population -= fromFree;
            st.enslaved -= fromBound;
            d.captives += fromFree + fromBound;
            changed = true;
            Nation victim = w.nations.get(t.nation());
            tell(server, n, "§6" + d.name + " carried off " + (fromFree + fromBound) + " people from " + t.name()
                    + " (" + d.captives + " captives with the column). March them to one of your towns.");
            if (victim != null)
                tell(server, victim, "§c" + n.name + "'s " + d.name + " carried off " + (fromFree + fromBound) + " people from "
                        + t.name() + ".");
        }
        if (changed) {
            data.setDirty();
            towns.setDirty();
        }
    }

    private static boolean enemyNear(WorldSnapshot w, Division d) {
        for (Division e : w.divisions) {
            if (e == d || e.training() || !e.placed || !e.embarked.isEmpty()) continue;
            if (w.relation(d.nation, e.nation) != Relation.WAR) continue;
            double dx = e.x - d.x, dz = e.z - d.z;
            if (dx * dx + dz * dz < ENEMY_NEAR * ENEMY_NEAR) return true;
        }
        return false;
    }

    /** abolition: every bonded worker of the nation goes free where they are, every captive in the field goes home free */
    public static void free(MinecraftServer server, Nation n) {
        OctoWorldData data = OctoWorldData.get(server);
        TownData towns = TownData.get(server);
        int freed = 0;
        for (TownRecord t : OctoWorld.get(server).towns()) {
            if (!n.id.equals(t.nation())) continue;
            TownState st = towns.state(t.id());
            freed += st.enslaved;
            st.population += st.enslaved;
            st.enslaved = 0;
        }
        for (Division d : data.state.divisions) {
            if (!n.id.equals(d.nation) || d.captives <= 0) continue;
            TownState home = d.home == null ? null : towns.state(d.home);
            if (home != null) home.population += d.captives;
            freed += d.captives;
            d.captives = 0;
        }
        freed += BondedTrade.freeInTransit(server, data.state, n);     // people bought, sold or moved, still on the way
        towns.setDirty();
        data.setDirty();
        if (freed > 0) broadcast(server, "§a" + n.name + " has abolished slavery: " + freed + " people are free.");
    }

    static void tell(MinecraftServer server, Nation n, String msg) {
        for (ServerPlayer p : server.getPlayerList().getPlayers())
            if (n.members.contains(p.getUUID())) p.sendSystemMessage(Component.literal(msg));
    }

    static void broadcast(MinecraftServer server, String msg) {
        server.getPlayerList().broadcastSystemMessage(Component.literal(msg), false);
    }

    private Bondage() {}
}
