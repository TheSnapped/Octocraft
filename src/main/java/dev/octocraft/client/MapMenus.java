package dev.octocraft.client;

import dev.octocraft.client.ui.ContextMenu;
import dev.octocraft.network.OctoNetwork;
import dev.octocraft.world.Faction;
import dev.octocraft.world.Nation;
import dev.octocraft.world.Relation;
import dev.octocraft.world.TerritoryService.DiploAction;
import dev.octocraft.world.TownRecord;
import dev.octocraft.world.WorldSnapshot;
import java.util.UUID;
import java.util.function.Consumer;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ChunkPos;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * The right-click menu on the maps (the strategic view and the world map): for the town there, the nation whose land
 * it is, and the spot itself. Only actions the screens already offer elsewhere: opening a town, settlers, diplomacy
 * (war, peace, alliance, the full screen), marking land for a deal, the claim tools.
 */
public final class MapMenus {
    private MapMenus() {}

    /** the town at a world spot: the one claiming its chunk, else one whose centre is within 48 blocks */
    @Nullable
    public static TownRecord townAt(double wx, double wz) {
        ChunkPos c = new ChunkPos(Mth.floor(wx) >> 4, Mth.floor(wz) >> 4);
        TownRecord near = null;
        double best = 48 * 48;
        for (TownRecord t : ClientTowns.towns()) {
            if (t.claims(c)) return t;
            double d = Math.pow(t.centre().getX() - wx, 2) + Math.pow(t.centre().getZ() - wz, 2);
            if (d < best) { best = d; near = t; }
        }
        return near;
    }

    private static String tr(String key) { return Component.translatable(key).getString(); }

    private static void diplo(UUID target, DiploAction a) {
        PacketDistributor.sendToServer(new OctoNetwork.Diplomacy(target.toString(), a.ordinal()));
    }

    /** the quick diplomacy the map panels offer for {@code other}: war, peace, alliance (greyed for members) */
    public static void diplomacyEntries(ContextMenu m, Nation other) {
        WorldSnapshot s = ClientState.snapshot;
        Nation mine = ClientState.myNation();
        if (mine == null || mine.id.equals(other.id)) return;
        boolean leader = ClientState.may(dev.octocraft.world.Council.Power.DIPLOMACY);
        String notLeader = "Only the nation's leader can do this.";
        Relation r = s.relation(mine.id, other.id);
        Faction myF = s.factionOf(mine.id), theirF = s.factionOf(other.id);
        boolean mates = myF != null && myF == theirF;
        if (r == Relation.WAR)
            m.item(tr("ui.octocraft.diplo.make_peace"), leader, leader ? null : notLeader, () -> diplo(other.id, DiploAction.MAKE_PEACE));
        else if (!mates)
            m.item(tr("ui.octocraft.diplo.declare_war"), leader, leader ? "War with " + other.name + " at once" : notLeader,
                    () -> diplo(other.id, DiploAction.DECLARE_WAR));
        if (r == Relation.ALLIANCE && !mates)
            m.item(tr("ui.octocraft.diplo.break_alliance"), leader, leader ? null : notLeader, () -> diplo(other.id, DiploAction.BREAK_ALLIANCE));
        else if (r == Relation.NEUTRAL && !mine.allianceOffers.contains(other.id)) {
            String key = other.allianceOffers.contains(mine.id) ? "accept_alliance" : "offer_alliance";
            m.item(tr("ui.octocraft.diplo." + key), leader, leader ? null : notLeader, () -> diplo(other.id, DiploAction.OFFER_ALLIANCE));
        }
    }

    /** "Give ... to <subject>": an overlord's town, marked land (its own or unclaimed) or the chunk under the cursor, to each of its subjects */
    private static void grantEntries(ContextMenu m, Nation mine, @Nullable TownRecord town, long chunk, boolean leader, String notLeader) {
        WorldSnapshot s = ClientState.snapshot;
        boolean ours = town != null && mine.id.equals(town.nation());
        if (ours && town.id().equals(mine.capital)) return;                   // the capital is never given away
        java.util.List<Long> land = ours ? town.claims().stream().map(ChunkPos::toLong).toList()
                : StrategicMapScreen.marked.stream().filter(c -> s.ownerId(c) == null || mine.id.equals(s.claims.get(c.longValue()))).toList();
        if (land.isEmpty()) land = java.util.List.of(chunk);
        java.util.List<Long> give = land;
        for (Nation sub : s.nations.values()) {
            if (!mine.id.equals(s.overlordOf(sub.id))) continue;
            String what = ours ? "Give " + town.name() : give.size() == 1 ? "Give this land" : "Give the marked land (" + give.size() + ")";
            m.item(what + " to " + sub.name, leader, !leader ? notLeader : ours ? "The whole town with its land, people and stores, at once"
                            : "To your subject, at once and for nothing: your own land or land nobody claims. Mark more land first to give it together",
                    () -> {
                        net.neoforged.neoforge.network.PacketDistributor.sendToServer(new dev.octocraft.network.OctoNetwork.DiploRequest(
                                dev.octocraft.world.diplo.DiplomacyService.Op.GRANT_LAND.ordinal(), sub.id.toString(), "", "", give, java.util.List.of(), "", 0, 24));
                        if (!ours) StrategicMapScreen.marked.clear();
                    });
        }
    }

