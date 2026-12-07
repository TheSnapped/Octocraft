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
     * one material's quads: per vertex x, y, z, u, v; per quad a normal (nx, ny, nz). anim: null, or the
     * animated group {kind (1 wheel, 2 leg, 3 screw), pivot x, pivot y, radius or phase}
     */
    public record Part(RenderType type, float[] verts, float[] normals, float[] anim) {}

    /** seat: where the driver model sits (x, y, z), or null */
    public record Model(String name, float length, List<Part> parts, String tender, float[] seat) {}

    private static final Map<String, Model> cache = new HashMap<>();
    private static final Model MISSING = new Model("missing", 0, List.of(), null, null);

    public static Model get(String name) {
        return cache.computeIfAbsent(name, TrainModels::load);
    }

    public static void clear() { cache.clear(); }

    private static Model load(String name) {
        ResourceLocation rl = Octocraft.id("train_models/" + name + ".json");
        var res = Minecraft.getInstance().getResourceManager().getResource(rl);
        if (res.isEmpty()) {
            Octocraft.LOGGER.warn("Train model {} not found", rl);
            return MISSING;
        }
        try (var reader = new InputStreamReader(res.get().open(), StandardCharsets.UTF_8)) {
            JsonObject o = JsonParser.parseReader(reader).getAsJsonObject();
            Map<String, List<float[]>> byMat = new LinkedHashMap<>();
            for (var qe : o.getAsJsonArray("quads")) {
                JsonObject q = qe.getAsJsonObject();
                JsonArray v = q.getAsJsonArray("v"), uv = q.getAsJsonArray("uv");
                float[] quad = new float[20];
                for (int i = 0; i < 4; i++) {
                    quad[i * 5] = v.get(i * 3).getAsFloat();
                    quad[i * 5 + 1] = v.get(i * 3 + 1).getAsFloat();
                    quad[i * 5 + 2] = v.get(i * 3 + 2).getAsFloat();
                    quad[i * 5 + 3] = uv.get(i * 2).getAsFloat();
                    quad[i * 5 + 4] = uv.get(i * 2 + 1).getAsFloat();
                }
                String key = q.get("m").getAsString();
                if (q.has("g")) {
                    JsonArray g = q.getAsJsonArray("g");
                    key += "|" + g.get(0).getAsString() + "|" + g.get(1).getAsFloat() + "|" + g.get(2).getAsFloat() + "|" + g.get(3).getAsFloat();
                }
                byMat.computeIfAbsent(key, k -> new ArrayList<>()).add(quad);
            }
            List<Part> parts = new ArrayList<>();
            byMat.forEach((key, quads) -> {
                String[] k = key.split("\\|");
                String mat = k[0];
                float[] anim = k.length < 5 ? null
                        : new float[] {k[1].equals("w") ? 1 : k[1].equals("p") ? 3 : 2, Float.parseFloat(k[2]), Float.parseFloat(k[3]), Float.parseFloat(k[4])};
                float[] verts = new float[quads.size() * 20], normals = new float[quads.size() * 3];
                for (int i = 0; i < quads.size(); i++) {
                    float[] q = quads.get(i);
                    System.arraycopy(q, 0, verts, i * 20, 20);
                    float[] n = normal(q);
                    System.arraycopy(n, 0, normals, i * 3, 3);
                }
                parts.add(new Part(RenderType.entityCutoutNoCull(Octocraft.id("textures/train/" + mat + ".png")), verts, normals, anim));
            });
            String tender = o.has("tender") && !o.get("tender").isJsonNull() ? o.get("tender").getAsString() : null;
            float[] seat = null;
            if (o.has("seat")) {
                JsonArray a = o.getAsJsonArray("seat");
                seat = new float[] {a.get(0).getAsFloat(), a.get(1).getAsFloat(), a.get(2).getAsFloat()};
            }
            return new Model(name, o.get("length").getAsFloat(), parts, tender, seat);
        } catch (Exception e) {
            Octocraft.LOGGER.warn("Train model {} unreadable: {}", rl, e.toString());
            return MISSING;
        }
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
        render(m, pose, buffers, light, 0, 255);
    }

    /** one stride of a horse's trot, in metres */
    public static final double STRIDE = 2.6;

    /**
     * draws the model at the pose's origin after driving {@code travel} metres: wheels turned by travel / radius,
     * legs swung in a trot. shade: 255 normal, lower for a burnt-out wreck.
     */
    public static void render(Model m, PoseStack pose, MultiBufferSource buffers, int light, double travel, int shade) {
        for (Part part : m.parts()) {
            float[] a = part.anim();
            if (a != null) {
                pose.pushPose();
                pose.translate(a[1], a[2], 0);
                if (a[0] == 3) {                                 // a ship's screw: turns about the shaft (x), value = rad per metre
                    pose.mulPose(com.mojang.math.Axis.XP.rotation((float) (travel * a[3] % (Math.PI * 2))));
                } else {
                    double angle = a[0] == 1 ? -travel / Math.max(0.05, a[3])
                            : Math.sin(travel * 2 * Math.PI / STRIDE + a[3]) * 0.45;
                    pose.mulPose(com.mojang.math.Axis.ZP.rotation((float) angle));
                }
                pose.translate(-a[1], -a[2], 0);
            }
            PoseStack.Pose p = pose.last();
            VertexConsumer vc = buffers.getBuffer(part.type());
            float[] v = part.verts(), n = part.normals();
            for (int q = 0; q < n.length / 3; q++) {
                for (int i = 0; i < 4; i++) {
                    int o = q * 20 + i * 5;
                    vc.addVertex(p, v[o], v[o + 1], v[o + 2]).setColor(shade, shade, shade, 255).setUv(v[o + 3], v[o + 4])
                            .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(p, n[q * 3], n[q * 3 + 1], n[q * 3 + 2]);
                }
            }
            if (a != null) pose.popPose();
        }
    }

    private TrainModels() {}
}
