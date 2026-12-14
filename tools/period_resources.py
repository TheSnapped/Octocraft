"""1830s raw materials, more farming, forest and sea goods, and manufactured goods (after tools/period_economy.py).

    python tools/period_resources.py               everything below
    python tools/period_resources.py --deposits    only the resource_deposit files (and the low-grade fields)

Writes resource_deposit/<r>.json (real 1850-1880 workings and growing regions; see docs/RESOURCES.md),
town_building/<b>.json, item models, lang names, and adds to the food and luxury supplies. Icons:
tools/gen_period_items.py. Java registrations: ModItems (PERIOD_RESOURCES). The buildings, models and lang have
since been changed elsewhere, so a full run now overwrites newer work: use --deposits to change only the deposits.
Vanilla items are used where Minecraft has them: raw_gold, gold_ingot, gunpowder, paper, hay_block, leather.
Structures are placeholders until the 1830s building redo.
"""
import json, os
from period_economy import save, structure_for, d, DATA, ASSETS, recipe

MINE = 'octocraft:resources/coal_mine'
PIT = 'octocraft:resources/bauxite_mine'
PLANTATION = 'octocraft:resources/rubber_plantation'
FARM = 'octocraft:food/wheat_farm'
PASTURE = 'octocraft:food/livestock_farm'
SHORE = 'octocraft:food/fishery'
CAMP = 'octocraft:industry/sawmill'
KILN = 'octocraft:industry/charcoal_kiln'
WORKS = 'octocraft:industry/brickworks'
FOUNDRY = 'octocraft:industry/iron_foundry'
FACTORY = 'octocraft:industry/clothing_factory'
DEPOT = 'octocraft:industry/supply_depot'


def f(name, lon, lat, km, rich, found):
    """a deposit first found (or first opened) in 1850-1900: shown on the map as "found <year>"."""
    x = d(name, lon, lat, km, rich)
    x['discovered'] = found
    return x


