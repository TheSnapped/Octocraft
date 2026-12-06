package dev.octocraft.client;

import dev.octocraft.world.Nation;
import dev.octocraft.world.WorldSnapshot;
import java.util.Objects;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;

/**
 * Shows a title when the player crosses into another nation's territory (or back into unclaimed land), coloured
 * with the nation's map colour and subtitled with your relation to it. Purely client-side: it reads the synced
 * claims, so it costs the server nothing.
 */
public final class BorderNotifier {
    private static UUID lastOwner;
    private static boolean known;

    private BorderNotifier() {}

    public static void tick() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null || mc.level.dimension() != Level.OVERWORLD) {
            known = false;
            return;
        }
        WorldSnapshot s = ClientState.snapshot;
        UUID owner = s.claims.get(ChunkPos.asLong(mc.player.chunkPosition().x, mc.player.chunkPosition().z));
        if (known && Objects.equals(owner, lastOwner)) return;
        boolean first = !known;
        known = true;
        lastOwner = owner;
        if (first) return;                         // don't announce where you log in

        Nation n = owner == null ? null : s.nations.get(owner);
        Nation mine = ClientState.myNation();
        Component title, subtitle;
        if (n == null) {
            title = Component.translatable("border.octocraft.unclaimed").withStyle(Style.EMPTY.withColor(0xC8C8C8));
            subtitle = Component.translatable("border.octocraft.unclaimed_sub");
        } else {
            title = Component.literal(n.name).withStyle(Style.EMPTY.withColor(n.colour).withBold(true));
            String rel = mine == null ? "foreign"
                    : mine.id.equals(n.id) ? "home"
                    : s.relation(mine.id, n.id).name().toLowerCase();
            subtitle = Component.translatable("border.octocraft." + rel)
                    .withStyle(Style.EMPTY.withColor(MapOverlayRenderer.relationColour(s, mine, n)));
        }
        mc.gui.setTimes(5, 40, 15);
        mc.gui.setSubtitle(subtitle);
        mc.gui.setTitle(title);
    }

    public static void reset() {
        known = false;
        lastOwner = null;
    }
}
