package dev.octocraft.world;

import net.minecraft.network.chat.Component;

/**
 * Culture groups. Chosen when founding a nation; each unlocks one unique law level (see Laws). Shared contract
 * with the city-builder side: building blueprints will be picked by {@link #id}.
 */
public enum Culture {
    WESTERN_EUROPEAN, CENTRAL_EUROPEAN, EASTERN_EUROPEAN, MEDITERRANEAN, NORDIC, NORTH_AFRICAN;

    public String id() {
        return name().toLowerCase();
    }

    public Component title() {
        return Component.translatable("culture.octocraft." + id());
    }

    public static Culture byId(String id) {
        for (Culture c : values()) if (c.id().equals(id)) return c;
        return WESTERN_EUROPEAN;
    }
}
