package dev.octocraft;

import com.mojang.logging.LogUtils;
import dev.octocraft.network.BuildingTypesPayload;
import dev.octocraft.network.Network;
import dev.octocraft.registry.ModBlocks;
import dev.octocraft.registry.ModCreativeTabs;
import dev.octocraft.registry.ModItems;
import dev.octocraft.town.BuildingTypes;
import dev.octocraft.town.SupplyCrateBlock;
import dev.octocraft.town.TownData;
import dev.octocraft.town.TownService;
import dev.octocraft.world.OctoWorld;
import dev.octocraft.worldgen.ModWorldgen;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.AddReloadListenerEvent;
import net.neoforged.neoforge.event.OnDatapackSyncEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import org.slf4j.Logger;

import java.util.List;

/**
 * Mod entry point. Packages:
 * <ul>
 *   <li>{@code world}: shared town record / claims API, nations, territory, factions ({@code world.law} laws,
 *       {@code world.diplo} diplomacy)</li>
 *   <li>{@code client}: strategic map, nation and diplomacy screens ({@link dev.octocraft.client.StrategicClient})</li>
 *   <li>{@code town}: city builder (buildings, construction, stockpile, population, production)</li>
 *   <li>{@code client.camera}: shared top-down camera with pluggable modes (town building is one)</li>
 *   <li>{@code citizen}: walking citizens (look follows the town style)</li>
 *   <li>{@code worldgen}: abandoned town centres</li>
 * </ul>
 */
@Mod(Octocraft.MOD_ID)
public class Octocraft {
    public static final String MOD_ID = "octocraft";
    public static final Logger LOGGER = LogUtils.getLogger();

