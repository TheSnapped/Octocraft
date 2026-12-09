package dev.octocraft.client.rail;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.octocraft.Octocraft;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Train models (assets/octocraft/train_models/*.json, made by tools/trains.py): textured quads at real scale,
 * origin at the vehicle's centre on the rail top, +x forward. Loaded on first use.
 */
public final class TrainModels {
    /**
     * one material's quads: per vertex x, y, z, u, v; per vertex a normal (nx, ny, nz: 12 a quad, smoothed across
     * neighbouring faces that meet at under 40 degrees, so curved armour shades evenly). anim: null, or the
     * animated group {kind, pivot x, pivot y, value, pivot z}: 1 wheel (value = radius, negative turns backwards),
     * 2 leg (phase), 3 ship's screw (rad per metre), 4 track (texture tiles per metre), 5 turret, 6 gun,
     * 7 propeller (rad per tick of engine running), 8 landing gear (hidden with the gear up)
     */
    public record Part(RenderType type, float[] verts, float[] normals, float[] anim, float[] ao) {}

    /**
     * seat: where the driver model sits (x, y, z), or null. turret: the turret's pivot (x, z) or null. pitch:
     * an aircraft's nose-up stance on the ground (degrees) about its main wheels at gearX. engine: "radial",
     * "inline", "tank", "apc", "jeep" or null; engines: how many
     */
    public record Model(String name, float length, List<Part> parts, String tender, float[] seat, float[] turret,
                        boolean aircraft, float pitch, float gearX, String engine, int engines, boolean tracks, boolean siren) {}

    /** how the animated parts stand this frame */
    /**
     * wreck: 0 for a sound vehicle, else a seed for the burn pattern of a burnt-out one; only: 0 every part, 1 all
     * but the turret and gun, 2 only the turret and gun (a turret blown off and lying apart)
     */
    /** gearUp: 0 the landing gear down and locked, 1 fully up, between: in transit */
    public record Pose(double travel, int shade, float turret, float gun, float spin, float gearUp, float recoil, long wreck, int only) {
        public Pose(double travel, int shade, float turret, float gun, float spin, boolean gearDown, float recoil) {
            this(travel, shade, turret, gun, spin, gearDown ? 0 : 1, recoil, 0, 0);
        }

        public static Pose of(double travel, int shade) { return new Pose(travel, shade, 0, 0, 0, true, 0); }
    }

    private static final Map<String, Model> cache = new HashMap<>();
    private static final Model MISSING = new Model("missing", 0, List.of(), null, null, null, false, 0, 0, null, 0, false, false);
    private static final String KINDS = "wlpktergbmna";    // ... b: a gun's bolt, m: its magazine, n/a: a warship's gun facing fore/aft

    public static Model get(String name) {
        return cache.computeIfAbsent(name, TrainModels::load);
    }

    public static void clear() { cache.clear(); HAS.clear(); }

    private static final Map<String, Boolean> HAS = new java.util.concurrent.ConcurrentHashMap<>();

    /** whether a model exists (without the warning a missing one logs) */
    public static boolean has(String name) {
        return HAS.computeIfAbsent(name, n -> Minecraft.getInstance().getResourceManager()
                .getResource(Octocraft.id("train_models/" + n + ".json")).isPresent());
    }

    /** a vehicle's mesh: its skin's design when there is one, else its model's */
    public static Model of(dev.octocraft.vehicle.VehicleEntity v) {
        if (v.beached() && has(v.model() + "_open")) return get(v.model() + "_open");   // a landing craft, ramp down
        String look = v.look();
        return look.equals(v.model()) || !has(look) ? get(v.model()) : get(look);
    }

    private static Model load(String name) {
        ResourceLocation rl = Octocraft.id("train_models/" + name + ".json");
        var res = Minecraft.getInstance().getResourceManager().getResource(rl);
        if (res.isEmpty()) {
            Octocraft.LOGGER.warn("Train model {} not found", rl);
            return MISSING;
        }
        try (var reader = new InputStreamReader(res.get().open(), StandardCharsets.UTF_8)) {
            JsonObject o = JsonParser.parseReader(reader).getAsJsonObject();
            float sk = o.has("scale") ? o.get("scale").getAsFloat()                        // landing craft at full size
                    : name.startsWith("ship_") ? dev.octocraft.vehicle.VehicleSizes.SHIP_SCALE : 1f;   // ships at half size
            Map<String, List<float[]>> byMat = new LinkedHashMap<>();
            for (var qe : o.getAsJsonArray("quads")) {
                JsonObject q = qe.getAsJsonObject();
                JsonArray v = q.getAsJsonArray("v"), uv = q.getAsJsonArray("uv");
                float[] quad = new float[24];
                JsonArray c = q.has("c") ? q.getAsJsonArray("c") : null;      // baked ambient occlusion per corner
                for (int i = 0; i < 4; i++) quad[20 + i] = c == null ? 1f : c.get(i).getAsFloat();
                for (int i = 0; i < 4; i++) {
                    quad[i * 5] = v.get(i * 3).getAsFloat() * sk;
                    quad[i * 5 + 1] = v.get(i * 3 + 1).getAsFloat() * sk;
                    quad[i * 5 + 2] = v.get(i * 3 + 2).getAsFloat() * sk;
                    quad[i * 5 + 3] = uv.get(i * 2).getAsFloat();
                    quad[i * 5 + 4] = uv.get(i * 2 + 1).getAsFloat();
                }
                String key = q.get("m").getAsString();
                if (q.has("g")) {
                    JsonArray g = q.getAsJsonArray("g");
                    String kind = g.get(0).getAsString();
                    // pivots scale with the model; a screw's turn per metre and a wheel's radius go with it
                    float val = g.get(3).getAsFloat() * (kind.equals("p") ? 1 / sk : kind.equals("w") || kind.equals("n") || kind.equals("a") ? sk : 1);
                    key += "|" + kind + "|" + g.get(1).getAsFloat() * sk + "|" + g.get(2).getAsFloat() * sk + "|" + val
                            + "|" + (g.size() > 4 ? g.get(4).getAsFloat() * sk : 0f);
                }
                byMat.computeIfAbsent(key, k -> new ArrayList<>()).add(quad);
            }
            Map<String, float[]> smooth = smoothNormals(byMat);
            List<Part> parts = new ArrayList<>();
            byMat.forEach((key, quads) -> {
                String[] k = key.split("\\|");
                String mat = k[0];
                float[] anim = k.length < 6 ? null
                        : new float[] {KINDS.indexOf(k[1].charAt(0)) + 1, Float.parseFloat(k[2]), Float.parseFloat(k[3]), Float.parseFloat(k[4]), Float.parseFloat(k[5])};
                float[] verts = new float[quads.size() * 20], normals = smooth.get(key);
                float[] ao = new float[quads.size() * 4];
                boolean anyAo = false;
                for (int i = 0; i < quads.size(); i++) {
                    System.arraycopy(quads.get(i), 0, verts, i * 20, 20);
                    System.arraycopy(quads.get(i), 20, ao, i * 4, 4);
                    for (int c = 0; c < 4; c++) anyAo |= ao[i * 4 + c] < 0.999f;
                }
                ResourceLocation tex = Octocraft.id("textures/train/" + mat + ".png");
                // see-through glass (canopies, windows: "vehg_" atlases) is drawn translucent, after the rest
                boolean glass = mat.startsWith("vehg_") || mat.equals("glass");
                parts.add(new Part(glass ? RenderType.entityTranslucent(tex) : RenderType.entityCutoutNoCull(tex), verts, normals, anim, anyAo ? ao : null));
            });
            String tender = o.has("tender") && !o.get("tender").isJsonNull() ? o.get("tender").getAsString() : null;
            float[] seat = null;
            if (o.has("seat")) {
                JsonArray a = o.getAsJsonArray("seat");
                seat = new float[] {a.get(0).getAsFloat() * sk, a.get(1).getAsFloat() * sk, a.get(2).getAsFloat() * sk};
            }
            float[] turret = null;
            if (o.has("turret")) {
                JsonArray a = o.getAsJsonArray("turret");
                turret = new float[] {a.get(0).getAsFloat(), a.get(1).getAsFloat()};
            }
            return new Model(name, o.get("length").getAsFloat() * sk, parts, tender, seat, turret, o.has("aircraft"),
                    o.has("pitch") ? o.get("pitch").getAsFloat() : 0, o.has("gear_x") ? o.get("gear_x").getAsFloat() : 0,
                    o.has("engine") ? o.get("engine").getAsString() : null, o.has("engines") ? o.get("engines").getAsInt() : 0,
                    o.has("tracks"), o.has("siren"));
        } catch (Exception e) {
            Octocraft.LOGGER.warn("Train model {} unreadable: {}", rl, e.toString());
            return MISSING;
        }
    }

    /** cos 40 degrees: faces meeting at a sharper angle than this keep a hard edge */
    private static final float SMOOTH_COS = 0.766f;

    /**
     * per-vertex normals for every material's quads: each corner takes the area-weighted average of the face normals
     * around that point (within the same moving part) that lie within 40 degrees of its own face
     */
    private static Map<String, float[]> smoothNormals(Map<String, List<float[]>> byMat) {
        // faces round each point, per moving part (the key without its material)
        Map<String, List<float[]>> around = new HashMap<>();
        Map<String, float[][]> faceN = new HashMap<>();
        byMat.forEach((key, quads) -> {
            String group = group(key);
            float[][] fn = new float[quads.size()][];
            for (int i = 0; i < quads.size(); i++) {
                float[] q = quads.get(i);
                float[] n = normal(q);
                float area = area(q);
                fn[i] = n;
                for (int c = 0; c < 4; c++)
                    around.computeIfAbsent(group + pointKey(q, c), k -> new ArrayList<>()).add(new float[] {n[0] * area, n[1] * area, n[2] * area, n[0], n[1], n[2]});
            }
            faceN.put(key, fn);
        });
        Map<String, float[]> out = new HashMap<>();
        byMat.forEach((key, quads) -> {
            String group = group(key);
            float[][] fn = faceN.get(key);
            float[] normals = new float[quads.size() * 12];
            for (int i = 0; i < quads.size(); i++) {
                float[] q = quads.get(i), own = fn[i];
                for (int c = 0; c < 4; c++) {
                    float x = 0, y = 0, z = 0;
                    for (float[] f : around.get(group + pointKey(q, c)))
                        if (f[3] * own[0] + f[4] * own[1] + f[5] * own[2] >= SMOOTH_COS) { x += f[0]; y += f[1]; z += f[2]; }
                    float l = (float) Math.sqrt(x * x + y * y + z * z);
                    float[] n = l < 1e-9f ? own : new float[] {x / l, y / l, z / l};
                    System.arraycopy(n, 0, normals, i * 12 + c * 3, 3);
                }
            }
            out.put(key, normals);
        });
        return out;
    }

    /** the moving part a material's quads belong to (all the static ones together, whatever their material) */
    private static String group(String key) {
        int i = key.indexOf('|');
        return i < 0 ? "" : key.substring(i);
    }

    /** a corner's position, to the millimetre */
    private static String pointKey(float[] q, int c) {
        return "|" + Math.round(q[c * 5] * 1000) + "," + Math.round(q[c * 5 + 1] * 1000) + "," + Math.round(q[c * 5 + 2] * 1000);
    }

    private static float area(float[] q) {
        float[] a = cross(q, 0, 1, 2), b = cross(q, 0, 2, 3);
        return 0.5f * ((float) Math.sqrt(a[0] * a[0] + a[1] * a[1] + a[2] * a[2]) + (float) Math.sqrt(b[0] * b[0] + b[1] * b[1] + b[2] * b[2]));
    }

    private static float[] normal(float[] q) {
        float[] n = cross(q, 0, 1, 2);
        if (n[0] * n[0] + n[1] * n[1] + n[2] * n[2] < 1e-12f) n = cross(q, 0, 2, 3);
        float l = (float) Math.sqrt(n[0] * n[0] + n[1] * n[1] + n[2] * n[2]);
        return l < 1e-9f ? new float[] {0, 1, 0} : new float[] {n[0] / l, n[1] / l, n[2] / l};
    }

    private static float[] cross(float[] q, int a, int b, int c) {
        float ux = q[b * 5] - q[a * 5], uy = q[b * 5 + 1] - q[a * 5 + 1], uz = q[b * 5 + 2] - q[a * 5 + 2];
        float vx = q[c * 5] - q[a * 5], vy = q[c * 5 + 1] - q[a * 5 + 1], vz = q[c * 5 + 2] - q[a * 5 + 2];
        return new float[] {uy * vz - uz * vy, uz * vx - ux * vz, ux * vy - uy * vx};
    }

    /** draws the model at the pose's origin, standing still */
    public static void render(Model m, PoseStack pose, MultiBufferSource buffers, int light) {
        render(m, pose, buffers, light, Pose.of(0, 255));
    }

    /** one stride of a horse's trot, in metres */
    public static final double STRIDE = 2.6;

    /**
     * draws the model at the pose's origin after driving {@code travel} metres: wheels turned by travel / radius,
     * legs swung in a trot. shade: 255 normal, lower for a burnt-out wreck.
     */
    public static void render(Model m, PoseStack pose, MultiBufferSource buffers, int light, double travel, int shade) {
        render(m, pose, buffers, light, Pose.of(travel, shade));
    }

    /**
     * draws the model with its animated parts posed: wheels turned by travel / radius, legs swung in a trot,
     * tracks run round, turret traversed (radians, + = to the left), gun elevated (radians, + = up),
     * propellers spun, landing gear shown or not
     */
    public static void render(Model m, PoseStack pose, MultiBufferSource buffers, int light, Pose st) {
        double travel = st.travel();
        int shade = st.shade();
        for (Part part : m.parts()) {
            float[] a = part.anim();
            int kind = a == null ? 0 : (int) a[0];
            int fold = kind == 8 ? (int) a[3] : 0;
            if (kind == 8 && (fold == 0 ? st.gearUp() > 0.5f : st.gearUp() >= 0.999f && fold < 10)) continue;   // stowed out of sight
            boolean top = kind == 5 || kind == 6;
            if (st.only() == 1 && top || st.only() == 2 && !top) continue;
            float du = kind == 4 ? (float) (travel * a[3] % 1.0) : 0;
            boolean moved = kind != 0 && kind != 4 && (kind != 8 || fold != 0 && st.gearUp() > 0.001f);
            if (moved) {
                pose.pushPose();
                switch (kind) {
                    case 3, 7 -> {                               // a ship's screw (per metre) or a propeller (per tick): about x
                        double angle = kind == 3 ? travel * a[3] : st.spin() * a[3];
                        pose.translate(0, a[2], a[4]);
                        pose.mulPose(com.mojang.math.Axis.XP.rotation((float) (angle % (Math.PI * 2))));
                        pose.translate(0, -a[2], -a[4]);
                    }
                    case 8 -> {                                  // a gear leg folding about its hinge at the top
                        // eased like a hydraulic jack: slow off the lock, quick through the middle, slowing into the bay
                        float t = st.gearUp(), e = t * t * (3 - 2 * t);
                        int how = fold % 10;
                        float ang = (float) Math.toRadians(88) * e;
                        pose.translate(a[1], a[2], a[4]);
                        switch (how) {
                            case 1 -> pose.mulPose(com.mojang.math.Axis.XP.rotation(Math.signum(a[4]) * ang));    // inward, to the centreline
                            case 2 -> pose.mulPose(com.mojang.math.Axis.XP.rotation(-Math.signum(a[4]) * ang));   // outward, to the tip
                            case 3 -> {                          // rearward, into the nacelle or pod
                                pose.mulPose(com.mojang.math.Axis.ZP.rotation(-ang));
                            }
                            default -> pose.mulPose(com.mojang.math.Axis.ZP.rotation(ang));                       // forward
                        }
                        pose.translate(-a[1], -a[2], -a[4]);
                    }
                    case 5 -> {                                  // turret: about the vertical through its pivot
                        pose.translate(a[1], 0, a[4]);
                        pose.mulPose(com.mojang.math.Axis.YP.rotation(st.turret()));
                        pose.translate(-a[1], 0, -a[4]);
                    }
                    case 11, 12 -> {                             // a warship's gun: its own turret (pivot a[3], a[4]) trains with the rest
                        pose.translate(a[3], 0, a[4]);
                        pose.mulPose(com.mojang.math.Axis.YP.rotation(st.turret()));
                        pose.translate(-a[3], 0, -a[4]);
                        pose.translate(a[1], a[2], 0);
                        pose.mulPose(com.mojang.math.Axis.ZP.rotation(kind == 11 ? st.gun() : -st.gun()));
                        pose.translate((kind == 11 ? -1 : 1) * st.recoil() * 0.35f, 0, 0);
                        pose.translate(-a[1], -a[2], 0);
                    }
                    case 6 -> {                                  // gun: carried round by the turret, elevated on its trunnion
                        if (m.turret() != null) {
                            pose.translate(m.turret()[0], 0, m.turret()[1]);
                            pose.mulPose(com.mojang.math.Axis.YP.rotation(st.turret()));
                            pose.translate(-m.turret()[0], 0, -m.turret()[1]);
                        }
                        pose.translate(a[1], a[2], 0);
                        pose.mulPose(com.mojang.math.Axis.ZP.rotation(st.gun()));
                        pose.translate(-st.recoil() * 0.35f, 0, 0);          // runs back along the barrel when it fires
                        pose.translate(-a[1], -a[2], 0);
                    }
                    default -> {
                        double angle = kind == 1 ? -travel / Math.copySign(Math.max(0.05, Math.abs(a[3])), a[3])
                                : Math.sin(travel * 2 * Math.PI / STRIDE + a[3]) * 0.45;
                        pose.translate(a[1], a[2], 0);
                        pose.mulPose(com.mojang.math.Axis.ZP.rotation((float) angle));
                        pose.translate(-a[1], -a[2], 0);
                    }
                }
            }
            if (st.wreck() != 0) drawWreck(part, pose, buffers, light, st.wreck(), du);
            else drawPart(part, pose, buffers, light, shade, du);
            if (moved) pose.popPose();
        }
    }

    /**
     * a part of a burnt-out wreck: the paint gone to soot black, scorched brown and rust in patches that follow the
     * metal (a smooth noise over the model's own coordinates, different for every wreck)
     */
    public static void drawWreck(Part part, PoseStack pose, MultiBufferSource buffers, int light, long seed, float du) {
        PoseStack.Pose p = pose.last();
        VertexConsumer vc = buffers.getBuffer(part.type());
        float[] v = part.verts(), n = part.normals(), ao = part.ao();
        double sx = (seed & 0xff) * 0.37, sz = ((seed >> 8) & 0xff) * 0.53;
        for (int q = 0; q < v.length / 20; q++) {
            for (int i = 0; i < 4; i++) {
                int o = q * 20 + i * 5, no = q * 12 + i * 3;
                double x = v[o] + sx, y = v[o + 1], z = v[o + 2] + sz;
                // two octaves of soft waves: where the fire burnt hottest (soot) and where the paint just blistered (rust)
                double burn = 0.5 + 0.25 * Math.sin(x * 1.3 + Math.sin(z * 0.9) * 1.7) * Math.cos(z * 1.1 + y * 0.8)
                        + 0.25 * Math.sin(x * 3.1 + z * 2.7 + y * 1.9);
                burn = Math.max(0, Math.min(1, burn + (y - 1.2) * 0.12));             // fire climbs: the top burns worst
                float a = ao == null ? 1 : ao[q * 4 + i];
                int r, g, b;
                if (burn > 0.62) { r = 34; g = 31; b = 29; }                          // soot
                else if (burn > 0.38) { r = 92; g = 62; b = 44; }                     // scorched paint
                else { r = 128; g = 72; b = 40; }                                     // rust
                vc.addVertex(p, v[o], v[o + 1], v[o + 2]).setColor((int) (r * a), (int) (g * a), (int) (b * a), 255).setUv(v[o + 3] + du, v[o + 4])
                        .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(p, n[no], n[no + 1], n[no + 2]);
            }
        }
    }

    /** one part's quads as they stand in the pose (shade: the vertex brightness 0-255, du: a texture scroll) */
    public static void drawPart(Part part, PoseStack pose, MultiBufferSource buffers, int light, int shade, float du) {
        PoseStack.Pose p = pose.last();
        VertexConsumer vc = buffers.getBuffer(part.type());
        float[] v = part.verts(), n = part.normals(), ao = part.ao();
        for (int q = 0; q < v.length / 20; q++) {
            for (int i = 0; i < 4; i++) {
                int o = q * 20 + i * 5, no = q * 12 + i * 3;
                int sh = ao == null ? shade : (int) (shade * ao[q * 4 + i]);
                vc.addVertex(p, v[o], v[o + 1], v[o + 2]).setColor(sh, sh, sh, 255).setUv(v[o + 3] + du, v[o + 4])
                        .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(p, n[no], n[no + 1], n[no + 2]);
            }
        }

    }

    private TrainModels() {}
}
