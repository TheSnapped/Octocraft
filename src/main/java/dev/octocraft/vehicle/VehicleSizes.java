package dev.octocraft.vehicle;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.octocraft.Octocraft;
import net.neoforged.fml.ModList;

import java.nio.file.Files;
import java.util.HashMap;
import java.util.Map;

/**
 * Vehicle model sizes and seats from assets/octocraft/train_models/index.json (written with the models by
 * tools/trains.py and tools/road_vehicles.py). Read from the mod file, so the server has them too.
 */
public final class VehicleSizes {
    /** length/width/height in metres; seats: where crew sit (x, y, z in model space); chimney (x, y) or null */
    public record Size(float length, float width, float height, float[][] seats, float[] chimney) {}

    private static Map<String, Size> sizes;
    private static final java.util.Set<String> turreted = new java.util.HashSet<>();
    /** a turreted model's turret pivot (x, z) and muzzle (x along the gun at rest, y) */
    private static final Map<String, float[]> guns = new HashMap<>();
    /** the model's kind from the index ("gun", "ship") */
    private static final Map<String, String> kinds = new HashMap<>();
    private static final java.util.Set<String> beach = new java.util.HashSet<>();
    private static final Map<String, Float> scales = new HashMap<>();
    /** ships are drawn and sized at this fraction of their real size (full size dwarfed everything else) */
    public static final float SHIP_SCALE = 0.5f;
    /** a ship's walkable deck: per station from stern to bow, {deck height, half beam} (game metres) */
    private static final Map<String, float[][]> decks = new HashMap<>();
    /**
     * seats the models' index has no place for, after the crew's (unscaled model metres, x forward, y up, z right): a
     * place on the box beside a wagon's driver, and the guard's van at the back of a goods train, for players riding along
     */
    private static final Map<String, float[][]> PASSENGER_SEATS = Map.of(
            "horse_wagon", new float[][] {{-0.305f, 1.55f, 0.35f}},
            "horse_wagon_loaded", new float[][] {{-0.305f, 1.55f, 0.35f}},
            // the horse flatboat: ten horsemen in two files, standing on her deck by their mounts
            "ship_flatboat", new float[][] {{5.5f, 0.44f, -1.3f}, {5.5f, 0.44f, 1.3f}, {3.1f, 0.44f, -1.3f}, {3.1f, 0.44f, 1.3f}, {0.7f, 0.44f, -1.3f},
                    {0.7f, 0.44f, 1.3f}, {-1.7f, 0.44f, -1.3f}, {-1.7f, 0.44f, 1.3f}, {-4.1f, 0.44f, -1.3f}, {-4.1f, 0.44f, 1.3f}},
            "brake_van", new float[][] {{-3.2f, 1.35f, -0.5f}, {-3.2f, 1.35f, 0.5f}});
    private static final Size DEFAULT =new Size(6, 2.2f, 2.5f, new float[][] {{0, 1.2f, -0.4f}}, null);

    public static synchronized Size get(String model) {
        if (sizes == null) load();
        return sizes.getOrDefault(model, DEFAULT);
    }

    private static Map<String, float[][]> places;

    /** every place aboard: the {@link Size#seats} first, then those of passengers (a ship's deck, a train's cars: tools/passenger_places.py) */
    public static synchronized float[][] places(String model) {
        if (places == null) {
            places = new HashMap<>();
            try {
                var file = ModList.get().getModFileById(Octocraft.MOD_ID).getFile();
                JsonObject o = JsonParser.parseString(Files.readString(file.findResource("assets", Octocraft.MOD_ID, "train_models", "places.json"))).getAsJsonObject();
                for (var e : o.entrySet()) {
                    var a = e.getValue().getAsJsonArray();
                    float[][] seats = get(e.getKey()).seats(), all = java.util.Arrays.copyOf(seats, seats.length + a.size());
                    for (int i = 0; i < a.size(); i++) all[seats.length + i] = vec(a.get(i).getAsJsonArray());
                    places.put(e.getKey(), all);
                }
            } catch (Exception e) {
                Octocraft.LOGGER.error("Passengers' places unreadable", e);
            }
        }
        float[][] p = places.get(model);
        if (p == null && model.endsWith("_loaded")) p = places.get(model.substring(0, model.length() - 7));
        return p == null ? get(model).seats() : p;
    }