    public static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(MOD_ID, path);
    }

    public Octocraft(IEventBus modBus, ModContainer container) {
        container.registerConfig(ModConfig.Type.COMMON, OctoConfig.SPEC);
        container.registerConfig(ModConfig.Type.CLIENT, OctoClientConfig.SPEC);
        ModBlocks.BLOCKS.register(modBus);
        ModItems.ITEMS.register(modBus);
        dev.octocraft.item.Drink.EFFECTS.register(modBus);
        dev.octocraft.registry.ModBlockEntities.BLOCK_ENTITIES.register(modBus);
        ModCreativeTabs.TABS.register(modBus);
        ModWorldgen.register(modBus);
        dev.octocraft.registry.ModEntities.ENTITIES.register(modBus);
        dev.octocraft.registry.ModSounds.SOUNDS.register(modBus);
        modBus.addListener(dev.octocraft.registry.ModEntities::attributes);
        modBus.addListener(Network::register);
        modBus.addListener(Octocraft::capabilities);

        NeoForge.EVENT_BUS.addListener((AddReloadListenerEvent e) -> {
            for (var d : dev.octocraft.town.Defs.ALL) e.addListener(d);
            e.addListener(new BuildingTypes.Loader());
        });
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.server.ServerStartingEvent e) -> dev.octocraft.world.LandChart.warm());
        NeoForge.EVENT_BUS.addListener((ServerTickEvent.Post e) -> TownService.tick(e.getServer()));
        NeoForge.EVENT_BUS.addListener((ServerTickEvent.Post e) -> dev.octocraft.world.Tribes.tick(e.getServer()));
        NeoForge.EVENT_BUS.addListener((ServerTickEvent.Post e) -> dev.octocraft.world.StateAi.tick(e.getServer()));
        NeoForge.EVENT_BUS.addListener((ServerTickEvent.Post e) -> dev.octocraft.world.Occupation.tick(e.getServer()));
        NeoForge.EVENT_BUS.addListener((ServerTickEvent.Post e) -> dev.octocraft.world.Council.tick(e.getServer()));
        NeoForge.EVENT_BUS.addListener((ServerTickEvent.Post e) -> dev.octocraft.world.Market.tick(e.getServer()));
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.server.ServerStartedEvent e) -> {
            var data = dev.octocraft.world.OctoWorldData.get(e.getServer());
            if (dev.octocraft.world.season.Calendar.open(data.state, e.getServer().overworld().getDayTime())) data.setDirty();
        });
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.server.ServerStoppedEvent e) -> {
            dev.octocraft.world.season.Calendar.close();      // nothing of one world into the next
            dev.octocraft.world.StateAi.clear();
            dev.octocraft.world.Occupation.clear();
        });
        // bombs, shells and grenades: the town buildings they went off by are looked over for damage to repair
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.level.ExplosionEvent.Detonate e) -> {
            if (e.getLevel() instanceof net.minecraft.server.level.ServerLevel sl && !e.getAffectedBlocks().isEmpty())
                TownService.exploded(sl.getServer(), sl, e.getExplosion().center(), e.getExplosion().radius());
        });
        NeoForge.EVENT_BUS.addListener((ServerTickEvent.Post e) -> dev.octocraft.logistics.LogisticsService.tick(e.getServer()));
        NeoForge.EVENT_BUS.addListener((ServerTickEvent.Post e) -> dev.octocraft.vehicle.Convoys.tick(e.getServer()));
        dev.octocraft.vehicle.SettlerShips.init();
        dev.octocraft.vehicle.FleetShips.init();
        dev.octocraft.vehicle.VehicleEntity.init();
        NeoForge.EVENT_BUS.addListener((ServerTickEvent.Post e) -> dev.octocraft.world.Pregen.tick(e.getServer()));
        NeoForge.EVENT_BUS.addListener(net.neoforged.bus.api.EventPriority.LOWEST, dev.octocraft.world.VeinMiner::onBreak);
        dev.octocraft.world.EagleView.register();   // after protection mods
        dev.octocraft.world.Truce.init();
        dev.octocraft.town.Fabric.init(NeoForge.EVENT_BUS);
        dev.octocraft.logistics.FastTravel.init();
        NeoForge.EVENT_BUS.addListener(Octocraft::datapackSync);
        NeoForge.EVENT_BUS.addListener(Octocraft::login);
        dev.octocraft.world.NoMonsters.init();
        dev.octocraft.world.RealTerrainOnly.init();
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.RegisterCommandsEvent e) ->
                {
                    dev.octocraft.command.TownCommands.register(e.getDispatcher(), e.getBuildContext());
                    if (dev.octocraft.world.tech.TechService.TREE) dev.octocraft.command.TechCommands.register(e.getDispatcher());
                    dev.octocraft.command.TrainCommands.register(e.getDispatcher());
                    dev.octocraft.command.TrainCommands.registerShips(e.getDispatcher());
                    dev.octocraft.command.TrainCommands.registerCombat(e.getDispatcher());
                    dev.octocraft.world.Pregen.register(e.getDispatcher());
                    dev.octocraft.world.law.Treasury.register(e.getDispatcher());
                    dev.octocraft.logistics.FastTravel.registerCommand(e.getDispatcher());
                });

        // nations, territory, laws, diplomacy and the strategic map
        dev.octocraft.network.OctoNetwork.init(modBus);
        dev.octocraft.world.law.LawService.init();
        dev.octocraft.world.diplo.DiplomacyService.init();
        dev.octocraft.war.ArmyService.init();
        dev.octocraft.world.SettlementService.init();
        dev.octocraft.world.Explorers.init();
        dev.octocraft.world.TerritoryService.init();
        dev.octocraft.world.DepositMarks.init();
        dev.octocraft.world.season.Seasons.init(modBus);
        if (FMLEnvironment.dist.isClient()) {
            dev.octocraft.client.StrategicClient.init(modBus);   // never loaded on a dedicated server
        }
        LOGGER.info("Octocraft loaded");
    }

    private static void capabilities(RegisterCapabilitiesEvent e) {
        e.registerBlock(Capabilities.ItemHandler.BLOCK, (level, pos, state, be, side) -> new SupplyCrateBlock.Inserter(level, pos),
                ModBlocks.SUPPLY_CRATE.get());
    }

    /** On login and after /reload: send building definitions and towns. */
    private static void datapackSync(OnDatapackSyncEvent e) {
        var payload = new BuildingTypesPayload(BuildingTypes.toSync());
        java.util.Map<String, java.util.Map<String, String>> defs = new java.util.HashMap<>();
        for (var d : dev.octocraft.town.Defs.ALL) defs.put(d.dir, d.toSync());
        var defsPayload = new dev.octocraft.network.DefsPayload(defs);
        List<ServerPlayer> players = e.getPlayer() != null ? List.of(e.getPlayer()) : e.getPlayerList().getPlayers();
        for (ServerPlayer p : players) {
            PacketDistributor.sendToPlayer(p, defsPayload);
            PacketDistributor.sendToPlayer(p, payload);
            OctoWorld.get(p.server).syncTo(p);
        }
    }

    private static void login(PlayerEvent.PlayerLoggedInEvent e) {
        if (!(e.getEntity() instanceof ServerPlayer p)) return;
        for (var town : TownService.townsOf(p.server, p.getUUID()))
            TownService.sync(p.server, town, TownData.get(p.server).state(town.id()));
    }
}
