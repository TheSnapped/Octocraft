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
    static final java.util.Set<String> WW2 = java.util.Set.of("armour_plate", "gun_parts", "gun_barrel", "shell_casings");

    public static final DeferredRegister<CreativeModeTab> TABS =
            DeferredRegister.create(Registries.CREATIVE_MODE_TAB, Octocraft.MOD_ID);

    public static final DeferredHolder<CreativeModeTab, CreativeModeTab> MAIN = TABS.register("main",
            () -> CreativeModeTab.builder()
                    .title(Component.translatable("itemGroup.octocraft"))
                    .icon(() -> ModItems.TOWN_CHARTER.get().getDefaultInstance())
                    .displayItems((params, output) -> {
                        output.accept(ModItems.TOWN_CHARTER.get());
                        output.accept(ModItems.SUPPLY_CRATE.get());
                        output.accept(ModItems.HAND_GRENADE.get());
                        ModItems.TRENCH.forEach(i -> output.accept(i.get()));
                        output.accept(ModItems.TOWN_REGISTRY.get());
                        ModItems.materials().forEach(i -> output.accept(i.get()));
                        ModItems.periodGoods().forEach(i -> output.accept(i.get()));
                        ModItems.periodResources().forEach(i -> output.accept(i.get()));
                        ModItems.periodFood().forEach(i -> output.accept(i.get()));
                        ModItems.components().stream().filter(i -> !WW2.contains(i.getId().getPath())).forEach(i -> output.accept(i.get()));
                        ModItems.equipment().stream().filter(i -> !WW2.contains(i.getId().getPath())).forEach(i -> output.accept(i.get()));
                    })
                    .build());

    private ModCreativeTabs() {}
}
