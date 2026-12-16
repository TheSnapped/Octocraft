package dev.octocraft.vehicle;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.octocraft.Octocraft;
import dev.octocraft.registry.ModEntities;
import dev.octocraft.registry.ModItems;
import dev.octocraft.town.BuildingTemplate;
import dev.octocraft.town.BuildingTypes;
import dev.octocraft.town.PlacedBuilding;
import dev.octocraft.town.TownData;
import dev.octocraft.town.TownState;
import dev.octocraft.war.GunItem;
import dev.octocraft.war.SoldierEntity;
import dev.octocraft.world.Freight;
import dev.octocraft.world.Nation;
import dev.octocraft.world.OctoWorld;
import dev.octocraft.world.OctoWorldData;
import dev.octocraft.world.Relation;
import dev.octocraft.world.TownRecord;
import dev.octocraft.world.WorldSnapshot;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * City defences (the "defence" buildings): every finished work is held by its own garrison, townsmen the player
 * assigns to it like any other job ({@code town.Labour}). Where a player is near enough to see, the men stand at
 * their posts as real soldiers and fire on the enemy; a work's gun is a real field piece its crew lays and fires at
 * enemy vehicles in its arc. A man killed is a townsman lost (the population falls) and his post is filled again
 * from the town after a while. Guns are kept supplied from the town's stockpile.
 * <p>
 * Posts and guns come from data/octocraft/garrison.json, written with the structures by tools/bld_defence.py.
 */
public final class Garrisons {
    private Garrisons() {}

    public record Post(double x, int y, double z, float face, String arm) {}

    public record GunSpot(String model, double x, int y, double z, float face, int min) {}

    public record Def(int crew, String kind, List<Post> posts, GunSpot gun, List<GunSpot> guns) {}

    private static GunSpot spot(JsonObject j) {
        return new GunSpot(j.get("model").getAsString(), j.get("x").getAsDouble(), j.get("y").getAsInt(), j.get("z").getAsDouble(),
                j.get("face").getAsFloat(), j.get("min").getAsInt());
    }

    /** a player within this many blocks: the garrison stands to in person */
    public static double NEAR = 160;
    /** a fallen man's post is filled again from the town after this long (ticks) */
    public static long REPLACE_TICKS = 1200;

    private static Map<String, Def> defs;

    public static Map<String, Def> defs() {
        if (defs != null) return defs;
        Map<String, Def> m = new HashMap<>();
        try (var in = Garrisons.class.getResourceAsStream("/data/octocraft/garrison.json")) {
            JsonObject o = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
            for (var e : o.entrySet()) {
                JsonObject d = e.getValue().getAsJsonObject();
                List<Post> posts = new ArrayList<>();
                for (JsonElement p : d.getAsJsonArray("posts")) {
                    JsonArray a = p.getAsJsonArray();
                    posts.add(new Post(a.get(0).getAsDouble(), a.get(1).getAsInt(), a.get(2).getAsDouble(), a.get(3).getAsFloat(), a.get(4).getAsString()));
                }
                List<GunSpot> gs = new ArrayList<>();                      // most works have one gun, a ring fort two cupolas
                if (d.has("gun") && d.get("gun").isJsonObject()) gs.add(spot(d.getAsJsonObject("gun")));
                if (d.has("guns")) for (JsonElement q : d.getAsJsonArray("guns")) gs.add(spot(q.getAsJsonObject()));
                GunSpot g = gs.isEmpty() ? null : gs.getFirst();
                m.put(e.getKey(), new Def(d.get("crew").getAsInt(), d.get("kind").getAsString(), posts, g, gs));
            }
        } catch (Exception ex) {
            Octocraft.LOGGER.error("Could not read garrison.json", ex);
        }
        return defs = m;
    }

    public static Def def(ResourceLocation type) { return defs().get(type.getPath()); }

    /** the garrison a defence work needs (0: not a defence, or an unmanned obstacle) */
    public static int crew(ResourceLocation type) {
        Def d = def(type);
        return d == null ? 0 : d.crew();
    }

