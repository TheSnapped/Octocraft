"""1830s agriculture and colonial goods: growing regions, farms, plantations, mills, items, names, supplies.

    python tools/period_economy.py

Writes data/octocraft/resource_deposit/<crop>.json (where each crop was grown in the 1830s; lon/lat, radius in km,
richness 0.3-2.5), town_building/<farm>.json, item models, lang names, and the food / luxury supply lists. Item
icons come from tools/gen_period_items.py; the Java item registrations are in ModItems (PERIOD_GOODS).
Structures are placeholders (existing farm and plantation templates) until the 1830s building redo.
"""
import json, os

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
RES = os.path.join(ROOT, 'src', 'main', 'resources')
DATA = os.path.join(RES, 'data', 'octocraft')
ASSETS = os.path.join(RES, 'assets', 'octocraft')


def structure_for(k, default):
    """The building's own 1830s structure (bld_plantation / bld_works), if it has one."""
    import bld_plantation, bld_works
    if k in bld_plantation.ALL:
        return 'octocraft:farm/' + k
    if k in bld_works.ALL:
        return 'octocraft:works/' + k
    return default


def save(path, obj):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, 'w', encoding='utf-8', newline='\n') as f:
        json.dump(obj, f, indent=2, ensure_ascii=False)
        f.write('\n')


def d(name, lon, lat, km, rich):
    return {'name': name, 'lon': lon, 'lat': lat, 'radius_km': km, 'richness': rich}


