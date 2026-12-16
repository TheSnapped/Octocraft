package dev.octocraft.client;

import dev.octocraft.network.BuildingTypesPayload;
import dev.octocraft.network.TownNoticePayload;
import dev.octocraft.network.TownStatePayload;
import dev.octocraft.network.TownsSyncPayload;
import dev.octocraft.town.BuildingTypes;
import dev.octocraft.town.TownState;
import dev.octocraft.world.TownRecord;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** Client copy of the synced town data. */
public final class ClientTowns {
    private static List<TownRecord> towns = List.of();
    private static final Map<UUID, TownState> states = new HashMap<>();
    public static String notice = "";
    public static long noticeTime;

    public static List<TownRecord> towns() { return towns; }

    public static Optional<TownRecord> town(UUID id) {
        return towns.stream().filter(t -> t.id().equals(id)).findFirst();
    }

    /** City-builder state of a town the player manages (null until the first sync). */
    public static TownState state(UUID town) { return states.get(town); }

    /** The player's own town nearest to {@code pos}. */
    public static Optional<TownRecord> myNearestTown(UUID player, BlockPos pos) {
        TownRecord best = null;
        double bd = Double.MAX_VALUE;
        for (TownRecord t : towns) {
            if (!ownsTown(player, t)) continue;
            double d = t.centre().distSqr(pos);
            if (d < bd) {
                bd = d;
                best = t;
            }
        }
        return Optional.ofNullable(best);
    }

    /** the player's nation (or the player, for towns from before nations) owns the town */
    public static boolean ownsTown(UUID player, TownRecord t) {
        if (t.nation() == null) return false;
        if (t.nation().equals(player)) return true;
        var n = ClientState.myNation();
        return n != null && t.nation().equals(n.id);
    }

    public static void onTowns(TownsSyncPayload p) { towns = new ArrayList<>(p.towns()); }

    public static void onBuildingTypes(BuildingTypesPayload p) { BuildingTypes.acceptOnClient(p.types()); }

    public static void onTownState(TownStatePayload p) {
        if (TownState.registries == null && Minecraft.getInstance().level != null)
            TownState.registries = Minecraft.getInstance().level.registryAccess();
        TownState s = TownState.fromClient(p.data());
        TownState old = states.get(s.town);
        if (!s.hasLedger && old != null) s.ledger.putAll(old.ledger);     // the ledger comes every few seconds only
        states.put(s.town, s);
        // screens showing town toggles (Logistics auto-supply) rebuild when one changes
        if (old == null || old.autoSupply != s.autoSupply || old.autoTerminal != s.autoTerminal
                || !java.util.Objects.equals(old.autoFrom, s.autoFrom) || !old.autoNote.equals(s.autoNote)) ClientState.version++;
    }

    public static void onNotice(TownNoticePayload p) {
        notice = p.text();
        noticeTime = Minecraft.getInstance().level != null ? Minecraft.getInstance().level.getGameTime() : 0;
    }

    public static void clear() {
        towns = List.of();
        states.clear();
    }

    private ClientTowns() {}
}
