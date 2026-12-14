"""Generates the soldiers' skins (64x64 player layout): each army's uniform of the 1850s-1880s, three faces of the
nation's people for its line infantry, and a uniform for each dress: cavalry, artillery, officers and the culture's
own units (zouaves, highlanders, bersaglieri, cossacks...). Headgear and field kit are 3D (gen_soldier_gear.py).

    python -E tools/gen_soldier_skins.py      (then gen_soldier_gear.py, then render_skins.py)

Writes src/main/resources/assets/octocraft/textures/entity/soldier/
  <culture>_<n>.png            line infantry, n = 0..2 (the faces; the old file names: picked by SoldierEntity's SKIN)
  <culture>_<dress>_<n>.png    a dress, n = 0..2

How a soldier picks his dress (client/SoldierRenderer): the entity carries its unit's id (SoldierEntity#dress, set by
Soldiers.unpack: the man's unit slot; the first man of a division is its officer, "officer"). The renderer tries
  <culture>_<unit id>_<n>  then  <culture>_<branch>_<n> (cavalry or artillery, from the unit's tags)  then  <culture>_<n>
and the gear the same way (gear/<culture>_<unit id>.json, gear/<culture>_<branch>.json, gear/<culture>.json).

ADDING A UNIT KIND: give the culture's DRESS entry a key named after the unit's id in war/UnitType.java (e.g.
"zouaves") with the fields that differ from its infantry (see U below; "coat" picks the cut, "shape" the headgear,
"kit" the field kit), run this, gen_soldier_gear.py and render_skins.py. A unit with no entry falls back to its branch,
then to the line infantry, so nothing breaks when a new unit has no art yet. A generic dress for every army is added
the same way under GENERIC.
"""
import os

from skinlib import Person, rgb, shade, mix, seed_of, LINEN

OUT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "src", "main", "resources", "assets", "octocraft",
                   "textures", "entity", "soldier")


def U(coat, trousers, facing, web, shape, helmet, head2, leg, stripe=None, buttons="#c8a850", cut="tunic", kit=None,
      **kw):
    """a uniform: coat colour, trousers, facings (collar, cuffs, piping), web (belts: white buff or black leather),
    shape (headgear in gen_soldier_gear.HELMETS) with its colours helmet and head2, leg (shoes, gaiters, boots,
    cloth), stripe (on the trousers), buttons, cut (the coat: tunic, sack, shell, capote, frock, coatee, dolman,
    zouave, cherkeska, kurta, qing, doublet), kit (the 3D field kit: None for the culture's infantry kit, or
    cavalry, artillery, officer, light). Extra: sash, braid, disc (the Qing braves' character disc), kilt, cuirass"""
    d = dict(cloth=coat, trousers=trousers, collar=facing, web=web, shape=shape, helmet=helmet, head2=head2, leg=leg,
             stripe=stripe, buttons=buttons, cut=cut, kit=kit)
    d.update(kw)
    return d


