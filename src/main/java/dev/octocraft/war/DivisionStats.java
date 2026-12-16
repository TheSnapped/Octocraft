package dev.octocraft.war;

import dev.octocraft.war.UnitType.Tag;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

/**
 * What a division template adds up to: its stats, cost in men and equipment, and the combination bonuses
 * (synergies) its mix of units earns. Pure arithmetic over {@link UnitType}s, shared by server and client.
 */
public final class DivisionStats {
    public double soft, hard, defence, breakthrough, armour, piercing, hp, org, speed, recon, aa;
    /** 0..1: the share of the line that is armoured (enemy soft attack hits it less, hard attack more) */
    public double hardness;
    public int men, trainSeconds, lineUnits, supportUnits;
    public final Map<String, Integer> equipment = new LinkedHashMap<>();
    public final List<Bonus> bonuses = new ArrayList<>();
    /** the design's quality dials (ArmyQuality), as applied */
    public ArmyQuality quality = ArmyQuality.STANDARD;
    /** coins to raise it; the multiplier on its men's daily pay (men-weighted, UnitProfile.upkeep x training) */
    public int cost;
    public double upkeepFactor = 1;
    /** the line's longest reach (blocks), mean reload (s) and accuracy, and its best charge bonus (UnitProfile, with quality) */
    public double fireRange, reload, accuracy, chargeBonus;
    /** the share of its riflemen with the magazine rifle (0..1) */
    public double magazine;
    /** horses and guns in it (what the fodder and shell supply scale with) */
    public int horses, guns;

    /** coins a day in pay for its men (world.law.Treasury: men x pay x upkeep factor) */
    public double upkeepPerDay() { return men * dev.octocraft.world.law.Treasury.SOLDIER_PAY * upkeepFactor; }

    /** coins to raise it per man */
    public double costPerMan() { return men == 0 ? 0 : cost / (double) men; }

    /** an active combination bonus or penalty, with what it does */
    public record Bonus(String name, String effect, boolean penalty) {}

    private DivisionStats() {}

    private static long count(List<UnitType> units, Predicate<UnitType> p) { return units.stream().filter(p).count(); }

    private static boolean any(List<UnitType> units, String... ids) {
        for (UnitType u : units) for (String id : ids) if (u.id().equals(id)) return true;
        return false;
    }

    public static DivisionStats of(List<String> line, List<String> support) { return of(line, support, ArmyQuality.STANDARD); }

    /** a design's stats at the given quality (ArmyQuality: training, arms, strength) */
    public static DivisionStats of(List<String> line, List<String> support, ArmyQuality q) { return of(line, support, q, 0); }

