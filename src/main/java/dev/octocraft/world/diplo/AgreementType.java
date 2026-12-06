package dev.octocraft.world.diplo;

import net.minecraft.network.chat.Component;

/**
 * Standing agreements between two nations. For directed types `a` is the giver (grantor, guarantor, embargoing
 * nation, overlord) and `b` the receiver; mutual types treat both the same.
 */
public enum AgreementType {
    EMBASSY(true),            // unlocks the other offers; shows each other's laws and political power
    ALLIANCE(true),           // mirrors the ALLIANCE relation so it can have a term and a notice period
    MILITARY_ACCESS(false),   // a lets b's forces move through a's land
    NON_AGGRESSION(true),     // no war between them while it lasts; either side may end it at will
    GUARANTEE(false),         // a joins any war declared on b
    DEFENSIVE_PACT(true),     // each joins a war declared on the other
    TRADE_AGREEMENT(true),    // each side's convoys may use the other's depots and markets, tariff-free (logistics)
    EMBARGO(false),           // a refuses b's convoys at its depots and borders (logistics)
    SUBJECT(false);           // a is overlord of b

    public final boolean mutual;

    AgreementType(boolean mutual) {
        this.mutual = mutual;
    }

    public Component title() {
        return Component.translatable("agreement.octocraft." + name().toLowerCase());
    }
}
