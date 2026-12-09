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
    private static final java.util.Set<String> turreted = new java.util.HashSet<>(), aircraft = new java.util.HashSet<>();
    /** a turreted model's turret pivot (x, z) and muzzle (x along the gun at rest, y) */
    private static final Map<String, float[]> guns = new HashMap<>();
    /** the model's kind from the index ("tank", "apc", "jeep", "gun", ...) and which run on tracks */
    private static final Map<String, String> kinds = new HashMap<>();
    private static final java.util.Set<String> tracks = new java.util.HashSet<>();
    private static final java.util.Set<String> covered = new java.util.HashSet<>(), beach = new java.util.HashSet<>();
    private static final Map<String, Float> scales = new HashMap<>();
    /** ships are drawn and sized at this fraction of their real size (full size dwarfed everything else) */
    public static final float SHIP_SCALE = 0.5f;
    /** a ship's walkable deck: per station from stern to bow, {deck height, half beam} (game metres) */
    private static final Map<String, float[][]> decks = new HashMap<>();
    private static final Size DEFAULT = new Size(6, 2.2f, 2.5f, new float[][] {{0, 1.2f, -0.4f}}, null);

    public static synchronized Size get(String model) {
        if (sizes == null) load();
        return sizes.getOrDefault(model, DEFAULT);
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
                if (m.has("aircraft")) aircraft.add(e.getKey());
                if (m.has("kind")) kinds.put(e.getKey(), m.get("kind").getAsString());
                if (m.has("tracks")) tracks.add(e.getKey());
                if (m.has("covered")) covered.add(e.getKey());
                // aircraft: the hitbox is the fuselage, not the wingspan
                if (m.has("aircraft")) {
                    sizes.put(e.getKey(), new Size(m.get("length").getAsFloat(), 2.4f, Math.min(h, 4.5f), seats, ch));
                    continue;
                }
                sizes.put(e.getKey(), new Size(m.get("length").getAsFloat() * k, m.get("width").getAsFloat() * k, h, seats, ch));
            }
        } catch (Exception e) {
            Octocraft.LOGGER.error("Vehicle sizes unreadable", e);
        }
    }

    /** the scale the model is drawn and sized at (ships half size, landing craft full size) */
    public static synchronized float scale(String model) {
        if (sizes == null) load();
        return scales.getOrDefault(model, model.startsWith("ship_") ? SHIP_SCALE : 1f);
    }

    /** a landing craft: runs up the beach and drops her ramp */
    public static synchronized boolean beach(String model) {
        if (sizes == null) load();
        return beach.contains(model);
    }

    /** a lorry with a canvas tilt over its bed: the men riding on the benches can't be seen */
    public static synchronized boolean covered(String model) {
        if (sizes == null) load();
        return covered.contains(model);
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

    /**
     * the type a model is, from its name: tank, ltank (light), htank (heavy), td (tank destroyer), spaa, apc, jeep,
     * moto, truck, atgun, aagun, fgun, mg, mortar, the aircraft types, loco, ship ...
     */
    public static String type(String model) {
        int i = model.indexOf('_');
        return i < 0 ? model : model.substring(0, i);
    }

    /** the model's kind from the index: "tank" for everything on full tracks with armour, "apc", "jeep", "gun" ... */
    public static synchronized String kind(String model) {
        if (sizes == null) load();
        String k = kinds.get(model);
        if (k != null) return k;
        return switch (type(model)) {
            case "ltank", "htank", "td", "tank" -> "tank";
            case "moto" -> "jeep";
            case "atgun", "aagun", "haa", "fgun", "mg", "mortar" -> "gun";
            default -> type(model);
        };
    }

    /** armour on full tracks: tanks of every weight, tank destroyers, tracked SPAA (powered turrets, neutral steer) */
    public static boolean armoured(String model) { return kind(model).equals("tank"); }

    /** runs on tracks (tanks and half-tracks / carriers): a hit low on the side can break a track */
    public static synchronized boolean tracked(String model) {
        if (sizes == null) load();
        return tracks.contains(model) || armoured(model);
    }

    /** an aircraft type ("fighter", "cas", "bomber", "recon", "transport"): kept at airfields */
    public static boolean aircraftType(String type) {
        return switch (type) { case "fighter", "cas", "bomber", "recon", "transport" -> true; default -> false; };
    }

    /** a towed gun, machine gun or mortar: crewed where it stands, manhandled at a walk, no engine */
    public static boolean emplaced(String model) { return kind(model).equals("gun"); }

    public static synchronized boolean aircraft(String model) {
        if (sizes == null) load();
        return aircraft.contains(model);
    }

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
        if (model.startsWith("truck_")) return 60;
        switch (model) {                                       // warships
            case "ship_submarine": return 900;
            case "ship_destroyer": return 1800;
            case "ship_landing": return 1600;
            case "ship_cruiser": return 4500;
            case "ship_carrier": return 7000;
            case "ship_battleship": return 12000;
            default: break;
        }
        if (model.startsWith("ship_")) return 1500;
        if (model.startsWith("horse_wagon")) return 30;
        if (model.startsWith("tank_")) return 900;
        if (model.startsWith("ltank_")) return 500;
        if (model.startsWith("htank_")) return 1500;
        if (model.startsWith("td_")) return 800;
        if (model.startsWith("spaa_")) return armoured(model) ? 600 : tracked(model) ? 250 : 120;
        if (model.startsWith("apc_")) return 300;
        if (model.startsWith("jeep_")) return 45;
        if (model.startsWith("moto_")) return 25;
        if (model.startsWith("mg_") || model.startsWith("mortar_")) return 40;
        if (model.startsWith("atgun_") || model.startsWith("aagun_") || model.startsWith("haa_") || model.startsWith("fgun_")) return 150;
        if (model.startsWith("bomber_")) return 320;
        if (model.startsWith("cas_")) return 180;
        if (model.startsWith("fighter_")) return 110;
        if (model.startsWith("recon_")) return 60;
        if (model.startsWith("transport_")) return 260;
        return 120;                                            // goods wagons, coaches, brake van
    }

    private VehicleSizes() {}
}