# 1850-1880 workings and growing regions; fields found 1850-1900 carry their year. Richness: the period's leading
# districts are the richest; small real workings in Europe and North America are kept at 0.4-1.0 for playability.
DEPOSITS = {
    # ---- mining
    'gold': ('Gold', '#E8C440', [
        d('California Mother Lode', -120.6, 38.5, 150, 2.6), f('Victoria (Ballarat, Bendigo)', 144.0, -37.2, 120, 2.5, 1851),
        f('New South Wales (Bathurst)', 149.5, -33.4, 100, 1.2, 1851), f('Otago', 169.5, -45.5, 100, 1.2, 1861),
        f('Fraser River and Cariboo', -121.5, 52.5, 150, 1.2, 1858), f('Colorado (Pikes Peak)', -105.5, 39.8, 80, 1.0, 1858),
        f('Montana (Bannack, Alder Gulch)', -112.5, 45.5, 100, 0.9, 1862), f('Black Hills', -103.6, 44.0, 50, 1.0, 1874),
        f('Queensland (Gympie, Charters Towers)', 146.3, -20.1, 120, 1.0, 1867), f('Witwatersrand', 28.0, -26.2, 60, 2.0, 1886),
        f('Kalgoorlie and Coolgardie', 121.3, -30.9, 60, 1.4, 1892), f('Klondike', -139.0, 64.0, 80, 1.2, 1896),
        f('Nova Scotia', -63.0, 44.9, 50, 0.4, 1861),
        d('Minas Gerais', -43.9, -19.9, 200, 1.2), d('Southern Urals (Miass)', 60.1, 55.0, 200, 1.4), d('Siberia (Yenisei)', 92.0, 58.0, 300, 1.2),
        d('Lena (Bodaibo)', 114.2, 58.0, 120, 1.2),
        d('Georgia gold belt (Dahlonega)', -84.0, 34.5, 70, 0.5), d('North Carolina (Charlotte)', -80.8, 35.3, 70, 0.4),
        d('Gold Coast (Ashanti)', -1.6, 6.5, 150, 1.0), d('Bambuk and Bure', -10.0, 12.5, 150, 0.8), d('Choco (New Granada)', -76.6, 5.7, 120, 0.8),
        d('Transylvania', 23.0, 46.2, 70, 0.8), d('Sofala and Manica', 33.0, -19.0, 150, 0.6), d('Sumatra and Borneo', 101.5, -0.5, 200, 0.6),
    ]),
    'silver': ('Silver', '#C8CCD4', [
        f('Comstock Lode', -119.65, 39.3, 30, 2.6, 1859), f('Leadville', -106.3, 39.25, 30, 1.6, 1877),
        f('Utah (Bingham, Park City)', -111.8, 40.6, 50, 0.8, 1863), d('Batopilas', -107.75, 27.0, 30, 0.8),
        d('Zacatecas', -102.6, 22.8, 100, 2.2), d('Guanajuato', -101.3, 21.0, 80, 2.0), d('Real del Monte', -98.7, 20.1, 50, 1.2),
        d('Potosi', -65.75, -19.6, 80, 1.4), d('Huanchaca (Pulacayo)', -66.7, -20.4, 30, 1.2), f('Caracoles', -69.0, -23.0, 30, 1.0, 1870),
        d('Cerro de Pasco', -76.25, -10.7, 70, 1.4), d('Copiapo (Chanarcillo)', -70.3, -27.4, 80, 1.2), f('Broken Hill', 141.45, -31.95, 30, 1.6, 1883),
        d('Harz', 10.6, 51.8, 50, 0.8), d('Erzgebirge (Freiberg)', 13.3, 50.9, 60, 1.0), d('Pribram', 14.0, 49.7, 25, 1.0), d('Kongsberg', 9.65, 59.7, 30, 0.8),
        d('Nerchinsk', 117.0, 51.0, 120, 0.6), d('Altai (Zmeinogorsk)', 82.2, 51.2, 90, 0.8), d('Iwami Ginzan', 132.4, 35.1, 30, 0.4),
    ]),
    'tin': ('Tin', '#B8B4A8', [
        d('Cornwall', -5.2, 50.25, 60, 2.4), d('Bangka', 106.1, -2.2, 80, 2.0), f('Billiton', 107.9, -2.85, 30, 1.2, 1851),
        d('Malay tin fields (Larut, Kinta, Selangor)', 101.3, 4.0, 150, 1.8),
        d('Erzgebirge (Bohemia, Saxony)', 13.0, 50.5, 60, 0.8), d('Oruro (Bolivia)', -67.1, -17.95, 90, 1.0), d('Yunnan (Gejiu)', 103.15, 23.35, 60, 1.2),
        d('Phuket and southern Siam', 98.4, 8.0, 80, 0.8), f('Mount Bischoff (Tasmania)', 145.5, -41.4, 20, 1.2, 1871),
        f('New England and Stanthorpe', 151.5, -29.2, 60, 0.8, 1872), d('Galicia (Spain)', -8.0, 42.3, 50, 0.4),
        f('Harney Peak (Black Hills)', -103.5, 43.9, 20, 0.3, 1883),
    ]),
    'lead': ('Lead', '#6E7282', [
        d('Linares and La Carolina', -3.65, 38.1, 50, 2.2), d('Cartagena and Mazarron', -1.1, 37.6, 30, 1.6),
        d('Sierra de Gador and Almagrera', -2.3, 37.1, 50, 1.2), d('North Pennines (Alston, Weardale)', -2.2, 54.75, 50, 2.0),
        d('Derbyshire', -1.7, 53.2, 30, 0.9), d('Cardiganshire', -3.8, 52.4, 40, 0.9), d('Flintshire and Halkyn', -3.2, 53.25, 25, 1.0),
        d('Isle of Man (Laxey, Foxdale)', -4.5, 54.23, 15, 0.8), d('Leadhills and Wanlockhead', -3.77, 55.42, 15, 0.7),
        d('Harz', 10.4, 51.8, 50, 1.4), d('Eifel (Mechernich)', 6.65, 50.6, 30, 1.0), d('Upper Silesia (Tarnowitz)', 18.9, 50.4, 40, 1.2),
        d('Sardinia (Iglesiente, Montevecchio)', 8.6, 39.4, 60, 1.4), d('Laurium', 24.05, 37.72, 20, 1.0), d('Pontgibaud', 2.85, 45.83, 20, 0.6),
        d('Bleiberg (Carinthia)', 13.7, 46.62, 20, 0.8),
        d('Upper Mississippi (Galena)', -90.4, 42.4, 100, 1.8), d('Southeast Missouri (Bonne Terre, Mine La Motte)', -90.6, 37.8, 60, 1.6),
        d('Joplin and Granby', -94.4, 37.0, 35, 1.0), f('Leadville', -106.3, 39.25, 25, 1.0, 1877), d('Wythe County (Austinville)', -80.9, 36.85, 20, 0.6),
    ]),
    'zinc': ('Zinc', '#A6B4B8', [
        d('Upper Silesia', 18.9, 50.35, 50, 2.5), d('Vieille Montagne (Moresnet)', 6.0, 50.72, 25, 2.0), d('Carinthia (Bleiberg)', 13.7, 46.62, 20, 0.8),
        d('Somerset (Mendips)', -2.7, 51.28, 20, 0.4), d('Sardinia (Iglesias calamine)', 8.5, 39.3, 30, 1.0), f('Santander (Reocin)', -4.08, 43.37, 20, 1.2, 1856),
        d('Franklin and Sterling Hill (New Jersey)', -74.58, 41.12, 15, 1.2), d('Joplin and the Tri-State', -94.5, 37.1, 30, 0.8),
        d('Wisconsin (Mineral Point)', -90.2, 42.85, 30, 0.6),
    ]),
    'sulphur': ('Sulphur', '#E8DA48', [
        d('Sicily (Caltanissetta, Agrigento)', 13.9, 37.45, 90, 2.6), d('Romagna (Cesena)', 12.2, 44.05, 40, 0.8), d('Solfatara (Pozzuoli)', 14.1, 40.83, 15, 0.4),
        d('Huelva pyrites (Tharsis, Rio Tinto)', -6.85, 37.65, 50, 1.4), f('Meggen pyrites (Sauerland)', 8.1, 51.15, 15, 0.8, 1853),
        d('Chessy and Saint-Bel pyrites', 4.55, 45.85, 15, 0.6), d('Hellin (Murcia)', -1.7, 38.5, 20, 0.6), d('Swoszowice (Cracow)', 19.95, 49.98, 15, 0.4),
        d('Iceland', -16.8, 65.6, 60, 0.6), d('Mount Ararat and Persia', 44.3, 39.7, 120, 0.4), d('Java volcanoes', 114.2, -8.05, 120, 0.6),
        d('Japan (Hokkaido, Kyushu)', 141.0, 43.0, 200, 0.6),
        f('Calcasieu (Louisiana)', -93.38, 30.23, 20, 0.8, 1865), f('Sulphur Bank (Clear Lake)', -122.67, 39.0, 15, 0.5, 1865),
        d('Louisa County pyrites (Virginia)', -77.9, 37.95, 20, 0.5), d('Popocatepetl', -98.62, 19.02, 20, 0.5),
    ]),
    'saltpetre': ('Saltpetre', '#F0F0E4', [
        d('Bihar (Tirhut and Saran)', 85.4, 26.0, 200, 2.6), d('Tarapaca nitrate pampa', -69.8, -20.2, 150, 2.0),
        f('Antofagasta nitrate (Salar del Carmen)', -70.2, -23.6, 80, 1.4, 1866), d('Ceylon caves', 80.7, 7.3, 60, 0.4),
        d('Kentucky caves (Mammoth Cave)', -86.1, 37.2, 80, 0.6), d('Southern nitre caves (Tennessee, Alabama)', -86.0, 35.0, 80, 0.5),
        d('Spain (Aragon, La Mancha)', -1.5, 40.5, 200, 0.6), d('Hungary', 20.5, 47.0, 150, 0.5), d('Touraine (nitre cellars)', 0.7, 47.3, 80, 0.4),
        d('Ukraine (Poltava kurgans)', 34.5, 49.6, 100, 0.5),
        d('Egypt (Upper Egypt)', 32.5, 26.0, 120, 0.4), d('Shandong and Hebei', 116.5, 37.0, 200, 0.6),
    ]),
    'salt': ('Salt', '#F4F4F0', [
        d('Cheshire', -2.5, 53.25, 40, 2.2), d('Wieliczka and Bochnia', 20.1, 49.98, 30, 2.0), d('Salzkammergut', 13.6, 47.7, 50, 1.6),
        d('Lorraine (Dieuze)', 6.7, 48.8, 40, 1.2), d('Halle and Stassfurt', 11.8, 51.6, 60, 1.4), d('Cardona', 1.68, 41.9, 30, 0.8),
        d('Bay of Biscay salt marshes', -1.2, 46.2, 80, 1.0), d('Lake Baskunchak and Elton', 46.9, 48.2, 80, 1.4), d('Perm (Solikamsk)', 56.75, 59.65, 70, 1.2),
        d('Zigong (Sichuan brine)', 104.8, 29.35, 60, 1.8), d('Changlu (Hebei coast)', 117.5, 38.8, 120, 1.4), d('Salt Range (Khewra)', 73.0, 32.65, 80, 1.6),
        d('Onondaga (Syracuse)', -76.15, 43.05, 40, 1.2), d('Kanawha Valley', -81.6, 38.3, 50, 0.8), f('Saginaw', -83.95, 43.42, 30, 0.8, 1859),
        f('Goderich', -81.7, 43.74, 20, 0.6, 1866), f('Avery Island', -91.9, 29.9, 15, 0.6, 1862),
        d('Cape Verde and Senegal', -16.5, 14.5, 150, 0.4), d('Taoudenni (Sahara)', -3.98, 22.68, 60, 0.6),
    ]),
    'kaolin': ('China Clay', '#F2EDE2', [
        d('Jingdezhen (Gaoling)', 117.2, 29.3, 60, 2.5), d('Arita', 129.9, 33.2, 30, 1.2), d('Limoges (Saint-Yrieix)', 1.2, 45.5, 40, 1.4),
        d('Cornwall (St Austell)', -4.8, 50.35, 25, 1.6), d('Meissen and Saxony', 13.47, 51.16, 40, 1.0), d('Bohemia (Karlsbad)', 12.87, 50.23, 40, 0.8),
    ]),
    # ---- farming
    'olives': ('Olive Groves', '#7E8F3C', [
        d('Andalusia', -4.5, 37.6, 160, 2.5), d('Apulia', 16.8, 40.9, 120, 2.0), d('Tuscany and Liguria', 10.0, 43.6, 100, 1.2), d('Sicily', 14.2, 37.5, 110, 1.2),
        d('Provence', 6.0, 43.6, 80, 1.0), d('Greece and the Morea', 22.3, 37.8, 130, 1.4), d('Crete', 24.9, 35.25, 60, 1.0), d('Anatolian coast', 27.5, 38.5, 140, 1.2),
        d('Syria and Palestine', 35.8, 33.5, 140, 1.0), d('Tunisia (Sfax, Sahel)', 10.6, 35.2, 120, 1.4), d('Portugal', -8.3, 39.5, 120, 1.0),
    ]),
    'cattle': ('Cattle Ranges', '#8A5A34', [
        d('Pampas (Buenos Aires)', -59.5, -35.5, 300, 2.5), d('Banda Oriental (Uruguay)', -56.0, -33.0, 200, 2.0), d('Rio Grande do Sul', -53.5, -30.0, 200, 1.6),
        d('Venezuelan llanos', -67.5, 8.0, 250, 1.4), d('Texas and northern Mexico', -98.5, 28.5, 300, 2.0), d('Great Plains open range', -101.0, 40.0, 350, 1.4),
        d('Hungarian Plain', 20.0, 47.0, 150, 1.0), d('Ukrainian steppe', 34.0, 47.5, 300, 1.2), d('Ireland', -8.0, 53.0, 150, 1.0),
        d('New South Wales and Queensland', 149.5, -29.0, 300, 1.0),
    ]),
    'jute': ('Jute', '#B89A5C', [d('Eastern Bengal', 90.4, 23.8, 200, 2.5), d('Assam valley', 92.0, 26.3, 120, 0.6)]),
    'palm_oil': ('Palm Oil', '#D08A1E', [
        d('Niger Delta (Oil Rivers)', 6.5, 4.8, 200, 2.5), d('Lagos and Dahomey', 3.0, 6.6, 150, 1.6), d('Gold Coast', -1.0, 5.6, 150, 1.0),
        d('Sierra Leone', -12.0, 8.4, 120, 0.8), d('Cameroon coast', 9.7, 4.0, 100, 1.0), d('Angola (Luanda)', 13.5, -9.0, 150, 0.6),
    ]),
    'cochineal': ('Cochineal', '#B0203A', [
        d('Canary Islands', -15.6, 28.0, 120, 2.2), d('Oaxaca', -96.7, 17.1, 120, 1.4), d('Guatemala (Antigua)', -90.7, 14.55, 70, 1.6),
        d('Peru coast', -77.0, -12.0, 150, 0.4),
    ]),
    'madder': ('Madder', '#9C3A2C', [
        d('Zeeland', 3.8, 51.5, 50, 2.0), d('Vaucluse (Avignon)', 4.8, 43.95, 50, 2.2), d('Alsace', 7.5, 48.4, 60, 1.2),
        d('Smyrna and Anatolia', 28.0, 38.5, 140, 1.4), d('Silesia', 17.0, 51.0, 80, 0.8), d('Cyprus', 33.2, 35.0, 60, 0.6),
    ]),
    'logwood': ('Logwood', '#5A2840', [
        d('Campeche', -90.5, 18.8, 150, 2.5), d('Belize and the Mosquito Coast', -88.5, 17.2, 150, 1.8), d('Jamaica', -77.5, 18.1, 70, 1.0),
        d('Haiti', -72.6, 19.3, 90, 1.2),
    ]),
    'quinine': ('Cinchona Bark', '#A0623A', [
        d('Loja (Ecuador)', -79.2, -4.0, 120, 2.0), d('Peruvian montana', -75.5, -11.0, 250, 1.6), d('Bolivian Yungas', -67.5, -16.2, 150, 2.2),
        d('New Granada (Popayan)', -76.6, 2.4, 120, 1.0), f('Java (Dutch plantations)', 107.6, -7.1, 60, 0.6, 1854),
        f('Nilgiris (British plantations)', 76.7, 11.4, 50, 0.5, 1862),
    ]),
    'gum_arabic': ('Gum Arabic', '#E0B860', [
        d('Senegal river (Trarza)', -15.5, 16.5, 200, 2.0), d('Kordofan', 30.2, 13.2, 250, 2.5), d('Sennar', 33.6, 13.6, 150, 1.2),
    ]),
    'camphor': ('Camphor', '#D8E4D0', [d('Taiwan', 121.0, 24.0, 120, 2.5), d('Kyushu and Shikoku', 131.0, 32.5, 150, 1.4), d('Fujian', 118.0, 26.0, 150, 1.0),
                                       d('Borneo and Sumatra (Barus camphor)', 98.4, 2.0, 120, 0.6)]),
    # ---- forest and sea
    'naval_timber': ('Naval Timber', '#4E6B2E', [
        d('Baltic oak and pine (Riga, Memel, Danzig)', 22.0, 56.0, 300, 2.5), d('Swedish and Finnish pine', 22.0, 62.5, 300, 1.8),
        d('Norway', 10.0, 61.0, 200, 1.4), d('Kazan oak (Admiralty forests)', 49.0, 55.5, 150, 0.8), d('Anatolian Black Sea forests', 33.0, 41.3, 150, 0.8),
        d('Adriatic oak (Istria, Dalmatia)', 14.5, 45.3, 120, 1.0), d('Weald and New Forest', -0.5, 51.0, 80, 0.8),
        d('French state forests (Troncais, Berce)', 1.5, 47.0, 150, 0.8), d('Landes pine', -0.9, 44.2, 80, 0.6),
        d('Asturian and Galician oak', -6.5, 43.0, 100, 0.6), d('Calabrian pine (Sila)', 16.5, 39.3, 80, 0.6),
        d('New Brunswick and the Saint John', -66.5, 46.5, 250, 2.0), d('Quebec and the Ottawa', -76.0, 46.0, 300, 2.0),
        d('Maine', -69.0, 45.5, 150, 1.4), d('Great Lakes white pine (Michigan, Wisconsin)', -86.0, 44.5, 250, 1.6),
        d('Puget Sound (Douglas fir)', -122.5, 47.5, 200, 1.6), d('Redwood coast', -123.8, 40.8, 150, 0.8),
        d('Georgia and Florida live oak coast', -81.8, 30.5, 150, 1.2), d('Gulf longleaf pine (Mobile, Pensacola)', -88.0, 31.0, 150, 0.8),
        d('Malabar teak', 76.0, 11.5, 150, 1.6), d('Burma teak (Tenasserim, Pegu)', 97.5, 17.0, 200, 2.0), d('Java teak', 111.5, -7.0, 150, 1.0),
        d('Brazilian hardwoods (Bahia)', -39.5, -15.0, 200, 0.8), d('Kauri (New Zealand)', 174.0, -35.8, 120, 0.8),
    ]),
    'tar': ('Tar and Pitch', '#2E2A24', [
        d('North Carolina pine barrens', -78.0, 35.0, 200, 2.5), d('Ostrobothnia', 23.5, 64.0, 200, 2.0), d('Sweden (Norrland)', 18.0, 64.0, 250, 1.4),
        d('Archangel', 40.5, 64.5, 200, 1.4), d('Landes', -0.9, 44.2, 80, 0.8),
    ]),
    'furs': ('Fur Country', '#7A5638', [
        d("Rupert's Land (Hudson Bay)", -90.0, 55.0, 450, 2.5), d('Saskatchewan and Red River', -103.0, 52.5, 400, 1.6),
        d('Athabasca and the Mackenzie', -115.0, 60.0, 450, 2.0), d('Great Plains (buffalo robes)', -101.0, 42.0, 450, 1.8),
        d('Alaska (Russian America to 1867)', -150.0, 61.0, 400, 1.6), d('Oregon and Washington', -121.0, 46.0, 250, 0.6),
        d('Rocky Mountains (beaver)', -108.0, 43.0, 350, 0.6), d('Western Siberia (sable)', 90.0, 60.0, 450, 1.8),
        d('Yakutia and the Okhotsk coast (sable)', 130.0, 62.0, 450, 1.6),
        d('Kamchatka', 159.0, 55.0, 250, 1.2), d('Great Lakes', -86.0, 46.5, 250, 0.6), d('Labrador', -62.0, 54.0, 300, 0.8),
    ]),
    'whaling': ('Whaling Grounds', '#3A5470', [
        d('New Bedford and Nantucket', -70.5, 41.5, 60, 2.5), d('Sag Harbor and New London', -72.2, 41.1, 40, 1.0), d('San Francisco', -122.4, 37.8, 40, 1.0),
        d('Hobart (Van Diemen\'s Land)', 147.3, -42.9, 50, 1.2),
        d('Bay of Islands (New Zealand)', 174.1, -35.25, 40, 1.2), d('Lahaina and Honolulu (Hawaii)', -156.7, 20.9, 30, 1.6), d('Hull and Whitby', -0.3, 53.9, 50, 0.6),
        d('Peterhead and Dundee', -2.5, 56.8, 60, 1.4), d('Cape of Good Hope', 18.5, -34.0, 50, 0.6), d('Talcahuano (Chile)', -73.1, -36.7, 40, 0.8),
    ]),
    'guano': ('Guano Islands', '#D8CCA0', [d('Chincha Islands', -76.25, -13.65, 25, 2.5), d('Lobos Islands', -80.7, -6.9, 25, 1.2),
                                          f('Guanape and Macabi Islands', -78.95, -8.55, 20, 1.4, 1869), d('Ichaboe (Namibia)', 14.9, -26.3, 20, 0.8)]),
    'ivory': ('Ivory Country', '#EEE6D0', [
        d('Swahili coast and its hinterland', 38.0, -6.0, 400, 2.0), d('Mozambique', 36.0, -15.0, 350, 1.4), d('Kordofan and the Upper Nile', 31.0, 10.0, 400, 1.6),
        d('Gabon and Loango', 11.0, -2.0, 300, 1.0), d('Kerala and Mysore', 76.5, 11.5, 150, 0.6), d('Ceylon', 80.8, 7.8, 80, 0.5), d('Siam and Burma', 99.0, 16.0, 300, 0.6),
    ]),
}

