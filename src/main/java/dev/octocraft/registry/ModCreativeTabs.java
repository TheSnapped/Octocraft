package dev.octocraft.registry;

import dev.octocraft.Octocraft;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.CreativeModeTab;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/** The Octocraft tab in the creative inventory. */
public final class ModCreativeTabs {
    /** intermediate war-production components: real items, but kept out of the creative tab to keep it short */
    static final java.util.Set<String> WW2 = java.util.Set.of("armour_plate", "shell_casings");

    public static final DeferredRegister<CreativeModeTab> TABS =
            DeferredRegister.create(Registries.CREATIVE_MODE_TAB, Octocraft.MOD_ID);

    public static final DeferredHolder<CreativeModeTab, CreativeModeTab> MAIN = TABS.register("main",
            () -> CreativeModeTab.builder()
                    .title(Component.translatable("itemGroup.octocraft"))
                    .icon(() -> ModItems.TOWN_CHARTER.get().getDefaultInstance())
                    .displayItems((params, output) -> {
                        output.accept(ModItems.TOWN_CHARTER.get());
                        output.accept(ModItems.SUPPLY_CRATE.get());
                        if (dev.octocraft.world.tech.TechService.TREE) output.accept(ModItems.HAND_GRENADE.get());
                        if (dev.octocraft.world.tech.TechService.TREE) ModItems.TRENCH.forEach(i -> output.accept(i.get()));
                        output.accept(ModItems.TOWN_REGISTRY.get());
                        ModItems.materials().stream().filter(i -> !later(i.getId().getPath())).forEach(i -> output.accept(i.get()));
                        ModItems.periodGoods().stream().filter(i -> !later(i.getId().getPath())).forEach(i -> output.accept(i.get()));
                        ModItems.periodResources().stream().filter(i -> !later(i.getId().getPath())).forEach(i -> output.accept(i.get()));
                        ModItems.periodFood().stream().filter(i -> !later(i.getId().getPath())).forEach(i -> output.accept(i.get()));
                        ModItems.components().stream().filter(i -> !WW2.contains(i.getId().getPath()) && !later(i.getId().getPath())).forEach(i -> output.accept(i.get()));
                        ModItems.equipment().stream().filter(i -> !WW2.contains(i.getId().getPath()) && !later(i.getId().getPath())).forEach(i -> output.accept(i.get()));
                    })
                    .build());

    /** an item only the tech tree's workshops make */
    private static boolean later(String item) { return dev.octocraft.world.tech.TechService.gone("recipe:" + item); }

    private ModCreativeTabs() {}
}
