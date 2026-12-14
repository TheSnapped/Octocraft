package dev.octocraft.mixin;

import dev.octocraft.world.season.Seasons;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.biome.Biome;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Seasons: whether it is warm enough to rain (rather than snow, and for water not to freeze) follows the climate zone
 * and the time of year instead of the biome's fixed temperature. Everything that asks goes through here:
 * getPrecipitationAt (rain or snow, both sides), coldEnoughToSnow, shouldSnow and shouldFreeze (laying snow, freezing
 * water). Only on the game's own server and client threads: world generation keeps vanilla's answer.
 */
@Mixin(Biome.class)
public abstract class BiomeSeasonMixin {
    @Shadow
    public abstract boolean hasPrecipitation();

    @Inject(method = "warmEnoughToRain", at = @At("HEAD"), cancellable = true)
    private void octocraft$season(BlockPos pos, CallbackInfoReturnable<Boolean> cir) {
        if (!hasPrecipitation()) return;                  // deserts, the Nether, the End: as vanilla
        Boolean warm = Seasons.warmEnoughToRain(pos);
        if (warm != null) cir.setReturnValue(warm);
    }
}
