package dev.octocraft.world.diplo;

import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.nbt.CompoundTag;

/**
 * A subject's tribute (C30), set by the overlord within bounds and carried by a locked supply line from the subject's
 * best town to the overlord's nearest ({@link TributeService}). Either a share of what the subject's towns produced the
 * day before ({@link #share} percent), or a fixed list of goods per day ({@link #goods}). What didn't arrive is
 * recorded: each short day lowers relations (shown as {@link #desire}, the subject's desire for independence).
 */
public final class Tribute {
    /** bounds the overlord sets within */
    public static final int MIN_SHARE = 1, MAX_SHARE = 25, MAX_KINDS = 8, FIXED_PER_TOWN = 64, FIXED_MIN = 64, FIXED_MAX = 1024;
    /** independence desire: up by up to {@link #DESIRE_PER_SHORT_DAY} for a day's whole tribute missing, down by {@link #DESIRE_PAID_DAY} for a day paid */
    public static final int DESIRE_PER_SHORT_DAY = 20, DESIRE_PAID_DAY = 5, DESIRE_MAX = 100;

    /** 0: fixed goods per day; 1-25: percent of yesterday's production */
    public int share;
    /** item id -> amount per day (fixed); for a share, what yesterday's production made due today */
    public final Map<String, Integer> goods = new LinkedHashMap<>();
    /** the supply line that carries it (SupplyLine#id), 0 while none could be set up */
    public int line;
    /** why there's no line, or "" */
    public String problem = "";
    /** last day settled: what was due, what went, and the running totals */
    public int lastDue, lastSent, shortDays, shortTotal, paidTotal;
    /** the subject's desire for independence, 0-100, from shortfalls (and the strain of paying) */
    public int desire;

    public boolean isShare() { return share > 0; }

    /** fixed tribute's upper bound for a subject with this many towns */
    public static int maxFixed(int towns) {
        return Math.max(FIXED_MIN, Math.min(FIXED_MAX, FIXED_PER_TOWN * towns));
    }

    /** "12% of yesterday's production" or "40 iron ingot, 20 coal a day" */
    public String describe() {
        if (isShare()) return share + "% of yesterday's production";
        StringBuilder b = new StringBuilder();
        goods.forEach((k, v) -> b.append(b.length() == 0 ? "" : ", ").append(v).append(' ').append(k.replaceAll(".*:", "").replace('_', ' ')));
        return b.append(" a day").toString();
    }

    public int perDay() {
        return goods.values().stream().mapToInt(Integer::intValue).sum();
    }

    public CompoundTag toTag() {
        CompoundTag t = new CompoundTag();
        t.putInt("share", share);
        CompoundTag g = new CompoundTag();
        goods.forEach(g::putInt);
        t.put("goods", g);
        t.putInt("line", line);
        t.putString("problem", problem);
        t.putInt("lastDue", lastDue);
        t.putInt("lastSent", lastSent);
        t.putInt("shortDays", shortDays);
        t.putInt("shortTotal", shortTotal);
        t.putInt("paidTotal", paidTotal);
        t.putInt("desire", desire);
        return t;
    }

    public static Tribute fromTag(CompoundTag t) {
        Tribute r = new Tribute();
        r.share = t.getInt("share");
        CompoundTag g = t.getCompound("goods");
        for (String k : g.getAllKeys()) r.goods.put(k, g.getInt(k));
        r.line = t.getInt("line");
        r.problem = t.getString("problem");
        r.lastDue = t.getInt("lastDue");
        r.lastSent = t.getInt("lastSent");
        r.shortDays = t.getInt("shortDays");
        r.shortTotal = t.getInt("shortTotal");
        r.paidTotal = t.getInt("paidTotal");
        r.desire = t.getInt("desire");
        return r;
    }
}
