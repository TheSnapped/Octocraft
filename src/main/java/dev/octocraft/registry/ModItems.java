package dev.octocraft.registry;

import dev.octocraft.Octocraft;
import dev.octocraft.town.TownCharterItem;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

/** All Octocraft items. Add new ones here. */
public final class ModItems {
    public static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(Octocraft.MOD_ID);

    public static final DeferredItem<TownCharterItem> TOWN_CHARTER =
            ITEMS.register("town_charter", () -> new TownCharterItem(new Item.Properties().stacksTo(1)));

    public static final DeferredItem<BlockItem> TOWN_REGISTRY = ITEMS.registerSimpleBlockItem(ModBlocks.TOWN_REGISTRY);
    public static final DeferredItem<BlockItem> SUPPLY_CRATE = ITEMS.registerSimpleBlockItem(ModBlocks.SUPPLY_CRATE);
    /** sandbags, barbed wire and the rest (ModBlocks.trench) */
    public static final java.util.List<DeferredItem<BlockItem>> TRENCH = ModBlocks.trench().stream().map(b -> ITEMS.registerSimpleBlockItem(b)).toList();

    // strategic materials (see docs/RESOURCES.md): made from deposits and processed by heavy industry
    public static final DeferredItem<Item> COKE = ITEMS.registerSimpleItem("coke", new Item.Properties());
    public static final DeferredItem<Item> STEEL_INGOT = ITEMS.registerSimpleItem("steel_ingot", new Item.Properties());
    /** money: what a nation's treasury pays out as and takes back (see world/law/Treasury) */
    public static final DeferredItem<Item> COIN = ITEMS.registerSimpleItem("coin", new Item.Properties().stacksTo(64));
    public static final DeferredItem<Item> LATEX = ITEMS.registerSimpleItem("latex", new Item.Properties());

    // ---- goods of 1870 to 1918 (tools/tech_industry.py) ----
    public static final DeferredItem<Item> CRUDE_OIL = ITEMS.registerSimpleItem("crude_oil", new Item.Properties());
    public static final DeferredItem<Item> KEROSENE = ITEMS.registerSimpleItem("kerosene", new Item.Properties());
    public static final DeferredItem<Item> PETROL = ITEMS.registerSimpleItem("petrol", new Item.Properties());
    public static final DeferredItem<Item> RAW_NICKEL = ITEMS.registerSimpleItem("raw_nickel", new Item.Properties());
    public static final DeferredItem<Item> NICKEL_STEEL = ITEMS.registerSimpleItem("nickel_steel", new Item.Properties());
    public static final DeferredItem<Item> BAUXITE = ITEMS.registerSimpleItem("bauxite", new Item.Properties());
    public static final DeferredItem<Item> ALUMINIUM_INGOT = ITEMS.registerSimpleItem("aluminium_ingot", new Item.Properties());
    public static final DeferredItem<Item> CHROMIUM = ITEMS.registerSimpleItem("chromium", new Item.Properties());
    public static final DeferredItem<Item> TUNGSTEN = ITEMS.registerSimpleItem("tungsten", new Item.Properties());
    public static final DeferredItem<Item> TOOL_STEEL = ITEMS.registerSimpleItem("tool_steel", new Item.Properties());
    public static final DeferredItem<Item> LORRY = ITEMS.registerSimpleItem("lorry", new Item.Properties().stacksTo(16));
    public static final DeferredItem<Item> HEAVY_LORRY = ITEMS.registerSimpleItem("heavy_lorry", new Item.Properties().stacksTo(16));
    public static final DeferredItem<Item> FERTILISER = ITEMS.registerSimpleItem("fertiliser", new Item.Properties());
    public static final DeferredItem<Item> PETROL_ENGINE = ITEMS.registerSimpleItem("petrol_engine", new Item.Properties());

