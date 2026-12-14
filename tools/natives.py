"""The native peoples (AI tribes, world/Tribes.java): their villages at real 1850-1880 places, their homelands, their
town styles, the structure lists of the council house and dwellings, warrior skins, names and the warriors' spear.

    python tools/natives.py

Writes data/octocraft/native_people/<id>.json and town_style/native_<style>.json, adds the native styles to
town_building/town_hall.json and workers_housing.json, copies the citizen skins as warrior skins
(textures/entity/soldier/native_<style>_<n>.png), writes the spear's icon and model, and adds the culture names to the
lang file. Run after tools/gen_skins.py (the skins) and tools/gen_structures.py (the buildings, tools/bld_native.py).

Homelands (decided 2026-12-13): every village holds the land round it, a circle of radius_km (the people's, or the
style's default below). Tribes turns km into chunks through world/MapScale, so the land keeps its real size whatever
the map's scale. The natives are the game's "barbarians": spears and bows only, and easily conquered.

Native states (2026-12-13): a style may name a civilised town style it builds in (STYLES' fourth item: the Indian
princely states build "indian"); the people's JSON then carries "town_style". A village may have a size (hamlet, town,
city: SIZES) and buildings (town_building ids, built round the council house: the Taj Mahal at Agra, bazaars). The
states and the peoples added for the world outside Europe live in tools/natives_data/<region>.py (see its __init__).
Check the places with tools/map/check_villages.py; docs/NATIVES.md has the counts.
"""
import json, os, shutil, colorsys, zlib
from collections import OrderedDict

ROOT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "src", "main", "resources")
DATA = os.path.join(ROOT, "data", "octocraft")
ASSETS = os.path.join(ROOT, "assets", "octocraft")

# style: (name, description, default homeland radius per village in km[, civilised town style it builds in])
STYLES = OrderedDict([
    ("plains", ("Plains peoples", "Painted hide tipis round a great council tipi; drying racks for meat and hides.", 150)),
    ("woodland", ("Woodland and forest peoples", "Birch-bark wigwams and brush shelters; the Haudenosaunee longhouse as the council house.", 110)),
    ("northwest", ("Northwest Coast", "Cedar plank houses with painted fronts and carved house posts.", 80)),
    ("pueblo", ("Pueblo and highland peoples", "Terraced adobe with ladders and vigas round a sunken kiva.", 70)),
    ("southeast", ("Southeastern peoples", "Chickees: thatched platforms on cypress posts, open to the breeze.", 90)),
    ("arctic", ("Arctic peoples", "Snow houses with entrance tunnels, skin tents for the summer.", 150)),
    ("zulu", ("African peoples", "Beehive huts in a ring round the cattle kraal.", 90)),
    ("maasai", ("East African herders", "Loaf-shaped houses of mud and dung inside a thorn boma.", 120)),
    ("maori", ("Maori", "Whare with red-carved bargeboards, the wharenui, a palisaded pa.", 70)),
    ("amazon", ("Forest peoples of the tropics", "The maloca, the great communal house thatched to the ground, and palm huts.", 120)),
    ("mapuche", ("Mapuche and Maya", "The ruka: an oval thatched house, its door to the rising sun.", 90)),
    ("polynesian", ("Pacific islanders", "Fale: domed thatch on posts over a stone platform, open-sided.", 40)),
    ("sami", ("Reindeer peoples", "Turf goahti and lavvu tents, a storehouse on a post.", 130)),
    ("mongol", ("Steppe nomads", "Felt gers with painted doors, struck and carried with the herds.", 150)),
    ("desert", ("Desert nomads", "Black goat-hair tents of the Bedouin, the leather tents of the Tuareg.", 150)),
    ("ainu", ("Ainu and Amur peoples", "Chise of reed thatch with the god window to the east.", 70)),
    ("dayak", ("Hill and longhouse peoples", "Longhouses on stilts with a long gallery and a notched-log ladder.", 80)),
    ("indian", ("Tribal peoples of India", "Mud-walled huts under curved thatch, a headman's house, a granary of sheaves.", 60)),
    # native states (2026-12-13): settled kingdoms; a fourth item names the civilised town style they build in
    ("princely", ("Princely states of India", "Palaces, havelis, temples and bazaars: the princely states, the Mughal, Maratha and Sikh cities.", 45, "indian")),
    ("islamic", ("Islamic states", "Mosques, courtyard houses and souks: the Maghreb, Egypt, Arabia and the Swahili coast.", 70, "ottoman")),
    ("sinic", ("Qing China, Korea and Vietnam", "Walled cities of tiled halls and courtyard houses round the yamen.", 50, "chinese")),
    ("daimyo", ("Japanese domains", "Castle towns of the han: tiled roofs, machiya and temples.", 40, "japanese")),
    ("latin", ("Indigenous pueblos of Latin America", "Plaza towns of adobe and tile round a church.", 60, "south_american")),
    # new native architecture (2026-12-13), procedural like the rest (tools/bld_native.py)
    ("sahel", ("Sahel and Sudan", "Flat-roofed mud-brick towns, conical granaries, the spiked mud mosque.", 80)),
    ("ethiopian", ("Ethiopian highlands", "Round thatched tukuls in walled compounds, the round church.", 60)),
    ("persian", ("Persia and Central Asia", "Domed mud-brick houses round courtyards, wind towers, the blue-tiled mosque.", 70)),
    ("seasian", ("South-East Asian kingdoms", "Teak houses on stilts under steep roofs, the wat with its stupa.", 50)),
    ("westafrican", ("Forest kingdoms of West Africa", "Courtyard compounds of red earth under steep thatch, the shrine house.", 50)),
])

# a village's size: dwellings round the council house, and the buildings every village of that size gets on top of its
# own "buildings" list (civilised-style states a market and a temple; the new native styles their mosque or church)
SIZES = OrderedDict([("hamlet", 5), ("town", 8), ("city", 12)])
CIVIL_BUILDINGS = {"hamlet": [], "town": ["market"], "city": ["market", "church"]}
NATIVE_BUILDINGS = {"hamlet": [], "town": ["church"], "city": ["church"]}
# the new native styles that have a church of their own (bld_native.py, kind "church")
CHURCH_STYLES = ["sahel", "ethiopian", "persian", "seasian", "westafrican"]


