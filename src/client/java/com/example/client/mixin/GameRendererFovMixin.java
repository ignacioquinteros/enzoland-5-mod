package com.example.client.mixin;

import com.example.client.CinematicPlayer;
import net.minecraft.client.Camera;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Durante una cinematica, el FOV lo define el plano de camara (si el plano trae "fov"). */
@Mixin(GameRenderer.class)
public class GameRendererFovMixin {

    @Inject(method = "getFov", at = @At("HEAD"), cancellable = true)
    private void enzoland5$fovDeCinematica(Camera camera, float partialTick, boolean useFovSetting, CallbackInfoReturnable<Float> cir) {
        if (!CinematicPlayer.isActive()) return;
        Double fov = CinematicPlayer.cameraFov();
        if (fov != null) {
            cir.setReturnValue(fov.floatValue());
        }
    }
}
