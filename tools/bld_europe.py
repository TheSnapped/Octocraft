"""Row-house styles built with the kits engine (kits.py): Low Countries, French, German, Austrian, Spanish, British,
Italian, Russian, Swedish, Ottoman, South American. Three housing designs each,
every design a row of houses of the 1830s from period views and surviving streets of that region."""
from kits import KITS, row

TIMBER = {"timber": "stripped_dark_oak_log", "timber_mat": "dark_oak", "win": "frame"}
RED_TIMBER = {"timber": "stripped_mangrove_log", "timber_mat": "mangrove", "win": "frame"}
IZBA = {"logs": "stripped_spruce_log", "log_corner": "spruce_log", "win": "carved", "win_frame_mat": "warped",
        "roof": "oxidized_cut_copper", "base": "cobblestone", "band": False, "cornice": False, "hoist": False,
        "door_side": True, "cols": [1, 3, 5], "canopy": "spruce", "chimney": "bricks"}
EMPIRE = {"rustic": "polished_granite", "pilasters": "smooth_quartz", "chimney": None}
# Ottoman konak: rubble-stone ground floor, timber above standing out on a beam course (the jetty)
KONAK = {"rustic": "stone_bricks", "timber": "stripped_spruce_log", "timber_mat": "spruce", "timber_upper": True,
         "win": "frame", "chimney": None}
HIMIS = dict(KONAK, rustic="cobblestone")