def native_skin_count(style):
    """the people drawn for a native style in tools/skins_native.py (gen_skins writes them; the first three are the
    warriors' skins)"""
    try:
        from skins_native import NATIVE
        return len(NATIVE.get(style, [None] * 3))
    except ImportError:
        return 3


def builds_as(style):
    """the civilised town style a native style builds in, or None (its own native_<style> buildings)"""
    v = STYLES[style]
    return v[3] if len(v) > 3 else None

# id: (name, style, colour, [(village, lon, lat)])   -- the first 48 (2026-12-10)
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
    "zulu": ("Zulu Kingdom", "zulu", "#2A2A2A", [("Ulundi", 31.43, -28.3, "town"), ("Nodwengu", 31.4, -28.35), ("Eshowe", 31.46, -28.9)]),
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
    "khalkha": ("Khalkha Mongols", "mongol", "#2A6AA8", [("Urga", 106.9, 47.9, "town"), ("Uliastai", 96.85, 47.75), ("Kherlen", 113.5, 47.3)]),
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

# the peoples added 2026-12-13 (PLAYTEST_REVIEW C33, decision 20): region -> id: (name, style, [(village, lon, lat)][, km])
# colours are made from the id. A fourth item overrides the style's homeland radius (km).
MORE = OrderedDict([
    ("Plains and Plateau", {
        "arapaho": ("Arapaho", "plains", [("Cache la Poudre", -105.0, 40.6), ("Smoky Hill", -101.0, 38.9)]),
        "kiowa": ("Kiowa", "plains", [("Wichita Mountains", -98.7, 34.8), ("Washita", -99.3, 35.6)]),
        "pawnee": ("Pawnee", "plains", [("Loup Fork", -98.0, 41.4), ("Platte", -96.9, 41.1)]),
        "osage": ("Osage", "plains", [("Neosho", -95.4, 37.6), ("Verdigris", -95.7, 36.7)]),
        "dakota": ("Dakota", "plains", [("Minnesota River", -95.2, 44.6), ("James River", -98.3, 44.4)]),
        "assiniboine": ("Assiniboine", "plains", [("Milk River", -107.5, 48.5), ("Qu'Appelle", -103.8, 50.7)]),
        "shoshone": ("Shoshone", "plains", [("Wind River", -108.8, 43.0), ("Green River", -110.0, 41.8)]),
        "mandan": ("Mandan and Hidatsa", "plains", [("Like-a-Fishhook", -101.6, 47.6)]),
        "ute": ("Ute", "plains", [("Uncompahgre", -107.9, 38.4), ("White River", -108.0, 40.0), ("Uintah", -109.9, 40.4)]),
        "wichita": ("Wichita", "plains", [("Rush Springs", -97.95, 34.8)], 80),
        "gros_ventre": ("Gros Ventre", "plains", [("Fort Belknap", -108.8, 48.3)]),
        "ponca": ("Ponca and Omaha", "plains", [("Niobrara", -98.0, 42.75), ("Blackbird Hills", -96.3, 42.1)], 90),
        "nez_perce": ("Nez Perce", "plains", [("Lapwai", -116.8, 46.4), ("Wallowa", -117.2, 45.4)], 110),
        "yakama": ("Yakama", "plains", [("Yakima Valley", -120.5, 46.4)], 110),
        "salish": ("Salish (Flathead)", "plains", [("Bitterroot", -114.1, 46.4), ("Jocko", -114.1, 47.3)], 100),
        "umatilla": ("Cayuse and Umatilla", "plains", [("Umatilla", -118.7, 45.7)], 90),
        "spokane": ("Spokane", "plains", [("Spokane Falls", -117.4, 47.7)], 80),
        "kutenai": ("Kutenai", "woodland", [("Kootenay", -116.0, 49.0)], 90),
        "okanagan": ("Okanagan and Colville", "plains", [("Kettle Falls", -118.1, 48.6)], 90),
        "bannock": ("Bannock", "plains", [("Fort Hall", -112.4, 43.1)], 110),
    }),
    ("Great Basin and California", {
        "paiute": ("Northern Paiute", "woodland", [("Pyramid Lake", -119.6, 40.0), ("Walker River", -118.8, 38.9)], 130),
        "southern_paiute": ("Southern Paiute", "woodland", [("Moapa", -114.6, 36.7)], 130),
        "western_shoshone": ("Western Shoshone", "woodland", [("Ruby Valley", -115.3, 40.4)], 140),
        "washoe": ("Washoe", "woodland", [("Lake Tahoe", -120.0, 39.0)], 60),
        "goshute": ("Goshute", "woodland", [("Deep Creek", -113.9, 40.0)], 90),
        "pomo": ("Pomo", "woodland", [("Clear Lake", -122.8, 39.1)], 50),
        "miwok": ("Miwok", "woodland", [("Yosemite", -119.8, 37.8), ("Tuolumne", -120.4, 37.95)], 50),
        "yokuts": ("Yokuts", "woodland", [("Tulare Lake", -119.8, 36.0)], 70),
        "maidu": ("Maidu", "woodland", [("Feather River", -121.5, 39.7)], 60),
        "yurok": ("Yurok and Hupa", "northwest", [("Klamath", -123.9, 41.4), ("Hoopa Valley", -123.7, 41.05)], 50),
        "chumash": ("Chumash", "woodland", [("Santa Ynez", -120.1, 34.6)], 50),
        "cahuilla": ("Cahuilla", "woodland", [("Coachella", -116.3, 33.7)], 60),
        "mohave": ("Mohave", "woodland", [("Needles", -114.6, 34.9)], 70),
        "modoc": ("Modoc and Klamath", "woodland", [("Lost River", -121.5, 42.0)], 70),
    }),
    ("Northwest Coast and Subarctic", {
        "nuu_chah_nulth": ("Nuu-chah-nulth", "northwest", [("Yuquot", -126.6, 49.6), ("Clayoquot", -125.9, 49.2)]),
        "coast_salish": ("Coast Salish", "northwest", [("Musqueam", -123.2, 49.2), ("Puget Sound", -122.4, 47.6)]),
        "tsimshian": ("Tsimshian", "northwest", [("Metlakatla", -130.4, 54.3)]),
        "nuxalk": ("Nuxalk", "northwest", [("Bella Coola", -126.75, 52.4)]),
        "heiltsuk": ("Heiltsuk", "northwest", [("Bella Bella", -128.1, 52.15)]),
        "chinook": ("Chinook", "northwest", [("Columbia Mouth", -123.9, 46.25)]),
        "makah": ("Makah", "northwest", [("Neah Bay", -124.6, 48.4)], 50),
        "chipewyan": ("Chipewyan (Dene)", "woodland", [("Lake Athabasca", -110.0, 58.7), ("Great Slave Lake", -114.0, 61.5)], 160),
        "tlicho": ("Tlicho", "woodland", [("Rae Lakes", -117.0, 62.8)], 150),
        "dane_zaa": ("Dane-zaa", "woodland", [("Peace River", -118.0, 56.2)], 140),
        "gwichin": ("Gwich'in", "woodland", [("Fort Yukon", -145.3, 66.6)], 160),
        "koyukon": ("Koyukon", "woodland", [("Nulato", -158.1, 64.7)], 150),
        "denaina": ("Dena'ina", "woodland", [("Cook Inlet", -151.5, 61.0)], 120),
        "innu": ("Innu", "woodland", [("Lac Saint-Jean", -72.0, 48.6), ("Labrador", -61.0, 53.5)], 160),
        "inupiat": ("Inupiat", "arctic", [("Point Barrow", -156.8, 71.3), ("Kotzebue", -162.6, 66.9)]),
        "unangan": ("Unangan (Aleut)", "arctic", [("Unalaska", -166.5, 53.9), ("Atka", -174.2, 52.2)], 60),
    }),
    ("Woodlands and Southeast", {
        "menominee": ("Menominee", "woodland", [("Wolf River", -88.7, 44.9)], 80),
        "ho_chunk": ("Ho-Chunk", "woodland", [("Wisconsin River", -89.8, 43.6)], 70),
        "potawatomi": ("Potawatomi", "woodland", [("Kansas River", -95.8, 39.1)], 70),
        "meskwaki": ("Sauk and Meskwaki", "woodland", [("Iowa River", -92.6, 41.95)], 70),
        "odawa": ("Odawa", "woodland", [("L'Arbre Croche", -84.95, 45.5), ("Manitoulin", -82.0, 45.8)], 80),
        "wabanaki": ("Wabanaki", "woodland", [("Penobscot", -68.7, 45.2), ("Passamaquoddy", -67.1, 44.95)], 70),
        "cherokee": ("Cherokee", "southeast", [("Qualla", -83.3, 35.5), ("Tahlequah", -94.97, 35.9)]),
        "muscogee": ("Muscogee (Creek)", "southeast", [("Creek Nation", -95.9, 35.5)]),
        "choctaw": ("Choctaw", "southeast", [("Choctaw Nation", -95.5, 34.3), ("Pearl River", -89.1, 32.8)]),
        "chickasaw": ("Chickasaw", "southeast", [("Chickasaw Nation", -96.9, 34.6)], 70),
        "catawba": ("Catawba", "southeast", [("Catawba", -80.9, 34.9)], 40),
    }),
    ("Southwest, Mexico and Central America", {
        "navajo": ("Navajo", "pueblo", [("Canyon de Chelly", -109.5, 36.1), ("Chinle Wash", -109.6, 36.8), ("Fort Defiance", -109.05, 35.6)], 120),
        "apache": ("Apache", "woodland", [("Chiricahua", -109.3, 32.0), ("White Mountain", -110.0, 33.8), ("Mescalero", -105.7, 33.2), ("Jicarilla", -106.9, 36.6)], 120),
        "tohono_oodham": ("Tohono O'odham", "pueblo", [("Papagueria", -112.0, 31.9)], 90),
        "akimel_oodham": ("Akimel O'odham (Pima)", "pueblo", [("Gila River", -111.9, 33.1)]),
        "yavapai": ("Yavapai", "woodland", [("Verde Valley", -111.9, 34.6)], 80),
        "havasupai": ("Havasupai and Hualapai", "woodland", [("Havasu Canyon", -112.7, 36.25)], 70),
        "yaqui": ("Yaqui", "pueblo", [("Rio Yaqui", -110.2, 27.6)]),
        "mayo": ("Mayo", "pueblo", [("Rio Mayo", -109.4, 26.9)]),
        "seri": ("Seri", "desert", [("Tiburon", -112.3, 29.0)], 60),
        "raramuri": ("Raramuri (Tarahumara)", "pueblo", [("Sierra Tarahumara", -107.6, 27.7)], 100),
        "wixarika": ("Wixarika (Huichol)", "mapuche", [("Sierra Huichola", -104.3, 22.0)], 60),
        "cruzob": ("Maya of Chan Santa Cruz", "mapuche", [("Chan Santa Cruz", -88.05, 19.58), ("Tihosuco", -88.4, 20.2), ("Bacalar", -88.4, 18.68)]),
        "lacandon": ("Lacandon Maya", "amazon", [("Lacandon Forest", -91.3, 16.8)], 70),
        "tzotzil": ("Tzotzil and Tzeltal Maya", "mapuche", [("Chamula", -92.7, 16.8)], 50),
        "kiche": ("K'iche' Maya", "mapuche", [("Momostenango", -91.4, 15.04)], 50),
        "miskito": ("Miskito", "southeast", [("Mosquito Coast", -83.4, 14.9), ("Bluefields", -83.8, 12.0)], 110),
        "guna": ("Guna", "amazon", [("San Blas", -78.8, 9.4)], 50),
        "wayuu": ("Wayuu", "desert", [("La Guajira", -72.0, 11.7)], 80),
    }),
    ("South America", {
        "aymara": ("Aymara", "pueblo", [("Lake Titicaca", -69.3, -16.0), ("Carangas", -68.5, -18.5)], 90),
        "quechua": ("Quechua highland ayllus", "pueblo", [("Cuzco Ayllus", -71.6, -13.9), ("Huancavelica", -75.0, -12.8), ("Potosi Ayllus", -65.8, -19.7)], 80),
        "ashaninka": ("Ashaninka", "amazon", [("Gran Pajonal", -74.5, -10.6)]),
        "shuar": ("Shuar", "amazon", [("Upano", -78.1, -2.3), ("Cutucu", -77.9, -3.0)], 90),
        "waorani": ("Waorani", "amazon", [("Curaray", -76.6, -1.2)], 90),
        "shipibo": ("Shipibo-Conibo", "amazon", [("Ucayali", -74.5, -8.4)]),
        "tikuna": ("Tikuna", "amazon", [("Solimoes", -69.9, -3.8)]),
        "xavante": ("Xavante", "amazon", [("Rio das Mortes", -52.2, -13.4)]),
        "bororo": ("Bororo", "amazon", [("Sao Lourenco", -55.0, -16.2)]),
        "guarani": ("Guarani (Kaiowa and Mbya)", "amazon", [("Amambay", -55.7, -22.7), ("Mbaracayu", -55.5, -24.2)], 90),
        "botocudo": ("Botocudo (Krenak)", "amazon", [("Rio Doce", -41.5, -19.3)], 90),
        "kalina": ("Kali'na and Lokono", "amazon", [("Essequibo", -58.6, 6.3), ("Maroni", -54.0, 5.0)]),
        "tehuelche": ("Tehuelche", "desert", [("Chubut", -69.5, -43.5), ("Santa Cruz", -70.0, -49.0)], 180),
        "ranquel": ("Ranquel", "desert", [("Leuvuco", -65.3, -35.6)], 160),
        "salinas_mapuche": ("Mapuche of the Pampas", "mapuche", [("Salinas Grandes", -63.0, -37.3)], 160),
        "huilliche": ("Huilliche", "mapuche", [("Osorno", -73.2, -40.6), ("Chiloe", -73.8, -42.6)]),
        "selknam": ("Selk'nam", "sami", [("Isla Grande", -68.3, -54.0)], 90),
        "yaghan": ("Yaghan", "sami", [("Beagle Channel", -68.7, -54.95)], 50),
        "qom": ("Qom (Toba)", "amazon", [("Pilcomayo", -60.5, -24.0), ("Bermejo", -60.0, -25.8)]),
        "wichi": ("Wichi", "amazon", [("Chaco Salteno", -62.6, -23.0)]),
        "mocovi": ("Mocovi", "amazon", [("Santa Fe Chaco", -60.5, -28.5)]),
        "ayoreo": ("Ayoreo", "amazon", [("Chaco Boreal", -60.5, -20.5)]),
        "chiriguano": ("Chiriguano (Ava Guarani)", "amazon", [("Cordillera Chiriguana", -63.3, -20.0)], 90),
        "kadiweu": ("Kadiweu (Guaicuru)", "amazon", [("Nabileque", -57.5, -20.6)]),
    }),
    ("Indian subcontinent", {
        "bhil": ("Bhil", "indian", [("Jhabua", 74.6, 22.8), ("Khandesh", 74.6, 21.4), ("Banswara", 74.45, 23.55), ("Dungarpur", 73.7, 23.85)]),
        "gond": ("Gond", "indian", [("Gondwana", 80.0, 22.0), ("Bastar", 81.9, 19.1), ("Chanda", 79.3, 19.95), ("Mandla", 80.4, 22.65)]),
        "santal": ("Santal", "indian", [("Santal Parganas", 87.3, 24.5), ("Mayurbhanj", 86.4, 22.0)]),
        "munda": ("Munda", "indian", [("Chota Nagpur", 85.3, 23.3), ("Singhbhum", 85.8, 22.5)]),
        "oraon": ("Oraon", "indian", [("Palamau", 84.1, 23.9)]),
        "khond": ("Khond", "indian", [("Kandhamal", 84.2, 20.3), ("Ganjam Hills", 84.3, 19.5)]),
        "saora": ("Saora", "indian", [("Gunupur", 83.8, 19.1)], 40),
        "mal_paharia": ("Mal Paharia", "indian", [("Rajmahal Hills", 87.6, 25.0)], 40),
        "baiga": ("Baiga", "indian", [("Maikal Hills", 81.0, 22.3)], 40),
        "korku": ("Korku", "indian", [("Melghat", 77.2, 21.4)], 50),
        "warli": ("Warli", "indian", [("Thana Forests", 73.0, 19.9)], 40),
        "koya": ("Koya", "indian", [("Godavari Hills", 81.3, 17.6)]),
        "chenchu": ("Chenchu", "indian", [("Nallamala", 78.8, 16.1)], 50),
        "toda": ("Toda", "indian", [("Nilgiri Hills", 76.7, 11.4)], 35),
        "paniya": ("Paniya and Kurichiya", "indian", [("Wayanad", 76.1, 11.7)], 35),
        "naga": ("Naga", "indian", [("Kohima", 94.1, 25.67), ("Mokokchung", 94.5, 26.3), ("Ukhrul", 94.35, 25.1)]),
        "khasi": ("Khasi and Jaintia", "indian", [("Cherrapunji", 91.7, 25.3), ("Jowai", 92.2, 25.45)], 45),
        "garo": ("Garo", "indian", [("Garo Hills", 90.3, 25.5)]),
        "mizo": ("Mizo (Lushai)", "indian", [("Aizawl", 92.7, 23.7), ("Lunglei", 92.75, 22.9)]),
        "kuki": ("Kuki", "indian", [("Manipur Hills", 93.5, 24.3)]),
        "adi": ("Adi (Abor)", "indian", [("Siang", 95.0, 28.1)]),
        "mishmi": ("Mishmi", "indian", [("Mishmi Hills", 96.2, 28.2)]),
        "bodo": ("Bodo-Kachari", "indian", [("Kachari Duars", 91.5, 26.7)], 50),
        "chakma": ("Chakma", "indian", [("Rangamati", 92.2, 22.65)], 50),
        "lepcha": ("Lepcha", "indian", [("Dzongu", 88.55, 27.6)], 40),
        "gaddi": ("Gaddi", "indian", [("Bharmour", 76.5, 32.4)], 50),
        "changpa": ("Changpa", "mongol", [("Changthang", 78.5, 33.2)], 120),
        "kafir": ("Kafirs of Kafiristan", "indian", [("Kafiristan", 70.9, 35.3)], 60),
        "afridi": ("Afridi", "indian", [("Tirah", 70.9, 33.85), ("Khyber", 71.25, 34.15)], 40),
        "yusufzai": ("Yusufzai", "indian", [("Swat", 72.4, 34.8), ("Buner", 72.5, 34.4)], 45),
        "mohmand": ("Mohmand", "indian", [("Mohmand Hills", 71.3, 34.5)], 40),
        "waziri": ("Waziri", "indian", [("Datta Khel", 69.9, 33.0), ("Wana", 69.6, 32.3)], 50),
        "mahsud": ("Mahsud", "indian", [("Kaniguram", 69.8, 32.55)], 35),
        "ghilzai": ("Ghilzai", "desert", [("Ghazni Hills", 68.4, 33.5)], 90),
        "baloch": ("Baloch", "desert", [("Kalat", 66.6, 29.0), ("Makran", 63.0, 26.0), ("Kharan", 65.4, 28.6)], 110),
        "marri": ("Marri", "desert", [("Kohlu", 69.25, 29.9)], 50),
        "bugti": ("Bugti", "desert", [("Dera Bugti", 69.15, 29.03)], 50),
        "vedda": ("Vedda", "indian", [("Bintenne", 81.2, 7.4)], 40),
        "andamanese": ("Andamanese", "amazon", [("Great Andaman", 92.75, 12.5), ("Little Andaman", 92.5, 10.6)], 40),
        "nicobarese": ("Nicobarese", "polynesian", [("Car Nicobar", 92.8, 9.17)], 30),
    }),
    ("Africa", {
        "asante": ("Asante", "zulu", [("Kumasi", -1.62, 6.69, "city"), ("Mampong", -1.4, 7.06)]),
        "fon": ("Fon (Dahomey)", "zulu", [("Abomey", 1.99, 7.18, "city")]),
        "yoruba": ("Yoruba", "zulu", [("Abeokuta", 3.35, 7.15, "town"), ("Ibadan", 3.9, 7.4, "city"), ("Oyo", 3.93, 7.85, "town")], 60),
        "igbo": ("Igbo", "zulu", [("Onitsha Hinterland", 7.0, 6.0), ("Arochukwu", 7.9, 5.4)], 70),
        "mende": ("Mende", "zulu", [("Mendeland", -11.5, 7.9)]),
        "kru": ("Kru", "zulu", [("Kru Coast", -8.5, 4.9)], 60),
        "mossi": ("Mossi", "zulu", [("Ouagadougou", -1.52, 12.37, "town"), ("Yatenga", -2.4, 13.6)]),
        "bambara": ("Bambara", "zulu", [("Segou", -6.27, 13.44, "town")]),
        "wolof": ("Wolof", "zulu", [("Cayor", -16.5, 15.2)], 70),
        "tiv": ("Tiv", "zulu", [("Benue", 9.0, 7.4)]),
        "fulani": ("Fulani", "desert", [("Fouta Djallon", -12.0, 11.3), ("Macina", -4.2, 14.5), ("Zamfara Plains", 6.6, 12.1)], 110),
        "kongo": ("Kongo", "zulu", [("Sao Salvador", 14.24, -6.27)]),
        "ovimbundu": ("Ovimbundu", "zulu", [("Bailundo", 15.87, -12.2), ("Bie", 16.9, -12.4)]),
        "lunda": ("Lunda", "zulu", [("Musumba", 22.5, -8.5)], 130),
        "luba": ("Luba", "zulu", [("Kabongo", 25.6, -7.3)], 130),
        "kuba": ("Kuba", "zulu", [("Nsheng", 21.9, -4.9)]),
        "fang": ("Fang", "amazon", [("Woleu-Ntem", 11.5, 1.6), ("Rio Muni", 10.2, 1.5)]),
        "mbuti": ("Mbuti", "amazon", [("Ituri", 28.5, 1.5)]),
        "azande": ("Azande", "zulu", [("Uele", 26.0, 4.0)], 130),
        "kikuyu": ("Kikuyu", "zulu", [("Murang'a", 37.15, -0.72), ("Nyeri", 36.95, -0.3)], 50),
        "kamba": ("Kamba", "zulu", [("Machakos", 37.26, -1.5)], 70),
        "nandi": ("Nandi", "maasai", [("Nandi Hills", 35.1, 0.2)], 60),
        "turkana": ("Turkana", "maasai", [("Lake Turkana", 35.6, 3.5)], 140),
        "oromo": ("Oromo", "zulu", [("Jimma", 36.8, 7.7), ("Arsi", 39.5, 7.5), ("Borana", 38.5, 4.5)], 120),
        "somali": ("Somali", "desert", [("Ogaden", 44.0, 7.0), ("Mudug", 47.5, 6.5), ("Berbera Hinterland", 45.0, 9.8)]),
        "afar": ("Afar", "desert", [("Danakil", 41.0, 12.5)]),
        "nuer": ("Nuer", "zulu", [("Upper Nile", 31.5, 8.5)], 110),
        "dinka": ("Dinka", "zulu", [("Bahr el Ghazal", 28.5, 8.0), ("Bor", 31.56, 6.2)], 120),
        "shilluk": ("Shilluk", "zulu", [("Fashoda", 32.1, 9.9)], 60),
        "acholi": ("Acholi", "zulu", [("Gulu", 32.3, 2.8)]),
        "nyamwezi": ("Nyamwezi", "zulu", [("Unyanyembe", 32.8, -5.0)], 120),
        "hehe": ("Hehe", "zulu", [("Iringa", 35.7, -7.8)]),
        "makonde": ("Makonde", "zulu", [("Makonde Plateau", 39.6, -10.8)], 70),
        "yao": ("Yao", "zulu", [("Mangoche", 35.3, -14.5)]),
        "basotho": ("Basotho", "zulu", [("Thaba Bosiu", 27.67, -29.37)], 80),
        "tswana": ("Tswana", "zulu", [("Shoshong", 26.5, -23.0), ("Molepolole", 25.5, -24.4)], 120),
        "ndebele": ("Ndebele (Matabele)", "zulu", [("Bulawayo", 28.58, -20.15, "town"), ("Inyati", 28.85, -19.5)]),
        "shona": ("Shona", "zulu", [("Mashonaland", 31.0, -17.8), ("Manica", 32.7, -18.95)]),
        "herero": ("Herero", "zulu", [("Okahandja", 16.9, -21.98)], 140),
        "nama": ("Nama", "desert", [("Gibeon", 17.77, -25.12), ("Bethanie", 17.15, -26.5)], 120),
        "san": ("San", "woodland", [("Kalahari", 22.0, -22.5), ("Tsodilo", 21.7, -18.75)], 160),
        "pedi": ("Pedi", "zulu", [("Tsate", 30.0, -24.6)], 70),
        "venda": ("Venda", "zulu", [("Dzata", 30.4, -22.9)], 60),
        "lozi": ("Lozi", "zulu", [("Lealui", 23.1, -15.2)], 120),
        "bemba": ("Bemba", "zulu", [("Chinsali", 31.2, -10.5)], 120),
        "ngoni": ("Ngoni", "zulu", [("Mpezeni", 32.6, -13.6)]),
        "sakalava": ("Sakalava", "zulu", [("Menabe", 44.5, -20.0), ("Boina", 46.3, -15.7)], 120),
        "toubou": ("Toubou", "desert", [("Tibesti", 18.0, 21.0)]),
        "sahrawi": ("Sahrawi (Reguibat)", "desert", [("Saguia el-Hamra", -12.0, 27.0)]),
        "beja": ("Beja", "desert", [("Red Sea Hills", 36.5, 19.0)]),
        "baggara": ("Baggara", "desert", [("Kordofan", 29.5, 12.0)]),
    }),
    ("Arabia, Central Asia and Siberia", {
        "mutayr": ("Mutayr", "desert", [("Najd", 44.5, 26.5)]),
        "bani_khalid": ("Bani Khalid", "desert", [("Al-Hasa", 49.3, 25.4)], 100),
        "kurds": ("Kurdish tribes", "desert", [("Hakkari", 43.7, 37.6), ("Soran", 44.5, 36.6)], 80),
        "turkmen": ("Turkmen", "mongol", [("Merv", 61.8, 37.6), ("Akhal", 58.4, 38.0)]),
        "oirat": ("Oirat", "mongol", [("Khovd", 91.6, 48.0)]),
        "buryat": ("Buryat", "mongol", [("Barguzin", 109.6, 53.6), ("Aga", 114.5, 51.1)]),
        "tuvan": ("Tuvans", "mongol", [("Tannu Uriankhai", 94.5, 51.7)]),
        "golok": ("Golok Tibetans", "mongol", [("Golok", 100.2, 33.9)]),
        "sakha": ("Sakha (Yakuts)", "mongol", [("Vilyuy", 121.0, 63.8), ("Amga", 131.9, 60.9)]),
        "evenki": ("Evenki", "sami", [("Lower Tunguska", 98.0, 63.0), ("Vitim", 113.0, 57.0)], 160),
        "even": ("Even", "sami", [("Okhotsk Coast", 145.0, 60.0)], 150),
        "nenets": ("Nenets", "sami", [("Yamal", 70.0, 68.0), ("Bolshezemelskaya", 57.0, 67.5)], 160),
        "khanty": ("Khanty", "sami", [("Ob", 69.0, 61.0)], 150),
        "yukaghir": ("Yukaghir", "sami", [("Kolyma", 153.0, 66.0)], 150),
        "itelmen": ("Itelmen", "sami", [("Kamchatka", 158.5, 56.0)], 100),
        "chukchi": ("Chukchi", "arctic", [("Anadyr", 175.0, 65.0), ("Uelen", -169.8, 66.15)]),
        "koryak": ("Koryak", "arctic", [("Penzhina", 164.0, 62.5)]),
        "nivkh": ("Nivkh", "ainu", [("Amur Mouth", 140.7, 53.1)]),
        "nanai": ("Nanai", "ainu", [("Lower Amur", 136.5, 49.5)]),
    }),
    ("South-East and East Asia", {
        "kadazan": ("Kadazan-Dusun", "dayak", [("Kinabalu", 116.5, 5.9)]),
        "toraja": ("Toraja", "dayak", [("Tana Toraja", 119.85, -2.97)]),
        "batak": ("Batak", "dayak", [("Lake Toba", 98.9, 2.6), ("Karo Plateau", 98.4, 3.15)], 60),
        "mentawai": ("Mentawai", "dayak", [("Siberut", 98.9, -1.3)], 50),
        "igorot": ("Igorot", "dayak", [("Bontoc", 121.0, 17.1), ("Benguet", 120.6, 16.4)], 60),
        "manobo": ("Manobo", "dayak", [("Bukidnon", 125.0, 8.0)]),
        "mangyan": ("Mangyan", "dayak", [("Mindoro", 121.0, 13.0)], 50),
        "karen": ("Karen", "dayak", [("Karen Hills", 97.3, 18.6), ("Salween", 97.6, 17.4)]),
        "kachin": ("Kachin", "dayak", [("Kachin Hills", 97.5, 25.6), ("Bhamo Hills", 97.6, 24.4)]),
        "chin": ("Chin", "dayak", [("Chin Hills", 93.7, 22.6)]),
        "wa": ("Wa", "dayak", [("Wa Hills", 99.3, 22.6)], 60),
        "hmong": ("Hmong", "dayak", [("Xieng Khouang", 103.2, 19.4)]),
        "akha": ("Akha", "dayak", [("Chiang Rai Hills", 100.0, 20.3)], 50),
        "montagnard": ("Jarai and Rhade", "dayak", [("Central Highlands", 108.0, 13.9), ("Darlac", 108.0, 12.7)]),
        "orang_asli": ("Orang Asli", "dayak", [("Pahang Highlands", 101.9, 4.4)]),
        "atayal": ("Atayal", "dayak", [("Atayal Mountains", 121.3, 24.5)], 50),
        "paiwan": ("Paiwan", "dayak", [("Paiwan Hills", 120.75, 22.4)], 40),
        "li": ("Li of Hainan", "dayak", [("Wuzhi Mountains", 109.5, 18.9)], 60),
        "miao": ("Miao", "dayak", [("Qiandongnan", 108.1, 26.5), ("Sandu", 107.9, 25.98)], 50),
        "nuosu": ("Nuosu Yi", "dayak", [("Liangshan", 102.5, 28.0)]),
    }),
    ("Australia, New Guinea and the Pacific", {
        "wurundjeri": ("Kulin", "woodland", [("Yarra", 145.5, -37.7)], 80),
        "wiradjuri": ("Wiradjuri", "woodland", [("Wagga Wagga", 147.4, -35.1), ("Bathurst Plains", 149.0, -33.2)], 120),
        "kamilaroi": ("Kamilaroi", "woodland", [("Gwydir", 150.0, -29.5)], 130),
        "noongar": ("Noongar", "woodland", [("Swan River", 116.6, -31.9), ("King George Sound", 117.9, -34.9)], 120),
        "arrernte": ("Arrernte", "woodland", [("MacDonnell Ranges", 133.9, -23.7)], 150),
        "pitjantjatjara": ("Pitjantjatjara", "woodland", [("Musgrave Ranges", 131.5, -26.2)], 160),
        "martu": ("Martu", "woodland", [("Western Desert", 122.5, -22.5)], 160),
        "yolngu": ("Yolngu", "woodland", [("Arnhem Land", 136.0, -12.3)], 130),
        "tiwi": ("Tiwi", "woodland", [("Melville Island", 130.9, -11.6)], 50),
        "bardi": ("Kimberley peoples", "woodland", [("Kimberley", 124.0, -17.0)], 140),
        "kalkadoon": ("Kalkadoon", "woodland", [("Selwyn Ranges", 140.3, -20.6)], 120),
        "yidinji": ("Yidinji", "woodland", [("Cairns Rainforest", 145.6, -17.1)], 70),
        "ngarrindjeri": ("Ngarrindjeri", "woodland", [("Coorong", 139.4, -35.7)], 80),
        "palawa": ("Palawa", "woodland", [("Cape Barren", 148.0, -40.4)], 40),
        "torres_strait": ("Torres Strait Islanders", "polynesian", [("Mer", 144.0, -9.9)], 30),
        "asmat": ("Asmat", "dayak", [("Asmat Coast", 138.5, -5.5)], 100),
        "dani": ("Dani", "dayak", [("Baliem Valley", 138.95, -4.05)], 60),
        "motu": ("Motu", "dayak", [("Port Moresby Coast", 147.2, -9.45)], 50),
        "trobriand": ("Trobriand Islanders", "polynesian", [("Kiriwina", 151.05, -8.5)], 30),
        "iatmul": ("Iatmul", "dayak", [("Middle Sepik", 142.9, -4.2)]),
        "huli": ("Huli", "dayak", [("Tari Basin", 142.95, -5.85)], 60),
        "tolai": ("Tolai", "dayak", [("Gazelle Peninsula", 152.2, -4.3)], 50),
        "kanak": ("Kanak", "polynesian", [("Grande Terre North", 164.9, -20.9), ("Houailou", 165.6, -21.3)], 60),
        "ni_vanuatu": ("Ni-Vanuatu", "polynesian", [("Tanna", 169.3, -19.5), ("Malakula", 167.5, -16.2)]),
        "solomon": ("Solomon Islanders", "dayak", [("Malaita", 161.0, -9.0), ("Guadalcanal", 160.0, -9.6)], 50),
        "marquesas": ("Marquesans", "polynesian", [("Nuku Hiva", -140.1, -8.87)]),
        "cook_islands": ("Cook Islanders", "polynesian", [("Rarotonga", -159.78, -21.23)]),
        "rapa_nui": ("Rapa Nui", "polynesian", [("Rapa Nui", -109.35, -27.12)], 25),
        "marshallese": ("Marshallese", "polynesian", [("Majuro", 171.13, 7.14)], 30),
        "i_kiribati": ("I-Kiribati", "polynesian", [("Tarawa", 173.0, 1.45)], 30),
        "te_arawa": ("Te Arawa", "maori", [("Rotorua", 176.25, -38.14)]),
        "maniapoto": ("Ngati Maniapoto", "maori", [("Te Kuiti", 175.17, -38.33)], 50),
        "taranaki": ("Taranaki", "maori", [("Taranaki", 174.1, -39.3)]),
        "tuhoe": ("Tuhoe", "maori", [("Urewera", 176.9, -38.6)], 60),
        "kahungunu": ("Ngati Kahungunu", "maori", [("Hawke's Bay", 176.8, -39.5)]),
    }),
])

