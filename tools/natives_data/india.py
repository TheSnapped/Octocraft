"""The princely states and the cities of India, Nepal, Bhutan and Ceylon, 1850-1880, as native states in the Indian
style (natives.STYLES "princely": the indian town style's halls, havelis and temples), with the Indian works at their
historic places: the Taj Mahal at Agra, bazaars in the great trading cities, weavers' works where the cloth was famous
(Dacca muslin, Surat and Ahmedabad cotton, Benares and Kanchipuram silk, Kashmir shawls, Lucknow chikan, Masulipatam
kalamkari). The hill and forest peoples stay as they are in natives.py (MORE, "Indian subcontinent").

Homelands are small (35-60 km) where the cities stand thick on the ground, so the circles cover the plains without
swallowing each other.
"""
from collections import OrderedDict

C, T = "city", "town"

REGIONS = OrderedDict([
    ("India: Hindustan (Delhi, the Doab, Awadh, Benares)", {
        "mughal_delhi": ("Mughal Delhi", "princely", [
            ("Delhi", 77.23, 28.65, C, ["bazaar", "school", "park"]),           # Chandni Chowk; the Delhi College; the Red Fort's gardens
            ("Panipat", 76.97, 29.39),
            ("Hissar", 75.72, 29.15),
            ("Saharanpur", 77.55, 29.97, T)], 40),
        "doab": ("Agra and the Doab", "princely", [
            ("Agra", 78.02, 27.18, C, ["taj_mahal", "bazaar"]),                 # the Taj Mahal on the Jumna
            ("Aligarh", 78.08, 27.88, T),
            ("Etawah", 79.02, 26.78),
            ("Farrukhabad", 79.58, 27.39, T),
            ("Cawnpore", 80.33, 26.45, C, ["works"])], 40),                    # the Elgin cotton mills, 1864
        "rohilkhand": ("Rohilkhand (Rampur)", "princely", [
            ("Rampur", 79.03, 28.8, T),
            ("Bareilly", 79.42, 28.37, T),
            ("Najibabad", 78.34, 29.61)], 40),
        "awadh": ("Awadh", "princely", [
            ("Lucknow", 80.95, 26.85, C, ["bazaar", "works", "park"]),          # the Nawabs' court, chikan embroidery
            ("Faizabad", 82.13, 26.77, T),
            ("Sitapur", 80.68, 27.57),
            ("Rae Bareli", 81.23, 26.23)], 40),
        "benares": ("Benares", "princely", [
            ("Benares", 83.0, 25.32, C, ["bazaar", "silk_mill", "school"]),     # brocade weavers; the Sanskrit College
            ("Allahabad", 81.85, 25.44, C),
            ("Azamgarh", 83.18, 26.07),
            ("Gorakhpur", 83.37, 26.76, T)], 40),
    }),
    ("India: Bihar, Bengal, Orissa and Assam", {
        "bihar": ("Bihar", "princely", [
            ("Patna", 85.14, 25.6, C, ["bazaar"]),
            ("Gaya", 85.0, 24.79, T, ["church"]),
            ("Bhagalpur", 86.98, 25.25, T),
            ("Darbhanga", 85.9, 26.15, T),
            ("Bettiah", 84.5, 26.8),
            ("Purnea", 87.47, 25.78)], 40),
        "bengal": ("Bengal", "princely", [
            ("Calcutta", 88.36, 22.57, C, ["bazaar", "trading_house", "school"]),
            ("Murshidabad", 88.27, 24.18, T, ["silk_mill"]),                   # the Nawabs of Bengal; silk
            ("Burdwan", 87.86, 23.24, T),
            ("Midnapore", 87.32, 22.42),
            ("Jessore", 89.21, 23.17),
            ("Bogra", 89.37, 24.85),
            ("Rangpur", 89.25, 25.75),
            ("Dacca", 90.41, 23.72, C, ["works", "bazaar"]),                  # Dacca muslin
            ("Mymensingh", 90.4, 24.75),
            ("Barisal", 90.37, 22.7),
            ("Sylhet", 91.87, 24.9, T),
            ("Chittagong", 91.83, 22.36, T, ["trading_house"])], 40),
        "orissa": ("Orissa", "princely", [
            ("Cuttack", 85.88, 20.46, T),
            ("Puri", 85.82, 19.82, T, ["church"]),                            # the Jagannath temple
            ("Balasore", 86.9, 21.5),
            ("Keonjhar", 85.58, 21.63),
            ("Sambalpur", 83.97, 21.47)], 45),
        "assam": ("Assam (the Ahom lands)", "princely", [
            ("Sibsagar", 94.64, 26.98, T),                                     # the Ahom capital
            ("Gauhati", 91.75, 26.18, T, ["church"]),                          # Kamakhya
            ("Tezpur", 92.8, 26.63),
            ("Goalpara", 90.62, 26.17)], 50),
        "manipur": ("Manipur", "princely", [("Imphal", 93.94, 24.81, T)], 40),
        "tripura": ("Tripura", "princely", [("Agartala", 91.28, 23.83, T)], 40),
    }),
    ("India: the Punjab, Kashmir and the hills", {
        "sikh_punjab": ("The Sikhs (Punjab)", "princely", [
            ("Lahore", 74.34, 31.56, C, ["bazaar", "park"]),                   # Ranjit Singh's capital; the Shalimar gardens
            ("Amritsar", 74.87, 31.63, C, ["bazaar"]),                         # the Golden Temple (a city's temple)
            ("Multan", 71.47, 30.2, C, ["bazaar"]),
            ("Peshawar", 71.58, 34.01, T, ["bazaar"]),                         # the Qissa Khwani bazaar
            ("Rawalpindi", 73.07, 33.6, T),
            ("Jhelum", 73.73, 32.94),
            ("Shahpur", 72.67, 32.1),
            ("Jhang", 72.33, 31.27),
            ("Jullundur", 75.58, 31.33, T),
            ("Dera Ismail Khan", 70.9, 31.83),
            ("Dera Ghazi Khan", 70.63, 30.05)], 40),
        "phulkian": ("Patiala and the Phulkian states", "princely", [
            ("Patiala", 76.39, 30.34, C),
            ("Jind", 76.32, 29.32),
            ("Faridkot", 74.75, 30.68)], 40),
        "bahawalpur": ("Bahawalpur", "princely", [
            ("Bahawalpur", 71.68, 29.4, T),
            ("Rahim Yar Khan", 70.3, 28.42)], 60),
        "kashmir": ("Jammu and Kashmir", "princely", [
            ("Srinagar", 74.8, 34.08, C, ["works", "park"]),                   # Kashmir shawls; the Mughal gardens
            ("Jammu", 74.86, 32.73, T),
            ("Poonch", 74.1, 33.77),
            ("Muzaffarabad", 73.47, 34.37),
            ("Leh", 77.58, 34.16, T),                                          # Ladakh
            ("Skardu", 75.63, 35.3),
            ("Gilgit", 74.31, 35.92)], 50),
        "hill_states": ("The Punjab hill states", "princely", [
            ("Kangra", 76.27, 32.1),
            ("Mandi", 76.93, 31.71, T),
            ("Rampur Bushahr", 77.63, 31.45),
            ("Nahan", 77.3, 30.56)], 35),
        "garhwal_kumaon": ("Garhwal and Kumaon", "princely", [
            ("Tehri", 78.48, 30.38, T),
            ("Almora", 79.66, 29.6, T)], 40),
        "nepal": ("Nepal (the Gorkhas)", "princely", [
            ("Kathmandu", 85.32, 27.7, C),
            ("Gorkha", 84.63, 28.0),
            ("Pokhara", 83.98, 28.21),
            ("Tansen", 83.54, 27.87),
            ("Nepalganj", 81.62, 28.05),
            ("Dipayal", 80.94, 29.26),
            ("Jumla", 82.18, 29.27),
            ("Janakpur", 85.92, 26.73, T, ["church"]),
            ("Dhankuta", 87.34, 26.98)], 40),
        "bhutan": ("Bhutan", "pueblo", [
            ("Punakha", 89.86, 27.58, T),
            ("Trongsa", 90.5, 27.5),
            ("Tashigang", 91.55, 27.33)], 45),
    }),
    ("India: Sindh, Rajputana and Central India", {
        "sindh": ("Sindh (the Talpur Mirs)", "princely", [
            ("Hyderabad (Sindh)", 68.37, 25.39, T),
            ("Karachi", 67.08, 24.9, T, ["trading_house"]),
            ("Thatta", 67.92, 24.75),
            ("Sehwan", 67.86, 26.42),
            ("Khairpur", 68.76, 27.53, T),
            ("Shikarpur", 68.64, 27.96, T, ["trading_house"]),                # the bankers of the Central Asian trade
            ("Umarkot", 69.74, 25.36)], 60),
        "jaipur": ("Jaipur (Amber)", "princely", [
            ("Jaipur", 75.82, 26.92, C, ["bazaar", "works"]),                  # the pink city's bazaars, block printing
            ("Sikar", 75.14, 27.61)], 50),
        "marwar": ("Jodhpur (Marwar)", "princely", [
            ("Jodhpur", 73.02, 26.29, C),
            ("Nagaur", 73.73, 27.2),
            ("Pali", 73.32, 25.77),
            ("Jalore", 72.62, 25.35),
            ("Barmer", 71.39, 25.75)], 60),
        "mewar": ("Udaipur (Mewar)", "princely", [
            ("Udaipur", 73.71, 24.58, C, ["park"]),                            # the lake palaces
            ("Chittor", 74.63, 24.88, T)], 50),
        "bikaner": ("Bikaner", "princely", [
            ("Bikaner", 73.31, 28.02, T),
            ("Churu", 74.97, 28.3),
            ("Suratgarh", 73.9, 29.32)], 60),
        "jaisalmer": ("Jaisalmer", "princely", [
            ("Jaisalmer", 70.91, 26.91, T),
            ("Pokaran", 71.92, 26.92)], 60),
        "hadoti": ("Kota and Bundi (Hadoti)", "princely", [
            ("Kota", 75.83, 25.18, T),
            ("Jhalawar", 76.16, 24.6)], 45),
        "alwar": ("Alwar and Karauli", "princely", [
            ("Alwar", 76.6, 27.55, T),
            ("Karauli", 77.02, 26.5)], 45),
        "tonk": ("Tonk", "princely", [("Tonk", 75.79, 26.17, T)], 40),
        "ajmer": ("Ajmer", "princely", [("Ajmer", 74.64, 26.45, T, ["church"])], 40),     # the Dargah of Mu'in al-Din Chishti
        "gwalior": ("Gwalior (Scindia)", "princely", [
            ("Gwalior", 78.18, 26.22, C),
            ("Shivpuri", 77.66, 25.42),
            ("Guna", 77.31, 24.65),
            ("Ujjain", 75.78, 23.18, C),
            ("Mandsaur", 75.07, 24.07)], 45),
        "indore": ("Indore (Holkar)", "princely", [
            ("Indore", 75.86, 22.72, C),
            ("Maheshwar", 75.59, 22.18, T, ["works"]),                         # Maheshwari saris
            ("Bhanpura", 75.45, 24.5)], 40),
        "bhopal": ("Bhopal", "princely", [
            ("Bhopal", 77.41, 23.26, C),
            ("Hoshangabad", 77.72, 22.75)], 40),
        "bundelkhand": ("Bundelkhand and Baghelkhand", "princely", [
            ("Jhansi", 78.57, 25.45, T),
            ("Banda", 80.33, 25.48),
            ("Chhatarpur", 79.59, 24.92),
            ("Panna", 80.19, 24.72, T),
            ("Rewa", 81.3, 24.53, T),
            ("Sagar", 78.74, 23.84, T),
            ("Jabalpur", 79.95, 23.18, T)], 40),
        "nagpur": ("Nagpur (the Bhonsles)", "princely", [
            ("Nagpur", 79.09, 21.15, C),
            ("Wardha", 78.6, 20.74),
            ("Amraoti", 77.75, 20.93, T),
            ("Akola", 77.0, 20.7),
            ("Raipur", 81.63, 21.25, T),
            ("Bilaspur", 82.15, 22.08)], 45),
    }),
    ("India: Gujarat and the Deccan", {
        "baroda": ("Baroda (Gaekwad)", "princely", [
            ("Baroda", 73.19, 22.31, C),
            ("Patan", 72.12, 23.85, T),
            ("Amreli", 71.22, 21.6),
            ("Dwarka", 69.0, 22.25, "hamlet", ["church"])], 40),
        "kathiawar": ("Kathiawar and Kutch", "princely", [
            ("Junagadh", 70.46, 21.52, T),
            ("Bhavnagar", 72.12, 21.76, T),
            ("Nawanagar", 70.07, 22.45, T),
            ("Porbandar", 69.63, 21.65),
            ("Rajkot", 70.8, 22.3),
            ("Bhuj", 69.67, 23.25, T)], 45),
        "gujarat": ("Gujarat", "princely", [
            ("Ahmedabad", 72.58, 23.03, C, ["works", "bazaar"]),
            ("Surat", 72.85, 21.19, C, ["works", "trading_house"]),
            ("Idar", 73.0, 23.84),
            ("Godhra", 73.61, 22.78)], 40),
        "maratha_deccan": ("The Maratha Deccan", "princely", [
            ("Poona", 73.86, 18.52, C, ["school"]),                           # the Peshwas' city; the Deccan College
            ("Bombay", 72.87, 19.05, C, ["bazaar", "trading_house", "works"]),  # the first cotton mills, 1854
            ("Nasik", 73.79, 20.0, T, ["church"]),
            ("Ahmednagar", 74.74, 19.09, T),
            ("Satara", 74.0, 17.68, T),
            ("Ratnagiri", 73.32, 16.99),
            ("Kolhapur", 74.24, 16.7, T),
            ("Sholapur", 75.91, 17.66, T),
            ("Bijapur", 75.72, 16.83, T),
            ("Belgaum", 74.5, 15.85, T),
            ("Dharwar", 75.0, 15.46)], 40),
        "hyderabad": ("Hyderabad (the Nizam)", "princely", [
            ("Hyderabad", 78.47, 17.37, C, ["bazaar", "works", "park"]),      # the Charminar's bazaars
            ("Aurangabad", 75.34, 19.88, C),
            ("Nanded", 77.32, 19.15, T),
            ("Adilabad", 78.53, 19.67),
            ("Karimnagar", 79.13, 18.43),
            ("Warangal", 79.59, 17.97, T),
            ("Khammam", 80.15, 17.25),
            ("Nalgonda", 79.27, 17.05),
            ("Mahbubnagar", 77.98, 16.74),
            ("Bidar", 77.52, 17.91, T),
            ("Latur", 76.56, 18.4),
            ("Gulbarga", 76.83, 17.33, T),
            ("Raichur", 77.36, 16.2)], 40),
    }),
    ("India: the South and Ceylon", {
        "carnatic": ("The Carnatic (Arcot)", "princely", [
            ("Madras", 80.24, 13.07, C, ["trading_house", "school"]),
            ("Conjeeveram", 79.7, 12.83, T, ["silk_mill", "church"]),          # Kanchipuram silk and temples
            ("Cuddalore", 79.72, 11.75),
            ("Tirupati", 79.42, 13.63, "hamlet", ["church"]),
            ("Nellore", 79.99, 14.44, T),
            ("Cuddapah", 78.82, 14.47),
            ("Salem", 78.15, 11.66, T)], 40),
        "tamil_south": ("Tanjore and Madura", "princely", [
            ("Tanjore", 79.14, 10.79, C),                                      # the Brihadeeswarar (a city's temple)
            ("Trichinopoly", 78.69, 10.8, T),
            ("Madura", 78.12, 9.93, C),                                        # the Meenakshi temple
            ("Ramnad", 78.83, 9.37),
            ("Tinnevelly", 77.7, 8.73, T),
            ("Coimbatore", 76.96, 11.0, T)], 40),
        "ceded_districts": ("Kurnool and the Ceded Districts", "princely", [
            ("Kurnool", 78.04, 15.83, T),
            ("Bellary", 76.92, 15.14, T),
            ("Anantapur", 77.6, 14.68)], 45),
        "northern_circars": ("The Northern Circars", "princely", [
            ("Guntur", 80.44, 16.3, T),
            ("Masulipatam", 81.12, 16.18, "hamlet", ["works"]),                # kalamkari chintz
            ("Rajahmundry", 81.78, 17.0, T),
            ("Vizagapatam", 83.28, 17.72, T)], 40),
        "mysore": ("Mysore (the Wodeyars)", "princely", [
            ("Mysore", 76.64, 12.3, C, ["silk_mill", "park"]),
            ("Bangalore", 77.59, 12.97, C, ["park"]),                          # the Lal Bagh
            ("Hassan", 76.1, 13.0),
            ("Shimoga", 75.57, 13.93, T),
            ("Chitradurga", 76.4, 14.23, T)], 40),
        "coorg": ("Coorg", "princely", [("Mercara", 75.74, 12.42, T)], 35),
        "malabar": ("Malabar and Canara", "princely", [
            ("Calicut", 75.8, 11.25, T, ["trading_house"]),                   # the Zamorins' port
            ("Cannanore", 75.39, 11.87),
            ("Mangalore", 74.87, 12.87, T),
            ("Honavar", 74.47, 14.28)], 35),
        "cochin": ("Cochin", "princely", [
            ("Tripunithura", 76.36, 9.95, T, ["trading_house"]),
            ("Trichur", 76.21, 10.52, T, ["church"])], 35),
        "travancore": ("Travancore", "princely", [
            ("Trivandrum", 76.95, 8.5, C, ["school"]),
            ("Quilon", 76.62, 8.9, T)], 35),
        "kandyan": ("Kandy (the Sinhalese)", "princely", [
            ("Kandy", 80.63, 7.29, C),                                         # the Temple of the Tooth (a city's temple)
            ("Colombo", 79.88, 6.93, T, ["trading_house"]),
            ("Galle", 80.23, 6.05),
            ("Ratnapura", 80.4, 6.68, "hamlet", ["works"]),                    # the gem pits
            ("Anuradhapura", 80.4, 8.31)], 35),
        "ceylon_tamils": ("The Tamils of Jaffna", "princely", [
            ("Jaffna", 80.02, 9.67, T),
            ("Trincomalee", 81.2, 8.58),
            ("Batticaloa", 81.68, 7.73)], 35),
    }),
])
