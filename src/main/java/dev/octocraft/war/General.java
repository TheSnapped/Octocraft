package dev.octocraft.war;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;

/**
 * A general (playtest Q10): a named officer a nation raises for money and puts at the head of one division. He has one
 * or two traits, and gains experience and rank in battle. His division fights and is supplied better for him
 * (war.Field, war.Logistics). When his division is destroyed he may be killed or taken prisoner; when it surrenders he
 * is taken. Kept in {@code WorldSnapshot.generals}, so he is saved with the world and synced to every client.
 * There is no officer to be seen in the world yet: he is a record and a set of modifiers.
 */
public final class General {
    /** what one costs out of the treasury to raise */
    public static double COST = 150;
    /** most generals a nation keeps */
    public static int MAX_PER_NATION = 12;
    /** most characters in a general's name (the same as a building's, TownService.BUILDING_NAME_MAX) */
    public static final int NAME_MAX = dev.octocraft.town.TownService.BUILDING_NAME_MAX;
    /** a die for his fate when his division is destroyed (a devtest may fix it) */
    public static java.util.function.DoubleSupplier ROLL = Math::random;

    public enum Trait {
        CAVALRY_LEADER("Cavalry Leader", "His horse attack up to 25% harder (by the share of cavalry) and hold together without fodder longer."),
        LOGISTICIAN("Logistician", "The division eats and fires 30% less, reaches towns 25% further for supplies, and loses half as many men to hunger."),
        DEFENSIVE("Defensive", "+20% defence, and the men dig in half again as fast."),
        AGGRESSIVE("Aggressive", "+15% attack when attacking, but 10% heavier losses doing it."),
        INSPIRING("Inspiring", "Organisation recovers 30% faster and is lost 20% slower; hunger saps morale half as much.");

        public final String title, effect;

        Trait(String title, String effect) { this.title = title; this.effect = effect; }
    }

    /** ranks by battles fought: 0, 3, 8, 15 */
    public static final String[] RANKS = {"Brigadier General", "Major General", "Lieutenant General", "General"};
    private static final int[] RANK_AT = {0, 3, 8, 15};

    public final UUID id, nation;
    public String name;
    public final List<Trait> traits = new ArrayList<>();
    /** experience, 0..1: battle teaches it */
    public double xp;
    /** battles fought (each new enemy met counts one) */
    public int battles;
    /** the division he commands, or null */
    public UUID division;

    // ---------------------------------------------------------------- his army and its operation (war.Operations)

    /** divisions attached to his command besides his own: with it, his army */
    public final List<UUID> attached = new ArrayList<>();

    /** the operational order he is carrying out */
    public enum Plan { NONE, OFFENSIVE, DEFEND }

    public Plan plan = Plan.NONE;
    /** the objective: a point, how far round it counts, and the enemy division or town aimed at (or null: an area) */
    public double tx, tz, radius = Operations.RADIUS;
    public UUID target;
    /** the army's strength when the offensive began (it ends when the force is spent) */
    public double startPower;
    /** divisions sent back to refit (they rejoin when whole again) and ones the player took under direct command */
    public final java.util.Set<UUID> refitting = new java.util.LinkedHashSet<>(), released = new java.util.LinkedHashSet<>();
    /** his reports, newest last (at most LOG_MAX), and the last one (said once, not every few seconds) */
    public final List<String> log = new ArrayList<>();
    public String last = "";
    public static int LOG_MAX = 20;

    public General(UUID id, UUID nation, String name) {
        this.id = id;
        this.nation = nation;
        this.name = name;
    }

    /** his own division and the attached ones */
    public List<UUID> army() {
        List<UUID> out = new ArrayList<>();
        if (division != null) out.add(division);
        for (UUID u : attached) if (!out.contains(u)) out.add(u);
        return out;
    }

    public boolean commands(UUID div) { return div != null && (div.equals(division) || attached.contains(div)); }