    // ---------------------------------------------------------------- template to world

    /** a point of the template (block-centre coordinates) where the building stands */
    public static Vec3 world(BuildingTemplate t, PlacedBuilding b, double x, double y, double z) {
        double sx = t.sizeX, sz = t.sizeZ, wx, wz;
        switch (b.rotation) {
            case CLOCKWISE_90 -> { wx = sz - z; wz = x; }
            case CLOCKWISE_180 -> { wx = sx - x; wz = sz - z; }
            case COUNTERCLOCKWISE_90 -> { wx = z; wz = sx - x; }
            default -> { wx = x; wz = z; }
        }
        return new Vec3(b.origin.getX() + wx, b.origin.getY() + y, b.origin.getZ() + wz);
    }

    public static float face(PlacedBuilding b, float f) {
        return f + switch (b.rotation) {
            case CLOCKWISE_90 -> 90;
            case CLOCKWISE_180 -> 180;
            case COUNTERCLOCKWISE_90 -> -90;
            default -> 0;
        };
    }

    // ---------------------------------------------------------------- the garrison

    private static final Map<String, UUID> MEN = new HashMap<>();
    private static final Map<String, Long> REPLACE = new HashMap<>();

    /** a gun of the town's works and its crew, worked every tick */
    private static final class Crew {
        final VehicleEntity v;
        final Def def;
        final UUID nation;
        final double manning;
        Entity target;

        Crew(VehicleEntity v, Def def, UUID nation, double manning) {
            this.v = v; this.def = def; this.nation = nation; this.manning = manning;
        }
    }

    private static final Map<Integer, Crew> CREWS = new HashMap<>();

    public static void tick(MinecraftServer server) {
        ServerLevel level = server.overworld();
        long now = level.getGameTime();
        if (now % 20 == 7) muster(server, level, now);
        for (Iterator<Crew> it = CREWS.values().iterator(); it.hasNext(); ) {
            Crew c = it.next();
            if (c.v.isRemoved() || c.v.wrecked()) { it.remove(); continue; }
            if (c.v.getControllingPassenger() instanceof ServerPlayer) continue;    // a player has taken the gun over
            if (c.def.kind().equals("at")) antiTank(level, c, now);
            else if (c.def.kind().equals("cupola")) cupola(level, c, now);
        }
    }

    /** once a second: who is at his post, the guns and their crews */
    private static void muster(MinecraftServer server, ServerLevel level, long now) {
        WorldSnapshot w = OctoWorldData.get(server).state;
        Set<String> seen = new HashSet<>();
        CREWS.clear();
        for (TownRecord t : new ArrayList<>(OctoWorld.get(server).towns())) {
            if (t.nation() == null) continue;
            Nation n = w.nations.get(t.nation());
            String culture = n == null ? "german" : n.culture;
            TownState st = TownData.get(server).state(t.id());
            for (PlacedBuilding b : st.buildings) {
                Def d = b.complete ? def(b.type) : null;
                if (d == null || d.crew() == 0 || !level.isLoaded(b.origin)) continue;
                BuildingTypes.Entry e = BuildingTypes.get(b.type).orElse(null);
                if (e == null) continue;
                BuildingTemplate tp = b.template(e);
                boolean near = level.getNearestPlayer(b.origin.getX(), b.origin.getY(), b.origin.getZ(), NEAR, false) != null;
                int men = b.ruin >= 1 ? 0 : Math.min(b.staffed, d.posts().size());
                for (int i = 0; i < d.posts().size(); i++) {
                    String key = t.id() + ":" + b.id + ":" + i;
                    seen.add(key);
                    UUID id = MEN.get(key);
                    Entity ent = id == null ? null : level.getEntity(id);
                    if (ent != null && !ent.isAlive()) ent = null;
                    boolean want = near && i < men && now >= REPLACE.getOrDefault(key, 0L);
                    if (want && ent == null) {
                        SoldierEntity s = spawn(level, t, b, tp, d.posts().get(i), key, culture);
                        if (s != null) MEN.put(key, s.getUUID());
                    } else if (!want && ent != null) {
                        ent.discard();
                        MEN.remove(key);
                    }
                }
                for (int i = 0; i < d.guns().size(); i++) {
                    VehicleEntity g = gun(level, w, t, st, b, tp, d.guns().get(i), i, culture, now);
                    if (g != null && !g.wrecked() && b.ruin < 1 && b.staffed >= d.guns().get(i).min())
                        CREWS.put(g.getId(), new Crew(g, d, t.nation(), Math.min(1, b.staffed / (double) d.crew())));
                }
            }
        }
        for (Iterator<Map.Entry<String, UUID>> it = MEN.entrySet().iterator(); it.hasNext(); ) {   // works gone
            var m = it.next();
            if (seen.contains(m.getKey())) continue;
            Entity ent = level.getEntity(m.getValue());
            if (ent != null) ent.discard();
            it.remove();
        }
    }

