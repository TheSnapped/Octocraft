package dev.octocraft.war.navy;

import dev.octocraft.war.Officer;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.UUID;

/**
 * An admiral: the navy's general. A named officer the nation raises from the treasury and hoists his flag in one ship
 * (his flagship); the fleet she sails in is his own, and other fleets may be attached to his command (as divisions to a
 * general). He has one or two traits and four naval skills (Gunnery, Seamanship, Logistics, Blockade; {@link Skill}),
 * each level 1 to 5: naval battles teach Gunnery and Seamanship, long voyages Seamanship and Logistics, keeping a
 * blockade Blockade; and officer school at a Naval Academy teaches one at a time, as the generals' Military Academy does
 * ({@link Officer}). His ships fight, steam and blockade better for him (war.navy.Fleets), and he carries out an
 * operation with them ({@link NavalOps}). When his flagship sinks he may be killed, taken, or shift his flag.
 * Kept in {@code WorldSnapshot.admirals}: saved with the world and synced to every client.
 */
public final class Admiral extends Officer {
    /** what one costs out of the treasury to raise */
    public static double COST = 200;
    /** most admirals a nation keeps */
    public static int MAX_PER_NATION = 8;
    /** a die for his fate when his flagship goes down (a devtest may fix it) */
    public static java.util.function.DoubleSupplier ROLL = Math::random;

    public enum Trait {
        GUNNERY_EXPERT("Gunnery Expert", "His ships' guns hit 15% harder."),
        BLOCKADER("Blockader", "His fleet counts 30% stronger holding a blockade, and stops 30% more blockade runners and merchantmen."),
        RAIDER("Raider", "His fleet sinks enemy merchant shipping 30% more often, and steams 5% faster."),
        CAUTIOUS("Cautious", "Wants better odds (8:5) before giving battle, breaks off sooner (at half strength), and his ships take 10% less damage."),
        AGGRESSIVE("Aggressive", "Gives battle at worse odds (9:10), +10% gunnery, fights on to a quarter strength, but takes 10% more damage."),
        INSPIRING("Inspiring", "Damaged ships fight on almost at full rate, and his ships take 10% less damage.");

        public final String title, effect;

        Trait(String title, String effect) { this.title = title; this.effect = effect; }
    }

    /** his four skills, each level 1 to {@link #MAX_LEVEL}: each level above 1 adds the numbers below */
    public enum Skill {
        GUNNERY("Gunnery", "Gun", "+4% damage from his ships' guns, a level"),
        SEAMANSHIP("Seamanship", "Sea", "+4% speed and 2% less damage taken (handling, weather, manoeuvre), a level"),
        LOGISTICS("Logistics", "Log", "4% less coal burnt and 8% faster repairs in port, a level"),
        BLOCKADE("Blockade", "Blk", "+8% blockade strength and 8% more merchantmen and runners intercepted, a level");

        public final String title, abbrev, effect;

        Skill(String title, String abbrev, String effect) { this.title = title; this.abbrev = abbrev; this.effect = effect; }
    }

    /** ranks by battles fought: 0, 3, 8, 15 */
    public static final String[] RANKS = {"Commodore", "Rear Admiral", "Vice Admiral", "Admiral"};

    /** the Naval Academy buildings (one student each at a time; only in a town with a port) */
    public static final java.util.Set<String> ACADEMIES = java.util.Set.of("naval_academy");

    public final List<Trait> traits = new ArrayList<>();
    /** at officer school: the skill */
    public Skill studying;

    /** the ship flying his flag (null: ashore), and the fleet she is in (kept up to date by NavalOps) */
    public UUID flagship, fleet;
    /** fleets attached to his command besides his own: with it, his command */
    public final List<UUID> attached = new ArrayList<>();

    /** the operation he is carrying out */
    public enum Plan { NONE, HUNT, BLOCKADE, ESCORT, BOMBARD }

    public Plan plan = Plan.NONE;
    /** the objective: a point, how far round it counts, and the town (blockade, bombard) or fleet aimed at, or null */
    public double tx, tz, radius = NavalOps.RADIUS;
    public UUID target;
    /** fleets sent home to repair or coal (they rejoin when fit) and ones the player took under direct command */
    public final java.util.Set<UUID> refitting = new java.util.LinkedHashSet<>(), released = new java.util.LinkedHashSet<>();
    /** blocks sailed toward the next voyage lesson (Seamanship and Logistics) */
    public double voyage;
    /**
     * advise only: he keeps his bonuses but never fights his ships in battle or runs operations on his own; the player
     * gives every order (ships without one are fought by their captains)
     */
    public boolean adviseOnly;

    public Admiral(UUID id, UUID nation, String name) {
        super(id, nation, name);
    }

    @Override protected String[] ranks() { return RANKS; }

