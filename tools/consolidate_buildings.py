"""Folds the many single-product production and resource buildings into a few general ones.

Run after period_economy.py / period_resources.py / period_food.py (which still write the old one-product
buildings): it reads their recipes, writes the merged buildings and deletes the old files.

Each merged building keeps every old design as one of its looks ("structures" list). A product's "design" is
the index of the look it came from, so a plantation placed on a coffee deposit shows the coffee fazenda.
Products with a "deposit" only work on that deposit; the product menu skips the ones not under the building.
"""
import json, os, glob

ROOT = os.path.join(os.path.dirname(__file__), '..', 'src', 'main', 'resources', 'data', 'octocraft')
TB = os.path.join(ROOT, 'town_building')


def load(k):
    p = os.path.join(TB, k + '.json')
    return json.load(open(p, encoding='utf-8')) if os.path.exists(p) else None


def pretty(k):
    return k.replace('_', ' ').capitalize()


# group: (id, name, category, description, cost, workers, lines, min_tier, extra, members)
# a member is an old building id, or a dict for a product that never had its own building
GROUPS = [
    ('farm', 'Farm', 'food',
     'Fields, barns and pasture. Pick a crop or herd per line: grain, maize, potatoes, flax, hemp, hops, hay, '
     'cattle, sheep, dairy, poultry, a stud farm for cavalry remounts or saltpetre beds. Press V for another look.',
     {'wood': 100, 'stone': 30}, 6, ['settlement', 'town', 'city'], None, {},
     ['wheat_farm', 'oat_farm', 'barley_farm', 'rye_farm', 'maize_farm', 'potato_farm', 'flax_farm', 'hemp_farm',
      'hop_garden', 'hay_meadow', 'livestock_farm', 'sheep_farm', 'dairy',
      # 0.3: chickens for feathers and eggs (C13), horses (C25), nitre anywhere for powder (C23)
      {'id': 'poultry', 'name': 'Poultry', 'family': 'farm', 'design': 'octocraft:farm/poultry_farm', 'cycle_seconds': 20,
       'outputs': {'minecraft:chicken': 3, 'minecraft:egg': 4, 'minecraft:feather': 2}},
      {'id': 'stud_farm', 'name': 'Stud farm (cavalry remounts)', 'family': 'livestock', 'design': 'livestock_farm',
       'cycle_seconds': 60, 'inputs': {'minecraft:hay_block': 2, 'minecraft:wheat': 6},
       'outputs': {'octocraft:cavalry_horse': 1}},
      {'id': 'saltpetre_beds', 'name': 'Saltpetre beds (nitre from manure and straw)', 'family': 'nitre',
       'design': 'octocraft:works/saltpetre_works', 'cycle_seconds': 40, 'inputs': {'minecraft:hay_block': 1},
       'outputs': {'octocraft:saltpetre': 2}}]),
    ('plantation', 'Plantation', 'resources',
     'An estate on a crop deposit (world map: Resources): cotton, sugar, tobacco, coffee, tea, rice, spices, dyes, '
     'silk, wine, olives, rubber, quinine and the rest. It can only grow what its ground carries, and takes the look '
     'of the first crop there.',
     {'wood': 140, 'stone': 40}, 10, ['settlement', 'town', 'city'], None, {'national': True},
     ['cotton_plantation', 'sugar_plantation', 'tobacco_plantation', 'coffee_plantation', 'tea_garden',
      'rice_paddies', 'spice_garden', 'indigo_plantation', 'cocoa_plantation', 'poppy_fields', 'sericulture_farm',
      'vineyard', 'olive_grove', 'rubber_plantation', 'jute_fields', 'palm_oil_groves', 'cochineal_farm',
      'madder_farm', 'logwood_camp', 'cinchona_camp', 'gum_gardens', 'camphor_grove', 'cattle_ranch']),
    ('mine', 'Mine', 'resources',
     'Shafts, pits and quarries. Stone, clay and sand anywhere; ores, coal, salt, sulphur, saltpetre, kaolin and '
     'guano only on their deposit (world map: Resources).',
     {'wood': 160, 'stone': 80, 'brick': 40}, 8, ['settlement', 'town', 'city'], None, {'national': True},
     ['coal_mine', 'iron_mine', 'copper_mine', 'tin_mine', 'lead_mine', 'zinc_mine', 'gold_mine', 'silver_mine',
      'sulphur_works', 'saltpetre_works', 'salt_works', 'clay_pit', 'guano_diggings', 'quarry',
      {'id': 'clay', 'name': 'Clay', 'design': 'clay_pit', 'cycle_seconds': 20, 'outputs': {'minecraft:clay_ball': 6}},
      {'id': 'sand', 'name': 'Sand', 'design': 'quarry', 'cycle_seconds': 20, 'outputs': {'minecraft:sand': 8}}]),
    ('camp', 'Camp', 'resources',
     'A camp in the woods or the wild: timber anywhere; ship timber, tar, furs and ivory on their deposits.',
     {'wood': 100, 'stone': 30}, 6, ['settlement', 'town', 'city'], None, {'national': True},
     [{'id': 'logs', 'name': 'Timber', 'design': 'timber_camp', 'cycle_seconds': 20,
       'outputs': {'minecraft:oak_log': 6}},
      'timber_camp', 'tar_kiln', 'fur_trading_post', 'ivory_trading_post']),
    ('fishery', 'Fishery', 'food',
     'Boats, nets and a jetty on the coast or a river: fish, or whale oil on whaling grounds. Turn it so the jetty '
     'runs out over the water.',
     {'wood': 100, 'stone': 60}, 6, ['settlement', 'town', 'city'], None, {'needs_water': 0.3, 'national': True},
     ['fishery', 'whaling_station']),
    ('kitchen', 'Kitchen', 'food',
     'Ovens, coppers and smoke racks: bread, hardtack, stews, curries, rice, dumplings, sausage, salt pork and '
     'every other dish your people eat.',
     {'wood': 80, 'stone': 40, 'brick': 30}, 4, ['settlement', 'town', 'city'], None, {},
     ['bakery', 'bakehouse', 'cookhouse', 'smokehouse', 'salting_house']),
    ('brewery', 'Brewery', 'industry',
     'Malting floor, mash tuns and stills: beer, spirits and rum.',
     {'wood': 120, 'stone': 80, 'brick': 40}, 6, ['settlement', 'town', 'city'], None, {},
     ['brewery', 'distillery', ('sugar_mill', 'rum')]),
    ('mill', 'Mill', 'industry',
     'Water- or steam-driven mill: cloth, dyed cloth, rope, paper, soap, sugar, cigars and chocolate.',
     {'wood': 120, 'stone': 80, 'brick': 60}, 8, ['settlement', 'town', 'city'], None, {},
     ['textile_mill', 'dye_works', 'ropewalk', 'paper_mill', 'soap_works', ('sugar_mill', 'sugar'), 'cigar_factory',
      'chocolate_maker']),
    ('works', 'Works', 'industry',
     'Kilns, furnaces and saws: planks, charcoal, bricks, glass, glassware, porcelain and coke.',
     {'wood': 80, 'stone': 60, 'brick': 20}, 5, ['settlement', 'town', 'city'], None, {},
     ['sawmill', 'charcoal_kiln', 'brickworks', 'glassworks', 'glasshouse', 'pottery_works', 'coke_ovens']),
    ('foundry', 'Foundry', 'industry',
     'Furnaces, forges and rolling mills: iron, steel, copper, tin, lead, silver, gold, bronze and brass; coins, '
     'rails and steam engines once the town is large enough.',
     {'stone': 120, 'brick': 100}, 6, ['settlement', 'town', 'city'], None, {},
     ['iron_foundry', 'steelworks', 'copper_smelter', 'smelter', 'mint', 'engine_works']),
    ('armoury', 'Armoury', 'military',
     'Arms works and powder mill: rifles, muskets, Gatling guns, cannon, powder, cartridges, shells, uniforms, '
     'field dressings and supply wagons.',
     {'wood': 120, 'stone': 100, 'brick': 80}, 6, ['town', 'city', 'metropolis'], 'town', {},
     # 0.3 (C23): muskets from iron and wood only, rifles add steel; horses come from the farm's stud (C25)
     [{'id': 'rifle', 'name': 'Breech-loading rifles', 'family': 'small_arms', 'design': 'armoury',
       'cycle_seconds': 20, 'inputs': {'minecraft:iron_ingot': 2, 'octocraft:steel_ingot': 1,
                                       'minecraft:oak_planks': 1}, 'outputs': {'octocraft:rifle': 2}},
      {'id': 'musket', 'name': 'Rifle-muskets', 'family': 'small_arms', 'design': 'armoury', 'cycle_seconds': 15,
       'inputs': {'minecraft:iron_ingot': 2, 'minecraft:oak_planks': 1}, 'outputs': {'octocraft:musket': 2}},
      {'id': 'magazine_rifle', 'name': 'Magazine rifles', 'family': 'small_arms', 'design': 'armoury', 'cycle_seconds': 24,
       'inputs': {'octocraft:steel_ingot': 3, 'minecraft:oak_planks': 1}, 'outputs': {'octocraft:magazine_rifle': 2}},
      ('armoury', ()),                                   # the old armoury: its look only (its lines are above)
      'cannon_foundry',
      {'id': 'rifled_gun', 'name': 'Rifled field guns', 'family': 'ordnance', 'design': 'cannon_foundry',
       'cycle_seconds': 60, 'inputs': {'octocraft:steel_ingot': 4, 'minecraft:oak_planks': 2},
       'outputs': {'octocraft:field_gun': 1}},
      {'id': 'machine_gun', 'name': 'Machine guns', 'family': 'small_arms', 'design': 'armoury', 'cycle_seconds': 60,
       'inputs': {'octocraft:steel_ingot': 4, 'octocraft:brass_ingot': 1}, 'outputs': {'octocraft:machine_gun': 1}},
      {'id': 'qf_gun', 'name': 'Quick-firing guns', 'family': 'ordnance', 'design': 'armoury', 'cycle_seconds': 90,
       'inputs': {'octocraft:steel_ingot': 6, 'octocraft:nickel_steel': 2}, 'outputs': {'octocraft:qf_gun': 1}},
      {'id': 'heavy_howitzer', 'name': 'Heavy howitzers', 'family': 'ordnance', 'design': 'armoury', 'cycle_seconds': 150,
       'inputs': {'octocraft:steel_ingot': 12, 'octocraft:nickel_steel': 4}, 'outputs': {'octocraft:heavy_howitzer': 1}},
      {'id': 'barbed_wire', 'name': 'Barbed wire', 'family': 'munitions', 'design': 'armoury', 'cycle_seconds': 20,
       'inputs': {'minecraft:iron_ingot': 1}, 'outputs': {'octocraft:barbed_wire': 8}},
      {'id': 'trench_mortar', 'name': 'Trench mortars', 'family': 'ordnance', 'design': 'armoury', 'cycle_seconds': 45,
       'inputs': {'octocraft:steel_ingot': 3, 'minecraft:oak_planks': 1}, 'outputs': {'octocraft:trench_mortar': 1}},
      {'id': 'hand_grenade', 'name': 'Hand grenades', 'family': 'munitions', 'design': 'armoury', 'cycle_seconds': 20,
       'inputs': {'minecraft:iron_ingot': 1, 'minecraft:gunpowder': 2}, 'outputs': {'octocraft:hand_grenade': 6}},
      'powder_mill',
      {'id': 'cartridges', 'name': 'Cartridges', 'family': 'munitions', 'design': 'powder_mill', 'cycle_seconds': 20,
       'inputs': {'octocraft:brass_ingot': 1, 'octocraft:lead_ingot': 1, 'minecraft:gunpowder': 1},
       'outputs': {'octocraft:small_arms_ammo': 8}},
      # 0.3 (C24): the munitions family's alternatives when lead or brass is short
      {'id': 'iron_ball_cartridges', 'name': 'Cartridges, iron ball (no lead)', 'family': 'munitions',
       'design': 'powder_mill', 'cycle_seconds': 20,
       'inputs': {'octocraft:brass_ingot': 1, 'minecraft:iron_ingot': 1, 'minecraft:gunpowder': 1},
       'outputs': {'octocraft:small_arms_ammo': 6}},
      {'id': 'steel_cartridges', 'name': 'Cartridges, steel-cased (no brass)', 'family': 'munitions',
       'design': 'powder_mill', 'cycle_seconds': 20,
       'inputs': {'octocraft:steel_ingot': 1, 'octocraft:lead_ingot': 1, 'minecraft:gunpowder': 1},
       'outputs': {'octocraft:small_arms_ammo': 8}},
      {'id': 'shells', 'name': 'Shells', 'family': 'munitions', 'design': 'powder_mill', 'cycle_seconds': 30,
       'inputs': {'minecraft:iron_ingot': 1, 'minecraft:gunpowder': 2}, 'outputs': {'octocraft:artillery_shells': 4}},
      ('clothing_factory', ('uniform', 'medical_supplies')),
      # 0.3 (B9): the divisions' supply wagon, from wood, iron and a team of remounts
      {'id': 'supply_wagon', 'name': 'Supply wagons', 'family': 'vehicles', 'design': 'clothing_factory',
       'cycle_seconds': 60, 'inputs': {'minecraft:oak_planks': 8, 'minecraft:iron_ingot': 4, 'octocraft:cavalry_horse': 2},
       'outputs': {'octocraft:truck': 1}}]),
]

