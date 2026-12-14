package dev.octocraft.mixin;

import dev.octocraft.world.season.Seasons;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.levelgen.Heightmap;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Regional weather: isRainingAt asks the weather over that place (both sides: lightning, wet entities, fishing,
 * dripping), and on the client the rain and thunder strength (sky, fog, the rain renderer's density, the rain sound)
 * are the weather at the camera instead of vanilla's one global state.
 */
@Mixin(Level.class)
public abstract class LevelWeatherMixin {
    @Shadow @Final public boolean isClientSide;

    @Inject(method = "isRainingAt", at = @At("HEAD"), cancellable = true)
    private void octocraft$regional(BlockPos pos, CallbackInfoReturnable<Boolean> cir) {
        Level self = (Level) (Object) this;
        Boolean raining = Seasons.rainingAt(self, pos.getX(), pos.getZ());
        if (raining == null) return;
        if (!raining || !self.canSeeSky(pos) || self.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING, pos).getY() > pos.getY()) {
            cir.setReturnValue(false);
            return;
        }
        cir.setReturnValue(self.getBiome(pos).value().getPrecipitationAt(pos) == Biome.Precipitation.RAIN);
    }

    @Inject(method = "getRainLevel", at = @At("HEAD"), cancellable = true)
    private void octocraft$rainHere(float delta, CallbackInfoReturnable<Float> cir) {
        Seasons.RainHook hook = Seasons.clientRain;
        if (isClientSide && hook != null && Seasons.applies((Level) (Object) this)) cir.setReturnValue(hook.rain(delta));
    }

    @Inject(method = "getThunderLevel", at = @At("HEAD"), cancellable = true)
    private void octocraft$thunderHere(float delta, CallbackInfoReturnable<Float> cir) {
        Seasons.RainHook hook = Seasons.clientRain;
        if (isClientSide && hook != null && Seasons.applies((Level) (Object) this)) cir.setReturnValue(hook.thunder(delta));
    }
}
