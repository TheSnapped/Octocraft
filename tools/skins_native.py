"""The native peoples' dress for tools/gen_skins.py: six people per native style, the three men first (the warriors
wear skins 0-2: gen_skins copies them to textures/entity/soldier/native_<style>_<n>.png).

From 1850-1880 photographs (Gardner, Jackson, Hillers, the Burton brothers, Lindt, Thomson, Beato) and museum dress.
"""
from gen_skins import M, F, BLACK, BROWN, DARK, AFR, SLAV, EAS, ARAB, SAS, TURK, INDIG, MEST

AMER = ["#a86e46", "#9a6440", "#b07a52", "#8e5a38"]
ARCT = ["#c8946a", "#b8845a", "#c08a60"]
POLY = ["#a87048", "#9a6440", "#b07a52"]
SEA = ["#b8845a", "#a8764e", "#c08a60"]
NATIVE_KIT = {
    "plains": dict(skin=AMER, hair=BLACK), "woodland": dict(skin=AMER, hair=BLACK), "northwest": dict(skin=AMER, hair=BLACK),
    "pueblo": dict(skin=AMER, hair=BLACK), "southeast": dict(skin=AMER, hair=BLACK), "arctic": dict(skin=ARCT, hair=BLACK),
    "zulu": dict(skin=AFR, hair=BLACK), "maasai": dict(skin=AFR, hair=BLACK), "maori": dict(skin=POLY, hair=BLACK),
    "amazon": dict(skin=AMER, hair=BLACK), "mapuche": dict(skin=AMER, hair=BLACK), "polynesian": dict(skin=POLY, hair=BLACK),
    "sami": dict(skin=SLAV, hair=BROWN + DARK), "mongol": dict(skin=EAS + ["#c8946a"], hair=BLACK, east=True),
    "desert": dict(skin=ARAB + ["#8a5a3a"], hair=BLACK), "ainu": dict(skin=["#dcb08a", "#d4a47c"], hair=BLACK),
    "dayak": dict(skin=SEA, hair=BLACK), "indian": dict(skin=SAS[1:], hair=BLACK),
    "princely": dict(skin=SAS, hair=BLACK), "islamic": dict(skin=ARAB + TURK[:2], hair=BLACK),
    "sinic": dict(skin=EAS, hair=BLACK, east=True), "daimyo": dict(skin=EAS, hair=BLACK, east=True),
    "latin": dict(skin=INDIG + MEST[:1], hair=BLACK), "sahel": dict(skin=AFR, hair=BLACK),
    "ethiopian": dict(skin=["#8a5a3a", "#7a4e32", "#6e4630"], hair=BLACK), "persian": dict(skin=TURK + ARAB[:1], hair=BLACK),
    "seasian": dict(skin=SEA, hair=BLACK), "westafrican": dict(skin=AFR, hair=BLACK),
}
BUCK, BUCK2 = "#b8925e", "#9a7448"
BAND = ["", "", "", "", "", "", "", "", "", "TTTTTTTT", "TTTTTTTT", "TTTTTTTT"]      # a hide apron over the hips
HEM = ["", "", "", "", "", "", "", "", "", "", "TTTTTTTT"]                          # a parka's trimmed hem

