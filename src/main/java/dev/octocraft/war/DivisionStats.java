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

    /** an active combination bonus or penalty, with what it does */
    public record Bonus(String name, String effect, boolean penalty) {}

    private DivisionStats() {}

    private static long count(List<UnitType> units, Predicate<UnitType> p) { return units.stream().filter(p).count(); }

    private static boolean any(List<UnitType> units, String... ids) {
        for (UnitType u : units) for (String id : ids) if (u.id().equals(id)) return true;
        return false;
    }

    public static DivisionStats of(List<String> line, List<String> support) {
        DivisionStats d = new DivisionStats();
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
            d.men += u.men();
            d.trainSeconds = Math.max(d.trainSeconds, u.trainSeconds());
            u.equipment().forEach((k, n) -> d.equipment.merge(k, n, Integer::sum));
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
        return d;
    }

    private static void synergies(DivisionStats d, List<UnitType> l, List<UnitType> s) {
        long infantry = count(l, u -> u.has(Tag.INFANTRY));
        long tanks = count(l, u -> u.has(Tag.TANK));
        long mech = count(l, u -> u.has(Tag.MECHANISED) && u.has(Tag.INFANTRY));
        long foot = count(l, u -> u.has(Tag.FOOT) || u.has(Tag.CAVALRY));
        boolean artillery = any(l, "artillery", "mortar_team", "siege_battery") || any(s, "artillery_company");
        boolean spotters = any(l, "cavalry", "rifle_company") || any(s, "recon_company", "observers");
        boolean engineers = any(l, "engineers") || any(s, "engineer_company");

        // ---- combination bonuses (period combined arms)
        long cavalry = count(l, u -> u.has(Tag.CAVALRY));
        if (infantry >= 2 && artillery && cavalry >= 1) {
            d.soft *= 1.10; d.breakthrough *= 1.10;
            d.bonuses.add(new Bonus("Three arms", "Infantry, guns and horse together: +10% soft attack, +10% breakthrough", false));
        }
        if (any(l, "heavy_cavalry") && (any(l, "artillery") || any(s, "artillery_company"))) {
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
        if (any(s, "hq")) {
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
        if (kinds > 5) {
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
