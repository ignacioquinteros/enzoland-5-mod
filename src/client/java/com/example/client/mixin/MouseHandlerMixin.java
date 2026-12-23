package com.example.client.mixin;

import com.example.client.Enzoland5CameraState;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.player.LocalPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(MouseHandler.class)
public class MouseHandlerMixin {

    @Redirect(
            method = "turnPlayer",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/player/LocalPlayer;turn(DD)V"
            )
    )
    private void enzoland5$redirigirGiro(LocalPlayer player, double yawDelta, double pitchDelta) {
        if (Enzoland5CameraState.isBuildMode()) {
            player.turn(yawDelta, pitchDelta);
            return;
        }
        if (Enzoland5CameraState.isLockedOn()) {
            return;
        }
        Enzoland5CameraState.addRotation(yawDelta, pitchDelta);
    }
}