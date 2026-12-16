package dev.octocraft.client;

import dev.octocraft.world.Nation;
import dev.octocraft.world.WorldSnapshot;
import java.util.ArrayDeque;
import java.util.Deque;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

/** The client's copy of the political state (from the server) plus recent feedback messages for the map HUD. */
public final class ClientState {
    public static WorldSnapshot snapshot = new WorldSnapshot();
    /** bumped on every sync so screens know to rebuild */
    public static int version;

    private static java.util.Map<java.util.UUID, Integer> chunks = java.util.Map.of();
    private static int chunksOf = -1;

    /** a nation's chunks, counted once for each state the server sends */
    public static int claimCount(java.util.UUID nation) {
        if (chunksOf != version) {
            chunks = snapshot.claimCounts();
            chunksOf = version;
        }
        return chunks.getOrDefault(nation, 0);
    }

    public record Message(Component text, long until) {}
    public static final Deque<Message> messages = new ArrayDeque<>();

    private ClientState() {}

    private static final java.util.Set<java.util.UUID> seenOffers = new java.util.HashSet<>();

    public static void apply(WorldSnapshot s) {
        snapshot = s;
        version++;
        var level = Minecraft.getInstance().level;
        dev.octocraft.world.season.Calendar.use(s);
        if (level != null) dev.octocraft.town.Deposits.year = dev.octocraft.world.season.Calendar.of(level.getDayTime()).year();
        Nation mine = myNation();
        if (mine == null) return;
        for (dev.octocraft.world.diplo.Offer o : s.offers) {
            if (!o.to().equals(mine.id) || !seenOffers.add(o.id())) continue;
            Nation from = s.nations.get(o.from());
            Minecraft.getInstance().getToasts().addToast(net.minecraft.client.gui.components.toasts.SystemToast.multiline(
                    Minecraft.getInstance(), net.minecraft.client.gui.components.toasts.SystemToast.SystemToastId.PERIODIC_NOTIFICATION,
                    Component.translatable("toast.octocraft.offer", from == null ? "?" : from.name),
                    Component.translatable("toast.octocraft.offer_body", o.kind().title())));
        }
    }

    public static void message(Component c) {
        messages.addFirst(new Message(c, System.currentTimeMillis() + 6000));
        while (messages.size() > 5) messages.removeLast();
    }

    public static void reset() {
        snapshot = new WorldSnapshot();
        messages.clear();
        seenOffers.clear();
        version++;
    }

    @Nullable
    public static Nation myNation() {
        var p = Minecraft.getInstance().player;
        return p == null ? null : snapshot.nationOf(p.getUUID());
    }

    /** does the player hold this power in their nation (the leader all, others by their office: world.Council)? */
    public static boolean may(dev.octocraft.world.Council.Power p) {
        var me = Minecraft.getInstance().player;
        Nation n = myNation();
        return n != null && me != null && n.may(me.getUUID(), p);
    }

    public static boolean amLeader() {
        var p = Minecraft.getInstance().player;
        Nation n = myNation();
        return n != null && p != null && n.isLeader(p.getUUID());
    }
}
