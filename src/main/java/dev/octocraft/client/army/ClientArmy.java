package dev.octocraft.client.army;

import dev.octocraft.network.OctoNetwork;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * What the client knows of the armies on the map, as the server sends it once a second (war.Live): every
 * division it can see, battles, air wings and fleets. Positions glide between updates. Also the player's
 * selection and control groups, shared by the strategic view and the world map.
 */
public final class ClientArmy {
    private ClientArmy() {}

    /** a division as the map shows it; {@code own} holds its orders and settings (null for others' divisions) */
    public static final class Unit {
        public UUID id, nation;
        public String name, symbol, status;
        public double x, z, px, pz;
        public float facing, org, equipment;
        public int men;
        @Nullable public CompoundTag own;
        /** everything the server sent (the drill anyone can see: formations, morale, detachment) */
        public CompoundTag tag = new CompoundTag();
        long at;

        /** a value of what anyone who sees it can see */
        public String seen(String k) { return tag.getString(k); }

        public boolean has(dev.octocraft.war.Drill.Arm a) { return (tag.getInt("arms") & (1 << a.ordinal())) != 0; }

        public boolean forming(dev.octocraft.war.Drill.Arm a) { return (tag.getInt("forming") & (1 << a.ordinal())) != 0; }

        public dev.octocraft.war.Drill.Form form(dev.octocraft.war.Drill.Arm a) {
            String k = switch (a) { case FOOT -> "foot"; case HORSE -> "horse"; case GUNS -> "guns"; };
            return dev.octocraft.war.Drill.Form.parse(tag.getString(k), null);
        }

        public double x(float t) { return px + (x - px) * t; }

        public double z(float t) { return pz + (z - pz) * t; }

        public String get(String k) { return own == null ? "" : own.getString(k); }
    }

    public static final Map<UUID, Unit> UNITS = new LinkedHashMap<>();
    /** attacker, defender, skirmish */
    public static final List<Object[]> BATTLES = new ArrayList<>();
    /** a general in the field, on his horse */
    public static final class Rider {
        public UUID id, nation;
        public String name;
        public double x, z, px, pz;
        public boolean own, held;

        public double x(float t) { return px + (x - px) * t; }

        public double z(float t) { return pz + (z - pz) * t; }
    }

    public static final Map<UUID, Rider> GENERALS = new LinkedHashMap<>();
    /** the own general picked to be moved about (no divisions are selected with him) */
    @Nullable public static UUID general;

    @Nullable
    public static Rider selectedGeneral() {
        Rider r = general == null || !SELECTED.isEmpty() ? null : GENERALS.get(general);
        return r != null && r.own ? r : null;
    }

    public static ListTag air = new ListTag(), mines = new ListTag(), forts = new ListTag(), navy = new ListTag(), regions = new ListTag();
    public static final Set<UUID> SELECTED = new LinkedHashSet<>();
    public static final Map<Integer, Set<UUID>> GROUPS = new HashMap<>();
    private static long lastUpdate;

    public static void install() {
        OctoNetwork.clientArmyLive = p -> net.minecraft.client.Minecraft.getInstance().execute(() -> accept(p.data()));
    }

    static void accept(CompoundTag t) {
        long now = System.currentTimeMillis();
        lastUpdate = now;
        Set<UUID> seen = new java.util.HashSet<>();
        for (Tag x : t.getList("divisions", Tag.TAG_COMPOUND)) {
            CompoundTag d = (CompoundTag) x;
            UUID id = d.getUUID("id");
            seen.add(id);
            Unit u = UNITS.get(id);
            boolean fresh = u == null;
            if (fresh) { u = new Unit(); u.id = id; UNITS.put(id, u); }
            u.nation = d.getUUID("nation");
            u.name = d.getString("name");
            u.symbol = d.getString("symbol");
            u.status = d.getString("status");
            double nx = d.getFloat("x"), nz = d.getFloat("z");
            if (fresh) { u.px = nx; u.pz = nz; } else { u.px = u.x(progress()); u.pz = u.z(progress()); }
            u.x = nx; u.z = nz;
            u.facing = d.getFloat("facing");
            u.org = d.getFloat("org");
            u.equipment = d.getFloat("equipment");
            u.men = d.getInt("men");
            u.own = d.contains("order") ? d : null;
            u.tag = d;
        }
        Set<UUID> riders = new java.util.HashSet<>();
        for (Tag x : t.getList("generals", Tag.TAG_COMPOUND)) {
            CompoundTag d = (CompoundTag) x;
            UUID id = d.getUUID("id");
            riders.add(id);
            Rider r = GENERALS.get(id);
            boolean fresh = r == null;
            if (fresh) { r = new Rider(); r.id = id; GENERALS.put(id, r); }
            r.nation = d.getUUID("nation");
            r.name = d.getString("name");
            double nx = d.getFloat("x"), nz = d.getFloat("z");
            if (fresh) { r.px = nx; r.pz = nz; } else { r.px = r.x(progress()); r.pz = r.z(progress()); }
            r.x = nx;
            r.z = nz;
            r.own = d.getBoolean("own");
            r.held = d.getBoolean("held");
        }
        GENERALS.keySet().retainAll(riders);
        if (general != null && !riders.contains(general)) general = null;
        UNITS.keySet().retainAll(seen);
        SELECTED.retainAll(seen);
        BATTLES.clear();
        for (Tag x : t.getList("battles", Tag.TAG_COMPOUND)) {
            CompoundTag b = (CompoundTag) x;
            BATTLES.add(new Object[] {b.getUUID("a"), b.getUUID("d"), b.getBoolean("s")});
        }
        air = t.getList("air", Tag.TAG_COMPOUND);
        mines = t.getList("mines", Tag.TAG_COMPOUND);
        forts = t.getList("forts", Tag.TAG_COMPOUND);
        navy = t.getList("navy", Tag.TAG_COMPOUND);
        regions = t.getList("regions", Tag.TAG_COMPOUND);
        stamp = now;
    }

    private static long stamp;

    /** 0..1 through the second between two updates, for gliding positions */
    public static float progress() {
        return Math.min(1f, (System.currentTimeMillis() - stamp) / 1000f);
    }

    public static boolean inBattle(UUID id) {
        for (Object[] b : BATTLES) if (id.equals(b[0]) || id.equals(b[1])) return true;
        return false;
    }

    public static List<Unit> selectedUnits() {
        List<Unit> l = new ArrayList<>();
        for (UUID id : SELECTED) { Unit u = UNITS.get(id); if (u != null && u.own != null) l.add(u); }
        return l;
    }

    public static void send(int op, List<Unit> units, List<Double> pts, String arg, boolean queue) {
        List<String> ids = new ArrayList<>();
        for (Unit u : units) ids.add(u.id.toString());
        net.neoforged.neoforge.network.PacketDistributor.sendToServer(new OctoNetwork.ArmyCommand(op, ids, pts, arg, queue));
    }

    public static void sendIds(int op, List<String> ids, List<Double> pts, String arg, boolean queue) {
        net.neoforged.neoforge.network.PacketDistributor.sendToServer(new OctoNetwork.ArmyCommand(op, ids, pts, arg, queue));
    }
}
