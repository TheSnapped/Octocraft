package dev.octocraft.network;

import dev.octocraft.town.TownService;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Rotation;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

/** Registers all packets. Client handlers live in dev.octocraft.client.ClientTowns (called through lambdas
 * so the dedicated server never loads client classes). */
public final class Network {
    public static void register(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar r = event.registrar("1");
        r.playToClient(TownsSyncPayload.TYPE, TownsSyncPayload.STREAM_CODEC,
                (p, ctx) -> dev.octocraft.client.ClientTowns.onTowns(p));
        r.playToClient(BuildingTypesPayload.TYPE, BuildingTypesPayload.STREAM_CODEC,
                (p, ctx) -> dev.octocraft.client.ClientTowns.onBuildingTypes(p));
        r.playToClient(TownStatePayload.TYPE, TownStatePayload.STREAM_CODEC,
                (p, ctx) -> dev.octocraft.client.ClientTowns.onTownState(p));
        r.playToClient(TownNoticePayload.TYPE, TownNoticePayload.STREAM_CODEC,
                (p, ctx) -> dev.octocraft.client.ClientTowns.onNotice(p));
        r.playToClient(DefsPayload.TYPE, DefsPayload.STREAM_CODEC, (p, ctx) -> {
            for (var d : dev.octocraft.town.Defs.ALL) d.acceptOnClient(p.defs().getOrDefault(d.dir, java.util.Map.of()));
        });

        r.playToClient(ExploredPayload.TYPE, ExploredPayload.STREAM_CODEC,      // explorers (world.Explorers)
                (p, ctx) -> dev.octocraft.client.worldmap.ExploredMap.on(p));
        r.playToServer(ExplorePayload.TYPE, ExplorePayload.STREAM_CODEC,
                (p, ctx) -> dev.octocraft.world.Explorers.handle((ServerPlayer) ctx.player(), p));
        r.playToServer(FoundTownPayload.TYPE, FoundTownPayload.STREAM_CODEC, (p, ctx) -> {
            ServerPlayer pl = (ServerPlayer) ctx.player();
            reply(pl, dev.octocraft.town.TownCharterItem.found(pl, p));
        });
        r.playToServer(PlaceRoadPayload.TYPE, PlaceRoadPayload.STREAM_CODEC, (p, ctx) -> {
            ServerPlayer pl = (ServerPlayer) ctx.player();
            int[] e = p.ends();
            if (e.length != 5) return;
            reply(pl, TownService.placeRoad(pl, p.town(), p.road(), e[0], e[1], e[2], e[3], e[4]));
        });
        r.playToClient(TravelPayload.TYPE, TravelPayload.STREAM_CODEC,          // fast travel (logistics.FastTravel)
                (p, ctx) -> dev.octocraft.client.ClientTravel.on(p));
        r.playToServer(TravelRequestPayload.TYPE, TravelRequestPayload.STREAM_CODEC, (p, ctx) ->
                dev.octocraft.logistics.FastTravel.handle((ServerPlayer) ctx.player(), p.op(), p.arg()));
        r.playToServer(EagleViewPayload.TYPE, EagleViewPayload.STREAM_CODEC, (p, ctx) ->
                dev.octocraft.world.EagleView.set((ServerPlayer) ctx.player(), p.on(), p.cx(), p.cz()));
        r.playToServer(PlaceEarthworkPayload.TYPE, PlaceEarthworkPayload.STREAM_CODEC, (p, ctx) -> {
            ServerPlayer pl = (ServerPlayer) ctx.player();
            int[] a = p.area();
            if (a.length != 5) return;
            reply(pl, TownService.placeEarthwork(pl, p.town(), p.kind(), a[0], a[1], a[2], a[3], a[4]));
        });
        r.playToServer(SetJobPayload.TYPE, SetJobPayload.STREAM_CODEC, (p, ctx) -> {
            ServerPlayer pl = (ServerPlayer) ctx.player();
            reply(pl, TownService.setJob(pl, p.town(), p.job(), p.count()));
        });
        r.playToServer(SetLinePayload.TYPE, SetLinePayload.STREAM_CODEC, (p, ctx) -> {
            ServerPlayer pl = (ServerPlayer) ctx.player();
            reply(pl, TownService.setLine(pl, p.town(), p.building(), p.line(), p.recipe()));
        });
        r.playToServer(TownOpPayload.TYPE, TownOpPayload.STREAM_CODEC, (p, ctx) -> {
            ServerPlayer pl = (ServerPlayer) ctx.player();
            reply(pl, switch (p.op()) {
                case TownOpPayload.DISCARD -> TownService.discard(pl, p.town(), p.item(), p.value());
                case TownOpPayload.PAUSE -> TownService.setPaused(pl, p.town(), p.building(), p.value() != 0);
                case TownOpPayload.LEVEL -> TownService.setLevel(pl, p.town(), p.building(), p.value() != 0);
                case TownOpPayload.CAP -> TownService.setCap(pl, p.town(), p.building(), p.line(), p.value());
                case TownOpPayload.RENAME -> TownService.renameBuilding(pl, p.town(), p.building(), p.item());
                case TownOpPayload.PRIORITY -> TownService.setPriority(pl, p.town(), p.building(), p.value());
                case TownOpPayload.NEVER_SPEND -> TownService.setNeverSpend(pl, p.town(), p.item(), p.value() != 0);
                case TownOpPayload.KEEP -> TownService.setKept(pl, p.town(), p.item(), p.value() != 0);
                case TownOpPayload.RESERVE -> TownService.setStock(pl, p.town(), p.item(), false, p.value());
                case TownOpPayload.LIMIT -> TownService.setStock(pl, p.town(), p.item(), true, p.value());
                case TownOpPayload.AUTOMATE -> TownService.setAutomate(pl, p.town(), p.building(), p.value() != 0);
                case TownOpPayload.AUTO_PATHS -> TownService.setAutoPaths(pl, p.town(), p.value() != 0);
                default -> null;
            });
        });
        r.playToServer(SetSiteLevelPayload.TYPE, SetSiteLevelPayload.STREAM_CODEC, (p, ctx) -> {
            ServerPlayer pl = (ServerPlayer) ctx.player();
            reply(pl, TownService.setSiteLevel(pl, p.town(), p.building(), p.item(), p.level()));
        });
        r.playToServer(DevelopPayload.TYPE, DevelopPayload.STREAM_CODEC, (p, ctx) -> {
            ServerPlayer pl = (ServerPlayer) ctx.player();
            reply(pl, TownService.develop(pl, p.town()));
        });

        r.playToServer(PlaceBuildingPayload.TYPE, PlaceBuildingPayload.STREAM_CODEC, (p, ctx) -> {
            ServerPlayer pl = (ServerPlayer) ctx.player();
            reply(pl, TownService.placeBuilding(pl, p.town(), p.building(), p.variant(), p.origin(), Rotation.values()[Math.floorMod(p.rotation(), 4)]));
        });
        r.playToServer(RemoveBuildingPayload.TYPE, RemoveBuildingPayload.STREAM_CODEC, (p, ctx) -> {
            ServerPlayer pl = (ServerPlayer) ctx.player();
            reply(pl, TownService.removeBuilding(pl, p.town(), p.building()));
        });
        r.playToServer(WithdrawPayload.TYPE, WithdrawPayload.STREAM_CODEC, (p, ctx) -> {
            ServerPlayer pl = (ServerPlayer) ctx.player();
            if (!BuiltInRegistries.ITEM.containsKey(p.item())) return;
            reply(pl, TownService.withdraw(pl, p.town(), BuiltInRegistries.ITEM.get(p.item()), p.count()));
        });
    }

    private static void reply(ServerPlayer player, Component error) {
        if (error != null) TownService.notice(player, error);
    }

    private Network() {}
}
