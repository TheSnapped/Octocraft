package dev.octocraft.world.diplo;

import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.LongArrayTag;
import net.minecraft.network.chat.Component;

/**
 * A proposal from one nation to another that the receiving leader accepts or declines.
 * give: chunks `from` hands over; take: chunks `from` asks for. subject: the third nation a call to arms is about.
 * duration: length in in-game days of the agreement it creates (0 = indefinite), chosen by the proposer.
 */
public record Offer(UUID id, Kind kind, UUID from, UUID to, long[] give, long[] take, @Nullable UUID subject,
                    String message, int duration, long expires) {

    public enum Kind {
        EMBASSY, ALLIANCE, REQUEST_ACCESS, NON_AGGRESSION, DEFENSIVE_PACT, TRADE_AGREEMENT,
        CALL_TO_ARMS,        // join our war against `subject`
        LAND_EXCHANGE,       // give/take chunks (either may be empty: a gift or a request)
        ULTIMATUM,           // hand over `take` or we declare war (declining or letting it expire means war)
        VASSALISE,           // become our subject
        SUBMIT,              // we become your subject
        PEACE,               // end the war between us on these terms: give/take land, then a truce of `duration` days
        MESSAGE,             // a note only
        EMANCIPATION;        // from a nation that has abolished slavery, at war with one that keeps it: abolish it and we make peace

        public Component title() {
            return Component.translatable("offer.octocraft." + name().toLowerCase());
        }

        /** agreements whose length the proposer chooses */
        public boolean hasDuration() {
            return this == ALLIANCE || this == REQUEST_ACCESS || this == NON_AGGRESSION || this == DEFENSIVE_PACT || this == TRADE_AGREEMENT
                    || this == PEACE || this == EMANCIPATION;
        }

        /** everything except these needs an embassy between the two nations first */
        public boolean needsEmbassy() {
            return this != EMBASSY && this != MESSAGE && this != ULTIMATUM && this != PEACE && this != EMANCIPATION;   // enemies talk peace without one
        }
    }

    public CompoundTag toTag() {
        CompoundTag t = new CompoundTag();
        t.putUUID("id", id);
        t.putString("kind", kind.name());
        t.putUUID("from", from);
        t.putUUID("to", to);
        t.put("give", new LongArrayTag(give));
        t.put("take", new LongArrayTag(take));
        if (subject != null) t.putUUID("subject", subject);
        t.putString("message", message);
        t.putInt("duration", duration);
        t.putLong("expires", expires);
        return t;
    }

    public static Offer fromTag(CompoundTag t) {
        return new Offer(t.getUUID("id"), Kind.valueOf(t.getString("kind")), t.getUUID("from"), t.getUUID("to"),
                t.getLongArray("give"), t.getLongArray("take"), t.hasUUID("subject") ? t.getUUID("subject") : null,
                t.getString("message"), t.getInt("duration"), t.getLong("expires"));
    }
}