    private static SoldierEntity spawn(ServerLevel level, TownRecord t, PlacedBuilding b, BuildingTemplate tp, Post p, String key, String culture) {
        SoldierEntity s = ModEntities.SOLDIER.get().create(level);
        if (s == null) return null;
        GunItem.Spec spec = switch (p.arm()) {
            case "musket" -> GunItem.Spec.MUSKET;
            default -> GunItem.Spec.RIFLE;
        };
        ItemStack gun = new ItemStack(switch (spec) {
            case MUSKET -> ModItems.MUSKET.get();
            default -> ModItems.RIFLE.get();
        });
        Vec3 at = world(tp, b, p.x(), p.y(), p.z());
        float face = face(b, p.face());
        s.garrison(t.nation(), key, at, face, culture, spec, gun);
        // the town's barracks drill its garrison: trained men (0.35) where there are barracks, militia (0.2) without
        TownState st = dev.octocraft.town.TownData.get(level.getServer()).state(t.id());
        s.garrisonXp = st != null && st.stats != null && st.stats.barracks > 0 ? 0.35 : 0.2;
        s.moveTo(at.x, at.y, at.z, face, 0);
        level.addFreshEntity(s);
        return s;
    }

    /** a garrison man fell: a townsman lost; his post stands empty until another comes up from the town */
    public static void fallen(ServerLevel level, String key) {
        MEN.remove(key);
        REPLACE.put(key, level.getGameTime() + REPLACE_TICKS);
        String[] k = key.split(":");
        try {
            TownState st = TownData.get(level.getServer()).state(UUID.fromString(k[0]));
            if (st.population > 0) st.population--;
            TownData.get(level.getServer()).setDirty();
        } catch (IllegalArgumentException ignored) {}
    }

    /** live garrison men (devtest) */
    public static int men() { return MEN.size(); }

    /** guns with a crew at them (devtest) */
    public static int crews() { return CREWS.size(); }

    // ---------------------------------------------------------------- the guns

    /** the piece a work mounts: the nation's own field gun */
    static String model(String kind, String culture) {
        if (kind.equals("cupola")) return "fturret_british";
        String m = "fgun_" + culture;
        return VehicleSizes.has(m) ? m : "fgun_british";
    }

    /** the stock item a work's piece is: a field gun */
    static String stockItem(String kind) { return "octocraft:field_gun"; }

    /** puts the piece a work mounts in its place out of the town's stock: a cupola comes with the fort, another is cast from its steel */
    private static boolean issued(TownState st, GunSpot g, boolean first) {
        if (!g.model().equals("cupola")) return st.take(TownState.item(stockItem(g.model())), 1) > 0;
        if (first) return true;
        if (st.stockpile.getOrDefault("octocraft:steel_ingot", 0) < 60) return false;
        st.take(TownState.item("octocraft:steel_ingot"), 60);
        return true;
    }

    /** a work pulled down: its gun goes back into the town's stock (a wreck is just cleared away) */
    public static void demolished(ServerLevel level, TownRecord t, TownState st, PlacedBuilding b) {
        Def d = def(b.type);
        if (d == null || d.gun() == null) return;
        for (int i = 0; i < d.guns().size(); i++) remove(level, st, b, d.guns().get(i), gunHome(t, b, i));
        dev.octocraft.logistics.LogisticsService.changed();
    }

