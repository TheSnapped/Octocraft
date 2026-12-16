package dev.octocraft.war;

import dev.octocraft.network.OctoNetwork;
import dev.octocraft.town.TownData;
import dev.octocraft.town.TownService;
import dev.octocraft.town.TownState;
import dev.octocraft.world.Nation;
import dev.octocraft.world.OctoWorld;
import dev.octocraft.world.OctoWorldData;
import dev.octocraft.world.TownRecord;
import dev.octocraft.world.WorldSnapshot;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The army: division templates (the designer), and divisions raised from them at a town with barracks.
 *
 * <p>Manpower is physical: every soldier is a citizen taken out of the training town's population (the town
 * regrows into its empty homes over time) and housed in that town's barracks. The nation's army can't grow past
 * its barracks beds. Equipment comes out of the training town's stockpile. Disbanding sends the men home and the
 * equipment back into the stockpile; men killed are gone for good (land is never lost for it).
 */
public final class ArmyService {
    /**
     * the army screen's requests (ArmyRequest a, b): the generals' ops are RAISE_GENERAL (a: name, blank: a period
     * name), RENAME_GENERAL (a: general, b: name), DISMISS_GENERAL (a), ASSIGN_GENERAL (a: general, b: division or ""),
     * ATTACH_DIVISION (a: general, b: division; again detaches), OPERATION (a: general, b: see Operations.operation) and
     * SCHOOL (a: general, b: "SKILL|academy town" or "RECALL", see Operations.school). The admirals' are the same on the
     * navy's side (war.navy.NavalOps): RAISE_ADMIRAL (a: name), RENAME_ADMIRAL (a, b: name), DISMISS_ADMIRAL (a),
     * ASSIGN_ADMIRAL (a: admiral, b: "fleet|ship" flagship, "" ashore), ATTACH_FLEET (a, b: fleet; again detaches),
     * NAVAL_OPERATION (a, b: see NavalOps.operation) and NAVAL_SCHOOL (a, b: "SKILL|naval academy town" or "RECALL")
     */
    public enum Op { SAVE_TEMPLATE, DELETE_TEMPLATE, TRAIN, DISBAND, RAISE_GENERAL, RENAME_GENERAL, DISMISS_GENERAL, ASSIGN_GENERAL,
        ATTACH_DIVISION, OPERATION, SCHOOL, RAISE_ADMIRAL, RENAME_ADMIRAL, DISMISS_ADMIRAL, ASSIGN_ADMIRAL, ATTACH_FLEET, NAVAL_OPERATION,
        NAVAL_SCHOOL, ADVISE,
        /** the risk a general may take (a: the general, b: General.Risk) */
        RISK,
        /** the army designer (war.ArmyBuilder): DUPLICATE_TEMPLATE (a: design, b: new name), RENAME_TEMPLATE (a, b: name),
         *  TRAIN_MANY (a: design, b: town, slots[0]: how many). SAVE_TEMPLATE is a: design ("" new), b: name, slots: 20 unit
         *  ids then optionally the quality (ArmyQuality.encode); DELETE_TEMPLATE a: design. */
        DUPLICATE_TEMPLATE, RENAME_TEMPLATE, TRAIN_MANY,
        /** barracks (war.Barracks): STATION (a: division ids, comma-separated; b: the town; also the transfer between
         *  barracks), MUSTER (a: ids), RETURN_IDLE (a: ids; b: "on", "off" or "toggle") */
        STATION, MUSTER, RETURN_IDLE,
        /** a general in the field (war.Commanders): a: the general, b: "x|z" to ride there, "ARMY" to ride with the army */
        RIDE,
        /** war.Brigades: FORM_BRIGADE (a: the general or "", b: its name or "", slots: the divisions), DISBAND_BRIGADE (a: the general) */
        FORM_BRIGADE, DISBAND_BRIGADE,
        /** the fleet designer (war.navy.FleetDesigns): SAVE_FLEET (a: design or "" for a new one, b: name, slots: the ships),
         *  DELETE_FLEET, DUPLICATE_FLEET (a), RENAME_FLEET (a, b: name), FORM_FLEET (a, b: the port town) */
        SAVE_FLEET, DELETE_FLEET, DUPLICATE_FLEET, RENAME_FLEET, FORM_FLEET }

