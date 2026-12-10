# Model credits

**1850-1880 note.** The period models in use (locomotives, wagons, coaches, the limber, field guns and coehorns,
ironclads and sailing warships, horse wagons, small arms) are original meshes built by the scripts in `tools/`
(`trains.py`, `road_vehicles.py`, `blender_period_artillery.py`, the naval and gun builders) and carry no
third-party licence. The WW2 ground-vehicle models credited below are no longer spawned by the game; they stay in
`assets/octocraft/train_models/` until the WW2 archive is split off, and while they ship their licence still
applies.

## WW2 ground vehicle models (archived)

The ground vehicle models are converted (decimated, re-UV'd, repainted) from 3D-printing STL packs on Thingiverse.
All are licensed **CC BY-NC-SA 4.0**: credit the authors, non-commercial use only, share adaptations under the same licence.
The converted models in `assets/octocraft/train_models/` and their textures are adaptations and carry the same licence.

| Author | Pack | Thingiverse | Used for |
|---|---|---|---|
| m_bergman | 1/100 Tanks and Vehicles (part 1, part 2) | thing:3553160 | Pz IV G, Sd.Kfz 251/D, Kübelwagen, M4A3, SOMUA S35, Pz 38(t) S, M5A1, M9A1, Willys jeeps; Tiger I, Char B1 bis, Hotchkiss H39, L3/35, Tetrarch, Jagdpanzer IV, SU-85, SOMUA SAu 40, M17 MGMC, 47/32 and Breda 20/65 guns |
| m_bergman | 1/200 Tanks and Vehicles Pack 3 | thing:3555750 | Renault UE, Universal Carrier, M8 Greyhound, Daimler AC, Citroën TA, Dodge WC57; M4A1(76)W Sherman, M24 Chaffee, Renault R35, Churchill VII, M18 Hellcat, Sd.Kfz 10/4 |
| m_bergman | 1/200 Tanks and Vehicles Pack 4 | thing:3555771 | M13/40, Chi-Ha, Crusader III; T-60, P26/40, M26 Pershing, Shinhoto Chi-Ha, Semovente 75/18, Archer, Crusader AA, 17-pounder |
| TigerAce1945 | Assault Pack | thing:2808057 | T-34/76, BA-10; Pz II F, KV-1, GAZ-AAA, 8.8 cm Flak 36, PaK 38, 45 mm 53-K, Pak 36 (also the M3 37 mm stand-in), leIG 18, 76 mm USV |
| TigerAce1945 | Fan Suggestion Pack 1 | thing:2454657 | AB 41 (hull, turret, wheels assembled), BL 5.5-inch gun |
| TigerAce1945 | Fan Suggestion Pack 2 | thing:2746934 | AMR 35 |
| TigerAce1945 | Heavy Flak Pack | thing:1972117 | 85 mm 52-K (USSR heavy flak) |
| TigerAce1945 | Italian Artillery Pack | thing:7257211 | Cannone da 90/53 (Italian heavy flak) |
| TigerAce1945 | Japanese Artillery Pack | thing:5759284 | Type 88 75 mm AA gun (Japanese heavy flak) |

The Lynx, Ho-Ha, Fiat 508 CM, Kurogane, Volvo TPV, Austin Tilly, AS42 Sahariana and the GAZ-AAA's quad Maxim mount are original meshes built by
`tools/blender_model.py`; the Ha-Go, Ho-Ni I, Strv m/38, m/42, Pvkv m/43, Lvkv fm/43, the Type 98 and Laffly AA lorries, all motorcycles,
machine guns and mortars, the Bofors 40 mm, Type 98 20 mm, the QF 3.7-inch AA gun (from public-domain photographs) and the French, Japanese, Swedish, Italian and US towed guns by `tools/blender_kit.py`.
Aircraft are procedural (`tools/ww2_air.py`) and not covered by this file.

Paint and finish colours (camouflage, gun metal, wood, leather, rubber per army) follow `docs/FINISH_REFERENCE.md`; parts are tagged
with their finish in `tools/blender_kit.py` (`with fin("wood"):`) and coloured by `FINISH` / `FINISH_BY` in `tools/ww2_import.py`.

## Small arms traced from photographs

The rifles, sub-machine guns, machine guns and snipers listed here are traced from side-on photographs on Wikimedia Commons
(`tools/trace_gun.py`, photo notes in `tools/gun_refs.py`). Only public-domain and CC0 photos are used, so the models carry no
licence obligations; the sources are listed as a courtesy. The photos aren't shipped; the models are built from their outlines.
Telescopes on the Kar98k, Mosin, No. 4, Springfield and Lebel snipers, bolt handles, and magazines missing from a photo are modelled in
`tools/blender_guns.py`. Guns not listed are hand-built there from published dimensions.

| Model | Photo (Wikimedia Commons) | Author | Licence |
|---|---|---|---|
| wpn_lmg_anglo_american | [Army Heritage Museum B.A.R..jpg](https://commons.wikimedia.org/wiki/File:Army_Heritage_Museum_B.A.R..jpg) | United States Army | Public domain |
| wpn_lmg_central_european | [Digital Museum MG 34 Right.jpg](https://commons.wikimedia.org/wiki/File:Digital_Museum_MG_34_Right.jpg) | Armémuseum (The Swedish Army Museum) | Public domain |
| wpn_lmg_french (FM 24/29; from a German recognition drawing) | [D50-2 Nr 115 (f) (1941-01-02) 7,5 mm leichtes Maschinengewehr 115 (f) - Fusil-mitrailleur Mle 1924 (Bild).png](https://commons.wikimedia.org/wiki/File:D50-2_Nr_115_%28f%29_%281941-01-02%29_7%2C5_mm_leichtes_Maschinengewehr_115_%28f%29_-_Fusil-mitrailleur_Mle_1924_%28Bild%29.png) | Oberkommando des Heeres (D50-2, 1941) | Public domain |
| wpn_lmg_low_countries (FN Browning FM 30; traced from its sibling, the Swedish Kg m/21) | [Swedish Kg M1921 Right.jpg](https://commons.wikimedia.org/wiki/File:Swedish_Kg_M1921_Right.jpg) | Armémuseum (The Swedish Army Museum) | Public domain |
| wpn_lmg_nordic | [Swedish Kg M1937 Left.jpg](https://commons.wikimedia.org/wiki/File:Swedish_Kg_M1937_Left.jpg) | Armémuseum (The Swedish Army Museum) | Public domain |
| wpn_lmg_south_american | [Madsen light machine gun 1.JPG](https://commons.wikimedia.org/wiki/File:Madsen_light_machine_gun_1.JPG) | MKFI | Public domain |
| wpn_marksman_anglo_american (Springfield M1903A4; scope and bent bolt modelled) | [M1903 Springfield - USA - 30-06 - Armémuseum.jpg](https://commons.wikimedia.org/wiki/File:M1903_Springfield_-_USA_-_30-06_-_Arm%C3%A9museum.jpg) | Armémuseum (The Swedish Army Museum) | Public domain |
| wpn_marksman_french (Lebel M1886/93; APX scope modelled) | [Lebel Model 1886-93 Rifle-NMAH-JN2016-02613.jpg](https://commons.wikimedia.org/wiki/File:Lebel_Model_1886-93_Rifle-NMAH-JN2016-02613.jpg) | The Smithsonian Institution | Public domain |
| wpn_marksman_nordic (Gevär m/41 sniper) | [Gevär m-1941 m kikarsikte - 6,5x55mm - Armémuseum.jpg](https://commons.wikimedia.org/wiki/File:Gev%C3%A4r_m-1941_m_kikarsikte_-_6%2C5x55mm_-_Arm%C3%A9museum.jpg) | Armémuseum (The Swedish Army Museum) | Public domain |
| wpn_rifle_anglo_american | [M1 Garand rifle - USA - 30-06 - Armémuseum.jpg](https://commons.wikimedia.org/wiki/File:M1_Garand_rifle_-_USA_-_30-06_-_Arm%C3%A9museum.jpg) | Armémuseum (The Swedish Army Museum) | Public domain |
| wpn_rifle_central_european (rifle; the Kar98k ZF 39 sniper) | [Kar 98K - AM.033696.jpg](https://commons.wikimedia.org/wiki/File:Kar_98K_-_AM.033696.jpg) | Armémuseum (The Swedish Army Museum) | Public domain |
| wpn_rifle_eastern_european (rifle; the Mosin PU sniper) | [Mosin-Nagant m91-30 sniper.JPG](https://commons.wikimedia.org/wiki/File:Mosin-Nagant_m91-30_sniper.JPG) | MKFI | Public domain |
| wpn_rifle_mediterranean (Carcano M1891) | [Reterni Carcano Model 1891-NMAH-AHB2015q032184.jpg](https://commons.wikimedia.org/wiki/File:Reterni_Carcano_Model_1891-NMAH-AHB2015q032184.jpg) | The Smithsonian Institution | Public domain |
| wpn_rifle_nordic (Gevär m/38) | [Gevär m-1938 - 6,5x55mm - ombyggd m-1896 - Armémuseum.jpg](https://commons.wikimedia.org/wiki/File:Gev%C3%A4r_m-1938_-_6%2C5x55mm_-_ombyggd_m-1896_-_Arm%C3%A9museum.jpg) | Armémuseum (The Swedish Army Museum) | Public domain |
| wpn_rifle_north_african (rifle; the No. 4 (T) sniper) | [Lee-Enfield No 4 Mk I (1943) - AM.032027.jpg](https://commons.wikimedia.org/wiki/File:Lee-Enfield_No_4_Mk_I_(1943)_-_AM.032027.jpg) | Armémuseum (The Swedish Army Museum) | Public domain |
| wpn_smg_anglo_american | [ThomsonSubmachineGun1928A1.png](https://commons.wikimedia.org/wiki/File:ThomsonSubmachineGun1928A1.png) | en:http://en.wikipedia.org/wiki/User:Mytwocents | Public domain |
| wpn_smg_eastern_european | [PPsh-41 at the National Museum of Scotland.jpg](https://commons.wikimedia.org/wiki/File:PPsh-41_at_the_National_Museum_of_Scotland.jpg) | 501ghost | CC0 |
| wpn_smg_french | [MAS-38.jpg](https://commons.wikimedia.org/wiki/File:MAS-38.jpg) | Springfield Armoury | Public domain |
| wpn_smg_mediterranean | [Beretta 38.jpg](https://commons.wikimedia.org/wiki/File:Beretta_38.jpg) | Gerd 72 (talk) | Public domain |
| wpn_smg_nordic (a Finnish Suomi M/31, of which the Kpist m/37-39 is the licence-built version) | [Suomi M31 Rajamuseo.JPG](https://commons.wikimedia.org/wiki/File:Suomi_M31_Rajamuseo.JPG) | MKFI | Public domain |
| wpn_smg_north_african | [STEN MK II submachinegun.png](https://commons.wikimedia.org/wiki/File:STEN_MK_II_submachinegun.png) | U.S. Bureau of Alcohol, Tobacco, Firearms and Explosives | Public domain |
| wpn_smg_central_european (MP 40, stock folded) | [Maschinen Pistole 40, Germany, c. 1940 - Glenbow Museum - DSC00835.JPG](https://commons.wikimedia.org/wiki/File:Maschinen_Pistole_40%2C_Germany%2C_c._1940_-_Glenbow_Museum_-_DSC00835.JPG) | Daderot (Glenbow Museum) | CC0 |
| wpn_rifle_low_countries (Mauser M1889; from a German recognition sheet) | [D50-1 Nr 261 (b) (1941-12-01) Gewehr 261 (b) - Fusil Mauser Model 1889 (Bild).png](https://commons.wikimedia.org/wiki/File:D50-1_Nr_261_%28b%29_%281941-12-01%29_Gewehr_261_%28b%29_-_Fusil_Mauser_Model_1889_%28Bild%29.png) | Heereswaffenamt (D50-1, 1941) | Public domain |
| wpn_lmg_east_asian (Type 99 LMG) | [Type99LMG.JPG](https://commons.wikimedia.org/wiki/File:Type99LMG.JPG) | US War Department | Public domain |
| wpn_rifle_east_asian, wpn_marksman_east_asian (Arisaka Type 38 pattern; the photo is the Italian-built Type I) | [Type I Rifle.jpg](https://commons.wikimedia.org/wiki/File:Type_I_Rifle.jpg) | Jrm wa (English Wikipedia) | Public domain |
