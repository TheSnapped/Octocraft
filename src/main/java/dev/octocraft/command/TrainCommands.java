package dev.octocraft.command;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import dev.octocraft.logistics.LogisticsService;
import dev.octocraft.rail.Consist;
import dev.octocraft.town.Defs;
import dev.octocraft.town.PlacedRoad;
import dev.octocraft.town.TownData;
import dev.octocraft.world.Culture;
import dev.octocraft.world.Freight;
import dev.octocraft.world.Nation;
import dev.octocraft.world.OctoWorld;
import dev.octocraft.world.OctoWorldData;
import dev.octocraft.world.Route;
import dev.octocraft.world.TownRecord;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * /octocraft train spawn [culture] [cargo]: a test train down the railway nearest you, starting 150 blocks
 * before you so it passes by. It carries nothing real (no stockpile is touched) and vanishes at the line's end.
 */
public final class TrainCommands {
    private static final List<String> CARGO = List.of("coal", "ore", "stone", "sand", "oil", "goods", "mixed");

    public static void register(CommandDispatcher<CommandSourceStack> d) {
        d.register(Commands.literal("octocraft").requires(s -> s.hasPermission(2))
                .then(Commands.literal("train")
                        .then(Commands.literal("spawn").executes(c -> spawn(c, null, "mixed"))
                                .then(Commands.argument("culture", StringArgumentType.word())
                                        .suggests((c, b) -> SharedSuggestionProvider.suggest(
                                                Arrays.stream(Culture.values()).map(Culture::id), b))
                                        .executes(c -> spawn(c, StringArgumentType.getString(c, "culture"), "mixed"))
                                        .then(Commands.argument("cargo", StringArgumentType.word())
                                                .suggests((c, b) -> SharedSuggestionProvider.suggest(CARGO, b))
                                                .executes(c -> spawn(c, StringArgumentType.getString(c, "culture"),
                                                        StringArgumentType.getString(c, "cargo"))))))
                        .then(Commands.literal("clear").executes(TrainCommands::clear))));
        // /octocraft convoy spawn <wagon|truck> [culture]: a test convoy down the road nearest you
        d.register(Commands.literal("octocraft").requires(s -> s.hasPermission(2))
                .then(Commands.literal("convoy")
                        .then(Commands.literal("spawn")
                                .then(Commands.argument("carrier", StringArgumentType.word())
                                        .suggests((c, b) -> SharedSuggestionProvider.suggest(List.of("wagon", "truck"), b))
                                        .executes(c -> spawn(c, null, "goods", StringArgumentType.getString(c, "carrier")))
                                        .then(Commands.argument("culture", StringArgumentType.word())
                                                .suggests((c, b) -> SharedSuggestionProvider.suggest(
                                                        Arrays.stream(Culture.values()).map(Culture::id), b))
                                                .executes(c -> spawn(c, StringArgumentType.getString(c, "culture"), "goods",
                                                        StringArgumentType.getString(c, "carrier"))))))
                        .then(Commands.literal("clear").executes(TrainCommands::clear))));
    }

    static final List<String> COMBAT = List.of("tank", "ltank", "htank", "td", "spaa", "apc", "jeep", "moto",
            "atgun", "aagun", "fgun", "mg", "mortar", "cas", "fighter", "bomber", "recon", "transport",
            "clipper", "steam_clipper", "man_of_war", "ironclad", "longboat", "flatboat", "cargoship");

    /** warships are one design each (no culture); a cargo ship is the culture's own */
    static final java.util.Set<String> WARSHIPS = java.util.Set.of("clipper", "steam_clipper", "man_of_war", "ironclad", "longboat", "flatboat");

