"""West Asia and Central Asia (2026-12-13): Ottoman Asia, Arabia and the Gulf, Qajar Persia, Afghanistan and the
Central Asian khanates, as native states (see natives_data/__init__.py for the format)."""
from collections import OrderedDict

REGIONS = OrderedDict([
    ("West Asia: Anatolia and the Levant", OrderedDict([
        ("aydin", ("Aydin (Smyrna)", "islamic", [
            ("Smyrna", 27.2, 38.42, "city", ["hamam", "trading_house"]),
            ("Aydin", 27.84, 37.85, "town"),
            ("Denizli", 29.09, 37.78),
        ], 55)),
        ("hudavendigar", ("Hudavendigar (Bursa)", "islamic", [
            ("Bursa", 29.06, 40.19, "city", ["silk_mill", "hamam"]),
            ("Balikesir", 27.89, 39.65),
            ("Kutahya", 29.98, 39.42, "town", ["works"]),
        ], 55)),
        ("karaman", ("Konya and Adana", "islamic", [
            ("Konya", 32.49, 37.87, "city", ["hamam"]),
            ("Antalya", 30.72, 36.93, "town"),
            ("Karaman", 33.22, 37.18),
            ("Adana", 35.32, 37.0, "town", ["works"]),
        ], 60)),
        ("ankara_sivas", ("Ankara and Sivas", "islamic", [
            ("Ankara", 32.85, 39.93, "town", ["works"]),
            ("Yozgat", 34.81, 39.82),
            ("Kayseri", 35.49, 38.72, "town", ["works"]),
            ("Sivas", 37.02, 39.75, "town", ["hamam"]),
            ("Tokat", 36.55, 40.31, "town"),
            ("Samsun", 36.3, 41.25),
        ], 55)),
        ("erzurum", ("Erzurum and Trebizond", "islamic", [
            ("Erzurum", 41.27, 39.9, "city", ["hamam"]),
            ("Trebizond", 39.73, 40.97, "town", ["trading_house"]),
            ("Erzincan", 39.49, 39.75),
            ("Kars", 43.1, 40.6, "town"),
            ("Van", 43.42, 38.48, "town"),
            ("Bitlis", 42.11, 38.4),
        ], 55)),
        ("diyarbekir", ("Diyarbekir", "islamic", [
            ("Diyarbakir", 40.23, 37.91, "town", ["hamam"]),
            ("Malatya", 38.31, 38.35),
            ("Urfa", 38.79, 37.16, "town"),
            ("Antep", 37.38, 37.06, "town"),
        ], 55)),
        ("avshar", ("Avshar Turkmen", "desert", [("Uzunyayla", 36.5, 38.48)], 80)),
        ("aleppo", ("Aleppo", "islamic", [
            ("Aleppo", 37.16, 36.2, "city", ["hamam", "trading_house"]),
            ("Latakia", 35.85, 35.52),
            ("Deir ez-Zor", 40.14, 35.33),
        ], 60)),
        ("damascus", ("Damascus", "islamic", [
            ("Damascus", 36.29, 33.51, "city", ["hamam", "works"]),
            ("Homs", 36.72, 34.73, "town"),
            ("Beirut", 35.53, 33.88, "town", ["trading_house"]),
            ("Tadmur", 38.27, 34.56),
        ], 55)),
        ("jerusalem", ("Jerusalem and Palestine", "islamic", [
            ("Jerusalem", 35.22, 31.78, "town", ["hamam"]),
            ("Acre", 35.11, 32.92, "town"),
            ("Gaza", 34.48, 31.5),
            ("Karak", 35.7, 31.18),
        ], 45)),
        ("druze", ("Druze of the Hauran", "islamic", [("Suwayda", 36.57, 32.71)], 45)),
        ("bani_sakhr", ("Bani Sakhr", "desert", [("Balqa", 36.2, 31.9)], 80)),
        ("huwaytat", ("Huwaytat", "desert", [("Ma'an", 35.73, 30.2)], 110)),
    ])),
    ("West Asia: Mesopotamia and the Gulf", OrderedDict([
        ("baghdad", ("Baghdad", "islamic", [
            ("Baghdad", 44.36, 33.31, "city", ["hamam", "trading_house"]),
            ("Samarra", 43.88, 34.2),
            ("Hit", 42.83, 33.64),
            ("Karbala", 44.02, 32.62, "town"),
            ("Najaf", 44.32, 32.0, "town", ["school"]),
            ("Samawa", 45.29, 31.31),
            ("Khanaqin", 45.38, 34.35),
        ], 60)),
        ("mosul", ("Mosul", "islamic", [
            ("Mosul", 43.13, 36.34, "city", ["works"]),
            ("Kirkuk", 44.39, 35.47, "town"),
        ], 60)),
        ("basra", ("Basra", "islamic", [
            ("Basra", 47.82, 30.51, "city", ["trading_house"]),
            ("Amara", 47.15, 31.84),
        ], 55)),
        ("muntafiq", ("Muntafiq", "desert", [("Suq al-Shuyukh", 46.46, 30.89)], 90)),
        ("dhafir", ("Dhafir", "desert", [("Southern Desert", 45.6, 29.9)], 120)),
        ("banu_kab", ("Banu Ka'b", "desert", [("Fallahiyeh", 48.66, 30.65)], 70)),
        ("kuwait", ("Sheikhdom of Kuwait", "islamic", [("Kuwait", 47.98, 29.33, "town", ["trading_house"])], 60)),
        ("bahrain", ("Bahrain", "islamic", [("Manama", 50.55, 26.17, "town", ["trading_house"])], 30)),
        ("qatar", ("Qatar", "islamic", [("Doha", 51.48, 25.28, "town")], 60)),
        ("bani_yas", ("Bani Yas (Abu Dhabi and Dubai)", "islamic", [
            ("Abu Dhabi", 54.45, 24.42, "town"),
            ("Dubai", 55.32, 25.22),
            ("Liwa", 53.8, 23.12),
        ], 70)),
        ("qawasim", ("Qawasim", "islamic", [
            ("Ras al-Khaimah", 55.98, 25.76, "town"),
            ("Lengeh", 54.9, 26.58),
        ], 50)),
        ("oman", ("Sultanate of Muscat and Oman", "islamic", [
            ("Muscat", 58.55, 23.57, "city", ["trading_house"]),
            ("Nizwa", 57.53, 22.93, "town"),
            ("Sohar", 56.7, 24.33, "town"),
            ("Sur", 59.5, 22.55, "town"),
            ("Ibra", 58.53, 22.69),
            ("Buraimi", 55.78, 24.25),
            ("Salalah", 54.1, 17.05),
        ], 70)),
    ])),
    ("West Asia: Arabia", OrderedDict([
        ("hejaz", ("Hejaz (Sharifate of Mecca)", "islamic", [
            ("Mecca", 39.83, 21.42, "city", ["school", "hamam"]),
            ("Medina", 39.61, 24.47, "city", ["school"]),
            ("Jeddah", 39.23, 21.5, "town", ["trading_house"]),
            ("Ta'if", 40.41, 21.27, "town"),
            ("Yanbu", 38.1, 24.1),
            ("Al-Ula", 37.92, 26.62),
            ("Tabuk", 36.57, 28.38),
        ], 60)),
        ("harb", ("Harb", "desert", [("Rabigh", 39.06, 22.8)], 100)),
        ("utaybah", ("Utaybah", "desert", [("Al-Muwayh", 41.75, 22.43)], 130)),
        ("najd", ("Emirate of Najd (Al Saud)", "islamic", [
            ("Riyadh", 46.72, 24.69, "town"),
            ("Majma'ah", 45.34, 25.9),
            ("Hotat Bani Tamim", 46.84, 23.49),
            ("Sulayyil", 45.58, 20.46),
        ], 70)),
        ("al_murrah", ("Al Murrah", "desert", [("Jabrin", 49.6, 23.3)], 130)),
        ("asir", ("Asir", "islamic", [
            ("Abha", 42.5, 18.22, "town"),
            ("Jizan", 42.6, 16.9),
        ], 55)),
        ("yemen", ("Yemen", "islamic", [
            ("Sana'a", 44.21, 15.35, "city", ["hamam"]),
            ("Sa'dah", 43.76, 16.94, "town"),
            ("Marib", 45.32, 15.46),
            ("Ta'izz", 44.02, 13.58, "town"),
            ("Zabid", 43.32, 14.2, "town", ["school"]),
            ("Hodeidah", 42.98, 14.8, "town", ["trading_house"]),
        ], 55)),
        ("aden_hinterland", ("Sultanates of the Aden Hinterland", "islamic", [
            ("Lahij", 44.88, 13.06, "town"),
            ("Nisab", 46.08, 14.52),
        ], 60)),
        ("hadramawt", ("Hadramawt", "islamic", [
            ("Mukalla", 49.12, 14.57, "town", ["trading_house"]),
            ("Shibam", 48.63, 15.93, "town"),
            ("Tarim", 49.0, 16.05, "town", ["school"]),
        ], 60)),
        ("mahra", ("Mahra Sultanate", "islamic", [
            ("Qishn", 51.68, 15.45),
            ("Hadibu", 54.0, 12.62),
        ], 60)),
    ])),
    ("West Asia: Persia", OrderedDict([
        ("qajar", ("Qajar Persia", "persian", [
            ("Tehran", 51.42, 35.69, "city", ["hamam"]),
            ("Qazvin", 50.0, 36.27, "town"),
            ("Qom", 50.88, 34.64, "town", ["school"]),
            ("Kashan", 51.44, 33.98, "town", ["works"]),
            ("Isfahan", 51.67, 32.65, "city", ["hamam", "works"]),
            ("Hamadan", 48.51, 34.8, "town"),
            ("Zanjan", 48.48, 36.67),
            ("Kermanshah", 47.07, 34.31, "town"),
            ("Semnan", 53.39, 35.57),
            ("Rasht", 49.58, 37.28, "town", ["silk_mill"]),
            ("Chalus", 51.42, 36.65),
            ("Sari", 53.06, 36.56, "town"),
            ("Astarabad", 54.43, 36.84, "town"),
            ("Shushtar", 48.85, 32.05, "town"),
        ], 60)),
        ("azerbaijan", ("Persian Azerbaijan", "persian", [
            ("Tabriz", 46.29, 38.08, "city", ["hamam", "works", "trading_house"]),
            ("Ardabil", 48.29, 38.25, "town"),
            ("Urmia", 45.07, 37.55, "town"),
            ("Khoy", 44.95, 38.55),
            ("Maragheh", 46.24, 37.39),
        ], 55)),
        ("fars", ("Fars", "persian", [
            ("Shiraz", 52.54, 29.6, "city", ["hamam", "works"]),
            ("Bushehr", 50.86, 28.94, "town", ["trading_house"]),
            ("Lar", 54.28, 27.68),
            ("Bandar Abbas", 56.28, 27.21, "town", ["trading_house"]),
        ], 65)),
        ("kerman", ("Kerman and Yazd", "persian", [
            ("Kerman", 57.08, 30.28, "city", ["works"]),
            ("Yazd", 54.37, 31.9, "city", ["silk_mill"]),
            ("Bam", 58.36, 29.1),
        ], 70)),
        ("khorasan", ("Khorasan", "persian", [
            ("Mashhad", 59.6, 36.3, "city", ["school", "hamam"]),
            ("Nishapur", 58.8, 36.21),
            ("Sabzevar", 57.68, 36.21),
            ("Torbat-e Heydarieh", 59.22, 35.27),
            ("Birjand", 59.21, 32.87, "town"),
            ("Sistan", 61.49, 31.03),
            ("Sarakhs", 61.16, 36.53),
        ], 65)),
        ("lurs", ("Lurs", "desert", [
            ("Khorramabad", 48.36, 33.49, "town"),
            ("Posht-e Kuh", 46.42, 33.64),
        ], 80)),
        ("bakhtiari", ("Bakhtiari", "desert", [
            ("Chaharmahal", 50.66, 32.0),
            ("Malamir", 49.87, 31.83),
        ], 90)),
        ("qashqai", ("Qashqai", "desert", [
            ("Firuzabad", 52.57, 28.84),
            ("Semirom", 51.57, 31.42),
        ], 110)),
    ])),
    ("West Asia: Afghanistan", OrderedDict([
        ("afghanistan", ("Emirate of Afghanistan", "persian", [
            ("Kabul", 69.17, 34.53, "city", ["hamam"]),
            ("Kandahar", 65.71, 31.61, "city"),
            ("Herat", 62.2, 34.35, "city", ["works"]),
            ("Jalalabad", 70.45, 34.43),
            ("Mazar-i Sharif", 67.11, 36.71, "town"),
            ("Farah", 62.12, 32.37),
            ("Qalat", 66.9, 32.1),
            ("Sabzawar", 62.15, 33.3),
        ], 60)),
        ("hazara", ("Hazara", "persian", [
            ("Bamiyan", 67.83, 34.82, "town"),
            ("Daikundi", 66.13, 33.72),
            ("Jaghori", 67.4, 33.15),
        ], 70)),
        ("aimaq", ("Aimaq", "mongol", [
            ("Chaghcharan", 65.25, 34.52),
            ("Qala-i Naw", 63.12, 34.98),
        ], 100)),
        ("badakhshan", ("Mirs of Badakhshan", "persian", [
            ("Faizabad", 70.58, 37.12, "town"),
            ("Ishkashim", 71.6, 36.72),
        ], 60)),
        ("oxus_uzbeks", ("Uzbek khanates of the Oxus", "persian", [
            ("Maimana", 64.78, 35.93, "town"),
            ("Shibarghan", 65.75, 36.67),
            ("Kunduz", 68.86, 36.73, "town"),
        ], 65)),
    ])),
    ("West Asia: Central Asian khanates", OrderedDict([
        ("bukhara", ("Emirate of Bukhara", "persian", [
            ("Bukhara", 64.42, 39.77, "city", ["school", "trading_house", "hamam"]),
            ("Samarkand", 66.96, 39.65, "city", ["school"]),
            ("Karshi", 65.79, 38.86, "town"),
            ("Shahrisabz", 66.83, 39.05, "town"),
            ("Shirabad", 67.0, 37.67),
            ("Hisar", 68.55, 38.53),
            ("Charjui", 63.58, 39.08),
            ("Kerki", 65.21, 37.84),
        ], 60)),
        ("khiva", ("Khanate of Khiva", "persian", [
            ("Khiva", 60.36, 41.38, "city", ["hamam"]),
            ("Kunya-Urgench", 59.15, 42.32),
        ], 65)),
        ("karakalpak", ("Karakalpaks", "mongol", [("Chimbay", 59.78, 42.94)], 90)),
        ("kokand", ("Khanate of Kokand", "persian", [
            ("Kokand", 70.94, 40.53, "city", ["hamam"]),
            ("Tashkent", 69.24, 41.3, "city", ["trading_house"]),
            ("Namangan", 71.67, 41.0, "town"),
            ("Andijan", 72.34, 40.78, "town"),
            ("Khujand", 69.62, 40.28, "town"),
            ("Chimkent", 69.6, 42.32),
            ("Turkestan", 68.25, 43.3, "town"),
            ("Aulie-Ata", 71.37, 42.9),
        ], 55)),
    ])),
])

