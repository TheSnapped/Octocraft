package dev.octocraft.war.navy;

import dev.octocraft.world.Relation;
import dev.octocraft.world.WorldSnapshot;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

/**
 * Sea mines (the technology of that name, 1898). A fleet of steamers takes mines aboard in its home port and lays them
 * at a point ({@link Fleet.Mission#LAY_MINES}): a field, kept in the world, with so many mines in it. Enemy ships that
 * steam through it strike them, sinking or crippling whoever does; the more mines, the likelier. Every one that goes
 * off is one fewer. A field over an enemy port's approaches shuts it to shipping like a blockade. Corvettes, torpedo
 * cruisers and destroyers sweep: lying in an enemy field they clear it, at some risk. Nobody sees an enemy field until
 * a ship of theirs, or a friend's, has found it.
 */
public final class Mines {
    private Mines() {}

    public static final String ITEM = "octocraft:sea_mines";
    /** blocks a field reaches from its middle; the most mines one holds */
    public static double RADIUS = 70;
    public static int FIELD_MAX = 120;
    /** mines laid a second by a whole fleet, and swept a second by each sweeping ship */
    public static int LAY_RATE = 3;
    public static double SWEEP_RATE = 0.35;
    /** a ship under way through a field: the chance a second of striking one, per mine in it (at most STRIKE_MAX) */
    public static double STRIKE = 0.0016, STRIKE_MAX = 0.14;
    /** the hull points a mine takes off, at least and at most */
    public static double DAMAGE = 140, DAMAGE_MAX = 260;
    /** an enemy field with this many mines over a port's approaches shuts it */
    public static int SHUTS = 12;

    private static final Random RND = new Random();

    /** one field */
    public static final class Field {
        public final UUID id, nation;
        public final double x, z;
        public double count;
        /** the nations that have found it out */
        public final Set<UUID> known = new HashSet<>();

        public Field(UUID id, UUID nation, double x, double z, double count) {
            this.id = id;
            this.nation = nation;
            this.x = x;
            this.z = z;
            this.count = count;
        }

        public CompoundTag toTag() {
            CompoundTag t = new CompoundTag();
            t.putUUID("id", id);
            t.putUUID("nation", nation);
            t.putDouble("x", x);
            t.putDouble("z", z);
            t.putDouble("n", count);
            ListTag k = new ListTag();
            for (UUID u : known) k.add(net.minecraft.nbt.StringTag.valueOf(u.toString()));
            t.put("known", k);
            return t;
        }

        public static Field fromTag(CompoundTag t) {
            Field f = new Field(t.getUUID("id"), t.getUUID("nation"), t.getDouble("x"), t.getDouble("z"), t.getDouble("n"));
            for (Tag k : t.getList("known", Tag.TAG_STRING)) f.known.add(UUID.fromString(k.getAsString()));
            return f;
        }
    }

    /** mines a ship can carry on her deck */
    public static int deck(ShipClass c) {
        return switch (c) {
            case DESTROYER, TORPEDO_CRUISER, STEAM_CORVETTE, FRIGATE -> 12;
            case STEEL_STEAMER, TROOPSHIP, STEAM_CLIPPER -> 30;
            default -> 0;
        };
    }

    public static boolean sweeps(ShipClass c) {
        return c == ShipClass.DESTROYER || c == ShipClass.TORPEDO_CRUISER || c == ShipClass.STEAM_CORVETTE;
    }

    /** takes mines aboard from the home port's stock; the reason it can't lay any, or null */
    static String load(MinecraftServer server, Fleet f) {
        int room = 0;
        for (Fleet.Ship s : f.ships) room += deck(s.cls);
        if (room == 0) return f.name + " has no ship that can carry mines: send steamers, corvettes, torpedo cruisers or destroyers.";
        int have = f.stores.getOrDefault(ITEM, 0);
        if (f.status == Fleet.Status.IN_PORT && f.home != null && have < room) {
            var st = dev.octocraft.town.TownData.get(server).state(f.home);
            int got = st.take(dev.octocraft.registry.ModItems.SEA_MINES.get(), room - have);
            if (got > 0) {
                f.stores.merge(ITEM, got, Integer::sum);
                dev.octocraft.vehicle.Supply.syncTown(server, f.home, st);
            }
            have += got;
        }
        return have > 0 ? null : f.name + " has no mines aboard: they are loaded in its home port, from the town's stock.";
    }

    /** once a second, on station: the fleet lays what it has into the field here */
    static void lay(MinecraftServer server, WorldSnapshot w, Fleet f) {
        int have = f.stores.getOrDefault(ITEM, 0);
        if (have > 0) {
            Field at = null;
            for (Field m : w.mines) if (m.nation.equals(f.nation) && Math.hypot(m.x - f.x, m.z - f.z) < RADIUS * 0.6) at = m;
            if (at == null) w.mines.add(at = new Field(UUID.randomUUID(), f.nation, f.x, f.z, 0));
            int n = (int) Math.min(Math.min(LAY_RATE, have), FIELD_MAX - at.count);
            at.count += Math.max(0, n);
            if (n > 0) {
                f.stores.put(ITEM, have - n);
                if (have > n) return;
            }
            Fleets.tell(server, w, f.nation, f.name + " has laid a minefield at " + (int) at.x + ", " + (int) at.z + ": " + (int) at.count + " mines.");
        }
        f.stores.remove(ITEM, 0);
        f.mission = Fleet.Mission.RETURN;
        f.points.clear();
    }