ITEMS = {
    'raw_silver': 'Silver Ore', 'silver_ingot': 'Silver Ingot', 'raw_tin': 'Tin Ore', 'tin_ingot': 'Tin Ingot', 'raw_lead': 'Lead Ore',
    'lead_ingot': 'Lead Ingot', 'zinc': 'Zinc', 'bronze_ingot': 'Bronze Ingot', 'brass_ingot': 'Brass Ingot', 'sulphur': 'Sulphur',
    'saltpetre': 'Saltpetre', 'salt': 'Salt', 'kaolin': 'China Clay', 'porcelain': 'Porcelain', 'oats': 'Oats', 'barley': 'Barley',
    'hops': 'Hops', 'rye': 'Rye', 'olive_oil': 'Olive Oil', 'jerked_beef': 'Jerked Beef', 'salted_provisions': 'Salted Provisions',
    'jute': 'Jute', 'hemp': 'Hemp', 'rope': 'Rope', 'palm_oil': 'Palm Oil', 'cochineal': 'Cochineal', 'madder': 'Madder',
    'logwood': 'Logwood', 'quinine': 'Quinine', 'gum_arabic': 'Gum Arabic', 'camphor': 'Camphor', 'naval_timber': 'Naval Timber',
    'tar': 'Tar and Pitch', 'furs': 'Furs', 'whale_oil': 'Whale Oil', 'guano': 'Guano', 'ivory': 'Ivory', 'steam_engine': 'Steam Engine',
    'rails': 'Iron Rails', 'glassware': 'Glassware', 'soap': 'Soap', 'beer': 'Beer', 'spirits': 'Spirits', 'cigars': 'Cigars',
    'chocolate': 'Chocolate', 'fine_cloth': 'Fine Dyed Cloth', 'musket': 'Musket', 'cannon': 'Cannon',
}
NO_STACK16 = {'steam_engine', 'cannon', 'musket', 'beer', 'spirits', 'olive_oil', 'whale_oil'}

