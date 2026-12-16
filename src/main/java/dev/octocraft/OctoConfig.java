package dev.octocraft;

import net.neoforged.neoforge.common.ModConfigSpec;

/** Common config: config/octocraft-common.toml. */
public final class OctoConfig {
    public static final ModConfigSpec SPEC;

    public static final ModConfigSpec.BooleanValue CHARTER_FOUNDS_TOWNS;
    public static final ModConfigSpec.BooleanValue GENERATE_TOWN_CENTRES;
    public static final ModConfigSpec.IntValue MIN_CHUNKS_BETWEEN_TOWNS;
    public static final ModConfigSpec.IntValue TICKS_PER_BLOCK;
    public static final ModConfigSpec.BooleanValue REQUIRE_MATERIALS;
    public static final ModConfigSpec.IntValue GROWTH_SECONDS;
    public static final ModConfigSpec.IntValue CITIZENS_PER_TOWN;
    public static final ModConfigSpec.BooleanValue TOWNS_NEED_NATION;
    public static final ModConfigSpec.DoubleValue CITIZEN_SPEED;
    public static final ModConfigSpec.DoubleValue FOOD_CONSUMPTION;
    public static final ModConfigSpec.IntValue SEA_CLAIM_DEPTH;
    public static final ModConfigSpec.IntValue RURAL_BUILD_RANGE;
    public static final ModConfigSpec.IntValue MAP_SCALE;
    public static final ModConfigSpec.DoubleValue DEPOSIT_OUTPUT;
    public static final ModConfigSpec.DoubleValue DEPOSIT_SIZE;
    public static final ModConfigSpec.DoubleValue RETOOL_MINUTES;
    public static final ModConfigSpec.DoubleValue PRODUCTION_RATE;
    public static final ModConfigSpec.BooleanValue SHELL_DAMAGE, VEHICLE_CRUSH;
    public static final ModConfigSpec.BooleanValue OFFLINE_TRUCE;
    public static final ModConfigSpec.IntValue OFFLINE_GRACE, RETURN_TRUCE;
    public static final ModConfigSpec.BooleanValue VEIN_MINER;
    public static final ModConfigSpec.IntValue VEIN_MINER_MAX;
    public static final ModConfigSpec.DoubleValue ROAD_MAX_GRADE;
    public static final ModConfigSpec.BooleanValue ROAD_STRUCTURES;
    public static final ModConfigSpec.IntValue ROAD_MAX_BUMP, BUILDING_MAX_RELIEF;
    public static final ModConfigSpec.BooleanValue SEASONS_ENABLED;
    public static final ModConfigSpec.IntValue SEASONS_YEAR_DAYS;
    public static final ModConfigSpec.BooleanValue TRAVEL_ENABLED;
    public static final ModConfigSpec.DoubleValue TRAVEL_TIME_SCALE;
    public static final ModConfigSpec.IntValue TRAVEL_MAX_SECONDS;

    public static final ModConfigSpec.ConfigValue<java.util.List<? extends String>> OWNERS;

