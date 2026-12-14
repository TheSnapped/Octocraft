package dev.octocraft.war.navy;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * Warships' names, by the navy's culture: its prefix (HMS, USS, SMS ...; none where the navy used none) and a list of
 * period names per culture. Transports (clippers) get the fast tea and wool ships' sort of name, unprefixed. A name is
 * chosen not to repeat one already afloat where it can; when the list is used up a numeral is added ("Valiant II").
 * Names are checked like a general's ({@link dev.octocraft.war.Officer#clean}: at most 32 letters and simple punctuation).
 */
public final class ShipNames {
    private ShipNames() {}

    /** the prefix and names of a culture's warships */
    private record Navy(String prefix, String[] names) {}

    private static final Map<String, Navy> NAVIES = Map.ofEntries(
            Map.entry("british", new Navy("HMS", new String[] {"Warrior", "Black Prince", "Agincourt", "Minotaur", "Bellerophon", "Hercules",
                    "Sultan", "Devastation", "Thunderer", "Inflexible", "Achilles", "Defence", "Resistance", "Valiant", "Hector", "Audacious",
                    "Invincible", "Iron Duke", "Swiftsure", "Triumph", "Shannon", "Raleigh", "Inconstant", "Euryalus"})),
            Map.entry("american", new Navy("USS", new String[] {"Monitor", "Merrimack", "Wabash", "Minnesota", "Colorado", "Roanoke",
                    "Kearsarge", "Hartford", "Brooklyn", "Lancaster", "Richmond", "Tecumseh", "Dictator", "Puritan", "Miantonomoh",
                    "Onondaga", "Weehawken", "Passaic", "Niagara", "Franklin", "Tennessee", "Constitution", "Ticonderoga", "Wampanoag"})),
            Map.entry("french", new Navy("", new String[] {"Gloire", "Couronne", "Normandie", "Invincible", "Solférino", "Magenta",
                    "Provence", "Héroïne", "Savoie", "Flandre", "Gauloise", "Guyenne", "Revanche", "Surveillante", "Valeureuse",
                    "Océan", "Marengo", "Suffren", "Redoutable", "Dévastation", "Colbert", "Trident", "Richelieu", "Friedland"})),
            Map.entry("german", new Navy("SMS", new String[] {"König Wilhelm", "Kronprinz", "Friedrich Carl", "Arminius", "Prinz Adalbert",
                    "Preussen", "Friedrich der Grosse", "Grosser Kurfürst", "Kaiser", "Deutschland", "Hansa", "Sachsen", "Bayern",
                    "Württemberg", "Baden", "Arcona", "Gazelle", "Vineta", "Hertha", "Elisabeth", "Augusta", "Victoria", "Nymphe", "Medusa"})),
            Map.entry("austrian", new Navy("SMS", new String[] {"Erzherzog Ferdinand Max", "Habsburg", "Kaiser Max", "Prinz Eugen",
                    "Don Juan d'Austria", "Drache", "Salamander", "Kaiser", "Novara", "Schwarzenberg", "Radetzky", "Adria", "Donau",
                    "Lissa", "Custoza", "Tegetthoff", "Erzherzog Albrecht", "Laudon", "Dandolo", "Helgoland", "Fasana", "Saida",
                    "Aurora", "Frundsberg"})),
            Map.entry("italian", new Navy("", new String[] {"Re d'Italia", "Re di Portogallo", "Affondatore", "Formidabile", "Terribile",
                    "Palestro", "Varese", "Principe di Carignano", "Castelfidardo", "Ancona", "Maria Pia", "San Martino", "Roma",
                    "Venezia", "Caio Duilio", "Enrico Dandolo", "Italia", "Lepanto", "Messina", "Conte Verde", "Garibaldi",
                    "Vittorio Emanuele", "Gaeta", "Maria Adelaide"})),
            Map.entry("spanish", new Navy("", new String[] {"Numancia", "Tetuán", "Zaragoza", "Sagunto", "Arapiles", "Vitoria",
                    "Méndez Núñez", "Victoria", "Almansa", "Navas de Tolosa", "Gerona", "Blanca", "Berenguela", "Villa de Madrid",
                    "Lealtad", "Carmen", "Resolución", "Concepción", "Princesa de Asturias", "Reina Blanca", "Asia", "Cartagena",
                    "Puigcerdá", "Duque de Tetuán"})),
            Map.entry("russian", new Navy("", new String[] {"Pyotr Velikiy", "Pervenets", "Ne Tron Menya", "Kreml", "Sevastopol",
                    "Petropavlovsk", "Knyaz Pozharsky", "Minin", "General-Admiral", "Gerzog Edinburgsky", "Admiral Spiridov",
                    "Admiral Chichagov", "Admiral Lazarev", "Admiral Greig", "Charodeika", "Rusalka", "Smerch", "Uragan", "Tifon",
                    "Strelets", "Svetlana", "Askold", "Bogatyr", "Novgorod"})),
            Map.entry("swedish", new Navy("HMS", new String[] {"John Ericsson", "Thordön", "Tirfing", "Loke", "Garmer", "Sölve",
                    "Berserk", "Fenris", "Hildur", "Gerda", "Björn", "Ulf", "Folke", "Svea", "Vanadis", "Balder", "Stockholm",
                    "Karl XIV Johan", "Freja", "Saga", "Eugenie", "Najaden", "Jarramas", "Gefion"})),
            Map.entry("dutch", new Navy("Hr.Ms.", new String[] {"Prins Hendrik der Nederlanden", "De Ruyter", "Koning der Nederlanden",
                    "Buffel", "Schorpioen", "Guinea", "Matador", "Heiligerlee", "Krokodil", "Tijger", "Luipaard", "Panter", "Hyena",
                    "Wesp", "Bloedhond", "Stier", "Draak", "Adder", "Cerberus", "Haai", "Atjeh", "Tromp", "Van Speijk", "Evertsen"})),
            Map.entry("ottoman", new Navy("", new String[] {"Mesudiye", "Hamidiye", "Osmaniye", "Aziziye", "Mahmudiye", "Orhaniye",
                    "Feth-i Bülend", "Mukaddeme-i Hayir", "Avnillah", "Muin-i Zafer", "Asar-i Tevfik", "Necm-i Şevket", "İclaliye",
                    "Lütf-ü Celil", "Hifz-ur Rahman", "Asar-i Şevket", "Mesir-i Ferah", "Ertuğrul", "Selimiye", "Şadiye", "Bursa",
                    "Edirne", "Sinop", "İzmir"})),
            Map.entry("south_american", new Navy("", new String[] {"Huáscar", "Independencia", "Almirante Cochrane", "Blanco Encalada",
                    "Riachuelo", "Brasil", "Tamandaré", "Barroso", "Rio de Janeiro", "Bahia", "Silvado", "Lima Barros", "Cabral",
                    "Colombo", "Herval", "Mariz e Barros", "Los Andes", "El Plata", "La Argentina", "Esmeralda", "Covadonga",
                    "Manco Cápac", "Atahualpa", "Unión"})),
            Map.entry("japanese", new Navy("", new String[] {"Kōtetsu", "Fusō", "Kongō", "Hiei", "Ryūjō", "Nisshin", "Tsukuba",
                    "Asama", "Kasuga", "Seiki", "Amagi", "Tenryū", "Kaimon", "Banjō", "Jingei", "Mōshun", "Teibō", "Chiyoda",
                    "Naniwa", "Takachiho", "Unebi", "Katsuragi", "Musashi", "Yamato"})),
            Map.entry("chinese", new Navy("", new String[] {"Dingyuan", "Zhenyuan", "Jiyuan", "Zhiyuan", "Jingyuan", "Laiyuan",
                    "Pingyuan", "Chaoyong", "Yangwei", "Guangjia", "Guangyi", "Fubo", "Yangwu", "Haian", "Yuyuan", "Kaiji", "Nanchen",
                    "Nanrui", "Hairong", "Feiting", "Zhenhai", "Weiyuan", "Kangji", "Taian"})));

