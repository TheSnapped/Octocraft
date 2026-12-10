"""Download period reference images (Wikimedia Commons) for the 1830s building and model redo.

    python tools/fetch_refs.py [topic-substring ...]

Saves small copies outside the repo, in Desktop/OCTOCRAFT MAIN/references/<group>/<topic>/, with SOURCES.md
(title, author, licence, page) and a contact sheet per group (_sheet_<group>.png). They are for reference only:
nothing from them goes into the mod's assets.
"""
import html, json, os, re, sys, time, urllib.parse, urllib.request

from PIL import Image, ImageDraw

ROOT = os.path.join(os.path.expanduser('~'), 'Desktop', 'OCTOCRAFT MAIN', 'references')
UA = {'User-Agent': 'octocraft-reference-fetch/1.0'}
API = 'https://commons.wikimedia.org/w/api.php?'

TOPICS = {
    'housing': {
        'anglo_georgian_terrace': 'Georgian terrace London 1830',
        'anglo_federal_rowhouse': 'Federal style rowhouse Boston',
        'anglo_new_england_house': 'Greek Revival house New England 1830s',
        'french_restoration_paris': 'Paris rue 1830 lithograph',
        'french_provincial_house': 'maison bourgeoise volets XIXe siècle',
        'low_canal_houses': 'Amsterdam canal houses 19th century painting',
        'central_biedermeier': 'Biedermeier Haus Wien',
        'central_fachwerk': 'Fachwerkhaus Marktplatz',
        'eastern_izba': 'Russian izba wooden house',
        'eastern_empire_manor': 'Russian Empire style house Moscow 1830',
        'swedish_falu_house': 'Swedish red wooden house falu',
        'swedish_bergen': 'Bryggen Bergen wooden houses',
        'med_italian_town': 'Italian town 1830 painting street',
        'med_greek_island': 'Greek island houses traditional',
        'nafrica_medina': 'medina house courtyard Fez',
        'nafrica_kasbah': 'kasbah Ait Benhaddou',
        'samerica_cusco_colonial': 'colonial house balcony Lima',
        'samerica_ouro_preto': 'Ouro Preto colonial houses',
        'chinese_siheyuan': 'siheyuan Beijing courtyard house',
        'chinese_huizhou': 'Huizhou architecture Hongcun',
        'chinese_canton_1830': 'Canton factories painting 1830',
        'japanese_machiya': 'machiya Kyoto townhouse',
        'japanese_edo_street': 'Hiroshige street Edo',
        'japanese_minka': 'minka gassho farmhouse',
        'indian_haveli': 'haveli Rajasthan',
        'indian_calcutta_1830': 'Calcutta 1830 painting',
        'indian_bengal_hut': 'Bengal village hut thatched',
    },
    'civic': {
        'anglo_coaching_inn': 'coaching inn England',
        'anglo_town_hall_1830': 'town hall Greek Revival 1830s',
        'french_mairie': 'mairie hôtel de ville XIXe',
        'central_rathaus': 'Rathaus historisch Marktplatz',
        'eastern_orthodox_church': 'Russian Orthodox church 19th century neoclassical',
        'japanese_temple': 'Japanese Buddhist temple Edo period',
        'chinese_yamen': 'yamen Chinese government office',
        'chinese_temple': 'Chinese temple Qing dynasty',
        'indian_temple': 'Hindu temple 19th century painting',
        'indian_mosque': 'Jama Masjid Delhi',
        'nafrica_mosque': 'Moroccan mosque minaret',
        'samerica_cathedral': 'colonial cathedral Spanish America plaza',
        'market_hall': 'market hall 19th century covered',
    },
    'industry': {
        'cornish_engine_house': 'Cornish engine house',
        'mine_headframe_19c': 'horse gin mine whim',
        'bottle_kiln': 'bottle kiln pottery Stoke',
        'glass_cone': 'glass cone Catcliffe',
        'oast_house': 'oast house Kent',
        'ropewalk': 'ropery Chatham dockyard',
        'textile_mill_1830': 'Lowell mill 19th century',
        'masson_mill': 'cotton mill Derbyshire Arkwright',
        'paper_mill_water': 'water mill paper mill 19th century',
        'powder_mill': 'gunpowder mill Faversham',
        'cannon_foundry': 'cannon foundry 19th century',
        'sugar_windmill': 'sugar mill windmill Barbados',
        'sugar_boiling_house': 'sugar plantation boiling house',
        'tobacco_barn': 'tobacco barn',
        'tea_factory': 'tea plantation Assam 19th century',
        'rice_terraces': 'rice terraces',
        'indigo_vats': 'indigo factory Bengal',
        'salt_works': 'saline royale Arc-et-Senans',
        'whaling_try_works': 'whaling station try works',
        'fur_post': 'York Factory Hudson Bay',
        'fort_vancouver': 'Fort Vancouver stockade',
        'brewery_19c': 'brewery 19th century engraving',
        'distillery': 'whisky distillery pagoda kiln',
        'charcoal_clamp': 'charcoal kiln traditional',
        'slave_cabins': 'slave cabins plantation',
        'plantation_great_house': 'plantation house antebellum',
        'vineyard_chateau': 'chateau vineyard Bordeaux',
        'coffee_fazenda': 'fazenda cafe Brasil',
        'mint_building': 'Royal Mint Tower Hill',
        'smelting_works': 'copper smelting works Swansea',
    },
    'infra': {
        'railway_station_1830': 'Liverpool and Manchester Railway Crown Street',
        'early_railway': 'Liverpool Manchester Railway 1831 print',
        'dockyard': 'Chatham dockyard covered slip',
        'harbour_1830': 'harbour warehouses 1830 painting',
        'canal_lock': 'canal lock warehouse 19th century',
        'coaching_bridge': 'stone bridge 19th century engraving',
    },
    'military': {
        'martello_tower': 'Martello tower',
        'star_fort': 'star fort bastion aerial',
        'redoubt': 'redoubt earthwork fortification',
        'barracks_19c': 'barracks 19th century parade ground',
        'gun_battery': 'coastal gun battery 19th century',
        'palisade_fort': 'palisade stockade fort',
        'chevaux_de_frise': 'cheval de frise',
        'gabions': 'gabions fortification 19th century',
    },
    'natives': {
        'plains_tipi_bodmer': 'Karl Bodmer tipi',
        'mandan_earth_lodge': 'Mandan earth lodge Catlin',
        'iroquois_longhouse': 'Iroquois longhouse',
        'wigwam': 'wigwam Ojibwe birch bark',
        'pnw_plank_house': 'Haida plank house totem',
        'pueblo': 'Taos Pueblo',
        'seminole_chickee': 'Seminole chickee',
        'grass_house_wichita': 'Wichita grass house',
        'inuit_igloo': 'igloo Inuit',
        'zulu_beehive_hut': 'Zulu beehive hut',
        'maasai_manyatta': 'Maasai manyatta',
        'west_african_round_hut': 'West Africa village round huts thatched',
        'khoikhoi_matjieshuis': 'matjieshuis',
        'maori_pa': 'Maori pa palisade',
        'maori_whare': 'whare runanga',
        'aboriginal_gunyah': 'gunyah Aboriginal shelter',
        'amazon_maloca': 'maloca',
        'mapuche_ruka': 'ruka mapuche',
        'polynesian_fale': 'Samoan fale',
        'sami_goahti': 'goahti Sami',
        'mongol_ger': 'ger yurt Mongolia',
        'bedouin_tent': 'Bedouin tent',
        'tuareg_tent': 'Tuareg tent',
        'ainu_chise': 'Ainu chise house',
        'dayak_longhouse': 'Dayak longhouse',
    },
}