FOOD_ADD = {'octocraft:rye': 1, 'octocraft:oats': 1, 'octocraft:olive_oil': 2, 'octocraft:jerked_beef': 3, 'octocraft:salted_provisions': 4}
LUXURY_ADD = {'octocraft:beer': 1, 'octocraft:spirits': 2, 'octocraft:cigars': 3, 'octocraft:chocolate': 2, 'octocraft:porcelain': 3,
              'octocraft:glassware': 2, 'octocraft:furs': 3, 'octocraft:ivory': 3, 'octocraft:fine_cloth': 3, 'octocraft:whale_oil': 1,
              'octocraft:soap': 1}


def site(name, deposit, structure, desc, outputs, workers=8, cycle=30, cost=None, category='resources', water=0):
    b = {'name': name, 'category': category, 'structure': structure, 'description': desc, 'deposit': deposit, 'national': True,
         'cost': cost or {'wood': 140, 'stone': 60}, 'production': {'workers': workers, 'cycle_seconds': cycle, 'outputs': outputs}}
    if water:
        b['needs_water'] = water
    return b


def farm(name, desc, outputs, structure=FARM, workers=6, cycle=20):
    return {'name': name, 'category': 'food', 'structure': structure, 'description': desc, 'cost': {'wood': 100, 'stone': 30},
            'production': {'workers': workers, 'cycle_seconds': cycle, 'outputs': outputs}}


