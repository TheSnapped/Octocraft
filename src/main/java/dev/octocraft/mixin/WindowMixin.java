package dev.octocraft.mixin;

import com.mojang.blaze3d.platform.Window;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** the mod's screens may need a smaller GUI scale than the player's: {@link dev.octocraft.client.ui.ScreenFit} */
@Mixin(Window.class)
abstract class WindowMixin {
    @Inject(method = "calculateScale", at = @At("RETURN"), cancellable = true)
    private void octocraft$fit(int guiScale, boolean forceUnicode, CallbackInfoReturnable<Integer> cir) {
        cir.setReturnValue(dev.octocraft.client.ui.ScreenFit.scale((Window) (Object) this, cir.getReturnValue()));
    }
}