    // ---- 1830s agriculture and colonial goods (tools/period_economy.py) ----
    public static final DeferredItem<Item> COTTON = ITEMS.registerSimpleItem("cotton", new Item.Properties());
    public static final DeferredItem<Item> TOBACCO = luxury("tobacco", dev.octocraft.item.LuxuryItem.Kind.TOBACCO, new Item.Properties());
    public static final DeferredItem<Item> OPIUM = luxury("opium", dev.octocraft.item.LuxuryItem.Kind.OPIUM, new Item.Properties());
    public static final DeferredItem<Item> COFFEE = luxury("coffee", dev.octocraft.item.LuxuryItem.Kind.COFFEE, new Item.Properties());
    public static final DeferredItem<Item> TEA = luxury("tea", dev.octocraft.item.LuxuryItem.Kind.TEA, new Item.Properties());
    public static final DeferredItem<Item> SPICES = ITEMS.registerSimpleItem("spices", new Item.Properties());
    public static final DeferredItem<Item> INDIGO = ITEMS.registerSimpleItem("indigo", new Item.Properties());
    public static final DeferredItem<Item> RAW_SILK = ITEMS.registerSimpleItem("raw_silk", new Item.Properties());
    public static final DeferredItem<Item> RICE = ITEMS.registerSimpleItem("rice", new Item.Properties());
    public static final DeferredItem<Item> MAIZE = ITEMS.registerSimpleItem("maize", food(2, 0.30f));
    public static final DeferredItem<Item> FLAX = ITEMS.registerSimpleItem("flax", new Item.Properties());
    public static final DeferredItem<Item> WINE = luxury("wine", dev.octocraft.item.LuxuryItem.Kind.WINE, new Item.Properties().stacksTo(16));
    public static final DeferredItem<Item> RUM = luxury("rum", dev.octocraft.item.LuxuryItem.Kind.RUM, new Item.Properties().stacksTo(16));
    public static final DeferredItem<Item> CLOTH = ITEMS.registerSimpleItem("cloth", new Item.Properties());