# (width, floors, colour, top[, ground[, features]])
HOUSING = {
    "dutch": [
        # Amsterdam canal houses: narrow brick fronts, tall white-framed windows, step / bell / neck gables, hoist beams
        [(5, 4, "brick", "step", None, {"win_tall": 3}), (6, 4, "dark", "bell", None, {"win_tall": 3}),
         (5, 4, "brown", "bell", "shop"), (6, 4, "brick", "step", None, {"win_tall": 3})],
        # 18th-century merchant houses on a grand canal: wide brick and stone fronts, neck and bell gables, cornices
        [(8, 4, "grey", "bell", None, {"win_tall": 3, "cornice": True}), (7, 4, "brick", "step", "shop", {"win_tall": 3}),
         (8, 4, "dark", "bell", None, {"win_tall": 3})],
        # Flemish cottages: whitewashed brick with dark shutters under slate, a brick house between
        [(7, 2, "white", "eaves", None, {"shutters": "dark_oak_trapdoor", "chimney": "bricks", "hoist": False}),
         (6, 3, "brick", "step"), (7, 2, "white", "eaves", "shop", {"shutters": "dark_oak_trapdoor", "hoist": False})],
    ],
    "french": [
        # Haussmann's Paris (1853-1870): cut-limestone immeubles of five floors, rusticated shop storey, continuous
        # iron balconies on the second and fifth floors, tall windows, zinc mansards with dormers
        [(8, 5, "stone", "mansard", "shop", {"win_tall": 3, "rustic": "smooth_sandstone", "balcony_floors": [1, 4]}),
         (7, 5, "sand", "mansard", None, {"win_tall": 3, "balcony_floors": [1, 4]}),
         (8, 5, "stone", "mansard", "shop", {"win_tall": 3, "rustic": "smooth_sandstone", "balcony_floors": [1, 4]})],
        # provincial bourg (Restoration and July Monarchy): rendered houses with louvred shutters under hipped slate
        [(9, 3, "pink", "hip", None, {"shutters": "birch_trapdoor", "balcony": None}),
         (6, 4, "cream", "mansard", "shop", {"balcony_floors": [1], "win_tall": 3}),
         (8, 3, "cream", "hip", "shop", {"shutters": "spruce_trapdoor", "balcony": None})],
        # Normandy village row: stone and render, painted shutters, slate roofs with dormers
        [(6, 2, "rubble", "eaves", None, {"shutters": "warped_trapdoor", "balcony": None, "cornice": False, "band": False}),
         (7, 2, "sand", "eaves", "shop", {"shutters": "spruce_trapdoor", "balcony": None, "cornice": False}),
         (6, 3, "cream", "eaves", None, {"shutters": "birch_trapdoor", "balcony": None})],
    ],
    "german": [
        # half-timbered street: dark and red timber on white, jettied floors, gables to the street
        [(7, 3, "white", "plain", None, TIMBER), (6, 3, "white", "plain", "shop", dict(RED_TIMBER, roof="deepslate_tile")),
         (7, 3, "cream", "plain", None, dict(TIMBER, timber_upper=True))],
        # plastered burgher houses with shutters under steep red roofs
        [(8, 3, "ochre", "eaves", None, {"shutters": "spruce_trapdoor"}), (7, 3, "pink", "eaves", "shop"),
         (8, 3, "white", "eaves", None, {"shutters": "warped_trapdoor"})],
        # Gruenderzeit (Berlin, Hamburg, Leipzig after 1870): five-floor rendered tenements, grey and cream stucco,
        # rusticated ground floors with shops, cornices and bands, low roofs behind the cornice
        [(9, 5, "grey", "hip", "shop", {"cornice": True, "rustic": "polished_andesite"}),
         (8, 5, "cream", "hip", None, {"cornice": True, "win_tall": 3}),
         (9, 5, "white", "hip", "shop", {"cornice": True, "rustic": "polished_andesite"})],
    ],
    "austrian": [
        # Biedermeier Vorstadt houses (Vienna, Graz, Prague): two and three floors, Schoenbrunn-yellow and white
        # render, white surrounds, green shutters, hipped tiled roofs
        [(9, 2, "yellow", "hip", None, {}), (8, 3, "white", "hip", "shop", {"shutters": None}),
         (9, 2, "cream", "hip", None, {})],
        # baroque burgher houses (Salzburg, Prague Old Town): tall narrow fronts in pink, green and yellow, curved
        # gables, shops under the arcade
        [(6, 4, "pink", "bell", "shop", {"shutters": None}), (6, 4, "green", "bell", None, {"shutters": None}),
         (7, 4, "yellow", "bell", "shop", {"shutters": None})],
        # Hungarian and Slovak village: long whitewashed houses with the gable to the street, green shutters,
        # porches along the side
        [(6, 1, "lime", "plain", None, {"canopy": "spruce", "roof": "spruce", "band": False, "cornice": False}),
         ("gap", 3),
         (6, 1, "lime", "plain", None, {"canopy": "spruce", "roof": "spruce", "band": False, "cornice": False}),
         ("gap", 3),
         (6, 1, "white", "plain", "shop", {"canopy": "spruce", "roof": "spruce", "band": False, "cornice": False})],
    ],
    "british": [
        # Georgian London terrace: four floors of brick, white sash frames, stucco ground floor, parapet over a
        # cornice, area railings
        [(6, 4, "brick", "flat", None, {"rustic": "white_terracotta", "win_tall": 3}),
         (6, 4, "yellow", "flat", None, {"rustic": "white_terracotta", "win_tall": 3}),
         (6, 4, "brick", "flat", "shop", {"rustic": "white_terracotta"})],
        # mill-town terrace (Manchester, Leeds): two-up two-down in red brick, slate roof along the row, a chimney
        # on every party wall, a corner shop
        [(5, 2, "brick", "eaves", None, {"cornice": False, "canopy": "dark_oak"}),
         (5, 2, "brick", "eaves", None, {"cornice": False, "canopy": "dark_oak"}),
         (5, 2, "dark", "eaves", None, {"cornice": False, "canopy": "dark_oak"}),
         (5, 2, "brick", "eaves", "shop", {"cornice": False})],
        # Regency stucco (Brighton, Bath, Cheltenham): cream fronts with iron balconies at the first floor, low
        # hipped roofs behind the parapet
        [(7, 4, "stucco", "hip", None, {"balcony": "iron"}), (7, 4, "stucco", "hip", None, {"balcony": "iron"}),
         (7, 4, "stone", "hip", "shop", {"balcony": "iron"})],
    ],
    "spanish": [
        # Andalusian street (Seville, Cordoba): whitewashed houses, iron rejas on the ground floor, iron balconies,
        # ochre trim, low tile roofs
        [(7, 2, "white", "low", None, {}), (6, 2, "white", "low", "shop", {"grille_ground": False}),
         (7, 2, "white", "low", None, {"wall": "white_concrete", "trim": "yellow_terracotta"})],
        # Madrid tenements (corralas): four floors in ochre, red and sienna, iron balconies on every floor
        [(8, 4, "ochre", "low", "shop", {"grille_ground": False}), (7, 4, "red", "low", None, {}),
         (8, 4, "sienna", "low", "shop", {"grille_ground": False})],
        # Castilian plaza mayor: brick houses over a stone arcade, iron balconies, slate spires at the corners
        [(15, 3, "brick", "low", "shop", {"arcade": "stone_bricks", "arcade_mat": "stone_brick", "grille_ground": False})],
    ],
    "italian": [
        # Italian street: ochre, sienna and salmon houses with green persiane under low tile roofs
        [(7, 3, "ochre", "low", "shop"), (6, 4, "sienna", "low"), (7, 3, "salmon", "low", "shop", {"balcony": "iron"})],
        # Genoese and Neapolitan palazzi: tall ochre and red fronts, persiane, iron balconies, deep cornices
        [(9, 5, "red", "low", "shop", {"balcony": "iron", "win_tall": 3}), (8, 5, "ochre", "low", None, {"balcony": "iron"})],
        # Bologna and Padua portici: sienna and ochre houses over a continuous stone arcade, arched windows,
        # persiane, low tile roofs behind a stone cornice
        [(9, 3, "sienna", "low", "shop", {"arcade": "smooth_sandstone", "arcade_mat": "smooth_sandstone", "win": "arched"}),
         (7, 3, "ochre", "low", "shop", {"arcade": "smooth_sandstone", "arcade_mat": "smooth_sandstone"}),
         (9, 3, "salmon", "low", "shop", {"arcade": "smooth_sandstone", "arcade_mat": "smooth_sandstone", "win": "arched"})],
    ],
    "russian": [
        # Russian Empire style merchant house (Moscow after 1812, provincial towns): yellow render, white
        # pilasters, a stone ground floor with shops, hipped iron roof painted green
        [(13, 3, "yellow", "hip", "shop", dict(EMPIRE, roof="oxidized_cut_copper"))],
        # wooden izbas: log walls, blue carved window frames, plank roofs, gables to the street
        [(7, 1, "cream", "plain", None, IZBA), ("gap", 3),
         (7, 1, "cream", "plain", None, dict(IZBA, win_frame_mat="birch", roof="spruce")),
         ("gap", 3), (7, 1, "cream", "plain", None, IZBA)],
        # St Petersburg classical tenements: pastel render, cornices, iron roofs
        [(9, 4, "salmon", "hip", "shop", {"roof": "oxidized_cut_copper"}),
         (8, 4, "white", "hip", None, {"roof": "oxidized_cut_copper", "pilasters": "smooth_quartz"})],
    ],
    "swedish": [
        # Swedish wooden town (Lysekil): cream, yellow and white clapboard, gables to the street, orange tiles
        [(6, 2, "cream", "plain", None, {"canopy": "spruce"}), (6, 2, "yellow", "plain", "shop"),
         (6, 2, "white", "plain", None, {"canopy": "spruce"}), (6, 2, "ochre", "plain")],
        # falu-red houses with white trim under black roofs
        [(8, 2, "red", "eaves", None, {"roof": "deepslate_tile"}), (7, 2, "red", "eaves", "shop", {"roof": "deepslate_tile"})],
        # Stockholm Gamla stan: tall plastered merchant houses in ochre and rust, gables to the lane, tiled roofs
        [(6, 4, "ochre", "plain", "shop", {"wall": "orange_terracotta"}), (6, 4, "plaster", "plain"),
         (7, 4, "yellow", "plain", None, {"wall": "yellow_terracotta"})],
    ],
    "ottoman": [
        # Istanbul wooden konaks (Fener, Uskudar): stone ground floor, painted timber upper floors in oxblood, ochre and
        # cream jettied out on a beam course, a cumba bay window, deep eaves under hipped red-tile roofs
        [(7, 3, "oxblood", "hip", None, dict(KONAK, cumba=True)),
         (6, 3, "ochre", "hip", "shop", dict(KONAK)),
         (7, 3, "pale", "hip", None, dict(KONAK, cumba=True))],
        # Safranbolu and Bursa: whitewashed timber-framed houses over rubble-stone ground floors, cumbas, tile roofs
        [(8, 3, "white", "hip", None, dict(HIMIS, cumba=True)),
         (7, 2, "white", "hip", "shop", dict(HIMIS)),
         (8, 3, "white", "hip", None, dict(HIMIS, cumba=True, timber="stripped_dark_oak_log", timber_mat="dark_oak"))],
        # arasta (market street): stone shops with arched fronts below, timber rooms above with cumbas
        [(8, 2, "oxblood", "hip", "shop", dict(KONAK, cumba=True)),
         (7, 2, "ochre", "hip", "shop", dict(KONAK)),
         (8, 2, "pale", "hip", "shop", dict(KONAK, cumba=True))],
    ],
    "south_american": [
        # Cartagena: bright stucco with big dark-wood balconies, barred windows, low clay-tile roofs
        [(7, 2, "yellow", "low", None, {"balcony": "wood"}), (7, 2, "blue", "low", None, {"balcony": "wood"}),
         (6, 2, "orange", "low", "shop", {"balcony": "wood", "balcony_mat": "spruce"})],
        # Cusco plaza: white block over a stone arcade, blue wooden balconies
        [(15, 2, "white", "low", "shop", {"arcade": "stone_bricks", "arcade_mat": "stone_brick", "balcony": "wood",
                                          "balcony_mat": "warped", "grille_ground": False})],
        # Ouro Preto and Salvador: whitewashed sobrados with colour-painted frames, wooden balconies, tiled eaves
        [(7, 2, "white", "low", "shop", {"balcony": "wood", "balcony_mat": "spruce"}), (7, 3, "white", "low", None, {"balcony": "wood"}),
         (6, 2, "green", "low", None)],
    ],
}


def housing(style, variant):
    return lambda: row(KITS[style], HOUSING[style][variant], d=10, front=3 if any(
        len(u) > 5 and u[5].get("arcade") for u in HOUSING[style][variant]) else 2, seed=variant * 3)
