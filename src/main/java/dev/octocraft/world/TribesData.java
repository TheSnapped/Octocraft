package dev.octocraft.world;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

/**
 * The natives' own state, saved with the world (data/octocraft_tribes.dat; server only, never synced): grievances, the
 * wars they started and when, villages that couldn't be built, villages taken, the warriors each village has left and
 * who holds a village. Before 2026-12-13 the first three lived in static maps and were lost on every restart.
 * Village keys are "people/village name"; grievance and war keys "tribe nation>other nation".
 * <p>0.3 diplomacy (Q2, diplo.NativeDiplomacy), all keyed "tribe nation>other nation" and absent from older saves
 * (empty maps): goodwill, truces, when any war began, gifts given during a war, the last encroachment and the
 * people's last answer.
 */
public final class TribesData extends SavedData {
    private static final SavedData.Factory<TribesData> FACTORY = new SavedData.Factory<>(TribesData::new, TribesData::load);

    /** grievance points per (people, foreign nation) */
    public final Map<String, Integer> grievance = new HashMap<>();
    /** the game time each war the people started began */
    public final Map<String, Long> warSince = new HashMap<>();
    /** villages that could not be built (open sea, too near a town), and when: tried again after a while */
    public final Map<String, Long> failed = new HashMap<>();
    /** villages taken, and by which nation */
    public final Map<String, UUID> taken = new HashMap<>();
    /** warriors a village has left (absent = full strength) */
    public final Map<String, Integer> warriors = new HashMap<>();
    /** since when an enemy has held a village with no warriors left */
    public final Map<String, Long> holding = new HashMap<>();
    /** goodwill toward a nation: up with gifts, down with war; drifts back to 0 */
    public final Map<String, Integer> goodwill = new HashMap<>();
    /** a truce after a peace, until this game time: grievance can't lead to war */
    public final Map<String, Long> truce = new HashMap<>();
    /** the game time any war between them began (whoever started it) */
    public final Map<String, Long> warBegan = new HashMap<>();
    /** gift points given during the current war */
    public final Map<String, Integer> gifted = new HashMap<>();
    /** the game time of the last encroachment (a town or claims on or near their land) */
    public final Map<String, Long> encroached = new HashMap<>();
    /** the people's last answer to an offer or gift, with its reason */
    public final Map<String, String> replies = new HashMap<>();
    /** captives bought from the people (BondedTrade): purchases made, which raise their price. Absent in older saves */
    public final Map<String, Integer> purchases = new HashMap<>();

    /** homeland chunks a people handed over in a peace or to a demand (no grievance for holding them) */
    public final it.unimi.dsi.fastutil.longs.LongOpenHashSet ceded = new it.unimi.dsi.fastutil.longs.LongOpenHashSet();

    /** villages taken before they were ever built, and the nation they belong to: built there as its towns (Tribes#owed) */
    public final Map<String, UUID> owed = new HashMap<>();
    /** the villages taken before conquest handed them over were given to their takers, once */
    public boolean handedOver;

    /** every war between natives and other nations ended once, when their wars of their own were taken out (0.3.3) */
    public boolean whitePeace;

