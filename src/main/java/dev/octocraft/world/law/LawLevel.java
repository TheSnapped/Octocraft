package dev.octocraft.world.law;

import java.util.EnumMap;
import java.util.Map;
import javax.annotation.Nullable;
import net.minecraft.network.chat.Component;

/** One level of a law (e.g. Conscription: Extensive) with its modifiers, cost and requirements. Built fluently. */
public final class LawLevel {
    public final String id;
    public final Map<Mod, Double> mods = new EnumMap<>(Mod.class);
    public int cost = 50;                  // political power to enact
    public double minWarSupport;           // 0..1
    public boolean needsWar, needsPeace;
    @Nullable public String government;    // level id of the Government law this needs (e.g. "absolute_monarchy")
    @Nullable public String culture;       // culture id: only nations of this culture see and can take it
    public int minFactionMembers;          // faction laws only
    /** an idea of the tech tree: a nation needs the technology that gives "law:" + id, and while it may not use it (the tree
     *  off, the wrong government) the law rests and the usual one counts ({@link LawService#inForce}) */
    public boolean idea;
    LawCategory category;

    LawLevel(String id) {
        this.id = id;
    }

    public LawCategory category() {
        return category;
    }

    public Component title() {
        return Component.translatable("law.octocraft." + id);
    }

    public Component description() {
        return Component.translatable("law.octocraft." + id + ".desc");
    }

    LawLevel mod(Mod m, double v) {
        mods.put(m, v);
        return this;
    }

    LawLevel cost(int pp) {
        cost = pp;
        return this;
    }

    LawLevel warSupport(double min) {
        minWarSupport = min;
        return this;
    }

    LawLevel war() {
        needsWar = true;
        return this;
    }

    LawLevel peace() {
        needsPeace = true;
        return this;
    }

    LawLevel government(String gov) {
        government = gov;
        return this;
    }

    LawLevel culture(String c) {
        culture = c;
        return this;
    }

    LawLevel idea() {
        idea = true;
        return this;
    }

    LawLevel members(int n) {
        minFactionMembers = n;
        return this;
    }
}
