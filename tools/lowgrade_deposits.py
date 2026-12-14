"""Low-grade strategic deposits spread over every continent (0.3 playtest, C22).

    python tools/lowgrade_deposits.py

The real rich workings (resource_deposit/*.json: iron, coal and copper by hand, the rest from
tools/period_resources.py) cluster in Europe and a few famous districts, so a nation settling elsewhere found
nothing to mine. This adds large, poor fields (richness 0.3-0.6, a few hundred km across) of the strategic
resources over the world's real mineral and forest belts: every continent has iron, coal, copper, lead, zinc, tin,
sulphur, saltpetre and timber somewhere, just thin. Mines on them work at their richness (Deposits.richness).
Fields known only from 20th-century finds are left out (Labrador and Pilbara iron, Rwandan tin, New Guinea copper,
Aldan iron and tin), and the names are those of 1850-1880. Every centre lies on land on the 1:500 map.

Idempotent: every deposit it writes is named "... (low-grade)"; a rerun drops those and writes them again, leaving
the real deposits alone. tools/period_resources.py calls apply() at its end, so rerunning it keeps them.
"""
import json, os, zlib

DATA = os.path.join(os.path.dirname(__file__), '..', 'src', 'main', 'resources', 'data', 'octocraft')
TAG = ' (low-grade)'

