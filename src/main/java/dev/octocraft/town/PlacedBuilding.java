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
    /** a finished building's blocks knocked out (by bombs, shells, tanks): template blocks that are now air or water.
     *  Above 0 the town's builders repair it, paying the missing share of its cost (TownService.repairStep). */
    public int damage;
    /** repair progress: the template step reached, the blocks put back so far, what the repair has used */
    public int repairStep, repaired;
    public final Map<String, Integer> repairPaid = new LinkedHashMap<>();
    /** an explosion went off nearby: look it over at the next second (not saved) */
    public boolean checkDamage;
    /** what the repair is doing, kept apart from the production status that's rewritten each second (not saved) */
    public String repairNote;

    /** its level ({@link Levels}: 1 by hand .. 4 assembly line), the one its builders are raising it to (0: none), their steps done
     *  and the supplies fitted */
    public int level = 1, levelTo, levelStep;
    public final Map<String, Integer> levelPaid = new LinkedHashMap<>();
    /** the level it works at right now (short of coal or power: one below), and seconds of coal left. The first is synced only. */
    public int working = 1;
    public double coal;
    /** a farm: seconds its fields still have fertiliser for ({@code coal} is then its tractor's petrol) */
    public double dressed;
    /** a ring fort: how far siege guns have broken it up (0 whole, 1 silenced), and its cupolas out of shells (war.Forts) */
    public double ruin;
    public boolean dry;

    /** being raised to the next level (damage is seen to first) */
    public boolean raising() { return complete && levelTo > level && damage <= 0; }

    /** being (or waiting to be) repaired */
    public boolean damaged() { return complete && damage > 0; }

    /** the materials the repair needs: the building's cost in proportion to the blocks knocked out */
    public Map<String, Integer> repairCost(Map<String, Integer> cost, int solid) {
        Map<String, Integer> m = new LinkedHashMap<>();
        cost.forEach((k, v) -> m.put(k, (int) Math.ceil(v * (double) damage / Math.max(1, solid))));
        return m;
    }
    /** Materials already delivered to the site, by item id string ("minecraft:bricks"). */
    public final Map<String, Integer> paid = new LinkedHashMap<>();
    /** Supplies the builders have fetched to the site and not used yet (supply id -> units). */
    public final Map<String, Integer> onSite = new LinkedHashMap<>();
    /** what an old save's input and output bins held (item key -> count): TownState.load puts it in the stockpile */
    final Map<String, Integer> oldBins = new LinkedHashMap<>();
    /** the owner stopped the building: its workers go to other jobs, its lines stand (saved) */
    public boolean paused;
    /** left out of the town's automation: its lines stay as the owner set them (saved) */
    public boolean noAuto;
    /** the owner's own name for it (C8), shown instead of the type's name; "" = none (saved) */
    public String name = "";
    /** construction or repair priority (C19): {@link Labour#HIGH}, {@link Labour#NORMAL} or {@link Labour#LOW} (saved) */
    public int priority;
    /** a town pathway was already queued for it when it was finished (TownPaths), so it isn't queued again (saved) */
    public boolean pathed;

    /** the custom name if it has one, else {@code typeName} */
    public String label(String typeName) { return name.isEmpty() ? typeName : name; }
    /** production: the round trip to the nearest store (seconds) and when it was worked out (TownState.clock). Not saved. */
    public double trip;
    public long tripAt = -1;
    /** A remote airfield or supply depot's own store, filled by convoy from its town ({@link dev.octocraft.logistics.Sites}). */
    public final Map<String, Integer> store = new LinkedHashMap<>();
    /** a remote site's standing levels set by its owner (item key -> count); missing items keep the default */
    public final Map<String, Integer> levels = new LinkedHashMap<>();
    /** a remote depot that holds only these items (empty: all it stocks); the others are kept at 0 and not delivered */
    public final java.util.Set<String> only = new java.util.LinkedHashSet<>();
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
        /** the owner's "stop at N in stock": the line stands while the stockpile holds this many of its product (0 = no cap) */
        public int cap;
        /** not saved: it stands because there is enough of its product in stock (its cap or the town's ledger) */
        public boolean held;
        /** set by the town's automation ({@link Automation}): what the owner had it make and its cap then, and what it is for */
        public boolean auto;
        public String own = "", why = "";
        public int ownCap;
        /** not saved: the automation wants its product, and when it last did */
        public boolean wanted;
        public long autoAt, setAt;
        /** not saved: how pressing that is (0: most) */
        public int rank;

        CompoundTag save() {
            CompoundTag t = new CompoundTag();
            t.putString("recipe", recipe);
            t.putDouble("cycle", cycle);
            t.putDouble("eff", efficiency);
            t.putInt("staffed", staffed);
            t.putString("status", status);
            if (cap > 0) t.putInt("cap", cap);
            if (auto) {
                t.putBoolean("auto", true);
                t.putString("own", own);
                t.putString("why", why);
                t.putInt("ownCap", ownCap);
            }
            return t;
        }

        static Line load(CompoundTag t) {
            Line l = new Line();
            l.recipe = t.getString("recipe");
            if (l.recipe.equals("gun_barrel")) l.recipe = "steel";        // gone (2026-12-16): the Krupp line casts steel instead
            l.cycle = t.getDouble("cycle");
            l.efficiency = t.contains("eff") ? t.getDouble("eff") : 1;
            l.staffed = t.getInt("staffed");
            l.status = t.getString("status");
            l.cap = t.getInt("cap");
            if (l.auto = t.getBoolean("auto")) {
                l.own = t.getString("own");
                l.why = t.getString("why");
                l.ownCap = t.getInt("ownCap");
            }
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

    /** what lay on the site when its builders last ran out of supplies (-1: they have what they need): not saved */
    public int waitedWith = -1;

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
        t.putInt("damage", damage);
        t.putInt("repairStep", repairStep);
        t.putInt("repaired", repaired);
        t.put("repairPaid", tagOf(repairPaid));
        if (level > 1 || levelTo > 0) {
            t.putInt("level", level);
            t.putInt("levelTo", levelTo);
            t.putInt("levelStep", levelStep);
            t.put("levelPaid", tagOf(levelPaid));
            t.putInt("working", working);
        }
        if (coal > 0) t.putDouble("coal", coal);
        if (dressed > 0) t.putDouble("dressed", dressed);
        if (ruin > 0) t.putDouble("ruin", ruin);
        CompoundTag p = new CompoundTag();
        paid.forEach(p::putInt);
        t.put("paid", p);
        t.put("onSite", tagOf(onSite));
        if (paused) t.putBoolean("paused", true);
        if (noAuto) t.putBoolean("noAuto", true);
        if (!name.isEmpty()) t.putString("name", name);
        if (priority != 0) t.putInt("prio", priority);
        t.putBoolean("pathed", pathed);
        t.put("store", tagOf(store));
        t.put("levels", tagOf(levels));
        if (!only.isEmpty()) t.putString("only", String.join(",", only));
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
        b.damage = t.getInt("damage");
        b.repairStep = t.getInt("repairStep");
        b.repaired = t.getInt("repaired");
        readInto(b.repairPaid, t.getCompound("repairPaid"));
        b.level = Math.max(1, Math.min(Levels.MAX, t.getInt("level")));
        b.levelTo = t.getInt("levelTo");
        b.levelStep = t.getInt("levelStep");
        readInto(b.levelPaid, t.getCompound("levelPaid"));
        b.working = Math.max(1, t.getInt("working"));
        b.coal = t.getDouble("coal");
        b.dressed = t.getDouble("dressed");
        b.ruin = t.getDouble("ruin");
        CompoundTag p = t.getCompound("paid");
        for (String k : p.getAllKeys()) b.paid.put(k, p.getInt(k));
        readInto(b.onSite, t.getCompound("onSite"));
        b.paused = t.getBoolean("paused");
        b.noAuto = t.getBoolean("noAuto");
        b.name = t.getString("name");
        b.priority = Math.max(-1, Math.min(1, t.getInt("prio")));
        // saves before 0.3: buildings already standing count as pathed, so loading never queues paths all over town
        b.pathed = t.contains("pathed") ? t.getBoolean("pathed") : t.getBoolean("complete");
        for (String bin : new String[]{"inBin", "outBin"}) {           // saves before 0.3
            CompoundTag c = t.getCompound(bin);
            for (String k : c.getAllKeys()) b.oldBins.merge(k, c.getInt(k), Integer::sum);
        }
        readInto(b.store, t.getCompound("store"));
        readInto(b.levels, t.getCompound("levels"));
        for (String k : t.getString("only").split(",")) if (!k.isBlank() && !TownState.gone(k)) b.only.add(k);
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
        for (String k : c.getAllKeys()) if (!TownState.gone(k)) m.put(k, c.getInt(k));
    }
}
