package dev.octocraft.world;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.LongArrayTag;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * A shipment between two towns: {@code vehicles} carriers of one type driving (sailing, running) along
 * {@code path} with real cargo taken from the source town's stockpile. After unloading they travel the path
 * back home empty (or with what the destination had no room for). Shown on the world map.
 *
 * @param line the supply line that sent it, 0 for an automatic request
 */
public final class Freight {
    public final UUID id, from, to;
    /** the owner (changes when a vehicle is captured) */
    public UUID nation;
    public final String carrier;
    public int line;
    /** vehicles in the convoy (road: one model each; rail: one train); drops when one is left behind */
    public int vehicles;
    public final Map<String, Integer> cargo;
    public long[] path;
    public long departed, arrives;
    public boolean returning;
    /** trains: the wagons behind the engine ({@link dev.octocraft.rail.Consist#of}); empty for other carriers */
    public String consist = "";
    /** a culture's locomotive instead of the nation's (test trains) */
    public String culture = "";
    /** {@link #line} of a test train from /octocraft train spawn: carries nothing real, vanishes at the end */
    public static final int TEST = -1;
    /** {@link #line} of a vehicle left on the road (crew killed or wrecked): stands still, can be looted */
    public static final int ABANDONED = -2;
    /**
     * {@link #line} of a vehicle a player took from a terminal (or captured): driven by hand. Road vehicles drive
     * freely (the path is just where it is, for the map); trains run along {@link #path} at the player's throttle,
     * {@link #drivePos} metres from its start. Kept stopped ({@link #frozen}) at its spot for the map.
     */
    public static final int PLAYER = -3;
    public double drivePos, driveSpeed;
    public int throttle;

    public boolean driven() { return line == PLAYER; }

    // ---- the real vehicles (dev.octocraft.vehicle.Convoys): stops, damage, crew
    /** stopped at this fraction of the path (-1: moving); {@link #halt} says why */
    public double frozen = -1;
    public String halt = "";
    public long haltedAt;
    /** crew walked to the vehicles at the start (only when a player watched the departure) */
    public boolean boarded;
    /** per vehicle (road) or car (rail): damage taken, wrecked, crew killed (rail: crew seat of the engine) */
    public final Map<Integer, Float> damage = new java.util.HashMap<>();
    public final java.util.Set<Integer> wrecked = new java.util.HashSet<>(), crewLost = new java.util.HashSet<>();
    /** road vehicles that dropped out of the convoy (left behind on the road): the rest keep their places */
    public final java.util.Set<Integer> gone = new java.util.HashSet<>();
    /**
     * a train at a station with a run-around loop: the loop's sideways offset from the line in metres (+ = left),
     * 0 = none (the engine propels its train home). Set on arrival, kept for the trip home (engine leads tender-first).
     */
    public double loop;
    /** the vehicles still with the convoy */
    public int running() { return Math.max(0, vehicles - gone.size()); }
    /** when the owner was last warned of an attack */
    public long warned;
    /** ticks to speed up from a stop and to brake to one at the end */
    public int ramp;
    /** at the destination: unloading until this game time, then back (0: not there yet) */
    public long dwellUntil;
    /** fuel in the tank, in jerry cans (-1: not yet filled, a vehicle from before fuel; see {@link dev.octocraft.vehicle.Supply}) */
    public double fuel = -1;
    /** a supply truck set up as a forward supply hub: vehicles round it fill up from its load */
    public boolean hub;
    /** a stand-in shown near a player (a division's vehicle, a wing's plane): removed when it packs up or the server starts */
    public boolean shown;
    /** a convoy to a remote airfield or depot of its destination town: the building's id there (-1: the town itself) */
    public int site = -1;
    /** the source town's depot, station or port (building id) the vehicles left from and go back to (-1: the first one) */
    public int depot = -1;

    public Freight(UUID id, UUID nation, UUID from, UUID to, String carrier, int vehicles, int line,
                   Map<String, Integer> cargo, long[] path, long departed, long arrives, boolean returning) {
        this.id = id;
        this.nation = nation;
        this.from = from;
        this.to = to;
        this.carrier = carrier;
        this.vehicles = vehicles;
        this.line = line;
        this.cargo = cargo;
        this.path = path;
        this.departed = departed;
        this.arrives = arrives;
        this.returning = returning;
    }

    public int items() {
        int n = 0;
        for (int v : cargo.values()) n += v;
        return n;
    }

    /** total length of the path in blocks */
    public double length() {
        double n = 0;
        for (int i = 1; i < path.length; i++)
            n += Math.hypot(Route.x(path[i]) - Route.x(path[i - 1]), Route.z(path[i]) - Route.z(path[i - 1]));
        return n;
    }

    /** how far along the path at game time `now` (0..1) */
    public double frac(double now) {
        if (frozen >= 0) return frozen;
        return arrives <= departed ? 1 : Math.min(1, Math.max(0, (now - departed) / (double) (arrives - departed)));
    }

    /** stop where it is now */
    public void stop(long now, String why) {
        if (frozen < 0) frozen = frac(now);
        halt = why;
        haltedAt = now;
    }

    /** move on from where it stopped */
    public void go(long now) {
        if (frozen < 0) return;
        long dur = Math.max(1, arrives - departed);
        departed = now - Math.round(frozen * dur);
        arrives = departed + dur;
        frozen = -1;
        halt = "";
    }

