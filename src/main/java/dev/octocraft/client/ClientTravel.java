package dev.octocraft.client;

import dev.octocraft.network.TravelPayload;
import dev.octocraft.network.TravelRequestPayload;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * The client's side of fast travel (server: {@link dev.octocraft.logistics.FastTravel}): the station or port the
 * player stands at (for the map's "Travel here" entries), the journeys last offered (the travel screen) and the trip
 * under way (the progress screen, kept open until the trip is over).
 */
public final class ClientTravel {
    /** the station(s) or port(s) the player stands at, "" none */
    public static String at = "";
    /** the trip under way, or null; and the client tick its status came */
    public static CompoundTag trip;
    private static int tripTick, ticks;
    /** a journey's legs shown on the world map: {sea, points} */
    public record MapLeg(boolean sea, long[] pts) {}
    private static final List<MapLeg> mapLegs = new ArrayList<>();

    private ClientTravel() {}

    public static void on(TravelPayload p) {
        Minecraft mc = Minecraft.getInstance();
        switch (p.kind()) {
            case TravelPayload.NEAR -> at = p.data().getString("at");
            case TravelPayload.OFFER -> {
                if (trip != null) return;
                if (mc.screen instanceof TravelScreen s) s.offer(p.data());
                else mc.setScreen(new TravelScreen(mc.screen, p.data()));
            }
            case TravelPayload.STATUS -> {
                boolean over = p.data().isEmpty();
                trip = over ? null : p.data();
                tripTick = ticks;
                if (over) {
                    mapLegs.clear();
                    if (mc.screen instanceof TravelProgressScreen) mc.setScreen(null);
                } else if (!(mc.screen instanceof TravelProgressScreen)) mc.setScreen(new TravelProgressScreen());
            }
            default -> {}
        }
    }

    /** client tick: the progress screen stays up while travelling */
    public static void tick(Minecraft mc) {
        ticks++;
        if (trip != null && mc.player != null && !(mc.screen instanceof TravelProgressScreen)) mc.setScreen(new TravelProgressScreen());
    }

    /** ticks of the trip gone, counted on from the last status */
    public static int elapsed() {
        if (trip == null) return 0;
        int total = trip.getInt("total");
        if (trip.getBoolean("arriving")) return total;
        return Math.min(total, trip.getInt("elapsed") + ticks - tripTick);
    }

    public static void reset() {
        at = "";
        trip = null;
        mapLegs.clear();
    }

    public static boolean atTerminal() { return !at.isEmpty(); }

    /** asks the server for the journeys from here; {@code town}: one to show first (null: all) */
    public static void list(String town) {
        PacketDistributor.sendToServer(new TravelRequestPayload(TravelPayload.LIST, town == null ? "" : town));
    }

    public static void go(String town, String mode) {
        PacketDistributor.sendToServer(new TravelRequestPayload(TravelPayload.GO, town + "|" + mode));
    }

    public static void getOff() {
        PacketDistributor.sendToServer(new TravelRequestPayload(TravelPayload.CANCEL, ""));
    }

    public static List<MapLeg> mapLegs() { return mapLegs; }

    /** shows an offered journey's legs on the world map */
    public static void showOnMap(CompoundTag option) {
        mapLegs.clear();
        for (Tag t : option.getList("legs", Tag.TAG_COMPOUND)) {
            CompoundTag l = (CompoundTag) t;
            mapLegs.add(new MapLeg(l.getBoolean("sea"), l.getLongArray("pts")));
        }
    }

    /** "Rail", "Sea", "Rail + sea" */
    public static String modeName(String mode) {
        return switch (mode) {
            case "SEA" -> "Sea";
            case "MIXED" -> "Rail + sea";
            default -> "Rail";
        };
    }

    /** seconds as "45 s" or "3 min 20 s" */
    public static String time(double secs) {
        int s = (int) Math.ceil(secs);
        return s < 60 ? s + " s" : s / 60 + " min" + (s % 60 == 0 ? "" : " " + s % 60 + " s");
    }
}
