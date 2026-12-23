package com.example.client.mixin;

import com.example.client.CinematicPlayer;
import com.example.client.Enzoland5CameraState;
import net.minecraft.client.Camera;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Camera.class)
public class CameraMixin {

    @Redirect(
            method = "setup",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/entity/Entity;getViewYRot(F)F"
            )
    )
    private float enzoland5$redirigirViewYRot(Entity entity, float partialTick) {
        if (CinematicPlayer.isActive()) {
            return CinematicPlayer.cameraYaw();
        }
        if (Enzoland5CameraState.isBuildMode()) {
            return entity.getViewYRot(partialTick);
        }
        if (Enzoland5CameraState.isCameraFrozen()) {
            return (float) Enzoland5CameraState.getFrozenYaw();
        }
        if (Enzoland5CameraState.isLockedOn()) {
            Enzoland5CameraState.updateLockOnTracking(((Camera) (Object) this).position());
        }
        return (float) (Enzoland5CameraState.getCameraYaw() + Enzoland5CameraState.getShakeYawOffset());
    }

    @Redirect(
            method = "setup",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/entity/Entity;getViewXRot(F)F"
            )
    )
    private float enzoland5$redirigirViewXRot(Entity entity, float partialTick) {
        if (CinematicPlayer.isActive()) {
            return CinematicPlayer.cameraPitch();
        }
        if (Enzoland5CameraState.isBuildMode()) {
            return entity.getViewXRot(partialTick);
        }
        if (Enzoland5CameraState.isCameraFrozen()) {
            return (float) Enzoland5CameraState.getFrozenPitch();
        }
        return (float) (Enzoland5CameraState.getCameraPitch() + Enzoland5CameraState.getShakePitchOffset());
    }

    @Redirect(
            method = "setup",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/Camera;setPosition(DDD)V"
            )
    )
    private void enzoland5$redirigirSetPosition(Camera camera, double x, double y, double z) {
        if (CinematicPlayer.isActive()) {
            Vec3 p = CinematicPlayer.cameraPosition();
            ((CameraAccessor) (Object) camera).invokeSetPosition(p.x, p.y, p.z);
            return;
        }
        if (Enzoland5CameraState.isBuildMode() || !Enzoland5CameraState.isCameraFrozen()) {
            ((CameraAccessor) (Object) camera).invokeSetPosition(x, y, z);
            return;
        }
        ((CameraAccessor) (Object) camera).invokeSetPosition(
                Enzoland5CameraState.getFrozenX(),
                Enzoland5CameraState.getFrozenY(),
                Enzoland5CameraState.getFrozenZ()
        );
    }

    @Inject(method = "setup", at = @At("TAIL"))
    private void enzoland5$aplicarOffsetsPersonalizados(Level level, Entity entity, boolean detached, boolean mirror, float partialTick, CallbackInfo ci) {
        if (CinematicPlayer.isActive()) {
            return; // en una cinematica no hay offset de hombro ni zoom de movimiento
        }
        if (!detached || Enzoland5CameraState.isBuildMode() || Enzoland5CameraState.isCameraFrozen()) {
            return;
        }
        ((CameraAccessor) (Object) this).invokeMove(
                Enzoland5CameraState.getMovementZoom(),
                0f,
                Enzoland5CameraState.getShoulderOffset()
        );
    }

    @Redirect(
            method = "setup",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/Camera;move(FFF)V"
            )
    )
    private void enzoland5$redirigirMoveVanilla(Camera camera, float forward, float up, float sideways) {
        if (CinematicPlayer.isActive()) {
            return; // sin el pull-back de tercera persona de vanilla
        }
        if (Enzoland5CameraState.isBuildMode() || !Enzoland5CameraState.isCameraFrozen()) {
            ((CameraAccessor) (Object) camera).invokeMove(forward, up, sideways);
            return;
        }
        // congelado: no aplicamos el pull-back de distancia de vanilla, para que no seiga alejando la camara
    }
}