# culture -> line infantry, from period photographs and uniform plates of the Crimean, American Civil,
# Austro-Prussian, Franco-Prussian, Russo-Turkish, Paraguayan and Boshin wars and the Indian Mutiny
UNIFORMS = {
    "british": U("#b0222a", "#1e2236", "#1e2a6a", "#e8e4d8", "shako", "#1e2238", "#c8a850", "shoes", stripe="#b0222a"),
    "american": U("#262c4a", "#7c98b8", "#262c4a", "#1c1a18", "kepi", "#262c4a", "#262c4a", "shoes", cut="sack", buttons="#c8a850"),
    "french": U("#23284a", "#b02a2a", "#b02a2a", "#1c1a18", "kepi", "#b02a2a", "#23284a", "gaiters", cut="capote"),
    "german": U("#1e2a4a", "#1e1e22", "#b02a2a", "#1c1a18", "pickelhaube", "#1a1a1a", "#c8a850", "boots", stripe="#b02a2a"),
    "austrian": U("#e6e2d4", "#8aa8c8", "#a82a2a", "#1c1a18", "shako", "#1a1a1a", "#c8a850", "shoes"),
    "italian": U("#262c4a", "#7c8898", "#b02a2a", "#1c1a18", "kepi", "#262c4a", "#262c4a", "shoes", buttons="#d8d8d0"),
    "spanish": U("#2a3048", "#b02a2a", "#b02a2a", "#1c1a18", "kepi", "#2a3048", "#b02a2a", "gaiters", cut="capote"),
    "russian": U("#2a3a2c", "#2a3a2c", "#b02a2a", "#d8d4c4", "cap", "#2a3a2c", "#b02a2a", "boots", buttons="#c8a850"),
    "swedish": U("#232a44", "#6a7a8a", "#c8a838", "#e8e4d8", "shako", "#1a1a1a", "#c8a850", "shoes", buttons="#e0e0d8"),
    "dutch": U("#20253a", "#20253a", "#b02a2a", "#e8e4d8", "shako", "#1a1a1a", "#c8a850", "shoes"),
    "ottoman": U("#1e2440", "#1e2440", "#b02a2a", "#1c1a18", "fez", "#a82424", "#1a1a1a", "gaiters"),
    "south_american": U("#262c4a", "#e8e4d8", "#c8a838", "#1c1a18", "kepi", "#262c4a", "#c8a838", "shoes"),
    "japanese": U("#1c1e2a", "#1c1e2a", "#c8a838", "#1c1a18", "kepi", "#1c1e2a", "#b02a2a", "boots", stripe="#b02a2a", braid="#c8a838"),
    "chinese": U("#a82a2a", "#1e2440", "#1e2440", "#4a3420", "kasa", "#c8b070", "#a82a2a", "cloth", cut="qing", disc="#f0ece0"),
    "indian": U("#b0222a", "#e8e4d8", "#e8c040", "#e8e4d8", "turban", "#e8e4d8", "#2a3a7a", "shoes"),
}