# ---------------------------------------------------------------- where each crop grew in the 1830s
DEPOSITS = {
    'cotton': ('Cotton', '#F2EFE6', [
        d('Mississippi Delta', -90.6, 33.5, 180, 2.5), d('Alabama Black Belt', -87.3, 32.4, 180, 2.2),
        d('Georgia and Carolina Uplands', -82.5, 33.6, 220, 1.8), d('Lower Louisiana', -91.5, 31.0, 140, 1.6),
        d('Tennessee Valley', -87.5, 35.0, 120, 1.0), d('Nile Delta (Jumel cotton)', 31.0, 30.8, 120, 1.8),
        d('Gujarat (Broach and Surat)', 72.9, 21.8, 160, 1.6), d('Berar and the Deccan', 77.0, 20.7, 250, 1.4),
        d('Dharwar', 75.0, 15.4, 120, 0.8), d('Pernambuco', -36.0, -8.0, 160, 1.0), d('Maranhao', -44.3, -4.0, 160, 0.8),
        d('Smyrna and the Meander', 27.8, 38.0, 120, 0.7), d('Adana (Cilicia)', 35.3, 37.0, 90, 0.6),
        d('Bukhara and Ferghana', 66.5, 39.8, 200, 0.8), d('Yangtze Delta (Nankeen cotton)', 120.8, 31.4, 160, 1.2),
        d('Hubei Plain', 113.5, 30.5, 160, 0.6),
    ]),
    'tobacco': ('Tobacco', '#8A6A2E', [
        d('Virginia Piedmont', -78.5, 37.3, 180, 2.2), d('North Carolina Piedmont', -79.5, 36.2, 140, 1.4),
        d('Kentucky and Tennessee', -86.5, 37.0, 200, 1.8), d('Maryland', -76.7, 38.7, 80, 0.9),
        d('Vuelta Abajo (Cuba)', -83.6, 22.4, 80, 2.0), d('Bahia Reconcavo', -38.9, -12.6, 100, 1.2),
        d('Macedonia and Thrace', 23.5, 41.0, 150, 1.2), d('Latakia', 35.8, 35.5, 60, 0.8),
        d('Cagayan Valley (Philippines)', 121.7, 17.5, 100, 0.9), d('Shiraz and Isfahan', 52.5, 31.0, 180, 0.6),
        d('Ambalema (New Granada)', -74.8, 4.8, 70, 0.6), d('Palatinate and Alsace', 8.0, 49.0, 90, 0.5),
        d('Java', 111.0, -7.5, 200, 0.6), d('Puerto Rico', -66.5, 18.2, 60, 0.5),
    ]),
    'opium': ('Opium', '#B04A78', [
        d('Bihar (Patna agency)', 85.2, 25.6, 200, 2.5), d('Benares (Ghazipur agency)', 83.0, 25.4, 150, 1.8),
        d('Malwa', 75.8, 23.2, 220, 2.2), d('Afyon and Anatolia', 30.5, 38.8, 180, 1.4),
        d('Isfahan and Yazd', 52.5, 32.0, 200, 0.9), d('Yunnan', 102.7, 25.0, 250, 0.9), d('Sichuan', 104.0, 30.6, 200, 0.6),
        d('Upper Egypt', 32.0, 26.5, 120, 0.4),
    ]),
    'sugar': ('Sugar Cane', '#7FBF4A', [
        d('Western Cuba', -82.0, 22.8, 160, 2.5), d('Central Cuba', -79.5, 22.3, 160, 1.8), d('Jamaica', -77.3, 18.1, 90, 1.6),
        d('Barbados', -59.55, 13.15, 25, 1.2), d('Martinique and Guadeloupe', -61.3, 15.4, 90, 1.2),
        d('Haiti', -72.5, 19.0, 120, 0.6), d('Puerto Rico', -66.3, 18.1, 70, 0.9), d('Pernambuco', -35.3, -8.2, 140, 1.8),
        d('Bahia Reconcavo', -38.6, -12.7, 90, 1.6), d('Louisiana sugar parishes', -91.0, 30.0, 110, 1.2),
        d('Demerara (British Guiana)', -58.2, 6.6, 100, 1.4), d('Suriname', -55.2, 5.7, 90, 0.8),
        d('Mauritius', 57.6, -20.2, 40, 1.4), d('Reunion', 55.5, -21.1, 35, 1.0), d('Java', 111.5, -7.4, 250, 1.4),
        d('Bengal and Bihar', 86.0, 24.5, 220, 1.0), d('Pampanga (Luzon)', 120.6, 15.1, 70, 0.6),
        d('Peruvian coast', -79.0, -8.0, 150, 0.6), d('Taiwan', 120.5, 23.2, 80, 0.6), d('Guangdong', 113.5, 23.0, 150, 0.6),
    ]),
    'coffee': ('Coffee', '#5A3A22', [
        d('Paraiba Valley (Rio)', -43.8, -22.5, 200, 2.5), d('Java', 108.5, -7.2, 220, 2.0), d('Ceylon highlands', 80.7, 7.0, 70, 0.8),
        d('Eastern Cuba', -75.9, 20.2, 90, 0.9), d('Haiti', -72.6, 18.4, 110, 1.4), d('Blue Mountains (Jamaica)', -76.6, 18.1, 30, 0.6),
        d('Caracas valleys', -67.0, 10.3, 100, 0.9), d('Costa Rica Central Valley', -84.1, 9.95, 40, 0.6),
        d('Yemen (Mocha)', 43.8, 14.5, 120, 0.9), d('Puerto Rico', -66.7, 18.2, 50, 0.6), d('Mysore and Coorg', 75.8, 12.4, 90, 0.5),
        d('Sumatra (Padang)', 100.4, -0.9, 90, 0.5),
    ]),
    'tea': ('Tea', '#4F7A3A', [
        d('Wuyi Mountains (Fujian)', 117.9, 27.7, 140, 2.5), d('Anhui (Huangshan, Keemun)', 117.8, 29.9, 140, 2.0),
        d('Zhejiang (Hangzhou)', 120.1, 30.2, 120, 1.8), d('Hunan', 112.0, 27.8, 160, 1.2), d('Yunnan (Pu\'er)', 100.9, 22.8, 140, 0.8),
        d('Jiangxi', 116.0, 28.5, 140, 1.0), d('Uji and Kyoto', 135.8, 34.9, 50, 0.8), d('Shizuoka', 138.3, 34.97, 60, 0.8),
        d('Assam (wild tea, from 1837)', 94.5, 27.2, 150, 0.6), d('Java (Dutch trials)', 107.6, -6.9, 70, 0.3),
    ]),
    'spices': ('Spices', '#C0582C', [
        d('Banda Islands (nutmeg, mace)', 129.9, -4.5, 40, 2.5), d('Ambon (cloves)', 128.2, -3.7, 60, 2.0),
        d('Zanzibar and Pemba (cloves)', 39.4, -5.6, 70, 2.0), d('Malabar coast (pepper)', 76.0, 11.0, 160, 2.2),
        d('Aceh and west Sumatra (pepper)', 96.0, 4.5, 160, 1.6), d('Ceylon (cinnamon)', 80.0, 6.9, 70, 1.6),
        d('Penang (pepper, nutmeg)', 100.3, 5.4, 30, 0.8), d('Jamaica (allspice)', -77.4, 18.2, 60, 0.7),
        d('Papantla (vanilla)', -97.3, 20.4, 60, 0.6), d('Lampung (pepper)', 105.2, -5.0, 90, 1.0),
        d('Cayenne (French Guiana)', -52.3, 4.9, 60, 0.4),
    ]),
    'indigo': ('Indigo', '#2E3A8C', [
        d('Lower Bengal and Bihar', 87.5, 23.5, 220, 2.5), d('Oudh and the Doab', 80.5, 26.8, 200, 1.4),
        d('Guatemala and El Salvador (anil)', -89.2, 13.9, 120, 1.4), d('Java', 110.5, -7.0, 160, 0.9),
        d('Madras coast', 79.8, 13.5, 120, 0.7), d('Venezuela (Aragua)', -67.5, 10.2, 70, 0.4),
    ]),
    'cocoa': ('Cocoa', '#6B3B1F', [
        d('Caracas coast', -66.5, 10.5, 90, 1.8), d('Guayaquil', -79.9, -2.0, 120, 2.0), d('Bahia (Ilheus)', -39.1, -14.8, 80, 0.8),
        d('Para (Amazon)', -50.0, -1.5, 200, 0.7), d('Trinidad', -61.3, 10.5, 40, 1.0), d('Grenada', -61.7, 12.1, 15, 0.5),
        d('Tabasco and Soconusco', -93.0, 17.5, 120, 0.6), d('Sao Tome', 6.6, 0.3, 25, 0.4),
    ]),
    'silk': ('Silk', '#E8D9B0', [
        d('Huzhou and Hangzhou', 120.1, 30.7, 120, 2.5), d('Pearl River Delta', 113.2, 22.9, 100, 1.8), d('Sichuan', 104.0, 30.6, 160, 1.0),
        d('Kozuke and Shinshu', 138.6, 36.3, 120, 1.4), d('Murshidabad (Bengal)', 88.3, 24.2, 90, 1.2),
        d('Lombardy', 9.5, 45.6, 90, 1.8), d('Piedmont', 7.7, 44.9, 80, 1.2), d('Veneto', 11.8, 45.6, 80, 1.0),
        d('Cevennes and the Rhone', 4.2, 44.3, 100, 1.4), d('Bursa', 29.1, 40.2, 70, 1.2), d('Gilan', 49.6, 37.3, 90, 1.0),
        d('Mount Lebanon', 35.7, 33.9, 50, 0.8), d('Valencia and Murcia', -0.8, 38.6, 90, 0.6),
    ]),
    'rice': ('Rice', '#E6E0C8', [
        d('Lower Bengal', 89.0, 23.0, 260, 2.5), d('Arakan (Akyab)', 92.9, 20.2, 120, 1.4), d('Irrawaddy Delta', 95.4, 16.8, 150, 1.6),
        d('Chao Phraya Delta', 100.5, 14.2, 140, 1.8), d('Mekong Delta', 105.8, 10.0, 150, 2.0), d('Red River Delta', 106.0, 20.8, 90, 1.6),
        d('Java', 110.0, -7.0, 250, 2.0), d('Central Luzon', 120.8, 15.5, 90, 1.2), d('Yangtze Delta', 120.5, 31.0, 180, 2.2),
        d('Hunan and Jiangxi', 113.5, 28.0, 220, 2.0), d('Pearl River Delta', 113.3, 23.0, 120, 1.8), d('Sichuan Basin', 104.5, 30.0, 200, 1.6),
        d('Kanto Plain', 139.5, 36.0, 120, 1.6), d('Kinai', 135.6, 34.8, 90, 1.4), d('Kyushu', 130.6, 32.8, 120, 1.2),
        d('Southern Korea', 127.2, 35.5, 140, 1.2), d('Kaveri Delta', 79.3, 10.8, 90, 1.4), d('Ceylon', 80.6, 7.6, 90, 0.8),
        d('Carolina and Georgia Lowcountry', -80.5, 32.6, 120, 1.4), d('Po Valley (Vercelli)', 8.6, 45.3, 70, 1.0),
        d('Nile Delta', 31.2, 31.0, 90, 0.8), d('Madagascar Highlands', 47.5, -19.0, 150, 0.8), d('Sindh', 68.5, 25.5, 120, 0.6),
    ]),
    'wine': ('Vineyards', '#7A1F3D', [
        d('Bordeaux', -0.6, 44.9, 70, 2.5), d('Burgundy', 4.8, 47.0, 70, 2.0), d('Champagne', 4.0, 49.1, 50, 1.6), d('Rhone Valley', 4.8, 44.8, 90, 1.6),
        d('Languedoc', 3.4, 43.4, 110, 1.8), d('Loire Valley', 0.7, 47.3, 110, 1.2), d('Rhine and Mosel', 7.5, 50.0, 90, 1.6),
        d('Douro (Port)', -7.6, 41.15, 60, 1.6), d('Jerez (Sherry)', -6.1, 36.7, 50, 1.4), d('Rioja', -2.5, 42.45, 50, 1.0),
        d('La Mancha', -3.0, 39.2, 130, 1.0), d('Madeira', -16.95, 32.75, 25, 1.0), d('Tokaj', 21.4, 48.1, 40, 1.0),
        d('Tuscany', 11.2, 43.4, 90, 1.4), d('Piedmont', 8.0, 44.7, 70, 1.2), d('Sicily (Marsala)', 13.5, 37.6, 110, 1.2),
        d('Constantia (Cape)', 18.4, -34.0, 40, 0.8), d('Kakheti (Georgia)', 45.6, 41.9, 70, 0.8), d('Crimea', 34.5, 44.8, 70, 0.6),
        d('Danube and Hungary', 18.5, 46.5, 160, 1.0), d('Greek islands and Morea', 22.5, 37.5, 130, 0.8),
        d('Mendoza', -68.8, -33.0, 70, 0.5), d('Central Chile', -71.0, -34.5, 120, 0.6),
    ]),
}

