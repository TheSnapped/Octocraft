package dev.octocraft.war;

import dev.octocraft.world.Nation;
import dev.octocraft.world.WorldSnapshot;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The four formations a nation raises (no division designer, 2026-12-10; the cavalry brigade added 2026-12-13, playtest
 * Q9), the first three cheapest to dearest:
 * <ol>
 *   <li><b>Militia Regiment</b>: four militia companies with rifle-muskets and a staff;</li>
 *   <li><b>Line Regiment</b>: three line companies and a rifle company with breech-loaders, a staff and a
 *   commissariat;</li>
 *   <li><b>Brigade</b>: four line companies, a rifle company, the nation's own elite company (Highlanders, Zouaves,
 *   Cossacks ...), a field battery and a cavalry squadron, with staff, commissariat and ambulance;</li>
 *   <li><b>Cavalry Brigade</b>: three hussar squadrons, two cuirassier squadrons and two dragoon squadrons (mounted
 *   infantry who fight on foot), a horse artillery battery and a staff. No wagon train: fast, but hungry for fodder.</li>
 * </ol>
 * They are kept as each nation's {@link DivisionTemplate}s under fixed ids, so the rest of the army code (training,
 * the field, soldiers) works on them unchanged.
 */
public final class Formations {
    public enum Tier {
        MILITIA("Militia Regiment", "Cheapest. Four companies of militia with rifle-muskets: holds ground, breaks easily."),
        LINE("Line Regiment", "Four companies of regulars with breech-loaders, a staff and its own supply wagon."),
        BRIGADE("Brigade", "The best and dearest: six companies including the nation's elite, a field battery and a cavalry squadron."),
        CAVALRY("Cavalry Brigade", "Hussars, cuirassiers, dragoons and horse artillery: twice the infantry's pace, but every horse eats fodder.");

        public final String title, description;

        Tier(String title, String description) {
            this.title = title;
            this.description = description;
        }
    }

    private Formations() {}

    /** the formation's fixed id for a nation */
    public static UUID id(UUID nation, Tier t) {
        return UUID.nameUUIDFromBytes(("octocraft:formation:" + nation + ":" + t.name()).getBytes(StandardCharsets.UTF_8));
    }

    public static Tier tierOf(DivisionTemplate d) {
        for (Tier t : Tier.values()) if (id(d.nation, t).equals(d.id)) return t;
        return null;
    }

    /** the culture's own elite company, or grenadiers */
    static String elite(String culture) {
        for (UnitType u : UnitType.ALL.values()) if (u.culture() != null && u.culture().equals(culture)) return u.id();
        return "grenadiers";
    }

    /** the formation's 20 slots: 16 line, then 4 support */
    public static List<String> slots(Tier t, String culture) {
        List<String> line = new ArrayList<>(), sup = new ArrayList<>();
        switch (t) {
            case MILITIA -> {
                for (int i = 0; i < 4; i++) line.add("militia");
                sup.add("hq");
            }
            case LINE -> {
                for (int i = 0; i < 3; i++) line.add("light_infantry");
                line.add("rifle_company");
                sup.add("hq");
                sup.add("supply_company");
            }
            case BRIGADE -> {
                for (int i = 0; i < 4; i++) line.add("light_infantry");
                line.add("rifle_company");
                line.add(elite(culture));
                line.add("artillery");
                line.add("cavalry");
                sup.add("hq");
                sup.add("supply_company");
                sup.add("field_hospital");
            }
            case CAVALRY -> {
                for (int i = 0; i < 3; i++) line.add("cavalry");          // hussars
                for (int i = 0; i < 2; i++) line.add("heavy_cavalry");    // cuirassiers
                for (int i = 0; i < 2; i++) line.add("dragoons");
                sup.add("hq");
                sup.add("artillery_company");                             // horse artillery: every gunner mounted
            }
        }
        while (line.size() < DivisionTemplate.LINE) line.add("");
        while (sup.size() < DivisionTemplate.SUPPORT) sup.add("");
        line.addAll(sup);
        return line;
    }

    /** the design the general staff draws up with a technology: the permanent division, and its 1916 pattern ("" name: none) */
    public static DivisionTemplate drawnUp(Nation n, String tech) {
        List<String> line = new ArrayList<>(), sup = new ArrayList<>(List.of("division_staff", "supply_company", "field_hospital"));
        String name;
        if (tech.equals("permanent_divisions")) {
            name = "Infantry Division";
            for (int i = 0; i < 8; i++) line.add("light_infantry");
            line.addAll(List.of("rifle_company", "rifle_company", "artillery", "artillery", "cavalry"));
            if (n.techs.contains("machine_gun")) line.add("mg_company");
            sup.add("radio_company");
        } else if (tech.equals("trench_systems")) {
            name = "Division, 1916 pattern";
            for (int i = 0; i < 5; i++) line.add("light_infantry");
            line.addAll(List.of("mg_company", "mg_company", "qf_battery", "qf_battery", "engineers"));
            if (n.techs.contains("trench_mortar")) line.add("mortar_company");
            if (n.techs.contains("heavy_howitzer")) line.add("heavy_howitzer_battery");
            if (!n.techs.contains("permanent_divisions")) sup.set(0, "hq");
            sup.add("radio_company");
        } else return null;
        while (line.size() < DivisionTemplate.LINE) line.add("");
        line.addAll(sup);
        DivisionTemplate d = new DivisionTemplate(UUID.nameUUIDFromBytes(("octocraft:drawn:" + n.id + ":" + tech).getBytes(StandardCharsets.UTF_8)), n.id, name);
        d.setSlots(line);
        return d;
    }

    /** a built-in starter formation (fixed: duplicate it in the army designer to change it)? */
    public static boolean builtIn(DivisionTemplate d) { return tierOf(d) != null; }

    /**
     * gives every nation its four starter formations, kept as built; the nation's own designs (war.ArmyBuilder; old
     * free-form designs of early saves come back as such) are left alone. True if anything changed.
     */
    public static boolean ensure(WorldSnapshot w) {
        boolean changed = false;                                    // (a disbanded nation's designs go with it: world.Disband)
        Map<UUID, DivisionTemplate> have = new java.util.HashMap<>(w.templates.size() * 2);
        for (DivisionTemplate x : w.templates) have.putIfAbsent(x.id, x);
        for (Nation n : w.nations.values()) {
            for (Tier t : Tier.values()) {
                UUID id = id(n.id, t);
                DivisionTemplate d = have.get(id);
                List<String> want = slots(t, n.culture);
                if (!dev.octocraft.world.tech.TechService.allowed(w, n, "unit:rifle_company"))      // regulars in their place until it learns of sharpshooters
                    want.replaceAll(x -> x.equals("rifle_company") ? "light_infantry" : x);
                if (d == null) {
                    d = new DivisionTemplate(id, n.id, t.title);
                    w.templates.add(d);
                    changed = true;
                }
                if (!d.slots().equals(want) || !d.name.equals(t.title) || !d.quality.standard()) {
                    d.name = t.title;
                    d.quality = ArmyQuality.STANDARD;
                    d.setSlots(want);
                    changed = true;
                }
            }
        }
        return changed;
    }
}
