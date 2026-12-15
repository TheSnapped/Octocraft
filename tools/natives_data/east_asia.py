"""The native states of East and South-East Asia, 1850-1880: the southern and frontier provinces of Qing
China, Tibet, Xinjiang (Yaqub Beg's Yettishar and Qing Dzungaria), the Inner Mongol banners, Joseon Korea, Ryukyu, Dai Nam (Vietnam), Cambodia, the Lao kingdoms, Siam and Lanna, Konbaung Burma and the
Shan states, the Malay sultanates, Aceh and the Sumatran sultanates, Java, Bali and Lombok, Sulawesi, the Moluccas,
Brunei, Sulu and Mindanao.

The Chinese heartland and Japan (but for the Ainu, natives.py, and Ryukyu) have no natives since 2026-12-14: that land is
left open for players (Tribes.RETIRED clears the old ones from saves).

Chinese, Korean and Vietnamese cities build in the Chinese town style ("sinic"); the Buddhist and Muslim kingdoms of South-East Asia in teak on stilts ("seasian"); Tibetan towns, terraced
and flat-roofed, as "pueblo"; the oases of the Tarim as "persian"; the banners of the steppe as "mongol". The national
works stand where they stood; trading houses in the treaty ports and entrepots.

Where the cities stand thick (the Javanese courts) a few pairs are closer than the
native spacing on purpose.
"""
from collections import OrderedDict

C, T = "city", "town"
TH = "trading_house"

