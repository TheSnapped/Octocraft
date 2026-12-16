package dev.octocraft.world;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;

/**
 * How an AI-led state is to be run ({@link StateAi}): what its founder wrote into its charter. The governor spends the
 * state's people and goods by the weights, and settles, trades, arms and makes war as far as the rest allows. Kept on the
 * {@link Nation}; a nation without one is led by its players.
 */
public final class Charter {
    /** what the governor puts people and goods into: 0 (nothing beyond need) to 4 (before all else) */
    public enum Aim {
        GROWTH("Settlement", "Homes, schools, clinics and the next town level"),
        FARMS("Farms and raw goods", "Farms, plantations, camps and mines on the land's deposits"),
        INDUSTRY("Industry", "Works, foundries and mills"),
        TRADE("Trade", "Depots, ports, trading houses, and goods for its partners"),
        ARMY("Army", "Barracks, arms and regiments"),
        DEFENCE("Fortification", "Blockhouses, rifle pits and batteries");

        public final String title, what;

        Aim(String title, String what) { this.title = title; this.what = what; }
    }

    public enum Expansion {
        NONE("Stay within bounds", "It founds no new settlements, whatever land you give it"),
        CAREFUL("Settle nearby", "A new settlement now and then near its towns, only on land you give it"),
        EAGER("Settle far and wide", "Settles any land you give it as soon as a town can spare the people");

        public final String title, what;

        Expansion(String title, String what) { this.title = title; this.what = what; }
    }

    public enum Natives {
        FRIENDLY("Trade and friendship", "Embassies, trade agreements and gifts; keeps off their land"),
        DISTANT("Leave them be", "Keeps off their land and away from their affairs"),
        CONQUEST("Conquest", "Makes war on native peoples near its towns when strong enough; the land it takes is yours");

        public final String title, what;

        Natives(String title, String what) { this.title = title; this.what = what; }
    }

    public enum War {
        DEFENSIVE("Defend its own", "The army stands before its own towns, in any war"),
        LOYAL("Fight the overlord's wars", "Takes the offensive when the odds are fair"),
        BOLD("Always attack", "Takes the offensive at even odds and presses it");

        public final String title, what;

        War(String title, String what) { this.title = title; this.what = what; }
    }

    public enum Freedom {
        TIED("Tied to the founder", "Its laws follow the founder's. Loyalty falls slowly with no say of its own"),
        SELF_GOVERNING("Self-governing", "Keeps its own laws. Steady loyalty; its charter can be changed now and then"),
        FREE_HAND("A free hand", "Runs its own affairs and is loyal for it, but resents every change to its charter");

        public final String title, what;

        Freedom(String title, String what) { this.title = title; this.what = what; }
    }

    /** a kind of state to begin the designer from */
    public enum Kind {
        COMPANY("Trading company", new int[] {1, 3, 1, 4, 1, 1}, Expansion.CAREFUL, Natives.FRIENDLY, War.DEFENSIVE, Freedom.FREE_HAND),
        COLONY("Settler colony", new int[] {4, 3, 1, 1, 1, 1}, Expansion.EAGER, Natives.DISTANT, War.DEFENSIVE, Freedom.SELF_GOVERNING),
        MARCH("Military frontier", new int[] {1, 2, 2, 0, 4, 3}, Expansion.CAREFUL, Natives.DISTANT, War.LOYAL, Freedom.TIED),
        MINES("Mining concession", new int[] {1, 4, 3, 2, 0, 1}, Expansion.NONE, Natives.DISTANT, War.DEFENSIVE, Freedom.TIED),
        WORKSHOP("Industrial dominion", new int[] {2, 2, 4, 2, 1, 1}, Expansion.NONE, Natives.DISTANT, War.LOYAL, Freedom.SELF_GOVERNING),
        CONQUERORS("Company of conquest", new int[] {1, 2, 2, 2, 4, 1}, Expansion.CAREFUL, Natives.CONQUEST, War.BOLD, Freedom.FREE_HAND);