    private static void remove(ServerLevel level, TownState st, PlacedBuilding b, GunSpot g, UUID home) {
        var w = dev.octocraft.world.OctoWorldData.get(level.getServer()).state;
        for (Freight f : new java.util.ArrayList<>(w.freight)) {
            if (!home.equals(f.from)) continue;
            boolean whole = true;
            for (VehicleEntity v : level.getEntitiesOfClass(VehicleEntity.class, new AABB(b.origin).inflate(48), x -> f.id.equals(x.freight))) {
                whole = !v.wrecked();
                v.discard();
            }
            w.freight.remove(f);
            if (whole && !g.model().equals("cupola")) st.stockpile.merge(stockItem(g.model()), 1, Integer::sum);
        }
    }

    private static UUID gunHome(TownRecord t, PlacedBuilding b, int gun) {
        return UUID.nameUUIDFromBytes(("garrison:" + t.id() + ":" + b.id + (gun == 0 ? "" : ":" + gun)).getBytes(StandardCharsets.UTF_8));
    }

    /** the work's gun: put in place the first time, found again after, kept supplied from the town */
    private static VehicleEntity gun(ServerLevel level, WorldSnapshot w, TownRecord t, TownState st, PlacedBuilding b,
                                     BuildingTemplate tp, GunSpot g, int index, String culture, long now) {
        UUID home = gunHome(t, b, index);
        boolean fresh = false;
        Freight f = null;
        for (Freight x : w.freight) if (home.equals(x.from)) { f = x; break; }
        Vec3 at = world(tp, b, g.x(), g.y(), g.z());
        float yaw = face(b, g.face());
        if (f != null) {                                   // a destroyed gun is cleared away and replaced from stock
            Freight ff0 = f;
            List<VehicleEntity> old = level.getEntitiesOfClass(VehicleEntity.class, new AABB(at, at).inflate(16), x -> ff0.id.equals(x.freight));
            if (!old.isEmpty() && old.get(0).wrecked() && now % 200 == 7 && issued(st, g, false)) {
                old.get(0).discard();
                w.freight.remove(f);
                f = null;
                fresh = true;
            }
        }
        if (f == null) {
            // the piece comes out of the town's stock (no gun in stock: the work stands empty until one is made)
            if (!fresh && !issued(st, g, true)) return null;
            String model = model(g.model(), culture);
            VehicleEntity v = Convoys.spawnUnit(level, t.nation(), home, model, at.x, at.z, yaw, new LinkedHashMap<>(Gunnery.issue(model)), -1);
            if (v != null) v.moveTo(at.x, at.y, at.z, yaw, 0);
            return v;
        }
        Freight ff = f;
        List<VehicleEntity> found = level.getEntitiesOfClass(VehicleEntity.class, new AABB(at, at).inflate(16), x -> ff.id.equals(x.freight));
        if (found.isEmpty()) return null;
        VehicleEntity v = found.get(0);
        if (now % 1200 == 7 && !v.wrecked()) resupply(level, st, f, v);
        return v;
    }

    /** the gun's load made up again from the town's stockpile, as far as it has the rounds */
    private static void resupply(ServerLevel level, TownState st, Freight f, VehicleEntity v) {
        boolean moved = false;
        for (var e : Gunnery.issue(v.model()).entrySet()) {
            int need = e.getValue() - f.cargo.getOrDefault(e.getKey(), 0);
            int have = st.stockpile.getOrDefault(e.getKey(), 0);
            int n = Math.min(need, have);
            if (n <= 0) continue;
            st.stockpile.put(e.getKey(), have - n);
            f.cargo.merge(e.getKey(), n, Integer::sum);
            moved = true;
        }
        if (moved) {
            v.refreshAmmo(f);
            dev.octocraft.logistics.LogisticsService.changed();
        }
    }

