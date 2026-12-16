package dev.octocraft.war;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.UUID;

/**
 * A general (playtest Q10): a named officer a nation raises for money and puts at the head of one division. He has one
 * or two traits, and gains experience and rank in battle. His division fights and is supplied better for him
 * (war.Field, war.Logistics). When his division is destroyed he may be killed or taken prisoner; when it surrenders he
 * is taken. Kept in {@code WorldSnapshot.generals}, so he is saved with the world and synced to every client.
 * <p>He has four skills (Attack, Defence, Logistics, Manoeuvre; {@link Skill}), each level 1 to 5: battle teaches the
 * ones he used (war.Field.generalsLearn) and officer school one at a time (war.Operations.school, up to
 * {@link #SCHOOL_CAP}). His rank still comes from battles fought. The skill levels, school, log and naming are shared
 * with the admirals ({@link Officer}).
 * In the field he is there himself, on horseback with his army or where he was sent (war.Commanders).
 */
public final class General extends Officer {
    /** what one costs out of the treasury to raise */
    public static double COST = 150;
    /** most generals a nation keeps */
    public static int MAX_PER_NATION = 12;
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

    /** at officer school: the skill */
    public Skill studying;

    public int level(Skill s) { return level[s.ordinal()]; }

    /** 0..1 toward the next level (1 at the top) */
    public double progress(Skill s) { return progressAt(s.ordinal()); }

    /** the bonus a skill gives: PER_LEVEL a level above 1 */
    public double bonus(Skill s) { return bonusAt(s.ordinal()); }

    @Override protected int studyingIndex() { return studying == null ? 0 : studying.ordinal(); }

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
    public List<Integer> learn(Skill s, double amount) { return learnAt(s.ordinal(), amount); }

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

    /** town buildings that are officer schools (one student each at a time) */
    public static final java.util.Set<String> ACADEMIES = java.util.Set.of("military_academy", "ecole_polytechnique");

    public static List<Academy> academies(Iterable<dev.octocraft.world.TownRecord> towns,
                                          java.util.function.Function<UUID, dev.octocraft.town.TownState> state, UUID nation) {
        return academies(towns, state, nation, ACADEMIES, false);
    }

    /** ranks by battles fought: 0, 3, 8, 15 (skills don't make rank: a general is promoted for what he has done) */
    public static final String[] RANKS = {"Brigadier General", "Major General", "Lieutenant General", "General"};

    @Override protected String[] ranks() { return RANKS; }

    public final List<Trait> traits = new ArrayList<>();
    /** the division he commands, or null */
    public UUID division;

    // ---------------------------------------------------------------- his army and its operation (war.Operations)

    /** the name of the brigade he leads (war.Brigades), "" for a plain army */
    public String brigade = "";
    /** divisions attached to his command besides his own: with it, his army */
    public final List<UUID> attached = new ArrayList<>();

    /** the operational order he is carrying out */
    /** the risk his orders allow: the odds he wants before he attacks, what he settles for when he has waited, and how soon he breaks off */
    public enum Risk {
        LOW("Low", 1.8, 1.8, 1.3, "Attacks only with a clear advantage (about 9:5), however long he has to wait, and breaks off early"),
        MEDIUM("Medium", 1.3, 0.9, 1, "Wants good odds (about 4:3); waits a minute and a half for them, then settles for nearly even ones"),
        HIGH("High", 0.5, 0.5, 0.6, "Attacks even at 1:2 and fights on when it goes badly");

        public final String title, what;
        public final double odds, least, breakOff;

        Risk(String title, double odds, double least, double breakOff, String what) {
            this.title = title; this.odds = odds; this.least = least; this.breakOff = breakOff; this.what = what;
        }

        public Risk next() { return values()[(ordinal() + 1) % values().length]; }
    }

    public Risk risk = Risk.MEDIUM;

    public enum Plan { NONE, OFFENSIVE, DEFEND, MARCH }

    /**
     * his queued operations (Operations.operation with a "+"): "OFFENSIVE|x|z[|target]", "DEFEND|x|z[|target]" or
     * "MARCH|x|z", each begun when the one before is done (objective taken, arrived; a defence once the ground is held
     * and quiet for Operations.DEFEND_DONE seconds while something waits behind it)
     */
    public final List<String> queue = new ArrayList<>();
    /** game time the army was last seen in post and unthreatened on a defence (not saved) */
    public long quietSince;
    /** since when an offensive has waited for better odds: he wants less the longer he waits ({@link Operations}); not saved */
    public long waitSince;

    /** where he is in the field (war.Commanders): placed while he is out there; held: told to stand at (hx, hz), not with the army */
    public boolean placed, held;
    public double x, z, hx, hz;
    public float facing;
    /** carried off wounded until this game time */
    public long woundedUntil;

