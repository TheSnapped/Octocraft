package dev.octocraft.mixin;

import net.minecraft.server.network.ServerGamePacketListenerImpl;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Nobody is kicked for "flying" while a camera (build mode, strategic map) is open. A client whose camera isn't its own body
 * sends no movement at all, so a player who opened the view in mid-jump stayed "in the air" for the server and was
 * kicked four seconds later. A client silent for {@link #SILENT} ticks isn't flying (one that hovers reports every 20 ticks),
 * and it has {@link #GRACE} ticks after that to load the ground under its body again.
 */
@Mixin(ServerGamePacketListenerImpl.class)
abstract class FloatingKickMixin {
    @Unique private static final int SILENT = 25, GRACE = 200;

    @Shadow private boolean clientIsFloating;
    @Shadow private int aboveGroundTickCount;
    @Shadow private boolean clientVehicleIsFloating;
    @Shadow private int aboveGroundVehicleTickCount;
    @Shadow private int receivedMovePacketCount;

    @Unique private int octocraft$heard;
    @Unique private int octocraft$silent;
    @Unique private int octocraft$grace;

    @Inject(method = "tick", at = @At("HEAD"))
    private void octocraft$cameraAway(CallbackInfo ci) {
        if (receivedMovePacketCount != octocraft$heard) {
            octocraft$heard = receivedMovePacketCount;
            octocraft$silent = 0;
        } else if (++octocraft$silent >= SILENT) octocraft$grace = GRACE;
        if (octocraft$grace <= 0) return;
        octocraft$grace--;
        clientIsFloating = clientVehicleIsFloating = false;
        aboveGroundTickCount = aboveGroundVehicleTickCount = 0;
    }
}
