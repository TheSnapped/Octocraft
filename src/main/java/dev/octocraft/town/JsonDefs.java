package dev.octocraft.town;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import com.mojang.serialization.Codec;
import com.mojang.serialization.JsonOps;
import dev.octocraft.Octocraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimpleJsonResourceReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.TreeMap;

/**
 * A folder of small JSON definitions ({@code data/<ns>/<dir>/<id>.json}), keyed by file name without the
 * namespace (so "wood" means data/any/building_supply/wood.json). Server copy loaded on /reload, client
 * copy filled from the server.
 */
public final class JsonDefs<T> extends SimpleJsonResourceReloadListener {
    private static final Gson GSON = new Gson();
    public final String dir;
    private final Codec<T> codec;
    private Map<String, T> server = Map.of(), client = Map.of();

    public JsonDefs(String dir, Codec<T> codec) {
        super(GSON, dir);
        this.dir = dir;
        this.codec = codec;
    }

    public Map<String, T> server() { return server; }

    public Map<String, T> client() { return client; }

    public Map<String, T> side(boolean clientSide) { return clientSide ? client : server; }

    @Override
    protected void apply(Map<ResourceLocation, JsonElement> jsons, ResourceManager rm, ProfilerFiller profiler) {
        Map<String, T> out = new TreeMap<>();
        for (var e : jsons.entrySet()) {
            var r = codec.parse(JsonOps.INSTANCE, e.getValue());
            if (r.error().isPresent()) Octocraft.LOGGER.error("{} {}: {}", dir, e.getKey(), r.error().get().message());
            else out.put(e.getKey().getPath(), r.getOrThrow());
        }
        server = Collections.unmodifiableMap(out);
        Octocraft.LOGGER.info("Loaded {} {}: {}", out.size(), dir, out.keySet());
    }

    public Map<String, String> toSync() {
        Map<String, String> m = new LinkedHashMap<>();
        server.forEach((k, v) -> m.put(k, codec.encodeStart(JsonOps.INSTANCE, v).getOrThrow().toString()));
        return m;
    }

    public void acceptOnClient(Map<String, String> m) {
        Map<String, T> out = new TreeMap<>();
        m.forEach((k, json) -> codec.parse(JsonOps.INSTANCE, JsonParser.parseString(json)).result().ifPresent(v -> out.put(k, v)));
        client = Collections.unmodifiableMap(out);
    }
}
