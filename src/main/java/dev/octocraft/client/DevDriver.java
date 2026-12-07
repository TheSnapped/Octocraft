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

    private static List<Step> productionSteps() {
        List<Step> steps = new ArrayList<>();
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
        for (String[] f : PROD_LINES) {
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

    private static void shot(Minecraft mc, String name) {
        Screenshot.grab(mc.gameDirectory, name + ".png", mc.getMainRenderTarget(), msg -> Octocraft.LOGGER.info("DEVTEST screenshot {}", name));
    }

    private DevDriver() {}
}