    public boolean stopped() { return frozen >= 0; }

    /** how far along the path (0..1) with the speed-up at the start and the braking at the end */
    public double progress(double now) {
        double u = frac(now);
        long dur = Math.max(1, arrives - departed);
        double p = Math.min(0.45, ramp / (double) dur);
        if (p <= 0) return u;
        double vm = 1 / (1 - p);
        if (u < p) return vm * u * u / (2 * p);
        if (u > 1 - p) return 1 - vm * (1 - u) * (1 - u) / (2 * p);
        return vm * (u - p / 2);
    }

    /** where it is at game time `now`: x, z, and the heading (dx, dz) of the current leg */
    public double[] position(long now) {
        double f = progress(now);
        double want = f * length(), done = 0;
        for (int i = 1; i < path.length; i++) {
            double ax = Route.x(path[i - 1]), az = Route.z(path[i - 1]), bx = Route.x(path[i]), bz = Route.z(path[i]);
            double l = Math.hypot(bx - ax, bz - az);
            if (done + l >= want || i == path.length - 1) {
                double t = l == 0 ? 1 : Math.min(1, (want - done) / l);
                return new double[] {ax + (bx - ax) * t, az + (bz - az) * t, bx - ax, bz - az};
            }
            done += l;
        }
        return path.length == 0 ? new double[] {0, 0, 1, 0} : new double[] {Route.x(path[0]), Route.z(path[0]), 1, 0};
    }

    public CompoundTag toTag() {
        CompoundTag t = new CompoundTag();
        t.putUUID("id", id);
        t.putUUID("nation", nation);
        t.putUUID("from", from);
        t.putUUID("to", to);
        t.putString("carrier", carrier);
        t.putInt("vehicles", vehicles);
        t.putInt("line", line);
        CompoundTag c = new CompoundTag();
        cargo.forEach(c::putInt);
        t.put("cargo", c);
        t.put("path", new LongArrayTag(path));
        t.putLong("departed", departed);
        t.putLong("arrives", arrives);
        t.putBoolean("returning", returning);
        t.putString("consist", consist);
        t.putString("culture", culture);
        t.putDouble("frozen", frozen);
        t.putString("halt", halt);
        t.putLong("haltedAt", haltedAt);
        t.putBoolean("boarded", boarded);
        t.putLong("warned", warned);
        t.putInt("ramp", ramp);
        t.putDouble("drivePos", drivePos);
        t.putDouble("driveSpeed", driveSpeed);
        t.putLong("dwellUntil", dwellUntil);
        t.putDouble("fuel", fuel);
        t.putBoolean("hub", hub);
        t.putInt("site", site);
        t.putInt("depot", depot);
        t.putBoolean("shown", shown);
        CompoundTag d = new CompoundTag();
        damage.forEach((k, v) -> d.putFloat(Integer.toString(k), v));
        t.put("damage", d);
        t.putIntArray("wrecked", wrecked.stream().mapToInt(Integer::intValue).toArray());
        t.putIntArray("crewLost", crewLost.stream().mapToInt(Integer::intValue).toArray());
        t.putIntArray("gone", gone.stream().mapToInt(Integer::intValue).toArray());
        t.putDouble("loop", loop);
        return t;
    }

    public static Freight fromTag(CompoundTag t) {
        Map<String, Integer> cargo = new LinkedHashMap<>();
        CompoundTag c = t.getCompound("cargo");
        for (String k : c.getAllKeys()) if (!dev.octocraft.town.TownState.gone(k)) cargo.put(k, c.getInt(k));
        Freight f = new Freight(t.getUUID("id"), t.getUUID("nation"), t.getUUID("from"), t.getUUID("to"), t.getString("carrier"),
                t.getInt("vehicles"), t.getInt("line"), cargo, t.getLongArray("path"), t.getLong("departed"),
                t.getLong("arrives"), t.getBoolean("returning"));
        f.consist = t.getString("consist");
        f.culture = t.getString("culture");
        f.frozen = t.contains("frozen") ? t.getDouble("frozen") : -1;
        f.halt = t.getString("halt");
        f.haltedAt = t.getLong("haltedAt");
        f.boarded = t.getBoolean("boarded");
        f.warned = t.getLong("warned");
        f.ramp = t.getInt("ramp");
        f.drivePos = t.getDouble("drivePos");
        f.driveSpeed = t.getDouble("driveSpeed");
        f.dwellUntil = t.getLong("dwellUntil");
        f.fuel = t.contains("fuel") ? t.getDouble("fuel") : -1;
        f.hub = t.getBoolean("hub");
        f.site = t.contains("site") ? t.getInt("site") : -1;
        f.depot = t.contains("depot") ? t.getInt("depot") : -1;
        f.shown = t.getBoolean("shown");
        CompoundTag d = t.getCompound("damage");
        for (String k : d.getAllKeys()) f.damage.put(Integer.parseInt(k), d.getFloat(k));
        for (int i : t.getIntArray("wrecked")) f.wrecked.add(i);
        for (int i : t.getIntArray("crewLost")) f.crewLost.add(i);
        for (int i : t.getIntArray("gone")) f.gone.add(i);
        f.loop = t.getDouble("loop");
        return f;
    }
}
