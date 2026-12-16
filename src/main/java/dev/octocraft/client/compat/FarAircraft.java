package dev.octocraft.client.compat;

import com.seibel.distanthorizons.api.DhApi;
import com.seibel.distanthorizons.api.enums.rendering.EDhApiBlockMaterial;
import com.seibel.distanthorizons.api.interfaces.render.IDhApiRenderableBoxGroup;
import com.seibel.distanthorizons.api.objects.math.DhApiVec3d;
import com.seibel.distanthorizons.api.objects.render.DhApiRenderableBox;
import dev.octocraft.Octocraft;
import dev.octocraft.client.army.ClientArmy;
import net.minecraft.client.Minecraft;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;

import java.awt.Color;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Air wings beyond the range where their aircraft are real entities, drawn in Distant Horizons' far view: each wing
 * in the air that you can see (your own, your allies', enemies spotted over your land or near your forces) shows as a
 * formation of small aircraft silhouettes at its height, gliding between the server's updates, so a bomber stream
 * can be watched coming from kilometres off. Boxes only (DH draws axis-aligned boxes): a fuselage, a wing and a
 * tailplane, laid along whichever axis the wing's heading is closer to.
 */
public final class FarAircraft {
    private FarAircraft() {}

    /** blocks: nearer than this the wing's aircraft are entities (WingVisuals) and drawn as such */
    public static double NEAR = 200, FAR = 6000;
    /** at most this many silhouettes a wing */
    public static int MAX_SHOWN = 12;
    /** wings added by the devtest, drawn as if the server had sent them */
    public static final net.minecraft.nbt.ListTag TEST = new net.minecraft.nbt.ListTag();

    public static void init() {
        if (!ModList.get().isLoaded("distanthorizons")) return;
        NeoForge.EVENT_BUS.addListener((ClientTickEvent.Post e) -> {
            try { Hook.tick(); } catch (Throwable t) { Hook.fail(t); }
        });
    }

    /** kept apart so nothing of DH's is loaded when it is missing */
    private static final class Hook {
        private static final Map<String, Shown> SHOWN = new HashMap<>();
        private static boolean failed;

        private static final class Shown {
            IDhApiRenderableBoxGroup group;
            double px, pz, tx, tz, y;
            long at;
            int planes;
            boolean alongX;
        }

        static void fail(Throwable t) {
            if (!failed) Octocraft.LOGGER.warn("Far aircraft disabled: {}", t.toString());
            failed = true;
        }

        static void tick() {
            if (failed) return;
            Minecraft mc = Minecraft.getInstance();
            if (mc.level == null || mc.player == null || DhApi.Delayed.worldProxy == null || DhApi.Delayed.customRenderObjectFactory == null) {
                clear();
                return;
            }
            var lvl = DhApi.Delayed.worldProxy.getSinglePlayerLevel();
            if (lvl == null) return;
            var reg = lvl.getRenderRegister();
            long now = mc.level.getGameTime();
            Set<String> seen = new HashSet<>();
            List<Tag> wings = new ArrayList<>(ClientArmy.air);
            wings.addAll(TEST);
            for (Tag e : wings) {
                CompoundTag t = (CompoundTag) e;
                String st = t.getString("status");
                if (!(st.equals("EN_ROUTE") || st.equals("ON_STATION") || st.equals("RETURNING") || st.equals("TAKING_OFF"))) continue;
                double x = t.getDouble("x"), z = t.getDouble("z");
                double d = Math.hypot(x - mc.player.getX(), z - mc.player.getZ());
                if (d < NEAR || d > FAR) continue;
                String id = t.getString("id");
                seen.add(id);
                String cls = t.getString("cls").toLowerCase();
                boolean big = cls.contains("bomb");
                int planes = Math.max(1, Math.min(MAX_SHOWN, t.getInt("planes")));
                float h = t.getFloat("h");
                double fx = -Math.sin(Math.toRadians(h)), fz = Math.cos(Math.toRadians(h));
                boolean alongX = Math.abs(fx) > Math.abs(fz);
                Shown s = SHOWN.get(id);
                if (s == null || s.planes != planes || s.alongX != alongX) {
                    if (s != null) reg.remove(s.group.getId());
                    s = new Shown();
                    s.px = s.tx = x;
                    s.pz = s.tz = z;
                    s.y = big ? 150 : 130;
                    s.planes = planes;
                    s.alongX = alongX;
                    s.group = DhApi.Delayed.customRenderObjectFactory.createRelativePositionedGroup(
                            "octocraft:far_wing_" + id, new DhApiVec3d(x, s.y, z), formation(planes, big, alongX, (alongX ? fx : fz) < 0 ? -1 : 1));
                    s.group.setSsaoEnabled(false);
                    reg.add(s.group);
                    SHOWN.put(id, s);
                } else if (s.tx != x || s.tz != z) {                   // a new position: glide from where it's drawn now
                    double k = Math.min(1, (now - s.at) / 20.0);
                    s.px = s.px + (s.tx - s.px) * k;
                    s.pz = s.pz + (s.tz - s.pz) * k;
                    s.tx = x;
                    s.tz = z;
                    s.at = now;
                }
                double k = Math.min(1, (now - s.at) / 20.0);
                s.group.setOriginBlockPos(new DhApiVec3d(s.px + (s.tx - s.px) * k, s.y, s.pz + (s.tz - s.pz) * k));
            }
            for (var it = SHOWN.entrySet().iterator(); it.hasNext(); ) {
                var e = it.next();
                if (seen.contains(e.getKey())) continue;
                reg.remove(e.getValue().group.getId());
                it.remove();
            }
        }

        static void clear() {
            if (SHOWN.isEmpty()) return;
            try {
                var lvl = DhApi.Delayed.worldProxy == null ? null : DhApi.Delayed.worldProxy.getSinglePlayerLevel();
                if (lvl != null) for (Shown s : SHOWN.values()) lvl.getRenderRegister().remove(s.group.getId());
            } catch (Throwable ignored) {}
            SHOWN.clear();
        }

        /** a V of aircraft about the origin: fuselage, wing and tailplane boxes, nose toward +axis (dir) */
        static List<DhApiRenderableBox> formation(int n, boolean big, boolean alongX, int dir) {
            List<DhApiRenderableBox> out = new ArrayList<>();
            double len = big ? 15 : 7, span = big ? 26 : 10, gap = big ? 40 : 22;
            Color body = new Color(120, 112, 84);
            for (int i = 0; i < n; i++) {
                int rank = (i + 1) / 2, side = i % 2 == 0 ? 1 : -1;
                double along = -rank * gap * 0.8 * dir, across = rank * gap * side, up = rank * 2.0;
                // two wings, one over the other: fuselage, wing (a third back from the nose), tailplane
                out.add(box(alongX, along - len / 2, along + len / 2, across - 0.9, across + 0.9, up - 0.9, up + 0.9, body));
                double wx = along + dir * len * 0.15;
                out.add(box(alongX, wx - (big ? 2.5 : 1.2), wx + (big ? 2.5 : 1.2), across - span / 2, across + span / 2, up - 0.9, up - 0.6, body));
                out.add(box(alongX, wx - (big ? 2.5 : 1.2), wx + (big ? 2.5 : 1.2), across - span / 2, across + span / 2, up + 1.2, up + 1.5, body));
                double tx = along - dir * len * 0.45;
                out.add(box(alongX, tx - 1, tx + 1, across - span * 0.18, across + span * 0.18, up, up + 0.4, body));
            }
            return out;
        }

        /** a box given along / across the flight and up, turned onto the world axes */
        static DhApiRenderableBox box(boolean alongX, double a0, double a1, double c0, double c1, double y0, double y1, Color c) {
            DhApiVec3d lo = alongX ? new DhApiVec3d(a0, y0, c0) : new DhApiVec3d(c0, y0, a0);
            DhApiVec3d hi = alongX ? new DhApiVec3d(a1, y1, c1) : new DhApiVec3d(c1, y1, a1);
            return new DhApiRenderableBox(lo, hi, c, EDhApiBlockMaterial.METAL);
        }
    }
}
