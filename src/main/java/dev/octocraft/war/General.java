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
 * <p>He has four skills (Attack, Defence, Logistics, Manoeuvre; {@link Skill}), each level 1 to 5: battle teaches the
 * ones he used (war.Field.generalsLearn) and officer school one at a time (war.Operations.school, up to
 * {@link #SCHOOL_CAP}). His rank still comes from battles fought.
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

    /**
     * his four skills, each level 1 to {@link #MAX_LEVEL}. Level 1 is the plain officer (no bonus); each level above it
     * adds the per-level numbers below, so a level 5 general has four times them. They work alongside his traits.
     */
    public enum Skill {
        ATTACK("Attack", "Atk", "+4% attack when attacking and 2% fewer losses doing it, a level"),
        DEFENCE("Defence", "Def", "+4% defence, the men dig in 5% faster and lose 2% fewer when holding, a level"),
        LOGISTICS("Logistics", "Log", "4% less ammunition, food and fodder used, supplies reach 4% further, 5% fewer lost to hunger, a level"),
        MANOEUVRE("Manoeuvre", "Man", "Marches 4% faster, loses 3% less organisation under fire and rallies 4% faster, a level");

        public final String title, abbrev, effect;

        Skill(String title, String abbrev, String effect) { this.title = title; this.abbrev = abbrev; this.effect = effect; }
    }

    /** the highest skill level; officer school trains up to {@link #SCHOOL_CAP}, the last level only comes in battle */
    public static final int MAX_LEVEL = 5;
    public static int SCHOOL_CAP = 4;
    /** what each level above 1 adds (see Skill) */
    public static double PER_LEVEL = 0.04;

    /** skill experience needed to go from level L to L + 1: 100, 200, 300, 400 */
    public static double need(int level) { return 100.0 * level; }

    /** each skill's level (1..5) and its experience toward the next one */
    public final int[] level = {1, 1, 1, 1};
    public final double[] skillXp = new double[4];

    /** the battle he is fighting: skill experience learnt in it so far (credited when it ends), when he last fought, where, lost */
    public final double[] pending = new double[4];
    public long fought = -1;
    public String battleAt = "";
    public boolean beaten;

    /** at officer school: the academy's town (null: not studying), the skill, when he went and when he is done (game time) */
    public UUID school;
    public Skill studying;
    public long schoolFrom, schoolUntil;
    public String schoolName = "";

    public int level(Skill s) { return level[s.ordinal()]; }

    /** 0..1 toward the next level (1 at the top) */
    public double progress(Skill s) {
        int l = level(s);
        return l >= MAX_LEVEL ? 1 : Math.min(1, skillXp[s.ordinal()] / need(l));
    }

    /** the bonus a skill gives: PER_LEVEL a level above 1 */
    public double bonus(Skill s) { return PER_LEVEL * (level(s) - 1); }

    public int totalSkill() { return level[0] + level[1] + level[2] + level[3]; }

    public boolean atSchool() { return school != null; }

    /** "Atk 2 Def 1 Log 3 Man 1" */
    public String skillLine() {
        StringBuilder b = new StringBuilder();
        for (Skill s : Skill.values()) b.append(b.isEmpty() ? "" : " ").append(s.abbrev).append(' ').append(level(s));
        return b.toString();
    }

    /**
     * skill experience: levels come up while there is enough (at the top the rest is dropped). Returns the levels
     * reached, in order (empty: none).
     */
    public List<Integer> learn(Skill s, double amount) {
        List<Integer> up = new ArrayList<>();
        int i = s.ordinal();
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

    /** the trait that gives a head start in a skill (Inspiring gives none) */
    public static Trait traitFor(Skill s) {
        return switch (s) {
            case ATTACK -> Trait.AGGRESSIVE;
            case DEFENCE -> Trait.DEFENSIVE;
            case LOGISTICS -> Trait.LOGISTICIAN;
            case MANOEUVRE -> Trait.CAVALRY_LEADER;
        };
    }

    /** a new general's skills: each 1, or 2 a third of the time; the skill matching a trait of his one higher (at most 3) */
    public void rollSkills(Random r) {
        for (Skill s : Skill.values()) {
            int l = r.nextInt(3) == 0 ? 2 : 1;
            if (has(traitFor(s))) l++;
            level[s.ordinal()] = l;
            skillXp[s.ordinal()] = 0;
        }
    }

    /**
     * an older save without skills: worked out from what he has done (experience and battles) and his traits: 1, +1 at
     * half experience or 8 battles, +1 for the matching trait (at most 4)
     */
    void deriveSkills() {
        int base = 1 + (xp >= 0.5 || battles >= 8 ? 1 : 0);
        for (Skill s : Skill.values()) level[s.ordinal()] = Math.min(SCHOOL_CAP, base + (has(traitFor(s)) ? 1 : 0));
    }

    // ---------------------------------------------------------------- officer school (war.Operations.school)

    /** what a session at officer school costs: this times the level he is trained to (200, 300, 400) */
    public static double SCHOOL_COST_PER_LEVEL = 100;
    /** seconds of game time at school for each level above 1 he is trained to (to 2: 2 minutes, 3: 4, 4: 6) */
    public static int SCHOOL_SECONDS_PER_LEVEL = 120;
    /** town buildings that are officer schools (one student each at a time) */
    public static final java.util.Set<String> ACADEMIES = java.util.Set.of("military_academy", "ecole_polytechnique");

    public static double schoolCost(int toLevel) { return SCHOOL_COST_PER_LEVEL * toLevel; }

    public static long schoolTicks(int toLevel) { return 20L * SCHOOL_SECONDS_PER_LEVEL * Math.max(1, toLevel - 1); }

    /** 0..1 through his course */
    public double schoolProgress(long now) {
        if (!atSchool() || schoolUntil <= schoolFrom) return 0;
        return Math.max(0, Math.min(1, (now - schoolFrom) / (double) (schoolUntil - schoolFrom)));
    }

    /** a nation's officer schools: town, its name, and how many academies it has (complete ones) */
    public record Academy(UUID town, String name, int places) {}

    public static List<Academy> academies(Iterable<dev.octocraft.world.TownRecord> towns,
                                          java.util.function.Function<UUID, dev.octocraft.town.TownState> state, UUID nation) {
        List<Academy> out = new ArrayList<>();
        for (dev.octocraft.world.TownRecord t : towns) {
            if (!nation.equals(t.nation())) continue;
            dev.octocraft.town.TownState st = state.apply(t.id());
            if (st == null) continue;
            int n = 0;
            for (dev.octocraft.town.PlacedBuilding b : st.buildings) if (b.complete && ACADEMIES.contains(b.type.getPath())) n++;
            if (n > 0) out.add(new Academy(t.id(), t.name(), n));
        }
        return out;
    }

    /** students now at the school in town {@code town} */
    public static int students(Iterable<General> all, UUID town) {
        int n = 0;
        for (General g : all) if (town.equals(g.school)) n++;
        return n;
    }

    /** ranks by battles fought: 0, 3, 8, 15 (skills don't make rank: a general is promoted for what he has done) */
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
        if (attacking) m += bonus(Skill.ATTACK);
        if (has(Trait.CAVALRY_LEADER)) m += 0.25 * Field.armShare(d, UnitType.Tag.CAVALRY);
        return m;
    }

    /** multiplier on what the division shields with */
    public double defenceMul() { return 1 + command() + (has(Trait.DEFENSIVE) ? 0.2 : 0) + bonus(Skill.DEFENCE); }

    /** multiplier on the casualties the division takes */
    public double casualtiesMul(boolean attacking) {
        double m = attacking && has(Trait.AGGRESSIVE) ? 1.1 : 1;
        return m * (1 - bonus(attacking ? Skill.ATTACK : Skill.DEFENCE) / 2);
    }

    /** multiplier on the organisation the division loses */
    public double orgDamageMul() { return (has(Trait.INSPIRING) ? 0.8 : 1) * (1 - bonus(Skill.MANOEUVRE) * 0.75); }

    public double orgRecoveryMul() { return (has(Trait.INSPIRING) ? 1.3 : 1) * (1 + bonus(Skill.MANOEUVRE)); }

    public double entrenchMul() { return (has(Trait.DEFENSIVE) ? 1.5 : 1) * (1 + bonus(Skill.DEFENCE) * 1.25); }

    /** multiplier on ammunition, food and fodder used */
    public double useMul() { return (has(Trait.LOGISTICIAN) ? 0.7 : 1) * (1 - bonus(Skill.LOGISTICS)); }

    /** multiplier on how far a town (or depot) reaches the division with supplies */
    public double reachMul() { return (has(Trait.LOGISTICIAN) ? 1.25 : 1) * (1 + bonus(Skill.LOGISTICS)); }

    /** multiplier on men lost to hunger and morale lost to it */
    public double hungerMul() {
        return (has(Trait.LOGISTICIAN) ? 0.5 : has(Trait.INSPIRING) ? 0.75 : 1) * (1 - bonus(Skill.LOGISTICS) * 1.25);
    }

    /** multiplier on the division's march speed */
    public double speedMul() { return 1 + bonus(Skill.MANOEUVRE); }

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
            t.putString("studying", studying == null ? Skill.ATTACK.name() : studying.name());
            t.putLong("schoolFrom", schoolFrom);
            t.putLong("schoolUntil", schoolUntil);
            t.putString("schoolName", schoolName);
        }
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
        int[] sk = t.getIntArray("skills");
        if (sk.length == 4) for (int i = 0; i < 4; i++) g.level[i] = Math.max(1, Math.min(MAX_LEVEL, sk[i]));
        else g.deriveSkills();                                          // a save from before the skills
        ListTag sx = t.getList("skillXp", Tag.TAG_DOUBLE);
        for (int i = 0; i < 4 && i < sx.size(); i++) g.skillXp[i] = sx.getDouble(i);
        ListTag pd = t.getList("pending", Tag.TAG_DOUBLE);
        for (int i = 0; i < 4 && i < pd.size(); i++) g.pending[i] = pd.getDouble(i);
        g.fought = t.contains("fought") ? t.getLong("fought") : -1;
        g.battleAt = t.getString("battleAt");
        g.beaten = t.getBoolean("beaten");
        if (t.hasUUID("school")) {
            g.school = t.getUUID("school");
            g.studying = Doctrine.parse(Skill.class, t.getString("studying"), Skill.ATTACK);
            g.schoolFrom = t.getLong("schoolFrom");
            g.schoolUntil = t.getLong("schoolUntil");
            g.schoolName = t.getString("schoolName");
        }
        return g;
    }
}