    @Override protected int studyingIndex() { return studying == null ? 0 : studying.ordinal(); }

    public int level(Skill s) { return level[s.ordinal()]; }

    public double progress(Skill s) { return progressAt(s.ordinal()); }

    public double bonus(Skill s) { return bonusAt(s.ordinal()); }

    public List<Integer> learn(Skill s, double amount) { return learnAt(s.ordinal(), amount); }

    public boolean has(Trait t) { return traits.contains(t); }

    public String traitList() {
        StringBuilder b = new StringBuilder();
        for (Trait t : traits) b.append(b.isEmpty() ? "" : ", ").append(t.title);
        return b.toString();
    }

    /** "Gun 2 Sea 1 Log 3 Blk 1" */
    public String skillLine() {
        StringBuilder b = new StringBuilder();
        for (Skill s : Skill.values()) b.append(b.isEmpty() ? "" : " ").append(s.abbrev).append(' ').append(level(s));
        return b.toString();
    }

    /** his own fleet and the attached ones */
    public List<UUID> fleets() {
        List<UUID> out = new ArrayList<>();
        if (fleet != null) out.add(fleet);
        for (UUID u : attached) if (!out.contains(u)) out.add(u);
        return out;
    }

    public boolean commands(UUID f) { return f != null && (f.equals(fleet) || attached.contains(f)); }

    /** the trait that gives a head start in a skill */
    public static Trait traitFor(Skill s) {
        return switch (s) {
            case GUNNERY -> Trait.GUNNERY_EXPERT;
            case SEAMANSHIP -> Trait.RAIDER;
            case LOGISTICS -> Trait.CAUTIOUS;
            case BLOCKADE -> Trait.BLOCKADER;
        };
    }

    /** a new admiral's skills: each 1, or 2 a third of the time; the skill matching a trait of his one higher */
    public void rollSkills(Random r) {
        for (Skill s : Skill.values()) {
            int l = r.nextInt(3) == 0 ? 2 : 1;
            if (has(traitFor(s))) l++;
            level[s.ordinal()] = l;
            skillXp[s.ordinal()] = 0;
        }
    }

    /** one trait, or two (a third of the time); never both Cautious and Aggressive */
    public static List<Trait> randomTraits(Random r) {
        List<Trait> all = new ArrayList<>(List.of(Trait.values()));
        java.util.Collections.shuffle(all, r);
        List<Trait> out = new ArrayList<>(all.subList(0, r.nextInt(3) == 0 ? 2 : 1));
        if (out.contains(Trait.CAUTIOUS) && out.contains(Trait.AGGRESSIVE)) out.remove(Trait.AGGRESSIVE);
        return out;
    }

    // ---------------------------------------------------------------- what he does for his ships

    /** multiplier on the damage his ships' guns do */
    public double fireMul() {
        return 1 + command() + (has(Trait.GUNNERY_EXPERT) ? 0.15 : 0) + (has(Trait.AGGRESSIVE) ? 0.1 : 0) + bonus(Skill.GUNNERY);
    }

    /** multiplier on the damage his ships take */
    public double damageTakenMul() {
        double m = (has(Trait.CAUTIOUS) ? 0.9 : 1) * (has(Trait.AGGRESSIVE) ? 1.1 : 1) * (has(Trait.INSPIRING) ? 0.9 : 1);
        return m * (1 - bonus(Skill.SEAMANSHIP) / 2);
    }

    /** a damaged ship's rate of fire: 0.4 + 0.6 x her state, or nearly full for an Inspiring admiral */
    public double damagedFire(double share) { return has(Trait.INSPIRING) ? 0.85 + 0.15 * share : 0.4 + 0.6 * share; }

    /** multiplier on his fleet's speed */
    public double speedMul() { return (1 + bonus(Skill.SEAMANSHIP)) * (has(Trait.RAIDER) ? 1.05 : 1); }

    /** multiplier on the coal his ships burn */
    public double burnMul() { return 1 - bonus(Skill.LOGISTICS); }

    /** multiplier on how fast his ships are repaired in port */
    public double repairMul() { return 1 + 2 * bonus(Skill.LOGISTICS); }

    /** multiplier on his fleet's strength in a blockade */
    public double blockadeMul() { return (has(Trait.BLOCKADER) ? 1.3 : 1) + 2 * bonus(Skill.BLOCKADE); }

    /** multiplier on the chance his fleet sinks a merchantman (raiding or holding a blockade) */
    public double raidMul() { return (has(Trait.RAIDER) ? 1.3 : 1) * (has(Trait.BLOCKADER) ? 1.3 : 1) * (1 + 2 * bonus(Skill.BLOCKADE)); }