    // ---- 1830s raw materials and manufactured goods (tools/period_resources.py) ----
    public static final DeferredItem<Item> RAW_SILVER = ITEMS.registerSimpleItem("raw_silver", new Item.Properties());
    public static final DeferredItem<Item> SILVER_INGOT = ITEMS.registerSimpleItem("silver_ingot", new Item.Properties());
    public static final DeferredItem<Item> RAW_TIN = ITEMS.registerSimpleItem("raw_tin", new Item.Properties());
    public static final DeferredItem<Item> TIN_INGOT = ITEMS.registerSimpleItem("tin_ingot", new Item.Properties());
    public static final DeferredItem<Item> RAW_LEAD = ITEMS.registerSimpleItem("raw_lead", new Item.Properties());
    public static final DeferredItem<Item> LEAD_INGOT = ITEMS.registerSimpleItem("lead_ingot", new Item.Properties());
    public static final DeferredItem<Item> ZINC = ITEMS.registerSimpleItem("zinc", new Item.Properties());
    public static final DeferredItem<Item> BRONZE_INGOT = ITEMS.registerSimpleItem("bronze_ingot", new Item.Properties());
    public static final DeferredItem<Item> BRASS_INGOT = ITEMS.registerSimpleItem("brass_ingot", new Item.Properties());
    public static final DeferredItem<Item> SULPHUR = ITEMS.registerSimpleItem("sulphur", new Item.Properties());
    public static final DeferredItem<Item> SALTPETRE = ITEMS.registerSimpleItem("saltpetre", new Item.Properties());
    public static final DeferredItem<Item> SALT = ITEMS.registerSimpleItem("salt", new Item.Properties());
    public static final DeferredItem<Item> KAOLIN = ITEMS.registerSimpleItem("kaolin", new Item.Properties());
    public static final DeferredItem<Item> PORCELAIN = ITEMS.registerSimpleItem("porcelain", new Item.Properties());
    public static final DeferredItem<Item> OATS = ITEMS.registerSimpleItem("oats", new Item.Properties());
    public static final DeferredItem<Item> BARLEY = ITEMS.registerSimpleItem("barley", new Item.Properties());
    public static final DeferredItem<Item> HOPS = ITEMS.registerSimpleItem("hops", new Item.Properties());
    public static final DeferredItem<Item> RYE = ITEMS.registerSimpleItem("rye", new Item.Properties());
    public static final DeferredItem<Item> OLIVE_OIL = ITEMS.registerSimpleItem("olive_oil", food(1, 0.20f).stacksTo(16));
    public static final DeferredItem<Item> JERKED_BEEF = ITEMS.registerSimpleItem("jerked_beef", food(5, 0.70f));
    public static final DeferredItem<Item> SALTED_PROVISIONS = ITEMS.registerSimpleItem("salted_provisions", food(5, 0.60f));
    public static final DeferredItem<Item> JUTE = ITEMS.registerSimpleItem("jute", new Item.Properties());
    public static final DeferredItem<Item> HEMP = ITEMS.registerSimpleItem("hemp", new Item.Properties());
    public static final DeferredItem<Item> ROPE = ITEMS.registerSimpleItem("rope", new Item.Properties());
    public static final DeferredItem<Item> PALM_OIL = ITEMS.registerSimpleItem("palm_oil", new Item.Properties());
    public static final DeferredItem<Item> COCHINEAL = ITEMS.registerSimpleItem("cochineal", new Item.Properties());
    public static final DeferredItem<Item> MADDER = ITEMS.registerSimpleItem("madder", new Item.Properties());
    public static final DeferredItem<Item> LOGWOOD = ITEMS.registerSimpleItem("logwood", new Item.Properties());
    public static final DeferredItem<Item> QUININE = ITEMS.registerSimpleItem("quinine", new Item.Properties());
    public static final DeferredItem<Item> GUM_ARABIC = ITEMS.registerSimpleItem("gum_arabic", new Item.Properties());
    public static final DeferredItem<Item> CAMPHOR = ITEMS.registerSimpleItem("camphor", new Item.Properties());
    public static final DeferredItem<Item> NAVAL_TIMBER = ITEMS.registerSimpleItem("naval_timber", new Item.Properties());
    public static final DeferredItem<Item> TAR = ITEMS.registerSimpleItem("tar", new Item.Properties());
    public static final DeferredItem<Item> FURS = ITEMS.registerSimpleItem("furs", new Item.Properties());
    public static final DeferredItem<Item> WHALE_OIL = ITEMS.registerSimpleItem("whale_oil", new Item.Properties().stacksTo(16));
    public static final DeferredItem<Item> GUANO = ITEMS.registerSimpleItem("guano", new Item.Properties());
    public static final DeferredItem<Item> IVORY = ITEMS.registerSimpleItem("ivory", new Item.Properties());
    public static final DeferredItem<Item> STEAM_ENGINE = ITEMS.registerSimpleItem("steam_engine", new Item.Properties().stacksTo(16));
    public static final DeferredItem<Item> RAILS = ITEMS.registerSimpleItem("rails", new Item.Properties());
    public static final DeferredItem<Item> GLASSWARE = ITEMS.registerSimpleItem("glassware", new Item.Properties());
    public static final DeferredItem<Item> SOAP = ITEMS.registerSimpleItem("soap", new Item.Properties());
    public static final DeferredItem<Item> BEER = luxury("beer", dev.octocraft.item.LuxuryItem.Kind.BEER, new Item.Properties().stacksTo(16));
    public static final DeferredItem<Item> SPIRITS = luxury("spirits", dev.octocraft.item.LuxuryItem.Kind.SPIRITS, new Item.Properties().stacksTo(16));
    public static final DeferredItem<Item> CIGARS = luxury("cigars", dev.octocraft.item.LuxuryItem.Kind.CIGARS, new Item.Properties());
    public static final DeferredItem<Item> CHOCOLATE = luxury("chocolate", dev.octocraft.item.LuxuryItem.Kind.CHOCOLATE, new Item.Properties());
    public static final DeferredItem<Item> FINE_CLOTH = ITEMS.registerSimpleItem("fine_cloth", new Item.Properties());
    /** the muzzle-loading rifle-musket: a gun (war.GunItem.Spec.MUSKET) */
    public static final DeferredItem<dev.octocraft.war.GunItem> MUSKET = gun("musket", dev.octocraft.war.GunItem.Spec.MUSKET);
    public static final DeferredItem<Item> CANNON = ITEMS.registerSimpleItem("cannon", new Item.Properties().stacksTo(16));

    public static java.util.List<DeferredItem<Item>> periodResources() {
        return java.util.List.of(RAW_SILVER, SILVER_INGOT, RAW_TIN, TIN_INGOT, RAW_LEAD, LEAD_INGOT, ZINC, BRONZE_INGOT, BRASS_INGOT, SULPHUR, SALTPETRE, SALT, KAOLIN, PORCELAIN, OATS, BARLEY, HOPS, RYE, OLIVE_OIL, JERKED_BEEF, SALTED_PROVISIONS, JUTE, HEMP, ROPE, PALM_OIL, COCHINEAL, MADDER, LOGWOOD, QUININE, GUM_ARABIC, CAMPHOR, NAVAL_TIMBER, TAR, FURS, WHALE_OIL, GUANO, IVORY, STEAM_ENGINE, RAILS, GLASSWARE, SOAP, BEER, SPIRITS, CIGARS, CHOCOLATE, FINE_CLOTH, CANNON);
    }

