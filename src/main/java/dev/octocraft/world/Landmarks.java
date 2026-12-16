package dev.octocraft.world;

import dev.octocraft.Octocraft;
import dev.octocraft.network.OctoNetwork;
import dev.octocraft.town.BuildingTypes;
import dev.octocraft.town.PlacedBuilding;
import dev.octocraft.town.TownData;
import dev.octocraft.town.TownState;
import dev.octocraft.town.TownStats;
import dev.octocraft.world.law.Mod;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

/**
 * National landmarks: one great building per culture (town_building JSON with {@code "landmark": true}). A nation may
 * raise one, in its capital once the capital is a city ({@code town.Placement#nationRules}). Once it is complete the
 * whole nation has its bonus for as long as the building stands and its town is the nation's: if the capital moves
 * the landmark keeps working where it is; if its town is lost the bonus stops (and comes back if the town is retaken);
 * if it is pulled down or destroyed it is gone and the nation may raise another.
 *
 * <p>Every number is in {@link #TABLE}: law modifiers ({@link Mod}, read through {@code LawService#modifier}) plus the
 * keys below for the bonuses no law gives.
 */
public final class Landmarks {
    /** cover added to a happiness need in every town (0.25 = a quarter of the people served) */
    public static final String ORDER = "order", LEISURE = "leisure", LUXURIES = "luxuries";
    /** order cover in the towns of the nation's subjects */
    public static final String SUBJECT_ORDER = "subject_order";
    /** the services are expected only of towns this share larger (0.25: a town of 75 is held to what one of 60 is) */
    public static final String UNREST_SIZE = "unrest_size";
    /** share off a soldier's daily pay */
    public static final String SOLDIER_PAY = "soldier_pay";
    /** share off the political power a law costs */
    public static final String LAW_COST = "law_cost";
    /** output of farms and ranches (farm, estancia), and of mines and timber camps (mine, camp) */
    public static final String FARM_OUTPUT = "farm_output", MINE_OUTPUT = "mine_output";
    /** more tribute (a share of the subjects' output), and loyalty: desire for independence rises slower, falls faster */
    public static final String TRIBUTE = "tribute", LOYALTY = "loyalty";
    /** share off the supplies a settler convoy takes, and faster convoys (0.25 = a quarter faster) */
    public static final String SETTLER_COST = "settler_cost", CONVOY_SPEED = "convoy_speed";

    /** one landmark: its culture, law modifiers, other bonuses (keys above) and the bonus in words */
    public record Def(String culture, Map<Mod, Double> mods, Map<String, Double> other, String bonus) {}

    /** building id -> landmark. All the tuning is here. */
    public static final Map<String, Def> TABLE = new LinkedHashMap<>();

    private static void def(String id, String culture, Map<Mod, Double> mods, Map<String, Double> other, String bonus) {
        TABLE.put(Octocraft.id(id).toString(), new Def(culture, mods, other, bonus));
    }

    static {
        def("white_house", "american", Map.of(Mod.HAPPINESS, 0.10, Mod.PP_GAIN, 0.30), Map.of(),
                "+10 happiness in every town; +30% political power");
        def("palace_of_westminster", "british", Map.of(), Map.of(ORDER, 0.40, LAW_COST, 0.35),
                "+40% order in every town; laws cost 35% less political power");
        def("arc_de_triomphe", "french", Map.of(Mod.ORGANISATION, 0.25, Mod.UNIT_EXPERIENCE, 0.15), Map.of(),
                "+25% organisation and +15% drill for every division");
        def("brandenburg_gate", "german", Map.of(Mod.TRAINING_SPEED, 0.45, Mod.UNIT_QUALITY, 0.05), Map.of(),
                "divisions train 45% faster; +5% division quality");
        def("royal_palace_amsterdam", "dutch", Map.of(Mod.INCOME, 0.30), Map.of(LEISURE, 0.20),
                "+30% treasury income; markets busier (+20% leisure in every town)");
        def("galleria_vittorio_emanuele", "italian", Map.of(), Map.of(LEISURE, 0.35, LUXURIES, 0.35),
                "+35% leisure and +35% luxuries in every town");
        def("imperial_palace", "japanese", Map.of(Mod.CONVERSION, 0.50, Mod.MIL_OUTPUT, 0.10), Map.of(),
                "factory lines retool 50% faster; +10% military factory output");
        def("winter_palace", "russian", Map.of(), Map.of(UNREST_SIZE, 0.50, SOLDIER_PAY, 0.35),
                "towns grow half as large again before they expect services; soldiers' pay 35% lower");
        def("stockholm_palace", "swedish", Map.of(), Map.of(MINE_OUTPUT, 0.40),
                "+40% output from mines and timber camps");
        def("dolmabahce_palace", "ottoman", Map.of(), Map.of(SUBJECT_ORDER, 0.50, ORDER, 0.25),
                "+50% order in subjects' towns, +25% in the nation's own");
        def("casa_rosada", "south_american", Map.of(), Map.of(FARM_OUTPUT, 0.40),
                "+40% output from farms and estancias (food and remounts)");
        def("temple_of_heaven", "chinese", Map.of(Mod.GROWTH, 0.50, Mod.HAPPINESS, 0.04), Map.of(),
                "towns grow 50% faster; +4 happiness in every town");
        def("taj_mahal", "indian", Map.of(Mod.HAPPINESS, 0.04), Map.of(LEISURE, 0.20),
                "+4 happiness and +20% faith and leisure in every town");
        def("schonbrunn_palace", "austrian", Map.of(), Map.of(TRIBUTE, 0.20, LOYALTY, 0.45),
                "+20% tribute; subjects' desire for independence rises 45% slower and falls 45% faster");
        def("royal_palace_madrid", "spanish", Map.of(), Map.of(SETTLER_COST, 0.45, CONVOY_SPEED, 0.50),
                "settler convoys take 45% fewer supplies and travel 50% faster");
    }