    /** his fleet breaks off for home below this share of its strength */
    public double breakOff() { return has(Trait.CAUTIOUS) ? 0.5 : has(Trait.AGGRESSIVE) ? 0.25 : has(Trait.INSPIRING) ? 0.3 : 0.35; }

    // ---------------------------------------------------------------- in a tactical battle (NavalBattle)

    /** a gun's reload time multiplied by this: Gunnery, and a Gunnery Expert's drill */
    public double reloadMul() { return (1 - bonus(Skill.GUNNERY)) * (has(Trait.GUNNERY_EXPERT) ? 0.9 : 1); }

    /** the share of shot that hits multiplied by this: his rank and experience */
    public double accuracyMul() { return 1 + command(); }

    /** his crews' morale raised by this: any admiral's presence, more for an Inspiring or Aggressive one */
    public double moraleBonus() {
        return NavalTactics.ADMIRAL_MORALE + (has(Trait.INSPIRING) ? NavalTactics.INSPIRING_MORALE : 0) + (has(Trait.AGGRESSIVE) ? 0.03 : 0);
    }

    /** degrees off the wind his ships can lie: Seamanship points them higher */
    public double irons() { return NavalTactics.IRONS - NavalTactics.POINTING * (level(Skill.SEAMANSHIP) - 1); }

    /** his ships' turning: Seamanship */
    public double turnMul() { return 1 + 2 * bonus(Skill.SEAMANSHIP); }

    /** blocks he likes to fight at: an Aggressive admiral closes, a Cautious one keeps off */
    public double battleRange() {
        return has(Trait.AGGRESSIVE) ? NavalTactics.RANGE_AGGRESSIVE : has(Trait.CAUTIOUS) ? NavalTactics.RANGE_CAUTIOUS : NavalTactics.RANGE_NORMAL;
    }

    /** a ship of his breaks off this much sooner (a share of hull or morale): Cautious earlier, Aggressive later */
    public double fleeSooner() { return has(Trait.CAUTIOUS) ? 0.08 : has(Trait.AGGRESSIVE) ? -0.07 : 0; }

    /** the odds he wants before seeking battle */
    public double needOdds() { return has(Trait.AGGRESSIVE) ? NavalOps.AGGRESSIVE_ODDS : has(Trait.CAUTIOUS) ? NavalOps.CAUTIOUS_ODDS : NavalOps.NEED_ODDS; }

    // ---------------------------------------------------------------- saving

    public CompoundTag toTag() {
        CompoundTag t = new CompoundTag();
        writeCommon(t);
        ListTag tr = new ListTag();
        for (Trait x : traits) tr.add(StringTag.valueOf(x.name()));
        t.put("traits", tr);
        if (flagship != null) t.putUUID("flagship", flagship);
        if (fleet != null) t.putUUID("fleet", fleet);
        t.put("attached", uuids(attached));
        t.putString("plan", plan.name());
        t.putDouble("tx", tx);
        t.putDouble("tz", tz);
        t.putDouble("radius", radius);
        if (target != null) t.putUUID("target", target);
        t.put("refitting", uuids(refitting));
        t.put("released", uuids(released));
        t.putDouble("voyage", voyage);
        if (adviseOnly) t.putBoolean("advise", true);
        if (school != null) t.putString("studying", studying == null ? Skill.GUNNERY.name() : studying.name());
        return t;
    }

    private static <E extends Enum<E>> E parse(Class<E> c, String s, E def) {
        try { return Enum.valueOf(c, s); } catch (IllegalArgumentException | NullPointerException e) { return def; }
    }

    public static Admiral fromTag(CompoundTag t) {
        Admiral a = new Admiral(t.getUUID("id"), t.getUUID("nation"), t.getString("name"));
        for (Tag x : t.getList("traits", Tag.TAG_STRING)) {
            Trait tr = parse(Trait.class, x.getAsString(), null);
            if (tr != null && !a.traits.contains(tr)) a.traits.add(tr);
        }
        a.readCommon(t);
        if (t.hasUUID("flagship")) a.flagship = t.getUUID("flagship");
        if (t.hasUUID("fleet")) a.fleet = t.getUUID("fleet");
        readUuids(t, "attached", a.attached);
        a.plan = parse(Plan.class, t.getString("plan"), Plan.NONE);
        a.tx = t.getDouble("tx");
        a.tz = t.getDouble("tz");
        if (t.contains("radius")) a.radius = t.getDouble("radius");
        if (t.hasUUID("target")) a.target = t.getUUID("target");
        readUuids(t, "refitting", a.refitting);
        readUuids(t, "released", a.released);
        a.voyage = t.getDouble("voyage");
        a.adviseOnly = t.getBoolean("advise");
        if (a.school != null) a.studying = parse(Skill.class, t.getString("studying"), Skill.GUNNERY);
        return a;
    }
}
