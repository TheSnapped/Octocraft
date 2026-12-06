package dev.octocraft.world.diplo;

import java.util.UUID;
import net.minecraft.nbt.CompoundTag;

/** A standing agreement; see {@link AgreementType} for who `a` and `b` are. expires = -1 for open-ended. */
public record Agreement(UUID id, AgreementType type, UUID a, UUID b, long started, long expires) {
    public boolean involves(UUID n) {
        return a.equals(n) || b.equals(n);
    }

    public boolean between(UUID x, UUID y) {
        return (a.equals(x) && b.equals(y)) || (a.equals(y) && b.equals(x));
    }

    public UUID other(UUID n) {
        return a.equals(n) ? b : a;
    }

    public CompoundTag toTag() {
        CompoundTag t = new CompoundTag();
        t.putUUID("id", id);
        t.putString("type", type.name());
        t.putUUID("a", a);
        t.putUUID("b", b);
        t.putLong("started", started);
        t.putLong("expires", expires);
        return t;
    }

    public static Agreement fromTag(CompoundTag t) {
        return new Agreement(t.getUUID("id"), AgreementType.valueOf(t.getString("type")), t.getUUID("a"), t.getUUID("b"),
                t.getLong("started"), t.getLong("expires"));
    }
}