EXTEND = {
    "shammar": [("Al-Jawf", 39.87, 29.81), ("Tayma", 38.55, 27.63)],
    "kurds": [
        ("Sulaymaniyah", 45.43, 35.56, "town"),
        ("Mahabad", 45.72, 36.76),
        ("Sanandaj", 47.0, 35.31, "town"),
        ("Botan", 42.19, 37.33),
        ("Quchan", 58.51, 37.1, "town"),
        ("Bojnurd", 57.33, 37.47),
    ],
    "baloch": [("Bampur", 60.46, 27.19), ("Sarhad", 61.2, 28.22), ("Geh", 60.21, 26.23), ("Saravan", 62.33, 27.37)],
    "turkmen": [("Atrek", 54.75, 37.75), ("Balkan", 54.9, 39.55), ("Tejen", 60.5, 37.38), ("Pendjeh", 62.35, 35.65)],
    "kyrgyz": [("Alai", 73.0, 39.65), ("Talas", 72.6, 42.3), ("Naryn", 76.0, 41.43)],
    "kazakh": [("Mangyshlak", 53.0, 44.3), ("Lower Syr Darya", 64.0, 45.6)],
}

# the Kurds hold towns now (Sulaymaniyah, Sanandaj, Quchan): stone and mud-brick villages rather than black tents
RESTYLE = {"kurds": "persian"}