    /** a town keeps at least this many civilians: it can't be stripped bare for the army */
    public static final int MIN_CIVILIANS = 10;
    public static final int MAX_TEMPLATES = 24, NAME_MAX = 40;

    private ArmyService() {}

    public static void init() {
        NeoForge.EVENT_BUS.addListener(ServerTickEvent.Post.class, e -> {
            tick(e.getServer());
            Field.tick(e.getServer());
            Barracks.tick(e.getServer());
            Operations.tick(e.getServer());
            dev.octocraft.war.air.AirWar.tick(e.getServer());
            dev.octocraft.war.navy.Fleets.tick(e.getServer());
            dev.octocraft.war.navy.NavalOps.tick(e.getServer());
            Fronts.tick(e.getServer());
            Trenches.tick(e.getServer());
            Forts.tick(e.getServer());
            Soldiers.tick(e.getServer());
            Parade.tick(e.getServer());
            DivisionVehicles.tick(e.getServer());
            dev.octocraft.war.air.WingVisuals.tick(e.getServer());
            dev.octocraft.vehicle.GunCrews.tick(e.getServer());
            dev.octocraft.vehicle.Wrecks.tick(e.getServer());
            dev.octocraft.vehicle.Garrisons.tick(e.getServer());
            dev.octocraft.world.Bondage.tick(e.getServer());
        });
        NeoForge.EVENT_BUS.addListener(net.neoforged.neoforge.event.server.ServerStoppedEvent.class, e -> { Soldiers.clear(); Parade.clear(); TrenchGround.reset(); Commanders.clear(); Field.reset(); });
        NeoForge.EVENT_BUS.addListener(net.neoforged.neoforge.event.server.ServerStartedEvent.class, e -> DivisionVehicles.clear(e.getServer()));
    }

    // ---------------------------------------------------------------- manpower

    /** barracks beds and the men housed in them, per town and for the nation */
    public record Manpower(int beds, int soldiers, Map<UUID, int[]> towns) {
        public int free() { return Math.max(0, beds - soldiers); }
    }

    public static Manpower manpower(WorldSnapshot w, java.util.Collection<TownRecord> towns, java.util.function.Function<UUID, TownState> state, UUID nation) {
        Map<UUID, int[]> per = new LinkedHashMap<>();
        int beds = 0, men = 0;
        for (TownRecord t : towns) {
            if (!nation.equals(t.nation())) continue;
            TownState st = state.apply(t.id());
            int b = st == null || st.stats == null ? 0 : st.stats.barracks;
            per.put(t.id(), new int[] {b, 0});
            beds += b;
        }
        for (Division d : w.divisions) {
            if (!d.nation.equals(nation)) continue;
            men += d.men;
            int[] e = per.get(d.home);
            if (e != null) e[1] += d.men;
        }
        return new Manpower(beds, men, per);
    }

    public static Manpower manpower(MinecraftServer server, UUID nation) {
        return manpower(OctoWorldData.get(server).state, OctoWorld.get(server).towns(), id -> TownData.get(server).state(id), nation);
    }

    // ---------------------------------------------------------------- requests from the designer