# Peoples who sell captives to slaveholding nations (world/BondedTrade; "sells_captives": true in their JSON, decided
# 2026-12-14): the period's slave-trading states of West, West-Central and East Africa and Madagascar. Add a people's
# id here (or the flag to its JSON) to make it a seller; peoples not listed don't sell.
SELLS_CAPTIVES = {"asante", "fon", "yoruba", "igbo", "kongo", "wolof", "bambara", "ovimbundu", "yao", "sakalava"}


def colour_for(key):
    """an earthy colour made from the id"""
    h = zlib.crc32(key.encode()) & 0xFFFFFFFF
    r, g, b = colorsys.hsv_to_rgb((h % 360) / 360.0, 0.45 + (h >> 9) % 30 / 100.0, 0.35 + (h >> 17) % 35 / 100.0)
    return "#%02X%02X%02X" % (int(r * 255), int(g * 255), int(b * 255))


# the native states and the peoples added for the world outside Europe (2026-12-13): tools/natives_data/<region>.py,
# each with REGIONS (region -> {id: (name, style, [village], km)} as MORE), EXTEND (existing id -> more villages) and
# RESTYLE (existing id -> style). A village is (name, lon, lat[, size[, [building id, ...]]]), size one of SIZES.
DATA_MODULES = ["india", "africa", "west_asia", "east_asia", "americas_oceania"]


