package dev.octocraft.mixin;

import com.mojang.blaze3d.platform.InputConstants;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** an automated test leaves the real cursor alone: the game believes it has it, nothing is captured or moved */
@Mixin(InputConstants.class)
abstract class CursorMixin {
    @Inject(method = "grabOrReleaseMouse", at = @At("HEAD"), cancellable = true)
    private static void octocraft$leave(long window, int mode, double x, double y, CallbackInfo ci) {
        if (System.getenv("OCTOCRAFT_HIDDEN") != null) ci.cancel();
    }
}
