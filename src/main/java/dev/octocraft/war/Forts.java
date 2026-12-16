package dev.octocraft.war;

import dev.octocraft.Octocraft;
import dev.octocraft.town.PlacedBuilding;
import dev.octocraft.town.TownData;
import dev.octocraft.town.TownState;
import dev.octocraft.world.Nation;
import dev.octocraft.world.OctoWorld;
import dev.octocraft.world.OctoWorldData;
import dev.octocraft.world.TownRecord;
import dev.octocraft.world.WorldSnapshot;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Ring forts (world.tech "ring_forts"): concrete works with gun cupolas, built on a town's land or out in the country.
 * Where nobody is near to see it a fort still fights, once a second: its cupolas shell the enemy in reach as long as its
 * garrison is at its posts and the town has shells, its own troops close by stand under its cover, and enemy heavy
 * howitzers and siege guns in reach break it up ({@link PlacedBuilding#ruin}); field guns do nothing to it. A fort left
 * in peace is repaired. Near players its men and cupolas are there in person (vehicle.Garrisons).
 */
public final class Forts {
    private Forts() {}

    public static final ResourceLocation RING = Octocraft.id("ring_fort");
    /** blocks its cupolas reach, and within which its own troops have its cover */
    public static double REACH = 800, COVER = 48;
    /** the weight of its guns on one enemy, the garrison it needs to fire, and seconds a shell item lasts */
    public static double GUNS = 60;
    public static int CREW = 6, SHELL_EVERY = 20;
    /** of the fort a battery breaks up a second, times what it is worth against works over 2; and what masons mend a second in peace */
    public static double BREAK = 0.00045, MEND = 0.00006;
    /** where a silenced fort stands: it must be mended down to 1 before it can fire again */
    public static double SMASHED = 1.5;

    public record Fort(TownRecord town, TownState st, PlacedBuilding b, double x, double z) {
        public boolean fights() { return b.ruin < 1 && b.staffed >= CREW; }
    }

    public static List<Fort> all(MinecraftServer server) {
        List<Fort> out = new ArrayList<>();
        for (TownRecord t : new ArrayList<>(OctoWorld.get(server).towns())) {
            if (t.nation() == null) continue;
            TownState st = TownData.get(server).state(t.id());
            for (PlacedBuilding b : st.buildings)
                if (b.complete && b.type.equals(RING)) {
                    boolean turned = b.rotation.ordinal() % 2 == 1;
                    out.add(new Fort(t, st, b, b.origin.getX() + (turned ? 12.5 : 15.5), b.origin.getZ() + (turned ? 15.5 : 12.5)));
                }
        }
        return out;
    }

    /** what a formation's batteries do to concrete (0: none of them can) */
    public static double breaker(Division d, double dist) {
        double p = 0;
        for (String s : d.slots) {
            UnitType u = UnitType.get(s);
            if (u == null || !u.has(UnitType.Tag.ARTILLERY)) continue;
            UnitProfile q = u.profile();
            if (q.vsWorks() > 2 && q.fireRange() >= dist) p += q.vsWorks() - 2;
        }
        return p * d.equipment;
    }

    public static void tick(MinecraftServer server) {
        long now = server.overworld().getGameTime();
        if (now % 20 != 13) return;
        WorldSnapshot w = OctoWorldData.get(server).state;
        for (Fort f : all(server)) {
            Division target = null;
            double bd = REACH, hit = 0;
            UUID by = null;
            boolean pressed = false;                                       // guns that can break it are still in reach: no mending
            for (Division d : w.divisions) {
                if (d.training() || d.afloat() || d.men <= 0) continue;
                double r = Math.hypot(d.x - f.x, d.z - f.z);
                if (d.nation.equals(f.town.nation())) {
                    if (r < COVER && f.b.ruin < 1) d.entrench = Math.max(d.entrench, 1 - f.b.ruin);
                    continue;
                }
                if (r > 1200 || !w.fights(f.town.nation(), d.nation) || dev.octocraft.world.Truce.guarded(server.overworld(), f.b.origin)) continue;
                if (r < bd) { bd = r; target = d; }
                if (d.roe != Doctrine.Roe.HOLD_FIRE && !d.routing && d.supply > 0.05 && !d.mounted) {
                    double p = breaker(d, r);
                    pressed |= p > 0;
                    if (p > 0 && f.b.ruin < 1) { hit += p; by = d.nation; d.supply = Math.max(0, d.supply - 0.0015); }
                }
            }
            if (hit > 0) {
                double was = f.b.ruin;
                f.b.ruin = Math.min(1, was + hit * BREAK);
                if (was < 0.5 && f.b.ruin >= 0.5) tell(server, w, f.town.nation(), "The fort at " + f.town.name() + " is half wrecked by siege guns.");
                if (f.b.ruin >= 1) {
                    f.b.ruin = SMASHED;
                    tell(server, w, f.town.nation(), "The fort at " + f.town.name() + " has been silenced: its cupolas are smashed.");
                    tell(server, w, by, "Our siege guns have silenced the fort at " + f.town.name() + ".");
                }
                TownData.get(server).setDirty();
            } else if (f.b.ruin > 0 && target == null && !pressed) {
                f.b.ruin = Math.max(0, f.b.ruin - MEND);
                TownData.get(server).setDirty();
            }
            if (target == null || !f.fights()) continue;
            if (now / 20 % SHELL_EVERY == 0 && f.st.take(TownState.item("octocraft:artillery_shells"), 1) <= 0) { f.b.dry = true; continue; }
            if (now / 20 % SHELL_EVERY == 0) f.b.dry = false;
            boolean real = target.deployed && bd < 320 && dev.octocraft.vehicle.Garrisons.crews() > 0;      // its cupolas are there in person: their own shells fly
            if (!f.b.dry && !real) Field.fortGuns(target, GUNS * Math.max(0.2, 1 - f.b.ruin) * Math.min(1, f.b.staffed / 16.0));
        }
    }

    private static void tell(MinecraftServer server, WorldSnapshot w, UUID nation, String text) {
        Nation n = w.nations.get(nation);
        if (n != null) for (var p : server.getPlayerList().getPlayers()) if (n.members.contains(p.getUUID())) p.displayClientMessage(Component.literal(text), false);
    }

    /** the forts on a nation's map: its own, and those of the nations it fights */
    public static ListTag live(MinecraftServer server, WorldSnapshot w, UUID nation) {
        ListTag out = new ListTag();
        if (nation == null) return out;
        for (Fort f : all(server)) {
            boolean own = f.town.nation().equals(nation);
            if (!own && !w.fights(nation, f.town.nation())) continue;
            CompoundTag t = new CompoundTag();
            t.putDouble("x", f.x);
            t.putDouble("z", f.z);
            t.putBoolean("own", own);
            t.putDouble("ruin", f.b.ruin);
            t.putInt("men", own ? f.b.staffed : -1);
            t.putBoolean("dry", own && f.b.dry);
            t.putString("town", f.town.name());
            out.add(t);
        }
        return out;
    }
}