def data_modules():
    import importlib
    out = []
    only = [m for m in os.environ.get("NATIVES_MODULES", "").split(",") if m]      # a check of some modules alone
    for m in DATA_MODULES:
        if only and m not in only:
            continue
        try:
            out.append(importlib.import_module("natives_data." + m))
        except ModuleNotFoundError as e:
            if e.name != "natives_data." + m:
                raise
    return out


def village(v):
    """(name, lon, lat, size, [buildings]) from a village as written in the data"""
    name, lon, lat = v[:3]
    size = v[3] if len(v) > 3 else "hamlet"
    extra = list(v[4]) if len(v) > 4 else []
    assert size in SIZES, (name, size)
    return name, lon, lat, size, extra


def regions():
    """region -> {id: people tuple}: MORE, then every data module's REGIONS"""
    out = OrderedDict((r, ps) for r, ps in MORE.items())
    for m in data_modules():
        for r, ps in m.REGIONS.items():
            out.setdefault(r, OrderedDict())
            out[r] = OrderedDict(list(out[r].items()) + list(ps.items()))
    return out


def all_peoples():
    """id -> (name, style, colour, villages, radius_km); villages as village() gives them"""
    out = OrderedDict()
    for k, (name, style, col, vs) in PEOPLES.items():
        out[k] = [name, style, col, [village(v) for v in vs], STYLES[style][2]]
    for region, ps in regions().items():
        for k, v in ps.items():
            assert k not in out, k
            name, style, vs = v[:3]
            out[k] = [name, style, colour_for(k), [village(x) for x in vs], v[3] if len(v) > 3 else STYLES[style][2]]
    for m in data_modules():
        for k, vs in getattr(m, "EXTEND", {}).items():
            assert k in out, k
            have = {x[0] for x in out[k][3]}
            for x in vs:
                assert x[0] not in have, (k, x[0])
                out[k][3].append(village(x))
        for k, st in getattr(m, "RESTYLE", {}).items():
            assert k in out and st in STYLES, (k, st)
            out[k][1] = st
    for k, p in out.items():
        names = [x[0] for x in p[3]]
        assert len(names) == len(set(names)), (k, names)
        assert p[1] in STYLES, (k, p[1])
    return OrderedDict((k, tuple(v)) for k, v in out.items())