# the old buildings that go without a successor (20th-century plants) or are folded in above
DROP = ['small_arms_works', 'munitions_plant', 'artillery_works', 'explosives_works', 'tank_works', 'vehicle_plant',
        'clothing_factory', 'cannon_foundry', 'powder_mill']

NAMES = {  # product names for the old one-product buildings (else the first output's item name)
    'livestock_farm': 'Cattle', 'sheep_farm': 'Sheep', 'dairy': 'Cheese', 'cattle_ranch': 'Cattle ranching',
    'hay_meadow': 'Hay', 'quarry': 'Stone', 'fishery': 'Fish', 'bakery': 'Bread', 'iron_foundry': 'Iron',
    'steelworks': 'Steel', 'copper_smelter': 'Copper', 'sawmill': 'Planks', 'charcoal_kiln': 'Charcoal',
    'brickworks': 'Bricks', 'glassworks': 'Glass', 'coke_ovens': 'Coke',
}


def main():
    olds = {}
    for g in GROUPS:
        for m in g[9]:
            k = m if isinstance(m, str) else m[0] if isinstance(m, tuple) else None
            if k and k not in olds:
                olds[k] = load(k)
    missing = [k for k, v in olds.items() if v is None]
    if missing and not all(os.path.exists(os.path.join(TB, g[0] + '.json')) for g in GROUPS):
        raise SystemExit('missing old buildings: %s' % missing)
    if missing:
        print('already consolidated (old files gone); nothing to do')
        return
    written = []
    for gid, name, cat, desc, cost, workers, lines, tier, extra, members in GROUPS:
        designs, design_of, recipes, seen = [], {}, [], set()

        def design(k):
            st = olds[k].get('structure') if k in olds else None
            if st is None:
                return -1
            if st not in design_of:
                design_of[st] = len(designs)
                designs.append(st)
            return design_of[st]

        for m in members:
            if isinstance(m, dict):
                r = dict(m)
                dk = r.pop('design')
                if ':' in dk:                                  # a structure of its own (no old building had it)
                    if dk not in design_of:
                        design_of[dk] = len(designs)
                        designs.append(dk)
                    d = design_of[dk]
                else:
                    d = design(dk) if dk in olds else -1
                if d >= 0:
                    r['design'] = d
                recipes.append(r)
                continue
            only = None
            if isinstance(m, tuple):
                m, only = m
                if isinstance(only, str):
                    only = (only,)
            b = olds[m]
            p = b.get('production', {})
            d = design(m)
            if 'recipes' in p:
                for r in p['recipes']:
                    if only is not None and r['id'] not in only:
                        continue
                    r = dict(r)
                    if any(x['id'] == r['id'] for x in recipes):
                        r['id'] = m + '_' + r['id']
                    r.setdefault('family', m)
                    if d >= 0:
                        r['design'] = d
                    recipes.append(r)
            elif p.get('outputs'):
                rid = NAMES[m].lower().replace(' ', '_') if m in NAMES else m.replace('_farm', '').replace('_plantation', '')
                r = {'id': rid if m not in seen else m,
                     'name': NAMES.get(m, ''), 'family': gid, 'cycle_seconds': p.get('cycle_seconds', 20)}
                if not r['name']:
                    del r['name']
                if p.get('inputs'):
                    r['inputs'] = p['inputs']
                r['outputs'] = p['outputs']
                if b.get('deposit'):
                    r['deposit'] = b['deposit']
                if d >= 0:
                    r['design'] = d
                recipes.append(r)
            seen.add(m)
        ids = [r['id'] for r in recipes]
        assert len(ids) == len(set(ids)), (gid, [i for i in ids if ids.count(i) > 1])
        out = {'name': name, 'category': cat, 'structures': {'': designs}, 'description': desc}
        if tier:
            out['min_tier'] = tier
        out.update(extra)
        out['cost'] = cost
        out['production'] = {'workers': workers, 'lines': lines, 'recipes': recipes}
        written.append((gid, out, len(recipes), len(designs)))
    keep = {g[0] for g in GROUPS}
    gone = set(olds) | set(DROP)
    for k in sorted(gone - keep):
        p = os.path.join(TB, k + '.json')
        if os.path.exists(p):
            os.remove(p)
    for gid, out, nr, nd in written:
        with open(os.path.join(TB, gid + '.json'), 'w', encoding='utf-8', newline='\n') as f:
            json.dump(out, f, indent=2, ensure_ascii=False)
        print('%-11s %2d products, %2d looks' % (gid, nr, nd))
    print('removed', len(gone - keep), 'old buildings')


if __name__ == '__main__':
    main()
