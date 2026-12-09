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
    public static final DeferredItem<BlockItem> OIL_SEEP = ITEMS.registerSimpleBlockItem(ModBlocks.OIL_SEEP);
    public static final DeferredItem<BlockItem> BAUXITE_EARTH = ITEMS.registerSimpleBlockItem(ModBlocks.BAUXITE_EARTH);
    public static final DeferredItem<BlockItem> WOLFRAMITE_ORE = ITEMS.registerSimpleBlockItem(ModBlocks.WOLFRAMITE_ORE);

    // strategic materials (see docs/RESOURCES.md): made from deposits and processed by heavy industry
    public static final DeferredItem<Item> COKE = ITEMS.registerSimpleItem("coke", new Item.Properties());
    public static final DeferredItem<Item> STEEL_INGOT = ITEMS.registerSimpleItem("steel_ingot", new Item.Properties());
    public static final DeferredItem<Item> ALUMINIUM_INGOT = ITEMS.registerSimpleItem("aluminium_ingot", new Item.Properties());
    public static final DeferredItem<Item> BAUXITE = ITEMS.registerSimpleItem("bauxite", new Item.Properties());
    public static final DeferredItem<Item> ALUMINA = ITEMS.registerSimpleItem("alumina", new Item.Properties());
    public static final DeferredItem<Item> WOLFRAMITE = ITEMS.registerSimpleItem("wolframite", new Item.Properties());
    public static final DeferredItem<Item> TUNGSTEN = ITEMS.registerSimpleItem("tungsten", new Item.Properties());
    public static final DeferredItem<Item> CRUDE_OIL = ITEMS.registerSimpleItem("crude_oil", new Item.Properties());
    public static final DeferredItem<Item> FUEL = ITEMS.registerSimpleItem("fuel", new Item.Properties());
    /** money: what a nation's treasury pays out as and takes back (see world/law/Treasury) */
    public static final DeferredItem<Item> COIN = ITEMS.registerSimpleItem("coin", new Item.Properties().stacksTo(64));
    public static final DeferredItem<Item> LATEX = ITEMS.registerSimpleItem("latex", new Item.Properties());
    public static final DeferredItem<Item> RUBBER = ITEMS.registerSimpleItem("rubber", new Item.Properties());

    // ---- war production (docs/PRODUCTION.md): components, then equipment ----
    public static final DeferredItem<Item> GUN_PARTS = ITEMS.registerSimpleItem("gun_parts", new Item.Properties());
    public static final DeferredItem<Item> GUN_BARREL = ITEMS.registerSimpleItem("gun_barrel", new Item.Properties().stacksTo(16));
    public static final DeferredItem<Item> EXPLOSIVES = ITEMS.registerSimpleItem("explosives", new Item.Properties());
    public static final DeferredItem<Item> SHELL_CASINGS = ITEMS.registerSimpleItem("shell_casings", new Item.Properties());
    public static final DeferredItem<Item> ENGINE = ITEMS.registerSimpleItem("engine", new Item.Properties().stacksTo(16));
    public static final DeferredItem<Item> TYRES = ITEMS.registerSimpleItem("tyres", new Item.Properties().stacksTo(16));
    public static final DeferredItem<Item> ARMOUR_PLATE = ITEMS.registerSimpleItem("armour_plate", new Item.Properties().stacksTo(16));
    public static final DeferredItem<Item> AIRFRAME = ITEMS.registerSimpleItem("airframe", new Item.Properties().stacksTo(16));
    public static final DeferredItem<Item> AERO_ENGINE = ITEMS.registerSimpleItem("aero_engine", new Item.Properties().stacksTo(16));

    public static final DeferredItem<dev.octocraft.war.GunItem> RIFLE = gun("rifle", dev.octocraft.war.GunItem.Spec.RIFLE);
    public static final DeferredItem<dev.octocraft.war.GunItem> SUBMACHINE_GUN = gun("submachine_gun", dev.octocraft.war.GunItem.Spec.SMG);
    public static final DeferredItem<dev.octocraft.war.GunItem> MACHINE_GUN = gun("machine_gun", dev.octocraft.war.GunItem.Spec.LMG);
    public static final DeferredItem<dev.octocraft.war.GunItem> MARKSMAN_RIFLE = gun("marksman_rifle", dev.octocraft.war.GunItem.Spec.MARKSMAN);
    public static final DeferredItem<dev.octocraft.war.EquipmentItem> SMALL_ARMS_AMMO = equipment("small_arms_ammo", "infantry", 64);
    public static final DeferredItem<dev.octocraft.war.EquipmentItem> UNIFORM = equipment("uniform", "infantry", 64);
    public static final DeferredItem<dev.octocraft.war.EquipmentItem> MORTAR = equipment("mortar", "artillery", 16);
    public static final DeferredItem<dev.octocraft.war.EquipmentItem> FIELD_GUN = equipment("field_gun", "artillery", 16);
    public static final DeferredItem<dev.octocraft.war.EquipmentItem> ANTI_TANK_GUN = equipment("anti_tank_gun", "artillery", 16);
    public static final DeferredItem<dev.octocraft.war.EquipmentItem> ARTILLERY_SHELLS = equipment("artillery_shells", "artillery", 64);
    public static final DeferredItem<dev.octocraft.war.EquipmentItem> AP_SHELLS = equipment("ap_shells", "artillery", 64);
    public static final DeferredItem<dev.octocraft.war.EquipmentItem> AERIAL_BOMBS = equipment("aerial_bombs", "aircraft", 16);
    public static final DeferredItem<dev.octocraft.war.EquipmentItem> BOMB_500KG = equipment("bomb_500kg", "aircraft", 8);
    public static final DeferredItem<dev.octocraft.war.EquipmentItem> BOMB_1000LB = equipment("bomb_1000lb", "aircraft", 8);
    public static final DeferredItem<dev.octocraft.war.EquipmentItem> BOMB_2000LB = equipment("bomb_2000lb", "aircraft", 4);
    public static final DeferredItem<dev.octocraft.war.EquipmentItem> TRUCK = equipment("truck", "vehicle", 16);
    public static final DeferredItem<dev.octocraft.war.EquipmentItem> ARMOURED_CAR = equipment("armoured_car", "vehicle", 16);
    public static final DeferredItem<dev.octocraft.war.EquipmentItem> TANK = equipment("tank", "vehicle", 16);
    public static final DeferredItem<dev.octocraft.war.EquipmentItem> FIGHTER = equipment("fighter", "aircraft", 16);
    public static final DeferredItem<dev.octocraft.war.EquipmentItem> ATTACK_AIRCRAFT = equipment("attack_aircraft", "aircraft", 16);
    public static final DeferredItem<dev.octocraft.war.EquipmentItem> RECON_AIRCRAFT = equipment("recon_aircraft", "aircraft", 16);
    public static final DeferredItem<dev.octocraft.war.EquipmentItem> BOMBER = equipment("bomber", "aircraft", 16);
    public static final DeferredItem<dev.octocraft.war.EquipmentItem> TRANSPORT_AIRCRAFT = equipment("transport_aircraft", "aircraft", 16);
    public static final DeferredItem<dev.octocraft.war.EquipmentItem> LIGHT_TANK = equipment("light_tank", "vehicle", 16);
    public static final DeferredItem<dev.octocraft.war.EquipmentItem> HEAVY_TANK = equipment("heavy_tank", "vehicle", 16);
    /** warships, built at a naval dockyard and launched from a port (war.navy) */
    public static final DeferredItem<dev.octocraft.war.EquipmentItem> SUBMARINE = equipment("submarine", "naval", 1),
            DESTROYER = equipment("destroyer", "naval", 1), CRUISER = equipment("cruiser", "naval", 1),
            BATTLESHIP = equipment("battleship", "naval", 1), CARRIER = equipment("carrier", "naval", 1),
            LANDING_SHIP = equipment("landing_ship", "naval", 1);
    public static final DeferredItem<dev.octocraft.war.EquipmentItem> TANK_DESTROYER = equipment("tank_destroyer", "vehicle", 16);
    public static final DeferredItem<dev.octocraft.war.EquipmentItem> HALF_TRACK = equipment("half_track", "vehicle", 16);
    public static final DeferredItem<dev.octocraft.war.EquipmentItem> SPAA = equipment("spaa", "vehicle", 16);
    public static final DeferredItem<dev.octocraft.war.EquipmentItem> MOTORCYCLE = equipment("motorcycle", "vehicle", 16);
    public static final DeferredItem<dev.octocraft.war.EquipmentItem> AA_GUN = equipment("aa_gun", "artillery", 16);
    public static final DeferredItem<dev.octocraft.war.GunItem> FLAMETHROWER = gun("flamethrower", dev.octocraft.war.GunItem.Spec.FLAME);
    public static final DeferredItem<dev.octocraft.war.GrenadeItem> HAND_GRENADE =
            ITEMS.registerItem("hand_grenade", dev.octocraft.war.GrenadeItem::new, new Item.Properties().stacksTo(16));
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
        return java.util.List.of(GUN_PARTS, GUN_BARREL, EXPLOSIVES, SHELL_CASINGS, ENGINE, TYRES, ARMOUR_PLATE, AIRFRAME, AERO_ENGINE);
    }

    /** military equipment, by class */
    public static java.util.List<DeferredItem<? extends dev.octocraft.war.EquipmentItem>> equipment() {
        return java.util.List.<DeferredItem<? extends dev.octocraft.war.EquipmentItem>>of(RIFLE, SUBMACHINE_GUN, MACHINE_GUN, MARKSMAN_RIFLE, SMALL_ARMS_AMMO, UNIFORM, FLAMETHROWER, RADIO_SET, MEDICAL_SUPPLIES,
                CAVALRY_HORSE, MORTAR, FIELD_GUN, ANTI_TANK_GUN, AA_GUN, ARTILLERY_SHELLS, AP_SHELLS, TRUCK, MOTORCYCLE, ARMOURED_CAR,
                HALF_TRACK, SPAA, LIGHT_TANK, TANK, HEAVY_TANK, TANK_DESTROYER, FIGHTER, ATTACK_AIRCRAFT, RECON_AIRCRAFT, BOMBER, TRANSPORT_AIRCRAFT, AERIAL_BOMBS, BOMB_500KG, BOMB_1000LB, BOMB_2000LB,
                SUBMARINE, DESTROYER, CRUISER, BATTLESHIP, CARRIER, LANDING_SHIP);
    }

    /** the strategic materials, in chain order (creative tab, docs) */
    public static java.util.List<DeferredItem<Item>> materials() {
        return java.util.List.of(COKE, STEEL_INGOT, CRUDE_OIL, FUEL, BAUXITE, ALUMINA, ALUMINIUM_INGOT, LATEX, RUBBER, WOLFRAMITE, TUNGSTEN, COIN);
    }

    private ModItems() {}
}