def works(name, structure, desc, recipes, workers=6, tier='settlement', cost=None):
    lines = {'settlement': ['settlement', 'town', 'city'], 'town': ['town', 'city', 'metropolis'], 'city': ['city', 'metropolis']}[tier]
    return {'name': name, 'category': 'industry', 'structure': structure, 'description': desc, 'min_tier': tier,
            'cost': cost or {'wood': 120, 'stone': 80, 'brick': 60}, 'production': {'workers': workers, 'lines': lines, 'recipes': recipes}}


O = 'octocraft:'
M = 'minecraft:'
BUILDINGS = {
    # mines and diggings
    'gold_mine': site('Gold Mine', 'gold', MINE, 'Shafts and stamp mills on a gold field.', {M + 'raw_gold': 2}, workers=10, cycle=40),
    'silver_mine': site('Silver Mine', 'silver', MINE, 'Deep silver workings and an amalgamation yard.', {O + 'raw_silver': 3}, workers=10, cycle=40),
    'tin_mine': site('Tin Mine', 'tin', MINE, 'Tin lodes or alluvial tin streams.', {O + 'raw_tin': 4}),
    'lead_mine': site('Lead Mine', 'lead', MINE, 'Galena workings: lead for shot and roofs.', {O + 'raw_lead': 5}),
    'zinc_mine': site('Zinc Mine', 'zinc', PIT, 'Calamine pits: zinc for brass.', {O + 'zinc': 4}),
    'sulphur_works': site('Sulphur Works', 'sulphur', PIT, 'Sulphur dug and melted out in kilns.', {O + 'sulphur': 4}),
    'saltpetre_works': site('Saltpetre Works', 'saltpetre', WORKS, 'Leaching beds for saltpetre (nitre), for gunpowder.', {O + 'saltpetre': 4}),
    'salt_works': site('Salt Works', 'salt', WORKS, 'Brine pans or rock-salt workings.', {O + 'salt': 8}, workers=6, cycle=20),
    'clay_pit': site('China Clay Pit', 'kaolin', PIT, 'White kaolin dug for porcelain.', {O + 'kaolin': 6}, workers=6, cycle=20),
    # plantations, groves, ranges
    'olive_grove': site('Olive Grove', 'olives', PLANTATION, 'Old olive trees and an oil press.', {O + 'olive_oil': 3}, workers=6, category='food'),
    'cattle_ranch': site('Cattle Ranch', 'cattle', PASTURE, 'Herds on the open range: hides and jerked beef.', {M + 'leather': 4, O + 'jerked_beef': 4}, workers=6, category='food'),
    'jute_fields': site('Jute Fields', 'jute', PLANTATION, 'Jute grown and retted in the Bengal delta.', {O + 'jute': 6}),
    'palm_oil_groves': site('Palm Oil Groves', 'palm_oil', PLANTATION, 'Oil palms and boiling pits.', {O + 'palm_oil': 4}),
    'cochineal_farm': site('Cochineal Farm', 'cochineal', PLANTATION, 'Nopal cactus gardens farmed for the crimson insect.', {O + 'cochineal': 2}, cycle=40),
    'madder_farm': site('Madder Farm', 'madder', FARM, 'Madder roots dried and ground for turkey red.', {O + 'madder': 4}),
    'logwood_camp': site('Logwood Camp', 'logwood', CAMP, 'Cutters felling logwood for its black and purple dye.', {O + 'logwood': 4}),
    'cinchona_camp': site('Cinchona Camp', 'quinine', CAMP, 'Bark stripped from wild cinchona: quinine against fever.', {O + 'quinine': 2}, cycle=40),
    'gum_gardens': site('Gum Gardens', 'gum_arabic', PLANTATION, 'Acacia groves tapped for gum arabic.', {O + 'gum_arabic': 3}),
    'camphor_grove': site('Camphor Grove', 'camphor', CAMP, 'Camphor trees chipped and steamed in stills.', {O + 'camphor': 2}, cycle=40),
    # forest and sea
    'timber_camp': site('Timber Camp', 'naval_timber', CAMP, 'Ship timber felled and squared: masts, keels, frames.', {O + 'naval_timber': 4}),
    'tar_kiln': site('Tar Kiln', 'tar', KILN, 'Pine stumps burned slowly for tar and pitch.', {O + 'tar': 4}),
    'fur_trading_post': site('Fur Trading Post', 'furs', DEPOT, 'Trappers bring pelts to the post.', {O + 'furs': 2}, workers=4, cycle=40),
    'whaling_station': site('Whaling Station', 'whaling', SHORE, 'Whaleboats, try-works and oil casks on the shore.', {O + 'whale_oil': 3}, water=0.3),
    'guano_diggings': site('Guano Diggings', 'guano', PIT, 'Centuries of seabird guano dug and bagged.', {O + 'guano': 8}, workers=8, cycle=20),
    'ivory_trading_post': site('Ivory Trading Post', 'ivory', DEPOT, 'Caravans bring tusks down to the post.', {O + 'ivory': 1}, workers=4, cycle=60),
    # farms anywhere
    'oat_farm': farm('Oat Farm', 'Oats: porridge for people, fodder for horses.', {O + 'oats': 8}),
    'hay_meadow': farm('Hay Meadow', 'Mown and stacked hay: fodder for horses and cattle.', {M + 'hay_block': 2}),
    'barley_farm': farm('Barley Farm', 'Barley for the maltster and the brewer.', {O + 'barley': 8}),
    'hop_garden': farm('Hop Garden', 'Hop bines on poles, dried in the oast house.', {O + 'hops': 4}),
    'rye_farm': farm('Rye Farm', 'Rye: the bread grain of the north and east.', {O + 'rye': 8}),
    'hemp_farm': farm('Hemp Farm', 'Hemp for rope, sailcloth and sacking.', {O + 'hemp': 6}),
    # works
    'smelter': works('Smelter', FOUNDRY, 'Smelts silver, gold, tin, lead and zinc ores; mixes bronze and brass.', [
        recipe('silver', 'Silver', 'smelting', {O + 'raw_silver': 3, M + 'coal': 1}, {O + 'silver_ingot': 2}),
        recipe('gold', 'Gold', 'smelting', {M + 'raw_gold': 2, M + 'coal': 1}, {M + 'gold_ingot': 2}),
        recipe('tin', 'Tin', 'smelting', {O + 'raw_tin': 3, M + 'coal': 1}, {O + 'tin_ingot': 3}),
        recipe('lead', 'Lead', 'smelting', {O + 'raw_lead': 3, M + 'coal': 1}, {O + 'lead_ingot': 3}),
        recipe('bronze', 'Bronze', 'alloys', {M + 'copper_ingot': 3, O + 'tin_ingot': 1}, {O + 'bronze_ingot': 4}),
        recipe('brass', 'Brass', 'alloys', {M + 'copper_ingot': 2, O + 'zinc': 1}, {O + 'brass_ingot': 3})], tier='town'),
    'mint': works('Mint', FOUNDRY, 'Strikes the nation\'s coin from gold and silver.', [
        recipe('gold_coin', 'Gold coin', 'coin', {M + 'gold_ingot': 1}, {O + 'coin': 40}),
        recipe('silver_coin', 'Silver coin', 'coin', {O + 'silver_ingot': 1}, {O + 'coin': 12})], workers=4, tier='city'),
    'powder_mill': works('Powder Mill', WORKS, 'Grinds saltpetre, sulphur and charcoal into black powder.', [
        recipe('gunpowder', 'Gunpowder', 'powder', {O + 'saltpetre': 3, O + 'sulphur': 1, M + 'charcoal': 1}, {M + 'gunpowder': 4})], tier='town'),
    'armoury': works('Armoury', FOUNDRY, 'Makes muskets: barrels, locks and stocks.', [
        recipe('musket', 'Muskets', 'small_arms', {M + 'iron_ingot': 2, M + 'oak_planks': 1, O + 'brass_ingot': 1}, {O + 'musket': 2})], tier='town'),
    'cannon_foundry': works('Cannon Foundry', FOUNDRY, 'Casts and bores cannon in bronze or iron.', [
        recipe('bronze_cannon', 'Bronze cannon', 'cannon', {O + 'bronze_ingot': 6}, {O + 'cannon': 1}, cycle=60),
        recipe('iron_cannon', 'Iron cannon', 'cannon', {M + 'iron_ingot': 8, M + 'coal': 2}, {O + 'cannon': 1}, cycle=60)], workers=8, tier='city'),
    'engine_works': works('Engine Works', FOUNDRY, 'Builds steam engines and rolls iron rails.', [
        recipe('steam_engine', 'Steam engines', 'engineering', {M + 'iron_ingot': 6, O + 'brass_ingot': 2, M + 'coal': 2}, {O + 'steam_engine': 1}, cycle=60),
        recipe('rails', 'Rails', 'engineering', {M + 'iron_ingot': 3, M + 'coal': 1}, {O + 'rails': 4})], workers=8, tier='city'),
    'brewery': works('Brewery', WORKS, 'Malts barley and brews beer with hops.', [
        recipe('beer', 'Beer', 'drink', {O + 'barley': 3, O + 'hops': 1}, {O + 'beer': 4})]),
    'distillery': works('Distillery', WORKS, 'Distils grain into gin, whisky or vodka.', [
        recipe('grain_spirits', 'Spirits (rye)', 'drink', {O + 'rye': 4}, {O + 'spirits': 2}),
        recipe('barley_spirits', 'Spirits (barley)', 'drink', {O + 'barley': 4}, {O + 'spirits': 2}),
        recipe('wheat_spirits', 'Spirits (wheat)', 'drink', {M + 'wheat': 4}, {O + 'spirits': 2})]),
    'ropewalk': works('Ropewalk', FACTORY, 'A long shed where hemp and jute are spun into rope.', [
        recipe('hemp_rope', 'Rope (hemp)', 'rope', {O + 'hemp': 3}, {O + 'rope': 3}),
        recipe('jute_rope', 'Rope (jute)', 'rope', {O + 'jute': 3}, {O + 'rope': 2})]),
    'pottery_works': works('Porcelain Works', WORKS, 'Throws and fires porcelain from china clay.', [
        recipe('porcelain', 'Porcelain', 'ceramics', {O + 'kaolin': 3, M + 'coal': 1}, {O + 'porcelain': 2}, cycle=30)], tier='town'),
    'glasshouse': works('Glasshouse', WORKS, 'Blows glassware and cuts crystal.', [
        recipe('glassware', 'Glassware', 'glass', {M + 'glass': 2, M + 'coal': 1}, {O + 'glassware': 2})], tier='town'),
    'paper_mill': works('Paper Mill', FACTORY, 'Pulps rags into paper.', [
        recipe('paper', 'Paper', 'paper', {O + 'cloth': 1}, {M + 'paper': 6})], tier='town'),
    'soap_works': works('Soap Works', WORKS, 'Boils oils and fats with lye into soap.', [
        recipe('palm_soap', 'Soap (palm oil)', 'soap', {O + 'palm_oil': 2}, {O + 'soap': 3}),
        recipe('olive_soap', 'Soap (olive oil)', 'soap', {O + 'olive_oil': 2}, {O + 'soap': 3}),
        recipe('tallow_soap', 'Soap (tallow)', 'soap', {M + 'mutton': 3}, {O + 'soap': 2})]),
    'cigar_factory': works('Cigar Factory', FACTORY, 'Rolls tobacco into cigars.', [
        recipe('cigars', 'Cigars', 'tobacco', {O + 'tobacco': 2}, {O + 'cigars': 2})], tier='town'),
    'chocolate_maker': works('Chocolate Maker', WORKS, 'Grinds cocoa with sugar.', [
        recipe('chocolate', 'Chocolate', 'confection', {M + 'cocoa_beans': 2, M + 'sugar': 1}, {O + 'chocolate': 2})], tier='town'),
    'dye_works': works('Dye Works', FACTORY, 'Dyes cloth: indigo blue, cochineal scarlet, madder red, logwood black.', [
        recipe('indigo_cloth', 'Indigo-dyed cloth', 'dye', {O + 'cloth': 2, O + 'indigo': 1}, {O + 'fine_cloth': 2}),
        recipe('scarlet_cloth', 'Scarlet cloth', 'dye', {O + 'cloth': 2, O + 'cochineal': 1}, {O + 'fine_cloth': 2}),
        recipe('turkey_red', 'Turkey red cloth', 'dye', {O + 'cloth': 2, O + 'madder': 1}, {O + 'fine_cloth': 2}),
        recipe('black_cloth', 'Black cloth', 'dye', {O + 'cloth': 2, O + 'logwood': 1}, {O + 'fine_cloth': 2})], tier='town'),
    'salting_house': works('Salting House', WORKS, 'Salts beef, pork and fish in barrels: food that keeps for ships and armies.', [
        recipe('salt_beef', 'Salt beef', 'provisions', {M + 'beef': 3, O + 'salt': 1}, {O + 'salted_provisions': 3}),
        recipe('salt_pork', 'Salt pork', 'provisions', {M + 'porkchop': 3, O + 'salt': 1}, {O + 'salted_provisions': 3}),
        recipe('salt_fish', 'Salt fish', 'provisions', {M + 'cod': 3, O + 'salt': 1}, {O + 'salted_provisions': 3})]),
}