    /** /octocraft combat spawn <type> [culture]: a combat vehicle beside you to climb into (right-click) and drive */
    public static void registerCombat(com.mojang.brigadier.CommandDispatcher<CommandSourceStack> d) {
        d.register(Commands.literal("octocraft").requires(s -> s.hasPermission(2))
                .then(Commands.literal("combat")
                        .then(Commands.literal("spawn")
                                .then(Commands.argument("type", StringArgumentType.word())
                                        .suggests((c, b) -> SharedSuggestionProvider.suggest(COMBAT, b))
                                        .executes(c -> combat(c, StringArgumentType.getString(c, "type"), null))
                                        .then(Commands.argument("culture", StringArgumentType.word())
                                                .suggests((c, b) -> SharedSuggestionProvider.suggest(Arrays.stream(Culture.values()).map(Culture::id), b))
                                                .executes(c -> combat(c, StringArgumentType.getString(c, "type"),
                                                        StringArgumentType.getString(c, "culture"))))))));
    }

    private static int combat(CommandContext<CommandSourceStack> c, String type, String culture) {
        var src = c.getSource();
        if (src.getPlayer() == null) return 0;
        if (!COMBAT.contains(type)) {
            src.sendFailure(Component.literal("Unknown type " + type + ": one of " + String.join(", ", COMBAT)));
            return 0;
        }
        String cul = culture != null ? Culture.byId(culture).id() : null;
        if (cul == null) {
            Nation mine = OctoWorldData.get(src.getServer()).state.nationOf(src.getPlayer().getUUID());
            cul = mine != null && mine.culture != null && !mine.culture.isEmpty() ? mine.culture : "german";
        }
        String model = WARSHIPS.contains(type) ? "ship_" + type : type.equals("cargoship") ? "ship_clipper" : type + "_" + cul;
        if (!dev.octocraft.vehicle.Convoys.testUnit(src.getPlayer(), model)) {
            src.sendFailure(Component.literal("No model " + model));
            return 0;
        }
        String what = model;
        src.sendSuccess(() -> Component.literal("A " + what.replace('_', ' ') + " beside you: right-click to climb in and drive"
                + (dev.octocraft.vehicle.VehicleSizes.turreted(what) ? ". WASD drives, the mouse lays the gun, left click fires, space the MG, right click the gunner's sight,"
                        + " 1/2 AP/HE, V the driver's view, C binoculars" : "")
                + (dev.octocraft.vehicle.VehicleSizes.aircraft(what) ? ". W opens the throttle, it flies where you look, A/D rudder, left click fires,"
                        + " hold right click to look round (the gunners follow), space drops a bomb" : "")
                + ". It comes with a full load of ammunition; sneak + right-click it at a town to load more."), false);
        return 1;
    }

    /** /octocraft ship spawn|drive [culture]: a test ship in to the nearest quay, or one for you to steer */
    public static void registerShips(com.mojang.brigadier.CommandDispatcher<CommandSourceStack> d) {
        for (String op : List.of("spawn", "drive"))
            d.register(Commands.literal("octocraft").requires(s -> s.hasPermission(2))
                    .then(Commands.literal("ship")
                            .then(Commands.literal(op).executes(c -> ship(c, null, op.equals("drive")))
                                    .then(Commands.argument("culture", StringArgumentType.word())
                                            .suggests((c, b) -> SharedSuggestionProvider.suggest(
                                                    Arrays.stream(Culture.values()).map(Culture::id), b))
                                            .executes(c -> ship(c, StringArgumentType.getString(c, "culture"), op.equals("drive")))))));
    }

