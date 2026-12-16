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

# The look of 1836 (docs/TECH_TREE.md, "Line uniform"): tailcoats (coatees) with crossed belts, shakos, light trousers; the
# fields that differ from the look above. "infantry" is the line; the other keys are the dresses. Files go to 1836/.
WHITE, BUFF = "#eeeae0", "#e8dcc0"
E1836 = {
    "british": {
        "infantry": dict(cut="coatee", trousers="#7a7e8a", stripe=None, cross=WHITE, web=WHITE, lace=WHITE, shape="bell_shako", helmet="#16161a", head2="#f0ece0"),
        "cavalry": dict(shape="bell_shako", helmet="#16161a", head2="#f0ece0"),
        "heavy_cavalry": dict(cut="coatee", shape="crested_roman", helmet="#c8a040", head2="#1a1410", lace="#e8c040"),
        "artillery": dict(cut="coatee", cross=WHITE, lace="#e8c040", shape="bell_shako", helmet="#16161a", head2="#f0ece0", trousers="#7a7e8a", stripe="#b0222a"),
        "officer": dict(cut="coatee", trousers="#7a7e8a", stripe=None, lace="#e8c040", shape="bell_shako", helmet="#16161a", head2="#f0ece0"),
        "highlanders": dict(cut="coatee_kilt", cross=WHITE, lace=WHITE)},
    "american": {
        "infantry": dict(cut="coatee", trousers="#a8b4c0", cross=WHITE, web=WHITE, lace=WHITE, collar=WHITE, shape="bell_shako", helmet="#16161a", head2=WHITE),
        "cavalry": dict(cut="coatee", collar="#e8c040", lace="#e8c040", trousers="#a8b4c0", shape="bell_shako", helmet="#16161a", head2="#e87a3a"),
        "artillery": dict(cut="coatee", collar="#b02a2a", lace="#e8c040", trousers="#a8b4c0", cross=WHITE, shape="bell_shako", helmet="#16161a", head2="#b02a2a"),
        "officer": dict(cut="coatee", trousers="#a8b4c0", stripe=WHITE, lace="#d8d8d0", shape="chapeau", helmet="#16161a", head2=WHITE),
        "sharpshooters": dict(cut="coatee", cloth="#5a6a7a", trousers="#5a6a7a", collar="#1e1e1e", lace="#1e1e1e", shape="bell_shako", helmet="#16161a", head2="#2a4a2a")},
    "french": {
        "infantry": dict(cut="coatee", cross=WHITE, web=WHITE, shape="bell_shako", helmet="#16161a", head2="#b02a2a", leg="spats", epaulette=WHITE),
        "cavalry": dict(shape="bell_shako", helmet="#6a8ab8", head2="#16161a"),
        "heavy_cavalry": dict(shape="crested_roman", helmet="#c8c8c8", head2="#16120e", trousers="#b02a2a", stripe="#23284a"),
        "artillery": dict(cut="coatee", epaulette="#b02a2a", shape="bell_shako", helmet="#16161a", head2="#b02a2a", cross=WHITE),
        "officer": dict(cut="coatee", epaulette="#e8c040", trousers="#b02a2a", stripe=None, shape="bell_shako", helmet="#16161a", head2="#e8c040"),
        "zouaves": {}},
    "german": {
        "infantry": dict(cut="coatee", trousers="#8a8e96", stripe=None, cross=WHITE, web=WHITE, shape="tall_shako", helmet="#16161a", head2="#e8e8e0"),
        "cavalry": dict(cut="coatee", cloth="#23305a", collar="#b02a2a", plastron="#b02a2a"),
        "heavy_cavalry": dict(shape="crested_roman", helmet="#1a1a1a", head2="#16120e", trousers="#8a8e96"),
        "artillery": dict(cut="coatee", trousers="#8a8e96", cross=WHITE, shape="tall_shako", helmet="#16161a", head2="#c8a040", stripe=None),
        "officer": dict(cut="coatee", trousers="#8a8e96", stripe="#b02a2a", shape="tall_shako", helmet="#16161a", head2="#e8e8e0", epaulette="#c8c8c8"),
        "guard_infantry": dict(cut="coatee", trousers="#f0ece4", stripe=None, cross=WHITE, lace=WHITE, shape="plume_shako", helmet="#16161a", head2=WHITE)},
    "austrian": {
        "infantry": dict(cut="coatee", cloth="#efeade", cross=WHITE, web=WHITE, shape="tall_shako", helmet="#16161a", head2="#e8c040"),
        "cavalry": dict(shape="tall_shako", helmet="#a8222a", head2="#e8c040"),
        "heavy_cavalry": dict(cut="coatee", shape="crested_roman", helmet="#16161a", head2="#c8a040"),
        "artillery": dict(cut="coatee", cross=WHITE, shape="corsican", helmet="#1e1e1e", head2="#e8c040"),
        "officer": dict(cut="coatee", cloth="#efeade", shape="tall_shako", helmet="#16161a", head2="#e8c040"),
        "grenzer": dict(cut="coatee", cloth="#6a4a2e", trousers="#8aa8c8", cross="#1c1a18", shape="tall_shako", helmet="#16161a", head2="#e8c040")},
    "italian": {                                                                             # Piedmont-Sardinia
        "infantry": dict(cut="coatee", cross=WHITE, web=WHITE, shape="bell_shako", helmet="#16161a", head2="#3a6ac8", trousers="#8a94a4"),
        "cavalry": dict(cut="coatee", shape="crested_roman", helmet="#c8c8c8", head2="#16120e"),
        "artillery": dict(cut="coatee", cross=WHITE, shape="bell_shako", helmet="#16161a", head2="#e8c040"),
        "officer": dict(cut="coatee", shape="bell_shako", helmet="#16161a", head2="#3a6ac8", epaulette="#c8c8c8"),
        "bersaglieri": dict(cut="coatee")},                                                   # raised 1836, the hat from the first day
    "spanish": {
        "infantry": dict(cut="coatee", cloth="#23305a", cross=WHITE, web=WHITE, trousers="#8a8e96", shape="bell_shako", helmet="#16161a", head2="#c8302a", epaulette="#b02a2a", leg="shoes"),
        "cavalry": dict(cut="coatee", cloth="#c8a838", collar="#b02a2a", trousers="#3a5aa8", shape="crested_roman", helmet="#c8a040", head2="#16120e"),
        "artillery": dict(cut="coatee", cross=WHITE, shape="bell_shako", helmet="#16161a", head2="#b02a2a"),
        "officer": dict(cut="coatee", trousers="#8a8e96", epaulette="#e8c040", shape="bell_shako", helmet="#16161a", head2="#e8c040"),
        "cazadores": dict(cut="coatee", trousers="#8a8e96", cross="#1c1a18", shape="bell_shako", helmet="#16161a", head2="#2a6a2a")},
    "russian": {
        "infantry": dict(cut="coatee", cloth="#24382a", trousers="#f0ece4", cross=WHITE, web=WHITE, shape="tall_shako", helmet="#16161a", head2="#c8a040"),
        "cavalry": dict(cut="coatee", cloth="#24382a", collar="#b02a2a", shape="tall_shako", helmet="#16161a", head2="#e8e4d8", trousers="#8a8e96"),
        "artillery": dict(cut="coatee", cloth="#24382a", trousers="#f0ece4", cross=WHITE, shape="tall_shako", helmet="#16161a", head2="#b02a2a"),
        "officer": dict(cut="coatee", cloth="#24382a", trousers="#24382a", epaulette="#e8c040", shape="chapeau", helmet="#16161a", head2="#e8e4d8"),
        "cossacks": {}},
    "swedish": {
        "infantry": dict(cut="coatee", cloth="#23305a", trousers="#23305a", cross=WHITE, web=WHITE, shape="tall_shako", helmet="#16161a", head2="#e8c040"),
        "cavalry": dict(shape="tall_shako", helmet="#16161a", head2="#e8e4d8"),
        "artillery": dict(cut="coatee", cross=WHITE, shape="tall_shako", helmet="#16161a", head2="#e8c040"),
        "officer": dict(cut="coatee", cloth="#23305a", epaulette="#e8c040", shape="tall_shako", helmet="#16161a", head2="#e8c040"),
        "fieldjagers": dict(cut="coatee", cross="#1c1a18", shape="tall_shako", helmet="#16161a", head2="#2a6a2a")},
    "dutch": {
        "infantry": dict(cut="coatee", cloth="#23305a", trousers="#8a8e96", cross=WHITE, web=WHITE, shape="bell_shako", helmet="#16161a", head2="#e87a1a"),
        "cavalry": dict(shape="bell_shako", helmet="#16161a", head2="#e87a1a"),
        "artillery": dict(cut="coatee", trousers="#8a8e96", cross=WHITE, shape="bell_shako", helmet="#16161a", head2="#b02a2a"),
        "officer": dict(cut="coatee", trousers="#8a8e96", epaulette="#e8c040", shape="bell_shako", helmet="#16161a", head2="#e87a1a"),
        "colonial_infantry": dict(cut="coatee", cross=WHITE, shape="bell_shako", helmet="#16161a", head2="#e87a1a")},
    "ottoman": {                                                          # Mahmud II's new army: the fez with its blue tassel
        "infantry": dict(cut="shell", trousers="#e8e4d8", cross=WHITE, web=WHITE, braid="#b02a2a", head2="#1e2a6a", leg="shoes"),
        "cavalry": dict(cut="dolman", braid="#e8c040", trousers="#b02a2a", head2="#1e2a6a"),
        "artillery": dict(cut="shell", cross=WHITE, braid="#e8c040", head2="#1e2a6a"),
        "officer": dict(cut="shell", braid="#e8c040", epaulette="#e8c040", trousers="#e8e4d8", head2="#1e2a6a"),
        "bashi_bazouks": {}},
    "south_american": {
        "infantry": dict(cut="coatee", cross=WHITE, web=WHITE, shape="bell_shako", helmet="#16161a", head2="#c8a838", leg="cloth"),
        "cavalry": dict(cut="coatee", collar="#b02a2a", cloth="#2a3a6a", shape="crested_roman", helmet="#c8a040", head2="#16120e", trousers="#8a8e96"),  # the Granaderos
        "artillery": dict(cut="coatee", cross=WHITE, shape="bell_shako", helmet="#16161a", head2="#b02a2a"),
        "officer": dict(cut="coatee", epaulette="#e8c040", shape="chapeau", helmet="#16161a", head2="#e8c040"),
        "gauchos": {}},
    "japanese": {                                                         # the shogunate's foot: jingasa, short coat, no Western dress
        "infantry": dict(cut="happi", cloth="#23305a", trousers="#5a5a5e", collar="#e8e4d8", braid=None, stripe=None, shape="jingasa", helmet="#1a1a1a", head2="#c8a040", leg="cloth", web="#1c1a18", kit="foot", sash="#5a4a32", disc=None),
        "cavalry": dict(cut="happi", cloth="#1e1e22", trousers="#3a3a5a", collar="#c8a040", shape="jingasa", helmet="#1a1a1a", head2="#c8302a", leg="cloth", sash="#e8e4d8", stripe=None, braid=None),
        "artillery": dict(cut="happi", cloth="#5a3a2a", trousers="#3a3a3e", collar="#e8e4d8", shape="jingasa", helmet="#1a1a1a", head2="#e8e4d8", leg="cloth", sash="#23305a", stripe=None, braid=None, kit="foot"),
        "officer": dict(cut="happi", cloth="#8a2a2a", trousers="#8a8e96", collar="#1e1e22", shape="jingasa", helmet="#1a1a1a", head2="#e8c040", leg="cloth", sash="#e8e4d8", stripe=None, braid=None),
        "kiheitai": dict(cut="happi", collar="#e8e4d8", sash="#e8e4d8")},
    "chinese": {"infantry": {}, "cavalry": {}, "artillery": {}, "officer": {},
                "ever_victorious": dict(cut="qing", cloth="#2a5a2a", collar="#e8c040", trousers="#1e2440", disc="#f0ece0", leg="cloth")},   # the Green Standard
}