# culture -> dress -> the fields that differ from its infantry
DRESS = {
    "british": {
        "cavalry": dict(cloth="#1e2440", collar="#e8c040", cut="dolman", braid="#e8c040", trousers="#1e2440", stripe="#e8c040",
                        shape="busby", helmet="#2a2018", head2="#a8222a", leg="tall", kit="cavalry"),           # hussars
        "heavy_cavalry": dict(cloth="#b0222a", collar="#1e2a6a", shape="dragoon", helmet="#c8c8c8", head2="#c8a850",
                              leg="tall", kit="cavalry", trousers="#1e2236"),                                 # dragoon guards
        "artillery": dict(cloth="#1e2440", collar="#b0222a", stripe="#b0222a", shape="busby", helmet="#2a2018",
                          head2="#b0222a", kit="artillery", buttons="#c8a850", braid="#e8c040"),          # Royal Artillery
        "officer": dict(collar="#1e2a6a", braid="#e8c040", sash="#a8222a", kit="officer", leg="tall", buttons="#e8c040"),
        "highlanders": dict(cut="doublet", kilt=("#1e3a2a", "#22264a", "#e8e0cc"), shape="feather_bonnet", helmet="#141414",
                            head2="#e8e4d8", leg="spats", collar="#e8c040"),                              # the Black Watch
    },
    "american": {
        "cavalry": dict(cut="shell", collar="#e8c040", braid="#e8c040", stripe="#e8c040", shape="slouch", helmet="#1e1e1e",
                        head2="#e8c040", leg="tall", kit="cavalry"),
        "artillery": dict(cut="shell", collar="#b02a2a", braid="#b02a2a", stripe="#b02a2a", kit="artillery"),
        "officer": dict(cut="frock", trousers="#262c4a", stripe="#7c98b8", sash="#a8222a", shape="slouch", helmet="#1e1e1e",
                        head2="#c8a850", leg="tall", kit="officer"),
        "sharpshooters": dict(cloth="#2a4a2a", trousers="#2a4a2a", collar="#2a4a2a", shape="kepi", helmet="#2a4a2a",
                              head2="#2a4a2a", leg="gaiters", buttons="#1e1e1e", kit="light"),           # Berdan's green
    },
    "french": {
        "cavalry": dict(cut="dolman", cloth="#6a8ab8", collar="#b02a2a", braid="#1e1e22", shape="kepi", helmet="#b02a2a",
                        head2="#6a8ab8", leg="tall", kit="cavalry"),                                  # chasseurs d'Afrique
        "heavy_cavalry": dict(cut="tunic", cloth="#23284a", cuirass="#c8c8c8", shape="crested", helmet="#c8c8c8",
                              head2="#1e1e1e", leg="tall", kit="cavalry"),                            # cuirassiers
        "artillery": dict(cut="tunic", collar="#b02a2a", trousers="#23284a", stripe="#b02a2a", kit="artillery",
                          helmet="#23284a", head2="#b02a2a", leg="shoes"),
        "officer": dict(cut="tunic", braid="#c8a850", kit="officer", leg="tall", sash=None, helmet="#b02a2a", head2="#23284a"),
        "zouaves": dict(cut="zouave", cloth="#23284a", braid="#b02a2a", trousers="#b02a2a", legs="salvar", sash="#3a5aa8",
                        shape="chechia", helmet="#b02a2a", head2="#3a5aa8", leg="gaiters", kit="light"),
    },
    "german": {
        "cavalry": dict(cloth="#3a5aa8", collar="#ece6d6", shape="czapka", helmet="#1a1a1a", head2="#ece6d6",
                        leg="tall", kit="cavalry"),                                                 # uhlans
        "heavy_cavalry": dict(cloth="#ece6d6", collar="#1e1e22", cuirass="#c8c8c8", shape="crested", helmet="#c8c8c8",
                              head2="#c8a850", leg="tall", kit="cavalry", trousers="#ece6d6", stripe=None),
        "artillery": dict(collar="#1e1e22", shape="ballhelm", kit="artillery"),                      # the ball, not the spike
        "officer": dict(sash="#c8c8c8", braid="#c8c8c8", kit="officer", buttons="#d8d8d0"),
        "guard_infantry": dict(collar="#b02a2a", braid="#ece6d6", shape="pickelhaube_plume", head2="#c8c8c8"),   # the Litzen
    },
    "austrian": {
        "cavalry": dict(cut="dolman", cloth="#3a5aa8", braid="#e8c040", trousers="#a8222a", collar="#e8c040", shape="busby",
                        helmet="#2a2018", head2="#e8c040", leg="tall", kit="cavalry"),               # Hungarian hussars
        "heavy_cavalry": dict(cloth="#ece6d6", collar="#a82a2a", shape="crested", helmet="#1e1e1e", head2="#c8a850",
                              leg="tall", kit="cavalry", trousers="#a8222a"),                        # dragoons
        "artillery": dict(cloth="#6a4a2a", collar="#a82a2a", trousers="#8aa8c8", kit="artillery"),   # the brown gunners
        "officer": dict(sash="#e8c040", braid="#e8c040", kit="officer", leg="tall"),
        "grenzer": dict(cloth="#6a6a62", collar="#2a5a2a", trousers="#6a6a62", shape="corsican", helmet="#1e1e1e",
                        head2="#1e2a1e", kit="light"),                                              # pike-grey jäger
    },
    "italian": {
        "cavalry": dict(collar="#e8e4d8", shape="crested", helmet="#c8c8c8", head2="#1e1e1e", leg="tall", kit="cavalry"),
        "artillery": dict(collar="#e8c040", stripe="#e8c040", kit="artillery"),
        "officer": dict(sash="#3a6ac8", braid="#c8c8c8", kit="officer", leg="tall"),                 # the Savoy blue sash
        "bersaglieri": dict(collar="#a8222a", shape="bersaglieri", helmet="#1e1e1e", head2="#2a3a2a", kit="light",
                            trousers="#262c4a"),
    },
    "spanish": {
        "cavalry": dict(cloth="#3a5aa8", collar="#e8e4d8", shape="crested", helmet="#c8c8c8", head2="#c8a850",
                        leg="tall", kit="cavalry", cut="tunic"),
        "artillery": dict(cut="tunic", collar="#b02a2a", trousers="#2a3048", stripe="#b02a2a", kit="artillery"),
        "officer": dict(cut="frock", sash="#a8222a", braid="#c8a850", kit="officer", leg="tall"),
        "cazadores": dict(cut="tunic", cloth="#2a4a3a", collar="#2a4a3a", trousers="#6a7a8a", helmet="#2a4a3a",
                          head2="#2a4a3a", kit="light"),
    },
    "russian": {
        "cavalry": dict(cloth="#1e2a3a", collar="#c8a838", shape="crested", helmet="#1a1a1a", head2="#c8a850",
                        leg="tall", kit="cavalry"),                                                  # dragoons
        "artillery": dict(collar="#1e1e22", kit="artillery"),
        "officer": dict(cut="frock", sash="#c8c8c8", braid="#c8a850", kit="officer"),
        "cossacks": dict(cut="cherkeska", cloth="#1e1e2a", collar="#c8c8c8", trousers="#1e2a4a", stripe="#a8222a",
                         shape="papakha", helmet="#2a2a2a", head2="#a8222a", leg="tall", kit="cavalry"),
    },
    "swedish": {
        "cavalry": dict(cut="dolman", cloth="#1e2a5a", braid="#e8c040", shape="busby", helmet="#1a1a1a", head2="#e8c040",
                        leg="tall", kit="cavalry"),
        "artillery": dict(collar="#1e1e22", kit="artillery"),
        "officer": dict(sash="#e8c040", braid="#e8c040", kit="officer", leg="tall"),
        "fieldjagers": dict(cloth="#2a3a2a", collar="#e8c040", trousers="#2a3a2a", shape="kepi", helmet="#2a3a2a",
                            head2="#2a3a2a", kit="light"),
    },
    "dutch": {
        "cavalry": dict(cut="dolman", cloth="#1e2440", braid="#e8c040", shape="busby", helmet="#1a1a1a", head2="#b02a2a",
                        leg="tall", kit="cavalry"),
        "artillery": dict(collar="#1e1e22", kit="artillery"),
        "officer": dict(sash="#e87a1a", braid="#c8a850", kit="officer", leg="tall"),                 # the orange sash
        "colonial_infantry": dict(cloth="#262c40", trousers="#e8e4d8", web="#1c1a18", shape="kepi", helmet="#262c40",
                                  head2="#262c40", kit="light"),                                    # the KNIL
    },
    "ottoman": {
        "cavalry": dict(cloth="#1e2440", collar="#a82424", leg="tall", kit="cavalry"),
        "artillery": dict(collar="#1e1e22", kit="artillery"),
        "officer": dict(cut="frock", braid="#c8a850", kit="officer", leg="tall", sash=None),
        "bashi_bazouks": dict(cut="zouave", cloth="#6a2a2a", braid="#c8a040", trousers="#2a3a6a", legs="salvar",
                              sash="#a8322c", shape="sarik", helmet="#e8e0cc", head2="#a82424", leg="gaiters", kit="light"),
    },
    "south_american": {
        "cavalry": dict(cut="shell", collar="#b02a2a", braid="#c8a838", shape="kepi", leg="tall", kit="cavalry"),
        "artillery": dict(collar="#b02a2a", stripe="#b02a2a", kit="artillery"),
        "officer": dict(cut="frock", sash="#e8e4d8", braid="#c8a838", kit="officer", leg="tall"),
        "gauchos": dict(cut="poncho", cloth="#8a2a2a", trousers="#f0ece4", legs="chiripa", collar="#1e1e22", shape="gaucho",
                        helmet="#1e1e1e", head2="#1e1e1e", leg="tall", kit="cavalry"),
    },
    "japanese": {
        "cavalry": dict(collar="#2a6a2a", stripe="#2a6a2a", leg="tall", kit="cavalry", head2="#2a6a2a"),
        "artillery": dict(collar="#e8c040", stripe="#e8c040", kit="artillery", head2="#e8c040"),
        "officer": dict(braid="#c8a838", sash="#c8302a", kit="officer"),
        "kiheitai": dict(cut="tunic", cloth="#1e1e22", trousers="#1e1e22", stripe=None, braid=None, shape="jingasa",
                         helmet="#1e1e1e", head2="#c8302a", leg="cloth", kit="light"),               # the jingasa years
    },
    "chinese": {
        "cavalry": dict(cloth="#2a4a8a", collar="#e8e4d8", disc="#f0ece0", leg="tall", kit="cavalry"),
        "artillery": dict(cloth="#1e1e22", collar="#a82a2a", disc="#f0ece0", kit="artillery"),
        "officer": dict(cut="qing_officer", cloth="#2a3a5a", shape="qing_official", helmet="#e8dcc4", head2="#c8302a",
                        leg="tall", kit="officer"),
        "ever_victorious": dict(cut="tunic", cloth="#2a3a2a", trousers="#2a3a2a", collar="#2a3a2a", shape="turban",
                                helmet="#2a5a2a", head2="#2a5a2a", leg="gaiters", kit=None),          # green turbans
    },
    "indian": {
        "cavalry": dict(cut="kurta", cloth="#1e2a5a", collar="#e8c040", sash="#a8222a", trousers="#e8e4d8", shape="turban",
                        helmet="#1e2a5a", head2="#a8222a", leg="tall", kit="cavalry"),               # the sowar's alkalak
        "artillery": dict(cloth="#1e2440", collar="#b02a2a", kit="artillery"),
        "officer": dict(sash="#a8222a", braid="#e8c040", kit="officer", leg="tall"),
    },
}

