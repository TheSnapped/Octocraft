package dev.octocraft.world;

import net.minecraft.network.chat.Component;

/**
 * Culture groups. The ids match the town styles on the city-builder side (data/octocraft/town_style/*.json): the
 * culture a nation picks is the style its towns are built in. Eastern European, Nordic, North African and South
 * American have no town style yet (towns fall back to the default style until they do). Each culture unlocks one unique law level
 * (see Laws).
 */
public enum Culture {
    LOW_COUNTRIES, FRENCH, CENTRAL_EUROPEAN, EASTERN_EUROPEAN, NORDIC, MEDITERRANEAN, NORTH_AFRICAN, ANGLO_AMERICAN,
    SOUTH_AMERICAN, EAST_ASIAN;

    public static final Culture DEFAULT = CENTRAL_EUROPEAN;

    public String id() {
        return name().toLowerCase();
    }

    public Component title() {
        return Component.translatable("culture.octocraft." + id());
    }

    public static Culture byId(String id) {
        for (Culture c : values()) if (c.id().equals(id)) return c;
        // Western European was split into Low Countries and French (saves made before 2026-12-06)
        return "western_european".equals(id) ? LOW_COUNTRIES : DEFAULT;
    }
}
