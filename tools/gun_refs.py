"""Reference photographs for tools/trace_gun.py: side-on museum photos from Wikimedia Commons, one per gun.

The photos themselves are not part of the mod or the repository (they are only looked at, to take each gun's
outline and proportions from); PHOTOS is where they are kept locally. Lengths are the real overall lengths
without bayonet, in metres. Pixel rectangles (erase, force) and bolt "px" are in the levelled photo (the debug
image trace_gun.py writes).
"""
import os

PHOTOS = os.environ.get("OCTOCRAFT_GUN_PHOTOS", os.path.join(os.path.expanduser("~"), "Desktop", "octocraft_refs"))

REFS = {
    # ---- rifles
    "rifle_central_european": dict(
        photo="pd/rifle_ce_1.jpg", commons="File:Kar 98K - AM.033696.jpg", crop=(0, 0, 1920, 395), length=1.110, wood="walnut",
        trigger=640,
        fill=[((1628, 92, 1700, 140), "metal")],                # the bright nose cap, lost against the cloth
        fillpoly=[([(50, 238), (78, 236), (108, 418), (72, 422)], "metal")],    # the steel butt plate
        force=[((555, 160, 635, 200), "wood"), ((110, 260, 520, 425), "wood"),   # dark grain read as steel
               ((640, 150, 700, 205), "wood"),                  # the bolt knob over the wrist (modelled)
               ((1480, 108, 1630, 130), "metal")],              # cleaning rod
        bolt=dict(px=672, bent=True)),
    "rifle_eastern_european": dict(photo="pd/rifle_ee_5.jpg", commons="File:Mosin-Nagant m91-30 sniper.JPG", length=1.232, wood="birch",
                                   bg_hue=(80, 200, 0.2), erase=[(555, 0, 1000, 125), (790, 245, 1100, 340), (1430, 315, 1520, 370)],
                                   force=[((523, 90, 1003, 170), "metal"), ((1700, 0, 1920, 438), "metal"),
                                          ((1110, 128, 1700, 157), "metal"), ((20, 225, 530, 430), "wood"),
                                          ((533, 224, 690, 280), "metal"), ((640, 160, 705, 220), "wood")],
                                   bolt=dict(px=672, bent=False, knob=0.009)),
    "rifle_north_african": dict(
        photo="rifle_na_1.jpg", commons="Lee-Enfield No. 4 Mk I (two views)", crop=(0, 0, 1800, 450), length=1.129,
        wood="walnut", erase=[(498, 80, 546, 136)], bolt=dict(px=520, bent=True)),
    "rifle_anglo_american": dict(
        photo="pd/rifle_aa_0.jpg", commons="File:M1 Garand rifle - USA - 30-06 - Armémuseum.jpg", crop=(0, 0, 1920, 450), length=1.107, wood="walnut",
        trigger=612, force=[((65, 240, 420, 440), "wood")],    # the butt's shine read as steel
        fill=[((64, 300, 108, 350), "wood")],
        cocking=dict(x=0.13, dy=0.0, z=0.03)),                  # the operating-rod handle
    "rifle_mediterranean": dict(photo="pd/rifle_med_3.jpg", commons="File:Reterni Carcano Model 1891-NMAH-AHB2015q032184.jpg",
                                length=1.285, wood="walnut", dark_t=48, trigger=600,
                                force=[((140, 330, 560, 560), "wood"), ((760, 380, 1180, 415), "wood")],   # a shine line along the stock
                                bolt=dict(px=650, bent=False)),
    "rifle_nordic": dict(        # the Gevär m/38 short rifle (a cut-down m/96), the Swedish service rifle of the war years
        photo="pd/rifle_nord_5.jpg", commons="File:Gevär m-1938 - 6,5x55mm - ombyggd m-1896 - Armémuseum.jpg",
        crop=(0, 0, 1900, 420), length=1.125, wood="walnut", rotate=2.45, erase=[(650, 70, 702, 142)], bolt=dict(px=675, bent=False),
        fillpoly=[([(55, 294), (335, 246), (335, 385), (78, 440)], "wood")], force=[((595, 155, 875, 183), "metal")]),
    # ---- sub-machine guns
    "smg_eastern_european": dict(photo="pd/smg_ee_3.jpg", commons="File:PPsh-41 at the National Museum of Scotland.jpg",
                                 length=0.843, wood="birch", crop=(40, 340, 1900, 800), rotate=0, flip=False, trigger=875,
                                 erase=[(1720, 150, 1860, 460), (1472, 0, 1538, 50), (1472, 152, 1538, 460), (1388, 0, 1452, 52),
                                        (1380, 152, 1448, 460), (0, 0, 92, 165), (0, 425, 92, 460), (550, 0, 620, 50)],
                                 force=[((1064, 125, 1260, 445), "metal")], island=3000,
                                 fill=[((1200, 62, 1790, 128), "metal"), ((752, 246, 935, 262), "metal"), ((752, 200, 766, 262), "metal"),
                                       ((920, 200, 935, 262), "metal")],
                                 groups_px={"m": (1064, 125, 1260, 445)}, group_width={"m": 0.068}),
    "smg_north_african": dict(photo="pd/smg_na_2.jpg", commons="File:STEN MK II submachinegun.png", length=0.762, rotate=0, flip=False,
                              sidemag=dict(px=623, length=0.2, w=0.036, t=0.022), trig_from=0.3, trig_to=0.75),
    "smg_anglo_american": dict(photo="pd/smg_aa_0.jpg", commons="File:ThomsonSubmachineGun1928A1.png", length=0.813,
                               dark_t=14, wood="walnut", trigger=975, wood_sat=0.14, hue1=60, mode=17, island=6000,
                               erase=[(300, 470, 1060, 871), (160, 548, 300, 871), (0, 600, 300, 871), (1060, 650, 1330, 871), (1320, 215, 1920, 871)],   # the sling
                               force=[((0, 190, 560, 600), "wood"), ((560, 200, 700, 300), "wood"), ((735, 245, 850, 500), "wood"),
                                      ((1290, 135, 1780, 212), "wood")],
                               groups_px={"m": (1065, 185, 1170, 645)}),
    "smg_mediterranean": dict(photo="smg_med_1.jpg", commons="Beretta MAB 38A", length=0.946, trigger=700,
                              groups_px={"m": (1075, 236, 1165, 540)}, wood="walnut", wood_sat=0.14, hue1=60, mode=17, island=6000,
                              force=[((0, 0, 555, 900), "wood"), ((555, 190, 625, 900), "wood")],
                              fill=[((1082, 228, 1158, 533), "metal")]),
    # ---- machine guns
    "lmg_central_european": dict(photo="lmg_ce_3.jpg", commons="MG 34", length=1.219, wood="bakelite", wood_sat=9,
                                 force=[((0, 0, 372, 900), "wood"), ((470, 175, 560, 345), "wood")], trig_from=0.15, trig_to=0.45),
    "lmg_anglo_american": dict(photo="lmg_aa_0.jpg", commons="Army Heritage Museum B.A.R.", length=1.214, wood="walnut",
                               force=[((0, 0, 385, 900), "wood"), ((700, 250, 920, 350), "wood")],
                               erase=[(1123, 281, 1440, 900)], groups_px={"m": (559, 292, 672, 412)}),
    "lmg_south_american": dict(photo="lmg_sa_1.jpg", commons="Madsen light machine gun 1", length=1.145, wood="walnut", crop=(70, 110, 1920, 800), bg_hue=(90, 200, 0.12),
                               erase=[(0, 0, 14, 395), (0, 640, 14, 690), (1690, 0, 1850, 308), (1690, 384, 1850, 690), (1798, 280, 1850, 410)],
                               rotate=0, flip=False),
    "smg_french": dict(photo="pd/smg_fr_4.jpg", commons="File:MAS-38.jpg", length=0.734, wood="walnut", trigger=325,
                       force=[((232, 0, 640, 254), "metal"), ((0, 60, 232, 200), "wood"), ((250, 100, 322, 185), "wood")],
                       groups_px={"m": (372, 112, 418, 246)}),
    "lmg_nordic": dict(photo="lmg_nord_0.jpg", commons="Swedish Kg M1937 Left", length=1.150, wood="walnut",
                       erase=[(100, 515, 430, 723), (540, 480, 712, 723), (811, 400, 1300, 723), (597, 560, 1258, 723),
                              (235, 430, 452, 560), (560, 690, 1300, 800)],
                       groups_px={"m": (715, 330, 811, 540)}),
    # a Finnish Suomi M/31, which the Kpist m/37-39 is (built under licence); drum and label erased, the box magazine modelled
    "smg_nordic": dict(photo="pd/smg_nord_1.jpg", commons="File:Suomi M31 Rajamuseo.JPG", length=0.875, crop=(20, 30, 1910, 465),
                       wood="birch", trigger=815,
                       erase=[(1320, 108, 1690, 450), (600, 295, 1085, 390), (1065, 175, 1120, 228)],   # drum, label, display hooks
                       force=[((40, 135, 740, 440), "wood"), ((40, 100, 625, 135), "wood"), ((740, 70, 1110, 170), "wood"), ((700, 0, 830, 62), "metal")],
                       undermag=dict(px=1250, length=0.25, w=0.045, t=0.03)),

    # the rifles without their telescopes (the photos are service rifles); blender_guns adds the scope and bent bolt
    "marksman_anglo_american": dict(photo="pd/mk_aa_0.jpg", commons="File:M1903 Springfield - USA - 30-06 - Armémuseum.jpg",
                                    crop=(0, 0, 1920, 420), length=1.097, wood="walnut", trigger=600,
                                    erase=[(605, 40, 656, 118)], bolt=dict(px=630, bent=True),
                                    force=[((40, 200, 440, 425), "wood"), ((1150, 158, 1255, 185), "wood"), ((1285, 158, 1630, 185), "wood")]),
    "marksman_french": dict(photo="pd/mk_fr_3.jpg", commons="File:Lebel Model 1886-93 Rifle-NMAH-JN2016-02613.jpg",
                            length=1.307, wood="walnut", force=[((525, 282, 605, 322), "metal")]),
    # the Swedish Kg m/21, a Browning BAR with a pistol grip like its Belgian sibling, the FN Model 30
    "lmg_low_countries": dict(photo="pd/r3_fm30_0.jpg", commons="File:Swedish Kg M1921 Right.jpg", length=1.15, wood="walnut",
                              trigger=627, undermag=dict(px=715, length=0.13, w=0.06, t=0.028),
                              force=[((50, 170, 418, 400), "wood"), ((478, 250, 566, 445), "wood"), ((902, 134, 1293, 256), "wood")]),
    # a German D50-2 recognition drawing of the FM 24 (black and white: the wood is marked by hand)
    "lmg_french": dict(photo="pd/r3_fm2429_2.jpg", commons="File:D50-2 Nr 115 (f) (1941-01-02) 7,5 mm leichtes Maschinengewehr 115 (f) - Fusil-mitrailleur Mle 1924 (Bild).png",
                       length=1.007, wood="walnut", trigger=215, erase=[(520, 206, 625, 420)],
                       force=[((25, 165, 172, 265), "wood"), ((178, 215, 205, 266), "wood")],
                       groups_px={"m": (259, 71, 311, 165)}, group_width={"m": 0.03}),
    "marksman_nordic": dict(photo="pd/rifle_nord_0.jpg", commons="File:Gevär m-1941 m kikarsikte - 6,5x55mm - Armémuseum.jpg",
                            crop=(0, 0, 1920, 410), length=1.255, wood="walnut",
                            force=[((60, 185, 545, 412), "wood"), ((1350, 160, 1660, 192), "wood"), ((525, 137, 845, 172), "metal")],
                            fillpoly=[([(285, 290), (565, 200), (565, 240), (285, 318)], "wood")]),   # a shadow line across the wrist
    # ---- traced from public-domain / CC0 photographs added later
    "smg_central_european": dict(photo="pd/smg_ce_glenbow.jpg", commons="File:Maschinen Pistole 40, Germany, c. 1940 - Glenbow Museum - DSC00835.JPG",
                                 crop=(110, 270, 1880, 1100), length=0.630, wood="bakelite", wood_sat=9, flip=True,
                                 bg_hue=(110, 300, 0.05), rotate=0, trigger=304,
                                 erase=[(1105, 225, 1700, 610),                                          # the label card
                                        (0, 0, 95, 132), (0, 132, 62, 172), (0, 172, 40, 212), (0, 212, 22, 262),   # the next card
                                        (252, 358, 368, 418),                                            # in the trigger guard
                                        (410, 345, 915, 380), (1028, 200, 1075, 345), (1022, 345, 1045, 830),   # shadows
                                        (1085, 215, 1106, 330), (1560, 215, 1582, 236)],
                                 bore=107, groups_px={"m": (915, 348, 1025, 830)},
                                 force=[((30, 360, 240, 640), "wood")]),                                 # the bakelite grip
    # a German D50-1 recognition photograph (black and white: the wood is marked by hand)
    "rifle_low_countries": dict(photo="pd/rifle_lc_d50.png",
                                commons="File:D50-1 Nr 261 (b) (1941-12-01) Gewehr 261 (b) - Fusil Mauser Model 1889 (Bild).png",
                                length=1.275, wood="walnut", wood_sat=9, flip=False, bolt=dict(px=470, bent=False),
                                force=[((30, 150, 446, 380), "wood"), ((440, 176, 512, 226), "wood"),   # butt and wrist
                                       ((640, 176, 1560, 215), "wood"),                                  # the fore-end under the barrel jacket
                                       ((1085, 150, 1110, 240), "metal")]),                              # the lower band
    # a small US Army photograph of the Type 99, bipod and bayonet fitted (both erased), standing on a dark floor
    "lmg_east_asian": dict(photo="pd/lmg_ea_type99.jpg", commons="File:Type99LMG.JPG", crop=(0, 0, 520, 176), length=1.181,
                           wood="walnut", wood_sat=9, flip=True, rotate=0, bore=102, trigger=135,
                           erase=[(322, 120, 520, 137), (345, 126, 405, 176),             # bayonet, bipod legs
                                  (0, 162, 101, 176), (127, 162, 520, 176)],             # the floor (not the grip)
                           force=[((0, 112, 90, 176), "wood"), ((100, 140, 128, 176), "wood")],
                           groups_px={"m": (158, 5, 212, 92)}, group_width={"m": 0.03}),
    # the Type I, the Italian-built Type 38 Arisaka (same outline), lying on a light carpet
    "rifle_east_asian": dict(photo="pd/rifle_ea_typei.jpg", commons="File:Type I Rifle.jpg", length=1.276,
                             wood="walnut", flip=False, bg_tol=55,
                             fill=[((950, 292, 1150, 336), "wood")],                                     # glare on the stock
                             force=[((60, 280, 1640, 570), "wood"), ((935, 228, 1610, 290), "wood"),      # stock, handguard
                                    ((1660, 258, 2125, 325), "wood"),                                    # the fore-end
                                    ((655, 190, 945, 290), "metal"), ((665, 352, 805, 432), "metal"),    # action, guard
                                    ((345, 448, 398, 488), "metal"), ((1600, 228, 1662, 340), "metal"),  # swivel, band
                                    ((1060, 218, 1205, 252), "metal"),                                   # rear sight
                                    ((1660, 222, 2340, 258), "metal"), ((2125, 222, 2340, 335), "metal")]),   # barrel, nose cap
}
