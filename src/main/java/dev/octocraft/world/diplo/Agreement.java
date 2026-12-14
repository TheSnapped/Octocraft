package dev.octocraft.world.diplo;

import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;

/**
 * A standing agreement; see {@link AgreementType} for who `a` and `b` are. expires = -1 for open-ended.
 * tribute: the term of a {@link AgreementType#SUBJECT} agreement the overlord has set (C30), null for none; it is
 * mutable (the record holds the same object for the agreement's life).
 */
public record Agreement(UUID id, AgreementType type, UUID a, UUID b, long started, long expires, @Nullable Tribute tribute) {
    public Agreement(UUID id, AgreementType type, UUID a, UUID b, long started, long expires) {
        this(id, type, a, b, started, expires, null);
    }

    public boolean involves(UUID n) {
        return a.equals(n) || b.equals(n);
    }

    public boolean between(UUID x, UUID y) {
        return (a.equals(x) && b.equals(y)) || (a.equals(y) && b.equals(x));
    }

    public UUID other(UUID n) {
        return a.equals(n) ? b : a;
    }

    /** the same agreement with another expiry (a notice period), keeping its tribute */
    public Agreement withExpires(long when) {
        return new Agreement(id, type, a, b, started, when, tribute);
    }

    /** the same agreement with a tribute term (null: none) */
    public Agreement withTribute(@Nullable Tribute t) {
        return new Agreement(id, type, a, b, started, expires, t);
    }

    public CompoundTag toTag() {
        CompoundTag t = new CompoundTag();
        t.putUUID("id", id);
        t.putString("type", type.name());
        t.putUUID("a", a);
        t.putUUID("b", b);
        t.putLong("started", started);
        t.putLong("expires", expires);
        if (tribute != null) t.put("tribute", tribute.toTag());
        return t;
    }

    /** saves from before 0.3's tribute have no "tribute" tag: no term */
    public static Agreement fromTag(CompoundTag t) {
        return new Agreement(t.getUUID("id"), AgreementType.valueOf(t.getString("type")), t.getUUID("a"), t.getUUID("b"),
                t.getLong("started"), t.getLong("expires"),
                t.contains("tribute", Tag.TAG_COMPOUND) ? Tribute.fromTag(t.getCompound("tribute")) : null);
    }
}