# The looks of 1914 ("Khaki and field grey") and 1916 ("Trench dress"). A row: cloth, trousers, web, leg, headgear and its two
# colours; then what the dresses change. Every old ornament is taken off first (PLAIN).
PLAIN = dict(stripe=None, braid=None, sash=None, cuirass=None, kilt=None, legs="trousers", lace=None, cross=None, epaulette=None, disc=None,
             plastron=None, cut="service", kit="rifle", gas=None, gaiter=None)


def field(cloth, trousers, collar, web, leg, shape, helmet, head2, dresses=None, **line):
    """an army's field dress: its line, cavalry, gunners and officers in the same cloth, and the units that differ"""
    base = dict(PLAIN, cloth=cloth, trousers=trousers, collar=collar, web=web, leg=leg, shape=shape, helmet=helmet, head2=head2, buttons=shade_hex(cloth, 0.7), **line)
    d = dresses or {}
    out = {"infantry": base, "cavalry": dict(base, leg="tall", kit="trooper", cut="service"), "artillery": dict(base, kit="gunner", cut="service"),
           "officer": dict(base, leg="tall", kit="field_officer", cut="service", web="#6a4426", buttons="#c8a850")}
    for k, v in d.items():
        out[k] = None if v is None else dict(out.get(k, base), **v)
    return {k: v for k, v in out.items() if v}