    public static void handle(ServerPlayer p, Op op, String a, String b, List<String> slots) {
        OctoWorldData data = OctoWorldData.get(p.server);
        WorldSnapshot w = data.state;
        Nation n = w.nationOf(p.getUUID());
        if (n == null) return;
        if (!n.may(p.getUUID(), dev.octocraft.world.Council.Power.ARMY)) { reply(p, "Only the nation's leader commands the army."); return; }
        String err = switch (op) {
            case SAVE_TEMPLATE -> ArmyBuilder.save(w, n, a, b, slots);
            case DELETE_TEMPLATE -> ArmyBuilder.delete(w, n, a);
            case DUPLICATE_TEMPLATE -> ArmyBuilder.duplicate(w, n, a, b);
            case RENAME_TEMPLATE -> ArmyBuilder.rename(w, n, a, b);
            case TRAIN_MANY -> { Formations.ensure(w); yield ArmyBuilder.raiseMany(p.server, w, n, a, b, slots.isEmpty() ? "1" : slots.get(0), p); }
            case TRAIN -> { Formations.ensure(w); yield train(p.server, w, n, a, b); }
            case DISBAND -> disband(p.server, w, n, a);
            case RAISE_GENERAL -> Operations.raise(p.server, w, n, a);
            case RENAME_GENERAL -> Operations.rename(w, n, a, b);
            case DISMISS_GENERAL -> Operations.dismiss(p.server, w, n, a);
            case ASSIGN_GENERAL -> Operations.assign(w, n, a, b);
            case ATTACH_DIVISION -> Operations.attach(w, n, a, b);
            case OPERATION -> Operations.operation(p.server, w, n, a, b);
            case SCHOOL -> Operations.school(p.server, w, n, a, b);
            case RAISE_ADMIRAL -> dev.octocraft.war.navy.NavalOps.raise(p.server, w, n, a);
            case RENAME_ADMIRAL -> dev.octocraft.war.navy.NavalOps.rename(w, n, a, b);
            case DISMISS_ADMIRAL -> dev.octocraft.war.navy.NavalOps.dismiss(p.server, w, n, a);
            case ASSIGN_ADMIRAL -> dev.octocraft.war.navy.NavalOps.assign(w, n, a, b);
            case ATTACH_FLEET -> dev.octocraft.war.navy.NavalOps.attach(w, n, a, b);
            case NAVAL_OPERATION -> dev.octocraft.war.navy.NavalOps.operation(p.server, w, n, a, b);
            case NAVAL_SCHOOL -> dev.octocraft.war.navy.NavalOps.school(p.server, w, n, a, b);
            case ADVISE -> Operations.advise(p.server, w, n, a, b);
            case RISK -> Operations.risk(p.server, w, n, a, b);
            case FORM_BRIGADE -> Brigades.form(p.server, w, n, String.join(",", slots), b);
            case DISBAND_BRIGADE -> Brigades.disband(p.server, w, n, a);
            case RIDE -> Commanders.order(p.server, w, n, a, b);
            case SAVE_FLEET -> dev.octocraft.war.navy.FleetDesigns.save(w, n, a, b, slots);
            case DELETE_FLEET -> dev.octocraft.war.navy.FleetDesigns.delete(w, n, a);
            case DUPLICATE_FLEET -> dev.octocraft.war.navy.FleetDesigns.duplicate(w, n, a);
            case RENAME_FLEET -> dev.octocraft.war.navy.FleetDesigns.rename(w, n, a, b);
            case FORM_FLEET -> dev.octocraft.war.navy.FleetDesigns.form(p.server, w, n, a, b, p);
            case STATION, MUSTER, RETURN_IDLE -> Barracks.request(p.server, w, n, op, a, b);
        };
        if (err != null) { reply(p, err); return; }
        data.setDirty();
        OctoNetwork.syncAll(p.server);
    }

    /**
     * why a division of this design can't be raised at the town, its kit and coins aside (null: it can): the units, the
     * barracks' beds, the conscription law and the people left at home. The designer's screens ask the same question.
     */
    public static String blocked(WorldSnapshot w, Nation n, DivisionTemplate t, TownRecord town, java.util.Collection<TownRecord> towns,
                                 java.util.function.Function<UUID, TownState> state) {
        DivisionStats d = t.stats(w, n);
        if (d.lineUnits == 0) return "The design has no line units.";
        for (String sid : t.slots()) {                                     // another culture's own units: never
            UnitType u = UnitType.get(sid);
            if (u != null && !u.availableTo(n.culture)) return ArmyBuilder.cultureRefusal(u);
            String tech = u == null ? null : dev.octocraft.world.tech.TechService.refusal(w, n, "unit:" + sid, u.name());
            if (tech != null) return tech + ".";
        }
        if (w.occupations.containsKey(town.id())) return town.name() + " is under enemy occupation.";
        TownState st = state.apply(town.id());
        if (st == null) return null;
        Manpower mp = manpower(w, towns, state, n.id);
        int[] here = mp.towns().getOrDefault(town.id(), new int[] {0, 0});
        if (here[0] == 0) return town.name() + " has no barracks.";
        if (here[0] - here[1] < d.men)
            return town.name() + "'s barracks have " + Math.max(0, here[0] - here[1]) + " free beds; the division needs " + d.men + ". Build more barracks.";
        // conscription law: the share of all the nation's people (at home and under arms) that may be in uniform
        int civilians = 0;
        for (TownRecord x : towns) {
            TownState xs = n.id.equals(x.nation()) ? state.apply(x.id()) : null;
            if (xs != null) civilians += xs.population;
        }
        double share = dev.octocraft.world.law.LawService.modifier(w, n, dev.octocraft.world.law.Mod.RECRUITABLE);
        int cap = (int) Math.floor(share * (civilians + mp.soldiers()));
        if (mp.soldiers() + d.men > cap)
            return "Conscription allows " + cap + " men under arms (" + Math.round(share * 100) + "% of " + (civilians + mp.soldiers())
                    + " people); you have " + mp.soldiers() + " and the division needs " + d.men + ". Change the conscription law or grow the towns.";
        if (st.population - d.men < MIN_CIVILIANS)
            return town.name() + " has " + st.population + " people; raising " + d.men + " men would leave fewer than " + MIN_CIVILIANS + " civilians.";
        return null;
    }

