"""The native peoples (AI tribes, world/Tribes.java): their villages at real 1850-1880 places, their town styles, the
structure lists of the council house and dwellings, warrior skins and names.

    python tools/natives.py

Writes data/octocraft/native_people/<id>.json and town_style/native_<style>.json, adds the native styles to
town_building/town_hall.json and workers_housing.json, copies the citizen skins as warrior skins
(textures/entity/soldier/native_<style>_<n>.png) and adds the culture names to the lang file. Run after
tools/gen_skins.py (the skins) and tools/gen_structures.py (the buildings, tools/bld_native.py).
"""
import json, os, shutil
from collections import OrderedDict

ROOT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "src", "main", "resources")
DATA = os.path.join(ROOT, "data", "octocraft")
ASSETS = os.path.join(ROOT, "assets", "octocraft")

STYLES = OrderedDict([
    ("plains", ("Plains peoples", "Painted hide tipis round a great council tipi; drying racks for meat and hides.")),
    ("woodland", ("Eastern Woodlands", "Birch-bark wigwams; the Haudenosaunee longhouse as the council house.")),
    ("northwest", ("Northwest Coast", "Cedar plank houses with painted fronts and carved house posts.")),
    ("pueblo", ("Pueblo peoples", "Terraced adobe with ladders and vigas round a sunken kiva.")),
    ("southeast", ("Seminole", "Chickees: thatched platforms on cypress posts, open to the breeze.")),
    ("arctic", ("Inuit", "Snow houses with entrance tunnels, skin tents for the summer.")),
    ("zulu", ("Zulu and Nguni", "Beehive huts in a ring round the cattle kraal.")),
    ("maasai", ("Maasai", "Loaf-shaped houses of mud and dung inside a thorn boma.")),
    ("maori", ("Maori", "Whare with red-carved bargeboards, the wharenui, a palisaded pa.")),
    ("amazon", ("Amazonian peoples", "The maloca, the great communal house thatched to the ground, and palm huts.")),
    ("mapuche", ("Mapuche", "The ruka: an oval thatched house, its door to the rising sun.")),
    ("polynesian", ("Polynesian islanders", "Fale: domed thatch on posts over a stone platform, open-sided.")),
    ("sami", ("Sami", "Turf goahti and lavvu tents, a storehouse on a post.")),
    ("mongol", ("Steppe nomads", "Felt gers with painted doors, struck and carried with the herds.")),
    ("desert", ("Desert nomads", "Black goat-hair tents of the Bedouin, the leather tents of the Tuareg.")),
    ("ainu", ("Ainu", "Chise of reed thatch with the god window to the east.")),
    ("dayak", ("Dayak", "Longhouses on stilts with a long gallery and a notched-log ladder.")),
])

