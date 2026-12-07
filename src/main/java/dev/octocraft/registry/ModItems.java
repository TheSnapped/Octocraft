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

    // strategic materials (see docs/RESOURCES.md): made from deposits and processed by heavy industry
    public static final DeferredItem<Item> COKE = ITEMS.registerSimpleItem("coke", new Item.Properties());
    public static final DeferredItem<Item> STEEL_INGOT = ITEMS.registerSimpleItem("steel_ingot", new Item.Properties());
    public static final DeferredItem<Item> ALUMINIUM_INGOT = ITEMS.registerSimpleItem("aluminium_ingot", new Item.Properties());
    public static final DeferredItem<Item> BAUXITE = ITEMS.registerSimpleItem("bauxite", new Item.Properties());
    public static final DeferredItem<Item> ALUMINA = ITEMS.registerSimpleItem("alumina", new Item.Properties());
    public static final DeferredItem<Item> CRUDE_OIL = ITEMS.registerSimpleItem("crude_oil", new Item.Properties());
    public static final DeferredItem<Item> FUEL = ITEMS.registerSimpleItem("fuel", new Item.Properties());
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

    public static final DeferredItem<dev.octocraft.war.EquipmentItem> RIFLE = equipment("rifle", "infantry", 64);
    public static final DeferredItem<dev.octocraft.war.EquipmentItem> SUBMACHINE_GUN = equipment("submachine_gun", "infantry", 64);
    public static final DeferredItem<dev.octocraft.war.EquipmentItem> MACHINE_GUN = equipment("machine_gun", "infantry", 64);
    public static final DeferredItem<dev.octocraft.war.EquipmentItem> SMALL_ARMS_AMMO = equipment("small_arms_ammo", "infantry", 64);
    public static final DeferredItem<dev.octocraft.war.EquipmentItem> UNIFORM = equipment("uniform", "infantry", 64);
    public static final DeferredItem<dev.octocraft.war.EquipmentItem> MORTAR = equipment("mortar", "artillery", 16);
    public static final DeferredItem<dev.octocraft.war.EquipmentItem> FIELD_GUN = equipment("field_gun", "artillery", 16);
    public static final DeferredItem<dev.octocraft.war.EquipmentItem> ANTI_TANK_GUN = equipment("anti_tank_gun", "artillery", 16);
    public static final DeferredItem<dev.octocraft.war.EquipmentItem> ARTILLERY_SHELLS = equipment("artillery_shells", "artillery", 64);
    public static final DeferredItem<dev.octocraft.war.EquipmentItem> TRUCK = equipment("truck", "vehicle", 16);
    public static final DeferredItem<dev.octocraft.war.EquipmentItem> ARMOURED_CAR = equipment("armoured_car", "vehicle", 16);
    public static final DeferredItem<dev.octocraft.war.EquipmentItem> TANK = equipment("tank", "vehicle", 16);
    public static final DeferredItem<dev.octocraft.war.EquipmentItem> FIGHTER = equipment("fighter", "aircraft", 16);
    public static final DeferredItem<dev.octocraft.war.EquipmentItem> BOMBER = equipment("bomber", "aircraft", 16);

    private static DeferredItem<dev.octocraft.war.EquipmentItem> equipment(String name, String cls, int stack) {
        return ITEMS.registerItem(name, p -> new dev.octocraft.war.EquipmentItem(p, cls), new Item.Properties().stacksTo(stack));
    }

    /** war-production components, in chain order */
    public static java.util.List<DeferredItem<Item>> components() {
        return java.util.List.of(GUN_PARTS, GUN_BARREL, EXPLOSIVES, SHELL_CASINGS, ENGINE, TYRES, ARMOUR_PLATE, AIRFRAME, AERO_ENGINE);
    }

    /** military equipment, by class */
    public static java.util.List<DeferredItem<dev.octocraft.war.EquipmentItem>> equipment() {
        return java.util.List.of(RIFLE, SUBMACHINE_GUN, MACHINE_GUN, SMALL_ARMS_AMMO, UNIFORM, MORTAR, FIELD_GUN, ANTI_TANK_GUN,
                ARTILLERY_SHELLS, TRUCK, ARMOURED_CAR, TANK, FIGHTER, BOMBER);
    }

    /** the strategic materials, in chain order (creative tab, docs) */
    public static java.util.List<DeferredItem<Item>> materials() {
        return java.util.List.of(COKE, STEEL_INGOT, CRUDE_OIL, FUEL, BAUXITE, ALUMINA, ALUMINIUM_INGOT, LATEX, RUBBER);
    }

    private ModItems() {}
}
