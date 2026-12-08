package dev.octocraft.vehicle;

import dev.octocraft.world.Freight;
import net.minecraft.server.level.ServerLevel;

import java.util.Map;

/**
 * The aerial bombs aircraft carry, by the classes the air forces actually used: the 250 kg and 500 kg general-purpose
 * bombs of the continental air forces (SC 250, SC 500, FAB-250...) and the British and American 1,000 lb and
 * 2,000 lb (AN-M65, AN-M66). No incendiaries. A bomb's blast and crater grow with its charge (about half the weight
 * is explosive), so roughly with the cube root of the weight: a 2,000 lb bomb blows a crater half as wide again
 * as a 250 kg one.
 * <p>
 * An aircraft's bomb bay or racks hold a weight, not a number ({@link #capacity}); any mix that fits may be loaded.
 * Bombs go in the order the bomb aimer would salvo them: the heaviest first.
 */
public enum Bombs {
    KG250("octocraft:aerial_bombs", "250 kg", 250, new Armour.Gun("250 kg bomb", 60, 600, 60, 380, 9, 0), 4.5f),
    KG500("octocraft:bomb_500kg", "500 kg", 500, new Armour.Gun("500 kg bomb", 80, 800, 80, 480, 11.3f, 0), 5.6f),
    LB1000("octocraft:bomb_1000lb", "1,000 lb", 454, new Armour.Gun("1,000 lb bomb", 78, 780, 78, 470, 11f, 0), 5.5f),
    LB2000("octocraft:bomb_2000lb", "2,000 lb", 907, new Armour.Gun("2,000 lb bomb", 100, 1000, 100, 600, 14f, 0), 7f);

    public final String item, label;
    public final int kg;
    public final Armour.Gun gun;
    /** crater: the explosion's power (TNT is 4) */
    public final float crater;

    Bombs(String item, String label, int kg, Armour.Gun gun, float crater) {
        this.item = item; this.label = label; this.kg = kg; this.gun = gun; this.crater = crater;
    }

    public static Bombs of(String item) {
        for (Bombs b : values()) if (b.item.equals(item)) return b;
        return null;
    }

    /**
     * what the racks or bay lift (kg): close-support aircraft and fighter-bombers 1,000 (a Ju 87 D or a P-47 with
     * two 1,000 lb bombs), medium bombers 2,000 (He 111, B-25 class), heavies 4,000 (B-17 on a long trip, a
     * Lancaster's normal load and more)
     */
    public static int capacity(String model) {
        if (model.startsWith("cas_")) return 1000;
        if (model.startsWith("bomber_")) return VehicleSizes.get(model).length() > 19 ? 4000 : 2000;
        return 0;
    }

    /** the weight of bombs aboard (kg) */
    public static int loaded(Freight f) {
        int kg = 0;
        for (Bombs b : values()) kg += f.cargo.getOrDefault(b.item, 0) * b.kg;
        return kg;
    }

    /** bombs aboard, of every size */
    public static int count(Map<String, Integer> cargo) {
        int n = 0;
        for (Bombs b : values()) n += cargo.getOrDefault(b.item, 0);
        return n;
    }

    /** how many more of this bomb the aircraft can lift */
    public static int room(String model, Freight f, Bombs b) {
        return Math.max(0, (capacity(model) - loaded(f)) / b.kg);
    }

    /** the next bomb off the racks: the heaviest aboard (null: none left); a loose vehicle drops 250 kg bombs */
    static Bombs take(ServerLevel level, VehicleEntity v) {
        Freight f = Convoys.freight(level.getServer(), v.freight);
        if (f == null) return KG250;
        Bombs best = null;
        for (Bombs b : values()) if (f.cargo.getOrDefault(b.item, 0) > 0 && (best == null || b.kg > best.kg)) best = b;
        if (best == null) return null;
        int n = f.cargo.get(best.item);
        if (n == 1) f.cargo.remove(best.item); else f.cargo.put(best.item, n - 1);
        dev.octocraft.logistics.LogisticsService.changed();
        v.refreshAmmo(f);
        return best;
    }

    /** the load as the pilot reads it: "2 x 1,000 lb, 4 x 250 kg" */
    public static String describe(Map<String, Integer> cargo) {
        StringBuilder s = new StringBuilder();
        for (int i = values().length - 1; i >= 0; i--) {
            Bombs b = values()[i];
            int n = cargo.getOrDefault(b.item, 0);
            if (n > 0) s.append(s.isEmpty() ? "" : ", ").append(n).append(" x ").append(b.label);
        }
        return s.toString();
    }
}