    // ---- 1830s food (tools/period_food.py) ----
    public static final DeferredItem<Item> HARDTACK = ITEMS.registerSimpleItem("hardtack", food(4, 0.30f));
    public static final DeferredItem<Item> RYE_BREAD = ITEMS.registerSimpleItem("rye_bread", food(5, 0.60f));
    public static final DeferredItem<Item> PORRIDGE = ITEMS.registerSimpleItem("porridge", food(5, 0.60f));
    public static final DeferredItem<Item> CORNBREAD = ITEMS.registerSimpleItem("cornbread", food(5, 0.60f));
    public static final DeferredItem<Item> TORTILLA = ITEMS.registerSimpleItem("tortilla", food(4, 0.50f));
    public static final DeferredItem<Item> RICE_BOWL = ITEMS.registerSimpleItem("rice_bowl", food(5, 0.60f));
    public static final DeferredItem<Item> ONIGIRI = ITEMS.registerSimpleItem("onigiri", food(4, 0.50f));
    public static final DeferredItem<Item> BAOZI = ITEMS.registerSimpleItem("baozi", food(6, 0.60f));
    public static final DeferredItem<Item> CURRY = ITEMS.registerSimpleItem("curry", food(8, 0.80f));
    public static final DeferredItem<Item> NAAN = ITEMS.registerSimpleItem("naan", food(4, 0.50f));
    public static final DeferredItem<Item> FLATBREAD = ITEMS.registerSimpleItem("flatbread", food(4, 0.50f));
    public static final DeferredItem<Item> COUSCOUS = ITEMS.registerSimpleItem("couscous", food(6, 0.60f));
    public static final DeferredItem<Item> PASTA = ITEMS.registerSimpleItem("pasta", food(5, 0.60f));
    public static final DeferredItem<Item> BORSCHT = ITEMS.registerSimpleItem("borscht", food(6, 0.70f));
    public static final DeferredItem<Item> PICKLED_HERRING = ITEMS.registerSimpleItem("pickled_herring", food(4, 0.60f));
    public static final DeferredItem<Item> MEAT_PIE = ITEMS.registerSimpleItem("meat_pie", food(8, 0.80f));
    public static final DeferredItem<Item> STEW = ITEMS.registerSimpleItem("stew", food(8, 0.80f));
    public static final DeferredItem<Item> SAUSAGE = ITEMS.registerSimpleItem("sausage", food(5, 0.70f));
    public static final DeferredItem<Item> CHEESE = ITEMS.registerSimpleItem("cheese", food(4, 0.60f));
    public static final DeferredItem<Item> EMPANADA = ITEMS.registerSimpleItem("empanada", food(6, 0.70f));
    public static final DeferredItem<Item> PEMMICAN = ITEMS.registerSimpleItem("pemmican", food(6, 0.80f));
    public static final DeferredItem<Item> SALT_PORK = ITEMS.registerSimpleItem("salt_pork", food(5, 0.60f));
    public static final DeferredItem<Item> ROAST_MAIZE = ITEMS.registerSimpleItem("roast_maize", food(4, 0.40f));
    public static final DeferredItem<Item> DRIED_FISH = ITEMS.registerSimpleItem("dried_fish", food(4, 0.50f));

    /** a luxury a player can drink, smoke or eat (item.LuxuryItem) */
    private static DeferredItem<Item> luxury(String name, dev.octocraft.item.LuxuryItem.Kind kind, Item.Properties p) {
        return ITEMS.register(name, () -> new dev.octocraft.item.LuxuryItem(kind, p));
    }

    private static Item.Properties food(int nutrition, float saturation) {
        return new Item.Properties().food(new net.minecraft.world.food.FoodProperties.Builder().nutrition(nutrition).saturationModifier(saturation).build());
    }

    public static java.util.List<DeferredItem<Item>> periodFood() {
        return java.util.List.of(HARDTACK, RYE_BREAD, PORRIDGE, CORNBREAD, TORTILLA, RICE_BOWL, ONIGIRI, BAOZI, CURRY, NAAN, FLATBREAD, COUSCOUS, PASTA, BORSCHT, PICKLED_HERRING, MEAT_PIE, STEW, SAUSAGE, CHEESE, EMPANADA, PEMMICAN, SALT_PORK, ROAST_MAIZE, DRIED_FISH);
    }