# region: (lon, lat, radius_km, resources found there, poor and wide)
REGIONS = {
    # ---- North America
    'Appalachian ridges': (-80.0, 38.5, 350, ['iron', 'coal', 'zinc', 'saltpetre']),
    # playability (2026-12-13): every North American player region within ~300 km of iron and coal; real geology,
    # little or none of it worked before 1880
    'Fort Union lignite (Dakota)': (-102.0, 47.0, 400, ['coal']),
    'Black Hills': (-103.6, 44.0, 200, ['iron']),
    'Gulf lignite (Alabama and Mississippi)': (-88.5, 32.0, 300, ['coal']),
    'Florida and Georgia brown ore': (-82.5, 30.3, 300, ['iron']),
    'Chiapas and Tabasco': (-92.5, 17.0, 300, ['iron', 'coal']),
    'Yucatan limestone': (-89.0, 20.3, 250, ['iron']),
    'Deer Creek (Arizona)': (-110.6, 33.1, 300, ['coal']),
    'Sonora (Santa Clara)': (-110.0, 28.6, 250, ['coal']),
    'Trans-Pecos (El Paso)': (-105.0, 31.5, 300, ['iron', 'coal']),
    'Jalisco': (-103.5, 20.5, 250, ['coal']),
    "Newfoundland (St George's Bay)": (-58.5, 48.3, 200, ['coal']),
    'Lower Volga': (46.0, 48.0, 300, ['iron', 'coal']),
    'Canadian Shield (Ontario)': (-83.0, 48.5, 400, ['iron', 'copper', 'naval_timber']),
    'Canadian Shield (Quebec)': (-72.0, 50.5, 350, ['iron', 'copper', 'zinc', 'naval_timber']),
    'Colorado Rockies': (-106.0, 39.0, 350, ['lead', 'zinc', 'copper', 'coal']),
    'Montana and Idaho Rockies': (-113.0, 46.5, 300, ['copper', 'lead', 'zinc', 'iron', 'coal']),
    'Arizona and southern California ranges': (-114.0, 33.8, 350, ['iron', 'copper', 'lead']),
    'Great Basin': (-117.0, 39.0, 350, ['copper', 'lead', 'sulphur', 'saltpetre']),
    'Ozark plateau': (-92.0, 37.0, 250, ['lead', 'zinc', 'iron']),
    'Illinois basin': (-88.5, 38.5, 250, ['coal']),
    'Pacific Northwest forests': (-122.5, 46.0, 300, ['naval_timber', 'coal']),
    'Sierra Madre Occidental': (-105.5, 25.5, 350, ['lead', 'copper', 'zinc', 'sulphur']),
    'Mexican plateau': (-100.0, 21.0, 250, ['sulphur', 'saltpetre', 'iron']),
    'Sierra Madre Oriental': (-101.0, 26.5, 300, ['coal', 'iron', 'lead', 'zinc']),
    'Southern Mexican highlands': (-98.0, 17.8, 250, ['iron', 'coal', 'copper', 'lead']),
    'Gulf coastal plain': (-91.0, 31.5, 350, ['coal', 'iron']),
    'Great Lakes woods': (-88.0, 45.7, 300, ['naval_timber', 'iron', 'copper']),
    # ---- Central and South America
    'Central American highlands': (-88.0, 14.5, 250, ['sulphur', 'copper', 'naval_timber']),
    'Brazilian Highlands': (-45.0, -17.0, 400, ['iron', 'tin', 'saltpetre']),
    'Southern Brazil': (-51.5, -29.0, 250, ['coal', 'copper']),
    'Peruvian Andes': (-75.0, -11.5, 300, ['copper', 'lead', 'zinc']),
    'Atacama and Chilean Andes': (-69.5, -25.0, 300, ['copper', 'sulphur', 'saltpetre']),
    'Bolivian Altiplano': (-67.5, -19.0, 250, ['tin', 'lead', 'zinc']),
    'Patagonia': (-69.0, -44.0, 300, ['coal', 'iron']),
    'Guiana Shield': (-60.0, 5.0, 350, ['iron', 'tin', 'naval_timber']),
    'Colombian Andes': (-74.5, 5.5, 250, ['coal', 'iron', 'copper']),
    'Amazon forest (Para)': (-52.0, -3.0, 350, ['naval_timber']),
    'Argentine Sierras (Cordoba)': (-64.5, -31.5, 250, ['lead', 'copper', 'tin']),
    # ---- Europe
    'Scandinavian shield': (17.0, 63.0, 350, ['iron', 'copper', 'zinc', 'naval_timber']),
    'Karelia and Finland': (29.0, 63.0, 300, ['iron', 'copper', 'naval_timber']),
    'Central European uplands': (12.0, 50.0, 250, ['coal', 'lead', 'zinc', 'tin']),
    'Iberian meseta': (-5.0, 40.0, 300, ['iron', 'lead', 'copper', 'tin', 'saltpetre']),
    'Balkan mountains': (21.0, 43.0, 300, ['copper', 'lead', 'zinc', 'iron']),
    'Ural mountains': (59.0, 58.0, 400, ['iron', 'copper', 'coal', 'naval_timber']),
    'Donets steppe': (38.0, 48.0, 250, ['coal', 'iron']),
    'Caucasus': (44.0, 42.5, 250, ['copper', 'lead', 'sulphur']),
    'British uplands': (-3.0, 54.5, 200, ['coal', 'iron', 'lead']),
    'Apennines': (13.0, 42.5, 200, ['sulphur', 'iron', 'copper']),
    'Massif Central': (3.0, 45.0, 200, ['coal', 'lead', 'zinc']),
    'Carpathians': (24.0, 47.5, 250, ['iron', 'copper', 'lead', 'naval_timber']),
    'Russian forest belt (Vologda)': (40.0, 60.0, 400, ['naval_timber', 'iron', 'saltpetre']),
    # ---- Africa
    'Atlas mountains': (-5.0, 32.0, 300, ['iron', 'lead', 'zinc', 'copper']),
    'Guinea highlands': (-10.0, 9.0, 300, ['iron', 'naval_timber']),
    'Jos plateau': (9.0, 10.0, 300, ['tin', 'zinc', 'lead']),
    'Katanga (Garenganze)': (26.5, -11.0, 400, ['copper', 'tin', 'zinc']),
    'Zambezi plateau (Mashonaland)': (30.0, -18.5, 350, ['coal', 'iron', 'copper']),
    'Transvaal and Natal': (29.0, -26.0, 350, ['coal', 'iron', 'tin', 'lead']),
    'Ethiopian highlands': (39.0, 10.0, 300, ['iron', 'sulphur', 'saltpetre']),
    'Eastern Desert (Egypt and Nubia)': (33.5, 24.0, 250, ['saltpetre', 'copper', 'iron']),
    'Madagascar': (47.0, -19.0, 250, ['iron', 'coal', 'naval_timber']),
    'Damaraland': (17.0, -21.0, 300, ['copper', 'lead', 'zinc']),
    'Air and the Sahel': (8.0, 17.5, 300, ['tin', 'copper', 'saltpetre']),
    'Congo forest': (20.0, 0.0, 400, ['naval_timber', 'iron']),
    'Great Lakes of Africa': (31.5, -3.0, 300, ['iron']),
    # ---- Asia
    'Anatolian plateau': (33.0, 39.0, 350, ['copper', 'lead', 'zinc', 'coal', 'sulphur']),
    'Zagros and Persia': (51.0, 32.0, 350, ['copper', 'lead', 'zinc', 'sulphur', 'saltpetre']),
    'Afghan highlands': (67.0, 34.0, 300, ['iron', 'copper', 'lead']),
    'Turkestan': (68.0, 40.5, 250, ['coal', 'copper', 'lead', 'sulphur']),
    'Kazakh steppe': (72.0, 48.0, 400, ['copper', 'coal', 'iron', 'lead']),
    'Altai and Kuznetsk': (87.0, 53.0, 400, ['coal', 'iron', 'zinc', 'lead']),
    'Siberian taiga (Yenisei)': (95.0, 60.0, 400, ['naval_timber', 'iron', 'coal']),
    'Aldan and Yakutia': (125.0, 59.0, 400, ['coal']),
    'Amur and Ussuri': (134.0, 48.5, 350, ['naval_timber', 'tin', 'coal', 'lead']),
    'Mongolian steppe': (105.0, 47.0, 400, ['copper', 'coal', 'iron']),
    'Deccan plateau': (77.0, 18.0, 400, ['iron', 'coal', 'saltpetre']),
    'Chota Nagpur': (85.0, 23.0, 250, ['coal', 'iron', 'copper']),
    'Ganges plain': (81.0, 26.5, 300, ['saltpetre']),
    'Burmese hills': (96.0, 21.5, 300, ['lead', 'zinc', 'tin', 'naval_timber']),
    'Siamese and Malay hills': (100.5, 14.0, 300, ['tin', 'naval_timber']),
    'Yunnan and Guizhou': (104.0, 26.0, 300, ['copper', 'tin', 'zinc', 'lead', 'sulphur']),
    'Shanxi and Shaanxi': (111.5, 37.0, 300, ['coal', 'iron', 'saltpetre']),
    'Manchuria': (125.0, 43.0, 350, ['coal', 'iron', 'naval_timber']),
    'Southern China hills': (113.0, 25.5, 300, ['tin', 'lead', 'zinc', 'iron']),
    'Korea': (127.5, 38.0, 200, ['iron', 'coal', 'copper']),
    'Honshu': (138.0, 36.5, 200, ['copper', 'sulphur', 'coal']),
    'Borneo': (114.0, 1.0, 300, ['coal', 'naval_timber', 'tin']),
    'Sumatra': (101.5, -0.5, 250, ['coal', 'tin', 'sulphur']),
    'Luzon': (121.0, 16.5, 150, ['copper', 'sulphur', 'iron']),
    'Hejaz and Asir': (41.0, 22.0, 300, ['copper', 'iron', 'saltpetre']),
    'Oman mountains': (57.0, 23.0, 150, ['copper']),
    # ---- Oceania
    'Western Australian shield': (121.0, -28.0, 450, ['copper', 'tin']),
    'Queensland ranges': (146.0, -21.0, 400, ['copper', 'coal', 'tin']),
    'New South Wales': (149.5, -32.5, 300, ['coal', 'iron', 'lead', 'zinc']),
    'South Australian ranges': (138.5, -32.0, 300, ['copper', 'lead', 'zinc']),
    'Tasmania': (146.5, -42.0, 120, ['tin', 'iron', 'zinc', 'naval_timber']),
    'New Zealand': (171.5, -43.0, 200, ['coal', 'naval_timber', 'sulphur']),
    'New Guinea': (144.0, -6.0, 300, ['naval_timber']),
}