    /** ... with {@code magazine} (0..1) of its rifles magazine rifles */
    public static DivisionStats of(List<String> line, List<String> support, ArmyQuality q, double magazine) {
        if (q == null) q = ArmyQuality.STANDARD;
        DivisionStats d = new DivisionStats();
        d.quality = q;
        List<UnitType> l = line.stream().map(UnitType::get).filter(u -> u != null && !u.support()).toList();
        List<UnitType> s = support.stream().map(UnitType::get).filter(u -> u != null && u.support()).toList();
        List<UnitType> all = new ArrayList<>(l);
        all.addAll(s);
        d.lineUnits = l.size();
        d.supportUnits = s.size();
        if (all.isEmpty()) return d;
        double armourMax = 0, armourSum = 0, pierceMax = 0, pierceSum = 0, orgSum = 0;
        d.speed = Double.MAX_VALUE;
        for (UnitType u : all) {
            var st = u.stats();
            d.soft += st.soft(); d.hard += st.hard(); d.defence += st.defence(); d.breakthrough += st.breakthrough();
            d.hp += st.hp(); d.recon += st.recon(); d.aa += st.aa();
            d.speed = Math.min(d.speed, st.speed());
            d.men += q.men(u.men());
            d.trainSeconds = Math.max(d.trainSeconds, u.trainSeconds());
            kit(d, u, q);
        }
        for (UnitType u : l) {
            armourMax = Math.max(armourMax, u.stats().armour()); armourSum += u.stats().armour();
            orgSum += u.stats().org();
        }
        for (UnitType u : all) { pierceMax = Math.max(pierceMax, u.stats().piercing()); pierceSum += u.stats().piercing(); }
        // a division is as well armoured as its best tanks, watered down by everything softer beside them
        d.armour = l.isEmpty() ? 0 : 0.4 * armourMax + 0.6 * armourSum / l.size();
        d.piercing = 0.4 * pierceMax + 0.6 * pierceSum / all.size();
        // a detachment of horse artillery or scouts alone (support units that fight) holds together like a line unit
        boolean fightingSupport = s.stream().anyMatch(u -> u.has(Tag.ARTILLERY) || u.has(Tag.CAVALRY));
        d.org = l.isEmpty() ? (fightingSupport ? 45 : 20) : orgSum / l.size();
        d.hardness = l.isEmpty() ? 0 : count(l, u -> u.has(Tag.ARMOUR) || u.has(Tag.MECHANISED)) / (double) l.size();
        d.trainSeconds += 10 * (l.size() + s.size());          // forming up the whole division takes a little longer

        synergies(d, l, s);
        quality(d, l, all, q);
        magazine(d, magazine);
        return d;
    }

    /** what a full issue of magazine rifles adds: fire, the hold of a line, seconds off the reload, reach */
    public static final double MAG_ATTACK = 0.35, MAG_DEFENCE = 0.25, MAG_RELOAD = 0.45, MAG_RANGE = 0.25;

    private static void magazine(DivisionStats d, double share) {
        int rifles = d.equipment.getOrDefault("octocraft:rifle", 0);
        int n = (int) Math.round(rifles * Math.max(0, Math.min(1, share)));
        if (n <= 0) return;
        if (n == rifles) d.equipment.remove("octocraft:rifle"); else d.equipment.put("octocraft:rifle", rifles - n);
        d.equipment.put("octocraft:magazine_rifle", n);
        d.magazine = n / (double) rifles;
        double m = n / (double) (rifles + d.equipment.getOrDefault("octocraft:musket", 0));        // (the militia's muskets stay muskets)
        d.soft *= 1 + MAG_ATTACK * m;
        d.defence *= 1 + MAG_DEFENCE * m;
        d.reload *= 1 - MAG_RELOAD * m;
        d.fireRange *= 1 + MAG_RANGE * m;
        d.bonuses.add(new Bonus("Magazine rifles", Math.round(d.magazine * 100) + "% of its rifles: +" + Math.round(MAG_ATTACK * m * 100) + "% attack, +"
                + Math.round(MAG_DEFENCE * m * 100) + "% defence, +" + Math.round(MAG_RANGE * m * 100) + "% range, quicker fire", false));
    }

    /** a unit's equipment bill at this quality: per-man kit scales with strength, old arms swap rifles for muskets */
    private static void kit(DivisionStats d, UnitType u, ArmyQuality q) {
        double f = q.strength().men;
        boolean guns = u.has(Tag.ARTILLERY) || u.support();
        int rifles = 0;
        for (var e : u.equipment().entrySet()) {
            String k = e.getKey();
            int n = e.getValue();
            boolean perMan = k.equals("octocraft:rifle") || k.equals("octocraft:musket") || k.equals("octocraft:uniform")
                    || k.equals("octocraft:cavalry_horse") && !guns;
            if (perMan && f != 1) n = Math.max(1, (int) Math.round(n * f));
            if (q.arms() == ArmyQuality.Arms.OLD && k.equals("octocraft:rifle")) k = "octocraft:musket";
            if (q.arms() == ArmyQuality.Arms.OLD && k.equals("octocraft:field_gun")) k = "octocraft:cannon";
            if (k.equals("octocraft:rifle")) rifles += n;
            if (k.equals("octocraft:cavalry_horse")) d.horses += n;
            if (k.equals("octocraft:field_gun") || k.equals("octocraft:cannon")) d.guns += n;
            d.equipment.merge(k, n, Integer::sum);
        }
        if (q.arms() == ArmyQuality.Arms.FINE && rifles > 0)
            d.equipment.merge("octocraft:gun_parts", (rifles + ArmyQuality.FINE_RIFLES_PER_PART - 1) / ArmyQuality.FINE_RIFLES_PER_PART, Integer::sum);
    }