    public static java.util.List<DeferredItem<Item>> periodGoods() {
        return java.util.List.of(COTTON, TOBACCO, OPIUM, COFFEE, TEA, SPICES, INDIGO, RAW_SILK, RICE, MAIZE, FLAX, WINE, RUM, CLOTH);
    }

    // ---- war production (docs/PRODUCTION.md): components, then equipment ----
    // (no gun barrels or gun parts: guns are made straight from steel)
    public static final DeferredItem<Item> EXPLOSIVES = ITEMS.registerSimpleItem("explosives", new Item.Properties());
    public static final DeferredItem<Item> SHELL_CASINGS = ITEMS.registerSimpleItem("shell_casings", new Item.Properties());
    public static final DeferredItem<Item> ARMOUR_PLATE = ITEMS.registerSimpleItem("armour_plate", new Item.Properties().stacksTo(16));

    public static final DeferredItem<dev.octocraft.war.GunItem> RIFLE = gun("rifle", dev.octocraft.war.GunItem.Spec.RIFLE);
    /** the magazine rifle (world.tech "magazine_rifle", 1886) */
    public static final DeferredItem<dev.octocraft.war.GunItem> MAGAZINE_RIFLE = gun("magazine_rifle", dev.octocraft.war.GunItem.Spec.MAGAZINE);
    public static final DeferredItem<dev.octocraft.war.EquipmentItem> SMALL_ARMS_AMMO = equipment("small_arms_ammo", "infantry", 64);
    public static final DeferredItem<dev.octocraft.war.EquipmentItem> UNIFORM = equipment("uniform", "infantry", 64);
    public static final DeferredItem<dev.octocraft.war.EquipmentItem> FIELD_GUN = equipment("field_gun", "artillery", 16);
    public static final DeferredItem<dev.octocraft.war.GrenadeItem> HAND_GRENADE = ITEMS.registerItem("hand_grenade", dev.octocraft.war.GrenadeItem::new, new Item.Properties().stacksTo(16));
    /** 1889 to 1915 (world.tech) */
    public static final DeferredItem<dev.octocraft.war.EquipmentItem> MACHINE_GUN = equipment("machine_gun", "infantry", 16),
            TRENCH_MORTAR = equipment("trench_mortar", "artillery", 16), QF_GUN = equipment("qf_gun", "artillery", 16), HEAVY_HOWITZER = equipment("heavy_howitzer", "artillery", 16);
    public static final DeferredItem<dev.octocraft.war.EquipmentItem> ARTILLERY_SHELLS = equipment("artillery_shells", "artillery", 64);
    public static final DeferredItem<dev.octocraft.war.EquipmentItem> AP_SHELLS = equipment("ap_shells", "artillery", 64);
    /** armour and the heavy guns, 1914 to 1917 */
    public static final DeferredItem<dev.octocraft.war.EquipmentItem> ARMOURED_CAR = equipment("armoured_car", "vehicle", 16), TANK = equipment("tank", "vehicle", 16),
            OBSERVATION_BALLOON = equipment("observation_balloon", "vehicle", 16),
            LIGHT_TANK = equipment("light_tank", "vehicle", 16), ANTI_AIRCRAFT_GUN = equipment("anti_aircraft_gun", "artillery", 16),
            SIEGE_HOWITZER = equipment("siege_howitzer", "artillery", 16), LONG_RANGE_GUN = equipment("long_range_gun", "artillery", 16);
    /** the air service, 1909 to 1917 (war.air) */
    public static final DeferredItem<dev.octocraft.war.EquipmentItem> AEROPLANE = equipment("aeroplane", "vehicle", 16), FIGHTER_PLANE = equipment("fighter_plane", "vehicle", 16);
    public static final DeferredItem<dev.octocraft.war.EquipmentItem> TRUCK = equipment("truck", "vehicle", 16);
    /** the ships of 1850-1880 (war.navy.ShipClass): built at a naval dockyard, launched from a port */
    public static final DeferredItem<dev.octocraft.war.EquipmentItem> CLIPPER = equipment("clipper", "naval", 1),
            STEAM_CLIPPER = equipment("steam_clipper", "naval", 1), MAN_OF_WAR = equipment("man_of_war", "naval", 1),
            IRONCLAD = equipment("ironclad", "naval", 1), FRIGATE = equipment("frigate", "naval", 1), MONITOR = equipment("monitor", "naval", 1),
            STEAM_CORVETTE = equipment("steam_corvette", "naval", 1), STEEL_STEAMER = equipment("steel_steamer", "naval", 1),
            TORPEDO_CRUISER = equipment("torpedo_cruiser", "naval", 1), BATTLESHIP = equipment("battleship", "naval", 1),
            SUBMARINE = equipment("submarine", "naval", 1), DREADNOUGHT = equipment("dreadnought", "naval", 1),
            DESTROYER = equipment("destroyer", "naval", 1), TROOPSHIP = equipment("troopship", "naval", 1);
    public static final DeferredItem<dev.octocraft.war.EquipmentItem> RADIO_SET = equipment("radio_set", "infantry", 16);
    public static final DeferredItem<dev.octocraft.war.EquipmentItem> MEDICAL_SUPPLIES = equipment("medical_supplies", "infantry", 64);
    public static final DeferredItem<dev.octocraft.war.EquipmentItem> CAVALRY_HORSE = equipment("cavalry_horse", "infantry", 16);