def buildings_of(style, size, extra):
    """the buildings a village is built with: its size's defaults for the style, then its own list"""
    base = CIVIL_BUILDINGS[size] if builds_as(style) else NATIVE_BUILDINGS[size] if style in CHURCH_STYLES else []
    if {"bazaar", "trading_house"} & set(extra):                # those are the town's market already
        base = [b for b in base if b != "market"]
    out = []
    for b in list(base) + list(extra):
        if b not in out:
            out.append(b)
    return out


def spear():
    """the warriors' spear: a 16x16 item icon (a long ash shaft, a leaf-shaped iron head, a binding) and its model"""
    from gen_textures import png
    clear = (0, 0, 0, 0)
    px = [[clear] * 16 for _ in range(16)]
    shaft, shaft2, iron, iron2, bind, dark = (150, 108, 62, 255), (112, 78, 44, 255), (196, 200, 206, 255), \
        (140, 146, 156, 255), (150, 40, 30, 255), (40, 34, 30, 255)
    for i in range(1, 11):                                       # the shaft, bottom-left to the head
        x, y = i, 15 - i
        px[y][x] = shaft if i % 3 else shaft2
        if y + 1 < 16 and px[y + 1][x] == clear:
            px[y + 1][x] = dark
    for (x, y, c) in ((10, 5, bind), (11, 4, bind), (11, 5, iron2), (12, 4, iron2), (12, 3, iron), (13, 2, iron), (14, 1, iron),
                      (11, 3, iron), (12, 2, iron), (13, 3, iron2), (13, 1, iron), (14, 2, iron2), (15, 0, iron)):
        px[y][x] = c
    png(os.path.join(ASSETS, "textures", "item", "native_spear.png"), px)
    json.dump({"parent": "minecraft:item/handheld", "textures": {"layer0": "octocraft:item/native_spear"}},
              open(os.path.join(ASSETS, "models", "item", "native_spear.json"), "w", encoding="utf-8"), indent=2)