REGIONS = OrderedDict([
    ("East Asia: Qing China", {
        "qing_fujian": ("Qing Fujian and Taiwan", "sinic", [
            ("Fuzhou", 119.3, 26.08, C, [TH]),                                    # Foochow, treaty port 1842; the tea trade
            ("Amoy", 118.09, 24.49, T, [TH]),
            ("Yanping", 118.17, 26.64),
            ("Tingzhou", 116.36, 25.84),
            ("Longyan", 117.03, 25.08),
            ("Tainan", 120.22, 23.0, T),                                          # the prefectural city of Taiwan
            ("Changhua", 120.54, 24.08),
            ("Bangka", 121.5, 25.04, T)], 45),                                    # Taipei
        "qing_guangdong": ("Qing Guangdong", "sinic", [
            ("Canton", 113.26, 23.13, C, [TH]),
            ("Huizhou (Guangdong)", 114.41, 23.11),
            ("Shaozhou", 113.6, 24.81, T),
            ("Chaozhou", 116.63, 23.66, T),
            ("Jiaying", 116.12, 24.29),
            ("Gaozhou", 110.92, 21.92),
            ("Leizhou", 110.08, 20.91),
            ("Qiongzhou", 110.35, 19.98, T)], 50),                                # Hainan
        "qing_guangxi": ("Qing Guangxi", "sinic", [
            ("Guilin", 110.29, 25.27, C),
            ("Liuzhou", 109.41, 24.33, T),
            ("Wuzhou", 111.28, 23.48, T),
            ("Jintian", 110.12, 23.47),                                           # where the Taiping rose, 1851
            ("Nanning", 108.37, 22.82, T),
            ("Taiping", 107.36, 22.4),
            ("Baise", 106.62, 23.9)], 55),
        "qing_yunnan": ("Qing Yunnan", "sinic", [
            ("Kunming", 102.71, 25.04, C),
            ("Dongchuan", 103.18, 26.08, T, ["works"]),                           # the copper mines
            ("Zhaotong", 103.72, 27.34),
            ("Chuxiong", 101.54, 25.03),
            ("Lin'an", 102.82, 23.62, T),
            ("Kaihua", 104.24, 23.37),
            ("Pu'er", 101.04, 23.06, T)], 60),                                    # the tea
        "pingnan": ("Pingnan Sultanate (Panthay)", "sinic", [
            ("Dali", 100.16, 25.69, C),                                           # Du Wenxiu's capital, 1856-1872
            ("Lijiang", 100.23, 26.87),
            ("Shunning", 99.9, 24.6),
            ("Tengyue", 98.49, 25.02)], 60),
        "qing_guizhou": ("Qing Guizhou", "sinic", [
            ("Guiyang", 106.71, 26.58, C),
            ("Zunyi", 106.93, 27.73, T),
            ("Dading", 105.6, 27.14),
            ("Xingyi", 104.9, 25.09),
            ("Tongren", 109.19, 27.72),
            ("Liping", 109.13, 26.23)], 55),
        "qing_manchuria": ("Qing Manchuria", "sinic", [
            ("Mukden", 123.43, 41.8, C),
            ("Newchwang", 122.3, 40.68, T, [TH]),                                 # treaty port 1861 (Yingkou)
            ("Jilin", 126.55, 43.84, T),
            ("Hulan", 126.6, 45.98),
            ("Qiqihar", 123.92, 47.35, T),
            ("Mergen", 125.22, 49.18),
            ("Aigun", 127.5, 50.25),
            ("Sanxing", 129.56, 46.32),
            ("Ningguta", 129.47, 44.35),
            ("Hunchun", 130.36, 42.86)], 70),
    }),
    ("East Asia: Mongolia, Tibet and Xinjiang", {
        "inner_mongols": ("Inner Mongol Banners", "mongol", [
            ("Guihua", 111.65, 40.82, T),                                         # Kokekhota
            ("Baotou", 109.84, 40.66),
            ("Ejen Khoroo", 109.73, 39.45),                                       # Ordos: the shrine of Chinggis Khan
            ("Alashan", 105.67, 38.84),
            ("Chakhar", 113.8, 42.2),
            ("Dolon Nor", 116.47, 42.2),
            ("Ujumchin", 116.8, 45.5),
            ("Juu Uda", 118.96, 42.27),
            ("Khorchin", 122.27, 43.62),
            ("Barga", 119.74, 49.21)], 130),                                      # Hailar
        "tibet": ("Ganden Phodrang (Tibet)", "pueblo", [
            ("Lhasa", 91.13, 29.65, C),
            ("Shigatse", 88.88, 29.27, T),                                        # Tashilhunpo
            ("Gyantse", 89.6, 28.92, T),
            ("Tingri", 87.12, 28.65),
            ("Purang", 81.18, 30.3),
            ("Gartok", 80.4, 31.75),
            ("Nagqu", 92.05, 31.48),
            ("Kongpo", 94.36, 29.65)], 110),
        "kham": ("Kham", "pueblo", [
            ("Chamdo", 97.17, 31.14, T),
            ("Derge", 98.58, 31.8, T),                                            # the printing house
            ("Jyekundo", 97.0, 33.0),
            ("Batang", 99.1, 30.0),
            ("Litang", 100.27, 30.0),
            ("Dajianlu", 101.96, 30.05, T)], 100),                                # the tea-horse market
        "yettishar": ("Yettishar (Kashgaria)", "persian", [
            ("Kashgar", 75.99, 39.47, C),                                         # Yaqub Beg's capital, 1865-1877
            ("Yarkand", 77.24, 38.42, T),
            ("Khotan", 79.92, 37.11, T),
            ("Keriya", 81.67, 36.85),
            ("Maralbashi", 79.07, 39.78),
            ("Aksu", 80.26, 41.17, T),
            ("Kucha", 82.96, 41.72),
            ("Korla", 86.15, 41.76),
            ("Charklik", 88.17, 39.02),
            ("Turfan", 89.18, 42.95, T)], 90),
        "dzungaria": ("Qing Dzungaria", "sinic", [
            ("Urumqi", 87.62, 43.82, T),
            ("Manas", 86.22, 44.3),
            ("Gucheng", 89.59, 44.02),
            ("Barkol", 93.0, 43.6),
            ("Hami", 93.51, 42.83, T),                                            # the Kumul khans
            ("Kulja", 81.32, 43.92, T),                                           # Ili; Russian 1871-1881
            ("Jinghe", 82.9, 44.6),
            ("Tarbagatai", 82.98, 46.75)], 90),
    }),
    ("East Asia: Korea and Japan", {
        "joseon": ("Joseon", "sinic", [
            ("Hanseong", 126.98, 37.57, C, ["school"]),                           # the Sungkyunkwan
            ("Gaeseong", 126.55, 37.97, T),                                       # ginseng
            ("Pyongyang", 125.75, 39.02, C),
            ("Uiju", 124.53, 40.2, T),                                            # the border market
            ("Kanggye", 126.6, 40.97),
            ("Hamhung", 127.54, 39.92, T),
            ("Gyeongseong", 129.6, 41.6),
            ("Wonju", 127.95, 37.34),
            ("Gangneung", 128.9, 37.75),
            ("Gongju", 127.12, 36.46, T),
            ("Jeonju", 127.15, 35.82, T),
            ("Naju", 126.71, 35.02),
            ("Daegu", 128.6, 35.87, T),
            ("Jinju", 128.08, 35.18),
            ("Dongnae", 129.08, 35.21, T, [TH]),                                  # the Japan house at Busan
            ("Jeju", 126.53, 33.48)], 50),
        "ryukyu": ("Ryukyu Kingdom", "sinic", [
            ("Shuri", 127.72, 26.22, T)], 30),
    }),
    ("South-East Asia: Mainland kingdoms", {
        "dai_nam": ("Dai Nam (Annam)", "sinic", [
            ("Hue", 107.58, 16.46, C, ["school"]),                                # the Quoc Tu Giam
            ("Dong Hoi", 106.6, 17.47),
            ("Vinh", 105.68, 18.67, T),
            ("Hoi An", 108.33, 15.88, T),
            ("Quang Ngai", 108.8, 15.12),
            ("Qui Nhon", 109.1, 13.9, T),                                         # the Binh Dinh citadel
            ("Nha Trang", 109.15, 12.25),
            ("Phan Thiet", 108.1, 10.95),
            ("Gia Dinh", 106.69, 10.78, C, [TH]),                                 # Saigon
            ("Vinh Long", 105.97, 10.25),
            ("Chau Doc", 105.12, 10.7)], 60),
        "tonkin": ("Dai Nam (Tonkin)", "sinic", [
            ("Hanoi", 105.85, 21.03, C),
            ("Nam Dinh", 106.17, 20.42, T),
            ("Thanh Hoa", 105.78, 19.8, T),
            ("Lang Son", 106.76, 21.85),
            ("Cao Bang", 106.25, 22.67),
            ("Tuyen Quang", 105.22, 21.82),
            ("Lao Cai", 103.97, 22.48)], 55),                                     # the Black Flags
        "cambodia": ("Kingdom of Cambodia", "seasian", [
            ("Phnom Penh", 104.92, 11.56, C),                                     # the capital from 1866 (Oudong before)
            ("Kampot", 104.18, 10.62),
            ("Pursat", 103.92, 12.54),
            ("Kampong Thom", 104.89, 12.71),
            ("Kratie", 106.02, 12.49)], 70),
        "lao": ("Lao Kingdoms", "seasian", [
            ("Luang Prabang", 102.13, 19.89, C),
            ("Muang Sing", 101.15, 21.18),
            ("Sam Neua", 104.05, 20.42),
            ("Vientiane", 102.6, 17.97, T),
            ("Savannakhet", 104.75, 16.55),
            ("Champasak", 105.87, 14.9, T),
            ("Attapeu", 106.83, 14.8),
            ("Stung Treng", 105.97, 13.52)], 80),
        "siam": ("Siam", "seasian", [
            ("Bangkok", 100.5, 13.75, C, [TH, "school"]),
            ("Ayutthaya", 100.57, 14.35, T),
            ("Phetchaburi", 99.95, 13.11),
            ("Chanthaburi", 102.1, 12.61),
            ("Nakhon Ratchasima", 102.1, 14.97, T),                               # Korat
            ("Nakhon Sawan", 100.12, 15.7),
            ("Phitsanulok", 100.26, 16.82, T),
            ("Tak", 99.13, 16.88),
            ("Ubon", 104.86, 15.23),
            ("Battambang", 103.2, 13.1, T),
            ("Siem Reap", 103.86, 13.4)], 70),                                    # Angkor
        "siam_south": ("Siam (Southern Provinces)", "seasian", [
            ("Chumphon", 99.18, 10.5),
            ("Chaiya", 99.27, 9.38),
            ("Nakhon Si Thammarat", 99.96, 8.43, T),
            ("Songkhla", 100.59, 7.2, T),
            ("Phuket", 98.36, 7.95)], 70),                                        # tin
        "lanna": ("Lanna (Chiang Mai)", "seasian", [
            ("Chiang Mai", 98.99, 18.79, C),
            ("Lampang", 99.49, 18.29),
            ("Nan", 100.78, 18.78, T),
            ("Mae Hong Son", 97.97, 19.3)], 70),
        "konbaung": ("Konbaung Burma", "seasian", [
            ("Mandalay", 96.08, 21.98, C, ["school"]),                            # Mindon's royal city, 1857
            ("Shwebo", 95.7, 22.57),
            ("Katha", 96.33, 24.17),
            ("Pagan", 94.86, 21.17, T),
            ("Minhla", 94.93, 20.15),
            ("Meiktila", 95.86, 20.88),
            ("Pyinmana", 96.2, 19.74)], 70),
        "lower_burma": ("Lower Burma (Pegu and Arakan)", "seasian", [
            ("Rangoon", 96.16, 16.8, C, [TH]),                                    # the Shwedagon
            ("Bassein", 94.73, 16.78),
            ("Prome", 95.22, 18.82, T),
            ("Toungoo", 96.43, 18.94, T),
            ("Moulmein", 97.63, 16.49, T, [TH]),                                  # the teak trade
            ("Tavoy", 98.19, 14.08),
            ("Mergui", 98.62, 12.45),
            ("Mrauk U", 93.19, 20.6)], 70),
        "shan": ("Shan States", "seasian", [
            ("Hsipaw", 97.3, 22.62, T),
            ("Hsenwi", 97.97, 23.3),
            ("Yawnghwe", 96.96, 20.66),
            ("Mong Nai", 97.95, 20.5, T),
            ("Kengtung", 99.6, 21.29, T),
            ("Chiang Hung", 100.8, 22.0)], 80),                                   # Sipsongpanna
    }),
    ("South-East Asia: Malay world and the islands", {
        "johor": ("Johor", "seasian", [
            ("Johor Bahru", 103.75, 1.52, T),
            ("Riau", 104.5, 1.0)], 70),                                           # Riau-Lingga, on Bintan
        "pahang": ("Pahang", "seasian", [
            ("Pekan", 103.39, 3.49, T),
            ("Temerloh", 102.42, 3.45)], 80),
        "terengganu": ("Terengganu", "seasian", [("Kuala Terengganu", 103.12, 5.3, T)], 80),
        "kelantan": ("Kelantan", "seasian", [("Kota Bharu", 102.24, 6.1, T)], 70),
        "patani": ("Patani", "seasian", [("Patani", 101.25, 6.87, T)], 60),
        "kedah": ("Kedah", "seasian", [("Alor Setar", 100.37, 6.12, T)], 70),
        "perak": ("Perak", "seasian", [("Kuala Kangsar", 100.93, 4.77, T)], 80),
        "selangor": ("Selangor", "seasian", [("Klang", 101.45, 3.04, T)], 70),                 # the royal seat; Kuala Lumpur tin upriver
        "negeri_sembilan": ("Negeri Sembilan", "seasian", [("Sri Menanti", 102.04, 2.73)], 60),
        "aceh": ("Aceh Sultanate", "seasian", [
            ("Kutaraja", 95.32, 5.55, C),
            ("Pidie", 95.96, 5.38),
            ("Pasai", 97.15, 5.18),
            ("Meulaboh", 96.13, 4.14),
            ("Tapaktuan", 97.18, 3.27)], 70),
        "east_sumatra": ("Sultanates of East Sumatra", "seasian", [
            ("Labuhan Deli", 98.68, 3.75, T),                                     # the tobacco of Deli
            ("Asahan", 99.8, 2.97),
            ("Siak", 102.05, 0.8, T),
            ("Indragiri", 102.55, -0.38)], 80),
        "minangkabau": ("Minangkabau", "seasian", [
            ("Pagaruyung", 100.62, -0.47, T),
            ("Air Bangis", 99.38, 0.2),
            ("Rao", 100.25, 0.6),
            ("Kerinci", 101.4, -2.07)], 70),
        "palembang": ("Palembang and Jambi", "seasian", [
            ("Palembang", 104.75, -2.98, C),
            ("Jambi", 103.61, -1.6, T),
            ("Muara Enim", 103.77, -3.65),
            ("Bengkulu", 102.27, -3.78),
            ("Lampung", 105.26, -5.38),
            ("Muntok", 105.2, -2.08)], 80),                                       # Bangka tin
        "mataram": ("Surakarta and Yogyakarta", "seasian", [
            ("Surakarta", 110.82, -7.57, C),
            ("Yogyakarta", 110.36, -7.8, C),
            ("Kediri", 112.01, -7.82, T)], 45),
        "java_pasisir": ("Pasisir and East Java", "seasian", [
            ("Semarang", 110.42, -7.0, T, [TH]),
            ("Rembang", 111.34, -6.72),
            ("Surabaya", 112.74, -7.27, C),
            ("Sumenep", 113.86, -7.01, T),                                        # Madura
            ("Malang", 112.63, -7.98),
            ("Banyuwangi", 114.33, -8.22)], 45),
        "sunda": ("Sunda and Bantam", "seasian", [
            ("Bantam", 106.15, -6.12, T),
            ("Buitenzorg", 106.8, -6.6, T),                                       # the hinterland of Batavia
            ("Bandung", 107.61, -6.91, T),
            ("Cirebon", 108.55, -6.72, T),
            ("Banyumas", 109.3, -7.51)], 45),
        "bali": ("Bali and Lombok", "seasian", [
            ("Klungkung", 115.4, -8.54, T),                                       # the Dewa Agung
            ("Buleleng", 115.09, -8.15),
            ("Cakranegara", 116.14, -8.59, T)], 50),                              # the Balinese rajas of Lombok
        "bima": ("Bima and Sumbawa", "seasian", [
            ("Bima", 118.72, -8.46, T),
            ("Sumbawa", 117.42, -8.5)], 60),
        "gowa": ("Gowa (Makassar)", "seasian", [
            ("Gowa", 119.46, -5.2, T)], 70),
        "bugis": ("Bugis Kingdoms", "seasian", [
            ("Bone", 120.33, -4.54, T),
            ("Pare-Pare", 119.63, -4.01)], 70),
        "buton": ("Buton", "seasian", [("Bau-Bau", 122.62, -5.46, T)], 50),
        "minahasa": ("Minahasa and Gorontalo", "seasian", [
            ("Manado", 124.87, 1.45, T),
            ("Gorontalo", 123.06, 0.54)], 60),
        "ternate": ("Ternate", "seasian", [
            ("Ternate", 127.36, 0.8, T),
            ("Tobelo", 127.98, 1.72)], 60),
        "tidore": ("Tidore", "seasian", [("Weda", 127.87, 0.35)], 60),
        "ambon": ("Ambon", "seasian", [("Ambon", 128.2, -3.68, T)], 40),
        "brunei": ("Brunei", "seasian", [("Brunei", 114.94, 4.88, T, [TH])], 80),
        "sulu": ("Sulu Sultanate", "seasian", [
            ("Jolo", 121.0, 6.04, T),
            ("Sandakan", 118.07, 5.84)], 60),
        "maguindanao": ("Maguindanao", "seasian", [("Cotabato", 124.25, 7.22, T)], 70),
        "lanao": ("Maranao (Lanao)", "seasian", [("Dansalan", 124.29, 8.0)], 50),
    }),
])

EXTEND = {
    "khalkha": [("Erdene Zuu", 102.84, 47.2), ("Maimaicheng", 106.45, 50.35)],   # Karakorum's monastery; the Kyakhta trade
    "oirat": [("Ulaangom", 92.07, 49.98), ("Tsaidam", 96.0, 36.6), ("Kokonor", 100.1, 37.45)],
    "igorot": [("Apayao", 121.1, 18.05), ("Caraballo", 121.4, 16.0)],
}
