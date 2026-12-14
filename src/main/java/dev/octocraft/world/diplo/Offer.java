package dev.octocraft.world.diplo;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.LongArrayTag;
import net.minecraft.network.chat.Component;

/**
 * A proposal from one nation to another that the receiving leader accepts or declines.
 * give: chunks `from` hands over; take: chunks `from` asks for. subject: the third nation a call to arms is about.
 * duration: length in in-game days of the agreement it creates (0 = indefinite), chosen by the proposer.
 * sale: the terms of a BONDED_SALE (world/BondedTrade), null for every other kind (and absent in older saves).
 */
public record Offer(UUID id, Kind kind, UUID from, UUID to, long[] give, long[] take, @Nullable UUID subject,
                    String message, int duration, long expires, @Nullable Sale sale) {

    public Offer(UUID id, Kind kind, UUID from, UUID to, long[] give, long[] take, @Nullable UUID subject,
                 String message, int duration, long expires) {
        this(id, kind, from, to, give, take, subject, message, duration, expires, null);
    }

    /**
     * A sale of bonded workers: {@code people} from the seller's town {@code town}, for {@code money} from the buyer's
     * treasury and {@code goods} (item id -> amount) from the buyer's receiving town.
     */
    public record Sale(UUID town, int people, int money, Map<String, Integer> goods) {
        CompoundTag toTag() {
            CompoundTag t = new CompoundTag();
            t.putUUID("town", town);
            t.putInt("people", people);
            t.putInt("money", money);
            CompoundTag g = new CompoundTag();
            goods.forEach(g::putInt);
            t.put("goods", g);
            return t;
        }

        static Sale fromTag(CompoundTag t) {
            Map<String, Integer> goods = new LinkedHashMap<>();
            CompoundTag g = t.getCompound("goods");
            for (String k : g.getAllKeys()) goods.put(k, g.getInt(k));
            return new Sale(t.getUUID("town"), t.getInt("people"), t.getInt("money"), goods);
        }

        /** "40 iron ingot, 20 coal" or "" */
        public String goodsText() {
            StringBuilder b = new StringBuilder();
            goods.forEach((k, v) -> b.append(b.length() == 0 ? "" : ", ").append(v).append(' ').append(k.replaceAll(".*:", "").replace('_', ' ')));
            return b.toString();
        }

        /** "12 people for 600 money and 40 iron ingot" */
        public String describe() {
            String g = goodsText();
            return people + (people == 1 ? " person" : " people") + " for " + (money > 0 ? money + " money" : "")
                    + (money > 0 && !g.isEmpty() ? " and " : "") + g;
        }
    }

    public enum Kind {
        EMBASSY, ALLIANCE, REQUEST_ACCESS, NON_AGGRESSION, DEFENSIVE_PACT, TRADE_AGREEMENT,
        CALL_TO_ARMS,        // join our war against `subject`
        LAND_EXCHANGE,       // give/take chunks (either may be empty: a gift or a request)
        ULTIMATUM,           // hand over `take` or we declare war (declining or letting it expire means war)
        VASSALISE,           // become our subject
        SUBMIT,              // we become your subject
        PEACE,               // end the war between us on these terms: give/take land, then a truce of `duration` days
        MESSAGE,             // a note only
        EMANCIPATION,        // from a nation that has abolished slavery, at war with one that keeps it: abolish it and we make peace
        BONDED_SALE;         // we sell you bonded workers on the terms in `sale` (both under the slavery law; world/BondedTrade)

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
        if (sale != null) t.put("sale", sale.toTag());
        return t;
    }

    public static Offer fromTag(CompoundTag t) {
        return new Offer(t.getUUID("id"), Kind.valueOf(t.getString("kind")), t.getUUID("from"), t.getUUID("to"),
                t.getLongArray("give"), t.getLongArray("take"), t.hasUUID("subject") ? t.getUUID("subject") : null,
                t.getString("message"), t.getInt("duration"), t.getLong("expires"),
                t.contains("sale") ? Sale.fromTag(t.getCompound("sale")) : null);
    }
}