    /** raises a division of design {@code templateId} at town {@code townId} */
    public static String train(MinecraftServer server, WorldSnapshot w, Nation n, String templateId, String townId) {
        DivisionTemplate t = null;
        for (DivisionTemplate x : w.templates) if (x.nation.equals(n.id) && x.id.toString().equals(templateId)) t = x;
        if (t == null) return "No such design.";
        TownRecord town = OctoWorld.get(server).towns().stream().filter(x -> x.id().toString().equals(townId)).findFirst().orElse(null);
        if (town == null || !n.id.equals(town.nation())) return "Not one of your towns.";
        String no = blocked(w, n, t, town, OctoWorld.get(server).towns(), id -> TownData.get(server).state(id));
        if (no != null) return no;
        DivisionStats d = t.stats(w, n);
        TownState st = TownData.get(server).state(town.id());
        // the best rifle in store: magazine rifles for the whole regiment, if the town has them
        ArmyQuality issued = dev.octocraft.world.tech.TechService.issue(w, n, t.quality);
        int rifles = d.equipment.getOrDefault("octocraft:rifle", 0);
        boolean magazine = rifles > 0 && dev.octocraft.world.tech.TechService.allowed(w, n, "recipe:magazine_rifle")
                && st.stockpile.getOrDefault("octocraft:magazine_rifle", 0) >= rifles;
        if (magazine) d = DivisionStats.of(t.lineList(), t.supportList(), issued, 1);
        StringBuilder missing = new StringBuilder();
        for (var e : d.equipment.entrySet()) {
            int have = st.stockpile.getOrDefault(e.getKey(), 0);
            if (have < e.getValue()) missing.append(missing.isEmpty() ? "" : ", ").append(e.getValue() - have).append(' ')
                    .append(TownState.item(e.getKey()).getDescription().getString());
        }
        if (!missing.isEmpty()) {
            String hint = "";
            if (st.stockpile.getOrDefault("octocraft:truck", 0) < d.equipment.getOrDefault("octocraft:truck", 0))
                hint = " The commissariat needs its supply wagons: an Armoury makes them (Supply wagons line: planks, iron and remounts).";
            return "Short in " + town.name() + "'s stockpile: " + missing + "." + hint;
        }
        if (n.treasury < d.cost)                                          // bounties, advance pay, the officers' commissions
            return "Raising it costs " + d.cost + " coins; the treasury holds " + (int) Math.floor(n.treasury) + ".";
        n.treasury -= d.cost;
        for (var e : d.equipment.entrySet()) st.take(TownState.item(e.getKey()), e.getValue());
        st.population -= d.men;
        TownService.recompute(st);
        TownService.sync(server, town, st);
        long now = server.overworld().getGameTime();
        String tid = t.id.toString();
        int number = 1 + (int) w.divisions.stream().filter(x -> x.nation.equals(n.id) && x.template.equals(tid)).count();
        double speed = Math.max(0.3, 1 + dev.octocraft.world.law.LawService.modifier(w, n, dev.octocraft.world.law.Mod.TRAINING_SPEED));
        Division div = new Division(UUID.randomUUID(), n.id, town.id(), t.id.toString(), ordinal(number) + " " + t.name,
                t.slots(), d.men, now + Math.round(d.trainSeconds * 20L / speed));
        div.quality = issued.encode();
        if (!issued.equals(t.quality)) div.meant = t.quality.encode();     // (re-armed when its nation has the rifles: Rearm)
        if (magazine) div.magazine = 1;                                 // the designer's dials go with it into the field
        if (t.quality.training().xp > 0) div.xp = Division.TRAINED_XP + t.quality.training().xp;
        Barracks.enter(div, town);                                        // it starts in the barracks that raised it
        w.divisions.add(div);
        return null;
    }