    private static int ship(CommandContext<CommandSourceStack> c, String culture, boolean drive) {
        var src = c.getSource();
        var level = src.getLevel();
        var quay = dev.octocraft.logistics.Harbour.quay(level, net.minecraft.core.BlockPos.containing(src.getPosition()));
        if (quay == null) {
            src.sendFailure(Component.literal("No deep water within 40 blocks"));
            return 0;
        }
        String cul = culture == null ? null : Culture.byId(culture).id();
        if (drive) {
            if (src.getPlayer() == null) return 0;
            dev.octocraft.vehicle.Convoys.testShip(src.getPlayer(), quay, cul);
            src.sendSuccess(() -> Component.literal("A ship for you at the water's edge: board her and right-click to take the helm"), false);
            return 1;
        }
        long[] ch = dev.octocraft.logistics.Harbour.channel(level, quay);
        if (ch == null) {
            src.sendFailure(Component.literal("This water doesn't reach the open sea"));
            return 0;
        }
        long[] path = new long[ch.length];
        for (int i = 0; i < ch.length; i++) path[i] = ch[ch.length - 1 - i];     // in from the sea to the quay
        // and a stretch further out, so she comes in from beyond sight
        double len = 0;
        for (int i = 1; i < path.length; i++)
            len += Math.hypot(Route.x(path[i]) - Route.x(path[i - 1]), Route.z(path[i]) - Route.z(path[i - 1]));
        Defs.Carrier ship = Defs.CARRIERS.server().get("ship");
        if (ship == null) return 0;
        var w = OctoWorldData.get(src.getServer()).state;
        long now = level.getGameTime();
        Nation mine = src.getPlayer() == null ? null : w.nationOf(src.getPlayer().getUUID());
        Freight f = new Freight(UUID.randomUUID(), mine == null ? UUID.randomUUID() : mine.id, UUID.randomUUID(), UUID.randomUUID(),
                "ship", 1, Freight.TEST, new LinkedHashMap<>(Map.of("minecraft:oak_planks", 2000)), path, now,
                now + Math.max(200, Math.round(len / ship.speed() * 20)), false);
        f.ramp = LogisticsService.ramp(ship);
        if (cul != null) f.culture = cul;
        w.freight.add(f);
        LogisticsService.changed();
        int blocks = (int) len;
        src.sendSuccess(() -> Component.literal("Test ship coming in to the quay, " + blocks + " blocks out"), false);
        return 1;
    }

    private static int spawn(CommandContext<CommandSourceStack> c, String culture, String cargo) {
        return spawn(c, culture, cargo, "train");
    }

    private static int spawn(CommandContext<CommandSourceStack> c, String culture, String cargo, String carrier) {
        var src = c.getSource();
        var server = src.getServer();
        Vec3 me = src.getPosition();
        // the railway nearest to me: a whole world-map line if it belongs to one, else the town road
        long[] best = null;
        double bestD = 256;
        var w = OctoWorldData.get(server).state;
        TownData td = TownData.get(server);
        for (TownRecord t : OctoWorld.get(server).towns()) {
            for (PlacedRoad r : td.state(t.id()).roads) {
                Defs.Road road = Defs.ROADS.server().get(r.type);
                if (road == null || road.track().isPresent() != carrier.equals("train")) continue;
                double dd = segDist(me.x, me.z, r.ax, r.az, r.bx, r.bz);
                if (dd >= bestD) continue;
                bestD = dd;
                Route route = r.route != 0 ? w.route(r.route) : null;
                best = route != null ? route.points() : new long[] {Route.pack(r.ax, r.az), Route.pack(r.bx, r.bz)};
            }
        }
        if (best == null) {
            src.sendFailure(Component.literal(carrier.equals("train") ? "No railway within 256 blocks" : "No road within 256 blocks"));
            return 0;
        }
        boolean rail = carrier.equals("train");
        long[] path = from(best, me.x, me.z, rail ? 150 : 50);
        double len = 0;
        for (int i = 1; i < path.length; i++)
            len += Math.hypot(Route.x(path[i]) - Route.x(path[i - 1]), Route.z(path[i]) - Route.z(path[i - 1]));
        Defs.Carrier train = Defs.CARRIERS.server().get(carrier);
        if (train == null) {
            src.sendFailure(Component.literal("Unknown carrier " + carrier));
            return 0;
        }
        double speed = train.speed();
        long now = server.overworld().getGameTime();
        Nation mine = src.getPlayer() == null ? null : w.nationOf(src.getPlayer().getUUID());
        Freight f = new Freight(UUID.randomUUID(), mine == null ? UUID.randomUUID() : mine.id, UUID.randomUUID(), UUID.randomUUID(),
                carrier, rail ? 1 : 4, Freight.TEST, rail ? cargo(cargo) : new LinkedHashMap<>(Map.of("minecraft:oak_planks", 200)), path, now, now + Math.max(20, Math.round(len / speed * 20)), false);
        if (rail) f.consist = Consist.of(f.cargo);
        f.ramp = LogisticsService.ramp(train);
        if (culture != null) f.culture = Culture.byId(culture).id();
        w.freight.add(f);
        LogisticsService.changed();
        String who = f.culture.isEmpty() ? (mine == null ? Culture.DEFAULT.id() : mine.culture) : f.culture;
        int blocks = (int) len, cars = rail ? Consist.wagons(f.consist, false).size() : 4;
        src.sendSuccess(() -> Component.literal("Test " + carrier + (rail ? "" : " convoy") + " (" + who + ", " + cars
                + (rail ? " cars" : " vehicles") + ") on its way, " + blocks + " blocks"), false);
        return 1;
    }

