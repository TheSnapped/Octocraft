package dev.octocraft.world.law;

import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.network.chat.Component;

/** A law (e.g. Conscription): its levels, the default, and whether it is a national or a faction law. */
public final class LawCategory {
    public enum Scope { NATION, FACTION }

    public final String id;
    public final Scope scope;
    /** budget laws cost a share of income every day (see {@link Mod#DAILY_COST}) */
    public final boolean budget;
    public final String defaultLevel;
    /** in-game days from enacting a level until it takes effect */
    public final int delayDays;
    public final List<LawLevel> levels;

    LawCategory(String id, Scope scope, boolean budget, String defaultLevel, int delayDays, LawLevel... levels) {
        this.id = id;
        this.scope = scope;
        this.budget = budget;
        this.defaultLevel = defaultLevel;
        this.delayDays = delayDays;
        this.levels = List.of(levels);
        for (LawLevel l : levels) l.category = this;
    }

    @Nullable
    public LawLevel level(String id) {
        for (LawLevel l : levels) if (l.id.equals(id)) return l;
        return null;
    }

    public Component title() {
        return Component.translatable("lawcat.octocraft." + id);
    }

    public Component description() {
        return Component.translatable("lawcat.octocraft." + id + ".desc");
    }
}
