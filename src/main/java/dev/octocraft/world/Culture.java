package dev.octocraft.world;

import net.minecraft.network.chat.Component;

/**
 * National cultures of the mid-19th century. The ids match the town styles on the city-builder side
 * (data/octocraft/town_style/*.json): the culture a nation picks is the style its towns are built in, the dress of its
 * people and the uniform of its soldiers. Each culture unlocks one unique law level (see Laws).
 */
public enum Culture {
    BRITISH, AMERICAN, FRENCH, GERMAN, AUSTRIAN, ITALIAN, SPANISH, RUSSIAN, SWEDISH, DUTCH, OTTOMAN, SOUTH_AMERICAN,
    JAPANESE, CHINESE;

    public static final Culture DEFAULT = GERMAN;

    public String id() {
        return name().toLowerCase();
    }

    public Component title() {
        return Component.translatable("culture.octocraft." + id());
    }

    public static Culture byId(String id) {
        for (Culture c : values()) if (c.id().equals(id)) return c;
        if (id == null) return DEFAULT;
        // older saves: the regional groups became national cultures (2026-12-09)
        return switch (id) {
            case "western_european", "low_countries" -> DUTCH;
            case "east_asian" -> JAPANESE;
            case "central_european" -> GERMAN;
            case "mediterranean" -> ITALIAN;
            case "eastern_european" -> RUSSIAN;
            case "nordic" -> SWEDISH;
            case "north_african" -> OTTOMAN;
            case "anglo_american" -> BRITISH;
            // India is native peoples now (decision 20, 2026-12-13): an Indian nation of an old save becomes British;
            // its towns keep their Indian buildings (the hidden "indian" town style) until they are rebuilt
            case "indian" -> BRITISH;
            default -> DEFAULT;
        };
    }
}