NATIVE = {
    # Lakota, Cheyenne, Crow, Comanche: the beaded war shirt, leggings and breechcloth, the war bonnet; women in
    # buckskin with a beaded yoke, or blue trade-cloth dresses rowed with elk teeth
    "plains": [
        M(lambda p: p.face("braids", None).legs("leggings", BUCK2, "#e8e0c8", feet="moccasins")
          .coat("buckskin", BUCK, "#e8e0c8").arm_trim("#2a5aa8", ys=(1, 2)).hat("feather", "#c8302a", "#f0ece0", "#f4f0e6")),
        M(lambda p: p.face("braids", None).legs("leggings", "#2a3a7a", "#c8302a", feet="moccasins").coat("buckskin", "#c8a878", "#e8e0c8")
          .necklace("#e8e0c8", "#c8302a", kind="long").hat("warbonnet", "#f4f0e6", "#c8302a", "#f4f0e6")),
        M(lambda p: p.face("loose", None).legs("breechcloth", "#a8322c", "#a8322c", feet="moccasins").necklace("#e8e0c8", y=1)
          .drape("#ece6d6", "#2a5a2a", "#c8302a", pattern="stripes", shoulder="left", length=0)
          .hat("roach", "#c8302a", "#a8322c", "#e8e0c8")),
        F(lambda p: p.face("braids").legs("leggings", BUCK2, feet="moccasins").tunic(BUCK, trim="#2a5aa8", length=10, fasten="none", collar="none", sleeves="elbow")
          .tpl_body(["BWBWBWBW", "WBWBWBWB", ".BWBWBW.", "..BBBB.."], {"B": "#2a5aa8", "W": "#e8e0c8"}).belt("#5a3a1e", y=7, buckle="#c8c8c8")),
        F(lambda p: p.face("braids").legs("leggings", "#a8322c", feet="moccasins").tunic("#2a2a6a", length=10, fasten="none", collar="none", sleeves="elbow")
          .dots("#f0ece0", rows=range(1, 6), step=2).belt("#5a3a1e", y=7)),
        F(lambda p: p.face("braids").legs("leggings", BUCK2, feet="moccasins").tunic(BUCK2, length=10, fasten="none", collar="none")
          .drape("#ece6d6", "#2a3a7a", "#c8302a", pattern="stripes", shoulder="both", length=6)),
    ],
    # Ojibwe, Haudenosaunee, Cree, Potawatomi: calico trade shirts, finger-woven sashes, cloth leggings, the gustoweh
    "woodland": [
        M(lambda p: p.face("long", None).legs("leggings", "#2a2a5a", "#c8302a", feet="moccasins").tunic("#c8b89a", trim="#a8322c", length=3, fasten="centre", collar="none")
          .dots("#a8322c", rows=range(0, 12), step=3).belt("#a8322c", y=7, h=2, kind="sash", c2="#2a5a2a").hat("gustoweh", "#5a3a22", "#c8302a", "#f4f0e6")),
        M(lambda p: p.face("braids", None).legs("leggings", "#2a2a5a", "#c8302a", feet="moccasins")
          .tunic("#3a5a8a", trim="#c8302a", length=2, fasten="none", collar="v").drape("#2a2a5a", "#c8302a", shoulder="left", length=0)
          .belt("#c8302a", y=8, kind="sash").hat("headband", "#c8302a", "#e8e0c8")),
        M(lambda p: p.face("short", None).shirt("#5a6a8a").vest("#5a3a22", kind="open").legs("leggings", "#3a2a2a", "#e8c040", feet="moccasins")
          .waist_down("#3a2a2a").belt("#c8302a", y=7, h=2, kind="sash", c2="#e8c040").hat("headscarf", "#c8302a", c3="#e8c040")),
        F(lambda p: p.face("braids").bodice("#2a2a5a", kind="high").skirt("#2a2a5a", "#c8302a", kind="border", feet="moccasins", hem="#c8302a")
          .necklace("#e8e0c8", "#c8302a")),
        F(lambda p: p.face("braids").tunic("#a8322c", length=0, fasten="none", collar="round").skirt("#1e1e2a", "#2a6a3a", kind="border", feet="moccasins")
          .dots("#d8d8d8", rows=range(1, 6), step=3)),
        F(lambda p: p.face("plait").bodice("#5a3a2a", kind="high").skirt("#3a3a5a", feet="moccasins").drape("#2a4a3a", "#c8302a", shoulder="both", length=7)),
    ],
    # Tlingit, Haida, Kwakwaka'wakw: the Chilkat robe, the button blanket, the woven spruce-root hat
    "northwest": [
        M(lambda p: p.face("long", None).shirt("#3a3a3a").legs("leggings", "#1e1e22", "#c8302a", feet="barefoot")
          .drape("#1e1e22", "#e8c040", "#3a8a8a", pattern="chilkat", shoulder="both", length=6).hat("bark_hat", "#a8885a", "#1e1e1e", "#c8302a")),
        M(lambda p: p.face("long", "moustache").shirt("#c8b89a").legs("trousers", "#3a3a3a", feet="barefoot")
          .drape("#1a2040", "#c8302a", "#f0ece0", pattern="buttons", shoulder="both", length=7).hat("bark_hat", "#b8986a", "#3a2a1a", "#3a2a1a")),
        M(lambda p: p.face("long", None).legs("breechcloth", "#8a6a4a", "#8a6a4a", feet="barefoot")
          .drape("#a88a5a", "#7a5a3a", pattern="fur", shoulder="both", length=5).hat("headband", "#a88a5a", "#c8302a")),
        F(lambda p: p.face("long").bodice("#3a2a2a", kind="high").skirt("#3a2a2a", feet="barefoot")
          .drape("#1a2040", "#c8302a", "#f0ece0", pattern="buttons", shoulder="both", length=8)),
        F(lambda p: p.face("loose").legs("bare", "#a88a5a", feet="barefoot").tunic("#a88a5a", length=9, fasten="none", collar="none")
          .drape("#c8a878", "#8a6a4a", pattern="fur", shoulder="cape", length=0).hat("bark_hat", "#a8885a", "#6a4a2a", "#c8302a")),
        F(lambda p: p.face("braids").bodice("#6a2a2a", kind="high").skirt("#2a2a3a", feet="barefoot").shawl("#2a3a5a", kind="shoulders")),
    ],
    # Navajo, Hopi, Zuni, Apache: velveteen shirts and concha belts, the headband, the Hopi manta and the maiden's
    # whorls, the Navajo chief's blanket
    "pueblo": [
        M(lambda p: p.face("bun", None).legs("trousers", "#ece6d6", feet="moccasins", fc="#8a4a2a").tunic("#5a2a6a", trim="#c8c8c8", length=2, fasten="centre", collar="none", buttons="#d8d8d8")
          .belt("#3a2a1a", y=8, buckle="#d8d8d8").necklace("#3aa8a8", "#d8d8d8", y=1, kind="long").hat("headband", "#c8302a", "#c8302a")),
        M(lambda p: p.face("bun", None).legs("trousers", "#ece6d6", feet="moccasins", fc="#8a4a2a").tunic("#ece6d6", length=2, fasten="centre", collar="none")
          .drape("#ece6d6", "#1e1e22", "#c8302a", pattern="stripes", shoulder="both", length=4).hat("headband", "#2a6a8a", "#2a6a8a")),
        M(lambda p: p.face("loose", None).shirt("#c8b89a").legs("breechcloth", "#ece6d6", "#ece6d6", feet="mukluks", fc="#a87a4a")
          .belt("#c8302a", y=8).hat("headband", "#c8302a", "#e8e0c8")),
        F(lambda p: p.face("bun").legs("leggings", "#ece6d6", feet="mukluks", fc="#ece6d6").tunic("#1e1e22", trim="#c8302a", length=6, fasten="none", collar="none", sleeves="short", hem="#2a6a3a")
          .belt("#c8302a", y=7, c2="#2a6a3a", kind="sash").hat("whorls", "#141210")),
        F(lambda p: p.face("bun").tunic("#3a2a6a", trim="#d8d8d8", length=0, fasten="centre", collar="none", buttons="#d8d8d8")
          .skirt("#c8302a", "#e8c040", kind="flounced", feet="moccasins", fc="#8a4a2a").necklace("#3aa8a8", "#d8d8d8", kind="long")),
        F(lambda p: p.face("bun").bodice("#2a6a3a", kind="high").skirt("#a8622a", kind="flounced", feet="moccasins", fc="#8a4a2a")
          .drape("#1e1e22", "#ece6d6", "#c8302a", pattern="stripes", shoulder="both", length=5)),
    ],
    # Seminole, Muscogee, Cherokee: the long calico "big shirt", finger-woven sashes, silver gorgets, the turban
    "southeast": [
        M(lambda p: p.face("short", None).legs("leggings", "#2a2a5a", "#c8302a", feet="moccasins").tunic("#c8a040", trim="#c8302a", length=6, fasten="centre", collar="round", hem="#c8302a")
          .belt("#c8302a", y=7, h=2, kind="sash", c2="#2a2a5a").necklace("#d8d8d8", kind="long").hat("turban", "#c8302a", "#e8c040")),
        M(lambda p: p.face("short", None).legs("leggings", "#a8322c", feet="moccasins").tunic("#5a6a9a", trim="#e8c040", length=6, fasten="centre", collar="round", hem="#e8c040")
          .belt("#a8322c", y=7, h=2, kind="sash").necklace("#d8d8d8", y=1).hat("turban", "#2a6a3a", "#e8c040")),
        M(lambda p: p.face("short", None).shirt("#ece6d6").vest("#5a3a22", kind="open").legs("trousers", "#3a3a5a", feet="moccasins")
          .waist_down("#3a3a5a").belt("#c8302a", y=7, h=2, kind="sash", c2="#e8c040").hat("turban", "#a8322c", "#2a5a8a")),
        F(lambda p: p.face("bun").bodice("#2a6a8a", kind="high").skirt("#c8302a", "#e8c040", kind="banded", feet="moccasins")
          .necklace("#e8e0c8", "#3a6aa8", y=0, kind="collar")),
        F(lambda p: p.face("bun").bodice("#a8322c", kind="high").skirt("#2a3a6a", "#e8c040", kind="border", feet="moccasins", hem="#e8c040")
          .shawl("#e8c040", kind="shoulders").necklace("#c8302a", y=0)),
        F(lambda p: p.face("plait").bodice("#5a7a3a", kind="high").skirt("#5a7a3a", "#3a5a2a", kind="checked", feet="moccasins").apron("#ece6d6")),
    ],
    # Inuit, Yupik, Iñupiat: caribou parkas with the fur ruff, sealskin trousers, kamik boots; the amauti, chin tattoos
    "arctic": [
        M(lambda p: p.face("short", None).legs("trousers", "#7a6a5a", feet="mukluks", fc="#6a5038").shirt("#c8b08a").tpl_body(HEM, {"T": "#5a4030"})
          .coat_skirt("#c8b08a", length=2, open_front=False).hat("hood", "#c8b08a", "#e8e0cc")),
        M(lambda p: p.face("short", "stubble").legs("trousers", "#5a4a3a", feet="mukluks", fc="#5a4030").shirt("#8a6a4a").tpl_body(HEM, {"T": "#e8e0cc"})
          .coat_skirt("#8a6a4a", length=2, open_front=False).hat("hood", "#8a6a4a", "#d8d0c0")),
        M(lambda p: p.face("short", None).legs("trousers", "#4a3a2a", feet="mukluks", fc="#4a3a2a").shirt("#e0d8c4").tpl_body(HEM, {"T": "#7a5a3a"})
          .coat_skirt("#e0d8c4", length=2, open_front=False).hat("hood", "#e0d8c4", "#f4f0e6")),
        F(lambda p: p.face("braids").tattoo("#2a3048", "chin").legs("trousers", "#6a5038", feet="mukluks").shirt("#a88a62")
          .tpl_body(["", "", "", "..TTTT..", "..TTTT..", "..TTTT..", "..TTTT..", "..TTTT..", "..TTTT..", "..TTTT..", "..TTTT..", "..TTTT.."], {"T": "#e8e0cc"})
          .coat_skirt("#a88a62", length=7, open_front=True).hat("hood", "#a88a62", "#f4f0e6")),
        F(lambda p: p.face("braids").tattoo("#2a3048", "chin").legs("trousers", "#6a5038", feet="mukluks").shirt("#d8c8a8")
          .coat_skirt("#d8c8a8", length=6, open_front=True).hat("hood", "#d8c8a8", "#8a6a4a")),
        F(lambda p: p.face("braids").legs("trousers", "#5a4030", feet="mukluks").shirt("#7a5a3a").tpl_body(["", "", "", "", "", "TTTTTTTT"], {"T": "#e8e0cc"})
          .coat_skirt("#7a5a3a", length=6, open_front=True).hat("hood", "#7a5a3a", "#e8e0cc")),
    ],
    # Zulu, Xhosa, Sotho, Shona: the isicoco headring, cowtail regalia and plumes; the married woman's isicholo and
    # leather isidwaba; Sotho blankets
    "zulu": [
        M(lambda p: p.face("cropped", None).legs("breechcloth", "#5a3a22", "#7a5a3a", feet="barefoot").necklace("#e8e0c8", y=1)
          .tpl_body(BAND, {"T": "#5a3a22"}).arm_trim("#e8e0c8", ys=(2, 3), overlay=True).legs_lower("#e8e0c8", 5, 6)
          .hat("feathers", "#3a2a1a", "#c8a040", "#1e1e1e")),
        M(lambda p: p.face("cropped", None).legs("breechcloth", "#7a5a3a", "#5a3a22", feet="barefoot").tpl_body(BAND, {"T": "#7a5a3a"})
          .necklace("#c8302a", "#e8e0c8", y=1).hat("headring", "#1e1a16")),
        M(lambda p: p.face("cropped", None).legs("breechcloth", "#3a2a1a", "#7a5a3a", feet="barefoot")
          .drape("#a8322c", "#2a2a5a", "#e8c040", pattern="stripes", shoulder="both", length=5).hat("headband", "#b89a5a", "#3a2a1a")),
        F(lambda p: p.face("cropped").necklace("#e8e0c8", "#3a6aa8", y=0, kind="collar").skirt("#3a2a1a", "#2a1a10", kind="pleated", feet="barefoot", length=9)
          .hat("isicholo", "#c8642a", "#a8322c")),
        F(lambda p: p.face("cropped").tunic("#c8642a", length=0, fasten="none", collar="none", sleeves="none").skirt("#5a3a22", kind="pleated", feet="barefoot", length=9)
          .necklace("#e8e0c8", "#c8302a", y=0, kind="collar").hat("headscarf", "#2a2a2a")),
        F(lambda p: p.face("cropped").bodice("#2a6aa8", kind="high").skirt("#1e1e22", "#e8e0c8", kind="banded", feet="barefoot")
          .drape("#c8a040", "#2a2a5a", "#a8322c", pattern="stripes", shoulder="both", length=7).hat("headscarf", "#1e1e22")),
    ],
    # Maasai, Samburu, Kalenjin: the moran's ochred braids and red shuka, the beaded collars
    "maasai": [
        M(lambda p: p.face("long", None, hair="#8a3a1e").legs("bare", "#b02a2a", feet="sandals")
          .drape("#b02a2a", "#7a1a1a", shoulder="left", length=9).necklace("#e8e0c8", "#2a5aa8", y=0, kind="collar")),
        M(lambda p: p.face("long", None, hair="#8a3a1e").legs("bare", "#c8302a", feet="sandals").drape("#c8302a", "#1e2a6a", pattern="plaid", shoulder="left", length=9)
          .necklace("#c8302a", "#e8e0c8", y=1).hat("headband", "#e8e0c8", "#c8302a")),
        M(lambda p: p.face("cropped", None).legs("bare", "#8a5a3a", feet="sandals").drape("#8a5a3a", "#5a3a22", pattern="fur", shoulder="left", length=9)
          .necklace("#2a5aa8", "#e8c040", y=1)),
        F(lambda p: p.face("bald").legs("bare", "#2a3a8a", feet="sandals").drape("#2a3a8a", "#1e1e5a", shoulder="both", length=11)
          .necklace("#e8e0c8", "#c8302a", y=0, kind="collar").earrings("#e8c040")),
        F(lambda p: p.face("bald").legs("bare", "#a8322c", feet="sandals").drape("#a8322c", "#7a1a1a", shoulder="both", length=11)
          .necklace("#2a6aa8", "#e8c040", y=0, kind="collar").earrings("#e8e0c8")),
        F(lambda p: p.face("bald").legs("bare", "#7a5a3a", feet="sandals").drape("#7a5a3a", "#5a3a22", shoulder="both", length=11)
          .necklace("#e8e0c8", "#2a6a3a", y=0, kind="collar")),
    ],
    # Maori: the moko, the topknot with a huia feather, the flax korowai, blankets over shirts; the moko kauae
    "maori": [
        M(lambda p: p.face("bun", None).tattoo("#1e2a3a", "moko").legs("breechcloth", "#c8b48a", "#c8b48a", feet="barefoot")
          .drape("#c8b48a", "#1e1e1e", pattern="tassels", shoulder="both", length=6).hat("feather", "#141210", "#141210", "#1e1e1e")),
        M(lambda p: p.face("bun", None).tattoo("#1e2a3a", "moko").shirt("#ece6d6").legs("trousers", "#2a2a3a", feet="barefoot")
          .drape("#2a2a5a", "#c8302a", shoulder="both", length=6)),
        M(lambda p: p.face("bun", None).tattoo("#1e2a3a", "lines").legs("breechcloth", "#8a6a3a", "#c8a878", feet="barefoot")
          .tpl_body(["", "", "", "", "", "", "", "", "TTTTTTTT", "TTTTTTTT", "TTTTTTTT", "TTTTTTTT"], {"T": "#c8a878"}).necklace("#3aa87a", y=1)),
        F(lambda p: p.face("loose").tattoo("#1e2a3a", "chin").bodice("#3a3a3a", kind="high").skirt("#3a3a3a", feet="barefoot")
          .drape("#c8b48a", "#1e1e1e", pattern="tassels", shoulder="both", length=7)),
        F(lambda p: p.face("loose").tattoo("#1e2a3a", "chin").bodice("#6a2a2a", kind="high").skirt("#2a2a3a", feet="barefoot")
          .drape("#c8a040", "#c8302a", pattern="plaid", shoulder="both", length=8).hat("headband", "#1e1e1e", "#c8302a")),
        F(lambda p: p.face("loose").tattoo("#1e2a3a", "chin").tunic("#c8b48a", length=0, fasten="none", collar="round")
          .skirt("#c8a878", "#8a6a3a", kind="striped", feet="barefoot", length=9).necklace("#3aa87a", y=1)),
    ],
    # Tupi-Guarani, Kayapó, Shuar, Bororo: urucum and genipap paint, feather crowns (cocar), bead bands
    "amazon": [
        M(lambda p: p.face("cropped", None).legs("breechcloth", "#c8302a", "#c8302a", feet="barefoot").bodypaint("#1e1a1a", "stripes")
          .arm_trim("#e8c040", ys=(2,), overlay=True).hat("cocar", "#e8c040", "#c8302a", "#2a8a4a")),
        M(lambda p: p.face("cropped", None).legs("breechcloth", "#5a3a22", "#5a3a22", feet="barefoot").bodypaint("#c8302a", "solid", face_too=True)
          .necklace("#e8e0c8", y=1).hat("headband", "#e8c040", "#c8302a")),
        M(lambda p: p.face("long", None).legs("breechcloth", "#7a5a3a", "#7a5a3a", feet="barefoot").bodypaint("#1e1a1a", "dots")
          .necklace("#1e1e1e", "#e8e0c8", y=0, kind="collar").hat("feathers", "#2a8a4a", "#c8302a", "#2a6ac8")),
        F(lambda p: p.face("cropped").skirt("#c8a878", "#8a6a3a", kind="striped", feet="barefoot", length=8, flare=False).bodypaint("#1e1a1a", "bands", parts=("body",))
          .necklace("#e8e0c8", "#c8302a", y=1)),
        F(lambda p: p.face("loose").skirt("#c8302a", feet="barefoot", length=7, flare=False).bodypaint("#c8302a", "solid", face_too=True, parts=("rleg", "lleg"))
          .necklace("#1e1e1e", y=1)),
        F(lambda p: p.face("loose").skirt("#5a3a22", feet="barefoot", length=8, flare=False).bodypaint("#1e1a1a", "dots", parts=("body", "rarm", "larm"))
          .necklace("#e8c040", "#2a8a4a", y=0, kind="collar")),
    ],
    # Mapuche and Maya: the makuñ poncho, the trarilonco; the küpam and silver trapelacucha; white cotton, the huipil
    "mapuche": [
        M(lambda p: p.face("long", None).shirt("#ece6d6").legs("chiripa", "#3a3a4a", "#2a2a3a", c3="#ece6d6", feet="barefoot")
          .poncho("#1e1e2a", "#c8c8d0", "#a8322c", kind="bands").hat("headband", "#a8322c", "#e8c040")),
        M(lambda p: p.face("long", None).shirt("#ece6d6").legs("chiripa", "#5a3a22", "#3a2a1a", c3="#ece6d6", feet="boots", fc="#c8a070")
          .poncho("#2a3a6a", "#ece6d6", "#1e1e22", kind="stripes").hat("headband", "#c8302a", "#2a3a6a")),
        M(lambda p: p.face("short", None).shirt("#ece6d6").legs("trousers", "#ece6d6", feet="sandals")
          .belt("#c8302a", y=8, h=1, kind="sash").hat("straw", "#d8c48a", "#3a2a1a")),
        F(lambda p: p.face("braids").tunic("#141418", length=0, fasten="none", collar="none", sleeves="none").skirt("#141418", feet="barefoot")
          .belt("#c8302a", y=7, kind="sash", c2="#2a6a3a").shawl("#2a3a8a", kind="shoulders").necklace("#d8d8d8", "#e8e8e8", y=2, kind="long")
          .hat("headband", "#d8d8d8", "#e8e8e8")),
        F(lambda p: p.face("braids").tunic("#141418", length=0, fasten="none", collar="none", sleeves="none").skirt("#141418", feet="barefoot")
          .belt("#a8322c", y=7, kind="sash").necklace("#d8d8d8", y=1, kind="long").hat("headscarf", "#2a3a8a")),
        F(lambda p: p.face("braids").tunic("#f0ece4", trim="#c8302a", length=0, fasten="none", collar="round")
          .tpl_body(["RGRGRGRG", "GRGRGRGR", ".RRRRRR."], {"R": "#c8302a", "G": "#2a6a3a"}).skirt("#2a3a7a", "#1e2a5a", kind="wrap", feet="barefoot")
          .belt("#c8302a", y=8)),
    ],
    # Tahiti, Hawaii, Samoa, Tonga: the pareu and lavalava, flower crowns and leis; the missionary holokū
    "polynesian": [
        M(lambda p: p.face("short", None).legs("lungi", "#c8302a", "#f0ece4", feet="barefoot").necklace("#e8c040", "#f0ece4", y=0, kind="collar")
          .hat("flowers", "#f0ece4")),
        M(lambda p: p.face("cropped", None).legs("lungi", "#c8a878", "#5a3a22", feet="barefoot").bodypaint("#1e2a3a", "bands", parts=("rleg", "lleg", "body"))
          .hat("headband", "#2a8a4a", "#e8c040")),
        M(lambda p: p.face("short", None).shirt("#ece6d6").legs("lungi", "#2a4a8a", "#ece6d6", feet="barefoot").hat("straw", "#d8c48a", "#c8302a")),
        F(lambda p: p.face("loose").tunic("#e8c040", length=11, fasten="none", collar="round", sleeves="long").robe_legs("#e8c040", kind="kaftan", feet="barefoot")
          .necklace("#c8302a", "#f0ece4", y=0, kind="collar").hat("flowers", "#c8302a")),
        F(lambda p: p.face("loose").tunic("#c8302a", length=0, fasten="none", collar="round", sleeves="short").skirt("#c8302a", "#f0ece4", kind="wrap", feet="barefoot", flare=False)
          .hat("flowers", "#f0ece4")),
        F(lambda p: p.face("loose").tunic("#2a6aa8", length=11, fasten="none", collar="round").robe_legs("#2a6aa8", kind="kaftan", feet="barefoot")
          .necklace("#e8c040", y=0, kind="collar").hat("flowers", "#e8c040")),
    ],
    # the Sami: the blue gákti bordered red and yellow, the four-winds cap, the women's horn hat, reindeer boots
    "sami": [
        M(lambda p: p.face("short", None).legs("trousers", "#3a3a5a", feet="mukluks").tunic("#2a4aa8", trim="#c8302a", length=4, fasten="none", collar="stand", hem="#e8c040")
          .belt("#1e1e1e", y=8, buckle="#d8d8d8").hat("fourwinds", "#2a4aa8", "#c8302a", "#e8c040")),
        M(lambda p: p.face("short", "stubble").legs("trousers", "#7a6a5a", feet="mukluks").tunic("#c8b08a", length=4, fasten="none", collar="stand", hem="#7a5a3a")
          .belt("#5a3a22", y=8).hat("fourwinds", "#2a4aa8", "#c8302a", "#e8c040")),
        M(lambda p: p.face("short", None).legs("trousers", "#2a2a3a", feet="mukluks").tunic("#1e2a6a", trim="#e8c040", length=4, fasten="none", collar="stand", hem="#c8302a")
          .belt("#1e1e1e", y=8, buckle="#d8d8d8").hat("fourwinds", "#1e2a6a", "#c8302a", "#e8c040")),
        F(lambda p: p.face("braids").tunic("#2a4aa8", trim="#c8302a", length=0, fasten="none", collar="stand").skirt("#2a4aa8", "#c8302a", kind="border", hem="#e8c040", feet="mukluks")
          .shawl("#c8302a", "#e8c040", kind="crossed").belt("#c8302a", y=8, buckle="#d8d8d8").hat("horned", "#c8302a", "#e8c040")),
        F(lambda p: p.face("braids").tunic("#1e2a6a", trim="#e8c040", length=0, fasten="none", collar="stand").skirt("#1e2a6a", "#c8302a", kind="border", hem="#c8302a", feet="mukluks")
          .belt("#e8c040", y=8).hat("bonnet", "#1e2a6a", "#c8302a", "#e8c040")),
        F(lambda p: p.face("braids").tunic("#c8b08a", length=0, fasten="none", collar="stand").skirt("#c8b08a", "#7a5a3a", kind="border", hem="#7a5a3a", feet="mukluks")
          .shawl("#2a4aa8", kind="shoulders").hat("bonnet", "#2a4aa8", "#c8302a", "#e8c040")),
    ],
    # Mongols, Kazakhs, Kyrgyz: the deel and its sash, riding boots, the fur-brimmed hat with its red tassel
    "mongol": [
        M(lambda p: p.face("queue", None).legs("trousers", "#2a4a8a", feet="tall", fc="#3a2a1c").tunic("#2a4a8a", trim="#d8a83a", length=10, fasten="diagonal", collar="stand")
          .belt("#e8c040", y=7, h=2, kind="sash").hat("mongol", "#2a2a5a", "#5a3a22", "#c8302a")),
        M(lambda p: p.face("queue", None).legs("trousers", "#3a2a2a", feet="tall", fc="#3a2a1c").tunic("#8a2a3a", trim="#d8a83a", length=10, fasten="diagonal", collar="stand")
          .belt("#2a6a3a", y=7, h=2, kind="sash").hat("mongol", "#8a2a3a", "#3a2a1a", "#c8302a")),
        M(lambda p: p.face("short", "thin").legs("trousers", "#6a4a2a", feet="tall", fc="#2a1a10").tunic("#6a4a2a", trim="#e8e0c8", length=10, fasten="diagonal", collar="stand")
          .belt("#c8302a", y=7, h=2, kind="sash").hat("papakha", "#e8e0c8", "#c8302a")),
        F(lambda p: p.face("braids").legs("trousers", "#2a6a5a", feet="tall", fc="#3a2a1c").tunic("#2a6a5a", trim="#e8c040", length=10, fasten="diagonal", collar="stand")
          .belt("#e8c040", y=7, h=1).earrings("#d8d8d8").hat("mongol", "#2a6a5a", "#3a2a1a", "#c8302a")),
        F(lambda p: p.face("braids").legs("trousers", "#3a2a3a", feet="tall", fc="#3a2a1c").tunic("#8a2a5a", trim="#d8d8d8", length=10, fasten="diagonal", collar="stand")
          .belt("#d8d8d8", y=7, h=1).earrings("#d8d8d8").hat("tyubeteika", "#8a2a5a", "#e8c040")),
        F(lambda p: p.face("braids").legs("trousers", "#2a2a3a", feet="tall", fc="#3a2a1c").tunic("#c8642a", trim="#2a2a5a", length=10, fasten="diagonal", collar="stand")
          .belt("#2a2a5a", y=7, h=1).hat("headscarf", "#ece6d6")),
    ],
    # Bedouin, Tuareg, Berbers: the keffiyeh and agal, the thobe and bisht; the Tuareg veil; the Berber woman's silver
    "desert": [
        M(lambda p: p.face("short", "full").tunic("#ece6d6", length=11, fasten="centre", collar="round").robe_legs("#ece6d6", feet="sandals")
          .coat("entari", "#6a4a2a", "#c8a040").hat("keffiyeh", "#ece6d6", "#141414")),
        M(lambda p: p.face("short", None).tunic("#2a3a7a", length=11, fasten="none", collar="round").robe_legs("#2a3a7a", feet="sandals")
          .belt("#c8302a", y=8, kind="sash").hat("tagelmust", "#1e2a5a")),
        M(lambda p: p.face("short", "goatee").tunic("#ece6d6", length=11, fasten="centre", collar="round").robe_legs("#ece6d6", feet="sandals")
          .belt("#3a2a1a", y=8, buckle="#c8c8c8").hat("keffiyeh", "#c8302a", "#141414", "#ece6d6")),
        F(lambda p: p.face("braids").tattoo("#2a3a5a", "chin").tunic("#1e1e2a", trim="#c8302a", length=11, fasten="none", collar="round")
          .robe_legs("#1e1e2a", feet="sandals").necklace("#d8d8d8", y=1, kind="long").hat("headscarf", "#1e1e2a", c3="#c8302a")),
        F(lambda p: p.face("braids").tunic("#2a3a7a", length=11, fasten="none", collar="round").robe_legs("#2a3a7a", feet="sandals")
          .hat("dupatta", "#1e2a5a").necklace("#d8d8d8", y=1)),
        F(lambda p: p.face("braids").tattoo("#2a3a5a", "chin").tunic("#c8302a", trim="#e8c040", length=11, fasten="none", collar="round")
          .robe_legs("#c8302a", feet="barefoot").belt("#e8c040", y=7).necklace("#d8d8d8", "#e8c040", y=0, kind="collar").hat("headscarf", "#e8c040", c3="#2a6a3a")),
    ],
    # Ainu and the Amur peoples: the attush robe with its appliqué, the men's full beards, the women's lip tattoo
    "ainu": [
        M(lambda p: p.face("long", "long").legs("leggings", "#2a2a3a", feet="mukluks", fc="#5a4030").tunic("#a8906a", trim="#1a1a2a", length=8, fasten="none", collar="v", hem="#1a1a2a")
          .tpl_body(["", "", "", "", "", "", "", "TTTTTTTT"], {"T": "#1a1a2a"}).hat("headband", "#c8a878", "#1a1a2a")),
        M(lambda p: p.face("long", "long").legs("leggings", "#2a2a3a", feet="mukluks", fc="#5a4030").tunic("#2a2a3a", trim="#e8e0c8", length=8, fasten="none", collar="v", hem="#e8e0c8")
          .dots("#e8e0c8", rows=range(8, 11), step=2).hat("headband", "#2a2a3a", "#e8e0c8")),
        M(lambda p: p.face("long", "full").legs("leggings", "#8a7a5a", feet="mukluks", fc="#5a4030").tunic("#8a7a5a", trim="#2a3a5a", length=8, fasten="none", collar="v", hem="#2a3a5a")
          .drape("#7a5a3a", "#5a3a22", pattern="fur", shoulder="cape", length=0)),
        F(lambda p: p.face("loose").paint_face("#2a3048", rows=(6,)).tunic("#a8906a", trim="#1a1a2a", length=11, fasten="none", collar="v", hem="#1a1a2a")
          .robe_legs("#a8906a", feet="barefoot").hat("headband", "#1a1a2a", "#e8e0c8")),
        F(lambda p: p.face("loose").paint_face("#2a3048", rows=(6,)).tunic("#2a2a3a", trim="#e8e0c8", length=11, fasten="none", collar="v", hem="#e8e0c8")
          .robe_legs("#2a2a3a", feet="barefoot").necklace("#c8302a", "#e8e0c8", y=1, kind="long").hat("headband", "#2a2a3a", "#e8e0c8")),
        F(lambda p: p.face("loose").paint_face("#2a3048", rows=(6,)).tunic("#8a7a5a", trim="#2a3a5a", length=11, fasten="none", collar="v", hem="#2a3a5a")
          .robe_legs("#8a7a5a", feet="barefoot").hat("headscarf", "#2a3a5a")),
    ],
    # Dayak, Igorot: the bark vest, the loincloth, hornbill plumes, tattoos; beaded skirts and rattan hoops
    "dayak": [
        M(lambda p: p.face("cropped", None).legs("breechcloth", "#c8302a", "#c8302a", feet="barefoot").bodypaint("#1e2a3a", "dots", parts=("rarm", "larm", "body"))
          .vest("#7a5a3a", kind="open", trim="#5a3a22").hat("feathers", "#1e1e1e", "#e8e0c8", "#f0ece4")),
        M(lambda p: p.face("long", None).legs("breechcloth", "#1e1e22", "#e8c040", feet="barefoot").bodypaint("#1e2a3a", "bands", parts=("rarm", "larm"))
          .necklace("#e8c040", "#c8302a", y=1).hat("headband", "#c8302a", "#e8c040")),
        M(lambda p: p.face("cropped", None).legs("breechcloth", "#3a3a5a", "#3a3a5a", feet="barefoot").vest("#c8a878", kind="open", trim="#7a5a3a")
          .hat("kasa", "#c8a868", "#6a4a2a")),
        F(lambda p: p.face("loose").tunic("#1a1a1a", trim="#e8c040", length=0, fasten="none", collar="round", sleeves="none")
          .skirt("#1a1a1a", "#e8c040", kind="banded", feet="barefoot", length=8, flare=False).belt("#c8a878", y=8, h=3, c2="#8a6a3a", kind="sash")
          .necklace("#e8c040", "#c8302a", y=0, kind="collar")),
        F(lambda p: p.face("loose").tunic("#c8302a", length=0, fasten="none", collar="round", sleeves="short")
          .skirt("#1a1a1a", "#c8302a", kind="banded", feet="barefoot", length=8, flare=False).necklace("#e8e0c8", y=1).hat("kasa", "#c8a868", "#1e1e1e")),
        F(lambda p: p.face("loose").skirt("#2a2a4a", "#e8c040", kind="banded", feet="barefoot", length=8, flare=False)
          .bodypaint("#1e2a3a", "bands", parts=("rarm", "larm")).necklace("#e8c040", "#2a6a3a", y=0, kind="collar")),
    ],
    # the hill and forest peoples of India (Bhil, Gond, Santal, Naga): dhoti and turban, the sari; the Naga's red cloth
    "indian": [
        M(lambda p: p.face("short", "moustache").legs("dhoti", "#e8d8b0", feet="barefoot").drape("#e8d8b0", "#c8302a", pattern="border", shoulder="left", length=0)
          .hat("pagri", "#e8d8b0", "#c8302a")),
        M(lambda p: p.face("long", None).legs("breechcloth", "#1e1e1e", "#c8302a", feet="barefoot").drape("#c8302a", "#1e1e1e", pattern="stripes", shoulder="left", length=0)
          .necklace("#e8e0c8", y=1).hat("feathers", "#c8302a", "#1e1e1e", "#e8e0c8")),
        M(lambda p: p.face("short", None).legs("dhoti", "#d8c8a0", feet="barefoot").necklace("#c8302a", "#e8c040", y=1).hat("pagri", "#c8302a")),
        F(lambda p: p.face("bun").sari("#2a6a3a", "#c8302a", blouse="#2a6a3a").necklace("#e8c040", y=1).earrings("#d8d8d8")),
        F(lambda p: p.face("bun").sari("#e8e0c8", "#c8302a", blouse="#e8e0c8").necklace("#c8302a", "#e8c040", y=1)),
        F(lambda p: p.face("bun").bodice("#1e1e22", kind="choli").skirt("#c8302a", "#1e1e22", kind="banded", feet="barefoot", length=9)
          .necklace("#d8d8d8", "#e8c040", y=0, kind="collar").hat("odhni", "#1e1e22", "#c8302a", "#c8302a")),
    ],
    # the princely states: the sowar in his kurta and cummerbund, the courtier in brocade, the lady in silk
    "princely": [
        M(lambda p: p.face("short", "full").legs("pajama", "#ece6d6", feet="tall", fc="#3a2a1a").tunic("#c8302a", trim="#e8c040", length=6, fasten="centre", collar="stand", buttons="#e8c040")
          .belt("#e8c040", y=7, h=2, kind="sash").hat("safa", "#e8c040", "#c8302a")),
        M(lambda p: p.face("short", "full").legs("pajama", "#ece6d6", feet="slippers", fc="#c8a040").coat("achkan", "#5a2a6a", "#e8c040", button="#e8c040")
          .necklace("#f0ece4", y=1, kind="long").hat("safa", "#e87a1a", "#e8c040")),
        M(lambda p: p.face("short", "moustache").legs("pajama", "#ece6d6", feet="tall", fc="#3a2a1a").tunic("#2a4a2a", trim="#e8c040", length=6, fasten="centre", collar="stand")
          .belt("#e8c040", y=7, h=2, kind="sash").hat("pagri", "#ece6d6", "#2a4a2a")),
        F(lambda p: p.face("bun").sari("#8a2a6a", "#e8c040", blouse="#e8c040", head=True).earrings("#e8c040")),
        F(lambda p: p.face("bun").bodice("#e8c040", kind="choli").skirt("#a8222a", "#e8c040", kind="border", feet="slippers", fc="#c8a040", hem="#e8c040")
          .hat("odhni", "#e87a1a", "#e8c040", "#e8c040").earrings("#e8c040")),
        F(lambda p: p.face("bun").legs("pajama", "#e8c040", feet="slippers", fc="#c8a040").tunic("#2a6a6a", trim="#e8c040", length=6, fasten="centre", collar="round")
          .hat("dupatta", "#f0ece4")),
    ],
    # the Islamic states: the Moroccan djellaba and fez, Bukhara's ikat chapan and white turban, the Swahili kanzu
    # and kofia; the women veiled
    "islamic": [
        M(lambda p: p.face("short", "full").tunic("#ece6d6", length=11, fasten="centre", collar="round").robe_legs("#ece6d6", feet="slippers", fc="#e8c040")
          .coat("entari", "#8a6a3a", "#c8a040").hat("fez", "#a8322c", "#1e1e22")),
        M(lambda p: p.face("short", "long").tunic("#ece6d6", length=11, fasten="none", collar="round").robe_legs("#ece6d6", feet="tall", fc="#2a1a10")
          .coat("entari", "#a8322c", "#2a6a3a").drape("#a8322c", "#e8c040", "#2a6a3a", pattern="kente", shoulder="both", length=0)
          .belt("#ece6d6", y=8, kind="sash").hat("sarik", "#f4f0e6", "#f4f0e6")),
        M(lambda p: p.face("short", "goatee").tunic("#f4f0e6", length=11, fasten="centre", collar="round").robe_legs("#f4f0e6", feet="sandals")
          .vest("#2a2a2a", kind="open", trim="#c8a040").hat("kufi", "#f4f0e6", "#c8a040"), skin=AFR + ARAB[:1]),
        F(lambda p: p.face("bun").bodice("#2a2a3a", kind="high").skirt("#2a2a3a").hat("chador", "#1e1e22")),
        F(lambda p: p.face("bun").bodice("#ece6d6", kind="high").skirt("#ece6d6", feet="slippers", fc="#c8a040").hat("yashmak", "#f4f0e6")),
        F(lambda p: p.face("bun").tunic("#2a4a8a", trim="#e8c040", length=11, fasten="none", collar="round").robe_legs("#2a4a8a", feet="slippers", fc="#c8a040")
          .hat("dupatta", "#e8c040").earrings("#e8c040")),
    ],
    # Qing China, Joseon Korea and Nguyễn Vietnam: the gat and white durumagi, the khăn and áo, the Qing farmer;
    # the hanbok, the nón lá
    "sinic": [
        M(lambda p: p.face("topknot", "thin").tunic("#f0ece4", length=11, fasten="diagonal", collar="v", trim="#d8d4c8").robe_legs("#f0ece4", feet="cloth", fc="#3a3a3a")
          .belt("#c8302a", y=6, kind="cord").hat("gat", "#1a1a1e")),
        M(lambda p: p.face("bun", None).legs("trousers", "#ece6d6", feet="sandals").tunic("#1e1e24", length=10, fasten="diagonal", collar="stand")
          .hat("turban", "#1e1e24")),
        M(lambda p: p.face("queue", None).legs("trousers", "#2a2a2e", feet="sandals").tunic("#2a3a5a", length=1, fasten="diagonal", collar="stand")
          .hat("kasa", "#c8b070", "#8a6a3a")),
        F(lambda p: p.face("bun").tunic("#f0ece4", trim="#7a2a4a", length=0, fasten="diagonal", collar="v").belt("#7a2a4a", y=3, h=1)
          .skirt("#2a4a8a", feet="cloth", fc="#f0ece4", waist=4)),
        F(lambda p: p.face("bun").legs("trousers", "#1e1e22", feet="barefoot").tunic("#7a5a3a", length=10, fasten="diagonal", collar="stand").hat("nonla", "#e0cc90", "#c8302a")),
        F(lambda p: p.face("bun").tunic("#5a7a9a", trim="#1e2a3a", length=3, fasten="diagonal", collar="stand", sleeves="wide", hem="#1e2a3a")
          .skirt("#1e2a3a", kind="pleated", feet="cloth", fc="#a8322c", flare=False)),
    ],
    # the Japanese domains: the samurai on the road with his jingasa, the ashigaru, the domain's townsfolk
    "daimyo": [
        M(lambda p: p.face("topknot", None).kimono("#2e3440", collar="#e8e4d8", obi="#6a5a3a", men=True, haori="#141418", hakama="#4a4a5a", feet="geta")
          .hat("jingasa", "#1e1e1e", c3="#c8a838")),
        M(lambda p: p.face("topknot", None).kimono("#2a2a3a", collar="#e8e4d8", obi="#c8302a", men=True, sleeves="long", feet="sandals")
          .legs("momohiki", "#1e1e28", feet="sandals").tpl_body(["", "", "TTTTTTTT", "TTTTTTTT", "TTTTTTTT", "TTTTTTTT", "TTTTTTTT"], {"T": "#3a2a1a"})
          .hat("jingasa", "#2a2a2a", c3="#c8302a")),
        M(lambda p: p.face("topknot", None).kimono("#3a4a6a", collar="#e8e4d8", obi="#3a2a1a", men=True, haori="#2a2a2a", hakama="#5a5a5a", feet="geta")),
        F(lambda p: p.face("bun").kimono("#7a2a3a", collar="#f4f0e6", obi="#c8a838", obi2="#2a4a8a", pattern="#a85a6a").hat("kanzashi", "#141210", "#c8a838")),
        F(lambda p: p.face("bun").kimono("#2a3a5a", collar="#f4f0e6", obi="#a8322c", obi2="#e8c040", pattern="#e8e4d8").hat("kanzashi", "#141210", "#c8302a")),
        F(lambda p: p.face("bun").kimono("#4a5a3a", collar="#ece6d6", obi="#5a4a3a", men=True, sleeves="rolled", feet="sandals")
          .legs("momohiki", "#2a3a5a", feet="sandals").hat("tenugui", "#ece6d6", "#2a3a5a")),
    ],
    # the indigenous pueblos of Latin America: Nahua and Maya white cotton and the sombrero; Quechua and Aymara
    # ponchos, chullos and monteras; the huipil and the pollera
    "latin": [
        M(lambda p: p.face("short", None).shirt("#ece6d6").legs("trousers", "#ece6d6", feet="sandals").belt("#c8302a", y=8, kind="sash")
          .poncho("#a8322c", "#1e1e22", "#ece6d6", kind="serape").hat("sombrero", "#d8c890", "#6a4a2a")),
        M(lambda p: p.face("long", None).shirt("#ece6d6").legs("trousers", "#3a2a1e", feet="sandals").poncho("#a8222a", "#1e1e5a", "#e8c040", kind="bands")
          .hat("chullo", "#e8c040", "#a8222a")),
        M(lambda p: p.face("short", None).shirt("#ece6d6").vest("#1e1e22", kind="open").legs("trousers", "#ece6d6", feet="sandals")
          .belt("#c8302a", y=8, kind="sash").hat("montera", "#1e1e1e", "#c8302a")),
        F(lambda p: p.face("braids").tunic("#f0ece4", trim="#c8302a", length=0, fasten="none", collar="round")
          .tpl_body(["RGRGRGRG", "GBGBGBGB", ".RRRRRR.", "..GGGG.."], {"R": "#c8302a", "G": "#2a6a3a", "B": "#e8c040"})
          .skirt("#2a3a7a", "#1e2a5a", kind="wrap", feet="barefoot").belt("#c8302a", y=8)),
        F(lambda p: p.face("braids").bodice("#a8222a", kind="high").skirt("#e87a1a", "#a8222a", kind="banded", feet="sandals")
          .shawl("#2a2a5a", "#c8302a", kind="crossed").hat("montera", "#1e1e1e", "#c8302a")),
        F(lambda p: p.face("braids").bodice("#ece6d6", kind="folk", chemise="#ece6d6", c2="#ece6d6").skirt("#1e1e2a", feet="barefoot")
          .hat("rebozo", "#2a3a5a", c3="#ece6d6")),
    ],
    # the Sahel and the Sudan: the Hausa and Kanuri riga and turban, the Fulani herdsman's conical hat; wrappers and
    # headties, Fulani braids
    "sahel": [
        M(lambda p: p.face("short", None).tunic("#2a3a8a", trim="#e8e0c8", length=11, fasten="none", collar="round").robe_legs("#2a3a8a", feet="sandals")
          .tpl_body(["", "..TTTT..", "..T..T..", "..TTTT..", "...TT..."], {"T": "#e8e0c8"}).hat("turban", "#ece6d6", "#2a3a8a")),
        M(lambda p: p.face("short", "goatee").tunic("#ece6d6", trim="#2a6a3a", length=11, fasten="none", collar="round").robe_legs("#ece6d6", feet="sandals")
          .tpl_body(["", "..TTTT..", "..T..T..", "..TTTT.."], {"T": "#2a6a3a"}).hat("turban", "#2a3a8a")),
        M(lambda p: p.face("plait", None).legs("trousers", "#5a3a22", feet="sandals").tunic("#c8a878", length=3, fasten="none", collar="v")
          .necklace("#e8c040", y=1).hat("tengaade", "#c8a868", "#5a3a22")),
        F(lambda p: p.face("braids").bodice("#c8642a", kind="high", sleeves="short").skirt("#c8642a", "#2a2a5a", kind="banded", feet="sandals")
          .hat("gele", "#e8c040", "#c8642a").earrings("#e8c040")),
        F(lambda p: p.face("braids").tunic("#2a3a8a", length=0, fasten="none", collar="round").skirt("#2a3a8a", "#1e2a6a", kind="wrap", feet="sandals")
          .hat("dupatta", "#2a3a8a").necklace("#e8c040", "#c8642a", y=1)),
        F(lambda p: p.face("braids").bodice("#e8e0c8", kind="high", sleeves="short").skirt("#5a3a22", "#e8c040", kind="banded", feet="barefoot")
          .necklace("#e8c040", "#c8302a", y=0, kind="collar").earrings("#e8c040")),
    ],
    # the Ethiopian highlands: the white shamma with its border, jodhpur trousers, the lion-mane cape; kemis and netela
    "ethiopian": [
        M(lambda p: p.face("curly", None).shirt("#ece6d6").legs("trousers", "#ece6d6", feet="barefoot")
          .drape("#f4f0e6", "#c8302a", pattern="border", shoulder="both", length=3)),
        M(lambda p: p.face("curly", "full").shirt("#ece6d6").legs("trousers", "#ece6d6", feet="barefoot")
          .drape("#c8a050", "#8a5a2a", pattern="fur", shoulder="cape", length=3).hat("headband", "#c8a040", "#c8302a")),
        M(lambda p: p.face("curly", None).shirt("#ece6d6").legs("trousers", "#ece6d6", feet="barefoot").belt("#c8302a", y=8, kind="sash")
          .drape("#ece6d6", "#2a6a3a", pattern="border", shoulder="left", length=0)),
        F(lambda p: p.face("braids").tunic("#f4f0e6", trim="#2a6a3a", length=11, fasten="centre", collar="round", hem="#c8302a")
          .robe_legs("#f4f0e6", feet="barefoot").hat("dupatta", "#f4f0e6")),
        F(lambda p: p.face("braids").tunic("#f4f0e6", trim="#c8302a", length=11, fasten="centre", collar="round")
          .robe_legs("#f4f0e6", feet="barefoot").necklace("#d8d8d8", y=1, kind="long").drape("#f4f0e6", "#c8302a", pattern="border", shoulder="both", length=0)),
        F(lambda p: p.face("braids").tunic("#ece6d6", trim="#2a3a8a", length=11, fasten="centre", collar="round").robe_legs("#ece6d6", feet="barefoot")
          .hat("headscarf", "#ece6d6").earrings("#e8c040")),
    ],
    # Qajar Persia and Central Asia: the tall black kolah, the frock and sash; the chador; the dervish
    "persian": [
        M(lambda p: p.face("short", "full").shirt("#ece6d6").legs("trousers", "#1e1e22", feet="shoes").coat("frock", "#2a2a4a", "#2a2a4a")
          .belt("#8a2a2a", y=7, h=2, kind="sash", c2="#c8a040").hat("kolah", "#1a1a1a")),
        M(lambda p: p.face("short", "long").tunic("#5a3a22", length=11, fasten="none", collar="round").robe_legs("#5a3a22", feet="slippers", fc="#5a3a1e")
          .drape("#c8a878", "#7a5a3a", pattern="fur", shoulder="cape", length=0).hat("tyubeteika", "#2a6a5a", "#c8a040")),
        M(lambda p: p.face("short", "full").tunic("#2a6a5a", trim="#c8302a", length=11, fasten="diagonal", collar="stand").robe_legs("#2a6a5a", feet="tall")
          .drape("#c8302a", "#e8c040", "#2a2a6a", pattern="kente", shoulder="both", length=0).belt("#ece6d6", y=8, kind="sash").hat("sarik", "#ece6d6", "#ece6d6")),
        F(lambda p: p.face("bun").bodice("#1e1e22", kind="high").skirt("#1e1e22").hat("chador", "#141416")),
        F(lambda p: p.face("bun").bodice("#a8322c", kind="high").skirt("#1e1e22").hat("chador", "#2a2a5a", c3="#e8e0c8")),
        F(lambda p: p.face("braids").legs("trousers", "#2a6a5a", feet="slippers", fc="#c8a040").tunic("#8a2a5a", trim="#e8c040", length=10, fasten="centre", collar="round")
          .hat("tyubeteika", "#8a2a5a", "#e8c040").earrings("#e8c040")),
    ],
    # the South-East Asian kingdoms: the Burmese longyi and gaung baung, the Siamese chong kraben, the Malay baju and
    # songkok; the sabai, kebaya and htamein
    "seasian": [
        M(lambda p: p.face("bun", None).legs("lungi", "#6a2a5a", "#2a5a3a", feet="sandals").tunic("#f0ece4", length=2, fasten="centre", collar="stand")
          .hat("gaung", "#e8a8b8")),
        M(lambda p: p.face("cropped", None).legs("dhoti", "#a8322c", feet="barefoot").tunic("#2a4a8a", length=1, fasten="centre", collar="stand", buttons="#e8c040")),
        M(lambda p: p.face("short", None).legs("trousers", "#2a5a3a", feet="sandals").tunic("#2a5a3a", length=3, fasten="centre", collar="stand")
          .belt("#c8302a", y=7, h=3, kind="sash", c2="#e8c040").hat("songkok", "#1a1a1a")),
        F(lambda p: p.face("bun").tunic("#c8642a", length=0, fasten="none", collar="none", sleeves="none").drape("#e8c040", "#c8302a", shoulder="left", length=0)
          .skirt("#6a2a5a", "#e8c040", kind="wrap", feet="barefoot", flare=False)),
        F(lambda p: p.face("bun").tunic("#f0ece4", length=3, fasten="centre", collar="v").skirt("#6a3a1a", "#2a1a10", kind="wrap", feet="sandals", flare=False)
          .hat("flowers", "#f0ece4")),
        F(lambda p: p.face("bun").tunic("#e8a8b8", length=2, fasten="centre", collar="round").skirt("#2a5a3a", "#e8c040", kind="banded", feet="sandals", flare=False)
          .drape("#f0ece4", shoulder="both", length=0)),
    ],
    # the forest kingdoms of West Africa: the Asante's kente toga, the Yoruba agbada and fila, Dahomey's warriors;
    # the women's iro and buba with the gele
    "westafrican": [
        M(lambda p: p.face("cropped", None).legs("bare", "#e8c040", feet="sandals").drape("#e8c040", "#2a6a3a", "#c8302a", pattern="kente", shoulder="left", length=11)
          .necklace("#e8c040", y=1)),
        M(lambda p: p.face("cropped", None).tunic("#2a3a8a", trim="#e8e0c8", length=11, fasten="none", collar="round").robe_legs("#2a3a8a", feet="sandals")
          .hat("fila", "#2a3a8a", "#e8e0c8")),
        M(lambda p: p.face("cropped", None).legs("trousers", "#2a3a8a", feet="barefoot").tunic("#e8e0c8", trim="#2a3a8a", length=2, fasten="none", collar="round", sleeves="none")
          .belt("#5a3a22", y=8, h=1, buckle="#c8a040").hat("fila", "#c8302a", "#e8c040")),
        F(lambda p: p.face("cropped").tunic("#2a4a8a", trim="#e8c040", length=0, fasten="none", collar="round").skirt("#2a4a8a", "#e8c040", kind="wrap", feet="sandals")
          .hat("gele", "#2a4a8a", "#e8c040")),
        F(lambda p: p.face("cropped").legs("bare", "#e8c040", feet="sandals").drape("#e8c040", "#2a6a3a", "#c8302a", pattern="kente", shoulder="both", length=11)
          .necklace("#e8c040", y=0, kind="collar").hat("gele", "#c8302a", "#e8c040")),
        F(lambda p: p.face("cropped").tunic("#c8642a", trim="#2a2a2a", length=0, fasten="none", collar="round").skirt("#5a3a22", "#e8c040", kind="banded", feet="barefoot")
          .hat("headscarf", "#2a2a5a", c3="#e8c040")),
    ],
}
