package dev.octocraft.client;

import dev.octocraft.Octocraft;
import dev.octocraft.client.camera.TopDownCamera;
import dev.octocraft.client.rail.AirControls;
import dev.octocraft.client.rail.TankControls;
import dev.octocraft.client.town.TownBuildMode;
import dev.octocraft.registry.ModBlocks;
import dev.octocraft.registry.ModItems;
import dev.octocraft.town.BuildingTypes;
import dev.octocraft.town.PlacedBuilding;
import dev.octocraft.town.TownData;
import dev.octocraft.town.TownService;
import dev.octocraft.town.TownState;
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
    }

    static void tick(Minecraft mc) {
        if (!enabled) return;
        if (!started) {
            if (mc.screen instanceof AccessibilityOnboardingScreen) {
                mc.options.onboardAccessibility = false;
                mc.options.save();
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
        ticks++;
        if (queue == null) {
            queue = new ArrayList<>();
            for (Scenario s : all()) if (tests.equals("all") || List.of(tests.split(",")).contains(s.name())) queue.add(s);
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

    private static Step step(int at, BiConsumer<Minecraft, MinecraftServer> run) { return new Step(at, run); }

    // shared between steps
    private static BlockPos ground;

    private static List<Scenario> all() {
        List<Scenario> all = new ArrayList<>();
        all.add(new Scenario("town", List.of(
                step(0, (mc, s) -> s.execute(() -> foundTestTown(s, BlockPos.ZERO, "central_european", "Neuheim"))),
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
                step(190, (mc, s) -> aim(mc, ground.offset(2, 0, 26), Octocraft.id("charcoal_kiln"))),
                step(215, (mc, s) -> clickCentre(mc)),
                step(220, (mc, s) -> aim(mc, ground.offset(-18, 0, 26), Octocraft.id("iron_foundry"))),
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
                step(665, (mc, s) -> aim(mc, ground.offset(26, 0, -24), Octocraft.id("small_arms_works"))),
                step(690, (mc, s) -> clickCentre(mc)),
                step(695, (mc, s) -> aim(mc, ground.offset(-28, 0, -30), Octocraft.id("tank_works"))),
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
        String[] ids = {"low_countries", "french", "central_european", "mediterranean", "anglo_american", "east_asian"};
        String[] names = {"Lindenau", "Beaumont", "Oberstein", "Valdorf", "Hartwell", "Takamura"};
        for (int i = 0; i < ids.length; i++) {
            int k = i, t0 = i * 400;
            BlockPos at = new BlockPos((i + 1) * 320, 0, 0);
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
        all.add(new Scenario("production", productionSteps()));
        all.add(new Scenario("production2", productionSteps(PROD_LINES2, true)));
        all.add(new Scenario("combat", combatSteps()));
        all.add(new Scenario("ships", shipSteps()));
        all.add(new Scenario("views", viewSteps()));
        all.add(new Scenario("closeups", closeupSteps()));
        all.add(new Scenario("systems", systemSteps()));
        all.add(new Scenario("seats", seatSteps()));
        all.add(new Scenario("supply", supplySteps()));
        all.add(new Scenario("army", armySteps()));
        all.add(new Scenario("worldgen", List.of(
                step(0, (mc, s) -> s.execute(() -> locateCentre(s))),
                step(200, (mc, s) -> s.execute(() -> takeOverCentre(s))),
                step(260, (mc, s) -> shot(mc, "oc_wg_centre")),
                step(270, (mc, s) -> log("open eagle view: " + OctocraftClient.openTownView(mc))),
                step(330, (mc, s) -> shot(mc, "oc_wg_eagle"))
        )));
        all.add(new Scenario("emplace", emplaceSteps()));
        all.add(new Scenario("sight", sightSteps()));
        all.add(new Scenario("guns", gunSteps()));
        all.add(new Scenario("uniforms", uniformSteps()));
        all.add(new Scenario("faraircraft", farAircraftSteps()));
        all.add(new Scenario("craters", craterSteps()));
        all.add(new Scenario("allycoal", allyCoalSteps()));
        all.add(new Scenario("repair", repairSteps()));
        all.add(new Scenario("props", propSteps()));
        all.add(new Scenario("claims", claimSteps()));
        all.add(new Scenario("field", fieldSteps()));
        all.add(new Scenario("navy", navySteps()));
        all.add(new Scenario("navylooks", navyLookSteps()));
        all.add(new Scenario("air", airSteps()));
        all.add(new Scenario("airzones", airZoneSteps()));
        all.add(new Scenario("shells", shellSteps()));
        all.add(new Scenario("terrain", terrainSteps()));
        all.add(new Scenario("wrecks", wreckSteps()));
        all.add(new Scenario("gear", gearSteps()));
        all.add(new Scenario("defences", defenceSteps()));
        all.add(new Scenario("flight", flightSteps("fighter_central_european")));
        all.add(new Scenario("flightbomber", flightSteps("bomber_anglo_american")));
        all.add(new Scenario("landing", landingSteps()));
        all.add(new Scenario("strafe", strafeSteps()));
        all.add(new Scenario("fronts", frontSteps()));
        all.add(new Scenario("bombs", bombSteps()));
        all.add(new Scenario("tracerside", tracerSideSteps()));
        all.add(new Scenario("flak", flakSteps()));
        all.add(new Scenario("showcase", showcaseSteps()));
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
        all.add(new Scenario("oil", oilSteps()));
        all.add(new Scenario("laws", lawsSteps()));
        all.add(new Scenario("beachhead", beachSteps("beachhead", 480000, "")));
        all.add(new Scenario("beachfight", beachSteps("beachfight", 540000, "opposed")));
        all.add(new Scenario("beachcliff", beachSteps("beachcliff", 560000, "cliff")));
        all.add(new Scenario("paradrop", paraSteps()));
        all.add(new Scenario("worldmap", List.of(                // the Earth tiles bundled in the mod draw (no config copy)
                step(20, (mc, s) -> {
                    dev.octocraft.client.worldmap.WorldMapScreen.focus(3500, 2000, 12);
                    mc.setScreen(new dev.octocraft.client.worldmap.WorldMapScreen(null));
                }),
                step(140, (mc, s) -> {
                    log("worldmap: tiles present " + dev.octocraft.client.worldmap.MapTiles.present + ", levels " + dev.octocraft.client.worldmap.MapTiles.levels);
                    shot(mc, "oc_worldmap_bundled");
                }),
                step(150, (mc, s) -> mc.setScreen(null)))));
        all.add(new Scenario("remote", remoteSteps()));
        all.add(new Scenario("houses", houseSteps()));
        all.add(new Scenario("pathing", pathingSteps()));
        all.add(new Scenario("coal", coalSteps()));
        all.add(new Scenario("carrier", carrierSteps()));
        all.add(new Scenario("blockade", blockadeSteps()));
        all.add(new Scenario("dogfight", dogfightSteps()));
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
                    + " happy " + x.happiness + " qol " + x.qualityOfLife + " stored " + x.stored + "/" + x.storage);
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

    // ---------------------------------------------------------------- production lines

    private static final java.util.Map<String, Integer> prodIds = new java.util.LinkedHashMap<>();

    /** what each factory's lines make in the test (line index = position) */
    private static final String[][] PROD_LINES = {
            {"small_arms_works", "gun_parts", "rifle", "machine_gun"},
            {"munitions_plant", "shell_casings", "small_arms_ammo", "artillery_shells"},
            {"explosives_works", "explosives_coal", "explosives_oil"},
            {"artillery_works", "gun_barrel", "field_gun", "mortar"},
            {"clothing_factory", "uniform"},
            {"vehicle_plant", "engine", "tyres", "truck"},
            {"tank_works", "armour_plate", "engine", "tank"},
            {"aircraft_factory", "airframe", "aero_engine", "fighter"}};

    /** the second pass: every finished item the first doesn't make, its parts stocked so all three lines run finished goods */
    private static final String[][] PROD_LINES2 = {
            {"small_arms_works", "submachine_gun", "flamethrower", "rifle"},
            {"artillery_works", "anti_tank_gun", "aa_gun", "mortar"},
            {"clothing_factory", "medical_supplies", "cavalry_horse", "uniform"},
            {"vehicle_plant", "motorcycle", "half_track", "spaa"},
            {"tank_works", "light_tank", "heavy_tank", "tank_destroyer"},
            {"aircraft_factory", "attack_aircraft", "recon_aircraft", "bomber"}};

    private static List<Step> productionSteps() { return productionSteps(PROD_LINES, false); }

    private static String[][] logged = PROD_LINES;

    private static List<Step> productionSteps(String[][] PROD_LINES, boolean parts) {
        List<Step> steps = new ArrayList<>();
        steps.add(step(0, (mc, s) -> logged = PROD_LINES));
        steps.add(step(0, (mc, s) -> s.execute(() -> {
            foundTestTown(s, new BlockPos(640, 0, 640), "central_european", "Essenburg");
            TownRecord town = prodTown(s);
            OctoWorld.get(s).setTier(s, town, dev.octocraft.world.SettlementTier.METROPOLIS);
            TownState st = TownData.get(s).state(town.id());
            st.tier = town.tier();
            dev.octocraft.OctoConfig.RETOOL_MINUTES.set(0.5);          // fast retooling for the test
            for (var it : List.of(ModItems.STEEL_INGOT.get(), Items.COPPER_INGOT, Items.COAL, ModItems.COKE.get(), ModItems.FUEL.get(),
                    ModItems.RUBBER.get(), ModItems.ALUMINIUM_INGOT.get(), Items.OAK_PLANKS, Items.WHITE_WOOL, Items.BREAD))
                st.stockpile.merge(TownState.key(it), 600, Integer::sum);       // well under the storage limit
            if (parts)
                for (String it : List.of("engine", "tyres", "armour_plate", "gun_barrel", "gun_parts", "airframe", "aero_engine",
                        "machine_gun", "cloth", "leather", "wheat", "glass"))
                    st.stockpile.merge(it.equals("leather") || it.equals("wheat") || it.equals("glass") ? "minecraft:" + it
                            : it.equals("cloth") ? "minecraft:white_wool" : "octocraft:" + it, 150, Integer::sum);
            prodIds.clear();
            List<String> types = new ArrayList<>();
            for (int i = 0; i < 12; i++) types.add("workers_housing");
            types.addAll(List.of("power_station", "power_station", "power_station"));
            for (int i = 0; i < 6; i++) types.add("supply_depot");     // room for 36,000 items: haulers can unload
            for (String[] f : PROD_LINES) types.add(f[0]);
            int n = 0;
            for (String t : types) {
                int id = placeAnywhere(s, town, t);
                if (id >= 0 && !prodIds.containsKey(t)) prodIds.put(t, id);
                if (id >= 0) n++;
            }
            log("production: placed " + n + "/" + types.size() + " buildings");
            command(s, "octocraft town finish");
            command(s, "octocraft town population 400");
            ServerPlayer p = s.getPlayerList().getPlayers().getFirst();
            for (String[] f : PROD_LINES) {
                Integer id = prodIds.get(f[0]);
                if (id == null) continue;
                for (int line = 0; line < f.length - 1; line++) {
                    var err = TownService.setLine(p, town.id(), id, line, f[line + 1]);
                    if (err != null) log("production: " + f[0] + " line " + (line + 1) + " -> " + err.getString());
                }
            }
            // refusals: an unknown product and a line that doesn't exist
            Integer arms = prodIds.get("small_arms_works");
            if (arms != null) {
                var e1 = TownService.setLine(p, town.id(), arms, 0, "tank");
                var e2 = TownService.setLine(p, town.id(), arms, 5, "rifle");
                log("production: refused 'tank' in small arms works -> " + (e1 == null ? "ACCEPTED (bug)" : e1.getString()));
                log("production: refused line 6 -> " + (e2 == null ? "ACCEPTED (bug)" : e2.getString()));
            }
            logLines(s, "after setting lines");
        })));
        steps.add(step(60, (mc, s) -> log("open eagle view: " + OctocraftClient.openTownView(mc))));
        steps.add(step(100, (mc, s) -> {
            Integer id = prodIds.get("small_arms_works");
            mode().select(dev.octocraft.Octocraft.id("artillery_works"));
            TopDownCamera.INSTANCE.setZoom(70);
        }));
        steps.add(step(130, (mc, s) -> shot(mc, "oc_prod_menu")));
        // keep the workforce up (housing caps the population every growth tick)
        for (int t = 140; t <= 7200; t += 200)
            steps.add(step(t, (mc, s) -> s.execute(() -> {
                TownState st = TownData.get(s).state(prodTown(s).id());
                st.population = 400;
                TownService.recompute(st);
            })));
        steps.add(step(400, (mc, s) -> {
            Integer id = prodIds.get("small_arms_works");
            if (id != null) mode().inspect(id);
        }));
        steps.add(step(430, (mc, s) -> shot(mc, "oc_prod_lines_retooling")));
        steps.add(step(440, (mc, s) -> s.execute(() -> logLines(s, "after 20 s"))));
        steps.add(step(445, (mc, s) -> mc.setScreen(new BottleneckScreen(mc.screen))));
        steps.add(step(470, (mc, s) -> shot(mc, "oc_bottlenecks_prod")));
        steps.add(step(475, (mc, s) -> { if (mc.screen instanceof BottleneckScreen b) b.onClose(); }));
        steps.add(step(2400, (mc, s) -> s.execute(() -> logLines(s, "after 2 minutes"))));
        steps.add(step(7200, (mc, s) -> s.execute(() -> logLines(s, "after 6 minutes"))));
        steps.add(step(7210, (mc, s) -> {
            Integer id = prodIds.get("tank_works");
            if (id != null) mode().inspect(id);
        }));
        steps.add(step(7240, (mc, s) -> shot(mc, "oc_prod_lines_tank")));
        steps.add(step(7250, (mc, s) -> {
            Integer id = prodIds.get("small_arms_works");
            if (id != null) mode().inspect(id);
        }));
        steps.add(step(7280, (mc, s) -> shot(mc, "oc_prod_lines_running")));
        return steps;
    }

    private static TownRecord prodTown(MinecraftServer s) {
        return OctoWorld.get(s).towns().stream().filter(t -> t.name().equals("Essenburg")).findFirst().orElseThrow();
    }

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

    private static void logLines(MinecraftServer s, String when) {
        TownRecord town = prodTown(s);
        TownState st = TownData.get(s).state(town.id());
        var x = st.stats;
        log("production " + when + ": stored " + x.stored + "/" + x.storage + (st.haulStatus.isEmpty() ? "" : " (" + st.haulStatus + ")")
                + ", pop " + x.population + " jobs " + x.employed + "/" + x.jobs + " power " + x.powerUsed + "/" + x.power
                + " MW, haulers " + st.workers(dev.octocraft.town.Hauling.JOB) + ", hunger " + x.hunger);
        for (String[] f : logged) {
            Integer id = prodIds.get(f[0]);
            if (id == null) continue;
            PlacedBuilding b = st.building(id).orElse(null);
            if (b == null) continue;
            log("  " + f[0] + " staffed " + b.staffed + ": " + b.status);
            for (int i = 0; i < b.lines.size(); i++) {
                var l = b.lines.get(i);
                log(String.format("    line %d %-16s eff %3d%% cycle %3d%% staffed %d  %s", i + 1, l.recipe.isEmpty() ? "(idle)" : l.recipe,
                        (int) Math.round(l.efficiency * 100), (int) Math.round(l.cycle * 100), l.staffed, l.status));
            }
        }
        StringBuilder made = new StringBuilder();
        for (var it : ModItems.components()) made.append(it.getId().getPath()).append('=').append(countAll(st, it.get())).append(' ');
        log("  components: " + made);
        made.setLength(0);
        for (var it : ModItems.equipment()) made.append(it.getId().getPath()).append('=').append(countAll(st, it.get())).append(' ');
        log("  equipment: " + made);
    }

    /** stockpile + every building's bins + loads on the way */
    private static int countAll(TownState st, net.minecraft.world.item.Item item) {
        String key = TownState.key(item);
        int n = st.count(item);
        for (PlacedBuilding b : st.buildings) n += b.inBin.getOrDefault(key, 0) + b.outBin.getOrDefault(key, 0);
        n += st.piles.getOrDefault(key, 0);
        for (var t : st.trips) if (key.equals(t.what)) n += t.count;
        return n;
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

    private static void createWorld(Minecraft mc, ResourceKey<WorldPreset> preset) {
        Path dir = mc.gameDirectory.toPath().resolve("saves").resolve(WORLD);
        if (Files.exists(dir)) {
            try (Stream<Path> st = Files.walk(dir)) {
                st.sorted(Comparator.reverseOrder()).forEach(p -> p.toFile().delete());
            } catch (IOException e) {
                Octocraft.LOGGER.error("DEVTEST could not delete old world", e);
            }
        }
        GameRules rules = new GameRules();
        rules.getRule(GameRules.RULE_DAYLIGHT).set(false, null);
        rules.getRule(GameRules.RULE_WEATHER_CYCLE).set(false, null);
        LevelSettings settings = new LevelSettings(WORLD, GameType.CREATIVE, false, Difficulty.PEACEFUL, true, rules, WorldDataConfiguration.DEFAULT);
        mc.createWorldOpenFlows().createFreshLevel(WORLD, settings, new WorldOptions(20250607L, true, false),
                ra -> ra.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(preset).value().createWorldDimensions(),
                new TitleScreen());
    }

    // ---------------------------------------------------------------- combat: tank against tank, then a bomber

    private static int targetId = -1, tankId = -1, bomberId = -1;
    private static double tgtX, tgtZ, groundY;

    /** the vehicle the test player just spawned with /octocraft combat (the newest of that model) */
    private static dev.octocraft.vehicle.VehicleEntity newest(ServerLevel level, String model) {
        dev.octocraft.vehicle.VehicleEntity best = null;
        for (var e : level.getAllEntities())
            if (e instanceof dev.octocraft.vehicle.VehicleEntity v && v.model().equals(model) && (best == null || v.getId() > best.getId())) best = v;
        return best;
    }

    private static void logVehicle(MinecraftServer s, int id, String what) {
        if (!(s.overworld().getEntity(id) instanceof dev.octocraft.vehicle.VehicleEntity v)) {
            log(what + ": gone");
            return;
        }
        float dmg = 0;
        for (var f : dev.octocraft.world.OctoWorldData.get(s).state.freight) if (f.id.equals(v.freight)) dmg = f.damage.getOrDefault(0, 0f);
        StringBuilder mods = new StringBuilder();
        for (var m : dev.octocraft.vehicle.Armour.Module.values()) if (v.broken(m)) mods.append(m.label).append(' ');
        log(String.format("%s: %s damage %.0f/%.0f wrecked=%s modules out=[%s] ammo=%s turret=%.1f gun=%.1f pos=%.1f,%.1f,%.1f",
                what, v.model(), dmg, dev.octocraft.vehicle.VehicleSizes.health(v.model()), v.wrecked(), mods.toString().trim(),
                java.util.Arrays.toString(v.ammo()), v.turret(), v.gun(), v.getX(), v.getY(), v.getZ()));
    }

    private static ServerPlayer player(MinecraftServer s) { return s.getPlayerList().getPlayers().getFirst(); }

    private static List<Step> combatSteps() {
        List<Step> st = new ArrayList<>();
        st.add(step(0, (mc, s) -> s.execute(() -> {
            ServerPlayer p = player(s);
            command(s, "gamemode creative");
            command(s, "time set noon");
            command(s, "gamerule doDaylightCycle false");
            groundY = p.getY();
            p.teleportTo(p.serverLevel(), 0.5, groundY, 0.5, 0, 0);
            dev.octocraft.vehicle.Convoys.testUnit(p, "tank_central_european");      // the target, side-on 7 m ahead
            var t = newest(p.serverLevel(), "tank_central_european");
            targetId = t.getId();
            tgtX = t.getX();
            tgtZ = t.getZ();
            p.teleportTo(p.serverLevel(), 0.5, groundY, -120.5, 0, 0);
            p.serverLevel().getChunkAt(BlockPos.containing(0.5, 0, -112));             // loaded before the tank is put there
            dev.octocraft.vehicle.Convoys.testUnit(p, "tank_anglo_american");
            var mine = newest(p.serverLevel(), "tank_anglo_american");
            tankId = mine.getId();
            mine.moveTo(mine.getX(), mine.getY(), mine.getZ(), 0, 0);                // facing the target
            p.startRiding(mine, true);
            logVehicle(s, targetId, "target placed");
            logVehicle(s, tankId, "own tank placed");
        })));
        st.add(step(20, (mc, s) -> {                                  // look at the target over the hull
            mc.player.setYRot(0);
            mc.player.setXRot(1.5f);
            TankControls.devHold = true;
        }));
        for (int t = 22; t < 280; t += 2)                             // the gunner lays on the target's hull side
            st.add(step(t, (mc, s) -> s.execute(() -> {
                if (!(s.overworld().getEntity(tankId) instanceof dev.octocraft.vehicle.VehicleEntity v)) return;
                float[] g = dev.octocraft.vehicle.VehicleSizes.gun(v.model());
                double[] f = v.forward();
                double px = v.getX() + f[0] * g[0] - f[1] * g[1], pz = v.getZ() + f[1] * g[0] + f[0] * g[1], py = v.getY() + g[3];
                double dx = tgtX - px, dz = tgtZ - pz, dy = groundY + 1.2 - py;
                v.layOn(new float[] {(float) Math.toDegrees(Math.atan2(-dx, dz)), (float) Math.toDegrees(Math.atan2(dy, Math.hypot(dx, dz)))},
                        s.overworld().getGameTime());
            })));
        for (int t : new int[] {60, 90})
            st.add(step(t, (mc, s) -> {
                if (mc.level.getEntity(tankId) instanceof dev.octocraft.vehicle.VehicleEntity v)
                    log(String.format("client tank: controlled=%s keys %s%s%s%s speed %.3f yaw %.1f", v.isControlledByLocalInstance(),
                            v.inUp ? "W" : "", v.inDown ? "S" : "", v.inLeft ? "A" : "", v.inRight ? "D" : "", v.speed, v.getYRot()));
            }));
        st.add(step(90, (mc, s) -> s.execute(() -> logVehicle(s, tankId, "laid on target"))));
        st.add(step(95, (mc, s) -> shot(mc, "oc_tank_orbit")));
        st.add(step(100, (mc, s) -> s.execute(() -> {
            var v = (dev.octocraft.vehicle.VehicleEntity) s.overworld().getEntity(tankId);
            log("fire AP: " + dev.octocraft.vehicle.Gunnery.fire(s.overworld(), v, player(s), null));
        })));
        st.add(step(104, (mc, s) -> shot(mc, "oc_tank_fire")));
        st.add(step(130, (mc, s) -> s.execute(() -> logVehicle(s, targetId, "target after AP"))));
        st.add(step(135, (mc, s) -> TankControls.devSight(mc, true)));
        st.add(step(140, (mc, s) -> log("sight on: " + TankControls.inSight() + " camera " + mc.options.getCameraType())));
        st.add(step(150, (mc, s) -> shot(mc, "oc_tank_sight")));
        st.add(step(155, (mc, s) -> s.execute(() -> {
            var v = (dev.octocraft.vehicle.VehicleEntity) s.overworld().getEntity(tankId);
            dev.octocraft.vehicle.Gunnery.select(s.overworld(), v, player(s), 1);
            log("loading HE, shell=" + v.shell());
        })));
        st.add(step(160, (mc, s) -> shot(mc, "oc_tank_reload")));
        st.add(step(250, (mc, s) -> s.execute(() -> {
            var v = (dev.octocraft.vehicle.VehicleEntity) s.overworld().getEntity(tankId);
            log("fire HE: " + dev.octocraft.vehicle.Gunnery.fire(s.overworld(), v, player(s), null));
        })));
        st.add(step(256, (mc, s) -> shot(mc, "oc_tank_he")));
        st.add(step(280, (mc, s) -> s.execute(() -> {
            logVehicle(s, targetId, "target after HE");
            logVehicle(s, tankId, "own tank after shooting");
        })));
        st.add(step(285, (mc, s) -> { TankControls.devSight(mc, false); TankControls.devHold = false; }));
        // a bomber: up at 60 m, 260 m short of the target, flying at it; a stick of bombs from the bombsight
        st.add(step(290, (mc, s) -> s.execute(() -> {
            ServerPlayer p = player(s);
            p.stopRiding();
            p.teleportTo(p.serverLevel(), tgtX, groundY, tgtZ - 260, 0, 0);
            dev.octocraft.vehicle.Convoys.testUnit(p, "bomber_anglo_american");
            var b = newest(p.serverLevel(), "bomber_anglo_american");
            bomberId = b.getId();
            b.moveTo(tgtX, groundY, tgtZ - 260, 0, 0);
            p.startRiding(b, true);
            logVehicle(s, bomberId, "bomber placed");
        })));
        st.add(step(300, (mc, s) -> {                                 // in the air at cruising speed
            if (!(mc.level.getEntity(bomberId) instanceof dev.octocraft.vehicle.VehicleEntity b)) { log("no client bomber"); return; }
            log("bomber controlled here: " + b.isControlledByLocalInstance());
            b.setPos(tgtX, groundY + 60, tgtZ - 260);
            b.setYRot(0);
            b.setXRot(0);
            b.throttle = 0.85f;
            b.speed = 2.2;
            mc.player.setYRot(0);
            mc.player.setXRot(0);
        }));
        st.add(step(320, (mc, s) -> shot(mc, "oc_bomber_flying")));
        st.add(step(322, (mc, s) -> {
            if (mc.level.getEntity(bomberId) instanceof dev.octocraft.vehicle.VehicleEntity b) {
                b.holdYaw = 0;
                b.holdPitch = 0;
                AirControls.devLook = true;                           // looking round holds the course
                mc.player.setXRot(35);                                // looking down ahead: the bomb mark in view
                log(String.format("bomber at %.1f,%.1f,%.1f speed %.2f", b.getX(), b.getY(), b.getZ(), b.speed));
            }
        }));
        st.add(step(330, (mc, s) -> shot(mc, "oc_bomb_mark")));
        for (int i = 0; i < 4; i++) {
            st.add(step(336 + i * 6, (mc, s) -> s.execute(() -> {
                var b = (dev.octocraft.vehicle.VehicleEntity) s.overworld().getEntity(bomberId);
                log(String.format("bomb away: %s at %.1f,%.1f,%.1f motion %s", dev.octocraft.vehicle.Gunnery.dropBomb(s.overworld(), b, player(s)),
                        b.getX(), b.getY(), b.getZ(), b.motion));
            })));
        }
        st.add(step(372, (mc, s) -> shot(mc, "oc_bombs_falling")));
        st.add(step(400, (mc, s) -> {
            if (mc.level.getEntity(bomberId) instanceof dev.octocraft.vehicle.VehicleEntity b) {
                AirControls.devLook = true;                           // looking round (the course held)
                mc.player.setYRot(180);                               // look back at the target
                mc.player.setXRot(25);
            }
        }));
        st.add(step(412, (mc, s) -> shot(mc, "oc_bomb_hits")));
        st.add(step(440, (mc, s) -> s.execute(() -> {
            logVehicle(s, targetId, "target after bombing");
            logVehicle(s, bomberId, "bomber");
        })));
        st.add(step(445, (mc, s) -> shot(mc, "oc_after_bombing")));
        st.add(step(450, (mc, s) -> AirControls.devLook = false));
        return st;
    }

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
            dev.octocraft.vehicle.Convoys.testUnit(p, "ship_central_european");
            var v = newest(p.serverLevel(), "ship_central_european");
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

    private static List<Step> viewSteps() {
        List<Step> st = new ArrayList<>();
        String[] models = {"jeep_nordic", "jeep_north_african", "truck_central_european", "tank_central_european", "apc_mediterranean"};
        st.add(step(0, (mc, s) -> s.execute(() -> { command(s, "gamemode creative"); command(s, "time set noon"); })));
        for (int i = 0; i < models.length; i++) {
            String m = models[i];
            int t0 = 10 + i * 60;
            st.add(step(t0, (mc, s) -> s.execute(() -> {
                ServerPlayer p = player(s);
                p.stopRiding();
                p.teleportTo(p.serverLevel(), -200.5 - 30 * java.util.Arrays.asList(models).indexOf(m), -60, 0.5, 0, 0);
            })));
            st.add(step(t0 + 6, (mc, s) -> s.execute(() -> {
                ServerPlayer p = player(s);
                dev.octocraft.vehicle.Convoys.testUnit(p, m);
                var v = newest(p.serverLevel(), m);
                if (v == null) { log("views: no " + m + " spawned"); return; }
                v.moveTo(v.getX(), v.getY(), v.getZ(), 0, 0);
                p.startRiding(v, true);
            })));
            st.add(step(t0 + 15, (mc, s) -> {
                mc.player.setYRot(mc.player.getVehicle() != null ? mc.player.getVehicle().getYRot() : 0);
                mc.player.setXRot(5);
                mc.options.setCameraType(net.minecraft.client.CameraType.FIRST_PERSON);
            }));
            st.add(step(t0 + 30, (mc, s) -> shot(mc, "oc_view_" + m + "_driver")));
            st.add(step(t0 + 32, (mc, s) -> { mc.options.setCameraType(net.minecraft.client.CameraType.THIRD_PERSON_BACK); mc.player.setXRot(12); }));
            st.add(step(t0 + 45, (mc, s) -> shot(mc, "oc_view_" + m + "_orbit")));
        }
        st.add(step(10 + models.length * 60, (mc, s) -> {
            mc.options.setCameraType(net.minecraft.client.CameraType.FIRST_PERSON);   // later scenarios expect it
            s.execute(() -> player(s).stopRiding());
        }));
        return st;
    }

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
            tryLog("nation", () -> dev.octocraft.world.TerritoryService.createNation(p, "Devtest Republic", 0x3366AA, "central_european"));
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
                        net.minecraft.core.Direction.SOUTH, at[0] == bx ? "Alpha" : "Beta", "central_european")));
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

    private static dev.octocraft.vehicle.VehicleEntity tested;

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

    private static List<Step> supplySteps() {
        List<Step> st = new ArrayList<>();
        BlockPos at = new BlockPos(1400, 0, 1400);
        st.add(step(0, (mc, s) -> s.execute(() -> {
            ServerPlayer p = player(s);
            dev.octocraft.world.TerritoryService.createNation(p, "Supply Test", 0x557733, "central_european");
            foundTestTown(s, at, "central_european", "Depotburg");
            TownRecord town = townNamed(s, "Depotburg");
            OctoWorld.get(s).setTier(s, town, dev.octocraft.world.SettlementTier.CITY);
            town = townNamed(s, "Depotburg");
            TownData.get(s).state(town.id()).tier = town.tier();
            log("supply: town nation " + town.nation() + " depot " + placeAnywhere(s, town, "supply_depot") + " airfield " + placeAnywhere(s, town, "airfield"));
            command(s, "octocraft town finish");
            TownState ts = TownData.get(s).state(town.id());
            for (String[] e : new String[][]{{"fuel", "200"}, {"ap_shells", "60"}, {"artillery_shells", "60"}, {"small_arms_ammo", "200"},
                    {"aerial_bombs", "20"}, {"tank", "2"}, {"fighter", "1"}, {"truck", "1"}})
                ts.stockpile.merge("octocraft:" + e[0], Integer.parseInt(e[1]), Integer::sum);
            log("supply: stock " + stock(s, "Depotburg", "fuel", "ap_shells", "tank", "fighter"));
        })));
        // take a tank out at the depot: fuelled and armed from the stock
        st.add(step(30, (mc, s) -> s.execute(() -> {
            ServerPlayer p = player(s);
            TownRecord town = townNamed(s, "Depotburg");
            BlockPos d = dev.octocraft.logistics.LogisticsService.terminal(TownData.get(s).state(town.id()), Octocraft.id("supply_depot"));
            log("supply: depot terminal " + d);
            if (d == null) return;
            p.teleportTo(s.overworld(), d.getX() + 0.5, d.getY() + 1, d.getZ() + 0.5, 0, 0);
            var mine = dev.octocraft.world.OctoWorldData.get(s).state.nationOf(p.getUUID());
            dev.octocraft.vehicle.Supply.deploy(p, mine, town.id(), "tank");
            tested = newest(s.overworld(), "tank_central_european");
            log("supply: tank out: " + vstate(s, tested));
            log("supply: stock after: " + stock(s, "Depotburg", "fuel", "ap_shells", "artillery_shells", "tank"));
            if (tested != null) p.startRiding(tested, true);
        })));
        // drive it 5 seconds on W: fuel burns with the distance
        st.add(step(40, (mc, s) -> { command(s, "gamemode survival"); mc.options.keyUp.setDown(true); }));
        st.add(step(140, (mc, s) -> mc.options.keyUp.setDown(false)));
        st.add(step(160, (mc, s) -> s.execute(() -> {
            log("supply: after driving: " + vstate(s, tested));
            var f = dev.octocraft.vehicle.Convoys.freight(s, tested.freight);
            f.fuel = 0;                                                   // run it dry
        })));
        st.add(step(185, (mc, s) -> s.execute(() -> log("supply: dry, before W: " + vstate(s, tested)))));
        st.add(step(190, (mc, s) -> mc.options.keyUp.setDown(true)));
        st.add(step(250, (mc, s) -> mc.options.keyUp.setDown(false)));
        st.add(step(260, (mc, s) -> s.execute(() -> {
            log("supply: dry, after 3 s of W (should not have moved): " + vstate(s, tested));
            ServerPlayer p = player(s);
            p.stopRiding();
            p.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, new ItemStack(ModItems.FUEL.get(), 3));
            log("supply: jerry cans by hand -> " + tested.interact(p, net.minecraft.world.InteractionHand.MAIN_HAND) + ": " + vstate(s, tested)
                    + " hand now " + p.getMainHandItem());
            p.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, ItemStack.EMPTY);
            // back to the depot with most of its ammunition fired
            TownRecord town = townNamed(s, "Depotburg");
            BlockPos d = dev.octocraft.logistics.LogisticsService.terminal(TownData.get(s).state(town.id()), Octocraft.id("supply_depot"));
            tested.moveTo(d.getX() + 0.5, d.getY(), d.getZ() + 0.5, tested.getYRot(), 0);
            f(s).cargo.put("octocraft:ap_shells", 2);
            TownData.get(s).state(town.id()).stockpile.keySet().removeIf(k -> k.startsWith("minecraft:"));   // room to park it
            tested.refreshAmmo(f(s));
            command(s, "gamemode creative");
        })));
        st.add(step(330, (mc, s) -> s.execute(() -> {
            log("supply: after 3 s at the depot: " + vstate(s, tested));
            log("supply: stock: " + stock(s, "Depotburg", "fuel", "ap_shells", "tank"));
            log("supply: store -> " + dev.octocraft.vehicle.Supply.store(player(s), tested, f(s)).getString() + "; removed " + tested.isRemoved()
                    + "; stock " + stock(s, "Depotburg", "fuel", "ap_shells", "tank"));
        })));
        // a fighter from the hangar, shot about, repaired at the airfield, put back
        st.add(step(340, (mc, s) -> s.execute(() -> {
            ServerPlayer p = player(s);
            TownRecord town = townNamed(s, "Depotburg");
            BlockPos a = dev.octocraft.logistics.LogisticsService.terminal(TownData.get(s).state(town.id()), Octocraft.id("airfield"));
            log("supply: airfield terminal " + a);
            if (a == null) return;
            p.teleportTo(s.overworld(), a.getX() + 0.5, a.getY() + 1, a.getZ() + 0.5, 0, 0);
            dev.octocraft.vehicle.Supply.deploy(p, dev.octocraft.world.OctoWorldData.get(s).state.nationOf(p.getUUID()), town.id(), "fighter");
            tested = newest(s.overworld(), "fighter_central_european");
            if (tested == null) { log("supply: no fighter"); return; }
            f(s).damage.put(0, 120f);
            tested.knockOut(dev.octocraft.vehicle.Armour.Module.ENGINE);
            log("supply: fighter out and shot up: " + vstate(s, tested));
        })));
        st.add(step(420, (mc, s) -> s.execute(() -> {
            if (tested == null || tested.isRemoved()) return;
            log("supply: fighter after 4 s at the airfield: " + vstate(s, tested));
            log("supply: hangar -> " + dev.octocraft.vehicle.Supply.store(player(s), tested, f(s)).getString() + "; stock " + stock(s, "Depotburg", "fighter", "fuel"));
        })));
        // a forward supply hub: a lorry with fuel and shells, a thirsty tank beside it, far from any depot
        st.add(step(430, (mc, s) -> s.execute(() -> {
            player(s).teleportTo(s.overworld(), 1700.5, -59, 1400.5, 0, 0);       // load the ground first
        })));
        st.add(step(436, (mc, s) -> s.execute(() -> {
            ServerPlayer p = player(s);
            dev.octocraft.vehicle.Convoys.testUnit(p, "truck_central_european");
            var lorry = newest(s.overworld(), "truck_central_european");
            var lf = dev.octocraft.vehicle.Convoys.freight(s, lorry.freight);
            lf.cargo.put("octocraft:fuel", 40);
            lf.cargo.put("octocraft:ap_shells", 20);
            log("supply: hub -> " + dev.octocraft.vehicle.Supply.toggleHub(p, lorry, lf).getString() + " named " + lorry.getCustomName());
            p.teleportTo(s.overworld(), 1690.5, -59, 1400.5, 0, 0);
            dev.octocraft.vehicle.Convoys.testUnit(p, "tank_central_european");
            tested = newest(s.overworld(), "tank_central_european");
            f(s).fuel = 1;
            f(s).cargo.put("octocraft:ap_shells", 0);
            log("supply: thirsty tank by the hub: " + vstate(s, tested));
        })));
        st.add(step(500, (mc, s) -> s.execute(() -> {
            var lorry = newest(s.overworld(), "truck_central_european");
            log("supply: tank after 3.5 s by the hub: " + vstate(s, tested));
            log("supply: hub lorry now: " + vstate(s, lorry));
        })));
        st.add(step(505, (mc, s) -> shot(mc, "oc_supply_hub")));
        // a cargo ship in a channel; a jeep on the bank hoisted aboard, carried, hoisted ashore
        st.add(step(510, (mc, s) -> s.execute(() -> player(s).teleportTo(s.overworld(), 1650.5, -58, 1598.5, 0, 20))));
        st.add(step(520, (mc, s) -> s.execute(() -> command(s, "fill 1600 -63 1602 1700 -61 1622 water"))));
        st.add(step(530, (mc, s) -> s.execute(() -> {
            ServerPlayer p = player(s);
            dev.octocraft.vehicle.Convoys.testUnit(p, "ship_central_european");
            var ship = newest(s.overworld(), "ship_central_european");
            ship.moveTo(1650.5, -60, 1612.5, 90, 0);
            p.teleportTo(s.overworld(), 1652.5, -59, 1599.5, 180, 0);
            dev.octocraft.vehicle.Convoys.testUnit(p, "jeep_central_european");
            tested = newest(s.overworld(), "jeep_central_european");
            tested.moveTo(1652.5, -60, 1599.5, 90, 0);
        })));
        st.add(step(560, (mc, s) -> s.execute(() -> {
            var ship = newest(s.overworld(), "ship_central_european");
            log("supply: hoist aboard -> " + dev.octocraft.vehicle.Supply.hoist(player(s), tested).getString());
            log(String.format("supply: jeep rel ship %.2f,%.2f,%.2f on deck of %s", tested.getX() - ship.getX(), tested.getY() - ship.getY(),
                    tested.getZ() - ship.getZ(), tested.shipUnder() == null ? "nothing" : tested.shipUnder().model()));
            player(s).teleportTo(s.overworld(), ship.getX(), ship.getY() + 8, ship.getZ(), 0, 0);
        })));
        st.add(step(580, (mc, s) -> s.execute(() -> {
            var ship = newest(s.overworld(), "ship_central_european");
            log("supply: take the helm: " + ship.interact(player(s), net.minecraft.world.InteractionHand.MAIN_HAND));
        })));
        for (int t = 590; t <= 650; t += 2)
            st.add(step(t, (mc, s) -> { if (mc.player != null && mc.player.getVehicle() instanceof dev.octocraft.vehicle.VehicleEntity v && v.ship()) v.speed = 0.25; }));
        st.add(step(652, (mc, s) -> { if (mc.player != null && mc.player.getVehicle() instanceof dev.octocraft.vehicle.VehicleEntity v && v.ship()) v.speed = 0; }));
        st.add(step(700, (mc, s) -> s.execute(() -> {
            var ship = newest(s.overworld(), "ship_central_european");
            player(s).stopRiding();
            log(String.format("supply: after steaming, ship at %.1f,%.1f; jeep rel ship %.2f,%.2f,%.2f still on deck %s", ship.getX(), ship.getZ(),
                    tested.getX() - ship.getX(), tested.getY() - ship.getY(), tested.getZ() - ship.getZ(), tested.shipUnder() != null));
        })));
        st.add(step(705, (mc, s) -> shot(mc, "oc_supply_ship")));
        st.add(step(720, (mc, s) -> s.execute(() -> {
            log("supply: hoist ashore -> " + dev.octocraft.vehicle.Supply.hoist(player(s), tested).getString() + " jeep at " + vstate(s, tested));
        })));
        // the nation-wide bottleneck list
        st.add(step(730, (mc, s) -> mc.setScreen(new BottleneckScreen(null))));
        st.add(step(760, (mc, s) -> shot(mc, "oc_bottlenecks")));
        st.add(step(770, (mc, s) -> mc.setScreen(null)));
        // a negotiated peace: the player's nation at war with Testland, proposes terms, Testland's leader accepts
        st.add(step(780, (mc, s) -> s.execute(() -> {
            ServerPlayer p = player(s);
            var data = dev.octocraft.world.OctoWorldData.get(s);
            var w = data.state;
            var a = w.nationOf(p.getUUID());
            var b = new dev.octocraft.world.Nation(java.util.UUID.randomUUID(), "Testland", 0x993333, p.getUUID());
            b.members.remove(p.getUUID());
            w.nations.put(b.id, b);
            long c1 = net.minecraft.world.level.ChunkPos.asLong(300, 300), c2 = net.minecraft.world.level.ChunkPos.asLong(301, 300);
            w.claims.put(c1, b.id);
            w.claims.put(c2, b.id);
            w.setRelation(a.id, b.id, dev.octocraft.world.Relation.WAR);
            dev.octocraft.world.TerritoryService.diplomacy(p, b.id, dev.octocraft.world.TerritoryService.DiploAction.MAKE_PEACE);
            log("peace: map button -> relation " + w.relation(a.id, b.id) + ", offers " + w.offers.stream().map(o -> o.kind() + " take " + o.take().length).toList());
            w.offers.clear();
            dev.octocraft.world.diplo.DiplomacyService.handle(p, dev.octocraft.world.diplo.DiplomacyService.Op.PROPOSE, b.id.toString(), "PEACE", "",
                    List.of(), List.of(c1), "We keep the border chunk", 10, 48);
            var offer = w.offers.stream().filter(o -> o.kind() == dev.octocraft.world.diplo.Offer.Kind.PEACE).findFirst().orElse(null);
            log("peace: proposed -> " + (offer == null ? "NO OFFER" : "take " + offer.take().length + " truce " + offer.duration() + " days"));
            if (offer == null) return;
            a.members.remove(p.getUUID());                                // the player answers as Testland's leader
            b.members.add(p.getUUID());
            dev.octocraft.world.diplo.DiplomacyService.handle(p, dev.octocraft.world.diplo.DiplomacyService.Op.ACCEPT, offer.id().toString(), "", "",
                    List.of(), List.of(), "", 0, 0);
            b.members.remove(p.getUUID());
            a.members.add(p.getUUID());
            log("peace: accepted -> relation " + w.relation(a.id, b.id) + ", chunk 300,300 owner " + (a.id.equals(w.claims.get(c1)) ? "us" : "Testland")
                    + ", chunk 301,300 owner " + (a.id.equals(w.claims.get(c2)) ? "us" : "Testland")
                    + ", truce " + (w.agreement(dev.octocraft.world.diplo.AgreementType.NON_AGGRESSION, a.id, b.id) != null));
            // peace offered when not at war is refused
            dev.octocraft.world.diplo.DiplomacyService.handle(p, dev.octocraft.world.diplo.DiplomacyService.Op.PROPOSE, b.id.toString(), "PEACE", "",
                    List.of(), List.of(), "", 0, 48);
            log("peace: offer while at peace -> " + w.offers.stream().filter(o -> o.kind() == dev.octocraft.world.diplo.Offer.Kind.PEACE).count() + " offers (want 0)");
        })));
        return st;
    }

    // ---------------------------------------------------------------- barracks, manpower, designs, divisions

    private static String armyState(MinecraftServer s, String town) {
        TownRecord t = townNamed(s, town);
        TownState st = TownData.get(s).state(t.id());
        var w = dev.octocraft.world.OctoWorldData.get(s).state;
        var mp = dev.octocraft.war.ArmyService.manpower(s, t.nation());
        return "pop " + st.population + ", beds " + mp.beds() + ", soldiers " + mp.soldiers() + ", divisions "
                + w.divisions.stream().map(d -> d.name + "(" + d.men + (d.training() ? ", training" : ", ready") + ")").toList()
                + ", stock " + stock(s, town, "rifle", "machine_gun", "uniform", "tank", "half_track", "radio_set", "truck");
    }

    private static List<Step> armySteps() {
        List<Step> st = new ArrayList<>();
        BlockPos at = new BlockPos(2200, 0, 2200);
        st.add(step(0, (mc, s) -> s.execute(() -> {
            ServerPlayer p = player(s);
            dev.octocraft.world.TerritoryService.createNation(p, "Army Test", 0x446688, "central_european");
            foundTestTown(s, at, "central_european", "Kasernstadt");
            TownRecord town = townNamed(s, "Kasernstadt");
            OctoWorld.get(s).setTier(s, town, dev.octocraft.world.SettlementTier.CITY);
            town = townNamed(s, "Kasernstadt");
            TownData.get(s).state(town.id()).tier = town.tier();
            log("army: small barracks " + placeAnywhere(s, town, "small_barracks") + ", barracks " + placeAnywhere(s, town, "barracks")
                    + ", housing " + placeAnywhere(s, town, "workers_housing") + " " + placeAnywhere(s, town, "workers_housing"));
            command(s, "octocraft town finish");
            command(s, "octocraft town population 300");
            TownState ts = TownData.get(s).state(town.id());
            for (String[] e : new String[][]{{"rifle", "300"}, {"submachine_gun", "60"}, {"machine_gun", "60"}, {"uniform", "300"},
                    {"tank", "12"}, {"half_track", "8"}, {"radio_set", "8"}, {"truck", "20"}, {"armoured_car", "4"}, {"field_gun", "6"}, {"mortar", "4"}})
                ts.stockpile.merge("octocraft:" + e[0], Integer.parseInt(e[1]), Integer::sum);
            TownService.recompute(ts);
            log("army: start: " + armyState(s, "Kasernstadt"));
            // two designs: a panzer division and an infantry division
            List<String> pz = new ArrayList<>(java.util.Collections.nCopies(20, ""));
            for (int i = 0; i < 4; i++) pz.set(i, "medium_tank");
            for (int i = 4; i < 8; i++) pz.set(i, "mechanised_infantry");
            pz.set(8, "scout_car"); pz.set(9, "artillery");
            pz.set(16, "hq"); pz.set(17, "radio_company"); pz.set(18, "supply_company");
            pz.set(19, "light_infantry");                                  // a line unit in a support slot: dropped
            dev.octocraft.war.ArmyService.handle(p, dev.octocraft.war.ArmyService.Op.SAVE_TEMPLATE, "", "Panzer Division", pz);
            List<String> inf = new ArrayList<>(java.util.Collections.nCopies(20, ""));
            for (int i = 0; i < 9; i++) inf.set(i, "light_infantry");
            inf.set(9, "mg_team"); inf.set(10, "mg_team"); inf.set(11, "at_gun"); inf.set(12, "mortar_team");
            inf.set(16, "hq");
            dev.octocraft.war.ArmyService.handle(p, dev.octocraft.war.ArmyService.Op.SAVE_TEMPLATE, "", "Infantry Division", inf);
            // every unit: each one's equipment must be a real item, and a design of all the line units and one of all the support
            for (var u : dev.octocraft.war.UnitType.ALL.values()) {
                for (String item : u.equipment().keySet())
                    if (net.minecraft.core.registries.BuiltInRegistries.ITEM.getOptional(net.minecraft.resources.ResourceLocation.parse(item)).isEmpty())
                        log("army: UNIT " + u.id() + " needs unknown item " + item);
            }
            for (var u : dev.octocraft.war.UnitType.ALL.values())
                u.equipment().forEach((item, k) -> ts.stockpile.merge(item, k * 2, Integer::sum));
            TownService.recompute(ts);
            List<String> every = new ArrayList<>(java.util.Collections.nCopies(20, ""));
            var lineUnits = dev.octocraft.war.UnitType.line();
            for (int i = 0; i < Math.min(16, lineUnits.size()); i++) every.set(i, lineUnits.get(i).id());
            var sup = dev.octocraft.war.UnitType.supportUnits();
            for (int i = 0; i < 4 && i < sup.size(); i++) every.set(16 + i, sup.get(i).id());
            dev.octocraft.war.ArmyService.handle(p, dev.octocraft.war.ArmyService.Op.SAVE_TEMPLATE, "", "Every Line Unit", every);
            List<String> support = new ArrayList<>(java.util.Collections.nCopies(20, ""));
            support.set(0, "light_infantry");
            for (int i = 4; i < sup.size() && i < 8; i++) support.set(16 + i - 4, sup.get(i).id());
            dev.octocraft.war.ArmyService.handle(p, dev.octocraft.war.ArmyService.Op.SAVE_TEMPLATE, "", "Other Support", support);
            List<String> rest = new ArrayList<>(java.util.Collections.nCopies(20, ""));
            rest.set(0, "light_infantry");
            for (int i = 8; i < sup.size() && i < 12; i++) rest.set(16 + i - 8, sup.get(i).id());
            if (sup.size() > 8) dev.octocraft.war.ArmyService.handle(p, dev.octocraft.war.ArmyService.Op.SAVE_TEMPLATE, "", "Last Support", rest);
            log("army: " + lineUnits.size() + " line units, " + sup.size() + " support companies");
            var w = dev.octocraft.world.OctoWorldData.get(s).state;
            for (var t : w.templates) {
                var d = t.stats();
                log(String.format("army: design %s slots %s -> men %d, soft %.1f hard %.1f def %.1f brk %.1f armour %.0f pierce %.0f org %.0f speed %.0f, bonuses %s, equipment %s",
                        t.name, t.slots(), d.men, d.soft, d.hard, d.defence, d.breakthrough, d.armour, d.piercing, d.org, d.speed,
                        d.bonuses.stream().map(b -> b.name()).toList(), d.equipment));
            }
        })));
        st.add(step(40, (mc, s) -> {
            ArmyScreen a = new ArmyScreen(null);
            ClientState.snapshot.templates.stream().filter(t -> t.name.equals("Panzer Division")).findFirst().ifPresent(a::load);
            mc.setScreen(a);
        }));
        st.add(step(70, (mc, s) -> shot(mc, "oc_army_designer")));
        st.add(step(75, (mc, s) -> mc.setScreen(new ArmyScreen.Picker(mc.screen, false, x -> {}))));
        st.add(step(100, (mc, s) -> shot(mc, "oc_army_picker")));
        st.add(step(105, (mc, s) -> mc.setScreen(null)));
        // train both; then one too many for the beds
        st.add(step(110, (mc, s) -> s.execute(() -> {
            var w = dev.octocraft.world.OctoWorldData.get(s).state;
            var n = w.nationOf(player(s).getUUID());
            TownRecord town = townNamed(s, "Kasernstadt");
            for (String name : List.of("Panzer Division", "Infantry Division", "Every Line Unit", "Other Support", "Last Support", "Infantry Division")) {
                if (w.templates.stream().noneMatch(x -> x.name.equals(name))) continue;
                var t = w.templates.stream().filter(x -> x.name.equals(name)).findFirst().orElseThrow();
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
            var d = w.divisions.getFirst();
            log("army: disband " + d.name + " -> " + dev.octocraft.war.ArmyService.disband(s, w, n, d.id.toString()));
            log("army: after disbanding: " + armyState(s, "Kasernstadt"));
        })));
        return st;
    }

    private static dev.octocraft.world.Freight f(MinecraftServer s) { return dev.octocraft.vehicle.Convoys.freight(s, tested.freight); }

    // ---------------------------------------------------------------- every seat filled, seen from above and the side

    private static List<Step> seatSteps() {
        List<Step> st = new ArrayList<>();
        String[] models = {"truck_central_european", "truck_anglo_american", "apc_central_european", "apc_anglo_american",
                "apc_north_african", "tank_eastern_european", "jeep_central_european", "horse_wagon", "bomber_anglo_american"};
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
        String[] models = {"truck_anglo_american", "truck_central_european", "truck_east_asian", "truck_french", "truck_eastern_european",
                "apc_eastern_european", "apc_low_countries", "apc_anglo_american", "jeep_central_european", "jeep_eastern_european",
                "tank_eastern_european", "tank_east_asian", "loco_central_european", "wagon_covered", "coach", "horse_wagon",
                "fighter_central_european", "bomber_central_european", "cas_anglo_american", "recon_french",
                "htank_central_european", "tank_central_european", "htank_north_african", "ltank_east_asian", "td_central_european",
                "htank_french", "tank_anglo_american", "spaa_nordic"};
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

    /** sounds the client started (the kit test's audio check), by name */
    private static final java.util.Map<String, Integer> HEARD = new java.util.concurrent.ConcurrentHashMap<>();
    private static dev.octocraft.vehicle.VehicleEntity kitV;
    private static Vec3 kitFrom;

    /** every division-kit model (light/heavy tanks, tank destroyers, SPAA, motorcycles, towed guns, MGs, mortars) and the
     * older vehicles: spawned, ridden, driven, turret laid, every weapon fired, sounds heard, one screenshot each;
     * then the new equipment taken out of a supply depot and put back */
    private static List<Step> kitSteps() {
        List<Step> st = new ArrayList<>();
        String[] kinds = {"ltank", "tank", "htank", "td", "spaa", "apc", "jeep", "moto", "atgun", "aagun", "fgun", "mg", "mortar"};
        String[] cults = {"central_european", "eastern_european", "french", "low_countries", "mediterranean", "anglo_american",
                "north_african", "east_asian", "nordic", "south_american"};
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
                log(String.format("kit %s: type %s kind %s armoured=%s tracked=%s emplaced=%s turreted=%s weapon %s gun %s health %.0f fuel %s"
                                + " size %.2fx%.2fx%.2f seats %d load %s ammo %s plates %s", m, dev.octocraft.vehicle.VehicleSizes.type(m),
                        dev.octocraft.vehicle.VehicleSizes.kind(m), dev.octocraft.vehicle.VehicleSizes.armoured(m),
                        dev.octocraft.vehicle.VehicleSizes.tracked(m), dev.octocraft.vehicle.VehicleSizes.emplaced(m),
                        dev.octocraft.vehicle.VehicleSizes.turreted(m), dev.octocraft.vehicle.Gunnery.weapon(m),
                        dev.octocraft.vehicle.Gunnery.weapon(m) == null ? "-" : dev.octocraft.vehicle.Armour.gun(m).name(),
                        dev.octocraft.vehicle.VehicleSizes.health(m), tank == null ? "none" : (int) tank.cans() + " cans",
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
                log("kit " + m + ": client model " + quads + " quads, engine " + md.engine() + ", tracks " + md.tracks() + ", groups " + groups);
            }));
            st.add(step(t0 + 7, (mc, s) -> mc.options.keyUp.setDown(true)));
            st.add(step(t0 + 26, (mc, s) -> shot(mc, "oc_kit_" + m)));
            st.add(step(t0 + 28, (mc, s) -> mc.options.keyUp.setDown(false)));
            st.add(step(t0 + 30, (mc, s) -> s.execute(() -> {
                if (kitV == null) return;
                log(String.format("kit %s: drove %.2f m in 1 s of W (speed %.3f)", m, kitV.position().distanceTo(kitFrom), kitV.speed));
                if (dev.octocraft.vehicle.VehicleSizes.turreted(m))          // lay the turret round to the right, up for AA
                    kitV.layOn(new float[] {kitV.getYRot() + 90, dev.octocraft.vehicle.VehicleEntity.antiAir(m) ? 60 : 4},
                            s.overworld().getGameTime());
            })));
            for (int t = t0 + 31; t < t0 + 50; t += 3)
                st.add(step(t, (mc, s) -> s.execute(() -> {
                    if (kitV != null && dev.octocraft.vehicle.VehicleSizes.turreted(m))
                        kitV.layOn(new float[] {kitV.getYRot() + 90, dev.octocraft.vehicle.VehicleEntity.antiAir(m) ? 60 : 4}, s.overworld().getGameTime());
                })));
            st.add(step(t0 + 50, (mc, s) -> s.execute(() -> {
                if (kitV == null) return;
                ServerPlayer p = player(s);
                Vec3 ahead = p.getEyePosition().add(kitV.forward()[0] * 60, 2, kitV.forward()[1] * 60);
                boolean fired = dev.octocraft.vehicle.Gunnery.weapon(m) != null && dev.octocraft.vehicle.Gunnery.fire(s.overworld(), kitV, p, ahead);
                boolean coax = dev.octocraft.vehicle.VehicleSizes.turreted(m) && dev.octocraft.vehicle.Gunnery.fireCoax(s.overworld(), kitV, p);
                log(String.format("kit %s: turret %.1f gun %.1f after laying; fired main=%s coax=%s ammo now %s", m, kitV.turret(), kitV.gun(),
                        fired, coax, java.util.Arrays.toString(kitV.ammo())));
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
        String[] items = {"light_tank", "heavy_tank", "tank_destroyer", "spaa", "motorcycle", "anti_tank_gun", "field_gun", "aa_gun",
                "machine_gun", "mortar"};
        st.add(step(t1, (mc, s) -> s.execute(() -> {
            ServerPlayer p = player(s);
            BlockPos at = new BlockPos(9000, 0, 9000);
            if (dev.octocraft.world.OctoWorldData.get(s).state.nationOf(p.getUUID()) == null)
                dev.octocraft.world.TerritoryService.createNation(p, "Kit Test", 0x665544, "central_european");
            if (townNamed(s, "Depotburg") == null) foundTestTown(s, at, "central_european", "Parkstadt");   // the supply test's town if it ran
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

    /** machine guns and mortars packed up and set up again; an anti-tank gun hitched to a lorry, towed, unhitched */
    private static List<Step> emplaceSteps() {
        List<Step> st = new ArrayList<>();
        double X = 20000.5, Z = 0.5;
        st.add(step(0, (mc, s) -> s.execute(() -> {
            command(s, "gamemode creative");
            command(s, "kill @e[type=octocraft:vehicle]");
            player(s).teleportTo(s.overworld(), X, groundY == 0 ? -60 : groundY, Z, 0, 20);
        })));
        st.add(step(10, (mc, s) -> s.execute(() -> {
            ServerPlayer p = player(s);
            p.getInventory().clearContent();
            var mg = dev.octocraft.vehicle.Emplacements.setUp(s.overworld(), p, "mg", X, Z + 3);
            var mo = dev.octocraft.vehicle.Emplacements.setUp(s.overworld(), p, "mortar", X + 3, Z + 3);
            log("emplace: set up " + (mg == null ? "nothing" : mg.model() + " ammo " + java.util.Arrays.toString(mg.ammo()))
                    + ", " + (mo == null ? "nothing" : mo.model()));
            if (mg == null) return;
            var f = dev.octocraft.vehicle.Convoys.freight(s, mg.freight);
            f.cargo.put("octocraft:small_arms_ammo", 20);              // as if loaded by hand
            mg.refreshAmmo(f);
            log("emplace: pack mg -> " + dev.octocraft.vehicle.Emplacements.sneakUse(s.overworld(), mg, f, p) + " removed " + mg.isRemoved()
                    + "; inventory mg " + p.getInventory().countItem(ModItems.MACHINE_GUN.get())
                    + " ammo " + p.getInventory().countItem(ModItems.SMALL_ARMS_AMMO.get()));
            var fm = dev.octocraft.vehicle.Convoys.freight(s, mo.freight);
            log("emplace: pack mortar -> removed " + (dev.octocraft.vehicle.Emplacements.sneakUse(s.overworld(), mo, fm, p) != null && mo.isRemoved())
                    + "; inventory mortar " + p.getInventory().countItem(ModItems.MORTAR.get()));
        })));
        // an anti-tank gun: the crew can't push it off (W does nothing), a lorry tows it
        st.add(step(30, (mc, s) -> s.execute(() -> {
            ServerPlayer p = player(s);
            p.teleportTo(s.overworld(), X, groundY, Z - 20, 0, 0);
            dev.octocraft.vehicle.Convoys.testUnit(p, "atgun_central_european");
            towGun = newest(s.overworld(), "atgun_central_european");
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
            dev.octocraft.vehicle.Convoys.testUnit(p, "truck_central_european");
            towTruck = newest(s.overworld(), "truck_central_european");
            double[] gf = towGun.forward();                               // the lorry's tail by the gun's trail, pointing away
            double back = towGun.size().length() / 2 + towTruck.size().length() / 2 + 1;
            towTruck.moveTo(towGun.getX() - gf[0] * back, towGun.getY(), towGun.getZ() - gf[1] * back, towGun.getYRot() + 180, 0);
            var f = dev.octocraft.vehicle.Convoys.freight(s, towGun.freight);
            dev.octocraft.vehicle.Emplacements.sneakUse(s.overworld(), towGun, f, p);
            log("emplace: hitch -> " + dev.octocraft.vehicle.Emplacements.lastMessage + "; towedBy " + towGun.towedBy + " (truck " + towTruck.getUUID() + ")");
        })));
        for (int t = 80; t < 200; t++) {                                    // the lorry drives off and turns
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

    /** the gunner's sight and HUD in guns without a turret: a casemate tank destroyer, a towed gun, a mortar */
    private static List<Step> sightSteps() {
        List<Step> st = new ArrayList<>();
        String[] models = {"td_central_european", "atgun_central_european", "mortar_central_european", "tank_central_european"};
        st.add(step(0, (mc, s) -> s.execute(() -> {
            command(s, "gamemode creative");
            command(s, "time set noon");
            command(s, "kill @e[type=octocraft:vehicle]");
        })));
        for (int i = 0; i < models.length; i++) {
            String m = models[i];
            double x = 25000.5 + 60 * i;
            int t0 = 10 + i * 120;
            st.add(step(t0, (mc, s) -> s.execute(() -> player(s).teleportTo(s.overworld(), x, -59, -8, 0, 0))));
            st.add(step(t0 + 5, (mc, s) -> s.execute(() -> {
                ServerPlayer p = player(s);
                dev.octocraft.vehicle.Convoys.testUnit(p, m);
                kitV = newest(p.serverLevel(), m);
                if (kitV == null) { log("sight " + m + ": not spawned"); return; }
                p.startRiding(kitV, true);
                // a target 40 m ahead of it to lay on
                p.serverLevel().setBlock(net.minecraft.core.BlockPos.containing(kitV.getX() + kitV.forward()[0] * 40, kitV.getY() + 1,
                        kitV.getZ() + kitV.forward()[1] * 40), net.minecraft.world.level.block.Blocks.TARGET.defaultBlockState(), 3);
            })));
            st.add(step(t0 + 15, (mc, s) -> {
                var v = TankControls.commanded(mc);
                log("sight " + m + ": commanded=" + (v != null) + " fixed gun=" + TankControls.fixedGun(m) + " camera " + mc.options.getCameraType());
                if (kitV != null) {                                      // face the gun's way
                    mc.player.setYRot(kitV.getYRot());
                    mc.player.setXRot(m.startsWith("mortar") ? -30 : 0);
                }
            }));
            st.add(step(t0 + 30, (mc, s) -> shot(mc, "oc_sight_hud_" + m)));
            st.add(step(t0 + 35, (mc, s) -> TankControls.devSight(mc, true)));
            st.add(step(t0 + 40, (mc, s) -> log("sight " + m + ": in sight " + TankControls.inSight() + " camera " + mc.options.getCameraType())));
            st.add(step(t0 + 55, (mc, s) -> shot(mc, "oc_sight_view_" + m)));
            st.add(step(t0 + 60, (mc, s) -> s.execute(() -> {
                if (kitV == null) return;
                ServerPlayer p = player(s);
                dev.octocraft.vehicle.Gunnery.select(s.overworld(), kitV, p, 1);
                log("sight " + m + ": select HE -> shell " + kitV.shell());
            })));
            st.add(step(t0 + 100, (mc, s) -> s.execute(() -> {
                if (kitV == null) return;
                ServerPlayer p = player(s);
                Vec3 aim = p.getEyePosition().add(p.getLookAngle().scale(100));
                log("sight " + m + ": fire HE -> " + dev.octocraft.vehicle.Gunnery.fire(s.overworld(), kitV, p, aim) + " ammo " + java.util.Arrays.toString(kitV.ammo()));
            })));
            st.add(step(t0 + 104, (mc, s) -> shot(mc, "oc_sight_fire_" + m)));
            st.add(step(t0 + 110, (mc, s) -> { TankControls.devSight(mc, false); s.execute(() -> { player(s).stopRiding(); if (kitV != null) kitV.discard(); }); }));
        }
        return st;
    }

    // ---------------------------------------------------------------- territory growth

    private static List<Step> claimSteps() {
        List<Step> st = new ArrayList<>();
        st.add(step(0, (mc, s) -> s.execute(() -> {
            ServerPlayer p = player(s);
            var data = dev.octocraft.world.OctoWorldData.get(s);
            var w = data.state;
            if (w.nationOf(p.getUUID()) == null) dev.octocraft.world.TerritoryService.createNation(p, "Claimland", 0x3060C0, "central_european");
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
            // the national cap: 400 + 2 a resident
            List<Long> wide = new ArrayList<>();
            for (int dx = 0; dx < 30; dx++) for (int dz = 0; dz < 30; dz++) wide.add(net.minecraft.world.level.ChunkPos.asLong(cx - 60 + dx, cz + dz));
            int before = w.claimCount(mine.id);
            dev.octocraft.world.TerritoryService.claim(p, wide, true);
            log("claims cap test: asked 900 with cap " + dev.octocraft.world.TerritoryService.claimCap(mine) + " -> nation " + before + " -> " + w.claimCount(mine.id));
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
        net.minecraft.world.item.Item[] items = {dev.octocraft.registry.ModItems.FUEL.get(), dev.octocraft.registry.ModItems.SMALL_ARMS_AMMO.get(),
                dev.octocraft.registry.ModItems.ARTILLERY_SHELLS.get(), dev.octocraft.registry.ModItems.AP_SHELLS.get(),
                dev.octocraft.registry.ModItems.SHELL_CASINGS.get(), dev.octocraft.registry.ModItems.EXPLOSIVES.get(),
                dev.octocraft.registry.ModItems.MEDICAL_SUPPLIES.get(), dev.octocraft.registry.ModItems.RADIO_SET.get(),
                dev.octocraft.registry.ModItems.TYRES.get(), dev.octocraft.registry.ModItems.ENGINE.get(),
                dev.octocraft.registry.ModItems.AERO_ENGINE.get(), dev.octocraft.registry.ModItems.GUN_BARREL.get(),
                dev.octocraft.registry.ModItems.ARMOUR_PLATE.get(), dev.octocraft.registry.ModItems.AERIAL_BOMBS.get(),
                dev.octocraft.registry.ModItems.BOMB_500KG.get(), dev.octocraft.registry.ModItems.BOMB_1000LB.get(),
                dev.octocraft.registry.ModItems.BOMB_2000LB.get()};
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
    private static List<Step> navyLookSteps() {
        List<Step> st = new ArrayList<>();
        final int X = 310000, Z = 0;
        String[][] rows = {
                {"ship_battleship", "anglo_american", "central_european", "east_asian", "french", "south_american"},
                {"ship_cruiser", "mediterranean", "eastern_european", "nordic", "north_african", "east_asian"},
                {"ship_destroyer", "anglo_american", "central_european", "east_asian", "north_african", "mediterranean"}};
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
            log("navylooks: own destroyer launched " + dev.octocraft.vehicle.Convoys.testUnit(p, "ship_destroyer"));
        })));
        st.add(step(200, (mc, s) -> s.execute(() -> {
            ServerPlayer p = player(s);
            dev.octocraft.vehicle.VehicleEntity own = null;
            for (var e : p.serverLevel().getAllEntities())
                if (e instanceof dev.octocraft.vehicle.VehicleEntity v && v.model().equals("ship_destroyer")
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
            TownRecord t = testCity(s, at, "Mendham", false, "munitions_plant", "workers_housing", "workers_housing", "workers_housing");
            town[0] = t.id();
            TownState ts = TownData.get(s).state(t.id());
            ts.population = 30;
            for (String k : new String[] {"minecraft:oak_planks", "minecraft:cobblestone", "minecraft:stone_bricks", "minecraft:bricks",
                    "minecraft:glass", "octocraft:steel", "minecraft:iron_ingot", "minecraft:oak_log", "minecraft:stone"})
                ts.stockpile.merge(k, 300, Integer::sum);
            TownService.recompute(ts);
            for (PlacedBuilding b : ts.buildings) if (b.type.getPath().equals("munitions_plant")) hit[0] = b.origin;
            player(s).teleportTo(s.overworld(), hit[0].getX() - 25, -45, hit[0].getZ() - 25, -45, 30);
        })));
        st.add(step(100, (mc, s) -> s.execute(() -> {
            solid[0] = solidAround(s.overworld(), hit[0]);
            dev.octocraft.war.air.AirWar.stick(s.overworld(), hit[0]);
        })));
        st.add(step(140, (mc, s) -> shot(mc, "oc_repair_damaged")));
        for (int t = 200; t <= 4000; t += 200) {
            final int tt = t;
            st.add(step(t, (mc, s) -> s.execute(() -> {
                TownState ts = TownData.get(s).state(town[0]);
                for (PlacedBuilding b : ts.buildings) {
                    if (!b.type.getPath().equals("munitions_plant")) continue;
                    var e = BuildingTypes.get(b.type).orElseThrow();
                    log(String.format("repair: %d s damage %d repaired %d missing now %d status '%s' builders %d onSite %s paid %s",
                            tt / 20, b.damage, b.repaired, TownService.missing(s.overworld(), b, e), b.status,
                            ts.workers(dev.octocraft.town.Labour.build(b.id)), b.onSite, b.repairPaid)
                            + " | haulers " + ts.workers(dev.octocraft.town.Hauling.JOB) + " trips " + ts.trips.size() + " cap " + ts.haulCapacity
                            + " pop " + ts.population + " store " + ts.total() + "/" + ts.stats.storage + " '" + ts.haulStatus + "' glass " + ts.stockpile.get("minecraft:glass") + " carrying "
                            + ts.trips.stream().map(x -> x.what + "x" + x.count).toList());
                    if (tt == 4000) log("repair: " + (b.damage == 0 && TownService.missing(s.overworld(), b, e) == 0 ? "PASS" : "FAIL"));
                }
            })));
        }
        st.add(step(4010, (mc, s) -> shot(mc, "oc_repair_done")));
        st.add(step(4030, (mc, s) -> {}));
        return st;
    }

    /** a fleet low on coal lying off an ally's port coals from that town's stock (decided 2026-12-09) */
    private static List<Step> allyCoalSteps() {
        List<Step> st = new ArrayList<>();
        int X = 210000, Z = 210000;
        java.util.UUID[] fleet = new java.util.UUID[1];
        java.util.UUID[] allyTown = new java.util.UUID[1];
        st.add(step(0, (mc, s) -> s.execute(() -> {
            ServerPlayer p = player(s);
            var w = dev.octocraft.world.OctoWorldData.get(s).state;
            if (w.nationOf(p.getUUID()) == null) dev.octocraft.world.TerritoryService.createNation(p, "Coal Blue", 0x3B6FD9, "anglo_american");
            p.teleportTo(s.overworld(), X, -40, Z, 0, 20);
        })));
        st.add(step(40, (mc, s) -> s.execute(() -> {
            ServerPlayer p = player(s);
            var w = dev.octocraft.world.OctoWorldData.get(s).state;
            var blue = w.nationOf(p.getUUID());
            TownRecord home = testCity(s, new BlockPos(X, 0, Z + 3000), "Blue Home", false);
            TownRecord port = testCity(s, new BlockPos(X, 0, Z), "Ally Harbour", true, "port");
            var ally = new dev.octocraft.world.Nation(java.util.UUID.randomUUID(), "Coal Ally", 0x30A050, java.util.UUID.randomUUID());
            ally.culture = "north_african";
            w.nations.put(ally.id, ally);
            w.setRelation(blue.id, ally.id, dev.octocraft.world.Relation.ALLIANCE);
            OctoWorld.get(s).setNation(s, port, ally.id);
            allyTown[0] = port.id();
            TownState ts = TownData.get(s).state(port.id());
            ts.stockpile.put("minecraft:coal", 5000);
            BlockPos q = dev.octocraft.logistics.LogisticsService.terminal(ts, Octocraft.id("port"));
            log("allycoal: ally port terminal " + q + " coal " + ts.stockpile.get("minecraft:coal"));
            var f = navyFleet(s, blue.id, "Thirsty Fleet", (q != null ? q.getX() : X) - 30.5, (q != null ? q.getZ() : Z) + 0.5,
                    dev.octocraft.war.navy.ShipClass.DESTROYER, dev.octocraft.war.navy.ShipClass.CRUISER);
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

    /** a raid's bombs on a loaded town: craters in the ground and holes in the walls (blocks counted before and after) */
    private static List<Step> craterSteps() {
        List<Step> st = new ArrayList<>();
        BlockPos at = new BlockPos(90000, -60, 90000);
        long[] solid = new long[1];
        BlockPos[] hit = new BlockPos[1];
        st.add(step(0, (mc, s) -> s.execute(() -> {
            command(s, "gamemode creative");
            command(s, "time set noon");
            player(s).teleportTo(s.overworld(), at.getX() - 30, -50, at.getZ() - 30, -45, 25);
        })));
        st.add(step(40, (mc, s) -> s.execute(() -> {
            TownRecord t = testCity(s, at, "Bombstadt", false, "munitions_plant");
            TownState ts = TownData.get(s).state(t.id());
            for (PlacedBuilding b : ts.buildings) if (b.type.getPath().equals("munitions_plant")) hit[0] = b.origin;
            if (hit[0] == null) hit[0] = t.centre();
            solid[0] = solidAround(s.overworld(), hit[0]);
            log("craters: Bombstadt " + t.id() + " target " + hit[0] + " solid blocks before " + solid[0]
                    + " (bomb craters " + dev.octocraft.OctoConfig.BOMB_CRATERS.get() + ")");
            player(s).teleportTo(s.overworld(), hit[0].getX() - 25, -45, hit[0].getZ() - 25, -45, 30);
        })));
        st.add(step(100, (mc, s) -> shot(mc, "oc_craters_before")));
        st.add(step(105, (mc, s) -> s.execute(() -> dev.octocraft.war.air.AirWar.stick(s.overworld(), hit[0]))));
        st.add(step(140, (mc, s) -> s.execute(() -> {
            long after = solidAround(s.overworld(), hit[0]);
            boolean ok = after < solid[0] - 20;
            log("craters: " + (ok ? "PASS" : "FAIL") + " solid blocks " + solid[0] + " -> " + after + " (" + (solid[0] - after) + " broken)");
        })));
        st.add(step(160, (mc, s) -> shot(mc, "oc_craters_after")));
        st.add(step(180, (mc, s) -> {}));
        return st;
    }

    private static long solidAround(ServerLevel level, BlockPos c) {
        long n = 0;
        for (int x = -6; x <= 16; x++) for (int z = -6; z <= 16; z++) for (int y = -6; y <= 14; y++)
            if (!level.getBlockState(c.offset(x, y, z)).isAir()) n++;
        return n;
    }

    /** wings far beyond entity range drawn in Distant Horizons: a bomber stream and fighters at 400 to 1400 blocks */
    private static List<Step> farAircraftSteps() {
        List<Step> st = new ArrayList<>();
        double X = 27000.5, Z = 0.5;
        st.add(step(0, (mc, s) -> s.execute(() -> {
            command(s, "gamemode creative");
            command(s, "time set noon");
            command(s, "weather clear");
            player(s).teleportTo(s.overworld(), X, -40, Z, 180, -12);
        })));
        st.add(step(60, (mc, s) -> {
            var T = dev.octocraft.client.compat.FarAircraft.TEST;
            T.clear();
            Object[][] w = {{"b1", "bomber", 24, -500.0, 0.0, 0f}, {"b2", "bomber", 24, -900.0, 120.0, 0f},
                    {"f1", "fighter", 8, -650.0, -200.0, 90f}, {"t1", "transport", 12, -1400.0, -60.0, 0f}};
            for (Object[] o : w) {
                var t = new net.minecraft.nbt.CompoundTag();
                t.putString("id", (String) o[0]);
                t.putString("cls", (String) o[1]);
                t.putInt("planes", (Integer) o[2]);
                t.putDouble("x", X + (Double) o[4]);
                t.putDouble("z", Z + (Double) o[3]);
                t.putFloat("h", (Float) o[5]);
                t.putString("status", "EN_ROUTE");
                T.add(t);
            }
        }));
        st.add(step(160, (mc, s) -> shot(mc, "oc_far_aircraft")));
        st.add(step(165, (mc, s) -> s.execute(() -> player(s).teleportTo(s.overworld(), X + 500, -40, Z - 700, 90, -10))));
        st.add(step(240, (mc, s) -> shot(mc, "oc_far_aircraft_side")));
        st.add(step(245, (mc, s) -> dev.octocraft.client.compat.FarAircraft.TEST.clear()));
        st.add(step(270, (mc, s) -> shot(mc, "oc_far_aircraft_gone")));
        return st;
    }

    private static List<Step> uniformSteps() {
        List<Step> st = new ArrayList<>();
        String[] cs = {"central_european", "anglo_american", "eastern_european", "french", "low_countries", "mediterranean",
                "east_asian", "nordic", "north_african", "south_american"};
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
        // each man holding his army's hand grenade (drawn by PropRenderer from the stack's culture)
        st.add(step(t + 100, (mc, s) -> s.execute(() -> {
            for (var e : s.overworld().getEntitiesOfClass(dev.octocraft.war.SoldierEntity.class,
                    new net.minecraft.world.phys.AABB(X - 1, -62, Z - 2, X + cs.length * 1.6, -55, Z + 2))) {
                int i = (int) Math.round((e.getX() - X) / 1.6);
                if (i < 0 || i >= cs.length) continue;
                e.setPose(net.minecraft.world.entity.Pose.STANDING);
                var g = new ItemStack(dev.octocraft.registry.ModItems.HAND_GRENADE.get());
                net.minecraft.world.item.component.CustomData.update(net.minecraft.core.component.DataComponents.CUSTOM_DATA, g,
                        tg -> tg.putString("culture", cs[i]));
                e.setItemSlot(net.minecraft.world.entity.EquipmentSlot.MAINHAND, g);
            }
            player(s).teleportTo(s.overworld(), X + 4.0, -59.0, Z - 3.0, 10, 18);
        })));
        st.add(step(t + 120, (mc, s) -> shot(mc, "oc_uniform_grenades")));
        st.add(step(t + 140, (mc, s) -> {}));                                // the last shot written before the game closes
        return st;
    }

    private static List<Step> gunSteps() {
        List<Step> st = new ArrayList<>();
        var I = dev.octocraft.registry.ModItems.class;
        Object[][] guns = {
                {dev.octocraft.registry.ModItems.MARKSMAN_RIFLE, "central_european"}, {dev.octocraft.registry.ModItems.MARKSMAN_RIFLE, "eastern_european"},
                {dev.octocraft.registry.ModItems.MARKSMAN_RIFLE, "anglo_american"},
                {dev.octocraft.registry.ModItems.RIFLE, "central_european"}, {dev.octocraft.registry.ModItems.SUBMACHINE_GUN, "eastern_european"},
                {dev.octocraft.registry.ModItems.MACHINE_GUN, "anglo_american"}, {dev.octocraft.registry.ModItems.MACHINE_GUN, "central_european"},
                {dev.octocraft.registry.ModItems.RIFLE, "anglo_american"}, {dev.octocraft.registry.ModItems.FLAMETHROWER, "central_european"}};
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
            p.getInventory().add(new ItemStack(dev.octocraft.registry.ModItems.FUEL.get(), 2));
        })));
        // the hotbar full of guns, one of each culture, for the inventory icons
        st.add(step(20, (mc, s) -> s.execute(() -> {
            ServerPlayer p = player(s);
            String[] cs = {"central_european", "eastern_european", "anglo_american", "french", "east_asian", "mediterranean", "nordic", "low_countries", "south_american"};
            for (int i = 0; i < 9; i++)
                p.getInventory().setItem(i, gunStack((i % 3 == 0 ? dev.octocraft.registry.ModItems.RIFLE : i % 3 == 1 ? dev.octocraft.registry.ModItems.SUBMACHINE_GUN
                        : dev.octocraft.registry.ModItems.MACHINE_GUN).get(), cs[i]));
            for (int i = 0; i < 27; i++)
                p.getInventory().setItem(9 + i, gunStack((i / 9 == 0 ? dev.octocraft.registry.ModItems.RIFLE : i / 9 == 1 ? dev.octocraft.registry.ModItems.SUBMACHINE_GUN
                        : dev.octocraft.registry.ModItems.MACHINE_GUN).get(), dev.octocraft.world.Culture.values()[i % 9 + (i % 9 >= 2 ? 1 : 0)].id()));
        })));
        st.add(step(40, (mc, s) -> mc.setScreen(new net.minecraft.client.gui.screens.inventory.InventoryScreen(mc.player))));
        st.add(step(55, (mc, s) -> shot(mc, "oc_guns_inventory")));
        st.add(step(60, (mc, s) -> {
            mc.setScreen(null);
            s.execute(() -> {
                ServerPlayer p = player(s);
                for (int i = 9; i < 36; i++) p.getInventory().setItem(i, ItemStack.EMPTY);
                p.getInventory().add(new ItemStack(dev.octocraft.registry.ModItems.SMALL_ARMS_AMMO.get(), 16));
                p.getInventory().add(new ItemStack(dev.octocraft.registry.ModItems.FUEL.get(), 2));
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
        int i = 0;
        for (String u : line) {
            if (u.startsWith("+")) { slots.set(16 + (i - 16 < 0 ? 0 : i - 16), u.substring(1)); continue; }
            slots.set(i++, u);
        }
        var stats = dev.octocraft.war.DivisionStats.of(slots.subList(0, 16), slots.subList(16, 20));
        var d = new dev.octocraft.war.Division(java.util.UUID.randomUUID(), nation, java.util.UUID.randomUUID(), "test", name, slots, stats.men, 0);
        d.x = x; d.z = z; d.placed = true;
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

    /**
     * a front line held by three divisions, an objective line taken by two, a division added to the front later
     * (the line shared out afresh), a fleet patrolling a sea area; the map with the lines and the front as it stands
     */
    private static List<Step> frontSteps() {
        List<Step> st = new ArrayList<>();
        String[] inf = {"light_infantry", "light_infantry", "light_infantry", "light_infantry", "light_infantry", "light_infantry", "mg_team", "+hq"};
        String[] pz = {"medium_tank", "medium_tank", "medium_tank", "mechanised_infantry", "mechanised_infantry", "mechanised_infantry", "+hq"};
        double X = 36000, Z = 36000;
        java.util.UUID[] seaArea = new java.util.UUID[1];
        st.add(step(0, (mc, s) -> s.execute(() -> {
            command(s, "gamemode creative");
            command(s, "time set noon");
            ServerPlayer p = player(s);
            var w = dev.octocraft.world.OctoWorldData.get(s).state;
            if (w.nationOf(p.getUUID()) == null) dev.octocraft.world.TerritoryService.createNation(p, "Blueland", 0x3B6FD9, "anglo_american");
            var blue = w.nationOf(p.getUUID());
            var red = new dev.octocraft.world.Nation(java.util.UUID.randomUUID(), "Redland", 0xC03030, java.util.UUID.randomUUID());
            w.nations.put(red.id, red);
            w.setRelation(blue.id, red.id, dev.octocraft.world.Relation.WAR);
            p.teleportTo(s.overworld(), X, -50, Z, 0, 60);
            fieldDiv(s, blue.id, "Front A", X - 300, Z - 120, inf);
            fieldDiv(s, blue.id, "Front B", X - 320, Z, inf);
            fieldDiv(s, blue.id, "Front C", X - 300, Z + 120, inf);
            fieldDiv(s, blue.id, "Obj Pz 1", X - 420, Z + 300, pz);
            fieldDiv(s, blue.id, "Obj Pz 2", X - 420, Z + 380, pz);
            fieldDiv(s, blue.id, "Late D", X - 500, Z - 300, inf);
            fieldDiv(s, red.id, "Red 1", X + 150, Z - 60, inf);
            fieldDiv(s, red.id, "Red 2", X + 150, Z + 80, inf);
            fieldDiv(s, red.id, "Red Weak", X - 120, Z + 340, inf).men = 120;
            var f = navyFleet(s, blue.id, "Home Fleet", X - 900, Z, dev.octocraft.war.navy.ShipClass.DESTROYER, dev.octocraft.war.navy.ShipClass.CRUISER);
            dev.octocraft.war.navy.Fleets.TEST_COAST = X - 600;
            // the lines: a front across the middle (drawn north to south, the enemy to the east), an objective beyond Red Weak
            int op = dev.octocraft.war.Fronts.OP;
            dev.octocraft.war.Fronts.command(p, dev.octocraft.war.Fronts.Op.CREATE.ordinal(), List.of(), List.of(X - 150, Z - 250, X - 150, Z + 250), "FRONT|Main Line");
            dev.octocraft.war.Fronts.command(p, dev.octocraft.war.Fronts.Op.CREATE.ordinal(), List.of(), List.of(X - 200, Z + 300, X - 40, Z + 420), "OBJECTIVE|Ridge");
            dev.octocraft.war.Fronts.command(p, dev.octocraft.war.Fronts.Op.CREATE.ordinal(), List.of(),
                    List.of(X - 1200, Z - 300, X - 800, Z - 300, X - 800, Z + 300, X - 1200, Z + 300), "SEA|Channel");
            java.util.UUID front = null, obj = null;
            for (var r : w.regions) {
                if (r.name.equals("Main Line")) front = r.id;
                if (r.name.equals("Ridge")) obj = r.id;
                if (r.name.equals("Channel")) seaArea[0] = r.id;
            }
            java.util.function.Function<String, String> id = n -> FIELD.get(n).toString();
            dev.octocraft.war.Fronts.command(p, dev.octocraft.war.Fronts.Op.ASSIGN.ordinal(), List.of(front.toString(), id.apply("Front A"), id.apply("Front B"), id.apply("Front C")), List.of(), "");
            dev.octocraft.war.Fronts.command(p, dev.octocraft.war.Fronts.Op.ASSIGN.ordinal(), List.of(obj.toString(), id.apply("Obj Pz 1"), id.apply("Obj Pz 2")), List.of(), "");
            dev.octocraft.war.Fronts.command(p, dev.octocraft.war.Fronts.Op.ASSIGN.ordinal(), List.of(seaArea[0].toString(), f.id.toString()), List.of(), "PATROL");
            log("fronts: " + w.regions.size() + " regions, op base " + op);
            for (var d : w.divisions) if (d.front != null) log("fronts: " + d.name + " -> " + d.order.type + " " + java.util.Arrays.toString(d.order.last()));
            log("fronts: fleet " + f.mission + " points " + f.points.size() + " region " + (f.region != null));
            dev.octocraft.network.OctoNetwork.syncAll(s);
        })));
        // a fourth division joins the front: the line is shared out in four
        st.add(step(400, (mc, s) -> s.execute(() -> {
            var w = dev.octocraft.world.OctoWorldData.get(s).state;
            String front = w.regions.stream().filter(r -> r.name.equals("Main Line")).findFirst().map(r -> r.id.toString()).orElse("");
            dev.octocraft.war.Fronts.command(player(s), dev.octocraft.war.Fronts.Op.ASSIGN.ordinal(), List.of(front, FIELD.get("Late D").toString()), List.of(), "");
            for (var d : w.divisions) if (d.front != null) log("fronts: re-planned " + d.name + " -> " + d.order.type + " " + java.util.Arrays.toString(d.order.last()));
        })));
        for (int t = 100; t <= 2400; t += 300) {
            final int tt = t;
            st.add(step(t, (mc, s) -> s.execute(() -> {
                fieldLog(s, (tt / 20) + " s");
                for (var f : dev.octocraft.world.OctoWorldData.get(s).state.fleets)
                    log(String.format("fronts: fleet %s at %.0f %.0f %s leg %d", f.name, f.x, f.z, f.mission, f.leg));
            })));
        }
        st.add(step(500, (mc, s) -> {
            StrategicCamera.activate();
            mc.setScreen(new StrategicMapScreen());
            StrategicCamera.lookAt(X - 300, Z + 50);
        }));
        st.add(step(515, (mc, s) -> { for (int i = 0; i < 14; i++) StrategicCamera.zoom(-1); }));
        st.add(step(540, (mc, s) -> {
            log("fronts: client regions " + dev.octocraft.client.army.ClientArmy.regions.size());
            shot(mc, "oc_fronts_map");
        }));
        st.add(step(2300, (mc, s) -> shot(mc, "oc_fronts_later")));
        st.add(step(2350, (mc, s) -> { mc.setScreen(null); StrategicCamera.deactivate(); dev.octocraft.war.navy.Fleets.TEST_COAST = Double.NaN; }));
        return st;
    }

    private static List<Step> fieldSteps() {
        List<Step> st = new ArrayList<>();
        String[] inf = {"light_infantry", "light_infantry", "light_infantry", "light_infantry", "light_infantry", "light_infantry",
                "mg_team", "mg_team", "at_gun", "mortar_team", "+hq"};
        String[] pz = {"medium_tank", "medium_tank", "medium_tank", "mechanised_infantry", "mechanised_infantry", "mechanised_infantry", "scout_car", "+hq", "+radio_company"};
        String[] arty = {"artillery", "artillery", "artillery", "mortar_team", "mortar_team", "light_infantry", "+observers"};
        double X = 30000, Z = 30000;
        st.add(step(0, (mc, s) -> s.execute(() -> {
            command(s, "gamemode creative");
            command(s, "time set noon");
            ServerPlayer p = player(s);
            var w = dev.octocraft.world.OctoWorldData.get(s).state;
            if (w.nationOf(p.getUUID()) == null) dev.octocraft.world.TerritoryService.createNation(p, "Blueland", 0x3B6FD9, "anglo_american");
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
        return st;
    }

    // ---------------------------------------------------------------- navy: the six warships afloat, a sea battle, a landing

    private static final String[] NAVY_MODELS = {"ship_submarine", "ship_destroyer", "ship_cruiser", "ship_battleship", "ship_carrier", "ship_landing"};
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
            if (w.nationOf(p.getUUID()) == null) dev.octocraft.world.TerritoryService.createNation(p, "Blueland", 0x3B6FD9, "anglo_american");
            var blue = w.nationOf(p.getUUID());
            var red = new dev.octocraft.world.Nation(java.util.UUID.randomUUID(), "Navy Red", 0xC03030, java.util.UUID.randomUUID());
            w.nations.put(red.id, red);
            w.setRelation(blue.id, red.id, dev.octocraft.world.Relation.WAR);
            p.teleportTo(s.overworld(), X, -50, Z, 0, 60);
            var S = dev.octocraft.war.navy.ShipClass.class;
            var BB = dev.octocraft.war.navy.ShipClass.BATTLESHIP; var CV = dev.octocraft.war.navy.ShipClass.CARRIER;
            var CA = dev.octocraft.war.navy.ShipClass.CRUISER; var DD = dev.octocraft.war.navy.ShipClass.DESTROYER;
            var SS = dev.octocraft.war.navy.ShipClass.SUBMARINE; var LS = dev.octocraft.war.navy.ShipClass.LANDING;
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
            String[] inf = {"light_infantry", "light_infantry", "light_infantry", "light_infantry", "light_infantry", "light_infantry", "mg_team", "+hq"};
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

    private static void airLog(MinecraftServer s, String when) {
        var w = dev.octocraft.world.OctoWorldData.get(s).state;
        StringBuilder b = new StringBuilder("air: " + when + ":");
        for (var wg : w.wings)
            b.append(String.format(" [%s %d %s %s/%s at %.0f,%.0f dmg %.2f]", wg.name, wg.planes, wg.cls, wg.mission, wg.status, wg.x, wg.z, wg.damage));
        for (var d : w.divisions)
            if (d.name.startsWith("Front")) b.append(String.format(" {%s org %.1f eq %.2f %s}", d.name, d.org, d.equipment, d.status));
        TownRecord red = townNamed(s, "Rotstadt"), blue = townNamed(s, "Fliegerhorst");
        if (red != null) {
            TownState ts = TownData.get(s).state(red.id());
            int total = ts.stockpile.values().stream().mapToInt(Integer::intValue).sum();
            List<String> eff = new ArrayList<>();
            for (var pb : ts.buildings) for (var l : pb.lines) eff.add(pb.type.getPath() + String.format(" %.2f", l.efficiency));
            b.append(" | Rotstadt stock ").append(total).append(" lines ").append(eff);
        }
        if (blue != null) b.append(" | Fliegerhorst ").append(stock(s, "Fliegerhorst", "fuel", "aerial_bombs"));
        var blueN = w.nationOf(player(s).getUUID());
        b.append(" | planes shown ").append(dev.octocraft.war.air.WingVisuals.shown());
        for (var f : w.fleets) if (f.name.equals("Red Squadron")) b.append(" | red fleet spotted by air: ").append(dev.octocraft.war.air.AirWar.spotted(blueN.id, f))
                .append(" ships ").append(f.ships.size()).append(String.format(" str %.0f%%", f.strengthShare() * 100));
        log(b.toString());
    }

    /**
     * the air war run by zones: the same two towns, battle and enemy squadron as "air", then an air zone drawn over
     * them all and the wings put into it with their missions; each picks its own target inside and follows it
     */
    private static List<Step> airZoneSteps() {
        List<Step> st = new ArrayList<>();
        for (Step x : airSteps()) if (x.at() <= 160) st.add(x);
        double MX = 60350, MZ = 60000;
        st.add(step(240, (mc, s) -> s.execute(() -> {
            ServerPlayer p = player(s);
            var w = dev.octocraft.world.OctoWorldData.get(s).state;
            var blue = w.nationOf(p.getUUID());
            dev.octocraft.war.Fronts.command(p, dev.octocraft.war.Fronts.Op.CREATE.ordinal(), List.of(),
                    List.of(MX - 420, MZ - 520, MX + 420, MZ - 520, MX + 420, MZ + 180, MX - 420, MZ + 180), "AIR|Sector North");
            var zone = w.regions.stream().filter(r -> r.name.equals("Sector North")).findFirst().orElse(null);
            if (zone == null) { log("airzones: NO ZONE"); return; }
            java.util.function.BiFunction<String, String, String> put = (cls, mission) -> {
                List<String> ids = new ArrayList<>(List.of(zone.id.toString()));
                for (var wg : w.wings) if (wg.nation.equals(blue.id) && wg.cls.name().equals(cls)) ids.add(wg.id.toString());
                dev.octocraft.war.Fronts.command(p, dev.octocraft.war.Fronts.Op.ASSIGN.ordinal(), ids, List.of(), mission);
                return cls + " x" + (ids.size() - 1);
            };
            log("airzones: zone made; assigned " + put.apply("FIGHTER", "AIR_SUPERIORITY") + ", " + put.apply("CAS", "CLOSE_AIR_SUPPORT")
                    + ", " + put.apply("BOMBER", "STRATEGIC_BOMBING"));
            for (var wg : w.wings) if (wg.nation.equals(blue.id))
                wg.priority = wg.cls.name().equals("BOMBER") ? 1 : wg.cls.name().equals("CAS") ? 3 : 2;
        })));
        for (int t = 300; t <= 2400; t += 300) {
            final int tt = t;
            st.add(step(t, (mc, s) -> s.execute(() -> {
                var w = dev.octocraft.world.OctoWorldData.get(s).state;
                var me = w.nationOf(player(s).getUUID());
                for (var wg : w.wings) {
                    if (!wg.nation.equals(me.id)) continue;
                    String what = "";
                    if (wg.cls.name().equals("BOMBER")) what = " (Rotstadt is at 60700,60000)";
                    if (wg.cls.name().equals("CAS")) what = " (the battle is about " + (int) MX + "," + (int) MZ + ")";
                    log(String.format("airzones: %ds %s %s %s zone %s prio %d target %.0f,%.0f r %.0f status %s%s", tt / 20, wg.name, wg.cls, wg.mission,
                            wg.region != null, wg.priority, wg.ax, wg.az, wg.radius, wg.status, what));
                }
            })));
        }
        return st;
    }

    private static List<Step> airSteps() {
        List<Step> st = new ArrayList<>();
        BlockPos blueAt = new BlockPos(60000, 0, 60000), redAt = new BlockPos(60700, 0, 60000);
        double MX = 60350, MZ = 60000;
        st.add(step(0, (mc, s) -> s.execute(() -> {
            ServerPlayer p = player(s);
            var w = dev.octocraft.world.OctoWorldData.get(s).state;
            // found both towns as a player without a nation (a nation's second town would come by settler convoy),
            // then hand them to the two nations
            foundTestTown(s, blueAt, "central_european", "Fliegerhorst");
            TownRecord town = townNamed(s, "Fliegerhorst");
            OctoWorld.get(s).setTier(s, town, dev.octocraft.world.SettlementTier.CITY);
            town = townNamed(s, "Fliegerhorst");
            TownData.get(s).state(town.id()).tier = town.tier();
            log("air: blue airfield " + placeAnywhere(s, town, "airfield") + ", flak " + placeAnywhere(s, town, "flak_battery"));
            command(s, "octocraft town finish");
            command(s, "octocraft town population 300");                 // enough people to send settlers to the second town
            TownState ts = TownData.get(s).state(town.id());
            for (String[] e : new String[][] {{"fighter", "20"}, {"bomber", "12"}, {"attack_aircraft", "12"}, {"recon_aircraft", "4"},
                    {"fuel", "3000"}, {"aerial_bombs", "800"}})
                ts.stockpile.merge("octocraft:" + e[0], Integer.parseInt(e[1]), Integer::sum);
            TownService.recompute(ts);
        })));
        st.add(step(80, (mc, s) -> s.execute(() -> {
            foundTestTown(s, redAt, "central_european", "Rotstadt");
            TownRecord town = townNamed(s, "Rotstadt");
            OctoWorld.get(s).setTier(s, town, dev.octocraft.world.SettlementTier.CITY);
            town = townNamed(s, "Rotstadt");
            TownData.get(s).state(town.id()).tier = town.tier();
            log("air: red airfield " + placeAnywhere(s, town, "airfield") + ", flak " + placeAnywhere(s, town, "flak_battery")
                    + ", munitions " + placeAnywhere(s, town, "munitions_plant") + ", small arms " + placeAnywhere(s, town, "small_arms_works"));
            command(s, "octocraft town finish");
            TownState ts = TownData.get(s).state(town.id());
            for (String[] e : new String[][] {{"fighter", "10"}, {"fuel", "1500"}})
                ts.stockpile.merge("octocraft:" + e[0], Integer.parseInt(e[1]), Integer::sum);
            TownService.recompute(ts);
        })));
        st.add(step(160, (mc, s) -> s.execute(() -> {
            ServerPlayer p = player(s);
            var w = dev.octocraft.world.OctoWorldData.get(s).state;
            if (airHad != null && w.nations.get(airHad) != null) w.nations.get(airHad).members.add(p.getUUID());
            if (w.nationOf(p.getUUID()) == null) dev.octocraft.world.TerritoryService.createNation(p, "Air Blue", 0x3B6FD9, "central_european");
            var blue = w.nationOf(p.getUUID());
            OctoWorld.get(s).setNation(s, townNamed(s, "Fliegerhorst"), blue.id);
            var red = new dev.octocraft.world.Nation(java.util.UUID.randomUUID(), "Air Red", 0xC03030, java.util.UUID.randomUUID());
            w.nations.put(red.id, red);
            redNation = red.id;
            TownRecord rt = townNamed(s, "Rotstadt");
            OctoWorld.get(s).setNation(s, rt, red.id);
            w.setRelation(blue.id, red.id, dev.octocraft.world.Relation.WAR);
            // the front between them, and an enemy squadron off the coast
            String[] inf = {"light_infantry", "light_infantry", "light_infantry", "light_infantry", "light_infantry", "light_infantry", "mg_team", "+hq"};
            fieldDiv(s, red.id, "Front Red", MX + 30, MZ, inf);
            var fb = fieldDiv(s, blue.id, "Front Blue", MX - 10, MZ, inf);
            dev.octocraft.war.Command.handle(p, dev.octocraft.war.Command.Op.ORDER, List.of(fb.id.toString()), List.of(MX + 30, MZ), "ATTACK", false);
            navyFleet(s, red.id, "Red Squadron", MX, MZ - 400, dev.octocraft.war.navy.ShipClass.CRUISER, dev.octocraft.war.navy.ShipClass.DESTROYER);
            log("air: blue " + dev.octocraft.war.air.AirWar.create(s, w, blue, ""));
            log("air: red " + dev.octocraft.war.air.AirWar.create(s, w, red, ""));
            java.util.function.BiFunction<String, Object[], String> fly = (cls, a) -> {
                List<dev.octocraft.war.air.Wing> sel = w.wings.stream().filter(x -> x.nation.equals(cls.startsWith("red") ? red.id : blue.id)
                        && x.cls.name().equals(cls.replace("red_", ""))).toList();
                return dev.octocraft.war.air.AirWar.mission(s, sel, java.util.Arrays.stream(a, 1, a.length).map(o -> (Double) o).toList(), (String) a[0]);
            };
            log("air: orders: fighters " + fly.apply("FIGHTER", new Object[] {"AIR_SUPERIORITY", MX, MZ, 300.0})
                    + "; cas " + fly.apply("CAS", new Object[] {"CLOSE_AIR_SUPPORT", MX, MZ, 200.0})
                    + "; bombers " + fly.apply("BOMBER", new Object[] {"STRATEGIC_BOMBING", (double) redAt.getX(), (double) redAt.getZ(), 200.0})
                    + "; recon " + fly.apply("RECON", new Object[] {"RECON", MX, MZ - 350, 250.0})
                    + "; red fighters " + fly.apply("red_FIGHTER", new Object[] {"INTERCEPT", (double) redAt.getX() - 150, (double) redAt.getZ(), 400.0})
                    + "; recon too far " + fly.apply("RECON", new Object[] {"RECON", MX + 9000, MZ, 250.0}));
            fly.apply("RECON", new Object[] {"RECON", MX, MZ - 350, 250.0});
            p.teleportTo(s.overworld(), MX, -50, MZ, 0, 60);
            airLog(s, "start");
            dev.octocraft.network.OctoNetwork.syncAll(s);
        })));
        for (int t = 260; t <= 3600; t += 200) {
            final int tt = t - 160;
            st.add(step(t, (mc, s) -> s.execute(() -> airLog(s, (tt / 20) + " s"))));
        }
        st.add(step(700, (mc, s) -> {
            mc.player.setYRot(0);
            StrategicCamera.activate();
            mc.setScreen(new StrategicMapScreen());
            dev.octocraft.client.army.ArmyMapUi.layer = dev.octocraft.client.army.ArmyMapUi.Layer.AIR;
            StrategicCamera.lookAt(MX, MZ);
        }));
        st.add(step(715, (mc, s) -> {
            for (int i = 0; i < 14; i++) StrategicCamera.zoom(-1);
            for (var t : dev.octocraft.client.army.ClientArmy.air) {
                var c = (net.minecraft.nbt.CompoundTag) t;
                if (c.getBoolean("own") && c.getString("name").contains("Fighter")) dev.octocraft.client.army.AirMapUi.SELECTED.add(c.getString("id"));
            }
            log("air: client sees " + dev.octocraft.client.army.ClientArmy.air.size() + " wings");
        }));
        st.add(step(740, (mc, s) -> shot(mc, "oc_air_map")));
        st.add(step(1400, (mc, s) -> shot(mc, "oc_air_map_later")));
        st.add(step(1410, (mc, s) -> {
            mc.setScreen(null);
            StrategicCamera.deactivate();
            dev.octocraft.client.army.ArmyMapUi.layer = dev.octocraft.client.army.ArmyMapUi.Layer.ARMY;
        }));
        st.add(step(1450, (mc, s) -> s.execute(() -> {          // on the ground under the front: the wings overhead
            command(s, "gamemode creative");                    // spectators don't count as "near"
            player(s).teleportTo(s.overworld(), MX - 90, -59, MZ + 50, -90, -55);
        })));
        st.add(step(1600, (mc, s) -> shot(mc, "oc_air_overhead")));
        st.add(step(1610, (mc, s) -> s.execute(() -> {
            airLog(s, "overhead");
            var p = player(s);
            StringBuilder b = new StringBuilder("air: aircraft in the sky near the player:");
            for (var e : s.overworld().getAllEntities())
                if (e instanceof dev.octocraft.vehicle.VehicleEntity v && v.puppet && v.distanceTo(p) < 600)
                    b.append(String.format(" [%s %.0f,%.0f,%.0f dist %.0f]", v.model(), v.getX(), v.getY(), v.getZ(), v.distanceTo(p)));
            log(b.toString());
        })));
        st.add(step(1700, (mc, s) -> shot(mc, "oc_air_overhead2")));
        st.add(step(3620, (mc, s) -> s.execute(() -> {
            var w = dev.octocraft.world.OctoWorldData.get(s).state;
            var blue = w.nationOf(player(s).getUUID());
            for (var wg : w.wings) if (wg.nation.equals(blue.id)) wg.mission = dev.octocraft.war.air.Wing.Mission.STANDBY;
            // a carrier: the fighters transfer aboard, then fly a patrol from her
            var cv = navyFleet(s, blue.id, "Blue Carriers", MX - 300, MZ - 500, dev.octocraft.war.navy.ShipClass.CARRIER);
            cv.stores.put(dev.octocraft.vehicle.Supply.FUEL, 300);
            cv.stores.put("octocraft:aerial_bombs", 120);
            for (var wg : w.wings)
                if (wg.nation.equals(blue.id) && wg.cls == dev.octocraft.war.air.AirClass.FIGHTER) {
                    wg.transferTo = cv.id;
                    wg.mission = dev.octocraft.war.air.Wing.Mission.TRANSFER;
                    wg.status = dev.octocraft.war.air.Wing.Status.GROUNDED;      // test shortcut: skip its landing and rearming
                    airCarrierWing = wg.id;
                }
        })));
        st.add(step(4300, (mc, s) -> s.execute(() -> {
            var w = dev.octocraft.world.OctoWorldData.get(s).state;
            for (var wg : w.wings)
                if (wg.id.equals(airCarrierWing)) {
                    var cv = dev.octocraft.war.air.AirWar.carrier(s, wg.base);
                    log("air: carrier wing based on " + (cv == null ? "a town" : cv.name) + " status " + wg.status + " stores " + (cv == null ? "-" : cv.stores));
                    wg.ax = cv == null ? wg.ax : cv.x + 300;
                    wg.az = cv == null ? wg.az : cv.z;
                    wg.mission = dev.octocraft.war.air.Wing.Mission.AIR_SUPERIORITY;
                }
        })));
        st.add(step(5000, (mc, s) -> s.execute(() -> {
            var w = dev.octocraft.world.OctoWorldData.get(s).state;
            for (var wg : w.wings)
                if (wg.id.equals(airCarrierWing)) {
                    var cv = dev.octocraft.war.air.AirWar.carrier(s, wg.base);
                    log("air: carrier wing sortie: status " + wg.status + " at " + Math.round(wg.x) + "," + Math.round(wg.z) + " stores " + (cv == null ? "-" : cv.stores));
                    wg.mission = dev.octocraft.war.air.Wing.Mission.STANDBY;
                }
        })));
        st.add(step(5100, (mc, s) -> s.execute(() -> {
            var w = dev.octocraft.world.OctoWorldData.get(s).state;
            var blue = w.nationOf(player(s).getUUID());
            airLog(s, "recalled");
            log("air: stand down -> " + dev.octocraft.war.air.AirWar.disband(s, w, w.wings.stream().filter(x -> x.nation.equals(blue.id)).toList())
                    + " | " + stock(s, "Fliegerhorst", "fighter", "bomber", "attack_aircraft", "recon_aircraft"));
        })));
        // airborne: transports at Fliegerhorst carry a paratrooper division over the red line (red interceptors patrol there)
        st.add(step(5200, (mc, s) -> s.execute(() -> {
            var w = dev.octocraft.world.OctoWorldData.get(s).state;
            var blue = w.nationOf(player(s).getUUID());
            TownState ts = TownData.get(s).state(townNamed(s, "Fliegerhorst").id());
            ts.stockpile.merge("octocraft:transport_aircraft", 8, Integer::sum);
            TownService.recompute(ts);
            log("air: transports " + dev.octocraft.war.air.AirWar.create(s, w, blue, ""));
            String[] para = {"paratroopers", "paratroopers", "paratroopers", "paratroopers", "paratroopers", "paratroopers", "+hq"};
            var pd = fieldDiv(s, blue.id, "Para Blue", blueAt.getX() + 20, blueAt.getZ() + 20, para);
            var ld = fieldDiv(s, blue.id, "Legs Blue", blueAt.getX() + 30, blueAt.getZ() + 20, "light_infantry", "light_infantry");
            log("air: para airborne=" + dev.octocraft.war.air.AirWar.airborne(pd) + " men " + pd.men + "; legs airborne=" + dev.octocraft.war.air.AirWar.airborne(ld));
            log("air: airdrop order -> " + dev.octocraft.war.air.AirWar.airdrop(s, w, blue, List.of(pd.id.toString(), ld.id.toString()),
                    List.of(MX + 200, MZ)));
            log("air: para embarked '" + pd.embarked + "'");
        })));
        for (int t = 5300; t <= 6500; t += 100) {
            final int tt = t;
            st.add(step(t, (mc, s) -> s.execute(() -> {
                var w = dev.octocraft.world.OctoWorldData.get(s).state;
                var pd = div(s, "Para Blue");
                StringBuilder b = new StringBuilder("air: drop " + (tt - 5200) / 20 + " s:");
                for (var wg : w.wings) if (wg.cls == dev.octocraft.war.air.AirClass.TRANSPORT)
                    b.append(" [").append(wg.name).append(" ").append(wg.planes).append("/").append(wg.loaded).append(" ").append(wg.mission).append("/")
                            .append(wg.status).append(" at ").append(Math.round(wg.x)).append(",").append(Math.round(wg.z)).append(" cargo ").append(wg.cargo.size()).append("]");
                b.append(pd == null ? " Para Blue gone" : " Para Blue men " + pd.men + " org " + Math.round(pd.org) + " at " + Math.round(pd.x) + "," + Math.round(pd.z)
                        + (pd.embarked.isEmpty() ? " on the ground" : " aboard"));
                log(b.toString());
            })));
        }
        return st;
    }

    // ---------------------------------------------------------------- ground vehicles over the land

    private static int terrainV = -1;
    private static double terrainLastZ;

    /** a course along +z: road, sand, mud, a fence line, a hedge, a staircase up, a 3-high wall; a jeep then a tank */
    private static List<Step> terrainSteps() {
        List<Step> st = new ArrayList<>();
        int X = 90000, Z0 = 90000;
        st.add(step(0, (mc, s) -> s.execute(() -> {
            command(s, "gamemode creative");
            player(s).teleportTo(s.overworld(), X + 0.5, -60, Z0 - 6, 0, 10);
            command(s, "forceload add " + (X - 16) + " " + (Z0 - 16) + " " + (X + 16) + " " + (Z0 + 160));   // the whole course stays loaded
        })));
        st.add(step(30, (mc, s) -> s.execute(() -> {
            command(s, "fill " + (X - 4) + " -61 " + (Z0 - 8) + " " + (X + 4) + " -61 " + (Z0 + 24) + " stone");
            command(s, "fill " + (X - 4) + " -61 " + (Z0 + 25) + " " + (X + 4) + " -61 " + (Z0 + 49) + " sand");
            command(s, "fill " + (X - 4) + " -61 " + (Z0 + 50) + " " + (X + 4) + " -61 " + (Z0 + 74) + " mud");
            command(s, "fill " + (X - 4) + " -60 " + (Z0 + 80) + " " + (X + 4) + " -60 " + (Z0 + 80) + " oak_fence");
            command(s, "fill " + (X - 4) + " -60 " + (Z0 + 86) + " " + (X + 4) + " -59 " + (Z0 + 86) + " oak_leaves[persistent=true]");
            for (int k = 0; k < 4; k++)                          // four one-block steps, four blocks apart
                command(s, "fill " + (X - 4) + " -60 " + (Z0 + 95 + k * 4) + " " + (X + 4) + " " + (-60 + k) + " " + (Z0 + 140) + " grass_block");
            command(s, "fill " + (X - 4) + " " + (-56) + " " + (Z0 + 125) + " " + (X + 4) + " -54 " + (Z0 + 125) + " stone_bricks");
            log("terrain: course built");
        })));
        String[] kinds = {"jeep_anglo_american", "tank_anglo_american"};
        for (int k = 0; k < 2; k++) {
            final String kind = kinds[k];
            int t0 = 60 + k * 900;
            st.add(step(t0 - 15, (mc, s) -> s.execute(() -> {          // off the last vehicle and back to the start first
                ServerPlayer p = player(s);
                if (p.getVehicle() != null) p.stopRiding();
                command(s, "gamemode creative");
                p.teleportTo(s.overworld(), X + 0.5, -60, Z0 - 6, 0, 10);
            })));
            st.add(step(t0, (mc, s) -> s.execute(() -> {
                ServerPlayer p = player(s);
                if (p.getVehicle() != null) p.stopRiding();
                if (s.overworld().getEntity(terrainV) instanceof dev.octocraft.vehicle.VehicleEntity old) old.discard();
                if (kind.startsWith("tank")) {                      // the jeep went through the fences and hedge: put them back
                    command(s, "fill " + (X - 4) + " -60 " + (Z0 + 80) + " " + (X + 4) + " -60 " + (Z0 + 80) + " oak_fence");
                    command(s, "fill " + (X - 4) + " -60 " + (Z0 + 86) + " " + (X + 4) + " -59 " + (Z0 + 86) + " oak_leaves[persistent=true]");
                }
                p.teleportTo(s.overworld(), X + 0.5, -60, Z0 - 4, 0, 10);
                dev.octocraft.vehicle.Convoys.testUnit(p, kind);
                var v = newest(p.serverLevel(), kind);
                terrainV = v == null ? -1 : v.getId();
                if (v != null) {
                    v.moveTo(X + 0.5, -60, Z0 - 4, 0, 0);
                    p.startRiding(v, true);
                }
                terrainLastZ = Z0 - 4;
                log("terrain: " + kind + " placed " + (v != null));
            })));
            st.add(step(t0 + 20, (mc, s) -> {
                if (mc.player.getVehicle() instanceof dev.octocraft.vehicle.VehicleEntity cv) { cv.setYRot(0); cv.setPos(X + 0.5, -60, Z0 - 4); }
                mc.player.setYRot(0);
                command(s, "gamemode survival");
                mc.options.keyUp.setDown(true);
            }));
            for (int t = t0 + 40; t < t0 + 840; t += 20) {
                final int tt = t;
                st.add(step(t, (mc, s) -> s.execute(() -> {
                    if (!(s.overworld().getEntity(terrainV) instanceof dev.octocraft.vehicle.VehicleEntity v)) return;
                    var under = s.overworld().getBlockState(BlockPos.containing(v.getX(), v.getY() - 0.2, v.getZ())).getBlock();
                    long fences = 0, leaves = 0;
                    for (int x = X - 4; x <= X + 4; x++) {
                        if (s.overworld().getBlockState(new BlockPos(x, -60, Z0 + 80)).is(net.minecraft.world.level.block.Blocks.OAK_FENCE)) fences++;
                        if (s.overworld().getBlockState(new BlockPos(x, -60, Z0 + 86)).is(net.minecraft.world.level.block.Blocks.OAK_LEAVES)) leaves++;
                    }
                    log(String.format("terrain: %s %d s: x %+.1f z %+.1f yaw %.0f y %.1f dz %.2f b/s on %s pitch %.1f roll %.1f damage %.0f | fences %d leaves %d",
                            kind, (tt - t0) / 20, v.getX() - X, v.getZ() - Z0, v.getYRot(), v.getY(), (v.getZ() - terrainLastZ), net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(under).getPath(),
                            v.getXRot(), v.getRoll(), dev.octocraft.vehicle.Convoys.damageOf(s.overworld(), v), fences, leaves));
                    terrainLastZ = v.getZ();
                })));
            }
            st.add(step(t0 + 845, (mc, s) -> { mc.options.keyUp.setDown(false); }));
            if (k == 1) st.add(step(t0 + 500, (mc, s) -> shot(mc, "oc_terrain_tank")));
            else st.add(step(t0 + 300, (mc, s) -> shot(mc, "oc_terrain_jeep")));
        }
        return st;
    }

    // ---------------------------------------------------------------- city defences

    private static final java.util.Map<String, Integer> DEF_IDS = new java.util.LinkedHashMap<>();
    private static int defPlane = -1, defTank = -1;

    private static void defLog(MinecraftServer s, String when) {
        TownRecord t = townNamed(s, "Festung");
        if (t == null) return;
        TownState ts = TownData.get(s).state(t.id());
        StringBuilder b = new StringBuilder("defences: " + when + ": men " + dev.octocraft.vehicle.Garrisons.men() + ", crews "
                + dev.octocraft.vehicle.Garrisons.crews() + ", lit " + dev.octocraft.vehicle.Garrisons.lit() + ", population " + ts.population + " |");
        for (var pb : ts.buildings) if (dev.octocraft.vehicle.Garrisons.def(pb.type) != null)
            b.append(" ").append(pb.type.getPath()).append(pb.complete ? "" : "(site)").append(" ").append(pb.staffed);
        var lvl = s.overworld();
        if (lvl.getEntity(defPlane) instanceof dev.octocraft.vehicle.VehicleEntity v)
            b.append(" | plane dmg ").append(String.format("%.0f", dev.octocraft.vehicle.Convoys.damageOf(s.overworld(), v))).append(v.wrecked() ? " WRECKED" : "");
        if (lvl.getEntity(defTank) instanceof dev.octocraft.vehicle.VehicleEntity v)
            b.append(" | tank dmg ").append(String.format("%.0f", dev.octocraft.vehicle.Convoys.damageOf(s.overworld(), v))).append(v.wrecked() ? " WRECKED" : "")
                    .append(" tracks ").append(v.broken(dev.octocraft.vehicle.Armour.Module.TRACKS) ? "OUT" : "ok");
        log(b.toString());
    }

    /** the sound vehicle of this model nearest the player (not an old wreck from another test) */
    private static dev.octocraft.vehicle.VehicleEntity freshNear(ServerPlayer p, String model) {
        return p.serverLevel().getEntitiesOfClass(dev.octocraft.vehicle.VehicleEntity.class, p.getBoundingBox().inflate(90),
                v -> v.model().equals(model) && !v.wrecked()).stream().min(Comparator.comparingDouble(v -> v.distanceToSqr(p))).orElse(null);
    }

    private static List<Step> defenceSteps() {
        List<Step> st = new ArrayList<>();
        BlockPos at = new BlockPos(99000, 0, 99000);
        String[] works = {"heavy_flak_position", "light_flak_position", "searchlight_post", "mg_bunker", "at_bunker", "rifle_trench",
                "mg_nest", "mortar_pit", "at_minefield", "ap_minefield", "dragons_teeth", "barbed_wire"};
        st.add(step(0, (mc, s) -> s.execute(() -> {
            command(s, "gamemode creative");
            command(s, "time set noon");
            foundTestTown(s, at, "central_european", "Festung");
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
            // the works' pieces come out of stock now: two flak guns, one spare, an AT gun and a mortar
            ts.stockpile.merge("octocraft:aa_gun", 3, Integer::sum);
            ts.stockpile.merge("octocraft:anti_tank_gun", 1, Integer::sum);
            ts.stockpile.merge("octocraft:mortar", 1, Integer::sum);
            TownService.recompute(ts);
        })));
        st.add(step(60, (mc, s) -> s.execute(() -> {
            ServerPlayer p = player(s);
            var w = dev.octocraft.world.OctoWorldData.get(s).state;
            if (w.nationOf(p.getUUID()) == null) dev.octocraft.world.TerritoryService.createNation(p, "Def Blue", 0x3B6FD9, "central_european");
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
            // an enemy tank parked on the anti-tank minefield, an enemy fighter circling the town
            for (var pb : ts.buildings) {
                if (!pb.type.getPath().equals("at_minefield")) continue;
                // an enemy tank put straight onto the anti-tank minefield
                var v = dev.octocraft.vehicle.Convoys.spawnUnit(s.overworld(), red.id, java.util.UUID.randomUUID(), "tank_anglo_american",
                        pb.origin.getX() + 7.5, pb.origin.getZ() + 3.5, 0, new java.util.LinkedHashMap<>(), -1);
                log("defences: enemy tank " + (v == null ? "NOT spawned" : "on the minefield at " + v.blockPosition()));
                if (v != null) {
                    defTank = v.getId();
                    v.moveTo(pb.origin.getX() + 7.5, pb.origin.getY() + 1, pb.origin.getZ() + 3.5, 0, 0);
                }
            }
            p.teleportTo(s.overworld(), town.centre().getX(), town.centre().getY() + 60, town.centre().getZ(), 0, 0);
            dev.octocraft.vehicle.Convoys.testUnit(p, "fighter_anglo_american");
            var plane = freshNear(p, "fighter_anglo_american");
            if (plane != null) {
                dev.octocraft.vehicle.Convoys.freight(s, plane.freight).nation = red.id;
                defPlane = plane.getId();
            }
            // enemy infantry on the far side
            fieldDiv(s, red.id, "Def Red Inf", town.centre().getX() + 90, town.centre().getZ(), "light_infantry", "light_infantry", "+hq");
            p.teleportTo(s.overworld(), town.centre().getX() - 30, town.centre().getY() + 25, town.centre().getZ() - 30, -45, 25);
            dev.octocraft.network.OctoNetwork.syncAll(s);
        })));
        // the fighter flies a circle 55 blocks up round the town, 2 blocks a tick
        for (int t = 70; t < 900; t++) {
            final int tt = t;
            st.add(step(t, (mc, s) -> s.execute(() -> {
                TownRecord town = townNamed(s, "Festung");
                if (town == null || !(s.overworld().getEntity(defPlane) instanceof dev.octocraft.vehicle.VehicleEntity v) || v.wrecked()) return;
                double a = tt * 2.0 / 90, x = town.centre().getX() + Math.cos(a) * 90, z = town.centre().getZ() + Math.sin(a) * 90;
                v.setDeltaMovement(0, 0, 0);
                v.moveTo(x, town.centre().getY() + 55, z, (float) Math.toDegrees(a), 0);   // the nose along the circle
                v.setOnGround(false);
            })));
        }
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
            int ap = 0, atm = 0;
            for (var pb : ts.buildings) {
                String k = pb.type.getPath();
                if (!k.endsWith("minefield")) continue;
                for (int x = 0; x < 15; x++) for (int z = 0; z < 15; z++)
                    for (int y = 0; y < 3; y++) {
                        var bs = s.overworld().getBlockState(pb.origin.offset(x, y, z));
                        if (bs.is(dev.octocraft.registry.ModBlocks.AP_MINE.get())) ap++;
                        if (bs.is(dev.octocraft.registry.ModBlocks.AT_MINE.get())) atm++;
                    }
            }
            log("defences: mines left ap " + ap + " at " + atm);
            // a close look at the works
            for (var pb : ts.buildings) if (pb.type.getPath().equals("at_bunker"))
                player(s).teleportTo(s.overworld(), pb.origin.getX() + 4.5, pb.origin.getY() + 6, pb.origin.getZ() - 8, 0, 25);
        })));
        st.add(step(950, (mc, s) -> shot(mc, "oc_def_bunker")));
        st.add(step(960, (mc, s) -> s.execute(() -> {               // pulling down the AT bunker returns its gun
            TownRecord town = townNamed(s, "Festung");
            TownState ts = TownData.get(s).state(town.id());
            log("defences: stock before demolish aa " + ts.stockpile.getOrDefault("octocraft:aa_gun", 0) + " at "
                    + ts.stockpile.getOrDefault("octocraft:anti_tank_gun", 0) + " mortar " + ts.stockpile.getOrDefault("octocraft:mortar", 0));
            for (var pb : new ArrayList<>(ts.buildings)) if (pb.type.getPath().equals("at_bunker")) {
                var r = dev.octocraft.town.TownService.removeBuilding(player(s), town.id(), pb.id);
                log("defences: demolish at_bunker -> " + (r == null ? "ok" : r.getString()));
            }
            log("defences: stock after demolish at " + ts.stockpile.getOrDefault("octocraft:anti_tank_gun", 0));
        })));
        return st;
    }

    // ---------------------------------------------------------------- flying by forces

    private static float flyYaw;

    private static void flyLog(Minecraft mc, String what) {
        if (!(mc.player.getVehicle() instanceof dev.octocraft.vehicle.VehicleEntity v)) { log("flight: " + what + ": not aboard"); return; }
        int ground = mc.level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, v.getBlockX(), v.getBlockZ());
        log(String.format("flight: %s: z %.0f, speed %.2f b/t, height %.1f, climb %.2f, yaw %.0f, pitch %.1f, roll %.0f, g %.1f, aoa %.1f, throttle %.2f, gear %.2f, onGround %s",
                what, v.getZ() - 103000, v.speed, v.getY() - ground, v.getY() - v.yo, v.getYRot(), -v.getXRot(), v.roll, v.gLoad, v.aoa, v.throttle, v.gearC, v.onGround()));
    }

    private static List<Step> flightSteps(String model) {
        List<Step> st = new ArrayList<>();
        int X = 103000, Z = 103000;
        st.add(step(0, (mc, s) -> s.execute(() -> {
            command(s, "gamemode creative");
            command(s, "time set noon");
            command(s, "forceload add " + (X - 64) + " " + (Z - 64) + " " + (X + 64) + " " + (Z + 1200));
            player(s).teleportTo(s.overworld(), X, -58, Z - 6, 0, 0);
        })));
        st.add(step(20, (mc, s) -> s.execute(() -> {                     // a clear runway and climb-out: no villages in the way
            for (int z = Z - 20; z < Z + 1200; z += 60) {
                command(s, "fill " + (X - 12) + " -60 " + z + " " + (X + 12) + " -41 " + (z + 59) + " air");
                command(s, "fill " + (X - 12) + " -61 " + z + " " + (X + 12) + " -61 " + (z + 59) + " grass_block");
            }
        })));
        st.add(step(40, (mc, s) -> s.execute(() -> {
            ServerPlayer p = player(s);
            dev.octocraft.vehicle.Convoys.testUnit(p, model);
            var v = freshNear(p, model);
            if (v == null) { log("flight: no aircraft"); return; }
            v.moveTo(X + 0.5, -60, Z + 0.5, 0, 0);                    // nose down the field (+z)
            p.startRiding(v, true);
        })));
        st.add(step(60, (mc, s) -> {
            flyYaw = 0;
            if (mc.player.getVehicle() != null) { mc.player.getVehicle().setYRot(0); mc.player.getVehicle().yRotO = 0; }
            mc.player.setYRot(0);
            mc.player.setXRot(0);
            mc.options.keyUp.setDown(true);
        }));
        st.add(step(115, (mc, s) -> mc.options.keyUp.setDown(false)));        // full throttle
        for (int t = 60; t < 1500; t += 20) {
            final int tt = t;
            st.add(step(t + 1, (mc, s) -> flyLog(mc, (tt - 60) / 20 + " s")));
            if (t < 400) st.add(step(t + 11, (mc, s) -> flyLog(mc, (tt - 50) / 20.0 + " s")));
        }
        // keep the pilot looking where the step wants
        float[][] plan = {{60, 0, 0}, {300, 0, -6}, {460, 0, -18}, {700, 90, -6}, {860, 90, 0}, {900, 180, 0}, {1000, 180, 35},
                {1100, 180, -10}, {1200, 180, 0}};
        for (int t = 60; t < 1500; t++) {
            float yaw = 0, pitch = 0;
            for (float[] q : plan) if (t >= q[0]) { yaw = q[1]; pitch = q[2]; }
            final float fy = yaw, fp = pitch;
            st.add(step(t, (mc, s) -> { mc.player.setYRot(fy); mc.player.setXRot(fp); }));
        }
        st.add(step(1220, (mc, s) -> mc.options.keyDown.setDown(true)));       // throttle back
        st.add(step(1260, (mc, s) -> mc.options.keyDown.setDown(false)));
        st.add(step(200, (mc, s) -> shot(mc, "oc_fly_takeoff")));
        st.add(step(720, (mc, s) -> mc.options.setCameraType(net.minecraft.client.CameraType.THIRD_PERSON_BACK)));
        st.add(step(745, (mc, s) -> shot(mc, "oc_fly_turn")));
        st.add(step(1030, (mc, s) -> shot(mc, "oc_fly_dive")));
        st.add(step(1300, (mc, s) -> mc.options.setCameraType(net.minecraft.client.CameraType.FIRST_PERSON)));
        return st;
    }

    /** a fighter's gun run over open grass: tracers flying out, dust spouts where the rounds strike */
    private static List<Step> strafeSteps() {
        List<Step> st = new ArrayList<>();
        int X = 109000, Z = 109000, O = 200;   // O: ticks for the client to load the terrain first
        st.add(step(0, (mc, s) -> s.execute(() -> {
            command(s, "gamemode creative");
            command(s, "time set noon");
            command(s, "forceload add " + (X - 48) + " " + (Z - 400) + " " + (X + 48) + " " + (Z + 200));
            player(s).teleportTo(s.overworld(), X, -20, Z - 220, 0, 0);
        })));
        st.add(step(O + 40, (mc, s) -> s.execute(() -> {
            ServerPlayer p = player(s);
            dev.octocraft.vehicle.Convoys.testUnit(p, "fighter_central_european");
            var v = freshNear(p, "fighter_central_european");
            if (v == null) { log("strafe: no aircraft"); return; }
            v.moveTo(X + 0.5, -61 + 80, Z - 300, 0, 0);
            p.startRiding(v, true);
        })));
        st.add(step(O + 45, (mc, s) -> {
            if (mc.player.getVehicle() instanceof dev.octocraft.vehicle.VehicleEntity v) {
                v.setYRot(0);
                v.setPos(X + 0.5, -61 + 80, Z - 300);
                v.launch(new net.minecraft.world.phys.Vec3(0, 0, 1.8));
                v.throttle = 0.6f;
            }
        }));
        for (int t = 46; t < 200; t++) {
            final int tt = t;
            st.add(step(O + t, (mc, s) -> {
                mc.player.setYRot(0);
                mc.player.setXRot(tt < 105 ? 24 : -35);                      // nose down onto the target, then pull up
                if (tt % 5 == 0) flyLog(mc, "strafe " + tt);
                if (tt > 64 && tt < 108) s.execute(() -> {
                    if (player(s).getVehicle() instanceof dev.octocraft.vehicle.VehicleEntity v) {
                        boolean fired = dev.octocraft.vehicle.Gunnery.fire(s.overworld(), v, player(s), null);
                        if (fired) log("strafe: burst at " + tt + ", height " + Math.round(v.getY() + 61));
                    }
                });
            }));
        }
        st.add(step(O + 88, (mc, s) -> shot(mc, "oc_strafe_cockpit")));
        st.add(step(O + 92, (mc, s) -> mc.options.setCameraType(net.minecraft.client.CameraType.THIRD_PERSON_BACK)));
        st.add(step(O + 96, (mc, s) -> shot(mc, "oc_strafe_behind")));
        st.add(step(O + 104, (mc, s) -> shot(mc, "oc_strafe_dust")));
        st.add(step(O + 200, (mc, s) -> mc.options.setCameraType(net.minecraft.client.CameraType.FIRST_PERSON)));
        st.add(step(O + 41, (mc, s) -> mc.options.setCameraType(net.minecraft.client.CameraType.FIRST_PERSON)));
        return st;
    }

    /** a light AA gun worked by the player against a fighter held 50 blocks up: its rounds burst in the air near it */
    private static List<Step> flakSteps() {
        List<Step> st = new ArrayList<>();
        int X = 114000, Z = 114000;
        java.util.concurrent.atomic.AtomicReference<dev.octocraft.vehicle.VehicleEntity> gun = new java.util.concurrent.atomic.AtomicReference<>(), target = new java.util.concurrent.atomic.AtomicReference<>();
        st.add(step(0, (mc, s) -> s.execute(() -> {
            command(s, "gamemode creative");
            command(s, "time set noon");
            command(s, "forceload add " + (X - 32) + " " + (Z - 32) + " " + (X + 32) + " " + (Z + 120));
            player(s).teleportTo(s.overworld(), X - 6, -60, Z - 6, -20, -30);
        })));
        st.add(step(120, (mc, s) -> s.execute(() -> {
            ServerPlayer p = player(s);
            dev.octocraft.vehicle.Convoys.testUnit(p, "aagun_french");
            gun.set(freshNear(p, "aagun_french"));
            p.teleportTo(s.overworld(), X + 40, -60, Z + 80, 0, 0);
            dev.octocraft.vehicle.Convoys.testUnit(p, "fighter_anglo_american");
            target.set(freshNear(p, "fighter_anglo_american"));
            p.teleportTo(s.overworld(), X - 6, -60, Z - 6, -20, -32);
            if (gun.get() != null) gun.get().moveTo(X + 0.5, -60, Z + 0.5, 0, 0);
            log("flak: gun " + (gun.get() != null) + ", target " + (target.get() != null));
        })));
        for (int t = 125; t < 260; t++) {
            final int tt = t;
            st.add(step(t, (mc, s) -> s.execute(() -> {
                var tg = target.get(); var g = gun.get();
                if (tg == null || g == null) return;
                tg.moveTo(X + 30.5, -60 + 50, Z + 70.5, 90, 0);
                tg.setDeltaMovement(net.minecraft.world.phys.Vec3.ZERO);
                // laid a little high and wide, so the bursts show beside it; high explosive selected
                var aim = tg.position().add(4 + (tt / 6 % 2 == 0 ? 3 : -3), 7, 0);
                var to = aim.subtract(g.position().add(0, 2, 0));
                g.setShell(1);
                boolean laid = g.crewLay((float) Math.toDegrees(Math.atan2(-to.x, to.z)), (float) Math.toDegrees(Math.atan2(to.y, Math.hypot(to.x, to.z))));
                if (tt >= 150 && tt % 6 == 0 && laid) dev.octocraft.vehicle.Gunnery.fire(s.overworld(), g, player(s), aim);
            })));
        }
        st.add(step(170, (mc, s) -> shot(mc, "oc_flak_bursts")));
        st.add(step(200, (mc, s) -> shot(mc, "oc_flak_bursts2")));
        st.add(step(240, (mc, s) -> s.execute(() -> {
            var tg = target.get();
            log("flak: target " + (tg == null ? "-" : tg.wrecked() ? "WRECKED" : "damaged " + dev.octocraft.vehicle.Convoys.damageOf(s.overworld(), tg)));
        })));
        return st;
    }

    /** a fighter held in a shallow dive 30 blocks up, firing, watched from 45 blocks to the side: the tracers and dust */
    private static List<Step> tracerSideSteps() {
        List<Step> st = new ArrayList<>();
        int X = 113000, Z = 113000;
        java.util.concurrent.atomic.AtomicReference<dev.octocraft.vehicle.VehicleEntity> plane = new java.util.concurrent.atomic.AtomicReference<>();
        st.add(step(0, (mc, s) -> s.execute(() -> {
            command(s, "gamemode creative");
            command(s, "time set noon");
            command(s, "forceload add " + (X - 64) + " " + (Z - 64) + " " + (X + 64) + " " + (Z + 160));
            player(s).teleportTo(s.overworld(), X - 80, -58, Z + 15, -90, -3);      // looking across the line of fire
        })));
        st.add(step(160, (mc, s) -> s.execute(() -> {
            ServerPlayer p = player(s);
            dev.octocraft.vehicle.Convoys.testUnit(p, "fighter_central_european");
            plane.set(freshNear(p, "fighter_central_european"));
            if (plane.get() == null) log("tracerside: no aircraft");
        })));
        for (int t = 165; t < 240; t++) {
            final int tt = t;
            st.add(step(t, (mc, s) -> s.execute(() -> {
                var v = plane.get();
                if (v == null) return;
                v.moveTo(X + 0.5, -61 + 20, Z - 20, 0, 14);                  // heading south (+z), nose 14 deg down
                v.setDeltaMovement(net.minecraft.world.phys.Vec3.ZERO);
                if (tt >= 180) dev.octocraft.vehicle.Gunnery.fire(s.overworld(), v, null, null);
            })));
        }
        st.add(step(196, (mc, s) -> shot(mc, "oc_tracer_side")));
        st.add(step(203, (mc, s) -> shot(mc, "oc_tracer_side2")));
        st.add(step(232, (mc, s) -> shot(mc, "oc_tracer_dust")));
        return st;
    }

    /** the four bomb sizes dropped on four earth mounds: the craters they blow; a B-17's racks loaded to their limit */
    private static List<Step> bombSteps() {
        List<Step> st = new ArrayList<>();
        int X = 112000, Z = 112000;
        dev.octocraft.vehicle.Bombs[] kinds = dev.octocraft.vehicle.Bombs.values();
        st.add(step(0, (mc, s) -> s.execute(() -> {
            command(s, "gamemode creative");
            command(s, "time set noon");
            command(s, "forceload add " + (X - 40) + " " + (Z - 40) + " " + (X + 260) + " " + (Z + 40));
            player(s).teleportTo(s.overworld(), X + 120, -20, Z - 50, 0, 30);
            for (int i = 0; i < kinds.length; i++) {                  // a mound of earth 14 deep for each
                int x = X + i * 70;
                command(s, "fill " + (x - 10) + " -63 " + (Z - 10) + " " + (x + 10) + " -50 " + (Z + 10) + " dirt");
                command(s, "fill " + (x - 10) + " -49 " + (Z - 10) + " " + (x + 10) + " -49 " + (Z + 10) + " grass_block");
            }
        })));
        st.add(step(30, (mc, s) -> s.execute(() -> {
            ServerPlayer p = player(s);
            dev.octocraft.vehicle.Convoys.testUnit(p, "bomber_anglo_american");
            var v = freshNear(p, "bomber_anglo_american");
            if (v == null) { log("bombs: no bomber"); return; }
            var f = dev.octocraft.vehicle.Convoys.freight(s, v.freight);
            if (f == null) { log("bombs: no freight"); return; }
            f.cargo.keySet().removeIf(k -> java.util.Arrays.stream(kinds).anyMatch(b -> b.item.equals(k)));
            log("bombs: capacity " + dev.octocraft.vehicle.Bombs.capacity(v.model()) + " kg; room for "
                    + dev.octocraft.vehicle.Bombs.room(v.model(), f, dev.octocraft.vehicle.Bombs.LB2000) + " x 2,000 lb");
            f.cargo.put(dev.octocraft.vehicle.Bombs.LB2000.item, 2);
            f.cargo.put(dev.octocraft.vehicle.Bombs.LB1000.item, 2);
            log("bombs: after 2x2000lb + 2x1000lb: room for " + dev.octocraft.vehicle.Bombs.room(v.model(), f, dev.octocraft.vehicle.Bombs.KG250)
                    + " x 250 kg, " + dev.octocraft.vehicle.Bombs.room(v.model(), f, dev.octocraft.vehicle.Bombs.KG500) + " x 500 kg; load "
                    + dev.octocraft.vehicle.Bombs.describe(f.cargo));
            v.refreshAmmo(f);
        })));
        for (int i = 0; i < kinds.length; i++) {
            final int k = i;
            st.add(step(60 + i * 30, (mc, s) -> s.execute(() -> {
                var v = freshNear(player(s), "bomber_anglo_american");
                int x = X + k * 70;
                dev.octocraft.vehicle.Ballistics.bomb(s.overworld(), v, null, new net.minecraft.world.phys.Vec3(x + 0.5, -49 + 40, Z + 0.5),
                        net.minecraft.world.phys.Vec3.ZERO, kinds[k]);
                log("bombs: dropped " + kinds[k].label);
            })));
        }
        st.add(step(240, (mc, s) -> s.execute(() -> {
            var lvl = s.overworld();
            for (int i = 0; i < kinds.length; i++) {
                int x0 = X + i * 70, gone = 0, deepest = 0;
                for (int x = x0 - 10; x <= x0 + 10; x++)
                    for (int z = Z - 10; z <= Z + 10; z++)
                        for (int y = -63; y <= -49; y++)
                            if (lvl.getBlockState(new net.minecraft.core.BlockPos(x, y, z)).isAir()) { gone++; deepest = Math.max(deepest, -49 - y); }
                log(String.format("bombs: %s crater: %d blocks gone, %d deep", kinds[i].label, gone, deepest + 1));
            }
        })));
        st.add(step(250, (mc, s) -> shot(mc, "oc_bombs_craters")));
        return st;
    }

    /** three approaches to a cleared strip: a fighter on a gentle glide, a loaded bomber likewise, a fighter flown into the ground */
    private static List<Step> landingSteps() {
        List<Step> st = new ArrayList<>();
        int X = 106000, Z = 106000;
        st.add(step(0, (mc, s) -> s.execute(() -> {
            command(s, "gamemode creative");
            command(s, "time set noon");
            command(s, "forceload add " + (X - 64) + " " + (Z - 700) + " " + (X + 64) + " " + (Z + 300));
            player(s).teleportTo(s.overworld(), X, -58, Z - 600, 0, 0);
        })));
        st.add(step(20, (mc, s) -> s.execute(() -> {
            for (int z = Z - 700; z < Z + 300; z += 40)                // fill takes 32768 blocks at most
                for (int x = X - 12; x < X + 100; x += 25) {
                    command(s, "fill " + x + " -60 " + z + " " + (x + 24) + " -30 " + (z + 39) + " air");
                    command(s, "fill " + x + " -61 " + z + " " + (x + 24) + " -61 " + (z + 39) + " grass_block");
                }
        })));
        String[] models = {"fighter_central_european", "bomber_anglo_american", "fighter_central_european"};
        for (int i = 0; i < 3; i++) {
            final int run = i;
            final String model = models[i];
            int t0 = 60 + i * 500;
            st.add(step(t0 - 30, (mc, s) -> s.execute(() -> {
                ServerPlayer p = player(s);
                p.stopRiding();
                p.teleportTo(s.overworld(), X + run * 40, -20, Z - 500, 0, 0);
            })));
            st.add(step(t0, (mc, s) -> s.execute(() -> {
                ServerPlayer p = player(s);
                dev.octocraft.vehicle.Convoys.testUnit(p, model);
                var v = freshNear(p, model);
                if (v == null) { log("landing: no aircraft"); return; }
                v.moveTo(X + run * 40 + 0.5, -61 + 40, Z - 500, 0, 0);       // 40 blocks up, 500 out, nose toward the strip
                p.startRiding(v, true);
                log("landing run " + run + ": " + model);
            })));
            st.add(step(t0 + 5, (mc, s) -> {
                if (mc.player.getVehicle() instanceof dev.octocraft.vehicle.VehicleEntity v) {
                    v.setYRot(0);
                    v.setPos(X + run * 40 + 0.5, -61 + 40, Z - 500);        // the pilot's client moves its aircraft
                    v.launch(new net.minecraft.world.phys.Vec3(0, 0, model.startsWith("bomber") ? 1.2 : 1.5));
                    v.throttle = 0.35f;
                }
            }));
            for (int t = t0 + 6; t < t0 + 480; t++) {
                final int tt = t;
                st.add(step(t, (mc, s) -> {
                    if (!(mc.player.getVehicle() instanceof dev.octocraft.vehicle.VehicleEntity v)) return;
                    int ground = mc.level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, v.getBlockX(), v.getBlockZ());
                    double agl = v.getY() - ground;
                    float look;
                    if (run == 2) look = 45;                                  // straight into the ground
                    else if (agl > 8) look = 5;                               // a shallow glide
                    else if (agl > 2) { look = 3; v.throttle = 0; }           // throttle shut, easing down
                    else look = -4;                                           // the flare
                    mc.player.setYRot(0);
                    mc.player.setXRot(look);
                    if ((tt - t0) % 20 == 0 || agl < 3 && (tt - t0) % 5 == 0) flyLog(mc, "run " + run + " " + (tt - t0) / 20.0 + " s");
                }));
            }
            st.add(step(t0 + 470, (mc, s) -> s.execute(() -> {
                var v = player(s).getVehicle() instanceof dev.octocraft.vehicle.VehicleEntity pv ? pv : freshNear(player(s), model);
                var f = v == null ? null : dev.octocraft.vehicle.Convoys.freight(s, v.freight);
                log("landing run " + run + " end: " + (v == null ? "gone" : "damage " + (f == null ? "?" : f.damage.getOrDefault(v.unit, 0f))
                        + " of " + dev.octocraft.vehicle.VehicleSizes.health(model) + ", wrecked " + v.wrecked()));
            })));
        }
        return st;
    }

    // ---------------------------------------------------------------- landing gear going up

    private static List<Step> gearSteps() {
        List<Step> st = new ArrayList<>();
        int X = 97000, Z = 97000;
        String[] row = {"fighter_central_european", "fighter_east_asian", "cas_eastern_european", "bomber_anglo_american",
                "bomber_central_european", "transport_anglo_american"};
        int[] at = {0, 14, 28, 46, 76, 104};
        st.add(step(0, (mc, s) -> s.execute(() -> {
            command(s, "gamemode creative");
            command(s, "time set noon");
            player(s).teleportTo(s.overworld(), X + 50, -58, Z - 30, 0, 0);
            command(s, "forceload add " + (X - 16) + " " + (Z - 16) + " " + (X + 140) + " " + (Z + 16));
        })));
        st.add(step(30, (mc, s) -> s.execute(() -> {
            ServerPlayer p = player(s);
            for (int i = 0; i < row.length; i++) {
                p.teleportTo(s.overworld(), X + at[i] + 0.5, -60, Z + 0.5, 0, 0);
                dev.octocraft.vehicle.Convoys.testUnit(p, row[i]);
                var v = newest(p.serverLevel(), row[i]);
                if (v != null) v.moveTo(X + at[i] + 0.5, -60, Z + 0.5, 0, 0);    // nose to +z: broadside to the camera
            }
            p.teleportTo(s.overworld(), X - 12, -59.4, Z + 14, -125, 4);
        })));
        float[] holds = {0, 0.35f, 0.7f, 1};
        for (int k = 0; k < holds.length; k++) {
            float h = holds[k];
            int t0 = 70 + k * 30;
            st.add(step(t0, (mc, s) -> dev.octocraft.vehicle.VehicleEntity.gearHeld = h));
            st.add(step(t0 + 6, (mc, s) -> shot(mc, "oc_gear_" + Math.round(h * 100))));
        }
        st.add(step(200, (mc, s) -> s.execute(() -> player(s).teleportTo(s.overworld(), X + 34, -59.6, Z - 9, -20, 6))));
        for (int k = 0; k < holds.length; k++) {
            float h = holds[k];
            int t0 = 220 + k * 30;
            st.add(step(t0, (mc, s) -> dev.octocraft.vehicle.VehicleEntity.gearHeld = h));
            st.add(step(t0 + 6, (mc, s) -> shot(mc, "oc_gearb_" + Math.round(h * 100))));
        }
        st.add(step(350, (mc, s) -> dev.octocraft.vehicle.VehicleEntity.gearHeld = -1));
        return st;
    }

    // ---------------------------------------------------------------- the showcase film: a scripted camera tour

    private static final String[] SC_TYPES = {"tank", "ltank", "htank", "td", "spaa", "apc", "jeep", "moto", "truck", "atgun", "aagun", "fgun",
            "mortar", "cas", "fighter", "recon", "bomber", "transport"};
    private static final String[] SC_CULTURES = {"anglo_american", "central_european", "east_asian", "eastern_european", "french", "low_countries",
            "mediterranean", "nordic", "north_african", "south_american"};
    private static final java.util.Map<String, Integer> SC = new java.util.HashMap<>();

    private static double scSpacing(String type) {
        return type.equals("bomber") || type.equals("transport") ? 30 : type.equals("cas") || type.equals("fighter") || type.equals("recon") ? 18 : 13;
    }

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

    /** where the client draws a set piece's vehicle (null until it is there) */
    private static net.minecraft.world.phys.Vec3 scAt(Minecraft mc, String key, double x, double y, double z) {
        Integer id = SC.get(key);
        var e = id == null || mc.level == null ? null : mc.level.getEntity(id);
        return e == null ? new net.minecraft.world.phys.Vec3(x, y, z) : e.position();    // the script's own place until the client has it
    }

    private static dev.octocraft.vehicle.VehicleEntity scV(MinecraftServer s, String key) {
        Integer id = SC.get(key);
        return id != null && s.overworld().getEntity(id) instanceof dev.octocraft.vehicle.VehicleEntity v ? v : null;
    }

    private static dev.octocraft.vehicle.VehicleEntity scSpawn(MinecraftServer s, String key, String model, double x, double z, float yaw) {
        var w = dev.octocraft.world.OctoWorldData.get(s).state;
        var mine = w.nationOf(player(s).getUUID());
        var v = dev.octocraft.vehicle.Convoys.spawnUnit(s.overworld(), key.startsWith("red") ? RED_ID : mine.id, java.util.UUID.randomUUID(), model, x, z, yaw,
                new java.util.LinkedHashMap<>(), -1);
        if (v != null) { v.moveTo(x, v.getY(), z, yaw, 0); SC.put(key, v.getId()); }
        return v;
    }

    private static java.util.UUID RED_ID = java.util.UUID.randomUUID();

    private static List<Step> showcaseSteps() {
        List<Step> st = new ArrayList<>();
        final int X0 = 120000, Z0 = 120000;
        final int XC = X0 + 700, XS = X0 + 1100, XB = X0 + 1500, XF = X0 + 1900, XN = X0 + 2400, XT = X0 + 3000, XM = X0 + 3800;
        // ---- setup (unrecorded)
        st.add(step(0, (mc, s) -> s.execute(() -> {
            ServerPlayer p = player(s);
            var w = dev.octocraft.world.OctoWorldData.get(s).state;
            if (w.nationOf(p.getUUID()) == null) dev.octocraft.world.TerritoryService.createNation(p, "Blueland", 0x3B6FD9, "central_european");
            var red = new dev.octocraft.world.Nation(RED_ID, "Redland", 0xC03030, java.util.UUID.randomUUID());
            w.nations.put(red.id, red);
            w.setRelation(w.nationOf(p.getUUID()).id, red.id, dev.octocraft.world.Relation.WAR);
            foundTestTown(s, new BlockPos(XT, 0, Z0), "central_european", "Altstadt");
        })));
        st.add(step(20, (mc, s) -> s.execute(() -> {
            TownRecord town = townNamed(s, "Altstadt");
            OctoWorld.get(s).setTier(s, town, dev.octocraft.world.SettlementTier.CITY);
            town = townNamed(s, "Altstadt");
            TownData.get(s).state(town.id()).tier = town.tier();
            for (String b : new String[] {"workers_housing", "workers_housing", "workers_housing", "workers_canteen", "iron_foundry", "charcoal_kiln",
                    "supply_depot", "workers_housing", "heavy_flak_position", "light_flak_position", "searchlight_post", "mg_bunker", "rifle_trench", "airfield"})
                placeAnywhere(s, town, b);
            command(s, "octocraft town finish");
            command(s, "octocraft town population 200");
        })));
        st.add(step(40, (mc, s) -> s.execute(() -> {
            command(s, "gamemode spectator");
            command(s, "time set noon");
            command(s, "gamerule doDaylightCycle false");
            command(s, "weather clear");
            for (int z = Z0 - 60; z < Z0 + 740; z += 180)
                command(s, "forceload add " + (X0 - 30) + " " + z + " " + (X0 + 280) + " " + (z + 179));
            for (int x : new int[] {XC, XS, XB, XF, XN}) command(s, "forceload add " + (x - 100) + " " + (Z0 - 100) + " " + (x + 100) + " " + (Z0 + 140));
            player(s).teleportTo(s.overworld(), X0, -50, Z0 - 30, 0, 20);
        })));
        // the vehicle park: a row for each type, a vehicle of every nation's style in it
        for (int r = 0; r < SC_TYPES.length; r++) {
            final int rr = r;
            st.add(step(80 + r * 4, (mc, s) -> s.execute(() -> {
                String type = SC_TYPES[rr];
                for (int c = 0; c < SC_CULTURES.length; c++)
                    scSpawn(s, "park" + rr + "_" + c, type + "_" + SC_CULTURES[c], X0 + c * scSpacing(type) + 0.5, Z0 + rr * 40 + 0.5, 90);
            })));
        }
        // the set pieces
        st.add(step(170, (mc, s) -> s.execute(() -> {
            scSpawn(s, "tankA", "tank_central_european", XC + 0.5, Z0 + 0.5, -90);
            scSpawn(s, "tankB", "htank_central_european", XC + 0.5, Z0 + 12.5, -90);
            scSpawn(s, "red1", "tank_anglo_american", XC + 30.5, Z0 + 3.5, 90);
            scSpawn(s, "red2", "tank_eastern_european", XC + 33.5, Z0 + 13.5, 90);
            scSpawn(s, "fighter", "fighter_central_european", XS + 0.5, Z0 - 80.5, 0);
            scSpawn(s, "bomber", "bomber_anglo_american", XB + 0.5, Z0 - 80.5, 0);
            scSpawn(s, "aa1", "aagun_french", XF + 0.5, Z0 + 0.5, 0);
            scSpawn(s, "aa2", "aagun_central_european", XF + 10.5, Z0 + 2.5, 0);
            scSpawn(s, "red_plane", "fighter_anglo_american", XF + 30.5, Z0 + 70.5, 90);
            scSpawn(s, "red_bomber", "bomber_anglo_american", XF - 40.5, Z0 + 100.5, 90);
            for (int x = XN - 160; x < XN + 160; x += 64)
                command(s, "fill " + x + " -63 " + (Z0 - 30) + " " + (x + 63) + " -61 " + (Z0 + 40) + " water");
        })));
        st.add(step(200, (mc, s) -> s.execute(() -> {
            ServerPlayer p = player(s);
            String[] ships = {"ship_battleship", "ship_cruiser", "ship_destroyer", "ship_carrier", "ship_submarine", "ship_landing", "ship_anglo_american", "ship_nordic"};
            double x = XN - 150;
            for (String m : ships) {
                float L = dev.octocraft.vehicle.VehicleSizes.get(m).length();
                x += L * 0.5 + 6;
                p.teleportTo(s.overworld(), x, -55, Z0 - 20, 0, 0);
                dev.octocraft.vehicle.Convoys.testUnit(p, m);
                var v = newest(p.serverLevel(), m);
                if (v != null) { v.moveTo(x, v.getY(), Z0 + 5, 90, 0); SC.put(m, v.getId()); }
                x += L * 0.5 + 6;
            }
            p.teleportTo(s.overworld(), X0, -50, Z0 - 30, 0, 20);
            // the strategic picture: two sides' divisions, a front line and an objective
            var w = dev.octocraft.world.OctoWorldData.get(s).state;
            var blue = w.nationOf(p.getUUID());
            String[] inf = {"light_infantry", "light_infantry", "light_infantry", "light_infantry", "light_infantry", "light_infantry", "mg_team", "+hq"};
            String[] pz = {"medium_tank", "medium_tank", "medium_tank", "mechanised_infantry", "mechanised_infantry", "mechanised_infantry", "+hq"};
            fieldDiv(s, blue.id, "1st Infantry", XM - 300, Z0 - 120, inf);
            fieldDiv(s, blue.id, "2nd Infantry", XM - 320, Z0, inf);
            fieldDiv(s, blue.id, "3rd Infantry", XM - 300, Z0 + 120, inf);
            fieldDiv(s, blue.id, "1st Panzer", XM - 420, Z0 + 300, pz);
            fieldDiv(s, RED_ID, "Red 1st", XM + 150, Z0 - 60, inf);
            fieldDiv(s, RED_ID, "Red 2nd", XM + 150, Z0 + 80, inf);
            fieldDiv(s, RED_ID, "Red 3rd", XM - 120, Z0 + 340, inf);
            dev.octocraft.war.Fronts.command(p, dev.octocraft.war.Fronts.Op.CREATE.ordinal(), List.of(), List.of(XM - 150.0, Z0 - 250.0, XM - 150.0, Z0 + 250.0), "FRONT|Main Line");
            dev.octocraft.war.Fronts.command(p, dev.octocraft.war.Fronts.Op.CREATE.ordinal(), List.of(), List.of(XM - 200.0, Z0 + 300.0, XM - 40.0, Z0 + 420.0), "OBJECTIVE|The Ridge");
            java.util.UUID front = null, obj = null;
            for (var rg : w.regions) { if (rg.name.equals("Main Line")) front = rg.id; if (rg.name.equals("The Ridge")) obj = rg.id; }
            java.util.function.Function<String, String> id = n -> FIELD.get(n).toString();
            if (front != null) dev.octocraft.war.Fronts.command(p, dev.octocraft.war.Fronts.Op.ASSIGN.ordinal(),
                    List.of(front.toString(), id.apply("1st Infantry"), id.apply("2nd Infantry"), id.apply("3rd Infantry")), List.of(), "");
            if (obj != null) dev.octocraft.war.Fronts.command(p, dev.octocraft.war.Fronts.Op.ASSIGN.ordinal(), List.of(obj.toString(), id.apply("1st Panzer")), List.of(), "");
            dev.octocraft.network.OctoNetwork.syncAll(s);
            log("showcase: set up, park " + SC.keySet().stream().filter(k -> k.startsWith("park")).count() + " vehicles");
        })));
        st.add(step(330, (mc, s) -> {
            mc.options.hideGui = true;
            mc.options.setCameraType(net.minecraft.client.CameraType.FIRST_PERSON);
        }));

        // ---- 1: the vehicle park, row by row (56 ticks a row)
        int t = 360;
        st.add(step(t, (mc, s) -> Octocraft.LOGGER.info("SHOWCASE START")));
        // an opening view over the whole park
        for (int k = 0; k < 120; k++) {
            final int kk = k;
            st.add(step(t + k, (mc, s) -> cam(mc, X0 - 40 + kk * 0.6, -35 - kk * 0.05, Z0 - 50 + kk * 0.2, X0 + 120, -60, Z0 + 140, kk == 0)));
        }
        st.add(step(t, (mc, s) -> log("SHOWCASE seg vehicles")));
        t += 120;
        for (int r = 0; r < SC_TYPES.length; r++) {
            final int rr = r, t0 = t;
            double sp = scSpacing(SC_TYPES[r]), end = X0 + sp * 9;
            boolean big = sp >= 18;
            // a slow drift along the row, far enough back to hold most of it in view
            final double len = end - X0, back = Math.min(34, Math.max(15, len * 0.2));
            final int dur = len > 200 ? 150 : len > 140 ? 120 : 100;
            for (int k = 0; k < dur; k++) {
                final int kk = k;
                st.add(step(t0 + k, (mc, s) -> {
                    double cx = X0 + len * (0.12 + 0.76 * kk / (dur - 1.0));
                    cam(mc, cx - back * 0.25, -60 + 3 + back * 0.18, Z0 + rr * 40 - back, cx, -59.5, Z0 + rr * 40, kk == 0);
                }));
            }
            st.add(step(t0, (mc, s) -> log("SHOWCASE row " + SC_TYPES[rr])));
            t += dur;
        }
        // ---- 2: tanks in action: they fire, the enemy brews up
        final int tc = t;
        st.add(step(tc, (mc, s) -> log("SHOWCASE seg tanks")));
        for (int k = 0; k < 230; k++) {
            final int kk = k;
            st.add(step(tc + k, (mc, s) -> {
                var pa = scAt(mc, "tankA", XC + 0.5, -60, Z0 + 0.5); var pr = scAt(mc, "red1", XC + 30.5, -60, Z0 + 3.5);
                if (pa != null && pr != null) {
                    var mid = pa.add(pr).scale(0.5);
                    cam(mc, mid.x - 6 + kk * 0.04, mid.y + 3, mid.z - 14, mid.x, mid.y + 1, mid.z + 5, kk == 0);
                }
                s.execute(() -> {
                    var a = scV(s, "tankA"); var b = scV(s, "tankB"); var r1 = scV(s, "red1"); var r2 = scV(s, "red2");
                    for (var pair : java.util.List.of(new dev.octocraft.vehicle.VehicleEntity[] {a, r1}, new dev.octocraft.vehicle.VehicleEntity[] {b, r2})) {
                        var g = pair[0]; var tg = pair[1];
                        if (g == null || tg == null) continue;
                        var to = tg.position().add(0, 1.2, 0).subtract(g.position().add(0, 2, 0));
                        g.setShell(0);
                        g.crewLay((float) Math.toDegrees(Math.atan2(-to.x, to.z)), (float) Math.toDegrees(Math.atan2(to.y, Math.hypot(to.x, to.z))));
                    }
                    if ((kk == 50 || kk == 120) && a != null && r1 != null) dev.octocraft.vehicle.Gunnery.fire(s.overworld(), a, null, r1.position().add(0, 1.2, 0));
                    if ((kk == 80 || kk == 150) && b != null && r2 != null) dev.octocraft.vehicle.Gunnery.fire(s.overworld(), b, null, r2.position().add(0, 1.2, 0));
                    if (kk == 122 && r1 != null && !r1.wrecked()) dev.octocraft.vehicle.Convoys.destroy(s.overworld(), r1);
                    if (kk == 152 && r2 != null && !r2.wrecked()) dev.octocraft.vehicle.Convoys.destroy(s.overworld(), r2);
                });
            }));
        }
        t += 230;
        // ---- 3: a fighter strafing: tracers and the earth kicked up
        final int ts = t;
        st.add(step(ts, (mc, s) -> log("SHOWCASE seg strafe")));
        for (int k = 0; k < 170; k++) {
            final int kk = k;
            final double pz = Z0 - 120 + k * 2.4;
            st.add(step(ts + k, (mc, s) -> {
                var pp = scAt(mc, "fighter", XS + 0.5, -39, pz);
                if (pp != null) cam(mc, pp.x - 34, pp.y - 6, pp.z - 14, pp.x, pp.y - 14, pp.z + 45, kk == 0);
                s.execute(() -> {
                    var v = scV(s, "fighter");
                    if (v == null) return;
                    v.moveTo(XS + 0.5, -61 + 22, pz, 0, 12);
                    v.setDeltaMovement(new net.minecraft.world.phys.Vec3(0, 0, 2.4));
                    if (kk > 30 && kk < 130) dev.octocraft.vehicle.Gunnery.fire(s.overworld(), v, null, null);
                });
            }));
        }
        t += 170;
        // ---- 4: a bomber's stick of bombs
        final int tb = t;
        st.add(step(tb, (mc, s) -> log("SHOWCASE seg bombs")));
        for (int k = 0; k < 220; k++) {
            final int kk = k;
            final double pz = Z0 - 110 + k * 1.6;
            st.add(step(tb + k, (mc, s) -> {
                var bp = scAt(mc, "bomber", XB + 0.5, -16, pz);
                if (bp != null) {
                    double fz = Math.min(bp.z, Z0 + 10);                      // follow it in, then stay on the bursts
                    cam(mc, XB - 48, -54, fz - 10, XB, kk < 110 ? bp.y - 10 : -58, fz + 22, kk == 0);
                }
                s.execute(() -> {
                    var v = scV(s, "bomber");
                    if (v == null) return;
                    v.moveTo(XB + 0.5, -61 + 45, pz, 0, 0);
                    v.setDeltaMovement(new net.minecraft.world.phys.Vec3(0, 0, 1.6));
                    if (kk >= 40 && kk <= 100 && kk % 12 == 4)
                        dev.octocraft.vehicle.Ballistics.bomb(s.overworld(), v, null, v.position().add(0, -1, 0), new net.minecraft.world.phys.Vec3(0, 0, 1.6),
                                kk < 70 ? dev.octocraft.vehicle.Bombs.KG500 : dev.octocraft.vehicle.Bombs.LB1000);
                });
            }));
        }
        t += 220;
        // ---- 5: flak: light and heavy guns, the bursts in the air
        final int tf = t;
        st.add(step(tf, (mc, s) -> log("SHOWCASE seg flak")));
        for (int k = 0; k < 220; k++) {
            final int kk = k;
            st.add(step(tf + k, (mc, s) -> {
                var fp = scAt(mc, "red_plane", XF + 30.5 - kk * 0.25, -11, Z0 + 70.5);
                if (fp != null) cam(mc, XF - 12, -58.5, Z0 - 14, fp.x - 8, fp.y + 4, fp.z, kk == 0);
                s.execute(() -> {
                    var pl = scV(s, "red_plane"); var bm = scV(s, "red_bomber");
                    if (pl != null) { pl.moveTo(XF + 30.5 - kk * 0.25, -61 + 50, Z0 + 70.5, 90, 0); pl.setDeltaMovement(net.minecraft.world.phys.Vec3.ZERO); }
                    if (bm != null) { bm.moveTo(XF - 40.5 + kk * 0.35, -61 + 80, Z0 + 100.5, -90, 0); bm.setDeltaMovement(net.minecraft.world.phys.Vec3.ZERO); }
                    for (var pair : java.util.List.of(new String[] {"aa1", "red_plane"}, new String[] {"aa2", "red_bomber"})) {
                        var g = scV(s, pair[0]); var tg = scV(s, pair[1]);
                        if (g == null || tg == null) continue;
                        boolean heavy = pair[0].equals("aa2");
                        var aim = tg.position().add((kk / 7 % 3 - 1) * (heavy ? 7 : 4), heavy ? 3 : 4, (kk / 5 % 2) * 3);
                        var to = aim.subtract(g.position().add(0, 2, 0));
                        g.setShell(1);
                        boolean laid = g.crewLay((float) Math.toDegrees(Math.atan2(-to.x, to.z)), (float) Math.toDegrees(Math.atan2(to.y, Math.hypot(to.x, to.z))));
                        if (laid && kk > 25 && kk % (heavy ? 22 : 6) == 0) dev.octocraft.vehicle.Gunnery.fire(s.overworld(), g, player(s), aim);
                    }
                });
            }));
        }
        t += 220;
        // ---- 6: the fleet at anchor
        final int tn = t;
        st.add(step(tn, (mc, s) -> log("SHOWCASE seg ships")));
        for (int k = 0; k < 480; k++) {
            final int kk = k;
            st.add(step(tn + k, (mc, s) -> {
                double cx = XN - 160 + kk * 0.6;
                cam(mc, cx, -50, Z0 - 45, cx + 18, -58, Z0 + 5, kk == 0);
            }));
        }
        t += 480;
        // ---- 7: a town, built up and defended
        final int tt2 = t;
        st.add(step(tt2, (mc, s) -> log("SHOWCASE seg town")));
        for (int k = 0; k < 360; k++) {
            final int kk = k;
            st.add(step(tt2 + k, (mc, s) -> {
                if (ground == null) return;
                double a = Math.toRadians(200 + kk * 0.3), R = 75;
                cam(mc, ground.getX() + Math.cos(a) * R, ground.getY() + 32, ground.getZ() + Math.sin(a) * R, ground.getX(), ground.getY() + 2, ground.getZ(), kk == 0);
            }));
        }
        t += 360;
        // ---- 8: the strategic map: divisions, the front line, the objective
        final int tm = t;
        st.add(step(tm, (mc, s) -> cam(mc, XM - 250, -30, Z0 + 80, XM - 250, -60, Z0 + 81, true)));   // let the map's land load
        st.add(step(tm + 60, (mc, s) -> {
            log("SHOWCASE seg map");
            mc.options.hideGui = false;
            StrategicCamera.activate();
            mc.setScreen(new StrategicMapScreen());
            StrategicCamera.lookAt(XM - 250, Z0 + 80);
        }));
        st.add(step(tm + 63, (mc, s) -> { for (int i = 0; i < 12; i++) StrategicCamera.zoom(-1); }));
        for (int k = 0; k < 220; k++) {
            final int kk = k;
            if (kk > 10 && kk % 2 == 0) st.add(step(tm + 60 + k, (mc, s) -> StrategicCamera.lookAt(XM - 250 + kk * 0.4, Z0 + 80 - kk * 0.2)));
        }
        t += 280;
        final int te = t;
        st.add(step(te, (mc, s) -> {
            mc.setScreen(null);
            StrategicCamera.deactivate();
            Octocraft.LOGGER.info("SHOWCASE END");
        }));
        return st;
    }

    // ---------------------------------------------------------------- vehicles destroyed: the explosion and the wreck

    private static final List<Integer> WRECKS = new ArrayList<>();
    private static final java.util.Map<java.util.UUID, String> WRECK_IDS = new java.util.LinkedHashMap<>();

    private static List<Step> wreckSteps() {
        List<Step> st = new ArrayList<>();
        int X = 95000, Z = 95000;
        String[] row = {"tank_central_european", "tank_anglo_american", "tank_eastern_european", "tank_french", "htank_central_european",
                "ltank_mediterranean", "truck_anglo_american", "jeep_anglo_american", "fighter_central_european", "fgun_north_african"};
        st.add(step(0, (mc, s) -> s.execute(() -> {
            command(s, "gamemode creative");
            command(s, "time set noon");
            player(s).teleportTo(s.overworld(), X + 30, -58, Z - 28, 35, 12);
            command(s, "forceload add " + (X - 16) + " " + (Z - 16) + " " + (X + 100) + " " + (Z + 16));
        })));
        st.add(step(30, (mc, s) -> s.execute(() -> {
            ServerPlayer p = player(s);
            WRECKS.clear();
            for (int i = 0; i < row.length; i++) {
                p.teleportTo(s.overworld(), X + i * 9 + 0.5, -60, Z + 0.5, 0, 0);
                dev.octocraft.vehicle.Convoys.testUnit(p, row[i]);
                var v = newest(p.serverLevel(), row[i]);
                if (v == null) continue;
                v.moveTo(X + i * 9 + 0.5, -60, Z + 0.5, 90, 0);
                WRECKS.add(v.getId());
            }
            p.teleportTo(s.overworld(), X + 40, -57, Z - 30, 0, 12);
            log("wrecks: placed " + WRECKS.size());
        })));
        st.add(step(70, (mc, s) -> s.execute(() -> {
            StringBuilder b = new StringBuilder("wrecks: destroyed:");
            for (int id : WRECKS)
                if (s.overworld().getEntity(id) instanceof dev.octocraft.vehicle.VehicleEntity v) {
                    dev.octocraft.vehicle.Convoys.destroy(s.overworld(), v);
                    WRECK_IDS.put(v.getUUID(), v.model() + " freight " + v.freight + " at " + Math.round(v.getX() - 95000) + "," + Math.round(v.getZ() - 95000));
                    b.append(" ").append(v.model()).append(v.wrecked() ? " wrecked" : " INTACT").append(dev.octocraft.vehicle.Wrecks.turretBlown(v) ? " (turret blown)" : "");
                }
            log(b.toString());
        })));
        st.add(step(74, (mc, s) -> shot(mc, "oc_wreck_blast")));
        st.add(step(84, (mc, s) -> shot(mc, "oc_wreck_turret")));
        st.add(step(160, (mc, s) -> shot(mc, "oc_wreck_burning")));
        st.add(step(170, (mc, s) -> s.execute(() -> player(s).teleportTo(s.overworld(), X + 40, -58, Z - 14, 0, 18))));
        st.add(step(200, (mc, s) -> shot(mc, "oc_wreck_close")));
        st.add(step(210, (mc, s) -> s.execute(() -> {
            command(s, "forceload remove all");
            player(s).teleportTo(s.overworld(), X + 1500, -50, Z, 0, 10);
        })));
        st.add(step(500, (mc, s) -> s.execute(() -> player(s).teleportTo(s.overworld(), X + 40, -57, Z - 30, 0, 12))));
        st.add(step(600, (mc, s) -> s.execute(() -> {
            long n = s.overworld().getEntitiesOfClass(dev.octocraft.vehicle.VehicleEntity.class,
                    new net.minecraft.world.phys.AABB(X - 10, -70, Z - 10, X + 100, -40, Z + 10), x -> x.wrecked()).size();
            var here = s.overworld().getEntitiesOfClass(dev.octocraft.vehicle.VehicleEntity.class,
                    new net.minecraft.world.phys.AABB(X - 10, -70, Z - 10, X + 100, -40, Z + 10), x -> x.wrecked()).stream().map(x -> x.model()).toList();
            log("wrecks: after leaving and coming back, wrecks on the field " + n + " of " + WRECKS.size() + ": " + here);
            WRECK_IDS.forEach((id, what) -> {
                var e = s.overworld().getEntity(id);
                if (e != null) {
                    if (!(e instanceof dev.octocraft.vehicle.VehicleEntity w) || !w.wrecked() || Math.abs(e.getZ() - Z) > 10 || e.getY() < -70 || e.getY() > -40)
                        log("wrecks: off the field " + what + " now at " + e.blockPosition().toShortString() + (e instanceof dev.octocraft.vehicle.VehicleEntity w2 && !w2.wrecked() ? " (NOT wrecked)" : ""));
                    return;
                }
                String fid = what.replaceAll(".*freight ([^ ]+) .*", "$1");
                boolean rec = dev.octocraft.world.OctoWorldData.get(s).state.freight.stream().anyMatch(f -> f.id.toString().equals(fid));
                log("wrecks: missing " + what + ", its record " + (rec ? "still kept" : "GONE"));
            });
        })));
        st.add(step(610, (mc, s) -> shot(mc, "oc_wreck_later")));
        return st;
    }

    // ---------------------------------------------------------------- shells against the world

    private static int solid(MinecraftServer s, int x0, int y0, int z0, int x1, int y1, int z1) {
        int n = 0;
        for (int x = x0; x <= x1; x++)
            for (int y = y0; y <= y1; y++)
                for (int z = z0; z <= z1; z++)
                    if (!s.overworld().getBlockState(new BlockPos(x, y, z)).isAir()) n++;
        return n;
    }

    private static List<Step> shellSteps() {
        List<Step> st = new ArrayList<>();
        int X = 80000, Z = 80000;
        st.add(step(0, (mc, s) -> s.execute(() -> {
            command(s, "gamemode creative");
            ServerPlayer p = player(s);
            p.teleportTo(s.overworld(), X - 12, -55, Z - 25, -20, 15);
            s.overworld().getChunkAt(new BlockPos(X, 0, Z));
        })));
        st.add(step(20, (mc, s) -> s.execute(() -> {            // the chunks are loaded by now: /fill refuses unloaded ones
            command(s, "fill " + (X - 6) + " -60 " + Z + " " + (X + 6) + " -56 " + Z + " stone_bricks");
            command(s, "fill " + (X - 6) + " -60 " + (Z + 1) + " " + (X + 6) + " -56 " + (Z + 1) + " stone_bricks");
            log("shells: wall " + solid(s, X - 6, -60, Z, X + 6, -56, Z + 1) + " blocks");
        })));
        st.add(step(40, (mc, s) -> s.execute(() -> {            // AP from a 7.5 cm, then HE, flat into the wall
            var lv = s.overworld();
            var g = dev.octocraft.vehicle.Armour.gun("tank_central_european");
            dev.octocraft.vehicle.Ballistics.shell(lv, null, null, new net.minecraft.world.phys.Vec3(X - 3 + 0.5, -58.5, Z - 30), new net.minecraft.world.phys.Vec3(0, 0, 1), g, false);
            dev.octocraft.vehicle.Ballistics.shell(lv, null, null, new net.minecraft.world.phys.Vec3(X + 3 + 0.5, -58.5, Z - 30), new net.minecraft.world.phys.Vec3(0, 0, 1), g, true);
        })));
        st.add(step(80, (mc, s) -> s.execute(() -> log("shells: wall after AP + HE " + solid(s, X - 6, -60, Z, X + 6, -56, Z + 1)))));
        st.add(step(90, (mc, s) -> shot(mc, "oc_shells_wall")));
        st.add(step(100, (mc, s) -> s.execute(() -> {           // a 5.5-inch shell falling on open ground 30 m off
            var lv = s.overworld();
            log("shells: ground before " + solid(s, X - 6, -66, Z + 24, X + 6, -60, Z + 36));
            dev.octocraft.vehicle.Ballistics.indirect(lv, null, null, new net.minecraft.world.phys.Vec3(X + 0.5, 20, Z + 30.5),
                    new net.minecraft.world.phys.Vec3(0, -3, 0), dev.octocraft.vehicle.Armour.gun("fgun_north_african"));
        })));
        st.add(step(200, (mc, s) -> s.execute(() -> log("shells: ground after a 5.5-inch shell " + solid(s, X - 6, -66, Z + 24, X + 6, -60, Z + 36)))));
        st.add(step(210, (mc, s) -> s.execute(() -> {           // a battleship's 40 cm
            log("shells: ground before " + solid(s, X - 14, -70, Z + 46, X + 14, -60, Z + 74));
            var g = dev.octocraft.vehicle.Armour.gun("ship_battleship");
            dev.octocraft.vehicle.Ballistics.heavyBlast(s.overworld(), X + 0.5, -60, Z + 60.5, g.heRadius() * dev.octocraft.vehicle.Ballistics.HEAVY_NAVAL);
        })));
        st.add(step(230, (mc, s) -> s.execute(() -> {
            log("shells: ground after a 40 cm shell " + solid(s, X - 14, -70, Z + 46, X + 14, -60, Z + 74));
            player(s).teleportTo(s.overworld(), X - 20, -50, Z + 20, -120, 30);
        })));
        st.add(step(260, (mc, s) -> shot(mc, "oc_shells_craters")));
        return st;
    }

    // ---------------------------------------------------------------- soldiers: divisions unpacked near the player

    private static java.util.UUID solBlue, solRed;
    private static int crewGun = -1;
    private static java.util.UUID airHad, airCarrierWing;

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

    private static List<Step> soldierSteps() {
        List<Step> st = new ArrayList<>();
        double X = 70000, Z = 70000;
        String[] inf = {"light_infantry", "light_infantry", "light_infantry", "light_infantry", "mg_team", "mg_team", "+hq"};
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
            if (w.nationOf(p.getUUID()) == null) dev.octocraft.world.TerritoryService.createNation(p, "Sol Blue", 0x3B6FD9, "anglo_american");
            var blue = w.nationOf(p.getUUID());
            var red = new dev.octocraft.world.Nation(java.util.UUID.randomUUID(), "Sol Red", 0xC03030, java.util.UUID.randomUUID());
            red.culture = "central_european";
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
            boolean ok = dev.octocraft.vehicle.Convoys.testUnit(p, "mortar_anglo_american");
            var v = newest(p.serverLevel(), "mortar_anglo_american");
            crewGun = v == null ? -1 : v.getId();
            log("crews: mortar placed " + ok + " -> " + vstate(s, v));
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
            var r = fieldDiv(s, red.id, "Sol Red AT", X + 30, AZ, "at_gun", "at_gun", "light_infantry", "light_infantry");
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
            if (w.nationOf(p.getUUID()) == null) dev.octocraft.world.TerritoryService.createNation(p, "Mot Blue", 0x3B6FD9, "central_european");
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
            red.culture = "central_european";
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

    // ---------------------------------------------------------------- paradrop: transports drop a division; the men come down under canopies

    private static List<Step> paraSteps() {
        List<Step> st = new ArrayList<>();
        final BlockPos at = new BlockPos(500000, 0, 0);
        final double DX = at.getX() + 220, DZ = at.getZ();
        int[] seen = {0, 0, 0, 0};                                 // most men under canopies at once, men shown, landed, hurt
        java.util.UUID[] para = new java.util.UUID[1];
        st.add(step(0, (mc, s) -> s.execute(() -> {
            ServerPlayer p = player(s);
            var w = dev.octocraft.world.OctoWorldData.get(s).state;
            if (w.nationOf(p.getUUID()) == null) dev.octocraft.world.TerritoryService.createNation(p, "Skyland", 0x5E7A3A, "anglo_american");
            TownRecord t = testCity(s, at, "Jumpfield", false, "airfield", "workers_housing");
            TownState ts = TownData.get(s).state(t.id());
            ts.stockpile.merge("octocraft:transport_aircraft", 6, Integer::sum);
            ts.stockpile.merge("octocraft:fuel", 3000, Integer::sum);
            TownService.recompute(ts);
            command(s, "forceload add " + (int) (DX - 80) + " " + (int) (DZ - 80) + " " + (int) (DX + 80) + " " + (int) (DZ + 80));
        })));
        st.add(step(60, (mc, s) -> s.execute(() -> {
            ServerPlayer p = player(s);
            var w = dev.octocraft.world.OctoWorldData.get(s).state;
            var n = w.nationOf(p.getUUID());
            log("paradrop: transports " + dev.octocraft.war.air.AirWar.create(s, w, n, ""));
            var pd = fieldDiv(s, n.id, "101st Airborne", at.getX() + 20, at.getZ() + 30, "paratroopers", "paratroopers", "paratroopers",
                    "paratroopers", "+hq");
            para[0] = pd.id;
            log("paradrop: airborne " + dev.octocraft.war.air.AirWar.airborne(pd) + ", " + pd.men + " men; order -> "
                    + dev.octocraft.war.air.AirWar.airdrop(s, w, n, List.of(pd.id.toString()), List.of(DX, DZ)));
            log("paradrop: embarked '" + pd.embarked + "'");
            // watch over the drop zone, hovering
            p.getAbilities().flying = true;
            p.onUpdateAbilities();
            int g = s.overworld().getHeight(Heightmap.Types.MOTION_BLOCKING, (int) DX, (int) DZ);
            p.teleportTo(s.overworld(), DX - 45, g + 18, DZ - 45, -45, -8);
        })));
        for (int t = 80; t <= 2400; t += 20) {
            final int tt = t;
            st.add(step(t, (mc, s) -> s.execute(() -> {
                var w = dev.octocraft.world.OctoWorldData.get(s).state;
                var d = w.divisions.stream().filter(x -> x.id.equals(para[0])).findFirst().orElse(null);
                int men = 0, chutes = 0, down = 0, hurt = 0;
                double maxH = 0;
                for (var e : s.overworld().getAllEntities())
                    if (e instanceof dev.octocraft.war.SoldierEntity se && se.isAlive() && para[0].equals(se.division())) {
                        men++;
                        if (se.chute()) {
                            chutes++;
                            maxH = Math.max(maxH, se.getY() - s.overworld().getHeight(Heightmap.Types.MOTION_BLOCKING, (int) se.getX(), (int) se.getZ()));
                        } else if (se.onGround()) down++;
                        if (se.getHealth() < se.getMaxHealth()) hurt++;
                    }
                if (seen[0] == 0 && chutes > 0 && d != null) {           // the first canopies open: the camera goes to them
                    ServerPlayer p = player(s);
                    int g = s.overworld().getHeight(Heightmap.Types.MOTION_BLOCKING, (int) d.x, (int) d.z);
                    double cx = d.x - 30, cz = d.z - 30;
                    float yaw = (float) Math.toDegrees(Math.atan2(-(d.x - cx), d.z - cz));
                    p.teleportTo(s.overworld(), cx, g + 10, cz, yaw, -32);
                }
                seen[0] = Math.max(seen[0], chutes);
                seen[1] = Math.max(seen[1], men);
                seen[2] = down;
                seen[3] = Math.max(seen[3], hurt);
                if (tt % 100 == 0 || chutes > 0) {
                    StringBuilder b = new StringBuilder(String.format("paradrop: %d s: ", (tt - 60) / 20));
                    for (var wg : w.wings) if (wg.cls == dev.octocraft.war.air.AirClass.TRANSPORT)
                        b.append(String.format("[%s %d/%d %s/%s at %.0f,%.0f cargo %d] ", wg.name, wg.planes, wg.loaded, wg.mission, wg.status, wg.x, wg.z, wg.cargo.size()));
                    b.append(d == null ? "division gone" : String.format("%s at %.0f,%.0f %s embarked '%s' org %.0f", d.name, d.x, d.z, d.status, d.embarked, d.org));
                    b.append(String.format(" | men %d: under canopies %d (highest %.0f up), down %d, hurt %d", men, chutes, maxH, down, hurt));
                    log(b.toString());
                }
            })));
        }
        int[] shots = {0, -999};                                    // pictures while men are in the air: three, 3 s apart
        for (int t = 90; t <= 2400; t += 20) {
            final int tt = t;
            st.add(step(t, (mc, s) -> {
                if (seen[0] > 0 && seen[2] < seen[1] && shots[0] < 3 && tt - shots[1] >= 60) {
                    shot(mc, "oc_para_" + shots[0]++);
                    shots[1] = tt;
                }
            }));
        }
        st.add(step(2410, (mc, s) -> s.execute(() -> {
            var w = dev.octocraft.world.OctoWorldData.get(s).state;
            var d = w.divisions.stream().filter(x -> x.id.equals(para[0])).findFirst().orElse(null);
            boolean ok = d != null && d.embarked.isEmpty() && Math.hypot(d.x - DX, d.z - DZ) < 200 && seen[0] > 0 && seen[2] >= seen[1] * 0.9 && seen[3] == 0;
            pass("paradrop", ok, "dropped: division " + (d == null ? "gone" : String.format("at %.0f,%.0f (%.0f from the point)", d.x, d.z, Math.hypot(d.x - DX, d.z - DZ)))
                    + ", up to " + seen[0] + " men under canopies at once, " + seen[2] + " of " + seen[1] + " down at the end, " + seen[3] + " hurt");
        })));
        return st;
    }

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
            command(s, "gamemode creative");
            command(s, "time set noon");
            command(s, "gamerule doDaylightCycle false");
            command(s, "forceload add " + (int) (X - 220) + " " + (int) (Z - 90) + " " + (int) (X + 120) + " " + (int) (Z + 90));
            player(s).teleportTo(s.overworld(), X - 30, -45, Z - 55, -10, 22);
        })));
        st.add(step(40, (mc, s) -> s.execute(() -> {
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
            if (w.nationOf(p.getUUID()) == null) dev.octocraft.world.TerritoryService.createNation(p, "Blueland", 0x3B6FD9, "anglo_american");
            var blue = w.nationOf(p.getUUID());
            var LS = dev.octocraft.war.navy.ShipClass.LANDING;
            var lands = navyFleet(s, blue.id, "Force O", X - 60, Z, LS, LS, dev.octocraft.war.navy.ShipClass.DESTROYER);
            var d = fieldDiv(s, blue.id, "1st Marines", X - 62, Z, "marines", "marines", "marines", "marines", "light_infantry", "light_infantry",
                    "light_tank", "light_tank", "+hq");
            beachDiv = d.id;
            if (variant.equals("opposed")) {                        // the defenders: a company dug in on the dunes
                var red = new dev.octocraft.world.Nation(java.util.UUID.randomUUID(), "Coastland", 0xC03030, java.util.UUID.randomUUID());
                red.culture = "central_european";
                w.nations.put(red.id, red);
                w.setRelation(blue.id, red.id, dev.octocraft.world.Relation.WAR);
                var def = fieldDiv(s, red.id, "Kuestenwache", X + 45, Z, "light_infantry", "light_infantry", "mg_team");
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
            boolean craft = BEACH.entrySet().stream().anyMatch(e -> e.getValue()[1] > 0);   // men rode the craft at some point
            int tanksAshore = 0;
            for (var e : s.overworld().getAllEntities())
                if (e instanceof dev.octocraft.vehicle.VehicleEntity v && !v.isRemoved() && v.model().startsWith("ltank") && v.getX() > X + 2) tanksAshore++;
            int craftLeft = 0;
            for (var e : s.overworld().getAllEntities())
                if (e instanceof dev.octocraft.vehicle.VehicleEntity v && !v.isRemoved() && v.beachCraft()) craftLeft++;
            boolean ok;
            String extra = ", craft left " + craftLeft;
            if (variant.equals("cliff")) {                          // no beach: the landing gives up in time, nobody left aboard or adrift
                ok = d != null && !d.afloat() && d.embarked.isEmpty() && craft && last[1] == 0 && craftLeft == 0
                        && tanksAshore == 0 && last[2] >= Math.max(1, last[0] * 0.8);   // men climb up; tanks can't
            } else if (variant.equals("opposed")) {                 // a fight on the beach: both sides take losses, the landing completes
                var def = w.divisions.stream().filter(x -> x.id.equals(foe[0])).findFirst().orElse(null);
                int defLost = start[0] - (def == null ? 0 : def.men), ownLost = d == null ? start[1] : start[1] - d.men;
                extra += ", defenders lost " + defLost + " of " + start[0] + ", attackers lost " + ownLost + " of " + start[1];
                ok = d != null && !d.afloat() && d.embarked.isEmpty() && craft && defLost > 0 && craftLeft == 0;
            } else ok = d != null && !d.afloat() && d.embarked.isEmpty() && craft && last[2] >= Math.max(1, last[0] * 0.8) && tanksAshore > 0
                    && craftLeft == 0;
            pass(name, ok, "ashore: division " + (d == null ? "gone" : d.status + " afloat " + d.afloat()) + ", men " + last[2] + " of " + last[0]
                    + " on the sand, rode the craft " + craft + ", light tanks ashore " + tanksAshore + extra);
            dev.octocraft.war.navy.Fleets.TEST_COAST = Double.NaN;
        })));
        return st;
    }

    // ---------------------------------------------------------------- laws: every modifier reaches its system; the treasury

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
            BlockPos at = new BlockPos(420000, 0, 0);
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
            n.laws.put("government", "communist_state");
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
            List<String> inf = new ArrayList<>(java.util.Collections.nCopies(20, ""));
            for (int i = 0; i < 3; i++) inf.set(i, "light_infantry");
            dev.octocraft.war.ArmyService.handle(p, dev.octocraft.war.ArmyService.Op.SAVE_TEMPLATE, "", "Law Rifles", inf);
            var tpl = w.templates.stream().filter(x -> x.name.equals("Law Rifles")).findFirst().orElseThrow();
            tpl.stats().equipment.forEach((k, c) -> ts.stockpile.merge(k, c * 4, Integer::sum));
            ts.population = 300;
            TownService.recompute(ts);
            int men = tpl.stats().men;
            w.divisions.removeIf(d -> d.nation.equals(n.id) && d.home.equals(t.id()));
            n.laws.put("conscription", "disarmed");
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

    private static List<Step> oilSteps() {
        List<Step> st = new ArrayList<>();
        java.util.UUID[] town = new java.util.UUID[1];
        BlockPos[] at = new BlockPos[1];
        int[] fuel0 = new int[1];
        st.add(step(0, (mc, s) -> s.execute(() -> {
            var baku = dev.octocraft.town.Deposits.DEFS.side(false).get("oil").deposits().stream()
                    .filter(d -> d.name().equals("Baku")).findFirst().orElseThrow();
            at[0] = new BlockPos((int) baku.x(), -60, (int) baku.z());
            command(s, "gamemode creative");
            command(s, "time set noon");
            player(s).teleportTo(s.overworld(), at[0].getX() - 30, -45, at[0].getZ() - 30, -45, 25);
            log("oil: Baku field at " + at[0] + " richness " + dev.octocraft.town.Deposits.richness("oil", at[0].getX(), at[0].getZ(), false));
        })));
        st.add(step(80, (mc, s) -> s.execute(() -> {
            TownRecord t = testCity(s, at[0], "Bakuville", false, "oil_well", "oil_well", "oil_refinery", "power_station",
                    "workers_housing", "workers_housing", "workers_housing");
            town[0] = t.id();
            TownState ts = TownData.get(s).state(t.id());
            ts.population = 30;
            ts.stockpile.clear();                                // room for the wells' crude (a test city starts overfull)
            ts.stockpile.put("minecraft:coal", 300);
            ts.stockpile.put("minecraft:bread", 300);
            fuel0[0] = ts.stockpile.getOrDefault("octocraft:fuel", 0);
            TownService.recompute(ts);
        })));
        for (int t = 400; t <= 2800; t += 400) {
            final int tt = t;
            st.add(step(t, (mc, s) -> s.execute(() -> {
                TownState ts = TownData.get(s).state(town[0]);
                StringBuilder b = new StringBuilder("oil: " + tt / 20 + " s crude " + ts.stockpile.getOrDefault("octocraft:crude_oil", 0)
                        + " fuel " + ts.stockpile.getOrDefault("octocraft:fuel", 0) + " (from " + fuel0[0] + ")");
                for (PlacedBuilding b2 : ts.buildings)
                    if (b2.type.getPath().matches("oil_well|oil_refinery|power_station")) b.append(" | ").append(b2.type.getPath()).append(": ")
                            .append(b2.status).append(" in ").append(b2.inBin).append(" out ").append(b2.outBin);
                b.append(" | trips ").append(ts.trips.stream().map(x -> x.kind + ":" + x.what + "x" + x.count).toList())
                        .append(" haulers ").append(ts.workers(dev.octocraft.town.Hauling.JOB));
                log(b.toString());
                if (tt == 2800) {
                    int made = ts.stockpile.getOrDefault("octocraft:fuel", 0) - fuel0[0];
                    for (PlacedBuilding b2 : ts.buildings) made += b2.outBin.getOrDefault("octocraft:fuel", 0);
                    pass("oil", made > 0, "the refinery made " + made + " fuel (stockpile and its bin) from the wells' crude");
                }
            })));
        }
        st.add(step(2810, (mc, s) -> shot(mc, "oc_oil")));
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
            } else if (v.model().startsWith("truck_")) lorries++;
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
            if (w.nationOf(p.getUUID()) == null) dev.octocraft.world.TerritoryService.createNation(p, "Tow Blue", 0x3B6FD9, "central_european");
            var blue = w.nationOf(p.getUUID());
            var d = fieldDiv(s, blue.id, "Tow Blue Inf", X, Z, "light_infantry", "light_infantry", "artillery", "artillery", "at_gun");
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

    // ---------------------------------------------------------------- remote: an airfield and depot out in the country, stocked by lorry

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
        if (t != null) b.append(" | town ").append(stock(s, "Fernstadt", "fuel", "aerial_bombs", "small_arms_ammo", "artillery_shells"))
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
            dev.octocraft.world.TerritoryService.createNation(p, "Remote Test", 0x557733, "central_european");
            foundTestTown(s, at, "central_european", "Fernstadt");
            TownRecord town = townNamed(s, "Fernstadt");
            OctoWorld.get(s).setTier(s, town, dev.octocraft.world.SettlementTier.CITY);
            town = townNamed(s, "Fernstadt");
            TownData.get(s).state(town.id()).tier = town.tier();
            var w = dev.octocraft.world.OctoWorldData.get(s).state;
            var n = w.nationOf(p.getUUID());
            // the nation's land out where the field sites go
            for (int cx = (RX >> 4) - 8; cx <= (RX >> 4) + 8; cx++)
                for (int cz = (RZ >> 4) - 8; cz <= (RZ >> 4) + 8; cz++) w.claims.putIfAbsent(net.minecraft.world.level.ChunkPos.asLong(cx, cz), n.id);
            log("remote: motor pool " + placeAnywhere(s, town, "motor_pool") + " airfield " + placeAt(s, town, "airfield", RX, RZ - 40)
                    + " depot " + placeAt(s, town, "supply_depot", RX, RZ + 60));
            command(s, "octocraft town finish");
            TownState ts = TownData.get(s).state(town.id());
            for (String[] e : new String[][]{{"fuel", "900"}, {"aerial_bombs", "120"}, {"small_arms_ammo", "300"}, {"artillery_shells", "200"},
                    {"ap_shells", "100"}})
                ts.stockpile.put("octocraft:" + e[0], Integer.parseInt(e[1]));
            ts.stockpile.put("minecraft:bread", 200);
            p.teleportTo(s.overworld(), RX - 30, 90, RZ - 60, -30, 30);
        })));
        st.add(step(60, (mc, s) -> s.execute(() -> {
            remoteLog(s, "placed");
            // the owner raises the far airfield's fuel level and drops its bombs to nothing
            for (var r : dev.octocraft.logistics.Sites.remotes(s, null)) {
                if (!r.airfield()) continue;
                log("remote: levels before " + dev.octocraft.logistics.Sites.targets(r));
                var e1 = dev.octocraft.town.TownService.setSiteLevel(player(s), r.town().id(), r.b().id, "octocraft:fuel", 400);
                var e2 = dev.octocraft.town.TownService.setSiteLevel(player(s), r.town().id(), r.b().id, "octocraft:aerial_bombs", 0);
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
            var d = fieldDiv(s, w.nationOf(player(s).getUUID()).id, "Remote Inf", RX + 40, RZ + 60, "light_infantry", "light_infantry", "mg_team");
            d.supply = 0.3;
            remoteDiv = d.id;
        })));
        for (int t = 3900; t <= 4500; t += 200) {
            final int tt = t;
            st.add(step(t, (mc, s) -> s.execute(() -> remoteLog(s, "division " + (tt - 3810) / 20 + " s"))));
        }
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
        long live = level.getEntitiesOfClass(dev.octocraft.war.GrenadeEntity.class, new net.minecraft.world.phys.AABB(X - 100, -70, Z - 100, X + 100, 0, Z + 100)).size();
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
            if (w.nationOf(p.getUUID()) == null) dev.octocraft.world.TerritoryService.createNation(p, "House Blue", 0x3B6FD9, "anglo_american");
            var blue = w.nationOf(p.getUUID());
            var red = new dev.octocraft.world.Nation(java.util.UUID.randomUUID(), "House Red", 0xC03030, java.util.UUID.randomUUID());
            red.culture = "central_european";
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

    private static void dogLog(MinecraftServer s, String when) {
        var w = dev.octocraft.world.OctoWorldData.get(s).state;
        StringBuilder b = new StringBuilder("dogfight: " + when + ":");
        for (var g : w.wings) b.append(String.format(" {%s %s planes %d dmg %.2f}", g.name, g.status, g.planes, g.damage));
        int air = 0, wrecked = 0;
        for (var e : s.overworld().getAllEntities())
            if (e instanceof dev.octocraft.vehicle.VehicleEntity v && dev.octocraft.vehicle.VehicleSizes.aircraft(v.model())) {
                if (v.wrecked()) { wrecked++; continue; }
                air++;
                b.append(String.format(" [%s %.0f,%.0f,%.0f]", v.model(), v.getX(), v.getY(), v.getZ()));
            }
        int men = 0, vehicles = 0;
        for (var e : s.overworld().getAllEntities()) {
            if (e instanceof dev.octocraft.war.SoldierEntity se && se.isAlive()) men++;
            if (e instanceof dev.octocraft.vehicle.VehicleEntity v && !v.wrecked() && !dev.octocraft.vehicle.VehicleSizes.aircraft(v.model())) vehicles++;
        }
        double lowY = 999, highY = -999;
        for (var e : s.overworld().getAllEntities())
            if (e instanceof dev.octocraft.vehicle.VehicleEntity v && v.wrecked() && dev.octocraft.vehicle.VehicleSizes.aircraft(v.model())) {
                lowY = Math.min(lowY, v.getY());
                highY = Math.max(highY, v.getY());
            }
        if (wrecked > 0) b.append(String.format(" | wrecks y %.0f..%.0f", lowY, highY));
        for (var e : s.overworld().getAllEntities())
            if (e instanceof dev.octocraft.vehicle.VehicleEntity v && v.wrecked() && v.getY() > -55)
                b.append(String.format(" (aloft %.0f,%.0f,%.0f puppet %s ticking %s from player %.0f)", v.getX(), v.getY(), v.getZ(), v.puppet,
                        s.overworld().isPositionEntityTicking(v.blockPosition()), v.distanceTo(player(s))));
        b.append(" | flying ").append(air).append(" wrecked ").append(wrecked).append(" | ground: men ").append(men).append(" vehicles ").append(vehicles);
        log(b.toString());
    }

    private static List<Step> dogfightSteps() {
        List<Step> st = new ArrayList<>();
        double X = 170000, Z = 170000;
        st.add(step(0, (mc, s) -> s.execute(() -> {
            command(s, "gamemode creative");
            command(s, "time set noon");
            ServerPlayer p = player(s);
            var w = dev.octocraft.world.OctoWorldData.get(s).state;
            if (w.nationOf(p.getUUID()) == null) dev.octocraft.world.TerritoryService.createNation(p, "Sky Blue", 0x3B6FD9, "anglo_american");
            var blue = w.nationOf(p.getUUID());
            var red = new dev.octocraft.world.Nation(java.util.UUID.randomUUID(), "Sky Red", 0xC03030, java.util.UUID.randomUUID());
            red.culture = "central_european";
            w.nations.put(red.id, red);
            w.setRelation(blue.id, red.id, dev.octocraft.world.Relation.WAR);
            p.teleportTo(s.overworld(), X - 40, -45, Z + 40, -30, -20);
            // carriers far off as the wings' bases (a field, not a town, is all a wing needs)
            var bcv = navyFleet(s, blue.id, "Blue CV", X - 2000, Z, dev.octocraft.war.navy.ShipClass.CARRIER);
            var rcv = navyFleet(s, red.id, "Red CV", X + 2000, Z, dev.octocraft.war.navy.ShipClass.CARRIER);
            long now = s.overworld().getGameTime();
            Object[][] wings = {{blue.id, "Blue Fighters", dev.octocraft.war.air.AirClass.FIGHTER, dev.octocraft.war.air.Wing.Mission.AIR_SUPERIORITY, bcv.id, -150.0},
                    {red.id, "Red Fighters", dev.octocraft.war.air.AirClass.FIGHTER, dev.octocraft.war.air.Wing.Mission.AIR_SUPERIORITY, rcv.id, 150.0},
                    {red.id, "Red Stukas", dev.octocraft.war.air.AirClass.CAS, dev.octocraft.war.air.Wing.Mission.CLOSE_AIR_SUPPORT, rcv.id, 0.0}};
            for (Object[] o : wings) {
                var g = new dev.octocraft.war.air.Wing(java.util.UUID.randomUUID(), (java.util.UUID) o[0], (String) o[1],
                        (dev.octocraft.war.air.AirClass) o[2], 12);
                g.mission = (dev.octocraft.war.air.Wing.Mission) o[3];
                g.base = (java.util.UUID) o[4];
                g.status = dev.octocraft.war.air.Wing.Status.ON_STATION;
                g.until = now + 100000;
                g.ax = X + (double) o[5];
                g.az = Z + 120;
                g.radius = 200;
                g.x = g.ax;
                g.z = g.az;
                w.wings.add(g);
            }
            // the Stukas' quarry: a blue division in the field under them
            fieldDiv(s, blue.id, "Blue Armour", X, Z + 120, "medium_tank", "medium_tank", "infantry", "infantry");
        })));
        for (int t = 100; t <= 2500; t += 100) {
            final int tt = t;
            st.add(step(t, (mc, s) -> s.execute(() -> dogLog(s, tt / 20 + " s"))));
        }
        st.add(step(2550, (mc, s) -> s.execute(() -> {          // clearing the field: a player breaks up the wrecks
            ServerPlayer p = player(s);
            command(s, "gamemode survival");
            int before = 0, after = 0, blows = 0;
            var wrecks = new ArrayList<dev.octocraft.vehicle.VehicleEntity>();
            for (var e : s.overworld().getAllEntities())
                if (e instanceof dev.octocraft.vehicle.VehicleEntity v && v.wrecked()) wrecks.add(v);
            before = wrecks.size();
            for (int i = 0; i < Math.min(3, wrecks.size()); i++)
                for (int k = 0; k < 20 && !wrecks.get(i).isRemoved(); k++) {
                    wrecks.get(i).hurt(s.overworld().damageSources().playerAttack(p), 7);
                    blows++;
                }
            for (var e : s.overworld().getAllEntities()) if (e instanceof dev.octocraft.vehicle.VehicleEntity v && v.wrecked()) after++;
            int steel = 0;
            for (var e : s.overworld().getAllEntities())
                if (e instanceof net.minecraft.world.entity.item.ItemEntity it && it.getItem().is(dev.octocraft.registry.ModItems.STEEL_INGOT.get())) steel += it.getItem().getCount();
            log("dogfight: salvage: wrecks " + before + " -> " + after + " in " + blows + " blows, steel on the ground " + steel);
            command(s, "gamemode creative");
        })));
        st.add(step(420, (mc, s) -> shot(mc, "oc_dogfight_1")));
        st.add(step(700, (mc, s) -> shot(mc, "oc_dogfight_2")));
        st.add(step(1100, (mc, s) -> shot(mc, "oc_dogfight_3")));
        return st;
    }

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
            if (w.nationOf(p.getUUID()) == null) dev.octocraft.world.TerritoryService.createNation(p, "Coal Blue", 0x3B6FD9, "anglo_american");
            foundTestTown(s, new BlockPos(X, 0, Z), "anglo_american", "Coalport");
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
                    dev.octocraft.war.navy.ShipClass.DESTROYER, dev.octocraft.war.navy.ShipClass.DESTROYER,
                    dev.octocraft.war.navy.ShipClass.CRUISER, dev.octocraft.war.navy.ShipClass.LANDING);
            f.home = town.id();
            f.mission = dev.octocraft.war.navy.Fleet.Mission.HOLD;
            f.status = dev.octocraft.war.navy.Fleet.Status.IN_PORT;
            for (var sh : f.ships) sh.coal = 0;
            coalLog(s, "formed");
            // a fleet lying stopped without coal, and landing ships with coal in their holds sent alongside
            var dead = navyFleet(s, w.nationOf(p.getUUID()).id, "Stranded", X - 900, Z + 400, dev.octocraft.war.navy.ShipClass.DESTROYER);
            dead.home = town.id();
            dead.ships.getFirst().coal = 0;
            dead.mission = dev.octocraft.war.navy.Fleet.Mission.RETURN;
            var oiler = navyFleet(s, w.nationOf(p.getUUID()).id, "Coal Train", X - 700, Z + 400, dev.octocraft.war.navy.ShipClass.LANDING, dev.octocraft.war.navy.ShipClass.LANDING);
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
        foundTestTown(s, at, "anglo_american", name);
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

    private static java.util.UUID cvFleet, cvCas, cvFighter, cvBomber;
    private static int cvFuel, cvBombs;

    private static String wingLine(MinecraftServer s, dev.octocraft.war.air.Wing wg) {
        var cv = dev.octocraft.war.air.AirWar.carrier(s, wg.base);
        String base = cv != null ? "carrier " + cv.name : OctoWorld.get(s).town(wg.base).map(TownRecord::name).orElse(String.valueOf(wg.base));
        return String.format("[%s %s x%d base %s %s/%s at %.0f,%.0f]", wg.name, wg.cls, wg.planes, base, wg.mission, wg.status, wg.x, wg.z);
    }

    private static dev.octocraft.war.air.Wing wing(MinecraftServer s, java.util.UUID id) {
        for (var wg : dev.octocraft.world.OctoWorldData.get(s).state.wings) if (wg.id.equals(id)) return wg;
        return null;
    }

    private static dev.octocraft.war.navy.Fleet fleet(MinecraftServer s, java.util.UUID id) {
        for (var f : dev.octocraft.world.OctoWorldData.get(s).state.fleets) if (f.id.equals(id)) return f;
        return null;
    }

    private static void carrierLog(MinecraftServer s, String when) {
        var w = dev.octocraft.world.OctoWorldData.get(s).state;
        StringBuilder b = new StringBuilder("carrier: " + when + ":");
        var f = fleet(s, cvFleet);
        if (f != null) b.append(String.format(" {%s at %.0f,%.0f %s/%s ships %d stores %s}", f.name, f.x, f.z, f.mission, f.status, f.ships.size(), f.stores));
        for (var wg : w.wings) b.append(' ').append(wingLine(s, wg));
        log(b.toString());
    }

    /**
     * a carrier fleet in a port town; attack, fighter and bomber wings at an airfield town. The attack and fighter
     * wings transfer aboard (the bombers are refused), she fills her stores in port and sails, the attack wing flies
     * a sortie from her on her stores, then she is sunk: the attack wing in the air makes for the airfield, the
     * fighters parked aboard go down with her.
     */
    private static List<Step> carrierSteps() {
        List<Step> st = new ArrayList<>();
        int X = 210000, Z = 210000;
        String T = "carrier";
        st.add(step(0, (mc, s) -> s.execute(() -> {
            ServerPlayer p = player(s);
            var w = dev.octocraft.world.OctoWorldData.get(s).state;
            if (w.nationOf(p.getUUID()) == null) dev.octocraft.world.TerritoryService.createNation(p, "Carrier Blue", 0x3B6FD9, "anglo_american");
            TownRecord port = testCity(s, new BlockPos(X, 0, Z), "Kriegshafen", true, "port");
            TownState ts = TownData.get(s).state(port.id());
            ts.stockpile.merge("octocraft:fuel", 2000, Integer::sum);
            ts.stockpile.merge("octocraft:aerial_bombs", 1000, Integer::sum);
            log("carrier: port terminal " + dev.octocraft.logistics.LogisticsService.terminal(ts, Octocraft.id("port")));
            dev.octocraft.war.navy.Fleets.TEST_COAST = X + 300;
        })));
        st.add(step(60, (mc, s) -> s.execute(() -> {
            TownRecord air = testCity(s, new BlockPos(X, 0, Z + 500), "Fliegerdorf", false, "airfield");
            TownState ts = TownData.get(s).state(air.id());
            for (String[] e : new String[][] {{"fighter", "12"}, {"attack_aircraft", "12"}, {"bomber", "6"}, {"fuel", "1000"}, {"aerial_bombs", "200"}})
                ts.stockpile.merge("octocraft:" + e[0], Integer.parseInt(e[1]), Integer::sum);
            TownService.recompute(ts);
            log("carrier: airfield terminal " + dev.octocraft.logistics.LogisticsService.terminal(ts, Octocraft.id("airfield")));
        })));
        st.add(step(120, (mc, s) -> s.execute(() -> {
            ServerPlayer p = player(s);
            var w = dev.octocraft.world.OctoWorldData.get(s).state;
            var blue = w.nationOf(p.getUUID());
            TownRecord port = townNamed(s, "Kriegshafen");
            BlockPos q = dev.octocraft.logistics.LogisticsService.terminal(TownData.get(s).state(port.id()), Octocraft.id("port"));
            if (q == null) { pass(T, false, "Kriegshafen has no port"); return; }
            var cv = navyFleet(s, blue.id, "Carrier Fleet", q.getX() + 0.5, q.getZ() + 0.5,
                    dev.octocraft.war.navy.ShipClass.CARRIER, dev.octocraft.war.navy.ShipClass.DESTROYER);
            cv.home = port.id();
            cv.mission = dev.octocraft.war.navy.Fleet.Mission.HOLD;
            cv.status = dev.octocraft.war.navy.Fleet.Status.IN_PORT;
            cvFleet = cv.id;
            log("carrier: wings " + dev.octocraft.war.air.AirWar.create(s, w, blue, ""));
            for (var wg : w.wings) {
                if (!wg.nation.equals(blue.id)) continue;
                switch (wg.cls) {
                    case CAS -> cvCas = wg.id;
                    case FIGHTER -> cvFighter = wg.id;
                    case BOMBER -> cvBomber = wg.id;
                    default -> {}
                }
            }
            // transfer: the point is the carrier; the nearest base to it is she
            for (var id : List.of(cvCas, cvFighter, cvBomber))
                log("carrier: transfer order " + wing(s, id).name + " -> " + dev.octocraft.war.air.AirWar.mission(s, List.of(wing(s, id)),
                        List.of(cv.x, cv.z), "TRANSFER"));
            carrierLog(s, "ordered");
        })));
        for (int t = 200; t <= 3800; t += 100) {
            final int tt = t;
            st.add(step(t, (mc, s) -> s.execute(() -> carrierLog(s, (tt - 120) / 20 + " s"))));
        }
        st.add(step(1450, (mc, s) -> s.execute(() -> {
            var cv = fleet(s, cvFleet);
            var cas = wing(s, cvCas);
            var fi = wing(s, cvFighter);
            var bo = wing(s, cvBomber);
            pass(T, cas != null && cvFleet.equals(cas.base) && cas.status == dev.octocraft.war.air.Wing.Status.GROUNDED, "attack wing aboard: " + wingLine(s, cas));
            pass(T, fi != null && cvFleet.equals(fi.base) && fi.status == dev.octocraft.war.air.Wing.Status.GROUNDED, "fighter wing aboard: " + wingLine(s, fi));
            pass(T, bo != null && !cvFleet.equals(bo.base) && bo.mission == dev.octocraft.war.air.Wing.Mission.STANDBY, "heavy bombers refused: " + wingLine(s, bo));
            int fuel = cv.stores.getOrDefault(dev.octocraft.vehicle.Supply.FUEL, 0), bombs = cv.stores.getOrDefault("octocraft:aerial_bombs", 0);
            pass(T, fuel == dev.octocraft.war.navy.Fleets.CARRIER_FUEL && bombs == dev.octocraft.war.navy.Fleets.CARRIER_BOMBS,
                    "stores filled in port: fuel " + fuel + " bombs " + bombs + " | port " + stock(s, "Kriegshafen", "fuel", "aerial_bombs"));
            dev.octocraft.war.navy.Fleets.command(player(s), dev.octocraft.war.navy.Fleets.Op.MISSION.ordinal(), List.of(cv.id.toString()),
                    List.of((double) X - 350, (double) Z), "MOVE", false);
        })));
        st.add(step(2500, (mc, s) -> s.execute(() -> {
            var w = dev.octocraft.world.OctoWorldData.get(s).state;
            var cv = fleet(s, cvFleet);
            var cas = wing(s, cvCas);
            var fi = wing(s, cvFighter);
            pass(T, cv.x < X - 250, String.format("fleet at sea at %.0f,%.0f %s", cv.x, cv.z, cv.status));
            pass(T, Math.hypot(cas.x - cv.x, cas.z - cv.z) < 1 && Math.hypot(fi.x - cv.x, fi.z - cv.z) < 1, "wings aboard ride with her: "
                    + wingLine(s, cas) + " " + wingLine(s, fi));
            String msg = dev.octocraft.war.air.AirWar.disband(s, w, List.of(fi));
            pass(T, msg != null && wing(s, cvFighter) != null, "stand-down refused at sea: " + msg);
            cvFuel = cv.stores.getOrDefault(dev.octocraft.vehicle.Supply.FUEL, 0);
            cvBombs = cv.stores.getOrDefault("octocraft:aerial_bombs", 0);
            log("carrier: attack order -> " + dev.octocraft.war.air.AirWar.mission(s, List.of(cas), List.of(cv.x - 150, cv.z, 150.0), "CLOSE_AIR_SUPPORT"));
        })));
        st.add(step(2560, (mc, s) -> s.execute(() -> {
            var cv = fleet(s, cvFleet);
            var cas = wing(s, cvCas);
            int fuel = cv.stores.getOrDefault(dev.octocraft.vehicle.Supply.FUEL, 0), bombs = cv.stores.getOrDefault("octocraft:aerial_bombs", 0);
            pass(T, cas.airborne() && fuel == cvFuel - cas.planes * cas.cls.fuel && bombs == cvBombs - cas.planes * cas.cls.bombs,
                    "sortie from the carrier on her stores: fuel " + cvFuel + " -> " + fuel + ", bombs " + cvBombs + " -> " + bombs + " " + wingLine(s, cas)
                            + " | airfield " + stock(s, "Fliegerdorf", "fuel", "aerial_bombs"));
        })));
        st.add(step(2800, (mc, s) -> s.execute(() -> {
            var cv = fleet(s, cvFleet);
            carrierLog(s, "before the sinking");
            cv.ships.removeIf(x -> x.cls == dev.octocraft.war.navy.ShipClass.CARRIER);       // torpedoed
            log("carrier: the carrier is sunk; " + cv.ships.size() + " ship(s) left in " + cv.name);
        })));
        st.add(step(2860, (mc, s) -> s.execute(() -> {
            var cas = wing(s, cvCas);
            var fi = wing(s, cvFighter);
            TownRecord air = townNamed(s, "Fliegerdorf");
            pass(T, fi == null || fi.planes <= 0, "fighters parked aboard went down with her: " + (fi == null ? "gone" : wingLine(s, fi)));
            pass(T, cas != null && air.id().equals(cas.base) && cas.status == dev.octocraft.war.air.Wing.Status.RETURNING,
                    "attack wing in the air diverts to Fliegerdorf: " + (cas == null ? "gone" : wingLine(s, cas)));
        })));
        st.add(step(3800, (mc, s) -> s.execute(() -> {
            var cas = wing(s, cvCas);
            TownRecord air = townNamed(s, "Fliegerdorf");
            pass(T, cas != null && air.id().equals(cas.base) && !cas.airborne(), "attack wing landed at Fliegerdorf: " + (cas == null ? "gone" : wingLine(s, cas)));
            dev.octocraft.war.navy.Fleets.TEST_COAST = Double.NaN;
        })));
        return st;
    }

    private static java.util.UUID bkRed, bkHome;

    private static String bkLines(MinecraftServer s) {
        var w = dev.octocraft.world.OctoWorldData.get(s).state;
        StringBuilder b = new StringBuilder();
        for (var l : w.supplyLines) b.append(" [line ").append(l.id).append(' ').append(l.item).append(": ").append(l.status).append(']');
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
        int X = 230000, Z = 230000;
        String T = "blockade";
        st.add(step(0, (mc, s) -> s.execute(() -> {
            ServerPlayer p = player(s);
            var w = dev.octocraft.world.OctoWorldData.get(s).state;
            if (w.nationOf(p.getUUID()) == null) dev.octocraft.world.TerritoryService.createNation(p, "Blockade Blue", 0x3B6FD9, "anglo_american");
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
            var rf = navyFleet(s, red.id, "Red Blockade", qn.getX() - 150, qn.getZ(), dev.octocraft.war.navy.ShipClass.CRUISER,
                    dev.octocraft.war.navy.ShipClass.DESTROYER);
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
            var hf = navyFleet(s, w.nationOf(player(s).getUUID()).id, "Home Fleet", qn.getX(), qn.getZ(), dev.octocraft.war.navy.ShipClass.BATTLESHIP,
                    dev.octocraft.war.navy.ShipClass.CRUISER);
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
            if (w.nationOf(p.getUUID()) == null) dev.octocraft.world.TerritoryService.createNation(p, "Path Blue", 0x3B6FD9, "central_european");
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

    private static String kitTown(MinecraftServer s) { return townNamed(s, "Depotburg") != null ? "Depotburg" : "Parkstadt"; }

    private static void shot(Minecraft mc, String name) {
        Screenshot.grab(mc.gameDirectory, name + ".png", mc.getMainRenderTarget(), msg -> Octocraft.LOGGER.info("DEVTEST screenshot {}", name));
    }

    private DevDriver() {}
}