    /** the latest completion message (devtest) */
    public static Component lastAnnouncement;

    private Landmarks() {}

    @Nullable
    public static Def def(String buildingId) { return TABLE.get(buildingId); }

    /** the law modifier a nation's standing landmarks add (LawService#modifier adds it to the laws') */
    public static double mod(Nation n, Mod m) {
        if (n == null || n.landmarks.isEmpty()) return 0;
        double v = 0;
        for (var e : n.landmarks.entrySet()) {
            Def d = TABLE.get(e.getKey());
            if (d != null && e.getValue().active) v += d.mods.getOrDefault(m, 0.0);
        }
        return v;
    }

    /** one of the other bonuses (keys above) a nation's standing landmarks give */
    public static double value(Nation n, String key) {
        if (n == null || n.landmarks.isEmpty()) return 0;
        double v = 0;
        for (var e : n.landmarks.entrySet()) {
            Def d = TABLE.get(e.getKey());
            if (d != null && e.getValue().active) v += d.other.getOrDefault(key, 0.0);
        }
        return v;
    }

    public static double value(WorldSnapshot w, UUID nation, String key) {
        return nation == null ? 0 : value(w.nations.get(nation), key);
    }

    /** a town's share of its nation's (and its overlord's) landmark bonuses, refreshed every second with the laws */
    public static void townBonus(WorldSnapshot w, Nation n, TownState st) {
        for (int i = 0; i < TownStats.NEEDS.size(); i++) {
            String need = TownStats.NEEDS.get(i).key();
            double v = switch (need) {
                case "order" -> value(n, ORDER) + value(w, w.overlordOf(n.id), SUBJECT_ORDER);
                case "leisure" -> value(n, LEISURE);
                case "luxuries" -> value(n, LUXURIES);
                default -> 0;
            };
            st.needBonus[i] = v;
        }
        st.expectScale = 1 + value(n, UNREST_SIZE);
        for (String k : List.of(FARM_OUTPUT, MINE_OUTPUT)) {
            double v = value(n, k);
            if (v != 0) st.landmark.put(k, v);
        }
    }

    /** extra production output of a building (its id's path) from the nation's landmarks */
    public static double outputBonus(TownState st, String buildingPath) {
        return switch (buildingPath) {
            case "farm", "estancia" -> st.landmark(FARM_OUTPUT);
            case "mine", "camp" -> st.landmark(MINE_OUTPUT);
            default -> 0;
        };
    }

    /** the political power a law costs this nation */
    public static int lawCost(Nation n, int cost) {
        return (int) Math.round(cost * Math.max(0, 1 - value(n, LAW_COST)));
    }

    /** the nation's landmarks for the UI: "Palace of Westminster (London)", lost ones marked */
    public static String describe(Nation n, Map<net.minecraft.resources.ResourceLocation, BuildingTypes.Entry> types) {
        List<String> out = new ArrayList<>();
        n.landmarks.forEach((id, l) -> {
            var e = types.get(net.minecraft.resources.ResourceLocation.tryParse(id));
            out.add((e == null ? id : e.type().name()) + " (" + l.townName + (l.active ? "" : ", lost") + ")");
        });
        return String.join(", ", out);
    }

    // ---- server ---------------------------------------------------------------------------------------

