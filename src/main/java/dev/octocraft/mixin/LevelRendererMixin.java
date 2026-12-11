package dev.octocraft.mixin;

import dev.octocraft.client.camera.TopDownCamera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Vanilla centres the area of chunk sections it renders on the player, not the camera. When the eagle view looks
 * far from the player (the server then sends the chunks there), centre it on the camera instead.
 */
@Mixin(LevelRenderer.class)
public abstract class LevelRendererMixin {
    private static Entity octocraft$eye(LocalPlayer player) {
        if (!TopDownCamera.INSTANCE.farView()) return player;
        Entity e = Minecraft.getInstance().getCameraEntity();
        return e == null ? player : e;
    }

    @Redirect(method = "setupRender", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/player/LocalPlayer;getX()D"))
    private double octocraft$x(LocalPlayer player) { return octocraft$eye(player).getX(); }

    @Redirect(method = "setupRender", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/player/LocalPlayer;getY()D"))
    private double octocraft$y(LocalPlayer player) { return octocraft$eye(player).getY(); }

    @Redirect(method = "setupRender", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/player/LocalPlayer;getZ()D"))
    private double octocraft$z(LocalPlayer player) { return octocraft$eye(player).getZ(); }
}
