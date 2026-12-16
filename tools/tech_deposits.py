"""The deposits that come with the tech tree (docs/TECH_TREE.md): python tools/tech_deposits.py

Writes resource_deposit/<r>.json for oil, nickel, bauxite, chromium and tungsten. Real fields: lon, lat, radius in km, richness, and the
year each was found or first worked; a field shows on the map from that year on (0: always known). Nitrates need no file of their own:
the Atacama is in saltpetre.json.
"""
import json, os

DATA = os.path.join(os.path.dirname(os.path.abspath(__file__)), '..', 'src/main/resources/data/octocraft/resource_deposit')
D = {
    'oil': ('Oil', '#3A2A4A', [
        ('Oil Creek (Titusville)', -79.66, 41.6, 60, 1.4, 1859), ('Bradford', -78.65, 41.95, 50, 1.8, 1871), ('Lima (Ohio)', -84.1, 40.74, 70, 1.5, 1885),
        ('Petrolia (Ontario)', -82.15, 42.88, 35, 0.8, 1858), ('Los Angeles', -118.26, 34.07, 45, 1.4, 1892), ('Kern River', -118.98, 35.45, 50, 1.9, 1899),
        ('Spindletop and the Gulf coast', -94.07, 30.02, 80, 2.2, 1901), ('Glenn Pool (Oklahoma)', -96.0, 35.95, 60, 2.0, 1905), ('Cushing', -96.77, 35.98, 45, 2.2, 1912),
        ('Golden Lane (Tampico)', -97.6, 21.3, 80, 2.4, 1908), ('Pitch Lake (Trinidad)', -61.6, 10.23, 35, 1.0, 1857), ('Mene Grande (Maracaibo)', -70.93, 9.83, 60, 1.8, 1914),
        ('Talara', -81.27, -4.57, 45, 1.0, 1863), ('Comodoro Rivadavia', -67.48, -45.86, 60, 1.2, 1907),
        ('Baku', 49.9, 40.4, 70, 2.6, 0), ('Grozny', 45.69, 43.32, 50, 1.7, 1893), ('Maikop', 39.9, 44.5, 45, 1.0, 1909),
        ('Boryslav (Galicia)', 23.42, 49.28, 50, 1.6, 1853), ('Ploiesti', 25.95, 45.05, 55, 1.8, 1857), ('Wietze (Hanover)', 9.83, 52.65, 30, 0.6, 1859), ('Pechelbronn (Alsace)', 7.83, 48.94, 25, 0.5, 0),
        ('Masjed Soleyman (Persia)', 49.3, 31.94, 70, 2.5, 1908), ('Gemsa (Egypt)', 33.6, 27.65, 35, 0.7, 1909),
        ('Telaga Said (Sumatra)', 98.3, 3.95, 50, 1.5, 1885), ('Palembang', 104.0, -3.2, 60, 1.6, 1896), ('Balikpapan', 117.1, -0.9, 60, 1.6, 1897), ('Miri (Sarawak)', 113.98, 4.38, 35, 0.9, 1910),
        ('Yenangyaung (Burma)', 94.88, 20.46, 45, 1.3, 0), ('Digboi (Assam)', 95.62, 27.39, 35, 0.8, 1889), ('Echigo', 138.75, 37.55, 40, 0.7, 0), ('Okha (Sakhalin)', 142.95, 53.6, 45, 0.9, 1880), ('Yanchang (Shaanxi)', 110.0, 36.58, 35, 0.5, 1907)]),
    'nickel': ('Nickel', '#A9B39A', [
        ('Sudbury', -81.0, 46.5, 70, 2.6, 1883), ('New Caledonia', 165.4, -21.3, 90, 2.2, 1864), ('Ringerike', 10.3, 60.1, 35, 0.7, 1848), ('Evje', 7.8, 58.6, 30, 0.6, 1872),
        ('Gap Mine (Lancaster, Pennsylvania)', -76.08, 39.98, 25, 0.6, 1852), ('Schneeberg (Saxony)', 12.64, 50.6, 25, 0.5, 0)]),
    'bauxite': ('Bauxite', '#C0603A', [
        ('Les Baux and the Var (Provence)', 5.6, 43.5, 80, 2.2, 1821), ('Saline County (Arkansas)', -92.5, 34.55, 50, 2.0, 1887), ('Rome (Georgia)', -85.2, 34.33, 40, 1.0, 1883),
        ('Antrim', -6.2, 55.0, 35, 0.6, 1870), ('Bihor mountains', 22.6, 46.8, 45, 1.2, 1903), ('Istria and Dalmatia', 15.6, 44.2, 90, 1.2, 1909), ('Demerara (Guiana)', -58.3, 5.99, 60, 1.8, 1910), ('Moengo (Surinam)', -54.4, 5.62, 50, 1.8, 1915)]),
    'chromium': ('Chromium', '#7FA39B', [
        ('Bursa (Anatolia)', 29.15, 39.68, 70, 1.8, 1848), ('Fethiye', 28.8, 36.85, 60, 1.6, 1877), ('Saranovskoye (Urals)', 58.9, 58.5, 60, 1.3, 1889), ('Selukwe (Rhodesia)', 30.0, -19.67, 70, 2.3, 1906),
        ('Tiebaghi (New Caledonia)', 164.2, -20.45, 40, 1.6, 1880), ('State Line (Maryland)', -76.1, 39.72, 35, 0.7, 1827), ('Unst (Shetland)', -0.86, 60.78, 20, 0.5, 1817), ('Domokos (Thessaly)', 22.3, 39.1, 40, 0.8, 1870), ('Uskub (Macedonia)', 21.4, 42.0, 40, 0.9, 1880)]),
    'tungsten': ('Tungsten', '#5B6470', [
        ('Cornwall', -5.2, 50.2, 40, 1.0, 0), ('Zinnwald (Ore Mountains)', 13.77, 50.73, 35, 0.9, 0), ('Panasqueira (Portugal)', -7.75, 40.15, 45, 1.5, 1896), ('Tavoy (Burma)', 98.2, 14.08, 70, 2.1, 1909),
        ('Dayu (Jiangxi)', 114.36, 25.4, 80, 2.4, 1907), ('Boulder (Colorado)', -105.5, 39.97, 40, 1.3, 1900), ('Atolia (California)', -117.6, 35.3, 35, 1.2, 1905), ('Llallagua (Bolivia)', -66.6, -18.4, 55, 1.3, 1895),
        ('Wolfram Camp (Queensland)', 144.95, -17.1, 40, 1.0, 1894), ('Sangdong (Korea)', 128.83, 37.15, 35, 1.2, 1916)]),
}
for k, (name, col, fs) in D.items():
    deps = []
    for n, lon, lat, r, rich, year in fs:
        d = {'name': n, 'lon': lon, 'lat': lat, 'radius_km': r, 'richness': rich}
        if year: d['discovered'] = year
        deps.append(d)
    with open(os.path.join(DATA, k + '.json'), 'w', encoding='utf-8', newline='\n') as f:
        json.dump({'name': name, 'color': col, 'deposits': deps}, f, indent=2, ensure_ascii=False); f.write('\n')
    print(k, len(deps))
