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
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** A player in the eagle view far from their body gets the chunks around the camera instead ({@link EagleView}). */
@Mixin(ChunkMap.class)
public abstract class ChunkMapMixin {
    @Shadow
    @org.spongepowered.asm.mixin.Final
    net.minecraft.server.level.ServerLevel level;

    @Shadow
    abstract int getPlayerViewDistance(ServerPlayer player);

    @Shadow
    private void applyChunkTrackingView(ServerPlayer player, ChunkTrackingView view) {}

    /**
     * A stopping server tells this pass it has all the time in the world. A chunk still being loaded puts itself back in the queue the
     * pass is emptying, so it went round for ever, the load it waited for never got its turn, and the last save was never made.
     * The pass now ends after a twentieth of a second, and in a stopping server those loads then get as long to come in
     * (the server itself leaves them a thousandth of a second a round).
     */
    @ModifyVariable(method = "processUnloads", at = @At("HEAD"), argsOnly = true)
    private java.util.function.BooleanSupplier octocraft$endThePass(java.util.function.BooleanSupplier time) {
        long end = System.nanoTime() + (level.getServer().isRunning() ? 500_000_000L : 50_000_000L);
        return () -> System.nanoTime() - end < 0 && time.getAsBoolean();
    }

    @Inject(method = "processUnloads", at = @At("TAIL"))
    private void octocraft$letThemIn(java.util.function.BooleanSupplier time, CallbackInfo ci) {
        if (level.getServer().isRunning()) return;
        long end = System.nanoTime() + 50_000_000L;
        while (System.nanoTime() - end < 0 && level.getChunkSource().pollTask()) Thread.onSpinWait();
    }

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