# id: (name, style, colour, [(village, lon, lat)])
PEOPLES = {
    "lakota": ("Lakota", "plains", "#9A3A2A", [("Black Hills", -103.6, 44.0), ("Powder River", -106.0, 44.6), ("White River", -101.9, 43.5)]),
    "cheyenne": ("Cheyenne", "plains", "#B8642A", [("Republican Fork", -100.6, 40.0), ("Sand Creek", -102.5, 38.5)]),
    "comanche": ("Comanche", "plains", "#C89A3A", [("Llano Estacado", -101.8, 34.2), ("Red River", -99.0, 34.2), ("Palo Duro", -101.4, 34.95)]),
    "blackfoot": ("Blackfoot", "plains", "#3A3A3A", [("Marias River", -111.5, 48.4), ("Bow River", -113.3, 50.9)]),
    "crow": ("Crow", "plains", "#4A6A9A", [("Bighorn", -107.6, 45.4), ("Yellowstone", -108.5, 45.8)]),
    "ojibwe": ("Ojibwe", "woodland", "#4A7A4A", [("La Pointe", -90.8, 46.8), ("Leech Lake", -94.4, 47.2), ("Sault", -84.35, 46.5)]),
    "haudenosaunee": ("Haudenosaunee", "woodland", "#6A2A5A", [("Onondaga", -76.1, 42.95), ("Tonawanda", -78.4, 43.1), ("Grand River", -80.1, 43.05)]),
    "mikmaq": ("Mi'kmaq", "woodland", "#2A5A7A", [("Restigouche", -66.7, 48.0), ("Shubenacadie", -63.4, 45.1)]),
    "cree": ("Cree", "woodland", "#7A5A2A", [("Lake Winnipeg", -97.0, 52.0), ("Saskatchewan Forks", -105.3, 53.25)]),
    "haida": ("Haida", "northwest", "#8A2A2A", [("Skidegate", -132.0, 53.25), ("Masset", -132.15, 54.0)]),
    "tlingit": ("Tlingit", "northwest", "#2A3A5A", [("Sheet'ka", -135.33, 57.05), ("Chilkat", -135.9, 59.25)]),
    "kwakwakawakw": ("Kwakwaka'wakw", "northwest", "#3A6A6A", [("Tsaxis", -127.15, 50.6), ("Alert Bay", -126.95, 50.58)]),
    "hopi": ("Hopi", "pueblo", "#C87A3A", [("Oraibi", -110.6, 35.87), ("Walpi", -110.38, 35.83)]),
    "zuni": ("Zuni", "pueblo", "#A85A3A", [("Halona", -108.85, 35.07)]),
    "rio_grande_pueblos": ("Rio Grande Pueblos", "pueblo", "#B88A5A", [("Taos", -105.55, 36.44), ("Acoma", -107.58, 34.9), ("Santo Domingo", -106.36, 35.51)]),
    "seminole": ("Seminole", "southeast", "#3A7A5A", [("Big Cypress", -81.1, 26.3), ("Pine Island", -80.4, 26.05)]),
    "inuit": ("Inuit", "arctic", "#7A9AB8", [("Iglulik", -81.8, 69.4), ("Cumberland Sound", -66.0, 65.5), ("Kitikmeot", -105.0, 69.1)]),
    "kalaallit": ("Kalaallit", "arctic", "#9AB8C8", [("Uummannaq", -52.1, 70.7), ("Ammassalik", -37.6, 65.6)]),
    "yupik": ("Yup'ik", "arctic", "#5A7A9A", [("Kuskokwim", -161.8, 60.8), ("Nunivak", -166.2, 60.1)]),
    "zulu": ("Zulu Kingdom", "zulu", "#2A2A2A", [("Ulundi", 31.43, -28.3), ("Nodwengu", 31.4, -28.35), ("Eshowe", 31.46, -28.9)]),
    "xhosa": ("Xhosa", "zulu", "#8A3A2A", [("Butterworth", 28.15, -32.33), ("Peddie", 27.12, -33.2)]),
    "swazi": ("Swazi", "zulu", "#3A5A9A", [("Lobamba", 31.2, -26.45)]),
    "maasai": ("Maasai", "maasai", "#B82A2A", [("Loita", 35.8, -1.8), ("Ngorongoro", 35.6, -3.2), ("Naivasha", 36.4, -0.7)]),
    "samburu": ("Samburu", "maasai", "#C85A2A", [("Maralal", 36.7, 1.1)]),
    "ngapuhi": ("Ngapuhi", "maori", "#5A2A2A", [("Kororareka", 174.1, -35.26), ("Kaikohe", 173.8, -35.41)]),
    "tainui": ("Tainui", "maori", "#2A2A2A", [("Ngaruawahia", 175.15, -37.67), ("Rangiriri", 175.13, -37.43)]),
    "ngati_porou": ("Ngati Porou", "maori", "#8A6A2A", [("Waiapu", 178.3, -37.8)]),
    "ngai_tahu": ("Ngai Tahu", "maori", "#2A5A5A", [("Kaiapoi", 172.65, -43.38), ("Otakou", 170.7, -45.8)]),
    "tukano": ("Tukano", "amazon", "#3A6A2A", [("Vaupes", -69.6, 0.6)]),
    "yanomami": ("Yanomami", "amazon", "#5A8A2A", [("Parima", -63.8, 2.8)]),
    "munduruku": ("Munduruku", "amazon", "#7A6A2A", [("Tapajos", -57.0, -6.3)]),
    "kayapo": ("Kayapo", "amazon", "#9A4A2A", [("Xingu", -52.0, -8.0)]),
    "mapuche": ("Mapuche", "mapuche", "#2A4A8A", [("Araucania", -72.6, -38.7), ("Toltén", -73.2, -39.2), ("Pitrufquén", -72.65, -38.98)]),
    "samoa": ("Samoa", "polynesian", "#2A7A8A", [("Apia", -171.76, -13.83), ("Savai'i", -172.5, -13.6)]),
    "tonga": ("Tonga", "polynesian", "#8A2A4A", [("Nuku'alofa", -175.2, -21.13)]),
    "tahiti": ("Tahiti", "polynesian", "#6A8A2A", [("Papeete", -149.57, -17.54)]),
    "fiji": ("Fiji", "polynesian", "#4A4A8A", [("Bau", 178.6, -18.0), ("Levuka", 178.83, -17.68)]),
    "sami": ("Sami", "sami", "#2A5AA8", [("Guovdageaidnu", 23.04, 69.0), ("Karesuando", 22.5, 68.44), ("Jokkmokk", 19.83, 66.6)]),
    "khalkha": ("Khalkha Mongols", "mongol", "#2A6AA8", [("Urga", 106.9, 47.9), ("Uliastai", 96.85, 47.75), ("Kherlen", 113.5, 47.3)]),
    "kazakh": ("Kazakhs", "mongol", "#4AA8C8", [("Sary-Arka", 71.0, 48.0), ("Semirechye", 78.0, 44.5)]),
    "kyrgyz": ("Kyrgyz", "mongol", "#C82A2A", [("Issyk-Kul", 77.0, 42.4)]),
    "anizzah": ("Anizzah Bedouin", "desert", "#1A1A1A", [("Nafud", 40.0, 28.6), ("Syrian Desert", 39.5, 33.5)]),
    "shammar": ("Shammar", "desert", "#5A3A1A", [("Ha'il", 41.7, 27.5), ("Jazira", 41.5, 35.8)]),
    "tuareg": ("Tuareg", "desert", "#2A3A6A", [("Ahaggar", 5.5, 23.0), ("Air", 8.5, 18.2), ("Tadmekka", 1.4, 18.6)]),
    "ainu": ("Ainu", "ainu", "#3A4A5A", [("Saru", 142.2, 42.6), ("Ishikari", 141.6, 43.4), ("Sakhalin", 142.7, 47.0)]),
    "iban": ("Iban", "dayak", "#8A2A1A", [("Batang Lupar", 111.6, 1.3), ("Rejang", 112.5, 2.0)]),
    "kayan": ("Kayan", "dayak", "#4A2A1A", [("Baram", 114.6, 3.2)]),
    "ngaju": ("Ngaju", "dayak", "#3A5A2A", [("Kahayan", 113.9, -2.1)]),
}