def deposits():
    """the resource_deposit files this tool owns, then the low-grade fields (which also go into the hand-kept iron,
    coal and copper files)"""
    for k, (name, col, deps) in DEPOSITS.items():
        save(os.path.join(DATA, 'resource_deposit', k + '.json'), {'name': name, 'color': col, 'deposits': deps})
    import lowgrade_deposits                     # the poor fields over every continent (C22): kept on every rerun
    lowgrade_deposits.apply()


def main():
    for k, (name, col, deps) in DEPOSITS.items():
        save(os.path.join(DATA, 'resource_deposit', k + '.json'), {'name': name, 'color': col, 'deposits': deps})
    for k, b in BUILDINGS.items():
        b['structure'] = structure_for(k, b['structure'])
        save(os.path.join(DATA, 'town_building', k + '.json'), b)
    for k in ITEMS:
        save(os.path.join(ASSETS, 'models', 'item', k + '.json'), {'parent': 'minecraft:item/generated', 'textures': {'layer0': 'octocraft:item/' + k}})
    lp = os.path.join(ASSETS, 'lang', 'en_us.json')
    lang = json.load(open(lp, encoding='utf-8'))
    for k, v in ITEMS.items():
        lang['item.octocraft.' + k] = v
    save(lp, lang)
    for sup, add in (('food', FOOD_ADD), ('luxury', LUXURY_ADD)):
        p = os.path.join(DATA, 'building_supply', sup + '.json')
        s = json.load(open(p, encoding='utf-8'))
        s['items'].update(add)
        save(p, s)
    print(len(DEPOSITS), 'deposit files,', sum(len(v[2]) for v in DEPOSITS.values()), 'regions;', len(BUILDINGS), 'buildings;', len(ITEMS), 'items')
    import lowgrade_deposits                     # the poor fields over every continent (C22): kept on every rerun
    lowgrade_deposits.apply()


def java():
    """the ModItems block"""
    out = ['    // ---- 1830s raw materials and manufactured goods (tools/period_resources.py) ----']
    for k in ITEMS:
        props = 'new Item.Properties().stacksTo(16)' if k in NO_STACK16 else 'new Item.Properties()'
        out.append('    public static final DeferredItem<Item> %s = ITEMS.registerSimpleItem("%s", %s);' % (k.upper(), k, props))
    out.append('')
    out.append('    public static java.util.List<DeferredItem<Item>> periodResources() {')
    out.append('        return java.util.List.of(' + ', '.join(k.upper() for k in ITEMS) + ');')
    out.append('    }')
    return '\n'.join(out) + '\n'


if __name__ == '__main__':
    import sys
    deposits() if '--deposits' in sys.argv else main()