    private static UUID nationOf(MinecraftServer server, Entity e) {
        if (e instanceof VehiclePart p) e = p.getParent();
        if (e instanceof VehicleEntity v) {
            Freight f = Convoys.freight(server, v.freight);
            return f == null ? null : f.nation;
        }
        if (e instanceof SoldierEntity s) return s.nation();
        if (e instanceof ServerPlayer p && !p.isCreative() && !p.isSpectator()) {
            Nation n = OctoWorldData.get(server).state.nationOf(p.getUUID());
            return n == null ? null : n.id;
        }
        return null;
    }

    private static boolean enemy(MinecraftServer server, UUID mine, Entity e) {
        UUID other = nationOf(server, e);
        return other != null && OctoWorldData.get(server).state.fights(mine, other);
    }

    /** the work's gun: solid shot at the nearest enemy vehicle in its arc that it can see */
    private static void antiTank(ServerLevel level, Crew c, long now) {
        VehicleEntity v = c.v;
        if (c.target == null || (now + v.getId()) % 10 == 0) {
            VehicleEntity best = null;
            double bd = 600 * 600;
            double[] f = v.forward();
            for (VehicleEntity a : level.getEntitiesOfClass(VehicleEntity.class, v.getBoundingBox().inflate(600),
                    x -> x != v && !x.wrecked())) {
                Vec3 to = a.position().subtract(v.position());
                double d = to.lengthSqr(), l = Math.sqrt(d);
                if (d >= bd || l < 4 || (to.x * f[0] + to.z * f[1]) / l < Math.cos(Math.toRadians(30))) continue;   // outside the arc
                if (!enemy(level.getServer(), c.nation, a) || !clear(level, v.position().add(0, 1.5, 0), a.position().add(0, 1.2, 0))) continue;
                bd = d;
                best = a;
            }
            c.target = best;
        }
        if (!(c.target instanceof VehicleEntity tg) || !tg.isAlive() || tg.wrecked() || now < v.readyAt) return;
        if (v.shell() != 0) v.setShell(0);
        Armour.Gun g = Armour.gun(v.model());
        double tof = g == null ? 0 : tg.distanceTo(v) / Ballistics.speed(g, false);
        Vec3 aim = tg.position().add(0, Math.min(1.4, tg.getBbHeight() * 0.45), 0)
                .add(new Vec3(tg.getX() - tg.xo, 0, tg.getZ() - tg.zo).scale(tof));
        if (Gunnery.fire(level, v, null, aim)) v.readyAt = now + Math.round((v.readyAt - now) / Math.max(0.4, c.manning));
    }

    /** a fort's cupola turns on any enemy it can see: vehicles with solid shot, men with shell */
    private static void cupola(ServerLevel level, Crew c, long now) {
        VehicleEntity v = c.v;
        if ((now + v.getId()) % 20 == 0) {
            Entity best = null;
            double bd = Double.MAX_VALUE;
            Vec3 eye = v.position().add(0, 1.6, 0);
            for (Entity a : level.getEntities(v, v.getBoundingBox().inflate(320), x -> x.isAlive() && (x instanceof SoldierEntity || x instanceof ServerPlayer || x instanceof VehicleEntity o && !o.wrecked() && !VehicleSizes.plane(o.model())))) {
                double d = a.distanceToSqr(v);
                if (d >= bd || d < 12 * 12 || !enemy(level.getServer(), c.nation, a) || !clear(level, eye, a.getBoundingBox().getCenter())) continue;
                bd = d;
                best = a;
            }
            c.target = best;
        }
        if (c.target != null && c.target.isAlive() && !(c.target instanceof VehicleEntity o && o.wrecked())) dev.octocraft.war.DivisionVehicles.engage(level, v, c.target);
    }

    private static boolean clear(ServerLevel level, Vec3 a, Vec3 b) {
        return level.clip(new ClipContext(a, b, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE,
                net.minecraft.world.phys.shapes.CollisionContext.empty())).getType() == HitResult.Type.MISS;
    }

    public static void clear() {
        MEN.clear();
        REPLACE.clear();
        CREWS.clear();
    }
}
