"""The four European styles (after the reference gallery): Low Countries, French, Central European,
Mediterranean. Housing comes in three variants each; every variant is a row of townhouses."""
from kits import LOW_COUNTRIES as LC, FRENCH as FR, CENTRAL_EUROPEAN as CE, MEDITERRANEAN as MED, row

# (width, floors, colour, top[, ground])
HOUSING = {
    "low_countries": [
        [(7, 3, "brick", "step"), (7, 3, "dark", "bell", "shop")],
        [(6, 3, "yellow", "bell"), (6, 4, "grey", "step"), (5, 3, "brick", "step", "shop")],
        [(5, 3, "mud", "step"), (5, 3, "red", "bell"), (5, 4, "brick", "step"), (5, 3, "dark", "bell")],
    ],
    "french": [
        [(9, 4, "cream", "mansard", "shop")],
        [(7, 4, "stone", "mansard"), (7, 4, "sand", "mansard", "shop")],
        [(11, 5, "grey", "mansard", "shop")],
    ],
    "central_european": [
        [(7, 3, "white", "eaves"), (7, 3, "red", "eaves", "shop")],
        [(13, 3, "red", "eaves", "shop")],
        [(7, 3, "ochre", "eaves"), (7, 4, "blue", "eaves"), (6, 3, "green", "eaves")],
    ],
    "mediterranean": [
        [(7, 4, "red", "flat", "shop"), (7, 4, "green", "flat")],
        [(7, 3, "orange", "terrace"), (7, 4, "blue", "terrace", "shop")],
        [(6, 3, "pink", "terrace"), (6, 4, "ochre", "flat"), (6, 3, "white", "terrace")],
    ],
}
KITS = {"low_countries": LC, "french": FR, "central_european": CE, "mediterranean": MED}


def housing(style, variant):
    return lambda: row(KITS[style], HOUSING[style][variant], seed=variant * 3)
