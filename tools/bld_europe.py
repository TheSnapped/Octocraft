"""Row-house styles built with the kits engine (kits.py): Low Countries, French, Central European,
Mediterranean, Eastern European (Soviet), Nordic, North African, South American. Three housing designs each,
every design a row of houses taken from period photographs (1930s-40s) of that region."""
from kits import KITS, row

TIMBER = {"timber": "stripped_dark_oak_log", "timber_mat": "dark_oak", "win": "frame"}
RED_TIMBER = {"timber": "stripped_mangrove_log", "timber_mat": "mangrove", "win": "frame"}
IZBA = {"logs": "stripped_spruce_log", "log_corner": "spruce_log", "win": "carved", "win_frame_mat": "warped",
        "roof": "oxidized_cut_copper", "base": "cobblestone", "band": False, "cornice": False, "hoist": False,
        "door_side": True, "cols": [1, 3, 5], "canopy": "spruce", "chimney": "bricks"}
STALINKA = {"rustic": "polished_granite", "pilasters": "smooth_quartz", "chimney": None}

# (width, floors, colour, top[, ground[, features]])
HOUSING = {
    "low_countries": [
        # Amsterdam canal houses: narrow brick fronts, tall white-framed windows, step / bell / neck gables, hoist beams
        [(5, 4, "brick", "step", None, {"win_tall": 3}), (6, 4, "dark", "bell", None, {"win_tall": 3}),
         (5, 4, "brown", "bell", "shop"), (6, 4, "brick", "step", None, {"win_tall": 3})],
        # Amsterdam School block: dark brick, strip of white frames, steep orange tile roof, chimneys
        [(15, 3, "brick", "eaves", "shop", {"roof": "waxed_cut_copper", "chimney": "bricks", "band": True,
                                            "trim": "bricks", "hoist": False})],
        # Flemish cottages: whitewashed brick with dark shutters under slate, a brick house between
        [(7, 2, "white", "eaves", None, {"shutters": "dark_oak_trapdoor", "chimney": "bricks", "hoist": False}),
         (6, 3, "brick", "step"), (7, 2, "white", "eaves", "shop", {"shutters": "dark_oak_trapdoor", "hoist": False})],
    ],
    "french": [
        # Haussmann block: limestone, iron balconies on the 2nd and top floors, zinc mansard, shops below
        [(13, 5, "stone", "mansard", "shop", {"rustic": "polished_diorite", "win_tall": 3})],
        # provincial bourg: rendered houses with louvred shutters under hipped slate roofs
        [(9, 3, "pink", "hip", None, {"shutters": "birch_trapdoor", "balcony": None}),
         (8, 3, "cream", "hip", "shop", {"shutters": "spruce_trapdoor", "balcony": None})],
        # Normandy village row: stone and render, painted shutters, slate roofs with dormers
        [(6, 2, "rubble", "eaves", None, {"shutters": "warped_trapdoor", "balcony": None, "cornice": False, "band": False}),
         (7, 2, "sand", "eaves", "shop", {"shutters": "spruce_trapdoor", "balcony": None, "cornice": False}),
         (6, 3, "cream", "eaves", None, {"shutters": "birch_trapdoor", "balcony": None})],
    ],
    "central_european": [
        # half-timbered street: dark and red timber on white, jettied floors, gables to the street
        [(7, 3, "white", "plain", None, TIMBER), (6, 3, "white", "plain", "shop", dict(RED_TIMBER, roof="deepslate_tile")),
         (7, 3, "cream", "plain", None, dict(TIMBER, timber_upper=True))],
        # plastered burgher houses with shutters under steep red roofs
        [(8, 3, "ochre", "eaves", None, {"shutters": "spruce_trapdoor"}), (7, 3, "pink", "eaves", "shop"),
         (8, 3, "white", "eaves", None, {"shutters": "warped_trapdoor"})],
        # 1930s Siedlung terrace: long white block, small regular windows, door canopies, steep tiled roof
        [(15, 2, "white", "eaves", None, {"dormers": False, "band": False, "canopy": "brick", "window": "lintel"})],
    ],
    "mediterranean": [
        # Italian street: ochre, sienna and salmon houses with green persiane under low tile roofs
        [(7, 3, "ochre", "low", "shop"), (6, 4, "sienna", "low"), (7, 3, "salmon", "low", "shop", {"balcony": "iron"})],
        # rationalist workers' block (case operaie): long, plain, brown shutters, hipped tile roof
        [(15, 4, "cream", "hip", None, {"shutters": "spruce_trapdoor", "band": False, "cornice": False})],
        # island village: whitewashed cubes, blue shutters and doors, roof terraces
        [(6, 2, "white", "flat", None, {"door_wood": "warped", "window": "frame", "trim": "white_concrete", "band": False,
                                       "cornice": False}),
         (5, 2, "white", "terrace", None, {"door_wood": "warped", "window": "frame", "trim": "white_concrete",
                                          "band": False, "cornice": False}),
         (6, 1, "stone", "flat", "shop", {"door_wood": "warped", "band": False, "cornice": False})],
    ],
    "eastern_european": [
        # Stalinist apartment block: red granite ground floor with shops, white pilasters, hipped metal roof
        [(13, 4, "cream", "hip", "shop", STALINKA)],
        # wooden izbas: log walls, blue carved window frames, plank roofs, gables to the street
        [(7, 1, "cream", "plain", None, IZBA), ("gap", 3),
         (7, 1, "cream", "plain", None, dict(IZBA, win_frame_mat="birch", roof="spruce")),
         ("gap", 3), (7, 1, "cream", "plain", None, IZBA)],
        # constructivist block: grey concrete, ribbon windows, flat roof
        [(12, 4, "grey", "flat", "shop", {"ribbon": True, "cornice": False}),
         (6, 4, "concrete", "flat", None, {"cornice": False})],
    ],
    "nordic": [
        # Swedish wooden town (Lysekil): cream, yellow and white clapboard, gables to the street, orange tiles
        [(6, 2, "cream", "plain", None, {"canopy": "spruce"}), (6, 2, "yellow", "plain", "shop"),
         (6, 2, "white", "plain", None, {"canopy": "spruce"}), (6, 2, "ochre", "plain")],
        # falu-red houses with white trim under black roofs
        [(8, 2, "red", "eaves", None, {"roof": "deepslate_tile"}), (7, 2, "red", "eaves", "shop", {"roof": "deepslate_tile"})],
        # Stockholm functionalist block: brown brick, balconies on every floor, flat roof
        [(12, 5, "brick", "flat", "shop", {"balcony": "iron", "balcony_floors": [1, 2, 3, 4], "corner": None,
                                           "chimney": None})],
    ],
    "north_african": [
        # medina: whitewashed walls, few barred windows, mashrabiya boxes, blue doors, flat roofs and terraces
        [(7, 2, "white", "flat", None, {"balcony": "mashrabiya"}), (6, 3, "lime", "terrace"),
         (7, 2, "white", "flat", "shop", {"balcony": "mashrabiya", "balcony_mat": "jungle"})],
        # French-colonial block (Casablanca): white, iron balconies on every floor, arcade below
        [(13, 5, "white", "flat", "shop", {"balcony": "iron", "balcony_floors": [1, 2, 3, 4], "window": "surround",
                                           "trim": "smooth_quartz", "trim_mat": "smooth_quartz", "cornice": True,
                                           "arcade": "smooth_quartz"})],
        # kasbah: earthen walls, small barred windows, flat roofs
        [(8, 3, "earth", "flat", None, {"trim": "packed_mud", "trim_mat": "mud_brick"}),
         (7, 2, "sand", "terrace", "shop")],
    ],
    "south_american": [
        # Cartagena: bright stucco with big dark-wood balconies, barred windows, low clay-tile roofs
        [(7, 2, "yellow", "low", None, {"balcony": "wood"}), (7, 2, "blue", "low", None, {"balcony": "wood"}),
         (6, 2, "orange", "low", "shop", {"balcony": "wood", "balcony_mat": "spruce"})],
        # Cusco plaza: white block over a stone arcade, blue wooden balconies
        [(15, 2, "white", "low", "shop", {"arcade": "stone_bricks", "arcade_mat": "stone_brick", "balcony": "wood",
                                          "balcony_mat": "warped", "grille_ground": False})],
        # Buenos Aires apartments: cream and pink, white pilasters, iron balconies, cornices
        [(9, 4, "cream", "flat", "shop", {"balcony": "iron", "cornice": True, "pilasters": "smooth_quartz"}),
         (8, 4, "pink", "flat", None, {"balcony": "iron", "cornice": True})],
    ],
}


def housing(style, variant):
    return lambda: row(KITS[style], HOUSING[style][variant], d=10, front=3 if any(
        len(u) > 5 and u[5].get("arcade") for u in HOUSING[style][variant]) else 2, seed=variant * 3)