IMG_EXT = ('.jpg', '.jpeg', '.png')


def get(url):
    for attempt in range(4):
        try:
            with urllib.request.urlopen(urllib.request.Request(url, headers=UA), timeout=40) as r:
                return r.read()
        except Exception as e:
            if attempt == 3:
                raise
            time.sleep(2 + 3 * attempt)


def search(q, n):
    p = {'action': 'query', 'generator': 'search', 'gsrsearch': q + ' filetype:bitmap', 'gsrnamespace': 6, 'gsrlimit': n * 3,
         'prop': 'imageinfo', 'iiprop': 'url|extmetadata|size', 'iiurlwidth': 520, 'format': 'json'}
    data = json.loads(get(API + urllib.parse.urlencode(p)))
    pages = sorted(data.get('query', {}).get('pages', {}).values(), key=lambda pg: pg.get('index', 99))
    out = []
    for pg in pages:
        ii = (pg.get('imageinfo') or [{}])[0]
        if not pg['title'].lower().endswith(IMG_EXT) or 'thumburl' not in ii:
            continue
        md = ii.get('extmetadata', {})
        txt = lambda k: re.sub('<[^>]+>', '', html.unescape(md.get(k, {}).get('value', ''))).strip()
        out.append({'title': pg['title'], 'thumb': ii['thumburl'], 'page': ii.get('descriptionurl', ''),
                    'author': txt('Artist')[:80], 'licence': txt('LicenseShortName'), 'date': txt('DateTimeOriginal')[:40]})
        if len(out) >= n:
            break
    return out