# the 1830s rubber trade was wild rubber tapped in the Amazon (Para): the Asian plantations came in the 1870s+
RUBBER = ('Natural Rubber (wild)', '#E0559B', [
    d('Para and the lower Amazon', -50.0, -1.5, 250, 1.6), d('Amazonia (wild rubber)', -60.0, -4.0, 500, 0.8),
    d('Beni (wild rubber)', -66.0, -11.5, 200, 0.5), d('Putumayo and Loreto (wild rubber)', -73.5, -3.0, 200, 0.5),
    d('Central America (Castilla rubber)', -84.5, 12.0, 200, 0.3),
])

# ---------------------------------------------------------------- items
ITEMS = {   # id: display name
    'cotton': 'Raw Cotton', 'tobacco': 'Tobacco', 'opium': 'Opium', 'coffee': 'Coffee', 'tea': 'Tea', 'spices': 'Spices',
    'indigo': 'Indigo', 'raw_silk': 'Raw Silk', 'rice': 'Rice', 'maize': 'Maize', 'flax': 'Flax', 'wine': 'Wine', 'rum': 'Rum',
    'cloth': 'Cloth', 'latex': 'Raw Rubber',
}

FOOD_ADD = {'octocraft:rice': 1, 'octocraft:maize': 1, 'minecraft:egg': 1}   # eggs: the farm's poultry line (0.3)
LUXURY = {   # units of the "luxuries" supply a piece covers
    'octocraft:tobacco': 2, 'octocraft:coffee': 2, 'octocraft:tea': 2, 'octocraft:spices': 3, 'octocraft:wine': 2,
    'octocraft:rum': 2, 'octocraft:opium': 3, 'octocraft:raw_silk': 3, 'minecraft:sugar': 1, 'minecraft:cocoa_beans': 1,
}

