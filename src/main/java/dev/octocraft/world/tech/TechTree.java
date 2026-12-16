package dev.octocraft.world.tech;

import static dev.octocraft.world.law.Mod.*;
import static dev.octocraft.world.tech.Tech.Branch.*;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Every technology from 1836 to 1918 (docs/TECH_TREE.md). Shares are of the whole nation's work, so they are smaller than
 * the figures of the one trade they stand for. A technology marked coming() waits for its stage.
 */
public final class TechTree {
    private static final Map<String, Tech> BY_ID = new LinkedHashMap<>();
    private static final Map<String, List<Tech>> GIVERS = new HashMap<>();

    private TechTree() {}

    private static Tech t(Tech.Branch b, String id, int year, String title, String what) {
        Tech t = new Tech(b, id, year, title, what);
        if (BY_ID.put(id, t) != null) throw new IllegalStateException("two technologies called " + id);
        return t;
    }

    static {
        // ---- industry
        t(INDUSTRY, "workshops", 1836, "Workshops", "Hand and water power.").start();
        t(INDUSTRY, "factory_steam", 1842, "Factory steam engine", "Steam drives the mills: level II for works, mills, foundries and armouries.").gives("level:2").mod(CIV_OUTPUT, 0.06).had("recipe:steam_engine");
        t(INDUSTRY, "sewing_machine", 1846, "Sewing machine", "Clothing and uniforms by machine.").needs("factory_steam").mod(CIV_OUTPUT, 0.03).mod(MIL_OUTPUT, 0.03);
        t(INDUSTRY, "interchangeable_parts", 1851, "Interchangeable parts", "Gun locks and tools made to gauge.").needs("factory_steam").mod(MIL_OUTPUT, 0.08).mod(CONVERSION, 0.15);
        t(INDUSTRY, "bessemer", 1856, "Bessemer steel", "Cheap steel in minutes.").needs("factory_steam").mod(CIV_OUTPUT, 0.05).mod(MIL_OUTPUT, 0.05);
        t(INDUSTRY, "open_hearth", 1865, "Open-hearth steel", "Better steel, and from scrap.").needs("bessemer").mod(CIV_OUTPUT, 0.04).mod(MIL_OUTPUT, 0.04);
        t(INDUSTRY, "power_station", 1882, "Power station", "Electric light and power for a town.").needs("open_hearth").gives("building:power_station");
        t(INDUSTRY, "electric_smelting", 1886, "Electric smelting", "Reveals bauxite; aluminium.").needs("power_station").gives("resource:bauxite", "recipe:bauxite_mine", "recipe:aluminium");
        t(INDUSTRY, "electric_motors", 1888, "Electric motors", "A motor for every machine: level III.").needs("power_station").gives("level:3");
        t(INDUSTRY, "tool_steel", 1900, "Tool steel", "Reveals chromium and tungsten; machines that cut twice as fast.").needs("electric_motors").mod(CIV_OUTPUT, 0.08).mod(MIL_OUTPUT, 0.08).gives("resource:chromium", "resource:tungsten", "recipe:chromium_mine", "recipe:tungsten_mine", "recipe:tool_steel");
        t(INDUSTRY, "assembly_line", 1913, "Assembly line", "The work comes to the worker: level IV.").needs("tool_steel", "interchangeable_parts").gives("level:4");
        // ---- mining and oil
        t(MINING, "pick_and_shovel", 1836, "Pick and shovel", "Mines dug by hand.").start();
        t(MINING, "mine_pumps", 1840, "Mine pumps", "Steam keeps deep mines dry: level II for mines.").gives("level:2_mine").mod(RESOURCE_OUTPUT, 0.05);
        t(MINING, "rock_drill", 1849, "Rock drill", "Holes for powder, bored by machine.").needs("mine_pumps").mod(RESOURCE_OUTPUT, 0.05);
        t(MINING, "dynamite", 1867, "Dynamite", "Safer and stronger than powder.").needs("rock_drill").mod(RESOURCE_OUTPUT, 0.07).mod(CONSTRUCTION, 0.05);
        t(MINING, "oil_wells", 1870, "Oil wells", "Reveals oil; lamp oil for every house.").needs("rock_drill").gives("resource:oil", "recipe:oil_well", "recipe:kerosene");
        t(MINING, "nickel_steel", 1889, "Nickel steel", "Reveals nickel; tougher armour.").needs("open_hearth").gives("resource:nickel", "recipe:nickel_mine", "recipe:nickel_steel");
        t(MINING, "petrol_refining", 1890, "Petrol refining", "Motor spirit from oil.").needs("oil_wells").gives("recipe:petrol");
        t(MINING, "oil_cracking", 1913, "Oil cracking", "More petrol from the same oil.").needs("petrol_refining", "electric_motors").gives("recipe:petrol_cracking");
        // ---- farming and food
        t(FARMING, "crop_rotation", 1836, "Crop rotation", "Clover, roots and corn in turn.").start();
        t(FARMING, "steel_plough", 1840, "Steel plough and reaper", "More land with fewer hands.").mod(RESOURCE_OUTPUT, 0.04).mod(WORKFORCE, 0.02);
        t(FARMING, "superphosphate", 1843, "Guano and superphosphate", "Fertiliser from overseas.").mod(RESOURCE_OUTPUT, 0.04).had("recipe:guano_diggings");
        t(FARMING, "tinned_food", 1850, "Tinned food", "Rations that keep.").mod(SUPPLY, 0.08);
        t(FARMING, "barbed_wire_fencing", 1866, "Barbed wire fencing", "Herds without herdsmen.").needs("steel_plough").mod(RESOURCE_OUTPUT, 0.03);
        t(FARMING, "refrigeration", 1877, "Refrigeration", "Meat from across the sea.").needs("tinned_food").mod(GROWTH, 0.08).mod(HAPPINESS, 0.02);
        t(FARMING, "tractor", 1892, "Tractor", "Farms with petrol in store grow a quarter more.").needs("steel_plough", "petrol_engine").gives("machine:tractor");
        t(FARMING, "synthetic_fertiliser", 1909, "Synthetic fertiliser", "Bread from air: fields dressed with it yield 30% more.").needs("superphosphate", "power_station").gives("recipe:synthetic_fertiliser");
        // ---- transport
        t(TRANSPORT, "cart_roads", 1836, "Cart roads and clippers", "Wagons by land, sail by sea.").start("recipe:clipper", "recipe:supply_wagon");
        t(TRANSPORT, "macadam", 1838, "Macadam roads", "Roads of rolled stone, good in any weather.").mod(SUPPLY, 0.04).had("road:paved_road");
        t(TRANSPORT, "railways", 1840, "Railways", "Stations, track and locomotives.").had("building:railway_station", "road:railway", "recipe:rails");
        t(TRANSPORT, "steam_shipping", 1845, "Steam shipping", "Ships that keep a timetable.").needs("factory_steam").had("recipe:steam_clipper");
        t(TRANSPORT, "supply_corps", 1855, "Supply corps", "Soldiers whose work is the army's bread.").needs("macadam").mod(SUPPLY, 0.10);
        t(TRANSPORT, "steel_rails", 1860, "Steel rails", "Heavier, faster trains.").needs("railways", "bessemer").mod(SUPPLY, 0.05).mod(CIV_OUTPUT, 0.02);
        t(TRANSPORT, "air_brakes", 1869, "Air brakes and couplings", "Longer trains that can stop.").needs("steel_rails").mod(SUPPLY, 0.05).mod(CIV_OUTPUT, 0.02);
        t(TRANSPORT, "cargo_cranes", 1880, "Cargo cranes", "Steam cranes on the quays.").needs("steam_shipping").mod(INCOME, 0.04);
        t(TRANSPORT, "petrol_engine", 1886, "Petrol engine", "Small, light and strong.").needs("oil_wells", "interchangeable_parts").gives("recipe:petrol_engine");
        t(TRANSPORT, "lorry", 1896, "Lorry", "Three tons at twice a cart's speed.").needs("petrol_engine", "petrol_refining").gives("recipe:lorry", "carrier:lorry");
        t(TRANSPORT, "tarmac", 1902, "Tarmac roads", "Roads for motors.").needs("macadam", "petrol_refining").gives("road:tarmac_road");
        t(TRANSPORT, "motor_pool", 1907, "Motor pool", "The army's supplies go by lorry.").needs("lorry", "supply_corps").gives("machine:motor_pool").mod(SUPPLY, 0.12);
        t(TRANSPORT, "oil_fired_ships", 1912, "Oil-fired ships", "Faster, with fewer stokers.").needs("steam_shipping", "petrol_refining").gives("carrier:oil_steamer");
        t(TRANSPORT, "heavy_lorry", 1914, "Heavy lorry", "Five tons, or a gun on tow.").needs("lorry", "assembly_line").gives("recipe:heavy_lorry", "carrier:heavy_lorry");
        // ---- towns
        t(TOWNS, "timber_and_brick", 1836, "Timber and brick", "As our fathers built.").start();
        t(TOWNS, "gas_lighting", 1845, "Gas lighting", "Streets lit at night.").mod(HAPPINESS, 0.03).mod(CIV_OUTPUT, 0.02);
        t(TOWNS, "sewers", 1848, "Sewers and piped water", "The end of the cholera.").mod(GROWTH, 0.12).mod(HAPPINESS, 0.02);
        t(TOWNS, "iron_frames", 1857, "Iron frames", "Mills and stations of iron and glass.").needs("bessemer").mod(CONSTRUCTION, 0.08);
        t(TOWNS, "reinforced_concrete", 1867, "Reinforced concrete", "Stone poured round iron.").needs("iron_frames").mod(CONSTRUCTION, 0.10);
        t(TOWNS, "steel_frames", 1885, "Steel frames and lifts", "Houses that go up, not out: brick housing holds 40% more.").needs("iron_frames", "power_station").gives("machine:steel_frame");
        t(TOWNS, "electric_trams", 1890, "Electric trams", "Workers live further from their work.").needs("power_station").mod(HAPPINESS, 0.04).mod(WORKFORCE, 0.03);
        t(TOWNS, "building_machinery", 1905, "Building machinery", "Mixers, cranes and excavators.").needs("reinforced_concrete", "petrol_engine").mod(CONSTRUCTION, 0.18);
        // ---- science, health, government
        t(SCIENCE, "village_schools", 1836, "Village schools", "Reading, writing and sums.").start("building:school");
        t(SCIENCE, "telegraph", 1844, "Telegraph", "News in minutes, not days.").mod(PP_GAIN, 0.05).mod(ORGANISATION, 0.03).had("unit:radio_company");
        t(SCIENCE, "nursing", 1847, "Anaesthetics and nursing", "More of the wounded come back.").mod(UNIT_EXPERIENCE, 0.05).mod(GROWTH, 0.04);
        t(SCIENCE, "university", 1850, "University", "A second technology can be researched at a time.").mod(WORKER_SKILL, 0.03);
        t(SCIENCE, "banking", 1855, "Modern banking", "Savings put to work.").mod(INCOME, 0.08);
        t(SCIENCE, "antiseptics", 1867, "Antiseptics", "Carbolic acid, and clean hands.").needs("nursing").mod(GROWTH, 0.08);
        t(SCIENCE, "compulsory_schooling", 1870, "Compulsory schooling", "Research +25%.").needs("university").mod(WORKER_SKILL, 0.04);
        t(SCIENCE, "telephone", 1876, "Telephone", "A minister can ask, and be answered.").needs("telegraph").mod(PP_GAIN, 0.08);
        t(SCIENCE, "social_insurance", 1883, "Social insurance", "Sickness and old age provided for.").needs("banking").mod(HAPPINESS, 0.06).mod(INCOME, -0.02);
        t(SCIENCE, "vaccination", 1885, "Vaccination", "Children who live.").needs("antiseptics").mod(GROWTH, 0.12);
        t(SCIENCE, "laboratory", 1890, "Industrial laboratory", "Research +25%, and a third technology at a time.").needs("university", "power_station").mod(WORKER_SKILL, 0.03);
        t(SCIENCE, "wireless", 1901, "Wireless", "Orders without a wire.").needs("telephone").mod(ORGANISATION, 0.05);
        // ---- politics: each idea opens a government, some also laws only that government may pass (Laws, LawLevel#idea)
        t(POLITICS, "crown_and_parliament", 1836, "Crown and parliament", "Kings, charters and assemblies: the governments every nation knows.").start();
        t(POLITICS, "liberalism", 1840, "Liberalism", "Free speech, free contract and a crown that answers to the ballot.").gives("law:parliamentary_monarchy").mod(PP_GAIN, 0.04).mod(INCOME, 0.03);
        t(POLITICS, "republicanism", 1841, "Republicanism", "No crown at all: a president, or a parliament above everyone.").gives("law:presidential_republic", "law:parliamentary_republic");
        t(POLITICS, "socialism", 1842, "Early socialism", "Owen, Fourier and the model village.").mod(HAPPINESS, 0.02);
        t(POLITICS, "nationalism", 1848, "Nationalism", "The springtime of nations: one people, one state.").needs("liberalism").gives("law:nation_state").mod(WAR_SUPPORT, 0.05);
        t(POLITICS, "federalism", 1848, "Federalism", "States and cantons that keep their own house under one roof.").needs("republicanism").gives("law:federal_republic").mod(GROWTH, 0.03);
        t(POLITICS, "communism", 1848, "Communism", "The Manifesto: the works and the land held in common.").needs("socialism").gives("law:communism", "law:planned_economy");
        t(POLITICS, "anarchism", 1851, "Anarchism", "No masters: towns that govern themselves and federate.").needs("socialism").gives("law:free_communes");
        t(POLITICS, "universal_suffrage", 1867, "Universal suffrage", "Every citizen a voter: the democratic republic.").needs("liberalism", "republicanism").gives("law:democratic_republic", "law:free_enterprise").mod(STABILITY, 0.05).mod(HAPPINESS, 0.02);
        t(POLITICS, "social_democracy", 1875, "Social democracy", "Reform by the ballot, not the barricade.").needs("socialism", "universal_suffrage").gives("law:social_democracy", "law:welfare_state");
        t(POLITICS, "corporatism", 1891, "Corporatism", "Masters and men in one guild, under the state.").needs("nationalism").gives("law:corporate_state");
        t(POLITICS, "syndicalism", 1895, "Syndicalism", "The unions run the works, and the country.").needs("anarchism").gives("law:syndicalist_union", "law:workers_management");
        t(POLITICS, "technocracy", 1911, "Technocracy", "Scientific management, from the workshop to the ministry.").needs("corporatism", "university").gives("law:technocracy", "law:scientific_management");
        t(POLITICS, "fascism", 1915, "Fascism", "One party and one leader: everything for the state and its wars.").needs("corporatism", "syndicalism").gives("law:fascism", "law:war_corporations", "law:party_militia");
        t(POLITICS, "bolshevism", 1917, "Bolshevism", "All power to the soviets, and an army of workers and peasants.").needs("communism").gives("law:red_army").mod(PP_GAIN, 0.05);
        // ---- infantry
        t(INFANTRY, "smoothbore", 1836, "Smoothbore musket", "Volleys at eighty paces, then the bayonet.").start("recipe:musket", "unit:militia");
        t(INFANTRY, "rifle_musket", 1849, "Rifle-musket", "Enfield, Springfield, Lorenz: aimed fire at 300 paces.").had("recipe:rifle");
        t(INFANTRY, "sharpshooters", 1857, "Sharpshooters", "Picked shots ahead of the line; regiments learn to skirmish.").needs("rifle_musket").had("unit:rifle_company", "manual:skirmish");
        t(INFANTRY, "gatling", 1862, "Gatling gun", "Six barrels and a crank.").needs("interchangeable_parts").had("unit:gatling_section");
        t(INFANTRY, "breech_loader", 1866, "Breech-loader", "Loaded lying down, five shots a minute.").needs("rifle_musket", "interchangeable_parts").had("recipe:steel_cartridges").mod(UNIT_QUALITY, 0.05);
        t(INFANTRY, "magazine_rifle", 1886, "Magazine rifle", "Smokeless, eight rounds without loading.").needs("breech_loader", "open_hearth").gives("recipe:magazine_rifle");
        t(INFANTRY, "machine_gun", 1889, "Machine gun", "One gun fires like a company.").needs("magazine_rifle").gives("recipe:machine_gun", "unit:mg_company");
        t(INFANTRY, "general_staff", 1860, "General staff", "War planned in peace.").mod(ORGANISATION, 0.05).mod(TRAINING_SPEED, 0.08);
        t(INFANTRY, "front_lines", 1870, "Front lines", "The staff shares a whole front out among its regiments.").needs("general_staff", "telegraph").gives("order:front_lines");
        t(INFANTRY, "permanent_divisions", 1890, "Permanent divisions", "All arms under one command.").needs("general_staff").gives("unit:division_staff", "order:divisions");
        t(INFANTRY, "grenades", 1915, "Grenades", "For the next traverse.").needs("machine_gun").gives("recipe:hand_grenade");
        t(INFANTRY, "trench_mortar", 1915, "Trench mortar", "Shells that fall straight down.").needs("grenades").gives("recipe:trench_mortar", "unit:mortar_company");
        t(INFANTRY, "storm_troops", 1917, "Storm troops", "Small groups that pass strong points by.").needs("trench_mortar").gives("unit:storm_company");
        // ---- artillery and works
        t(ARTILLERY, "bronze_cannon", 1836, "Bronze cannon", "Round shot and canister.").start("recipe:bronze_cannon", "recipe:iron_cannon");
        t(ARTILLERY, "earthworks", 1836, "Earthworks", "Redans, rifle pits and star forts.").start();
        t(ARTILLERY, "rifled_guns", 1855, "Rifled guns", "Twice as far and far truer.").needs("factory_steam").had("recipe:rifled_gun", "recipe:shells");
        t(ARTILLERY, "steel_guns", 1864, "Steel breech-loading guns", "Krupp's answer.").needs("rifled_guns", "bessemer").mod(UNIT_QUALITY, 0.05);
        t(ARTILLERY, "field_entrenchments", 1864, "Field entrenchments", "Regiments dig real trenches; lines can be drawn.").needs("rifle_musket").gives("order:trench_rifle");
        t(ARTILLERY, "barbed_wire", 1874, "Barbed wire", "It stops horse and man alike.").needs("field_entrenchments", "barbed_wire_fencing").gives("recipe:barbed_wire", "order:trench_wire");
        t(ARTILLERY, "ring_forts", 1885, "Ring forts", "Concrete and steel turrets.").needs("reinforced_concrete").gives("building:ring_fort");
        t(ARTILLERY, "quick_firing", 1897, "Quick-firing gun", "Twelve shells a minute.").needs("steel_guns", "nickel_steel").gives("recipe:qf_gun", "unit:qf_battery");
        t(ARTILLERY, "heavy_howitzer", 1909, "Heavy howitzer", "Over the hill and into the trench.").needs("quick_firing").gives("recipe:heavy_howitzer", "unit:heavy_howitzer_battery");
        t(ARTILLERY, "trench_systems", 1914, "Trench systems", "Three lines deep, wired and dug in.").needs("field_entrenchments", "barbed_wire", "machine_gun").gives("order:trench_system");
        t(ARTILLERY, "siege_howitzer", 1914, "Siege howitzer", "It breaks fortresses.").needs("heavy_howitzer").gives("recipe:siege_howitzer", "unit:siege_howitzer_battery");
        t(ARTILLERY, "anti_aircraft", 1915, "Anti-aircraft gun", "The sky is no shelter.").needs("quick_firing").gives("recipe:anti_aircraft_gun", "unit:aa_battery");
        t(ARTILLERY, "deep_defence", 1916, "Deep defence", "Pillboxes and deep shelters.").needs("trench_systems", "reinforced_concrete").gives("order:trench_deep");
        t(ARTILLERY, "long_range_gun", 1916, "Long-range heavy gun", "Railheads are no longer safe.").needs("heavy_howitzer").gives("recipe:long_range_gun", "unit:long_range_battery");
        // ---- navy: each tier a transport, a light and a heavy ship
        t(NAVY, "sail_navy", 1836, "Sailing navy", "Frigates and men-of-war.").start("recipe:frigate", "recipe:man_of_war");
        t(NAVY, "steam_corvette", 1855, "Steam corvette", "The frigate's successor.").needs("steam_shipping").gives("recipe:steam_corvette");
        t(NAVY, "ironclad", 1860, "Ironclad", "Shot bounces off.").needs("steam_shipping", "bessemer").had("recipe:ironclad");
        t(NAVY, "monitor", 1862, "Monitor", "A turret on a raft, to guard a coast.").needs("ironclad").had("recipe:monitor");
        t(NAVY, "steel_steamer", 1881, "Steel steamer", "A regiment in one ship.").needs("steam_shipping", "open_hearth").gives("recipe:steel_steamer");
        t(NAVY, "torpedo_cruiser", 1886, "Torpedo cruiser", "A small ship that can sink a great one.").needs("steel_steamer", "steam_corvette").gives("recipe:torpedo_cruiser");
        t(NAVY, "battleship", 1892, "Battleship", "Steel armour and turrets fore and aft.").needs("steel_steamer", "ironclad", "nickel_steel").gives("recipe:battleship");
        t(NAVY, "sea_mines", 1898, "Sea mines", "A door that can be shut.").needs("torpedo_cruiser").gives("recipe:sea_mines");
        t(NAVY, "submarine", 1906, "Submarine", "Unseen until it is too late.").needs("torpedo_cruiser", "petrol_engine").gives("recipe:submarine");
        t(NAVY, "dreadnought", 1906, "Dreadnought", "All big guns, and turbines.").needs("battleship").gives("recipe:dreadnought");
        t(NAVY, "destroyer", 1907, "Destroyer", "It hunts torpedo boats, and submarines.").needs("torpedo_cruiser").gives("recipe:destroyer");
        t(NAVY, "troopship", 1912, "Troopship", "A brigade at eighteen knots.").needs("steel_steamer", "oil_fired_ships").gives("recipe:troopship");
        // ---- motor war and air
        t(MOTOR, "balloon", 1870, "Observation balloon", "Eyes for the guns.").needs("telegraph").gives("recipe:observation_balloon", "unit:balloon_company");
        t(MOTOR, "aeroplane", 1909, "Aeroplane", "It sees behind the hill. Opens the Air tab on the map.").needs("petrol_engine").gives("order:air_service", "building:airfield", "recipe:aeroplane", "recipe:aerial_bombs");
        t(MOTOR, "armoured_car", 1914, "Armoured car", "A machine gun at a gallop.").needs("lorry", "machine_gun").gives("recipe:armoured_car", "unit:armoured_car_troop");
        t(MOTOR, "fighter", 1915, "Fighter", "It shoots through its own propeller.").needs("aeroplane", "machine_gun").gives("recipe:fighter_plane");
        t(MOTOR, "bomber", 1917, "Bomber", "Two engines, and the war comes to the towns.").needs("fighter", "electric_smelting").gives("recipe:bomber_plane");
        t(MOTOR, "tank", 1916, "Tank", "Over the wire.").needs("armoured_car", "open_hearth").gives("recipe:tank", "unit:tank_company");
        t(MOTOR, "light_tank", 1917, "Light tank", "A turret, two men, and many of them.").needs("tank").gives("recipe:light_tank", "unit:light_tank_company");
        // ---- uniforms and dress
        t(DRESS, "line_uniform", 1836, "Line uniform", "Shakos, tailcoats and crossed belts.").start("recipe:uniform");
        t(DRESS, "homespun", 1836, "Homespun", "Smocks, bonnets and shawls.").start();
        t(DRESS, "field_tunic", 1854, "Field tunic", "Tunics, kepis and spiked helmets.").needs("sewing_machine").had("look:soldier_1854").mod(ORGANISATION, 0.02);
        t(DRESS, "ready_made", 1855, "Ready-made clothing", "Frock coats and wide skirts for all.").needs("sewing_machine").had("look:citizen_1855").mod(HAPPINESS, 0.02);
        t(DRESS, "department_stores", 1890, "Department stores", "Suits, bowlers and high collars.").needs("ready_made", "electric_motors").gives("look:citizen_1890").mod(HAPPINESS, 0.02);
        t(DRESS, "khaki", 1898, "Khaki and field grey", "Harder to see, harder to hit.").needs("field_tunic", "electric_motors").gives("look:soldier_1914").mod(UNIT_QUALITY, 0.03);
        t(DRESS, "modern_dress", 1912, "Modern dress", "Plain suits and shorter skirts.").needs("department_stores").gives("look:citizen_1912").mod(HAPPINESS, 0.02);
        t(DRESS, "trench_dress", 1916, "Trench dress", "Steel helmets and greatcoats.").needs("khaki").gives("look:soldier_1916").mod(UNIT_QUALITY, 0.03);

        for (Tech t : BY_ID.values()) {
            for (String n : t.needs) if (!BY_ID.containsKey(n)) throw new IllegalStateException(t.id + " needs unknown " + n);
            for (String g : t.gives) GIVERS.computeIfAbsent(g, k -> new ArrayList<>()).add(t);
        }
    }

    public static Map<String, Tech> all() { return Collections.unmodifiableMap(BY_ID); }

    public static Tech get(String id) { return BY_ID.get(id); }

    /** the technologies that give leave to use {@code key}; empty: it needs none */
    public static List<Tech> givers(String key) { return GIVERS.getOrDefault(key, List.of()); }
}
