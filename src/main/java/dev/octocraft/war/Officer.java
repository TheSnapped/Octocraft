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
 * What a general ({@link General}) and an admiral ({@link dev.octocraft.war.navy.Admiral}) have in common: a name by
 * culture, four skills levelled 1 to {@link #MAX_LEVEL} by experience (battle, the march or the voyage) and by officer
 * school (one level a course, up to {@link #SCHOOL_CAP}, at an academy building, paid from the treasury), rank by
 * battles fought, a log of reports, and the battle being fought (what it has taught so far, credited when it is over).
 * Each keeps its own traits, skills' meanings and command.
 */
public abstract class Officer {
    /** most characters in an officer's name (the same as a building's, TownService.BUILDING_NAME_MAX) */
    public static final int NAME_MAX = dev.octocraft.town.TownService.BUILDING_NAME_MAX;
    /** the highest skill level; officer school trains up to {@link #SCHOOL_CAP}, the last level only comes in battle */
    public static final int MAX_LEVEL = 5;
    public static int SCHOOL_CAP = 4;
    /** what each level above 1 adds (see the skills) */
    public static double PER_LEVEL = 0.04;
    /** what a session at officer school costs: this times the level he is trained to (200, 300, 400) */
    public static double SCHOOL_COST_PER_LEVEL = 100;
    /** seconds of game time at school for each level above 1 he is trained to (to 2: 2 minutes, 3: 4, 4: 6) */
    public static int SCHOOL_SECONDS_PER_LEVEL = 120;
    /** most reports kept in his log */
    public static int LOG_MAX = 20;
    /** battles fought for each rank: 0, 3, 8, 15 */
    protected static final int[] RANK_AT = {0, 3, 8, 15};

    /** skill experience needed to go from level L to L + 1: 100, 200, 300, 400 */
    public static double need(int level) { return 100.0 * level; }

    public static double schoolCost(int toLevel) { return SCHOOL_COST_PER_LEVEL * toLevel; }

    public static long schoolTicks(int toLevel) { return 20L * SCHOOL_SECONDS_PER_LEVEL * Math.max(1, toLevel - 1); }

    public final UUID id, nation;
    public String name;
    /** experience, 0..1: battle teaches it */
    public double xp;
    /** battles fought (each new enemy met counts one) */
    public int battles;

    /** each skill's level (1..5) and its experience toward the next one */
    public final int[] level = {1, 1, 1, 1};
    public final double[] skillXp = new double[4];
    /** the battle he is fighting: skill experience learnt in it so far (credited when it ends), when he last fought, where, lost */
    public final double[] pending = new double[4];
    public long fought = -1;
    public String battleAt = "";
    public boolean beaten;

    /** at officer school: the academy's town (null: not studying), when he went and when he is done (game time) */
    public UUID school;
    public long schoolFrom, schoolUntil;
    public String schoolName = "";

    /** his reports, newest last (at most LOG_MAX), and the last one (said once, not every few seconds) */
    public final List<String> log = new ArrayList<>();
    public String last = "";

    protected Officer(UUID id, UUID nation, String name) {
        this.id = id;
        this.nation = nation;
        this.name = name;
    }

    // ---------------------------------------------------------------- skills by index

    protected double progressAt(int i) {
        int l = level[i];
        return l >= MAX_LEVEL ? 1 : Math.min(1, skillXp[i] / need(l));
    }

    /** the bonus a skill gives: PER_LEVEL a level above 1 */
    protected double bonusAt(int i) { return PER_LEVEL * (level[i] - 1); }

    public int totalSkill() { return level[0] + level[1] + level[2] + level[3]; }

    /**
     * skill experience: levels come up while there is enough (at the top the rest is dropped). Returns the levels
     * reached, in order (empty: none).
     */
    protected List<Integer> learnAt(int i, double amount) {
        List<Integer> up = new ArrayList<>();
        if (amount <= 0 || level[i] >= MAX_LEVEL) return up;
        skillXp[i] += amount;
        while (level[i] < MAX_LEVEL && skillXp[i] >= need(level[i])) {
            skillXp[i] -= need(level[i]);
            level[i]++;
            up.add(level[i]);
        }
        if (level[i] >= MAX_LEVEL) skillXp[i] = 0;
        return up;
    }

    /** the skill being studied at school, as an index (0 when none) */
    protected abstract int studyingIndex();

    // ---------------------------------------------------------------- school

    public boolean atSchool() { return school != null; }

    /** 0..1 through his course */
    public double schoolProgress(long now) {
        if (!atSchool() || schoolUntil <= schoolFrom) return 0;
        return Math.max(0, Math.min(1, (now - schoolFrom) / (double) (schoolUntil - schoolFrom)));
    }

    /** a nation's officer schools: town, its name, and how many academies it has (complete ones) */
    public record Academy(UUID town, String name, int places) {}

    /**
     * the nation's complete academy buildings of these types, by town; {@code port}: only towns with a port count (a
     * naval academy trains its officers on the water)
     */
    public static List<Academy> academies(Iterable<dev.octocraft.world.TownRecord> towns,
                                          java.util.function.Function<UUID, dev.octocraft.town.TownState> state, UUID nation,
                                          java.util.Set<String> types, boolean port) {
        List<Academy> out = new ArrayList<>();
        for (dev.octocraft.world.TownRecord t : towns) {
            if (!nation.equals(t.nation())) continue;
            dev.octocraft.town.TownState st = state.apply(t.id());
            if (st == null) continue;
            int n = 0;
            boolean hasPort = false;
            for (dev.octocraft.town.PlacedBuilding b : st.buildings) {
                if (b.complete && types.contains(b.type.getPath())) n++;
                if (b.complete && b.type.getPath().equals("port")) hasPort = true;
            }
            if (n > 0 && (!port || hasPort)) out.add(new Academy(t.id(), t.name(), n));
        }
        return out;
    }

    /** students now at the school in town {@code town} */
    public static int students(Iterable<? extends Officer> all, UUID town) {
        int n = 0;
        for (Officer g : all) if (town.equals(g.school)) n++;
        return n;
    }

    // ---------------------------------------------------------------- rank and reports

    /** his rank's titles, lowest first (four) */
    protected abstract String[] ranks();

    public int rankIndex() {
        int r = 0;
        for (int i = 0; i < RANK_AT.length; i++) if (battles >= RANK_AT[i]) r = i;
        return r;
    }

    public String rank() { return ranks()[rankIndex()]; }

    /** "Major General Arthur Cathcart", "Rear Admiral Hugh Pemberton" */
    public String title() { return rank() + " " + name; }

    /** the plain command bonus every officer gives: 2-15% by rank and experience */
    public double command() { return (rankIndex() + 1) * 0.03 * (0.75 + 0.5 * xp); }

    /** adds a report to his log (a repeat of the last one is dropped); true if it was new */
    public boolean note(String msg, long gameTime) {
        if (msg.equals(last)) return false;
        last = msg;
        long s = gameTime / 20;
        log.add(String.format("[%d:%02d] %s", s / 60, s % 60, msg));
        while (log.size() > LOG_MAX) log.removeFirst();
        return true;
    }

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

    /** a period name for an officer of this culture (British for an unknown one) */
    public static String randomName(String culture, Random r) {
        Names n = NAMES.getOrDefault(culture == null ? "" : culture, NAMES.get("british"));
        String g = n.given[r.nextInt(n.given.length)], s = n.surnames[r.nextInt(n.surnames.length)];
        return n.surnameFirst ? s + " " + g : g + " " + s;
    }

    // ---------------------------------------------------------------- saving (the keys both have)

    protected void writeCommon(CompoundTag t) {
        t.putUUID("id", id);
        t.putUUID("nation", nation);
        t.putString("name", name);
        t.putDouble("xp", xp);
        t.putInt("battles", battles);
        ListTag lg = new ListTag();
        for (String s : log) lg.add(StringTag.valueOf(s));
        t.put("log", lg);
        t.putString("last", last);
        t.putIntArray("skills", level.clone());
        ListTag sx = new ListTag();
        for (double v : skillXp) sx.add(net.minecraft.nbt.DoubleTag.valueOf(v));
        t.put("skillXp", sx);
        ListTag pd = new ListTag();
        for (double v : pending) pd.add(net.minecraft.nbt.DoubleTag.valueOf(v));
        t.put("pending", pd);
        t.putLong("fought", fought);
        t.putString("battleAt", battleAt);
        t.putBoolean("beaten", beaten);
        if (school != null) {
            t.putUUID("school", school);
            t.putLong("schoolFrom", schoolFrom);
            t.putLong("schoolUntil", schoolUntil);
            t.putString("schoolName", schoolName);
        }
    }

    /** the common keys; false if the save had no skills (an older one: the subclass works them out) */
    protected boolean readCommon(CompoundTag t) {
        xp = t.getDouble("xp");
        battles = t.getInt("battles");
        for (Tag x : t.getList("log", Tag.TAG_STRING)) log.add(x.getAsString());
        last = t.getString("last");
        int[] sk = t.getIntArray("skills");
        boolean had = sk.length == 4;
        if (had) for (int i = 0; i < 4; i++) level[i] = Math.max(1, Math.min(MAX_LEVEL, sk[i]));
        ListTag sx = t.getList("skillXp", Tag.TAG_DOUBLE);
        for (int i = 0; i < 4 && i < sx.size(); i++) skillXp[i] = sx.getDouble(i);
        ListTag pd = t.getList("pending", Tag.TAG_DOUBLE);
        for (int i = 0; i < 4 && i < pd.size(); i++) pending[i] = pd.getDouble(i);
        fought = t.contains("fought") ? t.getLong("fought") : -1;
        battleAt = t.getString("battleAt");
        beaten = t.getBoolean("beaten");
        if (t.hasUUID("school")) {
            school = t.getUUID("school");
            schoolFrom = t.getLong("schoolFrom");
            schoolUntil = t.getLong("schoolUntil");
            schoolName = t.getString("schoolName");
        }
        return had;
    }

    public static ListTag uuids(java.util.Collection<UUID> ids) {
        ListTag l = new ListTag();
        for (UUID u : ids) l.add(StringTag.valueOf(u.toString()));
        return l;
    }

    public static void readUuids(CompoundTag t, String key, java.util.Collection<UUID> into) {
        for (Tag x : t.getList(key, Tag.TAG_STRING))
            try { into.add(UUID.fromString(x.getAsString())); } catch (IllegalArgumentException ignored) { }
    }
}