# ---------------------------------------------------------------- buildings
PLANTATION = 'octocraft:resources/rubber_plantation'     # placeholder structures until the building redo
FARM = 'octocraft:food/wheat_farm'
PASTURE = 'octocraft:food/livestock_farm'


def plantation(name, deposit, desc, out, n, cycle=30, workers=10, cost=None):
    return {'name': name, 'category': 'resources', 'structure': PLANTATION, 'description': desc, 'deposit': deposit,
            'national': True, 'cost': cost or {'wood': 140, 'stone': 30},
            'production': {'workers': workers, 'cycle_seconds': cycle, 'outputs': {out: n}}}


def farm(name, desc, outputs, structure=FARM, workers=6, cycle=20, cost=None):
    return {'name': name, 'category': 'food', 'structure': structure, 'description': desc,
            'cost': cost or {'wood': 100, 'stone': 30}, 'production': {'workers': workers, 'cycle_seconds': cycle, 'outputs': outputs}}


def mill(name, structure, desc, recipes, workers=6, tier='settlement', cost=None):
    return {'name': name, 'category': 'industry', 'structure': structure, 'description': desc, 'min_tier': tier,
            'cost': cost or {'wood': 120, 'stone': 80, 'brick': 40},
            'production': {'workers': workers, 'lines': ['settlement', 'town', 'city'], 'recipes': recipes}}


