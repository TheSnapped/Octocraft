package dev.octocraft.mixin;

import dev.octocraft.world.EagleView;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** Entities near an eagle-view camera are shown to that player (distance from the camera, not the body). */
@Mixin(targets = "net.minecraft.server.level.ChunkMap$TrackedEntity")
public abstract class TrackedEntityMixin {
    @Redirect(method = "updatePlayer", at = @At(value = "INVOKE", target = "Lnet/minecraft/server/level/ServerPlayer;position()Lnet/minecraft/world/phys/Vec3;"))
    private Vec3 octocraft$viewer(ServerPlayer player) {
        ChunkPos c = EagleView.centre(player);
        return c == null ? player.position() : new Vec3(c.getMiddleBlockX() + 0.5, player.getY(), c.getMiddleBlockZ() + 0.5);
    }
}
