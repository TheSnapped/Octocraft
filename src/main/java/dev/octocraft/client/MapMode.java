package dev.octocraft.client;

import net.minecraft.network.chat.Component;

/** Strategic map overlays. */
public enum MapMode {
    POLITICAL("political"),
    TERRAIN("terrain"),
    RESOURCES("resources"),
    SUPPLY("supply"),
    DIPLOMACY("diplomacy");

    private final String key;

    MapMode(String key) {
        this.key = key;
    }

    public Component title() {
        return Component.translatable("mapmode.octocraft." + key);
    }

    public Component description() {
        return Component.translatable("mapmode.octocraft." + key + ".desc");
    }
}