    static {
        ModConfigSpec.Builder b = new ModConfigSpec.Builder();
        b.push("towns");
        CHARTER_FOUNDS_TOWNS = b.comment("Using a Town Charter on the ground places a new prebuilt town centre.",
                        "If false, charters only take over world-generated town centres.")
                .define("charterFoundsTowns", true);
        GENERATE_TOWN_CENTRES = b.comment("Abandoned town centres generate in the world (new chunks only); take one over with a Town Charter.")
                .define("generateTownCentres", true);
        MIN_CHUNKS_BETWEEN_TOWNS = b.comment("Minimum distance between town centres, in chunks. At 13 two cities (claim radius 6) never",
                        "overlap; two metropolises (radius 8) may meet, and the town that grows second stops at the other's border.")
                .defineInRange("minChunksBetweenTowns", 13, 1, 256);
        GROWTH_SECONDS = b.comment("Seconds between population changes.")
                .defineInRange("growthSeconds", 20, 1, 3600);
        CITIZENS_PER_TOWN = b.comment("Most walking citizens shown per town (one per inhabitant up to this). 0 = none.")
                .defineInRange("citizensPerTown", 24, 0, 200);
        TOWNS_NEED_NATION = b.comment("Founding or taking over a town needs a nation (the first town becomes its capital).",
                        "If false, players without a nation own towns personally (for testing the city builder alone).")
                .define("townsNeedNation", true);
        CITIZEN_SPEED = b.comment("How fast townspeople walk (and workers carry goods to and from the stockpile), times the base pace. Crews boarding vehicles",
                        "and soldiers are not affected.")
                .defineInRange("citizenSpeed", 1.7, 0.5, 3.0);
        FOOD_CONSUMPTION = b.comment("How much food townspeople eat, times the old rate (0.2 units a person a minute).",
                        "0.5 halves it. Hunger, growth and the food readouts all follow it.")
                .defineInRange("foodConsumption", 0.5, 0.05, 4.0);
        SEA_CLAIM_DEPTH = b.comment("How many chunks out to sea a nation may claim from its own coast (for ports, docks and",
                        "fisheries). Open sea further out can't be claimed. Coastal water doesn't count toward the claim cap.")
                .defineInRange("seaClaimDepth", 3, 0, 16);
        RURAL_BUILD_RANGE = b.comment("Farms, mills, works, mines and other worked sites may be built on the nation's land outside the",
                        "towns; at most this many blocks from the centre of the town that works them (its workers walk there).")
                .defineInRange("ruralBuildRange", 2048, 64, 100000);
        b.pop();
        b.push("construction");
        TICKS_PER_BLOCK = b.comment("Game ticks per block placed at a construction site (20 ticks = 1 second).")
                .defineInRange("ticksPerBlock", 4, 1, 200);
        REQUIRE_MATERIALS = b.comment("Construction consumes the building's cost from the town stockpile.")
                .define("requireMaterials", true);
        ROAD_MAX_GRADE = b.comment("Roads and railways are levelled along a smoothed line, but can't climb mountains: between any two",
                        "points of a road the ground may rise at most roadMaxBump blocks plus this many blocks per block apart",
                        "(0.3: 9 blocks over 20, 22 over 64). Steeper ground refuses the road.")
                .defineInRange("roadMaxGrade", 0.3, 0.05, 2.0);
        ROAD_MAX_BUMP = b.comment("Height a road may always rise or fall, however short (a knoll or a dip it levels out).")
                .defineInRange("roadMaxBump", 3, 0, 32);
        ROAD_STRUCTURES = b.comment("Where the ground is steeper than roadMaxGrade, roads and railways keep to that grade by themselves:",
                        "viaducts over valleys, cuttings and tunnels through hills (they cost extra stone and timber). Only a",
                        "road whose two ends are too far apart in height is refused. Off: steep ground refuses the road.")
                .define("roadStructures", true);
        BUILDING_MAX_RELIEF = b.comment("A building gets a level pad: foundations down to the ground and terrain cleared above. Sites",
                        "where the ground under the footprint varies by more than this many blocks are refused as too rough.")
                .defineInRange("buildingMaxRelief", 8, 1, 64);
        b.pop();
        b.push("production");
        RETOOL_MINUTES = b.comment("Minutes of work a production line needs after switching products to reach full output",
                        "(it starts at 25 %; a product of the same family keeps 60 % of the old efficiency). 0 = instant.")
                .defineInRange("retoolMinutes", 5.0, 0.0, 120.0);
        PRODUCTION_RATE = b.comment("Multiplies the output rate of every production line (farms, mines, mills, works, armouries...).",
                        "1 = the rates in the building data; the default 0.8 is a fifth slower.")
                .defineInRange("productionRate", 0.8, 0.05, 10.0);
        b.pop();
        b.push("map");
        MAP_SCALE = b.comment("Scale of the Earth map the world was made from (1:N; 500 = earth_1-500, 1000 = earth_1-1000). Places the real",
                        "resource deposits (data/*/resource_deposit) on the map. Server and clients must agree.")
                .defineInRange("earth_scale", 500, 100, 100000);
        b.pop();
        b.push("resources");
        DEPOSIT_OUTPUT = b.comment("Multiplies the output of every mine, well and plantation on a deposit. Deposits never run",
                        "out; raise this for bigger armies on the same map.")
                .defineInRange("depositOutput", 1.0, 0.1, 20.0);
        DEPOSIT_SIZE = b.comment("Multiplies the size of every deposit (1 = real size at the map scale). Larger = more room",
                        "for mines on each field. Server and clients must agree.")
                .defineInRange("depositSize", 1.0, 0.5, 5.0);
        b.pop();
        b.push("combat");
        SHELL_DAMAGE = b.comment("Gun rounds damage the world: armour-piercing shot breaks the block it hits, high explosive blows a small hole.")
                .define("shellBlockDamage", true);
        VEHICLE_CRUSH = b.comment("Driven vehicles flatten what's soft in their way: plants and crops.")
                .define("vehicleCrush", true);
        OFFLINE_TRUCE = b.comment("A nation with none of its players online is under truce: it can't be attacked, occupied or plundered, can't attack,",
                        "and nobody else can break, build, open or use anything on its land or harm its people. Its AI-led states share it.")
                .define("offlineTruce", true);
        OFFLINE_GRACE = b.comment("Minutes after the last player of a nation leaves before its truce begins (so nobody escapes a battle by logging off).")
                .defineInRange("offlineGraceMinutes", 10, 0, 1440);
        RETURN_TRUCE = b.comment("Minutes the truce still lasts after a player of the nation is back.")
                .defineInRange("returnTruceMinutes", 5, 0, 1440);
        b.pop();
        b.push("tools");
        VEIN_MINER = b.comment("Vein mining: break an ore or a log while sneaking and the touching blocks of the same kind",
                        "come too (each one wears the tool and costs hunger; claims and protection apply to every block).")
                .define("veinMiner", true);
        VEIN_MINER_MAX = b.comment("Most blocks one vein-mined break takes, the first included.")
                .defineInRange("veinMinerMax", 64, 2, 512);
        b.pop();
        b.push("seasons");
        SEASONS_ENABLED = b.comment("Seasons and regional weather: a calendar from 1 March 1836, rain, snow and storms that differ by region",
                        "and climate (no snow in Africa or India's plains, monsoons, dry seasons), winter snow and ice that melt in spring.",
                        "Looks only: farming, food, armies and towns are not affected. False = vanilla's one weather for the whole world.")
                .define("enabled", true);
        SEASONS_YEAR_DAYS = b.comment("Minecraft days in a year (two months a day at 24: six days a season). Server and clients must agree.")
                .defineInRange("days_in_year", 26, 4, 1200);
        b.pop();
        b.push("travel");
        TRAVEL_ENABLED = b.comment("Fast travel: players take the train between their (and allies' / trade partners') railway stations",
                        "and ships between ports, waiting out the journey on a progress screen.")
                .define("enabled", true);
        TRAVEL_TIME_SCALE = b.comment("Journey times, times this. 1 = trains at 40 blocks a second, ships at 24 (plus 4 s at each boarding);",
                        "0.5 halves every journey, 2 doubles it.")
                .defineInRange("timeScale", 1.0, 0.01, 20.0);
        TRAVEL_MAX_SECONDS = b.comment("The longest a journey may take, in seconds, however far it is. 0 = no limit.")
                .defineInRange("maxSeconds", 30, 0, 86400);
        b.pop();
        b.push("server");
        OWNERS = b.comment("Who owns the server: player names or UUIDs. Only they and the server console may use /octocraft tech",
                        "(the tech tree on, off or held at an age, for everybody). Other operators may not. Empty = only the console.")
                .defineListAllowEmpty("owners", java.util.List.of(), () -> "", o -> o instanceof String);
        b.pop();
        SPEC = b.build();
    }

    private OctoConfig() {}
}