    /**
     * "Travel here by rail/sea…" when the player stands at a station or port (fast travel): asks the server for the
     * journeys to the town; the travel screen shows them (or why there's none). Not to towns at war with us.
     */
    public static void travelEntry(ContextMenu m, TownRecord town) {
        if (!ClientTravel.atTerminal()) return;
        Nation mine = ClientState.myNation();
        if (mine == null || town.nation() == null) return;
        if (ClientState.snapshot.relation(mine.id, town.nation()) == Relation.WAR) return;
        m.item("Travel here by rail/sea…", "From " + ClientTravel.at + ": the journeys to " + town.name() + ", their time and fare",
                () -> ClientTravel.list(town.id().toString()));
    }

    /**
     * opens the menu for world spot {@code wx, wz} at the mouse; {@code select} selects a nation on the map (null:
     * none), {@code centre} centres the view on the spot
     */
    public static void open(Screen screen, double wx, double wz, double mx, double my, Consumer<UUID> select, @Nullable Runnable centre) {
        Minecraft mc = Minecraft.getInstance();
        WorldSnapshot s = ClientState.snapshot;
        Nation mine = ClientState.myNation();
        boolean leader = ClientState.may(dev.octocraft.world.Council.Power.DIPLOMACY);
        String notLeader = "Only the nation's leader can do this.";
        long chunk = ChunkPos.asLong(Mth.floor(wx) >> 4, Mth.floor(wz) >> 4);
        Nation owner = s.owner(chunk);
        TownRecord town = townAt(wx, wz);
        ContextMenu m = ContextMenu.create();

        if (town != null) {
            boolean own = mine != null && mine.id.equals(town.nation());
            Nation tn = town.nation() == null ? null : s.nations.get(town.nation());
            boolean empty = mine != null && dev.octocraft.world.Disband.emptyOn(s, town, mine);
            m.header(town.name() + (empty ? " (taken, stands empty)" : tn == null || own ? "" : " (" + tn.name + ")"));
            if (own) {
                m.item("Open in the town view", "Plan its buildings, jobs and stock", () -> OctocraftClient.openTownView(mc, town.id()));
                m.item("Send settlers from here…", leader, leader ? "Found a new settlement with people from " + town.name() : notLeader,
                        () -> mc.setScreen(new SendSettlersScreen(screen, town.id())));
                m.item("All towns…", () -> mc.setScreen(new TownsScreen(screen)));
                if (!town.id().equals(mine.capital)) {
                    boolean head = mine.isLeader(mc.player.getUUID());
                    m.item("Disband…", head, head ? "Asks first: the town and its people are gone for good" : notLeader,
                            () -> mc.setScreen(new net.minecraft.client.gui.screens.ConfirmScreen(yes -> {
                                if (yes) PacketDistributor.sendToServer(new OctoNetwork.TownOp(dev.octocraft.world.SettlementService.Op.DISBAND_TOWN.ordinal(), town.id().toString()));
                                mc.setScreen(screen);
                            }, Component.translatable("ui.octocraft.towns.disband_confirm", town.name()), Component.translatable("ui.octocraft.towns.disband_detail"))));
                }
            } else if (empty) {
                boolean head = mine.isLeader(mc.player.getUUID());
                m.item("Disband this village…", head, !head ? notLeader : "Asks first. The village is gone from the map and the land stays yours, free to settle. Its buildings stay as plain blocks",
                        () -> mc.setScreen(new net.minecraft.client.gui.screens.ConfirmScreen(yes -> {
                            if (yes) PacketDistributor.sendToServer(new OctoNetwork.TownOp(dev.octocraft.world.SettlementService.Op.DISBAND_TOWN.ordinal(), town.id().toString()));
                            mc.setScreen(screen);
                        }, Component.translatable("ui.octocraft.towns.disband_confirm", town.name()),
                                Component.literal("The village is gone for good; the land stays yours and can be settled. Its buildings stay standing as plain blocks."))));
                m.item("Keep it as your town", false, "Use a Town Charter on the registry desk in its council house", () -> {});
            } else if (tn != null && mine != null) {
                m.item("Diplomacy with " + tn.name + "…", () -> mc.setScreen(new DiplomacyScreen(screen, tn.id)));
            }
            travelEntry(m, town);
        }

        if (owner != null) {
            boolean mineLand = mine != null && owner.id.equals(mine.id);
            if (town == null || !owner.id.equals(town.nation())) m.header(mineLand ? "Your land · " + owner.name : owner.name);
            if (!mineLand) {
                m.item("Select " + owner.name, "Show its panel and quick diplomacy", () -> select.accept(owner.id));
                if (mine != null && (town == null || !owner.id.equals(town.nation())))
                    m.item("Diplomacy…", "Agreements, proposals, terms", () -> mc.setScreen(new DiplomacyScreen(screen, owner.id)));
                diplomacyEntries(m, owner);
            }
            if (mine != null) {
                boolean marked = StrategicMapScreen.marked.contains(chunk);
                m.item(marked ? "Unmark this land" : "Mark this land for a deal",
                        mineLand ? "Marked land of yours is offered in a land exchange or peace (Diplomacy)"
                                : dev.octocraft.world.Tribes.isTribe(owner) ? "Marked land of theirs is asked for in a peace or an ultimatum (Diplomacy). They give it up only once beaten: a village taken, or half their warriors fallen"
                                : "Marked land of theirs is asked for in a land exchange, peace or ultimatum (Diplomacy)",
                        () -> { if (!StrategicMapScreen.marked.remove(chunk)) StrategicMapScreen.marked.add(chunk); });
                if (!StrategicMapScreen.marked.isEmpty())
                    m.item("Clear the marked land (" + StrategicMapScreen.marked.size() + ")", () -> StrategicMapScreen.marked.clear());
                if (mineLand && ClientState.amLeader()) m.item("Rename your nation…", "Everybody is told the new name", () -> StrategicMapScreen.rename(screen, mine));
                if (mineLand) grantEntries(m, mine, town, chunk, leader, notLeader);
            }
        } else if (owner == null) {
            m.header("Unclaimed land");
            if (mine != null)
                m.item("Claim with the brush…", leader, leader ? "Pick the Claim tool: draw a loop round the land to claim" : notLeader,
                        () -> {
                            StrategicMapScreen.tool = StrategicMapScreen.Tool.CLAIM;
                            screen.resize(mc, screen.width, screen.height);       // rebuilds its tool buttons
                        });
            if (mine != null && s.hasSubjects(mine.id)) {
                boolean marked = StrategicMapScreen.marked.contains(chunk);
                m.item(marked ? "Unmark this land" : "Mark this land for a subject", "Marked land can be given to a subject all at once",
                        () -> { if (!StrategicMapScreen.marked.remove(chunk)) StrategicMapScreen.marked.add(chunk); });
                grantEntries(m, mine, null, chunk, leader, notLeader);
            }
        }

        if (mine != null && (owner == null || owner.id.equals(mine.id)) && (town == null || !town.claims(new ChunkPos(chunk)))) {
            boolean haveTown = ClientTowns.towns().stream().anyMatch(t -> mine.id.equals(t.nation()));
            m.item("Send settlers here…", leader && haveTown, !leader ? notLeader : !haveTown ? "You need a town to send them from"
                            : "Found a new settlement on this spot with people from one of your towns",
                    () -> mc.setScreen(new SendSettlersScreen(screen, null, Mth.floor(wx), Mth.floor(wz))));
        }

        UUID us = mine != null ? mine.id : mc.player == null ? null : mc.player.getUUID();
        if (us != null && ClientTowns.towns().stream().anyMatch(t -> us.equals(t.nation())))
            m.item("Send an explorer here", "Someone from your nearest town walks there and explores the land around it, for the whole nation's map",
                    () -> dev.octocraft.client.worldmap.ExploredMap.send(wx, wz));
        if (us != null && ClientTowns.towns().stream().anyMatch(t -> us.equals(t.nation()))) {
            var r = dev.octocraft.world.Regions.at(wx, wz);
            if (r != null) m.item("Explore " + r.name(), "An explorer goes to explore the whole region",
                    () -> dev.octocraft.client.worldmap.ExploredMap.order(dev.octocraft.world.Explorers.ONE_TO_REGION, r.id()));
            m.item("Explorers…", "Where your explorers are, and the regions of the world to send them to", () -> {
                if (r != null) ExplorersScreen.show(r.group());
                mc.setScreen(new ExplorersScreen(screen));
            });
        }

        m.separator();
        if (centre != null) m.item("Centre the view here", centre);
        if (!(screen instanceof dev.octocraft.client.worldmap.WorldMapScreen))
            m.item("World map here", () -> {
                dev.octocraft.client.worldmap.WorldMapScreen.focus(wx, wz, 4);
                mc.setScreen(new dev.octocraft.client.worldmap.WorldMapScreen(screen));
            });
        m.openAt(mx, my);
    }
}