    /**
     * A landmark building was just completed ({@code st}: its town's state, or null to look it up): it becomes the
     * nation's landmark (if the nation has none yet) and everyone hears of it.
     */
    public static void completed(MinecraftServer server, @Nullable TownState st, PlacedBuilding b) {
        if (server == null) return;
        if (st == null)
            for (TownState s : TownData.get(server).all()) if (s.buildings.contains(b)) st = s;
        if (st == null) return;
        TownRecord town = OctoWorld.get(server).town(st.town).orElse(null);
        var e = BuildingTypes.get(b.type);
        if (town == null || town.nation() == null || e.isEmpty() || !e.get().type().landmark()) return;
        OctoWorldData data = OctoWorldData.get(server);
        Nation n = data.state.nations.get(town.nation());
        if (n == null) return;
        String id = b.type.toString();
        if (!n.landmarks.isEmpty()) {                                   // the rules allow one; a second gives nothing
            tell(server, n, Component.literal("The " + e.get().type().name() + " is finished, but " + n.name
                    + " already has its landmark: it gives no further bonus."));
            return;
        }
        if (!e.get().type().allowedFor(n.culture)) {                    // a captured site of another culture's landmark
            tell(server, n, Component.literal("The " + e.get().type().name() + " is finished, but it is not "
                    + n.name + "'s own landmark: it gives no bonus."));
            return;
        }
        n.landmarks.put(id, new Nation.Landmark(town.id(), b.id, town.name(), server.overworld().getGameTime()));
        Component msg = Component.translatable("msg.octocraft.landmark.completed", n.name, e.get().type().name());
        lastAnnouncement = msg;
        dev.octocraft.world.diplo.DiplomacyService.broadcast(server, msg);
        Def d = def(id);
        if (d != null) tell(server, n, Component.literal("§6" + e.get().type().name() + ":§r " + d.bonus));
        data.setDirty();
        OctoNetwork.syncAll(server);
    }

    /**
     * A nation took over a town ({@code SettlementService#tookOver}): a finished landmark there that no nation holds as
     * its own (one a native state raised, the Taj Mahal at Agra; or one whose nation is gone) becomes the new owner's
     * landmark, whatever its culture, if the nation has none yet. A landmark another nation built stays theirs (a
     * captured landmark gives the captor nothing, {@link #validate}). Returns the landmark's name, or null.
     */
    @Nullable
    public static String acquired(MinecraftServer server, Nation n, TownRecord town) {
        if (server == null || n == null || town == null) return null;
        OctoWorldData data = OctoWorldData.get(server);
        TownState st = TownData.get(server).state(town.id());
        for (PlacedBuilding b : st.buildings) {
            var e = BuildingTypes.get(b.type);
            if (e.isEmpty() || !e.get().type().landmark() || !b.complete) continue;
            boolean held = false;
            for (Nation o : data.state.nations.values())
                for (Nation.Landmark l : o.landmarks.values())
                    if (l.town.equals(town.id()) && l.building == b.id) held = true;
            if (held) continue;
            String name = e.get().type().name();
            if (!n.landmarks.isEmpty()) {
                tell(server, n, Component.literal("The " + name + " in " + town.name() + " is yours, but " + n.name
                        + " already has its landmark: it gives no further bonus."));
                continue;
            }
            n.landmarks.put(b.type.toString(), new Nation.Landmark(town.id(), b.id, town.name(), server.overworld().getGameTime()));
            Component msg = Component.literal("§6" + n.name + " holds the " + name + " at " + town.name() + ".");
            lastAnnouncement = msg;
            dev.octocraft.world.diplo.DiplomacyService.broadcast(server, msg);
            Def d = def(b.type.toString());
            if (d != null) tell(server, n, Component.literal("§6" + name + ":§r " + d.bonus));
            data.setDirty();
            OctoNetwork.syncAll(server);
            return name;
        }
        return null;
    }

    /**
     * Once a second: a landmark pulled down or destroyed is gone; one whose town another nation holds stops working
     * until it is the nation's again.
     */
    public static void validate(MinecraftServer server) {
        OctoWorldData data = OctoWorldData.get(server);
        boolean changed = false;
        for (Nation n : data.state.nations.values()) {
            if (n.landmarks.isEmpty()) continue;
            var it = n.landmarks.entrySet().iterator();
            while (it.hasNext()) {
                var en = it.next();
                Nation.Landmark l = en.getValue();
                TownRecord town = OctoWorld.get(server).town(l.town).orElse(null);
                PlacedBuilding b = town == null ? null : TownData.get(server).state(town.id()).building(l.building).orElse(null);
                String name = BuildingTypes.get(net.minecraft.resources.ResourceLocation.parse(en.getKey()))
                        .map(x -> x.type().name()).orElse(en.getKey());
                if (b == null || !b.type.toString().equals(en.getKey()) || !b.complete) {
                    it.remove();
                    changed = true;
                    tell(server, n, Component.literal("§cThe " + name + " no longer stands: its bonus is lost."));
                    continue;
                }
                boolean held = n.id.equals(town.nation());
                if (held != l.active) {
                    l.active = held;
                    changed = true;
                    tell(server, n, Component.literal(held ? "§aThe " + name + " is ours again: its bonus is restored."
                            : "§c" + town.name() + " is lost, and with it the " + name + "'s bonus."));
                }
                if (!town.name().equals(l.townName)) {
                    l.townName = town.name();
                    changed = true;
                }
            }
        }
        if (changed) {
            data.setDirty();
            OctoNetwork.syncAll(server);
        }
    }

    private static void tell(MinecraftServer server, Nation n, Component msg) {
        for (ServerPlayer p : server.getPlayerList().getPlayers())
            if (n.members.contains(p.getUUID())) p.sendSystemMessage(msg);
    }
}
