package dev.octocraft.town;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import dev.octocraft.Octocraft;
import io.netty.buffer.ByteBuf;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimpleJsonResourceReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Loads building definitions from {@code data/<ns>/town_building/*.json} plus their structure files, on
 * every data reload (/reload works). The same class holds the client's copy, filled from the server.
 */
public final class BuildingTypes {
    public static final ResourceLocation TOWN_HALL = Octocraft.id("town_hall");

    /** A building definition together with its loaded template. */
    public record Entry(ResourceLocation id, BuildingType type, BuildingTemplate template) {}

    private static final Gson GSON = new GsonBuilder().create();
    private static Map<ResourceLocation, Entry> server = Map.of();
    private static Map<ResourceLocation, Entry> client = Map.of();

    public static Map<ResourceLocation, Entry> server() { return server; }
    public static Map<ResourceLocation, Entry> client() { return client; }

    public static Optional<Entry> get(ResourceLocation id) { return Optional.ofNullable(server.get(id)); }

    public static final class Loader extends SimpleJsonResourceReloadListener {
        public Loader() {
            super(GSON, "town_building");
        }

        @Override
        protected void apply(Map<ResourceLocation, JsonElement> jsons, ResourceManager rm, ProfilerFiller profiler) {
            Map<ResourceLocation, Entry> out = new LinkedHashMap<>();
            for (var e : jsons.entrySet()) {
                ResourceLocation id = e.getKey();
                var parsed = BuildingType.CODEC.parse(JsonOps.INSTANCE, e.getValue());
                if (parsed.error().isPresent()) {
                    Octocraft.LOGGER.error("Building {}: {}", id, parsed.error().get().message());
                    continue;
                }
                BuildingType type = parsed.getOrThrow();
                BuildingTemplate tpl = loadTemplate(rm, type.structure());
                if (tpl == null) {
                    Octocraft.LOGGER.error("Building {}: structure {} not found", id, type.structure());
                    continue;
                }
                out.put(id, new Entry(id, type, tpl));
            }
            server = Collections.unmodifiableMap(out);
            Octocraft.LOGGER.info("Loaded {} town buildings: {}", out.size(), out.keySet());
        }
    }

    private static BuildingTemplate loadTemplate(ResourceManager rm, ResourceLocation structure) {
        ResourceLocation file = ResourceLocation.fromNamespaceAndPath(structure.getNamespace(), "structure/" + structure.getPath() + ".nbt");
        Optional<Resource> res = rm.getResource(file);
        if (res.isEmpty()) return null;
        try (InputStream in = res.get().open()) {
            CompoundTag root = NbtIo.readCompressed(in, NbtAccounter.unlimitedHeap());
            return BuildingTemplate.fromNbt(root);
        } catch (Exception ex) {
            Octocraft.LOGGER.error("Could not read structure {}", file, ex);
            return null;
        }
    }

    // ---- client sync ----

    /** Wire form of one building: its JSON and its blocks as state ids in build order. */
    public record Synced(ResourceLocation id, String json, int sx, int sy, int sz, int[] states) {
        public static final StreamCodec<ByteBuf, Synced> STREAM_CODEC = StreamCodec.of(
                (buf, s) -> {
                    ResourceLocation.STREAM_CODEC.encode(buf, s.id);
                    ByteBufCodecs.STRING_UTF8.encode(buf, s.json);
                    buf.writeShort(s.sx).writeShort(s.sy).writeShort(s.sz);
                    for (int v : s.states) ByteBufCodecs.VAR_INT.encode(buf, v);
                },
                buf -> {
                    ResourceLocation id = ResourceLocation.STREAM_CODEC.decode(buf);
                    String json = ByteBufCodecs.STRING_UTF8.decode(buf);
                    int sx = buf.readShort(), sy = buf.readShort(), sz = buf.readShort();
                    int[] st = new int[sx * sy * sz];
                    for (int i = 0; i < st.length; i++) st[i] = ByteBufCodecs.VAR_INT.decode(buf);
                    return new Synced(id, json, sx, sy, sz, st);
                });
    }

    public static List<Synced> toSync() {
        List<Synced> out = new ArrayList<>();
        for (Entry e : server.values()) {
            String json = BuildingType.CODEC.encodeStart(JsonOps.INSTANCE, e.type()).getOrThrow().toString();
            int[] st = new int[e.template().states.length];
            for (int i = 0; i < st.length; i++) st[i] = Block.getId(e.template().states[i]);
            out.add(new Synced(e.id(), json, e.template().sizeX, e.template().sizeY, e.template().sizeZ, st));
        }
        return out;
    }

    public static void acceptOnClient(List<Synced> list) {
        Map<ResourceLocation, Entry> out = new LinkedHashMap<>();
        for (Synced s : list) {
            var parsed = BuildingType.CODEC.parse(JsonOps.INSTANCE, JsonParser.parseString(s.json()));
            if (parsed.error().isPresent()) {
                Octocraft.LOGGER.error("Synced building {}: {}", s.id(), parsed.error().get().message());
                continue;
            }
            BlockState[] states = new BlockState[s.states().length];
            for (int i = 0; i < states.length; i++) states[i] = Block.stateById(s.states()[i]);
            out.put(s.id(), new Entry(s.id(), parsed.getOrThrow(), new BuildingTemplate(s.sx(), s.sy(), s.sz(), states)));
        }
        client = Collections.unmodifiableMap(out);
    }

    private BuildingTypes() {}
}
