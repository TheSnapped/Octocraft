package dev.octocraft.war;

import dev.octocraft.world.Nation;
import dev.octocraft.world.WorldSnapshot;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * The army designer's server side: a nation's saved army designs ({@link DivisionTemplate}s beside the four built-in
 * starter formations of {@link Formations}), saved, duplicated, renamed and deleted, and raised once or many times
 * through the ordinary raise ({@link ArmyService#train}: barracks beds, conscription, the town's equipment and wagons,
 * the treasury's coins, training time).
 *
 * <p>A design is up to {@link DivisionTemplate#LINE} line units and {@link DivisionTemplate#SUPPORT} support companies,
 * with its quality dials ({@link ArmyQuality}). Another culture's own unit can never be put in one.
 */
public final class ArmyBuilder {
    /** the most divisions one "Raise N" raises */
    public static final int MAX_RAISE = 10;

    private ArmyBuilder() {}

    /** the nation's designs, the starter formations first */
    public static List<DivisionTemplate> designs(WorldSnapshot w, UUID nation) {
        List<DivisionTemplate> out = new ArrayList<>();
        for (DivisionTemplate t : w.templates) if (t.nation.equals(nation) && Formations.builtIn(t)) out.add(t);
        for (DivisionTemplate t : w.templates) if (t.nation.equals(nation) && !Formations.builtIn(t)) out.add(t);
        return out;
    }

    public static DivisionTemplate find(WorldSnapshot w, Nation n, String id) {
        for (DivisionTemplate x : w.templates) if (x.nation.equals(n.id) && x.id.toString().equals(id)) return x;
        return null;
    }

    public static DivisionTemplate byName(WorldSnapshot w, UUID nation, String name) {
        for (DivisionTemplate x : w.templates) if (x.nation.equals(nation) && x.name.equals(name)) return x;
        return null;
    }

    public static String cultureRefusal(UnitType u) {
        return u.name() + " can be raised only by " + dev.octocraft.town.Placement.cultureName(u.culture()) + " nations.";
    }

    private static String cleanName(String name) {
        name = name == null ? "" : name.strip().replaceAll("[\\p{Cntrl}§]", "");
        return name.length() > ArmyService.NAME_MAX ? name.substring(0, ArmyService.NAME_MAX) : name;
    }

    private static String nameErr(WorldSnapshot w, Nation n, String name, DivisionTemplate self) {
        if (name.isEmpty()) return "Give the design a name.";
        DivisionTemplate same = byName(w, n.id, name);
        if (same != null && same != self) return "Another design is already called " + name + ".";
        return null;
    }

    private static String roomErr(WorldSnapshot w, Nation n) {
        return w.templates.stream().filter(x -> x.nation.equals(n.id)).count() >= ArmyService.MAX_TEMPLATES
                ? "Too many designs (" + ArmyService.MAX_TEMPLATES + "): delete one first." : null;
    }

    /**
     * saves design {@code id} ("" = a new one) as {@code name} with 20 slots (16 line, 4 support), then optionally the
     * quality (ArmyQuality.encode) as a 21st entry
     */
    public static String save(WorldSnapshot w, Nation n, String id, String name, List<String> slots) {
        name = cleanName(name);
        DivisionTemplate t = id == null || id.isEmpty() ? null : find(w, n, id);
        if (id != null && !id.isEmpty() && t == null) return "No such design.";
        if (t != null && Formations.builtIn(t)) return "The starter formations are fixed: duplicate one to make your own.";
        String err = nameErr(w, n, name, t);
        if (err != null) return err;
        int cap = DivisionTemplate.LINE + DivisionTemplate.SUPPORT;
        List<String> s = new ArrayList<>(slots.subList(0, Math.min(cap, slots.size())));
        int units = 0, line = 0;
        for (int i = 0; i < s.size(); i++) {
            String sid = s.get(i);
            if (sid == null || sid.isEmpty()) continue;
            UnitType u = UnitType.get(sid);
            if (u == null) return "Unknown unit: " + sid + ".";
            if (!u.availableTo(n.culture)) return cultureRefusal(u);
            if (u.support() != (i >= DivisionTemplate.LINE))
                return u.name() + (u.support() ? " is a support company: it goes in a support slot." : " is a line unit: it goes in a line slot.");
            units++;
            if (!u.support()) line++;
        }
        if (line == 0) return "A design needs at least one line unit.";
        ArmyQuality q = slots.size() > cap ? ArmyQuality.parse(slots.get(cap)) : t == null ? ArmyQuality.STANDARD : t.quality;
        if (t == null) {
            err = roomErr(w, n);
            if (err != null) return err;
            t = new DivisionTemplate(UUID.randomUUID(), n.id, name);
            w.templates.add(t);
        }
        t.name = name;
        t.setSlots(s);
        t.quality = q;
        return null;
    }

    public static String delete(WorldSnapshot w, Nation n, String id) {
        DivisionTemplate t = find(w, n, id);
        if (t == null) return "No such design.";
        if (Formations.builtIn(t)) return "The starter formations can't be deleted.";
        w.templates.remove(t);                 // divisions raised from it keep their units (Division.slots)
        return null;
    }

    public static String rename(WorldSnapshot w, Nation n, String id, String name) {
        DivisionTemplate t = find(w, n, id);
        if (t == null) return "No such design.";
        if (Formations.builtIn(t)) return "The starter formations keep their names: duplicate one to make your own.";
        name = cleanName(name);
        String err = nameErr(w, n, name, t);
        if (err != null) return err;
        t.name = name;
        return null;
    }

    /** copies design {@code id} (a starter formation too) as {@code name} ("" = "Copy of ...") */
    public static String duplicate(WorldSnapshot w, Nation n, String id, String name) {
        DivisionTemplate t = find(w, n, id);
        if (t == null) return "No such design.";
        String err = roomErr(w, n);
        if (err != null) return err;
        name = cleanName(name);
        if (name.isEmpty()) {
            String base = cleanName("Copy of " + t.name);
            name = base;
            for (int k = 2; byName(w, n.id, name) != null; k++) name = cleanName(base.substring(0, Math.min(base.length(), ArmyService.NAME_MAX - 4)) + " " + k);
        }
        err = nameErr(w, n, name, null);
        if (err != null) return err;
        DivisionTemplate c = new DivisionTemplate(UUID.randomUUID(), n.id, name);
        List<String> s = new ArrayList<>(t.slots());
        s.replaceAll(sid -> { UnitType u = UnitType.get(sid); return u == null || u.availableTo(n.culture) ? sid : ""; });
        c.setSlots(s);
        c.quality = t.quality;
        w.templates.add(c);
        return null;
    }

    /** the outcome of raising several: how many were raised, and why it stopped (null if all were) */
    public record Raised(int raised, String stopped) {}

    public static Raised raise(MinecraftServer server, WorldSnapshot w, Nation n, String design, String town, int count) {
        count = Math.max(1, Math.min(MAX_RAISE, count));
        int k = 0;
        for (; k < count; k++) {
            String err = ArmyService.train(server, w, n, design, town);
            if (err != null) return new Raised(k, err);
        }
        return new Raised(k, null);
    }

    /** TRAIN_MANY: raises {@code count} of the design; a partial success is reported, not refused */
    static String raiseMany(MinecraftServer server, WorldSnapshot w, Nation n, String design, String town, String count, ServerPlayer p) {
        int c;
        try { c = Integer.parseInt(count.strip()); } catch (NumberFormatException e) { return "How many?"; }
        Raised r = raise(server, w, n, design, town, c);
        if (r.raised() == 0) return r.stopped();
        DivisionTemplate t = find(w, n, design);
        String msg = "Raising " + r.raised() + "× " + (t == null ? "division" : t.name) + (r.stopped() == null ? "." : "; stopped: " + r.stopped());
        dev.octocraft.network.OctoNetwork.feedback(p, Component.literal(msg));
        return null;
    }
}