def main():
    pdir = os.path.join(DATA, "native_people")
    if os.path.isdir(pdir):
        shutil.rmtree(pdir)
    os.makedirs(pdir)
    for k, (name, style, col, vs) in PEOPLES.items():
        assert style in STYLES, style
        json.dump({"name": name, "style": style, "color": col,
                   "villages": [{"name": n, "lon": lon, "lat": lat} for n, lon, lat in vs]},
                  open(os.path.join(pdir, k + ".json"), "w", encoding="utf-8"), indent=2, ensure_ascii=False)
    for i, (s, (name, desc)) in enumerate(STYLES.items()):
        json.dump({"name": name, "order": 100 + i, "citizen_skins": 3, "native": True, "description": desc},
                  open(os.path.join(DATA, "town_style", "native_" + s + ".json"), "w", encoding="utf-8"), indent=2, ensure_ascii=False)
    for bld, path in (("town_hall", "town_hall"), ("workers_housing", None)):
        p = os.path.join(DATA, "town_building", bld + ".json")
        d = json.load(open(p, encoding="utf-8"), object_pairs_hook=OrderedDict)
        for s in STYLES:
            st = "native_" + s
            d["structures"][st] = [f"octocraft:{st}/town_hall"] if path else [f"octocraft:{st}/housing_{k}" for k in range(3)]
        json.dump(d, open(p, "w", encoding="utf-8"), indent=2, ensure_ascii=False)
    cit = os.path.join(ASSETS, "textures", "entity", "citizen")
    sol = os.path.join(ASSETS, "textures", "entity", "soldier")
    for s in STYLES:
        for k in range(3):
            shutil.copy(os.path.join(cit, f"native_{s}_{k}.png"), os.path.join(sol, f"native_{s}_{k}.png"))
    lp = os.path.join(ASSETS, "lang", "en_us.json")
    lang = json.load(open(lp, encoding="utf-8"), object_pairs_hook=OrderedDict)
    for s, (name, _) in STYLES.items():
        lang["culture.octocraft.native_" + s] = name
    json.dump(lang, open(lp, "w", encoding="utf-8"), indent=2, ensure_ascii=False)
    print(len(PEOPLES), "peoples,", sum(len(v[3]) for v in PEOPLES.values()), "villages,", len(STYLES), "styles")


if __name__ == "__main__":
    main()