    /** once a second: what the fields do to the ships in them, and what the sweepers do to the fields */
    static void tick(MinecraftServer server, WorldSnapshot w) {
        if (w.mines.isEmpty()) return;
        for (Field m : new ArrayList<>(w.mines)) {
            for (Fleet f : w.fleets) {
                if (m.count < 1 || f.ships.isEmpty() || f.status == Fleet.Status.IN_PORT || !w.fights(f.nation, m.nation)) continue;
                if (Math.hypot(f.x - m.x, f.z - m.z) > RADIUS) continue;
                boolean still = f.status == Fleet.Status.ON_STATION, known = m.known.contains(f.nation);
                int sweepers = 0;
                for (Fleet.Ship s : f.ships) if (sweeps(s.cls)) sweepers++;
                if (sweepers > 0 && known && f.fighting == null) {                           // on the charts: the sweeps go ahead
                    m.count -= Math.min(m.count, sweepers * SWEEP_RATE * (still ? 1 : 0.4));
                    if (m.count < 1) Fleets.tell(server, w, f.nation, f.name + " has swept the minefield at " + (int) m.x + ", " + (int) m.z + ".");
                }
                double chance = Math.min(STRIKE_MAX, m.count * STRIKE) * (still ? 0.15 : 1) * (sweepers > 0 && known ? 0.2 : 1);
                if (m.count >= 1 && RND.nextDouble() < chance) strike(server, w, m, f, f.ships.get(RND.nextInt(f.ships.size())));
            }
            if (m.count < 1) w.mines.remove(m);
        }
    }

    /** one goes off under a ship */
    public static void strike(MinecraftServer server, WorldSnapshot w, Field m, Fleet f, Fleet.Ship s) {
        m.count -= 1;
        boolean news = m.known.add(f.nation);
        s.hp -= DAMAGE + RND.nextDouble() * (DAMAGE_MAX - DAMAGE);
        boolean lost = s.hp <= 0;
        if (lost) f.ships.remove(s);
        var level = server.overworld();
        BlockPos p = BlockPos.containing(f.x, level.getSeaLevel(), f.z);
        if (level.isLoaded(p)) {
            level.sendParticles(net.minecraft.core.particles.ParticleTypes.EXPLOSION_EMITTER, f.x, p.getY() + 1, f.z, 2, 2, 1, 2, 0);
            level.sendParticles(net.minecraft.core.particles.ParticleTypes.SPLASH, f.x, p.getY() + 3, f.z, 200, 3, 6, 3, 0.4);
            level.playSound(null, p, dev.octocraft.registry.ModSounds.EXPLOSION.get(), net.minecraft.sounds.SoundSource.HOSTILE, 10f, 0.6f);
        }
        String name = s.name + " (" + s.cls.title() + ")";
        Fleets.tell(server, w, f.nation, "§c" + name + (lost ? " struck a mine and sank" : " has struck a mine") + " at " + (int) f.x + ", " + (int) f.z + "."
                + (news ? " The minefield is on your charts now: corvettes, torpedo cruisers and destroyers can sweep it." : ""));
        Fleets.tell(server, w, m.nation, "§aAn enemy " + s.cls.title() + (lost ? " was sunk by" : " struck") + " one of our mines at " + (int) m.x + ", " + (int) m.z + ".");
        if (lost) NavalOps.flagshipLost(server, w, f, s, level.getGameTime());
    }

    /** the enemy field that shuts the port at {@code quay}, or null */
    static Field over(WorldSnapshot w, UUID nation, BlockPos quay) {
        for (Field m : w.mines)
            if (m.count >= SHUTS && w.fights(nation, m.nation) && Math.hypot(m.x - quay.getX(), m.z - quay.getZ()) < RADIUS * 1.6) return m;
        return null;
    }

    /** the fields a nation knows: its own, its allies', and the enemy's it has found */
    public static ListTag live(WorldSnapshot w, UUID nation) {
        ListTag out = new ListTag();
        if (nation == null) return out;
        for (Field m : w.mines) {
            boolean own = m.nation.equals(nation) || w.relation(m.nation, nation) == Relation.ALLIANCE;
            if (!own && !m.known.contains(nation)) continue;
            CompoundTag t = new CompoundTag();
            t.putDouble("x", m.x);
            t.putDouble("z", m.z);
            t.putInt("n", (int) m.count);
            t.putBoolean("own", own);
            out.add(t);
        }
        return out;
    }
}