    /** clippers' names: the fast tea and wool ships' sort (unprefixed: they are transports) */
    static final String[] CLIPPER_NAMES = {"Ariel", "Taeping", "Serica", "Fiery Cross", "Flying Cloud", "Sea Witch", "Lightning",
            "Thermopylae", "Spindrift", "Star of Hope", "Westward Ho", "Morning Star", "Golden Fleece", "Wild Dayrell", "Zephyr", "Halcyon"};

    /** the culture's prefix ("HMS"; "" for a navy that used none) */
    public static String prefix(String culture) {
        return NAVIES.getOrDefault(culture == null ? "" : culture, NAVIES.get("british")).prefix;
    }

    /** the culture's names, in order */
    public static List<String> names(String culture) {
        return List.of(NAVIES.getOrDefault(culture == null ? "" : culture, NAVIES.get("british")).names);
    }

    /**
     * a name for a new ship of class {@code c} in a navy of this culture, not one of {@code taken} where it can be:
     * "HMS Warrior", "Gloire", "Ariel" (a clipper)
     */
    public static String pick(String culture, ShipClass c, Collection<String> taken, Random r) {
        boolean transport = c == ShipClass.CLIPPER || c == ShipClass.STEAM_CLIPPER;
        String pre = transport ? "" : prefix(culture);
        String[] list = transport ? CLIPPER_NAMES : NAVIES.getOrDefault(culture == null ? "" : culture, NAVIES.get("british")).names;
        int start = r.nextInt(list.length);
        for (int round = 1; round <= 9; round++)
            for (int i = 0; i < list.length; i++) {
                String base = list[(start + i) % list.length];
                String name = (pre.isEmpty() ? "" : pre + " ") + base + (round == 1 ? "" : " " + roman(round));
                if (!taken.contains(name) && name.length() <= dev.octocraft.war.Officer.NAME_MAX) return name;
            }
        return (pre.isEmpty() ? "" : pre + " ") + list[start];
    }

    private static String roman(int n) {
        return switch (n) { case 2 -> "II"; case 3 -> "III"; case 4 -> "IV"; case 5 -> "V"; case 6 -> "VI"; case 7 -> "VII"; case 8 -> "VIII"; default -> "IX"; };
    }

    /** every ship name afloat in the nation's fleets */
    public static java.util.Set<String> afloat(dev.octocraft.world.WorldSnapshot w, java.util.UUID nation) {
        java.util.Set<String> out = new java.util.HashSet<>();
        for (Fleet f : w.fleets) if (f.nation.equals(nation)) for (Fleet.Ship s : f.ships) out.add(s.name);
        return out;
    }

    /** a name for a new ship of the nation: its culture's, not one it has afloat */
    public static String next(dev.octocraft.world.WorldSnapshot w, java.util.UUID nation, ShipClass c, Random r) {
        var n = w.nations.get(nation);
        return pick(n == null ? null : n.culture, c, afloat(w, nation), r);
    }

    /** ships saved without a name (older saves) get their navy's: called once the world is loaded */
    public static void nameUnnamed(dev.octocraft.world.WorldSnapshot w) {
        Random r = new Random(1862);
        for (Fleet f : w.fleets)
            for (Fleet.Ship s : f.ships)
                if (s.name == null || s.name.isBlank()) s.name = next(w, f.nation, s.cls, r);
    }
}