def shade_hex(c, f):
    return "#%02x%02x%02x" % tuple(int(v) for v in shade(rgb(c), f)[:3])


KHAKI, OD, FELDGRAU, HORIZON, PIKE, VERDE = "#7c6d48", "#77683f", "#6f7666", "#8fa5b8", "#8b99a8", "#7b826e"
TARTAN = ("#1e3a2a", "#22264a", "#7c6d48")
E1914 = {
    "british": field(KHAKI, KHAKI, KHAKI, "#a2956a", "puttees", "service_cap", KHAKI, "#c8a040", {
        "heavy_cavalry": dict(leg="tall", kit="trooper"),
        "highlanders": dict(kilt=TARTAN, leg="spats", gaiter=KHAKI, shape="glengarry", helmet="#1e2438", head2="#b02a2a")}),
    "american": field(OD, OD, OD, "#93865a", "gaiters", "campaign_hat", "#8a7a50", "#3a6ab0", {
        "cavalry": dict(head2="#e8c040"), "artillery": dict(head2="#b02a2a"), "officer": dict(head2="#c8a040"),
        "sharpshooters": dict(cloth="#6a6a42", trousers="#6a6a42", collar="#6a6a42")}, gaiter="#93865a"),
    "french": field("#3d4a70", "#a8322c", "#a8322c", "#1c1a18", "boots", "kepi", "#44548a", "#44548a", {          # the blue and red of August 1914
        "cavalry": dict(cut="service", cloth="#7e9cc4", collar="#e8c040"),
        "heavy_cavalry": dict(cut="tunic", cuirass="#b8b8b4", shape="crested", helmet="#8c8258", head2="#1e1a16", leg="tall", kit="trooper"),   # the covered helmet
        "artillery": dict(cloth="#2c3654", trousers="#2c3654", stripe="#a8322c"),
        "officer": dict(cloth="#2c3654", helmet="#a8322c", head2="#23284a", braid="#c8a850"),
        "zouaves": dict(cut="zouave", cloth="#23284a", braid="#b02a2a", trousers="#e8e4d8", legs="salvar", sash="#3a5aa8", shape="chechia", helmet="#b02a2a", head2="#3a5aa8", leg="puttees")},
        cut="capote"),
    "german": field(FELDGRAU, FELDGRAU, "#a83a30", "#5a3c24", "boots", "pickelhaube", "#87815a", "#87815a", {     # the spiked helmet under its cloth cover
        "cavalry": dict(shape="czapka", plastron=None, collar="#d8d4c4"),
        "heavy_cavalry": dict(shape="pickelhaube", leg="tall", kit="trooper", collar="#e8e4d8"),
        "artillery": dict(shape="ballhelm", collar="#1e1e22"),
        "officer": dict(shape="service_cap", helmet=FELDGRAU, head2="#a83a30", braid="#c8c8c8"),
        "guard_infantry": dict(braid="#e8e4d8")}),
    "austrian": field(PIKE, PIKE, "#5a7a4a", "#5a3c24", "puttees", "field_cap", PIKE, "#c8a040", {
        "cavalry": dict(cloth="#3a5aa8", collar="#e8c040", trousers="#a8322c", helmet="#a8322c", head2="#e8c040"),       # still in blue and red in 1914
        "heavy_cavalry": dict(cloth="#8aa0c0", trousers="#a8322c", shape="crested", helmet="#8a8a86", head2="#8a8a86", leg="tall", kit="trooper"),
        "artillery": dict(collar="#a8322c"), "officer": dict(braid="#e8c040"),
        "grenzer": dict(collar="#3a7a3a", head2="#1e2a1e", shape="alpine")}),
    "italian": field(VERDE, VERDE, "#a8322c", "#7c806c", "puttees", "kepi", VERDE, VERDE, {
        "cavalry": dict(collar="#e8e4d8"), "artillery": dict(collar="#e8c040"), "officer": dict(),
        "bersaglieri": dict(shape="bersaglieri", helmet=VERDE, head2="#1a241a", collar="#a8222a")}),
    "spanish": field("#93845a", "#93845a", "#a8322c", "#5a3c24", "puttees", "kepi", "#93845a", "#a8322c", {
        "cavalry": dict(collar="#e8e4d8"), "cazadores": dict(collar="#2a6a3a", head2="#2a6a3a")}),
    "russian": field("#8d875e", "#8d875e", "#8d875e", "#5a3c24", "boots", "cap", "#8d875e", "#8d875e", {          # the gymnastyorka
        "cossacks": dict(cloth="#8d875e", trousers="#2a3a5a", stripe="#a8222a", shape="papakha", helmet="#2a2622", head2="#a8222a", leg="tall", kit="trooper"),
        "officer": dict(braid="#c8a850")}, roll=True),
    "swedish": field("#8a8f90", "#8a8f90", "#3a4a78", "#6a4426", "puttees", "tricorne", "#8a8f90", "#3a4a78", {
        "fieldjagers": dict(collar="#3a6a3a", head2="#3a6a3a")}),
    "dutch": field("#7d8a80", "#7d8a80", "#a8322c", "#5a3c24", "puttees", "kepi", "#7d8a80", "#e87a1a", {
        "colonial_infantry": dict(cloth="#7a8a70", trousers="#7a8a70", collar="#7a8a70", shape="campaign_hat", helmet="#c8b47a", head2="#7a8a70")}),
    "ottoman": field("#8a7a4e", "#8a7a4e", "#8a7a4e", "#5a3c24", "puttees", "kabalak", "#8a7a4e", "#8a7a4e", {
        "officer": dict(shape="papakha", helmet="#2a2622", head2="#8a7a4e"),
        "bashi_bazouks": dict(shape="sarik", helmet="#b8a878", head2="#a82424", sash="#a8322c")}),
    "south_american": field("#7c7a54", "#7c7a54", "#b02a2a", "#5a3c24", "gaiters", "service_cap", "#7c7a54", "#b02a2a", {"gauchos": None}, gaiter="#6a4a2e"),
    "japanese": field("#8f7a48", "#8f7a48", "#a8322c", "#6a4426", "puttees", "cap", "#8f7a48", "#b02a2a", {
        "cavalry": dict(collar="#3a7a3a"), "artillery": dict(collar="#e8c040"), "kiheitai": dict(sash="#e8e4d8")}),
    "chinese": field("#6c7a88", "#6c7a88", "#b02a2a", "#5a3c24", "puttees", "service_cap", "#6c7a88", "#e8c040", {
        "artillery": dict(collar="#e8c040"), "ever_victorious": dict(collar="#e8e4d8", shape="field_cap")}),
}
# the steel helmet, the gas mask always carried ("chest": the British satchel on the breast, "tin": the German can, "bag": a haversack)
E1916 = {
    "british": field(KHAKI, KHAKI, KHAKI, "#a2956a", "puttees", "brodie", "#5e5a3c", "#5e5a3c", {
        "heavy_cavalry": dict(leg="tall", kit="trooper"), "officer": dict(cut="greatcoat", cloth="#8d7e56", collar="#8d7e56"),       # the trench coat
        "highlanders": dict(kilt=(KHAKI, "#6a5c3c", "#7c6d48"), leg="spats", gaiter=KHAKI)}, gas="chest"),
    "american": field(OD, OD, OD, "#93865a", "puttees", "brodie", "#55583a", "#55583a", {
        "officer": dict(cut="greatcoat"), "sharpshooters": dict(shape="campaign_hat", helmet="#8a7a50", head2="#2a4a2a")}, gas="chest"),
    "french": field(HORIZON, HORIZON, HORIZON, "#6a4426", "puttees", "adrian", "#748ca2", "#748ca2", {
        "heavy_cavalry": dict(leg="tall", kit="trooper"), "officer": dict(cut="service", shape="kepi", helmet=HORIZON, head2=HORIZON, braid="#c8a850"),
        "zouaves": dict(cut="service", cloth="#94814e", collar="#94814e", trousers="#94814e", legs="salvar", sash="#3a5aa8", helmet="#7c6c42")},    # in mustard khaki
        cut="capote", gas="bag"),
    "german": field("#687061", "#60655c", "#687061", "#4a3222", "boots", "stahlhelm", "#565e4e", "#565e4e", {
        "heavy_cavalry": dict(leg="tall", kit="trooper"), "officer": dict(shape="service_cap", helmet="#687061", head2="#3a4a3a", cut="greatcoat", cloth="#7a8076"),
        "guard_infantry": dict(leg="puttees", braid="#c8c4b0", kit="storm", helmet="#5a5a3c")}, gas="tin"),                                       # storm troops
    "austrian": field("#78795a", "#78795a", "#78795a", "#5a3c24", "puttees", "stahlhelm", "#6a5c3e", "#6a5c3e", {
        "heavy_cavalry": dict(leg="tall", kit="trooper"), "officer": dict(shape="field_cap", helmet="#78795a", head2="#e8c040"),
        "grenzer": dict(shape="alpine", helmet="#78795a", head2="#1e2a1e")}, gas="tin"),
    "italian": field(VERDE, VERDE, VERDE, "#7c806c", "puttees", "adrian_plain", "#6a7260", "#6a7260", {
        "officer": dict(shape="kepi", helmet=VERDE, head2=VERDE), "bersaglieri": dict(shape="adrian_plume", head2="#1a241a", collar="#a8222a")}, gas="bag"),
    "spanish": field("#93845a", "#93845a", "#93845a", "#5a3c24", "puttees", "adrian_plain", "#7a6e4a", "#7a6e4a", {
        "officer": dict(shape="kepi", helmet="#93845a", head2="#a8322c"), "cazadores": dict(collar="#2a6a3a")}, gas="bag"),
    "russian": field("#857c62", "#8d875e", "#857c62", "#5a3c24", "boots", "adrian", "#767048", "#767048", {
        "officer": dict(cut="service", cloth="#8d875e", shape="cap", helmet="#8d875e", head2="#8d875e", braid="#c8a850"),
        "cossacks": dict(cut="service", cloth="#8d875e", trousers="#2a3a5a", stripe="#a8222a", shape="papakha", helmet="#2a2622", head2="#a8222a", leg="tall", kit="trooper")},
        cut="greatcoat", gas="tin"),
    "swedish": field("#8a8f90", "#8a8f90", "#8a8f90", "#6a4426", "puttees", "round_helm", "#6e7474", "#6e7474", {
        "officer": dict(shape="tricorne", helmet="#8a8f90", head2="#3a4a78"), "fieldjagers": dict(collar="#3a6a3a")}, gas="bag"),
    "dutch": field("#7d8a80", "#7d8a80", "#7d8a80", "#5a3c24", "puttees", "round_helm", "#66746a", "#e87a1a", {
        "officer": dict(shape="kepi", helmet="#7d8a80", head2="#e87a1a"),
        "colonial_infantry": dict(cloth="#7a8a70", trousers="#7a8a70", collar="#7a8a70", shape="campaign_hat", helmet="#c8b47a", head2="#7a8a70")}, gas="bag"),
    "ottoman": field("#8a7a4e", "#8a7a4e", "#8a7a4e", "#5a3c24", "puttees", "kabalak", "#8a7a4e", "#8a7a4e", {
        "officer": dict(shape="papakha", helmet="#2a2622", head2="#8a7a4e"),
        "artillery": dict(shape="stahlhelm", helmet="#7a6e4a", head2="#7a6e4a"),
        "bashi_bazouks": dict(shape="sarik", helmet="#b8a878", head2="#a82424", sash="#a8322c")}, gas="tin"),
    "south_american": field("#7c7a54", "#7c7a54", "#7c7a54", "#5a3c24", "puttees", "adrian_plain", "#66643f", "#66643f", {
        "officer": dict(shape="service_cap", helmet="#7c7a54", head2="#b02a2a"), "gauchos": None}, gas="bag"),
    "japanese": field("#8f7a48", "#8f7a48", "#8f7a48", "#6a4426", "puttees", "adrian_star", "#75683e", "#c8a040", {
        "officer": dict(shape="cap", helmet="#8f7a48", head2="#b02a2a"), "kiheitai": dict(sash="#e8e4d8")}, gas="bag"),
    "chinese": field("#6c7a88", "#6c7a88", "#6c7a88", "#5a3c24", "puttees", "adrian_plain", "#5c6a78", "#5c6a78", {
        "officer": dict(shape="service_cap", helmet="#6c7a88", head2="#e8c040"), "ever_victorious": dict(collar="#e8e4d8")}, gas="bag"),
}
# India is native peoples, not a playable culture: it gets no uniforms here (docs/TECH_TREE.md)
assert not any("indian" in e for e in (E1836, E1914, E1916))
ERAS = {"1836": E1836, "1914": E1914, "1916": E1916}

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


