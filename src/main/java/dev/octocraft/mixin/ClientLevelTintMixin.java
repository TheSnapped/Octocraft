package dev.octocraft.mixin;

import dev.octocraft.client.SeasonTint;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.BiomeColors;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ColorResolver;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Seasonal grass and leaf colours: the blended biome colour is tinted by season and climate zone. The result is
 * cached in vanilla's per-chunk tint cache; {@link SeasonTint} clears it and re-meshes when the month changes.
 */
@Mixin(ClientLevel.class)
public abstract class ClientLevelTintMixin {
    @Inject(method = "calculateBlockTint", at = @At("RETURN"), cancellable = true)
    private void octocraft$season(BlockPos pos, ColorResolver resolver, CallbackInfoReturnable<Integer> cir) {
        boolean grass = resolver == BiomeColors.GRASS_COLOR_RESOLVER;
        if (!grass && resolver != BiomeColors.FOLIAGE_COLOR_RESOLVER) return;
        if (!SeasonTint.active((ClientLevel) (Object) this)) return;
        cir.setReturnValue(SeasonTint.apply(cir.getReturnValueI(), pos.getX(), pos.getZ(), !grass));
    }
}
