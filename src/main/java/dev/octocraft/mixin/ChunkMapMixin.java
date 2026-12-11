package dev.octocraft.mixin;

import dev.octocraft.world.EagleView;
import net.minecraft.server.level.ChunkMap;
import net.minecraft.server.level.ChunkTrackingView;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** A player in the eagle view far from their body gets the chunks around the camera instead ({@link EagleView}). */
@Mixin(ChunkMap.class)
public abstract class ChunkMapMixin {
    @Shadow
    abstract int getPlayerViewDistance(ServerPlayer player);

    @Shadow
    private void applyChunkTrackingView(ServerPlayer player, ChunkTrackingView view) {}

    @Inject(method = "updateChunkTracking", at = @At("HEAD"), cancellable = true)
    private void octocraft$eagleView(ServerPlayer player, CallbackInfo ci) {
        ChunkPos c = EagleView.centre(player);
        if (c == null) return;
        ci.cancel();
        int d = Math.min(getPlayerViewDistance(player), EagleView.RADIUS);
        if (player.getChunkTrackingView() instanceof ChunkTrackingView.Positioned p && p.center().equals(c) && p.viewDistance() == d) return;
        applyChunkTrackingView(player, ChunkTrackingView.of(c, d));
    }
}
