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
                float[][] seats;
                if (m.has("crew")) {
                    var a = m.getAsJsonArray("crew");
                    seats = new float[a.size()][];
                    for (int i = 0; i < a.size(); i++) seats[i] = vec(a.get(i).getAsJsonArray());
                } else if (m.has("seat")) {
                    seats = new float[][] {vec(m.getAsJsonArray("seat"))};
                } else {
                    seats = new float[0][];
                }
                float[] ch = m.has("chimney") ? vec(m.getAsJsonArray("chimney")) : null;
                // ships: hitboxes only up to the decks and houses ("hit"), not the masts
                float h = m.has("hit") ? m.get("hit").getAsFloat() : m.get("height").getAsFloat();
                sizes.put(e.getKey(), new Size(m.get("length").getAsFloat(), m.get("width").getAsFloat(), h, seats, ch));
            }
        } catch (Exception e) {
            Octocraft.LOGGER.error("Vehicle sizes unreadable", e);
        }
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
        if (model.startsWith("ship_")) return 1500;
        if (model.startsWith("horse_wagon")) return 30;
        return 120;                                            // goods wagons, coaches, brake van
    }

    private VehicleSizes() {}
}