def sheet(group, entries):
    cell, cols = 260, 6
    rows = (len(entries) + cols - 1) // cols
    s = Image.new('RGB', (cols * cell, rows * (cell + 16)), (40, 40, 40))
    d = ImageDraw.Draw(s)
    for i, (label, path) in enumerate(entries):
        try:
            im = Image.open(path).convert('RGB')
            im.thumbnail((cell - 6, cell - 6))
            x, y = (i % cols) * cell, (i // cols) * (cell + 16)
            s.paste(im, (x + 3, y + 3))
            d.text((x + 4, y + cell), label[:40], fill=(230, 230, 230))
        except Exception:
            pass
    s.save(os.path.join(ROOT, '_sheet_%s.png' % group))


def main():
    only = sys.argv[1:]
    for group, topics in TOPICS.items():
        entries = []
        for topic, q in topics.items():
            folder = os.path.join(ROOT, group, topic)
            have = [f for f in os.listdir(folder) if f.endswith('.jpg')] if os.path.isdir(folder) else []
            if have and not (only and any(o in topic for o in only)):
                entries += [(topic, os.path.join(folder, f)) for f in sorted(have)]
                continue
            if only and not any(o in topic for o in only):
                continue
            os.makedirs(folder, exist_ok=True)
            try:
                hits = search(q, 3)
            except Exception as e:
                print('  search failed', topic, e)
                continue
            lines = ['# %s\n\nquery: `%s`\n' % (topic, q)]
            for k, h in enumerate(hits):
                path = os.path.join(folder, '%d.jpg' % k)
                try:
                    with open(path, 'wb') as f:
                        f.write(get(h['thumb']))
                    Image.open(path).convert('RGB').save(path, 'JPEG', quality=85)
                except Exception as e:
                    print('  fetch failed', h['title'], e)
                    continue
                entries.append((topic, path))
                lines.append('- %d.jpg: %s; %s; %s; %s; %s' % (k, h['title'], h['author'] or '?', h['licence'] or '?', h['date'] or '?', h['page']))
                time.sleep(0.4)
            open(os.path.join(folder, 'SOURCES.md'), 'w', encoding='utf-8').write('\n'.join(lines) + '\n')
            print(group, topic, len(hits))
        if entries:
            sheet(group, entries)


if __name__ == '__main__':
    main()