    public Plan plan = Plan.NONE;
    /** advise only: he keeps his bonuses but never acts on his own; the player gives every order (2026-12-14) */
    public boolean adviseOnly;
    /** the objective: a point, how far round it counts, and the enemy division or town aimed at (or null: an area) */
    public double tx, tz, radius = Operations.RADIUS;
    public UUID target;
    /** the army's strength when the offensive began (it ends when the force is spent) */
    public double startPower;
    /** divisions sent back to refit (they rejoin when whole again) and ones the player took under direct command */
    public final java.util.Set<UUID> refitting = new java.util.LinkedHashSet<>(), released = new java.util.LinkedHashSet<>();

    public General(UUID id, UUID nation, String name) {
        super(id, nation, name);
    }

    /** his own division and the attached ones */
    public List<UUID> army() {
        List<UUID> out = new ArrayList<>();
        if (division != null) out.add(division);
        for (UUID u : attached) if (!out.contains(u)) out.add(u);
        return out;
    }

    public boolean commands(UUID div) { return div != null && (div.equals(division) || attached.contains(div)); }

    public boolean has(Trait t) { return traits.contains(t); }

    public String traitList() {
        StringBuilder b = new StringBuilder();
        for (Trait t : traits) b.append(b.isEmpty() ? "" : ", ").append(t.title);
        return b.toString();
    }

    // ---------------------------------------------------------------- what he does for his division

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

    /** one trait, or two (a third of the time) */
    public static List<Trait> randomTraits(Random r) {
        List<Trait> all = new ArrayList<>(List.of(Trait.values()));
        java.util.Collections.shuffle(all, r);
        return new ArrayList<>(all.subList(0, r.nextInt(3) == 0 ? 2 : 1));
    }

    // ---------------------------------------------------------------- saving

    public CompoundTag toTag() {
        CompoundTag t = new CompoundTag();
        writeCommon(t);
        ListTag tr = new ListTag();
        for (Trait x : traits) tr.add(StringTag.valueOf(x.name()));
        t.put("traits", tr);
        if (division != null) t.putUUID("division", division);
        t.put("attached", uuids(attached));
        if (!brigade.isEmpty()) t.putString("brigade", brigade);
        t.putString("plan", plan.name());
        t.putDouble("tx", tx);
        t.putDouble("tz", tz);
        t.putDouble("radius", radius);
        if (target != null) t.putUUID("target", target);
        t.putDouble("startPower", startPower);
        t.put("refitting", uuids(refitting));
        t.put("released", uuids(released));
        if (adviseOnly) t.putBoolean("advise", true);
        if (risk != Risk.MEDIUM) t.putString("risk", risk.name());
        if (placed) {
            t.putDouble("px", x);
            t.putDouble("pz", z);
            if (held) { t.putDouble("hx", hx); t.putDouble("hz", hz); }
        }
        if (woundedUntil > 0) t.putLong("wounded", woundedUntil);
        if (!queue.isEmpty()) {
            ListTag q = new ListTag();
            for (String s : queue) q.add(StringTag.valueOf(s));
            t.put("queue", q);
        }
        if (school != null) t.putString("studying", studying == null ? Skill.ATTACK.name() : studying.name());
        return t;
    }

    public static General fromTag(CompoundTag t) {
        General g = new General(t.getUUID("id"), t.getUUID("nation"), t.getString("name"));
        for (Tag x : t.getList("traits", Tag.TAG_STRING)) {
            Trait tr = Doctrine.parse(Trait.class, x.getAsString(), null);
            if (tr != null && !g.traits.contains(tr)) g.traits.add(tr);
        }
        boolean hadSkills = g.readCommon(t);
        if (t.hasUUID("division")) g.division = t.getUUID("division");
        readUuids(t, "attached", g.attached);
        g.brigade = t.getString("brigade");
        g.plan = Doctrine.parse(Plan.class, t.getString("plan"), Plan.NONE);
        g.tx = t.getDouble("tx");
        g.tz = t.getDouble("tz");
        if (t.contains("radius")) g.radius = t.getDouble("radius");
        if (t.hasUUID("target")) g.target = t.getUUID("target");
        g.startPower = t.getDouble("startPower");
        readUuids(t, "refitting", g.refitting);
        readUuids(t, "released", g.released);
        g.adviseOnly = t.getBoolean("advise");
        g.risk = Doctrine.parse(Risk.class, t.getString("risk"), Risk.MEDIUM);
        if (t.contains("px")) {
            g.placed = true;
            g.x = t.getDouble("px");
            g.z = t.getDouble("pz");
            g.held = t.contains("hx");
            g.hx = t.getDouble("hx");
            g.hz = t.getDouble("hz");
        }
        g.woundedUntil = t.getLong("wounded");
        for (Tag x : t.getList("queue", Tag.TAG_STRING)) g.queue.add(x.getAsString());
        if (!hadSkills) g.deriveSkills();                               // a save from before the skills
        if (g.school != null) g.studying = Doctrine.parse(Skill.class, t.getString("studying"), Skill.ATTACK);
        return g;
    }
}
