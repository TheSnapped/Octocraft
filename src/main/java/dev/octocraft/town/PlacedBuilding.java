package dev.octocraft.town;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Rotation;

import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** One building of a town: a construction site until {@link #complete}, then a working building. */
public final class PlacedBuilding {
    public final int id;
    public final ResourceLocation type;
    public final BlockPos origin;
    public final Rotation rotation;
    /** Town style this building was placed in (picks its template). */
    public final String style;
    /** Which of the style's designs (0 = first). */
    public final int variant;
    /** Next build step (index into the template's build order). */
    public int step;
    /** Solid blocks placed so far (progress = placed / template.solidCount). */
    public int placed;
    public boolean complete;
    /** Materials already delivered to the site, by item id string ("minecraft:bricks"). */
    public final Map<String, Integer> paid = new LinkedHashMap<>();
    /** Supplies haulers have brought to the site and builders haven't used yet (supply id -> units). */
    public final Map<String, Integer> onSite = new LinkedHashMap<>();
    /** Production: inputs delivered and waiting, outputs made and waiting for haulers (item key -> count). */
    public final Map<String, Integer> inBin = new LinkedHashMap<>(), outBin = new LinkedHashMap<>();
    /** A remote airfield or supply depot's own store, filled by convoy from its town ({@link dev.octocraft.logistics.Sites}). */
    public final Map<String, Integer> store = new LinkedHashMap<>();
    /** Housing: citizens living here (computed, also synced). */
    public int residents;
    /** Production lines (one for a fixed recipe; see BuildingType.Production). */
    public final List<Line> lines = new ArrayList<>();
    /** Workers assigned this second (computed, also synced). */
    public int staffed;
    /** Production: some line's last cycle had its inputs (power stations supply power only while fuelled). Not saved. */
    public boolean running;

    /** One production line: what it makes and how far along it is. */
    public static final class Line {
        /** recipe id ("" = idle on a selectable factory, or the fixed recipe) */
        public String recipe = "";
        /** progress of the current cycle, 0..1 */
        public double cycle;
        /** 0.25..1: output share while the line is still retooling (always 1 for fixed recipes) */
        public double efficiency = 1;
        /** workers on this line this second, and its status line (computed, also synced) */
        public int staffed;
        public String status = "";
        /** not saved: the last cycle had its inputs */
        public boolean running;

        CompoundTag save() {
            CompoundTag t = new CompoundTag();
            t.putString("recipe", recipe);
            t.putDouble("cycle", cycle);
            t.putDouble("eff", efficiency);
            t.putInt("staffed", staffed);
            t.putString("status", status);
            return t;
        }

        static Line load(CompoundTag t) {
            Line l = new Line();
            l.recipe = t.getString("recipe");
            l.cycle = t.getDouble("cycle");
            l.efficiency = t.contains("eff") ? t.getDouble("eff") : 1;
            l.staffed = t.getInt("staffed");
            l.status = t.getString("status");
            return l;
        }
    }

    /** line {@code i}, created (idle) if it doesn't exist yet */
    public Line line(int i) {
        while (lines.size() <= i) lines.add(new Line());
        return lines.get(i);
    }
    /** Short status line for the UI ("Building", "Waiting for Bricks", "Missing inputs"...). */
    public String status = "";

    public PlacedBuilding(int id, ResourceLocation type, BlockPos origin, Rotation rotation, String style, int variant) {
        this.id = id;
        this.type = type;
        this.origin = origin;
        this.rotation = rotation;
        this.style = style;
        this.variant = variant;
    }

    public BuildingTemplate template(BuildingTypes.Entry e) { return e.template(style, variant); }

    public CompoundTag save() {
        CompoundTag t = new CompoundTag();
        t.putInt("id", id);
        t.putString("type", type.toString());
        t.putLong("origin", origin.asLong());
        t.putInt("rot", rotation.ordinal());
        t.putString("style", style);
        t.putInt("variant", variant);
        t.putInt("step", step);
        t.putInt("placed", placed);
        t.putBoolean("complete", complete);
        CompoundTag p = new CompoundTag();
        paid.forEach(p::putInt);
        t.put("paid", p);
        t.put("onSite", tagOf(onSite));
        t.put("inBin", tagOf(inBin));
        t.put("outBin", tagOf(outBin));
        t.put("store", tagOf(store));
        t.putInt("residents", residents);
        ListTag ls = new ListTag();
        for (Line l : lines) ls.add(l.save());
        t.put("lines", ls);
        t.putInt("staffed", staffed);
        t.putString("status", status);
        return t;
    }

    public static PlacedBuilding load(CompoundTag t) {
        PlacedBuilding b = new PlacedBuilding(t.getInt("id"), ResourceLocation.parse(t.getString("type")),
                BlockPos.of(t.getLong("origin")), Rotation.values()[t.getInt("rot")], t.getString("style"), t.getInt("variant"));
        b.step = t.getInt("step");
        b.placed = t.getInt("placed");
        b.complete = t.getBoolean("complete");
        CompoundTag p = t.getCompound("paid");
        for (String k : p.getAllKeys()) b.paid.put(k, p.getInt(k));
        readInto(b.onSite, t.getCompound("onSite"));
        readInto(b.inBin, t.getCompound("inBin"));
        readInto(b.outBin, t.getCompound("outBin"));
        readInto(b.store, t.getCompound("store"));
        b.residents = t.getInt("residents");
        for (Tag x : t.getList("lines", Tag.TAG_COMPOUND)) b.lines.add(Line.load((CompoundTag) x));
        if (b.lines.isEmpty() && t.contains("cycle")) b.line(0).cycle = t.getDouble("cycle");   // saves before lines
        b.staffed = t.getInt("staffed");
        b.status = t.getString("status");
        return b;
    }

    private static CompoundTag tagOf(Map<String, Integer> m) {
        CompoundTag c = new CompoundTag();
        m.forEach(c::putInt);
        return c;
    }

    private static void readInto(Map<String, Integer> m, CompoundTag c) {
        for (String k : c.getAllKeys()) m.put(k, c.getInt(k));
    }
}