    public static synchronized boolean has(String model) {
        if (sizes == null) load();
        return sizes.containsKey(model);
    }

    private static void load() {
        sizes = new HashMap<>();
        try {
            var file = ModList.get().getModFileById(Octocraft.MOD_ID).getFile();
            JsonObject o = JsonParser.parseString(Files.readString(file.findResource("assets", Octocraft.MOD_ID, "train_models", "index.json"))).getAsJsonObject();
            for (var e : o.entrySet()) {
                JsonObject m = e.getValue().getAsJsonObject();
                float k = m.has("scale") ? m.get("scale").getAsFloat() : e.getKey().startsWith("ship_") ? SHIP_SCALE : 1f;
                scales.put(e.getKey(), k);
                if (m.has("beach")) beach.add(e.getKey());
                float[][] seats;
                if (m.has("crew")) {
                    var a = m.getAsJsonArray("crew");
                    seats = new float[a.size()][];
                    for (int i = 0; i < a.size(); i++) seats[i] = scale(vec(a.get(i).getAsJsonArray()), k);
                } else if (m.has("seat")) {
                    seats = new float[][] {scale(vec(m.getAsJsonArray("seat")), k)};
                } else {
                    seats = new float[0][];
                }
                float[][] extra = PASSENGER_SEATS.get(e.getKey());
                if (extra != null) {                                   // places for players riding along with a convoy
                    float[][] all = java.util.Arrays.copyOf(seats, seats.length + extra.length);
                    System.arraycopy(extra, 0, all, seats.length, extra.length);
                    seats = all;
                }
                float[] ch = m.has("chimney") ? scale(vec(m.getAsJsonArray("chimney")), k) : null;
                // ships: hitboxes only up to the decks and houses ("hit"), not the masts
                float h = (m.has("hit") ? m.get("hit").getAsFloat() : m.get("height").getAsFloat()) * k;
                if (m.has("deck")) {
                    var a = m.getAsJsonArray("deck");
                    float[][] d = new float[a.size()][];
                    for (int i = 0; i < d.length; i++) d[i] = scale(vec(a.get(i).getAsJsonArray()), k);
                    decks.put(e.getKey(), d);
                }
                if (m.has("turret")) {
                    turreted.add(e.getKey());
                    float[] t = vec(m.getAsJsonArray("turret"));
                    float[] mz = m.has("muzzle") ? vec(m.getAsJsonArray("muzzle")) : new float[] {t[0] + 2, 1.8f};
                    guns.put(e.getKey(), new float[] {t[0], t[1], mz[0], mz[1]});
                }
                if (m.has("kind") && m.get("kind").getAsString().equals("plane")) {     // the hitbox is the body, not the wings
                    kinds.put(e.getKey(), "plane");
                    sizes.put(e.getKey(), new Size(m.get("length").getAsFloat(), 2.4f, Math.min(h, 3.2f), seats, ch));
                    continue;
                }
                if (m.has("kind")) kinds.put(e.getKey(), m.get("kind").getAsString());
                sizes.put(e.getKey(), new Size(m.get("length").getAsFloat() * k, m.get("width").getAsFloat() * k, h, seats, ch));
            }
        } catch (Exception e) {
            Octocraft.LOGGER.error("Vehicle sizes unreadable", e);
        }
    }

    /** the scale the model is drawn and sized at (ships half size, boats full size) */
    public static synchronized float scale(String model) {
        if (sizes == null) load();
        return scales.getOrDefault(model, model.startsWith("ship_") ? SHIP_SCALE : 1f);
    }

    /** a ship's boat (longboat, flatboat): runs up the beach and drops her ramp */
    public static synchronized boolean beach(String model) {
        if (sizes == null) load();
        return beach.contains(model);
    }

    /** a model with a turret that the driver aims by looking round */
    public static synchronized boolean turreted(String model) {
        if (sizes == null) load();
        return turreted.contains(model);
    }

