package dev.octocraft.mixin;

import com.mojang.blaze3d.platform.Window;
import org.lwjgl.glfw.GLFW;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** the mod's screens may need a smaller GUI scale than the player's: {@link dev.octocraft.client.ui.ScreenFit} */
@Mixin(Window.class)
abstract class WindowMixin {
    /** an automated test (client/DevDriver) has no window to see: it must not take the mouse or the focus of who works at the machine */
    @Redirect(method = "<init>", at = @At(value = "INVOKE", target = "Lorg/lwjgl/glfw/GLFW;glfwDefaultWindowHints()V", remap = false))
    private void octocraft$hidden() {
        GLFW.glfwDefaultWindowHints();
        if (System.getenv("OCTOCRAFT_HIDDEN") == null) return;
        GLFW.glfwWindowHint(GLFW.GLFW_VISIBLE, GLFW.GLFW_FALSE);
        GLFW.glfwWindowHint(GLFW.GLFW_FOCUSED, GLFW.GLFW_FALSE);
        GLFW.glfwWindowHint(GLFW.GLFW_FOCUS_ON_SHOW, GLFW.GLFW_FALSE);
    }

    @Inject(method = "calculateScale", at = @At("RETURN"), cancellable = true)
    private void octocraft$fit(int guiScale, boolean forceUnicode, CallbackInfoReturnable<Integer> cir) {
        cir.setReturnValue(dev.octocraft.client.ui.ScreenFit.scale((Window) (Object) this, cir.getReturnValue()));
    }
}