    /** cost, upkeep, the tactical figures, and the quality dials' multipliers (all 1 at the standard) */
    private static void quality(DivisionStats d, List<UnitType> l, List<UnitType> all, ArmyQuality q) {
        double costSum = 0, payMen = 0, pay = 0, reloadSum = 0, accSum = 0;
        int fireUnits = 0;
        for (UnitType u : all) {
            UnitProfile p = u.profile();
            costSum += p.cost();
            int m = q.men(u.men());
            payMen += m;
            pay += m * p.upkeep();
        }
        for (UnitType u : l) {
            UnitProfile p = u.profile();
            d.fireRange = Math.max(d.fireRange, p.fireRange());
            d.chargeBonus = Math.max(d.chargeBonus, p.chargeBonus());
            if (p.fireRange() > 0) { reloadSum += p.reload(); accSum += p.accuracy(); fireUnits++; }
        }
        ArmyQuality.Training t = q.training();
        ArmyQuality.Arms a = q.arms();
        double str = q.strength().men;
        d.cost = (int) Math.round(costSum * t.cost * a.cost * str);
        d.upkeepFactor = payMen == 0 ? 1 : pay / payMen * t.upkeep;
        d.fireRange *= a.range;
        d.reload = fireUnits == 0 ? 0 : reloadSum / fireUnits * t.reload * a.reload;
        d.accuracy = fireUnits == 0 ? 0 : Math.min(1, accSum / fireUnits * t.accuracy);
        if (q.standard()) return;
        d.soft *= t.attack * a.attack * str;
        d.hard *= t.attack * a.attack * str;
        d.breakthrough *= t.attack * str;
        d.defence *= t.defence * str;
        d.hp *= str;
        d.org *= t.morale;
        d.speed *= a.speed;
        d.trainSeconds = (int) Math.round(d.trainSeconds * t.time);
        if (t != ArmyQuality.Training.DRILLED) d.bonuses.add(new Bonus(t.title, t.tip, t == ArmyQuality.Training.RAW));
        if (a != ArmyQuality.Arms.STANDARD) d.bonuses.add(new Bonus(a.title, a.tip, a == ArmyQuality.Arms.OLD));
        if (q.strength() != ArmyQuality.Strength.FULL) d.bonuses.add(new Bonus(q.strength().title, q.strength().tip, false));
    }