    public static String disband(MinecraftServer server, WorldSnapshot w, Nation n, String divisionId) {
        Division d = null;
        for (Division x : w.divisions) if (x.nation.equals(n.id) && x.id.toString().equals(divisionId)) d = x;
        if (d == null) return "No such division.";
        w.divisions.remove(d);
        var town = OctoWorld.get(server).town(d.home);
        if (town.isPresent()) {
            TownState st = TownData.get(server).state(d.home);
            st.population += d.men;                                   // the men go home
            // their kit back into store, past the storage limit if need be: it was the town's to begin with
            // (only what survived: losses in the field are gone)
            final double share = d.equipment;
            d.stats().equipment.forEach((k, c) -> st.stockpile.merge(k, (int) Math.floor(c * share), Integer::sum));
            TownService.recompute(st);
            TownService.sync(server, town.get(), st);
        }
        return null;
    }

    public static String ordinal(int n) {
        int m = n % 100;
        String suf = m >= 11 && m <= 13 ? "th" : switch (n % 10) { case 1 -> "st"; case 2 -> "nd"; case 3 -> "rd"; default -> "th"; };
        return n + suf;
    }

    private static void tick(MinecraftServer server) {
        long now = server.overworld().getGameTime();
        if (now % 20 != 0) return;
        OctoWorldData data = OctoWorldData.get(server);
        boolean changed = Formations.ensure(data.state);                // every nation's three formations
        for (Division d : data.state.divisions) {                       // the nation's laws, as the field reads them
            Nation n = data.state.nations.get(d.nation);
            if (n == null) continue;
            d.lawOrg = dev.octocraft.world.law.LawService.modifier(data.state, n, dev.octocraft.world.law.Mod.ORGANISATION);
            d.lawQuality = dev.octocraft.world.law.LawService.modifier(data.state, n, dev.octocraft.world.law.Mod.UNIT_QUALITY);
            d.lawSupply = dev.octocraft.world.law.LawService.modifier(data.state, n, dev.octocraft.world.law.Mod.SUPPLY);
            d.lawUpkeep = dev.octocraft.world.law.LawService.modifier(data.state, n, dev.octocraft.world.law.Mod.EQUIPMENT_UPKEEP);
        }
        for (Division d : data.state.divisions) {
            if (d.readyAt <= 0 || d.readyAt > now) continue;
            d.readyAt = 0;
            changed = true;
            Nation n = data.state.nations.get(d.nation);
            double drill = n == null ? 0 : dev.octocraft.world.law.LawService.modifier(data.state, n, dev.octocraft.world.law.Mod.UNIT_EXPERIENCE);
            d.xp = Math.max(d.xp, Math.min(Division.DRILL_CAP, Division.TRAINED_XP * Math.max(0, 1 + drill * 2.5)));
            if (n == null) continue;
            Component msg = Component.literal("§6" + d.name + "§r has finished training and is ready (" + d.men + " men).");
            for (ServerPlayer p : server.getPlayerList().getPlayers()) if (n.members.contains(p.getUUID())) p.sendSystemMessage(msg);
        }
        if (changed) {
            data.setDirty();
            OctoNetwork.syncAll(server);
        }
    }

    private static void reply(ServerPlayer p, String msg) {
        OctoNetwork.feedback(p, Component.literal(msg));
    }
}