    public static TribesData get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(FACTORY, "octocraft_tribes");
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        CompoundTag g = new CompoundTag();
        grievance.forEach(g::putInt);
        tag.put("grievance", g);
        CompoundTag w = new CompoundTag();
        warSince.forEach(w::putLong);
        tag.put("warSince", w);
        CompoundTag f = new CompoundTag();
        failed.forEach(f::putLong);
        tag.put("failed", f);
        CompoundTag t = new CompoundTag();
        taken.forEach(t::putUUID);
        tag.put("taken", t);
        CompoundTag m = new CompoundTag();
        warriors.forEach(m::putInt);
        tag.put("warriors", m);
        CompoundTag h = new CompoundTag();
        holding.forEach(h::putLong);
        tag.put("holding", h);
        CompoundTag gw = new CompoundTag();
        goodwill.forEach(gw::putInt);
        tag.put("goodwill", gw);
        CompoundTag tr = new CompoundTag();
        truce.forEach(tr::putLong);
        tag.put("truce", tr);
        CompoundTag wb = new CompoundTag();
        warBegan.forEach(wb::putLong);
        tag.put("warBegan", wb);
        CompoundTag gf = new CompoundTag();
        gifted.forEach(gf::putInt);
        tag.put("gifted", gf);
        CompoundTag en = new CompoundTag();
        encroached.forEach(en::putLong);
        tag.put("encroached", en);
        CompoundTag rp = new CompoundTag();
        replies.forEach(rp::putString);
        tag.put("replies", rp);
        CompoundTag pu = new CompoundTag();
        purchases.forEach(pu::putInt);
        tag.put("purchases", pu);
        tag.putLongArray("ceded", ceded.toLongArray());
        CompoundTag ow = new CompoundTag();
        owed.forEach(ow::putUUID);
        tag.put("owed", ow);
        tag.putBoolean("handedOver", handedOver);
        tag.putBoolean("whitePeace", whitePeace);
        return tag;
    }

    private static TribesData load(CompoundTag tag, HolderLookup.Provider registries) {
        TribesData d = new TribesData();
        CompoundTag g = tag.getCompound("grievance");
        for (String k : g.getAllKeys()) d.grievance.put(k, g.getInt(k));
        CompoundTag w = tag.getCompound("warSince");
        for (String k : w.getAllKeys()) d.warSince.put(k, w.getLong(k));
        CompoundTag f = tag.getCompound("failed");
        for (String k : f.getAllKeys()) d.failed.put(k, f.getLong(k));
        CompoundTag t = tag.getCompound("taken");
        for (String k : t.getAllKeys()) if (t.hasUUID(k)) d.taken.put(k, t.getUUID(k));
        CompoundTag m = tag.getCompound("warriors");
        for (String k : m.getAllKeys()) d.warriors.put(k, m.getInt(k));
        CompoundTag h = tag.getCompound("holding");
        for (String k : h.getAllKeys()) d.holding.put(k, h.getLong(k));
        // 0.3 diplomacy: missing in older saves (getCompound gives an empty tag)
        CompoundTag gw = tag.getCompound("goodwill");
        for (String k : gw.getAllKeys()) d.goodwill.put(k, gw.getInt(k));
        CompoundTag tr = tag.getCompound("truce");
        for (String k : tr.getAllKeys()) d.truce.put(k, tr.getLong(k));
        CompoundTag wb = tag.getCompound("warBegan");
        for (String k : wb.getAllKeys()) d.warBegan.put(k, wb.getLong(k));
        CompoundTag gf = tag.getCompound("gifted");
        for (String k : gf.getAllKeys()) d.gifted.put(k, gf.getInt(k));
        CompoundTag en = tag.getCompound("encroached");
        for (String k : en.getAllKeys()) d.encroached.put(k, en.getLong(k));
        CompoundTag rp = tag.getCompound("replies");
        for (String k : rp.getAllKeys()) d.replies.put(k, rp.getString(k));
        CompoundTag pu = tag.getCompound("purchases");
        for (String k : pu.getAllKeys()) d.purchases.put(k, pu.getInt(k));
        for (long c : tag.getLongArray("ceded")) d.ceded.add(c);
        CompoundTag ow = tag.getCompound("owed");
        for (String k : ow.getAllKeys()) if (ow.hasUUID(k)) d.owed.put(k, ow.getUUID(k));
        d.handedOver = tag.getBoolean("handedOver");
        d.whitePeace = tag.getBoolean("whitePeace");
        return d;
    }

    /** devtest: the whole state through a save and a load */
    public static TribesData roundTrip(TribesData d, HolderLookup.Provider registries) {
        return load(d.save(new CompoundTag(), registries), registries);
    }

    /** devtest: load from a saved tag (an old save's, say) */
    public static TribesData read(CompoundTag tag, HolderLookup.Provider registries) {
        return load(tag, registries);
    }
}
