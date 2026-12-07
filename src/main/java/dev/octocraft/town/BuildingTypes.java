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

    /** A building definition with its loaded templates: per style ("" = the default structure) a list of
     *  design variants. */
    public record Entry(ResourceLocation id, BuildingType type, Map<String, List<BuildingTemplate>> variants) {
        /** The first design per style. */
        public Map<String, BuildingTemplate> templates() {
            Map<String, BuildingTemplate> out = new LinkedHashMap<>();
            variants.forEach((k, v) -> out.put(k, v.getFirst()));
            return out;
        }

        /** The designs for a town style, falling back to the default, then to any. */
        public List<BuildingTemplate> designs(String style) {
            List<BuildingTemplate> t = variants.get(style);
            if (t == null) t = variants.get("");
            if (t == null) t = variants.values().iterator().next();
            return t;
        }

        public BuildingTemplate template(String style) { return template(style, 0); }

        public BuildingTemplate template(String style, int variant) {
            List<BuildingTemplate> l = designs(style);
            return l.get(Math.floorMod(variant, l.size()));
        }

        public int variantCount(String style) { return designs(style).size(); }

        public boolean hasStyle(String style) { return variants.containsKey(style); }
    }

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
                Map<String, List<BuildingTemplate>> tpls = new LinkedHashMap<>();
                type.structure().ifPresent(s -> put(tpls, "", rm, id, s));
                type.structures().forEach((style, list) -> list.forEach(s -> put(tpls, style, rm, id, s)));
                if (tpls.isEmpty()) {
                    Octocraft.LOGGER.error("Building {}: no structure could be loaded", id);
                    continue;
                }
                out.put(id, new Entry(id, type, tpls));
            }
            server = Collections.unmodifiableMap(out);
            Octocraft.LOGGER.info("Loaded {} town buildings: {}", out.size(), out.keySet());
        }
    }

    private static void put(Map<String, List<BuildingTemplate>> tpls, String style, ResourceManager rm, ResourceLocation id, ResourceLocation structure) {
        BuildingTemplate t = loadTemplate(rm, structure);
        if (t == null) Octocraft.LOGGER.error("Building {}: structure {} not found", id, structure);
        else tpls.computeIfAbsent(style, k -> new ArrayList<>()).add(t);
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

    /** Wire form of one template; style is "style#variant". */
    public record SyncedTemplate(String style, int sx, int sy, int sz, int[] states) {
        public static final StreamCodec<ByteBuf, SyncedTemplate> STREAM_CODEC = StreamCodec.of(
                (buf, s) -> {
                    ByteBufCodecs.STRING_UTF8.encode(buf, s.style);
                    buf.writeShort(s.sx).writeShort(s.sy).writeShort(s.sz);
                    for (int v : s.states) ByteBufCodecs.VAR_INT.encode(buf, v);
                },
                buf -> {
                    String style = ByteBufCodecs.STRING_UTF8.decode(buf);
                    int sx = buf.readShort(), sy = buf.readShort(), sz = buf.readShort();
                    int[] st = new int[sx * sy * sz];
                    for (int i = 0; i < st.length; i++) st[i] = ByteBufCodecs.VAR_INT.decode(buf);
                    return new SyncedTemplate(style, sx, sy, sz, st);
                });
    }

    /** Wire form of one building: its JSON and its templates as block state ids in build order. */
    public record Synced(ResourceLocation id, String json, List<SyncedTemplate> templates) {
        public static final StreamCodec<ByteBuf, Synced> STREAM_CODEC = StreamCodec.composite(
                ResourceLocation.STREAM_CODEC, Synced::id,
                ByteBufCodecs.STRING_UTF8, Synced::json,
                SyncedTemplate.STREAM_CODEC.apply(ByteBufCodecs.list()), Synced::templates,
                Synced::new);
    }

    public static List<Synced> toSync() {
        List<Synced> out = new ArrayList<>();
        for (Entry e : server.values()) {
            String json = BuildingType.CODEC.encodeStart(JsonOps.INSTANCE, e.type()).getOrThrow().toString();
            List<SyncedTemplate> tpls = new ArrayList<>();
            e.variants().forEach((style, list) -> {
                for (int v = 0; v < list.size(); v++) {
                    BuildingTemplate t = list.get(v);
                    int[] st = new int[t.states.length];
                    for (int i = 0; i < st.length; i++) st[i] = Block.getId(t.states[i]);
                    tpls.add(new SyncedTemplate(style + "#" + v, t.sizeX, t.sizeY, t.sizeZ, st));
                }
            });
            out.add(new Synced(e.id(), json, tpls));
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
            Map<String, List<BuildingTemplate>> tpls = new LinkedHashMap<>();
            for (SyncedTemplate t : s.templates()) {
                BlockState[] states = new BlockState[t.states().length];
                for (int i = 0; i < states.length; i++) states[i] = Block.stateById(t.states()[i]);
                String style = t.style().contains("#") ? t.style().substring(0, t.style().lastIndexOf('#')) : t.style();
                tpls.computeIfAbsent(style, k -> new ArrayList<>()).add(new BuildingTemplate(t.sx(), t.sy(), t.sz(), states));
            }
            if (!tpls.isEmpty()) out.put(s.id(), new Entry(s.id(), parsed.getOrThrow(), tpls));
        }
        client = Collections.unmodifiableMap(out);
    }

    public static Map<ResourceLocation, Entry> side(boolean clientSide) { return clientSide ? client : server; }

    private BuildingTypes() {}
}
