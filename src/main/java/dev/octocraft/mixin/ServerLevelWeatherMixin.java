package dev.octocraft.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import dev.octocraft.world.season.Seasons;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Regional weather on the server: lightning strikes where the weather has a thunderstorm, snow is laid where it
 * snows (regionally, not when vanilla's global weather says so), laid snow and ice melt in the thaw, and the /weather
 * command becomes a world-wide override for its duration.
 */
@Mixin(ServerLevel.class)
public abstract class ServerLevelWeatherMixin {
    /** tickChunk's lightning: every chunk may have a storm; the strike's spot decides (below) */
    @WrapOperation(method = "tickChunk", at = @At(value = "INVOKE", target = "Lnet/minecraft/server/level/ServerLevel;isRaining()Z"))
    private boolean octocraft$anyRain(ServerLevel self, Operation<Boolean> op) {
        return Seasons.applies(self) || op.call(self);
    }

    @WrapOperation(method = "tickChunk", at = @At(value = "INVOKE", target = "Lnet/minecraft/server/level/ServerLevel;isThundering()Z"))
    private boolean octocraft$anyStorm(ServerLevel self, Operation<Boolean> op) {
        return Seasons.applies(self) || op.call(self);
    }

    @WrapOperation(method = "tickChunk", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/server/level/ServerLevel;isRainingAt(Lnet/minecraft/core/BlockPos;)Z"))
    private boolean octocraft$stormHere(ServerLevel self, BlockPos pos, Operation<Boolean> op) {
        Boolean storm = Seasons.thunderAt(self, pos.getX(), pos.getZ());
        return (storm == null || storm) && op.call(self, pos);
    }

    /** the thaw, at vanilla's snow-laying pace */
    @Inject(method = "tickPrecipitation", at = @At("HEAD"))
    private void octocraft$thaw(BlockPos pos, CallbackInfo ci) {
        Seasons.melt((ServerLevel) (Object) this, pos);
    }

    @WrapOperation(method = "tickPrecipitation", at = @At(value = "INVOKE", target = "Lnet/minecraft/server/level/ServerLevel;isRaining()Z"))
    private boolean octocraft$precipitatingHere(ServerLevel self, Operation<Boolean> op, @Local(argsOnly = true) BlockPos pos) {
        Boolean raining = Seasons.rainingAt(self, pos.getX(), pos.getZ());
        return raining != null ? raining : op.call(self);
    }

    @Inject(method = "setWeatherParameters", at = @At("HEAD"))
    private void octocraft$override(int clearTime, int weatherTime, boolean rain, boolean thunder, CallbackInfo ci) {
        Seasons.onWeatherCommand((ServerLevel) (Object) this, clearTime, weatherTime, rain, thunder);
    }
}
