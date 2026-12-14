package dev.octocraft.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.octocraft.world.season.Seasons;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.biome.Biome;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Regional weather on the client: rain and snow columns, splashes and the rain sound only where it rains. */
@Mixin(LevelRenderer.class)
public abstract class LevelRendererWeatherMixin {
    @WrapOperation(method = {"renderSnowAndRain", "tickRain"}, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/biome/Biome;getPrecipitationAt(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/level/biome/Biome$Precipitation;"))
    private Biome.Precipitation octocraft$here(Biome biome, BlockPos pos, Operation<Biome.Precipitation> op) {
        Biome.Precipitation p = op.call(biome, pos);
        if (p == Biome.Precipitation.NONE) return p;
        Boolean raining = Seasons.rainingAt(Minecraft.getInstance().level, pos.getX(), pos.getZ());
        return raining == null || raining ? p : Biome.Precipitation.NONE;
    }
}
