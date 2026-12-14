package dev.octocraft.client;

import dev.octocraft.world.Nation;
import dev.octocraft.world.Relation;
import dev.octocraft.world.WorldSnapshot;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.network.chat.Component;

/**
 * How subjects look on the maps (C31): a subject's land is drawn in its overlord's colour, in diagonal stripes of
 * that colour and a lighter shade of it (political mode), and in diplomacy mode as part of the viewer's family
 * (my subjects: my colour, striped; my overlord and its other subjects: {@link #OVERLORD}) rather than as allies.
 * Labels read "X (subject of Y)" where that fits. Pure functions of the synced state, so the devtest can check them.
 */
public final class SubjectLook {
    /** diplomacy mode: my overlord, and my overlord's other subjects (striped) */
    public static final int OVERLORD = 0x7E5BC2;
    /** stripes are this many chunks wide (two of each) */
    public static final int STRIPE = 2;

    private SubjectLook() {}

    /** the overlord of a nation, or null */
    @Nullable
    public static Nation overlord(WorldSnapshot s, Nation n) {
        UUID lord = n == null ? null : s.overlordOf(n.id);
        return lord == null ? null : s.nations.get(lord);
    }

    /** is this chunk of the owner's land drawn in the light stripe? (subjects only) */
    public static boolean lightStripe(int cx, int cz) {
        return Math.floorMod(cx + cz, STRIPE * 2) >= STRIPE;
    }

    /**
     * the fill colour of a chunk of {@code owner}'s land: political mode = the nation's colour, a subject's = its
     * overlord's, striped; diplomacy mode = {@link #relation}, striped for subjects (not the viewer's own land)
     */
    public static int fill(WorldSnapshot s, @Nullable Nation mine, Nation owner, boolean diplomacy, int cx, int cz) {
        Nation lord = overlord(s, owner);
        int base = diplomacy ? relation(s, mine, owner) : lord != null ? lord.colour : owner.colour;
        boolean striped = lord != null && !(diplomacy && mine != null && mine.id.equals(owner.id));
        return striped && lightStripe(cx, cz) ? lighter(base) : base;
    }

    /** the relation colour of {@code other} for {@code mine}, subjects counted as family instead of allies */
    public static int relation(WorldSnapshot s, @Nullable Nation mine, @Nullable Nation other) {
        if (mine == null || other == null) return MapOverlayRenderer.NEUTRAL;
        if (mine.id.equals(other.id)) return MapOverlayRenderer.OWN;
        UUID lord = s.overlordOf(other.id), myLord = s.overlordOf(mine.id);
        if (mine.id.equals(lord)) return MapOverlayRenderer.OWN;                    // my subject
        if (other.id.equals(myLord)) return OVERLORD;                              // my overlord
        if (lord != null && lord.equals(myLord)) return OVERLORD;                 // a fellow subject
        Relation r = s.relation(mine.id, other.id);
        if (r == Relation.WAR) return MapOverlayRenderer.ENEMY;
        return r == Relation.ALLIANCE ? MapOverlayRenderer.ALLY : MapOverlayRenderer.NEUTRAL;
    }

    /** "X (subject of Y)" for a subject, null for anyone else */
    @Nullable
    public static String label(WorldSnapshot s, Nation n) {
        Nation lord = overlord(s, n);
        return lord == null ? null : n.name + " (subject of " + lord.name + ")";
    }

    /** the relation as words for the selection panels: "Your subject", "Your overlord", "Subject of Y", or the relation */
    public static Component relationText(WorldSnapshot s, @Nullable Nation mine, Nation sel) {
        if (mine == null) return Component.translatable("ui.octocraft.rel.none");
        if (sel.id.equals(mine.id)) return Component.translatable("ui.octocraft.rel.own");
        if (mine.id.equals(s.overlordOf(sel.id))) return Component.translatable("ui.octocraft.rel.your_subject");
        if (sel.id.equals(s.overlordOf(mine.id))) return Component.translatable("ui.octocraft.rel.your_overlord");
        Nation lord = overlord(s, sel);
        Component rel = Component.translatable("ui.octocraft.rel." + s.relation(mine.id, sel.id).name().toLowerCase());
        return lord == null ? rel : Component.translatable("ui.octocraft.rel.subject_of", rel, lord.name);
    }

    public static int lighter(int rgb) {
        int r = (rgb >> 16) & 255, g = (rgb >> 8) & 255, b = rgb & 255;
        return ((r * 11 + 255 * 9) / 20) << 16 | ((g * 11 + 255 * 9) / 20) << 8 | (b * 11 + 255 * 9) / 20;
    }
}
