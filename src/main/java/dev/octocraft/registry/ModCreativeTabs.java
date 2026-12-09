package dev.octocraft.registry;

import dev.octocraft.Octocraft;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.CreativeModeTab;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/** The Octocraft tab in the creative inventory. */
public final class ModCreativeTabs {
    public static final DeferredRegister<CreativeModeTab> TABS =
            DeferredRegister.create(Registries.CREATIVE_MODE_TAB, Octocraft.MOD_ID);

    public static final DeferredHolder<CreativeModeTab, CreativeModeTab> MAIN = TABS.register("main",
            () -> CreativeModeTab.builder()
                    .title(Component.translatable("itemGroup.octocraft"))
                    .icon(() -> ModItems.TOWN_CHARTER.get().getDefaultInstance())
                    .displayItems((params, output) -> {
                        output.accept(ModItems.TOWN_CHARTER.get());
                        output.accept(ModItems.SUPPLY_CRATE.get());
                        output.accept(ModItems.TOWN_REGISTRY.get());
                        ModItems.materials().forEach(i -> output.accept(i.get()));
                        ModItems.components().forEach(i -> output.accept(i.get()));
                        ModItems.equipment().forEach(i -> output.accept(i.get()));
                        output.accept(ModItems.HAND_GRENADE.get());
                        output.accept(ModItems.OIL_SEEP.get());
                        output.accept(ModItems.BAUXITE_EARTH.get());
                        output.accept(ModItems.WOLFRAMITE_ORE.get());
                    })
                    .build());

    private ModCreativeTabs() {}
}
