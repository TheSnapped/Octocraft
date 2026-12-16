package dev.octocraft.war.navy;

import dev.octocraft.Octocraft;
import dev.octocraft.logistics.LogisticsService;
import dev.octocraft.town.TownData;
import dev.octocraft.town.TownState;
import dev.octocraft.war.ArmyService;
import dev.octocraft.world.Nation;
import dev.octocraft.world.OctoWorld;
import dev.octocraft.world.TownRecord;
import dev.octocraft.world.WorldSnapshot;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * The fleet designer's server side: a nation's saved fleet designs ({@link FleetTemplate}), saved, duplicated, renamed and
 * deleted, and fleets formed from them. A fleet from a design costs what any fleet costs: its ships out of the port's stock
 * and the coal for their bunkers ({@link Fleets#launch}), nothing else.
 */
public final class FleetDesigns {
    private FleetDesigns() {}

    public static List<FleetTemplate> designs(WorldSnapshot w, UUID nation) {
        return w.fleetTemplates.stream().filter(t -> t.nation.equals(nation)).toList();
    }

    public static FleetTemplate find(WorldSnapshot w, Nation n, String id) {
        for (FleetTemplate x : w.fleetTemplates) if (x.nation.equals(n.id) && x.id.toString().equals(id)) return x;
        return null;
    }

    public static FleetTemplate byName(WorldSnapshot w, UUID nation, String name) {
        for (FleetTemplate x : w.fleetTemplates) if (x.nation.equals(nation) && x.name.equals(name)) return x;
        return null;
    }

    private static String cleanName(String name) {
        name = name == null ? "" : name.strip().replaceAll("[\\p{Cntrl}§]", "");
        return name.length() > ArmyService.NAME_MAX ? name.substring(0, ArmyService.NAME_MAX) : name;
    }

    private static String nameErr(WorldSnapshot w, Nation n, String name, FleetTemplate self) {
        if (name.isEmpty()) return "Give the design a name.";
        FleetTemplate same = byName(w, n.id, name);
        return same != null && same != self ? "Another fleet design is already called " + name + "." : null;
    }

    private static String roomErr(WorldSnapshot w, Nation n) {
        return designs(w, n.id).size() >= ArmyService.MAX_TEMPLATES ? "Too many fleet designs (" + ArmyService.MAX_TEMPLATES + "): delete one first." : null;
    }

    /** saves design {@code id} ("" = a new one) as {@code name} with these ships ({@link ShipClass#item}) */
    public static String save(WorldSnapshot w, Nation n, String id, String name, List<String> ships) {
        name = cleanName(name);
        FleetTemplate t = id == null || id.isEmpty() ? null : find(w, n, id);
        if (id != null && !id.isEmpty() && t == null) return "No such design.";
        String err = nameErr(w, n, name, t);
        if (err != null) return err;
        List<ShipClass> l = new ArrayList<>();
        for (String s : ships) {
            if (s.isEmpty()) continue;
            ShipClass c = ShipClass.byItem(s);
            if (c == null) return "Unknown ship: " + s + ".";
            l.add(c);
        }
        if (l.isEmpty()) return "A fleet design needs at least one ship.";
        if (l.size() > FleetTemplate.SHIPS) return "A fleet design holds " + FleetTemplate.SHIPS + " ships at most.";
        if (t == null) {
            err = roomErr(w, n);
            if (err != null) return err;
            w.fleetTemplates.add(t = new FleetTemplate(UUID.randomUUID(), n.id, name));
        }
        t.name = name;
        t.ships.clear();
        t.ships.addAll(l);
        return null;
    }

    public static String delete(WorldSnapshot w, Nation n, String id) {
        return w.fleetTemplates.remove(find(w, n, id)) ? null : "No such design.";         // fleets formed from it sail on
    }

    public static String rename(WorldSnapshot w, Nation n, String id, String name) {
        FleetTemplate t = find(w, n, id);
        if (t == null) return "No such design.";
        name = cleanName(name);
        String err = nameErr(w, n, name, t);
        if (err == null) t.name = name;
        return err;
    }

    /** copies design {@code id} as "Copy of ..." */
    public static String duplicate(WorldSnapshot w, Nation n, String id) {
        FleetTemplate t = find(w, n, id);
        if (t == null) return "No such design.";
        String err = roomErr(w, n);
        if (err != null) return err;
        String base = cleanName("Copy of " + t.name), name = base;
        for (int k = 2; byName(w, n.id, name) != null; k++) name = base.substring(0, Math.min(base.length(), ArmyService.NAME_MAX - 4)).strip() + " " + k;
        FleetTemplate c = new FleetTemplate(UUID.randomUUID(), n.id, name);
        c.ships.addAll(t.ships);
        w.fleetTemplates.add(c);
        return null;
    }

    /** forms a fleet of design {@code id} from the ships in {@code town}'s stock: all of them, or none is taken */
    public static String form(MinecraftServer server, WorldSnapshot w, Nation n, String id, String town, ServerPlayer p) {
        FleetTemplate t = find(w, n, id);
        if (t == null) return "No such design.";
        TownRecord at = OctoWorld.get(server).towns().stream().filter(x -> x.id().toString().equals(town)).findFirst().orElse(null);
        if (at == null || !n.id.equals(at.nation())) return "Not one of your towns.";
        if (w.occupations.containsKey(at.id())) return at.name() + " is under enemy occupation.";
        TownState st = TownData.get(server).state(at.id());
        BlockPos port = LogisticsService.terminal(st, Octocraft.id("port"));
        if (port == null) return at.name() + " has no port.";
        var want = FleetTemplate.count(t.ships);
        StringBuilder missing = new StringBuilder();
        want.forEach((c, k) -> {
            int have = st.count(TownState.item("octocraft:" + c.item));
            if (have < k) missing.append(missing.isEmpty() ? "" : ", ").append(k - have).append(' ').append(c.title());
        });
        if (!missing.isEmpty()) return "Short in " + at.name() + "'s stock: " + missing + ". A naval dockyard builds them.";
        int k = 1;
        while (named(w, n, ArmyService.ordinal(k) + " " + t.name)) k++;
        String done = Fleets.launch(server, w, n, at, st, port, want, ArmyService.ordinal(k) + " " + t.name);
        if (p != null) dev.octocraft.network.OctoNetwork.feedback(p, Component.literal(done));
        return null;
    }

    private static boolean named(WorldSnapshot w, Nation n, String name) {
        for (Fleet f : w.fleets) if (f.nation.equals(n.id) && f.name.equals(name)) return true;
        return false;
    }
}