def main():
    peoples = all_peoples()
    pdir = os.path.join(DATA, "native_people")
    if os.path.isdir(pdir):
        shutil.rmtree(pdir)
    os.makedirs(pdir)
    building_ids = {f[:-5] for f in os.listdir(os.path.join(DATA, "town_building"))}
    for k, (name, style, col, vs, km) in peoples.items():
        assert style in STYLES, style
        d = OrderedDict([("name", name), ("style", style)])
        if builds_as(style):
            d["town_style"] = builds_as(style)
        d.update([("color", col), ("radius_km", km)])
        if k in SELLS_CAPTIVES:
            d["sells_captives"] = True
        d["villages"] = []
        for n, lon, lat, size, extra in vs:
            v = OrderedDict([("name", n), ("lon", lon), ("lat", lat)])
            if size != "hamlet":
                v["size"] = size
            bl = buildings_of(style, size, extra)
            for b in bl:
                assert b in building_ids, (k, n, b)
            if bl:
                v["buildings"] = bl
            d["villages"].append(v)
        json.dump(d, open(os.path.join(pdir, k + ".json"), "w", encoding="utf-8"), indent=2, ensure_ascii=False)
    for i, (s, v) in enumerate(STYLES.items()):
        name, desc = v[:2]
        json.dump({"name": name, "order": 100 + i, "citizen_skins": native_skin_count(s), "native": True, "description": desc},
                  open(os.path.join(DATA, "town_style", "native_" + s + ".json"), "w", encoding="utf-8"), indent=2, ensure_ascii=False)
    for bld, path in (("town_hall", "town_hall"), ("workers_housing", None), ("church", "church")):
        p = os.path.join(DATA, "town_building", bld + ".json")
        d = json.load(open(p, encoding="utf-8"), object_pairs_hook=OrderedDict)
        for s in STYLES:
            st = "native_" + s
            civ = builds_as(s)
            if bld == "church" and s not in CHURCH_STYLES:
                continue
            if civ:                                     # a native state: the civilised style's own designs
                d["structures"][st] = d["structures"][civ]
            else:
                d["structures"][st] = [f"octocraft:{st}/{path}"] if path else [f"octocraft:{st}/housing_{k}" for k in range(3)]
        json.dump(d, open(p, "w", encoding="utf-8"), indent=2, ensure_ascii=False)
    cit = os.path.join(ASSETS, "textures", "entity", "citizen")
    sol = os.path.join(ASSETS, "textures", "entity", "soldier")
    for s in STYLES:
        for k in range(3):
            shutil.copy(os.path.join(cit, f"native_{s}_{k}.png"), os.path.join(sol, f"native_{s}_{k}.png"))
    spear()
    lp = os.path.join(ASSETS, "lang", "en_us.json")
    lang = json.load(open(lp, encoding="utf-8"), object_pairs_hook=OrderedDict)
    for s, v in STYLES.items():
        lang["culture.octocraft.native_" + s] = v[0]
    lang["item.octocraft.native_spear"] = "Spear"
    json.dump(lang, open(lp, "w", encoding="utf-8"), indent=2, ensure_ascii=False)
    print(f"  First peoples (2026-12-10): {len(PEOPLES)} peoples, {sum(len(v[3]) for v in PEOPLES.values())} villages")
    for r, ps in regions().items():
        print(f"  {r}: {len(ps)} peoples, {sum(len(v[2]) for v in ps.values())} villages")
    for m in data_modules():
        ext = getattr(m, "EXTEND", {})
        if ext:
            print(f"  {m.__name__}: {sum(len(v) for v in ext.values())} more villages for {len(ext)} peoples")
    sizes = OrderedDict((s, 0) for s in SIZES)
    for p in peoples.values():
        for v in p[3]:
            sizes[v[3]] += 1
    print(len(peoples), "peoples,", sum(len(v[3]) for v in peoples.values()), "villages", dict(sizes), len(STYLES), "styles")


if __name__ == "__main__":
    main()
