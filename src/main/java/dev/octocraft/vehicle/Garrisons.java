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
 * their posts as real soldiers and fire on the enemy; guns are real pieces their crews lay and fire (heavy and light
 * flak at aircraft with time-fuzed shells, an anti-tank gun at vehicles in its arc, a mortar at anything the town's
 * men can see); searchlights sweep the night sky and hold raiders for the guns. A man killed is a townsman lost
 * (the population falls) and his post is filled again from the town after a while. Away from every player the
 * works still count (the raid maths in {@code AirWar.bomb}). Guns are kept supplied from the town's stockpile.
 * <p>
 * Posts, guns and lights come from data/octocraft/garrison.json, written with the structures by tools/bld_defence.py.
 */
public final class Garrisons {
    private Garrisons() {}

    public record Post(double x, int y, double z, float face, String arm) {}

    public record GunSpot(String model, double x, int y, double z, float face, int min) {}

    public record Def(int crew, String kind, List<Post> posts, GunSpot gun, int[] light) {}

    /** a player within this many blocks: the garrison stands to in person */
    public static double NEAR = 160;
    /** a fallen man's post is filled again from the town after this long (ticks) */
    public static long REPLACE_TICKS = 1200;
    /** reach of the guns at aircraft (blocks): heavy flak, light flak; of the searchlight */
    public static double HEAVY_REACH = 420, LIGHT_REACH = 240, LIGHT_BEAM = 320;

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
                GunSpot g = null;
                if (d.has("gun") && d.get("gun").isJsonObject()) {
                    JsonObject j = d.getAsJsonObject("gun");
                    g = new GunSpot(j.get("model").getAsString(), j.get("x").getAsDouble(), j.get("y").getAsInt(), j.get("z").getAsDouble(),
                            j.get("face").getAsFloat(), j.get("min").getAsInt());
                }
                int[] light = null;
                if (d.has("light") && d.get("light").isJsonObject()) {
                    JsonObject j = d.getAsJsonObject("light");
                    light = new int[] {j.get("x").getAsInt(), j.get("y").getAsInt(), j.get("z").getAsInt()};
                }
                m.put(e.getKey(), new Def(d.get("crew").getAsInt(), d.get("kind").getAsString(), posts, g, light));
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
    /** aircraft held in a searchlight beam: entity id -> until (game time) */
    private static final Map<Integer, Long> LIT = new HashMap<>();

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
            switch (c.def.kind()) {
                case "aa" -> antiAir(level, c, now);
                case "at" -> antiTank(level, c, now);
                case "mortar" -> mortar(level, c, now);
                default -> {}
            }
        }
        if (now % 100 == 0) LIT.values().removeIf(t -> t < now);
    }

    /** once a second: who is at his post, the guns and their crews, the lights */
    private static void muster(MinecraftServer server, ServerLevel level, long now) {
        WorldSnapshot w = OctoWorldData.get(server).state;
        Set<String> seen = new HashSet<>();
        CREWS.clear();
        for (TownRecord t : new ArrayList<>(OctoWorld.get(server).towns())) {
            if (t.nation() == null) continue;
            Nation n = w.nations.get(t.nation());
            String culture = n == null ? "central_european" : n.culture;
            TownState st = TownData.get(server).state(t.id());
            for (PlacedBuilding b : st.buildings) {
                Def d = b.complete ? def(b.type) : null;
                if (d == null || d.crew() == 0 || !level.isLoaded(b.origin)) continue;
                BuildingTypes.Entry e = BuildingTypes.get(b.type).orElse(null);
                if (e == null) continue;
                BuildingTemplate tp = b.template(e);
                boolean near = level.getNearestPlayer(b.origin.getX(), b.origin.getY(), b.origin.getZ(), NEAR, false) != null;
                int men = Math.min(b.staffed, d.posts().size());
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
                if (d.gun() != null) {
                    VehicleEntity g = gun(level, w, t, st, b, tp, d.gun(), culture, now);
                    if (g != null && !g.wrecked() && b.staffed >= d.gun().min())
                        CREWS.put(g.getId(), new Crew(g, d, t.nation(), Math.min(1, b.staffed / (double) d.crew())));
                }
                if (d.light() != null) light(level, w, t, b, tp, d, now);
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
            case "lmg" -> GunItem.Spec.LMG;
            case "smg" -> GunItem.Spec.SMG;
            case "marksman" -> GunItem.Spec.MARKSMAN;
            default -> GunItem.Spec.RIFLE;
        };
        ItemStack gun = new ItemStack(switch (spec) {
            case LMG -> ModItems.MACHINE_GUN.get();
            case SMG -> ModItems.SUBMACHINE_GUN.get();
            case MARKSMAN -> ModItems.MARKSMAN_RIFLE.get();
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

    /** the piece a work mounts: the nation's own heavy flak (the 8.8 cm until its model is in), light flak, anti-tank
     *  gun or mortar */
    static String model(String kind, String culture) {
        String m = switch (kind) {
            case "heavy_aa" -> heavyAa(culture);
            case "light_aa" -> culture.equals("central_european") ? "aagun_mediterranean" : "aagun_" + culture;
            case "at" -> "atgun_" + culture;
            case "mortar" -> "mortar_" + culture;
            default -> kind;
        };
        return VehicleSizes.has(m) ? m : kind.equals("at") ? "atgun_central_european" : kind.equals("mortar") ? "mortar_central_european" : "aagun_french";
    }

    /** the nation's heavy flak: its own gun, else the one it fielded (British 3.7-inch for the Allies), else the 8.8 cm */
    static String heavyAa(String culture) {
        if (VehicleSizes.has("haa_" + culture)) return "haa_" + culture;
        return switch (culture) {
            case "anglo_american", "south_american", "low_countries", "french" ->
                    VehicleSizes.has("haa_north_african") ? "haa_north_african" : "aagun_central_european";
            default -> "aagun_central_european";
        };
    }

    /** the stock item a work's piece is: the AA gun for both flak positions, the AT gun, the mortar */
    static String stockItem(String kind) {
        return switch (kind) {
            case "at" -> "octocraft:anti_tank_gun";
            case "mortar" -> "octocraft:mortar";
            default -> "octocraft:aa_gun";
        };
    }

    /** a work pulled down: its gun goes back into the town's stock (a wreck is just cleared away) */
    public static void demolished(ServerLevel level, TownRecord t, TownState st, PlacedBuilding b) {
        Def d = def(b.type);
        if (d == null || d.gun() == null) return;
        UUID home = gunHome(t, b);
        var w = dev.octocraft.world.OctoWorldData.get(level.getServer()).state;
        for (Freight f : new java.util.ArrayList<>(w.freight)) {
            if (!home.equals(f.from)) continue;
            boolean whole = true;
            for (VehicleEntity v : level.getEntitiesOfClass(VehicleEntity.class, new AABB(b.origin).inflate(48), x -> f.id.equals(x.freight))) {
                whole = !v.wrecked();
                v.discard();
            }
            w.freight.remove(f);
            if (whole) st.stockpile.merge(stockItem(d.gun().model()), 1, Integer::sum);
        }
        dev.octocraft.logistics.LogisticsService.changed();
    }

    private static UUID gunHome(TownRecord t, PlacedBuilding b) {
        return UUID.nameUUIDFromBytes(("garrison:" + t.id() + ":" + b.id).getBytes(StandardCharsets.UTF_8));
    }

    /** the work's gun: put in place the first time, found again after, kept supplied from the town */
    private static VehicleEntity gun(ServerLevel level, WorldSnapshot w, TownRecord t, TownState st, PlacedBuilding b,
                                     BuildingTemplate tp, GunSpot g, String culture, long now) {
        UUID home = gunHome(t, b);
        boolean fresh = false;
        Freight f = null;
        for (Freight x : w.freight) if (home.equals(x.from)) { f = x; break; }
        Vec3 at = world(tp, b, g.x(), g.y(), g.z());
        float yaw = face(b, g.face());
        if (f != null) {                                   // a destroyed gun is cleared away and replaced from stock
            Freight ff0 = f;
            List<VehicleEntity> old = level.getEntitiesOfClass(VehicleEntity.class, new AABB(at, at).inflate(16), x -> ff0.id.equals(x.freight));
            if (!old.isEmpty() && old.get(0).wrecked() && now % 200 == 11 && st.take(TownState.item(stockItem(g.model())), 1) > 0) {
                old.get(0).discard();
                w.freight.remove(f);
                f = null;
                fresh = true;
            }
        }
        if (f == null) {
            // the piece comes out of the town's stock (no gun in stock: the work stands empty until one is made)
            if (!fresh && st.take(TownState.item(stockItem(g.model())), 1) <= 0) return null;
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
        return other != null && OctoWorldData.get(server).state.relation(mine, other) == Relation.WAR;
    }

    /** heavy or light flak: the predictor leads the raider, the fuze is set for where it will be */
    private static void antiAir(ServerLevel level, Crew c, long now) {
        VehicleEntity v = c.v;
        boolean heavy = Gunnery.heavyAa(v.model());
        double reach = heavy ? HEAVY_REACH : LIGHT_REACH;
        if (c.target == null || (now + v.getId()) % 10 == 0) {
            VehicleEntity best = null;
            double bd = reach * reach;
            for (VehicleEntity a : level.getEntitiesOfClass(VehicleEntity.class, v.getBoundingBox().inflate(reach),
                    x -> VehicleSizes.aircraft(x.model()) && !x.wrecked() && !x.onGround())) {
                double d = a.distanceToSqr(v);
                if (d < bd && a.getY() > v.getY() + 8 && enemy(level.getServer(), c.nation, a)) { bd = d; best = a; }
            }
            c.target = best;
        }
        if (!(c.target instanceof VehicleEntity tg) || !tg.isAlive() || tg.wrecked()) { c.target = null; return; }
        Armour.Gun g = Armour.gun(v.model());
        if (g == null) return;
        double sp = Ballistics.speed(g, true);
        Vec3 muzzle = v.position().add(0, 2, 0);
        Vec3 motion = new Vec3(tg.getX() - tg.xo, tg.getY() - tg.yo, tg.getZ() - tg.zo);
        Vec3 aim = tg.position().add(0, 1, 0);
        double tof = 0;
        for (int k = 0; k < 3; k++) {                                 // the predictor: where it will be when the shell is
            tof = aim.distanceTo(muzzle) / sp;
            aim = tg.position().add(0, 1, 0).add(motion.scale(tof));
        }
        aim = aim.add(0, 0.5 * Ballistics.GRAVITY * tof * tof, 0);    // the shell drops on the way up
        Vec3 to = aim.subtract(muzzle);
        float yaw = (float) Math.toDegrees(Math.atan2(-to.x, to.z));
        float pitch = (float) Math.toDegrees(Math.atan2(to.y, Math.hypot(to.x, to.z)));
        boolean on = v.crewLay(yaw, pitch);
        if (!on || now < v.readyAt || v.broken(Armour.Module.GUN)) return;
        Gunnery.Weapon wpn = Gunnery.weapon(v.model());
        if (!Gunnery.take(level, v, Gunnery.Ammo.HE)) return;
        v.readyAt = now + Math.round(wpn.cooldown / Math.max(0.4, c.manning));   // short-handed: slower loading
        float[] gp = VehicleSizes.gun(v.model());
        Vec3[] fd = gp != null ? Gunnery.laid(v, gp) : new Vec3[] {muzzle, to.normalize()};
        // at night the guns fire by sound and guesswork unless a searchlight holds the raider
        boolean blind = level.isNight() && LIT.getOrDefault(tg.getId(), 0L) < now;
        double err = blind ? 0.22 : 0.07;
        int fuze = (int) Math.max(4, Math.round(tof * (1 + level.random.nextGaussian() * err)));
        level.playSound(null, fd[0].x, fd[0].y, fd[0].z, heavy ? ModSoundsRef.big() : ModSoundsRef.small(), SoundSource.HOSTILE, heavy ? 8f : 5f,
                0.92f + level.random.nextFloat() * 0.16f);
        level.sendParticles(ParticleTypes.FLASH, fd[0].x, fd[0].y, fd[0].z, 1, 0, 0, 0, 0);
        level.sendParticles(ParticleTypes.LARGE_SMOKE, fd[0].x, fd[0].y, fd[0].z, heavy ? 10 : 3, 0.25, 0.15, 0.25, 0.05);
        level.broadcastEntityEvent(v, (byte) (Gunnery.EVENT + wpn.ordinal()));
        Ballistics.flak(level, v, Gunnery.spread(fd[1], wpn.spread * (blind ? 3 : 1)), fd[0], g, fuze);
    }

    /** the anti-tank gun: armour-piercing at the nearest enemy vehicle in its arc that it can see */
    private static void antiTank(ServerLevel level, Crew c, long now) {
        VehicleEntity v = c.v;
        if (c.target == null || (now + v.getId()) % 10 == 0) {
            VehicleEntity best = null;
            double bd = 600 * 600;
            double[] f = v.forward();
            for (VehicleEntity a : level.getEntitiesOfClass(VehicleEntity.class, v.getBoundingBox().inflate(600),
                    x -> x != v && !VehicleSizes.aircraft(x.model()) && !x.wrecked())) {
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

    /** the mortar: bombs the nearest enemy (men or vehicles) its observer, up on the work, can see within reach */
    private static void mortar(ServerLevel level, Crew c, long now) {
        VehicleEntity v = c.v;
        if (now < v.readyAt) return;
        if (c.target == null || (now + v.getId()) % 40 == 0) {
            Entity best = null;
            double bd = 400 * 400;
            Vec3 eye = v.position().add(0, 4, 0);
            for (Entity a : level.getEntities((Entity) null, v.getBoundingBox().inflate(400),
                    x -> x.isAlive() && (x instanceof SoldierEntity || x instanceof ServerPlayer || x instanceof VehicleEntity vv && !vv.wrecked() && !VehicleSizes.aircraft(vv.model())))) {
                double d = a.distanceToSqr(v);
                if (d >= bd || d < 40 * 40 || !enemy(level.getServer(), c.nation, a) || !clear(level, eye, a.position().add(0, 1, 0))) continue;
                bd = d;
                best = a;
            }
            c.target = best;
        }
        Entity tg = c.target;
        if (tg == null || !tg.isAlive()) { c.target = null; return; }
        double dx = tg.getX() - v.getX(), dz = tg.getZ() - v.getZ(), r = Math.hypot(dx, dz);
        double dy = tg.getY() - (v.getY() + 1.2);
        int charge = -1;
        double elev = Double.NaN;
        for (int k = 0; k < Artillery.CHARGES.length; k++) {
            double el = Artillery.elevation(v.model(), k, r, dy, true);
            if (!Double.isNaN(el)) { charge = k; elev = el; break; }
        }
        if (charge < 0) { c.target = null; return; }
        v.charge = charge;
        float bearing = (float) Math.toDegrees(Math.atan2(-dx, dz));
        v.setYRot(bearing);
        v.yRotO = bearing;
        double yaw = Math.atan2(dz, dx), pitch = Math.toRadians(elev);
        Vec3 dir = new Vec3(Math.cos(yaw) * Math.cos(pitch), Math.sin(pitch), Math.sin(yaw) * Math.cos(pitch));
        Vec3 from = new Vec3(v.getX() + dx / r * 1.2, v.getY() + 1.0, v.getZ() + dz / r * 1.2);
        if (Gunnery.crewFire(level, v, from, dir)) v.readyAt = now + Math.round((v.readyAt - now) / Math.max(0.4, c.manning)) + 20;
    }

    private static boolean clear(ServerLevel level, Vec3 a, Vec3 b) {
        return level.clip(new ClipContext(a, b, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE,
                net.minecraft.world.phys.shapes.CollisionContext.empty())).getType() == HitResult.Type.MISS;
    }

    // ---------------------------------------------------------------- searchlights

    private static void light(ServerLevel level, WorldSnapshot w, TownRecord t, PlacedBuilding b, BuildingTemplate tp, Def d, long now) {
        Vec3 at = world(tp, b, d.light()[0] + 0.5, d.light()[1], d.light()[2] + 0.5);
        BlockPos pos = BlockPos.containing(at.x, at.y + 0.1, at.z);
        if (!(level.getBlockEntity(pos) instanceof SearchlightBlockEntity be)) return;
        boolean on = level.isNight() && b.staffed >= 1;
        float yaw, pitch;
        VehicleEntity caught = null;
        if (on) {
            double bd = LIGHT_BEAM * LIGHT_BEAM;
            for (VehicleEntity a : level.getEntitiesOfClass(VehicleEntity.class, new AABB(at, at).inflate(LIGHT_BEAM),
                    x -> VehicleSizes.aircraft(x.model()) && !x.wrecked() && !x.onGround())) {
                double dd = a.distanceToSqr(at);
                if (dd < bd && a.getY() > at.y + 10 && enemy(level.getServer(), t.nation(), a)) { bd = dd; caught = a; }
            }
        }
        if (caught != null) {
            Vec3 to = caught.position().add(0, 1, 0).subtract(at);
            yaw = (float) Math.toDegrees(Math.atan2(-to.x, to.z));
            pitch = (float) Math.toDegrees(Math.atan2(to.y, Math.hypot(to.x, to.z)));
            LIT.put(caught.getId(), now + 40);
        } else {                                                      // sweeping: a slow figure across its sector
            float base = face(b, 180);
            yaw = base + (float) Math.sin(now * 0.004 + b.id) * 70;
            pitch = 50 + (float) Math.sin(now * 0.0061 + b.id * 1.7) * 22;
        }
        be.point(on, yaw, pitch);
    }

    /** searchlights holding a raider (devtest) */
    public static int lit() { return LIT.size(); }

    /** sound events without a hard dependency order */
    private static final class ModSoundsRef {
        static net.minecraft.sounds.SoundEvent big() { return dev.octocraft.registry.ModSounds.TANK_GUN.get(); }

        static net.minecraft.sounds.SoundEvent small() { return dev.octocraft.registry.ModSounds.SMALL_GUN.get(); }
    }

    /** the town works' flak strength against a raid on {@code st} (AirWar), searchlights making the night count */
    public static double flakStrength(ServerLevel level, TownState st) {
        double flak = 0;
        int lights = 0;
        for (PlacedBuilding b : st.buildings) {
            if (!b.complete) continue;
            if (b.type.getPath().equals("flak_battery")) { flak += 1; continue; }
            Def d = def(b.type);
            if (d == null) continue;
            if (d.kind().equals("aa") && d.gun() != null)
                flak += (d.gun().model().equals("heavy_aa") ? 0.5 : 0.3) * Math.min(1, b.staffed / (double) d.gun().min());
            if (d.kind().equals("light") && b.staffed > 0) lights++;
        }
        if (level.isNight()) flak *= Math.min(1, 0.35 + 0.3 * lights);
        return flak;
    }

    public static void clear() {
        MEN.clear();
        REPLACE.clear();
        CREWS.clear();
        LIT.clear();
    }
}
