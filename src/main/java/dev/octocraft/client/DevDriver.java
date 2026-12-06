package dev.octocraft.client;

import dev.octocraft.Octocraft;
import dev.octocraft.client.camera.TopDownCamera;
import dev.octocraft.client.town.TownBuildMode;
import dev.octocraft.registry.ModBlocks;
import dev.octocraft.registry.ModItems;
import dev.octocraft.town.BuildingTypes;
import dev.octocraft.town.PlacedBuilding;
import dev.octocraft.town.TownData;
import dev.octocraft.town.TownService;
import dev.octocraft.town.TownState;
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
                step(0, (mc, s) -> s.execute(() -> foundTestTown(s, BlockPos.ZERO, "western_european", "Neuheim"))),
                step(60, (mc, s) -> shot(mc, "oc_hall")),
                step(70, (mc, s) -> log("open eagle view: " + OctocraftClient.openTownView(mc))),
                step(110, (mc, s) -> shot(mc, "oc_eagle")),
                // housing east of the hall: aim the camera there and "click" in the middle of the screen
                step(120, (mc, s) -> aim(mc, ground.offset(22, 0, 0), Octocraft.id("workers_housing"))),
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
                step(510, (mc, s) -> s.execute(() -> fastForward(s, 6000))),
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
                step(725, (mc, s) -> s.execute(() -> fastForward(s, 6000))),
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
        String[] ids = {"western_european", "anglo_american", "east_asian"};
        String[] names = {"Lindenau", "Hartwell", "Takamura"};
        for (int i = 0; i < ids.length; i++) {
            int k = i, t0 = i * 400;
            BlockPos at = new BlockPos(i * 320, 0, 0);
            styles.add(step(t0, (mc, s) -> s.execute(() -> {
                foundTestTown(s, at, ids[k], names[k]);
                buildStyleBlock(s, k);
            })));
            styles.add(step(t0 + 200, (mc, s) -> s.execute(() -> {
                ServerPlayer p = s.getPlayerList().getPlayers().getFirst();
                p.teleportTo(s.overworld(), ground.getX() + 4.5, ground.getY() + 3, ground.getZ() + 34.5, 180f, 6f);
            })));
            styles.add(step(t0 + 280, (mc, s) -> shot(mc, "oc_style_" + ids[k])));
            styles.add(step(t0 + 290, (mc, s) -> {
                OctocraftClient.openTownView(mc);
                TopDownCamera.INSTANCE.focusOn(ground.getX() + 4, ground.getZ() + 8);
            }));
            styles.add(step(t0 + 330, (mc, s) -> TopDownCamera.INSTANCE.setZoom(42)));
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
        all.add(new Scenario("worldgen", List.of(
                step(0, (mc, s) -> s.execute(() -> locateCentre(s))),
                step(200, (mc, s) -> s.execute(() -> takeOverCentre(s))),
                step(260, (mc, s) -> shot(mc, "oc_wg_centre")),
                step(270, (mc, s) -> log("open eagle view: " + OctocraftClient.openTownView(mc))),
                step(330, (mc, s) -> shot(mc, "oc_wg_eagle"))
        )));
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
        if (k == 0) OctoWorld.get(s).setTier(s, town, dev.octocraft.world.SettlementTier.TOWN);
        if (k == 1) OctoWorld.get(s).setTier(s, town, dev.octocraft.world.SettlementTier.CITY);
        town = OctoWorld.get(s).towns().stream().filter(t -> t.centre().distSqr(ground) < 40 * 40).findFirst().orElseThrow();
        var ht = housing.template(st.style);
        var ct = canteen.template(st.style);
        log("style " + st.style + ": housing " + TownService.placeBuilding(p, town.id(), housing.id(),
                new BlockPos(ground.getX() + 11, y, ground.getZ() + 2 + 13 - ht.sizeZ), net.minecraft.world.level.block.Rotation.NONE));
        log("style " + st.style + ": canteen " + TownService.placeBuilding(p, town.id(), canteen.id(),
                new BlockPos(ground.getX() - 9 - ct.sizeX, y, ground.getZ() + 2 + 13 - ct.sizeZ), net.minecraft.world.level.block.Rotation.NONE));
        log("style " + st.style + ": road " + TownService.placeRoad(p, town.id(), k == 1 ? "paved_road" : k == 2 ? "gravel_road" : "cobbled_street",
                ground.getX() - 26, ground.getZ() + 17, ground.getX() + 30, ground.getZ() + 17, 5));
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
        var err = TownService.foundTown(p, level, ground, Direction.SOUTH, name, style);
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
        var err = TownService.takeOver(p, level, desk, "Ravensholm");
        log("worldgen: takeover at " + desk + " -> " + (err == null ? "ok" : err.getString()));
        OctoWorld.get(s).towns().forEach(t -> log("worldgen: town " + t.name() + " owner=" + t.nation() + " claims=" + t.claims().size()));
        TownRecord town = OctoWorld.get(s).towns().iterator().next();
        TownState st = TownData.get(s).state(town.id());
        st.buildings.forEach(b -> log("worldgen: building " + b.type + " style " + b.style + " origin " + b.origin + " rot " + b.rotation));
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

    private static void shot(Minecraft mc, String name) {
        Screenshot.grab(mc.gameDirectory, name + ".png", mc.getMainRenderTarget(), msg -> Octocraft.LOGGER.info("DEVTEST screenshot {}", name));
    }

    private DevDriver() {}
}