def recipe(id, name, family, inputs, outputs, cycle=20):
    return {'id': id, 'name': name, 'family': family, 'cycle_seconds': cycle, 'inputs': inputs, 'outputs': outputs}


BUILDINGS = {
    'cotton_plantation': plantation('Cotton Plantation', 'cotton', 'Cotton fields and a gin house. Only where cotton grows.', 'octocraft:cotton', 6),
    'tobacco_plantation': plantation('Tobacco Plantation', 'tobacco', 'Tobacco fields and curing barns. Only in the tobacco lands.', 'octocraft:tobacco', 4),
    'poppy_fields': plantation('Poppy Fields', 'opium', 'Opium poppies, lanced by hand. Only in the opium districts.', 'octocraft:opium', 2, cycle=40),
    'sugar_plantation': plantation('Sugar Plantation', 'sugar', 'Cane fields cut for the mill. Only where cane grows.', 'minecraft:sugar_cane', 8),
    'coffee_plantation': plantation('Coffee Plantation', 'coffee', 'Coffee bushes on the hillsides and drying floors.', 'octocraft:coffee', 4),
    'tea_garden': plantation('Tea Garden', 'tea', 'Terraced tea bushes picked by hand.', 'octocraft:tea', 4),
    'spice_garden': plantation('Spice Garden', 'spices', 'Nutmeg, clove, pepper or cinnamon groves. Only in the spice lands.', 'octocraft:spices', 3, cycle=40),
    'indigo_plantation': plantation('Indigo Plantation', 'indigo', 'Indigo fields and steeping vats for the dye.', 'octocraft:indigo', 4),
    'cocoa_plantation': plantation('Cocoa Plantation', 'cocoa', 'Cacao trees in the shade of taller trees.', 'minecraft:cocoa_beans', 4),
    'sericulture_farm': plantation('Sericulture Farm', 'silk', 'Mulberry groves and silkworm sheds, reeling raw silk.', 'octocraft:raw_silk', 2, cycle=40),
    'rice_paddies': plantation('Rice Paddies', 'rice', 'Flooded paddies on the river plains. Only where rice is grown.', 'octocraft:rice', 10, cycle=20, workers=8,
                               cost={'wood': 80, 'stone': 40}),
    'vineyard': plantation('Vineyard', 'wine', 'Vines, a press house and a cellar. Only in the wine country.', 'octocraft:wine', 3, cycle=30, workers=6),
    'maize_farm': farm('Maize Farm', 'Fields of maize (Indian corn): food for people and fodder.', {'octocraft:maize': 8}),
    'potato_farm': farm('Potato Farm', 'Potato fields: the poor man\'s staple.', {'minecraft:potato': 10}),
    'flax_farm': farm('Flax Farm', 'Flax for linen, retted in the fields.', {'octocraft:flax': 6}),
    'sheep_farm': farm('Sheep Farm', 'Sheep on the pasture: wool for the mills and mutton.', {'minecraft:white_wool': 4, 'minecraft:mutton': 2},
                       structure=PASTURE),
    'sugar_mill': mill('Sugar Mill', 'octocraft:industry/brickworks', 'Crushes cane and boils the juice down to sugar; the molasses to rum.', [
        recipe('sugar', 'Sugar', 'sugar', {'minecraft:sugar_cane': 4}, {'minecraft:sugar': 4}),
        recipe('rum', 'Rum', 'sugar', {'minecraft:sugar_cane': 4}, {'octocraft:rum': 2}, cycle=30)]),
    'textile_mill': mill('Textile Mill', 'octocraft:industry/clothing_factory', 'Spinning and weaving: cotton, wool or flax into cloth.', [
        recipe('cotton_cloth', 'Cotton cloth', 'cloth', {'octocraft:cotton': 3}, {'octocraft:cloth': 4}),
        recipe('woollen_cloth', 'Woollen cloth', 'cloth', {'minecraft:white_wool': 2}, {'octocraft:cloth': 3}),
        recipe('linen', 'Linen', 'cloth', {'octocraft:flax': 3}, {'octocraft:cloth': 3})], workers=8, tier='town'),
}


