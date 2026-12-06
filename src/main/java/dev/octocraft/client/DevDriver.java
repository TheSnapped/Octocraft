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
                step(0, (mc, s) -> s.execute(() -> foundTestTown(s))),
                step(60, (mc, s) -> shot(mc, "oc_hall")),
                step(70, (mc, s) -> log("open eagle view: " + OctocraftClient.openTownView(mc))),
                step(110, (mc, s) -> shot(mc, "oc_eagle")),
                // housing east of the hall: aim the camera there and "click" in the middle of the screen
                step(120, (mc, s) -> aim(mc, ground.offset(20, 0, 0), Octocraft.id("housing_block"))),
                step(150, (mc, s) -> shot(mc, "oc_ghost")),
                step(155, (mc, s) -> clickCentre(mc)),
                step(160, (mc, s) -> aim(mc, ground.offset(-20, 0, 2), Octocraft.id("canteen"))),
                step(185, (mc, s) -> clickCentre(mc)),
                step(190, (mc, s) -> aim(mc, ground.offset(2, 0, 24), Octocraft.id("charcoal_kiln"))),
                step(215, (mc, s) -> clickCentre(mc)),
                step(220, (mc, s) -> aim(mc, ground.offset(-18, 0, 24), Octocraft.id("iron_foundry"))),
                step(245, (mc, s) -> clickCentre(mc)),
                step(250, (mc, s) -> aim(mc, ground.offset(0, 0, -26), Octocraft.id("supply_depot"))),
                step(275, (mc, s) -> clickCentre(mc)),
                // invalid placement: outside the claims
                step(280, (mc, s) -> aim(mc, ground.offset(70, 0, 0), Octocraft.id("housing_block"))),
                step(305, (mc, s) -> shot(mc, "oc_invalid")),
                step(310, (mc, s) -> {
                    mode().select(null);
                    TopDownCamera.INSTANCE.focusOn(ground.getX(), ground.getZ());
                    TopDownCamera.INSTANCE.setZoom(75);
                }),
                step(400, (mc, s) -> shot(mc, "oc_sites")),
                step(405, (mc, s) -> s.execute(() -> logTown(s, "after 5 s of construction"))),
                // fast-forward construction of everything
                step(410, (mc, s) -> s.execute(() -> fastForward(s, 4000))),
                step(470, (mc, s) -> shot(mc, "oc_built")),
                step(475, (mc, s) -> {
                    mode().debugCursor = new double[]{mc.getWindow().getGuiScaledWidth() / 2.0, mc.getWindow().getGuiScaledHeight() / 2.0};
                    TopDownCamera.INSTANCE.focusOn(ground.getX() + 6, ground.getZ() + 28);
                    TopDownCamera.INSTANCE.setZoom(40);
                }),
                step(510, (mc, s) -> {
                    var cam = TopDownCamera.INSTANCE;
                    cam.mode().mouseClicked(mc.getWindow().getGuiScaledWidth() / 2.0, mc.getWindow().getGuiScaledHeight() / 2.0, 0, cam);
                }),
                step(530, (mc, s) -> shot(mc, "oc_inspect")),
                // production: let the kiln and foundry run for 45 s
                step(540, (mc, s) -> s.execute(() -> logTown(s, "built"))),
                step(1440, (mc, s) -> s.execute(() -> logTown(s, "after 45 s of production"))),
                step(1450, (mc, s) -> {
                    TopDownCamera.INSTANCE.exit();
                    s.execute(() -> {
                        ServerPlayer p = s.getPlayerList().getPlayers().getFirst();
                        p.teleportTo(s.overworld(), ground.getX() + 26, ground.getY() + 6, ground.getZ() + 30, 135f, 12f);
                    });
                }),
                step(1500, (mc, s) -> shot(mc, "oc_street"))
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

    private static void foundTestTown(MinecraftServer s) {
        ServerLevel level = s.overworld();
        level.setDayTime(3000);
        s.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(false, s);
        ServerPlayer p = s.getPlayerList().getPlayers().getFirst();
        ground = new BlockPos(0, level.getHeight(Heightmap.Types.MOTION_BLOCKING, 0, 0) - 1, 0);
        p.setGameMode(GameType.CREATIVE);
        p.getAbilities().flying = true;
        p.onUpdateAbilities();
        p.teleportTo(level, 0.5, ground.getY() + 4, 22.5, 180f, 10f);   // south of the site, looking north
        var err = TownService.foundTown(p, level, ground, Direction.SOUTH, "Neuheim");
        log("found town -> " + (err == null ? "ok" : err.getString()));
        TownRecord town = OctoWorld.get(s).towns().iterator().next();
        TownState st = TownData.get(s).state(town.id());
        // a generous test stockpile (bypasses the storage limit on purpose)
        for (var it : List.of(Items.BRICKS, Items.STONE_BRICKS, Items.COBBLESTONE, Items.SPRUCE_PLANKS, Items.DARK_OAK_PLANKS,
                Items.DARK_OAK_LOG, Items.GLASS_PANE, Items.IRON_INGOT, Items.WHITE_TERRACOTTA, Items.STONE, Items.ANDESITE,
                Items.OAK_LOG, Items.RAW_IRON, Items.COAL, Items.WHITE_WOOL, Items.SMOOTH_STONE))
            st.stockpile.merge(TownState.key(it), 800, Integer::sum);
        p.getInventory().add(new ItemStack(ModItems.TOWN_CHARTER.get()));
        p.getInventory().add(new ItemStack(ModItems.SUPPLY_CRATE.get(), 4));
        log("town " + town.name() + " centre " + town.centre() + " claims " + town.claims().size() + " tier " + town.tier());
    }

    private static void fastForward(MinecraftServer s, int steps) {
        ServerLevel level = s.overworld();
        TownRecord town = OctoWorld.get(s).towns().iterator().next();
        TownState st = TownData.get(s).state(town.id());
        for (PlacedBuilding b : st.buildings) {
            var e = BuildingTypes.get(b.type);
            if (e.isEmpty()) continue;
            for (int i = 0; i < steps && !b.complete; i++) TownService.buildStep(level, st, b, e.get());
        }
        TownService.recompute(st);
        log("fast-forward done");
    }

    private static void logTown(MinecraftServer s, String when) {
        for (TownRecord town : OctoWorld.get(s).towns()) {
            TownState st = TownData.get(s).state(town.id());
            var x = st.stats;
            log(when + ": " + town.name() + " " + town.tier() + " pop " + x.population + "/" + x.housing + " jobs " + x.employed + "/" + x.jobs
                    + " happy " + x.happiness + " qol " + x.qualityOfLife + " stored " + x.stored + "/" + x.storage);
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
        st.buildings.forEach(b -> log("worldgen: building " + b.type + " origin " + b.origin + " rot " + b.rotation));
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
