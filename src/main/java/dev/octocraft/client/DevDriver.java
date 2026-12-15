package dev.octocraft.client;

import dev.octocraft.Octocraft;
import dev.octocraft.client.camera.TopDownCamera;
import dev.octocraft.client.rail.TankControls;
import dev.octocraft.client.town.TownBuildMode;
import dev.octocraft.registry.ModBlocks;
import dev.octocraft.registry.ModItems;
import dev.octocraft.town.BuildingType;
import dev.octocraft.town.BuildingTypes;
import dev.octocraft.town.PlacedBuilding;
import dev.octocraft.town.TownData;
import dev.octocraft.town.TownService;
import dev.octocraft.town.TownState;
import dev.octocraft.war.Detachments;
import dev.octocraft.war.Drill;
import net.minecraft.world.phys.Vec3;
import dev.octocraft.world.OctoWorld;
import dev.octocraft.world.TownRecord;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.AccessibilityOnboardingScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderSet;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPreset;
import net.minecraft.world.level.levelgen.presets.WorldPresets;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.stream.Stream;

/**
 * Dev-only test driver. With OCTOCRAFT_DEV=1 (./gradlew runDevtest -Ptests=town,worldgen) it creates a
 * fresh world, plays the named scenarios, saves screenshots to run-devtest/screenshots/oc_*.png and quits.
 * Does nothing otherwise.
 */
final class DevDriver {
    private static final String WORLD = "oc_devtest";
    private static boolean enabled, started;
    private static int ticks, index, start;
    private static List<Scenario> queue;
    private static String tests;

    private record Step(int at, BiConsumer<Minecraft, MinecraftServer> run) {}

    private record Scenario(String name, List<Step> steps) {
        int length() { return steps.stream().mapToInt(Step::at).max().orElse(0) + 10; }
    }

    static void init() {
        enabled = System.getenv("OCTOCRAFT_DEV") != null;
        tests = System.getenv().getOrDefault("OCTOCRAFT_TESTS", "town");
        if (enabled) Octocraft.LOGGER.info("DEVTEST driver enabled: {}", tests);
        if (enabled) net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(
                (net.neoforged.neoforge.client.event.sound.PlaySoundEvent e) -> HEARD.merge(e.getName(), 1, Integer::sum));
        if (enabled) net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(
                (net.neoforged.neoforge.event.tick.ServerTickEvent.Post e) -> beachWatch(e.getServer()));
        if (enabled) net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(
                (net.neoforged.neoforge.event.tick.ServerTickEvent.Post e) -> milWatch(e.getServer()));
    }

    static void tick(Minecraft mc) {
        if (!enabled || handOver) return;
        if (!started) {
            if (mc.screen instanceof AccessibilityOnboardingScreen) {
                mc.options.onboardAccessibility = false;
                mc.options.save();
            }
            // a mod's "new version available" prompt (Distant Horizons) stands before the title screen: skip it
            if (mc.screen != null && mc.screen.getClass().getName().toLowerCase(java.util.Locale.ROOT).contains("update")) {
                Octocraft.LOGGER.info("DEVTEST skipping {}", mc.screen.getClass().getName());
                mc.setScreen(new TitleScreen());
                return;
            }
            if (mc.screen instanceof TitleScreen || mc.screen instanceof AccessibilityOnboardingScreen) {
                started = true;
                mc.options.tutorialStep = net.minecraft.client.tutorial.TutorialSteps.NONE;
                createWorld(mc, tests.contains("worldgen") ? WorldPresets.NORMAL : WorldPresets.FLAT);
            }
            return;
        }
        MinecraftServer server = mc.getSingleplayerServer();
        if (mc.player == null || mc.level == null || server == null || server.getPlayerList().getPlayers().isEmpty()) return;
        // a long run loses the window's focus now and then: the pause menu would stop the integrated server while the
        // steps (run as server tasks) carry on, and every town, army and fleet would stand still from then on
        mc.options.pauseOnLostFocus = false;
        if (mc.screen instanceof net.minecraft.client.gui.screens.PauseScreen) mc.setScreen(null);
        ticks++;
        if (queue == null) {
            queue = new ArrayList<>();
            for (Scenario s : all()) if (tests.equals("all") && !s.name().equals("militarysandbox") && !s.name().startsWith("showcase") || List.of(tests.split(",")).contains(s.name())) queue.add(s);
            start = ticks + 60;
        }
        if (index >= queue.size()) {
            Octocraft.LOGGER.info("DEVTEST done");
            mc.stop();
            return;
        }
        Scenario sc = queue.get(index);
        int rel = ticks - start;
        if (rel == 0) Octocraft.LOGGER.info("DEVTEST === scenario {} ===", sc.name());
        for (Step st : sc.steps()) if (st.at() == rel) {
            try {
                st.run().accept(mc, server);
            } catch (Exception ex) {
                Octocraft.LOGGER.error("DEVTEST step failed", ex);
            }
        }
        if (rel >= sc.length()) {
            index++;
            start = ticks + 1;
        }
    }

    /** the game has been handed to the player (militarysandbox): no more steps, no quitting */
    private static boolean handOver;

    private static Step step(int at, BiConsumer<Minecraft, MinecraftServer> run) { return new Step(at, run); }

    // shared between steps
    private static BlockPos ground;

    private static List<Scenario> all() {
        List<Scenario> all = new ArrayList<>();
        all.add(new Scenario("town", List.of(
                step(0, (mc, s) -> s.execute(() -> foundTestTown(s, BlockPos.ZERO, "german", "Neuheim"))),
                step(60, (mc, s) -> shot(mc, "oc_hall")),
                step(70, (mc, s) -> log("open eagle view: " + OctocraftClient.openTownView(mc))),
                step(110, (mc, s) -> shot(mc, "oc_eagle")),
                // housing east of the hall: aim the camera there and "click" in the middle of the screen
                step(120, (mc, s) -> {
                    aim(mc, ground.offset(24, 0, 0), Octocraft.id("workers_housing"));
                    mode().setVariant(0);
                }),
                step(150, (mc, s) -> shot(mc, "oc_ghost")),
                step(155, (mc, s) -> clickCentre(mc)),
                step(160, (mc, s) -> aim(mc, ground.offset(-20, 0, 2), Octocraft.id("workers_canteen"))),
                step(185, (mc, s) -> clickCentre(mc)),
                step(190, (mc, s) -> aim(mc, ground.offset(2, 0, 26), Octocraft.id("works"))),
                step(215, (mc, s) -> clickCentre(mc)),
                step(220, (mc, s) -> aim(mc, ground.offset(-18, 0, 26), Octocraft.id("foundry"))),
                step(245, (mc, s) -> clickCentre(mc)),
                step(250, (mc, s) -> aim(mc, ground.offset(0, 0, -26), Octocraft.id("supply_depot"))),
                step(275, (mc, s) -> clickCentre(mc)),
                // a road: select the tool, width 4, click start then end (in front of the hall, along X)
                step(280, (mc, s) -> {
                    mode().selectRoad("gravel_road");
                    mode().setRoadWidth(4);
                    aimAt(mc, ground.offset(-28, 0, 12));
                }),
                step(300, (mc, s) -> clickCentre(mc)),
                step(305, (mc, s) -> aimAt(mc, ground.offset(28, 0, 12))),
                step(330, (mc, s) -> shot(mc, "oc_road_preview")),
                step(335, (mc, s) -> clickCentre(mc)),
                step(340, (mc, s) -> {                                // a diagonal dirt road, width 2
                    mode().selectRoad("dirt_road");
                    mode().setRoadWidth(2);
                    aimAt(mc, ground.offset(10, 0, 16));
                }),
                step(360, (mc, s) -> clickCentre(mc)),
                step(365, (mc, s) -> aimAt(mc, ground.offset(24, 0, 28))),
                step(390, (mc, s) -> clickCentre(mc)),
                // invalid placement: outside the claims
                step(395, (mc, s) -> aim(mc, ground.offset(70, 0, 0), Octocraft.id("workers_housing"))),
                step(420, (mc, s) -> shot(mc, "oc_invalid")),
                step(425, (mc, s) -> {
                    mode().select(null);
                    mode().debugCursor = null;
                    TopDownCamera.INSTANCE.focusOn(ground.getX(), ground.getZ() + 4);
                    TopDownCamera.INSTANCE.setZoom(80);
                }),
                step(500, (mc, s) -> shot(mc, "oc_sites")),
                step(505, (mc, s) -> s.execute(() -> logTown(s, "after a few seconds of construction"))),
                // sites need builders and haulers now (Labour/Hauling): finish them so the rest can be tested
                step(510, (mc, s) -> s.execute(() -> { command(s, "octocraft town finish"); fastForward(s, 6000); })),
                step(570, (mc, s) -> shot(mc, "oc_built")),
                // level panel, then develop to town (population set to meet the requirement)
                step(575, (mc, s) -> {
                    s.execute(() -> TownData.get(s).all().forEach(st -> { st.population = 24; TownService.recompute(st); }));
                    mode().showLevelPanel();
                }),
                step(620, (mc, s) -> shot(mc, "oc_level_panel")),
                step(625, (mc, s) -> net.neoforged.neoforge.network.PacketDistributor.sendToServer(
                        new dev.octocraft.network.DevelopPayload(mode().townId()))),
                step(660, (mc, s) -> s.execute(() -> logTown(s, "after develop"))),
                // military industry now that it's a town
                step(665, (mc, s) -> aim(mc, ground.offset(26, 0, -24), Octocraft.id("armoury"))),
                step(690, (mc, s) -> clickCentre(mc)),
                step(695, (mc, s) -> aim(mc, ground.offset(-28, 0, -30), Octocraft.id("naval_dockyard"))),
                step(720, (mc, s) -> shot(mc, "oc_tank_locked")),
                step(725, (mc, s) -> s.execute(() -> { command(s, "octocraft town finish"); fastForward(s, 6000); })),
                step(730, (mc, s) -> {
                    mode().select(null);
                    mode().debugCursor = new double[]{mc.getWindow().getGuiScaledWidth() / 2.0, mc.getWindow().getGuiScaledHeight() / 2.0};
                    TopDownCamera.INSTANCE.focusOn(ground.getX() + 33, ground.getZ() - 18);
                    TopDownCamera.INSTANCE.setZoom(45);
                }),
                step(770, (mc, s) -> {
                    var cam = TopDownCamera.INSTANCE;
                    cam.mode().mouseClicked(mc.getWindow().getGuiScaledWidth() / 2.0, mc.getWindow().getGuiScaledHeight() / 2.0, 0, cam);
                }),
                step(790, (mc, s) -> shot(mc, "oc_inspect")),
                step(800, (mc, s) -> s.execute(() -> logTown(s, "built"))),
                // debug commands: place a site, then finish it instantly; add supplies; print info
                step(805, (mc, s) -> aim(mc, ground.offset(-26, 0, -6), Octocraft.id("school"))),
                step(830, (mc, s) -> clickCentre(mc)),
                step(850, (mc, s) -> s.execute(() -> {
                    command(s, "octocraft town supplies 1000");
                    command(s, "octocraft town supplies 50 glass");
                    command(s, "octocraft town finish");
                    command(s, "octocraft town population 30");
                    command(s, "octocraft town info");
                    logTown(s, "after commands");
                })),
                step(880, (mc, s) -> {
                    mode().select(null);
                    mode().debugCursor = null;
                    TopDownCamera.INSTANCE.focusOn(ground.getX(), ground.getZ());
                    TopDownCamera.INSTANCE.setZoom(85);
                }),
                step(930, (mc, s) -> shot(mc, "oc_after_commands")),
                step(1470, (mc, s) -> mode().showTownPanel()),               // 0.3: needs, ledger, unused stock
                step(1490, (mc, s) -> shot(mc, "oc_town_panel")),
                step(1500, (mc, s) -> s.execute(() -> logTown(s, "after 35 s"))),
                step(1505, (mc, s) -> {
                    TopDownCamera.INSTANCE.exit();
                    s.execute(() -> s.getPlayerList().getPlayers().getFirst()
                            .teleportTo(s.overworld(), ground.getX() + 30, ground.getY() + 5, ground.getZ() + 20, 125f, 10f));
                }),
                step(1560, (mc, s) -> shot(mc, "oc_street"))
        )));
        // one finished town per style with citizens: first-person street view and eagle view
        List<Step> styles = new ArrayList<>();
        String[] ids = {"british", "american", "french", "german", "austrian", "italian", "spanish", "russian", "swedish",
                "dutch", "ottoman", "south_american", "japanese", "chinese"};
        String[] names = {"Hartwell", "Concord", "Beaumont", "Oberstein", "Grafenau", "Valdorf", "Almagro", "Belozersk",
                "Norrvik", "Lindenau", "Kizilhisar", "San Telmo", "Takamura", "Huangshan"};
        for (int i = 0; i < ids.length; i++) {
            int k = i, t0 = i * 400;
            // off the Earth map (no native village is built near them by the player coming by)
            BlockPos at = new BlockPos(800000 + (i + 1) * 320, 0, 0);
            styles.add(step(t0, (mc, s) -> s.execute(() -> {
                foundTestTown(s, at, ids[k], names[k]);
                buildStyleBlock(s, k);
            })));
            styles.add(step(t0 + 200, (mc, s) -> s.execute(() -> {
                ServerPlayer p = s.getPlayerList().getPlayers().getFirst();
                p.teleportTo(s.overworld(), ground.getX() + 4.5, ground.getY() + 4, ground.getZ() + 40.5, 180f, 8f);
            })));
            styles.add(step(t0 + 280, (mc, s) -> shot(mc, "oc_style_" + ids[k])));
            styles.add(step(t0 + 290, (mc, s) -> {
                OctocraftClient.openTownView(mc);
                TopDownCamera.INSTANCE.focusOn(ground.getX() + 4, ground.getZ() + 10);
            }));
            styles.add(step(t0 + 330, (mc, s) -> TopDownCamera.INSTANCE.setZoom(55)));
            styles.add(step(t0 + 380, (mc, s) -> shot(mc, "oc_style_" + ids[k] + "_eagle")));
            styles.add(step(t0 + 390, (mc, s) -> {
                TopDownCamera.INSTANCE.exit();
                s.execute(() -> log("citizens near " + names[k] + ": " + s.overworld().getEntitiesOfClass(
                        dev.octocraft.citizen.CitizenEntity.class, new net.minecraft.world.phys.AABB(ground).inflate(80)).size()));
            }));
        }
        all.add(new Scenario("styles", styles));
        all.add(new Scenario("picker", List.of(
                step(0, (mc, s) -> StylePickerScreen.open(BlockPos.ZERO, Direction.SOUTH, "")),
                step(30, (mc, s) -> shot(mc, "oc_picker")),
                step(35, (mc, s) -> mc.setScreen(null))
        )));
        all.add(new Scenario("gallery", gallery()));
        all.add(new Scenario("ui", uiSteps()));
        all.add(new Scenario("scroll", scrollSteps()));
        // production / production2: retired with the WW2 factories (the armoury is checked by laws/army)
        all.add(new Scenario("ships", shipSteps()));
        all.add(new Scenario("closeups", closeupSteps()));
        all.add(new Scenario("systems", systemSteps()));
        all.add(new Scenario("seats", seatSteps()));
        // retired with the WW2 vehicles (1850-1880 conversion): supply, tracerside, combat, views, sight, shells, terrain,
        // wrecks, showcase (tanks, lorries and aircraft); their step methods stay below for reference
        all.add(new Scenario("army", armySteps()));
        all.add(new Scenario("worldgen", List.of(
                step(0, (mc, s) -> s.execute(() -> locateCentre(s))),
                step(200, (mc, s) -> s.execute(() -> takeOverCentre(s))),
                step(260, (mc, s) -> shot(mc, "oc_wg_centre")),
                step(270, (mc, s) -> log("open eagle view: " + OctocraftClient.openTownView(mc))),
                step(330, (mc, s) -> shot(mc, "oc_wg_eagle"))
        )));
        all.add(new Scenario("emplace", emplaceSteps()));
        all.add(new Scenario("guns", gunSteps()));
        all.add(new Scenario("uniforms", uniformSteps()));
        all.add(new Scenario("allycoal", allyCoalSteps()));
        all.add(new Scenario("repair", repairSteps()));
        all.add(new Scenario("landwork", landworkSteps()));
        all.add(new Scenario("nationview", nationViewSteps()));
        all.add(new Scenario("jobsui", jobsUiSteps()));
        all.add(new Scenario("seaclaim", seaClaimSteps()));
        all.add(new Scenario("rural", ruralSteps()));
        all.add(new Scenario("props", propSteps()));
        all.add(new Scenario("claims", claimSteps()));
        all.add(new Scenario("maplabels", mapLabelSteps()));
        all.add(new Scenario("townorders", townOrderSteps()));
        all.add(new Scenario("field", fieldSteps()));
        all.add(new Scenario("navy", navySteps()));
        all.add(new Scenario("navylooks", navyLookSteps()));
        all.add(new Scenario("tribes", tribeSteps()));
        all.add(new Scenario("conquest", conquestSteps()));
        all.add(new Scenario("tribeslope", tribeSlopeSteps()));
        all.add(new Scenario("nomonsters", List.of(              // no monster ever enters the world; animals do
                step(20, (mc, s) -> s.execute(() -> {
                    command(s, "time set midnight");
                    player(s).teleportTo(s.overworld(), 640000.5, -60, 0.5, 0, 20);
                })),
                step(60, (mc, s) -> s.execute(() -> {
                    for (String m : new String[] {"zombie", "creeper", "skeleton", "spider", "cow"})
                        command(s, "summon minecraft:" + m + " 640004 -60 4");
                })),
                step(100, (mc, s) -> s.execute(() -> {
                    var box = new net.minecraft.world.phys.AABB(640000, -64, 0, 640008, -50, 8).inflate(16);
                    var mobs = s.overworld().getEntitiesOfClass(net.minecraft.world.entity.Mob.class, box);
                    long monsters = mobs.stream().filter(e -> e.getType().getCategory() == net.minecraft.world.entity.MobCategory.MONSTER).count();
                    long cows = mobs.stream().filter(e -> e.getType() == net.minecraft.world.entity.EntityType.COW).count();
                    log("nomonsters: monsters " + monsters + ", cows " + cows + (monsters == 0 && cows == 1 ? " PASS" : " FAIL"));
                    command(s, "time set noon");
                })))));
        all.add(new Scenario("defences", defenceSteps()));
        all.add(new Scenario("pregen", List.of(
                step(0, (mc, s) -> s.execute(() -> command(s, "octocraft pregen 16 200000 200000"))),
                step(200, (mc, s) -> s.execute(() -> command(s, "octocraft pregen status"))),
                step(600, (mc, s) -> s.execute(() -> command(s, "octocraft pregen status"))),
                step(1200, (mc, s) -> s.execute(() -> {
                    var lvl = s.overworld();
                    int have = 0;
                    for (int x = -16; x <= 16; x++)
                        for (int z = -16; z <= 16; z++)
                            if (lvl.getChunkSource().hasChunk((200000 >> 4) + x, (200000 >> 4) + z) || lvl.hasChunk((200000 >> 4) + x, (200000 >> 4) + z)) have++;
                    log("pregen: loaded now " + have + " of 1089 (finished ones unload)");
                    command(s, "octocraft pregen status");
                })))));
        all.add(new Scenario("soldiers", soldierSteps()));
        all.add(new Scenario("mounted", mountedSteps()));
        all.add(new Scenario("towing", towingSteps()));
        all.add(new Scenario("laws", lawsSteps()));
        all.add(new Scenario("slavery", slaverySteps()));
        all.add(new Scenario("economy", economySteps()));
        all.add(new Scenario("beachhead", beachSteps("beachhead", 480000, "")));
        all.add(new Scenario("beachfight", beachSteps("beachfight", 540000, "opposed")));
        all.add(new Scenario("beachcliff", beachSteps("beachcliff", 560000, "cliff")));
        all.add(new Scenario("worldmap", List.of(                // the Earth tiles bundled in the mod draw (no config copy)
                step(20, (mc, s) -> {
                    dev.octocraft.client.worldmap.WorldMapScreen.focus(3500, 2000, 12);
                    mc.setScreen(new dev.octocraft.client.worldmap.WorldMapScreen(null));
                }),
                step(140, (mc, s) -> {
                    log("worldmap: tiles present " + dev.octocraft.client.worldmap.MapTiles.present + ", levels " + dev.octocraft.client.worldmap.MapTiles.levels);
                    shot(mc, "oc_worldmap_bundled");
                    dev.octocraft.client.worldmap.WorldMapScreen.showResources(true);
                    mc.setScreen(new dev.octocraft.client.worldmap.WorldMapScreen(null));
                }),
                step(200, (mc, s) -> shot(mc, "oc_worldmap_resources")),
                step(204, (mc, s) -> dev.octocraft.client.worldmap.ResourcePanel.only("iron")),
                step(208, (mc, s) -> shot(mc, "oc_worldmap_iron")),
                step(214, (mc, s) -> {
                    dev.octocraft.client.worldmap.WorldMapScreen.showResources(false);
                    mc.setScreen(null);
                }))));
        all.add(new Scenario("remote", remoteSteps()));
        all.add(new Scenario("roadbuild", roadBuildSteps()));
        all.add(new Scenario("fieldarms", fieldArmsSteps()));
        all.add(new Scenario("chargerun", chargeRunSteps()));
        all.add(new Scenario("brigade", brigadeSteps()));
        all.add(new Scenario("flags", flagSteps()));
        all.add(new Scenario("states", stateSteps()));
        all.add(new Scenario("occupation", occupationSteps()));
        all.add(new Scenario("council", councilSteps()));
        all.add(new Scenario("market", marketSteps()));
        all.add(new Scenario("longbattle", longBattleSteps()));
        all.add(new Scenario("battleview", battleViewSteps()));
        all.add(new Scenario("generalfield", generalFieldSteps()));
        all.add(new Scenario("showcase", showcaseSteps(false)));          // not a test: everything to play with, on the 1:500 map
        all.add(new Scenario("showcasecheck", showcaseSteps(true)));
        all.add(new Scenario("militarysandbox", militarySandboxSteps()));   // not a test: two armies to command by hand
        all.add(new Scenario("roadworks", roadWorksSteps()));   // viaducts, cuttings and tunnels (Q12)
        all.add(new Scenario("settlership", settlerShipSteps()));   // settlers from the map, and their ship at sea
        all.add(new Scenario("houses", houseSteps()));
        all.add(new Scenario("pathing", pathingSteps()));
        all.add(new Scenario("coal", coalSteps()));
        all.add(new Scenario("blockade", blockadeSteps()));
        all.add(new Scenario("supply03", supply03Steps()));
        all.add(new Scenario("subjects", subjectSteps()));
        all.add(new Scenario("nativediplo", nativeDiploSteps()));
        all.add(new Scenario("fodder", fodderSteps()));
        all.add(new Scenario("rations", rationSteps()));
        all.add(new Scenario("cavalry", cavalrySteps()));
        all.add(new Scenario("generals", generalSteps()));
        all.add(new Scenario("uiwidgets", uiWidgetSteps()));
        all.add(new Scenario("generalcommand", generalCommandSteps()));
        all.add(new Scenario("culture", cultureSteps()));
        all.add(new Scenario("generalskills", generalSkillSteps()));
        all.add(new Scenario("bondedtrade", bondedTradeSteps()));
        all.add(new Scenario("nativestates", nativeStatesSteps()));
        all.add(new Scenario("seasons", seasonsSteps()));
        all.add(new Scenario("frigates", frigateSteps()));
        all.add(new Scenario("shipnames", shipNameSteps()));
        all.add(new Scenario("admirals", admiralSteps()));
        all.add(new Scenario("fasttravel", fastTravelSteps()));
        all.add(new Scenario("armybuilder", armyBuilderSteps()));
        all.add(new Scenario("detach", detachSteps()));
        all.add(new Scenario("formations", formationSteps()));
        all.add(new Scenario("facing", facingSteps()));
        all.add(new Scenario("morale", moraleSteps()));
        all.add(new Scenario("firecontrol", fireControlSteps()));
        all.add(new Scenario("charge", chargeSteps()));
        all.add(new Scenario("orderqueue", orderQueueSteps()));
        all.add(new Scenario("navalsail", navalSailSteps()));
        all.add(new Scenario("broadside", broadsideSteps()));
        all.add(new Scenario("boarding", boardingSteps()));
        all.add(new Scenario("barracks", barracksSteps()));
        all.add(new Scenario("milpath", milPathSteps()));   // military march routes (war.March)
        all.add(new Scenario("kit", kitSteps()));        // last: it founds a town of its own when no test town exists
        return all;
    }

    /** Places housing (east), canteen (west) and a street in front of the hall, finished, with residents. */
    private static void buildStyleBlock(MinecraftServer s, int k) {
        ServerPlayer p = s.getPlayerList().getPlayers().getFirst();
        TownRecord town = OctoWorld.get(s).towns().stream().filter(t -> t.centre().distSqr(ground) < 40 * 40).findFirst().orElseThrow();
        ServerLevel level = s.overworld();
        int y = ground.getY();
        var housing = BuildingTypes.get(Octocraft.id("workers_housing")).orElseThrow();
        var canteen = BuildingTypes.get(Octocraft.id("workers_canteen")).orElseThrow();
        TownState st = TownData.get(s).state(town.id());
        // raise the tier so each style can show a better street (cobbled needs town, paved needs city)
        OctoWorld.get(s).setTier(s, town, k == 1 || k == 4 ? dev.octocraft.world.SettlementTier.CITY : dev.octocraft.world.SettlementTier.TOWN);
        town = OctoWorld.get(s).towns().stream().filter(t -> t.centre().distSqr(ground) < 40 * 40).findFirst().orElseThrow();
        // housing designs 0 and 1 east of the hall, the canteen west, a street in front
        int hx = ground.getX() + 12;
        for (int v = 0; v < Math.min(2, housing.variantCount(st.style)); v++) {
            var ht = housing.template(st.style, v);
            log("style " + st.style + ": housing " + v + " " + TownService.placeBuilding(p, town.id(), housing.id(), v,
                    new BlockPos(hx, y, ground.getZ() + 16 - ht.sizeZ), net.minecraft.world.level.block.Rotation.NONE));
            hx += ht.sizeX + 2;
        }
        var ct = canteen.template(st.style);
        log("style " + st.style + ": canteen " + TownService.placeBuilding(p, town.id(), canteen.id(), 0,
                new BlockPos(ground.getX() - 10 - ct.sizeX, y, ground.getZ() + 16 - ct.sizeZ), net.minecraft.world.level.block.Rotation.NONE));
        log("style " + st.style + ": road " + TownService.placeRoad(p, town.id(), k == 1 || k == 4 ? "paved_road" : k == 5 ? "gravel_road" : "cobbled_street",
                ground.getX() - 30, ground.getZ() + 18, ground.getX() + 31, ground.getZ() + 18, 5));
        for (int cx = (ground.getX() - 48) >> 4; cx <= (ground.getX() + 48) >> 4; cx++)   // load the area so roads can finish
            for (int cz = (ground.getZ() - 48) >> 4; cz <= (ground.getZ() + 48) >> 4; cz++) level.getChunk(cx, cz);
        fastForward(s, 8000);
        st.population = 24;
        TownService.recompute(st);
    }

    /** Aims the camera and the virtual cursor at a ground spot without changing the selection. */
    private static void aimAt(Minecraft mc, BlockPos at) {
        TopDownCamera cam = TopDownCamera.INSTANCE;
        cam.focusOn(at.getX() + 0.5, at.getZ() + 0.5);
        cam.setZoom(60);
        mode().debugCursor = new double[]{mc.getWindow().getGuiScaledWidth() / 2.0, mc.getWindow().getGuiScaledHeight() / 2.0};
    }

    private static TownBuildMode mode() {
        return (TownBuildMode) TopDownCamera.INSTANCE.mode();
    }

    /** Points the camera at a ground spot, selects a building, and fixes the virtual cursor at the screen centre. */
    private static void aim(Minecraft mc, BlockPos at, ResourceLocation type) {
        TopDownCamera cam = TopDownCamera.INSTANCE;
        cam.focusOn(at.getX() + 0.5, at.getZ() + 0.5);
        cam.setZoom(50);
        TownBuildMode m = mode();
        m.select(type);
        m.debugCursor = new double[]{mc.getWindow().getGuiScaledWidth() / 2.0, mc.getWindow().getGuiScaledHeight() / 2.0};
    }

    private static void clickCentre(Minecraft mc) {
        var cam = TopDownCamera.INSTANCE;
        log("place " + mode().selected());
        cam.mode().mouseClicked(mc.getWindow().getGuiScaledWidth() / 2.0, mc.getWindow().getGuiScaledHeight() / 2.0, 0, cam);
    }

    private static void foundTestTown(MinecraftServer s, BlockPos at, String style, String name) {
        ServerLevel level = s.overworld();
        level.setDayTime(3000);
        s.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(false, s);
        ServerPlayer p = s.getPlayerList().getPlayers().getFirst();
        p.setGameMode(GameType.CREATIVE);
        p.getAbilities().flying = true;
        p.onUpdateAbilities();
        level.getChunkAt(at);                                            // generate the chunk before reading its height
        p.teleportTo(level, at.getX() + 0.5, 0, at.getZ() + 22.5, 180f, 10f);
        ground = new BlockPos(at.getX(), level.getHeight(Heightmap.Types.MOTION_BLOCKING, at.getX(), at.getZ()) - 1, at.getZ());
        p.teleportTo(level, at.getX() + 0.5, ground.getY() + 4, at.getZ() + 22.5, 180f, 10f);
        townsWithoutNation();
        // a nation's later towns come by settler convoy; a test town is founded on the spot (as a player without a
        // nation would), then handed to the player's nation
        var ws = dev.octocraft.world.OctoWorldData.get(s).state;
        var had = ws.nationOf(p.getUUID());
        if (had != null) had.members.remove(p.getUUID());
        net.minecraft.network.chat.Component err;
        try {
            err = TownService.foundTown(p, level, ground, Direction.SOUTH, name, style);
        } finally {
            if (had != null) had.members.add(p.getUUID());
        }
        if (err == null && had != null)
            OctoWorld.get(s).towns().stream().filter(t -> t.name().equals(name)).findFirst()
                    .ifPresent(t -> OctoWorld.get(s).setNation(s, t, had.id));
        log("found town " + name + " (" + style + ") -> " + (err == null ? "ok" : err.getString()));
        TownRecord town = OctoWorld.get(s).towns().stream().filter(t -> t.name().equals(name)).findFirst().orElseThrow();
        TownState st = TownData.get(s).state(town.id());
        // a generous test stockpile (bypasses the storage limit on purpose)
        for (var it : List.of(Items.BRICKS, Items.COBBLESTONE, Items.OAK_PLANKS, Items.OAK_LOG, Items.GLASS, Items.IRON_INGOT,
                Items.RAW_IRON, Items.COAL, Items.STONE_BRICKS))
            st.stockpile.merge(TownState.key(it), 1500, Integer::sum);
        if (p.getInventory().countItem(ModItems.TOWN_CHARTER.get()) == 0) {
            p.getInventory().add(new ItemStack(ModItems.TOWN_CHARTER.get()));
            p.getInventory().add(new ItemStack(ModItems.SUPPLY_CRATE.get(), 4));
        }
        log("town " + town.name() + " centre " + town.centre() + " claims " + town.claims().size() + " tier " + town.tier());
    }

    private static void fastForward(MinecraftServer s, int steps) {
        ServerLevel level = s.overworld();
        for (TownState st : TownData.get(s).all()) {
            for (PlacedBuilding b : st.buildings) {
                var e = BuildingTypes.get(b.type);
                if (e.isEmpty()) continue;
                for (int i = 0; i < steps && !b.complete; i++) TownService.buildStep(level, st, b, e.get());
            }
            for (var r : st.roads)
                for (int i = 0; i < steps && !r.complete; i++) TownService.roadStep(level, st, r);
            TownService.recompute(st);
        }
        log("fast-forward done");
    }

    private static void logTown(MinecraftServer s, String when) {
        for (TownRecord town : OctoWorld.get(s).towns()) {
            TownState st = TownData.get(s).state(town.id());
            var x = st.stats;
            log(when + ": " + town.name() + " " + town.tier() + " pop " + x.population + "/" + x.housing + " jobs " + x.employed + "/" + x.jobs
                    + " happy " + x.happiness + " (" + x.needsText() + ") stored " + x.stored + "/" + x.storage);
            log("  style " + st.style + ", supplies: " + dev.octocraft.town.Defs.SUPPLIES.server().entrySet().stream()
                    .map(e -> e.getKey() + "=" + st.supply(e.getValue())).toList());
            for (var r : st.roads) log("  road #" + r.id + " " + r.type + " w" + r.width + " complete=" + r.complete + " status=" + r.status);
            for (PlacedBuilding b : st.buildings)
                log("  #" + b.id + " " + b.type.getPath() + " complete=" + b.complete + " placed=" + b.placed + " staffed=" + b.staffed + " status=" + b.status);
            log("  charcoal=" + st.count(Items.CHARCOAL) + " iron_ingot=" + st.count(Items.IRON_INGOT) + " oak_log=" + st.count(Items.OAK_LOG));
        }
    }

    private static void command(MinecraftServer s, String cmd) {
        ServerPlayer p = s.getPlayerList().getPlayers().getFirst();
        s.getCommands().performPrefixedCommand(p.createCommandSourceStack().withSuppressedOutput().withPermission(4), cmd);
        log("command /" + cmd);
    }

    // ---------------------------------------------------------------- gallery

    /** One placed design for the gallery: where it stands and its size. */
    private record View(String name, BuildingTypes.Entry entry, String style, int variant, int x, int z, int sx, int sy, int sz) {}

    private static final List<View> VIEWS = new ArrayList<>();
    private static int galleryY;

    /** Every design of every style in rows (one row per style, one for style-neutral buildings), a shot each. */
    private static List<Step> gallery() {
        VIEWS.clear();
        List<String> styles = new ArrayList<>(dev.octocraft.town.Defs.STYLES.server().keySet());
        styles.sort(Comparator.comparingInt(k -> dev.octocraft.town.Defs.STYLES.server().get(k).order()));
        styles.add("");
        List<BuildingTypes.Entry> entries = new ArrayList<>(BuildingTypes.server().values());
        entries.sort(Comparator.comparing((BuildingTypes.Entry e) -> e.type().category()).thenComparing(e -> e.id().getPath()));
        int z = 0;
        for (String style : styles) {
            int x = 0;
            for (var e : entries) {
                boolean neutral = !e.variants().keySet().stream().anyMatch(k -> !k.isEmpty());
                if (style.isEmpty() != neutral || (!style.isEmpty() && !e.hasStyle(style))) continue;
                for (int v = 0; v < e.variantCount(style); v++) {
                    var t = e.template(style, v);
                    String name = (style.isEmpty() ? "industry" : style) + "_" + e.id().getPath() + (e.variantCount(style) > 1 ? "_" + v : "");
                    VIEWS.add(new View(name, e, style, v, x, z, t.sizeX, t.sizeY, t.sizeZ));
                    x += t.sizeX + 10;
                }
            }
            z += 110;
        }
        List<Step> steps = new ArrayList<>();
        steps.add(step(0, (mc, s) -> s.execute(() -> placeGallery(s))));
        int t = 60;
        for (View v : VIEWS) {
            steps.add(step(t, (mc, s) -> s.execute(() -> viewGallery(s, v))));
            steps.add(step(t + 22, (mc, s) -> shot(mc, "oc_gal_" + v.name())));
            t += 28;
        }
        return steps;
    }

    private static void placeGallery(MinecraftServer s) {
        ServerLevel level = s.overworld();
        level.setDayTime(5000);
        s.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(false, s);
        ServerPlayer p = s.getPlayerList().getPlayers().getFirst();
        p.setGameMode(GameType.SPECTATOR);
        Minecraft.getInstance().execute(() -> {                     // a normal lens for the pictures
            Minecraft.getInstance().options.fov().set(60);
            Minecraft.getInstance().options.fovEffectScale().set(0.0);
        });
        level.getChunkAt(BlockPos.ZERO);
        galleryY = level.getHeight(Heightmap.Types.MOTION_BLOCKING, 0, 0) - 1;
        for (View v : VIEWS) {
            for (int cx = v.x() >> 4; cx <= (v.x() + v.sx()) >> 4; cx++)
                for (int cz = v.z() >> 4; cz <= (v.z() + v.sz()) >> 4; cz++) level.getChunk(cx, cz);
            var t = v.entry().template(v.style(), v.variant());
            BlockPos origin = new BlockPos(v.x(), galleryY, v.z());
            for (int i = 0; i < t.steps(); i++)
                level.setBlock(t.worldPos(i, origin, net.minecraft.world.level.block.Rotation.NONE),
                        t.worldState(i, net.minecraft.world.level.block.Rotation.NONE), 2 | 16);
        }
        log("gallery: placed " + VIEWS.size() + " designs");
    }

    private static void viewGallery(MinecraftServer s, View v) {
        ServerPlayer p = s.getPlayerList().getPlayers().getFirst();
        double cx = v.x() + v.sx() / 2.0, cz = v.z() + v.sz() / 2.0;
        double size = Math.max(v.sx() * 0.8, v.sy() * 0.95) + 5;
        double ex = cx + size * 0.4, ey = galleryY + v.sy() * 0.4 + size * 0.3, ez = v.z() + v.sz() + size * 0.75;
        double tx = cx, ty = galleryY + v.sy() * 0.4, tz = cz;
        double dx = tx - ex, dy = ty - ey, dz = tz - ez;
        float yaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
        float pitch = (float) -Math.toDegrees(Math.atan2(dy, Math.sqrt(dx * dx + dz * dz)));
        p.teleportTo(s.overworld(), ex, ey, ez, yaw, pitch);
    }

    // ---------------------------------------------------------------- UI at several window sizes

    private static List<Step> uiSteps() {
        List<Step> steps = new ArrayList<>();
        steps.add(step(0, (mc, s) -> s.execute(() -> {
            foundTestTown(s, new BlockPos(0, 0, -640), "french", "Bellerive");
            TownRecord town = OctoWorld.get(s).towns().stream().filter(t -> t.name().equals("Bellerive")).findFirst().orElseThrow();
            OctoWorld.get(s).setTier(s, town, dev.octocraft.world.SettlementTier.CITY);
            TownState st = TownData.get(s).state(town.id());
            st.population = 60;
            TownService.recompute(st);
        })));
        steps.add(step(40, (mc, s) -> OctocraftClient.openTownView(mc)));
        int[][] sizes = {{1600, 900}, {1280, 720}, {1024, 768}, {1920, 1080}};
        int t = 80;
        for (int[] sz : sizes) {
            String tag = sz[0] + "x" + sz[1];
            steps.add(step(t, (mc, s) -> {
                org.lwjgl.glfw.GLFW.glfwSetWindowSize(mc.getWindow().getWindow(), sz[0], sz[1]);
            }));
            steps.add(step(t + 20, (mc, s) -> {
                aim(mc, ground.offset(22, 0, 4), Octocraft.id("workers_housing"));
                mode().setVariant(1);
            }));
            steps.add(step(t + 45, (mc, s) -> shot(mc, "oc_ui_" + tag + "_housing")));
            steps.add(step(t + 50, (mc, s) -> aim(mc, ground.offset(-24, 0, 4), Octocraft.id("vehicle_plant"))));
            steps.add(step(t + 75, (mc, s) -> shot(mc, "oc_ui_" + tag + "_military")));
            steps.add(step(t + 80, (mc, s) -> {
                mode().select(null);
                mode().showLevelPanel();
            }));
            steps.add(step(t + 100, (mc, s) -> shot(mc, "oc_ui_" + tag + "_level")));
            steps.add(step(t + 105, (mc, s) -> {
                mode().select(Octocraft.id("church"));
                mode().select(null);
                // hover the town hall from near the right edge of the map view: the tooltip must stay inside
                TopDownCamera.INSTANCE.focusOn(ground.getX() - 18, ground.getZ());
                TopDownCamera.INSTANCE.setZoom(50);
            }));
            steps.add(step(t + 120, (mc, s) -> {
                // find the right-most cursor spot over the hall, so the tooltip is pushed against the edge
                int gw = mc.getWindow().getGuiScaledWidth(), gh = mc.getWindow().getGuiScaledHeight();
                double[] best = null;
                for (int y = gh / 4; y < gh * 3 / 4 && best == null; y += 6)
                    for (int x = gw - 4; x > gw / 3; x -= 4) {
                        mode().debugCursor = new double[]{x, y};
                        mode().tick(TopDownCamera.INSTANCE);
                        if (mode().hovered() >= 0) { best = new double[]{x, y}; break; }
                    }
                mode().debugCursor = best != null ? best : new double[]{gw * 0.62, gh * 0.5};
                Octocraft.LOGGER.info("DEVTEST tooltip cursor {} hit={}", java.util.Arrays.toString(mode().debugCursor), best != null);
            }));
            steps.add(step(t + 130, (mc, s) -> shot(mc, "oc_ui_" + tag + "_tooltip")));
            t += 140;
        }
        steps.add(step(t, (mc, s) -> org.lwjgl.glfw.GLFW.glfwSetWindowSize(mc.getWindow().getWindow(), 1600, 900)));
        return steps;
    }

    /** the town view's right panel and the diplomacy screen scroll instead of cutting off what doesn't fit */
    private static List<Step> scrollSteps() {
        List<Step> steps = new ArrayList<>();
        steps.add(step(0, (mc, s) -> s.execute(() -> {
            ServerPlayer p = player(s);
            var w = dev.octocraft.world.OctoWorldData.get(s).state;
            if (w.nationOf(p.getUUID()) == null) dev.octocraft.world.TerritoryService.createNation(p, "Scrollland", 0x3060C0, "french");
            for (int i = 0; i < 30; i++) {                    // enough nations to overflow the list
                var other = new dev.octocraft.world.Nation(java.util.UUID.randomUUID(), "Nation " + (i + 1), 0x40A040 + i * 0x0A0A00, java.util.UUID.randomUUID());
                w.nations.put(other.id, other);
            }
            foundTestTown(s, new BlockPos(820000, 0, -640), "french", "Scrollton");     // apart from the ui test's Bellerive
            TownRecord town = OctoWorld.get(s).towns().stream().filter(t -> t.name().equals("Scrollton")).findFirst().orElseThrow();
            OctoWorld.get(s).setTier(s, town, dev.octocraft.world.SettlementTier.CITY);
            dev.octocraft.network.OctoNetwork.syncAll(s);
        })));
        steps.add(step(40, (mc, s) -> {                     // a big GUI scale on a 1080p screen: the tightest fit
            org.lwjgl.glfw.GLFW.glfwSetWindowSize(mc.getWindow().getWindow(), 1920, 1080);
            mc.options.guiScale().set(4);
            mc.resizeDisplay();
        }));
        steps.add(step(60, (mc, s) -> OctocraftClient.openTownView(mc)));
        steps.add(step(90, (mc, s) -> mode().select(Octocraft.id("works"))));
        steps.add(step(110, (mc, s) -> { log("scroll works panel " + mode().rightScrollInfo()); shot(mc, "oc_scroll_panel_top"); }));
        steps.add(step(115, (mc, s) -> mode().scrollRightToEnd(true)));
        steps.add(step(130, (mc, s) -> { log("scroll works panel " + mode().rightScrollInfo()); shot(mc, "oc_scroll_panel_end"); }));
        steps.add(step(135, (mc, s) -> {
            mode().select(null);
            mode().showLevelPanel();
        }));
        steps.add(step(150, (mc, s) -> { mode().scrollRightToEnd(true); }));
        steps.add(step(160, (mc, s) -> { log("scroll level panel " + mode().rightScrollInfo()); shot(mc, "oc_scroll_level_end"); }));
        steps.add(step(170, (mc, s) -> mc.setScreen(new DiplomacyScreen(null, null))));
        steps.add(step(190, (mc, s) -> shot(mc, "oc_scroll_diplo_top")));
        steps.add(step(195, (mc, s) -> {
            if (mc.screen instanceof DiplomacyScreen d) {
                double cx = mc.getWindow().getGuiScaledWidth() / 2.0, my = mc.getWindow().getGuiScaledHeight() / 2.0;
                for (int i = 0; i < 30; i++) d.mouseScrolled(cx + 100, my, 0, -1);     // the nation's page to its end
                for (int i = 0; i < 30; i++) d.mouseScrolled(cx - 200, my, 0, -1);     // the list (left column) to its end
            }
        }));
        steps.add(step(215, (mc, s) -> shot(mc, "oc_scroll_diplo_end")));
        steps.add(step(220, (mc, s) -> {
            mc.setScreen(null);
            mc.options.guiScale().set(0);
            org.lwjgl.glfw.GLFW.glfwSetWindowSize(mc.getWindow().getWindow(), 1600, 900);
            mc.resizeDisplay();
        }));
        return steps;
    }

    // ---------------------------------------------------------------- production lines

    /** places a building on the first spot around the town centre that passes the placement rules; its id or -1 */
    private static int placeAnywhere(MinecraftServer s, TownRecord town, String type) {
        ServerPlayer p = s.getPlayerList().getPlayers().getFirst();
        ServerLevel level = s.overworld();
        var entry = BuildingTypes.get(Octocraft.id(type)).orElse(null);
        if (entry == null) {
            log("production: unknown building " + type);
            return -1;
        }
        TownState st = TownData.get(s).state(town.id());
        var tpl = entry.template(st.style, 0);
        for (int r = 1; r <= 5; r++)
            for (int dx = -r; dx <= r; dx++)
                for (int dz = -r; dz <= r; dz++) {
                    if (Math.max(Math.abs(dx), Math.abs(dz)) != r) continue;
                    int x = town.centre().getX() + dx * 30, z = town.centre().getZ() + dz * 30;
                    level.getChunkAt(new BlockPos(x, 0, z));
                    int y = dev.octocraft.town.Ground.groundY(level, x, z);
                    BlockPos origin = tpl.originCentredOn(new BlockPos(x, y, z), net.minecraft.world.level.block.Rotation.NONE);
                    int before = st.nextBuildingId;
                    var err = TownService.placeBuilding(p, town.id(), Octocraft.id(type), 0, origin, net.minecraft.world.level.block.Rotation.NONE);
                    if (err == null) return before;
                }
        log("production: no room for " + type);
        return -1;
    }

    private static BlockPos centrePos;

    private static void locateCentre(MinecraftServer s) {
        ServerLevel level = s.overworld();
        var reg = level.registryAccess().registryOrThrow(Registries.STRUCTURE);
        var holder = reg.getHolderOrThrow(ResourceKey.create(Registries.STRUCTURE, Octocraft.id("town_centre")));
        var found = level.getChunkSource().getGenerator().findNearestMapStructure(level, HolderSet.direct(holder), BlockPos.ZERO, 100, false);
        if (found == null) {
            log("worldgen: no town centre found within 100 chunks");
            return;
        }
        centrePos = found.getFirst();
        log("worldgen: town centre near " + centrePos);
        ServerPlayer p = s.getPlayerList().getPlayers().getFirst();
        p.setGameMode(GameType.CREATIVE);
        p.getAbilities().flying = true;
        p.onUpdateAbilities();
        level.setDayTime(3000);
        p.teleportTo(level, centrePos.getX() + 0.5, 200, centrePos.getZ() + 0.5, 0f, 60f);
    }

    private static void takeOverCentre(MinecraftServer s) {
        if (centrePos == null) return;
        ServerLevel level = s.overworld();
        BlockPos desk = null;
        // The located position has y=0; search a band around the actual surface.
        int surface = level.getHeight(Heightmap.Types.WORLD_SURFACE, centrePos.getX(), centrePos.getZ());
        for (BlockPos p : BlockPos.betweenClosed(centrePos.getX() - 24, surface - 16, centrePos.getZ() - 24,
                centrePos.getX() + 24, surface + 16, centrePos.getZ() + 24))
            if (level.getBlockState(p).is(ModBlocks.TOWN_REGISTRY.get())) {
                desk = p.immutable();
                break;
            }
        if (desk == null) {
            log("worldgen: no registry desk found near " + centrePos);
            return;
        }
        ServerPlayer p = s.getPlayerList().getPlayers().getFirst();
        p.teleportTo(level, desk.getX() + 0.5, desk.getY() + 20, desk.getZ() + 18.5, 180f, 35f);
        townsWithoutNation();
        var err = TownService.takeOver(p, level, desk, "Ravensholm");
        log("worldgen: takeover at " + desk + " -> " + (err == null ? "ok" : err.getString()));
        OctoWorld.get(s).towns().forEach(t -> log("worldgen: town " + t.name() + " owner=" + t.nation() + " claims=" + t.claims().size()));
        TownRecord town = OctoWorld.get(s).towns().stream().filter(t -> t.name().equals("Ravensholm")).findFirst()
                .orElse(OctoWorld.get(s).towns().iterator().next());
        TownState st = TownData.get(s).state(town.id());
        st.buildings.forEach(b -> log("worldgen: building " + b.type + " style " + b.style + " origin " + b.origin + " rot " + b.rotation));
    }

    /** The city-builder scenarios test towns on their own, without a nation (in memory; the file keeps its value). */
    private static void townsWithoutNation() {
        if (dev.octocraft.OctoConfig.TOWNS_NEED_NATION.get()) {
            dev.octocraft.OctoConfig.TOWNS_NEED_NATION.set(false);
            log("townsNeedNation set to false for this run");
        }
    }

    private static void log(String msg) {
        Octocraft.LOGGER.info("DEVTEST {}", msg);
    }

    /** beyond the copied part of the map: open sea at the map's sea level */
    private static net.minecraft.world.level.levelgen.WorldDimensions seaAround(net.minecraft.core.RegistryAccess ra) {
        var dims = ra.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions();
        var biomes = ra.lookupOrThrow(Registries.BIOME);
        var flat = net.minecraft.world.level.levelgen.flat.FlatLevelGeneratorSettings.getDefault(biomes,
                        ra.lookupOrThrow(Registries.STRUCTURE_SET), ra.lookupOrThrow(Registries.PLACED_FEATURE))
                .withBiomeAndLayers(List.of(new net.minecraft.world.level.levelgen.flat.FlatLayerInfo(110, net.minecraft.world.level.block.Blocks.STONE),
                                new net.minecraft.world.level.levelgen.flat.FlatLayerInfo(17, net.minecraft.world.level.block.Blocks.WATER)),
                        java.util.Optional.empty(), biomes.getOrThrow(net.minecraft.world.level.biome.Biomes.OCEAN));
        return dims.replaceOverworldGenerator(ra, new net.minecraft.world.level.levelgen.FlatLevelSource(flat));
    }

    private static void createWorld(Minecraft mc, ResourceKey<WorldPreset> preset) {
        Path dir = mc.gameDirectory.toPath().resolve("saves").resolve(WORLD);
        if (Files.exists(dir)) {
            try (Stream<Path> st = Files.walk(dir)) {
                st.sorted(Comparator.reverseOrder()).forEach(p -> p.toFile().delete());
            } catch (IOException e) {
                Octocraft.LOGGER.error("DEVTEST could not delete old world", e);
            }
        }
        boolean earth = tests.startsWith("showcase");
        if (earth) {                                                     // the part of the real map it is played on
            Path from = mc.gameDirectory.toPath().resolve("regions"), to = dir.resolve("region");
            try (Stream<Path> st = Files.list(from)) {
                Files.createDirectories(to);
                for (Path p : st.toList()) Files.copy(p, to.resolve(p.getFileName().toString()));
            } catch (IOException e) {
                Octocraft.LOGGER.error("DEVTEST no map regions in {}", from, e);
            }
        }
        GameRules rules = new GameRules();
        rules.getRule(GameRules.RULE_DAYLIGHT).set(false, null);
        rules.getRule(GameRules.RULE_WEATHER_CYCLE).set(false, null);
        LevelSettings settings = new LevelSettings(WORLD, GameType.CREATIVE, false, Difficulty.PEACEFUL, true, rules, WorldDataConfiguration.DEFAULT);
        mc.createWorldOpenFlows().createFreshLevel(WORLD, settings, new WorldOptions(20250607L, true, false),
                ra -> earth ? seaAround(ra) : ra.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(preset).value().createWorldDimensions(),
                new TitleScreen());
    }

    // ---------------------------------------------------------------- combat: tank against tank, then a bomber

    private static double groundY;

    /** the vehicle the test player just spawned with /octocraft combat (the newest of that model) */
    private static dev.octocraft.vehicle.VehicleEntity newest(ServerLevel level, String model) {
        dev.octocraft.vehicle.VehicleEntity best = null;
        for (var e : level.getAllEntities())
            if (e instanceof dev.octocraft.vehicle.VehicleEntity v && v.model().equals(model) && (best == null || v.getId() > best.getId())) best = v;
        return best;
    }

    private static ServerPlayer player(MinecraftServer s) { return s.getPlayerList().getPlayers().getFirst(); }

    // ---------------------------------------------------------------- ships: walk the deck, take the helm

    private static int shipId = -1, pigId = -1;

    private static void logDeck(MinecraftServer s, String when) {
        var level = s.overworld();
        ServerPlayer p = player(s);
        if (!(level.getEntity(shipId) instanceof dev.octocraft.vehicle.VehicleEntity v)) { log(when + ": no ship"); return; }
        String pig = level.getEntity(pigId) instanceof net.minecraft.world.entity.Entity e
                ? String.format("stand rel %.2f,%.2f,%.2f", e.getX() - v.getX(), e.getY() - v.getY(), e.getZ() - v.getZ()) : "no pig";
        log(String.format("%s: ship %s at %.2f,%.2f,%.2f yaw %.1f L=%.1f; player rel %.2f,%.2f,%.2f onGround=%s riding=%s; %s", when, v.model(),
                v.getX(), v.getY(), v.getZ(), v.getYRot(), v.size().length(), p.getX() - v.getX(), p.getY() - v.getY(), p.getZ() - v.getZ(),
                p.onGround(), p.getVehicle() != null, pig));
    }

    private static List<Step> shipSteps() {
        List<Step> st = new ArrayList<>();
        st.add(step(0, (mc, s) -> s.execute(() -> {
            ServerPlayer p = player(s);
            command(s, "gamemode creative");
            p.teleportTo(p.serverLevel(), 220.5, -60, -50.5, 0, 0);
        })));
        st.add(step(8, (mc, s) -> s.execute(() -> command(s, "fill 180 -63 -60 260 -61 20 water"))));   // a pool to float her in (chunks loaded now)
        st.add(step(14, (mc, s) -> s.execute(() -> {
            ServerPlayer p = player(s);
            dev.octocraft.vehicle.Convoys.testUnit(p, "ship_clipper");
            var v = newest(p.serverLevel(), "ship_clipper");
            shipId = v.getId();
            logDeck(s, "ship placed");
        })));
        st.add(step(30, (mc, s) -> { mc.player.setXRot(10); mc.options.setCameraType(net.minecraft.client.CameraType.FIRST_PERSON); }));
        st.add(step(40, (mc, s) -> shot(mc, "oc_ship_side")));
        st.add(step(45, (mc, s) -> s.execute(() -> {                   // up onto the deck amidships
            var v = (dev.octocraft.vehicle.VehicleEntity) s.overworld().getEntity(shipId);
            ServerPlayer p = player(s);
            command(s, "gamemode survival");
            p.teleportTo(p.serverLevel(), v.getX(), v.getY() + 6, v.getZ(), v.getYRot(), 10);
        })));
        st.add(step(85, (mc, s) -> s.execute(() -> logDeck(s, "player dropped on deck"))));
        st.add(step(86, (mc, s) -> shot(mc, "oc_ship_deck")));
        st.add(step(90, (mc, s) -> s.execute(() -> {
            var v = (dev.octocraft.vehicle.VehicleEntity) s.overworld().getEntity(shipId);
            double[] f = v.forward();
            var pig = net.minecraft.world.entity.EntityType.ARMOR_STAND.create(s.overworld());   // stands still, falls like anything
            pig.moveTo(v.getX() - f[0] * 8, v.getY() + 7, v.getZ() - f[1] * 8, 0, 0);
            s.overworld().addFreshEntity(pig);
            pigId = pig.getId();
        })));
        st.add(step(120, (mc, s) -> s.execute(() -> {
            logDeck(s, "pig dropped on deck");
            var v = (dev.octocraft.vehicle.VehicleEntity) s.overworld().getEntity(shipId);
            log("take the helm: " + v.interact(player(s), net.minecraft.world.InteractionHand.MAIN_HAND));
        })));
        for (int t = 125; t < 215; t += 2)                             // full ahead, a little starboard helm
            st.add(step(t, (mc, s) -> {
                if (mc.level.getEntity(shipId) instanceof dev.octocraft.vehicle.VehicleEntity v && v.isControlledByLocalInstance()) {
                    v.speed = 0.25;
                    v.setYRot(v.getYRot() + 0.4f);
                }
            }));
        st.add(step(160, (mc, s) -> { mc.options.setCameraType(net.minecraft.client.CameraType.THIRD_PERSON_BACK); mc.player.setXRot(15); }));
        st.add(step(170, (mc, s) -> shot(mc, "oc_ship_helm_orbit")));
        st.add(step(175, (mc, s) -> mc.options.setCameraType(net.minecraft.client.CameraType.FIRST_PERSON)));
        st.add(step(185, (mc, s) -> shot(mc, "oc_ship_bridge")));
        st.add(step(215, (mc, s) -> s.execute(() -> logDeck(s, "after steaming"))));
        st.add(step(220, (mc, s) -> s.execute(() -> { player(s).stopRiding(); command(s, "gamemode creative"); })));
        st.add(step(240, (mc, s) -> s.execute(() -> logDeck(s, "left the helm"))));
        return st;
    }

    // ---------------------------------------------------------------- views: the driver's eyes and the orbit camera

    // ---------------------------------------------------------------- every service the UI drives, through the same calls

    private static void tryLog(String what, Runnable r) {
        try { r.run(); } catch (Throwable t) { log("systems: " + what + " THREW " + t); Octocraft.LOGGER.error("DEVTEST systems " + what, t); }
    }

    private static String nationState(MinecraftServer s) {
        var w = dev.octocraft.world.OctoWorldData.get(s).state;
        var n = w.nationOf(player(s).getUUID());
        if (n == null) return "no nation";
        var f = w.factionOf(n.id);
        long towns = OctoWorld.get(s).towns().stream().filter(t -> n.id.equals(t.nation())).count();
        long fr = w.freight.stream().filter(x -> n.id.equals(x.nation)).count();
        return String.format("nation %s claims=%d towns=%d faction=%s pp=%.0f pending=%s routes=%d freight=%d",
                n.name, w.claimCount(n.id), towns, f == null ? "-" : f.name, n.politicalPower, n.pending.keySet(), w.routes.size(), fr);
    }

    private static List<Step> systemSteps() {
        List<Step> st = new ArrayList<>();
        int bx = 600, bz = 600;
        st.add(step(0, (mc, s) -> s.execute(() -> {
            command(s, "gamemode creative");
            player(s).teleportTo(s.overworld(), bx + 0.5, -59, bz + 0.5, 0, 0);
        })));
        st.add(step(10, (mc, s) -> s.execute(() -> {
            ServerPlayer p = player(s);
            tryLog("nation", () -> dev.octocraft.world.TerritoryService.createNation(p, "Devtest Republic", 0x3366AA, "german"));
            log("systems: after nation: " + nationState(s));
            tryLog("bad nation name", () -> dev.octocraft.world.TerritoryService.createNation(p, "<script>", 0, "nope"));
        })));
        st.add(step(20, (mc, s) -> s.execute(() -> {
            ServerPlayer p = player(s);
            ServerLevel level = s.overworld();
            for (int[] at : new int[][]{{bx, bz}, {bx + 260, bz}}) {
                level.getChunk(at[0] >> 4, at[1] >> 4);
                BlockPos g = level.getHeightmapPos(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, new BlockPos(at[0], 0, at[1]));
                tryLog("found " + at[0], () -> log("systems: found town at " + g + ": " + dev.octocraft.world.SettlementService.found(p, level, g,
                        net.minecraft.core.Direction.SOUTH, at[0] == bx ? "Alpha" : "Beta", "german")));
            }
            log("systems: after towns: " + nationState(s));
        })));
        st.add(step(40, (mc, s) -> s.execute(() -> {
            ServerPlayer p = player(s);
            List<Long> chunks = new ArrayList<>();
            for (int i = 0; i < 6; i++) chunks.add(net.minecraft.world.level.ChunkPos.asLong((bx >> 4) + 40 + i, bz >> 4));
            tryLog("claim", () -> dev.octocraft.world.TerritoryService.claim(p, chunks, true));
            log("systems: after claiming 6: " + nationState(s));
            tryLog("unclaim", () -> dev.octocraft.world.TerritoryService.claim(p, chunks.subList(0, 3), false));
            log("systems: after unclaiming 3: " + nationState(s));
            tryLog("faction", () -> dev.octocraft.world.FactionService.handle(p, dev.octocraft.world.FactionService.Action.CREATE, "Devtest Pact"));
            tryLog("law", () -> dev.octocraft.world.law.LawService.enact(p, "conscription", "volunteer"));
            tryLog("bad law", () -> dev.octocraft.world.law.LawService.enact(p, "nope", "nope"));
            log("systems: after faction and law: " + nationState(s));
        })));
        st.add(step(60, (mc, s) -> s.execute(() -> {
            ServerPlayer p = player(s);
            var mine = OctoWorld.get(s).towns().stream().filter(t -> t.centre().distSqr(new BlockPos(bx, t.centre().getY(), bz)) < 400 * 400).toList();
            log("systems: towns " + mine.stream().map(t -> t.name() + "@" + t.centre().toShortString() + " " + t.tier()).toList());
            for (var t : mine) { command(s, "octocraft town tier town"); }
            List<Long> pts = List.of(dev.octocraft.world.Route.pack(bx + 20, bz + 30), dev.octocraft.world.Route.pack(bx + 240, bz + 30));
            tryLog("route", () -> log("systems: build road: " + dev.octocraft.world.RouteService.build(p, "gravel_road", 3, pts)));
            log("systems: after road: " + nationState(s));
            if (mine.size() >= 2) {
                tryLog("supply line", () -> dev.octocraft.logistics.LogisticsService.handle(p, dev.octocraft.logistics.LogisticsService.Op.ADD_LINE,
                        mine.get(0).id().toString(), mine.get(1).id().toString(), "minecraft:oak_log|auto", 16, 0));
                tryLog("bad line", () -> dev.octocraft.logistics.LogisticsService.handle(p, dev.octocraft.logistics.LogisticsService.Op.ADD_LINE,
                        "not-a-uuid", mine.get(1).id().toString(), "minecraft:nonsense|auto", -5, 0));
            }
            tryLog("convoy", () -> command(s, "octocraft convoy spawn truck"));
            tryLog("train", () -> command(s, "octocraft train spawn"));
        })));
        st.add(step(70, (mc, s) -> s.execute(() -> { fastForward(s, 2400); log("systems: after 2400 ticks: " + nationState(s)); })));
        st.add(step(90, (mc, s) -> s.execute(() -> {
            ServerPlayer p = player(s);
            var w = dev.octocraft.world.OctoWorldData.get(s).state;
            log("systems: freight=" + w.freight.size()
                    + " vehicles=" + s.overworld().getEntities(dev.octocraft.registry.ModEntities.VEHICLE.get(), e -> true).size());
            tryLog("remove route", () -> { if (!w.routes.isEmpty()) log("systems: remove road: " + dev.octocraft.world.RouteService.remove(p, w.routes.getFirst().id())); });
            tryLog("leave faction", () -> dev.octocraft.world.FactionService.handle(p, dev.octocraft.world.FactionService.Action.LEAVE, ""));
            log("systems: end: " + nationState(s));
        })));
        st.add(step(100, (mc, s) -> shot(mc, "oc_systems")));
        return st;
    }

    // ---------------------------------------------------------------- fuel, depots, airfields, hubs, ships carrying vehicles

    private static TownRecord townNamed(MinecraftServer s, String name) {
        return OctoWorld.get(s).towns().stream().filter(t -> t.name().equals(name)).findFirst().orElse(null);
    }

    private static String vstate(MinecraftServer s, dev.octocraft.vehicle.VehicleEntity v) {
        if (v == null) return "no vehicle";
        var f = dev.octocraft.vehicle.Convoys.freight(s, v.freight);
        return String.format("%s fuel %.2f (gauge %.2f) load %s damage %s at %.1f,%.1f,%.1f modules %s", v.model(), f == null ? -9 : f.fuel, v.fuel(),
                f == null ? "-" : f.cargo, f == null ? "-" : f.damage, v.getX(), v.getY(), v.getZ(),
                java.util.Arrays.stream(dev.octocraft.vehicle.Armour.Module.values()).filter(v::broken).map(m -> m.label).toList());
    }

    private static String stock(MinecraftServer s, String town, String... items) {
        TownRecord t = townNamed(s, town);
        if (t == null) return "no town";
        TownState st = TownData.get(s).state(t.id());
        StringBuilder b = new StringBuilder();
        for (String i : items) b.append(i).append('=').append(st.stockpile.getOrDefault("octocraft:" + i, 0)).append(' ');
        return b.toString();
    }

    private static String armyState(MinecraftServer s, String town) {
        TownRecord t = townNamed(s, town);
        TownState st = TownData.get(s).state(t.id());
        var w = dev.octocraft.world.OctoWorldData.get(s).state;
        var mp = dev.octocraft.war.ArmyService.manpower(s, t.nation());
        return "pop " + st.population + ", beds " + mp.beds() + ", soldiers " + mp.soldiers() + ", divisions "
                + w.divisions.stream().map(d -> d.name + "(" + d.men + (d.training() ? ", training" : ", ready") + ")").toList()
                + ", stock " + stock(s, town, "rifle", "musket", "uniform", "tank", "half_track", "radio_set", "truck");
    }

    private static List<Step> armySteps() {
        List<Step> st = new ArrayList<>();
        BlockPos at = new BlockPos(2200, 0, 2200);
        st.add(step(0, (mc, s) -> s.execute(() -> {
            ServerPlayer p = player(s);
            dev.octocraft.world.TerritoryService.createNation(p, "Army Test", 0x446688, "german");
            foundTestTown(s, at, "german", "Kasernstadt");
            TownRecord town = townNamed(s, "Kasernstadt");
            OctoWorld.get(s).setTier(s, town, dev.octocraft.world.SettlementTier.CITY);
            town = townNamed(s, "Kasernstadt");
            TownData.get(s).state(town.id()).tier = town.tier();
            log("army: small barracks " + placeAnywhere(s, town, "small_barracks") + ", barracks " + placeAnywhere(s, town, "barracks")
                    + ", housing " + placeAnywhere(s, town, "workers_housing") + " " + placeAnywhere(s, town, "workers_housing"));
            command(s, "octocraft town finish");
            command(s, "octocraft town population 300");
            TownState ts = TownData.get(s).state(town.id());
            for (String[] e : new String[][]{{"rifle", "300"}, {"musket", "60"}, {"uniform", "300"},
                    {"tank", "12"}, {"half_track", "8"}, {"radio_set", "8"}, {"truck", "20"}, {"armoured_car", "4"}, {"field_gun", "6"}})
                ts.stockpile.merge("octocraft:" + e[0], Integer.parseInt(e[1]), Integer::sum);
            TownService.recompute(ts);
            log("army: start: " + armyState(s, "Kasernstadt"));
            // the three fixed formations (no designer): every unit's equipment must be a real item
            for (var u : dev.octocraft.war.UnitType.ALL.values()) {
                for (String item : u.equipment().keySet())
                    if (net.minecraft.core.registries.BuiltInRegistries.ITEM.getOptional(net.minecraft.resources.ResourceLocation.parse(item)).isEmpty())
                        log("army: UNIT " + u.id() + " needs unknown item " + item);
            }
            dev.octocraft.war.Formations.ensure(dev.octocraft.world.OctoWorldData.get(s).state);
            dev.octocraft.network.OctoNetwork.syncAll(s);
            for (var t : dev.octocraft.world.OctoWorldData.get(s).state.templates)
                t.stats().equipment.forEach((item, k) -> ts.stockpile.merge(item, k * 2, Integer::sum));
            TownService.recompute(ts);
            var w = dev.octocraft.world.OctoWorldData.get(s).state;
            for (var t : w.templates) {
                var d = t.stats();
                log(String.format("army: design %s slots %s -> men %d, soft %.1f hard %.1f def %.1f brk %.1f armour %.0f pierce %.0f org %.0f speed %.0f, bonuses %s, equipment %s",
                        t.name, t.slots(), d.men, d.soft, d.hard, d.defence, d.breakthrough, d.armour, d.piercing, d.org, d.speed,
                        d.bonuses.stream().map(b -> b.name()).toList(), d.equipment));
            }
        })));
        st.add(step(40, (mc, s) -> {
            mc.setScreen(new ArmyScreen(null));
        }));
        st.add(step(70, (mc, s) -> shot(mc, "oc_army_raise")));
        st.add(step(105, (mc, s) -> mc.setScreen(null)));
        // train both; then one too many for the beds
        st.add(step(110, (mc, s) -> s.execute(() -> {
            var w = dev.octocraft.world.OctoWorldData.get(s).state;
            var n = w.nationOf(player(s).getUUID());
            TownRecord town = townNamed(s, "Kasernstadt");
            n.treasury = Math.max(n.treasury, 100000);          // raising costs coins now (the army designer)
            for (String name : List.of("Militia Regiment", "Line Regiment", "Brigade", "Brigade")) {
                if (w.templates.stream().noneMatch(x -> x.name.equals(name))) continue;
                var t = w.templates.stream().filter(x -> x.nation.equals(n.id) && x.name.equals(name)).findFirst().orElseThrow();
                String err = dev.octocraft.war.ArmyService.train(s, w, n, t.id.toString(), town.id().toString());
                log("army: train " + name + " -> " + (err == null ? "ok" : err));
            }
            log("army: after training: " + armyState(s, "Kasernstadt"));
            for (var d : w.divisions) d.readyAt = s.overworld().getGameTime() + 60;     // finish in 3 s
            dev.octocraft.network.OctoNetwork.syncAll(s);
        })));
        st.add(step(200, (mc, s) -> s.execute(() -> log("army: 4 s later: " + armyState(s, "Kasernstadt")))));
        st.add(step(205, (mc, s) -> { ArmyScreen a = new ArmyScreen(null); a.divisionsTab = true; mc.setScreen(a); }));
        st.add(step(235, (mc, s) -> shot(mc, "oc_army_divisions")));
        st.add(step(240, (mc, s) -> mc.setScreen(null)));
        st.add(step(250, (mc, s) -> s.execute(() -> {
            var w = dev.octocraft.world.OctoWorldData.get(s).state;
            var n = w.nationOf(player(s).getUUID());
            var d = w.divisions.stream().filter(x -> x.nation.equals(n.id)).findFirst().orElseThrow();   // (not another test's division)
            int before = w.divisions.size();
            TownState ts = TownData.get(s).state(townNamed(s, "Kasernstadt").id());
            int pop = ts.population;
            String err = dev.octocraft.war.ArmyService.disband(s, w, n, d.id.toString());
            log("army: disband " + d.name + " -> " + err);
            log("army: after disbanding: " + armyState(s, "Kasernstadt"));
            // a verdict (it used to only log, so it printed no PASS/FAIL line): every unit's kit is a real item, the
            // fixed formations train, finish and disband (the men go home)
            boolean[] ok = {true};
            var check = checker("army", ok);
            boolean known = true;
            for (var u : dev.octocraft.war.UnitType.ALL.values())
                for (String item : u.equipment().keySet())
                    if (net.minecraft.core.registries.BuiltInRegistries.ITEM.getOptional(net.minecraft.resources.ResourceLocation.parse(item)).isEmpty()) known = false;
            check.accept(known, "every unit's equipment is a real item");
            check.accept(before >= 2, "two regiments trained: " + before);
            check.accept(err == null && w.divisions.size() == before - 1, "one disbanded: " + err);
            check.accept(ts.population > pop, "its men went home: population " + pop + " -> " + ts.population);
            pass("army", ok[0], "kit, training, disbanding");
        })));
        return st;
    }

    // ---------------------------------------------------------------- every seat filled, seen from above and the side

    private static List<Step> seatSteps() {
        List<Step> st = new ArrayList<>();
        String[] models = {"horse_wagon", "horse_wagon_limber", "loco_british", "loco_american"};
        st.add(step(0, (mc, s) -> s.execute(() -> {
            command(s, "time set noon");
            command(s, "kill @e[type=octocraft:vehicle]");
            command(s, "kill @e[type=minecraft:husk]");
            command(s, "difficulty easy");                        // husks sit like players (and peaceful removes them)
            mc.execute(() -> mc.options.setCameraType(net.minecraft.client.CameraType.FIRST_PERSON));
            command(s, "gamemode spectator");
        })));
        for (int i = 0; i < models.length; i++) {
            String m = models[i];
            double x = -900.5 - 45 * i;
            int t0 = 10 + i * 50;
            st.add(step(t0, (mc, s) -> s.execute(() -> player(s).teleportTo(s.overworld(), x, -58, -12, 0, 10))));
            st.add(step(t0 + 6, (mc, s) -> s.execute(() -> {
                ServerPlayer p = player(s);
                if (!dev.octocraft.vehicle.Convoys.testUnit(p, m)) { log("seats: no model " + m); return; }
                var v = newest(p.serverLevel(), m);
                if (v == null) { log("seats: " + m + " not found"); return; }
                v.moveTo(x, -60, 0.5, 0, 0);
                int n = v.size().seats().length;
                for (int k = 0; k < n; k++) {
                    var vil = net.minecraft.world.entity.EntityType.HUSK.create(s.overworld()); vil.setSilent(true); vil.setPersistenceRequired();
                    vil.setNoAi(true);
                    vil.moveTo(x, -59, 0.5, 0, 0);
                    s.overworld().addFreshEntity(vil);
                    vil.startRiding(v, true);
                }
                log("seats: " + m + " seats " + n + " aboard " + v.getPassengers().size());
                v.positionRider(v.getPassengers().getLast());
                var last = v.getPassengers().getLast();
                log(String.format("seats: %s vehicle y %.2f, last rider feet %+.2f head %+.2f, seat %+.2f", m, v.getY(), last.getY() - v.getY(),
                        last.getBoundingBox().maxY - v.getY(), v.size().seats()[n - 1][1]));
                float L = v.size().length(), H = Math.max(1.5f, Math.min(6, v.size().height()));
                double ex = x + L * 0.55 + 2, ey = -60 + H + 3.5, ez = 0.5 + L * 0.55 + 2;
                double dx = x - ex, dy = (-60 + H * 0.5) - (ey + 1.62), dz = 0.5 - ez;
                p.teleportTo(s.overworld(), ex, ey, ez, (float) Math.toDegrees(Math.atan2(-dx, dz)), (float) -Math.toDegrees(Math.atan2(dy, Math.hypot(dx, dz))));
            })));
            st.add(step(t0 + 30, (mc, s) -> shot(mc, "oc_seats_" + m)));
        }
        st.add(step(10 + models.length * 50, (mc, s) -> s.execute(() -> {
            command(s, "kill @e[type=minecraft:husk]");
            command(s, "difficulty peaceful");
            command(s, "gamemode creative");
        })));
        return st;
    }

    // ---------------------------------------------------------------- close-ups of every kind of vehicle (gaps, textures)

    private static List<Step> closeupSteps() {
        List<Step> st = new ArrayList<>();
        String[] models = {"horse_wagon", "horse_wagon_loaded", "horse_wagon_limber", "fgun_british", "fgun_french",
                "fgun_german", "fgun_american", "loco_american", "loco_british", "loco_french",
                "wagon_covered", "wagon_open_coal", "wagon_tank", "wagon_flat_tarp", "coach"};
        st.add(step(0, (mc, s) -> s.execute(() -> {
            command(s, "gamemode spectator");
            command(s, "time set noon");
            command(s, "kill @e[type=octocraft:vehicle]");
            mc.execute(() -> mc.options.setCameraType(net.minecraft.client.CameraType.FIRST_PERSON));
        })));
        for (int i = 0; i < models.length; i++) {
            String m = models[i];
            double x = -500.5 - 40 * i;
            int t0 = 10 + i * 40;
            st.add(step(t0, (mc, s) -> s.execute(() -> player(s).teleportTo(s.overworld(), x, -58, -12, 0, 10))));
            st.add(step(t0 + 6, (mc, s) -> s.execute(() -> {
                ServerPlayer p = player(s);
                if (!dev.octocraft.vehicle.Convoys.testUnit(p, m)) { log("closeups: no model " + m); return; }
                var v = newest(p.serverLevel(), m);
                if (v == null) { log("closeups: " + m + " not found"); return; }
                v.moveTo(x, -60, 0.5, 0, 0);                            // bow to +z
                float L = v.size().length(), H = Math.max(1.5f, Math.min(6, v.size().height()));
                double ex = x + Math.max(3.5, L * 0.45), ey = -60 + H * 0.9 + 0.6, ez = 0.5 + L * 0.42;   // ahead and to one side
                double dx = x - ex, dy = (-60 + H * 0.45) - (ey + 1.62), dz = 0.5 - ez;
                float yaw = (float) Math.toDegrees(Math.atan2(-dx, dz)), pitch = (float) -Math.toDegrees(Math.atan2(dy, Math.hypot(dx, dz)));
                p.teleportTo(s.overworld(), ex, ey, ez, yaw, pitch);
            })));
            st.add(step(t0 + 30, (mc, s) -> shot(mc, "oc_close_" + m)));
        }
        st.add(step(10 + models.length * 40, (mc, s) -> s.execute(() -> command(s, "gamemode creative"))));
        return st;
    }

    // ---------------------------------------------------------------- generals' skills and officer schools

    /**
     * generals' skills: new generals start at 1-2 (a trait's skill one higher); a skill level changes its effect by the
     * per-level step; an old save gets skills from experience and traits; a battle teaches the skill used (Attack, not
     * Defence) and promotes it when it is over; officer school is refused without an academy and without the money,
     * takes the general away from his division for its course and brings him back a level better; the school's cap
     * and the top level hold; skills and a course in progress survive a save round trip
     */
    private static List<Step> generalSkillSteps() {
        List<Step> st = new ArrayList<>();
        final int X = 760000;
        java.util.UUID[] ids = new java.util.UUID[6];                 // nation, general, second general, blue div, red div, academy town
        boolean[] ok = {true};
        double[] saved = new double[2];                               // BATTLE_OVER, SCHOOL_SECONDS_PER_LEVEL to restore
        int[] before = new int[1];
        java.util.function.BiConsumer<Boolean, String> check = (good, what) -> {
            log("generalskills: " + (good ? "ok " : "WRONG ") + what);
            if (!good) ok[0] = false;
        };
        var ATK = dev.octocraft.war.General.Skill.ATTACK;
        var DEF = dev.octocraft.war.General.Skill.DEFENCE;
        var LOG = dev.octocraft.war.General.Skill.LOGISTICS;
        st.add(step(0, (mc, s) -> s.execute(() -> {
            var w = dev.octocraft.world.OctoWorldData.get(s).state;
            saved[0] = dev.octocraft.war.Field.BATTLE_OVER;
            saved[1] = dev.octocraft.war.General.SCHOOL_SECONDS_PER_LEVEL;
            var blue = testNation(s, "Skillandia", "british", 0x3355BB);
            var red = testNation(s, "Skillfoe", "german", 0xBB3333);
            w.setRelation(blue.id, red.id, dev.octocraft.world.Relation.WAR);
            ids[0] = blue.id;
            blue.treasury = 5000;
            // skills at the start
            for (int k = 0; k < 6; k++) {
                check.accept(dev.octocraft.war.Operations.raise(s, w, blue, "") == null, "raised a general");
                var g = w.generals.getLast();
                boolean right = true;
                for (var sk : dev.octocraft.war.General.Skill.values()) {
                    int head = g.has(dev.octocraft.war.General.traitFor(sk)) ? 1 : 0, l = g.level(sk);
                    if (l < 1 + head || l > 2 + head) right = false;
                }
                check.accept(right, "starts at 1-2, a trait's skill one up: " + g.name + " " + g.skillLine() + " (" + g.traitList() + ")");
                if (k == 0) ids[1] = g.id;
                if (k == 1) ids[2] = g.id;
            }
            var g = gen(s, ids[1]);
            // a skill level changes the effect by the step
            g.traits.clear();
            java.util.Arrays.fill(g.level, 1);
            g.battles = 0;
            g.xp = 0;
            double d1 = g.defenceMul(), u1 = g.useMul(), c1 = g.casualtiesMul(false);
            var any = fieldDiv(s, blue.id, "Skill probe", X, 4000, "light_infantry");
            double a1 = g.attackMul(any, true), a1f = g.attackMul(any, false), sp1 = g.speedMul();
            w.divisions.remove(any);
            g.level[DEF.ordinal()] = 3;
            g.level[ATK.ordinal()] = 4;
            g.level[LOG.ordinal()] = 2;
            g.level[dev.octocraft.war.General.Skill.MANOEUVRE.ordinal()] = 5;
            double step = dev.octocraft.war.General.PER_LEVEL;
            check.accept(Math.abs(g.defenceMul() - d1 - 2 * step) < 1e-9, String.format("Defence 3: defence x%.2f (level 1: x%.2f)", g.defenceMul(), d1));
            check.accept(Math.abs(g.attackMul(any, true) - a1 - 3 * step) < 1e-9 && Math.abs(g.attackMul(any, false) - a1f) < 1e-9,
                    String.format("Attack 4: attack x%.2f (level 1: x%.2f)", g.attackMul(any, true), a1));
            check.accept(Math.abs(g.useMul() - u1 * (1 - step)) < 1e-9, String.format("Logistics 2: supplies used x%.2f (level 1: x%.2f)", g.useMul(), u1));
            check.accept(Math.abs(g.speedMul() - sp1 - 4 * step) < 1e-9, String.format("Manoeuvre 5: march x%.2f", g.speedMul()));
            check.accept(g.casualtiesMul(false) < c1, String.format("Defence 3: losses holding x%.2f (level 1: x%.2f)", g.casualtiesMul(false), c1));
            // an old save: skills from experience and traits
            g.xp = 0.6;
            g.traits.add(dev.octocraft.war.General.Trait.LOGISTICIAN);
            var tag = g.toTag();
            tag.remove("skills");
            var o = dev.octocraft.war.General.fromTag(tag);
            check.accept(o.level(LOG) == 3 && o.level(ATK) == 2, "an old save's general: " + o.skillLine() + " from xp 0.6 and Logistician");
            g.traits.clear();
            g.xp = 0;
            java.util.Arrays.fill(g.level, 1);
            // no academy: refused
            String err = dev.octocraft.war.Operations.school(s, w, blue, g.id.toString(), "LOGISTICS|");
            check.accept(err != null && err.contains("Academy"), "no academy: " + err);
            // a town with a Military Academy, the nation's
            TownRecord t = testCity(s, new BlockPos(X + 4000, 0, 0), "Sandhurst Vale", false, "military_academy");
            OctoWorld.get(s).setNation(s, t, blue.id);
            ids[5] = t.id();
            int n = dev.octocraft.war.General.academies(OctoWorld.get(s).towns(), id -> TownData.get(s).state(id), blue.id).size();
            check.accept(n == 1, "the nation has an academy: " + n);
            // the battle: his division attacks a red one, alone
            var a = fieldDiv(s, blue.id, "Skill Blue", X, 0, "light_infantry", "light_infantry", "light_infantry", "light_infantry");
            var r = fieldDiv(s, red.id, "Skill Red", X + 30, 0, "light_infantry", "light_infantry");
            r.defenceTactic = dev.octocraft.war.Doctrine.Tactic.HOLD;
            ids[3] = a.id;
            ids[4] = r.id;
            check.accept(dev.octocraft.war.Operations.assign(w, blue, g.id.toString(), a.id.toString()) == null, "he leads " + a.name);
            var ord = new dev.octocraft.war.Order(dev.octocraft.war.Order.Type.ATTACK);
            ord.points.add(new double[] {X + 30, 0});
            a.order = ord;
            g.skillXp[ATK.ordinal()] = dev.octocraft.war.General.need(1) - 3;   // the battle will be enough for Attack 2
            dev.octocraft.war.Field.BATTLE_OVER = 3;
            player(s).teleportTo(s.overworld(), X - 3000, 100, 0, 0, 0);
        })));
        st.add(step(300, (mc, s) -> s.execute(() -> {
            var w = dev.octocraft.world.OctoWorldData.get(s).state;
            var g = gen(s, ids[1]);
            check.accept(g.fought >= 0 && g.pending[ATK.ordinal()] > g.pending[DEF.ordinal()],
                    String.format("in battle at %s: Attack %.1f, Defence %.1f learnt so far, not yet counted (Attack %d)", g.battleAt,
                            g.pending[ATK.ordinal()], g.pending[DEF.ordinal()], g.level(ATK)));
            var r = byId(s, ids[4]);
            if (r != null) w.divisions.remove(r);                     // the enemy is gone: the battle is over
        })));
        st.add(step(440, (mc, s) -> s.execute(() -> {
            var w = dev.octocraft.world.OctoWorldData.get(s).state;
            var g = gen(s, ids[1]);
            boolean logged = g.log.stream().anyMatch(l -> l.contains("Promoted Attack to 2 after the battle at"));
            check.accept(g.fought < 0 && g.level(ATK) == 2 && g.level(DEF) == 1,
                    "the battle taught Attack, not Defence: " + g.skillLine() + String.format(" (xp: Attack %.1f, Defence %.1f)", g.skillXp[ATK.ordinal()], g.skillXp[DEF.ordinal()]));
            check.accept(logged, "in his log: " + (g.log.isEmpty() ? "-" : g.log.getLast()));
            // officer school: no money
            var blue = w.nations.get(ids[0]);
            blue.treasury = 10;
            String err = dev.octocraft.war.Operations.school(s, w, blue, g.id.toString(), "LOGISTICS|" + ids[5]);
            check.accept(err != null && err.contains("costs"), "no money: " + err);
            blue.treasury = 5000;
            // sent: away from his division, paid for, for a while
            dev.octocraft.war.General.SCHOOL_SECONDS_PER_LEVEL = 3;
            g.level[LOG.ordinal()] = 2;
            before[0] = 2;
            err = dev.octocraft.war.Operations.school(s, w, blue, g.id.toString(), "LOGISTICS|" + ids[5]);
            var a = byId(s, ids[3]);
            check.accept(err == null && g.atSchool() && g.division == null && g.studying == LOG, "sent to school: " + err);
            check.accept(Math.abs(blue.treasury - (5000 - dev.octocraft.war.General.schoolCost(3))) < 1e-6, "paid " + Math.round(5000 - blue.treasury));
            check.accept(a != null && a.order.type == dev.octocraft.war.Order.Type.ATTACK, "his division keeps its orders");
            check.accept(dev.octocraft.war.Operations.assign(w, blue, g.id.toString(), ids[3].toString()) != null, "he can't take a division while away");
            check.accept(g.schoolUntil - g.schoolFrom == 20L * 3 * 2, "the course to Logistics 3 takes " + (g.schoolUntil - g.schoolFrom) / 20 + " s here");
            var g2 = gen(s, ids[2]);
            String full = dev.octocraft.war.Operations.school(s, w, blue, g2.id.toString(), "DEFENCE|" + ids[5]);
            check.accept(full != null, "one student an academy: " + full);
        })));
        st.add(step(470, (mc, s) -> s.execute(() -> {
            var g = gen(s, ids[1]);
            check.accept(g.atSchool() && g.level(LOG) == before[0], "still studying after a second and a half: Logistics " + g.level(LOG));
            var w = dev.octocraft.world.OctoWorldData.get(s).state;
            var back = dev.octocraft.world.WorldSnapshot.fromTag(w.toTag());
            var b = back.generals.stream().filter(x -> x.id.equals(ids[1])).findFirst().orElse(null);
            check.accept(b != null && java.util.Arrays.equals(b.level, g.level) && java.util.Arrays.equals(b.skillXp, g.skillXp)
                    && ids[5].equals(b.school) && b.studying == LOG && b.schoolUntil == g.schoolUntil,
                    "saved and loaded at school: " + (b == null ? "-" : b.skillLine() + " studying " + b.studying));
        })));
        st.add(step(760, (mc, s) -> s.execute(() -> {
            var w = dev.octocraft.world.OctoWorldData.get(s).state;
            var g = gen(s, ids[1]);
            boolean logged = g.log.stream().anyMatch(l -> l.contains("Returned from the academy at Sandhurst Vale: Logistics 3"));
            check.accept(!g.atSchool() && g.level(LOG) == 3, "back from school: " + g.skillLine());
            check.accept(logged, "in his log: " + (g.log.isEmpty() ? "-" : g.log.getLast()));
            var blue = w.nations.get(ids[0]);
            // the caps: school to 4, battle to 5
            g.level[LOG.ordinal()] = dev.octocraft.war.General.SCHOOL_CAP;
            String err = dev.octocraft.war.Operations.school(s, w, blue, g.id.toString(), "LOGISTICS|" + ids[5]);
            check.accept(err != null && !g.atSchool(), "school stops at " + dev.octocraft.war.General.SCHOOL_CAP + ": " + err);
            var up = g.learn(LOG, 100000);
            check.accept(g.level(LOG) == 5 && up.equals(List.of(5)), "battle takes it to 5 and no further: " + g.level(LOG));
            g.learn(LOG, 100000);
            check.accept(g.level(LOG) == 5 && g.progress(LOG) == 1, "top level stays 5");
            var back = dev.octocraft.world.WorldSnapshot.fromTag(w.toTag());
            var b = back.generals.stream().filter(x -> x.id.equals(ids[1])).findFirst().orElse(null);
            check.accept(b != null && java.util.Arrays.equals(b.level, g.level) && !b.atSchool(), "saved and loaded: " + (b == null ? "-" : b.skillLine()));
            dev.octocraft.war.Field.BATTLE_OVER = (int) saved[0];
            dev.octocraft.war.General.SCHOOL_SECONDS_PER_LEVEL = (int) saved[1];
            var a = byId(s, ids[3]);
            if (a != null) w.divisions.remove(a);
            pass("generalskills", ok[0], "skills start right, battle teaches the skill used, levels change the numbers, officer school"
                    + " (refusals, time away, +1, caps), saved");
        })));
        st.add(step(770, (mc, s) -> {}));
        return st;
    }

    private static dev.octocraft.war.General gen(MinecraftServer s, java.util.UUID id) {
        for (var g : dev.octocraft.world.OctoWorldData.get(s).state.generals) if (g.id.equals(id)) return g;
        return null;
    }

    // ---------------------------------------------------------------- tactical sea battles (war.navy.NavalBattle)

    /** a battle with no world: fleets a (side 0) and b (side 1) of the classes given, ships in line */
    private static dev.octocraft.war.navy.NavalBattle seaFight(long seed, double[] a, dev.octocraft.war.navy.NavalBattle.Command ca,
                                                               dev.octocraft.war.navy.ShipClass[] ac, double[] b, dev.octocraft.war.navy.NavalBattle.Command cb,
                                                               dev.octocraft.war.navy.ShipClass... bc) {
        var n = new dev.octocraft.war.navy.NavalBattle();
        n.rnd = new java.util.Random(seed);
        var fa = new dev.octocraft.war.navy.Fleet(java.util.UUID.randomUUID(), java.util.UUID.randomUUID(), "Blue");
        var fb = new dev.octocraft.war.navy.Fleet(java.util.UUID.randomUUID(), java.util.UUID.randomUUID(), "Red");
        fa.x = a[0]; fa.z = a[1]; fa.heading = (float) a[2];
        fb.x = b[0]; fb.z = b[1]; fb.heading = (float) b[2];
        int k = 1;
        for (var c : ac) fa.ships.add(new dev.octocraft.war.navy.Fleet.Ship(c, "Blue " + k++));
        for (var c : bc) fb.ships.add(new dev.octocraft.war.navy.Fleet.Ship(c, "Red " + k++));
        n.join(fa, 0, ca);
        n.join(fb, 1, cb);
        return n;
    }

    /** keeps the other side's first ship 110 blocks south of w, hove to and silent (a battle with no enemy near ends) */
    private static void shadow(dev.octocraft.war.navy.NavalBattle n, dev.octocraft.war.navy.NavalBattle.Warship w) {
        var e = n.side(1 - w.side).getFirst();
        e.x = w.x;
        e.z = w.z + 110;
        e.fireAtWill = false;
        w.fireAtWill = false;
        if (e.order.order != dev.octocraft.war.navy.NavalBattle.Order.HOLD) e.order.set(dev.octocraft.war.navy.NavalBattle.Order.HOLD, null);
    }

    private static dev.octocraft.war.navy.NavalBattle.Command captains() { return new dev.octocraft.war.navy.NavalBattle.Command(); }

    private static dev.octocraft.war.navy.NavalBattle.Command admiralCmd() {
        var c = new dev.octocraft.war.navy.NavalBattle.Command();
        c.ai = true;
        c.morale = dev.octocraft.war.navy.NavalTactics.ADMIRAL_MORALE;
        return c;
    }

    /** runs a battle to its end (or the time): the side left with ships fighting (0, 1, or -1 neither) */
    private static int fightOut(dev.octocraft.war.navy.NavalBattle n, double seconds) {
        for (double t = 0; t < seconds && !n.over; t += 0.2) n.step(0.2);
        return n.active(0) > 0 && n.active(1) == 0 ? 0 : n.active(1) > 0 && n.active(0) == 0 ? 1 : -1;
    }

    /**
     * navalsail: there is no wind. A ship under sail makes the same speed on every heading and goes straight to where
     * she is ordered; steam is faster but burns coal (more at full ahead); a steam frigate can do either and sails on
     * when her coal is gone
     */
    private static List<Step> navalSailSteps() {
        List<Step> st = new ArrayList<>();
        boolean[] ok = {true};
        java.util.function.BiConsumer<Boolean, String> check = (good, what) -> {
            log("navalsail: " + (good ? "ok " : "WRONG ") + what);
            if (!good) ok[0] = false;
        };
        var MW = dev.octocraft.war.navy.ShipClass.MAN_OF_WAR;
        var IC = dev.octocraft.war.navy.ShipClass.IRONCLAD;
        var FR = dev.octocraft.war.navy.ShipClass.FRIGATE;
        st.add(step(0, (mc, s) -> s.execute(() -> {
            // the same order on eight bearings: the same way made good on each
            double least = 1e9, most = 0;
            for (int k = 0; k < 8; k++) {
                double a = Math.toRadians(k * 45);
                var n = seaFight(4, new double[] {0, 0, k * 45}, captains(), new dev.octocraft.war.navy.ShipClass[] {MW}, new double[] {0, 5000, 0}, captains(), MW);
                var w = n.side(0).getFirst();
                w.order.set(dev.octocraft.war.navy.NavalBattle.Order.MOVE, null);
                w.order.tx = Math.cos(a) * 2000;
                w.order.tz = Math.sin(a) * 2000;
                double x0 = w.x, z0 = w.z;
                for (int t = 0; t < 150; t++) { shadow(n, w); n.step(0.2); }
                double made = Math.hypot(w.x - x0, w.z - z0);
                least = Math.min(least, made);
                most = Math.max(most, made);
            }
            check.accept(least > 10 && most - least < most * 0.05, String.format("a man-of-war makes %.1f to %.1f blocks in 30 s whatever her heading", least, most));
            var f = seaFight(2, new double[] {0, 0, 0}, captains(), new dev.octocraft.war.navy.ShipClass[] {FR}, new double[] {0, 5000, 0}, captains(), MW);
            var fr = f.side(0).getFirst();
            fr.propulsion = dev.octocraft.war.navy.NavalBattle.Propulsion.SAIL;
            double sail = f.maxSpeed(fr);
            fr.propulsion = dev.octocraft.war.navy.NavalBattle.Propulsion.STEAM;
            double steam = f.maxSpeed(fr);
            fr.propulsion = dev.octocraft.war.navy.NavalBattle.Propulsion.AUTO;
            check.accept(sail > 0 && steam > sail && f.maxSpeed(fr) == steam, String.format("frigate: %.2f under sail, %.2f steaming, the faster by default", sail, steam));
            fr.ship.coal = 0;
            check.accept(f.maxSpeed(fr) == sail, "out of coal she sails on");
            check.accept(FR.armour == 0 && !FR.armoured() && dev.octocraft.war.navy.ShipClass.MONITOR.armoured(), "the frigate is unarmoured oak, the monitor armoured");
            // coal: an ironclad steaming 30 s at full and at half ahead
            double[] per = new double[2];
            for (int i = 0; i < 2; i++) {
                var c = seaFight(3, new double[] {0, 0, 90}, captains(), new dev.octocraft.war.navy.ShipClass[] {IC}, new double[] {0, 5000, 0}, captains(), MW);
                var s0 = c.side(0).getFirst();
                s0.order.set(dev.octocraft.war.navy.NavalBattle.Order.MOVE, null);
                s0.order.tx = 0;
                s0.order.tz = 3000;
                s0.throttle = i == 0 ? 1 : dev.octocraft.war.navy.NavalTactics.HALF_AHEAD;
                double c0 = s0.ship.coal, z0 = s0.z;
                for (int k = 0; k < 150; k++) { shadow(c, s0); c.step(0.2); }
                per[i] = (c0 - s0.ship.coal) / Math.max(1, s0.z - z0);
            }
            check.accept(per[0] > 0 && per[0] > per[1] * 1.3, String.format("coal a block: %.4f at full ahead, %.4f at half", per[0], per[1]));
            pass("navalsail", ok[0], "the same speed under sail on every heading, sail or steam, coal at full and half ahead, the frigate unarmoured");
        })));
        st.add(step(10, (mc, s) -> {}));
        return st;
    }

    /**
     * broadside: guns bear only in their arcs (a broadside abeam on its own side, chasers fore and aft, turrets wide)
     * and range (grape short); a salvo reloads (slower short-handed, faster under a gunnery admiral, a change of shot
     * reloads); raking from astern does more hull and far more crew harm than the same shot abeam; round shot holes the
     * hull, chain the sails, grape the crew, shell fires oak; armour turns round shot from a wooden ship and shell from
     * anyone; ironclads beat wooden ships, an admiral's line beats the same ships fought by their captains, a monitor
     * holds her own inshore against two frigates
     */
    private static List<Step> broadsideSteps() {
        List<Step> st = new ArrayList<>();
        boolean[] ok = {true};
        java.util.function.BiConsumer<Boolean, String> check = (good, what) -> {
            log("broadside: " + (good ? "ok " : "WRONG ") + what);
            if (!good) ok[0] = false;
        };
        var MW = dev.octocraft.war.navy.ShipClass.MAN_OF_WAR;
        var IC = dev.octocraft.war.navy.ShipClass.IRONCLAD;
        var FR = dev.octocraft.war.navy.ShipClass.FRIGATE;
        var MO = dev.octocraft.war.navy.ShipClass.MONITOR;
        var PORT = dev.octocraft.war.navy.NavalTactics.Slot.PORT;
        var STBD = dev.octocraft.war.navy.NavalTactics.Slot.STARBOARD;
        var BOW = dev.octocraft.war.navy.NavalTactics.Slot.BOW;
        var TUR = dev.octocraft.war.navy.NavalTactics.Slot.TURRET;
        var A = dev.octocraft.war.navy.NavalTactics.Ammo.class;
        st.add(step(0, (mc, s) -> s.execute(() -> {
            // a man-of-war heading east (0) at the origin; the target placed round her
            var n = seaFight(1, new double[] {0, 0, 0}, captains(), new dev.octocraft.war.navy.ShipClass[] {MW, MO}, new double[] {0, 30, 0}, captains(), MW);
            var me = n.side(0).get(0);
            var mon = n.side(0).get(1);
            var t = n.side(1).getFirst();
            java.util.function.BiConsumer<Double, Double> put = (x, z) -> { t.x = x; t.z = z; };
            put.accept(0.0, 30.0);                                   // +z is to starboard of a ship heading east
            check.accept(n.bears(me, STBD, t) && !n.bears(me, PORT, t) && !n.bears(me, BOW, t), "abeam to starboard: the starboard broadside bears, not the port");
            put.accept(0.0, -30.0);
            check.accept(n.bears(me, PORT, t) && !n.bears(me, STBD, t), "abeam to port: the port broadside");
            put.accept(40.0, 2.0);
            check.accept(!n.bears(me, PORT, t) && !n.bears(me, STBD, t) && n.bears(me, BOW, t), "dead ahead: only the bow chasers");
            mon.x = 0; mon.z = 0; mon.heading = 0; me.x = 500;              // the monitor in her place
            put.accept(30.0, 22.0);                                  // about 36 degrees off the bow
            check.accept(n.bears(mon, TUR, t) && !dev.octocraft.war.navy.NavalTactics.inArc(MW, STBD, 36), "36 degrees off the bow: a monitor's turret bears, a broadside not");
            me.x = 0;
            mon.x = 500;
            put.accept(0.0, 70.0);
            me.ammo = dev.octocraft.war.navy.NavalTactics.Ammo.ROUND;
            boolean roundReach = n.bears(me, STBD, t);
            me.ammo = dev.octocraft.war.navy.NavalTactics.Ammo.GRAPE;
            check.accept(roundReach && !n.bears(me, STBD, t), "70 blocks: round shot reaches, grape doesn't (" + Math.round(dev.octocraft.war.navy.NavalTactics.Ammo.GRAPE.reach()) + ")");
            put.accept(0.0, 200.0);
            me.ammo = dev.octocraft.war.navy.NavalTactics.Ammo.ROUND;
            check.accept(!n.bears(me, STBD, t), "200 blocks: out of range");
            // reload
            put.accept(0.0, 25.0);
            n.fire(me, STBD, t);
            double full = me.reload[STBD.ordinal()];
            me.ship.crew = 0.4;
            n.fire(me, STBD, t);
            double short_ = me.reload[STBD.ordinal()];
            me.ship.crew = 1;
            var gunner = admiralCmd();
            gunner.reloadMul = 0.85;
            n.commands.put(me.fleet, gunner);
            n.fire(me, STBD, t);
            double drilled = me.reload[STBD.ordinal()];
            n.commands.put(me.fleet, captains());
            check.accept(Math.abs(full - dev.octocraft.war.navy.NavalTactics.battery(MW).reloadSide()) < 0.5 && short_ > full * 1.3 && drilled < full,
                    String.format("broadside reload: %.1f s, %.1f s with 40%% of her crew, %.1f s under a gunnery admiral", full, short_, drilled));
            me.reload[PORT.ordinal()] = 0;
            dev.octocraft.war.navy.NavalAi.setAmmo(me, dev.octocraft.war.navy.NavalTactics.Ammo.CHAIN);
            check.accept(me.reload[PORT.ordinal()] > 0, "a change of shot draws the charges: the loaded port battery reloads");
            // raking: the same weight of round shot from abeam and from astern into fresh targets
            double[] hull = new double[2], crew = new double[2];
            for (int i = 0; i < 2; i++) {
                var r = seaFight(5, new double[] {0, 0, 0}, captains(), new dev.octocraft.war.navy.ShipClass[] {MW}, new double[] {0, 0, 0}, captains(), MW);
                var a = r.side(0).getFirst();
                var b = r.side(1).getFirst();
                b.x = 0; b.z = 0; b.heading = 0;
                if (i == 0) { a.x = 0; a.z = 25; } else { a.x = -25; a.z = 0; }   // abeam; astern
                double h0 = b.ship.hp, c0 = b.ship.crew;
                r.hit(a, STBD, b, 8, dev.octocraft.war.navy.NavalTactics.Ammo.ROUND);
                hull[i] = h0 - b.ship.hp;
                crew[i] = c0 - b.ship.crew;
            }
            check.accept(hull[1] > hull[0] * 1.6 && crew[1] > crew[0] * 2.5, String.format("raked from astern: hull %.1f against %.1f abeam, crew %.3f against %.3f",
                    hull[1], hull[0], crew[1], crew[0]));
            // the kinds of shot, the same hits on a fresh man-of-war each
            java.util.Map<String, double[]> eff = new java.util.LinkedHashMap<>();
            for (var am : dev.octocraft.war.navy.NavalTactics.Ammo.values()) {
                var r = seaFight(6, new double[] {0, 0, 0}, captains(), new dev.octocraft.war.navy.ShipClass[] {MW}, new double[] {0, 0, 0}, captains(), MW);
                var a = r.side(0).getFirst();
                var b = r.side(1).getFirst();
                a.x = 0; a.z = 25; b.x = 0; b.z = 0; b.heading = 0;
                r.hit(a, STBD, b, 8, am);
                eff.put(am.name(), new double[] {b.cls.hp - b.ship.hp, 1 - b.ship.sails, 1 - b.ship.crew, b.fire});
            }
            double[] R = eff.get("ROUND"), C = eff.get("CHAIN"), G = eff.get("GRAPE"), S = eff.get("SHELL");
            check.accept(R[0] > C[0] * 4 && R[0] > G[0] * 8, String.format("round shot holes the hull: %.1f (chain %.1f, grape %.1f)", R[0], C[0], G[0]));
            check.accept(C[1] > R[1] * 4, String.format("chain shot cuts the rigging: sails -%.3f (round -%.3f)", C[1], R[1]));
            check.accept(G[2] > R[2] * 3, String.format("grape cuts down the crew: -%.3f (round -%.3f)", G[2], R[2]));
            check.accept(S[3] > R[3] * 5 && S[3] > 0.05, String.format("shell sets oak afire: fire %.2f (round %.2f)", S[3], R[3]));
            // armour
            double[] dmg = new double[4];
            Object[][] cases = {{MW, MW, "ROUND"}, {MW, IC, "ROUND"}, {IC, IC, "ROUND"}, {IC, IC, "SHELL"}};
            for (int i = 0; i < cases.length; i++) {
                var r = seaFight(7, new double[] {0, 0, 0}, captains(), new dev.octocraft.war.navy.ShipClass[] {(dev.octocraft.war.navy.ShipClass) cases[i][0]},
                        new double[] {0, 0, 0}, captains(), (dev.octocraft.war.navy.ShipClass) cases[i][1]);
                var a = r.side(0).getFirst();
                var b = r.side(1).getFirst();
                a.x = 0; a.z = 25; b.x = 0; b.z = 0; b.heading = 0;
                r.hit(a, STBD, b, 8, dev.octocraft.war.navy.NavalTactics.Ammo.valueOf((String) cases[i][2]));
                dmg[i] = b.cls.hp - b.ship.hp;
            }
            check.accept(dmg[1] < dmg[0] * 0.4 && dmg[2] > dmg[1] * 2 && dmg[3] < dmg[2] * 0.7,
                    String.format("armour: oak's round shot on oak %.1f, on iron %.1f; an ironclad's rifles on iron %.1f, her shell on iron %.1f", dmg[0], dmg[1], dmg[2], dmg[3]));
            // battles fought out
            int icWins = 0, lineWins = 0, monHolds = 0;
            for (long seed = 1; seed <= 4; seed++) {
                if (fightOut(seaFight(seed, new double[] {0, 0, 0}, captains(), new dev.octocraft.war.navy.ShipClass[] {IC},
                        new double[] {0, 60, 180}, captains(), MW, MW), 900) == 0) icWins++;
            }
            java.util.Random pos = new java.util.Random(5);                     // met anyhow, at any range: the admiral's hand, not a lucky start
            for (long seed = 1; seed <= 60; seed++) {
                double br = pos.nextDouble() * Math.PI * 2, far = 70 + pos.nextDouble() * 60;
                if (fightOut(seaFight(seed, new double[] {0, 0, pos.nextDouble() * 360}, admiralCmd(), new dev.octocraft.war.navy.ShipClass[] {MW, MW, MW},
                        new double[] {Math.cos(br) * far, Math.sin(br) * far, pos.nextDouble() * 360}, captains(), MW, MW, MW), 900) == 0) lineWins++;
            }
            for (long seed = 1; seed <= 3; seed++) {
                var m = seaFight(seed, new double[] {0, 0, 0}, captains(), new dev.octocraft.war.navy.ShipClass[] {MO}, new double[] {-20, 0, 180}, captains(), FR, FR);
                for (double tt = 0; tt < 45; tt += 0.2) m.step(0.2);
                double mos = m.side(0).getFirst().hull(), frs = (m.side(1).get(0).hull() + m.side(1).get(1).hull()) / 2;
                if (mos > frs && mos > 0.3) monHolds++;
            }
            check.accept(icWins >= 3, "an ironclad against two men-of-war: wins " + icWins + " of 4");
            check.accept(lineWins >= 33, "three men-of-war under an admiral (line, shot chosen) against three fought by their captains: wins " + lineWins + " of 60");
            check.accept(monHolds == 3, "a monitor inshore against two frigates: ahead after 45 s in " + monHolds + " of 3");
            pass("broadside", ok[0], "arcs, range, reload (crew, admiral, change of shot), raking, the four shots, armour, ironclads, the admiral's line, the monitor");
        })));
        st.add(step(10, (mc, s) -> {}));
        return st;
    }

    /**
     * boarding: a crew whose morale breaks strikes; an enemy lying by a struck ship takes possession (a prize with a
     * prize crew, on the captor's side); boarders carry a short-handed ship, a battened-down monitor throws them back;
     * scuttling sinks a prize; on the world: a struck ship left when her side is beaten goes to the victor and joins his
     * fleet; crew and sails are saved (old saves load full); an admiral advising only keeps his bonuses but doesn't fight
     * the ships, and is saved so
     */
    private static List<Step> boardingSteps() {
        List<Step> st = new ArrayList<>();
        final int X = 920000, Z = 0;
        boolean[] ok = {true};
        java.util.UUID[] ids = new java.util.UUID[4];                 // blue fleet, red fleet, the red ship, blue nation
        java.util.function.BiConsumer<Boolean, String> check = (good, what) -> {
            log("boarding: " + (good ? "ok " : "WRONG ") + what);
            if (!good) ok[0] = false;
        };
        var MW = dev.octocraft.war.navy.ShipClass.MAN_OF_WAR;
        var FR = dev.octocraft.war.navy.ShipClass.FRIGATE;
        var MO = dev.octocraft.war.navy.ShipClass.MONITOR;
        var K = dev.octocraft.war.navy.NavalBattle.Kind.class;
        st.add(step(0, (mc, s) -> s.execute(() -> {
            // morale breaks: she strikes
            var n = seaFight(1, new double[] {0, 0, 0}, captains(), new dev.octocraft.war.navy.ShipClass[] {MW}, new double[] {0, 100, 0}, captains(), MW, MW);
            var blue = n.side(0).getFirst();
            var red = n.side(1).getFirst();
            red.morale = dev.octocraft.war.navy.NavalTactics.STRIKE - 0.02;
            red.lastHit = n.time;
            n.step(0.2);
            check.accept(red.struck && n.events.stream().anyMatch(e -> e.kind() == dev.octocraft.war.navy.NavalBattle.Kind.STRUCK),
                    "morale broken: she strikes her colours");
            check.accept(!n.bears(blue, dev.octocraft.war.navy.NavalTactics.Slot.STARBOARD, red), "nobody fires on a struck ship");
            // lying by her: possession
            blue.x = red.x; blue.z = red.z - 9; blue.heading = red.heading; blue.order.set(dev.octocraft.war.navy.NavalBattle.Order.HOLD, null);
            var other = n.side(1).get(1);
            other.x = red.x + 110; other.z = red.z; other.fireAtWill = false; other.order.set(dev.octocraft.war.navy.NavalBattle.Order.HOLD, null);   // her consort off, out of the fight
            double crewBefore = blue.ship.crew;
            for (int i = 0; i < 30; i++) { n.step(0.2); blue.x = red.x; blue.z = red.z - 9; }
            check.accept(red.side == 0 && red.prize && !red.struck && red.ship.crew < 0.5 && blue.ship.crew < crewBefore,
                    String.format("possession after %.0f s alongside: a prize on our side with a prize crew of %.0f%% (from ours: %.0f%% -> %.0f%%)",
                            dev.octocraft.war.navy.NavalTactics.TAKE, red.ship.crew * 100, crewBefore * 100, blue.ship.crew * 100));
            n.scuttle(red);
            check.accept(red.sunk, "a prize scuttled");
            // boarders: a man-of-war carries a short-handed frigate
            var b = seaFight(2, new double[] {0, 0, 0}, captains(), new dev.octocraft.war.navy.ShipClass[] {MW}, new double[] {0, 5, 0}, captains(), FR);
            var mw = b.side(0).getFirst();
            var fr = b.side(1).getFirst();
            fr.ship.crew = 0.3;
            mw.x = 0; mw.z = 0; fr.x = 0; fr.z = 5; fr.heading = 0; mw.heading = 0;
            mw.order.set(dev.octocraft.war.navy.NavalBattle.Order.BOARD, fr.id());
            fr.order.set(dev.octocraft.war.navy.NavalBattle.Order.HOLD, null);
            fr.fireAtWill = false;
            mw.fireAtWill = false;
            for (int i = 0; i < 300 && fr.side == 1; i++) b.step(0.2);
            check.accept(fr.side == 0 && fr.prize && fr.nation.equals(mw.nation), String.format("boarded: the frigate (crew 30%%) carried by the man-of-war's boarders (her crew now %.0f%%)", mw.ship.crew * 100));
            // a monitor battened down throws them back
            var m = seaFight(3, new double[] {0, 0, 0}, captains(), new dev.octocraft.war.navy.ShipClass[] {MW}, new double[] {0, 5, 0}, captains(), MO);
            var mw2 = m.side(0).getFirst();
            var mo = m.side(1).getFirst();
            mw2.ship.crew = 0.3;
            mw2.x = 0; mw2.z = 0; mo.x = 0; mo.z = 5; mo.heading = 0; mw2.heading = 0;
            mw2.order.set(dev.octocraft.war.navy.NavalBattle.Order.BOARD, mo.id());
            mo.order.set(dev.octocraft.war.navy.NavalBattle.Order.HOLD, null);
            mo.fireAtWill = false;
            mw2.fireAtWill = false;
            boolean repelled = false;
            for (int i = 0; i < 300 && mo.side == 1; i++) {
                m.step(0.2);
                if (m.events.stream().anyMatch(e -> e.kind() == dev.octocraft.war.navy.NavalBattle.Kind.REPELLED)) repelled = true;
            }
            check.accept(mo.side == 1 && repelled, "a monitor battened down under her turret throws back the boarders of a short-handed man-of-war");
            // saved: crew and sails, old saves full; an admiral advising
            var f = new dev.octocraft.war.navy.Fleet(java.util.UUID.randomUUID(), java.util.UUID.randomUUID(), "Probe");
            f.ships.add(new dev.octocraft.war.navy.Fleet.Ship(MW, "Probe"));
            f.ships.getFirst().crew = 0.35;
            f.ships.getFirst().sails = 0.6;
            var back = dev.octocraft.war.navy.Fleet.fromTag(f.toTag());
            var old = f.toTag();
            ((net.minecraft.nbt.CompoundTag) old.getList("ships", 10).get(0)).remove("crew");
            ((net.minecraft.nbt.CompoundTag) old.getList("ships", 10).get(0)).remove("sails");
            var oldBack = dev.octocraft.war.navy.Fleet.fromTag(old);
            check.accept(Math.abs(back.ships.getFirst().crew - 0.35) < 1e-9 && Math.abs(back.ships.getFirst().sails - 0.6) < 1e-9
                    && oldBack.ships.getFirst().crew == 1 && oldBack.ships.getFirst().sails == 1, "crew and sails saved; an old save's ships come back fully manned");
            var adm = new dev.octocraft.war.navy.Admiral(java.util.UUID.randomUUID(), java.util.UUID.randomUUID(), "Probe");
            adm.adviseOnly = true;
            var admBack = dev.octocraft.war.navy.Admiral.fromTag(adm.toTag());
            var oldAdm = adm.toTag();
            oldAdm.remove("advise");
            check.accept(admBack.adviseOnly && !dev.octocraft.war.navy.Admiral.fromTag(oldAdm).adviseOnly, "advise only saved; older saves command");
            // on the world: a fight between two fleets, the red ship struck and her side beaten
            var w = dev.octocraft.world.OctoWorldData.get(s).state;
            dev.octocraft.war.navy.Fleets.TEST_COAST = X + 400;
            var bn = testNation(s, "Prizeland", "british", 0x3355BB);
            var rn = testNation(s, "Struckland", "spanish", 0xBB3333);
            w.setRelation(bn.id, rn.id, dev.octocraft.world.Relation.WAR);
            var bf = navyFleet(s, bn.id, "Prize Squadron", X - 100, Z, MW, FR);
            var rf = navyFleet(s, rn.id, "Doomed Squadron", X - 100, Z + 40, FR);
            bf.mission = dev.octocraft.war.navy.Fleet.Mission.HOLD;
            rf.mission = dev.octocraft.war.navy.Fleet.Mission.HOLD;
            ids[0] = bf.id;
            ids[1] = rf.id;
            ids[2] = rf.ships.getFirst().id;
            ids[3] = bn.id;
            // the advise toggle: bonuses kept, the battle left to the player and captains
            bn.treasury += dev.octocraft.war.navy.Admiral.COST;
            check.accept(dev.octocraft.war.navy.NavalOps.raise(s, w, bn, "Probe Advisor") == null, "an admiral raised");
            var a = w.admirals.getLast();
            dev.octocraft.war.navy.NavalOps.assign(w, bn, a.id.toString(), bf.id + "|");
            check.accept(dev.octocraft.war.navy.NavalBattles.command(w, bf).ai, "in command he fights the ships");
            dev.octocraft.war.navy.NavalOps.advise(s, w, bn, a.id.toString(), "on");
            var cmd = dev.octocraft.war.navy.NavalBattles.command(w, bf);
            check.accept(a.adviseOnly && !cmd.ai && Math.abs(cmd.fireMul - a.fireMul()) < 1e-9 && dev.octocraft.war.navy.NavalOps.operation(s, w, bn, a.id.toString(), "HUNT|0|0") != null,
                    "advising: no operations, the captains fight, his gunnery still counts (x" + String.format("%.2f", cmd.fireMul) + ")");
            dev.octocraft.war.navy.NavalBattles.engage(s, w, bf, rf);
            var battle = dev.octocraft.war.navy.NavalBattles.of(bf.id);
            check.accept(battle != null && battle.ships.size() == 3, "the fleets met: a battle of " + (battle == null ? 0 : battle.ships.size()) + " ships");
            if (battle != null) {
                var r = battle.find(ids[2]);
                r.struck = true;                                    // she has struck: her side has nothing left fighting
            }
        })));
        st.add(step(60, (mc, s) -> s.execute(() -> {
            var w = dev.octocraft.world.OctoWorldData.get(s).state;
            var bf = fleet(s, ids[0]);
            var rf = fleet(s, ids[1]);
            check.accept(dev.octocraft.war.navy.NavalBattles.of(ids[0]) == null, "the battle is over");
            var prize = bf == null ? null : bf.ship(ids[2]);
            check.accept(prize != null && (rf == null || rf.ship(ids[2]) == null) && prize.crew < 0.5,
                    "the struck frigate joined the victor's squadron as a prize" + (prize == null ? "" : String.format(" (prize crew %.0f%%)", prize.crew * 100)));
            check.accept(bf != null && bf.fighting == null, "the victors are no longer fighting");
            w.fleets.removeIf(f -> f.id.equals(ids[0]) || f.id.equals(ids[1]));
            w.admirals.removeIf(x -> x.nation.equals(ids[3]));
            dev.octocraft.war.navy.Fleets.TEST_COAST = Double.NaN;
            pass("boarding", ok[0], "strike on broken morale, possession, prize crew, boarders carry a ship, a monitor repels them, scuttle, saved, advise only, a prize joins the victor's fleet");
        })));
        st.add(step(70, (mc, s) -> {}));
        return st;
    }

    // ---------------------------------------------------------------- the light warships: frigates and monitors

    /**
     * frigates and monitors: both are items the naval dockyard builds; the frigate is faster and cheaper (fewer guns,
     * quicker to build) than a man-of-war and keeps sailing without coal; the monitor is armoured like an ironclad at a
     * fraction of the cost and time but slow; far from land (the test coast) she makes half speed and burns twice the
     * coal per block; two frigates against a monitor inshore lose
     */
    private static List<Step> frigateSteps() {
        List<Step> st = new ArrayList<>();
        final int X = 840000, Z = 0;
        boolean[] ok = {true};
        java.util.UUID[] ids = new java.util.UUID[6];                 // inshore monitor, offshore monitor, frigates, monitor (fight)
        double[] coal = new double[4];
        java.util.function.BiConsumer<Boolean, String> check = (good, what) -> {
            log("frigates: " + (good ? "ok " : "WRONG ") + what);
            if (!good) ok[0] = false;
        };
        var FR = dev.octocraft.war.navy.ShipClass.FRIGATE;
        var MO = dev.octocraft.war.navy.ShipClass.MONITOR;
        var MW = dev.octocraft.war.navy.ShipClass.MAN_OF_WAR;
        var IC = dev.octocraft.war.navy.ShipClass.IRONCLAD;
        st.add(step(0, (mc, s) -> s.execute(() -> {
            var w = dev.octocraft.world.OctoWorldData.get(s).state;
            // the numbers
            check.accept(FR.speed > MW.speed && FR.hp < MW.hp && FR.surface < MW.surface,
                    String.format("frigate: speed %.2f > man-of-war %.2f, hull %.0f < %.0f, guns %.0f < %.0f", FR.speed, MW.speed, FR.hp, MW.hp, FR.surface, MW.surface));
            check.accept(MO.armour >= 0.9 * IC.armour && MO.armour > 5 * MW.armour && MO.speed < MW.speed && MO.speed < FR.speed / 1.5,
                    String.format("monitor: armour %.0f (ironclad %.0f, man-of-war %.0f), speed %.2f (man-of-war %.2f)", MO.armour, IC.armour, MW.armour, MO.speed, MW.speed));
            check.accept(MO.coastal() && !FR.coastal() && FR.rigged() && !MO.rigged() && FR.sailSpeed() > 0,
                    "the monitor is coastal; the frigate is rigged (sails on without coal at " + FR.sailSpeed() + ")");
            check.accept(FR.detection > MW.detection && MO.visibility < MW.visibility,
                    "the frigate sees furthest (scouting " + FR.detection + "), the monitor is hardest to see (" + MO.visibility + ")");
            check.accept(FR.burn() < dev.octocraft.war.navy.ShipClass.STEAM_CLIPPER.burn() && MO.burn() < IC.burn(),
                    "coal per 1000 blocks: frigate " + FR.burn() + ", monitor " + MO.burn() + ", ironclad " + IC.burn());
            // built at the dockyard: cheaper and quicker than their big sisters
            var dock = dev.octocraft.town.BuildingTypes.get(Octocraft.id("naval_dockyard")).flatMap(e -> e.type().production());
            java.util.Map<String, dev.octocraft.town.BuildingType.Recipe> rec = new java.util.HashMap<>();
            if (dock.isPresent()) for (var r : dock.get().recipes()) rec.put(r.id(), r);
            check.accept(rec.containsKey("frigate") && rec.containsKey("monitor"), "the naval dockyard builds both: " + rec.keySet());
            if (rec.containsKey("frigate") && rec.containsKey("monitor")) {
                java.util.function.Function<dev.octocraft.town.BuildingType.Recipe, Integer> total = r -> r.inputs().values().stream().mapToInt(Integer::intValue).sum();
                java.util.function.BiFunction<dev.octocraft.town.BuildingType.Recipe, String, Integer> of = (r, item) -> r.inputs().entrySet().stream()
                        .filter(e -> e.getKey().raw().equals(item)).mapToInt(java.util.Map.Entry::getValue).sum();
                var f = rec.get("frigate"); var m = rec.get("man_of_war"); var mo = rec.get("monitor"); var ic = rec.get("ironclad");
                check.accept(f.cycleSeconds() < m.cycleSeconds() && total.apply(f) < total.apply(m) && of.apply(f, "octocraft:cannon") < of.apply(m, "octocraft:cannon"),
                        String.format("frigate: %.0f s, %d materials, %d cannon (man-of-war %.0f s, %d, %d)", f.cycleSeconds(), total.apply(f),
                                of.apply(f, "octocraft:cannon"), m.cycleSeconds(), total.apply(m), of.apply(m, "octocraft:cannon")));
                check.accept(mo.cycleSeconds() < ic.cycleSeconds() / 1.5 && of.apply(mo, "octocraft:steel_ingot") < of.apply(ic, "octocraft:steel_ingot") / 2,
                        String.format("monitor: %.0f s, %d steel (ironclad %.0f s, %d steel)", mo.cycleSeconds(), of.apply(mo, "octocraft:steel_ingot"),
                                ic.cycleSeconds(), of.apply(ic, "octocraft:steel_ingot")));
            }
            check.accept(net.minecraft.core.registries.BuiltInRegistries.ITEM.containsKey(Octocraft.id("frigate"))
                    && net.minecraft.core.registries.BuiltInRegistries.ITEM.containsKey(Octocraft.id("monitor")), "both are items");
            check.accept(dev.octocraft.vehicle.VehicleSizes.has("ship_frigate") && dev.octocraft.vehicle.VehicleSizes.has("ship_monitor")
                    && dev.octocraft.vehicle.VehicleSizes.get("ship_frigate").length() < dev.octocraft.vehicle.VehicleSizes.get("ship_man_of_war").length(),
                    "both have models; the frigate is drawn smaller than a man-of-war");
            // a frigate out of coal sails on
            var lone = new dev.octocraft.war.navy.Fleet(java.util.UUID.randomUUID(), java.util.UUID.randomUUID(), "probe");
            lone.ships.add(new dev.octocraft.war.navy.Fleet.Ship(FR, "probe"));
            lone.ships.getFirst().coal = 0;
            check.accept(!lone.deadInWater() && lone.speed() > 0 && lone.range() == Double.MAX_VALUE,
                    String.format("a frigate without coal is not dead in the water: speed %.2f under sail", lone.speed()));
            // the coast: everything west of X is sea; one monitor inshore, one far out, both steaming west
            dev.octocraft.war.navy.Fleets.TEST_COAST = X;
            var blue = testNation(s, "Monitoria", "american", 0x3355BB);
            var red = testNation(s, "Frigatia", "french", 0xBB3333);
            w.setRelation(blue.id, red.id, dev.octocraft.world.Relation.WAR);
            var in = navyFleet(s, blue.id, "Inshore", X - 20, Z, MO);
            var off = navyFleet(s, blue.id, "Offshore", X - 2000, Z + 3000, MO);
            for (var f : List.of(in, off)) {
                f.mission = dev.octocraft.war.navy.Fleet.Mission.MOVE;
                f.points.add(new double[] {f.x - 5000, f.z});
                f.status = dev.octocraft.war.navy.Fleet.Status.SAILING;
            }
            ids[0] = in.id;
            ids[1] = off.id;
            coal[0] = in.ships.getFirst().coal;
            coal[1] = off.ships.getFirst().coal;
            coal[2] = in.x;
            coal[3] = off.x;
            // the fight: two frigates against a monitor, close inshore
            var fr = navyFleet(s, red.id, "Raiders", X - 50, Z + 6000, FR, FR);
            var mo = navyFleet(s, blue.id, "Harbour Defence", X - 30, Z + 6000, MO);
            fr.mission = dev.octocraft.war.navy.Fleet.Mission.STRIKE;
            mo.mission = dev.octocraft.war.navy.Fleet.Mission.HOLD;
            ids[2] = fr.id;
            ids[3] = mo.id;
        })));
        st.add(step(50, (mc, s) -> s.execute(() -> {
            var in = fleet(s, ids[0]); var off = fleet(s, ids[1]);
            if (in == null || off == null) { check.accept(false, "the monitors are gone"); return; }
            double dIn = coal[2] - in.x, dOff = coal[3] - off.x;
            double cIn = coal[0] - in.ships.getFirst().coal, cOff = coal[1] - off.ships.getFirst().coal;
            check.accept(dev.octocraft.war.navy.Fleets.openSea(off) && !dev.octocraft.war.navy.Fleets.openSea(in), "far out she is in the open sea, inshore not");
            check.accept(dOff > 0 && dOff < dIn * 0.6, String.format("open sea: %.0f blocks against %.0f inshore", dOff, dIn));
            check.accept(cOff / Math.max(1, dOff) > 1.8 * cIn / Math.max(1, dIn), String.format("coal a block: %.3f open sea, %.3f inshore",
                    cOff / Math.max(1, dOff), cIn / Math.max(1, dIn)));
            var w = dev.octocraft.world.OctoWorldData.get(s).state;
            w.fleets.remove(in);
            w.fleets.remove(off);
        })));
        st.add(step(900, (mc, s) -> s.execute(() -> {
            var w = dev.octocraft.world.OctoWorldData.get(s).state;
            var fr = fleet(s, ids[2]); var mo = fleet(s, ids[3]);
            double frs = fr == null ? 0 : fr.strengthShare(), mos = mo == null ? 0 : mo.strengthShare();
            check.accept(mo != null && mos > frs && mos > 0.3, String.format("two frigates against a monitor inshore: monitor %.0f%%, frigates %.0f%% (%s)",
                    mos * 100, frs * 100, fr == null ? "all sunk" : fr.ships.size() + " left, " + fr.mission));
            if (fr != null) w.fleets.remove(fr);
            if (mo != null) w.fleets.remove(mo);
            dev.octocraft.war.navy.Fleets.TEST_COAST = Double.NaN;
            pass("frigates", ok[0], "frigate fast, cheap and rigged; monitor armoured, slow, cheap and coastal; both built and drawn; a fight resolves");
        })));
        st.add(step(910, (mc, s) -> {}));
        return st;
    }

    // ---------------------------------------------------------------- ships' names

    /**
     * ships' names: the navy's style by culture (HMS, USS, SMS, French names without one), no repeats; a fleet formed at
     * a port names its ships so; renaming (and refusing bad names); names and ids survive a save; ships in an older
     * save without names or ids get them on load
     */
    private static List<Step> shipNameSteps() {
        List<Step> st = new ArrayList<>();
        final int X = 860000, Z = 0;
        boolean[] ok = {true};
        java.util.function.BiConsumer<Boolean, String> check = (good, what) -> {
            log("shipnames: " + (good ? "ok " : "WRONG ") + what);
            if (!good) ok[0] = false;
        };
        var MW = dev.octocraft.war.navy.ShipClass.MAN_OF_WAR;
        st.add(step(0, (mc, s) -> s.execute(() -> {
            var r = new java.util.Random(7);
            String gb = dev.octocraft.war.navy.ShipNames.pick("british", MW, java.util.Set.of(), r);
            String us = dev.octocraft.war.navy.ShipNames.pick("american", dev.octocraft.war.navy.ShipClass.MONITOR, java.util.Set.of(), r);
            String de = dev.octocraft.war.navy.ShipNames.pick("german", dev.octocraft.war.navy.ShipClass.FRIGATE, java.util.Set.of(), r);
            String at = dev.octocraft.war.navy.ShipNames.pick("austrian", MW, java.util.Set.of(), r);
            String fr = dev.octocraft.war.navy.ShipNames.pick("french", dev.octocraft.war.navy.ShipClass.IRONCLAD, java.util.Set.of(), r);
            String cl = dev.octocraft.war.navy.ShipNames.pick("british", dev.octocraft.war.navy.ShipClass.CLIPPER, java.util.Set.of(), r);
            check.accept(gb.startsWith("HMS ") && us.startsWith("USS ") && de.startsWith("SMS ") && at.startsWith("SMS "), "prefixes: " + gb + ", " + us + ", " + de + ", " + at);
            check.accept(!fr.contains(" ") || dev.octocraft.war.navy.ShipNames.names("french").contains(fr), "French: " + fr);
            check.accept(fr.isEmpty() || dev.octocraft.war.navy.ShipNames.names("french").contains(fr), "a French name from the list: " + fr);
            check.accept(!cl.startsWith("HMS"), "a clipper (transport) has no HMS: " + cl);
            java.util.Set<String> taken = new java.util.HashSet<>();
            boolean unique = true;
            for (int i = 0; i < 40; i++) unique &= taken.add(dev.octocraft.war.navy.ShipNames.pick("british", MW, taken, r));
            check.accept(unique, "40 British ships, no two alike (the list runs out at " + dev.octocraft.war.navy.ShipNames.names("british").size()
                    + ": then 'II'): " + taken.stream().filter(n -> n.endsWith(" II")).findFirst().orElse("-"));
            for (String n : taken) if (dev.octocraft.war.Officer.clean(n) == null) { check.accept(false, "a generated name fails the name check: " + n); break; }
            // a fleet formed at a port of the player's nation: its navy's names
            ServerPlayer p = player(s);
            var w = dev.octocraft.world.OctoWorldData.get(s).state;
            if (w.nationOf(p.getUUID()) == null) dev.octocraft.world.TerritoryService.createNation(p, "Namesake", 0x3B6FD9, "british");
            TownRecord t = testCity(s, new BlockPos(X, 0, Z), "Christening", true, "port");
            OctoWorld.get(s).setNation(s, t, w.nationOf(p.getUUID()).id);
        })));
        st.add(step(60, (mc, s) -> s.execute(() -> {
            ServerPlayer p = player(s);
            var w = dev.octocraft.world.OctoWorldData.get(s).state;
            var n = w.nationOf(p.getUUID());
            TownRecord t = townNamed(s, "Christening");
            TownState ts = TownData.get(s).state(t.id());
            ts.stockpile.put("octocraft:frigate", 2);
            ts.stockpile.put("octocraft:monitor", 1);
            int before = w.fleets.size();
            dev.octocraft.war.navy.Fleets.command(p, dev.octocraft.war.navy.Fleets.Op.CREATE.ordinal(), List.of(), List.of(), t.id().toString(), false);
            var f = w.fleets.size() > before ? w.fleets.getLast() : null;
            if (f == null) { check.accept(false, "no fleet formed at Christening (port " + dev.octocraft.logistics.LogisticsService.terminal(ts, Octocraft.id("port")) + ")"); }
            else {
                String pre = dev.octocraft.war.navy.ShipNames.prefix(n.culture);
                boolean styled = true;
                java.util.Set<String> names = new java.util.HashSet<>();
                for (var sh : f.ships) { styled &= pre.isEmpty() || sh.name.startsWith(pre + " "); names.add(sh.name); }
                check.accept(f.ships.size() == 3 && styled && names.size() == 3, n.culture + " fleet formed: " + f.ships.stream().map(x -> x.name + " (" + x.cls.title() + ")").toList());
                // renaming one ship
                var sh = f.ships.getFirst();
                check.accept(dev.octocraft.war.navy.Fleets.renameShip(List.of(f), sh.id + "|  Sans  Pareil ") == null && sh.name.equals("Sans Pareil"), "renamed: " + sh.name);
                String e1 = dev.octocraft.war.navy.Fleets.renameShip(List.of(f), sh.id + "|   ");
                String e2 = dev.octocraft.war.navy.Fleets.renameShip(List.of(f), sh.id + "|" + "X".repeat(dev.octocraft.war.Officer.NAME_MAX + 1));
                String e3 = dev.octocraft.war.navy.Fleets.renameShip(List.of(f), sh.id + "|Bad<name>");
                check.accept(e1 != null && e2 != null && e3 != null && sh.name.equals("Sans Pareil"), "refused: blank, too long, odd letters (" + e3 + ")");
                dev.octocraft.war.navy.Fleets.command(p, dev.octocraft.war.navy.Fleets.Op.RENAME.ordinal(), List.of(f.id.toString()), List.of(), "Channel Squadron", false);
                check.accept(f.name.equals("Channel Squadron"), "the fleet renamed: " + f.name);
                // saved and loaded
                var back = dev.octocraft.world.WorldSnapshot.fromTag(w.toTag());
                var bf = back.fleets.stream().filter(x -> x.id.equals(f.id)).findFirst().orElse(null);
                boolean same = bf != null && bf.ships.size() == f.ships.size();
                for (int i = 0; same && i < f.ships.size(); i++) same = bf.ships.get(i).name.equals(f.ships.get(i).name) && bf.ships.get(i).id.equals(f.ships.get(i).id);
                check.accept(same, "names and ids saved and loaded");
                // an older save: no names, no ids
                var tag = w.toTag();
                for (var x : tag.getList("fleets", net.minecraft.nbt.Tag.TAG_COMPOUND)) {
                    var ft = (net.minecraft.nbt.CompoundTag) x;
                    if (!ft.getUUID("id").equals(f.id)) continue;
                    for (var y : ft.getList("ships", net.minecraft.nbt.Tag.TAG_COMPOUND)) {
                        ((net.minecraft.nbt.CompoundTag) y).putString("n", "");
                        ((net.minecraft.nbt.CompoundTag) y).remove("id");
                    }
                }
                var old = dev.octocraft.world.WorldSnapshot.fromTag(tag);
                var of = old.fleets.stream().filter(x -> x.id.equals(f.id)).findFirst().orElse(null);
                boolean named = of != null;
                if (of != null) for (var x : of.ships) named &= !x.name.isBlank() && (pre.isEmpty() || x.name.startsWith(pre + " ")) && x.id != null;
                check.accept(named, "an old save's ships get names: " + (of == null ? "-" : of.ships.stream().map(x -> x.name).toList()));
                w.fleets.remove(f);
            }
            pass("shipnames", ok[0], "names by culture without repeats, given when a fleet forms, renamed and checked, saved, old saves named");
        })));
        st.add(step(70, (mc, s) -> {}));
        return st;
    }

    // ---------------------------------------------------------------- admirals

    private static dev.octocraft.war.navy.Admiral adm(MinecraftServer s, java.util.UUID id) {
        for (var a : dev.octocraft.world.OctoWorldData.get(s).state.admirals) if (a.id.equals(id)) return a;
        return null;
    }

    /**
     * admirals: raised (treasury, name rules), renamed; flag hoisted in a fleet (its biggest ship) and a second fleet
     * attached; each skill level changes its effect by the step, and the fleet's speed and blockade strength with it;
     * a hunt operation engages a weaker enemy at its odds (and in his log), a cautious admiral keeps clear of a stronger
     * one; the battle teaches Gunnery and promotes it when over; a direct order releases a fleet; low coal sends a fleet
     * home; the Naval Academy (refused without one, only in a port town) takes him away and brings him back a level up;
     * his flagship sunk: he shifts his flag, or is captured; saved and loaded
     */
    private static List<Step> admiralSteps() {
        List<Step> st = new ArrayList<>();
        final int X = 880000, Z = 0;
        java.util.UUID[] ids = new java.util.UUID[8];   // blue, admiral, own fleet, attached fleet, red fleet, port town, second admiral, red nation
        boolean[] ok = {true};
        double[] saved = new double[3];
        java.util.function.BiConsumer<Boolean, String> check = (good, what) -> {
            log("admirals: " + (good ? "ok " : "WRONG ") + what);
            if (!good) ok[0] = false;
        };
        var GUN = dev.octocraft.war.navy.Admiral.Skill.GUNNERY;
        var SEA = dev.octocraft.war.navy.Admiral.Skill.SEAMANSHIP;
        var LOG = dev.octocraft.war.navy.Admiral.Skill.LOGISTICS;
        var BLK = dev.octocraft.war.navy.Admiral.Skill.BLOCKADE;
        var FR = dev.octocraft.war.navy.ShipClass.FRIGATE;
        var MW = dev.octocraft.war.navy.ShipClass.MAN_OF_WAR;
        var IC = dev.octocraft.war.navy.ShipClass.IRONCLAD;
        st.add(step(0, (mc, s) -> s.execute(() -> {
            var w = dev.octocraft.world.OctoWorldData.get(s).state;
            saved[0] = dev.octocraft.war.navy.NavalOps.BATTLE_OVER;
            saved[1] = dev.octocraft.war.Officer.SCHOOL_SECONDS_PER_LEVEL;
            dev.octocraft.war.navy.Fleets.TEST_COAST = X + 400;
            var blue = testNation(s, "Admiralty", "british", 0x3355BB);
            var red = testNation(s, "Seafoe", "russian", 0xBB3333);
            w.setRelation(blue.id, red.id, dev.octocraft.world.Relation.WAR);
            ids[0] = blue.id;
            ids[7] = red.id;
            blue.treasury = 100;
            String poor = dev.octocraft.war.navy.NavalOps.raise(s, w, blue, "");
            check.accept(poor != null && poor.contains("costs"), "no money: " + poor);
            blue.treasury = 5000;
            String bad = dev.octocraft.war.navy.NavalOps.raise(s, w, blue, "<<Nelson>>");
            check.accept(bad != null, "a bad name refused: " + bad);
            check.accept(dev.octocraft.war.navy.NavalOps.raise(s, w, blue, "") == null, "raised");
            var a = w.admirals.getLast();
            ids[1] = a.id;
            check.accept(Math.abs(blue.treasury - (5000 - dev.octocraft.war.navy.Admiral.COST)) < 1e-6 && !a.name.isBlank(),
                    "paid " + Math.round(dev.octocraft.war.navy.Admiral.COST) + ": " + a.title() + " (" + a.traitList() + ") " + a.skillLine());
            boolean right = true;
            for (var sk : dev.octocraft.war.navy.Admiral.Skill.values()) {
                int head = a.has(dev.octocraft.war.navy.Admiral.traitFor(sk)) ? 1 : 0;
                right &= a.level(sk) >= 1 + head && a.level(sk) <= 2 + head;
            }
            check.accept(right && a.rank().equals("Commodore"), "skills 1-2 (a trait's one up), rank " + a.rank());
            check.accept(dev.octocraft.war.navy.NavalOps.rename(w, blue, a.id.toString(), "Horatio Hardy") == null && a.name.equals("Horatio Hardy"), "renamed: " + a.name);
            // his flag, and a second fleet attached
            var own = navyFleet(s, blue.id, "Western Squadron", X - 100, Z, FR, MW, IC, FR);
            var att = navyFleet(s, blue.id, "Flying Squadron", X - 140, Z, FR, FR);
            ids[2] = own.id;
            ids[3] = att.id;
            check.accept(dev.octocraft.war.navy.NavalOps.assign(w, blue, a.id.toString(), own.id + "|") == null
                    && a.flagship != null && own.ship(a.flagship) != null && own.ship(a.flagship).cls == IC, "his flag in the biggest ship: " + (a.flagship == null ? "-" : own.ship(a.flagship).name));
            check.accept(dev.octocraft.war.navy.NavalOps.attach(w, blue, a.id.toString(), att.id.toString()) == null && a.fleets().size() == 2
                    && dev.octocraft.war.navy.NavalOps.commander(w, att.id) == a, "the Flying Squadron attached: " + a.fleets().size() + " fleets");
            // skills: each level changes the effect by the step
            a.traits.clear();
            java.util.Arrays.fill(a.level, 1);
            a.battles = 0;
            a.xp = 0;
            double step = dev.octocraft.war.navy.Admiral.PER_LEVEL;
            double f1 = a.fireMul(), s1 = a.speedMul(), b1 = a.burnMul(), k1 = a.blockadeMul(), d1 = a.damageTakenMul();
            double sp1 = dev.octocraft.war.navy.Fleets.speed(w, own), bs1 = dev.octocraft.war.navy.Fleets.blockadeStrength(w, own);
            a.level[GUN.ordinal()] = 3;
            a.level[SEA.ordinal()] = 2;
            a.level[LOG.ordinal()] = 4;
            a.level[BLK.ordinal()] = 3;
            check.accept(Math.abs(a.fireMul() - f1 - 2 * step) < 1e-9, String.format("Gunnery 3: gunnery x%.2f (level 1: x%.2f)", a.fireMul(), f1));
            check.accept(Math.abs(a.speedMul() - s1 * (1 + step)) < 1e-9 && Math.abs(dev.octocraft.war.navy.Fleets.speed(w, own) - sp1 * (1 + step)) < 1e-9
                    && a.damageTakenMul() < d1, String.format("Seamanship 2: speed x%.2f, the squadron %.3f -> %.3f, damage taken x%.2f", a.speedMul(), sp1,
                    dev.octocraft.war.navy.Fleets.speed(w, own), a.damageTakenMul()));
            check.accept(Math.abs(a.burnMul() - (1 - 3 * step)) < 1e-9 && b1 == 1, String.format("Logistics 4: coal burnt x%.2f", a.burnMul()));
            check.accept(Math.abs(a.blockadeMul() - k1 - 4 * step) < 1e-9 && dev.octocraft.war.navy.Fleets.blockadeStrength(w, own) > bs1,
                    String.format("Blockade 3: blockade x%.2f, the squadron counts %.0f (was %.0f)", a.blockadeMul(), dev.octocraft.war.navy.Fleets.blockadeStrength(w, own), bs1));
            java.util.Arrays.fill(a.level, 1);
            // a hunt: a weaker enemy squadron in the area is engaged at its odds
            var red1 = navyFleet(s, red.id, "Baltic Pickets", X - 300, Z, dev.octocraft.war.navy.ShipClass.CLIPPER);
            red1.mission = dev.octocraft.war.navy.Fleet.Mission.HOLD;
            ids[4] = red1.id;
            String err = dev.octocraft.war.navy.NavalOps.operation(s, w, blue, a.id.toString(), "HUNT|" + (X - 300) + "|" + Z);
            boolean engaging = a.log.stream().anyMatch(l -> l.contains("Engaging the Baltic Pickets at"));
            check.accept(err == null && a.plan == dev.octocraft.war.navy.Admiral.Plan.HUNT && engaging
                    && own.mission == dev.octocraft.war.navy.Fleet.Mission.STRIKE && att.mission == dev.octocraft.war.navy.Fleet.Mission.STRIKE,
                    "hunting: " + (a.log.isEmpty() ? "-" : a.log.getLast()) + " (" + own.mission + ", " + att.mission + ")");
            a.skillXp[GUN.ordinal()] = dev.octocraft.war.navy.Admiral.need(1) - 3;      // the battle will be enough for Gunnery 2
            dev.octocraft.war.navy.NavalOps.BATTLE_OVER = 3;
            // a cautious second admiral keeps clear of a far stronger squadron
            check.accept(dev.octocraft.war.navy.NavalOps.raise(s, w, blue, "Cuthbert Careful") == null, "a second admiral");
            var b = w.admirals.getLast();
            ids[6] = b.id;
            b.traits.clear();
            b.traits.add(dev.octocraft.war.navy.Admiral.Trait.CAUTIOUS);
            var weak = navyFleet(s, blue.id, "Coast Patrol", X - 100, Z + 3000, FR);
            var strong = navyFleet(s, red.id, "Grand Fleet", X - 350, Z + 3000, IC, IC, MW);
            strong.mission = dev.octocraft.war.navy.Fleet.Mission.HOLD;
            dev.octocraft.war.navy.NavalOps.assign(w, blue, b.id.toString(), weak.id + "|");
            dev.octocraft.war.navy.NavalOps.operation(s, w, blue, b.id.toString(), "HUNT|" + (X - 350) + "|" + (Z + 3000));
            check.accept(b.log.stream().anyMatch(l -> l.contains("too strong")) && weak.mission != dev.octocraft.war.navy.Fleet.Mission.STRIKE,
                    "cautious and outgunned: " + (b.log.isEmpty() ? "-" : b.log.getLast()));
            w.fleets.remove(strong);
            // a direct order takes a fleet out of his hands
            dev.octocraft.war.navy.NavalOps.directOrder(s, w, List.of(weak));
            check.accept(b.released.contains(weak.id) && b.log.getLast().contains("direct command"), "a direct order: " + b.log.getLast());
        })));
        st.add(step(300, (mc, s) -> s.execute(() -> {
            var w = dev.octocraft.world.OctoWorldData.get(s).state;
            var a = adm(s, ids[1]);
            var red1 = fleet(s, ids[4]);
            check.accept(a != null && (red1 == null || red1.ships.isEmpty() || a.fought >= 0 || a.battles > 0),
                    "fought the pickets: " + (red1 == null ? "sunk" : red1.ships.size() + " left") + ", battles " + (a == null ? -1 : a.battles));
            if (red1 != null) w.fleets.remove(red1);
        })));
        st.add(step(460, (mc, s) -> s.execute(() -> {
            var w = dev.octocraft.world.OctoWorldData.get(s).state;
            var a = adm(s, ids[1]);
            if (a == null) { check.accept(false, "the admiral is gone"); return; }
            boolean logged = a.log.stream().anyMatch(l -> l.contains("Promoted Gunnery to 2 after the battle off"));
            check.accept(a.fought < 0 && a.level(GUN) == 2 && a.battles >= 1, "the battle taught Gunnery: " + a.skillLine() + ", battles " + a.battles);
            check.accept(logged, "in his log: " + a.log.stream().filter(l -> l.contains("Promoted")).findFirst().orElse("-"));
            // a voyage teaches Seamanship and Logistics
            int sea = a.level(SEA);
            a.skillXp[SEA.ordinal()] = dev.octocraft.war.navy.Admiral.need(sea) - 1;
            double before = a.skillXp[LOG.ordinal()];
            var own = fleet(s, ids[2]);
            dev.octocraft.war.navy.NavalOps.sailed(s, w, a, dev.octocraft.war.navy.NavalOps.VOYAGE_BLOCKS * 1.5, s.overworld().getGameTime());
            check.accept(a.level(SEA) == sea + 1 && a.skillXp[LOG.ordinal()] > before, "a long voyage: Seamanship " + a.level(SEA) + ", Logistics xp "
                    + Math.round(a.skillXp[LOG.ordinal()]));
            // low coal: the fleet goes home
            var blue = w.nations.get(ids[0]);
            TownRecord t = testCity(s, new BlockPos(X + 600, 0, Z), "Portsdown", true, "port", "naval_academy");
            OctoWorld.get(s).setNation(s, t, blue.id);
            ids[5] = t.id();
            if (own != null) {
                own.home = t.id();
                for (var sh : own.ships) sh.coal = sh.cls.bunker() * 0.05;
                dev.octocraft.war.navy.NavalOps.operation(s, w, blue, a.id.toString(), "HUNT|" + (X - 300) + "|" + Z);
                check.accept(own.mission == dev.octocraft.war.navy.Fleet.Mission.RETURN && a.refitting.contains(own.id)
                        && a.log.stream().anyMatch(l -> l.contains("Returning to Portsdown") && l.contains("coal")),
                        "coal low: " + a.log.getLast());
            }
        })));
        st.add(step(520, (mc, s) -> s.execute(() -> {
            var w = dev.octocraft.world.OctoWorldData.get(s).state;
            var a = adm(s, ids[1]);
            var blue = w.nations.get(ids[0]);
            // the Naval Academy: only in a port town
            int n = dev.octocraft.war.navy.NavalOps.academies(s, blue.id).size();
            check.accept(n == 1, "the nation has a naval academy in a port town: " + n);
            TownRecord inland = testCity(s, new BlockPos(X + 600, 0, Z + 3000), "Inland Hall", false, "naval_academy");
            OctoWorld.get(s).setNation(s, inland, blue.id);
            check.accept(dev.octocraft.war.navy.NavalOps.academies(s, blue.id).size() == 1, "one in an inland town doesn't count");
            dev.octocraft.war.Officer.SCHOOL_SECONDS_PER_LEVEL = 3;
            a.level[BLK.ordinal()] = 2;
            double t0 = blue.treasury;
            String err = dev.octocraft.war.navy.NavalOps.school(s, w, blue, a.id.toString(), "BLOCKADE|" + ids[5]);
            check.accept(err == null && a.atSchool() && a.flagship == null && a.fleets().isEmpty() && a.studying == BLK,
                    "sent to the naval academy (his flag struck, his command given up): " + err);
            check.accept(Math.abs(t0 - blue.treasury - dev.octocraft.war.navy.Admiral.schoolCost(3)) < 1e-6, "paid " + Math.round(t0 - blue.treasury));
            check.accept(dev.octocraft.war.navy.NavalOps.assign(w, blue, a.id.toString(), ids[2] + "|") != null, "he can't hoist his flag while away");
            var b = adm(s, ids[6]);
            String full = dev.octocraft.war.navy.NavalOps.school(s, w, blue, b.id.toString(), "GUNNERY|" + ids[5]);
            check.accept(full != null, "one student a building: " + full);
            var back = dev.octocraft.world.WorldSnapshot.fromTag(w.toTag());
            var ba = back.admirals.stream().filter(x -> x.id.equals(a.id)).findFirst().orElse(null);
            check.accept(ba != null && java.util.Arrays.equals(ba.level, a.level) && ids[5].equals(ba.school) && ba.studying == BLK
                    && ba.log.size() == a.log.size() && ba.name.equals(a.name) && ba.battles == a.battles, "saved and loaded at school");
        })));
        st.add(step(800, (mc, s) -> s.execute(() -> {
            var w = dev.octocraft.world.OctoWorldData.get(s).state;
            var a = adm(s, ids[1]);
            check.accept(!a.atSchool() && a.level(BLK) == 3 && a.log.getLast().contains("Blockade 3"), "back from the academy: " + a.skillLine() + " (" + a.log.getLast() + ")");
            var blue = w.nations.get(ids[0]);
            // his flag again; the flagship sinks: he shifts his flag
            var own = fleet(s, ids[2]);
            dev.octocraft.war.navy.NavalOps.assign(w, blue, a.id.toString(), own.id + "|");
            var flag = own.ship(a.flagship);
            dev.octocraft.war.navy.Admiral.ROLL = () -> 0.9;
            own.ships.remove(flag);
            dev.octocraft.war.navy.NavalOps.flagshipLost(s, w, own, flag, s.overworld().getGameTime());
            check.accept(w.admirals.contains(a) && a.flagship != null && own.ship(a.flagship) != null && "escaped".equals(dev.octocraft.war.navy.NavalOps.LAST_FATE),
                    "flagship sunk, escaped: " + a.log.getLast());
            // saved with his flag and command
            var back = dev.octocraft.world.WorldSnapshot.fromTag(w.toTag());
            var ba = back.admirals.stream().filter(x -> x.id.equals(a.id)).findFirst().orElse(null);
            check.accept(ba != null && a.flagship.equals(ba.flagship) && ba.fleets().equals(a.fleets()) && ba.plan == a.plan,
                    "saved and loaded: flag, " + (ba == null ? 0 : ba.fleets().size()) + " fleet(s), " + (ba == null ? "-" : ba.plan));
            // and again: captured
            var next = own.ship(a.flagship);
            dev.octocraft.war.navy.Admiral.ROLL = () -> 0.1;
            own.ships.remove(next);
            dev.octocraft.war.navy.NavalOps.flagshipLost(s, w, own, next, s.overworld().getGameTime());
            check.accept(!w.admirals.contains(a) && "captured".equals(dev.octocraft.war.navy.NavalOps.LAST_FATE), "flagship sunk again: captured");
            dev.octocraft.war.navy.Admiral.ROLL = Math::random;
            dev.octocraft.war.navy.NavalOps.BATTLE_OVER = (int) saved[0];
            dev.octocraft.war.Officer.SCHOOL_SECONDS_PER_LEVEL = (int) saved[1];
            dev.octocraft.war.navy.Fleets.TEST_COAST = Double.NaN;
            w.fleets.removeIf(f -> f.nation.equals(ids[0]) || f.nation.equals(ids[7]));
            w.admirals.removeIf(x -> x.nation.equals(ids[0]));
            pass("admirals", ok[0], "raised, named, flag and command, skills change the numbers, hunt at odds, cautious stands off, direct order,"
                    + " coal low, a battle teaches, a voyage teaches, Naval Academy (port towns only, away, +1), fate, saved");
        })));
        st.add(step(810, (mc, s) -> {}));
        return st;
    }

    // ---------------------------------------------------------------- culture buildings and national landmarks

    /**
     * culture buildings: every culture's building and landmark loaded; a culture building offered and allowed for its
     * culture and refused for another; a landmark refused outside the capital, below city tier and a second time;
     * completing one makes it the nation's, is announced and gives its bonus (order cover, law cost, a law modifier);
     * lost with its town and back when retaken; kept by a save (and an old save loads); gone when pulled down
     */
    /** seasons: the calendar, the climate zones, snow by zone, the monsoon, regional weather, the saved override */
    private static List<Step> seasonsSteps() {
        List<Step> st = new ArrayList<>();
        boolean[] ok = {true};
        BiConsumer<Boolean, String> check = (good, what) -> {
            log("seasons: " + (good ? "ok " : "WRONG ") + what);
            if (!good) ok[0] = false;
        };
        st.add(step(0, (mc, s) -> s.execute(() -> {
            try {
                seasonsChecks(s, check);
            } catch (Throwable t) {
                check.accept(false, "threw " + t);
                Octocraft.LOGGER.error("DEVTEST seasons", t);
            }
            log("seasons: " + (ok[0] ? "PASS" : "FAIL"));
        })));
        return st;
    }

    private static void seasonsChecks(MinecraftServer s, BiConsumer<Boolean, String> check) {
        // ---- the calendar: 24-day year from 1 March 1836 ----
        final int Y = 24;
        final long DAY = 24000;
        var d0 = dev.octocraft.world.season.Calendar.of(0, Y);
        check.accept(d0.year() == 1836 && d0.month() == 2 && d0.day() == 1 && d0.season() == dev.octocraft.world.season.Calendar.Season.SPRING,
                "day 0 is 1 March 1836, spring (" + d0.text() + ")");
        var d1 = dev.octocraft.world.season.Calendar.of(DAY, Y);
        check.accept(d1.month() == 2 && d1.day() == 16, "day 1 is 16 March (two days a month): " + d1.text());
        var d6 = dev.octocraft.world.season.Calendar.of(6 * DAY, Y);
        check.accept(d6.month() == 5 && d6.day() == 1 && d6.season() == dev.octocraft.world.season.Calendar.Season.SUMMER,
                "day 6 is 1 June, summer (six days a season): " + d6.text());
        var d20 = dev.octocraft.world.season.Calendar.of(20 * DAY, Y);
        check.accept(d20.year() == 1837 && d20.month() == 0 && d20.day() == 1 && d20.season() == dev.octocraft.world.season.Calendar.Season.WINTER,
                "day 20 is 1 January 1837, winter: " + d20.text());
        var d24 = dev.octocraft.world.season.Calendar.of(24 * DAY, Y);
        check.accept(d24.year() == 1837 && d24.month() == 2 && d24.day() == 1, "day 24 is 1 March 1837 (a 24-day year): " + d24.text());
        var dHalf = dev.octocraft.world.season.Calendar.of(13 * DAY, Y);
        check.accept(dHalf.month() == 8 && dHalf.day() == 16 && d6.seasonAt(-33.9) == dev.octocraft.world.season.Calendar.Season.WINTER,
                "day 13 is 16 September; June is winter in Sydney: " + dHalf.text());
        check.accept(dev.octocraft.world.season.Calendar.of(10 * 24 * DAY, Y).year() == 1846, "ten years on it is 1846");

        // ---- climate zones of known places ----
        record Place(String name, double lon, double lat, int y, dev.octocraft.world.season.Climate.Zone zone) {}
        Place london = new Place("London", -0.13, 51.5, 70, dev.octocraft.world.season.Climate.Zone.OCEANIC);
        Place moscow = new Place("Moscow", 37.6, 55.75, 70, dev.octocraft.world.season.Climate.Zone.CONTINENTAL);
        Place cairo = new Place("Cairo", 31.24, 30.04, 66, dev.octocraft.world.season.Climate.Zone.ARID);
        Place lagos = new Place("Lagos", 3.38, 6.45, 64, dev.octocraft.world.season.Climate.Zone.RAINFOREST);
        Place accra = new Place("Accra", -0.19, 5.6, 64, dev.octocraft.world.season.Climate.Zone.RAINFOREST);
        Place mumbai = new Place("Mumbai", 72.88, 19.08, 64, dev.octocraft.world.season.Climate.Zone.MONSOON);
        Place sydney = new Place("Sydney", 151.21, -33.87, 66, dev.octocraft.world.season.Climate.Zone.OCEANIC);
        Place alps = new Place("Mont Blanc massif", 6.86, 45.83, dev.octocraft.world.season.Climate.SEA_LEVEL + 120,
                dev.octocraft.world.season.Climate.Zone.HIGHLAND);
        Place rome = new Place("Rome", 12.5, 41.9, 70, dev.octocraft.world.season.Climate.Zone.MEDITERRANEAN);
        Place sahel = new Place("Kano", 8.5, 12.0, 70, dev.octocraft.world.season.Climate.Zone.SAVANNA);
        for (Place p : List.of(london, moscow, cairo, lagos, accra, mumbai, sydney, alps, rome, sahel)) {
            var z = dev.octocraft.world.season.Climate.zone(p.lon(), p.lat(), p.y());
            check.accept(z == p.zone(), p.name() + " is " + p.zone().title + " (got " + z.title + ")");
        }
        check.accept(dev.octocraft.world.season.Climate.zone(6.86, 45.83, 66) != dev.octocraft.world.season.Climate.Zone.HIGHLAND,
                "the Alpine valley floor is not highland");

        // ---- snow: London's and Moscow's winters, never Cairo, Lagos or Mumbai ----
        java.util.function.BiFunction<Place, int[], Boolean> anySnow = (p, months) -> {
            int x = (int) dev.octocraft.world.MapScale.x(p.lon()), z = (int) dev.octocraft.world.MapScale.z(p.lat());
            for (int year = 0; year < 10; year++)
                for (int m : months)
                    for (int step = 0; step < 16; step++) {
                        // calendar month m of year 'year': months since March 1836 = year * 12 + (m - 2 mod 12)
                        double monthsIn = year * 12 + Math.floorMod(m - 2, 12) + step / 16.0;
                        long t = (long) (monthsIn * dev.octocraft.world.season.Calendar.yearDays() / 12.0 * DAY);
                        if (dev.octocraft.world.season.Seasons.coldAt(x, p.y(), z, t)) return true;
                    }
            return false;
        };
        int[] all = {0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11};
        int[] northWinter = {11, 0, 1};
        check.accept(anySnow.apply(london, northWinter), "London can snow in a winter cold spell");
        check.accept(anySnow.apply(moscow, northWinter), "Moscow snows in winter");
        check.accept(!anySnow.apply(moscow, new int[] {6, 7}), "Moscow doesn't snow in July and August");
        check.accept(!anySnow.apply(cairo, all), "Cairo never snows");
        check.accept(!anySnow.apply(lagos, all), "Lagos never snows");
        check.accept(!anySnow.apply(mumbai, all), "Mumbai never snows");
        check.accept(!anySnow.apply(new Place("Delhi", 77.2, 28.6, 70, null), all), "Delhi never snows");
        check.accept(anySnow.apply(alps, northWinter), "the high Alps snow in winter");
        check.accept(!anySnow.apply(sydney, northWinter), "Sydney has no snow in the northern winter (its summer)");
        double sydJan = dev.octocraft.world.season.Climate.seasonalMean(dev.octocraft.world.season.Climate.Zone.OCEANIC, -33.87, 0.05);
        double sydJul = dev.octocraft.world.season.Climate.seasonalMean(dev.octocraft.world.season.Climate.Zone.OCEANIC, -33.87, 0.55);
        check.accept(sydJan > sydJul + 8, String.format("Sydney: January (%.1f°C) is summer, July (%.1f°C) winter", sydJan, sydJul));

        // ---- the monsoon: India wet in July, dry in January ----
        java.util.function.BiFunction<Integer, double[], Double> rainShare = (month, box) -> {
            int wet = 0, n = 0;
            for (int i = 0; i < 400; i++) {
                double lon = box[0] + (box[1] - box[0]) * ((i * 37) % 100) / 100.0, lat = box[2] + (box[3] - box[2]) * ((i * 61) % 100) / 100.0;
                double monthsIn = Math.floorMod(month - 2, 12) + (i % 20) / 20.0;
                long t = (long) ((monthsIn + (i / 20) * 12) * dev.octocraft.world.season.Calendar.yearDays() / 12.0 * DAY);      // 20 years
                var w = dev.octocraft.world.season.Weather.at(dev.octocraft.world.MapScale.x(lon), dev.octocraft.world.MapScale.z(lat), lon, lat, t);
                if (w.raining()) wet++;
                n++;
            }
            return wet / (double) n;
        };
        double[] india = {74, 86, 12, 26};
        double july = rainShare.apply(6, india), jan = rainShare.apply(0, india);
        check.accept(july > 0.5, String.format("monsoon: it rains over %.0f%% of India in July", july * 100));
        check.accept(jan < 0.05, String.format("dry season: it rains over %.0f%% of India in January", jan * 100));
        double sahara = rainShare.apply(6, new double[] {0, 25, 20, 28});
        check.accept(sahara < 0.05, String.format("the Sahara: rain over %.0f%% in July", sahara * 100));
        double englandWinter = rainShare.apply(0, new double[] {-4, 1, 50.5, 54});
        check.accept(englandWinter > 0.2 && englandWinter < 0.65, String.format("England in January: rain over %.0f%%", englandWinter * 100));

        // ---- regional: two far places differ at the same time ----
        int differ = 0;
        for (int i = 0; i < 48; i++) {
            long t = i * 3000L + 5 * DAY;
            boolean a = dev.octocraft.world.season.Weather.at(dev.octocraft.world.MapScale.x(london.lon()), dev.octocraft.world.MapScale.z(london.lat()),
                    london.lon(), london.lat(), t).raining();
            boolean b = dev.octocraft.world.season.Weather.at(dev.octocraft.world.MapScale.x(moscow.lon()), dev.octocraft.world.MapScale.z(moscow.lat()),
                    moscow.lon(), moscow.lat(), t).raining();
            if (a != b) differ++;
        }
        check.accept(differ > 0, "London and Moscow have different weather at the same time (" + differ + " of 48 moments)");
        int changes = 0;
        boolean last = false;
        for (int i = 0; i < 96; i++) {
            boolean r = dev.octocraft.world.season.Weather.at(dev.octocraft.world.MapScale.x(london.lon()), dev.octocraft.world.MapScale.z(london.lat()),
                    london.lon(), london.lat(), i * 2000L).raining();
            if (i > 0 && r != last) changes++;
            last = r;
        }
        check.accept(changes >= 2, "London's weather comes and goes (" + changes + " changes in 8 days)");

        // ---- the /weather override: active, runs out, saved and loaded ----
        long now = s.overworld().getGameTime();
        var oldMode = dev.octocraft.world.season.Seasons.overrideMode();
        long oldUntil = dev.octocraft.world.season.Seasons.overrideUntil();
        dev.octocraft.world.season.Seasons.setOverride(dev.octocraft.world.season.Seasons.Mode.CLEAR, now + 1000);
        int cx = (int) dev.octocraft.world.MapScale.x(mumbai.lon()), cz = (int) dev.octocraft.world.MapScale.z(mumbai.lat());
        check.accept(Boolean.FALSE.equals(dev.octocraft.world.season.Seasons.rainingAt(s.overworld(), cx, cz)) || !dev.octocraft.world.season.Seasons.enabled(),
                "/weather clear: no rain anywhere while it lasts");
        check.accept(dev.octocraft.world.season.Seasons.activeOverride(now + 1001) == dev.octocraft.world.season.Seasons.Mode.NONE,
                "the override runs out");
        dev.octocraft.world.season.Seasons.setOverride(oldMode, oldUntil);
        var data = new dev.octocraft.world.season.Seasons.Data();
        data.mode = dev.octocraft.world.season.Seasons.Mode.THUNDER;
        data.until = 123456789L;
        var tag = data.save(new net.minecraft.nbt.CompoundTag(), s.registryAccess());
        var back = dev.octocraft.world.season.Seasons.Data.load(tag, s.registryAccess());
        check.accept(back.mode == dev.octocraft.world.season.Seasons.Mode.THUNDER && back.until == 123456789L, "the override is saved and loaded");
        var empty = dev.octocraft.world.season.Seasons.Data.load(new net.minecraft.nbt.CompoundTag(), s.registryAccess());
        check.accept(empty.mode == dev.octocraft.world.season.Seasons.Mode.NONE, "an old save without seasons data has no override");

        // ---- the tint: autumn gold in England, straw in a Mediterranean summer, none in the desert ----
        int green = 0x59AE30;
        check.accept(dev.octocraft.client.SeasonTint.tint(green, -1, 52, 9, true) != green, "English woods turn in October");
        check.accept(dev.octocraft.client.SeasonTint.tint(green, 12.5, 41.9, 7, false) != green, "Roman grass browns in August");
        check.accept(dev.octocraft.client.SeasonTint.tint(green, 12.5, 41.9, 7, false)
                == dev.octocraft.client.SeasonTint.tint(green, 12.5, 41.9, 7, false), "the tint is stable");
        check.accept(dev.octocraft.client.SeasonTint.tint(green, 20, 24, 3, false) == green, "no tint in the Sahara");
    }

    private static List<Step> cultureSteps() {
        List<Step> st = new ArrayList<>();
        boolean[] ok = {true};
        java.util.UUID[] ids = new java.util.UUID[3];                 // nation, town, the other nation
        int[] bid = {-1};
        BiConsumer<Boolean, String> check = (good, what) -> {
            log("culture: " + (good ? "ok " : "WRONG ") + what);
            if (!good) ok[0] = false;
        };
        String[][] buildings = {{"british", "textile_mill"}, {"french", "ecole_polytechnique"}, {"german", "krupp_steelworks"},
                {"dutch", "trading_house"}, {"italian", "opera_house"}, {"japanese", "silk_mill"}, {"russian", "cossack_stanitsa"},
                {"swedish", "bruk_ironworks"}, {"ottoman", "hamam"}, {"south_american", "estancia"}, {"chinese", "jiangnan_arsenal"},
                {"indian", "bazaar"}, {"american", "grain_elevator"}, {"austrian", "kaffeehaus"}, {"spanish", "tobacco_factory"}};
        String[][] landmarks = {{"american", "white_house"}, {"british", "palace_of_westminster"}, {"french", "arc_de_triomphe"},
                {"german", "brandenburg_gate"}, {"dutch", "royal_palace_amsterdam"}, {"italian", "galleria_vittorio_emanuele"},
                {"japanese", "imperial_palace"}, {"russian", "winter_palace"}, {"swedish", "stockholm_palace"},
                {"ottoman", "dolmabahce_palace"}, {"south_american", "casa_rosada"}, {"chinese", "temple_of_heaven"},
                {"indian", "taj_mahal"}, {"austrian", "schonbrunn_palace"}, {"spanish", "royal_palace_madrid"}};
        int orderIdx = 0;
        for (int i = 0; i < dev.octocraft.town.TownStats.NEEDS.size(); i++)
            if (dev.octocraft.town.TownStats.NEEDS.get(i).key().equals("order")) orderIdx = i;
        final int order = orderIdx;
        st.add(step(0, (mc, s) -> s.execute(() -> {
            var w = dev.octocraft.world.OctoWorldData.get(s).state;
            // ---- the data: one building and one landmark per culture ----
            for (String[] b : buildings) {
                var e = BuildingTypes.get(Octocraft.id(b[1]));
                check.accept(e.isPresent() && e.get().type().cultures().equals(List.of(b[0])) && !e.get().type().landmark()
                        && e.get().hasStyle(b[0]), b[0] + " building " + b[1] + " loaded, " + b[0] + " only, with a " + b[0] + " structure");
            }
            for (String[] b : landmarks) {
                var e = BuildingTypes.get(Octocraft.id(b[1]));
                var def = dev.octocraft.world.Landmarks.def(Octocraft.id(b[1]).toString());
                check.accept(e.isPresent() && e.get().type().landmark() && e.get().type().cultures().equals(List.of(b[0]))
                        && e.get().type().minTier() == dev.octocraft.world.SettlementTier.CITY && def != null && def.culture().equals(b[0]),
                        b[0] + " landmark " + b[1] + " loaded, in the bonus table");
            }
            var healthTypes = dev.octocraft.town.TownStats.NEEDS.stream().filter(n -> n.key().equals("health")).findFirst().orElseThrow().types();
            var hamam = BuildingTypes.get(Octocraft.id("hamam"));
            check.accept(hamam.isPresent() && hamam.get().type().serves("hamam", healthTypes), "the hamam counts as a clinic for healthcare");
            var pub = BuildingTypes.get(Octocraft.id("pub"));
            check.accept(pub.isPresent() && pub.get().type().cultures().isEmpty() && pub.get().type().allowedFor("japanese"), "an ordinary pub is for everyone");

            // ---- a British capital city ----
            var n = testNation(s, "Culturia", "british", 0x7A5C9E);
            TownRecord t = testCity(s, new BlockPos(680000, 0, 1200), "Cultureton", false);
            giveTown(s, "Cultureton", n.id);
            t = townNamed(s, "Cultureton");
            n.capital = t.id();
            ids[0] = n.id;
            ids[1] = t.id();
            TownState ts = TownData.get(s).state(t.id());
            var types = BuildingTypes.server();
            var textile = BuildingTypes.get(Octocraft.id("textile_mill")).orElseThrow();
            var ecole = BuildingTypes.get(Octocraft.id("ecole_polytechnique")).orElseThrow();
            String culture = dev.octocraft.town.Placement.culture(t, ts, w);
            check.accept("british".equals(culture), "the town builds as its nation's culture: " + culture);
            check.accept(textile.type().allowedFor(culture) && !ecole.type().allowedFor(culture),
                    "build menu: the Textile Mill offered to a British town, the Ecole Polytechnique not");
            check.accept(TownService.buildRules(s, t, ts, textile) == null, "the server allows the Textile Mill in a British town");
            String no = TownService.buildRules(s, t, ts, ecole);
            check.accept(no != null && no.contains("French"), "the server refuses the Ecole Polytechnique in a British town: " + no);
            ServerPlayer p = player(s);
            if (TownService.canManage(p, t)) {
                var err = TownService.placeBuilding(p, t.id(), Octocraft.id("ecole_polytechnique"), 0, t.centre(), net.minecraft.world.level.block.Rotation.NONE);
                check.accept(err != null && err.getString().contains("French"), "placing it is refused with the reason: " + (err == null ? "placed!" : err.getString()));
            } else log("culture: (the player can't manage the test town: the placement call is skipped)");
            n.culture = "french";
            check.accept(TownService.buildRules(s, t, ts, ecole) == null && TownService.buildRules(s, t, ts, textile) != null,
                    "the same town under a French nation: the Ecole allowed, the Textile Mill refused");
            n.culture = "british";

            // ---- landmark rules ----
            var westminster = BuildingTypes.get(Octocraft.id("palace_of_westminster")).orElseThrow();
            var arc = BuildingTypes.get(Octocraft.id("arc_de_triomphe")).orElseThrow();
            n.capital = java.util.UUID.randomUUID();
            String r1 = TownService.buildRules(s, t, ts, westminster);
            check.accept(r1 != null && r1.contains("capital"), "a landmark refused outside the capital: " + r1);
            n.capital = t.id();
            TownRecord small = new TownRecord(t.id(), t.name(), t.nation(), t.centre(), t.dimension(), dev.octocraft.world.SettlementTier.TOWN);
            String r2 = dev.octocraft.town.Placement.nationRules(small, ts, types, westminster, w);
            check.accept(r2 != null && r2.contains("city"), "a landmark refused in a capital below city tier: " + r2);
            String r2b = dev.octocraft.town.Placement.check(small, ts, types, westminster, 0, t.centre(), net.minecraft.world.level.block.Rotation.NONE,
                    dev.octocraft.town.Placement.TOWN_ONLY, w);
            check.accept(r2b != null, "the placement check refuses it below city tier too: " + r2b);
            String r3 = TownService.buildRules(s, t, ts, arc);
            check.accept(r3 != null && r3.contains("French"), "another culture's landmark refused: " + r3);
            check.accept(TownService.buildRules(s, t, ts, westminster) == null, "the Palace of Westminster allowed in the British capital city");

            // ---- before: the town's order cover and the law modifiers ----
            TownService.lawsOf(s, t, ts);
            TownService.recompute(ts);
            int orderBefore = ts.stats.needCover[order];
            double trainBefore = dev.octocraft.world.law.LawService.modifier(w, n, dev.octocraft.world.law.Mod.TRAINING_SPEED);
            dev.octocraft.world.law.LawLevel law = null;
            for (var c : dev.octocraft.world.law.Laws.NATIONAL)
                for (var l : c.levels) if (law == null && l.cost >= 50) law = l;
            int lawBefore = law == null ? 0 : dev.octocraft.world.law.LawService.cost(n, law);

            // ---- build it: placed, then finished at once ----
            dev.octocraft.world.Landmarks.lastAnnouncement = null;
            int placed = TownService.canManage(p, t) ? placeAnywhere(s, t, "palace_of_westminster") : -1;
            PlacedBuilding b = placed < 0 ? null : ts.building(placed).orElse(null);
            if (b == null) {                                       // no room found (or not the player's): a site by hand
                int x = t.centre().getX() + 70, z = t.centre().getZ() + 70;
                s.overworld().getChunkAt(new BlockPos(x, 0, z));
                var tpl = westminster.template(ts.style, 0);
                BlockPos origin = tpl.originCentredOn(new BlockPos(x, dev.octocraft.town.Ground.groundY(s.overworld(), x, z), z),
                        net.minecraft.world.level.block.Rotation.NONE);
                b = new PlacedBuilding(ts.nextBuildingId++, westminster.id(), origin, net.minecraft.world.level.block.Rotation.NONE, ts.style, 0);
                ts.buildings.add(b);
                log("culture: landmark site laid by hand at " + origin);
            }
            bid[0] = b.id;
            check.accept(TownService.buildRules(s, t, ts, westminster) != null, "a second landmark refused while the first is being built");
            TownService.finishSite(s.overworld(), b, westminster);
            var lm = n.landmarks.get(westminster.id().toString());
            check.accept(lm != null && lm.active && lm.town.equals(t.id()) && lm.building == b.id, "completed: the nation's landmark " + n.landmarks.keySet());
            var ann = dev.octocraft.world.Landmarks.lastAnnouncement;
            boolean announced = ann != null && ann.getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents tc
                    && tc.getKey().equals("msg.octocraft.landmark.completed") && java.util.Arrays.asList(tc.getArgs()).contains(n.name)
                    && java.util.Arrays.asList(tc.getArgs()).contains(westminster.type().name());
            check.accept(announced, "broadcast: " + (ann == null ? "nothing" : ann.getString()));
            String again = TownService.buildRules(s, t, ts, westminster);
            check.accept(again != null && again.contains("already"), "a second landmark refused once one stands: " + again);

            // ---- its bonus, in numbers ----
            TownService.lawsOf(s, t, ts);
            TownService.recompute(ts);
            int orderAfter = ts.stats.needCover[order];
            check.accept(Math.abs(ts.needBonus[order] - 0.25) < 1e-9 && orderAfter - orderBefore >= Math.min(24, 100 - orderBefore),
                    "order in every town: cover " + orderBefore + "% -> " + orderAfter + "% (+" + Math.round(ts.needBonus[order] * 100) + "%)");
            if (law != null) {
                int lawAfter = dev.octocraft.world.law.LawService.cost(n, law);
                check.accept(lawAfter == Math.round(law.cost * 0.8) && lawAfter < lawBefore,
                        "laws cost less political power: " + law.id + " " + lawBefore + " -> " + lawAfter + " PP");
            } else check.accept(false, "no law with a cost to test");
            // a law-modifier landmark (Brandenburg Gate) on the same nation for a moment: training speed
            String gate = Octocraft.id("brandenburg_gate").toString();
            n.landmarks.put(gate, new dev.octocraft.world.Nation.Landmark(t.id(), b.id, t.name(), 0));
            double trainAfter = dev.octocraft.world.law.LawService.modifier(w, n, dev.octocraft.world.law.Mod.TRAINING_SPEED);
            n.landmarks.remove(gate);
            check.accept(Math.abs(trainAfter - trainBefore - 0.25) < 1e-9,
                    "Brandenburg Gate: training speed " + String.format("%+.2f -> %+.2f", trainBefore, trainAfter));
            dev.octocraft.world.OctoWorldData.get(s).setDirty();
            dev.octocraft.network.OctoNetwork.syncAll(s);
        })));
        st.add(step(60, (mc, s) -> s.execute(() -> {
            var w = dev.octocraft.world.OctoWorldData.get(s).state;
            var n = w.nations.get(ids[0]);
            TownRecord t = OctoWorld.get(s).town(ids[1]).orElse(null);
            if (n == null || t == null) {
                check.accept(false, "the test nation or town is gone");
                pass("culture", false, "culture buildings and landmarks");
                return;
            }
            String key = Octocraft.id("palace_of_westminster").toString();
            check.accept(n.landmarks.containsKey(key) && n.landmarks.get(key).active, "the landmark still stands a few seconds on (validated every second)");
            var mine = ClientState.snapshot.nations.get(n.id);
            check.accept(mine != null && mine.landmarks.containsKey(key), "synced to the client: " + (mine == null ? "no nation" : mine.landmarks.keySet()));
            // the save: kept; an old save without landmarks loads with none
            var back = dev.octocraft.world.WorldSnapshot.fromTag(w.toTag());
            var bl = back.nations.get(n.id) == null ? null : back.nations.get(n.id).landmarks.get(key);
            check.accept(bl != null && bl.active && bl.town.equals(t.id()) && bl.building == bid[0] && bl.townName.equals(t.name()),
                    "save and load keep the landmark");
            var tag = w.toTag();
            for (var x : tag.getList("nations", net.minecraft.nbt.Tag.TAG_COMPOUND)) ((net.minecraft.nbt.CompoundTag) x).remove("landmarks");
            var old = dev.octocraft.world.WorldSnapshot.fromTag(tag);
            check.accept(old.nations.get(n.id) != null && old.nations.get(n.id).landmarks.isEmpty(), "an older save loads with no landmarks");
            // the town lost: the bonus stops; retaken: it is back
            var other = testNation(s, "Otherland", "french", 0x4E8A5A);
            ids[2] = other.id;
            giveTown(s, "Cultureton", other.id);
            dev.octocraft.world.Landmarks.validate(s);
            check.accept(n.landmarks.containsKey(key) && !n.landmarks.get(key).active
                    && dev.octocraft.world.Landmarks.value(n, dev.octocraft.world.Landmarks.ORDER) == 0, "its town lost: the landmark gives nothing");
            check.accept(TownService.buildRules(s, t, TownData.get(s).state(t.id()), BuildingTypes.get(Octocraft.id("arc_de_triomphe")).orElseThrow()) != null,
                    "the captor can't raise a second landmark in that town (" + other.name + " has no capital there)");
            giveTown(s, "Cultureton", n.id);
            dev.octocraft.world.Landmarks.validate(s);
            check.accept(n.landmarks.containsKey(key) && n.landmarks.get(key).active
                    && Math.abs(dev.octocraft.world.Landmarks.value(n, dev.octocraft.world.Landmarks.ORDER) - 0.25) < 1e-9, "retaken: the bonus is back");
            // pulled down: gone, and the nation may raise one again
            TownState ts = TownData.get(s).state(t.id());
            ts.buildings.removeIf(b -> b.id == bid[0]);
            dev.octocraft.world.Landmarks.validate(s);
            check.accept(n.landmarks.isEmpty(), "pulled down: the landmark is gone");
            n.capital = t.id();                                         // (in case losing the town moved the capital)
            check.accept(TownService.buildRules(s, t, ts, BuildingTypes.get(Octocraft.id("palace_of_westminster")).orElseThrow()) == null,
                    "and the nation may raise one again");
            dev.octocraft.world.OctoWorldData.get(s).setDirty();
            dev.octocraft.network.OctoNetwork.syncAll(s);
            pass("culture", ok[0], "culture buildings for their cultures only; landmarks in the capital city, one per nation, with their bonus");
        })));
        return st;
    }

    /** sounds the client started (the kit test's audio check), by name */
    private static final java.util.Map<String, Integer> HEARD = new java.util.concurrent.ConcurrentHashMap<>();
    private static dev.octocraft.vehicle.VehicleEntity kitV;
    private static Vec3 kitFrom;

    /** every culture's field gun: spawned, ridden, swung, fired, sounds heard, one screenshot each; then the
     * equipment taken out of a supply depot and put back */
    private static List<Step> kitSteps() {
        List<Step> st = new ArrayList<>();
        String[] kinds = {"fgun"};
        String[] cults = java.util.Arrays.stream(dev.octocraft.world.Culture.values()).map(dev.octocraft.world.Culture::id).toArray(String[]::new);
        List<String> models = new ArrayList<>();
        for (String k : kinds) for (String c : cults) models.add(k + "_" + c);
        st.add(step(0, (mc, s) -> s.execute(() -> {
            command(s, "gamemode creative");
            command(s, "time set noon");
            command(s, "gamerule doDaylightCycle false");
            command(s, "kill @e[type=octocraft:vehicle]");
            groundY = player(s).getY();
            mc.execute(() -> mc.options.setCameraType(net.minecraft.client.CameraType.THIRD_PERSON_BACK));
        })));
        final int per = 60;
        for (int i = 0; i < models.size(); i++) {
            String m = models.get(i);
            double x = 3000.5 + 30 * i;
            int t0 = 10 + i * per;
            st.add(step(t0, (mc, s) -> { HEARD.clear(); s.execute(() -> player(s).teleportTo(s.overworld(), x, groundY, -6, 0, 0)); }));
            st.add(step(t0 + 3, (mc, s) -> s.execute(() -> {                 // (the chunk loaded first)
                ServerPlayer p = player(s);
                if (!dev.octocraft.vehicle.Convoys.testUnit(p, m)) { log("kit " + m + ": NO MODEL"); kitV = null; return; }
                kitV = newest(p.serverLevel(), m);
                if (kitV == null) { log("kit " + m + ": not spawned"); return; }
                kitV.moveTo(x, groundY, 0.5, 0, 0);
                var sz = kitV.size();
                var tank = dev.octocraft.vehicle.Supply.tank(m);
                log(String.format("kit %s: type %s kind %s emplaced=%s turreted=%s weapon %s gun %s health %.0f coal %s"
                                + " size %.2fx%.2fx%.2f seats %d load %s ammo %s plates %s", m, dev.octocraft.vehicle.VehicleSizes.type(m),
                        dev.octocraft.vehicle.VehicleSizes.kind(m), dev.octocraft.vehicle.VehicleSizes.emplaced(m),
                        dev.octocraft.vehicle.VehicleSizes.turreted(m), dev.octocraft.vehicle.Gunnery.weapon(m),
                        dev.octocraft.vehicle.Gunnery.weapon(m) == null ? "-" : dev.octocraft.vehicle.Armour.gun(m).name(),
                        dev.octocraft.vehicle.VehicleSizes.health(m), tank == null ? "none" : String.valueOf((int) tank.cans()),
                        sz.length(), sz.width(), sz.height(), sz.seats().length, dev.octocraft.vehicle.Gunnery.issue(m),
                        java.util.Arrays.toString(kitV.ammo()), java.util.Arrays.toString(dev.octocraft.vehicle.Armour.plates(m))));
                p.startRiding(kitV, true);
            })));
            st.add(step(t0 + 5, (mc, s) -> s.execute(() -> { if (kitV != null) kitFrom = kitV.position(); })));
            st.add(step(t0 + 4, (mc, s) -> {
                var md = dev.octocraft.client.rail.TrainModels.get(m);
                if (md == null) { log("kit " + m + ": CLIENT MODEL MISSING"); return; }
                int quads = 0;
                java.util.Map<String, Integer> groups = new java.util.TreeMap<>();
                for (var part : md.parts()) {
                    quads += part.verts().length / 20;
                    String g = part.anim() == null ? "static" : switch ((int) part.anim()[0]) {
                        case 1 -> "wheel"; case 4 -> "track"; case 5 -> "turret"; case 6 -> "gun"; default -> "anim" + (int) part.anim()[0];
                    };
                    groups.merge(g, part.verts().length / 20, Integer::sum);
                }
                log("kit " + m + ": client model " + quads + " quads, engine " + md.engine() + ", groups " + groups);
            }));
            st.add(step(t0 + 7, (mc, s) -> mc.options.keyUp.setDown(true)));
            st.add(step(t0 + 26, (mc, s) -> shot(mc, "oc_kit_" + m)));
            st.add(step(t0 + 28, (mc, s) -> mc.options.keyUp.setDown(false)));
            st.add(step(t0 + 30, (mc, s) -> s.execute(() -> {
                if (kitV == null) return;
                log(String.format("kit %s: drove %.2f m in 1 s of W (speed %.3f)", m, kitV.position().distanceTo(kitFrom), kitV.speed));
                if (dev.octocraft.vehicle.VehicleSizes.turreted(m))          // lay the turret round to the right
                    kitV.layOn(new float[] {kitV.getYRot() + 90, 4}, s.overworld().getGameTime());
            })));
            for (int t = t0 + 31; t < t0 + 50; t += 3)
                st.add(step(t, (mc, s) -> s.execute(() -> {
                    if (kitV != null && dev.octocraft.vehicle.VehicleSizes.turreted(m))
                        kitV.layOn(new float[] {kitV.getYRot() + 90, 4}, s.overworld().getGameTime());
                })));
            st.add(step(t0 + 50, (mc, s) -> s.execute(() -> {
                if (kitV == null) return;
                ServerPlayer p = player(s);
                Vec3 ahead = p.getEyePosition().add(kitV.forward()[0] * 60, 2, kitV.forward()[1] * 60);
                boolean fired = dev.octocraft.vehicle.Gunnery.weapon(m) != null && dev.octocraft.vehicle.Gunnery.fire(s.overworld(), kitV, p, ahead);
                log(String.format("kit %s: turret %.1f gun %.1f after laying; fired main=%s ammo now %s", m, kitV.turret(), kitV.gun(),
                        fired, java.util.Arrays.toString(kitV.ammo())));
            })));
            st.add(step(t0 + 56, (mc, s) -> {
                log("kit " + m + ": sounds " + new java.util.TreeMap<>(HEARD));
                HEARD.clear();
            }));
            st.add(step(t0 + 58, (mc, s) -> s.execute(() -> {
                player(s).stopRiding();
                if (kitV != null) kitV.discard();
            })));
        }
        // the new equipment out of a supply depot and back into it
        int t1 = 10 + models.size() * per + 10;
        String[] items = {"field_gun"};
        st.add(step(t1, (mc, s) -> s.execute(() -> {
            ServerPlayer p = player(s);
            BlockPos at = new BlockPos(9000, 0, 9000);
            if (dev.octocraft.world.OctoWorldData.get(s).state.nationOf(p.getUUID()) == null)
                dev.octocraft.world.TerritoryService.createNation(p, "Kit Test", 0x665544, "german");
            if (townNamed(s, "Depotburg") == null) foundTestTown(s, at, "german", "Parkstadt");   // the supply test's town if it ran
            TownRecord town = townNamed(s, kitTown(s));
            OctoWorld.get(s).setTier(s, town, dev.octocraft.world.SettlementTier.CITY);
            town = townNamed(s, kitTown(s));
            TownData.get(s).state(town.id()).tier = town.tier();
            log("kit depot: " + placeAnywhere(s, town, "supply_depot"));
            command(s, "octocraft town finish");
            TownState ts = TownData.get(s).state(town.id());
            for (String it : items) ts.stockpile.merge("octocraft:" + it, 1, Integer::sum);
            for (String[] e : new String[][]{{"fuel", "60"}, {"ap_shells", "60"}, {"artillery_shells", "60"}, {"small_arms_ammo", "100"}})
                ts.stockpile.merge("octocraft:" + e[0], Integer.parseInt(e[1]), Integer::sum);
        })));
        for (int k = 0; k < items.length; k++) {
            String it = items[k];
            st.add(step(t1 + 30 + k * 12, (mc, s) -> s.execute(() -> {
                ServerPlayer p = player(s);
                TownRecord town = townNamed(s, kitTown(s));
                BlockPos d = dev.octocraft.logistics.LogisticsService.terminal(TownData.get(s).state(town.id()), Octocraft.id("supply_depot"));
                if (d == null) { log("kit depot: no terminal"); return; }
                p.teleportTo(s.overworld(), d.getX() + 0.5, d.getY() + 1, d.getZ() + 0.5, 0, 0);
                var mine = dev.octocraft.world.OctoWorldData.get(s).state.nationOf(p.getUUID());
                String type = dev.octocraft.vehicle.Supply.VEHICLE_ITEMS.get(it);
                dev.octocraft.vehicle.Supply.deploy(p, mine, town.id(), it);
                dev.octocraft.vehicle.VehicleEntity v = null;
                for (var e : s.overworld().getAllEntities())
                    if (e instanceof dev.octocraft.vehicle.VehicleEntity ve && type != null && ve.model().startsWith(type + "_")
                            && (v == null || ve.getId() > v.getId())) v = ve;
                if (v == null) { log("kit depot: " + it + " -> nothing came out"); return; }
                var f = dev.octocraft.vehicle.Convoys.freight(s, v.freight);
                log("kit depot: " + it + " -> " + v.model() + " fuel " + (f == null ? "?" : f.fuel) + " load " + (f == null ? "?" : f.cargo)
                        + "; store -> " + (f == null ? "no record" : dev.octocraft.vehicle.Supply.store(p, v, f).getString())
                        + "; stock " + stock(s, kitTown(s), it));
            })));
        }
        return st;
    }

    private static dev.octocraft.vehicle.VehicleEntity towGun, towTruck;

    /** a field gun: the crew can't push it, a limber tows it, then it is unhitched */
    private static List<Step> emplaceSteps() {
        List<Step> st = new ArrayList<>();
        double X = 20000.5, Z = 0.5;
        st.add(step(0, (mc, s) -> s.execute(() -> {
            command(s, "gamemode creative");
            command(s, "kill @e[type=octocraft:vehicle]");
            player(s).teleportTo(s.overworld(), X, groundY == 0 ? -60 : groundY, Z, 0, 20);
        })));
        // a field gun: the crew can't push it off (W does nothing), a limber tows it
        st.add(step(30, (mc, s) -> s.execute(() -> {
            ServerPlayer p = player(s);
            p.teleportTo(s.overworld(), X, groundY, Z - 20, 0, 0);
            dev.octocraft.vehicle.Convoys.testUnit(p, "fgun_german");
            towGun = newest(s.overworld(), "fgun_german");
            towGun.moveTo(X, groundY, Z, 0, 0);
            p.startRiding(towGun, true);
        })));
        st.add(step(36, (mc, s) -> s.execute(() -> kitFrom = towGun.position())));
        st.add(step(38, (mc, s) -> mc.options.keyUp.setDown(true)));
        st.add(step(70, (mc, s) -> mc.options.keyUp.setDown(false)));
        st.add(step(74, (mc, s) -> s.execute(() -> {
            log(String.format("emplace: crew pushed the gun %.2f m on W (should be 0)", towGun.position().distanceTo(kitFrom)));
            ServerPlayer p = player(s);
            p.stopRiding();
            p.teleportTo(s.overworld(), X + 6, groundY, Z - 4, 0, 0);
            dev.octocraft.vehicle.Convoys.testUnit(p, "horse_wagon_limber");
            towTruck = newest(s.overworld(), "horse_wagon_limber");
            double[] gf = towGun.forward();                               // the limber by the gun's trail, pointing away
            double back = towGun.size().length() / 2 + towTruck.size().length() / 2 + 1;
            towTruck.moveTo(towGun.getX() - gf[0] * back, towGun.getY(), towGun.getZ() - gf[1] * back, towGun.getYRot() + 180, 0);
            var f = dev.octocraft.vehicle.Convoys.freight(s, towGun.freight);
            dev.octocraft.vehicle.Emplacements.sneakUse(s.overworld(), towGun, f, p);
            log("emplace: hitch -> " + dev.octocraft.vehicle.Emplacements.lastMessage + "; towedBy " + towGun.towedBy + " (truck " + towTruck.getUUID() + ")");
        })));
        for (int t = 80; t < 200; t++) {                                    // the limber drives off and turns
            final int k = t;
            st.add(step(t, (mc, s) -> s.execute(() -> {
                float yaw = towTruck.getYRot() + (k > 140 ? 1.2f : 0);
                double[] f = {-Math.sin(Math.toRadians(yaw)), Math.cos(Math.toRadians(yaw))};
                towTruck.absMoveTo(towTruck.getX() + f[0] * 0.3, towTruck.getY(), towTruck.getZ() + f[1] * 0.3, yaw, 0);
            })));
        }
        st.add(step(150, (mc, s) -> s.execute(() -> player(s).teleportTo(s.overworld(), towTruck.getX() + 12, groundY + 4,
                towTruck.getZ() - 4, 60, 20))));
        st.add(step(170, (mc, s) -> shot(mc, "oc_tow")));
        st.add(step(202, (mc, s) -> s.execute(() -> {
            double gap = Math.hypot(towGun.getX() - towTruck.getX(), towGun.getZ() - towTruck.getZ());
            log(String.format("emplace: after towing, truck at %.1f,%.1f yaw %.0f; gun at %.1f,%.1f yaw %.0f; gap %.1f m (truck %.1f + gun %.1f long)",
                    towTruck.getX(), towTruck.getZ(), towTruck.getYRot(), towGun.getX(), towGun.getZ(), towGun.getYRot(), gap,
                    towTruck.size().length(), towGun.size().length()));
            var f = dev.octocraft.vehicle.Convoys.freight(s, towGun.freight);
            dev.octocraft.vehicle.Emplacements.sneakUse(s.overworld(), towGun, f, player(s));
            log("emplace: unhitched: towedBy " + towGun.towedBy);
        })));
        return st;
    }

    // ---------------------------------------------------------------- territory growth

    private static List<Step> claimSteps() {
        List<Step> st = new ArrayList<>();
        st.add(step(0, (mc, s) -> s.execute(() -> {
            ServerPlayer p = player(s);
            var data = dev.octocraft.world.OctoWorldData.get(s);
            var w = data.state;
            if (w.nationOf(p.getUUID()) == null) dev.octocraft.world.TerritoryService.createNation(p, "Claimland", 0x3060C0, "german");
            var mine = w.nationOf(p.getUUID());
            var other = new dev.octocraft.world.Nation(java.util.UUID.randomUUID(), "Borderland", 0x40A040, java.util.UUID.randomUUID());
            w.nations.put(other.id, other);
            int cx = 40000 >> 4, cz = 40000 >> 4;
            for (int dz = -8; dz <= 8; dz++) w.claims.put(net.minecraft.world.level.ChunkPos.asLong(cx + 4, cz + dz), other.id);   // a border 4 chunks east
            var world = OctoWorld.get(s);
            var town = world.createTown(s, "Growtown", mine.id, new BlockPos(40008, -60, 40008), s.overworld().dimension());
            java.util.function.Consumer<String> report = label -> {
                long foreignInTown = town.claims().stream().filter(c -> other.id.equals(w.claims.get(c.toLong()))).count();
                long townInNation = town.claims().stream().filter(c -> mine.id.equals(w.claims.get(c.toLong()))).count();
                long border = w.claims.values().stream().filter(other.id::equals).count();
                log("claims " + label + ": tier " + town.tier() + " town chunks " + town.claims().size() + " of them national " + townInNation
                        + " foreign-in-town " + foreignInTown + " nation total " + w.claimCount(mine.id) + " border chunks kept " + border
                        + " cap " + dev.octocraft.world.TerritoryService.claimCap(mine));
            };
            report.accept("founded");
            for (var t : List.of(dev.octocraft.world.SettlementTier.TOWN, dev.octocraft.world.SettlementTier.CITY, dev.octocraft.world.SettlementTier.METROPOLIS)) {
                world.setTier(s, town, t);
                report.accept("grown");
            }
            // regrowing on server load (0.3 radii): an old town with its outer ring missing, one ring chunk foreign
            var old = world.createTown(s, "Oldtown", mine.id, new BlockPos(40008 + 16 * 40, -60, 40008), s.overworld().dimension());
            var oc = new net.minecraft.world.level.ChunkPos(old.centre());
            int orr = old.tier().claimRadius;
            old.claims().removeIf(c -> Math.max(Math.abs(c.x - oc.x), Math.abs(c.z - oc.z)) == orr);
            for (int dx = -orr; dx <= orr; dx++) for (int dz = -orr; dz <= orr; dz++)
                if (Math.max(Math.abs(dx), Math.abs(dz)) == orr) w.claims.remove(net.minecraft.world.level.ChunkPos.asLong(oc.x + dx, oc.z + dz));
            long foreignRing = net.minecraft.world.level.ChunkPos.asLong(oc.x + orr, oc.z);
            w.claims.put(foreignRing, other.id);
            int shrunk = old.claims().size();
            int grew = dev.octocraft.world.TerritoryService.regrowTowns(s);
            int full = (2 * orr + 1) * (2 * orr + 1);
            log("claims regrow: radius " + orr + " town " + shrunk + " -> " + old.claims().size() + " chunks (+" + grew + "), full square " + full
                    + ", foreign ring chunk still foreign " + other.id.equals(w.claims.get(foreignRing)));
            log("claims regrow: " + (old.claims().size() == full - 1 && other.id.equals(w.claims.get(foreignRing)) ? "PASS" : "FAIL"));
            // the national cap: 1200 + 6 a resident
            List<Long> wide = new ArrayList<>();
            for (int dx = 0; dx < 40; dx++) for (int dz = 0; dz < 40; dz++) wide.add(net.minecraft.world.level.ChunkPos.asLong(cx - 70 + dx, cz + dz));
            int before = w.claimCount(mine.id);
            dev.octocraft.world.TerritoryService.claim(p, wide, true);
            log("claims cap test: asked 1600 with cap " + dev.octocraft.world.TerritoryService.claimCap(mine) + " -> nation " + before + " -> " + w.claimCount(mine.id));
            TownData.get(s).state(town.id()).population = 400;
            dev.octocraft.world.TerritoryService.claim(p, wide, true);
            log("claims cap test: 400 residents, cap " + dev.octocraft.world.TerritoryService.claimCap(mine) + " -> nation " + w.claimCount(mine.id));
            List<Long> back = wide.subList(0, 100);
            dev.octocraft.world.TerritoryService.claim(p, new ArrayList<>(back), false);
            log("claims release 100 -> nation " + w.claimCount(mine.id));
            var townIds = town.claims().stream().map(net.minecraft.world.level.ChunkPos::toLong).toList();
            dev.octocraft.world.TerritoryService.claim(p, new ArrayList<>(townIds), false);
            log("claims release town land (must stay) -> nation " + w.claimCount(mine.id));
        })));
        return st;
    }

    /**
     * HOI4-style nation names (C32): a nation with a long diagonal mainland and an island colony gets a label on each
     * piece, the colony's inside the colony, the mainland's along its slant; 300 small test nations time the layout;
     * screenshots of the world map near and far.
     */
    private static List<Step> mapLabelSteps() {
        List<Step> st = new ArrayList<>();
        final int CX = 16000 >> 4, CZ = 3000 >> 4;                 // central Australia at 1:1000
        java.util.List<java.util.UUID> made = new ArrayList<>();
        st.add(step(0, (mc, s) -> s.execute(() -> {
            var w = dev.octocraft.world.OctoWorldData.get(s).state;
            var land = new dev.octocraft.world.Nation(java.util.UUID.randomUUID(), "Kingdom of Labelland", 0xC04040, java.util.UUID.randomUUID());
            w.nations.put(land.id, land);
            made.add(land.id);
            for (int i = 0; i < 60; i++)                                         // a band 60 long, 8 wide, rising 1 in 2
                for (int j = 0; j < 8; j++) w.claims.put(net.minecraft.world.level.ChunkPos.asLong(CX + i, CZ - i / 2 + j), land.id);
            for (int i = 0; i < 10; i++)                                         // a colony 10 x 6, well away
                for (int j = 0; j < 6; j++) w.claims.put(net.minecraft.world.level.ChunkPos.asLong(CX + 20 + i, CZ + 40 + j), land.id);
            java.util.Random r = new java.util.Random(7);
            for (int n = 0; n < 300; n++) {                                     // 300 small nations to time the layout
                var o = new dev.octocraft.world.Nation(java.util.UUID.randomUUID(), "Testland " + n, r.nextInt(0xFFFFFF), java.util.UUID.randomUUID());
                w.nations.put(o.id, o);
                made.add(o.id);
                int bx = CX - 400 + (n % 20) * 14, bz = CZ - 300 + (n / 20) * 12;
                for (int i = 0; i < 6 + r.nextInt(6); i++) for (int j = 0; j < 4 + r.nextInt(5); j++)
                    w.claims.put(net.minecraft.world.level.ChunkPos.asLong(bx + i, bz + j), o.id);
            }
            dev.octocraft.world.OctoWorldData.get(s).setDirty();
            dev.octocraft.network.OctoNetwork.syncAll(s);
        })));
        st.add(step(40, (mc, s) -> {
            var snap = dev.octocraft.client.ClientState.snapshot;
            long t0 = System.nanoTime();
            var all = dev.octocraft.client.worldmap.NationLabels.layout(snap);
            double ms = (System.nanoTime() - t0) / 1e6;
            java.util.UUID land = made.get(0);
            var mineL = all.stream().filter(l -> l.owner().equals(land)).toList();
            log(String.format("maplabels: %d labels for %d owned chunks in %.1f ms (cached: %.1f ms at the last sync)",
                    all.size(), snap.claims.size() + snap.nativeLand().size(), ms, dev.octocraft.client.worldmap.NationLabels.lastBuildMs));
            for (var l : mineL) log(String.format("maplabels: Labelland piece %d chunks at %.0f,%.0f angle %.1f deg length %.0f height %.0f",
                    l.cells(), l.x(), l.z(), Math.toDegrees(l.angle()), l.length(), l.height()));
            boolean two = mineL.size() == 2;
            var colony = mineL.stream().filter(l -> l.cells() == 60).findFirst().orElse(null);
            var main = mineL.stream().filter(l -> l.cells() == 480).findFirst().orElse(null);
            boolean colonyInside = colony != null && land.equals(snap.claims.get(net.minecraft.world.level.ChunkPos.asLong((int) Math.floor(colony.x() / 16), (int) Math.floor(colony.z() / 16))));
            boolean slanted = main != null && Math.toDegrees(main.angle()) < -15 && Math.toDegrees(main.angle()) > -40 && main.length() > 16 * 40;
            long natives = all.stream().filter(dev.octocraft.client.worldmap.NationLabels.Label::homeland).count();
            log("maplabels: native homeland labels " + natives);
            log("maplabels: " + (two && colonyInside && slanted && ms < 500 ? "PASS" : "FAIL") + " (two pieces " + two + ", colony label inside " + colonyInside + ", mainland along its slant " + slanted + ")");
            dev.octocraft.client.worldmap.WorldMapScreen.focus(CX * 16 + 480, CZ * 16 + 200, 4);
            mc.setScreen(new dev.octocraft.client.worldmap.WorldMapScreen(null));
        }));
        st.add(step(100, (mc, s) -> shot(mc, "oc_maplabels_near")));
        st.add(step(110, (mc, s) -> {
            dev.octocraft.client.worldmap.WorldMapScreen.focus(CX * 16 - 2000, CZ * 16 - 1500, 14);
            mc.setScreen(new dev.octocraft.client.worldmap.WorldMapScreen(null));
        }));
        st.add(step(170, (mc, s) -> shot(mc, "oc_maplabels_many")));
        st.add(step(180, (mc, s) -> {
            dev.octocraft.client.worldmap.WorldMapScreen.focus(-6000, -4000, 30);       // the Americas: native homelands
            mc.setScreen(new dev.octocraft.client.worldmap.WorldMapScreen(null));
        }));
        st.add(step(240, (mc, s) -> shot(mc, "oc_maplabels_natives")));
        st.add(step(250, (mc, s) -> {
            mc.setScreen(null);
            s.execute(() -> {
                var w = dev.octocraft.world.OctoWorldData.get(s).state;
                w.claims.values().removeIf(made::contains);
                made.forEach(w.nations::remove);
                dev.octocraft.network.OctoNetwork.syncAll(s);
            });
        }));
        return st;
    }

    /**
     * 0.3 town orders: a building's own name (C8), site priority deciding who gets builders (C19), the never-spend
     * list (C21), pathways from a finished building's door to the nearest road around the footprints (C35), and
     * all of it surviving a save round trip.
     */
    private static List<Step> townOrderSteps() {
        List<Step> st = new ArrayList<>();
        boolean[] ok = {true};
        java.util.function.BiConsumer<Boolean, String> check = (good, what) -> {
            log("townorders: " + (good ? "ok " : "WRONG ") + what);
            if (!good) ok[0] = false;
        };
        int[] ids = new int[3];
        st.add(step(0, (mc, s) -> s.execute(() -> {
            foundTestTown(s, new BlockPos(720000, 0, 0), "american", "Ordertown");
            TownRecord t = townNamed(s, "Ordertown");
            ServerPlayer p = player(s);
            TownState ts = TownData.get(s).state(t.id());
            ids[0] = placeAnywhere(s, t, "workers_housing");
            ids[1] = placeAnywhere(s, t, "workers_housing");
            ids[2] = placeAnywhere(s, t, "workers_canteen");
            log("townorders: sites " + java.util.Arrays.toString(ids));
            // C8: a name, shown in the job rows; a blank name clears it
            check.accept(TownService.renameBuilding(p, t.id(), ids[0], "Rose Row") == null && "Rose Row".equals(ts.building(ids[0]).orElseThrow().name), "renamed");
            check.accept(ts.jobs.stream().anyMatch(j -> j.label().contains("Rose Row")), "job row uses the name: "
                    + ts.jobs.stream().filter(j -> j.kind() == dev.octocraft.town.Labour.Kind.BUILD).map(dev.octocraft.town.Labour.Job::label).toList());
            check.accept(TownService.renameBuilding(p, t.id(), ids[0], "x".repeat(40)) != null, "too long a name refused");
            // C19: with 5 workers, the high site gets its full crew, the low one waits while another site is short
            ts.population = 6;
            TownService.setPriority(p, t.id(), ids[2], dev.octocraft.town.Labour.HIGH);
            TownService.setPriority(p, t.id(), ids[1], dev.octocraft.town.Labour.LOW);
            TownService.recompute(ts);
            int hi = ts.workers(dev.octocraft.town.Labour.build(ids[2])), mid = ts.workers(dev.octocraft.town.Labour.build(ids[0])),
                    lo = ts.workers(dev.octocraft.town.Labour.build(ids[1]));
            log("townorders: builders high " + hi + ", normal " + mid + ", low " + lo + " of workforce " + dev.octocraft.town.Labour.workforce(ts));
            check.accept(hi == dev.octocraft.town.Labour.BUILDERS_PER_SITE && lo == 0, "priority decides the builders");
            ts.population = 60;
            TownService.recompute(ts);
            check.accept(ts.workers(dev.octocraft.town.Labour.build(ids[1])) > 0, "a low site gets builders once the others are crewed ("
                    + ts.workers(dev.octocraft.town.Labour.build(ids[1])) + ")");
            // C21: never spend iron ingots on metal
            var metal = dev.octocraft.town.Defs.SUPPLIES.server().get("metal");
            ts.stockpile.put("minecraft:copper_ingot", 50);
            int before = ts.supply(metal);
            TownService.setNeverSpend(p, t.id(), "minecraft:iron_ingot", true);
            int after = ts.supply(metal);
            int iron = ts.stockpile.getOrDefault("minecraft:iron_ingot", 0);
            int got = ts.takeSupply(metal, 30);
            check.accept(after < before && ts.stockpile.getOrDefault("minecraft:iron_ingot", 0) == iron && got == 30,
                    "never-spend: metal " + before + " -> " + after + ", took " + got + " leaving the iron (" + iron + ")");
            // save round trip
            var back = TownState.load(ts.save());
            var b0 = back.building(ids[0]).orElseThrow();
            check.accept("Rose Row".equals(b0.name) && back.building(ids[2]).orElseThrow().priority == dev.octocraft.town.Labour.HIGH
                    && back.neverSpend.contains("minecraft:iron_ingot") && back.autoPaths, "saved and loaded");
        })));
        st.add(step(20, (mc, s) -> s.execute(() -> {
            // C35: the housing finished: a path from its door to the hall's door or a road, never through a building
            TownRecord t = townNamed(s, "Ordertown");
            TownState ts = TownData.get(s).state(t.id());
            ServerLevel level = s.overworld();
            var b = ts.building(ids[0]).orElseThrow();
            var e = BuildingTypes.get(b.type).orElseThrow();
            TownService.finishSite(level, b, e);
            int roads = ts.roads.size();
            dev.octocraft.town.TownPaths.tick(level, t, ts);
            var paths = ts.roads.stream().filter(r -> r.pathway).toList();
            int cols = paths.stream().mapToInt(r -> r.columns().size()).sum();
            log("townorders: pathway " + paths.size() + " stretches, " + cols + " blocks, roads " + roads + " -> " + ts.roads.size());
            boolean clear = true;
            for (var r : paths)
                for (var c : r.columns())
                    for (PlacedBuilding o : ts.buildings) {
                        var oe = BuildingTypes.get(o.type).orElse(null);
                        if (oe == null) continue;
                        var box = o.template(oe).box(o.origin, o.rotation);
                        if (c.x() >= box.minX() && c.x() <= box.maxX() && c.z() >= box.minZ() && c.z() <= box.maxZ()) clear = false;
                    }
            check.accept(!paths.isEmpty() && clear && paths.stream().allMatch(r -> r.priority == dev.octocraft.town.Labour.LOW && r.width == 1),
                    "a 1-wide low-priority path, clear of every building");
            check.accept(b.pathed, "the building is marked pathed");
            for (var r : paths) TownService.finishRoad(level, r);
            TownService.recompute(ts);
            check.accept(paths.stream().allMatch(r -> r.complete), "the path is laid");
            // turned off: the next building gets none
            TownService.setAutoPaths(player(s), t.id(), false);
            var b2 = ts.building(ids[2]).orElseThrow();
            TownService.finishSite(level, b2, BuildingTypes.get(b2.type).orElseThrow());
            int n = ts.roads.size();
            dev.octocraft.town.TownPaths.tick(level, t, ts);
            check.accept(ts.roads.size() == n, "no path with pathways off");
            TownService.setAutoPaths(player(s), t.id(), true);
            var doorPos = dev.octocraft.citizen.CitizenEntity.frontDoor(b, b.template(e));
            player(s).teleportTo(level, doorPos.getX() + 0.5, doorPos.getY() + 30, doorPos.getZ() + 10.5, 180f, 60f);
            log("townorders: " + (ok[0] ? "PASS" : "FAIL"));
        })));
        st.add(step(80, (mc, s) -> shot(mc, "oc_townorders_path")));
        st.add(step(90, (mc, s) -> {                                   // C18: the town's stock on the world map
            TownRecord t = dev.octocraft.client.ClientTowns.towns().stream().filter(x -> x.name().equals("Ordertown")).findFirst().orElse(null);
            if (t == null) { log("townorders: no client copy of Ordertown"); return; }
            var cs = dev.octocraft.client.ClientTowns.state(t.id());
            log("townorders: client stock " + (cs == null ? "none" : cs.stockpile.size() + " goods, ledger days " + cs.ledger.size()
                    + ", never-spend " + cs.neverSpend));
            dev.octocraft.client.worldmap.WorldMapScreen.focus(t.centre().getX(), t.centre().getZ(), 2);
            dev.octocraft.client.worldmap.WorldMapScreen.pinTown(t.id());
            mc.setScreen(new dev.octocraft.client.worldmap.WorldMapScreen(null));
        }));
        st.add(step(150, (mc, s) -> shot(mc, "oc_townorders_stock")));
        st.add(step(160, (mc, s) -> {
            dev.octocraft.client.worldmap.WorldMapScreen.pinTown(null);
            mc.setScreen(null);
        }));
        return st;
    }

    // ---------------------------------------------------------------- hand-held weapons

    private static net.minecraft.world.entity.LivingEntity gunTarget, gunHolder;

    private static ItemStack gunStack(net.minecraft.world.item.Item item, String culture) {
        ItemStack st = new ItemStack(item);
        net.minecraft.world.item.component.CustomData.update(net.minecraft.core.component.DataComponents.CUSTOM_DATA, st, t -> t.putString("culture", culture));
        return st;
    }

    /** the utility items drawn from their 3D models (client/gun/PropRenderer): the inventory, held, on the ground */
    private static List<Step> propSteps() {
        List<Step> st = new ArrayList<>();
        net.minecraft.world.item.Item[] items = {dev.octocraft.registry.ModItems.SMALL_ARMS_AMMO.get(),
                dev.octocraft.registry.ModItems.ARTILLERY_SHELLS.get(), dev.octocraft.registry.ModItems.AP_SHELLS.get(),
                dev.octocraft.registry.ModItems.SHELL_CASINGS.get(), dev.octocraft.registry.ModItems.EXPLOSIVES.get(),
                dev.octocraft.registry.ModItems.MEDICAL_SUPPLIES.get(), dev.octocraft.registry.ModItems.RADIO_SET.get(),
                dev.octocraft.registry.ModItems.GUN_BARREL.get(),
                dev.octocraft.registry.ModItems.ARMOUR_PLATE.get()};
        st.add(step(0, (mc, s) -> s.execute(() -> {
            command(s, "gamemode survival");
            command(s, "time set noon");
            command(s, "weather clear");
            command(s, "kill @e[type=!player]");
            ServerPlayer p = player(s);
            p.teleportTo(s.overworld(), 26000.5, -59, 0.5, -90, 20);
            p.getInventory().clearContent();
            for (int i = 0; i < items.length; i++) p.getInventory().setItem(i, new ItemStack(items[i], 1 + i % 3));
            p.getInventory().selected = 0;
        })));
        st.add(step(30, (mc, s) -> mc.setScreen(new net.minecraft.client.gui.screens.inventory.InventoryScreen(mc.player))));
        st.add(step(45, (mc, s) -> shot(mc, "oc_props_inventory")));
        st.add(step(50, (mc, s) -> { mc.setScreen(null); mc.options.setCameraType(net.minecraft.client.CameraType.FIRST_PERSON); }));
        st.add(step(70, (mc, s) -> shot(mc, "oc_props_hand_fuel")));
        st.add(step(75, (mc, s) -> s.execute(() -> player(s).getInventory().selected = 7)));
        st.add(step(95, (mc, s) -> shot(mc, "oc_props_hand_radio")));
        st.add(step(100, (mc, s) -> mc.options.setCameraType(net.minecraft.client.CameraType.THIRD_PERSON_FRONT)));
        st.add(step(120, (mc, s) -> shot(mc, "oc_props_third")));
        st.add(step(125, (mc, s) -> {
            mc.options.setCameraType(net.minecraft.client.CameraType.FIRST_PERSON);
            s.execute(() -> {
                ServerPlayer p = player(s);
                for (int i = 0; i < items.length; i++) {
                    var e = new net.minecraft.world.entity.item.ItemEntity(s.overworld(), 26003.0 + (i % 6) * 0.9, -59, -2.0 + (i / 6) * 1.4,
                            new ItemStack(items[i]));
                    e.setPickUpDelay(32767);
                    e.setDeltaMovement(0, 0, 0);
                    s.overworld().addFreshEntity(e);
                }
                p.teleportTo(s.overworld(), 26000.5, -57.5, -0.3, -90, 35);
            });
        }));
        st.add(step(170, (mc, s) -> shot(mc, "oc_props_ground")));
        return st;
    }

    /** one soldier of every army standing in a row, helmet and kit, seen from the front, the side and behind */
    /** a building hit by a raid is put back by the town's builders, its materials hauled from the stock */
    // ---------------------------------------------------------------- navylooks: each navy's own warship designs
    /** native villages, one per style, a shot of each; then war with one people and its warriors stand to */
    private static List<Step> tribeSteps() {
        List<Step> st = new ArrayList<>();
        final int X = 420000, Z = 0;
        String[] peoples = {"lakota", "haudenosaunee", "haida", "hopi", "seminole", "inuit", "zulu", "maasai", "ngapuhi",
                "kayapo", "mapuche", "samoa", "sami", "khalkha", "tuareg", "ainu", "iban", "bhil", "naga"};
        st.add(step(0, (mc, s) -> s.execute(() -> {
            command(s, "gamemode creative");
            command(s, "time set noon");
            command(s, "weather clear");
            player(s).teleportTo(s.overworld(), X, -50, Z - 40, 0, 20);
        })));
        for (int i = 0; i < peoples.length; i++) {
            int k = i, x = X + i * 220, t0 = 60 + i * 220;
            st.add(step(t0, (mc, s) -> s.execute(() -> player(s).teleportTo(s.overworld(), x, -50, Z - 50, 0, 20))));
            st.add(step(t0 + 60, (mc, s) -> s.execute(() ->
                    log("tribes: " + peoples[k] + " " + dev.octocraft.world.Tribes.foundNow(s, peoples[k], x, Z)))));
            st.add(step(t0 + 120, (mc, s) -> s.execute(() -> player(s).teleportTo(s.overworld(), x + 0.5, -52, Z - 34, 0, 6))));
            st.add(step(t0 + 200, (mc, s) -> shot(mc, "oc_tribe_" + peoples[k])));
        }
        int tw = 60 + peoples.length * 220;
        st.add(step(tw, (mc, s) -> s.execute(() -> {
            ServerPlayer p = player(s);
            var w = dev.octocraft.world.OctoWorldData.get(s).state;
            var mine = w.nationOf(p.getUUID());
            if (mine == null) {
                mine = new dev.octocraft.world.Nation(java.util.UUID.randomUUID(), "Tribe Test", 0x3355AA, p.getUUID());
                w.nations.put(mine.id, mine);
            }
            mine.culture = "british";
            var zulu = dev.octocraft.world.Tribes.nationId("zulu");
            w.setRelation(mine.id, zulu, dev.octocraft.world.Relation.WAR);
            log("tribes: tribe nation " + (w.nations.get(zulu) == null ? "missing" : w.nations.get(zulu).name + " " + w.nations.get(zulu).culture)
                    + ", at war " + w.relation(mine.id, zulu));
            p.teleportTo(s.overworld(), X + 6 * 220 + 0.5, -50, Z - 30, 0, 15);
        })));
        st.add(step(tw + 200, (mc, s) -> s.execute(() -> {
            var list = s.overworld().getEntitiesOfClass(dev.octocraft.war.SoldierEntity.class,
                    new net.minecraft.world.phys.AABB(X + 6 * 220, -64, Z, X + 6 * 220, 0, Z).inflate(40));
            // decision 20: spearmen and bowmen only, never a firearm
            long spears = list.stream().filter(x -> x.weapon() == dev.octocraft.war.GunItem.Spec.SPEAR).count();
            long bows = list.stream().filter(x -> x.weapon() == dev.octocraft.war.GunItem.Spec.BOW).count();
            long guns = list.stream().filter(x -> x.getMainHandItem().getItem() instanceof dev.octocraft.war.GunItem).count();
            boolean ok = !list.isEmpty() && guns == 0 && spears > 0 && bows > 0 && spears + bows == list.size();
            log("tribes: warriors out " + list.size() + " (" + spears + " spears, " + bows + " bows, " + guns + " guns)"
                    + (ok ? " PASS culture " + list.get(0).culture() : " FAIL"));
        })));
        st.add(step(tw + 240, (mc, s) -> shot(mc, "oc_tribe_warriors")));
        return st;
    }

    /**
     * native land and conquest (decision 20): the homeland circles and the size of the synced state with every people,
     * a claim inside a homeland starting a war, the pike rule, a division fighting a village's warriors by the numbers,
     * holding it and taking it (land, captives for a slaver), and a people gone with its last village
     */
    private static List<Step> conquestSteps() {
        List<Step> st = new ArrayList<>();
        final int X = 440000, Z = 0, HOME = 437000, ZX = 443000;
        boolean[] ok = {true};
        java.util.UUID[] ids = new java.util.UUID[3];                 // my nation, the column, the second column
        java.util.function.BiConsumer<Boolean, String> check = (good, what) -> {
            log("conquest: " + (good ? "ok " : "WRONG ") + what);
            if (!good) ok[0] = false;
        };
        st.add(step(0, (mc, s) -> s.execute(() -> {
            command(s, "gamemode creative");
            command(s, "time set noon");
            command(s, "weather clear");
            player(s).teleportTo(s.overworld(), HOME, -50, Z - 40, 0, 20);
        })));
        st.add(step(40, (mc, s) -> s.execute(() -> {
            var w = dev.octocraft.world.OctoWorldData.get(s).state;
            ServerPlayer p = player(s);
            var n = w.nationOf(p.getUUID());
            if (n == null) {
                n = new dev.octocraft.world.Nation(java.util.UUID.randomUUID(), "Conquest Test", 0xAA3355, p.getUUID());
                w.nations.put(n.id, n);
            }
            n.culture = "british";
            n.laws.put("labour", "slavery");
            ids[0] = n.id;
            testCity(s, new BlockPos(HOME, 0, 0), "Bondholm", false, "workers_housing");
            giveTown(s, "Bondholm", n.id);
            // the synced state with every people: nations, homeland circles, and its size as sent
            var tag = w.toTag();
            var bytes = new java.io.ByteArrayOutputStream();
            try { net.minecraft.nbt.NbtIo.write(tag, new java.io.DataOutputStream(bytes)); } catch (java.io.IOException e) { throw new RuntimeException(e); }
            long natives = w.nations.values().stream().filter(dev.octocraft.world.Tribes::isTribe).count();
            int circles = w.nations.values().stream().mapToInt(x -> x.homeland.length / 3).sum();
            int homelandBytes = 0;
            for (var x : w.nations.values()) homelandBytes += x.homeland.length * 4;
            log("conquest: synced state " + bytes.size() + " bytes (" + w.nations.size() + " nations, " + natives + " native peoples, "
                    + circles + " homeland circles = " + homelandBytes + " bytes of circles, " + w.nativeLand().size() + " homeland chunks)");
            check.accept(natives >= 300 && circles >= 450, "every people has its nation and homeland");
            check.accept(bytes.size() < 1_000_000, "the synced state stays under the 1 MiB packet limit");
            player(s).teleportTo(s.overworld(), X, -50, Z - 50, 0, 20);
        })));
        st.add(step(100, (mc, s) -> s.execute(() -> log("conquest: cheyenne " + dev.octocraft.world.Tribes.foundNow(s, "cheyenne", X, Z)))));
        st.add(step(140, (mc, s) -> s.execute(() -> {
            var w = dev.octocraft.world.OctoWorldData.get(s).state;
            var cheyenne = dev.octocraft.world.Tribes.nationId("cheyenne");
            TownRecord v = OctoWorld.get(s).towns().stream().filter(t -> cheyenne.equals(t.nation())).findFirst().orElse(null);
            check.accept(v != null, "the Cheyenne village stands" + (v == null ? "" : " at " + v.centre()));
            if (v == null) return;
            var c = new net.minecraft.world.level.ChunkPos(v.centre());
            check.accept(cheyenne.equals(w.nativeOwner(c.toLong())) && cheyenne.equals(w.nativeOwner(net.minecraft.world.level.ChunkPos.asLong(c.x + 5, c.z))),
                    "its homeland lies round it (centre and 5 chunks out); radius " + w.nations.get(cheyenne).homeland[2] + " chunks");
            check.accept(cheyenne.equals(w.owner(c.toLong()).id), "the map shows it as Cheyenne land");
            // a claim staked inside the homeland: a grievance of 2 a review, war at 3
            w.claims.put(net.minecraft.world.level.ChunkPos.asLong(c.x + 4, c.z + 4), ids[0]);
            dev.octocraft.world.Tribes.REVIEW_SECONDS = 2;
            player(s).teleportTo(s.overworld(), X + 0.5, -40, Z - 40, 0, 20);
        })));
        st.add(step(160, (mc, s) -> shot(mc, "oc_conquest_village")));
        st.add(step(400, (mc, s) -> s.execute(() -> {
            var w = dev.octocraft.world.OctoWorldData.get(s).state;
            var cheyenne = dev.octocraft.world.Tribes.nationId("cheyenne");
            dev.octocraft.world.Tribes.REVIEW_SECONDS = 300;
            var data = dev.octocraft.world.TribesData.get(s);
            check.accept(w.relation(ids[0], cheyenne) == dev.octocraft.world.Relation.WAR, "a claim in their homeland means war (" + w.relation(ids[0], cheyenne) + ")");
            check.accept(data.warSince.containsKey(cheyenne + ">" + ids[0]), "the war's start is kept in the saved tribe data");
            // the pike rule in the field maths
            var cav = new dev.octocraft.war.Division(java.util.UUID.randomUUID(), ids[0], null, "", "Horse", List.of("cavalry", "cavalry"), 16, 0);
            var foot = new dev.octocraft.war.Division(java.util.UUID.randomUUID(), ids[0], null, "", "Foot", List.of("light_infantry", "light_infantry"), 16, 0);
            double eCav = dev.octocraft.war.Field.meleeEdge(cav), eFoot = dev.octocraft.war.Field.meleeEdge(foot);
            check.accept(Math.abs(eCav - 2) < 1e-6 && Math.abs(eFoot - 0.3) < 1e-6, "pike rule: x" + eCav + " against cavalry, x" + eFoot + " against riflemen");
            // a 200-man column in the village, nobody about: it fights the warriors by the numbers, then holds it
            TownRecord v = OctoWorld.get(s).towns().stream().filter(t -> cheyenne.equals(t.nation())).findFirst().orElseThrow();
            var d = new dev.octocraft.war.Division(java.util.UUID.randomUUID(), ids[0], townNamed(s, "Bondholm").id(), "", "1st Column",
                    List.of("light_infantry", "light_infantry", "light_infantry", "cavalry"), 200, 0);
            d.placed = true; d.returnIdle = false;
            d.x = v.centre().getX() + 0.5;
            d.z = v.centre().getZ() + 0.5;
            w.divisions.add(d);
            ids[1] = d.id;
            dev.octocraft.world.Tribes.OCCUPY_SECONDS = 10;
            dev.octocraft.world.Tribes.SKIRMISH_SECONDS = 2;
            player(s).teleportTo(s.overworld(), HOME + 0.5, -50, Z - 40, 0, 20);
            log("conquest: column of " + d.men + " in " + v.name() + "; warriors " + dev.octocraft.world.Tribes.warriorsLeft(data, dev.octocraft.world.Tribes.firstVillage("cheyenne")));
        })));
        st.add(step(1400, (mc, s) -> s.execute(() -> {
            var w = dev.octocraft.world.OctoWorldData.get(s).state;
            var cheyenne = dev.octocraft.world.Tribes.nationId("cheyenne");
            var data = dev.octocraft.world.TribesData.get(s);
            String vk = dev.octocraft.world.Tribes.firstVillage("cheyenne");
            var d = w.divisions.stream().filter(x -> x.id.equals(ids[1])).findFirst().orElse(null);
            check.accept(ids[0].equals(data.taken.get(vk)), "the village is taken (" + data.taken.get(vk) + ")");
            TownRecord v = townNamed(s, "Republican Fork");
            check.accept(v != null && v.nation() == null, "its council house stands empty to be taken over");
            if (v != null) {
                var c = new net.minecraft.world.level.ChunkPos(v.centre());
                check.accept(ids[0].equals(w.claims.get(c.toLong())) && ids[0].equals(w.claims.get(net.minecraft.world.level.ChunkPos.asLong(c.x + 5, c.z))),
                        "its homeland is our land now; Cheyenne land left there: " + (w.nativeOwner(c.toLong()) != null));
            }
            check.accept(d != null && d.captives > 0, "a slaver's column carries its people off (" + (d == null ? "-" : d.captives + " captives, " + d.men + " men left") + ")");
            check.accept(w.nations.containsKey(cheyenne), "the Cheyenne live on in their other villages");
            // a people of one village: Zuni
            player(s).teleportTo(s.overworld(), ZX, -50, Z - 50, 0, 20);
        })));
        st.add(step(1460, (mc, s) -> s.execute(() -> {
            log("conquest: zuni " + dev.octocraft.world.Tribes.foundNow(s, "zuni", ZX, Z));
            var w = dev.octocraft.world.OctoWorldData.get(s).state;
            var zuni = dev.octocraft.world.Tribes.nationId("zuni");
            w.setRelation(ids[0], zuni, dev.octocraft.world.Relation.WAR);
            TownRecord v = OctoWorld.get(s).towns().stream().filter(t -> zuni.equals(t.nation())).findFirst().orElse(null);
            if (v == null) { check.accept(false, "the Zuni village stands"); return; }
            var d = new dev.octocraft.war.Division(java.util.UUID.randomUUID(), ids[0], townNamed(s, "Bondholm").id(), "", "2nd Column",
                    List.of("cavalry", "cavalry"), 120, 0);
            d.placed = true; d.returnIdle = false;
            d.x = v.centre().getX() + 0.5;
            d.z = v.centre().getZ() + 0.5;
            w.divisions.add(d);
            ids[2] = d.id;
            player(s).teleportTo(s.overworld(), HOME + 0.5, -50, Z - 40, 0, 20);
        })));
        st.add(step(2500, (mc, s) -> s.execute(() -> {
            var w = dev.octocraft.world.OctoWorldData.get(s).state;
            var zuni = dev.octocraft.world.Tribes.nationId("zuni");
            var d = w.divisions.stream().filter(x -> x.id.equals(ids[2])).findFirst().orElse(null);
            check.accept(!w.nations.containsKey(zuni), "the Zuni are gone with their last village");
            log("conquest: cavalry column against spears: " + (d == null ? "-" : d.men + " of 120 men left, " + d.captives + " captives"));
            dev.octocraft.world.Tribes.OCCUPY_SECONDS = 120;
            dev.octocraft.world.Tribes.SKIRMISH_SECONDS = 20;
            log("conquest: " + (ok[0] ? "PASS" : "FAIL"));
            dev.octocraft.world.OctoWorldData.get(s).setDirty();
        })));
        return st;
    }

    /**
     * native states: an Indian princely city (Agra of the Doab) built in the Indian civilised style with its bazaar and
     * the Taj Mahal, natives holding no landmark bonus; the lazy founding rule (nothing far from players, one village a
     * round); conquest handing the buildings over and the taker gaining the Taj; save and load of town and nation
     */
    private static List<Step> nativeStatesSteps() {
        List<Step> st = new ArrayList<>();
        final int X = 452000, Z = 0;
        boolean[] ok = {true};
        int[] counts = new int[2];
        java.util.UUID[] me = new java.util.UUID[1];
        java.util.Map<String, dev.octocraft.world.Nation.Landmark> kept = new java.util.LinkedHashMap<>();
        java.util.function.BiConsumer<Boolean, String> check = (good, what) -> {
            log("nativestates: " + (good ? "ok " : "WRONG ") + what);
            if (!good) ok[0] = false;
        };
        st.add(step(0, (mc, s) -> s.execute(() -> {
            command(s, "gamemode creative");
            command(s, "time set noon");
            command(s, "weather clear");
            player(s).teleportTo(s.overworld(), X, -40, Z - 70, 0, 30);
        })));
        st.add(step(60, (mc, s) -> s.execute(() -> log("nativestates: doab " + dev.octocraft.world.Tribes.foundNow(s, "doab", X, Z)))));
        st.add(step(120, (mc, s) -> s.execute(() -> {
            var w = dev.octocraft.world.OctoWorldData.get(s).state;
            var doab = dev.octocraft.world.Tribes.nationId("doab");
            TownRecord agra = townNamed(s, "Agra");
            check.accept(agra != null && doab.equals(agra.nation()), "Agra stands as a town of the Doab");
            if (agra == null) return;
            TownState ts = TownData.get(s).state(agra.id());
            var n = w.nations.get(doab);
            check.accept(n != null && "native_princely".equals(n.culture) && dev.octocraft.world.Tribes.isTribe(n),
                    "the Doab is a native state (" + (n == null ? "-" : n.culture) + ")");
            check.accept("indian".equals(ts.style), "it builds in the Indian style (" + ts.style + ")");
            java.util.Map<String, Integer> types = new java.util.TreeMap<>();
            for (PlacedBuilding b : ts.buildings) types.merge(b.type.getPath(), 1, Integer::sum);
            log("nativestates: Agra's buildings " + types + ", tier " + agra.tier());
            check.accept(types.containsKey("bazaar"), "it has its bazaar");
            check.accept(types.containsKey("taj_mahal"), "Agra has the Taj Mahal");
            check.accept(types.containsKey("church"), "a city has its temple");
            check.accept(types.getOrDefault("workers_housing", 0) >= 6, "a city of houses (" + types.getOrDefault("workers_housing", 0) + ")");
            check.accept(ts.buildings.stream().allMatch(b -> b.complete && "indian".equals(b.style)),
                    "every building finished, in the Indian (civilised) style, no native huts");
            check.accept(n != null && n.landmarks.isEmpty(), "natives hold no landmark bonus for the Taj");
            // lazy founding: nothing far from a player; one village a round near one
            var far = dev.octocraft.world.Tribes.lazyRound(s, "doab", false);
            var near = dev.octocraft.world.Tribes.lazyRound(s, "doab", true);
            check.accept(far.isEmpty(), "no player near: no village is built (" + far + ")");
            check.accept(near.size() == dev.octocraft.world.Tribes.FOUND_PER_ROUND,
                    "players at every village: " + dev.octocraft.world.Tribes.FOUND_PER_ROUND + " a round (" + near + ")");
            counts[0] = (int) OctoWorld.get(s).towns().stream().filter(t -> dev.octocraft.world.Tribes.keyOf(t.nation()) != null).count();
            // save and load: the town's style and buildings, the nation's culture
            TownState back = TownState.load(ts.save());
            check.accept("indian".equals(back.style) && back.buildings.size() == ts.buildings.size()
                    && back.buildings.stream().anyMatch(b -> b.type.getPath().equals("taj_mahal") && "indian".equals(b.style)),
                    "the town saves and loads with its style and buildings");
            var w2 = dev.octocraft.world.WorldSnapshot.fromTag(w.toTag());
            check.accept(w2.nations.get(doab) != null && "native_princely".equals(w2.nations.get(doab).culture), "the native state saves and loads");
            var bytes = new java.io.ByteArrayOutputStream();
            try { net.minecraft.nbt.NbtIo.write(w.toTag(), new java.io.DataOutputStream(bytes)); } catch (java.io.IOException e) { throw new RuntimeException(e); }
            check.accept(bytes.size() < 1_000_000, "the synced state with every people stays under 1 MiB (" + bytes.size() + " bytes, "
                    + w.nations.size() + " nations)");
        })));
        st.add(step(200, (mc, s) -> shot(mc, "oc_nativestates_agra")));
        st.add(step(500, (mc, s) -> s.execute(() -> {
            // a dozen founding rounds passed with the player here, far from every village on the map
            int now = (int) OctoWorld.get(s).towns().stream().filter(t -> dev.octocraft.world.Tribes.keyOf(t.nation()) != null).count();
            check.accept(now == counts[0], "lazy: no village built while no player is near one (" + counts[0] + " -> " + now + ")");
            // conquest: the village falls to my nation, its buildings stay; I take over the council house
            var w = dev.octocraft.world.OctoWorldData.get(s).state;
            ServerPlayer p = player(s);
            var n = w.nationOf(p.getUUID());
            if (n == null) {
                n = new dev.octocraft.world.Nation(java.util.UUID.randomUUID(), "Native States Test", 0x3355AA, p.getUUID());
                n.culture = "british";
                w.nations.put(n.id, n);
            }
            me[0] = n.id;
            kept.putAll(n.landmarks);                                 // an earlier test's landmark: set aside for this one
            n.landmarks.clear();
            TownRecord agra = townNamed(s, "Agra");
            if (agra == null) { check.accept(false, "Agra stands"); return; }
            int before = TownData.get(s).state(agra.id()).buildings.size();
            check.accept(dev.octocraft.world.Tribes.conquerNow(s, "doab", "Agra", n.id), "Agra is conquered");
            agra = townNamed(s, "Agra");
            TownState ts = TownData.get(s).state(agra.id());
            check.accept(agra.nation() == null, "its council house stands empty");
            check.accept(ts.buildings.size() == before, "every building stands after the conquest (" + before + " -> " + ts.buildings.size() + ")");
            OctoWorld.get(s).setNation(s, agra, n.id);
            dev.octocraft.world.SettlementService.tookOver(p, agra);
            agra = townNamed(s, "Agra");
            ts = TownData.get(s).state(agra.id());
            check.accept(n.id.equals(agra.nation()), "Agra is ours");
            check.accept(ts.buildings.size() == before && ts.buildings.stream().anyMatch(b -> b.type.getPath().equals("taj_mahal") && "indian".equals(b.style)),
                    "the Taj Mahal and the bazaar are ours as they stand (style " + ts.style + " for new building)");
            check.accept(n.landmarks.containsKey("octocraft:taj_mahal"), "the taker holds the Taj Mahal as its landmark (" + n.landmarks.keySet() + ")");
            var w2 = dev.octocraft.world.WorldSnapshot.fromTag(w.toTag());
            check.accept(w2.nations.get(n.id).landmarks.containsKey("octocraft:taj_mahal"), "the landmark saves and loads");
        })));
        st.add(step(560, (mc, s) -> s.execute(() -> {
            var w = dev.octocraft.world.OctoWorldData.get(s).state;
            var n = me[0] == null ? null : w.nations.get(me[0]);
            if (n != null) { n.landmarks.remove("octocraft:taj_mahal"); n.landmarks.putAll(kept); }
            log("nativestates: " + (ok[0] ? "PASS" : "FAIL"));
            dev.octocraft.world.OctoWorldData.get(s).setDirty();
        })));
        return st;
    }

    /** a village founded on rough wooded hills (like the Earth map's): nothing may float, nothing may be buried */
    private static List<Step> tribeSlopeSteps() {
        List<Step> st = new ArrayList<>();
        final int X = 600000, Z = 0, R = 110;
        String[] peoples = {"maasai", "lakota"};
        st.add(step(0, (mc, s) -> s.execute(() -> {
            command(s, "gamemode creative");
            command(s, "time set noon");
            command(s, "weather clear");
            player(s).teleportTo(s.overworld(), X, 40, Z - 60, 0, 30);
        })));
        for (int k = 0; k < peoples.length; k++) {
            int cx = X + k * 400, t0 = 40 + k * 400, kk = k;
            st.add(step(t0, (mc, s) -> s.execute(() -> player(s).teleportTo(s.overworld(), cx, 40, Z - 60, 0, 30))));
            st.add(step(t0 + 40, (mc, s) -> s.execute(() -> {           // the hills: rolling up to ~22 blocks, oaks about
                var lvl = s.overworld();
                var stone = net.minecraft.world.level.block.Blocks.STONE.defaultBlockState();
                var dirt = net.minecraft.world.level.block.Blocks.DIRT.defaultBlockState();
                var grass = net.minecraft.world.level.block.Blocks.GRASS_BLOCK.defaultBlockState();
                var log = net.minecraft.world.level.block.Blocks.OAK_LOG.defaultBlockState();
                var leaves = net.minecraft.world.level.block.Blocks.OAK_LEAVES.defaultBlockState()
                        .setValue(net.minecraft.world.level.block.LeavesBlock.PERSISTENT, true);
                for (int dx = -R; dx <= R; dx++)
                    for (int dz = -R; dz <= R; dz++) {
                        int h = -60 + (int) Math.round(11 + 7 * Math.sin((dx + kk * 17) / 19.0) + 5 * Math.cos(dz / 23.0) + 3 * Math.sin((dx + dz) / 9.0));
                        for (int y = -61; y <= h + 30; y++) {
                            BlockPos q = new BlockPos(cx + dx, y, Z + dz);
                            lvl.setBlock(q, y < h - 3 ? stone : y < h ? dirt : y == h ? grass : net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 2);
                        }
                        if (Math.floorMod(dx * 31 + dz * 17, 97) == 0) {          // a scatter of trees
                            for (int y = 1; y <= 5; y++) lvl.setBlock(new BlockPos(cx + dx, h + y, Z + dz), log, 2);
                            for (int ax = -2; ax <= 2; ax++) for (int az = -2; az <= 2; az++) for (int ay = 4; ay <= 6; ay++) {
                                BlockPos q = new BlockPos(cx + dx + ax, h + ay, Z + dz + az);
                                if (lvl.getBlockState(q).isAir()) lvl.setBlock(q, leaves, 2);
                            }
                        }
                    }
                log("tribeslope: hills built round " + cx + "," + Z);
            })));
            st.add(step(t0 + 120, (mc, s) -> s.execute(() ->
                    log("tribeslope: " + peoples[kk] + " " + dev.octocraft.world.Tribes.foundNow(s, peoples[kk], cx, Z)))));
            st.add(step(t0 + 160, (mc, s) -> s.execute(() -> {
                var lvl = s.overworld();
                int floating = 0, buried = 0, cells = 0, buildings = 0;
                for (TownRecord t : OctoWorld.get(s).towns()) {
                    if (Math.abs(t.centre().getX() - cx) > 300 || Math.abs(t.centre().getZ() - Z) > 300) continue;
                    for (PlacedBuilding b : TownData.get(s).state(t.id()).buildings) {
                        var e = BuildingTypes.get(b.type);
                        if (e.isEmpty()) continue;
                        var tpl = b.template(e.get());
                        var box = tpl.box(b.origin, b.rotation);
                        buildings++;
                        for (int i = 0; i < tpl.sizeX * tpl.sizeZ; i++) {
                            if (tpl.states[i].isAir()) continue;
                            BlockPos foot = tpl.worldPos(i, b.origin, b.rotation);
                            cells++;
                            if (lvl.getBlockState(foot.below()).isAir()) floating++;
                        }
                        // buried: natural terrain inside the box above the floor where the template has air
                        for (int i = tpl.sizeX * tpl.sizeZ; i < tpl.steps(); i++) {
                            if (!tpl.states[i].isAir()) continue;
                            if (TownService.natural(lvl.getBlockState(tpl.worldPos(i, b.origin, b.rotation)))
                                    && !lvl.getBlockState(tpl.worldPos(i, b.origin, b.rotation)).canBeReplaced()) buried++;
                        }
                    }
                }
                log("tribeslope: " + peoples[kk] + ": " + buildings + " buildings, foundation cells " + cells + ", floating " + floating
                        + ", terrain left inside " + buried + (buildings >= 4 && floating == 0 && buried == 0 ? " PASS" : " FAIL"));
                TownRecord near = null;
                for (TownRecord t : OctoWorld.get(s).towns())
                    if (near == null || t.centre().distSqr(new BlockPos(cx, t.centre().getY(), Z)) < near.centre().distSqr(new BlockPos(cx, near.centre().getY(), Z))) near = t;
                if (near != null) player(s).teleportTo(s.overworld(), near.centre().getX() + 0.5, near.centre().getY() + 28, near.centre().getZ() - 46, 0, 32);
            })));
            st.add(step(t0 + 260, (mc, s) -> shot(mc, "oc_tribeslope_" + peoples[kk])));
        }
        return st;
    }

    private static List<Step> navyLookSteps() {
        List<Step> st = new ArrayList<>();
        final int X = 310000, Z = 0;
        String[][] rows = {
                {"ship_ironclad", "british", "german", "japanese", "french", "south_american"},
                {"ship_man_of_war", "italian", "russian", "swedish", "ottoman", "spanish"},
                {"ship_clipper", "american", "austrian", "chinese", "dutch", "indian"}};
        st.add(step(0, (mc, s) -> s.execute(() -> {
            command(s, "gamemode creative");
            command(s, "time set noon");
            command(s, "weather clear");
            player(s).teleportTo(s.overworld(), X, -40, Z - 60, 0, 20);
        })));
        st.add(step(60, (mc, s) -> s.execute(() -> {
            for (int x = X - 220; x < X + 260; x += 64)
                for (int z = Z - 40; z < Z + 200; z += 64)
                    command(s, "fill " + x + " -63 " + z + " " + (x + 63) + " -61 " + (z + 63) + " water");
        })));
        st.add(step(120, (mc, s) -> s.execute(() -> {
            ServerPlayer p = player(s);
            for (int r = 0; r < rows.length; r++) {
                String m = rows[r][0];
                float L = dev.octocraft.vehicle.VehicleSizes.get(m).length();
                for (int c = 1; c < rows[r].length; c++) {
                    double x = X - 200 + (c - 1) * (L + 8), z = Z + 10 + r * 55;
                    p.teleportTo(s.overworld(), x, -55, z - 20, 0, 0);
                    dev.octocraft.vehicle.Convoys.testUnit(p, m);
                    var v = newest(p.serverLevel(), m);
                    if (v == null) { log("navylooks: FAIL no " + m); continue; }
                    v.setSkin(rows[r][c]);
                    v.moveTo(x, v.getY(), z, 90, 0);
                }
            }
            // a ship launched for the player's own nation takes the nation's culture
            var w = dev.octocraft.world.OctoWorldData.get(s).state;
            var mine = w.nationOf(p.getUUID());
            if (mine == null) {                                  // the test player founds a (French) nation
                mine = new dev.octocraft.world.Nation(java.util.UUID.randomUUID(), "Navy Test", 0x3355AA, p.getUUID());
                w.nations.put(mine.id, mine);
            }
            mine.culture = "french";
            p.teleportTo(s.overworld(), X + 200, -55, Z + 150, 0, 0);
            log("navylooks: own destroyer launched " + dev.octocraft.vehicle.Convoys.testUnit(p, "ship_man_of_war"));
        })));
        st.add(step(200, (mc, s) -> s.execute(() -> {
            ServerPlayer p = player(s);
            dev.octocraft.vehicle.VehicleEntity own = null;
            for (var e : p.serverLevel().getAllEntities())
                if (e instanceof dev.octocraft.vehicle.VehicleEntity v && v.model().equals("ship_man_of_war")
                        && (own == null || v.distanceToSqr(p) < own.distanceToSqr(p))) own = v;
            pass("navylooks", own != null && own.skin().equals("french"), "own destroyer skin '" + (own == null ? "none" : own.skin())
                    + "' (nation culture 'french') at " + (own == null ? "" : own.blockPosition()));
            p.teleportTo(s.overworld(), X - 120, -38, Z - 50, -20, 22);
        })));
        st.add(step(260, (mc, s) -> shot(mc, "oc_navylooks_a")));
        st.add(step(270, (mc, s) -> s.execute(() -> player(s).teleportTo(s.overworld(), X + 60, -45, Z + 165, 160, 18))));
        st.add(step(340, (mc, s) -> shot(mc, "oc_navylooks_b")));
        st.add(step(350, (mc, s) -> {}));
        return st;
    }

    private static List<Step> repairSteps() {
        List<Step> st = new ArrayList<>();
        BlockPos at = new BlockPos(230000, -60, 230000);
        java.util.UUID[] town = new java.util.UUID[1];
        BlockPos[] hit = new BlockPos[1];
        long[] solid = new long[1];
        st.add(step(0, (mc, s) -> s.execute(() -> {
            command(s, "gamemode creative");
            command(s, "time set noon");
            player(s).teleportTo(s.overworld(), at.getX() - 30, -50, at.getZ() - 30, -45, 25);
        })));
        st.add(step(40, (mc, s) -> s.execute(() -> {
            TownRecord t = testCity(s, at, "Mendham", false, "armoury", "workers_housing", "workers_housing", "workers_housing");
            town[0] = t.id();
            TownState ts = TownData.get(s).state(t.id());
            ts.population = 30;
            for (String k : new String[] {"minecraft:oak_planks", "minecraft:cobblestone", "minecraft:stone_bricks", "minecraft:bricks",
                    "minecraft:glass", "octocraft:steel", "minecraft:iron_ingot", "minecraft:oak_log", "minecraft:stone"})
                ts.stockpile.merge(k, 300, Integer::sum);
            TownService.recompute(ts);
            for (PlacedBuilding b : ts.buildings) if (b.type.getPath().equals("armoury")) hit[0] = b.origin;
            player(s).teleportTo(s.overworld(), hit[0].getX() - 25, -45, hit[0].getZ() - 25, -45, 30);
        })));
        st.add(step(100, (mc, s) -> s.execute(() -> {
            solid[0] = solidAround(s.overworld(), hit[0]);
            blast(s.overworld(), hit[0]);
        })));
        st.add(step(140, (mc, s) -> shot(mc, "oc_repair_damaged")));
        for (int t = 200; t <= 4000; t += 200) {
            final int tt = t;
            st.add(step(t, (mc, s) -> s.execute(() -> {
                TownState ts = TownData.get(s).state(town[0]);
                for (PlacedBuilding b : ts.buildings) {
                    if (!b.type.getPath().equals("armoury")) continue;
                    var e = BuildingTypes.get(b.type).orElseThrow();
                    log(String.format("repair: %d s damage %d repaired %d missing now %d status '%s' builders %d onSite %s paid %s",
                            tt / 20, b.damage, b.repaired, TownService.missing(s.overworld(), b, e), b.status,
                            ts.workers(dev.octocraft.town.Labour.build(b.id)), b.onSite, b.repairPaid)
                            + " | fetching " + ts.fetching.get(b.id)
                            + " pop " + ts.population + " store " + ts.total() + "/" + ts.stats.storage + " glass " + ts.stockpile.get("minecraft:glass"));
                    if (tt == 4000) log("repair: " + (b.damage == 0 && TownService.missing(s.overworld(), b, e) == 0 ? "PASS" : "FAIL"));
                }
            })));
        }
        st.add(step(4010, (mc, s) -> shot(mc, "oc_repair_done")));
        st.add(step(4030, (mc, s) -> {}));
        return st;
    }

    /**
     * 0.2.8: one nation, two towns 50 chunks apart. From the first town's eagle view the camera flies (sites list,
     * no teleport) to the second; the server sends the chunks there, the view plans the second town, and a
     * building placed there is that town's. Back home, the view returns to the player's chunks. Also: the food rate.
     */
    private static List<Step> nationViewSteps() {
        List<Step> st = new ArrayList<>();
        BlockPos a = new BlockPos(300000, 0, 300000), b = new BlockPos(300800, 0, 300000);
        java.util.UUID[] town = new java.util.UUID[2];
        BlockPos[] c = new BlockPos[2];
        int[] before = new int[2];
        st.add(step(0, (mc, s) -> s.execute(() -> {
            command(s, "time set noon");
            foundTestTown(s, a, "american", "Homeford");
            foundTestTown(s, b, "british", "Farbrook");
            TownRecord ta = townNamed(s, "Homeford"), tb = townNamed(s, "Farbrook");
            town[0] = ta.id();
            town[1] = tb.id();
            c[0] = ta.centre();
            c[1] = tb.centre();
            log("nationview: Homeford nation " + ta.nation() + ", Farbrook nation " + tb.nation() + " -> same " + java.util.Objects.equals(ta.nation(), tb.nation())
                    + ", apart " + (int) Math.sqrt(ta.centre().distSqr(tb.centre())) + " blocks");
            // a camp of Farbrook's out in the country: a site for the list
            ServerPlayer p = player(s);
            for (int[] off : new int[][]{{40, 0}, {0, 40}, {-40, 0}, {0, -40}}) {
                var err = TownService.placeBuilding(p, tb.id(), Octocraft.id("camp"), 0, tb.centre().offset(off[0], 0, off[1]).atY(
                        dev.octocraft.town.Ground.groundY(s.overworld(), tb.centre().getX() + off[0], tb.centre().getZ() + off[1]) + 1), net.minecraft.world.level.block.Rotation.NONE);
                log("nationview: Farbrook camp at " + off[0] + "," + off[1] + " -> " + str(err));
                if (err == null) break;
            }
            // food: 40 people, 400 bread
            TownState sa = TownData.get(s).state(ta.id());
            sa.population = 40;
            sa.hunger = 0;
            sa.stockpile.put("minecraft:bread", 400);
            TownService.recompute(sa);
            before[0] = sa.stats.food;
            p.teleportTo(s.overworld(), c[0].getX() + 0.5, c[0].getY() + 20, c[0].getZ() + 20.5, 180f, 30f);
        })));
        st.add(step(160, (mc, s) -> log("nationview: open eagle view: " + OctocraftClient.openTownView(mc) + ", planning Homeford "
                + town[0].equals(mode().townId()) + ", view distance " + mc.options.getEffectiveRenderDistance())));
        st.add(step(200, (mc, s) -> shot(mc, "oc_nation_home")));
        st.add(step(220, (mc, s) -> {
            var sites = mode().sites();
            log("nationview: sites list " + sites.stream().map(x -> x.name() + "@" + x.town().name() + " r" + x.rank()).toList());
            var far = sites.stream().filter(x -> x.town().id().equals(town[1])).findFirst();
            if (far.isPresent()) {
                mode().flyTo(far.get());
                log("nationview: fly to " + far.get().name() + " of Farbrook");
            } else {
                TopDownCamera.INSTANCE.focusOn(c[1].getX() + 0.5, c[1].getZ() + 0.5);
                log("nationview: no Farbrook site listed; flying to its centre");
            }
        }));
        st.add(step(520, (mc, s) -> {
            var cam = TopDownCamera.INSTANCE;
            BlockPos fc = c[1];
            boolean chunk = mc.level.hasChunk(fc.getX() >> 4, fc.getZ() >> 4);
            s.execute(() -> log("nationview: server sends the chunks around " + dev.octocraft.world.EagleView.centre(player(s))));
            log("nationview: far " + cam.farView() + ", planning Farbrook " + town[1].equals(mode().townId()) + ", Farbrook chunk on the client " + chunk
                    + ", player still at " + mc.player.blockPosition());
        }));
        st.add(step(540, (mc, s) -> shot(mc, "oc_nation_far")));
        int[] count = new int[1];
        int[][] offs = {{22, 22}, {-22, 22}, {22, -22}, {-24, -24}};
        for (int i = 0; i < offs.length; i++) {
            final int[] off = offs[i];
            st.add(step(560 + i * 60, (mc, s) -> {
                TownState sb = dev.octocraft.client.ClientTowns.state(town[1]);
                if (i0(count) > 0 || sb == null) return;
                if (count[0] == 0) count[0] = -sb.buildings.size();
                aim(mc, c[1].offset(off[0], 0, off[1]), Octocraft.id("park"));
            }));
            st.add(step(580 + i * 60, (mc, s) -> {
                if (count[0] > 0) return;
                clickCentre(mc);
            }));
            st.add(step(610 + i * 60, (mc, s) -> {
                TownState sb = dev.octocraft.client.ClientTowns.state(town[1]);
                if (count[0] > 0 || sb == null) return;
                if (sb.buildings.size() > -count[0]) count[0] = sb.buildings.size();
                log("nationview: placing a park in Farbrook at " + off[0] + "," + off[1] + ": Farbrook buildings " + sb.buildings.size());
            }));
        }
        st.add(step(820, (mc, s) -> s.execute(() -> {
            TownState sb = TownData.get(s).state(town[1]);
            boolean park = sb.buildings.stream().anyMatch(x -> x.type.equals(Octocraft.id("park")) && !x.complete);
            log("nationview: a park queued in Farbrook from the far view " + park + " -> " + (park ? "PASS" : "FAIL"));
        })));
        st.add(step(830, (mc, s) -> {
            mode().select(null);
            mode().debugCursor = null;
            TopDownCamera.INSTANCE.focusOn(c[0].getX() + 0.5, c[0].getZ() + 0.5);
        }));
        st.add(step(1000, (mc, s) -> log("nationview: back home: far " + TopDownCamera.INSTANCE.farView() + ", planning Homeford "
                + town[0].equals(mode().townId()) + ", home chunk on the client " + mc.level.hasChunk(c[0].getX() >> 4, c[0].getZ() >> 4))));
        st.add(step(1010, (mc, s) -> TopDownCamera.INSTANCE.exit()));
        st.add(step(1060, (mc, s) -> s.execute(() -> {
            ServerPlayer p = player(s);
            boolean clear = dev.octocraft.world.EagleView.centre(p) == null;
            var v = p.getChunkTrackingView();
            boolean home = v instanceof net.minecraft.server.level.ChunkTrackingView.Positioned pp && pp.center().equals(p.chunkPosition());
            log("nationview: after closing: server view cleared " + clear + ", chunks centred on the player " + home + " -> " + (clear && home ? "PASS" : "FAIL"));
        })));
        // food after a minute (1200 ticks from step 0)
        st.add(step(1260, (mc, s) -> s.execute(() -> {
            TownState sa = TownData.get(s).state(town[0]);
            TownService.recompute(sa);
            int now = sa.stats.food;
            log(String.format("food: rate %.3f a person a minute (config %.2f x 0.2), 40 people -> %d/min shown; food units %d -> %d in ~63 s, hunger %.2f",
                    dev.octocraft.town.Food.rate(), dev.octocraft.OctoConfig.FOOD_CONSUMPTION.get(), sa.stats.foodPerMinute, before[0], now, sa.hunger));
        })));
        return st;
    }

    private static int i0(int[] a) { return a[0]; }

    /**
     * 0.2.8: a farm and a mill out on the nation's land beyond the town's limits: placed, worked by the town's people,
     * their wheat and cloth hauled into the town's stockpile; a house there is refused.
     */
    private static List<Step> ruralSteps() {
        List<Step> st = new ArrayList<>();
        BlockPos at = new BlockPos(360000, 0, 360000);
        java.util.UUID[] town = new java.util.UUID[1];
        int[] ids = {-1, -1};
        boolean[] out = {true, true};
        int[] before = new int[2];
        st.add(step(0, (mc, s) -> s.execute(() -> {
            command(s, "time set noon");
            ServerPlayer p = player(s);
            var ws = dev.octocraft.world.OctoWorldData.get(s).state;
            if (ws.nationOf(p.getUUID()) == null) dev.octocraft.world.TerritoryService.createNation(p, "Fieldmark", 0x60A040, "british");
            foundTestTown(s, at, "british", "Ploughby");
            TownRecord t = townNamed(s, "Ploughby");
            town[0] = t.id();
            ChunkPos tc = new ChunkPos(t.centre());
            List<Long> req = new ArrayList<>();
            for (int cx = tc.x + 3; cx <= tc.x + 10; cx++)
                for (int cz = tc.z - 3; cz <= tc.z + 3; cz++) req.add(ChunkPos.asLong(cx, cz));
            dev.octocraft.world.TerritoryService.claim(p, req, true);
            ServerLevel level = s.overworld();
            command(s, "forceload add " + (tc.x + 3) * 16 + " " + (tc.z - 3) * 16 + " " + ((tc.x + 10) * 16 + 15) + " " + ((tc.z + 3) * 16 + 15));
            TownState ts = TownData.get(s).state(t.id());
            String[] types = {"farm", "mill"};
            int[][] spots = {{104, -10}, {104, 30}};          // beyond a settlement's 3-chunk land (0.3: claims tripled)
            for (int i = 0; i < 2; i++) {
                var e = BuildingTypes.get(Octocraft.id(types[i])).orElseThrow();
                int bx = t.centre().getX() + spots[i][0], bz = t.centre().getZ() + spots[i][1];
                BlockPos origin = e.template(ts.style, 0).originCentredOn(new BlockPos(bx, dev.octocraft.town.Ground.groundY(level, bx, bz) + 1, bz),
                        net.minecraft.world.level.block.Rotation.NONE);
                int id = ts.nextBuildingId;
                var err = TownService.placeBuilding(p, t.id(), Octocraft.id(types[i]), 0, origin, net.minecraft.world.level.block.Rotation.NONE);
                boolean outside = !t.claims(new ChunkPos(origin));
                out[i] = outside;
                log("rural: " + types[i] + " at " + spots[i][0] + "," + spots[i][1] + " from the centre, outside the town's limits " + outside + " -> "
                        + (err == null ? "placed" : err.getString()));
                if (err == null) ids[i] = id;
            }
            var house = BuildingTypes.get(Octocraft.id("timber_cottages")).orElseThrow();
            int hx = t.centre().getX() + 72, hz = t.centre().getZ() + 70;
            var herr = TownService.placeBuilding(p, t.id(), Octocraft.id("timber_cottages"), 0,
                    house.template(ts.style, 0).originCentredOn(new BlockPos(hx, dev.octocraft.town.Ground.groundY(level, hx, hz) + 1, hz),
                            net.minecraft.world.level.block.Rotation.NONE), net.minecraft.world.level.block.Rotation.NONE);
            log("rural: houses out there -> " + str(herr) + " -> " + (herr != null ? "PASS (refused)" : "FAIL (allowed)"));
            for (int[] off : new int[][]{{-20, -20}, {-20, 20}, {20, 20}, {20, -24}, {-30, 0}, {0, -30}})  // homes for the workforce
                log("rural: workers' housing in town -> " + str(TownService.placeBuilding(p, t.id(), Octocraft.id("workers_housing"), 0,
                        BuildingTypes.get(Octocraft.id("workers_housing")).orElseThrow().template(ts.style, 0).originCentredOn(
                                new BlockPos(t.centre().getX() + off[0], dev.octocraft.town.Ground.groundY(level, t.centre().getX() + off[0], t.centre().getZ() + off[1]) + 1,
                                        t.centre().getZ() + off[1]), net.minecraft.world.level.block.Rotation.NONE), net.minecraft.world.level.block.Rotation.NONE)));
            var far = TownService.ruralRange(t, BuildingTypes.get(Octocraft.id("farm")).orElseThrow(), t.centre().offset(5000, 0, 0));
            log("rural: a farm 5000 blocks out -> " + far);
            dev.octocraft.OctoConfig.REQUIRE_MATERIALS.set(false);     // built at once: the test is about working them
            fastForward(s, 20000);
            dev.octocraft.OctoConfig.REQUIRE_MATERIALS.set(true);
            TownService.recompute(ts);
            ts.population = Math.max(30, ts.stats.housing);
            ts.stockpile.replaceAll((k, v) -> Math.min(v, 40));      // the test town's oversized store left room for the harvest
            ts.stockpile.put("minecraft:white_wool", 300);
            ts.stockpile.remove("minecraft:wheat");
            ts.stockpile.remove("octocraft:cloth");
            if (ids[0] >= 0) log("rural: farm line -> " + str(TownService.setLine(p, t.id(), ids[0], 0, "wheat")));
            if (ids[1] >= 0) log("rural: mill line -> " + str(TownService.setLine(p, t.id(), ids[1], 0, "woollen_cloth")));
            for (int i = 0; i < 2; i++) {                             // fully staffed, already retooled: the test is about the flow
                if (ids[i] < 0) continue;
                ts.assigned.put("work:" + ids[i], i == 0 ? 6 : 8);
                ts.building(ids[i]).ifPresent(b -> b.lines.forEach(l -> l.efficiency = 1));
            }
            TownService.recompute(ts);
        })));
        for (int t = 600; t <= 4800; t += 600) {
            final int tt = t;
            st.add(step(t, (mc, s) -> s.execute(() -> {
                TownState ts = TownData.get(s).state(town[0]);
                StringBuilder b = new StringBuilder();
                for (int id : ids) {
                    var pb = ts.building(id).orElse(null);
                    if (pb == null) continue;
                    String job = ts.jobs.stream().filter(j -> j.key().contains(":" + id)).map(j -> j.key() + "=" + ts.workers(j.key())).findFirst().orElse("no job");
                    b.append(" | ").append(pb.type.getPath()).append(" complete ").append(pb.complete).append(" staffed ").append(pb.staffed)
                            .append(' ').append(job).append(" '").append(pb.status).append("'");
                }
                log("rural " + tt / 20 + " s: wheat " + ts.count(Items.WHEAT) + ", cloth " + ts.count(net.minecraft.core.registries.BuiltInRegistries.ITEM.get(Octocraft.id("cloth")))
                        + ", stored " + ts.total() + "/" + ts.stats.storage + b);
            })));
        }
        st.add(step(4810, (mc, s) -> s.execute(() -> {
            TownState ts = TownData.get(s).state(town[0]);
            int wheat = ts.count(Items.WHEAT), cloth = ts.count(net.minecraft.core.registries.BuiltInRegistries.ITEM.get(Octocraft.id("cloth")));
            boolean staffed = java.util.Arrays.stream(ids).allMatch(id -> id >= 0 && ts.building(id).map(b -> b.staffed > 0).orElse(false));
            log("rural: housing " + ts.stats.housing + " pop " + ts.population + ", staffed " + staffed + ", outside the town " + out[0] + "/" + out[1] + ", wheat in the stockpile " + wheat + ", cloth " + cloth + " -> "
                    + (staffed && out[0] && out[1] && wheat > 0 && cloth > 0 ? "PASS" : "FAIL"));
        })));
        st.add(step(4820, (mc, s) -> log("rural: open eagle view " + OctocraftClient.openTownView(mc))));
        st.add(step(4840, (mc, s) -> {
            var sites = mode().sites();
            log("rural: sites list " + sites.stream().map(x -> x.name() + " r" + x.rank()).toList());
            sites.stream().filter(x -> x.name().equals("Farm")).findFirst().ifPresent(x -> mode().flyTo(x));
        }));
        st.add(step(4900, (mc, s) -> shot(mc, "oc_rural_farm")));
        return st;
    }

    /**
     * 0.2.8: coastal water claims. A nation's coastal town; the sea east of it. Claiming a strip out to sea takes
     * the water within seaClaimDepth chunks of the coast (free of the claim cap) and refuses open sea further out;
     * a port then goes on the newly claimed water.
     */
    private static List<Step> seaClaimSteps() {
        List<Step> st = new ArrayList<>();
        BlockPos at = new BlockPos(340000, 0, 340000);
        BlockPos[] c = new BlockPos[1];
        st.add(step(0, (mc, s) -> s.execute(() -> {
            command(s, "time set noon");
            ServerPlayer p = player(s);
            var ws = dev.octocraft.world.OctoWorldData.get(s).state;
            if (ws.nationOf(p.getUUID()) == null) dev.octocraft.world.TerritoryService.createNation(p, "Seaborne", 0x3060C0, "british");
            log("seaclaim: nation " + (ws.nationOf(p.getUUID()) == null ? "none" : ws.nationOf(p.getUUID()).name));
            foundTestTown(s, at, "british", "Saltcove");
            TownRecord t = townNamed(s, "Saltcove");
            c[0] = t.centre();
            ServerLevel level = s.overworld();
            ChunkPos tc = new ChunkPos(t.centre());
            // the sea: every chunk from 3 east of the town's centre chunk outward, two blocks of water over an ocean biome
            // (kept loaded: an unloaded chunk's biome would come from the flat generator, not from what is set here)
            command(s, "forceload add " + (tc.x + 3) * 16 + " " + (tc.z - 5) * 16 + " " + ((tc.x + 10) * 16 + 15) + " " + ((tc.z + 5) * 16 + 15));
            for (int cx = tc.x + 3; cx <= tc.x + 10; cx++)
                for (int cz = tc.z - 5; cz <= tc.z + 5; cz++) {
                    level.getChunk(cx, cz);
                    int x0 = cx * 16, z0 = cz * 16;
                    for (int x = x0; x < x0 + 16; x++)
                        for (int z = z0; z < z0 + 16; z++) {
                            int g = dev.octocraft.town.Ground.groundY(level, x, z);
                            for (int y = g - 1; y <= g; y++)
                                level.setBlock(new BlockPos(x, y, z), net.minecraft.world.level.block.Blocks.WATER.defaultBlockState(), 2);
                            for (int y = g + 1; y <= g + 4; y++)
                                level.setBlock(new BlockPos(x, y, z), net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 2);
                        }
                    command(s, "fillbiome " + x0 + " -64 " + z0 + " " + (x0 + 15) + " 100 " + (z0 + 15) + " minecraft:ocean");
                }
        })));
        st.add(step(40, (mc, s) -> s.execute(() -> {
            ServerPlayer p = player(s);
            var ws = dev.octocraft.world.OctoWorldData.get(s).state;
            var n = ws.nationOf(p.getUUID());
            ServerLevel level = s.overworld();
            ChunkPos tc = new ChunkPos(c[0]);
            int capBefore = dev.octocraft.world.TerritoryService.landClaims(level, ws, n.id), allBefore = ws.claimCount(n.id);
            List<Long> req = new ArrayList<>();
            for (int cx = tc.x + 3; cx <= tc.x + 9; cx++)
                for (int cz = tc.z - 2; cz <= tc.z + 2; cz++) req.add(ChunkPos.asLong(cx, cz));
            log("seaclaim: depth " + dev.octocraft.world.Seas.depth() + ", chunk 3 east is open sea " + dev.octocraft.world.Seas.isOpenSea(level, tc.x + 3, tc.z));
            dev.octocraft.world.TerritoryService.claim(p, req, true);
            StringBuilder cols = new StringBuilder();
            boolean ok = true;
            for (int cx = tc.x + 3; cx <= tc.x + 9; cx++) {
                int got = 0;
                for (int cz = tc.z - 2; cz <= tc.z + 2; cz++) if (n.id.equals(ws.claims.get(ChunkPos.asLong(cx, cz)))) got++;
                cols.append(" +").append(cx - tc.x).append(':').append(got);
                boolean want = cx - tc.x <= 2 + dev.octocraft.world.Seas.depth();
                if (want != (got == 5)) ok = false;
            }
            int capAfter = dev.octocraft.world.TerritoryService.landClaims(level, ws, n.id), allAfter = ws.claimCount(n.id);
            log("seaclaim: claimed per column (chunks east of the centre: of 5)" + cols + "; claims " + allBefore + " -> " + allAfter
                    + ", counted to the cap " + capBefore + " -> " + capAfter + " -> " + (ok && capAfter == capBefore ? "PASS" : "FAIL"));
        })));
        st.add(step(60, (mc, s) -> s.execute(() -> {
            ServerPlayer p = player(s);
            ServerLevel level = s.overworld();
            TownRecord t = townNamed(s, "Saltcove");
            ChunkPos tc = new ChunkPos(c[0]);
            var e = BuildingTypes.get(Octocraft.id("port")).orElseThrow();
            var ts = TownData.get(s).state(t.id());
            String done = null;
            for (int dx : new int[]{56, 60, 64, 68, 72, 48, 52, 76, 80})
                for (net.minecraft.world.level.block.Rotation rot : net.minecraft.world.level.block.Rotation.values()) {
                    if (done != null) break;
                    int bx = (tc.x + 3) * 16 + dx - 48, bz = c[0].getZ();
                    BlockPos centre = new BlockPos(bx, dev.octocraft.town.Ground.groundY(level, bx, bz) + 1, bz);
                    BlockPos origin = e.template(ts.style, 0).originCentredOn(centre, rot);
                    var err = TownService.placeBuilding(p, t.id(), Octocraft.id("port"), 0, origin, rot);
                    if (err == null) {
                        var box = e.template(ts.style, 0).box(origin, rot);
                        boolean onSeaClaim = !t.claims(new ChunkPos(box.maxX() >> 4, box.minZ() >> 4)) || !t.claims(new ChunkPos(box.maxX() >> 4, box.maxZ() >> 4));
                        done = "at x " + (bx - (tc.x + 3) * 16) + " from the shore, " + rot + ", reaching chunk +" + ((box.maxX() >> 4) - tc.x)
                                + " (claimed water, outside the town's own land " + onSeaClaim + ")";
                    }
                }
            log("seaclaim: port on the claimed water " + (done == null ? "could not be placed -> FAIL" : done + " -> PASS"));
            p.teleportTo(level, c[0].getX() + 40, c[0].getY() + 60, c[0].getZ() + 60, 200f, 45f);
        })));
        st.add(step(120, (mc, s) -> {
            dev.octocraft.client.worldmap.WorldMapScreen.focus(c[0].getX() + 64, c[0].getZ(), 2.5);
            mc.setScreen(new dev.octocraft.client.worldmap.WorldMapScreen(null));
        }));
        st.add(step(220, (mc, s) -> shot(mc, "oc_sea_claims_map")));
        st.add(step(230, (mc, s) -> mc.setScreen(null)));
        st.add(step(300, (mc, s) -> shot(mc, "oc_sea_port")));
        return st;
    }

    /** 0.2.8: the jobs panel over bright snow at noon (readability), with construction, gathering and hauling jobs */
    private static List<Step> jobsUiSteps() {
        List<Step> st = new ArrayList<>();
        BlockPos at = new BlockPos(320000, 0, 320000);
        st.add(step(0, (mc, s) -> s.execute(() -> {
            command(s, "time set noon");
            foundTestTown(s, at, "british", "Snowfield");
            TownRecord t = townNamed(s, "Snowfield");
            ServerLevel level = s.overworld();
            BlockPos c = t.centre();
            for (int x = c.getX() - 90; x <= c.getX() + 90; x++)
                for (int z = c.getZ() - 90; z <= c.getZ() + 90; z++) {
                    BlockPos q = new BlockPos(x, dev.octocraft.town.Ground.groundY(level, x, z), z);
                    if (level.getBlockState(q).is(net.minecraft.world.level.block.Blocks.GRASS_BLOCK))
                        level.setBlock(q, net.minecraft.world.level.block.Blocks.SNOW_BLOCK.defaultBlockState(), 2);
                }
            TownState ts = TownData.get(s).state(t.id());
            ts.population = 30;
            for (int[] off : new int[][]{{24, 0}, {-24, 0}, {0, 26}})
                log("jobsui: park -> " + str(TownService.placeBuilding(player(s), t.id(), Octocraft.id("park"), 0,
                        c.offset(off[0], 0, off[1]).atY(dev.octocraft.town.Ground.groundY(level, c.getX() + off[0], c.getZ() + off[1]) + 1),
                        net.minecraft.world.level.block.Rotation.NONE)));
            TownService.recompute(ts);
            player(s).teleportTo(level, c.getX() + 0.5, c.getY() + 20, c.getZ() + 20.5, 180f, 30f);
        })));
        st.add(step(120, (mc, s) -> log("jobsui: open eagle view: " + OctocraftClient.openTownView(mc))));
        st.add(step(140, (mc, s) -> {
            mode().showJobsPanel();
            mode().debugCursor = new double[]{mc.getWindow().getGuiScaledWidth() - 60.0, 90.0};   // hovering a row's buttons
        }));
        st.add(step(200, (mc, s) -> shot(mc, "oc_jobs_panel")));
        return st;
    }

    /**
     * 0.2.8: the American town hall's front door is clear (a look from the street), the town's labourers clear
     * trees, level a lumpy field and dig a trench a block at a time, and sneaking breaks a whole ore vein and log.
     */
    private static List<Step> landworkSteps() {
        List<Step> st = new ArrayList<>();
        BlockPos at = new BlockPos(236000, 0, 236000);
        java.util.UUID[] town = new java.util.UUID[1];
        int[] ids = new int[3];
        BlockPos[] c = new BlockPos[1];
        st.add(step(0, (mc, s) -> s.execute(() -> {
            command(s, "time set noon");
            foundTestTown(s, at, "american", "Hopewell");
            TownRecord t = townNamed(s, "Hopewell");
            town[0] = t.id();
            c[0] = t.centre();
            TownState ts = TownData.get(s).state(t.id());
            for (PlacedBuilding b : ts.buildings)
                if (b.type.equals(BuildingTypes.TOWN_HALL)) {
                    var e = BuildingTypes.get(b.type).orElseThrow();
                    BlockPos door = dev.octocraft.citizen.CitizenEntity.frontDoor(b, b.template(e));
                    log("landwork: town hall origin " + b.origin + " rot " + b.rotation + " front door " + door);
                    player(s).teleportTo(s.overworld(), door.getX() + 0.5, door.getY() + 1, door.getZ() + 9.5, 180f, 8f);
                }
        })));
        st.add(step(60, (mc, s) -> shot(mc, "oc_land_townhall")));
        st.add(step(70, (mc, s) -> s.execute(() -> {
            ServerLevel level = s.overworld();
            TownState ts = TownData.get(s).state(town[0]);
            ts.population = 40;
            BlockPos o = c[0];
            int gx = o.getX() + 24, gz = o.getZ() - 6;
            // a grove to clear
            for (int i = 0; i < 6; i++) {
                int x = gx + (i % 3) * 4, z = gz + (i / 3) * 5;
                int y = dev.octocraft.town.Ground.groundY(level, x, z);
                level.setBlock(new BlockPos(x, y, z), net.minecraft.world.level.block.Blocks.GRASS_BLOCK.defaultBlockState(), 3);
                command(s, "place feature minecraft:oak " + x + " " + (y + 1) + " " + z);
            }
            // a lumpy field to level: mounds and pits
            int fx = o.getX() + 20, fz = o.getZ() + 4;
            int lvl = dev.octocraft.town.Ground.groundY(level, fx + 4, fz + 4);
            for (int x = fx; x < fx + 8; x++)
                for (int z = fz; z < fz + 8; z++) {
                    int h = ((x * 7 + z * 13) % 5) - 2;
                    for (int y = lvl - 4; y <= lvl + 4; y++)
                        level.setBlock(new BlockPos(x, y, z), y <= lvl + h ? net.minecraft.world.level.block.Blocks.DIRT.defaultBlockState()
                                : net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 3);
                }
            ids[0] = ts.nextBuildingId;
            log("landwork: clear -> " + str(TownService.placeEarthwork(player(s), town[0], 0, gx - 3, gz - 3, gx + 11, gz + 8, 0)));
            ids[1] = ts.nextBuildingId;
            log("landwork: level -> " + str(TownService.placeEarthwork(player(s), town[0], 1, fx, fz, fx + 7, fz + 7, lvl)));
            ids[2] = ts.nextBuildingId;
            log("landwork: trench -> " + str(TownService.placeEarthwork(player(s), town[0], 4, fx, fz + 10, fx + 9, fz + 11, 2)));
            for (int id : ids) ts.assigned.put(dev.octocraft.town.Labour.build(id), 4);
            TownService.recompute(ts);
            player(s).teleportTo(level, gx + 4, lvl + 26, gz + 40, 180f, 45f);
        })));
        st.add(step(110, (mc, s) -> shot(mc, "oc_land_before")));
        for (int t = 300; t <= 3600; t += 300) {
            final int tt = t;
            st.add(step(t, (mc, s) -> s.execute(() -> {
                TownState ts = TownData.get(s).state(town[0]);
                for (var w : ts.works)
                    log(String.format("landwork %d s: #%d %s step %d/%d moved %d workers %d '%s' complete %s", tt / 20, w.id, w.kind,
                            w.step, w.columns(), w.moved, ts.workers(dev.octocraft.town.Labour.build(w.id)), w.status, w.complete));
                log("landwork stock: logs " + ts.count(Items.OAK_LOG) + " cobble " + ts.count(Items.COBBLESTONE));
            })));
        }
        st.add(step(3610, (mc, s) -> s.execute(() -> {
            ServerLevel level = s.overworld();
            TownState ts = TownData.get(s).state(town[0]);
            int logs = 0, bumps = 0, trench = 0;
            for (var w : ts.works) {
                for (int i = 0; i < w.columns(); i++) {
                    BlockPos col = w.column(i);
                    int g = dev.octocraft.town.Ground.groundY(level, col.getX(), col.getZ());
                    int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING, col.getX(), col.getZ()) - 1;
                    if (w.kind == dev.octocraft.town.Earthwork.Kind.CLEAR)
                        for (int y = g + 1; y <= top; y++)
                            if (level.getBlockState(new BlockPos(col.getX(), y, col.getZ())).is(net.minecraft.tags.BlockTags.LOGS)) logs++;
                    if (w.kind == dev.octocraft.town.Earthwork.Kind.LEVEL && g != w.target) bumps++;
                    if (w.kind == dev.octocraft.town.Earthwork.Kind.TRENCH) trench += 1;
                }
            }
            boolean done = ts.works.stream().allMatch(w -> w.complete);
            log("landwork: logs left " + logs + ", level columns off " + bumps + ", all done " + done + " -> "
                    + (logs == 0 && bumps == 0 && done ? "PASS" : "FAIL"));
            player(s).teleportTo(level, c[0].getX() + 28, c[0].getY() + 26, c[0].getZ() + 34, 180f, 45f);
        })));
        st.add(step(3660, (mc, s) -> shot(mc, "oc_land_after")));
        // vein miner: a survival player sneaking with a pickaxe takes a whole vein, an axe a whole trunk
        st.add(step(3700, (mc, s) -> s.execute(() -> {
            ServerLevel level = s.overworld();
            ServerPlayer p = player(s);
            BlockPos v = c[0].offset(0, 0, 40);
            int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING, v.getX(), v.getZ()) + 3;
            for (int x = 0; x < 3; x++) for (int yy = 0; yy < 3; yy++) for (int z = 0; z < 3; z++)
                level.setBlock(new BlockPos(v.getX() + x, y + yy, v.getZ() + z), net.minecraft.world.level.block.Blocks.IRON_ORE.defaultBlockState(), 3);
            for (int k = 0; k < 6; k++)
                level.setBlock(new BlockPos(v.getX() + 6, y + k, v.getZ()), net.minecraft.world.level.block.Blocks.OAK_LOG.defaultBlockState(), 3);
            p.setGameMode(GameType.SURVIVAL);
            p.teleportTo(level, v.getX() + 1.5, y - 1, v.getZ() + 4.5, 180f, 0f);
            p.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_PICKAXE));
            p.setShiftKeyDown(true);
            int food = p.getFoodData().getFoodLevel();
            float sat = p.getFoodData().getSaturationLevel(), exh = p.getFoodData().getExhaustionLevel();
            p.gameMode.destroyBlock(new BlockPos(v.getX(), y, v.getZ()));
            s.tell(new net.minecraft.server.TickTask(s.getTickCount() + 3, () -> {
                int ore = 0;
                for (int x = 0; x < 3; x++) for (int yy = 0; yy < 3; yy++) for (int z = 0; z < 3; z++)
                    if (level.getBlockState(new BlockPos(v.getX() + x, y + yy, v.getZ() + z)).is(net.minecraft.world.level.block.Blocks.IRON_ORE)) ore++;
                int dmg = p.getMainHandItem().getDamageValue();
                log("veinminer: ore left " + ore + " of 27, pickaxe damage " + dmg + ", exhaustion " + exh + " -> "
                        + p.getFoodData().getExhaustionLevel() + " sat " + sat + " -> " + p.getFoodData().getSaturationLevel()
                        + " -> " + (ore == 0 && dmg >= 27 ? "PASS" : "FAIL"));
                p.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_AXE));
                p.gameMode.destroyBlock(new BlockPos(v.getX() + 6, y, v.getZ()));
                s.tell(new net.minecraft.server.TickTask(s.getTickCount() + 3, () -> {
                    int logs = 0;
                    for (int k = 0; k < 6; k++) if (level.getBlockState(new BlockPos(v.getX() + 6, y + k, v.getZ())).is(net.minecraft.tags.BlockTags.LOGS)) logs++;
                    log("veinminer: logs left " + logs + " of 6 -> " + (logs == 0 ? "PASS" : "FAIL"));
                    p.setShiftKeyDown(false);
                    p.setGameMode(GameType.CREATIVE);
                }));
            }));
        })));
        // water: a park's pond and a fishery's harbour built a block at a time stay in their basins
        PlacedBuilding[] wet = new PlacedBuilding[2];
        st.add(step(3770, (mc, s) -> s.execute(() -> {
            ServerLevel level = s.overworld();
            BlockPos o = c[0];
            String[] types = {"park", "fishery"};
            for (int i = 0; i < 2; i++) {
                var e = BuildingTypes.get(Octocraft.id(types[i])).orElseThrow();
                int x = o.getX() - 60 + i * 50, z = o.getZ() + 60;
                int y = dev.octocraft.town.Ground.groundY(level, x, z);
                wet[i] = new PlacedBuilding(900 + i, e.id(), new BlockPos(x, y, z), net.minecraft.world.level.block.Rotation.NONE, "american", 0);
                TownService.groundwork(level, wet[i].template(e), wet[i].origin, wet[i].rotation, null);
            }
            dev.octocraft.OctoConfig.REQUIRE_MATERIALS.set(false);
            player(s).teleportTo(level, o.getX() - 50, o.getY() + 30, o.getZ() + 95, 180f, 40f);
        })));
        for (int t = 3780; t < 4800; t += 2)
            st.add(step(t, (mc, s) -> s.execute(() -> {
                for (PlacedBuilding b : wet) {
                    var e = BuildingTypes.get(b.type).orElseThrow();
                    for (int k = 0; k < 4 && !b.complete; k++) TownService.buildStep(s.overworld(), TownData.get(s).state(town[0]), b, e);
                }
            })));
        st.add(step(5000, (mc, s) -> s.execute(() -> {
            dev.octocraft.OctoConfig.REQUIRE_MATERIALS.set(true);
            ServerLevel level = s.overworld();
            for (PlacedBuilding b : wet) {
                var e = BuildingTypes.get(b.type).orElseThrow();
                var tpl = b.template(e);
                var box = tpl.box(b.origin, b.rotation);
                int outside = 0, inside = 0, want = 0;
                for (int i = 0; i < tpl.steps(); i++) if (!tpl.worldState(i, b.rotation).getFluidState().isEmpty()) {
                    want++;
                    BlockPos q = tpl.worldPos(i, b.origin, b.rotation);
                    if (level.getFluidState(q).isEmpty() && want < 400)
                        log("water: " + b.type.getPath() + " dry at " + q.subtract(b.origin).toShortString() + ": template " + tpl.worldState(i, b.rotation) + ", world " + level.getBlockState(q));
                }
                for (int x = box.minX() - 8; x <= box.maxX() + 8; x++)
                    for (int z = box.minZ() - 8; z <= box.maxZ() + 8; z++)
                        for (int y = box.minY() - 3; y <= box.maxY(); y++) {
                            BlockPos q = new BlockPos(x, y, z);
                            if (level.getFluidState(q).isEmpty()) continue;
                            if (box.isInside(q)) inside++; else outside++;
                        }
                log("water: " + b.type.getPath() + " complete " + b.complete + " water blocks in template " + want + ", inside " + inside
                        + ", outside the footprint " + outside + " -> " + (b.complete && outside == 0 && inside >= want ? "PASS" : "FAIL"));
            }
        })));
        st.add(step(5010, (mc, s) -> shot(mc, "oc_water_after")));
        // the stockpile keeps a worn, enchanted, named tool as it was
        st.add(step(5030, (mc, s) -> s.execute(() -> {
            ServerLevel level = s.overworld();
            ServerPlayer p = player(s);
            TownState ts = TownData.get(s).state(town[0]);
            ItemStack pick = new ItemStack(Items.DIAMOND_PICKAXE);
            pick.setDamageValue(pick.getMaxDamage() - 1);
            pick.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME, net.minecraft.network.chat.Component.literal("Old Faithful"));
            var ench = level.registryAccess().registryOrThrow(net.minecraft.core.registries.Registries.ENCHANTMENT)
                    .getHolderOrThrow(net.minecraft.world.item.enchantment.Enchantments.EFFICIENCY);
            pick.enchant(ench, 3);
            ItemStack orig = pick.copy();
            var nearSite = dev.octocraft.logistics.Sites.near(s, c[0], 32);
            log("stockpile tool: free space " + ts.freeSpace() + " of " + ts.stats.storage + ", remote site near the centre " + (nearSite != null));
            if (ts.freeSpace() < 1) ts.stockpile.clear();      // the earlier steps may have filled the store
            int fit = TownService.deposit(level, c[0], pick, false);
            boolean keptOk = ts.kept.stream().anyMatch(k -> ItemStack.isSameItemSameComponents(k, orig));
            var round = TownState.load(ts.save());                   // the save keeps it too
            boolean saveOk = round.kept.stream().anyMatch(k -> ItemStack.isSameItemSameComponents(k, orig));
            int idx = -1;
            for (int i = 0; i < ts.kept.size(); i++) if (ItemStack.isSameItemSameComponents(ts.kept.get(i), orig)) idx = i;
            p.getInventory().clearContent();
            var err = TownService.withdraw(p, town[0], Items.DIAMOND_PICKAXE, -1 - idx);
            ItemStack back = p.getInventory().items.stream().filter(x -> x.is(Items.DIAMOND_PICKAXE)).findFirst().orElse(ItemStack.EMPTY);
            boolean same = ItemStack.isSameItemSameComponents(back, orig);
            log("stockpile tool: deposited " + fit + ", kept " + keptOk + ", survives save " + saveOk + ", withdraw " + str(err)
                    + ", back damage " + back.getDamageValue() + "/" + back.getMaxDamage() + " name " + back.getHoverName().getString()
                    + " -> " + (fit == 1 && keptOk && saveOk && same ? "PASS" : "FAIL"));
        })));
        // townspeople walk at the configured pace; a measured stroll
        double[] walk = new double[3];
        st.add(step(5050, (mc, s) -> s.execute(() -> {
            var level = s.overworld();
            var list = level.getEntitiesOfClass(dev.octocraft.citizen.CitizenEntity.class, new net.minecraft.world.phys.AABB(c[0]).inflate(200),
                    e -> !e.isCrew());
            if (list.isEmpty()) { log("citizen speed: no walkers"); return; }
            var ce = list.getFirst();
            ce.assign(null, null);
            double a = ce.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.MOVEMENT_SPEED);
            walk[0] = ce.getX(); walk[1] = ce.getZ();
            walk[2] = ce.getId();
            BlockPos far = ce.blockPosition().offset(30, 0, 0);
            ce.getNavigation().moveTo(far.getX() + 0.5, dev.octocraft.town.Ground.groundY(level, far.getX(), far.getZ()) + 1, far.getZ() + 0.5, 0.6);
            log(String.format("citizen speed: movement attribute %.3f (base 0.25 x brisk %.1f x citizenSpeed %.2f)", a, dev.octocraft.citizen.CitizenEntity.BRISK, dev.octocraft.OctoConfig.CITIZEN_SPEED.get()));
        })));
        st.add(step(5090, (mc, s) -> s.execute(() -> {
            if (s.overworld().getEntity((int) walk[2]) instanceof dev.octocraft.citizen.CitizenEntity ce) {
                double d = Math.hypot(ce.getX() - walk[0], ce.getZ() - walk[1]);
                log(String.format("citizen speed: walked %.1f blocks in 2 s = %.2f blocks/s (was ~%.2f at the old pace)", d, d / 2, d / 2 / dev.octocraft.OctoConfig.CITIZEN_SPEED.get() / dev.octocraft.citizen.CitizenEntity.BRISK));
            }
        })));
        st.add(step(5100, (mc, s) -> {}));
        return st;
    }

    private static String str(net.minecraft.network.chat.Component c) { return c == null ? "ok" : c.getString(); }

    /** a fleet low on coal lying off an ally's port coals from that town's stock (decided 2026-12-09) */
    private static List<Step> allyCoalSteps() {
        List<Step> st = new ArrayList<>();
        int X = 210000, Z = 210000;
        java.util.UUID[] fleet = new java.util.UUID[1];
        java.util.UUID[] allyTown = new java.util.UUID[1];
        st.add(step(0, (mc, s) -> s.execute(() -> {
            ServerPlayer p = player(s);
            var w = dev.octocraft.world.OctoWorldData.get(s).state;
            if (w.nationOf(p.getUUID()) == null) dev.octocraft.world.TerritoryService.createNation(p, "Coal Blue", 0x3B6FD9, "british");
            p.teleportTo(s.overworld(), X, -40, Z, 0, 20);
        })));
        st.add(step(40, (mc, s) -> s.execute(() -> {
            ServerPlayer p = player(s);
            var w = dev.octocraft.world.OctoWorldData.get(s).state;
            var blue = w.nationOf(p.getUUID());
            TownRecord home = testCity(s, new BlockPos(X, 0, Z + 3000), "Blue Home", false);
            TownRecord port = testCity(s, new BlockPos(X, 0, Z), "Ally Harbour", true, "port");
            var ally = new dev.octocraft.world.Nation(java.util.UUID.randomUUID(), "Coal Ally", 0x30A050, java.util.UUID.randomUUID());
            ally.culture = "ottoman";
            w.nations.put(ally.id, ally);
            w.setRelation(blue.id, ally.id, dev.octocraft.world.Relation.ALLIANCE);
            OctoWorld.get(s).setNation(s, port, ally.id);
            allyTown[0] = port.id();
            TownState ts = TownData.get(s).state(port.id());
            ts.stockpile.put("minecraft:coal", 5000);
            BlockPos q = dev.octocraft.logistics.LogisticsService.terminal(ts, Octocraft.id("port"));
            log("allycoal: ally port terminal " + q + " coal " + ts.stockpile.get("minecraft:coal"));
            var f = navyFleet(s, blue.id, "Thirsty Fleet", (q != null ? q.getX() : X) - 30.5, (q != null ? q.getZ() : Z) + 0.5,
                    // steamers: a sailing man-of-war burns no coal, so it would never coal (the test's point)
                    dev.octocraft.war.navy.ShipClass.IRONCLAD, dev.octocraft.war.navy.ShipClass.STEAM_CLIPPER);
            f.home = home.id();
            f.mission = dev.octocraft.war.navy.Fleet.Mission.HOLD;
            for (var sh : f.ships) sh.coal = sh.cls.bunker() * 0.2;
            fleet[0] = f.id;
        })));
        for (int t = 100; t <= 900; t += 200) {
            final int tt = t;
            st.add(step(t, (mc, s) -> s.execute(() -> {
                var w = dev.octocraft.world.OctoWorldData.get(s).state;
                var f = w.fleets.stream().filter(x -> x.id.equals(fleet[0])).findFirst().orElse(null);
                if (f == null) { log("allycoal: no fleet"); return; }
                int left = TownData.get(s).state(allyTown[0]).stockpile.getOrDefault("minecraft:coal", 0);
                log(String.format("allycoal: %d s fleet coal share %.2f status %s, ally town coal %d", tt / 20, f.coalShare(), f.status, left));
                if (tt == 900) log("allycoal: " + (f.coalShare() > 0.6 && left < 5000 ? "PASS" : "FAIL"));
            })));
        }
        st.add(step(920, (mc, s) -> {}));
        return st;
    }


    private static long solidAround(ServerLevel level, BlockPos c) {
        long n = 0;
        for (int x = -6; x <= 16; x++) for (int z = -6; z <= 16; z++) for (int y = -6; y <= 14; y++)
            if (!level.getBlockState(c.offset(x, y, z)).isAir()) n++;
        return n;
    }


    private static List<Step> uniformSteps() {
        List<Step> st = new ArrayList<>();
        String[] cs = java.util.Arrays.stream(dev.octocraft.world.Culture.values()).map(dev.octocraft.world.Culture::id)
                .toArray(String[]::new);
        double X = 27000.5, Z = 0.5;
        st.add(step(0, (mc, s) -> s.execute(() -> {
            command(s, "gamemode creative");
            command(s, "time set noon");
            command(s, "weather clear");
            command(s, "kill @e[type=!player]");
            ServerPlayer p = player(s);
            p.getInventory().clearContent();
            p.teleportTo(s.overworld(), X, -59, Z - 6, 0, 10);
        })));
        st.add(step(40, (mc, s) -> s.execute(() -> {
            var lvl = s.overworld();
            for (int i = 0; i < cs.length; i++) {
                var m = dev.octocraft.registry.ModEntities.SOLDIER.get().create(lvl);
                if (m == null) continue;
                var gun = new ItemStack(dev.octocraft.registry.ModItems.RIFLE.get());
                m.garrison(java.util.UUID.randomUUID(), "uniform_" + i, new net.minecraft.world.phys.Vec3(X + i * 1.6, -60, Z), 180,
                        cs[i], dev.octocraft.war.GunItem.Spec.RIFLE, gun);
                m.moveTo(X + i * 1.6, -60, Z, 180, 0);
                m.setYHeadRot(180);
                m.setYBodyRot(180);
                m.setNoAi(true);
                lvl.addFreshEntity(m);
            }
        })));
        for (int i = 0; i < cs.length; i++) {
            final int k = i;
            final double x = X + i * 1.6;
            st.add(step(80 + i * 30, (mc, s) -> s.execute(() -> player(s).teleportTo(s.overworld(), x + 0.9, -59.3, Z - 2.0, 25, 14))));
            st.add(step(95 + i * 30, (mc, s) -> shot(mc, "oc_uniform_" + cs[k])));
        }
        int t = 80 + cs.length * 30;
        st.add(step(t, (mc, s) -> s.execute(() -> player(s).teleportTo(s.overworld(), X + 3.5, -59.0, Z + 3.2, 160, 14))));
        st.add(step(t + 20, (mc, s) -> shot(mc, "oc_uniform_backs")));
        st.add(step(t + 25, (mc, s) -> s.execute(() -> player(s).teleportTo(s.overworld(), X + 3.5, -59.0, Z - 3.6, 0, 12))));
        st.add(step(t + 45, (mc, s) -> shot(mc, "oc_uniform_fronts")));
        st.add(step(t + 50, (mc, s) -> s.execute(() -> player(s).teleportTo(s.overworld(), X - 2.5, -59.2, Z, -90, 10))));
        st.add(step(t + 70, (mc, s) -> shot(mc, "oc_uniform_side")));
        // one man lying prone (the pose a suppressed man without cover takes), seen from the side
        st.add(step(t + 75, (mc, s) -> s.execute(() -> {
            for (var e : s.overworld().getEntitiesOfClass(dev.octocraft.war.SoldierEntity.class,
                    new net.minecraft.world.phys.AABB(X - 1, -62, Z - 2, X + 1, -55, Z + 2))) {
                e.setPose(net.minecraft.world.entity.Pose.SWIMMING);
                e.refreshDimensions();
            }
            player(s).teleportTo(s.overworld(), X - 3.0, -59.2, Z + 1.0, -110, 18);
        })));
        st.add(step(t + 95, (mc, s) -> shot(mc, "oc_uniform_prone")));
        st.add(step(t + 120, (mc, s) -> shot(mc, "oc_uniform_grenades")));
        st.add(step(t + 140, (mc, s) -> {}));                                // the last shot written before the game closes
        return st;
    }

    private static List<Step> gunSteps() {
        List<Step> st = new ArrayList<>();
        var I = dev.octocraft.registry.ModItems.class;
        Object[][] guns = {
                {dev.octocraft.registry.ModItems.RIFLE, "french"}, {dev.octocraft.registry.ModItems.RIFLE, "russian"},
                {dev.octocraft.registry.ModItems.MUSKET, "french"},
                {dev.octocraft.registry.ModItems.RIFLE, "german"}, {dev.octocraft.registry.ModItems.MUSKET, "russian"},
                {dev.octocraft.registry.ModItems.MUSKET, "british"}, {dev.octocraft.registry.ModItems.MUSKET, "german"},
                {dev.octocraft.registry.ModItems.RIFLE, "british"}, {dev.octocraft.registry.ModItems.RIFLE, "austrian"}, {dev.octocraft.registry.ModItems.MUSKET, "american"}};
        st.add(step(0, (mc, s) -> s.execute(() -> {
            command(s, "gamemode survival");
            command(s, "time set noon");
            command(s, "weather clear");
            command(s, "kill @e[type=!player]");
            command(s, "difficulty normal");
            command(s, "effect give @s resistance 1000 4 true");
            ServerPlayer p = player(s);
            p.teleportTo(s.overworld(), 26000.5, -59, 0.5, -90, 0);
            p.getInventory().clearContent();
            p.getInventory().add(new ItemStack(dev.octocraft.registry.ModItems.SMALL_ARMS_AMMO.get(), 16));
        })));
        // the hotbar full of guns, one of each culture, for the inventory icons
        st.add(step(20, (mc, s) -> s.execute(() -> {
            ServerPlayer p = player(s);
            String[] cs = {"german", "russian", "british", "french", "japanese", "italian", "swedish", "dutch", "south_american"};
            for (int i = 0; i < 9; i++)
                p.getInventory().setItem(i, gunStack((i % 3 == 0 ? dev.octocraft.registry.ModItems.RIFLE : i % 3 == 1 ? dev.octocraft.registry.ModItems.MUSKET
                        : dev.octocraft.registry.ModItems.MUSKET).get(), cs[i]));
            for (int i = 0; i < 27; i++)
                p.getInventory().setItem(9 + i, gunStack((i / 9 == 0 ? dev.octocraft.registry.ModItems.RIFLE : i / 9 == 1 ? dev.octocraft.registry.ModItems.MUSKET
                        : dev.octocraft.registry.ModItems.MUSKET).get(), dev.octocraft.world.Culture.values()[i % 9 + (i % 9 >= 2 ? 1 : 0)].id()));
        })));
        st.add(step(40, (mc, s) -> mc.setScreen(new net.minecraft.client.gui.screens.inventory.InventoryScreen(mc.player))));
        st.add(step(55, (mc, s) -> shot(mc, "oc_guns_inventory")));
        st.add(step(60, (mc, s) -> {
            mc.setScreen(null);
            s.execute(() -> {
                ServerPlayer p = player(s);
                for (int i = 9; i < 36; i++) p.getInventory().setItem(i, ItemStack.EMPTY);
                p.getInventory().add(new ItemStack(dev.octocraft.registry.ModItems.SMALL_ARMS_AMMO.get(), 16));
                });
        }));
        for (int g = 0; g < guns.length; g++) {
            @SuppressWarnings("unchecked") var item = (net.neoforged.neoforge.registries.DeferredItem<? extends net.minecraft.world.item.Item>) guns[g][0];
            String culture = (String) guns[g][1];
            String tag = item.getId().getPath() + "_" + culture;
            int t0 = 80 + g * 200;
            st.add(step(t0, (mc, s) -> s.execute(() -> {
                ServerPlayer p = player(s);
                p.getInventory().selected = 0;
                p.getInventory().setItem(0, gunStack(item.get(), culture));
                p.teleportTo(s.overworld(), 26000.5, -59, 0.5, -90, 0);
                if (gunTarget != null) gunTarget.discard();
                var z = net.minecraft.world.entity.EntityType.HUSK.create(s.overworld());
                z.moveTo(26012.5, -59, 0.5, 90, 0);
                z.setNoAi(true);
                z.setPersistenceRequired();
                s.overworld().addFreshEntity(z);
                gunTarget = z;
                // a second husk side-on, holding the gun, to see how it is carried in third person
                if (gunHolder != null) gunHolder.discard();
                var h = net.minecraft.world.entity.EntityType.HUSK.create(s.overworld());
                h.moveTo(26000.5, -59, 3.5, -90, 0);
                h.setYHeadRot(-90);
                h.setYBodyRot(-90);
                h.setNoAi(true);
                h.setPersistenceRequired();
                h.setItemSlot(net.minecraft.world.entity.EquipmentSlot.MAINHAND, gunStack(item.get(), culture));
                s.overworld().addFreshEntity(h);
                gunHolder = h;
            })));
            st.add(step(t0 + 10, (mc, s) -> mc.options.setCameraType(net.minecraft.client.CameraType.FIRST_PERSON)));
            st.add(step(t0 + 12, (mc, s) -> { mc.player.setYRot(0); mc.player.setXRot(15); }));
            st.add(step(t0 + 20, (mc, s) -> { log("guns holder " + (gunHolder == null ? "none" : gunHolder.isAlive() + " " + gunHolder.position())); shot(mc, "oc_guns_holder_" + tag); }));
            st.add(step(t0 + 22, (mc, s) -> { mc.player.setYRot(-90); mc.player.setXRot(0); }));
            st.add(step(t0 + 28, (mc, s) -> shot(mc, "oc_guns_hip_" + tag)));
            st.add(step(t0 + 30, (mc, s) -> dev.octocraft.client.gun.GunClient.devReload = true));
            st.add(step(t0 + 30 + 12, (mc, s) -> shot(mc, "oc_guns_reload_" + tag)));
            st.add(step(t0 + 120, (mc, s) -> {
                log("guns " + tag + ": rounds after reload " + dev.octocraft.war.GunItem.rounds(mc.player.getMainHandItem())
                        + " ammo left " + mc.player.getInventory().countItem(dev.octocraft.registry.ModItems.SMALL_ARMS_AMMO.get()));
                dev.octocraft.client.gun.GunClient.devAim = true;
            }));
            st.add(step(t0 + 135, (mc, s) -> shot(mc, "oc_guns_aim_" + tag)));
            st.add(step(t0 + 138, (mc, s) -> { mc.player.setYRot(-90); mc.player.setXRot(-4); dev.octocraft.client.gun.GunClient.devTrigger = true; }));
            st.add(step(t0 + 140, (mc, s) -> shot(mc, "oc_guns_fire_" + tag)));
            st.add(step(t0 + 150, (mc, s) -> dev.octocraft.client.gun.GunClient.devTrigger = false));
            st.add(step(t0 + 160, (mc, s) -> {
                dev.octocraft.client.gun.GunClient.devAim = false;
                log("guns " + tag + ": rounds after firing " + dev.octocraft.war.GunItem.rounds(mc.player.getMainHandItem())
                        + " target health " + (gunTarget == null ? "-" : gunTarget.getHealth() + (gunTarget.isAlive() ? "" : " (dead)")));
                mc.options.setCameraType(net.minecraft.client.CameraType.THIRD_PERSON_FRONT);
            }));
            st.add(step(t0 + 175, (mc, s) -> shot(mc, "oc_guns_third_" + tag)));
            st.add(step(t0 + 180, (mc, s) -> mc.options.setCameraType(net.minecraft.client.CameraType.THIRD_PERSON_BACK)));
            st.add(step(t0 + 192, (mc, s) -> shot(mc, "oc_guns_back_" + tag)));
        }
        st.add(step(80 + guns.length * 200, (mc, s) -> mc.options.setCameraType(net.minecraft.client.CameraType.FIRST_PERSON)));
        return st;
    }

    // ---------------------------------------------------------------- divisions in the field: orders, battles, maps

    private static final java.util.Map<String, java.util.UUID> FIELD = new java.util.LinkedHashMap<>();
    private static java.util.UUID redNation;

    private static dev.octocraft.war.Division fieldDiv(MinecraftServer s, java.util.UUID nation, String name, double x, double z, String... line) {
        List<String> slots = new ArrayList<>(java.util.Collections.nCopies(20, ""));
        // line units in the 16 line slots, support companies (a "+" or a support unit type such as horse artillery)
        // in the 4 support slots: DivisionStats counts a support unit only in a support slot
        int i = 0, sup = 0;
        for (String u : line) {
            String id = u.startsWith("+") ? u.substring(1) : u;
            var ut = dev.octocraft.war.UnitType.get(id);
            if (u.startsWith("+") || ut != null && ut.support()) { if (sup < 4) slots.set(16 + sup++, id); continue; }
            slots.set(i++, id);
        }
        var stats = dev.octocraft.war.DivisionStats.of(slots.subList(0, 16), slots.subList(16, 20));
        var d = new dev.octocraft.war.Division(java.util.UUID.randomUUID(), nation, java.util.UUID.randomUUID(), "test", name, slots, stats.men, 0);
        d.x = x; d.z = z; d.placed = true;
        d.returnIdle = false;                                   // test divisions stay where they are put (war.Barracks)
        dev.octocraft.world.OctoWorldData.get(s).state.divisions.add(d);
        FIELD.put(name, d.id);
        return d;
    }

    private static dev.octocraft.war.Division div(MinecraftServer s, String name) {
        var id = FIELD.get(name);
        for (var d : dev.octocraft.world.OctoWorldData.get(s).state.divisions) if (d.id.equals(id)) return d;
        return null;
    }

    private static void fieldLog(MinecraftServer s, String when) {
        StringBuilder b = new StringBuilder("field " + when + ": battles " + dev.octocraft.war.Field.CONTACTS.size());
        log(b.toString());
        for (String name : FIELD.keySet()) {
            var d = div(s, name);
            if (d == null) { log("  " + name + ": GONE"); continue; }
            log(String.format("  %-14s at %6.0f %6.0f  %-10s order %-12s org %3.0f%% eq %3.0f%% men %3d sup %3.0f%% dug %3.0f%%",
                    name, d.x, d.z, d.status, d.order.type, d.orgShare() * 100, d.equipment * 100, d.men, d.supply * 100, d.entrench * 100));
        }
    }


    private static List<Step> fieldSteps() {
        List<Step> st = new ArrayList<>();
        String[] inf = {"light_infantry", "light_infantry", "light_infantry", "light_infantry", "light_infantry", "light_infantry",
                "rifle_company", "rifle_company", "grenadiers", "artillery", "+hq"};
        String[] pz = {"medium_tank", "medium_tank", "medium_tank", "mechanised_infantry", "mechanised_infantry", "mechanised_infantry", "scout_car", "+hq", "+radio_company"};
        String[] arty = {"artillery", "artillery", "artillery", "artillery", "light_infantry", "+observers"};
        double X = 30000, Z = 30000;
        st.add(step(0, (mc, s) -> s.execute(() -> {
            command(s, "gamemode creative");
            command(s, "time set noon");
            ServerPlayer p = player(s);
            var w = dev.octocraft.world.OctoWorldData.get(s).state;
            if (w.nationOf(p.getUUID()) == null) dev.octocraft.world.TerritoryService.createNation(p, "Blueland", 0x3B6FD9, "british");
            var blue = w.nationOf(p.getUUID());
            var red = new dev.octocraft.world.Nation(java.util.UUID.randomUUID(), "Redland", 0xC03030, java.util.UUID.randomUUID());
            w.nations.put(red.id, red);
            redNation = red.id;
            w.setRelation(blue.id, red.id, dev.octocraft.world.Relation.WAR);
            p.teleportTo(s.overworld(), X, -50, Z, 0, 60);
            // the attack: an infantry and a panzer division against one dug-in infantry division
            fieldDiv(s, blue.id, "Blue Inf", X - 200, Z, inf);
            fieldDiv(s, blue.id, "Blue Pz", X - 200, Z + 60, pz);
            fieldDiv(s, blue.id, "Blue Arty", X - 300, Z + 30, arty);
            var r1 = fieldDiv(s, red.id, "Red Inf 1", X + 60, Z + 20, inf);
            r1.entrench = 0.6;
            // an encirclement further off: one red division, three blue around it
            fieldDiv(s, red.id, "Red Pocket", X + 400, Z + 400, inf);
            fieldDiv(s, blue.id, "Blue N", X + 400, Z + 330, inf);
            fieldDiv(s, blue.id, "Blue SW", X + 340, Z + 450, pz);
            fieldDiv(s, blue.id, "Blue SE", X + 460, Z + 450, pz);
            // the line: three divisions told to hold a line together
            fieldDiv(s, blue.id, "Line A", X - 400, Z - 300, inf);
            fieldDiv(s, blue.id, "Line B", X - 380, Z - 280, inf);
            fieldDiv(s, blue.id, "Line C", X - 360, Z - 260, inf);
            // a red division to shell
            fieldDiv(s, red.id, "Red Target", X - 100, Z + 350, inf);
            log("field: " + w.divisions.size() + " divisions placed");
            dev.octocraft.network.OctoNetwork.syncAll(s);
        })));
        st.add(step(40, (mc, s) -> s.execute(() -> {
            ServerPlayer p = player(s);
            java.util.function.Function<String, String> id = n -> FIELD.get(n).toString();
            dev.octocraft.war.Command.handle(p, dev.octocraft.war.Command.Op.ORDER, List.of(id.apply("Blue Inf"), id.apply("Blue Pz")),
                    List.of(X + 60, Z + 20), "ATTACK", false);
            dev.octocraft.war.Command.handle(p, dev.octocraft.war.Command.Op.ATTACK_TACTIC, List.of(id.apply("Blue Pz")), List.of(), "SHOCK", false);
            dev.octocraft.war.Command.handle(p, dev.octocraft.war.Command.Op.FORMATION, List.of(id.apply("Blue Pz")), List.of(), "WEDGE", false);
            dev.octocraft.war.Command.handle(p, dev.octocraft.war.Command.Op.ORDER, List.of(id.apply("Blue N"), id.apply("Blue SW"), id.apply("Blue SE")),
                    List.of(X + 400, Z + 400), "ATTACK", false);
            dev.octocraft.war.Command.handle(p, dev.octocraft.war.Command.Op.ORDER, List.of(id.apply("Line A"), id.apply("Line B"), id.apply("Line C")),
                    List.of(X - 500, Z - 100, X - 300, Z - 100, X - 200, Z - 150), "DEFEND_LINE", false);
            dev.octocraft.war.Command.handle(p, dev.octocraft.war.Command.Op.ORDER, List.of(id.apply("Blue Arty")),
                    List.of(X - 100, Z + 350), "FIRE_MISSION|30|25", false);
            dev.octocraft.war.Command.handle(p, dev.octocraft.war.Command.Op.GROUP, List.of(id.apply("Line A"), id.apply("Line B"), id.apply("Line C")),
                    List.of(), "1st Army", false);
            fieldLog(s, "orders given");
        })));
        for (int t = 140; t <= 3600; t += 200) {
            final int tt = t;
            st.add(step(t, (mc, s) -> s.execute(() -> fieldLog(s, (tt / 20) + " s"))));
        }
        // the maps
        st.add(step(200, (mc, s) -> {
            StrategicCamera.activate();
            mc.setScreen(new StrategicMapScreen());
            StrategicCamera.lookAt(X - 50, Z + 100);
        }));
        st.add(step(215, (mc, s) -> { for (int i = 0; i < 12; i++) StrategicCamera.zoom(-1); }));
        st.add(step(240, (mc, s) -> shot(mc, "oc_field_strategic")));
        st.add(step(245, (mc, s) -> {
            dev.octocraft.client.army.ClientArmy.SELECTED.clear();
            for (var u : dev.octocraft.client.army.ClientArmy.UNITS.values()) if (u.own != null && u.name.startsWith("Blue")) dev.octocraft.client.army.ClientArmy.SELECTED.add(u.id);
            log("field: client sees " + dev.octocraft.client.army.ClientArmy.UNITS.size() + " counters, " + dev.octocraft.client.army.ClientArmy.SELECTED.size()
                    + " selected, battles " + dev.octocraft.client.army.ClientArmy.BATTLES.size());
        }));
        st.add(step(260, (mc, s) -> shot(mc, "oc_field_selected")));
        st.add(step(600, (mc, s) -> shot(mc, "oc_field_battle")));
        st.add(step(610, (mc, s) -> mc.setScreen(new dev.octocraft.client.worldmap.WorldMapScreen(null))));
        st.add(step(640, (mc, s) -> shot(mc, "oc_field_worldmap")));
        st.add(step(650, (mc, s) -> { mc.setScreen(null); StrategicCamera.deactivate(); }));
        // a verdict (it used to only log and take screenshots, so it printed no PASS/FAIL line)
        st.add(step(3610, (mc, s) -> s.execute(() -> {
            boolean[] ok = {true};
            var check = checker("field", ok);
            var inf1 = div(s, "Blue Inf"); var target = div(s, "Red Target"); var pocket = div(s, "Red Pocket"); var red1 = div(s, "Red Inf 1");
            check.accept(inf1 != null && (inf1.x > X - 200 + 150 || red1 == null || red1.orgShare() < 1 || red1.equipment < 1),
                    "the attack went in: Blue Inf at " + (inf1 == null ? "-" : Math.round(inf1.x - X)) + " (from -200)");
            check.accept(target == null || target.equipment < 1 || target.orgShare() < 1, "the fire mission hit Red Target");
            check.accept(pocket == null || pocket.equipment < 1 || pocket.orgShare() < 1, "the pocket was fought");
            for (String n : List.of("Line A", "Line B", "Line C")) {
                var d = div(s, n);
                check.accept(d != null && d.z > Z - 300 + 50 || d != null && d.order.type == dev.octocraft.war.Order.Type.DEFEND_LINE && d.order.next() == null,
                        n + " marched toward its line: at " + (d == null ? "-" : Math.round(d.x - X) + "," + Math.round(d.z - Z)));
            }
            check.accept(dev.octocraft.war.March.STUCK == 0, "no division stuck (" + dev.octocraft.war.March.LAST_TROUBLE + ")");
            pass("field", ok[0], "attack, encirclement, a line and a fire mission");
        })));
        return st;
    }

    // ---------------------------------------------------------------- navy: the six warships afloat, a sea battle, a landing

    private static final String[] NAVY_MODELS = {"ship_clipper", "ship_steam_clipper", "ship_man_of_war", "ship_ironclad", "ship_longboat", "ship_flatboat"};
    private static int navyShip = -1;

    private static dev.octocraft.war.navy.Fleet navyFleet(MinecraftServer s, java.util.UUID nation, String name, double x, double z,
                                                          dev.octocraft.war.navy.ShipClass... cls) {
        var w = dev.octocraft.world.OctoWorldData.get(s).state;
        var f = new dev.octocraft.war.navy.Fleet(java.util.UUID.randomUUID(), nation, name);
        f.x = x;
        f.z = z;
        f.status = dev.octocraft.war.navy.Fleet.Status.ON_STATION;
        int k = 1;
        for (var c : cls) f.ships.add(new dev.octocraft.war.navy.Fleet.Ship(c, name.split(" ")[0] + " " + c.item + " " + k++));
        w.fleets.add(f);
        return f;
    }

    private static void navyLog(MinecraftServer s, String when) {
        var w = dev.octocraft.world.OctoWorldData.get(s).state;
        StringBuilder b = new StringBuilder("navy: " + when + ":");
        for (var f : w.fleets) {
            b.append(String.format(" [%s at %.0f,%.0f %s/%s str %.0f%% ships %d aboard %d]", f.name, f.x, f.z, f.mission, f.status,
                    f.strengthShare() * 100, f.ships.size(), f.embarked.size()));
        }
        for (var d : w.divisions)
            if (d.name.startsWith("Marines") || d.name.startsWith("Coast"))
                b.append(String.format(" {%s at %.0f,%.0f org %.1f eq %.2f %s%s}", d.name, d.x, d.z, d.org, d.equipment, d.status,
                        d.embarked.isEmpty() ? "" : " aboard"));
        log(b.toString());
    }

    private static List<Step> navySteps() {
        List<Step> st = new ArrayList<>();
        double X = 40000, Z = 40000, COAST = X + 400;
        double GX = 5000, GZ = 5000;
        // the gallery: each class afloat in a pool, seen from off the bow quarter
        st.add(step(0, (mc, s) -> s.execute(() -> {
            command(s, "gamemode creative");
            command(s, "time set noon");
            player(s).teleportTo(s.overworld(), GX, -50, GZ - 40, 0, 20);
        })));
        st.add(step(30, (mc, s) -> s.execute(() -> {
            command(s, "forceload add " + (int) (GX - 140) + " " + (int) (GZ - 60) + " " + (int) (GX + 140) + " " + (int) (GZ + 60));
            for (int x = (int) GX - 130; x < GX + 130; x += 65)            // under the 32768-block limit of one fill
                command(s, "fill " + x + " -63 " + (int) (GZ - 30) + " " + (x + 64) + " -61 " + (int) (GZ + 30) + " water");
        })));
        int t0 = 60;
        for (String model : NAVY_MODELS) {
            final int t = t0;
            st.add(step(t, (mc, s) -> s.execute(() -> {
                ServerPlayer p = player(s);
                p.teleportTo(s.overworld(), GX, -50, GZ - 30, 0, 0);
                if (navyShip >= 0 && s.overworld().getEntity(navyShip) instanceof dev.octocraft.vehicle.VehicleEntity old) old.discard();
                p.setYRot(0);
                boolean ok = dev.octocraft.vehicle.Convoys.testUnit(p, model);
                var v = newest(p.serverLevel(), model);
                navyShip = v == null ? -1 : v.getId();
                float L = dev.octocraft.vehicle.VehicleSizes.get(model).length() * 0.5f;
                if (v != null) {
                    v.moveTo(GX, v.getY(), GZ, 90, 0);
                    double ex = GX - L * 0.55, ez = GZ - L * 0.75 - 6, ey = v.getY() + 4 + L * 0.22;
                    float yaw = (float) Math.toDegrees(Math.atan2(-(GX - ex), GZ - ez));
                    float pitch = (float) Math.toDegrees(Math.atan2(ey - v.getY() - 2, Math.hypot(GX - ex, GZ - ez)));
                    command(s, "gamemode spectator");
                    p.teleportTo(s.overworld(), ex, ey, ez, yaw, pitch);
                }
                log("navy: gallery " + model + " placed " + ok + " length " + L + " health " + dev.octocraft.vehicle.VehicleSizes.health(model)
                        + " weapon " + dev.octocraft.vehicle.Gunnery.weapon(model));
            })));
            st.add(step(t + 40, (mc, s) -> { mc.options.setCameraType(net.minecraft.client.CameraType.FIRST_PERSON); }));
            st.add(step(t + 50, (mc, s) -> shot(mc, "oc_navy_" + model)));
            t0 += 60;
        }
        // the sea war
        st.add(step(t0, (mc, s) -> s.execute(() -> {
            if (navyShip >= 0 && s.overworld().getEntity(navyShip) instanceof dev.octocraft.vehicle.VehicleEntity old) old.discard();
            command(s, "gamemode creative");
            dev.octocraft.war.navy.Fleets.TEST_COAST = COAST;
            ServerPlayer p = player(s);
            var w = dev.octocraft.world.OctoWorldData.get(s).state;
            if (w.nationOf(p.getUUID()) == null) dev.octocraft.world.TerritoryService.createNation(p, "Blueland", 0x3B6FD9, "british");
            var blue = w.nationOf(p.getUUID());
            var red = new dev.octocraft.world.Nation(java.util.UUID.randomUUID(), "Navy Red", 0xC03030, java.util.UUID.randomUUID());
            w.nations.put(red.id, red);
            w.setRelation(blue.id, red.id, dev.octocraft.world.Relation.WAR);
            p.teleportTo(s.overworld(), X, -50, Z, 0, 60);
            var S = dev.octocraft.war.navy.ShipClass.class;
            var BB = dev.octocraft.war.navy.ShipClass.IRONCLAD; var CV = dev.octocraft.war.navy.ShipClass.IRONCLAD;
            var CA = dev.octocraft.war.navy.ShipClass.MAN_OF_WAR; var DD = dev.octocraft.war.navy.ShipClass.MAN_OF_WAR;
            var SS = dev.octocraft.war.navy.ShipClass.MAN_OF_WAR; var LS = dev.octocraft.war.navy.ShipClass.CLIPPER;
            var M = dev.octocraft.war.navy.Fleet.Mission.class;
            var strike = navyFleet(s, blue.id, "Blue Strike", X - 100, Z, BB, CV, CA, DD, DD, DD, DD);
            var redF = navyFleet(s, red.id, "Red Patrol", X - 100, Z - 500, CA, CA, DD, DD, DD, SS, SS);
            var lands = navyFleet(s, blue.id, "Blue Landing", X, Z + 300, LS, LS, DD);
            var shore = navyFleet(s, blue.id, "Blue Gunline", X + 100, Z + 600, BB, CA, DD);
            var lone = navyFleet(s, red.id, "Red Wolfpack", X - 600, Z + 900, SS, SS, SS);
            redF.mission = dev.octocraft.war.navy.Fleet.Mission.PATROL;
            redF.points.add(new double[] {X - 100, Z - 500});
            redF.points.add(new double[] {X - 100, Z - 300});
            // divisions: marines to land, a coast battle for the gunline
            String[] inf = {"light_infantry", "light_infantry", "light_infantry", "light_infantry", "light_infantry", "light_infantry", "rifle_company", "+hq"};
            var m1 = fieldDiv(s, blue.id, "Marines 1", X + 10, Z + 310, inf);
            var m2 = fieldDiv(s, blue.id, "Marines 2", X - 10, Z + 300, inf);
            log("navy: embark -> " + dev.octocraft.war.navy.Fleets.embark(w, List.of(lands), List.of(lands.id.toString(), m1.id.toString(), m2.id.toString())));
            var coast = fieldDiv(s, red.id, "Coast Red", COAST + 120, Z + 600, inf);
            var att = fieldDiv(s, blue.id, "Coast Blue", COAST + 80, Z + 600, inf);
            dev.octocraft.war.Command.handle(p, dev.octocraft.war.Command.Op.ORDER, List.of(att.id.toString()), List.of(COAST + 120, Z + 600), "ATTACK", false);
            java.util.function.BiConsumer<dev.octocraft.war.navy.Fleet, Object[]> order = (f, a) ->
                    dev.octocraft.war.navy.Fleets.command(p, dev.octocraft.war.navy.Fleets.Op.MISSION.ordinal(), List.of(f.id.toString()),
                            java.util.Arrays.stream(a, 1, a.length).map(o -> (Double) o).toList(), (String) a[0], false);
            order.accept(strike, new Object[] {"STRIKE", X - 100, Z - 400});
            order.accept(lands, new Object[] {"INVASION", COAST + 30, Z + 300});
            order.accept(shore, new Object[] {"BOMBARD", COAST - 60, Z + 600});
            navyLog(s, "start");
            dev.octocraft.network.OctoNetwork.syncAll(s);
        })));
        for (int t = t0 + 100; t <= t0 + 2400; t += 200) {
            final int tt = t - t0;
            st.add(step(t, (mc, s) -> s.execute(() -> navyLog(s, (tt / 20) + " s"))));
        }
        st.add(step(t0 + 300, (mc, s) -> {
            dev.octocraft.client.army.ArmyMapUi.layer = dev.octocraft.client.army.ArmyMapUi.Layer.NAVY;
            dev.octocraft.client.worldmap.WorldMapScreen.focus(X - 100, Z + 200, 2.5);
            mc.setScreen(new dev.octocraft.client.worldmap.WorldMapScreen(null));
        }));
        st.add(step(t0 + 330, (mc, s) -> {
            for (var t : dev.octocraft.client.army.ClientArmy.navy) {
                var c = (net.minecraft.nbt.CompoundTag) t;
                if (c.getString("name").equals("Blue Strike")) dev.octocraft.client.army.NavyMapUi.SELECTED.add(c.getString("id"));
            }
            log("navy: client sees " + dev.octocraft.client.army.ClientArmy.navy.size() + " fleets");
        }));
        st.add(step(t0 + 345, (mc, s) -> shot(mc, "oc_navy_map")));
        st.add(step(t0 + 900, (mc, s) -> shot(mc, "oc_navy_map_later")));
        st.add(step(t0 + 2420, (mc, s) -> {
            mc.setScreen(null);
            dev.octocraft.client.army.ArmyMapUi.layer = dev.octocraft.client.army.ArmyMapUi.Layer.ARMY;
            s.execute(() -> dev.octocraft.war.navy.Fleets.TEST_COAST = Double.NaN);
        }));
        return st;
    }

    // ---------------------------------------------------------------- air: wings from two airfields, every mission




    // ---------------------------------------------------------------- ground vehicles over the land

    // ---------------------------------------------------------------- city defences

    private static final java.util.Map<String, Integer> DEF_IDS = new java.util.LinkedHashMap<>();

    private static void defLog(MinecraftServer s, String when) {
        TownRecord t = townNamed(s, "Festung");
        if (t == null) return;
        TownState ts = TownData.get(s).state(t.id());
        StringBuilder b = new StringBuilder("defences: " + when + ": men " + dev.octocraft.vehicle.Garrisons.men() + ", crews "
                + dev.octocraft.vehicle.Garrisons.crews() + ", population " + ts.population + " |");
        for (var pb : ts.buildings) if (dev.octocraft.vehicle.Garrisons.def(pb.type) != null)
            b.append(" ").append(pb.type.getPath()).append(pb.complete ? "" : "(site)").append(" ").append(pb.staffed);
        log(b.toString());
    }

    private static List<Step> defenceSteps() {
        List<Step> st = new ArrayList<>();
        BlockPos at = new BlockPos(99000, 0, 99000);
        String[] works = {"blockhouse", "gun_battery", "rifle_pits", "redan", "martello_tower", "star_fort"};
        st.add(step(0, (mc, s) -> s.execute(() -> {
            command(s, "gamemode creative");
            command(s, "time set noon");
            foundTestTown(s, at, "german", "Festung");
            TownRecord town = townNamed(s, "Festung");
            OctoWorld.get(s).setTier(s, town, dev.octocraft.world.SettlementTier.CITY);
            town = townNamed(s, "Festung");
            TownData.get(s).state(town.id()).tier = town.tier();
            DEF_IDS.clear();
            for (String wk : works) DEF_IDS.put(wk, placeAnywhere(s, town, wk));
            for (int i = 0; i < 4; i++) placeAnywhere(s, town, "workers_housing");   // homes for the garrison
            log("defences: placed " + DEF_IDS);
            command(s, "octocraft town finish");
            command(s, "octocraft town population 200");
            TownState ts = TownData.get(s).state(town.id());
            ts.stockpile.merge("octocraft:artillery_shells", 400, Integer::sum);
            ts.stockpile.merge("octocraft:ap_shells", 100, Integer::sum);
            // the works' pieces come out of stock
            ts.stockpile.merge("octocraft:field_gun", 3, Integer::sum);           // the battery, the Martello and the fort
            TownService.recompute(ts);
        })));
        st.add(step(60, (mc, s) -> s.execute(() -> {
            ServerPlayer p = player(s);
            var w = dev.octocraft.world.OctoWorldData.get(s).state;
            if (w.nationOf(p.getUUID()) == null) dev.octocraft.world.TerritoryService.createNation(p, "Def Blue", 0x3B6FD9, "german");
            var blue = w.nationOf(p.getUUID());
            TownRecord town = townNamed(s, "Festung");
            OctoWorld.get(s).setNation(s, town, blue.id);
            var red = new dev.octocraft.world.Nation(java.util.UUID.randomUUID(), "Def Red", 0xC03030, java.util.UUID.randomUUID());
            w.nations.put(red.id, red);
            w.setRelation(blue.id, red.id, dev.octocraft.world.Relation.WAR);
            TownState ts = TownData.get(s).state(town.id());
            StringBuilder b = new StringBuilder("defences: works at");
            for (var pb : ts.buildings) if (dev.octocraft.vehicle.Garrisons.def(pb.type) != null)
                b.append(" ").append(pb.type.getPath()).append(" ").append(pb.origin.getX() - at.getX()).append(",").append(pb.origin.getZ() - at.getZ())
                        .append(" ").append(pb.rotation);
            log(b.toString());
            p.teleportTo(s.overworld(), town.centre().getX(), town.centre().getY() + 30, town.centre().getZ(), 0, 30);
            p.teleportTo(s.overworld(), town.centre().getX(), town.centre().getY() + 60, town.centre().getZ(), 0, 0);
            // enemy infantry on the far side
            fieldDiv(s, red.id, "Def Red Inf", town.centre().getX() + 90, town.centre().getZ(), "light_infantry", "light_infantry", "+hq");
            p.teleportTo(s.overworld(), town.centre().getX() - 30, town.centre().getY() + 25, town.centre().getZ() - 30, -45, 25);
            dev.octocraft.network.OctoNetwork.syncAll(s);
        })));
        for (int t = 100; t <= 900; t += 100) {
            final int tt = t;
            st.add(step(t, (mc, s) -> s.execute(() -> defLog(s, (tt - 60) / 20 + " s"))));
        }
        st.add(step(160, (mc, s) -> shot(mc, "oc_def_day")));
        st.add(step(400, (mc, s) -> s.execute(() -> command(s, "time set midnight"))));
        st.add(step(480, (mc, s) -> shot(mc, "oc_def_night")));
        st.add(step(700, (mc, s) -> shot(mc, "oc_def_night2")));
        st.add(step(910, (mc, s) -> s.execute(() -> {
            command(s, "time set noon");
            TownRecord town = townNamed(s, "Festung");
            TownState ts = TownData.get(s).state(town.id());
            // a close look at the works
            for (var pb : ts.buildings) if (pb.type.getPath().equals("gun_battery"))
                player(s).teleportTo(s.overworld(), pb.origin.getX() + 4.5, pb.origin.getY() + 6, pb.origin.getZ() - 8, 0, 25);
        })));
        st.add(step(950, (mc, s) -> shot(mc, "oc_def_bunker")));
        st.add(step(960, (mc, s) -> s.execute(() -> {               // pulling down the gun battery returns its gun
            TownRecord town = townNamed(s, "Festung");
            TownState ts = TownData.get(s).state(town.id());
            log("defences: stock before demolish at " + ts.stockpile.getOrDefault("octocraft:field_gun", 0));
            for (var pb : new ArrayList<>(ts.buildings)) if (pb.type.getPath().equals("gun_battery")) {
                var r = dev.octocraft.town.TownService.removeBuilding(player(s), town.id(), pb.id);
                log("defences: demolish gun_battery -> " + (r == null ? "ok" : r.getString()));
            }
            log("defences: stock after demolish at " + ts.stockpile.getOrDefault("octocraft:field_gun", 0));
        })));
        return st;
    }






    // ---------------------------------------------------------------- landing gear going up


    // ---------------------------------------------------------------- the showcase film: a scripted camera tour

    /** the film camera: the player (a spectator) put at a point looking at another; smooth between ticks unless it cuts */
    private static void cam(Minecraft mc, double x, double y, double z, double lx, double ly, double lz, boolean cut) {
        var p = mc.player;
        if (p == null) return;
        double ox = p.getX(), oy = p.getY(), oz = p.getZ();
        if (p.distanceToSqr(x, y, z) > 40 * 40) cut = true;           // a jump to the next scene: cut, don't sweep
        p.setPos(x, y, z);
        p.setDeltaMovement(net.minecraft.world.phys.Vec3.ZERO);
        p.xo = cut ? x : ox; p.yo = cut ? y : oy; p.zo = cut ? z : oz;
        p.xOld = p.xo; p.yOld = p.yo; p.zOld = p.zo;
        double dx = lx - x, dy = ly - (y + 1.62), dz = lz - z;
        float yaw = (float) Math.toDegrees(Math.atan2(-dx, dz)), pitch = (float) -Math.toDegrees(Math.atan2(dy, Math.hypot(dx, dz)));
        float y0 = p.getYRot();
        yaw = y0 + net.minecraft.util.Mth.wrapDegrees(yaw - y0);
        p.yRotO = cut ? yaw : y0;
        p.xRotO = cut ? pitch : p.getXRot();
        p.setYRot(yaw);
        p.setXRot(pitch);
        p.yHeadRot = yaw; p.yHeadRotO = p.yRotO;
    }

    // ---------------------------------------------------------------- vehicles destroyed: the explosion and the wreck

    // ---------------------------------------------------------------- shells against the world

    private static int solid(MinecraftServer s, int x0, int y0, int z0, int x1, int y1, int z1) {
        int n = 0;
        for (int x = x0; x <= x1; x++)
            for (int y = y0; y <= y1; y++)
                for (int z = z0; z <= z1; z++)
                    if (!s.overworld().getBlockState(new BlockPos(x, y, z)).isAir()) n++;
        return n;
    }

    // ---------------------------------------------------------------- soldiers: divisions unpacked near the player

    private static java.util.UUID solBlue, solRed;
    private static int crewGun = -1;

    private static void soldierLog(MinecraftServer s, String when) {
        var w = dev.octocraft.world.OctoWorldData.get(s).state;
        StringBuilder b = new StringBuilder("soldiers: " + when + ":");
        for (var d : w.divisions) {
            if (!d.id.equals(solBlue) && !d.id.equals(solRed)) continue;
            var live = dev.octocraft.war.Soldiers.of(d.id);
            long armed = live.stream().filter(x -> x.getMainHandItem().getItem() instanceof dev.octocraft.war.GunItem).count();
            b.append(String.format(" {%s at %.0f,%.0f men %d eq %.2f org %.1f deployed %s soldiers %d armed %d %s}", d.name, d.x, d.z, d.men, d.equipment,
                    d.org, d.deployed, live.size(), armed, live.isEmpty() ? "" : String.format("first at %.0f,%.0f,%.0f hp %.0f", live.getFirst().getX(),
                            live.getFirst().getY(), live.getFirst().getZ(), live.getFirst().getHealth())));
            // the chain of command: the battalion's mode, each squad's act and where its men are, how pinned they are
            StringBuilder t = new StringBuilder(" [" + d.grade() + String.format(" xp %.2f ", d.xp) + dev.octocraft.war.Tactics.mode(d.id));
            for (int q = 0; q < 4; q++) {
                var act = dev.octocraft.war.Tactics.act(d.id, q);
                if (act == null) break;
                final int qq = q;
                var sq = live.stream().filter(x -> x.slotTag() / 8 == qq).toList();
                double cx = sq.stream().mapToDouble(x -> x.getX()).average().orElse(0), cz = sq.stream().mapToDouble(x -> x.getZ()).average().orElse(0);
                double sup = sq.stream().mapToDouble(x -> x.suppression).average().orElse(0);
                t.append(String.format(" sq%d %s %d men at %.0f,%.0f sup %.2f", q, act, sq.size(), cx, cz, sup));
            }
            b.append(t).append("]");
        }
        long walled = 0;
        for (var d : w.divisions)
            if (d.id.equals(solBlue)) walled = dev.octocraft.war.Soldiers.of(d.id).stream().filter(x -> x.getX() > 69957 && x.getX() < 69959.2 && Math.abs(x.getZ() - 70000) < 15).count();
        b.append(" | blue men behind the wall ").append(walled);
        long prone = 0;
        for (var d : w.divisions)
            prone += dev.octocraft.war.Soldiers.of(d.id).stream().filter(x -> x.getPose() == net.minecraft.world.entity.Pose.SWIMMING).count();
        b.append(" | prone ").append(prone);
        log(b.toString());
    }

    /** the soldiers test's verdict on the two divisions: both unpacked (armed) or both packed; null when right */
    private static String soldierState(MinecraftServer s, boolean unpacked) {
        for (var id : new java.util.UUID[] {solBlue, solRed}) {
            var d = byId(s, id);
            if (d == null) return "a division is gone";
            var live = dev.octocraft.war.Soldiers.of(id);
            long armed = live.stream().filter(x -> x.getMainHandItem().getItem() instanceof dev.octocraft.war.GunItem).count();
            if (unpacked && (!d.deployed || live.isEmpty() || armed < live.size())) return d.name + " deployed " + d.deployed + ", " + armed + "/" + live.size() + " armed";
            if (!unpacked && (d.deployed || !live.isEmpty())) return d.name + " still deployed with " + live.size() + " soldiers";
        }
        return null;
    }

    private static List<Step> soldierSteps() {
        List<Step> st = new ArrayList<>();
        double X = 70000, Z = 70000;
        String[] inf = {"light_infantry", "light_infantry", "light_infantry", "light_infantry", "rifle_company", "rifle_company", "+hq"};
        // a verdict (it used to only log and take screenshots: no PASS/FAIL line): the lines unpack armed, the fight
        // costs men, they pack away with no player near and unpack again when he comes back
        boolean[] ok = {true};
        var check = checker("soldiers", ok);
        int[] menAtStart = {0};
        st.add(step(101, (mc, s) -> s.execute(() -> {
            String e = soldierState(s, true);
            check.accept(e == null, "both lines unpacked into armed soldiers" + (e == null ? "" : ": " + e));
            var b = byId(s, solBlue); var r = byId(s, solRed);
            menAtStart[0] = (b == null ? 0 : b.men) + (r == null ? 0 : r.men);
        })));
        st.add(step(1401, (mc, s) -> s.execute(() -> {
            var b = byId(s, solBlue); var r = byId(s, solRed);
            int men = (b == null ? 0 : b.men) + (r == null ? 0 : r.men);
            check.accept(men < menAtStart[0], "the firefight cost men: " + menAtStart[0] + " -> " + men);
        })));
        st.add(step(1501, (mc, s) -> s.execute(() -> {
            String e = soldierState(s, false);
            check.accept(e == null, "packed away with the player 1200 blocks off" + (e == null ? "" : ": " + e));
        })));
        st.add(step(1601, (mc, s) -> s.execute(() -> {
            String e = soldierState(s, true);
            check.accept(e == null, "unpacked again when he came back" + (e == null ? "" : ": " + e));
            pass("soldiers", ok[0], "lines unpack armed, fight, pack away and unpack again");
        })));
        st.add(step(0, (mc, s) -> s.execute(() -> {
            command(s, "gamemode creative");
            command(s, "time set noon");
            command(s, "difficulty normal");
            ServerPlayer p = player(s);
            p.teleportTo(s.overworld(), X - 40, -50, Z - 30, -30, 20);
        })));
        st.add(step(40, (mc, s) -> s.execute(() -> {
            ServerPlayer p = player(s);
            var w = dev.octocraft.world.OctoWorldData.get(s).state;
            if (w.nationOf(p.getUUID()) == null) dev.octocraft.world.TerritoryService.createNation(p, "Sol Blue", 0x3B6FD9, "british");
            var blue = w.nationOf(p.getUUID());
            var red = new dev.octocraft.world.Nation(java.util.UUID.randomUUID(), "Sol Red", 0xC03030, java.util.UUID.randomUUID());
            red.culture = "german";
            w.nations.put(red.id, red);
            w.setRelation(blue.id, red.id, dev.octocraft.world.Relation.WAR);
            // a low wall in front of the blue line: men should get behind it once the shooting starts
            command(s, "fill " + (int) (X - 41) + " -60 " + (int) (Z - 14) + " " + (int) (X - 41) + " -60 " + (int) (Z + 14) + " stone_bricks");
            var b = fieldDiv(s, blue.id, "Sol Blue Inf", X - 45, Z, inf);
            var r = fieldDiv(s, red.id, "Sol Red Inf", X + 45, Z, inf);
            b.facing = -90;                        // facing east (+x)
            r.facing = 90;
            r.entrench = 0.4;
            b.xp = 0.25;                           // trained men attacking veterans
            r.xp = 0.7;
            solBlue = b.id;
            solRed = r.id;
            soldierLog(s, "placed");
        })));
        st.add(step(100, (mc, s) -> s.execute(() -> {
            soldierLog(s, "unpacked");
            for (var id : new java.util.UUID[] {solBlue, solRed}) {
                java.util.Map<String, Integer> arms = new java.util.TreeMap<>();
                for (var m : dev.octocraft.war.Soldiers.of(id)) arms.merge(m.weapon().name() + " " + m.getMainHandItem().getItem(), 1, Integer::sum);
                log("soldiers arms " + (id.equals(solBlue) ? "blue" : "red") + ": " + arms);
            }
        })));
        st.add(step(110, (mc, s) -> { mc.options.setCameraType(net.minecraft.client.CameraType.FIRST_PERSON); }));
        st.add(step(130, (mc, s) -> shot(mc, "oc_soldiers_lines")));
        st.add(step(135, (mc, s) -> s.execute(() -> {            // close to the blue line
            var l = dev.octocraft.war.Soldiers.of(solBlue);
            if (!l.isEmpty()) {
                var f = l.getFirst();
                f.holdFire = true;
                player(s).teleportTo(s.overworld(), f.getX(), f.getY(), f.getZ() - 2.6, 0, 8);   // side on: he faces east
            }
        })));
        st.add(step(160, (mc, s) -> shot(mc, "oc_soldiers_close")));
        st.add(step(165, (mc, s) -> s.execute(() -> {            // the attack
            ServerPlayer p = player(s);
            dev.octocraft.war.Command.handle(p, dev.octocraft.war.Command.Op.ORDER, List.of(solBlue.toString()), List.of(X + 45, Z), "ATTACK", false);
            p.teleportTo(s.overworld(), X - 20, -50, Z - 30, -20, 6);
        })));
        for (int t = 200; t <= 1400; t += 100) {
            final int tt = t;
            st.add(step(t, (mc, s) -> s.execute(() -> soldierLog(s, (tt - 165) / 20 + " s into the attack"))));
        }
        // squad micro: squad 1 is pulled back 15 blocks to hold, silent (hold fire); it should go there and stay HOLD
        st.add(step(705, (mc, s) -> s.execute(() -> {
            for (var d : dev.octocraft.world.OctoWorldData.get(s).state.divisions) {
                if (!d.id.equals(solBlue)) continue;
                dev.octocraft.war.Soldiers.orderSquads(d, List.of(1), new double[] {X - 60, Z}, false);
                dev.octocraft.war.Soldiers.squadRoe(d, List.of(1), dev.octocraft.war.Doctrine.Roe.HOLD_FIRE);
                Octocraft.LOGGER.info("DEVTEST soldiers: squad 1 ordered to hold at {},{} with hold fire; order {} roe {}",
                        X - 60, Z, d.squads.get(1), d.roe(1));
            }
        })));
        st.add(step(300, (mc, s) -> shot(mc, "oc_soldiers_firefight")));
        st.add(step(600, (mc, s) -> shot(mc, "oc_soldiers_firefight2")));
        st.add(step(440, (mc, s) -> s.execute(() -> player(s).teleportTo(s.overworld(), X, 20, Z, 0, 90))));   // straight down on the fight, high enough to see both lines
        st.add(step(470, (mc, s) -> shot(mc, "oc_soldiers_above")));
        st.add(step(480, (mc, s) -> s.execute(() -> player(s).teleportTo(s.overworld(), X - 20, -50, Z - 30, -20, 6))));
        st.add(step(1420, (mc, s) -> s.execute(() -> player(s).teleportTo(s.overworld(), X + 1200, -50, Z, 0, 20))));
        st.add(step(1500, (mc, s) -> s.execute(() -> soldierLog(s, "player 1200 blocks away"))));
        st.add(step(1510, (mc, s) -> s.execute(() -> player(s).teleportTo(s.overworld(), X - 40, -45, Z - 30, -30, 20))));
        st.add(step(1600, (mc, s) -> s.execute(() -> soldierLog(s, "player back"))));
        // an AI gun crew: a mortar placed and left, then a fire mission on a point 150 blocks off
        st.add(step(1620, (mc, s) -> s.execute(() -> {
            ServerPlayer p = player(s);
            p.teleportTo(s.overworld(), X - 300, -50, Z - 300, 180, 0);
            s.overworld().getChunkAt(BlockPos.containing(X - 300, 0, Z - 305));     // load it before placing the gun
            boolean placed = dev.octocraft.vehicle.Convoys.testUnit(p, "fgun_british");
            var v = newest(p.serverLevel(), "fgun_british");
            crewGun = v == null ? -1 : v.getId();
            log("crews: mortar placed " + placed + " -> " + vstate(s, v));
        })));
        st.add(step(1660, (mc, s) -> s.execute(() -> {
            log("crews: order -> " + dev.octocraft.vehicle.GunCrews.order(player(s), X - 300, Z - 450, 4) + " active " + dev.octocraft.vehicle.GunCrews.active());
        })));
        st.add(step(2400, (mc, s) -> s.execute(() -> {
            var v = s.overworld().getEntity(crewGun) instanceof dev.octocraft.vehicle.VehicleEntity ve ? ve : null;
            log("crews: after the mission: active " + dev.octocraft.vehicle.GunCrews.active() + " -> " + vstate(s, v)
                    + " yaw " + (v == null ? "-" : String.valueOf(v.getYRot())));
        })));
        // armour: a tank division against an anti-tank screen, both with AI crews
        double AZ = Z + 2000;
        st.add(step(2420, (mc, s) -> s.execute(() -> {
            ServerPlayer p = player(s);
            var w = dev.octocraft.world.OctoWorldData.get(s).state;
            var blue = w.nationOf(p.getUUID());
            dev.octocraft.world.Nation red = null;
            for (var n : w.nations.values()) if (n.name.equals("Sol Red")) red = n;
            p.teleportTo(s.overworld(), X - 20, -45, AZ - 60, -10, 15);
            var b = fieldDiv(s, blue.id, "Sol Blue Armour", X - 30, AZ, "medium_tank", "medium_tank", "light_infantry", "light_infantry");
            var r = fieldDiv(s, red.id, "Sol Red AT", X + 30, AZ, "grenadiers", "grenadiers", "light_infantry", "light_infantry");
            b.facing = -90;
            r.facing = 90;
            solBlue = b.id;
            solRed = r.id;
        })));
        for (int t = 2500; t <= 3300; t += 200) {
            final int tt = t;
            st.add(step(t, (mc, s) -> s.execute(() -> {
                soldierLog(s, "armour " + (tt - 2420) / 20 + " s");
                StringBuilder b = new StringBuilder("armour: vehicles shown " + dev.octocraft.war.DivisionVehicles.count() + ":");
                for (var e : s.overworld().getAllEntities())
                    if (e instanceof dev.octocraft.vehicle.VehicleEntity v && Math.abs(v.getZ() - AZ) < 200 && Math.abs(v.getX() - X) < 300)
                        b.append(String.format(" [%s at %.0f,%.0f wrecked %s turret %.0f]", v.model(), v.getX(), v.getZ(), v.wrecked(), v.turret()));
                log(b.toString());
            })));
        }
        st.add(step(2560, (mc, s) -> shot(mc, "oc_soldiers_armour")));
        return st;
    }

    // ---------------------------------------------------------------- mounted: motorised infantry rides its lorries, the supply lorry sets up a hub

    private static java.util.UUID motBlue;

    private static void mountedLog(MinecraftServer s, String when) {
        var w = dev.octocraft.world.OctoWorldData.get(s).state;
        for (var d : w.divisions) {
            if (!d.id.equals(motBlue)) continue;
            var live = dev.octocraft.war.Soldiers.of(d.id);
            long riding = live.stream().filter(x -> x.getVehicle() instanceof dev.octocraft.vehicle.VehicleEntity).count();
            StringBuilder b = new StringBuilder(String.format("mounted: %s: %s at %.0f,%.0f status %s mounted %s supply %.3f soldiers %d riding %d |",
                    when, d.name, d.x, d.z, d.status, d.mounted, d.supply, live.size(), riding));
            for (var e : s.overworld().getAllEntities())
                if (e instanceof dev.octocraft.vehicle.VehicleEntity v && Math.hypot(v.getX() - d.x, v.getZ() - d.z) < 200) {
                    var f = dev.octocraft.vehicle.Convoys.freight(s, v.freightId());
                    b.append(String.format(" [%s at %.0f,%.0f riders %d hub %s cargo %s]", v.model(), v.getX(), v.getZ(), v.getPassengers().size(),
                            f != null && f.hub, f == null ? "-" : f.cargo));
                }
            log(b.toString());
        }
    }

    private static List<Step> mountedSteps() {
        List<Step> st = new ArrayList<>();
        double X = 90000, Z = 90000;
        st.add(step(0, (mc, s) -> s.execute(() -> {
            command(s, "gamemode creative");
            command(s, "time set noon");
            command(s, "difficulty normal");
            player(s).teleportTo(s.overworld(), X - 30, -50, Z - 40, -30, 20);
        })));
        st.add(step(40, (mc, s) -> s.execute(() -> {
            ServerPlayer p = player(s);
            var w = dev.octocraft.world.OctoWorldData.get(s).state;
            if (w.nationOf(p.getUUID()) == null) dev.octocraft.world.TerritoryService.createNation(p, "Mot Blue", 0x3B6FD9, "german");
            var blue = w.nationOf(p.getUUID());
            var d = fieldDiv(s, blue.id, "Mot Blue Inf", X, Z, "motorised_infantry", "motorised_infantry", "motorised_infantry",
                    "motorised_infantry", "+supply_company");
            d.facing = -90;
            motBlue = d.id;
            log("mounted: lift " + dev.octocraft.war.Field.lift(d));
        })));
        st.add(step(120, (mc, s) -> s.execute(() -> mountedLog(s, "halted"))));
        st.add(step(125, (mc, s) -> shot(mc, "oc_mounted_halted")));
        st.add(step(130, (mc, s) -> s.execute(() ->
                dev.octocraft.war.Command.handle(player(s), dev.octocraft.war.Command.Op.ORDER, List.of(motBlue.toString()), List.of(X + 600, Z), "MOVE", false))));
        for (int t = 170; t <= 900; t += 60) {
            final int tt = t;
            st.add(step(t, (mc, s) -> s.execute(() -> {
                mountedLog(s, (tt - 130) / 20 + " s into the march");
                var w = dev.octocraft.world.OctoWorldData.get(s).state;
                for (var d : w.divisions) if (d.id.equals(motBlue)) player(s).teleportTo(s.overworld(), d.x - 10, -45, d.z - 35, -20, 20);
            })));
        }
        st.add(step(420, (mc, s) -> shot(mc, "oc_mounted_column")));
        // an enemy ahead: they get down
        st.add(step(910, (mc, s) -> s.execute(() -> {
            var w = dev.octocraft.world.OctoWorldData.get(s).state;
            var red = new dev.octocraft.world.Nation(java.util.UUID.randomUUID(), "Mot Red", 0xC03030, java.util.UUID.randomUUID());
            red.culture = "german";
            w.nations.put(red.id, red);
            w.setRelation(w.nationOf(player(s).getUUID()).id, red.id, dev.octocraft.world.Relation.WAR);
            var d = w.divisions.stream().filter(x -> x.id.equals(motBlue)).findFirst().orElseThrow();
            var r = fieldDiv(s, red.id, "Mot Red Inf", d.x + 70, d.z, "light_infantry", "light_infantry");
            r.facing = 90;
        })));
        for (int t = 960; t <= 1200; t += 60) {
            final int tt = t;
            st.add(step(t, (mc, s) -> s.execute(() -> mountedLog(s, (tt - 910) / 20 + " s after the enemy appeared"))));
        }
        st.add(step(1210, (mc, s) -> shot(mc, "oc_mounted_debussed")));
        // halt: the hub sets up
        st.add(step(1220, (mc, s) -> s.execute(() -> {
            var w = dev.octocraft.world.OctoWorldData.get(s).state;
            w.divisions.removeIf(d -> d.name.equals("Mot Red Inf"));
            dev.octocraft.war.Command.handle(player(s), dev.octocraft.war.Command.Op.STOP, List.of(motBlue.toString()), List.of(), "", false);
        })));
        st.add(step(1400, (mc, s) -> s.execute(() -> mountedLog(s, "holding"))));
        st.add(step(1410, (mc, s) -> shot(mc, "oc_mounted_hub")));
        return st;
    }

    // ---------------------------------------------------------------- oil: a well on Baku's field, a refinery, fuel in jerry cans


    // ---------------------------------------------------------------- beachhead: a division goes ashore in LCVPs and LCTs

    private static java.util.UUID beachDiv;

    private static String beachName = "beachhead";

    private static void beachLog(MinecraftServer s, double coast, String when) {
        var w = dev.octocraft.world.OctoWorldData.get(s).state;
        var d = w.divisions.stream().filter(x -> x.id.equals(beachDiv)).findFirst().orElse(null);
        if (d == null) { log(beachName + ": " + when + ": division gone"); return; }
        StringBuilder b = new StringBuilder(String.format(beachName + ": %s: %s at %.0f,%.0f %s afloat %s mounted %s org %.0f/%.0f embarked '%s';",
                when, d.name, d.x, d.z, d.status, d.afloat(), d.mounted, d.org, d.orgMax(), d.embarked));
        int ashore = 0, riding = 0, wet = 0, men = 0, foes = 0;
        for (var e : s.overworld().getAllEntities()) {
            if (e instanceof dev.octocraft.war.SoldierEntity se && se.isAlive() && !beachDiv.equals(se.division())) foes++;
            else if (e instanceof dev.octocraft.war.SoldierEntity se && se.isAlive()) {
                men++;
                if (se.isPassenger()) riding++;
                else if (se.getX() >= coast) ashore++;
                else wet++;
            } else if (e instanceof dev.octocraft.vehicle.VehicleEntity v && !v.isRemoved()) {
                b.append(String.format(" [%s %.0f,%.0f%s%s riders %d]", v.model(), v.getX(), v.getZ(), v.beached() ? " AGROUND" : "",
                        v.shipUnder() != null ? " on " + v.shipUnder().model() : "", v.getPassengers().size()));
            }
        }
        log(b + String.format(" | men %d: riding %d, ashore %d, in the water %d; defenders %d", men, riding, ashore, wet, foes));
        BEACH.put(when, new int[] {men, riding, ashore, wet, foes});
    }

    private static final java.util.Map<String, int[]> BEACH = new java.util.HashMap<>();

    /**
     * a man of the landing division has been seen aboard a landing craft. Watched on the server's own ticks: the
     * once-a-second samples run on the client's tick count, and a client that stalls (beachhead run first in a fresh
     * session: 17 s of real time between its "1 s" and "2 s" samples while the server ran the whole ride) samples
     * before the craft set off and after they were aground and empty, so a landing that went right read as "never rode"
     */
    private static volatile boolean beachRode, beachWatching;

    private static void beachWatch(MinecraftServer s) {
        if (!beachWatching || beachRode || beachDiv == null || s.overworld().getGameTime() % 5 != 0) return;
        for (var e : s.overworld().getAllEntities())
            if (e instanceof dev.octocraft.war.SoldierEntity se && se.isAlive() && beachDiv.equals(se.division())
                    && se.getVehicle() instanceof dev.octocraft.vehicle.VehicleEntity v && v.beachCraft()) {
                beachRode = true;
                return;
            }
    }

    /**
     * a division goes ashore at the coast x = X. variant "": an open sand beach; "opposed": a Redland company holds the
     * dunes 40 blocks inland; "cliff": a sheer stone cliff where the craft can't beach (the landing times out)
     */
    private static List<Step> beachSteps(String name, double X, String variant) {
        List<Step> st = new ArrayList<>();
        final double Z = 0;
        java.util.UUID[] foe = new java.util.UUID[1];
        int[] start = {0, 0};
        st.add(step(0, (mc, s) -> s.execute(() -> {
            beachName = name;
            BEACH.clear();
            beachWatching = false;
            beachRode = false;
            command(s, "gamemode creative");
            command(s, "time set noon");
            command(s, "gamerule doDaylightCycle false");
            command(s, "forceload add " + (int) (X - 220) + " " + (int) (Z - 90) + " " + (int) (X + 120) + " " + (int) (Z + 90));
            player(s).teleportTo(s.overworld(), X - 30, -45, Z - 55, -10, 22);
        })));
        st.add(step(40, (mc, s) -> s.execute(() -> {
            // the chunks first: a forceload only queues them, and a /fill over chunks not yet loaded does nothing (run
            // first in a fresh world, beachhead once got no sea and no beach at all and its craft "landed" on grass)
            for (int cx = ((int) X - 220) >> 4; cx <= ((int) X + 120) >> 4; cx++)
                for (int cz = ((int) Z - 90) >> 4; cz <= ((int) Z + 90) >> 4; cz++) s.overworld().getChunk(cx, cz);
            for (int x = (int) X - 200; x < X; x += 50)                // the sea west of the coast, three blocks deep
                command(s, "fill " + x + " -63 " + (int) (Z - 70) + " " + Math.min((int) X - 1, x + 49) + " -61 " + (int) (Z + 70) + " water");
            if (variant.equals("cliff")) {                           // a sheer cliff out of the water, 8 high
                command(s, "fill " + (int) X + " -63 " + (int) (Z - 70) + " " + (int) (X + 30) + " -53 " + (int) (Z + 70) + " stone");
                command(s, "fill " + (int) X + " -52 " + (int) (Z - 70) + " " + (int) (X + 30) + " -52 " + (int) (Z + 70) + " grass_block");
                return;
            }
            command(s, "fill " + (int) X + " -61 " + (int) (Z - 70) + " " + (int) (X + 30) + " -61 " + (int) (Z + 70) + " sand");
            command(s, "fill " + (int) (X + 4) + " -60 " + (int) (Z - 70) + " " + (int) (X + 30) + " -60 " + (int) (Z + 70) + " sand");   // the beach rises
            command(s, "fill " + (int) (X + 1) + " -60 " + (int) (Z - 70) + " " + (int) (X + 3) + " -60 " + (int) (Z + 70) + " sand_slab");
        })));
        st.add(step(80, (mc, s) -> s.execute(() -> {
            dev.octocraft.war.navy.Fleets.TEST_COAST = X;
            ServerPlayer p = player(s);
            var w = dev.octocraft.world.OctoWorldData.get(s).state;
            if (w.nationOf(p.getUUID()) == null) dev.octocraft.world.TerritoryService.createNation(p, "Blueland", 0x3B6FD9, "british");
            var blue = w.nationOf(p.getUUID());
            var LS = dev.octocraft.war.navy.ShipClass.CLIPPER;
            var lands = navyFleet(s, blue.id, "Force O", X - 60, Z, LS, LS, dev.octocraft.war.navy.ShipClass.MAN_OF_WAR);
            var d = fieldDiv(s, blue.id, "1st Marines", X - 62, Z, "marines", "marines", "marines", "marines", "light_infantry", "light_infantry",
                    "artillery", "+hq");
            beachDiv = d.id;
            beachWatching = true;
            if (variant.equals("opposed")) {                        // the defenders: a company dug in on the dunes
                var red = new dev.octocraft.world.Nation(java.util.UUID.randomUUID(), "Coastland", 0xC03030, java.util.UUID.randomUUID());
                red.culture = "german";
                w.nations.put(red.id, red);
                w.setRelation(blue.id, red.id, dev.octocraft.world.Relation.WAR);
                var def = fieldDiv(s, red.id, "Kuestenwache", X + 45, Z, "light_infantry", "light_infantry", "rifle_company");
                def.facing = 90;                                    // facing the sea (west)
                foe[0] = def.id;
                start[0] = def.men;
                start[1] = d.men;
            }
            log(name + ": embark -> " + dev.octocraft.war.navy.Fleets.embark(w, List.of(lands), List.of(lands.id.toString(), d.id.toString())));
            dev.octocraft.war.navy.Fleets.command(p, dev.octocraft.war.navy.Fleets.Op.MISSION.ordinal(), List.of(lands.id.toString()),
                    List.of(X + 30, Z), "INVASION", false);
            dev.octocraft.network.OctoNetwork.syncAll(s);
        })));
        for (int t = 100; t <= 2400; t += t < 800 ? 20 : 60) {
            final int tt = t;
            st.add(step(t, (mc, s) -> s.execute(() -> beachLog(s, X, (tt - 80) / 20 + " s"))));
        }
        st.add(step(110, (mc, s) -> s.execute(() -> {            // a spectator's camera over the water, looking at the beach
            ServerPlayer p = player(s);
            p.getAbilities().flying = true;                        // creative, hovering (a spectator unpacks nothing)
            p.onUpdateAbilities();
            p.teleportTo(s.overworld(), X - 28, -54, Z - 30, -42, 14);
        })));
        int[] shots = {240, 330, 400, 470, 560, 700};
        for (int k = 0; k < shots.length; k++) {
            final int kk = k;
            st.add(step(shots[k], (mc, s) -> shot(mc, "oc_" + name + "_" + kk)));
        }
        st.add(step(2410, (mc, s) -> s.execute(() -> {
            var w = dev.octocraft.world.OctoWorldData.get(s).state;
            var d = w.divisions.stream().filter(x -> x.id.equals(beachDiv)).findFirst().orElse(null);
            int[] last = BEACH.getOrDefault((2360 - 80) / 20 + " s", new int[4]);
            // men rode the craft at some point: seen in a sample, or by the server-tick watch (see beachRode)
            boolean craft = beachRode || BEACH.entrySet().stream().anyMatch(e -> e.getValue()[1] > 0);
            beachWatching = false;
            int tanksAshore = 0;
            for (var e : s.overworld().getAllEntities())
                if (e instanceof dev.octocraft.vehicle.VehicleEntity v && !v.isRemoved() && v.model().startsWith("fgun") && v.getX() > X + 2) tanksAshore++;
            int craftLeft = 0;
            for (var e : s.overworld().getAllEntities())
                if (e instanceof dev.octocraft.vehicle.VehicleEntity v && !v.isRemoved() && v.beachCraft()) craftLeft++;
            boolean ok;
            String extra = ", craft left " + craftLeft;
            if (variant.equals("cliff")) {                          // no beach: the landing gives up in time, nobody left aboard or adrift
                ok = d != null && !d.afloat() && d.embarked.isEmpty() && craft && last[1] == 0 && craftLeft == 0
                        && tanksAshore == 0 && last[2] >= Math.max(1, last[0] * 0.8);   // men climb up; guns can't
            } else if (variant.equals("opposed")) {                 // a fight on the beach: both sides take losses, the landing completes
                var def = w.divisions.stream().filter(x -> x.id.equals(foe[0])).findFirst().orElse(null);
                int defLost = start[0] - (def == null ? 0 : def.men), ownLost = d == null ? start[1] : start[1] - d.men;
                extra += ", defenders lost " + defLost + " of " + start[0] + ", attackers lost " + ownLost + " of " + start[1];
                ok = d != null && !d.afloat() && d.embarked.isEmpty() && craft && defLost > 0 && craftLeft == 0;
            } else ok = d != null && !d.afloat() && d.embarked.isEmpty() && craft && last[2] >= Math.max(1, last[0] * 0.8) && tanksAshore > 0
                    && craftLeft == 0;
            pass(name, ok, "ashore: division " + (d == null ? "gone" : d.status + " afloat " + d.afloat()) + ", men " + last[2] + " of " + last[0]
                    + " on the sand, rode the craft " + craft + ", field guns ashore " + tanksAshore + extra);
            dev.octocraft.war.navy.Fleets.TEST_COAST = Double.NaN;
        })));
        return st;
    }

    // ---------------------------------------------------------------- 0.3 military: fodder, rations, cavalry, generals

    /** a nation for a test of its own (no player in it, so other scenarios' divisions and towns don't count) */
    private static dev.octocraft.world.Nation testNation(MinecraftServer s, String name, String culture, int colour) {
        var w = dev.octocraft.world.OctoWorldData.get(s).state;
        var n = new dev.octocraft.world.Nation(java.util.UUID.randomUUID(), name, colour, java.util.UUID.randomUUID());
        n.culture = culture;
        w.nations.put(n.id, n);
        dev.octocraft.war.Formations.ensure(w);
        return n;
    }

    /** a division in the field whose home is a real town (it refits and returns there) */
    private static dev.octocraft.war.Division homeDiv(MinecraftServer s, java.util.UUID nation, java.util.UUID home, String name, double x, double z,
                                                      String... line) {
        var w = dev.octocraft.world.OctoWorldData.get(s).state;
        var f = fieldDiv(s, nation, name, x, z, line);
        w.divisions.remove(f);
        var d = new dev.octocraft.war.Division(f.id, nation, home, "test", name, f.slots, f.men, 0);
        d.x = x; d.z = z; d.placed = true;
        d.returnIdle = false;                                   // test divisions stay where they are put (war.Barracks)
        w.divisions.add(d);
        return d;
    }

    private static dev.octocraft.war.Division byId(MinecraftServer s, java.util.UUID id) {
        for (var d : dev.octocraft.world.OctoWorldData.get(s).state.divisions) if (d.id.equals(id)) return d;
        return null;
    }

    /** no food or fodder of any kind left in the town's stockpile */
    private static void clearFood(TownState ts) {
        ts.stockpile.keySet().removeIf(k -> dev.octocraft.war.Logistics.foodValue(k) > 0 || dev.octocraft.war.Logistics.fodderValue(k) > 0);
    }

    /**
     * B7: horses eat fodder. A cavalry division beside a town with hay refills its fodder from the hay (an infantry one
     * has none to eat); with no fodder left it marches at a crawl and its ammunition comes up at half the rate.
     */
    private static List<Step> fodderSteps() {
        List<Step> st = new ArrayList<>();
        final int X = 620000;
        java.util.UUID[] ids = new java.util.UUID[3];                 // town, cavalry, infantry
        double[] speeds = new double[2];
        int[] hay = new int[1];
        boolean[] ok = {true};
        java.util.function.BiConsumer<Boolean, String> check = (good, what) -> {
            log("fodder: " + (good ? "ok " : "WRONG ") + what);
            if (!good) ok[0] = false;
        };
        st.add(step(0, (mc, s) -> s.execute(() -> {
            var n = testNation(s, "Fodderland", "french", 0x887733);
            TownRecord t = testCity(s, new BlockPos(X, 0, 0), "Haystadt", false);
            giveTown(s, "Haystadt", n.id);
            ids[0] = t.id();
            TownState ts = TownData.get(s).state(t.id());
            clearFood(ts);
            ts.stockpile.put("minecraft:hay_block", 20);
            ts.stockpile.put("minecraft:bread", 200);
            ts.stockpile.put("octocraft:small_arms_ammo", 200);
            var cav = homeDiv(s, n.id, t.id(), "Fodder Horse", X + 40, 40, "cavalry", "cavalry", "heavy_cavalry");
            var foot = homeDiv(s, n.id, t.id(), "Fodder Foot", X - 40, 40, "militia", "militia");
            ids[1] = cav.id;
            ids[2] = foot.id;
            cav.fodder = 0.1;
            check.accept(dev.octocraft.war.Logistics.horses(cav) == 24 && dev.octocraft.war.Logistics.fodderLoad(cav) == 12,
                    "cavalry horses " + dev.octocraft.war.Logistics.horses(cav) + ", fodder load " + dev.octocraft.war.Logistics.fodderLoad(cav));
            check.accept(dev.octocraft.war.Logistics.fodderLoad(foot) == 0, "infantry needs no fodder");
            check.accept(!dev.octocraft.war.Logistics.fullLoad(cav).containsKey("minecraft:wheat")
                    && !dev.octocraft.war.Logistics.fullLoad(cav).containsKey("minecraft:bread"), "ammunition load is ammunition only: " + dev.octocraft.war.Logistics.fullLoad(cav));
            player(s).teleportTo(s.overworld(), X - 3000, 100, 0, 0, 0);    // nobody near: the field maths, no soldiers
        })));
        st.add(step(300, (mc, s) -> s.execute(() -> {                  // a resupply (every 10 s) has come round
            var cav = byId(s, ids[1]);
            TownState ts = TownData.get(s).state(ids[0]);
            hay[0] = ts.stockpile.getOrDefault("minecraft:hay_block", 0);
            check.accept(cav != null && cav.fodder > 0.9, "fodder refilled to " + (cav == null ? "-" : String.format("%.2f", cav.fodder)));
            check.accept(hay[0] < 20, "hay eaten: " + hay[0] + " of 20 bales left");
            check.accept(byId(s, ids[2]).fodder >= 0.99, "infantry fodder untouched");
            // now the hay runs out
            clearFood(ts);
            ts.stockpile.put("minecraft:bread", 200);
            speeds[0] = dev.octocraft.war.Field.speed(cav, dev.octocraft.war.Field.Terrain.PLAINS);
            cav.fodder = 0;
            cav.supply = 0.5;
            speeds[1] = dev.octocraft.war.Field.speed(cav, dev.octocraft.war.Field.Terrain.PLAINS);
            check.accept(speeds[1] < speeds[0] * 0.6, String.format("starved horses: %.2f blocks/s instead of %.2f", speeds[1], speeds[0]));
            check.accept(dev.octocraft.war.Logistics.fodderFactor(cav) == 0, "no fodder: no charge, cavalry fights at half");
            // one resupply now: ammunition 0.5 -> 0.75 at half rate (with fodder it would be 1)
            dev.octocraft.war.Logistics.resupply(s, dev.octocraft.world.OctoWorldData.get(s).state, cav, new ArrayList<>(OctoWorld.get(s).towns()));
            log("fodder: " + dev.octocraft.war.Logistics.readout(cav.supply, cav.food, cav.fodder, dev.octocraft.war.Logistics.horses(cav)));
            check.accept(cav.supply > 0.7 && cav.supply < 0.8, String.format("ammunition at half rate without fodder: %.3f", cav.supply));
            check.accept(cav.fodder == 0, "no fodder in store: none refilled");
            pass("fodder", ok[0], "horses eat fodder, fodder refills from hay, starved horses slow the division and its supply");
        })));
        st.add(step(310, (mc, s) -> {}));
        return st;
    }

    /**
     * C26: food upkeep. A division refills its rations from any food the town stocks (stew and hardtack, no bread) while
     * it has no ammunition to draw; then ammunition comes up with no food in store (hunger no longer blocks it); then,
     * out of reach of any town, it starves: men lost and morale sapped beside a well-fed twin.
     */
    private static List<Step> rationSteps() {
        List<Step> st = new ArrayList<>();
        final int X = 640000;
        java.util.UUID[] ids = new java.util.UUID[3];                 // town, hungry, fed twin
        int[] men = new int[2];
        int[] stew = new int[1];
        boolean[] ok = {true};
        java.util.function.BiConsumer<Boolean, String> check = (good, what) -> {
            log("rations: " + (good ? "ok " : "WRONG ") + what);
            if (!good) ok[0] = false;
        };
        st.add(step(0, (mc, s) -> s.execute(() -> {
            var n = testNation(s, "Rationland", "german", 0x557799);
            TownRecord t = testCity(s, new BlockPos(X, 0, 0), "Breadholm", false);
            giveTown(s, "Breadholm", n.id);
            ids[0] = t.id();
            TownState ts = TownData.get(s).state(t.id());
            clearFood(ts);
            ts.stockpile.remove("octocraft:small_arms_ammo");
            ts.stockpile.put("octocraft:stew", 30);
            ts.stockpile.put("octocraft:hardtack", 10);
            var d = homeDiv(s, n.id, t.id(), "Ration Foot", X + 40, 40, "militia", "militia", "militia", "militia");
            d.food = 0.2;
            d.supply = 0.4;
            ids[1] = d.id;
            var twin = homeDiv(s, n.id, t.id(), "Fed Foot", X + 3000, 3000, "militia", "militia", "militia", "militia");
            ids[2] = twin.id;
            check.accept(dev.octocraft.war.Logistics.foodValue("octocraft:stew") > 0 && dev.octocraft.war.Logistics.foodValue("octocraft:curry") > 0,
                    "period dishes count as rations");
            player(s).teleportTo(s.overworld(), X - 3000, 100, 0, 0, 0);
        })));
        st.add(step(300, (mc, s) -> s.execute(() -> {
            var d = byId(s, ids[1]);
            TownState ts = TownData.get(s).state(ids[0]);
            stew[0] = ts.stockpile.getOrDefault("octocraft:stew", 0) + ts.stockpile.getOrDefault("octocraft:hardtack", 0);
            check.accept(d.food > 0.9, String.format("rations refilled from stew and hardtack: food %.2f, dishes left %d of 40", d.food, stew[0]));
            check.accept(stew[0] < 40, "the dishes were eaten");
            check.accept(d.supply < 0.45, String.format("no ammunition in store: ammunition stays %.2f", d.supply));
            // now ammunition and no food at all
            clearFood(ts);
            ts.stockpile.put("octocraft:small_arms_ammo", 200);
            d.food = 0;
        })));
        st.add(step(520, (mc, s) -> s.execute(() -> {
            var d = byId(s, ids[1]);
            check.accept(d.supply > 0.9, String.format("ammunition refilled with no food in store: %.2f (food %.2f)", d.supply, d.food));
            check.accept(dev.octocraft.war.Logistics.foodFactor(d) < 0.8, "hungry men fight at " + Math.round(dev.octocraft.war.Logistics.foodFactor(d) * 100) + "%");
            // out of reach of the town, beside its well-fed twin
            d.x = X + 3000;
            d.z = 3060;
            d.order = dev.octocraft.war.Order.hold();
            var twin = byId(s, ids[2]);
            d.org = d.orgMax();
            twin.org = twin.orgMax();
            men[0] = d.men;
            men[1] = twin.men;
        })));
        st.add(step(1240, (mc, s) -> s.execute(() -> {
            var d = byId(s, ids[1]);
            var twin = byId(s, ids[2]);
            int lost = d == null ? men[0] : men[0] - d.men;
            check.accept(lost > 0, "starving: " + lost + " of " + men[0] + " men lost in 36 s");
            check.accept(twin != null && twin.men == men[1], "the fed twin lost nobody");
            check.accept(d != null && twin != null && d.orgShare() < twin.orgShare() - 0.05,
                    String.format("morale: starving %.2f, fed %.2f", d == null ? 0 : d.orgShare(), twin == null ? 0 : twin.orgShare()));
            pass("rations", ok[0], "any food feeds the men, food and ammunition refill apart, hunger costs men and morale");
        })));
        st.add(step(1250, (mc, s) -> {}));
        return st;
    }

    /**
     * The army designer: the new unit types exist with their figures; each playable culture has exactly one own unit,
     * refused to other cultures; a design is saved (with its quality), survives a save round trip, is duplicated,
     * renamed and deleted; the starter formations are present and fixed; the 16+4 cap holds; raising from a design
     * gives a division of exactly those units and charges its coins and kit; raising several at once (and stopping when
     * the treasury runs out); a cheap militia horde against a small veteran elite, per man.
     */
    private static List<Step> armyBuilderSteps() {
        List<Step> st = new ArrayList<>();
        final int X = 740000;
        boolean[] ok = {true};
        java.util.function.BiConsumer<Boolean, String> check = (good, what) -> {
            log("armybuilder: " + (good ? "ok " : "WRONG ") + what);
            if (!good) ok[0] = false;
        };
        st.add(step(0, (mc, s) -> s.execute(() -> {
            var w = dev.octocraft.world.OctoWorldData.get(s).state;
            // ---- the roster
            for (String id : List.of("light_infantry", "light_company", "rifle_company", "grenadiers", "militia", "marines", "engineers",
                    "cavalry", "lancers", "dragoons", "heavy_cavalry", "mounted_rifles", "artillery", "artillery_company", "siege_battery",
                    "howitzer_battery", "rocket_battery", "gatling_section", "hq", "supply_company")) {
                var u = dev.octocraft.war.UnitType.get(id);
                check.accept(u != null && u.profile().cost() > 0 && (u.support() || u.stats().soft() > 0),
                        id + (u == null ? " missing" : ": " + u.name() + ", cost " + u.profile().cost() + ", range " + u.profile().fireRange()
                                + ", reload " + u.profile().reload() + ", charge " + u.profile().chargeBonus()));
                if (u != null) for (String item : u.equipment().keySet())
                    check.accept(net.minecraft.core.registries.BuiltInRegistries.ITEM.getOptional(net.minecraft.resources.ResourceLocation.parse(item)).isPresent(),
                            id + " needs a real item: " + item);
            }
            check.accept(dev.octocraft.war.UnitType.get("lancers").profile().chargeBonus() > dev.octocraft.war.UnitType.get("cavalry").profile().chargeBonus(),
                    "lancers charge harder than hussars");
            check.accept(dev.octocraft.war.UnitType.get("rocket_battery").profile().indirect() && dev.octocraft.war.UnitType.get("rocket_battery").profile().shock() > 1.5,
                    "rockets fire over cover and shake morale");
            check.accept(dev.octocraft.war.UnitType.get("gatling_section").profile().cost() >= 50, "the machine guns are dear");
            check.accept(dev.octocraft.war.UnitType.get("siege_battery").profile().vsWorks() > 2, "siege guns against works");
            check.accept(dev.octocraft.war.UnitType.get("guard_infantry").profile().reload() < dev.octocraft.war.UnitType.get("light_infantry").profile().reload(),
                    "the needle gun loads faster");
            for (String c : List.of("dutch", "french", "german", "italian", "british", "japanese", "russian", "swedish", "ottoman", "south_american",
                    "chinese", "american", "austrian", "spanish")) {
                var own = dev.octocraft.war.UnitType.ALL.values().stream().filter(u -> c.equals(u.culture())).toList();
                check.accept(own.size() == 1, c + " has its own unit: " + own.stream().map(u -> u.name()).toList());
            }
            // ---- the nation and its starter formations
            var n = testNation(s, "Designland", "german", 0x445566);
            n.treasury = 100000;
            n.laws.put("conscription", "total_mobilisation");
            var starters = dev.octocraft.war.ArmyBuilder.designs(w, n.id);
            check.accept(starters.size() == 4 && starters.stream().allMatch(dev.octocraft.war.Formations::builtIn), "four starter formations: "
                    + starters.stream().map(t -> t.name).toList());
            // ---- save a design (with the culture's own unit and the quality dials)
            List<String> slots = new ArrayList<>(java.util.Collections.nCopies(20, ""));
            slots.set(0, "guard_infantry"); slots.set(1, "guard_infantry"); slots.set(2, "howitzer_battery"); slots.set(3, "lancers");
            slots.set(16, "hq");
            List<String> payload = new ArrayList<>(slots);
            payload.add("VETERAN|FINE|FULL");
            String err = dev.octocraft.war.ArmyBuilder.save(w, n, "", "Garde-Korps", payload);
            check.accept(err == null, "design saved: " + err);
            var design = dev.octocraft.war.ArmyBuilder.byName(w, n.id, "Garde-Korps");
            check.accept(design != null && design.slots().equals(slots) && design.quality.training() == dev.octocraft.war.ArmyQuality.Training.VETERAN
                    && design.quality.arms() == dev.octocraft.war.ArmyQuality.Arms.FINE, "saved with its units and quality");
            // another culture's unit: refused in a design
            List<String> zou = new ArrayList<>(slots);
            zou.set(4, "zouaves");
            err = dev.octocraft.war.ArmyBuilder.save(w, n, "", "Borrowed", zou);
            check.accept(err != null && err.contains("French"), "a German nation can't design with Zouaves: " + err);
            // the cap: 16 line slots, 4 support slots
            List<String> over = new ArrayList<>(slots);
            over.set(17, "grenadiers");
            err = dev.octocraft.war.ArmyBuilder.save(w, n, "", "Overfull", over);
            check.accept(err != null && err.contains("line slot"), "16 line slots only: " + err);
            // ---- save round trip
            var back = dev.octocraft.world.WorldSnapshot.fromTag(w.toTag());
            var again = dev.octocraft.war.ArmyBuilder.byName(back, n.id, "Garde-Korps");
            check.accept(again != null && again.slots().equals(slots) && again.quality.equals(design.quality), "the design survives a save");
            var oldTag = design.toTag();
            oldTag.remove("quality");
            check.accept(dev.octocraft.war.DivisionTemplate.fromTag(oldTag).quality.standard(), "an old design without quality loads at the standard");
            // ---- duplicate, rename, delete; the starters are fixed
            err = dev.octocraft.war.ArmyBuilder.duplicate(w, n, design.id.toString(), "");
            var copy = dev.octocraft.war.ArmyBuilder.byName(w, n.id, "Copy of Garde-Korps");
            check.accept(err == null && copy != null && copy.slots().equals(slots) && copy.quality.equals(design.quality), "duplicated: " + err);
            if (copy != null) {
                err = dev.octocraft.war.ArmyBuilder.rename(w, n, copy.id.toString(), "Garde-Korps");
                check.accept(err != null, "a second design of the same name refused: " + err);
                err = dev.octocraft.war.ArmyBuilder.rename(w, n, copy.id.toString(), "Reserve-Korps");
                check.accept(err == null && copy.name.equals("Reserve-Korps"), "renamed: " + err);
                err = dev.octocraft.war.ArmyBuilder.delete(w, n, copy.id.toString());
                check.accept(err == null && dev.octocraft.war.ArmyBuilder.byName(w, n.id, "Reserve-Korps") == null, "deleted: " + err);
            }
            var line = dev.octocraft.war.ArmyBuilder.byName(w, n.id, "Line Regiment");
            check.accept(dev.octocraft.war.ArmyBuilder.delete(w, n, line.id.toString()) != null
                    && dev.octocraft.war.ArmyBuilder.rename(w, n, line.id.toString(), "Mine") != null
                    && dev.octocraft.war.ArmyBuilder.save(w, n, line.id.toString(), "Mine", payload) != null, "the starter formations are fixed");
            err = dev.octocraft.war.ArmyBuilder.duplicate(w, n, line.id.toString(), "My Line");
            check.accept(err == null && dev.octocraft.war.ArmyBuilder.byName(w, n.id, "My Line") != null, "a starter formation can be duplicated: " + err);
            dev.octocraft.war.Formations.ensure(w);
            check.accept(dev.octocraft.war.ArmyBuilder.byName(w, n.id, "My Line") != null && dev.octocraft.war.ArmyBuilder.byName(w, n.id, "Garde-Korps") != null,
                    "the starter formations' upkeep keeps the nation's own designs");
            // ---- a cheap horde and a small elite, per man
            List<String> horde = new ArrayList<>(java.util.Collections.nCopies(16, "militia"));
            var cheap = dev.octocraft.war.DivisionStats.of(horde, List.of("hq"), dev.octocraft.war.ArmyQuality.parse("RAW|OLD|WAR"));
            List<String> guards = new ArrayList<>(java.util.Collections.nCopies(6, "guard_infantry"));
            var elite = dev.octocraft.war.DivisionStats.of(guards, List.of("hq"), dev.octocraft.war.ArmyQuality.parse("VETERAN|FINE|UNDER"));
            log(String.format("armybuilder: horde %d men, %d coins (%.1f a man), attack %.0f (%.2f a man), morale %.0f, train %ds; elite %d men, %d coins (%.1f a man), attack %.0f (%.2f a man), morale %.0f, train %ds",
                    cheap.men, cheap.cost, cheap.costPerMan(), cheap.soft, cheap.soft / cheap.men, cheap.org, cheap.trainSeconds,
                    elite.men, elite.cost, elite.costPerMan(), elite.soft, elite.soft / elite.men, elite.org, elite.trainSeconds));
            check.accept(cheap.men > 2 * elite.men, "the horde is large: " + cheap.men + " men against " + elite.men);
            check.accept(cheap.costPerMan() * 4 < elite.costPerMan(), "the horde is cheap per man");
            check.accept(elite.soft / elite.men > 1.5 * cheap.soft / cheap.men && elite.org > 1.5 * cheap.org, "the elite is far stronger per man and steadier");
            check.accept(cheap.equipment.containsKey("octocraft:musket") && !cheap.equipment.containsKey("octocraft:rifle"), "old arms: muskets");
            check.accept(elite.equipment.getOrDefault("octocraft:gun_parts", 0) > 0, "picked arms need spare gun parts");
            check.accept(elite.trainSeconds > 2 * cheap.trainSeconds, "veterans take far longer to train");
            var std = dev.octocraft.war.DivisionStats.of(guards, List.of("hq"));
            check.accept(std.men == 6 * 8 + 6 && elite.men < std.men, "understrength companies: " + elite.men + " of " + std.men);
        })));
        st.add(step(5, (mc, s) -> s.execute(() -> {
            var w = dev.octocraft.world.OctoWorldData.get(s).state;
            var n = w.nations.values().stream().filter(x -> x.name.equals("Designland")).findFirst().orElseThrow();
            testCity(s, new BlockPos(X, 0, 0), "Entwurfstadt", false, "barracks", "barracks", "barracks", "barracks",
                    "barracks", "barracks", "barracks", "barracks", "workers_housing");
            giveTown(s, "Entwurfstadt", n.id);
            TownRecord t = townNamed(s, "Entwurfstadt");
            TownState ts = TownData.get(s).state(t.id());
            ts.population = 2000;
            dev.octocraft.town.TownService.recompute(ts);
            log("armybuilder: barracks beds " + (ts.stats == null ? 0 : ts.stats.barracks));
            var design = dev.octocraft.war.ArmyBuilder.byName(w, n.id, "Garde-Korps");
            var d = design.stats();
            d.equipment.forEach((k, c) -> ts.stockpile.merge(k, c * 5, Integer::sum));
            // a design holding another culture's unit (from an old save, say) is refused at the raise
            var foreign = new dev.octocraft.war.DivisionTemplate(java.util.UUID.randomUUID(), n.id, "Foreign");
            List<String> fs = new ArrayList<>(design.slots());
            fs.set(5, "cossacks");
            foreign.setSlots(fs);
            w.templates.add(foreign);
            String err = dev.octocraft.war.ArmyService.train(s, w, n, foreign.id.toString(), t.id().toString());
            check.accept(err != null && err.contains("Russian"), "Cossacks refused to a German nation: " + err);
            w.templates.remove(foreign);
            // raise one
            double coins = n.treasury;
            int rifles = ts.stockpile.getOrDefault("octocraft:rifle", 0), parts = ts.stockpile.getOrDefault("octocraft:gun_parts", 0);
            double payBefore = dev.octocraft.world.law.Treasury.spendingPerDay(w, n);
            int before = w.divisions.size();
            err = dev.octocraft.war.ArmyService.train(s, w, n, design.id.toString(), t.id().toString());
            check.accept(err == null && w.divisions.size() == before + 1, "raised from the design: " + err);
            if (err == null) {
                var div = w.divisions.getLast();
                check.accept(div.slots.equals(design.slots()), "exactly the design's units: " + div.slots);
                check.accept(div.men == d.men && div.quality.equals(design.quality.encode()), div.men + " men, quality " + div.quality);
                check.accept(Math.abs(coins - n.treasury - d.cost) < 1e-6, "charged " + d.cost + " coins");
                check.accept(rifles - ts.stockpile.getOrDefault("octocraft:rifle", 0) == d.equipment.get("octocraft:rifle")
                        && parts - ts.stockpile.getOrDefault("octocraft:gun_parts", 0) == d.equipment.get("octocraft:gun_parts"), "took its kit from the town");
                check.accept(div.xp > dev.octocraft.war.Division.TRAINED_XP, "veterans start seasoned: xp " + div.xp);
                check.accept(div.stats().org > dev.octocraft.war.DivisionStats.of(design.lineList(), design.supportList()).org, "the division carries its quality into the field");
                var dt = dev.octocraft.world.WorldSnapshot.fromTag(w.toTag()).divisions.stream().filter(x -> x.id.equals(div.id)).findFirst().orElse(null);
                check.accept(dt != null && dt.quality.equals(div.quality), "its quality survives a save");
                check.accept(dev.octocraft.world.law.Treasury.spendingPerDay(w, n) > payBefore, "its men draw pay");
            }
            // raise two more at once
            before = w.divisions.size();
            var r = dev.octocraft.war.ArmyBuilder.raise(s, w, n, design.id.toString(), t.id().toString(), 2);
            check.accept(r.raised() == 2 && w.divisions.size() == before + 2, "raised 2 at once: " + r);
            // the purse runs out part-way
            n.treasury = d.cost + 1;
            r = dev.octocraft.war.ArmyBuilder.raise(s, w, n, design.id.toString(), t.id().toString(), 3);
            check.accept(r.raised() == 1 && r.stopped() != null && r.stopped().contains("coins"), "raising 3 with coins for 1: " + r);
            pass("armybuilder", ok[0], "new units, culture units, saved designs with quality, raised once and many times, horde and elite");
        })));
        st.add(step(10, (mc, s) -> {}));
        return st;
    }

    /**
     * B8, Q9, C27: the Cavalry Brigade, the fourth formation, raises hussars, cuirassiers, dragoons and horse artillery;
     * a Line Regiment short of supply wagons is refused with a message that says where wagons are made, and is raised
     * once the Armoury's wagons are in store.
     */
    private static List<Step> cavalrySteps() {
        List<Step> st = new ArrayList<>();
        final int X = 660000;
        boolean[] ok = {true};
        java.util.function.BiConsumer<Boolean, String> check = (good, what) -> {
            log("cavalry: " + (good ? "ok " : "WRONG ") + what);
            if (!good) ok[0] = false;
        };
        st.add(step(0, (mc, s) -> s.execute(() -> {
            var w = dev.octocraft.world.OctoWorldData.get(s).state;
            var n = testNation(s, "Horseland", "french", 0x336699);
            n.treasury = 100000;                                  // raising costs coins (the army designer)
            TownRecord t = testCity(s, new BlockPos(X, 0, 0), "Rosshof", false, "barracks", "barracks", "barracks", "barracks", "workers_housing");
            giveTown(s, "Rosshof", n.id);
            t = townNamed(s, "Rosshof");
            TownState ts = TownData.get(s).state(t.id());
            ts.population = 600;
            dev.octocraft.town.TownService.recompute(ts);
            log("cavalry: barracks beds " + (ts.stats == null ? 0 : ts.stats.barracks));
            var tiers = dev.octocraft.war.Formations.Tier.values();
            check.accept(tiers.length == 4 && w.templates.stream().filter(x -> x.nation.equals(n.id)).count() == 4, "four formations for the nation");
            var cav = w.templates.stream().filter(x -> x.nation.equals(n.id) && x.name.equals("Cavalry Brigade")).findFirst().orElseThrow();
            var line = w.templates.stream().filter(x -> x.nation.equals(n.id) && x.name.equals("Line Regiment")).findFirst().orElseThrow();
            for (String u : List.of("cavalry", "heavy_cavalry", "dragoons", "artillery_company"))
                check.accept(cav.slots().contains(u), "the Cavalry Brigade has " + dev.octocraft.war.UnitType.get(u).name());
            // everything the two need, but no supply wagons
            cav.stats().equipment.forEach((k, c) -> ts.stockpile.merge(k, c, Integer::sum));
            line.stats().equipment.forEach((k, c) -> ts.stockpile.merge(k, c, Integer::sum));
            ts.stockpile.remove("octocraft:truck");
            String err = dev.octocraft.war.ArmyService.train(s, w, n, line.id.toString(), t.id().toString());
            check.accept(err != null && err.contains("Supply Wagon") && err.contains("Armoury"), "no wagons: " + err);
            // the Armoury makes them
            var arm = dev.octocraft.town.BuildingTypes.get(dev.octocraft.Octocraft.id("armoury")).orElseThrow().type().production().orElseThrow();
            var wagon = arm.recipe("supply_wagon");
            check.accept(wagon != null && wagon.outputs().keySet().stream().anyMatch(q -> q.toString().contains("truck")), "the Armoury has a supply wagon line");
            ts.stockpile.put("octocraft:truck", line.stats().equipment.getOrDefault("octocraft:truck", 0));
            err = dev.octocraft.war.ArmyService.train(s, w, n, line.id.toString(), t.id().toString());
            check.accept(err == null, "Line Regiment raised with the wagons: " + err);
            err = dev.octocraft.war.ArmyService.train(s, w, n, cav.id.toString(), t.id().toString());
            check.accept(err == null, "Cavalry Brigade raised: " + err);
            var d = w.divisions.stream().filter(x -> x.nation.equals(n.id) && x.name.contains("Cavalry Brigade")).findFirst().orElse(null);
            if (d != null) {
                var stats = d.stats();
                check.accept(stats.speed >= 8, "it marches at " + Math.round(stats.speed) + " km/h");
                check.accept(dev.octocraft.war.Logistics.horses(d) >= 60, "horses to feed: " + dev.octocraft.war.Logistics.horses(d));
                check.accept(stats.bonuses.stream().anyMatch(b -> b.name().equals("Guns and the charge")), "guns and the charge: " + stats.bonuses.stream().map(b -> b.name()).toList());
                check.accept(dev.octocraft.war.Field.symbol(d.slots).equals("cavalry"), "a cavalry counter on the map");
            }
            pass("cavalry", ok[0], "the fourth formation raises all four mounted arms; wagons are asked for and made");
        })));
        st.add(step(10, (mc, s) -> {}));
        return st;
    }

    /**
     * Q10: generals. Raised and named (a bad name refused, a blank one given a period name), renamed, one to a division;
     * a general's division hits harder than its twin without one; battles counted; killed when the division is
     * destroyed; the generals (and a rename) survive a save round trip.
     */
    private static List<Step> generalSteps() {
        List<Step> st = new ArrayList<>();
        final int X = 680000;
        java.util.UUID[] ids = new java.util.UUID[6];                 // blue nation, general, blue A, blue B, red 1, red 2
        boolean[] ok = {true};
        java.util.function.BiConsumer<Boolean, String> check = (good, what) -> {
            log("generals: " + (good ? "ok " : "WRONG ") + what);
            if (!good) ok[0] = false;
        };
        st.add(step(0, (mc, s) -> s.execute(() -> {
            var w = dev.octocraft.world.OctoWorldData.get(s).state;
            var blue = testNation(s, "Generalia", "british", 0x2255AA);
            var red = testNation(s, "Foemark", "german", 0xAA2222);
            w.setRelation(blue.id, red.id, dev.octocraft.world.Relation.WAR);
            ids[0] = blue.id;
            blue.treasury = 1000;
            String bad = dev.octocraft.war.Operations.raise(s, w, blue, "<General>");
            check.accept(bad != null, "a bad name is refused: " + bad);
            check.accept(dev.octocraft.war.Operations.raise(s, w, blue, "") == null, "raised with a period name");
            var auto = w.generals.getLast();
            check.accept(!auto.name.isBlank() && dev.octocraft.war.General.clean(auto.name) != null, "period name: " + auto.title() + " (" + auto.traitList() + ")");
            check.accept(dev.octocraft.war.Operations.raise(s, w, blue, "Hugh Cathcart") == null, "raised as Hugh Cathcart");
            var g = w.generals.getLast();
            ids[1] = g.id;
            check.accept(Math.abs(blue.treasury - (1000 - 2 * dev.octocraft.war.General.COST)) < 1e-6, "paid from the treasury: " + blue.treasury);
            check.accept(dev.octocraft.war.Operations.rename(w, blue, g.id.toString(), "Sir Hugh Fanshawe") == null && g.name.equals("Sir Hugh Fanshawe"), "renamed " + g.name);
            check.accept(dev.octocraft.war.Operations.rename(w, blue, g.id.toString(), "x".repeat(33)) != null, "a 33-letter name is refused");
            // two equal duels, one with the general (an aggressive old hand), one without
            g.traits.clear();
            g.traits.add(dev.octocraft.war.General.Trait.AGGRESSIVE);
            g.battles = 15;
            var a = fieldDiv(s, blue.id, "Gen Blue A", X, 0, "light_infantry", "light_infantry", "light_infantry", "light_infantry");
            var b = fieldDiv(s, blue.id, "Gen Blue B", X, 2000, "light_infantry", "light_infantry", "light_infantry", "light_infantry");
            var r1 = fieldDiv(s, red.id, "Gen Red 1", X + 30, 0, "light_infantry", "light_infantry", "light_infantry", "light_infantry");
            var r2 = fieldDiv(s, red.id, "Gen Red 2", X + 30, 2000, "light_infantry", "light_infantry", "light_infantry", "light_infantry");
            ids[2] = a.id; ids[3] = b.id; ids[4] = r1.id; ids[5] = r2.id;
            check.accept(dev.octocraft.war.Operations.assign(w, blue, g.id.toString(), a.id.toString()) == null, "assigned to " + a.name);
            check.accept(dev.octocraft.war.Operations.assign(w, blue, auto.id.toString(), a.id.toString()) == null && g.division == null
                    && a.id.equals(auto.division), "one general a division: the second relieves the first");
            dev.octocraft.war.Operations.assign(w, blue, g.id.toString(), a.id.toString());
            check.accept(auto.division == null && a.id.equals(g.division), "and back");
            for (var d : List.of(a, b)) {
                var o = new dev.octocraft.war.Order(dev.octocraft.war.Order.Type.ATTACK);
                o.points.add(new double[] {X + 30, d.z});
                d.order = o;
            }
            for (var d : List.of(r1, r2)) d.defenceTactic = dev.octocraft.war.Doctrine.Tactic.HOLD;   // they stand and take it
            // fire at will on both sides of both duels: fire by rank lands in volleys every Drill.RELOAD seconds at a
            // phase drawn from the unit's id, so over this 16-second window one duel could see a volley more than the
            // other (a 20% swing, more than the general's 15%) and the comparison would be luck
            for (var d : List.of(a, b, r1, r2)) d.fire = Drill.Fire.AT_WILL;
            check.accept(g.attackMul(a, true) > 1.2, String.format("attack x%.2f with %s", g.attackMul(a, true), g.title()));
            player(s).teleportTo(s.overworld(), X - 3000, 100, 0, 0, 0);
        })));
        st.add(step(320, (mc, s) -> s.execute(() -> {
            var w = dev.octocraft.world.OctoWorldData.get(s).state;
            var g = w.generals.stream().filter(x -> x.id.equals(ids[1])).findFirst().orElse(null);
            var r1 = byId(s, ids[4]);
            var r2 = byId(s, ids[5]);
            double hurt1 = r1 == null ? 2 : (1 - r1.orgShare()) + (1 - r1.equipment), hurt2 = r2 == null ? 2 : (1 - r2.orgShare()) + (1 - r2.equipment);
            for (int i = 2; i < 6; i++) {
                var d = byId(s, ids[i]);
                if (d != null) log(String.format("generals: %s at %.0f,%.0f org %.3f eq %.4f dug %.2f fatigue %.2f facing %.0f form %s/%s men %d live %s general %s", d.name, d.x - X, d.z, d.orgShare(), d.equipment,
                        d.entrench, d.fatigue, d.facing, d.formation, d.foot, d.men, d.deployed, d.general != null));
            }
            check.accept(hurt1 > hurt2, String.format("the general's enemy is hurt more: %.3f against %.3f", hurt1, hurt2));
            check.accept(g != null && g.battles > 15 && g.xp > 0, "battle on his record: " + (g == null ? "-" : g.battles + " battles, xp " + String.format("%.3f", g.xp)));
            // the save round trip
            var back = dev.octocraft.world.WorldSnapshot.fromTag(w.toTag());
            var g2 = back.generals.stream().filter(x -> x.id.equals(ids[1])).findFirst().orElse(null);
            check.accept(g2 != null && g != null && g2.name.equals("Sir Hugh Fanshawe") && g2.traits.equals(g.traits) && g2.battles == g.battles
                    && Math.abs(g2.xp - g.xp) < 1e-9 && ids[2].equals(g2.division), "saved and loaded: " + (g2 == null ? "-" : g2.title()));
            check.accept(back.generals.size() == w.generals.size(), "every general saved (" + back.generals.size() + ")");
            // his division destroyed: he falls
            dev.octocraft.war.General.ROLL = () -> 0.5;
            dev.octocraft.war.Operations.LAST_FATE = "";
            var a = byId(s, ids[2]);
            if (a != null) a.men = 0;
        })));
        st.add(step(400, (mc, s) -> s.execute(() -> {
            var w = dev.octocraft.world.OctoWorldData.get(s).state;
            dev.octocraft.war.General.ROLL = Math::random;
            boolean gone = w.generals.stream().noneMatch(x -> x.id.equals(ids[1]));
            check.accept(byId(s, ids[2]) == null && gone && dev.octocraft.war.Operations.LAST_FATE.equals("killed"),
                    "division destroyed, general " + dev.octocraft.war.Operations.LAST_FATE);
            pass("generals", ok[0], "raised, named, renamed, one to a division, better in battle, killed with his division, saved");
        })));
        st.add(step(410, (mc, s) -> {}));
        return st;
    }

    /**
     * Q10 operations: a general with three divisions is given an Offensive against an enemy town and the division
     * holding it. He sends his damaged division back to refit, attacks at good odds, takes the objective and says so;
     * his operation survives a save round trip. A Defensive general refuses an attack at bad odds and digs in; a
     * direct order takes a division out of his hands.
     */
    private static List<Step> generalCommandSteps() {
        List<Step> st = new ArrayList<>();
        final int X = 700000, RX = X + 300;
        java.util.UUID[] ids = new java.util.UUID[8];   // blue, general, 1st, 2nd, 3rd, red town, cautious general, cautious division
        boolean[] ok = {true}, seen = new boolean[4];  // refit, attack, taken, refused
        java.util.function.BiConsumer<Boolean, String> check = (good, what) -> {
            log("generalcommand: " + (good ? "ok " : "WRONG ") + what);
            if (!good) ok[0] = false;
        };
        st.add(step(0, (mc, s) -> s.execute(() -> {
            var w = dev.octocraft.world.OctoWorldData.get(s).state;
            var blue = testNation(s, "Marchland", "british", 0x2266CC);
            var red = testNation(s, "Redmark", "german", 0xCC3322);
            w.setRelation(blue.id, red.id, dev.octocraft.world.Relation.WAR);
            ids[0] = blue.id;
            TownRecord home = testCity(s, new BlockPos(X, 0, 0), "Marchfield", false);
            giveTown(s, "Marchfield", blue.id);
            TownState hs = TownData.get(s).state(home.id());
            hs.stockpile.put("minecraft:bread", 400);
            hs.stockpile.put("octocraft:small_arms_ammo", 400);
            TownRecord rt = testCity(s, new BlockPos(RX, 0, 0), "Redburg", false);
            giveTown(s, "Redburg", red.id);
            ids[5] = rt.id();
            blue.treasury = 1000;
            dev.octocraft.war.Operations.raise(s, w, blue, "Arthur Pemberton");
            var g = w.generals.getLast();
            g.traits.clear();
            g.traits.add(dev.octocraft.war.General.Trait.LOGISTICIAN);
            ids[1] = g.id;
            double cx = rt.centre().getX() + 0.5, cz = rt.centre().getZ() + 0.5;
            var d1 = homeDiv(s, blue.id, home.id(), "1st Marchland", cx - 70, cz - 20, "light_infantry", "light_infantry", "light_infantry", "light_infantry");
            var d2 = homeDiv(s, blue.id, home.id(), "2nd Marchland", cx - 70, cz + 20, "light_infantry", "light_infantry", "light_infantry", "rifle_company");
            var d3 = homeDiv(s, blue.id, home.id(), "3rd Marchland", cx - 90, cz, "light_infantry", "light_infantry", "light_infantry");
            d3.org = d3.orgMax() * 0.15;                               // badly shaken: it should be sent back
            ids[2] = d1.id; ids[3] = d2.id; ids[4] = d3.id;
            dev.octocraft.war.Operations.assign(w, blue, g.id.toString(), d1.id.toString());
            dev.octocraft.war.Operations.attach(w, blue, g.id.toString(), d2.id.toString());
            dev.octocraft.war.Operations.attach(w, blue, g.id.toString(), d3.id.toString());
            var foe = homeDiv(s, red.id, rt.id(), "Redburg Militia", cx + 10, cz, "militia");
            foe.equipment = 0.5;
            // the cautious general: one militia company against a strong enemy force, well apart from the rest
            dev.octocraft.war.Operations.raise(s, w, blue, "Fredrik Hallam");
            var c = w.generals.getLast();
            c.traits.clear();
            c.traits.add(dev.octocraft.war.General.Trait.DEFENSIVE);
            ids[6] = c.id;
            var weak = homeDiv(s, blue.id, home.id(), "Hallam's Militia", cx - 60, cz + 600, "militia");
            var wall = homeDiv(s, red.id, rt.id(), "Red Wall", cx, cz + 600, "light_infantry", "light_infantry", "light_infantry", "light_infantry",
                    "light_infantry", "light_infantry");
            wall.order = dev.octocraft.war.Order.hold();
            ids[7] = weak.id;
            dev.octocraft.war.Operations.assign(w, blue, c.id.toString(), weak.id.toString());
            player(s).teleportTo(s.overworld(), X - 3000, 100, 0, 0, 0);
        })));
        st.add(step(60, (mc, s) -> s.execute(() -> {
            var w = dev.octocraft.world.OctoWorldData.get(s).state;
            var blue = w.nations.get(ids[0]);
            TownRecord rt = OctoWorld.get(s).town(ids[5]).orElseThrow();
            String e1 = dev.octocraft.war.Operations.operation(s, w, blue, ids[1].toString(),
                    "OFFENSIVE|" + rt.centre().getX() + "|" + rt.centre().getZ() + "|" + rt.id());
            var wall = w.divisions.stream().filter(d -> d.name.equals("Red Wall")).findFirst().orElseThrow();
            String e2 = dev.octocraft.war.Operations.operation(s, w, blue, ids[6].toString(),
                    "OFFENSIVE|" + Math.round(wall.x) + "|" + Math.round(wall.z) + "|" + wall.id);
            check.accept(e1 == null && e2 == null, "operations given: " + e1 + " / " + e2);
        })));
        for (int t = 160; t <= 3560; t += 100) {
            final int tt = t;
            st.add(step(t, (mc, s) -> s.execute(() -> {
                var w = dev.octocraft.world.OctoWorldData.get(s).state;
                for (var g : w.generals) {
                    if (!g.id.equals(ids[1]) && !g.id.equals(ids[6])) continue;
                    for (String l : g.log) {
                        if (l.contains("back to refit") && l.contains("3rd Marchland")) seen[0] = true;
                        if (l.contains("Attacking Redburg Militia at ")) seen[1] = true;
                        if (l.contains("Objective taken")) seen[2] = true;
                        if (l.contains("Refusing to attack Red Wall")) seen[3] = true;
                    }
                }
                StringBuilder b = new StringBuilder("generalcommand: " + tt / 20 + " s:");
                for (int k = 2; k <= 4; k++) {
                    var d = byId(s, ids[k]);
                    if (d != null) b.append(String.format(" [%s %.0f,%.0f %s %s org %.2f]", d.name, d.x, d.z, d.order.type, d.status, d.orgShare()));
                }
                var foe = w.divisions.stream().filter(d -> d.name.equals("Redburg Militia")).findFirst().orElse(null);
                b.append(foe == null ? " [Redburg Militia gone]" : String.format(" [Redburg Militia org %.2f eq %.2f %s]", foe.orgShare(), foe.equipment, foe.status));
                log(b.toString());
                if (tt == 1960) {                                       // the cautious general's division: taken in hand
                    var weak = byId(s, ids[7]);
                    var c = w.generals.stream().filter(x -> x.id.equals(ids[6])).findFirst().orElse(null);
                    check.accept(weak != null && weak.order.type != dev.octocraft.war.Order.Type.ATTACK, "the cautious general's division did not attack: "
                            + (weak == null ? "-" : weak.order.type));
                    dev.octocraft.war.Operations.directOrder(s, w, List.of(weak));
                    check.accept(c != null && c.released.contains(ids[7]), "a direct order takes it out of his hands");
                }
            })));
        }
        st.add(step(3600, (mc, s) -> s.execute(() -> {
            var w = dev.octocraft.world.OctoWorldData.get(s).state;
            var g = w.generals.stream().filter(x -> x.id.equals(ids[1])).findFirst().orElse(null);
            if (g != null) for (String l : g.log) log("generalcommand: " + g.name + " says " + l);
            var c = w.generals.stream().filter(x -> x.id.equals(ids[6])).findFirst().orElse(null);
            if (c != null) for (String l : c.log) log("generalcommand: " + c.name + " says " + l);
            check.accept(seen[0], "the damaged division was sent back to refit");
            check.accept(seen[1], "attacked at stated odds");
            check.accept(seen[2], "objective taken");
            check.accept(seen[3], "the Defensive general refused the bad-odds attack");
            var back = dev.octocraft.world.WorldSnapshot.fromTag(w.toTag());
            var g2 = back.generals.stream().filter(x -> x.id.equals(ids[1])).findFirst().orElse(null);
            check.accept(g != null && g2 != null && g2.plan == g.plan && g2.attached.equals(g.attached) && g2.log.equals(g.log)
                    && Math.abs(g2.tx - g.tx) < 1e-6 && g2.refitting.equals(g.refitting) && java.util.Objects.equals(g2.target, g.target),
                    "the operation saved and loaded: " + (g2 == null ? "-" : g2.plan + ", " + g2.attached.size() + " attached, " + g2.log.size() + " reports"));
            pass("generalcommand", ok[0], "a general's offensive: refit, attack at odds, objective taken, saved; a cautious one refuses");
        })));
        st.add(step(3610, (mc, s) -> {}));
        return st;
    }

    // ---------------------------------------------------------------- laws: every modifier reaches its system; the treasury

    // ---------------------------------------------------------------- economy: 1830s crops grow where they did; luxuries
    private static List<Step> economySteps() {
        List<Step> st = new ArrayList<>();
        boolean[] ok = {true};
        java.util.function.BiConsumer<Boolean, String> check = (good, what) -> {
            log("economy: " + (good ? "ok " : "WRONG ") + what);
            if (!good) ok[0] = false;
        };
        java.util.function.BiFunction<Double, Double, double[]> at = (lon, lat) -> new double[] {dev.octocraft.world.MapScale.x(lon), dev.octocraft.world.MapScale.z(lat)};
        int[] before = new int[2];
        st.add(step(0, (mc, s) -> s.execute(() -> {
            // the 1850-1880 resource map: furs round York Factory, no 20th-century Pilbara iron (the Western Australian
            // shield is low-grade copper and tin only), low-grade iron in New South Wales
            Object[][] where = {{"tobacco", -83.6, 22.4, true}, {"opium", 85.2, 25.6, true}, {"wine", -0.6, 44.9, true},
                    {"tea", 117.9, 27.7, true}, {"cotton", -90.6, 33.5, true}, {"sugar", -82.0, 22.8, true}, {"coffee", -43.8, -22.5, true},
                    {"rice", 105.8, 10.0, true}, {"gold", -43.9, -19.9, true}, {"silver", -65.75, -19.6, true}, {"saltpetre", 85.4, 26.0, true}, {"furs", -92.4, 57.0, true}, {"naval_timber", 22.0, 56.0, true}, {"sulphur", 13.9, 37.45, true}, {"tin", -5.2, 50.25, true}, {"gold", -0.13, 51.5, false}, {"whaling", 13.4, 52.5, false}, {"cotton", 37.6, 55.75, false}, {"tea", 2.35, 48.85, false}, {"rubber", 101.8, 3.5, false}, {"iron", 149.3, -31.9, true}, {"iron", 121.0, -28.0, false}, {"copper", 121.0, -28.0, true}, {"coal", 146.0, -21.0, true}, {"tin", -45.0, -17.0, true}, {"copper", 26.5, -11.0, true}};
            for (Object[] w : where) {
                double[] b = at.apply((Double) w[1], (Double) w[2]);
                double r = dev.octocraft.town.Deposits.richness((String) w[0], b[0], b[1], false);
                check.accept((r > 0) == (Boolean) w[3], w[0] + " at " + w[1] + "," + w[2] + " richness " + String.format("%.2f", r));
            }
            for (String b : List.of("farm", "plantation", "mine", "camp", "fishery", "kitchen", "brewery", "mill", "works", "foundry", "armoury"))
                check.accept(BuildingTypes.get(dev.octocraft.Octocraft.id(b)).isPresent(), "building " + b + " loaded");
            for (String b : List.of("oil_well", "aluminium_smelter", "tungsten_mine", "power_station", "airfield", "cotton_plantation", "coal_mine", "wheat_farm", "tank_works", "cookhouse"))
                check.accept(BuildingTypes.get(dev.octocraft.Octocraft.id(b)).isEmpty(), "building " + b + " gone");
            for (var it : dev.octocraft.registry.ModItems.periodFood())
                check.accept(it.get().components().has(net.minecraft.core.component.DataComponents.FOOD), "edible " + it.getId().getPath());
            for (String r : List.of("stew", "hardtack", "curry", "rice_bowl", "rice_bowl_from_campfire", "pemmican"))
                check.accept(s.getRecipeManager().byKey(dev.octocraft.Octocraft.id(r)).isPresent(), "recipe " + r);
            var foodSupply = dev.octocraft.town.Defs.SUPPLIES.server().get("food");
            check.accept(foodSupply != null && foodSupply.items().keySet().stream().anyMatch(q -> q.toString().contains("stew")) && foodSupply.items().keySet().stream().anyMatch(q -> q.toString().contains("curry")),
                    "dishes count as town food");
            // consolidated: one plantation for every crop, its menu limited to what the ground carries
            var plant = BuildingTypes.get(dev.octocraft.Octocraft.id("plantation")).orElseThrow().type().production().orElseThrow();
            check.accept(plant.depositBound() && plant.recipes().size() >= 20, "plantation: " + plant.recipes().size() + " crops, all deposit-bound");
            double[] miss = at.apply(-90.6, 33.5);
            var here = plant.recipes().stream().filter(r -> r.usableAt(res -> dev.octocraft.town.Deposits.richness(res, miss[0], miss[1], false)))
                    .map(BuildingType.Recipe::id).toList();
            check.accept(here.contains("cotton") && !here.contains("tea"), "plantation in Mississippi can grow " + here);
            var mine = BuildingTypes.get(dev.octocraft.Octocraft.id("mine")).orElseThrow();
            check.accept(!mine.type().production().orElseThrow().depositBound() && mine.variantCount("") >= 12,
                    "mine: stone anywhere, " + mine.variantCount("") + " looks");
            var kitchen = BuildingTypes.get(dev.octocraft.Octocraft.id("kitchen")).orElseThrow().type().production().orElseThrow();
            check.accept(kitchen.recipe("curry") != null && kitchen.recipe("hardtack") != null && kitchen.recipe("bread") != null,
                    "kitchen makes curry, hardtack and bread");
            // ---- 0.3: lines, storage, recipes (C3, C13, C23, C24, C25, B9) ----
            var farmT = BuildingTypes.get(dev.octocraft.Octocraft.id("farm")).orElseThrow();
            var farmP = farmT.type().production().orElseThrow();
            for (String id : List.of("poultry", "stud_farm", "saltpetre_beds")) {
                var r = farmP.recipe(id);
                check.accept(r != null && r.design() >= 0 && r.design() < farmT.variantCount(""), "farm line " + id + " with a look of its own ("
                        + (r == null ? "missing" : "design " + r.design() + " of " + farmT.variantCount("")) + ")");
            }
            check.accept(farmP.recipe("poultry") != null && farmP.recipe("poultry").outputs().keySet().stream().anyMatch(q -> q.matches(Items.FEATHER)),
                    "poultry gives feathers");
            var armP = BuildingTypes.get(dev.octocraft.Octocraft.id("armoury")).orElseThrow().type().production().orElseThrow();
            check.accept(armP.recipe("cavalry_horse") == null, "no horses from the armoury");
            var wagon = armP.recipe("supply_wagon");
            check.accept(wagon != null && wagon.outputs().keySet().stream().anyMatch(q -> q.toString().contains("truck"))
                    && wagon.inputs().keySet().stream().noneMatch(q -> q.toString().contains("steam_engine")), "armoury makes supply wagons without an engine");
            var musket = armP.recipe("musket");
            check.accept(musket != null && musket.inputs().size() == 2, "muskets from iron and planks only " + (musket == null ? "" : musket.inputs().keySet()));
            var rifle = armP.recipe("rifle");
            check.accept(rifle != null && rifle.inputs().keySet().stream().anyMatch(q -> q.toString().contains("steel")), "rifles take steel");
            BuildingType.Recipe iron = armP.recipe("iron_ball_cartridges"), steel = armP.recipe("steel_cartridges"), cart = armP.recipe("cartridges");
            check.accept(iron != null && steel != null && iron.sameFamily(cart) && steel.sameFamily(cart), "cartridge alternatives in the munitions family");
            var truckRecipe = s.getRecipeManager().byKey(dev.octocraft.Octocraft.id("truck"));
            check.accept(truckRecipe.isPresent() && truckRecipe.get().value().getIngredients().stream()
                    .noneMatch(i -> i.test(new net.minecraft.world.item.ItemStack(dev.octocraft.registry.ModItems.STEAM_ENGINE.get()))), "supply wagon crafted without a steam engine");
            check.accept(BuildingTypes.get(dev.octocraft.Octocraft.id("supply_depot")).orElseThrow().type().effect("storage") == 25000
                    && dev.octocraft.logistics.Sites.CAPACITY == 25000, "supply depot stores 25,000");
            var wh = BuildingTypes.get(dev.octocraft.Octocraft.id("warehouse"));
            check.accept(wh.isPresent() && wh.get().type().effect("storage") == 50000 && wh.get().template("").steps() > 0, "warehouse stores 50,000 and has a structure");
            check.accept(Math.abs(dev.octocraft.OctoConfig.PRODUCTION_RATE.get() - 0.8) < 1e-9, "productionRate defaults to 0.8");
            check.accept(dev.octocraft.town.Uses.used(dev.octocraft.registry.ModItems.RIFLE.get(), BuildingTypes.server(), dev.octocraft.town.Defs.SUPPLIES.server())
                    && dev.octocraft.town.Uses.used(Items.FEATHER, BuildingTypes.server(), dev.octocraft.town.Defs.SUPPLIES.server()) == dev.octocraft.town.Uses.used(Items.FEATHER, BuildingTypes.server(), dev.octocraft.town.Defs.SUPPLIES.server())
                    && !dev.octocraft.town.Uses.used(Items.ROTTEN_FLESH, BuildingTypes.server(), dev.octocraft.town.Defs.SUPPLIES.server()), "no-use filter: rifles used, rotten flesh not");
            // ---- 0.3: an old save with haulers loads with nothing lost ----
            {
                TownState old = new TownState(java.util.UUID.randomUUID());
                var tag = old.save();
                var piles = new net.minecraft.nbt.CompoundTag();
                piles.putInt("minecraft:oak_log", 40);
                tag.put("piles", piles);
                var trips = new net.minecraft.nbt.ListTag();
                var trip = new net.minecraft.nbt.CompoundTag();
                trip.putInt("kind", 0);
                trip.putString("what", "wood");
                trip.putInt("count", 32);
                trips.add(trip);
                var trip2 = new net.minecraft.nbt.CompoundTag();
                trip2.putInt("kind", 2);
                trip2.putString("what", "minecraft:iron_ingot");
                trip2.putInt("count", 16);
                trips.add(trip2);
                tag.put("trips", trips);
                var hall = new PlacedBuilding(1, dev.octocraft.Octocraft.id("works"), BlockPos.ZERO, net.minecraft.world.level.block.Rotation.NONE, "", 0).save();
                var bin = new net.minecraft.nbt.CompoundTag();
                bin.putInt("minecraft:coal", 12);
                hall.put("outBin", bin);
                var bl = new net.minecraft.nbt.ListTag();
                bl.add(hall);
                tag.put("buildings", bl);
                TownState back = TownState.load(tag);
                back.stockpile.put("stone", 8);                            // a repair's leftover by its supply id (B2)
                TownService.cleanStockpile(back);
                check.accept(back.stockpile.getOrDefault("minecraft:oak_log", 0) == 40 && back.stockpile.getOrDefault("minecraft:iron_ingot", 0) == 16
                        && back.stockpile.getOrDefault("minecraft:coal", 0) == 12, "old save: piles, trips and bins back in the stockpile " + back.stockpile);
                check.accept(!back.stockpile.containsKey("wood") && !back.stockpile.containsKey("stone") && back.stockpile.keySet().stream()
                        .allMatch(key -> TownState.item(key) != Items.AIR), "old save: supply ids turned back into items, no air " + back.stockpile);
            }
            TownRecord t = testCity(s, new BlockPos(680000, 0, 0), "Snuffton", false, "workers_housing", "workers_housing", "farm", "supply_depot");
            TownState ts = TownData.get(s).state(t.id());
            ts.population = 100;
            ts.stockpile.merge("octocraft:tobacco", 200, Integer::sum);
            ts.stockpile.merge("minecraft:bread", 500, Integer::sum);
            ts.stockpile.merge("minecraft:cooked_cod", 300, Integer::sum);
            ts.stockpile.merge("octocraft:cheese", 300, Integer::sum);
            ts.stockpile.merge("minecraft:rotten_flesh", 20, Integer::sum);
            ts.enslaved = 6;                                          // no plantation or mine here: they stand idle, but eat
            TownService.recompute(ts);
            check.accept(ts.jobs.stream().noneMatch(j -> j.key().equals("haul")), "no hauling job");
            check.accept(ts.bondedWorking == 0, "bonded workers only on plantations and mines (" + ts.bondedWorking + " working)");
            check.accept(Math.abs(dev.octocraft.town.Food.perMinute(ts) - (100 + 6 * 1.5) * dev.octocraft.town.Food.rate()) < 1e-6, "bonded workers cost rations and guards");
            ServerPlayer owner = s.getPlayerList().getPlayers().getFirst();
            check.accept(TownService.discard(owner, t.id(), "minecraft:rotten_flesh", 0) == null && !ts.stockpile.containsKey("minecraft:rotten_flesh"), "rotten flesh thrown out");
            ts.buildings.stream().filter(b -> b.type.getPath().equals("farm")).findFirst().ifPresent(b -> {
                TownService.setLine(owner, t.id(), b.id, 0, "wheat");
                b.lines.forEach(l -> l.efficiency = 1);
                check.accept(TownService.setCap(owner, t.id(), b.id, 0, 16) == null && b.line(0).cap == 16, "farm line capped at 16");
            });
            ts.stockpile.remove("minecraft:wheat");
            TownService.recompute(ts);
            before[0] = ts.stats.happiness;
            before[1] = ts.stockpile.getOrDefault("octocraft:tobacco", 0);
            log("economy: Snuffton before: luxury " + ts.luxury + " happiness " + before[0] + " tobacco " + before[1]);
        })));
        st.add(step(20 * 75, (mc, s) -> s.execute(() -> {
            TownRecord t = townNamed(s, "Snuffton");
            TownState ts = TownData.get(s).state(t.id());
            TownService.recompute(ts);
            int tob = ts.stockpile.getOrDefault("octocraft:tobacco", 0);
            log("economy: Snuffton after 75 s: luxury " + String.format("%.2f", ts.luxury) + " happiness " + ts.stats.happiness + " tobacco " + tob);
            check.accept(ts.luxury > 0.4, "luxury satisfaction rose (" + String.format("%.2f", ts.luxury) + ")");
            check.accept(tob < before[1], "tobacco smoked (" + before[1] + " -> " + tob + ")");
            check.accept(dev.octocraft.town.Luxuries.bonus(ts) > 0, "luxury happiness bonus " + dev.octocraft.town.Luxuries.bonus(ts));
            check.accept(before[1] - tob >= 10, "luxuries used up at the 0.3 rate (" + (before[1] - tob) + " tobacco in 75 s)");
            check.accept(dev.octocraft.town.Food.workFactor(ts) > 1.0, "satisfied luxuries speed work (" + String.format("%.3f", dev.octocraft.town.Food.workFactor(ts)) + ")");
            check.accept(ts.stats.variety >= 3, "food variety: " + ts.stats.variety + " foods eaten lately " + ts.eaten.keySet());
            var today = ts.ledger.isEmpty() ? java.util.Map.<String, int[]>of() : ts.ledger.lastEntry().getValue();
            check.accept(today.containsKey("octocraft:tobacco") && today.get("octocraft:tobacco")[1] > 0, "ledger: tobacco used today");
            int wheat = ts.stockpile.getOrDefault("minecraft:wheat", 0);
            check.accept(today.containsKey("minecraft:wheat") && today.get("minecraft:wheat")[0] > 0 && wheat <= 16 + 8,
                    "farm made wheat and stopped at its cap (" + wheat + " in stock, made " + (today.containsKey("minecraft:wheat") ? today.get("minecraft:wheat")[0] : 0) + "; "
                            + ts.buildings.stream().filter(b -> b.type.getPath().equals("farm")).map(b -> b.complete + " " + b.paused + " "
                            + b.lines.stream().map(l -> l.recipe + "/" + l.staffed + "/" + l.status + "/" + String.format("%.2f", l.cycle)).toList()).toList()
                            + " pop " + ts.population + " jobs " + ts.jobs + ")");
            int[] cov = ts.stats.needCover;
            check.accept(ts.stats.needPoints.length == dev.octocraft.town.TownStats.NEEDS.size() && cov[0] > 50, "happiness from needs: " + ts.stats.needsText());
            pass("economy", ok[0], "crops where they grew, period buildings in, modern ones out, luxuries consumed");
        })));
        return st;
    }

    /** hands a test town to another nation with its land (the town's claims follow the nation's claims) */
    private static void giveTown(MinecraftServer s, String name, java.util.UUID nation) {
        var w = dev.octocraft.world.OctoWorldData.get(s).state;
        TownRecord t = townNamed(s, name);
        for (var c : new ArrayList<>(t.claims())) w.claims.put(c.toLong(), nation);
        OctoWorld.get(s).setNation(s, t, nation);
    }

    /** slavery in war: a column carries people off an enemy town, puts them to work at home; abolition frees them;
     *  an abolitionist's war on a slaver ignores their pact, and the emancipation peace ends slavery there */
    private static List<Step> slaverySteps() {
        List<Step> st = new ArrayList<>();
        boolean[] ok = {true};
        java.util.UUID[] ids = new java.util.UUID[4];          // enemy, slaver2, ally of slaver2, division
        java.util.function.BiConsumer<Boolean, String> check = (good, what) -> {
            log("slavery: " + (good ? "ok " : "WRONG ") + what);
            if (!good) ok[0] = false;
        };
        st.add(step(0, (mc, s) -> s.execute(() -> {
            var w = dev.octocraft.world.OctoWorldData.get(s).state;
            ServerPlayer p = player(s);
            var n = w.nationOf(p.getUUID());
            if (n == null) {
                n = new dev.octocraft.world.Nation(java.util.UUID.randomUUID(), "Bond Test", 0xAA5533, p.getUUID());
                w.nations.put(n.id, n);
            }
            n.laws.clear();
            n.pending.clear();
            n.laws.put("labour", "slavery");
            TownRecord home = testCity(s, new BlockPos(460000, 0, 0), "Bondport", false, "workers_housing", "workers_housing", "mine");
            TownRecord prey = testCity(s, new BlockPos(460600, 0, 0), "Preyton", false, "workers_housing", "workers_housing");
            var enemy = new dev.octocraft.world.Nation(java.util.UUID.randomUUID(), "Prey Folk", 0x3355AA, java.util.UUID.randomUUID());
            w.nations.put(enemy.id, enemy);
            ids[0] = enemy.id;
            giveTown(s, "Preyton", enemy.id);
            giveTown(s, "Bondport", n.id);
            TownData.get(s).state(townNamed(s, "Preyton").id()).population = 60;
            TownData.get(s).state(townNamed(s, "Bondport").id()).population = 40;
            w.setRelation(n.id, enemy.id, dev.octocraft.world.Relation.WAR);
            var d = new dev.octocraft.war.Division(java.util.UUID.randomUUID(), n.id, home.id(), "", "1st Raiders", List.of("militia"), 200, 0);
            d.placed = true; d.returnIdle = false;
            d.x = prey.centre().getX() + 0.5;
            d.z = prey.centre().getZ() + 0.5;
            w.divisions.add(d);
            ids[3] = d.id;
            log("slavery: set up Bondport (slavery) and Preyton (enemy) at war, a 200-man column in Preyton");
        })));
        st.add(step(20, (mc, s) -> s.execute(() -> {
            var w = dev.octocraft.world.OctoWorldData.get(s).state;
            var d = w.divisions.stream().filter(x -> x.id.equals(ids[3])).findFirst().orElseThrow();
            var prey = TownData.get(s).state(townNamed(s, "Preyton").id());
            int before = prey.population;
            var at = OctoWorld.get(s).townAt(net.minecraft.world.level.Level.OVERWORLD, BlockPos.containing(d.x, 64, d.z));
            var dn = w.nations.get(d.nation);
            log("slavery: column at " + (int) d.x + "," + (int) d.z + " in " + at.map(TownRecord::name).orElse("no town") + " of "
                    + at.map(t -> String.valueOf(t.nation())).orElse("-") + "; column nation " + d.nation + " slaver=" + dev.octocraft.world.Bondage.holdsSlaves(dn)
                    + " laws " + (dn == null ? "-" : dn.laws) + " relation " + at.map(t -> w.relation(d.nation, t.nation())).orElse(null)
                    + " placed " + d.placed + " training " + d.training() + " embarked '" + d.embarked + "'");
            for (int i = 0; i < 3; i++) dev.octocraft.world.Bondage.raid(s);
            check.accept(d.captives == 15 && prey.population == before - 15, "three raids of 5 (200 men / 40): captives " + d.captives
                    + ", Preyton " + before + " -> " + prey.population);
            // an enemy column close by stops the raiding
            var guard = new dev.octocraft.war.Division(java.util.UUID.randomUUID(), ids[0], townNamed(s, "Preyton").id(), "", "Home Guard", List.of("militia"), 50, 0);
            guard.placed = true; guard.x = d.x + 30; guard.z = d.z;
            w.divisions.add(guard);
            dev.octocraft.world.Bondage.raid(s);
            check.accept(d.captives == 15, "no raiding with an enemy column 30 blocks off (" + d.captives + ")");
            w.divisions.remove(guard);
            // march home
            TownRecord home = townNamed(s, "Bondport");
            d.x = home.centre().getX() + 0.5;
            d.z = home.centre().getZ() + 0.5;
            var hs = TownData.get(s).state(home.id());
            int wf0 = dev.octocraft.town.Labour.workforce(hs);
            dev.octocraft.world.Bondage.raid(s);
            int wf1 = dev.octocraft.town.Labour.workforce(hs);
            check.accept(d.captives == 0 && hs.enslaved == 15, "home: captives put to work (bonded " + hs.enslaved + ")");
            check.accept(wf1 == wf0, "free workforce " + wf0 + " -> " + wf1 + " (the bonded are counted apart, 0.3)");
            check.accept(hs.population == 40, "free population unchanged (" + hs.population + ")");
            TownService.recompute(hs);
            // 0.3: bonded workers work plantations and mines only, before the free workforce is spread
            check.accept(hs.bondedWorking > 0 && hs.bondedWorking <= 15, "bonded put to work in the mine (" + hs.bondedWorking + " of 15)");
            log("slavery: Bondport stats: pop " + hs.stats.population + " bonded " + hs.stats.enslaved + " food/min " + hs.stats.foodPerMinute);
            // abolition through the law
            var n = w.nationOf(player(s).getUUID());
            n.pending.put("labour", new dev.octocraft.world.Nation.Pending("free_labour", s.overworld().getGameTime()));
        })));
        st.add(step(1300, (mc, s) -> s.execute(() -> {             // the law tick runs once a minute
            var w = dev.octocraft.world.OctoWorldData.get(s).state;
            var n = w.nationOf(player(s).getUUID());
            var hs = TownData.get(s).state(townNamed(s, "Bondport").id());
            check.accept("free_labour".equals(n.laws.get("labour")) && n.laws.containsKey("labour_abolished"), "free labour enacted, abolished for good");
            check.accept(hs.enslaved == 0 && hs.population > 40, "abolition freed them: bonded " + hs.enslaved + ", population " + hs.population + " (55, less any who left for want of housing)");
            check.accept(dev.octocraft.world.Bondage.abolitionist(n), "the nation counts as abolitionist");
            // a slaver with a non-aggression pact, and an abolitionist ally pledged to defend it
            var slaver = new dev.octocraft.world.Nation(java.util.UUID.randomUUID(), "Cotton Kingdom", 0x998844, java.util.UUID.randomUUID());
            slaver.laws.put("labour", "slavery");
            var friend = new dev.octocraft.world.Nation(java.util.UUID.randomUUID(), "Free Friend", 0x44AA99, java.util.UUID.randomUUID());
            friend.laws.put("labour", "free_labour");
            friend.laws.put("labour_abolished", "yes");
            w.nations.put(slaver.id, slaver);
            w.nations.put(friend.id, friend);
            ids[1] = slaver.id; ids[2] = friend.id;
            long now = s.overworld().getGameTime();
            w.agreements.add(new dev.octocraft.world.diplo.Agreement(java.util.UUID.randomUUID(), dev.octocraft.world.diplo.AgreementType.NON_AGGRESSION, n.id, slaver.id, now, -1));
            w.agreements.add(new dev.octocraft.world.diplo.Agreement(java.util.UUID.randomUUID(), dev.octocraft.world.diplo.AgreementType.DEFENSIVE_PACT, friend.id, slaver.id, now, -1));
            var why = dev.octocraft.world.diplo.DiplomacyService.declareWar(s, w, n, slaver, false);
            check.accept(why == null && w.relation(n.id, slaver.id) == dev.octocraft.world.Relation.WAR, "war on slavery despite the pact (" + (why == null ? "" : why.getString()) + ")");
            check.accept(w.relation(friend.id, n.id) != dev.octocraft.world.Relation.WAR, "the abolitionist ally did not join the slaver");
            // a plain war on a free nation with a pact is still refused
            var free = new dev.octocraft.world.Nation(java.util.UUID.randomUUID(), "Pact Free", 0x777777, java.util.UUID.randomUUID());
            w.nations.put(free.id, free);
            w.agreements.add(new dev.octocraft.world.diplo.Agreement(java.util.UUID.randomUUID(), dev.octocraft.world.diplo.AgreementType.NON_AGGRESSION, n.id, free.id, now, -1));
            check.accept(dev.octocraft.world.diplo.DiplomacyService.declareWar(s, w, n, free, false) != null, "a pact still binds against a free nation");
            // the emancipation peace
            var slaverTown = testCity(s, new BlockPos(461200, 0, 0), "Cottonville", false, "workers_housing");
            giveTown(s, "Cottonville", slaver.id);
            var cs = TownData.get(s).state(townNamed(s, "Cottonville").id());
            cs.population = 30; cs.enslaved = 20;
            var o = new dev.octocraft.world.diplo.Offer(java.util.UUID.randomUUID(), dev.octocraft.world.diplo.Offer.Kind.EMANCIPATION, n.id, slaver.id,
                    new long[0], new long[0], null, "", 10, now + 24000);
            w.offers.add(o);
            var res = dev.octocraft.world.diplo.DiplomacyService.accept(s, w, slaver, o);
            check.accept(res == null && w.relation(n.id, slaver.id) != dev.octocraft.world.Relation.WAR, "emancipation accepted: peace");
            check.accept("free_labour".equals(slaver.laws.get("labour")) && dev.octocraft.world.Bondage.abolitionist(slaver), "the slaver abolished slavery");
            check.accept(cs.enslaved == 0 && cs.population == 50, "Cottonville's 20 bonded are free (pop " + cs.population + ")");
            log("slavery: " + (ok[0] ? "PASS" : "FAIL"));
            dev.octocraft.world.OctoWorldData.get(s).setDirty();
        })));
        return st;
    }

    /**
     * The interface widgets: a drop-down list (opens, picks, tells its owner), a filter-and-sort bar (a filter shortens
     * the list, a sort orders it, a search narrows it), a right-click menu (opens on a right click, an entry runs, a
     * greyed one doesn't, a click outside or Esc closes it), and the main screens with them, photographed.
     */
    private static List<Step> uiWidgetSteps() {
        List<Step> st = new ArrayList<>();
        boolean[] ok = {true};
        java.util.function.BiConsumer<Boolean, String> check = (good, what) -> {
            log("uiwidgets: " + (good ? "ok " : "WRONG ") + what);
            if (!good) ok[0] = false;
        };
        java.util.function.Consumer<Runnable> guard = r -> {
            try { r.run(); } catch (Exception e) { check.accept(false, "threw " + e); Octocraft.LOGGER.error("DEVTEST uiwidgets", e); }
        };
        net.minecraft.client.gui.screens.Screen[] screen = new net.minecraft.client.gui.screens.Screen[1];
        st.add(step(0, (mc, s) -> s.execute(() -> {
            var w = dev.octocraft.world.OctoWorldData.get(s).state;
            ServerPlayer p = player(s);
            if (w.nationOf(p.getUUID()) == null) {
                var n = new dev.octocraft.world.Nation(java.util.UUID.randomUUID(), "Widget Test", 0x3377CC, p.getUUID());
                w.nations.put(n.id, n);
            }
            foundTestTown(s, new BlockPos(520000, 0, 0), "french", "Widgetford");
            foundTestTown(s, new BlockPos(520000, 0, 400), "french", "Abbeville Widget");
            var n = w.nationOf(p.getUUID());
            TownRecord t = townNamed(s, "Widgetford");
            if (n != null && t != null) n.capital = t.id();
        })));
        // ---- a drop-down list on its own
        st.add(step(80, (mc, s) -> guard.accept(() -> {
            dev.octocraft.client.ui.UiMemory.put("army.tab", 0);
            mc.setScreen(new LawScreen(null));
            String[] fired = {null};
            int[] calls = {0};
            var dd = new dev.octocraft.client.ui.Dropdown<>(20, 20, 120, 16, "Test",
                    List.of(new dev.octocraft.client.ui.Choice<>("a", "Alpha"), new dev.octocraft.client.ui.Choice<>("b", "Beta"),
                            new dev.octocraft.client.ui.Choice<>("c", "Gamma", false)),
                    "a", v -> { fired[0] = v; calls[0]++; });
            check.accept(dd.getMessage().getString().contains("Alpha"), "the drop-down shows its value: " + dd.getMessage().getString());
            dd.onClick(25, 25);
            check.accept(dev.octocraft.client.ui.UiOverlay.current() instanceof dev.octocraft.client.ui.Menu, "a click opens the list");
            var m = (dev.octocraft.client.ui.Menu) dev.octocraft.client.ui.UiOverlay.current();
            if (m == null) return;
            check.accept(m.labels().size() == 3, "the list has the 3 choices: " + m.labels());
            int gamma = m.find("Gamma");
            check.accept(!m.pick(gamma) && fired[0] == null, "a greyed choice can't be picked");
            int beta = m.find("Beta");
            int ry = m.rowY(beta);
            check.accept(ry >= 0, "Beta's row is on screen (y " + ry + ")");
            dev.octocraft.client.ui.UiOverlay.click(m.x() + 6, ry + 4, 0);
            check.accept("b".equals(fired[0]) && calls[0] == 1, "clicking Beta picks it and tells the owner (" + fired[0] + ", " + calls[0] + " calls)");
            check.accept("b".equals(dd.value()), "the drop-down holds the new value");
            check.accept(!dev.octocraft.client.ui.UiOverlay.isOpen(), "the list closes after a pick");
            dd.select("b");
            check.accept(calls[0] == 1, "picking the same value again doesn't fire");
            dd.open();
            dev.octocraft.client.ui.UiOverlay.key(org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE, 0);
            check.accept(!dev.octocraft.client.ui.UiOverlay.isOpen(), "Esc closes the list");
            // a long list gets a search line
            List<dev.octocraft.client.ui.Choice<Integer>> many = new ArrayList<>();
            for (int i = 0; i < 30; i++) many.add(new dev.octocraft.client.ui.Choice<>(i, "Item " + i));
            int[] got = {-1};
            var big = dev.octocraft.client.ui.Dropdown.openList(20, 20, 100, 20, many, 0, v -> got[0] = v);
            big.type("27");
            check.accept(big.labels().size() == 1 && big.labels().get(0).equals("Item 27"), "the search narrows a long list: " + big.labels());
            dev.octocraft.client.ui.UiOverlay.key(org.lwjgl.glfw.GLFW.GLFW_KEY_ENTER, 0);
            check.accept(got[0] == 27 && !dev.octocraft.client.ui.UiOverlay.isOpen(), "Enter picks the one found (" + got[0] + ")");
        })));
        // ---- a filter and sort bar on its own
        st.add(step(90, (mc, s) -> guard.accept(() -> {
            int[] changes = {0};
            var bar = new dev.octocraft.client.ui.FilterSortBar<String>("test.uiwidgets", () -> changes[0]++)
                    .filter("All", x -> true)
                    .filter("Long", x -> x.length() > 5)
                    .sort("A to Z", java.util.Comparator.naturalOrder())
                    .sort("Z to A", java.util.Comparator.<String>reverseOrder())
                    .search(x -> x);
            List<String> items = List.of("pear", "apple", "banana", "cherry", "fig", "elderberry");
            bar.setFilter(0);
            bar.setSort(0);
            bar.setQuery("");
            changes[0] = 0;
            check.accept(bar.apply(items).size() == 6, "no filter shows all 6");
            check.accept(bar.apply(items).equals(List.of("apple", "banana", "cherry", "elderberry", "fig", "pear")), "A to Z sorts: " + bar.apply(items));
            bar.setFilter(1);
            check.accept(bar.apply(items).size() == 3 && changes[0] == 1, "the Long filter leaves 3 and tells the screen: " + bar.apply(items));
            bar.setSort(1);
            check.accept(bar.apply(items).equals(List.of("elderberry", "cherry", "banana")), "Z to A sorts: " + bar.apply(items));
            bar.setFilter(0);
            bar.setQuery("an");
            check.accept(bar.apply(items).equals(List.of("banana")), "the search narrows: " + bar.apply(items));
            check.accept(bar.narrowed(), "the bar knows it narrows the list");
            var widgets = bar.layout(10, 10, 300);
            check.accept(widgets.size() == 3, "the bar lays out Show, Sort and a search box (" + widgets.size() + ")");
            bar.setQuery("");
            bar.setSort(0);
            bar.setFilter(0);
        })));
        // ---- a right-click menu on its own
        st.add(step(100, (mc, s) -> guard.accept(() -> {
            int[] ran = {0, 0};
            var m = dev.octocraft.client.ui.ContextMenu.titled("Test")
                    .item("Runs", () -> ran[0]++)
                    .separator()
                    .item("Greyed", false, "Because it is a test", () -> ran[1]++)
                    .openAt(40, 40);
            check.accept(m != null && dev.octocraft.client.ui.UiOverlay.current() == m, "the menu opens");
            if (m == null) return;
            int grey = m.find("Greyed");
            dev.octocraft.client.ui.UiOverlay.click(m.x() + 6, m.rowY(grey) + 4, 0);
            check.accept(ran[1] == 0, "a click on a greyed entry does nothing");
            check.accept(dev.octocraft.client.ui.UiOverlay.isOpen(), "and the menu stays open");
            dev.octocraft.client.ui.UiOverlay.click(m.x() + 6, m.rowY(m.find("Runs")) + 4, 0);
            check.accept(ran[0] == 1 && !dev.octocraft.client.ui.UiOverlay.isOpen(), "a click on an entry runs it and closes the menu");
            dev.octocraft.client.ui.ContextMenu.create().item("x", () -> {}).openAt(40, 40);
            dev.octocraft.client.ui.UiOverlay.click(mc.getWindow().getGuiScaledWidth() - 2, mc.getWindow().getGuiScaledHeight() - 2, 0);
            check.accept(!dev.octocraft.client.ui.UiOverlay.isOpen(), "a click outside closes the menu");
            check.accept(dev.octocraft.client.ui.ContextMenu.create().openAt(40, 40) == null && !dev.octocraft.client.ui.UiOverlay.isOpen(),
                    "an empty menu doesn't open");
        })));
        // ---- the towns list: filter, sort, a row's menu on a right click
        st.add(step(110, (mc, s) -> guard.accept(() -> {
            TownsScreen t = new TownsScreen(null);
            screen[0] = t;
            t.bar.setFilterQuietly(0);
            mc.setScreen(t);
            t.bar.setSort(1);                                    // by name (the screen rebuilds)
        })));
        st.add(step(130, (mc, s) -> guard.accept(() -> {
            if (!(screen[0] instanceof TownsScreen t) || mc.screen != t) { check.accept(false, "the towns list is open"); return; }
            List<TownRecord> mine = t.myTowns(), shown = t.shownTowns();
            log("uiwidgets: towns " + mine.stream().map(TownRecord::name).toList() + ", shown " + shown.stream().map(TownRecord::name).toList());
            check.accept(mine.size() >= 2, "the nation has the 2 test towns (" + mine.size() + ")");
            boolean sorted = true;
            for (int i = 1; i < shown.size(); i++) sorted &= shown.get(i - 1).name().compareToIgnoreCase(shown.get(i).name()) <= 0;
            check.accept(sorted, "sorted by name");
            t.bar.setQuery("Widgetford");
            check.accept(t.shownTowns().size() == 1 && t.shownTowns().get(0).name().equals("Widgetford"),
                    "the search finds Widgetford alone (" + t.shownTowns().size() + ")");
            t.bar.setQuery("no such town at all");
            check.accept(t.shownTowns().isEmpty(), "a search for nothing shows nothing");
            t.bar.setQuery("");
            check.accept(t.shownTowns().size() == mine.size(), "clearing the search shows them all again");
        })));
        st.add(step(140, (mc, s) -> shot(mc, "oc_ui_w_towns")));
        st.add(step(145, (mc, s) -> guard.accept(() -> {
            if (!(screen[0] instanceof TownsScreen t) || mc.screen != t) return;
            double[] p = t.rowPoint(0);
            check.accept(p != null, "the first town's row is on screen");
            if (p == null) return;
            t.mouseClicked(p[0], p[1], 1);
            var cur = dev.octocraft.client.ui.UiOverlay.current();
            check.accept(cur instanceof dev.octocraft.client.ui.Menu, "a right click on a town opens its menu");
            if (cur instanceof dev.octocraft.client.ui.Menu m)
                check.accept(m.find("Open in the town view") >= 0 && m.find("Show on the world map") >= 0,
                        "the town's menu offers the town view and the map: " + m.labels());
        })));
        st.add(step(155, (mc, s) -> shot(mc, "oc_ui_w_towns_menu")));
        st.add(step(160, (mc, s) -> guard.accept(() -> {
            dev.octocraft.client.ui.UiOverlay.key(org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE, 0);
            check.accept(!dev.octocraft.client.ui.UiOverlay.isOpen(), "Esc closes the town's menu");
            check.accept(mc.screen == screen[0], "and leaves the towns list open");
            // the menu closes with its screen
            dev.octocraft.client.ui.ContextMenu.create().item("x", () -> {}).openAt(40, 40);
            ArmyScreen a = new ArmyScreen(null);
            a.divisionsTab = true;
            mc.setScreen(a);
            check.accept(!dev.octocraft.client.ui.UiOverlay.isOpen(), "a new screen closes an open menu");
        })));
        st.add(step(180, (mc, s) -> shot(mc, "oc_ui_w_army_divisions")));
        st.add(step(185, (mc, s) -> mc.setScreen(new DiplomacyScreen(null, null))));
        st.add(step(200, (mc, s) -> guard.accept(() -> {
            if (!(mc.screen instanceof DiplomacyScreen d)) { check.accept(false, "the diplomacy screen is open"); return; }
            check.accept(d.children().stream().anyMatch(w -> w instanceof dev.octocraft.client.ui.Dropdown<?>),
                    "the diplomacy screen has its filter drop-downs");
        })));
        st.add(step(205, (mc, s) -> shot(mc, "oc_ui_w_diplomacy")));
        st.add(step(210, (mc, s) -> mc.setScreen(new LogisticsScreen(null))));
        st.add(step(225, (mc, s) -> shot(mc, "oc_ui_w_logistics")));
        st.add(step(230, (mc, s) -> mc.setScreen(new LawScreen(null))));
        st.add(step(245, (mc, s) -> shot(mc, "oc_ui_w_laws")));
        // ---- the world map, and its right-click menu over the test town
        st.add(step(250, (mc, s) -> guard.accept(() -> {
            var t = ClientTowns.towns().stream().filter(x -> x.name().equals("Widgetford")).findFirst().orElse(null);
            check.accept(t != null, "the client knows Widgetford");
            if (t == null) return;
            dev.octocraft.client.worldmap.WorldMapScreen.focus(t.centre().getX(), t.centre().getZ(), 6);
            mc.setScreen(new dev.octocraft.client.worldmap.WorldMapScreen(null));
        })));
        st.add(step(270, (mc, s) -> guard.accept(() -> {
            var t = ClientTowns.towns().stream().filter(x -> x.name().equals("Widgetford")).findFirst().orElse(null);
            if (t == null || mc.screen == null) return;
            check.accept(MapMenus.townAt(t.centre().getX() + 3, t.centre().getZ() - 3) == t, "the map finds the town at its centre");
            int gw = mc.getWindow().getGuiScaledWidth(), gh = mc.getWindow().getGuiScaledHeight();
            MapMenus.open(mc.screen, t.centre().getX(), t.centre().getZ(), gw / 2.0, gh / 2.0, id -> {}, null);
            var cur = dev.octocraft.client.ui.UiOverlay.current();
            check.accept(cur instanceof dev.octocraft.client.ui.Menu, "the map's menu opens over the town");
            if (cur instanceof dev.octocraft.client.ui.Menu m)
                check.accept(m.find("Widgetford") >= 0 && m.find("Open in the town view") >= 0, "it names the town and opens it: " + m.labels());
        })));
        st.add(step(285, (mc, s) -> shot(mc, "oc_ui_w_worldmap_menu")));
        st.add(step(290, (mc, s) -> {
            dev.octocraft.client.ui.UiOverlay.close();
            mc.setScreen(null);
            guard.accept(() -> { if (screen[0] instanceof TownsScreen t) t.bar.setSort(0); });   // as a player would find it
            dev.octocraft.client.ui.UiMemory.put("army.tab", 0);
            log("uiwidgets: " + (ok[0] ? "PASS" : "FAIL"));
        }));
        return st;
    }

    private static List<Step> lawsSteps() {
        List<Step> st = new ArrayList<>();
        java.util.UUID[] town = new java.util.UUID[1];
        double[] base = new double[8];
        boolean[] ok = {true};
        java.util.function.BiConsumer<Boolean, String> check = (good, what) -> {
            log("laws: " + (good ? "ok " : "WRONG ") + what);
            if (!good) ok[0] = false;
        };
        st.add(step(0, (mc, s) -> s.execute(() -> {
            BlockPos at = new BlockPos(500000, 0, 0);
            var w = dev.octocraft.world.OctoWorldData.get(s).state;
            ServerPlayer p = player(s);
            var n = w.nationOf(p.getUUID());
            if (n == null) {                                     // a nation first, so the test town is handed to it
                n = new dev.octocraft.world.Nation(java.util.UUID.randomUUID(), "Law Test", 0x55AA33, p.getUUID());
                w.nations.put(n.id, n);
            }
            TownRecord t = testCity(s, at, "Lawton", false, "sawmill", "small_arms_works", "brickworks", "barracks",
                    "workers_housing", "workers_housing", "workers_housing", "wheat_farm");
            town[0] = t.id();
            if (!n.id.equals(t.nation())) log("laws: WARNING Lawton belongs to " + t.nation() + " not " + n.id);
            n.capital = t.id();
            n.laws.clear();
            n.pending.clear();
            TownState ts = TownData.get(s).state(t.id());
            ts.population = 100;
            TownService.recompute(ts);
        })));
        st.add(step(60, (mc, s) -> s.execute(() -> {
            var w = dev.octocraft.world.OctoWorldData.get(s).state;
            var n = w.nationOf(player(s).getUUID());
            TownRecord t = townNamed(s, "Lawton");
            TownState ts = TownData.get(s).state(t.id());
            TownService.lawsOf(s, t, ts);
            dev.octocraft.world.TerritoryService.refreshPopulation(s, w);
            base[0] = dev.octocraft.town.Labour.workforce(ts);
            for (PlacedBuilding b : ts.buildings) {
                var e = BuildingTypes.get(b.type);
                if (e.isEmpty() || e.get().type().production().isEmpty()) continue;
                double o = TownService.lawOutput(ts, b, e.get().type().production().get());
                log("laws: default laws: " + b.type.getPath() + " output x" + o);
                check.accept(Math.abs(o - 1) < 1e-6, "default output of " + b.type.getPath() + " = " + o);
            }
            base[1] = ts.stats.happiness;
            base[2] = dev.octocraft.world.law.Treasury.incomePerDay(w, n);
            base[3] = dev.octocraft.world.law.LawService.stability(w, n);
            log("laws: default: workforce " + base[0] + " of " + ts.population + ", happiness " + base[1] + ", taxes " + base[2] + "/day, stability " + base[3]
                    + ", treasury " + n.treasury + ", nation population " + n.population);
            check.accept(base[0] == 90, "default workforce is 90% of 100 people (" + base[0] + ")");
        })));
        st.add(step(80, (mc, s) -> s.execute(() -> {
            var w = dev.octocraft.world.OctoWorldData.get(s).state;
            var n = w.nationOf(player(s).getUUID());
            n.laws.put("industrial_policy", "total_war");
            n.laws.put("conscription", "total_mobilisation");
            n.laws.put("taxation", "very_high_taxes");
            n.laws.put("public_services", "universal_services");
            n.laws.put("government", "absolute_monarchy");
            n.laws.put("military_spending", "wartime");
            n.laws.put("military_training", "elite_training");
            n.laws.put("trade", "autarky");
        })));
        st.add(step(130, (mc, s) -> s.execute(() -> {
            var w = dev.octocraft.world.OctoWorldData.get(s).state;
            var n = w.nationOf(player(s).getUUID());
            TownRecord t = townNamed(s, "Lawton");
            TownState ts = TownData.get(s).state(t.id());
            for (var m : dev.octocraft.world.law.Mod.values()) log("laws: town reads " + m + " = " + String.format("%.3f", ts.law(m)));
            check.accept(Math.abs(ts.law(dev.octocraft.world.law.Mod.MIL_OUTPUT) - 0.5) < 1e-6, "total war: military output +50%");
            int wf = dev.octocraft.town.Labour.workforce(ts);
            check.accept(wf == 55, "total mobilisation: workforce 90%-35% = 55 of 100 (" + wf + ")");
            for (PlacedBuilding b : ts.buildings) {
                var e = BuildingTypes.get(b.type);
                if (e.isEmpty() || e.get().type().production().isEmpty()) continue;
                double o = TownService.lawOutput(ts, b, e.get().type().production().get());
                String id = b.type.getPath();
                double want = id.equals("small_arms_works") ? 1.5 : id.equals("wheat_farm") ? 1 + 0.10 + 0.15 : 1 - 0.40;
                check.accept(Math.abs(o - want) < 1e-6, id + " output x" + String.format("%.2f", o) + " (want " + want + ")");
            }
            check.accept(Math.abs(ts.law(dev.octocraft.world.law.Mod.HAPPINESS) + 0.20) < 1e-6,
                    "happiness -20 points (universal services +15, very high taxes -20, total war -10, communist -5): " + ts.law(dev.octocraft.world.law.Mod.HAPPINESS));
            double inc = dev.octocraft.world.law.Treasury.incomePerDay(w, n);
            check.accept(base[2] > 0 && Math.abs(inc - base[2] * 1.35) < 0.01, "very high taxes: taxes " + base[2] + " -> " + inc + " a day");
            double sp = dev.octocraft.world.law.Treasury.spendingPerDay(w, n);
            log("laws: spending " + sp + " a day (wartime 15% + universal services 12% + elite training 3% of taxes, plus soldiers' pay)");
            // construction speed: a site's builder steps with communist state (+15%) and autarky (-10%): +5%
            check.accept(Math.abs(ts.law(dev.octocraft.world.law.Mod.CONSTRUCTION) - 0.05) < 1e-6, "construction +5% (communist +15%, autarky -10%)");
        })));
        // recruitment: total mobilisation trains; disarmed refuses
        st.add(step(150, (mc, s) -> s.execute(() -> {
            ServerPlayer p = player(s);
            var w = dev.octocraft.world.OctoWorldData.get(s).state;
            var n = w.nationOf(p.getUUID());
            TownRecord t = townNamed(s, "Lawton");
            TownState ts = TownData.get(s).state(t.id());
            dev.octocraft.war.Formations.ensure(w);
            var tpl = w.templates.stream().filter(x -> x.nation.equals(n.id) && x.name.equals("Militia Regiment")).findFirst().orElseThrow();
            tpl.stats().equipment.forEach((k, c) -> ts.stockpile.merge(k, c * 4, Integer::sum));
            ts.population = 300;
            TownService.recompute(ts);
            int men = tpl.stats().men;
            w.divisions.removeIf(d -> d.nation.equals(n.id) && d.home.equals(t.id()));
            n.laws.put("conscription", "disarmed");
            n.treasury = Math.max(n.treasury, 100000);              // raising costs coins: the cap, not the purse, must stop it
            int civ = 0;
            for (TownRecord x : OctoWorld.get(s).towns()) if (n.id.equals(x.nation())) civ += TownData.get(s).state(x.id()).population;
            int soldiers = 0;
            for (var d : w.divisions) if (d.nation.equals(n.id)) soldiers += d.men;
            log("laws: " + men + "-man division; nation has " + civ + " civilians and " + soldiers + " soldiers");
            String err = null;
            for (int i = 0; i < 8 && err == null; i++) err = dev.octocraft.war.ArmyService.train(s, w, n, tpl.id.toString(), t.id().toString());
            check.accept(err != null && err.startsWith("Conscription allows"), "disarmed: training past 10% refused: " + err);
            int under = 0;
            for (var d : w.divisions) if (d.nation.equals(n.id)) under += d.men;
            n.laws.put("conscription", "total_mobilisation");
            String err2 = dev.octocraft.war.ArmyService.train(s, w, n, tpl.id.toString(), t.id().toString());
            check.accept(err2 == null || !err2.startsWith("Conscription"), "total mobilisation: the next division may train (" + err2 + ")");
            // training time: elite training -30%, wartime +20%: 0.9 x speed
            var last = w.divisions.getLast();
            long dur = last.readyAt - s.overworld().getGameTime();
            long want = Math.round(tpl.stats().trainSeconds * 20L / 0.9);
            check.accept(Math.abs(dur - want) <= 2, "training takes " + dur + " ticks (base " + tpl.stats().trainSeconds * 20 + ", want " + want + ")");
            log("laws: " + under + " men under arms after disarmed refused");
        })));
        st.add(step(180, (mc, s) -> s.execute(() -> {
            var w = dev.octocraft.world.OctoWorldData.get(s).state;
            var n = w.nationOf(player(s).getUUID());
            var d = w.divisions.getLast();
            double org = d.stats().org;
            check.accept(Math.abs(d.orgMax() - org * 1.10) < 1e-6, "wartime: organisation +10%: " + org + " -> " + d.orgMax());
            check.accept(Math.abs(d.lawQuality - (-0.20 + 0.05)) < 1e-6, "total mobilisation -20% + elite training +5% quality: " + d.lawQuality);
            check.accept(Math.abs(d.lawSupply - 0.05) < 1e-6 && Math.abs(d.lawUpkeep + 0.20) < 1e-6, "wartime: supply +5%, upkeep -20%: " + d.lawSupply + ", " + d.lawUpkeep);
            // the treasury: broke, then paid back in coins
            n.treasury = 1;
            for (var x : w.divisions) if (x.nation.equals(n.id)) x.men = Math.max(x.men, 2000);      // a huge army's pay
            dev.octocraft.world.law.Treasury.tick(s, w, n, 0.1);
            check.accept(n.unpaid && n.treasury == 0, "a huge army's pay empties the treasury: unpaid " + n.unpaid + ", spending " + Math.round(n.spending));
            double stab = dev.octocraft.world.law.LawService.stability(w, n);
            log("laws: stability unpaid " + stab);
            TownRecord t = townNamed(s, "Lawton");
            TownState ts = TownData.get(s).state(t.id());
            TownService.lawsOf(s, t, ts);
            check.accept(ts.unpaid, "the towns know the bills are unpaid");
            w.divisions.removeIf(x -> x.nation.equals(n.id) && x.home.equals(t.id()));
            n.treasury = 500;
            dev.octocraft.world.law.Treasury.tick(s, w, n, 0.01);
            check.accept(!n.unpaid, "back in credit: bills paid again");
            command(s, "treasury withdraw 100");
        })));
        st.add(step(200, (mc, s) -> s.execute(() -> {
            ServerPlayer p = player(s);
            var n = dev.octocraft.world.OctoWorldData.get(s).state.nationOf(p.getUUID());
            int coins = p.getInventory().countItem(dev.octocraft.registry.ModItems.COIN.get());
            check.accept(coins == 100, "withdrew 100 coins at the capital (" + coins + " carried, treasury " + Math.round(n.treasury) + ")");
            base[4] = n.treasury;
            command(s, "treasury deposit");
        })));
        st.add(step(220, (mc, s) -> s.execute(() -> {
            ServerPlayer p = player(s);
            var n = dev.octocraft.world.OctoWorldData.get(s).state.nationOf(p.getUUID());
            int coins = p.getInventory().countItem(dev.octocraft.registry.ModItems.COIN.get());
            check.accept(coins == 0 && Math.abs(n.treasury - base[4] - 100) < 1, "paid the coins back in (" + coins + " carried, treasury " + Math.round(n.treasury) + ")");
        })));
        st.add(step(230, (mc, s) -> mc.setScreen(new dev.octocraft.client.LawScreen(null))));
        st.add(step(260, (mc, s) -> shot(mc, "oc_laws")));
        st.add(step(265, (mc, s) -> {
            mc.setScreen(null);
            pass("laws", ok[0], "every checked law modifier reached its system and the treasury works");
        }));
        return st;
    }


    // ---------------------------------------------------------------- towing: a division's guns limbered up and towed by their lorries

    private static java.util.UUID towDiv;

    private static void towLog(MinecraftServer s, String when) {
        var w = dev.octocraft.world.OctoWorldData.get(s).state;
        var d = w.divisions.stream().filter(x -> x.id.equals(towDiv)).findFirst().orElse(null);
        if (d == null) { log("towing: " + when + ": division gone"); return; }
        StringBuilder b = new StringBuilder(String.format("towing: %s: division at %.0f,%.0f %s;", when, d.x, d.z, d.status));
        int guns = 0, hitched = 0, lorries = 0;
        for (var e : s.overworld().getAllEntities()) {
            if (!(e instanceof dev.octocraft.vehicle.VehicleEntity v) || v.isRemoved()) continue;
            if (Math.hypot(v.getX() - d.x, v.getZ() - d.z) > 150) continue;   // only this division's (other tests leave guns about)
            if (dev.octocraft.vehicle.Emplacements.towed(v.model())) {
                guns++;
                if (v.towedBy != null) hitched++;
                b.append(String.format(" [%s %.0f,%.0f %s]", v.model(), v.getX(), v.getZ(), v.towedBy != null ? "towed" : "unlimbered"));
            } else if (v.model().startsWith("truck_") || v.model().startsWith("horse_wagon")) lorries++;
        }
        log(b + " | guns " + guns + " hitched " + hitched + " lorries " + lorries);
        TOW_HITCHED.put(when, hitched);
        TOW_GUNS.put(when, guns);
    }

    private static final java.util.Map<String, Integer> TOW_HITCHED = new java.util.HashMap<>(), TOW_GUNS = new java.util.HashMap<>();

    private static List<Step> towingSteps() {
        List<Step> st = new ArrayList<>();
        double X = 96000, Z = 96000;
        st.add(step(0, (mc, s) -> s.execute(() -> {
            command(s, "gamemode creative");
            command(s, "time set noon");
            player(s).teleportTo(s.overworld(), X - 30, -45, Z - 50, -30, 25);
        })));
        st.add(step(40, (mc, s) -> s.execute(() -> {
            ServerPlayer p = player(s);
            var w = dev.octocraft.world.OctoWorldData.get(s).state;
            if (w.nationOf(p.getUUID()) == null) dev.octocraft.world.TerritoryService.createNation(p, "Tow Blue", 0x3B6FD9, "german");
            var blue = w.nationOf(p.getUUID());
            var d = fieldDiv(s, blue.id, "Tow Blue Inf", X, Z, "light_infantry", "light_infantry", "artillery", "artillery", "grenadiers");
            d.facing = -90;
            towDiv = d.id;
        })));
        st.add(step(160, (mc, s) -> s.execute(() -> towLog(s, "deployed"))));
        st.add(step(165, (mc, s) -> shot(mc, "oc_towing_deployed")));
        st.add(step(170, (mc, s) -> s.execute(() ->
                dev.octocraft.war.Command.handle(player(s), dev.octocraft.war.Command.Op.ORDER, List.of(towDiv.toString()), List.of(X + 90, Z), "MOVE", false))));
        for (int t = 260; t <= 3200; t += 240) {
            final int tt = t;
            st.add(step(t, (mc, s) -> s.execute(() -> {
                towLog(s, (tt - 170) / 20 + " s");
                var w = dev.octocraft.world.OctoWorldData.get(s).state;
                for (var d : w.divisions) if (d.id.equals(towDiv)) player(s).teleportTo(s.overworld(), d.x - 20, -42, d.z - 45, -20, 25);
            })));
            if (t == 740) st.add(step(t + 10, (mc, s) -> shot(mc, "oc_towing_march")));
        }
        // since the drill (war.Drill) guns stay limbered to their teams after a march unless a battle is near: the
        // player unlimbers them, and the teams unhitch
        st.add(step(2900, (mc, s) -> s.execute(() -> {
            towLog(s, "halted, still limbered");
            dev.octocraft.war.Command.handle(player(s), dev.octocraft.war.Command.Op.DRILL, List.of(towDiv.toString()), List.of(), "UNLIMBERED", false);
        })));
        st.add(step(3300, (mc, s) -> s.execute(() -> {
            towLog(s, "arrived");
            boolean towed = TOW_HITCHED.entrySet().stream().anyMatch(e -> e.getValue() > 0);
            int gunsAtEnd = TOW_GUNS.getOrDefault("arrived", 0);
            pass("towing", towed && gunsAtEnd > 0 && TOW_HITCHED.getOrDefault("arrived", 1) == 0,
                    "guns towed on the march and unlimbered on arrival (" + gunsAtEnd + " guns)");
        })));
        st.add(step(3310, (mc, s) -> shot(mc, "oc_towing_arrived")));
        return st;
    }

    // ---------------------------------------------------------------- remote: a depot out in the country, stocked by wagon

    private static java.util.UUID remoteDiv;

    private static int placeAt(MinecraftServer s, TownRecord town, String type, int cx, int cz) {
        ServerPlayer p = s.getPlayerList().getPlayers().getFirst();
        ServerLevel level = s.overworld();
        TownState st = TownData.get(s).state(town.id());
        var tpl = BuildingTypes.get(Octocraft.id(type)).orElseThrow().template(st.style, 0);
        String last = "";
        for (int r = 0; r <= 4; r++)
            for (int dx = -r; dx <= r; dx++)
                for (int dz = -r; dz <= r; dz++) {
                    if (Math.max(Math.abs(dx), Math.abs(dz)) != r) continue;
                    int x = cx + dx * 24, z = cz + dz * 24;
                    level.getChunkAt(new BlockPos(x, 0, z));
                    int y = dev.octocraft.town.Ground.groundY(level, x, z);
                    BlockPos origin = tpl.originCentredOn(new BlockPos(x, y, z), net.minecraft.world.level.block.Rotation.NONE);
                    int before = st.nextBuildingId;
                    var err = TownService.placeBuilding(p, town.id(), Octocraft.id(type), 0, origin, net.minecraft.world.level.block.Rotation.NONE);
                    if (err == null) return before;
                    last = String.valueOf(err);
                }
        log("remote: no room for " + type + ": " + last);
        return -1;
    }

    private static void remoteLog(MinecraftServer s, String when) {
        StringBuilder b = new StringBuilder("remote: " + when + ":");
        for (var r : dev.octocraft.logistics.Sites.remotes(s, null))
            b.append(" [").append(r.title()).append(" status '").append(r.b().status).append("' store ").append(r.b().store).append("]");
        var w = dev.octocraft.world.OctoWorldData.get(s).state;
        for (var f : w.freight) if (f.site >= 0)
            b.append(String.format(" {convoy to site %d: %d %s, %s, %.0f%%}", f.site, f.vehicles, f.carrier, f.cargo, 100 * f.progress(s.overworld().getGameTime())));
        for (var d : w.divisions) if (d.id.equals(remoteDiv)) b.append(String.format(" | division supply %.3f eq %.2f", d.supply, d.equipment));
        TownRecord t = townNamed(s, "Fernstadt");
        if (t != null) b.append(" | town ").append(stock(s, "Fernstadt", "small_arms_ammo", "artillery_shells"))
                .append("storage ").append(TownData.get(s).state(t.id()).stats.storage);
        log(b.toString());
    }

    private static List<Step> remoteSteps() {
        List<Step> st = new ArrayList<>();
        BlockPos at = new BlockPos(110000, 0, 110000);
        int RX = at.getX() + 240, RZ = at.getZ();
        st.add(step(0, (mc, s) -> s.execute(() -> {
            ServerPlayer p = player(s);
            command(s, "gamemode creative");
            dev.octocraft.world.TerritoryService.createNation(p, "Remote Test", 0x557733, "german");
            foundTestTown(s, at, "german", "Fernstadt");
            TownRecord town = townNamed(s, "Fernstadt");
            OctoWorld.get(s).setTier(s, town, dev.octocraft.world.SettlementTier.CITY);
            town = townNamed(s, "Fernstadt");
            TownData.get(s).state(town.id()).tier = town.tier();
            var w = dev.octocraft.world.OctoWorldData.get(s).state;
            var n = w.nationOf(p.getUUID());
            // the nation's land out where the field sites go
            for (int cx = (RX >> 4) - 8; cx <= (RX >> 4) + 8; cx++)
                for (int cz = (RZ >> 4) - 8; cz <= (RZ >> 4) + 8; cz++) w.claims.putIfAbsent(net.minecraft.world.level.ChunkPos.asLong(cx, cz), n.id);
            log("remote: depot " + placeAt(s, town, "supply_depot", RX, RZ + 60));
            log("remote: the town's own depot (its wagons drive out) " + placeAt(s, town, "supply_depot", at.getX() - 20, at.getZ() - 22));
            // wagons keep to roads since 0.3: along from the town's depot, then up to the far one
            int rz = at.getZ() - 36, rx = RX - 16;
            testRoad(s, "Fernstadt", "gravel_road", at.getX() - 40, rz, rx, rz, 3);
            testRoad(s, "Fernstadt", "gravel_road", rx, rz, rx, RZ + 70, 3);
            dev.octocraft.logistics.LogisticsService.invalidate();
            command(s, "octocraft town finish");
            TownState ts = TownData.get(s).state(town.id());
            for (String[] e : new String[][]{{"small_arms_ammo", "300"}, {"artillery_shells", "200"}, {"ap_shells", "100"}})
                ts.stockpile.put("octocraft:" + e[0], Integer.parseInt(e[1]));
            ts.stockpile.put("minecraft:bread", 200);
            p.teleportTo(s.overworld(), RX - 30, 90, RZ - 60, -30, 30);
        })));
        st.add(step(60, (mc, s) -> s.execute(() -> {
            remoteLog(s, "placed");
            // the owner raises the far depot's shell level and drops its bread to nothing
            for (var r : dev.octocraft.logistics.Sites.remotes(s, null)) {
                log("remote: levels before " + dev.octocraft.logistics.Sites.targets(r));
                var e1 = dev.octocraft.town.TownService.setSiteLevel(player(s), r.town().id(), r.b().id, "octocraft:artillery_shells", 400);
                var e2 = dev.octocraft.town.TownService.setSiteLevel(player(s), r.town().id(), r.b().id, "minecraft:bread", 0);
                var e3 = dev.octocraft.town.TownService.setSiteLevel(player(s), r.town().id(), r.b().id, "minecraft:diamond", 5);
                log("remote: levels after " + dev.octocraft.logistics.Sites.targets(r) + " errors " + e1 + " / " + e2 + " / " + (e3 == null ? null : e3.getString()));
            }
        })));
        for (int t = 200; t <= 3800; t += 300) {
            final int tt = t;
            st.add(step(t, (mc, s) -> s.execute(() -> remoteLog(s, tt / 20 + " s"))));
        }
        st.add(step(2400, (mc, s) -> shot(mc, "oc_remote_sites")));
        // a division short of supplies beside the depot
        st.add(step(3810, (mc, s) -> s.execute(() -> {
            var w = dev.octocraft.world.OctoWorldData.get(s).state;
            var d = fieldDiv(s, w.nationOf(player(s).getUUID()).id, "Remote Inf", RX + 40, RZ + 60, "light_infantry", "light_infantry", "rifle_company");
            d.supply = 0.3;
            remoteDiv = d.id;
        })));
        for (int t = 3900; t <= 4500; t += 200) {
            final int tt = t;
            st.add(step(t, (mc, s) -> s.execute(() -> remoteLog(s, "division " + (tt - 3810) / 20 + " s"))));
        }
        st.add(step(4520, (mc, s) -> s.execute(() -> {
            int shells = 0, sites = 0;
            for (var r : dev.octocraft.logistics.Sites.remotes(s, null)) {
                sites++;
                shells += r.b().store.getOrDefault("octocraft:artillery_shells", 0);
            }
            pass("remote", sites == 1 && shells > 0, "the far depot stocked by the town's wagons: " + sites + " site, " + shells + " shells");
        })));
        return st;
    }

    // ---------------------------------------------------------------- roads over rough ground, wagons on roads

    private static String roadHeights(ServerLevel level, int x0, int x1, int z, int g) {
        StringBuilder b = new StringBuilder();
        for (int x = x0; x <= x1; x++) {
            int y = g + 10;
            while (y > g - 4 && level.getBlockState(new BlockPos(x, y, z)).isAir()) y--;
            var st = level.getBlockState(new BlockPos(x, y, z));
            String n = net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(st.getBlock()).getPath();
            b.append(' ').append(y - g).append(n.contains("gravel") ? "" : n.contains("plank") ? "b" : n.contains("dirt_path") ? "p" : "?" + n);
        }
        return b.toString();
    }

    /**
     * Town roads over a knoll, a tree, a river with a raised far bank and a player's bricks; a road refused up a cliff
     * and a building refused on a pillar; two towns joined by a world-map road and a wagon supply line between them.
     */
    private static List<Step> roadBuildSteps() {
        List<Step> st = new ArrayList<>();
        BlockPos at = new BlockPos(140000, 0, 0), at2 = new BlockPos(140240, 0, 0);   // 15 chunks: towns stand 13 apart
        int[] g = new int[1];
        st.add(step(0, (mc, s) -> s.execute(() -> {
            ServerPlayer p = player(s);
            command(s, "gamemode creative");
            dev.octocraft.world.TerritoryService.createNation(p, "Road Test", 0x775533, "german");
            foundTestTown(s, at2, "german", "Kreuzweg");
            foundTestTown(s, at, "german", "Rampton");
            ServerLevel level = s.overworld();
            int gx = ground.getX(), gz = ground.getZ(), G = ground.getY();
            g[0] = G;
            var stone = net.minecraft.world.level.block.Blocks.STONE.defaultBlockState();
            for (int x = gx - 40; x <= gx + 40; x++)
                for (int z = gz - 40; z <= gz + 40; z++) level.getChunk(x >> 4, z >> 4);
            for (int z = gz + 12; z <= gz + 28; z++) {
                for (int x = gx - 24; x <= gx - 8; x++)                  // a knoll up to 3 high
                    for (int h = 1; h <= 3 - Math.abs(x - (gx - 16)) / 3; h++) level.setBlockAndUpdate(new BlockPos(x, G + h, z), stone);
                for (int x = gx + 10; x <= gx + 30; x++)                 // the far bank 2 higher
                    for (int h = 1; h <= 2; h++) level.setBlockAndUpdate(new BlockPos(x, G + h, z), stone);
            }
            for (int x = gx + 4; x <= gx + 9; x++)                       // a river 3 deep
                for (int z = gz + 8; z <= gz + 32; z++)
                    for (int y = G - 2; y <= G; y++) level.setBlockAndUpdate(new BlockPos(x, y, z), net.minecraft.world.level.block.Blocks.WATER.defaultBlockState());
            for (int h = 1; h <= 5; h++)                                 // an oak on the line
                level.setBlockAndUpdate(new BlockPos(gx - 4, G + h, gz + 20), net.minecraft.world.level.block.Blocks.OAK_LOG.defaultBlockState());
            for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++) for (int h = 5; h <= 6; h++)
                if (x != 0 || z != 0 || h == 6) level.setBlockAndUpdate(new BlockPos(gx - 4 + x, G + h, gz + 20 + z),
                        net.minecraft.world.level.block.Blocks.OAK_LEAVES.defaultBlockState().setValue(net.minecraft.world.level.block.LeavesBlock.PERSISTENT, true));
            var bricks = net.minecraft.world.level.block.Blocks.BRICKS.defaultBlockState();   // a player's blocks on the line
            level.setBlockAndUpdate(new BlockPos(gx + 14, G + 3, gz + 20), bricks);
            level.setBlockAndUpdate(new BlockPos(gx + 16, G + 2, gz + 19), bricks);
            for (int x = gx + 2; x <= gx + 6; x++)                       // a cliff
                for (int z = gz - 26; z <= gz - 14; z++)
                    for (int h = 1; h <= 15; h++) level.setBlockAndUpdate(new BlockPos(x, G + h, z), stone);
            for (int x = gx + 20; x <= gx + 23; x++)                     // a pillar
                for (int z = gz - 24; z <= gz - 21; z++)
                    for (int h = 1; h <= 12; h++) level.setBlockAndUpdate(new BlockPos(x, G + h, z), stone);
            TownRecord t = townNamed(s, "Rampton");
            log("roadbuild: road " + TownService.placeRoad(p, t.id(), "gravel_road", gx - 28, gz + 20, gx + 30, gz + 20, 4));
            log("roadbuild: crossing " + TownService.placeRoad(p, t.id(), "dirt_road", gx - 2, gz + 10, gx - 2, gz + 30, 2));
            log("roadbuild: cliff road (tunnels through) " + TownService.placeRoad(p, t.id(), "gravel_road", gx - 10, gz - 20, gx + 14, gz - 20, 3));
            var house = BuildingTypes.get(Octocraft.id("workers_housing")).orElseThrow();
            BlockPos ho = house.template(TownData.get(s).state(t.id()).style, 0).originCentredOn(new BlockPos(gx + 22, G + 12, gz - 22), net.minecraft.world.level.block.Rotation.NONE);
            log("roadbuild: house on the pillar (refused) " + TownService.placeBuilding(p, t.id(), house.id(), 0, ho, net.minecraft.world.level.block.Rotation.NONE));
            // the wagon line: depots in both towns, a line before any road joins them
            TownRecord t2 = townNamed(s, "Kreuzweg");
            log("roadbuild: depots " + placeAt(s, t, "supply_depot", gx - 20, gz - 22) + " " + placeAt(s, t2, "supply_depot", at2.getX() - 20, gz - 22));
            for (TownState ts : TownData.get(s).all())
                for (PlacedBuilding b : ts.buildings) if (!b.complete) BuildingTypes.get(b.type).ifPresent(e -> TownService.finishSite(level, b, e));
            TownData.get(s).state(t.id()).stockpile.put("minecraft:oak_log", 500);
            TownData.get(s).state(t2.id()).stockpile.clear();           // room at the other end
            dev.octocraft.logistics.LogisticsService.handle(p, dev.octocraft.logistics.LogisticsService.Op.ADD_LINE,
                    t.id().toString(), t2.id().toString(), "minecraft:oak_log|wagon", 64, 0);
        })));
        st.add(step(40, (mc, s) -> s.execute(() -> {
            ServerLevel level = s.overworld();
            for (TownState ts : TownData.get(s).all()) for (var r : ts.roads) if (!r.complete) TownService.finishRoad(level, r);
            int gx = at.getX(), gz = at.getZ(), G = g[0];
            log("roadbuild: heights along the road (dy, b = bridge, p = path, ? = something else):" + roadHeights(level, gx - 28, gx + 30, gz + 20, G));
            log("roadbuild: heights along its edge:" + roadHeights(level, gx - 28, gx + 30, gz + 21, G));
            log("roadbuild: bricks kept " + level.getBlockState(new BlockPos(gx + 14, G + 3, gz + 20)).is(net.minecraft.world.level.block.Blocks.BRICKS)
                    + " " + level.getBlockState(new BlockPos(gx + 16, G + 2, gz + 19)).is(net.minecraft.world.level.block.Blocks.BRICKS)
                    + ", oak trunk gone " + level.getBlockState(new BlockPos(gx - 4, G + 3, gz + 20)).isAir());
            var w = dev.octocraft.world.OctoWorldData.get(s).state;
            log("roadbuild: line before any road: " + w.supplyLines.stream().map(l -> l.status).toList());
            var n = w.nationOf(player(s).getUUID());
            var net = dev.octocraft.logistics.Network.build(s, n.id, false);
            var pth = net.route(gx - 2, gz + 8, gx + 28, gz + 22, 3, 32, 1.5);
            log("roadbuild: from the crossing road onto the street: " + (pth == null ? "none" : java.util.Arrays.stream(pth.points())
                    .mapToObj(q -> (dev.octocraft.world.Route.x(q) - gx) + "," + (dev.octocraft.world.Route.z(q) - gz)).toList()));
            // the world-map road between the towns, past both depots
            List<Long> pts = List.of(dev.octocraft.world.Route.pack(gx - 40, gz - 36), dev.octocraft.world.Route.pack(at2.getX() + 20, gz - 36));
            log("roadbuild: world road " + dev.octocraft.world.RouteService.build(player(s), "gravel_road", 3, pts));
            for (TownState ts : TownData.get(s).all()) for (var r : ts.roads) if (!r.complete) TownService.finishRoad(level, r);
            dev.octocraft.logistics.LogisticsService.invalidate();
            player(s).teleportTo(level, gx - 12, G + 18, gz - 50, 20f, 40f);
        })));
        st.add(step(300, (mc, s) -> s.execute(() -> {
            var w = dev.octocraft.world.OctoWorldData.get(s).state;
            int gx = at.getX(), gz = at.getZ();
            log("roadbuild: line after the road: " + w.supplyLines.stream().map(l -> l.status).toList());
            for (var f : w.freight) {
                int far = 0;
                for (long q : f.path) far = Math.max(far, Math.abs(dev.octocraft.world.Route.z(q) - (gz - 36)));
                log("roadbuild: freight " + f.carrier + " " + f.path.length + " points, furthest " + far + " off the road line: "
                        + java.util.Arrays.stream(f.path).mapToObj(q -> (dev.octocraft.world.Route.x(q) - gx) + "," + (dev.octocraft.world.Route.z(q) - gz)).toList());
            }
        })));
        st.add(step(320, (mc, s) -> shot(mc, "oc_roadbuild_depot")));
        st.add(step(330, (mc, s) -> s.execute(() -> player(s).teleportTo(s.overworld(), at.getX() + 1, g[0] + 9, at.getZ() + 40, 180f, 25f))));
        st.add(step(380, (mc, s) -> shot(mc, "oc_roadbuild_road")));
        st.add(step(390, (mc, s) -> s.execute(() -> player(s).teleportTo(s.overworld(), at.getX() + 36, g[0] + 7, at.getZ() + 24, 90f, 15f))));
        st.add(step(440, (mc, s) -> shot(mc, "oc_roadbuild_side")));
        st.add(step(700, (mc, s) -> s.execute(() -> player(s).teleportTo(s.overworld(), at.getX() + 15, g[0] + 8, at.getZ() - 44, 78f, 15f))));
        st.add(step(760, (mc, s) -> shot(mc, "oc_roadbuild_wagon")));
        return st;
    }

    // ---------------------------------------------------------------- a battlefield to play on by hand

    /**
     * fieldarms: in the world, a battery comes into action in a straight line, every gun with its crew, and fires
     * volleys; cavalrymen are mounted, and stay so; a mixed force has its foot in the centre, horse left, guns right
     */
    private static List<Step> fieldArmsSteps() {
        List<Step> st = new ArrayList<>();
        final int X = 1_700_000;
        boolean[] ok = {true};
        java.util.UUID[] ids = new java.util.UUID[4];
        var check = checker("fieldarms", ok);
        st.add(step(0, (mc, s) -> s.execute(() -> {
            var w = dev.octocraft.world.OctoWorldData.get(s).state;
            command(s, "gamemode creative");
            command(s, "time set noon");
            milLoad(s, X - 60, -120, X + 220, 120, true);
            var blue = testNation(s, "Gunland", "british", 0x2266AA);
            var red = testNation(s, "Targetland", "french", 0xAA2222);
            w.setRelation(blue.id, red.id, dev.octocraft.world.Relation.WAR);
            var g = fieldDiv(s, blue.id, "Test Battery", X, 0, GUN, GUN);
            var h = fieldDiv(s, blue.id, "Test Horse", X, 50, CAV, CAV, CAV);
            var m = fieldDiv(s, blue.id, "Test Mixed", X, -60, LI, LI, CAV, GUN);
            var r = fieldDiv(s, red.id, "Test Marks", X + 115, 0, LI, LI, LI, LI, LI, LI, LI, LI, LI, LI, LI, LI);
            for (var d : List.of(g, h, m)) { d.facing = -90; d.faceHeld = true; d.order = dev.octocraft.war.Order.hold(); }
            for (var d : List.of(g, m)) { d.guns = Drill.Form.UNLIMBERED; d.gunsHeld = true; }
            h.roe = dev.octocraft.war.Doctrine.Roe.HOLD_FIRE;
            r.facing = 90; r.order = dev.octocraft.war.Order.hold(); r.roe = dev.octocraft.war.Doctrine.Roe.HOLD_FIRE;
            ids[0] = g.id; ids[1] = h.id; ids[2] = m.id; ids[3] = r.id;
            player(s).teleportTo(s.overworld(), X - 14, -52, 10, -70f, 22f);
        })));
        st.add(step(120, (mc, s) -> shot(mc, "oc_arms_battery")));
        for (int k = 140; k < 420; k += 20) st.add(step(k, (mc, s) -> s.execute(() -> {
            StringBuilder b = new StringBuilder("fieldarms: " + dev.octocraft.war.DivisionVehicles.batteryState(ids[0]));
            var mk = byId(s, ids[3]);
            if (mk != null) b.append(" marks ").append(mk.men).append(" men, ").append(dev.octocraft.war.Soldiers.of(mk.id).size()).append(" standing at ").append(Math.round(mk.x - X)).append(", ").append(mk.status);
            for (Object[] o : dev.octocraft.war.DivisionVehicles.served(ids[0])) b.append(" [").append(dev.octocraft.war.DivisionVehicles.gunState((dev.octocraft.vehicle.VehicleEntity) o[0])).append("]");
            log(b.toString());
        })));
        st.add(step(420, (mc, s) -> s.execute(() -> {
            var guns = dev.octocraft.war.DivisionVehicles.served(ids[0]);
            StringBuilder b = new StringBuilder();
            double lo = 1e9, hi = -1e9;
            int least = 99;
            for (Object[] o : guns) {
                var v = (dev.octocraft.vehicle.VehicleEntity) o[0];
                lo = Math.min(lo, v.getX()); hi = Math.max(hi, v.getX());
                least = Math.min(least, (int) o[1]);
                b.append(String.format(" (%.1f,%.1f yaw %.0f crew %d)", v.getX() - X, v.getZ(), v.getYRot(), (int) o[1]));
            }
            int[] f = dev.octocraft.war.DivisionVehicles.fired(ids[0]);
            for (Object[] o : guns) log("fieldarms: gun " + dev.octocraft.war.DivisionVehicles.gunState((dev.octocraft.vehicle.VehicleEntity) o[0]));
            check.accept(guns.size() >= 4 && hi - lo < 2.5, guns.size() + " guns in a straight line:" + b);
            check.accept(least >= 3, "every gun has its crew (least " + least + ")");
            check.accept(f[2] >= 2, "volleys " + f[0] + ", rounds " + f[1] + ", " + f[2] + " of them by the whole battery");
            var horse = dev.octocraft.war.Soldiers.of(ids[1]);
            check.accept(!horse.isEmpty() && horse.stream().allMatch(x -> x.mounted() && x.getBbHeight() > 2.4), horse.size() + " cavalrymen, all mounted");
            double[] z = new double[3];
            int[] n = new int[3];
            for (var x : dev.octocraft.war.Soldiers.of(ids[2])) {
                int a = x.mounted() ? 1 : x.gunAct() > 0 ? 2 : 0;
                z[a] += x.getZ(); n[a]++;
            }
            for (int a = 0; a < 3; a++) z[a] /= Math.max(1, n[a]);
            // facing east the right hand is south (+z)
            check.accept(n[0] > 0 && n[1] > 0 && n[2] > 0 && z[1] < z[0] && z[0] < z[2],
                    String.format("mixed: %d foot at z %.1f, %d horse at %.1f, %d gunners at %.1f", n[0], z[0], n[1], z[1], n[2], z[2]));
            player(s).teleportTo(s.overworld(), X - 9, -56, 12, -50f, 18f);
        })));
        st.add(step(450, (mc, s) -> { shot(mc, "oc_arms_crew"); s.execute(() -> player(s).teleportTo(s.overworld(), X + 12, -56, 42, 60f, 14f)); }));
        st.add(step(480, (mc, s) -> { shot(mc, "oc_arms_horse"); s.execute(() -> {
            var h = byId(s, ids[1]);
            var o = new dev.octocraft.war.Order(dev.octocraft.war.Order.Type.MOVE);
            o.points.add(new double[] {X + 60, 50});
            h.order = o;
            player(s).teleportTo(s.overworld(), X - 20, -42, -60, -90f, 30f);
        }); }));
        st.add(step(520, (mc, s) -> { shot(mc, "oc_arms_mixed"); s.execute(() -> player(s).teleportTo(s.overworld(), X + 34, -55, 36, 10f, 15f)); }));
        st.add(step(545, (mc, s) -> { shot(mc, "oc_arms_gallop"); pass("fieldarms", ok[0], "guns in line, crewed, in volleys; cavalry mounted; a mixed force's three arms"); }));
        return st;
    }

    /**
     * chargerun: horse and foot charging in the world, measured every tick: how fast the men go, how often one stands
     * still or lurches on the way, how soon they strike home, and that they come to blows
     */
    private static List<Step> chargeRunSteps() {
        List<Step> st = new ArrayList<>();
        final int X = 1_800_000;
        boolean[] ok = {true};
        java.util.UUID[] ids = new java.util.UUID[4];
        var check = checker("chargerun", ok);
        // per charging unit: ticks watched, ticks standing still, sum of speeds, sum of changes of speed, tick it struck home
        double[][] m = new double[2][5];
        long[] at = {0};
        java.util.Map<Integer, double[]> was = new java.util.HashMap<>();
        st.add(step(0, (mc, s) -> s.execute(() -> {
            var w = dev.octocraft.world.OctoWorldData.get(s).state;
            command(s, "gamemode creative");
            command(s, "time set noon");
            milLoad(s, X - 100, -100, X + 160, 100, true);
            // broken ground to ride over: low banks and a wall across part of the way
            milFill(s.overworld(), X - 20, -60, -60, X - 12, -60, 60, net.minecraft.world.level.block.Blocks.GRASS_BLOCK.defaultBlockState());
            milFill(s.overworld(), X - 30, -60, 34, X - 30, -59, 40, net.minecraft.world.level.block.Blocks.COBBLESTONE.defaultBlockState());
            var blue = testNation(s, "Sabreland", "british", 0x2266AA);
            var red = testNation(s, "Bayonetland", "french", 0xAA2222);
            w.setRelation(blue.id, red.id, dev.octocraft.world.Relation.WAR);
            var h = fieldDiv(s, blue.id, "Charging Horse", X - 75, -30, CAV, CAV, CAV, CAV);
            var f = fieldDiv(s, blue.id, "Charging Foot", X - 45, 30, LI, LI, LI, LI);
            var r1 = fieldDiv(s, red.id, "Standing Foot 1", X + 35, -30, LI, LI);
            var r2 = fieldDiv(s, red.id, "Standing Foot 2", X + 35, 30, LI, LI);
            for (var d : List.of(h, f)) { d.facing = -90; d.order = dev.octocraft.war.Order.hold(); }
            for (var d : List.of(r1, r2)) { d.facing = 90; d.order = dev.octocraft.war.Order.hold(); d.roe = dev.octocraft.war.Doctrine.Roe.HOLD_FIRE; }
            ids[0] = h.id; ids[1] = f.id; ids[2] = r1.id; ids[3] = r2.id;
            player(s).teleportTo(s.overworld(), X - 22, -54, 2, 150f, 14f);
        })));
        st.add(step(100, (mc, s) -> s.execute(() -> {
            for (int i = 0; i < 2; i++) {
                var d = byId(s, ids[i]);
                var e = byId(s, ids[2 + i]);
                var o = new dev.octocraft.war.Order(dev.octocraft.war.Order.Type.CHARGE);
                o.points.add(new double[] {e.x, e.z});
                o.target = e.id;
                o.run = true;
                d.order = o;
            }
        })));
        for (int k = 101; k <= 620; k++) {
            final int kk = k;
            st.add(step(k, (mc, s) -> {
                if (kk == 150) shot(mc, "oc_charge_gallop");
                if (kk == 215) shot(mc, "oc_charge_home");
                if (kk == 330) shot(mc, "oc_charge_foot");
                s.execute(() -> {
                    long tick = s.overworld().getGameTime();                   // (two steps can fall in one tick of the server, or a tick between two)
                    double dt = tick - at[0];
                    at[0] = tick;
                    if (dt <= 0) return;
                    for (int i = 0; i < 2; i++) {
                        var d = byId(s, ids[i]);
                        if (d == null) continue;
                        if (m[i][4] == 0 && d.chargeAt > 0) m[i][4] = kk;
                        for (var e : dev.octocraft.war.Soldiers.of(ids[i])) {
                            double[] p = was.put(e.getId(), new double[] {e.getX(), e.getZ(), 0});
                            if (p == null) continue;
                            double v = Math.hypot(e.getX() - p[0], e.getZ() - p[1]) / dt;
                            was.get(e.getId())[2] = v;
                            if (kk < 140 || m[i][4] > 0) continue;              // under way, not yet home
                            boolean home = false;                                // (a man at blows with the enemy has arrived)
                            for (var foe : dev.octocraft.war.Soldiers.of(ids[2 + i])) if (foe.distanceTo(e) < 7) home = true;
                            if (home) continue;
                            if (v < 0.06 && kk % 5 == 0) log(String.format("chargerun: still at %d: %s div %.1f,%.1f v %.1f", kk, e.debug(), d.x - X, d.z, Math.hypot(d.vx, d.vz)));
                            m[i][0]++;
                            if (v < 0.06) m[i][1]++;
                            m[i][2] += v;
                            m[i][3] += Math.abs(v - p[2]);
                        }
                    }
                });
            }));
        }
        st.add(step(625, (mc, s) -> s.execute(() -> {
            for (int i = 0; i < 2; i++) {
                String who = i == 0 ? "horse" : "foot";
                double v = m[i][2] / Math.max(1, m[i][0]) * 20, still = m[i][1] / Math.max(1, m[i][0]), jerk = m[i][3] / Math.max(1e-6, m[i][2]);
                var d = byId(s, ids[i]);
                var e = byId(s, ids[2 + i]);
                check.accept(m[i][4] > 0, who + " struck home after " + f2((m[i][4] - 100) / 20) + " s");
                check.accept(v > (i == 0 ? 7 : 3.8), who + " go at " + f2(v) + " blocks a second");
                check.accept(still < 0.04, who + " stand still " + f2(still * 100) + "% of the time on the way");
                check.accept(jerk < 0.2, who + " change speed by " + f2(jerk * 100) + "% a tick");
                check.accept(e == null || e.men < e.menRaised * 0.9 || e.routing, who + ": the enemy has " + (e == null ? 0 : e.men) + " of " + (e == null ? 0 : e.menRaised)
                        + " left, the chargers " + (d == null ? 0 : d.men) + " of " + (d == null ? 0 : d.menRaised));
            }
            pass("chargerun", ok[0], "charges at the gallop and the double, smoothly, home to the enemy");
            milLoad(s, X - 100, -100, X + 160, 100, false);
        })));
        return st;
    }

    /**
     * brigade: six divisions of three arms formed into a brigade and sent against a French position of equal foot and
     * guns; beside it the same force against the same enemy with everyone simply told to attack. The brigadier must do
     * better; his guns prepare the attack, his horse charges but never at a formed square, and he fights on the
     * defensive too. Two brigades also fight each other.
     */
    private static List<Step> brigadeSteps() {
        List<Step> st = new ArrayList<>();
        final int X = 1_850_000, GAP = 3000;
        boolean[] ok = {true};
        var check = checker("brigade", ok);
        // fields: 0 brigade attacks, 1 everyone attacks, 2 brigade against brigade
        java.util.List<java.util.List<java.util.UUID>> blue = new ArrayList<>(), red = new ArrayList<>();
        java.util.UUID[] gen = new java.util.UUID[4];
        java.util.Set<String> seen = new java.util.TreeSet<>();
        int[] n = new int[4];                                    // charges, charges at a formed square, orders changed, shells fired in the preparation
        java.util.Map<java.util.UUID, dev.octocraft.war.Order> last = new java.util.HashMap<>();
        st.add(step(0, (mc, s) -> s.execute(() -> {
            var w = dev.octocraft.world.OctoWorldData.get(s).state;
            player(s).teleportTo(s.overworld(), X - 9000, 100, 0, 0, 0);
            var b = testNation(s, "Brigadia", "british", 0x2266AA);
            var r = testNation(s, "Regimentia", "french", 0xAA2222);
            b.treasury = r.treasury = 10000;
            w.setRelation(b.id, r.id, dev.octocraft.world.Relation.WAR);
            for (int f = 0; f < 3; f++) {
                int z = f * GAP;
                java.util.List<java.util.UUID> us = new ArrayList<>(), them = new ArrayList<>();
                for (int i = 0; i < 4; i++) us.add(fieldDiv(s, b.id, "Foot " + f + i, X - 200, z - 60 + i * 40, LI, LI, LI).id);
                us.add(fieldDiv(s, b.id, "Horse " + f, X - 230, z + 110, HCAV, HCAV, HCAV).id);
                us.add(fieldDiv(s, b.id, "Guns " + f, X - 230, z - 110, GUN, GUN).id);
                for (int i = 0; i < 4; i++) them.add(fieldDiv(s, r.id, "Pied " + f + i, X, z - 60 + i * 40, LI, LI, LI).id);
                them.add(fieldDiv(s, r.id, "Canons " + f, X + 20, z - 90, GUN, GUN).id);
                if (f == 2) them.add(fieldDiv(s, r.id, "Cavalerie " + f, X + 40, z + 110, HCAV, HCAV, HCAV).id);
                for (var id : them) { var d = byId(s, id); d.facing = 90; d.order = dev.octocraft.war.Order.hold(); }
                for (var id : us) { var d = byId(s, id); d.facing = -90; d.order = dev.octocraft.war.Order.hold(); }
                blue.add(us); red.add(them);
                String err = dev.octocraft.war.Brigades.form(s, w, b, String.join(",", us.stream().map(Object::toString).toList()), f == 0 ? "Light Brigade" : "");
                var g = dev.octocraft.war.Operations.commander(w, us.getFirst());
                check.accept(err == null && g != null && g.army().size() == 6 && !g.brigade.isEmpty(), "formed: " + (g == null ? err : g.brigade + " under " + g.name));
                g.traits.clear();
                g.traits.add(dev.octocraft.war.General.Trait.INSPIRING);
                gen[f] = g.id;
                if (f == 1) {                                          // the same force, and general, without his hand on it
                    dev.octocraft.war.Operations.advise(s, w, b, g.id.toString(), "on");
                    for (var id : us) {
                        var d = byId(s, id);
                        var e = byId(s, them.get(Math.min(them.size() - 1, us.indexOf(id) % 4)));
                        var o = new dev.octocraft.war.Order(dev.octocraft.war.Order.Type.ATTACK);
                        o.points.add(new double[] {e.x, e.z});
                        o.target = e.id;
                        d.order = o;
                    }
                } else dev.octocraft.war.Operations.operation(s, w, b, g.id.toString(), "OFFENSIVE|" + X + "|" + z);
                if (f == 2) {
                    err = dev.octocraft.war.Brigades.form(s, w, r, String.join(",", them.stream().map(Object::toString).toList()), "");
                    var rg = dev.octocraft.war.Operations.commander(w, them.getFirst());
                    check.accept(err == null && rg != null && rg.plan == dev.octocraft.war.General.Plan.DEFEND, "the enemy's brigade, on the defensive: " + err);
                    rg.traits.clear();
                    rg.traits.add(dev.octocraft.war.General.Trait.INSPIRING);
                    gen[3] = rg.id;
                }
            }
        })));
        for (int t = 20; t <= 6000; t += 20) {
            final int tt = t;
            st.add(step(t, (mc, s) -> s.execute(() -> {
                long now = s.overworld().getGameTime();
                seen.add(dev.octocraft.war.Brigades.phase(gen[0]));
                if (gen[3] != null) seen.add("red " + dev.octocraft.war.Brigades.phase(gen[3]));
                for (int f : new int[] {0, 2}) for (var id : blue.get(f)) {
                    var d = byId(s, id);
                    if (d == null) continue;
                    var o = last.put(id, d.order);
                    if (o != null && o != d.order) {
                        n[2]++;
                        if (d.order.type == dev.octocraft.war.Order.Type.CHARGE && d.name.startsWith("Horse")) {
                            n[0]++;
                            var e = byId(s, d.order.target);
                            if (e != null && Drill.formedSquare(e, now)) n[1]++;
                        }
                    }
                    if (d.order.type == dev.octocraft.war.Order.Type.FIRE_MISSION) n[3]++;
                }
                if (tt % 300 == 0) for (int f = 0; f < 3; f++) {
                    StringBuilder b = new StringBuilder("brigade: " + tt / 20 + " s field " + f + " " + dev.octocraft.war.Brigades.phase(gen[f]) + ":");
                    for (var l : List.of(blue.get(f), red.get(f))) {
                        b.append(" |");
                        for (var id : l) {
                            var d = byId(s, id);
                            if (d == null) { b.append(" gone"); continue; }
                            b.append(String.format(" %s %.0f,%.0f %s%s %d%%/%d", d.name.substring(0, 2) + d.name.charAt(d.name.length() - 1), d.x - X, d.z - f * GAP,
                                    d.order.type, d.routing ? "!" : "", Math.round(d.orgShare() * 100), d.men));
                        }
                    }
                    log(b.toString());
                }
            })));
        }
        st.add(step(6010, (mc, s) -> s.execute(() -> {
            var w = dev.octocraft.world.OctoWorldData.get(s).state;
            double[] edge = new double[3];
            for (int f = 0; f < 3; f++) {
                double[] k = new double[2];
                for (int side = 0; side < 2; side++) for (var id : (side == 0 ? blue : red).get(f)) {
                    var d = byId(s, id);
                    if (d != null && !d.shattered) k[side] += d.men / (double) d.menRaised / (side == 0 ? blue : red).get(f).size();
                }
                edge[f] = k[0] - k[1];
                log(String.format("brigade: field %d: ours left %.2f, theirs %.2f", f, k[0], k[1]));
            }
            for (var g : w.generals) if (g.id.equals(gen[0]) || g.id.equals(gen[2]) || g.id.equals(gen[3])) for (String l : g.log) log("brigade: " + g.name + " says " + l);
            check.accept(edge[0] > edge[1] + 0.05, "the brigadier does better than everyone for himself: " + f2(edge[0]) + " against " + f2(edge[1]));
            check.accept(edge[0] > 0.1, "and wins his battle");
            check.accept(seen.contains("BOMBARD") && n[3] > 5, "the guns prepared the attack (" + n[3] + " s of fire); phases " + seen);
            check.accept(n[0] > 0 && n[1] == 0, "the horse charged " + n[0] + " times, " + n[1] + " at a formed square");
            check.accept(n[2] < 12 * 40, "orders given to twelve units in five minutes: " + n[2]);
            check.accept(seen.contains("red HOLD"), "the enemy's brigadier stood on the defensive");
            var back = dev.octocraft.world.WorldSnapshot.fromTag(w.toTag()).generals.stream().filter(g -> g.id.equals(gen[0])).findFirst().orElse(null);
            check.accept(back != null && back.brigade.equals("Light Brigade"), "the brigade is saved");
            var bn = w.nations.values().stream().filter(x -> x.name.equals("Brigadia")).findFirst().orElseThrow();
            dev.octocraft.war.Brigades.disband(s, w, bn, gen[0].toString());
            check.accept(dev.octocraft.war.Operations.commander(w, blue.get(0).getFirst()) == null, "broken up: its divisions are free");
            pass("brigade", ok[0], "formed, led arm by arm, better than a plain attack, saved, broken up");
        })));
        return st;
    }

    /** flags: every ready flag reads back as itself and is unlike the others; the designer, the founding screen, the maps and the staff over a town */
    private static List<Step> flagSteps() {
        List<Step> st = new ArrayList<>();
        boolean[] ok = {true};
        var check = checker("flags", ok);
        st.add(step(0, (mc, s) -> {
            var all = dev.octocraft.world.Flag.presets();
            java.util.Map<Integer, String> looks = new java.util.HashMap<>();
            int same = 0, bad = 0;
            for (var p : all) {
                var f = p.flag();
                if (!f.equals(dev.octocraft.world.Flag.parse(f.text())) || f.text().length() > dev.octocraft.world.Flag.TEXT_MAX) bad++;
                int h = 7;
                for (int x = 0; x < dev.octocraft.world.Flag.W; x++) for (int y = 0; y < dev.octocraft.world.Flag.H; y++) h = h * 31 + f.pixel(x, y);
                String o = looks.put(h, p.name());
                if (o != null) { same++; log("flags: " + p.name() + " looks like " + o); }
            }
            check.accept(all.size() >= 50 && bad == 0 && same == 0, all.size() + " ready flags, " + bad + " not read back, " + same + " alike");
            check.accept(dev.octocraft.world.Flag.parse("PLAIN|zz,1,2|NONE|0|MIDDLE|") == null && dev.octocraft.world.Flag.parse("x") == null, "nonsense is no flag");
            mc.setScreen(new FlagScreen(null, all.getFirst().flag(), f -> {}));
        }));
        st.add(step(15, (mc, s) -> shot(mc, "oc_flag_designer")));
        st.add(step(20, (mc, s) -> {
            var voc = dev.octocraft.world.Flag.presets().stream().filter(p -> p.name().startsWith("Dutch East")).findFirst().orElseThrow().flag();
            ((FlagScreen) mc.screen).take(voc);
        }));
        st.add(step(30, (mc, s) -> { shot(mc, "oc_flag_letters"); mc.setScreen(new NationCreateScreen(null)); }));
        st.add(step(40, (mc, s) -> {
            shot(mc, "oc_flag_found");
            mc.setScreen(null);
            s.execute(() -> {
                ServerPlayer p = player(s);
                var w = dev.octocraft.world.OctoWorldData.get(s).state;
                if (w.nationOf(p.getUUID()) == null) dev.octocraft.world.TerritoryService.createNation(p, "Flagland", 0x2266CC, "dutch");
                dev.octocraft.world.TerritoryService.setFlag(p, dev.octocraft.world.Flag.presets().get(2).flag().text());
                dev.octocraft.world.TerritoryService.setFlag(p, "rubbish");
                var n = w.nationOf(p.getUUID());
                check.accept(n.flag.equals(dev.octocraft.world.Flag.presets().get(2).flag().text()), "the leader changed the flag: " + n.flag);
                command(s, "gamemode creative");
                command(s, "time set noon");
                TownRecord t = testCity(s, new BlockPos(760000, 0, 0), "Flagstaff", false);
                giveTown(s, "Flagstaff", n.id);
                n.capital = t.id();
                dev.octocraft.network.OctoNetwork.syncAll(s);
                p.teleportTo(s.overworld(), t.centre().getX() - 16, t.centre().getY() + 8, t.centre().getZ() - 16, -45f, 0f);
            });
        }));
        st.add(step(140, (mc, s) -> { shot(mc, "oc_flag_town"); mc.setScreen(new dev.octocraft.client.worldmap.WorldMapScreen(null)); }));
        st.add(step(200, (mc, s) -> { shot(mc, "oc_flag_map"); mc.setScreen(new StrategicMapScreen()); }));
        st.add(step(260, (mc, s) -> { shot(mc, "oc_flag_strategic"); mc.setScreen(null); pass("flags", ok[0], "ready flags, the designer, a nation's flag kept, shown on the maps and over the town"); }));
        return st;
    }

    /**
     * longbattle: two brigades under AI generals are sent at each other and left alone for a quarter of an hour, over
     * hard ground: a deep river with two narrow bridges and a ford, a wood, a village, a wall with one gate. With the
     * soldiers drawn. Nobody may stand in deep water or a house, stall on the way, or stand about with the enemy near;
     * and the fight must come to something.
     */
    private static List<Step> longBattleSteps() {
        List<Step> st = new ArrayList<>();
        final int X = 1_420_000;
        boolean[] ok = {true};
        var check = checker("longbattle", ok);
        List<java.util.UUID> blue = new ArrayList<>(), red = new ArrayList<>();
        java.util.UUID[] gen = new java.util.UUID[2];
        java.util.Map<java.util.UUID, Integer> idle = new java.util.HashMap<>(), worst = new java.util.HashMap<>();
        java.util.Map<java.util.UUID, dev.octocraft.war.Order> last = new java.util.HashMap<>();
        int[] n = new int[6];                  // orders changed, soldiers seen, of them in deep water, in a wall, samples, crossings of the river
        long[] t0 = {0};
        var PLANKS = net.minecraft.world.level.block.Blocks.OAK_PLANKS.defaultBlockState();
        var DIRT = net.minecraft.world.level.block.Blocks.DIRT.defaultBlockState();
        var LOG = net.minecraft.world.level.block.Blocks.OAK_LOG.defaultBlockState();
        var BRICK = net.minecraft.world.level.block.Blocks.BRICKS.defaultBlockState();
        var WALL = net.minecraft.world.level.block.Blocks.STONE_BRICKS.defaultBlockState();
        var LEAVES = net.minecraft.world.level.block.Blocks.OAK_LEAVES.defaultBlockState().setValue(net.minecraft.world.level.block.LeavesBlock.PERSISTENT, true);
        st.add(step(0, (mc, s) -> s.execute(() -> {
            MIL.clear();
            milOn = false;
            command(s, "gamemode creative");
            command(s, "time set noon");
            player(s).getAbilities().flying = true;
            player(s).onUpdateAbilities();
            player(s).teleportTo(s.overworld(), X - 20, -20, 0, -90, 60);
            milLoad(s, X - 330, -230, X + 330, 230, true);
        })));
        st.add(step(20, (mc, s) -> s.execute(() -> {
            var l = s.overworld();
            milRiver(l, X, X + 11, -225, 225);
            milFill(l, X, -61, -70, X + 11, -61, -66, PLANKS);
            milFill(l, X, -61, 60, X + 11, -61, 64, PLANKS);
            milFill(l, X, -63, -8, X + 11, -62, 4, DIRT);
            milFill(l, X - 120, -57, 20, X - 60, -56, 100, LEAVES);
            for (int x = X - 118; x <= X - 62; x += 7) for (int z = 22; z <= 98; z += 7) milFill(l, x, -60, z, x, -58, z, LOG);
            for (int i = 0; i < 4; i++) for (int j = 0; j < 4; j++) milFill(l, X + 40 + 15 * i, -60, -110 + 15 * j, X + 49 + 15 * i, -55, -101 + 15 * j, BRICK);
            milFill(l, X + 120, -60, -60, X + 121, -56, 100, WALL);
            milFill(l, X + 120, -60, 14, X + 121, -56, 22, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());
            dev.octocraft.war.March.forget();
        })));
        st.add(step(50, (mc, s) -> s.execute(() -> {
            var w = dev.octocraft.world.OctoWorldData.get(s).state;
            var b = testNation(s, "Longland", "british", 0x2266AA);
            var r = testNation(s, "Langland", "german", 0xAA2222);
            b.treasury = r.treasury = 10000;
            w.setRelation(b.id, r.id, dev.octocraft.world.Relation.WAR);
            for (int side = 0; side < 2; side++) {
                var l = side == 0 ? blue : red;
                var q = side == 0 ? b : r;
                int x = side == 0 ? X - 260 : X + 260, out = side == 0 ? -25 : 25;
                String k = side == 0 ? "Long " : "Lang ";
                for (int i = 0; i < 5; i++) l.add(fieldDiv(s, q.id, k + "Foot " + (i + 1), x, -80 + i * 40, LI, LI, LI).id);
                l.add(fieldDiv(s, q.id, k + "Horse", x + out, 120, HCAV, HCAV, HCAV).id);
                l.add(fieldDiv(s, q.id, k + "Guns", x + out, -120, GUN, GUN).id);
                for (var id : l) {
                    var d = byId(s, id);
                    d.facing = side == 0 ? -90 : 90;
                    d.order = dev.octocraft.war.Order.hold();
                    var t = new MilTrack(id, d.name);
                    for (int i = 0; i < 4; i++) for (int j = 0; j < 4; j++) t.forbid.add(new double[] {X + 42.5 + 15 * i, -107.5 + 15 * j, X + 47.5 + 15 * i, -102.5 + 15 * j});
                    t.riverLo = X + 2; t.riverHi = X + 9;
                    MIL.put(id, t);
                }
                String err = dev.octocraft.war.Brigades.form(s, w, q, String.join(",", l.stream().map(Object::toString).toList()), "");
                var g = dev.octocraft.war.Operations.commander(w, l.getFirst());
                check.accept(err == null && g != null && g.army().size() == 7, "a brigade of seven: " + err);
                g.traits.clear();
                g.traits.add(dev.octocraft.war.General.Trait.INSPIRING);
                gen[side] = g.id;
                err = dev.octocraft.war.Operations.operation(s, w, q, g.id.toString(), "OFFENSIVE|" + (side == 0 ? X + 250 : X - 250) + "|0");
                check.accept(err == null, "sent forward: " + err);
            }
            t0[0] = s.overworld().getGameTime();
            milOn = true;
            command(s, "tick rate 100");
        })));
        for (int t = 70; t <= 3670; t += 10) {
            final int tt = t;
            st.add(step(t, (mc, s) -> s.execute(() -> {
                var w = dev.octocraft.world.OctoWorldData.get(s).state;
                var l = s.overworld();
                long now = l.getGameTime();
                for (int side = 0; side < 2; side++) for (var id : side == 0 ? blue : red) {
                    var d = byId(s, id);
                    if (d == null) continue;
                    if (Double.isNaN(d.x + d.z)) check.accept(false, d.name + " is nowhere");
                    var o = last.put(id, d.order);
                    if (o != null && o != d.order) n[0]++;
                    double near = Double.MAX_VALUE;
                    for (var e : side == 0 ? red : blue) { var f = byId(s, e); if (f != null && !f.shattered) near = Math.min(near, Math.hypot(f.x - d.x, f.z - d.z)); }
                    // standing about: no march, no fight, not resting or broken, with an enemy 60 to 300 blocks off
                    var g = dev.octocraft.war.Operations.commander(w, id);     // (one told to defend, or regrouping, may stand)
                    boolean stands = (g == null || g.plan != dev.octocraft.war.General.Plan.DEFEND) && d.status != dev.octocraft.war.Division.Status.MOVING && !d.routing && !d.shattered && d.orgShare() > 0.6 && near > 60 && near < 300
                            && d.order.type == dev.octocraft.war.Order.Type.HOLD;
                    int k = stands ? idle.merge(id, 1, Integer::sum) : 0;
                    if (!stands) idle.put(id, 0);
                    worst.merge(id, k, Math::max);
                }
                if (tt % 50 == 0) {
                    n[4]++;
                    for (var e : l.getEntitiesOfClass(dev.octocraft.war.SoldierEntity.class, new net.minecraft.world.phys.AABB(X - 330, -64, -230, X + 330, 0, 230))) {
                        n[1]++;
                        if (l.getFluidState(e.blockPosition()).isSource() && l.getFluidState(e.blockPosition().below()).isSource()) n[2]++;
                        if (l.getBlockState(BlockPos.containing(e.getX(), e.getY() + 1.2, e.getZ())).isSuffocating(l, e.blockPosition())) n[3]++;
                    }
                }
                if (tt % 300 == 70) {
                    StringBuilder b = new StringBuilder("longbattle: " + (now - t0[0]) / 20 + " s " + dev.octocraft.war.Brigades.phase(gen[0]) + "/" + dev.octocraft.war.Brigades.phase(gen[1]) + ":");
                    for (var side : List.of(blue, red)) {
                        b.append(" |");
                        for (var id : side) {
                            var d = byId(s, id);
                            if (d == null) { b.append(" gone"); continue; }
                            b.append(String.format(" %s %.0f,%.0f %s%s %d%%/%d", d.name.substring(5, 6) + d.name.charAt(d.name.length() - 1), d.x - X, d.z, d.order.type, d.routing ? "!" : "", Math.round(d.orgShare() * 100), d.men));
                        }
                    }
                    log(b.toString());
                }
                if (tt % 900 == 70) mc.execute(() -> shot(mc, "oc_longbattle_" + tt));
            })));
        }
        st.add(step(3690, (mc, s) -> s.execute(() -> {
            command(s, "tick rate 20");
            milOn = false;
            var w = dev.octocraft.world.OctoWorldData.get(s).state;
            for (var g : w.generals) if (g.id.equals(gen[0]) || g.id.equals(gen[1])) for (String l : g.log) log("longbattle: " + g.name + " says " + l);
            int deep = 0, inside = 0, crossed = 0;
            double[] left = new double[2];
            for (int side = 0; side < 2; side++) for (var id : side == 0 ? blue : red) {
                MilTrack t = MIL.get(id);
                deep += t.deep; inside += t.inside;
                if (!Double.isNaN(t.crossedZ)) crossed++;
                var d = byId(s, id);
                if (d != null && !d.shattered) left[side] += d.men / (double) d.menRaised / 7;
                log(String.format("longbattle: %s walked %.0f, longest stall %d s, longest idle %d s, deep %d, in a house %d, crossed at %.0f", t.lane, t.walked, t.maxStill, worst.getOrDefault(id, 0) * 5 / 2, t.deep, t.inside, t.crossedZ));
            }
            log(String.format("longbattle: %d s; left %.2f and %.2f; %d orders; soldiers seen %d, in deep water %d, in walls %d; field second max %.1f ms", (s.overworld().getGameTime() - t0[0]) / 20,
                    left[0], left[1], n[0], n[1], n[2], n[3], dev.octocraft.war.Field.MAX_MS));
            check.accept(deep == 0, "no unit in deep water: " + deep);
            check.accept(inside == 0, "none in a house: " + inside);
            check.accept(crossed >= 1, "the river was crossed by " + crossed + " units");
            check.accept(MIL.values().stream().allMatch(t -> t.maxStill <= 30), "nobody stalled on the march for half a minute");
            check.accept(worst.values().stream().allMatch(k -> k * 5 / 2 <= 120), "nobody fit stood idle near the enemy for two minutes");
            check.accept(left[0] + left[1] < 1.8, "the armies fought");
            check.accept(Math.abs(left[0] - left[1]) > 0.05 || left[0] + left[1] < 1, "and it came to something");
            check.accept(n[1] > 0 && n[2] * 100 <= n[1], "soldiers keep out of deep water: " + n[2] + " of " + n[1]);
            check.accept(n[3] * 100 <= n[1], "and out of walls: " + n[3]);
            milLoad(s, X - 330, -230, X + 330, 230, false);
            MIL.clear();
            command(s, "gamemode creative");
            pass("longbattle", ok[0], "two AI brigades fight it out over a river, a wood, a village and a wall");
        })));
        st.add(step(3700, (mc, s) -> {}));
        return st;
    }

    /** market: goods sold between two nations and carried over by wagon, duties, the counter, bonds, overtime, festivals */
    private static List<Step> marketSteps() {
        List<Step> st = new ArrayList<>();
        final int X = 1_990_000;
        final String IRON = "minecraft:iron_ingot";
        boolean[] ok = {true};
        double[] had = new double[4];
        var check = checker("market", ok);
        st.add(step(0, (mc, s) -> s.execute(() -> {
            var w = dev.octocraft.world.OctoWorldData.get(s).state;
            ServerPlayer p = player(s);
            if (w.nationOf(p.getUUID()) == null) dev.octocraft.world.TerritoryService.createNation(p, "Marketland", 0x2266CC, "british");
            var n = w.nationOf(p.getUUID());
            var b = testNation(s, "Buyerland", "british", 0xAA7722);
            TownRecord a = testCity(s, new BlockPos(X, 0, 0), "Sellham", false, "supply_depot"), c = testCity(s, new BlockPos(X + 260, 0, 0), "Buyham", false, "supply_depot");
            giveTown(s, "Sellham", n.id);
            giveTown(s, "Buyham", b.id);
            n.capital = a.id();
            b.capital = c.id();
            n.treasury = 1000; b.treasury = 1000; n.debt = 0; n.duties = 0; b.duties = 0;
            w.orders.clear(); w.sales.clear(); w.prices.clear();
            TownState sa = TownData.get(s).state(a.id()), sc = TownData.get(s).state(c.id());
            sa.stockpile.clear(); sc.stockpile.clear();
            sa.stockpile.put(IRON, 600);
            sa.autoSupply = sc.autoSupply = TownState.AUTO_OFF;
            StringBuilder sb = new StringBuilder("market: what things cost to make:");
            for (String k : List.of("minecraft:oak_log", "minecraft:cobblestone", "minecraft:bread", "minecraft:brick", "minecraft:glass", IRON, "octocraft:steel_ingot", "octocraft:cigars", "octocraft:rifle", "octocraft:frigate"))
                sb.append(' ').append(k.replaceAll(".*:", "")).append(dev.octocraft.world.Market.traded(k) ? "=" + dev.octocraft.world.Market.money(dev.octocraft.world.Market.cost(k)) : "=?");
            log(sb + " (" + dev.octocraft.world.Market.goods().size() + " goods)");
            check.accept(dev.octocraft.world.Market.traded(IRON) && dev.octocraft.world.Market.cost(IRON) > dev.octocraft.world.Market.cost("minecraft:raw_iron"), "iron is worth more than its ore");
            check.accept(dev.octocraft.world.Market.act(s, w, b, dev.octocraft.world.Market.Op.BUY_ORDER, c.id().toString(), IRON, 2000, 3) != null, "no order beyond the treasury");
            check.accept(dev.octocraft.world.Market.act(s, w, b, dev.octocraft.world.Market.Op.BUY_ORDER, c.id().toString(), IRON, 200, 3) == null && Math.abs(b.treasury - 400) < 2, "an order sets its money aside");
            check.accept(dev.octocraft.world.Market.act(s, w, n, dev.octocraft.world.Market.Op.SELL_ORDER, a.id().toString(), IRON, 300, 2) == null, "an offer to sell");
            BlockPos da = dev.octocraft.logistics.LogisticsService.terminal(sa, Octocraft.id("supply_depot")), dc = dev.octocraft.logistics.LogisticsService.terminal(sc, Octocraft.id("supply_depot"));
            testRoad(s, "Sellham", "gravel_road", da.getX(), da.getZ() + 14, dc.getX(), dc.getZ() + 14, 3);
            dev.octocraft.logistics.LogisticsService.invalidate();
            command(s, "tp @a " + (X + 30) + " -50 0");
        })));
        st.add(step(140, (mc, s) -> s.execute(() -> {
            var w = dev.octocraft.world.OctoWorldData.get(s).state;
            var n = w.nationOf(player(s).getUUID());
            check.accept(w.sales.isEmpty() && w.orders.stream().anyMatch(o -> o.buy && o.status.contains("trade")), "nothing moves without a trade agreement: " + w.orders.getFirst().status);
            var b = w.nations.values().stream().filter(q -> q.name.equals("Buyerland")).findFirst().orElseThrow();
            w.agreements.add(new dev.octocraft.world.diplo.Agreement(java.util.UUID.randomUUID(), dev.octocraft.world.diplo.AgreementType.TRADE_AGREEMENT, n.id, b.id, 0, Long.MAX_VALUE, null));
            dev.octocraft.network.OctoNetwork.syncAll(s);
        })));
        st.add(step(270, (mc, s) -> {
            mc.setScreen(new MarketScreen(null));
            s.execute(() -> {
                var w = dev.octocraft.world.OctoWorldData.get(s).state;
                var n = w.nationOf(player(s).getUUID());
                log("market: orders " + w.orders.stream().map(o -> (o.buy ? "buy " : "sell ") + o.left + " " + o.status).toList());
                check.accept(w.sales.size() == 1 && w.sales.getFirst().amount() == 200 && w.freight.stream().anyMatch(f -> f.id.equals(w.sales.getFirst().freight())), "a convoy of the seller's carries 200 over");
                for (var f : w.freight) if (!w.sales.isEmpty() && f.id.equals(w.sales.getFirst().freight())) log("market: the convoy arrives in " + (f.arrives - s.overworld().getGameTime()) / 20 + " s, carrier " + f.carrier);
                check.accept(w.orders.stream().filter(o -> o.nation.equals(n.id)).mapToInt(o -> o.left).sum() == 100 && w.orders.stream().noneMatch(o -> o.buy && o.item.equals(IRON)), "the order is filled, 100 still on offer");
                check.accept(dev.octocraft.world.Market.price(w, IRON) > dev.octocraft.world.Market.cost(IRON) * 1.25, "and the price has risen");
                var back = dev.octocraft.world.WorldSnapshot.fromTag(w.toTag());
                check.accept(back.sales.size() == w.sales.size() && back.orders.size() == w.orders.size() && !back.prices.isEmpty(), "saved");
            });
        }));
        st.add(step(285, (mc, s) -> { shot(mc, "oc_market"); s.execute(() -> command(s, "tick sprint 16000")); }));
        st.add(step(2000, (mc, s) -> s.execute(() -> {
            var w = dev.octocraft.world.OctoWorldData.get(s).state;
            ServerPlayer p = player(s);
            var n = w.nationOf(p.getUUID());
            var b = w.nations.values().stream().filter(q -> q.name.equals("Buyerland")).findFirst().orElseThrow();
            TownRecord a = townNamed(s, "Sellham"), c = townNamed(s, "Buyham");
            TownState sa = TownData.get(s).state(a.id());
            check.accept(w.sales.isEmpty() && TownData.get(s).state(c.id()).stockpile.getOrDefault(IRON, 0) == 200, "the iron has arrived: " + TownData.get(s).state(c.id()).stockpile.getOrDefault(IRON, 0));
            check.accept(n.treasury > 1395 && b.treasury > 590, String.format("and is paid for: seller %.0f, buyer %.0f", n.treasury, b.treasury));
            check.accept(n.duties > 0 && Math.abs(n.duties - b.duties) < 1e-6, String.format("both took duty: %.1f", n.duties));
            // the counter, with coins in hand
            p.getInventory().clearContent();
            p.getInventory().add(new ItemStack(dev.octocraft.registry.ModItems.COIN.get(), 64));
            int stock = sa.stockpile.getOrDefault(IRON, 0);
            dev.octocraft.world.Market.handle(p, dev.octocraft.world.Market.Op.COUNTER_BUY.ordinal(), "", IRON, 20, 0);
            int coins = p.getInventory().countItem(dev.octocraft.registry.ModItems.COIN.get());
            check.accept(p.getInventory().countItem(Items.IRON_INGOT) == 20 && coins < 64 && sa.stockpile.getOrDefault(IRON, 0) == stock - 20, "20 iron over the counter for " + (64 - coins) + " coins");
            dev.octocraft.world.Market.handle(p, dev.octocraft.world.Market.Op.COUNTER_SELL.ordinal(), "", IRON, 20, 0);
            int after = p.getInventory().countItem(dev.octocraft.registry.ModItems.COIN.get());
            check.accept(p.getInventory().countItem(Items.IRON_INGOT) == 0 && after > coins && after < 64, "sold back for less: " + (after - coins));
            // bonds
            sa.population = 100;
            sa.stockpile.put("minecraft:bread", 400);
            sa.hunger = 0;
            dev.octocraft.world.TerritoryService.refreshPopulation(s, w);
            n.income = dev.octocraft.world.law.Treasury.incomePerDay(w, n);
            int can = dev.octocraft.world.Market.credit(n);
            double t = n.treasury;
            check.accept(dev.octocraft.world.Market.act(s, w, n, dev.octocraft.world.Market.Op.BOND, "", "", can + 1, 0) != null, "the people lend no more than " + can);
            check.accept(can >= 10 && dev.octocraft.world.Market.act(s, w, n, dev.octocraft.world.Market.Op.BOND, "", "", can, 0) == null && n.treasury >= t + can - 1 && n.debt > can, "bonds sold: " + can + ", owed " + Math.round(n.debt));
            for (int i = 0; i < 11; i++) dev.octocraft.world.Market.repay(n, 1);
            check.accept(n.debt == 0, "and paid off in ten days");
            // festival and overtime
            TownState sc = TownData.get(s).state(c.id());
            sc.stockpile.put("minecraft:bread", 200);
            sc.hunger = 0;
            TownService.recompute(sc);
            int joy = sc.stats.happiness;
            check.accept(dev.octocraft.world.Market.act(s, w, b, dev.octocraft.world.Market.Op.FESTIVAL, c.id().toString(), "", 0, 0) == null && sc.stats.happiness > joy, "a festival: happiness " + joy + " to " + sc.stats.happiness);
            check.accept(dev.octocraft.world.Market.act(s, w, b, dev.octocraft.world.Market.Op.FESTIVAL, c.id().toString(), "", 0, 0) != null, "but not two in a row");
            check.accept(dev.octocraft.world.Market.act(s, w, b, dev.octocraft.world.Market.Op.OVERTIME, c.id().toString(), "", 0, 0) == null && sc.overtime > s.overworld().getGameTime(), "and overtime");
            p.getInventory().clearContent();
            dev.octocraft.network.OctoNetwork.syncAll(s);
            mc.execute(() -> mc.setScreen(new MarketScreen(null, MarketScreen.Tab.PURSE)));
        })));
        st.add(step(2020, (mc, s) -> { shot(mc, "oc_market_purse"); mc.setScreen(new MarketScreen(null, MarketScreen.Tab.COUNTER)); }));
        st.add(step(2035, (mc, s) -> { shot(mc, "oc_market_counter"); mc.setScreen(new StrategicMapScreen()); }));
        st.add(step(2055, (mc, s) -> { shot(mc, "oc_market_map"); mc.setScreen(null); pass("market", ok[0], "the exchange, its convoys and duties, the counter, bonds, festivals and overtime"); }));
        return st;
    }

    /** council: several players in one nation (two of them made up): joining, offices, an election, a nation brought in, civil war and reunion */
    private static List<Step> councilSteps() {
        List<Step> st = new ArrayList<>();
        final int X = 1_960_000;
        boolean[] ok = {true};
        var check = checker("council", ok);
        java.util.UUID anna = java.util.UUID.nameUUIDFromBytes("Anna".getBytes()), ben = java.util.UUID.nameUUIDFromBytes("Ben".getBytes());
        st.add(step(0, (mc, s) -> s.execute(() -> {
            var w = dev.octocraft.world.OctoWorldData.get(s).state;
            ServerPlayer p = player(s);
            var me = p.getUUID();
            if (w.nationOf(me) == null) dev.octocraft.world.TerritoryService.createNation(p, "Councilland", 0x2266CC, "british");
            var n = w.nationOf(me);
            java.util.UUID[] t = new java.util.UUID[3];
            for (int i = 0; i < 3; i++) {
                TownRecord c = testCity(s, new BlockPos(X + i * 500, 0, 0), "Council " + (i + 1), false);
                giveTown(s, "Council " + (i + 1), n.id);
                t[i] = c.id();
            }
            n.capital = t[0];
            n.treasury = 900;
            var A = dev.octocraft.world.Council.Op.ASK;
            java.util.function.Function<Object[], String> act = a -> dev.octocraft.world.Council.act(s, w, (java.util.UUID) a[0], (String) a[1], (dev.octocraft.world.Council.Op) a[2], a[3].toString(), a[4].toString());
            check.accept(act.apply(new Object[] {anna, "Anna", A, n.id, ""}) == null && n.council.asking.contains(anna), "Anna asks to join");
            check.accept(act.apply(new Object[] {me, "Leader", dev.octocraft.world.Council.Op.ADMIT, anna, ""}) == null && n.members.contains(anna), "and is admitted");
            check.accept(act.apply(new Object[] {ben, "Ben", dev.octocraft.world.Council.Op.JOIN, n.id, ""}) != null, "Ben can't join uninvited");
            check.accept(!n.may(anna, dev.octocraft.world.Council.Power.ARMY), "a citizen doesn't command the army");
            act.apply(new Object[] {me, "Leader", dev.octocraft.world.Council.Op.OFFICE, anna, "GENERAL"});
            check.accept(n.may(anna, dev.octocraft.world.Council.Power.ARMY) && !n.may(anna, dev.octocraft.world.Council.Power.DIPLOMACY), "the minister of war does, and makes no treaties");
            // Ben brings his own nation in
            var b = testNation(s, "Benland", "german", 0x44AA44);
            b.members.clear(); b.members.add(ben); b.leader = ben; b.treasury = 100;
            testCity(s, new BlockPos(X + 1800, 0, 0), "Benburg", false);
            giveTown(s, "Benburg", b.id);
            b.capital = townNamed(s, "Benburg").id();
            var bd = fieldDiv(s, b.id, "Ben's Own", X + 1800, 0, LI);
            act.apply(new Object[] {me, "Leader", dev.octocraft.world.Council.Op.INVITE, ben, ""});
            check.accept(act.apply(new Object[] {ben, "Ben", dev.octocraft.world.Council.Op.BRING, n.id, ""}) == null && n.members.contains(ben) && !w.nations.containsKey(b.id)
                    && n.id.equals(townNamed(s, "Benburg").nation()) && n.id.equals(byId(s, bd.id).nation) && n.treasury >= 1000, "Ben brings his nation in: its town, troops and treasury");
            var back = dev.octocraft.world.WorldSnapshot.fromTag(w.toTag()).nations.get(n.id);
            check.accept(back.members.size() == 3 && back.council.offices.get(anna) == dev.octocraft.world.Council.Office.GENERAL && back.council.name(ben).equals("Ben"), "saved");
            dev.octocraft.network.OctoNetwork.syncAll(s);
            mc.execute(() -> mc.setScreen(new CouncilScreen(null)));
        })));
        st.add(step(25, (mc, s) -> {
            shot(mc, "oc_council");
            s.execute(() -> {
                var w = dev.octocraft.world.OctoWorldData.get(s).state;
                var me = player(s).getUUID();
                var n = w.nationOf(me);
                java.util.function.Function<Object[], String> act = a -> dev.octocraft.world.Council.act(s, w, (java.util.UUID) a[0], (String) a[1], (dev.octocraft.world.Council.Op) a[2], a[3].toString(), a[4].toString());
                act.apply(new Object[] {anna, "Anna", dev.octocraft.world.Council.Op.PETITION, "", ""});
                check.accept(!n.council.voting(), "one signature of three opens no polls");
                act.apply(new Object[] {ben, "Ben", dev.octocraft.world.Council.Op.PETITION, "", ""});
                check.accept(n.council.voting() && n.council.candidates.contains(me), "two do, and the leader stands");
                act.apply(new Object[] {anna, "Anna", dev.octocraft.world.Council.Op.STAND, "", ""});
                act.apply(new Object[] {anna, "Anna", dev.octocraft.world.Council.Op.VOTE, anna, ""});
                act.apply(new Object[] {ben, "Ben", dev.octocraft.world.Council.Op.VOTE, anna, ""});
                dev.octocraft.network.OctoNetwork.syncAll(s);
            });
        }));
        st.add(step(50, (mc, s) -> {
            shot(mc, "oc_council_vote");
            s.execute(() -> {
                var w = dev.octocraft.world.OctoWorldData.get(s).state;
                var me = player(s).getUUID();
                var n = w.nationOf(me);
                java.util.function.Function<Object[], String> act = a -> dev.octocraft.world.Council.act(s, w, (java.util.UUID) a[0], (String) a[1], (dev.octocraft.world.Council.Op) a[2], a[3].toString(), a[4].toString());
                act.apply(new Object[] {me, "Leader", dev.octocraft.world.Council.Op.VOTE, me, ""});
                check.accept(n.isLeader(anna) && !n.council.voting() && n.may(me, dev.octocraft.world.Council.Power.LAWS), "Anna is elected, two votes to one; the old leader is her deputy");
                // civil war
                check.accept(act.apply(new Object[] {me, "Leader", dev.octocraft.world.Council.Op.REBEL, "", "Free Council"}) != null, "no rising so soon after the vote");
                n.council.quiet = 0;
                int towns = dev.octocraft.world.SettlementService.townsOfNation(s, n.id).size();
                String err = act.apply(new Object[] {me, "Leader", dev.octocraft.world.Council.Op.REBEL, "", "Free Council"});
                var r = w.nationOf(me);
                int theirs = r == null ? 0 : dev.octocraft.world.SettlementService.townsOfNation(s, r.id).size();
                check.accept(err == null && r != null && r != n && w.relation(r.id, n.id) == dev.octocraft.world.Relation.WAR && theirs >= 1 && theirs < towns && !n.capital.equals(r.capital),
                        "a rising splits the nation: " + theirs + " of " + towns + " towns" + (err == null ? "" : ": " + err));
                if (r == null || r == n) return;
                check.accept(act.apply(new Object[] {ben, "Ben", dev.octocraft.world.Council.Op.LEAVE, "", ""}) == null && act.apply(new Object[] {ben, "Ben", dev.octocraft.world.Council.Op.JOIN, r.id, ""}) == null
                        && r.members.contains(ben), "Ben chooses the rebels' side");
                check.accept(act.apply(new Object[] {anna, "Anna", dev.octocraft.world.Council.Op.REUNITE, "", ""}) != null, "no reunion while the rebels hold a town");
                long now = s.overworld().getGameTime();
                for (TownRecord t : dev.octocraft.world.SettlementService.townsOfNation(s, r.id)) dev.octocraft.world.Occupation.take(s, w, t, r, n, TownData.get(s).state(t.id()), now);
                err = act.apply(new Object[] {anna, "Anna", dev.octocraft.world.Council.Op.REUNITE, "", ""});
                check.accept(err == null && !w.nations.containsKey(r.id) && n.members.size() == 3 && dev.octocraft.world.SettlementService.townsOfNation(s, n.id).size() == towns && w.occupations.isEmpty(),
                        "the war won, one nation again" + (err == null ? "" : ": " + err));
                // a nation of one player again for the scenarios after this
                n.members.clear(); n.members.add(me); n.leader = me;
                n.council.offices.clear(); n.council.quiet = 0;
                dev.octocraft.network.OctoNetwork.syncAll(s);
            });
        }));
        st.add(step(75, (mc, s) -> { shot(mc, "oc_council_alone"); mc.setScreen(new StrategicMapScreen()); }));
        st.add(step(110, (mc, s) -> { shot(mc, "oc_council_map"); mc.setScreen(null); pass("council", ok[0], "joining, offices, a nation brought in, an election, civil war and reunion"); }));
        return st;
    }

    /** occupation: a town taken by troops, out of its nation's hands; each policy and its cost; plunder marched home, refugees, a rising, liberation, terms dictated */
    private static List<Step> occupationSteps() {
        List<Step> st = new ArrayList<>();
        final int X = 1_930_000;
        boolean[] ok = {true};
        java.util.UUID[] ids = new java.util.UUID[6];            // mine, enemy, their town, their capital, division, mine town
        var check = checker("occupation", ok);
        final int take = dev.octocraft.world.Occupation.TAKE_SECONDS;
        st.add(step(0, (mc, s) -> s.execute(() -> {
            dev.octocraft.world.Occupation.TAKE_SECONDS = 4;
            dev.octocraft.world.Occupation.FREE_SECONDS = 4;
            var w = dev.octocraft.world.OctoWorldData.get(s).state;
            ServerPlayer p = player(s);
            if (w.nationOf(p.getUUID()) == null) dev.octocraft.world.TerritoryService.createNation(p, "Occupierland", 0x2266CC, "british");
            var n = w.nationOf(p.getUUID());
            var e = testNation(s, "Heldland", "german", 0xCC3322);
            ids[0] = n.id; ids[1] = e.id;
            TownRecord own = testCity(s, new BlockPos(X, 0, 0), "Homeburg", false);
            giveTown(s, "Homeburg", n.id);
            n.capital = own.id();
            ids[5] = own.id();
            TownRecord a = testCity(s, new BlockPos(X + 600, 0, 0), "Heldburg", false, "workers_housing", "workers_housing", "timber_cottages");
            giveTown(s, "Heldburg", e.id);
            TownRecord b = testCity(s, new BlockPos(X + 1200, 0, 0), "Heldstadt", false);
            giveTown(s, "Heldstadt", e.id);
            e.capital = b.id();
            ids[2] = a.id(); ids[3] = b.id();
            TownState ts = TownData.get(s).state(a.id());
            ts.population = 60;
            ts.stockpile.put("minecraft:oak_log", 400);
            ts.stockpile.put("minecraft:iron_ingot", 100);
            e.treasury = 1000;
            n.politicalPower = 500;
            dev.octocraft.world.TerritoryService.refreshPopulation(s, w);
            log("occupation: before: share " + dev.octocraft.world.Occupation.share(w, e) + " income " + dev.octocraft.world.law.Treasury.incomePerDay(w, e));
            var d = homeDiv(s, n.id, own.id(), "Occupiers", a.centre().getX() + 20, a.centre().getZ(), LI, LI, LI);
            ids[4] = d.id;
            player(s).teleportTo(s.overworld(), a.centre().getX() - 30, a.centre().getY() + 18, a.centre().getZ() - 30, -45f, 30f);
            dev.octocraft.network.OctoNetwork.syncAll(s);
        })));
        st.add(step(140, (mc, s) -> s.execute(() -> {
            var w = dev.octocraft.world.OctoWorldData.get(s).state;
            check.accept(w.occupations.isEmpty(), "no occupation without a war");
            w.setRelation(ids[0], ids[1], dev.octocraft.world.Relation.WAR);
        })));
        st.add(step(300, (mc, s) -> s.execute(() -> {
            var w = dev.octocraft.world.OctoWorldData.get(s).state;
            var n = w.nations.get(ids[0]);
            var e = w.nations.get(ids[1]);
            var o = w.occupations.get(ids[2]);
            check.accept(o != null && o.by.equals(n.id) && o.policy == dev.octocraft.world.Occupation.Policy.PEACEFUL, "Heldburg is occupied");
            if (o == null) return;
            double share = dev.octocraft.world.Occupation.share(w, e);
            check.accept(share > 0.3 && dev.octocraft.world.law.LawService.ppPerDay(w, e) < 10 && dev.octocraft.world.law.LawService.stability(w, e) < 0.6,
                    String.format("its nation loses control: %.0f%% occupied, power %.1f a day, stability %.2f, taxed heads %.0f of %d", share * 100,
                            dev.octocraft.world.law.LawService.ppPerDay(w, e), dev.octocraft.world.law.LawService.stability(w, e), dev.octocraft.world.Occupation.taxed(w, e), e.population));
            check.accept("Heldburg is under enemy occupation.".equals(dev.octocraft.war.ArmyService.train(s, w, e,
                    w.templates.stream().filter(t -> t.nation.equals(e.id)).findFirst().orElseThrow().id.toString(), ids[2].toString())), "no recruits from it");
            var back = dev.octocraft.world.WorldSnapshot.fromTag(w.toTag());
            check.accept(back.occupations.containsKey(ids[2]) && back.occupations.get(ids[2]).by.equals(n.id), "saved");
            // requisition: the garrison loads up
            check.accept(dev.octocraft.world.Occupation.policy(s, w, n, ids[2], dev.octocraft.world.Occupation.Policy.REQUISITION) == null, "requisition ordered");
            mc.execute(() -> mc.setScreen(new OccupationScreen(null)));
        })));
        st.add(step(320, (mc, s) -> shot(mc, "oc_occupation")));
        st.add(step(330, (mc, s) -> {
            mc.setScreen(null);
            s.execute(() -> command(s, "tick rate 100"));
        }));
        st.add(step(700, (mc, s) -> s.execute(() -> {
            command(s, "tick rate 20");
            var w = dev.octocraft.world.OctoWorldData.get(s).state;
            var n = w.nations.get(ids[0]);
            var e = w.nations.get(ids[1]);
            var o = w.occupations.get(ids[2]);
            var d = byId(s, ids[4]);
            TownState ts = TownData.get(s).state(ids[2]);
            check.accept(o != null && d != null && !d.loot.isEmpty() && o.goods > 0, "goods requisitioned and carried: " + (d == null ? "-" : d.loot));
            if (o == null || d == null) return;
            double pp = n.politicalPower, money = n.treasury, org = d.org;
            int people = ts.population;
            check.accept(dev.octocraft.world.Occupation.policy(s, w, n, ids[2], dev.octocraft.world.Occupation.Policy.PILLAGE) == null, "pillage ordered");
            check.accept(n.politicalPower < pp && n.treasury > money && d.org < org && ts.population < people && o.fled > 0 && w.convoys.stream().anyMatch(v -> v.bonded()
                    && v.transfer().kind() == dev.octocraft.world.SettlerConvoy.Transfer.Kind.REFUGEES && v.nation().equals(e.id)),
                    "it has its price: power " + (int) pp + " to " + (int) n.politicalPower + ", money +" + (int) (n.treasury - money) + ", order " + (int) org + " to " + (int) d.org + ", " + o.fled + " refugees on their way");
            check.accept(dev.octocraft.world.Occupation.policy(s, w, n, ids[2], dev.octocraft.world.Occupation.Policy.PILLAGE) != null, "not twice in a day");
            // the column marches home with the goods
            int load = dev.octocraft.world.Occupation.loaded(d);
            TownState home = TownData.get(s).state(ids[5]);
            home.stockpile.clear();                                   // (the test stores are over full)
            TownService.recompute(home);
            int had = home.total();
            TownRecord own = OctoWorld.get(s).town(ids[5]).orElseThrow();
            double x = d.x, z = d.z;
            d.x = own.centre().getX(); d.z = own.centre().getZ();
            s.execute(() -> log("occupation: carrying " + load + ", stores at home " + had));
            then(s, 45, () -> {
                check.accept(d.loot.isEmpty() && home.total() >= had + load * 0.8, "the plunder reaches the stores at home: " + had + " to " + home.total());
                d.x = x; d.z = z;
            });
        })));
        st.add(step(820, (mc, s) -> s.execute(() -> {
            shotLater(mc, "oc_occupation_pillaged");
            var w = dev.octocraft.world.OctoWorldData.get(s).state;
            var n = w.nations.get(ids[0]);
            var e = w.nations.get(ids[1]);
            var o = w.occupations.get(ids[2]);
            var d = byId(s, ids[4]);
            check.accept(o != null && d != null, "still held");
            if (o == null || d == null) return;
            // a thin garrison is driven out
            TownState ts = TownData.get(s).state(ids[2]);
            ts.population = 400;
            d.men = 20;
            o.resistance = 80; o.garrison = 20; o.needed = 160;
            dev.octocraft.world.Occupation.riseNow(s, w, ids[2]);
            check.accept(!w.occupations.containsKey(ids[2]), "the people rise and drive a thin garrison out");
            // taken again; massacre: the price
            d.men = 60;
            d.order = new dev.octocraft.war.Order(dev.octocraft.war.Order.Type.HOLD);
            ts.population = 60;
            dev.octocraft.world.TerritoryService.refreshPopulation(s, w);
            TownRecord a = OctoWorld.get(s).town(ids[2]).orElseThrow();
            d.x = a.centre().getX(); d.z = a.centre().getZ() + 10;
            long now = s.overworld().getGameTime();
            dev.octocraft.world.Occupation.take(s, w, a, e, n, ts, now);
            n.politicalPower = 100;
            double calm = dev.octocraft.world.law.LawService.stability(w, n);
            String err = dev.octocraft.world.Occupation.policy(s, w, n, ids[2], dev.octocraft.world.Occupation.Policy.MASSACRE);
            check.accept(err == null && dev.octocraft.world.Occupation.outcast(n) && n.politicalPower <= 40 && ts.population < 10, "a massacre leaves " + ts.population + " of 60 and makes an outcast" + (err == null ? "" : ": " + err));
            check.accept(dev.octocraft.world.law.LawService.stability(w, n) < calm - 0.1, String.format("and shakes the nation that ordered it: stability %.2f to %.2f", calm, dev.octocraft.world.law.LawService.stability(w, n)));
            // held whole: terms dictated
            check.accept(dev.octocraft.world.Occupation.dictate(s, w, n, e, "TOWNS") != null, "no terms while a town is free");
            dev.octocraft.world.Occupation.take(s, w, OctoWorld.get(s).town(ids[3]).orElseThrow(), e, n, TownData.get(s).state(ids[3]), now);
            check.accept(e.heldWhole > 0 && dev.octocraft.world.Occupation.dictate(s, w, n, e, "TOWNS") != null, "nor in the first day");
            e.heldWhole = now - dev.octocraft.world.Occupation.DICTATE_AFTER - 1;
            err = dev.octocraft.world.Occupation.dictate(s, w, n, e, "TOWNS");
            check.accept(err == null && n.id.equals(OctoWorld.get(s).town(ids[2]).orElseThrow().nation()) && e.id.equals(OctoWorld.get(s).town(ids[3]).orElseThrow().nation())
                    && w.occupations.isEmpty() && w.relation(n.id, e.id) != dev.octocraft.world.Relation.WAR, "half its towns taken, its capital left to it" + (err == null ? "" : ": " + err));
            // freed by its own troops
            giveTown(s, "Heldburg", e.id);
            w.setRelation(n.id, e.id, dev.octocraft.world.Relation.WAR);
            dev.octocraft.world.Occupation.take(s, w, OctoWorld.get(s).town(ids[2]).orElseThrow(), e, n, ts, now);
            d.placed = false;
            w.divisions.remove(d);
            fieldDiv(s, e.id, "Liberators", a.centre().getX(), a.centre().getZ() + 10, LI, LI);
        })));
        st.add(step(960, (mc, s) -> s.execute(() -> {
            var w = dev.octocraft.world.OctoWorldData.get(s).state;
            check.accept(!w.occupations.containsKey(ids[2]), "freed by its own troops");
            w.setRelation(ids[0], ids[1], dev.octocraft.world.Relation.NEUTRAL);
            w.nations.get(ids[0]).outcastLeft = 0;
            dev.octocraft.world.Occupation.TAKE_SECONDS = take;
            dev.octocraft.world.Occupation.FREE_SECONDS = 45;
            pass("occupation", ok[0], "a town taken, requisitioned, pillaged, risen, emptied, freed; terms dictated; each with its price");
        })));
        st.add(step(970, (mc, s) -> {}));
        return st;
    }

    /** runs something a few server ticks from now */
    private static void then(MinecraftServer s, int ticks, Runnable r) {
        long at = s.overworld().getGameTime() + ticks;
        Runnable[] again = new Runnable[1];
        again[0] = () -> { if (s.overworld().getGameTime() >= at) r.run(); else s.tell(new net.minecraft.server.TickTask(s.getTickCount() + 1, again[0])); };
        s.tell(new net.minecraft.server.TickTask(s.getTickCount() + 1, again[0]));
    }

    private static void shotLater(Minecraft mc, String name) { mc.execute(() -> shot(mc, name)); }

    private static String stateLine(MinecraftServer s, java.util.UUID id) {
        var w = dev.octocraft.world.OctoWorldData.get(s).state;
        var n = w.nations.get(id);
        if (n == null) return "gone";
        StringBuilder b = new StringBuilder(String.format("treasury %.0f, loyalty %.1f, now: %s |", n.treasury, n.charter.loyalty, n.charter.doing));
        for (TownRecord t : OctoWorld.get(s).towns()) {
            if (!id.equals(t.nation())) continue;
            TownState st = TownData.get(s).state(t.id());
            java.util.Map<String, Integer> made = new java.util.TreeMap<>();
            int sites = 0;
            for (PlacedBuilding x : st.buildings) if (x.complete) made.merge(x.type.getPath(), 1, Integer::sum); else sites++;
            b.append(String.format(" %s %s pop %d/%d food %d (-%d a min) happy %d jobless %d sites %d %s", t.name(), t.tier(), st.population, st.stats.housing, (int) st.stats.food,
                    st.stats.foodPerMinute, st.stats.happiness, (int) st.stats.jobless, sites, made));
        }
        b.append(" | army");
        for (var d : w.divisions) if (d.nation.equals(id)) b.append(" [").append(d.name).append(' ').append(d.men).append(d.training() ? " training" : "").append(']');
        return b.toString();
    }

    /** states: an AI-led state is founded by the designer's own message, then runs unattended for hours of game time: it builds, feeds, grows,
     *  arms itself, answers offers, defends itself; its charter, loyalty, gifts, independence and return */
    private static List<Step> stateSteps() {
        List<Step> st = new ArrayList<>();
        final int X = 1_900_000;
        boolean[] ok = {true};
        java.util.UUID[] ids = new java.util.UUID[4];            // mine, the company, its town, an enemy
        int[] then = new int[4];
        var check = checker("states", ok);
        st.add(step(0, (mc, s) -> s.execute(() -> {
            var w = dev.octocraft.world.OctoWorldData.get(s).state;
            ServerPlayer p = player(s);
            if (w.nationOf(p.getUUID()) == null) dev.octocraft.world.TerritoryService.createNation(p, "Founderland", 0x2266CC, "dutch");
            var n = w.nationOf(p.getUUID());
            ids[0] = n.id;
            TownRecord cap = testCity(s, new BlockPos(X, 0, 0), "Founder City", false);
            giveTown(s, "Founder City", n.id);
            n.capital = cap.id();
            foundTestTown(s, new BlockPos(X + 600, 0, 0), "dutch", "Batavia");
            giveTown(s, "Batavia", n.id);
            TownRecord t = townNamed(s, "Batavia");
            ids[2] = t.id();
            TownState ts = TownData.get(s).state(t.id());
            for (PlacedBuilding b : ts.buildings) if (!b.complete) TownService.finishSite(s.overworld(), b, BuildingTypes.get(b.type).get());
            ts.stockpile.clear();                                 // what a young settlement would have
            ts.stockpile.put("minecraft:oak_log", 700);
            ts.stockpile.put("minecraft:cobblestone", 350);
            ts.stockpile.put("minecraft:bread", 60);
            TownService.recompute(ts);
            n.treasury = 2000;
            n.politicalPower = 200;
            dev.octocraft.network.OctoNetwork.syncAll(s);
        })));
        st.add(step(40, (mc, s) -> mc.setScreen(new StateScreen(null, null))));
        st.add(step(50, (mc, s) -> {
            shot(mc, "oc_state_designer");
            mc.setScreen(null);
            s.execute(() -> {
                var w = dev.octocraft.world.OctoWorldData.get(s).state;
                var n = w.nations.get(ids[0]);
                var d = new net.minecraft.nbt.CompoundTag();
                d.putString("name", "Dutch East India Company");
                d.putInt("colour", 0xD9822B);
                d.putString("culture", "dutch");
                d.putString("towns", n.capital.toString());
                d.putInt("funds", 800);
                d.put("terms", dev.octocraft.world.Charter.Kind.COMPANY.charter().terms());
                check.accept(dev.octocraft.world.StateAi.establish(s, w, n, d) != null, "the capital can't be given away");
                d.putString("towns", ids[2].toString());
                dev.octocraft.world.StateAi.handle(player(s), dev.octocraft.world.StateAi.Op.ESTABLISH.ordinal(), "", d);
                var c = w.nations.values().stream().filter(dev.octocraft.world.StateAi::led).findFirst().orElse(null);
                check.accept(c != null && c.name.equals("Dutch East India Company") && n.id.equals(w.overlordOf(c.id)) && w.trades(n.id, c.id) && c.treasury == 800 && n.treasury == 1200
                        && c.id.equals(townNamed(s, "Batavia").nation()), "the company is founded as a subject with its town, funds and trade: " + (c == null ? "none" : c.charter.governor));
                if (c == null) return;
                ids[1] = c.id;
                var back = dev.octocraft.world.WorldSnapshot.fromTag(w.toTag()).nations.get(c.id);
                check.accept(back != null && back.charter != null && back.charter.terms().equals(c.charter.terms()) && n.id.equals(back.charter.founder), "its charter is saved");
                TownState ts = TownData.get(s).state(ids[2]);
                then[0] = ts.buildings.size(); then[1] = ts.population; then[2] = (int) s.overworld().getGameTime();
                player(s).teleportTo(s.overworld(), X + 600, -20, 60, 180f, 45f);
                s.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(true, s);
                log("states: at the start: " + stateLine(s, ids[1]));
            });
        }));
        // hours of game time at the server's full speed
        for (int i = 0; i < 12; i++) {
            final int k = i;
            st.add(step(80 + i * 700, (mc, s) -> s.execute(() -> {
                if (k % 3 == 0) logTown(s, "states");
                log("states: after " + (s.overworld().getGameTime() - then[2]) / 1200 + " min: " + stateLine(s, ids[1]));
                if (k == 8) {                                          // the founder sends arms for a regiment
                    var w = dev.octocraft.world.OctoWorldData.get(s).state;
                    var t = w.templates.stream().filter(q -> q.id.equals(dev.octocraft.war.Formations.id(ids[1], dev.octocraft.war.Formations.Tier.MILITIA))).findFirst().orElse(null);
                    if (t != null) {
                        log("states: " + t.stats().men + " men need " + t.stats().equipment + " and " + t.stats().cost + " coins");
                        t.stats().equipment.forEach((item, q) -> TownData.get(s).state(ids[2]).stockpile.merge(item, q, Integer::sum));
                    }
                }
                if (k == 2 || k == 6) s.execute(() -> player(s).teleportTo(s.overworld(), X + 600, -15, 50, 180f, 45f));
                command(s, "tick sprint 18000");
            })));
            if (i == 3 || i == 8) st.add(step(80 + i * 700 + 5, (mc, s) -> shot(mc, "oc_state_town_" + k)));
        }
        final int E = 80 + 12 * 700;
        st.add(step(E, (mc, s) -> s.execute(() -> {
            command(s, "tick sprint stop");
            var w = dev.octocraft.world.OctoWorldData.get(s).state;
            var c = w.nations.get(ids[1]);
            log("states: at the end: " + stateLine(s, ids[1]));
            for (String l : c.charter.log) log("states: log " + l);
            TownState ts = TownData.get(s).state(ids[2]);
            long done = ts.buildings.stream().filter(b -> b.complete).count();
            check.accept(done >= then[0] + 5, "it built " + (done - then[0]) + " buildings on its own");
            check.accept(ts.population > then[1] * 1.5, "its people grew from " + then[1] + " to " + ts.population);
            check.accept(ts.stats.food > 0, "nobody starves: food " + ts.stats.food);
            boolean troops = w.divisions.stream().anyMatch(d -> d.nation.equals(c.id));
            check.accept(troops, "it raised troops" + (troops ? "" : ": " + dev.octocraft.war.ArmyService.train(s, w, c, dev.octocraft.war.Formations.id(c.id, dev.octocraft.war.Formations.Tier.MILITIA).toString(), ids[2].toString())));
            mc.execute(() -> mc.setScreen(new StateScreen(null, ClientState.snapshot.nations.get(ids[1]))));
        })));
        st.add(step(E + 20, (mc, s) -> {
            shot(mc, "oc_state_page");
            mc.setScreen(null);
            s.execute(() -> {
                var w = dev.octocraft.world.OctoWorldData.get(s).state;
                var n = w.nations.get(ids[0]);
                var c = w.nations.get(ids[1]);
                var other = testNation(s, "Stranger", "german", 0x884422);
                ids[3] = other.id;
                var kinds = dev.octocraft.world.diplo.Offer.Kind.values();
                dev.octocraft.world.diplo.DiplomacyService.offer(s, w, other, c, dev.octocraft.world.diplo.Offer.Kind.EMBASSY, 0);
                check.accept(w.hasEmbassy(other.id, c.id), "a stranger's embassy is received");
                dev.octocraft.world.diplo.DiplomacyService.offer(s, w, other, c, dev.octocraft.world.diplo.Offer.Kind.ALLIANCE, 0);
                check.accept(w.relation(other.id, c.id) != dev.octocraft.world.Relation.ALLIANCE && w.offers.stream().noneMatch(o -> o.to().equals(c.id)), "an alliance is the overlord's to give, and no offer is left lying");
                double was = c.charter.loyalty;
                var d = new net.minecraft.nbt.CompoundTag();
                var ch = dev.octocraft.world.Charter.Kind.CONQUERORS.charter();
                d.put("terms", ch.terms());
                dev.octocraft.world.StateAi.handle(player(s), dev.octocraft.world.StateAi.Op.SET_TERMS.ordinal(), c.id.toString(), d);
                check.accept(c.charter.terms().equals(ch.terms()) && c.charter.loyalty < was, String.format("a new charter costs loyalty: %.1f to %.1f", was, c.charter.loyalty));
                was = c.charter.loyalty;
                n.treasury = Math.max(n.treasury, 500);
                d = new net.minecraft.nbt.CompoundTag();
                d.putInt("money", 100);
                dev.octocraft.world.StateAi.handle(player(s), dev.octocraft.world.StateAi.Op.GIFT.ordinal(), c.id.toString(), d);
                check.accept(c.charter.loyalty > was, String.format("a gift mends it: %.1f", c.charter.loyalty));
                // an enemy by its town: the governor stands to its defence
                w.setRelation(c.id, other.id, dev.octocraft.world.Relation.WAR);
                w.setRelation(n.id, other.id, dev.octocraft.world.Relation.WAR);
                var foe = fieldDiv(s, other.id, "Raiders", X + 1000, 0, LI);
                for (var v : w.divisions) if (v.nation.equals(c.id)) v.readyAt = 0;
                c.treasury = Math.max(c.treasury, 400);
                for (int i = 0; i < 4; i++) dev.octocraft.world.StateAi.roundNow(s, c);
                var g = w.generals.stream().filter(x -> x.nation.equals(c.id)).findFirst().orElse(null);
                check.accept(g != null && g.plan == dev.octocraft.war.General.Plan.DEFEND && !g.army().isEmpty(), "its general stands before the town: " + (g == null ? "no general" : g.name + " " + g.plan + ", " + g.army().size() + " units"));
                foe.men = 0;
                w.divisions.remove(foe);
                w.setRelation(n.id, other.id, dev.octocraft.world.Relation.NEUTRAL);
                dev.octocraft.world.StateAi.roundNow(s, c);
                check.accept(w.relation(c.id, other.id) != dev.octocraft.world.Relation.WAR, "peace with the overlord is peace with its state");
                // taken back, and another that breaks away
                c.charter.loyalty = 80;
                n.politicalPower = 200;
                int towns = (int) OctoWorld.get(s).towns().stream().filter(t -> c.id.equals(t.nation())).count();
                dev.octocraft.world.StateAi.handle(player(s), dev.octocraft.world.StateAi.Op.ANNEX.ordinal(), c.id.toString(), new net.minecraft.nbt.CompoundTag());
                check.accept(!w.nations.containsKey(c.id) && n.id.equals(townNamed(s, "Batavia").nation()) && w.divisions.stream().noneMatch(v -> v.nation.equals(c.id)), "taken back with its " + towns + " towns");
                d = new net.minecraft.nbt.CompoundTag();
                d.putString("name", "Free Colony");
                d.putString("culture", "dutch");
                d.putString("towns", ids[2].toString());
                d.put("terms", dev.octocraft.world.Charter.Kind.COLONY.charter().terms());
                String err = dev.octocraft.world.StateAi.establish(s, w, n, d);
                var f = w.nations.values().stream().filter(dev.octocraft.world.StateAi::led).findFirst().orElse(null);
                if (f != null) { f.charter.loyalty = 1; dev.octocraft.world.StateAi.roundNow(s, f); }
                check.accept(err == null && f != null && w.overlordOf(f.id) == null, "a state without loyalty breaks away" + (err == null ? "" : ": " + err));
                pass("states", ok[0], "an AI-led state founded, run unattended, defended, its charter, gifts, answers, return and independence");
            });
        }));
        st.add(step(E + 60, (mc, s) -> {}));
        return st;
    }

    /** battleview: the free camera over the player's own troops: pick a division by its soldiers, send it, draw its line; far off too */
    private static List<Step> battleViewSteps() {
        List<Step> st = new ArrayList<>();
        final int X = 1_750_000;
        boolean[] ok = {true};
        java.util.UUID[] ids = new java.util.UUID[2];
        double[][] spot = new double[2][];
        var check = checker("battleview", ok);
        var cam = dev.octocraft.client.camera.TopDownCamera.INSTANCE;
        var view = dev.octocraft.client.army.BattleView.VIEW;
        st.add(step(0, (mc, s) -> s.execute(() -> {
            var w = dev.octocraft.world.OctoWorldData.get(s).state;
            ServerPlayer p = player(s);
            command(s, "gamemode creative");
            command(s, "time set noon");
            if (w.nationOf(p.getUUID()) == null) dev.octocraft.world.TerritoryService.createNation(p, "Viewland", 0x2266CC, "british");
            var mine = w.nationOf(p.getUUID());
            milLoad(s, X - 60, -100, X + 160, 100, true);
            milLoad(s, X + 900, -60, X + 1020, 60, true);
            ids[0] = fieldDiv(s, mine.id, "View Foot", X, 0, LI, LI, LI).id;
            ids[1] = fieldDiv(s, mine.id, "Far Foot", X + 960, 0, LI, LI, GUN).id;
            dev.octocraft.world.OctoWorldData.get(s).setDirty();
            dev.octocraft.network.OctoNetwork.syncAll(s);
            p.teleportTo(s.overworld(), X - 20, -50, 10, -90f, 25f);
        })));
        st.add(step(110, (mc, s) -> {
            dev.octocraft.client.army.ClientArmy.SELECTED.clear();
            dev.octocraft.client.army.BattleView.open(X, 0);
        }));
        st.add(step(160, (mc, s) -> {
            check.accept(dev.octocraft.client.army.BattleView.isOpen(), "the battle view is open");
            shot(mc, "oc_battleview_open");
            // a click on a soldier picks his division
            for (var e : mc.level.entitiesForRendering())
                if (e instanceof dev.octocraft.war.SoldierEntity so && so.divisionTag().equals(ids[0].toString())) {
                    float[] q = dev.octocraft.client.MapPicker.project(so.getX(), so.getY() + 1.1, so.getZ(), mc.getWindow().getGuiScaledWidth(), mc.getWindow().getGuiScaledHeight());
                    if (q == null || q[0] < 30 || q[1] < 60 || cam.mode().isOverUi(q[0], q[1])) continue;
                    mc.screen.mouseClicked(q[0], q[1], 0);
                    mc.screen.mouseReleased(q[0], q[1], 0);
                    break;
                }
            check.accept(dev.octocraft.client.army.ClientArmy.SELECTED.equals(java.util.Set.of(ids[0])), "a click on a soldier selects his division");
            // right-drag on the ground: a move with a facing and a frontage
            float[] a = view.screen(X + 14, 8), b = view.screen(X + 26, 20);
            check.accept(a != null && b != null, "the ground ahead is in view");
            if (a != null && b != null) {
                double[] back = view.world(a[0], a[1]);
                check.accept(back != null && Math.hypot(back[0] - X - 14, back[1] - 8) < 1.5, "the cursor finds the ground it points at");
                spot[0] = new double[] {X + 14, 8};
                mc.screen.mouseClicked(a[0], a[1], 1);
                mc.screen.mouseDragged(b[0], b[1], 1, b[0] - a[0], b[1] - a[1]);
            }
        }));
        st.add(step(170, (mc, s) -> {
            shot(mc, "oc_battleview_drag");
            float[] b = view.screen(X + 26, 20);
            if (b != null) mc.screen.mouseReleased(b[0], b[1], 1);
        }));
        st.add(step(200, (mc, s) -> {
            var d = byId(s, ids[0]);
            double[] to = d.order.last();
            check.accept(d.order.type == dev.octocraft.war.Order.Type.MOVE && to != null && Math.hypot(to[0] - X - 14, to[1] - 8) < 3,
                    "the right-drag sent it to the spot: " + d.order.type + " " + java.util.Arrays.toString(to));
            mc.screen.keyPressed(org.lwjgl.glfw.GLFW.GLFW_KEY_Q, 0, 0);
            check.accept(byId(s, ids[0]).foot != Drill.Form.SQUARE, "Q turns the camera, not the men into square");
            cam.setZoom(9);
            cam.rotate(40, -40);
        }));
        st.add(step(230, (mc, s) -> { shot(mc, "oc_battleview_low"); dev.octocraft.client.army.BattleView.open(X + 960, 0); }));
        st.add(step(350, (mc, s) -> {
            shot(mc, "oc_battleview_far");
            int seen = 0;
            for (var e : mc.level.entitiesForRendering())
                if (e instanceof dev.octocraft.war.SoldierEntity so && so.divisionTag().equals(ids[1].toString())) seen++;
            check.accept(Math.abs(cam.focusX() - X - 960) < 4 && seen > 10, "a division 1 km from the player, seen on the spot: " + seen + " men");
            cam.setZoom(200);
        }));
        st.add(step(390, (mc, s) -> {
            shot(mc, "oc_battleview_high");
            mc.screen.keyPressed(org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE, 0, 0);
            check.accept(mc.screen == null && !cam.active(), "Esc leaves");
            pass("battleview", ok[0], "a free camera over the troops: pick, send, draw a line, anywhere the army is");
        }));
        return st;
    }

    /**
     * generalfield: a general is out there on his horse behind his army, follows it when it marches, rides where he is sent
     * from the battle view and stays, goes after an army that leaves him, steadies the men near him, and falls under fire
     */
    private static List<Step> generalFieldSteps() {
        List<Step> st = new ArrayList<>();
        final int X = 1_800_000;
        boolean[] ok = {true};
        java.util.UUID[] ids = new java.util.UUID[3];
        var check = checker("generalfield", ok);
        var view = dev.octocraft.client.army.BattleView.VIEW;
        java.util.function.Function<MinecraftServer, dev.octocraft.war.General> gen = s -> {
            for (var g : dev.octocraft.world.OctoWorldData.get(s).state.generals) if (g.id.equals(ids[2])) return g;
            return null;
        };
        st.add(step(0, (mc, s) -> s.execute(() -> {
            var w = dev.octocraft.world.OctoWorldData.get(s).state;
            ServerPlayer p = player(s);
            command(s, "gamemode creative");
            command(s, "time set noon");
            command(s, "weather clear");
            if (w.nationOf(p.getUUID()) == null) dev.octocraft.world.TerritoryService.createNation(p, "Generalland", 0x2266CC, "british");
            var mine = w.nationOf(p.getUUID());
            mine.treasury = 10_000;
            milLoad(s, X - 80, -100, X + 420, 100, true);
            var a = fieldDiv(s, mine.id, "General Foot", X, -14, LI, LI, LI);
            var b = fieldDiv(s, mine.id, "Second Foot", X, 14, LI, LI, LI);
            for (var d : List.of(a, b)) { d.facing = -90; d.faceHeld = true; }
            ids[0] = a.id;
            ids[1] = b.id;
            check.accept(dev.octocraft.war.Operations.raise(s, w, mine, "George Wolseley") == null, "a general raised");
            var g = w.generals.getLast();
            ids[2] = g.id;
            dev.octocraft.war.Operations.assign(w, mine, g.id.toString(), a.id.toString());
            g.attached.add(b.id);
            dev.octocraft.network.OctoNetwork.syncAll(s);
            p.teleportTo(s.overworld(), X - 34, -52, 0, -90f, 20f);
        })));
        st.add(step(120, (mc, s) -> {
            shot(mc, "oc_general_army");
            var g = gen.apply(s);
            var r = dev.octocraft.war.Commanders.rider(g.id);
            check.accept(g.placed && Math.abs(g.x - (X - 16)) < 8 && Math.abs(g.z) < 8, "behind the middle of his two divisions: " + (g.x - X) + ", " + g.z);
            check.accept(r != null && r.mounted() && r.dress().equals("general"), "he is there on his horse");
            dev.octocraft.client.army.ClientArmy.SELECTED.clear();
            dev.octocraft.client.army.BattleView.open(X, 0);
        }));
        st.add(step(160, (mc, s) -> {
            // pick the rider, right-click the ground to the right
            float[] q = null;
            for (var e : mc.level.entitiesForRendering())
                if (e instanceof dev.octocraft.war.SoldierEntity so && so.divisionTag().startsWith("general:"))
                    q = dev.octocraft.client.MapPicker.project(so.getX(), so.getY() + 1.6, so.getZ(), mc.getWindow().getGuiScaledWidth(), mc.getWindow().getGuiScaledHeight());
            check.accept(q != null, "his rider is in view");
            if (q != null) { mc.screen.mouseClicked(q[0], q[1], 0); mc.screen.mouseReleased(q[0], q[1], 0); }
            check.accept(dev.octocraft.client.army.ClientArmy.selectedGeneral() != null, "a click picks him");
            float[] a = view.screen(X + 12, 34);
            if (a != null) { mc.screen.mouseClicked(a[0], a[1], 1); mc.screen.mouseReleased(a[0], a[1], 1); }
        }));
        st.add(step(320, (mc, s) -> {
            shot(mc, "oc_general_sent");
            var g = gen.apply(s);
            var r = dev.octocraft.war.Commanders.rider(g.id);
            check.accept(g.held && Math.hypot(g.x - X - 12, g.z - 34) < 4, "he rode where he was sent and stands there: " + (g.x - X) + ", " + g.z);
            check.accept(r != null && Math.hypot(r.getX() - g.x, r.getZ() - g.z) < 5, "and his horse is under him");
            s.execute(() -> {
                var w = dev.octocraft.world.OctoWorldData.get(s).state;
                var far = byId(s, ids[0]);
                double x = g.x, z = g.z, fx = far.x;
                double near = Drill.steadiness(far, w.divisions, PLAIN);
                g.x += 5000;
                double without = Drill.steadiness(far, w.divisions, PLAIN);
                g.x = x;
                check.accept(near < without, "the men near him stand firmer, by where he is: " + f2(near) + " against " + f2(without));
                for (int i = 0; i < 2; i++) {                                   // the army marches off a long way
                    var o = new dev.octocraft.war.Order(dev.octocraft.war.Order.Type.MOVE);
                    o.points.add(new double[] {X + 330, i * 30 - 15});
                    byId(s, ids[i]).order = o;
                    byId(s, ids[i]).x = X + 240;
                }
            });
        }));
        st.add(step(760, (mc, s) -> {
            var g = gen.apply(s);
            var d = byId(s, ids[0]);
            check.accept(!g.held && Math.hypot(g.x - d.x, g.z - d.z) < 100, "left behind, he rode after the army: " + Math.round(Math.hypot(g.x - d.x, g.z - d.z)) + " blocks from it");
            dev.octocraft.client.army.BattleView.open(g.x, g.z);
        }));
        st.add(step(860, (mc, s) -> {
            shot(mc, "oc_general_follow");
            s.execute(() -> {
                var g = gen.apply(s);
                var tag = g.toTag();
                var back = dev.octocraft.war.General.fromTag(tag);
                check.accept(back.placed && Math.abs(back.x - g.x) < 0.01, "his place is saved");
                var old = dev.octocraft.war.General.ROLL;
                dev.octocraft.war.General.ROLL = () -> 0.9;                     // wounded, not killed
                var r = dev.octocraft.war.Commanders.rider(g.id);
                check.accept(r != null, "his rider is there where the army is now");
                if (r != null) r.hurt(s.overworld().damageSources().generic(), 1000);
                check.accept(!g.placed && g.woundedUntil > s.overworld().getGameTime() && dev.octocraft.war.Commanders.rider(g.id) == null, "shot down: wounded and carried off");
                dev.octocraft.war.General.ROLL = old;
            });
        }));
        st.add(step(900, (mc, s) -> {
            mc.screen.keyPressed(org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE, 0, 0);
            pass("generalfield", ok[0], "on horseback with his army, sent about the field, follows when it marches, steadies the men, can be shot");
        }));
        return st;
    }

    /**
     * militarysandbox: the player leads a nation at war, with an army outside its town; the enemy holds a line beyond a
     * river (a bridge and a ford), a wood and a hill. Nothing is checked: the game stays open for the player.
     * ./gradlew runDevtest -Ptests=militarysandbox
     */
    private static List<Step> militarySandboxSteps() {
        List<Step> st = new ArrayList<>();
        final int X = 1_600_000;
        st.add(step(0, (mc, s) -> s.execute(() -> {
            var w = dev.octocraft.world.OctoWorldData.get(s).state;
            ServerPlayer p = player(s);
            command(s, "gamemode creative");
            command(s, "time set noon");
            var blue = w.nationOf(p.getUUID());
            if (blue == null) {
                dev.octocraft.world.TerritoryService.createNation(p, "Blue Army", 0x2266CC, "british");
                blue = w.nationOf(p.getUUID());
            }
            var red = testNation(s, "Red Army", "german", 0xCC3322);
            milLoad(s, X - 120, -220, X + 480, 220, true);
            var l = s.overworld();
            milRiver(l, X + 190, X + 201, -220, 220);
            milFill(l, X + 190, -61, -3, X + 201, -61, 3, net.minecraft.world.level.block.Blocks.OAK_PLANKS.defaultBlockState());
            milFill(l, X + 190, -63, 110, X + 201, -62, 124, net.minecraft.world.level.block.Blocks.DIRT.defaultBlockState());   // the ford
            var log = net.minecraft.world.level.block.Blocks.OAK_LOG.defaultBlockState();
            var leaves = net.minecraft.world.level.block.Blocks.OAK_LEAVES.defaultBlockState()
                    .setValue(net.minecraft.world.level.block.LeavesBlock.PERSISTENT, true);
            for (int x = X + 110; x <= X + 160; x += 6)                      // a wood on this side, to the north
                for (int z = -120; z <= -50; z += 6) {
                    milFill(l, x - 2, -56, z - 2, x + 2, -55, z + 2, leaves);
                    milFill(l, x - 1, -54, z - 1, x + 1, -54, z + 1, leaves);
                    milFill(l, x, -60, z, x, -55, z, log);
                }
            var grass = net.minecraft.world.level.block.Blocks.GRASS_BLOCK.defaultBlockState();
            for (int h = 0; h < 8; h++)                                       // a gentle hill behind the enemy's right
                milFill(l, X + 270 + h * 3, -60 + h, -120 + h * 3, X + 350 - h * 3, -60 + h, -40 - h * 3, grass);
            TownRecord bt = testCity(s, new BlockPos(X, 0, 0), "Bluefield", false, "supply_depot", "barracks");
            giveTown(s, "Bluefield", blue.id);
            TownRecord rt = testCity(s, new BlockPos(X + 420, 0, 0), "Redburg", false, "supply_depot");
            giveTown(s, "Redburg", red.id);
            for (TownRecord t : List.of(bt, rt)) {
                TownState ts = TownData.get(s).state(t.id());
                ts.population = 2000;
                for (String i : List.of("minecraft:bread", "octocraft:small_arms_ammo", "octocraft:artillery_shells", "minecraft:hay_block"))
                    ts.stockpile.put(i, 3000);
                TownService.recompute(ts);
            }
            blue.treasury = 100_000;
            String[] foot = {LI, LI, LI, LI, "rifle_company"}, horse = {CAV, CAV, CAV}, heavy = {HCAV, HCAV}, guns = {GUN, GUN};
            for (int i = 0; i < 4; i++) homeDiv(s, blue.id, bt.id(), (i + 1) + ". Blue Foot", X + 80, -45 + i * 30, foot);
            homeDiv(s, blue.id, bt.id(), "Blue Horse", X + 70, 80, horse);
            homeDiv(s, blue.id, bt.id(), "Blue Cuirassiers", X + 70, -80, heavy);
            homeDiv(s, blue.id, bt.id(), "Blue Guns", X + 60, 0, guns);
            dev.octocraft.war.Operations.raise(s, w, blue, "Arthur Pemberton");
            for (int i = 0; i < 3; i++) homeDiv(s, red.id, rt.id(), (i + 1) + ". Red Foot", X + 290, -40 + i * 40, foot);
            homeDiv(s, red.id, rt.id(), "Red Horse", X + 310, 90, horse);
            homeDiv(s, red.id, rt.id(), "Red Guns", X + 320, 0, guns);
            w.setRelation(blue.id, red.id, dev.octocraft.world.Relation.WAR);
            dev.octocraft.world.OctoWorldData.get(s).setDirty();
            dev.octocraft.network.OctoNetwork.syncAll(s);
            p.teleportTo(l, X + 58, -38, 0.5, -90f, 25f);
        })));
        st.add(step(60, (mc, s) -> {
            log("militarysandbox: handed over to the player");
            shot(mc, "oc_militarysandbox");
            mc.player.displayClientMessage(net.minecraft.network.chat.Component.literal(
                    "Military sandbox: press G to command from the battle view (F1 there lists the keys), or M for the map. You lead Blue; Red holds beyond the river."), false);
        }));
        st.add(step(70, (mc, s) -> handOver = true));
        return st;
    }

    /** takes the trees (logs, leaves, plants) off a stretch of the real map */
    private static void fell(net.minecraft.server.level.ServerLevel l, int x1, int z1, int x2, int z2) {
        var p = new BlockPos.MutableBlockPos();
        for (int x = x1; x <= x2; x++)
            for (int z = z1; z <= z2; z++)
                for (int y = l.getHeight(Heightmap.Types.WORLD_SURFACE, x, z); y > 40; y--) {
                    var b = l.getBlockState(p.set(x, y, z));
                    if (b.isAir()) continue;
                    boolean plant = b.is(net.minecraft.tags.BlockTags.LOGS) || b.is(net.minecraft.tags.BlockTags.LEAVES)
                            || b.getFluidState().isEmpty() && b.getCollisionShape(l, p).isEmpty();
                    if (!plant) break;
                    l.setBlock(p, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 2 | 16);
                }
    }

    private static void claimLand(net.minecraft.server.level.ServerLevel l, dev.octocraft.world.WorldSnapshot w, java.util.UUID nation, int x1, int z1, int x2, int z2) {
        for (int cx = x1 >> 4; cx <= x2 >> 4; cx++)
            for (int cz = z1 >> 4; cz <= z2 >> 4; cz++)
                if (!dev.octocraft.world.Seas.isOpenSea(l, cx, cz)) w.claims.putIfAbsent(net.minecraft.world.level.ChunkPos.asLong(cx, cz), nation);
    }

    /**
     * showcase: a playtest by hand on the real 1:500 map, the coast of New Jersey and Long Island. The player leads the
     * Atlantic Union, at war with the Hudson Republic: two towns, two armies with generals, a fleet with a landing force
     * off Long Island, a subject nation. ./gradlew runShowcase (its regions in run-showcase/regions). showcasecheck runs
     * the same by itself, sends the landing in, takes pictures and quits.
     */
    private static List<Step> showcaseSteps(boolean checkRun) {
        List<Step> st = new ArrayList<>();
        final int BX = -15296, BZ = -8106, RX = -15236, RZ = -8470, SX = -14990, SZ = -8225;
        java.util.UUID[] ids = new java.util.UUID[3];
        st.add(step(0, (mc, s) -> s.execute(() -> {
            command(s, "gamemode creative");
            command(s, "time set noon");
            player(s).getAbilities().flying = true;
            player(s).onUpdateAbilities();
            player(s).teleportTo(s.overworld(), BX, 110, BZ + 40, 180, 30);
            milLoad(s, BX - 110, RZ - 70, BX + 130, BZ + 90, true);
            milLoad(s, SX - 90, SZ - 160, SX + 90, SZ + 60, true);
            log("showcase: map loaded");
        })));
        st.add(step(60, (mc, s) -> s.execute(() -> {
            var w = dev.octocraft.world.OctoWorldData.get(s).state;
            var l = s.overworld();
            ServerPlayer p = player(s);
            dev.octocraft.world.TerritoryService.createNation(p, "Atlantic Union", 0x2266CC, "american");
            var blue = w.nationOf(p.getUUID());
            var red = testNation(s, "Hudson Republic", "british", 0xCC3322);
            var sub = testNation(s, "Connecticut", "american", 0x3FA060);
            fell(l, BX - 70, BZ - 70, BX + 70, BZ + 70);
            fell(l, RX - 70, RZ - 60, RX + 70, RZ + 70);
            fell(l, -15335, -8385, -15205, BZ - 70);                       // the field between the armies
            TownRecord bt = testCity(s, new BlockPos(BX, 0, BZ), "Camden", false, "supply_depot", "barracks", "workers_housing", "workers_housing",
                    "farm", "foundry", "works", "market", "school", "armoury", "church", "railway_station");
            giveTown(s, "Camden", blue.id);
            TownRecord rt = testCity(s, new BlockPos(RX, 0, RZ), "Newburgh", false, "supply_depot", "barracks", "workers_housing", "market");
            giveTown(s, "Newburgh", red.id);
            blue.capital = bt.id();
            red.capital = rt.id();
            for (TownRecord t : List.of(bt, rt)) {
                TownState ts = TownData.get(s).state(t.id());
                ts.population = 400;
                for (String i : List.of("minecraft:bread", "octocraft:small_arms_ammo", "octocraft:artillery_shells", "minecraft:hay_block", "minecraft:coal",
                        "octocraft:rifle", "octocraft:uniform", "octocraft:field_gun"))
                    ts.stockpile.put(i, 2000);
                TownService.recompute(ts);
            }
            claimLand(l, w, blue.id, -15440, -8260, -15150, -7960);
            claimLand(l, w, red.id, -15330, -8640, -15100, -8270);
            claimLand(l, w, red.id, -15110, -8400, -14700, -8300);
            claimLand(l, w, sub.id, -15080, -8640, -14720, -8440);
            w.agreements.add(new dev.octocraft.world.diplo.Agreement(java.util.UUID.randomUUID(), dev.octocraft.world.diplo.AgreementType.SUBJECT,
                    blue.id, sub.id, l.getGameTime(), -1));
            w.setRelation(blue.id, sub.id, dev.octocraft.world.Relation.ALLIANCE);
            blue.treasury = 100_000;
            red.treasury = 100_000;
            blue.politicalPower = 500;
            String[] foot = {LI, LI, LI, LI, "rifle_company"}, horse = {CAV, CAV, CAV}, heavy = {HCAV, HCAV}, guns = {GUN, GUN};
            int X = -15270, Z = -8190;
            java.util.List<java.util.UUID> army = new ArrayList<>();
            for (int i = 0; i < 3; i++) army.add(homeDiv(s, blue.id, bt.id(), (i + 1) + ". Union Foot", X - 35 + i * 35, Z, foot).id);
            army.add(homeDiv(s, blue.id, bt.id(), "Union Horse", X + 50, Z + 15, horse).id);
            army.add(homeDiv(s, blue.id, bt.id(), "Union Cuirassiers", X - 50, Z + 20, heavy).id);
            army.add(homeDiv(s, blue.id, bt.id(), "Union Guns", X, Z + 12, guns).id);
            for (int i = 0; i < 3; i++) homeDiv(s, red.id, rt.id(), (i + 1) + ". Hudson Foot", X - 30 + i * 35, -8385, foot);
            homeDiv(s, red.id, rt.id(), "Hudson Horse", X + 55, -8400, horse);
            homeDiv(s, red.id, rt.id(), "Hudson Guns", X + 10, -8400, guns);
            for (var d : w.divisions) d.facing = d.nation.equals(blue.id) ? 180 : 0;
            dev.octocraft.war.Operations.raise(s, w, blue, "Arthur Pemberton");
            var g = w.generals.getLast();
            dev.octocraft.war.Operations.assign(w, blue, g.id.toString(), army.getFirst().toString());
            g.attached.addAll(army.subList(1, army.size()));
            // the landing force off Long Island, with an escort, and the enemy's squadron further out
            var lands = navyFleet(s, blue.id, "Landing Fleet", SX, SZ, dev.octocraft.war.navy.ShipClass.CLIPPER, dev.octocraft.war.navy.ShipClass.CLIPPER,
                    dev.octocraft.war.navy.ShipClass.CLIPPER);
            var marines = homeDiv(s, blue.id, bt.id(), "1. Marines", SX, SZ, "marines", "marines", "marines", "marines");
            var mixed = homeDiv(s, blue.id, bt.id(), "Landing Force", SX, SZ, LI, LI, CAV, CAV, GUN);
            dev.octocraft.war.Operations.raise(s, w, blue, "Josiah Whitlock");
            dev.octocraft.war.Operations.assign(w, blue, w.generals.getLast().id.toString(), mixed.id.toString());
            ids[0] = lands.id; ids[1] = mixed.id; ids[2] = marines.id;
            log("showcase: embark -> " + dev.octocraft.war.navy.Fleets.embark(w, List.of(lands), List.of(marines.id.toString(), mixed.id.toString())));
            var escort = navyFleet(s, blue.id, "Home Squadron", SX + 40, SZ + 70, dev.octocraft.war.navy.ShipClass.MAN_OF_WAR,
                    dev.octocraft.war.navy.ShipClass.FRIGATE, dev.octocraft.war.navy.ShipClass.FRIGATE, dev.octocraft.war.navy.ShipClass.MONITOR);
            dev.octocraft.war.navy.NavalOps.raise(s, w, blue, "David Holloway");
            dev.octocraft.war.navy.NavalOps.assign(w, blue, w.admirals.getLast().id.toString(), escort.id + "|");
            navyFleet(s, red.id, "Hudson Squadron", SX + 420, SZ + 90, dev.octocraft.war.navy.ShipClass.IRONCLAD,
                    dev.octocraft.war.navy.ShipClass.FRIGATE, dev.octocraft.war.navy.ShipClass.FRIGATE);
            homeDiv(s, red.id, rt.id(), "Island Garrison", SX + 60, -8365, LI, LI);
            w.setRelation(blue.id, red.id, dev.octocraft.world.Relation.WAR);
            dev.octocraft.world.OctoWorldData.get(s).setDirty();
            dev.octocraft.network.OctoNetwork.syncAll(s);
            int y = l.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, X, Z + 45);
            p.teleportTo(l, X, y + 22, Z + 45, 180f, 25f);
            log("showcase: set up");
        })));
        st.add(step(220, (mc, s) -> {
            log("showcase: handed over");
            shot(mc, "oc_showcase");
            for (String line : List.of("§6Octocraft showcase§r: you lead the Atlantic Union on the real 1:500 map (New Jersey and Long Island).",
                    "§eG§r battle view   §eM§r strategic map (F1 lists its keys)   §eN§r world map   §eB§r town view of Camden",
                    "The Hudson Republic's army is to the north. Your landing fleet lies off Long Island: select it on the map and order an invasion of the shore."))
                mc.player.displayClientMessage(net.minecraft.network.chat.Component.literal(line), false);
        }));
        st.add(step(230, (mc, s) -> mc.setScreen(new dev.octocraft.client.worldmap.WorldMapScreen(null))));
        st.add(step(330, (mc, s) -> shot(mc, "oc_showcase_world")));
        if (!checkRun) { st.add(step(338, (mc, s) -> { mc.setScreen(null); handOver = true; })); return st; }
        st.add(step(340, (mc, s) -> mc.setScreen(new StrategicMapScreen())));
        st.add(step(400, (mc, s) -> shot(mc, "oc_showcase_strategic")));
        st.add(step(410, (mc, s) -> { mc.setScreen(null); s.execute(() -> {
            player(s).teleportTo(s.overworld(), SX - 45, 84, SZ - 60, -70, 30);
            dev.octocraft.war.navy.Fleets.command(player(s), dev.octocraft.war.navy.Fleets.Op.MISSION.ordinal(), List.of(ids[0].toString()),
                    List.of((double) SX, -8350.0), "INVASION", false);
        }); }));
        for (int t = 430; t <= 1700; t += 40) {
            final int tt = t;
            st.add(step(t, (mc, s) -> s.execute(() -> {
                var w = dev.octocraft.world.OctoWorldData.get(s).state;
                for (var d : w.divisions) {
                    if (!d.id.equals(ids[1])) continue;
                    if (d.afloat() && tt % 200 == 30) {
                        double yaw = Math.toRadians(d.facing);
                        player(s).teleportTo(s.overworld(), d.x - Math.cos(yaw) * 22 + Math.sin(yaw) * 18, 76, d.z - Math.sin(yaw) * 22 - Math.cos(yaw) * 18, d.facing + 40, 20);
                    }
                    int aboard = 0, men = 0, horse = 0, wet = 0, guns = 0, lashed = 0, gunsWet = 0, limbers = 0, gen = 0;
                    for (var e : s.overworld().getAllEntities()) {
                        if (e instanceof dev.octocraft.war.SoldierEntity se && d.id.equals(se.division())) {
                            men++;
                            if (se.general() != null && se.isPassenger()) gen++;
                            if (se.isPassenger()) { aboard++; if (se.mounted()) horse++; }
                            else if (se.isInWater()) wet++;
                        } else if (e instanceof dev.octocraft.vehicle.VehicleEntity v && Math.hypot(v.getX() - d.x, v.getZ() - d.z) < 130) {
                            if (v.model().startsWith("fgun")) { guns++; if (v.lashedTo != null) lashed++; else if (v.isInWater()) gunsWet++; }
                            if (v.model().equals("horse_wagon_limber")) limbers++;
                        }
                    }
                    log("showcase landing " + tt + ": afloat " + d.afloat() + " at " + (int) d.x + "," + (int) d.z + " embarked " + !d.embarked.isEmpty() + " men " + men
                            + " aboard " + aboard + " (horsemen " + horse + ", general " + gen + ") in the water " + wet + "; guns " + guns + " lashed " + lashed
                            + " in the water " + gunsWet + " limbers " + limbers);
                }
            })));
            if (t % 120 == 70 || t % 200 == 70) st.add(step(t + 10, (mc, s) -> shot(mc, "oc_showcase_land_" + tt)));
        }
        return st;
    }

    // ---------------------------------------------------------------- viaducts, cuttings and tunnels (town/RoadSurvey)

    /** a finished road's faults: steps of more than a block, blocked headroom, missing surface; empty when sound */
    private static String roadFaults(ServerLevel level, dev.octocraft.town.PlacedRoad r, boolean rail) {
        StringBuilder b = new StringBuilder();
        for (int i = 1; i < r.profile.length; i++)
            if (Math.abs(r.profile[i] - r.profile[i - 1]) > 1) b.append(" step at ").append(i);
        int blocked = 0, holes = 0;
        for (var c : r.columns()) {
            int y = r.profile[r.sampleOf(c.x(), c.z())];
            if (!level.getBlockState(new BlockPos(c.x(), y, c.z())).isSolid() && !level.getBlockState(new BlockPos(c.x(), y, c.z())).is(net.minecraft.world.level.block.Blocks.DIRT_PATH)) holes++;
            for (int h = 1; h <= dev.octocraft.town.RoadSurvey.clear(rail); h++) {
                var bs = level.getBlockState(new BlockPos(c.x(), y + h, c.z()));
                boolean railing = h == 1 && c.edge();
                if (!bs.isAir() && !railing && !bs.is(net.minecraft.world.level.block.Blocks.LANTERN)) blocked++;
            }
        }
        if (blocked > 0) b.append(" headroom blocked in ").append(blocked);
        if (holes > 0) b.append(" holes ").append(holes);
        return b.toString();
    }

    private static dev.octocraft.town.PlacedRoad testRoad(MinecraftServer s, String town, String type, int ax, int az, int bx, int bz, int width) {
        TownState st = TownData.get(s).state(townNamed(s, town).id());
        var r = new dev.octocraft.town.PlacedRoad(st.nextBuildingId++, type, ax, az, bx, bz, width);
        st.roads.add(r);
        TownService.finishRoad(s.overworld(), r);
        return r;
    }

    /**
     * roadworks: a hill 25 high with ore, sand and a pool of water and lava in it is tunnelled, a valley 16 deep is
     * crossed on a viaduct (road and railway), gentle ground stays as it was; a road up a cliff is refused; a world-map
     * road cut into stretches meets at its joints; wagons drive through the tunnel, not over the hill; the survey
     * survives a save and the supplies include the works.
     */
    private static List<Step> roadWorksSteps() {
        List<Step> st = new ArrayList<>();
        BlockPos at = new BlockPos(146000, 0, 0), at2 = new BlockPos(146320, 0, 0);
        int[] g = new int[1];
        boolean[] ok = {true}, seen = new boolean[2];
        var check = checker("roadworks", ok);
        var B = new Object() { net.minecraft.world.level.block.state.BlockState of(net.minecraft.world.level.block.Block b) { return b.defaultBlockState(); } };
        st.add(step(0, (mc, s) -> s.execute(() -> {
            ServerPlayer p = player(s);
            command(s, "gamemode creative");
            if (dev.octocraft.world.OctoWorldData.get(s).state.nationOf(p.getUUID()) == null)
                dev.octocraft.world.TerritoryService.createNation(p, "Tunnel Test", 0x775533, "german");
            foundTestTown(s, at2, "german", "Jenseits");
            foundTestTown(s, at, "german", "Diesseits");
            ServerLevel level = s.overworld();
            int gx = ground.getX(), gz = ground.getZ(), G = ground.getY();
            g[0] = G;
            var stone = B.of(net.minecraft.world.level.block.Blocks.STONE);
            for (int x = gx + 100; x <= gx + 180; x++)                   // a steep hill across the way, 25 high
                for (int z = gz - 60; z <= gz - 12; z++) {
                    int top = Math.min(25, Math.min(x - (gx + 99), gx + 181 - x) * 3);
                    for (int h = 1; h <= top; h++) level.setBlock(new BlockPos(x, G + h, z), stone, 2);
                }
            for (int x = gx + 130; x <= gx + 134; x++) for (int z = gz - 39; z <= gz - 33; z++) for (int h = 1; h <= 8; h++) {
                var b = x == gx + 130 ? net.minecraft.world.level.block.Blocks.IRON_ORE : x == gx + 131 ? net.minecraft.world.level.block.Blocks.SAND
                        : x == gx + 132 ? net.minecraft.world.level.block.Blocks.WATER : x == gx + 133 ? net.minecraft.world.level.block.Blocks.STONE
                        : net.minecraft.world.level.block.Blocks.LAVA;
                level.setBlock(new BlockPos(x, G + h, z), B.of(b), 2);
            }
            for (int x = gx - 60; x <= gx + 60; x++)                     // two banks 16 high with a valley between
                for (int z = gz + 60; z <= gz + 90; z++)
                    if (Math.abs(x - gx) > 22) for (int h = 1; h <= 16; h++) level.setBlock(new BlockPos(x, G + h, z), stone, 2);
            for (int x = gx + 30; x <= gx + 40; x++) for (int z = gz + 14; z <= gz + 22; z++) for (int h = 1; h <= 16; h++) level.setBlock(new BlockPos(x, G + h, z), stone, 2);
            TownRecord t = townNamed(s, "Diesseits"), t2 = townNamed(s, "Jenseits");
            var via = testRoad(s, "Diesseits", "cobbled_street", gx - 55, gz + 66, gx + 55, gz + 66, 4);
            var rail = testRoad(s, "Diesseits", "railway", gx - 55, gz + 80, gx + 55, gz + 80, 5);
            for (var r : List.of(via, rail)) {
                boolean isRail = r == rail;
                var l = new dev.octocraft.town.RoadSurvey.Line(r.profile, r.kinds);
                String faults = roadFaults(level, r, isRail);
                check.accept(l.count(dev.octocraft.town.RoadSurvey.VIADUCT) > 30 && l.count(dev.octocraft.town.RoadSurvey.TUNNEL) == 0 && faults.isEmpty(),
                        r.type + " over the valley: viaduct " + l.count(dev.octocraft.town.RoadSurvey.VIADUCT) + " of " + r.profile.length + " samples, lowest "
                                + (java.util.Arrays.stream(r.profile).min().getAsInt() - G) + " over its floor" + faults);
                check.accept(r.profile[0] == G + 16 && r.profile[r.profile.length - 1] == G + 16, "its ends lie on the banks");
                check.accept(level.getBlockState(new BlockPos(gx, G + 1, r.az + (isRail ? 2 : 1))).isAir(), "the valley stays open under it");
                int piers = 0;
                for (int x = gx - 20; x <= gx + 20; x++) for (int z = r.az - 2; z <= r.az + 3; z++) if (!level.getBlockState(new BlockPos(x, G + 3, z)).isAir()) piers++;
                check.accept(piers >= 3 && piers <= 12, "piers " + piers);
                var road = dev.octocraft.town.Defs.ROADS.server().get(r.type);
                check.accept(road.cost(r).getOrDefault("stone", 0) > road.cost(r.columns().size(), 0, 0).getOrDefault("stone", 0), "costs more than plain road: "
                        + road.cost(r) + " against " + road.cost(r.columns().size(), 0, 0));
                var back = dev.octocraft.town.PlacedRoad.load(r.save());
                check.accept(java.util.Arrays.equals(back.profile, r.profile) && java.util.Arrays.equals(back.kinds, r.kinds)
                        && java.util.Arrays.equals(back.ends, r.ends) && back.tunnelCols == r.tunnelCols, "survives a save");
            }
            var flat = testRoad(s, "Diesseits", "gravel_road", gx - 40, gz + 36, gx + 40, gz + 36, 3);
            check.accept(!flat.structured() && flat.bridgeCols == 0 && flat.tunnelCols == 0, "flat ground: an ordinary road");
            var refusal = TownService.placeRoad(p, t.id(), "gravel_road", gx + 35, gz + 6, gx + 35, gz + 17, 3);
            String cliff = refusal == null ? null : refusal.getString();
            log("roadworks: up the bank: " + cliff);
            check.accept(cliff != null && cliff.contains("Too steep"), "a road straight up a 16-block bank is refused");
            log("roadworks: depots " + placeAt(s, t, "supply_depot", gx - 20, gz - 22) + " " + placeAt(s, t2, "supply_depot", at2.getX() - 20, gz - 22));
            for (TownState ts : TownData.get(s).all())
                for (PlacedBuilding b : ts.buildings) if (!b.complete) BuildingTypes.get(b.type).ifPresent(e -> TownService.finishSite(level, b, e));
            List<Long> pts = List.of(dev.octocraft.world.Route.pack(gx - 40, gz - 36), dev.octocraft.world.Route.pack(at2.getX() + 20, gz - 36));
            log("roadworks: world road " + dev.octocraft.world.RouteService.build(p, "gravel_road", 4, pts).getString());
            List<dev.octocraft.town.PlacedRoad> line = new ArrayList<>();
            for (TownState ts : TownData.get(s).all()) for (var r : ts.roads) if (r.route != 0 && !r.complete) line.add(r);
            java.util.Collections.reverse(line);                         // not in order: later stretches must meet the earlier ones
            for (var r : line) TownService.finishRoad(level, r);
            line.sort(java.util.Comparator.comparingInt(r -> r.ax));
            int tunnel = 0;
            for (int i = 0; i < line.size(); i++) {
                var r = line.get(i);
                tunnel += new dev.octocraft.town.RoadSurvey.Line(r.profile, r.kinds).count(dev.octocraft.town.RoadSurvey.TUNNEL);
                String faults = roadFaults(level, r, false);
                check.accept(faults.isEmpty(), "stretch " + i + " " + (r.ax - gx) + ".." + (r.bx - gx) + " heights " + (r.ends[0] - G) + " to " + (r.ends[1] - G) + faults);
                if (i > 0) check.accept(Math.abs(r.ends[0] - line.get(i - 1).ends[1]) <= 1, "meets the stretch before it");
            }
            check.accept(tunnel > 40 && tunnel < 85, "through the hill: " + tunnel + " blocks of tunnel");
            check.accept(level.getBlockState(new BlockPos(gx + 140, G + 25, gz - 36)).is(net.minecraft.world.level.block.Blocks.STONE), "the hill still stands over it");
            int lanterns = 0;
            for (int x = gx + 100; x <= gx + 180; x++) for (int z = gz - 39; z <= gz - 32; z++) for (int h = 0; h <= 10; h++) {
                var bs = level.getBlockState(new BlockPos(x, G + h, z));
                if (bs.is(net.minecraft.world.level.block.Blocks.LANTERN)) lanterns++;
            }
            check.accept(lanterns >= 3, "lanterns " + lanterns);
            TownData.get(s).state(t2.id()).stockpile.clear();
            TownData.get(s).state(t.id()).stockpile.put("minecraft:oak_log", 500);
            dev.octocraft.logistics.LogisticsService.invalidate();
            dev.octocraft.logistics.LogisticsService.handle(p, dev.octocraft.logistics.LogisticsService.Op.ADD_LINE,
                    t.id().toString(), t2.id().toString(), "minecraft:oak_log|wagon", 64, 0);
            p.teleportTo(level, gx + 92, G + 5, gz - 35.5, -90f, 4f);
        })));
        st.add(step(100, (mc, s) -> shot(mc, "oc_roadworks_portal")));
        st.add(step(110, (mc, s) -> s.execute(() -> {
            ServerLevel level = s.overworld();
            int gx = at.getX(), gz = at.getZ(), G = g[0], fluid = 0;       // after a while for the water and lava to run
            for (int x = gx + 100; x <= gx + 180; x++) for (int z = gz - 37; z <= gz - 34; z++) for (int h = 1; h <= 4; h++)
                if (!level.getFluidState(new BlockPos(x, G + h, z)).isEmpty()) fluid++;
            check.accept(fluid == 0, "no water or lava in the tunnel (" + fluid + ")");
            player(s).teleportTo(level, gx + 112, G + 2, gz - 35, -90f, 2f);
        })));
        st.add(step(150, (mc, s) -> shot(mc, "oc_roadworks_tunnel")));
        for (int k = 0; k < 230; k++)
            st.add(step(160 + k * 10, (mc, s) -> s.execute(() -> {
                int gx = at.getX(), G = g[0];
                var p = player(s);
                for (var v : s.overworld().getEntitiesOfClass(dev.octocraft.vehicle.VehicleEntity.class, new net.minecraft.world.phys.AABB(gx + 106, G - 10, at.getZ() - 60, gx + 174, G + 60, at.getZ() - 12))) {
                    if (!seen[0]) log(String.format("roadworks: wagon in the hill at %.0f, %.1f over the ground", v.getX() - gx, v.getY() - G));
                    seen[0] = true;
                    if (v.getY() - G > 10) seen[1] = true;
                }
            })));
        st.add(step(2480, (mc, s) -> s.execute(() -> {
            var w = dev.octocraft.world.OctoWorldData.get(s).state;
            log("roadworks: line " + w.supplyLines.stream().map(l -> l.status).toList());
            check.accept(seen[0] && !seen[1], "wagons drive through the tunnel (seen " + seen[0] + ", on top of the hill " + seen[1] + ")");
            player(s).teleportTo(s.overworld(), at.getX() - 34, g[0] + 26, at.getZ() + 44, -40f, 22f);
        })));
        st.add(step(2560, (mc, s) -> {
            shot(mc, "oc_roadworks_viaduct");
            pass("roadworks", ok[0], "viaduct, railway viaduct, tunnel, joints, refusal, cost, save, wagons");
        }));
        return st;
    }

    /**
     * settlership: a spot picked on the world map goes into the settlers' form; settlers are sent to a far, unloaded
     * spot; a party crossing the sea has a real ship with people on deck that moves along the lane; one killed aboard
     * is one fewer; sunk, she takes the supplies and half the people, the rest are back home; a landed party founds.
     */
    private static List<Step> settlerShipSteps() {
        List<Step> st = new ArrayList<>();
        BlockPos at = new BlockPos(152000, 0, 0);
        boolean[] ok = {true};
        var check = checker("settlership", ok);
        java.util.UUID[] id = new java.util.UUID[1];
        double[] was = new double[2];
        int[] pop = new int[1];
        java.util.function.Function<MinecraftServer, dev.octocraft.world.SettlerConvoy> mine = s -> dev.octocraft.world.OctoWorldData.get(s).state.convoys
                .stream().filter(c -> c.id().equals(id[0])).findFirst().orElse(null);
        st.add(step(0, (mc, s) -> s.execute(() -> {
            ServerPlayer p = player(s);
            command(s, "gamemode creative");
            var w = dev.octocraft.world.OctoWorldData.get(s).state;
            if (w.nationOf(p.getUUID()) == null) dev.octocraft.world.TerritoryService.createNation(p, "Ship Test", 0x335577, "british");
            foundTestTown(s, at, "british", "Auswanderstadt");
            ServerLevel level = s.overworld();
            int gx = ground.getX(), gz = ground.getZ(), G = ground.getY();
            for (int x = gx + 70; x <= gx + 330; x++) for (int z = gz - 25; z <= gz + 25; z++) for (int y = G - 1; y <= G; y++)
                level.setBlock(new BlockPos(x, y, z), net.minecraft.world.level.block.Blocks.WATER.defaultBlockState(), 2);
            TownState sa = TownData.get(s).state(townNamed(s, "Auswanderstadt").id());
            sa.population = 60;
            for (String i : List.of("minecraft:oak_log", "minecraft:cobblestone", "minecraft:bread")) sa.stockpile.put(i, 400);
            TownService.recompute(sa);
            TownService.sync(s, townNamed(s, "Auswanderstadt"), sa);
        })));
        // the map: Map… on the form, a click, and the form is back with the spot
        st.add(step(40, (mc, s) -> {
            var form = new SendSettlersScreen(null, ClientTowns.towns().stream().filter(t -> t.name().equals("Auswanderstadt")).findFirst().orElseThrow().id());
            mc.setScreen(form);
            for (var c : form.children()) if (c instanceof net.minecraft.client.gui.components.Button b && b.getMessage().getString().startsWith("Map")) { b.onPress(); break; }
            check.accept(mc.screen instanceof dev.octocraft.client.worldmap.WorldMapScreen, "the Map button opens the world map");
        }));
        st.add(step(60, (mc, s) -> shot(mc, "oc_settlers_pick")));
        st.add(step(70, (mc, s) -> {
            if (mc.screen instanceof dev.octocraft.client.worldmap.WorldMapScreen m) m.choose(at.getX() - 900.5, at.getZ() + 1300.5);
            boolean back = mc.screen instanceof SendSettlersScreen;
            String boxes = back ? mc.screen.children().stream().filter(c -> c instanceof net.minecraft.client.gui.components.EditBox)
                    .map(c -> ((net.minecraft.client.gui.components.EditBox) c).getValue()).toList().toString() : "";
            check.accept(back && boxes.contains("" + (at.getX() - 901)) && boxes.contains("" + (at.getZ() + 1300)), "the spot is in the form " + boxes);
        }));
        st.add(step(80, (mc, s) -> shot(mc, "oc_settlers_form")));
        st.add(step(90, (mc, s) -> {
            mc.setScreen(null);
            s.execute(() -> {
                ServerPlayer p = player(s);
                ServerLevel level = s.overworld();
                var w = dev.octocraft.world.OctoWorldData.get(s).state;
                TownRecord a = townNamed(s, "Auswanderstadt");
                int x = at.getX() - 901, z = at.getZ() + 1300;
                check.accept(!level.hasChunk(x >> 4, z >> 4), "the spot isn't loaded");
                var e = dev.octocraft.world.SettlementService.sendSettlers(p, a.id().toString(), 10, x, z, "Fernweh");
                var c = w.convoys.stream().filter(v -> v.name().equals("Fernweh")).findFirst().orElse(null);
                check.accept(e == null && c != null, "sent to it: " + (e == null ? "on their way" : e.getString()));
                if (c == null) return;
                int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
                check.accept(c.site().getY() == top, "its height is the ground's: " + c.site().getY() + " and " + top);
                // the same party, by sea
                long now = level.getGameTime();
                int gx = at.getX(), gz = at.getZ();
                long[] path = {dev.octocraft.world.Route.pack(gx, gz), dev.octocraft.world.Route.pack(gx + 75, gz), dev.octocraft.world.Route.pack(gx + 200, gz + 5),
                        dev.octocraft.world.Route.pack(gx + 325, gz), dev.octocraft.world.Route.pack(gx + 420, gz)};
                double whole = dev.octocraft.world.SettlerConvoy.seconds(path, 1, 3);
                long dep = now - Math.round(80 / dev.octocraft.world.SettlementService.CONVOY_BLOCKS_PER_SECOND * 20);
                var v = new dev.octocraft.world.SettlerConvoy(c.id(), c.nation(), c.sourceTown(), c.from(), new BlockPos(gx + 420, top, gz), c.facing(),
                        c.style(), "Uebersee", c.settlers(), c.supplies(), dep, dep + Math.round(whole * 20), path, 1, 3);
                id[0] = v.id();
                w.convoys.set(w.convoys.indexOf(c), v);
                p.teleportTo(level, gx + 90, ground.getY() + 14, gz - 42, -25f, 12f);
            });
        }));
        st.add(step(130, (mc, s) -> s.execute(() -> {
            var v = dev.octocraft.vehicle.SettlerShips.of(id[0]);
            check.accept(v != null && v.model().equals("ship_clipper") && !v.getPassengers().isEmpty(), "a clipper at sea with people on deck: "
                    + (v == null ? "no ship" : v.getPassengers().size() + " on deck, design " + v.skin()));
            if (v != null) { was[0] = v.getX(); was[1] = v.getY(); }
        })));
        st.add(step(140, (mc, s) -> shot(mc, "oc_settlers_ship")));
        st.add(step(230, (mc, s) -> s.execute(() -> {
            ServerLevel level = s.overworld();
            var v = dev.octocraft.vehicle.SettlerShips.of(id[0]);
            if (v == null) { check.accept(false, "the ship is gone"); return; }
            double gone = v.getX() - was[0];
            check.accept(gone > 5 && gone < 60 && Math.abs(v.getY() - was[1]) < 0.5, String.format("she sails: %.1f blocks on in 5 s, afloat at %.2f", gone, v.getY()));
            int before = mine.apply(s).settlers();
            var one = v.getPassengers().getFirst();
            one.hurt(level.damageSources().playerAttack(player(s)), 1000);
            check.accept(mine.apply(s) != null && mine.apply(s).settlers() == before - 1, "one killed aboard: " + before + " to " + mine.apply(s).settlers());
            TownRecord a = townNamed(s, "Auswanderstadt");
            pop[0] = TownData.get(s).state(a.id()).population;
            int aboard = mine.apply(s).settlers();
            dev.octocraft.vehicle.Convoys.destroy(level, v);
            check.accept(mine.apply(s) == null && v.wrecked(), "sunk: the party is off the map");
            int now = TownData.get(s).state(a.id()).population;
            check.accept(now - pop[0] == aboard / 2, "half are back home: " + (now - pop[0]) + " of " + aboard);
        })));
        st.add(step(250, (mc, s) -> shot(mc, "oc_settlers_sunk")));
        st.add(step(260, (mc, s) -> s.execute(() -> {                    // another crossing, nearly there: lands and founds
            ServerLevel level = s.overworld();
            var w = dev.octocraft.world.OctoWorldData.get(s).state;
            TownRecord a = townNamed(s, "Auswanderstadt");
            int gx = at.getX(), gz = at.getZ();
            long now = level.getGameTime();
            long[] path = {dev.octocraft.world.Route.pack(gx, gz), dev.octocraft.world.Route.pack(gx + 75, gz), dev.octocraft.world.Route.pack(gx + 325, gz), dev.octocraft.world.Route.pack(gx + 420, gz)};
            level.getChunk((gx + 420) >> 4, gz >> 4);
            BlockPos site = new BlockPos(gx + 420, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, gx + 420, gz), gz);
            w.convoys.add(new dev.octocraft.world.SettlerConvoy(java.util.UUID.randomUUID(), a.nation(), a.id(), a.centre(), site, 0, "british", "Neuland", 9,
                    java.util.Map.of(), now - 2000, now + 100, path, 1, 2));
        })));
        st.add(step(420, (mc, s) -> s.execute(() -> {
            TownRecord t = townNamed(s, "Neuland");
            check.accept(t != null && TownData.get(s).state(t.id()).population == 9, "the next party landed and founded Neuland");
            pass("settlership", ok[0], "picked on the map, sent to unloaded land, a real ship that sails and can be sunk; landing founds");
        })));
        return st;
    }

    // ---------------------------------------------------------------- 0.3 logistics: several goods, terminals, riding, settlers

    /**
     * 0.3 playtest logistics (C4-C6, C20, C5, C28, C34): a wagon line carrying three kinds of goods from the second of
     * two depots; old saves' single-item line and on/off auto-supply load; a depot's allow-list; auto-supply consent
     * between allies; riding along on a wagon and being set down when it goes; settlers sent in any number.
     */
    private static List<Step> supply03Steps() {
        List<Step> st = new ArrayList<>();
        BlockPos at = new BlockPos(170000, 0, 0), at2 = new BlockPos(170220, 0, 0), at3 = new BlockPos(170000, 0, 300);
        int[] depot = new int[2];
        st.add(step(0, (mc, s) -> s.execute(() -> {
            ServerPlayer p = player(s);
            command(s, "gamemode creative");
            var w = dev.octocraft.world.OctoWorldData.get(s).state;
            if (w.nationOf(p.getUUID()) == null) dev.octocraft.world.TerritoryService.createNation(p, "Supply Test", 0x556677, "german");
            foundTestTown(s, at2, "german", "Zielstadt");
            foundTestTown(s, at, "german", "Lagerstadt");
            ServerLevel level = s.overworld();
            int gx = ground.getX(), gz = ground.getZ();
            TownRecord a = townNamed(s, "Lagerstadt"), b = townNamed(s, "Zielstadt");
            depot[0] = placeAt(s, a, "supply_depot", gx - 20, gz - 22);
            depot[1] = placeAt(s, a, "supply_depot", gx + 20, gz - 22);
            log("supply03: depots in Lagerstadt " + depot[0] + " " + depot[1] + ", Zielstadt " + placeAt(s, b, "supply_depot", at2.getX() - 20, gz - 22));
            for (TownState ts : TownData.get(s).all())
                for (PlacedBuilding pb : ts.buildings) if (!pb.complete) BuildingTypes.get(pb.type).ifPresent(e -> TownService.finishSite(level, pb, e));
            TownState sa = TownData.get(s).state(a.id());
            sa.stockpile.put("minecraft:oak_log", 500);
            sa.stockpile.put("minecraft:cobblestone", 300);
            sa.stockpile.put("minecraft:iron_ingot", 60);
            TownData.get(s).state(b.id()).stockpile.clear();
            List<Long> pts = List.of(dev.octocraft.world.Route.pack(gx - 40, gz - 36), dev.octocraft.world.Route.pack(at2.getX() + 20, gz - 36));
            log("supply03: world road " + dev.octocraft.world.RouteService.build(p, "gravel_road", 3, pts));
            for (TownState ts : TownData.get(s).all()) for (var r : ts.roads) if (!r.complete) TownService.finishRoad(level, r);
            dev.octocraft.logistics.LogisticsService.invalidate();
            // one line, three kinds of goods, from the second depot (C6, C4); a train can't leave from a depot (refused)
            dev.octocraft.logistics.LogisticsService.handle(p, dev.octocraft.logistics.LogisticsService.Op.ADD_LINE, a.id().toString(), b.id().toString(),
                    "minecraft:oak_log=200,minecraft:cobblestone=150,minecraft:iron_ingot=40|wagon|" + depot[1], 1, 0);
            dev.octocraft.logistics.LogisticsService.handle(p, dev.octocraft.logistics.LogisticsService.Op.ADD_LINE, a.id().toString(), b.id().toString(),
                    "minecraft:oak_log|train|" + depot[1], 50, 1);
            log("supply03: lines " + w.supplyLines.stream().map(l -> l.items + " by " + l.carrier + " from " + l.terminal).toList());
            // a line saved before 0.3 (one item) and a town saved with auto-supply off
            var old = new net.minecraft.nbt.CompoundTag();
            old.putInt("id", 99); old.putUUID("nation", w.nationOf(p.getUUID()).id); old.putUUID("from", a.id()); old.putUUID("to", b.id());
            old.putString("item", "minecraft:bread"); old.putBoolean("keep", false); old.putInt("amount", 64); old.putString("carrier", "auto");
            old.putLong("day", 3); old.putInt("sent", 20);
            var ol = dev.octocraft.world.SupplyLine.fromTag(old);
            log("supply03: old line loads as " + ol.items + " sent " + ol.sentToday + " terminal " + ol.terminal + " -> saved again "
                    + dev.octocraft.world.SupplyLine.fromTag(ol.toTag()).items);
            var tt = sa.save();
            tt.remove("autoSupply");
            tt.putBoolean("noAutoSupply", true);
            log("supply03: old town with auto-supply off loads as mode " + TownState.load(tt).autoSupply + " (0 = off); on: "
                    + TownState.load(sa.save()).autoSupply);
            // a depot that holds only bread (C20)
            PlacedBuilding d0 = sa.building(depot[0]).orElse(null);
            if (d0 != null) {
                d0.only.add("minecraft:bread");
                log("supply03: depot holding only bread: targets " + dev.octocraft.logistics.Sites.targets(d0));
                d0.only.clear();
                log("supply03: depot holding everything: targets " + dev.octocraft.logistics.Sites.targets(d0));
            }
            // auto-supply consent: an ally's town gives only when it is open to allies itself (C5)
            foundTestTown(s, at3, "german", "Bundesdorf");
            TownRecord c = townNamed(s, "Bundesdorf");
            var ally = new dev.octocraft.world.Nation(java.util.UUID.randomUUID(), "Supply Ally", 0x30A050, java.util.UUID.randomUUID());
            ally.culture = "german";
            w.nations.put(ally.id, ally);
            w.setRelation(w.nationOf(p.getUUID()).id, ally.id, dev.octocraft.world.Relation.ALLIANCE);
            OctoWorld.get(s).setNation(s, c, ally.id);
            c = townNamed(s, "Bundesdorf");
            a = townNamed(s, "Lagerstadt");
            TownState sc = TownData.get(s).state(c.id());
            StringBuilder cs = new StringBuilder("supply03: ally town gives to Lagerstadt (asker mode / ally mode):");
            for (int mine : new int[] {1, 2}) for (int theirs : new int[] {0, 1, 2}) {
                sa.autoSupply = mine;
                sc.autoSupply = theirs;
                cs.append(' ').append(mine).append('/').append(theirs).append('=').append(dev.octocraft.logistics.LogisticsService.autoSource(w, a, sa, c, sc));
            }
            log(cs + " (only 2/2 true) ; own town always: " + dev.octocraft.logistics.LogisticsService.autoSource(w, a, sa, b, TownData.get(s).state(b.id())));
            sa.autoSupply = TownState.AUTO_DOMESTIC;
            p.teleportTo(level, gx + 20, ground.getY() + 14, gz - 60, 0f, 30f);
        })));
        st.add(step(300, (mc, s) -> s.execute(() -> {
            var w = dev.octocraft.world.OctoWorldData.get(s).state;
            log("supply03: line status " + w.supplyLines.stream().map(l -> l.id + ": " + l.status).toList());
            for (var f : w.freight)
                log("supply03: freight " + f.carrier + " x" + f.vehicles + " from depot " + f.depot + " (wanted " + depot[1] + ") cargo " + f.cargo
                        + (f.consist.isEmpty() ? "" : " consist " + f.consist));
            log("supply03: mixed train " + dev.octocraft.rail.Consist.of(new java.util.LinkedHashMap<>(java.util.Map.of(
                    "minecraft:coal", 2000, "minecraft:oak_log", 900, "minecraft:cobblestone", 400))));
        })));
        st.add(step(320, (mc, s) -> shot(mc, "oc_supply03_depot")));
        // ride along on a wagon (C34), then the wagon goes: set down on the ground
        st.add(step(500, (mc, s) -> s.execute(() -> {
            ServerPlayer p = player(s);
            p.setGameMode(GameType.SURVIVAL);
            var v = s.overworld().getEntitiesOfClass(dev.octocraft.vehicle.VehicleEntity.class, p.getBoundingBox().inflate(200),
                    x -> !x.driven() && !x.ship()).stream().findFirst().orElse(null);
            if (v == null) { log("supply03: ride: no wagon near"); return; }
            p.teleportTo(s.overworld(), v.getX() + 2, v.getY() + 1, v.getZ(), 0f, 20f);
            var r = v.interact(p, net.minecraft.world.InteractionHand.MAIN_HAND);
            log("supply03: ride: " + r + " riding " + (p.getVehicle() == v) + " seat " + v.seatOf(p) + " of " + v.size().seats().length
                    + " passengers " + v.getPassengers().size());
        })));
        st.add(step(560, (mc, s) -> shot(mc, "oc_supply03_riding")));
        st.add(step(600, (mc, s) -> s.execute(() -> {
            ServerPlayer p = player(s);
            if (!(p.getVehicle() instanceof dev.octocraft.vehicle.VehicleEntity v)) { log("supply03: ride: not aboard at 600"); return; }
            v.discard();                                                // the trip is over
            BlockPos below = p.blockPosition().below();
            log("supply03: set down: passenger " + p.isPassenger() + " at " + p.blockPosition().toShortString() + " on "
                    + s.overworld().getBlockState(below).getBlock() + " in water " + p.isInWater());
            p.setGameMode(GameType.CREATIVE);
        })));
        // settlers: N from a chosen town (C28); too few and too many refused
        st.add(step(640, (mc, s) -> s.execute(() -> {
            ServerPlayer p = player(s);
            var w = dev.octocraft.world.OctoWorldData.get(s).state;
            TownRecord a = townNamed(s, "Lagerstadt");
            TownState sa = TownData.get(s).state(a.id());
            sa.population = 14;
            sa.stockpile.merge("minecraft:bread", 200, Integer::sum);
            int sx = at.getX() - 300, sz = at.getZ();
            var e1 = dev.octocraft.world.SettlementService.sendSettlers(p, a.id().toString(), 2, sx, sz, "Klein");
            var e2 = dev.octocraft.world.SettlementService.sendSettlers(p, a.id().toString(), 12, sx, sz, "Gross");
            var e3 = dev.octocraft.world.SettlementService.sendSettlers(p, a.id().toString(), 6, sx, sz, "Neudorf");
            log("supply03: settlers 2 -> " + (e1 == null ? "sent" : e1.getString()) + "; 12 -> " + (e2 == null ? "sent" : e2.getString())
                    + "; 6 -> " + (e3 == null ? "sent" : e3.getString()) + "; Lagerstadt now " + sa.population + " people");
            for (int i = 0; i < w.convoys.size(); i++) {
                var v = w.convoys.get(i);
                log("supply03: convoy " + v.name() + " " + v.settlers() + " settlers supplies " + v.supplies() + " by sea " + v.bySea()
                        + " path " + v.path().length);
                long now = s.overworld().getGameTime();                 // hurry them there
                w.convoys.set(i, new dev.octocraft.world.SettlerConvoy(v.id(), v.nation(), v.sourceTown(), v.from(), v.site(), v.facing(), v.style(),
                        v.name(), v.settlers(), v.supplies(), now, now + 60, v.path(), v.seaFrom(), v.seaTo(), v.transfer()));
            }
        })));
        st.add(step(760, (mc, s) -> s.execute(() -> {
            var t = OctoWorld.get(s).towns().stream().filter(x -> x.name().equals("Neudorf")).findFirst().orElse(null);
            log("supply03: Neudorf " + (t == null ? "not founded" : "founded, " + TownData.get(s).state(t.id()).population + " people (6 sent)"));
        })));
        return st;
    }

    // ---------------------------------------------------------------- houses: men at the windows of a house, grenades

    private static java.util.UUID houseBlue, houseRed;

    private static void houseLog(MinecraftServer s, String when, double X, double Z) {
        var w = dev.octocraft.world.OctoWorldData.get(s).state;
        ServerLevel level = s.overworld();
        StringBuilder b = new StringBuilder("houses: " + when + ":");
        for (var d : w.divisions) {
            if (!d.id.equals(houseBlue) && !d.id.equals(houseRed)) continue;
            var live = dev.octocraft.war.Soldiers.of(d.id);
            long indoors = live.stream().filter(x -> !level.canSeeSky(x.blockPosition().above())).count();
            long windows = live.stream().filter(dev.octocraft.war.SoldierEntity::atWindow).count();
            long roof = live.stream().filter(x -> x.getY() > -57 && Math.abs(x.getX() - X) < 4 && Math.abs(x.getZ() - Z) < 6).count();
            double near = live.stream().mapToDouble(x -> Math.hypot(x.getX() - X, x.getZ() - Z)).min().orElse(-1);
            int thrown = live.stream().mapToInt(x -> x.thrown).sum();
            b.append(String.format(" {%s men %d soldiers %d indoors %d at windows %d on the roof %d nearest the house %.0f grenades %d thrown %d org %.1f status %s}",
                    d.name, d.men, live.size(), indoors, windows, roof, near, d.grenades, thrown, d.org, d.status));
        }
        int glass = 0;
        for (int y = -60; y <= -57; y++) for (int z = (int) Z - 5; z <= Z + 5; z++)
            if (level.getBlockState(new BlockPos((int) X + 3, y, z)).is(net.minecraft.world.level.block.Blocks.GLASS_PANE)) glass++;
        long live = 0;
        b.append(" | east panes left ").append(glass).append(" grenades in the air ").append(live);
        log(b.toString());
        for (var d : w.divisions)
            if (d.id.equals(houseBlue) && (when.startsWith("placed") || when.startsWith("8 ") || when.startsWith("13 ")))
                for (var m : dev.octocraft.war.Soldiers.of(d.id)) if (m.atWindow()) log("houses:   blue " + m.slotTag() + " " + m.debug());
    }

    private static List<Step> houseSteps() {
        List<Step> st = new ArrayList<>();
        double X = 130000, Z = 130000;
        String[] inf = {"light_infantry", "light_infantry", "light_infantry", "light_infantry", "light_infantry", "light_infantry", "light_infantry", "light_infantry"};
        st.add(step(0, (mc, s) -> s.execute(() -> {
            command(s, "gamemode creative");
            command(s, "time set noon");
            command(s, "difficulty normal");
            player(s).teleportTo(s.overworld(), X - 30, -45, Z - 40, -40, 25);
        })));
        st.add(step(30, (mc, s) -> s.execute(() -> {
            int x0 = (int) X - 3, x1 = (int) X + 3, z0 = (int) Z - 5, z1 = (int) Z + 5;
            // a stone house: four walls, a roof, glass-paned windows all round and a door at the back (west)
            command(s, "fill " + x0 + " -60 " + z0 + " " + x1 + " -56 " + z1 + " stone_bricks hollow");
            command(s, "fill " + (x0 + 1) + " -60 " + (z0 + 1) + " " + (x1 - 1) + " -57 " + (z1 - 1) + " air");
            for (int z : new int[] {z0 + 2, (int) Z, z1 - 2}) {
                command(s, "fill " + x1 + " -59 " + (z - 1) + " " + x1 + " -58 " + z + " glass_pane");
                command(s, "fill " + x0 + " -59 " + (z - 1) + " " + x0 + " -58 " + z + " glass_pane");
            }
            command(s, "fill " + (int) X + " -59 " + z0 + " " + (int) X + " -58 " + z0 + " glass_pane");
            command(s, "fill " + (int) X + " -59 " + z1 + " " + (int) X + " -58 " + z1 + " glass_pane");
            command(s, "setblock " + x0 + " -60 " + ((int) Z + 3) + " oak_door[facing=east,half=lower]");
            command(s, "setblock " + x0 + " -59 " + ((int) Z + 3) + " oak_door[facing=east,half=upper]");
            ServerPlayer p = player(s);
            var w = dev.octocraft.world.OctoWorldData.get(s).state;
            if (w.nationOf(p.getUUID()) == null) dev.octocraft.world.TerritoryService.createNation(p, "House Blue", 0x3B6FD9, "british");
            var blue = w.nationOf(p.getUUID());
            var red = new dev.octocraft.world.Nation(java.util.UUID.randomUUID(), "House Red", 0xC03030, java.util.UUID.randomUUID());
            red.culture = "german";
            w.nations.put(red.id, red);
            w.setRelation(blue.id, red.id, dev.octocraft.world.Relation.WAR);
            var b = fieldDiv(s, blue.id, "House Blue Inf", X - 2, Z, inf);
            var r = fieldDiv(s, red.id, "House Red Inf", X + 70, Z, inf);
            b.facing = -90;
            r.facing = 90;
            b.xp = 0.6;
            r.xp = 0.8;
            b.grenades = 12;
            r.grenades = 12;
            houseBlue = b.id;
            houseRed = r.id;
        })));
        st.add(step(120, (mc, s) -> s.execute(() -> houseLog(s, "placed", X, Z))));
        st.add(step(130, (mc, s) -> s.execute(() -> {
            ServerPlayer p = player(s);
            // red attacks the house; the player watches from the side
            var w = dev.octocraft.world.OctoWorldData.get(s).state;
            var red = w.divisions.stream().filter(d -> d.id.equals(houseRed)).findFirst().orElseThrow();
            red.order = dev.octocraft.war.Order.hold();
            p.teleportTo(s.overworld(), X + 12, -57, Z + 16, 145, 8);    // south-east of the house, its east wall in view
        })));
        st.add(step(140, (mc, s) -> s.execute(() -> {
            // the attack, as the red side's leader would order it
            var w = dev.octocraft.world.OctoWorldData.get(s).state;
            var red = w.divisions.stream().filter(d -> d.id.equals(houseRed)).findFirst().orElseThrow();
            var o = new dev.octocraft.war.Order(dev.octocraft.war.Order.Type.ATTACK);
            o.points.add(new double[] {X, Z});
            red.order = o;
        })));
        for (int t = 200; t <= 1600; t += 100) {
            final int tt = t;
            st.add(step(t, (mc, s) -> s.execute(() -> houseLog(s, (tt - 140) / 20 + " s into the attack", X, Z))));
        }
        st.add(step(400, (mc, s) -> shot(mc, "oc_houses_attack")));
        st.add(step(700, (mc, s) -> shot(mc, "oc_houses_attack2")));
        st.add(step(705, (mc, s) -> s.execute(() -> player(s).teleportTo(s.overworld(), X - 2, -60, Z - 4, -60, 5))));   // inside, by the back wall
        st.add(step(730, (mc, s) -> shot(mc, "oc_houses_inside")));
        st.add(step(735, (mc, s) -> s.execute(() -> player(s).teleportTo(s.overworld(), X + 12, -57, Z + 16, 145, 8))));
        return st;
    }

    // ---------------------------------------------------------------- dogfight: shown wings fight for real



    // ---------------------------------------------------------------- pathing: a division's vehicles drive round a wall

    private static java.util.UUID pathDiv;

    private static void pathLog(MinecraftServer s, String when, double X, double Z) {
        var w = dev.octocraft.world.OctoWorldData.get(s).state;
        StringBuilder b = new StringBuilder("pathing: " + when + ":");
        for (var d : w.divisions) if (d.id.equals(pathDiv)) b.append(String.format(" div at %.0f,%.0f %s mounted %s |", d.x, d.z, d.status, d.mounted));
        int inWall = 0;
        for (var e : s.overworld().getAllEntities())
            if (e instanceof dev.octocraft.vehicle.VehicleEntity v && Math.abs(v.getZ() - Z) < 120 && Math.abs(v.getX() - X - 100) < 220) {
                boolean ai = v.aiDriving();
                b.append(String.format(" [%s %.0f,%.0f,%.0f v%.2f ai %s path %d%s]", v.model().replaceAll("_.*", ""), v.getX(), v.getY(), v.getZ(), v.speed(),
                        ai, ai ? v.ai().path().size() : 0, ai && v.ai().noWay ? " NO WAY" : ""));
                if (Math.abs(v.getX() - (X + 50)) < 1.6 && v.getZ() < Z + 29 && v.getZ() > Z - 41) inWall++;
            }
        b.append(" | in the wall ").append(inWall);
        log(b.toString());
    }

    // ---------------------------------------------------------------- fleets burn coal: home to coal when short, coaling at sea

    private static void coalLog(MinecraftServer s, String when) {
        var w = dev.octocraft.world.OctoWorldData.get(s).state;
        for (var f : w.fleets) {
            StringBuilder b = new StringBuilder();
            for (var sh : f.ships) b.append(String.format(" %s=%.0f", sh.cls.item, sh.coal));
            log(String.format("coal: %s %s at %.0f,%.0f %s/%s resume %s share %.0f%% range %.0f spare %d dead %s |%s", when, f.name, f.x, f.z,
                    f.mission, f.status, f.resume, f.coalShare() * 100, f.range(), f.spareCoal(), f.deadInWater(), b));
        }
        var town = OctoWorld.get(s).towns().stream().filter(t -> t.name().equals("Coalport")).findFirst();
        town.ifPresent(t -> log("coal: " + when + " Coalport coal in stock " + TownData.get(s).state(t.id()).stockpile.getOrDefault("minecraft:coal", 0)));
    }

    private static List<Step> coalSteps() {
        List<Step> st = new ArrayList<>();
        int X = 190000, Z = 190000;
        st.add(step(0, (mc, s) -> s.execute(() -> {
            ServerPlayer p = player(s);
            var w = dev.octocraft.world.OctoWorldData.get(s).state;
            if (w.nationOf(p.getUUID()) == null) dev.octocraft.world.TerritoryService.createNation(p, "Coal Blue", 0x3B6FD9, "british");
            foundTestTown(s, new BlockPos(X, 0, Z), "british", "Coalport");
            dev.octocraft.war.navy.Fleets.TEST_COAST = X + 300;
        })));
        st.add(step(40, (mc, s) -> s.execute(() -> {
            ServerPlayer p = player(s);
            var w = dev.octocraft.world.OctoWorldData.get(s).state;
            TownRecord town = OctoWorld.get(s).towns().stream().filter(t -> t.name().equals("Coalport")).findFirst().orElseThrow();
            TownState ts = TownData.get(s).state(town.id());
            ts.stockpile.put("minecraft:coal", 8000);
            // a fleet in port with empty bunkers (as laid-up ships come out): it coals at the quay before it sails
            var f = navyFleet(s, w.nationOf(p.getUUID()).id, "Coal Fleet", town.centre().getX() + 0.5, town.centre().getZ() + 0.5,
                    dev.octocraft.war.navy.ShipClass.MAN_OF_WAR, dev.octocraft.war.navy.ShipClass.MAN_OF_WAR,
                    dev.octocraft.war.navy.ShipClass.MAN_OF_WAR, dev.octocraft.war.navy.ShipClass.CLIPPER);
            f.home = town.id();
            f.mission = dev.octocraft.war.navy.Fleet.Mission.HOLD;
            f.status = dev.octocraft.war.navy.Fleet.Status.IN_PORT;
            for (var sh : f.ships) sh.coal = 0;
            coalLog(s, "formed");
            // a fleet lying stopped without coal, and landing ships with coal in their holds sent alongside
            var dead = navyFleet(s, w.nationOf(p.getUUID()).id, "Stranded", X - 900, Z + 400, dev.octocraft.war.navy.ShipClass.MAN_OF_WAR);
            dead.home = town.id();
            dead.ships.getFirst().coal = 0;
            dead.mission = dev.octocraft.war.navy.Fleet.Mission.RETURN;
            var oiler = navyFleet(s, w.nationOf(p.getUUID()).id, "Coal Train", X - 700, Z + 400, dev.octocraft.war.navy.ShipClass.CLIPPER, dev.octocraft.war.navy.ShipClass.CLIPPER);
            oiler.stores.put(dev.octocraft.war.navy.Fleet.COAL, 2000);
            oiler.home = town.id();
            dev.octocraft.war.navy.Fleets.command(p, dev.octocraft.war.navy.Fleets.Op.MISSION.ordinal(), List.of(oiler.id.toString()), List.of((double) X - 900, (double) Z + 400), "MOVE", false);
        })));
        st.add(step(1000, (mc, s) -> s.execute(() -> {
            coalLog(s, "coaled");
            var w = dev.octocraft.world.OctoWorldData.get(s).state;
            var f = w.fleets.stream().filter(x -> x.name.equals("Coal Fleet")).findFirst().orElseThrow();
            dev.octocraft.war.navy.Fleets.command(player(s), dev.octocraft.war.navy.Fleets.Op.MISSION.ordinal(), List.of(f.id.toString()), List.of((double) X - 4000, (double) Z), "MOVE", false);
        })));
        st.add(step(1200, (mc, s) -> s.execute(() -> {
            coalLog(s, "10 s out");
            // run the fleet down: a little coal left in every bunker and a little in the holds
            for (var f : dev.octocraft.world.OctoWorldData.get(s).state.fleets) {
                if (!f.name.equals("Coal Fleet")) continue;
                for (var sh : f.ships) sh.coal = sh.cls.burn() * 0.45;
                f.stores.put(dev.octocraft.war.navy.Fleet.COAL, 60);
            }
            coalLog(s, "run down");
        })));
        for (int t = 100; t <= 5200; t += 100) {
            if (t == 1000 || t == 1200) continue;
            final int tt = t;
            st.add(step(t, (mc, s) -> s.execute(() -> coalLog(s, (tt / 20) + " s"))));
        }
        st.add(step(5220, (mc, s) -> s.execute(() -> {
            ServerPlayer p = player(s);
            var w = dev.octocraft.world.OctoWorldData.get(s).state;
            var f = w.fleets.stream().filter(x -> x.name.equals("Coal Fleet")).findFirst().orElseThrow();
            // laid up: the bunkers' coal goes ashore with the ships
            f.mission = dev.octocraft.war.navy.Fleet.Mission.RETURN;
            f.status = dev.octocraft.war.navy.Fleet.Status.IN_PORT;
            double x = f.x, z = f.z;
            var home = OctoWorld.get(s).town(f.home).orElseThrow().centre();
            f.x = home.getX() + 0.5; f.z = home.getZ() + 0.5;
            coalLog(s, "before lay-up");
            dev.octocraft.war.navy.Fleets.command(p, dev.octocraft.war.navy.Fleets.Op.DISBAND.ordinal(), List.of(f.id.toString()), List.of(), "", false);
            coalLog(s, "laid up");
            dev.octocraft.war.navy.Fleets.TEST_COAST = Double.NaN;
        })));
        return st;
    }

    // ---------------------------------------------------------------- carriers and blockades: ports by real water

    /** a sea west of the town: grass and dirt from 25 to 220 blocks out are flooded two deep */
    private static void seaWest(MinecraftServer s, BlockPos centre) {
        ServerLevel level = s.overworld();
        var water = net.minecraft.world.level.block.Blocks.WATER.defaultBlockState();
        int n = 0;
        for (int x = centre.getX() - 220; x <= centre.getX() - 25; x++)
            for (int z = centre.getZ() - 110; z <= centre.getZ() + 110; z++) {
                level.getChunkAt(new BlockPos(x, 0, z));
                int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z) - 1;
                for (int y = top; y >= top - 1; y--) {
                    BlockPos p = new BlockPos(x, y, z);
                    var b = level.getBlockState(p);
                    if (b.is(net.minecraft.world.level.block.Blocks.GRASS_BLOCK) || b.is(net.minecraft.world.level.block.Blocks.DIRT)) {
                        level.setBlock(p, water, 2);
                        n++;
                    }
                }
            }
        log("sea: flooded " + n + " blocks west of " + centre);
    }

    /** a city-tier test town with these buildings, finished on the spot */
    private static TownRecord testCity(MinecraftServer s, BlockPos at, String name, boolean sea, String... buildings) {
        foundTestTown(s, at, "british", name);
        TownRecord town = townNamed(s, name);
        OctoWorld.get(s).setTier(s, town, dev.octocraft.world.SettlementTier.CITY);
        town = townNamed(s, name);
        TownState ts = TownData.get(s).state(town.id());
        ts.tier = town.tier();
        if (sea) seaWest(s, town.centre());
        for (String b : buildings) log(name + ": " + b + " -> " + placeAnywhere(s, town, b));
        for (PlacedBuilding b : ts.buildings) {
            var e = BuildingTypes.get(b.type);
            if (e.isPresent() && !b.complete) TownService.finishSite(s.overworld(), b, e.get());
        }
        TownService.recompute(ts);
        return town;
    }

    private static void pass(String test, boolean ok, String what) {
        log(test + ": " + (ok ? "PASS " : "FAIL ") + what);
    }

    // ---------------------------------------------------------------- 0.3 tactical command (docs/TACTICS.md)

    private static BiConsumer<Boolean, String> checker(String test, boolean[] ok) {
        return (good, what) -> {
            log(test + ": " + (good ? "ok " : "WRONG ") + what);
            if (!good) ok[0] = false;
        };
    }

    private static final String LI = "light_infantry", CAV = "cavalry", HCAV = "heavy_cavalry", GUN = "artillery_company";
    private static final dev.octocraft.war.Field.Terrain PLAIN = dev.octocraft.war.Field.Terrain.PLAINS;

    private static String f2(double v) { return String.format("%.3f", v); }

    /** a's blow on b for a second (the strength b loses), 0 when a can't fire */
    private static double hitOn(dev.octocraft.war.Division a, dev.octocraft.war.Division b, long now) {
        var x = dev.octocraft.war.Field.exchange(a, b, true, PLAIN, PLAIN, now, 1);
        return x == null ? 0 : x.strength();
    }

    private static double orgOn(dev.octocraft.war.Division a, dev.octocraft.war.Division b, long now) {
        var x = dev.octocraft.war.Field.exchange(a, b, true, PLAIN, PLAIN, now, 1);
        return x == null ? 0 : x.org();
    }

    private static void faceTo(dev.octocraft.war.Division a, dev.octocraft.war.Division b) {
        a.facing = dev.octocraft.war.Field.yaw(b.x - a.x, b.z - a.z);
        a.faceHeld = true;
    }

    private static int fightingUnits(dev.octocraft.war.Division d) {
        int n = 0;
        for (String s : d.slots) { var u = dev.octocraft.war.UnitType.get(s); if (u != null && Drill.fighting(u)) n++; }
        return n;
    }

    /**
     * Detachments: the cavalry, the guns, one unit and half split off a division, the men and supplies shared out,
     * the staff rule (a division keeps one fighting unit), the most detachments, a detachment's detachment belongs to
     * the division, saved and loaded, rejoining (refused far off), a general's division's detachments stay in his
     * army and a player's have no general.
     */
    private static List<Step> detachSteps() {
        List<Step> st = new ArrayList<>();
        final int X = 900000;
        boolean[] ok = {true};
        var check = checker("detach", ok);
        st.add(step(0, (mc, s) -> s.execute(() -> {
            var w = dev.octocraft.world.OctoWorldData.get(s).state;
            var n = testNation(s, "Splitland", "british", 0x2266AA);
            n.treasury = 1000;
            long now = s.overworld().getGameTime();
            var p = fieldDiv(s, n.id, "Split Div", X, 0, LI, LI, LI, LI, CAV, CAV, GUN, "+hq");
            p.supply = 0.8; p.food = 0.6; p.equipment = 0.9;
            int men0 = p.men, units0 = fightingUnits(p);
            var r = Detachments.split(s, w, p, "ARM:HORSE", now);
            check.accept(r.error() == null && r.made() != null, "the cavalry detached: " + r.error());
            if (r.made() == null) { pass("detach", false, "no detachment made"); return; }
            var h = r.made();
            check.accept(h.men + p.men == men0, "the men are shared out: " + h.men + " + " + p.men + " = " + men0);
            check.accept(p.id.equals(h.parent) && h.name.contains("(horse)"), "a detachment of " + p.name + ": " + h.name);
            check.accept(h.slots.stream().filter(x -> !x.isEmpty()).allMatch(x -> x.equals(CAV)) && !p.slots.contains(CAV)
                    && p.slots.contains("hq"), "the cavalry went, the staff stayed: " + h.slots.stream().filter(x -> !x.isEmpty()).toList());
            check.accept(h.supply == p.supply && h.food == p.food && h.equipment == p.equipment, "supplies shared fairly (the same fill each)");
            check.accept(Drill.mix(h).has(Drill.Arm.HORSE) && !Drill.mix(h).has(Drill.Arm.FOOT) && h.orgMax() > 0,
                    "it is horse only, organisation " + Math.round(h.orgMax()));
            int slot = h.slots.indexOf(CAV);
            var sub = Detachments.split(s, w, h, "UNIT:" + slot, now);
            check.accept(sub.made() != null && p.id.equals(sub.made().parent), "a detachment's detachment belongs to the division: " + sub.error());
            var lone = Detachments.split(s, w, h, "ARM:HORSE", now);
            check.accept(lone.error() != null, "the staff rule: it keeps one fighting unit: " + lone.error());
            var g = Detachments.split(s, w, p, "ARM:GUNS", now);
            check.accept(g.made() != null && g.made().slots.contains(GUN), "the guns detached: " + g.error());
            var half = Detachments.split(s, w, p, "HALF", now);
            check.accept(half.made() != null && fightingUnits(p) >= fightingUnits(half.made()), "split in two, the larger half stays: "
                    + (half.made() == null ? half.error() : fightingUnits(p) + " / " + fightingUnits(half.made())));
            check.accept(Detachments.detachments(w, p.id).size() == Drill.MAX_DETACHMENTS, "four detachments");
            var fifth = Detachments.split(s, w, p, "UNIT:0", now);
            check.accept(fifth.error() != null && fifth.error().contains("at most"), "a fifth is refused: " + fifth.error());
            // saved and loaded
            var back = dev.octocraft.world.WorldSnapshot.fromTag(w.toTag());
            var hb = back.divisions.stream().filter(x -> x.id.equals(h.id)).findFirst().orElse(null);
            check.accept(hb != null && p.id.equals(hb.parent) && hb.horse == h.horse, "a detachment survives a save");
            // rejoining
            h.x = p.x + 500; h.z = p.z;
            String far = Detachments.merge(s, w, h);
            check.accept(far != null, "too far off to rejoin: " + far);
            for (var d : Detachments.detachments(w, p.id)) { d.x = p.x + 10; d.z = p.z; }
            for (var d : Detachments.detachments(w, p.id)) {
                String e = Detachments.merge(s, w, d);
                check.accept(e == null && !w.divisions.contains(d), d.name + " rejoined: " + e);
            }
            check.accept(p.men == men0 && fightingUnits(p) == units0 && p.slots.contains(CAV) && p.slots.contains(GUN),
                    "all back: " + p.men + " men, " + fightingUnits(p) + " units");
            check.accept(Math.abs(p.supply - 0.8) < 1e-6, "supply " + f2(p.supply));
            // a general's division keeps its detachments in his army; a player's has no general to take it over
            check.accept(dev.octocraft.war.Operations.raise(s, w, n, "Splitting Smith") == null, "a general raised");
            var gen = w.generals.getLast();
            dev.octocraft.war.Operations.assign(w, n, gen.id.toString(), p.id.toString());
            var gd = Detachments.split(s, w, p, "ARM:GUNS", now).made();
            check.accept(gd != null && gen.attached.contains(gd.id) && dev.octocraft.war.Operations.commander(w, gd.id) == gen,
                    "the general's detachment stays in his army");
            var own = fieldDiv(s, n.id, "Own Div", X, 400, LI, LI, CAV);
            var od = Detachments.split(s, w, own, "ARM:HORSE", now).made();
            check.accept(od != null && dev.octocraft.war.Operations.commander(w, od.id) == null, "a player's detachment has no general: nobody else commands it");
            pass("detach", ok[0], "split by arm, by unit and in two, staff rule, at most " + Drill.MAX_DETACHMENTS + ", saved, rejoined, generals");
        })));
        st.add(step(10, (mc, s) -> {}));
        return st;
    }

    /**
     * Formations: forming takes time and halts the men; a formed square shrugs off a cavalry charge; a column takes
     * the guns' shot worse than a line and skirmishers better; limbered guns don't fire; guns told to march limber up
     * (and stand while they do), then move.
     */
    private static List<Step> formationSteps() {
        List<Step> st = new ArrayList<>();
        final int X = 910000;
        java.util.UUID[] ids = new java.util.UUID[1];
        boolean[] ok = {true};
        var check = checker("formations", ok);
        st.add(step(0, (mc, s) -> s.execute(() -> {
            var blue = testNation(s, "Drillland", "british", 0x2266AA);
            var red = testNation(s, "Paradeland", "french", 0xAA2222);
            long now = s.overworld().getGameTime();
            var inf = fieldDiv(s, blue.id, "Drill Foot", X, 0, LI, LI, LI, LI, "+hq");
            var cav = fieldDiv(s, red.id, "Drill Horse", X, 8, CAV, CAV, CAV, CAV);
            var guns = fieldDiv(s, red.id, "Drill Guns", X, 200, GUN, GUN, GUN, GUN);
            faceTo(inf, cav); faceTo(cav, inf); faceTo(guns, inf);
            check.accept(inf.foot == Drill.Form.LINE && inf.guns == Drill.Form.LIMBERED && Drill.speedMul(inf, now) > 0.9, "a new division stands in line");
            Drill.set(inf, Drill.Form.SQUARE, now);
            check.accept(Drill.forming(inf, Drill.Arm.FOOT, now) && !Drill.formedSquare(inf, now) && Drill.speedMul(inf, now) == 0,
                    "forming square: " + Drill.formingLeft(inf, Drill.Arm.FOOT, now) + " s, halted");
            check.accept(Drill.formedSquare(inf, now + Drill.Form.SQUARE.secs * 20L + 1), "formed after " + Drill.Form.SQUARE.secs + " s");
            // the charge on a square and on a line
            cav.chargeAt = now; cav.chargeRun = Drill.CHARGE_RUNUP;
            inf.forming[0] = 0;
            double sq = orgOn(cav, inf, now), sqRepulse = Drill.squareRepulse(cav, inf, now);
            Drill.set(inf, Drill.Form.LINE, now); inf.forming[0] = 0;
            double ln = orgOn(cav, inf, now);
            check.accept(sq < ln * 0.3, "horse can't break a formed square: " + f2(sq) + " vs a line " + f2(ln));
            check.accept(sqRepulse > 0, "and the square empties saddles: " + f2(sqRepulse));
            Drill.set(inf, Drill.Form.SQUARE, now);
            double forming = orgOn(cav, inf, now);
            check.accept(forming > ln, "caught forming square it suffers worse: " + f2(forming));
            cav.chargeAt = 0;
            // the guns on a line, a column and skirmishers
            guns.guns = Drill.Form.UNLIMBERED; guns.forming[2] = 0;
            Drill.set(inf, Drill.Form.LINE, now); inf.forming[0] = 0;
            double[] bl = dev.octocraft.war.Field.bombardment(guns, inf, 1, PLAIN, now);
            inf.foot = Drill.Form.COLUMN;
            double[] bc = dev.octocraft.war.Field.bombardment(guns, inf, 1, PLAIN, now);
            inf.foot = Drill.Form.SKIRMISH;
            double[] bs = dev.octocraft.war.Field.bombardment(guns, inf, 1, PLAIN, now);
            inf.foot = Drill.Form.LINE;
            check.accept(bc[1] > bl[1] * 1.3, "a column takes the guns worse: " + f2(bc[1]) + " vs a line " + f2(bl[1]));
            check.accept(bs[1] < bl[1], "skirmishers take them better: " + f2(bs[1]));
            double unl = hitOn(guns, inf, now);
            guns.guns = Drill.Form.LIMBERED;
            double lim = hitOn(guns, inf, now);
            check.accept(lim < unl * 0.2, "limbered guns don't fire: " + f2(lim) + " vs " + f2(unl));
            // guns told to march limber up first
            var mg = fieldDiv(s, blue.id, "Drill Battery", X, 600, GUN, GUN, LI);
            mg.guns = Drill.Form.UNLIMBERED; mg.forming[2] = 0;
            var o = new dev.octocraft.war.Order(dev.octocraft.war.Order.Type.MOVE);
            o.points.add(new double[] {X + 120, 600});
            mg.order = o;
            ids[0] = mg.id;
        })));
        double[] x0 = {X};
        st.add(step(50, (mc, s) -> s.execute(() -> {
            var mg = byId(s, ids[0]);
            long now = s.overworld().getGameTime();
            check.accept(mg != null && mg.guns == Drill.Form.LIMBERED && Drill.forming(mg, Drill.Arm.GUNS, now),
                    "guns told to march limber up: " + (mg == null ? "gone" : mg.guns + " " + f2(Drill.formingLeft(mg, Drill.Arm.GUNS, now)) + " s left"));
            if (mg != null) {
                check.accept(Math.abs(mg.x - X) < 1, "and stand while they do");
                x0[0] = mg.x;
            }
        })));
        st.add(step(50 + 20 * 16, (mc, s) -> s.execute(() -> {
            var mg = byId(s, ids[0]);
            check.accept(mg != null && mg.x > x0[0] + 2, "then march: " + (mg == null ? "gone" : f2(mg.x - X) + " blocks"));
            pass("formations", ok[0], "forming takes time; square vs horse; column, line and skirmish under the guns; limber and unlimber");
        })));
        return st;
    }

    /** Facing: front, flank and rear blows; a square has no flank; troops turn to face an enemy that appears */
    /**
     * Barracks (war.Barracks): a raised division starts stationed; muster; station at another barracks (march, arrive,
     * garrisoned, its home moves); a full barracks refuses; pay x0.6 in barracks; back to barracks when idle after an
     * order; transfer between barracks; saved and loaded (and an old save's division stays in the field, no return).
     */
    private static List<Step> barracksSteps() {
        List<Step> st = new ArrayList<>();
        final int X = 990000;
        java.util.UUID[] ids = new java.util.UUID[5];                // nation, town A, town B, d1, d2
        boolean[] ok = {true};
        var check = checker("barracks", ok);
        int[] idleWas = {dev.octocraft.war.Barracks.IDLE_RETURN};
        java.util.function.Function<MinecraftServer, dev.octocraft.war.Division[]> divs = s -> new dev.octocraft.war.Division[] {byId(s, ids[3]), byId(s, ids[4])};
        java.util.function.BiFunction<MinecraftServer, java.util.UUID, TownRecord> town = (s, id) -> OctoWorld.get(s).town(id).orElse(null);
        st.add(step(0, (mc, s) -> s.execute(() -> {
            var w = dev.octocraft.world.OctoWorldData.get(s).state;
            var n = testNation(s, "Kasernia", "british", 0x2266AA);
            n.treasury = 1_000_000;
            ids[0] = n.id;
            testCity(s, new BlockPos(X, 0, 0), "Kasernheim", false, "barracks", "barracks", "barracks", "barracks", "workers_housing");
            testCity(s, new BlockPos(X + 500, 0, 0), "Wachtdorf", false, "barracks", "workers_housing");
            giveTown(s, "Kasernheim", n.id);
            giveTown(s, "Wachtdorf", n.id);
            TownRecord a = townNamed(s, "Kasernheim"), b = townNamed(s, "Wachtdorf");
            ids[1] = a.id(); ids[2] = b.id();
            var tpl = new dev.octocraft.war.DivisionTemplate(java.util.UUID.randomUUID(), n.id, "Barracks Test Regiment");
            List<String> slots = new ArrayList<>(java.util.Collections.nCopies(20, ""));
            for (int i = 0; i < 8; i++) slots.set(i, LI);                  // 64 men: one fits a 96-bed barracks, two don't
            tpl.setSlots(slots);
            w.templates.add(tpl);
            for (TownRecord t : List.of(a, b)) {
                TownState ts = TownData.get(s).state(t.id());
                ts.population = 2000;
                TownService.recompute(ts);
                tpl.stats().equipment.forEach((k, c) -> ts.stockpile.merge(k, c * 10, Integer::sum));
                for (String food : List.of("minecraft:bread")) ts.stockpile.merge(food, 2000, Integer::sum);
            }
            log("barracks: beds " + dev.octocraft.war.Barracks.beds(TownData.get(s).state(a.id())) + " / " + dev.octocraft.war.Barracks.beds(TownData.get(s).state(b.id())));
            String e1 = dev.octocraft.war.ArmyService.train(s, w, n, tpl.id.toString(), a.id().toString());
            String e2 = dev.octocraft.war.ArmyService.train(s, w, n, tpl.id.toString(), a.id().toString());
            check.accept(e1 == null && e2 == null, "two regiments raised at Kasernheim: " + e1 + " / " + e2);
            if (e1 != null || e2 != null) return;
            var d1 = w.divisions.get(w.divisions.size() - 2);
            var d2 = w.divisions.getLast();
            ids[3] = d1.id; ids[4] = d2.id;
            check.accept(a.id().equals(d1.station) && a.id().equals(d2.station) && !d1.placed && d1.returnIdle,
                    "raised divisions start stationed in the barracks that raised them, return-when-idle on");
            long now = s.overworld().getGameTime();
            d1.readyAt = now + 20; d2.readyAt = now + 20;
        })));
        st.add(step(60, (mc, s) -> s.execute(() -> {
            var w = dev.octocraft.world.OctoWorldData.get(s).state;
            var d = divs.apply(s);
            if (d[0] == null || d[1] == null) { check.accept(false, "the regiments are gone"); return; }
            var n = w.nations.get(ids[0]);
            check.accept(!d[0].training() && d[0].stationed() && d[0].status == dev.octocraft.war.Division.Status.STATIONED,
                    "trained, still in barracks: " + d[0].status);
            check.accept(dev.octocraft.war.Field.CONTACTS.stream().noneMatch(c -> c.attacker() == d[0] || c.defender() == d[0]) && !d[0].deployed,
                    "no soldiers in the field while stationed");
            double payIn = dev.octocraft.world.law.Treasury.spendingPerDay(w, n);
            long now = s.overworld().getGameTime();
            String m = dev.octocraft.war.Barracks.muster(s, w, d[0], now);
            double payOut = dev.octocraft.world.law.Treasury.spendingPerDay(w, n);
            double field = d[0].men * d[0].stats().upkeepFactor * dev.octocraft.world.law.Treasury.SOLDIER_PAY;
            check.accept(m == null && !d[0].stationed() && d[0].placed, "mustered into the field: " + m);
            check.accept(Math.abs((payOut - payIn) - field * (1 - dev.octocraft.war.Barracks.UPKEEP)) < 1e-6,
                    String.format("pay in barracks x%.1f: %.2f -> %.2f a day (field pay %.2f)", dev.octocraft.war.Barracks.UPKEEP, payIn, payOut, field));
            // station at the other barracks: an order to march there; the second regiment can't follow (beds promised)
            String e = dev.octocraft.war.Barracks.station(s, w, d[0], ids[2].toString());
            check.accept(e == null && d[0].order.type == dev.octocraft.war.Order.Type.STATION, "ordered to Wachtdorf's barracks: " + e);
            String full = dev.octocraft.war.Barracks.station(s, w, d[1], ids[2].toString());
            check.accept(full != null && full.contains("full"), "a full barracks refuses: " + full);
            TownRecord b = town.apply(s, ids[2]);
            d[0].x = b.centre().getX() + 3; d[0].z = b.centre().getZ() + 0.5;     // most of the march done
        })));
        st.add(step(160, (mc, s) -> s.execute(() -> {
            var w = dev.octocraft.world.OctoWorldData.get(s).state;
            var d = divs.apply(s);
            if (d[0] == null) { check.accept(false, "the first regiment is gone"); return; }
            check.accept(ids[2].equals(d[0].station) && ids[2].equals(d[0].home) && !d[0].placed && d[0].status == dev.octocraft.war.Division.Status.STATIONED,
                    "arrived and garrisoned at Wachtdorf (its home now): station " + d[0].station + ", " + d[0].status + " at " + Math.round(d[0].x) + "," + Math.round(d[0].z));
            // transfer back: by train if the railway joins them, else it musters and marches
            String e = dev.octocraft.war.Barracks.station(s, w, d[0], ids[1].toString());
            boolean train = d[0].railTo != null, march = !d[0].stationed() && d[0].order.type == dev.octocraft.war.Order.Type.STATION;
            check.accept(e == null && (train || march), "transfer to Kasernheim: " + (train ? "by train" : "marching") + " " + e);
            if (march) { TownRecord a = town.apply(s, ids[1]); d[0].x = a.centre().getX() + 3; d[0].z = a.centre().getZ() + 0.5; }
            if (train) d[0].railAt = s.overworld().getGameTime() + 20;
            // the second regiment: out, a short march, then idle: back to barracks
            dev.octocraft.war.Barracks.IDLE_RETURN = 2;
            dev.octocraft.war.Barracks.muster(s, w, d[1], s.overworld().getGameTime());
            var o = new dev.octocraft.war.Order(dev.octocraft.war.Order.Type.MOVE);
            o.points.add(new double[] {d[1].x + 2, d[1].z});
            d[1].order = o;
        })));
        st.add(step(300, (mc, s) -> s.execute(() -> {
            var d = divs.apply(s);
            if (d[0] == null || d[1] == null) { check.accept(false, "a regiment is gone"); return; }
            check.accept(ids[1].equals(d[0].station) && d[0].railTo == null, "transferred: stationed at Kasernheim again (" + d[0].station + ")");
            boolean back = d[1].order.type == dev.octocraft.war.Order.Type.STATION || d[1].stationed();
            check.accept(back, "idle after its march, it returns to barracks: order " + d[1].order.type + ", stationed " + d[1].stationed());
            if (!d[1].stationed()) { TownRecord a = town.apply(s, ids[1]); d[1].x = a.centre().getX() + 3; d[1].z = a.centre().getZ() + 0.5; }
        })));
        st.add(step(380, (mc, s) -> s.execute(() -> {
            var w = dev.octocraft.world.OctoWorldData.get(s).state;
            dev.octocraft.war.Barracks.IDLE_RETURN = idleWas[0];
            var d = divs.apply(s);
            if (d[1] == null) { check.accept(false, "the second regiment is gone"); return; }
            check.accept(ids[1].equals(d[1].station), "back in Kasernheim's barracks: " + d[1].station);
            // saved and loaded
            d[1].returnIdle = false;
            var back = dev.octocraft.world.WorldSnapshot.fromTag(w.toTag());
            var b1 = back.divisions.stream().filter(x -> x.id.equals(ids[4])).findFirst().orElse(null);
            check.accept(b1 != null && ids[1].equals(b1.station) && ids[1].equals(b1.home) && !b1.returnIdle, "a stationed division survives a save");
            var tag = d[1].toTag();
            tag.remove("station"); tag.remove("returnIdle");
            var old = dev.octocraft.war.Division.fromTag(tag);
            check.accept(!old.stationed() && !old.returnIdle, "an older save's division is in the field and doesn't march off by itself");
            pass("barracks", ok[0], "raised in barracks, muster, station (march, arrive), capacity, pay x" + dev.octocraft.war.Barracks.UPKEEP
                    + ", return when idle, transfer, save");
        })));
        st.add(step(390, (mc, s) -> {}));
        return st;
    }

    private static List<Step> facingSteps() {
        List<Step> st = new ArrayList<>();
        final int X = 920000;
        java.util.UUID[] ids = new java.util.UUID[2];
        boolean[] ok = {true};
        var check = checker("facing", ok);
        st.add(step(0, (mc, s) -> s.execute(() -> {
            var w = dev.octocraft.world.OctoWorldData.get(s).state;
            var blue = testNation(s, "Faceland", "british", 0x2266AA);
            var red = testNation(s, "Backland", "french", 0xAA2222);
            long now = s.overworld().getGameTime();
            var b = fieldDiv(s, blue.id, "Face Foot", X, 0, LI, LI, LI, LI);
            b.facing = 0; b.faceHeld = true;                          // facing south (+z)
            var front = fieldDiv(s, red.id, "Face Front", X, 25, LI, LI, LI, LI);
            var flank = fieldDiv(s, red.id, "Face Flank", X + 25, 0, LI, LI, LI, LI);
            var rear = fieldDiv(s, red.id, "Face Rear", X, -25, LI, LI, LI, LI);
            for (var a : List.of(front, flank, rear)) { faceTo(a, b); a.fire = Drill.Fire.AT_WILL; }   // no volley rhythm: every second tells
            check.accept(Drill.side(b, front, now) == Drill.Side.FRONT && Drill.side(b, flank, now) == Drill.Side.FLANK
                    && Drill.side(b, rear, now) == Drill.Side.REAR, "front, flank and rear told apart");
            double of = orgOn(front, b, now), ofl = orgOn(flank, b, now), or = orgOn(rear, b, now);
            double sf = hitOn(front, b, now), sr = hitOn(rear, b, now);
            check.accept(ofl > of * 1.3, "a flank blow shakes it more: " + f2(ofl) + " vs " + f2(of));
            check.accept(or > ofl, "the rear more still: " + f2(or));
            check.accept(sr > sf * 1.6, "and kills about twice as many: " + f2(sr) + " vs " + f2(sf));
            Drill.set(b, Drill.Form.SQUARE, now); b.forming[0] = 0;
            check.accept(Drill.side(b, rear, now) == Drill.Side.FRONT, "a formed square has no flank or rear");
            b.foot = Drill.Form.LINE;
            // an enemy appears on the flank: it turns to face it
            var b2 = testNation(s, "Turnland", "british", 0x2266AA);
            var r2 = testNation(s, "Flankland", "french", 0xAA2222);
            w.setRelation(b2.id, r2.id, dev.octocraft.world.Relation.WAR);
            var t = fieldDiv(s, b2.id, "Turn Foot", X, 600, LI, LI, LI, LI);
            t.facing = 0;
            var e = fieldDiv(s, r2.id, "Turn Foe", X + 40, 600, LI, LI, LI, LI);
            e.order = dev.octocraft.war.Order.hold();
            ids[0] = t.id; ids[1] = e.id;
        })));
        st.add(step(80, (mc, s) -> s.execute(() -> {
            var t = byId(s, ids[0]);
            var e = byId(s, ids[1]);
            if (t == null || e == null) { check.accept(false, "the turning pair is gone"); }
            else {
                float want = dev.octocraft.war.Field.yaw(e.x - t.x, e.z - t.z);
                double off = Math.abs(((t.facing - want) % 360 + 540) % 360 - 180);
                check.accept(off < 30, "it turned to face the enemy on its flank: facing " + Math.round(t.facing) + ", wanted " + Math.round(want));
            }
            pass("facing", ok[0], "flank x" + Drill.FLANK_DMG + ", rear x" + Drill.REAR_DMG + "; squares have no flank; units turn to face");
        })));
        return st;
    }

    /** Morale: broken in battle it routs; clear of the enemy it rallies; a third rout shatters it; a general steadies */
    private static List<Step> moraleSteps() {
        List<Step> st = new ArrayList<>();
        final int X = 930000;
        java.util.UUID[] ids = new java.util.UUID[4];
        boolean[] ok = {true};
        var check = checker("morale", ok);
        st.add(step(0, (mc, s) -> s.execute(() -> {
            var w = dev.octocraft.world.OctoWorldData.get(s).state;
            var blue = testNation(s, "Steadyland", "british", 0x2266AA);
            var red = testNation(s, "Panicland", "french", 0xAA2222);
            w.setRelation(blue.id, red.id, dev.octocraft.world.Relation.WAR);
            var m = fieldDiv(s, blue.id, "Morale Foot", X, 0, LI, LI, LI, LI);
            var e = fieldDiv(s, red.id, "Morale Foe", X + 30, 0, LI, LI, LI, LI, LI, LI);
            m.org = m.orgMax() * 0.10;
            e.order = dev.octocraft.war.Order.hold();
            check.accept(Drill.morale(m).equals("Wavering"), "at 10% it wavers: " + Drill.morale(m));
            var m2 = fieldDiv(s, blue.id, "Broken Foot", X, 800, LI, LI, LI, LI);
            var e2 = fieldDiv(s, red.id, "Broken Foe", X + 30, 800, LI, LI, LI, LI, LI, LI);
            m2.org = m2.orgMax() * 0.05;
            m2.routs = Drill.SHATTER_ROUTS - 1;
            e2.order = dev.octocraft.war.Order.hold();
            ids[0] = m.id; ids[1] = e.id; ids[2] = m2.id; ids[3] = e2.id;
            // a general near, a friend close: organisation losses shrink
            var alone = fieldDiv(s, blue.id, "Alone Foot", X, 2000, LI);
            double s0 = Drill.steadiness(alone, List.of(alone), PLAIN);
            var friend = fieldDiv(s, blue.id, "Friend Foot", X + 20, 2000, LI);
            friend.general = new dev.octocraft.war.General(java.util.UUID.randomUUID(), blue.id, "Steady Sam");
            double s1 = Drill.steadiness(alone, List.of(alone, friend), PLAIN);
            check.accept(s1 < s0 * 0.8, "a general and a friend near steady it: x" + f2(s1) + " vs x" + f2(s0));
            alone.fatigue = 1;
            check.accept(Drill.steadiness(alone, List.of(alone), PLAIN) > s0 * 1.3, "exhausted men shake easier");
            friend.general = null;
        })));
        st.add(step(70, (mc, s) -> s.execute(() -> {
            var m = byId(s, ids[0]);
            var e = byId(s, ids[1]);
            check.accept(m != null && m.routing && m.routs == 1 && Drill.morale(m).equals("Routing"),
                    "broken in battle, it routs: " + (m == null ? "gone" : Drill.morale(m) + " routs " + m.routs + " org " + f2(m.orgShare())));
            var m2 = byId(s, ids[2]);
            check.accept(m2 != null && m2.shattered && m2.order.type == dev.octocraft.war.Order.Type.FALL_BACK,
                    "a third rout shatters it and it leaves for home: " + (m2 == null ? "gone" : Drill.morale(m2) + " " + m2.order.type));
            // the enemy gone, its officers rally it
            if (e != null) { e.x += 5000; e.order = dev.octocraft.war.Order.hold(); }
            if (m != null) m.org = m.orgMax() * 0.6;
        })));
        st.add(step(70 + 20 * 6, (mc, s) -> s.execute(() -> {
            var m = byId(s, ids[0]);
            check.accept(m != null && !m.routing && m.order.type == dev.octocraft.war.Order.Type.HOLD && Drill.morale(m).equals("Steady"),
                    "clear of the enemy it rallies: " + (m == null ? "gone" : Drill.morale(m) + " " + m.order.type));
            pass("morale", ok[0], "routs at " + Math.round(Drill.ROUT_AT * 100) + "%, rallies at " + Math.round(Drill.RALLY_AT * 100)
                    + "% clear of the enemy, shattered after " + Drill.SHATTER_ROUTS + " routs; a general steadies");
        })));
        return st;
    }

    /** Fire control: by rank vs at will, range bands, smoke, no ammunition, the guns' choice of shot */
    private static List<Step> fireControlSteps() {
        List<Step> st = new ArrayList<>();
        final int X = 940000;
        boolean[] ok = {true};
        var check = checker("firecontrol", ok);
        st.add(step(0, (mc, s) -> s.execute(() -> {
            var blue = testNation(s, "Volleyland", "british", 0x2266AA);
            var red = testNation(s, "Targetland", "french", 0xAA2222);
            long now = s.overworld().getGameTime();
            var a = fieldDiv(s, blue.id, "Fire Foot", X, 0, LI, LI, LI, LI);
            var b = fieldDiv(s, red.id, "Fire Target", X, 25, LI, LI, LI, LI);
            faceTo(a, b); faceTo(b, a);
            double[] rank = new double[2], will = new double[2];
            for (int i = 0; i < Drill.RELOAD; i++) {
                long t = now + i * 20L;
                a.fire = Drill.Fire.BY_RANK;
                rank[0] += hitOn(a, b, t); rank[1] += orgOn(a, b, t);
                a.fire = Drill.Fire.AT_WILL;
                will[0] += hitOn(a, b, t); will[1] += orgOn(a, b, t);
            }
            a.fire = Drill.Fire.BY_RANK;
            check.accept(will[0] > rank[0], "fire at will kills more: " + f2(will[0]) + " vs volleys " + f2(rank[0]));
            check.accept(rank[1] / rank[0] > will[1] / will[0] * 1.2, "volleys shake more for each man hit: "
                    + f2(rank[1] / rank[0]) + " vs " + f2(will[1] / will[0]));
            a.fire = Drill.Fire.AT_WILL;                               // (no volley rhythm in the comparisons below)
            b.z = 14; double close = hitOn(a, b, now);
            b.z = 25; double mid = hitOn(a, b, now);
            b.z = 45; double far = hitOn(a, b, now);
            b.z = 25;
            check.accept(close > mid && mid > far, "point blank, effective and long range: " + f2(close) + " > " + f2(mid) + " > " + f2(far));
            a.smoke = 1;
            double smoky = hitOn(a, b, now);
            a.smoke = 0;
            check.accept(smoky < mid * 0.8, "smoke spoils the aim: " + f2(smoky));
            a.supply = 0;
            double dry = hitOn(a, b, now);
            a.supply = 1;
            check.accept(dry < mid * 0.3, "out of ammunition it barely fires: " + f2(dry));
            // the guns' shot
            var g = fieldDiv(s, blue.id, "Fire Battery", X, -200, GUN, GUN, GUN, GUN);
            check.accept(Drill.shot(g, 30) == Drill.Ammo.CANISTER && Drill.shot(g, 200) == Drill.Ammo.SHELL
                    && Drill.shot(g, 500) == Drill.Ammo.ROUND_SHOT, "the guns pick canister close, shell, then round shot");
            g.guns = Drill.Form.UNLIMBERED; g.forming[2] = 0;
            g.x = X; g.z = 25 - 30;                                    // 30 blocks from the target
            faceTo(g, b);
            double canister = dev.octocraft.war.Field.bombardment(g, b, 1, PLAIN, now)[1];
            g.z = 25 - 300;
            double shell = dev.octocraft.war.Field.bombardment(g, b, 1, PLAIN, now)[1];
            check.accept(canister > shell * 1.5, "canister close in is murderous: " + f2(canister) + " vs " + f2(shell));
            g.ammo = Drill.Ammo.CANISTER;
            check.accept(Drill.gunReach(g, PLAIN) == Drill.CANISTER_RANGE, "canister only reaches " + Math.round(Drill.CANISTER_RANGE) + " blocks");
            pass("firecontrol", ok[0], "by rank vs at will, range bands, smoke, ammunition, round shot / shell / canister");
        })));
        st.add(step(10, (mc, s) -> {}));
        return st;
    }

    /** Charges: the run-up's impact, fading; tired horse; heavy beats light; pursuit; a live charge order goes home */
    private static List<Step> chargeSteps() {
        List<Step> st = new ArrayList<>();
        final int X = 950000;
        java.util.UUID[] ids = new java.util.UUID[2];
        boolean[] ok = {true}, hit = {false};
        var check = checker("charge", ok);
        st.add(step(0, (mc, s) -> s.execute(() -> {
            var w = dev.octocraft.world.OctoWorldData.get(s).state;
            var blue = testNation(s, "Saddleland", "british", 0x2266AA);
            var red = testNation(s, "Footland", "french", 0xAA2222);
            long now = s.overworld().getGameTime();
            var c = fieldDiv(s, blue.id, "Charge Horse", X, 0, CAV, CAV, CAV, CAV);
            var f = fieldDiv(s, red.id, "Charge Foot", X, 8, LI, LI, LI, LI);
            faceTo(c, f); faceTo(f, c);
            double base = hitOn(c, f, now);
            c.chargeAt = now; c.chargeRun = Drill.CHARGE_RUNUP;
            double impact = hitOn(c, f, now);
            double fading = hitOn(c, f, now + (long) (Drill.CHARGE_FADE / 2 * 20));
            double spent = hitOn(c, f, now + (long) ((Drill.CHARGE_FADE + 1) * 20));
            check.accept(impact > base * 2.2, "the charge hits " + f2(impact / base) + "x as hard");
            check.accept(fading < impact && fading > base * 1.4, "its momentum fades: " + f2(fading / base) + "x half-way");
            check.accept(Math.abs(spent / base - 1) < 0.05, "and is gone in " + Math.round(Drill.CHARGE_FADE) + " s: " + f2(spent / base) + "x");
            c.chargeRun = Drill.CHARGE_RUNUP / 4;
            double short_ = hitOn(c, f, now);
            check.accept(short_ < impact && short_ > base, "a short run-up hits less hard: " + f2(short_ / base) + "x");
            c.chargeAt = 0; c.chargeRun = 0;
            c.meleeSince = now - (long) ((Drill.MELEE_TIRE + 1) * 20);
            double tired = hitOn(c, f, now);
            c.meleeSince = 0;
            check.accept(tired < base * 0.75, "a long melee tires the horses: " + f2(tired / base) + "x");
            f.routing = true;
            double pursuit = hitOn(c, f, now);
            f.routing = false;
            check.accept(pursuit > base * 1.8, "horse cuts down the routers: " + f2(pursuit / base) + "x");
            var heavy = fieldDiv(s, blue.id, "Charge Heavies", X + 100, 0, HCAV, HCAV, HCAV, HCAV);
            var light = fieldDiv(s, red.id, "Charge Lights", X + 100, 8, CAV, CAV, CAV, CAV);
            var heavy2 = fieldDiv(s, red.id, "Charge Heavies 2", X + 100, 8, HCAV, HCAV, HCAV, HCAV);
            faceTo(heavy, light); faceTo(light, heavy); heavy2.facing = light.facing;
            double vsLight = Drill.blow(heavy, light, PLAIN, PLAIN, false, now).out(), vsHeavy = Drill.blow(heavy, heavy2, PLAIN, PLAIN, false, now).out();
            check.accept(vsLight > vsHeavy * 1.2, "heavy horse rides down light: " + f2(vsLight) + " vs " + f2(vsHeavy));
            // a live charge, on the field
            var b2 = testNation(s, "Lanceland", "british", 0x2266AA);
            var r2 = testNation(s, "Pikeland", "french", 0xAA2222);
            w.setRelation(b2.id, r2.id, dev.octocraft.world.Relation.WAR);
            var cc = fieldDiv(s, b2.id, "Live Horse", X, 600, CAV, CAV, CAV, CAV);
            var ff = fieldDiv(s, r2.id, "Live Foot", X, 640, LI, LI);
            ff.order = dev.octocraft.war.Order.hold();
            var o = new dev.octocraft.war.Order(dev.octocraft.war.Order.Type.CHARGE);
            o.points.add(new double[] {ff.x, ff.z});
            o.target = ff.id;
            o.run = true;
            cc.order = o;
            ids[0] = cc.id; ids[1] = ff.id;
        })));
        for (int k = 1; k <= 20; k++)
            st.add(step(20 * k, (mc, s) -> s.execute(() -> {
                var cc = byId(s, ids[0]);
                if (cc != null && cc.chargeAt > 0) hit[0] = true;
            })));
        st.add(step(20 * 21, (mc, s) -> s.execute(() -> {
            var cc = byId(s, ids[0]);
            check.accept(hit[0], "the charge order went home (" + (cc == null ? "gone" : "order " + cc.order.type + ", run-up " + f2(cc.chargeRun)) + ")");
            pass("charge", ok[0], "impact x" + Drill.CHARGE_IMPACT_HORSE + " fading in " + Math.round(Drill.CHARGE_FADE) + " s; tired horse; heavy vs light; pursuit");
        })));
        return st;
    }

    /**
     * Order queues: attack, then move, then defend (shift); a plain order replaces the queue; a step removed and one
     * dragged; saved and loaded mid-queue; the attack done when its target is destroyed, the move on arrival; a
     * general's plan: march, then defend; an advising general plans nothing; a direct order releases a division.
     */
    private static List<Step> orderQueueSteps() {
        List<Step> st = new ArrayList<>();
        final int X = 960000;
        java.util.UUID[] ids = new java.util.UUID[5];          // A, R, the army's division, the general, the advising general
        boolean[] ok = {true};
        var check = checker("orderqueue", ok);
        var T = new Object() {
            List<dev.octocraft.war.Order.Type> chain(dev.octocraft.war.Division d) {
                return d.order.chain().stream().map(o -> o.type).toList();
            }
        };
        st.add(step(0, (mc, s) -> s.execute(() -> {
            ServerPlayer p = player(s);
            var w = dev.octocraft.world.OctoWorldData.get(s).state;
            if (w.nationOf(p.getUUID()) == null) dev.octocraft.world.TerritoryService.createNation(p, "Blueland", 0x3B6FD9, "british");
            var blue = w.nationOf(p.getUUID());
            var red = testNation(s, "Queueland", "french", 0xAA2222);
            w.setRelation(blue.id, red.id, dev.octocraft.world.Relation.WAR);
            var a = fieldDiv(s, blue.id, "Queue Foot", X, 0, LI, LI, LI, LI);
            var r = fieldDiv(s, red.id, "Queue Target", X + 300, 0, LI);
            r.order = dev.octocraft.war.Order.hold();
            ids[0] = a.id; ids[1] = r.id;
            var C = dev.octocraft.war.Command.Op.ORDER;
            List<String> sel = List.of(a.id.toString());
            Runnable three = () -> {
                dev.octocraft.war.Command.handle(p, C, sel, List.of(r.x, r.z), "ATTACK|target=" + r.id, false);
                dev.octocraft.war.Command.handle(p, C, sel, List.of(X + 100.0, 100.0), "MOVE", true);
                dev.octocraft.war.Command.handle(p, C, sel, List.of(X + 80.0, 100.0, X + 140.0, 100.0), "DEFEND_LINE", true);
            };
            three.run();
            var A = dev.octocraft.war.Order.Type.ATTACK;
            var M = dev.octocraft.war.Order.Type.MOVE;
            var D = dev.octocraft.war.Order.Type.DEFEND_LINE;
            check.accept(T.chain(a).equals(List.of(A, M, D)) && r.id.equals(a.order.target), "three orders queued: " + T.chain(a));
            dev.octocraft.war.Command.handle(p, C, sel, List.of(X + 50.0, 50.0), "MOVE", false);
            check.accept(T.chain(a).equals(List.of(M)), "a plain order replaces the queue: " + T.chain(a));
            three.run();
            dev.octocraft.war.Command.handle(p, dev.octocraft.war.Command.Op.UNQUEUE, sel, List.of(), "2", false);
            check.accept(T.chain(a).equals(List.of(A, M)), "a step taken out: " + T.chain(a));
            dev.octocraft.war.Command.handle(p, C, sel, List.of(X + 80.0, 100.0, X + 140.0, 100.0), "DEFEND_LINE", true);
            dev.octocraft.war.Command.handle(p, dev.octocraft.war.Command.Op.UNQUEUE, sel, List.of(X + 120.0, 120.0), "move:1", false);
            double[] to = a.order.chain().get(1).last();
            check.accept(to != null && to[0] == X + 120 && to[1] == 120, "a waypoint dragged");
            var back = dev.octocraft.world.WorldSnapshot.fromTag(w.toTag());
            var ab = back.divisions.stream().filter(x -> x.id.equals(a.id)).findFirst().orElse(null);
            check.accept(ab != null && T.chain(ab).equals(List.of(A, M, D)) && r.id.equals(ab.order.target), "saved and loaded mid-queue: "
                    + (ab == null ? "gone" : T.chain(ab)));
            w.divisions.remove(r);                                     // the target destroyed
            // a general's plan: march, then defend
            blue.treasury += 1000;
            check.accept(dev.octocraft.war.Operations.raise(s, w, blue, "Queueing Quinn") == null, "a general raised");
            var g = w.generals.getLast();
            var gd = fieldDiv(s, blue.id, "Queue Army", X, 800, LI, LI, LI, LI);
            dev.octocraft.war.Operations.assign(w, blue, g.id.toString(), gd.id.toString());
            g.adviseOnly = false;
            String e1 = dev.octocraft.war.Operations.operation(s, w, blue, g.id.toString(), "MARCH|" + X + "|1100");
            String e2 = dev.octocraft.war.Operations.operation(s, w, blue, g.id.toString(), "+DEFEND|" + X + "|1100");
            check.accept(e1 == null && e2 == null && g.plan == dev.octocraft.war.General.Plan.MARCH && g.queue.size() == 1,
                    "the general marches, then defends: " + g.plan + " +" + g.queue + " " + e1 + " " + e2);
            ids[2] = gd.id; ids[3] = g.id;
            dev.octocraft.war.Operations.raise(s, w, blue, "Advising Abel");
            var g2 = w.generals.getLast();
            var gd2 = fieldDiv(s, blue.id, "Advised Army", X, 2000, LI, LI);
            dev.octocraft.war.Operations.assign(w, blue, g2.id.toString(), gd2.id.toString());
            g2.adviseOnly = true;
            String e3 = dev.octocraft.war.Operations.operation(s, w, blue, g2.id.toString(), "+MARCH|" + X + "|2200");
            check.accept(e3 != null && g2.queue.isEmpty(), "an advising general plans nothing: " + e3);
        })));
        st.add(step(60, (mc, s) -> s.execute(() -> {
            var a = byId(s, ids[0]);
            check.accept(a != null && a.order.type == dev.octocraft.war.Order.Type.MOVE && a.order.then.size() == 1,
                    "the attack is done when its target is destroyed: " + (a == null ? "gone" : T.chain(a)));
            if (a != null) { a.x = X + 120; a.z = 120; }               // at the move's end
            var gd = byId(s, ids[2]);
            if (gd != null) { gd.x = X; gd.z = 1100; }                  // the army arrives
        })));
        st.add(step(100, (mc, s) -> s.execute(() -> {
            var a = byId(s, ids[0]);
            check.accept(a != null && a.order.type == dev.octocraft.war.Order.Type.DEFEND_LINE,
                    "the move is done on arrival: the defence begins: " + (a == null ? "gone" : T.chain(a)));
        })));
        st.add(step(60 + dev.octocraft.war.Operations.INTERVAL * 2 + 20, (mc, s) -> s.execute(() -> {
            var w = dev.octocraft.world.OctoWorldData.get(s).state;
            var g = w.generals.stream().filter(x -> x.id.equals(ids[3])).findFirst().orElse(null);
            check.accept(g != null && g.plan == dev.octocraft.war.General.Plan.DEFEND && g.queue.isEmpty()
                    && g.log.stream().anyMatch(l -> l.contains("taking post round")),
                    "arrived, the general takes post: " + (g == null ? "gone" : g.plan + " " + (g.log.isEmpty() ? "" : g.log.getLast())));
            ServerPlayer p = player(s);
            dev.octocraft.war.Command.handle(p, dev.octocraft.war.Command.Op.ORDER, List.of(ids[2].toString()), List.of(X + 50.0, 1100.0), "MOVE", false);
            check.accept(g != null && g.released.contains(ids[2]), "a direct order takes the division out of his hands");
            pass("orderqueue", ok[0], "attack, move, defend in turn; replace, remove, drag; saved mid-queue; a general's plan");
        })));
        return st;
    }




    private static dev.octocraft.war.navy.Fleet fleet(MinecraftServer s, java.util.UUID id) {
        for (var f : dev.octocraft.world.OctoWorldData.get(s).state.fleets) if (f.id.equals(id)) return f;
        return null;
    }



    private static java.util.UUID bkRed, bkHome;

    private static String bkLines(MinecraftServer s) {
        var w = dev.octocraft.world.OctoWorldData.get(s).state;
        StringBuilder b = new StringBuilder();
        for (var l : w.supplyLines) b.append(" [line ").append(l.id).append(' ').append(l.items).append(": ").append(l.status).append(']');
        int ships = 0;
        long now = s.overworld().getGameTime();
        for (var f : w.freight)
            if (f.carrier.equals("ship")) {
                ships++;
                b.append(String.format(" {%s->%s %s ret %s halt '%s' frozen %.2f arrives in %d s dwell %d}", OctoWorld.get(s).town(f.from).map(TownRecord::name).orElse("?"),
                        OctoWorld.get(s).town(f.to).map(TownRecord::name).orElse("?"), f.cargo, f.returning, f.halt, f.frozen, (f.arrives - now) / 20,
                        f.dwellUntil == 0 ? 0 : (f.dwellUntil - now) / 20));
            }
        return b + " ships under way " + ships;
    }

    private static BlockPos bkQuay(MinecraftServer s, String town) {
        TownRecord t = townNamed(s, town);
        BlockPos term = dev.octocraft.logistics.LogisticsService.terminal(TownData.get(s).state(t.id()), Octocraft.id("port"));
        return dev.octocraft.logistics.Harbour.quay(s.overworld(), term);
    }

    /**
     * two port towns with sea supply lines between them; an enemy fleet lies off one port: the lines report the
     * blockade. A stronger fleet of ours in that port lifts it and the ships sail; it leaves, the blockade is back but
     * the ships under way carry on; the enemy goes and the port is open.
     */
    private static List<Step> blockadeSteps() {
        List<Step> st = new ArrayList<>();
        int X = 270000, Z = 270000;                  // clear of the other scenarios (repair uses 230000)
        String T = "blockade";
        st.add(step(0, (mc, s) -> s.execute(() -> {
            ServerPlayer p = player(s);
            var w = dev.octocraft.world.OctoWorldData.get(s).state;
            if (w.nationOf(p.getUUID()) == null) dev.octocraft.world.TerritoryService.createNation(p, "Blockade Blue", 0x3B6FD9, "british");
            testCity(s, new BlockPos(X, 0, Z), "Nordhafen", true, "port");
        })));
        st.add(step(60, (mc, s) -> s.execute(() -> testCity(s, new BlockPos(X, 0, Z + 700), "Suedhafen", true, "port"))));
        st.add(step(120, (mc, s) -> s.execute(() -> {
            ServerPlayer p = player(s);
            var w = dev.octocraft.world.OctoWorldData.get(s).state;
            var blue = w.nationOf(p.getUUID());
            TownRecord n = townNamed(s, "Nordhafen"), so = townNamed(s, "Suedhafen");
            // just what the lines need: the test stockpile would fill the stores
            TownState sn = TownData.get(s).state(n.id()), ss = TownData.get(s).state(so.id());
            sn.stockpile.clear();
            ss.stockpile.clear();
            sn.stockpile.put("minecraft:oak_log", 1000);
            ss.stockpile.put("minecraft:iron_ingot", 1000);
            sn.stockpile.put("minecraft:coal", 300);
            ss.stockpile.put("minecraft:coal", 300);
            TownService.recompute(sn);
            TownService.recompute(ss);
            BlockPos qn = bkQuay(s, "Nordhafen"), qs = bkQuay(s, "Suedhafen");
            log("blockade: quays Nordhafen " + qn + " Suedhafen " + qs + "; storage " + sn.stats.stored + "/" + sn.stats.storage + ", "
                    + ss.stats.stored + "/" + ss.stats.storage);
            var red = new dev.octocraft.world.Nation(java.util.UUID.randomUUID(), "Blockade Red", 0xC03030, java.util.UUID.randomUUID());
            w.nations.put(red.id, red);
            w.setRelation(blue.id, red.id, dev.octocraft.world.Relation.WAR);
            if (qn == null) { pass(T, false, "Nordhafen's port isn't by deep water"); return; }
            var rf = navyFleet(s, red.id, "Red Blockade", qn.getX() - 150, qn.getZ(), dev.octocraft.war.navy.ShipClass.MAN_OF_WAR,
                    dev.octocraft.war.navy.ShipClass.MAN_OF_WAR);
            rf.mission = dev.octocraft.war.navy.Fleet.Mission.HOLD;
            bkRed = rf.id;
            String bn = dev.octocraft.war.navy.Fleets.blockade(w, blue.id, qn, "Nordhafen"), bs = dev.octocraft.war.navy.Fleets.blockade(w, blue.id, qs, "Suedhafen");
            pass(T, bn != null && bs == null, "enemy fleet 150 off Nordhafen: Nordhafen '" + bn + "', Suedhafen '" + bs + "'");
            rf.x = qn.getX() - 300;
            String far = dev.octocraft.war.navy.Fleets.blockade(w, blue.id, qn, "Nordhafen");
            pass(T, far == null, "enemy fleet 300 off: '" + far + "'");
            rf.x = qn.getX() - 150;
            int id = 1;
            for (var l : w.supplyLines) id = Math.max(id, l.id + 1);
            var a = new dev.octocraft.world.SupplyLine(id, blue.id, n.id(), so.id(), "minecraft:oak_log", true, 500, "ship");
            var b = new dev.octocraft.world.SupplyLine(id + 1, blue.id, so.id(), n.id(), "minecraft:iron_ingot", true, 500, "ship");
            a.status = b.status = "Starting";
            w.supplyLines.add(a);
            w.supplyLines.add(b);
        })));
        st.add(step(340, (mc, s) -> s.execute(() -> {
            String l = bkLines(s);
            pass(T, l.split("Nordhafen is blockaded by Blockade Red's fleet", -1).length == 3, "both lines report the blockade:" + l);
            // a stronger fleet of ours lying in Nordhafen's harbour
            var w = dev.octocraft.world.OctoWorldData.get(s).state;
            BlockPos qn = bkQuay(s, "Nordhafen");
            var hf = navyFleet(s, w.nationOf(player(s).getUUID()).id, "Home Fleet", qn.getX(), qn.getZ(), dev.octocraft.war.navy.ShipClass.IRONCLAD,
                    dev.octocraft.war.navy.ShipClass.MAN_OF_WAR);
            hf.home = townNamed(s, "Nordhafen").id();
            hf.mission = dev.octocraft.war.navy.Fleet.Mission.HOLD;
            bkHome = hf.id;
            log("blockade: Home Fleet strength " + hf.strength() + " vs Red " + fleet(s, bkRed).strength());
        })));
        st.add(step(600, (mc, s) -> s.execute(() -> {
            String l = bkLines(s);
            var hf = fleet(s, bkHome);
            pass(T, !l.contains("blockaded") && !l.contains("ships under way 0"), "stronger fleet in port (" + hf.status + ") lifts it:" + l);
            dev.octocraft.world.OctoWorldData.get(s).state.fleets.remove(hf);
        })));
        st.add(step(700, (mc, s) -> s.execute(() -> {
            var w = dev.octocraft.world.OctoWorldData.get(s).state;
            String bn = dev.octocraft.war.navy.Fleets.blockade(w, w.nationOf(player(s).getUUID()).id, bkQuay(s, "Nordhafen"), "Nordhafen");
            String l = bkLines(s);
            pass(T, bn != null && !l.contains("ships under way 0"), "home fleet gone: blockaded again ('" + bn + "') and the ships under way carry on:" + l);
            w.fleets.remove(fleet(s, bkRed));
        })));
        st.add(step(760, (mc, s) -> s.execute(() -> {
            var w = dev.octocraft.world.OctoWorldData.get(s).state;
            String bn = dev.octocraft.war.navy.Fleets.blockade(w, w.nationOf(player(s).getUUID()).id, bkQuay(s, "Nordhafen"), "Nordhafen");
            pass(T, bn == null, "enemy gone: Nordhafen open ('" + bn + "')");
        })));
        st.add(step(4200, (mc, s) -> s.execute(() -> {
            int oak = TownData.get(s).state(townNamed(s, "Suedhafen").id()).stockpile.getOrDefault("minecraft:oak_log", 0);
            int iron = TownData.get(s).state(townNamed(s, "Nordhafen").id()).stockpile.getOrDefault("minecraft:iron_ingot", 0);
            pass(T, oak > 0 && iron > 0, "the cargo sent got through: Suedhafen " + oak + " oak, Nordhafen " + iron + " iron");
        })));
        for (int t = 200; t <= 4200; t += 200) {
            final int tt = t;
            st.add(step(t + 5, (mc, s) -> s.execute(() -> log("blockade: " + tt / 20 + " s:" + bkLines(s) + " | Suedhafen "
                    + TownData.get(s).state(townNamed(s, "Suedhafen").id()).stockpile.getOrDefault("minecraft:oak_log", 0) + " oak, Nordhafen "
                    + TownData.get(s).state(townNamed(s, "Nordhafen").id()).stockpile.getOrDefault("minecraft:iron_ingot", 0) + " iron"))));
        }
        return st;
    }

    private static List<Step> pathingSteps() {
        List<Step> st = new ArrayList<>();
        double X = 150000, Z = 150000;
        st.add(step(0, (mc, s) -> s.execute(() -> {
            command(s, "gamemode creative");
            command(s, "time set noon");
            player(s).teleportTo(s.overworld(), X + 40, -30, Z - 60, 0, 35);
        })));
        st.add(step(30, (mc, s) -> s.execute(() -> {
            // a wall across the way, three high, with a gap at its south end; a patch of mud in front of the gap
            command(s, "fill " + (int) (X + 50) + " -60 " + (int) (Z - 40) + " " + (int) (X + 50) + " -58 " + (int) (Z + 29) + " stone_bricks");
            command(s, "fill " + (int) (X + 50) + " -60 " + (int) (Z + 37) + " " + (int) (X + 50) + " -58 " + (int) (Z + 60) + " stone_bricks");
            command(s, "fill " + (int) (X + 40) + " -61 " + (int) (Z + 40) + " " + (int) (X + 46) + " -61 " + (int) (Z + 50) + " mud");
            ServerPlayer p = player(s);
            var w = dev.octocraft.world.OctoWorldData.get(s).state;
            if (w.nationOf(p.getUUID()) == null) dev.octocraft.world.TerritoryService.createNation(p, "Path Blue", 0x3B6FD9, "german");
            var d = fieldDiv(s, w.nationOf(p.getUUID()).id, "Path Armour", X, Z, "medium_tank", "medium_tank", "medium_tank",
                    "mechanised_infantry", "mechanised_infantry");
            d.facing = -90;
            pathDiv = d.id;
        })));
        st.add(step(100, (mc, s) -> s.execute(() -> pathLog(s, "unpacked", X, Z))));
        st.add(step(110, (mc, s) -> s.execute(() -> dev.octocraft.war.Command.handle(player(s), dev.octocraft.war.Command.Op.ORDER,
                List.of(pathDiv.toString()), List.of(X + 140, Z), "MOVE", false))));
        for (int t = 160; t <= 1500; t += 60) {
            final int tt = t;
            st.add(step(t, (mc, s) -> s.execute(() -> {
                pathLog(s, (tt - 110) / 20 + " s", X, Z);
                var w = dev.octocraft.world.OctoWorldData.get(s).state;
                for (var d : w.divisions) if (d.id.equals(pathDiv)) player(s).teleportTo(s.overworld(), d.x - 10, -30, d.z - 60, 0, 35);
            })));
        }
        st.add(step(500, (mc, s) -> shot(mc, "oc_pathing_wall")));
        st.add(step(900, (mc, s) -> shot(mc, "oc_pathing_through")));
        return st;
    }

    // ---------------------------------------------------------------- military pathfinding (war.March): milpath

    /** what the watcher saw of one division on the march (checked once a second on the server) */
    private static final class MilTrack {
        final java.util.UUID id;
        final String lane;
        int deep, inside, still, maxStill;
        String insideAt = "";
        double lastX = Double.NaN, lastZ, walked;
        /** boxes it must never stand in (x1, z1, x2, z2): houses, a cliff-sided mesa */
        final List<double[]> forbid = new ArrayList<>();
        /** an x-span of river: the z where it stood while inside it (NaN: never) */
        double riverLo = Double.NaN, riverHi = Double.NaN, crossedZ = Double.NaN;
        /** waypoints to pass in order (within 6 blocks), and how many have been */
        final List<double[]> visits = new ArrayList<>();
        int visited;
        boolean routed;
        double nearestFoe = Double.MAX_VALUE, farthestFoe;
        java.util.UUID foe;

        MilTrack(java.util.UUID id, String lane) { this.id = id; this.lane = lane; }
    }

    private static final java.util.Map<java.util.UUID, MilTrack> MIL = new java.util.LinkedHashMap<>();
    private static boolean milOn;
    private static double milMsSum;
    private static int milMsN;

    /** once a second, just after the field second: where each tracked division stands */
    private static void milWatch(MinecraftServer s) {
        if (!milOn) return;
        var level = s.overworld();
        if (level.getGameTime() % 20 != 1) return;
        milMsSum += dev.octocraft.war.Field.LAST_MS;
        milMsN++;
        for (MilTrack t : MIL.values()) {
            var d = byId(s, t.id);
            if (d == null || !d.placed || d.stationed()) continue;
            if (!dev.octocraft.war.March.land(level, d.x, d.z)) {
                t.deep++;
                StringBuilder r = new StringBuilder();
                if (d.route != null) for (double[] q : d.route.points()) r.append(String.format(" %.1f,%.1f", q[0] - 1_300_000, q[1]));
                log(String.format("milpath: %s in deep water at %.2f,%.2f (%s %s) route%s", t.lane, d.x - 1_300_000, d.z, d.order.type, d.status, r));
            }
            for (double[] b : t.forbid)
                if (d.x >= b[0] && d.x <= b[2] && d.z >= b[1] && d.z <= b[3]) { t.inside++; t.insideAt = Math.round(d.x) + "," + Math.round(d.z); }
            if (!Double.isNaN(t.riverLo) && d.x >= t.riverLo && d.x <= t.riverHi) t.crossedZ = d.z;
            if (!Double.isNaN(t.lastX)) {
                double m = Math.hypot(d.x - t.lastX, d.z - t.lastZ);
                t.walked += m;
                boolean marching = d.order.type.moves() && d.order.next() != null && d.status == dev.octocraft.war.Division.Status.MOVING;
                t.still = marching && m < 0.2 ? t.still + 1 : 0;
                t.maxStill = Math.max(t.maxStill, t.still);
            }
            t.lastX = d.x;
            t.lastZ = d.z;
            if (t.visited < t.visits.size()) {
                double[] v = t.visits.get(t.visited);
                if (Math.hypot(d.x - v[0], d.z - v[1]) < 6) t.visited++;
            }
            if (d.routing || d.order.type == dev.octocraft.war.Order.Type.FALL_BACK) t.routed = true;
            if (t.foe != null) {
                var f = byId(s, t.foe);
                if (f != null) {
                    double r = Math.hypot(d.x - f.x, d.z - f.z);
                    t.nearestFoe = Math.min(t.nearestFoe, r);
                    if (t.routed) t.farthestFoe = Math.max(t.farthestFoe, r);
                }
            }
        }
    }

    private static void milFill(net.minecraft.server.level.ServerLevel l, int x1, int y1, int z1, int x2, int y2, int z2,
                                net.minecraft.world.level.block.state.BlockState b) {
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int x = Math.min(x1, x2); x <= Math.max(x1, x2); x++)
            for (int z = Math.min(z1, z2); z <= Math.max(z1, z2); z++)
                for (int y = Math.min(y1, y2); y <= Math.max(y1, y2); y++) l.setBlock(p.set(x, y, z), b, 2 | 16);
    }

    /** loads and holds the chunks of an area (blocks) for the march tests */
    private static void milLoad(MinecraftServer s, int x1, int z1, int x2, int z2, boolean on) {
        var l = s.overworld();
        for (int cx = x1 >> 4; cx <= x2 >> 4; cx++)
            for (int cz = z1 >> 4; cz <= z2 >> 4; cz++) {
                if (on) l.getChunk(cx, cz);
                l.setChunkForced(cx, cz, on);
            }
    }

    /** a river along z (x1..x2 wide, z1..z2 long), three deep, in the flat world's ground */
    private static void milRiver(net.minecraft.server.level.ServerLevel l, int x1, int x2, int z1, int z2) {
        milFill(l, x1, -63, z1, x2, -61, z2, net.minecraft.world.level.block.Blocks.WATER.defaultBlockState());
    }

    private static void milGo(dev.octocraft.war.Division d, double x, double z) {
        var o = new dev.octocraft.war.Order(dev.octocraft.war.Order.Type.MOVE);
        o.points.add(new double[] {x, z});
        d.order = o;
    }

    /**
     * milpath: the divisions' march routes over built terrain (war.March), each lane its own course in loaded ground:
     * a river crossed by its bridge, a river crossed at its ford, a lake gone round, a cliff-sided mesa gone round and
     * climbed by its ramp, a wood marched through (slower), a town's streets, a bay along the coast, an island refused,
     * a large army (20 divisions and 4 detachments) round a lake together, an order queue's waypoints over a bridge, a
     * march to a barracks over a bridge, a general's offensive over a bridge, and a rout round a lake away from the
     * enemy. None may stand in deep water, inside a house or on the cliffs, or stall; the field second is timed.
     */
    private static List<Step> milPathSteps() {
        List<Step> st = new ArrayList<>();
        final int X = 1_300_000;
        final int[] LZ = new int[13];
        for (int i = 0; i < LZ.length; i++) LZ[i] = i * 400;
        boolean[] ok = {true};
        var check = checker("milpath", ok);
        java.util.UUID[] nat = new java.util.UUID[3];                     // path nation, red, the station town
        java.util.List<java.util.UUID> army = new ArrayList<>();
        long[] t0 = {0};
        var W = net.minecraft.world.level.block.Blocks.WATER.defaultBlockState();
        var STONE = net.minecraft.world.level.block.Blocks.STONE.defaultBlockState();
        var GRASS = net.minecraft.world.level.block.Blocks.GRASS_BLOCK.defaultBlockState();
        var PLANKS = net.minecraft.world.level.block.Blocks.OAK_PLANKS.defaultBlockState();
        var LEAVES = net.minecraft.world.level.block.Blocks.OAK_LEAVES.defaultBlockState()
                .setValue(net.minecraft.world.level.block.LeavesBlock.PERSISTENT, true);
        var LOG = net.minecraft.world.level.block.Blocks.OAK_LOG.defaultBlockState();
        var BRICK = net.minecraft.world.level.block.Blocks.BRICKS.defaultBlockState();
        var DIRT = net.minecraft.world.level.block.Blocks.DIRT.defaultBlockState();
        st.add(step(0, (mc, s) -> s.execute(() -> {
            MIL.clear();
            milOn = false;
            MILWOOD[0] = 0; MILWOOD[1] = 0;
            command(s, "gamemode creative");
            command(s, "time set noon");
            player(s).teleportTo(s.overworld(), X - 2500, 100, 0, 0, 0);     // no soldiers unpacked: the field model alone
            for (int i = 0; i < LZ.length; i++) {
                int lo = i == 9 ? -80 : i == 12 ? -200 : -40, hi = i == 9 ? 340 : 200, half = i == 9 ? 130 : 100;
                milLoad(s, X + lo, LZ[i] - half, X + hi, LZ[i] + half, true);
            }
        })));
        st.add(step(20, (mc, s) -> s.execute(() -> {
            var l = s.overworld();
            // 0: a river with a bridge 40 blocks off the straight way
            milRiver(l, X + 50, X + 61, LZ[0] - 90, LZ[0] + 90);
            milFill(l, X + 50, -61, LZ[0] + 40, X + 61, -61, LZ[0] + 42, PLANKS);
            // 1: a river, deep but for a ford (one block of water) 35 blocks off the way
            milRiver(l, X + 50, X + 61, LZ[1] - 90, LZ[1] + 90);
            milFill(l, X + 50, -63, LZ[1] - 40, X + 61, -62, LZ[1] - 31, DIRT);
            // 2: a round lake on the way
            for (int x = -36; x <= 36; x++)
                for (int z = -36; z <= 36; z++)
                    if (x * x + z * z <= 35 * 35) milFill(l, X + 60 + x, -63, LZ[2] + z, X + 60 + x, -61, LZ[2] + z, W);
            // 3: a mesa ten blocks high with sheer sides, a ramp up its south end
            milFill(l, X + 40, -60, LZ[3] - 50, X + 70, -52, LZ[3] + 50, STONE);
            milFill(l, X + 40, -51, LZ[3] - 50, X + 70, -51, LZ[3] + 50, GRASS);
            for (int k = 0; k < 30; k++) {                                     // rising 1 in 3 from z+80 to z+51
                int top = -61 + Math.max(1, (30 - k) / 3);
                milFill(l, X + 50, -60, LZ[3] + 51 + k, X + 60, top, LZ[3] + 51 + k, STONE);
            }
            // 4: a wood (leaves overhead, trunks) on the way
            milFill(l, X + 30, -57, LZ[4] - 60, X + 90, -56, LZ[4] + 60, LEAVES);
            for (int x = X + 32; x <= X + 88; x += 7)
                for (int z = LZ[4] - 58; z <= LZ[4] + 58; z += 7) milFill(l, x, -60, z, x, -58, z, LOG);
            // 5: a town: houses ten blocks square and six high, streets five wide between them
            for (int i = 0; i < 5; i++)
                for (int j = 0; j < 7; j++)
                    milFill(l, X + 30 + 15 * i, -60, LZ[5] - 50 + 15 * j, X + 39 + 15 * i, -55, LZ[5] - 41 + 15 * j, BRICK);
            // 6: a coast: the sea north of the way, a bay reaching across it
            milFill(l, X - 30, -63, LZ[6] + 30, X + 190, -61, LZ[6] + 95, W);
            milFill(l, X + 50, -63, LZ[6] - 60, X + 90, -61, LZ[6] + 30, W);
            // 7: an island in the sea
            milFill(l, X + 30, -63, LZ[7] - 70, X + 170, -61, LZ[7] + 70, W);
            milFill(l, X + 80, -63, LZ[7] - 10, X + 100, -61, LZ[7] + 10, DIRT);
            milFill(l, X + 80, -61, LZ[7] - 10, X + 100, -61, LZ[7] + 10, GRASS);
            // 8: the order queue's river and bridge
            milRiver(l, X + 60, X + 71, LZ[8] - 90, LZ[8] + 90);
            milFill(l, X + 60, -61, LZ[8] + 20, X + 71, -61, LZ[8] + 22, PLANKS);
            // 9: the army's lake
            for (int x = -41; x <= 41; x++)
                for (int z = -41; z <= 41; z++)
                    if (x * x + z * z <= 40 * 40) milFill(l, X + 130 + x, -63, LZ[9] + z, X + 130 + x, -61, LZ[9] + z, W);
            // 10: the barracks town's river and bridge; 11: the general's
            milRiver(l, X + 60, X + 71, LZ[10] - 90, LZ[10] + 90);
            milFill(l, X + 60, -61, LZ[10] - 32, X + 71, -61, LZ[10] - 30, PLANKS);
            milRiver(l, X + 60, X + 71, LZ[11] - 90, LZ[11] + 90);
            milFill(l, X + 60, -61, LZ[11] + 30, X + 71, -61, LZ[11] + 32, PLANKS);
            // 12: a lake behind the line that breaks
            milFill(l, X - 130, -63, LZ[12] - 45, X - 20, -61, LZ[12] + 45, W);
            dev.octocraft.war.March.forget();
            log("milpath: ground built");
        })));
        st.add(step(60, (mc, s) -> s.execute(() -> {
            var w = dev.octocraft.world.OctoWorldData.get(s).state;
            ServerPlayer p = player(s);
            if (w.nationOf(p.getUUID()) == null) dev.octocraft.world.TerritoryService.createNation(p, "Blueland", 0x3B6FD9, "british");
            var blue = w.nationOf(p.getUUID());
            var red = testNation(s, "Pathfoe", "french", 0xAA2222);
            w.setRelation(blue.id, red.id, dev.octocraft.world.Relation.WAR);
            nat[0] = blue.id; nat[1] = red.id;
            blue.treasury = Math.max(blue.treasury, 100000);
            java.util.function.BiFunction<String, double[], dev.octocraft.war.Division> mk = (name, at) -> {
                var d = fieldDiv(s, blue.id, name, at[0], at[1], LI, LI, LI, LI);
                d.foot = Drill.Form.COLUMN;                                   // a march column
                MIL.put(d.id, new MilTrack(d.id, name));
                return d;
            };
            // 0 bridge, 1 ford, 2 lake, 3 mesa (round it, and up its ramp), 4 wood (and a twin on open ground), 5 town,
            // 6 coast, 7 island
            var b0 = mk.apply("Path Bridge", new double[] {X, LZ[0]});
            milGo(b0, X + 110, LZ[0]);
            MIL.get(b0.id).riverLo = X + 52; MIL.get(b0.id).riverHi = X + 59;
            var b1 = mk.apply("Path Ford", new double[] {X, LZ[1]});
            milGo(b1, X + 110, LZ[1]);
            MIL.get(b1.id).riverLo = X + 52; MIL.get(b1.id).riverHi = X + 59;
            var b2 = mk.apply("Path Lake", new double[] {X, LZ[2]});
            milGo(b2, X + 120, LZ[2]);
            var b3 = mk.apply("Path Round Mesa", new double[] {X, LZ[3]});
            milGo(b3, X + 110, LZ[3]);
            MIL.get(b3.id).forbid.add(new double[] {X + 42.5, LZ[3] - 47.5, X + 68.5, LZ[3] + 48.5});   // (a counter may graze an edge)
            var b3b = mk.apply("Path Up Mesa", new double[] {X, LZ[3] + 10});
            milGo(b3b, X + 55, LZ[3]);
            // it must come up the ramp: never over the mesa's west, north or east edge
            MIL.get(b3b.id).forbid.add(new double[] {X + 40.5, LZ[3] - 49.5, X + 43.5, LZ[3] + 50.5});
            MIL.get(b3b.id).forbid.add(new double[] {X + 40.5, LZ[3] - 49.5, X + 70.5, LZ[3] - 46.5});
            MIL.get(b3b.id).forbid.add(new double[] {X + 67.5, LZ[3] - 49.5, X + 70.5, LZ[3] + 50.5});
            var b4 = mk.apply("Path Wood", new double[] {X, LZ[4]});
            milGo(b4, X + 120, LZ[4]);
            var b4b = mk.apply("Path Open", new double[] {X, LZ[4] + 150});
            milGo(b4b, X + 120, LZ[4] + 150);
            var b5 = mk.apply("Path Town", new double[] {X, LZ[5] + 2});
            milGo(b5, X + 130, LZ[5] + 2);
            for (int i = 0; i < 5; i++)
                for (int j = 0; j < 7; j++)
                    MIL.get(b5.id).forbid.add(new double[] {X + 32.5 + 15 * i, LZ[5] - 47.5 + 15 * j, X + 37.5 + 15 * i, LZ[5] - 42.5 + 15 * j});   // (a counter may graze a corner)
            var b6 = mk.apply("Path Coast", new double[] {X, LZ[6]});
            milGo(b6, X + 150, LZ[6]);
            var b7 = mk.apply("Path Island", new double[] {X, LZ[7]});
            milGo(b7, X + 90, LZ[7]);
            // 8: an order queue over the bridge: A, then B over the river, then C
            var q = mk.apply("Path Queue", new double[] {X, LZ[8]});
            var C = dev.octocraft.war.Command.Op.ORDER;
            List<String> sel = List.of(q.id.toString());
            dev.octocraft.war.Command.handle(p, C, sel, List.of(X + 30.0, LZ[8] + 40.0), "MOVE", false);
            dev.octocraft.war.Command.handle(p, C, sel, List.of(X + 110.0, LZ[8] + 40.0), "MOVE", true);
            dev.octocraft.war.Command.handle(p, C, sel, List.of(X + 110.0, LZ[8] - 60.0), "MOVE", true);
            MilTrack qt = MIL.get(q.id);
            qt.visits.add(new double[] {X + 30, LZ[8] + 40});
            qt.visits.add(new double[] {X + 110, LZ[8] + 40});
            qt.visits.add(new double[] {X + 110, LZ[8] - 60});
            qt.riverLo = X + 62; qt.riverHi = X + 69;
            check.accept(q.order.chain().size() == 3, "three orders queued: " + q.order.chain().size());
            // 9: the army: twenty divisions in a block and four detachments, all sent round the lake together
            army.clear();
            for (int i = 0; i < 20; i++) {
                var d = mk.apply("Path Army " + (i + 1), new double[] {X - 60 + (i % 4) * 15, LZ[9] - 60 + (i / 4) * 30});
                army.add(d.id);
            }
            long now = s.overworld().getGameTime();
            for (int i = 0; i < 4; i++) {
                var r = dev.octocraft.war.Detachments.split(s, w, byId(s, army.get(i)), "UNIT:0", now);
                if (r.made() != null) { army.add(r.made().id); MIL.put(r.made().id, new MilTrack(r.made().id, r.made().name)); }
                else log("milpath: split " + r.error());
            }
            check.accept(army.size() == 24, "twenty divisions and four detachments: " + army.size());
            dev.octocraft.war.Command.handle(p, C, army.stream().map(Object::toString).toList(), List.of(X + 280.0, (double) LZ[9]), "MOVE|width=240", false);
            // 10: march to a barracks over the river
            TownRecord town = testCity(s, new BlockPos(X + 170, 0, LZ[10]), "Pathburg", false, "barracks", "workers_housing");
            giveTown(s, "Pathburg", blue.id);
            town = townNamed(s, "Pathburg");
            nat[2] = town.id();
            TownState ts = TownData.get(s).state(town.id());
            ts.population = 2000;
            TownService.recompute(ts);
            var sd = mk.apply("Path Station", new double[] {X, LZ[10]});
            sd.home = town.id();
            String se = dev.octocraft.war.Barracks.station(s, w, sd, town.id().toString());
            check.accept(se == null, "ordered to Pathburg's barracks: " + se);
            MIL.get(sd.id).riverLo = X + 62; MIL.get(sd.id).riverHi = X + 69;
            // 11: a general's offensive over the bridge against a militia company
            dev.octocraft.war.Operations.raise(s, w, blue, "Path Finder");
            var g = w.generals.getLast();
            var g1 = mk.apply("Path Gen 1", new double[] {X, LZ[11] - 10});
            var g2 = mk.apply("Path Gen 2", new double[] {X, LZ[11] + 10});
            dev.octocraft.war.Operations.assign(w, blue, g.id.toString(), g1.id.toString());
            dev.octocraft.war.Operations.attach(w, blue, g.id.toString(), g2.id.toString());
            var foe = fieldDiv(s, red.id, "Path Militia", X + 130, LZ[11], "militia");
            foe.order = dev.octocraft.war.Order.hold();
            foe.equipment = 0.4;
            String oe = dev.octocraft.war.Operations.operation(s, w, blue, g.id.toString(), "OFFENSIVE|" + (X + 130) + "|" + LZ[11] + "|" + foe.id);
            check.accept(oe == null, "the offensive given: " + oe);
            for (var gd : List.of(g1, g2)) {
                MilTrack t = MIL.get(gd.id);
                t.riverLo = X + 62; t.riverHi = X + 69; t.foe = foe.id;   // (inside the banks)
            }
            // 12: a shaken line, a lake behind it, a strong enemy attacking from the east: it breaks and runs round the lake
            var rf = mk.apply("Path Rout", new double[] {X, LZ[12]});
            rf.foot = Drill.Form.LINE;
            rf.order = dev.octocraft.war.Order.hold();
            rf.org = rf.orgMax() * 0.14;
            var ra = fieldDiv(s, red.id, "Path Attacker", X + 45, LZ[12], LI, LI, LI, LI, LI, LI, LI, LI);
            var ao = new dev.octocraft.war.Order(dev.octocraft.war.Order.Type.ATTACK);
            ao.points.add(new double[] {rf.x, rf.z});
            ao.target = rf.id;
            ra.order = ao;
            MIL.get(rf.id).foe = ra.id;
            dev.octocraft.war.March.STUCK = 0;
            dev.octocraft.war.March.REFUSED = 0;
            dev.octocraft.war.March.SEARCHES = 0;
            dev.octocraft.war.March.EXPANDED = 0;
            dev.octocraft.war.Field.MAX_MS = 0;
            milMsSum = 0; milMsN = 0;
            t0[0] = s.overworld().getGameTime();
            milOn = true;
            command(s, "tick rate 100");
            log("milpath: " + MIL.size() + " divisions marching");
        })));
        for (int t = 560; t <= 3260; t += 500) {        // (the client keeps 20 ticks a second while the server runs at 100: 500 steps are about 125 s of march)
            final int tt = t;
            st.add(step(t, (mc, s) -> s.execute(() -> {
                StringBuilder b = new StringBuilder(String.format("milpath: %d s: field second %.2f ms (max %.1f, mean %.2f), %d searches, %d cells, stuck %d, refused %d |",
                        (s.overworld().getGameTime() - t0[0]) / 20, dev.octocraft.war.Field.LAST_MS, dev.octocraft.war.Field.MAX_MS,
                        milMsN == 0 ? 0 : milMsSum / milMsN, dev.octocraft.war.March.SEARCHES, dev.octocraft.war.March.EXPANDED,
                        dev.octocraft.war.March.STUCK, dev.octocraft.war.March.REFUSED));
                for (MilTrack k : MIL.values()) {
                    if (k.lane.startsWith("Path Army") && !k.lane.equals("Path Army 1")) continue;
                    var d = byId(s, k.id);
                    if (d != null) b.append(String.format(" [%s %.0f,%.0f %s%s]", k.lane.substring(5), d.x - X, d.z % 400 > 200 ? d.z % 400 - 400 : d.z % 400,
                            d.order.type, d.stationed() ? " in barracks" : ""));
                }
                log(b.toString());
            })));
        }
        st.add(step(3300, (mc, s) -> s.execute(() -> {
            command(s, "tick rate 20");
            milOn = false;
            var w = dev.octocraft.world.OctoWorldData.get(s).state;
            log(String.format("milpath: %d s of march", (s.overworld().getGameTime() - t0[0]) / 20));
            java.util.function.Function<String, dev.octocraft.war.Division> named = n -> {
                for (MilTrack k : MIL.values()) if (k.lane.equals(n)) return byId(s, k.id);
                return null;
            };
            java.util.function.Function<String, MilTrack> track = n -> MIL.values().stream().filter(k -> k.lane.equals(n)).findFirst().orElse(null);
            java.util.function.BiFunction<String, double[], Boolean> at = (n, xz) -> {
                var d = named.apply(n);
                return d != null && Math.hypot(d.x - xz[0], d.z - xz[1]) < 6 && !d.order.type.moves();
            };
            int deep = 0, inside = 0;
            for (MilTrack k : MIL.values()) {
                if (k.deep > 0) log("milpath: WRONG " + k.lane + " stood in deep water " + k.deep + " s");
                if (k.inside > 0) log("milpath: WRONG " + k.lane + " stood inside a wall or on a cliff " + k.inside + " s, at " + k.insideAt);
                deep += k.deep;
                inside += k.inside;
            }
            check.accept(deep == 0, "no division in deep water");
            check.accept(inside == 0, "none through a house or up a cliff");
            check.accept(at.apply("Path Bridge", new double[] {X + 110, LZ[0]}), "over the river and there");
            MilTrack tb = track.apply("Path Bridge");
            check.accept(Math.abs(tb.crossedZ - (LZ[0] + 41)) <= 3, "crossed by the bridge (z " + Math.round(tb.crossedZ - LZ[0]) + ", bridge at 40..42)");
            MilTrack tf = track.apply("Path Ford");
            check.accept(at.apply("Path Ford", new double[] {X + 110, LZ[1]}), "over the ford and there");
            check.accept(tf.crossedZ >= LZ[1] - 42 && tf.crossedZ <= LZ[1] - 29, "crossed at the ford (z " + Math.round(tf.crossedZ - LZ[1]) + ", ford at -40..-31)");
            MilTrack tl = track.apply("Path Lake");
            check.accept(at.apply("Path Lake", new double[] {X + 120, LZ[2]}) && tl.walked < 120 * 1.6,
                    "round the lake and there (" + Math.round(tl.walked) + " blocks for 120)");
            check.accept(at.apply("Path Round Mesa", new double[] {X + 110, LZ[3]}), "round the mesa and there");
            var up = named.apply("Path Up Mesa");
            check.accept(at.apply("Path Up Mesa", new double[] {X + 55, LZ[3]}), "up the ramp onto the mesa: at "
                    + (up == null ? "-" : Math.round(up.x - X) + "," + Math.round(up.z - LZ[3]) + " " + up.order.type));
            var wood = named.apply("Path Wood");
            check.accept(dev.octocraft.war.Field.terrain(s.overworld(), X + 60, LZ[4], List.of()) == dev.octocraft.war.Field.Terrain.FOREST,
                    "the wood is Forest to the field");
            check.accept(at.apply("Path Wood", new double[] {X + 120, LZ[4]}) && at.apply("Path Open", new double[] {X + 120, LZ[4] + 150}),
                    "through the wood and over open ground, both there");
            check.accept(MILWOOD[0] > 0 && MILWOOD[1] > MILWOOD[0], "the wood is slower: open ground there at " + MILWOOD[0] + " s, the wood at " + MILWOOD[1] + " s");
            check.accept(at.apply("Path Town", new double[] {X + 130, LZ[5] + 2}), "through the town's streets and there");
            check.accept(at.apply("Path Coast", new double[] {X + 150, LZ[6]}), "along the coast round the bay and there");
            var isl = named.apply("Path Island");
            check.accept(isl != null && !isl.order.type.moves() && dev.octocraft.war.March.REFUSED >= 1
                    && dev.octocraft.war.March.land(s.overworld(), isl.x, isl.z) && Math.abs(isl.x - (X + 90)) > 15,
                    "the island refused (no way by land), halted ashore: " + (isl == null ? "-" : Math.round(isl.x - X) + "," + Math.round(isl.z - LZ[7])));
            MilTrack tq = track.apply("Path Queue");
            check.accept(tq.visited == 3 && at.apply("Path Queue", new double[] {X + 110, LZ[8] - 60}), "the order queue's three waypoints in turn: " + tq.visited);
            check.accept(Math.abs(tq.crossedZ - (LZ[8] + 21)) <= 3, "the queue crossed by its bridge (z " + Math.round(tq.crossedZ - LZ[8]) + ")");
            int there = 0, stillMax = 0;
            for (var id : army) {
                var d = byId(s, id);
                if (d != null && !d.order.type.moves() && d.x > X + 200) there++;
                MilTrack k = MIL.get(id);
                if (k != null) stillMax = Math.max(stillMax, k.maxStill);
            }
            check.accept(there >= army.size() - 1, "the army is through: " + there + " of " + army.size() + " past the lake and halted");
            var stn = named.apply("Path Station");
            MilTrack ts = track.apply("Path Station");
            check.accept(stn != null && nat[2].equals(stn.station), "marched to Pathburg's barracks and went in: " + (stn == null ? "-" : stn.station + " " + stn.order.type));
            check.accept(Math.abs(ts.crossedZ - (LZ[10] - 31)) <= 3, "by the bridge (z " + Math.round(ts.crossedZ - LZ[10]) + ")");
            MilTrack gt1 = track.apply("Path Gen 1"), gt2 = track.apply("Path Gen 2");
            check.accept(Math.min(gt1.nearestFoe, gt2.nearestFoe) <= dev.octocraft.war.Field.CONTACT,
                    "the general's offensive reached the enemy over the river: nearest " + Math.round(Math.min(gt1.nearestFoe, gt2.nearestFoe)));
            check.accept(Math.abs(gt1.crossedZ - (LZ[11] + 31)) <= 4 || Double.isNaN(gt1.crossedZ) && Math.abs(gt2.crossedZ - (LZ[11] + 31)) <= 4,
                    "by the bridge (z " + Math.round(gt1.crossedZ - LZ[11]) + " / " + Math.round(gt2.crossedZ - LZ[11]) + ")");
            MilTrack tr = track.apply("Path Rout");
            var rout = named.apply("Path Rout");
            check.accept(tr.routed && tr.farthestFoe > dev.octocraft.war.Field.CONTACT * 2,
                    "the broken line ran away from the enemy, round the lake: got " + Math.round(tr.farthestFoe) + " blocks off"
                            + (rout == null ? " (destroyed)" : " at " + Math.round(rout.x - X) + "," + Math.round(rout.z - LZ[12])));
            for (MilTrack k : MIL.values()) stillMax = Math.max(stillMax, k.maxStill);
            check.accept(dev.octocraft.war.March.STUCK == 0 && stillMax < 30, "no division stuck: " + dev.octocraft.war.March.STUCK
                    + " gave up, longest stand on the march " + stillMax + " s (" + dev.octocraft.war.March.LAST_TROUBLE + ")");
            double mean = milMsN == 0 ? 0 : milMsSum / milMsN;
            log(String.format("milpath: field second with %d divisions: mean %.2f ms, max %.1f ms; %d route searches, %d cells expanded",
                    MIL.size() + 2, mean, dev.octocraft.war.Field.MAX_MS, dev.octocraft.war.March.SEARCHES, dev.octocraft.war.March.EXPANDED));
            check.accept(mean < 15 && dev.octocraft.war.Field.MAX_MS < 250, String.format("the field second stays cheap: mean %.2f ms, max %.1f ms", mean, dev.octocraft.war.Field.MAX_MS));
            // tidy: the test's divisions and general off the field, the chunks let go
            w.divisions.removeIf(d -> MIL.containsKey(d.id) || d.nation.equals(nat[1]));
            for (int i = 0; i < LZ.length; i++) {
                int lo = i == 9 ? -80 : i == 12 ? -200 : -40, hi = i == 9 ? 340 : 200, half = i == 9 ? 130 : 100;
                milLoad(s, X + lo, LZ[i] - half, X + hi, LZ[i] + half, false);
            }
            pass("milpath", ok[0], "bridge, ford, lake, mesa, wood, town, coast, island, army of 24, queue, barracks, general, rout");
        })));
        // the wood against open ground: when each got there
        for (int t = 100; t <= 3280; t += 20) {
            st.add(step(t, (mc, s) -> s.execute(() -> {
                if (!milOn) return;
                for (MilTrack k : MIL.values()) {
                    int i = k.lane.equals("Path Open") ? 0 : k.lane.equals("Path Wood") ? 1 : -1;
                    if (i < 0 || MILWOOD[i] > 0) continue;
                    var d = byId(s, k.id);
                    if (d != null && !d.order.type.moves()) MILWOOD[i] = (int) ((s.overworld().getGameTime() - t0[0]) / 20);
                }
            })));
        }
        return st;
    }

    private static final int[] MILWOOD = new int[2];

    private static String kitTown(MinecraftServer s) { return townNamed(s, "Depotburg") != null ? "Depotburg" : "Parkstadt"; }

    private static void shot(Minecraft mc, String name) {
        Screenshot.grab(mc.gameDirectory, name + ".png", mc.getMainRenderTarget(), msg -> Octocraft.LOGGER.info("DEVTEST screenshot {}", name));
    }

    private DevDriver() {}

    /** a few heavy explosions on a building, to give the repair test something to mend */
    private static void blast(net.minecraft.server.level.ServerLevel level, net.minecraft.core.BlockPos origin) {
        java.util.Random r = new java.util.Random(7);
        for (int k = 0; k < 3; k++) {
            net.minecraft.core.BlockPos p = origin.offset(r.nextInt(12) - 2, 2, r.nextInt(12) - 2);
            level.explode(null, p.getX(), level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, p.getX(), p.getZ()),
                    p.getZ(), 4.5f, net.minecraft.world.level.Level.ExplosionInteraction.TNT);
        }
    }

    // ---------------------------------------------------------------- subjects (C31): vassalise, submit, independence

    /** a nation run by nobody (no player leads it), for the diplomacy tests */
    private static dev.octocraft.world.Nation dummyNation(MinecraftServer s, String name, int colour) {
        var w = dev.octocraft.world.OctoWorldData.get(s).state;
        var n = new dev.octocraft.world.Nation(java.util.UUID.randomUUID(), name, colour, java.util.UUID.randomUUID());
        n.culture = "british";
        w.nations.put(n.id, n);
        return n;
    }

    private static dev.octocraft.world.diplo.Offer testOffer(MinecraftServer s, dev.octocraft.world.diplo.Offer.Kind kind, java.util.UUID from,
                                                             java.util.UUID to, java.util.UUID subject, int days) {
        var o = new dev.octocraft.world.diplo.Offer(java.util.UUID.randomUUID(), kind, from, to, new long[0], new long[0], subject, "", days,
                s.overworld().getGameTime() + 24000);
        dev.octocraft.world.OctoWorldData.get(s).state.offers.add(o);
        return o;
    }

    /**
     * subjects (C31): a demand for submission and an offer of submission accepted; subjects can't take subjects or
     * declare wars of their own; they join their overlord's wars; the state survives a save; independence means war
     * with the overlord. (Extended below with the map look, the peace term and tribute.)
     */
    private static List<Step> subjectSteps() {
        List<Step> st = new ArrayList<>();
        boolean[] ok = {true};
        java.util.UUID[] ids = new java.util.UUID[4];               // overlord (the player's), vassal, submitter, enemy
        java.util.function.BiConsumer<Boolean, String> check = (good, what) -> {
            log("subjects: " + (good ? "ok " : "WRONG ") + what);
            if (!good) ok[0] = false;
        };
        st.add(step(0, (mc, s) -> s.execute(() -> {
            var w = dev.octocraft.world.OctoWorldData.get(s).state;
            ServerPlayer p = player(s);
            if (w.nationOf(p.getUUID()) == null) dev.octocraft.world.TerritoryService.createNation(p, "Subject Lord", 0x3B6FD9, "british");
            var lord = w.nationOf(p.getUUID());
            if (w.overlordOf(lord.id) != null) w.agreements.removeIf(g -> g.type() == dev.octocraft.world.diplo.AgreementType.SUBJECT && g.involves(lord.id));
            var vassal = dummyNation(s, "Vassalia", 0xC8A040);
            var submitter = dummyNation(s, "Submitia", 0x40A0C8);
            var enemy = dummyNation(s, "Foeland", 0xA03030);
            ids[0] = lord.id; ids[1] = vassal.id; ids[2] = submitter.id; ids[3] = enemy.id;
            // vassalise: we demand, they accept
            var o1 = testOffer(s, dev.octocraft.world.diplo.Offer.Kind.VASSALISE, lord.id, vassal.id, null, 0);
            var r1 = dev.octocraft.world.diplo.DiplomacyService.accept(s, w, vassal, o1);
            check.accept(r1 == null && lord.id.equals(w.overlordOf(vassal.id)), "Vassalia accepted the demand: overlord " + w.overlordOf(vassal.id));
            check.accept(w.relation(lord.id, vassal.id) == dev.octocraft.world.Relation.ALLIANCE, "overlord and subject are allied");
            // submit: they offer, we accept
            var o2 = testOffer(s, dev.octocraft.world.diplo.Offer.Kind.SUBMIT, submitter.id, lord.id, null, 0);
            var r2 = dev.octocraft.world.diplo.DiplomacyService.accept(s, w, lord, o2);
            check.accept(r2 == null && lord.id.equals(w.overlordOf(submitter.id)), "Submitia's offer of submission accepted");
            check.accept(w.hasSubjects(lord.id) && !w.hasSubjects(vassal.id), "the overlord has subjects, the subject none");
            // a subject can't take a subject of its own, nor declare war
            var o3 = testOffer(s, dev.octocraft.world.diplo.Offer.Kind.VASSALISE, vassal.id, enemy.id, null, 0);
            var r3 = dev.octocraft.world.diplo.DiplomacyService.accept(s, w, enemy, o3);
            check.accept(r3 != null && w.overlordOf(enemy.id) == null, "a subject's demand for submission is refused (" + (r3 == null ? "" : r3.getString()) + ")");
            var r4 = dev.octocraft.world.diplo.DiplomacyService.declareWar(s, w, vassal, enemy, false);
            check.accept(r4 != null && w.relation(vassal.id, enemy.id) != dev.octocraft.world.Relation.WAR, "a subject can't declare war (" + (r4 == null ? "" : r4.getString()) + ")");
            // the overlord attacked: both subjects join
            var r5 = dev.octocraft.world.diplo.DiplomacyService.declareWar(s, w, enemy, lord, false);
            check.accept(r5 == null && w.relation(vassal.id, enemy.id) == dev.octocraft.world.Relation.WAR
                    && w.relation(submitter.id, enemy.id) == dev.octocraft.world.Relation.WAR, "both subjects joined their overlord's war");
            w.setRelation(enemy.id, lord.id, dev.octocraft.world.Relation.NEUTRAL);
            w.setRelation(enemy.id, vassal.id, dev.octocraft.world.Relation.NEUTRAL);
            w.setRelation(enemy.id, submitter.id, dev.octocraft.world.Relation.NEUTRAL);
            // land from the overlord to its subject
            long gc = net.minecraft.world.level.ChunkPos.asLong(90_001, 90_001), other = net.minecraft.world.level.ChunkPos.asLong(90_002, 90_001);
            w.claims.put(gc, lord.id);
            w.claims.put(other, enemy.id);
            var g1 = dev.octocraft.world.diplo.DiplomacyService.grantLand(s, w, lord, vassal, List.of(gc, other));
            check.accept(g1 == null && vassal.id.equals(w.claims.get(gc)) && enemy.id.equals(w.claims.get(other)), "the overlord's land passed to its subject, nobody else's");
            check.accept(dev.octocraft.world.diplo.DiplomacyService.grantLand(s, w, lord, enemy, List.of(gc)) != null, "land goes only to one's own subjects");
            check.accept(dev.octocraft.world.diplo.DiplomacyService.grantLand(s, w, vassal, lord, List.of(gc)) != null, "a subject can't grant land to its overlord this way");
            testCity(s, new BlockPos(480_000, 0, 0), "Grantham", false);
            giveTown(s, "Grantham", lord.id);
            var gt = townNamed(s, "Grantham");
            var wasCapital = lord.capital;
            lord.capital = gt.id();
            var centre = List.of(new net.minecraft.world.level.ChunkPos(gt.centre()).toLong());
            check.accept(dev.octocraft.world.diplo.DiplomacyService.grantLand(s, w, lord, vassal, centre) != null && lord.id.equals(townNamed(s, "Grantham").nation()), "the capital can't be given");
            lord.capital = wasCapital != null && !wasCapital.equals(gt.id()) ? wasCapital : java.util.UUID.randomUUID();
            var edge = gt.claims().stream().map(net.minecraft.world.level.ChunkPos::toLong).filter(c -> !c.equals(centre.getFirst())).findFirst().orElseThrow();
            check.accept(dev.octocraft.world.diplo.DiplomacyService.grantLand(s, w, lord, vassal, List.of(edge)) != null && lord.id.equals(w.claims.get(edge.longValue())), "a kept town keeps its land");
            homeDiv(s, lord.id, gt.id(), "Grantham Foot", 480_100, 0, LI);
            check.accept(dev.octocraft.world.diplo.DiplomacyService.grantLand(s, w, lord, vassal, centre) == null && vassal.id.equals(townNamed(s, "Grantham").nation())
                    && gt.claims().stream().allMatch(c -> vassal.id.equals(w.claims.get(c.toLong()))), "a town given by its centre goes whole, with its land");
            lord.capital = wasCapital;
            // the save round trip, and an agreement saved before tribute existed
            var back = dev.octocraft.world.WorldSnapshot.fromTag(w.toTag());
            check.accept(lord.id.equals(back.overlordOf(vassal.id)) && lord.id.equals(back.overlordOf(submitter.id))
                    && back.relation(lord.id, vassal.id) == dev.octocraft.world.Relation.ALLIANCE, "subjects survive a save and load");
            var g = w.agreement(dev.octocraft.world.diplo.AgreementType.SUBJECT, lord.id, vassal.id);
            var oldTag = g.toTag();
            oldTag.remove("tribute");
            var old = dev.octocraft.world.diplo.Agreement.fromTag(oldTag);
            check.accept(old.type() == dev.octocraft.world.diplo.AgreementType.SUBJECT && old.a().equals(lord.id), "an old subject agreement loads");
            // independence: Submitia breaks free, which is war with the overlord
            var r6 = dev.octocraft.world.diplo.DiplomacyService.independence(s, w, submitter);
            check.accept(w.overlordOf(submitter.id) == null && w.relation(submitter.id, lord.id) == dev.octocraft.world.Relation.WAR,
                    "Submitia declared independence: free, and at war with its overlord" + (r6 == null ? "" : " (" + r6.getString() + ")"));
            check.accept(lord.id.equals(w.overlordOf(vassal.id)), "Vassalia is still a subject");
            dev.octocraft.world.OctoWorldData.get(s).setDirty();
        })));
        // the map look: the overlord's colour in stripes, family rather than allies, "X (subject of Y)"
        st.add(step(10, (mc, s) -> s.execute(() -> {
            var w = dev.octocraft.world.OctoWorldData.get(s).state;
            var lord = w.nations.get(ids[0]);
            var vassal = w.nations.get(ids[1]);
            var enemy = w.nations.get(ids[3]);
            int dark = SubjectLook.fill(w, lord, vassal, false, 0, 0), light = SubjectLook.fill(w, lord, vassal, false, 0, SubjectLook.STRIPE);
            check.accept(dark == lord.colour && light == SubjectLook.lighter(lord.colour) && dark != vassal.colour,
                    String.format("political: subject drawn in the overlord's colour %06X striped with %06X (own colour %06X)", dark, light, vassal.colour));
            check.accept(SubjectLook.fill(w, lord, lord, false, 0, SubjectLook.STRIPE) == lord.colour, "the overlord's own land is not striped");
            int dip = SubjectLook.fill(w, lord, vassal, true, 0, 0);
            check.accept(dip == MapOverlayRenderer.OWN && MapOverlayRenderer.relationColour(w, lord, vassal) != MapOverlayRenderer.ALLY,
                    String.format("diplomacy: my subject in my colour %06X, not as an ally", dip));
            check.accept(SubjectLook.relation(w, vassal, lord) == SubjectLook.OVERLORD, "diplomacy from the subject: its overlord in the overlord colour");
            check.accept(SubjectLook.relation(w, enemy, vassal) == MapOverlayRenderer.NEUTRAL, "diplomacy from a third nation: the subject as itself (neutral), striped");
            String label = SubjectLook.label(w, vassal);
            check.accept(("Vassalia (subject of " + lord.name + ")").equals(label) && SubjectLook.label(w, lord) == null, "label: " + label);
            check.accept(SubjectLook.relationText(w, enemy, vassal).getString().contains(lord.name), "selection panel: " + SubjectLook.relationText(w, enemy, vassal).getString());
            // the "become our subject" peace term
            var pac = dummyNation(s, "Pacifica", 0x60A060);
            w.setRelation(lord.id, pac.id, dev.octocraft.world.Relation.WAR);
            var bad = testOffer(s, dev.octocraft.world.diplo.Offer.Kind.PEACE, vassal.id, pac.id, vassal.id, 5);
            w.setRelation(vassal.id, pac.id, dev.octocraft.world.Relation.WAR);
            var rb = dev.octocraft.world.diplo.DiplomacyService.accept(s, w, pac, bad);
            check.accept(rb != null && w.overlordOf(pac.id) == null && w.relation(vassal.id, pac.id) == dev.octocraft.world.Relation.WAR,
                    "a subject can't make a subject by peace (" + (rb == null ? "" : rb.getString()) + ")");
            w.setRelation(vassal.id, pac.id, dev.octocraft.world.Relation.NEUTRAL);
            var po = testOffer(s, dev.octocraft.world.diplo.Offer.Kind.PEACE, lord.id, pac.id, lord.id, 5);
            var rp = dev.octocraft.world.diplo.DiplomacyService.accept(s, w, pac, po);
            check.accept(rp == null && lord.id.equals(w.overlordOf(pac.id)) && w.relation(lord.id, pac.id) == dev.octocraft.world.Relation.ALLIANCE
                    && w.agreement(dev.octocraft.world.diplo.AgreementType.NON_AGGRESSION, lord.id, pac.id) == null,
                    "peace with the subject term: Pacifica is our subject, allied, no truce needed");
            var wp = dummyNation(s, "Whitepeace", 0x808080);
            w.setRelation(lord.id, wp.id, dev.octocraft.world.Relation.WAR);
            var po2 = testOffer(s, dev.octocraft.world.diplo.Offer.Kind.PEACE, lord.id, wp.id, null, 5);
            dev.octocraft.world.diplo.DiplomacyService.accept(s, w, wp, po2);
            check.accept(w.overlordOf(wp.id) == null && w.agreement(dev.octocraft.world.diplo.AgreementType.NON_AGGRESSION, lord.id, wp.id) != null,
                    "a plain peace still gives a truce and no subject");
            dev.octocraft.world.OctoWorldData.get(s).setDirty();
        })));
        // a look at it on the world map: the overlord's land and its subject's side by side
        final int SX = 30000 >> 4, SZ = -2000 >> 4;
        st.add(step(20, (mc, s) -> s.execute(() -> {
            var w = dev.octocraft.world.OctoWorldData.get(s).state;
            for (int i = 0; i < 30; i++)
                for (int j = 0; j < 20; j++) {
                    w.claims.put(ChunkPos.asLong(SX + i, SZ + j), ids[0]);
                    w.claims.put(ChunkPos.asLong(SX + 30 + i, SZ + j), ids[1]);
                }
            dev.octocraft.network.OctoNetwork.syncAll(s);
        })));
        st.add(step(50, (mc, s) -> {
            var snap = ClientState.snapshot;
            var me = snap.nations.get(ids[0]);
            var sub = snap.nations.get(ids[1]);
            check.accept(me != null && sub != null && SubjectLook.fill(snap, me, sub, false, 0, 0) == me.colour,
                    "client snapshot: the subject is drawn in the overlord's colour");
            log("subjects: label on the client " + (sub == null ? "-" : SubjectLook.label(snap, sub)));
            dev.octocraft.client.worldmap.WorldMapScreen.focus((SX + 30) * 16, (SZ + 10) * 16, 4);
            mc.setScreen(new dev.octocraft.client.worldmap.WorldMapScreen(null));
        }));
        st.add(step(110, (mc, s) -> shot(mc, "oc_subjects_map")));
        st.add(step(120, (mc, s) -> {
            mc.setScreen(null);
            s.execute(() -> {
                var w = dev.octocraft.world.OctoWorldData.get(s).state;
                for (int i = 0; i < 60; i++) for (int j = 0; j < 20; j++) w.claims.remove(ChunkPos.asLong(SX + i, SZ + j));
                dev.octocraft.network.OctoNetwork.syncAll(s);
            });
        }));
        // tribute (C30): a locked line from the subject's town to the overlord's; the goods really travel
        BlockPos lordAt = new BlockPos(190000, 0, 0), subAt = new BlockPos(190220, 0, 0);
        st.add(step(150, (mc, s) -> s.execute(() -> {
            ServerPlayer p = player(s);
            var w = dev.octocraft.world.OctoWorldData.get(s).state;
            ServerLevel level = s.overworld();
            foundTestTown(s, subAt, "british", "Vassalton");
            foundTestTown(s, lordAt, "british", "Lordsburg");
            int gx = ground.getX(), gz = ground.getZ();
            TownRecord a = townNamed(s, "Lordsburg"), b = townNamed(s, "Vassalton");
            log("subjects: depots " + placeAt(s, a, "supply_depot", gx - 20, gz - 22) + " " + placeAt(s, b, "supply_depot", subAt.getX() - 20, gz - 22));
            for (TownState ts : TownData.get(s).all())
                for (PlacedBuilding pb : ts.buildings) if (!pb.complete) BuildingTypes.get(pb.type).ifPresent(e -> TownService.finishSite(level, pb, e));
            List<Long> pts = List.of(dev.octocraft.world.Route.pack(gx - 40, gz - 36), dev.octocraft.world.Route.pack(subAt.getX() + 20, gz - 36));
            log("subjects: world road " + dev.octocraft.world.RouteService.build(p, "gravel_road", 3, pts));
            for (TownState ts : TownData.get(s).all()) for (var r : ts.roads) if (!r.complete) TownService.finishRoad(level, r);
            giveTown(s, "Vassalton", ids[1]);
            dev.octocraft.logistics.LogisticsService.invalidate();
            TownData.get(s).state(townNamed(s, "Vassalton").id()).stockpile.put("minecraft:oak_log", 500);
            TownData.get(s).state(a.id()).stockpile.remove("minecraft:oak_log");
            var lord = w.nations.get(ids[0]);
            // out of bounds first, then a fixed tribute of 40 logs a day
            var tooMuch = dev.octocraft.world.diplo.TributeService.set(s, w, lord, ids[1], 0, "minecraft:oak_log=5000");
            var badShare = dev.octocraft.world.diplo.TributeService.set(s, w, lord, ids[1], 60, "");
            check.accept(tooMuch != null && badShare != null, "out-of-bounds tribute refused (" + (tooMuch == null ? "" : tooMuch.getString())
                    + " / " + (badShare == null ? "" : badShare.getString()) + ")");
            var notMine = dev.octocraft.world.diplo.TributeService.set(s, w, lord, ids[2], 0, "minecraft:oak_log=10");
            check.accept(notMine != null, "no tribute from a nation that isn't our subject");
            var res = dev.octocraft.world.diplo.TributeService.set(s, w, lord, ids[1], 0, "minecraft:oak_log=40");
            var g = w.agreement(dev.octocraft.world.diplo.AgreementType.SUBJECT, ids[0], ids[1]);
            var l = g == null ? null : dev.octocraft.world.diplo.TributeService.line(w, g.id());
            check.accept(res == null && g != null && g.tribute() != null && l != null && l.locked() && l.nation.equals(ids[1])
                    && l.from.equals(townNamed(s, "Vassalton").id()) && l.to.equals(a.id()) && l.items.getOrDefault("minecraft:oak_log", 0) == 40,
                    "tribute set: a locked line of the subject's from Vassalton to Lordsburg, 40 logs a day" + (res == null ? "" : " (" + res.getString() + ")"));
            // the subject can't remove it (the player stands in for the subject's leader for a moment)
            var vassal = w.nations.get(ids[1]);
            lord.members.remove(p.getUUID());
            vassal.members.add(p.getUUID());
            dev.octocraft.logistics.LogisticsService.handle(p, dev.octocraft.logistics.LogisticsService.Op.REMOVE_LINE, "", "", "", l == null ? -1 : l.id, 0);
            vassal.members.remove(p.getUUID());
            lord.members.add(p.getUUID());
            check.accept(l != null && w.supplyLines.contains(l), "the subject could not remove the tribute line");
            // the term survives a save; a line saved before tribute loads unlocked
            var back = dev.octocraft.world.WorldSnapshot.fromTag(w.toTag());
            var bg = back.agreement(dev.octocraft.world.diplo.AgreementType.SUBJECT, ids[0], ids[1]);
            check.accept(bg != null && bg.tribute() != null && bg.tribute().goods.getOrDefault("minecraft:oak_log", 0) == 40
                    && back.supplyLines.stream().anyMatch(x -> g.id().equals(x.tribute)), "the tribute and its line survive a save");
            if (l != null) {
                var tag = l.toTag();
                tag.remove("tribute");
                check.accept(!dev.octocraft.world.SupplyLine.fromTag(tag).locked(), "an old supply line loads unlocked");
            }
            p.teleportTo(level, gx, ground.getY() + 30, gz - 80, 0f, 30f);
        })));
        int[] sentAt = {0};
        st.add(step(400, (mc, s) -> s.execute(() -> {
            var w = dev.octocraft.world.OctoWorldData.get(s).state;
            TownRecord b = townNamed(s, "Vassalton");
            int left = TownData.get(s).state(b.id()).stockpile.getOrDefault("minecraft:oak_log", 0);
            var f = w.freight.stream().filter(x -> x.from.equals(b.id()) && x.cargo.containsKey("minecraft:oak_log")).findFirst().orElse(null);
            var g = w.agreement(dev.octocraft.world.diplo.AgreementType.SUBJECT, ids[0], ids[1]);
            var l = g == null ? null : dev.octocraft.world.diplo.TributeService.line(w, g.id());
            log("subjects: tribute line status " + (l == null ? "-" : l.status) + "; Vassalton logs " + left);
            check.accept(f != null && f.nation.equals(ids[1]) && left == 460, "the tribute left Vassalton by the subject's own "
                    + (f == null ? "(no convoy)" : f.carrier + ", cargo " + f.cargo) + "; 500 -> " + left);
            if (f != null) {                                            // hurry it there
                long now = s.overworld().getGameTime();
                f.frozen = -1;
                f.halt = "";
                f.departed = now;
                f.arrives = now + 40;
                sentAt[0] = 1;
            }
        })));
        st.add(step(520, (mc, s) -> s.execute(() -> {
            var w = dev.octocraft.world.OctoWorldData.get(s).state;
            int got = TownData.get(s).state(townNamed(s, "Lordsburg").id()).stockpile.getOrDefault("minecraft:oak_log", 0);
            check.accept(sentAt[0] == 1 && got >= 40, "the tribute arrived in Lordsburg: " + got + " logs");
            // a short day: 10 of 40 sent, settled at the turn of the day
            var g = w.agreement(dev.octocraft.world.diplo.AgreementType.SUBJECT, ids[0], ids[1]);
            var l = dev.octocraft.world.diplo.TributeService.line(w, g.id());
            long day = l.day;
            var keep = new java.util.LinkedHashMap<>(l.sentToday);
            l.sentToday.clear();
            l.sentToday.put("minecraft:oak_log", 10);
            dev.octocraft.world.diplo.TributeService.settle(s, w, l, day + 1);
            var t = g.tribute();
            check.accept(t.shortDays == 1 && t.shortTotal == 30 && t.desire > 0 && t.lastSent == 10 && t.lastDue == 40,
                    "a short day recorded: " + t.lastSent + "/" + t.lastDue + ", short days " + t.shortDays + ", independence desire " + t.desire);
            l.day = day;                                                // back to today, as it was
            l.sentToday.clear();
            l.sentToday.putAll(keep);
            // a share of production instead: follows yesterday's ledger
            var st2 = TownData.get(s).state(townNamed(s, "Vassalton").id());
            st2.ledger.computeIfAbsent(st2.day - 1, d -> new java.util.TreeMap<>()).put("minecraft:wheat", new int[] {200, 0});
            var rs = dev.octocraft.world.diplo.TributeService.set(s, w, w.nations.get(ids[0]), ids[1], 10, "");
            var g2 = w.agreement(dev.octocraft.world.diplo.AgreementType.SUBJECT, ids[0], ids[1]);
            var l2 = dev.octocraft.world.diplo.TributeService.line(w, g2.id());
            check.accept(rs == null && g2.tribute().isShare() && g2.tribute().desire == t.desire && l2 != null
                    && l2.items.getOrDefault("minecraft:wheat", 0) == 20, "a 10% share: 20 of yesterday's 200 wheat due, record kept (" + (l2 == null ? "-" : l2.items) + ")");
            // independence ends it: the line goes
            dev.octocraft.world.diplo.DiplomacyService.independence(s, w, w.nations.get(ids[1]));
            check.accept(w.supplyLines.stream().noneMatch(x -> g2.id().equals(x.tribute)) && w.overlordOf(ids[1]) == null,
                    "independence removed the tribute line");
            dev.octocraft.world.OctoWorldData.get(s).setDirty();
        })));
        st.add(step(540, (mc, s) -> s.execute(() -> log("subjects: " + (ok[0] ? "PASS" : "FAIL")))));
        return st;
    }

    // ---------------------------------------------------------------- native peoples answer diplomacy (Q2)

    /** a native people's nation as Tribes makes it, without building a village */
    private static dev.octocraft.world.Nation tribeNation(MinecraftServer s, String key) {
        var w = dev.octocraft.world.OctoWorldData.get(s).state;
        var p = dev.octocraft.world.Tribes.DEFS.server().get(key);
        var id = dev.octocraft.world.Tribes.nationId(key);
        var n = w.nations.get(id);
        if (n == null) {
            n = new dev.octocraft.world.Nation(id, p.name(), 0x8A5A3A, java.util.UUID.nameUUIDFromBytes(("octocraft:chief:" + key).getBytes()));
            n.culture = "native_" + p.style();
            w.nations.put(id, n);
        }
        return n;
    }

    private static void propose(MinecraftServer s, String kind, java.util.UUID to) {
        dev.octocraft.world.diplo.DiplomacyService.handle(player(s), dev.octocraft.world.diplo.DiplomacyService.Op.PROPOSE, to.toString(), kind, "",
                List.of(), List.of(), "", 0, 48);
    }

    private static void gift(MinecraftServer s, java.util.UUID to, int money, String goods) {
        dev.octocraft.world.diplo.DiplomacyService.handle(player(s), dev.octocraft.world.diplo.DiplomacyService.Op.GIFT, to.toString(), "", "",
                List.of(), List.of(), goods, money, 0);
    }

    /**
     * nativediplo (Q2): peace refused early in a war, accepted after gifts, after a lost village or after a long war;
     * peace halves grievance and starts a truce that keeps a grievance from becoming war (and war comes once the truce
     * is gone); a trade agreement refused for ill will, accepted after a gift; the reasons reach the Diplomacy screen;
     * the new state survives a save.
     */
    private static List<Step> nativeDiploSteps() {
        List<Step> st = new ArrayList<>();
        boolean[] ok = {true};
        java.util.UUID[] ids = new java.util.UUID[3];               // our nation, the Ainu, the Asante
        long[] claim = {0};
        java.util.function.BiConsumer<Boolean, String> check = (good, what) -> {
            log("nativediplo: " + (good ? "ok " : "WRONG ") + what);
            if (!good) ok[0] = false;
        };
        java.util.function.BiFunction<MinecraftServer, java.util.UUID, String> said = (s, tribe) ->
                dev.octocraft.world.TribesData.get(s).replies.getOrDefault(dev.octocraft.world.diplo.NativeDiplomacy.key(tribe, ids[0]), "");
        st.add(step(0, (mc, s) -> s.execute(() -> {
            var w = dev.octocraft.world.OctoWorldData.get(s).state;
            ServerPlayer p = player(s);
            if (w.nationOf(p.getUUID()) == null) dev.octocraft.world.TerritoryService.createNation(p, "Native Friend", 0x3B6FD9, "british");
            var n = w.nationOf(p.getUUID());
            n.treasury = 5000;
            var ainu = tribeNation(s, "ainu");
            var asante = tribeNation(s, "asante");
            ids[0] = n.id; ids[1] = ainu.id; ids[2] = asante.id;
            var data = dev.octocraft.world.TribesData.get(s);
            for (var t : List.of(ainu.id, asante.id)) {
                String k = dev.octocraft.world.diplo.NativeDiplomacy.key(t, n.id);
                for (var m : List.of(data.grievance, data.goodwill, data.gifted, data.truce, data.warBegan, data.warSince, data.encroached, data.replies)) m.remove(k);
                w.setRelation(t, n.id, dev.octocraft.world.Relation.NEUTRAL);
                w.agreements.removeIf(g -> g.between(t, n.id));
            }
            // war, and peace offered at once: refused
            dev.octocraft.world.diplo.DiplomacyService.declareWar(s, w, n, ainu, false);
            propose(s, "PEACE", ainu.id);
            check.accept(w.relation(n.id, ainu.id) == dev.octocraft.world.Relation.WAR && said.apply(s, ainu.id).contains("refuse"),
                    "early peace refused: " + said.apply(s, ainu.id));
            String k = dev.octocraft.world.diplo.NativeDiplomacy.key(ainu.id, n.id);
            check.accept(data.goodwill.getOrDefault(k, 0) == -dev.octocraft.world.diplo.NativeDiplomacy.WAR_GOODWILL, "war cost goodwill (" + data.goodwill.get(k) + ")");
            // gifts: 100 money is 10 points, enough for peace
            gift(s, ainu.id, 100, "");
            check.accept(data.gifted.getOrDefault(k, 0) == 10 && n.treasury == 4900, "gift of 100 money: " + said.apply(s, ainu.id));
            data.grievance.put(k, 2);
            propose(s, "PEACE", ainu.id);
            check.accept(w.relation(n.id, ainu.id) != dev.octocraft.world.Relation.WAR && said.apply(s, ainu.id).contains("accept"),
                    "peace after gifts: " + said.apply(s, ainu.id));
            check.accept(data.grievance.getOrDefault(k, 0) == 1 && dev.octocraft.world.diplo.NativeDiplomacy.truce(data, k, s.overworld().getGameTime()),
                    "peace halved the grievance (2 -> " + data.grievance.getOrDefault(k, 0) + ") and started a truce");
            // a lost village: peace at once
            dev.octocraft.world.diplo.DiplomacyService.declareWar(s, w, n, asante, false);
            String vk = dev.octocraft.world.Tribes.firstVillage("asante");
            data.taken.put(vk, n.id);
            propose(s, "PEACE", asante.id);
            check.accept(w.relation(n.id, asante.id) != dev.octocraft.world.Relation.WAR && said.apply(s, asante.id).contains("village"),
                    "peace after losing a village: " + said.apply(s, asante.id));
            data.taken.remove(vk);
            // a long war: peace
            dev.octocraft.world.diplo.DiplomacyService.declareWar(s, w, n, asante, false);
            String ka = dev.octocraft.world.diplo.NativeDiplomacy.key(asante.id, n.id);
            data.warBegan.put(ka, s.overworld().getGameTime() - dev.octocraft.world.diplo.NativeDiplomacy.PEACE_AFTER_SECONDS * 20L - 20);
            propose(s, "PEACE", asante.id);
            check.accept(w.relation(n.id, asante.id) != dev.octocraft.world.Relation.WAR && said.apply(s, asante.id).contains("minutes"),
                    "peace after a long war: " + said.apply(s, asante.id));
            // land or subjection are never peace terms for them
            dev.octocraft.world.diplo.DiplomacyService.declareWar(s, w, n, asante, false);
            data.warBegan.put(ka, s.overworld().getGameTime() - dev.octocraft.world.diplo.NativeDiplomacy.PEACE_AFTER_SECONDS * 20L - 20);
            dev.octocraft.world.diplo.DiplomacyService.handle(player(s), dev.octocraft.world.diplo.DiplomacyService.Op.PROPOSE, asante.id.toString(), "PEACE",
                    n.id.toString(), List.of(), List.of(), "", 0, 48);
            check.accept(w.relation(n.id, asante.id) == dev.octocraft.world.Relation.WAR && said.apply(s, asante.id).contains("subject"),
                    "peace as our subjects refused: " + said.apply(s, asante.id));
            propose(s, "PEACE", asante.id);
            // the reason reaches the client's Diplomacy screen
            dev.octocraft.world.diplo.NativeDiplomacy.refresh(s, w);
            String stance = w.nativeStance.getOrDefault(k, "");
            check.accept(stance.contains("accept") && stance.contains("Trade now"), "Diplomacy screen lines: " + stance.replace('\n', '|'));
            dev.octocraft.network.OctoNetwork.syncAll(s);
        })));
        // the truce: a claim in the Ainu homeland raises grievance, but no war while it lasts
        st.add(step(60, (mc, s) -> s.execute(() -> {
            var w = dev.octocraft.world.OctoWorldData.get(s).state;
            var ainu = w.nations.get(ids[1]);
            check.accept(ainu.homeland.length >= 3, "the Ainu homeland is known (" + ainu.homeland.length / 3 + " circles)");
            if (ainu.homeland.length < 3) return;
            claim[0] = ChunkPos.asLong(ainu.homeland[0], ainu.homeland[1]);
            w.claims.put(claim[0], ids[0]);
            w.homelandChanged();
            dev.octocraft.world.Tribes.REVIEW_SECONDS = 2;            // a review every 40 ticks
        })));
        st.add(step(70, (mc, s) -> {
            var snap = ClientState.snapshot;
            String line = snap.nativeStance.get(ids[1] + ">" + ids[0]);
            check.accept(line != null && line.contains("accept"), "client snapshot has the Ainu's answer: " + (line == null ? "-" : line.replace('\n', '|')));
        }));
        st.add(step(300, (mc, s) -> s.execute(() -> {
            var w = dev.octocraft.world.OctoWorldData.get(s).state;
            var data = dev.octocraft.world.TribesData.get(s);
            String k = dev.octocraft.world.diplo.NativeDiplomacy.key(ids[1], ids[0]);
            check.accept(w.relation(ids[0], ids[1]) != dev.octocraft.world.Relation.WAR && data.grievance.getOrDefault(k, 0) == dev.octocraft.world.Tribes.WAR_AT - 1,
                    "the truce held: grievance " + data.grievance.getOrDefault(k, 0) + ", no war");
            // trade with the Ainu refused for the encroachment
            propose(s, "EMBASSY", ids[1]);
            propose(s, "TRADE_AGREEMENT", ids[1]);
            check.accept(w.agreement(dev.octocraft.world.diplo.AgreementType.TRADE_AGREEMENT, ids[0], ids[1]) == null && said.apply(s, ids[1]).contains("pressed"),
                    "trade refused after encroachment: " + said.apply(s, ids[1]));
            data.truce.remove(k);                                        // the truce ends: the grievance means war
        })));
        st.add(step(420, (mc, s) -> s.execute(() -> {
            var w = dev.octocraft.world.OctoWorldData.get(s).state;
            check.accept(w.relation(ids[0], ids[1]) == dev.octocraft.world.Relation.WAR, "without the truce the grievance meant war");
            dev.octocraft.world.Tribes.REVIEW_SECONDS = 300;
            w.claims.remove(claim[0]);
            w.homelandChanged();
            w.setRelation(ids[0], ids[1], dev.octocraft.world.Relation.NEUTRAL);
            // a trade agreement with the Asante: refused for the wars' ill will, accepted after a gift
            var data = dev.octocraft.world.TribesData.get(s);
            String ka = dev.octocraft.world.diplo.NativeDiplomacy.key(ids[2], ids[0]);
            propose(s, "EMBASSY", ids[2]);
            check.accept(w.hasEmbassy(ids[0], ids[2]), "the Asante received an embassy: " + said.apply(s, ids[2]));
            propose(s, "TRADE_AGREEMENT", ids[2]);
            check.accept(w.agreement(dev.octocraft.world.diplo.AgreementType.TRADE_AGREEMENT, ids[0], ids[2]) == null && said.apply(s, ids[2]).contains("goodwill"),
                    "trade refused for ill will (" + data.goodwill.getOrDefault(ka, 0) + "): " + said.apply(s, ids[2]));
            gift(s, ids[2], 500, "");
            propose(s, "TRADE_AGREEMENT", ids[2]);
            check.accept(w.agreement(dev.octocraft.world.diplo.AgreementType.TRADE_AGREEMENT, ids[0], ids[2]) != null,
                    "trade agreement after a gift: " + said.apply(s, ids[2]));
            check.accept(w.trades(ids[0], ids[2]), "our convoys may now deliver to the Asante");
            // an alliance is not something they make
            propose(s, "ALLIANCE", ids[2]);
            check.accept(w.relation(ids[0], ids[2]) != dev.octocraft.world.Relation.ALLIANCE && said.apply(s, ids[2]).contains("don't"),
                    "alliance refused: " + said.apply(s, ids[2]));
            // the state survives a save
            data.truce.put(ka, 12345L);
            var back = dev.octocraft.world.TribesData.roundTrip(data, s.registryAccess());
            check.accept(back.goodwill.equals(data.goodwill) && back.replies.equals(data.replies) && back.truce.get(ka) == 12345L
                    && back.warBegan.equals(data.warBegan) && back.encroached.equals(data.encroached), "native diplomacy survives a save");
            data.truce.remove(ka);
            var oldTag = new net.minecraft.nbt.CompoundTag();                // a save from before 0.3's native diplomacy
            var og = new net.minecraft.nbt.CompoundTag();
            og.putInt(ka, 2);
            oldTag.put("grievance", og);
            var old = dev.octocraft.world.TribesData.read(oldTag, s.registryAccess());
            check.accept(old.grievance.getOrDefault(ka, 0) == 2 && old.goodwill.isEmpty() && old.truce.isEmpty() && old.replies.isEmpty(),
                    "an old save without the new maps loads (grievance kept, the rest empty)");
            log("nativediplo: " + (ok[0] ? "PASS" : "FAIL"));
            dev.octocraft.world.OctoWorldData.get(s).setDirty();
            dev.octocraft.network.OctoNetwork.syncAll(s);
        })));
        return st;
    }

    // ---------------------------------------------------------------- the trade in people (world/BondedTrade)

    /** the bonded convoys on the way, of one kind */
    private static List<dev.octocraft.world.SettlerConvoy> bondedConvoys(MinecraftServer s, dev.octocraft.world.SettlerConvoy.Transfer.Kind kind) {
        List<dev.octocraft.world.SettlerConvoy> out = new ArrayList<>();
        for (var v : dev.octocraft.world.OctoWorldData.get(s).state.convoys) if (v.bonded() && v.transfer().kind() == kind) out.add(v);
        return out;
    }

    /** every bonded convoy arrives in two seconds (the settler-convoy tick delivers it) */
    private static void hurryBonded(MinecraftServer s) {
        var w = dev.octocraft.world.OctoWorldData.get(s).state;
        long now = s.overworld().getGameTime();
        for (int i = 0; i < w.convoys.size(); i++) {
            var v = w.convoys.get(i);
            if (!v.bonded()) continue;
            w.convoys.set(i, new dev.octocraft.world.SettlerConvoy(v.id(), v.nation(), v.sourceTown(), v.from(), v.site(), v.facing(), v.style(),
                    v.name(), v.settlers(), v.supplies(), now, now + 40, v.path(), v.seaFrom(), v.seaTo(), v.transfer()));
        }
    }

    /**
     * bondedtrade (2026-12-14): a sale refused while either side keeps free labour (and never for an abolitionist);
     * a sale accepted: paid at once, the people leave the seller's town, travel and arrive bonded in the buyer's
     * nearest town; a move between the nation's own towns; captives bought from a people that sells them (price rises,
     * goodwill up), and refused by one that doesn't; the trade survives a save; abolition mid-way frees those on the
     * way; a nation that has traded counts as slaveholding for the war on slavery.
     */
    private static List<Step> bondedTradeSteps() {
        List<Step> st = new ArrayList<>();
        boolean[] ok = {true};
        java.util.UUID[] ids = new java.util.UUID[4];                // our nation, the buyer, the free nation, the Asante
        java.util.function.BiConsumer<Boolean, String> check = (good, what) -> {
            log("bondedtrade: " + (good ? "ok " : "WRONG ") + what);
            if (!good) ok[0] = false;
        };
        int X = 470000;
        st.add(step(0, (mc, s) -> s.execute(() -> {
            var w = dev.octocraft.world.OctoWorldData.get(s).state;
            ServerPlayer p = player(s);
            var n = w.nationOf(p.getUUID());
            if (n == null) {
                n = new dev.octocraft.world.Nation(java.util.UUID.randomUUID(), "Bond Traders", 0xAA5533, p.getUUID());
                w.nations.put(n.id, n);
            }
            n.laws.clear();
            n.pending.clear();
            n.laws.put("labour", "slavery");
            n.treasury = 1000;
            n.peopleBought = 0;
            n.peopleSold = 0;
            var buyer = new dev.octocraft.world.Nation(java.util.UUID.randomUUID(), "Cane Planters", 0x998844, java.util.UUID.randomUUID());
            buyer.laws.put("labour", "slavery");
            buyer.treasury = 2000;
            var free = new dev.octocraft.world.Nation(java.util.UUID.randomUUID(), "Free Shires", 0x44AA99, java.util.UUID.randomUUID());
            free.laws.put("labour", "free_labour");
            w.nations.put(buyer.id, buyer);
            w.nations.put(free.id, free);
            ids[0] = n.id; ids[1] = buyer.id; ids[2] = free.id;
            w.offers.removeIf(o -> o.from().equals(ids[0]));
            w.convoys.removeIf(v -> v.bonded());
            testCity(s, new BlockPos(X, 0, 0), "Soldport", false, "workers_housing", "workers_housing");
            testCity(s, new BlockPos(X, 0, 600), "Upriver", false, "workers_housing");
            testCity(s, new BlockPos(X + 600, 0, 0), "Canefield", false, "workers_housing");
            testCity(s, new BlockPos(X + 600, 0, 600), "Freeholm", false, "workers_housing");
            giveTown(s, "Soldport", n.id);
            giveTown(s, "Upriver", n.id);
            giveTown(s, "Canefield", buyer.id);
            giveTown(s, "Freeholm", free.id);
            var sold = TownData.get(s).state(townNamed(s, "Soldport").id());
            sold.population = 40; sold.enslaved = 40;
            TownData.get(s).state(townNamed(s, "Upriver").id()).enslaved = 0;
            var cane = TownData.get(s).state(townNamed(s, "Canefield").id());
            cane.population = 30; cane.enslaved = 0;
            cane.stockpile.put("minecraft:bread", 100);
            long now = s.overworld().getGameTime();
            for (var other : List.of(buyer.id, free.id))
                w.agreements.add(new dev.octocraft.world.diplo.Agreement(java.util.UUID.randomUUID(), dev.octocraft.world.diplo.AgreementType.EMBASSY,
                        n.id, other, now, -1, null));
            log("bondedtrade: set up Soldport (40 bonded) and Upriver (ours, slavery), Canefield (Cane Planters, slavery), Freeholm (Free Shires, free labour)");
        })));
        st.add(step(60, (mc, s) -> s.execute(() -> {
            var w = dev.octocraft.world.OctoWorldData.get(s).state;
            var n = w.nations.get(ids[0]);
            var buyer = w.nations.get(ids[1]);
            var free = w.nations.get(ids[2]);
            TownRecord soldport = townNamed(s, "Soldport"), upriver = townNamed(s, "Upriver"), canefield = townNamed(s, "Canefield");
            var sold = TownData.get(s).state(soldport.id());
            var cane = TownData.get(s).state(canefield.id());
            var terms = new dev.octocraft.world.diplo.Offer.Sale(soldport.id(), 12, 300, java.util.Map.of("minecraft:bread", 20));
            java.util.function.Function<java.util.UUID, Boolean> offered = to -> w.offers.stream()
                    .anyMatch(o -> o.from().equals(ids[0]) && o.to().equals(to) && o.kind() == dev.octocraft.world.diplo.Offer.Kind.BONDED_SALE);
            java.util.function.Consumer<java.util.UUID> propose = to -> dev.octocraft.world.diplo.DiplomacyService.handle(player(s),
                    dev.octocraft.world.diplo.DiplomacyService.Op.PROPOSE, to.toString(), "BONDED_SALE", soldport.id().toString(),
                    List.of(12L, 300L), List.of(), "minecraft:bread=20", 0, 48);
            // refused: the buyer keeps free labour
            String why = dev.octocraft.world.BondedTrade.saleRefusal(s, w, n, free, terms);
            propose.accept(free.id);
            check.accept(!offered.apply(free.id) && why != null && why.contains("does not keep slaves"), "sale to a free-labour nation refused: " + why);
            // refused: the seller keeps free labour
            n.laws.put("labour", "free_labour");
            why = dev.octocraft.world.BondedTrade.saleRefusal(s, w, n, buyer, terms);
            propose.accept(buyer.id);
            check.accept(!offered.apply(buyer.id) && why != null && why.contains(n.name), "sale by a free-labour nation refused: " + why);
            n.laws.put("labour", "slavery");
            // never for a nation that has abolished slavery
            var abol = new dev.octocraft.world.Nation(java.util.UUID.randomUUID(), "Abolition Test", 0x55AA55, java.util.UUID.randomUUID());
            abol.laws.put("labour", "free_labour");
            abol.laws.put("labour_abolished", "yes");
            String ab = dev.octocraft.world.BondedTrade.cannotTrade(abol);
            check.accept(ab != null && ab.contains("abolished"), "an abolitionist nation trades in no one: " + ab);
            // more people than the town holds
            why = dev.octocraft.world.BondedTrade.saleRefusal(s, w, n, buyer, new dev.octocraft.world.diplo.Offer.Sale(soldport.id(), 60, 300, java.util.Map.of()));
            check.accept(why != null && why.contains("only 40"), "a sale bigger than the town's bonded refused: " + why);
            // the sale: offered, accepted
            propose.accept(buyer.id);
            var o = w.offers.stream().filter(x -> x.from().equals(ids[0]) && x.to().equals(ids[1]) && x.kind() == dev.octocraft.world.diplo.Offer.Kind.BONDED_SALE)
                    .findFirst().orElse(null);
            check.accept(o != null && o.sale() != null && o.sale().people() == 12 && o.sale().money() == 300
                    && o.sale().goods().getOrDefault("minecraft:bread", 0) == 20, "sale offered: " + (o == null || o.sale() == null ? "none" : o.sale().describe()));
            if (o == null) return;
            var err = dev.octocraft.world.diplo.DiplomacyService.accept(s, w, buyer, o);
            check.accept(err == null, "sale accepted" + (err == null ? "" : ": " + err.getString()));
            check.accept(sold.enslaved == 28, "12 left Soldport (bonded 40 -> " + sold.enslaved + ")");
            check.accept(Math.abs(buyer.treasury - 1700) < 1e-6 && Math.abs(n.treasury - 1300) < 1e-6,
                    "the money changed hands at once: buyer " + buyer.treasury + ", seller " + n.treasury);
            check.accept(cane.stockpile.getOrDefault("minecraft:bread", 0) == 80 && sold.stockpile.getOrDefault("minecraft:bread", 0) >= 20,
                    "the goods changed hands at once: Canefield bread " + cane.stockpile.getOrDefault("minecraft:bread", 0)
                            + ", Soldport " + sold.stockpile.getOrDefault("minecraft:bread", 0));
            var sale = bondedConvoys(s, dev.octocraft.world.SettlerConvoy.Transfer.Kind.SALE);
            check.accept(sale.size() == 1 && sale.get(0).settlers() == 12 && sale.get(0).nation().equals(buyer.id)
                    && sale.get(0).transfer().destTown().equals(canefield.id()) && n.id.equals(sale.get(0).transfer().seller()),
                    "12 on the way to Canefield (" + sale.size() + " convoys" + (sale.isEmpty() ? "" : ", by sea " + sale.get(0).bySea()) + ")");
            check.accept(n.peopleSold == 12 && buyer.peopleBought == 12 && dev.octocraft.world.Bondage.tradesInPeople(buyer),
                    "the trade is recorded: sold " + n.peopleSold + ", bought " + buyer.peopleBought);
            // a move between our own towns
            err = dev.octocraft.world.BondedTrade.move(s, w, n, soldport, upriver, 8);
            check.accept(err == null && sold.enslaved == 20 && bondedConvoys(s, dev.octocraft.world.SettlerConvoy.Transfer.Kind.MOVE).size() == 1,
                    "8 moved from Soldport toward Upriver" + (err == null ? "" : ": " + err.getString()) + " (Soldport bonded " + sold.enslaved + ")");
            check.accept(dev.octocraft.world.BondedTrade.move(s, w, n, soldport, canefield, 1) != null, "no move to another nation's town");
            hurryBonded(s);
        })));
        st.add(step(160, (mc, s) -> s.execute(() -> {
            var w = dev.octocraft.world.OctoWorldData.get(s).state;
            var n = w.nations.get(ids[0]);
            var buyer = w.nations.get(ids[1]);
            TownRecord soldport = townNamed(s, "Soldport"), upriver = townNamed(s, "Upriver"), canefield = townNamed(s, "Canefield");
            var cane = TownData.get(s).state(canefield.id());
            var up = TownData.get(s).state(upriver.id());
            check.accept(cane.enslaved == 12 && cane.population == 30, "arrived bonded in Canefield (bonded " + cane.enslaved + ", free " + cane.population + ")");
            check.accept(up.enslaved == 8, "arrived bonded in Upriver (" + up.enslaved + ")");
            check.accept(w.convoys.stream().noneMatch(v -> v.bonded()), "no one left on the way");
            // captives from native peoples: the Ainu don't sell them, the Asante do
            var ainu = tribeNation(s, "ainu");
            var asante = tribeNation(s, "asante");
            ids[3] = asante.id;
            var data = dev.octocraft.world.TribesData.get(s);
            String k = dev.octocraft.world.diplo.NativeDiplomacy.key(asante.id, n.id);
            for (var m : List.of(data.goodwill, data.purchases, data.grievance)) m.remove(k);
            w.setRelation(asante.id, n.id, dev.octocraft.world.Relation.NEUTRAL);
            w.setRelation(ainu.id, n.id, dev.octocraft.world.Relation.NEUTRAL);
            log("bondedtrade: Asante village near us: " + dev.octocraft.world.Tribes.foundNow(s, "asante", X - 600, 300));
            var no = dev.octocraft.world.BondedTrade.buyFromNatives(s, w, n, ainu, 5, "");
            check.accept(no != null && no.getString().contains("do not sell"), "the Ainu sell no captives: " + (no == null ? "sold!" : no.getString()));
            check.accept(dev.octocraft.world.Tribes.sellsCaptives(asante.id, false) && dev.octocraft.world.BondedTrade.nativePrice(data, asante.id, n.id) == 30,
                    "the Asante sell captives, 30 a head to start");
            double before = n.treasury;
            var err = dev.octocraft.world.BondedTrade.buyFromNatives(s, w, n, asante, 5, "");
            check.accept(err == null, "5 captives bought from the Asante" + (err == null ? "" : ": " + err.getString()));
            check.accept(Math.abs(before - n.treasury - 150) < 1e-6, "paid 150 (treasury " + before + " -> " + n.treasury + ")");
            check.accept(data.purchases.getOrDefault(k, 0) == 1 && dev.octocraft.world.BondedTrade.nativePrice(data, asante.id, n.id) == 35
                    && data.goodwill.getOrDefault(k, 0) == dev.octocraft.world.BondedTrade.NATIVE_GOODWILL,
                    "the price rose to " + dev.octocraft.world.BondedTrade.nativePrice(data, asante.id, n.id) + ", goodwill " + data.goodwill.getOrDefault(k, 0));
            check.accept(bondedConvoys(s, dev.octocraft.world.SettlerConvoy.Transfer.Kind.PURCHASE).size() == 1 && n.peopleBought == 5,
                    "the captives are on the way (bought " + n.peopleBought + ")");
            dev.octocraft.world.diplo.NativeDiplomacy.refresh(s, w);
            String stance = w.nativeStance.getOrDefault(asante.id + ">" + n.id, "");
            check.accept(stance.contains("Captives: they sell at 35"), "the Diplomacy screen shows their price: " + stance.replace('\n', '|'));
            // a second sale, left on the way
            var o = new dev.octocraft.world.diplo.Offer(java.util.UUID.randomUUID(), dev.octocraft.world.diplo.Offer.Kind.BONDED_SALE, n.id, buyer.id,
                    new long[0], new long[0], null, "", 0, s.overworld().getGameTime() + 24000,
                    new dev.octocraft.world.diplo.Offer.Sale(soldport.id(), 6, 60, java.util.Map.of()));
            w.offers.add(o);
            err = dev.octocraft.world.diplo.DiplomacyService.accept(s, w, buyer, o);
            check.accept(err == null && bondedConvoys(s, dev.octocraft.world.SettlerConvoy.Transfer.Kind.SALE).size() == 1, "a second sale of 6 on the way"
                    + (err == null ? "" : ": " + err.getString()));
            // the trade survives a save: convoys in transit, the record, the native prices; an old save loads
            var back = dev.octocraft.world.WorldSnapshot.fromTag(w.toTag());
            long transit = back.convoys.stream().filter(v -> v.bonded()).count();
            var bn = back.nations.get(n.id);
            check.accept(transit == 2 && bn.peopleSold == 18 && bn.peopleBought == 5 && back.nations.get(buyer.id).peopleBought == 18
                    && back.convoys.stream().anyMatch(v -> v.bonded() && v.transfer().kind() == dev.octocraft.world.SettlerConvoy.Transfer.Kind.PURCHASE
                    && asante.id.equals(v.transfer().seller())), "saved and loaded: " + transit + " bonded convoys, sold " + bn.peopleSold + ", bought " + bn.peopleBought);
            var bd = dev.octocraft.world.TribesData.roundTrip(data, s.registryAccess());
            check.accept(bd.purchases.getOrDefault(k, 0) == 1, "the Asante remember the purchase after a save");
            var oldOffer = new dev.octocraft.world.diplo.Offer(java.util.UUID.randomUUID(), dev.octocraft.world.diplo.Offer.Kind.MESSAGE, n.id, buyer.id,
                    new long[0], new long[0], null, "hello", 0, 0).toTag();
            check.accept(dev.octocraft.world.diplo.Offer.fromTag(oldOffer).sale() == null && !oldOffer.contains("sale"), "an offer without sale terms loads as before");
            var old = dev.octocraft.world.WorldSnapshot.fromTag(w.toTag());
            check.accept(old.convoys.stream().filter(v -> !v.bonded()).allMatch(v -> v.transfer() == null), "settler convoys still load without a transfer");
            // abolition while they are on the way: the seller abolishes; both convoys are ours (the purchase) or from us (the sale)
            int people = 0;
            for (TownRecord t : OctoWorld.get(s).towns()) if (n.id.equals(t.nation())) {
                var ts = TownData.get(s).state(t.id());
                people += ts.population + ts.enslaved;
            }
            int held = 0;                                                        // captives with our divisions go free to their home town
            for (var d : w.divisions) if (n.id.equals(d.nation) && d.captives > 0 && OctoWorld.get(s).town(d.home).isPresent()) held += d.captives;
            people += held;
            n.pending.clear();
            n.laws.put("labour", "free_labour");
            n.laws.put("labour_abolished", "yes");
            dev.octocraft.world.Bondage.free(s, n);
            int after = 0, bondedLeft = 0;
            for (TownRecord t : OctoWorld.get(s).towns()) if (n.id.equals(t.nation())) {
                var ts = TownData.get(s).state(t.id());
                after += ts.population + ts.enslaved;
                bondedLeft += ts.enslaved;
            }
            check.accept(w.convoys.stream().noneMatch(v -> v.bonded()), "abolition: no one is taken on (" + w.convoys.stream().filter(v -> v.bonded()).count() + " bonded convoys)");
            check.accept(after == people + 11 && bondedLeft == 0, "the 6 sold and 5 bought on the way are free in our towns (" + people + " -> " + after + ", bonded " + bondedLeft + ")");
            check.accept(cane.enslaved == 12, "Canefield's own bonded workers are not ours to free (" + cane.enslaved + ")");
            check.accept(dev.octocraft.world.BondedTrade.saleRefusal(s, w, n, buyer, new dev.octocraft.world.diplo.Offer.Sale(soldport.id(), 1, 10, java.util.Map.of())) != null,
                    "after abolition we can't sell");
            // the buyer leaves slavery for serfdom but has traded in people: it still counts as slaveholding
            buyer.laws.put("labour", "serfdom");
            w.agreements.add(new dev.octocraft.world.diplo.Agreement(java.util.UUID.randomUUID(), dev.octocraft.world.diplo.AgreementType.NON_AGGRESSION,
                    n.id, buyer.id, s.overworld().getGameTime(), -1, null));
            check.accept(dev.octocraft.world.Bondage.slaveholding(buyer) && !dev.octocraft.world.Bondage.holdsSlaves(buyer), "a nation that bought people counts as slaveholding");
            var war = dev.octocraft.world.diplo.DiplomacyService.declareWar(s, w, n, buyer, false);
            check.accept(war == null && w.relation(n.id, buyer.id) == dev.octocraft.world.Relation.WAR,
                    "war on slavery against the trader despite the pact" + (war == null ? "" : ": " + war.getString()));
            w.setRelation(n.id, buyer.id, dev.octocraft.world.Relation.NEUTRAL);
            log("DEVTEST bondedtrade: " + (ok[0] ? "PASS" : "FAIL"));
            dev.octocraft.world.OctoWorldData.get(s).setDirty();
            TownData.get(s).setDirty();
            dev.octocraft.network.OctoNetwork.syncAll(s);
        })));
        return st;
    }

    // ---------------------------------------------------------------- fast travel (logistics.FastTravel)

    private static BlockPos ftTerminal(MinecraftServer s, String town, String type) {
        return dev.octocraft.logistics.LogisticsService.terminal(TownData.get(s).state(townNamed(s, town).id()), Octocraft.id(type));
    }

    /** the player stands (survival, not flying) on the ground by this town's station or port */
    private static void ftStandAt(MinecraftServer s, String town, String type) {
        ServerPlayer p = player(s);
        BlockPos at = dev.octocraft.logistics.FastTravel.stand(s.overworld(), ftTerminal(s, town, type));
        p.setGameMode(GameType.SURVIVAL);
        p.getAbilities().flying = false;
        p.onUpdateAbilities();
        p.teleportTo(s.overworld(), at.getX() + 0.5, at.getY(), at.getZ() + 0.5, 0, 10);
        p.setHealth(p.getMaxHealth());
        p.fallDistance = 0;
    }

    private static dev.octocraft.logistics.FastTravel.Journey ftOffer(ServerPlayer p, String town, String mode) {
        for (var j : dev.octocraft.logistics.FastTravel.offers(p))
            if (j.to().town().name().equals(town) && j.mode().name().equals(mode)) return j;
        return null;
    }

    /**
     * Fast travel: Railford and Linton have stations joined by a railway, Lonely has a station on no line. At
     * Railford's station the list offers Linton (track length) and not Lonely; away from a station, by the front or
     * to Lonely it is refused; the trip takes its time, the player is held unhurt meanwhile and set down at Linton on
     * loaded chunks; a trip survives a logout (suspend / resume); and a ship sails between two ports.
     */
    private static List<Step> fastTravelSteps() {
        List<Step> st = new ArrayList<>();
        final int X = 940000, Z = 60000;
        boolean[] ok = {true};
        double[] health = {0};
        int[] saved = {0};
        java.util.function.BiConsumer<Boolean, String> check = (good, what) -> {
            log("fasttravel: " + (good ? "ok " : "WRONG ") + what);
            if (!good) ok[0] = false;
        };
        st.add(step(0, (mc, s) -> s.execute(() -> {
            ServerPlayer p = player(s);
            var w = dev.octocraft.world.OctoWorldData.get(s).state;
            if (w.nationOf(p.getUUID()) == null) dev.octocraft.world.TerritoryService.createNation(p, "Rail Blue", 0x3B6FD9, "british");
            dev.octocraft.logistics.FastTravel.testScale = 0.2;
            testCity(s, new BlockPos(X, 0, Z), "Railford", false, "railway_station");
        })));
        st.add(step(60, (mc, s) -> s.execute(() -> testCity(s, new BlockPos(X + 640, 0, Z), "Linton", false, "railway_station"))));
        st.add(step(120, (mc, s) -> s.execute(() -> testCity(s, new BlockPos(X, 0, Z + 900), "Lonely", false, "railway_station"))));
        st.add(step(180, (mc, s) -> s.execute(() -> {
            ServerPlayer p = player(s);
            var w = dev.octocraft.world.OctoWorldData.get(s).state;
            var blue = w.nationOf(p.getUUID());
            BlockPos a = ftTerminal(s, "Railford", "railway_station"), b = ftTerminal(s, "Linton", "railway_station");
            check.accept(a != null && b != null && ftTerminal(s, "Lonely", "railway_station") != null, "three stations built: " + a + ", " + b);
            if (a == null || b == null) return;
            // a finished railway between the two stations (the line itself; the graph is what travel follows)
            int id = 1;
            for (var r : w.routes) id = Math.max(id, r.id() + 1);
            var stretches = new ArrayList<dev.octocraft.world.Route.Stretch>();
            stretches.add(new dev.octocraft.world.Route.Stretch(townNamed(s, "Railford").id(), 0, a.getX(), a.getZ() + 6, b.getX(), b.getZ() + 6, true));
            w.routes.add(new dev.octocraft.world.Route(id, blue.id, "railway", 5,
                    new long[] {dev.octocraft.world.Route.pack(a.getX(), a.getZ() + 6), dev.octocraft.world.Route.pack(b.getX(), b.getZ() + 6)}, stretches));
            dev.octocraft.logistics.LogisticsService.invalidate();
            // away from any station: refused
            p.teleportTo(s.overworld(), X + 320.5, 0, Z - 400.5, 0, 0);
            String away = dev.octocraft.logistics.FastTravel.refusal(p);
            check.accept(away != null && away.startsWith("Stand at"), "away from a station: '" + away + "'");
            ftStandAt(s, "Railford", "railway_station");
            String here = dev.octocraft.logistics.FastTravel.refusal(p);
            check.accept(here == null, "at Railford's station: may travel ('" + here + "')");
            var offers = dev.octocraft.logistics.FastTravel.offers(p);
            var linton = ftOffer(p, "Linton", "RAIL");
            boolean lonely = offers.stream().anyMatch(j -> j.to().town().name().equals("Lonely"));
            check.accept(linton != null && !lonely, "the list: " + offers.stream().map(j -> j.to().town().name() + " " + j.mode()).toList());
            if (linton != null) {
                double expect = Math.hypot(b.getX() - a.getX(), b.getZ() - a.getZ()) / dev.octocraft.world.MapScale.blocksPerKm();
                check.accept(Math.abs(linton.km() - expect) < expect * 0.08 + 12,
                        String.format("distance along the track %.0f km (stations %.0f km apart), %.1f s, fare %d",
                                linton.km(), expect, dev.octocraft.logistics.FastTravel.realSeconds(linton),
                                dev.octocraft.logistics.FastTravel.fare(linton, blue.id)));
            }
            String toLonely = dev.octocraft.logistics.FastTravel.go(p, townNamed(s, "Lonely").id().toString(), "RAIL");
            check.accept(toLonely != null && !dev.octocraft.logistics.FastTravel.travelling(p), "to the unconnected Lonely: refused ('" + toLonely + "')");
            // the front: an enemy division 150 blocks off
            var red = testNation(s, "Rail Red", "russian", 0xBB3333);
            w.setRelation(blue.id, red.id, dev.octocraft.world.Relation.WAR);
            var d = fieldDiv(s, red.id, "Red Rifles", p.getX() + 150, p.getZ(), "light_infantry", "light_infantry");
            String front = dev.octocraft.logistics.FastTravel.refusal(p);
            check.accept(front != null && front.contains("front"), "enemy division 150 blocks off: '" + front + "'");
            w.divisions.remove(d);
            w.setRelation(blue.id, red.id, dev.octocraft.world.Relation.NEUTRAL);
            health[0] = p.getHealth();
            String go = dev.octocraft.logistics.FastTravel.go(p, townNamed(s, "Linton").id().toString(), "RAIL");
            int[] pr = dev.octocraft.logistics.FastTravel.progress(p);
            check.accept(go == null && pr != null, "boards for Linton ('" + go + "'), " + (pr == null ? "-" : pr[0] + " ticks"));
        })));
        for (int t = 200; t <= 260; t += 20)
            st.add(step(t, (mc, s) -> s.execute(() -> {
                ServerPlayer p = player(s);
                BlockPos a = ftTerminal(s, "Railford", "railway_station");
                int[] pr = dev.octocraft.logistics.FastTravel.progress(p);
                if (pr == null) return;                     // arrived early
                check.accept(p.getHealth() >= health[0] && p.fallDistance < 1 && Math.hypot(p.getX() - a.getX(), p.getZ() - a.getZ()) < 12,
                        "travelling " + pr[1] + "/" + pr[0] + ": held at the platform, unhurt (health " + p.getHealth() + ", fall " + p.fallDistance + ")");
            })));
        st.add(step(500, (mc, s) -> s.execute(() -> {
            ServerPlayer p = player(s);
            BlockPos b = ftTerminal(s, "Linton", "railway_station");
            double d = Math.hypot(p.getX() - b.getX(), p.getZ() - b.getZ());
            boolean loaded = s.overworld().hasChunk(b.getX() >> 4, b.getZ() >> 4);
            var below = s.overworld().getBlockState(p.blockPosition().below());
            check.accept(!dev.octocraft.logistics.FastTravel.travelling(p) && d < 16 && loaded && p.getHealth() >= health[0]
                            && !below.isAir() && below.getFluidState().isEmpty(),
                    String.format("arrived at Linton: %.1f blocks from the station, chunk loaded %s, health %.0f, standing on %s", d, loaded, p.getHealth(), below));
            // a trip survives a logout: back to Railford, then suspended and resumed mid-way
            String go = dev.octocraft.logistics.FastTravel.go(p, townNamed(s, "Railford").id().toString(), "RAIL");
            check.accept(go == null, "boards back to Railford ('" + go + "')");
        })));
        st.add(step(530, (mc, s) -> s.execute(() -> {
            ServerPlayer p = player(s);
            int[] pr = dev.octocraft.logistics.FastTravel.progress(p);
            saved[0] = pr == null ? -1 : pr[1];
            dev.octocraft.logistics.FastTravel.suspend(p);           // what a logout does
            boolean kept = p.getPersistentData().contains(dev.octocraft.logistics.FastTravel.SAVE_KEY);
            check.accept(kept && !dev.octocraft.logistics.FastTravel.travelling(p), "logged out mid-way (" + saved[0] + " ticks in): the trip is in the player's data");
            dev.octocraft.logistics.FastTravel.resume(p);            // what the next login does
            int[] back = dev.octocraft.logistics.FastTravel.progress(p);
            check.accept(back != null && back[1] >= saved[0] && pr != null && back[0] == pr[0],
                    "logged in: the trip carries on at " + (back == null ? "-" : back[1] + "/" + back[0]));
        })));
        st.add(step(820, (mc, s) -> s.execute(() -> {
            ServerPlayer p = player(s);
            BlockPos a = ftTerminal(s, "Railford", "railway_station");
            double d = Math.hypot(p.getX() - a.getX(), p.getZ() - a.getZ());
            check.accept(!dev.octocraft.logistics.FastTravel.travelling(p) && d < 16 && !p.getPersistentData().contains(dev.octocraft.logistics.FastTravel.SAVE_KEY),
                    String.format("the resumed trip arrived at Railford (%.1f blocks off)", d));
            testCity(s, new BlockPos(X + 3000, 0, Z), "Nordport", true, "port");
        })));
        st.add(step(880, (mc, s) -> s.execute(() -> testCity(s, new BlockPos(X + 3000, 0, Z + 700), "Southport", true, "port"))));
        st.add(step(960, (mc, s) -> s.execute(() -> {
            ServerPlayer p = player(s);
            ftStandAt(s, "Nordport", "port");
            var j = ftOffer(p, "Southport", "SEA");
            var rail = ftOffer(p, "Linton", "RAIL");
            check.accept(j != null, "at Nordport's port: Southport by sea " + (j == null ? "missing" : String.format("%.0f km, %.1f s", j.km(),
                    dev.octocraft.logistics.FastTravel.realSeconds(j))));
            check.accept(dev.octocraft.logistics.FastTravel.SEA_SPEED < dev.octocraft.logistics.FastTravel.RAIL_SPEED && rail == null,
                    "ships slower than trains; no rail from a port with no station");
            health[0] = p.getHealth();
            String go = dev.octocraft.logistics.FastTravel.go(p, townNamed(s, "Southport").id().toString(), "SEA");
            check.accept(go == null, "sails for Southport ('" + go + "')");
        })));
        st.add(step(1600, (mc, s) -> s.execute(() -> {
            ServerPlayer p = player(s);
            BlockPos b = ftTerminal(s, "Southport", "port");
            double d = Math.hypot(p.getX() - b.getX(), p.getZ() - b.getZ());
            var below = s.overworld().getBlockState(p.blockPosition().below());
            check.accept(!dev.octocraft.logistics.FastTravel.travelling(p) && d < 16 && p.getHealth() >= health[0] && below.getFluidState().isEmpty() && !below.isAir(),
                    String.format("landed at Southport: %.1f blocks from the port, on %s", d, below));
            dev.octocraft.logistics.FastTravel.testScale = Double.NaN;
            p.setGameMode(GameType.CREATIVE);
            log("DEVTEST fasttravel: " + (ok[0] ? "PASS" : "FAIL"));
        })));
        return st;
    }
}