def main():
    for k, (name, col, deps) in DEPOSITS.items():
        save(os.path.join(DATA, 'resource_deposit', k + '.json'), {'name': name, 'color': col, 'deposits': deps})
    save(os.path.join(DATA, 'resource_deposit', 'rubber.json'), {'name': RUBBER[0], 'color': RUBBER[1], 'deposits': RUBBER[2]})
    for k, b in BUILDINGS.items():
        b['structure'] = structure_for(k, b['structure'])
        save(os.path.join(DATA, 'town_building', k + '.json'), b)
    rp = os.path.join(DATA, 'town_building', 'rubber_plantation.json')
    if os.path.exists(rp):
        b = json.load(open(rp, encoding='utf-8'))
        b['name'] = 'Rubber Tapping Camp'
        b['description'] = 'Tappers working the wild rubber trees of the forest. Only in the Amazon rubber country.'
        save(rp, b)
    for k in ITEMS:
        save(os.path.join(ASSETS, 'models', 'item', k + '.json'), {'parent': 'minecraft:item/generated', 'textures': {'layer0': 'octocraft:item/' + k}})
    lp = os.path.join(ASSETS, 'lang', 'en_us.json')
    lang = json.load(open(lp, encoding='utf-8'))
    for k, v in ITEMS.items():
        lang['item.octocraft.' + k] = v
    lang['supply.octocraft.luxury'] = 'Luxuries'
    save(lp, lang)
    fp = os.path.join(DATA, 'building_supply', 'food.json')
    food = json.load(open(fp, encoding='utf-8'))
    food['items'].update(FOOD_ADD)
    save(fp, food)
    save(os.path.join(DATA, 'building_supply', 'luxury.json'), {'name': 'Luxuries', 'icon': 'octocraft:tobacco', 'order': 7, 'items': LUXURY})
    cp = os.path.join(DATA, 'tags', 'item', 'cloth.json')
    cloth = json.load(open(cp, encoding='utf-8'))
    if 'octocraft:cloth' not in cloth['values']:
        cloth['values'].append('octocraft:cloth')
    save(cp, cloth)
    print(len(DEPOSITS) + 1, 'deposit files,', sum(len(v[2]) for v in DEPOSITS.values()) + len(RUBBER[2]), 'regions;',
          len(BUILDINGS), 'buildings;', len(ITEMS), 'items')


if __name__ == '__main__':
    main()