    /** adds a report to his log (a repeat of the last one is dropped); true if it was new */
    public boolean note(String msg, long gameTime) {
        if (msg.equals(last)) return false;
        last = msg;
        long s = gameTime / 20;
        log.add(String.format("[%d:%02d] %s", s / 60, s % 60, msg));
        while (log.size() > LOG_MAX) log.removeFirst();
        return true;
    }

    public int rankIndex() {
        int r = 0;
        for (int i = 0; i < RANK_AT.length; i++) if (battles >= RANK_AT[i]) r = i;
        return r;
    }

    public String rank() { return RANKS[rankIndex()]; }

    /** "Major General Arthur Cathcart" */
    public String title() { return rank() + " " + name; }

    public boolean has(Trait t) { return traits.contains(t); }

    public String traitList() {
        StringBuilder b = new StringBuilder();
        for (Trait t : traits) b.append(b.isEmpty() ? "" : ", ").append(t.title);
        return b.toString();
    }

    // ---------------------------------------------------------------- what he does for his division

    /** the plain command bonus every general gives: 2-15% by rank and experience */
    public double command() { return (rankIndex() + 1) * 0.03 * (0.75 + 0.5 * xp); }

    /** multiplier on the division's attack */
    public double attackMul(Division d, boolean attacking) {
        double m = 1 + command();
        if (attacking && has(Trait.AGGRESSIVE)) m += 0.15;
        if (has(Trait.CAVALRY_LEADER)) m += 0.25 * Field.armShare(d, UnitType.Tag.CAVALRY);
        return m;
    }

    /** multiplier on what the division shields with */
    public double defenceMul() { return 1 + command() + (has(Trait.DEFENSIVE) ? 0.2 : 0); }

    /** multiplier on the casualties the division takes */
    public double casualtiesMul(boolean attacking) { return attacking && has(Trait.AGGRESSIVE) ? 1.1 : 1; }

    /** multiplier on the organisation the division loses */
    public double orgDamageMul() { return has(Trait.INSPIRING) ? 0.8 : 1; }

    public double orgRecoveryMul() { return has(Trait.INSPIRING) ? 1.3 : 1; }

    public double entrenchMul() { return has(Trait.DEFENSIVE) ? 1.5 : 1; }

    /** multiplier on ammunition, food and fodder used */
    public double useMul() { return has(Trait.LOGISTICIAN) ? 0.7 : 1; }

    /** multiplier on how far a town (or depot) reaches the division with supplies */
    public double reachMul() { return has(Trait.LOGISTICIAN) ? 1.25 : 1; }

    /** multiplier on men lost to hunger and morale lost to it */
    public double hungerMul() { return has(Trait.LOGISTICIAN) ? 0.5 : has(Trait.INSPIRING) ? 0.75 : 1; }

    // ---------------------------------------------------------------- naming

    /** letters, numbers and simple punctuation, at most NAME_MAX (as a building's name); null if the name won't do */
    public static String clean(String raw) {
        String name = raw == null ? "" : raw.strip().replaceAll("\\s+", " ");
        if (name.isEmpty() || name.length() > NAME_MAX) return null;
        if (!name.matches("[\\p{L}\\p{N} '\\-.,&()#]+")) return null;
        return name;
    }

    /** given names and surnames by culture; {@code surnameFirst}: East Asian order */
    private record Names(String[] given, String[] surnames, boolean surnameFirst) {}