    /** turret pivot x, z and muzzle x, y in model space, or null */
    public static synchronized float[] gun(String model) {
        if (sizes == null) load();
        return guns.get(model);
    }

    /** the type a model is, from its name: fgun, horse, loco, wagon, ship ... */
    public static String type(String model) {
        int i = model.indexOf('_');
        return i < 0 ? model : model.substring(0, i);
    }

    /** the model's kind from the index: "gun" for a field piece, "ship" ... */
    public static synchronized String kind(String model) {
        if (sizes == null) load();
        String k = kinds.get(model);
        if (k != null) return k;
        return switch (type(model)) {
            case "fgun", "qfgun", "hhow", "siege", "lrgun", "aagun", "mg", "mortar" -> "gun";
            default -> type(model);
        };
    }

    /** a gun on wheels that fires shells: field gun, quick-firing gun, heavy howitzer */
    public static boolean piece(String model) { return switch (type(model)) { case "fgun", "qfgun", "hhow", "siege", "lrgun" -> true; default -> false; }; }

    /** an armoured car or a tank */
    public static boolean armoured(String model) { return model.startsWith("armcar_") || tracked(model); }

    /** a tank: on tracks, over trenches and wire */
    public static boolean tracked(String model) { return model.startsWith("tank_") || model.startsWith("ltank_"); }

    /** a gun that points at the sky (war.DivisionVehicles) */
    public static boolean antiAircraft(String model) { return model.startsWith("aagun_"); }

    /** an aeroplane (war.air) */
    public static boolean plane(String model) { return kind(model).equals("plane"); }

    /** a machine gun on its mount */
    public static boolean machineGun(String model) { return model.startsWith("mg_"); }

    /** a field gun: crewed where it stands, limbered up to move */
    public static boolean emplaced(String model) { return kind(model).equals("gun"); }

    /** a ship's deck stations, or null */
    public static synchronized float[][] deck(String model) {
        if (sizes == null) load();
        return decks.get(model);
    }

    private static float[] scale(float[] v, float k) {
        if (k != 1f) for (int i = 0; i < v.length; i++) v[i] *= k;
        return v;
    }

    private static float[] vec(com.google.gson.JsonArray a) {
        float[] v = new float[a.size()];
        for (int i = 0; i < v.length; i++) v[i] = a.get(i).getAsFloat();
        return v;
    }

    /** how much damage a vehicle takes before it is wrecked */
    public static float health(String model) {
        if (model.startsWith("loco_")) return model.endsWith("_tender") ? 150 : 300;
        switch (model) {                                       // warships
            case "ship_clipper", "ship_steam_clipper": return 1600;
            case "ship_man_of_war": return 4500;
            case "ship_ironclad": return 10000;
            case "ship_frigate": return 2800;
            case "ship_monitor": return 6000;
            case "ship_steam_corvette": return 3200;
            case "ship_steel_steamer": return 4000;
            case "ship_troopship": return 6500;
            case "ship_torpedo_cruiser": return 3800;
            case "ship_destroyer": return 2800;
            case "ship_submarine": return 1400;
            case "ship_battleship": return 15000;
            case "ship_dreadnought": return 21000;
            case "ship_longboat": return 120;
            case "ship_flatboat": return 300;
            default: break;
        }
        if (model.startsWith("ship_")) return 1500;
        if (model.startsWith("horse_wagon")) return 30;
        if (model.startsWith("lorry_")) return 60;
        if (model.startsWith("fighter_") || model.startsWith("recon_")) return 45;      // wood, wire and linen
        if (model.startsWith("armcar_")) return 160;
        if (model.startsWith("ltank_")) return 320;
        if (model.startsWith("tank_")) return 640;
        if (model.startsWith("mortar_")) return 40;
        if (model.startsWith("fturret_")) return 2400;                                  // steel half a foot thick
        if (model.startsWith("balloon_")) return 40;
        if (machineGun(model)) return 40;
        if (piece(model)) return model.startsWith("siege_") || model.startsWith("lrgun_") ? 320 : model.startsWith("hhow_") ? 220 : 150;
        return 120;                                            // goods wagons, coaches, brake van
    }

    private VehicleSizes() {}
}