GENERIC = []          # dress kinds every army should have; a culture's own DRESS entry wins

FACES = [("#e8b890", "#3a2a1a"), ("#d8a070", "#1e1610"), ("#f0c8a8", "#8a6a3a")]
EAST_ASIAN_FACES = [("#e0b888", "#141010"), ("#d8ac7c", "#141010"), ("#e8c098", "#1e1814")]
NORTH_AFRICAN_FACES = [("#b07850", "#141010"), ("#c08860", "#1e1610"), ("#e0b088", "#3a2a1a")]
SOUTH_ASIAN_FACES = [("#9a6a44", "#141010"), ("#8a5a38", "#141010"), ("#a8764e", "#1e1610")]
LATIN_FACES = [("#c8946a", "#141010"), ("#e0b088", "#3a2a1a"), ("#a8764e", "#141010")]
SOUTH_EU_FACES = [("#dcaa82", "#1e1610"), ("#e4b892", "#2a1e16"), ("#ccA070".lower(), "#141010")]
FACES_FOR = {"japanese": EAST_ASIAN_FACES, "chinese": EAST_ASIAN_FACES, "ottoman": NORTH_AFRICAN_FACES,
             "indian": SOUTH_ASIAN_FACES, "south_american": LATIN_FACES, "spanish": SOUTH_EU_FACES, "italian": SOUTH_EU_FACES}