    private static final Map<String, Names> NAMES = Map.ofEntries(
            Map.entry("british", new Names(new String[] {"Arthur", "Henry", "George", "Charles", "Edward", "William", "Frederick", "Hugh"},
                    new String[] {"Cathcart", "Pemberton", "Ashworth", "Whitmore", "Hallam", "Fanshawe", "Lennox", "Thornton", "Ellery"}, false)),
            Map.entry("american", new Names(new String[] {"Ambrose", "Silas", "Josiah", "Ezra", "Nathaniel", "Lucius", "Thaddeus", "Elias"},
                    new String[] {"Whitcomb", "Harlan", "Pruitt", "Calloway", "Ransom", "Bledsoe", "Abernathy", "Talbot", "Merriweather"}, false)),
            Map.entry("french", new Names(new String[] {"Achille", "Louis", "Edmond", "Pierre", "Gaston", "Armand", "Hippolyte", "Félix"},
                    new String[] {"Valmont", "Duchesne", "Lacombe", "de Rochebrune", "Fontenay", "Bréval", "Castagnier", "Morvan"}, false)),
            Map.entry("german", new Names(new String[] {"Friedrich", "Karl", "Wilhelm", "Otto", "August", "Albrecht", "Ludwig", "Hermann"},
                    new String[] {"von Hardenfeld", "von Steinau", "von Kessel", "Brandt", "von Wedell", "von Treskow", "Ostermann", "von Ahlen"}, false)),
            Map.entry("austrian", new Names(new String[] {"Franz", "Josef", "Anton", "Ferdinand", "Leopold", "Rudolf", "Karl", "Maximilian"},
                    new String[] {"von Hohenau", "Strassoldo", "von Lindenberg", "von Moll", "von Thurnfeld", "Csáky", "Bianchi", "Pejković"}, false)),
            Map.entry("italian", new Names(new String[] {"Giuseppe", "Enrico", "Alfonso", "Raffaele", "Vittorio", "Carlo", "Giacomo", "Luigi"},
                    new String[] {"Della Torre", "Morozzo", "Sanfront", "Brancaleone", "Cavalli", "Orsini", "Valfrè", "Montebruno"}, false)),
            Map.entry("spanish", new Names(new String[] {"Juan", "Francisco", "Leopoldo", "Manuel", "Ramón", "Fernando", "Joaquín", "Diego"},
                    new String[] {"de la Serna", "Ortega", "Villacampa", "Montesinos", "Echagüe", "Salcedo", "Zabala", "Ibáñez"}, false)),
            Map.entry("russian", new Names(new String[] {"Pavel", "Mikhail", "Aleksandr", "Nikolai", "Dmitri", "Ivan", "Fyodor", "Konstantin"},
                    new String[] {"Volynsky", "Obolensky", "Zherebtsov", "Lazarev", "Kutepov", "Bakhmetev", "Rostovtsev", "Shcherbatov"}, false)),
            Map.entry("swedish", new Names(new String[] {"Gustaf", "Carl", "Johan", "Axel", "Fredrik", "Magnus", "Nils", "Erik"},
                    new String[] {"Adlercreutz", "Lagerhielm", "von Platen", "Stjernsvärd", "Cederström", "Lilliehöök", "Gyllenram", "Ehrensvärd"}, false)),
            Map.entry("dutch", new Names(new String[] {"Jan", "Willem", "Hendrik", "Cornelis", "Pieter", "Frederik", "Gerrit", "Karel"},
                    new String[] {"van Doorn", "van Heemskerck", "Verspyck", "van Roosmalen", "ten Bosch", "van Lynden", "Hooft", "van Asch"}, false)),
            Map.entry("ottoman", new Names(new String[] {"Mehmed", "Ahmed", "Hüseyin", "Ömer", "Ali", "Süleyman", "Halil", "Hasan"},
                    new String[] {"Rıza Pasha", "Hilmi Pasha", "Nazım Pasha", "Tevfik Pasha", "Şevket Pasha", "Fuad Pasha", "Kâmil Pasha", "Sami Pasha"}, false)),
            Map.entry("south_american", new Names(new String[] {"José", "Bartolomé", "Domingo", "Wenceslao", "Emilio", "Lucio", "Julio", "Ignacio"},
                    new String[] {"Arredondo", "Rivas", "Paunero", "Gelly", "Mansilla", "Conesa", "Ocampo", "Iriarte"}, false)),
            Map.entry("japanese", new Names(new String[] {"Tadanori", "Kagenori", "Masatake", "Michitsura", "Sukenori", "Hisamitsu", "Morinaga", "Kiyotaka"},
                    new String[] {"Takeda", "Kuroda", "Nozu", "Tani", "Kawakami", "Miyoshi", "Ōtori", "Hayashi"}, true)),
            Map.entry("chinese", new Names(new String[] {"Mingchuan", "Guoquan", "Chao", "Zicai", "Xueqi", "Kaifang", "Rongguang", "Shusheng"},
                    new String[] {"Liu", "Zeng", "Li", "Bao", "Feng", "Cheng", "Song", "Zhang"}, true)));