    private static int clear(CommandContext<CommandSourceStack> c) {
        var w = OctoWorldData.get(c.getSource().getServer()).state;
        int n = w.freight.size();
        w.freight.removeIf(f -> f.line == Freight.TEST);
        int removed = n - w.freight.size();
        LogisticsService.changed();
        c.getSource().sendSuccess(() -> Component.literal("Removed " + removed + " test trains"), false);
        return removed;
    }

    private static Map<String, Integer> cargo(String kind) {
        Map<String, Integer> m = new LinkedHashMap<>();
        switch (kind) {
            case "coal" -> m.put("minecraft:coal", 30000);
            case "ore" -> m.put("minecraft:raw_iron", 30000);
            case "stone" -> m.put("minecraft:cobblestone", 30000);
            case "sand" -> m.put("minecraft:sand", 30000);
            case "oil" -> m.put("octocraft:fuel", 30000);
            case "goods" -> m.put("minecraft:oak_planks", 30000);
            default -> {
                m.put("minecraft:coal", 9000);
                m.put("minecraft:raw_iron", 6000);
                m.put("octocraft:fuel", 6000);
                m.put("minecraft:oak_planks", 9000);
            }
        }
        return m;
    }

    /** the path from `back` blocks before the point nearest (x, z) to its end */
    private static long[] from(long[] pts, double x, double z, double back) {
        double[] at = new double[pts.length];
        double bestD = Double.MAX_VALUE, bestS = 0;
        for (int i = 1; i < pts.length; i++) {
            double ax = Route.x(pts[i - 1]), az = Route.z(pts[i - 1]), bx = Route.x(pts[i]), bz = Route.z(pts[i]);
            double l = Math.hypot(bx - ax, bz - az);
            at[i] = at[i - 1] + l;
            double t = l == 0 ? 0 : Math.max(0, Math.min(1, ((x - ax) * (bx - ax) + (z - az) * (bz - az)) / (l * l)));
            double d = Math.hypot(ax + (bx - ax) * t - x, az + (bz - az) * t - z);
            if (d < bestD) { bestD = d; bestS = at[i - 1] + l * t; }
        }
        double start = Math.max(0, bestS - back);
        List<Long> out = new ArrayList<>();
        for (int i = 1; i < pts.length; i++) {
            if (at[i] <= start) continue;
            if (out.isEmpty()) {
                double l = at[i] - at[i - 1], t = l == 0 ? 0 : (start - at[i - 1]) / l;
                out.add(Route.pack((int) Math.round(Route.x(pts[i - 1]) + (Route.x(pts[i]) - Route.x(pts[i - 1])) * t),
                        (int) Math.round(Route.z(pts[i - 1]) + (Route.z(pts[i]) - Route.z(pts[i - 1])) * t)));
            }
            out.add(pts[i]);
        }
        if (out.size() < 2) return pts;
        return out.stream().mapToLong(Long::longValue).toArray();
    }

    private static double segDist(double x, double z, double ax, double az, double bx, double bz) {
        double dx = bx - ax, dz = bz - az, l2 = dx * dx + dz * dz;
        double t = l2 == 0 ? 0 : Math.max(0, Math.min(1, ((x - ax) * dx + (z - az) * dz) / l2));
        return Math.hypot(ax + dx * t - x, az + dz * t - z);
    }

    private TrainCommands() {}
}