BEARDS = {"russian": ["full", "moustache", "full"], "ottoman": ["moustache", "full", "moustache"], "british": [None, "chops", "moustache"],
          "german": ["moustache", None, "walrus"], "austrian": ["chops", None, "moustache"], "french": ["imperial", None, "moustache"],
          "indian": ["full", "moustache", "full"], "american": [None, "full", "moustache"]}


def dress_kinds(culture):
    return list(DRESS.get(culture, {})) + [k for k in GENERIC if k not in DRESS.get(culture, {})]


def uniform_for(culture, dress=None):
    u = dict(UNIFORMS[culture])
    if dress:
        u.update(DRESS.get(culture, {}).get(dress, {}))
    return u


def soldier(culture, n, u, dress=None):
    """one man in uniform u"""
    skin, hair = FACES_FOR.get(culture, FACES)[n]
    p = Person(seed_of("soldier", culture, dress, n), skin)
    east = culture in ("japanese", "chinese")
    beard = BEARDS.get(culture, [None] * 3)[n]
    if dress == "officer" and culture in ("british", "austrian", "german", "russian", "french"):
        beard = beard or "moustache"
    style = "queue" if culture == "chinese" else ("short" if not east else "cropped")
    if culture == "japanese" and dress == "kiheitai":
        style = "topknot"
    p.head(hair, style, beard, "#2a1e14", east)
    m, col, web, btn = rgb(u["cloth"]), rgb(u["collar"]), rgb(u["web"]), rgb(u["buttons"])
    braid = rgb(u["braid"]) if u.get("braid") else None
    trousers = u["trousers"]
    cut = u["cut"]

    # ---- the legs
    legs = u.get("legs", "trousers")
    if u.get("kilt"):
        k1, k2, hose = u["kilt"]
        p.legs("kilt", k1, k2, c3=hose, feet="shoes")
    elif legs == "salvar":
        p.legs("salvar", trousers, trousers, feet="shoes")
    elif legs == "chiripa":
        p.legs("chiripa", "#5a2a2a", "#3a1a1a", c3=trousers, feet="boots", fc="#c8a070")
    else:
        p.legs("trousers", trousers, feet="shoes")
        if u.get("stripe"):
            st = rgb(u["stripe"])
            for part in ("rleg", "lleg"):
                for y in range(11):
                    p.s.put(part, "right" if part == "rleg" else "left", 1, y, st)
    leg = u["leg"]
    if leg == "tall":
        p.feet("tall", "#1a1612")
    elif leg == "boots":
        p.feet("boots", "#1e1a16")
    elif leg == "gaiters":
        p.feet("gaiters", "#ece8dc")
    elif leg == "spats":
        p.feet("gaiters", "#f0ece4")
    elif leg == "cloth":
        p.feet("cloth", "#1e1e22")
    else:
        p.feet("shoes", "#1e1a16")

    # ---- the coat
    if cut == "poncho":
        p.shirt("#ece6d6").poncho(u["cloth"], "#1e1e22", "#e8c040", kind="stripes")
    elif cut == "cherkeska":
        p.shirt("#1e1e22").coat("cherkeska", u["cloth"], "#d8d4c4").belt("#1e1e1e", y=8, buckle="#c8c8c8")
    elif cut == "kurta":
        p.tunic(u["cloth"], trim=u["collar"], length=6, fasten="centre", collar="stand", buttons=u["buttons"])
        p.belt(u.get("sash") or "#a8222a", y=7, h=2, kind="sash")
    elif cut == "zouave":                                      # the short braided jacket open over a waistcoat, the sash
        p.shirt(u["cloth"]).vest(u["cloth"], kind="high", button=u["braid"])
        p.s.tpl("body", "front", ["CBC..CBC", "CBC..CBC", "CBBBBBBC", "CB....BC", "CBC..CBC", "CBBBBBBC"],
                {"C": m, "B": braid or btn})
        p.waist_down(trousers, y=7)
        p.belt(u.get("sash") or "#3a5aa8", y=7, h=2, kind="sash")
    elif cut == "qing" or cut == "qing_officer":               # the brave's tunic over trousers, the character disc
        p.tunic(u["cloth"], trim=u["collar"], length=3 if cut == "qing" else 11, fasten="diagonal" if cut != "qing" else "none",
                collar="round", hem=u["collar"])
        if cut == "qing_officer":
            p.robe_legs(u["cloth"], kind="changshan", feet="tall", fc="#141414")
            p.coat("magua", "#141418", "#1e1e22", button="#c8a040").rank_badge("#c8a040", "#2a4a8a")
        else:
            d = rgb(u.get("disc") or "#f0ece0")
            glyph = rgb("#1e1e1e")
            for face in ("front", "back"):
                p.s.tpl("body", face, ["", "", "..dddd..", ".ddggdd.", ".dgddgd.", ".ddggdd.", "..dddd.."], {"d": d, "g": glyph})
            p.belt("#1e2440", y=8, h=1, kind="sash")
    else:
        p.shirt(u["cloth"])
        if cut == "capote":                                    # the greatcoat, its skirts buttoned back over the thighs
            p.s.tpl("body", "front", ["cCCCCCCc", "CCBccBCC", "CCCccCCC", "CCBccBCC", "CCCccCCC", "CCBccBCC", "CCCccCCC",
                                      "CCCccCCC", "CCCccCCC", "CCCccCCC", "CCC..CCC"], {"C": m, "c": shade(m, 0.85), "B": btn})
            p.coat_skirt(m, length=6, open_front=True)
        elif cut == "frock":                                   # the officer's double-breasted frock
            p.s.tpl("body", "front", ["CCCLLCCC", "CBCccCBC", "CCCccCCC", "CBCccCBC", "CCCccCCC", "CBCccCBC", "CCCccCCC",
                                      "CBCccCBC"], {"C": m, "c": shade(m, 0.85), "B": btn, "L": col})
            p.coat_skirt(m, length=6, open_front=True)
        elif cut == "sack":                                    # the American fatigue blouse: four buttons, loose
            p.s.tpl("body", "front", ["..L..L..", "....B...", "...c....", "....B...", "...c....", "....B...", "...c....",
                                      "....B...", "...c...."], {"B": btn, "c": shade(m, 0.85), "L": shade(m, 0.8)})
            p.coat_skirt(m, length=2, open_front=True)
        elif cut == "shell":                                   # the shell jacket, trimmed, cut at the waist
            p.s.tpl("body", "front", ["LLLLLLLL", "L...B..L", "....c...", "....B...", "....c...", "....B...", "....c...",
                                      "LLLLLLLL"], {"B": btn, "c": shade(m, 0.85), "L": braid or col})
            p.waist_down(trousers, y=8)
        elif cut == "dolman":                                  # the hussar's dolman, braided across the chest
            br = braid or rgb("#e8c040")
            p.s.tpl("body", "front", ["LLLLLLLL", ".bbBBbb.", "........", ".bbBBbb.", "........", ".bbBBbb.", "........",
                                      ".bbBBbb.", "LLLLLLLL"], {"b": br, "B": btn, "L": col})
            p.waist_down(trousers, y=9)
            p.belt(rgb("#c8a040"), y=8, kind="sash", c2="#a8222a")
        elif cut == "doublet":                                 # the Highland doublet with its gauntlet cuffs and flaps
            p.s.tpl("body", "front", ["LLLLLLLL", "...cB...", "...c....", "...cB...", "...c....", "...cB...", "...c....",
                                      "...cB...", "LwwwwwwL", "Cw....wC"], {"B": btn, "c": shade(m, 0.85), "L": col,
                                                                            "w": rgb("#e8e4d8"), "C": m})
        else:                                                  # the tunic: a standing collar, a row of buttons, skirts
            p.s.tpl("body", "front", ["LLLLLLLL", "....B...", "...c....", "....B...", "...c....", "....B...", "...c....",
                                      "....B...", "...c....", "....B..."], {"B": btn, "c": shade(m, 0.85), "L": col})
            p.coat_skirt(m, length=2, open_front=True)
            if braid:                                          # the Litzen or braid on the collar and the front
                p.s.tpl("body", "front", [".bb..bb."], {"b": braid})
        if cut not in ("dolman",):
            p.s.paint("body", lambda f, x, y, w, h: col if y == 0 else None, only=("back", "left", "right"))
        # the cuffs in the facing colour
        p.arm_trim(col, ys=(8, 9))
        if cut in ("tunic", "frock", "coatee", "doublet") and u.get("kit") != "officer":
            # shoulder straps
            for part in ("rarm", "larm"):
                for x in range(4):
                    p.s.put(part, "top", x, 1, col)
    if u.get("cuirass"):                                       # the steel cuirass over the tunic
        c = rgb(u["cuirass"])
        p.s.paint("body", lambda f, x, y, w, h: (shade(c, 1.15) if f == "front" and x in (3, 4) and y < 7 else c) if y <= 7 and f in ("front", "back") else None, overlay=True)
    if u.get("sash") and cut not in ("zouave", "kurta"):       # the officer's sash round the waist
        p.belt(u["sash"], y=7, h=2, kind="sash")
    elif cut not in ("poncho", "zouave", "kurta", "dolman", "cherkeska", "qing", "qing_officer"):
        p.belt(web, y=7, buckle="#b0a070")
    if u.get("kit") == "officer" and braid:                    # the officer's shoulder boards or epaulettes
        for part in ("rarm", "larm"):
            for x in range(4):
                for y in range(4):
                    p.s.put(part, "top", x, y, braid)
            for x in range(4):
                p.s.put(part, "right" if part == "rarm" else "left", x, 0, braid)
    return p


def main():
    os.makedirs(OUT, exist_ok=True)
    n_out = 0
    for culture in UNIFORMS:
        for n in range(3):
            soldier(culture, n, uniform_for(culture), None).save(os.path.join(OUT, f"{culture}_{n}.png"))
            n_out += 1
        for dress in dress_kinds(culture):
            u = uniform_for(culture, dress)
            for n in range(3):
                soldier(culture, n, u, dress).save(os.path.join(OUT, f"{culture}_{dress}_{n}.png"))
                n_out += 1
    print("soldier skins:", n_out)


if __name__ == "__main__":
    main()