    /** guns stack to 16 for the depots; each stack's magazine is the custom data of the stack */
    private static DeferredItem<dev.octocraft.war.GunItem> gun(String name, dev.octocraft.war.GunItem.Spec spec) {
        return ITEMS.registerItem(name, p -> new dev.octocraft.war.GunItem(p, spec), new Item.Properties().stacksTo(16));
    }

    private static DeferredItem<dev.octocraft.war.EquipmentItem> equipment(String name, String cls, int stack) {
        return ITEMS.registerItem(name, p -> new dev.octocraft.war.EquipmentItem(p, cls), new Item.Properties().stacksTo(stack));
    }

    /** war-production components, in chain order */
    public static java.util.List<DeferredItem<Item>> components() {
        return java.util.List.of(EXPLOSIVES, SHELL_CASINGS, ARMOUR_PLATE);
    }

    /** military equipment, by class */
    public static java.util.List<DeferredItem<? extends dev.octocraft.war.EquipmentItem>> equipment() {
        return java.util.List.<DeferredItem<? extends dev.octocraft.war.EquipmentItem>>of(RIFLE, MAGAZINE_RIFLE, MUSKET, SMALL_ARMS_AMMO, UNIFORM, RADIO_SET, MEDICAL_SUPPLIES,
                CAVALRY_HORSE, FIELD_GUN, MACHINE_GUN, TRENCH_MORTAR, QF_GUN, HEAVY_HOWITZER, ANTI_AIRCRAFT_GUN, OBSERVATION_BALLOON, SIEGE_HOWITZER, LONG_RANGE_GUN, ARTILLERY_SHELLS, AP_SHELLS, ARMOURED_CAR, TANK, LIGHT_TANK, AEROPLANE, FIGHTER_PLANE, TRUCK, CLIPPER, STEAM_CLIPPER, MAN_OF_WAR, IRONCLAD, FRIGATE, MONITOR,
                STEAM_CORVETTE, STEEL_STEAMER, TORPEDO_CRUISER, BATTLESHIP, SUBMARINE, DREADNOUGHT, DESTROYER, TROOPSHIP);
    }

    /** the native warriors' spear (world.Tribes, war.GunItem.Spec.SPEAR); their bows are the vanilla bow */
    public static final DeferredItem<net.minecraft.world.item.SwordItem> NATIVE_SPEAR = ITEMS.registerItem("native_spear",
            p -> new net.minecraft.world.item.SwordItem(net.minecraft.world.item.Tiers.STONE, p.attributes(
                    net.minecraft.world.item.SwordItem.createAttributes(net.minecraft.world.item.Tiers.STONE, 3, -2.8f))),
            new Item.Properties());

    /** the strategic materials, in chain order (creative tab, docs) */
    public static java.util.List<DeferredItem<Item>> materials() {
        return java.util.List.of(COKE, STEEL_INGOT, LATEX, COIN, CRUDE_OIL, KEROSENE, PETROL, RAW_NICKEL, NICKEL_STEEL, BAUXITE,
                ALUMINIUM_INGOT, CHROMIUM, TUNGSTEN, TOOL_STEEL, PETROL_ENGINE, LORRY, HEAVY_LORRY, FERTILISER);
    }

    private ModItems() {}
}
