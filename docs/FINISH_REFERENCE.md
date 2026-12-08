# WW2 Colour and Finish Reference for Low-Poly Texturing

How to read this file:
- **Hex values** are sRGB targets for a *lightly weathered object seen in daylight*: a little lighter, greyer and less saturated than the raw paint chip. They are **my estimates**. I took the named standard, the published sRGB approximations (Wikipedia's RAL list, paint-maker matches) and museum and restoration descriptions, then shifted them for daylight. Nobody has published a spectrophotometer value for most wartime paints (see Sec. 0). Expect about ±10 % on any value here.
- **Confidence:** **H** = several good sources agree. **M** = one good source, or sources agree only in general. **L** = inference or thin or conflicting evidence. Every L is flagged.
- Source numbers [n] refer to the list at the end.

## 0. Global caveats
- No official sRGB exists for the wartime colours. Wikipedia's RAL hexes are labelled approximations [22]. Dunkelgelb (7028) is not in the modern RAL Classic list and was disputed even in wartime. The shade drifted over time, and modellers still argue about it [67][68][6].
- The earth pigments in wartime paints hardly fade, so surviving original paint is a valid reference. The Tank Museum matched its Tiger II and Jagdtiger repaint to archive documents and original paint samples [6].
- US OD 319 faded less late in the war. Gloss paint reads darker and more saturated than matt [3].
- **Rule of thumb for game textures:** start from the "daylight" hex. Add a dustier 10–15 % lighter variant on upper surfaces and edges, and a 15 % darker variant in recesses.

---

## 1. Vehicle base and camouflage colours (period chosen in brackets)

| Nation (period) | Colour / standard | Chip-ish hex | **Daylight, lightly weathered** | Conf. | Notes / source |
|---|---|---|---|---|---|
| **Germany (1943–45)** | Dunkelgelb, RAL 7028 (base Feb 1943 – Oct 1944) | #B5A16B | **#BCA672** | M | Base colour 1943–44. From Nov 1944 it becomes a disruptive colour over olivgrün [1][6] |
| | Olivgrün, RAL 6003 (camouflage paste) | #4B573E [22] | **#5A6447** | H | Paste issued to units to overpaint the dunkelgelb. Base colour from late 1944 [1][6] |
| | Rotbraun / Schokoladenbraun, RAL 8017 | #44322D [22] | **#5E4234** | H | [1][6] |
| | (earlier) Dunkelgrau, RAL 7021, 1940–43 | #2E3234 [22] | **#4A4F50** | H | Panzergrau looks a much lighter blue-grey in sunlight. Use it for pre-1943 guns and MG mounts [1][9] |
| | (DAK) Gelbbraun RAL 8020 / 8000 | #887142 (8000) [22] | **#A88E5C** | M | Africa 1941–43 [1][10] |
| **USSR (1941–45)** | Protective green 4BO | #4B5232 | **#5B6141** | M | Standard from 1941, usually monochrome. FS matches quoted as 34102, 34095 or 34082, and they conflict [2][69] |
| | 7K sand (rare camouflage) | — | **#A8916A** | L | Stripes over 4BO [2] |
| | 6K brown (rare camouflage) | — | **#5E4B37** | L | [2] |
| **France (May–June 1940)** | Vert (army olive, often the factory base) | — | **#555A3D** | M | Pre-war "army green" was single-tone. Wartime vehicles carried 2–3 colours, with no standard pattern [21][48] |
| | Terre de Sienne / ocre jaune | — | **#A9814E** | M | Yellow-ochre / light brown [21][48][47] |
| | Brun (often reddish) | — | **#5F4231** | M | Borders sometimes outlined darker [21] |
| **Belgium/Netherlands (1944–45, British kit)** | SCC 15 "Olive Drab" (from 12 Apr 1944) | #4D4B36 | **#5C5A40** | H | Same paint as British NW Europe. Many vehicles were still SCC 2 brown in mid-1944 [4][12][51] |
| | SCC 2 Brown (1942–44 stocks) | #4B3F31 | **#5C4E3C** | H | [12] |
| | (Belgium/NL 1940 own kit) | — | — | L | Not researched in depth. If needed, use a khaki-olive close to French vert |
| **Italy (1941–43, desert/Italy)** | Kaki sahariano (chiaro) | #C2A06A | **#C4A574** | M | Field repaints in Africa, factory-applied from about March 1941. All vehicles from May 1943 [49] |
| | Grigioverde (scuro, later chiaro) | #5E6150 | **#6A6C58** | M | 1940 temperate base, Balkans and Russia [49][8] |
| | Rosso ruggine / terracotta | — | **#8A4E35** | M | Mostly Ansaldo vehicles, early war [49] |
| | Disruptive brown / dark green (1943 three-tone) | — | **#6A4C34 / #4F5236** | M | Blotches over sabbia [8][49] |
| **USA (1941–45)** | Olive Drab No. 9 (= Lusterless OD, AN 319 from Jan 1943) | #48432F | **#5A573D** | H | One paint for all tactical vehicles. Highlight with ochre, not white [3]. Wikipedia OD camouflage #544F3D [70] |
| **Britain, desert (1942–43)** | Light Stone BSC 61 | #C9B58A | **#CDBB91** | H | Base in North Africa and Syria/Persia/Iraq [5] |
| | Desert Pink ZI (from Oct 1942) | — | **#C9A785** | M | Single base colour [12] |
| | Light Mud / Middle Stone (Sicily 1943) | #A48A5F | **#AE946A** | M | [5] |
| | (1940–41 Caunter) Slate BSC 34 / Light Purple Brown BSC 49 | — | **#5E655F / #6A4A44** | M | Disruptive colours over stone [5][12] |
| **Britain, NW Europe (1944–45)** | SCC 15 Olive Drab | #4D4B36 | **#5C5A40** | H | Overall, no disruptive pattern. Slightly greener than US OD, and weathers differently [4][51] |
| | SCC 14 Blue-Black (disruptive on SCC 2) | — | **#2E3133** | M | [4][12] |
| **Japan (1942–45)** | Karekusa-iro (parched grass), base | #A99062 | **#B09A6A** | M | 1942 regulations. Similar to dunkelgelb [23][24] |
| | Tsuchi-iro (earth brown) | #5E4330 | **#6A4D37** | M | [23][24] |
| | Kusa-iro (grass green) | #4C5636 | **#58613F** | M | Mostly South Pacific [23][24] |
| | Khaki (pre-1942 base, **also artillery**) | #7E6C48 | **#8A7852** | M | "Japanese artillery brown" [7][23] |
| **Sweden (WW2)** | Base green | — | **#4F5A3E** | **L** | Documentation is thin. Swedish three-tone blotch over green is attested on Landsverk Anti II AA tanks (IPMS-Sweden Scala 3-4/1980) [45]. Forum claims of "black / dark green / light green" and game wikis listing "black, yellow, green, brown spots over grey" conflict [66][46]. I would use dark green + light brown/ochre + dark brown blotches with irregular black edges |
| | Light brown / ochre | — | **#A08A60** | L | see above |
| | Dark brown | — | **#5A4634** | L | see above |
| **Brazil (FEB, Italy 1944–45)** | US OD No. 9 | — | **#5A573D** | H | US-supplied, US finish [3][52] |

---

## 2. Towed guns (AT, field and infantry guns)

General rule: a towed gun is painted the **same colour as the army's vehicles in that period**, all over: barrel, shield, carriage and wheel discs. Field camouflage was applied by hand in the same colours.

**Bore and muzzle:** the bore is bright, oiled steel (#8A8C8E, darkening to #5A5C5E inside). The muzzle face and crown were usually bare or quickly worn to steel. A **brass or black canvas muzzle cover** is common in photos.

**Tyres:** weathered rubber (see Sec. 7).

| Nation | Finish | Wheels | Tyres | Shield | Conf. / source |
|---|---|---|---|---|---|
| Germany | Dunkelgrau RAL 7021 until 1943, then dunkelgelb ± olivgrün/rotbraun. Afrika Korps: sand. AWM's Flak 18/36 keeps original Afrika Korps paint under its outriggers [35] | Pressed-steel disc, painted in the gun colour | Solid rubber (Pak 36/38 era) or pneumatic "Gelände" tyres. Black, dusty | Painted gun colour, often with a spaced double plate | M [1][6][35] |
| USSR | 4BO overall | Steel disc or spoked steel, painted 4BO. 45 mm guns sometimes on GAZ-type pneumatic wheels | Pneumatic or solid, black | 4BO | M (inference from vehicle practice, [2]) |
| France 1940 | Single dark green, or 2–3-tone like vehicles | 75 mm mle 1897: wooden-spoked wheels originally. The 1938 modification fitted metal wheels with tyres, and the 1940 variant pneumatics. 25 mm and 47 mm AT guns: steel wheels | Pneumatic or solid | Gun colour | M [50] |
| Belgium/NL (British kit) | SCC 2 → SCC 15, or Light Stone in desert | Pressed-steel disc | Pneumatic (2/6/17-pdr) | Gun colour | M [5][12] |
| Italy | Grigioverde, later kaki sahariano. Some 1943 three-tone | Pressed steel with Pirelli **solid** rubber (Breda 20/65 [31]). Older pieces have wooden-spoked artillery wheels | Solid rubber common | Gun colour | M [31] |
| USA | OD No. 9 overall | Pressed-steel disc, OD | Pneumatic "combat" tyres, black | OD. A white star on the shield is seen on some guns | H/M [3][54] |
| Britain | As Belgium/NL; desert stone 1941–43 | Pressed steel | Pneumatic | Gun colour | H [5][12] |
| Japan | **Khaki** ("artillery brown"), even after vehicles changed to karekusa-iro [7][23] | Type 94 37 mm: **wooden spoked with steel rims**, or perforated steel disc [32][33]. Type 98 20 mm: wooden with iron/steel tyres [20] | Steel tyre on wood (no rubber) or solid rubber | Khaki | M |
| Sweden | Green (L) | Pressed steel | Pneumatic | Green | L |
| Brazil | US OD (US guns) | as USA | as USA | OD | H |

**Wooden-spoked wheels:** they were **painted in the gun colour**, not left as natural wood. A steel tyre or felloe band is worn bright where it touches the road. A catalogue description of the Type 98 20 mm calls its wooden-spoked wheels "painted jungle foliage green" [76] (M). Show natural wood only where the paint has chipped.

---

## 3. Machine guns and mounts

| Weapon | Gun metal finish | Wood / plastic | Mount / tripod | Water jacket | Ammo container and belt/feed | Conf. / source |
|---|---|---|---|---|---|---|
| **MG 34 + Lafette 34** | Blued, later phosphated: a dark grey-black, satin (#3A3C3E). Late-war parts are greyer phosphate (#4E504E) | Butt and pistol grip in **Bakelite**: black or dark red-brown (#3A2A22 / #1E1C1B). No wood | Lafette factory finish by year: 1936–38 three-tone; 1939–40 Dunkelgrau with brown camouflage; 1941–43 **Dunkelgrau RAL 7021**; late 1943–45 **Dunkelgelb**. Factory paint is a sprayed, semi-gloss, baked finish. Pivots, some aluminium hardware and the sight block were left unpainted, aluminium or blued. **Leg pads are leather, brown (#6B4A2E), and unpainted** [9] | n/a (air-cooled; perforated barrel jacket, blued) | Patronenkasten 34: steel, painted field grey/dunkelgrau, later dunkelgelb (M). Belt: non-disintegrating steel Gurt 34, phosphated grey-black. Cartridges: brass, or late-war **lacquered steel** (grey-green). Green primer annulus for ball, red for AP [19] | H for the mount [9], M for the rest |
| **Maxim M1910/30 + Sokolov** | Blued/black receiver | Spade-grip handles: wood, dark | Sokolov wheeled mount: steel wheels and trail, **painted green (4BO-like)**. One RIA lot is "painted green to match the water jacket" [36] | Corrugated (or late smooth) steel jacket, **painted green**, sometimes left blackened. Brass filler caps and fittings on early guns. The WW2 "Finnish/winter" snow-cap filler is steel | Belt: **canvas cloth, 250 rds, khaki-drab (#8B7D58)**. Ammo box: steel, painted green. Cartridges: brass (pre-war) or bimetal/lacquered steel | Shield: **green, same as the mount (M)**. Original shields are rare because dealers usually fit reproductions [71]. Overall conf. M [36] |
| **Hotchkiss mle 1914** | Dark phosphate/black. Receiver often shows bright wear | No stock. Spade handles: wood or steel | Mle 1916 "Omnibus" tripod, heavy and tall [16]. Painted in French army green/dark (L) | No jacket. Barrel carries 5 large **radiator rings**. **Conflict:** sources say the Mle 1897's rings were brass and replaced by steel from the Mle 1900 [58], yet dealers often call Mle 1914 rings brass. I would render them **dark steel** (#4A4844), with brass reserved for pre-1900 guns | Feed strips: 24/30-rd stamped metal strips (brass vs steel not confirmed). Brass 8 mm Lebel cases | M/L [16][58] |
| **Vickers .303 (WW2)** | Blued/black, painted black over time (#2E2F30) | Spade handles: wood | Mk IV tripod painted in service colour (khaki green → SCC 2 → SCC 15). WW1 AA tripods were sand-painted | **Smooth** WW2 jacket (corrugated is WW1), painted black or dark green. The "brass" in dealer listings refers to the base metal under the paint | Belt: **cloth, 250 rds, khaki**. Belt box: steel, green (later SCC). .303 brass cases | M [72] |
| **Breda M37 (Italy)** | Blued/parkerized dark | Twin firing handles; M38 has a pistol grip. Wood not confirmed (L) | Tripod: **green-painted** per dealer [59] (grigioverde) | Air-cooled, heavy barrel [15] | **20-rd metal plate chargers.** Spent cases go back into the strip [15]. Brass 8 mm cases | M [15][59] |
| **Browning M1917A1** | **Parkerized** (grey-black, #4A4B48) | Wooden pistol grip (M1917) or spade-free grip; walnut | M1917A1 tripod: **factory grey parkerized**. Many later OD repaints [26] | Steel jacket, parkerized/blackened (L) | **M1 steel ammo box, semi-gloss OD** [27] (wooden M1917 boxes: flat OD if painted). Belt: **cotton web 250-rd, khaki-drab**. Brass .30-06 | M [26][27] |
| **Type 92 HMG (Japan)** | **Rust-blued** all over [17][55] | **Wooden traverse handles** [17]. Detachable **wooden carrying poles** in the front legs | Tripod repainted "period correct" per dealer [56]. Use khaki (#8A7852) (M) | Air-cooled, finned barrel | **30-rd Hotchkiss-type metal strips**, brass 7.7 mm cases, oiled. Strips packed in cloth/paper inside crates [73] | H for the gun, M for the tripod |
| **ksp m/36 (Sweden)** | Blued ("deep blue" collector piece) | Spade grips; four on the twin AA version | Recoil-cradle tripod. Second-line units used old m/14 Schwarzlose tripods [57][14]. Colour: green (L) | Water-cooled, Browning M1917A1 pattern [14]. Jacket blackened/blued (L) | 250-rd **cloth belt** [14]. 6.5×55 brass | M/L [14][18][57] |

---

## 4. Mortars

| Mortar | Tube | Bipod | Baseplate | Bombs | Crates/carriers | Conf. / source |
|---|---|---|---|---|---|---|
| GrW 34 (DE) | Painted Dunkelgrau until 1943, then Dunkelgelb. Muzzle and bore bare | same | same | **Maroon** body (#6A2E2A), fuze a different colour (aluminium or brass). Smoke "Nb" stencilled in white [19] | Wooden crates mostly **natural wood**, some panzer grey. 3-bomb steel carriers painted [37][19] | H for the bombs [19], M for the rest |
| 82-BM-37 (SU) | 4BO | 4BO | 4BO, round plate | Dark grey/khaki-grey body with black stencils (L). One modern database lists brown with a yellow marking (L) | Wooden crate, natural or green-painted (L) | L |
| Brandt 81 mle 27/31 (FR) | Army green | green | green | Not confirmed (L): use dark olive with yellow/black bands | natural | L |
| 3-inch Mk II (UK) | Service colour (KG3/SCC 2/SCC 15) | **Olive drab/green** (AWM bipod) [28] | **Olive drab** [28] | **Conflict:** a forum says natural metal + varnish [29]. A replica dealer says shellac or yellow with two bands. I would use varnished steel (#7A7466) with a coloured band | Wooden boxes: brown painted. Steel H.50-type: brown 1944 [64] | M/L |
| 81/14 (IT) | Grigioverde | same | same | L: grey-green | natural wood | L |
| 81 mm M1 (US) | OD | OD | OD | **Ordnance yellow + black stencils pre-1942. From 1942–43: OD with yellow stencils** [30]. HE today: OD with yellow markings [62] | Wooden crates OD or natural; M-series fibre tubes black | H |
| Type 97 81 mm (JP) | Khaki (artillery colour) | khaki | khaki | L | Natural wood, black kanji stencils (L) | L |
| 8 cm grk m/29 (SE) | Green (L) | | | L | | L |

---

## 5. Motorcycles

| Bike | Frame / tank | Saddle | Tyres | Bright/black parts | Sidecar interior | Conf. / source |
|---|---|---|---|---|---|---|
| **BMW R75** | Army: **Dunkelgrau RAL 7021 until end of 1942**, then **Dunkelgelb**. DAK 1941–42: RAL 8000. Luftwaffe: grey RAL 7019 all war. **No multi-colour camouflage was applied to motorcycles.** Winter: lime-wash [10] | Pagusa sprung saddle, **black rubber** (#1F1E1D) (M) | 4.50×16 cross-country, black | Exhaust heat shield, horn and air tubes: black heat-resistant paint. Hand levers and valve covers: aluminium. Oil filler plugs: **red RAL 3000**. Cylinders, sump and brake drum: body colour [10] | Body colour, plywood floor with rubber mat (L) | H [10] |
| **M-72 (SU)** | Army: olive green (4BO-like) [41][74] | Black rubber/leather (L) | Black | Minimal bright parts. Exhaust blackened | 4BO | M |
| **Gnome-Rhône AX2 (FR)** | Army green (vert armée) (L). Saumur museum example shown in dark green [43] | **Brown leather** (L) | Black | Black exhausts, little plating | Green, Bernardet sidecar | L |
| **FN M12 (BE)** | Belgian army **olive/khaki green** (an FN tricar of the same era is "Belgian Army olive green") [42] | Brown or black leather (L) | Black | | green | L/M |
| **Moto Guzzi Alce (IT)** | **Military grey-green / olive** ("military green gray") [39][40] | Brown or black leather (L) | Black | | n/a (solo; the Trialce is a tricycle) | M |
| **Harley-Davidson WLA (US)** | **OD**: gloss up to 1940WLA (QM ES-N-362), **lusterless from 1941WLA** (ES-N-474). No chrome: parts are parkerized or cadmium-plated. Desert tan is a myth [11][38] | **Brown leather**, 3 rivets each side [11] | Firestone 4.00-18, black | Cadmium (dull silver #9A9A92) and parkerized (#4A4B48) parts. Fork springs parkerized. Speedo dash "S" in blue drab [11] | n/a | H [11] |
| **BSA M20 (UK; also BE/NL brigades)** | **KG3** 1939–42 → **SCC 2 brown** 1942–44 → **SCC 15 OD** from Apr 1944. Desert: Light Stone / Desert Pink. Early bikes semi-gloss, later matt [12][13] | **Black** leather (Terry/Lycett) (M) | Black | Hardware **dull cadmium**. Blackout mask black or body colour [13] | n/a | H |
| **Rikuo Type 97 (JP)** | Khaki (L), the army equipment colour | Brown leather (L, Harley-derived) | Black | Black | Khaki | L [44] |
| **Husqvarna (SE army)** | Green (L) | black (L) | black | | n/a | L |

---

## 6. AA guns

| Gun | Overall colour | Mount / seats | Sights | Wheels / transport | Conf. / source |
|---|---|---|---|---|---|
| **Bofors 40 mm, British** | SCC 2 → SCC 15, Light Stone in desert. Australian guns early-war "light bush green" | Pan seats painted gun colour, steel-perforated | Stiffkey stick, later Kerrison predictor. Black optics | 4-wheel platform, pneumatic tyres | M [75] |
| **Bofors 40 mm, US (M1)** | OD No. 9 | as above | M5 director, black | M2 carriage, pneumatic | H [3] |
| **Bofors 40 mm, Swedish (lvakan m/36)** | Green (L). Museum examples survive at MRKA [61] | | Reflex sights | 4-wheel | L |
| **8.8 cm Flak 36** | **Dunkelgrau RAL 7021 → Dunkelgelb from 1943**. Afrika: sand (AWM example still shows original DAK paint) [35] | Cruciform platform, gun colour. Layer seats: steel pans | Fuze-setter dials and sight heads black. Cabled director link | Two **Sonderanhänger 201** bogies, black pneumatic tyres | M [1][35] |
| **Breda 20/65 mod.35** | Grigioverde / kaki sahariano | Seat on the rotating platform, gun colour | Ring sight, steel | **Pressed-steel wheels, solid Pirelli rubber** [31] | M [31] |
| **Type 98 20 mm** | Khaki | Split trails + outrigger, **no shield** | Open V-sight, plus an assumed telescope [20] | **Wooden wheels with iron/steel tyres, detachable** [20]. Some had perforated steel discs [32] | H [20] |
| **37 mm 61-K** | 4BO | ZU-7 4-wheel carriage. Wheels raised on 4 screw jacks to fire [34]. Steel pan seats | Black optical sight heads | Pneumatic, black | M [34] |

---

## 7. Common materials (daylight, lightly weathered)

| Material | Hex | Notes |
|---|---|---|
| Rubber tyre, clean | #2A2A29 | Never pure black |
| Rubber tyre, dusty (European summer / desert) | #4A4740 / #6E6250 | Grey-brown dust on the sidewalls |
| Canvas, German (tarp, gun cover) | #6A6A55 (field grey-green) / #9A8B62 (late sand) | M |
| Canvas, US (OD duck) | #6E6A4C | Lighter and browner than OD paint |
| Canvas, British (khaki drill/duck) | #8C7C57 | |
| Canvas, Soviet | #7E7A56 | Khaki-green |
| Canvas, Japanese | #8E7C52 | |
| Canvas, Italian | #A6936B | Sahariano khaki |
| Canvas, French | #7A7556 | L |
| Natural wood crate, new pine/spruce | #C7A472 | |
| Natural wood crate, weathered grey | #9C8E76 | |
| German Bakelite (MG 34 stock) | #2B211C | M |
| Walnut stock/grip (US, UK) | #5E3B22 | |
| Birch/beech (Soviet, German, Swedish handles) | #8A6038 | Oiled |
| Japanese wood (handles, poles; often oak/beech) | #7A5634 | L |
| Blued steel in daylight | #33363A, with highlights #5A5E64 | |
| Parkerized / phosphate | #4A4B48 | Matt grey |
| Bare worn steel (edges, bores) | #8A8C8E | |
| Brass cartridge (aged) | #B39A55 | Bright edges #D4BC6E |
| Lacquered steel case (German late war) | #6E7258 | Grey-green |
| Leather, brown (saddles, pads, straps) | #6B4A2E | |
| Cadmium plate (dull) | #9A9A92 | |

---

## 8. Markings

**Guns and MGs:** normally **no painted national markings.** What you do see:
- German: small Waffenamt stamps and stencilled stores data (not visible at low poly). Kill rings on gun barrels, white.
- US: serial plates. Some towed guns had a **white star on the shield** (M). US ammo boxes carry yellow stencils.
- British/Commonwealth: stencilled arm-of-service and census data on guns and limbers (L).
- Ammo crates: German black stencils on natural wood, white on painted boxes [37]. US: yellow or white lettering on OD [27].

| Nation | Motorcycle markings |
|---|---|
| Germany | **WH-** (Heer) or **WL-** (Luftwaffe) **number plates**: black characters on a white plate with a black border, on the front mudguard and at the rear. Divisional symbol and tactical sign stencilled on the mudguard or sidecar nose, in white or yellow (M) |
| USSR | Usually none, or a white tactical number or slogan (L) |
| France 1940 | Matricule plate. From Jan 1940, arm-of-service square signs on unarmoured vehicles; **red triangle = artillery**; blue/yellow towing sign on tractors [21] |
| Belgium/NL brigades (UK kit) | British practice: formation sign, AoS square with white number, census number [53]. National identifiers: Dutch orange or Belgian tricolour emblems (L) |
| Italy | **"RE" (Regio Esercito)** registration plate: black on white with red RE (L) |
| USA (WLA) | **White star** on both tank sides. **"USA" + 7–8 digit registration number** on the tank sides (or front mudguard) in white. Unit bumper codes on the front mudguard [54][11]. MPs: white with black lettering [11] |
| Britain | **White census number with "C" prefix**, on both tank sides, about 1.5 in high (from May 1940) [12][13]. Some later bikes have an Allied star on the tank [13] |
| Japan | Small white or yellow characters (L) |
| Sweden | Swedish army registration plate (L) |
| Brazil (FEB) | US markings kept. Surviving vehicles came home still carrying FEB markings. A Southern Cross emblem appears on vehicles; "Cobra Fumando" is the FEB unit badge [52] (M) |

---

## Open gaps (lowest confidence)
Swedish vehicle camouflage colours, Swedish and Japanese motorcycles, French motorcycles and mortars, Soviet and Italian mortar bombs, and the Hotchkiss ring material. These rest on inference or a single source. Period photos or a museum visit would settle them.

---

## Sources
1. https://www.miniatures.de/colour-ral-farben.html
2. https://www.miniatures.de/colour-4BO-dark-green.html
3. https://miniatures.de/colour-olive-drab-319.html
4. https://www.miniatures.de/colour-olive-drab-scc-no-15.html
5. https://www.miniatures.de/colour-british-standard.html
6. https://tankmuseum.org/repainted/
7. https://miniatures.de/camouflage-japanese.html
8. https://www.miniatures.de/camouflage-italian.html
9. https://bergflak.com/lafette/paint.html
10. https://wehrmachtsgespann.de/bmwenglisch/bmwe6.htm
11. https://www.theliberator.be/liberator4.htm
12. https://www.wdnorton.nl/Colours.html
13. https://questmasters.us/BSA_M20_Hardware_and_Paint_Finishes.html
14. https://hhogman.se/machine-guns-swe.htm
15. https://lonesentry.com/articles/ttt07/breda-machine-gun.html
16. https://www.americanrifleman.org/content/the-hotchkiss-model-of-1914-heavy-machine-gun
17. https://www.awm.gov.au/collection/C991931
18. https://forgottenweapons.com/swedish-kulspruta-m36
19. https://lonesentry.com/manuals/german-infantry-weapons/ammunition-chart.html
20. https://www.lonesentry.com/articles/jp_type98/
21. https://littlewars.se/french1940/vehiclecamo.html
22. https://en.wikipedia.org/wiki/List_of_RAL_colours
23. https://miniordnancerev.blogspot.com/2016/03/japanese-tank-painting-guide.html
24. https://forums.kitmaker.net/t/help-with-type-97-late-colors-and-pattern/30627
25. https://archive.armorama.com/ipmstoronto.files.wordpress.com/2014/12/japanese-armour-colours-1937-1945_harvey-low1.pdf (Harvey Low; returned 403, so known only from citations)
26. https://questmasters.us/30_Caliber.html
27. https://www.ima-usa.com/products/original-u-s-wwii-30-caliber-m1-ammo-can-by-canco-or-reeves
28. https://awm.gov.au/collection/C1076090
29. https://www.bocn.co.uk/threads/need-help-3-inch-british-mortar-round.84134
30. https://ima-usa.com/products/original-u-s-wwii-inert-81mm-m43a1-he-mortar-round-with-m52-pd-fuze-original-yellow-paint-dated-1941-1942
31. https://www.awm.gov.au/collection/C153363
32. https://lonesentry.com/manuals/handbook-japanese-military/antitank-and-infantry-guns.html
33. https://www.awm.gov.au/collection/C153362
34. https://armyrecognition.com/military-products/army/air-defense-systems/self-propelled-anti-aircraft-guns/m1939-37mm-russia-uk
35. https://awm.gov.au/collection/C236619
36. https://www.rockislandauction.com/detail/62/848/inert-pm1910-soviet-maxim-gun-with-sokolov-mount-and-finnish-cap
37. https://forum.finescale.com/t/german-ammo-crates/130101
38. https://forum.antiquemotorcycle.org/bboard/forum/technical-discussions-harley-davidson/flat-heads/18205-wla-desert-tan
39. https://sportantiques.co.uk/motoring-aviation-and-transport/motorcycles/moto-guzzi-super-alce
40. https://www.carandclassic.com/car/C1362924
41. https://www.miniatures.de/dnepr-motorcycle.html
42. https://rmsothebys.com/auctions/mm12/lots/r1011-1939-fabrique-nationale-tricar-12t3
43. https://www.museedesblindes.fr/en/presentation-the-museum-of-blinds/map-of-rooms-the-museum-of-blinds-Saumur/en-France-1940/item/the-sidecar-gnome-Rhone
44. https://pacificwrecks.com/vehicle/motorcycle/kokopo.html
45. https://www.oocities.org/finnmilpge/fmp_ps_camo.html
46. https://www.camopedia.org/index.php/Sweden
47. https://karwansaraypublishers.com/wssblog/1940-campaign-french-part-4-vehicular-shenanigans
48. https://forum.warthunder.com/t/revisit-french-ground-camouflages/357458
49. https://www.zinnfigur.com/en/By-manufacturer/Hataka/WW2-Italian-AFV-paint-set.html
50. https://littlewars.se/french1940/antitankguns.html
51. https://paradata.org.uk/node/11216
52. https://panzerserra.blogspot.com/2021
53. https://en.wikipedia.org/wiki/British_military_vehicle_markings_of_World_War_II
54. https://en.wikipedia.com/wiki/United_States_military_vehicle_markings_of_World_War_II
55. https://www.forgottenweapons.com/type-92-japanese-hmg-at-james-d-julia/
56. https://www.ima-usa.com/products/original-japanese-wwii-mount-tripod-for-type-92-woodpecker-heavy-machine-gun-extremely-rare
57. https://smallarmsreview.com/?p=21196
58. https://sadefensejournal.com/?p=421
59. https://www.apexgunparts.com/breda-tripod-mount-w-anti-aircraft-attachment-good.html
60. https://www.ima-usa.com/products/original-german-wwii-optics-machinegun-sand-color-tripod-by-eugen-ising-waffenamt-marked
61. https://digitaltmuseum.org/021028596707/40-mm-faltautomatpjas-m-1936
62. https://www.defence.gov.au/sites/default/files/2025-03/Land-Service_Mortars.pdf
63. https://victoriancollections.net.au/items/4f72a0a597f83e0308601cdc
64. https://www.bocn.co.uk/threads/h50-metal-ammo-box.17688/
66. https://wiki.wargaming.net/en/Camouflage_(WoT)/Sweden (game wiki, low weight)
67. https://forum.finescale.com/t/vallejo-71-025-dunkelgelb-ral-7028-matches-real-german-ww2-dunkelgelb/250816
68. https://www.railwaymates.com/colors/pactra--666/a104-dunkelgelb-1943-acrylic-matt--21428 (#ac9240, a model-paint digital swatch)
69. https://www.tapatalk.com/groups/missinglynx/soviet-4bo-green-tamiya-equivalent-t322004.html
70. https://en.wikipedia.org/wiki/Olive_(color)
71. https://www.ima-usa.com/products/russian-wwi-maxim-1910-mg-sokolov-mount-shield-with-mounting-pin
72. https://ima-usa.com/products/original-british-wwi-fluted-vickers-display-machine-gun-with-tripod
73. https://en.wikipedia.org/wiki/Type_92_heavy_machine_gun
74. https://hmvf.co.uk/topic/45692-ww2-m-72-colour/ (thread quotes 4BO from 1938; page itself returned 403)
75. https://www.tapatalk.com/groups/airfixtributeforum/british-tank-troop-t8451-s195.html
76. https://en.wikipedia.org/wiki/Type_98_20_mm_AA_machine_cannon

How the sources were used: [1]–[24] were read in full or in large part. The others were seen through search-result extracts. Dealer and auction pages (IMA, RIA, Apex, carandclassic) describe individual surviving items, not specifications, so they carry less weight.
