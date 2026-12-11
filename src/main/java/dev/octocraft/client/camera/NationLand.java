package dev.octocraft.client.camera;

import dev.octocraft.client.ClientState;
import dev.octocraft.client.ClientTowns;
import dev.octocraft.world.TownRecord;
import net.minecraft.client.Minecraft;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/** Client view of where the eagle view may look: the player's nation's land (and towns), plus a margin. */
public final class NationLand {
    /** chunks past the land (the server allows as many: EagleView.MARGIN) */
    public static final int MARGIN = 3;

    private NationLand() {}

    public static Set<UUID> mine(Minecraft mc) {
        Set<UUID> out = new HashSet<>();
        if (mc.player == null) return out;
        for (TownRecord t : ClientTowns.towns()) if (ClientTowns.ownsTown(mc.player.getUUID(), t)) out.add(t.nation());
        var n = ClientState.myNation();
        if (n != null) out.add(n.id);
        return out;
    }

    /** chunk (cx, cz) is within the margin of the nation's land or one of its towns */
    public static boolean near(Minecraft mc, int cx, int cz) {
        if (mc.level == null || mc.player == null) return false;
        Set<UUID> mine = mine(mc);
        if (mine.isEmpty()) return false;
        for (TownRecord t : ClientTowns.towns()) {
            if (!t.dimension().equals(mc.level.dimension()) || !mine.contains(t.nation())) continue;
            for (ChunkPos c : t.claims())
                if (Math.max(Math.abs(c.x - cx), Math.abs(c.z - cz)) <= MARGIN) return true;
        }
        if (mc.level.dimension() != Level.OVERWORLD) return false;
        var claims = ClientState.snapshot.claims;
        for (int dx = -MARGIN; dx <= MARGIN; dx++)
            for (int dz = -MARGIN; dz <= MARGIN; dz++)
                if (mine.contains(claims.get(ChunkPos.asLong(cx + dx, cz + dz)))) return true;
        return false;
    }
}