    private static void synergies(DivisionStats d, List<UnitType> l, List<UnitType> s) {
        long infantry = count(l, u -> u.has(Tag.INFANTRY));
        long tanks = count(l, u -> u.has(Tag.TANK));
        long mech = count(l, u -> u.has(Tag.MECHANISED) && u.has(Tag.INFANTRY));
        long foot = count(l, u -> u.has(Tag.FOOT) || u.has(Tag.CAVALRY));
        boolean artillery = count(l, u -> u.has(Tag.ARTILLERY)) > 0 || any(s, "artillery_company");
        boolean spotters = any(l, "cavalry", "rifle_company", "light_company", "mounted_rifles") || any(s, "recon_company", "observers", "balloon_company");
        boolean engineers = any(l, "engineers") || any(s, "engineer_company");

        // ---- combination bonuses (period combined arms)
        long cavalry = count(l, u -> u.has(Tag.CAVALRY));
        if (infantry >= 2 && artillery && cavalry >= 1) {
            d.soft *= 1.10; d.breakthrough *= 1.10;
            d.bonuses.add(new Bonus("Three arms", "Infantry, guns and horse together: +10% soft attack, +10% breakthrough", false));
        }
        if (any(l, "heavy_cavalry", "lancers") && (any(l, "artillery", "howitzer_battery", "rocket_battery") || any(s, "artillery_company"))) {
            d.breakthrough *= 1.15;
            d.bonuses.add(new Bonus("Guns and the charge", "The battery shakes the line, the heavy cavalry breaks it: +15% breakthrough", false));
        }
        if (artillery && spotters) {
            double arty = 0;
            for (UnitType u : l) if (u.has(Tag.ARTILLERY)) arty += u.stats().soft();
            for (UnitType u : s) if (u.has(Tag.ARTILLERY)) arty += u.stats().soft();
            d.soft += arty * 0.20;
            d.bonuses.add(new Bonus("Spotted fire", "Scouts find targets for the guns: batteries and mortars +20% soft attack", false));
        }
        if (engineers && infantry >= 2) {
            d.breakthrough *= 1.10; d.defence *= 1.05;
            d.bonuses.add(new Bonus("Sappers forward", "Sappers lead the infantry through obstacles: +10% breakthrough, +25% against works, dig in faster", false));
        }
        if (any(l, "rifle_company") && infantry >= 3) {
            d.soft *= 1.05; d.defence *= 1.05;
            d.bonuses.add(new Bonus("Skirmish screen", "Riflemen in open order ahead of the line: +5% soft attack and defence", false));
        }
        // ---- support companies
        boolean permanent = any(s, "division_staff");
        if (permanent) {
            d.org *= 1.15; d.defence *= 1.08; d.breakthrough *= 1.08;
            d.bonuses.add(new Bonus("Permanent division", "All arms under one staff: +15% organisation, +8% defence and breakthrough, no loss for a mixed formation", false));
        } else if (any(s, "hq")) {
            d.org *= 1.10; d.defence *= 1.05; d.breakthrough *= 1.05;
            d.bonuses.add(new Bonus("Commanding officer", "+10% organisation, +5% defence and breakthrough", false));
        }
        if (any(s, "radio_company")) {
            d.soft *= 1.10; d.hard *= 1.10;
            d.bonuses.add(new Bonus("Telegraph", "+10% soft and hard attack, organisation recovers 25% faster", false));
        }
        if (any(s, "observers") && artillery) {
            double arty = 0;
            for (UnitType u : l) if (u.has(Tag.ARTILLERY)) arty += u.stats().soft();
            for (UnitType u : s) if (u.has(Tag.ARTILLERY)) arty += u.stats().soft();
            d.soft += arty * 0.15;
            d.bonuses.add(new Bonus("Signallers", "Guns +15% soft attack; can call fire from friendly batteries nearby", false));
        }
        if (any(s, "engineer_company")) {
            d.defence *= 1.10;
            d.bonuses.add(new Bonus("Field engineering", "+10% defence, no penalty crossing rivers", false));
        }
        // ---- penalties
        long kinds = l.stream().map(UnitType::id).distinct().count();
        if (kinds > 5 && !permanent) {
            double cut = 0.03 * (kinds - 5);
            d.org *= 1 - cut;
            d.bonuses.add(new Bonus("Mixed formation", "-" + Math.round(cut * 100) + "% organisation: " + kinds + " different line units (5 or fewer for none)", true));
        }
        if (foot > 0 && count(l, u -> u.vehicle()) > 0) {
            d.bonuses.add(new Bonus("Marching pace", "Units on foot hold the whole division to " + Math.round(d.speed) + " km/h", true));
        }
        if (tanks > 0 && infantry == 0) {
            d.defence *= 0.85;
            d.bonuses.add(new Bonus("Unsupported armour", "Tanks without infantry are vulnerable to close assault: -15% defence", true));
        }
    }
}
