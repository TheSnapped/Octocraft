package dev.octocraft.world;

import dev.octocraft.Octocraft;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.MobCategory;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;

/**
 * No monsters in Octocraft: zombies, skeletons, creepers, spiders, slimes, phantoms, pillager patrols and the rest
 * never enter a world (natural spawns, spawners, raids, eggs), and any already saved in loaded chunks are dropped.
 * The mod's own soldiers and warriors are not monsters and are untouched.
 */
public final class NoMonsters {
    private NoMonsters() {}

    public static void init() {
        NeoForge.EVENT_BUS.addListener((EntityJoinLevelEvent e) -> {
            if (e.getLevel().isClientSide()) return;
            var type = e.getEntity().getType();
            if (type.getCategory() != MobCategory.MONSTER) return;
            if (Octocraft.MOD_ID.equals(BuiltInRegistries.ENTITY_TYPE.getKey(type).getNamespace())) return;
            e.setCanceled(true);
        });
    }
}