def uniform_for(culture, dress=None, era=None):
    """the uniform of a dress (None: the line); era None: 1850s-1880s, else one of ERAS laid over it"""
    u = dict(UNIFORMS[culture])
    old = ERAS.get(era, {}).get(culture, {})
    if era and not dress:
        u.update(old.get("infantry", {}))
    if dress:
        u.update(DRESS.get(culture, {}).get(dress, {}))
        u.update(old.get(dress, {}))
    return u


def soldier(culture, n, u, dress=None):
    """one man in uniform u"""
    skin, hair = FACES_FOR.get(culture, FACES)[n]
    p = Person(seed_of("soldier", culture, dress, n), skin)
    east = culture in ("japanese", "chinese")
    beard = BEARDS.get(culture, [None] * 3)[n]
    if dress == "officer" and culture in ("british", "austrian", "german", "russian", "french"):
        beard = beard or "moustache"
    modern = u.get("kit") in ("rifle", "trooper", "gunner", "field_officer", "storm")
    if modern:                                                 # 1914 on: shaven to fit the gas mask, a moustache here and there
        if beard in ("chops", "full", "imperial") and not (culture == "russian" and not u.get("gas") or dress == "cossacks"):
            beard = "moustache" if n % 2 == 0 else None
    style = "queue" if culture == "chinese" and not modern else ("short" if not east else "cropped")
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
    elif leg == "puttees":                                     # cloth wound from the ankle to the knee
        p.feet("boots", "#3a281c")
        wrap = shade(rgb(trousers if legs != "salvar" else u["cloth"]), 0.9)
        for part in ("rleg", "lleg"):
            p.s.paint(part, lambda f, x, y, w, h: (shade(wrap, 0.82) if y % 2 else wrap) if 5 <= y <= 9 and f not in ("top", "bottom") else None)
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
        elif cut == "service":                                 # the field tunic: breast and skirt pockets, dull buttons
            p.s.tpl("body", "front", ["LLLLLLLL", "...cB...", "CffccffC", "CppcBppC", "Cppc.ppC", "...cB...", "...c....", "...cB...",
                                      "CffccffC", "CppcBppC", "CppccppC"],
                    {"B": btn, "c": shade(m, 0.85), "L": col, "C": m, "f": shade(m, 0.74), "p": shade(m, 1.08)})
            p.coat_skirt(m, length=2, open_front=True)
            if braid:
                p.s.tpl("body", "front", [".bb..bb."], {"b": braid})
        elif cut == "greatcoat":                               # to the knee, two rows of buttons, a broad collar
            p.s.tpl("body", "front", ["LLLccLLL", "CLLccLLC", "CBCccCBC", "CCCcCCCC", "CBCcCCBC", "CCCcCCCC", "CBCcCCBC", "CCCcCCCC",
                                      "CCCcCCCC", "CCCcCCCC", "CCCcCCCC"], {"C": m, "c": shade(m, 0.8), "B": btn, "L": shade(m, 1.1)})
            p.coat_skirt(m, length=8, open_front=True)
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
        elif cut in ("coatee", "coatee_kilt"):                 # the tailcoat: cut square at the waist, the tails behind
            lace = rgb(u["lace"]) if u.get("lace") else None
            p.s.tpl("body", "front", ["LLLLLLLL", "...cB...", "...c....", "...cB...", "...c....", "...cB...", "...c....",
                                      "...cB..."], {"B": btn, "c": shade(m, 0.85), "L": col})
            if lace:                                           # the loops of lace across the chest
                p.s.tpl("body", "front", ["", "..aaaa..", "", "..aaaa..", "", "..aaaa..", "", "..aaaa.."], {"a": lace})
                p.s.tpl("body", "front", ["", "....B...", "", "....B...", "", "....B...", "", "....B..."], {"B": btn})
            if u.get("plastron"):                              # the uhlan's coloured breast
                p.s.tpl("body", "front", ["", "BLLLLLLB", ".LLLLLL.", "BLLLLLLB", ".LLLLLL.", ".BLLLLB.", "..LLLL.."], {"L": rgb(u["plastron"]), "B": btn})
            if cut == "coatee":
                p.waist_down(trousers, y=8)
            # the tails, turned back in the facing colour, over the seat and the backs of the thighs
            tail = {"C": m, "L": col, "B": btn}
            p.s.tpl("body", "back", ["", "", "", "", "", "", "", "", "CCBCCBCC", "CCCCCCCC", "CCCCCCCC", "LCCLLCCL"], tail)
            if cut == "coatee":
                for part, rows in (("rleg", ["LCCL", "LCCL", "LCC.", "LC..", "LL.."]), ("lleg", ["LCCL", "LCCL", ".CCL", "..CL", "..LL"])):
                    p.s.tpl(part, "back", rows, tail, overlay=True)
        elif cut == "happi":                                   # the Japanese foot soldier's short crossed coat
            p.s.tpl("body", "front", ["CLLssLLC", "CCLssLCC", "CCCLLCCC", "CCCCLCCC", "CCCCCLCC", "CCCCCCLC", "CCCCCCCC", "CCCCCCCC",
                                      "CCCCCCCC", "CCCCCCCC", "LLLLLLLL"], {"C": m, "L": col, "s": rgb(skin)})
            p.coat_skirt(m, length=2, open_front=True)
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
        if cut in ("tunic", "frock", "coatee", "coatee_kilt", "doublet") and u.get("kit") != "officer":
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
    if u.get("epaulette"):                                     # fringed epaulettes
        e = rgb(u["epaulette"])
        for part in ("rarm", "larm"):
            side = "right" if part == "rarm" else "left"
            for x in range(4):
                for y in range(4):
                    p.s.put(part, "top", x, y, e)
                p.s.put(part, side, x, 0, e)
                p.s.put(part, side, x, 1, shade(e, 0.85))
            for face in ("front", "back"):
                for x in range(4):
                    p.s.put(part, face, x, 0, e)
    if u.get("cross"):                                         # the crossed belts and their brass plate
        x1 = rgb(u["cross"])
        rows = ["w......w", ".w....w.", ".ww..ww.", "..wwww..", "...PP...", "..wwww..", ".ww..ww."]
        for face in ("front", "back"):
            p.s.tpl("body", face, rows, {"w": x1, "P": rgb("#c8a040") if face == "front" else x1})
    if u.get("kit") == "officer" and braid:                    # the officer's shoulder boards or epaulettes
        for part in ("rarm", "larm"):
            for x in range(4):
                for y in range(4):
                    p.s.put(part, "top", x, y, braid)
            for x in range(4):
                p.s.put(part, "right" if part == "rarm" else "left", x, 0, braid)
    return p


def draw(era=None):
    """every soldier of an era; a dress with no 1836 entry of its own would look the same, so it isn't written"""
    out = os.path.join(OUT, era) if era else OUT
    os.makedirs(out, exist_ok=True)
    k = 0
    for culture in (ERAS[era] if era else UNIFORMS):
        for dress in [None] + dress_kinds(culture):
            if era and not ERAS[era][culture].get(dress or "infantry"):
                continue
            u = uniform_for(culture, dress, era)
            for n in range(3):
                soldier(culture, n, u, dress).save(os.path.join(out, f"{culture}_{dress}_{n}.png" if dress else f"{culture}_{n}.png"))
                k += 1
    print("soldier skins", era or "1854", k)


def main():
    import sys
    eras = [a for a in sys.argv[1:] if a in ERAS]               # naming an era draws only that one
    if not eras:
        draw()
    for era in eras or ERAS:
        draw(era)


if __name__ == "__main__":
    main()