    /** a period name for a general of this culture (British for an unknown one) */
    public static String randomName(String culture, Random r) {
        Names n = NAMES.getOrDefault(culture == null ? "" : culture, NAMES.get("british"));
        String g = n.given[r.nextInt(n.given.length)], s = n.surnames[r.nextInt(n.surnames.length)];
        return n.surnameFirst ? s + " " + g : g + " " + s;
    }

    /** one trait, or two (a third of the time) */
    public static List<Trait> randomTraits(Random r) {
        List<Trait> all = new ArrayList<>(List.of(Trait.values()));
        java.util.Collections.shuffle(all, r);
        return new ArrayList<>(all.subList(0, r.nextInt(3) == 0 ? 2 : 1));
    }

    // ---------------------------------------------------------------- saving

    public CompoundTag toTag() {
        CompoundTag t = new CompoundTag();
        t.putUUID("id", id);
        t.putUUID("nation", nation);
        t.putString("name", name);
        ListTag tr = new ListTag();
        for (Trait x : traits) tr.add(StringTag.valueOf(x.name()));
        t.put("traits", tr);
        t.putDouble("xp", xp);
        t.putInt("battles", battles);
        if (division != null) t.putUUID("division", division);
        t.put("attached", uuids(attached));
        t.putString("plan", plan.name());
        t.putDouble("tx", tx);
        t.putDouble("tz", tz);
        t.putDouble("radius", radius);
        if (target != null) t.putUUID("target", target);
        t.putDouble("startPower", startPower);
        t.put("refitting", uuids(refitting));
        t.put("released", uuids(released));
        ListTag lg = new ListTag();
        for (String s : log) lg.add(StringTag.valueOf(s));
        t.put("log", lg);
        t.putString("last", last);
        return t;
    }

    private static ListTag uuids(java.util.Collection<UUID> ids) {
        ListTag l = new ListTag();
        for (UUID u : ids) l.add(StringTag.valueOf(u.toString()));
        return l;
    }

    private static void readUuids(CompoundTag t, String key, java.util.Collection<UUID> into) {
        for (Tag x : t.getList(key, Tag.TAG_STRING))
            try { into.add(UUID.fromString(x.getAsString())); } catch (IllegalArgumentException ignored) { }
    }

    public static General fromTag(CompoundTag t) {
        General g = new General(t.getUUID("id"), t.getUUID("nation"), t.getString("name"));
        for (Tag x : t.getList("traits", Tag.TAG_STRING)) {
            Trait tr = Doctrine.parse(Trait.class, x.getAsString(), null);
            if (tr != null && !g.traits.contains(tr)) g.traits.add(tr);
        }
        g.xp = t.getDouble("xp");
        g.battles = t.getInt("battles");
        if (t.hasUUID("division")) g.division = t.getUUID("division");
        readUuids(t, "attached", g.attached);
        g.plan = Doctrine.parse(Plan.class, t.getString("plan"), Plan.NONE);
        g.tx = t.getDouble("tx");
        g.tz = t.getDouble("tz");
        if (t.contains("radius")) g.radius = t.getDouble("radius");
        if (t.hasUUID("target")) g.target = t.getUUID("target");
        g.startPower = t.getDouble("startPower");
        readUuids(t, "refitting", g.refitting);
        readUuids(t, "released", g.released);
        for (Tag x : t.getList("log", Tag.TAG_STRING)) g.log.add(x.getAsString());
        g.last = t.getString("last");
        return g;
    }
}