RESOURCES = ['iron', 'coal', 'copper', 'lead', 'zinc', 'tin', 'sulphur', 'saltpetre', 'naval_timber']


def _hash(s):
    return zlib.crc32(s.encode('utf-8'))


def lowgrade():
    """resource -> its low-grade deposits"""
    out = {r: [] for r in RESOURCES}
    for name, (lon, lat, km, res) in REGIONS.items():
        for r in res:
            h = _hash(name + '/' + r)
            rich = round(0.3 + (h % 31) / 100.0, 2)                     # 0.30..0.60
            size = round(km * (0.7 + ((h >> 8) % 31) / 100.0))         # 70-100 % of the belt
            dx = ((h >> 16) % 21 - 10) / 10.0 * km / 300.0              # off the belt's middle, so fields don't all stack
            dz = ((h >> 24) % 21 - 10) / 10.0 * km / 300.0
            out[r].append({'name': name + TAG, 'lon': round(lon + dx, 2), 'lat': round(lat + dz, 2),
                           'radius_km': size, 'richness': rich})
    return out


def apply():
    total = 0
    for r, deps in lowgrade().items():
        p = os.path.join(DATA, 'resource_deposit', r + '.json')
        with open(p, encoding='utf-8') as f:
            s = json.load(f)
        s['deposits'] = [x for x in s['deposits'] if not x['name'].endswith(TAG)] + deps
        with open(p, 'w', encoding='utf-8', newline='\n') as f:
            json.dump(s, f, indent=2, ensure_ascii=False)
            f.write('\n')
        total += len(deps)
    print(total, 'low-grade deposits over', len(REGIONS), 'regions in', len(RESOURCES), 'resources')


if __name__ == '__main__':
    apply()