        public final String title;
        final int[] aims;
        final Expansion expansion;
        final Natives natives;
        final War war;
        final Freedom freedom;

        Kind(String title, int[] aims, Expansion e, Natives n, War w, Freedom f) {
            this.title = title; this.aims = aims; this.expansion = e; this.natives = n; this.war = w; this.freedom = f;
        }

        public Charter charter() {
            Charter c = new Charter();
            System.arraycopy(aims, 0, c.aims, 0, aims.length);
            c.expansion = expansion; c.natives = natives; c.war = war; c.freedom = freedom;
            return c;
        }
    }

    public static final int MAX_AIM = 4, LOG = 14;

    public final int[] aims = {2, 2, 2, 2, 1, 1};
    public Expansion expansion = Expansion.CAREFUL;
    public Natives natives = Natives.DISTANT;
    public War war = War.LOYAL;
    public Freedom freedom = Freedom.SELF_GOVERNING;
    /** who runs it */
    public String governor = "";
    /** the nation that founded it (its first overlord) */
    public UUID founder;
    /** 0 to 100: what it thinks of its overlord */
    public double loyalty = 70;
    /** when it last was told to change (game time) */
    public long changedAt = Long.MIN_VALUE / 2;
    /** what the governor did last and why, the newest first: {@code "day|text"} */
    public final List<String> log = new ArrayList<>();
    /** not saved: what each town is waiting for, for the screen */
    public String doing = "";

    public int aim(Aim a) { return aims[a.ordinal()]; }

    public void note(long day, String text) {
        for (int i = 0; i < Math.min(3, log.size()); i++) if (log.get(i).endsWith("|" + text)) return;
        log.add(0, day + "|" + text);
        while (log.size() > LOG) log.remove(log.size() - 1);
    }

    /** the terms its overlord may set, as sent by the designer */
    public CompoundTag terms() {
        CompoundTag t = new CompoundTag();
        t.putIntArray("aims", aims.clone());
        t.putInt("expansion", expansion.ordinal());
        t.putInt("natives", natives.ordinal());
        t.putInt("war", war.ordinal());
        t.putInt("freedom", freedom.ordinal());
        return t;
    }

    /** takes the terms over; anything out of bounds is brought within them */
    public void setTerms(CompoundTag t) {
        int[] a = t.getIntArray("aims");
        for (int i = 0; i < aims.length; i++) aims[i] = i < a.length ? Math.max(0, Math.min(MAX_AIM, a[i])) : 1;
        expansion = pick(Expansion.values(), t.getInt("expansion"));
        natives = pick(Natives.values(), t.getInt("natives"));
        war = pick(War.values(), t.getInt("war"));
        freedom = pick(Freedom.values(), t.getInt("freedom"));
    }

    private static <T> T pick(T[] v, int i) { return v[Math.max(0, Math.min(v.length - 1, i))]; }

    public CompoundTag toTag() {
        CompoundTag t = terms();
        t.putString("governor", governor);
        if (founder != null) t.putUUID("founder", founder);
        t.putDouble("loyalty", loyalty);
        t.putLong("changed", changedAt);
        t.putString("doing", doing);
        ListTag l = new ListTag();
        for (String s : log) l.add(StringTag.valueOf(s));
        t.put("log", l);
        return t;
    }

    public static Charter fromTag(CompoundTag t) {
        Charter c = new Charter();
        c.setTerms(t);
        c.governor = t.getString("governor");
        c.founder = t.hasUUID("founder") ? t.getUUID("founder") : null;
        c.loyalty = Math.max(0, Math.min(100, t.getDouble("loyalty")));
        c.changedAt = t.getLong("changed");
        c.doing = t.getString("doing");
        ListTag l = t.getList("log", Tag.TAG_STRING);
        for (int i = 0; i < Math.min(LOG, l.size()); i++) c.log.add(l.getString(i));
        return c;
    }
}
